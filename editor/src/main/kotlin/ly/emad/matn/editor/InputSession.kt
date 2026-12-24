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
import kotlin.math.max
import kotlin.math.min

enum class ClipResult { DONE, EMPTY, TOO_BIG }

/** الحافظة: نص عادي فقط في هذه المرحلة. */
class Clips(private val context: Context, private val engine: EditorEngine) {
    private val manager get() = context.getSystemService(ClipboardManager::class.java)
    fun copy(): ClipResult {
        if (!engine.hasSelection) return ClipResult.EMPTY
        return try { manager.setPrimaryClip(ClipData.newPlainText(null, engine.text.substring(engine.selectionStart, engine.selectionEnd))); ClipResult.DONE }
        catch (_: RuntimeException) { ClipResult.TOO_BIG }   // أكبر مما ينقله أندرويد بين التطبيقات
    }
    /** لا يُحذف شيء إذا لم ينجح النسخ. */
    fun cut(): ClipResult { val r = copy(); if (r == ClipResult.DONE) engine.delete(engine.selectionStart, engine.selectionEnd); return r }
    fun paste(): ClipResult {
        val s = try { manager.primaryClip?.takeIf { it.itemCount > 0 }?.let { c -> (0 until c.itemCount).joinToString("\n") { c.getItemAt(it).coerceToText(context) ?: "" } } } catch (_: RuntimeException) { null }
        if (s.isNullOrEmpty()) return ClipResult.EMPTY
        engine.insert(s); return ClipResult.DONE
    }
    val canPaste: Boolean get() = manager.hasPrimaryClip()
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
    override fun commitText(t: CharSequence?, p: Int) = edit { super.commitText(t, p) }
    override fun setComposingText(t: CharSequence?, p: Int) = edit { super.setComposingText(t, p) }
    override fun setComposingRegion(a: Int, b: Int) = edit(false) { super.setComposingRegion(a, b) }
    override fun finishComposingText() = edit(false) { super.finishComposingText() }
    override fun commitCorrection(c: CorrectionInfo?) = false
    override fun setSelection(a: Int, b: Int) = edit { super.setSelection(a, b) }
    override fun deleteSurroundingText(a: Int, b: Int) = edit {
        // بعض اللوحات تطلب حذف خانة واحدة، ونصف الرمز التعبيري لا يُترك وحده
        if (a == 1 && b == 0 && !engine.hasSelection && engine.caret > 0 && getComposingSpanStart(engine.text) < 0) { engine.delete(engine.before(engine.caret), engine.caret); true } else super.deleteSurroundingText(a, b)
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
            android.R.id.paste, android.R.id.pasteAsPlainText -> onClip(id, clips.paste())
            else -> return false
        }
        return true
    }
    override fun performEditorAction(action: Int): Boolean { engine.insert("\n"); return true }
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
            launch { delay(120); m.showSoftInput(v, 0) }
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
            KeyEvent.KEYCODE_V -> { onClip(android.R.id.paste, clips.paste()); return true }
        }
        val i = e.indexAt(e.caret); val s = e.startOf(i)
        when (code) {
            KeyEvent.KEYCODE_DEL -> if (ctrl && !e.hasSelection) e.delete(e.wordEdge(e.caret, false), e.caret) else e.backspace()
            KeyEvent.KEYCODE_FORWARD_DEL -> if (ctrl && !e.hasSelection) e.delete(e.caret, e.wordEdge(e.caret, true)) else e.forwardDelete()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> e.insert("\n")
            KeyEvent.KEYCODE_TAB -> if (shift || ctrl) return false else e.insert("\t")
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
            else -> { if (ctrl || k.isSystem) return false; val c = k.unicodeChar; if (c == 0 || c and android.view.KeyCharacterMap.COMBINING_ACCENT != 0 || Character.isISOControl(c)) return false; e.insert(String(Character.toChars(c))) }
        }
        return true
    }
    private fun vertical(e: EditorEngine, step: Int, go: (Int) -> Unit) {
        val i = e.indexAt(e.caret); val s = e.startOf(i); val l = e.lay(i).layout!!; val n = l.getLineForOffset(e.caret - s)
        if (column.isNaN()) column = l.getPrimaryHorizontal(e.caret - s)
        val x = column
        go(when {
            n + step in 0 until l.lineCount -> s + l.getOffsetForHorizontal(n + step, x)
            step < 0 && i > 0 -> { val p = e.lay(i - 1).layout!!; e.startOf(i - 1) + p.getOffsetForHorizontal(p.lineCount - 1, x) }
            step > 0 && i < e.paragraphs.lastIndex -> { val p = e.lay(i + 1).layout!!; e.startOf(i + 1) + p.getOffsetForHorizontal(0, x) }
            step < 0 -> 0
            else -> e.text.length
        })
        column = x
    }
}
