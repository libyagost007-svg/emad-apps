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
    /** What was measured; the rule below it has no other input, so it can be tested on its own. */
    class Facts(val w: Int, val h: Int, val lines: Int, val textArea: Float, val pageSure: Float, val paper: Float, val failed: Boolean = false)
    fun rule(f: Facts): String? = when {
        f.failed -> "تعذّر فحص الصورة"
        f.lines >= 3 -> "فيها ${f.lines} أسطر مكتوبة"
        f.textArea > .035f -> "تشغل الكتابة جزءًا كبيرًا منها"
        f.lines >= 1 && f.pageSure > .5f -> "فيها ورقة مكتوبة"
        f.paper > .55f -> "خلفيتها تشبه الورق"
        f.lines >= 1 && min(f.w, f.h) < 420 -> "جزء صغير فيه كتابة"
        min(f.w, f.h) < 96 -> "الصورة أصغر من أن تُفحص"
        else -> null
    }
    /** Share of the picture that is flat, bright and almost colourless, the way paper is. */
    fun paper(b: Bitmap): Float { val s = Pic.fit(b, 320); val w = s.width; val h = s.height; val p = IntArray(w * h); s.getPixels(p, 0, w, 0, 0, w, h); var n = 0
        val l = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; val hist = IntArray(256); for (v in l) hist[v]++; var k = p.size / 20; var top = 255; while (top > 0 && k > 0) k -= hist[top--]
        if (top < 90) return 0f
        for (y in 1 until h - 1) for (x in 1 until w - 1) { val i = y * w + x; val r = p[i] shr 16 and 255; val g = p[i] shr 8 and 255; val bl = p[i] and 255; val mx = max(r, max(g, bl)); val mn = min(r, min(g, bl)); if (l[i] > top * .72f && mx - mn < mx * .2f && abs(l[i] - l[i + 1]) < 7 && abs(l[i] - l[i + w]) < 7 && abs(l[i] - l[i - 1]) < 7 && abs(l[i] - l[i - w]) < 7) n++ }
        return n / p.size.toFloat() }
    fun look(c: Context, im: Bitmap): Kind = try {
        // once as it is, and once with faint writing brought out: a pale stamp or pencil line counts too
        val z = Reader.zones(c, im) + Reader.zones(c, Pic.like(im).also { Core.clean(it, 1) }, 1280, .62f)
        val keep = ArrayList<Reader.Zone>(); for (a in z.sortedByDescending { it.score }) if (keep.none { RectF(it.box).run { intersect(a.box) && width() * height() > .4f * min(a.area, it.area) } }) keep += a
        val q = Core.page(im); val area = keep.sumOf { it.area.toDouble() }.toFloat() / (im.width.toFloat() * im.height)
        val f = Facts(im.width, im.height, keep.size, area, q[8], paper(im)); val why = rule(f); android.util.Log.i("MARSAM", "gate lines=${f.lines} area=$area page=${q[8]} paper=${f.paper} -> ${why ?: "photo"}")
        Kind(why != null, why ?: "صورة عادية", keep.map { it.box }, if (q[8] > .3f) q.copyOf(8) else null)
    } catch (e: Throwable) { android.util.Log.w("MARSAM", "gate failed", e); Kind(true, rule(Facts(0, 0, 0, 0f, 0f, 0f, true))!!, emptyList(), null) }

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
