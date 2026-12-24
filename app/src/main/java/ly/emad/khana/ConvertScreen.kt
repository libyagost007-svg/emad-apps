package ly.emad.khana

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * التحويل الجاري أو آخر نتيجة. يعيش في Nav.scope لا في الشاشة: تدوير الهاتف أو إعادة إنشاء النافذة لا توقفه،
 * ولو خرج المستخدم من الشاشة (ملف وصل من تطبيق آخر) يرجع إليه من بطاقة في الصفحة الأولى.
 */
object Converter {
    var from by mutableStateOf(Kind.IMAGE)
    var to by mutableStateOf(Kind.DOCX)
    var run by mutableStateOf<Run?>(null)
    /** صور مختارة تنتظر الترتيب. */
    var chosen by mutableStateOf<List<Uri>>(emptyList())

    class Run(val from: Kind, val to: Kind, val count: Int) {
        var name by mutableStateOf("")
        var step by mutableStateOf(Convert.Step(ToWord.Stage.OPEN, 0, 0))
        /** سؤال جيمناي، ونسخة صغيرة من صورة الصفحة (الأصلية قد يغلقها المحوّل بعد الجواب). */
        var ask by mutableStateOf<Pair<ToWord.Ask, ImageBitmap>?>(null)
        /** null: لا سؤال. false: كلمة المرور أول مرة. true: الكلمة السابقة غير صحيحة. */
        var lock by mutableStateOf<Boolean?>(null)
        var error by mutableStateOf<String?>(null)
        var out by mutableStateOf<Convert.Out?>(null)
        internal var ai: CompletableDeferred<Boolean>? = null
        internal var pass: CompletableDeferred<String?>? = null
        internal var job: Job? = null
        val busy get() = out == null && error == null
        val waiting get() = ask != null || lock != null
    }

    /** زوج الصيغتين دائمًا صالح: اختيار الصيغة نفسها في الطرفين يبدّلهما. */
    fun pickFrom(k: Kind) { if (k == to) to = from; from = k }
    fun pickTo(k: Kind) { if (Convert.ok(from, k)) to = k }
    fun swap() { val f = from; from = to; to = f }

    fun start(c: Context, uris: List<Uri>, from: Kind = this.from, to: Kind = this.to, name: String? = null) {
        if (uris.isEmpty() || !Convert.ok(from, to)) return
        if (run?.busy == true) { // ضغطة ثانية، أو تحويل سابق لم يكتمل
            if (Nav.top !is Scr.Converting) { Nav.go(Scr.Converting); Nav.say("أكمل التحويل الجاري أو ألغه أولًا", true) }
            return
        }
        val app = c.applicationContext; val r = Run(from, to, uris.size); run = r; Nav.note = null
        if (Nav.top is Scr.Converting) Nav.replace(Scr.Converting) else Nav.go(Scr.Converting)
        r.job = Nav.scope.launch {
            try {
                r.name = name ?: withContext(Dispatchers.IO) { Convert.nameOf(app, uris[0]) }
                val o = Convert.run(app, uris, from, to, r.name, { wrong -> r.asking<String?>({ lock = wrong }, { lock = null }) { pass = it } },
                    { a -> val shot = small(a.sample); r.asking<Boolean>({ ask = a to shot }, { ask = null }) { ai = it } }) { r.step = it }
                r.out = o
                if (run === r) { if (Nav.top is Scr.Converting) Nav.replace(Scr.Converted) else Nav.say("اكتمل تحويل «${r.name}»") }
            } catch (e: Throwable) {
                if (r.job?.isCancelled == true) return@launch // أوقفه المستخدم
                if (e is ToWord.Bad.Cancelled) { if (run === r) drop("أُلغي التحويل"); return@launch }
                android.util.Log.w("khana", "convert ${r.from}→${r.to}", e)
                r.error = if (e is CancellationException) "تعذّر تحويل الملف. أعد المحاولة" else Convert.message(e)
            }
        }
    }

    /** يعرض السؤال وينتظر الجواب، ويخفيه في كل الأحوال. */
    private suspend fun <T> Run.asking(show: Run.() -> Unit, hide: Run.() -> Unit, keep: Run.(CompletableDeferred<T>) -> Unit): T {
        val d = CompletableDeferred<T>(); keep(d); show()
        try { return d.await() } finally { hide() }
    }

    private fun small(b: Bitmap): ImageBitmap {
        val k = 900f / max(b.width, b.height)
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, max(1, (b.width * k).toInt()), max(1, (b.height * k).toInt()), true) else b
        return (if (s === b) b.copy(Bitmap.Config.ARGB_8888, false) else s).asImageBitmap()
    }

    fun answerAi(yes: Boolean) { run?.ai?.complete(yes) }
    fun answerPassword(p: String?) { run?.pass?.complete(p) }

    fun cancel() { run?.job?.cancel(); drop("أُلغي التحويل") }
    private fun drop(say: String?) { run = null; if (Nav.top is Scr.Converting) Nav.back(); say?.let { Nav.say(it) } }

    /** خروج من شاشة الخطأ أو النتيجة. */
    fun close() { if (run?.busy != true) run = null; if (Nav.top is Scr.Converting || Nav.top is Scr.Converted) Nav.back() }
}

private fun kindIcon(k: Kind) = when (k) { Kind.IMAGE -> Icons.Rounded.Image; Kind.PDF -> Icons.Rounded.PictureAsPdf; Kind.DOCX -> Icons.Rounded.Article }
private fun pages(n: Int) = countWord(n, "صفحة واحدة", "صفحتان", "صفحات", "صفحة")
/** علامتا الاتجاه حول السهم: من دونهما ينقلب «PDF ← Word» لأن الكلمتين لاتينيتان. */
private fun pair(f: Kind, t: Kind) = "${kindName(f)} \u200F←\u200F ${kindName(t)}\u200F"
private val Bar = Color(0xFF0C111B)

// ===================== الصفحة الأولى =====================

/** بطاقة في الصفحة الأولى: تحويل جارٍ، أو نتيجة لم تُفتح بعد. */
@Composable fun ConvertCard() {
    val r = Converter.run ?: return
    val t = when { r.error != null -> "تعذّر تحويل الملف"; r.out != null -> "اكتمل التحويل"; r.waiting -> "التحويل ينتظر جوابك"; else -> "التحويل جارٍ" }
    Row(Modifier.fillMaxWidth().panel(18.dp, true).press(desc = "متابعة التحويل") { Nav.go(if (r.out != null) Scr.Converted else Scr.Converting) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SyncAlt, null, tint = Gold); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(r.name, color = Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronLeft, null, tint = Gold)
    }
}

// ===================== الاختيار =====================

private fun about(f: Kind, t: Kind) = when {
    f == Kind.IMAGE && t == Kind.DOCX -> "ملف Word نصه قابل للتعديل، بترتيب الصفحة وأقرب الخطوط إلى الأصل"
    f == Kind.PDF && t == Kind.DOCX -> "ملف Word نصه قابل للتعديل، بترتيب صفحات PDF"
    f == Kind.DOCX && t == Kind.PDF -> "ملف PDF نصه قابل للنسخ والبحث، بصفحات المستند نفسها"
    f == Kind.IMAGE -> "ملف PDF واحد، كل صورة في صفحة"
    else -> "صورة واضحة لكل صفحة، بصيغة PNG أو JPG"
}

@Composable fun ConvertScreen() {
    val c = LocalContext.current; val f = Converter.from; val t = Converter.to
    var picking by remember { mutableStateOf(false) }
    fun images(us: List<Uri>) {
        if (us.size > Convert.MAX_PICTURES) Nav.say("أول ${Convert.MAX_PICTURES} صورة فقط، وهو الحد الأقصى في المرة الواحدة", true)
        val l = us.take(Convert.MAX_PICTURES); if (l.size > 1) Converter.chosen = l else Converter.start(c, l, Kind.IMAGE)
    }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { us: List<Uri> -> picking = false; images(us) }
    val doc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? -> picking = false; if (u != null) Converter.start(c, listOf(u)) }
    val shot = remember { File(c.cacheDir, "cam").apply { mkdirs() }.let { File(it, "convert.jpg") } }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> picking = false; if (ok && shot.length() > 0) Converter.start(c, listOf(Uri.fromFile(shot)), Kind.IMAGE, name = "مستند مصوّر") }
    val scan = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        picking = false
        val us = if (r.resultCode == Activity.RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.map { it.imageUri } else null
        if (!us.isNullOrEmpty()) Converter.start(c, us, Kind.IMAGE, name = "مستند مصوّر")
    }
    fun open(go: () -> Unit) {
        if (picking) return; picking = true
        try { go() } catch (e: Exception) { picking = false; Nav.say("لا يوجد في هاتفك تطبيق لاختيار الملفات", true) }
    }
    fun camera() = open {
        val act = c as Activity
        val o = GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(false).setPageLimit(Convert.MAX_PICTURES)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        GmsDocumentScanning.getClient(o).getStartScanIntent(act)
            .addOnSuccessListener { s -> runCatching { scan.launch(IntentSenderRequest.Builder(s).build()) }.onFailure { picking = false } }
            .addOnFailureListener { // لا يوجد ماسح جوجل في الهاتف: الكاميرا العادية
                runCatching { shot.delete(); photo.launch(FileProvider.getUriForFile(c, "ly.emad.khana.files", shot)) }.onFailure { picking = false; Nav.say("تعذّر فتح الكاميرا", true) }
            }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { Nav.back() }; Spacer(Modifier.width(12.dp)); Title("تحويل الملفات")
            }
            Row(Modifier.fillMaxWidth().panel(18.dp, true).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(24.dp), tint = Gold); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text("النتيجة", color = Sub, fontSize = 12.sp, lineHeight = 16.sp)
                    Text(about(f, t), fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 22.sp)
                    Text(if (t == Kind.DOCX) "يجري التحويل داخل هاتفك. إذا وُجدت صفحات غير واضحة، نسألك قبل إرسالها إلى جيمناي" else "يجري التحويل داخل هاتفك، دون إنترنت", color = Sub, fontSize = 12.5.sp, lineHeight = 18.sp)
                }
            }
        }
        // المساحة الحرة للرسم التوضيحي، ويختفي في الشاشات القصيرة
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (maxHeight > 150.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                PaperTile(f, false); Icon(Icons.Rounded.ArrowBack, null, Modifier.padding(horizontal = 18.dp).size(34.dp), tint = Gold); PaperTile(t, true)
            }
        }
        Column(Modifier.fillMaxWidth().background(Bar).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Kinds("من", f, { true }) { Converter.pickFrom(it) }
            Row(Modifier.fillMaxWidth(), Arrangement.Center) { RoundIcon(Icons.Rounded.SwapVert, "تبديل الصيغتين") { Converter.swap() } }
            Kinds("إلى", t, { Convert.ok(f, it) }) { Converter.pickTo(it) }
            Spacer(Modifier.height(2.dp))
            // زر الكاميرا بجانب الاختيار لا فوقه، فلا تتحرك الأزرار عند تبديل الصيغة
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                if (f == Kind.IMAGE) GhostButton("تصوير", Modifier.weight(1f), Icons.Rounded.PhotoCamera, height = 58.dp) { camera() }
                GoldButton(if (f == Kind.IMAGE) "اختيار الصور" else "اختيار الملف", Modifier.weight(1.6f), Icons.Rounded.FolderOpen, height = 58.dp) {
                    open { when (f) { Kind.IMAGE -> image.launch("image/*"); Kind.PDF -> doc.launch(arrayOf("application/pdf")); Kind.DOCX -> doc.launch(arrayOf(Store.mimeDocx, "application/msword")) } }
                }
            }
        }
    }
    OrderSheet(Converter.chosen, { Converter.chosen = it }) { val l = Converter.chosen; Converter.chosen = emptyList(); Converter.start(c, l, Kind.IMAGE) }
}

/** ورقة مرسومة بشعار الصيغة. */
@Composable private fun PaperTile(k: Kind, gold: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(92.dp).height(120.dp).clip(RoundedCornerShape(10.dp)).background(PaperC).then(if (gold) Modifier.border(2.dp, GoldBrush, RoundedCornerShape(10.dp)) else Modifier), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in listOf(0, 1, 7, 8)) { val y = size.height * (.12f + i * .095f); drawLine(Color(0xFFCFC9BC), Offset(size.width * (if (i % 2 == 1) .4f else .14f), y), Offset(size.width * .86f, y), 5f) }
            }
            Icon(kindIcon(k), null, Modifier.size(42.dp), tint = when (k) { Kind.IMAGE -> GoldDeep; Kind.PDF -> Color(0xFFB3392F); Kind.DOCX -> Color(0xFF2B579A) })
        }
        Text(kindName(k), Modifier.padding(top = 6.dp), color = if (gold) GoldLight else Sub, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable private fun Kinds(label: String, sel: Kind, ok: (Kind) -> Boolean, pick: (Kind) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(label, Modifier.width(34.dp), color = Sub, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        listOf(Kind.IMAGE, Kind.PDF, Kind.DOCX).forEach { k ->
            val on = k == sel; val en = ok(k); val col = if (on) Night else if (en) Ivory else Mute.copy(alpha = .5f)
            Row(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(if (on) GoldBrush else SolidColor(if (en) Card2 else Color.Transparent))
                .border(1.dp, if (on) Color.Transparent else Edge, RoundedCornerShape(16.dp)).press(en, "$label ${kindName(k)}") { pick(k) }, Arrangement.Center, Alignment.CenterVertically) {
                Icon(kindIcon(k), null, Modifier.size(20.dp), tint = if (on) Night else if (en) Gold else col); Spacer(Modifier.width(6.dp))
                Text(kindName(k), color = col, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

/** أكثر من صورة: ترتيب الصفحات قبل البدء. لمس الصورة ينقلها إلى الآخر، والعلامة تحذفها. */
@Composable private fun OrderSheet(list: List<Uri>, set: (List<Uri>) -> Unit, go: () -> Unit) {
    val c = LocalContext.current
    var keep by remember { mutableStateOf(list) }; if (list.isNotEmpty()) keep = list
    val thumbs = remember { mutableStateMapOf<Uri, ImageBitmap>() }
    LaunchedEffect(list) {
        if (list.isEmpty()) thumbs.clear()
        for (u in list) if (thumbs[u] == null) withContext(Dispatchers.IO) { runCatching { c.contentResolver.loadThumbnail(u, Size(260, 340), null).asImageBitmap() }.getOrNull() }?.let { thumbs[u] = it }
    }
    BackHandler(list.isNotEmpty()) { set(emptyList()) }
    Sheet(list.isNotEmpty(), { set(emptyList()) }) {
        Text("ترتيب الصفحات", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("المس صورة لنقلها إلى آخر الترتيب", color = Sub, fontSize = 14.sp)
        Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            keep.withIndex().chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    row.forEach { (i, u) ->
                        Box(Modifier.weight(1f).aspectRatio(.75f).clip(RoundedCornerShape(10.dp)).background(PaperC).press(desc = "الصفحة ${i + 1}") { set(keep - u + u) }) {
                            thumbs[u]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Icon(Icons.Rounded.Image, null, Modifier.align(Alignment.Center), tint = Mute)
                            Box(Modifier.padding(5.dp).size(24.dp).clip(CircleShape).background(Gold), Alignment.Center) { Text("${i + 1}", color = Night, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                            if (keep.size > 1) Icon(Icons.Rounded.Close, null, Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape).background(Color(0xCC0A0E16)).press(desc = "حذف الصفحة ${i + 1}") { set(keep - u) }.padding(4.dp), tint = Ivory)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        GoldButton("بدء التحويل · ${pages(keep.size)}", Modifier.fillMaxWidth(), Icons.Rounded.Check, onClick = go)
        GhostButton("إلغاء", Modifier.fillMaxWidth()) { set(emptyList()) }
    }
}

// ===================== التقدّم =====================

private fun stageName(s: ToWord.Stage) = when (s) { ToWord.Stage.OPEN -> "فتح"; ToWord.Stage.READ -> "قراءة"; ToWord.Stage.AI -> "جيمناي"; ToWord.Stage.WRITE -> "كتابة" }
private fun stageText(s: ToWord.Stage) = when (s) {
    ToWord.Stage.OPEN -> "يجري فتح الملف…"; ToWord.Stage.READ -> "تجري قراءة النص والتنسيق…"; ToWord.Stage.AI -> "يقرأ جيمناي الصفحات غير الواضحة…"; ToWord.Stage.WRITE -> "تجري كتابة الملف الجديد…"
}

@Composable fun ConvertingScreen() {
    // نتمسك بالتحويل نفسه: عند الإلغاء يصير run فارغًا والشاشة ما زالت تختفي
    val held = remember { arrayOfNulls<Converter.Run>(1) }; Converter.run?.let { held[0] = it }
    val r = held[0] ?: run { LaunchedEffect(Unit) { if (Nav.top is Scr.Converting) Nav.back() }; return }
    val c = LocalContext.current; val v = LocalView.current
    var leaving by remember { mutableStateOf(false) }; var key by remember { mutableStateOf(false) }
    // انتهى والشاشة لم تكن معروضة
    LaunchedEffect(r.out) { if (r.out != null && Nav.top is Scr.Converting) Nav.replace(Scr.Converted) }
    // الشاشة مضاءة أثناء العمل فقط، لا أثناء انتظار الجواب
    val awake = r.busy && !r.waiting
    DisposableEffect(awake) { v.keepScreenOn = awake; onDispose { v.keepScreenOn = false } }
    val err = r.error
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().panel(18.dp, true).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon(r.from), null, Modifier.size(28.dp), tint = Gold); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name.ifEmpty { "لحظة…" }, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(pair(r.from, r.to) + if (r.count > 1) " · ${countWord(r.count, "صورة واحدة", "صورتان", "صور", "صورة")}" else "", color = Sub, fontSize = 13.sp)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Paper(err == null)
            Spacer(Modifier.height(26.dp))
            if (err != null) {
                Text("تعذّر التحويل", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Alarm)
                Text(err, Modifier.padding(top = 6.dp), color = Ivory, fontSize = 16.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
            } else {
                val s = r.step
                Text(stageText(s.stage), fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
                Text(when { s.n <= 0 -> "قد يستغرق ذلك لحظات"; s.percent -> "اكتمل ${s.i.coerceIn(0, 100)}%"; else -> "الصفحة ${s.i.coerceIn(1, s.n)} من ${s.n}" }, color = GoldLight, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                // النسبة ضمن المرحلة الحالية
                val p by animateFloatAsState(if (s.n <= 0) 0f else (s.i.toFloat() / s.n).coerceIn(0f, 1f), tween(300), label = "p")
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Card2).then(if (s.n <= 0) Modifier.shimmer() else Modifier)) { Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(CircleShape).background(GoldBrush)) }
                Spacer(Modifier.height(16.dp))
                val all = if (r.to == Kind.DOCX) ToWord.Stage.entries else listOf(ToWord.Stage.OPEN, ToWord.Stage.WRITE)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    all.forEach { st -> Pill(stageName(st), when { st == s.stage -> Gold; st.ordinal < s.stage.ordinal && st != ToWord.Stage.AI -> Green; else -> Mute }) }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Bar).navigationBarsPadding().padding(16.dp)) {
            if (err != null) GoldButton("اختيار ملف آخر", Modifier.fillMaxWidth(), Icons.Rounded.FolderOpen) { Converter.close() }
            else GhostButton("إلغاء", Modifier.fillMaxWidth(), Icons.Rounded.Close, height = 56.dp) { Converter.cancel() }
        }
    }
    BackHandler { when { key -> key = false; leaving -> leaving = false; r.busy -> leaving = true; else -> Converter.close() } }
    AskSheet(if (key || leaving) null else r.ask, ApiKeyState(c, key)) { key = true }
    LockSheet(if (leaving) null else r.lock)
    KeySheet(key, true) { key = false }
    Sheet(leaving && r.busy, { leaving = false }) {
        Text("إيقاف التحويل؟", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("لم يكتمل الملف بعد، ولن يُحفظ منه شيء", color = Sub, fontSize = 14.sp)
        GhostButton("إيقاف التحويل", Modifier.fillMaxWidth(), color = Alarm) { leaving = false; Converter.cancel() }
        GoldButton("متابعة التحويل", Modifier.fillMaxWidth()) { leaving = false }
    }
}

@Composable private fun ApiKeyState(c: Context, key: Boolean): Boolean = remember(key) { ApiKey.has(c) }

/** ورقة يمسحها خط ذهبي ما دام العمل جاريًا. */
@Composable private fun Paper(on: Boolean) {
    val t = rememberInfiniteTransition(label = "scan"); val y by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    Box(Modifier.width(170.dp).height(226.dp).clip(RoundedCornerShape(10.dp)).background(PaperC)) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0 until 9) { val yy = size.height * (.14f + i * .09f); drawLine(Color(0xFF9A958C), Offset(size.width * (if (i % 3 == 0) .45f else .12f), yy), Offset(size.width * .88f, yy), 5f) }
            if (on) {
                val yy = size.height * y
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Gold.copy(alpha = .35f)), startY = yy - 70f, endY = yy), Offset(0f, yy - 70f), androidx.compose.ui.geometry.Size(size.width, 70f))
                drawLine(Gold, Offset(0f, yy), Offset(size.width, yy), 5f)
            }
        }
    }
}

/** قبل أي إرسال إلى جيمناي: الصورة نفسها، والصفحات، والسبب، وإلى أين تذهب. لا يُحفظ الجواب. */
@Composable private fun AskSheet(q: Pair<ToWord.Ask, ImageBitmap>?, hasKey: Boolean, enterKey: () -> Unit) {
    var keep by remember { mutableStateOf(q) }; if (q != null) keep = q
    Sheet(q != null, {}) { // لا تُغلق بلمسة خارجها: الجواب بأحد الزرين
        val (a, img) = keep ?: return@Sheet
        val n = a.pages.size
        Text(if (a.total <= 1) "الصورة غير واضحة" else if (n == 1) "صفحة غير واضحة" else "صفحات غير واضحة", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            Image(img, "صورة الصفحة ${a.pages.firstOrNull() ?: 1}", Modifier.width(118.dp).height(158.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF070A10)), contentScale = ContentScale.Fit)
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                if (a.total > 1) Text((if (n == 1) "الصفحة: " else "الصفحات: ") + a.pages.take(8).joinToString("، ") + (if (n > 8) " و${n - 8} غيرها" else "") + " من ${a.total}", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("السبب: ${a.why}", fontSize = 15.sp, lineHeight = 22.sp)
                Text("قد يقرؤها جيمناي قراءة أدق", color = Sub, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1F1A10)).border(1.dp, Gold.copy(alpha = .6f), RoundedCornerShape(16.dp)).padding(13.dp), Arrangement.spacedBy(4.dp)) {
            Text(if (n > 1) "تُرسل صور هذه الصفحات كاملة إلى جوجل" else "تُرسل صورة الصفحة كاملة إلى جوجل", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            Text("بمفتاحك الخاص. في الخطة المجانية قد تستخدمها جوجل لتحسين منتجاتها. لا ترسل ورقة فيها بيانات سرية.", color = Sub, fontSize = 13.sp, lineHeight = 19.sp)
            if (!hasKey) Text("لا يوجد مفتاح جيمناي محفوظ في الهاتف", color = Amber, fontSize = 13.sp)
        }
        GhostButton("المتابعة على الهاتف", Modifier.fillMaxWidth(), Icons.Rounded.Lock) { Converter.answerAi(false) }
        if (hasKey) GoldButton("إرسال إلى جيمناي", Modifier.fillMaxWidth(), Icons.Rounded.AutoAwesome) { Converter.answerAi(true) }
        else GoldButton("إدخال مفتاح جيمناي", Modifier.fillMaxWidth(), Icons.Rounded.VpnKey, onClick = enterKey)
        Text("نسألك في كل مرة، ولا يُحفظ جوابك", Modifier.fillMaxWidth(), color = Mute, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/** كلمة مرور PDF: مخفية، ولا تُحفظ في أي مكان. */
@Composable private fun LockSheet(q: Boolean?) {
    var wrong by remember { mutableStateOf(false) }; if (q != null) wrong = q
    var v by remember(q == null) { mutableStateOf("") }; var show by remember(q == null) { mutableStateOf(false) }
    // كلمة غير صحيحة: يُطلب غيرها والخانة فارغة
    LaunchedEffect(q) { v = "" }
    fun go() { if (v.isNotEmpty()) { val p = v; v = ""; Converter.answerPassword(p) } }
    Sheet(q != null, {}) {
        Text("الملف محمي بكلمة مرور", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("اكتب كلمة مرور ملف PDF لفتحه. لا نحفظها ولا نرسلها.", color = Sub, fontSize = 14.sp)
        OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), label = { Text("كلمة المرور", fontFamily = Tajawal) }, singleLine = true, isError = wrong && v.isEmpty(),
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, Modifier.clip(CircleShape).press(desc = if (show) "إخفاء كلمة المرور" else "إظهار كلمة المرور") { show = !show }.padding(8.dp), tint = Gold) },
            textStyle = TextStyle(fontFamily = Tajawal, fontSize = 18.sp, color = Ivory),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }), shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Edge, focusedLabelColor = Gold, unfocusedLabelColor = Sub, cursorColor = Gold, focusedContainerColor = Card2, unfocusedContainerColor = Card2, errorContainerColor = Card2))
        if (wrong) Text("كلمة المرور غير صحيحة. أعد كتابتها", color = Alarm, fontSize = 14.sp)
        GhostButton("إلغاء", Modifier.fillMaxWidth()) { Converter.answerPassword(null) }
        GoldButton("فتح الملف", Modifier.fillMaxWidth(), Icons.Rounded.LockOpen, v.isNotEmpty()) { go() }
    }
}

// ===================== النتيجة =====================

private class Fact(val icon: ImageVector, val color: Color, val text: String)

/** الأهم أولًا: ما يحتاج إلى مراجعة، ثم المعلومات. */
private fun facts(o: Convert.Out) = buildList {
    if (o.unsure > 0) add(Fact(Icons.Rounded.BorderColor, Amber, "كلمات غير مؤكدة: ${o.unsure} — مظللة بالأصفر"))
    if (o.unread > 0) add(Fact(Icons.Rounded.ErrorOutline, Amber, "كلمات لم تُقرأ: ${o.unread}. راجعها مع الأصل"))
    if (o.lost > 0) add(Fact(Icons.Rounded.BrokenImage, Amber, "صور ورسوم لم تظهر: ${o.lost}. مكانها فارغ في الملف"))
    o.note?.let { add(Fact(Icons.Rounded.Info, Amber, it)) }
    if (o.aiPages > 0) add(Fact(Icons.Rounded.AutoAwesome, Gold, "صفحات قرأها جيمناي: ${o.aiPages}"))
    o.fonts.forEach { (a, b) -> add(Fact(Icons.Rounded.TextFields, Blue, "الخط «$a» غير موجود، واستُبدل بـ «$b»")) }
    if (isEmpty()) add(Fact(Icons.Rounded.CheckCircle, Green, if (o.to == Kind.DOCX) "لا توجد كلمات غير مؤكدة" else "لا توجد ملاحظات على الملف"))
}

@Composable private fun FactRow(f: Fact, lines: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(f.icon, null, Modifier.size(17.dp), tint = f.color); Spacer(Modifier.width(8.dp)); Text(f.text, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable fun ConvertedScreen() {
    val r = remember { Converter.run }; val o = r?.out ?: run { LaunchedEffect(Unit) { if (Nav.top is Scr.Converted) Nav.back() }; return }
    val c = LocalContext.current
    // معًا: الأصل والناتج جنبًا إلى جنب، وهو أول ما يظهر إن وُجد أصل
    var view by remember { mutableStateOf(if (o.originals.isNotEmpty()) View.BOTH else View.NEW) }; var page by remember { mutableIntStateOf(0) }; var jpg by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }; var kept by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }; var more by remember { mutableStateOf(false) }
    val mime = Convert.mime(o.to, jpg); val fs = remember(o) { facts(o) }
    fun run(tag: String, f: suspend () -> Unit) {
        if (busy != null) return; busy = tag
        Nav.scope.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: ActivityNotFoundException) { Nav.say("لا يوجد في هاتفك تطبيق يفتح هذا الملف. احفظه ثم افتحه من جهاز آخر", true) } catch (e: Throwable) { Nav.say(if (tag == "open") "تعذّر فتح الملف" else Convert.message(e), true) } finally { busy = null } }
    }
    fun save(then: () -> Unit = {}) = run("save") {
        val l = Convert.deliver(o, jpg)
        withContext(Dispatchers.IO) { l.forEach { Store.download(it, mime); if (o.to == Kind.IMAGE) Store.gallery(it, mime) } }
        kept = true; then()
        Nav.say(if (o.to != Kind.IMAGE) "حُفظ ${kindName(o.to)} في التنزيلات، مجلد «خانة»" else "${countWord(l.size, "حُفظت صورة واحدة", "حُفظت صورتان", "صور محفوظة", "صورة محفوظة")} في التنزيلات والاستوديو، مجلد «خانة»")
    }
    fun leave() { if (kept) Converter.close() else leaving = true }
    BackHandler { when { more -> more = false; leaving -> leaving = false; else -> leave() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { leave() }; Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pair(o.from, o.to)} · ${pages(o.pages)}", color = Sub, fontSize = 13.sp)
                }
                Pill("اكتمل التحويل", Green)
            }
            Column(Modifier.fillMaxWidth().panel(18.dp, true).semantics { contentDescription = "ملخص التحويل" }.then(if (fs.size > 3) Modifier.press { more = true } else Modifier).padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(5.dp)) {
                fs.take(3).forEach { FactRow(it, 2) }
                if (fs.size > 3) Text("عرض الكل (${fs.size})", color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        val total = max(o.pages, max(o.originals.size, o.files.size)).coerceAtLeast(1)
        val zoom = remember(page) { Zoom() }
        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            if (view != View.NEW) Viewer(o, page, true, zoom, view == View.BOTH, Modifier.weight(1f).fillMaxHeight())
            if (view != View.OLD) Viewer(o, page, false, zoom, view == View.BOTH, Modifier.weight(1f).fillMaxHeight())
        }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).background(Bar).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (o.originals.isNotEmpty() || total > 1) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (o.originals.isNotEmpty()) Row(Modifier.weight(1.25f).height(44.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(4.dp)) {
                    listOf(View.BOTH to "معًا", View.OLD to "الأصل", View.NEW to "الناتج").forEach { (x, l) ->
                        val on = view == x
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (on) GoldBrush else SolidColor(Color.Transparent)).press(desc = l) { view = x }, Alignment.Center) { Text(l, color = if (on) Night else Sub, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    }
                }
                if (total > 1) Row(Modifier.weight(1f), Arrangement.Center, Alignment.CenterVertically) {
                    RoundIcon(Icons.Rounded.ChevronRight, "الصفحة السابقة", if (page > 0) Gold else Mute, 42.dp) { if (page > 0) page-- }
                    Text("${page + 1} من $total", Modifier.padding(horizontal = 9.dp).semantics { contentDescription = "الصفحة ${page + 1} من $total" }, color = Sub, fontSize = 14.sp)
                    RoundIcon(Icons.Rounded.ChevronLeft, "الصفحة التالية", if (page < total - 1) Gold else Mute, 42.dp) { if (page < total - 1) page++ }
                }
            }
            if (o.to == Kind.IMAGE) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("صيغة الصور", Modifier.weight(1f), color = Sub, fontSize = 14.sp); Choice("PNG", !jpg) { jpg = false }; Choice("JPG", jpg) { jpg = true }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                GhostButton("إرسال", Modifier.weight(1f), Icons.Rounded.Share, busy = busy == "send") { run("send") { val l = Convert.deliver(o, jpg); c.startActivity(Store.shareIntent(l, mime, o.name)); kept = true } }
                GhostButton("فتح", Modifier.weight(1f), Icons.Rounded.OpenInNew, busy = busy == "open") {
                    run("open") {
                        val l = Convert.deliver(o, jpg); val u = FileProvider.getUriForFile(c, "ly.emad.khana.files", l[page.coerceAtMost(l.size - 1)])
                        Convert.open(c, Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }
            }
            GoldButton("حفظ", Modifier.fillMaxWidth(), Icons.Rounded.Download, busy = busy == "save") { save() }
        }
    }
    Sheet(more, { more = false }) {
        Text("ملخص التحويل", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { fs.forEach { FactRow(it, 6) } }
        GhostButton("إغلاق", Modifier.fillMaxWidth()) { more = false }
    }
    Sheet(leaving, { leaving = false }) {
        Text("لم تحفظ الملف بعد", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("إذا خرجت الآن فستحتاج إلى تحويله من جديد", color = Sub, fontSize = 14.sp)
        GhostButton("الخروج دون حفظ", Modifier.fillMaxWidth(), color = Alarm) { leaving = false; Converter.close() }
        GoldButton("حفظ ثم خروج", Modifier.fillMaxWidth(), Icons.Rounded.Download) { leaving = false; save { Converter.close() } }
    }
}

private enum class View { BOTH, OLD, NEW }

/** تكبير مشترك بين الأصل والناتج حتى يُقارن المكان نفسه. */
private class Zoom { var z by mutableFloatStateOf(1f); var at by mutableStateOf(Offset.Zero) }

/** الصفحة الأصلية أو الناتجة، تُكبَّر بالأصابع، ولمستان ترجعانها. */
@Composable private fun Viewer(o: Convert.Out, page: Int, orig: Boolean, m: Zoom, label: Boolean, modifier: Modifier) {
    val c = LocalContext.current.applicationContext
    var made by remember(o) { mutableStateOf(if (o.to == Kind.DOCX) o.preview else o.files) }
    var bad by remember(o) { mutableStateOf(false) }
    // معاينة Word تُرسم من الملف الناتج نفسه، وتتوقف عند مغادرة الشاشة
    LaunchedEffect(o) {
        if (!orig && made == null) try { made = WordRender.toImages(c, o.files[0], File(o.work, "preview"), true).second.also { o.preview = it } } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("khana", "preview", e); bad = true }
    }
    val cache = remember(o) { LruCache<String, ImageBitmap>(5) }
    val k = "$orig$page"; var img by remember(k, made) { mutableStateOf(cache.get(k)) }; var none by remember(k, made) { mutableStateOf(false) }
    LaunchedEffect(k, made) {
        if (img != null || (!orig && made == null)) return@LaunchedEffect
        val b = withContext(Dispatchers.IO) { runCatching {
            if (!orig && o.to == Kind.PDF) Convert.preview(o.files[0], page, 1600) else (if (orig) o.originals else made!!).getOrNull(page)?.let { Store.decode(it, 1600) }
        }.getOrNull()?.asImageBitmap() }
        if (b != null) { cache.put(k, b); img = b } else none = true
    }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF070A10)).semantics { contentDescription = if (img == null) "المعاينة قيد التجهيز" else if (orig) "الصفحة الأصلية" else "الصفحة الناتجة" }
        .pointerInput(m) { detectTransformGestures { _, pan, zoom, _ -> m.z = (m.z * zoom).coerceIn(1f, 5f); val mx = size.width * (m.z - 1) / 2; val my = size.height * (m.z - 1) / 2; m.at = Offset((m.at.x + pan.x).coerceIn(-mx, mx), (m.at.y + pan.y).coerceIn(-my, my)) } }
        .pointerInput(m) { detectTapGestures(onDoubleTap = { if (m.z > 1f) { m.z = 1f; m.at = Offset.Zero } else m.z = 2.5f }) }, Alignment.Center) {
        val i = img
        when {
            i != null -> Image(i, null, Modifier.fillMaxSize().padding(8.dp).graphicsLayer { scaleX = m.z; scaleY = m.z; translationX = m.at.x; translationY = m.at.y }, contentScale = ContentScale.Fit)
            bad && !orig -> Text("تعذّرت معاينة الملف، ويمكنك حفظه أو فتحه", Modifier.padding(24.dp), color = Sub, textAlign = TextAlign.Center)
            none -> Text(if (orig) "لا توجد في الأصل صفحة بهذا الرقم" else "لا توجد في الناتج صفحة بهذا الرقم", Modifier.padding(24.dp), color = Sub, textAlign = TextAlign.Center)
            else -> Text("يجري تجهيز المعاينة…", Modifier.padding(12.dp), color = Sub, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
        if (label) Text(if (orig) "الأصل" else "الناتج", Modifier.align(Alignment.TopCenter).padding(8.dp).clip(CircleShape).background(Color(0xE60A0E16)).padding(horizontal = 12.dp, vertical = 3.dp), color = if (orig) Ivory else GoldLight, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
