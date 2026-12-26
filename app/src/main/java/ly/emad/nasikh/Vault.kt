package ly.emad.nasikh

import android.app.Activity
import android.app.DatePickerDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** «مستنداتي الخاصة»: مستندات في مجلد وحدها، ما تظهرش في المكتبة ولا البحث، مقفولة ببصمته ولا بقفل الهاتف. */
object Vault {
    val docs = mutableStateListOf<Doc>()
    lateinit var root: File
    var unlocked by mutableStateOf(false)
    /** التلفون ما عليهش قفل أصلا: نفتحوا، ونقولوله يحط قفل. */
    var noLock by mutableStateOf(false)
    /** فتحنا شاشة من النظام (اختيار مكان النسخة): ما نقفلوش لما التطبيق يختفي ورا. */
    @Volatile var hold = false
    val CATS = listOf("الهوية", "السيارة", "الشهادات", "العقود", "أخرى")

    fun owns(d: Doc) = ::root.isInitialized && d.dir.parentFile?.absolutePath == root.absolutePath
    fun create(mode: Mode): Doc { val t = System.currentTimeMillis(); return Doc(t.toString(36), File(root, t.toString(36)).apply { mkdirs() }, t).also { it.mode = mode } }
    fun lock() { if (hold) return; unlocked = false }

    private var pending: Job? = null
    /** أي تغيير في المستندات الخاصة: نحدّثوا النسخة في درايف بعد شوية (مرة وحدة لو التغييرات ورا بعض). */
    fun changed() { if (!Backup.on) return; pending?.cancel(); pending = Engine.scope.launch { delay(Backup.WAIT); if ((docs.flatMap { it.pages }).all { it.done }) Backup.sync() else changed() } }

    /** ننقلوا مستند بين العادية والخاصة. نرجعوا المستند الجديد (نفس الصفحات، مكان ثاني). */
    fun move(d: Doc, toVault: Boolean): Doc? {
        if (owns(d) == toVault || d.pages.any { !it.done }) return null
        val dest = File(if (toVault) root else d.dir.parentFile!!.parentFile!!.let { File(it, "docs") }, d.dir.name)
        if (dest.exists() || !d.dir.renameTo(dest)) return null
        val n = runCatching { Store.load(dest) }.getOrNull() ?: return null
        Store.docs.remove(d); docs.remove(d)
        if (toVault) { docs.add(0, n); if (n.category.isEmpty()) guess(n); Store.save(n) } else { Store.docs.add(0, n); n.due?.let { id -> Muhla.items.firstOrNull { it.id == id }?.let { Muhla.remove(it) } }; n.due = null; n.category = ""; Store.save(n); changed() }
        return n
    }

    /** القسم من نوع الوثيقة: الجواز والبطاقة والرخصة للهوية، ورخصة السيارة والتأمين للسيارة. */
    fun guess(d: Doc) {
        val t = d.pages.mapNotNull { it.text }.flatMap { it.lines() }; if (t.isEmpty()) return
        val k = Expiry.read(t, Muhla.today()).kind
        d.category = when (k) { 1, 2, 4 -> "الهوية"; 0, 3 -> "السيارة"; else -> { val n = Namer.norm(t.joinToString(" ")); if (n.contains("شهاده") || n.contains("certificate")) "الشهادات" else if (n.contains("عقد") || n.contains("contract")) "العقود" else "أخرى" } }
    }

    fun clear() { docs.toList().forEach { it.dir.deleteRecursively() }; docs.clear() }
}

/** طلب البصمة ولا قفل الهاتف، بشاشة النظام نفسها. */
@Composable fun rememberAuth(): (String, () -> Unit) -> Unit {
    val ctx = LocalContext.current; var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val old = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) after?.invoke(); after = null }
    return { title, ok ->
        val km = ctx.getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isDeviceSecure) { Vault.noLock = true; ok() }
        else if (Build.VERSION.SDK_INT >= 29) {
            Vault.noLock = false
            val b = BiometricPrompt.Builder(ctx).setTitle(title).setSubtitle("بصمتك أو قفل الهاتف")
            if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
            try {
                b.build().authenticate(CancellationSignal(), ctx.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { ok() }
                    override fun onAuthenticationError(code: Int, msg: CharSequence) { if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) Nav.say(msg.toString(), true) }
                })
            } catch (e: Exception) {
                // شاشة البصمة ما اشتغلتش: نطلبوا قفل الهاتف بالطريقة القديمة
                android.util.Log.e("nasikh", "auth", e)
                @Suppress("DEPRECATION") val i = km.createConfirmDeviceCredentialIntent(title, "قفل الهاتف"); if (i == null) Nav.say("تعذّر طلب قفل الهاتف", true) else { after = ok; old.launch(i) }
            }
        } else { @Suppress("DEPRECATION") val i = km.createConfirmDeviceCredentialIntent(title, "قفل الهاتف"); if (i == null) ok() else { after = ok; old.launch(i) } }
    }
}

/** تبويب «مستنداتي الخاصة». */
@Composable fun VaultTab() { if (Vault.unlocked) VaultOpen() else VaultLocked() }

@Composable private fun VaultLocked() {
    val auth = rememberAuth()
    run {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                Text("مستنداتي الخاصة", fontSize = 38.sp, lineHeight = 54.sp, fontWeight = FontWeight.Bold)
                Text("مقفلة، ولا تظهر في الصور ولا في المستندات", Modifier.padding(top = 4.dp), color = Mist, fontSize = 16.sp)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(150.dp).clip(CircleShape).background(Raised.copy(alpha = .7f)), Alignment.Center) { Icon(Icons.Rounded.Fingerprint, null, Modifier.size(76.dp), tint = Beam) }
            Text("افتح ببصمتك", Modifier.padding(top = 22.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("أو بقفل الهاتف (الرقم السري أو النمط)", Modifier.padding(top = 6.dp), color = Mist, textAlign = TextAlign.Center)
            WideButton("افتح", Icons.Rounded.LockOpen, Modifier.fillMaxWidth().padding(top = 26.dp)) { auth("افتح مستنداتك الخاصة") { Vault.unlocked = true } }
            Text("تُقفل تلقائيًا عند الخروج من التطبيق", Modifier.padding(top = 14.dp), color = Mist, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable private fun VaultOpen() {
    var cat by remember { mutableStateOf<String?>(null) }; val today = remember { Muhla.today() }
    val shown = Vault.docs.filter { cat == null || it.category.ifEmpty { "أخرى" } == cat }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 14.dp, 20.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(2) }, key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("مستنداتي الخاصة", Modifier.weight(1f), fontSize = 30.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold)
                    RoundIcon(Icons.Rounded.Lock, "اقفل الآن") { Vault.unlocked = false }
                }
                if (Vault.noLock) Text("لا يوجد قفل على الهاتف، لذا مستنداتك الخاصة غير محمية. أضف بصمة أو رقمًا سريًا للهاتف من الإعدادات", Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alarm.copy(alpha = .16f)).padding(14.dp), color = Alarm, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (Vault.docs.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    (listOf<String?>(null) + Vault.CATS).forEach { c ->
                        val on = cat == c
                        Text(c ?: "الكل", Modifier.press { cat = c }.clip(RoundedCornerShape(18.dp)).background(if (on) Paper else Raised).padding(horizontal = 12.dp, vertical = 6.dp), color = if (on) Night else Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
        items(shown, key = { it.id }) { d ->
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(Deep).press { Nav.go(Scr.Docu(d, false)) }.semantics(mergeDescendants = true) { contentDescription = "خاص: " + d.shownTitle }.padding(12.dp)) {
                d.pages.firstOrNull()?.let { Sheet(it, 300, Modifier.fillMaxWidth().aspectRatio(1.5f), 10.dp) }
                Text(d.shownTitle, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(d.category.ifEmpty { "أخرى" }, color = Mist, fontSize = 13.sp)
                Muhla.items.firstOrNull { it.id == d.due }?.let { Box(Modifier.padding(top = 6.dp)) { DueChip(it.day, today) } }
            }
        }
        if (Vault.docs.isEmpty()) item(span = { GridItemSpan(2) }, key = "empty") {
            Text("ضع هنا البطاقة والجواز والرخصة والشهادات والعقود. لا تظهر في المستندات العادية ولا في البحث", Modifier.fillMaxWidth().padding(vertical = 24.dp), color = Mist, textAlign = TextAlign.Center)
        }
        item(span = { GridItemSpan(2) }, key = "add") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WideButton("صوّر مستند خاص", Icons.Rounded.AddAPhoto, Modifier.fillMaxWidth()) { Nav.go(Scr.Cam(Vault.create(Store.docs.firstOrNull()?.mode ?: Mode.COLOR))) }
                Text("أو انقل مستندًا من «المستندات الممسوحة» عبر قائمته", Modifier.fillMaxWidth(), color = Mist, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        }
        item(span = { GridItemSpan(2) }, key = "drive") { DriveCard() }
    }
}

/** في شاشة المستند الخاص: القسم، والتنبيه قبل الانتهاء، والرجوع للعادية. */
@Composable fun VaultPanel(d: Doc) {
    val ctx = LocalContext.current; val today = remember { Muhla.today() }
    LaunchedEffect(d.suggestions) { if (d.category.isEmpty() && d.pages.any { it.text != null }) { Vault.guess(d); Store.save(d) } }
    val item = Muhla.items.firstOrNull { it.id == d.due }
    fun link(day: Long, kind: Int) {
        val it = Muhla.create(kind, d.shownTitle, day); Muhla.put(ctx, it, null); d.due = it.id; Store.save(d); Nav.say("سننبّهك قبل انتهائها")
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Deep).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp), tint = Beam); Spacer(Modifier.width(8.dp)); Text("مستند خاص", color = Beam, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Vault.CATS.forEach { c ->
                val on = d.category.ifEmpty { "أخرى" } == c
                Text(c, Modifier.press { d.category = c; Store.save(d) }.semantics { contentDescription = "قسم: $c" + if (on) "، مختار" else "" }.clip(RoundedCornerShape(16.dp)).background(if (on) Paper else Raised).padding(horizontal = 10.dp, vertical = 6.dp), color = if (on) Night else Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised).press {
            if (item != null) { Muhla.remove(item); d.due = null; Store.save(d); Nav.say("لن ننبّهك عليها بعد الآن") }
            else {
                val lines = d.pages.mapNotNull { it.text }.flatMap { it.lines() }; val f = Expiry.read(lines, today)
                if (f.day != Long.MIN_VALUE) link(f.day, if (f.kind == Expiry.OTHER) Expiry.OTHER else f.kind)
                else { val s = LocalDate.ofEpochDay(today + 365); DatePickerDialog(ctx, { _, y, m, dd -> link(LocalDate.of(y, m + 1, dd).toEpochDay(), f.kind) }, s.year, s.monthValue - 1, s.dayOfMonth).apply { setTitle("تاريخ الانتهاء") }.show(); Nav.say("لم أجد التاريخ في الورقة. اختره", true) }
            }
        }.semantics(mergeDescendants = true) { contentDescription = "نبّهني قبل انتهائها"; stateDescription = if (item != null) "مفعّل" else "متوقف" }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("نبّهني قبل انتهائها", fontWeight = FontWeight.Bold)
                Text(if (item != null) "تنتهي ${Expiry.fmt(item.day)}، في «صلاحية وثائق»" else "نقرأ التاريخ من الورقة ونربطها بـ«صلاحية وثائق»", color = Mist, fontSize = 13.sp)
            }
            Box(Modifier.size(50.dp, 30.dp).clip(RoundedCornerShape(15.dp)).background(if (item != null) Beam else Night).padding(4.dp), if (item != null) Alignment.CenterStart else Alignment.CenterEnd) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (item != null) Night else Mist)) }
        }
        WideButton("أعده إلى المستندات العادية", Icons.Rounded.LockOpen, Modifier.fillMaxWidth(), primary = false) {
            val n = Vault.move(d, false); if (n == null) Nav.say("انتظر حتى تكتمل معالجة الصفحات", true) else { Nav.home(); Nav.say("أُعيد إلى المستندات العادية") }
        }
    }
}

/** النسخة المشفرة على درايف: تشغيل، حالة، نسخ توا، إيقاف، ورجوع نسخة. */
@Composable fun DriveCard() {
    val ctx = LocalContext.current
    var ask by remember { mutableStateOf<String?>(null) } // "new" ولا "restore"
    var pickedRestore by remember { mutableStateOf<Uri?>(null) }; var pass by remember { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u: Uri? ->
        Vault.hold = false; val p = pass; pass = null
        if (u != null && p != null) Engine.scope.launchSafe({}) { Backup.start(ctx, u, p); Nav.say("تم حفظ النسخة المشفرة") }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? -> Vault.hold = false; if (u != null) { pickedRestore = u; ask = "restore" } }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(22.dp)).background(Deep).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudSync, null, Modifier.size(26.dp), tint = Beam); Spacer(Modifier.width(10.dp))
            Text("نسخة مشفرة على درايف", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        if (!Backup.on) {
            Text("ننسخ مستنداتك الخاصة فقط في ملف واحد على درايف، مشفّر بكلمة سر تختارها. يتحدّث تلقائيًا كلما أضفت أو عدّلت، ويمكنك استعادته في أي هاتف بكلمة السر نفسها.", color = Mist, fontSize = 14.sp, lineHeight = 21.sp)
            WideButton("شغّل النسخ على درايف", Icons.Rounded.CloudUpload, Modifier.fillMaxWidth()) { ask = "new" }
            WideButton("استعد نسخة من درايف", Icons.Rounded.CloudDownload, Modifier.fillMaxWidth(), primary = false) { Vault.hold = true; open.launch(arrayOf("*/*")) }
        } else {
            val busy = Backup.busy
            Text(Backup.fail ?: if (busy) "يتزامن…" else if (Backup.last > 0) "آخر نسخة: " + SimpleDateFormat("dd-MM-yyyy  h:mm a", Locale.US).format(Date(Backup.last)) + " · ${Backup.count} ${if (Backup.count == 1) "مستند" else "مستندات"}" else "لا توجد نسخة بعد",
                color = if (Backup.fail != null) Alarm else Mist, fontSize = 14.sp, fontWeight = if (Backup.fail != null) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.semantics { contentDescription = "حالة النسخة" })
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                WideButton("انسخ الآن", Icons.Rounded.Sync, Modifier.weight(1f), busy = busy) { Engine.scope.launchSafe({}) { Backup.sync() } }
                WideButton("إيقاف", Icons.Rounded.CloudOff, Modifier.weight(1f), primary = false) { Backup.stop(); Nav.say("توقّف النسخ، ويبقى الملف الموجود في درايف كما هو") }
            }
        }
    }
    if (ask != null) PasswordDialog(ask == "new", { ask = null; pickedRestore = null }) { p ->
        val mode = ask; ask = null
        if (mode == "new") { pass = p; Vault.hold = true; create.launch("ناسخ - مستنداتي الخاصة.nsk") }
        else { val u = pickedRestore; pickedRestore = null; if (u != null) Engine.scope.launchSafe({}) { val n = Backup.restore(ctx, u, p); Nav.say(if (n == 0) "النسخة فارغة أو أن كل مستنداتها موجودة" else "تمت استعادة $n ${if (n == 1) "مستند" else "مستندات"}") } }
    }
}

@Composable fun PasswordDialog(new: Boolean, dismiss: () -> Unit, ok: (String) -> Unit) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
    val good = if (new) a.length >= 6 && a == b else a.isNotEmpty()
    @Composable fun field(v: String, label: String, set: (String) -> Unit) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(14.dp)) {
            if (v.isEmpty()) Text(label, color = Mist)
            BasicTextField(v, set, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), textStyle = TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 18.sp), cursorBrush = SolidColor(Beam))
        }
    }
    AlertDialog(dismiss, containerColor = Deep,
        title = { Text(if (new) "كلمة سر النسخة" else "كلمة سر النسخة الموجودة في درايف", fontWeight = FontWeight.Bold) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (new) "6 حروف أو أرقام على الأقل. إن نسيتها فلن تُفتح النسخة في هاتف جديد، ولا نستطيع نحن فتحها." else "كلمة السر نفسها التي اخترتها عند تشغيل النسخ.", color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
            field(a, "كلمة السر") { a = it }
            if (new) { field(b, "أعد كتابة كلمة السر") { b = it }; if (b.isNotEmpty() && a != b) Text("الكلمتان غير متطابقتين", color = Alarm, fontSize = 13.sp) }
        } },
        confirmButton = { TextButton({ if (good) ok(a) }, enabled = good) { Text(if (new) "اختر مكانها في درايف" else "استعادة", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(dismiss) { Text("إلغاء") } })
}
