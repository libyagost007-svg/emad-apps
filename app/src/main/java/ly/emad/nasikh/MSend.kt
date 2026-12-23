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
    /** الحد اللي أوتلوك يقبله تقريبا لمرفقات حساب الشغل. */
    @Volatile var maxMb = 20

    fun send(act: Activity, o: Outgoing, after: () -> Unit = {}) {
        if (busy) return
        if (!Outlook.installed(act)) { noOutlook = true; return }
        busy = true
        Engine.scope.launchSafe({ busy = false }) {
            val file = o.doc?.let { Engine.pdfOf(listOf(it), it.shownTitle) }
            if (file != null && file.length() > maxMb * 1048576L) { Nav.say("الملف ${size(file.length())}، أكبر من اللي أوتلوك يقبله. قلّل الصفحات ولا خليه «أبيض وأسود»", true); return@launchSafe }
            val e = Entry(M.newId(), System.currentTimeMillis(), o.tpl, o.dept, o.subject, o.body, o.to, o.cc, file?.name ?: "", o.icon)
            M.add(e); M.remember(o.values)
            val auto = M.autoSend && AutoSend.enabled(act)
            if (auto) AutoSend.arm(Job(e.id, o.subject, o.to, o.cc, M.account, Outlook.pkg, AutoSend.limitMs))
            pending = e.id; confirm = null; mark = resumes
            try { act.startActivity(Outlook.intent(act, o.to, o.cc, o.subject, o.body, file)) }
            catch (x: ActivityNotFoundException) { AutoSend.cancel(); pending = null; M.log.remove(e); M.save(); noOutlook = true; return@launchSafe }
            catch (x: SecurityException) { AutoSend.cancel(); pending = null; M.log.remove(e); M.save(); Nav.say("أوتلوك ما قبلش الرسالة، عاود المحاولة", true); return@launchSafe }
            after()
        }
    }
}

/** النوافذ اللي تطلع فوق أي شاشة: تأكيد الإرسال، وسؤال «بعتتها؟»، وأوتلوك مش منزّل. */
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
            Sent.SENT -> { MSend.pending = null; Nav.say("اتبعت من أوتلوك ✓") }
            Sent.WRONG -> { MSend.pending = null; MSend.wrong = e.subject }
            Sent.UNSURE -> { if (MSend.resumes > MSend.mark) { MSend.pending = null; MSend.ask = e } }
            else -> MSend.pending = null
        }
    }

    val a = MSend.ask
    if (a != null) Ice {
        val auto = M.autoSend && AutoSend.enabled(c)
        AlertDialog({ MSend.ask = null }, containerColor = Card1,
            title = { Text("بعتت «${a.subject.take(40)}»؟", fontWeight = FontWeight.Bold) },
            text = { Text(if (auto) "ما شفتش الرسالة طلعت من أوتلوك. لو ضغطت «إرسال» بإيدك قول «إيه»." else "الرسالة انفتحت في أوتلوك معبّية. قولي لو بعتتها باش نسجلوها.") },
            confirmButton = { TextButton({ M.mark(a.id, Sent.MANUAL); MSend.ask = null; Nav.say("تسجّلت إنها اتبعت") }) { Text("إيه، بعتتها", color = GoldInk, fontWeight = FontWeight.Bold) } },
            dismissButton = { Row { TextButton({ MSend.ask = null }) { Text("بعدين", color = Sub) }; TextButton({ M.mark(a.id, Sent.NOT); MSend.ask = null }) { Text("لا، ما بعتتهاش", color = Bad) } } })
    }
    val w = MSend.wrong
    if (w != null) Ice {
        AlertDialog({ MSend.wrong = null }, containerColor = Card1, title = { Text("ما ضغطتش «إرسال»", fontWeight = FontWeight.Bold) },
            text = { Text("أوتلوك فاتح بحساب غير حساب الشغل (${M.account}). الرسالة «${w.take(40)}» قاعدة مفتوحة في أوتلوك: غيّر الحساب من فوق وابعتها، ولا سكّرها.") },
            confirmButton = { TextButton({ MSend.wrong = null }) { Text("فهمت", color = GoldInk, fontWeight = FontWeight.Bold) } })
    }
    if (MSend.noOutlook) Ice {
        AlertDialog({ MSend.noOutlook = false }, containerColor = Card1, title = { Text("أوتلوك مش منزّل", fontWeight = FontWeight.Bold) },
            text = { Text("مِرسال يبعت من تطبيق أوتلوك اللي في تلفونك. نزّله وادخل بحساب الشغل، وبعدين ارجع ابعت.") },
            confirmButton = { TextButton({ MSend.noOutlook = false; if (!Outlook.store(c)) Nav.say("ما قدرتش نفتح المتجر", true) }) { Text("نزّله من المتجر", color = GoldInk, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ MSend.noOutlook = false }) { Text("بعدين", color = Sub) } })
    }
}

@Composable private fun ConfirmBody(o: Outgoing) {
    val c = LocalContext.current as Activity; var full by remember(o) { mutableStateOf(false) }
    val auto = M.autoSend && AutoSend.enabled(c)
    Text("نبعته من إيميلك؟", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text(if (auto) "أوتلوك يفتح لحظة ويبعته من حسابك، ويتحفظ في «المرسل»" else "أوتلوك يفتح والرسالة معبّية، وانت تضغط «إرسال»", color = Sub, fontSize = 13.sp)
    IceCard(fill = Card2) {
        Row2("من", if (M.account.isNotBlank()) M.account else "حساب الشغل · أوتلوك"); Divider()
        Row2("إلى", o.to.joinToString("، ") { M.nameOf(it) }); if (o.cc.isNotEmpty()) { Divider(); Row2("نسخة", o.cc.joinToString("، ") { M.nameOf(it) }) }
        Divider(); Row2("الموضوع", o.subject)
        if (o.doc != null) { Divider(); Row2("المرفق", o.doc.shownTitle + ".pdf · " + pagesWord(o.doc.pages.size)) }
        Divider()
        if (full) Text(o.body, fontSize = 13.5.sp, color = Ink, modifier = Modifier.padding(top = 6.dp))
        else Text("النص كامل ‹ اضغط تشوفه", color = GoldInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).press { full = true })
    }
    GoldButton("ابعت الآن", busy = MSend.busy) { MSend.send(c, o) { Nav.home(); MTabs.cur = 0 } }
    LineButton("رجّعني نعدّل") { MSend.confirm = null }
}

@Composable fun Row2(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(k, color = Sub, fontSize = 13.sp, modifier = Modifier.width(64.dp))
        Text(v, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}
