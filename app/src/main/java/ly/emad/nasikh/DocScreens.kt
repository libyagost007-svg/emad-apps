package ly.emad.nasikh

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import kotlin.math.hypot

@Composable fun DocScreen(d: Doc, fresh: Boolean) {
    val act = rememberActions(); var merging by remember { mutableStateOf(fresh) }; var menu by remember { mutableStateOf(false) }
    LaunchedEffect(d.pages.size) { if (d.pages.isEmpty()) { Store.delete(d); Nav.home() } }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f))) {
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 150.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(span = { GridItemSpan(3) }, key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        RoundIcon(Icons.Rounded.Home, "الرئيسية") { Nav.home() }
                        Text("${pagesWord(d.pages.size)}، ${size(d.bytes())}", Modifier.weight(1f), color = Mist, textAlign = TextAlign.Center)
                        RoundIcon(Icons.Rounded.Delete, "حذف المستند", tint = Alarm) { menu = true }
                    }
                    var draft by remember(d.title, d.naming) { mutableStateOf(if (d.title.isBlank()) d.shownTitle else d.title) }
                    NameField(draft, d.naming) { draft = it; d.title = it; d.autoTitle = it.isBlank(); Store.save(d) }
                    ModePick(d.mode) { Engine.setMode(d, it) }
                }
            }
            itemsIndexed(d.pages, key = { _, p -> p.id }) { i, p ->
                Column(Modifier.animateItem(placementSpec = spring(.75f, 300f)).press { Nav.go(Scr.View(d, p)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Sheet(p, 320, Modifier.fillMaxWidth().aspectRatio(.707f).shadow(8.dp, RoundedCornerShape(6.dp))); Text("${i + 1}", Modifier.padding(top = 6.dp), color = Mist, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            item(key = "add") {
                Box(Modifier.animateItem().press { Nav.go(Scr.Cam(d)) }.fillMaxWidth().aspectRatio(.707f).clip(RoundedCornerShape(6.dp)).background(Raised.copy(alpha = .55f)), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Rounded.AddAPhoto, null, Modifier.size(28.dp), tint = Beam); Text("أضف صفحة", Modifier.padding(top = 8.dp), color = Beam, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Night, Night))).navigationBarsPadding().padding(18.dp, 34.dp, 18.dp, 18.dp), Arrangement.spacedBy(12.dp)) {
            WideButton("حفظ", Icons.Rounded.Download, Modifier.weight(1f), busy = act.working == "save" + d.id) { act.save(d) }
            WideButton("مشاركة", Icons.Rounded.Share, Modifier.weight(1f), primary = false, busy = act.working == "share" + d.id) { act.share(d) }
        }
        Confirm(menu, "نحذف المستند كله؟", "ينحذف من التطبيق بكل صفحاته نهائيا.", "حذف المستند", { menu = false }) { menu = false; Nav.home(); Store.delete(d); Nav.say("انحذف المستند") }
        AnimatedVisibility(merging, enter = fadeIn(), exit = fadeOut(tween(420)) + scaleOut(tween(420), 1.08f)) { Merging(d) { merging = false } }
    }
}

@Composable private fun ModePick(m: Mode, pick: (Mode) -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .6f)).padding(4.dp)) {
        Mode.entries.forEach { e ->
            val bg by animateColorAsState(if (e == m) Paper else Color.Transparent, label = "m"); val fg by animateColorAsState(if (e == m) Night else Paper, label = "f")
            Box(Modifier.weight(if (e == Mode.BW) 1.35f else 1f).fillMaxHeight().press { pick(e) }.clip(RoundedCornerShape(12.dp)).background(bg), Alignment.Center) { Text(e.label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

/** بعد «إنهاء»: الصفحات تتجمّع واحدة فوق الأخرى في ملف واحد، والشعاع يضبطها. */
@Composable private fun Merging(d: Doc, done: () -> Unit) {
    val ps = remember { d.pages.takeLast(7) }; val k = remember { Animatable(0f) }; val ready = d.pages.count { it.done }
    LaunchedEffect(Unit) { k.animateTo(1f, tween(1100 + ps.size * 130, easing = LinearEasing)); var left = 5000; while (d.pages.any { it.busy } || (left > 0 && d.pages.any { !it.done })) { delay(60); left -= 60 }; delay(380); done() }
    Box(Modifier.fillMaxSize().background(Night).pointerInput(Unit) { detectTapGestures { } }, Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(300.dp, 340.dp), Alignment.Center) {
                ps.forEachIndexed { i, p ->
                    val t = FastOutSlowInEasing.transform(((k.value * (1 + ps.size * .12f)) - i * .12f).coerceIn(0f, 1f)); val a = (i - (ps.size - 1) / 2f)
                    Sheet(p, 420, Modifier.size(190.dp, 268.dp).graphicsLayer { translationX = a * 120.dp.toPx() * (1 - t) + a * 1.5.dp.toPx(); translationY = (kotlin.math.abs(a) * 26 - 40).dp.toPx() * (1 - t) - i * 2.dp.toPx(); rotationZ = a * 13f * (1 - t); scaleX = .72f + .28f * t; scaleY = scaleX; alpha = (t * 5f).coerceAtMost(1f); shadowElevation = 10.dp.toPx(); shape = RoundedCornerShape(6.dp) })
                }
                Box(Modifier.size(192.dp, 270.dp).clip(RoundedCornerShape(6.dp)).sweep(Color(0xFF1C9BE0), 900))
            }
            Text(if (ready < d.pages.size) "نضبط الصفحة ${ready + 1} من ${d.pages.size}" else "جاهز", Modifier.padding(top = 30.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(if (d.pages.size > 1) "ونجمّعهم في ملف PDF واحد" else "ونجهّز ملف PDF", Modifier.padding(top = 4.dp), color = Mist)
        }
    }
}

@Composable fun Confirm(show: Boolean, title: String, body: String, yes: String, close: () -> Unit, ok: () -> Unit) {
    if (show) androidx.activity.compose.BackHandler { close() }
    Shade(show, close) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold); Text(body, color = Mist)
        WideButton(yes, Icons.Rounded.Delete, Modifier.fillMaxWidth(), onClick = ok); WideButton("رجوع", null, Modifier.fillMaxWidth(), primary = false, onClick = close)
    }
}

// ---------- صفحة واحدة ----------
@Composable fun ViewScreen(d: Doc, start: PageItem) {
    val pager = rememberPagerState(d.pages.indexOf(start).coerceAtLeast(0)) { d.pages.size }; var crop by remember { mutableStateOf<PageItem?>(null) }; var ask by remember { mutableStateOf(false) }; var zoomed by remember { mutableStateOf(false) }
    val p = d.pages.getOrNull(pager.currentPage.coerceAtMost(d.pages.lastIndex.coerceAtLeast(0)))
    LaunchedEffect(d.pages.size) { if (d.pages.isEmpty()) Nav.pop() }
    Box(Modifier.fillMaxSize().background(Night)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.Close, "رجوع") { Nav.pop() }; Text("الصفحة ${pager.currentPage + 1} من ${d.pages.size}", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center); Spacer(Modifier.width(46.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !zoomed, key = { d.pages.getOrNull(it)?.id ?: it }) { i -> d.pages.getOrNull(i)?.let { ZoomPage(it) { z -> if (i == pager.currentPage) zoomed = z } } }
            if (p != null) Row(Modifier.fillMaxWidth().padding(12.dp, 14.dp), Arrangement.SpaceEvenly) {
                Tool(Icons.Rounded.CameraAlt, "إعادة التقاط") { Nav.go(Scr.Cam(d, p)) }
                Tool(Icons.Rounded.Crop, "ضبط الحواف") { if (p.quad != null) crop = p }
                Tool(Icons.Rounded.RotateRight, "تدوير") { Engine.rotate(p) }
                Tool(Icons.Rounded.Delete, "حذف", Alarm) { ask = true }
            }
        }
        Confirm(ask, "نحذف الصفحة ${pager.currentPage + 1}؟", "باقي الصفحات تقعد كما هي.", "حذف الصفحة", { ask = false }) { ask = false; p?.let { it.token++; d.pages.remove(it); it.wipe(); Store.save(d); if (d.pages.isEmpty() && Nav.stack.none { s -> s is Scr.Cam }) Store.delete(d) } }
        AnimatedVisibility(crop != null, enter = fadeIn(), exit = fadeOut()) { var last by remember { mutableStateOf(crop) }; if (crop != null) last = crop; last?.let { CropEditor(it) { q -> crop = null; if (q != null) Engine.recrop(it, q) } } }
    }
}

@Composable private fun Tool(icon: ImageVector, text: String, tint: Color = Paper, onClick: () -> Unit) =
    Column(Modifier.press(onClick = onClick).width(82.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Raised), Alignment.Center) { Icon(icon, null, Modifier.size(25.dp), tint = tint) }; Text(text, Modifier.padding(top = 6.dp), color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun ZoomPage(p: PageItem, onZoom: (Boolean) -> Unit) {
    var z by remember { mutableFloatStateOf(1f) }; var o by remember { mutableStateOf(Offset.Zero) }; var box by remember { mutableStateOf(IntSize.Zero) }
    fun hold(v: Offset) = Offset(v.x.coerceIn(-box.width * (z - 1) / 2, box.width * (z - 1) / 2), v.y.coerceIn(-box.height * (z - 1) / 2, box.height * (z - 1) / 2))
    val st = rememberTransformableState { k, pan, _ -> z = (z * k).coerceIn(1f, 5f); o = hold(o * k + pan); onZoom(z > 1.02f) }
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { box = it }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (z > 1.02f) { z = 1f; o = Offset.Zero } else { z = 2.6f; o = hold(Offset(box.width / 2f - it.x, box.height / 2f - it.y) * 2.6f) }; onZoom(z > 1.02f) }) }.transformable(st, { z > 1.02f }).padding(18.dp, 6.dp), Alignment.Center) {
        p.ver; val ar = if (p.w > 0) p.w.toFloat() / p.h else .707f
        AnimatedContent(p.ver, transitionSpec = { fadeIn(tween(360)) togetherWith fadeOut(tween(260)) }, label = "v") { _ -> Box(Modifier.fillMaxSize(), Alignment.Center) { Sheet(p, 1500, Modifier.aspectRatio(ar).graphicsLayer { scaleX = z; scaleY = z; translationX = o.x; translationY = o.y }, 4.dp, ContentScale.Fit) } }
    }
}

/** تعديل الزوايا باليد، مع عدسة مكبّرة. */
@Composable private fun CropEditor(p: PageItem, done: (FloatArray?) -> Unit) {
    androidx.activity.compose.BackHandler { done(null) }
    var b by remember { mutableStateOf<Bitmap?>(null) }; LaunchedEffect(p) { b = picture(p.src, -p.ver, 1400) }
    var q by remember { mutableStateOf(List(4) { Offset(p.quad!![it * 2], p.quad!![it * 2 + 1]) }) }; var grab by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().background(Night).pointerInput(Unit) { detectTapGestures { } }.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("اسحب الزوايا لحواف الورقة", Modifier.padding(18.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f).fillMaxWidth().padding(26.dp, 10.dp), Alignment.Center) {
            b?.let { bm -> Box(Modifier.aspectRatio(bm.width.toFloat() / bm.height)) {
                Image(bm.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectDragGestures(onDragStart = { s -> val n = (0..3).minBy { hypot(q[it].x * size.width - s.x, q[it].y * size.height - s.y) }; grab = if (hypot(q[n].x * size.width - s.x, q[n].y * size.height - s.y) < 70.dp.toPx()) n else -1 }, onDragEnd = { grab = -1 }, onDragCancel = { grab = -1 }) { c, m -> c.consume(); if (grab >= 0) q = q.mapIndexed { i, v -> if (i == grab) Offset((v.x + m.x / size.width).coerceIn(0f, 1f), (v.y + m.y / size.height).coerceIn(0f, 1f)) else v } } }) {
                    val s = q.map { Offset(it.x * size.width, it.y * size.height) }; drawPath(quadPath(s), Beam.copy(alpha = .14f)); edge(s, Beam, 2.5.dp)
                    s.forEachIndexed { i, v -> drawCircle(Beam.copy(alpha = .4f), (if (i == grab) 24 else 16).dp.toPx(), v); drawCircle(Color.White, 6.dp.toPx(), v) }
                    if (grab >= 0) { // العدسة
                        val v = s[grab]; val r = 54.dp.toPx(); val c = Offset(v.x.coerceIn(r, size.width - r), if (v.y > r * 2.6f) v.y - r * 1.9f else v.y + r * 1.9f); val k = 2.4f * size.width / bm.width
                        val cv = drawContext.canvas.nativeCanvas; cv.save(); cv.clipPath(android.graphics.Path().apply { addCircle(c.x, c.y, r, android.graphics.Path.Direction.CW) }); cv.drawColor(android.graphics.Color.BLACK); cv.translate(c.x - v.x * 2.4f, c.y - v.y * 2.4f); cv.scale(k, k); cv.drawBitmap(bm, 0f, 0f, null); cv.restore()
                        drawCircle(Beam, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())); drawLine(Beam, c - Offset(12.dp.toPx(), 0f), c + Offset(12.dp.toPx(), 0f), 1.5.dp.toPx()); drawLine(Beam, c - Offset(0f, 12.dp.toPx()), c + Offset(0f, 12.dp.toPx()), 1.5.dp.toPx())
                    }
                }
            } }
        }
        Row(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(12.dp)) {
            WideButton("تطبيق", Icons.Rounded.Check, Modifier.weight(1f)) { done(FloatArray(8) { if (it % 2 == 0) q[it / 2].x else q[it / 2].y }) }
            WideButton("إلغاء", null, Modifier.weight(1f), primary = false) { done(null) }
        }
    }
}
