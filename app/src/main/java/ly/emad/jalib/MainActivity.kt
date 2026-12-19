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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    var shared by mutableStateOf<String?>(null)   // رابط وصل بالمشاركة
    var unlocked by mutableStateOf(false)

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != 0)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { AppTheme { Root(this) } }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }

    private fun handle(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> findUrl(t)?.let { shared = it; tab = 0; page = null } }
        if (i.hasExtra("tab")) { tab = i.getIntExtra("tab", 0); page = null }
    }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) unlocked = false }

    /** قفل المكتبة بالبصمة (أو رمز القفل لو ما فيه بصمة). */
    fun unlock(ok: () -> Unit) {
        if (!Prefs.lock || unlocked) { ok(); return }
        val strong = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = BiometricManager.from(this).canAuthenticate(strong)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) { unlocked = true; ok(); return }
        val p = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { unlocked = true; ok() }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("فتح مكتبة جالب").setSubtitle("المكتبة مقفولة بالبصمة").setAllowedAuthenticators(strong).build())
    }
}

@Composable
private fun Root(a: MainActivity) {
    LaunchedEffect(a.tab) { if (a.tab == 2 && Prefs.lock && !a.unlocked) a.unlock {} }
    BackHandler(a.page != null || a.tab != 0) { if (a.page != null) a.page = if (a.page == "accounts") "settings" else null else a.tab = 0 }
    Box(Modifier.fillMaxSize().background(Snow)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(a)
            Box(Modifier.weight(1f)) {
                AnimatedContent(a.tab, transitionSpec = { fadeIn(tween()) + slideInVertically { it / 24 } togetherWith fadeOut(tween(120)) }, label = "tab") { t ->
                    when (t) {
                        0 -> HomeScreen(a)
                        1 -> QueueScreen(a)
                        2 -> if (!Prefs.lock || a.unlocked) LibraryScreen(a) else Locked(a)
                        else -> ConvertScreen(a)
                    }
                }
            }
            BottomBar(a)
        }
        AnimatedVisibility(a.page != null, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
            Box(Modifier.fillMaxSize().background(Snow)) {
                when (a.page) {
                    "settings" -> SettingsScreen(a)
                    "accounts" -> AccountsScreen(a)
                    "player" -> a.playing?.let { PlayerScreen(it) { a.page = null } }
                }
            }
        }
    }
}

@Composable
private fun TopBar(a: MainActivity) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Royal), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Download, null, tint = Snow, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("جالب", color = Royal, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (Prefs.lock) Icon(Icons.Rounded.Lock, "المكتبة مقفولة", tint = Muted, modifier = Modifier.padding(end = 14.dp).size(22.dp))
        Icon(Icons.Rounded.Settings, "الإعدادات", tint = Muted, modifier = Modifier.size(26.dp).press { a.page = "settings" })
    }
}

@Composable
private fun BottomBar(a: MainActivity) {
    val active = Queue.jobs.count { it.active }
    Column(Modifier.fillMaxWidth().background(Snow)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            NavItem("تحميل", Icons.Rounded.Download, a.tab == 0) { a.tab = 0 }
            NavItem("الطابور", Icons.AutoMirrored.Rounded.List, a.tab == 1, badge = active) { a.tab = 1 }
            NavItem("المكتبة", Icons.Rounded.VideoLibrary, a.tab == 2) { a.tab = 2 }
            NavItem("تحويل", Icons.Rounded.Transform, a.tab == 3) { a.tab = 3 }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, sel: Boolean, badge: Int = 0, onClick: () -> Unit) {
    Column(Modifier.width(76.dp).semantics { contentDescription = label }.press(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(Modifier.clip(RoundedCornerShape(50)).background(if (sel) Ice else Snow).padding(horizontal = 16.dp, vertical = 4.dp)) {
                Icon(icon, null, tint = if (sel) Royal else Muted, modifier = Modifier.size(24.dp))
            }
            if (badge > 0) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Royal), contentAlignment = Alignment.Center) {
                Text("$badge", color = Snow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(label, fontSize = 12.sp, color = if (sel) Royal else Muted, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Locked(a: MainActivity) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Ice), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Fingerprint, null, tint = Royal, modifier = Modifier.size(46.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("المكتبة مقفولة", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("افتحها بالبصمة", color = Muted)
        Spacer(Modifier.height(20.dp))
        BigButton("فتح", Icons.Rounded.LockOpen, Modifier.width(180.dp)) { a.unlock {} }
    }
}
