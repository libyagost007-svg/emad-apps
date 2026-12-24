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

    // ===================== تحويل الملفات =====================

    private fun asset(path: String, name: String): Uri {
        val f = File(c.cacheDir, "t_in").apply { mkdirs() }.let { File(it, name) }
        InstrumentationRegistry.getInstrumentation().context.assets.open(path).use { i -> f.outputStream().use { i.copyTo(it) } }; return Uri.fromFile(f)
    }
    private fun desc(t: String) = rule.onNodeWithContentDescription(t)
    private fun convert(from: Kind, to: Kind, vararg u: Uri) {
        rule.runOnIdle { Nav.home(); Converter.run = null; Converter.from = from; Converter.to = to; Nav.go(Scr.Convert) }; waitDesc("تبديل الصيغتين")
        rule.runOnIdle { Converter.start(rule.activity, u.toList()) }
    }
    private fun done(name: String, ms: Long = 90000) { waitOrDump(name, ms) { rule.waitUntil(ms) { Converter.run?.let { !it.busy } == true } }; check(Converter.run?.error == null) { "$name: ${Converter.run?.error}" }; waitDesc("ملخص التحويل"); waitOrDump("${name}_view", 60000) { waitDesc("الصفحة الناتجة", 60000) } }
    private fun left() = listOf("convert", "share/convert").flatMap { File(c.cacheDir, it).listFiles()?.toList() ?: emptyList() }
    /** ما في مجلد «خانة»: الاسم والحجم. */
    private fun saved(u: Uri, name: String): List<Pair<String, Long>> = c.contentResolver.query(u, arrayOf("_display_name", "_size", "relative_path"), "_display_name LIKE ?", arrayOf("$name%"), null)!!.use { q -> buildList { while (q.moveToNext()) if (q.getString(2).contains("خانة")) add(q.getString(0) to q.getLong(1)) } }
    private val downloads get() = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
    private val pictures get() = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private fun size(f: File) = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { android.graphics.BitmapFactory.decodeFile(f.path, it) }.let { it.outWidth to it.outHeight }
    private fun keep(f: File) { f.copyTo(File(shots, f.name), true) }

    /** الشاشات كلها بلا جيمناي: الاختيار، وWord إلى PDF وصور، وPDF إلى صور، وصور إلى PDF، والحفظ والفتح. */
    @Test fun d_convertFiles() {
        rule.runOnIdle { Nav.home(); Converter.run = null; Converter.from = Kind.IMAGE; Converter.to = Kind.DOCX }
        desc("تحويل الملفات").performClick(); waitDesc("تبديل الصيغتين"); Thread.sleep(600); shot("30_convert")
        desc("إلى صورة").assertIsNotEnabled(); desc("إلى Word").assertIsEnabled()
        desc("من Word").performClick(); rule.runOnIdle { check(Converter.from == Kind.DOCX && Converter.to == Kind.IMAGE) }
        desc("إلى PDF").performClick(); desc("إلى Word").assertIsNotEnabled(); shot("31_convert_word")
        desc("تبديل الصيغتين").performClick(); rule.runOnIdle { check(Converter.from == Kind.PDF && Converter.to == Kind.DOCX) }

        convert(Kind.DOCX, Kind.PDF, asset("word/letter.docx", "خطاب تجريبي.docx")); done("word_pdf"); shot("32_word_pdf")
        val o = Converter.run!!.out!!; check(o.pages == 7 && o.files.single().name == "خطاب تجريبي.pdf"); keep(o.files[0])
        desc("الصفحة التالية").performClick(); waitDesc("الصفحة 2 من 7"); waitDesc("الصفحة الناتجة")
        // رجوع دون حفظ: يسأل أولًا
        androidx.test.espresso.Espresso.pressBack(); waitText("لم تحفظ الملف بعد"); Thread.sleep(500); shot("33_leave"); androidx.test.espresso.Espresso.pressBack(); Thread.sleep(600)
        desc("حفظ").performClick(); waitText("حُفظ PDF"); check(saved(downloads, "خطاب تجريبي").any { it.second > 1000 }) { "${saved(downloads, "خطاب")}" }
        // لا يوجد تطبيق يفتح الملف
        var asked: android.content.Intent? = null; Convert.open = { _, i -> asked = i; throw android.content.ActivityNotFoundException() }
        try { desc("فتح").performClick(); waitText("لا يوجد في هاتفك تطبيق يفتح هذا الملف"); check(asked?.type == "application/pdf" && asked?.data?.scheme == "content") } finally { Convert.open = { a, i -> a.startActivity(i) } }
        androidx.test.espresso.Espresso.pressBack(); waitDesc("تبديل الصيغتين"); rule.runOnIdle { check(Nav.top is Scr.Convert && Converter.run == null) }

        convert(Kind.DOCX, Kind.IMAGE, asset("word/landscape.docx", "صفحات عرضية.docx")); done("word_image"); shot("34_word_image")
        val w = Converter.run!!.out!!; check(w.files.size == 3); check(size(w.files[0]).let { it.first in 1640..1660 && it.second in 2330..2345 }) { "${size(w.files[0])}" }
        desc("JPG").performClick(); desc("حفظ").performClick(); waitText("في التنزيلات والاستوديو", 30000); shot("35_images_saved")
        check(saved(pictures, "صفحات عرضية").count { it.first.endsWith(".jpg") && it.second > 1000 } >= 3) { "${saved(pictures, "صفحات")}" }

        convert(Kind.PDF, Kind.IMAGE, asset("form_sans.pdf", "نموذج تجريبي.pdf")); done("pdf_image"); shot("36_pdf_image")
        check(size(Converter.run!!.out!!.files[0]).let { it.first in 2575..2590 && it.second in 3645..3660 }) { "${size(Converter.run!!.out!!.files[0])}" } // صفحته 930×1315 نقطة

        // أكثر من صورة: لمس الأولى ينقلها إلى الآخر، ثم يبدأ التحويل بالترتيب الجديد
        val a = asset("form_photo.jpg", "صفحة ثانية.jpg"); val b = asset("form_naskh.png", "صفحة أولى.png")
        rule.runOnIdle { Nav.home(); Converter.run = null; Converter.from = Kind.IMAGE; Converter.to = Kind.PDF; Nav.go(Scr.Convert); Converter.chosen = listOf(a, b, a.buildUpon().query("x").build()) }
        waitText("ترتيب الصفحات"); Thread.sleep(600); desc("حذف الصفحة 3").performClick(); desc("الصفحة 1").performClick(); rule.runOnIdle { check(Converter.chosen == listOf(b, a)) }; shot("37a_order")
        desc("بدء التحويل · صفحتان").performClick(); done("image_pdf"); rule.runOnIdle { check(Converter.run!!.name == "صفحة أولى") }; shot("37_image_pdf")
        val p = Converter.run!!.out!!; check(p.pages == 2 && p.originals.size == 2); keep(p.files[0])
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(p.files[0], android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> check(r.pageCount == 2); r.openPage(0).use { check(it.width in 594..596 && it.height in 840..843) { "${it.width}x${it.height}" } } }
        desc("الأصل").performClick(); waitDesc("الصفحة الأصلية"); shot("38_image_pdf_original")
        rule.runOnIdle { Converter.close() }; waitDesc("تبديل الصيغتين"); rule.runOnIdle { Nav.home() }
    }

    private fun fakeWord(ask: Boolean, answers: MutableList<Boolean>, notes: Boolean) {
        Convert.toWord = { app, u, k, n, _, askAi, step ->
            check(u.all { it.scheme == "file" } && k != Kind.DOCX && n.isNotBlank())
            step(ToWord.Stage.READ, 1, 3); kotlinx.coroutines.delay(1500)
            if (ask) { val b = android.graphics.BitmapFactory.decodeFile(File(u[0].path!!).path); answers += askAi(ToWord.Ask(listOf(1, 3), 3, "الصورة مهتزّة والكلمات صغيرة", b)); b.recycle() }
            step(ToWord.Stage.WRITE, 2, 3); kotlinx.coroutines.delay(500)
            val f = File(app.cacheDir, "fake.docx"); InstrumentationRegistry.getInstrumentation().context.assets.open("form.docx").use { i -> f.outputStream().use { i.copyTo(it) } }
            ToWord.Done(f, 1, if (notes) 4 else 0, if (notes) 1 else 0, if (answers.lastOrNull() == true) 2 else 0, null, if (notes) listOf("Simplified Arabic" to "Noto Naskh Arabic", "Traditional Arabic" to "Amiri") else emptyList(), u.map { File(it.path!!) })
        }
    }
    private fun realWord() { Convert.toWord = { a, u, k, n, p, q, s -> ToWord.convert(a, u, k, n, p, q, s) } }

    /** سؤال جيمناي بالجوابين، ومن غير مفتاح، ونتيجة Word بالملاحظات. المحوّل نفسه مستبدل. */
    @Test fun e_convertAsk() {
        val pic = asset("form_photo.jpg", "طلب مستلزمات.jpg"); val answers = ArrayList<Boolean>()
        try {
            ApiKey.clear(c); fakeWord(true, answers, true)
            convert(Kind.IMAGE, Kind.DOCX, pic); waitText("تجري قراءة النص والتنسيق"); shot("40_progress")
            waitText("المتابعة على الهاتف"); Thread.sleep(600); shot("41_ask_no_key")
            desc("إدخال مفتاح جيمناي").performClick(); waitText("الصق المفتاح هنا"); Thread.sleep(600); shot("42_key"); androidx.test.espresso.Espresso.pressBack(); Thread.sleep(800)
            // الرجوع أثناء السؤال يسأل عن الإيقاف، ولا يختار عنه
            androidx.test.espresso.Espresso.pressBack(); waitText("إيقاف التحويل؟"); Thread.sleep(500); shot("43_stop"); desc("متابعة التحويل").performClick(); Thread.sleep(800)
            desc("المتابعة على الهاتف").performClick(); done("ask_no"); check(answers == listOf(false)); Thread.sleep(500); shot("44_word_result")
            desc("ملخص التحويل").performClick(); waitText("واستُبدل بـ «Amiri»"); Thread.sleep(500); shot("45_facts"); androidx.test.espresso.Espresso.pressBack(); Thread.sleep(600)
            desc("الأصل").performClick(); waitDesc("الصفحة الأصلية"); shot("46_word_original")
            ApiKey.save(c, "test-only-not-a-real-key-0000")
            convert(Kind.IMAGE, Kind.DOCX, pic); waitText("إرسال إلى جيمناي"); Thread.sleep(600); shot("47_ask_key"); desc("إرسال إلى جيمناي").performClick()
            done("ask_yes"); check(answers == listOf(false, true)); check(Converter.run!!.out!!.aiPages == 2)
        } finally { ApiKey.clear(c); realWord() }
        rule.runOnIdle { Converter.close(); Nav.home() }
    }

    private fun fails(name: String, text: String, from: Kind, to: Kind, u: Uri) {
        convert(from, to, u); waitOrDump("fail_$name", 30000) { waitText(text, 30000) }; waitText("تعذّر التحويل"); shot("5_$name")
        desc("اختيار ملف آخر").performClick(); waitDesc("تبديل الصيغتين"); rule.runOnIdle { check(Nav.top is Scr.Convert && Converter.run == null) }
    }

    /** الأخطاء، وكلمة المرور، والإلغاء الفعلي، وإعادة إنشاء الشاشة. */
    @Test fun f_convertErrors() {
        fails("old_doc", "ملف Word قديم (doc)", Kind.DOCX, Kind.PDF, asset("word/old.doc", "قديم.doc"))
        fails("damaged", "تالف", Kind.DOCX, Kind.PDF, asset("word/damaged.docx", "تالف.docx"))
        fails("wrong_type", "والمطلوب PDF", Kind.PDF, Kind.IMAGE, asset("form_naskh.png", "صورة.pdf"))
        fails("not_image", "والمطلوب صورة", Kind.IMAGE, Kind.PDF, asset("form_sans.pdf", "ملف.jpg"))
        try { Convert.free = { 1000L }; fails("space", "لا تكفي", Kind.IMAGE, Kind.PDF, asset("form_naskh.png", "صورة.png")) } finally { Convert.free = { it.usableSpace } }
        try { Convert.toWord = { _, _, _, _, _, _, _ -> throw OutOfMemoryError("test") }; fails("memory", "أكبر من ذاكرة الهاتف", Kind.IMAGE, Kind.DOCX, asset("form_naskh.png", "صورة.png")) } finally { realWord() }
        rule.runOnIdle { Converter.start(rule.activity, emptyList()); check(Converter.run == null && Nav.top is Scr.Convert) }

        // كلمة المرور: الفتح نفسه من أندرويد 15، وقبله رسالة
        val locked = asset("pdf/userpw.pdf", "محمي.pdf")
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            convert(Kind.PDF, Kind.IMAGE, locked); waitText("الملف محمي بكلمة مرور"); Thread.sleep(500); shot("60_password")
            rule.onNode(hasSetTextAction()).performTextInput("0000"); shot("61_password_masked"); androidx.test.espresso.Espresso.closeSoftKeyboard(); Thread.sleep(500); desc("فتح الملف").performClick()
            waitText("كلمة المرور غير صحيحة"); Thread.sleep(500); shot("62_password_wrong")
            rule.onNode(hasSetTextAction()).performTextInput("1234"); androidx.test.espresso.Espresso.closeSoftKeyboard(); Thread.sleep(500); desc("فتح الملف").performClick(); done("password"); shot("63_password_ok")
            convert(Kind.PDF, Kind.IMAGE, locked); waitText("الملف محمي بكلمة مرور"); Thread.sleep(500)
            rule.onAllNodesWithContentDescription("إلغاء").onLast().performClick(); waitText("أُلغي التحويل"); waitDesc("تبديل الصيغتين"); rule.runOnIdle { check(Converter.run == null) }
        } else fails("password_old", "محمي بكلمة مرور", Kind.PDF, Kind.IMAGE, locked)

        // الإلغاء أثناء العمل يوقفه فعلًا ولا يترك ملفات، ثم يعمل تحويل جديد
        left().forEach { it.deleteRecursively() }
        val long = asset("word/long.docx", "مستند طويل.docx")
        convert(Kind.DOCX, Kind.PDF, long); val first = Converter.run!!
        rule.runOnIdle { Converter.start(rule.activity, listOf(long)); check(Converter.run === first && Nav.stack.count { it is Scr.Converting } == 1) } // ضغطة ثانية
        waitText("اكتمل "); shot("64_percent")
        desc("إلغاء").performClick(); waitDesc("تبديل الصيغتين"); rule.waitUntil(15000) { first.job!!.isCompleted }
        rule.waitUntil(5000) { left().isEmpty() }; check(first.out == null && first.error == null)
        // الخروج من الشاشة لا يضيع التحويل: بطاقة في الصفحة الأولى، ثم تعود الشاشة بعد إعادة إنشائها
        convert(Kind.DOCX, Kind.PDF, long); rule.runOnIdle { Nav.home() }; waitDesc("متابعة التحويل"); Thread.sleep(500); shot("65_home_card")
        desc("متابعة التحويل").performClick(); rule.activityRule.scenario.recreate(); done("recreate", 120000); shot("66_recreated")
        rule.activityRule.scenario.recreate(); waitDesc("ملخص التحويل"); rule.runOnIdle { Converter.close(); Nav.home() }
    }
}
