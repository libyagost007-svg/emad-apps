package ly.emad.nasikh

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * حالات تحتاج تحضير من خارج التطبيق (ci.sh يشغّلها وحدة وحدة):
 * ذاكرة الهاتف مليانة، والتطبيق يتسكّر بالغصب وهو يعالج صفحة.
 */
@RunWith(AndroidJUnit4::class)
class EdgeTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "scen").apply { mkdirs() }; private val log = File(out, "scenarios.txt")
    /** سجل التجربة: لو الذاكرة مليانة (هذا بالضبط اللي نجربوه) الكتابة في السجل ما توقفش التجربة. */
    private fun put(t: String) { runCatching { log.appendText(t) } }
    private fun note(s: String) { put("edge: $s\n") }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { dev.takeScreenshot(File(out, "edge_timeout.png"), 1f, 85); fail(what) }; Thread.sleep(100) } }
    private fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun launch() { c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); dev.wait(Until.hasObject(By.pkg(c.packageName)), 20000); Thread.sleep(1500) }
    private fun wrap(n: String, f: () -> Unit) { put("\n== $n\n"); try { f(); put("$n: PASS\n") } catch (t: Throwable) { put("$n: FAIL ${t.message}\n${t.stackTraceToString().take(1200)}\n"); throw t } }

    @Test fun prepLowStorage() = wrap("e1_prep") {
        launch(); val d = Store.create(Mode.COLOR); listOf("p5.jpg", "p6.jpg").forEach { n -> val f = File(d.dir, "t" + System.nanoTime()); photo(n).copyTo(f, true); ins.runOnMainSync { Engine.add(d, f, null) } }
        until(300000, "المعالجة") { d.pages.size == 2 && d.pages.all { it.done } }; ins.runOnMainSync { d.title = "مستند الذاكرة المليانة"; d.autoTitle = false; Store.save(d) }
        CamTest.photo = null
    }

    @Test fun e1_lowStorage() = wrap("e1 الذاكرة مليانة") {
        val free = c.filesDir.usableSpace; note("free=${free / 1024 / 1024}MB"); launch(); dev.takeScreenshot(File(out, "edge_full_home.png"), 1f, 85)
        val d = Store.docs.firstOrNull { it.title == "مستند الذاكرة المليانة" } ?: throw AssertionError("المستند ما انحمّلش")
        // حفظ في التنزيلات وفيه مساحة ما تكفيش
        var msg: Pair<String, Boolean>? = null
        ins.runOnMainSync { Nav.note = null; Engine.scope.launchSafe({ msg = Nav.note ?: ("" to false) }) { repeat(40) { Engine.download(d) } } }
        until(240000, "الحفظ") { msg != null }; note("save -> $msg"); dev.takeScreenshot(File(out, "edge_full_save.png"), 1f, 85)
        assertTrue("رسالة واضحة إن الذاكرة مليانة", msg!!.second && msg!!.first.contains("ممتلئة"))
        // صفحة جديدة والذاكرة مليانة: ما يطيحش، وتطلع رسالة
        val f = File(c.cacheDir, "big.jpg"); runCatching { photo("p1.jpg").copyTo(f, true) }
        if (f.exists()) { ins.runOnMainSync { Nav.note = null; runCatching { Engine.add(d, f, null) } }; Thread.sleep(20000); note("add -> failed=${d.pages.lastOrNull()?.failed} note=${Nav.note}") }
        assertTrue("التطبيق شغال", dev.hasObject(By.pkg(c.packageName)))
    }

    @Test fun prepResume() = wrap("e2_prep") {
        launch(); val d = Store.create(Mode.COLOR); val p = PageItem(d); photo("p2.jpg").copyTo(p.raw, true)
        ins.runOnMainSync { d.pages.add(p); Store.keep(d); Store.save(d) }
        File(out, "resume_id.txt").writeText(d.id); note("prepared ${d.id} raw=${p.raw.length()}")
        // نحاكي إن التلفون تسكّر قبل المعالجة: ما نناديش Engine.add
    }

    @Test fun e2_resumeAfterKill() = wrap("e2 التطبيق تسكّر بالغصب وهو يعالج") {
        val id = File(out, "resume_id.txt").readText().trim(); launch()
        val d = Store.docs.firstOrNull { it.id == id } ?: throw AssertionError("المستند ضاع بعد السكّير")
        until(300000, "كمّل المعالجة بعد ما رجع فتح") { d.pages.all { it.done && it.out().exists() } }; until(120000, "التسمية") { !d.naming }
        note("resumed title=${d.title} failed=${d.pages[0].failed} raw left=${d.pages[0].raw.exists()}"); assertFalse(d.pages[0].failed); assertFalse(d.pages[0].raw.exists())
        dev.takeScreenshot(File(out, "edge_resumed.png"), 1f, 85)
    }
}
