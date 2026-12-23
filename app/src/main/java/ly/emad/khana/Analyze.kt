package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** نتيجة مطابقة الخط: أقرب خط، وحجمه بالبكسل، وخط الكتابة، والدرجة (أعلى = أقرب). */
class FontFit(val face: Face, val size: Float, val baseline: Float, val score: Float)

object Analyze {
    private const val GRID = 40

    /** يحوّل صفحة لنصوص تتعدّل، ومعاها صور الأرقام والحروف اللاتينية الموجودة (ننسخوا منها). idStart: أول رقم للنصوص في هالصفحة. */
    fun page(c: Context, bmp: Bitmap, page: Int, idStart: Int): Pair<List<Item>, List<Glyph>> {
        Fonts.init(c)
        val p = Px(bmp)
        val o = Ocr.read(c, bmp)
        // الصفوف من مكان الكلمات نفسها: العنوان وقيمته ممكن القارئ يحسبهم عمودين، لكن هما في نفس السطر
        val rows = ArrayList<MutableList<OWord>>()
        for (w in o.lines.flatMap { it.words }.sortedBy { it.box.cy() }) {
            val r = rows.lastOrNull { row ->
                val top = row.minOf { it.box.top }; val bot = row.maxOf { it.box.bottom }
                min(bot, w.box.bottom) - max(top, w.box.top) > .5f * min(bot - top, w.box.height())
            }
            if (r != null) r += w else rows += mutableListOf(w)
        }
        val segs = ArrayList<Seg>()
        rows.forEachIndexed { li, ws -> segs += split(OLine(RectF(ws[0].box).also { u -> ws.forEach { u.union(it.box) } }, ws.toMutableList()), li) }
        val items = ArrayList<Item>()
        var id = idStart
        val fits = HashMap<Int, FontFit>()
        val raw = ArrayList<Triple<Seg, RectF, Int>>() // المقطع، حدود الحبر، لون الورقة
        for (s in segs) {
            val text = s.words.joinToString(" ") { it.text }.trim()
            if (text.isEmpty() || text.all { !it.isLetterOrDigit() }) continue
            val union = RectF(s.words[0].box); s.words.forEach { union.union(it.box) }
            if (union.height() < 5 || union.width() < 3) continue
            val bg = Ink.ringColor(p, union, 1, 4)
            val tight = Ink.tight(p, union, bg) ?: continue
            if (tight.height() < 4) continue
            raw += Triple(s, tight, bg)
        }
        // الأدوار: اللي ينتهي بنقطتين عنوان، واللي بعده في نفس السطر قيمة
        val rs = roles(raw.map { it.first })
        val sample = raw.filter { (s, t, _) -> val tx = s.words.joinToString(" ") { it.text }.trim(); tx.length in 3..24 && s.words.map { it.conf }.average() >= 70 && t.height() >= 10 }
            .sortedByDescending { it.second.width() * it.second.height() }.take(5)
            .map { (s, t, bg) -> val tx = s.words.joinToString(" ") { it.text }.trim(); Triple(t, bg, tx to (hasArabic(tx) || s.rtlLine)) }
        // جيمناي نانو (لو الهاتف فيه): يشوف أوضح نص ويقول نوع الخط، ونزيدوا عائلات النوع هذا للمقارنة. المطابقة بالحبر هي اللي تقرر.
        val hintFams = sample.firstOrNull { hasArabic(it.third.first) }?.let { (box, _, _) ->
            val crop = runCatching { Bitmap.createBitmap(bmp, box.left.toInt().coerceAtLeast(0), box.top.toInt().coerceAtLeast(0),
                box.width().toInt().coerceIn(1, bmp.width - box.left.toInt().coerceAtLeast(0)), box.height().toInt().coerceIn(1, bmp.height - box.top.toInt().coerceAtLeast(0))) }.getOrNull()
            val h = crop?.let { Nano.hint(it) }; crop?.recycle(); h?.let { Nano.styles[it.style] }
        } ?: emptySet()
        val short = shortlist(p, sample) + Fonts.all.filter { it.family in hintFams }
        for ((i, t) in raw.withIndex()) {
            val (s, tight, bg) = t
            val text = s.words.joinToString(" ") { it.text }.trim()
            val conf = s.words.map { it.conf }.average().toFloat()
            val ink = Ink.inkColor(p, tight, bg)
            val rtl = hasArabic(text) || s.rtlLine
            val fit = fit(p, tight, bg, ink, text, rtl, short)
            fits[i] = fit
            items += Item(id++, page, text, tight, conf, rs[i], fit.face.key, fit.size, fit.baseline, ink, rtl, s.line)
        }
        // نصوص قريتها ضعيفة ولا مطابقتها مش أكيدة: ناخذوا خط الصفحة الغالب لنفس الدور
        val out = ArrayList<Item>()
        for ((i, it) in items.withIndex()) {
            val f = fits[i]!!
            if ((it.conf < 55 || f.score < .25f) && it.text.length >= 1) {
                val major = majority(items.indices.filter { j -> items[j].role == it.role && j != i && items[j].conf >= 70 && fits[j]!!.score >= .35f && hasArabic(items[j].text) == hasArabic(it.text) }.map { j -> fits[j]!! })
                if (major != null) { val g = refit(p, it, major); out += it.copy(font = major.key, size = g.size, baseline = g.baseline); continue }
            }
            out += it
        }
        // صور الحروف: كل رقم/حرف لاتيني مقري بثقة، داخل نص من نصوص الصفحة
        val glyphs = ArrayList<Glyph>()
        for (sy in o.syms) {
            if (sy.conf < 70 || !(sy.ch[0].isLetterOrDigit() || sy.ch[0] in "/.-,:()+%")) continue
            // الحرف لازم يكون فعلًا من نص النص اللي فيه (القارئ أحيانًا يسمّي حرف عربي رقم)
            val owner = out.firstOrNull { RectF(it.box).apply { inset(-3f, -3f) }.contains(sy.box.cx(), sy.box.cy()) } ?: continue
            if (!owner.text.contains(sy.ch) || hasArabic(owner.text)) continue
            val bg = Ink.ringColor(p, owner.box, 2, 3)
            val t = Ink.tight(p, RectF(sy.box).apply { intersect(RectF(owner.box).apply { inset(-2f, -2f) }) }, bg) ?: continue
            if (t.height() < 4 || t.width() < 1) continue
            glyphs += Glyph(page, sy.ch, t, owner.id, sy.conf)
        }
        return out to glyphs
    }

    class Seg(val words: List<OWord>, val line: Int, val rtlLine: Boolean)

    /** يقسّم السطر لمقاطع: كل عنوان بنقطتين وحده، والكلمات المتباعدة كل وحدة وحدها. */
    fun split(line: OLine, li: Int): List<Seg> {
        val rtl = line.words.count { hasArabic(it.text) } * 2 >= line.words.size && line.words.any { hasArabic(it.text) }
        val ws = if (rtl) line.words.sortedByDescending { it.box.right } else line.words.sortedBy { it.box.left }
        val h = ws.map { it.box.height() }.sorted().let { it[it.size / 2] }
        val out = ArrayList<Seg>(); var cur = ArrayList<OWord>()
        fun flush() { if (cur.isNotEmpty()) { out += Seg(cur, li, rtl); cur = ArrayList() } }
        for (w in ws) {
            if (w.text == ":" || w.text == "：") { cur += w; flush(); continue }
            val prev = cur.lastOrNull()
            if (prev != null) {
                val gap = if (rtl) prev.box.left - w.box.right else w.box.left - prev.box.right
                val endsLabel = prev.text.endsWith(":") || prev.text.endsWith("：")
                val startsColon = w.text.startsWith(":")
                if (endsLabel || gap > h * 1.1f || startsColon && !hasArabic(w.text.drop(1))) flush()
            }
            cur += w
            if (w.text.endsWith(":") || w.text.endsWith("：")) flush()
        }
        flush()
        return out
    }

    fun roles(segs: List<Seg>): List<Role> {
        val r = MutableList(segs.size) { Role.OTHER }
        val byLine = segs.indices.groupBy { segs[it].line }
        for ((_, idx) in byLine) {
            var sawLabel = false
            for (i in idx) { // بالترتيب اللي يتقرا بيه السطر
                val t = segs[i].words.joinToString(" ") { it.text }.trim()
                if (t.endsWith(":") || t.endsWith("：") || t.startsWith(":") && t.length == 1) { r[i] = Role.LABEL; sawLabel = true }
                else if (sawLabel) r[i] = Role.VALUE
            }
            // سطر فيه مقطعين بس من غير نقطتين (القارئ ضيّع النقطتين): الأول عنوان والثاني قيمته
            if (!sawLabel && idx.size == 2) { r[idx[0]] = Role.LABEL; r[idx[1]] = Role.VALUE; continue }
            // سطر فيه أرقام بس (جدول، تاريخ) من غير عنوان: قيمة
            if (!sawLabel) for (i in idx) { val t = segs[i].words.joinToString("") { it.text }; if (t.any { it.isDigit() } && t.count { it.isDigit() } * 2 >= t.length) r[i] = Role.VALUE }
        }
        return r
    }

    private fun majority(fs: List<FontFit>): Face? = fs.groupBy { it.face.key }.maxByOrNull { (_, v) -> v.sumOf { it.score.toDouble() } }?.let { Fonts.get(it.key) }

    /** حجم وخط كتابة لخط معيّن مفروض على النص. */
    fun refit(p: Px, it: Item, face: Face): FontFit {
        val d = Fonts.draw(it.text, face, 100f, it.rtl)
        val k = it.box.height() / max(1f, d.inkRect.height())
        return FontFit(face, 100f * k, it.box.bottom - (d.inkRect.bottom - d.baseline) * k, 0f)
    }

    /**
     * أقرب خط للنص المكتوب: نرسموا نفس النص بكل خط، ونقارنوا شكله بالحبر اللي في الصفحة
     * (التطابق، والعرض، وسمك الخط). الحجم يطلع من طول الحروف الحقيقي.
     */
    fun fit(p: Px, box: RectF, bg: Int, ink: Int, text: String, rtl: Boolean, faces: Collection<Face>? = null): FontFit =
        scores(p, box, bg, ink, text, rtl, faces).maxByOrNull { it.score }!!

    /** كل خط ومطابقته لهالكلام. faces: لو فاضية نجرّبوا كل الخطوط اللي تنفع للنص. */
    fun scores(p: Px, box: RectF, bg: Int, ink: Int, text: String, rtl: Boolean, faces: Collection<Face>? = null): List<FontFit> {
        val target = Ink.mask(p, box, bg, ink)
        val tg = norm(target)
        val tFill = target.area() / max(1, target.w * target.h)
        val out = ArrayList<FontFit>()
        val ok = Fonts.candidates(text)
        for (f in (faces?.filter { it in ok }?.takeIf { it.isNotEmpty() } ?: ok)) {
            val d = Fonts.draw(text, f, 100f, rtl)
            val crop = d.mask.crop(d.inkRect)
            val k = box.height() / max(1f, d.inkRect.height())
            val widthErr = abs(ln(max(1f, d.inkRect.width() * k) / max(1f, box.width())))
            val g = norm(crop)
            val iou = iou(tg, g, rtl)
            val rFill = crop.area() / max(1, crop.w * crop.h)
            val fillErr = abs(rFill - tFill) / max(.05f, max(rFill, tFill))
            val score = iou - .8f * widthErr - .45f * fillErr
            val baseline = box.bottom - (d.inkRect.bottom - d.baseline) * k
            out += FontFit(f, 100f * k, baseline, score)
        }
        return out
    }

    /**
     * كل الخطوط العربية (أكثر من 80) غالية لو جرّبناها على كل كلمة. نجرّبوها كلها على كم نص واضح في الصفحة،
     * ونخلّوا أحسن العائلات (بالعادي والعريض) للباقي. خطوط المستخدم ديما تقعد معاهم.
     */
    fun shortlist(p: Px, sample: List<Triple<RectF, Int, Pair<String, Boolean>>>, keep: Int = 6): Set<Face> {
        if (sample.isEmpty()) return Fonts.all.toSet()
        val fam = HashMap<String, Float>()
        val winners = HashSet<String>()
        for ((box, bg, tr) in sample) {
            val ink = Ink.inkColor(p, box, bg)
            val best = HashMap<String, Float>()
            for (f in scores(p, box, bg, ink, tr.first, tr.second)) best[f.face.family] = max(best[f.face.family] ?: -9f, f.score)
            best.forEach { (k, v) -> fam[k] = (fam[k] ?: 0f) + v }
            // الصفحة ممكن فيها أكثر من خط (عنوان بخط، وقيم بخط): أحسن عائلتين لكل سطر يقعدوا
            winners += best.entries.sortedByDescending { it.value }.take(2).map { it.key }
        }
        val top = fam.entries.sortedByDescending { it.value }.take(keep).map { it.key }.toSet() + winners + setOf("naskh", "sans", "latin", "serif")
        return Fonts.all.filter { it.family in top || it.user }.toSet()
    }

    private fun norm(m: Mask): Mask { val nw = max(1, (m.w * GRID / max(1f, m.h.toFloat())).roundToInt()); return m.resize(nw, GRID) }

    private fun iou(a: Mask, b: Mask, rtl: Boolean): Float {
        val w = max(a.w, b.w); var inter = 0f; var uni = 0f
        for (y in 0 until GRID) for (x in 0 until w) {
            val ax = if (rtl) x - (w - a.w) else x; val bx = if (rtl) x - (w - b.w) else x
            val va = if (ax in 0 until a.w) a.at(ax, y) else 0f; val vb = if (bx in 0 until b.w) b.at(bx, y) else 0f
            inter += min(va, vb); uni += max(va, vb)
        }
        return if (uni <= 0f) 0f else inter / uni
    }
}
