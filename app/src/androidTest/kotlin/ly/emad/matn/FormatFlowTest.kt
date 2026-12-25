package ly.emad.matn

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import ly.emad.matn.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** المرحلة الثانية على الشاشة: الشريط واللوحات والبحث وحالات «ماذا لو؟» الخاصة بها. */
@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FormatFlowTest {
    @get:org.junit.Rule val watch = Watch()
    @Before fun fresh() { Kit.repo.faults.clear(); io { Kit.repo.raw("PRAGMA max_page_count = 1000000") }; Kit.clean() }
    private fun open(title: String, body: List<String>): Long { val id = io { Kit.make(title, body) }; Kit.start(); Kit.tapText(title); Kit.openEditor(); Thread.sleep(500); return id }
    private fun pick(a: Int, b: Int = a) { val c = Kit.ime(); ui { c.finishComposingText(); c.setSelection(a, b) }; Thread.sleep(350) }
    private fun block(id: Long, i: Int) = io { Kit.repo.load(id)!!.blocks[i] }
    private fun keys() = Kit.sh("dumpsys input_method").contains("mInputShown=true")
    private fun keysAre(on: Boolean): Boolean { repeat(40) { if (keys() == on) return true; Thread.sleep(100) }; return false }
    private fun saved() { Thread.sleep(150); Kit.waitSaved() }

    @Test fun a_theBarFormatsWhatIsSelected() {
        val id = open("تنسيق", listOf("كلمة عادية وأخرى", "سطر آخر")); pick(0, 4); Kit.need(By.text(str(R.string.bold))); Kit.shot("p_selected"); assertTrue("the selection bar still shows search", Kit.dev.findObject(By.text(str(R.string.find))) == null)
        Kit.tapText(str(R.string.bold)); Kit.tapText(str(R.string.italic)); Kit.tapText(str(R.string.underline)); saved(); assertEquals(Fmt(bold = true, italic = true, underline = true), block(id, 0).runs.at(0)); assertTrue(block(id, 0).runs.at(5).plain); assertTrue("the keyboard left", keys())
        Kit.tapText(str(R.string.undo)); saved(); assertEquals(Fmt(bold = true, italic = true), block(id, 0).runs.at(0)); pick(2, 9); Kit.tapText(str(R.string.bold)); saved(); assertTrue("first press makes all of it bold", (2..8).all { block(id, 0).runs.at(it).bold }); Kit.tapText(str(R.string.bold)); saved(); assertTrue((2..8).none { block(id, 0).runs.at(it).bold })
        Kit.leave(); Kit.tapText("تنسيق"); Kit.openEditor(); val e = Kit.engine(); assertEquals("lost after closing", Fmt(bold = true, italic = true), ui { e.runsOf(0, 1).at(0) }); assertFalse("undo starts over", ui { e.canUndo })
    }
    @Test fun b_panelsTakeThePlaceOfTheKeyboard() {
        val id = open("لوحات", listOf("نص أول", "نص ثانٍ", "نص ثالث")); pick(0, 6); Kit.tapText(str(R.string.font)); Kit.need(By.text(str(R.string.font_kind))); assertTrue("keyboard and panel together", keysAre(false)); Kit.shot("p_font"); Kit.tapText(str(R.string.font_cairo)); Kit.tapText("28"); saved(); assertEquals(Fmt(face = Face.CAIRO, size = 28), block(id, 0).runs.at(1))
        Kit.tapText(str(R.string.colour)); Kit.tapDesc(str(R.string.colour_blue)); Kit.need(By.text(str(R.string.highlight))); val marks = Kit.dev.findObjects(By.desc(str(R.string.colour_yellow))); marks.last().click(); Thread.sleep(300); Kit.shot("p_colour"); saved(); assertEquals(Fmt(face = Face.CAIRO, size = 28, ink = Ink.BLUE, mark = Mark.YELLOW), block(id, 0).runs.at(1))
        Kit.tapText(str(R.string.para)); Kit.tapText(str(R.string.look_title)); Kit.tapDesc(str(R.string.align_center)); Kit.shot("p_para"); saved(); assertEquals(ParaStyle(Look.TITLE, Align.CENTER), block(id, 0).style); assertEquals("a title has its own size", 0, block(id, 0).runs.at(1).size); assertTrue(block(id, 1).style.plain)
        Kit.back(); assertTrue("back did not close the panel", Kit.gone(By.text(str(R.string.look)))); assertNotNull("back left the document", Kit.editor); Kit.tapText(str(R.string.para)); Kit.need(By.text(str(R.string.look))); Kit.tap(By.desc(str(R.string.doc_label))); assertTrue("touching the text did not bring the keyboard", keysAre(true)); assertTrue(Kit.gone(By.text(str(R.string.look))))
        Kit.tapText(str(R.string.para)); Kit.need(By.text(str(R.string.look))); Kit.tapText(str(R.string.para)); assertTrue("the same button did not bring the keyboard back", keysAre(true))
    }
    @Test fun c_listsFromThePanel() {
        val id = open("قوائم", listOf("أول", "ثانٍ", "ثالث")); pick(0, 13); Kit.tapText(str(R.string.para)); Kit.tapDesc(str(R.string.list_number)); Kit.shot("p_list"); saved(); assertTrue((0..2).all { block(id, it).style.list == ListKind.NUMBER }); pick(5); Kit.tapDesc(str(R.string.indent_more)); saved(); assertEquals(1, block(id, 1).style.level); Kit.tapDesc(str(R.string.indent_less)); saved(); assertEquals(0, block(id, 1).style.level)
        Kit.back(); val f = io { Kit.repo.exportText(id, "x") }!!; assertEquals("1. أول\n2. ثانٍ\n3. ثالث", f.readText()); pick(8); Kit.type("\n"); Kit.type("بند جديد"); saved(); val e = Kit.engine(); assertEquals(listOf("1.", "2.", "3.", "4."), ui { e.paragraphs.indices.map { e.lay(it); e.marker(it) } }); Kit.shot("p_list_typed")
    }
    @Test fun d_undoAndRedoButtons() {
        val id = open("تراجع", listOf("بداية")); pick(5); val u = { t: Int -> Kit.need(By.text(str(t))).let { o -> var p = o; while (!p.isClickable && p.parent != null && p.className != "android.view.ViewGroup") p = p.parent; p.isEnabled } }
        Kit.type(" وكلام"); assertTrue(u(R.string.undo)); Kit.tapText(str(R.string.undo)); assertEquals("بداية", Kit.editor.text); Kit.tapText(str(R.string.redo)); assertEquals("بداية وكلام", Kit.editor.text); val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll); c.commitText("", 1) }; assertTrue(Kit.editor.text.isNullOrEmpty()); Kit.tapText(str(R.string.undo)); saved(); assertEquals("بداية وكلام", Kit.text(id)); Kit.type("!"); val e = Kit.engine(); assertFalse("redo stayed after typing", ui { e.canRedo })
    }
    @Test fun e_typingAfterChoosingAFormat() {
        val id = open("اختيار", listOf("قبل")); pick(3); Kit.type(" "); Kit.tapText(str(R.string.font)); Kit.need(By.text(str(R.string.font_kind))); Kit.tapText(str(R.string.bold)); Kit.tapText(str(R.string.font)); assertTrue(keysAre(true)); Kit.type("غامق"); saved(); assertEquals("قبل غامق", Kit.text(id)); assertTrue(block(id, 0).runs.at(6).bold); assertFalse(block(id, 0).runs.at(1).bold)
    }
    @Test fun f_findInside() {
        open("بحث", Kit.paragraphs(30) + listOf("الاِنجاز الأخير")); val n = 30.let { Kit.paragraphs(30).sumOf { p -> Regex("الإنجاز").findAll(p).count() } } + 1; Kit.tapText(str(R.string.find)); Thread.sleep(600); val f = Kit.need(By.desc(str(R.string.find_hint)).clazz("android.widget.EditText")); f.text = "الانجاز"; assertTrue("no count", Kit.hasText(str(R.string.find_of, "1", "$n"))); Kit.shot("p_find")
        Kit.tapDesc(str(R.string.find_next)); assertTrue(Kit.hasText(str(R.string.find_of, "2", "$n"))); Kit.tapDesc(str(R.string.find_prev)); Kit.tapDesc(str(R.string.find_prev)); assertTrue("previous does not wrap to the end", Kit.hasText(str(R.string.find_of, "$n", "$n"))); assertTrue("the last result is out of sight", Kit.editor.text.contains("الأخير"))
        val e = Kit.need(By.desc(str(R.string.find_hint)).clazz("android.widget.EditText")); e.text = "غير موجود"; assertTrue(Kit.hasText(str(R.string.find_none))); Kit.shot("p_find_none"); Kit.need(By.desc(str(R.string.find_hint)).clazz("android.widget.EditText")).text = "الأخير"; assertTrue(Kit.hasText(str(R.string.find_of, "1", "1"))); Kit.tapDesc(str(R.string.find_close)); assertTrue(Kit.gone(By.desc(str(R.string.find_hint)))); assertTrue("the result is not left selected", Kit.hasText(str(R.string.bold)))
        Kit.focusOnly(); val x = Kit.engine(); assertEquals("الأخير", ui { x.text.substring(x.selectionStart, x.selectionEnd) })
    }
    @Test fun g_editingWhileSearching() {
        open("بحث", listOf("واحد", "واحد", "آخر")); Kit.tapText(str(R.string.find)); Thread.sleep(500); Kit.need(By.desc(str(R.string.find_hint)).clazz("android.widget.EditText")).text = "واحد"; assertTrue(Kit.hasText(str(R.string.find_of, "1", "2"))); Kit.openEditor(); pick(13); Kit.type(" واحد"); assertTrue("the count did not follow", Kit.hasText(str(R.string.find_of, "1", "3"), 5000) || Kit.dev.hasObject(By.textEndsWith(" 3"))); Kit.back(); Kit.back(); assertTrue(Kit.gone(By.desc(str(R.string.find_hint)))); assertNotNull(Kit.editor)
    }
    @Test fun h_turningKeepsSelectionUndoAndPanel() {
        open("دوران", Kit.paragraphs(20)); pick(100, 110); Kit.tapText(str(R.string.bold)); Kit.tapText(str(R.string.para)); Kit.need(By.text(str(R.string.look)))
        try { Kit.dev.setOrientationLeft(); Thread.sleep(2500); Kit.need(By.text(str(R.string.look))); Kit.shot("p_land_panel"); assertFalse("the keyboard covered the panel", keys()); Kit.back(); Kit.openEditor(); Thread.sleep(900); Kit.shot("p_land_keys"); val e = Kit.engine(); assertTrue(ui { e.canUndo }); assertTrue("no room left to write: ${Kit.editor.visibleBounds}", Kit.editor.visibleBounds.height() > 60 * app.resources.displayMetrics.density) } finally { Kit.dev.setOrientationNatural(); Thread.sleep(2000) }
        val e = Kit.engine(); assertTrue(ui { e.undo() }); assertTrue(ui { e.runsOf(100, 110).plain })
    }
    @Test fun i_storageFullWhileFormatting() {
        val id = open("مساحة", Kit.paragraphs(900)); io { Kit.repo.raw("PRAGMA max_page_count = 30") }; val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll) }; Thread.sleep(400); Kit.tapText(str(R.string.italic)); assertTrue(Kit.hasText(str(R.string.not_saved))); assertTrue(block(id, 0).runs.plain); val e = Kit.engine(); assertTrue(ui { e.current().italic }); io { Kit.repo.raw("PRAGMA max_page_count = 1000000") }; Kit.waitSaved(40000); assertTrue(block(id, 0).runs.at(3).italic)
    }
    @Test fun j_aHundredPagesAtOnce() {
        val id = open("ضخم", Kit.paragraphs(1100)); val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll) }; Thread.sleep(500); val t = System.nanoTime(); Kit.tapText(str(R.string.bold)); val shown = (System.nanoTime() - t) / 1e6; Kit.waitSaved(30000); Kit.log(Kit.fmt("CASE 100 pages made bold: on screen within %.0f ms, saved within %.0f ms", shown, (System.nanoTime() - t) / 1e6)); assertTrue(block(id, 1090).runs.at(0).bold); Kit.tapText(str(R.string.undo)); Kit.waitSaved(30000); assertTrue(block(id, 1090).runs.plain)
    }
    @Test fun k_pastingFromAPageAndWithoutFormat() {
        val id = open("لصق", listOf("")); val m = app.getSystemService(ClipboardManager::class.java); ui { m.setPrimaryClip(ClipData.newHtmlText(null, "عنوان\nمهم", "<h1>عنوان</h1><p>كلام <b>مهم</b></p><img src=x onerror=alert(1)><script>bad()</script>")) }; val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.paste) }; saved(); assertEquals("عنوان\nكلام مهم", Kit.text(id)); assertEquals(Look.TITLE, block(id, 0).style.look); assertTrue(block(id, 1).runs.at(6).bold); Kit.shot("p_pasted")
        ui { c.performContextMenuAction(android.R.id.selectAll); c.performContextMenuAction(android.R.id.pasteAsPlainText) }; saved(); assertEquals("عنوان\nمهم", Kit.text(id)); assertTrue(block(id, 1).runs.plain)
    }
    @Test fun l_shortcutsOnARealKeyboard() {
        val id = open("مفاتيح", listOf("abc def")); pick(0, 3); fun ctrl(k: Int) { Kit.dev.pressKeyCode(k, KeyEvent.META_CTRL_ON); Thread.sleep(250) }; ctrl(KeyEvent.KEYCODE_B); ctrl(KeyEvent.KEYCODE_U); saved(); assertEquals(Fmt(bold = true, underline = true), block(id, 0).runs.at(1)); ctrl(KeyEvent.KEYCODE_Z); saved(); assertEquals(Fmt(bold = true), block(id, 0).runs.at(1)); ctrl(KeyEvent.KEYCODE_F); Kit.need(By.desc(str(R.string.find_close))); assertTrue("the selected word was not searched", Kit.hasText(str(R.string.find_of, "1", "1")))
    }
    @Test fun m_aScreenReaderCanDoItAll() {
        val id = open("قارئ", listOf("كلمة أولى هنا")); fun node(p: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? { fun go(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { if (n == null) return null; if (p(n)) return n; for (i in 0 until n.childCount) go(n.getChild(i))?.let { return it }; return null }; return go(Kit.ins.uiAutomation.rootInActiveWindow) }
        val t = node { it.className == "android.widget.EditText" }!!; val names = t.actionList.map { it.id }; assertTrue("no way to select", AccessibilityNodeInfo.ACTION_SET_SELECTION in names); assertTrue(t.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 5); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 9) })); Thread.sleep(600); Kit.need(By.text(str(R.string.bold)))
        fun named(n: AccessibilityNodeInfo, s: String): Boolean = n.text?.toString() == s || n.contentDescription?.toString() == s || (0 until n.childCount).any { n.getChild(it)?.let { c -> named(c, s) } == true }
        fun toggle(id: Int) = node { it.isCheckable && it.isClickable && named(it, str(id)) } ?: error("«${str(id)}» is not announced as a switch"); assertFalse(toggle(R.string.bold).isChecked); assertTrue(toggle(R.string.bold).performAction(AccessibilityNodeInfo.ACTION_CLICK)); Thread.sleep(700); if (android.os.Build.VERSION.SDK_INT >= 34) Kit.ins.uiAutomation.clearCache(); assertTrue("bold is on but not announced", toggle(R.string.bold).isChecked); saved(); assertTrue(block(id, 0).runs.at(6).bold)
        for (panel in listOf(R.string.font, R.string.colour, R.string.para)) { Kit.tapText(str(panel)); Thread.sleep(500); if (android.os.Build.VERSION.SDK_INT >= 34) Kit.ins.uiAutomation.clearCache(); val mute = ArrayList<String>(); fun words(n: AccessibilityNodeInfo): String = listOfNotNull(n.text, n.contentDescription).joinToString("") + (0 until n.childCount).joinToString("") { n.getChild(it)?.let(::words) ?: "" }; fun look(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.isClickable && n.className != "android.widget.EditText" && n.isVisibleToUser && words(n).isBlank()) mute += "${n.className}"; for (i in 0 until n.childCount) look(n.getChild(i)) }; look(Kit.ins.uiAutomation.rootInActiveWindow); assertTrue("buttons without a name in ${str(panel)}: $mute", mute.isEmpty()) }
    }
    @Test fun n_oldDocumentsOpenAsTheyWere() {
        val id = open("قديم", listOf("نص من النسخة الأولى", "", "سطر")); val e = Kit.engine(); assertTrue(ui { e.runsOf(0, e.text.length).plain && e.stylesOf(0, e.text.length).all { it.plain } }); assertEquals("نص من النسخة الأولى\n\nسطر", Kit.text(id)); io { Kit.repo.raw("UPDATE block SET style = '{oops', spans = '[[1,2' WHERE docId = $id") }; Kit.leave(); Kit.tapText("قديم"); assertEquals("damaged formatting stopped the document", "نص من النسخة الأولى\n\nسطر", Kit.editor.text)
        assertEquals("قديم.txt", io { Kit.repo.exportText(id, "x") }!!.name); assertTrue(File(app.cacheDir, "share").exists())
    }
}
