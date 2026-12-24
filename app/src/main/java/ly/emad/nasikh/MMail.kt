package ly.emad.nasikh

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * البريد كيف أوتلوك: الوارد والمجلدات وقراءة الرسالة والرد والرد على الكل والتحويل والبحث،
 * وكل شي يطلع من أوتلوك نفسه اللي شغّال ورا شاشة مِرسال.
 */
/** اللي كتبته في رسالة البريد قبل ما تمسح المستند. */
object ScanPrefill { var to: List<String> = emptyList(); var subject: String = "" }

object Mail {
    enum class S { INBOX, READ, COMPOSE, SEARCH }
    enum class Kind(val title: String) { NEW("رسالة جديدة"), REPLY("رد"), REPLY_ALL("رد على الكل"), FORWARD("تحويل"), PICK("دليل العمل") }

    var on by mutableStateOf(false)
    var scr by mutableStateOf(S.INBOX)
    var folder by mutableStateOf("الوارد")
    val rows = mutableStateListOf<MLogic.Row>()
    var loading by mutableStateOf(false)
    /** شي ما قدرناش نديروه، وسطر يقول شنو. */
    var problem by mutableStateOf<String?>(null)
    var note by mutableStateOf<String?>(null)
    var updated by mutableStateOf(0L)
    val folders = mutableStateListOf<Pair<String, Int>>()
    var showFolders by mutableStateOf(false)
    var open by mutableStateOf<MLogic.Row?>(null)
    val lines = mutableStateListOf<String>()
    var head by mutableStateOf(MLogic.Head())
    /** المسافة بين أعلى نافذة الغطاء وأسفل شريط الحالة (بكسل)، تتقاس من النافذة نفسها. */
    var barGap by mutableStateOf(0)
    /** الرد في أوتلوك بلا خانة «إلى»: المستلمون يحددهم أوتلوك، فنعرضوهم بلا حذف ولا إضافة (وإلا يبان إنهم انشالوا وهم لا). */
    var fixedRecips by mutableStateOf(false)
    /** رسالة أوتلوك بلا خانة موضوع (الرد): الموضوع يقعد زي ما حطّه أوتلوك، ونعرضوه بلا تعديل وبلا ما نخترعوا واحد. */
    var subjectFixed by mutableStateOf(false)
    /** الماسح مفتوح من الرد والغطاء مخفي، والرد يستنى في أوتلوك. */
    @Volatile var scanning = false
    // الكتابة
    var kind by mutableStateOf(Kind.NEW)
    val to = mutableStateListOf<String>(); val cc = mutableStateListOf<String>(); val bcc = mutableStateListOf<String>()
    /** اللي اخترتهم من الاقتراحات (بإيميلاتهم)، للدليل ولمِرسال. */
    val picked = mutableStateListOf<MLogic.Person>()
    var subject by mutableStateOf("")
    var body by mutableStateOf("")
    var typing by mutableStateOf<Bridge.F?>(null)
    /** الاقتراحات اللي ظاهرة توا تبع أنهي خانة (باش الاختيار يمشي للخانة الصحيحة حتى لو بدّلت بسرعة). */
    var suggFor by mutableStateOf<Bridge.F?>(null)
    var q by mutableStateOf("")
    val sugg = mutableStateListOf<MLogic.Person>()
    var dir by mutableStateOf(false)
    var busy by mutableStateOf<String?>(null)
    /** متى بدت الخطوة الشغالة (للحد الأقصى: ما يقعدش البريد مغطّي الشاشة وأوتلوك ما يردّش). */
    @Volatile var busySince = 0L
    /** ليش آخر مرة سكّرنا (للاختبار والفحص). */
    @Volatile var why = ""
    /** أطول وقت تقعد فيه خطوة مع أوتلوك قبل ما نسكّروا الغطاء. */
    @Volatile var MAX_WAIT = 45000L
    /** آخر سبب سكّرنا عليه البريد ورجعنا لمِرسال (يبان فوق في شاشة البريد). */
    var lastProblem by mutableStateOf<String?>(null)
    private val jobs = java.util.Collections.synchronizedSet(HashSet<kotlinx.coroutines.Job>())
    var askDiscard by mutableStateOf(false)
    var searchQ by mutableStateOf("")
    private var onPick: ((List<MLogic.Person>) -> Unit)? = null
    private var backTab = 1

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()

    /** كل خطوة مع أوتلوك وحدة ورا وحدة، باش ما يتلخبطوش. */
    fun act(label: String?, f: suspend () -> Unit) {
        val j = scope.launch {
            lock.withLock {
                if (!on) return@withLock
                busy = label; busySince = System.currentTimeMillis()
                try { f() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { android.util.Log.e("mirsal", "mail", e); problem = "حدث خلل مع أوتلوك. أعد المحاولة أو افتح أوتلوك نفسه." } finally { busy = null }
            }
        }
        jobs.add(j); j.invokeOnCompletion { jobs.remove(j) }
    }

    fun ready(c: Context) = AutoSend.enabled(c) && SendService.me != null && Outlook.installed(c)

    private fun clear() {
        rows.clear(); folders.clear(); lines.clear(); to.clear(); cc.clear(); bcc.clear(); picked.clear(); sugg.clear(); suggFor = null
        open = null; subject = ""; body = ""; q = ""; typing = null; problem = null; note = null; showFolders = false; askDiscard = false; searchQ = ""; dir = false
        subjectFixed = false; scanning = false; Attach.reset()
    }

    // ---------- فتح وتسكير ----------
    fun start(c: Context): Boolean {
        val s = SendService.me ?: return false
        if (on) return true
        clear(); scr = S.INBOX; backTab = MTabs.cur; runCatching { Attach.clean(c) }
        if (!Overlay.show(s)) return false
        on = true; s.watch(true)
        act("جارٍ فتح أوتلوك…") {
            if (!Bridge.launchInbox(c)) { fail(c, "تعذّر فتح أوتلوك"); return@act }
            if (!Bridge.until(9000) { Bridge.listNode() != null && (Bridge.readRows().isNotEmpty() || Bridge.textlessRows()) }) {
                readList()
                if (rows.isEmpty()) {
                    // نحفظوا شكل شاشة أوتلوك وهي تحت مِرسال (أنواع ومكان بس، بلا نصوص) للفحص
                    SendService.me?.let { Probe.under = Probe.capture(it, "تحت غطاء مِرسال") }
                    fail(c, "تعذّرت قراءة قائمة الرسائل من أوتلوك على هاتفك، فأُغلق البريد حتى لا يغطي الشاشة."); return@act
                }
            }
            if (Bridge.readRows().isEmpty() && Bridge.textlessRows()) {
                // أوتلوك فتح والرسايل قدامه، بس لا يتيح نصها لمِرسال: نخلّوك في أوتلوك نفسه، ونتذكروا لين يتحدّث أوتلوك
                SendService.me?.let { Probe.under = Probe.capture(it, "تحت غطاء مِرسال") }
                setHidden(c, true)
                lastProblem = "أوتلوك على هاتفك لا يتيح نص الرسائل للتطبيقات الأخرى، لذلك تُركت في أوتلوك نفسه لقراءة بريدك."
                why = "أسطر بلا نص"; end(c, null, quiet = true); return@act
            }
            readList()
        }
        return true
    }

    /** أوتلوك يخبّي نص الرسايل: نتذكروها مع رقم نسخة أوتلوك (لو تحدّث نعاودوا نجرّبوا). */
    private fun ov(c: Context) = runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(Outlook.pkg, 0)) }.getOrDefault(-1L)
    // الإخفاء مربوط بنسخة أوتلوك ونسخة مِرسال مع بعض: تحديث أيّ واحد منهم يرجّع البريد يحاول من جديد
    // (مِرسال 1.3 خبّاه على تلفون عماد لأنه ما كانش يقرا نص «الحالة»)
    private fun av(c: Context) = runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0)) }.getOrDefault(-1L)
    private fun hideKey(c: Context) = "${ov(c)}/${av(c)}"
    fun hidden(c: Context): Boolean = c.getSharedPreferences("mail", Context.MODE_PRIVATE).getString("hiddenFor2", null) == hideKey(c)
    fun setHidden(c: Context, on: Boolean) { c.getSharedPreferences("mail", Context.MODE_PRIVATE).edit().remove("hiddenFor").putString("hiddenFor2", if (on) hideKey(c) else null).apply() }

    /** دليل العمل من نموذج الإذن: نفتحوا رسالة فاضية في أوتلوك ونستعملوا اقتراحاته، وبعدين نتجاهلوها. */
    fun startPick(c: Context, done: (List<MLogic.Person>) -> Unit): Boolean {
        val s = SendService.me ?: return false
        if (on) return false
        clear(); kind = Kind.PICK; scr = S.COMPOSE; onPick = done; backTab = -1
        if (!Overlay.show(s)) return false
        on = true; s.watch(true)
        act("جارٍ فتح دليل أوتلوك…") {
            if (!Bridge.launchCompose(c) || !Bridge.until(8000) { Bridge.isCompose() }) { Nav.say("تعذّر فتح شاشة الكتابة في أوتلوك", true); end(c, null); return@act }
            typing = Bridge.F.TO
        }
        return true
    }

    /** نسكّروا: لو فيه رسالة مكتوبة ما انبعتتش نتجاهلوها في أوتلوك، ونرجعوا لمِرسال. */
    /**
     * نسكّروا البريد. الغطاء ينشال على طول (حتى لو أوتلوك ما ردّش والخطوة الشغالة لسه ما كملتش).
     * quiet: طلع هو (الرئيسية، التطبيقات الأخيرة، تطبيق ثاني، مكالمة): ما نفتحوا شي ونخلّوا مسودة أوتلوك زي ما هي.
     */
    fun end(c: Context, tab: Int?, outlook: Boolean = false, then: (() -> Unit)? = null, quiet: Boolean = false) {
        if (!on) { Overlay.hide(c); return }
        val draft = scr == S.COMPOSE && !quiet && (to.isNotEmpty() || cc.isNotEmpty() || bcc.isNotEmpty() || subject.isNotBlank() || body.isNotBlank() || kind == Kind.PICK)
        on = false
        jobs.toList().forEach { it.cancel() }
        if (!draft) { Overlay.hide(c); SendService.me?.watch(false) }
        scope.launch {
            lock.withLock {
                // رسالة ما انبعتتش وسكّر من مِرسال: نتجاهلوها في أوتلوك (تحت الغطاء، وبحد أقصى)
                if (draft) { runCatching { kotlinx.coroutines.withTimeoutOrNull(5000) { discardNow() } }; Overlay.hide(c); SendService.me?.watch(false) }
                val t = tab ?: backTab
                if (t >= 0 && !quiet) MTabs.cur = t
                if (onPick != null) { val l = picked.toList(); val f = onPick; onPick = null; f?.invoke(l) }
                then?.invoke()
                if (!quiet) { if (outlook) Bridge.launchInbox(c) else runCatching { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } }
                if (!on) { clear(); busy = null }
            }
        }
    }
    /** طلع من البريد بطريقة النظام (الرئيسية، الأخيرة، تطبيق ثاني، مكالمة، الشاشة طفت). */
    fun leave(c: Context) = end(c, null, quiet = true)
    /** ما قدرناش: نسكّروا الغطاء ونرجعوا لشاشة البريد في مِرسال والسبب فوق. */
    fun fail(c: Context, why: String) { lastProblem = why; this.why = "ما قدرناش: $why"; end(c, 1) }
    /** زر ✕: من الرسالة الجديدة اللي فيها كتابة نسألوا قبل، ومن غيرها نسكّروا. */
    fun close(c: Context) {
        if (scr == S.COMPOSE && kind != Kind.PICK && (to.isNotEmpty() || cc.isNotEmpty() || bcc.isNotEmpty() || subject.isNotBlank() || body.isNotBlank())) { closeAfter = true; askDiscard = true }
        else end(c, null)
    }
    private var closeAfter = false
    fun cancelClose() { closeAfter = false }

    fun back(c: Context) {
        when {
            askDiscard -> askDiscard = false
            showFolders -> act(null) { closeFolders() }
            scr == S.READ -> act("جارٍ الرجوع إلى القائمة…") { backToList() }
            scr == S.SEARCH -> act(null) { backToList() }
            scr == S.COMPOSE && kind == Kind.PICK -> end(c, null)
            scr == S.COMPOSE -> askDiscard = true
            else -> end(c, 0)
        }
    }

    // ---------- القايمة ----------
    private fun readList() {
        val r = Bridge.readRows().map { it.row }
        rows.clear(); rows.addAll(r)
        Bridge.folderTitle()?.let { folder = it }
        updated = System.currentTimeMillis()
        if (r.isNotEmpty()) problem = null
    }
    fun refresh() = act(null) { Bridge.scrollTop(); delay(300); readList() }
    /** نزلت لآخر القايمة: ننزلوا بأوتلوك ونزيدوا الأقدم. */
    fun more() = act(null) {
        if (!Bridge.scrollMore()) return@act
        delay(700)
        val have = rows.map { it.key }.toHashSet()
        Bridge.readRows().map { it.row }.filter { it.key !in have }.let { rows.addAll(it) }
    }
    /** أوتلوك تغيّر وإحنا على القايمة (رسالة جديدة): نعاودوا القراية. */
    fun changed() {
        if (!on || scr != S.INBOX || busy != null || showFolders) return
        act(null) {
            delay(400)
            val now = Bridge.readRows().map { it.row }
            for (r in now) { val i = rows.indexOfFirst { it.key == r.key || (it.sender == r.sender && it.subject == r.subject) }; if (i >= 0) { if (rows[i] != r) rows[i] = r } else rows.add(0, r) }
            updated = System.currentTimeMillis()
        }
    }

    fun openRow(r: MLogic.Row) = act("جارٍ فتح الرسالة…") {
        val n = locate(r)
        if (n == null || !Bridge.click(n)) { problem = "لم نجد الرسالة في أوتلوك، حدّث القائمة"; return@act }
        // أزرار الرد هي علامة الرسالة المفتوحة؛ ولو أوتلوك سمّاها غير، القايمة اللي اختفت تكفي
        if (!Bridge.until(7000) { Bridge.isMessage() || (Bridge.listNode() == null && SendService.me?.let { Bridge.roots().isNotEmpty() } == true) }) { problem = "لم تُفتح الرسالة في أوتلوك"; return@act }
        delay(500)
        open = r.copy(unread = false)
        readMessage(r)
        scr = S.READ
        val i = rows.indexOfFirst { it.key == r.key }; if (i >= 0) rows[i] = rows[i].copy(unread = false)
    }
    /** الرسالة لازم تكون ظاهرة في أوتلوك باش نضغطوها: لو نزلت عنها نطلعوا لفوق وننزلوا لين نلقوها. */
    private suspend fun locate(r: MLogic.Row): AccessibilityNodeInfo? {
        fun see() = Bridge.readRows().let { l -> l.firstOrNull { it.row.key == r.key } ?: l.firstOrNull { it.row.sender == r.sender && it.row.subject == r.subject } }?.node
        see()?.let { return it }
        Bridge.scrollTop(); delay(400)
        repeat(25) { see()?.let { return it }; if (!Bridge.scrollMore()) return see(); delay(450) }
        return see()
    }
    private fun readMessage(r: MLogic.Row) {
        val all = Bridge.roots().flatMap { root -> Bridge.dfs(root).filter { it.isVisibleToUser && !it.isClickable }.flatMap { n ->
            val d = n.contentDescription?.toString().takeIf { d -> n.text.isNullOrBlank() && !d.isNullOrBlank() }
            listOfNotNull(n.text?.toString(), d, Bridge.state(n).takeIf { st -> st.isNotEmpty() && n.text.isNullOrBlank() && d == null })
        } }
        val drop = Bridge.L_REPLY_ALL + Bridge.L_REPLY + Bridge.L_FORWARD + Bridge.L_UP + Bridge.L_MORE + Bridge.L_SEARCH + listOf(r.time, r.sender, r.subject)
        val (h, b) = MLogic.splitHead(MLogic.bodyLines(all, drop), r.sender)
        head = h; lines.clear(); lines.addAll(b)
        // أوتلوك ما أظهرش نص الرسالة: نسجلوا شكل الشاشة (بلا أي نص) لـ«افحص أوتلوك»
        if (lines.isEmpty()) SendService.me?.let { s -> runCatching { Probe.under = Probe.capture(s, "رسالة مفتوحة من مِرسال") } }
        learnFrom(all)
    }
    private fun learnFrom(all: List<String>) {
        val ps = all.flatMap { s -> Regex("[^\\s<>(),;:]+@[^\\s<>(),;:]+\\.[A-Za-z]{2,}").findAll(s).map { m -> MLogic.Person(s.replace(m.value, "").trim(' ', '<', '>', '(', ')', ',', '،').ifBlank { m.value }, m.value.lowercase()) }.toList() }
        Bridge.learn(ps)
    }
    private suspend fun backToList() {
        if (!Bridge.tap(Bridge.L_UP)) { SendService.me?.let { Bridge.launchInbox(it) } }
        Bridge.until(5000) { !Bridge.isMessage() && Bridge.listNode() != null }
        delay(300); scr = S.INBOX; open = null; lines.clear(); head = MLogic.Head(); searchQ = ""; readList()
    }

    // ---------- المجلدات ----------
    fun openFolders() = act("جارٍ جلب المجلدات…") {
        if (!Bridge.tap(Bridge.L_DRAWER, listOf("account_button")) || !Bridge.until(4000) { Bridge.drawerOpen() }) { problem = "تعذّر فتح مجلدات أوتلوك"; return@act }
        delay(300); folders.clear(); folders.addAll(Bridge.readFolders()); showFolders = true
    }
    fun pickFolder(name: String) = act("جارٍ فتح $name…") {
        val n = Bridge.find(listOf(name.lowercase()))
        if (!Bridge.click(n)) { problem = "لم نجد مجلد $name"; showFolders = false; return@act }
        showFolders = false; folder = name
        Bridge.until(4000) { !Bridge.drawerOpen() }; delay(700); readList(); folder = name
    }
    private suspend fun closeFolders() { showFolders = false; Bridge.click(Bridge.find(listOf(folder.lowercase()))); Bridge.until(3000) { !Bridge.drawerOpen() } }

    // ---------- البحث ----------
    fun openSearch() { scr = S.SEARCH; searchQ = ""; rows.clear() }
    fun search(qq: String) = act("جارٍ البحث…") {
        if (Bridge.edits().isEmpty()) { Bridge.tap(Bridge.L_SEARCH); Bridge.until(3000) { Bridge.edits().isNotEmpty() } }
        val e = Bridge.edits().firstOrNull()
        if (e == null) { problem = "لم نجد خانة البحث في أوتلوك"; return@act }
        Bridge.setText(e, qq); Bridge.enter(e); delay(1500)
        rows.clear(); rows.addAll(Bridge.readRows().map { it.row })
        if (rows.isEmpty()) note = "لا توجد نتائج لـ «$qq»"
    }

    // ---------- الكتابة ----------
    fun compose(c: Context, k: Kind) = act(if (k == Kind.NEW) "جارٍ فتح رسالة جديدة…" else "جارٍ تجهيز ${k.title}…") {
        kind = k; to.clear(); cc.clear(); bcc.clear(); picked.clear(); subject = ""; body = ""; q = ""; sugg.clear(); suggFor = null; typing = null; fixedRecips = false; subjectFixed = false; Attach.reset()
        val ok = when (k) {
            Kind.NEW -> Bridge.launchCompose(c)
            else -> {
                val labels = when (k) { Kind.REPLY_ALL -> Bridge.L_REPLY_ALL; Kind.FORWARD -> Bridge.L_FORWARD; else -> Bridge.L_REPLY }
                // «رد» بالضبط (وإلا «الرد» يلقى «الرد على الكل» لأنه يبدا بيه)
                val exact = k == Kind.REPLY
                // أوتلوك لازم يكون على الرسالة نفسها؛ «المزيد» نجربوه من شاشة الرسالة بس (من شاشة الكتابة يفتح جدولة الإرسال والأهمية)
                Bridge.tap(labels, exact = exact) || (Bridge.isMessage() && Bridge.tap(Bridge.L_MORE) && (Bridge.until(2000) { Bridge.find(labels, exact = exact) != null } || run { SendService.me?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); false }) && Bridge.tap(labels, exact = exact))
            }
        }
        if (!ok || !Bridge.until(8000) { Bridge.isCompose() }) {
            // سجّل شكل الشاشة (بلا نصوص) لـ«افحص أوتلوك»
            SendService.me?.let { s -> runCatching { Probe.under = Probe.capture(s, "فتح ${k.title} لم يكتمل") } }
            problem = "تعذّر فتح ${k.title} في أوتلوك"; return@act
        }
        delay(400); readCompose()
        // ما فيش خانة موضوع في أوتلوك (الرد): ما نكتبوش موضوع ولا نخترعوه، يقعد موضوع أوتلوك
        subjectFixed = k != Kind.NEW && Bridge.field(Bridge.F.SUBJECT) == null
        Attach.names().forEach { n -> Attach.items.add(Attach.Item(n, -1, 0, false)) }
        // الرد بلا خانة «إلى»: المستلمين من ملخص أوتلوك، وإلا من رأس الرسالة
        if (k != Kind.NEW && k != Kind.FORWARD && to.isEmpty() && Bridge.field(Bridge.F.TO) == null) {
            fixedRecips = true
            val sum = Bridge.composeSummary()
            if (sum.isNotEmpty()) to.addAll(sum)
            else open?.let { r -> to.add(r.sender); if (k == Kind.REPLY_ALL) { head.to.split('،', ',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { to.add(it) }; head.cc.split('،', ',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { cc.add(it) } } }
        }
        scr = S.COMPOSE
    }
    private fun readCompose() {
        to.clear(); to.addAll(Bridge.recipients(Bridge.F.TO)); cc.clear(); cc.addAll(Bridge.recipients(Bridge.F.CC)); bcc.clear(); bcc.addAll(Bridge.recipients(Bridge.F.BCC))
        subject = Bridge.field(Bridge.F.SUBJECT)?.text?.toString().orEmpty()
    }
    fun recips(k: Bridge.F) = when (k) { Bridge.F.CC -> cc; Bridge.F.BCC -> bcc; else -> to }

    /** حرف حرف: نكتبوه في نفس الخانة في أوتلوك، ونقروا اقتراحاته. */
    fun type(k: Bridge.F, text: String) {
        if (suggFor != null && suggFor != k) { sugg.clear(); dir = false; suggFor = null }
        typing = k; q = text
        if (text.trim().length < 2) { sugg.clear(); dir = false; return }
        act(null) {
            if (q != text) return@act
            var f = Bridge.field(k)
            if (f == null && k != Bridge.F.TO) { Bridge.expandCc(); Bridge.until(1500) { Bridge.field(k) != null }; f = Bridge.field(k) }
            if (f == null) { problem = "لم نجد خانة «${name(k)}» في أوتلوك"; return@act }
            Bridge.setText(f, text)
            Bridge.until(1800, 200) { Bridge.suggestions(Bridge.field(k)).isNotEmpty() }
            if (q != text || typing != k) return@act
            val s = Bridge.suggestions(Bridge.field(k)).map { it.p }
            sugg.clear(); sugg.addAll(s.take(5)); suggFor = k; dir = Bridge.dirButton() != null
            Bridge.learn(s)
        }
    }
    fun searchDir() = act("جارٍ البحث في الدليل…") {
        val k = typing ?: Bridge.F.TO
        if (!Bridge.click(Bridge.dirButton())) return@act
        Bridge.until(4000, 250) { Bridge.suggestions(Bridge.field(k)).size > sugg.size }
        val s = Bridge.suggestions(Bridge.field(k)).map { it.p }; sugg.clear(); sugg.addAll(s); suggFor = k; dir = false; Bridge.learn(s)
    }
    fun pick(p: MLogic.Person) = act(null) {
        val k = suggFor ?: typing ?: Bridge.F.TO
        val n = Bridge.suggestions(Bridge.field(k)).firstOrNull { it.p.email == p.email }?.node
        if (!Bridge.click(n)) { Bridge.field(k)?.let { f -> Bridge.setText(f, p.email); Bridge.enter(f) } }
        delay(500)
        // نعرضوا اللي في أوتلوك بالضبط في الخانات الثلاثة (أوتلوك هو الأصل)
        val fs = listOf(Bridge.F.TO, Bridge.F.CC, Bridge.F.BCC)
        for (x in fs) { val now = Bridge.recipients(x); if (now.isNotEmpty()) { val l = recips(x); l.clear(); l.addAll(now) } }
        fun has(l: List<String>) = l.any { it == p.name || it.equals(p.email, true) }
        if (fs.none { has(recips(it)) }) recips(k).add(p.name)
        if (picked.none { it.email == p.email }) picked.add(p)
        q = ""; sugg.clear(); suggFor = null; dir = false
        M.learn(listOf(p.copy(count = 1)))
    }
    fun remove(k: Bridge.F, who: String) = act(null) {
        val f = Bridge.field(k)
        if (f == null) { problem = "المستلمون في هذا الرد يحددهم أوتلوك. لتغييرهم افتح الرد في أوتلوك."; return@act }
        val p = f.parent
        val chip = p?.let { pp -> (0 until pp.childCount).mapNotNull { pp.getChild(it) }.flatMap { Bridge.dfs(it, 60) }.firstOrNull { Bridge.label(it) == who } }
        var ok = false
        if (chip != null && Bridge.click(chip)) { delay(400); ok = Bridge.tap(Bridge.L_REMOVE); delay(400) }
        val now = Bridge.recipients(k)
        if (ok || who !in now) { val l = recips(k); l.clear(); l.addAll(now.filter { it != who }); picked.removeAll { it.name == who || it.email == who } }
        else problem = "تعذّر حذف «$who». احذفه من أوتلوك."
    }
    fun putSubject(s: String) { subject = s; act(null) { if (subject == s) Bridge.field(Bridge.F.SUBJECT)?.let { Bridge.setText(it, s) } } }

    /** إرسال: نحطوا ردّك فوق الرسالة الأصلية، ونضغطوا «إرسال» في أوتلوك، ونستنوا شاشة الكتابة تسكّر. */
    fun send(c: Context) = act("جارٍ الإرسال…") {
        if (to.isEmpty() && picked.isEmpty() && Bridge.recipients(Bridge.F.TO).isEmpty()) { problem = "أضف مستلمًا واحدًا على الأقل"; return@act }
        Bridge.field(Bridge.F.SUBJECT)?.let { if (it.text?.toString().orEmpty() != subject && subject.isNotEmpty()) Bridge.setText(it, subject) }
        if (body.isNotBlank()) {
            val b = Bridge.field(Bridge.F.BODY)
            if (b == null) { problem = "لم نجد خانة النص في أوتلوك"; return@act }
            val old = b.text?.toString().orEmpty()
            if (!(old.isBlank() && Bridge.setText(b, body)) && !Bridge.pasteAtStart(c, b, body)) Bridge.setText(b, body + "\n\n" + old)
            delay(300)
        }
        val btn = Bridge.all().firstOrNull { AutoSend.isSend(it) && it.isVisibleToUser }
        if (!Bridge.click(btn)) { problem = "لم نجد زر «إرسال» في أوتلوك. أرسلها من أوتلوك نفسه."; return@act }
        if (!Bridge.until(9000) { !Bridge.isCompose() }) { problem = "ضُغط «إرسال» ولم نتأكد من خروج الرسالة. راجع «المرسل» في أوتلوك."; return@act }
        note = "أُرسلت ✓"; delay(400)
        scr = if (open != null) S.READ else S.INBOX
        if (scr == S.INBOX) readList()
    }

    private suspend fun discardNow() {
        if (!Bridge.isCompose()) return
        Bridge.tap(Bridge.L_UP)
        if (Bridge.until(3000) { Bridge.find(Bridge.L_DISCARD, listOf("snackbar_action")) != null }) Bridge.tap(Bridge.L_DISCARD, listOf("snackbar_action"))
        Bridge.until(3000) { !Bridge.isCompose() }
    }
    fun discard(c: Context? = null) = act("جارٍ تجاهل الرسالة…") {
        askDiscard = false; discardNow(); delay(300)
        if (closeAfter && c != null) { closeAfter = false; to.clear(); cc.clear(); bcc.clear(); subject = ""; body = ""; scr = S.INBOX; end(c, null); return@act }
        scr = if (open != null && Bridge.isMessage()) S.READ else S.INBOX
        if (scr == S.INBOX) readList()
    }
    fun pickDone(c: Context) = end(c, null)

    /** «امسح مستندًا وأرفقه»: الماسح يفتح (نفس ناسخ) والرد يستنى في أوتلوك، وبعدين نرجعوا لنفس الرسالة ونرفقوا. */
    fun scanAttach(c: Context) {
        if (!on || kind == Kind.PICK || busy != null) return
        val s = SendService.me ?: return
        if (noAttach()) return
        problem = null; scanning = true; Attach.away = true; Overlay.hide(s)
        ScanAttach.start(c)
    }
    /** قبل ما نفتحوا الماسح ولا المنتقي: لو أوتلوك ما فيهش زر إرفاق نعرفوه نقولوا توا (ما تتعبش في المسح على الفاضي). */
    private fun noAttach(): Boolean {
        if (Attach.attachButton() != null) return false
        SendService.me?.let { s -> runCatching { Probe.under = Probe.capture(s, "زر الإرفاق لم يُعثر عليه") } }
        problem = "لم يجد مِرسال زر الإرفاق في أوتلوك على هاتفك. أرفق الملف من أوتلوك نفسه، و«افحص أوتلوك» يسجّل شكل الشاشة لإصلاحه."
        return true
    }
    /** «ملف أو صورة»: منتقي ملفات الهاتف، والملف يتّرفق في نفس رسالة أوتلوك. */
    fun fromPhone(c: Context) {
        if (!on || kind == Kind.PICK || busy != null) return
        val s = SendService.me ?: return
        if (noAttach()) return
        problem = null; scanning = true; Attach.away = true; Overlay.hide(s)
        runCatching { c.startActivity(Intent(c, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { resume(c, null) }
    }
    /** رجعنا من الماسح: أوتلوك قدّام على نفس الرسالة، والغطاء يرجع، ونرفقوا لو فيه ملف. */
    fun resume(c: Context, f: java.io.File?, picked: Boolean = false) {
        scanning = false; Attach.away = false
        val s = SendService.me
        if (!on || s == null) { if (f != null) { lastProblem = "أُغلق البريد قبل الإرفاق. الملف محفوظ باسم «${f.name}» في «مِرسال» داخل منتقي الملفات."; Nav.say("أُغلق البريد قبل الإرفاق", true) }; return }
        // الغطاء يرجع توا (قبل ما أوتلوك يرجع قدّام)، باش التركيز يقعد مع أوتلوك ونشوفوه
        Overlay.show(s)
        if (picked && f == null) return
        act(if (f != null) "جارٍ الإرفاق في أوتلوك…" else null) {
            if (!Bridge.until(4000) { Bridge.isCompose() }) {
                // ما رجعش أوتلوك قدّام وحده: نجيبوه (مهمته زي ما هي بنفس الرسالة)
                if (Outlook.pkg != c.packageName) runCatching { c.packageManager.getLaunchIntentForPackage(Outlook.pkg)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                Bridge.until(4000) { Bridge.isCompose() }
            }
            if (!Bridge.isCompose()) { fail(c, if (f != null) "أُغلقت رسالة أوتلوك قبل الإرفاق. الملف محفوظ باسم «${f.name}» في «مِرسال» داخل منتقي الملفات." else "أُغلقت رسالة أوتلوك أثناء المسح."); return@act }
            if (f != null) { val p = Attach.attach(c, f, Attach.pendingPages); problem = p; if (p == null) note = "أُرفق في أوتلوك ✓" }
        }
    }
    /** «ملف أو صورة من الهاتف»: زر الإرفاق في أوتلوك نفسه، وانت تختار، ونرجعوا لمِرسال لما تخلص. */
    fun removeAttach(i: Attach.Item) = act("جارٍ إزالة المرفق من أوتلوك…") { problem = Attach.remove(i) }

    fun name(k: Bridge.F) = when (k) { Bridge.F.TO -> "إلى"; Bridge.F.CC -> "نسخة"; Bridge.F.BCC -> "مخفية"; Bridge.F.SUBJECT -> "الموضوع"; Bridge.F.BODY -> "النص" }
}

// ======================= الشاشات (فوق أوتلوك) =======================

private val Avatars = listOf(Color(0xFF3F74B5), Color(0xFFE0B23A), Color(0xFF7B7F84), Color(0xFF1E9E6A), Color(0xFF8A6110), Color(0xFFB5523F))
private fun avColor(s: String) = Avatars[(s.hashCode() and 0x7fffffff) % Avatars.size]
private fun initials(s: String): String {
    val w = s.trim().split(' ', '.', '_').filter { it.isNotBlank() && it != "ال" }
    return (w.take(2).joinToString("") { it.removePrefix("ال").take(1) }).uppercase().ifEmpty { "؟" }
}

@Composable fun Avatar(name: String, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(avColor(name)), Alignment.Center) { Text(initials(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size * .36f).sp) }
}

/** نزول تحت شريط الحالة: لو Compose يعرف طوله نستعملوه، وإلا المسافة اللي تقاست من نافذة الغطاء. */
@Composable private fun barPad(): Modifier {
    val d = androidx.compose.ui.platform.LocalDensity.current
    val got = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(d)
    return if (got > 0) Modifier.statusBarsPadding() else Modifier.padding(top = with(d) { Mail.barGap.toDp() })
}

@Composable fun MailRoot() = Ice {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IceTop, IceMid, IceLow)))) {
        when (Mail.scr) {
            Mail.S.INBOX -> MailInbox()
            Mail.S.READ -> MailRead()
            Mail.S.COMPOSE -> MailCompose()
            Mail.S.SEARCH -> MailSearch()
        }
        FolderSheet()
        DiscardAsk()
        val n = Mail.note
        LaunchedEffect(n) { if (n != null) { delay(2600); Mail.note = null } }
        AnimatedVisibility(n != null, Modifier.align(Alignment.TopCenter).then(barPad()).padding(top = 8.dp), enter = fadeIn(), exit = fadeOut()) {
            Text(n ?: "", Modifier.clip(RoundedCornerShape(16.dp)).background(Ink).padding(horizontal = 20.dp, vertical = 12.dp), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable private fun MailHeader(title: String, sub: String, back: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().then(barPad()).padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.5.sp, color = Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
        if (back != null) CircleBtn(Icons.Rounded.ChevronLeft, "رجوع", back)
        val c = LocalContext.current
        CircleBtn(Icons.Rounded.Close, "أغلق البريد") { Mail.close(c) }
    }
}

@Composable private fun CircleBtn(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.padding(start = 8.dp).size(44.dp).clip(CircleShape).background(Card1).border(1.dp, GoldEdge, CircleShape).press(onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        Icon(icon, null, tint = GoldDeep, modifier = Modifier.size(24.dp))
    }
}

/** شريط فوق: من وين البيانات، ولا شنو الخلل. */
@Composable private fun Banner() {
    val p = Mail.problem; val b = Mail.busy
    val (t, s, col) = when {
        p != null -> Triple(p, "افتح أوتلوك ›", Bad)
        b != null -> Triple(b, "أوتلوك يعمل خلف مِرسال", Info)
        else -> Triple("مأخوذ من أوتلوك في الخلفية", if (Mail.updated > 0) "حُدّث " + android.text.format.DateFormat.format("h:mm", Mail.updated) else "", Ok)
    }
    val c = LocalContext.current
    Row(Modifier.padding(horizontal = 18.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card1).border(1.dp, GoldEdge, RoundedCornerShape(16.dp))
        .then(if (p != null) Modifier.press { Mail.end(c, null, outlook = true) } else Modifier).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (b != null && p == null) CircularProgressIndicator(Modifier.size(16.dp), color = Info, strokeWidth = 2.dp) else Box(Modifier.size(9.dp).clip(CircleShape).background(col))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink); if (s.isNotEmpty()) Text(s, fontSize = 11.sp, color = if (p != null) Info else Sub) }
    }
}

@Composable private fun MailTabs() {
    val c = LocalContext.current
    val items = listOf(Triple("إرسال", Icons.Rounded.Send, 0), Triple("البريد", Icons.Rounded.Mail, 1), Triple("الحساب", Icons.Rounded.Person, 2))
    Column(Modifier.fillMaxWidth().background(Card1)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .45f)))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(66.dp)) {
            items.forEach { (t, ic, i) ->
                val on = i == 1
                Column(Modifier.weight(1f).fillMaxHeight().press { if (!on) Mail.end(c, i) }.semantics { contentDescription = t }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (on) GoldDeep else Color.Transparent))
                    Spacer(Modifier.height(7.dp)); Icon(ic, null, tint = if (on) GoldDeep else Mute, modifier = Modifier.size(25.dp)); Text(t, fontSize = 12.sp, color = if (on) GoldDeep else Mute, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable private fun MailInbox() {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        MailHeader(Mail.folder, "حساب العمل · " + Mail.rows.count { it.unread }.let { if (it > 0) "$it غير مقروءة" else "كلها مقروءة" }, null) {
            CircleBtn(Icons.Rounded.Search, "ابحث في البريد") { Mail.openSearch() }
            CircleBtn(Icons.Rounded.Menu, "افتح المجلدات") { Mail.openFolders() }
        }
        Banner()
        Spacer(Modifier.height(8.dp))
        val st = rememberLazyListState()
        // نزيدوا الأقدم بس لما تنزل انت لآخر القايمة (مش لما القايمة قصيرة وتبان كلها)
        // (اللمسة تتحسب حتى لو القايمة قصيرة وما تتمررش)
        var touched by remember(Mail.folder) { mutableStateOf(false) }
        LaunchedEffect(st.isScrollInProgress) { if (st.isScrollInProgress) touched = true }
        val atEnd by remember { derivedStateOf { touched && st.layoutInfo.visibleItemsInfo.lastOrNull()?.index == st.layoutInfo.totalItemsCount - 1 && st.layoutInfo.totalItemsCount > 4 } }
        LaunchedEffect(atEnd) { if (atEnd) Mail.more() }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), st, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                if (Mail.rows.isEmpty() && Mail.busy == null) item { Text(if (Mail.problem == null) "لا توجد رسائل في ${Mail.folder}" else "", color = Mute, modifier = Modifier.fillMaxWidth().padding(top = 40.dp), textAlign = TextAlign.Center) }
                items(Mail.rows) { r -> MailRowView(r) { Mail.openRow(r) } }
                if (Mail.rows.size >= 5) item { Text("الأقدم ›", color = Info, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().press { Mail.more() }.semantics { contentDescription = "حمّل الرسائل الأقدم" }.padding(14.dp)) }
                item { Spacer(Modifier.height(90.dp)) }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(62.dp).clip(RoundedCornerShape(20.dp)).background(GoldGrad).press { Mail.compose(c, Mail.Kind.NEW) }.semantics { contentDescription = "رسالة جديدة" }, Alignment.Center) {
                Icon(Icons.Rounded.Edit, null, tint = Ink, modifier = Modifier.size(26.dp))
            }
            Row(Modifier.align(Alignment.BottomStart).padding(18.dp).clip(RoundedCornerShape(16.dp)).background(Card1).border(1.dp, GoldEdge, RoundedCornerShape(16.dp)).press { Mail.refresh() }.semantics { contentDescription = "حدّث" }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Refresh, null, tint = GoldDeep, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("حدّث", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        MailTabs()
    }
}

@Composable private fun MailRowView(r: MLogic.Row, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().press(onClick = onClick).semantics { contentDescription = "رسالة من ${r.sender}: ${r.subject}" }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.Top) {
            Avatar(r.sender)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.sender, fontWeight = if (r.unread) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(r.time, fontSize = 11.sp, color = if (r.unread) GoldDeep else Mute, fontWeight = if (r.unread) FontWeight.Bold else FontWeight.Normal)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.subject, fontWeight = if (r.unread) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp, color = if (r.unread) Ink else Sub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (r.attach) Icon(Icons.Rounded.AttachFile, null, tint = Mute, modifier = Modifier.size(15.dp))
                    if (r.unread) Box(Modifier.padding(start = 6.dp).size(8.dp).clip(CircleShape).background(GoldDeep))
                }
                if (r.preview.isNotEmpty()) Text(r.preview, fontSize = 12.sp, color = Mute, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Divider()
    }
}

@Composable private fun FolderSheet() {
    AnimatedVisibility(Mail.showFolders, enter = fadeIn(), exit = fadeOut()) {
        val c = LocalContext.current
        Box(Modifier.fillMaxSize().background(Color(0x591E2A38)).clickable(remember { MutableInteractionSource() }, null) { Mail.back(c) }, Alignment.CenterEnd) {
            Column(Modifier.fillMaxHeight().fillMaxWidth(.82f).background(Card1).clickable(remember { MutableInteractionSource() }, null) {}.then(barPad()).navigationBarsPadding().padding(18.dp).verticalScroll(rememberScrollState())) {
                Text("المجلدات", fontSize = 24.sp, fontWeight = FontWeight.Bold); if (M.account.isNotBlank()) Text(M.account, color = Sub, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Mail.folders.forEach { (f, n) ->
                    val on = f == Mail.folder
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFFFFF5DC) else Color.Transparent).press { Mail.pickFolder(f) }.semantics { contentDescription = "مجلد $f" }.padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(folderIcon(f), null, tint = if (on) GoldDeep else Sub, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
                        Text(f, Modifier.weight(1f), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                        if (n > 0) Text("$n", color = if (on) GoldDeep else Mute, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Text("المجلدات مأخوذة من أوتلوك نفسه بأسمائها", color = Mute, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}
private fun folderIcon(f: String): ImageVector = when {
    f.contains("وارد") || f.equals("inbox", true) -> Icons.Rounded.Inbox
    f.contains("مرسل") || f.startsWith("sent", true) -> Icons.Rounded.Send
    f.contains("مسود") || f.startsWith("draft", true) -> Icons.Rounded.Drafts
    f.contains("محذوف") || f.startsWith("delete", true) -> Icons.Rounded.Delete
    f.contains("أرشيف") || f.contains("مؤرشف") || f.startsWith("archive", true) -> Icons.Rounded.Archive
    f.contains("هام") || f.startsWith("junk", true) -> Icons.Rounded.Report
    else -> Icons.Rounded.Folder
}

@Composable private fun MailRead() {
    val c = LocalContext.current; val r = Mail.open
    Column(Modifier.fillMaxSize()) {
        MailHeader(r?.subject?.ifBlank { "(بلا موضوع)" } ?: "", Mail.folder + (r?.time?.let { " · $it" } ?: ""), { Mail.back(c) })
        Banner()
        Column(Modifier.weight(1f).padding(horizontal = 18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.height(4.dp))
            if (r != null) IceCard {
                val h = Mail.head
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.sender, 44); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.sender, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (h.from.isNotEmpty() && h.from != r.sender) Text(h.from, color = Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(r.time, color = Sub, fontSize = 12.sp)
                }
                if (h.to.isNotEmpty()) Text("إلى: ${h.to}", color = Sub, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (h.cc.isNotEmpty()) Text("نسخة: ${h.cc}", color = Sub, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IceCard(fill = Color(0xFFF7FAFD)) {
                if (Mail.lines.isEmpty()) Text("لم يُظهر أوتلوك نص هذه الرسالة لمِرسال. يمكنك قراءتها في أوتلوك نفسه.", color = Sub, fontSize = 14.sp, lineHeight = 22.sp)
                Mail.lines.forEach { Text(it, fontSize = 14.5.sp, lineHeight = 24.sp, modifier = Modifier.fillMaxWidth()) }
            }
            Text(if (Mail.lines.isEmpty()) "افتح الرسالة في أوتلوك ›" else "الصور والتنسيق الكامل والمرفقات في أوتلوك ›", color = Info, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.press { Mail.end(c, null, outlook = true) }.padding(4.dp))
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // «رد» هو الزر الذهبي: الرد على الكل يكون باختيار مقصود، مش بالغلط
            GoldButton("رد", Icons.Rounded.Reply, Modifier.weight(1f)) { Mail.compose(c, Mail.Kind.REPLY) }
            LineButton("رد على الكل", Icons.Rounded.ReplyAll, Modifier.weight(1.2f), Ink) { Mail.compose(c, Mail.Kind.REPLY_ALL) }
            LineButton("تحويل", Icons.Rounded.Forward, Modifier.weight(1f), Ink) { Mail.compose(c, Mail.Kind.FORWARD) }
        }
    }
}

@Composable private fun MailSearch() {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        MailHeader("بحث", "في ${Mail.folder} وكل البريد، من أوتلوك", { Mail.back(c) })
        Banner()
        Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IceInput(Mail.searchQ, { Mail.searchQ = it }, "", Modifier.weight(1f), hint = "ابحث عن اسم أو موضوع")
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(GoldGrad).press(Mail.searchQ.isNotBlank()) { Mail.search(Mail.searchQ.trim()) }.semantics { contentDescription = "ابحث" }, Alignment.Center) { Icon(Icons.Rounded.Search, null, tint = Ink) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 18.dp)) { items(Mail.rows) { r -> MailRowView(r) { Mail.openRow(r) } } }
    }
}

@Composable private fun MailCompose() {
    val c = LocalContext.current; val pick = Mail.kind == Mail.Kind.PICK
    var showCc by remember { mutableStateOf(Mail.cc.isNotEmpty() || Mail.bcc.isNotEmpty()) }
    Column(Modifier.fillMaxSize().imePadding()) {
        MailHeader(Mail.kind.title, if (pick) "اكتب حرفين لتظهر الأسماء من دليل أوتلوك" else "خانات أوتلوك نفسها وبالترتيب نفسه", { Mail.back(c) })
        Banner()
        Column(Modifier.weight(1f).padding(horizontal = 18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.height(4.dp))
            IceCard(pad = 12.dp) {
                RecipRow(Bridge.F.TO, trailing = if (pick) null else ({ Icon(if (showCc) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Sub, modifier = Modifier.size(28.dp).press { showCc = !showCc }.semantics { contentDescription = "نسخة ومخفية" }) }))
                if (showCc && !pick) { Divider(); RecipRow(Bridge.F.CC); Divider(); RecipRow(Bridge.F.BCC) }
                if (!pick) {
                    Divider()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("الموضوع", color = Sub, fontSize = 13.sp, modifier = Modifier.width(62.dp))
                        if (Mail.subjectFixed) Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Card2).semantics { contentDescription = "موضوع أوتلوك" }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text("يبقى موضوع أوتلوك كما هو", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink)
                            Mail.open?.subject?.takeIf { it.isNotBlank() }?.let { Text("رد على: $it", fontSize = 12.sp, color = Sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        else IceInput(Mail.subject, { Mail.putSubject(it) }, "", Modifier.weight(1f), hint = "الموضوع")
                    }
                }
            }
            SuggList()
            if (!pick) {
                IceInput(Mail.body, { Mail.body = it }, "", hint = "اكتب رسالتك", lines = 6)
                Text(if (Mail.kind == Mail.Kind.NEW) "يُضاف توقيعك في أوتلوك تلقائيًا في الأسفل" else "تظهر الرسالة الأصلية أسفل ردك كما في أوتلوك", color = GoldInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                AttachList()
            }
            Spacer(Modifier.height(6.dp))
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (pick) GoldButton(if (Mail.picked.isEmpty()) "رجوع" else "أضفهم (${Mail.picked.size})", Icons.Rounded.Check) { Mail.pickDone(c) }
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    LineButton("امسح مستندًا", Icons.Rounded.DocumentScanner, Modifier.weight(1f), color = Ink, enabled = Mail.busy == null) { Mail.scanAttach(c) }
                    LineButton("ملف أو صورة", Icons.Rounded.AttachFile, Modifier.weight(1f), color = Ink, enabled = Mail.busy == null) { Mail.fromPhone(c) }
                }
                GoldButton("أرسل الآن", busy = Mail.busy == "جارٍ الإرسال…") { Mail.send(c) }
            }
        }
    }
}

/** المرفقات اللي في رسالة أوتلوك نفسها. ✕ يبان بس لو أوتلوك فيه زر يشيل المرفق. */
@Composable private fun AttachList() {
    if (Attach.items.isEmpty() && Mail.busy != "جارٍ الإرفاق في أوتلوك…") return
    Text("المرفقات", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ink, modifier = Modifier.padding(top = 4.dp))
    Attach.items.toList().forEach { i ->
        IceCard(pad = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val pdf = i.name.endsWith(".pdf", true)
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (pdf) Color(0xFFFDECEC) else Card2), Alignment.Center) { Text(if (pdf) "PDF" else i.name.substringAfterLast('.', "ملف").uppercase().take(4), color = if (pdf) Bad else Sub, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(i.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val bits = listOfNotNull(if (i.pages > 0) pagesWord(i.pages) else null, if (i.size >= 0) size(i.size) else null, "مرفق في أوتلوك")
                    Text(bits.joinToString(" · "), color = Ok, fontSize = 12.sp)
                }
                if (i.removable) Box(Modifier.size(36.dp).clip(CircleShape).border(1.dp, Color(0xFFF0C8C8), CircleShape).press { Mail.removeAttach(i) }.semantics { contentDescription = "أزل المرفق " + i.name }, Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = Bad, modifier = Modifier.size(18.dp)) }
            }
        }
    }
    if (Mail.busy == "جارٍ الإرفاق في أوتلوك…") IceCard(fill = Color(0xFFFFF8EC), pad = 10.dp) {
        Text("جارٍ الإرفاق من زر الإرفاق في أوتلوك نفسه", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = GoldInk)
        Text("لا تغلق أوتلوك. الرد ومستلموه لا يتغيرون.", fontSize = 12.sp, color = Sub)
    }
}

@Composable private fun RecipRow(k: Bridge.F, trailing: (@Composable () -> Unit)? = null) {
    val l = Mail.recips(k); val c0 = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Mail.name(k), color = Sub, fontSize = 13.sp, modifier = Modifier.width(62.dp))
        Column(Modifier.weight(1f)) {
            if (Mail.fixedRecips) {
                if (l.isNotEmpty()) Flow { l.toList().forEach { who -> Chip(who) {} } }
                if (k == Bridge.F.TO) Text("المستلمون كما حددهم أوتلوك لهذا الرد. لتغييرهم افتح الرد في أوتلوك ›", color = Info, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).press { Mail.end(c0, null, outlook = true) })
            } else {
                if (l.isNotEmpty()) Flow { l.toList().forEach { who -> Chip("$who  ✕") { Mail.remove(k, who) } } }
                IceInput(if (Mail.typing == k) Mail.q else "", { Mail.type(k, it) }, "", hint = "اكتب حرفين…", mail = true, desc = "مستلم ${Mail.name(k)}")
            }
        }
        trailing?.invoke()
    }
}

@Composable private fun SuggList() {
    val k = Mail.typing ?: return
    if (Mail.q.trim().length < 2) return
    val local = remember(Mail.q, Phone.people, M.learned.size) { MLogic.search(MLogic.merge(M.people(), M.learned, Phone.people), Mail.q.trim(), 5) }
    val shown = MLogic.merge(Mail.sugg, local).take(8)
    IceCard(pad = 8.dp) {
        if (shown.isEmpty() && Mail.busy == null) Text("لا يوجد اسم يبدأ بـ «${Mail.q.trim()}»", color = Mute, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        shown.forEach { p ->
            Row(Modifier.fillMaxWidth().press { Mail.pick(p) }.semantics { contentDescription = "اختر " + p.name }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.name, 36); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(p.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(p.email, fontSize = 11.5.sp, color = Sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (Mail.dir) Row(Modifier.fillMaxWidth().press { Mail.searchDir() }.semantics { contentDescription = "البحث في الدليل" }.padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Info), Alignment.Center) { Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp)); Text("البحث في الدليل", color = Info, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable private fun DiscardAsk() {
    if (!Mail.askDiscard) return
    val c = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color(0x591E2A38)).clickable(remember { MutableInteractionSource() }, null) { Mail.askDiscard = false; Mail.cancelClose() }, Alignment.Center) {
        Column(Modifier.padding(28.dp).clip(RoundedCornerShape(24.dp)).background(Card1).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("تجاهل الرسالة؟", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("لم تُرسل بعد. ستُحذف من أوتلوك حتى لا تبقى مسودة.", color = Sub)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineButton("أكمل الكتابة", modifier = Modifier.weight(1f)) { Mail.askDiscard = false; Mail.cancelClose() }
                LineButton("نعم، تجاهلها", modifier = Modifier.weight(1f), color = Bad) { Mail.discard(c) }
            }
        }
    }
}
