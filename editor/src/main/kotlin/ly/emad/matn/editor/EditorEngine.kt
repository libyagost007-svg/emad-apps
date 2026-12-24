package ly.emad.matn.editor

import android.graphics.Typeface
import android.icu.text.BreakIterator
import android.text.Editable
import android.text.InputFilter
import android.text.Layout
import android.text.Selection
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.SpannedString
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.view.inputmethod.BaseInputConnection
import androidx.compose.runtime.mutableIntStateOf
import ly.emad.matn.model.Block
import ly.emad.matn.model.Clean
import ly.emad.matn.model.Counter
import ly.emad.matn.model.DocumentChange
import ly.emad.matn.model.Limits
import ly.emad.matn.model.Positions
import ly.emad.matn.model.Titles
import kotlin.math.max
import kotlin.math.min

/** فقرة على الشاشة: طولها في النص، ورقمها الثابت في قاعدة البيانات، وتخطيطها إن كانت ظاهرة. */
class Paragraph(@JvmField var len: Int, @JvmField val id: Long, @JvmField var rev: Long, @JvmField var pos: Long = Positions.NEW) {
    @JvmField var layout: StaticLayout? = null
    @JvmField var height = 0
    @JvmField var rtl = true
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
            paragraphs += Paragraph(line.length + if (end) 1 else 0, x.id, 0, x.position).apply { words = Counter.words(line); chars = Counter.chars(line) }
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
    /** يخبر لوحة المفاتيح بمكان المؤشر الجديد. */
    internal var tellKeyboard: (() -> Unit)? = null
    internal var restartKeyboard: (() -> Unit)? = null
    internal var showKeyboard: (() -> Unit)? = null
    internal var wantsFocus = false
    /** تُفتح لوحة المفاتيح مع ظهور المستند: مستند جديد، أو شاشة دارت أثناء الكتابة. */
    var openKeyboard = false
    fun paused() { openKeyboard = wantsFocus }
    /** عدد الفقرات التي حُسب تخطيطها، للاختبارات. */
    var laidOut = 0; private set

    // ــ النص والفقرات ــ
    private var editing = false; private var hintIndex = 0; private var hintStart = 0

    init {
        text.append(source.text)
        Selection.setSelection(text, 0)
        text.filters = arrayOf(InputFilter { src, a, z, dest, da, dz -> admit(src, a, z, dest.length - (dz - da)) })
        text.setSpan(Watch(), 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    private fun admit(src: CharSequence, a: Int, z: Int, kept: Int): CharSequence? {
        val part = if (a == 0 && z == src.length) src else src.subSequence(a, z)
        var out: CharSequence? = if (Clean.needed(part)) Clean.text(part) else null
        val now = out ?: part; val room = limit - kept
        if (now.length > room) { var n = max(0, room); if (n > 0 && now[n - 1].isHighSurrogate()) n--; out = now.subSequence(0, n); onLimit?.invoke() }
        return out
    }
    private inner class Watch : TextWatcher, SpanWatcher {
        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) { editing = true }
        override fun onTextChanged(s: CharSequence, st: Int, before: Int, count: Int) { if (before + count > 0) splice(st, before, count) }
        override fun afterTextChanged(s: Editable?) { editing = false; version.intValue++; onEdit?.invoke() }
        override fun onSpanAdded(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle) dirty(s, e) }
        override fun onSpanRemoved(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle) dirty(s, e) }
        override fun onSpanChanged(t: Spannable?, o: Any?, a: Int, b: Int, c: Int, d: Int) {
            if (o === Selection.SELECTION_START || o === Selection.SELECTION_END) version.intValue++
            else if (o is CharacterStyle && b - a != d - c && !editing) { dirty(a, b); dirty(c, d) }
        }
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
    private fun splice(at: Int, before: Int, count: Int) {
        var i = indexAt(at); var s = startOf(i); var j = i; var e = s + paragraphs[i].len
        while (j < paragraphs.lastIndex && at + before >= e) { j++; e += paragraphs[j].len }
        var end = e - before + count
        // جزء صغير متبقٍ من فقرة طويلة يعود إلى جاره، حتى لا ينقطع السطر في غير مكانه
        while (j < paragraphs.lastIndex && end > s && end - s < SMALL && text[end - 1] != '\n') { j++; end += paragraphs[j].len }
        if (i > 0 && end - s < SMALL && text[s - 1] != '\n') { i--; s -= paragraphs[i].len }
        val pieces = cut(s, end, j == paragraphs.lastIndex)
        revision++
        val old = ArrayList(paragraphs.subList(i, j + 1)); paragraphs.subList(i, j + 1).clear()
        paragraphs.addAll(i, pieces.mapIndexed { k, n -> old.getOrNull(k)?.let { Paragraph(n, it.id, revision, it.pos) } ?: Paragraph(n, newId(), revision) })
        for (k in pieces.size until old.size) removed[old[k].id] = revision
        hintIndex = i; hintStart = s
        if (top > j) top += pieces.size - old.size else if (top > i) { top = min(top, i + max(0, pieces.size - 1)) }
        top = top.coerceIn(0, paragraphs.lastIndex)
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
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG)
    var width = 0; private set
    var height = 0; private set
    var gap = 0; private set
    var padTop = 0; private set
    var padBottom = 0; private set
    /** أول فقرة ظاهرة، وكم مضى منها فوق الشاشة. */
    var top = 0; private set
    var topOffset = 0f; private set

    fun style(face: Typeface?, size: Float, color: Int, gap: Int, padTop: Int, padBottom: Int) {
        if (paint.color != color) { paint.color = color; version.intValue++ }
        if (paint.typeface != face || paint.textSize != size || this.gap != gap || this.padTop != padTop || this.padBottom != padBottom)
            keepPlace { paint.typeface = face; paint.textSize = size; this.gap = gap; this.padTop = padTop; this.padBottom = padBottom; forget() }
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
    private fun inset(i: Int) = if (i == 0) padTop else 0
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
        var n = 0; while (true) { val s = strong(i); if (s != Paragraph.NEUTRAL) return s == Paragraph.RTL; if (i == 0 || ++n > 40) return rtlDefault; i-- }
    }
    fun lay(i: Int): Paragraph {
        val p = paragraphs[i]; val rtl = isRtl(i)
        if (p.layout == null || p.rtl != rtl) {
            val s = startOf(i); val own = SpannedString(text.subSequence(s, endOf(i)))
            p.rtl = rtl
            p.layout = StaticLayout.Builder.obtain(own, 0, own.length, paint, max(1, width)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true)
                .setUseLineSpacingFromFallbacks(true).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).build()
            p.height = p.layout!!.height + if (i < paragraphs.lastIndex && continues(i + 1)) 0 else gap
            laidOut++; if (++kept > 400) trim(i)
        }
        return p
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
        return Caret(l.getPrimaryHorizontal(o).coerceIn(0f, width.toFloat()), y + l.getLineTop(n), y + l.getLineBottom(n))
    }
    fun offsetAt(x: Float, y: Float): Int {
        var i = top; var t = -topOffset
        if (y < t) { while (i > 0 && y < t) { i--; t -= tall(i) } } else while (i < paragraphs.lastIndex && y >= t + tall(i)) { t += tall(i); i++ }
        val l = lay(i).layout!!; val line = l.getLineForVertical((y - t - inset(i)).toInt().coerceAtLeast(0))
        return startOf(i) + l.getOffsetForHorizontal(line, x).coerceIn(0, l.text.length)
    }
    /** يحدّد، ويخبر لوحة المفاتيح، ويُظهر المؤشر إن طُلب. */
    fun select(from: Int, to: Int = from, show: Boolean = true) {
        Selection.setSelection(text, from.coerceIn(0, text.length), to.coerceIn(0, text.length))
        if (show) reveal(); version.intValue++; tellKeyboard?.invoke()
    }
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
    fun insert(s: CharSequence) {
        endComposing(); val a = selectionStart; val tail = text.length - selectionEnd
        text.replace(a, selectionEnd, s.toString()); val at = text.length - tail
        select(at)
    }
    /** لأدوات الوصول التي تستبدل النص الظاهر دفعة واحدة. */
    fun replaceRange(a: Int, b: Int, s: CharSequence) { endComposing(); val tail = text.length - b; text.replace(a, b, s.toString()); select(text.length - tail) }
    fun delete(a: Int, b: Int) { if (b <= a) return; endComposing(); text.delete(a, b); select(a) }
    /** زر الحذف: التشكيل يُحذف وحده، والرمز التعبيري المركّب يُحذف كاملًا. */
    fun backspace() { if (hasSelection) delete(selectionStart, selectionEnd) else if (caret > 0) delete(before(caret), caret) }
    fun forwardDelete() { if (hasSelection) delete(selectionStart, selectionEnd) else if (caret < text.length) delete(caret, next(caret)) }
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
            if (p.rev > since) out += Block(p.id, p.pos, t.substring(s, end), s > 0 && t[s - 1] != '\n')
            if (preview.isEmpty() && end > s) { val head = text.substring(s, min(end, s + 300)); if (head.isNotBlank()) { if (title.isEmpty()) title = Titles.from(head) else preview = head.trim().replace(Regex("\\s+"), " ").take(140).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it } } }
            s = e
        }
        val n = counts()
        return DocumentChange(docId, revision, out, removed.filterValues { it > since }.keys.toList(), title, preview, n.words, n.chars, caret.coerceAtLeast(0), create)
    }
    fun saved(upTo: Long) { removed.values.removeAll { it <= upTo } }
    val isBlank: Boolean get() = text.length < 1000 && text.isBlank()

    companion object {
        /** الفقرة الأطول من هذا تُقسم على الشاشة وحدها. النص نفسه لا يتغيّر ولا يُضاف إليه سطر. */
        const val LONG = 6000; const val PIECE = 4000; const val SMALL = 1000
    }
}
