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
    private val out by lazy { File(c.getExternalFilesDir(null), "shots").apply { mkdirs() } }
    private var n = 0
    fun shot(s: String) { runCatching { dev.takeScreenshot(File(out, "%s_%02d_%s.png".format(java.util.Locale.US, tag, n++, s)), 1f, 85) } }
    fun sh(cmd: String): String = ins.uiAutomation.executeShellCommand(cmd).let { p -> android.os.ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes().decodeToString() } }

    fun find(sel: BySelector, ms: Long = 12000): UiObject2? = dev.wait(Until.findObject(sel), ms)
    fun obj(t: String, ms: Long = 12000): UiObject2 {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { (dev.findObject(By.desc(t)) ?: dev.findObject(By.text(t)))?.let { return it }; Thread.sleep(150) }
        return dev.findObject(By.descStartsWith(t)) ?: dev.findObject(By.textStartsWith(t)) ?: run { shot("missing"); fail("ما ظهرش: $t"); throw IllegalStateException() }
    }
    fun tap(t: String, ms: Long = 12000) { repeat(6) { try { obj(t, ms).click(); Thread.sleep(450); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }; fail("ما قدرناش نضغط: $t") }
    fun type(desc: String, text: String) { repeat(6) { try { val o = find(By.desc(desc)) ?: run { shot("notype"); fail("خانة مش موجودة: $desc"); return }; o.click(); Thread.sleep(250); o.text = text; Thread.sleep(500); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } } }
    fun has(t: String, ms: Long = 4000) = dev.wait(Until.hasObject(By.textContains(t)), ms) || dev.wait(Until.hasObject(By.descContains(t)), 800)
    fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what) }; Thread.sleep(80) } }
    fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }

    fun service(on: Boolean) {
        val me = "${c.packageName}/ly.emad.nasikh.SendService"
        if (on) { sh("settings put secure enabled_accessibility_services $me"); sh("settings put secure accessibility_enabled 1"); until(15000, "الخدمة ما اشتغلتش") { SendService.me != null } }
        else { sh("settings delete secure enabled_accessibility_services"); until(15000, "الخدمة ما وقفتش") { !AutoSend.enabled(c) } }
    }

    /** نبداو من الصفر، وأوتلوك = الشاشة المزيّفة. */
    fun fresh(keepData: Boolean = false) {
        ins.runOnMainSync { if (!keepData) { M.reset(c); M.account = "" }; Nav.home(); MTabs.cur = 0; MSend.confirm = null; MSend.ask = null; MSend.wrong = null; MSend.noOutlook = false; MSend.pending = null; AutoSend.cancel() }
        FakeCompose.reset(); Outlook.pkg = c.packageName; Outlook.activity = "ly.emad.nasikh.FakeCompose"; AutoSend.limitMs = 15000; MSend.maxMb = 20
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        obj("مِرسال", 30000); Thread.sleep(800)
    }

    /** إدارة كاملة من الشاشة نفسها. */
    fun addDept(name: String, mail: String, tpl: String?) {
        tap("الإدارات والقوالب"); tap("إدارة جديدة"); type("اسم الإدارة", name)
        type("اكتب اسم ولا إيميل", mail); tap("زيد $mail")
        if (tpl != null) tap(tpl)
        shot("dept_$name"); tap("احفظ الإدارة"); Thread.sleep(600); dev.pressBack(); Thread.sleep(700)
    }
}
