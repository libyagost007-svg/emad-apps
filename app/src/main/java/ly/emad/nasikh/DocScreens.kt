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
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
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
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.zIndex

/** سحب صفحة لمكان جديد: نتابع موضع كل صفحة، ونبدّل لما يدخل مركز المسحوبة على صفحة أخرى. */
class Dragger {
    var id by mutableStateOf<String?>(null)
    var off by mutableStateOf(Offset.Zero)
    val bounds = mutableMapOf<String, Rect>()
    /** أماكن الخانات وقت بداية السحب: ثابتة طول السحب، فما ترجعش الصفحة لمكانها بسبب مواضع قديمة. */
    private var slots = listOf<Rect>()
    fun start(d: Doc) { slots = d.pages.map { bounds[it.id] ?: Rect.Zero } }
    fun move(d: Doc, p: PageItem, a: Offset) {
        off += a; val cur = d.pages.indexOf(p); if (cur < 0 || slots.size != d.pages.size) return
        val c = slots[cur].center + off; val t = slots.indexOfFirst { it.contains(c) }; if (t < 0 || t == cur) return
        android.util.Log.i("nasikh", "drag move ${p.id} $cur -> $t")
        d.pages.removeAt(cur); d.pages.add(t, p); off += slots[cur].topLeft - slots[t].topLeft
    }
}

@Composable fun DocScreen(d: Doc, fresh: Boolean, entry: Scr.Docu? = null) {
    // التجميع يظهر بعد التصوير بس، مرة وحدة: الرجوع من عرض صفحة يرجع للمستند على طول
    val act = rememberActions(); var merging by remember { mutableStateOf(fresh && entry?.played != true) }; LaunchedEffect(Unit) { entry?.played = true }; var menu by remember { mutableStateOf(false) }
    val drag = remember { Dragger() }; val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current; val outlook = remember { Prefs.outlook && Engine.hasOutlook() }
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
                    TitlePicker(d)
                    ModePick(d.mode, d.modes) { Engine.setMode(d, it) }
                    if (Vault.owns(d)) VaultPanel(d)
                    if (d.pages.size > 1) Text("اضغط مطوّلًا على صفحة واسحبها لتغيير ترتيبها", color = Mist, fontSize = 13.sp)
                }
            }
            itemsIndexed(d.pages, key = { _, p -> p.id }) { i, p ->
                val lifted = drag.id == p.id
                Column(Modifier.animateItem(placementSpec = if (lifted) null else spring(.75f, 300f)).zIndex(if (lifted) 2f else 0f)
                    .onGloballyPositioned { if (drag.id == null) drag.bounds[p.id] = it.boundsInRoot() }
                    .pointerInput(p.id) { detectDragGesturesAfterLongPress(
                        onDragStart = { android.util.Log.i("nasikh", "drag start ${p.id}"); drag.start(d); drag.id = p.id; drag.off = Offset.Zero; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onDragEnd = { drag.id = null; drag.off = Offset.Zero; Store.save(d) }, onDragCancel = { drag.id = null; drag.off = Offset.Zero; Store.save(d) }) { c, a -> c.consume(); drag.move(d, p, a) } }
                    .graphicsLayer { if (lifted) { translationX = drag.off.x; translationY = drag.off.y; scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 24.dp.toPx() } }
                    .press { Nav.go(Scr.View(d, p)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box { Sheet(p, 320, Modifier.fillMaxWidth().aspectRatio(.707f).shadow(8.dp, RoundedCornerShape(6.dp)), whole = true); TurnButton(p, i + 1, Modifier.align(Alignment.BottomEnd).padding(4.dp)) }; Text("${i + 1}", Modifier.padding(top = 6.dp), color = Mist, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
            if (outlook && !Vault.owns(d)) WideButton("أوتلوك", Icons.Rounded.Email, Modifier.weight(1f), primary = false, busy = act.working == "ol" + d.id) { act.run("ol" + d.id) { ctx.startActivity(Engine.outlookIntent(d)) } }
        }
        Confirm(menu, "هل تريد حذف المستند كله؟", "سيُحذف من التطبيق بجميع صفحاته نهائيًا.", "حذف المستند", { menu = false }) { menu = false; Nav.home(); Store.delete(d); Nav.say("تم حذف المستند") }
        AnimatedVisibility(merging, enter = fadeIn(), exit = fadeOut(tween(420)) + scaleOut(tween(420), 1.08f)) { Merging(d) { merging = false } }
    }
}

/** نوع المعالجة: خمس خيارات في سطر واحد، كل واحد بعرض اسمه. */
@Composable fun ModePick(m: Mode, modes: List<Mode>, modifier: Modifier = Modifier, pick: (Mode) -> Unit) {
    Row(modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .6f)).padding(4.dp)) {
        modes.forEach { e ->
            val bg by animateColorAsState(if (e == m) Paper else Color.Transparent, label = "m"); val fg by animateColorAsState(if (e == m) Night else Paper, label = "f")
            Box(Modifier.weight(when (e) { Mode.SCAN -> 1.55f; Mode.BW -> 1.3f; Mode.RAW -> 1.15f; else -> 1f }).fillMaxHeight().press { pick(e) }.semantics { stateDescription = if (e == m) "مختار" else "" }.clip(RoundedCornerShape(12.dp)).background(bg), Alignment.Center) {
                Text(e.label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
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
            Text(if (ready < d.pages.size) "جارٍ ضبط الصفحة ${ready + 1} من ${d.pages.size}" else "جاهز", Modifier.padding(top = 30.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(if (d.pages.size > 1) "وسنجمعها في ملف PDF واحد" else "وجارٍ تجهيز ملف PDF", Modifier.padding(top = 4.dp), color = Mist)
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
    val pager = rememberPagerState(d.pages.indexOf(start).coerceAtLeast(0)) { d.pages.size }; var crop by remember { mutableStateOf<PageItem?>(null) }; var erase by remember { mutableStateOf<PageItem?>(null) }; val clip = LocalClipboardManager.current; var ask by remember { mutableStateOf(false) }; var zoomed by remember { mutableStateOf(false) }
    val p = d.pages.getOrNull(pager.currentPage.coerceAtMost(d.pages.lastIndex.coerceAtLeast(0)))
    LaunchedEffect(d.pages.size) { if (d.pages.isEmpty()) Nav.pop() }
    Box(Modifier.fillMaxSize().background(Night)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.Close, "رجوع") { Nav.pop() }; Text("الصفحة ${pager.currentPage + 1} من ${d.pages.size}", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center); Spacer(Modifier.width(46.dp))
            }
            // المعلومة فوق: دقة الصفحة الحقيقية وحجمها (تتغير مع نوع المعالجة)
            if (p != null) { p.ver; val px = if (p.hasMrc) "${p.mw} × ${p.mh}" else "${p.w} × ${p.h}"
                // صفحة جواز مقاسها معروف (125 ملم): الدقة بالنقطة في البوصة حقيقية
                val dpi = if (d.paper == "passport" && !p.card && p.w > 0) " (${(maxOf(p.w, p.h) / (125 / 25.4f)).roundToInt()} نقطة في البوصة)" else ""
                Text(if (p.done && p.w > 0) "الدقة: $px نقطة$dpi · ${size(p.out().length())}" else "جارٍ تجهيز الصفحة…", Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = "دقة الصفحة وحجمها" }, color = Mist, fontSize = 13.sp, textAlign = TextAlign.Center) }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !zoomed, key = { d.pages.getOrNull(it)?.id ?: it }) { i -> d.pages.getOrNull(i)?.let { ZoomPage(it) { z -> if (i == pager.currentPage) zoomed = z } } }
            // نوع المعالجة من داخل الصفحة: التغيير يبان على الصفحة نفسها على طول (لكل صفحات المستند)
            ModePick(d.mode, d.modes, Modifier.padding(horizontal = 14.dp).padding(top = 8.dp)) { Engine.setMode(d, it) }
            if (p != null) Row(Modifier.fillMaxWidth().padding(12.dp, 14.dp), Arrangement.SpaceEvenly) {
                Tool(Icons.Rounded.CameraAlt, "إعادة") { Nav.go(Scr.Cam(d, p)) }
                Tool(Icons.Rounded.Crop, "الحواف") { if (p.quad != null && !p.card) crop = p }
                Tool(Icons.Rounded.RotateRight, "تدوير") { Engine.rotate(p) }
                Tool(Icons.Rounded.AutoFixHigh, "ممحاة") { if (p.done && !p.failed) erase = p }
                Tool(Icons.Rounded.ContentCopy, "نسخ النص") { val t = p.text?.trim(); if (t.isNullOrEmpty()) Nav.say(if (p.reading) "ما زالت قراءة الصفحة جارية، انتظر قليلًا" else "لم نجد كتابة في الصفحة", true) else { clip.setText(AnnotatedString(t)); Nav.say("انسخ نص الصفحة") } }
                Tool(Icons.Rounded.Delete, "حذف", Alarm) { ask = true }
            }
        }
        Confirm(ask, "هل تريد حذف الصفحة ${pager.currentPage + 1}؟", "تبقى بقية الصفحات كما هي.", "حذف الصفحة", { ask = false }) { ask = false; p?.let { it.token++; d.pages.remove(it); it.wipe(); Store.save(d); if (d.pages.isEmpty() && Nav.stack.none { s -> s is Scr.Cam }) Store.delete(d) } }
        AnimatedVisibility(erase != null, enter = fadeIn(), exit = fadeOut()) { var last by remember { mutableStateOf(erase) }; if (erase != null) last = erase; last?.let { EraseEditor(it) { s -> erase = null; if (s == null) {} else if (s.isEmpty()) Engine.clearErase(it) else Engine.erase(it, s) } } }
        AnimatedVisibility(crop != null, enter = fadeIn(), exit = fadeOut()) { var last by remember { mutableStateOf(crop) }; if (crop != null) last = crop; last?.let { CropEditor(it) { q -> crop = null; if (q != null) Engine.recrop(it, q) } } }
    }
}

@Composable private fun Tool(icon: ImageVector, text: String, tint: Color = Paper, onClick: () -> Unit) =
    Column(Modifier.press(onClick = onClick).width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(50.dp).clip(RoundedCornerShape(17.dp)).background(Raised), Alignment.Center) { Icon(icon, text, Modifier.size(24.dp), tint = tint) }; Text(text, Modifier.padding(top = 6.dp), color = tint, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) }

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
        Text("اسحب الزوايا إلى حواف الورقة", Modifier.padding(18.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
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
            WideButton("تطبيق", Icons.Rounded.Check, Modifier.weight(1f)) { val f = FloatArray(8) { if (it % 2 == 0) q[it / 2].x else q[it / 2].y }; if (Quads.sane(f)) done(f) else Nav.say("ضع الزوايا الأربع على أطراف الورقة", true) }
            WideButton("إلغاء", null, Modifier.weight(1f), primary = false) { done(null) }
        }
    }
}

/** الممحاة: تمرّر صبعك على أي شي زايد (قلم، ورقة لاصقة، بقعة)، والتطبيق يغطيه بلون الورقة. */
@Composable private fun EraseEditor(p: PageItem, done: (List<Stroke>?) -> Unit) {
    androidx.activity.compose.BackHandler { done(null) }
    var b by remember { mutableStateOf<Bitmap?>(null) }; LaunchedEffect(p) { b = picture(p.view, p.ver, 1500) }
    val lines = remember { mutableStateListOf<Stroke>() }; var cur by remember { mutableStateOf<List<Offset>>(emptyList()) }; var wide by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Night).pointerInput(Unit) { detectTapGestures { } }.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("مرّر إصبعك على ما تريد مسحه", Modifier.padding(18.dp, 18.dp, 18.dp, 4.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("تبقى الكتابة المحيطة به كما هي", color = Mist, fontSize = 14.sp)
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            listOf(false to "رفيعة", true to "عريضة").forEach { (w, t) ->
                val on = wide == w
                Text(t, Modifier.press { wide = w }.clip(RoundedCornerShape(12.dp)).background(if (on) Paper else Raised).padding(horizontal = 18.dp, vertical = 8.dp), color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(22.dp, 12.dp), Alignment.Center) {
            b?.let { bm -> Box(Modifier.aspectRatio(bm.width.toFloat() / bm.height)) {
                Image(bm.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = "منطقة المسح" }.pointerInput(wide) {
                    val bw = (if (wide) 34.dp else 18.dp).toPx()
                    fun norm(o: Offset) = Offset((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                    detectDragGestures(onDragStart = { cur = listOf(norm(it)) }, onDragEnd = {
                        if (cur.isNotEmpty()) lines.add(Stroke(bw / maxOf(size.width, size.height), FloatArray(cur.size * 2) { i -> if (i % 2 == 0) cur[i / 2].x else cur[i / 2].y })); cur = emptyList()
                    }, onDragCancel = { cur = emptyList() }) { c, _ -> c.consume(); cur = cur + norm(c.position) }
                }) {
                    val k = maxOf(size.width, size.height)
                    fun path(pts: List<Offset>) = Path().apply { pts.forEachIndexed { i, o -> val x = o.x * size.width; val y = o.y * size.height; if (i == 0) { moveTo(x, y); lineTo(x + .1f, y) } else lineTo(x, y) } }
                    val style = { w: Float -> androidx.compose.ui.graphics.drawscope.Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round) }
                    lines.forEach { s -> drawPath(path(List(s.pts.size / 2) { Offset(s.pts[2 * it], s.pts[2 * it + 1]) }), Beam.copy(alpha = .55f), style = style(s.width * k)) }
                    if (cur.isNotEmpty()) drawPath(path(cur), Beam.copy(alpha = .55f), style = style((if (wide) 34.dp else 18.dp).toPx()))
                }
            } } ?: Box(Modifier.fillMaxSize().sweep())
        }
        Row(Modifier.fillMaxWidth().padding(18.dp, 4.dp, 18.dp, 18.dp), Arrangement.spacedBy(10.dp)) {
            WideButton("مسح", Icons.Rounded.Check, Modifier.weight(1.15f), enabled = lines.isNotEmpty()) { done(lines.toList()) }
            WideButton("تراجع", null, Modifier.weight(1f), primary = false, enabled = lines.isNotEmpty()) { lines.removeAt(lines.lastIndex) }
            if (p.strokes.isNotEmpty()) WideButton("الأصل", null, Modifier.weight(1f), primary = false) { done(emptyList()) } else WideButton("إلغاء", null, Modifier.weight(1f), primary = false) { done(null) }
        }
    }
}

/** زوايا يدوية معقولة: شكل محدّب مش متلمّ، ومساحته مش صغيرة برشا. */
object Quads {
    fun sane(q: FloatArray): Boolean {
        if (q.size != 8 || q.any { it.isNaN() }) return false
        var sgn = 0f; var area = 0f
        for (k in 0..3) {
            val ax = q[k * 2]; val ay = q[k * 2 + 1]; val bx = q[(k + 1) % 4 * 2]; val by = q[(k + 1) % 4 * 2 + 1]; val cx = q[(k + 2) % 4 * 2]; val cy = q[(k + 2) % 4 * 2 + 1]
            val cr = (bx - ax) * (cy - by) - (by - ay) * (cx - bx); if (kotlin.math.abs(cr) < 1e-4f || (sgn != 0f && cr * sgn < 0)) return false; sgn = cr
            area += ax * by - bx * ay
        }
        return kotlin.math.abs(area) / 2 > .02f
    }
}

/** العنوان: التطبيق يقترح من الورقة والمستخدم يختار، أو يكتب ويعدّل بنفسه. */
@Composable fun TitlePicker(d: Doc) {
    var open by remember(d.id) { mutableStateOf(d.autoTitle) }
    var draft by remember(d.title, d.naming) { mutableStateOf(if (d.title.isBlank()) d.shownTitle else d.title) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }; var wantFocus by remember { mutableStateOf(false) }
    val list = d.suggestions
    if (open && !d.naming && list.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Deep).padding(16.dp).semantics { contentDescription = "عناوين مقترحة" }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("اختر عنوانًا للمستند", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            list.forEach { t ->
                val on = !d.autoTitle && d.title == t
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Color(0xFF1C4678) else Raised).then(if (on) Modifier.border(2.dp, Beam, RoundedCornerShape(16.dp)) else Modifier)
                    .press { d.title = t; d.autoTitle = false; Store.save(d); open = false }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, Modifier.weight(1f), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp)
                    Spacer(Modifier.width(10.dp)); Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) Beam else Mist, CircleShape), Alignment.Center) { if (on) Box(Modifier.size(11.dp).clip(CircleShape).background(Beam)) }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).border(1.5.dp, Mist.copy(alpha = .6f), RoundedCornerShape(16.dp)).press { open = false; wantFocus = true }, Arrangement.Center, Alignment.CenterVertically) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = Beam); Spacer(Modifier.width(8.dp)); Text("اكتب عنوانًا بنفسك أو عدّل العنوان المختار", color = Beam, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NameField(draft, d.naming, Modifier.focusRequester(focus)) { draft = it; d.title = it; d.autoTitle = it.isBlank(); Store.save(d) }
            if (!d.naming && list.isNotEmpty()) Text("عناوين مقترحة", Modifier.press { open = true }.padding(4.dp, 2.dp), color = Beam, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        LaunchedEffect(wantFocus) { if (wantFocus) { kotlinx.coroutines.delay(80); runCatching { focus.requestFocus() }; wantFocus = false } }
    }
}

