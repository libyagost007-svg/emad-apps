package ly.emad.nasikh

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Scr {
    data object Home : Scr
    data object Library : Scr
    data object Settings : Scr
    data object ToPdf : Scr
    data object Split : Scr
    data object ReadText : Scr
    data class Cam(val doc: Doc, val replace: PageItem? = null, val purpose: Purpose? = null) : Scr
    /** «صلاحية وثائق» ولا «كَرت»: الصورة اللي توا تصوّرت تنقرا. */
    data class Read(val purpose: Purpose) : Scr
    data class Due(val item: Item) : Scr
    data class Contact(val card: Card) : Scr
    data class Docu(val doc: Doc, val fresh: Boolean) : Scr { /** التجميع ظهر مرة: الرجوع لنفس الشاشة ما يعاودوش. */ var played = false }
    data class View(val doc: Doc, val start: PageItem) : Scr
}

object Nav {
    val stack = mutableStateListOf<Scr>(Scr.Home)
    var back by mutableStateOf(false)
    var note by mutableStateOf<Pair<String, Boolean>?>(null)
    /** آخر ملفات انحفظت: شريط تحت فيه اسم الملف وزر «فتح الملف». */
    var saved by mutableStateOf<List<Saved>?>(null)
    private var lastGo = 0L
    /** آخر تنقّل: الضغطة الثانية من ضغطتين سريعتين ما تنزلش على الشاشة الجديدة. */
    @Volatile var moved = 0L
    /** وقت نزول آخر لمسة على الشاشة (وقت اللمسة نفسها من النظام، مش وقت ما وصلت للتطبيق). */
    @Volatile var lastDown = 0L
    /** الضغطة تنحسب لو صارت بعد ما الشاشة تغيّرت بـ 380 ملي ثانية. نقارنوا بوقت اللمسة نفسها:
     *  لو التلفون تقيل والضغطة الثانية وصلت متأخرة، تبقى محسوبة إنها ضغطة على الشاشة القديمة. */
    fun calm(): Boolean {
        val now = android.os.SystemClock.uptimeMillis(); val d = lastDown
        return if (d > 0 && now - d < 1500) d - moved > 380 else now - moved > 380
    }
    /** ضغطتين ورا بعض (كبار السن يضغطوا مرتين) ما يفتحوش نفس الشاشة مرتين. */
    fun go(s: Scr) { saved = null // شريط «تم حفظ الملف» يخص الشاشة اللي انحفظ منها
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastGo < 700 && stack.last()::class == s::class) { if (s is Scr.Cam && s.doc.pages.isEmpty()) Store.delete(s.doc); return }
        lastGo = now; moved = now; back = false; stack.add(s)
    }
    fun swap(s: Scr) { saved = null; moved = android.os.SystemClock.uptimeMillis(); back = false; stack[stack.lastIndex] = s }
    fun pop() { saved = null; moved = android.os.SystemClock.uptimeMillis(); back = true; if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun home() { saved = null; moved = android.os.SystemClock.uptimeMillis(); back = true; while (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun say(t: String, bad: Boolean = false) { note = t to bad }
}

/** حفظ ومشاركة، بنفس السلوك من المكتبة ومن شاشة المستند. */
class Actions(val save: (Doc) -> Unit, val share: (Doc) -> Unit, val working: String?, val run: (String, suspend () -> Unit) -> Unit)

@Composable fun rememberActions(): Actions {
    val auth = rememberAuth()
    val c = LocalContext.current; var working by remember { mutableStateOf<String?>(null) }; var pending by remember { mutableStateOf<Doc?>(null) }
    val scope = Engine.scope
    fun run(tag: String, f: suspend () -> Unit) { if (working != null) return; working = tag; scope.launchSafe({ working = null }) { f() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u: Uri? -> val d = pending; pending = null; if (u != null && d != null) run("save" + d.id) { Engine.copyTo(d, u); Nav.say("تم حفظ الملف") } }
    fun save(d: Doc) { if (Build.VERSION.SDK_INT >= 29) run("save" + d.id) { val im = Prefs.images; val fs = Engine.export(listOf(d), im); Nav.saved = Engine.saveFiles(fs, !Vault.owns(d)) } else { pending = d; pick.launch(Namer.clean(d.shownTitle) + ".pdf") }  }
    return Actions(
        save = { d -> if (Vault.owns(d)) auth("احفظ المستند الخاص") { save(d) } else save(d) },
        share = { d -> if (Vault.owns(d)) auth("شارك المستند الخاص") { Share.open(listOf(d)) } else Share.open(listOf(d)) }, working = working, run = { t, f -> run(t, f) })
}

fun CoroutineScope.launchSafe(end: () -> Unit, f: suspend () -> Unit) = launch {
    try { f() } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.e("nasikh", "action", e); Nav.say(e.message?.takeIf { m -> m.any { it in 'ء'..'ي' } } ?: if (Engine.lowSpace()) Engine.FULL else "لم تكتمل العملية، أعد المحاولة", true) } finally { end() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val firstRun = !started; started = true
        Engine.init(this); Tools.init(this); Store.init(this); Muhla.init(this); Kart.init(this); Backup.init(this); Sound.warm(); if (firstRun) Engine.resume()
        if (firstRun) runCatching { Remind.schedule(this); Remind.check(this) }
        if (firstRun) Engine.scope.launch { OldPics.check() }
        tab(intent)
        setContent { AppTheme { Root() } }
    }
    override fun onStop() { super.onStop(); Vault.lock() }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); tab(i) }
    /** من تنبيه «صلاحية وثائق»: نفتحوا التبويب على طول. */
    private fun tab(i: android.content.Intent?) { val t = i?.getIntExtra("tab", -1) ?: -1; if (t in 0..3) { Tabs.cur = t; Nav.home(); i?.removeExtra("tab") } }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) Nav.lastDown = ev.downTime
        return super.dispatchTouchEvent(ev)
    }
    companion object { private var started = false }
}

@Composable fun Root() {
    val top = Nav.stack.last()
    BackHandler(Share.docs != null) { if (Share.busy == null) Share.close() }
    BackHandler(Nav.stack.size > 1 && Share.docs == null) { if (top is Scr.Cam && top.doc.pages.isEmpty()) { Nav.pop(); Store.delete(top.doc) } else { if (top is Scr.Read) Snaps.clear(); Nav.pop() } }
    BackHandler(Nav.stack.size == 1 && Share.docs == null && Tabs.cur != 0) { Tabs.cur = 0 }
    // انقفلت (طلع من التطبيق): ما تقعدش شاشة مستند خاص مفتوحة
    LaunchedEffect(Vault.unlocked) { if (!Vault.unlocked && Nav.stack.any { s -> (s is Scr.Docu && Vault.owns(s.doc)) || (s is Scr.View && Vault.owns(s.doc)) || (s is Scr.Cam && Vault.owns(s.doc)) }) { Share.close(); Nav.home(); Tabs.cur = 3 } }
    Box(Modifier.fillMaxSize().background(Night)) {
        AnimatedContent(top, transitionSpec = {
            if (Nav.back) (fadeIn(tween(260)) + scaleIn(tween(320), 1.06f)) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(300)) { it / 6 })
            else (fadeIn(tween(260)) + slideInVertically(spring(.82f, 320f)) { it / 5 }) togetherWith (fadeOut(tween(220)) + scaleOut(tween(320), .94f))
        }, label = "nav") { s ->
            when (s) {
                is Scr.Home -> HomeScreen()
                is Scr.Library -> LibraryScreen()
                is Scr.Settings -> SettingsScreen()
                is Scr.ToPdf -> ImagesToPdfScreen()
                is Scr.Split -> PdfToImagesScreen()
                is Scr.ReadText -> CopyTextScreen()
                is Scr.Cam -> CameraScreen(s.doc, s.replace, s.purpose)
                is Scr.Read -> if (s.purpose == Purpose.EXPIRY) DueScreen(null) else ContactScreen(null)
                is Scr.Due -> DueScreen(s.item)
                is Scr.Contact -> ContactScreen(s.card)
                is Scr.Docu -> DocScreen(s.doc, s.fresh, s)
                is Scr.View -> ViewScreen(s.doc, s.start)
            }
        }
        ShareSheet()
        SavedBar()
        val n = Nav.note; var last by remember { mutableStateOf("" to false) }; if (n != null) last = n
        LaunchedEffect(n) { if (n != null) { delay(2600); Nav.note = null } }
        AnimatedVisibility(n != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp), enter = slideInVertically(spring(.6f, 420f)) { -it * 2 } + fadeIn(), exit = slideOutVertically { -it * 2 } + fadeOut()) {
            Text(last.first, Modifier.clip(RoundedCornerShape(16.dp)).background(if (last.second) Alarm else Paper).padding(horizontal = 20.dp, vertical = 13.dp), color = Night, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

/** ملف انحفظ. album: صورة في ألبوم ناسخ في الاستوديو. */
class Saved(val name: String, val uri: Uri, val mime: String, val album: Boolean = false)

/** بعد الحفظ: شريط تحت (عند الإبهام) فيه اسم الملف ومكانه، وزر يفتحه على طول. */
@Composable fun SavedBar() {
    val s = Nav.saved; var last by remember { mutableStateOf<List<Saved>?>(null) }; if (s != null) last = s
    val ctx = LocalContext.current; var moving by remember { mutableStateOf(false) }
    LaunchedEffect(s) { if (s != null) { delay(9000); while (moving) delay(300); if (Nav.saved === s) Nav.saved = null } }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        AnimatedVisibility(s != null, enter = slideInVertically(spring(.7f, 420f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val l = last ?: return@AnimatedVisibility
            val pic = l[0].mime.startsWith("image/"); val hidden = pic && !l[0].album
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(14.dp).clip(RoundedCornerShape(22.dp)).background(Deep).pointerInput(Unit) { detectTapGestures { } }.padding(18.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
                Text(if (pic) (if (l.size == 1) "تم حفظ الصورة" else "تم حفظ ${photosAcc(l.size)}") else if (l.size == 1) "تم حفظ الملف" else "تم حفظ ${l.size} ملفات", color = Color(0xFF6EDCA0), fontWeight = FontWeight.Bold, fontSize = 17.sp)
<<<<<<< HEAD
                Text(l[0].name + if (l.size > 1) " و${l.size - 1} غيره" else "", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2)
                Text(if (hidden) "لم نضعها في المعرض لأنها من مستنداتك الخاصة. مكانها في «ملفاتي»: ${Engine.PRIVATE_SHOWN}" else if (pic) "مكانها: ${Engine.ALBUM_SHOWN}" else "مكانه في «ملفاتي»: ${Engine.FOLDER_SHOWN}", color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
                if (hidden) WideButton("إظهارها في المعرض", Icons.Rounded.PhotoLibrary, Modifier.fillMaxWidth(), primary = false, busy = moving) { moving = true; Engine.scope.launchSafe({ moving = false }) { val n = Engine.movePics(l.map { it.uri }); if (n == l.size) Nav.saved = l.map { Saved(it.name, it.uri, it.mime, true) } else Nav.say("تعذّر نقل بعض الصور، وبقيت في مكانها", true) } }
=======
                Text(if (pic) l[0].name.substringBeforeLast('.') + (if (l.size > 1) " وغيرها" else "") else l[0].name + if (l.size > 1) " و${l.size - 1} غيره" else "", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2)
                Text(if (hidden) "لم نضعها في المعرض لأنها من مستنداتك الخاصة. مكانها في «ملفاتي»: ${Engine.PRIVATE_SHOWN}" else if (pic) "مكانها: ${Engine.ALBUM_SHOWN}" else "مكانه في «ملفاتي»: ${Engine.FOLDER_SHOWN}", color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
                if (hidden) WideButton("إظهارها في المعرض", Icons.Rounded.PhotoLibrary, Modifier.fillMaxWidth(), primary = false, busy = moving) { moving = true; Engine.scope.launchSafe({ moving = false }) { val n = Engine.movePics(l.map { it.uri }); if (n == l.size) Nav.saved = l.map { Saved(it.name, Engine.asPic(it.uri), it.mime, true) } else Nav.say("تعذّر نقل بعض الصور، وبقيت في مكانها", true) } }
>>>>>>> nasikh
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    WideButton(if (pic) "فتح الصورة" else "فتح الملف", Icons.Rounded.OpenInNew, Modifier.weight(1f)) {
                        val i = Intent(Intent.ACTION_VIEW).setDataAndType(l[0].uri, l[0].mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { ctx.startActivity(i); Nav.saved = null } catch (e: android.content.ActivityNotFoundException) { Nav.say("لا يوجد في الهاتف تطبيق يفتح هذا الملف", true) } }
                    WideButton("إخفاء", null, Modifier.weight(.6f), primary = false) { Nav.saved = null }
                }
            }
        }
    }
}

/** صور النسخ القديمة خارج الاستوديو: نسأله مرة وحدة في الشاشة الأولى، والزر يقعد في الإعدادات. */
object OldPics {
    var n by mutableIntStateOf(0); var ask by mutableStateOf(false); var busy by mutableStateOf(false)
    /** مرة في كل فتح، ولين يتجاوب عليها بس: بعدها ما فيش أي فحص. */
    suspend fun check() { if (Prefs.picsAsked) return; val l = withContext(Dispatchers.IO) { Engine.oldPics() } ?: return; n = l.size; if (n == 0) Prefs.picsAsked = true else ask = true }
    fun later() { ask = false; Prefs.picsAsked = true }
    fun move() { if (busy) return; busy = true
        Engine.scope.launchSafe({ busy = false }) { val k = Engine.movePics(); n = withContext(Dispatchers.IO) { Engine.oldPics() }?.size ?: 0; if (n == 0) later()
            Nav.say(if (n > 0) "تعذّر نقل ${photosAcc(n)}، وبقيت في مكانها" else "تم نقل ${photosAcc(k)} إلى ألبوم «ناسخ» في المعرض", n > 0) } }
}
