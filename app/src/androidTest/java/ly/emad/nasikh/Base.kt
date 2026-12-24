package ly.emad.nasikh

import android.app.UiAutomation
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import java.io.File

/** أدوات مشتركة للاختبارات: الضغط، الكتابة، الصور، وأوتلوك المزيّف. */
open class Base {
    val ins = InstrumentationRegistry.getInstrumentation()
    val c = ins.targetContext
    val dev: UiDevice by lazy {
        // لازم: من غيرها أندرويد يوقّف خدمة «الإرسال من ورا» وقت الاختبار
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout = 0L
        UiDevice.getInstance(ins)
    }
    open val tag = "t"
    val out by lazy { File(c.getExternalFilesDir(null), "shots").apply { mkdirs() } }
    private var n = 0
    fun shot(s: String) { runCatching { dev.takeScreenshot(File(out, "%s_%02d_%s.png".format(java.util.Locale.US, tag, n++, s)), 1f, 85) } }
    fun sh(cmd: String): String = dev.let { ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES) }.executeShellCommand(cmd).let { p -> android.os.ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes().decodeToString() } }

    fun find(sel: BySelector, ms: Long = 12000): UiObject2? = dev.wait(Until.findObject(sel), ms)
    private fun look(t: String) = dev.findObject(By.desc(t)) ?: dev.findObject(By.text(t))
    /** يلقى العنصر، ولو مش باين يمرّر الشاشة لين يلقاه. */
    fun obj(t: String, ms: Long = 12000): UiObject2 {
        val end = System.currentTimeMillis() + minOf(ms, 5000)
        while (System.currentTimeMillis() < end) { look(t)?.let { return it }; Thread.sleep(150) }
        val x = dev.displayWidth / 2; val a = dev.displayHeight * 42 / 100; val b = dev.displayHeight * 18 / 100
        repeat(6) { dev.swipe(x, a, x, b, 25); Thread.sleep(350); look(t)?.let { return it } }
        repeat(10) { dev.swipe(x, b, x, a, 25); Thread.sleep(350); look(t)?.let { return it } }
        val end2 = System.currentTimeMillis() + maxOf(0, ms - 5000)
        while (System.currentTimeMillis() < end2) { look(t)?.let { return it }; Thread.sleep(200) }
        return dev.findObject(By.descStartsWith(t)) ?: dev.findObject(By.textStartsWith(t)) ?: run { shot("missing"); fail("ما ظهرش: $t"); throw IllegalStateException() }
    }
    fun tap(t: String, ms: Long = 12000) { repeat(6) { try { obj(t, ms).click(); Thread.sleep(450); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }; fail("ما قدرناش نضغط: $t") }
    /**
     * يضغط بفعل إمكانية الوصول (مش بإحداثيات الشاشة): للعناصر اللي ممكن يغطيها الزر الثابت أسفل الشاشة
     * وهي لسه في الشجرة (UiAutomator يلقاها ويضغط على الزر اللي فوقها).
     */
    fun tapA11y(t: String) {
        obj(t)
        // التطبيق ما يحسبش ضغطة جاية في نفس ثانية ونص من آخر لمسة لو الشاشة تبدّلت بينهم (Nav.calm)؛ فعل إمكانية الوصول ما فيهش لمسة جديدة
        Thread.sleep(1700)
        val ua = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
            if (n == null) return null
            if (n.contentDescription?.toString() == t || n.text?.toString() == t) return n
            for (i in 0 until n.childCount) walk(n.getChild(i))?.let { return it }
            return null
        }
        val n = walk(ua.rootInActiveWindow) ?: run { fail("ما لقيناش: $t"); return }
        var c: android.view.accessibility.AccessibilityNodeInfo? = n
        while (c != null && !c.isClickable) c = c.parent
        assertTrue("ما انضغطش: $t", (c ?: n).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)); Thread.sleep(450)
    }
    /** يكتب في الخانة ويتأكد إن الكتابة دخلت. الوصف على غلاف الخانة، والكتابة نفسها في الـEditText اللي داخله. */
    private fun edit(o: UiObject2): UiObject2? = o.findObject(By.clazz("android.widget.EditText")) ?: if (o.className == "android.widget.EditText") o else dev.findObject(By.clazz("android.widget.EditText").focused(true))
    /** يسكّر الكيبورد لو مفتوح، باش ما يغطيش الأزرار اللي تحته. */
    /** المستند الجديد اللي انفتح في الاختبار هذا (مش مستند قديم من اختبار قبله). */
    fun newDoc(old: Set<String>) = Store.docs.firstOrNull { it.id !in old }
    fun hideKeys() { if (sh("dumpsys input_method").contains("mInputShown=true")) { dev.pressBack(); Thread.sleep(400) } }
    fun type(desc: String, text: String) {
        repeat(6) { try {
            val o = obj(desc); o.click(); Thread.sleep(350)
            val e = edit(find(By.desc(desc), 3000) ?: return@repeat) ?: return@repeat; e.text = text; Thread.sleep(500)
            val got = find(By.desc(desc), 2000)?.let { edit(it)?.text } ?: ""
            if (text.isEmpty() || got.contains(text.trim())) { hideKeys(); Thread.sleep(500); return }
        } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }
        shot("notype"); fail("ما قدرناش نكتبوا في: $desc")
    }
    /** لازم يبان، ولو ما بانش نصوّروا الشاشة قبل ما نوقفوا. */
    fun need(t: String, ms: Long = 8000) { if (!has(t, ms)) { shot("missing"); fail("ما بانش: $t") } }
    fun has(t: String, ms: Long = 4000) = dev.wait(Until.hasObject(By.textContains(t)), ms) || dev.wait(Until.hasObject(By.descContains(t)), 800)
    fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what + (if (Mail.why.isNotEmpty()) " | آخر تسكير: " + Mail.why else "")) }; Thread.sleep(80) } }
    fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }

    fun service(on: Boolean) {
        val me = "${c.packageName}/ly.emad.nasikh.SendService"
        // التطبيق انقفل وتفتح من جديد: الإعداد لو نفسه أندرويد ما يربطش الخدمة، فنمسحوه ونرجعوه
        if (on && SendService.me == null) { sh("settings delete secure enabled_accessibility_services"); Thread.sleep(800) }
        if (on) { sh("settings put secure enabled_accessibility_services $me"); sh("settings put secure accessibility_enabled 1"); until(15000, "الخدمة ما اشتغلتش") { SendService.me != null } }
        else { sh("settings delete secure enabled_accessibility_services"); until(15000, "الخدمة ما وقفتش") { !AutoSend.enabled(c) } }
    }

    /** نبداو من الصفر، وأوتلوك = الشاشة المزيّفة. */
    fun fresh(keepData: Boolean = false) {
        if (Mail.on) { ins.runOnMainSync { Mail.end(c, 0) }; until(15000, "البريد ما سكّرش") { !Mail.on && !Overlay.shown } }
        FakeData.reset(); ins.runOnMainSync { Mail.lastProblem = null; Probe.report = null }; Mail.why = ""; Probe.under = null; Outlook.inboxActivity = "ly.emad.nasikh.FakeInbox"
        ins.runOnMainSync { if (!keepData) { M.reset(c); M.account = "" }; Nav.home(); MTabs.cur = 0; MSend.confirm = null; MSend.ask = null; MSend.wrong = null; MSend.noOutlook = false; MSend.pending = null; AutoSend.cancel(); Prefs.init(c); Prefs.auto = true; Prefs.modeBtn = true; Prefs.askEach = false; Prefs.multi = false }
        ins.runOnMainSync { Fakes.closeAll() }
        FakeCompose.reset(); Outlook.pkg = c.packageName; Outlook.activity = "ly.emad.nasikh.FakeCompose"; AutoSend.limitMs = 15000; MSend.maxMb = 20
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        until(30000, "التطبيق ما فتحش") { look("مِرسال") != null || dev.hasObject(By.textStartsWith("هل أرسلت «")) }; Thread.sleep(800)
    }

    /** إدارة كاملة من الشاشة نفسها. */
    fun addDept(name: String, mail: String, tpl: String?) {
        tap("الإدارات والقوالب"); tap("إدارة جديدة"); type("اسم الإدارة", name)
        type("اكتب اسمًا أو بريدًا", mail); tap("أضف $mail")
        if (tpl != null) tap(tpl)
        shot("dept_$name"); tap("احفظ الإدارة"); Thread.sleep(600); dev.pressBack(); Thread.sleep(700)
    }
}
