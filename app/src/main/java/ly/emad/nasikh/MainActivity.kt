package ly.emad.nasikh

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    data class Docu(val doc: Doc, val fresh: Boolean) : Scr
    data class View(val doc: Doc, val start: PageItem) : Scr
    // مِرسال
    data class MForm(val tplId: String) : Scr
    data object MDepts : Scr
    data class MDept(val id: String?, val forTpl: String?) : Scr
    data class MTpl(val id: String?) : Scr
    data class MSendDoc(val doc: Doc) : Scr
    /** المسح من رد مفتوح في أوتلوك: نرفقوه في نفس الرسالة. */
    data class MAttach(val doc: Doc) : Scr
    data object MLogS : Scr
    data object MProbe : Scr
}

object Nav {
    val stack = mutableStateListOf<Scr>(Scr.Home)
    var back by mutableStateOf(false)
    var note by mutableStateOf<Pair<String, Boolean>?>(null)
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
    fun go(s: Scr) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastGo < 700 && stack.last()::class == s::class) { if (s is Scr.Cam && s.doc.pages.isEmpty()) Store.delete(s.doc); return }
        lastGo = now; moved = now; back = false; stack.add(s)
    }
    fun swap(s: Scr) { moved = android.os.SystemClock.uptimeMillis(); back = false; stack[stack.lastIndex] = s }
    fun pop() { moved = android.os.SystemClock.uptimeMillis(); back = true; if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun home() { moved = android.os.SystemClock.uptimeMillis(); back = true; while (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun say(t: String, bad: Boolean = false) { note = t to bad }
}

/** حفظ ومشاركة، بنفس السلوك من المكتبة ومن شاشة المستند. */
class Actions(val save: (Doc) -> Unit, val share: (Doc) -> Unit, val working: String?, val run: (String, suspend () -> Unit) -> Unit)

@Composable fun rememberActions(): Actions {
    val auth = rememberAuth()
    val c = LocalContext.current; var working by remember { mutableStateOf<String?>(null) }; var pending by remember { mutableStateOf<Doc?>(null) }
    val scope = Engine.scope
    fun run(tag: String, f: suspend () -> Unit) { if (working != null) return; working = tag; scope.launchSafe({ working = null }) { f() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u: Uri? -> val d = pending; pending = null; if (u != null && d != null) run("save" + d.id) { Engine.copyTo(d, u); Nav.say("انحفظ الملف") } }
    fun save(d: Doc) { if (Build.VERSION.SDK_INT >= 29) run("save" + d.id) { val im = Prefs.images; val fs = Engine.export(listOf(d), im); Engine.saveFiles(fs); Nav.say(if (im) "انحفظت ${fs.size} ${if (fs.size == 1) "صورة" else "صور"} في التنزيلات، مجلد «ناسخ»" else "انحفظ في التنزيلات، مجلد «ناسخ»") } else { pending = d; pick.launch(Namer.clean(d.shownTitle) + ".pdf") }  }
    return Actions(
        save = { d -> if (Vault.owns(d)) auth("احفظ المستند الخاص") { save(d) } else save(d) },
        share = { d -> if (Vault.owns(d)) auth("شارك المستند الخاص") { Share.open(listOf(d)) } else Share.open(listOf(d)) }, working = working, run = { t, f -> run(t, f) })
}

fun CoroutineScope.launchSafe(end: () -> Unit, f: suspend () -> Unit) = launch {
    try { f() } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.e("nasikh", "action", e); Nav.say(e.message?.takeIf { m -> m.any { it in 'ء'..'ي' } } ?: if (Engine.lowSpace()) Engine.FULL else "ما كملتش العملية، عاود المحاولة", true) } finally { end() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val firstRun = !started; started = true
        Engine.init(this); Tools.init(this); Store.init(this); Muhla.init(this); Kart.init(this); Backup.init(this); Sound.warm(); if (firstRun) Engine.resume()
        M.init(this); Prefs.multi = false
        if (firstRun) { Engine.scope.launch(kotlinx.coroutines.Dispatchers.IO) { Phone.load(this@MainActivity) }; cleanOld() }
        setContent { AppTheme { Root() } }
    }
    override fun onStop() { super.onStop(); Vault.lock() }
    override fun onResume() { super.onResume(); MSend.resumes++ }
    /** المستندات الممسوحة اللي فاتت عليها أسبوعين: انبعتت، ما نحتاجوهاش. */
    private fun cleanOld() { val old = System.currentTimeMillis() - 14 * 86400_000L; Store.docs.filter { it.created < old }.forEach { Store.delete(it) } }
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
    BackHandler(Nav.stack.size == 1 && Share.docs == null && MTabs.cur != 0) { MTabs.cur = 0 }
    BackHandler(MSend.confirm != null) { if (!MSend.busy) MSend.confirm = null }
    // شاشات مِرسال الثلجية: أيقونات شريط الحالة غامقة، والكاميرا والصفحات كيف ناسخ
    val view = androidx.compose.ui.platform.LocalView.current; val light = top !is Scr.Cam && top !is Scr.View && top !is Scr.Docu && top !is Scr.Read
    SideEffect { (view.context as? android.app.Activity)?.window?.let { w -> androidx.core.view.WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } } }
    // انقفلت (طلع من التطبيق): ما تقعدش شاشة مستند خاص مفتوحة
    LaunchedEffect(Vault.unlocked) { if (!Vault.unlocked && Nav.stack.any { s -> (s is Scr.Docu && Vault.owns(s.doc)) || (s is Scr.View && Vault.owns(s.doc)) || (s is Scr.Cam && Vault.owns(s.doc)) }) { Share.close(); Nav.home(); Tabs.cur = 3 } }
    // المسح من رد أوتلوك: لو رجعت من الكاميرا ولا من شاشة الإرفاق للرئيسية، يعني لغيت ونرجعوا للرد
    val act = LocalContext.current as? android.app.Activity
    LaunchedEffect(top) { if (ScanAttach.active && top !is Scr.Cam && top !is Scr.MAttach && top !is Scr.Docu && top !is Scr.View) ScanAttach.cancel(act) }
    Box(Modifier.fillMaxSize().background(if (light) IceMid else Night)) {
        AnimatedContent(top, transitionSpec = {
            if (Nav.back) (fadeIn(tween(260)) + scaleIn(tween(320), 1.06f)) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(300)) { it / 6 })
            else (fadeIn(tween(260)) + slideInVertically(spring(.82f, 320f)) { it / 5 }) togetherWith (fadeOut(tween(220)) + scaleOut(tween(320), .94f))
        }, label = "nav") { s ->
            when (s) {
                is Scr.Home -> when (MTabs.cur) { 1 -> MMailHome(); 2 -> MSetup(); else -> MHome() }
                is Scr.MLogS -> MLog()
                is Scr.MProbe -> MProbeScreen()
                is Scr.MForm -> MForm(s.tplId)
                is Scr.MDepts -> MDepts()
                is Scr.MDept -> MDeptEdit(s.id, s.forTpl)
                is Scr.MTpl -> MTplEdit(s.id)
                is Scr.MSendDoc -> MSendDoc(s.doc)
                is Scr.MAttach -> MAttachScreen(s.doc)
                is Scr.Library -> LibraryScreen()
                is Scr.Settings -> SettingsScreen()
                is Scr.ToPdf -> ImagesToPdfScreen()
                is Scr.Split -> PdfToImagesScreen()
                is Scr.ReadText -> CopyTextScreen()
                is Scr.Cam -> CameraScreen(s.doc, s.replace, s.purpose)
                is Scr.Read -> if (s.purpose == Purpose.EXPIRY) DueScreen(null) else ContactScreen(null)
                is Scr.Due -> DueScreen(s.item)
                is Scr.Contact -> ContactScreen(s.card)
                is Scr.Docu -> DocScreen(s.doc, s.fresh)
                is Scr.View -> ViewScreen(s.doc, s.start)
            }
        }
        ShareSheet()
        MGlobal()
        val n = Nav.note; var last by remember { mutableStateOf("" to false) }; if (n != null) last = n
        LaunchedEffect(n) { if (n != null) { delay(2600); Nav.note = null } }
        AnimatedVisibility(n != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp), enter = slideInVertically(spring(.6f, 420f)) { -it * 2 } + fadeIn(), exit = slideOutVertically { -it * 2 } + fadeOut()) {
            Text(last.first, Modifier.clip(RoundedCornerShape(16.dp)).background(if (last.second) Alarm else Paper).padding(horizontal = 20.dp, vertical = 13.dp), color = Night, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}
