package ly.emad.matn.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ly.emad.matn.model.Html
import ly.emad.matn.model.ListKind
import ly.emad.matn.model.Rich
import kotlin.math.max
import kotlin.math.min

enum class ClipResult { DONE, EMPTY, TOO_BIG }

/** الحافظة: نص عادي لكل التطبيقات، ومعه نسخة منسّقة لمن يفهمها. */
class Clips(private val context: Context, private val engine: EditorEngine) {
    private val manager get() = context.getSystemService(ClipboardManager::class.java)
    fun copy(): ClipResult {
        if (!engine.hasSelection) return ClipResult.EMPTY
        val r = engine.selected(); val rtl = engine.rtlOf(engine.selectionStart); val plain = r.plainText(rtl)
        val html = if (r.formatted && plain.length < RICH) Html.write(r, rtl).takeIf { it.length < 2 * RICH } else null
        return try { manager.setPrimaryClip(if (html != null) ClipData.newHtmlText(null, plain, html) else ClipData.newPlainText(null, plain)); mine = if (r.formatted) plain to r else null; ClipResult.DONE }
        catch (_: RuntimeException) { ClipResult.TOO_BIG }   // أكبر مما ينقله أندرويد بين التطبيقات
    }
    /** لا يُحذف شيء إذا لم ينجح النسخ. */
    fun cut(): ClipResult { val r = copy(); if (r == ClipResult.DONE) engine.delete(engine.selectionStart, engine.selectionEnd); return r }
    fun paste(formatted: Boolean = true): ClipResult {
        val clip = try { manager.primaryClip } catch (_: RuntimeException) { null } ?: return ClipResult.EMPTY; if (clip.itemCount == 0) return ClipResult.EMPTY
        val s = try { (0 until clip.itemCount).joinToString("\n") { clip.getItemAt(it).coerceToText(context) ?: "" } } catch (_: RuntimeException) { "" }
        val own = mine?.takeIf { it.first == s }?.second
        if (formatted) {
            // ما نُسخ من «مَتن» نفسه يعود كما كان تمامًا، وما جاء من غيره يُقرأ منه المعروف
            val r = own ?: if (clip.itemCount == 1) clip.getItemAt(0).htmlText?.let { Html.read(it) }?.takeIf { it.formatted } else null
            if (r != null) { engine.insert(r); return ClipResult.DONE }
        }
        if (s.isEmpty()) return ClipResult.EMPTY
        engine.insert(s); return ClipResult.DONE
    }
    val canPaste: Boolean get() = manager.hasPrimaryClip()
    private companion object { const val RICH = 200_000; var mine: Pair<String, Rich>? = null }
}

/** الوصلة مع لوحة المفاتيح. التركيب والاقتراحات والحذف من أندرويد نفسه، فوق نص المستند مباشرة. */
class EditorConnection(private val view: View, internal val engine: EditorEngine, private val clips: Clips, private val onClip: (Int, ClipResult) -> Unit) : BaseInputConnection(view, true) {
    private var depth = 0
    private val manager = view.context.getSystemService(InputMethodManager::class.java)
    internal fun tell() {
        if (depth > 0) return
        val t = engine.text; manager.updateSelection(view, engine.selectionStart, engine.selectionEnd, getComposingSpanStart(t), getComposingSpanEnd(t))
    }
    override fun getEditable() = engine.text
    override fun beginBatchEdit(): Boolean { depth++; return true }
    override fun endBatchEdit(): Boolean { if (depth > 0) depth--; if (depth == 0) tell(); return depth > 0 }
    private inline fun edit(show: Boolean = true, f: () -> Boolean): Boolean {
        depth++; val r = try { f() } finally { depth-- }
        if (show) engine.reveal(); engine.version.intValue++; tell(); return r
    }
    override fun commitText(t: CharSequence?, p: Int) = edit { if (t != null && t.length == 1 && t[0] == '\n' && getComposingSpanStart(engine.text) < 0) { engine.enter(); true } else super.commitText(t, p) }
    override fun setComposingText(t: CharSequence?, p: Int) = edit { super.setComposingText(t, p) }
    override fun setComposingRegion(a: Int, b: Int) = edit(false) { super.setComposingRegion(a, b) }
    override fun finishComposingText() = edit(false) { super.finishComposingText() }
    override fun commitCorrection(c: CorrectionInfo?) = false
    override fun setSelection(a: Int, b: Int) = edit { if (a != engine.selectionStart || b != engine.selectionEnd) engine.seal(); val t = engine.text; if (a in 0..t.length && b in 0..t.length) super.setSelection(engine.whole(a), engine.whole(b)) else super.setSelection(a, b) }
    override fun deleteSurroundingText(a: Int, b: Int) = edit {
        // بعض اللوحات تطلب حذف خانة واحدة، ونصف الرمز التعبيري لا يُترك وحده
        if (a == 1 && b == 0 && !engine.hasSelection && getComposingSpanStart(engine.text) < 0) { engine.backspace(); true } else super.deleteSurroundingText(a, b)
    }
    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = super.getTextBeforeCursor(min(n, WINDOW), flags)
    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = super.getTextAfterCursor(min(n, WINDOW), flags)
    override fun getSelectedText(flags: Int): CharSequence? = if (!engine.hasSelection) null else engine.text.substring(engine.selectionStart, min(engine.selectionEnd, engine.selectionStart + 200_000))
    /** المستند كله قد لا يعبر إلى لوحة المفاتيح، فتُعطى ما حول المؤشر مع مكان بدايته. */
    override fun getExtractedText(r: ExtractedTextRequest?, flags: Int): ExtractedText {
        val t = engine.text; val a = max(0, engine.selectionStart - WINDOW); val b = min(t.length, max(engine.selectionStart + WINDOW, min(engine.selectionEnd, engine.selectionStart + 4 * WINDOW)))
        return ExtractedText().apply { text = t.substring(a, b); startOffset = a; partialStartOffset = -1; partialEndOffset = -1; selectionStart = engine.selectionStart - a; selectionEnd = min(engine.selectionEnd, b) - a; if (engine.hasSelection) this.flags = ExtractedText.FLAG_SELECTING }
    }
    override fun performContextMenuAction(id: Int): Boolean {
        when (id) {
            android.R.id.selectAll -> engine.selectAll()
            android.R.id.copy -> onClip(id, clips.copy())
            android.R.id.cut -> onClip(id, clips.cut())
            android.R.id.paste -> onClip(id, clips.paste())
            android.R.id.pasteAsPlainText -> onClip(android.R.id.paste, clips.paste(false))
            android.R.id.undo -> engine.undo()
            android.R.id.redo -> engine.redo()
            else -> return false
        }
        return true
    }
    override fun performEditorAction(action: Int): Boolean { engine.enter(); return true }
    override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) { HardwareKeys.handle(engine, clips, e, onClip) }; return true }
    private companion object { const val WINDOW = 4000 }
}

/** يفتح جلسة الكتابة ما دام التركيز على المستند. */
internal class InputNode(var engine: EditorEngine, var clips: Clips, var onClip: (Int, ClipResult) -> Unit) : Modifier.Node(), PlatformTextInputModifierNode, FocusEventModifierNode {
    private var session: Job? = null; private var focused = false
    override fun onFocusEvent(focusState: FocusState) { if (focusState.isFocused == focused) return; focused = focusState.isFocused; engine.wantsFocus = focused; if (focused) begin() else end() }
    override fun onDetach() { end() }
    private fun end() { session?.cancel(); session = null; engine.tellKeyboard = null; engine.showKeyboard = null; engine.restartKeyboard = null; if (last?.get()?.engine === engine) last = null }
    private fun begin() {
        val e = engine; e.reveal()   // بعد دوران الشاشة يعود المؤشر إلى مكان ظاهر
        session = coroutineScope.launch { establishTextInputSession {
            val v = view; val m = v.context.getSystemService(InputMethodManager::class.java)
            e.showKeyboard = { m.showSoftInput(v, 0) }; e.restartKeyboard = { m.restartInput(v) }
            launch { delay(120); if (!e.quiet) m.showSoftInput(v, 0) }
            startInputMethod(object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                    outAttributes.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    outAttributes.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
                    outAttributes.initialSelStart = e.selectionStart; outAttributes.initialSelEnd = e.selectionEnd; outAttributes.initialCapsMode = 0
                    // نسخة قصيرة حول المؤشر تكفي لأول اقتراح
                    if (android.os.Build.VERSION.SDK_INT >= 30) { val a = max(0, e.selectionStart - 1000); val b = min(e.text.length, e.selectionEnd.coerceAtMost(e.selectionStart + 1000) + 1000); outAttributes.setInitialSurroundingSubText(e.text.substring(a, b), a) }
                    return EditorConnection(v, e, clips, onClip).also { c -> e.tellKeyboard = { c.tell() }; last = java.lang.ref.WeakReference(c) }
                }
            })
        } }
    }
    companion object { var last: java.lang.ref.WeakReference<EditorConnection>? = null }
}
/** آخر وصلة مفتوحة، للاختبارات. */
fun currentConnection(): EditorConnection? = InputNode.last?.get()

internal data class InputElement(val engine: EditorEngine, val clips: Clips, val onClip: (Int, ClipResult) -> Unit) : ModifierNodeElement<InputNode>() {
    override fun create() = InputNode(engine, clips, onClip)
    override fun update(node: InputNode) { node.engine = engine; node.clips = clips; node.onClip = onClip }
}

/** لوحة المفاتيح الخارجية، وأزرار الأسهم في اللوحات التي على الشاشة. */
object HardwareKeys {
    private var column = Float.NaN
    fun handle(e: EditorEngine, clips: Clips, k: KeyEvent, onClip: (Int, ClipResult) -> Unit): Boolean {
        val shift = k.isShiftPressed; val ctrl = k.isCtrlPressed; val code = k.keyCode
        if (code != KeyEvent.KEYCODE_DPAD_UP && code != KeyEvent.KEYCODE_DPAD_DOWN && code != KeyEvent.KEYCODE_PAGE_UP && code != KeyEvent.KEYCODE_PAGE_DOWN) column = Float.NaN
        fun go(to: Int) { e.endComposing(); if (shift) e.select(e.anchor, to) else e.select(to) }
        if (ctrl && !k.isAltPressed) when (code) {
            KeyEvent.KEYCODE_A -> { e.selectAll(); return true }
            KeyEvent.KEYCODE_C -> { onClip(android.R.id.copy, clips.copy()); return true }
            KeyEvent.KEYCODE_X -> { onClip(android.R.id.cut, clips.cut()); return true }
            KeyEvent.KEYCODE_V -> { onClip(android.R.id.paste, clips.paste(!shift)); return true }
            KeyEvent.KEYCODE_B -> { e.bold(!e.current().bold); return true }
            KeyEvent.KEYCODE_I -> { e.italic(!e.current().italic); return true }
            KeyEvent.KEYCODE_U -> { e.underline(!e.current().underline); return true }
            KeyEvent.KEYCODE_Z -> { if (shift) e.redo() else e.undo(); return true }
            KeyEvent.KEYCODE_Y -> { e.redo(); return true }
            KeyEvent.KEYCODE_F -> { e.onFind?.invoke(); return true }
        }
        val i = e.indexAt(e.caret); val s = e.startOf(i)
        when (code) {
            KeyEvent.KEYCODE_DEL -> if (ctrl && !e.hasSelection) e.delete(e.wordEdge(e.caret, false), e.caret) else e.backspace()
            KeyEvent.KEYCODE_FORWARD_DEL -> if (ctrl && !e.hasSelection) e.delete(e.caret, e.wordEdge(e.caret, true)) else e.forwardDelete()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> e.enter()
            KeyEvent.KEYCODE_TAB -> if (ctrl) return false else { val c = e.current(); if (c.style.list != ListKind.NONE || e.hasSelection && c.style.level > 0) e.indent(if (shift) -1 else 1) else if (shift) return false else e.insert("\t", true) }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val right = code == KeyEvent.KEYCODE_DPAD_RIGHT; val rtl = e.isRtl(i)
                if (e.hasSelection && !shift) { e.select(if (right != rtl) e.selectionEnd else e.selectionStart); return true }
                if (ctrl) { go(e.wordEdge(e.caret, right != rtl)); return true }
                // حركة بالعين: السهم الأيمن يذهب يمينًا ولو كانت الكلمة عربية
                val l = e.lay(i).layout!!; val o = e.caret - s; val n = if (right) l.getOffsetToRightOf(o) else l.getOffsetToLeftOf(o)
                val forward = right != rtl
                go(if (n != o) s + n else if (forward) minOf(e.text.length, e.endOf(i) + 1) else max(0, s - 1))
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> vertical(e, if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1, ::go)
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> { e.reveal(); val c = e.caretAt(e.caret) ?: return true; val d = e.height * .85f * if (code == KeyEvent.KEYCODE_PAGE_UP) -1 else 1; go(e.offsetAt(c.x, (c.top + c.bottom) / 2 + d)) }
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END -> {
                val end = code == KeyEvent.KEYCODE_MOVE_END
                if (ctrl) go(if (end) e.text.length else 0)
                else { val l = e.lay(i).layout!!; val n = l.getLineForOffset(e.caret - s); go(s + if (end) l.getLineVisibleEnd(n).let { if (n < l.lineCount - 1) it else l.text.length } else l.getLineStart(n)) }
            }
            else -> { if (ctrl || k.isSystem) return false; val c = k.unicodeChar; if (c == 0 || c and android.view.KeyCharacterMap.COMBINING_ACCENT != 0 || Character.isISOControl(c)) return false; e.insert(String(Character.toChars(c)), true) }
        }
        return true
    }
    private fun vertical(e: EditorEngine, step: Int, go: (Int) -> Unit) {
        val i = e.indexAt(e.caret); val s = e.startOf(i); val l = e.lay(i).layout!!; val n = l.getLineForOffset(e.caret - s)
        if (column.isNaN()) column = l.getPrimaryHorizontal(e.caret - s) + e.paragraphs[i].dx
        val x = column
        go(when {
            n + step in 0 until l.lineCount -> s + l.getOffsetForHorizontal(n + step, x - e.paragraphs[i].dx)
            step < 0 && i > 0 -> { val p = e.lay(i - 1).layout!!; e.startOf(i - 1) + p.getOffsetForHorizontal(p.lineCount - 1, x - e.paragraphs[i - 1].dx) }
            step > 0 && i < e.paragraphs.lastIndex -> { val p = e.lay(i + 1).layout!!; e.startOf(i + 1) + p.getOffsetForHorizontal(0, x - e.paragraphs[i + 1].dx) }
            step < 0 -> 0
            else -> e.text.length
        })
        column = x
    }
}
