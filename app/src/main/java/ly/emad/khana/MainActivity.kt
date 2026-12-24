package ly.emad.khana

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed interface Scr {
    data class Home(val tab: Int = 0) : Scr
    data class Reading(val uri: Uri, val name: String? = null) : Scr
    data class Edit(val tpl: String, val blank: Boolean = false) : Scr
    data class Result(val out: String) : Scr
    // تحويل الملفات: الاختيار، ثم التقدّم، ثم النتيجة. البيانات في Converter
    data object Convert : Scr
    data object Converting : Scr
    data object Converted : Scr
}

object Nav {
    val stack = mutableStateListOf<Scr>(Scr.Home())
    var note by mutableStateOf<Pair<String, Boolean>?>(null)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var noteJob: kotlinx.coroutines.Job? = null
    val top get() = stack.last()
    fun go(s: Scr) { stack.add(s) }
    fun replace(s: Scr) { stack[stack.size - 1] = s }
    fun back(): Boolean { if (stack.size <= 1) return false; stack.removeAt(stack.size - 1); return true }
    fun home(tab: Int = 0) { stack.clear(); stack.add(Scr.Home(tab)) }
    /** رسالة قصيرة تحت. bad = غلط. */
    fun say(t: String, bad: Boolean = false) { note = t to bad; noteJob?.cancel(); noteJob = scope.launch { delay(3200); note = null } }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Store.init(this)
        incoming(intent)
        setContent { AppTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); incoming(intent) }

    /** ملف جاي من تطبيق ثاني (مشاركة → خانة). */
    private fun incoming(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION") val u = (i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) ?: return
        // صورة راجعة من جيمناي لطلب مستني: تفتح في نفس النموذج وتتركّب الشرائط
        val job = Gemini.pending(this)
        val type = i.type ?: contentResolver.getType(u) ?: ""
        if (job != null && type.startsWith("image") && Store.tpl(job.tpl) != null) { GeminiInbox.uri = u; Nav.home(); Nav.go(Scr.Edit(job.tpl)); return }
        Nav.home(); Nav.go(Scr.Reading(u))
    }
}

/** مصادر النموذج الجديد، مشتركة بين الشاشات. */
object Pick { var open by mutableStateOf(false) }

@Composable fun Root() {
    val c = LocalContext.current
    BackHandler(Nav.stack.size > 1) { Nav.back() }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u: Uri? -> if (u != null) Nav.go(Scr.Reading(u)) }
    val doc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? -> if (u != null) Nav.go(Scr.Reading(u)) }
    val camFile = remember { File(c.cacheDir, "cam").apply { mkdirs() }.let { File(it, "shot.jpg") } }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok && camFile.length() > 0) Nav.go(Scr.Reading(Uri.fromFile(camFile), "نموذج مصوّر")) }
    val scan = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val res = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
            val u = res?.pages?.firstOrNull()?.imageUri
            if (u != null) Nav.go(Scr.Reading(u, "نموذج مصوّر"))
        }
    }
    fun camera() {
        val opts = GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(false).setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        val act = c as? Activity ?: return
        GmsDocumentScanning.getClient(opts).getStartScanIntent(act)
            .addOnSuccessListener { s -> scan.launch(IntentSenderRequest.Builder(s).build()) }
            .addOnFailureListener { // التلفون ما فيهش ماسح جوجل: نصوروا بالكاميرا العادية
                runCatching { photo.launch(FileProvider.getUriForFile(c, "ly.emad.khana.files", camFile)) }.onFailure { Nav.say("تعذّر فتح الكاميرا", true) }
            }
    }
    Box(Modifier.fillMaxSize().appBg()) {
        AnimatedContent(Nav.top, transitionSpec = {
            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 8 }) togetherWith fadeOut(tween(160))
        }, label = "nav", contentKey = { it::class.simpleName + (it as? Scr.Edit)?.tpl + (it as? Scr.Result)?.out + (it as? Scr.Reading)?.uri + when (it) { is Scr.Convert -> "c1"; is Scr.Converting -> "c2"; is Scr.Converted -> "c3"; else -> "" } }) { s ->
            when (s) {
                is Scr.Home -> HomeScreen(s.tab)
                is Scr.Reading -> ReadingScreen(s)
                is Scr.Edit -> EditorScreen(s.tpl, s.blank)
                is Scr.Result -> ResultScreen(s.out)
                is Scr.Convert -> ConvertScreen()
                is Scr.Converting -> ConvertingScreen()
                is Scr.Converted -> ConvertedScreen()
            }
        }
        SourceSheet(Pick.open, { Pick.open = false }) { k ->
            Pick.open = false
            when (k) {
                "cam" -> camera()
                "img" -> image.launch("image/*")
                "pdf" -> doc.launch(arrayOf("application/pdf"))
                "word" -> doc.launch(arrayOf(Store.mimeDocx))
            }
        }
        Note()
    }
}

@Composable private fun BoxScope.Note() {
    val n = Nav.note
    AnimatedVisibility(n != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp, start = 24.dp, end = 24.dp), enter = fadeIn() + slideInVertically { it }, exit = fadeOut()) {
        var keep by remember { mutableStateOf(n) }; if (n != null) keep = n
        val (t, bad) = keep ?: ("" to false)
        Text(t, Modifier.clip(RoundedCornerShape(16.dp)).background(if (bad) Color(0xFF3A1F1F) else Card2).padding(horizontal = 18.dp, vertical = 12.dp),
            color = if (bad) Alarm else Ivory, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}
