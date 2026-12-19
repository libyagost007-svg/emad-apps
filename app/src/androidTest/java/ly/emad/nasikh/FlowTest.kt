package ly.emad.nasikh

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** الرحلة كاملة على ثلاث صور مائلة: التقاط تلقائي، إنهاء، تسمية، أنماط، حفظ. */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "shots").apply { deleteRecursively(); mkdirs() }; private var n = 0; private val log = StringBuilder()
    private fun shot(s: String) { dev.takeScreenshot(File(out, "%02d_%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) }
    private fun tap(t: String) { val o = dev.wait(Until.findObject(By.textContains(t)), 15000) ?: dev.wait(Until.findObject(By.descContains(t)), 3000); if (o == null) { shot("missing"); fail("لم يظهر: $t") }; o!!.click() }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what) }; Thread.sleep(50) } }
    private fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun flow() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        try {
            CamTest.slow = 3; CamTest.photo = photo("p1.jpg")
            c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            dev.wait(Until.findObject(By.text("مسح مستند")), 30000); Thread.sleep(900); shot("home_a"); Thread.sleep(2500); shot("home_b")
            dev.findObject(By.text("مسح مستند")).click(); Thread.sleep(700); shot("live_a"); Thread.sleep(300); shot("live_b")
            until(30000, "لم يلتقط تلقائيا") { Store.docs.isNotEmpty() }
            repeat(12) { shot("fx$it") }; CamTest.slow = 1; Thread.sleep(3000)
            CamTest.photo = photo("p2.jpg"); until(30000, "الثانية") { Store.docs[0].pages.size == 2 }; Thread.sleep(2500)
            CamTest.photo = photo("p3.jpg"); until(30000, "الثالثة") { Store.docs[0].pages.size == 3 }; Thread.sleep(2000); shot("cam3")
            assertEquals("لا يكرر نفس الورقة", 3, Store.docs[0].pages.size)
            tap("إنهاء"); repeat(5) { shot("merge$it") }
            val d = Store.docs[0]; until(240000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(1600); shot("doc")
            log.append("title=${d.title}\n"); d.pages.forEach { log.append("rot=${it.rot} ${it.w}x${it.h} ${it.out().length() / 1024}KB\n") }
            tap("حفظ"); Thread.sleep(1500); shot("saved")
            tap("أبيض وأسود"); Thread.sleep(250); shot("bw_a"); until(240000, "أبيض وأسود") { d.pages.all { it.done && it.bw } }; Thread.sleep(900); shot("bw_b")
            d.pages.forEach { log.append("bw ${it.w}x${it.h} ${it.out().length() / 1024}KB\n") }
            tap("حفظ"); Thread.sleep(1500)
            tap("ملوّن"); until(240000, "ملون") { d.pages.all { it.done && !it.bw } }; Thread.sleep(700)
            dev.findObject(By.text("1")).click(); Thread.sleep(1200); shot("view")
            tap("ضبط الحواف"); Thread.sleep(1200); shot("crop"); tap("إلغاء"); Thread.sleep(500)
            tap("إعادة التقاط"); until(30000, "الإعادة") { d.pages[0].busy }; until(240000, "الإعادة") { d.pages[0].done }; Thread.sleep(2500); shot("retaken"); assertEquals(3, d.pages.size)
            tap("حذف"); Thread.sleep(700); shot("ask"); (dev.wait(Until.findObject(By.text("حذف الصفحة")), 8000) ?: dev.wait(Until.findObject(By.textStartsWith("حذف الصفحة")), 4000)).also { if (it == null) shot("nodelete") }!!.click(); Thread.sleep(900); assertEquals(2, d.pages.size); shot("deleted")
            dev.pressBack(); Thread.sleep(900); Thread.sleep(800); for (i in 0..2) { dev.wait(Until.findObject(By.desc("الرئيسية")), 5000)?.click(); if (dev.wait(Until.hasObject(By.text("المستندات الممسوحة")), 4000)) break }; Thread.sleep(800); shot("home_after"); assertNull("الشاشة الأولى ما تعرضش المستندات", dev.findObject(By.desc("مشاركة"))); tap("المستندات الممسوحة"); Thread.sleep(1200); shot("library"); tap("مشاركة"); Thread.sleep(2500); shot("share")
            dev.pressBack(); Thread.sleep(800); tap("خيارات"); Thread.sleep(800); shot("menu"); dev.pressBack(); Thread.sleep(600)
            // صورة مظلمة: ترفض وتظهر رسالة الإضاءة
            val dark = File(c.cacheDir, "dark.jpg"); android.graphics.Bitmap.createBitmap(1200, 1600, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0A0812.toInt()) }.let { b -> dark.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
            val dd = Store.create(Mode.COLOR); val f = File(dd.dir, "x.jpg"); dark.copyTo(f, true)
            val pg = ins.runOnMainSync { Engine.add(dd, f, null) }.let { dd.pages[0] }
            until(60000, "الصورة المظلمة") { pg.failed }; assertTrue("الصورة المظلمة تنرفض", pg.dark); Thread.sleep(300); shot("dark")
            log.append("dark rejected ok\n")
        } catch (t: Throwable) { log.append(t.stackTraceToString()); throw t } finally { File(out, "log.txt").writeText(log.toString()) }
    }
}
