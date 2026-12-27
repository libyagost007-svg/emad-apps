package ly.emad.matn.model

/** عدّ الكلمات والحروف. الكلمة ما فيه حرف أو رقم على الأقل، والحرف المرئي يُحسب مرة ولو أخذ خانتين في الذاكرة. */
object Counter {
    fun words(s: CharSequence, from: Int = 0, to: Int = s.length): Int {
        var n = 0; var inWord = false; var i = from
        while (i < to) {
            val c = Character.codePointAt(s, i); i += Character.charCount(c)
            if (Character.isWhitespace(c) || c == 0xA0) inWord = false else if (!inWord && Character.isLetterOrDigit(c)) { inWord = true; n++ }
        }
        return n
    }
    fun chars(s: CharSequence, from: Int = 0, to: Int = s.length): Int {
        var n = 0; for (i in from until to) { val c = s[i]; if (c != '\n' && !(c.isLowSurrogate() && i > from && s[i - 1].isHighSurrogate())) n++ }
        return n
    }
}

object Titles {
    /** أول سطر فيه كلام، مقصوص عند كلمة. */
    fun from(line: String): String {
        val t = line.trim().replace(Regex("\\s+"), " ")
        if (t.length <= 60) return t
        val sp = t.lastIndexOf(' ', 60)
        var cut = if (sp >= 20) sp else 60
        if (t[cut - 1].isHighSurrogate()) cut--
        return t.substring(0, cut).trimEnd('،', ',', '.', ' ')
    }
    /** العنوان الذي يكتبه المستخدم: سطر واحد وبطول محدود. */
    fun typed(s: String): String {
        val t = Clean.text(s).replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        return if (t.length <= Limits.TITLE_CHARS) t else t.substring(0, Limits.TITLE_CHARS).trimEnd().let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
    }
    /** اسم ملف مقبول في كل الأنظمة. */
    fun fileName(title: String, fallback: String): String {
        val t = title.map { if (it in "\\/:*?\"<>|" || it < ' ') ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim().trim('.').trim()
        var n = t.ifEmpty { fallback }
        while (n.toByteArray().size > 180) n = n.dropLast(if (n.last().isLowSurrogate()) 2 else 1)
        return n.trim()
    }
}

/** النص الداخل من الحافظة أو لوحة المفاتيح: فواصل الأسطر موحّدة، ولا حروف تحكم ولا أنصاف حروف تفسد الحفظ. */
object Clean {
    /** نصف رمز تعبيري بلا نصفه الآخر يصير علامة بديلة بالطول نفسه: قاعدة البيانات تبتلع معه الحرف الذي بعده. */
    fun halves(s: String): String { fun alone(i: Int) = s[i].isHighSurrogate() && (i + 1 >= s.length || !s[i + 1].isLowSurrogate()) || s[i].isLowSurrogate() && (i == 0 || !s[i - 1].isHighSurrogate())
        return if (s.indices.none { s[it].isSurrogate() && alone(it) }) s else String(CharArray(s.length) { if (s[it].isSurrogate() && alone(it)) '\uFFFD' else s[it] }) }
    private fun bad(s: CharSequence, i: Int): Boolean {
        val c = s[i]
        return when {
            c == '\n' || c == '\t' -> false
            c < ' ' || c == '\u007F' || c == '\u0085' || c == '\u2028' || c == '\u2029' || c == '\uFFFC' -> true
            c.isHighSurrogate() -> i + 1 >= s.length || !s[i + 1].isLowSurrogate()
            c.isLowSurrogate() -> i == 0 || !s[i - 1].isHighSurrogate()
            else -> false
        }
    }
    fun needed(s: CharSequence): Boolean { for (i in s.indices) if (bad(s, i)) return true; return false }
    fun text(s: CharSequence): String {
        if (!needed(s)) return s.toString()
        return buildString(s.length) {
            for (i in s.indices) { val c = s[i]
                if (!bad(s, i)) append(c)
                else if (c == '\r') { if (i + 1 >= s.length || s[i + 1] != '\n') append('\n') }
                else if (c == '\u000B' || c == '\u000C' || c == '\u0085' || c == '\u2028' || c == '\u2029') append('\n')
            }
        }
    }
}

/** ترتيب الفقرات بأرقام بينها فراغات. */
object Positions {
    const val NEW = Long.MIN_VALUE
    const val GAP = 1L shl 20
    /** يملأ أماكن الفقرات الجديدة. يعيد true إذا ضاق الفراغ فأُعيد ترقيم المستند كله. */
    fun fill(p: LongArray): Boolean {
        var i = 0
        while (i < p.size) {
            if (p[i] != NEW) { i++; continue }
            var j = i; while (j < p.size && p[j] == NEW) j++
            val n = j - i
            when {
                i == 0 && j == p.size -> for (k in p.indices) p[k] = (k + 1) * GAP
                j == p.size -> for (k in i until j) p[k] = p[i - 1] + (k - i + 1) * GAP
                i == 0 -> for (k in 0 until j) p[k] = p[j] - (j - k) * GAP
                else -> {
                    val step = (p[j] - p[i - 1]) / (n + 1)
                    if (step < 1) { for (k in p.indices) p[k] = (k + 1) * GAP; return true }
                    for (k in i until j) p[k] = p[i - 1] + (k - i + 1) * step
                }
            }
            i = j
        }
        return false
    }
}
