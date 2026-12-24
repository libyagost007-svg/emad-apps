package ly.emad.marsam

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class Scr { object Home : Scr(); class OnPhoto(val p: Photo) : Scr(); class OnPaper(val p: Paper, val kind: Kind) : Scr(); class OnDesign(val d: Design) : Scr(); object Trials : Scr(); object Settings : Scr() }

class Vm(a: Application) : AndroidViewModel(a) {
    val c get() = getApplication<Application>(); var work = Work(a)
    var scr by mutableStateOf<Scr>(Scr.Home); var busy by mutableStateOf<String?>(null); var note by mutableStateOf<String?>(null); var refused by mutableStateOf<String?>(null)
    private val prefs = a.getSharedPreferences("marsam", 0); var mode by mutableStateOf(if (prefs.getBoolean("gemini", false)) Mode.GEMINI else Mode.PHONE); private set
    var agreed by mutableStateOf(prefs.getBoolean("agreed", false)); private set
    fun mode(m: Mode) { mode = m; prefs.edit().putBoolean("gemini", m == Mode.GEMINI).apply() }
    fun agree() { agreed = true; prefs.edit().putBoolean("agreed", true).apply() }
    private var job: Job? = null
    /** One job at a time, away from the screen; every way it can fail ends in words. */
    fun run(what: String, f: suspend () -> Unit) { if (busy != null) return; note = null; busy = what; job = viewModelScope.launch { try { withContext(Dispatchers.Default) { f() } } catch (e: CancellationException) { throw e } catch (e: Say) { note = e.s } catch (e: Stopped) { if (e.refused) refused = e.s else note = e.s } catch (e: OutOfMemoryError) { Models.closeAll(); note = "لا تكفي ذاكرة الهاتف لهذه العملية. أغلق بعض التطبيقات ثم أعد المحاولة" } catch (e: Exception) { android.util.Log.e("MARSAM", what, e); note = "تعذّر إتمام العملية، ولم يتغير شيء في صورتك" } finally { busy = null } } }
    /** Waits for the job in hand to end; a screen that has just opened starts its own work after it. */
    suspend fun quiet() { while (busy != null) kotlinx.coroutines.delay(20) }
    fun stop() { job?.cancel(); busy = null }
    fun open(u: Uri, page: Boolean = false) = run("فتح الصورة") { val f = Save.take(c, u); val s = Source.open(f, Save.name(c, u)); val k = Gate.look(c, s.view); if (k.page || page) { val q = k.quad ?: Core.page(s.view).let { if (it[8] > .3f) it.copyOf(8) else null }; scr = Scr.OnPaper(Paper(s, q), k) } else { Draft.drop(c); scr = Scr.OnPhoto(Photo(s, k)) } }
    fun resume() = run("فتح العمل السابق") { val p = Draft.get(c); if (p == null) { Draft.drop(c); throw Say("تعذّر فتح العمل السابق") }; scr = Scr.OnPhoto(p) }
    override fun onCleared() { Models.closeAll() }
}

class MainActivity : ComponentActivity() {
    val vm: Vm by viewModels()
    override fun onCreate(b: Bundle?) { super.onCreate(b); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); setContent { MarsamTheme { Root(vm) } }; if (b == null) take(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    private fun take(i: Intent?) { if (i?.action != Intent.ACTION_SEND) return; val u = if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM); if (u != null) vm.open(u) }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN && vm.busy == null) Thread { Models.closeAll() }.start() }
}

@Composable fun Root(vm: Vm) = Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
    when (val s = vm.scr) { Scr.Home -> Home(vm); is Scr.OnPhoto -> key(s.p) { PhotoScreen(vm, s.p) }; is Scr.OnPaper -> key(s.p) { PaperScreen(vm, s.p, s.kind) }; is Scr.OnDesign -> key(s.d.id) { DesignScreen(vm, s.d) }; Scr.Trials -> TrialScreen(vm); Scr.Settings -> SettingsScreen(vm) }
    vm.busy?.let { Busy(it) { vm.stop() } }
    vm.refused?.let { r -> Sheet({ vm.refused = null }) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon("shield", color = C.bad); T("قرار من Gemini", size = 17, bold = true) }; T(r, size = 14, color = C.soft, lines = 9); Go("حسنًا", Modifier.fillMaxWidth()) { vm.refused = null } } }
}
@Composable fun Busy(s: String, stop: () -> Unit) = Box(Modifier.fillMaxSize().background(Color(0xA00C1318)).clickable(false) {}, Alignment.BottomCenter) { Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(C.panel).padding(20.dp), Arrangement.spacedBy(14.dp)) { T(s, size = 16, bold = true, lines = 2); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), C.jade, C.high); Soft("إيقاف", Modifier.fillMaxWidth(), click = stop) } }

@Composable fun Home(vm: Vm) {
    var asPage by remember { mutableStateOf(false) }; val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) vm.open(it, asPage) }
    var news by remember { mutableStateOf(false) }; val draft = remember(vm.busy, vm.scr) { Draft.has(vm.c) }; val designs = remember(vm.scr, news) { Shelf.all(vm.c) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFF17463F), Color(0xFF142027), Color(0xFF3A3018)))).padding(22.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("مَرسم", color = C.gold, fontFamily = Reem, fontSize = 34.sp, fontWeight = FontWeight.Bold); T(if (vm.mode == Mode.GEMINI) "وضع Gemini" else "وضع الهاتف", size = 13, color = C.jade, bold = true) }
            T("حرّر الصور والمستندات والتصاميم على هاتفك", size = 14, color = C.soft, lines = 2); Spacer(Modifier.height(10.dp)); T(if (designs.isEmpty()) "لا تصاميم محفوظة بعد" else "التصاميم المحفوظة: ${designs.size}", size = 13)
        }
        vm.note?.let { Note(it, Modifier.padding(top = 10.dp), "إغلاق") { vm.note = null } }
        if (draft) Note("لديك صورة لم تُحفظ", Modifier.padding(top = 10.dp), "متابعة") { vm.resume() }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Tile("shield", "تجارب الأوامر والأداء", Modifier.weight(1f)) { vm.scr = Scr.Trials }; Tile("gear", "الإعدادات", Modifier.weight(1f)) { vm.scr = Scr.Settings } }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Tile("layers", "تصميم وقوالب", Modifier.weight(1f)) { news = true }; Tile("page", "مستند مصوَّر", Modifier.weight(1f)) { asPage = true; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
        Spacer(Modifier.height(10.dp)); Go("افتح صورة", Modifier.fillMaxWidth().height(62.dp), "photo") { asPage = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; Spacer(Modifier.height(14.dp))
    }
    if (news) DesignPicker(vm, designs) { news = false }
}
@Composable fun Tile(icon: String, s: String, m: Modifier = Modifier, click: () -> Unit) = Column(m.height(104.dp).clip(RoundedCornerShape(22.dp)).background(C.panel).clickable(role = Role.Button, onClick = click).padding(16.dp), Arrangement.SpaceBetween) { Icon(icon, Modifier.size(26.dp), C.gold); T(s, size = 14, bold = true, lines = 2) }

@Composable fun SettingsScreen(vm: Vm) {
    BackHandler { vm.scr = Scr.Home }; var key by remember { mutableStateOf("") }; var has by remember { mutableStateOf(Key.has(vm.c)) }; var said by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Top("الإعدادات", if (has) "مفتاح Gemini مضاف" else "بلا مفتاح", Modifier.padding(horizontal = 0.dp)); (said ?: vm.note)?.let { Note(it) }
        Spacer(Modifier.weight(1f)); T("مفتاح Gemini", size = 16, bold = true); T("يُحفظ مقفلًا بقفل هاتفك، ولا يُرسل إلا إلى Google. قراءة النص وتحليل العناصر متاحان في الحد المجاني، أما إعادة بناء الخلفية بـGemini فتتطلب حسابًا مدفوعًا (نحو 0.07 دولار للصورة حسب صفحة أسعار Google في ديسمبر 2026).", size = 13, color = C.soft, lines = 7); Spacer(Modifier.height(10.dp))
        Field(key, "ألصق المفتاح هنا", secret = true) { key = it }; Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { if (has) Soft("حذف المفتاح", Modifier.weight(1f), "bin", warn = true) { Key.clear(vm.c); has = false; said = "حُذف المفتاح" }
            Go("تجربة وحفظ", Modifier.weight(1.4f), on = key.length > 10) { val k = key.trim(); vm.run("تجربة المفتاح") { val w = Gemini({ k }).test(); if (w == null) { Key.save(vm.c, k); has = true; key = ""; said = "المفتاح صحيح وحُفظ" } else said = w.say } } }
        Spacer(Modifier.height(16.dp)); T("وضع العمل المعتاد", size = 14, bold = true); Spacer(Modifier.height(8.dp)); Seg(Mode.entries.map { it to it.say }, vm.mode) { vm.mode(it) }; Spacer(Modifier.height(16.dp)); Soft("رجوع", Modifier.fillMaxWidth(), "back") { vm.scr = Scr.Home }; Spacer(Modifier.height(14.dp))
    }
}
@Composable fun Field(v: String, hint: String, m: Modifier = Modifier, secret: Boolean = false, lines: Int = 1, set: (String) -> Unit) = Box(m.fillMaxWidth().clip(round).background(C.high).padding(horizontal = 14.dp, vertical = 15.dp)) { if (v.isEmpty()) T(hint, size = 15, color = C.soft)
    androidx.compose.foundation.text.BasicTextField(v, set, Modifier.fillMaxWidth(), textStyle = androidx.compose.ui.text.TextStyle(color = C.ink, fontSize = 15.sp, fontFamily = Alex, textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrRtl), singleLine = lines == 1, maxLines = lines, cursorBrush = androidx.compose.ui.graphics.SolidColor(C.jade), visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None) }
