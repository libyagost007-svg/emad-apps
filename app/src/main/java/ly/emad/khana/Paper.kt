package ly.emad.khana

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * تجهيز صورة الورقة قبل القراءة: نلقوا حدود الورقة ونعدّلوها (المتصوّرة بزاوية)، ونسقّموا الميلان، ونساووا الإضاءة باش الورق يولّي أبيض.
 * warped: كانت متصوّرة بزاوية. design: خلفية ملوّنة (كرت، إعلان) مش ورقة بيضاء. tilt: الميلان اللي انسقّم بالدرجات. noise: خشونة الصورة.
 */
class Paper(val px: Px, val warped: Boolean, val design: Boolean, val tilt: Float, val noise: Float, val contrast: Float, val sharp: Float) {
    companion object {
        fun of(b: Bitmap): Paper {
            var p = Px(b)
            val q = quad(p); val warped = q != null
            if (q != null) p = warp(p, q)
            var design = false
            val bg = light(p)
            if (bg == null) design = true else if (bg.any { it != null }) p = even(p, bg.requireNoNulls(), tilesW(p))
            var tilt = 0f
            if (!design || warped) { tilt = skew(p); if (abs(tilt) >= .12f) p = rotate(p, tilt) else tilt = 0f }
            val n = noise(p); val (c, s) = quality(p)
            return Paper(p, warped, design, tilt, n, c, s)
        }

        // ---------- حدود الورقة ----------

        /** زوايا الورقة (علوي يسار، علوي يمين، سفلي يمين، سفلي يسار) لو الصورة فيها طاولة ولا خلفية حواليها. null = الورقة مالية الصورة. */
        fun quad(p: Px): FloatArray? {
            val k = max(1, max(p.w, p.h) / 420); val w = p.w / k; val h = p.h / k; if (w < 40 || h < 40) return null
            val g = IntArray(w * h) { i -> val x = i % w * k; val y = i / w * k; var s = 0; var n = 0; for (yy in y until min(p.h, y + k) step max(1, k / 3)) for (xx in x until min(p.w, x + k) step max(1, k / 3)) { val c = p.at(xx, yy)
                // الورقة فاتحة وقليلة اللون: ننقّصوا من قيمة الألوان القوية (خشب، سجاد)
                val r = c shr 16 and 255; val gg = c shr 8 and 255; val bb = c and 255; s += lum(c) - (max(r, max(gg, bb)) - min(r, min(gg, bb))) / 2; n++ }; (s / n).coerceIn(0, 255) }
            val hist = IntArray(256); g.forEach { hist[it]++ }
            val t = otsu(hist, w * h)
            val on = BooleanArray(w * h) { g[it] > t }
            // نسدّوا الكلام داخل الورقة (إغلاق 5)
            val closed = erode(dilate(on, w, h, 3), w, h, 3)
            val seen = IntArray(w * h); var best = 0; var bestN = 0; var id = 0; val st = IntArray(w * h)
            for (i in closed.indices) { if (!closed[i] || seen[i] != 0) continue; id++; var sp = 0; st[sp++] = i; seen[i] = id; var n = 0
                while (sp > 0) { val c = st[--sp]; n++; val x = c % w; val y = c / w
                    if (x > 0 && closed[c - 1] && seen[c - 1] == 0) { seen[c - 1] = id; st[sp++] = c - 1 }; if (x < w - 1 && closed[c + 1] && seen[c + 1] == 0) { seen[c + 1] = id; st[sp++] = c + 1 }
                    if (y > 0 && closed[c - w] && seen[c - w] == 0) { seen[c - w] = id; st[sp++] = c - w }; if (y < h - 1 && closed[c + w] && seen[c + w] == 0) { seen[c + w] = id; st[sp++] = c + w } }
                if (n > bestN) { bestN = n; best = id } }
            if (bestN < w * h * .2f) return null
            // اللي برّا الورقة لازم يكون فعلًا خلفية: أغمق بوضوح
            var ins = 0L; var outS = 0L; var outN = 0
            for (i in g.indices) if (seen[i] == best) ins += g[i] else if (i % w < w * .04 || i % w > w * .96 || i / w < h * .04 || i / w > h * .96) { outS += g[i]; outN++ }
            if (outN < (w + h) * .15f || ins / bestN - outS / max(1, outN) < 28) return null
            val l = ArrayList<FloatArray>(); val r = ArrayList<FloatArray>(); val tp = ArrayList<FloatArray>(); val bt = ArrayList<FloatArray>()
            for (y in 0 until h) { var a = -1; var z = -1; for (x in 0 until w) if (seen[y * w + x] == best) { if (a < 0) a = x; z = x }; if (a >= 0) { l += floatArrayOf(y.toFloat(), a.toFloat()); r += floatArrayOf(y.toFloat(), z + 1f) } }
            for (x in 0 until w) { var a = -1; var z = -1; for (y in 0 until h) if (seen[y * w + x] == best) { if (a < 0) a = y; z = y }; if (a >= 0) { tp += floatArrayOf(x.toFloat(), a.toFloat()); bt += floatArrayOf(x.toFloat(), z + 1f) } }
            val L = fitLine(l) ?: return null; val R = fitLine(r) ?: return null; val T = fitLine(tp) ?: return null; val B = fitLine(bt) ?: return null
            // x = a + b*y  و  y = c + d*x
            fun cross(v: FloatArray, u: FloatArray): FloatArray { val x = (v[0] + v[1] * u[0]) / (1 - v[1] * u[1]); return floatArrayOf(x, u[0] + u[1] * x) }
            val c = listOf(cross(L, T), cross(R, T), cross(R, B), cross(L, B)); val q = FloatArray(8) { c[it / 2][it % 2] }
            var area = 0f; for (i in 0..3) { val j = (i + 1) % 4; area += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1] }; area = abs(area) / 2
            if (area < w * h * .2f || bestN / area < .9f || bestN / area > 1.1f) return null
            for (i in 0..3) { val a = c[i]; val o = c[(i + 1) % 4]; val z = c[(i + 3) % 4]; val ang = Math.toDegrees(abs(atan2(((o[0] - a[0]) * (z[1] - a[1]) - (o[1] - a[1]) * (z[0] - a[0])).toDouble(), ((o[0] - a[0]) * (z[0] - a[0]) + (o[1] - a[1]) * (z[1] - a[1])).toDouble()))); if (ang !in 62.0..118.0) return null }
            // داخل الصورة، والورقة مالية الصورة تقريبًا = ما نلمسوهاش
            for (i in q.indices) { val m = if (i % 2 == 0) w else h; if (q[i] < -m * .06f || q[i] > m * 1.06f) return null; q[i] = q[i].coerceIn(0f, m.toFloat()) }
            if (area > w * h * .985f) return null
            // نقصّوا شعرة من الحافة باش ظل الطاولة ما يدخلش
            val cx = (0..3).sumOf { q[it * 2].toDouble() }.toFloat() / 4; val cy = (0..3).sumOf { q[it * 2 + 1].toDouble() }.toFloat() / 4
            for (i in 0..3) { val dx = cx - q[i * 2]; val dy = cy - q[i * 2 + 1]; q[i * 2] = (q[i * 2] + if (dx > 0) 1f else -1f) * k; q[i * 2 + 1] = (q[i * 2 + 1] + if (dy > 0) 1f else -1f) * k }
            return q
        }

        private fun otsu(h: IntArray, n: Int): Int { var sum = 0.0; for (i in 0..255) sum += i.toDouble() * h[i]; var sb = 0.0; var wb = 0; var best = 0.0; var t = 127
            for (i in 0..255) { wb += h[i]; if (wb == 0) continue; val wf = n - wb; if (wf == 0) break; sb += i.toDouble() * h[i]; val d = sb / wb - (sum - sb) / wf; val v = wb.toDouble() * wf * d * d; if (v > best) { best = v; t = i } }; return t }
        private fun dilate(a: BooleanArray, w: Int, h: Int, r: Int): BooleanArray = box(a, w, h, r) { it > 0 }
        private fun erode(a: BooleanArray, w: Int, h: Int, r: Int): BooleanArray { val inv = BooleanArray(a.size) { !a[it] }; val d = box(inv, w, h, r) { it > 0 }; return BooleanArray(a.size) { !d[it] } }
        private inline fun box(a: BooleanArray, w: Int, h: Int, r: Int, f: (Int) -> Boolean): BooleanArray {
            val s = IntArray((w + 1) * (h + 1)); for (y in 0 until h) { var row = 0; for (x in 0 until w) { if (a[y * w + x]) row++; s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + row } }
            return BooleanArray(w * h) { i -> val x = i % w; val y = i / w; val x0 = max(0, x - r); val y0 = max(0, y - r); val x1 = min(w, x + r + 1); val y1 = min(h, y + r + 1); f(s[y1 * (w + 1) + x1] - s[y0 * (w + 1) + x1] - s[y1 * (w + 1) + x0] + s[y0 * (w + 1) + x0]) } }

        /** خط v = a + b*u يتجاهل النقاط الشاذة (أصابع، حافة مطوية). */
        private fun fitLine(pts: List<FloatArray>): FloatArray? {
            if (pts.size < 20) return null; var s = pts.subList((pts.size * .08f).toInt(), (pts.size * .92f).toInt())
            var best: FloatArray? = null; var bn = 0; val rnd = java.util.Random(5); val tol = 1.6f
            repeat(120) { val p = s[rnd.nextInt(s.size)]; val q = s[rnd.nextInt(s.size)]; if (abs(p[0] - q[0]) < s.size * .2f) return@repeat; val b = (q[1] - p[1]) / (q[0] - p[0]); val a = p[1] - b * p[0]; if (abs(b) > .6f) return@repeat
                val n = s.count { abs(it[1] - a - b * it[0]) < tol }; if (n > bn) { bn = n; best = floatArrayOf(a, b) } }
            val m = best ?: return null; if (bn < s.size * .45f) return null
            s = s.filter { abs(it[1] - m[0] - m[1] * it[0]) < tol }; val mu = s.map { it[0] }.average(); val mv = s.map { it[1] }.average(); var num = 0.0; var den = 0.0; for (p in s) { num += (p[0] - mu) * (p[1] - mv); den += (p[0] - mu) * (p[0] - mu) }
            val b = if (den == 0.0) 0.0 else num / den; return floatArrayOf((mv - b * mu).toFloat(), b.toFloat())
        }

        // ---------- التعديل ----------

        fun warp(p: Px, q: FloatArray): Px {
            fun d(i: Int, j: Int) = hypot(q[i * 2] - q[j * 2], q[i * 2 + 1] - q[j * 2 + 1])
            var w = max(d(0, 1), d(3, 2)); var h = max(d(0, 3), d(1, 2))
            // قريب من A4: نردّوه A4 بالضبط (التصوير بزاوية يقصّر الطول)
            val r = max(w, h) / min(w, h); if (r in 1.28f..1.56f) { if (h > w) h = w * 1.4142f else w = h * 1.4142f }
            val k = if (max(w, h) > 2600) 2600 / max(w, h) else 1f; val W = (w * k).roundToInt(); val H = (h * k).roundToInt()
            val m = homography(floatArrayOf(0f, 0f, W.toFloat(), 0f, W.toFloat(), H.toFloat(), 0f, H.toFloat()), q)
            return sample(p, W, H) { x, y, o -> val z = m[6] * x + m[7] * y + 1; o[0] = (m[0] * x + m[1] * y + m[2]) / z; o[1] = (m[3] * x + m[4] * y + m[5]) / z }
        }

        private inline fun sample(p: Px, W: Int, H: Int, f: (Float, Float, FloatArray) -> Unit): Px {
            val out = IntArray(W * H); val o = FloatArray(2)
            for (y in 0 until H) for (x in 0 until W) {
                f(x + .5f, y + .5f, o); val sx = o[0] - .5f; val sy = o[1] - .5f
                if (sx < -1 || sy < -1 || sx > p.w || sy > p.h) { out[y * W + x] = -1; continue }
                val x0 = sx.toInt().coerceIn(0, p.w - 1); val y0 = sy.toInt().coerceIn(0, p.h - 1); val x1 = min(p.w - 1, x0 + 1); val y1 = min(p.h - 1, y0 + 1); val ax = (sx - x0).coerceIn(0f, 1f); val ay = (sy - y0).coerceIn(0f, 1f)
                val a = p.at(x0, y0); val b = p.at(x1, y0); val c = p.at(x0, y1); val d = p.at(x1, y1); var v = 0xFF shl 24
                var s = 16; while (s >= 0) { val t = (a shr s and 255) * (1 - ax) + (b shr s and 255) * ax; val u = (c shr s and 255) * (1 - ax) + (d shr s and 255) * ax; v = v or ((t * (1 - ay) + u * ay + .5f).toInt() shl s); s -= 8 }
                out[y * W + x] = v }
            return Px(W, H, out)
        }

        /** مصفوفة تنقل مستطيل المخرج لزوايا الأصل. */
        private fun homography(a: FloatArray, b: FloatArray): FloatArray {
            val m = Array(8) { DoubleArray(9) }
            for (i in 0..3) { val x = a[i * 2].toDouble(); val y = a[i * 2 + 1].toDouble(); val u = b[i * 2].toDouble(); val v = b[i * 2 + 1].toDouble()
                m[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u); m[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v) }
            for (c in 0..7) { var piv = c; for (r in c..7) if (abs(m[r][c]) > abs(m[piv][c])) piv = r; val t = m[c]; m[c] = m[piv]; m[piv] = t; for (r in 0..7) if (r != c) { val f = m[r][c] / m[c][c]; for (k in c..8) m[r][k] -= f * m[c][k] } }
            return FloatArray(8) { (m[it][8] / m[it][it]).toFloat() }
        }

        // ---------- الإضاءة ----------

        private const val T = 32
        private fun tilesW(p: Px) = (p.w + T - 1) / T

        /** لون الورق في كل مربع. null كله = خلفية ملوّنة. قائمة فاضية القيم = الورق أبيض أصلًا وما يحتاجش. */
        private fun light(p: Px): Array<IntArray?>? {
            val gw = tilesW(p); val gh = (p.h + T - 1) / T; val col = Array(gw * gh) { i ->
                val x0 = i % gw * T; val y0 = i / gw * T; val cs = ArrayList<Int>(300); for (y in y0 until min(p.h, y0 + T) step 2) for (x in x0 until min(p.w, x0 + T) step 2) cs += p.at(x, y)
                cs.sortBy { lum(it) }; val s = cs.subList((cs.size * .6f).toInt(), max((cs.size * .6f).toInt() + 1, (cs.size * .95f).toInt())); val o = IntArray(3); for (c in s) { o[0] += c shr 16 and 255; o[1] += c shr 8 and 255; o[2] += c and 255 }; IntArray(3) { o[it] / s.size } }
            fun l(c: IntArray) = (c[0] * 30 + c[1] * 59 + c[2] * 11) / 100
            // ورق = فاتح مقارنة بأفتح مكان قريب منه (الظل يتغير بالشوية، والمستطيل الملوّن يتغير مرة وحدة)
            val ls = IntArray(col.size) { l(col[it]) }; val R = max(3, gw / 6)
            val near = IntArray(ls.size) { i -> val x = i % gw; val y = i / gw; val v = ArrayList<Int>(); for (yy in max(0, y - R)..min(gh - 1, y + R)) for (xx in max(0, x - R)..min(gw - 1, x + R)) v += ls[yy * gw + xx]; v.sort(); v[(v.size * .85f).toInt()] }
            fun sat(c: IntArray) = c.max() - c.min()
            val ms = col.indices.map { sat(col[it]) }.sorted()[col.size / 2]
            val ok = BooleanArray(ls.size) { ls[it] > near[it] * .8f && ls[it] > 70 && sat(col[it]) < ms + 28 }
            val paper = ok.count { it }; if (paper < ls.size * .45f) return null
            val med = ls.indices.filter { ok[it] }.map { ls[it] }.sorted(); val m = med[med.size / 2]
            val ref = IntArray(3); var n = 0; for (i in col.indices) if (ok[i]) { for (c in 0..2) ref[c] += col[i][c]; n++ }; for (c in 0..2) ref[c] /= max(1, n)
            if (ref.max() - ref.min() > 70 || m < 90) return null // ورقة ملوّنة فعلًا
            if (med[(med.size * .05f).toInt()] >= 250) return arrayOfNulls<IntArray>(col.size)
            // المربعات المغطية (صور، مستطيلات): ناخذوا لون الورق من الجيران
            val out = arrayOfNulls<IntArray>(col.size); for (i in col.indices) if (ok[i]) out[i] = col[i]
            var left = out.count { it == null }; while (left > 0) { val add = ArrayList<Pair<Int, IntArray>>()
                for (i in out.indices) if (out[i] == null) { val x = i % gw; val y = i / gw; val s = IntArray(3); var k = 0; for (yy in max(0, y - 1)..min(gh - 1, y + 1)) for (xx in max(0, x - 1)..min(gw - 1, x + 1)) out[yy * gw + xx]?.let { for (c in 0..2) s[c] += it[c]; k++ }; if (k > 0) add += i to IntArray(3) { s[it] / k } }
                if (add.isEmpty()) break; add.forEach { out[it.first] = it.second }; left -= add.size }
            // تنعيم
            return Array(out.size) { i -> val x = i % gw; val y = i / gw; val s = IntArray(3); var k = 0; for (yy in max(0, y - 1)..min(gh - 1, y + 1)) for (xx in max(0, x - 1)..min(gw - 1, x + 1)) { val o = out[yy * gw + xx] ?: continue; for (c in 0..2) s[c] += o[c]; k++ }; IntArray(3) { s[it] / max(1, k) } }
        }

        private fun even(p: Px, bg: Array<IntArray>, gw: Int): Px {
            val gh = bg.size / gw; val o = IntArray(p.w * p.h); val f = FloatArray(3)
            for (y in 0 until p.h) { val fy = (y.toFloat() / T - .5f).coerceIn(0f, gh - 1f); val y0 = fy.toInt(); val y1 = min(gh - 1, y0 + 1); val ay = fy - y0
                for (x in 0 until p.w) { val fx = (x.toFloat() / T - .5f).coerceIn(0f, gw - 1f); val x0 = fx.toInt(); val x1 = min(gw - 1, x0 + 1); val ax = fx - x0
                    val a = bg[y0 * gw + x0]; val b = bg[y0 * gw + x1]; val c = bg[y1 * gw + x0]; val d = bg[y1 * gw + x1]
                    for (i in 0..2) f[i] = max(40f, (a[i] * (1 - ax) + b[i] * ax) * (1 - ay) + (c[i] * (1 - ax) + d[i] * ax) * ay)
                    val v = p.at(x, y); o[y * p.w + x] = (0xFF shl 24) or (min(255, ((v shr 16 and 255) * 259 / f[0]).toInt()) shl 16) or (min(255, ((v shr 8 and 255) * 259 / f[1]).toInt()) shl 8) or min(255, ((v and 255) * 259 / f[2]).toInt()) } }
            return Px(p.w, p.h, o)
        }

        // ---------- الميلان ----------

        /** زاوية الميلان بالدرجات: الزاوية اللي تخلّي صفوف الحبر أوضح. */
        fun skew(p: Px): Float {
            val k = max(1, p.w / 900); val pts = ArrayList<Int>(); val w = p.w / k; val h = p.h / k
            for (y in 1 until h - 1) for (x in 0 until w) { if (lum(p.at(x * k, y * k)) < 150) pts += y * 4096 + x }
            if (pts.size < 200) return 0f; val step = max(1, pts.size / 40000)
            fun score(a: Double): Double { val t = Math.tan(Math.toRadians(a)); val bins = IntArray(h * 2 + 2 * w); var i = 0; while (i < pts.size) { val v = pts[i]; val yy = (v / 4096 - (v % 4096) * t) * 2 + w; val b = yy.toInt(); if (b in bins.indices) bins[b]++; i += step }; var s = 0.0; for (j in 1 until bins.size) { val d = (bins[j] - bins[j - 1]).toDouble(); s += d * d }; return s }
            var best = 0.0; var bs = score(0.0) * 1.02; var a = -6.0; while (a <= 6.0) { val s = score(a); if (s > bs) { bs = s; best = a }; a += .25 }
            var f = best - .25; val c = best; bs = score(best) * if (best == 0.0) 1.02 else 1.0; while (f <= c + .25) { val s = score(f); if (s > bs) { bs = s; best = f }; f += .04 }
            return best.toFloat()
        }

        fun rotate(p: Px, deg: Float): Px { val a = Math.toRadians(deg.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat(); val cx = p.w / 2f; val cy = p.h / 2f
            return sample(p, p.w, p.h) { x, y, o -> val dx = x - cx; val dy = y - cy; o[0] = cx + dx * c - dy * s; o[1] = cy + dx * s + dy * c } }

        // ---------- الجودة ----------

        private fun noise(p: Px): Float { var s = 0.0; var n = 0; for (y in 1 until p.h - 1 step 7) for (x in 1 until p.w - 2 step 7) { val a = p.lumAt(x, y); val b = p.lumAt(x + 1, y); if (a > 190 && b > 190) { s += (a - b) * (a - b); n++ } }; return if (n < 50) 0f else sqrt(s / n / 2).toFloat() }

        /** (تباين الحبر 0..1، حدة الحواف 0..1). */
        private fun quality(p: Px): Pair<Float, Float> {
            val h = IntArray(256); var n = 0; val edge = ArrayList<Int>()
            for (y in 2 until p.h - 2 step 2) for (x in 2 until p.w - 3 step 2) { val a = p.lumAt(x, y); if (a < 215) { h[a]++; n++ } }
            if (n < 100) return 0f to 0f; var acc = 0; var dark = 0; while (dark < 255) { acc += h[dark]; if (acc > n / 5) break; dark++ }
            val th = (250 + dark) / 2; for (y in 2 until p.h - 2 step 3) for (x in 2 until p.w - 3) { val a = p.lumAt(x, y); val b = p.lumAt(x + 1, y); if ((a < th) != (b < th)) edge += abs(p.lumAt(x + 2, y) - p.lumAt(x - 1, y)) }
            edge.sort(); val e = if (edge.isEmpty()) 0 else edge[edge.size / 2]
            return (250 - dark) / 250f to (e / max(1f, 250f - dark)).coerceIn(0f, 1f)
        }
    }
}
