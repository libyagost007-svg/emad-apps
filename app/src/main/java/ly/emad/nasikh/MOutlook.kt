package ly.emad.nasikh

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/** جهات الهاتف اللي عندها إيميل (أوتلوك يحطهم في التلفون لو «حفظ جهات الاتصال» شاغل). */
object Phone {
    @Volatile var people: List<MLogic.Person> = emptyList(); private set
    private val byMail = HashMap<String, String>()
    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    fun load(c: Context) {
        if (!allowed(c)) { people = emptyList(); return }
        val out = ArrayList<MLogic.Person>()
        runCatching {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { k ->
                while (k.moveToNext()) { val m = k.getString(0)?.trim() ?: continue; val n = k.getString(1)?.trim().orEmpty(); if (MLogic.isMail(m)) out.add(MLogic.Person(n.ifBlank { m }, m.lowercase(), 0, true)) }
            }
        }
        synchronized(byMail) { byMail.clear(); out.forEach { byMail[it.email] = it.name } }
        people = out
    }
    fun name(mail: String): String? = synchronized(byMail) { byMail[mail.lowercase()] }
}

object Outlook {
    const val PKG = "com.microsoft.office.outlook"
    /** للاختبار: تطبيق بدل أوتلوك. */
    @Volatile var pkg = PKG
    @Volatile var activity: String? = null
    /** للاختبار: شاشة الوارد بدل أوتلوك. */
    @Volatile var inboxActivity: String? = null
    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    fun intent(c: Context, to: List<String>, cc: List<String>, subject: String, body: String, file: File?): Intent {
        val i = Intent(Intent.ACTION_SEND)
        val a = activity; if (a != null) i.component = ComponentName(pkg, a) else i.setPackage(pkg)
        i.putExtra(Intent.EXTRA_EMAIL, to.toTypedArray())
        if (cc.isNotEmpty()) i.putExtra(Intent.EXTRA_CC, cc.toTypedArray())
        i.putExtra(Intent.EXTRA_SUBJECT, subject)
        i.putExtra(Intent.EXTRA_TEXT, body)
        if (file != null) {
            val u = FileProvider.getUriForFile(c, c.packageName + ".files", file)
            i.type = "application/pdf"; i.putExtra(Intent.EXTRA_STREAM, u); i.clipData = ClipData.newRawUri(file.name, u); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else i.type = "text/plain"
        return i
    }

    fun store(c: Context) = runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}

/** شغل الإرسال الواحد: مِرسال يستنى شاشة الكتابة في أوتلوك ويضغط «إرسال». */
class Job(val entryId: String, val subject: String, val to: List<String>, val cc: List<String>, val account: String, val pkg: String, val limitMs: Long) {
    val started = SystemClock.uptimeMillis()
    var clickedAt = 0L
    var seen = false
}

object AutoSend {
    @Volatile var job: Job? = null
    /** آخر نتيجة، باش الشاشة تقولها. */
    var result by mutableStateOf<Pair<String, Sent>?>(null)
    /** للاختبار: ثواني الاستنا قبل ما نقولوا «ما لقيتش زر الإرسال». */
    @Volatile var limitMs = 15000L

    fun enabled(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(c, SendService::class.java)
        return s.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
    fun openSettings(c: Context) = runCatching { c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun arm(j: Job) { job = j; result = null; SendService.me?.let { it.only(j.pkg); it.kick() } }
    fun done(j: Job, s: Sent) { if (job === j) job = null; M.mark(j.entryId, s); result = j.entryId to s }
    fun cancel() { job = null }

    private val labels = setOf("send", "إرسال", "ارسال", "أرسل", "ارسل", "إرسال الرسالة", "send message", "envoyer")
    private val bad = listOf("later", "schedul", "لاحق", "جدول", "draft", "مسودة")

    /** هل هذا زر الإرسال؟ بالاسم الظاهر ولا بالمعرّف. */
    fun isSend(n: AccessibilityNodeInfo): Boolean {
        val d = (n.contentDescription ?: "").toString().trim().lowercase(); val t = (n.text ?: "").toString().trim().lowercase()
        val id = (n.viewIdResourceName ?: "").substringAfter(":id/").lowercase()
        if (bad.any { d.contains(it) || t.contains(it) || id.contains(it) }) return false
        if (n.className?.toString()?.contains("EditText") == true) return false
        return d in labels || t in labels || id == "send" || id.endsWith("_send") || id.startsWith("send_") || id.contains("action_send") || id.contains("compose_send") || id.contains("send_button")
    }

    fun all(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>(); val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root)
        while (q.isNotEmpty() && out.size < 3000) { val n = q.removeFirst(); out.add(n); for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) } }
        return out
    }

    fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? { var x: AccessibilityNodeInfo? = n; var k = 0; while (x != null && k < 5) { if (x.isClickable && x.isEnabled) return x; x = x.parent; k++ }; return null }

    /** الرسالة اللي فاتحة هي رسالتنا: الموضوع ظاهر في الشاشة. */
    fun ours(nodes: List<AccessibilityNodeInfo>, subject: String): Boolean {
        val key = subject.trim().take(24); if (key.isEmpty()) return false
        return nodes.any { (it.text ?: "").toString().contains(key) }
    }

    /** أوتلوك فاتح بحساب ثاني؟ لو فيه إيميل ظاهر مش من المستلمين ومش حساب العمل. */
    /** شاشة الكتابة لسه فاتحة: الموضوع داخل خانة كتابة (مش سطر في قائمة الرسايل). */
    fun composing(nodes: List<AccessibilityNodeInfo>, subject: String): Boolean {
        val key = subject.trim().take(24); if (key.isEmpty()) return false
        return nodes.any { (it.isEditable || it.className?.toString()?.contains("EditText") == true) && (it.text ?: "").toString().contains(key) }
    }

    fun wrongAccount(nodes: List<AccessibilityNodeInfo>, j: Job): Boolean {
        if (j.account.isBlank()) return false
        val ours = (j.to + j.cc).map { it.lowercase() }.toSet(); val acc = j.account.trim().lowercase()
        val mails = nodes.flatMap { listOf((it.text ?: "").toString(), (it.contentDescription ?: "").toString()) }
            .flatMap { s -> Regex("[^@\\s,;<>()\"]+@[^@\\s,;<>()\"]+\\.[A-Za-z]{2,}").findAll(s).map { it.value.lowercase() }.toList() }
        if (mails.any { it == acc }) return false
        return mails.any { it !in ours }
    }
}

class SendService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { check(); if (AutoSend.job != null) h.postDelayed(this, 350) } }
    fun kick() { h.removeCallbacks(tick); h.post(tick) }

    override fun onServiceConnected() { me = this; only(AutoSend.job?.pkg ?: Outlook.pkg); if (AutoSend.job != null) kick() }
    /** أندرويد ما يبعتلناش إلا أحداث أوتلوك: صفر شغل وصفر بطارية وقت أي تطبيق ثاني. */
    fun only(pkg: String) { runCatching { serviceInfo = serviceInfo.apply { packageNames = arrayOf(pkg) } } }
    override fun onDestroy() { if (me === this) me = null; h.removeCallbacks(tick); h.removeCallbacks(changed); h.removeCallbacks(guard); h.removeCallbacks(confirm); if (Mail.on) Mail.leave(this); Overlay.hide(this); super.onDestroy() }
    override fun onInterrupt() {}
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString()
        // البريد مفتوح وطلعت لتطبيق ثاني (الرئيسية، التطبيقات الأخيرة، مكالمة…): الغطاء ينشال على طول.
        // ما نقروش محتوى التطبيقات الثانية: اسم التطبيق اللي قدّام بس.
        // نتأكدوا بعد لحظة إنه فعلاً قدّام (حركة الانتقال بين شاشتين ممكن تبعت حدث من الشاشة الرئيسية وهي مش قدّام)
        if (watching && e?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != null && !allowed(pkg) && fullApp(e.windowId)) { h.removeCallbacks(confirm); h.postDelayed(confirm, 600); return }
        if (watching && pkg == Outlook.pkg) { h.removeCallbacks(changed); h.postDelayed(changed, 1200) }
        val j = AutoSend.job ?: return; if (e?.packageName?.toString() == j.pkg) kick()
    }
    /** البريد مفتوح: نسمعوا لتغييرات أوتلوك (رسالة جديدة) ونقروا النوافذ كلها. وقت ما يسكّر نوقفوا. */
    private var watching = false
    private val changed = Runnable { Mail.changed() }
    fun watch(on: Boolean) {
        watching = on; h.removeCallbacks(guard); if (!on) h.removeCallbacks(changed) else h.postDelayed(guard, 1000)
        // وقت البريد بس: نسمعوا لتبدّل التطبيق اللي قدّام من كل التطبيقات (باش نعرفوا لو طلعت)، وبعدها نرجعوا لأوتلوك بس
        runCatching { serviceInfo = serviceInfo.apply { flags = if (on) flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS else flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv(); packageNames = if (on) null else arrayOf(Outlook.pkg) } }
    }
    /** الفحص يحتاج يشوف نوافذ أوتلوك كلها. */
    fun windowsOn() { runCatching { serviceInfo = serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS } } }
    /**
     * وقت الفحص: أحداث تبدّل النوافذ لازم توصل (ما عندهاش اسم تطبيق، فقيد «أوتلوك بس» يحجبها)،
     * وإلا قايمة النوافذ اللي عند مِرسال تقعد قديمة: الفحص الثاني سجّل مِرسال قدّام وأوتلوك فاتح.
     */
    fun probeMode(on: Boolean) {
        if (watching) return
        runCatching { serviceInfo = serviceInfo.apply { flags = if (on) flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS else flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv(); packageNames = if (on) null else arrayOf(Outlook.pkg) } }
        fresh()
    }
    /** نمسحوا نسخة النوافذ والعناصر المحفوظة عند مِرسال (أندرويد 13 وفوق) باش نقروا اللي في الشاشة توّا. */
    fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { clearCache() } }
    /** نافذة تطبيق كاملة (مش كيبورد ولا قايمة اقتراحات ولا نافذة صغيرة فوق أوتلوك). */
    private fun fullApp(id: Int): Boolean {
        val w = runCatching { windows.firstOrNull { it.id == id } }.getOrNull() ?: return true
        if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) return false
        val r = android.graphics.Rect(); w.getBoundsInScreen(r); val dm = resources.displayMetrics
        return r.width() >= dm.widthPixels * 0.9 && r.height() >= dm.heightPixels * 0.6
    }
    /** التطبيقات اللي ما يسكّرش عليها البريد: أوتلوك، مِرسال، الكيبورد، وشريط النظام. */
    private fun allowed(pkg: String): Boolean {
        if (pkg == Outlook.pkg || pkg == packageName || pkg == "com.android.systemui") return true
        // منتقي الملفات وقت ما مِرسال يرفق ملف في رسالة أوتلوك
        if (Attach.picking) return true
        // الماسح ولا منتقي ملفات الهاتف مفتوح من الرسالة: أي تطبيق إلا الشاشة الرئيسية
        if (Attach.away) return pkg != home()
        val ime = runCatching { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD) }.getOrNull()?.substringBefore('/')
        return pkg == ime
    }
    private fun front(): String? = runCatching { windows.firstOrNull { it.isActive && it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }?.root?.packageName?.toString() }.getOrNull()
    private var away = 0
    private fun home(): String? = runCatching { packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName }.getOrNull()
    private val confirm = Runnable { if (watching) front()?.takeIf { !allowed(it) }?.let { Mail.why = "تطبيق قدّام: $it"; Mail.leave(this) } }
    /** حارس كل ثانية وقت البريد بس: مكالمة، تطبيق ثاني قدّام، أوتلوك ما يردّش، ولا غطاء بلا بريد. */
    private val guard = object : Runnable { override fun run() {
        if (!watching) return
        if (Overlay.shown && !Mail.on) { Overlay.hide(this@SendService); return }
        val mode = runCatching { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).mode }.getOrDefault(0)
        if (mode == android.media.AudioManager.MODE_RINGTONE || mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION) { Mail.why = "مكالمة"; Mail.leave(this@SendService); return }
        val front = front()
        // الماسح ولا منتقي ملفات الهاتف مفتوح من الرسالة: أي تطبيق مسموح إلا الشاشة الرئيسية
        if (Attach.away) {
            if (front != null && front == home()) { Attach.away = false; Mail.why = "الرئيسية أثناء المسح أو اختيار ملف"; Mail.leave(this@SendService); return }
            h.postDelayed(this, 1000); return
        }
        // مرتين ورا بعض (ثانيتين) باش ما نسكّروش في نص حركة انتقال
        if (front != null && !allowed(front)) { if (++away >= 2) { away = 0; Mail.why = "النافذة النشطة: $front"; Mail.leave(this@SendService); return } } else away = 0
        if (Mail.busy != null && !Attach.picking && System.currentTimeMillis() - Mail.busySince > Mail.MAX_WAIT) { Mail.fail(this@SendService, "لم يستجب أوتلوك، فأُغلق البريد حتى لا يغطي الشاشة."); return }
        h.postDelayed(this, 1000)
    } }

    private fun check() {
        val j = AutoSend.job ?: return
        val now = SystemClock.uptimeMillis()
        // نوافذ أوتلوك كلها (مش بس النافذة النشطة: الكيبورد ولا قايمة منبثقة ممكن تكون هي النشطة)
        val roots = Bridge.roots().ifEmpty { listOfNotNull(runCatching { rootInActiveWindow }.getOrNull()?.takeIf { it.packageName?.toString() == j.pkg }) }
        val inApp = roots.isNotEmpty()
        val nodes = roots.flatMap { AutoSend.all(it) }
        val ours = inApp && AutoSend.ours(nodes, j.subject)
        if (j.clickedAt > 0) {
            // ضغطنا «إرسال»: لما شاشة الكتابة تسكّر، الرسالة طلعت
            if (!(inApp && AutoSend.composing(nodes, j.subject))) { AutoSend.done(j, Sent.SENT); back(); return }
            if (now - j.clickedAt > 8000) { AutoSend.done(j, Sent.UNSURE); return }
            return
        }
        if (now - j.started > j.limitMs) { AutoSend.done(j, Sent.UNSURE); return }
        if (!ours) return
        j.seen = true
        if (AutoSend.wrongAccount(nodes, j)) { AutoSend.done(j, Sent.WRONG); return }
        val btn = nodes.filter { AutoSend.isSend(it) && it.isVisibleToUser }.firstNotNullOfOrNull { AutoSend.clickable(it) } ?: return
        if (btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) j.clickedAt = now
    }

    /** نرجعوا لمِرسال بعد الإرسال. */
    private fun back() {
        h.postDelayed({
            val top = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            if (top != packageName) runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
        }, 900)
    }

    companion object { @Volatile var me: SendService? = null }
}
