package ly.emad.laqta

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun VideoScreen(vm: Vm) {
    val p = vm.p ?: return; val c = LocalContext.current; var sheet by remember { mutableStateOf<String?>(null) }; val ex by Exporter.state.collectAsState(); val hear by vm.hear.collectAsState()
    var up by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { up = false }; LifecycleEventEffect(Lifecycle.Event.ON_START) { up = true }
    // the preview exists only while this screen is in sight and nothing is being exported
    val run = up && ex !is ExportState.Running
    DisposableEffect(run) {
        if (run) { val short = if (Runtime.getRuntime().availableProcessors() >= 8) 720 else 540; vm.preview = Preview(c.applicationContext, vm.live, short) { vm.playing = it.playing; vm.ready = it.ready; vm.viewError = it.error }.also { it.load(true, vm.pos) } }
        onDispose { vm.preview?.let { vm.pos = it.posMs.coerceAtMost(vm.tl.total); it.release() }; vm.preview = null; vm.playing = false; vm.ready = false; vm.viewError = null }
    }
    LaunchedEffect(vm.playing) { var n = 0; while (vm.playing) { vm.preview?.let { vm.pos = it.posMs; if (n++ % 20 == 0) it.near() }; delay(50) } }
    val act = LocalActivity.current; val awake = vm.playing || hear is Hear.On
    DisposableEffect(awake) { val w = act?.window; if (awake) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    BackHandler { if (sheet != null) sheet = null else vm.leave() }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { if (it.isNotEmpty()) vm.add(it) }
    val swap = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) vm.replace(it) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Top(p.name, "\u2066${Sums.clock(vm.pos)} / ${Sums.clock(vm.tl.total)}\u2069", warn = when { vm.lost.isNotEmpty() -> "ملف أحد المقاطع لم يعد موجودًا في الهاتف. حدّده ثم استبدله أو احذفه."; vm.viewError != null -> vm.viewError; else -> null })
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), Alignment.Center) {
            Box(Modifier.aspectRatio(p.shape.w.toFloat() / p.shape.h, matchHeightConstraintsFirst = p.shape != Shape.WIDE).clip(RoundedCornerShape(10.dp)).background(Color.Black).clickable { vm.preview?.let { if (it.playing) it.pause() else it.play() } }.semantics { contentDescription = "المعاينة" }) {
                if (run) key(p.shape) { AndroidView({ SurfaceView(it).also { v -> v.holder.addCallback(object : android.view.SurfaceHolder.Callback { override fun surfaceCreated(h: android.view.SurfaceHolder) {}; override fun surfaceDestroyed(h: android.view.SurfaceHolder) {}; override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, t: Int) { vm.preview?.shown() } }) } }, Modifier.fillMaxSize(), update = { v -> vm.preview?.surface { pl -> pl.setVideoSurfaceView(v) } }) }
                if (!vm.ready && vm.viewError == null && run) CircularProgressIndicator(Modifier.align(Alignment.Center).size(30.dp), color = C.gold, strokeWidth = 2.dp)
                if (vm.ready && !vm.playing) Box(Modifier.align(Alignment.Center).size(58.dp).clip(CircleShape).background(Color(0x88170E11)), Alignment.Center) { Icon("play", Modifier.size(26.dp)) }
            }
        }
        Spacer(Modifier.height(8.dp)); Strip(vm)
        Box(Modifier.fillMaxWidth().height(158.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (hear is Hear.On) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) { T("جارٍ كتابة الكلام: ${(hear as Hear.On).pct}٪", size = 15, bold = true); Bar((hear as Hear.On).pct / 100f); T("أبقِ التطبيق مفتوحًا، يتوقف العمل مؤقتًا إذا غادرته", size = 12, color = C.soft); Soft("إيقاف", Modifier.fillMaxWidth(), "close", h = 42.dp) { vm.stopCaption() } }
            else when (vm.tool) { Tool.CUT -> CutPanel(vm) { swap.launch(anyMedia) }; Tool.SPEED -> SpeedPanel(vm); Tool.SOUND -> SoundPanel(vm); Tool.TEXT -> TextPanel(vm) { sheet = it }; Tool.FX -> FxPanel(vm); Tool.TRANS -> TransPanel(vm); Tool.SIZE -> SizePanel(vm) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceEvenly) { for (t in Tool.entries) { val on = t == vm.tool
            Column(Modifier.weight(1f).height(54.dp).clip(round).background(if (on) C.high else Color.Transparent).clickable { vm.tool = t }.semantics { if (on) stateDescription = "محدّد" }, Arrangement.Center, Alignment.CenterHorizontally) { Icon(t.icon, Modifier.size(21.dp), if (on) C.gold else C.soft); Spacer(Modifier.height(3.dp)); T(t.ar, size = 10, color = if (on) C.ink else C.soft, bold = on) } } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Round("undo", "تراجع", on = vm.canUndo) { vm.undo() }; Round("redo", "إعادة", on = vm.canRedo) { vm.redo() }; Round("plus", "إضافة مقطع") { add.launch(anyMedia) }
            Round(if (vm.playing) "pause" else "play", if (vm.playing) "إيقاف مؤقت" else "تشغيل", on = vm.ready) { vm.preview?.let { if (it.playing) it.pause() else it.play() } }
            Go("تصدير", Modifier.weight(1f), "out", on = p.clips.isNotEmpty() && hear is Hear.Idle) { vm.preview?.pause(); if (Exporter.state.value !is ExportState.Running) Exporter.state.value = ExportState.Idle; sheet = "export" }
        }
    }
    when { ex is ExportState.Running || sheet == "export" || (ex as? ExportState.Done)?.project == p.id || (ex as? ExportState.Failed)?.project == p.id -> ExportSheet(vm, ex) { sheet = null }; sheet == "engine" -> EngineSheet(vm) { sheet = null }; sheet == "lines" -> LinesSheet(vm) { sheet = null }; sheet == "new" -> TextSheet("نص جديد", "") { s -> sheet = null; if (s != null) vm.newText(s) } }
}

@Composable fun Bar(k: Float) = Canvas(Modifier.fillMaxWidth().height(8.dp)) { drawRoundRect(C.high, cornerRadius = CornerRadius(20f)); drawRoundRect(C.ember, Offset(size.width * (1 - k), 0f), Size(size.width * k, size.height), CornerRadius(20f)) }

/** The whole project in one strip, always fitted to the width. Drag to move the line, tap to choose a clip. */
@Composable fun Strip(vm: Vm) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val total = maxOf(1L, vm.tl.total); val beats = vm.p?.music
    BoxWithConstraints(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp).semantics { contentDescription = "الشريط الزمني" }.pointerInput(Unit) {
        awaitEachGesture { val d = awaitFirstDown(); vm.preview?.scrub(true)
            fun ms(x: Float): Long { return (x / size.width * vm.tl.total).toLong().coerceIn(0, vm.tl.total) }
            fun go(x: Float) { vm.pos = ms(x); vm.preview?.seek(vm.pos); vm.tl.at(vm.pos)?.let { vm.sel = it.clip.id } }; go(d.position.x); d.consume(); drag(d.id) { it.consume(); go(it.position.x) }; vm.preview?.scrub(false) }
    }) {
        val w = maxWidth
        for (s in vm.tl.slots) { val on = s.clip.id == vm.clip?.id; val end = vm.tl.slots.getOrNull(s.i + 1)?.start ?: s.end; val k = (end - s.start).toFloat() / total
            Row(Modifier.offset(x = w * (s.start.toFloat() / total)).width(w * k).height(48.dp).padding(horizontal = .5.dp).clip(RoundedCornerShape(7.dp)).background(if (s.clip.id in vm.lost) Color(0xFF6A2A1E) else C.high).border(if (on) 2.dp else 0.dp, if (on) C.gold else Color.Transparent, RoundedCornerShape(7.dp))) {
                vm.strip(s.clip)?.forEach { b -> Image(remember(b) { b.asImageBitmap() }, null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) } } }
        Canvas(Modifier.fillMaxSize()) {
            for (s in vm.tl.slots) if (s.transMs > 0) { val x = s.start.toFloat() / total * size.width; drawRect(Color(0x99FF6A3D), Offset(x, 0f), Size(s.transMs.toFloat() / total * size.width, 48.dp.toPx())) }
            for (l in vm.tl.lines) drawRoundRect(C.gold, Offset(l.a.toFloat() / total * size.width, 50.dp.toPx()), Size(maxOf(2f, (l.b - l.a).toFloat() / total * size.width - 1), 3.dp.toPx()), CornerRadius(4f))
            if (beats != null && beats.beats.isNotEmpty() && total < 60_000) { var o = 0L; while (o < total) { for (b in beats.beats) { val t = o + b; if (t < total) drawCircle(C.ember, 1.5.dp.toPx(), Offset(t.toFloat() / total * size.width, 55.5.dp.toPx())) }; o += maxOf(500, beats.durMs) } }
            val x = (vm.pos.toFloat() / total).coerceIn(0f, 1f) * size.width; drawRoundRect(Color.White, Offset(x - 1.5.dp.toPx(), -3f), Size(3.dp.toPx(), 52.dp.toPx()), CornerRadius(4f))
        }
    }
}

@Composable private fun two(m: Modifier = Modifier, f: @Composable RowScope.() -> Unit) = Row(m.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = f)
@Composable fun CutPanel(vm: Vm, swap: () -> Unit) { val k = vm.clip ?: return; val i = vm.p!!.clips.indexOfFirst { it.id == k.id }
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        two { Go("قسّم هنا", Modifier.weight(1.2f).height(58.dp), "split") { vm.split() }; Soft("ابدأ من هنا", Modifier.weight(1f), h = 58.dp) { vm.trimHere(true) }; Soft("انتهِ هنا", Modifier.weight(1f), h = 58.dp) { vm.trimHere(false) } }
        two { Soft("تقديم", Modifier.weight(1f), "earlier", i > 0, h = 54.dp) { vm.edit { Edit.move(it, k.id, -1) } }; Soft("تأخير", Modifier.weight(1f), "later", i < vm.p!!.clips.lastIndex, h = 54.dp) { vm.edit { Edit.move(it, k.id, 1) } }; Soft("استبدال", Modifier.weight(1f), h = 54.dp, click = swap); Soft("حذف", Modifier.weight(1f), "bin", warn = true, h = 54.dp) { vm.remove() } }
    } }
@Composable fun SpeedPanel(vm: Vm) { val k = vm.clip ?: return
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        if (k.photo) { T("مدة ظهور الصورة", color = C.soft); Slide("المدة", (k.outMs - k.inMs) / 1000f, .5f..15f, show = { String.format(java.util.Locale.US, "%.1f ث", it) }, start = { vm.mark() }) { v -> vm.slideClip { it.copy(inMs = 0, outMs = (v * 10).toLong() * 100) } }; T("تُطبَّق على الصورة المحدّدة فقط", size = 12, color = C.soft) }
        else { T("مدة المقطع بعد التغيير: ${Sums.clock(k.playMs)}", color = C.soft); Seg(listOf(.25f, .5f, .75f, 1f).map { it to "${if (it == 1f) "1" else it.toString()}×" }, k.speed) { v -> vm.editClip { it.copy(speed = v) } }; Seg(listOf(1.25f, 1.5f, 2f, 4f).map { it to "${if (it % 1 == 0f) it.toInt().toString() else it.toString()}×" }, k.speed) { v -> vm.editClip { it.copy(speed = v) } } }
    } }
@Composable fun SoundPanel(vm: Vm) { val k = vm.clip ?: return; val m = vm.p!!.music; val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) vm.music(it) }
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        Slide(if (k.hasAudio) "صوت المقطع" else "المقطع بلا صوت", if (k.hasAudio) k.volume else 0f, 0f..2f, on = k.hasAudio, start = { vm.mark() }) { v -> vm.slideClip { it.copy(volume = v) } }
        if (m == null) { T("اختر ملفًا من هاتفك. تأكّد أن لك حق استعماله قبل النشر.", size = 12, color = C.soft); Go("إضافة موسيقى", Modifier.fillMaxWidth(), "sound") { pick.launch(arrayOf("audio/*")) } }
        else { Slide(m.name.take(24), m.volume, 0f..1f, start = { vm.mark() }) { v -> vm.p?.let { q -> vm.set(q.copy(music = q.music?.copy(volume = v))) } }; two { Soft(if (m.beats.isEmpty()) "بلا إيقاع واضح" else "${m.beats.size} نبضة", Modifier.weight(1f), on = false, h = 40.dp) {}; Soft("تغيير", Modifier.weight(1f), h = 40.dp) { pick.launch(arrayOf("audio/*")) }; Soft("إزالة", Modifier.weight(1f), "bin", warn = true, h = 40.dp) { vm.edit { it.copy(music = null) } } } }
    } }
@Composable fun TextPanel(vm: Vm, open: (String) -> Unit) { val l = vm.p!!.look
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        two { Go("كتابة الكلام", Modifier.weight(1.3f).height(44.dp), "wand") { open("engine") }; Soft("نص جديد", Modifier.weight(1f), "plus", h = 44.dp) { open("new") }; Soft("النصوص ${vm.p!!.cues.size}", Modifier.weight(1f), on = vm.p!!.cues.isNotEmpty(), h = 44.dp) { open("lines") } }
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(Words.STYLES) { (id, ar) -> val on = id == l.style; Box(Modifier.height(36.dp).clip(round).background(if (on) C.gold else C.high).clickable { vm.edit { it.copy(look = it.look.copy(style = id)) } }.padding(horizontal = 14.dp).semantics { if (on) stateDescription = "محدّد" }, Alignment.Center) { T(ar, size = 12, color = if (on) Color(0xFF2A1512) else C.ink, bold = on) } } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Seg(listOf(2 to "أعلى", 1 to "وسط", 0 to "أسفل"), l.place, Modifier.weight(1f), 36.dp) { v -> vm.edit { it.copy(look = it.look.copy(place = v)) } }
            Words.COLORS.forEachIndexed { i, col -> Box(Modifier.size(32.dp).clip(CircleShape).background(Color(col)).border(if (i == l.color) 3.dp else 0.dp, if (i == l.color) Color.White else Color.Transparent, CircleShape).clickable { vm.edit { it.copy(look = it.look.copy(color = i)) } }.semantics { contentDescription = "اللون ${i + 1}" }) } }
    } }

@Composable fun Tiles(vm: Vm, kind: String, cur: String?, none: String, pick: (String?) -> Unit) = LazyRow(Modifier.fillMaxWidth().height(82.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    items(listOf<Fx?>(null) + FxBook.of(kind), { it?.id ?: "none" }) { f -> val on = f?.id == cur
        Column(Modifier.width(62.dp).clickable { pick(f?.id) }.semantics { if (on) stateDescription = "محدّد" }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(C.high).border(if (on) 2.dp else 0.dp, if (on) C.gold else Color.Transparent, RoundedCornerShape(12.dp)), Alignment.Center) { if (f == null) Icon("close", Modifier.size(20.dp), C.soft) else vm.tiles["$kind/${f.id}"]?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize()) } ?: Icon("fx", Modifier.size(20.dp), C.soft) }
            Spacer(Modifier.height(3.dp)); T(f?.ar ?: none, size = 10, color = if (on) C.gold else C.soft) } }
}
@Composable fun FxPanel(vm: Vm) { val k = vm.clip ?: return; var kind by remember { mutableStateOf("effect") }; val b = vm.strip(k)?.firstOrNull()
    LaunchedEffect(kind, b) { if (b != null) vm.tiles(kind, b) }
    val id = if (kind == "filter") k.filter else k.effect; val v = if (kind == "filter") k.filterK else k.effectK
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        Tiles(vm, kind, id, "بلا") { x -> vm.editClip { if (kind == "filter") it.copy(filter = x) else it.copy(effect = x) } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Seg(listOf("effect" to "تأثيرات", "filter" to "فلاتر"), kind, Modifier.width(148.dp), 40.dp) { kind = it }
            Slide("القوة", v, 0f..1f, Modifier.weight(1f).height(40.dp), on = id != null, start = { vm.mark() }) { x -> vm.slideClip { if (kind == "filter") it.copy(filterK = x) else it.copy(effectK = x) } }
            Soft("للكل", Modifier.width(56.dp), on = vm.p!!.clips.size > 1, h = 40.dp) { vm.edit { q -> q.copy(clips = q.clips.map { if (kind == "filter") it.copy(filter = k.filter, filterK = k.filterK) else it.copy(effect = k.effect, effectK = k.effectK) }) } } }
    } }
@Composable fun TransPanel(vm: Vm) { val q = vm.p!!; if (q.clips.size < 2) { Box(Modifier.fillMaxSize(), Alignment.Center) { T("أضف مقطعًا ثانيًا لتضع بينهما انتقالًا", color = C.soft, size = 14) }; return }
    val i = q.clips.indexOfFirst { it.id == vm.clip?.id }.coerceAtLeast(1); val k = q.clips[i]; val a = vm.strip(q.clips[i - 1])?.lastOrNull(); val b = vm.strip(k)?.firstOrNull()
    LaunchedEffect(a, b) { if (a != null && b != null) for (f in FxBook.of("transition")) vm.tiles["transition/${f.id}"] = vm.transTile(a, b, f.id) }
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        Tiles(vm, "transition", k.trans, "قطع") { x -> vm.edit { Edit.put(it, k.copy(trans = x)) }; if (x != null) vm.tl.slot(k.id)?.let { s -> vm.preview?.seek(maxOf(0, s.start - 300)); vm.preview?.play() } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T("بين $i و${i + 1}", Modifier.width(72.dp), size = 12, color = C.gold, bold = true); Seg(listOf(400L to "0.4 ث", 800L to "0.8 ث", 1200L to "1.2 ث"), k.transMs, Modifier.weight(1f), 40.dp) { v -> vm.edit { Edit.put(it, k.copy(transMs = v)) } }; Soft("للكل", Modifier.width(56.dp), h = 40.dp) { vm.edit { n -> n.copy(clips = n.clips.mapIndexed { j, x -> if (j == 0) x else x.copy(trans = k.trans, transMs = k.transMs) }) } } }
    } }
@Composable fun SizePanel(vm: Vm) { val k = vm.clip ?: return
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) { Seg(Shape.entries.map { it to "${it.ar} ${it.w}:${it.h}" }, vm.p!!.shape, h = 44.dp) { v -> vm.edit { it.copy(shape = v) } }; Seg(listOf(true to "ملء الإطار", false to "إظهار المقطع كاملًا"), k.crop, h = 40.dp) { v -> vm.editClip { it.copy(crop = v) } }
        two { Soft("تدوير", Modifier.weight(1f), "turn", h = 40.dp) { vm.editClip { it.copy(turn = (it.turn + 90) % 360) } }; Soft("تطبيق على الكل", Modifier.weight(1f), on = vm.p!!.clips.size > 1, h = 40.dp) { vm.edit { q -> q.copy(clips = q.clips.map { it.copy(crop = k.crop) }) } } } } }

// ---------- sheets ----------
@Composable fun TextSheet(title: String, was: String, extra: @Composable () -> Unit = {}, done: (String?) -> Unit) { var s by remember { mutableStateOf(was) }; BackHandler { done(null) }
    Sheet({ done(null) }) { T(title, size = 16, bold = true); Field(s, "اكتب النص هنا", single = false) { s = it.take(160) }; extra(); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("إلغاء", Modifier.weight(1f)) { done(null) }; Go("حفظ", Modifier.weight(1f), "check", s.isNotBlank()) { done(s) } } } }

@Composable fun EngineSheet(vm: Vm, close: () -> Unit) { val c = LocalContext.current; var m by remember { mutableStateOf(if (Model.EXACT.ready(c) && !Model.FAST.ready(c)) Model.EXACT else Model.FAST) }; var st by remember { mutableStateOf<Fetch.S>(Fetch.S.None) }; var ready by remember { mutableStateOf(false) }; val pf = remember { c.getSharedPreferences("laqta", 0) }; var names by remember { mutableStateOf(pf.getString("names", "")!!) }
    LaunchedEffect(m) { while (true) { ready = m.ready(c); val s = Fetch.look(c, m); if (s !is Fetch.S.None || st is Fetch.S.Going) st = s; delay(700) } }
    Sheet(close) {
        T("كتابة الكلام تلقائيًا", size = 16, bold = true); Seg(Model.entries.map { it to "${it.ar} · ${Sums.mb(it.bytes)}" }, m) { m = it; st = Fetch.S.None }
        T(if (m == Model.FAST) "يخطئ في كلمة من كل خمس تقريبًا مع اللهجة. راجع النص قبل النشر." else "يخطئ في كلمة من كل سبع تقريبًا، ويحتاج إلى وقت أطول بثلاث مرات.", size = 12, color = C.soft, lines = 2)
        val s = st
        when {
            ready -> { T("كلمات تتكرر في كلامك (أسماء بضاعة أو أماكن)، تساعد المحرك على كتابتها", size = 12, color = C.soft, lines = 2); Field(names, "مثال: شناطي، كنادر، شارع دبي") { names = it.take(200) }
                Go("ابدأ الكتابة", Modifier.fillMaxWidth(), "wand") { pf.edit().putString("names", names).apply(); close(); vm.caption(m, names) }; Soft("حذف المحرك من الهاتف", Modifier.fillMaxWidth(), "bin", h = 42.dp) { m.at(c).delete(); ready = false } }
            s is Fetch.S.Going -> { T(s.waiting ?: "جارٍ التنزيل: ${s.pct}٪", size = 14, bold = true); Bar(s.pct / 100f); T("يمكنك مغادرة التطبيق، يستمر التنزيل وحده.", size = 12, color = C.soft); Soft("إلغاء التنزيل", Modifier.fillMaxWidth(), "close") { Fetch.stop(c, m); st = Fetch.S.None } }
            else -> { if (s is Fetch.S.Bad) Note(s.say); T("يُنزَّل المحرك مرة واحدة، ثم يعمل داخل هاتفك بلا إنترنت.", size = 12, color = C.soft, lines = 2)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { fun go(w: Boolean) { val e = Fetch.start(c, m, w); st = if (e != null) Fetch.S.Bad(e) else Fetch.look(c, m) }; Soft("عبر Wi-Fi فقط", Modifier.weight(1f)) { go(true) }; Go("تنزيل الآن", Modifier.weight(1f)) { go(false) } } }
        }
    } }

@Composable fun LinesSheet(vm: Vm, close: () -> Unit) { var ed by remember { mutableStateOf<Cue?>(null) }; val e = ed; BackHandler { if (ed != null) ed = null else close() }
    if (e != null) { TextSheet("تعديل النص", e.text, { Soft("حذف هذا النص", Modifier.fillMaxWidth(), "bin", warn = true, h = 44.dp) { vm.edit { q -> q.copy(cues = q.cues.filter { it.id != e.id }) }; ed = null } }) { s -> if (s != null) vm.edit { q -> q.copy(cues = q.cues.map { if (it.id == e.id) it.withText(s) else it }) }; ed = null }; return }
    Sheet(close) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { T("النصوص", size = 16, bold = true); val n = vm.tl.lines.sumOf { l -> l.cue.words.count { !it.sure } }; T(if (n > 0) "$n كلمات تحتاج إلى مراجعة" else "لا كلمات مشكوك فيها", size = 12, color = C.gold) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { items(vm.tl.lines, { it.cue.id }) { l -> Row(Modifier.fillMaxWidth().clip(round).background(C.high).clickable { vm.pos = l.a; vm.preview?.seek(l.a); ed = l.cue }.padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            T(Sums.clock(l.a), size = 12, color = C.soft); androidx.compose.material3.Text(buildAnnotatedString { l.cue.words.forEachIndexed { i, w -> if (i > 0) append(" "); if (w.sure) append(w.t) else withStyle(SpanStyle(color = C.bad, textDecoration = TextDecoration.Underline)) { append(w.t) } } }, Modifier.weight(1f), color = C.ink, fontFamily = Alex, fontSize = 14.sp); Icon("text", Modifier.size(16.dp), C.soft) } } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("حذف الكل", Modifier.weight(1f), "bin", warn = true) { vm.edit { it.copy(cues = emptyList()) }; close() }; Go("تم", Modifier.weight(1f)) { close() } } } }

@Composable fun ExportSheet(vm: Vm, ex: ExportState, close: () -> Unit) { val c = LocalContext.current; val p = vm.p ?: return; var short by remember { mutableIntStateOf(1080) }; val ask = askNotify(); val done = { Exporter.state.value = ExportState.Idle; close() }
    if (ex !is ExportState.Running) BackHandler { done() }
    Sheet({ if (ex !is ExportState.Running) done() }) { when (ex) {
        is ExportState.Idle -> { T("تصدير الفيديو", size = 16, bold = true); Seg(listOf(720 to "720", 1080 to "1080", 2160 to "4K"), short, h = 46.dp) { short = it }; val (w, h) = p.shape.size(short)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { T("${p.shape.ar} · $w×$h", color = C.soft); T("نحو ${Sums.mb(Sums.bytes(vm.tl.total, short))}", color = C.gold, bold = true) }; if (short == 2160) T("قد لا يقبل الهاتف 4K لهذا المشروع، وحينها نصدّره بأعلى دقة يقبلها ونخبرك.", size = 12, color = C.soft, lines = 2)
            Go("ابدأ التصدير", Modifier.fillMaxWidth(), "out") { ask(); Exporter.start(c.applicationContext, p, short) } }
        is ExportState.Running -> { T(if (ex.hot) "الهاتف ساخن، نُبطئ التصدير قليلًا" else "جارٍ التصدير بدقة ${if (ex.short == 2160) "4K" else ex.short}", size = 16, bold = true); T("${ex.pct}٪", Modifier.fillMaxWidth(), size = 40, bold = true, color = C.gold, align = androidx.compose.ui.text.style.TextAlign.Center); Bar(ex.pct / 100f); T("يمكنك مغادرة التطبيق، وسيصلك إشعار عند الانتهاء.", size = 12, color = C.soft); Soft("إلغاء التصدير", Modifier.fillMaxWidth(), "close") { Exporter.cancel(c.applicationContext) } }
        is ExportState.Done -> { T("اكتمل التصدير", size = 16, bold = true); ex.note?.let { Note(it) }; T("حُفظ في المعرض، ألبوم «${Media.ALBUM}» · ${ex.w}×${ex.h} · ${Sums.mb(ex.bytes)}", color = C.soft, lines = 2)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("مشاهدة", Modifier.weight(1f), "play") { send(c, Intent(Intent.ACTION_VIEW).setDataAndType(ex.uri, "video/mp4"), false) }; Go("مشاركة", Modifier.weight(1f), "share") { send(c, Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, ex.uri), true) } }; Soft("متابعة التعديل", Modifier.fillMaxWidth(), h = 44.dp) { done() } }
        is ExportState.Failed -> { T("لم يكتمل التصدير", size = 16, bold = true); Note(ex.say); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("رجوع", Modifier.weight(1f)) { done() }; if (ex.lower > 0) Go("بدقة ${ex.lower}", Modifier.weight(1f), "out") { Exporter.start(c.applicationContext, p, ex.lower) } else Go("إعادة المحاولة", Modifier.weight(1f)) { Exporter.start(c.applicationContext, p, short) } } }
    } } }
fun send(c: android.content.Context, i: Intent, choose: Boolean) { i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); runCatching { c.startActivity((if (choose) Intent.createChooser(i, "مشاركة عبر") else i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }
