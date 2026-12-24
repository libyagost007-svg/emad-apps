package ly.emad.marsam

/** The reader returns letters in the order they are seen, left to right. This puts them back in reading order. */
object Order {
    private val mirror = mapOf('(' to ')', ')' to '(', '[' to ']', ']' to '[', '{' to '}', '}' to '{', '<' to '>', '>' to '<', '«' to '»', '»' to '«')
    private fun rtl(c: Char) = c in '\u0590'..'\u065f' || c in '\u066e'..'\u06ef' || c in '\u06fa'..'\u08ff' || c in '\ufb50'..'\ufefc'
    private const val D = "0-9A-Za-z٠-٩۰-۹"
    private val island = Regex("[$D](?:[$D.,:/@_+\\-٫٬ ×]*[$D])?")
    /** Beside Arabic the percent sign is drawn on the left of its number; it is always written after it. */
    private val percent = Regex("(?<![0-9٠-٩])([%٪])\\s?([0-9٠-٩][0-9٠-٩.,٫٬]*)")
    fun logical(seen: String): String {
        if (seen.none(::rtl)) return seen
        val r = buildString { for (i in seen.indices.reversed()) append(mirror[seen[i]] ?: seen[i]) }
        return island.replace(r) { m -> val t = m.value; if (' ' !in t || t.any { it in 'A'..'Z' || it in 'a'..'z' }) t.reversed() else t.split(' ').joinToString(" ") { it.reversed() } }.replace(percent) { it.groupValues[2] + it.groupValues[1] }
    }
    /** One spelling for comparing: no marks, one form of yeh and kaf, western digits. */
    fun plain(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).filter { it !in '\u064b'..'\u065f' && it != '\u0670' && it != '\u0640' && it !in '\u200b'..'\u200f' && it !in '\u202a'..'\u202e' && it !in '\u2066'..'\u2069' }
        .map { when (it) { 'ی', 'ى' -> 'ي'; 'ک' -> 'ك'; '٫' -> '.'; '٬', '،' -> ','; '×' -> 'x'; in '٠'..'٩' -> '0' + (it - '٠'); in '۰'..'۹' -> '0' + (it - '۰'); else -> it } }.joinToString("").replace(Regex("\\s+"), " ").trim()
    fun distance(a: String, b: String): Int { var p = IntArray(b.length + 1) { it }; for (i in 1..a.length) { val q = IntArray(b.length + 1); q[0] = i; for (j in 1..b.length) q[j] = minOf(p[j] + 1, q[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = q }; return p[b.length] }
    fun alike(a: String, b: String): Float { val x = plain(a); val y = plain(b); val n = maxOf(x.length, y.length); return if (n == 0) 1f else 1f - distance(x, y) / n.toFloat() }
}
