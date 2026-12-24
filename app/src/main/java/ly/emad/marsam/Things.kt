package ly.emad.marsam

import ai.onnxruntime.OnnxTensor
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import ly.emad.marsam.Models.array
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class Thing(val kind: Int, val sure: Float, val box: RectF, label: String? = null) { val name = label ?: Things.NAMES[kind]; val person get() = kind == 0 }

/** What is in the photo (YOLOX-tiny), and the exact outline of the one under the finger (SlimSAM). */
object Things {
    val NAMES = listOf("شخص", "دراجة", "سيارة", "دراجة نارية", "طائرة", "حافلة", "قطار", "شاحنة", "قارب", "إشارة مرور", "صنبور إطفاء", "لافتة توقف", "عدّاد موقف", "مقعد", "طائر", "قطة", "كلب", "حصان", "خروف", "بقرة", "فيل", "دب", "حمار وحشي", "زرافة", "حقيبة ظهر", "مظلة", "حقيبة يد", "ربطة عنق", "حقيبة سفر", "قرص طائر", "زلاجات", "لوح تزلج", "كرة", "طائرة ورقية", "مضرب", "قفاز", "لوح تزحلق", "لوح أمواج", "مضرب تنس", "قارورة", "كأس", "كوب", "شوكة", "سكين", "ملعقة", "وعاء", "موزة", "تفاحة", "شطيرة", "برتقالة", "بروكلي", "جزرة", "نقانق", "بيتزا", "كعكة محلاة", "كعكة", "كرسي", "أريكة", "نبتة", "سرير", "طاولة", "مرحاض", "شاشة", "حاسوب محمول", "فأرة", "جهاز تحكم", "لوحة مفاتيح", "هاتف", "ميكروويف", "فرن", "محمصة", "مغسلة", "ثلاجة", "كتاب", "ساعة", "مزهرية", "مقص", "دمية", "مجفف شعر", "فرشاة أسنان")
    fun find(c: Context, im: Bitmap, least: Float = .35f): List<Thing> {
        val S = 416; val r = min(S / im.width.toFloat(), S / im.height.toFloat()); val w = max(1, (im.width * r).toInt()); val h = max(1, (im.height * r).toInt()); val p = IntArray(w * h); Pic.shrink(im, w, h).getPixels(p, 0, w, 0, 0, w, h); val n = S * S; val f = FloatArray(3 * n) { 114f }
        for (y in 0 until h) for (x in 0 until w) { val v = p[y * w + x]; val i = y * S + x; f[i] = (v and 255).toFloat(); f[n + i] = (v shr 8 and 255).toFloat(); f[2 * n + i] = (v shr 16 and 255).toFloat() }
        val o = Models.use(c, Models.Net.THINGS) { s -> Models.floats(f, 1, 3, S.toLong(), S.toLong()).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { (it[0] as OnnxTensor).array() } } }
        val all = ArrayList<Thing>(); var i = 0
        for (st in intArrayOf(8, 16, 32)) { val g = S / st; for (y in 0 until g) for (x in 0 until g) { val b = i++ * 85; val obj = o[b + 4]; if (obj < least) continue; var k = 0; for (j in 1 until 80) if (o[b + 5 + j] > o[b + 5 + k]) k = j; val s = obj * o[b + 5 + k]; if (s < least) continue
            val cx = (o[b] + x) * st; val cy = (o[b + 1] + y) * st; val W = exp(o[b + 2]) * st; val H = exp(o[b + 3]) * st; all += Thing(k, s, RectF(max(0f, (cx - W / 2) / r), max(0f, (cy - H / 2) / r), min(im.width.toFloat(), (cx + W / 2) / r), min(im.height.toFloat(), (cy + H / 2) / r))) } }
        val out = ArrayList<Thing>(); for (a in all.sortedByDescending { it.sure }) if (out.none { iou(it.box, a.box) > (if (it.kind == a.kind) .5f else .85f) }) out += a
        return out.filter { it.box.width() > 4 && it.box.height() > 4 }.take(20)
    }
    fun iou(a: RectF, b: RectF): Float { val i = RectF(a); if (!i.intersect(b)) return 0f; val s = i.width() * i.height(); return s / (a.width() * a.height() + b.width() * b.height() - s) }

    /** A picture the outline finder (MobileSAM) has looked at; each tap after that is quick. */
    class Seen(val w: Int, val h: Int, val k: Float, val emb: FloatArray)
    fun look(c: Context, im: Bitmap): Seen {
        val S = 1024; val k = S / max(im.width, im.height).toFloat(); val w = (im.width * k).roundToInt(); val h = (im.height * k).roundToInt(); val p = IntArray(w * h); (if (k < 1f) Pic.shrink(im, w, h) else Bitmap.createScaledBitmap(im, w, h, true)).getPixels(p, 0, w, 0, 0, w, h); val f = FloatArray(3 * p.size)
        for (i in p.indices) { val v = p[i]; f[3 * i] = (v shr 16 and 255).toFloat(); f[3 * i + 1] = (v shr 8 and 255).toFloat(); f[3 * i + 2] = (v and 255).toFloat() }
        return Models.use(c, Models.Net.LOOK) { s -> Models.floats(f, h.toLong(), w.toLong(), 3).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { r -> Seen(im.width, im.height, k, (r[0] as OnnxTensor).array()) } } }
    }
    /** What one tap can mean, from the part to the whole; [at] is the likeliest. */
    class Outlines(val s: Seen, val low: List<FloatArray>, val at: Int, val tap: PointF?) { fun mask(i: Int = at): Bitmap = spread(s, low[i], tap) }
    /** Points in the picture's pixels: 1 = part of it, 0 = not part of it; 2 and 3 = the corners of a box. */
    fun outlines(c: Context, s: Seen, at: List<Pair<PointF, Int>>): Outlines {
        val all = if (at.any { it.second == 2 }) at else at + (PointF(0f, 0f) to -1); val n = all.size.toLong(); val pts = FloatArray(all.size * 2) { i -> all[i / 2].first.let { if (i % 2 == 0) it.x else it.y } * s.k }; val lab = FloatArray(all.size) { all[it].second.toFloat() }
        val (low, iou) = Models.use(c, Models.Net.CUT) { q -> Models.floats(pts, 1, n, 2).use { a -> Models.floats(lab, 1, n).use { b -> Models.floats(s.emb, 1, 256, 64, 64).use { e -> Models.floats(FloatArray(65536), 1, 1, 256, 256).use { p -> Models.floats(floatArrayOf(0f), 1).use { z -> Models.floats(floatArrayOf((s.h * s.k / 4).roundToInt().toFloat(), (s.w * s.k / 4).roundToInt().toFloat()), 2).use { o ->
            q.run(mapOf("image_embeddings" to e, "point_coords" to a, "point_labels" to b, "mask_input" to p, "has_mask_input" to z, "orig_im_size" to o)).use { r -> val v = (r.get("iou_predictions").get() as OnnxTensor).array(); val f = (r.get("low_res_masks").get() as OnnxTensor).floatBuffer; List(v.size) { i -> FloatArray(65536) { f.get(i * 65536 + it) } } to v } } } } } } } }
        val best = iou.indices.maxBy { iou[it] }; val tap = at.firstOrNull { it.second == 1 }?.first; fun size(i: Int) = low[i].count { it > 0f }
        // from small to large, without two that are nearly the same
        val keep = ArrayList<Int>(); for (i in low.indices.sortedWith(compareBy({ if (it == best) 0 else 1 }, { -iou[it] }))) { val a = size(i); if (a < 12 || i != best && iou[i] < .5f) continue; if (keep.none { k -> val b = size(k); min(a, b) > .8f * max(a, b) }) keep += i }; if (keep.isEmpty()) keep += best; keep.sortBy { size(it) }
        return Outlines(s, keep.map { low[it] }, keep.indexOf(best).coerceAtLeast(0), tap)
    }
    fun outline(c: Context, s: Seen, at: List<Pair<PointF, Int>>): Bitmap = outlines(c, s, at).mask()
    private fun spread(s: Seen, m: FloatArray, tap: PointF?): Bitmap {
        // 256 -> picture: values are blended before the cut, so edges stay smooth
        val W = s.w; val H = s.h; val out = IntArray(W * H); val z = s.k / 4f
        for (y in 0 until H) { val v = ((y + .5f) * z - .5f).coerceIn(0f, 255f); val y0 = v.toInt(); val y1 = min(255, y0 + 1); val fy = v - y0; for (x in 0 until W) { val u = ((x + .5f) * z - .5f).coerceIn(0f, 255f); val x0 = u.toInt(); val x1 = min(255, x0 + 1); val fx = u - x0
            val a = (m[y0 * 256 + x0] * (1 - fx) + m[y0 * 256 + x1] * fx) * (1 - fy) + (m[y1 * 256 + x0] * (1 - fx) + m[y1 * 256 + x1] * fx) * fy; if (a > 0f) out[y * W + x] = -1 } }
        if (tap != null) onlyPiece(out, W, H, tap.x.toInt().coerceIn(0, W - 1), tap.y.toInt().coerceIn(0, H - 1))
        return Pic.blank(W, H).also { it.setPixels(out, 0, W, 0, 0, W, H) }
    }
    /** Keeps the piece under the finger; if the finger is off the outline, everything stays. */
    private fun onlyPiece(a: IntArray, w: Int, h: Int, x: Int, y: Int) { if (a[y * w + x] == 0) return; val q = IntArray(a.size); var i = 0; var e = 0; val seen = BooleanArray(a.size); q[e++] = y * w + x; seen[y * w + x] = true
        while (i < e) { val p = q[i++]; val X = p % w; if (X > 0 && !seen[p - 1] && a[p - 1] != 0) { seen[p - 1] = true; q[e++] = p - 1 }; if (X < w - 1 && !seen[p + 1] && a[p + 1] != 0) { seen[p + 1] = true; q[e++] = p + 1 }; if (p >= w && !seen[p - w] && a[p - w] != 0) { seen[p - w] = true; q[e++] = p - w }; if (p < a.size - w && !seen[p + w] && a[p + w] != 0) { seen[p + w] = true; q[e++] = p + w } }
        for (k in a.indices) if (!seen[k]) a[k] = 0 }
}
/** Small tools for see-through masks (alpha = chosen). */
object Mask {
    fun bounds(m: Bitmap): android.graphics.Rect? { val w = m.width; val h = m.height; val row = IntArray(w); var x0 = w; var y0 = h; var x1 = -1; var y1 = -1; for (y in 0 until h) { m.getPixels(row, 0, w, 0, y, w, 1); for (x in 0 until w) if (row[x] ushr 24 > 60) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y } }; return if (x1 < 0) null else android.graphics.Rect(x0, y0, x1 + 1, y1 + 1) }
    fun share(m: Bitmap): Float { val p = IntArray(m.width * m.height); m.getPixels(p, 0, m.width, 0, 0, m.width, m.height); return p.count { it ushr 24 > 60 } / p.size.toFloat() }
    /** Wider by [r] all round, so the thing's own edge and thin shadow go with it. */
    fun grow(m: Bitmap, r: Int): Bitmap { if (r < 1) return Pic.like(m); val w = m.width; val h = m.height; val p = IntArray(w * h); m.getPixels(p, 0, w, 0, 0, w, h); val a = IntArray(w * h)
        for (y in 0 until h) { var last = -99999; for (x in 0 until w) { if (p[y * w + x] ushr 24 > 60) last = x; if (x - last <= r) a[y * w + x] = 1 }; last = 99999999; for (x in w - 1 downTo 0) { if (p[y * w + x] ushr 24 > 60) last = x; if (last - x <= r) a[y * w + x] = 1 } }
        val o = IntArray(w * h); for (x in 0 until w) { var last = -99999; for (y in 0 until h) { if (a[y * w + x] == 1) last = y; if (y - last <= r) o[y * w + x] = -1 }; last = 99999999; for (y in h - 1 downTo 0) { if (a[y * w + x] == 1) last = y; if (last - y <= r) o[y * w + x] = -1 } }
        return Pic.blank(w, h).also { it.setPixels(o, 0, w, 0, 0, w, h) } }
}
