package ly.emad.nasikh

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Calendar
import java.util.UUID

/** وثيقة لها تاريخ انتهاء: رخصة، جواز، تأمين، بطاقة… */
class Item(val id: String, kind: Int, name: String, day: Long, val added: Long) {
    var kind by mutableIntStateOf(kind)
    var name by mutableStateOf(name)
    var day by mutableLongStateOf(day)
    /** التنبيهات اللي وصلت (30، 7، 0) باش ما تتكررش. */
    var sent: Set<String> = emptySet()
    val photo get() = File(Muhla.dir, "$id.jpg")
}

object Muhla {
    val items = mutableStateListOf<Item>()
    lateinit var dir: File
    private var ready = false
    /** قبل شهر، قبل أسبوع، ويوم الانتهاء. */
    val THRESH = listOf(30, 7, 0)
    fun today() = LocalDate.now().toEpochDay()

    fun init(c: Context) {
        if (ready) return; ready = true
        dir = File(c.filesDir, "muhla").apply { mkdirs() }
        runCatching {
            val a = JSONArray(File(dir, "items.json").readText())
            for (i in 0 until a.length()) { val o = a.getJSONObject(i)
                items.add(Item(o.getString("id"), o.getInt("kind"), o.getString("name"), o.getLong("day"), o.getLong("added")).also { it.sent = o.optJSONArray("sent")?.let { s -> List(s.length()) { k -> s.getString(k) }.toSet() } ?: emptySet() }) }
        }
    }
    fun save() {
        val a = JSONArray(); items.forEach { a.put(JSONObject().put("id", it.id).put("kind", it.kind).put("name", it.name).put("day", it.day).put("added", it.added).put("sent", JSONArray(it.sent.toList()))) }
        val t = File(dir, "items.tmp"); runCatching { t.writeText(a.toString()); t.renameTo(File(dir, "items.json")) }
    }
    /** التنبيهات اللي فاتت وقتها لحظة الحفظ ما تجيش (هو قدامها توا). */
    fun passed(day: Long, today: Long = today()) = THRESH.filter { day - today <= it }.map { it.toString() }.toSet()
    fun create(kind: Int, name: String, day: Long) = Item(UUID.randomUUID().toString().take(12), kind, name, day, System.currentTimeMillis())
    fun put(c: Context, it: Item, photo: File?) {
        if (photo != null && photo.exists()) runCatching { photo.copyTo(it.photo, true) }
        it.sent = passed(it.day); if (it !in items) items.add(it); save(); Remind.schedule(c)
    }
    fun remove(it: Item) { items.remove(it); it.photo.delete(); save(); }
    fun sorted() = items.sortedBy { it.day }
    fun clear() { items.toList().forEach { it.photo.delete() }; items.clear(); if (::dir.isInitialized) save() }
}

/** تنبيه مرة في اليوم (الساعة 9 الصبح تقريبا)، ويرجع يتسجّل بعد ما التلفون يطفي ويشعل. */
object Remind {
    const val CH = "muhla"
    const val ACTION = "ly.emad.nasikh.MUHLA_CHECK"

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); if (before(Calendar.getInstance())) add(Calendar.DAY_OF_YEAR, 1) }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pending(c))
    }
    fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(c, 7, Intent(c, RemindReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun text(it: Item, today: Long): String {
        val d = it.day - today; val date = Expiry.fmt(it.day)
        return when { d < 0 -> "انتهت يوم $date. جدّدها في أقرب وقت"; d == 0L -> "تنتهي اليوم ($date)"; else -> "تنتهي بعد ${Expiry.days(d)}، يوم $date" }
    }

    /** يبعث تنبيه لكل وثيقة وصلت لشهر، ولا أسبوع، ولا يوم الانتهاء. يرجع عدد التنبيهات. */
    fun check(c: Context, today: Long = Muhla.today()): Int {
        Muhla.init(c); var n = 0
        val nm = c.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CH, "تواريخ الانتهاء", NotificationManager.IMPORTANCE_HIGH).apply { description = "تنبيه قبل انتهاء الرخصة أو الجواز أو التأمين" })
        val can = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        var changed = false
        for (it in Muhla.items.toList()) {
            val d = it.day - today
            val due = Muhla.THRESH.filter { t -> d <= t }; if (due.isEmpty()) continue
            val fresh = due.filter { t -> t.toString() !in it.sent }; if (fresh.isEmpty()) continue
            // وحدة بس، الأقرب: لو فات أسبوع وما وصلش تنبيه الشهر، يكفي تنبيه الأسبوع
            if (can) {
                val open = PendingIntent.getActivity(c, it.id.hashCode(), Intent(c, MainActivity::class.java).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val b = NotificationCompat.Builder(c, CH).setSmallIcon(R.drawable.ic_notify).setContentTitle(it.name).setContentText(text(it, today))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text(it, today))).setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open).setAutoCancel(true).setColor(0xFF74D3FF.toInt())
                runCatching { NotificationManagerCompat.from(c).notify(it.id.hashCode(), b.build()); n++ }
            }
            it.sent = it.sent + due.map { t -> t.toString() }; changed = true
        }
        if (changed) Muhla.save()
        return n
    }
}

class RemindReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Remind.schedule(c)
        Remind.check(c)
    }
}

fun dueColor(d: Long) = when { d <= 30 -> Color(0xFFFF7A70); d <= 90 -> Color(0xFFFFBE5A); else -> Color(0xFF6EDCA0) }

@Composable fun DueChip(day: Long, today: Long) {
    val c = dueColor(day - today)
    Text(Expiry.left(day, today), Modifier.clip(RoundedCornerShape(20.dp)).background(c.copy(alpha = .16f)).border(1.5.dp, c, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 5.dp), color = c, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

/** التنبيهات مقفولة من التلفون: نقولوه ونفتحوله الإعدادات. */
@Composable fun rememberNotifyOk(): Pair<Boolean, () -> Unit> {
    val ctx = LocalContext.current; var ok by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    val life = (ctx as LifecycleOwner).lifecycle
    DisposableEffect(life) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) ok = NotificationManagerCompat.from(ctx).areNotificationsEnabled() }; life.addObserver(o); onDispose { life.removeObserver(o) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { g -> ok = g || NotificationManagerCompat.from(ctx).areNotificationsEnabled(); if (!g) ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    return ok to { if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** تبويب «صلاحية وثائق»: الوثائق مرتبة بالأقرب للانتهاء. */
@Composable fun MuhlaTab() {
    val today = remember { Muhla.today() }; val list = Muhla.sorted(); val (notifyOk, fixNotify) = rememberNotifyOk()
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(22.dp, 18.dp, 22.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "head") {
            Column {
                Text("صلاحية وثائق", fontSize = 42.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold)
                Text("تواريخ انتهاء وثائقك، وننبّهك قبلها بشهر", Modifier.padding(top = 4.dp), color = Mist, fontSize = 16.sp)
            }
        }
        if (list.isNotEmpty() && !notifyOk) item(key = "off") {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Alarm.copy(alpha = .16f)).press(onClick = fixNotify).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsOff, null, tint = Alarm); Spacer(Modifier.width(12.dp))
                Text("التنبيهات متوقفة، لذا لن تصلك. اضغط هنا لتشغيلها", color = Alarm, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        items(list, key = { it.id }) { x ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Deep).press { Nav.go(Scr.Due(x)) }.semantics(mergeDescendants = true) { contentDescription = x.name }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (x.photo.exists()) FileImage(x.photo, Modifier.size(64.dp, 80.dp)) else Box(Modifier.size(64.dp, 80.dp).clip(RoundedCornerShape(20.dp)).background(Raised), Alignment.Center) { Icon(Icons.Rounded.Lock, "في مستنداتي الخاصة", tint = Beam) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(x.name, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text((if (x.day < today) "انتهت " else "تنتهي ") + Expiry.fmt(x.day), color = Mist, fontSize = 15.sp)
                    Box(Modifier.padding(top = 8.dp)) { DueChip(x.day, today) }
                }
            }
        }
        if (list.isEmpty()) item(key = "empty") {
            Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(Beam.copy(alpha = .14f)), Alignment.Center) { Icon(Icons.Rounded.EventAvailable, null, Modifier.size(42.dp), tint = Beam) }
                Text("صوّر رخصة السيارة أو الجواز أو التأمين، وسنقرأ تاريخ الانتهاء ونذكّرك قبل حلوله", Modifier.padding(top = 16.dp), color = Mist, textAlign = TextAlign.Center, fontSize = 16.sp)
            }
        }
        item(key = "add") { WideButton("صوّر وثيقة جديدة", Icons.Rounded.AddAPhoto, Modifier.fillMaxWidth().padding(top = 4.dp)) { snapCamera(Purpose.EXPIRY) } }
        item(key = "note") { Text("التنبيهات: قبل شهر، وقبل أسبوع، ويوم الانتهاء", Modifier.fillMaxWidth(), color = Mist, fontSize = 14.sp, textAlign = TextAlign.Center) }
    }
}

/** وثيقة جديدة من الكاميرا (item = null)، ولا تعديل وثيقة محفوظة. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun DueScreen(item: Item?) {
    val ctx = LocalContext.current; val today = remember { Muhla.today() }
    val lines = Snaps.lines; val reading = item == null && lines == null && !Snaps.failed
    var kind by remember { mutableIntStateOf(item?.kind ?: Expiry.OTHER) }
    var name by remember { mutableStateOf(item?.name ?: "") }; var named by remember { mutableStateOf(item != null) }
    var day by remember { mutableStateOf(item?.day) }; var sure by remember { mutableStateOf(true) }
    var asked by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }
    LaunchedEffect(lines) {
        if (item != null || lines == null) return@LaunchedEffect
        val f = Expiry.read(lines, today); kind = f.kind; sure = f.sure; day = if (f.day == Long.MIN_VALUE) null else f.day
        name = if (f.kind != Expiry.OTHER) f.name else Namer.suggest(lines, emptyList())?.take(40) ?: f.name
    }
    fun pick() {
        val d = LocalDate.ofEpochDay(day ?: (today + 365))
        DatePickerDialog(ctx, { _, y, m, dd -> day = LocalDate.of(y, m + 1, dd).toEpochDay(); sure = true }, d.year, d.monthValue - 1, d.dayOfMonth).apply { setTitle("تاريخ الانتهاء") }.show()
    }
    fun done() {
        val d = day ?: return
        val nm = name.trim().ifEmpty { Expiry.NAMES[kind] }
        if (item == null) { Muhla.put(ctx, Muhla.create(kind, nm, d), Snaps.view); Snaps.clear(); Tabs.cur = 1; Nav.home(); Nav.say("تم الحفظ. سننبّهك قبل انتهائها") }
        else { val moved = item.day != d; item.kind = kind; item.name = nm; item.day = d; if (moved) item.sent = Muhla.passed(d); Muhla.save(); Nav.pop(); Nav.say("تم حفظ التعديل") }
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { g -> done(); if (!g) Nav.say("التنبيهات متوقفة. شغّلها من «صلاحية وثائق» لتصلك", true) }
    fun save() {
        if (day == null) { Nav.say("حدّد تاريخ الانتهاء أولًا", true); return }
        if (!asked && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) { asked = true; askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) } else done()
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f)).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Header(if (item == null) "وثيقة جديدة" else item.name) { if (item == null) Snaps.clear(); Nav.pop() }
        FileImage(item?.photo ?: Snaps.view, Modifier.fillMaxWidth().height(230.dp), busy = reading)
        if (item == null && Snaps.failed) SnapFailed(Purpose.EXPIRY)
        else if (reading) Text("جارٍ قراءة الوثيقة…", Modifier.fillMaxWidth(), color = Mist, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        else DueForm(item, today, kind, { kind = it; if (!named && it != Expiry.OTHER) name = Expiry.NAMES[it] }, day, sure, { pick() }, name, { name = it; named = true }, { save() }, { del = true })
    }
    if (del && item != null) AlertDialog({ del = false }, confirmButton = { TextButton({ del = false; Muhla.remove(item); Nav.pop(); Nav.say("تم حذفها من القائمة") }) { Text("احذف", color = Alarm, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ del = false }) { Text("لا", fontWeight = FontWeight.Bold) } }, title = { Text("هل تريد حذف «${item.name}»؟", fontWeight = FontWeight.Bold) }, text = { Text("لن ننبّهك بعد الآن إلى تاريخ انتهائها") }, containerColor = Deep)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ColumnScope.DueForm(item: Item?, today: Long, kind: Int, setKind: (Int) -> Unit, day: Long?, sure: Boolean, pick: () -> Unit, name: String, setName: (String) -> Unit, save: () -> Unit, delete: () -> Unit) {
        Text("نوع الوثيقة", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Expiry.KINDS.forEachIndexed { i, k ->
                val on = kind == i
                Text(k, Modifier.press { setKind(i) }.semantics { contentDescription = "نوع: $k" + if (on) "، مختار" else "" }.clip(RoundedCornerShape(22.dp)).background(if (on) Paper else Raised).padding(horizontal = 18.dp, vertical = 9.dp), color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        Text("تاريخ الانتهاء", fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Raised).then(if (day == null || !sure) Modifier.border(2.dp, Alarm, RoundedCornerShape(20.dp)) else Modifier).press(onClick = pick).semantics(mergeDescendants = true) { contentDescription = "تاريخ الانتهاء" }.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val d: Long? = day
            if (d == null) Text("لم أجد تاريخ الانتهاء. اضغط لتحديده", color = Alarm, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            else {
                val ld = LocalDate.ofEpochDay(d)
                Text(String.format(java.util.Locale.US, "%02d / %02d / %d", ld.dayOfMonth, ld.monthValue, ld.year), fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                Box(Modifier.padding(top = 8.dp)) { DueChip(d, today) }
            }
        }
        if (day != null) Text(if (item != null) "اضغط على التاريخ لتغييره" else if (sure) "قرأته من الوثيقة. إن كان خطأً فاضغط عليه وصحّحه" else "لست متأكدًا أن هذا تاريخ الانتهاء. تأكد منه، وإن كان خطأً فاضغط عليه وصحّحه", color = if (sure) Mist else Alarm, fontSize = 14.sp)
        Labeled("الاسم", name, onChange = setName)
        WideButton(if (item != null) "حفظ التعديل" else if (day != null && day - today > 30) "حفظ وتنبيه قبل شهر" else "حفظ وتنبيه", Icons.Rounded.NotificationsActive, Modifier.fillMaxWidth(), enabled = day != null, onClick = save)
        if (item == null) WideButton("أعد التصوير", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth(), primary = false) { Snaps.clear(); Nav.pop(); snapCamera(Purpose.EXPIRY) }
        else WideButton("حذف من القائمة", Icons.Rounded.DeleteOutline, Modifier.fillMaxWidth(), primary = false, onClick = delete)
}
