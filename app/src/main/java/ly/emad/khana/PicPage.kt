package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal var DEBUG = false
private val TIMES = Regex("(?<=\\d)[Xx](?=\\d)")
/** كم نقطة لكل حرف. */
private val DOTS = mapOf('ب' to 1, 'ت' to 2, 'ث' to 3, 'ج' to 1, 'خ' to 1, 'ذ' to 1, 'ز' to 1, 'ش' to 3, 'ض' to 1, 'ظ' to 1, 'غ' to 1, 'ف' to 1, 'ق' to 2, 'ن' to 1, 'ي' to 2, 'ة' to 2, 'ئ' to 1)
/** حروف من غير نقاط، واللي زيها بنقاط. */
private val TWINS = mapOf('ح' to "جخ", 'ر' to "ز", 'د' to "ذ", 'س' to "ش", 'ص' to "ض", 'ط' to "ظ", 'ع' to "غ", 'ه' to "ة", 'ى' to "ي")
/** ترقيم يلتصق بالرقم من برّا وما هوش منه. */
private const val EDGE = ".,،؛;:()[]«»\"'"
/** علامة الكلمة اللي ما انقرتش. */
const val GAP = "[؟]"
/** خطوط المستندات العادية: تتقدّم على خطوط الزينة لما يتقاربوا. */
private val PLAIN = setOf("naskh", "sans", "amiri", "scheherazade", "vazir", "plex", "cairo", "tajawal", "almarai", "lateef", "markazi", "mada", "kufi")

/**
 * صورة صفحة → عناصرها (DPage): الخطوط والجداول من الرسم نفسه، والكلام سطر سطر وخانة خانة، والشعارات والأختام صور في مكانها.
 * اللي ما ينقراش (خط يد، توقيع، كلام مخربش) يقعد صورة زي ما هو، ما ينكتبش كلام غلط مكانه.
 */
class PicPage(private val c: Context, src: Bitmap, private val ptW: Float? = null, private val check: () -> Unit = {}) {
    val paper = Paper.of(src)
    private val p = paper.px; private val w = p.w; private val h = p.h
    /** نقطة لكل بكسل: A4 لو النسبة قريبة منه. */
    val wPt: Float; val hPt: Float; private val k: Float

    /** كلمة مقروية: conf من 0 إلى 100. */
    class Word(var text: String, val box: IntArray, var conf: Float, val rtl: Boolean, var sure: Boolean = true)
    /** سطر كلام في الصورة قبل وبعد القراءة. box: حدود الحبر [يسار، فوق، يمين، تحت]. */
    class Text(val box: IntArray, var comps: List<Comp>, var words: List<Word> = emptyList()) { var rtl = true; var conf = 0f; var asPic = false; var big = false; var fromAi = false }
    /** كتلة حبر متصلة. */
    class Comp(val id: Int, var l: Int, var t: Int, var r: Int, var b: Int, var n: Int) { val w get() = r - l; val h get() = b - t; val cx get() = (l + r) / 2; val cy get() = (t + b) / 2 }

    val texts = ArrayList<Text>()
    /** نتيجة القراءة: متوسط الثقة، وعدد الكلمات، والمش أكيدة، واللي انقعدت صورة. */
    var meanConf = 0f; private set
    var unsure = 0; private set
    var unread = 0; private set
    val wordCount get() = texts.filter { !it.asPic }.sumOf { it.words.size }

    init {
        val r = max(w, h) / min(w, h).toFloat()
        if (ptW != null) wPt = ptW else if (r in 1.36f..1.47f) wPt = if (h > w) 595.3f else 841.9f else if (paper.design || r > 1.55f || r < 1.2f) wPt = min(595.3f, max(200f, 595.3f * if (w >= h) 1f else w.toFloat() / h * 1.414f)) else wPt = if (h > w) 595.3f else 700f
        k = wPt / w; hPt = if (ptW == null && r in 1.36f..1.47f) (if (h > w) 841.9f else 595.3f) else h * k
    }

    // ================= الخطوة 1: الحبر والمستطيلات الملوّنة =================

    private class Rect4(val l: Int, val t: Int, val r: Int, val b: Int, val color: Int)
    private val fills = ArrayList<Rect4>()
    /** لون الخلفية تحت كل بكسل: مستطيل ملوّن، ولا مربعات (تصميم)، ولا أبيض. */
    private lateinit var bg: IntArray
    /** بعد كل بكسل عن خلفيته 0..255. */
    private lateinit var d: ByteArray
    private fun dist(a: Int, b: Int) = max(abs((a shr 16 and 255) - (b shr 16 and 255)), max(abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255))))
    private fun ink(i: Int) = d[i].toInt() and 255
    private var inkT = 60

    private fun background() {
        bg = IntArray(w * h) { -1 }
        if (paper.design) tiles()
        else rects()
        d = ByteArray(w * h) { min(255, dist(p.px[it], bg[it])).toByte() }
        // حد الحبر: نص بعد الحبر الغامق عن الخلفية (باش الكلام الفاتح ينحسب)
        val hist = IntArray(256); for (i in 0 until w * h step 3) hist[ink(i)]++
        var n = 0; for (v in 40..255) n += hist[v]; var acc = 0; var hi = 255; while (hi > 40) { acc += hist[hi]; if (acc > n * .25f) break; hi-- }
        inkT = (hi * .42f).roundToInt().coerceIn(max(26, (paper.noise * 4).toInt()), 110)
    }

    /** مستطيلات بلون واحد (رأس جدول، شريط عنوان). */
    private fun rects() {
        val s = 2; val gw = w / s; val gh = h / s; val seen = BooleanArray(gw * gh); val st = IntArray(gw * gh)
        fun at(i: Int) = p.px[(i / gw * s) * w + i % gw * s]
        for (i0 in 0 until gw * gh) {
            if (seen[i0]) continue; val c0 = at(i0)
            if (dist(c0, -1) < if (paper.warped || paper.noise > 2) 18 else 9) { seen[i0] = true; continue }
            // بذرة من منطقة ناعمة بس
            val x0 = i0 % gw; val y0 = i0 / gw; if (x0 + 3 >= gw || y0 + 3 >= gh || dist(at(i0 + 3), c0) > 8 || dist(at(i0 + 3 * gw), c0) > 8 || dist(at(i0 + 3 * gw + 3), c0) > 8) continue
            var sp = 0; st[sp++] = i0; seen[i0] = true; var n = 0; var l = x0; var r = x0; var t = y0; var b = y0; val sum = LongArray(3); val visited = ArrayList<Int>()
            while (sp > 0) { val i = st[--sp]; val x = i % gw; val y = i / gw; val v = at(i); n++; visited += i; sum[0] += (v shr 16 and 255).toLong(); sum[1] += (v shr 8 and 255).toLong(); sum[2] += (v and 255).toLong(); l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y)
                fun go(j: Int) { if (!seen[j] && dist(at(j), v) < 10 && dist(at(j), c0) < 26) { seen[j] = true; st[sp++] = j } }
                if (x > 0) go(i - 1); if (x < gw - 1) go(i + 1); if (y > 0) go(i - gw); if (y < gh - 1) go(i + gw) }
            val bw = r - l + 1; val bh = b - t + 1; if (bw < 14 || bh < 8 || n < bw * bh * .5f || n < 260) continue
            // حوافه لازم تكون مستقيمة: أول وآخر بكسل في أغلب الصفوف والأعمدة على الحد
            val lo = IntArray(bh) { gw }; val hi = IntArray(bh) { -1 }; val up = IntArray(bw) { gh }; val dn = IntArray(bw) { -1 }
            for (i in visited) { val x = i % gw; val y = i / gw; lo[y - t] = min(lo[y - t], x); hi[y - t] = max(hi[y - t], x); up[x - l] = min(up[x - l], y); dn[x - l] = max(dn[x - l], y) }
            if (lo.count { it <= l + 2 } < bh * .8f || hi.count { it >= r - 2 } < bh * .8f || up.count { it <= t + 2 } < bw * .8f || dn.count { it >= b - 2 } < bw * .8f) continue
            val col = (0xFF shl 24) or ((sum[0] / n).toInt() shl 16) or ((sum[1] / n).toInt() shl 8) or (sum[2] / n).toInt()
            fills += Rect4(l * s, t * s, min(w, (r + 1) * s), min(h, (b + 1) * s), col)
        }
        fills.sortByDescending { (it.r - it.l) * (it.b - it.t) }
        for (f in fills) for (y in f.t until f.b) for (x in f.l until f.r) bg[y * w + x] = f.color
        // حافة المستطيل ناعمة: بكسل ولا اثنين برّا يبانوا حبر. ناخذوا الخلفية الأقرب للون البكسل من الجهتين
        for (f in fills) for (o in 1..2) { fun fix(x: Int, y: Int) { if (x in 0 until w && y in 0 until h) { val i = y * w + x; val v = p.px[i]; if (dist(v, f.color) < 60 || mid(v, f.color, bg[i])) bg[i] = v } }
            for (y in f.t - 2 until f.b + 2) { fix(f.l - o, y); fix(f.r - 1 + o, y); fix(f.l - 1 + o, y); fix(f.r - o, y) }; for (x in f.l - 2 until f.r + 2) { fix(x, f.t - o); fix(x, f.b - 1 + o); fix(x, f.t - 1 + o); fix(x, f.b - o) } }
    }
    /** هل اللون بين الاثنين (حافة ناعمة بينهم)؟ */
    private fun mid(v: Int, a: Int, b: Int): Boolean { for (s in intArrayOf(16, 8, 0)) { val x = v shr s and 255; val u = a shr s and 255; val z = b shr s and 255; if (x < min(u, z) - 8 || x > max(u, z) + 8) return false }; return true }

    /** خلفية تصميم: اللون الغالب حوالين كل مربع. */
    private fun tiles() {
        val T = 16; val gw = (w + T - 1) / T; val gh = (h + T - 1) / T; val R = max(2, w / 26 / T)
        val hs = Array(gw * gh) { i -> val m = HashMap<Int, IntArray>(); for (y in i / gw * T until min(h, i / gw * T + T) step 2) for (x in i % gw * T until min(w, i % gw * T + T) step 2) { val v = p.at(x, y); val q = (v shr 20 and 15 shl 8) or (v shr 12 and 15 shl 4) or (v shr 4 and 15); val a = m.getOrPut(q) { IntArray(4) }; a[0]++; a[1] += v shr 16 and 255; a[2] += v shr 8 and 255; a[3] += v and 255 }; m }
        val col = IntArray(gw * gh) { i -> val m = HashMap<Int, IntArray>(); val cx = i % gw; val cy = i / gw
            for (y in max(0, cy - R)..min(gh - 1, cy + R)) for (x in max(0, cx - R)..min(gw - 1, cx + R)) for ((q, a) in hs[y * gw + x]) { val o = m.getOrPut(q) { IntArray(4) }; for (j in 0..3) o[j] += a[j] }
            val b = m.values.maxByOrNull { it[0] }!!; (0xFF shl 24) or (b[1] / b[0] shl 16) or (b[2] / b[0] shl 8) or (b[3] / b[0]) }
        for (y in 0 until h) for (x in 0 until w) bg[y * w + x] = col[y / T * gw + x / T]
    }

    // ================= الخطوة 2: الخطوط المرسومة =================

    private val segs = ArrayList<Seg>()
    private lateinit var on: BooleanArray

    private fun rules() {
        on = BooleanArray(w * h) { ink(it) > inkT }
        val low = max(16, (paper.noise * 3.5f).toInt())
        // داخل المستطيلات الغامقة الحدود تكون بلون قريب، فنقيسوا بحد أوطى
        val soft = BooleanArray(w * h) { ink(it) > min(inkT, low + 8) }
        val minH = max(40, w / 24); val kill = ArrayList<IntArray>()
        val hz = lines(soft, true, minH); val vt = lines(soft, false, 22)
        // خط قصير لازم يكون بروحه: لو لاصق في كتلة أطول منه فهو مدّة حرف ولا جزء من ختم
        val lone = HashMap<IntArray, Boolean>()
        fun alone(q: IntArray): Boolean = lone.getOrPut(q) { val tall = q[5] / 10 + 5; val m = blob(q); m[3] - m[1] <= tall + 2 }
        val vk = vt.filter { v -> val len = v[3] - v[1]; len > w / 12 || hz.count { q -> v[4] > q[0] - 8 && v[4] < q[2] + 8 && (abs(q[4] - v[1]) < 7 || abs(q[4] - v[3]) < 7) } >= 2 || len > 34 && vt.any { o -> o !== v && abs(o[4] - v[4]) < 4 && (abs(o[1] - v[3]) < 10 || abs(o[3] - v[1]) < 10) && o[3] - o[1] > 34 } }
        val hk = hz.filter { q -> val len = q[2] - q[0]; len >= w / 5 || vk.count { v -> (abs(v[4] - q[0]) < 8 || abs(v[4] - q[2]) < 8 || v[4] in q[0]..q[2]) && q[4] > v[1] - 8 && q[4] < v[3] + 8 } >= 2 || alone(q) }
        for (q in hk) { segs += Seg(true, q[4] / 1f * k + k / 2, q[0] * k, q[2] * k, pen(q, true)); kill += q }
        for (q in vk) { segs += Seg(false, q[4] / 1f * k + k / 2, q[1] * k, q[3] * k, pen(q, false)); kill += q }
        // المكان اللي مرّ منه الخط يتشال، والحرف اللي يقطعه يقعد (سماكة الخط بس)
        for (q in kill) for (y in max(0, q[1] - 1)..min(h - 1, q[3])) for (x in max(0, q[0] - 1)..min(w - 1, q[2])) {
            val i = y * w + x; val hzt = q[2] - q[0] > q[3] - q[1]
            // حرف يعدّي فوق الخط وتحته: ما يتقطعش
            val cross = if (hzt) q[1] > 3 && q[3] < h - 4 && on[(q[1] - 3) * w + x] && on[(q[3] + 3) * w + x] else q[0] > 3 && q[2] < w - 4 && on[y * w + q[0] - 3] && on[y * w + q[2] + 3]
            if (!cross) on[i] = false }
    }

    /** حدود الكتلة المتصلة اللي فيها الخط (نوقفوا لو كبرت). */
    private fun blob(q: IntArray): IntArray {
        val seen = HashSet<Int>(); val st = ArrayDeque<Int>(); val m = intArrayOf(w, h, 0, 0); val y = q[4]
        for (x in q[0] until q[2]) for (dy in -1..1) { val yy = y + dy; if (yy in 0 until h && x in 0 until w && on[yy * w + x] && seen.add(yy * w + x)) st.add(yy * w + x) }
        while (st.isNotEmpty() && seen.size < 60000) { val i = st.removeLast(); val x = i % w; val yy = i / w; m[0] = min(m[0], x); m[1] = min(m[1], yy); m[2] = max(m[2], x + 1); m[3] = max(m[3], yy + 1)
            for (dy in -1..1) for (dx in -1..1) { val nx = x + dx; val ny = yy + dy; if (nx in 0 until w && ny in 0 until h) { val j = ny * w + nx; if (on[j] && seen.add(j)) st.add(j) } } }
        return m
    }

    private fun pen(q: IntArray, hz: Boolean): Pen {
        val cs = ArrayList<Int>(); val th = q[5]
        if (hz) for (x in q[0] until q[2] step max(1, (q[2] - q[0]) / 60)) { var b = -1; var bd = -1; for (y in q[1]..min(h - 1, q[3])) if (ink(y * w + x) > bd) { bd = ink(y * w + x); b = p.at(x, y) }; cs += b }
        else for (y in q[1] until q[3] step max(1, (q[3] - q[1]) / 60)) { var b = -1; var bd = -1; for (x in q[0]..min(w - 1, q[2])) if (ink(y * w + x) > bd) { bd = ink(y * w + x); b = p.at(x, y) }; cs += b }
        cs.sortBy { lum(it) }; val c = cs[cs.size / 3]
        return Pen(max(.25f, th / 10f * k).coerceAtMost(6f), snap(c))
    }

    /** خطوط طويلة رقيقة: يرجّع [يسار، فوق، يمين، تحت، المنتصف، السمك×10]. */
    private fun lines(m: BooleanArray, hz: Boolean, minLen: Int): List<IntArray> {
        val W = if (hz) w else h; val H = if (hz) h else w
        fun at(u: Int, v: Int) = if (hz) m[v * w + u] else m[u * w + v]
        val runs = ArrayList<IntArray>() // u0,u1,v
        val need = if (hz) minLen else minLen
        for (v in 0 until H) { var u = 0; while (u < W) { if (!at(u, v)) { u++; continue }; var e = u; var gap = 0; var x = u; while (x + 1 < W && gap <= 2) { x++; if (at(x, v)) { e = x; gap = 0 } else gap++ }
            if (e - u + 1 >= need / 2) runs += intArrayOf(u, e, v); u = e + 1 } }
        // نجمعوا القطع المتلاصقة في صفوف متتالية (خط مايل شوية)
        val par = IntArray(runs.size) { it }; fun f(x: Int): Int { var y = x; while (par[y] != y) y = par[y]; par[x] = y; return y }
        val byV = runs.indices.groupBy { runs[it][2] }
        for ((v, a) in byV) for (o in 1..2) for (j in byV[v + o] ?: continue) for (i in a) { val r = runs[i]; val s = runs[j]; if (min(r[1], s[1]) - max(r[0], s[0]) > -4) par[f(i)] = f(j) }
        val out = ArrayList<IntArray>()
        for ((_, ix) in runs.indices.groupBy { f(it) }) {
            val g = ix.map { runs[it] }; val u0 = g.minOf { it[0] }; val u1 = g.maxOf { it[1] }; val v0 = g.minOf { it[2] }; val v1 = g.maxOf { it[2] }; val len = u1 - u0 + 1
            if (len < minLen || v1 - v0 > max(9, len / 40 + 6)) continue
            // السمك: وسيط عدد البكسلات في كل عمود
            val ths = ArrayList<Int>(); val mids = ArrayList<Int>(); var fr = 0; var probe = 0; val st = max(1, len / 80)
            var u = u0; while (u <= u1) { var n = 0; var s = 0; for (v in max(0, v0 - 2)..min(H - 1, v1 + 2)) if (at(u, v)) { n++; s += v }; probe++; if (n > 0) { ths += n; mids += s / n }
                // فاضي فوق وتحت؟ (الكلام ما يكونش هكي)
                if (n > 0) { val md = s / n; val a = md - n / 2 - 4; val b = md + n / 2 + 4; if (a >= 0 && b < H && !(at(u, a) && at(u, b))) fr++ }; u += st }
            if (ths.size < probe * .75f) continue; ths.sort(); val th = ths[ths.size / 2]; if (th > 9 || len < th * 9 || fr < ths.size * .7f) continue
            if (hz && len < w / 8) { // قصير: لازم يكون نظيف من فوق ومن تحت، وإلا ممكن مدّة حرف
                var touch = 0; var q = 0; var x = u0; while (x <= u1) { val md = mids[min(mids.size - 1, (x - u0) / st)]; q++; if (md - th - 3 >= 0 && at(x, md - th - 3) || md + th + 3 < H && at(x, md + th + 3)) touch++; x += st }; if (touch > q * .3f) continue }
            mids.sort(); val mid = mids[mids.size / 2]; val a = max(v0, mid - th - 2); val b = min(v1, mid + th + 2)
            var sum = 0f; var cnt = 0; u = u0; while (u <= u1) { var s = 0f; for (v in max(0, v0 - 2)..min(H - 1, v1 + 2)) s += if (hz) ink(v * w + u) else ink(u * w + v); sum += s; cnt++; u += st }
            var peak = 0f; u = u0; while (u <= u1) { var s = 0; for (v in v0..v1) s = max(s, if (hz) ink(v * w + u) else ink(u * w + v)); peak += s; u += st }
            val t10 = max(5f, sum / max(1f, peak) * 10).roundToInt()
            // كلام صغير مغبّش يبان شريط سميك، بس حبره يطلع وينزل. الخط المرسوم السميك حبره ثابت على طوله
            if (hz && len < w / 3 && t10 >= 45) { val iv = ArrayList<Int>(); for (x in u0..u1) { var m = 0; for (v in max(0, v0 - 1)..min(H - 1, v1 + 1)) m = max(m, ink(v * w + x)); iv += m }; iv.sort(); if (DEBUG) println("BAND th=${t10} len=$len p10=${iv[iv.size / 10]} p90=${iv[iv.size * 9 / 10]}"); if (iv[iv.size / 10] < iv[iv.size * 9 / 10] * .75f) continue }
            out += if (hz) intArrayOf(u0, min(a, v0), u1 + 1, max(b, v1), mid, t10) else intArrayOf(min(a, v0), u0, max(b, v1), u1 + 1, mid, t10)
        }
        return out
    }

    // ================= الخطوة 3: كتل الحبر: نقاط، كلام، صور =================

    private lateinit var label: IntArray
    private val comps = ArrayList<Comp>()
    private var em = 30f
    val pics = ArrayList<Pic>(); private val picBoxes = ArrayList<IntArray>()

    private fun components() {
        label = IntArray(w * h); val st = IntArray(w * h); var id = 0
        for (i0 in label.indices) { if (!on[i0] || label[i0] != 0) continue; id++; var sp = 0; st[sp++] = i0; label[i0] = id; val cp = Comp(id, i0 % w, i0 / w, i0 % w, i0 / w, 0)
            while (sp > 0) { val i = st[--sp]; val x = i % w; val y = i / w; cp.n++; if (x < cp.l) cp.l = x; if (x > cp.r) cp.r = x; if (y < cp.t) cp.t = y; if (y > cp.b) cp.b = y
                for (dy in -1..1) for (dx in -1..1) { val nx = x + dx; val ny = y + dy; if (nx in 0 until w && ny in 0 until h) { val j = ny * w + nx; if (on[j] && label[j] == 0) { label[j] = id; st[sp++] = j } } } }
            cp.r++; cp.b++; comps += cp }
        // حجم الكلام: وسيط طول الكتل المعقولة
        val hs = comps.filter { it.h in 9..(h / 12) && it.w >= 4 && it.n > 20 && it.w < w / 4 }.map { it.h }.sorted()
        em = if (hs.isEmpty()) w / 45f else (hs[hs.size / 2] * 1.65f).coerceIn(14f, w / 8f)
        comps.removeAll { it.n < max(3, (em * em * .0035f).toInt()) }
    }

    /** سطور منقّطة (....) ومتقطّعة: صف كتل صغيرة متساوية المسافات. */
    private fun leaders() {
        val dots = comps.filter { it.h <= max(3f, em * .17f) && it.w <= em * .5f }.sortedBy { it.cy }; val used = HashSet<Comp>(); var i = 0
        while (i < dots.size) {
            val y = dots[i].cy; val row = dots.subList(i, dots.size).takeWhile { it.cy - y <= max(2f, em * .08f) }.filter { it !in used }.sortedBy { it.l }; i++
            if (row.size < 7) continue; var a = 0
            while (a < row.size) { var e = a; while (e + 1 < row.size && row[e + 1].l - row[e].r <= em * .42f) e++
                if (e - a + 1 >= 7) { val g = row.subList(a, e + 1); val gaps = g.zipWithNext { x, z -> z.l - x.r }.sorted(); val m = gaps[gaps.size / 2]
                    if (gaps.count { abs(it - m) <= max(2, m / 3 + 1) } > gaps.size * .7f && g.last().r - g[0].l > em * 1.2f) {
                        used += g; val dash = g.map { it.w }.sorted()[g.size / 2] > g.map { it.h }.sorted()[g.size / 2] * 2.2f
                        val th = g.map { it.h }.sorted()[g.size / 2]; val cols = g.map { x -> darkest(x) }.sortedBy { lum(it) }
                        segs += Seg(true, g.map { it.cy }.sorted()[g.size / 2] * k, g[0].l * k, g.last().r * k, Pen(max(.5f, th * k), snap(cols[cols.size / 2]), if (dash) Dash.DASH else Dash.DOT)) } }
                a = e + 1 } }
        comps.removeAll(used)
    }
    private fun darkest(x: Comp): Int { var b = -1; var bd = -1; for (y in x.t until x.b) for (z in x.l until x.r) if (ink(y * w + z) > bd) { bd = ink(y * w + z); b = p.at(z, y) }; return b }

    /** الشعارات والأختام والصور: كتل أكبر بكثير من الكلام، ومعاها كل شي داخلها. */
    private fun pictures() {
        // في التصميم العناوين كبيرة عادي؛ الصورة هي الكتلة الكبيرة المليانة ولا المربّعة
        val big = comps.filter { c -> val lim = if (paper.design) 5f else 3.6f; c.h > em * lim && c.w > em * 1.2f || c.w > em * 7 && c.h > em * 2.6f || c.h > em * 2f && c.w > em * 1.6f && c.w < c.h * 2.5f && c.n > c.w * c.h * .5f }
        val bs = big.map { intArrayOf(it.l, it.t, it.r, it.b) }.toMutableList()
        fun hit(a: IntArray, b: IntArray, g: Int) = a[0] - g < b[2] && b[0] - g < a[2] && a[1] - g < b[3] && b[1] - g < a[3]
        var ch = true; while (ch) { ch = false; loop@ for (i in bs.indices) for (j in i + 1 until bs.size) if (hit(bs[i], bs[j], (em * .25f).toInt())) { val a = bs[i]; val b = bs[j]; bs[i] = intArrayOf(min(a[0], b[0]), min(a[1], b[1]), max(a[2], b[2]), max(a[3], b[3])); bs.removeAt(j); ch = true; break@loop } }
        // الكتل الصغيرة اللي داخل حدود الصورة تمشي معاها
        for (b in bs) { val ins = comps.filter { it.l >= b[0] - 2 && it.r <= b[2] + 2 && it.t >= b[1] - 2 && it.b <= b[3] + 2 }; comps.removeAll(ins.toSet()); picBoxes += b }
    }

    /** قصاصة شفافة: لون الورق يولّي شفاف، فالختم فوق الكلام ما يغطيهش. */
    private fun cut(b: IntArray, only: Set<Int>? = null): Pic {
        val pad = 3; val l = max(0, b[0] - pad); val t = max(0, b[1] - pad); val r = min(w, b[2] + pad); val bt = min(h, b[3] + pad); val W = r - l; val H = bt - t; val o = IntArray(W * H)
        for (y in 0 until H) for (x in 0 until W) { val i = (t + y) * w + l + x; val v = p.px[i]; val e = ink(i)
            if (only != null && label[i] !in only && (label[i] != 0 || !near(i, only))) continue
            val a = if (e >= 40) 255 else if (e <= 8) 0 else (e - 8) * 255 / 32
            o[y * W + x] = if (a == 0) 0 else { // نشيلوا أثر الورق من الحواف الناعمة
                var c = a shl 24; for (s in intArrayOf(16, 8, 0)) { val f = v shr s and 255; val g = bg[i] shr s and 255; c = c or ((((f - g) * 255f / a) + g).toInt().coerceIn(0, 255) shl s) }; c } }
        val bm = Bitmap.createBitmap(o, W, H, Bitmap.Config.ARGB_8888); val os = ByteArrayOutputStream(); bm.compress(Bitmap.CompressFormat.PNG, 100, os); bm.recycle()
        return Pic(l * k, t * k, W * k, H * k, os.toByteArray())
    }
    private fun near(i: Int, s: Set<Int>): Boolean { val x = i % w; val y = i / w; for (dy in -2..2) for (dx in -2..2) { val nx = x + dx; val ny = y + dy; if (nx in 0 until w && ny in 0 until h && label[ny * w + nx] in s && label[ny * w + nx] != 0) return true }; return false }

    // ================= الخطوة 4: تقسيم الكلام لأسطر =================

    /** كتل مكان واحد (خانة ولا الصفحة برّا الجداول) → أسطر، وكل سطر مقسوم عند الفراغات الواسعة. */
    private fun split(cs: List<Comp>): List<Text> {
        if (cs.isEmpty()) return emptyList(); val out = ArrayList<List<Comp>>()
        // حجم الكلام في المكان هذا
        fun size(l: List<Comp>): Float { val v = l.filter { it.h > em * .22f && it.n > 12 }.map { it.h }.sorted(); return if (v.isEmpty()) em else (v[v.size / 2] * 1.65f).coerceIn(em * .45f, em * 5f) }
        fun gapsY(l: List<Comp>, g: Float): List<List<Comp>> { val s = l.sortedBy { it.t }; val r = ArrayList<MutableList<Comp>>(); var b = -99999; for (c in s) { if (r.isEmpty() || c.t - b > g) { r += mutableListOf(c); b = c.b } else { r.last() += c; b = max(b, c.b) } }; return r }
        fun gapsX(l: List<Comp>, g: Float): List<List<Comp>> { val s = l.sortedBy { it.l }; val r = ArrayList<MutableList<Comp>>(); var b = -99999; for (c in s) { if (r.isEmpty() || c.l - b > g) { r += mutableListOf(c); b = c.r } else { r.last() += c; b = max(b, c.r) } }; return r }
        fun rec(l: List<Comp>, depth: Int) {
            if (l.isEmpty()) return; val e = size(l); val top = l.minOf { it.t }; val bot = l.maxOf { it.b }
            if (depth < 12) {
                var ys = gapsY(l, max(1f, e * .06f))
                // شريحة رقيقة (نقاط الحروف بس) ترجع للي أقرب لها
                if (ys.size > 1) { val m = ArrayList<MutableList<Comp>>(); for (s in ys) { val hh = s.maxOf { it.b } - s.minOf { it.t }; val pv = m.lastOrNull(); val gap = if (pv == null) 1e9f else (s.minOf { it.t } - pv.maxOf { it.b }).toFloat(); val ph = pv?.let { q -> q.maxOf { it.b } - q.minOf { it.t } } ?: 0
                        if (pv != null && gap < e * .42f && (hh < e * .36f || ph < e * .36f)) pv += s else m += s.toMutableList() }; ys = m }
                if (ys.size > 1) { ys.forEach { rec(it, depth + 1) }; return }
                // أعمدة: فراغ عمودي واضح في كتلة فيها أكثر من سطر
                val xs = gapsX(l, e * if (bot - top > e * 1.7f) 1.0f else 1.25f)
                if (xs.size > 1) { xs.forEach { rec(it, depth + 1) }; return }
                if (bot - top > e * 1.75f) { val cut = valley(l, e); if (cut.size > 1) { cut.forEach { rec(it, depth + 6) }; return } }
            }
            out += l
        }
        rec(cs, 0)
        return out.map { l -> Text(intArrayOf(l.minOf { it.l }, l.minOf { it.t }, l.maxOf { it.r }, l.maxOf { it.b }), l) }
    }

    /** أسطر متلاصقة (حروف نازلة تلمس اللي تحتها): نقطعوا عند أقل حبر بين السطور. */
    private fun valley(l: List<Comp>, e: Float): List<List<Comp>> {
        val t = l.minOf { it.t }; val b = l.maxOf { it.b }; val pr = FloatArray(b - t)
        for (c in l) { val v = c.n / c.h.toFloat(); for (y in c.t until c.b) pr[y - t] += v }
        val r = max(1, (e * .16f).toInt()); val sm = FloatArray(pr.size) { i -> var s = 0f; var n = 0; for (j in max(0, i - r)..min(pr.size - 1, i + r)) { s += pr[j]; n++ }; s / n }
        // قمم الأسطر
        val peaks = ArrayList<Int>(); val md = (e * .85f).toInt(); val mx = sm.max()
        for (i in sm.indices.sortedByDescending { sm[it] }) { if (sm[i] < mx * .16f) break; if (peaks.none { abs(it - i) < md }) peaks += i }
        peaks.sort(); if (peaks.size < 2) return listOf(l)
        val cuts = ArrayList<Int>(); for (i in 0 until peaks.size - 1) { var bi = peaks[i]; for (y in peaks[i]..peaks[i + 1]) if (sm[y] < sm[bi]) bi = y; if (sm[bi] < min(sm[peaks[i]], sm[peaks[i + 1]]) * .72f) cuts += bi + t }
        if (cuts.isEmpty()) return listOf(l)
        val o = List(cuts.size + 1) { ArrayList<Comp>() }
        for (c in l) { // الكتلة للسطر اللي فيه أغلبها (النقطة للأقرب)
            var best = 0; var bv = -1e9f; for (i in o.indices) { val a = if (i == 0) t else cuts[i - 1]; val z = if (i == cuts.size) b else cuts[i]; val v = min(c.b, z) - max(c.t, a).toFloat(); if (v > bv) { bv = v; best = i } }; o[best] += c }
        return o.filter { it.isNotEmpty() }
    }

    // ================= الخطوة 5: القراءة =================

    /** صورة سطر نظيفة: حبره بس، أسود على أبيض، بطول يحبّه القارئ. */
    internal fun crop(t: Text, target: Float = 58f): Triple<Bitmap, Float, Int> {
        val ids = t.comps.mapTo(HashSet()) { it.id }; val l = max(0, t.box[0] - 2); val tp = max(0, t.box[1] - 2); val r = min(w, t.box[2] + 2); val b = min(h, t.box[3] + 2); val W = r - l; val H = b - tp
        val v = IntArray(W * H); val hist = IntArray(256); for (y in 0 until H) for (x in 0 until W) { val i = (tp + y) * w + l + x; val q = label[i]; if (q == 0 || q in ids) { v[y * W + x] = ink(i); if (q != 0) hist[ink(i)]++ } }
        var n = hist.sum(); var hi = 255; n /= 6; while (hi > 60 && n > 0) { n -= hist[hi]; hi-- }
        val lo = max(6, (paper.noise * 1.5f).toInt()); val span = max(30, hi - lo)
        val s = (target / H).coerceIn(.6f, 4f); val pad = 14; val nw = (W * s).roundToInt().coerceAtLeast(2); val nh = (H * s).roundToInt().coerceAtLeast(2)
        val o = IntArray((nw + pad * 2) * (nh + pad * 2)) { -1 }
        for (y in 0 until nh) for (x in 0 until nw) { // تكبير ناعم / متوسط مساحة
            val fx = ((x + .5f) / s - .5f).coerceIn(0f, W - 1f); val fy = ((y + .5f) / s - .5f).coerceIn(0f, H - 1f); val q: Float
            if (s >= .95f) { val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = min(W - 1, x0 + 1); val y1 = min(H - 1, y0 + 1); val ax = fx - x0; val ay = fy - y0; q = (v[y0 * W + x0] * (1 - ax) + v[y0 * W + x1] * ax) * (1 - ay) + (v[y1 * W + x0] * (1 - ax) + v[y1 * W + x1] * ax) * ay }
            else { val x0 = (x / s).toInt(); val y0 = (y / s).toInt(); val x1 = min(W, ((x + 1) / s).toInt() + 1); val y1 = min(H, ((y + 1) / s).toInt() + 1); var a = 0; var m = 0; for (yy in y0 until y1) for (xx in x0 until x1) { a += v[yy * W + xx]; m++ }; q = a.toFloat() / max(1, m) }
            val g = (255 - ((q - lo) * 255 / span)).toInt().coerceIn(0, 255); o[(y + pad) * (nw + pad * 2) + x + pad] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
        return Triple(Bitmap.createBitmap(o, nw + pad * 2, nh + pad * 2, Bitmap.Config.ARGB_8888), s, pad)
    }

    private fun mean(x: List<OWord>) = if (x.isEmpty()) 0f else (x.sumOf { it.conf.toDouble() * it.text.length } / x.sumOf { it.text.length }).toFloat()

    /** يقرا كتل سطر بقارئ معيّن ويرجّع الكلمات بحدودها في الصفحة. */
    private fun ocr(t: Text, target: Float, f: (Bitmap) -> List<OWord>): List<OWord> {
        val (bm, s, pad) = crop(t, target); val l = max(0, t.box[0] - 2); val tp = max(0, t.box[1] - 2)
        return try { f(bm).filter { it.text.isNotBlank() }.map { OWord(it.text, RectF((l + (it.box.left - pad) / s).coerceIn(0f, w - 1f), (tp + (it.box.top - pad) / s).coerceIn(0f, h - 1f), (l + (it.box.right - pad) / s).coerceIn(1f, w.toFloat()), (tp + (it.box.bottom - pad) / s).coerceIn(1f, h.toFloat())), it.conf) } } finally { bm.recycle() }
    }
    private fun latinIn(s: String) = s.any { it.isLetter() && !hasArabic(it.toString()) }
    private fun arabicIn(s: String) = s.any { it.isLetter() && hasArabic(it.toString()) }
    private fun eastern(s: String) = s.any { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }

    private fun read(t: Text) {
        check()
        var ws = ocr(t, 58f) { Ocr.words(c, it) }
        for (tg in floatArrayOf(40f, 76f)) if (mean(ws) < 72f) { val o = ocr(t, tg) { Ocr.words(c, it) }; if (mean(o) > mean(ws) + 4) ws = o }
        if (mean(ws) < 40f) for (f in listOf<(Bitmap) -> List<OWord>>({ Ocr.raw(c, it) }, { Ocr.arabic(c, it) }, { Ocr.arabic2(c, it) }, { Ocr.latin(c, it, false) })) { val o = ocr(t, 50f, f); if (mean(o) > mean(ws) + 6) ws = o }
        if (mean(ws) < 45f) { val o = byWord(t); if (mean(o) > mean(ws) + 8) ws = o }
        if (ws.isNotEmpty() && mean(ws) < 88f && ws.none { arabicIn(it.text) } && ws.any { latinIn(it.text) }) { val o = ocr(t, 50f) { Ocr.latin(c, it, false) }; if (mean(o) > mean(ws) + 2) ws = o }
        val ar = ws.count { arabicIn(it.text) }; val la = ws.count { latinIn(it.text) }
        // كلمة لاتينية وسط سطر عربي، ولا كلمة ما نعرفوهاش، ولا ضعيفة: نقروا السطر بقرّاء ثانيين وناخذوا أحسن قراءة لكل كلمة
        fun rank(x: String) = Lex.rank(c, x)
        fun odd(x: OWord) = if (latinIn(x.text)) ar > 0 || x.conf < 80 else arabicIn(x.text) && (x.conf < 80 || rank(x.text) == 0)
        if (ws.any { odd(it) }) {
            if (ar == 0 || ar < la) { val o = ocr(t, 58f) { Ocr.arabic(c, it) }; val oa = o.count { arabicIn(it.text) && rank(it.text) > 0 }; if (oa * 2 >= o.size && o.isNotEmpty() && mean(o) + 15 > mean(ws) && !(mean(ws) > 85 && la > 0)) ws = o }
            val alts = listOf(ocr(t, 58f) { Ocr.arabic(c, it) }, ocr(t, 44f) { Ocr.words(c, it) }, ocr(t, 58f) { Ocr.arabic2(c, it) }).filter { it.isNotEmpty() }
            fun sc(l: List<OWord>) = mean(l) + l.sumOf { x -> if (arabicIn(x.text)) (when (rank(x.text)) { 2 -> 20.0; 1 -> 12.0; else -> 0.0 }) else if (latinIn(x.text)) -8.0 else 0.0 }.toFloat() / l.size
            val out = ArrayList<OWord>(); val done = HashSet<OWord>()
            for (x in ws) {
                if (x in done) continue
                if (!odd(x)) { out += x; continue }
                var best = listOf(x); var bs = sc(best); var eat: List<OWord> = listOf(x)
                for (o in alts) {
                    val r = o.filter { y -> min(x.box.right, y.box.right) - max(x.box.left, y.box.left) > .5f * min(x.box.width(), y.box.width()) }; if (r.isEmpty()) continue
                    // قراءة وحدة تغطي كلمتين عندنا: ناخذوا الاثنين مع بعض
                    val l = r.minOf { it.box.left }; val rr = r.maxOf { it.box.right }
                    val cov = ws.filter { y -> y === x || y !in done && out.none { it === y } && min(rr, y.box.right) - max(l, y.box.left) > .6f * y.box.width() }
                    if (r.any { y -> y.text.any { it.isDigit() } } || cov.any { y -> y !== x && y.text.any { it.isDigit() } }) continue
                    val s0 = sc(cov); val s1 = sc(r); if (s1 > s0 + 4 && s1 > bs + 1) { best = r; bs = s1; eat = cov } }
                out += best; done += eat }
            ws = out
        }
        // كلمة لاتينية مش أكيدة وسط سطر عربي: نقروها بروحها بالقارئ العربي، وناخذوها لو طلعت كلمة معروفة
        if (ws.count { arabicIn(it.text) } > 0) ws = ws.map { x -> if (!latinIn(x.text) || arabicIn(x.text) || x.conf >= 86f) x else {
            val g = t.comps.filter { it.cx > x.box.left && it.cx < x.box.right }; if (g.isEmpty()) x else solo(Text(boxOf(g), g)).filter { arabicIn(it.text) && rank(it.text) > 0 }.maxByOrNull { it.conf } ?: x } }
        ws = latinSpans(t, ws)
        ws = ws.map { x -> // كلمة ما نعرفوهاش وقراءتها ضعيفة، وفيه كلمة شائعة وحدة تفرق عليها بنقطة: ناخذوها ونعلّموها بالأصفر
            if (arabicIn(x.text) && !latinIn(x.text) && x.conf < 84 && rank(x.text) == 0) Lex.near(c, x.text)?.let { OWord(it, x.box, 55f) } ?: OWord(x.text, x.box, min(x.conf, 61f)) else x }
        // كلمة مقسومة على اثنين (خط فراغاته واسعة): نلصقوها لو مع بعض كلمة شائعة والفراغ أضيق من فراغ الكلمات
        run { val gg = ws.zipWithNext { a, b -> a.box.left - b.box.right }.filter { it > 0 }.sorted(); val lim = if (gg.size < 4) em * .1f else gg[gg.size / 2] * .5f; val m = ArrayList<OWord>(); for (x in ws) { val q = m.lastOrNull(); val g = if (q == null) 1e9f else q.box.left - x.box.right
            if (q != null && g < lim && g > -em * .3f && arabicIn(q.text) && arabicIn(x.text) && q.text.last().isLetter() && rank(q.text + x.text) == 2) m[m.size - 1] = OWord(q.text + x.text, RectF(q.box).apply { union(x.box) }, max(min(q.conf, x.conf), 70f)) else m += x }; ws = m }
        // بقية حد الخانة على طرف السطر تنقرا «|»: مش من الكلام
        val bars = if (ws.size < 2) emptyList() else listOf(ws.first(), ws.last()).filter { it.text.all { ch -> ch in "|¦" } }
        if (bars.isNotEmpty()) { ws = ws - bars.toSet(); t.comps = t.comps.filter { q -> bars.none { q.cx >= it.box.left - 2 && q.cx <= it.box.right + 2 && q.w < em * .2f } }; if (t.comps.isNotEmpty()) boxOf(t.comps).copyInto(t.box) }
        val o = ws.map { Word(it.text, intArrayOf(it.box.left.roundToInt(), it.box.top.roundToInt(), it.box.right.roundToInt(), it.box.bottom.roundToInt()), it.conf, arabicIn(it.text)) }.toMutableList()
        t.rtl = o.any { it.rtl } && o.count { it.rtl } * 2 >= o.count { x -> x.text.any { it.isLetter() } }
        numbers(t, o); if (t.rtl) marks(t, o)
        for (x in o) if (!x.rtl) x.text = x.text.replace(TIMES, "×")
        o.forEach { dots(t, it) }
        t.words = order(o.filter { it.text.isNotBlank() }, t.rtl)
        if (DEBUG && o.isEmpty()) crop(t).first.compress(Bitmap.CompressFormat.PNG, 100, java.io.File("/tmp/empty_${t.box[0]}_${t.box[1]}.png").outputStream())
        t.conf = if (o.isEmpty()) 0f else (o.sumOf { it.conf.toDouble() * it.text.length } / max(1, o.sumOf { it.text.length })).toFloat()
    }

    /** ترتيب القراءة من مكان الكلمات في الصورة: السطر العربي من اليمين، والعبارة الإنجليزية جوّاه من اليسار (والعكس في السطر الإنجليزي). */
    private fun order(ws: List<Word>, rtl: Boolean): List<Word> {
        val s = ws.sortedBy { x -> (x.box[0] + x.box[2]) * if (rtl) -1 else 1 }; val r = ArrayList<Word>(); var i = 0
        fun odd(x: Word) = if (rtl) latinIn(x.text) && !x.rtl else x.rtl
        while (i < s.size) { var j = i; if (odd(s[i])) while (j + 1 < s.size && odd(s[j + 1])) j++; r += if (j > i) s.subList(i, j + 1).reversed() else listOf(s[i]); i = j + 1 }
        return r
    }
    private fun boxOf(g: List<Comp>) = intArrayOf(g.minOf { it.l }, g.minOf { it.t }, g.maxOf { it.r }, g.maxOf { it.b })
    /** كل قرايات كلمة بروحها. */
    private fun solo(t: Text): List<OWord> = listOf<Pair<Float, (Bitmap) -> List<OWord>>>(58f to { Ocr.arabic(c, it) }, 58f to { Ocr.arabic2(c, it) }, 58f to { Ocr.raw(c, it) }, 44f to { Ocr.raw(c, it) }, 58f to { Ocr.words(c, it) })
        .mapNotNull { (tg, f) -> val o = ocr(t, tg, f); if (o.isEmpty()) null else OWord(o.joinToString(" ") { it.text }, RectF(t.box[0].toFloat(), t.box[1].toFloat(), t.box[2].toFloat(), t.box[3].toFloat()), mean(o)) }

    /** القارئ رجّع السطر فاضي ولا مخربش: نقسموه كلمات من فراغاته ونقروا كل كلمة بروحها. */
    private fun byWord(t: Text): List<OWord> {
        val e = (t.box[3] - t.box[1]).toFloat(); val gs = ArrayList<MutableList<Comp>>(); var end = -9999
        for (q in t.comps.sortedBy { it.l }) { if (gs.isEmpty() || q.l - end > e * .16f) gs += mutableListOf(q) else gs.last() += q; end = max(end, q.r) }
        if (gs.size > 14) return emptyList()
        val o = gs.mapNotNull { g -> solo(Text(boxOf(g), g)).maxByOrNull { it.conf + if (arabicIn(it.text)) Lex.rank(c, it.text) * 10f else 0f } }
        if (DEBUG) println("BYWORD ${o.map { it.text + it.conf.toInt() }}")
        return if (o.any { arabicIn(it.text) }) o.reversed() else o
    }

    /** الأرقام تنقرا مرة ثانية بقارئ الأرقام، ونعدّوا الحروف في الصورة: رقم من 3 كتل ما ينفعش ينقرا «0». */
    private fun numbers(t: Text, ws: MutableList<Word>) {
        val e = (t.box[3] - t.box[1]).toFloat(); val arab = ws.filter { it.rtl && !eastern(it.text) }
        // خانات من الرقم دخلت في مربع الكلمة العربية اللي جنبه («400 جم» انقرت «0 جم»): كتلة بطول الرقم وعلى سطره ولاصقة فيه ترجع له
        val own = t.comps.filterTo(HashSet()) { q -> ws.any { x -> !x.rtl && x.text.any { it.isDigit() } && q.cx > x.box[0] && q.cx < x.box[2] } }
        var more = true; while (more) { more = false
            for (q in t.comps) { if (q in own || q.h < em * .3f) continue
                if (own.any { o -> o.h > em * .3f && abs(o.b - q.b) < o.h * .14f && abs(o.t - q.t) < o.h * .14f && max(o.l - q.r, q.l - o.r) < o.h * .2f }) { own += q; more = true } } }
        val free = t.comps.filter { q -> q in own || arab.none { a -> min(a.box[2], q.r) - max(a.box[0], q.l) > .5f * q.w } }.sortedBy { it.l }
        val gs = ArrayList<MutableList<Comp>>(); var end = -9999
        for (q in free) { if (gs.isEmpty() || q.l - end > em * .75f || arab.any { it.box[0] >= end - 2 && it.box[2] <= q.l + 2 }) gs += mutableListOf(q) else gs.last() += q; end = max(end, q.r) }
        // رقم بفراغات (091 123 4567) ولا معادلة: كل كلمة بكتلها
        val one = gs.flatMap { g -> val o = ws.filter { x -> !x.rtl && g.any { q -> q.cx >= x.box[0] && q.cx <= x.box[2] } }
            if (o.size < 2) return@flatMap listOf(g)
            val m = g.groupBy { q -> o.minByOrNull { x -> if (q.cx < x.box[0]) x.box[0] - q.cx else if (q.cx > x.box[2]) q.cx - x.box[2] else 0 } }.values.map { it.toMutableList() }.sortedBy { l -> l.minOf { it.l } }
            // القارئ يقسم الرقم أحيانًا («2,54» و«5.250»): لو ما فيش فراغ كلمة بينهم يرجعوا واحد
            val r = ArrayList<MutableList<Comp>>(); for (l in m) { val q = r.lastOrNull(); if (q != null && l.minOf { it.l } - q.maxOf { it.r } < (l + q).maxOf { it.h } * .24f) q += l else r += l }; r }
        for (g in one) {
            val tall = g.filter { it.h > em * .3f }; if (tall.isEmpty()) continue
            val b = boxOf(g)
            val old = ws.filter { x -> !x.rtl && min(x.box[2], b[2]) - max(x.box[0], b[0]) > .4f * min(x.box[2] - x.box[0], b[2] - b[0]) }
            if (old.any { eastern(it.text) || latinIn(it.text) && it.conf > 75 }) continue
            if (old.isEmpty() && (tall.size < 2 && arab.isNotEmpty())) continue
            val sub = Text(b, g)
            val n = listOf(ocr(sub, 52f) { Ocr.latin(c, it, true) }, ocr(sub, 38f) { Ocr.latin(c, it, true) }).map { it.sortedBy { x -> x.box.left } }
            fun digits(s: String) = s.count { it.isDigit() }
            // كل رقم كتلة طويلة وحدة (الفواصل والنقاط أقصر، و% ثلاث كتل ولا وحدة)
            fun score(s: String, cf: Float): Float { val m = digits(s) + s.count { it in "/()+" }; val pc = s.count { it == '%' }; return cf - 22f * min(abs(m + pc - tall.size), abs(m + pc * 3 - tall.size)).coerceAtMost(4) }
            // قارئ الأرقام يقرا من اليسار زي ما هي مرسومة: اللي على يسار الرقم في السطر العربي يجي بعده
            fun logical(s: String): String { if (!t.rtl) return s; val a = s.indexOfFirst { it !in EDGE }; if (a < 0) return s; val z = s.indexOfLast { it !in EDGE }; return s.substring(z + 1).reversed().map { mirror(it) }.joinToString("") + s.substring(a, z + 1) + s.substring(0, a).reversed().map { mirror(it) }.joinToString("") }
            val cand = n.filter { x -> x.isNotEmpty() && x.any { digits(it.text) > 0 } }.map { x -> x to score(x.joinToString("") { it.text }, mean(x)) }
            val best = cand.maxByOrNull { it.second }
            if (DEBUG) println("NUM tall=${tall.size} old=${old.map { it.text + it.conf.toInt() }} cand=${cand.map { x -> x.first.map { it.text + it.conf.toInt() } to x.second }}")
            fun put(nw: List<Word>) { val at = if (old.isNotEmpty()) old.minOf { ws.indexOf(it) } else { val i = ws.indexOfFirst { x -> if (t.rtl) x.box[2] <= b[0] + 4 else x.box[0] >= b[2] - 4 }; if (i < 0) ws.size else i }; ws.removeAll(old); ws.addAll(at.coerceAtMost(ws.size), nw) }
            if (best == null || best.second < 45f) { // مش رقم صافي: فيه حروف (A4-80g) ولا علامة ما يعرفهاش (21×29.7)
                val l = ocr(sub, 52f) { Ocr.latin(c, it, false) }.sortedBy { it.box.left }; val lt = l.joinToString("") { it.text }
                if (latinIn(lt) && mean(l) >= 60f && lt.count { it.isLetterOrDigit() } >= max(2, tall.size - 1)) { put(l.map { Word(it.text, intArrayOf(it.box.left.toInt(), it.box.top.toInt(), it.box.right.toInt(), it.box.bottom.toInt()), min(it.conf, 84f), false) }); continue }
                val hh = tall.map { it.h }.sorted()[tall.size / 2]; val xs = tall.filter { it.h < hh * .82f && it.w > it.h * .7f && it.w < it.h * 1.4f }; val core = best?.first?.joinToString("") { it.text } ?: old.joinToString("") { it.text }
                if (xs.size == 1 && digits(core) == tall.size - 1 && core.none { it in "+" }) { val left = tall.count { it.cx < xs[0].cx }; var seen = 0; var cut = core.length; for ((i, ch) in core.withIndex()) if (ch.isDigit() && ++seen > left) { cut = i; break }; put(listOf(Word(logical(core.substring(0, cut) + "×" + core.substring(cut)), b, 60f, false))); continue }
                val sound = old.isNotEmpty() && best == null && old.all { it.conf > 85f && it.text.none { ch -> ch.isLetter() } } && old.sumOf { digits(it.text) } == tall.size
                if (!sound) old.forEach { it.conf = min(it.conf, 58f) }; if (best == null || old.isNotEmpty()) continue
            }
            // قارئ الأرقام اختلف مع نفسه بين حجمين: الرقم مش أكيد
            val split = cand.size == 2 && cand[0].first.joinToString("") { it.text }.filter { it.isDigit() } != cand[1].first.joinToString("") { it.text }.filter { it.isDigit() } && abs(cand[0].second - cand[1].second) < 14
            val ot = old.joinToString("") { it.text }; val oc = if (old.isEmpty()) -99f else score(ot, old.minOf { it.conf }) - if (latinIn(ot)) 15 else 0
            val nt = logical(best!!.first.joinToString("") { it.text })
            fun core(s: String) = s.trim { it in EDGE }
            if (core(nt) == core(ot)) { old.forEach { it.conf = if (split) 58f else max(it.conf, 90f) }; if (old.size == 1 && old[0].text.any { it in "()[]«»" }) old[0].text = nt; continue }
            // نفس الحروف بترتيب ثاني: الترتيب المرسوم هو الصحيح
            if (old.size == 1 && core(nt).toList().sorted() == core(ot).toList().sorted()) { old[0].text = nt; old[0].conf = if (split) 58f else max(old[0].conf, 85f); continue }
            if (best.second < 40 || best.second < oc + 3) { if (best.second > 55 && oc < best.second + 12) old.forEach { it.conf = min(it.conf, 58f) }; continue }
            val both = cand.size == 2 && cand[0].first.joinToString("") { it.text } == cand[1].first.joinToString("") { it.text }
            val cf = best.first.minOf { it.conf }.let { if (both && best.second > 70f) max(it, 80f) else min(it, 60f) }
            put(listOf(Word(nt, b, cf, false)))
        }
    }
    private fun mirror(ch: Char) = when (ch) { '(' -> ')'; ')' -> '('; '[' -> ']'; ']' -> '['; '«' -> '»'; '»' -> '«'; ',' -> '،'; else -> ch }

    /** بريد ولا موقع ولا اسم إنجليزي وسط سطر عربي: القارئ المختلط يطلّعه مخربش. كلمات متتابعة ما نعرفوهاش نقروها بالقارئ الإنجليزي بروحها. */
    private fun latinSpans(t: Text, ws: List<OWord>): List<OWord> {
        if (ws.none { arabicIn(it.text) }) return ws
        fun fine(x: OWord) = arabicIn(x.text) && !latinIn(x.text) && Lex.rank(c, x.text) > 0 && x.conf > 70f || x.conf > 88f && x.text.all { it.isDigit() || it in EDGE || it in "/-%+" } && x.text.any { it.isDigit() }
        val out = ArrayList<OWord>(); var i = 0
        while (i < ws.size) { if (fine(ws[i])) { out += ws[i++]; continue }
            var j = i; while (j + 1 < ws.size && !fine(ws[j + 1])) j++
            val g = ws.subList(i, j + 1); val l = g.minOf { it.box.left }; val r = g.maxOf { it.box.right }; val cs = t.comps.filter { it.cx > l && it.cx < r }; i = j + 1
            if (cs.size < 4 || g.all { arabicIn(it.text) && it.text.all { ch -> ch.isLetter() || ch in EDGE } }) { out += g; continue }
            val e = ocr(Text(boxOf(cs), cs), 52f) { Ocr.latin(c, it, false) }.sortedBy { it.box.left }; val s = e.joinToString("") { it.text }
            if (DEBUG) println("SPAN ${g.map { it.text + it.conf.toInt() }} -> ${e.map { it.text + it.conf.toInt() }}")
            if (s.count { it.isLetter() } >= 4 && s.count { it.isLetterOrDigit() || it in ".@-_/: " } > s.length * .9f && mean(e) >= 58f && mean(e) > mean(g) - 4f) out += e else out += g }
        return out
    }

    /** نقاط الكلمة في الصورة لازم تطابق حروفها: «حم» وتحتها نقطة = «جم». القارئ يقولها بثقة عالية، فالعدّ يكشفها. */
    private fun dots(t: Text, x: Word) {
        val s = x.text; if (!x.rtl || latinIn(s) || s.any { it.isDigit() } || s.none { it.isLetter() }) return
        val cs = t.comps.filter { it.cx > x.box[0] - 2 && it.cx < x.box[2] + 2 }; val e = cs.maxOfOrNull { it.h } ?: return; val lim = min(em * .3f, e * .34f)
        val n = cs.count { it.h <= lim && it.w <= em * .42f && it.n >= max(4f, em * em * .004f) }
        val most = s.sumOf { DOTS[it] ?: 0 } + s.sumOf { (when (it) { 'أ', 'إ', 'آ', 'ؤ', 'ئ', 'ء', 'ك', 'ـ' -> 1; ':', '؛' -> 2; '.', '،', ',', '-', '!', '؟' -> 1; in '\u064B'..'\u0652' -> 2; else -> 0 }).toInt() }
        val need = s.count { (DOTS[it] ?: 0) > 0 }
        if (n <= most + if (need > 0) 1 else 0) return
        if (DEBUG) println("DOTS $s n=$n most=$most conf=${x.conf.toInt()}")
        // حرف واحد يتبدّل باللي يشبهه وعنده نفس عدد النقاط، ويطلع كلمة أشهر: ناخذوه. وفي الحالتين الكلمة تتعلّم بالأصفر
        if (need == 0) { val r = Lex.rank(c, s); s.indices.flatMap { i -> (TWINS[s[i]] ?: "").map { o -> s.substring(0, i) + o + s.substring(i + 1) } }.filter { v -> v.sumOf { DOTS[it] ?: 0 } == n && Lex.rank(c, v) > r }.singleOrNull()?.let { x.text = it } }
        x.conf = min(x.conf, 55f)
    }

    /** علامات آخر الكلمة من شكلها: الفاصلة العربية تنقرا أحيانًا «ء» ولا نقطة. */
    private fun marks(t: Text, ws: MutableList<Word>) {
        for ((i, x) in ws.withIndex()) {
            if (!x.rtl) { if (x.text == "," || x.text == "‚") x.text = "،"; continue }
            val last = x.text.last()
            if (last == 'ء' && x.text.length > 2 && Lex.rank(c, x.text) == 0 && Lex.rank(c, x.text.dropLast(1)) > 0) { x.text = x.text.dropLast(1) + "،"; continue }
            if (last !in ".,،:؛;ء'’" || x.text.length < 2 || last == 'ء' && x.text[x.text.length - 2] !in "اوىي") { if (last == ',') x.text = x.text.dropLast(1) + "،"; continue }
            val lim = ws.drop(i + 1).filter { it.box[2] <= x.box[0] + 6 }.maxOfOrNull { it.box[2] } ?: -1
            val cs = t.comps.filter { it.cx > max(lim, x.box[0] - (em * .3f).toInt()) && it.cx < x.box[2] }.sortedBy { it.l }; if (cs.isEmpty()) continue
            val f = cs[0]; val st = cs.filter { min(it.r, f.r) - max(it.l, f.l) > .4f * min(it.w, f.w) }; val body = cs.filter { it.h > em * .35f }; if (body.isEmpty()) continue
            val low = t.comps.filter { it.h > em * .3f }.map { it.b }.sorted().let { it[it.size * 2 / 5] } // خط الكتابة تقريبًا
            val mark = when {
                f.h > em * .5f || f.w > em * .4f -> continue
                st.size >= 2 && st.all { it.h < em * .28f } && st.maxOf { it.b } - st.minOf { it.t } > em * .25f -> ':'
                last == 'ء' && f.cy < low - em * .09f -> continue // همزة فعلًا: قاعدة على خط الكتابة
                f.cy < low - em * .3f -> continue
                f.h > f.w * 1.35f || f.h > em * .26f -> '،'
                else -> '.' }
            x.text = x.text.dropLast(1) + mark
        }
    }

    // ================= التشغيل =================

    private val fs = ArrayList<FillBox>(); private lateinit var layout: PdfLayout
    private val keys = ArrayList<List<Text>>(); private var scanned = false

    /** يحلّل الصفحة ويقراها (texts)، ويبني عناصرها. progress: قداش سطر انقرا من قداش. */
    fun build(said: List<String> = emptyList(), progress: (Int, Int) -> Unit = { _, _ -> }): DPage { scan(); var n = 0; for (t in texts) { read(t); progress(++n, texts.size) }; judge(); if (said.isNotEmpty()) { said.forEach { known(it) }; count() }; return compose() }

    /** الخطوط والجداول ومكان كل سطر، من غير قراية. نفس الصورة تعطي نفس الأسطر كل مرة. */
    fun scan() {
        if (scanned) return; scanned = true
        background(); check(); rules(); components(); leaders(); pictures(); check()
        picBoxes.forEach { pics += cut(it) }
        fs += fills.map { FillBox(it.l * k, it.t * k, (it.r - it.l) * k, (it.b - it.t) * k, it.color) }
        if (paper.design) pics.clear()
        layout = PdfLayout(FontKit(c)); val taken = HashSet<Comp>()
        // مرتين: الأولى نعرفوا وين الخانات وكلامها، والثانية (compose) بعد ما عرفنا خطوط الصفحة كلها
        layout.frame(wPt, hPt, segs, fs, pics) { b, skip ->
            val cs = comps.filter { c -> val x = c.cx * k; val y = c.cy * k; x > b[0] && x < b[2] && y > b[1] && y < b[3] && skip.none { x > it[0] && x < it[2] && y > it[1] && y < it[3] } && taken.add(c) }
            keys += split(cs).also { texts += it }; emptyList() }
    }

    fun compose(): DPage {
        val style = Style(); var i = 0
        return layout.frame(wPt, hPt, segs, fs, pics + (if (paper.design) listOf(backdrop()) else emptyList()) + texts.filter { it.asPic }.map { t -> cut(t.box, t.comps.mapTo(HashSet()) { it.id }) }) { _, _ -> keys[i++].filter { !it.asPic }.mapNotNull { style.line(it) } }
    }

    /** الحكم على كل سطر: مقروء، ولا فيه كلمات مش أكيدة، ولا ما ينقراش فيقعد صورة. */
    private fun judge() {
        for (t in texts) {
            val good = t.words.filter { w -> w.text.any { it.isLetterOrDigit() } }
            t.big = t.box[3] - t.box[1] > em * 2.1f && good.sumOf { it.text.length } <= 3
            if (good.isEmpty() || t.big || t.conf < 30f || t.conf < 45f && good.sumOf { it.text.length } <= 3) t.asPic = true
            else for (x in t.words) x.sure = x.conf >= 62f || x.text.none { it.isLetterOrDigit() } }
        count()
    }
    private fun count() {
        unread = texts.count { t -> t.asPic && !t.big && t.box[2] - t.box[0] > em * .8f && t.box[3] - t.box[1] > em * .3f } + texts.sumOf { t -> if (t.asPic) 0 else t.words.count { it.text == GAP } }
        val v = texts.filter { !it.asPic }; unsure = v.sumOf { t -> t.words.count { !it.sure && it.text != GAP } }
        val n = v.sumOf { t -> t.words.sumOf { it.text.length } }
        meanConf = if (n == 0) 0f else (v.sumOf { t -> t.words.sumOf { (it.conf * it.text.length).toDouble() } } / n).toFloat()
    }

    /** الصورة ضعيفة ولا قراءتها مش مضمونة؟ السبب بالفصحى، ولا null لو الصفحة باهية. */
    fun poor(): String? = when {
        texts.isEmpty() -> null
        paper.sharp < .62f && !paper.design -> "الصورة مهزوزة أو منخفضة الدقة"
        meanConf < 82f -> if (paper.contrast < .4f) "الكتابة باهتة" else "الكتابة غير واضحة"
        unsure + unread > max(3f, wordCount * .07f) -> "كلمات كثيرة غير مؤكدة"
        else -> null
    }

    /** كلام نعرفوه بالضبط (كتبه المستخدم): ياخذ مكان أقرب قراءة ليه في الصفحة. */
    private fun known(s: String) {
        val tk = s.split(Regex("\\s+")).filter { it.isNotEmpty() }; val key = tk.joinToString("") { AiMerge.key(it) }; if (key.isEmpty()) return
        var best = .6f; var at: Triple<Text, Int, Int>? = null
        for (t in texts) if (!t.asPic) for (i in t.words.indices) { val b = StringBuilder(); for (j in i until min(t.words.size, i + tk.size + 2)) { b.append(AiMerge.key(t.words[j].text)); val v = AiMerge.like(key, b.toString()); if (v > best) { best = v; at = Triple(t, i, j) } } }
        val (t, i, j) = at ?: return; val g = t.words.subList(i, j + 1); val l = g.minOf { it.box[0] }; val r = g.maxOf { it.box[2] }; val rtl = tk.any { hasArabic(it) }; val n = tk.sumOf { it.length + 1 } - 1f; var c = 0
        val nw = tk.map { x -> val a = c / n; c += x.length; val z = c / n; c++; Word(x, intArrayOf(if (rtl) (r - (r - l) * z).toInt() else (l + (r - l) * a).toInt(), g[0].box[1], if (rtl) (r - (r - l) * a).toInt() else (l + (r - l) * z).toInt(), g[0].box[3]), 96f, hasArabic(x), true) }
        t.words = t.words.subList(0, i) + nw + t.words.subList(j + 1, t.words.size)
    }

    // ================= قراءة جيمناي فوق قراءة الهاتف =================

    /** اللي انقرا، من غير الصورة: باش ما نشدّوش صفحات كاملة في الذاكرة لين يجي جواب المستخدم. */
    class Saved(val rows: List<Row>) { class Row(val words: List<Word>, val rtl: Boolean, val conf: Float, val asPic: Boolean, val big: Boolean) }
    fun save() = Saved(texts.map { Saved.Row(it.words, it.rtl, it.conf, it.asPic, it.big) })
    /** يرجّع القراءة على نفس الصفحة. false لو الأسطر اختلفت. */
    fun restore(s: Saved): Boolean { scan(); if (s.rows.size != texts.size) return false; texts.zip(s.rows).forEach { (t, r) -> t.words = r.words; t.rtl = r.rtl; t.conf = r.conf; t.asPic = r.asPic; t.big = r.big }; count(); return true }
    /** الأسطر اللي نسألوا عليها جيمناي: الرقم وحدوده من 1000 [فوق، يسار، تحت، يمين]. التواقيع والأختام لا. */
    fun asks(): Map<Int, IntArray> = texts.withIndex().filter { (_, t) -> !t.big && t.box[3] - t.box[1] > em * .3f }.associate { (i, t) -> i + 1 to intArrayOf(t.box[1] * 1000 / h, t.box[0] * 1000 / w, t.box[3] * 1000 / h + 1, t.box[2] * 1000 / w + 1) }
    /** قراءة جيمناي سطر سطر. ترجّع قداش سطر استفاد منها. */
    fun merge(a: Map<Int, String>): Int { var n = 0; for ((id, s) in a) { val t = texts.getOrNull(id - 1) ?: continue; if (!t.big && AiMerge.line(c, t, s)) { t.fromAi = true; n++ } }; count(); return n }

    /** خلفية التصميم من غير كلامه: صورة ورا الكلام. */
    private fun backdrop(): Pic {
        val o = p.px.copyOf(); val r = max(2, (em * .08f).toInt())
        for (t in texts) if (!t.asPic) { val ids = t.comps.mapTo(HashSet()) { it.id }; for (y in max(0, t.box[1] - r) until min(h, t.box[3] + r)) for (x in max(0, t.box[0] - r) until min(w, t.box[2] + r)) { val i = y * w + x; if (label[i] in ids && label[i] != 0 || label[i] == 0 && ink(i) > 6 && nearR(x, y, ids, r)) o[i] = bg[i] } }
        val bm = Bitmap.createBitmap(o, w, h, Bitmap.Config.ARGB_8888); val os = ByteArrayOutputStream(); bm.compress(Bitmap.CompressFormat.JPEG, 92, os); bm.recycle(); return Pic(0f, 0f, wPt, hPt, os.toByteArray(), "jpeg")
    }
    private fun nearR(x: Int, y: Int, s: Set<Int>, r: Int): Boolean { for (yy in max(0, y - r)..min(h - 1, y + r)) for (xx in max(0, x - r)..min(w - 1, x + r)) { val q = label[yy * w + xx]; if (q != 0 && q in s) return true }; return false }

    /** لون قريب من الأسود يولّي أسود، وغيره يقعد. */
    private fun snap(c: Int): Int { val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255; return if (max(r, max(g, b)) < 95 && max(r, max(g, b)) - min(r, min(g, b)) < 26) 0 else c and 0xFFFFFF }

    // ================= الخطوة 6: الخط والحجم واللون =================

    private inner class Style {
        private val kit = FontKit(c)
        private val sizes: Map<Text, Float>; private val bold: Map<Text, Boolean>
        private val fam: Map<Text, String>
        private val ink = HashMap<Text, Int>()
        private var deep = 1f; private var base = 0f
        private var lat = "latin"; private var num = "latin"

        init {
            val use = texts.filter { !it.asPic && it.words.isNotEmpty() }
            for (t in use) ink[t] = color(t.box, t.comps)
            // صورة كاميرا: الحبر الأسود يطلع رمادي من الإضاءة والتغبيش. نرجّعوه أسود، ونغمّقوا الألوان بنفس النسبة
            if (paper.warped) { fun sat(c: Int) = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255) - minOf(c shr 16 and 255, c shr 8 and 255, c and 255)
                val gr = use.filter { sat(ink[it]!!) < 34 && lum(ink[it]!!) < 175 }.map { lum(ink[it]!!) }.sorted(); val g = if (gr.isEmpty()) 60 else gr[gr.size / 2]; deep = (255f / (255 - g)).coerceIn(1f, 2f) }
            for (t in use) ink[t] = deepen(ink[t]!!)
            // عيّنات: كلمات عربية واضحة من أسطر مختلفة، نقيسوا كل خط عليها
            val samp = use.flatMap { t -> t.words.filter { it.rtl && it.conf > 80 && it.text.length in 4..12 && it.text.all { c -> hasArabic(c.toString()) } }.sortedByDescending { it.text.length }.take(2).map { t to it } }.sortedByDescending { (t, x) -> (t.box[3] - t.box[1]) * min(3, x.text.length) }
            val pick = if (samp.size <= 10) samp else List(10) { samp[it * samp.size / 10] }
            val score = HashMap<String, Float>(); val per = HashMap<Text, HashMap<String, Float>>()
            for ((t, x) in pick) for (f in Analyze.scores(p, tight(x, t), bgAt(t), ink[t]!! or (0xFF shl 24), x.text, true)) { if (f.face.user) continue; val m = per.getOrPut(t) { HashMap() }; m[f.face.key] = max(m[f.face.key] ?: -9f, f.score) }
            for (m in per.values) { val fm = HashMap<String, Float>(); m.forEach { (key, v) -> val g = key.removeSuffix("_b"); fm[g] = max(fm[g] ?: -9f, v - if (g in PLAIN) 0f else .22f) }; fm.forEach { (g, v) -> score[g] = (score[g] ?: 0f) + v } }
            val main = score.maxByOrNull { it.value }?.key ?: "naskh"
            fam = use.associateWith { t -> val m = per[t]; if (m == null) main else { val best = m.maxByOrNull { it.value }!!; val mine = max(m[main] ?: -9f, m[main + "_b"] ?: -9f); if (best.value > mine + (if (best.key.removeSuffix("_b") in PLAIN) .16f else .38f)) best.key.removeSuffix("_b") else main } }
            // اللاتيني والأرقام كل واحد لحاله: خط بزوايا (serif) ولا من غيرها، ولا خط الصفحة نفسه (الورقة ممكن أرقامها بخط وكلامها اللاتيني بخط)
            fun other(ok: (String) -> Boolean, def: String): String {
                val ls = use.flatMap { t -> t.words.filter { x -> !x.rtl && x.conf > 80 && x.text.length in 3..14 && !eastern(x.text) && ok(x.text) }.take(1).map { t to it } }.take(7); if (ls.isEmpty()) return def
                val sc = HashMap<String, Float>(); val fs = Fonts.bundled.filter { f -> f.key.removeSuffix("_b").let { it == "latin" || it == "serif" || it == main } }
                for ((t, x) in ls) { val m = HashMap<String, Float>(); for (f in Analyze.scores(p, tight(x, t), bgAt(t), ink[t]!! or (0xFF shl 24), x.text, false, fs.filter { f -> x.text.all { kit.has(f.key, it.code) } })) { val g = f.face.key.removeSuffix("_b"); m[g] = max(m[g] ?: -9f, f.score) }; m.forEach { (g, v) -> sc[g] = (sc[g] ?: 0f) + v } }
                return sc.maxByOrNull { it.value }?.key ?: def }
            num = other({ s -> s.any { it.isDigit() } && s.none { it.isLetter() } }, "latin"); lat = other({ latinIn(it) }, if (num == "serif") "serif" else "latin")
            // سمك القلم بالنسبة لطول الكلام يفرّق العريض
            val sw = use.associateWith { stroke(it) }
            val raw = use.associateWith { t -> measure(t, faceKey(fam[t]!!, false)) }
            // التغبيش في الصورة المتصوّرة يسمّك كل الكلام: نقيسوا من أرفع كلام في الصفحة، والعريض هو اللي يزيد عليه بوضوح
            val wt = use.associateWith { weight(fam[it]!!, it, raw[it]!!) }; val rel = use.filter { wt[it] != null }.associateWith { sw[it]!! / max(.5f, wt[it]!!.first) }
            val all = rel.entries.flatMap { (t, v) -> List(min(60, t.words.sumOf { it.text.length })) { v } }.sorted(); base = if (all.isEmpty()) 1f else all[(all.size * .22f).toInt()].coerceIn(.85f, 1f + (1 - paper.sharp) * .9f + if (paper.warped) .4f else 0f)
            bold = use.associateWith { t -> val v = wt[t]; if (v == null) false else rel[t]!! > base * (1 + (v.second / max(.5f, v.first) - 1) * (if (t.words.any { it.rtl }) .52f else .7f)) }
            val sz = use.associateWith { t -> if (bold[t]!!) measure(t, faceKey(fam[t]!!, true)) else raw[t]!! }
            // الأسطر المتقاربة في الحجم تاخذ نفس الحجم (وسيط موزون بالطول)
            val s = use.sortedBy { sz[it]!! }; val fin = HashMap<Text, Float>(); var i = 0
            while (i < s.size) { var j = i; while (j + 1 < s.size && sz[s[j + 1]]!! <= sz[s[i]]!! * 1.13f) j++
                val g = s.subList(i, j + 1).flatMap { t -> List(min(40, t.words.sumOf { it.text.length })) { sz[t]!! } }.sorted(); val m = ((if (g.isEmpty()) sz[s[i]]!! else g[g.size / 2]) * k * 2).roundToInt() / 2f
                for (q in i..j) fin[s[q]] = m; i = j + 1 }
            sizes = fin
        }

        private fun deepen(c: Int): Int { if (!paper.warped) return c; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255; if (max(r, max(g, b)) - min(r, min(g, b)) < 34 && lum(c) < 175) return 0
            fun d(v: Int): Int { return (255 - (255 - v) * deep).toInt().coerceIn(0, 255) }
            return snap((d(r) shl 16) or (d(g) shl 8) or d(b)) }
        private fun faceKey(f: String, b: Boolean) = if (b && kit.exists(f + "_b")) f + "_b" else f
        private fun bgAt(t: Text) = bg[((t.box[1] + t.box[3]) / 2).coerceIn(0, h - 1) * w + ((t.box[0] + t.box[2]) / 2).coerceIn(0, w - 1)]
        private fun tight(x: Word, t: Text): RectF { val r = RectF(x.box[0].toFloat(), t.box[1].toFloat(), x.box[2].toFloat(), t.box[3].toFloat()); return Ink.tight(p, r, bgAt(t)) ?: r }

        /** حجم الخط بالبكسل: من طول الحبر مقارنة بنفس الكلام مرسوم بالخط، ومن العرض لو الطول مش واضح. */
        private fun measure(t: Text, face: String): Float {
            val f = Fonts.get(face); val txt = t.words.joinToString(" ") { it.text }; val dr = Fonts.draw(txt.take(60), f, 100f, t.rtl)
            val byH = (t.box[3] - t.box[1]) / max(1f, dr.inkRect.height()) * 100f
            val nat = kit.measure(txt, face, 100f); val byW = if (nat > 0) (t.box[2] - t.box[0]) / nat * 100f else byH
            // العرض أدق في السطر الطويل، بس المسافات المشدودة تكبّره: ناخذوه لو قريب
            return if (txt.length > 6 && byW / byH in .8f..1.22f) (byH * byW.coerceIn(byH * .93f, byH * 1.07f)).let { kotlin.math.sqrt(it.toDouble()).toFloat() } else byH
        }

        /** سمك الخط (ضعف المساحة على المحيط) بالبكسل. */
        private fun stroke(t: Text): Float { var a = 0f; var e = 0; for (c in t.comps) if (c.h > em * .2f) for (y in c.t until c.b) for (x in c.l until c.r) { val i = y * w + x; if (label[i] != c.id) continue; a += 1; if (x == 0 || label[i - 1] != c.id) e++; if (x == w - 1 || label[i + 1] != c.id) e++; if (y == 0 || label[i - w] != c.id) e++; if (y == h - 1 || label[i + w] != c.id) e++ }; return if (e == 0) 0f else 2 * a / e }
        private fun strokeOf(m: Mask): Float { var a = 0f; var e = 0; fun on(x: Int, y: Int): Boolean { return x >= 0 && y >= 0 && x < m.w && y < m.h && m.at(x, y) > .42f }
            for (y in 0 until m.h) for (x in 0 until m.w) if (on(x, y)) { a++; if (!on(x - 1, y)) e++; if (!on(x + 1, y)) e++; if (!on(x, y - 1)) e++; if (!on(x, y + 1)) e++ }; return if (e == 0) 0f else 2 * a / e }
        /** سمك نفس الكلام بالعادي وبالعريض في الحجم هذا. */
        private fun weight(f: String, t: Text, size: Float): Pair<Float, Float>? { val s = t.words.maxByOrNull { it.text.length }!!.text; val f = if (arabicIn(s)) f else if (latinIn(s)) lat else num; if (!kit.exists(f + "_b")) return null; val a = Fonts.draw(s, Fonts.get(f), size, t.rtl); val b = Fonts.draw(s, Fonts.get(f + "_b"), size, t.rtl); return strokeOf(a.mask) to strokeOf(b.mask) }

        /** لون الحبر من قلب الحروف (مش من الحواف الفاتحة). */
        private fun color(b: IntArray, cs: List<Comp>?): Int {
            val ids = cs?.mapTo(HashSet()) { it.id }; val v = ArrayList<Int>(); for (y in b[1] until b[3]) for (x in b[0] until b[2]) { val i = y * w + x; if (on[i] && (ids == null || label[i] in ids)) v += i }
            if (v.isEmpty()) return 0; v.sortByDescending { this@PicPage.ink(it) }; val s = v.subList(0, max(1, v.size / 4)); var r = 0L; var g = 0L; var bl = 0L; for (i in s) { val q = p.px[i]; r += q shr 16 and 255; g += q shr 8 and 255; bl += q and 255 }
            return snap(((r / s.size).toInt() shl 16) or ((g / s.size).toInt() shl 8) or (bl / s.size).toInt())
        }

        /** عرض حبر الكلمة الحقيقي من كتلها. */
        private fun hull(x: Word, t: Text): Int { val cs = t.comps.filter { it.cx > x.box[0] && it.cx < x.box[2] }; return if (cs.isEmpty()) 0 else cs.maxOf { it.r } - cs.minOf { it.l } }

        /** العنوان عريض والقيمة عادية في نفس السطر («الاسم: خالد»): نقيسوا كل كلمة، ونقسموا السطر في مكان واحد لو الفرق واضح. */
        private fun heavy(t: Text): BooleanArray {
            val n = t.words.size; val b0 = bold[t] ?: false; val o = BooleanArray(n) { b0 }; if (n < 2 || base <= 0f) return o
            val v = FloatArray(n) { -1f }; var step = 0f
            for ((i, x) in t.words.withIndex()) { if (x.text.count { it.isLetterOrDigit() } < 2) continue
                val cs = t.comps.filter { it.cx > x.box[0] && it.cx < x.box[2] }; if (cs.isEmpty()) continue
                val one = Text(x.box, cs, listOf(x)); one.rtl = x.rtl; val q = weight(fam[t]!!, one, (sizes[t] ?: return o) / k) ?: continue
                val r = q.second / max(.5f, q.first) - 1; if (r < .12f) continue; v[i] = (stroke(one) / max(.5f, q.first) / base - 1) / r; step++ } // 0 = عادي، 1 = عريض
            if (step < 2) return o
            var best = 0f; var at = -1
            for (i in 1 until n) { val a = (0 until i).filter { v[it] > -1f }; val z = (i until n).filter { v[it] > -1f }; if (a.isEmpty() || z.isEmpty()) continue; fun m(l: List<Int>): Float { val w = l.sumOf { t.words[it].text.length }; return l.sumOf { (v[it] * t.words[it].text.length).toDouble() }.toFloat() / w }
                val d = m(a) - m(z) + if (t.words[i - 1].text.endsWith(':')) .12f else 0f; if (abs(d) > abs(best) + .01f) { best = d; at = i } }
            if (DEBUG) println("HEAVY b=$b0 best=$best at=$at ${t.words.indices.map { t.words[it].text.length.toString() + "=" + "%.2f".format(v[it]) }}")
            if (at < 0 || abs(best) < if (paper.warped) .85f else .55f) return o
            for (i in 0 until n) o[i] = (i < at) == (best > 0); return o
        }

        fun line(t: Text): TLine? {
            if (t.words.isEmpty()) return null; val size = sizes[t] ?: return null; val b = bold[t] ?: false; val f = fam[t]!!
            val f0 = faceKey(f, b); val dr = Fonts.draw(t.words.joinToString(" ") { it.text }.take(60), Fonts.get(f0), size / k, t.rtl)
            // خط الكتابة: من أعلى الحبر وأسفله مع بعض
            val asc = dr.baseline - dr.inkRect.top; val desc = dr.inkRect.bottom - dr.baseline
            val base = ((t.box[1] + asc) + (t.box[3] - desc)) / 2
            val all = ink[t]!!; val runs = ArrayList<TRun>(); val x0 = t.box[0] * k; val x1 = t.box[2] * k
            val parts = ArrayList<Triple<Word, String, Int>>()
            val hv = heavy(t); val f1 = faceKey(f, true); val f2 = faceKey(f, false)
            for ((i, x) in t.words.withIndex()) { val face = pickFace(x.text, if (hv[i]) f1 else f2, hv[i]); val q = deepen(color(x.box, null)); parts += Triple(x, face, if (dist(q, all) > 60 && x.conf > 50) q else all) }
            // عرض الحروف من الكلمات نفسها، والباقي مسافات: السطر المضبوط (justify) مسافاته أوسع وحروفه عادية
            val rs = ArrayList<Float>(); var wsum = 0f; var spn = 0f
            for ((i, q) in parts.withIndex()) { val n = kit.measure(q.first.text, q.second, size); wsum += n; if (i < parts.size - 1) spn += kit.measure(" ", q.second, size)
                if (q.first.text.length >= 3) { val bx = hull(q.first, t); if (bx > 0) rs += bx * k / max(1f, n) } }
            rs.sort(); val full = x1 - x0; val avail = full / max(1f, wsum + spn)
            var ws = if (rs.size >= 2) rs[rs.size / 2] else avail
            if (parts.size == 1) ws = avail else if (ws !in avail * .8f..avail * 1.25f) ws = avail
            if (parts.size > 1 && ws in .965f..1.035f) ws = 1f
            val sc = (ws * 100).roundToInt().coerceIn(60, 160)
            val sp = if (spn <= 0f) 100 else ((full - wsum * sc / 100f) / spn * 100).roundToInt().coerceIn(35, 500)
            // الاتجاه من مكان الكلمة في الصورة: كلمة لاتينية ولا رقم على يمين اللي قبله = مجموعة تنقرا من اليسار (رقم هاتف بفراغات، اسم إنجليزي)
            val ltr = BooleanArray(parts.size) { !arabicIn(parts[it].first.text) && parts[it].first.text.any { c -> c.isLetterOrDigit() } }
            for ((i, q) in parts.withIndex()) { val nm = PdfLayout.NAMES[q.second.removeSuffix("_b")] ?: "Noto Naskh Arabic"
                fun r(s: String, un: Boolean, z: Int, l: Boolean?) { if (s.isNotEmpty()) runs += TRun(s, nm, q.second, size, hv[i], color = q.third, scale = z, unsure = un, ltr = l) }
                val s = q.first.text; val un = !q.first.sure
                if (!t.rtl || !ltr[i]) r(s, un, sc, null) else { // علامات الترقيم اللي حوالين الرقم تمشي مع السطر، والرقم نفسه (وإشارته ونسبته) قطعة وحدة من اليسار
                    val a = s.indexOfFirst { it !in EDGE }; val z = s.indexOfLast { it !in EDGE }; r(s.substring(0, a), un, sc, false); r(s.substring(a, z + 1), un, sc, true); r(s.substring(z + 1), un, sc, false) }
                if (i < parts.size - 1) { val g = t.rtl && ltr[i] && ltr[i + 1] && s.last() !in EDGE && parts[i + 1].first.let { n -> n.box[0] >= q.first.box[2] - 3 && n.text[0] !in EDGE }; r(" ", false, sp, if (g) true else if (t.rtl) false else null) } }
            return TLine(x0, x1, base * k, size, runs, t.rtl)
        }
        /** خط ما فيهش الحروف هذي (لاتيني في خط عربي): أقرب خط فيهن. */
        private fun pickFace(s: String, f: String, b: Boolean): String { val o0 = if (latinIn(s)) lat else num; if (!hasArabic(s) && s.any { it.isLetterOrDigit() } && s.all { it.isWhitespace() || kit.has(o0, it.code) }) return faceKey(o0, b); if (s.all { it.isWhitespace() || kit.has(f, it.code) }) return f; val o = if (hasArabic(s)) listOf("naskh", "sans") else listOf("latin", "serif"); return faceKey(o.firstOrNull { g -> s.all { it.isWhitespace() || kit.has(g, it.code) } } ?: o[0], b) }
    }
}
