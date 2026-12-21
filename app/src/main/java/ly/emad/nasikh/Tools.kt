package ly.emad.nasikh

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** أدوات الملفات: صور إلى PDF، PDF إلى صور، نسخ النص. */
object Tools {
    private lateinit var app: Context
    fun init(c: Context) { app = c.applicationContext }

    /** يفتح ملف PDF ويرجع عدد صفحاته، أو يرمي برسالة مفهومة. */
    private fun <T> withPdf(u: Uri, f: (PdfRenderer) -> T): T {
        val fd = app.contentResolver.openFileDescriptor(u, "r") ?: error("ما قدرناش نفتح الملف")
        return fd.use { val r = try { PdfRenderer(it) } catch (e: SecurityException) { error("الملف محمي بكلمة سر") } catch (e: Exception) { error("الملف مش PDF سليم") }; r.use(f) }
    }

    fun pageCount(u: Uri): Int = withPdf(u) { it.pageCount }

    /** صفحة على خلفية بيضاء. long: طول الضلع الأطول بالبكسل. */
    fun renderPage(u: Uri, i: Int, long: Int): Bitmap = withPdf(u) { r -> renderOne(r, i, long) }

    private fun renderOne(r: PdfRenderer, i: Int, long: Int): Bitmap = r.openPage(i).use { p ->
        val k = long.toFloat() / maxOf(p.width, p.height)
        Bitmap.createBitmap(maxOf(1, (p.width * k).toInt()), maxOf(1, (p.height * k).toInt()), Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(AColor.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) }
    }

    fun name(u: Uri): String = runCatching { app.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()?.substringBeforeLast('.') ?: "ملف"

    /** يحفظ الصفحات المختارة صورا في المعرض، مجلد «ناسخ». يرجع عدد المحفوظ. */
    suspend fun savePages(u: Uri, pages: List<Int>, base: String, progress: (Int) -> Unit): Int = withContext(Dispatchers.IO) {
        check(Build.VERSION.SDK_INT >= 29) { "الحفظ في المعرض يحتاج أندرويد 10 فما فوق" }
        var n = 0
        withPdf(u) { r ->
            for (i in pages) {
                val b = renderOne(r, i, 3300)
                val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "${Namer.clean(base)} - ${i + 1}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ناسخ"); put(MediaStore.Images.Media.IS_PENDING, 1) }
                val cr = app.contentResolver; val out = checkNotNull(cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)) { "ما قدرناش نفتح المعرض" }
                try { checkNotNull(cr.openOutputStream(out)).use { check(b.compress(Bitmap.CompressFormat.JPEG, 92, it)) }; cr.update(out, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) } catch (e: Throwable) { cr.delete(out, null, null); throw e }
                b.recycle(); n++; progress(n)
            }
        }
        n
    }

    /** نفس الصفحات للمشاركة. */
    suspend fun shareIntent(u: Uri, pages: List<Int>, base: String): Intent = withContext(Dispatchers.IO) {
        val dir = Engine.shareDir()
        val uris = ArrayList<Uri>()
        withPdf(u) { r -> for (i in pages) { val b = renderOne(r, i, 3300); val f = File(dir, "${Namer.clean(base)} - ${i + 1}.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle(); uris.add(FileProvider.getUriForFile(app, "ly.emad.nasikh.files", f)) } }
        val s = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        s.clipData = android.content.ClipData.newRawUri(base, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
        Intent.createChooser(s, base).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** نص ملف PDF أو صورة. */
    suspend fun read(u: Uri, progress: (Int, Int) -> Unit): String {
        val type = app.contentResolver.getType(u) ?: ""
        if (type == "application/pdf" || u.toString().endsWith(".pdf", true)) {
            val n = withContext(Dispatchers.IO) { pageCount(u) }; val out = StringBuilder()
            for (i in 0 until n) {
                progress(i + 1, n)
                val b = withContext(Dispatchers.IO) { renderPage(u, i, 2200) }
                val t = Engine.recognize(b); b.recycle()
                if (t.isNotBlank()) { if (out.isNotEmpty()) out.append("\n\n"); if (n > 1) out.append("— صفحة ${i + 1} —\n"); out.append(t) }
            }
            return out.toString()
        }
        progress(1, 1)
        val f = File(app.cacheDir, "read.img"); withContext(Dispatchers.IO) { checkNotNull(app.contentResolver.openInputStream(u)) { "ما قدرناش نفتح الصورة" }.use { i -> f.outputStream().use { i.copyTo(it) } } }
        return Engine.recognizePhoto(f).also { f.delete() }
    }
}

// ---------- الشاشات ----------
@Composable private fun ToolFrame(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f)).systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 10.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) { RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { Nav.pop() }; Spacer(Modifier.width(14.dp)); Text(title, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold) }
        content()
    }
}

@Composable private fun Choice(icon: ImageVector, title: String, sub: String, primary: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(onClick = onClick).clip(RoundedCornerShape(22.dp)).background(if (primary) Beam else Raised).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(if (primary) Night.copy(alpha = .12f) else Beam.copy(alpha = .14f)), Alignment.Center) { Icon(icon, null, Modifier.size(28.dp), tint = if (primary) Night else Beam) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, color = if (primary) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text(sub, color = if (primary) Night.copy(alpha = .75f) else Mist, fontSize = 14.sp, lineHeight = 20.sp) }
    }
}

/** صور إلى PDF: تختار الصور، وتنفتح في شاشة المستند (فيها الترتيب والحفظ والمشاركة). */
@Composable fun ImagesToPdfScreen() {
    var plain by remember { mutableStateOf(true) }; var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { l: List<Uri> ->
        if (l.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        Engine.scope.launchSafe({ busy = false }) {
            val d = Store.create(if (plain) Mode.RAW else Mode.COLOR); val bad = Engine.importAll(d, l, plain)
            if (d.pages.isEmpty()) { Store.delete(d); Nav.say("ما انفتحتش ولا صورة", true) } else { if (bad > 0) Nav.say("$bad صور ما انفتحتش", true); Nav.swap(Scr.Docu(d, true)) }
        }
    }
    fun go(p: Boolean) { plain = p; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    ToolFrame("صور إلى PDF") {
        Text("اختار صورة أو أكثر من المعرض، وتطلع كلها في ملف PDF واحد. بعدها تقدر ترتّبها بالسحب.", color = Mist, fontSize = 15.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(20.dp))
        Choice(Icons.Rounded.Image, "كما هي", "لقطات الشاشة والصور العادية، بدون أي تعديل", true) { go(true) }
        Spacer(Modifier.height(12.dp))
        Choice(Icons.Rounded.DocumentScanner, "اضبطها كأنها ممسوحة", "صور أوراق مصوّرة: تنعدل وتنقص وتنظّف", false) { go(false) }
        if (busy) Box(Modifier.padding(top = 24.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Raised).sweep())
    }
}

/** PDF إلى صور. */
@Composable fun PdfToImagesScreen() {
    val ctx = LocalContext.current; var uri by remember { mutableStateOf<Uri?>(null) }; var n by remember { mutableIntStateOf(0) }; var name by remember { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<Int>() }; var working by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u == null) return@rememberLauncherForActivityResult
        Engine.scope.launchSafe({}) { val c = withContext(Dispatchers.IO) { Tools.pageCount(u) }; uri = u; n = c; name = Tools.name(u); chosen.clear(); chosen.addAll(0 until c) }
    }
    ToolFrame("PDF إلى صور") {
        val u = uri
        if (u == null) {
            Text("اختار ملف PDF من الهاتف، وكل صفحة تطلع صورة.", color = Mist, fontSize = 15.sp, lineHeight = 22.sp); Spacer(Modifier.height(20.dp))
            Choice(Icons.Rounded.PictureAsPdf, "اختار ملف PDF", "من التنزيلات أو أي مجلد", true) { pick.launch(arrayOf("application/pdf")) }
            return@ToolFrame
        }
        Text(name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("اختار الصفحات (${chosen.size} من $n)", color = Mist, fontSize = 14.sp)
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(List(n) { it }) { _, i ->
                var b by remember(u, i) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(u, i) { b = withContext(Dispatchers.IO) { runCatching { Tools.renderPage(u, i, 360) }.getOrNull() } }
                val on = i in chosen
                Box(Modifier.press { if (on) chosen.remove(i) else chosen.add(i) }.fillMaxWidth().aspectRatio(.707f).shadow(6.dp, RoundedCornerShape(5.dp)).clip(RoundedCornerShape(5.dp)).background(Color.White)) {
                    b?.let { Image(it.asImageBitmap(), "الصفحة ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp).clip(CircleShape).background(if (on) Beam else Night.copy(alpha = .55f)), Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Night) }
                    Text("${i + 1}", Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).clip(CircleShape).background(Night.copy(alpha = .8f)).padding(horizontal = 8.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val sel = chosen.sorted()
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
            WideButton("حفظ في الصور (${sel.size})", Icons.Rounded.Download, Modifier.weight(1.4f), enabled = sel.isNotEmpty(), busy = working == "save") {
                working = "save"; Engine.scope.launchSafe({ working = null }) { val k = Tools.savePages(u, sel, name) {}; Nav.say("انحفظت $k صور في المعرض، مجلد «ناسخ»") }
            }
            WideButton("مشاركة", Icons.Rounded.Share, Modifier.weight(1f), primary = false, enabled = sel.isNotEmpty(), busy = working == "share") {
                working = "share"; Engine.scope.launchSafe({ working = null }) { ctx.startActivity(Tools.shareIntent(u, sel, name)) }
            }
        }
    }
}

/** نسخ النص من PDF أو صورة. */
@Composable fun CopyTextScreen() {
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }; var prog by remember { mutableStateOf<Pair<Int, Int>?>(null) }; var name by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u == null) return@rememberLauncherForActivityResult
        name = Tools.name(u); text = null; prog = 0 to 1
        Engine.scope.launchSafe({ prog = null }) { text = Tools.read(u) { a, b -> prog = a to b } }
    }
    ToolFrame("نسخ النص") {
        val p = prog; val t = text
        when {
            p != null -> Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(150.dp, 210.dp).clip(RoundedCornerShape(8.dp)).background(Paper).sweep(Color(0xFF1C9BE0), 900))
                Text(if (p.second > 1) "نقرا الصفحة ${p.first} من ${p.second}" else "نقرا الكتابة", Modifier.padding(top = 20.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            t == null -> {
                Text("ارفع ملف PDF أو صورة، والتطبيق يقرا الكتابة عربي وإنجليزي، وتنسخها كلها أو جزء منها.", color = Mist, fontSize = 15.sp, lineHeight = 22.sp); Spacer(Modifier.height(20.dp))
                Choice(Icons.Rounded.TextSnippet, "اختار PDF أو صورة", "حتى الأوراق الممسوحة اللي ما فيهاش نص", true) { pick.launch(arrayOf("application/pdf", "image/*")) }
            }
            t.isBlank() -> {
                Text("ما لقيناش كتابة في «$name».", fontWeight = FontWeight.Bold); Spacer(Modifier.height(16.dp))
                WideButton("اختار ملف ثاني", Icons.Rounded.FolderOpen, Modifier.fillMaxWidth()) { pick.launch(arrayOf("application/pdf", "image/*")) }
            }
            else -> {
                Text(name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("اضغط مطوّل على النص باش تختار جزء منه", color = Mist, fontSize = 13.sp)
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(Paper)) {
                    SelectionContainer { Text(t, Modifier.verticalScroll(rememberScrollState()).padding(16.dp), color = Color(0xFF14213A), fontSize = 16.sp, lineHeight = 26.sp) }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                    WideButton("نسخ الكل", Icons.Rounded.ContentCopy, Modifier.weight(1.2f)) { clip.setText(AnnotatedString(t)); Nav.say("انسخ النص كله") }
                    WideButton("مشاركة", Icons.Rounded.Share, Modifier.weight(1f), primary = false) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), name)) }
                }
            }
        }
    }
}

/** شريط الأدوات في الشاشة الأولى. */
@Composable fun ToolStrip(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        listOf(Triple(Icons.Rounded.PhotoLibrary, "صور إلى PDF", Scr.ToPdf), Triple(Icons.Rounded.Collections, "PDF إلى صور", Scr.Split), Triple(Icons.Rounded.TextFields, "نسخ النص", Scr.ReadText), Triple(Icons.Rounded.EditNote, "تعبئة نموذج", Scr.Fill)).forEach { (icon, t, s) ->
            Column(Modifier.weight(1f).fillMaxHeight().press { if (s == Scr.Fill) FillState.reset(); Nav.go(s) }.clip(RoundedCornerShape(20.dp)).background(Deep).padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Beam.copy(alpha = .14f)), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = Beam) }
                Text(t, Modifier.padding(top = 6.dp), fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center) // الخط الكبير: الاسم ينزل سطرين بدل ما ينقص
            }
        }
    }
}
