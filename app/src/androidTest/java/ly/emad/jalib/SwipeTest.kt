package ly.emad.jalib

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * السحب بين التبويبات وكل حالات «شن يصير لو…»:
 * سحب للتبويب اللي بعده واللي قبله، الطرفين، سحبة قصيرة، سحبة مايلة، الصفحة تمشي مع الصبع،
 * ضغط زر وهي تتحرك، الرجوع، صفحة فوق التبويبات، الكيبورد، شريط القص، فلاتر المكتبة، قفل البصمة، تحميل شغّال.
 */
@RunWith(AndroidJUnit4::class)
class SwipeTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "swipe").apply { mkdirs() }
    private val labels = listOf("تحميل", "الطابور", "المكتبة", "تحويل")

    private fun shot(s: String) { dev.takeScreenshot(File(out, "$s.png"), 1f, 90) }
    /** يتنادى على الخيط الرئيسي بس. */
    private fun actMain(): MainActivity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().first()
    private fun act(): MainActivity { var a: MainActivity? = null; ins.runOnMainSync { a = actMain() }; return a!! }
    private fun tab(): Int { var t = -1; ins.runOnMainSync { t = actMain().tab }; return t }
    private fun nav(i: Int) = dev.wait(Until.findObject(By.desc(labels[i])), 10000)!!
    private fun pages(): Rect = dev.wait(Until.findObject(By.desc("صفحات جالب")), 10000)!!.visibleBounds
    private fun waitTab(t: Int, ms: Long = 4000) { val e = SystemClock.uptimeMillis() + ms; while (tab() != t && SystemClock.uptimeMillis() < e) Thread.sleep(50); Thread.sleep(500) }
    /** اتجاه حركة الصبع اللي يجيب التبويب اللي بعده: +1 لليمين (الواجهة من اليمين للشمال). يتحسب مرة في البداية. */
    private var dir = 1
    private fun nextDir(): Int = dir
    /** Compose يعلّم التبويب المختار «محدد» أو «مؤشَّر» حسب نوع الزر. */
    private fun sel(i: Int) = nav(i).let { it.isSelected || it.isChecked } || pillUnder(i)
    /** الحبة الزرقا الفاتحة (Ice) تحت أيقونة التبويب: نقرو لون نقطة داخل الحبة وبرا الأيقونة من صورة الشاشة. */
    private fun pillUnder(i: Int): Boolean {
        val b = nav(i).visibleBounds; val d = c.resources.displayMetrics.density
        val shot = ins.uiAutomation.takeScreenshot() ?: return false
        val px = shot.getPixel((b.centerX() - 22 * d).toInt(), (b.top + 16 * d).toInt())
        val r = android.graphics.Color.red(px); val g = android.graphics.Color.green(px); val bl = android.graphics.Color.blue(px)
        return bl > 230 && r in 200..240 && g in 225..250   // Ice = #E8F0FC، والأبيض 255,255,255
    }
    private fun onScreen(o: androidx.test.uiautomator.UiObject2) = runCatching { val b = o.visibleBounds; b.width() > 4 && b.height() > 4 && b.centerX() in 0 until dev.displayWidth }.getOrDefault(false)

    private fun swipe(dir: Int, frac: Float = .6f, steps: Int = 12, y: Int = -1) {
        val r = pages(); val cy = if (y > 0) y else r.centerY(); val half = (r.width() * frac / 2).toInt()
        dev.swipe(r.centerX() - dir * half, cy, r.centerX() + dir * half, cy, steps)
    }
    private fun swipeNext(frac: Float = .6f, steps: Int = 12) = swipe(nextDir(), frac, steps)
    private fun swipePrev(frac: Float = .6f, steps: Int = 12) = swipe(-nextDir(), frac, steps)

    // لمس يدوي حتى نوقفوا الصبع في النص ونشوفوا الحالة
    private var downAt = 0L
    private fun ev(a: Int, x: Float, y: Float) = ins.sendPointerSync(MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), a, x, y, 0))
    private fun dragTo(x0: Float, y: Float, x1: Float, steps: Int = 25) { for (k in 1..steps) { ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k / steps, y); Thread.sleep(16) } }

    private fun launch(t: Int = 0) {
        c.startActivity(Intent(c, MainActivity::class.java).putExtra("tab", t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertNotNull(dev.wait(Until.findObject(By.text("جالب")), 30000)); waitTab(t)
    }

    @Before fun setUp() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        ins.runOnMainSync { Prefs.saveLock(false) }; TestHooks.info = null
        launch(0)
        dir = if (nav(1).visibleCenter.x < nav(0).visibleCenter.x) 1 else -1
    }
    @After fun tearDown() { ins.runOnMainSync { Prefs.saveLock(false) }; TestHooks.info = null }

    @Test fun t01_swipeWalksThroughAllTabsBothWays() {
        shot("01_home")
        for (t in 1..3) { swipeNext(); waitTab(t); assertEquals("السحب للتبويب رقم $t", t, tab()); assertTrue(labels[t] + " مختار", sel(t)); assertFalse(labels[t - 1] + " ما عادش مختار", pillUnder(t - 1)) }
        shot("01_last")
        for (t in 2 downTo 0) { swipePrev(); waitTab(t); assertEquals("الرجوع بالسحب للتبويب رقم $t", t, tab()) }
    }

    @Test fun t02_edgesStayPut() {
        swipePrev(); waitTab(0); assertEquals("قبل أول تبويب ما فيش شي", 0, tab())
        nav(3).click(); waitTab(3); swipeNext(); waitTab(3); assertEquals("بعد آخر تبويب ما فيش شي", 3, tab())
    }

    @Test fun t03_shortSlowDragSnapsBack() {
        swipeNext(frac = .18f, steps = 120); waitTab(0); assertEquals("سحبة قصيرة ترجع لمكانها", 0, tab())
    }

    @Test fun t04_mostlyVerticalDragDoesNotSwitch() {
        val r = pages(); val x = r.centerX(); val dx = nextDir() * r.width() / 8
        dev.swipe(x, r.top + r.height() * 3 / 4, x + dx, r.top + r.height() / 4, 15); waitTab(0)
        assertEquals("سحبة لفوق مايلة شوية ما تبدلش التبويب", 0, tab())
    }

    @Test fun t05_pageFollowsFingerAndIndicatorMovesOnlyOnRelease() {
        nav(1).click(); waitTab(1)
        val title = dev.wait(Until.findObject(By.text("الطابور")), 5000)!!.visibleBounds
        val r = pages(); val y = r.centerY().toFloat(); val x0 = r.centerX() - nextDir() * r.width() * .3f
        downAt = SystemClock.uptimeMillis(); ev(MotionEvent.ACTION_DOWN, x0, y)
        dragTo(x0, y, x0 + nextDir() * r.width() * .45f)
        Thread.sleep(400); shot("05_mid_drag")
        val moved = dev.findObject(By.text("الطابور"))?.visibleBounds
        // «المكتبة» مكتوبة في زر التبويب تحت، ولو بانت مرة ثانية يعني عنوان صفحة المكتبة داخل من الجنب
        var shown = emptyList<Int>(); ins.runOnMainSync { shown = actMain().visiblePages }
        val libVisible = 1 in shown && 2 in shown
        assertEquals("التبويب ما يتحسبش وأنت ماسك", 1, tab())
        ev(MotionEvent.ACTION_MOVE, x0 + nextDir() * r.width() * .45f, y); ev(MotionEvent.ACTION_UP, x0 + nextDir() * r.width() * .45f, y)
        assertTrue("الصفحة مشت مع الصبع (العنوان تحرك)", moved == null || kotlin.math.abs(moved.centerX() - title.centerX()) > r.width() / 5)
        assertTrue("الصفحة الجاية بانت وأنت تسحب: $shown", libVisible)
        waitTab(2); assertEquals("لما رفع الصبع كمّل للمكتبة", 2, tab())
    }

    @Test fun t06_tapWhileMovingGoesToTappedTab() {
        swipeNext(); nav(3).click(); waitTab(3, 6000); assertEquals(3, tab()); assertTrue(sel(3))
    }

    @Test fun t07_backReturnsToFirstTab() {
        nav(2).click(); waitTab(2); dev.pressBack(); waitTab(0); assertEquals(0, tab())
        assertNotNull("ما طلعش من التطبيق", dev.wait(Until.findObject(By.desc("صفحات جالب")), 3000))
    }

    @Test fun t08_noSwipeUnderSettingsPage() {
        val r = pages()   // نحسبوها قبل ما تغطيها صفحة الإعدادات
        dev.wait(Until.findObject(By.desc("الإعدادات")), 5000)!!.click(); Thread.sleep(1200)
        val half = (r.width() * .3f).toInt(); dev.swipe(r.centerX() - nextDir() * half, r.centerY(), r.centerX() + nextDir() * half, r.centerY(), 12); Thread.sleep(800)
        assertEquals("السحب ما يخدمش والإعدادات مفتوحة", 0, tab())
        var page: String? = null; ins.runOnMainSync { page = actMain().page }; assertEquals("settings", page)
        dev.pressBack(); Thread.sleep(800)
    }

    @Test fun t09_keyboardClosesOnSwitch() {
        dev.wait(Until.findObject(By.desc("رابط الفيديو")), 8000)!!.click(); Thread.sleep(1500)
        val shown = { dev.executeShellCommand("dumpsys input_method").contains("mInputShown=true") }
        assertTrue("الكيبورد انفتح", shown())
        val r = pages(); swipe(nextDir(), y = r.top + r.height() / 4); waitTab(1)
        assertEquals(1, tab()); Thread.sleep(600); assertFalse("الكيبورد تسكّر لما تبدّل التبويب", shown())
    }

    @Test fun t10_trimSliderMovesOnlyTheSlider() {
        TestHooks.info = Info("http://10.0.2.2:8080/clip.mp4", "مقطع تجربة السحب", null, 90, "web", listOf(Quality(360, 1_000_000)), 0, false)
        val f = dev.wait(Until.findObject(By.desc("رابط الفيديو")), 8000)!!; f.click(); f.text = "http://10.0.2.2:8080/clip.mp4"; dev.pressBack(); Thread.sleep(400)
        dev.wait(Until.findObject(By.text("جلب الفيديو")), 5000)!!.click()
        if (dev.wait(Until.findObject(By.text("قص المقطع")), 15000) == null) {
            // نكتبوا شن على الشاشة في سجل البناء نفسه، ونعاودوا الجلب مرة لو زره لسه باين
            val scr = dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.isNotBlank() }.distinct().joinToString(" | ")
            File(out, "log.txt").appendText("t10 no trim box after fetch, screen: $scr\n"); shot("10_no_trimbox")
            dev.findObject(By.text("جلب الفيديو"))?.click()
        }
        assertNotNull(dev.wait(Until.findObject(By.text("قص المقطع")), 15000)); dev.findObject(By.text("قص المقطع")).click(); Thread.sleep(800)
        var s = dev.wait(Until.findObject(By.desc("شريط القص")), 3000)
        repeat(4) {
            // الضغطة ممكن تجي والبطاقة لسه تتحرك فما تشغّلش القص: لو لسه «حمّل جزء معيّن بس» باينة نشغلوه مرة ثانية
            if (s == null && dev.findObject(By.textContains("حمّل جزءًا معيّنًا فقط")) != null) { dev.findObject(By.text("قص المقطع"))?.click(); Thread.sleep(1000); s = dev.wait(Until.findObject(By.desc("شريط القص")), 3000) }
            if (s == null || s!!.visibleBounds.bottom > pages().bottom - 10) { dev.swipe(dev.displayWidth / 2, pages().bottom - 80, dev.displayWidth / 2, pages().top + 120, 25); Thread.sleep(800); s = dev.wait(Until.findObject(By.desc("شريط القص")), 3000) }
        }
        if (s == null) { shot("10_no_slider"); runCatching { dev.dumpWindowHierarchy(File(out, "10_tree.xml")) }
            println("DIAG t10 screen: " + dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.isNotBlank() }.distinct().joinToString(" | ")) }
        assertNotNull("شريط القص ظهر", s)
        // نص الوقت «من … إلى …»: ممكن يجي لوحده أو مدموج مع عنوان «قص المقطع» في نفس العنصر، فندوروا عليه بـ«إلى»
        val trimText = {
            var t: String? = null; val end = System.currentTimeMillis() + 8000
            while (t == null && System.currentTimeMillis() < end) {
                t = (dev.findObject(By.textContains(" إلى ")) ?: dev.findObject(By.textStartsWith("من ")) ?: dev.findObject(By.descContains(" إلى ")))?.let { it.text ?: it.contentDescription }
                // البحث بالنص أحياناً يقرا نسخة قديمة من الشاشة: ندوروا في كل النصوص الباينة
                    ?: dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.firstOrNull { it.contains(" إلى ") && it.contains("من ") }
                if (t == null) Thread.sleep(200)
            }
            if (t == null) runCatching { dev.dumpWindowHierarchy(File(out, "10_tree.xml")) }
            if (t == null) File(out, "log.txt").appendText("t10 no time text, screen: " + dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.isNotBlank() }.distinct().joinToString(" | ") +
                " | descs: " + dev.findObjects(By.descContains("")).mapNotNull { runCatching { it.contentDescription }.getOrNull() }.filter { it.isNotBlank() }.distinct().joinToString(" | ") + "\n")
            t
        }
        val before = trimText()
        assertNotNull("نص وقت القص ظهر", before)
        val b = s!!.visibleBounds; val y = b.centerY()
        // نمسك مقبض النهاية ونجروه للنص: الصبع يمشي في نفس اتجاه السحب للتبويب الجاي
        val start = if (nextDir() > 0) b.left + 14 else b.right - 14
        dev.swipe(start, y, b.centerX(), y, 25); Thread.sleep(800); shot("10_trim")
        assertEquals("شريط القص ما يبدلش التبويب", 0, tab())
        val after = trimText(); assertNotNull("نص وقت القص بعد السحب", after)
        assertNotEquals("المقبض تحرك", before, after)
    }

    @Test fun t11_libraryFilterRowDoesNotSwitch() {
        nav(2).click(); waitTab(2)
        val row = dev.wait(Until.findObject(By.desc("فلاتر المكتبة")), 8000)!!.visibleBounds
        for (dir in listOf(1, -1)) { dev.swipe(row.centerX() - dir * row.width() / 3, row.centerY(), row.centerX() + dir * row.width() / 3, row.centerY(), 10); Thread.sleep(700) }
        assertEquals("فلاتر المكتبة تتحرك وحدها", 2, tab())
    }

    @Test fun t12_lockedLibraryAsksOnlyAfterLanding() {
        ins.runOnMainSync { Prefs.saveLock(true); actMain().unlocked = false; actMain().unlockAsks = 0 }
        nav(1).click(); waitTab(1)
        val r = pages(); val y = r.centerY().toFloat(); val x0 = r.centerX() - nextDir() * r.width() * .3f
        downAt = SystemClock.uptimeMillis(); ev(MotionEvent.ACTION_DOWN, x0, y); dragTo(x0, y, x0 + nextDir() * r.width() * .45f); Thread.sleep(600)
        var asks = -1; ins.runOnMainSync { asks = actMain().unlockAsks }; assertEquals("البصمة ما تطلعش وأنت تعدّي", 0, asks)
        ev(MotionEvent.ACTION_UP, x0 + nextDir() * r.width() * .45f, y); waitTab(2); Thread.sleep(800)
        ins.runOnMainSync { asks = actMain().unlockAsks }; assertEquals("البصمة طلعت مرة وحدة لما وقفت على المكتبة", 1, asks)
        dev.pressBack(); Thread.sleep(500)
    }

    @Test fun t13_downloadKeepsGoingWhileSwiping() {
        val n0 = Library.items.size
        Queue.add(c, Job(url = "http://10.0.2.2:8080/clip.mp4", title = "تحميل وقت السحب", site = "web", kind = Kind.VIDEO))
        repeat(3) { swipeNext(); Thread.sleep(400) }; repeat(3) { swipePrev(); Thread.sleep(400) }
        val e = SystemClock.uptimeMillis() + 120000
        while (Library.items.size <= n0 && Queue.jobs.none { it.title == "تحميل وقت السحب" && it.state == St.FAILED } && SystemClock.uptimeMillis() < e) Thread.sleep(300)
        assertTrue("التحميل كمّل: " + Queue.jobs.joinToString { "${it.title} ${it.state} ${it.msg}" }, Library.items.size > n0)
    }
}
