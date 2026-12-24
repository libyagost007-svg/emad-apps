package ly.emad.laqta

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    val vm: Vm by viewModels()
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(0), androidx.activity.SystemBarStyle.dark(0))
        if (b == null) take(intent) else b.getString("project")?.let { if (vm.p == null) vm.open(it) }
        setContent { LaqtaTheme { Box(Modifier.fillMaxSize().background(C.bg)) { Screens(vm) } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); take(i) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); vm.p?.let { o.putString("project", it.id) } }
    override fun onStart() { super.onStart(); visible = true; vm.visible = true; getSystemService(android.app.NotificationManager::class.java).cancel(2) }
    override fun onStop() { visible = false; vm.visible = false; vm.photo.keep(); super.onStop() }
    /** Pictures and videos sent here from the gallery or another app. */
    private fun take(i: Intent) {
        val id = i.getStringExtra("export"); if (id != null) { if (vm.p == null) vm.open(id); return }
        val us = when (i.action) { Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)); Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList<Uri>(); else -> return }
        if (us.isEmpty()) { vm.tell("لم يصل أي ملف"); return }
        if (vm.p != null) vm.leave()
        if (us.size == 1 && (contentResolver.getType(us[0]) ?: i.type ?: "").startsWith("image/")) vm.photo.open(us[0]) else vm.newVideo(us.take(30))
    }
    companion object { @Volatile var visible = false }
}

@Composable fun Screens(vm: Vm) {
    KeyboardLeaves()
    when (vm.screen) { Screen.Home -> Home(vm); Screen.Video -> VideoScreen(vm); Screen.Photo -> PhotoScreen(vm); Screen.Card -> CardScreen(vm); Screen.About -> About(vm) }
    vm.busy?.let { Box(Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }, Alignment.Center) { Column(Modifier.clip(round).background(C.panel).padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { CircularProgressIndicator(color = C.ember); T(it, size = 14) } } ; BackHandler {} }
    vm.say?.let { Box(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp), Alignment.TopCenter) { Box(Modifier.clip(round).background(C.gold).clickable { vm.say = null }.padding(horizontal = 16.dp, vertical = 11.dp)) { T(it, size = 13, color = Color(0xFF2A1512), bold = true, lines = 4) } } }
}

val anyMedia = PickVisualMediaRequest(PickVisualMedia.ImageAndVideo); val onlyPhoto = PickVisualMediaRequest(PickVisualMedia.ImageOnly)

@Composable fun Home(vm: Vm) {
    val c = LocalContext.current; LaunchedEffect(Unit) { vm.home() }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { if (it.isNotEmpty()) vm.newVideo(it) }
    var card by remember { mutableStateOf(false) }; val pickOne = rememberLauncherForActivityResult(PickVisualMedia()) { u -> if (u != null) { vm.cardMode = card; vm.photo.open(u) } }
    var menu by remember { mutableStateOf<Project?>(null) }; var gone by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Top("لقطة", when (val n = vm.projects.size) { 0 -> "لا مشاريع بعد"; 1 -> "مشروع واحد"; 2 -> "مشروعان"; in 3..10 -> "$n مشاريع"; else -> "$n مشروعًا" })
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(round).background(C.panel).padding(14.dp), Arrangement.SpaceBetween) {
            Column { T("المساحة المتاحة", size = 12, color = C.soft); T(Sums.mb(vm.free), size = 16, bold = true) }
            Column { T("آخر حفظ", size = 12, color = C.soft); T(vm.projects.firstOrNull()?.let { ago(it.savedAt) } ?: "لا يوجد", size = 16, bold = true) }
            Column(Modifier.clip(round).clickable { vm.screen = Screen.About }.padding(horizontal = 6.dp)) { T("حول التطبيق", size = 12, color = C.soft); T("التراخيص", size = 14, color = C.gold, bold = true) }
        }
        val b = vm.broken; if (b != null) Note("توقّف التصدير قبل أن يكتمل. مشروعك محفوظ كما تركته.", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), "فتح المشروع") { vm.broken = null; vm.open(b) }
        if (remember(vm.projects) { vm.photo.session.exists() }) Note("لديك صورة لم تُحفظ بعد.", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), "متابعة") { vm.photo.resume() }
        if (vm.free in 1..(500L * 1048576)) Note("المساحة المتاحة قليلة، وقد لا يكتمل تصدير الفيديو.", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
        if (vm.projects.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { Icon("film", Modifier.size(56.dp), C.line); T("ابدأ من الأزرار في الأسفل", color = C.soft, size = 14); T("يبقى الأصل كما هو، وكل حفظ ملف جديد", color = C.soft, size = 12) } }
        else LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f).padding(horizontal = 16.dp), contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(vm.projects, { it.id }) { p ->
                val im by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, p.savedAt) { value = withContext(Dispatchers.IO) { Store.coverBitmap(c, p.id)?.asImageBitmap() } }
                Box(Modifier.aspectRatio(.75f).clip(round).background(C.high).clickable { vm.open(p.id) }) {
                    im?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) { T(p.name, size = 12, bold = true); T(Sums.clock(remember(p) { Timeline(p).total }), size = 11, color = C.gold) }
                    Round("more", "خيارات ${p.name}", Modifier.align(Alignment.TopEnd).padding(4.dp), size = 36.dp) { gone = false; menu = p }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Go("فيديو جديد", Modifier.fillMaxWidth().height(60.dp), "video") { pickMany.launch(anyMedia) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("تعديل صورة", Modifier.weight(1f), "photo") { card = false; pickOne.launch(onlyPhoto) }; Soft("بطاقة بضاعة", Modifier.weight(1f), "tag") { card = true; pickOne.launch(onlyPhoto) } }
        }
    }
    menu?.let { p -> BackHandler { menu = null }; Sheet({ menu = null }) {
        var n by remember { mutableStateOf(p.name) }; T(if (gone) "حذف «${p.name}»؟" else "المشروع", size = 16, bold = true)
        if (gone) { T("تُحذف نسخة المشروع من التطبيق. تبقى مقاطعك الأصلية وما صدّرته في المعرض.", color = C.soft, lines = 3); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("حذف", Modifier.weight(1f), "bin", warn = true) { Store.delete(c, p.id); menu = null; vm.home() }; Soft("رجوع", Modifier.weight(1f)) { gone = false } } }
        else { Field(n, "اسم المشروع") { n = it.take(40) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("حذف المشروع", Modifier.weight(1f), "bin", warn = true) { gone = true }; Go("حفظ الاسم", Modifier.weight(1f), on = n.isNotBlank()) { runCatching { Store.save(c, p.copy(name = n.trim())) }; menu = null; vm.home() } } }
    } }
}

fun ago(t: Long): String { val m = (System.currentTimeMillis() - t) / 60000; return when { m < 1 -> "الآن"; m < 60 -> "قبل $m د"; m < 1440 -> "قبل ${m / 60} س"; else -> "قبل ${m / 1440} ي" } }

/** How many text boxes are on the screen. */
private val fields = mutableIntStateOf(0)
/** When the last box goes while the keyboard is still rising, Android leaves the keyboard over the buttons: ask again until it is down. */
@Composable private fun KeyboardLeaves() { val v = androidx.compose.ui.platform.LocalView.current; val none = fields.intValue == 0; var used by remember { mutableStateOf(false) }
    LaunchedEffect(none) { if (!none) used = true else if (used) { used = false; repeat(4) { delay(300); (v.context as? android.app.Activity)?.let { a -> androidx.core.view.WindowCompat.getInsetsController(a.window, v).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) } } } } }
@Composable fun Field(v: String, hint: String, m: Modifier = Modifier, single: Boolean = true, set: (String) -> Unit) { DisposableEffect(Unit) { fields.intValue++; onDispose { fields.intValue-- } }; androidx.compose.foundation.text.BasicTextField(v, set, m.fillMaxWidth().clip(round).background(C.bg).padding(horizontal = 14.dp, vertical = 13.dp), singleLine = single, maxLines = if (single) 1 else 3,
    textStyle = androidx.compose.ui.text.TextStyle(color = C.ink, fontFamily = Alex, fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp)), cursorBrush = androidx.compose.ui.graphics.SolidColor(C.ember)) { f -> Box { if (v.isEmpty()) T(hint, size = 15, color = C.soft); f() } } }

@Composable fun About(vm: Vm) {
    val c = LocalContext.current; BackHandler { vm.screen = Screen.Home }; var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Top("حول «لقطة»", "الإصدار 1.0")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(10.dp)) {
            if (open == null) {
                T("يعمل التعديل كله داخل هاتفك، ولا يُرسل أي ملف إلى الإنترنت. يتصل التطبيق بالإنترنت لتنزيل محرك كتابة الكلام فقط، وعندما تطلبه.", color = C.soft, lines = 6); T("مكونات مفتوحة المصدر", size = 15, bold = true)
                for (f in remember { c.assets.list("licenses")!!.sorted() }) Soft(f.removeSuffix(".txt"), Modifier.fillMaxWidth(), h = 46.dp) { open = f }
            } else androidx.compose.material3.Text(remember(open) { c.assets.open("licenses/$open").use { it.readBytes().decodeToString() } }, color = C.soft, fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp), style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
        }
        Soft("رجوع", Modifier.fillMaxWidth().padding(16.dp)) { if (open != null) open = null else vm.screen = Screen.Home }
    }
}
@Composable fun askNotify(): () -> Unit { val c = LocalContext.current; val l = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return { if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) l.launch(Manifest.permission.POST_NOTIFICATIONS) } }
