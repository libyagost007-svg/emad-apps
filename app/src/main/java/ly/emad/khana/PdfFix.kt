package ly.emad.khana

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/**
 * يضبط ملف PDF الخارج من طباعة صفحة الويب (Skia):
 * 1) مقاس كل صفحة كما هو في المستند (الطباعة كلها على ورقة واحدة أكبر قليلًا، وقد يكون في المستند صفحات طولية وعرضية معًا).
 * 2) نص الحروف المركّبة: الرسم الواحد الذي يمثل أكثر من حرف (لا، لأ، لله) يُكتب بحيث يخرج النص صحيحًا عند النسخ والبحث.
 * لا شيء من أندرويد هنا، حتى يُختبر على الحاسوب كذلك.
 */
object PdfFix {
    private val L1 = Charsets.ISO_8859_1

    /** sizes: العرض والارتفاع بالنقاط لكل صفحة. يرجع عدد الصفحات في الملف. */
    fun fix(src: File, dst: File, sizes: List<FloatArray>): Int = RandomAccessFile(src, "r").use { f ->
        val len = f.length()
        fun read(at: Long, n: Int): ByteArray { val b = ByteArray(n.coerceAtMost((len - at).toInt().coerceAtLeast(0))); f.seek(at); f.readFully(b); return b }
        val tail = String(read((len - 1500).coerceAtLeast(0), 1500), L1)
        val xref = Regex("startxref\\s+(\\d+)").findAll(tail).last().groupValues[1].toLong()
        val table = String(read(xref, (len - xref).toInt()), L1)
        require(table.startsWith("xref")) { "xref" }
        val trailer = table.substring(table.indexOf("trailer") + 7, table.indexOf("startxref")).trim()
        // جدول العناوين: رقم الكائن ← مكانه
        val off = java.util.TreeMap<Int, Long>()
        val lines = table.substring(0, table.indexOf("trailer")).split('\n', '\r').filter { it.isNotBlank() }.drop(1)
        var at = 0
        while (at < lines.size) {
            val (a, n) = lines[at].trim().split(' ').map { it.toInt() }; at++
            for (i in 0 until n) { val l = lines[at++]; if (l.trim().endsWith("n")) off[a + i] = l.trim().substring(0, 10).toLong() }
        }
        val order = off.entries.sortedBy { it.value }
        val end = HashMap<Int, Long>(); order.forEachIndexed { i, e -> end[e.key] = if (i + 1 < order.size) order[i + 1].value else xref }
        fun size(id: Int) = end[id]!! - off[id]!!
        fun obj(id: Int) = read(off[id]!!, size(id).toInt())
        /** قاموس الكائن بلا بيانات stream. */
        fun dict(id: Int): String {
            if (size(id) <= 8192) return String(obj(id), L1).substringBefore("stream")
            val h = String(read(off[id]!!, 8192), L1)
            return if (h.contains("stream")) h.substringBefore("stream") else String(obj(id), L1).substringBefore("stream")
        }

        val dicts = off.keys.associateWith { dict(it) }
        val root = Regex("/Root\\s+(\\d+)").find(trailer)!!.groupValues[1].toInt()
        val top = Regex("/Pages\\s+(\\d+)").find(dicts[root]!!)!!.groupValues[1].toInt()
        val pages = ArrayList<Int>()
        fun walk(id: Int) {
            val d = dicts[id] ?: return
            if (Regex("/Type\\s*/Pages\\b").containsMatchIn(d)) Regex("(\\d+)\\s+\\d+\\s+R").findAll(d.substringAfter("/Kids").substringBefore("]")).forEach { walk(it.groupValues[1].toInt()) } else pages += id
        }
        walk(top)

        // محتوى الصفحات (ومعه النماذج المتداخلة)، وأسماء الخطوط فيه ← جدول ToUnicode لكل خط
        val contents = LinkedHashMap<Int, Map<String, Int>>()
        val fresh = HashMap<Int, ByteArray>()
        fun fonts(d: String): Map<String, Int> = Regex("/([A-Za-z0-9_.]+)\\s+(\\d+)\\s+0\\s+R").findAll(d.substringAfter("/Font", "").substringAfter("<<").substringBefore(">>"))
            .mapNotNull { m -> dicts[m.groupValues[2].toInt()]?.let { Regex("/ToUnicode\\s+(\\d+)").find(it) }?.let { m.groupValues[1] to it.groupValues[1].toInt() } }.toMap()
        pages.forEachIndexed { i, id ->
            val d = dicts[id]!!
            val c = d.substringAfter("/Contents", "").trimStart()
            val ids = if (c.startsWith("[")) Regex("(\\d+)\\s+\\d+\\s+R").findAll(c.substringBefore("]")).map { it.groupValues[1].toInt() }.toList() else listOfNotNull(c.substringBefore(" ").toIntOrNull())
            val fs = fonts(d); ids.forEach { contents[it] = fs }
            val s = sizes.getOrNull(i) ?: return@forEachIndexed
            val m = Regex("/MediaBox\\s*\\[([^]]+)]").find(d) ?: return@forEachIndexed
            val (x0, _, _, y1) = m.groupValues[1].trim().split(Regex("\\s+")).map { it.toFloat() }
            fresh[id] = (d.substring(0, m.range.first) + "/MediaBox [${num(x0)} ${num(y1 - s[1])} ${num(x0 + s[0])} ${num(y1)}]" + d.substring(m.range.last + 1)).toByteArray(L1)
        }
        for ((id, d) in dicts) if (d.contains("/Subtype /Form")) contents[id] = fonts(d)
        // الجولة الأولى: كل رسم، أي حروف يمثلها فعلًا في هذا المستند
        val votes = HashMap<Int, HashMap<String, HashMap<String, Int>>>()
        for ((id, fs) in contents) {
            val t = text(obj(id)) ?: continue; var cur: Int? = null
            scan(t, { cur = fs[it] }) { actual, _, g, _ ->
                val v = cur?.let { votes.getOrPut(it) { HashMap() } }
                if (v != null) for ((x, u) in pairs(actual, g)) { val k = v.getOrPut(x) { HashMap() }; k[u] = (k[u] ?: 0) + 1 }
                null
            }
        }
        val maps = HashMap<Int, CMap>()
        contents.values.flatMap { it.values }.toSet().forEach { id -> text(obj(id))?.let { t -> CMap.read(t) }?.let { it.settle(votes[id] ?: emptyMap()); maps[id] = it } }

        BufferedOutputStream(dst.outputStream(), 1 shl 16).use { raw ->
            val o = Counting(raw)
            o.write(read(0, order.first().value.toInt()))
            val pos = java.util.TreeMap<Int, Long>()
            for ((id, _) in order) {
                pos[id] = o.n
                val done = fresh[id] ?: maps[id]?.let { pack(obj(id), it.write()) } ?: contents[id]?.let { fs -> val b = obj(id); text(b)?.let { t -> pack(b, spans(t, fs, maps)) } }
                if (done != null) { o.write(done); continue }
                var p = off[id]!!; val e = end[id]!!
                val buf = ByteArray(1 shl 16)
                while (p < e) { f.seek(p); val n = f.read(buf, 0, minOf(buf.size.toLong(), e - p).toInt()); if (n <= 0) break; o.write(buf, 0, n); p += n }
            }
            val x = o.n; val max = pos.lastKey()
            val sb = StringBuilder("xref\n0 ${max + 1}\n0000000000 65535 f \n")
            for (i in 1..max) sb.append(pos[i]?.let { String.format(java.util.Locale.US, "%010d 00000 n \n", it) } ?: "0000000000 65535 f \n")
            sb.append("trailer\n").append(trailer).append("\nstartxref\n").append(x).append("\n%%EOF")
            o.write(sb.toString().toByteArray(L1))
        }
        pages.size
    }

    private fun num(v: Float): String = String.format(java.util.Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

    private class Counting(val o: OutputStream) : OutputStream() {
        var n = 0L
        override fun write(b: Int) { o.write(b); n++ }
        override fun write(b: ByteArray, s: Int, l: Int) { o.write(b, s, l); n += l }
    }

    /** نص stream بعد فك ضغطه، أو null إن كان بضغط آخر. */
    private fun text(b: ByteArray): String? {
        val head = String(b, 0, minOf(b.size, 8192), L1)
        val s = head.indexOf("stream"); if (s < 0) return null
        val d = head.substring(0, s)
        val n = Regex("/Length\\s+(\\d+)(?!\\s+\\d+\\s+R)").find(d)?.groupValues?.get(1)?.toInt() ?: return null
        val from = s + 6 + (if (head[s + 6] == '\r') 2 else 1)
        if (d.contains("/FlateDecode")) return String(inflate(b, from, n), L1)
        return if (d.contains("/Filter")) null else String(b, from, n, L1)
    }

    /** يعيد كتابة stream بمحتوى جديد. */
    private fun pack(b: ByteArray, t: String): ByteArray {
        val d = String(b, 0, minOf(b.size, 8192), L1).substringBefore("stream")
        val bo = ByteArrayOutputStream()
        DeflaterOutputStream(bo, Deflater(Deflater.DEFAULT_COMPRESSION)).use { it.write(t.toByteArray(L1)) }
        val nd = (if (d.contains("/FlateDecode")) d else d.replaceFirst("<<", "<</Filter /FlateDecode ")).replace(Regex("/Length\\s+\\d+"), "/Length ${bo.size()}")
        return (nd + "stream\n").toByteArray(L1) + bo.toByteArray() + "\nendstream\nendobj\n".toByteArray(L1)
    }

    private fun inflate(b: ByteArray, from: Int, n: Int): ByteArray {
        val i = Inflater(); i.setInput(b, from, n); val bo = ByteArrayOutputStream(n * 4); val buf = ByteArray(1 shl 16)
        while (!i.finished()) { val k = i.inflate(buf); if (k == 0 && (i.needsInput() || i.needsDictionary())) break; bo.write(buf, 0, k) }
        i.end(); return bo.toByteArray()
    }

    private const val OPEN = "/Span<</ActualText "

    /**
     * يمر على محتوى صفحة سطرًا سطرًا (بلا Regex: الصفحة قد تحمل آلاف القطع). font: عند كل اختيار خط.
     * span(النص الفعلي بالست عشري، القوس المكتوب حرفًا، الرسوم، الأسطر الداخلية): يرجع البديل، أو null ليبقى كما هو.
     */
    private fun scan(t: String, font: (String) -> Unit, out: StringBuilder? = null, span: (String, String, List<String>, String) -> String?) {
        fun tf(a: Int, b: Int) { if (b - a > 4 && t[a] == '/' && t.startsWith(" Tf", b - 3)) font(t.substring(a + 1, t.indexOf(' ', a))) }
        var i = 0; var done = 0; val n = t.length
        while (i < n) {
            var e = t.indexOf('\n', i); if (e < 0) e = n
            if (t[i] == '/') {
                if (t.startsWith(OPEN, i) && t.startsWith(" >> BDC", e - 7)) {
                    val v = t.substring(i + OPEN.length, e - 7); val g = ArrayList<String>(); val from = e + 1; var p = from; var ok = true
                    while (p < n) {
                        var q = t.indexOf('\n', p); if (q < 0) q = n
                        if (q - p == 3 && t.startsWith("EMC", p)) break
                        if (t[p] == '/' && !t.startsWith(" Tf", q - 3)) { ok = false; break }
                        tf(p, q)
                        if (t.startsWith("> Tj", q - 4)) { val x = t.lastIndexOf('<', q); g += t.substring(x + 1, q - 4).uppercase() }
                        p = q + 1
                    }
                    if (ok && p < n) {
                        val hex = if (v.startsWith("<FEFF")) v.substring(5, v.length - 1) else ""; val lit = if (v.startsWith("(")) v.substring(1, v.length - 1) else ""
                        val r = span(hex, lit, if (g.any { it.length == 2 }) g.flatMap { it.chunked(2) } else g.flatMap { it.chunked(4) }, t.substring(from, p))
                        val next = minOf(n, p + 4); if (r != null && out != null) { out.append(t, done, i).append(r); done = next }
                        i = next; continue
                    }
                } else tf(i, e)
            }
            i = e + 1
        }
        out?.append(t, done, n)
    }

    /** كل رسم وحروفه: رسم واحد يأخذ النص كله، وحرف مع حركته رسمان مرتبان من اليسار، أي بعكس ترتيب النص. */
    private fun pairs(actual: String, g: List<String>): List<Pair<String, String>> {
        val u = actual.uppercase()
        if (g.size == 1) return listOf(g[0] to u)
        val c = u.chunked(4); if (c.size != g.size || c.none { arabic(it) }) return emptyList()
        return g.zip(c.reversed())
    }

    /** يحذف ActualText حين يكفي جدول الخط: بعض القارئات (pdfium) تعكس الكلمة التي تتخللها هذه العلامات. */
    private fun spans(t: String, fonts: Map<String, Int>, maps: Map<Int, CMap>): String {
        var cur: CMap? = null; val out = StringBuilder(t.length)
        scan(t, { n -> cur = fonts[n]?.let { maps[it] } }, out) { actual, lit, g, body ->
            val u = if (g.size == 1) cur?.map?.get(g[0]) else null
            when {
                // قوس معكوس الرسم في سطر عربي: القارئات تعكسه بنفسها
                lit.isNotEmpty() -> if (u != null && u != "0020" && lit.last() in "()[]{}<>") body else null
                // حرف مع حركته يبقى بنصه: مكان الحركة لا يكفي لمعرفة ترتيبها
                u != null && u == ligature(actual) -> body
                actual.length >= 8 -> "$OPEN<FEFF${ligature(actual)}> >> BDC\n${body}EMC\n"
                else -> null
            }
        }
        return out.toString()
    }

    /** جدول ToUnicode: رقم الرسم ← حروفه. */
    private class CMap(val head: String, val tail: String, val map: java.util.TreeMap<String, String>) {
        /** أشكال العرض (FE8E…) تصير حروفها الأصلية، بحسب ما استُعمل فعلًا. */
        fun settle(votes: Map<String, Map<String, Int>>) {
            for ((g, v) in votes) { val old = map[g]; if (old == null || shape(old)) map[g] = v.maxBy { it.value }.key }
            for (g in map.keys.toList()) {
                var u = map[g]!!
                if (shape(u)) { val n = java.text.Normalizer.normalize(u.toInt(16).toChar().toString(), java.text.Normalizer.Form.NFKC); if (n.isNotBlank() && n[0] != ' ') u = n.map { String.format(java.util.Locale.US, "%04X", it.code) }.joinToString("") }
                map[g] = ligature(u)
            }
        }
        private fun shape(h: String) = h.length == 4 && h.toInt(16).let { it in 0xFB50..0xFDFF || it in 0xFE70..0xFEFC }
        fun write(): String {
            val sb = StringBuilder(head)
            map.entries.chunked(100).forEach { c -> sb.append("${c.size} beginbfchar\n"); c.forEach { sb.append("<${it.key}> <${it.value}>\n") }; sb.append("endbfchar\n") }
            return sb.append(tail).toString()
        }
        companion object {
            fun read(t: String): CMap? {
                val a = t.indexOf("endcodespacerange"); val e = t.indexOf("endcmap"); if (a < 0 || e < a) return null
                val map = java.util.TreeMap<String, String>()
                val mid = t.substring(a + 17, e)
                Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL).findAll(mid).forEach { b ->
                    Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(b.groupValues[1]).forEach { if (it.groupValues[2] != "0000") map[it.groupValues[1].uppercase()] = it.groupValues[2].uppercase() } } // 0000: رسم بلا حرف معروف
                Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL).findAll(mid).forEach { b ->
                    Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(b.groupValues[1]).forEach { m ->
                        val w = m.groupValues[1].length; val x = m.groupValues[1].toInt(16); val y = m.groupValues[2].toInt(16)
                        val u = m.groupValues[3].uppercase(); val last = u.takeLast(4).toInt(16)
                        for (i in x..y) map[String.format(java.util.Locale.US, "%0${w}X", i)] = u.dropLast(4) + String.format(java.util.Locale.US, "%04X", last + i - x)
                    } }
                return CMap(t.substring(0, a + 17) + "\n", t.substring(e), map)
            }
        }
    }

    private val LAM_ALEF = mapOf("06440627" to "FEFB", "06440623" to "FEF7", "06440625" to "FEF9", "06440622" to "FEF5")

    /**
     * رسم واحد لعدة حروف عربية: لام ألف لها رمز واحد معروف. وما عداها يُكتب معكوسًا،
     * لأن قارئات PDF تقرأ السطر العربي من اليسار ثم تعكسه حرفًا حرفًا، فيعود صحيحًا.
     */
    internal fun ligature(hex: String): String {
        val h = hex.uppercase()
        val u = h.chunked(4)
        if (u.any { it.length != 4 } || u.none { arabic(it) } || u.any { !arabic(it) && it != "0640" }) return hex
        return u.reversed().joinToString("")
    }

    private fun arabic(h: String) = h.toInt(16).let { it in 0x0600..0x06FF || it in 0x0750..0x077F || it in 0xFB50..0xFEFC }
}
