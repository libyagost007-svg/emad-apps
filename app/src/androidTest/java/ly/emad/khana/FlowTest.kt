package ly.emad.khana

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.min

/** المستخدم نفسه: يفتح نموذج، يلمس الرقم، يغيّره، يحفظ، يشوف الأصل والجديد، يحفظ PDF. مع صور لكل شاشة. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val shots by lazy { File(c.getExternalFilesDir(null), "shots").apply { mkdirs() } }

    private fun shot(n: String) {
        rule.waitForIdle(); Thread.sleep(600)
        val b: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(shots, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitText(t: String, ms: Long = 20000) = rule.waitUntil(ms) { rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitDesc(t: String, ms: Long = 20000) = rule.waitUntil(ms) { rule.onAllNodesWithContentDescription(t, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** نستنوا، ولو ما صارش: صورة ومكان كل خيط في التطبيق (باش نعرفوا وين علق). */
    private fun waitOrDump(name: String, ms: Long, cond: () -> Unit) {
        val t0 = System.currentTimeMillis()
        val r = runCatching { cond() }
        File(shots, "timing.txt").appendText("$name: ${System.currentTimeMillis() - t0} ms ${if (r.isSuccess) "تمام" else "علق"}\n")
        if (r.isFailure) {
            runCatching { shot("hang_$name") }
            File(shots, "threads_$name.txt").writeText(Thread.getAllStackTraces().entries.joinToString("\n\n") { (th, st) -> "${th.name} ${th.state}\n" + st.take(40).joinToString("\n") { "  at $it" } })
            throw r.exceptionOrNull()!!
        }
    }

    private fun template(name: String, asset: String): Template {
        Store.tpl(Store.templates.firstOrNull { it.name == name }?.id ?: "")?.let { return it }
        val f = File(c.cacheDir, "f_$asset"); InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { i -> f.outputStream().use { i.copyTo(it) } }
        return runBlocking { Store.import(c, Uri.fromFile(f), name) }
    }

    @Test fun a_flow() {
        shot("01_home_first")
        val t = template("طلب مستلزمات", "form_naskh.png")
        rule.runOnIdle { Nav.home() }
        waitDesc("تعديل طلب مستلزمات"); shot("02_home")
        rule.onNodeWithContentDescription("نموذج جديد").performClick(); waitText("اختر المصدر"); shot("03_sources")
        rule.onAllNodesWithContentDescription("تصوير بالكاميرا").onFirst().assertExists()
        rule.runOnIdle { Pick.open = false }
        rule.onNodeWithContentDescription("تعديل طلب مستلزمات").performClick()
        waitDesc("صفحة النموذج"); Thread.sleep(1500); shot("04_editor")
        // نلمسوا الرقم 7 على الصفحة
        val seven = t.items.filter { norm(it.text) == "7" }.minByOrNull { it.box.top } ?: t.items.first { it.text.contains("7") }
        val node = rule.onNodeWithContentDescription("صفحة النموذج")
        val sz = node.fetchSemanticsNode().size; val info = t.pages[0]
        val fit = min(sz.width.toFloat() / info.w, sz.height.toFloat() / info.h)
        val ox = (sz.width - info.w * fit) / 2f; val oy = (sz.height - info.h * fit) / 2f
        node.performTouchInput { click(Offset(ox + seven.box.cx() * fit, oy + seven.box.cy() * fit)) }
        waitText("الحالي"); shot("05_sheet")
        rule.onNodeWithText("النص الجديد").performTextReplacement("8")
        shot("06_sheet_typed")
        rule.onNodeWithContentDescription("تطبيق").performClick()
        Thread.sleep(1500); shot("07_editor_after")
        // وضع «كنص»: نغيّروا القسم
        rule.onNodeWithContentDescription("كنص").performClick(); waitText("كل نصوص النموذج"); shot("08_list")
        val dep = t.items.first { norm(it.text).contains(norm("الخزينة")) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasSetTextAction() and hasText(dep.text)); Thread.sleep(500)
        rule.onAllNodes(hasSetTextAction() and hasText(dep.text)).onFirst().performTextReplacement("المحاسبة")
        shot("09_list_edited")
        // نسكّروا الكيبورد ونستنوا الشاشة تهدى قبل ما نضغطوا احفظ
        androidx.test.espresso.Espresso.closeSoftKeyboard(); rule.waitForIdle(); Thread.sleep(1000)
        rule.onNodeWithContentDescription("حفظ نسخة جديدة").performClick()
        // لو الضغطة ضاعت نصوّروا الشاشة (دليل) ونعاودوا مرة
        waitOrDump("save", 40000) { waitDesc("الصفحة الجديدة", 40000) }
        shot("10_result")
        rule.onNodeWithContentDescription("الأصل").performClick(); Thread.sleep(800); shot("11_result_original")
        rule.onNodeWithContentDescription("حفظ PDF").performClick(); waitText("حُفظ PDF"); shot("12_saved_pdf")
        rule.runOnIdle { Nav.home(1) }; waitText("المخرجات"); shot("13_outputs")
        // التفريغ
        rule.runOnIdle { Nav.home(); Nav.go(Scr.Edit(t.id, blank = true)) }
        waitText("تفريغ النموذج"); Thread.sleep(2000); shot("14_blank")
        // العدّاد فوق، و«مسح الكل» يسأل قبل ما يمسح
        waitDesc("عدّاد التفريغ")
        rule.onNodeWithContentDescription("مسح الكل").performClick(); Thread.sleep(500)
        rule.onNodeWithContentDescription("تفريغ ·", substring = true).performClick()
        waitText("مسح كل النصوص؟"); shot("14b_confirm_all")
        rule.onNodeWithContentDescription("لا، سأختار", substring = true).performClick(); Thread.sleep(800)
        rule.onNodeWithContentDescription("إعادة الضبط").performClick(); Thread.sleep(500)
        // نلمسوا الرقم 7 على الصفحة: يولّي يقعد
        fun counter() = rule.onAllNodesWithContentDescription("عدّاد التفريغ", substring = true).fetchSemanticsNodes().first().config.let { c -> if (c.contains(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)) c[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString() else "" }
        val before = counter()
        val pg = rule.onNodeWithContentDescription("صفحة النموذج"); val psz = pg.fetchSemanticsNode().size; val pinfo = t.pages[0]
        val pf = min(psz.width.toFloat() / pinfo.w, psz.height.toFloat() / pinfo.h)
        val pox = (psz.width - pinfo.w * pf) / 2f; val poy = (psz.height - pinfo.h * pf) / 2f
        pg.performTouchInput { click(Offset(pox + seven.box.cx() * pf, poy + seven.box.cy() * pf)) }
        runCatching { rule.waitUntil(4000) { counter() != before } }
        Thread.sleep(1500); shot("14c_kept_seven")
        val after = counter()
        File(shots, "blank_counter.txt").writeText("قبل: $before\nبعد: $after\n")
        org.junit.Assert.assertTrue("العدّاد ما تبدّلش: $before → $after", before != after && after.contains("تبقى"))
        rule.onNodeWithContentDescription("تفريغ ·", substring = true).performClick()
        waitOrDump("blank", 60000) { waitText("(فارغ)", 60000) }; Thread.sleep(1500); shot("15_blank_saved")
        // خانة جديدة
        rule.runOnIdle { Nav.home(); Nav.go(Scr.Edit(t.id)) }
        // يتفكّر آخر طريقة عرض («كنص»)، نرجعوا للعرض على النموذج
        waitDesc("على النموذج"); rule.onNodeWithContentDescription("على النموذج").performClick()
        waitDesc("صفحة النموذج"); Thread.sleep(1000)
        rule.onNodeWithContentDescription("إضافة نص في خانة فارغة").performClick()
        val notes = t.items.first { it.text.startsWith("ملاحظات") }
        val n2 = rule.onNodeWithContentDescription("صفحة النموذج")
        n2.performTouchInput { click(Offset(ox + (notes.box.left - notes.box.height() * 2.5f) * fit, oy + notes.box.bottom * fit)) }
        waitText("خانة جديدة"); rule.onNodeWithText("اكتب النص المطلوب هنا").performTextInput("مستعجل"); shot("16_add_field")
        rule.onNodeWithContentDescription("تطبيق").performClick(); Thread.sleep(1500); shot("17_added")
        // ملف Word
        val w = template("إجازة وورد", "form.docx")
        rule.runOnIdle { Nav.home(); Nav.go(Scr.Edit(w.id)) }
        waitText("كل نصوص النموذج"); shot("18_word_list")
        rule.onAllNodes(hasSetTextAction() and hasText("الكمية: 7")).onFirst().performTextReplacement("الكمية: 8")
        rule.onNodeWithContentDescription("حفظ نسخة جديدة").performClick(); waitText("ملف Word جاهز", 20000); shot("19_word_result")
        // PDF متعدد ومحاكاة رجوع
        rule.runOnIdle { Nav.home() }; waitText("نماذجي"); shot("20_home_end")
    }

    /** حدد كلمة ← اكتب الجديد ← الأصل والمخرج مباشر ← طبّق ← احفظ. */
    @Test fun c_swapFlow() {
        val t = template("طلب مستلزمات", "form_naskh.png")
        rule.runOnIdle { Nav.home(); Nav.go(Scr.Edit(t.id)) }
        runCatching { waitDesc("على النموذج", 8000); rule.onNodeWithContentDescription("على النموذج").performClick() }
        waitDesc("صفحة النموذج"); Thread.sleep(1200)
        rule.onNodeWithContentDescription("تحديد كلمات واستبدالها").performClick(); waitText("المس الكلمات التي تريد استبدالها"); Thread.sleep(600)
        val dep = t.items.first { norm(it.text).contains(norm("الخزينة")) }
        val node = rule.onNodeWithContentDescription("صفحة النموذج")
        val sz = node.fetchSemanticsNode().size; val info = t.pages[0]
        val fit = min(sz.width.toFloat() / info.w, sz.height.toFloat() / info.h)
        val ox = (sz.width - info.w * fit) / 2f; val oy = (sz.height - info.h * fit) / 2f
        node.performTouchInput { click(Offset(ox + dep.box.cx() * fit, oy + dep.box.cy() * fit)) }
        waitDesc("عدد الكلمات المحددة: 1", 8000); shot("21_picked")
        rule.onNodeWithContentDescription("كتابة البديل", substring = true).performClick()
        waitDesc("النتيجة المباشرة"); rule.onNodeWithText("النص البديل").performTextReplacement("المحاسبة")
        waitOrDump("live", 10000) { waitDesc("النتيجة المباشرة: المحاسبة", 10000) }
        Thread.sleep(800); shot("22_live")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); rule.waitForIdle(); Thread.sleep(600)
        // جيمناي من غير مفتاح: تطلع ورقة المفتاح، والمعاينة تقعد بكتابة خانة
        ApiKey.clear(rule.activity)
        rule.onNodeWithContentDescription("ضبط بجيمناي · مجانًا").performClick(); waitText("الصق المفتاح هنا"); Thread.sleep(600); shot("22b_key_sheet")
        androidx.test.espresso.Espresso.pressBack(); Thread.sleep(800)
        rule.onNodeWithContentDescription("رسم \$").performClick(); waitText("الصق المفتاح هنا"); androidx.test.espresso.Espresso.pressBack(); Thread.sleep(800)
        waitDesc("النتيجة المباشرة: المحاسبة")
        rule.onNodeWithContentDescription("تطبيق").performClick(); Thread.sleep(1500); shot("23_swapped")
        rule.onNodeWithContentDescription("حفظ نسخة جديدة").performClick()
        waitOrDump("swapsave", 40000) { waitDesc("الصفحة الجديدة", 40000) }; shot("24_swap_result")
    }

    /** نكرروا «عدّل كنص ← احفظ» 6 مرات: لو الحفظ علق، نكتبوا مكان كل خيط. */
    @Test fun b_saveLoop() {
        val t = template("طلب مستلزمات", "form_naskh.png")
        var cur = ""
        val log = StringBuilder()
        for (k in 1..6) {
            rule.runOnIdle { Nav.home(); Nav.go(Scr.Edit(t.id)) }
            waitDesc("كنص"); rule.onNodeWithContentDescription("كنص").performClick(); waitText("كل نصوص النموذج")
            val m = if (cur.isEmpty()) hasSetTextAction() and (hasText("الخزينة") or hasText("المحاسبة")) else hasSetTextAction() and hasText(cur)
            rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(m); Thread.sleep(300)
            val nw = "قسم $k"; rule.onAllNodes(m).onFirst().performTextReplacement(nw); cur = nw
            androidx.test.espresso.Espresso.closeSoftKeyboard(); rule.waitForIdle(); Thread.sleep(800)
            val t0 = System.currentTimeMillis()
            rule.onNodeWithContentDescription("حفظ نسخة جديدة").performClick()
            val ok = runCatching { waitDesc("الصفحة الجديدة", 20000) }.isSuccess
            log.append("مرة $k: ${if (ok) "تمام" else "علق"} ${System.currentTimeMillis() - t0} ms\n"); File(shots, "loop.txt").writeText(log.toString())
            if (!ok) {
                shot("loop_hang_$k")
                File(shots, "threads_$k.txt").writeText(Thread.getAllStackTraces().entries.joinToString("\n\n") { (th, st) -> "${th.name} ${th.state}\n" + st.take(40).joinToString("\n") { "  at $it" } })
                throw AssertionError("الحفظ علق في المرة $k")
            }
        }
    }
}
