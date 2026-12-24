package ly.emad.jalib

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** يلقط الرابط بروحه: يسأل «نحمله؟» لما ترجع لجالب، من أي تبويب، ومرة وحدة لكل رابط، والنص العادي ما يسألش عليه. */
@RunWith(AndroidJUnit4::class)
class ClipTest : TestKit("clip") {
    private fun reopen() { dev.pressHome(); Thread.sleep(1200); launch(); see("جالب", 20000); Thread.sleep(1500) }

    @Test fun clipboard() {
        try {
            fresh()
            // 1) رابط جديد في الحافظة → السؤال فوق، وزر «حمّله» تحت
            dev.pressHome(); Thread.sleep(800); clip("شوف هالمقطع $clipUrl"); launch()
            see("وُجد رابط منسوخ", 20000); shot("offer"); see("لا، شكراً")
            val a = act()!!; assertEquals("الرئيسية", 0, a.tab)
            // البطاقة تنزل بحركة: الضغطة وسط الحركة ممكن تطيح جنب الزر، نتأكدوا إن الجلب بدا ونعاودوا
            Thread.sleep(800); run { for (i in 0 until 3) { val n = TestHooks.fetches; tap("نعم، حمّله"); val e = System.currentTimeMillis() + 3000
                while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150); if (TestHooks.fetches != n) return@run; note("offer tap retry $i"); Thread.sleep(600) } }
            see("تحميل الفيديو", 90000); shot("fetched"); note("offer → fetched ok")

            // 2) نفس الرابط ما يسألش عليه مرة ثانية
            onMain { it.offer = emptyList() }; reopen()
            assertTrue("نفس الرابط سأل عليه مرتين", gone("وُجد رابط منسوخ", 4000)); note("same link not asked again ok")

            // 3) نص عادي بلا رابط: ما يسألش
            dev.pressHome(); clip("موعدنا الساعة 9 الليلة"); launch(); Thread.sleep(2500)
            assertTrue("سأل على نص عادي", gone("وُجد رابط منسوخ", 3000)); note("plain text ignored ok")

            // 4) وأنت في تبويب المكتبة: يرجعك للرئيسية ويسأل
            onMain { it.tab = 2 }; Thread.sleep(1500)
            dev.pressHome(); Thread.sleep(800); clip("$clipUrl?from=library"); launch()
            see("وُجد رابط منسوخ", 20000); Thread.sleep(600); shot("from-library")
            assertEquals("رجع للرئيسية", 0, act()!!.tab); note("from library tab → home ok")

            // 5) «لا، شكراً» يسكّر السؤال وما يجلبش
            tap("لا، شكراً"); Thread.sleep(800)
            assertTrue("السؤال ما تسكرش", gone("وُجد رابط منسوخ", 2000)); assertTrue("جلب بعد لا", gone("تحميل الفيديو", 2000)); shot("dismissed")
            note("no thanks ok")

            // 6) الجلب العادي (زر اللصق) ما يتأثرش
            clip(clipUrl + "?paste=1"); tap("لصق"); see("تحميل الفيديو", 90000); note("paste button ok")
        } finally { shot("end") }
    }
}
