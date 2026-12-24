package ly.emad.nasikh

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun monthStart(): Long = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
private val ok = setOf(Sent.SENT, Sent.MANUAL)
fun whenText(t: Long): String {
    val c = Calendar.getInstance(); val d = Calendar.getInstance().apply { timeInMillis = t }
    val hm = SimpleDateFormat("HH:mm", Locale.US).format(Date(t))
    return when {
        c.get(Calendar.YEAR) == d.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR) -> "اليوم $hm"
        run { c.add(Calendar.DAY_OF_YEAR, -1); c.get(Calendar.YEAR) == d.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR) } -> "أمس $hm"
        else -> MLogic.dayName(d) + " " + SimpleDateFormat("d/M", Locale.US).format(Date(t)) + " · " + hm
    }
}
fun statusColor(s: Sent) = when (s) { Sent.SENT, Sent.MANUAL -> Ok; Sent.UNSURE -> GoldDeep; else -> Bad }

// ---------------- الرئيسية ----------------
@Composable fun MHome() {
    val c = LocalContext.current
    var outlook by remember { mutableStateOf(Outlook.installed(c)) }; LaunchedEffect(MSend.resumes) { outlook = Outlook.installed(c) }
    IceScreen("مِرسال", "تُرسل أذوناتك من أوتلوك وأنت في مكانك", tab = 0, bottom = { MHomeButtons() }, action = {
        Pill(if (outlook) "أوتلوك جاهز" else "أوتلوك غير مثبّت", if (outlook) Ok else Bad, Modifier.press { if (!outlook) MSend.noOutlook = true else MTabs.cur = 2 })
    }) {
        // البيانات فوق: ما أرسلته هذا الشهر، وآخر ما أرسلته
        val since = monthStart(); val month = M.log.filter { it.at >= since && it.status in ok }
        val top = M.tpls.filter { it.icon != "scan" }.take(3)
        IceCard(glow = true) {
            Text("ما أرسلته هذا الشهر", color = Sub, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                top.forEachIndexed { i, t ->
                    if (i > 0) Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(40.dp).background(Color(0x1A1E2A38)))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(month.count { it.tpl == t.name }.toString(), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp)); Text(t.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    }
                }
            }
        }
        if (M.log.isNotEmpty()) {
            SectionTitle("آخر ما أرسلته", "الكل ›") { Nav.go(Scr.MLogS) }
            IceCard(pad = 10.dp) { M.log.take(2).forEachIndexed { i, e -> if (i > 0) Divider(); LogRow(e) } }
        }
        if (M.depts.isEmpty()) IceCard(fill = Color(0xFFFFF7E4)) {
            Text("ابدأ بالإدارات", fontWeight = FontWeight.Bold); Text("أضف كل إدارة بعناوين بريدها وقالبها، وبعدها يصبح الإرسال بضغطتين.", color = Sub, fontSize = 13.sp)
        }
    }
}

/** الأزرار تحت في الرئيسية: القوالب ومسح مستند. */
@Composable fun MHomeButtons() {
    val tiles = M.tpls.filter { it.icon != "scan" }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> Tile(t.name, M.deptsOf(t).joinToString("، ") { it.name }.ifEmpty { "دون إدارة" }, iconOf(t.icon), Modifier.weight(1f)) { Nav.go(Scr.MForm(t.id)) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("مسح مستند وإرسال", "مثل ناسخ: صوّر، PDF، وأرسله", Icons.Rounded.DocumentScanner, Modifier.weight(1f), warm = true) { Nav.go(Scr.Cam(Store.create(Mode.COLOR))) }
            Tile("الإدارات والقوالب", "${M.depts.size} إدارة · ${M.tpls.size} قالب", Icons.Rounded.Business, Modifier.weight(1f)) { Nav.go(Scr.MDepts) }
        }
    }
}

@Composable fun Tile(t: String, s: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, warm: Boolean = false, onClick: () -> Unit) {
    Row(modifier.height(68.dp).clip(RoundedCornerShape(20.dp)).background(if (warm) Color(0xFFFFF8E8) else Card1).border(1.dp, GoldEdge, RoundedCornerShape(20.dp)).press(onClick = onClick).semantics { contentDescription = t }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Badge(icon, size = 40.dp); Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(s, color = Sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable fun LogRow(e: Entry, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Badge(iconOf(e.icon), size = 38.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.subject, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(whenText(e.at) + (if (e.dept.isNotEmpty()) " · " + e.dept else ""), color = Sub, fontSize = 11.5.sp, maxLines = 1)
        }
        Spacer(Modifier.width(6.dp)); Pill(if (e.status == Sent.SENT || e.status == Sent.MANUAL) e.status.label + " ✓" else e.status.label, statusColor(e.status))
    }
}

// ---------------- نموذج من قالب ----------------
@Composable fun MForm(tplId: String) {
    val t = M.tpl(tplId) ?: run { LaunchedEffect(Unit) { Nav.pop() }; return }
    val c = LocalContext.current
    val names = remember(t.subject, t.body) { MLogic.fields(t.subject, t.body) }
    val values = remember(tplId) { mutableStateMapOf<String, String>().apply {
        names.forEach { n -> when (MLogic.kind(n)) { MLogic.Kind.SIGN -> put(n, M.signature); MLogic.Kind.TEXT -> M.pastOf(n).firstOrNull()?.takeIf { n == "صاحب الإذن" }?.let { put(n, it) }; else -> {} } }
        names.firstOrNull { MLogic.kind(it) == MLogic.Kind.DATE }?.let { put(it, MLogic.date(Calendar.getInstance())) }
    } }
    // المحسوبة: اسم اليوم وعدد الأيام، بلا ما نكتبوا في الحالة وقت الرسم
    val full: Map<String, String> = HashMap<String, String>(values).also { m -> names.forEach { n -> when (MLogic.kind(n)) {
        MLogic.Kind.DAYNAME -> m[n] = MLogic.autoDayName(names, values) ?: ""
        MLogic.Kind.DAYS -> if (values[n].isNullOrBlank()) MLogic.autoDays(names, values)?.let { m[n] = it }
        else -> {}
    } } }
    val ds = M.deptsOf(t)
    var dept by remember(tplId) { mutableStateOf(ds.firstOrNull { d -> M.log.firstOrNull { it.tpl == t.name }?.dept == d.name } ?: ds.firstOrNull()) }
    val to = remember(tplId) { mutableStateListOf<String>().apply { dept?.let { addAll(it.to) } } }
    val cc = remember(tplId) { mutableStateListOf<String>().apply { dept?.let { addAll(it.cc) } } }
    var other by remember { mutableStateOf(false) }
    val subject = MLogic.fill(t.subject, full); val body = MLogic.fill(t.body, full)
    val miss = names.filter { full[it].isNullOrBlank() }
    IceScreen(t.name, dept?.let { "إلى " + it.name } ?: "اختر الإدارة واملأ الخانات", back = true, bottom = {
        val why = when { miss.isNotEmpty() -> "املأ: " + miss.joinToString("، "); to.isEmpty() -> "أضف مستلمًا واحدًا على الأقل"; else -> null }
        if (why != null) Text(why, color = GoldInk, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        GoldButton("راجع وأرسل", enabled = why == null) { MSend.confirm = Outgoing(t.name, dept?.name ?: "", t.icon, subject, body, to.toList(), cc.toList(), null, full) }
    }) {
        // الإدارة
        IceCard {
            Text("الإدارة", color = Sub, fontSize = 12.5.sp)
            Flow { (ds + if (other) M.depts.filter { it !in ds } else emptyList()).forEach { d -> Chip(d.name, dept?.id == d.id, icon = Icons.Rounded.Business) { dept = d; to.clear(); to.addAll(d.to); cc.clear(); cc.addAll(d.cc) } }
                if (!other && M.depts.size > ds.size) Chip("إدارة أخرى…") { other = true }
                Chip("+ إدارة جديدة") { Nav.go(Scr.MDept(null, tplId)) } }
        }
        // الخانات
        val shown = names.filter { MLogic.kind(it) != MLogic.Kind.SIGN && MLogic.kind(it) != MLogic.Kind.DAYNAME }
        if (shown.isNotEmpty()) IceCard { shown.forEachIndexed { i, n -> if (i > 0) Divider(); FieldEdit(n, values, full, c as Activity) } }
        IceCard { Recips(to, cc) }
        IceCard(fill = Color(0xFFF7FAFD)) {
            Text("شكل الرسالة", color = GoldInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("الموضوع: $subject", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 4.dp))
            Text(body, fontSize = 13.sp, color = Ink.copy(alpha = .85f))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun Flow(content: @Composable () -> Unit) { FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() } }

@Composable fun FieldEdit(n: String, values: MutableMap<String, String>, full: Map<String, String>, act: Activity) {
    val k = MLogic.kind(n); val v = full[n] ?: ""
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        when (k) {
            MLogic.Kind.DATE -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n, color = Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(v.ifEmpty { "اختر" }, fontWeight = FontWeight.Bold, color = if (v.isEmpty()) GoldInk else Ink, modifier = Modifier.semantics { contentDescription = "تاريخ $n" }.press {
                        val cal = MLogic.parseDate(v) ?: Calendar.getInstance()
                        DatePickerDialog(act, { _, y, m, d -> values[n] = MLogic.date(MLogic.cal(y, m + 1, d)) }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
                    }.padding(6.dp))
                }
                Flow { Chip("اليوم", v == MLogic.date(Calendar.getInstance())) { values[n] = MLogic.date(Calendar.getInstance()) }
                    val tm = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }; Chip("غدًا", v == MLogic.date(tm)) { values[n] = MLogic.date(tm) }
                    MLogic.parseDate(v)?.let { Text(MLogic.dayName(it), color = Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) } }
            }
            MLogic.Kind.TIME -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n, color = Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(v.ifEmpty { "اختر الوقت" }, fontWeight = FontWeight.Bold, color = if (v.isEmpty()) GoldInk else Ink, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Card2).semantics { contentDescription = "وقت $n" }.press {
                    val now = Calendar.getInstance(); TimePickerDialog(act, { _, h, m -> values[n] = MLogic.time(h, m) }, now.get(Calendar.HOUR_OF_DAY), 0, false).show()
                }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            MLogic.Kind.DAYS -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n, color = Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(v.ifEmpty { "يُحسب من التاريخين" }, fontWeight = FontWeight.Bold, color = if (v.isEmpty()) Mute else GoldInk)
                Text(" (دون الجمعة والسبت)", color = Sub, fontSize = 11.sp)
            }
            else -> {
                IceInput(v, { values[n] = it }, n, hint = "اكتب $n")
                val sug = M.pastOf(n); if (sug.isNotEmpty()) Flow { sug.forEach { s -> Chip(s, v == s) { values[n] = s } } }
            }
        }
    }
}

// ---------------- المستلمين: اكتب حرفين لتظهر الجهات ----------------
@Composable fun Recips(to: SnapshotStateList<String>, cc: SnapshotStateList<String>, label: Boolean = true) {
    val c = LocalContext.current
    var q by remember { mutableStateOf("") }; var toCc by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(Phone.allowed(c)) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { g -> allowed = g; if (g) Phone.load(c) else Nav.say("دون جهات الهاتف: البحث في الإدارات ومن أرسلت إليهم فقط") }
    LaunchedEffect(allowed) { if (allowed && Phone.people.isEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Phone.load(c) } }
    if (label) Text("المستلمين", color = Sub, fontSize = 12.5.sp)
    RecipLine("إلى", to); RecipLine("نسخة", cc)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Chip("إلى", !toCc) { toCc = false }; Spacer(Modifier.width(6.dp)); Chip("نسخة", toCc) { toCc = true }; Spacer(Modifier.width(8.dp))
        IceInput(q, { q = it }, "", Modifier.weight(1f), hint = "اكتب اسمًا أو بريدًا", mail = true)
    }
    fun add(m: String) { val l = if (toCc) cc else to; val k = m.trim().lowercase(); if ((to + cc).none { it.equals(k, true) }) l.add(k); q = "" }
    val qt = q.trim()
    if (qt.isNotEmpty()) {
        val res = remember(qt, Phone.people, M.log.size, M.depts.size, M.learned.size) { MLogic.search(MLogic.merge(M.people(), M.learned, Phone.people), qt) }
        if (qt.length < 2) Text("اكتب حرفين لتظهر الجهات", color = Mute, fontSize = 12.sp)
        else {
            Text(if (res.isEmpty()) "لا توجد جهة تبدأ بـ «$qt»" else "${res.size} ${if (res.size == 1) "جهة" else "جهات"} تبدأ بـ «$qt»", fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            res.take(8).forEach { p -> PersonRow(p, qt) { add(p.email) } }
        }
        if (MLogic.isMail(qt) && res.none { it.email == qt.lowercase() }) Chip("أضف $qt", icon = Icons.Rounded.Add) { add(qt) }
    }
    if (Mail.ready(c)) Text("ابحث في دليل العمل من أوتلوك ›", color = Info, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).press { Mail.startPick(c) { ps -> ps.forEach { p -> add(p.email) } } }.semantics { contentDescription = "ابحث في دليل العمل" })
    if (!allowed) Text("اسمح بجهات اتصال الهاتف لتظهر أسماء العمل من أوتلوك ›", color = Info, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).press { perm.launch(Manifest.permission.READ_CONTACTS) })
}

@Composable fun RecipLine(k: String, l: SnapshotStateList<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
        Text(k, color = Sub, fontSize = 13.sp, modifier = Modifier.width(46.dp).padding(top = 8.dp))
        if (l.isEmpty()) Text("—", color = Mute, modifier = Modifier.padding(top = 8.dp))
        else Flow { l.toList().forEach { m -> Chip(M.nameOf(m).let { if (it == m) m else it } + "  ✕", icon = null) { l.remove(m) } } }
    }
}

@Composable fun PersonRow(p: MLogic.Person, q: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(onClick = onClick).semantics { contentDescription = "اختر " + p.name }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Card2).border(1.dp, Gold, CircleShape), Alignment.Center) { Text(MLogic.initial(p), color = GoldDeep, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.email + " · " + (if (p.count > 0) "أرسلت إليه ${p.count} ${if (p.count in 3..10) "مرات" else "مرة"}" else if (p.fromPhone) "من جهات الهاتف" else "من الإدارات"), color = Sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.AddCircleOutline, null, tint = GoldDeep)
    }
}

// ---------------- المرسل ----------------
@Composable fun MLog() {
    var q by remember { mutableStateOf("") }; var f by remember { mutableStateOf<String?>(null) }; var open by remember { mutableStateOf<Entry?>(null) }
    val c = LocalContext.current as Activity
    IceScreen("المرسل من مِرسال", "كل الأذونات التي أرسلتها، محفوظة على هاتفك", back = true) {
        IceInput(q, { q = it }, "", hint = "ابحث بالموضوع أو الإدارة أو المستلم…")
        val kinds = M.log.map { it.tpl }.distinct()
        if (kinds.size > 1) Flow { Chip("الكل", f == null) { f = null }; kinds.forEach { k -> Chip(k, f == k) { f = k } } }
        val qn = MLogic.norm(q.trim())
        val list = M.log.filter { (f == null || it.tpl == f) && (qn.isEmpty() || MLogic.norm(it.subject + " " + it.dept + " " + it.body + " " + (it.to + it.cc).joinToString(" ") { m -> m + " " + M.nameOf(m) }).contains(qn)) }
        if (list.isEmpty()) Text(if (M.log.isEmpty()) "لم ترسل شيئًا من مِرسال حتى الآن" else "لا توجد نتيجة", color = Sub, modifier = Modifier.fillMaxWidth().padding(top = 30.dp), textAlign = TextAlign.Center)
        val fmt = SimpleDateFormat("MMMM yyyy", Locale("ar"))
        list.groupBy { fmt.format(Date(it.at)) }.forEach { (m, es) ->
            SectionTitle(m.replace(Regex("[٠-٩]")) { r -> ('0' + (r.value[0] - '٠')).toString() }, "${es.size}")
            IceCard(pad = 10.dp) { es.forEachIndexed { i, e -> if (i > 0) Divider(); LogRow(e) { open = e } } }
        }
    }
    val e = open
    IceSheet(e != null, { open = null }) { if (e != null) {
        Text(e.subject, fontSize = 18.sp, fontWeight = FontWeight.Bold); Pill(e.status.label, statusColor(e.status))
        IceCard(fill = Card2) { Row2("متى", whenText(e.at)); if (e.dept.isNotEmpty()) Row2("الإدارة", e.dept); Row2("إلى", e.to.joinToString("، ") { M.nameOf(it) }); if (e.cc.isNotEmpty()) Row2("نسخة", e.cc.joinToString("، ") { M.nameOf(it) }); if (e.attach.isNotEmpty()) Row2("المرفق", e.attach) }
        Text(e.body, fontSize = 13.sp)
        if (e.status !in ok) LineButton("علّمها كمرسلة", Icons.Rounded.Check, color = Ok) { M.mark(e.id, Sent.MANUAL); open = null }
        if (e.attach.isEmpty()) GoldButton("أعد إرسالها") { open = null; MSend.confirm = Outgoing(e.tpl, e.dept, e.icon, e.subject, e.body, e.to, e.cc, null, emptyMap()) }
    } }
}

// ---------------- الإدارات والقوالب ----------------
@Composable fun MDepts() {
    var pickFor by remember { mutableStateOf<Dept?>(null) }
    IceScreen("الإدارات والقوالب", "صمّم القالب مرة، وحدّده لكل إدارة", back = true, bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LineButton("قالب جديد", Icons.Rounded.Add, Modifier.weight(1f), GoldInk) { Nav.go(Scr.MTpl(null)) }
            GoldButton("إدارة جديدة", Icons.Rounded.Add, Modifier.weight(1f)) { Nav.go(Scr.MDept(null, null)) }
        }
    }) {
        SectionTitle("الإدارات")
        if (M.depts.isEmpty()) Text("لا توجد إدارات حتى الآن", color = Sub)
        else IceCard(pad = 10.dp) { M.depts.forEachIndexed { i, d -> if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().press { Nav.go(Scr.MDept(d.id, null)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(Icons.Rounded.Business, size = 38.dp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(d.name, fontWeight = FontWeight.Bold); Text("إلى ${d.to.size}" + (if (d.cc.isNotEmpty()) " · نسخة ${d.cc.size}" else ""), color = Sub, fontSize = 11.5.sp) }
                Chip("القالب: " + (M.tpl(d.tplId)?.name ?: "اختر") + " ▾", d.tplId != null) { pickFor = d }
            } } }
        SectionTitle("قوالبي")
        IceCard(pad = 10.dp) { M.tpls.forEachIndexed { i, t -> if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().press { Nav.go(Scr.MTpl(t.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(iconOf(t.icon), null, tint = GoldDeep, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(t.name, fontWeight = FontWeight.Bold); val n = M.deptsOf(t).size; Text(if (n == 0) "غير محدد لأحد" else "محدد لـ${n} ${if (n == 1) "إدارة" else "إدارات"}", color = Sub, fontSize = 11.5.sp) }
                Text("تعديل", color = GoldInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            } } }
    }
    val d = pickFor
    IceSheet(d != null, { pickFor = null }) { if (d != null) {
        Text("قالب ${d.name}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Flow { M.tpls.forEach { t -> Chip(t.name, d.tplId == t.id, icon = iconOf(t.icon)) { d.tplId = t.id; M.depts[M.depts.indexOf(d)] = d; M.save(); pickFor = null } } }
    } }
}

@Composable fun MDeptEdit(id: String?, forTpl: String?) {
    val d0 = M.depts.firstOrNull { it.id == id }
    var name by remember { mutableStateOf(d0?.name ?: "") }
    val to = remember { mutableStateListOf<String>().apply { d0?.let { addAll(it.to) } } }; val cc = remember { mutableStateListOf<String>().apply { d0?.let { addAll(it.cc) } } }
    var tpl by remember { mutableStateOf(d0?.tplId ?: forTpl) }; var ask by remember { mutableStateOf(false) }
    val dup = M.depts.any { it.id != id && it.name.trim() == name.trim() }
    IceScreen(if (d0 == null) "إدارة جديدة" else d0.name, "عناوين بريدها وقالبها", back = true, bottom = {
        val why = when { name.isBlank() -> "اكتب اسم الإدارة"; dup -> "توجد إدارة بالاسم نفسه"; to.isEmpty() -> "أضف بريدًا واحدًا على الأقل في «إلى»"; else -> null }
        if (why != null) Text(why, color = GoldInk, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d0 != null) LineButton("احذفها", Icons.Rounded.Delete, Modifier.weight(1f), Bad) { ask = true }
            GoldButton("احفظ الإدارة", Icons.Rounded.Check, Modifier.weight(1.4f), enabled = why == null) {
                val d = d0 ?: Dept(M.newId(), "", emptyList(), emptyList(), null).also { M.depts.add(it) }
                d.name = name.trim(); d.to = to.toList(); d.cc = cc.toList(); d.tplId = tpl; M.depts[M.depts.indexOf(d)] = d; M.save(); Nav.say("حُفظت ${d.name}"); Nav.pop()
            }
        }
    }) {
        IceCard { IceInput(name, { name = it }, "اسم الإدارة", hint = "مثلًا: شؤون الموظفين") }
        IceCard { Recips(to, cc) }
        IceCard { Text("قالبها", color = Sub, fontSize = 12.5.sp); Flow { M.tpls.forEach { t -> Chip(t.name, tpl == t.id, icon = iconOf(t.icon)) { tpl = t.id } } } }
    }
    if (ask && d0 != null) Ice { androidx.compose.material3.AlertDialog({ ask = false }, containerColor = Card1, title = { Text("حذف ${d0.name}؟", fontWeight = FontWeight.Bold) }, text = { Text("ما أرسلته سابقًا يبقى في «المرسل».") },
        confirmButton = { androidx.compose.material3.TextButton({ M.depts.remove(d0); M.save(); ask = false; Nav.pop() }) { Text("نعم، احذفها", color = Bad, fontWeight = FontWeight.Bold) } },
        dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text("لا", color = Sub) } }) }
}

@Composable fun MTplEdit(id: String?) {
    val t0 = M.tpl(id)
    var name by remember { mutableStateOf(t0?.name ?: "") }; var icon by remember { mutableStateOf(t0?.icon ?: "mail") }
    var subj by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(t0?.subject ?: "")) }
    var body by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(t0?.body ?: "")) }
    var inSubj by remember { mutableStateOf(false) }; var newField by remember { mutableStateOf<String?>(null) }; var ask by remember { mutableStateOf(false) }
    fun put(tag: String) {
        val v = if (inSubj) subj else body; val s = v.selection.start.coerceIn(0, v.text.length); val e = v.selection.end.coerceIn(s, v.text.length)
        val nv = androidx.compose.ui.text.input.TextFieldValue(v.text.substring(0, s) + tag + v.text.substring(e), androidx.compose.ui.text.TextRange(s + tag.length))
        if (inSubj) subj = nv else body = nv
    }
    IceScreen("تصميم قالب", "تكتبه مرة، وتُملأ الخانات عند الإرسال", back = true, bottom = {
        val why = when { name.isBlank() -> "اكتب اسم القالب"; subj.text.isBlank() -> "اكتب الموضوع"; body.text.isBlank() -> "اكتب النص"; else -> null }
        if (why != null) Text(why, color = GoldInk, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (t0 != null) LineButton("احذفه", Icons.Rounded.Delete, Modifier.weight(1f), Bad) { ask = true }
            GoldButton("احفظ القالب", Icons.Rounded.Check, Modifier.weight(1.4f), enabled = why == null) {
                val t = t0 ?: Tpl(M.newId(), "", "", "").also { M.tpls.add(it) }
                t.name = name.trim(); t.subject = subj.text; t.body = body.text; t.icon = icon; M.tpls[M.tpls.indexOf(t)] = t; M.save(); Nav.say("حُفظ القالب"); Nav.pop()
            }
        }
    }) {
        IceCard { IceInput(name, { name = it }, "اسم القالب", hint = "مثلًا: إذن خروج")
            Text("الشكل", color = Sub, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
            Flow { listOf("exit" to "خروج", "late" to "تأخير", "leave" to "إجازة", "mail" to "مراسلة", "scan" to "مسح").forEach { (k, l) -> Chip(l, icon == k, icon = iconOf(k)) { icon = k } } } }
        IceCard {
            Box(Modifier.onFocus { inSubj = true }) { IceInputV(subj, { subj = it }, "الموضوع") }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.onFocus { inSubj = false }) { IceInputV(body, { body = it }, "النص", lines = 7) }
        }
        SectionTitle("أضف خانة في " + if (inSubj) "الموضوع" else "النص")
        Text("تُكتب الخانة بين [ ] وتُملأ عند الإرسال. [التوقيع] من الحساب، و[اسم اليوم] و[عدد الأيام] يُحسبان تلقائيًا.", color = Sub, fontSize = 12.sp)
        Flow { listOf("التاريخ", "اسم اليوم", "من", "إلى", "السبب", "صاحب الإذن", "ساعة الوصول", "من يوم", "إلى يوم", "عدد الأيام", "نوع الإجازة", "الموضوع", "التوقيع").forEach { f -> Chip(f) { put("[$f]") } }
            Chip("+ خانة جديدة") { newField = "" } }
    }
    val nf = newField
    if (nf != null) Ice { androidx.compose.material3.AlertDialog({ newField = null }, containerColor = Card1, title = { Text("اسم الخانة", fontWeight = FontWeight.Bold) }, text = { IceInput(nf, { newField = it.replace("[", "").replace("]", "").take(30) }, "", hint = "مثلًا: رقم الموظف") },
        confirmButton = { androidx.compose.material3.TextButton({ if (nf.isNotBlank()) put("[${nf.trim()}]"); newField = null }) { Text("أضفها", color = GoldInk, fontWeight = FontWeight.Bold) } }) }
    if (ask && t0 != null) Ice { androidx.compose.material3.AlertDialog({ ask = false }, containerColor = Card1, title = { Text("حذف قالب ${t0.name}؟", fontWeight = FontWeight.Bold) },
        text = { Text(M.deptsOf(t0).let { if (it.isEmpty()) "لا توجد إدارة محددة له." else "الإدارات المرتبطة به (${it.joinToString("، ") { d -> d.name }}) ستبقى بلا قالب حتى تختار لها قالبًا." }) },
        confirmButton = { androidx.compose.material3.TextButton({ M.depts.filter { it.tplId == t0.id }.forEach { it.tplId = null }; M.tpls.remove(t0); M.save(); ask = false; Nav.pop() }) { Text("نعم، احذفه", color = Bad, fontWeight = FontWeight.Bold) } },
        dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text("لا", color = Sub) } }) }
}

fun Modifier.onFocus(f: () -> Unit) = this.then(Modifier.onFocusChanged { if (it.hasFocus) f() })

// ---------------- الحساب ----------------
@Composable fun MSetup() {
    val c = LocalContext.current
    var outlook by remember { mutableStateOf(Outlook.installed(c)) }; var auto by remember { mutableStateOf(AutoSend.enabled(c)) }; var contacts by remember { mutableStateOf(Phone.allowed(c)) }
    LaunchedEffect(MSend.resumes) { outlook = Outlook.installed(c); auto = AutoSend.enabled(c); contacts = Phone.allowed(c) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { g -> contacts = g; if (g) Phone.load(c) }
    var acc by remember { mutableStateOf(M.account) }; var sign by remember { mutableStateOf(M.signature) }
    IceScreen("تجهيز أوتلوك", "مرة واحدة فقط، دون موافقة أحد", tab = 2, bottom = {
        LineButton("جرّب الإرسال لنفسك", Icons.Rounded.Send, color = GoldInk, enabled = MLogic.isMail(acc)) {
            M.account = acc.trim(); M.signature = sign; M.save()
            MSend.confirm = Outgoing("تجربة", "", "mail", "تجربة من مِرسال", "هذه رسالة تجريبية من مِرسال.\n\n" + M.signature, listOf(acc.trim().lowercase()), emptyList(), null, emptyMap())
        }
    }) {
        IceCard(glow = true) {
            Row(verticalAlignment = Alignment.CenterVertically) { Badge(Icons.Rounded.Email); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text("تطبيق أوتلوك", fontWeight = FontWeight.Bold, fontSize = 16.sp); Text("بحساب العمل المفتوح على هاتفك", color = Sub, fontSize = 12.sp) }
                Pill(if (outlook) "جاهز" else "غير مثبّت", if (outlook) Ok else Bad) }
            if (!outlook) LineButton("ثبّت أوتلوك من المتجر", Icons.Rounded.Download, Modifier.padding(top = 10.dp), GoldInk) { Outlook.store(c) }
        }
        IceCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("الإرسال في الخلفية (تسهيلات الاستخدام)", fontWeight = FontWeight.Bold); Text(if (auto) "مفعّل: يضغط مِرسال «إرسال» في أوتلوك بعد تأكيدك" else "متوقف: يُفتح أوتلوك والرسالة جاهزة وتضغط أنت «إرسال»", color = Sub, fontSize = 12.sp) }
                Pill(if (auto && M.autoSend) "مفعّل" else "متوقف", if (auto && M.autoSend) Ok else GoldDeep)
            }
            if (!auto) LineButton("فعّله من الإعدادات", Icons.Rounded.TouchApp, Modifier.padding(top = 10.dp), GoldInk) { if (!AutoSend.openSettings(c)) Nav.say("تعذّر فتح الإعدادات", true) }
            else Row(Modifier.padding(top = 8.dp)) { Chip("استخدمه", M.autoSend) { M.autoSend = true; M.save() }; Spacer(Modifier.width(6.dp)); Chip("لا، سأضغط بنفسي", !M.autoSend) { M.autoSend = false; M.save() } }
            Text("في الإعدادات: «التطبيقات المثبتة» ← مِرسال ← تفعيل. لا يقرأ مِرسال أي بريد آخر ولا يلمسه، ويضغط فقط على رسالة أرسلها هو. دون تصحيح لاسلكي.", color = Sub, fontSize = 11.5.sp, modifier = Modifier.padding(top = 8.dp))
        }
        IceCard {
            IceInput(acc, { acc = it }, "بريد حساب العمل", hint = "name@bank.ly", mail = true, ltr = true)
            Text("إذا كان أوتلوك مفتوحًا بحساب آخر، فلن يضغط مِرسال «إرسال».", color = Sub, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp))
            if (acc.isNotBlank() && !MLogic.isMail(acc)) Text("البريد الإلكتروني غير صحيح", color = Bad, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp)); IceInput(sign, { sign = it }, "التوقيع [التوقيع]", lines = 3)
            Row(Modifier.padding(top = 8.dp)) { Chip("احفظ", icon = Icons.Rounded.Check) { if (acc.isBlank() || MLogic.isMail(acc)) { M.account = acc.trim().lowercase(); M.signature = sign; M.save(); Nav.say("حُفظ") } else Nav.say("البريد الإلكتروني غير صحيح", true) } }
        }
        IceCard {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("جهات الهاتف", fontWeight = FontWeight.Bold); Text(if (contacts) "مسموحة: ${Phone.people.size} عنوان بريد" else "لتظهر أسماء العمل أثناء الكتابة", color = Sub, fontSize = 12.sp) }
                if (!contacts) Chip("اسمح") { perm.launch(Manifest.permission.READ_CONTACTS) } else Pill("مسموحة", Ok) }
            Text("يحفظ أوتلوك جهات العمل في الهاتف إذا فعّلت «حفظ جهات الاتصال» في إعدادات حسابه.", color = Sub, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---------------- بعد المسح: إلى من نرسله؟ ----------------
@Composable fun MSendDoc(d: Doc) {
    val to = remember(d) { mutableStateListOf<String>().apply { addAll(ScanPrefill.to); ScanPrefill.to = emptyList() } }; val cc = remember(d) { mutableStateListOf<String>() }
    val pre = remember(d) { ScanPrefill.subject.also { ScanPrefill.subject = "" } }
    var title by remember(d) { mutableStateOf(pre.ifBlank { d.shownTitle }) }; var edited by remember(d) { mutableStateOf(pre.isNotBlank()) }
    // العنوان المقترح من نص الصفحة يجي بعد شوية: ناخذوه لو ما كتبتش انت
    LaunchedEffect(d.title) { if (d.title.isNotBlank() && !edited) title = d.title }
    val top = remember(M.log.size, M.depts.size) { M.people().take(6) }
    val t = M.scanTpl
    val values = mapOf("الموضوع" to title.trim(), "التوقيع" to M.signature)
    val subject = if (t != null) MLogic.fill(t.subject, values) else title; val body = if (t != null) MLogic.fill(t.body, values) else ""
    val busy = d.pages.any { !it.done }; var wait by remember(d) { mutableStateOf(false) }
    IceScreen("إلى من نرسله؟", "من ترسل إليهم أكثر يظهرون في الأعلى", back = true, bottom = {
        val why = when { d.pages.isEmpty() -> "لا توجد صفحات"; d.pages.any { it.failed } -> "توجد صفحة غير مضبوطة: أعد التقاطها من «الصفحات»"; to.isEmpty() -> "اختر مستلمًا واحدًا على الأقل"; title.isBlank() -> "اكتب الموضوع"; else -> null }
        if (why != null) Text(why, color = GoldInk, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        // الضغطة وقت ما الصفحات تتجهز ما تضيعش: نستنوا لين يجهز ونفتحوا التأكيد وحدنا
        val go = { d.title = title.trim(); d.autoTitle = false; Store.save(d); MSend.confirm = Outgoing(t?.name ?: "مستند ممسوح", "", "scan", subject, body, to.toList(), cc.toList(), d, values) }
        LaunchedEffect(busy, wait, why) { if (wait && why != null) wait = false else if (wait && !busy) { wait = false; go() } }
        if (wait) Text("قيد التجهيز… سيُفتح التأكيد فور اكتماله", color = Sub, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        GoldButton("أرسل من أوتلوك", enabled = why == null, busy = MSend.busy, working = busy) { if (busy) wait = true else go() }
    }) {
        IceCard(fill = Color(0xFFF7FAFD)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp, 56.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFFDECEC)), Alignment.Center) { if (d.pages.isNotEmpty()) Sheet(d.pages[0], 160, Modifier.fillMaxSize()) else Text("PDF", color = Bad, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text("$title.pdf", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(pagesWord(d.pages.size) + (if (busy) " · قيد التجهيز…" else " · " + size(d.bytes())), color = Sub, fontSize = 12.sp) }
            }
            Row(Modifier.padding(top = 8.dp)) { Chip("الصفحات", icon = Icons.Rounded.Description) { Nav.go(Scr.Docu(d, false)) }; Spacer(Modifier.width(6.dp)); Chip("أضف صفحة", icon = Icons.Rounded.AddAPhoto) { Nav.go(Scr.Cam(d)) } }
            IceInput(title, { title = it; edited = true }, "الموضوع", Modifier.padding(top = 8.dp))
            if (d.suggestions.isNotEmpty()) Flow { d.suggestions.take(3).forEach { s -> Chip(s, title == s) { title = s; edited = true } } }
        }
        if (top.isNotEmpty()) {
            SectionTitle("الأكثر إرسال")
            top.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p -> val on = (to + cc).any { it.equals(p.email, true) }
                    Column(Modifier.weight(1f).height(104.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Color(0xFFFFF5DC) else Card1).border(if (on) 1.6.dp else 1.dp, if (on) Gold else Line, RoundedCornerShape(20.dp))
                        .press { if (on) { to.remove(p.email); cc.remove(p.email) } else to.add(p.email) }.semantics { contentDescription = "مستلم " + p.name }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(if (on) Gold else Card2), Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, tint = Ink) else Text(MLogic.initial(p), color = GoldDeep, fontWeight = FontWeight.Bold) }
                        Text(p.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        Text(if (p.count > 0) "${p.count} ${if (p.count in 3..10) "مرات" else "مرة"}" else "من الإدارات", fontSize = 10.sp, color = Sub)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            } }
        }
        IceCard { Recips(to, cc) }
    }
}


/** تبويب البريد في مِرسال: يفتح البريد فوق أوتلوك، ولا يقول شنو ناقص. */
@Composable fun MMailHome() {
    val c = LocalContext.current
    var outlook by remember { mutableStateOf(Outlook.installed(c)) }; var auto by remember { mutableStateOf(AutoSend.enabled(c)) }
    LaunchedEffect(MSend.resumes) { outlook = Outlook.installed(c); auto = AutoSend.enabled(c) }
    IceScreen("البريد", "الوارد والمرسل والرد على الكل، من أوتلوك نفسه", tab = 1, bottom = {
        when {
            !outlook -> GoldButton("ثبّت أوتلوك", Icons.Rounded.Download) { Outlook.store(c) }
            !auto -> GoldButton("فعّل مِرسال في إمكانية الوصول", Icons.Rounded.Settings) { AutoSend.openSettings(c) }
            SendService.me == null -> GoldButton("أوقف مِرسال وفعّله في إمكانية الوصول", Icons.Rounded.Settings) { AutoSend.openSettings(c) }
            Mail.lastProblem != null || Mail.hidden(c) -> GoldButton("افتح أوتلوك نفسه", Icons.Rounded.OpenInNew) { Bridge.launchInbox(c) }
            else -> GoldButton("افتح البريد", Icons.Rounded.Mail) { if (!Mail.start(c)) Nav.say("تعذّر فتح البريد، أعد المحاولة", true) }
        }
        if (outlook && auto && SendService.me != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (Mail.lastProblem != null || Mail.hidden(c)) LineButton("أعد فتح البريد", Icons.Rounded.Refresh, Modifier.weight(1f), color = Ink) { Mail.lastProblem = null; Mail.setHidden(c, false); if (!Mail.start(c)) Nav.say("تعذّر فتح البريد، أعد المحاولة", true) }
            else LineButton("افتح أوتلوك نفسه", Icons.Rounded.OpenInNew, Modifier.weight(1f), color = Ink) { Bridge.launchInbox(c) }
            LineButton(if (Probe.running) "جارٍ الفحص…" else "افحص أوتلوك", Icons.Rounded.Search, Modifier.weight(1f), color = Ink, enabled = !Probe.running) { Probe.run(c) }
        } else LineButton("افتح أوتلوك نفسه", Icons.Rounded.OpenInNew, color = Ink) { Bridge.launchInbox(c) }
    }) {
        (Mail.lastProblem ?: if (Mail.hidden(c)) "أوتلوك على هاتفك لا يتيح نص الرسائل للتطبيقات الأخرى." else null)?.let { p -> IceCard(fill = Color(0xFFFFF4E5)) {
            Text("تعذّر تشغيل البريد مع أوتلوك لديك", fontWeight = FontWeight.Bold, color = Bad)
            Text(p, color = Ink, fontSize = 13.sp)
            Text("الأذونات والمسح تُرسل كالمعتاد. اقرأ بريدك في أوتلوك نفسه، و«افحص أوتلوك» يسجّل شكل شاشته دون أي نص لإصلاح القراءة.", color = Sub, fontSize = 13.sp)
        } }
        IceCard {
            Text("كيف يعمل", fontWeight = FontWeight.Bold)
            Text("يفتح مِرسال أوتلوك في الخلفية، ويعرض الرسائل والمجلدات بشكله الخاص. تقرأ وترد وترد على الكل وتعيد التوجيه، ويخرج الإرسال من أوتلوك نفسه.", color = Sub, fontSize = 13.sp)
        }
        if (auto && outlook && SendService.me == null) IceCard {
            Text("الخدمة مفعّلة لكنها متوقفة", fontWeight = FontWeight.Bold, color = Bad)
            Text("أوقف النظام مِرسال (توفير البطارية أو «فرض الإيقاف»). أوقف «مِرسال» في إمكانية الوصول ثم فعّله مرة أخرى.", color = Sub, fontSize = 13.sp)
        }
        if (!auto && outlook) IceCard {
            Text("بقيت خطوة واحدة", fontWeight = FontWeight.Bold, color = Bad)
            Text("فعّل «مِرسال» من إمكانية الوصول. إن ظهر «إعداد مقيّد»: افتح معلومات التطبيق ⋮ واختر «السماح بالإعدادات المقيدة».", color = Sub, fontSize = 13.sp)
        }
        IceCard {
            Text("البطارية", fontWeight = FontWeight.Bold)
            Text("يعمل فقط والبريد مفتوح أمامك. عند إطفاء الشاشة أو الخروج يتوقف كله. إشعارات الرسائل الجديدة تصلك من أوتلوك كالمعتاد.", color = Sub, fontSize = 13.sp)
        }
    }
}
