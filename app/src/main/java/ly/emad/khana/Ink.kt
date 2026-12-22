package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

fun lum(c: Int) = ((c shr 16 and 255) * 30 + (c shr 8 and 255) * 59 + (c and 255) * 11) / 100

/** بكسلات صفحة في مصفوفة وحدة، أسرع بكثير من getPixel. */
class Px(val w: Int, val h: Int, val px: IntArray) {
    constructor(b: Bitmap) : this(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })
    fun at(x: Int, y: Int) = px[y * w + x]
    fun lumAt(x: Int, y: Int) = lum(px[y * w + x])
    fun bitmap(): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(px, 0, w, 0, 0, w, h) }
    fun copy() = Px(w, h, px.copyOf())
    fun clampX(x: Int) = x.coerceIn(0, w - 1)
    fun clampY(y: Int) = y.coerceIn(0, h - 1)
}

/** قناع حبر: قيمة بين 0 و1 لكل بكسل (1 = حبر كامل). */
class Mask(val w: Int, val h: Int, val a: FloatArray) {
    fun at(x: Int, y: Int) = a[y * w + x]
    /** حدود الحبر داخل القناع. */
    fun ink(th: Float = .35f): RectF? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) for (x in 0 until w) if (a[y * w + x] > th) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        return if (r < 0) null else RectF(l.toFloat(), t.toFloat(), (r + 1).toFloat(), (b + 1).toFloat())
    }
    fun crop(r: RectF): Mask {
        val l = r.left.toInt().coerceIn(0, w - 1); val t = r.top.toInt().coerceIn(0, h - 1)
        val cw = (r.right.toInt() - l).coerceIn(1, w - l); val ch = (r.bottom.toInt() - t).coerceIn(1, h - t)
        val o = FloatArray(cw * ch); for (y in 0 until ch) System.arraycopy(a, (t + y) * w + l, o, y * cw, cw)
        return Mask(cw, ch, o)
    }
    /** تصغير/تكبير بمتوسط المساحة. */
    fun resize(nw: Int, nh: Int): Mask {
        val o = FloatArray(nw * nh); val sx = w.toFloat() / nw; val sy = h.toFloat() / nh
        for (y in 0 until nh) for (x in 0 until nw) {
            val x0 = x * sx; val x1 = (x + 1) * sx; val y0 = y * sy; val y1 = (y + 1) * sy
            var s = 0f; var n = 0f
            var yy = y0.toInt(); while (yy < y1 && yy < h) { var xx = x0.toInt(); while (xx < x1 && xx < w) { s += a[yy * w + xx]; n++; xx++ }; yy++ }
            o[y * nw + x] = if (n > 0) s / n else a[min(h - 1, y0.toInt()) * w + min(w - 1, x0.toInt())]
        }
        return Mask(nw, nh, o)
    }
    fun area() = a.sum()
    /** نسبة البكسلات النص-نص (حواف ناعمة) للحبر الكامل: تقيس قداش الكتابة مغبّشة. */
    fun soft(): Float { var s = 0; var f = 0; for (v in a) { if (v > .8f) f++ else if (v > .2f) s++ }; return if (f == 0) 0f else s.toFloat() / f }
    fun blur(): Mask {
        val o = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (dy in -1..1) for (dx in -1..1) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h) { s += a[yy * w + xx] * if (dx == 0 && dy == 0) 2 else 1; n += if (dx == 0 && dy == 0) 2 else 1 } }
            o[y * w + x] = s / n
        }
        return Mask(w, h, o)
    }
}

object Ink {
    /** متوسط لون الورقة حوالين مستطيل (حلقة برّا حدوده)، مع استبعاد الحبر. */
    fun ringColor(p: Px, r: RectF, pad: Int = 3, width: Int = 4): Int {
        val l = (r.left - pad - width).toInt(); val t = (r.top - pad - width).toInt(); val rr = (r.right + pad + width).toInt(); val b = (r.bottom + pad + width).toInt()
        val cols = ArrayList<Int>()
        for (y in t..b) for (x in l..rr) {
            if (x < 0 || y < 0 || x >= p.w || y >= p.h) continue
            val inside = x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad
            if (!inside) cols.add(p.at(x, y))
        }
        if (cols.isEmpty()) return Color.WHITE
        cols.sortBy { lum(it) }
        // الأفتح هي الورقة: ناخذوا الوسيط من النص الفاتح
        val top = cols.subList(cols.size / 3, cols.size)
        return top[top.size / 2]
    }

    /** أغمق لون حبر حقيقي في المستطيل (متوسط أغمق البكسلات). */
    fun inkColor(p: Px, r: RectF, bg: Int): Int {
        val bl = lum(bg); val list = ArrayList<Int>()
        forEach(p, r) { _, _, c -> if (lum(c) < bl - 40) list.add(c) }
        if (list.isEmpty()) return 0xFF222222.toInt()
        list.sortBy { lum(it) }; val dark = list.subList(0, max(1, list.size / 3))
        var rs = 0L; var gs = 0L; var bs = 0L; for (c in dark) { rs += c shr 16 and 255; gs += c shr 8 and 255; bs += c and 255 }
        val n = dark.size
        return Color.rgb((rs / n).toInt(), (gs / n).toInt(), (bs / n).toInt())
    }

    inline fun forEach(p: Px, r: RectF, f: (Int, Int, Int) -> Unit) {
        val l = max(0, r.left.toInt()); val t = max(0, r.top.toInt()); val rr = min(p.w, r.right.roundToInt()); val b = min(p.h, r.bottom.roundToInt())
        for (y in t until b) for (x in l until rr) f(x, y, p.at(x, y))
    }

    /** قناع الحبر في مستطيل: 0 = ورقة، 1 = نفس غمقة الحبر. */
    fun mask(p: Px, r: RectF, bg: Int, ink: Int): Mask {
        val l = max(0, r.left.toInt()); val t = max(0, r.top.toInt()); val rr = min(p.w, r.right.roundToInt()); val b = min(p.h, r.bottom.roundToInt())
        val w = max(1, rr - l); val h = max(1, b - t); val a = FloatArray(w * h)
        val bl = lum(bg).toFloat(); val il = lum(ink).toFloat(); val span = max(30f, bl - il)
        for (y in 0 until h) for (x in 0 until w) {
            val xx = l + x; val yy = t + y; if (xx >= p.w || yy >= p.h) continue
            a[y * w + x] = ((bl - p.lumAt(xx, yy)) / span).coerceIn(0f, 1f)
        }
        return Mask(w, h, a)
    }

    /** حدود الحبر الحقيقي داخل مستطيل (الكلمة من قراية النص أوسع شوية من الحروف). */
    fun tight(p: Px, r: RectF, bg: Int): RectF? {
        val bl = lum(bg); val th = bl - max(45, (bl - 0) / 4)
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var rr = -1; var b = -1
        forEach(p, r) { x, y, c -> if (lum(c) < th) { if (x < l) l = x; if (x > rr) rr = x; if (y < t) t = y; if (y > b) b = y } }
        return if (rr < 0) null else RectF(l.toFloat(), t.toFloat(), (rr + 1).toFloat(), (b + 1).toFloat())
    }

    /** خشونة الورقة (انحراف الإضاءة): نستعملوها باش الممسوح ما يطلعش ناعم زيادة على ورقة متصوّرة. */
    fun noise(p: Px, r: RectF, pad: Int = 3): Float {
        val l = (r.left - pad - 4).toInt(); val t = (r.top - pad - 4).toInt(); val rr = (r.right + pad + 4).toInt(); val b = (r.bottom + pad + 4).toInt()
        val vals = ArrayList<Int>()
        for (y in t..b) for (x in l..rr) {
            if (x < 0 || y < 0 || x >= p.w || y >= p.h) continue
            val inside = x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad
            if (!inside) vals.add(p.lumAt(x, y))
        }
        if (vals.size < 8) return 0f
        vals.sort(); val paper = vals.subList(vals.size / 3, vals.size) // بس الورقة، من غير حبر الجيران
        var s = 0.0; var s2 = 0.0; for (v in paper) { s += v; s2 += v.toDouble() * v }
        val m = s / paper.size; val v = s2 / paper.size - m * m
        return sqrt(max(0.0, v)).toFloat().coerceAtMost(8f)
    }
}
