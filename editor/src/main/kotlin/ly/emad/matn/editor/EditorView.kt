package ly.emad.matn.editor

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.copyText
import androidx.compose.ui.semantics.cutText
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.insertTextAtCursor
import androidx.compose.ui.semantics.isEditable
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.pasteText
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import ly.emad.matn.model.ListKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class EditorColors(val text: Color, val hint: Color, val accent: Color, val selection: Color, val menu: Color, val onMenu: Color, val found: Color, val foundNow: Color, val dark: Boolean)
data class EditorLabels(val document: String, val hint: String, val cut: String, val copy: String, val paste: String, val selectAll: String)

/** ما يخص اللمس فقط: القائمة العائمة ومقبضا التحديد. */
class EditorTouch {
    var menu by mutableStateOf(false); internal set
    internal var dragging by mutableStateOf(false)
    /** يظهر مقبض المؤشر بعد اللمس، ويختفي مع الكتابة. */
    internal var handle by mutableStateOf(false)
    fun close(): Boolean { val was = menu; menu = false; return was }
}

/** المحرك وحده يُظهر المؤشر. من غير هذا تحرّك Compose المستند من عندها كلما ظهرت لوحة المفاتيح أو اختفت، فيضيع مكان الكتابة. */
@OptIn(ExperimentalFoundationApi::class)
private object Still : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorView(
    engine: EditorEngine, fonts: EditorFonts, size: TextUnit, colors: EditorColors, labels: EditorLabels, menuStyle: TextStyle,
    modifier: Modifier = Modifier, touch: EditorTouch = remember(engine) { EditorTouch() }, side: Dp = 18.dp, onClip: (Int, ClipResult) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current; val density = LocalDensity.current; val haptic = LocalHapticFeedback.current
    val clips = remember(engine) { Clips(context.applicationContext, engine) }; val focus = remember(engine) { FocusRequester() }
    var focused by remember(engine) { mutableStateOf(false) }; var blink by remember(engine) { mutableStateOf(true) }
    val sidePx = with(density) { side.roundToPx() }; val px = with(density) { size.toPx() }
    val scroll = rememberScrollableState { d -> -engine.scrollBy(-d) }
    val art = remember(engine) { Art(engine) }

    // الاسم والتمرير على الإطار، والنص وحده حقل كتابة: لو اجتمعا في عنصر واحد لأعلنه قارئ الشاشة منطقة تمرير لا حقلًا
    Box(modifier.clipToBounds().semantics {
        engine.version.intValue; contentDescription = labels.document
        verticalScrollAxisRange = ScrollAxisRange({ engine.progress }, { if (engine.fits) 0f else 1f }); scrollBy { _, y -> engine.scrollBy(y) != 0f }
    }) {
        Layout(
            modifier = Modifier
                .semantics {
                    engine.version.intValue
                    isEditable = true
                    val (a, b) = engine.visibleRange()
                    editableText = AnnotatedString(engine.text.substring(a, b)); textSelectionRange = TextRange((engine.selectionStart - a).coerceIn(0, b - a), (engine.selectionEnd - a).coerceIn(0, b - a))
                    onClick { focus.requestFocus(); engine.showKeyboard?.invoke(); true }
                    setText { engine.replaceRange(a, b, it.text); true }
                    setSelection { x, y, whole -> val base = if (whole) 0 else a; if (x < 0 || y < 0 || base + max(x, y) > engine.text.length) false else { engine.select(base + x, base + y); true } }
                    insertTextAtCursor { engine.insert(it.text); true }
                    pasteText { onClip(android.R.id.paste, clips.paste()); true }
                    if (engine.hasSelection) { copyText { onClip(android.R.id.copy, clips.copy()); true }; cutText { onClip(android.R.id.cut, clips.cut()); true } }
                }
                .scrollable(scroll, Orientation.Vertical, overscrollEffect = null, bringIntoViewSpec = Still)
                .pointerInput(engine, sidePx) {
                    val reach = 28.dp.toPx(); val slop = viewConfiguration.touchSlop; val edge = 44.dp.toPx(); var lastTap = 0L; var lastAt = Offset.Zero
                    fun ask() { focus.requestFocus(); engine.showKeyboard?.invoke() }
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false); val flying = scroll.isScrollInProgress; val p = Offset(d.position.x - sidePx, d.position.y)
                        if (d.type == PointerType.Mouse && currentEvent.buttons.isSecondaryPressed) { d.consume(); if (!engine.hasSelection) engine.select(engine.offsetAt(p.x, p.y), show = false); focus.requestFocus(); touch.menu = true; return@awaitEachGesture }
                        val grip = art.grip(p, reach, touch.handle)
                        if (grip != null) {
                            d.consume(); touch.menu = false; touch.dragging = true; val fixed = if (grip == Grip.START) engine.selectionEnd else engine.selectionStart; val lift = p.y - art.aim(grip)
                            var moved = false
                            follow(d.id, sidePx, edge, engine) { q -> moved = true; val o = engine.offsetAt(q.x, q.y - lift); if (grip == Grip.CARET) engine.select(o, show = false) else if (o != fixed) engine.select(fixed, o, show = false) }
                            touch.dragging = false; touch.menu = grip != Grip.CARET || !moved; return@awaitEachGesture
                        }
                        if (d.type == PointerType.Mouse) {
                            d.consume(); focus.requestFocus(); touch.menu = false; val at = engine.offsetAt(p.x, p.y); val twice = d.uptimeMillis - lastTap < 300 && (p - lastAt).getDistance() < slop; lastTap = d.uptimeMillis; lastAt = p
                            if (twice) engine.wordAt(at)?.let { engine.select(it.first, it.last + 1, show = false) } else engine.select(at, show = false)
                            follow(d.id, sidePx, edge, engine) { q -> if ((q - p).getDistance() > slop / 2) engine.select(at, engine.offsetAt(q.x, q.y), show = false) }
                            return@awaitEachGesture
                        }
                        val up = try { withTimeout(viewConfiguration.longPressTimeoutMillis) { released(d.id, slop) } } catch (_: PointerEventTimeoutCancellationException) { Release.HELD }
                        if (up == Release.MOVED || flying && up == Release.UP) return@awaitEachGesture   // لمسة أوقفت التمرير لا تنقل المؤشر
                        val at = engine.offsetAt(p.x, p.y)
                        if (up == Release.HELD) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress); focus.requestFocus(); touch.menu = false; touch.dragging = true
                            val w = engine.wordAt(at)
                            if (w == null) engine.select(at, show = false) else engine.select(w.first, w.last + 1, show = false)
                            follow(d.id, sidePx, edge, engine) { q -> if (w != null) { val o = engine.offsetAt(q.x, q.y); val z = engine.wordAt(o)
                                if (o < w.first) engine.select(w.last + 1, z?.first ?: o, show = false) else if (o > w.last + 1) engine.select(w.first, z?.let { it.last + 1 } ?: o, show = false) else engine.select(w.first, w.last + 1, show = false) } }
                            touch.dragging = false; touch.menu = true; touch.handle = true; return@awaitEachGesture
                        }
                        val twice = d.uptimeMillis - lastTap < 300 && (p - lastAt).getDistance() < slop * 3; lastTap = d.uptimeMillis; lastAt = p
                        if (twice) { engine.wordAt(at)?.let { engine.select(it.first, it.last + 1, show = false); touch.menu = true }; ask(); return@awaitEachGesture }
                        val same = focused && !engine.hasSelection && engine.caret == at
                        engine.select(at, show = false); touch.menu = same && !touch.menu; touch.handle = true; ask()
                    }
                }
                .focusRequester(focus).onFocusChanged { focused = it.isFocused; if (!it.isFocused) touch.menu = false }
                .then(InputElement(engine, clips, onClip))
                .onKeyEvent { e -> val k = e.nativeKeyEvent; if (k.action != android.view.KeyEvent.ACTION_DOWN) false else { touch.menu = false; touch.handle = false; HardwareKeys.handle(engine, clips, k, onClip) } }
                .focusable()
                .drawBehind {
                    engine.version.intValue
                    drawIntoCanvas { art.draw(it.nativeCanvas, colors, density.density, sidePx, focused && (blink || touch.dragging), touch.handle && focused, if (engine.text.isEmpty()) labels.hint else null, scroll.isScrollInProgress) }
                },
        ) { _, c ->
            engine.style(fonts, px, colors.text.toArgb(), (px * .35f).toInt(), (px * .8f).toInt(), (px * 5).toInt(), colors.accent.toArgb(), colors.dark)
            engine.resize(max(1, c.maxWidth - 2 * sidePx), c.maxHeight); layout(c.maxWidth, c.maxHeight) {}
        }
        if (touch.menu && !touch.dragging) Menu(engine, clips, touch, art, colors, labels, menuStyle, sidePx, onClip)
    }
    // المؤشر يومض ثم يثبت بعد عشرين ثانية بلا كتابة، فلا يُعاد رسم الشاشة بلا فائدة
    LaunchedEffect(engine, focused) {
        if (focused) snapshotFlow { engine.version.intValue }.collectLatest { blink = true; repeat(40) { delay(500); blink = !blink }; blink = true }
    }
    LaunchedEffect(engine) { var seen = engine.revision; snapshotFlow { engine.version.intValue }.collect { if (engine.revision != seen) { seen = engine.revision; touch.menu = false; touch.handle = false } } }
    LaunchedEffect(engine) { if (engine.openKeyboard) { engine.openKeyboard = false; focus.requestFocus() } }
}

/** النص الظاهر وحده يُقرأ لقارئ الشاشة، لا المستند كله. */
internal fun EditorEngine.visibleRange(): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return 0 to min(text.length, 2000)
    val a = startOf(top); var i = top; var y = -topOffset
    while (i < paragraphs.lastIndex && y + lay(i).height < height) { y += lay(i).height; i++ }
    return a to min(endOf(i), a + 20_000)
}

private enum class Release { UP, MOVED, HELD }
private suspend fun AwaitPointerEventScope.released(id: PointerId, slop: Float): Release {
    var far = Offset.Zero
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return Release.MOVED
        if (c.isConsumed) return Release.MOVED
        if (c.changedToUpIgnoreConsumed()) { c.consume(); return Release.UP }
        far += c.positionChange(); if (far.getDistance() > slop) return Release.MOVED
    }
}
/** يتبع الإصبع حتى يُرفع، ويمرّر المستند إذا وقف عند الحافة. */
private suspend fun AwaitPointerEventScope.follow(id: PointerId, side: Int, edge: Float, e: EditorEngine, at: (Offset) -> Unit) {
    var q: Offset? = null
    while (true) {
        val ev = withTimeoutOrNull(16) { awaitPointerEvent() }
        if (ev != null) { val c = ev.changes.firstOrNull { it.id == id } ?: return; val was = c.positionChange(); c.consume(); if (!c.pressed) return; if (was != Offset.Zero || q != null) q = Offset(c.position.x - side, c.position.y); if (was != Offset.Zero) at(q!!) }
        val y = q?.y ?: continue
        val speed = if (y < edge) (y - edge) / 6 else if (y > e.height - edge) (y - e.height + edge) / 6 else 0f
        if (speed != 0f && ev == null && e.scrollBy(speed.coerceIn(-40f, 40f)) != 0f) at(q!!)
    }
}

internal enum class Grip { START, END, CARET }

/** رسم المستند: التمييز ثم نتائج البحث ثم التحديد ثم النص ثم المؤشر والمقابض. */
internal class Art(private val e: EditorEngine) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path(); private val drop = Path(); private var d = 3f
    private val spots = HashMap<Grip, Pair<Offset, Float>>()   // مركز المقبض، ووسط سطره
    fun grip(p: Offset, reach: Float, caret: Boolean): Grip? = spots.filterKeys { if (e.hasSelection) it != Grip.CARET else it == Grip.CARET && caret }.minByOrNull { (it.value.first - p).getDistance() }?.takeIf { (it.value.first - p).getDistance() < reach }?.key
    fun aim(g: Grip) = spots[g]?.second ?: 0f
    fun spot(g: Grip) = spots[g]?.first

    fun draw(c: android.graphics.Canvas, k: EditorColors, density: Float, side: Int, caret: Boolean, handle: Boolean, hint: String?, moving: Boolean) {
        d = density; spots.clear(); if (e.width <= 0 || e.height <= 0) return
        e.scrollBy(0f); val lo = e.selectionStart; val hi = e.selectionEnd; val hits = e.found; var hit = 0
        c.save(); c.translate(side.toFloat(), 0f)
        var i = e.top; var y = -e.topOffset
        while (i < e.paragraphs.size && y < e.height) {
            val p = e.lay(i); val l = p.layout!!; val s = e.startOf(i); val end = s + l.text.length; val inset = e.inset(i)
            c.save(); c.translate(p.dx.toFloat(), Math.round(y + inset).toFloat())
            if (!p.runs.plain) p.runs.forEach { a, b, f -> f.mark?.let { m -> fill.color = if (e.dark) m.dark else m.light; band(c, l, a, min(b, l.text.length)) } }
            if (hits != null) { hit = first(hits.end, s); while (hit < hits.size && hits.at[hit] < end) { fill.color = (if (hit == e.foundAt) k.foundNow else k.found).toArgb(); band(c, l, max(hits.at[hit], s) - s, min(hits.end[hit], end) - s); hit++ } }
            if (hi > lo && lo < s + p.len && hi > s) {
                fill.color = k.selection.toArgb(); val a = max(lo, s) - s; val b = min(hi, end) - s
                if (b > a) { l.getSelectionPath(a, b, path); c.drawPath(path, fill) }
                if (hi > end && end < s + p.len) { val n = l.lineCount - 1; val x = l.getPrimaryHorizontal(l.text.length); val w = 6 * d; c.drawRect(if (p.rtl) x - w else x, l.getLineTop(n).toFloat(), if (p.rtl) x else x + w, l.getLineBottom(n).toFloat(), fill) }
            }
            if (hint != null) { val q = e.paintOf(p.style.look); val color = q.color; q.color = k.hint.toArgb(); val w = q.measureText(hint); c.drawText(hint, if (p.rtl) l.width - w else 0f, l.getLineBaseline(0).toFloat(), q); q.color = color }
            if (p.style.list != ListKind.NONE) e.marker(i)?.let { mark(c, it, p, l) }
            l.draw(c); c.restore(); y += p.height + inset; i++
        }
        fill.color = k.accent.toArgb()
        if (hi == lo) e.caretAt(hi)?.let { a ->
            if (caret && a.bottom > 0 && a.top < e.height) { val x = a.x.coerceIn(d, e.width - d); c.drawRect(x - d, a.top + d, x + d, a.bottom - d, fill) }
            if (handle && a.bottom > 0 && a.bottom < e.height) pin(c, Grip.CARET, a)
        } else { e.caretAt(lo)?.let { if (it.bottom > 0 && it.bottom < e.height + 4 * d) pin(c, Grip.START, it) }; e.caretAt(hi)?.let { if (it.bottom > 0 && it.bottom < e.height + 4 * d) pin(c, Grip.END, it) } }
        if (moving && !e.fits) { val h = max(36 * d, e.height * .06f); val t = 4 * d + (e.height - h - 8 * d) * e.progress; fill.color = k.accent.copy(alpha = .45f).toArgb(); val x = e.width + side - 6 * d; c.drawRoundRect(x, t, x + 4 * d, t + h, 2 * d, 2 * d, fill) }
        c.restore()
    }
    /** يلوّن خلف الحروف نفسها سطرًا سطرًا، ولا يمتد إلى آخر السطر الفارغ. */
    private fun band(c: android.graphics.Canvas, l: android.text.Layout, a: Int, b: Int) {
        if (b <= a) return
        for (n in l.getLineForOffset(a)..l.getLineForOffset(b - 1)) {
            val from = max(a, l.getLineStart(n)); val to = min(b, l.getLineVisibleEnd(n)); if (to <= from) continue
            val wraps = n < l.lineCount - 1 && to == l.getLineEnd(n)   // كلمة أطول من السطر انقطعت: لا مسافة في آخره
            l.getSelectionPath(from, if (wraps && to - 1 > from) to - 1 else to, path)
            c.save(); c.clipRect(0f, l.getLineTop(n).toFloat(), l.width.toFloat(), l.getLineBottom(n).toFloat()); c.drawPath(path, fill); c.restore()
        }
    }
    /** علامة القائمة أمام أول سطر. إن كان الرقم أطول من مكانه صغر حتى يتسع. */
    private fun mark(c: android.graphics.Canvas, t: String, p: Paragraph, l: android.text.Layout) {
        val q = e.paintOf(p.style.look); val was = q.textSize; val away = e.size * .45f; val m = if (p.rtl) "\u200F$t\u200F" else t
        var w = q.measureText(m); val room = p.indent - away + 12 * d; if (w > room && w > 0) { q.textSize = was * room / w; w = q.measureText(m) }
        c.drawText(m, if (p.rtl) l.width + away else -away - w, l.getLineBaseline(0).toFloat(), q); q.textSize = was
    }
    private fun first(ends: IntArray, at: Int): Int { var lo = 0; var hi = ends.size; while (lo < hi) { val m = (lo + hi) / 2; if (ends[m] > at) hi = m else lo = m + 1 }; return lo }
    private fun pin(c: android.graphics.Canvas, g: Grip, a: EditorEngine.Caret) {
        val r = 9 * d; val cy = a.bottom + r + 3 * d; if (g != Grip.CARET) c.drawRect(a.x - d, a.top, a.x + d, a.bottom + 2 * d, fill)
        drop.rewind(); drop.moveTo(a.x, a.bottom - d); drop.lineTo(a.x + r * .8f, cy - r * .6f); drop.lineTo(a.x - r * .8f, cy - r * .6f); drop.close(); c.drawPath(drop, fill); c.drawCircle(a.x, cy, r, fill)
        spots[g] = Offset(a.x, cy) to (a.top + a.bottom) / 2
    }
}

@Composable
private fun Menu(e: EditorEngine, clips: Clips, touch: EditorTouch, art: Art, k: EditorColors, t: EditorLabels, style: TextStyle, side: Int, onClip: (Int, ClipResult) -> Unit) {
    val density = LocalDensity.current
    // القائمة في مكانها فوق التحديد. إن لم يتسع المكان فوقه نزلت تحته
    Layout(modifier = Modifier, content = {
        Row(Modifier.wrapContentSize().clip(RoundedCornerShape(14.dp)).background(k.menu), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun item(text: String, act: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clickable { act() }.padding(horizontal = 14.dp), Alignment.Center) { BasicText(text, style = style.copy(color = k.onMenu)) }
            if (e.hasSelection) { item(t.cut) { touch.menu = false; onClip(android.R.id.cut, clips.cut()) }; item(t.copy) { touch.menu = false; onClip(android.R.id.copy, clips.copy()) } }
            if (clips.canPaste) item(t.paste) { touch.menu = false; onClip(android.R.id.paste, clips.paste()) }
            if (e.text.isNotEmpty() && e.selectionEnd - e.selectionStart < e.text.length) item(t.selectAll) { e.selectAll() }
        }
    }) { m, c ->
        val p = m.first().measure(c.copy(minWidth = 0, minHeight = 0)); e.version.intValue
        val a = e.caretAt(e.selectionStart); val b = e.caretAt(e.selectionEnd); val g = with(density) { 8.dp.toPx() }; val foot = with(density) { 26.dp.toPx() }
        val above = (a?.top ?: 0f) - p.height - g; val below = (b?.bottom ?: (e.height / 2f)) + foot + g
        val y = if (a != null && above >= 0) above else if (b != null && below + p.height <= e.height) below else (e.height - p.height) / 2f
        val mid = if (a != null && b != null && abs(a.top - b.top) < 2) (a.x + b.x) / 2 else a?.x ?: (e.width / 2f)
        layout(c.maxWidth, c.maxHeight) { p.place(IntOffset((mid + side - p.width / 2).toInt().coerceIn(0, max(0, c.maxWidth - p.width)), y.toInt().coerceIn(0, max(0, e.height - p.height)))) }
    }
}
