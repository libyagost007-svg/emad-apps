package ly.emad.matn.editor

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.icu.text.BreakIterator
import android.text.Editable
import android.text.InputFilter
import android.text.Layout
import android.text.Selection
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.view.inputmethod.BaseInputConnection
import androidx.compose.runtime.mutableIntStateOf
import ly.emad.matn.model.*
import kotlin.math.max
import kotlin.math.min

/** فقرة على الشاشة: طولها في النص، ورقمها الثابت في قاعدة البيانات، وتخطيطها إن كانت ظاهرة. */
class Paragraph(@JvmField var len: Int, @JvmField val id: Long, @JvmField var rev: Long, @JvmField var pos: Long = Positions.NEW) {
    @JvmField var layout: StaticLayout? = null
    @JvmField var height = 0
    @JvmField var rtl = true
    /** نمط الفقرة. القطع التي قُسمت إليها فقرة طويلة تحمل النمط نفسه. */
    @JvmField var style: ParaStyle = ParaStyle.PLAIN
    /** تنسيق حروفها ومعها علامة السطر الجديد، بطول [len] دائمًا. */
    @JvmField var runs: Runs = Runs.of(len)
    /** ما تبتعد به بداية النص عن الحافة، وإزاحته من اليسار. */
    @JvmField var indent = 0
    @JvmField var dx = 0
    /** ارتفاع الحروف فوق خط كل سطر وتحته، حين يكون للفقرة تباعد محدد. المؤشر يأخذه، فلا يطول مع السطر. */
    internal var face: IntArray? = null
    internal var tints: List<Tint> = emptyList(); internal var rules: List<Rule> = emptyList()
    internal var number = 0; internal var numbered = -1
    internal var strong = UNKNOWN
    internal var words = -1
    internal var chars = 0
    internal companion object { const val UNKNOWN = 0; const val LTR = 1; const val RTL = 2; const val NEUTRAL = 3 }
}

/** تجهيز المستند للفتح: النص وفقراته وعدد كلماتها. ثقيل في المستند الطويل، فيُعمل خارج خيط الشاشة. */
class EditorSource(blocks: List<Block>, newId: () -> Long) {
    internal val text: String; internal val paragraphs = ArrayList<Paragraph>()
    init {
        val b = StringBuilder()
        blocks.forEachIndexed { i, x ->
            val line = if ('\n' in x.text) x.text.replace('\n', ' ') else x.text
            val end = i < blocks.lastIndex && !blocks[i + 1].joined
            b.append(line); if (end) b.append('\n')
            paragraphs += Paragraph(line.length + if (end) 1 else 0, x.id, 0, x.position).apply {
                words = Counter.words(line); chars = Counter.chars(line); style = if (x.joined && paragraphs.isNotEmpty()) paragraphs.last().style else x.style
                if (!x.runs.plain) runs = Runs.Builder().add(x.runs.slice(0, min(len, x.runs.length))).add(len - x.runs.length, Fmt.PLAIN).build()
            }
        }
        if (paragraphs.isEmpty()) paragraphs += Paragraph(0, newId(), 1)
        text = b.toString()
    }
}

/**
 * محرك الكتابة. نص المستند كله قطعة واحدة تراها لوحة المفاتيح، ولكل فقرة تخطيط مستقل.
 * كتابة حرف تعيد حساب فقرته وحدها، ولا يُحسب من المستند إلا ما يظهر على الشاشة.
 *
 * يُنشأ ويُستعمل من خيط الشاشة وحده.
 */
class EditorEngine(source: EditorSource, private val newId: () -> Long, private val rtlDefault: Boolean = true, private val limit: Int = Limits.DOCUMENT_CHARS) {
    constructor(blocks: List<Block>, newId: () -> Long, rtlDefault: Boolean = true, limit: Int = Limits.DOCUMENT_CHARS) : this(EditorSource(blocks, newId), newId, rtlDefault, limit)
    val text = SpannableStringBuilder()
    val paragraphs = source.paragraphs
    /** يتغيّر مع كل تعديل أو تحديد أو تمرير، وعليه تُعاد الشاشة. */
    val version = mutableIntStateOf(0)
    /** رقم آخر تعديل في النص نفسه. */
    var revision = 1L; private set
    private val removed = LinkedHashMap<Long, Long>()

    /** بعد كل تعديل في النص. */
    var onEdit: (() -> Unit)? = null
    /** عند بلوغ حد المستند. */
    var onLimit: (() -> Unit)? = null
    /** Ctrl+F من لوحة مفاتيح خارجية. */
    var onFind: (() -> Unit)? = null
    /** يخبر لوحة المفاتيح بمكان المؤشر الجديد. */
    internal var tellKeyboard: (() -> Unit)? = null
    internal var restartKeyboard: (() -> Unit)? = null
    internal var showKeyboard: (() -> Unit)? = null
    internal var wantsFocus = false
    /** يعيد لوحة المفاتيح بعد إغلاق لوحة التنسيق. */
    /** كم مرة طُلبت لوحة المفاتيح بلمس النص أو زر، فتُعرف من التي فتحها النظام وحده. */
    var asks = 0; private set
    fun keyboard() { asks++; showKeyboard?.invoke() }
    /** لوحة تنسيق أو قائمة خطوط مفتوحة: عودة النافذة لا تفتح لوحة المفاتيح فوقها، ولمس النص يفتحها. */
    var quiet = false
    /** تُفتح لوحة المفاتيح مع ظهور المستند: مستند جديد، أو شاشة دارت أثناء الكتابة. */
    var openKeyboard = false
    fun paused(keys: Boolean = true) { openKeyboard = wantsFocus && keys }
    /** عدد الفقرات التي حُسب تخطيطها، للاختبارات. */
    var laidOut = 0; private set

    // ــ النص والفقرات ــ
    private var editing = false; private var hintIndex = 0; private var hintStart = 0

    init {
        text.append(source.text)
        Selection.setSelection(text, 0)
        text.filters = arrayOf(InputFilter { src, a, z, dest, da, dz -> if (forced != null) null else admit(src, a, z, dest.length - (dz - da)) })   // ما يعيده التراجع كان في المستند كما هو
        text.setSpan(Watch(), 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    private fun admit(src: CharSequence, a: Int, z: Int, kept: Int): CharSequence? {
        val part = if (a == 0 && z == src.length) src else src.subSequence(a, z)
        var out: CharSequence? = if (Clean.needed(part)) Clean.text(part) else null
        val now = out ?: part; val room = limit - kept
        if (now.length > room) { var n = max(0, room); if (n > 0 && now[n - 1].isHighSurrogate()) n--; out = now.subSequence(0, n); onLimit?.invoke() }
        return out
    }
    // ــ ما كان قبل التعديل الجاري ــ
    private class Old(val text: String, val runs: Runs, val styles: List<ParaStyle>, val near: Fmt, val headEmpty: Boolean, val tailEmpty: Boolean)
    private var old: Old? = null; private var idle = false
    /** يفرض تنسيق النص الداخل: عند التراجع واللصق. */
    private var forced: Edit.Text? = null; private var incoming: Rich? = null; private var typing = true
    private fun before(at: Int, n: Int): Old {
        val i = first(indexAt(at)); val start = startOf(i); val z = at + n; val ended = z >= text.length || text[z] == '\n'
        val near = if (at > start) fmtAt(at - 1) else if (!ended) fmtAt(z) else if (at > 0) fmtAt(at - 1) else if (z < text.length) fmtAt(z) else Fmt.PLAIN
        return Old(text.substring(at, z), runsOf(at, z), stylesOf(at, z), near, at == start, ended)
    }
    private fun changed(at: Int, n: Int, count: Int) {
        val o = old ?: return; val now = text.substring(at, at + count); val f = forced; val rich = incoming
        idle = f == null && rich == null && now == o.text; if (idle) return
        val enter = '\n' in now; val first = o.styles.first()
        val styles = f?.newStyles ?: Rules.styles(o.styles, o.headEmpty, o.tailEmpty, now, rich?.styles)
        val base = if (pendingAt in at..at + n) pending else if (enter && o.tailEmpty && now[0] == '\n' && first.look != Look.BODY) Fmt.PLAIN else null
        val runs = f?.newRuns ?: rich?.let { if (it.runs.length == count) it.runs else it.runs.slice(0, min(count, it.runs.length)).let { r -> Runs.Builder().add(r).add(count - r.length, Fmt.PLAIN).build() } } ?: Rules.runs(o.text, o.runs, now, o.near, base, typing)
        splice(at, n, count, runs, styles); found = null
        if (count > 0 || n > 0) { pending = null; pendingAt = -1 }
        if (f == null) history.record(Edit.Text(at, o.text, now, o.runs, runs, o.styles, styles), typing, selectionStart, selectionEnd, SystemClock.uptimeMillis(), clock())
    }
    private inner class Watch : TextWatcher, SpanWatcher {
        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) { editing = true; idle = false; old = if (c + a > 0) before(st, c) else null }
        override fun onTextChanged(s: CharSequence, st: Int, before: Int, count: Int) { if (before + count > 0) changed(st, before, count) else idle = true }
        override fun afterTextChanged(s: Editable?) { editing = false; old = null; version.intValue++; if (!idle && !bulk) onEdit?.invoke() }
        override fun onSpanAdded(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle) dirty(s, e) }
        override fun onSpanRemoved(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle) dirty(s, e) }
        override fun onSpanChanged(t: Spannable?, o: Any?, a: Int, b: Int, c: Int, d: Int) {
            if (o === Selection.SELECTION_START || o === Selection.SELECTION_END) {
                if (o === Selection.SELECTION_END && !editing && c != pendingAt) { pending = null; pendingAt = -1 }   // ابتعد المؤشر عن مكان الاختيار
                version.intValue++
            }
            else if (o is CharacterStyle && b - a != d - c && !editing) { dirty(a, b); dirty(c, d) }
        }
    }
    /** أول قطعة من الفقرة التي فيها هذه القطعة. */
    private fun first(index: Int): Int { var i = index; while (i > 0 && continues(i)) i--; return i }
    private fun fmtAt(at: Int): Fmt { val i = indexAt(at); val p = paragraphs[i]; return if (p.len == 0) Fmt.PLAIN else p.runs.at(at - startOf(i)) }
    fun runsOf(a: Int, b: Int): Runs {
        val out = Runs.Builder(); var i = indexAt(a); var o = a
        while (o < b) { val p = paragraphs[i]; val s = startOf(i); val e = min(b, s + p.len); out.add(p.runs.slice(o - s, e - s)); o = e; i++ }
        return out.build()
    }
    /** نمط كل فقرة من التي فيها [a] إلى التي فيها [b]. */
    fun stylesOf(a: Int, b: Int): List<ParaStyle> {
        var i = indexAt(a); val out = arrayListOf(paragraphs[i].style)
        while (i < paragraphs.lastIndex && startOf(i) + paragraphs[i].len <= b) { i++; if (!continues(i)) out += paragraphs[i].style }
        return out
    }
    /** رقم الفقرة التي فيها هذا المكان، وبدايتها في [startOf]. */
    fun indexAt(offset: Int): Int {
        var i = hintIndex; var s = hintStart
        while (i > 0 && offset < s) { i--; s -= paragraphs[i].len }
        while (i < paragraphs.lastIndex && offset >= s + paragraphs[i].len) { s += paragraphs[i].len; i++ }
        hintIndex = i; hintStart = s; return i
    }
    fun startOf(index: Int): Int {
        while (hintIndex > index) { hintIndex--; hintStart -= paragraphs[hintIndex].len }
        while (hintIndex < index) { hintStart += paragraphs[hintIndex].len; hintIndex++ }
        return hintStart
    }
    /** نهاية الفقرة من غير علامة السطر الجديد. */
    fun endOf(index: Int): Int { val e = startOf(index) + paragraphs[index].len; return if (e > startOf(index) && text[e - 1] == '\n') e - 1 else e }
    private fun continues(index: Int): Boolean { if (index == 0) return false; val s = startOf(index); return s > 0 && text[s - 1] != '\n' }

    /** بعد كل تعديل: تُستبدل الفقرات التي لمسها التعديل وحدها، وما قبلها وما بعدها لا يُمس. */
    private fun splice(at: Int, before: Int, count: Int, runs: Runs, styles: List<ParaStyle>) {
        var i = indexAt(at); var s = startOf(i); var j = i; var e = s + paragraphs[i].len
        while (j < paragraphs.lastIndex && at + before >= e) { j++; e += paragraphs[j].len }
        var end = e - before + count
        // جزء صغير متبقٍ من فقرة طويلة يعود إلى جاره، حتى لا ينقطع السطر في غير مكانه
        while (j < paragraphs.lastIndex && end > s && end - s < SMALL && text[end - 1] != '\n') { j++; end += paragraphs[j].len }
        if (i > 0 && end - s < SMALL && text[s - 1] != '\n') { i--; s -= paragraphs[i].len }
        val pieces = cut(s, end, j == paragraphs.lastIndex)
        revision++
        val old = ArrayList(paragraphs.subList(i, j + 1)); paragraphs.subList(i, j + 1).clear()
        val all = Runs.Builder().also { r -> for (p in old) r.add(p.runs) }.build().replace(at - s, at - s + before, runs)
        // نمط كل فقرة داخل المنطقة، ثم ما بقي من قطع الفقرة الأخيرة بعدها
        var o = 0; var y = 0
        paragraphs.addAll(i, pieces.mapIndexed { k, n ->
            (old.getOrNull(k)?.let { Paragraph(n, it.id, revision, it.pos) } ?: Paragraph(n, newId(), revision)).also { p -> p.runs = all.slice(o, o + n); p.style = styles[min(y, styles.lastIndex)]; o += n; if (n > 0 && text[s + o - 1] == '\n') y++ }
        })
        for (k in pieces.size until old.size) removed[old[k].id] = revision
        hintIndex = i; hintStart = s
        if (top > j) top += pieces.size - old.size else if (top > i) { top = min(top, i + max(0, pieces.size - 1)) }
        top = top.coerceIn(0, paragraphs.lastIndex)
        if (pieces.size != old.size || styles.any { it.list != ListKind.NONE } || old.any { it.style.list != ListKind.NONE }) lists++
        var k = i + pieces.size; val last = styles.last(); while (k < paragraphs.size && paragraphs[k].style != last && continues(k)) { paragraphs[k].style = last; paragraphs[k].layout = null; paragraphs[k].rev = revision; k++ }
    }
    /** قراءة نص طويل حرفًا حرفًا من القطعة القابلة للتعديل بطيئة، فتؤخذ منها نسخة أولًا. */
    private fun flat(letters: Int): CharSequence = if (letters > 40_000) text.toString() else text
    private fun cut(a: Int, b: Int, last: Boolean): List<Int> {
        val out = ArrayList<Int>(); var s = a; val t = flat(b - a)
        fun piece(end: Int) { while (end - s > LONG) { val c = breakNear(s + PIECE); out += c - s; s = c }; out += end - s; s = end }
        for (k in a until b) if (t[k] == '\n') piece(k + 1)
        if (last || s < b) piece(b)
        return out
    }
    private fun breakNear(p: Int): Int {
        for (k in p downTo p - 1000) if (text[k - 1] == ' ') return k
        var c = p; while (c > p - 100 && (text[c].isLowSurrogate() || Character.getType(text[c]) == Character.NON_SPACING_MARK.toInt())) c--
        return c
    }
    private fun dirty(a: Int, b: Int) {
        var i = indexAt(min(a, text.length)); while (i < paragraphs.size && startOf(i) <= b) { paragraphs[i].layout = null; i++ }
        version.intValue++
    }

    // ــ التخطيط ــ
    /** بلا تعديل الحروف إلى أقرب بكسل: الكلمة نفسها بكل حجم، وحوافها ومسافاتها كما صُمّم خطها. */
    private val paints = Array(Look.entries.size) { TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG or TextPaint.LINEAR_TEXT_FLAG).apply { hinting = Paint.HINTING_OFF } }
    val paint get() = paints[0]
    internal fun paintOf(l: Look) = paints[l.ordinal]
    var fonts = EditorFonts(null); private set
    /** حجم النص العادي بالبكسل، ويقابل 14 نقطة في المستند. */
    var size = 0f; private set
    var dark = false; private set
    var width = 0; private set
    var height = 0; private set
    var gap = 0; private set
    var padTop = 0; private set
    var padBottom = 0; private set
    /** أول فقرة ظاهرة، وكم مضى منها فوق الشاشة. */
    var top = 0; private set
    var topOffset = 0f; private set

    fun style(face: Typeface?, size: Float, color: Int, gap: Int, padTop: Int, padBottom: Int) = style(EditorFonts(face), size, color, gap, padTop, padBottom)
    fun style(fonts: EditorFonts, size: Float, color: Int, gap: Int, padTop: Int, padBottom: Int, head: Int = color, dark: Boolean = false) {
        if (paint.color != color || paintOf(Look.HEADING).color != head || this.dark != dark) { for (l in Look.entries) paintOf(l).color = if (l == Look.HEADING) head else color; this.dark = dark; version.intValue++ }
        if (this.fonts != fonts || this.size != size || this.gap != gap || this.padTop != padTop || this.padBottom != padBottom) keepPlace {
            this.fonts = fonts; this.size = size; this.gap = gap; this.padTop = padTop; this.padBottom = padBottom
            for (l in Look.entries) paintOf(l).let { it.typeface = fonts.get(null, l != Look.BODY); it.textSize = size * l.size / Look.BODY.size }; forget()
        }
    }
    /** هل كان المؤشر ظاهرًا قبل تغيّر المقاس؟ إن كان فيبقى ظاهرًا بعد الدوران وفتح لوحة المفاتيح، وإلا فلا يتحرك المستند إليه. */
    private var caretShown = false
    fun resize(w: Int, h: Int) {
        if (w == width && h == height) return
        val shrunk = h < height; if (width > 0 && height > 0) caretShown = caretAt(caret)?.let { it.bottom > 0 && it.top < height } ?: false
        if (w != width) keepPlace { width = w; height = h; forget() } else height = h
        if (caretShown || shrunk && wantsFocus) reveal() else scrollBy(0f)
        version.intValue++
    }
    private fun forget() { for (p in paragraphs) { p.layout = null; p.height = 0 } }
    /** عند دوران الشاشة أو تغيير حجم الخط يبقى السطر الأعلى في مكانه. */
    private fun keepPlace(change: () -> Unit) {
        val l = paragraphs[top].layout
        val at = if (l != null && width > 0) startOf(top) + l.getLineStart(l.getLineForVertical((topOffset - inset(top)).toInt().coerceAtLeast(0))) else -1
        change(); version.intValue++
        if (at >= 0 && width > 0) { top = indexAt(at); val n = lay(top); val line = n.layout!!.getLineForOffset(at - startOf(top)); topOffset = if (line == 0) 0f else (inset(top) + n.layout!!.getLineTop(line)).toFloat() }
    }
    /** الفراغ فوق الفقرة: أول المستند، وقبل كل عنوان. */
    internal fun inset(i: Int) = if (i == 0) padTop else if (paragraphs[i].style.look != Look.BODY && !continues(i)) gap else 0
    private fun strong(i: Int): Int {
        val p = paragraphs[i]; if (p.strong != Paragraph.UNKNOWN) return p.strong
        var r = Paragraph.NEUTRAL; var k = startOf(i); val e = k + p.len
        while (k < e) { val c = Character.codePointAt(text, k); k += Character.charCount(c)
            when (Character.getDirectionality(c)) { Character.DIRECTIONALITY_LEFT_TO_RIGHT -> { r = Paragraph.LTR; break }; Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> { r = Paragraph.RTL; break } } }
        p.strong = r; return r
    }
    /** الاتجاه من أول حرف. الفقرة الفارغة أو التي فيها أرقام فقط تتبع ما قبلها. */
    fun isRtl(index: Int): Boolean {
        var i = index; while (i > 0 && continues(i)) i--
        var n = 0; while (true) { when (paragraphs[i].style.direction) { Direction.RTL -> return true; Direction.LTR -> return false; Direction.AUTO -> Unit }; val s = strong(i); if (s != Paragraph.NEUTRAL) return s == Paragraph.RTL; if (i == 0 || ++n > 40) return rtlDefault; i-- }
    }
    fun lay(i: Int): Paragraph {
        val p = paragraphs[i]; val rtl = isRtl(i)
        if (p.layout == null || p.rtl != rtl) {
            val s = startOf(i); val own = SpannableString(text.subSequence(s, endOf(i))); val y = p.style
            p.tints = if (p.runs.plain) emptyList() else dress(own, p.runs, this, y.look)
            p.rtl = rtl; p.indent = min(((y.level + if (y.list == ListKind.NONE) 0 else 1) * step).toInt(), width / 2); p.dx = if (rtl) 0 else p.indent
            val w = max(1, width - p.indent); val plain = build(own, y, w, rtl)
            p.layout = if (y.align == Align.JUSTIFY && plain.lineCount > 1) justify(own, plain, y, w, rtl) else plain; p.face = null; var below = 0
            if (y.line > 0) if (own.isEmpty()) below = paintOf(y.look).fontMetricsInt.let { m -> Math.round((m.descent - m.ascent) * (y.line - 100) / 100f) } else p.layout = spaced(p, y, w, rtl)
            p.rules = if (p.runs.plain) emptyList() else rules(p.layout!!, p.runs)
            p.height = p.layout!!.height + below + if (i < paragraphs.lastIndex && continues(i + 1)) 0 else gap
            laidOut++; if (++kept > 400) trim(i)
        }
        return p
    }
    internal fun shade(i: Ink) = if (dark) i.dark else i.light
    private val area = Path(); private val piece = Path(); private val box = RectF(); private val line = Paint()
    /** مكان جزء من سطر، بحدود على البكسل تمامًا فلا تبهت الحروف عندها. */
    private fun place(l: Layout, a: Int, b: Int, into: Path, first: Boolean = false, last: Boolean = false) {
        l.getSelectionPath(a, b, piece); if (!piece.isRect(box)) { into.addPath(piece); return }
        // نقطة الباء مثلًا قد تخرج عن مكان حرفها إلى المسافة المجاورة
        if (first || last) { val more = l.paint.textSize * .2f; val left = Math.abs(l.getPrimaryHorizontal(a) - box.left) < 1.5f; if (if (left) first else last) box.left -= more; if (if (left) last else first) box.right += more }
        into.addRect(Math.round(box.left).toFloat(), box.top, Math.round(box.right).toFloat(), box.bottom, Path.Direction.CW)
    }
    /** يرسم نص الفقرة في مكانها: الحروف، ثم ألوان أجزاء الكلمات، ثم الخطوط التي تحت الكلام. الشاشة وكل معاينة ترسم من هنا وحده. */
    fun drawText(c: Canvas, p: Paragraph) {
        val l = p.layout ?: return
        if (p.tints.isEmpty()) l.draw(c) else {
            area.rewind(); for (t in p.tints) place(l, t.from, t.to, area, t.first, t.last); c.save(); c.clipOutPath(area); l.draw(c); c.restore(); val was = l.paint.color
            for (k in p.tints.map { it.ink }.distinct()) { area.rewind(); for (t in p.tints) if (t.ink == k) place(l, t.from, t.to, area, t.first, t.last); c.save(); c.clipPath(area); l.paint.color = shade(k); l.draw(c); c.restore() }
            l.paint.color = was
        }
        for (r in p.rules) { line.color = r.ink?.let(::shade) ?: l.paint.color; area.rewind(); place(l, r.from, r.to, area); val low = r.y + r.thick - l.getLineBottom(r.line); if (low > 0) area.offset(0f, low); c.save(); c.clipPath(area); c.drawRect(-l.width.toFloat(), r.y, 2f * l.width, r.y + r.thick, line); c.restore() }
    }
    private fun build(t: CharSequence, y: ParaStyle, w: Int, rtl: Boolean): StaticLayout {
        val a = when (y.align) { Align.CENTER -> Layout.Alignment.ALIGN_CENTER; Align.RIGHT -> if (rtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE; Align.LEFT -> if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL; else -> Layout.Alignment.ALIGN_NORMAL }
        return StaticLayout.Builder.obtain(t, 0, t.length, paintOf(y.look), w).setAlignment(a).setIncludePad(true)
            .setUseLineSpacingFromFallbacks(true).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).build()
    }
    /** ضبط السطور: يوزَّع الفراغ الباقي على مسافات السطر. إن اختلف تقسيم السطور لأي سبب بقيت الفقرة من غير ضبط. */
    private fun justify(own: SpannableString, l: StaticLayout, y: ParaStyle, w: Int, rtl: Boolean): StaticLayout {
        val t = SpannableString(own); var any = false
        for (k in 0 until l.lineCount - 1) {
            val a = l.getLineStart(k); val b = l.getLineVisibleEnd(k); var gaps = 0; for (c in a until b) if (t[c] == ' ' || t[c] == '\u00A0') gaps++ else if (t[c] == '\t') { gaps = 0; break }
            val room = w - l.getLineMax(k) - .75f; if (gaps > 0 && room > 0) { t.setSpan(WordGap(room / gaps), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); any = true }
        }
        if (!any) return l
        val n = build(t, y, w, rtl); if (n.lineCount != l.lineCount) return l
        for (k in 0 until l.lineCount) if (n.getLineStart(k) != l.getLineStart(k)) return l
        return n
    }
    /**
     * تباعد محدد: المسافة بين كل سطرين واحدة، وتُحسب من الخط الذي يغطي أكثر حروف الفقرة، ولو كان في سطر منها خط أطول أو كلمة أكبر.
     * لا يتسع سطر عن ذلك إلا إذا كان رسم حروفه نفسه سيلمس السطر المجاور. الزيادة تحت السطر، فلا يتحرك أول المستند.
     */
    private fun spaced(p: Paragraph, y: ParaStyle, w: Int, rtl: Boolean): StaticLayout {
        val l = p.layout!!; val t = SpannableString(l.text); val natural = LineSizes(); t.setSpan(natural, 0, t.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        build(t, y, w, rtl); t.removeSpan(natural); val n = l.lineCount; if (natural.at.size != n) return l
        val up = IntArray(n); val down = IntArray(n)
        for (k in 0 until n) { val m = natural.at[l.getLineStart(k)] ?: return l; up[k] = m[0]; down[k] = m[1] }
        val same = up.all { it == up[0] } && down.all { it == down[0] }; val base = if (same) null else most(t, y, rtl); val a = base?.get(0) ?: up[0]; val b = base?.get(1) ?: down[0]; val tall = Math.round((a + b) * y.line / 100f); val d = tall - a
        val top = IntArray(n) { a }; val low = IntArray(n) { d }; val air = max(1, Math.round(size * .04f)); val ink = arrayOfNulls<IntArray>(n); fun drawn(k: Int) = ink[k] ?: ink(l, t, k).also { ink[k] = it }
        top[0] = max(a, up[0]); low[n - 1] = max(d, down[n - 1])
        for (k in 1 until n) if (down[k - 1] > d || up[k] > a) { val under = drawn(k - 1)[1]; val over = drawn(k)[0]; val apart = max(tall, under + over + air); val free = apart - under - over; low[k - 1] = under + free / 2; top[k] = apart - low[k - 1] }
        val starts = HashMap<Int, Int>(); for (k in 0 until n) starts[l.getLineStart(k)] = k
        t.setSpan(LineFit(starts, top, low, tall - a - b), 0, t.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE); val out = build(t, y, w, rtl)
        if (out.lineCount != n) return l; for (k in 0 until n) if (out.getLineStart(k) != l.getLineStart(k)) return l
        p.face = IntArray(2 * n) { val k = it / 2; if (it % 2 == 0) l.getLineBaseline(k) - l.getLineTop(k) else l.getLineBottom(k) - l.getLineBaseline(k) }; return out
    }
    /** ارتفاع سطر كُتب كله بالخط والحجم اللذين كُتبت بهما أكثر حروف الفقرة. */
    private fun most(t: SpannableString, y: ParaStyle, rtl: Boolean): IntArray? {
        class Part(var letters: Int, var from: Int, var to: Int); val parts = HashMap<Pair<Any?, Float>, Part>(); var a = 0; val q = TextPaint(); val metric = android.text.style.MetricAffectingSpan::class.java
        while (a < t.length) { val z = t.nextSpanTransition(a, t.length, metric); q.set(paintOf(y.look)); for (s in t.getSpans(a, z, metric)) s.updateMeasureState(q); val n = (a until z).count { !t[it].isWhitespace() }; val p = parts.getOrPut(q.typeface to q.textSize) { Part(0, a, a) }; p.letters += n; if (z - a > p.to - p.from) { p.from = a; p.to = z }; a = z }
        val p = parts.values.maxByOrNull { it.letters } ?: return null; val one = SpannableString(t.subSequence(p.from, min(p.to, p.from + 200))); val sizes = LineSizes(); one.setSpan(sizes, 0, one.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE); build(one, y, 1_000_000, rtl); return sizes.at[0]
    }
    /** كم يعلو رسم حروف السطر وكم ينزل، من خطوطها كما تُرسم. */
    private fun ink(l: Layout, t: Spanned, k: Int): IntArray {
        var over = 0; var under = 0; val e = l.getLineVisibleEnd(k); var a = l.getLineStart(k); val r = android.graphics.Rect(); val q = TextPaint()
        while (a < e) { val z = t.nextSpanTransition(a, e, android.text.style.MetricAffectingSpan::class.java); q.set(l.paint); for (s in t.getSpans(a, z, android.text.style.MetricAffectingSpan::class.java)) s.updateMeasureState(q); q.getTextBounds(t, a, z, r); over = max(over, -r.top); under = max(under, r.bottom); a = z }
        return intArrayOf(over, under)
    }
    /** خطوة المسافة البادئة. */
    internal val step get() = size * 1.5f
    /** يتغيّر كلما تغيّر عدد الفقرات أو قوائمها، فتُعاد أرقام القوائم. */
    private var lists = 0
    /** علامة القائمة أمام الفقرة، أو null. */
    fun marker(i: Int): String? {
        val p = paragraphs[i]; val y = p.style; if (y.list == ListKind.NONE || continues(i)) return null
        if (y.list == ListKind.BULLET) return Markers.bullet(y.level)
        if (p.numbered != lists) {
            var a = i; while (a > 0 && paragraphs[a - 1].style.list != ListKind.NONE) a--
            val c = Markers.Counter(); var k = a; while (k < paragraphs.size && paragraphs[k].style.list != ListKind.NONE) { if (!continues(k)) paragraphs[k].number = c.next(paragraphs[k].style); paragraphs[k].numbered = lists; k++ }
        }
        return Markers.number(p.number, y.level, p.rtl)
    }
    private var kept = 0
    /** ما بعد عن الشاشة يُنسى تخطيطه، فلا تكبر الذاكرة مع طول المستند. */
    private fun trim(near: Int) { kept = 0; for (k in paragraphs.indices) if (paragraphs[k].layout != null) { if (k in near - 60..near + 60 || k in top - 60..top + 60) kept++ else paragraphs[k].layout = null } }
    private fun tall(i: Int) = lay(i).height + inset(i)

    /** يحرّك المستند، ويعيد ما تحرّك فعلًا. */
    fun scrollBy(dy: Float): Float {
        if (width <= 0 || height <= 0) return 0f
        var moved = dy; topOffset += dy
        while (topOffset < 0 && top > 0) { top--; topOffset += tall(top) }
        if (topOffset < 0) { moved -= topOffset; topOffset = 0f }
        while (top < paragraphs.lastIndex && topOffset >= tall(top)) { topOffset -= tall(top); top++ }
        var below = -topOffset + padBottom; var i = top
        while (i < paragraphs.size && below < height) below += tall(i++)
        if (below < height) {
            var back = height - below
            moved -= back; topOffset -= back
            while (topOffset < 0 && top > 0) { top--; topOffset += tall(top) }
            if (topOffset < 0) { moved -= topOffset; topOffset = 0f }
        }
        if (moved != 0f) version.intValue++
        return moved
    }
    /** مكان التمرير من 0 إلى 1، بالحروف لا بالارتفاع حتى لا يُحسب المستند كله. */
    val progress: Float get() {
        if (text.isEmpty() || width == 0) return 0f
        val p = lay(top); return ((startOf(top) + p.len * (topOffset / max(1, tall(top)))) / text.length).coerceIn(0f, 1f)
    }
    val fits: Boolean get() { if (top > 0 || topOffset > 0) return false; var y = 0; for (i in paragraphs.indices) { y += tall(i); if (y > height) return false }; return true }
    /** بداية الفقرة على الشاشة، أو null إذا كانت بعيدة عنها. */
    fun screenTop(i: Int): Float? {
        if (width <= 0) return null
        var y = -topOffset
        if (i < top) { var k = top; while (k > i) { k--; y -= tall(k); if (y < -4f * height) return null }; return y + inset(i) }
        var k = top; while (k < i) { y += tall(k); k++; if (y > 5f * height) return null }
        return y + inset(i)
    }

    // ــ المؤشر والتحديد ــ
    val selectionStart get() = min(anchor, caret).coerceAtLeast(0)
    val selectionEnd get() = max(anchor, caret).coerceAtLeast(0)
    val anchor get() = Selection.getSelectionStart(text)
    val caret get() = Selection.getSelectionEnd(text)
    val hasSelection get() = selectionEnd > selectionStart

    class Caret(val x: Float, val top: Float, val bottom: Float)
    /** مكان المؤشر على الشاشة. */
    fun caretAt(offset: Int): Caret? {
        val i = indexAt(offset); val y = screenTop(i) ?: return null; val l = lay(i).layout!!; val o = (offset - startOf(i)).coerceIn(0, l.text.length); val n = l.getLineForOffset(o)
        var a = l.getLineTop(n); var b = l.getLineBottom(n); paragraphs[i].face?.let { f -> val base = l.getLineBaseline(n); a = max(a, base - f[2 * n]); b = min(b, base + f[2 * n + 1]) }
        return Caret((l.getPrimaryHorizontal(o) + paragraphs[i].dx).coerceIn(0f, width.toFloat()), y + a, y + b)
    }
    fun offsetAt(x: Float, y: Float): Int {
        var i = top; var t = -topOffset
        if (y < t) { while (i > 0 && y < t) { i--; t -= tall(i) } } else while (i < paragraphs.lastIndex && y >= t + tall(i)) { t += tall(i); i++ }
        val l = lay(i).layout!!; val line = l.getLineForVertical((y - t - inset(i)).toInt().coerceAtLeast(0))
        return startOf(i) + l.getOffsetForHorizontal(line, x - paragraphs[i].dx).coerceIn(0, l.text.length)
    }
    /** يحدّد، ويخبر لوحة المفاتيح، ويُظهر المؤشر إن طُلب. */
    fun select(from: Int, to: Int = from, show: Boolean = true) {
        history.seal(); Selection.setSelection(text, whole(from), whole(to))
        if (show) reveal(); version.intValue++; tellKeyboard?.invoke()
    }
    /** مكان لا يقطع رمزًا تعبيريًا نصفين. */
    internal fun whole(at: Int): Int { val o = at.coerceIn(0, text.length); return if (o in 1 until text.length && text[o].isLowSurrogate() && text[o - 1].isHighSurrogate()) o - 1 else o }
    fun selectAll() = select(0, text.length, show = false)
    fun wordAt(offset: Int): IntRange? {
        val i = indexAt(offset); val s = startOf(i); val e = endOf(i); if (e == s) return null
        val o = (offset - s).coerceIn(0, e - s); val from = max(0, o - 400); val part = text.substring(s + from, min(e, s + o + 400))
        val b = BreakIterator.getWordInstance(); b.setText(part); val at = min(o - from, part.length)
        for (k in intArrayOf(at, at - 1)) { if (k < 0 || k >= part.length) continue
            val z = b.following(k); val a = b.previous(); if (a >= 0 && z > a && part.substring(a, z).any { it.isLetterOrDigit() || it.isSurrogate() }) return s + from + a until s + from + z }
        return null
    }
    /** يمرّر حتى يظهر المؤشر، بأقل حركة. */
    fun reveal(offset: Int = caret) {
        if (width <= 0 || height <= 0) return
        val i = indexAt(offset); val margin = min(height / 6f, paint.textSize)
        var y = screenTop(i)
        if (y == null) { top = i; topOffset = 0f; val l = lay(i).layout!!; scrollBy(l.getLineTop(l.getLineForOffset((offset - startOf(i)).coerceIn(0, l.text.length))) - height / 3f); y = screenTop(i) ?: return }
        val l = lay(i).layout!!; val n = l.getLineForOffset((offset - startOf(i)).coerceIn(0, l.text.length)); val a = y + l.getLineTop(n); val b = y + l.getLineBottom(n)
        if (a < margin) scrollBy(a - margin) else if (b > height - margin) scrollBy(b - height + margin)
    }

    // ــ التعديل ــ
    internal fun endComposing() { BaseInputConnection.removeComposingSpans(text) }
    /** يضع النص مكان التحديد، والمؤشر بعده. */
    fun insert(s: CharSequence, typed: Boolean = false) = apart(typed) {
        endComposing(); val a = selectionStart; val tail = text.length - selectionEnd
        text.replace(a, selectionEnd, s.toString()); moveTo(text.length - tail)
    }
    /** لأدوات الوصول التي تستبدل النص الظاهر دفعة واحدة. */
    fun replaceRange(a: Int, b: Int, s: CharSequence) = apart(false) { endComposing(); val tail = text.length - b; text.replace(a, b, s.toString()); select(text.length - tail) }
    fun delete(a: Int, b: Int, typed: Boolean = false) { if (b > a) apart(typed) { endComposing(); text.delete(a, b); moveTo(a) } }
    /** نص منسّق مكان التحديد. */
    fun insert(r: Rich) {
        if (Clean.needed(r.text)) return insert(r.text)
        incoming = r; try { insert(r.text) } finally { incoming = null }
    }
    private inline fun apart(typed: Boolean, f: () -> Unit) { val was = typing; typing = typed; if (!typed) history.seal(); try { f() } finally { typing = was; if (!typed) history.seal() } }
    /** المؤشر يتبع الكتابة: لا تنقطع به خطوة التراجع. */
    private fun moveTo(at: Int) { Selection.setSelection(text, at); reveal(); version.intValue++; tellKeyboard?.invoke() }
    /** زر الحذف: التشكيل يُحذف وحده، والرمز التعبيري المركّب يُحذف كاملًا. */
    fun backspace() { if (hasSelection) delete(selectionStart, selectionEnd) else if (!unstyle() && caret > 0) delete(before(caret), caret, true) }
    fun forwardDelete() { if (hasSelection) delete(selectionStart, selectionEnd) else if (caret < text.length) delete(caret, next(caret), true) }
    /** سطر جديد. بند القائمة الفارغ ينهي القائمة بدل أن يضيف بندًا فارغًا آخر. */
    fun enter() {
        val i = first(indexAt(caret)); val y = paragraphs[i].style
        if (!hasSelection && y.list != ListKind.NONE && endOf(i) == startOf(i)) { paragraph { if (it.level > 0) it.copy(level = it.level - 1) else it.copy(list = ListKind.NONE) }; restartKeyboard?.invoke() } else insert("\n", true)
    }
    /** الحذف في أول الفقرة يزيل علامة القائمة، ثم المسافة البادئة، وبعدها يضم الفقرة إلى ما قبلها. */
    internal fun unstyle(): Boolean {
        val i = indexAt(caret); if (hasSelection || caret != startOf(i) || continues(i)) return false; val y = paragraphs[i].style
        val n = if (y.list != ListKind.NONE) y.copy(list = ListKind.NONE) else if (y.level > 0) y.copy(level = y.level - 1) else if (y.look != Look.BODY && endOf(i) == startOf(i)) y.copy(look = Look.BODY) else return false
        paragraph { n }; restartKeyboard?.invoke(); return true
    }

    // ــ التنسيق ــ
    /** تنسيق اختاره المستخدم والمؤشر واقف: يأخذه ما يُكتب بعده في المكان نفسه. */
    private var pending: Fmt? = null; private var pendingAt = -1
    private fun typingFmt(): Fmt { val at = caret; if (pending != null && pendingAt == at) return pending!!; return before(at, 0).near }
    private var seen: Current? = null; private var seenAt = LongArray(3); private var seenFmt: Fmt? = null
    /** يُقرأ مع كل إطار، فلا يُحسب إلا إذا تغيّر النص أو التحديد. */
    fun current(): Current {
        val p = if (pendingAt == caret) pending else null; seen?.let { if (seenAt[0] == revision && seenAt[1] == anchor.toLong() && seenAt[2] == caret.toLong() && seenFmt == p) return it }
        return count().also { seen = it; seenAt = longArrayOf(revision, anchor.toLong(), caret.toLong()); seenFmt = p }
    }
    /** خطوط الملفات المضافة التي يستعملها المستند، لنعرف ما غاب ملفه. */
    fun ownFaces(): Set<ly.emad.matn.model.Face> { val out = LinkedHashSet<ly.emad.matn.model.Face>(); for (p in paragraphs) if (!p.runs.plain) for (i in 0 until p.runs.count) { val f = p.runs.fmtOf(i); f.face?.let { if (it.own) out += it }; f.latin?.let { if (it.own) out += it } }; return out }
    private fun count(): Current {
        val a = selectionStart; val b = selectionEnd
        if (a == b) { val i = indexAt(a); val f = typingFmt(); val y = paragraphs[i].style
            return Current(f, f.bold || y.look != Look.BODY, f.italic, f.underline, true, true, true, true, if (f.size > 0) f.size else y.look.size, y, true, true, true, true, y.look != Look.BODY, isRtl(i), canIndent = ParaStyle.MAX_LEVEL > y.level, canOutdent = y.level > 0) }
        var f: Fmt? = null; var y: ParaStyle? = null; var size = 0; var bold = true; var italic = true; var under = true; var ink = true; var mark = true; var face = true; var latin = true; var sameSize = true
        var look = true; var align = true; var list = true; var dir = true; var heads = true; var line = true; var more = false; var less = false
        val from = indexAt(a); var i = from; var s = startOf(i)
        while (i < paragraphs.size && s < b) {
            val p = paragraphs[i]; val q = p.style; val y0 = y ?: q.also { y = it }
            look = look && q.look == y0.look; align = align && q.align == y0.align; list = list && q.list == y0.list; dir = dir && q.direction == y0.direction; line = line && q.line == y0.line; heads = heads && q.look != Look.BODY; more = more || q.level < ParaStyle.MAX_LEVEL; less = less || q.level > 0
            val lo = max(a, s) - s; val end = if (s + p.len > 0 && p.len > 0 && text[s + p.len - 1] == '\n') p.len - 1 else p.len; val hi = min(b - s, end)
            if (hi > lo) p.runs.forEach { u, v, x -> if (min(v, hi) > max(u, lo)) {
                val z = if (x.size > 0) x.size else q.look.size; val f0 = f ?: x.also { f = it; size = z }
                bold = bold && (x.bold || q.look != Look.BODY); italic = italic && x.italic; under = under && x.underline; ink = ink && x.ink == f0.ink; mark = mark && x.mark == f0.mark; face = face && x.face == f0.face; latin = latin && x.latin == f0.latin; sameSize = sameSize && z == size
            } }
            s += p.len; i++
        }
        val g = f ?: Fmt.PLAIN; val any = f != null
        return Current(g, bold && any, italic && any, under && any, ink, mark, face, sameSize, if (size > 0) size else y!!.look.size, y!!, look, align, list, dir, heads, isRtl(from), more, less, latin, line)
    }
    /** يغيّر تنسيق المحدد، أو تنسيق ما سيُكتب عند المؤشر. */
    fun format(f: (Fmt) -> Fmt) {
        if (!hasSelection) { pending = f(typingFmt()); pendingAt = caret; version.intValue++; return }
        val a = selectionStart; val o = runsOf(a, selectionEnd); val n = o.map(0, o.length, f); if (n != o) commit(Edit.Look(a, o, n, null, null))
    }
    fun bold(on: Boolean) = format { it.copy(bold = on) }
    fun italic(on: Boolean) = format { it.copy(italic = on) }
    fun underline(on: Boolean) = format { it.copy(underline = on) }
    /** يعيد الحروف والفقرات المحددة إلى النص العادي. */
    fun clearFormat() { val sel = hasSelection; history.group { if (sel) format { Fmt.PLAIN } else { pending = Fmt.PLAIN; pendingAt = caret }; paragraph { ParaStyle(direction = it.direction) } } }
    /** يغيّر نمط كل فقرة يلمسها التحديد. */
    fun paragraph(f: (ParaStyle) -> ParaStyle) {
        val i = first(indexAt(selectionStart)); val a = startOf(i); var b = selectionEnd
        if (b > a && hasSelection && text[b - 1] == '\n') b--
        val o = stylesOf(a, b); val n = o.map(f); if (n == o) return
        // العنوان له غمقه وحجمه، فما كان على حروفه منهما يُزال
        var from = a; var runs: Runs? = null; var now: Runs? = null
        if (o.indices.any { n[it].look != o[it].look && n[it].look != Look.BODY }) {
            var z = indexAt(b); while (z < paragraphs.lastIndex && continues(z + 1)) z++
            val r = runsOf(a, startOf(z) + paragraphs[z].len); var x = r; var k = 0; from = a; for (q in i..z) { if (q > i && !continues(q)) k++; val s = startOf(q) - a; if (n[k].look != o[k].look && n[k].look != Look.BODY) x = x.map(s, s + paragraphs[q].len) { it.copy(bold = false, size = 0) } }
            if (x != r) { runs = r; now = x }
        }
        commit(Edit.Look(from, runs, now, o, n))
    }
    /** القائمة نفسها مرة ثانية تزيلها. */
    fun list(kind: ListKind) { val on = current().let { it.sameList && it.style.list == kind }; paragraph { it.copy(list = if (on) ListKind.NONE else kind) } }
    fun indent(by: Int) = paragraph { it.copy(level = (it.level + by).coerceIn(0, ParaStyle.MAX_LEVEL)) }
    /** «يمين» في فقرة عربية هو مكانها الطبيعي، فيُحفظ كذلك وتتبع الفقرة اتجاهها إن تغيّر. */
    fun align(to: Align) { val rtl = current().rtl; val a = if (to == Align.RIGHT && rtl || to == Align.LEFT && !rtl) Align.START else to; paragraph { it.copy(align = a) } }

    private fun commit(e: Edit.Look) { endComposing(); history.record(e, false, anchor, caret, SystemClock.uptimeMillis(), clock()); history.seal(); look(e, true); if (!bulk) onEdit?.invoke() }
    private fun look(e: Edit.Look, forward: Boolean) = keepPlace {
        revision++; (if (forward) e.newStyles else e.oldStyles)?.let { putStyles(e.at, it) }; (if (forward) e.newRuns else e.oldRuns)?.let { putRuns(e.at, it) }
    }
    private fun putStyles(at: Int, l: List<ParaStyle>) {
        var i = first(indexAt(at)); lists++
        for (y in l) do { val p = paragraphs[i]; if (p.style != y) { p.style = y; p.layout = null; p.rev = revision }; i++ } while (i < paragraphs.size && continues(i))
    }
    private fun putRuns(at: Int, r: Runs) {
        var i = indexAt(at); var o = at; var k = 0
        while (k < r.length) { val p = paragraphs[i]; val s = startOf(i); val n = min(p.len - (o - s), r.length - k); val x = p.runs.replace(o - s, o - s + n, r.slice(k, k + n)); if (x != p.runs) { p.runs = x; p.layout = null; p.rev = revision }; k += n; o += n; i++ }
    }

    // ــ التراجع والإعادة ــ
    private val history = History()
    internal fun seal() = history.seal()
    val canUndo get() = history.canUndo; val canRedo get() = history.canRedo
    /** وقت الساعة، لسجل التغييرات. */
    var clock: () -> Long = System::currentTimeMillis
    fun undo(): Boolean { val s = history.undo() ?: return false; if (!run(s, false)) return false; land(s, s.forward.first(), false); return true }
    fun redo(): Boolean { val s = history.redo() ?: return false; if (!run(s, true)) return false; land(s, s.forward.last(), true); return true }
    /** خطوة كاملة أو لا شيء: إن لم يكن النص كما تركته الخطوة رُدّ ما تغيّر منها، ونُسيت الخطوات كلها بدل أن تُفسد المستند. */
    private fun run(s: History.Step, forward: Boolean): Boolean {
        endComposing(); val l = if (forward) s.forward else s.backward
        val ok = together { var ok = true; for ((k, e) in l.withIndex()) if (fits(e, forward)) step(e, forward) else { for (j in k - 1 downTo 0) step(l[j], !forward); ok = false; break }; ok }
        if (ok) history.mark(s, !forward, clock()) else history.forget(); onEdit?.invoke(); return ok
    }
    private fun fits(e: Edit, forward: Boolean): Boolean { when (e) {
        is Edit.Text -> { val o = if (forward) e.old else e.new; if (e.at < 0 || e.at + o.length > text.length) return false; for (i in o.indices) if (!Replay.same(text[e.at + i], o[i])) return false; return true }
        is Edit.Look -> { val n = (if (forward) e.newRuns else e.oldRuns)?.length ?: 0; if (e.at < 0 || e.at + n > text.length) return false; val y = (if (forward) e.newStyles else e.oldStyles) ?: return true; var i = first(indexAt(e.at)); var k = 0; while (i < paragraphs.size && k < y.size) { if (!continues(i)) k++; i++ }; return k == y.size }
    } }
    private var bulk = false
    /** تعديلات كثيرة يُخبر بها مرة واحدة. */
    private inline fun <T> together(f: () -> T): T { val was = bulk; bulk = true; try { return f() } finally { bulk = was } }

    // ــ سجل التغييرات ــ
    /** آخر رقم في السجل المحفوظ. يُستدعى قبل أي كتابة. */
    fun trailFrom(last: Long) = history.after(last)
    /** خطوات فتح سابق، ليعمل التراجع بعد إغلاق المستند. */
    fun remember(l: List<TrailEntry>) { val (done, undone) = History.rebuild(l); history.older(done, undone); version.intValue++ }
    /** يعيد المستند إلى ما كان عليه بعد الصف [seq]. خطوة واحدة تُسجَّل ويمكن التراجع عنها. */
    fun restore(to: Replay, seq: Long): Boolean {
        val t = to.text.toString(); val now = text.toString(); val m = min(t.length, now.length)
        var p = 0; while (p < m && t[p] == now[p]) p++; var q = 0; while (q < m - p && t[t.length - 1 - q] == now[now.length - 1 - q]) q++
        if (p > 0 && t[p - 1].isHighSurrogate()) p--; if (q > 0 && t[t.length - q].isLowSurrogate()) q--
        endComposing(); showFound(null); val before = revision
        together { history.group(TrailKind.RESTORE, seq) {
            if (p + q < max(t.length, now.length)) { val from = to.text.let { x -> var n = 0; for (i in 0 until p) if (x[i] == '\n') n++; n }; val s = t.substring(p, t.length - q)
                put(Edit.Text(p, now.substring(p, now.length - q), s, runsOf(p, now.length - q), to.runs.slice(p, t.length - q), stylesOf(p, now.length - q), to.styles.subList(from, from + s.count { it == '\n' } + 1).toList())) }
            val r = runsOf(0, text.length); val y = stylesOf(0, text.length); if (r != to.runs || y != to.styles) commit(Edit.Look(0, r.takeIf { it != to.runs }, to.runs.takeIf { it != r }, y.takeIf { it != to.styles }, ArrayList(to.styles).takeIf { it != y }))
        } }
        if (revision == before) return false
        pending = null; pendingAt = -1; onEdit?.invoke(); select(min(p, text.length)); restartKeyboard?.invoke(); return true
    }
    private fun put(e: Edit.Text) { forced = e; try { text.replace(e.at, e.at + e.old.length, e.new) } finally { forced = null }; history.record(e, false, anchor, caret, SystemClock.uptimeMillis(), clock()) }

    // ــ الاستبدال ــ
    /**
     * يضع [with] مكان ما في [f]، كله أو النتيجة [only] وحدها. الكلمة الجديدة تأخذ تنسيق التي قبلها، وكل ذلك خطوة تراجع واحدة.
     * يعيد كم كلمة تغيّرت، أو -1 إن كان المستند سيتجاوز حدّه، ولا يتغيّر شيء حينئذ.
     */
    fun replace(f: Finder.Found, with: String, query: String, only: Int = -1): Int {
        val w = Clean.text(with.replace('\n', ' ')).toString(); val at = (if (only >= 0) listOf(only) else f.at.indices.toList()).filter { f.end[it] <= text.length && !same(f.at[it], f.end[it], w) }; if (at.isEmpty()) return 0
        if (text.length + at.sumOf { w.length.toLong() - (f.end[it] - f.at[it]) } > limit) return -1
        endComposing(); showFound(null)
        fun runs(o: Runs, a: Int, z: Int) = Rules.runs(text.substring(a, z), o, w, o.at(0), null)
        together { history.group(TrailKind.REPLACE, 0, "${at.size}\n${brief(query)}\n${brief(w)}") {
            if (at.size <= SEPARATE) for (k in at.asReversed()) { val a = f.at[k]; val z = f.end[k]; val o = runsOf(a, z); val y = stylesOf(a, z); put(Edit.Text(a, text.substring(a, z), w, o, runs(o, a, z), y, listOf(y[0]))) }
            else { // كلمات كثيرة جدًا: تعديل واحد من أولها إلى آخرها
                val a = f.at[at[0]]; val z = f.end[at.last()]; val b = StringBuilder(); val r = Runs.Builder(); var o = a; val t = text.toString(); val all = runsOf(a, z)
                for (k in at) { b.append(t, o, f.at[k]).append(w); r.add(all.slice(o - a, f.at[k] - a)); r.add(runs(all.slice(f.at[k] - a, f.end[k] - a), f.at[k], f.end[k])); o = f.end[k] }
                val y = stylesOf(a, z); put(Edit.Text(a, t.substring(a, z), b.toString(), all, r.build(), y, y)) }
        } }
        pending = null; pendingAt = -1; onEdit?.invoke(); version.intValue++; tellKeyboard?.invoke(); restartKeyboard?.invoke(); return at.size
    }
    private fun brief(s: String) = s.replace('\n', ' ').let { if (it.length > 50) it.take(49).trimEnd { c -> c.isHighSurrogate() } + "…" else it }
    private fun same(a: Int, z: Int, w: String): Boolean { if (z - a != w.length) return false; for (i in w.indices) if (text[a + i] != w[i]) return false; return true }

    // ــ نسخ التنسيق ــ
    /** تنسيق أول حرف محدد، أو الكلمة التي عند المؤشر، كما يظهر: العنوان يعطي غمقه وحجمه. */
    fun formatHere(): Fmt { val at = if (hasSelection) selectionStart else wordAt(caret)?.first ?: caret; val f = if (hasSelection || at < caret) fmtAt(at) else typingFmt(); val l = paragraphs[indexAt(at)].style.look; return f.copy(bold = f.bold || l != Look.BODY, size = if (f.size > 0) f.size else l.size) }
    /** يضع التنسيق على المحدد أو على الكلمة التي عند المؤشر. false إن لم تكن هناك كلمة. */
    fun paint(f: Fmt): Boolean {
        var a = selectionStart; var b = selectionEnd; if (a == b) { val w = wordAt(caret) ?: return false; a = w.first; b = w.last + 1 }
        val o = runsOf(a, b); var n = o; var i = indexAt(a)
        while (i < paragraphs.size && startOf(i) < b) { val s = startOf(i); val l = paragraphs[i].style.look; val lo = max(a, s) - a; val hi = min(b, s + paragraphs[i].len) - a; if (hi > lo) n = n.map(lo, hi) { f.copy(bold = f.bold && l == Look.BODY, size = if (f.size == l.size) 0 else f.size) }; i++ }
        if (n != o) commit(Edit.Look(a, o, n, null, null)); return true
    }

    private fun step(e: Edit, forward: Boolean) { when (e) {
        is Edit.Look -> look(e, forward)
        is Edit.Text -> { val x = if (forward) e else Edit.Text(e.at, e.new, e.old, e.newRuns, e.oldRuns, e.newStyles, e.oldStyles); forced = x; try { text.replace(x.at, x.at + x.old.length, x.new) } finally { forced = null } }
    } }
    /** بعد التراجع يظهر مكان التغيير، والتحديد يعود إن كان التغيير تنسيقًا. */
    private fun land(s: History.Step, e: Edit, forward: Boolean) {
        pending = null; pendingAt = -1
        if (e is Edit.Text) select(e.at + if (forward) e.new.length else e.old.length) else select(s.from, s.to)
        restartKeyboard?.invoke()
    }

    // ــ البحث داخل المستند ــ
    /** ما وجده البحث، وأيها الحالي. يُمسح مع أي تعديل لأن الأماكن تتغيّر. */
    var found: Finder.Found? = null; private set
    var foundAt = -1; private set
    fun markFound(f: Finder.Found?, at: Int = -1) { found = f; foundAt = at; version.intValue++ }
    fun showFound(f: Finder.Found?, at: Int = -1) { found = f; foundAt = at; if (f != null && at in 0 until f.size) reveal(f.at[at]); version.intValue++ }

    // ــ ما يُنسخ ــ
    fun selected(): Rich {
        val a = selectionStart; val b = selectionEnd; val t = text.substring(a, b); val y = stylesOf(a, b)
        // جزء من سطر واحد يُنسخ بتنسيق حروفه، من غير نمط فقرته
        val whole = '\n' in t || startOf(first(indexAt(a))) == a && (b == text.length || text[b] == '\n')
        return Rich(t, runsOf(a, b), if (whole) y else listOf(ParaStyle.PLAIN))
    }
    /** المستند كله نصًا عاديًا، وعلامات القوائم مكتوبة فيه. */
    fun plainText(): String { if (paragraphs.all { it.style.list == ListKind.NONE }) return text.toString(); val c = Markers.Counter(); val out = StringBuilder(text.length + 200); for (i in paragraphs.indices) { val s = startOf(i); val y = paragraphs[i].style; if (!continues(i)) out.append(Rich.lead(y, c.next(y), isRtl(i))); out.append(text, s, s + paragraphs[i].len) }; return out.toString() }
    fun rtlOf(a: Int): (Int) -> Boolean { val from = first(indexAt(a)); val dirs = HashMap<Int, Boolean>(); var i = from; var n = 0; val b = selectionEnd; while (i < paragraphs.size && startOf(i) <= b) { if (i == from || !continues(i)) dirs[n++] = isRtl(i); i++ }; return { dirs[it] ?: true } }
    internal fun before(at: Int): Int {
        val from = max(0, at - 64); val part = text.substring(from, at)
        val b = BreakIterator.getCharacterInstance(); b.setText(part); val c = b.preceding(part.length).coerceAtLeast(0); val cluster = part.substring(c)
        val picture = cluster.any { it == '\u200D' || it == '\uFE0F' || it == '\u20E3' } || cluster.codePoints().anyMatch { it >= 0x1F000 }
        return if (picture) from + c else at - Character.charCount(Character.codePointBefore(text, at))
    }
    internal fun next(at: Int): Int { val part = text.substring(at, min(text.length, at + 64)); val b = BreakIterator.getCharacterInstance(); b.setText(part); return at + b.following(0).let { if (it <= 0) part.length else it } }
    internal fun wordEdge(at: Int, forward: Boolean): Int {
        val from = max(0, at - 400); val part = text.substring(from, min(text.length, at + 400)); val b = BreakIterator.getWordInstance(); b.setText(part); var k = at - from
        while (true) { val n = if (forward) b.following(k) else b.preceding(k); if (n == BreakIterator.DONE) return if (forward) from + part.length else from
            if (part.substring(min(k, n), max(k, n)).any { it.isLetterOrDigit() }) return from + n; k = n; if (k <= 0 && !forward || k >= part.length && forward) return from + k }
    }

    // ــ الحفظ ــ
    class Counts(val words: Int, val chars: Int)
    fun counts(): Counts {
        var w = 0; var c = 0; var s = 0; val t = flat(paragraphs.sumOf { if (it.words < 0) it.len else 0 })
        for (p in paragraphs) { if (p.words < 0) { p.words = Counter.words(t, s, s + p.len); p.chars = Counter.chars(t, s, s + p.len) }; w += p.words; c += p.chars; s += p.len }
        return Counts(w, c)
    }
    /** ما تغيّر بعد التعديل رقم [since]. يبقى كل شيء كما هو إذا فشل الحفظ، ويُطلب مرة أخرى بالرقم نفسه. */
    fun changes(docId: Long, since: Long, create: Boolean): DocumentChange {
        val pos = LongArray(paragraphs.size) { paragraphs[it].pos }
        val again = Positions.fill(pos); for (i in pos.indices) { paragraphs[i].pos = pos[i]; if (again) paragraphs[i].rev = revision }
        val out = ArrayList<Block>(); var s = 0; var title = ""; var preview = ""; val t = flat(paragraphs.sumOf { if (it.rev > since) it.len else 0 })
        for (p in paragraphs) {
            val e = s + p.len; val end = if (p.len > 0 && t[e - 1] == '\n') e - 1 else e
            if (p.rev > since) out += Block(p.id, p.pos, t.substring(s, end), s > 0 && t[s - 1] != '\n', p.style, p.runs)
            if (preview.isEmpty() && end > s) { val head = text.substring(s, min(end, s + 300)); if (head.isNotBlank()) { if (title.isEmpty()) title = Titles.from(head) else preview = head.trim().replace(Regex("\\s+"), " ").take(140).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it } } }
            s = e
        }
        val n = counts()
        return DocumentChange(docId, revision, out, removed.filterValues { it > since }.keys.toList(), title, preview, n.words, n.chars, caret.coerceAtLeast(0), create, trail = history.entries(), trailAt = history.at)
    }
    fun saved(c: DocumentChange) { removed.values.removeAll { it <= c.revision }; history.saved(c.trailAt) }
    val isBlank: Boolean get() = text.length < 1000 && text.isBlank()

    companion object {
        /** الفقرة الأطول من هذا تُقسم على الشاشة وحدها. النص نفسه لا يتغيّر ولا يُضاف إليه سطر. */
        /** أكثر من هذا يُستبدل كتعديل واحد. */
        const val SEPARATE = 300
        const val LONG = 6000; const val PIECE = 4000; const val SMALL = 1000
    }
}
