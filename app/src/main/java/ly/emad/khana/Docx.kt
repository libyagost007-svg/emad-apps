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

    // ===================== صفحة نموذج → ملف Word =====================

    /** نص في ملف Word: مكانه بالنقاط على الصفحة، وخطه وحجمه ولونه. */
    class Text(val x: Float, val y: Float, val w: Float, val h: Float, val text: String, val font: String, val sizePt: Float, val color: Int, val rtl: Boolean)
    class Sheet(val wPt: Float, val hPt: Float, val background: ByteArray, val texts: List<Text>)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun tw(pt: Float) = Math.round(pt * 20)
    private fun emu(pt: Float) = Math.round(pt * 12700.0)

    /**
     * كل صفحة: صورة النموذج من غير نصوصه (الخطوط والجداول والشعار) ورا الكلام،
     * وفوقها كل نص في إطار في مكانه بالضبط، يتعدّل في Word.
     */
    fun fromSheets(sheets: List<Sheet>): ByteArray {
        require(sheets.isNotEmpty())
        val body = StringBuilder()
        sheets.forEachIndexed { i, s ->
            val n = i + 1; val cx = emu(s.wPt); val cy = emu(s.hPt)
            body.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"20\" w:lineRule=\"exact\"/></w:pPr><w:r><w:drawing>")
            body.append("<wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" relativeHeight=\"$n\" behindDoc=\"1\" locked=\"1\" layoutInCell=\"1\" allowOverlap=\"1\">")
            body.append("<wp:simplePos x=\"0\" y=\"0\"/><wp:positionH relativeFrom=\"page\"><wp:posOffset>0</wp:posOffset></wp:positionH><wp:positionV relativeFrom=\"page\"><wp:posOffset>0</wp:posOffset></wp:positionV>")
            body.append("<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:wrapNone/><wp:docPr id=\"$n\" name=\"page$n\"/><wp:cNvGraphicFramePr/>")
            body.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\"$n\" name=\"page$n.png\"/><pic:cNvPicPr/></pic:nvPicPr>")
            body.append("<pic:blipFill><a:blip r:embed=\"rIdP$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
            body.append("</a:graphicData></a:graphic></wp:anchor></w:drawing></w:r></w:p>")
            for (t in s.texts) {
                if (t.text.isBlank()) continue
                val hp = Math.round(t.sizePt * 2).coerceAtLeast(2)
                val col = String.format("%06X", t.color and 0xFFFFFF)
                body.append("<w:p><w:pPr><w:framePr w:w=\"${tw(t.w)}\" w:h=\"${tw(t.h)}\" w:hRule=\"exact\" w:wrap=\"around\" w:vAnchor=\"page\" w:hAnchor=\"page\" w:x=\"${tw(t.x)}\" w:y=\"${tw(t.y)}\"/>")
                body.append("<w:spacing w:before=\"0\" w:after=\"0\" w:line=\"${tw(t.h)}\" w:lineRule=\"exact\"/><w:ind w:left=\"0\" w:right=\"0\"/><w:jc w:val=\"${if (t.rtl) "right" else "left"}\"/></w:pPr>")
                body.append("<w:r><w:rPr><w:rFonts w:ascii=\"${esc(t.font)}\" w:hAnsi=\"${esc(t.font)}\" w:cs=\"${esc(t.font)}\"/><w:color w:val=\"$col\"/><w:sz w:val=\"$hp\"/><w:szCs w:val=\"$hp\"/>${if (t.rtl) "<w:rtl/>" else ""}</w:rPr>")
                body.append("<w:t xml:space=\"preserve\">${esc(t.text)}</w:t></w:r></w:p>")
            }
            if (i < sheets.size - 1) body.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\"/></w:pPr><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        }
        val first = sheets[0]
        val doc = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:document xmlns:w=\"$W\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>$body" +
            "<w:sectPr><w:pgSz w:w=\"${tw(first.wPt)}\" w:h=\"${tw(first.hPt)}\"/><w:pgMar w:top=\"0\" w:right=\"0\" w:bottom=\"0\" w:left=\"0\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>"
        val rels = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        rels.append("<Relationship Id=\"rIdS\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        sheets.indices.forEach { rels.append("<Relationship Id=\"rIdP${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/page${it + 1}.png\"/>") }
        rels.append("</Relationships>")
        val files = LinkedHashMap<String, ByteArray>()
        files["[Content_Types].xml"] = ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>").toByteArray()
        files["_rels/.rels"] = ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>").toByteArray()
        files["word/document.xml"] = doc.toByteArray()
        files["word/_rels/document.xml.rels"] = rels.toString().toByteArray()
        files["word/styles.xml"] = ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:styles xmlns:w=\"$W\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Arial\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/><w:lang w:val=\"ar-LY\" w:bidi=\"ar-LY\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults></w:styles>").toByteArray()
        sheets.forEachIndexed { i, s -> files["word/media/page${i + 1}.png"] = s.background }
        return zip(files)
    }
}
