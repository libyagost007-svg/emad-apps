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
            Speed.last = emptyMap(); Engine.forget()
            var err: String? = null
            val ms = t { runCatching { info = Engine.info(c, url) }.onFailure { err = it.message?.take(120) } }
            if ((Speed.last["warmFail"] ?: 0) > 0) row("   warm error: ${Warm.lastErr.takeLast(700).replace('\n', ' ')}")
            val q = info?.let { "q=${it.qualities.size} e=${it.entries.size} img=${it.image}" } ?: "ERR ${err}"
            got["$name#$k"] = Speed.last
            row("SITE $name #$k wall=$ms ${Speed.last.entries.joinToString(" ") { "${it.key}=${it.value}" }} $q")
        }
        // الذاكرة القصيرة (1.6): نفس الرابط مرة ثانية
        runCatching { val ms = t { Engine.info(c, url) }; got["$name#cache"] = Speed.last + ("wall" to ms); row("SITE $name cached wall=$ms ${Speed.last.entries.joinToString(" ") { "${it.key}=${it.value}" }}") }
        return info
    }

    private val got = HashMap<String, Map<String, Long>>()

    @Test fun measure() {
        // 1) تشغيل المحرك أول مرة بعد فتح جالب (App.onCreate يبداه في خيط جانبي)
        row("BUILD ${BuildConfigVersion.name}")
        row("INIT ms=${t { Engine.init(c) }}")
        // جالب مفتوح قدامك: المحرك الدافي يشتغل وحده (1.6)
        launch(); see("جالب", 30000)
        val wt = t { val e = System.currentTimeMillis() + 20_000; while (!Warm.alive && System.currentTimeMillis() < e) Thread.sleep(100) }
        row("WARM alive=${Warm.alive} after=${wt}ms ${Warm.last}")
        // تحديث المحرك وقت فتح جالب يبدّل الملف ويعاود يشغّل الدافي: نستنوه يرجع
        run { val e = System.currentTimeMillis() + 30_000; while (!Warm.alive && System.currentTimeMillis() < e) Thread.sleep(200) }
        row("WARM2 alive=${Warm.alive} ${Warm.last}")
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
        run { val e = System.currentTimeMillis() + 10_000; while (Speed.shownAt == 0L && System.currentTimeMillis() < e) Thread.sleep(50) }
        val ui = Speed.shownAt - Speed.tapAt
        row("UI local-clip tap→choices=$ui engine=${Speed.last["total"]} data→drawn draw≈${Speed.shownAt - Speed.gotAt} (seen by test after ${System.currentTimeMillis() - a})")
        shot("choices")
        // 5) تحديث المحرك وقت فتح جالب: الجلب يستنى؟ (نصفّر تاريخ آخر تحديث ونبداه، ونجلب على طول)
        c.getSharedPreferences("engine", android.content.Context.MODE_PRIVATE).edit().putLong("upd", 0).commit()
        val th = Thread { Engine.autoUpdate(c) }; th.start(); Thread.sleep(300)
        site("local-clip-during-update", clipUrl, 1)
        th.join(180_000)

        // ———— حدود ما يرجعش يبطا (اللي في يدنا بس، مش رد الموقع) ————
        val py = Regex("PYTHON #2 version ms=(\\d+)").find(rows)?.groupValues?.get(1)?.toLong() ?: 0
        val clip = got["local-clip#2"] ?: emptyMap()
        assertEquals("المحرك الدافي شغال في الجلب: $clip", 1L, clip["warm"])
        assertTrue("الجلب الدافي (${clip["total"]}) أسرع من تشغيل بايثون من الصفر ($py)", (clip["total"] ?: Long.MAX_VALUE) < py)
        // إنستغرام (ريل وصورة) لازم ينجاب مع المحرك الدافي (سواء من الدافي أو بالرجوع للعادي)
        // لو فشل، نعاودوه من غير المحرك الدافي: لو نجح هكي يبقى الدافي هو السبب (تراجع)، ولو فشل زيه فالموقع رافض شبكة التجربة
        for ((k, u) in listOf("instagram-reel#2" to "https://www.instagram.com/reel/Chunk8-jurw/", "instagram-photo#2" to "https://www.instagram.com/p/DP861NijuwE/",
                "tiktok#2" to "https://www.tiktok.com/@scout2015/video/6718335390845095173")) {
            if (got[k]?.get("total") != null) continue
            Warm.disabled = true; Engine.forget()
            val cold = try { runCatching { Engine.info(c, u) } } finally { Warm.disabled = false }
            row("RECHECK $k without warm: ${cold.exceptionOrNull()?.message?.take(120) ?: "ok"}")
            assertTrue("$k فشل مع الدافي ونجح من غيره: ${Warm.lastErr.takeLast(300)}", cold.isFailure)
        }
        val cached = got["local-clip#cache"] ?: emptyMap()
        assertEquals("نفس الرابط مرة ثانية من الذاكرة: $cached", 1L, cached["cache"]); assertTrue("من الذاكرة فوري: $cached", (cached["wall"] ?: 999) < 100)
        val upd = got["local-clip-during-update#1"] ?: emptyMap()
        assertTrue("الجلب ما يستناش تحديث المحرك: $upd", (upd["lock"] ?: Long.MAX_VALUE) < 1000)
        got.filterKeys { it.startsWith("snap-") && !it.endsWith("cache") }.forEach { (k, m) ->
            if (m.isNotEmpty() && (m["total"] ?: 0) > 0) { assertEquals("سناب بالطريق السريع: $k $m", 1L, m["fast"]); assertEquals("سناب بلا تنقل: $k $m", 0L, m["steps"]) }
        }
        val draw = Regex("draw≈(-?\\d+)").find(rows)?.groupValues?.get(1)?.toLong() ?: 0
        assertTrue("الرسم بعد ما توصل البيانات: $draw م.ث", draw < 6000)
        assertTrue("نتائج", rows.isNotEmpty())
    }
}
