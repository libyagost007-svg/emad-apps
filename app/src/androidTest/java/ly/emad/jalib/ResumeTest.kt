package ly.emad.jalib

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * يكمل من وين وقف: فيديو كبير بطيء، النت يقطع في النص (وضع الطيران)، الجزء المحمّل يقعد محفوظ،
 * ولما يرجع النت يكمل بدل ما يبدا من الأول (الخادم يحسب كم بايت بعث).
 */
@RunWith(AndroidJUnit4::class)
class ResumeTest : TestKit("resume") {
    private fun airplane(on: Boolean) { note("airplane $on: " + sh("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}").trim()) }

    @Test fun resume() {
        try {
            fresh()
            val size = JSONObject(http("/stats")).optLong("size:big.mp4"); note("big.mp4 = $size B"); assertTrue(size > 3_000_000)
            val job = Job(url = "$srv/slow/big.mp4", title = "فيديو كبير", site = "web", kind = Kind.VIDEO)
            Queue.add(c, job)
            until(120000, "ما بداش يحمّل") { (Queue.get(job.id)?.progress ?: 0f) >= 0.3f }
            note("progress before cut: ${Queue.get(job.id)?.progress}")
            airplane(true)
            until(120000, "ما وقفش لما قطع النت") { Queue.get(job.id)?.state == St.WAITING }
            val w = Queue.get(job.id)!!; note("waiting: ${w.msg} p=${w.progress}"); shot("waiting")
            onMain { it.tab = 1 }; Thread.sleep(1500); shot("queue-waiting")
            // الجزء المحمّل في مكان ما يمسحهوش أندرويد (مش الكاش)
            val dir = File(c.noBackupFilesDir, "jobs/${job.id}")
            val parts = dir.listFiles()?.map { "${it.name}:${it.length()}" } ?: emptyList(); note("partial: $parts")
            assertTrue("الجزء المحمّل مش محفوظ", dir.listFiles()?.any { it.length() > 500_000 } == true)
            assertFalse("الجزء في الكاش", File(c.cacheDir, "jobs/${job.id}").exists() && File(c.cacheDir, "jobs/${job.id}").list()?.isNotEmpty() == true)
            Thread.sleep(5000)
            airplane(false)
            until(240000, "ما كملش بعد ما رجع النت") { Queue.get(job.id)?.state == St.DONE }
            val st = JSONObject(http("/stats")); val sent = st.optLong("sent:big.mp4"); note("served $sent B for $size B, ranges=${st.optString("ranges:big.mp4")}")
            assertTrue("بدا من الأول بدل ما يكمل ($sent من $size)", sent < size * 1.5)
            val r = Library.items.first(); note("done ${r.name} ${r.size}B")
            assertTrue("الملف ناقص", r.size > size * 0.9)
            assertFalse("الجزء المؤقت ما انمسحش", dir.exists())
            // بعد ما يتسكر جالب وهو يحمّل: المهمة ترجع للطابور (مش ضايعة)
            ins.runOnMainSync { Queue.jobs.add(0, job.copy(id = "rx", state = St.RUNNING, progress = .4f)); Queue.save() }
            Queue.load(c); assertEquals(St.QUEUED, Queue.get("rx")?.state); assertEquals(.4f, Queue.get("rx")!!.progress, .01f)
            ins.runOnMainSync { Queue.jobs.removeAll { it.id == "rx" }; Queue.save() }
            note("reload after close → queued ok")
        } finally { runCatching { airplane(false) }; shot("end") }
    }
}
