package ly.emad.qabas

/** What a selection holds. Pure logic: it only names things, it never starts anything. */
object Kind {
    enum class K { PHONE, IBAN, ACCOUNT, AMOUNT, EMAIL, LINK, NUMBER }
    /** [text] as written, [clean] as it should be pasted. */
    class Found(val k: K, val text: String, val clean: String, val at: IntRange)

    private const val G = "[ \\u00a0\\-–.()\\u200e\\u200f\\u2066-\\u2069\\u202a-\\u202e]"
    private val email = Regex("[A-Za-z0-9._%+\\-]{1,64}@[A-Za-z0-9\\-]+(?:\\.[A-Za-z0-9\\-]+)*\\.[A-Za-z]{2,}")
    private val link = Regex("(?:https?://|www\\.)[^\\s<>\"'،؛]+|(?<![@\\w.])[a-z0-9\\-]+(?:\\.[a-z0-9\\-]+)*\\.(?:com|ly|net|org|io|me|app|info|gov|edu)(?:/[^\\s<>\"'،؛]*)?(?![\\w])", RegexOption.IGNORE_CASE)
    private val iban = Regex("(?<![A-Za-z0-9])[A-Z]{2}\\d{2}(?:[ ]?[A-Z0-9]{4}){2,7}(?:[ ]?[A-Z0-9]{1,4})?(?![A-Za-z0-9])")
    private val libyan = Regex("(?<![A-Za-z0-9])LY(?:[ ]?\\d){23}(?![A-Za-z0-9])")
    /** The two check digits of a bank number prove the other ones. */
    fun proven(v: String): Boolean = v.length in 15..34 && v.all { it in '0'..'9' || it in 'A'..'Z' } && (v.drop(4) + v.take(4)).fold(0) { a, ch -> if (ch.isDigit()) (a * 10 + (ch - '0')) % 97 else (a * 100 + (ch - 'A' + 10)) % 97 } == 1
    // a full stop or a colon before a number only belongs to it when digits stand before that too: "هاتف:091…" and a stop that is seen on its left side are plain numbers
    // the hour a chat writes beside a number ("10:42") is no part of it
    private val run = Regex("(?<![0-9A-Za-z])(?<![0-9][.,:])(?:\\+|00)?\\(?\\d(?:$G{0,2}\\d)*\\)?(?![0-9A-Za-z]|:[0-9])")
    private val date = Regex("(?<!\\d)(?:\\d{4}[/.\\-]\\d{1,2}[/.\\-]\\d{1,2}|\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{4})(?!\\d)")
    private val money = Regex("(?<![0-9A-Za-z.,/])\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,3})?(?![0-9])|(?<![0-9A-Za-z.,/:])\\d+\\.\\d{1,3}(?![0-9.])")
    private val western = { c: Char -> when (c) { in '٠'..'٩' -> '0' + (c - '٠'); in '۰'..'۹' -> '0' + (c - '۰'); '٫' -> '.'; '٬' -> ','; else -> c } }
    fun west(s: String) = String(CharArray(s.length) { western(s[it]) })

    /** A Libyan or international phone number, or null. [d] may start with +. */
    fun phone(d: String): String? {
        val p = d.startsWith("+") || d.startsWith("00"); val n = d.filter { it in '0'..'9' }.let { if (d.startsWith("00")) it.drop(2) else it }
        if (p) return if (n.startsWith("218")) { val r = n.drop(3).removePrefix("0"); if (libya(r)) "+218$r" else null } else if (n.length in 8..15 && n[0] != '0') "+$n" else null
        if (n.startsWith("0") && libya(n.drop(1))) return n
        if (n.startsWith("218") && libya(n.drop(3).removePrefix("0"))) return "+218" + n.drop(3).removePrefix("0")
        if (n.length == 9 && Regex("9[1-5]\\d{7}").matches(n)) return "0$n"
        return null
    }
    /** After the zero: mobiles 91 to 95 and seven digits, land lines 2x to 8x with six or seven. */
    private fun libya(r: String) = Regex("9[1-5]\\d{7}").matches(r) || Regex("(?:21|61)\\d{7}").matches(r) || Regex("[2-8][1-7]\\d{6}").matches(r)

    fun all(raw: String): List<Found> {
        val s = west(raw); val o = ArrayList<Found>(); val used = BooleanArray(s.length)
        fun free(r: IntRange) = r.none { used[it] }
        fun add(k: K, r: IntRange, clean: String) { if (free(r)) { for (i in r) used[i] = true; o += Found(k, raw.substring(r.first, r.last + 1), clean, r) } }
        for (m in email.findAll(s)) add(K.EMAIL, m.range, m.value.trimEnd('.'))
        for (m in link.findAll(s)) { val v = m.value.trimEnd('.', ')', ']', ',', ':', '؟', '!'); if (v.isNotEmpty()) add(K.LINK, m.range.first until m.range.first + v.length, v) }
        for (m in libyan.findAll(s)) add(K.IBAN, m.range, m.value.replace(" ", ""))
        for (m in iban.findAll(s)) { val v = m.value.replace(" ", ""); if (v.length in 15..34 && v.drop(4).count { it.isDigit() } >= 8) add(K.IBAN, m.range, v) }
        for (m in date.findAll(s)) if (free(m.range)) for (i in m.range) used[i] = true
        for (m in run.findAll(s)) { if (!free(m.range)) continue
            var r = m.range; while (s[r.last] !in '0'..'9' && s[r.last] != ')') r = r.first until r.last
            val t = s.substring(r.first, r.last + 1); val d = (if (t.trimStart('(').startsWith("+")) "+" else "") + t.filter { it in '0'..'9' }
            // a phone may be written in groups; a full stop or a dash between two whole numbers is not a group
            val ph = phone(d); val n = d.trimStart('+').length
            if (ph != null) add(K.PHONE, r, ph) else split(t, r.first, ::add) ?: when { n >= 9 -> add(K.ACCOUNT, r, d); n >= 4 && !t.contains('.') -> add(K.NUMBER, r, d); else -> Unit } }
        for (m in money.findAll(s)) add(K.AMOUNT, m.range, m.value.replace(",", ""))
        return o.sortedBy { it.at.first }
    }
    /** The numbers he may want from one line of words, a phone, a bank account or an IBAN: the first and the last word of each, and where it stands. */
    class Spot(val from: Int, val to: Int, val x0: Float, val x1: Float, val clean: String)
    fun spots(ws: List<Match.Word>): List<Spot> { val at = IntArray(ws.size); var n = 0; ws.forEachIndexed { i, w -> at[i] = n; n += w.text.length + 1 }
        return all(ws.joinToString(" ") { it.text }).filter { it.k == K.PHONE || it.k == K.ACCOUNT || it.k == K.IBAN }.mapNotNull { f -> val k = ws.indices.filter { at[it] <= f.at.last && at[it] + ws[it].text.length > f.at.first }; if (k.isEmpty()) return@mapNotNull null
            val b = k.map { val w = ws[it]; val l = w.text.length.toFloat(); val p = maxOf(0, f.at.first - at[it]) / l; val q = minOf(w.text.length, f.at.last + 1 - at[it]) / l; val d = w.x1 - w.x0; if (w.text.any(Order::rtl)) w.x1 - q * d to w.x1 - p * d else w.x0 + p * d to w.x0 + q * d }
            Spot(k.first(), k.last(), b.minOf { it.first }, b.maxOf { it.second }, f.clean) } }
    /** Two phone numbers written beside each other, with a space or a dash. */
    private fun split(t: String, at: Int, add: (K, IntRange, String) -> Unit): Unit? {
        val p = Regex("[^ \\-–]+").findAll(t).toList(); if (p.size < 2) return null; val q = p.map { phone(it.value.filter { c -> c in '0'..'9' || c == '+' }) }; if (q.count { it != null } < 2 || q.any { it == null }) return null
        p.forEachIndexed { i, m -> add(K.PHONE, at + m.range.first..at + m.range.last, q[i]!!) }; return Unit
    }
    /** The numbers he may want one by one. A short one, a year or a price, only counts where no phone, account or IBAN stands beside it, and an amount where nothing else does. */
    fun numbers(f: List<Found>): List<Found> { val strong = f.any { it.k == K.PHONE || it.k == K.ACCOUNT || it.k == K.IBAN }; val plain = strong || f.any { it.k == K.NUMBER }; return f.filter { when (it.k) { K.PHONE, K.ACCOUNT, K.IBAN -> true; K.NUMBER -> !strong || it.clean.length >= 5; K.AMOUNT -> !plain; else -> false } } }
    /** What is left of a text without [cut]: the words alone, line by line. A line that held a number and has no word left, only a mark or a message's hour, goes with it. */
    fun words(raw: String, cut: List<IntRange>): String { val gap = '\u0000'; val b = StringBuilder(); raw.forEachIndexed { i, ch -> b.append(if (ch == '\n' || cut.none { i in it }) ch else gap) }
        return b.split('\n').filter { l -> l.any { if (gap in l) it.isLetter() else it.isLetterOrDigit() } }.joinToString("\n") { it.replace(Regex("[ \\u00a0\\u0000]+"), " ").trim(' ', '-', '–', '/', '|', '،', ',') } }
    /** The whole selection is one thing (a word or two may stand beside it). */
    fun main(raw: String): Found? { val f = all(raw); return f.singleOrNull() ?: f.filter { it.k == K.PHONE }.singleOrNull() }
    /** Is the selection a bare number, so that spaces inside it can be dropped? */
    fun bare(raw: String): Boolean { val s = west(raw).trim(); return s.any { it.isDigit() } && s.none { it.isLetter() } }
    fun group(d: String): String { val p = if (d.startsWith("+")) 1 else 0; val n = d.drop(p); if (n.length < 8 || n.any { !it.isDigit() }) return d; return d.take(p) + n.chunked(4).joinToString(" ") }
}
