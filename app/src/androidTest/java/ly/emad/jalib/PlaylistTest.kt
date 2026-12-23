package ly.emad.jalib

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** قائمة تشغيل: كل المقاطع تبان، تختار اللي تبيه، وتتحمل بنفس ترتيب القائمة. «شيل الكل» يقفل زر التحميل. */
@RunWith(AndroidJUnit4::class)
class PlaylistTest : TestKit("playlist") {
    @Test fun pick() {
        try {
            fresh()
            val entries = (1..5).map { Entry("$clipUrl?p=$it", "مقطع تجريبي $it") }
            TestHooks.info = Info("$srv/list", "قائمة تجريبية", null, 0, "youtube", emptyList(), 0, false, true, entries)
            val f = see("رابط الفيديو"); f.click(); Thread.sleep(300); f.text = "$srv/list"; dev.pressBack(); Thread.sleep(300); tap("جلب الفيديو")
            see("اخترت 5 من 5", 30000); shot("all")
            seek("مقطع 2").click(); Thread.sleep(300); seek("مقطع 4").click(); Thread.sleep(300); seek("اخترت 3 من 5"); seek("تحميل المختار (3)"); shot("picked")
            seek("اختار الكل").click(); seek("اخترت 5 من 5"); seek("شيل الكل").click(); seek("اخترت 0 من 5"); shot("none")
            seek("تحميل المختار (0)").click(); Thread.sleep(1200)
            assertTrue("الزر لازم يكون مقفول لما ما فيش مختار", Queue.jobs.isEmpty())
            seek("اختار الكل").click(); seek("اخترت 5 من 5"); seek("مقطع 2").click(); Thread.sleep(300); seek("مقطع 4").click(); Thread.sleep(300)
            seek("تحميل المختار (3)").click()
            TestHooks.info = null
            waitLib(3)
            until(60000, "باقي في الطابور") { Queue.jobs.none { it.active } }
            val order = Library.items.reversed().map { it.title }; note("order: $order")
            assertEquals(listOf("مقطع تجريبي 1", "مقطع تجريبي 3", "مقطع تجريبي 5"), order)
        } finally { TestHooks.info = null; shot("end") }
    }
}
