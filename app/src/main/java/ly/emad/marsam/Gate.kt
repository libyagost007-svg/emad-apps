package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Decides, once, on the whole picture as it was opened, whether it is an ordinary photo or a page someone issued or wrote.
 * Doubt always means «page». The answer stays with the picture through cropping, turning and every later step.
 */
class Kind(val page: Boolean, val why: String, val text: List<RectF>, val quad: FloatArray?)

object Gate {
    /**
     * What was measured; the rule below it has no other input, so it can be tested on its own.
     * [read]: lines that read as real words (three letters or more, surely); [letters] in them; [readArea]: their share of the picture;
     * [found] and [foundArea]: lines seen without help, readable or not; [onSheet]: readable lines lying on the sheet that was found; [inside]: how much of that sheet looks like paper.
     */
    class Facts(val w: Int, val h: Int, val read: Int = 0, val letters: Int = 0, val readArea: Float = 0f, val found: Int = 0, val foundArea: Float = 0f, val onSheet: Int = 0, val sheet: Float = 0f, val paper: Float = 0f, val inside: Float = 0f, val failed: Boolean = false)
    /** Tuned on 299 made pages and pieces of pages (none may be missed) against 352 everyday photos. */
    fun rule(f: Facts): String? = when {
        f.failed -> "تعذّر فحص الصورة"
        min(f.w, f.h) < 96 -> "الصورة أصغر من أن تُفحص"
        f.paper > .5f -> "خلفيتها تشبه الورق"
        f.read >= 3 -> "فيها ${f.read} أسطر مكتوبة"
        f.readArea > .03f -> "تشغل الكتابة جزءًا كبيرًا منها"
        f.onSheet >= 2 || f.onSheet == 1 && (f.sheet > .7f || f.inside > .3f) -> "فيها ورقة مكتوبة"
        f.inside > .55f && f.sheet > .5f -> "فيها ورقة بيضاء"
        f.foundArea > .06f && f.found >= 3 -> "فيها كتابة لا تُقرأ بوضوح"
        min(f.w, f.h) < 300 && f.read >= 1 -> "جزء صغير فيه كتابة"
        f.read >= 2 && f.letters >= 12 || f.read >= 1 && f.letters >= 10 -> "فيها جملة مكتوبة"
        else -> null
    }
    /** Share of the picture that is flat, bright and almost colourless, the way paper is. */
    fun paper(b: Bitmap): Float { val s = Pic.fit(b, 320); val w = s.width; val h = s.height; val p = IntArray(w * h); s.getPixels(p, 0, w, 0, 0, w, h); var n = 0
        val l = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; val hist = IntArray(256); for (v in l) hist[v]++; var k = p.size / 20; var top = 255; while (top > 0 && k > 0) k -= hist[top--]
        if (top < 90) return 0f
        for (y in 1 until h - 1) for (x in 1 until w - 1) { val i = y * w + x; val r = p[i] shr 16 and 255; val g = p[i] shr 8 and 255; val bl = p[i] and 255; val mx = max(r, max(g, bl)); val mn = min(r, min(g, bl)); if (l[i] > top * .72f && mx - mn < mx * .2f && abs(l[i] - l[i + 1]) < 7 && abs(l[i] - l[i + w]) < 7 && abs(l[i] - l[i - 1]) < 7 && abs(l[i] - l[i - w]) < 7) n++ }
        return n / p.size.toFloat() }
    private class Found(val z: Reader.Zone, val own: Boolean, val t: String, val c: Float) { val letters = t.count { it.isLetterOrDigit() }; val real get() = c >= .85f && letters >= 3 }
    /** Reads a line as it stands, then turned: a page can lie on its side or upside down. */
    private fun read(c: Context, im: Bitmap, z: Reader.Zone): Pair<String, Float> { val s = Reader.strip(im, z.q, .25f, .08f); if (min(s.width, s.height) <= 4) return "" to 0f; var best = "" to 0f
        for (a in if (s.width >= 1.3f * s.height) intArrayOf(0, 180) else intArrayOf(0, 270, 90, 180)) { val k = if (a == 0) s else Bitmap.createBitmap(s, 0, 0, s.width, s.height, android.graphics.Matrix().apply { setRotate(a.toFloat()) }, false); val (t, p, _) = Reader.line(c, k); if (p >= .85f && t.count { it.isLetterOrDigit() } >= 3) return t to p; if (p > best.second) best = t to p }; return best }
    private fun holds(q: FloatArray, b: RectF): Boolean { var plus = 0; var minus = 0; for (i in 0..3) { val x = q[i * 2]; val y = q[i * 2 + 1]; val X = q[(i * 2 + 2) % 8]; val Y = q[(i * 2 + 3) % 8]; val v = (X - x) * (b.centerY() - y) - (Y - y) * (b.centerX() - x); if (v >= 0) plus++; if (v <= 0) minus++ }; return plus == 4 || minus == 4 }
    fun look(c: Context, im: Bitmap): Kind = try {
        // once as it is, and once with faint writing brought out: a pale stamp or pencil line counts too
        val up = Pic.like(im).also { Core.clean(it, 1) }; val z = Reader.zones(c, im).sortedByDescending { it.score }.take(24).map { it to true } + Reader.zones(c, up, 1280, .62f).sortedByDescending { it.score }.take(24).map { it to false }
        val one = ArrayList<Pair<Reader.Zone, Boolean>>(); for (a in z.sortedByDescending { it.first.score }) if (one.none { RectF(it.first.box).run { intersect(a.first.box) && width() * height() >= .4f * min(a.first.area, it.first.area) } }) one += a
        val q = Core.page(im); val sheet = q[8]; val whole = im.width.toFloat() * im.height; val pap = paper(im)
        val l = ArrayList<Found>(); for ((a, own) in one) { if (l.count { it.real } >= 6) break; val (t, p) = read(c, if (own) im else up, a); l += Found(a, own, t, p) }; val real = l.filter { it.real }; val on = if (sheet > .3f) real.count { holds(q, it.z.box) } else 0
        val inside = if (sheet > .3f) { val x = floatArrayOf(q[0], q[2], q[4], q[6]); val y = floatArrayOf(q[1], q[3], q[5], q[7]); val x0 = x.min().toInt().coerceIn(0, im.width - 1); val y0 = y.min().toInt().coerceIn(0, im.height - 1); val w = min(im.width - x0, (x.max() - x0).toInt() + 1); val h = min(im.height - y0, (y.max() - y0).toInt() + 1); if (w > 8 && h > 8) paper(Bitmap.createBitmap(im, x0, y0, w, h)) else 0f } else 0f
        val own = one.filter { it.second }; val f = Facts(im.width, im.height, real.size, real.sumOf { it.letters }, real.sumOf { it.z.area.toDouble() }.toFloat() / whole, own.size, own.sumOf { it.first.area.toDouble() }.toFloat() / whole, on, sheet, pap, inside); val why = rule(f)
        android.util.Log.i("MARSAM", "gate read=${f.read} letters=${f.letters} area=${f.readArea} found=${f.found} foundArea=${f.foundArea} on=$on sheet=$sheet paper=$pap inside=$inside -> ${why ?: "photo"}")
        // the sheet is only believed when it holds the writing: the bright window of a card is not the card
        Kind(why != null, why ?: "صورة عادية", l.filter { it.real || it.c >= .6f && it.letters >= 2 }.map { it.z.box }, if (sheet > .3f && on >= .6f * real.size) q.copyOf(8) else null)
    } catch (e: Throwable) { android.util.Log.w("MARSAM", "gate failed", e); Kind(true, rule(Facts(0, 0, failed = true))!!, emptyList(), null) }

    /** In an ordinary photo: a mask that is mostly writing (a sign, a stamp, an owner's name across the picture) is not wiped. */
    const val MOSTLY_TEXT = .2f
    fun textShare(mask: Bitmap, text: List<RectF>): Float { if (text.isEmpty()) return 0f; val w = mask.width; val h = mask.height; val p = IntArray(w * h); mask.getPixels(p, 0, w, 0, 0, w, h); var all = 0; var hit = 0
        for (y in 0 until h) for (x in 0 until w) if (p[y * w + x] ushr 24 > 60) { all++; if (text.any { it.contains(x + .5f, y + .5f) }) hit++ }
        return if (all == 0) 0f else hit / all.toFloat() }
    /**
     * A wide mask can hide a line of writing inside it. A line that is mostly under the mask goes only together with the thing that carries it
     * (a bottle and its label): the line lies within that thing and the mask takes most of the thing. An owner's name in a corner has no such thing.
     */
    fun wipesText(mask: Bitmap, text: List<RectF>, things: () -> List<RectF>): Boolean { if (textShare(mask, text) > MOSTLY_TEXT) return true; val w = mask.width; val h = mask.height; val p = IntArray(w * h); mask.getPixels(p, 0, w, 0, 0, w, h)
        fun under(r: RectF): Float { var n = 0; var hit = 0; for (y in max(0, r.top.toInt()) until min(h, r.bottom.toInt() + 1)) for (x in max(0, r.left.toInt()) until min(w, r.right.toInt() + 1)) { n++; if (p[y * w + x] ushr 24 > 60) hit++ }; return if (n == 0) 0f else hit / n.toFloat() }
        val hit = text.filter { under(it) > .4f }; if (hit.isEmpty()) return false; val T = things(); return hit.any { t -> T.none { o -> RectF(o).run { inset(-t.height() * .5f, -t.height() * .5f); contains(t) } && t.width() * t.height() < .5f * o.width() * o.height() && under(o) > .45f } } }
    /** Something pasted over writing changes what the picture says. */
    fun covers(r: RectF, text: List<RectF>): Boolean = text.any { t -> RectF(t).run { intersect(r) && width() * height() > .15f * t.width() * t.height() } }
}
