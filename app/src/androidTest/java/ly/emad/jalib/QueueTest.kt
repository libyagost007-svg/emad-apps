package ly.emad.jalib

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** قائمة التحميل: لصق 4 روابط مرة وحدة (واحد منهم خربان)، يتحملوا وحدة بوحدة بالترتيب، والإشعار يقول «1 من 4». */
@RunWith(AndroidJUnit4::class)
class QueueTest : TestKit("queue") {
    @Test fun manyLinks() {
        try {
            fresh()
            val links = listOf("$srv/slow/clip.mp4?n=1", "$srv/slow/clip.mp4?n=2", "$srv/nothing-here.mp4", "$srv/slow/clip.mp4?n=3")
            dev.pressHome(); Thread.sleep(800); clip("الأول ${links[0]}\nالثاني ${links[1]}\n${links[2]} و ${links[3]}"); launch()
            see("وُجدت 4 روابط منسوخة", 20000); shot("offer-4")
            tap("حمّلها (4)"); see("وُجدت 4 روابط", 10000); shot("many-card")
            tap("حمّلها كلها (4)")
            until(15000, "ما انضافوش للطابور") { Queue.jobs.size == 4 }
            shot("queue")
            // الإشعار يوري مكان المقطع في الدفعة
            val nm = c.getSystemService(NotificationManager::class.java)
            var seen = ""
            until(60000, "الإشعار ما وراش «من 4»") {
                seen = nm.activeNotifications.filter { it.id == DownloadService.ID }.joinToString { "${it.notification.extras.getCharSequence("android.title")} ${it.notification.extras.getCharSequence("android.text")}" }
                seen.contains("من 4")
            }
            note("notification: $seen")
            until(240000, "الطابور ما خلصش") { Queue.jobs.none { it.active } }
            val js = Queue.jobs.toList(); js.forEach { note("job ${it.url} ${it.state} title=${it.title} msg=${it.msg}") }
            assertEquals("3 كملوا", 3, js.count { it.state == St.DONE })
            val bad = js.first { it.url.contains("nothing-here") }
            assertEquals("الخربان طاح لوحده", St.FAILED, bad.state); assertTrue("رسالة الخطأ فاضية", bad.msg.isNotBlank())
            assertTrue("العنوان ما تعرفش من المقطع", js.filter { it.state == St.DONE }.all { !it.autoTitle && !it.title.contains("10.0.2.2") })
            // بنفس الترتيب: n=1 أول وحدة في المكتبة (الأقدم)، n=3 آخرها
            val order = Library.items.reversed().map { r -> js.first { it.recId == r.id }.url.substringAfter("n=") }
            note("library order: $order"); assertEquals(listOf("1", "2", "3"), order)
            onMain { it.tab = 1 }; Thread.sleep(1500); shot("queue-done")
            see("إعادة")   // الخربان عنده زر إعادة
        } finally { shot("end") }
    }
}
