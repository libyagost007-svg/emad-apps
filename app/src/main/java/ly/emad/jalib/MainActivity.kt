package ly.emad.jalib

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {
    var tab by mutableIntStateOf(0)
    var page by mutableStateOf<String?>(null)     // صفحة فوق التبويبات: settings / accounts / player
    var playing by mutableStateOf<Rec?>(null)
    var mixPhotos by mutableStateOf<List<Rec>>(emptyList())   // صور «إضافة موسيقى»
    var shared by mutableStateOf<String?>(null)   // رابط وصل بالمشاركة
    var loginSite by mutableStateOf<String?>(null) // دخول طلبته شاشة الجلب (مثلاً ريل إنستقرام مقيّد)
    var afterLogin by mutableIntStateOf(0)        // يزيد لما الدخول يكمل، فالشاشة تعاود الجلب وحدها
    var unlocked by mutableStateOf(false)
    var offer by mutableStateOf<List<String>>(emptyList())   // روابط لقيناها في الحافظة: نسألوا «نحمله؟»
    @Volatile var unlockAsks = 0                 // للاختبار: كم مرة طلبنا البصمة
    @Volatile var visiblePages: List<Int> = emptyList()   // للاختبار: الصفحات الباينة على الشاشة توا

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        // لو أندرويد سكّر جالب وأنت في شاشة ثانية (مثلاً تختار مجلد الحالات)، يرجعك لنفس الصفحة
        s?.let { b -> tab = b.getInt("tab", 0); page = b.getString("page")?.takeIf { it != "player" && it != "login" && it != "mix" } }
        if (s == null) handle(intent)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != 0)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { AppTheme { Root(this) } }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("tab", tab); o.putString("page", page) }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }

    private fun handle(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> findUrls(t).takeIf { it.isNotEmpty() }?.let { shared = it.joinToString(" "); tab = 0; page = null } }
        if (i.hasExtra("tab")) { tab = i.getIntExtra("tab", 0); page = null }
    }

    override fun onStart() {
        super.onStart()
        // المحرك الدافي: يشتغل وجالب قدامك بس، ويتسكّر في onStop
        // بعد ثانيتين: ما يزاحمش فتح الشاشة، ولو سكّرت جالب على طول ما يشتغلش أصلًا
        Warm.wanted = true
        kotlin.concurrent.thread(name = "warm") { Thread.sleep(2000); if (Warm.wanted) Warm.start(this) }
        // حفظ الحالات الجديدة لما يتفتح جالب (لو الخيار شغّال): قراءة مجلد وحدة، بلا شغل في الخلفية
        if (Prefs.statusAuto && Prefs.statusTrees.isNotEmpty()) kotlin.concurrent.thread(name = "statuses") {
            val n = runCatching { Statuses.saveNew(this) }.getOrDefault(0)
            if (n > 0) runOnUiThread { android.widget.Toast.makeText(this, "حُفظت $n حالة جديدة في ألبوم «جالب حالات»", android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    /** أندرويد يخلي جالب يقرا الحافظة بس لما تكون نافذته قدامك: نشيكوا مرة لما يجي للمقدمة، بلا أي مراقبة في الخلفية. */
    fun checkClipboard() {
        val t = runCatching { getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull() ?: return
        val urls = findUrls(t).filter { it.startsWith("http") }
        if (urls.isEmpty()) return
        val key = urls.joinToString(" ")
        if (key == Prefs.lastClip) return          // نفس الرابط ما نسألوش عليه مرتين
        Prefs.lastClip = key
        offer = urls
        // نبداو نجيبوا بياناته وهو يقرا السؤال: لما يقول نعم تبان الخيارات على طول (جلب واحد، وبس والتطبيق قدامه)
        if (urls.size == 1) Engine.prefetch(this, urls[0])
        if (page == null || page == "player") { page = null; tab = 0 }
    }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) { unlocked = false; Warm.wanted = false; Warm.stop() } }

    /** قفل المكتبة بالبصمة (أو رمز القفل لو ما فيه بصمة). */
    fun unlock(ok: () -> Unit) {
        unlockAsks++
        if (!Prefs.lock || unlocked) { ok(); return }
        val strong = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = BiometricManager.from(this).canAuthenticate(strong)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) { unlocked = true; ok(); return }
        val p = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { unlocked = true; ok() }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("فتح مكتبة جالب").setSubtitle("المكتبة مقفلة بالبصمة").setAllowedAuthenticators(strong).build())
    }
}

@Composable
private fun Root(a: MainActivity) {
    LaunchedEffect(a.tab) { if (a.tab == 2 && Prefs.lock && !a.unlocked) a.unlock {} }
    val win = androidx.compose.ui.platform.LocalWindowInfo.current
    LaunchedEffect(win.isWindowFocused) { if (win.isWindowFocused) a.checkClipboard() }
    BackHandler(a.page != null || a.tab != 0) { if (a.page != null) a.page = if (a.page == "accounts") "settings" else null else a.tab = 0 }
    // التبويبات تتبدل بالسحب كمان: الصفحة تمشي مع الصبع، والتبويب يتحسب بس لما توقف الصفحة
    val pager = rememberPagerState(initialPage = a.tab) { TABS }
    val focus = LocalFocusManager.current
    LaunchedEffect(a.tab) { if (pager.targetPage != a.tab) pager.animateScrollToPage(a.tab) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { a.tab = it } }
    LaunchedEffect(pager) { snapshotFlow { pager.isScrollInProgress }.collect { if (it) focus.clearFocus() } }
    LaunchedEffect(pager) { snapshotFlow { pager.layoutInfo.visiblePagesInfo.map { it.index } }.collect { a.visiblePages = it } }
    Box(Modifier.fillMaxSize().background(Snow)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(a)
            // يكفي تسحب ثلث الشاشة (أو سحبة سريعة) باش يكمّل للتبويب، زي باقي تطبيقاتك
            HorizontalPager(pager, Modifier.weight(1f).semantics { contentDescription = "صفحات جالب" }, userScrollEnabled = a.page == null,
                beyondViewportPageCount = 0, key = { it }, flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.33f)) { t ->
                Box(Modifier.fillMaxSize()) {
                    when (t) {
                        0 -> HomeScreen(a)
                        1 -> QueueScreen(a)
                        2 -> if (!Prefs.lock || a.unlocked) LibraryScreen(a) else Locked(a)
                        else -> ConvertScreen(a)
                    }
                }
            }
            BottomBar(a, pager)
        }
        AnimatedVisibility(a.page != null, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
            Box(Modifier.fillMaxSize().background(Snow)) {
                when (a.page) {
                    "settings" -> SettingsScreen(a)
                    "accounts" -> AccountsScreen(a)
                    "login" -> sitesList.firstOrNull { it.key == a.loginSite }?.let { st ->
                        LoginPage(st, "لا يعرض إنستقرام هذا الريل إلا لحساب مسجّل. سجّل الدخول مرة واحدة، وسيعود جالب تلقائيًا ويجلبه. تكتب كلمة المرور في صفحة إنستقرام نفسها.") { ok ->
                            a.page = null; if (ok) a.afterLogin++
                        }
                    }
                    "player" -> a.playing?.let { PlayerScreen(it, onMusic = { r -> a.mixPhotos = listOf(r); a.page = "mix" }) { a.page = null } }
                    "mix" -> MixScreen(a)
                    "statuses" -> StatusesScreen(a)
                }
            }
        }
    }
}

const val TABS = 4

@Composable
private fun TopBar(a: MainActivity) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Royal), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Download, null, tint = Snow, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("جالب", color = Royal, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (Prefs.lock) Icon(Icons.Rounded.Lock, "المكتبة مقفلة", tint = Muted, modifier = Modifier.padding(end = 14.dp).size(22.dp))
        Icon(Icons.Rounded.Settings, "الإعدادات", tint = Muted, modifier = Modifier.size(26.dp).press { a.page = "settings" })
    }
}

@Composable
private fun BottomBar(a: MainActivity, pager: PagerState) {
    val active = Queue.jobs.count { it.active }
    // مكان الصفحة الحالي (رقم عشري): الحبة الزرقا تمشي معاه بين الأزرار وأنت تسحب
    val pos by remember { derivedStateOf { (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, TABS - 1f) } }
    val centers = remember { mutableStateListOf(*Array(TABS) { -1f }) }
    val d = LocalDensity.current
    Column(Modifier.fillMaxWidth().background(Snow)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)) {
            if (centers.none { it < 0f }) {
                val i = pos.toInt().coerceAtMost(TABS - 2); val f = pos - i
                val x = centers[i] + (centers[i + 1] - centers[i]) * f
                // من اليسار مباشرة (مش من البداية): الواجهة عربية والإحداثيات بالبكسل من اليسار
                Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((x - with(d) { 28.dp.toPx() }).roundToInt(), 0) }
                    .size(56.dp, 32.dp).clip(RoundedCornerShape(50)).background(Ice))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val labels = listOf("تحميل", "الطابور", "المكتبة", "تحويل")
                val icons = listOf(Icons.Rounded.Download, Icons.AutoMirrored.Rounded.List, Icons.Rounded.VideoLibrary, Icons.Rounded.AudioFile)
                for (k in 0 until TABS) {
                    val w = (1f - abs(pos - k)).coerceIn(0f, 1f)
                    NavItem(labels[k], icons[k], w, if (k == 1) active else 0,
                        Modifier.onGloballyPositioned { c -> val v = c.positionInParent().x + c.size.width / 2f; if (centers[k] != v) centers[k] = v }) { a.tab = k }
                }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, w: Float, badge: Int, modifier: Modifier, onClick: () -> Unit) {
    val sel = w > .5f
    val tint = lerp(Muted, Royal, w)
    Column(modifier.width(76.dp).semantics { contentDescription = label; selected = sel }.press(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            }
            if (badge > 0) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Royal), contentAlignment = Alignment.Center) {
                Text("$badge", color = Snow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(label, fontSize = 12.sp, color = tint, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Locked(a: MainActivity) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Ice), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Fingerprint, null, tint = Royal, modifier = Modifier.size(46.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("المكتبة مقفلة", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("افتحها بالبصمة", color = Muted)
        Spacer(Modifier.height(20.dp))
        BigButton("فتح", Icons.Rounded.LockOpen, Modifier.width(180.dp)) { a.unlock {} }
    }
}
