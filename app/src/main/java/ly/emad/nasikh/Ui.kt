package ly.emad.nasikh

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ليل كحلي، والورق وحده الأبيض، والضوء السماوي لا يظهر إلا حيث يعمل الماسح
val Night = Color(0xFF071429)
val Deep = Color(0xFF0D2243)
val Raised = Color(0xFF16345F)
val Beam = Color(0xFF74D3FF)
val Paper = Color(0xFFF4F9FF)
val Mist = Color(0xFFA5BDDA)
val Alarm = Color(0xFFFF9A94)

val Tajawal = FontFamily(Font(R.font.tajawal_regular, FontWeight.Normal), Font(R.font.tajawal_medium, FontWeight.Medium), Font(R.font.tajawal_bold, FontWeight.Bold))

@Composable fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Beam, onPrimary = Night, background = Night, surface = Deep, onSurface = Paper, onBackground = Paper, error = Alarm)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalTextStyle provides TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 16.sp, lineHeight = 24.sp), content = content)
    }
}

fun size(b: Long): String = if (b < 1024 * 1000) "${(b + 512) / 1024} ك.ب" else String.format(Locale.US, "%.1f م.ب", b / 1048576f)
fun pagesWord(n: Int) = when { n == 1 -> "صفحة واحدة"; n == 2 -> "صفحتان"; n in 3..10 -> "$n صفحات"; else -> "$n صفحة" }

/** ضغطة عادية، وضغطة مطوّلة (تفتح وضع الاختيار في المكتبة). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.press(onLong: () -> Unit, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val h = LocalHapticFeedback.current
    val s by animateFloatAsState(if (down) .93f else 1f, spring(.42f, 700f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }.combinedClickable(src, null, role = Role.Button, onLongClick = { h.performHapticFeedback(HapticFeedbackType.LongPress); onLong() }) { if (Nav.calm()) { h.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } }
}
fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val h = LocalHapticFeedback.current
    val s by animateFloatAsState(if (down) .93f else 1f, spring(.42f, 700f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, enabled, role = Role.Button) { if (Nav.calm()) { h.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } }
}

@Composable fun RoundIcon(icon: ImageVector, label: String, modifier: Modifier = Modifier, on: Boolean = false, tint: Color = Paper, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (on) Beam else Raised.copy(alpha = .72f), label = "bg")
    Box(modifier.press(onClick = onClick).semantics { contentDescription = label }.size(46.dp).clip(CircleShape).background(bg), Alignment.Center) { Icon(icon, null, Modifier.size(23.dp), tint = if (on) Night else tint) }
}

@Composable fun WideButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    val a by animateFloatAsState(if (enabled) 1f else .45f, label = "a")
    Row(modifier.press(enabled && !busy, onClick).semantics { contentDescription = text }.alpha(a).height(56.dp).clip(RoundedCornerShape(18.dp)).background(if (primary) Beam else Raised).then(if (busy) Modifier.sweep() else Modifier).padding(horizontal = 18.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = if (primary) Night else Paper); Spacer(Modifier.width(10.dp)) }
        Text(text, color = if (primary) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
    }
}

/** شعاع الماسح يمرّ فوق أي عنصر ما دام يعمل. */
fun Modifier.sweep(color: Color = Beam, ms: Int = 1300): Modifier = composed {
    val t by rememberInfiniteTransition(label = "sweep").animateFloat(-.15f, 1.15f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "t")
    drawWithContent {
        drawContent(); val y = size.height * t; val band = size.height * .28f
        drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = .38f)), y - band, y), Offset(0f, y - band), Size(size.width, band))
        drawRect(color, Offset(0f, y), Size(size.width, 2.dp.toPx()))
    }
}

private val cache = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }
suspend fun picture(f: File, ver: Int, px: Int): Bitmap? {
    val k = "${f.path}|$ver|$px"; cache.get(k)?.let { return it }
    return withContext(Dispatchers.IO) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return@withContext null
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
        BitmapFactory.decodeFile(f.path, o)?.also { cache.put(k, it) }
    }
}

/** صفحة ممسوحة: ورقة بيضاء، وفوقها الشعاع ما دامت تُعالَج. */
@Composable fun Sheet(p: PageItem, px: Int, modifier: Modifier = Modifier, corner: Dp = 6.dp, fit: ContentScale = ContentScale.Crop, whole: Boolean = false, back: Color = Color.White) {
    // الصورة وعدد اللفات اللي فيها: لو دوّرها، الصورة الظاهرة تلف على طول، والصورة المجهزة تاخذ مكانها لما توجد
    var shown by remember(p) { mutableStateOf<Pair<Bitmap, Int>?>(null) }; val bmp = shown?.first
    LaunchedEffect(p, p.ver, px) {
        // الصفحة لسا ما تجهزتش: نورّوه الصورة الأصلية على طول، باش يعرف لو تحتاج تدوير بلا ما يستنى
        if (whole && p.ver == 0 && shown == null && !p.view.exists()) quick(p, px)?.let { if (shown == null) shown = it to 0 }
        val t = p.vturns; picture(p.view, p.ver, px)?.let { shown = it to t }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(if (p.ver == 0 && bmp == null) Color(0xFFC9D8EA) else back).then(if (p.busy || (bmp == null && !p.failed)) Modifier.sweep(Color(0xFF1C9BE0)) else Modifier), Alignment.Center) {
        androidx.compose.animation.Crossfade(shown, animationSpec = tween(420), label = "sheet") { s -> if (s != null) {
            val b = s.first; val a by animateFloatAsState((p.turns - s.second) * 90f, spring(.8f, 380f), label = "turn")
            if (a == 0f && !whole) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = fit, alignment = Alignment.TopCenter)
            else { val im = remember(b) { b.asImageBitmap() }; androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val k0 = minOf(size.width / b.width, size.height / b.height); val k1 = minOf(size.width / b.height, size.height / b.width); val t = kotlin.math.abs(kotlin.math.sin(Math.toRadians(a.toDouble()))).toFloat(); val k = k0 + (k1 - k0) * t
                val w = b.width * k; val h = b.height * k
                rotate(a) { drawImage(im, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium) } } }
        } else Spacer(Modifier.fillMaxSize()) }
        if (p.failed) Text(if (p.dark) "الصورة مظلمة\nأعد التقاطها" else "لم تُضبط\nأعد التقاطها", color = Color(0xFFB3261E), fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** الصورة كما انلقطت، مصغّرة وفي اتجاهها، قبل ما تكمّل المعالجة. */
private suspend fun quick(p: PageItem, px: Int): Bitmap? = withContext(Dispatchers.IO) { runCatching {
    val f = if (p.raw.exists()) p.raw else p.src; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return@runCatching null
    o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
    val d = when (androidx.exifinterface.media.ExifInterface(f).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    val b = BitmapFactory.decodeFile(f.path, o) ?: return@runCatching null
    if (d == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(d) }, true)
}.getOrNull() }

/** زر تدوير على الصفحة نفسها: كل ضغطة ربع لفة. */
@Composable fun TurnButton(p: PageItem, n: Int, modifier: Modifier = Modifier) =
    Box(modifier.press { Engine.rotate(p) }.semantics { contentDescription = "تدوير الصفحة $n" }.size(44.dp).padding(3.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Beam), Alignment.Center) { Icon(Icons.Rounded.RotateRight, null, Modifier.size(23.dp), tint = Night) }

/** الصور اللي اختارها من الاستوديو: يعدّل اتجاه أي وحدة قبل ما يكمّل. */
@Composable fun TurnPages(pages: List<PageItem>, first: Int, title: String, done: () -> Unit) {
    Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Text("اضغط زر التدوير على أي صورة ليست في اتجاهها الصحيح", color = Mist, fontSize = 14.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3), Modifier.fillMaxWidth().heightIn(max = 380.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(pages.size, key = { pages[it].id }) { i -> Box { Sheet(pages[i], 320, Modifier.fillMaxWidth().aspectRatio(.8f), 10.dp, whole = true, back = Raised); TurnButton(pages[i], first + i, Modifier.align(Alignment.BottomEnd).padding(4.dp)) } }
    }
    WideButton("تم", Icons.Rounded.Done, Modifier.fillMaxWidth(), onClick = done)
}

// ---------- رسم الشعاع داخل رباعي مائل ----------
fun mix(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
fun quadPath(q: List<Offset>) = Path().apply { moveTo(q[0].x, q[0].y); for (i in 1..3) lineTo(q[i].x, q[i].y); close() }

fun DrawScope.beamIn(q: List<Offset>, t: Float, dir: Float, strength: Float = 1f) {
    val path = quadPath(q)
    fun l(v: Float) = mix(q[0], q[3], v)
    fun r(v: Float) = mix(q[1], q[2], v)
    clipPath(path) {
        val n = 14; val band = .30f
        for (i in 0 until n) { // أثر الضوء خلف الخط، متدرّج ومائل مع الورقة
            val a = t - dir * band * i / n; val b = t - dir * band * (i + 1) / n
            drawPath(quadPath(listOf(l(a), r(a), r(b), l(b))), Beam.copy(alpha = .42f * strength * (1 - i / n.toFloat()) * (1 - i / n.toFloat())))
        }
    }
    if (t in 0f..1f) {
        drawLine(Beam.copy(alpha = .35f * strength), l(t), r(t), 11.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White.copy(alpha = strength), l(t), r(t), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

fun DrawScope.edge(q: List<Offset>, color: Color, w: Dp) = drawPath(quadPath(q), color, style = Stroke(w.toPx(), join = StrokeJoin.Round))

/** يرسم جزءا من محيط الرباعي: عدّاد الالتقاط التلقائي. */
fun DrawScope.trace(q: List<Offset>, f: Float, color: Color, w: Dp) {
    if (f <= 0f) return
    val full = quadPath(q); val m = PathMeasure().apply { setPath(full, true) }; val o = Path(); m.getSegment(0f, m.length * f, o, true)
    drawPath(o, color, style = Stroke(w.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** صورة تُشدّ من رباعي إلى رباعي بمنظور حقيقي. */
fun DrawScope.warped(b: Bitmap, src: List<Offset>, dst: List<Offset>, paint: android.graphics.Paint, clipTo: List<Offset> = dst) {
    val m = android.graphics.Matrix(); val s = FloatArray(8) { if (it % 2 == 0) src[it / 2].x else src[it / 2].y }; val d = FloatArray(8) { if (it % 2 == 0) dst[it / 2].x else dst[it / 2].y }
    if (!m.setPolyToPoly(s, 0, d, 0, 4)) return
    val c = drawContext.canvas.nativeCanvas; c.save(); c.clipPath(quadPath(clipTo).asAndroidPath()); c.concat(m); c.drawBitmap(b, 0f, 0f, paint); c.restore()
}

/** الورقة المائلة التي تستوي تحت الضوء: علامة التطبيق. */
@Composable fun Hero(modifier: Modifier = Modifier) {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); k.animateTo(1f, tween(1900, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val w = size.width; val h = size.height; val t = k.value
        val tilt = listOf(Offset(w * .34f, h * .20f), Offset(w * .80f, h * .10f), Offset(w * .92f, h * .76f), Offset(w * .10f, h * .90f))
        val fh = minOf(h * .84f, w * .70f * 1.414f); val pw = fh / 1.414f; val x = (w - pw) / 2; val y0 = (h - fh) / 2; val flat = listOf(Offset(x, y0), Offset(x + pw, y0), Offset(x + pw, y0 + fh), Offset(x, y0 + fh))
        val e = ((t - .25f) / .75f).coerceIn(0f, 1f); val q = List(4) { mix(tilt[it], flat[it], e) }
        drawPath(quadPath(q.map { it + Offset(0f, 14.dp.toPx()) }), Color.Black.copy(alpha = .25f))
        drawPath(quadPath(q), lerp(Color(0xFFB9C9DD), Paper, t))
        fun row(v: Float, a: Float, b: Float, c: Color, sw: Float) { val l = mix(q[0], q[3], v); val r = mix(q[1], q[2], v); drawLine(c, mix(r, l, a), mix(r, l, b), sw, StrokeCap.Round) }
        val ink = Color(0xFF24466F); row(.14f, .26f, .74f, ink, 5.dp.toPx())
        listOf(.28f to .9f, .37f to .84f, .46f to .9f, .55f to .6f, .68f to .9f, .77f to .5f).forEach { (v, b) -> row(v, .1f, b, ink.copy(alpha = .38f), 3.dp.toPx()) }
        if (t < 1f) beamIn(q, t * 1.25f - .05f, 1f)
    }
}

@Composable fun Shade(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.animation.AnimatedVisibility(visible, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0xCC030A17)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss), Alignment.BottomCenter) {
            Column(Modifier.animateEnterExit(androidx.compose.animation.slideInVertically(spring(.8f, 380f)) { it }, androidx.compose.animation.slideOutVertically { it }).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {}
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Deep).navigationBarsPadding().imePadding().padding(22.dp), Arrangement.spacedBy(12.dp), content = content)
        }
    }
}
