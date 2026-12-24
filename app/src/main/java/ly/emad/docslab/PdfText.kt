package ly.emad.docslab

import android.graphics.Typeface
import android.graphics.text.TextRunShaper
import android.os.Build
import android.text.TextPaint
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/** تجربة: يصلّح جدول الحروف في PDF الخارج من أندرويد، باش النص العربي ينتسخ وينبحث. رقم الشكل في الملف هو رقمه في الخط نفسه. */
object PdfText {
    /** كل شكل في الخط: أي حروف يمثلها فعلًا في كلمات المستند. */
    fun learn(text: String, tf: Typeface): Map<Int, String> {
        val p = TextPaint(1).apply { textSize = 100f; typeface = tf }; val votes = HashMap<Int, HashMap<String, Int>>(); val hard = ArrayList<Pair<String, List<Int>>>()
        fun vote(g: Int, s: String) { val m = votes.getOrPut(g) { HashMap() }; m[s] = (m[s] ?: 0) + 1 }
        for (w in text.split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()) {
            val rtl = w.any { it in '\u0600'..'\u08FF' }; for (part in if (rtl) Regex("[\u0600-\u060B\u060D-\u065F\u066E-\u08FF]+|[^\u0600-\u060B\u060D-\u065F\u066E-\u08FF]+").findAll(w).map { it.value } else sequenceOf(w)) {
                val r = part.any { it in '\u0600'..'\u08FF' }; val g = TextRunShaper.shapeTextRun(part, 0, part.length, 0, part.length, 0f, 0f, r, p)
                var ids = (0 until g.glyphCount()).map { g.getGlyphId(it) }; if (r) ids = ids.reversed(); if (ids.size == part.length) ids.forEachIndexed { i, x -> vote(x, part[i].toString()) } else hard += part to ids }
        }
        fun best(g: Int) = votes[g]?.maxByOrNull { it.value }?.key
        repeat(3) { for ((w, ids) in hard) { var a = 0; var i = 0; while (i < ids.size) { val b = best(ids[i]); if (b != null && w.startsWith(b, a)) { a += b.length; i++ } else break }
            var e = w.length; var j = ids.size; while (j > i) { val b = best(ids[j - 1]); if (b != null && e - b.length >= a && w.startsWith(b, e - b.length)) { e -= b.length; j-- } else break }
            if (j - i == 1 && e > a) vote(ids[i], w.substring(a, e)) } }
        return votes.mapValues { it.value.maxByOrNull { x -> x.value }!!.key }
    }
    fun fix(c: android.content.Context, f: File, out: File, text: String, tf: Typeface): String {
        if (Build.VERSION.SDK_INT < 31) return "api"; if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(c)
        val t0 = System.nanoTime(); val map = learn(text, tf); val t1 = System.nanoTime(); var n = 0
        PDDocument.load(f).use { d -> val seen = HashSet<COSBase>()
            for (pg in d.pages) { val fs = pg.resources.cosObject.getDictionaryObject(COSName.FONT) as? COSDictionary ?: continue
                for (k in fs.keySet()) { val o = fs.getDictionaryObject(k) as? COSDictionary ?: continue; if (!seen.add(o)) continue; if (o.getNameAsString(COSName.SUBTYPE) != "Type0") continue
                    val s = COSStream(); s.createOutputStream(COSName.FLATE_DECODE).use { w -> val sb = StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CMapName /X def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
                        for (ch in map.entries.sortedBy { it.key }.chunked(100)) { sb.append("${ch.size} beginbfchar\n"); for ((g, u) in ch) sb.append("<%04X> <%s>\n".format(java.util.Locale.US, g, u.map { "%04X".format(java.util.Locale.US, it.code) }.joinToString(""))); sb.append("endbfchar\n") }
                        sb.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend"); w.write(sb.toString().toByteArray(Charsets.ISO_8859_1)) }
                    o.setItem(COSName.TO_UNICODE, s); n++ } }
            d.save(out) }
        return "fonts=$n glyphs=${map.size} learn=${(t1 - t0) / 1_000_000}ms write=${(System.nanoTime() - t1) / 1_000_000}ms"
    }
}
