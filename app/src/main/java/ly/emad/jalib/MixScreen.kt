package ly.emad.jalib

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** «إضافة موسيقى إلى الصورة»: البنر فوق، والأزرار تحت قريبة من الإبهام. */
@Composable
fun MixScreen(a: MainActivity) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos = remember { mutableStateListOf<Rec>().apply { addAll(a.mixPhotos) } }
    var sound by remember { mutableStateOf<Mix.Sound?>(null) }
    var src by remember { mutableStateOf("link") }
    var url by remember { mutableStateOf("") }
    var start by remember { mutableIntStateOf(0) }
    var want by remember { mutableIntStateOf(30) }
    var err by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var pickPhotos by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val st = Mix.state
    LaunchedEffect(Mix.testUrl) { Mix.testUrl?.let { url = it; src = "link"; Mix.testUrl = null } }
    LaunchedEffect(Unit) { if (st is Mix.St.Done || st is Mix.St.Failed) Mix.state = Mix.St.Idle }
    val dims by produceState<Pair<Int, Int>?>(null, photos.firstOrNull()?.uri) {
        value = photos.firstOrNull()?.let { r -> withContext(Dispatchers.IO) { runCatching {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(Uri.parse(r.uri))!!.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            o.outWidth to o.outHeight }.getOrNull() } }
    }

    fun useSound(s: Mix.Sound?) {
        sound = s; err = null
        if (s != null) { start = 0; if (want > s.seconds) want = listOf(15, 30, 60, 90).firstOrNull { it >= s.seconds } ?: 90 }
    }
    fun readFile(u: Uri, name: String, title: String, site: String) {
        reading = true; err = null
        if (Mix.state is Mix.St.Failed || Mix.state is Mix.St.Done) Mix.state = Mix.St.Idle
        scope.launch {
            val s = withContext(Dispatchers.IO) { runCatching {
                val ext = name.substringAfterLast('.', "m4a").lowercase().take(5).ifBlank { "m4a" }
                val f = Mix.copyIn(c, u, "pick.$ext")
                val sec = Mix.seconds(f)
                if (sec <= 0) null else Mix.Sound(f, title, sec, site)
            }.getOrNull() }
            reading = false
            if (s == null) { sound = null; err = Mix.BAD_FILE } else useSound(s)
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { val n = displayName(c, u); readFile(u, n, n.substringBeforeLast('.'), "local") }
    }

    // الاستماع: يشغّل المقطع المختار بس، ويوقف وحده في آخره
    val player = remember { ExoPlayer.Builder(c).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(listening, sound, start, want) {
        val s = sound
        if (!listening || s == null) { player.stop(); return@LaunchedEffect }
        val dur = Mix.real(s.seconds, start, want)
        player.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(s.file)).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start * 1000L).setEndPositionMs((start + dur) * 1000L).build()).build())
        player.prepare(); player.play()
        delay(dur * 1000L + 300); listening = false
    }

    val dur = sound?.let { Mix.real(it.seconds, start, want) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header("إضافة موسيقى إلى الصورة") { a.page = null }
        Column(Modifier.padding(horizontal = 18.dp)) {
            // البنر: الصورة، الصوت، والفيديو اللي حيطلع
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Frost).border(1.5.dp, Royal, RoundedCornerShape(18.dp)).padding(10.dp)
                .semantics { contentDescription = "ملخص الفيديو" }, verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(photos.firstOrNull()?.uri, null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Ice), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val pics = if (photos.size == 1) "صورة واحدة" else "${photos.size} صور"
                    Text(pics + (dims?.let { " · \u2066${it.first}×${it.second}\u2069" } ?: ""), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(sound?.let { "الصوت: ${it.title} · ${clock(it.seconds)}" } ?: "لم يُختر صوت بعد", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (dur != null) Text("الفيديو: $dur ثانية" + if (dur < want) " (بطول الصوت)" else "", color = Good, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    when {
                        st is Mix.St.Failed -> Text(st.msg, color = Danger, fontSize = 12.sp, lineHeight = 16.sp)
                        err != null -> Text(err!!, color = Danger, fontSize = 12.sp, lineHeight = 16.sp)
                        st is Mix.St.Done -> Text(if (st.rec.audio) "حُفظ الصوت في ألبوم جالب" else "حُفظ الفيديو في ألبوم جالب", color = Royal, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("مصدر الصوت")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ice).padding(4.dp)) {
                listOf("link" to "من رابط", "lib" to "من مكتبة جالب", "phone" to "من الجوال").forEach { (k, t) ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (src == k) Royal else Ice).press { src = k; err = null; if (Mix.state is Mix.St.Failed) Mix.state = Mix.St.Idle }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center) { Text(t, color = if (src == k) Snow else Royal, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1) }
                }
            }
            when (src) {
                "link" -> {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Snow).border(1.dp, if (url.isNotBlank()) Royal.copy(alpha = .5f) else Line, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp).height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Link, null, tint = Royal, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (url.isEmpty()) Text("رابط ريل أو فيديو فيه الأغنية", color = Muted, fontSize = 13.sp)
                            BasicTextField(url, { url = it.trim() }, singleLine = true, cursorBrush = SolidColor(Royal),
                                textStyle = TextStyle(fontFamily = Tajawal, fontSize = 14.sp, color = Ink, textDirection = TextDirection.Ltr),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "رابط الصوت" })
                        }
                    }
                    val fetching = st is Mix.St.Fetching
                    BigButton(if (fetching) "جارٍ جلب الصوت…" else "جلب الصوت", Icons.Rounded.CloudDownload, Modifier.fillMaxWidth(), primary = false,
                        enabled = url.startsWith("http") && !Mix.busy) {
                        err = null; Mix.fetch(c, url) { s -> if (s != null) useSound(s) }
                    }
                    if (fetching) Progress(0f, indeterminate = true)
                }
                "lib" -> {
                    val list = Library.items.filter { !it.image }
                    if (list.isEmpty()) Text("لا يوجد صوت أو فيديو في مكتبة جالب بعد.", color = Muted, fontSize = 13.sp)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 170.dp).semantics { contentDescription = "أصوات المكتبة" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.id }) { r ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)).press(!reading) { readFile(Uri.parse(r.uri), r.name, r.title, r.site) }
                                .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (r.audio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, null, tint = Royal, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                                Text(r.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                if (r.duration > 0) Text(clock(r.duration), color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                else -> BigButton("اختيار ملف صوت أو فيديو", Icons.Rounded.AudioFile, Modifier.fillMaxWidth(), primary = false, enabled = !reading) {
                    pickFile.launch(arrayOf("audio/*", "video/*"))
                }
            }
            if (reading) Progress(0f, indeterminate = true)
            sound?.let { s ->
                Text("يبدأ المقطع من ${clock(start)}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                val max = (s.seconds - 1).coerceAtLeast(0)
                Slider(start.toFloat(), { start = it.toInt().coerceIn(0, max) }, Modifier.semantics { contentDescription = "بداية المقطع" }, valueRange = 0f..max.coerceAtLeast(1).toFloat(),
                    enabled = max > 0, colors = SliderDefaults.colors(thumbColor = Royal, activeTrackColor = Royal, inactiveTrackColor = Ice))
                Text("المدة", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60, 90).forEach { d -> Chip("$d ث", want == d) { want = d } }
                }
            }
            // منشور فيه عدة صور: تتضاف من المكتبة وتنعرض بالتساوي
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Frost).border(1.dp, Line, RoundedCornerShape(16.dp)).press { pickPhotos = true }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("منشور فيه عدة صور؟", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("أضف صورًا أخرى من مكتبة جالب، فتُعرض بالتساوي", color = Muted, fontSize = 12.sp)
                }
                Icon(Icons.Rounded.AddPhotoAlternate, "إضافة صور", tint = Royal)
            }
        }
        // الأزرار تحت
        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st is Mix.St.Making) {
                Progress(st.p)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (st.audioOnly) "جارٍ حفظ الصوت… ${(st.p * 100).toInt()}%" else "جارٍ إنشاء الفيديو… ${(st.p * 100).toInt()}%", color = Royal, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton({ Mix.cancel() }) { Text("إلغاء", color = Danger, fontWeight = FontWeight.Bold) }
                }
            }
            val s = sound
            BigButton("إنشاء الفيديو", Icons.Rounded.MovieCreation, Modifier.fillMaxWidth(), enabled = s != null && photos.isNotEmpty() && !Mix.busy) {
                listening = false; Mix.start(c, photos.toList(), s!!, start, want, false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (listening) "إيقاف" else "استماع", if (listening) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, Modifier.weight(1f), primary = false, enabled = s != null) { listening = !listening }
                BigButton("الصوت فقط", Icons.Rounded.MusicNote, Modifier.weight(1f), primary = false, enabled = s != null && !Mix.busy) {
                    listening = false; Mix.start(c, photos.toList(), s!!, start, want, true)
                }
            }
        }
    }
    if (pickPhotos) {
        val imgs = Library.items.filter { it.image }
        AlertDialog(onDismissRequest = { pickPhotos = false }, containerColor = Snow,
            title = { Text("صور المنشور", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(imgs, key = { it.id }) { r ->
                        val on = photos.any { it.id == r.id }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, if (on) Royal else Line, RoundedCornerShape(12.dp))
                            .press { if (on) { if (photos.size > 1) photos.removeAll { it.id == r.id } } else photos.add(r) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(r.uri, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(10.dp))
                            Text(r.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                            if (on) Icon(Icons.Rounded.CheckCircle, "مختارة", tint = Royal)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ pickPhotos = false }) { Text("تم", color = Royal, fontWeight = FontWeight.Bold) } })
    }
}
