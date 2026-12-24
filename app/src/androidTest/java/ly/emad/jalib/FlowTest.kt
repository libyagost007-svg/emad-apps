package ly.emad.jalib

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * الرحلة كاملة على فيديو يقدّمه خادم محلي (10.0.2.2:8080) حتى يكون الاختبار ثابتًا:
 * جلب، فيديو، صوت، قص، تحويل، فقاعة، مشاركة، مكتبة، مشغل، إعدادات.
 * ثم تجارب على يوتيوب وتيك توك تُسجَّل نتيجتها فقط (خوادم GitHub كثيرًا ما تُحظر منها).
 */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "shots").apply { deleteRecursively(); mkdirs() }; private var n = 0; private val log = StringBuilder()
    private val clipUrl = "http://10.0.2.2:8080/clip.mp4"

    private fun shot(s: String) { dev.takeScreenshot(File(out, "%02d_%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) }
    // بس اللي باين على الشاشة: صفحات التبويبات اللي جنب (تتجهز قبل ما تسحبلها) مخفية ونتجاهلوها
    private fun onScreen(o: androidx.test.uiautomator.UiObject2) = runCatching { val b = o.visibleBounds; b.width() > 4 && b.height() > 4 && b.centerX() in 0 until dev.displayWidth }.getOrDefault(false)
    private fun find(t: String, ms: Long = 15000): androidx.test.uiautomator.UiObject2? {
        val end = System.currentTimeMillis() + ms
        while (true) {
            (dev.findObjects(By.textContains(t)) + dev.findObjects(By.descContains(t))).firstOrNull { onScreen(it) }?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(250)
        }
    }
    // الواجهة ممكن تتعاود ترسم بين ما نلقوا الزر وما نضغطوه (صفحات السحب): نعاودوا ندوروا عليه مرة
    private fun tap(t: String, ms: Long = 15000) { val o = find(t, ms); if (o == null) { shot("missing"); fail("لم يظهر: $t") }
        try { o!!.click() } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500); val o2 = find(t, ms); assertNotNull("لم يظهر: $t", o2); o2!!.click() } }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what + "\n" + Queue.jobs.joinToString("\n") { "${it.title} ${it.state} ${it.msg}" }) }; Thread.sleep(200) } }
    private fun note(s: String) { log.append(s).append('\n'); android.util.Log.i("jalib-test", s) }
    private fun clip(t: String) = ins.runOnMainSync { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("u", t)) }
    private fun launch() = c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    private fun enterUrl(u: String) {
        val f = dev.wait(Until.findObject(By.desc("رابط الفيديو")), 10000) ?: dev.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
        assertNotNull("حقل الرابط", f); f!!.click(); Thread.sleep(300); f.text = u; Thread.sleep(400); dev.pressBack(); Thread.sleep(300)
        // الضغطة بعد قفل الكيبورد أحياناً ما توصلش: نتأكدوا إن الجلب بدا (عدّاد في التطبيق) ونعاودوا
        for (i in 0 until 4) { val n = TestHooks.fetches; tap("جلب الفيديو"); val e = System.currentTimeMillis() + 3000
            while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150)
            if (TestHooks.fetches != n) return; Thread.sleep(500) }
        fail("زر الجلب ما اشتغلش")
    }
    private fun waitDone(count: Int, ms: Long = 180000) = until(ms, "لم يكتمل التحميل رقم $count") { Library.items.size >= count }

    @Test fun flow() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        try {
            clip("نص عادي بلا رابط")
            ins.runOnMainSync { Queue.jobs.clear(); Queue.save(); Library.items.clear(); Library.save() }
            launch()
            assertNotNull("الشاشة الرئيسية", dev.wait(Until.findObject(By.text("جالب")), 30000)); Thread.sleep(1500); shot("home")
            val t0 = System.currentTimeMillis(); Engine.init(c); note("engine init ${System.currentTimeMillis() - t0}ms, yt-dlp ${Engine.version(c)}")

            // 1) جلب المعلومات وتحميل فيديو
            enterUrl(clipUrl); Thread.sleep(500); shot("fetching")
            assertNotNull("ظهرت المعاينة", dev.wait(Until.findObject(By.text("تحميل الفيديو")), 90000)); Thread.sleep(800); shot("preview")
            tap("تحميل الفيديو"); Thread.sleep(1200); shot("started")
            waitDone(1); val v = Library.items[0]; note("video: ${v.name} ${v.size}B ${v.mime} audio=${v.audio}")
            assertFalse(v.audio); assertTrue("حجم الفيديو", v.size > 50_000)
            c.contentResolver.openFileDescriptor(Uri.parse(v.uri), "r")!!.use { assertTrue(it.statSize > 50_000) }

            // 2) صوت MP3
            enterUrl(clipUrl); assertNotNull(dev.wait(Until.findObject(By.text("تحميل الفيديو")), 90000))
            tap("صوت"); Thread.sleep(700); shot("audio_opts")
            if (find("قص المقطع", 3000) != null) { tap("قص المقطع"); Thread.sleep(700); shot("trim_on"); tap("قص المقطع"); Thread.sleep(400) } else note("trim box hidden: clip has no duration from the server")
            tap("تحميل الصوت"); waitDone(2); val au = Library.items[0]; note("audio: ${au.name} ${au.size}B ${au.mime}")
            assertTrue("ملف mp3", au.name.endsWith(".mp3")); assertTrue(au.audio); assertTrue(au.size > 20_000)

            // 3) قص من الثانية 2 إلى 6
            Queue.add(c, Job(url = clipUrl, title = "مقطع مقصوص", site = "web", kind = Kind.VIDEO, from = 2, to = 6, duration = 12))
            waitDone(3); val tr = Library.items[0]; note("trim: ${tr.name} ${tr.size}B dur=${tr.duration}")
            assertTrue("المقصوص أصغر من الكامل", tr.size in 1 until v.size)

            // 4) الطابور والمكتبة والمشغل
            dev.findObject(By.desc("الطابور"))?.click(); Thread.sleep(1500); shot("queue")
            dev.findObject(By.desc("المكتبة"))?.click(); Thread.sleep(2000); shot("library")
            tap("صوت"); Thread.sleep(800); shot("library_audio"); tap("الكل"); Thread.sleep(600)
            tap("مقطع مقصوص"); Thread.sleep(3500); shot("player"); PlayerProbe.p?.let { pl -> ins.runOnMainSync { note("player state=${pl.playbackState} pos=${pl.currentPosition} playing=${pl.isPlaying} err=${pl.playerError?.message} size=${pl.videoSize.width}x${pl.videoSize.height}") } } ?: note("player missing"); dev.pressBack(); Thread.sleep(1000)

            // 5) تحويل فيديو موجود إلى MP3 (نفس طريق شاشة التحويل)
            dev.findObject(By.desc("تحويل"))?.click(); Thread.sleep(1200); shot("convert")
            val job = Job(url = "", title = "تحويل تجريبي", site = "local", kind = Kind.CONVERT, audioFmt = "mp3")
            val f = File(c.cacheDir, "jobs/${job.id}/in.mp4").apply { parentFile!!.mkdirs() }
            c.contentResolver.openInputStream(Uri.parse(v.uri))!!.use { i -> f.outputStream().use { i.copyTo(it) } }
            Queue.add(c, job.copy(url = Uri.fromFile(f).toString()))
            waitDone(4); val cv = Library.items[0]; note("convert: ${cv.name} ${cv.size}B site=${cv.site}")
            assertTrue("التحويل أنتج mp3", cv.name.endsWith(".mp3") && cv.size > 20_000)

            // 6) المشاركة من تطبيق آخر
            c.startActivity(Intent(c, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "شوف هذا $clipUrl").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertNotNull("المشاركة فتحت المعاينة", dev.wait(Until.findObject(By.text("تحميل الفيديو")), 90000)); Thread.sleep(800); shot("shared")

            // 7) الإعدادات
            tap("الإعدادات"); Thread.sleep(1500)
            assertNotNull("رقم إصدار المحرك", dev.wait(Until.findObject(By.textStartsWith("الإصدار 20")), 30000)); shot("settings")
            dev.swipe(dev.displayWidth / 2, dev.displayHeight * 3 / 4, dev.displayWidth / 2, dev.displayHeight / 4, 20); Thread.sleep(800); shot("settings2")
            tap("حسابات المواقع"); Thread.sleep(1200); shot("accounts"); dev.pressBack(); Thread.sleep(800); dev.pressBack(); Thread.sleep(800)

            // 8) الفقاعة: ننسخ رابط، نروح للشاشة الرئيسية للجهاز، نلمس الفقاعة ونختار صوت
            ins.runOnMainSync { Prefs.saveBubble(true) }; BubbleService.start(c); Thread.sleep(2500)
            dev.pressHome(); Thread.sleep(1500); clip(clipUrl); shot("bubble")
            val b = dev.wait(Until.findObject(By.desc("فقاعة جالب")), 8000)
            if (b != null) b.click() else { val d = c.resources.displayMetrics.density; dev.click(dev.displayWidth - (37 * d).toInt(), (dev.displayHeight * 0.35f + 29 * d).toInt()) }
            assertNotNull("نافذة الفقاعة", dev.wait(Until.findObject(By.textContains("صوت MP3")), 90000)); Thread.sleep(800); shot("quick")
            tap("صوت MP3"); waitDone(5); note("bubble: ${Library.items[0].name}")
            BubbleService.stop(c); ins.runOnMainSync { Prefs.saveBubble(false) }

            // 9) المواقع الحقيقية بعد تحديث المحرك: النتيجة تُسجَّل فقط
            runCatching { Engine.update(c) }.onSuccess { note("update: $it -> ${Engine.version(c)}") }.onFailure { note("update fail: ${it.message?.take(200)}") }
            for ((name, u) in listOf("youtube" to "https://www.youtube.com/watch?v=jNQXAC9IVRw", "youtube-playlist" to "https://www.youtube.com/playlist?list=PLzMcBGfZo4-kCLWnGmK0jUBmGLaJxvi4j",
                    "tiktok" to "https://www.tiktok.com/@scout2015/video/6718335390845095173", "vimeo" to "https://vimeo.com/76979871")) {
                val s = System.currentTimeMillis()
                runCatching { Engine.info(c, u) }.onSuccess { i -> note("REAL $name ok ${System.currentTimeMillis() - s}ms: ${i.title} site=${i.site} q=${i.qualities.map { it.height to it.size }} playlist=${i.playlist} entries=${i.entries.size}") }
                    .onFailure { e -> note("REAL $name fail: ${Engine.friendly(e.message)} | ${e.message?.lines()?.lastOrNull { it.contains("ERROR") }}") }
            }
            val before = Library.items.size
            Queue.add(c, Job(url = "https://www.tiktok.com/@scout2015/video/6718335390845095173", title = "تيك توك حقيقي", site = "tiktok", kind = Kind.VIDEO))
            runCatching { until(150000, "تيك توك") { Library.items.size > before || Queue.jobs.any { it.title == "تيك توك حقيقي" && it.state == St.FAILED } } }
            note("REAL tiktok download: " + (Library.items.firstOrNull()?.takeIf { Library.items.size > before }?.let { "${it.name} ${it.size}B" } ?: Queue.jobs.first { it.title == "تيك توك حقيقي" }.let { "${it.state} ${it.msg}" }))
            launch(); Thread.sleep(2500); shot("end")
        } catch (t: Throwable) { log.append(t.stackTraceToString()); throw t } finally { File(out, "log.txt").writeText(log.toString()) }
    }
}
