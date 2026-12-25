package ly.emad.jalib

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ———————————————————— الطابور ————————————————————

@Composable
fun QueueScreen(a: MainActivity) {
    val c = LocalContext.current
    val jobs = Queue.jobs
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
            Text("الطابور", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (jobs.any { it.state == St.DONE || it.state == St.CANCELLED }) Text("مسح المكتمل", color = Royal, fontWeight = FontWeight.Medium, modifier = Modifier.press { Queue.clearFinished() }.padding(6.dp))
        }
        if (jobs.isEmpty()) Empty(Icons.AutoMirrored.Rounded.List, "الطابور فارغ", "كل ما تضيفه للتحميل يظهر هنا، ويكتمل حتى لو أغلقت التطبيق")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(jobs, key = { it.id }) { j -> JobRow(c, a, j) }
        }
    }
}

@Composable
private fun JobRow(c: Context, a: MainActivity, j: Job) {
    Card(pad = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp, 40.dp).clip(RoundedCornerShape(10.dp)).background(Ice), contentAlignment = Alignment.Center) {
                if (j.thumb != null) AsyncImage(j.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(when (j.kind) { Kind.VIDEO -> Icons.Rounded.Movie; Kind.IMAGE -> Icons.Rounded.Image; else -> Icons.Rounded.MusicNote }, null, tint = Royal)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(j.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                val what = when (j.kind) { Kind.VIDEO -> "فيديو · ${Engine.qualityLabel(j.height)}"; Kind.AUDIO -> "صوت · ${j.audioFmt.uppercase()}"; Kind.CONVERT -> "تحويل إلى ${j.audioFmt.uppercase()}"; Kind.IMAGE -> "صورة بأعلى دقة" }
                val cut = if (j.from != null && j.to != null) " · من ${clock(j.from)} إلى ${clock(j.to)}" else ""
                Text(siteName(j.site) + " · " + what + cut, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when (j.state) {
                St.QUEUED, St.RUNNING, St.WAITING -> IconBtn(Icons.Rounded.Close, "إلغاء") { DownloadService.cancel(c, j.id) }
                St.FAILED, St.CANCELLED -> {
                    IconBtn(Icons.Rounded.Refresh, "إعادة") { Queue.update(j.id) { it.copy(state = St.QUEUED, msg = "", tries = 0, progress = 0f) }; DownloadService.kick(c) }
                    IconBtn(Icons.Rounded.DeleteOutline, "حذف") { Queue.remove(j.id) }
                }
                St.DONE -> IconBtn(Icons.Rounded.PlayArrow, "تشغيل") { Library.items.firstOrNull { it.id == j.recId }?.let { a.playing = it; a.page = "player" } }
            }
        }
        Spacer(Modifier.height(10.dp))
        when (j.state) {
            St.RUNNING -> {
                Progress(j.progress, indeterminate = j.progress <= 0f || j.msg.isNotEmpty())
                Spacer(Modifier.height(6.dp))
                Row {
                    Text(j.msg.ifEmpty { "${(j.progress * 100).toInt()}%" }, color = Royal, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (j.eta > 0 && j.msg.isEmpty()) Text("المتبقي ${clock(j.eta.toInt())}", color = Muted, fontSize = 12.sp)
                }
            }
            St.QUEUED -> Status(Icons.Rounded.Schedule, "في الطابور", Muted)
            St.WAITING -> Status(Icons.Rounded.WifiOff, j.msg.ifEmpty { "بانتظار الاتصال" }, Color(0xFFB7791F))
            St.DONE -> Status(Icons.Rounded.CheckCircle, "اكتمل · في المكتبة", Good)
            St.FAILED -> Status(Icons.Rounded.ErrorOutline, j.msg.ifEmpty { "تعذّر التحميل" }, Danger)
            St.CANCELLED -> Status(Icons.Rounded.Block, "أُلغي", Muted)
        }
    }
}

@Composable private fun Status(i: ImageVector, t: String, col: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) { Icon(i, null, tint = col, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(t, color = col, fontSize = 13.sp) }
}

@Composable fun IconBtn(i: ImageVector, desc: String, tint: Color = Muted, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).press(onClick = onClick), contentAlignment = Alignment.Center) { Icon(i, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable fun Empty(i: ImageVector, t: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(top = 70.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Ice), contentAlignment = Alignment.Center) { Icon(i, null, tint = Royal, modifier = Modifier.size(40.dp)) }
        Spacer(Modifier.height(14.dp)); Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ———————————————————— المكتبة ————————————————————

@Composable
fun LibraryScreen(a: MainActivity) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Library.prune(c) }; Fix.scan(c) }
    val bad = Fix.bad()
    val fx = Fix.state
    // نتيجة الإصلاح تبان شوية وبعدين يرجع البنر يعدّ (لو في فيديوهات باقية)
    LaunchedEffect(fx) { if (fx is Fix.St.Done) { kotlinx.coroutines.delay(8000); if (Fix.state === fx) Fix.state = Fix.St.Idle } }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) Fix.repairPicked(c, u, u.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null } ?: "فيديو مصلّح") }
    var filter by remember { mutableStateOf("all") }
    val sites = Library.items.map { it.site }.distinct()
    val shown = Library.items.filter { when (filter) { "all" -> true; "video" -> !it.audio && !it.image; "audio" -> it.audio; "image" -> it.image; else -> it.site == filter } }
    var ask by remember { mutableStateOf<Rec?>(null) }
    Column(Modifier.fillMaxSize()) {
        Text("المكتبة", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp))
        Row(Modifier.semantics { contentDescription = "فلاتر المكتبة" }.nestedScroll(KeepHorizontal).horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("الكل", filter == "all") { filter = "all" }
            Chip("فيديو", filter == "video", Icons.Rounded.Movie) { filter = "video" }
            Chip("صوت", filter == "audio", Icons.Rounded.MusicNote) { filter = "audio" }
            if (Library.items.any { it.image }) Chip("صور", filter == "image", Icons.Rounded.Image) { filter = "image" }
            sites.forEach { s -> Chip(siteName(s), filter == s, siteIcon(s)) { filter = s } }
        }
        // جالب 1.7: البيانات فوق (كم فيديو ممكن ما يترفعش، أو التقدم)، والأزرار تحت
        FixBanner(bad.size, fx)
        if (shown.isEmpty()) Empty(Icons.Rounded.VideoLibrary, "المكتبة فارغة", "الفيديوهات والملفات الصوتية التي تحمّلها تظهر هنا مرتبة حسب المنصة")
        LazyColumn(Modifier.weight(1f).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).press { a.playing = r; a.page = "player" }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Thumb(r, Modifier.size(96.dp, 60.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(siteIcon(r.site), null, tint = siteColor(r.site), modifier = Modifier.size(13.dp)); Spacer(Modifier.width(4.dp))
                            Text(listOfNotNull(siteName(r.site), size(r.size), r.duration.takeIf { it > 0 }?.let { clock(it) }).joinToString(" · "), color = Muted, fontSize = 12.sp)
                        }
                        if (!r.audio && !r.image && r.vc.isNotBlank()) {
                            val okv = r.vc.startsWith("ok:")
                            Text(if (okv) r.vc.substringAfter(':').substringBefore('|') else "قد لا يُرفع إلى تيك توك · " + r.vc.substringAfter(':').substringBefore('|'),
                                color = if (okv) Muted else Warn, fontSize = 11.sp, fontWeight = if (okv) FontWeight.Normal else FontWeight.Bold,
                                modifier = Modifier.semantics { contentDescription = if (okv) "صيغة متوافقة" else "صيغة غير متوافقة" })
                        }
                    }
                    if (!r.audio && !r.image && r.vc.startsWith("bad:")) IconBtn(Icons.Rounded.Build, "إصلاح للرفع", Royal) { Fix.repair(c, listOf(r)) }
                    if (r.image) IconBtn(Icons.Rounded.LibraryMusic, "إضافة موسيقى", Royal) { a.mixPhotos = listOf(r); a.page = "mix" }
                    IconBtn(Icons.Rounded.Share, "مشاركة") { share(c, r) }
                    IconBtn(Icons.Rounded.DeleteOutline, "حذف من المكتبة") { ask = r }
                }
            }
        }
        // الأزرار تحت قريبة من الصبع
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (fx is Fix.St.Busy) BigButton("إلغاء الإصلاح", Icons.Rounded.Close, Modifier.weight(1f), primary = false) { Fix.cancel() }
            else {
                if (bad.isNotEmpty()) BigButton("إصلاح الكل (${bad.size})", Icons.Rounded.Build, Modifier.weight(1f)) { Fix.repair(c, bad) }
                BigButton("إصلاح فيديو من الجوال", Icons.Rounded.VideoFile, Modifier.weight(1f), primary = false) { pick.launch(arrayOf("video/*")) }
            }
        }
    }
    ask?.let { r ->
        AlertDialog(onDismissRequest = { ask = null }, containerColor = Snow,
            title = { Text("حذف الملف؟", fontWeight = FontWeight.Bold) }, text = { Text("سيُحذف «${r.title}» من الجهاز نهائيًا.") },
            confirmButton = { TextButton({ Library.delete(c, r); ask = null }) { Text("حذف", color = Danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ ask = null }) { Text("إلغاء", color = Royal) } })
    }
}

@Composable
private fun Thumb(r: Rec, m: Modifier) {
    val c = LocalContext.current
    val bmp by produceState<Bitmap?>(null, r.uri) {
        value = if (r.audio) null else withContext(Dispatchers.IO) { runCatching {
            if (r.hidden) android.media.ThumbnailUtils.createVideoThumbnail(File(Uri.parse(r.uri).path!!), android.util.Size(320, 200), null)
            else c.contentResolver.loadThumbnail(Uri.parse(r.uri), android.util.Size(320, 200), null) }.getOrNull() }
    }
    Box(m.clip(RoundedCornerShape(12.dp)).background(Ice), contentAlignment = Alignment.Center) {
        when {
            bmp != null -> Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            r.image -> AsyncImage(r.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            r.thumb != null && !r.audio -> AsyncImage(r.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else -> Icon(if (r.audio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, null, tint = Royal, modifier = Modifier.size(28.dp))
        }
        if (!r.audio && !r.image) Icon(Icons.Rounded.PlayCircle, null, tint = Snow.copy(alpha = .9f), modifier = Modifier.size(24.dp))
    }
}

fun share(c: Context, r: Rec) {
    // الفيديو المخفي من المعرض يتشارك عن طريق جالب نفسه (رابط مؤقت للتطبيق اللي تختاره بس)
    val u = if (r.hidden) androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.files", File(Uri.parse(r.uri).path!!)) else Uri.parse(r.uri)
    val i = Intent(Intent.ACTION_SEND).setType(r.mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    c.startActivity(Intent.createChooser(i, "مشاركة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// ———————————————————— المشغّل ————————————————————

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(r: Rec, onMusic: (Rec) -> Unit = {}, back: () -> Unit) {
    val c = LocalContext.current
    if (r.image) { ImageViewer(r, onMusic, back); return }
    val player = remember(r.uri) { ExoPlayer.Builder(c).build().apply { setMediaItem(MediaItem.fromUri(r.uri)); prepare(); playWhenReady = true } }
    DisposableEffect(player) { PlayerProbe.p = player; onDispose { PlayerProbe.p = null; player.release() } }
    Column(Modifier.fillMaxSize().background(Color(0xFF050A14)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "رجوع", Snow, back)
            Text(r.title, color = Snow, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), fontWeight = FontWeight.Medium)
            IconBtn(Icons.Rounded.Share, "مشاركة", Snow) { share(c, r) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (r.audio) Box(Modifier.size(180.dp).clip(RoundedCornerShape(36.dp)).background(Royal), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, tint = Snow, modifier = Modifier.size(90.dp))
            }
            AndroidView({ (android.view.LayoutInflater.from(it).inflate(R.layout.player, null) as PlayerView).apply {
                this.player = player; layoutParams = ViewGroup.LayoutParams(-1, -1); setShowNextButton(false); setShowPreviousButton(false); showController()
                if (r.audio) { controllerShowTimeoutMs = 0; controllerHideOnTouch = false; setBackgroundColor(0) }
            } }, Modifier.fillMaxSize())
        }
    }
}

object PlayerProbe { @Volatile var p: ExoPlayer? = null }

// ———————————————————— تحويل فيديو إلى صوت ————————————————————

@Composable
fun ConvertScreen(a: MainActivity) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var fmt by remember { mutableStateOf(Prefs.audioFmt) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) picked = u to displayName(c, u) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("تحويل فيديو إلى صوت", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("اختر أي فيديو من جوالك لتحصل على ملف صوتي.", color = Muted)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Frost).border(1.5.dp, if (picked != null) Royal else Line, RoundedCornerShape(22.dp))
            .press { pick.launch("video/*") }.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(70.dp).clip(CircleShape).background(Snow), contentAlignment = Alignment.Center) {
                Icon(if (picked == null) Icons.Rounded.VideoFile else Icons.Rounded.CheckCircle, null, tint = Royal, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(picked?.second ?: "اختيار فيديو", fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (picked == null) "من المعرض أو الملفات" else "المس لتغيير الفيديو", color = Muted, fontSize = 13.sp)
        }
        SectionTitle("صيغة الصوت")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("MP3 · 320", fmt == "mp3", Icons.Rounded.MusicNote) { fmt = "mp3" }
            Chip("M4A · أصلي", fmt == "m4a", Icons.Rounded.GraphicEq) { fmt = "m4a" }
        }
        BigButton(if (busy) "جارٍ التجهيز…" else "تحويل", Icons.Rounded.AudioFile, Modifier.fillMaxWidth().height(56.dp), enabled = picked != null && !busy) {
            val (u, name) = picked ?: return@BigButton
            busy = true
            scope.launch {
                val ok = runCatching {
                    withContext(Dispatchers.IO) {
                        val title = name.substringBeforeLast('.').ifBlank { "صوت" }
                        val ext = name.substringAfterLast('.', "mp4").lowercase().take(5)
                        val job = Job(url = "", title = title, site = "local", kind = Kind.CONVERT, audioFmt = fmt)
                        val f = File(DownloadService.jobDir(c, job.id), "in.$ext")
                        c.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 16) } }
                        Queue.add(c, job.copy(url = Uri.fromFile(f).toString()))
                    }
                }.isSuccess
                busy = false
                if (ok) { picked = null; Toast.makeText(c, "بدأ التحويل", Toast.LENGTH_SHORT).show(); a.tab = 1 }
                else Toast.makeText(c, "تعذّرت قراءة الفيديو", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

fun displayName(c: Context, u: Uri): String = runCatching {
    c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: u.lastPathSegment ?: "فيديو.mp4"

// ———————————————————— الإعدادات ————————————————————

@Composable
fun SettingsScreen(a: MainActivity) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var ver by remember { mutableStateOf("…") }
    var updating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ver = withContext(Dispatchers.IO) { Engine.version(c) } }
    // نرجع من شاشة إذن الظهور فوق التطبيقات
    val overlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (android.provider.Settings.canDrawOverlays(c)) { Prefs.saveBubble(true); BubbleService.start(c) }
        else Toast.makeText(c, "يجب السماح لجالب بالظهور فوق التطبيقات", Toast.LENGTH_LONG).show()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header("الإعدادات") { a.page = null }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("التحميل")
            Toggle(Icons.Rounded.Wifi, "التحميل على الواي فاي فقط", "توفير البيانات: ينتظر الواي فاي بدلًا من استهلاك رصيدك", Prefs.wifiOnly) { Prefs.saveWifi(it); DownloadService.kick(c) }
            AnimatedVisibility(Prefs.wifiOnly) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Frost).padding(14.dp)) {
                    Text("ما ينتظر الواي فاي:", fontWeight = FontWeight.Medium)
                    Text("الأصغر من الحد يُحمَّل عبر البيانات، وما حجمه غير معروف ينتظر الواي فاي.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.nestedScroll(KeepHorizontal).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "الكل", 50 to "أكبر من 50 م.ب", 100 to "أكبر من 100 م.ب", 300 to "أكبر من 300 م.ب").forEach { (v, t) ->
                            Chip(t, Prefs.wifiLimit == v) { Prefs.saveWifiLimit(v); DownloadService.kick(c) }
                        }
                    }
                }
            }
            Toggle(Icons.Rounded.ClosedCaption, "تحميل الترجمة تلقائيًا", "العربية والإنجليزية إن وُجدت، داخل ملف الفيديو", Prefs.subs) { Prefs.saveSubs(it) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, null, tint = Royal); Spacer(Modifier.width(12.dp))
                Text("صيغة الصوت المفضلة", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Chip("MP3", Prefs.audioFmt == "mp3") { Prefs.saveAudio("mp3") }; Spacer(Modifier.width(6.dp))
                Chip("M4A", Prefs.audioFmt == "m4a") { Prefs.saveAudio("m4a") }
            }
            SectionTitle("الراحة والخصوصية")
            Toggle(Icons.Rounded.BubbleChart, "الفقاعة العائمة", "انسخ رابطًا في أي تطبيق ثم المس الفقاعة. الضغط المطوّل عليها يوقفها", Prefs.bubble) { on ->
                if (!on) { Prefs.saveBubble(false); BubbleService.stop(c) }
                else if (android.provider.Settings.canDrawOverlays(c)) { Prefs.saveBubble(true); BubbleService.start(c) }
                else overlay.launch(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
            }
            Toggle(Icons.Rounded.Fingerprint, "قفل المكتبة بالبصمة", "لا تُفتح المكتبة إلا ببصمتك", Prefs.lock) { on ->
                if (on) { a.unlocked = false; Prefs.saveLock(true); a.unlock { } } else a.unlock { Prefs.saveLock(false) }
            }
            HideVideosRow()
            Nav(Icons.Rounded.Forum, "حالات واتساب", "احفظ الحالات التي شاهدتها في المعرض") { a.page = "statuses" }
            Nav(Icons.Rounded.AccountCircle, "حسابات المواقع", "تسجيل الدخول لتحميل المحتوى الخاص في إنستقرام وفيسبوك وغيرها") { a.page = "accounts" }
            SectionTitle("محرك التحميل")
            Card(pad = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, null, tint = Royal); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("yt-dlp", fontWeight = FontWeight.Bold)
                        Text("الإصدار $ver", color = Muted, fontSize = 13.sp)
                    }
                    if (updating) CircularProgressIndicator(Modifier.size(22.dp), color = Royal, strokeWidth = 2.5.dp)
                }
                Spacer(Modifier.height(8.dp))
                Text("تغيّر المواقع أنظمتها باستمرار. إذا توقف موقع عن التحميل، فحدّث المحرك.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                BigButton("تحديث المحرك", Icons.Rounded.SystemUpdate, Modifier.fillMaxWidth(), primary = false, enabled = !updating) {
                    updating = true
                    scope.launch {
                        val r = runCatching { withContext(Dispatchers.IO) { Engine.update(c) } }
                        ver = withContext(Dispatchers.IO) { Engine.version(c) }; updating = false
                        Toast.makeText(c, r.fold({ when { it.contains("ALREADY") -> "المحرك محدَّث بالفعل"; it.contains("PENDING") -> "نزل التحديث، وسيُركَّب بعد انتهاء التحميل الجاري"; else -> "تم تحديث المحرك" } }, { e -> e.message?.takeIf { m -> m.contains("تحميل جارٍ") } ?: "تعذّر التحديث، تأكد من الاتصال بالإنترنت" }), Toast.LENGTH_LONG).show()
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("جالب ${BuildConfigVersion.name} · تطوير: م. عماد بكار", color = Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("حمّل للاستخدام الشخصي واحترم حقوق أصحاب المحتوى", color = Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable fun Header(t: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "رجوع", Ink, back)
        Text(t, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable private fun Toggle(i: ImageVector, t: String, sub: String, v: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).press { set(!v) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(i, null, tint = Royal); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Medium); Text(sub, color = Muted, fontSize = 12.sp, lineHeight = 17.sp) }
        Spacer(Modifier.width(8.dp)); Switch(v, set, colors = switchColors())
    }
}

@Composable private fun Nav(i: ImageVector, t: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).press(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(i, null, tint = Royal); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Medium); Text(sub, color = Muted, fontSize = 12.sp, lineHeight = 17.sp) }
        Icon(Icons.Rounded.ChevronLeft, null, tint = Muted)
    }
}

// ———————————————————— حسابات المواقع ————————————————————

data class Site(val key: String, val login: String, val hosts: List<String>, val domain: String, val auth: String? = null, val home: String? = null)
val sitesList = listOf(
    Site("instagram", "https://www.instagram.com/accounts/login/", listOf("https://www.instagram.com", "https://i.instagram.com"), ".instagram.com", auth = "sessionid", home = "https://www.instagram.com/"),
    Site("facebook", "https://m.facebook.com/login/", listOf("https://www.facebook.com", "https://m.facebook.com"), ".facebook.com"),
    Site("tiktok", "https://www.tiktok.com/login", listOf("https://www.tiktok.com"), ".tiktok.com"),
    Site("x", "https://x.com/i/flow/login", listOf("https://x.com"), ".x.com"),
    Site("snapchat", "https://accounts.snapchat.com/accounts/v2/login", listOf("https://www.snapchat.com", "https://accounts.snapchat.com"), ".snapchat.com"),
)

object Cookies {
    private fun dir(c: Context) = File(c.filesDir, "cookies").apply { mkdirs() }
    fun has(c: Context, k: String) = File(dir(c), "$k.txt").length() > 10
    fun save(c: Context, k: String, lines: List<String>) { File(dir(c), "$k.txt").writeText(lines.joinToString("\n")); sync(c); Engine.forget() }
    fun remove(c: Context, k: String) { File(dir(c), "$k.txt").delete(); sync(c); Engine.forget() }
    /** يبني ملف المحرك من حسابات المواقع (المصدر الثابت). */
    fun sync(c: Context) {
        val all = dir(c).listFiles()?.filter { it.extension == "txt" }?.joinToString("\n") { it.readText() } ?: ""
        Engine.cookieFile(c).writeText("# Netscape HTTP Cookie File\n$all\n")
    }
    /** ينسخ دخول الموقع من متصفح جالب. يرجع false لو الدخول ما كملش (إنستقرام: ما فيش sessionid). */
    fun capture(c: Context, s: Site): Boolean {
        val cm = CookieManager.getInstance(); cm.flush()
        val exp = System.currentTimeMillis() / 1000 + 365L * 86400
        val pairs = s.hosts.flatMap { h -> (cm.getCookie(h) ?: "").split(";").mapNotNull { kv ->
            val p = kv.trim().split("=", limit = 2); if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) p[0] to p[1] else null } }.distinctBy { it.first }
        if (pairs.isEmpty() || (s.auth != null && pairs.none { it.first == s.auth })) return false
        save(c, s.key, pairs.map { (k, v) -> "${s.domain}\tTRUE\t/\tTRUE\t$exp\t$k\t$v" }); return true
    }
    fun loggedIn(s: Site) = s.auth != null && (CookieManager.getInstance().getCookie(s.hosts.first()) ?: "").split(";").any { kv ->
        val p = kv.trim().split("=", limit = 2); p.size == 2 && p[0] == s.auth && p[1].isNotBlank() }
}

/** للاختبار: حالة صفحة الدخول (تحميل، بانت، نسبة، فشل). */
object LoginProbe { @Volatile var loading = false; @Volatile var visible = false; @Volatile var progress = 0; @Volatile var failed: String? = null; @Volatile var kb = 0L; @Volatile var js = ""; @Volatile var open: ((String) -> Unit)? = null }

/** كم عنصر تضغطه باين فعلاً في الصفحة | كم عنصر في الكل | طول النص | خانات كتابة باينة | الرابط | أسماء أزرار (للاختبار). */
private const val READY_JS = "(function(){var a=document.querySelectorAll('input,button,a[href],[role=button]'),v=0;" +
    "for(var i=0;i<a.length;i++){var e=a[i],r=e.getBoundingClientRect(),st=getComputedStyle(e);" +
    "if(r.width>8&&r.height>8&&r.bottom>0&&r.top<innerHeight&&st.visibility!='hidden'&&st.display!='none'&&st.opacity!='0')v++}" +
    "var n=0,q=document.querySelectorAll('input');for(var k=0;k<q.length;k++){var f=q[k],g=f.getBoundingClientRect();if(g.width>8&&g.height>8&&/text|email|password|tel/.test(f.type||'text'))n++}" +
    "var b=[];for(var j=0;j<a.length&&b.length<10;j++){var t=(a[j].innerText||a[j].getAttribute('aria-label')||'').trim();if(t)b.push(t.slice(0,18))}" +
    "return v+'|'+a.length+'|'+(document.body?document.body.innerText.trim().length:0)+'|'+n+'|'+location.href.split('?')[0]+'|'+b.join(',')})()"

/**
 * صفحة دخول الموقع داخل جالب. البيانات فوق، والأزرار تحت قريبة من الصبع. ترجع وحدها أول ما الدخول يكمل.
 * صفحة إنستقرام ثقيلة (حوالي 10 ميقا جافاسكربت قبل ما تبان خانات الدخول): على نت 30 ك.ب في الثانية تقعد دقايق
 * على شعار أبيض (قسناها: 5 دقايق وما كملتش). لهذا: شاشة تحميل فيها كم نزل وسرعة النت، ولو طوّلت رسالة واضحة وزر إعادة،
 * و«دخلت» ما يشتغلش لين الصفحة فيها شي تضغطه فعلاً (مش أول رسم، لأن أول رسم هو الشعار الأبيض نفسه).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginPage(s: Site, why: String? = null, onDone: (Boolean) -> Unit) {
    val c = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var finished by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }   // ملاحظة فوق لو فتحنا الصفحة الرئيسية بدل صفحة الدخول
    var failed by remember { mutableStateOf<String?>(null) } // سبب عدم الفتح، بالعربي (نت، رفض، توقف المتصفح، طوّلت)
    var visible by remember { mutableStateOf(false) }        // الصفحة رسمت شي على الشاشة
    var progress by remember { mutableIntStateOf(0) }
    var started by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var gen by remember { mutableIntStateOf(0) }             // يزيد لما نعاودوا نبنوا المتصفح (لو توقف)
    var elapsed by remember { mutableIntStateOf(0) }
    val uid = android.os.Process.myUid()
    var rx0 by remember { mutableLongStateOf(android.net.TrafficStats.getUidRxBytes(uid)) }
    var kb by remember { mutableLongStateOf(0L) }                // كم نزل من بداية الفتح
    fun finish(ok: Boolean) { if (finished) return; finished = true
        if (ok) Toast.makeText(c, "تم الدخول إلى ${siteName(s.key)} ✓", Toast.LENGTH_SHORT).show(); onDone(ok) }
    fun retry(url: String? = null) { failed = null; visible = false; progress = 0; started = System.currentTimeMillis(); rx0 = android.net.TrafficStats.getUidRxBytes(uid); kb = 0; val w = web
        if (w == null) gen++ else w.loadUrl(url ?: w.url?.takeIf { it.startsWith("http") } ?: s.login) }
    LaunchedEffect(visible, failed, progress) { LoginProbe.visible = visible; LoginProbe.failed = failed; LoginProbe.progress = progress; LoginProbe.loading = !visible && failed == null; LoginProbe.kb = kb }
    // نتأكدوا من الدخول، ونعدّوا وقت التحميل، بس والصفحة مفتوحة (كل ثانية ونص)، وتوقف أول ما تتسكر: ما فيش شغل في الخلفية
    LaunchedEffect(s.key) {
        while (!finished) {
            kotlinx.coroutines.delay(1500)
            if (s.auth != null && Cookies.loggedIn(s) && Cookies.capture(c, s)) finish(true)
            elapsed = ((System.currentTimeMillis() - started) / 1000).toInt()
            if (!visible && failed == null) kb = ((android.net.TrafficStats.getUidRxBytes(uid) - rx0) / 1024).coerceAtLeast(0)
            if (failed == null) {
                // الصفحة جاهزة لما يكون فيها خانات أو أزرار حقيقية (الشعار الأبيض ما فيه شي)
                // نعدّوا بس اللي باين فعلاً على الشاشة (الشعار الأبيض فيه عناصر مخفية)
                web?.evaluateJavascript(READY_JS) { n -> val r = n?.trim('"') ?: ""; LoginProbe.js = r
                    if ((r.substringBefore("|").toIntOrNull() ?: 0) >= 3 && failed == null) visible = true
                    // إنستقرام كثير يفتح الرئيسية بدل صفحة الدخول (قسناها): نقولولك وين تضغط
                    val p = r.split("|"); if (visible && s.home != null && hint == null && (p.getOrNull(3)?.toIntOrNull() ?: 0) < 2 && p.getOrNull(4)?.contains("/accounts/login") == false) hint = "اضغط «Log in» في الأسفل وسجّل الدخول" }
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).clip(RoundedCornerShape(18.dp)).background(Frost).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(siteIcon(s.key), null, tint = siteColor(s.key)); Spacer(Modifier.width(10.dp))
                Text("سجّل الدخول إلى حسابك في ${siteName(s.key)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(why ?: "تكتب كلمة المرور في صفحة ${siteName(s.key)} نفسها. يحفظ جالب الدخول في جوالك فقط، ويعود تلقائيًا فور تسجيل دخولك.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            hint?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Royal, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        key(gen) {
        AndroidView({ WebView(it).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/[\\d.]+ "), "")
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onProgressChanged(v: WebView?, p: Int) { progress = p }
            }
            webViewClient = object : WebViewClient() {
                var fellBack = false
                override fun onPageStarted(v: WebView?, u: String?, f: Bitmap?) { if (failed == null) started = System.currentTimeMillis() }
                // ملاحظة: أول رسم (onPageCommitVisible) في إنستقرام هو الشعار الأبيض، فما نعتمدوش عليه
                override fun onPageFinished(v: WebView?, u: String?) {
                    if (Cookies.loggedIn(s) && Cookies.capture(c, s)) finish(true)
                }
                // روابط تفتح تطبيق إنستقرام (Open Instagram) تطلعك من جالب: نخلوك هني
                override fun shouldOverrideUrlLoading(v: WebView?, r: android.webkit.WebResourceRequest?): Boolean {
                    val sc = r?.url?.scheme ?: return false
                    if (sc == "http" || sc == "https") return false
                    Toast.makeText(c, "ابقَ هنا: اضغط Log in وسجّل الدخول من الصفحة", Toast.LENGTH_SHORT).show(); return true
                }
                override fun onReceivedHttpError(v: WebView?, r: android.webkit.WebResourceRequest?, e: android.webkit.WebResourceResponse?) {
                    if (r?.isForMainFrame != true) return
                    // صفحة الدخول المباشرة ممكن ترفض (429 كثرة طلبات): نفتحوا الصفحة الرئيسية، وفيها زر Log in يفتح نفس النموذج
                    if (!fellBack && s.home != null && (e?.statusCode ?: 0) >= 400) { fellBack = true; hint = "اضغط «Log in» في الأسفل وسجّل الدخول"; v?.post { v.loadUrl(s.home) } }
                    else if ((e?.statusCode ?: 0) >= 400) failed = if (e?.statusCode == 429) "busy" else "refused"
                }
                override fun onReceivedError(v: WebView?, r: android.webkit.WebResourceRequest?, e: android.webkit.WebResourceError?) {
                    if (r?.isForMainFrame == true) failed = "net"
                }
                // المتصفح وقف (ذاكرة الجوال): ما نطيحوش جالب، نبنوا متصفح جديد لما تضغط إعادة
                override fun onRenderProcessGone(v: WebView?, d: android.webkit.RenderProcessGoneDetail?): Boolean {
                    android.util.Log.w("jalib", "login webview renderer gone crash=${d?.didCrash()}")
                    runCatching { (v?.parent as? android.view.ViewGroup)?.removeView(v); v?.destroy() }
                    web = null; failed = "crash"; return true
                }
            }
            started = System.currentTimeMillis(); loadUrl(s.login); web = this; LoginProbe.open = { u -> post { loadUrl(u) } }
        } }, Modifier.fillMaxSize())
        }
            // التحميل باين (الصفحة الثقيلة على نت بطيء تقعد بيضا)
            if (!visible && failed == null) Column(Modifier.fillMaxSize().background(Snow).padding(24.dp).semantics { contentDescription = "جارٍ فتح صفحة الدخول" },
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Royal, strokeWidth = 3.dp); Spacer(Modifier.height(14.dp))
                Text("جارٍ فتح صفحة ${siteName(s.key)}…", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp)); Progress(progress / 100f, Modifier.fillMaxWidth(.7f)); Spacer(Modifier.height(6.dp))
                val speed = if (elapsed > 0) kb / elapsed else 0
                Text(if (kb > 0) "تم تنزيل ${if (kb >= 1024) "%.1f م.ب".format(kb / 1024f) else "$kb ك.ب"} · $speed ك.ب في الثانية" else "$progress%", color = Royal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (elapsed in 15 until 90) { Spacer(Modifier.height(10.dp))
                    Text("الإنترنت بطيء والصفحة كبيرة. انتظر حتى تكتمل.", color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                // طوّلت: نقولوا السبب بالأرقام، والتحميل يكمل (اللي نزل ما يضيعش)، وزر إعادة
                if (elapsed >= 90) { Spacer(Modifier.height(10.dp))
                    Text("الإنترنت ضعيف جدًا الآن ($speed ك.ب في الثانية). تحتاج صفحة ${siteName(s.key)} نحو 10 م.ب قبل أن تظهر، لذا قد تستغرق دقائق. انتظر حتى تكتمل، أو جرّب اتصالًا أقوى.",
                        color = Ink, fontSize = 13.sp, lineHeight = 19.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(12.dp)); BigButton("حاول مرة أخرى", Icons.Rounded.Refresh, Modifier.fillMaxWidth(.7f), primary = false) { retry() } }
            }
            failed?.let { why ->
                Column(Modifier.fillMaxSize().background(Snow).padding(24.dp).semantics { contentDescription = "تعذّر فتح صفحة الدخول" }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.WifiOff, null, tint = Muted, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(10.dp))
                    Text("تعذّر فتح ${siteName(s.key)}", fontWeight = FontWeight.Bold); Spacer(Modifier.height(4.dp))
                    Text(when (why) {
                        "busy" -> "${siteName(s.key)} يرفض مؤقتًا (طلبات كثيرة من الشبكة نفسها). حاول بعد قليل."
                        "crash" -> "توقف متصفح الصفحة (ذاكرة الجوال). اضغط «حاول مرة أخرى»."
                        "refused" -> "رفض ${siteName(s.key)} فتح الصفحة الآن. حاول بعد قليل."
                        else -> "لا يوجد اتصال بالإنترنت، أو انقطع. تحقق منه وحاول مجددًا."
                    }, color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(14.dp)); BigButton("حاول مرة أخرى", Icons.Rounded.Refresh, Modifier.fillMaxWidth(.7f), primary = false) { retry(s.home ?: s.login) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("إلغاء", Icons.Rounded.Close, Modifier.weight(1f), primary = false) { finish(false) }
            // لو الصفحة طلعت فاضية أو علقت
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).press { retry() }.semantics { contentDescription = "تحديث الصفحة" },
                contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Refresh, null, tint = Royal) }
            // «دخلت» ما يشتغلش لين الصفحة تبان (ما فيش شي تدخل فيه قبلها)
            val canDone = visible && failed == null
            BigButton("تم الدخول", Icons.Rounded.Check, Modifier.weight(1f).semantics { contentDescription = if (canDone) "زر تم الدخول" else "زر تم الدخول معطّل" }, enabled = canDone) {
                if (Cookies.capture(c, s)) finish(true) else Toast.makeText(c, "لم تسجّل الدخول إلى ${siteName(s.key)} بعد", Toast.LENGTH_SHORT).show()
            }
        }
    }
    DisposableEffect(Unit) { onDispose { web?.destroy(); LoginProbe.loading = false; LoginProbe.visible = false; LoginProbe.open = null } }
}

@Composable
fun AccountsScreen(a: MainActivity) {
    val c = LocalContext.current
    var open by remember { mutableStateOf<Site?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val s = open
    if (s != null) { LoginPage(s) { open = null; tick++ }; return }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header("حسابات المواقع") { a.page = "settings" }
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("المحتوى العام يُحمَّل دون تسجيل. سجّل دخولك هنا إذا أردت التحميل من حسابات خاصة أو إذا طلب الموقع تسجيل الدخول. بياناتك تبقى في جوالك.", color = Muted, fontSize = 13.sp)
            key(tick) {
                sitesList.forEach { st ->
                    val on = Cookies.has(c, st.key)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(siteIcon(st.key), null, tint = siteColor(st.key)); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(siteName(st.key), fontWeight = FontWeight.Medium)
                            Text(if (on) "مسجّل" else "غير مسجّل", color = if (on) Good else Muted, fontSize = 12.sp)
                        }
                        if (on) TextButton({ Cookies.remove(c, st.key); tick++ }) { Text("خروج", color = Danger) }
                        else TextButton({ open = st }) { Text("تسجيل الدخول", color = Royal, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

object BuildConfigVersion { val name: String get() = runCatching { App.ctx.packageManager.getPackageInfo(App.ctx.packageName, 0).versionName }.getOrNull() ?: "" }

/** خيار إخفاء فيديوهات جالب من المعرض: ينقلهم لمكان جالب الخاص، ويرجعهم لما يطفى. */
@Composable
private fun HideVideosRow() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var moving by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var ask by remember { mutableStateOf(false) }
    fun apply(hide: Boolean) {
        Prefs.saveHideVideos(hide); moving = 0 to 0
        scope.launch {
            val r = withContext(Dispatchers.IO) { Library.moveVideos(c, hide) { d, t -> moving = d to t } }
            moving = null
            val msg = when {
                r.ok == 0 && r.failed == 0 -> if (hide) "الفيديوهات القادمة لن تظهر في المعرض" else "الفيديوهات القادمة ستظهر في المعرض"
                r.failed == 0 -> if (hide) "أُخفي ${r.ok} فيديو من المعرض" else "أُعيد ${r.ok} فيديو إلى المعرض"
                else -> "تم ${r.ok}، وتعذّر ${r.failed} (ربما حُمّلت قبل إعادة تثبيت جالب). ستبقى في مكانها"
            }
            Toast.makeText(c, msg, Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).press(enabled = moving == null) { if (Prefs.hideVideos) apply(false) else ask = true }
        .semantics { contentDescription = "إخفاء فيديوهات جالب من المعرض" }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VisibilityOff, null, tint = Royal); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("إخفاء فيديوهات جالب من المعرض", fontWeight = FontWeight.Medium)
                Text("تُشاهَد وتُشارَك من مكتبة جالب فقط. الصوت والحالات لا تُخفى.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(8.dp))
            if (moving != null) CircularProgressIndicator(Modifier.size(22.dp), color = Royal, strokeWidth = 2.5.dp)
            else Switch(Prefs.hideVideos, { if (it) ask = true else apply(false) }, colors = switchColors())
        }
        moving?.let { (d, t) -> if (t > 0) { Spacer(Modifier.height(8.dp)); Progress(d.toFloat() / t); Text("جارٍ نقل $d من $t…", color = Royal, fontSize = 12.sp) } }
        if (Prefs.hideVideos && moving == null) {
            Spacer(Modifier.height(6.dp))
            Text("إذا حذفت جالب من الجوال، فستُحذف الفيديوهات المخفية معه. أوقف الخيار قبل ذلك لإعادتها إلى المعرض.", color = Danger, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, containerColor = Snow,
        title = { Text("هل نُخفي فيديوهات جالب من المعرض؟", fontWeight = FontWeight.Bold) },
        text = { Text("تنتقل الفيديوهات التي حمّلتها والقادمة إلى مكان جالب الخاص، وتُشاهَد من مكتبة جالب فقط. إذا حذفت جالب فستُحذف معه، لذا أوقف الخيار قبل حذفه. قد يستغرق المعرض دقيقة ليتحدّث.", lineHeight = 21.sp) },
        confirmButton = { TextButton({ ask = false; apply(true) }) { Text("أخفِها", color = Royal, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ ask = false }) { Text("إلغاء", color = Muted) } })
}

/** عرض صورة من المكتبة بالحجم الكامل. */
@Composable
private fun ImageViewer(r: Rec, onMusic: (Rec) -> Unit, back: () -> Unit) {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color(0xFF050A14)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.AutoMirrored.Rounded.ArrowBack, "رجوع", Snow, back)
            Text(r.title, color = Snow, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), fontWeight = FontWeight.Medium)
            IconBtn(Icons.Rounded.Share, "مشاركة", Snow) { share(c, r) }
        }
        AsyncImage(r.uri, r.title, Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "الصورة" }, contentScale = ContentScale.Fit)
        // منشور صورة عليه موسيقى: إنستغرام ما يعطيهاش بدون دخول، فالمستخدم يختار الصوت وجالب يركّبهم فيديو
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF13213A)).padding(12.dp)) {
                Text("منشور فيه موسيقى؟", color = Snow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("أضفها من رابط ريل أو من ملف صوت على جوالك", color = Color(0xFFAFC2E6), fontSize = 12.sp)
            }
            BigButton("إضافة موسيقى", Icons.Rounded.MusicNote, Modifier.fillMaxWidth()) { onMusic(r) }
        }
    }
}


/** فوق المكتبة: كم فيديو صيغته ممكن ما تترفعش، أو تقدّم الإصلاح ونتيجته. */
@Composable
fun FixBanner(bad: Int, st: Fix.St) {
    val text: Pair<String, String>? = when (st) {
        is Fix.St.Busy -> "جارٍ إصلاح ${if (st.total > 1) "${st.done + 1} من ${st.total}" else "الفيديو"}… ${(st.p * 100).toInt()}%" to "«${st.name}» يُحوَّل إلى H.264 بمرمّز الفيديو في الجوال. يبقى الأصلي حتى يكتمل التحويل."
        is Fix.St.Done -> (if (st.failed == 0 && st.ok > 0) "تم إصلاح ${st.ok} ✓" else if (st.msg == Fix.CANCELLED) "أُلغي الإصلاح" else if (st.ok + st.failed == 0) "لا يحتاج إصلاحًا" else "تعذّر إصلاح ${st.failed}") to
            (st.msg?.takeIf { it != Fix.CANCELLED } ?: if (st.ok > 0) "صار الفيديو بصيغة H.264 وصوت AAC، فيُرفع إلى تيك توك وغيره." else "")
        Fix.St.Idle -> if (bad > 0) "$bad ${if (bad == 1) "فيديو قد لا يقبله" else "فيديوهات قد لا يقبلها"} تيك توك" to
            "ضغطها ليس H.264 (مثل VP9 في ريلات إنستقرام الجديدة). يحوّلها جالب إلى H.264 بالدقة نفسها، بمرمّز الفيديو في الجوال." else null
    }
    text ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Frost)
        .border(1.dp, if (st is Fix.St.Idle) Warn else Royal, RoundedCornerShape(16.dp)).padding(12.dp).semantics { contentDescription = "بنر الإصلاح" }) {
        Text(text.first, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        if (text.second.isNotBlank()) { Spacer(Modifier.height(4.dp)); Text(text.second, color = Muted, fontSize = 12.sp, lineHeight = 18.sp) }
        if (st is Fix.St.Busy) { Spacer(Modifier.height(8.dp)); Progress(st.p) }
    }
}
