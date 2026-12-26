package ly.emad.matn

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.model.Face
import ly.emad.matn.ui.ThemeChoice
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** الخطوط كما يستعملها صاحب الهاتف: اللوحة، والقائمة، والبحث والمفضلة، وملف من الهاتف، وملف تالف، وخط حُذف. */
@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FontFlowTest {
    @get:org.junit.Rule val watch = Watch()
    private val own = OwnFontFiles.of(Kit.app); private var chosen: File? = null; private var asked = 0
    private val outside = object : Instrumentation.ActivityMonitor() { override fun onStartActivity(i: Intent): Instrumentation.ActivityResult? { if (i.action != Intent.ACTION_OPEN_DOCUMENT) return null; asked++; val f = chosen ?: return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null); return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(f))) } }
    @Before fun fresh() { Kit.repo.faults.clear(); Kit.clean(); io { own.clear() }; forget(); Kit.ins.addMonitor(outside) }
    @After fun after() { Kit.ins.removeMonitor(outside); Kit.stop(); io { own.clear(); Kit.repo.eraseAll() }; forget() }
    private fun forget() = ui { for (f in Kit.prefs.stars.value) Kit.prefs.star(f, false) }
    private fun open(title: String, body: List<String>): Long { val id = io { Kit.make(title, body) }; Kit.start(); Kit.tapText(title); Kit.openEditor(); Thread.sleep(500); return id }
    private fun pick(a: Int, b: Int = a) { val c = Kit.ime(); ui { c.finishComposingText(); c.setSelection(a, b) }; Thread.sleep(350) }
    private fun fmt(id: Long, at: Int) = io { Kit.repo.load(id)!!.blocks[0].runs.at(at) }
    private fun saved() { Thread.sleep(500); Kit.waitSaved() }
    private fun panel() { Kit.tapText(str(R.string.font)); Kit.need(By.text(str(R.string.font_arabic))); Thread.sleep(400) }
    /** زر «كل الخطوط» في صف العربي (0) أو الإنجليزي (1). */
    private fun all(row: Int) { val l = Kit.dev.findObjects(By.text(str(R.string.fonts_all))).sortedBy { it.visibleBounds.top }; assertEquals("two rows", 2, l.size); val p = l[row].visibleCenter; Kit.dev.click(p.x, p.y); Kit.need(By.text(str(R.string.fonts))); Thread.sleep(900) }
    /** اللسان أسفل الشاشة، لا عنوان الباب في القائمة. */
    private fun mine() { Kit.need(By.text(str(R.string.fonts_own))); Thread.sleep(300); val c = Kit.dev.findObjects(By.text(str(R.string.fonts_own))).maxBy { it.visibleBounds.bottom }.visibleCenter; Kit.dev.click(c.x, c.y); Thread.sleep(400) }
    private fun find(t: String) { repeat(20) { try { Kit.need(By.pkg(Kit.app.packageName).clazz("android.widget.EditText")).let { b -> val l = Kit.dev.findObjects(By.pkg(Kit.app.packageName).clazz("android.widget.EditText")); (l.maxByOrNull { it.visibleBounds.bottom } ?: b).text = t }; Thread.sleep(700); return } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(200) } } }
    private fun file(asset: String, name: String) = File(Kit.app.cacheDir, name).also { f -> Kit.app.assets.open(asset).use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun a_aFontForArabicAndAnotherForEnglish() {
        val id = open("خطان", listOf("تقرير report 2026 يوم")); pick(0, 21); panel(); Kit.shot("p_font_panel"); all(0); Kit.shot("p_fonts_arabic"); assertTrue(Kit.dev.hasObject(By.textContains("49")) && Kit.dev.hasObject(By.textContains("63")))
        find("مسيري"); Kit.shot("p_fonts_search"); Kit.tapText("المسيري"); assertTrue("the list stayed open", Kit.gone(By.desc(str(R.string.fonts_find)))); saved(); assertEquals("el-messiri", fmt(id, 0).face!!.code); assertNull(fmt(id, 9).latin); assertTrue("the panel does not name it", Kit.hasText("المسيري"))
        all(1); find("calibri"); Kit.tapText("Carlito"); saved(); assertEquals("carlito", fmt(id, 9).latin!!.code); assertEquals("the Arabic font changed too", "el-messiri", fmt(id, 9).face!!.code); Kit.shot("p_font_two")
        // «تلقائي» يرجع الإنجليزي إلى الخط العربي، والتراجع يعيده
        Kit.tapText(str(R.string.font_auto)); saved(); assertNull(fmt(id, 9).latin); Kit.tapText(str(R.string.undo)); saved(); assertEquals("carlito", fmt(id, 9).latin!!.code)
        Kit.leave(); Kit.tapText("خطان"); Kit.openEditor(); assertEquals("lost after closing", "carlito", ui { Kit.engine().runsOf(8, 9).at(0).latin!!.code })
    }
    @Test fun b_favouritesComeFirstAndSearchFindsNothing() {
        open("مفضلة", listOf("كلمة")); pick(0, 4); panel(); all(0); find("قاهري"); Kit.tapDesc(str(R.string.font_star) + ": قاهري"); find(""); assertTrue(Kit.hasText(str(R.string.tab_fav))); assertTrue("not on top", Kit.need(By.text("قاهري")).visibleCenter.y < Kit.need(By.text("أميري")).visibleCenter.y); Kit.shot("p_fonts_star")
        Kit.tapDesc(str(R.string.font_unstar) + ": قاهري"); assertTrue(Kit.gone(By.text(str(R.string.tab_fav)))); find("خط غير موجود"); assertTrue(Kit.hasText(str(R.string.fonts_none))); Kit.shot("p_fonts_none"); Kit.back(); if (!Kit.gone(By.text(str(R.string.fonts_none)), 3000)) Kit.back(); assertTrue(Kit.gone(By.text(str(R.string.fonts_none)))); assertTrue("back left the list", Kit.dev.hasObject(By.desc(str(R.string.fonts_find)))); assertTrue(Kit.hasText("أميري"))
        mine(); assertTrue(Kit.hasText(str(R.string.fonts_own_empty))); Kit.shot("p_fonts_own_empty"); Kit.back(); assertTrue("back did not return to the document", Kit.gone(By.text(str(R.string.fonts_own_empty)))); assertNotNull(Kit.editor)
    }
    @Test fun c_aFileFromThePhoneThenDeletedThenBack() {
        chosen = file("fonts/lalezar.ttf", "خط العناوين.ttf"); val id = open("من هاتفي", listOf("عنوان كبير Title")); pick(0, 16); panel(); all(0); Kit.tapText(str(R.string.font_file)); Kit.need(By.text(str(R.string.font_add_title))); Thread.sleep(900); Kit.shot("p_font_add"); assertEquals(0, own.here.size); Kit.tapText(str(R.string.font_add)); assertTrue(Kit.gone(By.text(str(R.string.font_add_title)))); saved(); val f = fmt(id, 0).face!!; assertTrue(f.own); Thread.sleep(900); Kit.shot("p_font_added"); assertTrue("the panel does not name it", Kit.hasText("Lalezar"))
        all(0); mine(); assertTrue(Kit.hasText("Lalezar")); Kit.shot("p_fonts_own"); Kit.tapDesc(str(R.string.font_drop) + ": Lalezar"); Kit.need(By.text(str(R.string.font_drop_title, "Lalezar"))); Thread.sleep(900); assertTrue("it does not say one document uses it", Kit.hasText(Kit.app.let { Prefs.localized(it) }.resources.getQuantityString(R.plurals.font_drop_used, 1, "1").take(20))); Kit.shot("p_font_drop")
        val b = Kit.dev.findObjects(By.text(str(R.string.font_drop))); val p = b.maxBy { it.visibleBounds.bottom }.visibleCenter; Kit.dev.click(p.x, p.y); assertTrue(Kit.hasText(str(R.string.fonts_own_empty))); Kit.back(); Kit.back(); assertTrue("no notice", Kit.hasText(str(R.string.font_lost, "Lalezar"))); Kit.shot("p_font_lost"); assertEquals("the name was lost", f, fmt(id, 0).face)
        Kit.tapText(str(R.string.font_lost_add)); Kit.need(By.text(str(R.string.font_add_title))); Thread.sleep(900); Kit.tapText(str(R.string.font_add)); assertTrue(Kit.gone(By.text(str(R.string.font_lost, "Lalezar")))); assertNotNull(own.file(f)); Kit.shot("p_font_back"); assertTrue(asked >= 2)
    }
    @Test fun d_filesItRefuses() {
        open("تالف", listOf("كلمة")); pick(0, 4); panel(); all(0); Kit.tapText(str(R.string.font_file)); Thread.sleep(600); assertTrue("closing the picker did something", Kit.dev.findObject(By.text(str(R.string.font_not_added))) == null)
        val ok = file("fonts/lato.ttf", "كامل.ttf").readBytes(); chosen = File(Kit.app.cacheDir, "تصميم.ttf").also { it.writeBytes(ok.copyOf(ok.size / 3)) }; Kit.tapText(str(R.string.font_file)); assertTrue(Kit.hasText(str(R.string.font_bad_damaged))); Thread.sleep(700); Kit.shot("p_font_bad")
        chosen = File(Kit.app.cacheDir, "صورة.png").also { it.writeBytes(ByteArray(3000) { 7 }) }; Kit.tapText(str(R.string.font_other)); assertTrue(Kit.hasText(str(R.string.font_bad_type))); Kit.tapText(str(R.string.font_close)); assertTrue(own.here.isEmpty())
        // خط إنجليزي فقط: يطبَّق على الإنجليزي ولا يلمس العربي
        chosen = File(Kit.app.cacheDir, "كامل.ttf"); Kit.tapText(str(R.string.font_file)); assertTrue(Kit.hasText(str(R.string.font_ok_latin))); Thread.sleep(600); Kit.tapText(str(R.string.font_add)); saved(); assertTrue(Kit.hasText("Lato")); val x = fmt(Kit.docs().single().id, 0); assertNull(x.face); assertTrue(x.latin!!.own)
        all(1); Kit.tapText(str(R.string.font_file)); assertTrue(Kit.hasText(str(R.string.font_bad_same, "Lato")))
    }
    @Test fun e_darkEnglishAndTurned() {
        Kit.clean(Language.ENGLISH, ThemeChoice.DARK); open("Fonts", listOf("Meeting notes يوم الأحد")); pick(0, 13); panel(); Kit.shot("p_font_panel_en"); all(1); Kit.shot("p_fonts_en_dark"); Kit.tapText("Tinos"); saved(); assertEquals("tinos", fmt(Kit.docs().single().id, 0).latin!!.code)
        all(0); try { Kit.dev.setOrientationLeft(); Thread.sleep(2500); assertTrue("the list closed when turned", Kit.dev.hasObject(By.desc(str(R.string.fonts_find)))); Kit.shot("p_fonts_land") } finally { Kit.dev.setOrientationNatural(); Thread.sleep(2000) }; Kit.back(); assertNotNull(Kit.editor)
        assertTrue(Kit.repo.faults.isEmpty())
    }
}
