package ly.emad.matn.model

/** قراءة JSON البسيط الذي نكتبه نحن. أي خلل يعيد null، فيُفتح المستند بنصه ولو تلف تنسيقه. */
internal object MiniJson {
    fun parse(s: String): Any? = try { P(s).run { val v = value(); space(); if (i < s.length) null else v } } catch (_: RuntimeException) { null }
    private class P(val s: String) {
        var i = 0; private var depth = 0
        fun space() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun need(c: Char) { space(); require(s[i] == c); i++ }
        fun value(): Any? { space(); return when (s[i]) {
            '{' -> { require(++depth < 20); need('{'); val m = LinkedHashMap<String, Any?>(); space(); if (s[i] == '}') i++ else while (true) { space(); val k = text(); need(':'); m[k] = value(); space(); if (s[i++] == '}') break else require(s[i - 1] == ',') }; depth--; m }
            '[' -> { require(++depth < 20); need('['); val l = ArrayList<Any?>(); space(); if (s[i] == ']') i++ else while (true) { l += value(); space(); if (s[i++] == ']') break else require(s[i - 1] == ',') }; depth--; l }
            '"' -> text()
            't' -> { require(s.startsWith("true", i)); i += 4; true }
            'f' -> { require(s.startsWith("false", i)); i += 5; false }
            else -> { val a = i; while (i < s.length && (s[i].isDigit() || s[i] == '-')) i++; s.substring(a, i).toInt() }
        } }
        private fun text(): String { require(s[i] == '"'); i++; val a = i; while (s[i] != '"') { require(s[i] != '\\'); i++ }; return s.substring(a, i++) }
    }
}

/** التنسيق كما يُحفظ في قاعدة البيانات. الفقرة العادية نص فارغ. الحقول غير المعروفة من إصدار أحدث تُتجاهل. */
object Codec {
    fun style(s: ParaStyle): String {
        if (s.plain) return ""
        val f = ArrayList<String>()
        if (s.look != Look.BODY) f += "\"k\":\"${s.look.code}\""; if (s.align != Align.START) f += "\"a\":\"${s.align.code}\""; if (s.list != ListKind.NONE) f += "\"l\":\"${s.list.code}\""
        if (s.level > 0) f += "\"n\":${s.level}"; if (s.line > 0) f += "\"s\":${s.line}"; if (s.direction != Direction.AUTO) f += "\"d\":\"${s.direction.code}\""
        return f.joinToString(",", "{", "}")
    }
    fun style(t: String): ParaStyle {
        if (t.isEmpty()) return ParaStyle.PLAIN; val m = MiniJson.parse(t) as? Map<*, *> ?: return ParaStyle.PLAIN
        return ParaStyle(Look.of(m["k"] as? String), Align.of(m["a"] as? String), ListKind.of(m["l"] as? String), (m["n"] as? Int ?: 0).coerceIn(0, ParaStyle.MAX_LEVEL), Direction.of(m["d"] as? String), (m["s"] as? Int ?: 0).let { if (it in 100..300) it else 0 })
    }
    /** [[من، إلى، علامات، لون، تمييز، خط، حجم، خط لاتيني]]، والأخيرة تُحذف إن كانت فارغة. */
    fun runs(r: Runs): String {
        if (r.plain) return ""
        val b = StringBuilder("[")
        r.forEach { a, z, f -> if (!f.plain) {
            if (b.length > 1) b.append(','); b.append('[').append(a).append(',').append(z).append(",\"").append(if (f.bold) "b" else "").append(if (f.italic) "i" else "").append(if (f.underline) "u" else "").append('"')
            val tail = arrayOf("\"${f.ink?.code ?: ""}\"", "\"${f.mark?.code ?: ""}\"", "\"${f.face?.code ?: ""}\"", "${f.size}", "\"${f.latin?.code ?: ""}\""); val last = tail.indexOfLast { it != "\"\"" && it != "0" }
            for (k in 0..last) b.append(',').append(tail[k]); b.append(']')
        } }
        return b.append(']').toString()
    }
    /** [length] طول الفقرة: ما يخرج عنه يُقص، والمقاطع المتداخلة أو المقلوبة تُترك. */
    fun runs(t: String, length: Int): Runs {
        if (t.isEmpty()) return Runs.of(length); val l = MiniJson.parse(t) as? List<*> ?: return Runs.of(length)
        val b = Runs.Builder(); var at = 0
        for (x in l) {
            val q = x as? List<*> ?: continue; val a = q.getOrNull(0) as? Int ?: continue; val z = minOf(length, q.getOrNull(1) as? Int ?: continue); if (a < at || z <= a) continue
            val m = q.getOrNull(2) as? String ?: ""; val size = (q.getOrNull(6) as? Int ?: 0).let { if (it in 1..400) it else 0 }
            b.add(a - at, Fmt.PLAIN); b.add(z - a, Fmt('b' in m, 'i' in m, 'u' in m, Ink.of(q.getOrNull(3) as? String), Mark.of(q.getOrNull(4) as? String), Face.of(q.getOrNull(5) as? String), size, Face.of(q.getOrNull(7) as? String))); at = z
        }
        return b.add(length - at, Fmt.PLAIN).build()
    }
}
