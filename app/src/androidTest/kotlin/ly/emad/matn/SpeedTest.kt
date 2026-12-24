package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.fmt
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** السرعة في التطبيق نفسه على مستند من مئة صفحة. أرقام المحاكي للمقارنة، وليست سرعة هاتف. */
@RunWith(AndroidJUnit4::class)
class SpeedTest {
    @get:org.junit.Rule val watch = Watch()
    @Test fun a_typingInAHundredPages() {
        Kit.clean(); val small = io { Kit.make("صفحة واحدة", Kit.paragraphs(9)) }; val big = io { Kit.make("مئة صفحة", Kit.paragraphs(1100)) }; Kit.start()
        for ((n, id) in listOf("صفحة واحدة" to small, "مئة صفحة" to big)) {
            val t0 = System.nanoTime(); Kit.tapText(n); Kit.editor; val opened = (System.nanoTime() - t0) / 1e6 - 350
            Kit.dev.swipe(Kit.dev.displayWidth / 2, Kit.dev.displayHeight * 2 / 3, Kit.dev.displayWidth / 2, Kit.dev.displayHeight / 4, 12); Thread.sleep(800); Kit.openEditor(); val c = Kit.ime(); val word = "المتابعة اليومية "; val times = ArrayList<Double>()
            val work = ArrayList<Double>()   // ما يفعله التطبيق للحرف: التعديل والتخطيط وإبقاء المؤشر ظاهرًا
            for (k in 0 until 80) { val a = System.nanoTime(); ui { val s = System.nanoTime(); c.setComposingText(word.take(k % word.length + 1), 1); work += (System.nanoTime() - s) / 1e6 }; Kit.ins.waitForIdleSync(); times += (System.nanoTime() - a) / 1e6; Thread.sleep(35) }
            ui { c.finishComposingText() }; times.sort(); work.sort(); log(fmt("SPEED %s: opened %.0f ms, a letter median %.1f p90 %.1f max %.1f ms, until the screen shows it %.0f ms (software drawing)", n, opened, work[40], work[72], work.last(), times[40])); Kit.waitSaved()
            assertTrue("a letter took ${work[40]} ms", work[40] < 16); assertTrue(Kit.text(id)!!.contains(word.take(4))); Kit.shot("speed_${if (id == big) "big" else "small"}"); Kit.leave()
        }
    }
    @Test fun b_savingTouchesOnlyWhatChanged() {
        Kit.clean(); val id = io { Kit.make("كبير", Kit.paragraphs(1100)) }; val times = (0 until 30).map { n -> val b = io { Kit.repo.load(id)!!.blocks[500] }; val a = System.nanoTime(); io { Kit.repo.save(ly.emad.matn.model.DocumentChange(id, n + 2L, listOf(b.copy(text = b.text + " $n")), emptyList(), "", "", 1, 1, 0, false)) }; (System.nanoTime() - a) / 1e6 }.sorted()
        var s = System.nanoTime(); val hits = io { Kit.repo.search("مراجعه البيانات") }; val find = (System.nanoTime() - s) / 1e6; s = System.nanoTime(); io { Kit.repo.load(id) }; val load = (System.nanoTime() - s) / 1e6
        log(fmt("SPEED save one paragraph median %.1f max %.1f ms, search %.1f ms, load 100 pages %.0f ms", times[15], times.last(), find, load)); assertEquals(1, hits.size); assertTrue(times[15] < 100)
    }
    @Test fun c_flingStaysSmooth() {
        Kit.clean(); io { Kit.make("طويل", Kit.paragraphs(1100)) }; Kit.start(); Kit.tapText("طويل"); Kit.editor; Kit.sh("dumpsys gfxinfo ly.emad.matn reset"); repeat(6) { Kit.dev.swipe(500, Kit.dev.displayHeight * 3 / 4, 500, Kit.dev.displayHeight / 4, 6); Thread.sleep(700) }
        val g = Kit.sh("dumpsys gfxinfo ly.emad.matn"); log("SPEED fling " + Regex("(Total frames rendered|Janky frames|50th percentile|90th percentile): [^\\n]+").findAll(g).map { it.value }.distinct().take(4).joinToString("; ")); assertTrue(Kit.dev.hasObject(By.desc(Kit.str(R.string.doc_label)))); Kit.leave()
    }
    /** زمن التمرير على المعالج وحده، من غير رسم الشاشة الذي يبطئه المحاكي. */
    @Test fun d_scrollStepOnTheProcessor() = ui {
        var id = 0L; val e = ly.emad.matn.editor.EditorEngine(Kit.paragraphs(1100).mapIndexed { i, t -> ly.emad.matn.model.Block(++id, i * 1000L, t) }, { ++id }); e.style(androidx.core.content.res.ResourcesCompat.getFont(Kit.app, R.font.amiri), 52f, 0, 18, 40, 200); e.resize(980, 1800); e.scrollBy(0f)
        val times = (0 until 400).map { val a = System.nanoTime(); e.scrollBy(120f); var i = e.top; var y = -e.topOffset; while (i < e.paragraphs.size && y < e.height) { y += e.lay(i).height; i++ }; (System.nanoTime() - a) / 1e6 }.sorted(); log(fmt("SPEED a scroll step median %.2f p90 %.2f max %.1f ms", times[200], times[360], times.last())); assertTrue(times[360] < 16)
    }
}
