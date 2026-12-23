package ly.emad.nasikh

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** قالب: اسم، وموضوع ونص فيهم خانات بين [ ]. */
class Tpl(val id: String, var name: String, var subject: String, var body: String, var icon: String = "mail") {
    fun json() = JSONObject().put("id", id).put("name", name).put("subject", subject).put("body", body).put("icon", icon)
    companion object { fun from(o: JSONObject) = Tpl(o.getString("id"), o.getString("name"), o.getString("subject"), o.getString("body"), o.optString("icon", "mail")) }
}

/** إدارة: المستلمين متاعها، والقالب اللي حددته ليها. */
class Dept(val id: String, var name: String, var to: List<String>, var cc: List<String>, var tplId: String?) {
    fun json() = JSONObject().put("id", id).put("name", name).put("to", JSONArray(to)).put("cc", JSONArray(cc)).put("tpl", tplId ?: "")
    companion object {
        fun from(o: JSONObject) = Dept(o.getString("id"), o.getString("name"), list(o.optJSONArray("to")), list(o.optJSONArray("cc")), o.optString("tpl").ifEmpty { null })
        fun list(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.getString(it) }
    }
}

enum class Sent(val label: String) {
    /** مِرسال ضغط «إرسال» في أوتلوك، والرسالة سكّرت. */
    SENT("اتبعت"),
    /** قلت انك بعتها بإيدك من أوتلوك. */
    MANUAL("بعتها بإيدك"),
    /** انفتحت في أوتلوك وما تأكدناش. */
    UNSURE("ما تأكدش"),
    /** قلت ما بعتهاش. */
    NOT("ما اتبعتش"),
    /** أوتلوك فاتح بحساب غير حساب الشغل: ما ضغطناش إرسال. */
    WRONG("حساب غلط، ما اتبعتش")
}

class Entry(val id: String, val at: Long, val tpl: String, val dept: String, val subject: String, val body: String, val to: List<String>, val cc: List<String>, val attach: String, val icon: String) {
    var status by mutableStateOf(Sent.UNSURE)
    fun json() = JSONObject().put("id", id).put("at", at).put("tpl", tpl).put("dept", dept).put("subject", subject).put("body", body).put("to", JSONArray(to)).put("cc", JSONArray(cc)).put("attach", attach).put("icon", icon).put("st", status.name)
    companion object {
        fun from(o: JSONObject) = Entry(o.getString("id"), o.getLong("at"), o.optString("tpl"), o.optString("dept"), o.optString("subject"), o.optString("body"), Dept.list(o.optJSONArray("to")), Dept.list(o.optJSONArray("cc")), o.optString("attach"), o.optString("icon", "mail"))
            .also { e -> e.status = runCatching { Sent.valueOf(o.optString("st")) }.getOrDefault(Sent.UNSURE) }
    }
}

object M {
    val tpls = mutableStateListOf<Tpl>()
    val depts = mutableStateListOf<Dept>()
    val log = mutableStateListOf<Entry>()
    /** قيم الخانات اللي كتبتها قبل (لكل خانة آخر القيم)، تطلع اقتراحات. */
    private val past = HashMap<String, MutableList<String>>()
    var signature by mutableStateOf("")
    /** إيميل حساب الشغل: مِرسال ما يضغطش «إرسال» لو أوتلوك فاتح بحساب ثاني. */
    var account by mutableStateOf("")
    var autoSend by mutableStateOf(true)
    /** أسماء وإيميلات شفناها في أوتلوك (اقتراحاته ورسايله)، باش تطلع حتى بلا نت. */
    val learned = mutableStateListOf<MLogic.Person>()
    private lateinit var file: File
    private var ready = false

    val defaultSign = "عماد سالم بكار الحاسي\nمدير الفرع الرئيسي بنغازي"
    val suggest = mapOf(
        "السبب" to listOf("مراجعة جهة رسمية", "ظرف عائلي", "موعد", "ظرف طارئ"),
        "نوع الإجازة" to listOf("سنوية", "اضطرارية", "مرضية", "بدون مرتب"),
        "صاحب الإذن" to emptyList()
    )

    fun init(c: Context) {
        if (ready) return; ready = true
        val dir = File(c.filesDir, "mirsal").apply { mkdirs() }; file = File(dir, "data.json")
        val ok = runCatching { load(JSONObject(file.readText())) }.isSuccess
        if (!ok) { seed(); save() }
    }

    private fun load(o: JSONObject) {
        tpls.clear(); depts.clear(); log.clear(); past.clear()
        o.getJSONArray("tpls").let { a -> for (i in 0 until a.length()) tpls.add(Tpl.from(a.getJSONObject(i))) }
        o.getJSONArray("depts").let { a -> for (i in 0 until a.length()) depts.add(Dept.from(a.getJSONObject(i))) }
        o.getJSONArray("log").let { a -> for (i in 0 until a.length()) runCatching { log.add(Entry.from(a.getJSONObject(i))) } }
        o.optJSONObject("past")?.let { p -> p.keys().forEach { k -> past[k] = Dept.list(p.optJSONArray(k)).toMutableList() } }
        signature = o.optString("sign", defaultSign); account = o.optString("account"); autoSend = o.optBoolean("auto", true)
        learned.clear(); o.optJSONArray("learned")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { p -> learned.add(MLogic.Person(p.optString("n"), p.optString("e"), p.optInt("c"))) } }
    }

    fun save() {
        if (!::file.isInitialized) return
        val o = JSONObject().put("tpls", JSONArray().apply { tpls.forEach { put(it.json()) } }).put("depts", JSONArray().apply { depts.forEach { put(it.json()) } })
            .put("log", JSONArray().apply { log.forEach { put(it.json()) } }).put("sign", signature).put("account", account).put("auto", autoSend)
            .put("past", JSONObject().apply { past.forEach { (k, v) -> put(k, JSONArray(v)) } })
            .put("learned", JSONArray().apply { learned.forEach { put(JSONObject().put("n", it.name).put("e", it.email).put("c", it.count)) } })
        val t = File(file.parentFile, "data.tmp")
        runCatching { t.writeText(o.toString()); if (!t.renameTo(file)) { file.delete(); t.renameTo(file) } }
    }

    fun newId() = UUID.randomUUID().toString().take(10)

    private fun seed() {
        tpls.clear(); depts.clear(); log.clear(); past.clear(); learned.clear(); account = ""; autoSend = true
        signature = defaultSign
        tpls.add(Tpl(newId(), "إذن خروج", "إذن خروج · [التاريخ] · [من] – [إلى]",
            "السيد/ مدير إدارة شؤون الموظفين المحترم،\nتحية طيبة وبعد،\n\nنحيطكم علماً بإذن خروج [صاحب الإذن] يوم [اسم اليوم] [التاريخ] من الساعة [من] إلى الساعة [إلى]، وذلك لـ[السبب].\n\nوتقبلوا فائق الاحترام،\n[التوقيع]", "exit"))
        tpls.add(Tpl(newId(), "إذن تأخير", "إذن تأخير · [التاريخ]",
            "السيد/ مدير إدارة شؤون الموظفين المحترم،\nتحية طيبة وبعد،\n\nنحيطكم علماً بإذن تأخير [صاحب الإذن] يوم [اسم اليوم] [التاريخ]، والحضور الساعة [ساعة الوصول]، وذلك لـ[السبب].\n\nوتقبلوا فائق الاحترام،\n[التوقيع]", "late"))
        tpls.add(Tpl(newId(), "إجازة", "طلب إجازة [نوع الإجازة] · [من يوم] – [إلى يوم]",
            "السيد/ مدير إدارة شؤون الموظفين المحترم،\nتحية طيبة وبعد،\n\nنرجو التكرم باعتماد إجازة [نوع الإجازة] لـ[صاحب الإذن] من يوم [من يوم] إلى يوم [إلى يوم]، ومدتها [عدد الأيام].\n\nوتقبلوا فائق الاحترام،\n[التوقيع]", "leave"))
        tpls.add(Tpl(newId(), "مستند ممسوح", "[الموضوع]", "تحية طيبة وبعد،\n\nمرفق لكم [الموضوع].\n\nوتقبلوا فائق الاحترام،\n[التوقيع]", "scan"))
    }

    fun tpl(id: String?) = tpls.firstOrNull { it.id == id }
    fun deptsOf(t: Tpl) = depts.filter { it.tplId == t.id }
    val scanTpl get() = tpls.firstOrNull { it.icon == "scan" }

    fun remember(values: Map<String, String>) {
        values.forEach { (k, v) ->
            val kd = MLogic.kind(k); if (v.isBlank() || kd != MLogic.Kind.TEXT) return@forEach
            val l = past.getOrPut(k) { mutableListOf() }; l.remove(v); l.add(0, v); while (l.size > 6) l.removeAt(l.lastIndex)
        }
    }
    fun pastOf(k: String): List<String> = ((past[k] ?: emptyList()) + (suggest[k] ?: emptyList())).distinct().take(6)

    /** كل إيميل بعتله من مِرسال، كم مرة، ومن الإدارات. */
    fun people(): List<MLogic.Person> {
        val fromLog = log.filter { it.status == Sent.SENT || it.status == Sent.MANUAL }.flatMap { e -> (e.to + e.cc).map { MLogic.Person(nameOf(it), it, 1) } }
        val fromDepts = depts.flatMap { d -> (d.to + d.cc).map { MLogic.Person(if (d.to.size + d.cc.size == 1) d.name else nameOf(it), it, 0) } }
        return MLogic.merge(fromLog, fromDepts)
    }
    /** أسماء معروفة لإيميل: من الإدارات، ولا من جهات التلفون. */
    fun nameOf(mail: String): String = depts.firstOrNull { (it.to + it.cc).size == 1 && (it.to + it.cc)[0].equals(mail, true) }?.name ?: Phone.name(mail) ?: learned.firstOrNull { it.email.equals(mail, true) && it.name != it.email }?.name ?: mail

    /** نحفظوا اللي شفناه في أوتلوك (آخر 600 اسم). */
    fun learn(ps: List<MLogic.Person>) {
        var ch = false
        for (p in ps) {
            val e = p.email.trim().lowercase(); if (!MLogic.isMail(e)) continue
            val i = learned.indexOfFirst { it.email == e }
            if (i < 0) { learned.add(0, MLogic.Person(p.name.ifBlank { e }, e, p.count)); ch = true }
            else { val o = learned[i]; val n = o.copy(name = if (o.name == o.email && p.name.isNotBlank()) p.name else o.name, count = o.count + p.count); if (n != o) { learned[i] = n; ch = true } }
        }
        while (learned.size > 600) learned.removeAt(learned.lastIndex)
        if (ch) save()
    }

    fun add(e: Entry) { log.add(0, e); save() }
    fun mark(id: String, s: Sent) { log.firstOrNull { it.id == id }?.let { it.status = s; save() } }
    fun pendingAsk(): Entry? = log.firstOrNull { it.status == Sent.UNSURE && System.currentTimeMillis() - it.at < 6 * 3600_000L }

    /** للاختبارات: نبداو من الصفر. */
    fun reset(c: Context) { ready = false; runCatching { File(c.filesDir, "mirsal/data.json").delete() }; init(c) }
}
