package ly.emad.khana

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * يرتّب حروف صفحة PDF ورسوماتها في DPage: كلمات وأسطر بالترتيب الصحيح، وجداول من شبكة الخطوط، وخط مرفق بنفس العرض.
 * ما فيه شي من أندرويد ولا من مكتبة PDF، باش يتجرّب لحاله. الإحداثيات بالنقاط من الزاوية العليا اليسرى.
 */

/** خط في ملف PDF: الاسم نظيف (Arial مش ABCDEE+Arial-BoldMT). */
class PdfFont(val name: String, val bold: Boolean, val italic: Boolean, val serif: Boolean)

/** حرف (أو مجموعة حروف مرسومة مرة وحدة) في مكانه. text بترتيب القراءة. mark: حركة فوق الحرف اللي قبلها. cx: وسط الحبر (للحركات). */
class PGlyph(val x0: Float, val x1: Float, val y: Float, val size: Float, var text: String, val font: PdfFont, val color: Int,
            var bold: Boolean = false, val mark: Boolean = false, val cx: Float = (x0 + x1) / 2) {
    /** فاضي = تطويلة بلا حرف: تمدّد كلمتها بس. */
    val blank get() = text.isNotEmpty() && text.isBlank()
}

/** سطر مرسوم أفقي (pos = y) أو عمودي (pos = x) من a إلى b. */
class Seg(val horiz: Boolean, val pos: Float, val a: Float, val b: Float, val pen: Pen)

/** الخطوط المرفقة: العرض، وهل الحرف موجود في ملف الخط. */
interface FaceKit {
    fun measure(text: String, face: String, size: Float): Float
    fun has(face: String, cp: Int): Boolean
    fun exists(face: String): Boolean
}

/** uba: برنامج يرتّب النص بقاعدة يونيكود (LibreOffice، كروم…): 555-0142 وسط العربي تنرسم 0142-555. */
class PdfLayout(private val kit: FaceKit, private val uba: Boolean = true) {
    /** خط الأصل ← الخط اللي حل مكانه (بس لو تبدّل). */
    val swapped = LinkedHashMap<String, String>()

    // ---------- الصفحة ----------

    fun page(w: Float, h: Float, glyphs: List<PGlyph>, segs: List<Seg>, fills: List<FillBox>, diagonals: List<Rule>, pics: List<Pic>): DPage {
        val gs = dedupe(glyphs)
        val letters = gs.sumOf { g -> g.text.count { isAr(it) } }; val latin = gs.sumOf { g -> g.text.count { it.isLetter() && !isAr(it) } }
        val pageRtl = letters > 0 && letters * 2 >= latin
        spaced = gs.count { it.blank } * 25 > gs.size
        val merged = join(segs)
        brackets(gs)
        val (grids, loose) = grids(merged)
        val left = ArrayList<PGlyph>(); val inCell = HashMap<Grid, HashMap<Int, ArrayList<PGlyph>>>()
        for (g in gs) {
            val cx = (g.x0 + g.x1) / 2; val cy = g.y - g.size * .28f
            val t = grids.firstOrNull { cx > it.xs.first() - 1 && cx < it.xs.last() + 1 && cy > it.ys.first() - 1 && cy < it.ys.last() + 1 }
            if (t == null) left += g else inCell.getOrPut(t) { HashMap() }.getOrPut(t.cellAt(cx, cy)) { ArrayList() } += g
        }
        val under = loose.filter { it.horiz }.toMutableList(); val fill = fills.toMutableList(); val used = HashSet<Seg>()
        val tables = grids.map { t ->
            val by = inCell[t] ?: HashMap(); val all = by.values.flatten()
            val ar = all.sumOf { g -> g.text.count { isAr(it) } }; val la = all.sumOf { g -> g.text.count { it.isLetter() && !isAr(it) } }
            val rtl = if (ar + la == 0) pageRtl else if (pageRtl) ar > 0 || la < 200 else ar > la
            val shade = shade(t, fill, pics)
            val cells = t.cells.mapIndexed { i, c ->
                val ls = by[i]?.let { lines(it, rtl, under, used) } ?: emptyList()
                TCell(c.r, c.c, c.rs, c.cs, ls, shade[i], t.side(true, c.r, c.c, c.cs), t.side(false, c.c, c.r, c.rs), t.side(true, c.r + c.rs, c.c, c.cs), t.side(false, c.c + c.cs, c.r, c.rs))
            }
            TTable(t.xs, t.ys, cells, rtl)
        }
        val lines = lines(left, pageRtl, under, used)
        val rules = loose.filter { it !in used }.map { s -> if (s.horiz) Rule(s.a, s.pos, s.b, s.pos, s.pen) else Rule(s.pos, s.a, s.pos, s.b, s.pen) } + diagonals
        return DPage(w, h, lines, tables, rules, fill, pics)
    }

    /**
     * صفحة من صورة: الخطوط والمستطيلات والصور مكتشفة، والكلام تقراه lines(حدود المكان، جدول ولا برّا الجداول، اتجاه).
     * برّا الجداول ينادى مرة وحدة بصفحة كاملة ومعاه حدود الجداول اللي ما يلمسهاش.
     */
    fun frame(w: Float, h: Float, segs: List<Seg>, fills: List<FillBox>, pics: List<Pic>, read: (box: FloatArray, skip: List<FloatArray>) -> List<TLine>): DPage {
        val (grids, loose) = grids(join(segs)); val fill = fills.toMutableList()
        val boxes = grids.map { floatArrayOf(it.xs.first(), it.ys.first(), it.xs.last(), it.ys.last()) }
        val out = read(floatArrayOf(0f, 0f, w, h), boxes)
        val texts = grids.map { t -> t.cells.map { c -> read(floatArrayOf(t.xs[c.c], t.ys[c.r], t.xs[c.c + c.cs], t.ys[c.r + c.rs]), emptyList()) } }
        val all = out + texts.flatten().flatten(); val pageRtl = all.count { it.rtl } * 2 >= all.size
        val tables = grids.mapIndexed { g, t ->
            val shade = shade(t, fill, pics); val ls = texts[g].flatten().filter { l -> l.text.any { it.isLetter() } }
            val rtl = if (ls.isEmpty()) pageRtl else if (pageRtl) ls.any { it.rtl } else ls.count { it.rtl } * 2 > ls.size
            TTable(t.xs, t.ys, t.cells.mapIndexed { i, c -> TCell(c.r, c.c, c.rs, c.cs, texts[g][i], shade[i], t.side(true, c.r, c.c, c.cs), t.side(false, c.c, c.r, c.rs), t.side(true, c.r + c.rs, c.c, c.cs), t.side(false, c.c + c.cs, c.r, c.rs)) }, rtl)
        }
        return DPage(w, h, out, tables, loose.map { s -> if (s.horiz) Rule(s.a, s.pos, s.b, s.pos, s.pen) else Rule(s.pos, s.a, s.pos, s.b, s.pen) }, fill, pics)
    }

    private var spaced = true

    /** الأقواس في الكلام العربي: ملفات تكتب شكل القوس (visual) وملفات تكتب معناه. نعرفوها من الأزواج، والحساب يتراكم من صفحة لصفحة. */
    private var asSeen = 0; private var asMeant = 0
    private fun brackets(gs: List<PGlyph>) {
        if (gs.none { it.text.length == 1 && it.text[0] in "()[]{}«»" }) return
        for (r in rows(gs)) {
            if (r.g.none { g -> g.text.any { isAr(it) } }) continue
            val s = r.g.filter { !it.blank && !it.mark }.sortedBy { it.x0 + it.x1 }; var p = -1
            for (i in s.indices) {
                val c = s[i].text.singleOrNull() ?: continue; val o = OPEN.indexOf(c); val k = CLOSE.indexOf(c); if (o < 0 && k < 0) continue
                if (p >= 0 && i > p + 1) {
                    val q = s[p].text[0]; val qo = OPEN.indexOf(q); val qk = CLOSE.indexOf(q)
                    // (2024) بعد كلمة لاتينية ما تفيدش: القوس فيها على حاله في الطريقتين. القريبين من بعض أكيد زوج، والبعاد يمكن لا
                    val inn = s.subList(p + 1, i); val ar = inn.any { x -> x.text.any { isAr(it) } }
                    val near = ar || qk >= 0 || inn.none { x -> x.text.any { it.isLetter() } } && (s.getOrNull(i + 1)?.text?.any { isAr(it) } ?: true) && (s.getOrNull(p - 1)?.text?.any { isAr(it) } ?: true)
                    val w = if (s[i].x0 - s[p].x1 < s[i].size * 4) 6 else 1
                    if (near) { if (qo >= 0 && qo == k) asSeen += w else if (qk >= 0 && qk == o) asMeant += w }
                }
                p = i
            }
        }
    }

    /** نفس الحرف مرسوم مرتين في نفس المكان تقريبًا: عريض مزيّف. نخلّوا واحد. */
    private fun dedupe(gs: List<PGlyph>): List<PGlyph> {
        val out = ArrayList<PGlyph>(gs.size); val seen = HashMap<Long, ArrayList<PGlyph>>()
        for (g in gs) {
            val kx = (g.x0 / 2).toInt(); val ky = (g.y / 2).toInt(); var dup: PGlyph? = null
            loop@ for (dx in -1..1) for (dy in -1..1) for (o in seen[(kx + dx).toLong() * 100003 + ky + dy] ?: continue)
                if (o.text == g.text && abs(o.x0 - g.x0) < g.size * .08f && abs(o.y - g.y) < g.size * .08f && abs(o.size - g.size) < g.size * .05f) { dup = o; break@loop }
            if (dup != null) { if (!g.blank && (abs(dup.x0 - g.x0) > g.size * .004f || abs(dup.y - g.y) > g.size * .004f)) dup.bold = true; continue }
            seen.getOrPut(kx.toLong() * 100003 + ky) { ArrayList(2) } += g; out += g
        }
        return out
    }

    // ---------- الأسطر ----------

    private class Row(var base: Float, var size: Float) { val g = ArrayList<PGlyph>(); var x0 = 1e9f; var x1 = -1e9f; var track = 0f
        fun add(x: PGlyph) { g += x; x0 = min(x0, x.x0); x1 = max(x1, x.x1) } }

    private fun rows(gs: List<PGlyph>): MutableList<Row> {
        val rows = ArrayList<Row>()
        // الأسطر: نفس خط الكتابة. الحركات لها خط الحرف اللي تحتها.
        for (g in gs.filter { !it.mark }.sortedBy { it.y }) {
            var r: Row? = null
            for (i in rows.indices.reversed()) { val o = rows[i]; if (g.y - o.base > 40) break; if (abs(o.base - g.y) < min(o.size, g.size) * .16f + .1f) { r = o; break } }
            if (r == null) { r = Row(g.y, g.size); rows += r }
            r.add(g); if (!g.blank) r.size = max(r.size, g.size)
        }
        // حرف صغير مرفوع ولا منزّل (مثل م²) يلصق في سطره
        val small = rows.filter { r -> r.g.any { !it.blank } }.sortedBy { it.size }
        for (s in small) {
            val host = rows.filter { it !== s && it.size > s.size * 1.2f && s.base > it.base - it.size * .62f && s.base < it.base + it.size * .35f }
                .firstOrNull { o -> s.g.filter { !it.blank }.all { g -> o.g.none { !it.blank && min(it.x1, g.x1) - max(it.x0, g.x0) > g.size * .2f } } && o.g.any { !it.blank && (abs(it.x0 - s.x1) < s.size * .5f || abs(it.x1 - s.x0) < s.size * .5f) } } ?: continue
            s.g.forEach { host.add(it) }; rows.remove(s)
        }
        return rows.filterTo(ArrayList()) { r -> r.g.any { it.text.isNotBlank() } }
    }

    private class Word(val g: List<PGlyph>) { val x0 = g.minOf { it.x0 }; val x1 = g.maxOf { it.x1 } }

    private fun lines(input: List<PGlyph>, pageRtl: Boolean, under: MutableList<Seg>, used: HashSet<Seg>): List<TLine> {
        if (input.none { it.text.isNotBlank() }) return emptyList()
        val rows = rows(input)
        for (m in input) if (m.mark) attach(m, rows)
        alefs(rows)
        class L(val row: Row, val words: List<Word>)
        val ls = rows.map { r ->
            val s = r.g.sortedBy { if (it.blank) it.x0 + min(.01f, it.x1 - it.x0) else (it.x0 + it.x1) / 2 }; val words = ArrayList<Word>(); var cur = ArrayList<PGlyph>(); var space = false
            val th = if (spaced) .27f else .15f; var end = -1e9f
            // حروف لاتينية متباعدة عمدًا (P A L M): الفراغ بينهم مش فراغ كلمات
            val lg = s.zipWithNext().filter { (a, b) -> !a.blank && !b.blank && a.text.none { isAr(it) } && b.text.none { isAr(it) } }.map { (a, b) -> b.x0 - a.x1 }.sorted()
            if (lg.size >= 3 && lg[lg.size / 2] > r.size * .1f && lg[lg.size / 2] < r.size * 1.2f && lg[lg.size * 3 / 4] < lg[lg.size / 2] * 1.6f + r.size * .1f) r.track = lg[lg.size / 2]
            for (g in s) {
                if (g.blank) { if (cur.isNotEmpty()) space = true; continue }
                if (cur.isNotEmpty() && (space && g.x0 > end + g.size * .04f || g.x0 - end > min(g.size, cur.last().size) * th + (if (r.track > 0 && g.text.none { isAr(it) } && cur.last().text.none { isAr(it) }) r.track else 0f))) { words += Word(cur); cur = ArrayList() }
                space = false; cur += g; end = if (cur.size == 1) g.x1 else max(end, g.x1)
            }
            if (cur.isNotEmpty()) words += Word(cur); if (words.any { w -> w.g.all { it.text.isEmpty() } }) words.removeAll { w -> w.g.all { it.text.isEmpty() } }; L(r, words)
        }
        val out = ArrayList<TLine>()
        for ((n, l) in ls.withIndex()) {
            val w = l.words; val gaps = (1 until w.size).map { w[it].x0 - w[it - 1].x1 }; val med = gaps.sorted().getOrElse(gaps.size / 2) { 0f }; var from = 0
            for (i in 1..w.size) {
                val cut = i == w.size || gaps[i - 1].let { g -> val z = l.row.size
                    g > z * 1.6f && !(gaps.size >= 4 && g < med * 1.8f) || g > z * .7f && gutter(ls.map { it.row to it.words }, n, w[i - 1].x1, w[i].x0, med) }
                if (cut) { out += line(l.row, w.subList(from, i), pageRtl, under, used); from = i }
            }
        }
        return out
    }

    /** فراغ عمودي مشترك بين أسطر متتالية: فاصل بين عمودين. */
    private fun gutter(ls: List<Pair<Row, List<Word>>>, n: Int, a: Float, b: Float, med: Float): Boolean {
        if (b - a < med * 1.35f) return false
        var hits = 0; val me = ls[n].first
        for ((r, w) in ls) {
            if (r === me || abs(r.base - me.base) > me.size * 7) continue
            if (w.none { it.x1 <= b } || w.none { it.x0 >= a }) continue
            var l = -1e9f; var rr = 1e9f; for (x in w) { val c = (x.x0 + x.x1) / 2; if (c < (a + b) / 2) l = max(l, x.x1) else rr = min(rr, x.x0) }
            if (min(rr, b) - max(l, a) > min(b - a, me.size) * .6f) hits++
        }
        return hits >= 3
    }

    /** لام ألف بحركات: بعض الملفات تكتب الألف كشكل بلا عرض فوق اللام. ترجع بعد لامها. */
    private fun alefs(rows: MutableList<Row>) {
        // شكل حركة نصه "دً" وحرف الدال موجود لحاله: ناخذوا الحركة بس
        for (r in rows.toList()) for (t in r.g.filter { it.x1 - it.x0 < it.size * .03f && it.text.length > 1 && isMark(it.text.last()) }) {
            val c = (t.x0 + t.x1) / 2; val l = t.text.filter { !isMark(it) }
            val b = rows.filter { abs(it.base - t.y) < t.size * .9f }.flatMap { it.g }.filter { it !== t && c > it.x0 - t.size * .15f && c < it.x1 + t.size * .15f && it.x1 - it.x0 > t.size * .03f && it.text.filter { x -> !isMark(x) } == l }.minByOrNull { abs((it.x0 + it.x1) / 2 - c) } ?: continue
            for (x in t.text) if (isMark(x) && x !in b.text) b.text += x; r.g.remove(t)
        }
        fun thin(g: PGlyph) = g.x1 - g.x0 < g.size * .12f && g.text.any { it in "اأإآ" } && g.text.count { isAr(it) && !isMark(it) } == 1
        for (r in rows.toList()) for (t in r.g.filter { thin(it) }) {
            val c = (t.x0 + t.x1) / 2
            val l = rows.filter { abs(it.base - t.y) < t.size * .9f }.flatMap { o -> o.g.filter { it !== t && c > it.x0 - t.size * .1f && c < it.x1 - t.size * .04f && it.text.trimEnd { x -> isMark(x) }.endsWith('ل') } }.minByOrNull { abs((it.x0 + it.x1) / 2 - c) } ?: continue
            if (l in r.g && c < (l.x0 + l.x1) / 2) continue // مكانها مضبوط من غير شي
            l.text += t.text; r.g.remove(t)
        }
        rows.removeAll { r -> r.g.none { it.text.isNotBlank() } }
    }

    private fun attach(m: PGlyph, rows: List<Row>) {
        var best: PGlyph? = null; var bd = 1e9f
        for (r in rows) { if (abs(r.base - m.y) > m.size * .9f) continue
            for (g in r.g) { if (g.blank || !g.text.any { isAr(it) }) continue
                val d = (if (m.cx in g.x0..g.x1) 0f else min(abs(m.cx - g.x0), abs(m.cx - g.x1)) + 1) + abs(r.base - m.y) * .5f + abs(m.cx - (g.x0 + g.x1) / 2) * .01f
                if (d < bd) { bd = d; best = g } } }
        val g = best ?: return; if (bd > m.size) return
        val i = g.text.indexOfLast { isAr(it) && !isMark(it) }
        val lig = g.text.count { !isMark(it) } == 2 && g.text[0] == 'ل' && m.cx > (g.x0 + g.x1) / 2
        val at = if (lig) 1 else i + 1
        var e = at; while (e < g.text.length && isMark(g.text[e])) e++
        // الشدة قبل الحركة، زي ما تنكتب
        g.text = g.text.substring(0, at) + (g.text.substring(at, e) + m.text).toList().distinct().sortedBy { if (it == '\u0651') 0 else 1 }.joinToString("") + g.text.substring(e)
    }

    /** قطعة من النص: كلمة أو جزء منها بتنسيق واحد، وعرضها في الأصل. */
    private class Bit(var text: String, val sty: Sty, var w: Float, val ltr: Boolean) { var adv = 0f; var stretched = false }
    private data class Sty(val font: PdfFont, val bold: Boolean, val size: Float, val color: Int, val under: Boolean, val rise: Float)

    private fun line(row: Row, w: List<Word>, pageRtl: Boolean, under: MutableList<Seg>, used: HashSet<Seg>): TLine {
        val x0 = w.first().x0; val x1 = w.last().x1
        val body = w.flatMap { it.g }; val ar = body.sumOf { g -> g.text.count { isAr(it) } }; val la = body.sumOf { g -> g.text.count { it.isLetter() && !isAr(it) } }
        val rtl = if (ar == 0) la == 0 && pageRtl else ar * (if (pageRtl) 4 else 1) >= la
        // خط الكتابة: الأكثر حروف
        val main = body.groupBy { (it.size * 2).roundToInt() }.maxByOrNull { (_, v) -> v.sumOf { it.text.length } }!!.value
        val base = main.map { it.y }.sorted()[main.size / 2]; val size = main[0].size
        val us = under.filter { s -> s.pos > base - size * .02f && s.pos < base + size * .32f && s.pen.width < size * .15f && s.a > x0 - size * .6f && s.b < x1 + size * .6f }
        used += us
        fun sty(g: PGlyph): Sty { val c = (g.x0 + g.x1) / 2; val d = base - g.y
            return Sty(g.font, g.font.bold || g.bold, (g.size * 2).roundToInt() / 2f, g.color, us.any { c > it.a - .5f && c < it.b + .5f }, if (abs(d) > size * .08f && g.size < size * .9f) (d * 2).roundToInt() / 2f else 0f) }
        // كل حرف مع الفراغ اللي بعده يسارًا بترتيب العين، وبعدها ترتيب القراءة
        class U(val g: PGlyph?, val gap: Float)
        val vis = ArrayList<U>()
        w.forEachIndexed { i, x -> if (i > 0) vis += U(null, x.x0 - w[i - 1].x1); x.g.forEach { vis += U(it, 0f) } }
        val order = marks(logical(vis.map { it.g?.text ?: " " }, rtl), rtl)
        val bits = ArrayList<Bit>(); var last: PGlyph? = null
        for ((i, t, ltr) in order) {
            val u = vis[i]; val g = u.g
            if (g == null) { bits += Bit(" ", last?.let { sty(it) } ?: sty(body[0]), u.gap, ltr); continue }
            val s = sty(g); last = g
            // عرض الحرف: لين بداية جاره في نفس الكلمة، باش مجموع القطع يساوي عرض الكلمة
            val nx = vis.getOrNull(i + 1)?.g; val cw = if (nx != null && nx.x0 > g.x0) nx.x0 - g.x0 else g.x1 - g.x0
            val p = bits.lastOrNull()
            val b = if (t.isEmpty() && p != null && p.text != " ") p.also { it.stretched = true } else if (p != null && p.text != " " && p.sty == s && p.ltr == ltr && (p.text.isEmpty() || t.isEmpty() || dots(p.text) == dots(t))) p.also { it.text += t } else Bit(t, s, 0f, ltr).also { bits += it }
            b.w += cw; b.adv += g.x1 - g.x0; if (t.isEmpty()) b.stretched = true
        }
        // فراغ تحته خط بس لو اللي بعده كذلك
        return TLine(x0, x1, base, main.maxOf { it.size }, runs(bits.filter { it.text.isNotEmpty() }, row.track), rtl)
    }

    private fun dots(s: String) = s.all { it == '.' || it == '_' || it == '…' }

    // ---------- من ترتيب العين لترتيب القراءة ----------

    /** وحدة بترتيب القراءة: رقمها بترتيب العين، نصها، وهل هي في قطعة من اليسار لليمين. */
    private data class Rd(val i: Int, val t: String, val ltr: Boolean)

    /** units بالترتيب من اليسار لليمين. يرجّعهم بترتيب القراءة. */
    private fun logical(units: List<String>, rtl: Boolean): List<Rd> {
        val n = units.size
        fun ar(i: Int) = units[i].any { isAr(it) }
        fun lat(i: Int) = !ar(i) && units[i].any { it.isLetterOrDigit() }
        fun letter(i: Int) = !ar(i) && units[i].any { it.isLetter() }
        fun sp(i: Int) = units[i].isNotEmpty() && units[i].isBlank()
        val out = ArrayList<Rd>(n)
        /** قطعة لاتينية ولا رقم من a إلى b. رقمين بينهم شرطة: ينكتبوا بترتيبهم الأصلي مش بترتيب العين. */
        fun left(a0: Int, b0: Int, after: Boolean) {
            var a = a0; var b = b0; val tail = ArrayList<Int>()
            if ((a..b).none { letter(it) }) {
                // علامات على طرف الرقم (قوس، نسبة مئوية): من الكلام العربي مش من الرقم
                while (b > a && !lat(b) && !(units[b] in TAIL && lat(b - 1))) { out += Rd(b, flip(units[b]), false); b-- }
                while (a < b && !lat(a) && !(units[a] in HEAD && lat(a + 1))) { tail += a; a++ }
                val cut = (a + 1 until b).filter { units[it] in JOIN }
                if (cut.isNotEmpty()) {
                    val swap = if (uba) after else cut.size == 1 && cut[0] - a > b - cut[0]
                    if (swap) { var e = b; for (c in cut.reversed()) { for (j in c + 1..e) out += Rd(j, units[j], true); out += Rd(c, units[c], false); e = c - 1 }; for (j in a..e) out += Rd(j, units[j], true); for (j in tail.reversed()) out += Rd(j, flip(units[j]), false); return }
                }
            }
            for (j in a..b) out += Rd(j, units[j], true)
            for (j in tail.reversed()) out += Rd(j, flip(units[j]), false)
        }
        /** قوس على يمين عبارة لاتينية زي Word (2024): منها، مش من الكلام العربي. */
        fun closes(a: Int, i: Int): Boolean {
            val k = CLOSE.indexOf(units[i].singleOrNull() ?: return false); if (k < 0) return false
            var j = i - 1; while (j >= a && !ar(j) && units[j] != OPEN[k].toString()) j--
            if (j <= a || ar(j) || j >= i - 1) return false
            j--; while (j >= a && !ar(j)) { if (letter(j)) return true; j-- }
            return false
        }
        /** رقم ومعاه قوس ولا نسبة مئوية من جهة اليسار: ما يلصقش في كلمة لاتينية جنبه. */
        fun loose(x: Int, y: Int) = (x..y).none { letter(it) } && !(lat(x) && lat(y))
        /** كلام عربي (من اليمين) بين a وb، ومعاه القطع اللاتينية بترتيبها. */
        fun right(a: Int, b: Int) {
            var i = b; var after = false // قبله حرف عربي
            while (i >= a) {
                val phrase = closes(a, i)
                if (lat(i) || phrase || units[i] in TAIL && i > a && lat(i - 1)) {
                    var s = i; var k = i
                    while (k >= a && !ar(k)) { if (lat(k)) s = k; k-- }
                    if (s > a && units[s - 1] in HEAD && (s == a + 1 || !lat(s - 2))) s--
                    // أرقام مفصولة بفراغ: كل رقم لحاله من اليمين
                    var e = i
                    while (e >= s) {
                        var x = e; while (x >= s && !sp(x)) x--
                        while (x > s) { // x فراغ
                            var y = x - 1; while (y >= s && sp(y)) y--
                            var z = y; while (z >= s && !sp(z)) z--
                            if (((x + 1..e).any { letter(it) } || (z + 1..y).any { letter(it) }) && (phrase || !loose(x + 1, e) && !loose(z + 1, y))) x = z else break
                        }
                        val from = max(s, x + 1); left(from, e, after); if ((from..e).any { letter(it) }) after = false
                        e = from - 1; while (e >= s && sp(e)) { out += Rd(e, units[e], false); e-- }
                    }
                    i = s - 1
                } else { if (ar(i)) after = true; out += Rd(i, flip(units[i]), false); i-- }
            }
        }
        if (rtl) right(0, n - 1) else {
            var i = 0
            while (i < n) {
                if (ar(i)) { var e = i; var k = i; while (k < n && (ar(k) || !lat(k))) { if (ar(k)) e = k; k++ }; right(i, e); i = e + 1 }
                else { out += Rd(i, units[i], true); i++ }
            }
        }
        return out
    }

    /**
     * برامج العرض ترتّب السطر بقاعدة يونيكود. لو ترتيبها يطلع مختلف عن الأصل، نزيدوا علامات اتجاه مخفية حول القطعة
     * (مثل %15 في أول السطر)، باش يطلع نفس الشكل في كل البرامج.
     */
    private fun marks(o: List<Rd>, rtl: Boolean): List<Rd> {
        if (!rtl && o.all { it.ltr } || o.none { it.ltr } && o.none { r -> r.t.any { it.isDigit() } }) return o
        fun ok(l: List<Rd>): Boolean {
            val s = StringBuilder(); val own = ArrayList<Int>(); for (r in l) for (c in r.t) { s.append(c); own += r.i }
            val b = java.text.Bidi(s.toString(), if (rtl) java.text.Bidi.DIRECTION_RIGHT_TO_LEFT else java.text.Bidi.DIRECTION_LEFT_TO_RIGHT)
            val lv = ByteArray(own.size) { b.getLevelAt(it).toByte() }; val ix = Array<Any>(own.size) { it }; java.text.Bidi.reorderVisually(lv, 0, ix, 0, ix.size)
            var last = -1; for (x in ix) { val k = x as Int; if (s[k] == LRM || s[k] == RLM) continue; val i = own[k]; if (i < last) return false; last = i }
            return true
        }
        if (ok(o)) return o
        val r = ArrayList<Rd>(); var k = 0
        while (k < o.size) {
            if (o[k].ltr != rtl) { r += o[k]; k++; continue }
            var e = k; while (e + 1 < o.size && o[e + 1].ltr == rtl) e++
            // القطعة اللي عكس اتجاه السطر
            val a = o.subList(k, e + 1).toMutableList(); val inn = if (rtl) LRM else RLM; val outM = if (rtl) RLM else LRM
            val plain = rtl && a.all { x -> x.t.all { it.isDigit() } }
            if (!plain) { a[0] = a[0].copy(t = inn + a[0].t); a[a.size - 1] = a.last().copy(t = a.last().t + inn) }
            r += a; k = e + 1
            if (k < o.size && o[k].t.firstOrNull()?.let { !it.isLetter() } == true) { r += o[k].copy(t = outM + o[k].t); k++ }
        }
        return if (ok(r)) r else o
    }

    /** الأقواس تتقلب في الكلام العربي: الشكل اللي على اليمين هو الفاتح. */
    private fun flip(s: String): String { if (s.length != 1 || asMeant > asSeen) return s; val i = OPEN.indexOf(s[0]); if (i >= 0) return CLOSE[i].toString(); val j = CLOSE.indexOf(s[0]); return if (j >= 0) OPEN[j].toString() else s }

    // ---------- الخط والعرض ----------

    private class Pick(val key: String, val name: String)
    private val picks = HashMap<String, Pick>()

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9\\u0600-\\u06ff]"), "")

    private fun family(f: PdfFont): Pick = picks.getOrPut(f.name + f.serif) {
        val n = norm(f.name); val own = NAMES.entries.firstOrNull { norm(it.value) == n || n == norm(it.value) + "ui" || n == norm(it.value).removeSuffix("new").removeSuffix("text") }
        if (own != null) return@getOrPut Pick(own.key, own.value)
        val k = SWAP.firstOrNull { (a, _) -> a.any { n.contains(it) } }?.second ?: if (f.serif) "naskh" else "sans"
        Pick(k, NAMES[k]!!)
    }

    private fun faceFor(f: PdfFont, cp: Int, bold: Boolean): String {
        val p = family(f); val b = if (bold) "_b" else ""
        fun full(k: String) = if (bold && kit.exists(k + b)) k + b else k
        val own = norm(p.name) == norm(f.name) || norm(f.name).startsWith(norm(p.name).removeSuffix("new")); val ar = isAr(cp.toChar())
        val order = if (!own && !ar) (if (p.key in SERIFS || f.serif) listOf("serif", "latin", p.key, "sans", "naskh", "amiri") else listOf("latin", p.key, "serif", "sans", "naskh", "amiri")) else if (p.key in SERIFS || f.serif) listOf(p.key, "serif", "latin", "naskh", "amiri", "sans") else listOf(p.key, "latin", "sans", "serif", "naskh", "amiri")
        return full(order.firstOrNull { kit.has(full(it), cp) } ?: order[0])
    }

    private class Piece(val text: String, val sty: Sty, val face: String, val w: Float, val ltr: Boolean, val spacing: Float = 0f, val stretched: Boolean = false) {
        val space get() = text == " "; val extra get() = spacing * text.length }

    /** يقسم حسب الخط المرفق اللي فيه الحروف، ويحسب نسبة العرض باش السطر والكلمات تجي في مكانها. */
    private fun runs(bits: List<Bit>, track: Float): List<TRun> {
        val ps = ArrayList<Piece>()
        fun bare(t: String) = if (t.any { it == LRM || it == RLM }) t.filter { it != LRM && it != RLM } else t
        fun mark(c: Char) = isMark(c) || c == LRM || c == RLM
        bits.forEachIndexed { i, b ->
            if (b.text == " ") { ps += Piece(" ", b.sty, "", b.w, b.ltr); return@forEachIndexed }
            val word = b.text.any { it.isLetterOrDigit() }; val n = bare(b.text).length
            val gap = if (track > 0 && n > 1 && b.text.none { isAr(it) } && b.w - b.adv > track * .5f) ((b.w - b.adv) / (n - 1) * 20).roundToInt() / 20f else 0f
            // علامة بخط ثاني (الخط الأصلي ما فيهش النقطتين مثلًا): تاخذ خط اللي جنبها
            if (!word && !dots(b.text)) (bits.getOrNull(i - 1)?.takeIf { it.text != " " } ?: bits.getOrNull(i + 1)?.takeIf { it.text != " " })?.let { nb ->
                val f = nb.text.lastOrNull { it.isLetterOrDigit() }?.let { faceFor(nb.sty.font, it.code, b.sty.bold) }
                if (f != null && b.text.all { mark(it) || kit.has(f, it.code) }) { ps += Piece(b.text, b.sty, f, b.w, b.ltr); return@forEachIndexed }
            }
            val parts = ArrayList<Pair<StringBuilder, String>>(); var k = 0; var pre = ""
            while (k < b.text.length) {
                val cp = b.text.codePointAt(k); val c = String(Character.toChars(cp)); k += c.length; val cur = parts.lastOrNull()
                if (mark(c[0])) { if (cur != null) cur.first.append(c) else pre += c; continue }
                val f = if (Character.isLetterOrDigit(cp)) faceFor(b.sty.font, cp, b.sty.bold) else if (cur != null && kit.has(cur.second, cp)) cur.second
                    else b.text.substring(k).firstOrNull { it.isLetterOrDigit() }?.let { x -> faceFor(b.sty.font, x.code, b.sty.bold).takeIf { kit.has(it, cp) } } ?: faceFor(b.sty.font, cp, b.sty.bold)
                if (cur != null && cur.second == f) cur.first.append(c) else { parts += StringBuilder(pre + c) to f; pre = "" }
            }
            if (parts.isEmpty()) parts += StringBuilder(pre) to faceFor(b.sty.font, 0x628, b.sty.bold)
            val ms = parts.map { (t, f) -> max(.01f, kit.measure(bare(t.toString()), f, b.sty.size)) }; val sum = ms.sum()
            // رقم ولا كلمة لاتينية أعرض بكثير من خطنا: نباعدوا الحروف بدل ما نمطّوها
            val far = if (gap == 0f && b.text.none { isAr(it) } && !dots(b.text) && b.w > sum * 1.35f) ((b.w - sum * 1.1f) / n * 20).roundToInt() / 20f else gap
            parts.forEachIndexed { j, (t, f) -> ps += Piece(t.toString(), b.sty, f, b.w * ms[j] / sum, b.ltr, far, b.stretched) }
        }
        // الفراغ بخط الكلمة اللي قبله
        for (i in ps.indices) if (ps[i].space) { val f = (i - 1 downTo 0).firstOrNull { !ps[it].space }?.let { ps[it].face } ?: ps.first { !it.space }.face; ps[i] = Piece(" ", ps[i].sty, f, ps[i].w, ps[i].ltr) }
        // نسبة وحدة لكل خط في السطر (النقاط لحالها). الكلمات الممدودة بتطويلة ما تنحسبش
        fun key(p: Piece) = p.face + "|" + p.sty.size + "|" + dots(p.text)
        val natural = ps.map { max(.01f, kit.measure(bare(it.text), it.face, it.sty.size)) }.toMutableList()
        val scale = HashMap<String, Int>(); val stretched = ps.any { it.stretched }
        for ((k, all) in ps.indices.filter { !ps[it].space }.groupBy { key(ps[it]) }) {
            val v = all.filter { !ps[it].stretched }.ifEmpty { all }
            val s = v.sumOf { (ps[it].w - ps[it].extra).toDouble() } / v.sumOf { natural[it].toDouble() } * 100
            scale[k] = (if (v.any { ps[it].stretched }) min(s, if (norm(NAMES[ps[v[0]].face.removeSuffix("_b")] ?: "") == norm(ps[v[0]].sty.font.name)) 100.0 else 95.0) else s).roundToInt().coerceIn(33, 300)
        }
        val sc = IntArray(ps.size) { i -> val p = ps[i]; if (p.space) 0 else scale[key(p)]!! }
        fun wide(i: Int, k: Int) = natural[i] * k / 100 + ps[i].extra
        // الفراغات تعوّض الباقي: بنسبة الكلام لو الفرق ما ينشافش، وإلا بنسبتها هي، وإلا كل كلمة بنسبتها
        val sp = ps.indices.filter { ps[it].space }
        fun drift(f: (Int) -> Int): Float { var d = 0f; var m = 0f; for (i in ps.indices) { d += wide(i, f(i)) - ps[i].w; m = max(m, abs(d)) }; return m }
        for (i in sp) sc[i] = (i - 1 downTo 0).firstOrNull { !ps[it].space }?.let { sc[it] } ?: 100
        // الفراغ وسط الكلام: عرضه مع جيرانه (بعض الخطوط تقرّب الكلمة من الفراغ)
        val alone = natural.toMutableList()
        for (i in sp) if (i in 1 until ps.size - 1 && ps[i - 1].face == ps[i + 1].face && !ps[i + 1].space && !ps[i - 1].space && ps[i - 1].sty.size == ps[i + 1].sty.size) {
            val a = bare(ps[i - 1].text); val b = bare(ps[i + 1].text); natural[i] = max(.01f, kit.measure("$a $b", ps[i].face, ps[i].sty.size) - natural[i - 1] - natural[i + 1]) }
        if (sp.isNotEmpty() && drift { sc[it] } > .6f) {
            for (i in natural.indices) natural[i] = alone[i]
            val rest = ps.indices.filter { !ps[it].space }.sumOf { (ps[it].w - wide(it, sc[it])).toDouble() }
            val one = ((sp.sumOf { ps[it].w.toDouble() } + rest) / sp.sumOf { natural[it].toDouble() } * 100).roundToInt().coerceIn(20, 600)
            if (stretched || drift { if (ps[it].space) one else sc[it] } < 1.1f) for (i in sp) sc[i] = one
            else {
                var err = 0f; var i = 0
                while (i < ps.size) {
                    if (ps[i].space) sc[i] = ((ps[i].w - err) / natural[i] * 100).roundToInt().coerceIn(60, 600)
                    else { // الكلمة: نفس عرضها في الأصل، بفرق محدود عن نسبة السطر
                        var e = i; while (e + 1 < ps.size && !ps[e + 1].space) e++
                        val k = (i..e).sumOf { (ps[it].w - ps[it].extra).toDouble() } / (i..e).sumOf { (natural[it] * sc[it] / 100).toDouble() }
                        for (j in i..e) sc[j] = (sc[j] * k.coerceIn(.84, 1.18)).roundToInt(); for (j in i until e) err += wide(j, sc[j]) - ps[j].w; i = e
                    }
                    err += wide(i, sc[i]) - ps[i].w; i++
                }
            }
        }
        val out = ArrayList<TRun>()
        ps.forEachIndexed { i, p ->
            val fam = NAMES[p.face.removeSuffix("_b")] ?: p.face; val nm = p.sty.font.name
            if (norm(fam) != norm(nm) && !p.space && p.text.any { it.isLetterOrDigit() }) { val a = p.text.any { isAr(it) }; val main = NAMES[family(p.sty.font).key]!!
                if (norm(main) != norm(nm)) { if (a || nm !in swapped) swapped[nm] = if (a) main else swapped[nm] ?: fam } }
            val r = TRun(p.text, fam, p.face, p.sty.size, p.sty.bold, p.sty.font.italic, p.sty.under, p.sty.color, sc[i], rise = p.sty.rise, spacing = p.spacing, ltr = p.ltr)
            val l = out.lastOrNull()
            if (l != null && l.copy(text = "") == r.copy(text = "")) out[out.size - 1] = l.copy(text = l.text + r.text) else out += r
        }
        return out
    }

    // ---------- الجداول ----------

    /** قطع على نفس الخط تتجمع، والقطع القصيرة المتباعدة بانتظام = خط متقطع. */
    private fun join(segs: List<Seg>): List<Seg> {
        val out = ArrayList<Seg>()
        for (h in listOf(true, false)) {
            val s = segs.filter { it.horiz == h }.sortedBy { it.pos }; var i = 0
            while (i < s.size) {
                var j = i + 1; while (j < s.size && s[j].pos - s[j - 1].pos < .35f && s[j].pos - s[i].pos < 1f) j++
                val g = s.subList(i, j).sortedBy { it.a }; i = j
                var k = 0
                while (k < g.size) {
                    var e = k; var b = g[k].b; var pieces = 1; var tiny = g[k].b - g[k].a <= 6f; var gapSum = 0f; val c = g[k].pen.color
                    while (e + 1 < g.size) {
                        val n = g[e + 1]; val gap = n.a - b; val nt = n.b - n.a <= 6f
                        if (gap <= .8f && !(tiny && nt && gap > .3f) || gap <= 6f && tiny && nt && n.pen.color == c) { if (gap > .3f) { gapSum += gap; pieces++ }; tiny = tiny && nt; b = max(b, n.b); e++ } else break
                    }
                    val part = g.subList(k, e + 1); val m = part.maxByOrNull { it.b - it.a }!!; val a = part.minOf { it.a }
                    val pen = if (pieces >= 4) { val on = (b - a - gapSum) / pieces; m.pen.copy(dash = if (on < m.pen.width * 2.2f) Dash.DOT else Dash.DASH) } else m.pen
                    out += Seg(h, m.pos, a, b, pen); k = e + 1
                }
            }
        }
        return out
    }

    private class Slot(val r: Int, val c: Int, val rs: Int, val cs: Int)
    private inner class Grid(val xs: FloatArray, val ys: FloatArray, val hs: List<Seg>, val vs: List<Seg>) {
        val nr = ys.size - 1; val nc = xs.size - 1
        /** أقوى خط على حافة: horiz ومعاه رقم الحافة، من الخانة at على طول len. */
        fun side(horiz: Boolean, k: Int, at: Int, len: Int): Pen? {
            val p = if (horiz) ys[k] else xs[k]; val o = if (horiz) xs else ys; val a = o[at]; val b = o[at + len]; var sum = 0f; var best: Seg? = null; var bl = 0f
            for (s in if (horiz) hs else vs) { if (abs(s.pos - p) > TOL) continue; val l = min(b, s.b) - max(a, s.a); if (l <= 0) continue; sum += l; if (l > bl) { bl = l; best = s } }
            if (sum < (b - a) * .6f) return null
            // خطين متوازيين قريبين = حد مزدوج
            val m = best!!; val twin = (if (horiz) hs else vs).filter { abs(it.pos - m.pos) in .7f..TOL * 1.5f && min(b, it.b) - max(a, it.a) > (b - a) * .6f }
            return if (twin.isNotEmpty() && m.pen.dash == Dash.SOLID) m.pen.copy(dash = Dash.DOUBLE) else m.pen
        }
        val cells: List<Slot>; private val at = Array(nr) { IntArray(nc) { -1 } }
        init {
            val id = Array(nr) { r -> IntArray(nc) { r * nc + it } }; val par = IntArray(nr * nc) { it }
            fun f(x: Int): Int { var y = x; while (par[y] != y) y = par[y]; par[x] = y; return y }
            for (r in 0 until nr) for (c in 0 until nc) { if (c + 1 < nc && side(false, c + 1, r, 1) == null) par[f(id[r][c])] = f(id[r][c + 1]); if (r + 1 < nr && side(true, r + 1, c, 1) == null) par[f(id[r][c])] = f(id[r + 1][c]) }
            val l = ArrayList<Slot>()
            for (r in 0 until nr) for (c in 0 until nc) if (at[r][c] < 0) { // أكبر مستطيل من نفس المجموعة، وكل مكان تغطيه خانة وحدة
                val g = f(id[r][c]); var e = c + 1; while (e < nc && at[r][e] < 0 && f(id[r][e]) == g) e++
                var d = r + 1; while (d < nr && (c until e).all { at[d][it] < 0 && f(id[d][it]) == g }) d++
                for (y in r until d) for (x in c until e) at[y][x] = l.size
                l += Slot(r, c, d - r, e - c)
            }
            cells = l
        }
        fun cellAt(x: Float, y: Float): Int { var c = 0; while (c < nc - 1 && x > xs[c + 1]) c++; var r = 0; while (r < nr - 1 && y > ys[r + 1]) r++; return at[r][c] }
    }

    private fun grids(segs: List<Seg>): Pair<List<Grid>, List<Seg>> {
        val n = segs.size; val par = IntArray(n) { it }; fun f(x: Int): Int { var y = x; while (par[y] != y) y = par[y]; par[x] = y; return y }
        val hs = segs.indices.filter { segs[it].horiz }; val vs = segs.indices.filter { !segs[it].horiz }
        for (i in hs) { val h = segs[i]; for (j in vs) { val v = segs[j]; if (v.pos > h.a - TOL && v.pos < h.b + TOL && h.pos > v.a - TOL && h.pos < v.b + TOL) par[f(i)] = f(j) } }
        val out = ArrayList<Grid>(); val loose = ArrayList<Seg>()
        for ((_, ix) in segs.indices.groupBy { f(it) }) {
            val h = ix.map { segs[it] }.filter { it.horiz }; val v = ix.map { segs[it] }.filter { !it.horiz }
            val g = if (h.size < 2 || v.size < 2) null else {
                val xs = marks(v); val ys = marks(h)
                if (xs.size < 2 || ys.size < 2 || xs.size > 64) null else Grid(xs, ys, h, v)
            }
            if (g == null) loose += h + v else out += g
        }
        // إطار من خانة وحدة حول جداول أو صفحة كاملة: يقعد خطوط
        val frames = out.filter { g -> g.cells.size == 1 && (g.ys[1] - g.ys[0] > 260 || out.any { it !== g && it.xs[0] > g.xs[0] - 1 && it.xs.last() < g.xs.last() + 1 && it.ys[0] > g.ys[0] - 1 && it.ys.last() < g.ys.last() + 1 }) }
        for (f in frames) { loose += f.hs + f.vs; out -= f }
        // جداول متداخلة: الداخلي يقعد خطوط لو داخل خانة
        val inner = out.filter { g -> out.any { it !== g && it.xs[0] <= g.xs[0] + 1 && it.xs.last() >= g.xs.last() - 1 && it.ys[0] <= g.ys[0] + 1 && it.ys.last() >= g.ys.last() - 1 && it.cells.size > 1 } }
        for (f in inner) { loose += f.hs + f.vs; out -= f }
        return out to loose
    }

    /** أماكن حواف الشبكة: الخطوط القريبة من بعضها (حد مزدوج) حافة وحدة. */
    private fun marks(s: List<Seg>): FloatArray {
        val o = s.sortedBy { it.pos }; val r = ArrayList<Float>(); var i = 0
        while (i < o.size) { var j = i + 1; while (j < o.size && o[j].pos - o[j - 1].pos < TOL && o[j].pos - o[i].pos < TOL * 1.5f) j++
            val g = o.subList(i, j); r += (g.sumOf { (it.pos * (it.b - it.a)).toDouble() } / g.sumOf { (it.b - it.a).toDouble() }).toFloat(); i = j }
        return r.toFloatArray()
    }

    /** لون كل خانة من المستطيلات الملوّنة، ويشيلهم من القائمة. خانة فوقها شعار: لونها يقعد ورا الشعار. */
    private fun shade(t: Grid, fills: MutableList<FillBox>, pics: List<Pic>): Array<Int?> {
        val out = arrayOfNulls<Int>(t.cells.size); val gone = HashSet<FillBox>()
        val near = fills.filter { it.x < t.xs.last() && it.x + it.w > t.xs[0] && it.y < t.ys.last() && it.y + it.h > t.ys[0] && it.x > t.xs[0] - 4 && it.y > t.ys[0] - 4 && it.x + it.w < t.xs.last() + 4 && it.y + it.h < t.ys.last() + 4 }
        t.cells.forEachIndexed { i, c ->
            val x0 = t.xs[c.c]; val x1 = t.xs[c.c + c.cs]; val y0 = t.ys[c.r]; val y1 = t.ys[c.r + c.rs]; val area = (x1 - x0) * (y1 - y0)
            val hit = near.filter { min(it.x + it.w, x1) - max(it.x, x0) > 1 && min(it.y + it.h, y1) - max(it.y, y0) > 1 }
            val by = hit.groupBy { it.color }.mapValues { (_, v) -> v.sumOf { ((min(it.x + it.w, x1) - max(it.x, x0)) * (min(it.y + it.h, y1) - max(it.y, y0))).toDouble() } }
            val best = by.entries.lastOrNull { it.value > area * .72 } ?: return@forEachIndexed
            gone += hit.filter { it.color == best.key }
            if (pics.any { it.x < x1 && it.x + it.w > x0 && it.y < y1 && it.y + it.h > y0 }) fills += FillBox(x0, y0, x1 - x0, y1 - y0, best.key)
            else if (best.key and 0xFFFFFF != 0xFFFFFF) out[i] = best.key
        }
        fills.removeAll(gone); return out
    }

    companion object {
        private const val TOL = 2.6f
        private const val OPEN = "([{<«‹⟨"; private const val CLOSE = ")]}>»›⟩"
        private val TAIL = setOf("%", "٪", "°", "$", "€"); private val HEAD = setOf("+", "#", "@"); private val JOIN = setOf("-", "–", "−", "+", "*", "=", "\u2010", "\u2011")
        private const val LRM = '\u200E'; private const val RLM = '\u200F'

        fun isAr(c: Char) = c in '\u0590'..'\u065F' || c in '\u066A'..'\u06EF' && c !in '\u06F0'..'\u06F9' && c != '\u066A' && c != '\u066B' && c != '\u066C' || c in '\u06FA'..'\u08FF' || c in '\uFB1D'..'\uFDFF' || c in '\uFE70'..'\uFEFC'
        fun isMark(c: Char) = c in '\u064B'..'\u065F' || c == '\u0670' || c in '\u06D6'..'\u06DC' || c in '\u06DF'..'\u06E8' && c != '\u06E5' && c != '\u06E6' || c in '\u06EA'..'\u06ED' || c in '\u0610'..'\u061A' || c in '\u0300'..'\u036F'

        /** أشكال العرض (FB50–FEFF) ترجع لحروفها الأصلية، والرموز المخفية تطيح. */
        fun clean(s: String): String {
            var t = s
            if (t.any { it in '\uFB00'..'\uFB06' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFC' || it in '\uF000'..'\uF0FF' }) {
                val b = StringBuilder()
                for (c in t) when (c) {
                    in '\uFB00'..'\uFB06', in '\uFB50'..'\uFDFF', in '\uFE70'..'\uFEFC' -> { val k = Normalizer.normalize(c.toString(), Normalizer.Form.NFKC); b.append(if (k.length > 1 && k[0] == ' ') k.substring(1) else if (k.length > 1 && k[0] == 'ـ') k.substring(1) else k) }
                    in '\uF000'..'\uF0FF' -> b.append(SYMBOL[c.code and 255] ?: c)
                    else -> b.append(c)
                }
                t = b.toString()
            }
            if (t.any { it < ' ' || it in '\u200B'..'\u200F' || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\uFEFF' || it == '\u00AD' || it == '\u00A0' || it in '\u2000'..'\u200A' })
                t = buildString { for (c in t) when { c == '\u00A0' || c in '\u2000'..'\u200A' || c == '\t' -> append(' '); c == '\u00AD' -> append('-'); c < ' ' || c in '\u200B'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\uFEFF' -> {}; else -> append(c) } }
            // لام ألف ما تكونش معكوسة في شكل واحد
            if (t.length == 2 && t[1] == 'ل' && t[0] in "اأإآ") t = "" + t[1] + t[0]
            if (t == "هللا") t = "الله"
            return t
        }

        /** نقاط Symbol وWingdings اللي تجي بلا يونيكود. */
        private val SYMBOL = mapOf(0xB7 to '•', 0xA7 to '▪', 0x6C to '●', 0x6E to '■', 0x71 to '□', 0x6F to '□', 0xA8 to '□', 0xFC to '✓', 0xFB to '✗', 0xFE to '☑', 0x76 to '❖', 0xD8 to '➢', 0xE0 to '→', 0xDF to '←', 0x2D to '-', 0x20 to ' ')

        private val SERIFS = setOf("naskh", "amiri", "scheherazade", "markazi", "lateef", "mirza", "serif", "ruqaa", "katibeh")
        /** مفتاح الخط المرفق واسم عائلته الحقيقي. */
        val NAMES = linkedMapOf("naskh" to "Noto Naskh Arabic", "amiri" to "Amiri", "sans" to "Noto Sans Arabic", "tajawal" to "Tajawal", "kufi" to "Noto Kufi Arabic", "latin" to "Noto Sans", "serif" to "Noto Serif",
            "scheherazade" to "Scheherazade New", "markazi" to "Markazi Text", "vazir" to "Vazirmatn", "lateef" to "Lateef", "harmattan" to "Harmattan", "plex" to "IBM Plex Sans Arabic", "cairo" to "Cairo", "almarai" to "Almarai",
            "changa" to "Changa", "messiri" to "El Messiri", "readex" to "Readex Pro", "rubik" to "Rubik", "mada" to "Mada", "alexandria" to "Alexandria", "estedad" to "Estedad", "reemkufi" to "Reem Kufi", "kufam" to "Kufam", "zain" to "Zain",
            "mirza" to "Mirza", "ruqaa" to "Aref Ruqaa", "lemonada" to "Lemonada", "baloo" to "Baloo Bhaijaan 2", "playpen" to "Playpen Sans Arabic", "marhey" to "Marhey", "lalezar" to "Lalezar", "jomhuria" to "Jomhuria", "katibeh" to "Katibeh",
            "rakkas" to "Rakkas", "qahiri" to "Qahiri", "blaka" to "Blaka", "vibes" to "Vibes")
        /** خطوط Word وغيرها ← أقرب خط مرفق. بالترتيب. */
        private val SWAP = listOf(listOf("traditionalarabic", "arabictypesetting", "kfgqpc", "uthman", "aldhabi") to "scheherazade", listOf("sakkal", "majalla") to "lateef", listOf("simplifiedarabic", "timesnewroman", "times", "naskh", "kacstbook", "kacstoffice", "geeza", "mylotus", "lotus", "nazanin", "mitra", "zar") to "naskh",
            listOf("tahoma", "dejavusans", "verdana", "vazir") to "vazir", listOf("kufi", "koufi", "kufyan") to "kufi", listOf("dubai", "frutiger", "helveticaneuelt", "ge", "dinnext", "bahij").drop(0).filter { it.length > 2 } to "almarai", listOf("andalus") to "ruqaa", listOf("ibmplex") to "plex",
            listOf("arial", "helvetica", "liberationsans", "calibri", "carlito", "segoe", "notosans", "roboto", "opensans", "aptos", "inter") to "sans", listOf("cambria", "caladea", "georgia", "garamond", "serif", "roman", "charter", "palatino", "bookantiqua", "minion") to "naskh")

        private val SPACED = listOf("Times New Roman", "Simplified Arabic", "Traditional Arabic", "Arabic Typesetting", "Sakkal Majalla", "Courier New", "DejaVu Sans", "DejaVu Serif", "Segoe UI", "Arial Unicode MS", "Liberation Sans", "Liberation Serif", "Open Sans", "Andalus", "Book Antiqua", "Comic Sans MS", "Trebuchet MS", "Simplified Arabic Fixed", "Geeza Pro") + NAMES.values
        private val DROP = Regex("[-,_ ]?(PS)?(MT|PS)$")
        private val STYLE = Regex("(?i)[-,_ ]?(extra|semi|demi|ultra)?(bold|black|heavy|light|thin|medium|regular|normal|roman|book|italic|oblique|ita|bd|it|rg)+$")
        /** ABCDEE+TimesNewRomanPS-BoldMT ← Times New Roman، عريض. */
        fun font(raw: String, forceBold: Boolean, forceItalic: Boolean, serif: Boolean): PdfFont {
            var n = raw.substringAfter('+', raw); val low = n.lowercase()
            val bold = forceBold || Regex("bold|black|heavy").containsMatchIn(low) || low.endsWith("-bd"); val it = forceItalic || low.contains("italic") || low.contains("oblique")
            n = n.replace(Regex("(?i)#20"), " ").replace(DROP, "")
            if (n.contains('-') || n.contains(',')) { val h = n.substringBefore(',').substringBeforeLast('-'); val t = n.substring(h.length); if (STYLE.replace(t, "").isEmpty() || t.startsWith(",") || t.length <= 3) n = h }
            n = n.replace(Regex("(?i)([- ]?(bold|italic|oblique|regular))+$"), "").replace(DROP, "").trim('-', ',', ' ', '_')
            if (n.none { it == ' ' }) n = SPACED.firstOrNull { it.replace(" ", "").equals(n, true) } ?: n
            if (n.isEmpty()) n = "Arial"
            return PdfFont(n, bold, it, serif || Regex("times|serif|naskh|roman|book").containsMatchIn(low) && !low.contains("sans"))
        }
    }
}
