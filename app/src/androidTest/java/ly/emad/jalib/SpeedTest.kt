package ly.emad.jalib

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * سرعة جلب البيانات قبل ما تبان الخيارات (1.6): كل موقع مرتين (أول مرة بعد فتح جالب، والثانية)،
 * مقسومة: تشغيل المحرك، انتظار تحديث المحرك، تشغيل بايثون، رد الموقع، القراءة، والرسم.
 * روابط عامة بس، بلا دخول. رد الموقع نفسه مش في يدنا فيتكتب لوحده.
 */
@RunWith(AndroidJUnit4::class)
open class SpeedTest : TestKit("speed") {
    private val rows = StringBuilder()
    private fun row(s: String) { rows.append(s).append('\n'); note(s); File(out, "speed.txt").writeText(rows.toString()) }
    private fun t(f: () -> Unit): Long { val a = System.currentTimeMillis(); f(); return System.currentTimeMillis() - a }

    private fun site(name: String, url: String, times: Int = 2): Info? {
        var info: Info? = null
        for (k in 1..times) {
            Speed.last = emptyMap()
            var err: String? = null
            val ms = t { runCatching { info = Engine.info(c, url) }.onFailure { err = it.message?.take(120) } }
            val q = info?.let { "q=${it.qualities.size} e=${it.entries.size} img=${it.image}" } ?: "ERR ${err}"
            row("SITE $name #$k wall=$ms ${Speed.last.entries.joinToString(" ") { "${it.key}=${it.value}" }} $q")
        }
        return info
    }

    @Test fun measure() {
        // 1) تشغيل المحرك أول مرة بعد فتح جالب (App.onCreate يبداه في خيط جانبي)
        row("BUILD ${BuildConfig.VERSION_NAME}")
        row("INIT ms=${t { Engine.init(c) }}")
        // 2) بايثون وحده: تشغيل المحرك بلا أي موقع
        repeat(2) { k -> row("PYTHON #${k + 1} version ms=${t { Engine.version(c) }}") }
        // 3) مواقع حقيقية عامة
        site("local-clip", clipUrl)
        site("instagram-photo", "https://www.instagram.com/p/DP861NijuwE/")
        site("instagram-carousel", "https://www.instagram.com/p/Cuf4s0MNqNr/")
        site("instagram-reel", "https://www.instagram.com/reel/Chunk8-jurw/")
        site("tiktok", "https://www.tiktok.com/@scout2015/video/6718335390845095173")
        site("youtube", "https://www.youtube.com/watch?v=jNQXAC9IVRw")
        site("facebook", "https://www.facebook.com/facebook/videos/10153231379946729/")
        site("x", "https://x.com/NASA/status/1810386226446029107")
        var prof: Info? = null
        for (u in listOf("nba", "nfl", "espn", "bleacherreport", "nickelodeon")) {
            prof = site("snap-profile-$u", "https://www.snapchat.com/@$u", 1)
            if (prof?.entries?.isNotEmpty() == true) {
                val first = prof.entries.first().url; val lastE = prof.entries.last().url
                val id1 = first.substringAfterLast('/'); val idN = lastE.substringAfterLast('/')
                site("snap-share-first", "https://www.snapchat.com/add/$u/$id1", 1)
                site("snap-share-last(${prof.entries.size})", "https://www.snapchat.com/add/$u/$idN", 1)
                break
            }
        }
        // 4) الرسم: من ضغطة الجلب لين تبان الخيارات، على مقطع خادم الاختبار (الموقع ما ياخذش وقت)
        fresh()
        val f = see("رابط الفيديو"); f.click(); Thread.sleep(300); f.text = clipUrl; dev.pressBack(); Thread.sleep(800)
        Speed.last = emptyMap()
        val a = System.currentTimeMillis(); fetchTap()
        assertNotNull("ظهرت الخيارات", dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("تحميل الفيديو")), 90_000))
        val ui = System.currentTimeMillis() - a
        row("UI local-clip tap→choices=$ui engine=${Speed.last["total"]} draw≈${ui - (Speed.last["total"] ?: 0)}")
        shot("choices")
        // 5) تحديث المحرك وقت فتح جالب: الجلب يستنى؟ (نصفّر تاريخ آخر تحديث ونبداه، ونجلب على طول)
        c.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().putLong("upd", 0).commit()
        val th = Thread { Engine.autoUpdate(c) }; th.start(); Thread.sleep(300)
        site("local-clip-during-update", clipUrl, 1)
        th.join(180_000)
        assertTrue("نتائج", rows.isNotEmpty())
    }
}
