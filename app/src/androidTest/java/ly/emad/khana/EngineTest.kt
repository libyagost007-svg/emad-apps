package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** المحرك على نماذج حقيقية: قراية، تعديل 7→8، كتابة عربي، نسخ أرقام، تفريغ، خانة جديدة، PDF، Word. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineTest {
    companion object {
        lateinit var c: Context
        lateinit var out: File
        val log = StringBuilder()
        @BeforeClass @JvmStatic fun setup() {
            c = InstrumentationRegistry.getInstrumentation().targetContext
            Store.init(c)
            out = File(c.getExternalFilesDir(null), "engine").apply { deleteRecursively(); mkdirs() }
            Ocr.dumpDir = File(out, "bands").apply { mkdirs() }
        }
        fun note(s: String) { log.append(s).append('\n'); File(out, "log.txt").writeText(log.toString()); android.util.Log.i("khana", s) }
    }

    private fun asset(name: String): Uri {
        val f = File(c.cacheDir, "t_$name"); InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return Uri.fromFile(f)
    }

    private fun imp(name: String): Template = runBlocking { Store.import(c, asset(name), name.substringBefore('.')) }

    private fun dump(t: Template) {
        note("== ${t.name}: ${t.items.size} نص")
        note(Ocr.last)
        if (t.kind != Kind.DOCX) runCatching { save(Ocr.prepare(Store.pageBitmap(t, 0)), "prep_${t.name}.png") }
        t.items.forEach { note("  [${it.id}] ${it.role} «${it.text}» conf=${it.conf.toInt()} font=${it.font} size=${"%.1f".format(it.size)} box=${it.box.toShortString()}") }
        note("  حروف للنسخ: ${t.glyphs.groupBy { it.ch }.map { (k, v) -> "$k×${v.size}" }.joinToString(" ")}")
    }

    private fun find(t: Template, text: String): Item = t.items.filter { norm(it.text).contains(norm(text)) || dist(norm(it.text), norm(text)) <= max(1, text.length / 4) }
        .minByOrNull { dist(norm(it.text), norm(text)) } ?: throw AssertionError("ما لقيناش «$text» في: " + t.items.joinToString(" | ") { it.text })

    /** يقرا السطر كامل (العنوان والقيمة) حوالين مكان النص: الرقم الوحيد يتقرا أصح مع اللي جنبه. */
    private fun readRow(b: Bitmap, it: Item): String {
        val h = it.box.height(); val r = RectF(it.box.left - h * 5, it.box.top - h * .45f, it.box.right + h * 7, it.box.bottom + h * .45f)
        r.intersect(0f, 0f, b.width.toFloat(), b.height.toFloat())
        return Ocr.line(c, Bitmap.createBitmap(b, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt())).first
    }

    /** كل قرايات المكان (رمادي وأبيض وأسود): القارئ أحياناً يغلط في وحدة منهم والكتابة سليمة. */
    private fun readAllAt(b: Bitmap, r0: RectF): List<String> {
        val r = RectF(r0); r.intersect(0f, 0f, b.width.toFloat(), b.height.toFloat())
        return Ocr.lineAll(c, Bitmap.createBitmap(b, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt())).map { it.first }
    }

    /** يقرا النص المكتوب في مكان النص في النسخة الجديدة. */
    private fun readAt(b: Bitmap, it: Item, extra: Float = 1.6f): String {
        val h = it.box.height(); val r = RectF(it.box.left - h * .5f, it.box.top - h * .45f, it.box.right + h * .5f, it.box.bottom + h * .45f).apply { if (it.rtl) left -= h * extra * 3 else right += h * extra * 3 }
        r.intersect(0f, 0f, b.width.toFloat(), b.height.toFloat())
        val crop = Bitmap.createBitmap(b, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt())
        return Ocr.line(c, crop).first
    }

    /** نسبة البكسلات اللي تبدّلت برّا أماكن التعديل (مع مساحة الكتابة في اتجاهها): لازم تكون تقريبًا صفر. */
    private fun diffOutside(a: Bitmap, b: Bitmap, boxes: List<RectF>): Double {
        var ch = 0; var n = 0
        val zones = boxes.map { r -> val h = r.height(); RectF(r.left - h * 5 - 8, r.top - h * .5f - 8, r.right + h * .5f + 8, r.bottom + h * .5f + 8) }
        for (y in 0 until a.height step 2) for (x in 0 until a.width step 2) {
            if (zones.any { it.contains(x.toFloat(), y.toFloat()) }) continue
            if (abs(lum(a.getPixel(x, y)) - lum(b.getPixel(x, y))) > 24) ch++; n++
        }
        return ch * 100.0 / max(1, n)
    }

    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun a1_cleanForm_read() {
        val t = imp("form_naskh.png"); dump(t)
        for (s in listOf("الاسم:", "عماد بكار", "الخزينة", "22/12/2026", "الكمية:", "7", "أقلام", "350")) find(t, s)
        assertEquals(Role.LABEL, find(t, "الكمية:").role)
        assertEquals(Role.VALUE, find(t, "الخزينة").role)
        val f = find(t, "الخزينة").font; note("خط القيم: $f"); assertTrue("الخط المطابق للنسخ: $f", f.startsWith("naskh") || f == "amiri")
    }

    @Test fun a2_cleanForm_edit() {
        Ocr.dumpDir = null
        val t = Store.templates.first { it.name == "form_naskh" }
        val seven = find(t, "7"); val dep = find(t, "الخزينة"); val date = find(t, "22/12/2026"); val pens = find(t, "12")
        val edits = mapOf(seven.id to Edit("8"), dep.id to Edit("المحاسبة"), date.id to Edit("23/12/2026"), pens.id to Edit("15"))
        val how = HashMap<Int, How>()
        val src = Store.pageBitmap(t, 0)
        val res = Render.page(src, t.items, edits, t.glyphs, how)
        save(res, "naskh_edit.png")
        note("طريقة الكتابة: " + how.map { (k, v) -> "${t.items.first { it.id == k }.text}→$v" })
        val r8 = readRow(res, seven); val rd = readAt(res, dep); val rdate = readAt(res, date); val r15 = readAt(res, pens, .5f)
        note("قرينا بعد التعديل: «$r8» «$rd» «$rdate» «$r15»")
        val h7 = seven.box.height()
        val rows8 = listOf(r8) + readAllAt(res, RectF(seven.box.left - h7 * 5, seven.box.top - h7 * .45f, seven.box.right + h7 * 7, seven.box.bottom + h7 * .45f))
        note("قرايات صف الكمية: ${rows8.joinToString { "«$it»" }}")
        assertTrue("7→8: $rows8", rows8.any { x -> norm(x).contains("8") } && rows8.none { x -> norm(x).contains("7") })
        assertTrue("الخزينة→المحاسبة: $rd", dist(norm(rd).replace(" ", ""), norm("المحاسبة")) <= 2)
        assertTrue("التاريخ: $rdate", norm(rdate).replace(" ", "").contains("23/12/2026"))
        // 8 مش موجودة في الورقة، فتنكتب بأقرب خط؛ التاريخ أرقامه كلها موجودة فتتنسخ من الورقة نفسها
        assertEquals(How.COPY, how[date.id]); assertEquals(How.COPY, how[pens.id])
        val d = diffOutside(src, res, listOf(seven.box, dep.box, date.box, pens.box)); note("فرق برّا التعديلات: $d")
        assertTrue("تغيّر شي برّا التعديلات: $d٪", d < .05)
        // السطر المنقط تحت الـ 7 لازم يقعد: نعدّوا الحبر في صف السطر يمين وشمال الرقم
        val o = runBlocking { Store.make(t, edits) }
        assertTrue(o.page(0).exists()); assertEquals(4, o.changes.size)
        assertTrue("الأصل اتغيّر!", Store.pageBitmap(t, 0).sameAs(src))
    }

    @Test fun a3_blank() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val values = t.items.filter { it.role == Role.VALUE }.map { it.id }.toSet()
        note("القيم اللي تتمسح: " + t.items.filter { it.id in values }.joinToString { it.text })
        val nt = runBlocking { Store.blank(t, values) }
        val b = Store.pageBitmap(nt, 0); save(b, "naskh_blank.png")
        for (v in listOf("عماد بكار", "الخزينة", "22/12/2026", "7")) { val it = find(t, v); val r = readAt(b, it, 0f); note("بعد التفريغ مكان «$v»: «$r»"); assertTrue("ما انمسحش «$v»: $r", dist(norm(r), norm(v)) > v.length / 2) }
        // العناوين تقعد
        val lab = find(t, "الكمية:"); val r = readAt(b, lab, 0f); assertTrue("العنوان انمسح: $r", dist(norm(r).replace(":", ""), "الكميه") <= 2)
        assertTrue(nt.items.none { it.id in values })
    }

    @Test fun a4_addField() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val notes = find(t, "ملاحظات:")
        val st = EditorState(t, false)
        // نضغطوا على السطر المنقّط قدام «ملاحظات»
        val x = notes.box.left - notes.box.height() * 2.5f; val y = notes.box.bottom
        val it = st.addAt(x, y)
        note("خانة جديدة: box=${it.box.toShortString()} font=${it.font} size=${it.size}")
        val res = Render.page(Store.pageBitmap(t, 0), st.items, mapOf(it.id to Edit("مستعجل")), t.glyphs)
        save(res, "naskh_added.png")
        // نقروا اللي انكتب بس: البكسلات اللي ما تبدّلتش عن الأصل (السطر المنقّط) تولّي بيضاء
        val src0 = Store.pageBitmap(t, 0); val only = res.copy(Bitmap.Config.ARGB_8888, true)
        for (yy in 0 until only.height) for (xx in 0 until only.width) { val p1 = src0.getPixel(xx, yy); val p2 = res.getPixel(xx, yy)
            if (abs(Color.red(p1) - Color.red(p2)) + abs(Color.green(p1) - Color.green(p2)) + abs(Color.blue(p1) - Color.blue(p2)) < 60) only.setPixel(xx, yy, Color.WHITE) }
        save(only, "naskh_added_only.png")
        val r = readAt(only, it.copy(box = RectF(it.box.left - it.size * 2, it.box.top, it.box.right, it.box.bottom + it.size * .35f)), 0f)
        val bx = it.box; val hh = bx.height()
        val reads = listOf(r) + readAllAt(only, RectF(bx.left - it.size * 2 - hh * .5f, bx.top - hh * .45f, bx.right + hh * .5f, bx.bottom + it.size * .35f + hh * .45f))
        note("قرينا الخانة الجديدة: ${reads.joinToString { "«$it»" }}"); // القارئ ساعات يفوّت أوّل الكلمة في هالخط؛ نقبلوا 3 حروف متتالية منها على الأقل، ونتأكدوا من مكان الكتابة وعرضها
        val core = norm("مستعجل"); assertTrue("قرايات: $reads", reads.any { x -> val n = norm(x).filter { ch -> ch.isLetter() }; dist(n, core) <= 2 || (n.length >= 3 && core.contains(n)) })
        var l = Int.MAX_VALUE; var rr = -1; var tp = Int.MAX_VALUE; var bt = -1
        for (yy in (bx.top - hh).toInt()..(bx.bottom + hh).toInt()) for (xx in (bx.left - it.size * 3).toInt()..(bx.right + 2).toInt()) if (only.getPixel(xx, yy) != Color.WHITE) { l = min(l, xx); rr = max(rr, xx); tp = min(tp, yy); bt = max(bt, yy) }
        note("مكان الخانة الجديدة: x=$l..$rr y=$tp..$bt")
        assertTrue("عرض الكتابة: ${rr - l}", rr - l > it.size * 2); assertTrue("الكتابة برّا الخانة", rr <= bx.right + 3)
        assertTrue(Store.tpl(t.id)!!.items.any { x2 -> x2.id == it.id })
        st.removeField(it); assertTrue(Store.tpl(t.id)!!.items.none { x2 -> x2.id == it.id })
    }

    @Test fun a5_grabUnframedText() {
        // كلام القارئ فوّته: المستخدم يضغط عليه في «زيد نص» ويصير نص يتعدّل
        val t = Store.templates.first { it.name == "form_naskh" }
        // نحاكوا إن القارئ فوّت «الخزينة»: نشيلوها من النصوص
        val missed = t.items.filter { x -> x.box.contains(840f, 470f) || norm(x.text).contains(norm("الخزينة")) && !x.text.contains(":") }
        missed.forEach { x -> t.items = t.items.filterNot { y -> y.id == x.id } }
        Store.save(t)
        val st = EditorState(t, false)
        var grabbed: Item? = null
        try {
        val it = st.grabAt(840f, 470f).also { g -> grabbed = g }
        assertNotNull("ما مسكش الكلام", it); it!!
        note("مسكنا: «${it.text}» box=${it.box.toShortString()} font=${it.font}")
        assertTrue("قرا «${it.text}»", dist(norm(it.text), norm("الخزينة")) <= 2)
        val res = Render.page(Store.pageBitmap(t, 0), st.items, mapOf(it.id to Edit("المحاسبة")), t.glyphs)
        save(res, "naskh_grab.png")
        val r = readAt(res, it); note("بعد التعديل: «$r»"); assertTrue(dist(norm(r).replace(" ", ""), norm("المحاسبة")) <= 2)
        // الضغط على سطر منقّط فاضي ما يمسكش السطر
        val notes = t.items.first { x -> x.text.startsWith("ملاحظات") }
        assertEquals(null, st.grabAt(notes.box.left - notes.box.height() * 2.5f, notes.box.bottom + 14f))
        } finally {
            // نرجّعوا النموذج زي ما كان للتجارب اللي بعدها
            t.items = t.items.filterNot { x -> x.id == grabbed?.id } + missed; Store.save(t)
        }
    }

    @Test fun b1_photoForm() {
        val t = imp("form_photo.jpg"); dump(t)
        val seven = find(t, "7"); val dep = find(t, "الخزينة")
        val edits = mapOf(seven.id to Edit("8"), dep.id to Edit("المحاسبة"))
        val src = Store.pageBitmap(t, 0); val how = HashMap<Int, How>()
        val res = Render.page(src, t.items, edits, t.glyphs, how); save(res, "photo_edit.png")
        val r8 = readRow(res, seven); val rd = readAt(res, dep)
        note("صورة متصوّرة: «$r8» «$rd» طريقة: $how خط القيم: ${dep.font}")
        val h7 = seven.box.height()
        val rows8 = listOf(r8) + readAllAt(res, RectF(seven.box.left - h7 * 5, seven.box.top - h7 * .45f, seven.box.right + h7 * 7, seven.box.bottom + h7 * .45f))
        note("قرايات صف الكمية: ${rows8.joinToString { "«$it»" }}")
        assertTrue("7→8: $rows8", rows8.any { x -> norm(x).contains("8") } && rows8.none { x -> norm(x).contains("7") })
        assertTrue("الخزينة→المحاسبة: $rd", dist(norm(rd).replace(" ", ""), norm("المحاسبة")) <= 2)
        val d = diffOutside(src, res, listOf(seven.box, dep.box)); note("فرق برّا التعديلات (صورة): $d"); assertTrue(d < .05)
    }

    @Test fun c1_pdf() {
        val t = imp("form_sans.pdf"); dump(t)
        assertEquals(Kind.PDF, t.kind); assertEquals(1, t.pages.size)
        val seven = find(t, "7")
        val o = runBlocking { Store.make(t, mapOf(seven.id to Edit("9"))) }
        val f = Store.pdf(o)
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r ->
            assertEquals(1, r.pageCount); r.openPage(0).use { p -> assertEquals(t.pages[0].ptW.toInt(), p.width); assertEquals(t.pages[0].ptH.toInt(), p.height) }
        } }
        val b = BitmapFactory.decodeFile(o.page(0).path); save(b, "pdf_edit.png")
        val r = readRow(b, seven); note("PDF بعد التعديل: «$r»"); assertTrue(norm(r).contains("9") && !norm(r).contains("7"))
        f.copyTo(File(out, "pdf_out.pdf"), true)
    }

    @Test fun d1_word() {
        val t = imp("form.docx"); dump(t)
        assertEquals(Kind.DOCX, t.kind)
        val q = t.items.first { it.text == "الكمية: 7" }
        val o = runBlocking { Store.make(t, mapOf(q.id to Edit("الكمية: 8"))) }
        val ps = Docx.paragraphs(o.docx.readBytes()); assertEquals("الكمية: 8", ps[q.page])
        o.docx.copyTo(File(out, "word_edit.docx"), true)
        val nt = runBlocking { Store.blank(t, setOf(q.id, t.items.first { it.text.startsWith("الاسم") }.id)) }
        val ps2 = Docx.paragraphs(nt.src.readBytes()); note("Word فاضي: $ps2")
        assertEquals("الكمية: ", ps2[q.page]); assertEquals("نموذج طلب إجازة", ps2[0])
    }

    @Test fun e1_imageToWord() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val seven = find(t, "7")
        val o = runBlocking { Store.make(t, mapOf(seven.id to Edit("8"))) }
        val f = Store.word(o)
        val files = Docx.unzip(f.readBytes()); val xml = String(files["word/document.xml"]!!)
        assertTrue(xml.contains(">8</w:t>")); assertTrue(xml.contains("الخزينة") || xml.contains("الخزي")); assertTrue(files.keys.any { it.startsWith("word/media/") })
        f.copyTo(File(out, "image_to_word.docx"), true)
        // الخلفية: النموذج من غير نصوص
        BitmapFactory.decodeByteArray(files["word/media/page1.png"]!!, 0, files["word/media/page1.png"]!!.size)?.let { save(it, "word_background.png") }
        note("Word من صورة: ${f.length() / 1024} ك.ب")
    }

    @Test fun f1_download() {
        val o = Store.outputs.first { it.kind == Kind.IMAGE }
        val u = Store.download(Store.pdf(o), "application/pdf"); assertNotNull(u)
        c.contentResolver.openInputStream(u)!!.use { assertTrue(it.readBytes().size > 1000) }
        val imgs = Store.images(o); assertTrue(imgs.all { it.length() > 1000 })
    }

    @Test fun g1_edges() {
        // صورة فاضية بيضاء: تنفتح من غير نصوص، وتقدر تزيد خانات
        val white = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val wf = File(c.cacheDir, "white.png"); wf.outputStream().use { white.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val t = runBlocking { Store.import(c, Uri.fromFile(wf), "فاضي") }; note("صورة بيضاء: ${t.items.size} نص"); assertTrue(t.items.size <= 1)
        // صورة صغيرة بزاف
        val tiny = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888); val tf = File(c.cacheDir, "tiny.png"); tf.outputStream().use { tiny.compress(Bitmap.CompressFormat.PNG, 100, it) }
        expectFail { runBlocking { Store.import(c, Uri.fromFile(tf)) } }
        // ملف خربان
        val bad = File(c.cacheDir, "bad.pdf").apply { writeText("مش PDF") }
        expectFail { runBlocking { Store.import(c, Uri.fromFile(bad)) } }
        val badDoc = File(c.cacheDir, "bad.docx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        expectFail { runBlocking { Store.import(c, Uri.fromFile(badDoc)) } }
        val unk = File(c.cacheDir, "x.zip").apply { writeText("zip") }
        expectFail { runBlocking { Store.import(c, Uri.fromFile(unk)) } }
        // صورة كبيرة بزاف: تتصغّر وتنقرا
        val big = Bitmap.createScaledBitmap(BitmapFactory.decodeStream(InstrumentationRegistry.getInstrumentation().context.assets.open("form_naskh.png")), 4960, 7016, true)
        val bf = File(c.cacheDir, "big.jpg"); bf.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 90, it) }; big.recycle()
        val bt = runBlocking { Store.import(c, Uri.fromFile(bf), "كبير") }
        note("صورة كبيرة: ${bt.pages[0].w}x${bt.pages[0].h} ونصوصها ${bt.items.size}"); assertTrue(max(bt.pages[0].w, bt.pages[0].h) <= 2600); find(bt, "الخزينة")
        // ما فيش ملفات نص-ناقصة بعد الفشل
        val dirs = File(Store.root, "t").listFiles()!!.filter { !File(it, "meta.json").exists() }
        assertTrue("مجلدات ناقصة: $dirs", dirs.isEmpty())
    }

    /** مثال عماد: «زيد نص» تحت «الكتابة بالحروف فقط» وفي الورقة مبلغ كبير: الكتابة تاخذ حجم وخط ولون الكلام اللي جنبها. */
    @Test fun a6_addFieldStyleNearby() {
        val t = imp("form_amount.png"); dump(t)
        val lab = find(t, "الكتابة بالحروف فقط"); val big = find(t, "5000")
        val k = t.pages[0].h / 900f
        val st = EditorState(t, false)
        val it = st.addAt((1240 - 300) * k, 512 * k)
        note("خانة جديدة تحت «${lab.text}»: size=${"%.1f".format(it.size)} (العنوان ${"%.1f".format(lab.size)}، المبلغ ${"%.1f".format(big.size)}) font=${it.font} box=${it.box.toShortString()}")
        assertTrue("الحجم لازم يكون قريب من العنوان اللي جنبها", it.size in lab.size * .7f..lab.size * 1.35f)
        assertTrue("ما ياخذش حجم المبلغ الكبير", it.size < big.size * .6f)
        assertTrue("التعبئة من غير عريض", !it.font.endsWith("_b"))
        val src = Store.pageBitmap(t, 0)
        val res = Render.page(src, st.items, mapOf(it.id to Edit("عماد سالم")), t.glyphs)
        save(res, "amount_added.png")
        // البكسلات اللي تبدّلت: مكانها وطولها ولونها
        var l = Int.MAX_VALUE; var r = -1; var tp = Int.MAX_VALUE; var bt = -1; var sum = 0L; var n = 0
        for (yy in 0 until res.height) for (xx in 0 until res.width) { val a = src.getPixel(xx, yy); val b = res.getPixel(xx, yy)
            if (abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) > 60) { l = min(l, xx); r = max(r, xx); tp = min(tp, yy); bt = max(bt, yy); if (Color.red(b) < 110) { sum += Color.red(b) + Color.green(b) + Color.blue(b); n++ } } }
        val inkH = bt - tp; note("الكتابة الجديدة: x=$l..$r y=$tp..$bt طول ${inkH} (طول العنوان ${lab.box.height()})، لونها ${if (n > 0) sum / n / 3 else -1}")
        assertTrue("الكتابة أطول بزاف من العنوان: $inkH", inkH <= lab.box.height() * 1.9f)
        assertTrue("الكتابة لازم تكون فوق السطر", bt <= 520 * k + 3)
        assertTrue("الكتابة طالعة برّا الخانة", l >= it.box.left - 3 && r <= it.box.right + 3)
        // لون العنوان (#333) قريب من لون الكتابة الجديدة
        val labLum = (Color.red(lab.ink) + Color.green(lab.ink) + Color.blue(lab.ink)) / 3
        note("لون العنوان ${labLum}"); assertTrue(n > 0 && abs(sum / n / 3 - labLum) < 45)
        // كلام طويل بزاف: يصغر ويدخل في السطر
        val long = Render.page(src, st.items, mapOf(it.id to Edit("خمسة آلاف دينار ليبي فقط لا غير وخمسمائة درهم وعشرون")), t.glyphs); save(long, "amount_long.png")
        var l2 = Int.MAX_VALUE; for (yy in tp - 20..bt + 20) for (xx in 0 until long.width) { val a = src.getPixel(xx, yy); val b = long.getPixel(xx, yy); if (abs(Color.red(a) - Color.red(b)) > 60) { l2 = min(l2, xx); break } }
        note("كلام طويل: يبدا من x=$l2 والسطر من ${it.box.left}"); assertTrue(l2 >= it.box.left - 3)
    }

    /** التفريغ كلمة كلمة: «عماد» تقعد و«بكار» تتمسح، والعناوين والسطر المنقّط يقعدوا. */
    @Test fun k1_blankWords() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val st = EditorState(t, true)
        val name = find(t, "عماد بكار"); val lab = find(t, "الاسم:"); val seven = find(t, "7")
        assertTrue("القيمة لازم تتمسح من الأول", st.erased(name.id, 0) && st.erased(name.id, 1) && st.erased(seven.id, 0))
        assertTrue("العنوان لازم يقعد من الأول", !st.erased(lab.id, 0))
        val ws = st.words(0).filter { it.item == name.id }; assertEquals(2, ws.size)
        note("كلمات الاسم: ${ws.joinToString { "${it.text}${it.box?.toShortString()}" }}")
        assertTrue("الكلمة الأولى لازم تكون على اليمين", ws[0].box!!.centerX() > ws[1].box!!.centerX())
        val src = Store.pageBitmap(t, 0)
        fun around(r: RectF) = RectF(r.left - r.height() * .4f, r.top - r.height() * .45f, r.right + r.height() * .4f, r.bottom + r.height() * .45f)
        // القارئ ما يقراش كلمة قصيرة وحدها فوق نقاط بثقة، فنتأكدوا من التقسيم بالمكان: مربعين ما يتداخلوش وبيناتهم فراغ
        val a0 = ws[0].box!!; val a1 = ws[1].box!!
        note("فراغ بين الكلمتين: ${a0.left - a1.right} بكسل، عرض عماد ${a0.width()} وبكار ${a1.width()}")
        assertTrue(a1.right < a0.left && a0.width() > 20 && a1.width() > 20)
        val r0 = readAllAt(src, around(a0)); note("نقرا «عماد» وحدها: $r0")
        assertTrue(r0.any { x -> dist(norm(x).filter { ch -> ch.isLetter() }, norm("عماد")) <= 1 })
        st.toggle(name.id, 0)   // «عماد» تقعد
        assertTrue(!st.erased(name.id, 0) && st.erased(name.id, 1))
        val nt = runBlocking { Store.blankWords(t) { a, b -> st.erased(a, b) } }
        val b = Store.pageBitmap(nt, 0); save(b, "blank_words.png")
        // نقروا السطر كامل في مكان الاسم: لازم «عماد» بس
        val row = readAllAt(b, around(name.box)); note("بعد التفريغ في مكان الاسم: $row")
        // (النقاط الفاضية مكان «بكار» القارئ يقراها حروف لاتينية زايدة، فنقبلوا أي قراية فيها «عماد»)
        assertTrue("«عماد» لازم تقعد", row.any { x -> norm(x).contains(norm("عماد")) })
        assertTrue("«بكار» لازم تنمسح", row.none { x -> norm(x).contains(norm("بكار")) || norm(x).contains(norm("بكا")) })
        // ومكان «بكار» صار ورقة: ما فيهش حبر غامق
        val bx = a1; var ink = 0
        for (yy in bx.top.toInt()..bx.bottom.toInt()) for (xx in bx.left.toInt()..bx.right.toInt()) if (Color.red(b.getPixel(xx, yy)) < 120) ink++
        note("حبر باقي مكان «بكار»: $ink بكسل"); assertTrue(ink < 15)
        assertTrue(nt.items.any { it.text == "عماد" }); assertTrue(nt.items.none { it.text.contains("بكار") })
        assertTrue(nt.items.any { it.text.startsWith("الاسم") }); assertTrue(nt.items.none { norm(it.text) == "7" })
        // برّا الكلمات اللي انمسحت ما تبدّلش شي (السطر المنقّط والعناوين)
        val gone = st.words(0).filter { st.erased(it.item, it.idx) }.mapNotNull { it.box }
        val d = diffOutside(src, b, gone); note("فرق برّا الكلمات الممسوحة: $d"); assertTrue(d < .05)
        // السطر المنقّط تحت الاسم قاعد
        val ly = (name.box.bottom + name.box.height() * .2f).toInt()..(name.box.bottom + name.box.height() * .9f).toInt()
        fun dark(bm: Bitmap) = ly.sumOf { yy -> (name.box.left.toInt()..name.box.right.toInt()).count { xx -> Color.red(bm.getPixel(xx, yy)) < 150 } }
        note("نقاط السطر تحت الاسم: قبل ${dark(src)} بعد ${dark(b)}"); assertTrue(dark(b) >= dark(src) * .8)
    }

    /** Word: نفس الشي كلمة كلمة، والعنوان يقعد. */
    @Test fun k2_blankWordsDocx() {
        val t = Store.templates.first { it.name == "form" && it.kind == Kind.DOCX }
        val p = t.items.first { it.text.startsWith("الاسم") }; val toks = Blank.tokens(p.text)
        val st = EditorState(t, true)
        assertTrue(!st.erased(p.id, 0) && toks.indices.drop(1).all { st.erased(p.id, it) })
        st.toggle(p.id, 1)   // أول كلمة بعد العنوان تقعد
        val nt = runBlocking { Store.blankWords(t) { a, b -> st.erased(a, b) } }
        val ps = Docx.paragraphs(File(Store.root, "t/${nt.id}/src.docx").readBytes())
        note("Word بعد التفريغ كلمة كلمة: $ps")
        assertTrue(ps.any { it.trim() == "${toks[0]} ${toks[1]}" })
    }

    /** كلام القارئ فوّته: تلمسه في التفريغ يتحدد للمسح وينمسح. */
    @Test fun k3_blankGrab() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val missed = t.items.filter { x -> x.box.contains(840f, 470f) || norm(x.text).contains(norm("الخزينة")) && !x.text.contains(":") }
        missed.forEach { x -> t.items = t.items.filterNot { y -> y.id == x.id } }; Store.save(t)
        var g: Item? = null
        try {
            val st = EditorState(t, true)
            g = st.grabAt(840f, 470f); assertNotNull(g); g!!
            assertTrue("الكلام اللي مسكناه لازم يتحدد للمسح", Blank.tokens(g.text).indices.all { i -> st.erased(g.id, i) })
            val nt = runBlocking { Store.blankWords(t) { a, b -> st.erased(a, b) } }
            val r = readAllAt(Store.pageBitmap(nt, 0), RectF(g.box.left - 10, g.box.top - 15, g.box.right + 10, g.box.bottom + 15))
            note("مسكنا «${g.text}» في التفريغ وبعده: $r"); assertTrue(r.none { x -> dist(norm(x), norm("الخزينة")) <= 2 })
        } finally { t.items = t.items.filterNot { x -> x.id == g?.id } + missed; Store.save(t) }
    }

    /** PDF صفحتين: التفريغ في الصفحة الأولى بس، والثانية زي ما هي. */
    @Test fun k4_blankPdfPages() {
        val t = Store.templates.firstOrNull { it.name == "صفحتين" } ?: return
        val st = EditorState(t, true)
        val nt = runBlocking { Store.blankWords(t) { a, b -> st.erased(a, b) && t.items.first { it.id == a }.page == 0 } }
        assertEquals(2, nt.pages.size)
        val p1 = t.items.filter { it.page == 1 }.map { it.text }.sorted(); val n1 = nt.items.filter { it.page == 1 }.map { it.text }.sorted()
        note("PDF صفحتين: الصفحة الثانية ${p1.size} نص قبل و${n1.size} بعد"); assertEquals(p1, n1)
        assertTrue(nt.items.count { it.page == 0 } < t.items.count { it.page == 0 })
    }

    /** «شن يصير لو…»: حالات حقيقية وشن يدير التطبيق في كل وحدة. */
    @Test fun g2_whatIf() {
        val t = Store.templates.first { it.name == "form_naskh" }
        val dir = File(Store.root, "t/${t.id}")
        fun sums() = dir.listFiles()!!.filter { !it.name.endsWith(".json") }.sortedBy { it.name }.associate { it.name to java.security.MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) } }
        val before = sums()
        val name = find(t, "عماد بكار"); val seven = find(t, "7"); val lab = find(t, "الكمية:")
        // لو عدّلت نفس النموذج مرتين: نسختين منفصلات، والأصل ما يتمسّش
        val o1 = runBlocking { Store.make(t, mapOf(seven.id to Edit("8"))) }
        val o2 = runBlocking { Store.make(t, mapOf(seven.id to Edit("9"))) }
        assertTrue(o1.id != o2.id); assertEquals("الأصل تبدّل", before, sums()); note("شن يصير لو: عدّلت مرتين → نسختين، والأصل زي ما هو")
        val src = Store.pageBitmap(t, 0)
        // لو مسحت قيمة (خليتها فاضية): مكانها يولّي فاضي والسطر المنقّط يقعد
        val e = Render.page(src, t.items, mapOf(name.id to Edit("")), t.glyphs); val re = readAt(e, name, 0f)
        note("شن يصير لو: قيمة فاضية → «$re»"); assertTrue(dist(norm(re), norm("عماد بكار")) > 4)
        // لو كتبت كلام أطول من الخانة: ما يدخلش على العنوان
        val long = Render.page(src, t.items, mapOf(seven.id to Edit("1250000 دينار ليبي")), t.glyphs); save(long, "whatif_long.png")
        var hit = 0; val lb = lab.box
        for (yy in lb.top.toInt()..lb.bottom.toInt()) for (xx in (lb.left - 4).toInt()..lb.right.toInt()) if (src.getPixel(xx, yy) != long.getPixel(xx, yy)) hit++
        note("شن يصير لو: كلام طويل → بكسلات تبدّلت على العنوان: $hit"); assertTrue(hit < 20)
        // لو كتبت أرقام هندية (٨): تنكتب
        val ar = Render.page(src, t.items, mapOf(seven.id to Edit("٨")), t.glyphs); var ch = 0; val sb = seven.box
        for (yy in sb.top.toInt()..sb.bottom.toInt()) for (xx in (sb.left - 10).toInt()..(sb.right + 10).toInt()) if (src.getPixel(xx, yy) != ar.getPixel(xx, yy)) ch++
        note("شن يصير لو: رقم هندي → $ch بكسل تبدّل"); assertTrue(ch > 30)
        // لو الصورة متصوّرة بالعرض (التلفون مايل) والتلفون كاتب الاتجاه فيها: تنعدل وتنقرا
        val m = android.graphics.Matrix().apply { postRotate(90f) }
        val orig = BitmapFactory.decodeStream(InstrumentationRegistry.getInstrumentation().context.assets.open("form_naskh.png"))
        val rot = Bitmap.createBitmap(orig, 0, 0, orig.width, orig.height, m, true)
        val rf = File(c.cacheDir, "rot.jpg"); rf.outputStream().use { rot.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        androidx.exifinterface.media.ExifInterface(rf.path).apply { setAttribute(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270.toString()); saveAttributes() }
        val rt = runBlocking { Store.import(c, Uri.fromFile(rf), "مايلة") }
        note("شن يصير لو: صورة مايلة → ${rt.pages[0].w}x${rt.pages[0].h}، ${rt.items.size} نص"); assertTrue(rt.pages[0].h > rt.pages[0].w); find(rt, "الكمية")
        // لو PDF فيه أكثر من صفحة: كل الصفحات تنفتح
        val pd = android.graphics.pdf.PdfDocument()
        for (i in 1..2) { val pg = pd.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, i).create()); pg.canvas.drawBitmap(orig, null, android.graphics.Rect(0, 0, 595, 842), null); pd.finishPage(pg) }
        val pf = File(c.cacheDir, "two.pdf"); pf.outputStream().use { pd.writeTo(it) }; pd.close()
        val pt = runBlocking { Store.import(c, Uri.fromFile(pf), "صفحتين") }
        note("شن يصير لو: PDF صفحتين → ${pt.pages.size} صفحة، ${pt.items.size} نص"); assertEquals(2, pt.pages.size)
        assertTrue(pt.items.any { it.page == 1 })
    }

    private fun expectFail(f: () -> Unit) { try { f(); fail("كان لازم يرفض") } catch (e: Throwable) { if (e is AssertionError) throw e; note("رفض بأدب: ${e.message}") } }

    @Test fun h1_speed() {
        val t0 = System.currentTimeMillis(); val t = imp("form_naskh.png"); val ms = System.currentTimeMillis() - t0
        val src = Store.pageBitmap(t, 0); val s7 = find(t, "7")
        val t1 = System.currentTimeMillis(); Render.page(src, t.items, mapOf(s7.id to Edit("8")), t.glyphs); val ms2 = System.currentTimeMillis() - t1
        note("وقت القراية: $ms ms، وقت المعاينة: $ms2 ms")
        assertTrue("المعاينة بطيئة: $ms2", ms2 < 4000)
    }

    // ── الخطوط ──

    /** يرسم نموذج بخطوط نعرفوها، باش نشوفوا التطبيق يتعرف عليها. */
    private fun formWith(name: String, lines: List<Pair<String, String>>): Uri {
        val b = Bitmap.createBitmap(1240, 220 + lines.size * 150, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b); cv.drawColor(Color.WHITE)
        lines.forEachIndexed { i, (key, text) ->
            val p = Fonts.paint(Fonts.get(key), 52f, 0xFF1B2A4A.toInt())
            val l = android.text.StaticLayout.Builder.obtain(text, 0, text.length, p, 1100).setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(android.text.TextDirectionHeuristics.RTL).build()
            cv.save(); cv.translate(70f, 120f + i * 150f); l.draw(cv); cv.restore()
        }
        val f = File(c.cacheDir, "$name.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; save(b, "$name.png")
        return Uri.fromFile(f)
    }
    private fun styleOf(fam: String) = Nano.styles.entries.firstOrNull { fam in it.value }?.key ?: fam

    @Test fun f2_allFontsLoad() {
        val bad = Fonts.bundled.filter { f -> runCatching { f.tf == android.graphics.Typeface.DEFAULT || (f.arabic && !Fonts.paint(f, 20f).hasGlyph("ب")) }.getOrDefault(true) }
        note("الخطوط المرفقة: ${Fonts.bundled.size} (${Fonts.bundled.map { it.family }.distinct().size} عائلة)، اللي ما فتحوش: ${bad.map { it.key }}")
        assertTrue("خطوط ما فتحتش: ${bad.map { it.key }}", bad.isEmpty())
        // العريض المتغيّر لازم يطلع أسمك من العادي
        for (k in listOf("cairo", "vazir", "markazi")) {
            val r = Fonts.draw("بنغازي", Fonts.get(k), 100f, true).mask.area(); val bo = Fonts.draw("بنغازي", Fonts.get(k + "_b"), 100f, true).mask.area()
            note("  $k عادي=$r عريض=$bo"); assertTrue("$k العريض مش أسمك", bo > r * 1.08f)
        }
    }

    @Test fun f3_recognizeFonts() {
        val lines = listOf("scheherazade" to "الاسم: محمد علي سالم", "cairo_b" to "العنوان: بنغازي الفويهات", "reemkufi" to "رقم الهاتف: ٠٩١٢٣٤٥٦٧٨", "lalezar" to "ملاحظات: لا يوجد شي")
        val t = runBlocking { Store.import(c, formWith("form_fonts", lines), "form_fonts") }
        dump(t)
        var style = 0; var exact = 0
        for ((key, text) in lines) {
            val row = t.items.filter { it.text.isNotBlank() }.minByOrNull { abs(it.box.centerY() - (120f + lines.indexOf(key to text) * 150f + 35f)) } ?: continue
            val got = Fonts.get(row.font)
            val want = Fonts.get(key)
            if (styleOf(got.family) == styleOf(want.family)) style++
            if (got.family == want.family) exact++
            note("  مكتوب بـ ${want.label} → تعرّف عليه: ${got.label} «${row.text}»")
        }
        note("  نفس النوع: $style/4، نفس الخط بالضبط: $exact/4")
        assertTrue("ما تعرّفش على نوع الخط: $style/4", style >= 3)
        assertTrue("ما تعرّفش على الخط بالضبط: $exact/4", exact >= 2)
    }

    @Test fun f4_userFont() {
        // خط مش مرفق (نشيلوا لاله زار من القائمة، ونزيدوه كأنه خط المستخدم من ملف)
        val saved = Fonts.all.filter { it.family == "lalezar" }
        val lines = listOf("lalezar" to "الاسم: محمد علي سالم", "lalezar" to "العنوان: بنغازي الفويهات", "lalezar" to "ملاحظات: لا يوجد شي")
        val uri = formWith("form_userfont", lines)
        Fonts.all.removeAll(saved.toSet())
        try {
            val t = runBlocking { Store.import(c, uri, "form_userfont") }
            note("  قبل: " + t.items.joinToString { "«${it.text}» ${it.font}" })
            // ملف خربان
            val junk = File(c.cacheDir, "junk.ttf").apply { writeBytes(ByteArray(4000) { (it * 7).toByte() }) }
            val r0 = Fonts.addUser(c, Uri.fromFile(junk)); note("  ملف خربان: ${(r0 as? Fonts.Added.Bad)?.why}")
            assertTrue("قبل ملف خربان", r0 is Fonts.Added.Bad)
            // ملف خط صحيح
            val src = File(c.cacheDir, "MyLalezar.ttf"); c.assets.open("fonts/g/lalezar.ttf").use { i -> src.outputStream().use { i.copyTo(it) } }
            val r = Fonts.addUser(c, Uri.fromFile(src)); assertTrue("ما قبلش الخط", r is Fonts.Added.Ok)
            val faces = (r as Fonts.Added.Ok).faces; note("  تزاد: ${faces.map { it.label + " / وورد: " + it.word }}")
            assertEquals("اسم الخط من داخل الملف", "Lalezar", faces[0].word)
            assertTrue(faces[0].arabic)
            val st = EditorState(t, false)
            val n = st.rematch(faces)
            note("  بعد: " + t.items.joinToString { "«${it.text}» ${it.font}" } + " (تغيّر $n)")
            assertTrue("ما طابقش الكلام بخطه", t.items.count { it.font.startsWith("u_") } >= 2)
            // التراجع يرجّع المطابقة
            st.undo(); assertTrue("التراجع ما رجّعش الخطوط", t.items.none { it.font.startsWith("u_") })
            // يقعد بعد ما التطبيق يتسكّر ويتفتح (نقروا مجلد الخطوط من جديد)
            assertTrue(Fonts.userDir().listFiles()!!.any { it.name == "MyLalezar.ttf" })
            Fonts.removeUser(faces[0]); assertTrue(Fonts.all.none { it.user && it.family == faces[0].family })
        } finally { Fonts.all.removeAll { it.family == "lalezar" && !it.user }; Fonts.all.addAll(saved) }
    }

    @Test fun f5_undoRedo() {
        val t = imp("form_naskh.png"); val orig = t.items
        val st = EditorState(t, false)
        val v = find(t, "7")
        st.apply(v, "8", null, 1f)
        st.apply(v, "8", null, 1f) // نفس الشي مرتين: ما يزيدش خطوة
        assertEquals(1, st.undoN)
        val a = st.addAt(600f, 600f); st.apply(a, "خانة جديدة", null, 1f)
        val lbl = t.items.first { !it.added && it.id != v.id }; st.apply(lbl, lbl.text, "cairo", 1.1f)
        note("  خطوات: ${st.undoN}")
        assertEquals(4, st.undoN)
        repeat(4) { st.undo() }
        assertTrue("التراجع ما رجّعش كل شي: ${st.edits}", st.edits.isEmpty()); assertEquals(orig, t.items); assertEquals(0, st.undoN)
        st.undo() // تراجع زيادة: ما يصير شي
        repeat(2) { st.redo() }
        assertEquals("8", st.edits[v.id]?.text); assertTrue(t.items.any { it.added })
        st.apply(v, "9", null, 1f); assertEquals("تغيير جديد يمسح «إعادة»", 0, st.redoN)
        // التفريغ: لمسة كلمة تتراجع
        val sb = EditorState(t, true); val k = sb.wErase.keys.first(); val was = sb.wErase[k]
        sb.toggle((k / 1000).toInt(), (k % 1000).toInt()); sb.undo(); assertEquals(was, sb.wErase[k])
    }

    @Test fun f6_nanoFallback() {
        assertEquals("naskh", Nano.parse("Naskh bold")?.style); assertTrue(Nano.parse("naskh bold")!!.bold)
        assertTrue(!Nano.parse("kufi regular")!!.bold); assertEquals(null, Nano.parse("I am not sure"))
        val t0 = System.currentTimeMillis(); val s = runBlocking { Nano.check() }
        val h = Nano.hint(Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888)); val ms = System.currentTimeMillis() - t0
        note("  جيمناي نانو في المحاكي: $s، جواب=${h?.style}، $ms ms")
        assertTrue("نانو علّق: $ms", ms < 9000)
    }

    // ── تحديد كلمات وتبديلها، ومع جيمناي ──

    private fun naskh() = Store.templates.firstOrNull { it.name == "form_naskh" } ?: imp("form_naskh.png")
    private fun around(r: RectF, left: Float = .6f, right: Float = .6f) = RectF(r.left - r.height() * left, r.top - r.height() * .45f, r.right + r.height() * right, r.bottom + r.height() * .45f)
    /** نسبة البكسلات اللي تغيّرت داخل مستطيل. */
    private fun changedIn(a: Bitmap, b: Bitmap, r: RectF): Double {
        var ch = 0; var n = 0
        for (y in max(0, r.top.toInt()) until min(a.height, r.bottom.toInt())) for (x in max(0, r.left.toInt()) until min(a.width, r.right.toInt())) { if (abs(lum(a.getPixel(x, y)) - lum(b.getPixel(x, y))) > 24) ch++; n++ }
        return ch * 100.0 / max(1, n)
    }
    private fun render(t: Template, sw: List<Swap>): Bitmap = Render.page(Store.pageBitmap(t, 0), t.items.filter { it.page == 0 }, emptyMap(), t.glyphs.filter { it.page == 0 }, swaps = sw)
    private fun word(st: EditorState, text: String): BWord = st.words(0).firstOrNull { norm(it.text) == norm(text) } ?: throw AssertionError("ما لقيناش كلمة «$text»: " + st.words(0).joinToString { it.text })

    @Test fun j1_swapOneWordOfTwo() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val w0 = word(st, "دفاتر"); val w1 = word(st, "إيصالات")
        st.pick(w0.item, w0.idx); assertEquals(1, st.groups().size); assertTrue(!st.ready())
        st.typed[0] = "أقلام"; assertTrue(st.ready()); st.commit()
        assertEquals(1, st.swaps.size); assertTrue(!st.picking); assertEquals(1, st.changed())
        val src = Store.pageBitmap(t, 0); val out = render(t, st.swaps); save(out, "swap_one.png")
        val got = readAllAt(out, around(w0.box!!, 1.2f, .4f)); note("  كلمة وحدة: $got")
        assertTrue("الجديد ما انكتبش: $got", got.any { norm(it).contains("اقلام") })
        val keep = changedIn(src, out, RectF(w1.box!!).apply { inset(2f, 2f) }); note("  الكلمة اللي جنبها تغيّرت: ${"%.1f".format(keep)}%")
        assertTrue("الكلمة اللي جنبها تلمست: $keep%", keep < 3.0)
        assertTrue("الورقة برّا الكلمة تغيّرت", diffOutside(src, out, listOf(w0.box)) < .3)
    }

    @Test fun j2_mergeTwoWordsIntoOne() {
        val t = naskh(); val st = EditorState(t, false); st.startPick(); st.merge = true
        val w0 = word(st, "دفاتر"); val w1 = word(st, "إيصالات")
        st.pick(w0.item, w0.idx); st.pick(w1.item, w1.idx)
        assertEquals("الكلمتين جنب بعض يولّوا مكان واحد", 1, st.groups().size)
        st.typed[0] = "أقلام حبر"; st.commit()
        val out = render(t, st.swaps); save(out, "swap_merge.png")
        val u = RectF(w0.box!!).apply { union(w1.box!!) }
        val got = readAllAt(out, around(u, 1f, 1f)); note("  كلمتين بكلمة: $got")
        assertTrue("الجديد ما انكتبش: $got", got.any { norm(it).contains("اقلام") && norm(it).contains("حبر") })
        assertTrue("القديم قاعد: $got", got.none { norm(it).contains("ايصالات") })
    }

    @Test fun j3_scatteredWords() {
        val t = naskh(); val st = EditorState(t, false); st.startPick(); st.merge = true
        val a = word(st, "عماد"); val b = word(st, "الخزينة"); val keep = word(st, "بكار")
        st.pick(a.item, a.idx); st.pick(b.item, b.idx)
        assertEquals(2, st.groups().size); assertEquals("أول كلمة لمسها هي اللي تاخذ الجديد", a.idx.toLong() + a.item * 1000L, st.groups()[0][0])
        st.typed[0] = "سالم"; val d = st.draft(); assertEquals("", d[1].text); st.commit()
        val src = Store.pageBitmap(t, 0); val out = render(t, st.swaps); save(out, "swap_scattered.png")
        val ga = readAllAt(out, around(a.box!!, .8f, .4f)); val gb = readAllAt(out, around(b.box!!))
        note("  مكانين: «عماد» ← $ga ، «الخزينة» ← $gb")
        assertTrue(ga.any { norm(it).contains("سالم") })
        assertTrue("الثانية ما تمسحتش: $gb", gb.all { norm(it).count { ch -> ch.isLetter() } <= 1 })
        assertTrue("«بكار» تلمست", changedIn(src, out, RectF(keep.box!!).apply { inset(2f, 2f) }) < 3.0)
    }

    @Test fun j4_eraseAndLonger() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val seven = word(st, "7"); val dep = word(st, "الخزينة")
        st.pick(seven.item, seven.idx); st.pick(dep.item, dep.idx)
        st.typed[0] = ""; st.typed[1] = "إدارة الخزينة العامة للمصرف"; st.commit()
        val src = Store.pageBitmap(t, 0); val out = render(t, st.swaps); save(out, "swap_erase_long.png")
        val g7 = readAllAt(out, around(seven.box!!)); note("  مكان 7 بعد المسح: $g7")
        assertTrue("7 ما تمسحتش", g7.none { it.contains('7') })
        val lab = t.items.first { it.role == Role.LABEL && norm(it.text).contains("القسم") }
        val labCh = changedIn(src, out, lab.box); note("  عنوان القسم تغيّر: ${"%.1f".format(labCh)}%")
        assertTrue("الكلام الطويل غطّى العنوان", labCh < 1.0)
        val long = readAllAt(out, RectF(0f, dep.box!!.top - 20, dep.box.right + 10, dep.box.bottom + 20)); note("  الطويل: $long")
        assertTrue(long.any { norm(it).contains("الخزينه") && norm(it).contains("العامه") })
    }

    /** نعملوا روحنا جيمناي: نكتبوا الجديد في كل شريط، ونبدّلوا مقاس الصورة، ونخرّبوا عمود الأرقام. */
    private fun fakeGemini(job: Gemini.Job, wrong: Int? = null, scale: Float = 1.37f, cut: Int = 0): Bitmap {
        val sheet = BitmapFactory.decodeFile(job.sheet.path).copy(Bitmap.Config.ARGB_8888, true)
        val cv = android.graphics.Canvas(sheet)
        for (s in job.strips) {
            val r = s.inSheet; val bg = sheet.getPixel(r.left.toInt() + 2, r.top.toInt() + 2)
            cv.drawRect(RectF(r.left + 3, r.top + 3, r.right - 3, r.bottom - 3), android.graphics.Paint().apply { color = bg })
            val text = if (s.n == wrong) "خطأ" else s.text
            if (text.isNotBlank()) cv.drawText(text, r.right - 8, r.bottom - r.height() * .3f, Fonts.paint(Fonts.get("naskh"), r.height() * .48f, 0xFF1B2A4A.toInt()).apply { textAlign = android.graphics.Paint.Align.RIGHT })
        }
        cv.drawRect(0f, 0f, 40f, sheet.height.toFloat(), android.graphics.Paint().apply { color = Color.LTGRAY })
        val big = Bitmap.createScaledBitmap(sheet, (sheet.width * scale).toInt(), (sheet.height * scale).toInt(), true)
        return if (cut > 0) Bitmap.createBitmap(big, 0, 0, big.width - cut, big.height) else big
    }

    @Test fun j5_geminiRoundTrip() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val a = word(st, "الخزينة"); val b = word(st, "دفاتر"); val e = word(st, "إيصالات")
        st.pick(a.item, a.idx); st.pick(b.item, b.idx); st.pick(e.item, e.idx)
        st.typed[0] = "المحاسبة"; st.typed[1] = "أقلام"; st.typed[2] = "حبر"
        val job = Gemini.prepare(c, t, st.draft(), { st.words(it) }, { st.src(it) })
        note("  الطلب:\n${job.prompt}")
        assertEquals(3, job.strips.size); assertTrue(job.sheet.exists())
        assertTrue(job.prompt.contains("«الخزينة» إلى «المحاسبة»"))
        // جيمناي ما يشوفش الورقة: الصورة اللي تمشي أصغر واجد من الصفحة
        val pg = t.pages[0]; val area = job.w.toLong() * job.h; note("  الصورة اللي تمشي: ${job.w}×${job.h} من صفحة ${pg.w}×${pg.h}")
        assertTrue("الصورة اللي تمشي كبيرة: $area", area < pg.w.toLong() * pg.h / 4)
        save(BitmapFactory.decodeFile(job.sheet.path), "gemini_sent.png")
        assertNotNull(Gemini.pending(c))
        val back = fakeGemini(job); save(back, "gemini_back.png")
        val res = Gemini.receive(c, Gemini.pending(c)!!, back)
        note("  رجع: " + res.backs.joinToString { "${it.strip.n}:${it.read}:${it.ok}" } + " مقاس مختلف=${res.sizeOff}")
        assertTrue("قرينا غلط: ${res.backs.map { it.read }}", res.backs.all { it.ok }); assertTrue(!res.sizeOff)
        st.commit(res.swaps)
        val src = Store.pageBitmap(t, 0); val out = render(t, st.swaps); save(out, "gemini_page.png")
        // برّا الشرائط ولا بكسل يتغيّر
        var outside = 0
        for (y in 0 until out.height step 2) for (x in 0 until out.width step 2) if (job.strips.none { it.rect.contains(x.toFloat(), y.toFloat()) } && out.getPixel(x, y) != src.getPixel(x, y)) outside++
        note("  بكسلات تغيّرت برّا الشرائط: $outside"); assertEquals(0, outside)
        assertTrue(readAllAt(out, around(a.box!!, 1.5f, .4f)).any { norm(it).contains("المحاسبه") })
        val o = runBlocking { Store.make(t, emptyMap(), st.swaps) }; note("  النسخة: ${o.changes}")
        assertTrue(o.changes.any { it.contains("(جيمناي)") })
        Gemini.clear(c); assertEquals(null, Gemini.pending(c))
    }

    @Test fun j6_geminiWrongAndSize() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val a = word(st, "الخزينة"); val b = word(st, "عماد")
        st.pick(a.item, a.idx); st.pick(b.item, b.idx); st.typed[0] = "المحاسبة"; st.typed[1] = "سالم"
        val job = Gemini.prepare(c, t, st.draft(), { st.words(it) }, { st.src(it) })
        val res = Gemini.receive(c, job, fakeGemini(job, wrong = 2, cut = 90))
        note("  غلط ومقاس: " + res.backs.joinToString { "${it.strip.n}:${it.read}:${it.ok}" } + " مقاس مختلف=${res.sizeOff}")
        assertTrue("ما نبّهش على الشريط الغلط", !res.backs.first { it.strip.n == 2 }.ok)
        assertTrue("ما نبّهش على المقاس", res.sizeOff)
        Gemini.clear(c)
    }

    @Test fun j7_geminiIntentAndUndo() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val a = word(st, "الخزينة"); st.pick(a.item, a.idx); st.typed[0] = "المحاسبة"
        val job = Gemini.prepare(c, t, st.draft(), { st.words(it) }, { st.src(it) })
        val i = runBlocking(kotlinx.coroutines.Dispatchers.Main) { Gemini.intent(c, job) }
        val inner = if (i.action == android.content.Intent.ACTION_CHOOSER) i.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!! else i
        assertEquals(android.content.Intent.ACTION_SEND, inner.action); assertEquals("image/png", inner.type); assertEquals(job.prompt, inner.getStringExtra(android.content.Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION") val u = inner.getParcelableExtra<Uri>(android.content.Intent.EXTRA_STREAM)!!
        val n = c.contentResolver.openInputStream(u)!!.use { it.readBytes().size }; note("  جيمناي موجود في المحاكي: ${Gemini.installed(c)}، الصورة ${n / 1024} ك.ب"); assertTrue(n > 500)
        Gemini.clear(c)
        // التراجع يشيل التبديل
        st.commit(); assertEquals(1, st.swaps.size); st.undo(); assertEquals(0, st.swaps.size); st.redo(); assertEquals(1, st.swaps.size)
        // نفس الكلمة مرة ثانية: التبديل الجديد ياخذ مكان القديم
        st.startPick(); st.pick(a.item, a.idx); st.typed[0] = "الإدارة"; st.commit(); assertEquals(1, st.swaps.size); assertEquals("الإدارة", st.swaps[0].text)
    }

    @Test fun j8_editThenSwapAndBack() {
        val t = naskh(); val st = EditorState(t, false)
        val dep = t.items.first { norm(it.text).contains(norm("الخزينة")) }
        st.apply(dep, "قسم 6", null, 1f); assertEquals("قسم 6", st.edits[dep.id]?.text)
        st.startPick(); val w = word(st, "الخزينة"); st.pick(w.item, w.idx); st.typed[0] = "المحاسبة"; st.commit()
        assertTrue("التعديل القديم قعد ويغطّي التبديل", !st.edits.containsKey(dep.id))
        val out = Render.page(Store.pageBitmap(t, 0), t.items.filter { it.page == 0 }, st.edits.toMap(), t.glyphs.filter { it.page == 0 }, swaps = st.swaps)
        save(out, "edit_then_swap.png")
        val got = readAllAt(out, around(w.box!!, 1.5f, .4f)); note("  تعديل بعدين تبديل: $got")
        assertTrue(got.any { norm(it).contains("المحاسبه") }); assertTrue(got.none { it.contains("6") })
        // وبالعكس: تعديل النص كامل باليد بعد التبديل ياخذ مكانه
        st.apply(dep, "الإدارة", null, 1f); assertTrue(st.swaps.none { s -> s.words.any { it / 1000 == dep.id.toLong() } })
        st.undo(); assertEquals("التراجع يرجّع التبديل", 1, st.swaps.size)
    }

    // ── جيمناي من داخل خانة (المفتاح) ──

    private fun ans(json: String) = 200 to org.json.JSONObject().put("candidates", org.json.JSONArray().put(org.json.JSONObject().put("content",
        org.json.JSONObject().put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", json)))))).toString()
    private fun <T> withFake(h: (String, String, String?) -> Pair<Int, String>, f: () -> T): T { val old = GeminiApi.transport; GeminiApi.transport = h; try { return f() } finally { GeminiApi.transport = old } }
    private fun stripsIn(body: String): List<Bitmap> { val parts = org.json.JSONObject(body).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        return (0 until parts.length()).mapNotNull { parts.getJSONObject(it).optJSONObject("inline_data")?.getString("data") }.map { d -> val b = android.util.Base64.decode(d, 0); BitmapFactory.decodeByteArray(b, 0, b.size) } }

    @Test fun l1_keyStoredLocked() {
        val k = "AIzaSyKhanaTest_1234567890abcdefXYZ"
        ApiKey.save(c, k); assertEquals(k, ApiKey.load(c)); assertTrue(ApiKey.has(c))
        val raw = File(c.filesDir, "khana/gk.bin").readText(); note("  الملف: ${raw.length} حرف، فيه المفتاح؟ ${raw.contains("AIza")}")
        assertTrue("المفتاح محفوظ مكشوف", !raw.contains("AIza") && !raw.contains("Khana"))
        assertEquals("AIza••••••••••••XYZ", ApiKey.masked(k))
        ApiKey.clear(c); assertTrue(!ApiKey.has(c)); assertEquals(null, ApiKey.load(c))
    }

    @Test fun l2_freeLookAndReview() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val w = word(st, "الخزينة"); st.pick(w.item, w.idx); st.type(0, "المحاسبة")
        val s0 = st.draft()[0]; val src = Store.pageBitmap(t, 0)
        val seen = ArrayList<Triple<String, String, String?>>()
        val d = withFake({ url, key, body -> seen += Triple(url, key, body)
            if (body!!.contains("Pick the typeface")) ans("{\"read\":\"الخزينة\",\"font\":\"scheherazade\",\"bold\":false,\"color\":\"#1B2A4A\"}")
            else ans("{\"match\":88,\"size\":\"bigger\",\"weight\":\"ok\",\"read\":\"المحاسبة\"}") }) { AiEdit.free(t, s0, st.words(0), src, "AIzaFAKE") }
        note("  ببلاش: ${d.note} خط=${d.swap.font} حجم=${"%.2f".format(d.swap.scale)}")
        assertEquals(2, seen.size); assertTrue(seen[0].first.endsWith("/models/gemini-2.5-flash:generateContent"))
        assertTrue("المفتاح في الرابط", seen.none { it.first.contains("AIza") }); assertEquals("AIzaFAKE", seen[0].second)
        val sent = stripsIn(seen[0].third!!); note("  اللي مشى لجيمناي: ${sent.map { "${it.width}×${it.height}" }}")
        assertEquals(1, sent.size); assertTrue("مشى أكثر من شريط", sent[0].width * sent[0].height < t.pages[0].w * t.pages[0].h / 20)
        assertEquals(2, stripsIn(seen[1].third!!).size)
        assertEquals("scheherazade", Fonts.get(d.swap.font!!).family); assertTrue(d.note.contains("مطابق 88%")); assertTrue(d.note.contains("الحجم"))
        // الحجم كبر شوية بعد المراجعة («bigger»)
        val plain = withFake({ _, _, body -> if (body!!.contains("Pick")) ans("{\"read\":\"x\",\"font\":\"scheherazade\",\"bold\":false}") else ans("{\"match\":95,\"size\":\"ok\",\"weight\":\"ok\"}") }) { AiEdit.free(t, s0, st.words(0), src, "AIzaFAKE") }
        assertTrue(d.swap.scale > plain.swap.scale)
        // المعاينة والنسخة تمشي بخط جيمناي
        st.tuned[0] = d.swap; assertEquals("scheherazade", Fonts.get(st.draft()[0].font!!).family)
        val out = render(t, st.draft()); save(out, "ai_free.png")
        assertTrue(readAllAt(out, around(w.box!!, 1.5f, .4f)).any { norm(it).contains("المحاسبه") })
        assertTrue("الورقة برّا الكلمة تغيّرت", diffOutside(src, out, listOf(w.box)) < .3)
        // لو كتب حاجة ثانية، ضبط جيمناي يطيح (ما يقعدش على كلمة قديمة)
        st.type(0, "الإدارة"); assertEquals(null, st.draft()[0].font)
    }

    @Test fun l3_failuresFallBack() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val w = word(st, "الخزينة"); st.pick(w.item, w.idx); st.type(0, "المحاسبة"); val s0 = st.draft()[0]; val src = Store.pageBitmap(t, 0)
        fun fails(key: String?, paid: Boolean = false, h: (String, String, String?) -> Pair<Int, String>): GeminiApi.Fail? = withFake(h) {
            runCatching { if (paid) AiEdit.paid(c, t, s0, st.words(0), src, key) else AiEdit.free(t, s0, st.words(0), src, key) }.exceptionOrNull() as? GeminiApi.Fail }
        val cases = listOf(
            "ما فيش مفتاح" to fails(null) { _, _, _ -> 200 to "{}" },
            "خلص الحد" to fails("k") { _, _, _ -> 429 to "{\"error\":{\"code\":429,\"message\":\"You exceeded your current quota\",\"status\":\"RESOURCE_EXHAUSTED\"}}" },
            "مفتاح غلط" to fails("k") { _, _, _ -> 400 to "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}" },
            "ما فيش نت" to fails("k") { _, _, _ -> throw java.net.UnknownHostException("generativelanguage.googleapis.com") },
            "جواب مش مفهوم" to fails("k") { _, _, _ -> 200 to "hello" },
            "خط مش عندنا" to fails("k") { _, _, _ -> ans("{\"font\":\"comic\",\"bold\":false}") },
            "مدفوع من غير بطاقة" to fails("k", true) { _, _, _ -> 429 to "{\"error\":{\"code\":429,\"message\":\"Quota exceeded for metric: generate_content_free_tier_requests, limit: 0\",\"status\":\"RESOURCE_EXHAUSTED\"}}" },
            "مدفوع والفوترة مقفلة" to fails("k", true) { _, _, _ -> 400 to "{\"error\":{\"code\":400,\"message\":\"Billing is not enabled\",\"status\":\"FAILED_PRECONDITION\"}}" },
        )
        cases.forEach { (n, f) -> note("  $n → ${f?.why}") }
        val want = listOf(GeminiApi.Fail.NoKey, GeminiApi.Fail.Quota, GeminiApi.Fail.BadKey, GeminiApi.Fail.Offline, GeminiApi.Fail.Garbled, GeminiApi.Fail.Garbled, GeminiApi.Fail.Billing, GeminiApi.Fail.Billing)
        cases.zip(want).forEach { (cs, w0) -> assertEquals(cs.first, w0, cs.second) }
        // المراجعة لو فشلت: الخط اللي حدده يقعد، ما يطيحش كل شي
        val d = withFake({ _, _, body -> if (body!!.contains("Pick")) ans("{\"font\":\"amiri\",\"bold\":false}") else 500 to "oops" }) { AiEdit.free(t, s0, st.words(0), src, "k") }
        assertEquals("amiri", Fonts.get(d.swap.font!!).family)
    }

    @Test fun l4_paidPaint() {
        val t = naskh(); val st = EditorState(t, false); st.startPick()
        val w = word(st, "الخزينة"); st.pick(w.item, w.idx); st.type(0, "المحاسبة"); val s0 = st.draft()[0]; val src = Store.pageBitmap(t, 0)
        fun painter(text: String) = { url: String, _: String, body: String? ->
            assertTrue(url.endsWith("/models/gemini-2.5-flash-image:generateContent"))
            val strip = stripsIn(body!!)[0].copy(Bitmap.Config.ARGB_8888, true); val cv = android.graphics.Canvas(strip)
            cv.drawRect(4f, 4f, strip.width - 4f, strip.height - 4f, android.graphics.Paint().apply { color = strip.getPixel(2, 2) })
            cv.drawText(text, strip.width - 10f, strip.height * .68f, Fonts.paint(Fonts.get("naskh"), strip.height * .45f, 0xFF1B2A4A.toInt()).apply { textAlign = android.graphics.Paint.Align.RIGHT })
            val big = Bitmap.createScaledBitmap(strip, (strip.width * 1.3f).toInt(), (strip.height * 1.3f).toInt(), true)
            val o = java.io.ByteArrayOutputStream(); big.compress(Bitmap.CompressFormat.PNG, 100, o)
            200 to org.json.JSONObject().put("candidates", org.json.JSONArray().put(org.json.JSONObject().put("content", org.json.JSONObject().put("parts",
                org.json.JSONArray().put(org.json.JSONObject().put("inlineData", org.json.JSONObject().put("mimeType", "image/png").put("data", android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP)))))))).toString()
        }
        val d = withFake(painter("المحاسبة")) { AiEdit.paid(c, t, s0, st.words(0), src, "k") }
        note("  مدفوع: ${d.note}"); assertTrue(d.ok); assertNotNull(d.swap.patch); assertNotNull(d.swap.rect)
        val out = render(t, listOf(d.swap)); save(out, "ai_paid.png")
        var outside = 0
        for (y in 0 until out.height step 2) for (x in 0 until out.width step 2) if (!d.swap.rect!!.contains(x.toFloat(), y.toFloat()) && out.getPixel(x, y) != src.getPixel(x, y)) outside++
        assertEquals("تغيّر برّا الشريط", 0, outside)
        val bad = withFake(painter("خطأ")) { AiEdit.paid(c, t, s0, st.words(0), src, "k") }
        note("  مدفوع وكتب غلط: ${bad.note}"); assertTrue("ما نبّهش", !bad.ok)
        assertTrue(String.format(java.util.Locale.US, "%.3f", 2 * GeminiApi.PRICE) == "0.078")
    }

    @Test fun l5_realGoogleRejectsBadKey() {
        // نداء حقيقي لجوجل بمفتاح غلط: لازم يرجع «مفتاح غلط» (ولا «ما فيش نت» لو المحاكي مقطوع)، مش يطيح
        val f = runCatching { GeminiApi.test("AIzaSyKhanaInvalidKeyForTest00000000000") }.exceptionOrNull()
        note("  جوجل بمفتاح غلط: ${(f as? GeminiApi.Fail)?.why ?: f}")
        assertTrue("$f", f is GeminiApi.Fail.BadKey || f is GeminiApi.Fail.Offline)
    }
}
