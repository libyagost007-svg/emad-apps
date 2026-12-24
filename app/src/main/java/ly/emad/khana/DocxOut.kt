package ly.emad.khana

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * يكتب صفحات (DPage) ملف Word حقيقي: كل سطر فقرة في مكانه (المسافات بالنقاط)، والجداول جداول، والأعمدة المتجاورة جدول من غير حدود،
 * والشعارات والسطور المرسومة في مكانها ورا الكلام، والخطوط المرفقة مدموجة في الملف باش يطلع نفس الشكل على أي جهاز.
 * fontBytes(face): ملف الخط لمفتاحه، ولا null.
 */
class DocxOut(private val fontBytes: (String) -> ByteArray?) {
    private val W = Docx.W
    private class Emb(val name: String, val bold: Boolean, val italic: Boolean, val face: String)
    private val fonts = LinkedHashMap<String, Emb>()
    private val names = LinkedHashSet<String>()
    private val media = LinkedHashMap<String, ByteArray>()
    private var ids = 1

    private fun esc(s: String): String {
        val b = StringBuilder(s.length + 8)
        for (c in s) when {
            c == '&' -> b.append("&amp;"); c == '<' -> b.append("&lt;"); c == '>' -> b.append("&gt;"); c == '"' -> b.append("&quot;")
            c < ' ' && c != '\t' || c == '\uFFFE' || c == '\uFFFF' -> b.append(' ')
            else -> b.append(c)
        }
        return b.toString()
    }
    private fun tw(pt: Float) = (pt * 20).roundToInt()
    private fun emu(pt: Float) = (pt * 12700.0).toLong()
    private fun hex(c: Int) = String.format(Locale.US, "%06X", c and 0xFFFFFF)

    // ---------- الكلام ----------

    private fun isAr(c: Char) = c in '\u0590'..'\u08FF' || c in '\uFB1D'..'\uFDFF' || c in '\uFE70'..'\uFEFC'
    private fun isLat(c: Char) = c.isLetterOrDigit() && !isAr(c)

    /** كل قطعة ينكتب معاها اتجاهها: العربي rtl، واللاتيني والأرقام (ومعاها / . - : اللي بينها) من غيره، باش 2026/12/24 ما تنقلبش. */
    private fun split(t: String, rtl: Boolean): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>(); val b = StringBuilder(); var i = 0
        fun flush() { if (b.isNotEmpty()) { out += b.toString() to true; b.clear() } }
        if (!rtl && t.none { isAr(it) }) return listOf(t to false)
        while (i < t.length) {
            if (isLat(t[i])) {
                // من أول حرف لاتيني/رقم لين آخر واحد ما بينهمش عربي
                var e = i; var k = i
                while (k < t.length && !isAr(t[k])) { if (isLat(t[k]) || t[k] == '%') e = k; k++ }
                // المسافة بين رقمين منفصلين في سطر عربي تقعد من اليمين لليسار: نقطعوا عند المسافة لو الجهتين أرقام بس
                var s = i
                while (s <= e) {
                    var x = s; while (x <= e && t[x] != ' ') x++
                    var stop = x
                    if (rtl) { // كلمات لاتينية متتابعة تقعد مع بعضها
                        while (stop <= e) {
                            var y = stop + 1; while (y <= e && t[y] == ' ') y++
                            var z = y; while (z <= e && t[z] != ' ') z++
                            val a = t.substring(s, stop); val n = t.substring(y, minOf(z, e + 1))
                            if (a.any { it.isLetter() } || n.any { it.isLetter() }) stop = z else break
                        }
                    } else stop = e + 1
                    flush(); out += t.substring(s, min(stop, e + 1)) to false
                    s = min(stop, e + 1); while (s <= e && t[s] == ' ') { b.append(' '); s++ }
                }
                i = e + 1
            } else { b.append(t[i]); i++ }
        }
        flush()
        return if (rtl) out else out.map { (s, r) -> s to (r && s.any { isAr(it) }) }
    }

    private fun rpr(r: TRun, rtl: Boolean): String {
        names += r.font
        // خطوطنا ما فيهاش ملف مايل: ندمجوا العادي، والبرنامج يميّله. لو انكتب على إنه مايل ما يميلش
        if (r.face != null) fonts.getOrPut(r.font + "|" + r.bold + "|false") { Emb(r.font, r.bold, false, r.face) }
        val f = esc(r.font); val hp = max(2, (r.size * 2).roundToInt()); val s = StringBuilder("<w:rPr><w:rFonts w:ascii=\"$f\" w:hAnsi=\"$f\" w:eastAsia=\"$f\" w:cs=\"$f\"/>")
        if (r.bold) s.append("<w:b/><w:bCs/>"); if (r.italic) s.append("<w:i/><w:iCs/>")
        s.append("<w:color w:val=\"${hex(r.color)}\"/>")
        if (r.spacing != 0f) s.append("<w:spacing w:val=\"${tw(r.spacing)}\"/>")
        if (r.scale != 100) s.append("<w:w w:val=\"${r.scale.coerceIn(10, 600)}\"/>")
        if (r.rise != 0f) s.append("<w:position w:val=\"${(r.rise * 2).roundToInt()}\"/>")
        s.append("<w:sz w:val=\"$hp\"/><w:szCs w:val=\"$hp\"/>")
        if (r.unsure) s.append(if (lum(r.color) > 150) "<w:highlight w:val=\"darkYellow\"/>" else "<w:highlight w:val=\"yellow\"/>")
        if (r.underline) s.append("<w:u w:val=\"single\"/>")
        if (rtl) s.append("<w:rtl/>")
        return s.append("</w:rPr>").toString()
    }

    /** نفس التنسيق: ندمجوهم قبل التقسيم باش الرقم اللي مقسوم على قطعتين يقعد واحد. */
    private fun runs(l: TLine, para: Boolean = l.rtl): String {
        val m = ArrayList<TRun>()
        for (r in l.runs) { if (r.text.isEmpty()) continue; val p = m.lastOrNull(); if (p != null && p.copy(text = "") == r.copy(text = "")) m[m.size - 1] = p.copy(text = p.text + r.text) else m += r }
        val s = StringBuilder()
        val ps = ArrayList<Pair<TRun, Pair<String, Boolean>>>(); for (r in m) for (x in r.ltr?.let { listOf(r.text to !it) } ?: split(r.text, l.rtl)) ps += r to x
        val ts = Order.fix(ps.map { it.second }, if (ps.none { it.second.second }) para else l.rtl) // رقم بروحه في فقرة عربية ياخذ اتجاه الفقرة
        for ((i, q) in ps.withIndex()) s.append("<w:r>").append(rpr(q.first, q.second.second)).append("<w:t xml:space=\"preserve\">").append(esc(ts[i])).append("</w:t></w:r>")
        return s.toString()
    }

    // ---------- الترتيب ----------

    /** عنصر في الصفحة: سطر ولا جدول. */
    private class El(val line: TLine?, val table: TTable?) {
        val x0 get() = line?.x0 ?: table!!.xs.first(); val x1 get() = line?.x1 ?: table!!.xs.last()
        val y0 get() = line?.top ?: table!!.ys.first(); val y1 get() = line?.bottom ?: table!!.ys.last()
    }

    /** المؤشر: لوين وصلت الكتابة عموديًا بالنقاط. */
    private inner class Flow(val x0: Float, val x1: Float, var y: Float, val pageRtl: Boolean, val centered: Boolean) {
        val out = StringBuilder()

        fun gap(to: Float) { // فقرة رقيقة تنزل للمكان المطلوب (قبل الجداول)
            val h = to - y; if (h < .5f) return
            out.append(tiny(h)); y += max(.05f, tw(h) / 20f)
        }

        fun row(ls: List<TLine>, next: Float?) {
            val rtl = if (ls.size == 1) ls[0].rtl else ls.count { it.rtl } * 2 > ls.size || ls.any { it.rtl } && pageRtl
            val o = if (rtl) ls.sortedByDescending { it.x1 } else ls.sortedBy { it.x0 }
            val size = ls.maxOf { it.size }; val base = ls.maxOf { it.baseline }
            // ارتفاع السطر: لو اللي بعده قريب ياخذ المسافة بينهم (زي تباعد الأسطر في Word)، وإلا قد الخط
            val pitch = next?.let { it - base }
            var lh = if (pitch != null && pitch in size * .9f..size * 2.1f) pitch else size * 1.4f
            var before = base - lh * ASC - y
            if (before < 0) { lh = max(size * .55f, (base - y) / ASC); before = max(0f, base - lh * ASC - y) }
            val b20 = tw(before); val l20 = max(20, tw(lh))
            y += (b20 + l20) / 20f
            out.append("<w:p><w:pPr>")
            val tabs = StringBuilder(); val body = StringBuilder(); var ind = ""; var jc = ""
            fun start(l: TLine) = if (rtl) x1 - l.x1 else l.x0 - x0
            if (o.size == 1) {
                val l = o[0]; val left = l.x0 - x0; val right = x1 - l.x1; val w = x1 - x0
                // في النص: الفراغ على الجهتين متساوي تقريبًا
                if (left > 3 && right > 3 && abs(left - right) < max(2.5f, w * .02f) && (l.x1 - l.x0 < w * .82f || centered)) {
                    val d = right - left // نعوّضوا الفرق الصغير
                    val (st, en) = if (rtl) max(0f, d) to max(0f, -d) else max(0f, -d) to max(0f, d)
                    jc = "<w:jc w:val=\"center\"/>"; if (abs(d) >= .1f) ind = "<w:ind w:left=\"${tw(st)}\" w:right=\"${tw(en)}\"/>"
                } else if ((if (rtl) left else right) in -1f..1.5f && start(l) > w * .35f) {
                    jc = "<w:jc w:val=\"right\"/>" // ملاصق للجهة الثانية
                } else ind = "<w:ind w:left=\"${tw(start(l))}\" w:right=\"${tw(-SLACK)}\"/>"
                body.append(runs(l))
            } else {
                ind = "<w:ind w:left=\"${tw(start(o[0]))}\" w:right=\"${tw(-SLACK)}\"/>"
                o.forEachIndexed { i, l -> if (i > 0) { tabs.append("<w:tab w:val=\"left\" w:pos=\"${tw(start(l))}\"/>"); body.append("<w:r><w:tab/></w:r>") }; body.append(runs(l, rtl)) }
            }
            if (tabs.isNotEmpty()) out.append("<w:tabs>$tabs</w:tabs>")
            if (rtl) out.append("<w:bidi/>")
            out.append("<w:spacing w:before=\"$b20\" w:after=\"0\" w:line=\"$l20\" w:lineRule=\"exact\"/>").append(ind).append(jc).append("</w:pPr>").append(body).append("</w:p>")
        }

        fun block(els: List<El>, end: Float?) {
            val s = els.sortedBy { it.y0 }; val bands = ArrayList<MutableList<El>>(); var bot = -1e9f
            for (e in s) { // ناس تتداخل عموديًا = صف واحد
                val eps = min(2.5f, (e.y1 - e.y0) * .22f)
                if (bands.isEmpty() || e.y0 + eps >= bot) { bands += mutableListOf(e); bot = e.y1 } else { bands.last() += e; bot = max(bot, e.y1) }
            }
            bands.forEachIndexed { i, b ->
                val nx = bands.getOrNull(i + 1)?.let { n -> if (n.all { it.line != null } && sameBase(n)) n.maxOf { it.line!!.baseline } else null }
                if (b.size == 1 && b[0].table != null) table(b[0].table!!)
                else if (b.all { it.line != null } && sameBase(b)) row(b.map { it.line!! }, nx)
                else columns(b, bands.getOrNull(i + 1)?.minOf { it.y0 } ?: end)
            }
        }

        private fun sameBase(b: List<El>): Boolean {
            val l = b.map { it.line!! }; val m = l.maxOf { it.baseline } - l.minOf { it.baseline }
            if (m > l.minOf { it.size } * .3f) return false
            val o = l.sortedBy { it.x0 }; return o.zipWithNext().all { (a, c) -> c.x0 >= a.x1 - 1.5f }
        }

        /** عناصر جنب بعضها بأسطر مش متساوية: جدول من غير حدود، كل عمود لحاله. */
        private fun columns(b: List<El>, end: Float?) {
            val s = b.sortedBy { it.x0 }; val cols = ArrayList<MutableList<El>>(); var r = -1e9f
            for (e in s) { if (cols.isEmpty() || e.x0 >= r - .5f) { cols += mutableListOf(e); r = e.x1 } else { cols.last() += e; r = max(r, e.x1) } }
            if (cols.size == 1) { // متداخلين فعلًا: سطر سطر بالترتيب
                var last = ArrayList<TLine>()
                val o = b.sortedBy { it.line?.baseline ?: it.y0 }
                for (e in o) {
                    val l = e.line
                    if (l == null) { if (last.isNotEmpty()) { row(last, null); last = ArrayList() }; table(e.table!!); continue }
                    if (last.isNotEmpty() && (abs(last[0].baseline - l.baseline) > min(l.size, last[0].size) * .3f || last.any { it.x0 < l.x1 - 1.5f && l.x0 < it.x1 - 1.5f })) { row(last, null); last = ArrayList() }
                    last += l
                }
                if (last.isNotEmpty()) row(last, null)
                return
            }
            val xs = FloatArray(cols.size + 1); xs[0] = x0; xs[cols.size] = x1
            for (i in 1 until cols.size) xs[i] = (cols[i - 1].maxOf { it.x1 } + cols[i].minOf { it.x0 }) / 2
            val top = max(y, b.minOf { it.y0 } - 2f).let { if (it - y < 1f) y else it }
            val bot = max(b.maxOf { it.y1 }, top + 1f)
            gap(top); y = top
            open(xs, pageRtl); out.append("<w:tr>")
            val order = if (pageRtl) cols.indices.reversed() else cols.indices.toList()
            for (c in order) {
                val f = Flow(xs[c], xs[c + 1], top, pageRtl, false); f.block(cols[c], bot)
                out.append("<w:tc><w:tcPr><w:tcW w:w=\"${tw(xs[c + 1] - xs[c])}\" w:type=\"dxa\"/></w:tcPr>").append(f.closed()).append("</w:tc>")
                y = max(y, f.y)
            }
            out.append("</w:tr></w:tbl>"); after()
        }

        fun closed(): String { val s = out.toString(); return if (s.isEmpty() || s.endsWith("</w:tbl>")) s + tiny(1f) else s }

        private fun open(xs: FloatArray, rtl: Boolean) {
            val st = if (rtl) x1 - xs.last() else xs[0] - x0
            out.append("<w:tbl><w:tblPr>").append(if (rtl) "<w:bidiVisual/>" else "").append("<w:tblW w:w=\"${tw(xs.last() - xs[0])}\" w:type=\"dxa\"/><w:tblInd w:w=\"${tw(st)}\" w:type=\"dxa\"/>")
                .append("<w:tblLayout w:type=\"fixed\"/><w:tblCellMar><w:top w:w=\"0\" w:type=\"dxa\"/><w:left w:w=\"0\" w:type=\"dxa\"/><w:bottom w:w=\"0\" w:type=\"dxa\"/><w:right w:w=\"0\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
            for (c in if (rtl) (0 until xs.size - 1).reversed() else (0 until xs.size - 1)) out.append("<w:gridCol w:w=\"${tw(xs[c + 1] - xs[c])}\"/>")
            out.append("</w:tblGrid>")
        }

        /** Word يبي فقرة بعد الجدول؛ نخلّوها أرق شي. */
        private fun after() { out.append(tiny(1f)); y += 1f }

        private fun side(n: String, s: Pen?) = if (s == null) "<w:$n w:val=\"nil\"/>" else
            "<w:$n w:val=\"${when (s.dash) { Dash.SOLID -> "single"; Dash.DASH -> "dashed"; Dash.DOT -> "dotted"; Dash.DOUBLE -> "double" }}\" w:sz=\"${(s.width * 8).roundToInt().coerceIn(2, 96)}\" w:space=\"0\" w:color=\"${hex(s.color)}\"/>"

        fun table(t: TTable) {
            gap(t.ys[0]); y = max(y, t.ys[0]); val drift = y - t.ys[0]
            open(t.xs, t.rtl)
            val nr = t.ys.size - 1; val nc = t.xs.size - 1
            val at = Array(nr) { arrayOfNulls<TCell>(nc) }
            for (c in t.cells) for (r in c.row until min(nr, c.row + c.rowSpan)) for (k in c.col until min(nc, c.col + c.colSpan)) at[r][k] = c
            for (r in 0 until nr) {
                val h = t.ys[r + 1] - t.ys[r]
                out.append("<w:tr><w:trPr><w:cantSplit/><w:trHeight w:val=\"${max(1, tw(h))}\" w:hRule=\"atLeast\"/></w:trPr>")
                var k = if (t.rtl) nc - 1 else 0
                while (k in 0 until nc) {
                    val c = at[r][k]; val a = c?.col ?: k; val e = min(nc, a + (c?.colSpan ?: 1))
                    out.append("<w:tc><w:tcPr><w:tcW w:w=\"${tw(t.xs[e] - t.xs[a])}\" w:type=\"dxa\"/>")
                    if (e - a > 1) out.append("<w:gridSpan w:val=\"${e - a}\"/>")
                    if (c != null && c.rowSpan > 1) out.append(if (r == c.row) "<w:vMerge w:val=\"restart\"/>" else "<w:vMerge/>")
                    out.append("<w:tcBorders>").append(side("top", c?.top)).append(side("left", if (t.rtl) c?.right else c?.left)).append(side("bottom", c?.bottom)).append(side("right", if (t.rtl) c?.left else c?.right)).append("</w:tcBorders>")
                    if (c?.fill != null) out.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${hex(c.fill)}\"/>")
                    out.append("</w:tcPr>")
                    if (c != null && r == c.row && c.lines.isNotEmpty()) {
                        // الحد العلوي ياخذ من ارتفاع الصف في Word: المحتوى يبدا بعده
                        val f = Flow(t.xs[a], t.xs[e], t.ys[r] + drift + (c.top?.full ?: 0f) / 2, t.rtl, true)
                        f.block(c.lines.map { El(it, null) }, t.ys[min(nr, c.row + c.rowSpan)]); out.append(f.closed())
                    } else out.append(tiny(1f))
                    out.append("</w:tc>")
                    k = if (t.rtl) a - 1 else e
                }
                out.append("</w:tr>")
            }
            out.append("</w:tbl>"); y = t.ys.last() + drift + (t.cells.firstOrNull()?.top?.full ?: 0f); after()
        }
    }

    private fun tiny(h: Float, extra: String = "") = "<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"${max(1, tw(h))}\" w:lineRule=\"exact\"/><w:rPr><w:sz w:val=\"2\"/><w:szCs w:val=\"2\"/></w:rPr>$extra</w:pPr></w:p>"

    // ---------- الرسومات ----------

    private fun anchor(x: Float, y: Float, w: Float, h: Float, z: Int, inner: String, name: String): String {
        val id = ids++
        return "<wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" relativeHeight=\"$z\" behindDoc=\"1\" locked=\"0\" layoutInCell=\"1\" allowOverlap=\"1\"><wp:simplePos x=\"0\" y=\"0\"/>" +
            "<wp:positionH relativeFrom=\"page\"><wp:posOffset>${emu(x)}</wp:posOffset></wp:positionH><wp:positionV relativeFrom=\"page\"><wp:posOffset>${emu(y)}</wp:posOffset></wp:positionV>" +
            "<wp:extent cx=\"${max(0, emu(w))}\" cy=\"${max(0, emu(h))}\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:wrapNone/><wp:docPr id=\"$id\" name=\"$name $id\"/><wp:cNvGraphicFramePr/>" +
            "<a:graphic>$inner</a:graphic></wp:anchor>"
    }

    private fun shape(x: Float, y: Float, w: Float, h: Float, z: Int, geom: String, flip: Boolean, fill: Int?, st: Pen?): String {
        val f = if (fill != null) "<a:solidFill><a:srgbClr val=\"${hex(fill)}\"/></a:solidFill>" else "<a:noFill/>"
        val ln = if (st != null) "<a:ln w=\"${emu(st.width)}\"><a:solidFill><a:srgbClr val=\"${hex(st.color)}\"/></a:solidFill><a:prstDash val=\"${when (st.dash) { Dash.SOLID, Dash.DOUBLE -> "solid"; Dash.DASH -> "dash"; Dash.DOT -> "sysDot" }}\"/></a:ln>" else "<a:ln><a:noFill/></a:ln>"
        val inner = "<a:graphicData uri=\"http://schemas.microsoft.com/office/word/2010/wordprocessingShape\"><wps:wsp>${if (geom == "line") "<wps:cNvCnPr/>" else "<wps:cNvSpPr/>"}<wps:spPr><a:xfrm${if (flip) " flipV=\"1\"" else ""}><a:off x=\"0\" y=\"0\"/><a:ext cx=\"${emu(w)}\" cy=\"${emu(h)}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"$geom\"><a:avLst/></a:prstGeom>$f$ln</wps:spPr><wps:bodyPr/></wps:wsp></a:graphicData>"
        return "<w:r><mc:AlternateContent><mc:Choice Requires=\"wps\"><w:drawing>${anchor(x, y, w, h, z, inner, if (geom == "line") "Line" else "Box")}</w:drawing></mc:Choice></mc:AlternateContent></w:r>"
    }

    private fun drawings(p: DPage): String {
        val s = StringBuilder(); var z = 1
        for (f in p.fills) s.append(shape(f.x, f.y, f.w, f.h, z++, "rect", false, f.color, null))
        for (i in p.pics) {
            val n = media.size + 1; val file = "image$n.${i.ext}"; media[file] = i.bytes
            val inner = "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\"$n\" name=\"$file\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"rIdM$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"${emu(i.w)}\" cy=\"${emu(i.h)}\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData>"
            s.append("<w:r><w:drawing>").append(anchor(i.x, i.y, i.w, i.h, z++, inner, "Picture")).append("</w:drawing></w:r>")
        }
        for (r in p.rules) s.append(shape(min(r.x0, r.x1), min(r.y0, r.y1), abs(r.x1 - r.x0), abs(r.y1 - r.y0), z++, "line", (r.x1 - r.x0) * (r.y1 - r.y0) < 0, null, r.stroke))
        return s.toString()
    }

    // ---------- الملف ----------

    fun write(pages: List<DPage>, progress: (Int) -> Unit = {}): ByteArray {
        require(pages.isNotEmpty())
        val body = StringBuilder(); var sect = ""
        pages.forEachIndexed { i, p ->
            progress(i)
            val els = p.lines.filter { l -> l.text.isNotBlank() }.map { El(it, null) } + p.tables.map { El(null, it) }
            // الهوامش: من حدود الكلام نفسه
            var x0 = (els.minOfOrNull { it.x0 } ?: 36f).coerceIn(0f, p.w * .45f); var x1 = (els.maxOfOrNull { it.x1 } ?: (p.w - 36f)).coerceIn(p.w * .55f, p.w)
            // جدول من اليمين: Word يحسب إزاحته من الهامش الأيمن وLibreOffice من الأيسر، فنخلّوا الهامشين متساويين حوله باش يجي في مكانه في الاثنين
            p.tables.filter { it.rtl }.maxByOrNull { it.xs.last() - it.xs[0] }?.let { t -> val c = t.xs[0] + t.xs.last(); if (x0 + x1 < c) x1 = min(p.w, c - x0) else x0 = max(0f, c - x1) }
            val all = p.lines + p.tables.flatMap { t -> t.cells.flatMap { it.lines } }
            val rtl = all.count { it.rtl } * 2 >= all.size
            val top = max(0f, (els.minOfOrNull { it.y0 } ?: 36f) - 4f)
            val f = Flow(x0, x1, top + 1f, rtl, false)
            body.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"20\" w:lineRule=\"exact\"/><w:rPr><w:sz w:val=\"2\"/><w:szCs w:val=\"2\"/></w:rPr></w:pPr>").append(drawings(p)).append("</w:p>")
            f.block(els, null); body.append(f.closed())
            val foot = (p.h - f.y - 6f).coerceIn(0f, 36f)
            sect = "<w:sectPr>${if (i > 0) "<w:type w:val=\"nextPage\"/>" else ""}<w:pgSz w:w=\"${tw(p.w)}\" w:h=\"${tw(p.h)}\"${if (p.w > p.h) " w:orient=\"landscape\"" else ""}/>" +
                "<w:pgMar w:top=\"${tw(top)}\" w:right=\"${tw(p.w - x1)}\" w:bottom=\"${tw(foot)}\" w:left=\"${tw(x0)}\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/>${if (rtl) "<w:bidi/>" else ""}</w:sectPr>"
            if (i < pages.size - 1) { body.append(tiny(1f, sect)); sect = "" }
        }
        body.append(sect)
        val ns = "xmlns:w=\"$W\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\" xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\" xmlns:wps=\"http://schemas.microsoft.com/office/word/2010/wordprocessingShape\""
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"; val rt = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val files = LinkedHashMap<String, ByteArray>()
        val ct = StringBuilder("$head<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"png\" ContentType=\"image/png\"/><Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/><Default Extension=\"odttf\" ContentType=\"application/vnd.openxmlformats-officedocument.obfuscatedFont\"/>")
        for ((p, t) in listOf("document" to "document.main", "styles" to "styles", "settings" to "settings", "fontTable" to "fontTable")) ct.append("<Override PartName=\"/word/$p.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.$t+xml\"/>")
        files["[Content_Types].xml"] = ct.append("</Types>").toString().toByteArray()
        files["_rels/.rels"] = "$head<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rt/officeDocument\" Target=\"word/document.xml\"/></Relationships>".toByteArray()
        files["word/document.xml"] = "$head<w:document $ns mc:Ignorable=\"\"><w:body>$body</w:body></w:document>".replace(" mc:Ignorable=\"\"", "").toByteArray()
        val rels = StringBuilder("$head<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        listOf("styles", "settings", "fontTable").forEach { rels.append("<Relationship Id=\"rId_$it\" Type=\"$rt/$it\" Target=\"$it.xml\"/>") }
        media.keys.forEachIndexed { i, m -> rels.append("<Relationship Id=\"rIdM${i + 1}\" Type=\"$rt/image\" Target=\"media/$m\"/>") }
        files["word/_rels/document.xml.rels"] = rels.append("</Relationships>").toString().toByteArray()
        val def = names.firstOrNull() ?: "Arial"
        files["word/styles.xml"] = ("$head<w:styles xmlns:w=\"$W\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"${esc(def)}\" w:hAnsi=\"${esc(def)}\" w:cs=\"${esc(def)}\"/><w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/><w:lang w:val=\"en-US\" w:bidi=\"ar-LY\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "<w:style w:type=\"table\" w:default=\"1\" w:styleId=\"TableNormal\"><w:name w:val=\"Normal Table\"/><w:tblPr><w:tblInd w:w=\"0\" w:type=\"dxa\"/><w:tblCellMar><w:top w:w=\"0\" w:type=\"dxa\"/><w:left w:w=\"0\" w:type=\"dxa\"/><w:bottom w:w=\"0\" w:type=\"dxa\"/><w:right w:w=\"0\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr></w:style></w:styles>").toByteArray()
        val ft = StringBuilder("$head<w:fonts xmlns:w=\"$W\" xmlns:r=\"$rt\">"); val frel = StringBuilder("$head<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"); var fn = 0
        for (n in names) {
            ft.append("<w:font w:name=\"${esc(n)}\">")
            for ((tag, b, it) in listOf(Triple("embedRegular", false, false), Triple("embedBold", true, false), Triple("embedItalic", false, true), Triple("embedBoldItalic", true, true))) {
                val e = fonts["$n|$b|$it"] ?: continue; val raw = fontBytes(e.face) ?: continue
                fn++; val g = guid(fn, n); files["word/fonts/font$fn.odttf"] = obfuscate(raw, g)
                ft.append("<w:$tag r:id=\"rId$fn\" w:fontKey=\"{$g}\"/>"); frel.append("<Relationship Id=\"rId$fn\" Type=\"$rt/font\" Target=\"fonts/font$fn.odttf\"/>")
            }
            ft.append("</w:font>")
        }
        files["word/fontTable.xml"] = ft.append("</w:fonts>").toString().toByteArray(); if (fn > 0) files["word/_rels/fontTable.xml.rels"] = frel.append("</Relationships>").toString().toByteArray()
        files["word/settings.xml"] = ("$head<w:settings xmlns:w=\"$W\">${if (fn > 0) "<w:embedTrueTypeFonts/>" else ""}<w:defaultTabStop w:val=\"720\"/><w:characterSpacingControl w:val=\"doNotCompress\"/>" +
            "<w:compat><w:compatSetting w:name=\"compatibilityMode\" w:uri=\"http://schemas.microsoft.com/office/word\" w:val=\"15\"/></w:compat><w:themeFontLang w:val=\"en-US\" w:bidi=\"ar-LY\"/></w:settings>").toByteArray()
        media.forEach { (n, b) -> files["word/media/$n"] = b }
        return Docx.zip(files)
    }

    private fun guid(n: Int, s: String): String { val u = java.util.UUID.nameUUIDFromBytes("khana$n$s".toByteArray()).toString(); return u.uppercase(Locale.US) }

    companion object {
        /** مكان خط الكتابة داخل سطر ارتفاعه ثابت: Word وLibreOffice يحطوه على 80%. */
        const val ASC = .8f
        /** هامش زيادة في آخر السطر: باش فرق بسيط في عرض الخط ما ينزّلش كلمة لسطر ثاني. */
        const val SLACK = 24f

        /** تشويش ملف الخط زي ما يطلبه Word: أول 32 بايت XOR مع المفتاح معكوس. */
        fun obfuscate(f: ByteArray, guid: String): ByteArray {
            val k = guid.replace("-", "").chunked(2).map { it.toInt(16).toByte() }.reversed(); val o = f.copyOf()
            for (i in 0 until min(32, o.size)) o[i] = (o[i].toInt() xor k[i % 16].toInt()).toByte(); return o
        }
    }
}

/**
 * الأرقام في السطر العربي لازم تنرسم زي الأصل: 2026-12-24 ما تولّيش 24-12-2026. برامج العرض ترتّب الحروف بقاعدة يونيكود، والشرطة فيها تقلب الرقم اللي بعد كلام عربي.
 * نحسبوا الترتيب اللي بترسمه القاعدة، ولو طلع غير المطلوب نحوطوا الرقم بعلامة اتجاه مخفية (LRM)، تفهمها كل البرامج.
 */
internal object Order {
    private const val LRM = '\u200E'; private const val RLM = '\u200F'
    private fun hidden(c: Char) = c == LRM || c == RLM
    /** ترتيب الرسم المطلوب: القطع من جهة السطر، وكل مجموعة متتابعة عكس اتجاهه تنقرا باتجاهها هي. */
    private fun want(ps: List<Pair<String, Boolean>>, rtl: Boolean): List<Int> {
        val idx = ArrayList<IntRange>(); var at = 0; for ((t, _) in ps) { idx += at until at + t.length; at += t.length }
        val out = ArrayList<Int>(); var i = 0
        while (i < ps.size) { var j = i; while (j + 1 < ps.size && ps[j + 1].second == ps[i].second) j++; val g = (i..j).flatMap { idx[it] }; val v = if (ps[i].second) g.reversed() else g; if (rtl) out.addAll(0, v) else out.addAll(v); i = j + 1 }
        return out
    }
    /** الترتيب اللي ترسمه قاعدة يونيكود. before: كلام عربي قبله في نفس الفقرة (عمود ثاني)، يأثر على الأرقام. */
    private fun drawn(s: String, rtl: Boolean, before: String): List<Int> {
        val b = java.text.Bidi(before + s, if (rtl) java.text.Bidi.DIRECTION_RIGHT_TO_LEFT else java.text.Bidi.DIRECTION_LEFT_TO_RIGHT)
        val lv = ByteArray(s.length) { b.getLevelAt(it + before.length).toByte() }; val ix = Array<Any>(s.length) { it }; java.text.Bidi.reorderVisually(lv, 0, ix, 0, ix.size); return ix.map { it as Int }
    }
    fun ok(ps: List<Pair<String, Boolean>>, rtl: Boolean): Boolean {
        val s = ps.joinToString("") { it.first }; if (s.isEmpty()) return true
        fun vis(l: List<Int>) = l.filter { !hidden(s[it]) && s[it] != ' ' }
        // الرقم العربي الشرقي جوّا قطعة عربية ترتيبه معروف للبرامج: نقارنوا القطع اللي من اليسار بس، ومكان القطع
        val own = IntArray(s.length); var at = 0; ps.forEachIndexed { i, (t, _) -> repeat(t.length) { own[at++] = i } }
        fun key(l: List<Int>) = vis(l).map { if (ps[own[it]].second) -1 - own[it] else it }
        val w = key(want(ps, rtl)); return key(drawn(s, rtl, "")) == w && key(drawn(s, rtl, "\u0627\t")) == w
    }
    /** (النص، من اليمين؟) → نفس النصوص، ومعاها علامات لو لازم. */
    fun fix(ps: List<Pair<String, Boolean>>, rtl: Boolean): List<String> {
        if (ps.isEmpty() || !ps.any { !it.second } && rtl || !rtl && ps.none { it.second } && ps.none { p -> p.first.any { c -> c.isDigit() } } || ok(ps, rtl)) return ps.map { it.first }
        val o = ps.map { it.first }.toMutableList(); var i = 0
        while (i < ps.size) { var j = i; while (j + 1 < ps.size && ps[j + 1].second == ps[i].second) j++
            if (!ps[i].second) { if (o[i].firstOrNull() != LRM) o[i] = LRM + o[i]; if (o[j].lastOrNull() != LRM) o[j] = o[j] + LRM } else { if (!o[i][0].let { it.isLetter() || hidden(it) }) o[i] = RLM + o[i]; if (!o[j].last().let { it.isLetter() || hidden(it) }) o[j] = o[j] + RLM }
            i = j + 1 }
        return o
    }
}
