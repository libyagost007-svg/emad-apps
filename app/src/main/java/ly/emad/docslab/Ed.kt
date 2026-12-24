package ly.emad.docslab

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.*
import android.text.style.*
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.text.Layout as TLayout

/** نموذج تجربة فقط: نص واحد للمستند كله، وتخطيط مستقل لكل فقرة. */
const val OBJ = '\uFFFC'

class PStyle(var align: TLayout.Alignment = TLayout.Alignment.ALIGN_NORMAL, var justify: Boolean = false, var ltr: Boolean = false, var indent: Int = 0, var obj: Obj? = null)
interface Obj { fun height(w: Int): Int; fun draw(c: Canvas, w: Int) }
class Pic(private val hh: Int) : Obj { private val p = Paint().apply { color = 0xFF9BB7A8.toInt() }; override fun height(w: Int) = hh; override fun draw(c: Canvas, w: Int) { c.drawRect(0f, 6f, w.toFloat(), hh - 6f, p) } }
class Break : Obj { private val p = Paint().apply { color = 0xFF888888.toInt(); strokeWidth = 2f }; override fun height(w: Int) = 48; override fun draw(c: Canvas, w: Int) { c.drawLine(0f, 24f, w.toFloat(), 24f, p) } }
class Table(val rows: Int, val cols: Int, paint: TextPaint) : Obj {
    val cells = List(rows * cols) { Ed(SpannableStringBuilder("خلية ${it + 1}"), paint) }
    private val line = Paint().apply { style = Paint.Style.STROKE; color = 0xFF4A5560.toInt(); strokeWidth = 2f }
    private var ys = IntArray(rows + 1)
    override fun height(w: Int): Int { val cw = w / cols - 16; ys = IntArray(rows + 1); for (r in 0 until rows) ys[r + 1] = ys[r] + 16 + (0 until cols).maxOf { c -> cells[r * cols + c].let { it.width(cw); it.total() } }; return ys[rows] }
    override fun draw(c: Canvas, w: Int) { val cw = w / cols; for (r in 0 until rows) for (k in 0 until cols) { val x = w - (k + 1) * cw; c.drawRect(x.toFloat(), ys[r].toFloat(), (x + cw).toFloat(), ys[r + 1].toFloat(), line); c.save(); c.translate(x + 8f, ys[r] + 8f); cells[r * cols + k].draw(c, 0, Int.MAX_VALUE); c.restore() } }
    fun cellAt(x: Float, y: Float, w: Int): Int { val r = (0 until rows).firstOrNull { y < ys[it + 1] } ?: (rows - 1); val k = (cols - 1 - (x / (w / cols)).toInt()).coerceIn(0, cols - 1); return r * cols + k }
    fun origin(i: Int, w: Int): Pair<Int, Int> { val cw = w / cols; return (w - (i % cols + 1) * cw + 8) to (ys[i / cols] + 8) }
}

/** مكان الحرف على السطر المضبوط: أندرويد يوسّع المسافات عند الرسم وينساها عند حساب المؤشر، فنزيدوا نصيب كل مسافة قبله. */
fun xOf(l: StaticLayout, off: Int, justify: Boolean): Float {
    val x = l.getPrimaryHorizontal(off); val n = l.getLineForOffset(off); if (!justify || n == l.lineCount - 1) return x
    val a = l.getLineStart(n); val b = l.getLineVisibleEnd(n); val t = l.text; var all = 0; for (i in a until b) if (t[i] == ' ') all++; if (all == 0) return x
    val natural = kotlin.math.abs(l.getPrimaryHorizontal(b) - l.getPrimaryHorizontal(a)); val extra = (l.width - natural) / all; val rtl = l.getParagraphDirection(n) < 0
    // عدد المسافات المرسومة بين طرف السطر والحرف، بمكان الرسم مش بترتيب الكتابة
    var before = 0; for (i in a until b) if (t[i] == ' ') { val m = l.getPrimaryHorizontal(i); if (if (rtl) m > x + .5f else m < x - .5f) before++ }
    return if (rtl) x - before * extra else x + before * extra
}
class Par(var len: Int, var st: PStyle, var layout: StaticLayout? = null, var h: Int = 0)

class Ed(val text: SpannableStringBuilder, val paint: TextPaint, styles: List<PStyle> = emptyList()) {
    val pars = ArrayList<Par>(); private var w = 0
    var version = mutableIntStateOf(0); var relaid = 0
    private var inEdit = false
    var active: Ed? = null // خلية جدول
    var onChange: (() -> Unit)? = null
    init {
        split(0, text.length, true).forEachIndexed { i, l -> pars += Par(l, styles.getOrNull(i) ?: PStyle()) }
        if (Selection.getSelectionStart(text) < 0) Selection.setSelection(text, 0)
        text.setSpan(object : TextWatcher, SpanWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) { inEdit = true }
            override fun onTextChanged(s: CharSequence, st: Int, before: Int, count: Int) = splice(st, before, count)
            override fun afterTextChanged(s: Editable?) { inEdit = false; version.intValue++; onChange?.invoke() }
            override fun onSpanAdded(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle || o is LeadingMarginSpan) dirty(s, e) }
            override fun onSpanRemoved(t: Spannable?, o: Any?, s: Int, e: Int) { if (o is CharacterStyle || o is LeadingMarginSpan) dirty(s, e) }
            override fun onSpanChanged(t: Spannable?, o: Any?, a: Int, b: Int, c: Int, d: Int) { if (o === Selection.SELECTION_START || o === Selection.SELECTION_END) version.intValue++ else if (o is CharacterStyle && b - a != d - c && !inEdit) { dirty(a, b); dirty(c, d) } }
        }, 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    /** أطوال الفقرات، وكل فقرة معاها فاصلها. آخر فقرة في المستند موجودة حتى لو فاضية. */
    private fun split(a: Int, b: Int, last: Boolean): List<Int> { val o = ArrayList<Int>(); var s = a; for (i in a until b) if (text[i] == '\n') { o += i + 1 - s; s = i + 1 }; if (last) o += b - s; return o }
    fun at(off: Int): Pair<Int, Int> { var s = 0; for (i in pars.indices) { if (off < s + pars[i].len || i == pars.lastIndex) return i to s; s += pars[i].len }; return pars.lastIndex to s }
    private fun splice(st: Int, before: Int, count: Int) {
        // من فقرة أول حرف تغيّر لين فقرة آخر حرف كان بعده، والباقي ما يتمسش
        val (i, s) = at(st); var j = i; var e = s + pars[i].len; while (j < pars.lastIndex && st + before >= e) { j++; e += pars[j].len }
        val last = j == pars.lastIndex; val lens = split(s, e - before + count, last); val style = pars[i].st
        val keep = pars.subList(i, j + 1).map { it.st }; pars.subList(i, j + 1).clear()
        pars.addAll(i, lens.mapIndexed { k, l -> Par(l, keep.getOrNull(k) ?: style) })
    }
    private fun dirty(a: Int, b: Int) { var s = 0; for (p in pars) { if (s > b) break; if (s + p.len >= a) p.layout = null; s += p.len }; version.intValue++ }
    fun width(v: Int) { if (v != w) { w = v; pars.forEach { it.layout = null; it.h = 0 } }; lay() }
    fun lay(p: Paint? = null) { var s = 0; for (q in pars) { val o = q.st.obj; if (o != null) q.h = o.height(w) else if (q.layout == null) { q.layout = make(s, q, w, paint); q.h = q.layout!!.height; relaid++ }; s += q.len } }
    fun make(s: Int, p: Par, w: Int, tp: TextPaint): StaticLayout {
        val e = s + p.len - (if (p.len > 0 && text[s + p.len - 1] == '\n') 1 else 0)
        val own = SpannedString(text.subSequence(s, e))
        return StaticLayout.Builder.obtain(own, 0, own.length, tp, maxOf(1, w - p.st.indent)).setAlignment(p.st.align).setIncludePad(true).setLineSpacing(0f, 1.15f)
            .setTextDirection(if (p.st.ltr) TextDirectionHeuristics.LTR else TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setJustificationMode(if (p.st.justify) 1 else 0).build()
    }
    fun total() = pars.sumOf { it.h }
    private val sel = Paint().apply { color = 0x553B7F6B }; private val cur = Paint().apply { color = 0xFF1D6B57.toInt(); strokeWidth = 5f }; private val path = Path()
    fun draw(c: Canvas, top: Int, bottom: Int) {
        val a = Selection.getSelectionStart(text); val b = Selection.getSelectionEnd(text); val lo = minOf(a, b); val hi = maxOf(a, b)
        var y = 0; var s = 0
        for (p in pars) {
            if (y > bottom) break
            if (y + p.h >= top) {
                c.save(); c.translate(0f, y.toFloat())
                val o = p.st.obj; val l = p.layout
                if (hi > lo && lo < s + p.len && hi > s) { if (o != null) c.drawRect(0f, 0f, w.toFloat(), p.h.toFloat(), sel) else l!!.getSelectionPath(maxOf(lo, s) - s, minOf(hi - s, l.text.length), path).let { c.drawPath(path, sel) } }
                if (o != null) o.draw(c, w) else {
                    l!!.draw(c)
                    if (lo == hi && lo >= s && (lo < s + p.len || p === pars.last())) { val ln = l.getLineForOffset(lo - s); val x = xOf(l, lo - s, p.st.justify); c.drawLine(x, l.getLineTop(ln).toFloat(), x, l.getLineBottom(ln).toFloat(), cur) }
                }
                c.restore()
            }
            y += p.h; s += p.len
        }
    }
    fun tap(x: Float, y: Float) {
        var yy = 0; var s = 0
        for (p in pars) {
            if (y < yy + p.h || p === pars.last()) {
                val t = p.st.obj
                if (t is Table) { val i = t.cellAt(x, y - yy, w); active = t.cells[i]; val (ox, oy) = t.origin(i, w); active!!.tap(x - ox, y - yy - oy); active!!.onChange = { p.h = t.height(w); version.intValue++ } }
                else { active = null; p.layout?.let { l -> Selection.setSelection(text, s + l.getOffsetForHorizontal(l.getLineForVertical((y - yy).toInt().coerceAtLeast(0)), x)) } ?: Selection.setSelection(text, s) }
                version.intValue++; return
            }
            yy += p.h; s += p.len
        }
    }
    val target: Ed get() = active ?: this
    fun bold(a: Int, b: Int) = text.setSpan(StyleSpan(1), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
}

/** اتصال الكيبورد: كل منطق التركيب والحذف من أندرويد نفسه، فوق نص المستند. */
class Ic(private val v: View, private val ed: Ed) : BaseInputConnection(v, true) {
    private var batch = 0; val log = ArrayList<String>()
    private fun tell() { if (batch > 0) return; val t = ed.target.text; v.context.getSystemService(InputMethodManager::class.java).updateSelection(v, Selection.getSelectionStart(t), Selection.getSelectionEnd(t), getComposingSpanStart(t), getComposingSpanEnd(t)) }
    override fun getEditable(): Editable = ed.target.text
    override fun beginBatchEdit(): Boolean { batch++; return true }
    override fun endBatchEdit(): Boolean { batch--; if (batch == 0) tell(); return batch > 0 }
    private inline fun w(n: String, f: () -> Boolean): Boolean { log += n; val r = f(); ed.version.intValue++; tell(); return r }
    override fun commitText(t: CharSequence?, p: Int) = w("commit") { super.commitText(t, p) }
    override fun setComposingText(t: CharSequence?, p: Int) = w("compose") { super.setComposingText(t, p) }
    override fun setComposingRegion(a: Int, b: Int) = w("region") { super.setComposingRegion(a, b) }
    override fun finishComposingText() = w("finish") { super.finishComposingText() }
    override fun deleteSurroundingText(a: Int, b: Int) = w("delete") { super.deleteSurroundingText(a, b) }
    override fun setSelection(a: Int, b: Int) = w("select") { super.setSelection(a, b) }
    override fun getExtractedText(r: android.view.inputmethod.ExtractedTextRequest?, f: Int) = android.view.inputmethod.ExtractedText().apply { val t = ed.target.text; text = t; selectionStart = Selection.getSelectionStart(t); selectionEnd = Selection.getSelectionEnd(t) }
    override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) key(ed, e); return true }
}
fun key(ed: Ed, e: KeyEvent): Boolean {
    val t = ed.target.text; val a = minOf(Selection.getSelectionStart(t), Selection.getSelectionEnd(t)); val b = maxOf(Selection.getSelectionStart(t), Selection.getSelectionEnd(t))
    when (e.keyCode) {
        KeyEvent.KEYCODE_DEL -> if (b > a) t.delete(a, b) else if (a > 0) t.delete(android.icu.text.BreakIterator.getCharacterInstance().run { setText(t.toString()); preceding(a) }, a)
        KeyEvent.KEYCODE_ENTER -> t.replace(a, b, "\n")
        else -> { val c = e.unicodeChar; if (c == 0) return false; t.replace(a, b, String(Character.toChars(c))) }
    }
    ed.version.intValue++; return true
}

private class ImeNode(var ed: Ed) : Modifier.Node(), PlatformTextInputModifierNode, FocusEventModifierNode {
    private var job: Job? = null
    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused) { if (job == null) job = coroutineScope.launch { establishTextInputSession {
            launch { kotlinx.coroutines.delay(120); view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0) }
            startInputMethod(object : PlatformTextInputMethodRequest { override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                outAttributes.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT; outAttributes.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
                val t = ed.target.text; outAttributes.initialSelStart = Selection.getSelectionStart(t); outAttributes.initialSelEnd = Selection.getSelectionEnd(t); outAttributes.setInitialSurroundingText(t)
                return Ic(view, ed).also { last = it }
            } })
        } } } else { job?.cancel(); job = null }
    }
    companion object { @JvmStatic var last: Ic? = null }
}
fun lastIc(): Ic? = ImeNode.last
private data class ImeEl(val ed: Ed) : ModifierNodeElement<ImeNode>() { override fun create() = ImeNode(ed); override fun update(node: ImeNode) { node.ed = ed } }

@Composable fun EdView(ed: Ed, scroll: MutableIntState, modifier: Modifier = Modifier) {
    val fr = remember { FocusRequester() }; val st = rememberScrollableState { d -> val o = scroll.intValue; scroll.intValue = (o - d.toInt()).coerceIn(0, maxOf(0, ed.total() - 600)); (o - scroll.intValue).toFloat() }
    Layout(modifier = modifier.fillMaxSize().clipToBounds().scrollable(st, Orientation.Vertical)
        .pointerInput(ed) { detectTapGestures { o -> val was = ed.active; ed.tap(o.x, o.y + scroll.intValue); fr.requestFocus(); if (was !== ed.active) lastIc()?.let { LabActivity.now?.window?.decorView?.let { d -> d.context.getSystemService(InputMethodManager::class.java).restartInput(d.findFocus() ?: d) } } } }
        .focusRequester(fr).then(ImeEl(ed)).focusable()
        .drawBehind { ed.version.intValue; ed.lay(); drawIntoCanvas { val c = it.nativeCanvas; c.save(); c.translate(0f, -scroll.intValue.toFloat()); ed.draw(c, scroll.intValue, scroll.intValue + size.height.toInt()); c.restore() } }
    ) { _, k -> ed.width(k.maxWidth); layout(k.maxWidth, k.maxHeight) {} }
    LaunchedEffect(Unit) { LabActivity.focus = { fr.requestFocus() } }
}
