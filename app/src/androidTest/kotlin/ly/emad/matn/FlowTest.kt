package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** المهام اليومية كما يفعلها المستخدم على الشاشة. */
@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FlowTest {
    @get:org.junit.Rule val watch = Watch()
    @Before fun fresh() = Kit.clean()

    @Test fun a_writeLeaveAndComeBack() {
        Kit.start(); assertTrue(Kit.hasText(str(R.string.empty_title))); Kit.shot("f_empty"); Kit.newDoc(); assertTrue(Kit.hasText(str(R.string.untitled)))
        val c = Kit.ime(); for (w in listOf("خطة", "الرحلة", "إلى", "الجبل")) { ui { c.setComposingText(w.dropLast(1), 1); c.setComposingText(w, 1); c.commitText("$w ", 1) }; Thread.sleep(80) }; ui { c.commitText("\n", 1); c.commitText("اليوم الأول: الانطلاق صباحًا", 1) }
        Kit.waitSaved(); assertTrue("title is the first line", Kit.hasText("خطة الرحلة إلى الجبل")); assertTrue(Kit.editor.text.contains("اليوم الأول")); assertTrue(Kit.hasText("8 كلمات")); Kit.shot("f_writing"); Kit.leave()
        assertTrue(Kit.hasText("خطة الرحلة إلى الجبل")); assertTrue(Kit.hasText("اليوم الأول")); Kit.shot("f_home"); Kit.tapText("خطة الرحلة إلى الجبل"); assertEquals("خطة الرحلة إلى الجبل \nاليوم الأول: الانطلاق صباحًا", Kit.editor.text); Kit.focusOnly(); Kit.type(" وأكثر"); Kit.waitSaved(); assertTrue("the cursor place was forgotten", Kit.text(Kit.docs()[0].id)!!.endsWith("صباحًا وأكثر"))
    }
    @Test fun b_nameStarCopy() {
        io { Kit.make(null, listOf("مسودة العقد", "نص")) }; Kit.start(); Kit.tapDesc(str(R.string.more)); Kit.tapText(str(R.string.rename)); val f = Kit.need(By.clazz("android.widget.EditText")); f.text = "عقد التوريد"; Kit.tapText(str(R.string.save)); assertTrue(Kit.hasText("عقد التوريد")); assertTrue(Kit.hasText(str(R.string.renamed)))
        Kit.tapDesc(str(R.string.fav_add)); Kit.need(By.desc(str(R.string.fav_remove))); Kit.tapText(str(R.string.tab_fav)); assertTrue(Kit.hasText("عقد التوريد")); Kit.tapText(str(R.string.tab_docs)); Kit.tapDesc(str(R.string.more)); Kit.tapText(str(R.string.duplicate)); assertTrue(Kit.hasText(str(R.string.copy_of, "عقد التوريد"))); assertEquals(2, Kit.docs().size); assertEquals(1, Kit.docs().count { it.favorite })
        Kit.tapText(str(R.string.copy_of, "عقد التوريد")); Kit.editor; Kit.tapText(str(R.string.favorite)); Thread.sleep(500); assertEquals(2, Kit.docs().count { it.favorite }); Kit.tapText(str(R.string.rename)); Kit.need(By.clazz("android.widget.EditText")).text = "نسخة أخيرة"; Kit.tapText(str(R.string.save)); assertTrue(Kit.hasText("نسخة أخيرة")); Kit.leave(); assertTrue(Kit.hasText("نسخة أخيرة"))
    }
    @Test fun c_deleteUndoRestoreErase() {
        val id = io { Kit.make("قائمة قديمة", listOf("نص")) }; Kit.start(); Kit.tapDesc(str(R.string.more)); Kit.shot("f_menu"); Kit.tapText(str(R.string.delete)); assertTrue(Kit.gone(By.text("قائمة قديمة"))); Kit.shot("f_undo"); Kit.tapText(str(R.string.undo)); Kit.need(By.text("قائمة قديمة")); assertNull(Kit.docs()[0].trashedAt)
        Kit.tapText("قائمة قديمة"); Kit.editor; Kit.tapText(str(R.string.delete)); assertTrue("the editor stayed on a deleted document", Kit.gone(By.desc(str(R.string.doc_label)))); assertTrue(Kit.hasText(str(R.string.empty_title))); Kit.tapText(str(R.string.tab_trash)); Kit.need(By.text("قائمة قديمة")); assertTrue(Kit.hasText("يبقى 30 يومًا")); Kit.shot("f_trash"); Kit.tapText(str(R.string.restore)); assertTrue(Kit.hasText(str(R.string.empty_trash))); assertNull(Kit.docs()[0].trashedAt)
        io { Kit.repo.trash(id) }; Kit.tapText("قائمة قديمة"); Kit.tapText(str(R.string.erase_go)); assertTrue(Kit.hasText(str(R.string.erase_title, "قائمة قديمة"))); Kit.shot("f_erase"); Kit.tapText(str(R.string.erase_keep)); assertEquals(1, Kit.docs().size); Kit.tapText("قائمة قديمة"); Kit.tapText(str(R.string.erase_go)); Kit.need(By.text(str(R.string.erase_keep))); Kit.tapText(str(R.string.erase_go)); assertTrue(Kit.hasText(str(R.string.empty_trash))); assertEquals(0, Kit.docs().size)
        repeat(3) { io { Kit.repo.trash(Kit.make("م$it", listOf("x"))) } }; Kit.tapText(str(R.string.empty_trash_go)); Kit.need(By.text(str(R.string.empty_trash_title))); Kit.dev.findObjects(By.text(str(R.string.empty_trash_go))).maxBy { it.visibleCenter.y }.click(); assertTrue(Kit.hasText(str(R.string.empty_trash))); assertEquals(0, Kit.docs().size)
    }
    @Test fun d_sortAndSearch() {
        io { Kit.make("بيانات", listOf("المتابعة الشهرية للمخزن")); Thread.sleep(5); Kit.make("أسعار", listOf("قائمة")); Thread.sleep(5); Kit.make("تقرير", listOf("نص قصير", "تمت مراجعة كل البنود")) }; Kit.start()
        fun order() = Kit.dev.findObjects(By.text(java.util.regex.Pattern.compile("بيانات|أسعار|تقرير"))).sortedBy { it.visibleCenter.y }.map { it.text }
        Kit.need(By.text("بيانات")); assertEquals(listOf("تقرير", "أسعار", "بيانات"), order())
        Kit.tapText(str(R.string.sort_updated)); Kit.shot("f_sort"); Kit.tapText(str(R.string.sort_name)); Kit.back(); Thread.sleep(500); assertEquals(listOf("أسعار", "بيانات", "تقرير"), order()); Kit.tapText(str(R.string.sort_name)); Kit.tapText(str(R.string.za)); Kit.back(); Thread.sleep(500); assertEquals(listOf("تقرير", "بيانات", "أسعار"), order())
        val f = Kit.need(By.desc(str(R.string.search_hint))); f.click(); f.text = "مراجعه"; assertTrue("still listed", Kit.gone(By.text("بيانات"))); assertEquals(listOf("تقرير"), order()); assertTrue("no snippet", Kit.hasText("تمت مراجعة")); Kit.shot("f_search"); Kit.need(By.desc(str(R.string.search_hint))).text = "شيء غائب"; assertTrue(Kit.hasText(str(R.string.no_results))); Kit.tapDesc(str(R.string.clear)); Kit.need(By.text("بيانات"))
    }
    @Test fun e_selectCopyCutPaste() {
        io { Kit.make("تحديد", listOf("كلمة أولى هنا", "سطر آخر")) }; Kit.start(); Kit.tapText("تحديد"); Kit.openEditor(); val b = Kit.editor.visibleBounds; val x = b.right - (60 * Kit.app.resources.displayMetrics.density).toInt(); val y = b.top + (42 * Kit.app.resources.displayMetrics.density).toInt()
        Kit.dev.swipe(x, y, x, y, 120); Kit.need(By.text(str(R.string.copy))); Kit.shot("f_select"); Kit.tapText(str(R.string.copy)); val clip = ui { Kit.app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString() }; assertTrue("copied «$clip»", clip == "كلمة" || clip == "أولى")
        Kit.dev.swipe(x, y, x, y, 120); Kit.tapText(str(R.string.select_all)); Kit.tapText(str(R.string.cut)); assertTrue(Kit.gone(By.text(str(R.string.cut)))); assertTrue(Kit.editor.text.isNullOrEmpty()); Kit.dev.swipe(x, y, x, y, 120); Kit.tapText(str(R.string.paste)); assertEquals("كلمة أولى هنا\nسطر آخر", Kit.editor.text); Kit.waitSaved(); assertEquals("كلمة أولى هنا\nسطر آخر", Kit.text(Kit.docs()[0].id))
        val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll); c.performContextMenuAction(android.R.id.copy); c.setSelection(0, 0); c.performContextMenuAction(android.R.id.paste) }; assertEquals("كلمة أولى هنا\nسطر آخركلمة أولى هنا\nسطر آخر", Kit.editor.text)
    }
    @Test fun f_settingsStay() {
        Kit.start(); Kit.tapText(str(R.string.tab_settings)); Kit.shot("f_settings"); Kit.tapText(str(R.string.theme_dark)); Kit.tapText(str(R.string.size_xl)); Thread.sleep(400); Kit.shot("f_settings_dark"); assertEquals(ly.emad.matn.ui.ThemeChoice.DARK, Kit.prefs.theme.value); assertEquals(WritingSize.LARGER, Kit.prefs.size.value)
        Kit.tapText("English"); Kit.need(By.text("Settings")); Kit.need(By.text("Documents")); Kit.tapText("العربية"); Kit.need(By.text("الإعدادات")); Kit.tapText("بياناتك على الهاتف"); Kit.need(By.text("الحجم على الهاتف")); Kit.shot("f_data"); Kit.tapDesc("رجوع"); Kit.need(By.text("المظهر"))
    }
    @Test fun g_eraseAllNeedsTheWord() {
        repeat(3) { io { Kit.make("سري $it", listOf("نص")) } }; Kit.start(); Kit.tapText(str(R.string.tab_settings)); Kit.tapText(str(R.string.data)); Kit.tapText(str(R.string.erase_all)); Kit.need(By.text(str(R.string.erase_all_title))); fun go() = Kit.dev.findObjects(By.text(str(R.string.erase_all))).maxBy { it.visibleCenter.y }.click()
        go(); Thread.sleep(500); assertEquals(3, Kit.docs().size); Kit.need(By.clazz("android.widget.EditText")).text = "حدف"; go(); Thread.sleep(500); assertEquals("erased without the word", 3, Kit.docs().size); Kit.need(By.clazz("android.widget.EditText")).text = "حذف"; Thread.sleep(400); Kit.shot("f_erase_all"); go(); assertTrue(Kit.hasText(str(R.string.empty_title))); assertEquals(0, Kit.docs().size)
    }
    @Test fun h_scrollAndTypeAtTheEnd() {
        io { Kit.make("طويل", Kit.paragraphs(80)) }; Kit.start(); Kit.tapText("طويل"); Kit.openEditor(); val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll) }; val n = Kit.text(Kit.docs()[0].id)!!.length; ui { c.setSelection(n, n) }; Kit.type("\nالسطر الأخير"); assertTrue("typing went off the screen", Kit.editor.text.contains("السطر الأخير")); Kit.shot("f_end"); Kit.editor.fling(Direction.UP); Thread.sleep(800); Kit.waitSaved(); assertTrue(Kit.text(Kit.docs()[0].id)!!.endsWith("السطر الأخير"))
    }
    @Test fun i_quickTypingInSearchLosesNothing() {
        io { Kit.make("quarterly report", listOf("numbers")) }; Kit.start(); Kit.need(By.desc(str(R.string.search_hint))).click(); Thread.sleep(700); Kit.sh("input text quarterly"); Thread.sleep(700); assertEquals("quarterly", Kit.need(By.desc(str(R.string.search_hint))).text); assertTrue(Kit.hasText("quarterly report"))
    }
}
