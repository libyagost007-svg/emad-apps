package ly.emad.matn.model

/** مقطع منسّق خارج المستند: ما يُنسخ وما يُلصق. لكل سطر نمط، و[runs] بطول النص كله. */
class Rich(val text: String, val runs: Runs, val styles: List<ParaStyle>) {
    val formatted get() = !runs.plain || styles.any { !it.plain }
    /** نص عادي لتطبيق لا يفهم التنسيق: علامات القوائم تُكتب إن كان فيه أكثر من سطر. */
    fun plainText(rtl: (Int) -> Boolean = { true }): String {
        if (styles.size < 2 || styles.all { it.list == ListKind.NONE }) return text
        val c = Markers.Counter(); return text.split('\n').mapIndexed { i, s -> val y = styles.getOrElse(i) { ParaStyle.PLAIN }; lead(y, c.next(y), rtl(i)) + s }.joinToString("\n")
    }
    companion object { fun lead(y: ParaStyle, n: Int, rtl: Boolean) = when (y.list) { ListKind.NONE -> ""; ListKind.BULLET -> "\t".repeat(y.level) + Markers.bullet(y.level) + " "; ListKind.NUMBER -> "\t".repeat(y.level) + Markers.number(n, y.level, rtl) + " " } }
}

/** HTML للحافظة فقط. الكاتب يكتب ما نفهمه وتفهمه برامج الكتابة، والقارئ يأخذ التنسيق المعروف ويترك الباقي. */
object Html {
    const val LIMIT = 2_000_000
    private fun esc(s: String) = buildString(s.length) { for (c in s) when (c) { '<' -> append("&lt;"); '>' -> append("&gt;"); '&' -> append("&amp;"); '"' -> append("&quot;"); '\n' -> append("<br>"); else -> append(c) } }
    private fun hex(c: Int) = "#" + (c and 0xFFFFFF).toString(16).padStart(6, '0')

    fun write(r: Rich, rtl: (Int) -> Boolean): String = buildString {
        append("<html><body><!--matn-->"); var at = 0; val open = ArrayList<ListKind>()
        fun tag(k: ListKind) = if (k == ListKind.NUMBER) "ol" else "ul"
        r.text.split('\n').forEachIndexed { i, line ->
            val y = r.styles.getOrElse(i) { ParaStyle.PLAIN }; val depth = if (y.list == ListKind.NONE) 0 else y.level + 1
            while (open.size > depth || open.isNotEmpty() && depth == open.size && open.last() != y.list) append("</").append(tag(open.removeAt(open.lastIndex))).append('>')
            while (open.size < depth) { append('<').append(tag(y.list)).append('>'); open += y.list }
            val t = if (depth > 0) "li" else when (y.look) { Look.TITLE -> "h1"; Look.HEADING -> "h2"; Look.BODY -> "p" }
            append('<').append(t).append(" dir=\"").append(if (rtl(i)) "rtl" else "ltr").append('"'); val a = when (y.align) { Align.START -> ""; Align.RIGHT -> "right"; Align.CENTER -> "center"; Align.LEFT -> "left"; Align.JUSTIFY -> "justify" }
            val css = listOfNotNull(a.takeIf { it.isNotEmpty() }?.let { "text-align:$it" }, if (y.line > 0) "line-height:${y.line / 100}.${(y.line % 100).toString().padStart(2, '0')}" else null); if (css.isNotEmpty()) append(" style=\"").append(css.joinToString(";")).append('"'); append('>')
            if (line.isEmpty()) append("<br>") else r.runs.slice(at, at + line.length).forEach { s, e, f ->
                val css = ArrayList<String>(); f.ink?.let { css += "color:${hex(it.light)}" }; f.mark?.let { css += "background-color:${hex(it.light)}" }; if (f.size > 0) css += "font-size:${f.size}pt"; f.face?.let { css += "font-family:matn-${it.code}" }; f.latin?.let { css += "-matn-latin:${it.code}" }
                if (f.bold) append("<b>"); if (f.italic) append("<i>"); if (f.underline) append("<u>"); if (css.isNotEmpty()) append("<span style=\"").append(css.joinToString(";")).append("\">")
                append(esc(line.substring(s, e)))
                if (css.isNotEmpty()) append("</span>"); if (f.underline) append("</u>"); if (f.italic) append("</i>"); if (f.bold) append("</b>")
            }
            append("</").append(t).append('>'); at += line.length + 1
        }
        while (open.isNotEmpty()) append("</").append(tag(open.removeAt(open.lastIndex))).append('>'); append("</body></html>")
    }

    private val BLOCKS = setOf("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "ul", "ol", "tr", "table", "tbody", "thead", "section", "article", "header", "footer", "blockquote", "pre", "dl", "dt", "dd", "hr", "main", "nav", "aside", "form", "figure", "figcaption", "address", "center")
    private val SKIP = setOf("script", "style", "head", "title", "noscript", "template", "svg", "math", "select", "textarea", "iframe", "object")
    private val VOID = setOf("br", "hr", "img", "input", "meta", "link", "wbr", "col", "area", "base", "embed", "source", "track")
    private class Box(val tag: String, val fmt: Fmt, val style: ParaStyle, val pre: Boolean)

    /** null إن كان الملف كبيرًا جدًا أو بلا نص. */
    fun read(h: String): Rich? {
        if (h.length > LIMIT) return null
        val own = "<!--matn-->" in h; val out = StringBuilder(); val runs = Runs.Builder(); val styles = ArrayList<ParaStyle>(); val stack = ArrayList<Box>(); stack += Box("", Fmt.PLAIN, ParaStyle.PLAIN, false)
        var fresh = true; var style = ParaStyle.PLAIN; var space = false; var i = 0; val from = h.indexOf("<!--StartFragment-->").let { if (it >= 0) it + 20 else 0 }; val to = h.indexOf("<!--EndFragment-->").let { if (it > from) it else h.length }
        fun line() { if (!fresh) { styles += style; out.append('\n'); runs.add(1, Fmt.PLAIN); fresh = true }; space = false }
        fun put(c: Char, f: Fmt) { if (fresh) { style = stack.last().style; fresh = false }; if (space) { if (out.isNotEmpty() && out.last() != '\n') { out.append(' '); runs.add(1, f) }; space = false }; out.append(c); runs.add(1, f) }
        fun text(t: String) { val b = stack.last()
            for (c in t) if (!b.pre && (c == ' ' || c == '\n' || c == '\r' || c == '\t')) { if (!fresh) space = true } else if (c == '\n') { if (fresh) { fresh = false; style = b.style }; line() } else if (c != '\r') put(if (c == '\u00A0' && !own) ' ' else c, b.fmt) }
        i = from
        while (i < to) {
            val lt = h.indexOf('<', i).let { if (it < 0 || it > to) to else it }
            if (lt > i) text(entities(h.substring(i, lt))); if (lt >= to) break
            if (h.startsWith("<!--", lt)) { i = h.indexOf("-->", lt).let { if (it < 0) to else it + 3 }; continue }
            val next = h.getOrNull(lt + 1); if (next == null || !(next.isLetter() || next == '/' || next == '!' || next == '?')) { text("<"); i = lt + 1; continue }
            var gt = lt + 1; var quote = 0.toChar(); while (gt < to && (quote != 0.toChar() || h[gt] != '>')) { val c = h[gt]; if (quote != 0.toChar()) { if (c == quote) quote = 0.toChar() } else if ((c == '"' || c == '\'') && h[gt - 1] == '=') quote = c; gt++ }
            val raw = h.substring(lt + 1, gt); i = gt + 1; val close = raw.startsWith("/"); val name = raw.trimStart('/').takeWhile { it.isLetterOrDigit() || it == ':' }.lowercase()
            if (name.isEmpty()) continue
            if (close) { val k = stack.indexOfLast { it.tag == name }; if (name in BLOCKS || name == "td" || name == "th") { if (name == "td" || name == "th") space = true else line() }; if (k > 0) while (stack.size > k) stack.removeAt(stack.lastIndex); continue }
            if (name in SKIP) { val e = h.indexOf("</$name", i, ignoreCase = true); i = if (e < 0) to else e; continue }
            if (name == "br") { val b = stack.last(); if (fresh) { fresh = false; style = b.style }; line(); continue }
            val up = stack.last(); if (name in BLOCKS) line(); if (name in VOID || raw.endsWith("/")) continue
            if (stack.size > 400) continue
            stack += Box(name, fmt(name, attr(raw, "style"), attr(raw, "color"), up.fmt, own, name.length == 2 && name[0] == 'h' && name[1].isDigit() || name == "li" || name == "p"), para(name, raw, up.style, own), up.pre || name == "pre")
        }
        while (out.isNotEmpty() && fresh && out.last() == '\n') { out.setLength(out.length - 1); fresh = false; val all = runs.build(); val r = all.slice(0, out.length); return finish(out, r, styles) }
        if (!fresh) styles += style
        return finish(out, runs.build(), styles)
    }
    private fun finish(t: StringBuilder, r: Runs, s: List<ParaStyle>): Rich? {
        if (t.isBlank()) return null
        // فقرات Word للقوائم: نص عادي يبدأ بعلامة القائمة
        val text = t.toString(); val n = text.count { it == '\n' } + 1
        return Rich(text, if (r.length == text.length) r else Runs.of(text.length), List(n) { s.getOrElse(it) { ParaStyle.PLAIN } })
    }
    private fun attr(raw: String, name: String): String {
        val k = Regex("""(?:^|\s)$name\s*=\s*("([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE).find(raw) ?: return ""
        return entities(k.groupValues[2].ifEmpty { k.groupValues[3].ifEmpty { k.groupValues[4] } })
    }
    private fun css(s: String): Map<String, String> = if (s.isEmpty()) emptyMap() else s.split(';').mapNotNull { val c = it.indexOf(':'); if (c < 0) null else it.substring(0, c).trim().lowercase() to it.substring(c + 1).trim().lowercase() }.toMap()
    private fun fmt(tag: String, style: String, color: String, up: Fmt, own: Boolean, block: Boolean): Fmt {
        var f = up
        when (tag) { "b", "strong", "th" -> f = f.copy(bold = true); "i", "em", "cite" -> f = f.copy(italic = true); "u", "ins" -> f = f.copy(underline = true) }
        val c = css(style); if (c.isEmpty()) return f
        c["font-weight"]?.let { w -> val on = w.startsWith("bold") || (w.toIntOrNull() ?: 0) >= 600; if (on || w == "normal" || w == "400") f = f.copy(bold = on && !(block && tag[0] == 'h')) }
        c["font-style"]?.let { f = f.copy(italic = it == "italic" || it == "oblique") }
        (c["text-decoration"] ?: c["text-decoration-line"])?.let { if ("underline" in it) f = f.copy(underline = true) else if (it.startsWith("none") && tag != "a") f = f.copy(underline = false) }
        if (own) {
            c["color"]?.let { v -> f = f.copy(ink = Ink.entries.firstOrNull { hex(it.light) == v }) }; c["background-color"]?.let { v -> f = f.copy(mark = Mark.entries.firstOrNull { hex(it.light) == v }) }
            c["font-size"]?.removeSuffix("pt")?.toIntOrNull()?.let { if (it in 1..400) f = f.copy(size = it) }; c["font-family"]?.removePrefix("matn-")?.let { f = f.copy(face = Face.of(it)) }; c["-matn-latin"]?.let { f = f.copy(latin = Face.of(it)) }
        }
        return f
    }
    private fun para(tag: String, raw: String, up: ParaStyle, own: Boolean): ParaStyle {
        var p = when (tag) {
            "h1" -> up.copy(look = Look.TITLE); "h2", "h3", "h4", "h5", "h6" -> up.copy(look = Look.HEADING)
            "ul" -> up.copy(list = ListKind.BULLET, level = if (up.list == ListKind.NONE) 0 else minOf(up.level + 1, ParaStyle.MAX_LEVEL)); "ol" -> up.copy(list = ListKind.NUMBER, level = if (up.list == ListKind.NONE) 0 else minOf(up.level + 1, ParaStyle.MAX_LEVEL))
            "center" -> up.copy(align = Align.CENTER)
            else -> up
        }
        val c = css(attr(raw, "style")); val a = c["text-align"] ?: attr(raw, "align").lowercase()
        if (own) c["line-height"]?.toFloatOrNull()?.let { val n = Math.round(it * 100); if (n in 100..300) p = p.copy(line = n) }
        when (a) { "center" -> p = p.copy(align = Align.CENTER); "justify" -> p = p.copy(align = Align.JUSTIFY); "right" -> p = p.copy(align = if (attr(raw, "dir").lowercase() == "ltr") Align.RIGHT else Align.START); "left" -> p = p.copy(align = if (attr(raw, "dir").lowercase() == "rtl") Align.LEFT else Align.START); "start" -> p = p.copy(align = Align.START) }
        return p
    }
    private val NAMES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0", "laquo" to "«", "raquo" to "»", "ndash" to "–", "mdash" to "—", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "bull" to "•", "middot" to "·", "copy" to "©", "reg" to "®", "trade" to "™", "times" to "×", "deg" to "°", "zwnj" to "\u200C", "zwj" to "\u200D", "rlm" to "\u200F", "lrm" to "\u200E", "euro" to "€")
    private fun entities(s: String): String {
        if ('&' !in s) return s
        return buildString(s.length) { var i = 0
            while (i < s.length) { val c = s[i]; if (c != '&') { append(c); i++; continue }
                val e = s.indexOf(';', i); if (e < 0 || e - i > 10) { append(c); i++; continue }
                val n = s.substring(i + 1, e); val code = if (n.startsWith("#x") || n.startsWith("#X")) n.substring(2).toIntOrNull(16) else if (n.startsWith("#")) n.substring(1).toIntOrNull() else null
                val r = if (code != null) (if (Character.isValidCodePoint(code) && code !in 0xD800..0xDFFF && code != 0) String(Character.toChars(code)) else "") else NAMES[n] ?: NAMES[n.lowercase()]
                if (r == null) { append(c); i++ } else { append(r); i = e + 1 } } }
    }
}

/** البحث داخل المستند المفتوح، بالتوحيد نفسه المستعمل في القائمة. */
object Finder {
    const val MAX = 5000
    class Found(val at: IntArray, val end: IntArray, val more: Boolean) { val size get() = at.size }
    private val NONE = Found(IntArray(0), IntArray(0), false)
    /** يبحث عن العبارة كما كُتبت بمسافاتها، لا عن كلمات متفرقة. */
    /** [exact] الحروف كما كُتبت بهمزاتها وتشكيلها وحجمها، و[whole] كلمة كاملة لا جزء منها. [across] قد تبدأ الجملة في فقرة وتنتهي في التي بعدها. [max] حدّ ما يُعرض، والاستبدال بلا حد. */
    fun find(text: String, query: String, exact: Boolean = false, whole: Boolean = false, across: Boolean = true, max: Int = MAX): Found {
        if (exact) return literal(text, query, whole, max)
        val q = Arabic.key(query).trim(); if (q.isEmpty()) return NONE
        val f = Arabic.folded(text); val a = ArrayList<Int>(); val z = ArrayList<Int>(); var i = f.text.indexOf(q)
        while (i >= 0) {
            var e = f.map[i + q.length - 1] + 1; while (e < text.length && marks(text[e])) e++
            if (whole && !apart(text, f.map[i], e) || !across && ' ' in q && text.indexOf('\n', f.map[i]).let { it in 0 until e }) { i = f.text.indexOf(q, i + 1); continue }
            if (a.size >= max) return Found(a.toIntArray(), z.toIntArray(), true)
            a += f.map[i]; z += e; i = f.text.indexOf(q, i + q.length)
        }
        return Found(a.toIntArray(), z.toIntArray(), false)
    }
    private fun marks(c: Char) = c in '\u064B'..'\u065F' || c == '\u0670' || c == '\u0640'
    private fun letter(t: String, i: Int) = i in t.indices && (Character.isLetterOrDigit(if (t[i].isLowSurrogate() && i > 0) t.codePointAt(i - 1) else t.codePointAt(i)) || marks(t[i]))
    private fun apart(t: String, a: Int, z: Int) = !(letter(t, a - 1) && letter(t, a)) && !(letter(t, z) && letter(t, z - 1))
    private fun literal(text: String, q: String, whole: Boolean, max: Int): Found {
        if (q.isBlank()) return NONE; val a = ArrayList<Int>(); val z = ArrayList<Int>(); var i = text.indexOf(q)
        while (i >= 0) {
            val e = i + q.length
            // التشكيل بعد آخر حرف يعني كلمة أخرى مكتوبة بغير ما طُلب
            if (e < text.length && marks(text[e]) || whole && !apart(text, i, e)) { i = text.indexOf(q, i + 1); continue }
            if (a.size >= max) return Found(a.toIntArray(), z.toIntArray(), true)
            a += i; z += e; i = text.indexOf(q, e)
        }
        return Found(a.toIntArray(), z.toIntArray(), false)
    }
}
