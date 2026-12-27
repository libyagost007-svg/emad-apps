package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import ly.emad.matn.model.*
import ly.emad.matn.ui.ThemeChoice
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** الخصائص الأربع كما يستعملها صاحب الهاتف: يلمس الأزرار، ويغلق المستند، ويدور الهاتف. */
@RunWith(AndroidJUnit4::class)
class MoreFlowTest {
    @get:org.junit.Rule val watch = Watch()
    @Before fun before() = Kit.clean()
    @After fun after() { Kit.dev.setOrientationNatural(); Kit.stop(); io { Kit.repo.eraseAll() } }
    private fun open(title: String, body: List<String>): Long { val id = io { Kit.make(title, body) }; Kit.start(); Kit.tapText(title); Kit.openEditor(); Thread.sleep(500); return id }
    private fun pick(a: Int, b: Int = a) { val c = Kit.ime(); ui { c.finishComposingText(); c.setSelection(a, b) }; Thread.sleep(350) }
    private fun saved() { Thread.sleep(600); Kit.waitSaved() }
    private fun trail() { Kit.dev.findObject(By.text(str(R.string.options))) ?: Kit.back(); Kit.option(R.string.trail); Kit.need(By.text(str(R.string.trail))) }
    private fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 15000; while (!ok()) { check(System.currentTimeMillis() < end) { Kit.shot("missing_until"); "never happened" }; Thread.sleep(80) } }

    @Test fun a_theLogStaysAfterClosingAndGoesBack() {
        val id = open("العقد", listOf("بند أول")); pick(7); Kit.type(" وزيادة"); Thread.sleep(3500); pick(0, 3); Kit.tapText(str(R.string.bold)); saved(); pick(14); Kit.type("\nسطر كُتب بالخطأ"); saved(); Kit.stop(); Kit.start(); Kit.tapText("العقد"); Kit.openEditor(); Thread.sleep(800); pick(2)
        trail(); assertTrue("not checked", Kit.hasText(str(R.string.trail_whole), 15000)); assertTrue(Kit.hasText("وزيادة")); assertTrue(Kit.hasText(str(R.string.trail_born))); Thread.sleep(500); Kit.shot("t1_log"); Kit.tap(By.text(str(R.string.trail_format))); Kit.need(By.text(str(R.string.trail_back))); Thread.sleep(700); Kit.shot("t2_entry"); Kit.tapText(str(R.string.trail_back)); Kit.need(By.text(str(R.string.trail_restore_title))); Thread.sleep(700); Kit.shot("t3_ask"); Kit.tapText(str(R.string.trail_restore_go))
        until { Kit.text(id) == "بند أول وزيادة" }; assertTrue(Kit.gone(By.text(str(R.string.trail)))); Thread.sleep(500); Kit.shot("t4_back"); Kit.tapText(str(R.string.undo)); until { Kit.text(id) == "بند أول وزيادة\nسطر كُتب بالخطأ" }; trail(); Kit.need(By.textStartsWith(str(R.string.trail_undo) + ":")); assertTrue(Kit.hasText(str(R.string.trail_restore))); assertTrue(Kit.hasText(str(R.string.trail_undone))); Thread.sleep(500); Kit.shot("t5_after")
        assertEquals("the log offers a way to change it", 0, Kit.dev.findObjects(By.text(str(R.string.delete))).size); Kit.back(); Kit.need(By.desc(str(R.string.doc_label))); assertEquals(Proof.WHOLE, io { Kit.repo.proof(id) })
    }
    @Test fun b_aChangeFromOutsideIsShown() { val id = open("ملف", listOf("المبلغ 100")); pick(10); Kit.type(" دينار"); saved(); io { Kit.repo.raw("UPDATE trail SET ended = ended - 86400000 WHERE docId = $id AND seq = 2") }; trail(); assertTrue(Kit.hasText(str(R.string.trail_changed), 15000)); Thread.sleep(400); Kit.shot("t6_changed") }
    @Test fun c_noLogYetAndEnglishDark() { Kit.clean(Language.ENGLISH, ThemeChoice.DARK); val id = open("Notes", listOf("one two")); io { Kit.repo.raw("DELETE FROM trail"); Kit.repo.raw("DELETE FROM trail_head") }; trail(); Kit.need(By.text(str(R.string.trail_none))); Thread.sleep(400); Kit.shot("t7_none_en"); Kit.back(); Kit.openEditor(); pick(7); Kit.type(" three"); saved(); trail(); assertTrue(Kit.hasText(str(R.string.trail_older))); assertTrue(Kit.hasText(str(R.string.trail_whole), 15000)); Thread.sleep(400); Kit.shot("t8_en"); assertEquals("one two three", Kit.text(id)) }
    @Test fun d_replaceFromTheFindBar() {
        val id = open("استبدال", listOf("السعر قديم والسعر ثابت", "سعر آخر")); pick(0); Kit.tapText(str(R.string.find)); Thread.sleep(600); Kit.finder().text = "سعر"; assertTrue(Kit.hasText(str(R.string.find_of, "1", "3"))); Kit.shot("r1_find"); Kit.tapText(str(R.string.find_whole)); assertTrue(Kit.hasText(str(R.string.find_of, "1", "1"))); Kit.tapText(str(R.string.find_whole)); assertTrue("the place moved", Kit.hasText(str(R.string.find_of, "3", "3"))); Kit.tapDesc(str(R.string.find_next)); assertTrue(Kit.hasText(str(R.string.find_of, "1", "3")))
        Kit.tapText(str(R.string.replace)); val hint = str(R.string.replace_hint); Kit.need(By.desc(hint)); Thread.sleep(400); Kit.tap(By.desc(hint)); Thread.sleep(500); Kit.need(By.pkg(Kit.app.packageName).clazz("android.widget.EditText").focused(true)).text = "ثمن"; Thread.sleep(300); Kit.shot("r2_replace"); Kit.tapText(str(R.string.replace_one)); until { Kit.text(id) == "الثمن قديم والسعر ثابت\nسعر آخر" }; assertTrue(Kit.hasText(str(R.string.find_of, "1", "2")))
        Kit.tapText(str(R.string.replace_all)); until { Kit.text(id) == "الثمن قديم والثمن ثابت\nثمن آخر" }; assertTrue(Kit.hasText(str(R.string.find_none))); Thread.sleep(300); Kit.shot("r3_done"); Kit.tapDesc(str(R.string.find_close)); Kit.openEditor(); pick(0); Kit.tapText(str(R.string.undo)); until { Kit.text(id) == "الثمن قديم والسعر ثابت\nسعر آخر" }; trail(); assertTrue(Kit.hasText(str(R.string.trail_replace))); Thread.sleep(400); Kit.shot("r4_log")
    }
    @Test fun e_copyFormatOntoSeveralWords() {
        val id = open("فرشاة", listOf("مصدر ثم هدف ثم آخر")); pick(0, 4); Kit.tapText(str(R.string.colour)); Kit.tapDesc(str(R.string.colour_red)); Kit.tapText(str(R.string.font)); Kit.tapText("22"); Kit.need(By.text(str(R.string.copy_format))); Kit.shot("b1_panel"); Kit.tapText(str(R.string.copy_format)); Kit.need(By.text(str(R.string.brush_apply))); Thread.sleep(400); Kit.shot("b2_strip"); Kit.openEditor(); pick(10); Kit.tapText(str(R.string.brush_apply)); pick(16); Kit.tapText(str(R.string.brush_apply)); saved(); Kit.shot("b3_done")
        val b = io { Kit.repo.load(id)!!.blocks[0] }; val f = Fmt(ink = Ink.RED, size = 22); assertEquals(f, b.runs.at(9)); assertEquals(f, b.runs.at(16)); assertTrue(b.runs.at(5).plain); Kit.dev.setOrientationLeft(); Thread.sleep(2500); Kit.need(By.text(str(R.string.brush_end))); Kit.shot("b4_side"); Kit.tapText(str(R.string.brush_end)); assertTrue(Kit.gone(By.text(str(R.string.brush_apply))))
    }
    @Test fun f_lineSpacingFromThePanel() { val id = open("تباعد", listOf(Kit.paragraphs(2)[1].repeat(3), "آخر")); pick(3); Kit.tapText(str(R.string.para)); Kit.need(By.text(str(R.string.line_spacing))); Kit.tapText("1.5"); Thread.sleep(400); Kit.shot("s1_spacing"); saved(); assertEquals(150, io { Kit.repo.load(id)!!.blocks[0].style.line }); assertEquals(0, io { Kit.repo.load(id)!!.blocks[1].style.line }); Kit.stop(); Kit.start(); Kit.tapText("تباعد"); Kit.openEditor(); val e = Kit.engine(); assertEquals(150, ui { e.stylesOf(0, 1)[0].line }) }
}
