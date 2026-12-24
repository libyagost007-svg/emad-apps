package ly.emad.marsam

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The studio at night: deep ink, jade for the one thing to press, brass for what is chosen. */
object C {
    val bg = Color(0xFF0C1318); val panel = Color(0xFF142027); val high = Color(0xFF1D2D35); val line = Color(0xFF2E434C); val ink = Color(0xFFF1F4EF); val soft = Color(0xFF9FB4B8)
    val jade = Color(0xFF3CC9A3); val gold = Color(0xFFE6C98B); val onJade = Color(0xFF04231B); val bad = Color(0xFFFFA594)
}
val Alex = FontFamily(Font(R.font.readex, FontWeight.Normal), Font(R.font.readex_b, FontWeight.Bold))
val Reem = Alex

@Composable fun MarsamTheme(content: @Composable () -> Unit) {
    val t = TextStyle(fontFamily = Alex, color = C.ink)
    MaterialTheme(darkColorScheme(primary = C.jade, onPrimary = C.onJade, background = C.bg, surface = C.panel, onSurface = C.ink, onBackground = C.ink, secondary = C.gold, surfaceContainerHigh = C.panel, outline = C.line),
        typography = Typography().let { it.copy(bodyLarge = t.copy(fontSize = 15.sp, lineHeight = 23.sp), bodyMedium = t.copy(fontSize = 13.sp, lineHeight = 20.sp), labelLarge = t.copy(fontSize = 14.sp), titleLarge = t.copy(fontFamily = Reem, fontSize = 24.sp)) }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}

@Composable fun T(s: String, m: Modifier = Modifier, size: Int = 13, color: Color = C.ink, bold: Boolean = false, align: TextAlign? = null, lines: Int = 1) =
    Text(s, m, color = color, fontSize = size.sp, lineHeight = (size * 1.5f).sp, fontFamily = Alex, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis)

private val ICONS = mapOf(
    "cut" to "M6 4l12 14M18 4L6 18M5 20a2 2 0 1 0 0 -4 2 2 0 0 0 0 4 zM19 20a2 2 0 1 0 0 -4 2 2 0 0 0 0 4 z", "speed" to "M4 17a8 8 0 1 1 16 0 M12 17l4-6", "sound" to "M4 10v4h3l5 4V6l-5 4zM16 9a4 4 0 0 1 0 6 M18.5 6.5a8 8 0 0 1 0 11",
    "text" to "M5 6h14M12 6v13M9 19h6", "fx" to "M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z", "trans" to "M4 6h7v12H4zM20 6l-6 6 6 6z", "size" to "M4 9V4h5M20 15v5h-5M4 15v5h5M20 9V4h-5", "video" to "M4 6h11v12H4zM15 10l5-3v10l-5-3z",
    "photo" to "M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4", "tag" to "M4 12V4h8l8 8-8 8zM8 8h.01", "undo" to "M9 6L4 11l5 5M4 11h10a5 5 0 0 1 0 10 h-3", "redo" to "M15 6l5 5-5 5M20 11H10a5 5 0 0 0 0 10 h3", "plus" to "M12 5v14M5 12h14", "play" to "M8 5v14l11-7z", "pause" to "M8 5v14M16 5v14",
    "out" to "M12 15V4M8 8l4-4 4 4M5 14v6h14v-6", "bin" to "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13", "wand" to "M5 19L15 9M14 4v3M19 9h3M18 5l-2 2M12.500 6.500l5 5", "bg" to "M8 8a4 4 0 1 1 8 0 4 4 0 0 1 -8 0 zM4 20a8 8 0 0 1 16 0", "tune" to "M5 7h9M18 7h1M5 17h2M11 17h8M16 5v4M9 15v4", "crop" to "M7 3v14h14M3 7h14v14",
    "share" to "M12 14V3M8 7l4-4 4 4M6 11H5v10h14V11h-1", "close" to "M6 6l12 12M18 6L6 18", "check" to "M5 12l5 5L19 7", "turn" to "M19 8a8 8 0 1 0 1 6 M19 3v5h-5", "back" to "M9 5l7 7-7 7", "more" to "M12 6h.01M12 12h.01M12 18h.01", "eye" to "M3 12s3-6 9-6 9 6 9 6-3 6-9 6-9-6-9-6zM12 14a2 2 0 1 0 0 -4 2 2 0 0 0 0 4 z", "earlier" to "M15 6l-6 6 6 6", "later" to "M9 6l6 6-6 6", "split" to "M12 3v18M4 7h5v10H4zM15 7h5v10h-5z", "brush" to "M4 20c3 0 5-1 5-4a3 3 0 0 0 -3 -2c-2 0-1 4-2 6zM9 14L18 4l2 2-9 10", "erase" to "M8 19h12M5 14l8-9 6 6-7 8H9z", "move" to "M12 3v18M3 12h18M9 6l3-3 3 3M9 18l3 3 3-3M6 9l-3 3 3 3M18 9l3 3-3 3", "find" to "M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M9 12a3 3 0 1 0 6 0 3 3 0 0 0 -6 0", "sun" to "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0 -8zM12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.500 1.500M17.500 17.500L19 19M5 19l1.500-1.500M17.500 6.500L19 5", "page" to "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6", "layers" to "M12 3l9 5-9 5-9-5zM3 13l9 5 9-5", "shield" to "M12 3l8 3v6c0 5-3.500 8-8 9-4.500-1-8-4-8-9V6zM9 12l2 2 4-4", "gear" to "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0 -6zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2", "gauge" to "M4 16a8 8 0 0 1 16 0M12 16l4-5M4 20h16", "copy" to "M8 8h11v12H8zM5 16V4h11", "pic" to "M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4", "shape" to "M4 4h9v9H4zM16 21a5 5 0 1 0 0 -10 5 5 0 0 0 0 10z", "up" to "M12 19V5M6 11l6-6 6 6", "down" to "M12 5v14M6 13l6 6 6-6", "lock" to "M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3", "film" to "M4 5h16v14H4zM8 5v14M16 5v14"
)
private val drawn = HashMap<String, Path>()
@Composable fun Icon(n: String, m: Modifier = Modifier.size(22.dp), color: Color = C.ink) = Canvas(m) {
    val p = drawn.getOrPut(n) { PathParser().parsePathString(ICONS[n]!!).toPath() }
    scale(size.width / 24f, size.height / 24f, Offset.Zero) { drawPath(p, color, style = Stroke(if (n == "more") 2.8f else 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
}

val round = RoundedCornerShape(14.dp)
/** The main act of a screen. */
@Composable fun Go(s: String, m: Modifier = Modifier, icon: String? = null, on: Boolean = true, click: () -> Unit) =
    Row(m.height(52.dp).alpha(if (on) 1f else .4f).clip(round).background(Brush.verticalGradient(listOf(Color(0xFF6BE0C0), C.jade))).clickable(on, role = Role.Button, onClick = click).padding(horizontal = 14.dp), Arrangement.Center, Alignment.CenterVertically) { if (icon != null) { Icon(icon, Modifier.size(20.dp), C.onJade); Spacer(Modifier.width(8.dp)) }; T(s, size = 15, color = C.onJade, bold = true) }
@Composable fun Soft(s: String, m: Modifier = Modifier, icon: String? = null, on: Boolean = true, warn: Boolean = false, h: Dp = 52.dp, picked: Boolean = false, click: () -> Unit) =
    Row(m.height(h).alpha(if (on) 1f else .4f).clip(round).background(if (picked) C.gold else C.high).border(1.dp, if (picked) C.gold else C.line, round).clickable(on, role = Role.Button, onClick = click).padding(horizontal = 8.dp), Arrangement.Center, Alignment.CenterVertically) { if (icon != null) { Icon(icon, Modifier.size(18.dp), if (warn) C.bad else C.gold); Spacer(Modifier.width(6.dp)) }; T(s, size = 13, color = if (warn) C.bad else if (picked) C.panel else C.ink, bold = picked) }
@Composable fun Round(icon: String, name: String, m: Modifier = Modifier, on: Boolean = true, main: Boolean = false, size: Dp = 48.dp, click: () -> Unit) =
    Box(m.size(size).alpha(if (on) 1f else .35f).clip(CircleShape).background(if (main) C.jade else C.high).clickable(on, role = Role.Button, onClick = click).semantics { contentDescription = name }, Alignment.Center) { Icon(icon, Modifier.size(size * .46f), if (main) C.onJade else C.ink) }
/** One choice out of a few, all in view. */
@Composable fun <V> Seg(items: List<Pair<V, String>>, cur: V?, m: Modifier = Modifier, h: Dp = 40.dp, pick: (V) -> Unit) = Row(m.fillMaxWidth().height(h).clip(round).background(C.panel).border(1.dp, C.line, round).padding(3.dp), Arrangement.spacedBy(2.dp)) {
    for ((v, s) in items) Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (v == cur) C.gold else Color.Transparent).clickable(role = Role.Tab) { pick(v) }.semantics { if (v == cur) stateDescription = "محدّد" }, Alignment.Center) { T(s, size = 12, color = if (v == cur) Color(0xFF2A2008) else C.soft, bold = v == cur) }
}
/** A thick, easy slider with its name and value written on it. */
@Composable fun Slide(name: String, v: Float, range: ClosedFloatingPointRange<Float>, m: Modifier = Modifier, show: (Float) -> String = { "${(it * 100).toInt()}٪" }, on: Boolean = true, start: () -> Unit = {}, done: () -> Unit = {}, set: (Float) -> Unit) {
    val f by rememberUpdatedState(set); val b by rememberUpdatedState(start); val e by rememberUpdatedState(done); val span = range.endInclusive - range.start; val k = ((v - range.start) / span).coerceIn(0f, 1f)
    Box(m.fillMaxWidth().height(44.dp).alpha(if (on) 1f else .4f).clip(round).background(C.panel).border(1.dp, C.line, round).semantics { contentDescription = name; stateDescription = show(v) }
        .pointerInput(on, range) { if (on) awaitEachGesture { val d = awaitFirstDown(); b()
            fun at(x: Float) { f(range.start + (1 - x / size.width).coerceIn(0f, 1f) * span) }
            at(d.position.x); d.consume(); drag(d.id) { it.consume(); at(it.position.x) }; e() } }) {
        val a by animateFloatAsState(k, label = ""); Canvas(Modifier.fillMaxSize()) { val w = size.width * a; drawRect(Brush.horizontalGradient(listOf(Color(0xFF1F6E5C), Color(0xFF17463F)), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height)); drawRoundRect(C.gold, Offset((size.width - w - 2.dp.toPx()).coerceIn(4.dp.toPx(), size.width - 8.dp.toPx()), size.height * .25f), Size(4.dp.toPx(), size.height * .5f), CornerRadius(4f)) }
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { T(name, size = 13); T(show(v), size = 13, color = C.gold, bold = true) }
    }
}
/** The place for information: always at the top. */
@Composable fun Top(title: String, info: String, m: Modifier = Modifier, warn: String? = null) = Column(m.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontFamily = Reem, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = C.ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(8.dp)); T(info, size = 13, color = C.gold) }
    if (warn != null) Note(warn, Modifier.padding(top = 6.dp))
}
@Composable fun Note(s: String, m: Modifier = Modifier, act: String? = null, click: () -> Unit = {}) = Row(m.fillMaxWidth().clip(round).background(Color(0xFF263A2F)).padding(horizontal = 12.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    T(s, Modifier.weight(1f), size = 12, color = Color(0xFFDDEFE0), lines = 4); if (act != null) Soft(act, h = 36.dp, click = click)
}
/** A sheet that rises from the bottom, where the thumb is. */
@Composable fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) { androidx.activity.compose.BackHandler { close() }; DisposableEffect(Unit) { sheets++; onDispose { sheets-- } }; Box(Modifier.fillMaxSize().background(Color(0xB0000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); close() } }, Alignment.BottomCenter) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(C.panel).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }.navigationBarsPadding().imePadding().padding(18.dp), Arrangement.spacedBy(12.dp), content = content)
} }
/** How many sheets are open now; what lies under one is covered on purpose. */
var sheets = 0
