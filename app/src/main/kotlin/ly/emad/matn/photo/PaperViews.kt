package ly.emad.matn.photo

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ly.emad.matn.R
import ly.emad.matn.paper.PageState
import ly.emad.matn.paper.Spot
import ly.emad.matn.paper.spots
import ly.emad.matn.ui.IconBtn
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.tones
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** أين تقع الورقة داخل مساحتها قبل أي تكبير. */
class Fitted(val scale: Float, val x: Float, val y: Float) { companion object { fun of(vw: Float, vh: Float, w: Float, h: Float, pad: Float = 0f): Fitted { val s = min((vw - 2 * pad) / w, (vh - 2 * pad) / h); return Fitted(s, (vw - w * s) / 2, (vh - h * s) / 2) } } }

private val RED = Color(0xFFC41E2C)
/** الورقة وفوقها ما تغيّر. لمسة على كلمة تختارها، وإصبعان للتكبير. */
@Composable fun PaperView(flat: Bitmap, page: PageState, images: Map<Int, Bitmap>, picked: Pair<Int, Int>?, original: Boolean, tap: ((Pair<Int, Int>?) -> Unit)?, modifier: Modifier = Modifier) {
    val whole = remember(flat) { flat.setHasMipMap(true); flat.asImageBitmap() }; val spots = remember(page.lines, page.patches) { page.spots() }; val now by rememberUpdatedState(spots); val act by rememberUpdatedState(tap)
    var size by remember { mutableStateOf(IntSize.Zero) }; var zoom by remember(flat) { mutableFloatStateOf(1f) }; var move by remember(flat) { mutableStateOf(Offset.Zero) }
    val w = flat.width.toFloat(); val h = flat.height.toFloat(); val dp = LocalDensity.current.density; val pad = 6 * dp; val name = stringResource(R.string.paper_view); val mark = tones.primary
    fun fit() = Fitted.of(size.width.toFloat(), size.height.toFloat(), w, h, pad)
    fun clamp(o: Offset, z: Float): Offset { val f = fit(); val mx = max(0f, (w * f.scale * z - size.width) / 2 + pad * 4); val my = max(0f, (h * f.scale * z - size.height) / 2 + pad * 4); return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my)) }
    fun toPage(p: Offset): Offset { val s = fit().scale * zoom; return Offset((p.x - size.width / 2f - move.x) / s + w / 2, (p.y - size.height / 2f - move.y) / s + h / 2) }
    val spot = picked?.let { (l, i) -> spots.firstOrNull { it.line == l && it.word == i } }
    LaunchedEffect(picked, size) { val s = spot ?: return@LaunchedEffect; if (size.width == 0) return@LaunchedEffect; val f = fit(); val want = (30 * dp / ((s.y1 - s.y0) * f.scale)).coerceIn(1f, 6f); zoom = max(zoom, want); val k = f.scale * zoom; move = clamp(Offset((w / 2 - (s.x0 + s.x1) / 2) * k, (h / 2 - (s.y0 + s.y1) / 2) * k), zoom) }
    Box(modifier.clipToBounds().background(tones.back)) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = name }.onSizeChanged { size = it; move = clamp(move, zoom) }
            .pointerInput(flat) { detectTransformGestures { c, pan, z, _ -> val to = (zoom * z).coerceIn(1f, 8f); val k = to / zoom; val at = Offset(c.x - size.width / 2f, c.y - size.height / 2f); move = clamp((move - at) * k + at + pan, to); zoom = to } }
            .pointerInput(flat) { detectTapGestures(onDoubleTap = { c -> if (zoom > 1.2f) { zoom = 1f; move = Offset.Zero } else { val at = Offset(c.x - size.width / 2f, c.y - size.height / 2f); move = clamp((move - at) * 2.6f + at, 2.6f); zoom = 2.6f } }) { c -> val f = act ?: return@detectTapGestures; val p = toPage(c); val slop = 10 * dp / (fit().scale * zoom); f(near(now, p, slop)?.let { it.line to it.word }) } }) {
            if (size.width == 0) return@Canvas; val s = fit().scale * zoom
            withTransform({ translate(size.width / 2f + move.x, size.height / 2f + move.y); scale(s, s, Offset.Zero); translate(-w / 2, -h / 2) }) {
                drawImage(whole, filterQuality = FilterQuality.Medium)
                if (!original) { for ((l, p) in page.patches) images[l]?.let { if (!it.hasMipMap()) it.setHasMipMap(true); drawImage(it.asImageBitmap(), dstOffset = IntOffset(p.x, p.y), filterQuality = FilterQuality.Medium) }
                    for (p in page.patches.values) for (d in p.done) drawRect(RED, Offset(d.box[0].toFloat(), d.box[3] + 3 / s), Size((d.box[2] - d.box[0]).toFloat(), 2 * dp / s), alpha = .85f)
                    if (spot != null) { val g = 4 * dp / s; val a = Offset(spot.x0 - g, spot.y0 - g); val z = Size(spot.x1 - spot.x0 + 2 * g, spot.y1 - spot.y0 + 2 * g); drawRect(mark, a, z, alpha = .16f); drawRect(mark, a, z, style = Stroke(2 * dp / s)) } }
            }
        }
        if (zoom > 1.05f) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape).background(tones.surface)) { IconBtn(Icons.whole, stringResource(R.string.fit_page), tones.ink) { zoom = 1f; move = Offset.Zero } }
    }
}
private fun near(l: List<Spot>, p: Offset, slop: Float): Spot? = l.map { s -> val dx = max(0f, max(s.x0 - p.x, p.x - s.x1)); val dy = max(0f, max(s.y0 - p.y, p.y - s.y1)); s to hypot(dx, dy) }.filter { it.second <= slop }.minByOrNull { it.second }?.first

/** نقطة على الصورة كما تظهر بعد [turn] أرباع. */
internal fun turned(x: Float, y: Float, turn: Int): Offset { var a = x; var b = y; repeat(turn % 4) { val t = a; a = 1 - b; b = t }; return Offset(a, b) }
internal fun unturned(x: Float, y: Float, turn: Int) = turned(x, y, (4 - turn % 4) % 4)

/** الصورة وأربع زوايا تُسحب بالإصبع، ومكبّر يُظهر ما تحت الإصبع. */
@Composable fun CornersView(src: Bitmap, quad: List<Float>, turn: Int, change: (List<Float>) -> Unit, modifier: Modifier = Modifier) {
    val image = remember(src) { src.setHasMipMap(true); src.asImageBitmap() }; var size by remember { mutableStateOf(IntSize.Zero) }; var held by remember { mutableIntStateOf(-1) }; val q by rememberUpdatedState(quad); val set by rememberUpdatedState(change)
    val dp = LocalDensity.current.density; val across = turn % 2 == 1; val w = (if (across) src.height else src.width).toFloat(); val h = (if (across) src.width else src.height).toFloat(); val name = stringResource(R.string.corners_view); val edge = Color(0xFFE9BDEC); val knob = Color(0xFF5A2A5E)
    fun fit() = Fitted.of(size.width.toFloat(), size.height.toFloat(), w, h, 20 * dp)
    fun at(i: Int, l: List<Float> = q): Offset { val f = fit(); val p = turned(l[i * 2], l[i * 2 + 1], turn); return Offset(f.x + p.x * w * f.scale, f.y + p.y * h * f.scale) }
    fun DrawScope.picture(s: Float, x: Float, y: Float) = withTransform({ translate(x + w * s / 2, y + h * s / 2); rotate(90f * turn, Offset.Zero); scale(s, s, Offset.Zero); translate(-src.width / 2f, -src.height / 2f) }) { drawImage(image, filterQuality = FilterQuality.Medium) }
    Canvas(modifier.clipToBounds().background(tones.back).semantics { contentDescription = name }.onSizeChanged { size = it }.pointerInput(src, turn) { awaitEachGesture {
        val d = awaitFirstDown(); val i = (0..3).minBy { (at(it) - d.position).getDistance() }; if ((at(i) - d.position).getDistance() > 44 * dp) return@awaitEachGesture
        held = i; var p = at(i); d.consume()
        while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; p += c.positionChange(); c.consume(); val f = fit(); val n = unturned(((p.x - f.x) / (w * f.scale)).coerceIn(0f, 1f), ((p.y - f.y) / (h * f.scale)).coerceIn(0f, 1f), turn); val to = q.toMutableList().also { it[i * 2] = n.x; it[i * 2 + 1] = n.y }; if (convex(to)) set(to) }
        held = -1 } }) {
        if (size.width == 0) return@Canvas; val f = fit(); picture(f.scale, f.x, f.y); val p = List(4) { at(it, quad) }
        val shape = Path().apply { moveTo(p[0].x, p[0].y); for (k in 1..3) lineTo(p[k].x, p[k].y); close() }; drawPath(shape, edge.copy(alpha = .18f)); drawPath(shape, edge, style = Stroke(2.5f * dp)); for (o in p) { drawCircle(Color.White, 11 * dp, o); drawCircle(knob, 11 * dp, o, style = Stroke(3.5f * dp)) }
        if (held >= 0) { val o = p[held]; val r = 52 * dp; val c = Offset(if (o.x < size.width / 2) size.width - r - 12 * dp else r + 12 * dp, r + 12 * dp); clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }) { drawRect(Color.Black, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r)); val k = 3f; picture(f.scale * k, c.x - (o.x - f.x) * k, c.y - (o.y - f.y) * k) }; drawCircle(Color.White, r, c, style = Stroke(3 * dp)); drawLine(knob, Offset(c.x - 10 * dp, c.y), Offset(c.x + 10 * dp, c.y), 2 * dp); drawLine(knob, Offset(c.x, c.y - 10 * dp), Offset(c.x, c.y + 10 * dp), 2 * dp) }
    }
}
/** الزوايا الأربع تبقى شكلًا بلا تقاطع وبمساحة. */
internal fun convex(q: List<Float>): Boolean { var sign = 0; for (i in 0..3) { val a = i * 2; val b = (i + 1) % 4 * 2; val c = (i + 2) % 4 * 2; val z = (q[b] - q[a]) * (q[c + 1] - q[b + 1]) - (q[b + 1] - q[a + 1]) * (q[c] - q[b]); if (z < .004f) return false; sign++ }; return sign == 4 }
