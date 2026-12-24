package ly.emad.jalib

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.fail
import java.io.File

/** أدوات مشتركة لاختبارات 1.3: كل اختبار يكتب صوره وسجله في مجلد باسمه (part.sh يسحبه). */
open class TestKit(dirName: String) {
    val ins = InstrumentationRegistry.getInstrumentation(); val c = ins.targetContext; val dev = UiDevice.getInstance(ins)
    val out = File(c.getExternalFilesDir(null), dirName).apply { deleteRecursively(); mkdirs() }
    private var n = 1; private val log = StringBuilder()
    val srv = "http://10.0.2.2:8080"
    val clipUrl = "$srv/clip.mp4"

    fun shot(s: String) { runCatching { dev.takeScreenshot(File(out, "%02d-%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) } }
    fun note(s: String) { log.append(s).append('\n'); android.util.Log.i("jalib-test", s); File(out, "log.txt").writeText(log.toString()) }
    fun onScreen(o: UiObject2) = runCatching { val b = o.visibleBounds; b.width() > 4 && b.height() > 4 && b.centerX() in 0 until dev.displayWidth }.getOrDefault(false)
    fun find(t: String, ms: Long = 15000): UiObject2? {
        val end = System.currentTimeMillis() + ms
        while (true) {
            (dev.findObjects(By.textContains(t)) + dev.findObjects(By.descContains(t))).firstOrNull { onScreen(it) }?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(250)
        }
    }
    fun screenText(): String = dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.isNotBlank() }.distinct().take(50).joinToString(" | ")
    fun see(t: String, ms: Long = 20000): UiObject2 {
        val o = find(t, ms)
        if (o == null) {
            // موجود في الشجرة لكن مش محسوب «على الشاشة»؟ نكتبوا حدوده ونستعملوه لو حجمه معقول
            val all = dev.findObjects(By.textContains(t)) + dev.findObjects(By.descContains(t))
            all.forEach { x -> note("FOUND-OFFSCREEN «$t» bounds=${runCatching { x.visibleBounds }.getOrNull()} screen=${dev.displayWidth}x${dev.displayHeight}") }
            all.firstOrNull { x -> runCatching { x.visibleBounds.let { it.width() > 4 && it.height() > 4 } }.getOrDefault(false) }?.let { return it }
            shot("missing"); note("SCREEN: " + screenText()); fail("لم يظهر: $t")
        }
        return o!!
    }
    /** ينزل في الصفحة لين يبان النص (الشاشة الرئيسية طويلة لما تكون فيها قائمة). */
    fun seek(t: String, tries: Int = 8): UiObject2 {
        val x = dev.displayWidth / 2; val lo = dev.displayHeight * 2 / 3; val hi = dev.displayHeight / 3
        repeat(tries) { find(t, 700)?.let { return it }; dev.swipe(x, lo, x, hi, 25); Thread.sleep(500) }
        repeat(tries * 2) { find(t, 700)?.let { return it }; dev.swipe(x, hi, x, lo, 25); Thread.sleep(500) }
        return see(t, 2000)
    }
    fun gone(t: String, ms: Long = 4000) = find(t, ms) == null
    fun tap(t: String, ms: Long = 20000) {
        val o = see(t, ms)
        try { o.click() } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500); see(t, ms).click() }
    }
    fun until(ms: Long, what: String, f: () -> Boolean) {
        val e = System.currentTimeMillis() + ms
        while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); note("SCREEN: " + screenText()); fail(what + "\n" + Queue.jobs.joinToString("\n") { "${it.title} ${it.state} ${it.msg} ${it.progress}" }) }; Thread.sleep(250) }
    }
    fun clip(t: String) = ins.runOnMainSync { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("u", t)) }
    fun launch() = c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    fun act(): MainActivity? { var a: MainActivity? = null; ins.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull() }; return a }
    fun onMain(f: (MainActivity) -> Unit) { val a = act() ?: run { fail("جالب مش مفتوح"); return }; ins.runOnMainSync { f(a) } }
    fun sh(cmd: String): String = ins.uiAutomation.executeShellCommand(cmd).let { pfd -> android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() } }
    fun fresh() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        ins.runOnMainSync { Queue.jobs.clear(); Queue.save(); Library.items.clear(); Library.save() }
        Engine.forget()
        clip("بداية الاختبار")
        launch(); see("جالب", 30000); Thread.sleep(1500)
    }
    /** زر «جلب الفيديو»: الضغطة بعد قفل الكيبورد أحياناً ما توصلش، نتأكدوا إن الجلب بدا (عدّاد في التطبيق) ونعاودوا. */
    fun fetchTap() {
        for (i in 0 until 4) { val n = TestHooks.fetches; tap("جلب الفيديو"); val e = System.currentTimeMillis() + 3000
            while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150)
            if (TestHooks.fetches != n) return; note("fetch tap retry $i"); Thread.sleep(500) }
        fail("زر الجلب ما اشتغلش")
    }
    fun http(path: String): String = java.net.URL("$srv$path").openStream().use { it.readBytes().decodeToString() }
    fun waitLib(count: Int, ms: Long = 180000) = until(ms, "المكتبة ما وصلتش $count") { Library.items.size >= count }
}
