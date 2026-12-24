package ly.emad.khana

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * ملفات Word: تعديل النص داخل الملف نفسه (نفس الخط والتنسيق بالضبط)، وتحويل صفحة نموذج لملف Word كل نصوصه تتعدّل.
 * ما فيه شي من أندرويد هنا، باش نجربوه على الكمبيوتر كذلك.
 */
object Docx {
    const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val XMLNS = "http://www.w3.org/XML/1998/namespace"

    fun unzip(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; if (!e.isDirectory) out[e.name] = z.readBytes() }
        }
        require(out.containsKey("word/document.xml")) { "هذا الملف ليس ملف Word (docx)" }
        return out
    }

    fun zip(files: Map<String, ByteArray>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            val order = files.keys.sortedBy { if (it == "[Content_Types].xml") 0 else 1 }
            for (n in order) { z.putNextEntry(ZipEntry(n)); z.write(files[n]!!); z.closeEntry() }
        }
        return bo.toByteArray()
    }

    private fun parse(xml: ByteArray) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(xml))

    private fun write(d: org.w3c.dom.Document): ByteArray {
        val bo = ByteArrayOutputStream()
        TransformerFactory.newInstance().newTransformer().apply { setOutputProperty(OutputKeys.ENCODING, "UTF-8"); setOutputProperty(OutputKeys.INDENT, "no") }.transform(DOMSource(d), StreamResult(bo))
        return bo.toByteArray()
    }

    private fun owner(n: Node): Element? { var x: Node? = n.parentNode; while (x != null) { if (x is Element && x.namespaceURI == W && x.localName == "p") return x; x = x.parentNode }; return null }

    /** فقرات الملف بالترتيب، وكل فقرة نصوصها (w:t) اللي تخصها هي بس. */
    private fun paras(d: org.w3c.dom.Document): List<Pair<Element, List<Element>>> {
        val ps = d.getElementsByTagNameNS(W, "p"); val list = ArrayList<Pair<Element, MutableList<Element>>>()
        val idx = HashMap<Element, Int>()
        for (i in 0 until ps.length) { val p = ps.item(i) as Element; idx[p] = list.size; list += p to ArrayList() }
        val ts = d.getElementsByTagNameNS(W, "t")
        for (i in 0 until ts.length) { val t = ts.item(i) as Element; val p = owner(t) ?: continue; list[idx[p]!!].second += t }
        return list
    }

    /** نص كل فقرة في الملف (حتى الفاضية، باش الأرقام تبقى ثابتة). */
    fun paragraphs(bytes: ByteArray): List<String> = paras(parse(unzip(bytes)["word/document.xml"]!!)).map { (_, ts) -> ts.joinToString("") { it.textContent } }

    /** يعدّل نصوص فقرات: يغيّر بس الحروف اللي تبدّلت، وباقي التنسيق (الخط، الحجم، اللون، العريض) يبقى زي ما هو. */
    fun edit(bytes: ByteArray, edits: Map<Int, String>): ByteArray {
        val files = unzip(bytes); val d = parse(files["word/document.xml"]!!)
        val list = paras(d)
        for ((i, nt) in edits) {
            if (i !in list.indices) continue
            val (p, ts) = list[i]
            val old = ts.joinToString("") { it.textContent }
            if (old == nt) continue
            if (ts.isEmpty()) { // فقرة فاضية: نزيدوا نص بتنسيق الفقرة
                val r = d.createElementNS(W, "w:r")
                (p.getElementsByTagNameNS(W, "rPr").item(0) as? Element)?.let { r.appendChild(rename(d, it.cloneNode(true) as Element)) }
                // فقرة فاضية من غير تنسيق: لو النص عربي نخلّوها من اليمين لليسار
                if (nt.any { it in '\u0600'..'\u06FF' }) {
                    if (p.getElementsByTagNameNS(W, "pPr").length == 0) { val pp = d.createElementNS(W, "w:pPr"); pp.appendChild(d.createElementNS(W, "w:bidi")); p.insertBefore(pp, p.firstChild) }
                    if (r.getElementsByTagNameNS(W, "rPr").length == 0) { val rp = d.createElementNS(W, "w:rPr"); rp.appendChild(d.createElementNS(W, "w:rtl")); r.appendChild(rp) }
                }
                val t = d.createElementNS(W, "w:t"); t.setAttributeNS(XMLNS, "xml:space", "preserve"); t.textContent = nt; r.appendChild(t); p.appendChild(r); continue
            }
            val texts = ts.map { it.textContent }
            replaceIn(texts, old, nt).forEachIndexed { k, s -> if (s != texts[k]) { ts[k].textContent = s; ts[k].setAttributeNS(XMLNS, "xml:space", "preserve") } }
        }
        files["word/document.xml"] = write(d)
        return zip(files)
    }

    // تنسيق الفقرة (w:pPr/w:rPr) يصير تنسيق الكلام نفسه
    private fun rename(d: org.w3c.dom.Document, e: Element): Element = e

    /** يوزّع التعديل على قطع النص (runs): الحروف اللي ما تغيرتش تبقى في قطعها بتنسيقها. */
    fun replaceIn(texts: List<String>, old: String, new: String): List<String> {
        var p = 0; while (p < old.length && p < new.length && old[p] == new[p]) p++
        var s = 0; while (s < old.length - p && s < new.length - p && old[old.length - 1 - s] == new[new.length - 1 - s]) s++
        val q = old.length - s; val mid = new.substring(p, new.length - s)
        val starts = IntArray(texts.size); var acc = 0; texts.forEachIndexed { i, t -> starts[i] = acc; acc += t.length }
        // تبديل: الجديد يمشي لقطعة أول حرف تبدّل (ياخذ تنسيقها). إضافة بس: يمشي للقطعة اللي قبله
        val anchor = when {
            q > p -> texts.indices.first { i -> starts[i] <= p && p < starts[i] + texts[i].length }
            p == 0 -> texts.indices.firstOrNull { texts[it].isNotEmpty() } ?: 0
            else -> texts.indices.first { i -> starts[i] < p && p <= starts[i] + texts[i].length }
        }
        return texts.mapIndexed { i, t ->
            val st = starts[i]
            val before = t.substring(0, (p - st).coerceIn(0, t.length))
            val after = t.substring((q - st).coerceIn(0, t.length))
            if (i == anchor) before + mid + after else before + after
        }
    }
}
