package ly.emad.nasikh

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.hypot

/** صورة ثابتة بدل الكاميرا، للاختبار الآلي فقط. */
object CamTest { @Volatile var pick: List<Uri>? = null; @Volatile var photo: File? = null; @Volatile var slow = 1 }

/** متوسط إضاءة إطار المعاينة من عيّنة صغيرة. */
fun lum(b: ByteBuffer, w: Int, h: Int, st: Int): Int { var s = 0L; var n = 0; var y = 0; while (y < h) { var x = 0; while (x < w) { val i = y * st + x * 4; if (i + 2 < b.limit()) { s += ((b.get(i).toInt() and 255) * 77 + (b.get(i + 1).toInt() and 255) * 150 + (b.get(i + 2).toInt() and 255) * 29) shr 8; n++ }; x += 16 }; y += 16 }; return if (n == 0) 255 else (s / n).toInt() }

private fun far(a: List<Offset>, b: List<Offset>) = (0..3).maxOf { hypot(a[it].x - b[it].x, a[it].y - b[it].y) }
private fun turned(q: List<Offset>, k: Int) = List(4) { q[(it + k) % 4] }

/** يتابع الورقة بين إطار وآخر، ويقرّر متى تستحق الالتقاط وحدها. */
class Tracker {
    var target by mutableStateOf<List<Offset>?>(null)
    var shown by mutableStateOf<List<Offset>?>(null)
    /** الورقة كلها داخل الإطار. */
    val whole get() = target?.all { it.x in .012f..0.988f && it.y in .012f..0.988f } ?: false
    var dim by mutableStateOf(false)
    private var streak = 0
    var steady = false; var armed = true; var lastShot: List<Offset>? = null; private var missing = 0; private var goneSince = 0L; var calmUntil = 0L
    fun feed(v: FloatArray, deg: Int, w: Int, h: Int) {
        val now = System.currentTimeMillis()
        if (v[8] < .6f) { if (++missing >= 4) { target = null; steady = false; if (goneSince == 0L) goneSince = now }; return }
        missing = 0
        // نفس الورقة ما تنلقطش مرتين: نرجع نلتقط إذا تغيّر مكان الورقة، أو غابت عن الكاميرا ثانية ونص على الأقل
        if (goneSince != 0L && now - goneSince > 700) armed = true
        goneSince = 0L
        var q = List(4) { Offset(v[it * 2] / w, v[it * 2 + 1] / h) }.map { when (deg) { 90 -> Offset(1 - it.y, it.x); 180 -> Offset(1 - it.x, 1 - it.y); 270 -> Offset(it.y, 1 - it.x); else -> it } }
        val old = target
        q = (0..3).map { turned(q, it) }.minBy { c -> if (old != null) far(c, old) else c[0].x + c[0].y }
        // بدون انتظار ثبات اليد: يكفي أن تظهر الورقة في 3 إطارات متتالية تقريبا في نفس المكان
        streak = if (old != null && far(q, old) < .06f) streak + 1 else 0
        steady = streak >= 2
        lastShot?.let { s -> if ((0..3).minOf { far(turned(q, it), s) } > .07f) armed = true }
        target = if (old != null && far(q, old) < .05f) List(4) { mix(old[it], q[it], .6f) } else q
    }
}

private class Fx(val bmp: Bitmap, val quad: List<Offset>)

@SuppressLint("ClickableViewAccessibility")
@Composable fun CameraScreen(first: Doc, replace: PageItem?, purpose: Purpose? = null) {
    // عدة مستندات: الكاميرا تكمّل على مستند جديد بلا ما تتسكّر، وفي الآخر يتجمّعوا في PDF واحد
    var doc by remember { mutableStateOf(first) }; val batch = remember { mutableStateListOf<Doc>() }
    val canMulti = remember { replace == null && first.pages.isEmpty() && purpose == null && !Vault.owns(first) }
    val ctx = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope()
    val test = remember { CamTest.photo }
    var granted by remember { mutableStateOf(test != null || ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; var refused by remember { mutableStateOf(false) }
    // الرفض الأول: نقدروا نطلبوه مرة ثانية من التطبيق. لو رفض نهائيا (أو «ما تسألنيش») نوديوه للإعدادات
    var denials by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; if (!ok) denials++
        // رفض مرتين، أو أندرويد ما عادش يسأل: الطريق الوحيد إعدادات التطبيق
        refused = !ok && (denials >= 2 || !((ctx as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) ?: false)) }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    // رجع من الإعدادات بعد ما سمح بالكاميرا: نشغّلوها على طول بلا ما يسكّر ويعاود
    val life = (ctx as LifecycleOwner).lifecycle
    DisposableEffect(life) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !granted && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) granted = true }; life.addObserver(o); onDispose { life.removeObserver(o) } }
    val auto = Prefs.auto; var torch by remember { mutableStateOf(false) }
    // «توقّف بعد كل صورة واسألني»: الصفحة اللي انلقطت توا، والكاميرا تستنى ردّه (ما تصوّرش وما تحللش)
    var asked by remember { mutableStateOf<PageItem?>(null) }; val askable = purpose == null && replace == null
    // صور اختارها من الاستوديو من داخل الكاميرا: تظهر له كلها بزر تدوير لكل وحدة، والكاميرا واقفة لين يكمّل
    var picked by remember { mutableStateOf<List<PageItem>>(emptyList()) }; fun waiting() = asked != null || picked.isNotEmpty()
    val paused = remember { java.util.concurrent.atomic.AtomicBoolean(false) }; SideEffect { paused.set(waiting()) }
    val track = remember { Tracker() }; var taking by remember { mutableStateOf(false) }; var hold by remember { mutableFloatStateOf(0f) }
    var fx by remember { mutableStateOf<Fx?>(null) }; val fxT = remember { Animatable(0f) }
    // وضع البطاقة: لقطتان (الوجه ثم الظهر) تصيران صفحة وحدة
    var card by remember { mutableStateOf(if (purpose != null) false else replace?.card ?: Prefs.cardMode) }; var front by remember { mutableStateOf<File?>(null) }
    var pass by remember { mutableStateOf(purpose == null && replace == null && !card && Prefs.passMode) }
    var box by remember { mutableStateOf(Rect.Zero) }; var thumb by remember { mutableStateOf(Rect.Zero) }; var root by remember { mutableStateOf(Offset.Zero) }
    val preview = remember { if (test == null) PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } else null }
    var still by remember { mutableStateOf<Bitmap?>(null) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setJpegQuality(94).setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(4080, 3060), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build() }
    var camera by remember { mutableStateOf<Camera?>(null) }

    fun finish() {
        if (front != null) { Nav.say("صوّر ظهر البطاقة أولًا", true); return }
        if (canMulti && Prefs.multi) {
            val all = (batch + doc).filter { it.pages.isNotEmpty() }.distinct()
            if (doc.pages.isEmpty()) Store.delete(doc)
            if (all.size > 1) { all.forEach { Store.keep(it) }; Pick.start(all.map { it.id }); Nav.swap(Scr.Library); return }
            if (all.size == 1) { doc = all[0] }
        }
        if (doc.pages.isEmpty()) return
        val under = Nav.stack.getOrNull(Nav.stack.size - 2)
        if (under is Scr.Docu && under.doc === doc) Nav.pop() else Nav.swap(Scr.Docu(doc, true))
    }
    /** «صلاحية وثائق» ولا «كَرت»: صورة وحدة تكفي، ونمشوا نقروها. */
    fun snapped(f: File) {
        if (!f.exists()) return
        val g = Engine.snapFile(); if (!f.renameTo(g)) { f.copyTo(g, true); f.delete() }
        Store.delete(doc); Snaps.start(g, purpose == Purpose.CARD); Nav.swap(Scr.Read(purpose!!))
    }
    fun shoot() {
        if (taking || !granted) return
        taking = true; hold = 0f; track.armed = false; track.lastShot = track.target
        val full = listOf(Offset(0f, 0f), Offset(1f, 0f), Offset(1f, 1f), Offset(0f, 1f))
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); Sound.capture(ctx)
        val freeze = still ?: preview?.bitmap
        val into = doc; val f = File(into.dir.apply { mkdirs() }, "shot" + System.nanoTime())
        scope.launch {
            fxT.snapTo(0f); if (freeze != null) { fx = Fx(freeze, track.shown ?: full); fxT.animateTo(1f, tween(750 * CamTest.slow, easing = LinearEasing)) }
            while (taking) delay(16)
            fx = null; track.calmUntil = System.currentTimeMillis() + 300; if (replace != null && !replace.failed && front == null) Nav.pop()
        }
        fun saved() {
            taking = false; if (purpose != null) { snapped(f); return }
            if (!f.exists() || !(into in Store.docs || into.pages.isEmpty())) return
            // جواز ولا بطاقة: وثيقة شخصية، تبدأ على «ممسوح ضوئيًا» بأعلى دقة (المستند العادي يقعد على خياراته)
            if ((pass || card) && into.pages.isEmpty() && replace == null) { into.personal = true; into.paper = if (pass) "passport" else ""; into.mode = Mode.SCAN }
            val p = if (!card) Engine.add(into, f, replace)
            else if (front == null) { front = f; Nav.say("اقلب البطاقة وصوّر الظهر"); null }
            else { val a = front!!; front = null; Engine.addCard(into, a, f, replace) }
            if (p != null && Prefs.askEach && askable && into === doc) asked = p
        }
        fun lost() { f.delete(); taking = false; Nav.say(if (Engine.lowSpace()) Engine.FULL else "لم يتم الالتقاط، أعد المحاولة", true) }
        if (test != null) { (CamTest.photo ?: test).copyTo(f, true); saved() }
        else capture.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) = saved()
            override fun onError(e: ImageCaptureException) { android.util.Log.e("nasikh", "shot", e); lost() }
        })
    }

    if (granted && preview != null) DisposableEffect(Unit) {
        val exec = Executors.newSingleThreadExecutor(); val main = ContextCompat.getMainExecutor(ctx); var gone = false; var provider: ProcessCameraProvider? = null
        val ratio = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        val pv = Preview.Builder().setResolutionSelector(ratio.build()).build(); pv.surfaceProvider = preview.surfaceProvider
        val an = ImageAnalysis.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        an.setAnalyzer(exec) { im -> im.use { if (paused.get()) return@use; val p = it.planes[0]; val dim = lum(p.buffer, it.width, it.height, p.rowStride) < 30; main.execute { track.dim = dim }; val r = Native.detectLive(p.buffer, it.width, it.height, p.rowStride); val d = it.imageInfo.rotationDegrees; val w = it.width; val h = it.height; main.execute { if (!gone) track.feed(r, d, w, h) } } }
        val fut = ProcessCameraProvider.getInstance(ctx)
        fut.addListener({ if (!gone) runCatching { provider = fut.get(); fut.get().unbindAll(); camera = fut.get().bindToLifecycle(ctx as LifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, pv, capture, an) }.onFailure { Nav.say("الكاميرا غير متاحة. أغلق أي تطبيق يستخدمها ثم أعد المحاولة", true) } }, main)
        onDispose { gone = true; provider?.unbind(pv, capture, an); exec.shutdown() }
    }
    if (test != null) LaunchedEffect(Unit) {
        var cur: File? = null; var buf: ByteBuffer? = null
        while (true) {
            val f = CamTest.photo ?: break
            if (f != cur) { val n = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 })!! }; buf = ByteBuffer.allocateDirect(n.byteCount).also { n.copyPixelsToBuffer(it) }; still = n; cur = f; track.target = null; track.armed = true }
            if (waiting()) { delay(60); continue }
            val b = still!!; track.feed(withContext(Dispatchers.Default) { Native.detectLive(buf!!, b.width, b.height, b.rowBytes) }, 0, b.width, b.height); delay(60)
        }
    }
    LaunchedEffect(Unit) { // ملاحقة ناعمة للحواف، وعدّاد الالتقاط التلقائي
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now
            val t = track.target; val s = track.shown
            track.shown = if (t == null) null else if (s == null) t else List(4) { mix(s[it], t[it], (dt * 13f).coerceAtMost(1f)) }
            if (Prefs.auto && !waiting() && !taking && fx == null && System.currentTimeMillis() > track.calmUntil && track.armed && t != null && track.steady && track.whole && !track.dim) { hold += dt / .2f; if (hold >= 1f) shoot() } else hold = (hold - dt * 3f).coerceAtLeast(0f)
        }
    }
    fun imported(l: List<Uri>) { if (l.isNotEmpty()) Engine.scope.launchSafe({}) { doc.dir.mkdirs(); val into = doc; val had = into.pages.toList(); val bad = Engine.importAll(into, l); if (bad > 0) Nav.say("تعذّر فتح $bad صور", true); if (into === doc) { asked = null; picked = into.pages.filter { it !in had } } } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(60)) { l: List<Uri> -> imported(l) }
    val importOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u: Uri? -> if (u != null) Engine.scope.launchSafe({}) { val f = Engine.snapFile(); withContext(Dispatchers.IO) { checkNotNull(ctx.contentResolver.openInputStream(u)).use { i -> f.outputStream().use { i.copyTo(it) } } }; snapped(f) } }

    Box(Modifier.fillMaxSize().background(Night).onGloballyPositioned { root = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.Close, "إغلاق") { Nav.pop(); if (doc.pages.isEmpty()) Store.delete(doc); if (batch.isNotEmpty()) Nav.say("المستندات التي صوّرتها في المكتبة") }
                Text(if (purpose == Purpose.EXPIRY) "صوّر الوثيقة" else if (purpose == Purpose.CARD) "صوّر الكرت أو اللافتة" else if (replace != null) "إعادة التقاط الصفحة ${doc.pages.indexOf(replace) + 1}" else if (canMulti && Prefs.multi && batch.isNotEmpty()) "المستند ${batch.size + 1}" + (if (doc.pages.isEmpty()) "" else "، " + pagesWord(doc.pages.size)) else if (doc.pages.isEmpty()) "" else pagesWord(doc.pages.size), Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                RoundIcon(if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, "الكشاف", on = torch) { camera?.let { if (it.cameraInfo.hasFlashUnit()) { torch = !torch; it.cameraControl.enableTorch(torch) } } }
            }
            if (canMulti) Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(Raised.copy(alpha = .7f)).padding(3.dp)) {
                listOf(false to "مستند واحد", true to "عدة مستندات").forEach { (m, t) ->
                    val on = Prefs.multi == m
                    Text(t, Modifier.press { if (Prefs.multi != m) { if (!m && batch.isNotEmpty()) { Nav.say("أكمل المستندات التي بدأتها، ثم اضغط «إنهاء»", true) } else Prefs.multi = m } }.clip(RoundedCornerShape(11.dp)).background(if (on) Paper else Color.Transparent).padding(horizontal = 18.dp, vertical = 6.dp), color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            if (replace == null && purpose == null) Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Raised.copy(alpha = .7f)).padding(3.dp)) {
                listOf(0 to "مستند", 1 to "جواز", 2 to "بطاقة").forEach { (k, t) ->
                    val on = (if (card) 2 else if (pass) 1 else 0) == k
                    Text(t, Modifier.press { if (!on) { card = k == 2; pass = k == 1; Prefs.cardMode = card; Prefs.passMode = pass; front?.delete(); front = null } }.clip(RoundedCornerShape(11.dp)).background(if (on) Paper else Color.Transparent).padding(horizontal = 22.dp, vertical = 6.dp), color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp), Alignment.Center) {
                Box(Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(26.dp)).background(Color(0xFF030A16)).onGloballyPositioned { box = it.boundsInRoot() }) {
                    if (preview != null && granted) AndroidView({ preview }, Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { o -> camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(preview.meteringPointFactory.createPoint(o.x, o.y)).build()) } })
                    still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                    if (granted) LiveScan(track, hold, if (purpose == Purpose.EXPIRY) "وجّه الكاميرا إلى الوثيقة بحيث يظهر التاريخ" else if (purpose == Purpose.CARD) "وجّه الكاميرا إلى الكرت، وإن كانت لافتة فاضغط الزر" else if (!card) null else if (front == null) "وجّه الكاميرا إلى وجه البطاقة" else "اقلب البطاقة وصوّر الظهر")
                    else Column(Modifier.align(Alignment.Center).padding(28.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                        Text("يحتاج ناسخ إلى إذن الكاميرا ليمسح الأوراق", textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        WideButton(if (refused) "افتح إعدادات التطبيق" else "اسمح بالكاميرا", Icons.Rounded.PhotoCamera) { if (refused) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) else ask.launch(Manifest.permission.CAMERA) }
                    }
                }
            }
            val strip = rememberLazyListState(); LaunchedEffect(doc.pages.size) { if (doc.pages.isNotEmpty()) strip.animateScrollToItem(doc.pages.lastIndex) }
            Row(Modifier.fillMaxWidth().height(88.dp), verticalAlignment = Alignment.CenterVertically) { LazyRow(Modifier.weight(1f).fillMaxHeight(), strip, PaddingValues(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(doc.pages, key = { _, p -> p.id }) { i, p ->
                    Box(Modifier.animateItem().then(if (p === (replace ?: doc.pages.lastOrNull())) Modifier.onGloballyPositioned { thumb = it.boundsInRoot() } else Modifier).press { if (replace == null) Nav.go(Scr.View(doc, p)) }) {
                        Sheet(p, 200, Modifier.size(52.dp, 72.dp))
                        Text("${i + 1}", Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).clip(CircleShape).background(Night.copy(alpha = .78f)).padding(horizontal = 8.dp), fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
                // آخر صفحة انلقطت: تدوير من غير ما يفتحها
                if (askable && !waiting()) doc.pages.lastOrNull()?.let { TurnButton(it, doc.pages.size, Modifier.padding(end = 16.dp)) } }
            Row(Modifier.fillMaxWidth().padding(18.dp, 6.dp, 18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    // الورقة اللي لسا تحت الكاميرا انلقطت في المستند اللي قبل، فما تتعاودش في الجديد. أول ورقة جديدة تنلقط لما تتبدل
                    if (canMulti && Prefs.multi && doc.pages.isNotEmpty()) WideButton("مستند جديد", Icons.Rounded.NoteAdd, primary = false, enabled = !taking && front == null) {
                        Store.keep(doc); if (doc !in batch) batch.add(doc); doc = Store.create(doc.mode); Nav.say("المستند ${batch.size + 1}: صوّر الورقة الأولى")
                    }
                    else if (purpose != null) RoundIcon(Icons.Rounded.PhotoLibrary, "اختر صورة من الصور", Modifier.padding(start = 12.dp)) { importOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    else if (replace == null) RoundIcon(Icons.Rounded.PhotoLibrary, "إضافة من الصور", Modifier.padding(start = 12.dp)) { CamTest.pick?.let { imported(it) } ?: import.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                Shutter(taking || fx != null, hold) { shoot() }
                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                    androidx.compose.animation.AnimatedVisibility(replace == null && purpose == null && (doc.pages.isNotEmpty() || batch.isNotEmpty()), enter = scaleIn(spring(.5f, 400f)) + fadeIn(), exit = fadeOut()) { WideButton("إنهاء", Icons.Rounded.DoneAll, enabled = !taking) { finish() } }
                }
            }
            // زر «تلقائي / يدوي» تحت عند الإبهام (يتخبى من الإعدادات، والوضع يقعد على آخر اختيار)
            if (Prefs.modeBtn) Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .8f)).padding(3.dp)) {
                listOf(true to "تلقائي", false to "يدوي").forEach { (m, t) ->
                    val on = auto == m
                    Text(t, Modifier.press { if (Prefs.auto != m) { Prefs.auto = m; hold = 0f; Nav.say(if (m) "يصوّر تلقائيًا عندما يجد الورقة" else "يدوي: يصوّر فقط عندما تضغط الزر") } }.semantics { contentDescription = "وضع $t"; stateDescription = if (on) "مختار" else "" }.clip(RoundedCornerShape(13.dp)).background(if (on) Paper else Color.Transparent).padding(horizontal = 26.dp, vertical = 8.dp), color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
        fx?.let { f -> CaptureFx(f.bmp, f.quad, { fxT.value }, box.translate(-root), thumb.translate(-root)) }
        // «توقّف بعد كل صورة واسألني»: الكاميرا واقفة لين يختار
        val a = asked
        if (picked.isNotEmpty()) {
            val ps = picked; androidx.activity.compose.BackHandler { picked = emptyList() }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }.clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Deep).navigationBarsPadding().padding(20.dp, 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                TurnPages(ps, doc.pages.indexOf(ps[0]) + 1, when (ps.size) { 1 -> "أُضيفت الصورة"; 2 -> "أُضيفت صورتان"; in 3..10 -> "أُضيفت ${ps.size} صور"; else -> "أُضيفت ${ps.size} صورة" }) { picked = emptyList() }
            }
        } else if (a != null && fx == null) {
            androidx.activity.compose.BackHandler { asked = null }
            val n = doc.pages.indexOf(a) + 1
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } } /* اللمس ما يعديش للأزرار اللي تحته */.clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Deep).navigationBarsPadding().padding(20.dp, 14.dp, 20.dp, 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(48.dp, 5.dp).clip(CircleShape).background(Raised))
                Text(if (n > 0) "تم التقاط الصفحة $n" else "تم التقاط الصفحة", color = Color(0xFF6EDCA0), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("الكاميرا في انتظارك، ولن تصوّر حتى تختار", color = Mist, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    Spacer(Modifier.width(92.dp)); Sheet(a, 400, Modifier.size(128.dp, 128.dp), 8.dp, whole = true, back = Raised)
                    Column(Modifier.width(92.dp).press { Engine.rotate(a) }.semantics(mergeDescendants = true) { contentDescription = "تدوير" }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(Beam), Alignment.Center) { Icon(Icons.Rounded.RotateRight, null, Modifier.size(28.dp), tint = Night) }
                        Text("تدوير", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                WideButton("إنهاء وحفظ", Icons.Rounded.DoneAll, Modifier.fillMaxWidth()) { asked = null; finish() }
                if (canMulti && Prefs.multi) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    WideButton("صفحة ثانية", Icons.Rounded.PhotoCamera, Modifier.weight(1f), primary = false) { asked = null }
                    WideButton("مستند جديد", Icons.Rounded.NoteAdd, Modifier.weight(1f), primary = false) { asked = null; Store.keep(doc); if (doc !in batch) batch.add(doc); doc = Store.create(doc.mode); Nav.say("المستند ${batch.size + 1}: صوّر الورقة الأولى") }
                } else WideButton("صوّر صفحة ثانية", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth(), primary = false) { asked = null }
                Text(if (n > 0) "أعد الصفحة $n" else "أعد الصفحة", Modifier.press { asked = null; a.token++; doc.pages.remove(a); a.wipe(); Store.save(doc); track.armed = true; track.lastShot = null; Nav.say("حُذفت، صوّرها من جديد") }.semantics { contentDescription = "أعد الصفحة" }.padding(12.dp), color = Mist, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable private fun Shutter(busy: Boolean, hold: Float, onClick: () -> Unit) {
    val s by animateFloatAsState(if (busy) .72f else 1f, spring(.5f, 500f), label = "sh")
    Box(Modifier.press(!busy, onClick).size(80.dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 4.dp.toPx(); drawCircle(Paper.copy(alpha = .35f), size.minDimension / 2 - w, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            if (hold > 0f) drawArc(Beam, -90f, 360f * hold, false, Offset(w, w), androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height - 2 * w), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 1.3f, cap = StrokeCap.Round))
        }
        Box(Modifier.size(62.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(CircleShape).background(Paper)); Icon(Icons.Rounded.PhotoCamera, "التقاط", Modifier.size(26.dp), tint = Night)
    }
}

/** تأثير المسح الحي: شعاع يمشي على الورقة نفسها ما دامت الكاميرا موجّهة لها. */
@Composable private fun LiveScan(track: Tracker, hold: Float, cardHint: String?) {
    val inf = rememberInfiniteTransition(label = "live"); val t by inf.animateFloat(0f, 2f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "t")
    val seen by animateFloatAsState(if (track.target != null) 1f else 0f, tween(260), label = "seen"); var keep by remember { mutableStateOf<List<Offset>?>(null) }; track.shown?.let { keep = it }
    Canvas(Modifier.fillMaxSize()) {
        val q = keep?.map { Offset(it.x * size.width, it.y * size.height) }
        if (q != null && seen > 0f) {
            val up = t > 1f; val v = FastOutSlowInEasing.transform(if (up) 2f - t else t)
            drawPath(quadPath(q), Beam.copy(alpha = .10f * seen)); beamIn(q, v, if (up) -1f else 1f, seen)
            edge(q, Beam.copy(alpha = .30f * seen), 7.dp); edge(q, Beam.copy(alpha = seen), 2.5.dp); trace(q, hold, Color.White.copy(alpha = seen), 5.dp)
            q.forEach { drawCircle(Beam.copy(alpha = .35f * seen), 11.dp.toPx(), it); drawCircle(Color.White.copy(alpha = seen), 5.dp.toPx(), it) }
        }
        if (seen < 1f) { // أقواس البحث عن ورقة
            val breathe = .5f + .5f * kotlin.math.sin(t * Math.PI).toFloat(); val m = size.width * (.10f + .02f * breathe); val l = 34.dp.toPx(); val c = Paper.copy(alpha = (1 - seen) * (.45f + .4f * breathe)); val w = 4.dp.toPx()
            for (sx in listOf(1f, -1f)) for (sy in listOf(1f, -1f)) { val x = if (sx > 0) m else size.width - m; val y = if (sy > 0) m else size.height - m; drawLine(c, Offset(x, y), Offset(x + l * sx, y), w, StrokeCap.Round); drawLine(c, Offset(x, y), Offset(x, y + l * sy), w, StrokeCap.Round) }
            beamIn(listOf(Offset(m, m), Offset(size.width - m, m), Offset(size.width - m, size.height - m), Offset(m, size.height - m)), if (t > 1f) 2f - t else t, if (t > 1f) -1f else 1f, (1 - seen) * .35f)
        }
    }
    Box(Modifier.fillMaxSize().padding(14.dp), Alignment.BottomCenter) {
        val msg = if (track.dim) "الإضاءة ضعيفة. شغّل الكشاف" else if (track.target == null) cardHint ?: "وجّه الكاميرا إلى الورقة" else if (hold > .05f) "جاري الالتقاط" else if (!track.armed) cardHint ?: "انتقل إلى الورقة التالية" else if (!track.whole) "اجعل الورقة كلها داخل الإطار" else ""
        AnimatedVisibility(msg.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) { Text(msg, Modifier.clip(RoundedCornerShape(14.dp)).background(Night.copy(alpha = .8f)).padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.Medium) }
    }
}

/** لحظة الالتقاط: الشعاع يمسح الورقة فتبيض، ثم تستوي، ثم تطير لمكانها في الشريط. */
@Composable private fun CaptureFx(b: Bitmap, quad: List<Offset>, time: () -> Float, box: Rect, thumb: Rect) {
    val plain = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
    val clean = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { val k = 1.9f; val o = -95f; val m = ColorMatrix().apply { setSaturation(.45f) }; m.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, o, 0f, k, 0f, 0f, o, 0f, 0f, k, 0f, o, 0f, 0f, 0f, 1f, 0f))); colorFilter = ColorMatrixColorFilter(m) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = time(); val src = quad.map { Offset(it.x * b.width, it.y * b.height) }; val q0 = quad.map { Offset(box.left + it.x * box.width, box.top + it.y * box.height) }
        val scan = (t / .42f).coerceIn(0f, 1f); val flat = FastOutSlowInEasing.transform(((t - .46f) / .26f).coerceIn(0f, 1f)); val fly = FastOutSlowInEasing.transform(((t - .76f) / .24f).coerceIn(0f, 1f))
        val wide = hypot(q0[1].x - q0[0].x, q0[1].y - q0[0].y) + hypot(q0[2].x - q0[3].x, q0[2].y - q0[3].y); val tall = hypot(q0[3].x - q0[0].x, q0[3].y - q0[0].y) + hypot(q0[2].x - q0[1].x, q0[2].y - q0[1].y); val ar = if (wide > tall) 1.414f else .707f
        val fh = minOf(box.height * .86f, box.width * .86f / ar); val fw = fh * ar; val c = box.center
        val r0 = listOf(Offset(c.x - fw / 2, c.y - fh / 2), Offset(c.x + fw / 2, c.y - fh / 2), Offset(c.x + fw / 2, c.y + fh / 2), Offset(c.x - fw / 2, c.y + fh / 2))
        val g = if (thumb == Rect.Zero) Rect(c.x - 10, box.bottom + 40, c.x + 10, box.bottom + 70) else thumb; val r1 = listOf(g.topLeft, g.topRight, g.bottomRight, g.bottomLeft)
        val q = List(4) { mix(mix(q0[it], r0[it], flat), r1[it], fly) }
        drawRect(Color.Black.copy(alpha = .62f * minOf(1f, scan * 3f) * (1 - fly)))
        if (flat > 0f) drawPath(quadPath(q.map { it + Offset(0f, 12.dp.toPx() * (1 - fly)) }), Color.Black.copy(alpha = .3f * flat))
        warped(b, src, q, plain)
        if (scan < 1f) { val y = scan; warped(b, src, q, clean, listOf(q[0], q[1], mix(q[1], q[2], y), mix(q[0], q[3], y))); beamIn(q, y, 1f, 1f) } else warped(b, src, q, clean)
        edge(q, Beam.copy(alpha = (1 - flat) * .9f), 2.5.dp)
        val flash = (1 - t / .10f).coerceIn(0f, 1f); if (flash > 0f) drawPath(quadPath(q0), Color.White.copy(alpha = .75f * flash))
    }
}
