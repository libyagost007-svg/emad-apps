package ly.emad.khana

import android.content.Context
import kotlin.math.max

/**
 * دمج قراءة جيمناي مع قراءة الهاتف لنفس السطر. القاعدة: ما نصدّقوش كلمة جديدة بروحها.
 * - اتفقوا: الكلمة أكيدة. - رقم اختلفوا فيه: أصفر ديما. - كلمة زادها جيمناي وما شافهاش الهاتف: أصفر.
 * - اللي قال عليها جيمناي مش مقروية: تقعد [؟]، ولا قراءة الهاتف بالأصفر لو كانت قوية. - سطر ما يشبهش قراءتنا خلاص: نتجاهلوه.
 */
object AiMerge {
    private val HOLE = Regex("\\[\\s*[?؟]+\\s*]")
    private fun west(s: String) = buildString { for (ch in s) append(when (ch) { in '\u0660'..'\u0669' -> '0' + (ch - '\u0660'); in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0'); '٫' -> '.'; '٬' -> ','; else -> ch }) }
    private fun num(s: String) = s.any { it.isDigit() }
    private fun digits(s: String) = west(s).filter { it.isDigit() }
    /** الكلمة للمقارنة: من غير علامات ولا فروق الهمزة. */
    fun key(s: String): String = if (num(s)) digits(s) + s.filter { it.isLetter() } else if (s.any { it in '\u0621'..'\u064A' }) Lex.key(s) else s.filter { it.isLetterOrDigit() }.lowercase()
    fun like(a: String, b: String): Float { if (a == b) return 1f; if (a.isEmpty() || b.isEmpty()) return 0f; var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val q = IntArray(b.length + 1); q[0] = i; for (j in 1..b.length) q[j] = minOf(p[j] + 1, q[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = q }; return 1f - p[b.length] / max(a.length, b.length).toFloat() }

    /** ai: نص جيمناي للسطر. يرجّع true لو استفدنا منه. */
    fun line(c: Context, t: PicPage.Text, ai: String): Boolean {
        val tk = ai.replace(HOLE, " $GAP ").replace("\u0640", "").replace(Regex("[\u200B-\u200F\u202A-\u202E\u2066-\u2069]"), "").split(Regex("\\s+")).filter { it.isNotEmpty() && it.any { ch -> ch.isLetterOrDigit() || ch in GAP + "/%#*-–+=" } || it == GAP }
        // علامات بروحها (نقطة، فاصلة) ترجع للكلمة اللي قبلها في قراءتنا، ما تهمناش
        val gone = tk.count { it == GAP }; if (tk.isEmpty() || gone == tk.size) { if (!t.asPic) t.words.forEach { x -> if (x.conf < 88f) x.sure = false }; return false }
        if (t.asPic) { // الهاتف ما قراهاش بالكل: قراءة جيمناي بروحها، كلها بالأصفر. لو نصها مش مقروي نخلوها صورة
            if (gone * 2 >= tk.size) return false
            t.rtl = tk.any { hasArabic(it) }; val n = tk.sumOf { it.length + 1 }.toFloat(); var at = 0; val wd = t.box[2] - t.box[0]
            t.words = tk.map { s -> val a = at / n; at += s.length + 1; val b = (at - 1) / n; val (l, r) = if (t.rtl) t.box[2] - wd * b to t.box[2] - wd * a else t.box[0] + wd * a to t.box[0] + wd * b
                PicPage.Word(s, intArrayOf(l.toInt(), t.box[1], r.toInt(), t.box[3]), 58f, hasArabic(s), false) }
            t.asPic = false; t.conf = 58f; return true }
        val ws = t.words; val whole = like(ws.joinToString("") { key(it.text) }, tk.filter { it != GAP }.joinToString("") { key(it) })
        if (whole < .4f) { // يا إما جيمناي جاوب على سطر ثاني، يا إما قراءتنا غلط: ما نقدروش نعرفوا، فنعلّموا
            if (t.conf < 80f) ws.forEach { it.sure = false }; return false }
        // محاذاة الكلمات: وحدة بوحدة، ولا كلمتين عندنا بكلمة عنده (كلمة انقسمت)
        val n = ws.size; val m = tk.size; val d = Array(n + 1) { FloatArray(m + 1) { 1e9f } }; val w = Array(n + 1) { IntArray(m + 1) }; d[0][0] = 0f
        for (i in 0..n) for (j in 0..m) { val v = d[i][j]; if (v >= 1e9f) continue
            fun go(a: Int, b: Int, cost: Float, op: Int) { if (v + cost < d[a][b]) { d[a][b] = v + cost; w[a][b] = op } }
            if (i < n) go(i + 1, j, .62f, 0); if (j < m) go(i, j + 1, .62f, 9)
            if (i < n && j < m) { val s = if (tk[j] == GAP) .45f else like(key(ws[i].text), key(tk[j])); if (s >= .3f) go(i + 1, j + 1, 1.05f - s, 1) }
            for (q in 2..3) if (i + q <= n && j < m && tk[j] != GAP) { val s = like(ws.subList(i, i + q).joinToString("") { key(it.text) }, key(tk[j])); if (s >= .75f) go(i + q, j + 1, 1.02f - s, q) } }
        val out = ArrayList<PicPage.Word>(); var i = n; var j = m
        while (i > 0 || j > 0) when (val op = w[i][j]) {
            0 -> { i--; out += ws[i].also { x -> if (x.text.any { it.isLetterOrDigit() }) x.sure = false } } // موجودة عندنا بس: تقعد بالأصفر
            9 -> { j--; val near = ws.getOrNull(i.coerceAtMost(n - 1))!!; val e = if (t.rtl) (if (i < n) near.box[2] else near.box[0]) else if (i < n) near.box[0] else near.box[2]
                out += PicPage.Word(tk[j], intArrayOf(e, near.box[1], e, near.box[3]), 40f, hasArabic(tk[j]), false) }
            else -> { i -= op; j--; out += pick(c, ws.subList(i, i + op), tk[j]) }
        }
        out.reverse(); t.words = out; t.conf = (out.sumOf { (it.conf * it.text.length).toDouble() } / out.sumOf { it.text.length }.coerceAtLeast(1)).toFloat(); return true
    }

    private fun pick(c: Context, l: List<PicPage.Word>, a: String): PicPage.Word {
        val x = l[0]; val old = l.joinToString("") { it.text }; val cf = l.minOf { it.conf }
        val box = intArrayOf(l.minOf { it.box[0] }, l.minOf { it.box[1] }, l.maxOf { it.box[2] }, l.maxOf { it.box[3] })
        fun w(s: String, v: Float, sure: Boolean) = PicPage.Word(s, box, v, hasArabic(s), sure)
        if (a == GAP) return if (cf >= 80f) w(old, cf, false) else w(GAP, 40f, false)
        if (key(a) == key(old)) return w(if (cf >= 90f && l.size == 1) x.text else a, max(cf, 92f), true)
        if (num(a) || num(old)) return w(if (cf >= 80f) old else a, 50f, false)
        // كلمة عادية: نعتمدوا جيمناي بلا علامة بس لو كلمته معروفة وقراءتنا كانت ضعيفة ولا مش كلمة، والفرق حرف ولا اثنين
        val known = Lex.rank(c, a) > 0; val weak = cf < 80f || Lex.rank(c, old) == 0
        return if (known && weak && like(key(a), key(old)) >= .6f) w(a, 82f, true) else if (known || weak) w(a, 55f, false) else w(old, cf, false)
    }
}
