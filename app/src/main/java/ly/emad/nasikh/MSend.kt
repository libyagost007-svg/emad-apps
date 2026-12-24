package ly.emad.nasikh

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** رسالة جاهزة للإرسال: من قالب ولا من مسح. */
class Outgoing(val tpl: String, val dept: String, val icon: String, val subject: String, val body: String, val to: List<String>, val cc: List<String>, val doc: Doc?, val values: Map<String, String>)

object MSend {
    var confirm by mutableStateOf<Outgoing?>(null)
    var busy by mutableStateOf(false)
    var noOutlook by mutableStateOf(false)
    var wrong by mutableStateOf<String?>(null)
    /** الرسالة اللي فتحناها في أوتلوك ونستنوا نعرفوا شن صار فيها. */
    var pending by mutableStateOf<String?>(null)
    var ask by mutableStateOf<Entry?>(null)
    var resumes by mutableIntStateOf(0)
    /** عدد مرات الرجوع للتطبيق ساعة فتحنا أوتلوك: نسألوا بس بعد ما يرجع. */
    var mark = 0
    /** الحد اللي أوتلوك يقبله تقريبا لمرفقات حساب العمل. */
    @Volatile var maxMb = 20

    fun send(act: Activity, o: Outgoing, after: () -> Unit = {}) {
        if (busy) return
        if (!Outlook.installed(act)) { noOutlook = true; return }
        busy = true
        Engine.scope.launchSafe({ busy = false }) {
            val file = o.doc?.let { Engine.pdfOf(listOf(it), it.shownTitle) }
            if (file != null && file.length() > maxMb * 1048576L) { Nav.say("حجم الملف ${size(file.length())}، وهو أكبر مما يقبله أوتلوك. قلّل الصفحات أو اختر «أبيض وأسود»", true); return@launchSafe }
            val e = Entry(M.newId(), System.currentTimeMillis(), o.tpl, o.dept, o.subject, o.body, o.to, o.cc, file?.name ?: "", o.icon)
            M.add(e); M.remember(o.values)
            val auto = M.autoSend && AutoSend.enabled(act)
            if (auto) AutoSend.arm(Job(e.id, o.subject, o.to, o.cc, M.account, Outlook.pkg, AutoSend.limitMs))
            pending = e.id; confirm = null; mark = resumes
            try { act.startActivity(Outlook.intent(act, o.to, o.cc, o.subject, o.body, file)) }
            catch (x: ActivityNotFoundException) { AutoSend.cancel(); pending = null; M.log.remove(e); M.save(); noOutlook = true; return@launchSafe }
            catch (x: SecurityException) { AutoSend.cancel(); pending = null; M.log.remove(e); M.save(); Nav.say("لم يقبل أوتلوك الرسالة، أعد المحاولة", true); return@launchSafe }
            after()
        }
    }
}

/** النوافذ اللي تطلع فوق أي شاشة: تأكيد الإرسال، وسؤال «بعتتها؟»، وأوتلوك غير مثبّت. */
@Composable fun MGlobal() {
    val c = LocalContext.current
    val o = MSend.confirm
    IceSheet(o != null, { if (!MSend.busy) MSend.confirm = null }) { if (o != null) ConfirmBody(o) }

    // التطبيق تسكّر وهو يستنى: نسألوا على آخر رسالة ما تأكدتش
    LaunchedEffect(Unit) { if (MSend.pending == null && AutoSend.job == null) M.pendingAsk()?.let { MSend.ask = it } }
    val res = AutoSend.result
    LaunchedEffect(MSend.resumes, res, MSend.pending) {
        val id = MSend.pending ?: return@LaunchedEffect
        if (AutoSend.job?.entryId == id) {
            // راجع لمِرسال قبل ما الشغل يكمل: نستنوا شوية، ولو طال نوقفوه ونسألوه
            delay(AutoSend.limitMs + 4000); if (AutoSend.job?.entryId == id) AutoSend.done(AutoSend.job!!, Sent.UNSURE); return@LaunchedEffect
        }
        val e = M.log.firstOrNull { it.id == id } ?: run { MSend.pending = null; return@LaunchedEffect }
        when (e.status) {
            Sent.SENT -> { MSend.pending = null; Nav.say("أُرسلت من أوتلوك ✓") }
            Sent.WRONG -> { MSend.pending = null; MSend.wrong = e.subject }
            Sent.UNSURE -> { if (MSend.resumes > MSend.mark) { MSend.pending = null; MSend.ask = e } }
            else -> MSend.pending = null
        }
    }

    val a = MSend.ask
    if (a != null) Ice {
        val auto = M.autoSend && AutoSend.enabled(c)
        AlertDialog({ MSend.ask = null }, containerColor = Card1,
            title = { Text("هل أرسلت «${a.subject.take(40)}»؟", fontWeight = FontWeight.Bold) },
            text = { Text(if (auto) "لم أرَ الرسالة تخرج من أوتلوك. إن ضغطت «إرسال» بنفسك فاختر «نعم»." else "فُتحت الرسالة في أوتلوك جاهزة. أخبرني إن أرسلتها لتسجيلها.") },
            confirmButton = { TextButton({ M.mark(a.id, Sent.MANUAL); MSend.ask = null; Nav.say("سُجّلت كمرسلة") }) { Text("نعم، أرسلتها", color = GoldInk, fontWeight = FontWeight.Bold) } },
            dismissButton = { Row { TextButton({ MSend.ask = null }) { Text("لاحقًا", color = Sub) }; TextButton({ M.mark(a.id, Sent.NOT); MSend.ask = null }) { Text("لا، لم أرسلها", color = Bad) } } })
    }
    val w = MSend.wrong
    if (w != null) Ice {
        AlertDialog({ MSend.wrong = null }, containerColor = Card1, title = { Text("لم يُضغط «إرسال»", fontWeight = FontWeight.Bold) },
            text = { Text("أوتلوك مفتوح بحساب غير حساب العمل (${M.account}). الرسالة «${w.take(40)}» ما زالت مفتوحة في أوتلوك: غيّر الحساب من الأعلى وأرسلها، أو أغلقها.") },
            confirmButton = { TextButton({ MSend.wrong = null }) { Text("فهمت", color = GoldInk, fontWeight = FontWeight.Bold) } })
    }
    if (MSend.noOutlook) Ice {
        AlertDialog({ MSend.noOutlook = false }, containerColor = Card1, title = { Text("أوتلوك غير مثبّت", fontWeight = FontWeight.Bold) },
            text = { Text("يرسل مِرسال من تطبيق أوتلوك المثبّت على هاتفك. ثبّته وسجّل الدخول بحساب العمل، ثم عد وأرسل.") },
            confirmButton = { TextButton({ MSend.noOutlook = false; if (!Outlook.store(c)) Nav.say("تعذّر فتح المتجر", true) }) { Text("ثبّته من المتجر", color = GoldInk, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ MSend.noOutlook = false }) { Text("لاحقًا", color = Sub) } })
    }
}

@Composable private fun ConfirmBody(o: Outgoing) {
    val c = LocalContext.current as Activity; var full by remember(o) { mutableStateOf(false) }
    val auto = M.autoSend && AutoSend.enabled(c)
    Text("إرساله من بريدك؟", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text(if (auto) "يُفتح أوتلوك لحظة ويُرسلها من حسابك، وتُحفظ في «المرسل»" else "يُفتح أوتلوك والرسالة جاهزة، وتضغط أنت «إرسال»", color = Sub, fontSize = 13.sp)
    IceCard(fill = Card2) {
        Row2("من", if (M.account.isNotBlank()) M.account else "حساب العمل · أوتلوك"); Divider()
        Row2("إلى", o.to.joinToString("، ") { M.nameOf(it) }); if (o.cc.isNotEmpty()) { Divider(); Row2("نسخة", o.cc.joinToString("، ") { M.nameOf(it) }) }
        Divider(); Row2("الموضوع", o.subject)
        if (o.doc != null) { Divider(); Row2("المرفق", o.doc.shownTitle + ".pdf · " + pagesWord(o.doc.pages.size)) }
        Divider()
        if (full) Text(o.body, fontSize = 13.5.sp, color = Ink, modifier = Modifier.padding(top = 6.dp))
        else Text("النص كاملًا ‹ اضغط لعرضه", color = GoldInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).press { full = true })
    }
    GoldButton("أرسل الآن", busy = MSend.busy) { MSend.send(c, o) { Nav.home(); MTabs.cur = 0 } }
    LineButton("ارجع للتعديل") { MSend.confirm = null }
}

@Composable fun Row2(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(k, color = Sub, fontSize = 13.sp, modifier = Modifier.width(64.dp))
        Text(v, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}
