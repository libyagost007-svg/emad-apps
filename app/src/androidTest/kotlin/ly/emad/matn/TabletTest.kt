package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabletTest {
    @get:org.junit.Rule val watch = Watch()
    @Before fun fresh() { Kit.clean(); Kit.dev.setOrientationLandscape(); Thread.sleep(1500) }
    private fun list(t: String) = Kit.dev.findObjects(By.text(t)).minByOrNull { if (it.visibleBounds.right > Kit.dev.displayWidth / 2) 0 else 1 }!!

    @Test fun a_listAndDocumentTogether() {
        val a = io { Kit.make("ألف", listOf("نص ألف")) }; val b = io { Kit.make("باء", listOf("نص باء")) }; Kit.start(); assertTrue(Kit.hasText(str(R.string.pick_doc))); Kit.shot("t_home"); Kit.tapText("ألف"); Kit.editor; assertTrue("the list left the screen", Kit.dev.hasObject(By.text("باء"))); Kit.openEditor(); val c = Kit.ime(); ui { c.finishComposingText(); c.setSelection(6, 6); c.commitText(" جديد", 1) }; Kit.shot("t_edit")
        list("باء").click(); assertTrue(Kit.hasText("نص باء")); Thread.sleep(600); assertEquals("نص ألف جديد", Kit.text(a)); assertEquals("نص باء", Kit.text(b)); Kit.tapDesc(str(R.string.new_doc)); Thread.sleep(800); Kit.type("ثالث"); Kit.waitSaved(); assertEquals(3, Kit.docs().size)
    }
    @Test fun b_deletingTheOpenDocumentClosesIt() {
        io { Kit.make("ألف", listOf("نص ألف")) }; Kit.start(); Kit.tapText("ألف"); Kit.editor; Kit.tapDesc(str(R.string.more)); Kit.dev.findObjects(By.text(str(R.string.delete))).maxBy { it.visibleBounds.width() }.let { it.click() }; assertTrue(Kit.gone(By.desc(str(R.string.doc_label)))); assertNotNull(Kit.docs()[0].trashedAt); Kit.tapText(str(R.string.undo)); Kit.need(By.text("ألف")); Kit.tapDesc(str(R.string.tab_settings)); Kit.need(By.text(str(R.string.theme))); Kit.shot("t_settings")
    }
    @Test fun c_copyFromTheListHasTheLastLetters() {
        io { Kit.make("ألف", listOf("نص")) }; Kit.start(); Kit.tapText("ألف"); Kit.openEditor(); val c = Kit.ime(); ui { c.finishComposingText(); c.setSelection(2, 2); c.commitText(" آخر", 1) }; Kit.tapDesc(str(R.string.more)); Kit.need(By.text(str(R.string.duplicate))); Thread.sleep(700); val o = Kit.dev.findObjects(By.text(str(R.string.duplicate))); o.maxBy { it.visibleBounds.width() }.click(); val end = System.currentTimeMillis() + 8000; while (Kit.docs().size < 2 && System.currentTimeMillis() < end) Thread.sleep(100); assertEquals(2, Kit.docs().size); assertTrue(Kit.docs().all { Kit.text(it.id) == "نص آخر" })
    }
    @Test fun e_everythingInOneBar() {
        io { Kit.make("ألف", listOf("نص للتنسيق هنا", "سطر آخر")) }; Kit.start(); Kit.tapText("ألف"); Kit.openEditor(); Thread.sleep(500); for (t in listOf(R.string.undo, R.string.redo, R.string.bold, R.string.italic, R.string.underline, R.string.colour, R.string.font, R.string.para, R.string.find, R.string.options)) Kit.need(By.text(str(t))); Kit.shot("t_bar"); val c = Kit.ime(); ui { c.setSelection(0, 2) }; Thread.sleep(300); Kit.tapText(str(R.string.bold)); Kit.tapText(str(R.string.para)); Kit.need(By.text(str(R.string.look))); Kit.shot("t_panel"); Kit.tapText(str(R.string.look_heading)); Kit.waitSaved(); assertEquals(ly.emad.matn.model.Look.HEADING, io { Kit.repo.load(Kit.docs()[0].id)!! }.blocks[0].style.look)
    }
    @Test fun d_turningKeepsTheDocument() { io { Kit.make("ألف", Kit.paragraphs(30)) }; Kit.start(); Kit.tapText("ألف"); Kit.editor; try { Kit.dev.setOrientationPortrait(); Thread.sleep(2500); Kit.editor; Kit.shot("t_portrait") } finally { Kit.dev.setOrientationLandscape(); Thread.sleep(2000) }; Kit.editor }
}
