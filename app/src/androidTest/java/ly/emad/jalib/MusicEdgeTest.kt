package ly.emad.jalib

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 1.6 «شن يصير لو»: صوت من رابط، رابط ما فيهوش صوت (ومنشور صورة حقيقي من إنستغرام بدون دخول)، ملف خربان،
 * بلا نت، إلغاء في النص، والخروج من الشاشة وهو يركّب مع إخفاء الفيديوهات من المعرض.
 */
@RunWith(AndroidJUnit4::class)
class MusicEdgeTest : MusicKit("music-edge") {
    private fun airplane(on: Boolean) = sh("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
    private fun hideKeyboard() { if (sh("dumpsys input_method").contains("mInputShown=true")) { dev.pressBack(); Thread.sleep(600) } }
    private fun link(u: String) {
        tapExact("من رابط"); Thread.sleep(300)
        // الحقل فيه رابط قديم: نمسحوه ونكتبوا، ونتأكدوا إن الرابط الجديد هو اللي في الحقل قبل الجلب
        val mark = u.trimEnd('/').substringAfterLast('/').take(20)
        var ok = false
        for (i in 0 until 2) {
            runCatching { val f = see("رابط الصوت"); f.click(); Thread.sleep(300); f.clear(); Thread.sleep(200); see("رابط الصوت").text = u }
            Thread.sleep(500); hideKeyboard()
            if (find(mark, 2000) != null) { ok = true; break }
            note("text not set, retry $i")
        }
        if (!ok) { note("typing failed, set through the test hook"); ins.runOnMainSync { Mix.testUrl = u }; Thread.sleep(800); ok = find(mark, 3000) != null }
        assertTrue("الرابط ما انكتبش في الحقل: $u", ok)
        ins.runOnMainSync { Mix.state = Mix.St.Idle }
        // الضغطة بعد قفل الكيبورد أحياناً ما توصلش: نتأكدوا إن الجلب بدا ونعاودوا
        var started = false
        for (i in 0 until 4) {
            Thread.sleep(400); tapExact("جلب الصوت")
            val e = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < e && Mix.state is Mix.St.Idle) Thread.sleep(100)
            if (Mix.state !is Mix.St.Idle) { started = true; break }
            note("fetch-sound tap retry $i")
        }
        assertTrue("زر جلب الصوت ما اشتغلش", started)
        until(120_000, "جلب الصوت ما خلصش: ${Mix.state}") { Mix.state !is Mix.St.Fetching && find("جارٍ جلب الصوت", 200) == null }
        Thread.sleep(500)
    }

    @Test fun edges() {
        fresh()
        val a = photo("صورة المنشور", 1080, 1350)
        val junk = junk("ملف خربان")
        val long = tone("نغمة طويلة", 120)
        addToLibrary(a, junk, long)
        openMix(a)

        // 1) صوت من رابط فيديو (خادم الاختبار: مقطع 12 ثانية فيه صوت) → فيديو بطول الصوت
        link(clipUrl)
        assertFalse("فشل: ${Mix.state}", Mix.state is Mix.St.Failed)
        see("0:12"); see("الفيديو: 12 ثانية (بطول الصوت)"); shot("link-sound")
        val v = make("إنشاء الفيديو"); val m = meta(v); note("link $m")
        assertEquals(1080, m.w); assertEquals(1350, m.h); near("بطول المقطع", 12_000, m.ms); assertTrue(m.audio)

        // 2) رابط ما فيهوش صوت (صورة)
        link("$srv/photo.jpg"); note("no-sound: ${Mix.state}")
        assertTrue("رسالة ما فيش صوت: ${Mix.state}", (Mix.state as? Mix.St.Failed)?.msg == Mix.NO_SOUND)
        see("هذا الرابط لا يحتوي على صوت"); shot("no-sound")

        // 3) منشور صورة حقيقي من إنستغرام بدون دخول: إما «لا يحتوي على صوت» أو رسالة رفض الموقع المؤقت (لو حظر المحاكي)
        link("https://www.instagram.com/p/DP861NijuwE/")
        val ig = (Mix.state as? Mix.St.Failed)?.msg; note("instagram photo post: $ig")
        assertNotNull("منشور الصورة لازم ما يعطيش صوت", ig)
        assertFalse("ما يبانش خطأ تقني بالإنجليزي: $ig", ig!!.any { it in 'a'..'z' })
        shot("ig-photo")

        // 4) ملف خربان من المكتبة
        pickLib("ملف خربان"); see(Mix.BAD_FILE); shot("bad-file")

        // 5) بلا نت: رسالة انقطاع الاتصال، والتركيب من صوت محلي يشتغل عادي (ما يحتاجش نت)
        try {
            airplane(true); Thread.sleep(4000)
            link(clipUrl.replace("10.0.2.2", "example.com")); note("offline: ${Mix.state}")
            val off = (Mix.state as? Mix.St.Failed)?.msg ?: ""
            assertEquals(Engine.friendly("net::ERR_INTERNET_DISCONNECTED"), off); shot("offline")
            pickLib("نغمة طويلة"); tapExact("15 ث")
            val v2 = make("إنشاء الفيديو"); near("بلا نت", 15_000, meta(v2).ms)
        } finally { runCatching { airplane(false) }; Thread.sleep(3000) }

        // 6) إلغاء في النص: ما يتحفظش شي، والملفات المؤقتة تنمسح
        pickLib("نغمة طويلة"); tapExact("90 ث")
        val n0 = Library.items.size
        ins.runOnMainSync { Mix.state = Mix.St.Idle }
        tapExact("إنشاء الفيديو")
        until(20_000, "ما بداش") { Mix.state is Mix.St.Making }
        Thread.sleep(800); shot("making"); tapExact("إلغاء")
        until(20_000, "الإلغاء ما رجعش: ${Mix.state}") { Mix.state is Mix.St.Idle }
        Thread.sleep(1000)
        assertEquals("ما تحفظ شي بعد الإلغاء", n0, Library.items.size)
        assertFalse("المجلد المؤقت انمسح", File(c.cacheDir, "mix/job").exists())
        see("إنشاء الفيديو"); shot("cancelled")

        // 7) الخروج من الشاشة وهو يركّب، مع إخفاء الفيديوهات من المعرض: يكمل ويتحفظ مخفي
        ins.runOnMainSync { Prefs.saveHideVideos(true) }
        try {
            tapExact("30 ث")
            ins.runOnMainSync { Mix.state = Mix.St.Idle }
            tapExact("إنشاء الفيديو")
            until(20_000, "ما بداش") { Mix.state is Mix.St.Making }
            onMain { it.page = null }; Thread.sleep(300)
            until(180_000, "ما كملش بعد الخروج: ${Mix.state}") { Mix.state is Mix.St.Done || Mix.state is Mix.St.Failed }
            val r = (Mix.state as? Mix.St.Done)?.rec ?: run { fail("فشل: ${Mix.state}"); return }
            note("hidden ${r.uri}")
            assertTrue("مخفي من المعرض", r.hidden)
            assertTrue("الملف موجود", File(Uri.parse(r.uri).path!!).length() > 1000)
            near("مخفي 30", 30_000, meta(r).ms)
        } finally { ins.runOnMainSync { Prefs.saveHideVideos(false) } }
        shot("end")
    }
}
