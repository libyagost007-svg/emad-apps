package ly.emad.matn

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.uiautomator.By
import ly.emad.matn.paper.CleanDoc
import ly.emad.matn.paper.PageState
import ly.emad.matn.paper.PaperStore
import ly.emad.matn.paper.spots
import ly.emad.matn.photo.Fitted
import ly.emad.matn.photo.PaperViewModel
import ly.emad.matn.ui.ThemeChoice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File

/** شاشات الورقة المصوّرة كما يستعملها صاحبها، وكل «ماذا لو». الكاميرا ومنتقي الملفات يُجاب عنهما هنا بصور مصنوعة. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) open class PaperFlowTest {
    @get:Rule val watch = Watch()
    protected val store: PaperStore get() = Kit.doors.papers()
    private var camera: (() -> File?)? = null; private var chosen: List<File> = emptyList(); private var saved: File? = null; private var sent: Intent? = null; private var noApp = false; private var lastCall = ""
    private val outside = object : Instrumentation.ActivityMonitor() { override fun onStartActivity(i: Intent): Instrumentation.ActivityResult? { lastCall = i.action ?: ""; if (i.component?.packageName == Kit.app.packageName) return null
        if (noApp) throw ActivityNotFoundException("none")
        return when (i.action) {
            MediaStore.ACTION_IMAGE_CAPTURE -> { val f = camera?.invoke(); if (f == null) Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null) else { @Suppress("DEPRECATION") val u = i.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT)!!; Kit.app.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; Instrumentation.ActivityResult(Activity.RESULT_OK, null) } }
            Intent.ACTION_CREATE_DOCUMENT -> { val f = File(Kit.out, "saved_" + i.getStringExtra(Intent.EXTRA_TITLE)); saved = f; Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(f))) }
            Intent.ACTION_CHOOSER -> { @Suppress("DEPRECATION") run { sent = i.getParcelableExtra(Intent.EXTRA_INTENT) }; Instrumentation.ActivityResult(Activity.RESULT_OK, null) }
            Intent.ACTION_MAIN -> null
            else -> Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().also { d -> if (chosen.size == 1) d.data = Uri.fromFile(chosen[0]); if (chosen.isNotEmpty()) d.clipData = android.content.ClipData.newRawUri(null, Uri.fromFile(chosen[0])).also { c -> chosen.drop(1).forEach { c.addItem(android.content.ClipData.Item(Uri.fromFile(it))) } } })
        } } }
    @Before fun before() { Kit.clean(); store.eraseAll(); Kit.ins.addMonitor(outside) }
    @After fun after() { Kit.ins.removeMonitor(outside); Kit.stop(); Kit.io { Kit.repo.eraseAll() } }

    protected fun s(id: Int, vararg a: Any) = Kit.str(id, *a)
    protected fun asset(n: String): File = File(Kit.app.cacheDir, "in-$n").also { f -> Kit.ins.context.assets.open(n).use { i -> f.outputStream().use { i.copyTo(it) } } }
    /** من القائمة إلى الحدود، بالكاميرا. */
    protected fun shoot(n: String) { camera = { asset(n) }; Kit.tapDescOrText(s(R.string.paper_new)); Kit.need(By.text(s(R.string.paper_camera))); Thread.sleep(900); Kit.tapText(s(R.string.paper_camera)); Kit.need(By.desc(s(R.string.corners_view)), 30000) }
    protected fun choose(vararg f: File) { chosen = f.toList(); Kit.tapDescOrText(s(R.string.paper_new)); Kit.need(By.text(s(R.string.paper_file))); Thread.sleep(900); Kit.tapText(s(R.string.paper_file)) }
    /** من الحدود إلى اختيار الطريقة. */
    protected fun read() { Kit.tapText(s(R.string.next)); Kit.need(By.text(s(R.string.way)), 90000); Thread.sleep(500) }
    protected fun paper() = Kit.docs().single { it.paper }
    protected fun page(id: Long = paper().id): PageState = store.load(id, store.state(id).at)
    protected fun toEdit() { Kit.tapText(s(R.string.way_photo)); Kit.need(By.text(s(R.string.tap_word)), 15000); Thread.sleep(600) }
    protected fun find(p: PageState, w: String): Pair<Int, Int> { p.lines!!.forEachIndexed { i, l -> l.words.forEachIndexed { j, x -> if (x.text.trim('.', '،', ':') == w) return i to j } }; error("«$w» not in " + CleanDoc.plain(p)) }
    protected fun fitPage() { Kit.dev.findObject(By.desc(s(R.string.close_word)))?.let { Kit.tapDesc(s(R.string.close_word)); Thread.sleep(500) }; Kit.dev.findObject(By.desc(s(R.string.fit_page)))?.let { Kit.tapDesc(s(R.string.fit_page)); Thread.sleep(300) } }
    protected fun tapWord(w: String) { fitPage(); val id = paper().id; val p = page(id); val (l, i) = find(p, w); val f = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(File(store.dir(id), "${p.n}/flat.jpg").path, it) }; val r = Kit.need(By.desc(s(R.string.paper_view))).visibleBounds; val at = Fitted.of(r.width().toFloat(), r.height().toFloat(), f.outWidth.toFloat(), f.outHeight.toFloat(), 6 * Kit.app.resources.displayMetrics.density); val q = p.spots().first { it.line == l && it.word == i }
        Kit.dev.click((r.left + at.x + (q.x0 + q.x1) / 2 * at.scale).toInt(), (r.top + at.y + (q.y0 + q.y1) / 2 * at.scale).toInt()); Kit.need(By.desc(s(R.string.new_word))); Thread.sleep(700) }
    /** الحقل نفسه، لا الصندوق الذي يحمل اسمه. */
    protected fun write(t: String) { Kit.need(By.desc(s(R.string.new_word))); repeat(3) { try { if (Kit.find(By.pkg(Kit.app.packageName).clazz("android.widget.EditText").focused(true), 1500) == null) { Kit.tapDesc(s(R.string.new_word)); Thread.sleep(500) }; Kit.need(By.pkg(Kit.app.packageName).clazz("android.widget.EditText").focused(true)).text = t; Thread.sleep(300); return } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(200) } }; error("the field keeps changing") }
    protected fun put(new: String) { write(new); Kit.tapText(s(if (new.isBlank()) R.string.remove_word else R.string.change)) }
    protected fun count(n: Int) = Kit.fmt("%s", ly.emad.matn.bold(Format.plural(Prefs.localized(Kit.app), R.plurals.changes_count, n)).text)
    protected fun change(old: String, new: String, n: Int) { tapWord(old); put(new); Kit.need(By.text(count(n)), 40000); Thread.sleep(300) }

    @Test fun a_from_camera_to_a_marked_pdf_and_back_after_closing() {
        Kit.start(); val t0 = System.currentTimeMillis(); shoot("prices.jpg"); Kit.shot("p1_corners"); assertTrue("the list knows it at once", paper().paper); val t1 = System.currentTimeMillis(); read(); Kit.log("SPEED paper screens: camera to corners ${t1 - t0} ms, reading ${System.currentTimeMillis() - t1} ms"); Kit.shot("p2_way")
        assertTrue("table: no clean document yet", Kit.hasText(s(R.string.way_clean_table))); toEdit(); Kit.shot("p3_edit")
        tapWord("22.75"); Kit.shot("p4_word"); put("19.50"); Kit.need(By.text(count(1)), 40000); Kit.shot("p5_changed"); change("زيتون", "سمسم", 2); fitPage(); Kit.shot("p6_two")
        val p = page(); assertEquals(2, p.changed); Kit.tapText(s(R.string.export)); assertTrue(Kit.hasText(s(R.string.export_marked))); Thread.sleep(700); Kit.shot("p7_export"); Kit.tapText(s(R.string.save_phone)); Kit.need(By.text(s(R.string.paper_exported)), 60000); val f = saved!!; assertTrue(f.name, f.name.endsWith("نسخة معدلة.pdf")); marked(pdf(f).single())
        Kit.stop(); Kit.start(); Kit.tap(By.textContains("كشف أسعار")); Kit.need(By.text(count(2)), 30000); assertEquals("nothing lost", p, page()); Kit.shot("p8_back"); Kit.need(By.desc(s(R.string.paper_view))) }
    private fun pdf(f: File): List<Bitmap> = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> List(r.pageCount) { i -> r.openPage(i).use { p -> Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888).also { it.eraseColor(-1); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
    private fun red(b: Bitmap): Boolean { val c = b.getPixel(12, b.height - 6); return Color.red(c) > 170 && Color.green(c) < 70 && Color.blue(c) < 80 }
    private fun marked(b: Bitmap) = assertTrue("the band under the page", red(b))

    @Test fun b_undo_redo_original_tune_and_reset() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); change("40", "65", 1); val a = page(); change("الخميس", "الجمعة", 2); val b = page()
        Kit.tapText(s(R.string.undo)); Kit.need(By.text(count(1)), 20000); Thread.sleep(500); assertEquals(a.changes, page().changes); Kit.tapText(s(R.string.redo)); Kit.need(By.text(count(2)), 20000); Thread.sleep(500); assertEquals(b.changes, page().changes)
        Kit.tapText(s(R.string.original)); Thread.sleep(500); Kit.shot("p9_original"); Kit.tapText(s(R.string.original)); tapWord("الخميس"); assertNull("a changed word opens without the keyboard, so its buttons stay in view", Kit.dev.findObject(By.pkg(Kit.app.packageName).clazz("android.widget.EditText").focused(true))); Kit.tapText(s(R.string.tune)); Kit.shot("p10_tune"); for (k in listOf(R.string.tune_weight, R.string.tune_ink, R.string.tune_size, R.string.tune_up)) { Kit.tapDesc(s(k) + " " + s(R.string.tune_more), 20000); wait { page().changes.values.flatMap { it.values }.any { c -> when (k) { R.string.tune_weight -> c.weight; R.string.tune_ink -> c.ink; R.string.tune_size -> c.size; else -> c.up } == 1 } } }
        Kit.shot("p11_tuned"); Kit.tapText(s(R.string.tune_reset)); Kit.need(By.text(count(1)), 20000); assertEquals(a.changes, page().changes) }
    /** كل تغيير فوق الصورة يُكتب في سجل الورقة، ومعه التراجع وحذف الكلمة. */
    @Test fun v_the_log_of_a_paper() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); change("40", "65", 1); change("زيتون", "سمسم", 2); Kit.tapText(s(R.string.undo)); Kit.need(By.text(count(1)), 20000); tapWord("65".let { "40" }); put(""); wait { page().changes.values.flatMap { it.values }.any { it.text.isEmpty() } }; Kit.dev.findObject(By.desc(s(R.string.close_word)))?.let { Kit.tapDesc(s(R.string.close_word)); Thread.sleep(400) }
        val id = paper().id; val b = Kit.io { Kit.repo.trail(id)!! }; assertEquals(listOf("px", "u", "pw", "pw", "new"), b.lines.map { it.kind }); val n = ly.emad.matn.model.Trail.note(b.lines[1].note)!!; assertEquals("the undo says which word", listOf("1", "زيتون", "سمسم", "زيتون"), n.words); assertEquals(ly.emad.matn.model.Proof.WHOLE, Kit.io { Kit.repo.proof(id) })
        Kit.tapDescOrText(s(R.string.options)); Thread.sleep(900); Kit.tapText(s(R.string.trail)); assertTrue(Kit.hasText(s(R.string.trail_whole), 15000)); assertTrue(Kit.hasText(s(R.string.trail_word, "1"))); assertTrue(Kit.hasText(s(R.string.trail_word_off, "1"))); Thread.sleep(400); Kit.shot("p40_log"); Kit.tapText(s(R.string.trail_word_off, "1")); Thread.sleep(800); Kit.shot("p41_entry"); assertTrue("a paper is not turned back from the log", Kit.dev.findObject(By.text(s(R.string.trail_back))) == null); Kit.back(); Kit.back(); Kit.need(By.desc(s(R.string.paper_view))) }
    protected fun wait(ms: Long = 20000, f: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!f()) { check(System.currentTimeMillis() < end) { "never happened" }; Thread.sleep(100) }; Thread.sleep(250) }

    /** البلاغ كما جاء: صورة صغيرة من محادثة، تُختار «بنغازي»، يُكتب غيرها، ويُضغط «تغيير»، فتظهر فوق الصورة. */
    private fun reported(name: String, tag: String) { Kit.start(); choose(asset("$name.jpg")); Kit.need(By.desc(s(R.string.corners_view)), 30000); read(); toEdit(); val before = page(); change("بنغازي", "طرابلس", 1); assertNull("no refusal", Kit.dev.findObject(By.text(s(R.string.not_clear)))); Kit.shot("p30_$tag"); fitPage(); Kit.shot("p31_$tag"); val p = page(); assertEquals(1, p.changed); assertEquals(before.lines, p.lines); assertTrue(p.marked); val vm = vm(); assertEquals("the new word is on the picture", 1, Kit.ui { vm.images.size }) }
    @Test fun r_the_reported_word_in_a_small_photo() = reported("chat", "chat")
    @Test fun s_the_reported_word_in_a_cut_heading() = reported("heading", "heading")
    @Test fun t_the_reason_can_be_copied_and_says_nothing_of_the_paper() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); tapWord("الخميس"); put("الخميس والجمعة والسبت والأحد والاثنين والثلاثاء والأربعاء من كل أسبوع"); Kit.need(By.text(s(R.string.no_place)), 40000); Thread.sleep(600); Kit.tapText(s(R.string.copy)); Kit.need(By.text(s(R.string.reason_done))); Kit.shot("p32_reason"); val vm = vm(); val code = Kit.ui { vm.reason }; assertTrue(code, code.startsWith("ROOM")); assertTrue(code, code.none { it in '\u0600'..'\u06FF' }) }
    /** وثيقة لم يُعرف قفلها من قبل، أو فُتح التعديل عليها بنسخة سابقة: تُقفل عند فتحها، ولا يغيّرها نداء مباشر. */
    @Test fun u_a_paper_opened_before_the_lock_is_locked_now() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); val id = paper().id; val p = page(id); Kit.stop(); val l = p.lines!!; val odd = l[0].copy(words = listOf(l[0].words[0].copy(text = "الوفاة"), l[0].words[0].copy(text = "تاريخ", p = l[0].words[0].p.mapIndexed { q, v -> if (q % 2 == 0) v + 200 else v }))); store.save(id, p.copy(lines = l + odd, guard = null)); store.save(id, store.state(id).copy(editing = true)); Kit.start(); Kit.tap(By.textContains("كشف أسعار")); assertTrue(Kit.hasText(s(R.string.guard_certificate), 20000)); val vm = vm(); Kit.ui { vm.change(1, 0, ly.emad.matn.paper.Change("كلمة")) }; Kit.need(By.text(s(R.string.photo_locked)), 10000); Thread.sleep(500); Kit.shot("p33_locked"); assertEquals(0, page(id).changed) }

    @Test fun c_no_room_keeps_the_paper_as_it_is() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); val before = page(); tapWord("الخميس"); put("الخميس والجمعة والسبت والأحد والاثنين والثلاثاء والأربعاء من كل أسبوع"); Kit.need(By.text(s(R.string.no_place)), 40000); Thread.sleep(500); Kit.shot("p12_no_room"); assertEquals(before, page()); Kit.tapText(s(R.string.shorten)); Thread.sleep(500); put("الجمعة"); Kit.need(By.text(count(1)), 40000)
        tapWord("الجمعة".let { "زيت" }); put("漢字"); Kit.need(By.text(s(R.string.no_letter)), 40000); Kit.tapText(s(R.string.understood)); assertEquals(1, page().changed) }
    @Test fun d_clean_document_with_review() { Kit.start(); shoot("notice.jpg"); corners(PaperEngineTest.NOTICE); read(); Kit.tapText(s(R.string.way_clean)); Kit.need(By.text(s(R.string.review)), 60000); val p = page(); val n = p.doubts().size; Kit.log("CASE review: $n doubtful of ${p.words()}"); Kit.shot("p13_review")
        var fixed = 0; repeat(n) { i -> when (i % 3) { 0 -> Kit.tapText(s(R.string.review_ok)); 1 -> { Kit.tapText(s(R.string.review_fix)); if (i == 1) Kit.shot("p14_fix"); write("كلمةمصححة"); Kit.tapText(s(R.string.save)); fixed++ }; else -> Kit.tapText(s(R.string.review_next)) }; Thread.sleep(500) }
        Kit.need(By.text(s(if (n == 0) R.string.review_none else R.string.review_done))); Kit.shot("p15_done"); Kit.tapText(s(R.string.create_doc)); Kit.need(By.desc(s(R.string.doc_label)), 20000); Thread.sleep(800); Kit.shot("p16_document"); val d = Kit.docs().single { !it.paper }; val t = Kit.text(d.id)!!; Kit.log("CASE clean text: " + t.replace('\n', '/')); assertTrue(t, "افتتاح" in t && "15%" in t || fixed > 0); assertFalse("no mark", "معدلة" in t || "معدّلة" in t); assertEquals("the paper stays", 1, Kit.docs().count { it.paper }); if (fixed > 0) assertTrue("كلمةمصححة" in t) }
    /** يضع الزوايا حيث يضعها الإصبع، بالسحب. */
    protected fun corners(want: List<Float>) { val vm = vm(); val src = Kit.ui { vm.source!! }; val r = Kit.need(By.desc(s(R.string.corners_view))).visibleBounds; val f = Fitted.of(r.width().toFloat(), r.height().toFloat(), src.width.toFloat(), src.height.toFloat(), 20 * Kit.app.resources.displayMetrics.density); fun at(l: List<Float>, i: Int) = Pair((r.left + f.x + l[i * 2] * src.width * f.scale).toInt(), (r.top + f.y + l[i * 2 + 1] * src.height * f.scale).toInt())
        repeat(2) { for (i in 0..3) { val now = Kit.ui { vm.page!!.quad }; val (a, b) = at(now, i); val (c, d) = at(want, i); if (kotlin.math.abs(a - c) + kotlin.math.abs(b - d) > 6) Kit.dev.swipe(a, b, c, d, 25); Thread.sleep(150) } }; val q = Kit.ui { vm.page!!.quad }; for (i in 0..7) assertEquals("corner value $i of $q", want[i], q[i], .02f) }
    /** شاشة الورقة المفتوحة الآن. */
    protected fun vm(): PaperViewModel = Kit.ui { val a = Kit.resumed(); PaperViewModel.open?.get() ?: error("no paper screen in $a") }

    @Test fun e_dark_paper_warns_first() { Kit.start(); shoot("letter.jpg"); read(); assertTrue(Kit.hasText(s(R.string.retake_better))); assertTrue(Kit.hasText(s(R.string.dark_picture))); Kit.shot("p17_warn"); camera = { asset("prices.jpg") }; Kit.tapText(s(R.string.go_on)); Kit.need(By.text(s(R.string.way_photo)))
        Kit.stop(); Kit.start(); Kit.tap(By.textContains("محضر")); Kit.tapText(s(R.string.retake), 20000); Kit.need(By.text(s(R.string.paper_camera))); Thread.sleep(900); Kit.tapText(s(R.string.paper_camera)); Kit.need(By.desc(s(R.string.corners_view)), 30000); read(); assertEquals("one page still", 1, store.state(paper().id).order.size); assertTrue("22.75" in CleanDoc.plain(page()).joinToString()) }
    @Test fun f_identity_papers_are_not_edited_on_the_photo() { Kit.start(); shoot("prices.jpg"); read(); val id = paper().id; val p = page(id); Kit.stop(); for ((g, t) in listOf("IDENTITY" to R.string.guard_identity, "CERTIFICATE" to R.string.guard_certificate, "CHEQUE" to R.string.guard_cheque)) { store.save(id, p.copy(guard = g)); store.save(id, store.state(id).copy(editing = true)); Kit.start(); Kit.tap(By.textContains("كشف أسعار")); assertTrue(g, Kit.hasText(s(t), 20000)); Kit.tapText(s(R.string.way_photo)); Thread.sleep(500); assertTrue("stays closed", Kit.hasText(s(R.string.way))); if (g == "IDENTITY") Kit.shot("p18_guard"); Kit.stop() } }
    @Test fun g_corners_turn_whole_and_stop() { Kit.start(); shoot("notice.jpg"); corners(PaperEngineTest.NOTICE); val vm = vm(); Kit.tapText(s(R.string.turn)); Kit.shot("p19_turned"); assertEquals(1, Kit.ui { vm.page!!.turn }); repeat(3) { Kit.tapText(s(R.string.turn)) }; assertEquals(0, Kit.ui { vm.page!!.turn }); Kit.tapText(s(R.string.whole)); assertEquals(PageState.FULL, Kit.ui { vm.page!!.quad }); Kit.tapText(s(R.string.next)); Kit.tapText(s(R.string.paper_stop), 5000); Kit.need(By.desc(s(R.string.corners_view)), 30000); assertFalse(page().placed)
        // أُغلق التطبيق أثناء القراءة: تعود الورقة إلى حدودها
        Kit.tapText(s(R.string.next)); Thread.sleep(300); Kit.stop(); Kit.start(); Kit.tap(By.text(s(R.string.paper_untitled))); Kit.need(By.desc(s(R.string.corners_view)), 30000) }
    @Test fun h_several_pages() { val b = BitmapFactory.decodeFile(asset("prices.jpg").path); val f = File(Kit.app.cacheDir, "in-three.pdf").also { f -> val d = PdfDocument(); repeat(3) { val p = d.startPage(PdfDocument.PageInfo.Builder(595, 793, it + 1).create()); p.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, 595, 793), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)); d.finishPage(p) }; f.outputStream().use { d.writeTo(it) }; d.close() }
        Kit.start(); choose(f); Kit.need(By.text(s(R.string.way)), 90000); val id = paper().id; assertEquals(3, store.state(id).order.size); assertTrue(Kit.hasText(s(R.string.page_of, "1", "3"))); toEdit(); change("زيتون", "سمسم", 1); fitPage(); Kit.tapDesc(s(R.string.page_next)); Kit.need(By.text(s(R.string.page_of, "2", "3")), 90000); wait(90000) { page(id).lines != null }; Kit.shot("p20_page2"); Kit.need(By.desc(s(R.string.paper_view)), 90000); Thread.sleep(500); if (Kit.dev.findObject(By.text(s(R.string.way_photo))) != null) toEdit()
        Kit.tapText(s(R.string.export)); Kit.need(By.text(s(R.string.save_phone))); Thread.sleep(700); Kit.tapText(s(R.string.save_phone)); Kit.need(By.text(s(R.string.paper_exported)), 90000); val l = pdf(saved!!); assertEquals(3, l.size); assertTrue("changed page is marked", red(l[0])); assertFalse("untouched page is as it was", red(l[1]))
        Kit.tapText(s(R.string.options)); Kit.need(By.text(s(R.string.page_delete))); Thread.sleep(700); Kit.tapText(s(R.string.page_delete)); Kit.need(By.text(s(R.string.delete))); Thread.sleep(700); Kit.tapText(s(R.string.delete)); wait { store.state(id).order.size == 2 }; assertTrue(Kit.hasText(s(R.string.page_of, "2", "2"), 90000)) }
    @Test fun i_full_phone_keeps_the_work_open() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); val id = paper().id; val d = File(store.dir(id), "${page(id).n}"); d.setWritable(false); try { tapWord("40"); put("65"); Kit.need(By.text(s(R.string.not_saved)), 40000); assertTrue("still on the screen", Kit.hasText(count(1))); Kit.shot("p21_not_saved"); assertEquals(0, page(id).changed) } finally { d.setWritable(true) }
        tapWord("الخميس"); put("الجمعة"); Kit.need(By.text(count(2)), 40000); assertTrue(Kit.gone(By.text(s(R.string.not_saved)))); assertEquals(2, page(id).changed); Kit.stop(); Kit.start(); Kit.tap(By.textContains("كشف أسعار")); Kit.need(By.text(count(2)), 30000); Kit.need(By.desc(s(R.string.paper_view))); val vm = vm(); assertEquals("both pictures are there", 2, Kit.ui { vm.images.size }) }
    @Test fun j_bad_files_and_no_camera() { Kit.start(); val bad = File(Kit.app.cacheDir, "in-bad.jpg").also { it.writeText("نص لا صورة") }; choose(bad); Kit.need(By.text(s(R.string.paper_not_picture)), 20000); assertTrue("nothing left behind", Kit.docs().isEmpty()); Thread.sleep(5000); noApp = true; Kit.tapDescOrText(s(R.string.paper_new)); Kit.need(By.text(s(R.string.paper_camera))); Thread.sleep(900); Kit.tapText(s(R.string.paper_camera)); Kit.need(By.text(s(R.string.paper_no_camera)), 10000); noApp = false; Thread.sleep(5000); camera = { null }; Kit.tapDescOrText(s(R.string.paper_new)); Kit.need(By.text(s(R.string.paper_camera))); Thread.sleep(900); Kit.tapText(s(R.string.paper_camera)); Thread.sleep(1500); assertTrue(Kit.docs().isEmpty()); assertTrue(Kit.hasText(s(R.string.new_doc))) }
    @Test fun k_copy_search_trash_and_erase() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); change("40", "65", 1); val id = paper().id; Kit.back(); Kit.back(); Kit.need(By.text(s(R.string.new_doc)), 15000); assertTrue("found by its words", Kit.io { Kit.repo.search("طحين فاخر") }.any { it.docId == id }); Kit.shot("p22_list")
        val copy = Kit.io { Kit.repo.duplicate(id, "نسخة ثانية") }!!; assertEquals(store.load(id, 1), store.load(copy, 1)); Kit.io { Kit.repo.erase(listOf(id)) }; assertFalse(store.dir(id).exists()); assertTrue(store.dir(copy).exists()); assertTrue(Kit.io { Kit.repo.bytes() } > store.bytes()); Kit.io { Kit.repo.eraseAll() }; assertFalse(store.dir(copy).exists()) }
    @Test fun l_share_is_marked_too() { Kit.start(); shoot("prices.jpg"); read(); toEdit(); change("40", "65", 1); Kit.tapText(s(R.string.export)); Kit.need(By.text(s(R.string.as_image))); Thread.sleep(700); Kit.tapText(s(R.string.as_image)); Kit.tapText(s(R.string.share)); wait(60000) { sent != null }; assertEquals("image/jpeg", sent!!.type); @Suppress("DEPRECATION") val u = sent!!.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!; val b = Kit.app.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) }; marked(b); File(Kit.out, "shared.jpg").outputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 85, o) } }
    @Test fun m_english_dark() { Kit.clean(Language.ENGLISH, ThemeChoice.DARK); Kit.start(); Kit.shot("e0_home"); shoot("notice.jpg"); Kit.shot("e1_corners"); corners(PaperEngineTest.NOTICE); read(); Kit.shot("e2_way"); toEdit(); change("السبت", "الاثنين", 1); Kit.shot("e3_edit"); Kit.tapText(s(R.string.tune)); Kit.need(By.text(s(R.string.tune_weight))); Kit.shot("e4_tune") }
    /** كل شاشات الورقة في وضع واحد، مع فحص الأزرار والكلام. */
    private fun tour(tag: String) { Kit.start(); Thread.sleep(500); touchable("$tag paper home"); Kit.shot("t_${tag}_home"); Kit.tapDescOrText(s(R.string.paper_new)); Thread.sleep(800); Kit.shot("t_${tag}_start"); touchable("$tag start"); camera = { asset("notice.jpg") }; Kit.tapText(s(R.string.paper_camera)); Kit.need(By.desc(s(R.string.corners_view)), 30000); Thread.sleep(500); Kit.shot("t_${tag}_corners"); touchable("$tag corners"); read(); Kit.shot("t_${tag}_way"); touchable("$tag way"); toEdit(); touchable("$tag edit"); change("السبت", "الاثنين", 1); Kit.shot("t_${tag}_word"); touchable("$tag word"); Kit.tapText(s(R.string.tune)); Thread.sleep(500); Kit.shot("t_${tag}_tune"); touchable("$tag tune"); Kit.tapText(s(R.string.understood)); Kit.tapText(s(R.string.export)); Thread.sleep(700); Kit.shot("t_${tag}_export"); touchable("$tag export"); Kit.back(); Kit.tapText(s(R.string.options)); Thread.sleep(700); Kit.shot("t_${tag}_options"); touchable("$tag options"); Kit.tapText(s(R.string.other_way)); Kit.need(By.text(s(R.string.way))); Kit.tapText(s(R.string.way_clean)); Kit.need(By.text(s(R.string.review)), 60000); Thread.sleep(500); Kit.shot("t_${tag}_review"); touchable("$tag review") }
    private fun normal() { Kit.sh("settings put system font_scale 1.0"); Kit.sh("wm size reset"); Kit.sh("wm density reset"); Thread.sleep(1500) }
    @Test fun n_small_phone() { Kit.sh("wm size 720x1280"); Kit.sh("wm density 320"); Thread.sleep(2500); try { tour("small") } finally { normal() } }
    @Test fun o_double_text() { Kit.sh("settings put system font_scale 2.0"); Thread.sleep(1500); try { tour("big") } finally { normal() } }
    @Test fun p_sideways() { Kit.start(); shoot("notice.jpg"); try { Kit.dev.setOrientationLeft(); Thread.sleep(2500); Kit.need(By.desc(s(R.string.corners_view)), 20000); Kit.shot("t_land_corners"); touchable("land corners"); read(); Kit.shot("t_land_way"); touchable("land way"); Kit.tapText(s(R.string.way_photo)); Kit.need(By.text(s(R.string.tap_word)), 15000); change("السبت", "الاثنين", 1); Kit.shot("t_land_edit") } finally { Kit.dev.setOrientationNatural(); Thread.sleep(2000) }; assertTrue("turning back keeps it", Kit.hasText(count(1), 15000)) }
    @Test fun q_home_screen_untouched_by_papers() { Kit.start(); shoot("prices.jpg"); Kit.back(); Kit.need(By.text(s(R.string.new_doc)), 15000); assertTrue(Kit.hasText(s(R.string.paper_untitled))); Kit.newDoc("مستند عادي"); Kit.waitSaved(); Kit.leave(); assertEquals(1, Kit.docs().count { !it.paper }); assertEquals(1, Kit.docs().count { it.paper }) }
}
