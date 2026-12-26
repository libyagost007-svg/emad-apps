package ly.emad.nasikh

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** كرت شخصي ولا لافتة محل، زي ما قريناه وعدّله هو. */
class Card(val id: String, val added: Long) {
    var name by mutableStateOf(""); var company by mutableStateOf(""); var job by mutableStateOf("")
    var phone by mutableStateOf(""); var phone2 by mutableStateOf(""); var email by mutableStateOf(""); var web by mutableStateOf(""); var address by mutableStateOf("")
    val photo get() = File(Kart.dir, "$id.jpg")
    val title get() = name.ifBlank { company }.ifBlank { phone }
    fun json(): JSONObject = JSONObject().put("id", id).put("added", added).put("name", name).put("company", company).put("job", job).put("phone", phone).put("phone2", phone2).put("email", email).put("web", web).put("address", address)
    fun from(o: JSONObject) = apply { name = o.optString("name"); company = o.optString("company"); job = o.optString("job"); phone = o.optString("phone"); phone2 = o.optString("phone2"); email = o.optString("email"); web = o.optString("web"); address = o.optString("address") }
    fun from(c: CardInfo) = apply { name = c.name; company = c.company; job = c.job; phone = c.phones.getOrElse(0) { "" }; phone2 = c.phones.getOrElse(1) { "" }; email = c.email; web = c.web; address = c.address }
    fun copyFrom(o: Card) = from(o.json())
}

object Kart {
    val cards = mutableStateListOf<Card>()
    lateinit var dir: File
    private var ready = false
    /** للاختبارات: آخر طلب فتح لجهات الاتصال. */
    @Volatile var lastIntent: Intent? = null

    fun init(c: Context) {
        if (ready) return; ready = true
        dir = File(c.filesDir, "kart").apply { mkdirs() }
        runCatching { val a = JSONArray(File(dir, "cards.json").readText()); for (i in 0 until a.length()) { val o = a.getJSONObject(i); cards.add(Card(o.getString("id"), o.getLong("added")).from(o)) } }
    }
    fun save() { val a = JSONArray(); cards.forEach { a.put(it.json()) }; val t = File(dir, "cards.tmp"); runCatching { t.writeText(a.toString()); t.renameTo(File(dir, "cards.json")) } }
    fun create() = Card(UUID.randomUUID().toString().take(12), System.currentTimeMillis())
    fun put(card: Card, photo: File?) { if (photo != null && photo.exists()) runCatching { photo.copyTo(card.photo, true) }; if (card !in cards) cards.add(0, card); save() }
    fun remove(card: Card) { cards.remove(card); card.photo.delete(); save() }
    fun clear() { cards.toList().forEach { it.photo.delete() }; cards.clear(); if (::dir.isInitialized) save() }

    /** نفتحوا «إضافة جهة اتصال» في تطبيق الأسماء، والكلام معبّي. هو يشوف ويضغط حفظ هناك. ما نحتاجوش إذن جهات الاتصال. */
    fun intent(k: Card): Intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
        type = ContactsContract.RawContacts.CONTENT_TYPE
        putExtra(ContactsContract.Intents.Insert.NAME, k.name.ifBlank { k.company })
        if (k.company.isNotBlank() && k.name.isNotBlank()) putExtra(ContactsContract.Intents.Insert.COMPANY, k.company)
        if (k.job.isNotBlank()) putExtra(ContactsContract.Intents.Insert.JOB_TITLE, k.job)
        if (k.phone.isNotBlank()) { putExtra(ContactsContract.Intents.Insert.PHONE, k.phone); putExtra(ContactsContract.Intents.Insert.PHONE_TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) }
        if (k.phone2.isNotBlank()) { putExtra(ContactsContract.Intents.Insert.SECONDARY_PHONE, k.phone2); putExtra(ContactsContract.Intents.Insert.SECONDARY_PHONE_TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_WORK) }
        if (k.email.isNotBlank()) { putExtra(ContactsContract.Intents.Insert.EMAIL, k.email); putExtra(ContactsContract.Intents.Insert.EMAIL_TYPE, ContactsContract.CommonDataKinds.Email.TYPE_WORK) }
        if (k.address.isNotBlank()) putExtra(ContactsContract.Intents.Insert.POSTAL, k.address)
        if (k.web.isNotBlank()) putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, arrayListOf(ContentValues().apply { put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Website.URL, k.web) }))
        putExtra("finishActivityOnSaveCompleted", true)
    }
}

/** تبويب «كَرت»: صوّر كرت ولا لافتة، والكروت اللي قريتها قبل. */
@Composable fun KartTab() {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(22.dp, 18.dp, 22.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "head") {
            Column {
                Text("كَرت", fontSize = 42.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold)
                Text("صوّر كرتًا شخصيًا أو لافتة محل، وسنحفظ الاسم والرقم في الأسماء", Modifier.padding(top = 4.dp), color = Mist, fontSize = 16.sp)
            }
        }
        item(key = "add") {
            Column(Modifier.fillMaxWidth().height(150.dp).press { snapCamera(Purpose.CARD) }.clip(RoundedCornerShape(28.dp)).background(Beam).sweep(Color.White, 2400), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.ContactPage, null, Modifier.size(50.dp), tint = Night)
                Text("صوّر كرتًا", Modifier.padding(top = 10.dp), color = Night, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (Kart.cards.isNotEmpty()) item(key = "recent") { Text("كروت قرأتها", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        items(Kart.cards, key = { it.id }) { k ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Deep).press { Nav.go(Scr.Contact(k)) }.semantics(mergeDescendants = true) { contentDescription = k.title }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Raised), Alignment.Center) { Text(k.title.trim().take(1), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Beam) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(k.title, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(k.company.takeIf { it != k.title }, k.phone.takeIf { it.isNotBlank() }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, color = Mist, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (Kart.cards.isEmpty()) item(key = "empty") {
            Text("بعد أن تحفظ كرتًا، يبقى هنا إن احتجته مرة أخرى", Modifier.fillMaxWidth().padding(top = 18.dp), color = Mist, textAlign = TextAlign.Center)
        }
    }
}

/** كرت جديد من الكاميرا (card = null)، ولا كرت محفوظ. */
@Composable fun ContactScreen(card: Card?) {
    val ctx = LocalContext.current; val lines = Snaps.lines; val reading = card == null && lines == null && !Snaps.failed
    val k = remember { Kart.create().also { if (card != null) it.copyFrom(card) } }
    var del by remember { mutableStateOf(false) }
    LaunchedEffect(lines) { if (card == null && lines != null) k.from(CardInfo.read(lines)) }
    fun save() {
        if (k.name.isBlank() && k.company.isBlank()) { Nav.say("اكتب الاسم أولًا", true); return }
        if (k.phone.isBlank() && k.phone2.isBlank() && k.email.isBlank()) { Nav.say("لا يوجد رقم ولا بريد إلكتروني. اكتبهما قبل الحفظ", true); return }
        val target = if (card != null) card.copyFrom(k) else k
        Kart.put(target, if (card == null) Snaps.view else null)
        val i = Kart.intent(target); Kart.lastIntent = i
        if (card == null) Snaps.clear()
        Tabs.cur = 2; Nav.home()
        try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { Nav.say("لم أجد تطبيق الأسماء في الهاتف. الكرت محفوظ هنا في «كَرت»", true) }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f)).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
        Header(if (card == null) "كرت جديد" else card.title) { if (card == null) Snaps.clear(); Nav.pop() }
        FileImage(card?.photo ?: Snaps.view, Modifier.fillMaxWidth().height(210.dp), busy = reading)
        if (card == null && Snaps.failed) SnapFailed(Purpose.CARD)
        else if (reading) Text("جارٍ قراءة الكرت…", Modifier.fillMaxWidth(), color = Mist, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        else {
            Labeled("الاسم", k.name, icon = Icons.Rounded.Person) { k.name = it }
            Labeled("الشركة أو المحل", k.company, icon = Icons.Rounded.Business) { k.company = it }
            Labeled("الوظيفة", k.job, icon = Icons.Rounded.WorkOutline) { k.job = it }
            Labeled("الجوال", k.phone, ltr = true, type = KeyboardType.Phone, icon = Icons.Rounded.Call) { k.phone = it }
            if (k.phone2.isNotBlank()) Labeled("رقم آخر", k.phone2, ltr = true, type = KeyboardType.Phone, icon = Icons.Rounded.Call) { k.phone2 = it }
            Labeled("البريد الإلكتروني", k.email, ltr = true, type = KeyboardType.Email, icon = Icons.Rounded.AlternateEmail) { k.email = it }
            if (k.web.isNotBlank()) Labeled("الموقع", k.web, ltr = true, type = KeyboardType.Uri, icon = Icons.Rounded.Language) { k.web = it }
            if (k.address.isNotBlank()) Labeled("العنوان", k.address, icon = Icons.Rounded.Place) { k.address = it }
            WideButton("حفظ في الأسماء", Icons.Rounded.PersonAddAlt1, Modifier.fillMaxWidth().padding(top = 6.dp)) { save() }
            Text("راجع البيانات أولًا. بعدها يُفتح تطبيق الأسماء معبّأً، فتضغط «حفظ» هناك", Modifier.fillMaxWidth(), color = Mist, fontSize = 14.sp, textAlign = TextAlign.Center)
            if (card == null) WideButton("أعد التصوير", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth(), primary = false) { Snaps.clear(); Nav.pop(); snapCamera(Purpose.CARD) }
            else WideButton("حذف من القائمة", Icons.Rounded.DeleteOutline, Modifier.fillMaxWidth(), primary = false) { del = true }
        }
    }
    if (del && card != null) AlertDialog({ del = false }, confirmButton = { TextButton({ del = false; Kart.remove(card); Nav.pop(); Nav.say("تم حذف الكرت من القائمة") }) { Text("احذف", color = Alarm, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ del = false }) { Text("لا", fontWeight = FontWeight.Bold) } }, title = { Text("هل تريد حذف كرت «${card.title}»؟", fontWeight = FontWeight.Bold) }, text = { Text("يُحذف من «كَرت» فقط. إن كنت حفظته في الأسماء فسيبقى فيها") }, containerColor = Deep)
}
