package ly.emad.matn.model

/** توحيد الحروف للبحث: «احمد» تجد «أحمد»، و«مراجعه» تجد «المُراجعة»، و«٢٠٢٦» تجد «2026». */
object Arabic {
    /** [map] يربط كل حرف في النص الموحّد بمكانه في النص الأصلي، لتمييز النتيجة على الشاشة. */
    class Folded(val text: String, val map: IntArray)

    private fun fold(c: Char): Int = when (c) {
        in '\u064B'..'\u065F', '\u0670', '\u0640', '\u200E', '\u200F', '\u061C' -> -1
        'أ', 'إ', 'آ', 'ٱ' -> 'ا'.code
        'ى', 'ئ', 'ی' -> 'ي'.code
        'ؤ' -> 'و'.code
        'ة' -> 'ه'.code
        'ک' -> 'ك'.code
        in '٠'..'٩' -> '0'.code + (c - '٠')
        in '۰'..'۹' -> '0'.code + (c - '۰')
        '\u00A0', '\t', '\n' -> ' '.code
        else -> c.lowercaseChar().code
    }

    fun key(s: CharSequence): String = buildString(s.length) { for (c in s) { val f = fold(c); if (f >= 0) append(f.toChar()) } }

    fun folded(s: CharSequence): Folded {
        val b = StringBuilder(s.length); val m = IntArray(s.length); var n = 0
        for (i in s.indices) { val f = fold(s[i]); if (f >= 0) { b.append(f.toChar()); m[n++] = i } }
        return Folded(b.toString(), m.copyOf(n))
    }

    /** اتجاه أول حرف له اتجاه، أو null إن كان النص أرقامًا وعلامات فقط. */
    fun rtl(s: CharSequence): Boolean? { var i = 0; while (i < s.length) { val c = Character.codePointAt(s, i); i += Character.charCount(c); when (Character.getDirectionality(c)) { Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false; Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true } }; return null }

    /** كلمات البحث بعد التوحيد، من غير تكرار. */
    fun words(query: String): List<String> = key(query).split(' ').filter { it.isNotBlank() }.distinct().take(8)
}

/** مقطع من النص حول أول كلمة وُجدت، وأماكن الكلمات فيه. */
data class Snippet(val text: String, val marks: List<IntRange>) {
    companion object {
        fun of(text: String, words: List<String>, size: Int = 90): Snippet {
            val f = Arabic.folded(text)
            val first = words.map { f.text.indexOf(it) }.filter { it >= 0 }.minOrNull()
            val at = if (first == null) 0 else f.map[first]
            var a = (at - size / 4).coerceAtLeast(0)
            if (a > 0) { val sp = text.indexOf(' ', a); a = if (sp in a until at) sp + 1 else at }
            var b = (a + size).coerceAtMost(text.length)
            if (b < text.length && b > 0 && text[b - 1].isHighSurrogate()) b--
            val cut = text.substring(a, b).replace('\n', ' ')
            val g = Arabic.folded(cut); val marks = ArrayList<IntRange>()
            for (w in words) {
                var i = g.text.indexOf(w)
                while (i >= 0) {
                    var end = g.map[i + w.length - 1]
                    while (end + 1 < cut.length && cut[end + 1] in '\u064B'..'\u065F') end++   // التشكيل يتبع حرفه
                    marks += g.map[i]..end; i = g.text.indexOf(w, i + w.length)
                }
            }
            val lead = if (a > 0) "… " else ""
            return Snippet(lead + cut + if (b < text.length) "…" else "", marks.map { it.first + lead.length..it.last + lead.length }.sortedBy { it.first })
        }
    }
}
