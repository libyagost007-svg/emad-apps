package ly.emad.qabas

/** One letter the reader saw: where it stands along the line (0..1) and how sure the reader is. */
class Glyph(val c: Char, val x: Float, val p: Float) { fun flip() = Glyph(Order.mirror[c] ?: c, x, p) }

/** The Arabic reader gives letters in the order they are seen, left to right. This puts them in the order they are read, and each keeps its place. */
object Order {
    val mirror = mapOf('(' to ')', ')' to '(', '[' to ']', ']' to '[', '{' to '}', '}' to '{', '<' to '>', '>' to '<', '«' to '»', '»' to '«')
    fun rtl(c: Char) = c in '\u0590'..'\u065f' || c in '\u066e'..'\u06ef' || c in '\u06fa'..'\u08ff' || c in '\ufb50'..'\ufefc'
    private const val D = "0-9A-Za-z٠-٩۰-۹"
    private val island = Regex("[$D](?:[$D.,:/@_+\\-٫٬ ×]*[$D])?")
    private val percent = Regex("(?<![0-9٠-٩])([%٪])\\s?([0-9٠-٩][0-9٠-٩.,٫٬]*)")
    fun logical(seen: List<Glyph>): List<Glyph> {
        if (seen.none { rtl(it.c) }) return seen
        val r = seen.reversed().map { it.flip() }.toMutableList(); val s = String(CharArray(r.size) { r[it].c })
        for (m in island.findAll(s)) { val a = m.range.first; val b = m.range.last + 1; val t = m.value
            if (' ' !in t || t.any { it in 'A'..'Z' || it in 'a'..'z' }) turn(r, a, b) else { var i = a; while (i < b) { var j = i; while (j < b && r[j].c != ' ') j++; turn(r, i, j); i = j + 1 } } }
        val q = String(CharArray(r.size) { r[it].c }); var o: List<Glyph> = r
        for (m in percent.findAll(q)) { val a = m.range.first; val b = m.range.last + 1; val g = o.toMutableList(); val part = o.subList(a, b).toList(); val rest = part.drop(1).filter { it.c != ' ' }; val spaces = part.drop(1).filter { it.c == ' ' }; (rest + part[0] + spaces).forEachIndexed { k, x -> g[a + k] = x }; o = g }
        return o
    }
    private fun turn(l: MutableList<Glyph>, a: Int, b: Int) { val p = l.subList(a, b).reversed().map { it.flip() }.toList(); p.forEachIndexed { k, x -> l[a + k] = x } }

    /** Is there a whole Arabic word among these: three clear letters or more, side by side? */
    fun word(g: List<Glyph>): Boolean { var n = 0; for (x in g) { n = if (rtl(x.c) && x.c.isLetter() && x.p >= .7f) n + 1 else 0; if (n >= 3) return true }; return false }
    /** One spelling for comparing: no marks, one form of yeh and kaf, western digits. 0 = the letter is dropped. */
    fun plain(c: Char): Char = when (c) {
        in '\u064b'..'\u065f', '\u0670', '\u0640', in '\u200b'..'\u200f', in '\u202a'..'\u202e', in '\u2066'..'\u2069', '\u061c', '\ufeff' -> '\u0000'
        'ی', 'ى' -> 'ي'; 'ک' -> 'ك'; 'أ', 'إ', 'آ' -> 'ا'; '٫' -> '.'; '٬', '،' -> ','; '×' -> 'x'
        in '٠'..'٩' -> '0' + (c - '٠'); in '۰'..'۹' -> '0' + (c - '۰')
        else -> if (c.isWhitespace() || c == '\u00a0') ' ' else c.lowercaseChar()
    }
    fun plain(s: String): String = buildString { for (c in s) { val p = plain(c); if (p != '\u0000' && !(p == ' ' && (isEmpty() || last() == ' '))) append(p) } }.trim()
    fun digits(s: String) = buildString { for (c in s) { val p = plain(c); if (p in '0'..'9') append(p) } }
    fun distance(a: String, b: String): Int { var p = IntArray(b.length + 1) { it }; for (i in 1..a.length) { val q = IntArray(b.length + 1); q[0] = i; for (j in 1..b.length) q[j] = minOf(p[j] + 1, q[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = q }; return p[b.length] }
    fun alike(a: String, b: String): Float { val x = plain(a); val y = plain(b); val n = maxOf(x.length, y.length); return if (n == 0) 1f else 1f - distance(x, y) / n.toFloat() }
}
