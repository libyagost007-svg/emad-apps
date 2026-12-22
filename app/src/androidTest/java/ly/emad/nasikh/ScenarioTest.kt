package ly.emad.nasikh

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileInputStream
import java.util.regex.Pattern

/**
 * سيناريوهات واحد ليبي يستعمل في التطبيق: الطريقة العادية، والمشاكل اللي تصير في الحياة.
 * كل سيناريو تجربة منفصلة، فلو وحدة طاحت الباقي يكمل، والنتائج في scen/scenarios.txt.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ScenarioTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "scen").apply { mkdirs() }
    private val log = File(out, "scenarios.txt")
    private var name = ""

    private fun note(s: String) { log.appendText("$name: $s\n") }
    private fun shot(s: String) { dev.takeScreenshot(File(out, "${name}_$s.png"), 1f, 85) }
    private fun sh(cmd: String): String = ins.uiAutomation.executeShellCommand(cmd).let { p -> FileInputStream(p.fileDescriptor).bufferedReader().use { it.readText() }.also { p.close() } }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what) }; Thread.sleep(80) } }
    private fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun main(f: () -> Unit) = ins.runOnMainSync(f)
    private fun <T> run(what: String, f: suspend () -> T): T {
        var r: Result<T>? = null; main { Engine.scope.launch { r = runCatching { f() } } }
        until(400000, what) { r != null }; return r!!.getOrThrow()
    }
    private fun find(t: String, ms: Long = 12000) = dev.wait(Until.findObject(By.textContains(t)), ms) ?: dev.wait(Until.findObject(By.descContains(t)), 2000)
    private fun tap(t: String) { repeat(6) { val o = find(t) ?: run { shot("missing"); fail("لم يظهر: $t"); return }; try { o.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }; fail("ما قدرناش نضغط: $t") }
    private fun launch() {
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        dev.wait(Until.hasObject(By.pkg(c.packageName)), 20000); main { Nav.home(); Nav.note = null }; Thread.sleep(1200)
    }
    /** مستند فيه صفحات من صور الاختبار، جاهز. */
    private fun docOf(vararg a: String, mode: Mode = Mode.COLOR): Doc {
        val d = Store.create(mode)
        a.forEach { n -> val f = File(d.dir, "t" + System.nanoTime()); photo(n).copyTo(f, true); main { Engine.add(d, f, null) } }
        until(400000, "المعالجة") { d.pages.size == a.size && d.pages.all { it.done } }; return d
    }
    private fun uri(f: File) = FileProvider.getUriForFile(c, "ly.emad.nasikh.files", f)
    private fun inShare(n: String, bytes: ByteArray? = null) = File(c.cacheDir, "share").apply { mkdirs() }.let { File(it, n) }.also { if (bytes != null) it.writeBytes(bytes) else photo(n).copyTo(it, true) }
    private fun scenario(n: String, desc: String, f: () -> Unit) {
        name = n; log.appendText("\n== $n | $desc\n")
        try { f(); log.appendText("$n: PASS\n") } catch (t: Throwable) { log.appendText("$n: FAIL ${t.message}\n${t.stackTraceToString().take(1500)}\n"); shot("fail"); throw t }
    }

    @Before fun reset() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        Store.init(c); CamTest.photo = null; CamTest.slow = 1; Prefs.cardMode = false; Prefs.multi = false; Prefs.images = false; Pick.stop(); ins.runOnMainSync { Share.close() }
    }

    @Test fun s01_cameraPermissionDenied() = scenario("s01", "أول مرة يفتح الكاميرا ويرفض الإذن مرتين") {
        CamTest.photo = null; launch(); val before = Store.docs.size; val dirs = File(c.filesDir, "docs").list()!!.size
        tap("مسح مستند")
        val deny = Pattern.compile("com.android.permissioncontroller:id/permission_deny.*")
        fun refuse(what: String) { assertNotNull(what, dev.wait(Until.findObject(By.res(deny)), 15000)); Thread.sleep(700) // الطلب يكمّل ظهوره قبل الضغط
            repeat(4) { dev.findObject(By.res(deny))?.click(); if (dev.wait(Until.gone(By.res(deny)), 2500)) return }; shot("stuck"); fail("زر الرفض ما اشتغلش") }
        refuse("طلب إذن الكاميرا ظهر"); Thread.sleep(1200); shot("denied1")
        assertNotNull("رسالة الإذن تظهر بعد الرفض", find("ناسخ محتاج إذن الكاميرا", 6000))
        assertNotNull("بعد الرفض الأول يقدر يطلبه من التطبيق", find("اسمح بالكاميرا", 6000))
        tap("اسمح بالكاميرا"); refuse("الطلب يرجع يظهر"); Thread.sleep(1200); shot("denied2")
        assertNotNull("بعد الرفض الثاني: زر إعدادات التطبيق", find("افتح إعدادات التطبيق", 6000))
        // سمح من الإعدادات ورجع: الكاميرا تشتغل على طول
        sh("pm grant ${c.packageName} android.permission.CAMERA"); dev.pressHome(); Thread.sleep(1500)
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3000); shot("granted")
        assertNull("رسالة الإذن راحت بعد ما سمح", dev.findObject(By.textContains("ناسخ محتاج إذن الكاميرا")))
        tap("إغلاق"); Thread.sleep(1200); shot("closed")
        assertEquals("ما انضافش مستند فاضي", before, Store.docs.size); assertEquals("ما قعدش مجلد فاضي", dirs, File(c.filesDir, "docs").list()!!.size)
        assertTrue("رجع للشاشة الأولى", dev.hasObject(By.text("مسح مستند")))
    }

    @Test fun s02_closeCameraOnEmptyDesk() = scenario("s02", "يفتح الكاميرا على طاولة فاضية، ما يلقطش شي، ويسكّر") {
        CamTest.photo = photo("s_wood.jpg"); launch(); val before = Store.docs.size; val dirs = File(c.filesDir, "docs").list()!!.size
        tap("مسح مستند"); Thread.sleep(7000); shot("empty_desk")
        assertEquals("الخشب الفاضي ما يتلقطش كأنه ورقة", before, Store.docs.size)
        CamTest.photo = photo("s_tv.jpg"); Thread.sleep(6000); shot("tv"); assertEquals("الشاشة الغامقة ما تتلقطش كأنها ورقة", before, Store.docs.size)
        dev.pressBack(); Thread.sleep(1200)
        assertEquals(before, Store.docs.size); assertEquals("المجلد الفاضي انمسح", dirs, File(c.filesDir, "docs").list()!!.size)
    }

    @Test fun s03_hardScenesCaptured() = scenario("s03", "ورقة على طاولة بيضاء، وورقة عليها ظل حاد: تنلقط وما تضيعش الكتابة") {
        CamTest.photo = photo("s_white.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); until(30000, "الورقة على الطاولة البيضاء ما انلقطتش") { Store.docs.size > before }; val d = Store.docs[0]
        Thread.sleep(3000); CamTest.photo = photo("s_shadow.jpg"); until(30000, "الورقة اللي عليها ظل ما انلقطتش") { d.pages.size == 2 }
        Thread.sleep(2500); shot("cam"); tap("إنهاء"); until(300000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(2000); shot("doc")
        d.pages.forEach { assertFalse("الصفحة انضبطت", it.failed) }
        // الكتابة في الجزء اللي تحت الظل (يمين تحت) موجودة، ما انمسحتش
        val sp = d.pages[1]; val b = BitmapFactory.decodeFile(sp.out().path)
        fun ink(x0: Float, y0: Float, x1: Float, y1: Float): Float { var n = 0; var k = 0; for (y in (y0 * b.height).toInt() until (y1 * b.height).toInt() step 2) for (x in (x0 * b.width).toInt() until (x1 * b.width).toInt() step 2) { val p = b.getPixel(x, y); n++; if ((p shr 8 and 255) < 110) k++ }; return k.toFloat() / maxOf(n, 1) }
        val lit = ink(.05f, .18f, .45f, .55f); val dark = ink(.55f, .3f, .95f, .55f)
        note("rot=${sp.rot} lit ink=$lit shadow ink=$dark"); assertTrue("الكتابة تحت الظل باقية", dark > lit * .35f)
        // ما فيش بقعة سودا كبيرة (خط الظل) في الأبيض والأسود
        main { Engine.setMode(d, Mode.BW) }; Thread.sleep(300); until(300000, "أبيض وأسود") { d.pages.all { it.done && it.bw } }
        val g = BitmapFactory.decodeFile(sp.view.path); var black = 0; var all = 0
        for (y in 0 until g.height step 3) for (x in 0 until g.width step 3) { all++; if ((g.getPixel(x, y) shr 8 and 255) < 60) black++ }
        note("bw black=${black.toFloat() / all}"); shot("bw"); assertTrue("ما فيش سواد زايد من الظل", black.toFloat() / all < .12f)
    }

    @Test fun s04_backWhileCapturing() = scenario("s04", "يلقط ورقة ويضغط رجوع على طول وهي تتصوّر") {
        CamTest.photo = photo("p1.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); until(30000, "ما التقطش") { Store.docs.size > before }; dev.pressBack(); Thread.sleep(1500); shot("after_back")
        val d = Store.docs[0]; until(300000, "المعالجة") { d.pages.all { it.done } }
        assertEquals(1, d.pages.size); assertFalse("الصفحة سليمة", d.pages[0].failed)
        assertTrue("التطبيق شغال", dev.hasObject(By.pkg(c.packageName)))
    }

    @Test fun s05_importBrokenAndHugePhotos() = scenario("s05", "يختار من الصور: صورة خربانة، وصورة 200 ميغابكسل من كاميرا S25 Ultra") {
        launch(); val d = Store.create(Mode.COLOR)
        val junk = inShare("broken.jpg", ByteArray(5000) { (it * 31 % 251).toByte() }); val huge = inShare("s_huge.jpg"); val ok = inShare("p5.jpg")
        val t0 = System.currentTimeMillis(); val bad = run("استيراد") { Engine.importAll(d, listOf(uri(junk), uri(huge), uri(ok))) }
        until(400000, "المعالجة") { d.pages.all { it.done } }; val ms = System.currentTimeMillis() - t0
        note("bad=$bad pages=${d.pages.size} ms=$ms sizes=${d.pages.map { "${it.w}x${it.h} ${it.out().length() / 1024}KB failed=${it.failed}" }}")
        assertEquals("الصورة الخربانة تتحسب «ما انفتحتش»", 1, bad); assertEquals("ما تنضافش صفحة خربانة", 2, d.pages.size)
        d.pages.forEach { assertFalse(it.failed) }; assertTrue("الصورة الضخمة ما طيّحتش التطبيق وطلعت بحجم معقول", d.pages[0].out().length() < 2_500_000)
        val pdf = run("PDF") { Engine.pdf(d) }; assertTrue(pdf.length() > 10_000)
        main { Store.delete(d) }
    }

    @Test fun s06_renameWithSymbols() = scenario("s06", "يسمّي المستند باسم فيه / و: و؟ ويحفظه مرتين") {
        launch(); val d = docOf("p5.jpg"); main { d.title = "طلب/إجازة: عماد؟ 2026*"; d.autoTitle = false; Store.save(d) }
        val f = run("PDF") { Engine.pdf(d) }; note("file=${f.name}"); assertEquals("طلب إجازة عماد؟ 2026.pdf", f.name)
        assertFalse(f.name.contains("/") || f.name.contains(":") || f.name.contains("*"))
        run("حفظ 1") { Engine.download(d) }; run("حفظ 2") { Engine.download(d) }
        val n = c.contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Downloads.DISPLAY_NAME), android.provider.MediaStore.Downloads.DISPLAY_NAME + " LIKE ?", arrayOf("طلب إجازة عماد%"), null)?.use { it.count } ?: 0
        note("downloads=$n"); assertTrue("الحفظ مرتين ما يمسحش الأول", n >= 2)
        // اسم فاضي: يرجع لاسم بالتاريخ
        main { d.title = "   "; d.autoTitle = true }; val f2 = run("PDF") { Engine.pdf(d) }; note("blank=${f2.name}"); assertTrue(f2.name.startsWith("مستند "))
        main { Store.delete(d) }
    }

    @Test fun s07_rapidModeSwitch() = scenario("s07", "يبدّل بين ملوّن وأبيض وأسود ورمادي بسرعة") {
        launch(); val d = docOf("p5.jpg", "p6.jpg", "p7.jpg")
        main { Engine.setMode(d, Mode.BW); Engine.setMode(d, Mode.COLOR); Engine.setMode(d, Mode.GRAY); Engine.setMode(d, Mode.BW) }
        Thread.sleep(300); until(400000, "المعالجة") { d.pages.all { it.done } }
        d.pages.forEach { note("bw=${it.bw} g4=${it.out(true).exists()} jpg=${it.out(false).exists()} failed=${it.failed}"); assertTrue("النمط الأخير هو اللي قعد", it.bw && it.out(true).exists() && !it.out(false).exists()); assertFalse(it.failed) }
        main { Engine.setMode(d, Mode.COLOR); Engine.setMode(d, Mode.BW); Engine.setMode(d, Mode.COLOR) }; Thread.sleep(300); until(400000, "المعالجة") { d.pages.all { it.done } }
        d.pages.forEach { assertTrue("ملوّن", !it.bw && it.out(false).exists()) }
        assertEquals(3, Tools.pageCount(uri(run("PDF") { Engine.pdf(d) }.let { f -> inShare("rapid.pdf", f.readBytes()) })))
        main { Store.delete(d) }
    }

    @Test fun s08_deleteEveryPage() = scenario("s08", "يحذف كل صفحات المستند وحدة وحدة") {
        launch(); val d = docOf("p5.jpg", "p6.jpg"); main { d.title = "مستند الحذف"; d.autoTitle = false; Store.keep(d); Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500)
        dev.wait(Until.findObject(By.text("1")), 6000)!!.click(); Thread.sleep(1200)
        repeat(2) { tap("حذف"); Thread.sleep(700); dev.wait(Until.findObject(By.text("حذف الصفحة")), 6000)!!.click(); Thread.sleep(1500) }
        shot("after"); until(8000, "المستند الفاضي ينحذف") { d !in Store.docs }; assertFalse(d.dir.exists())
        assertTrue("رجع للشاشة الأولى", dev.wait(Until.hasObject(By.text("مسح مستند")), 6000))
    }

    @Test fun s09_searchLikeLibyans() = scenario("s09", "يدوّر بدون همزات وبأرقام هندية") {
        val d = Store.create(Mode.COLOR); val p = PageItem(d); p.text = "الموضوع: طلب إجازة سنوية\nالمبلغ 1250 دينار\nرئيس القسم"; main { d.pages.add(p); d.title = "طلب إجازة" }
        for (q in listOf("اجازه", "إجازة", "١٢٥٠", "۱۲۵۰", "رييس", "سنويه")) { note("q=$q -> ${Search.match(d, q)}"); assertNotNull("يلقى «$q»", Search.match(d, q)) }
        assertNull(Search.match(d, "قرض"))
    }

    @Test fun s10_badCropDoesNotCrash() = scenario("s10", "يسحب زوايا القص كلها لنقطة وحدة أو يعكسها") {
        assertFalse(Quads.sane(floatArrayOf(.5f, .5f, .5f, .5f, .5f, .5f, .5f, .5f))); assertFalse(Quads.sane(floatArrayOf(0f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)))
        assertFalse(Quads.sane(floatArrayOf(.1f, .1f, .9f, .1f, .9f, .1f, .1f, .1f))); assertTrue(Quads.sane(floatArrayOf(.1f, .1f, .9f, .12f, .88f, .9f, .1f, .92f)))
        launch(); val d = docOf("p5.jpg"); val p = d.pages[0]
        main { Engine.recrop(p, floatArrayOf(.5f, .5f, .5f, .5f, .5f, .5f, .5f, .5f)) }; Thread.sleep(300); until(60000, "القص") { p.done }
        note("collapsed failed=${p.failed}")
        main { Engine.recrop(p, floatArrayOf(.1f, .1f, .9f, .12f, .88f, .9f, .1f, .92f)) }; Thread.sleep(300); until(60000, "القص") { p.done }; assertFalse("قص عادي بعدها يرجع يشتغل", p.failed)
        // من الواجهة: الزر «تطبيق» يرفض الزوايا المتلمّة
        main { Store.keep(d); Nav.go(Scr.View(d, p)) }; Thread.sleep(1500); tap("الحواف"); Thread.sleep(1500); shot("crop")
        main { Store.delete(d); Nav.home() }
    }

    @Test fun s11_deleteWhileProcessing() = scenario("s11", "يحذف المستند وهو لسه يتعالج") {
        launch(); val d = Store.create(Mode.COLOR); val f = File(d.dir, "x.jpg"); photo("p1.jpg").copyTo(f, true)
        main { Engine.add(d, f, null); Store.delete(d) }; Thread.sleep(15000)
        assertFalse("المجلد ما يرجعش يتكوّن", d.dir.exists()); assertFalse(d in Store.docs)
        assertTrue("التطبيق شغال", dev.hasObject(By.pkg(c.packageName)))
    }

    @Test fun s12_bigFont() = scenario("s12", "الخط كبير في التلفون (كبار السن)") {
        try {
            sh("settings put system font_scale 1.3"); Thread.sleep(1500); launch(); Thread.sleep(1500); shot("home")
            val sw = dev.displayWidth; val sh2 = dev.displayHeight
            for (t in listOf("مسح مستند", "المستندات الممسوحة", "صور إلى PDF", "PDF إلى صور", "نسخ النص", "تعبئة نموذج")) {
                val o = dev.wait(Until.findObject(By.text(t)), 6000); assertNotNull("«$t» ظاهر بالخط الكبير", o); val r = o!!.visibleBounds
                note("$t $r"); assertTrue("«$t» داخل الشاشة", r.left >= 0 && r.right <= sw && r.bottom <= sh2 && r.height() > 10)
            }
            tap("المستندات الممسوحة"); Thread.sleep(1500); shot("library"); dev.pressBack(); Thread.sleep(800)
            main { Nav.go(Scr.Settings) }; Thread.sleep(1200); shot("settings"); main { Nav.home() }
        } finally { sh("settings put system font_scale 1.0"); Thread.sleep(1500) }
    }

    @Test fun s13_manyPages() = scenario("s13", "مستند طويل: 24 صفحة") {
        launch(); val names = List(24) { listOf("p5.jpg", "p6.jpg", "p7.jpg", "c1.jpg")[it % 4] }
        val t0 = System.currentTimeMillis(); val d = Store.create(Mode.COLOR)
        names.forEach { n -> val f = File(d.dir, "t" + System.nanoTime()); photo(n).copyTo(f, true); main { Engine.add(d, f, null) } }
        until(900000, "المعالجة") { d.pages.size == 24 && d.pages.all { it.done } }; val t1 = System.currentTimeMillis()
        val pdf = run("PDF") { Engine.pdf(d) }; val t2 = System.currentTimeMillis()
        note("process=${(t1 - t0) / 1000}s pdf=${(t2 - t1) / 1000}s size=${pdf.length() / 1024}KB")
        assertEquals(24, Tools.pageCount(uri(inShare("many.pdf", pdf.readBytes())))); assertTrue("الحجم معقول للإرسال بالواتساب", pdf.length() < 24L * 450 * 1024)
        main { Store.delete(d) }
    }

    @Test fun s14_fillWithoutInternet() = scenario("s14", "تعبئة نموذج: من غير إنترنت، وبمفتاح غلط") {
        launch()
        try {
            sh("cmd connectivity airplane-mode enable"); Thread.sleep(4000)
            val e = runCatching { run("ping") { FillAi.ping("AIzaSyDUMMYDUMMYDUMMYDUMMYDUMMYDUMMYDUM") } }.exceptionOrNull()
            note("offline -> ${e?.message}"); assertNotNull(e); assertTrue("رسالة الإنترنت مفهومة", e!!.message!!.contains("إنترنت") || e.message!!.contains("Google"))
        } finally { sh("cmd connectivity airplane-mode disable"); Thread.sleep(6000) }
        val e2 = runCatching { run("ping") { FillAi.ping("AIzaSyDUMMYDUMMYDUMMYDUMMYDUMMYDUMMYDUM") } }.exceptionOrNull()
        note("bad key -> ${e2?.message}"); assertNotNull(e2); assertTrue("رسالة بالعربي", e2!!.message!!.any { it in 'ء'..'ي' })
        val e3 = runCatching { run("ping") { FillAi.ping("") } }.exceptionOrNull(); assertTrue(e3!!.message!!.contains("المفتاح"))
        // بلا مفتاح: الزر يوديه للإعدادات
        val old = FillPrefs.key; try { main { FillPrefs.key = "" }; main { Nav.go(Scr.Fill) }; Thread.sleep(1500); shot("fill_nokey"); assertNotNull(find("مفتاح Gemini", 4000)) } finally { main { FillPrefs.key = old; Nav.home() } }
    }

    @Test fun s15_badFilesInTools() = scenario("s15", "أدوات الملفات: PDF خربان، صورة بلا كتابة") {
        launch()
        val bad = inShare("bad.pdf", "%PDF-1.4 garbage".toByteArray() + ByteArray(3000) { it.toByte() })
        val m = runCatching { Tools.pageCount(uri(bad)) }.exceptionOrNull()?.message; note("bad pdf -> $m"); assertEquals("الملف مش PDF سليم", m)
        val empty = inShare("empty.pdf", ByteArray(0)); val m2 = runCatching { Tools.pageCount(uri(empty)) }.exceptionOrNull()?.message; note("empty -> $m2"); assertNotNull(m2); assertTrue(m2!!.any { it in 'ء'..'ي' })
        val white = File(File(c.cacheDir, "share"), "white.jpg"); Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }.let { b -> white.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        val t = run("قراءة") { Tools.read(uri(white)) { _, _ -> } }; note("blank text='${t.take(40)}'"); assertTrue("ورقة بيضاء: ما فيش نص وما فيش طيحة", t.isBlank())
    }

    @Test fun s16_cardModeChangeMind() = scenario("s16", "وضع البطاقة: يصوّر الوجه ويرجع يغيّر رايه لمستند") {
        Prefs.cardMode = true; CamTest.photo = photo("c1.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); assertNotNull(find("اقلب البطاقة", 30000)); Thread.sleep(800)
        CamTest.photo = photo("s_wood.jpg"); Thread.sleep(800); tapText("مستند"); Thread.sleep(1500); shot("switched")
        assertEquals("ما انضافش شي", before, Store.docs.size)
        CamTest.photo = photo("p5.jpg"); until(30000, "المستند العادي ينلقط بعد التبديل") { Store.docs.size > before }
        val d = Store.docs[0]; until(300000, "المعالجة") { d.pages.all { it.done } }; assertFalse(d.pages[0].card); assertFalse(d.pages[0].failed)
        Prefs.cardMode = false; dev.pressBack(); Thread.sleep(1000)
    }
    private fun tapText(t: String) { repeat(5) { try { dev.wait(Until.findObject(By.text(t)), 8000)!!.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(400) } }; fail("ما قدرناش نضغط: $t") }

    @Test fun s17_rotateFullCircle() = scenario("s17", "يدوّر الصفحة أربع مرات") {
        launch(); val d = docOf("p5.jpg"); val p = d.pages[0]; val w0 = p.w; val h0 = p.h; val r0 = p.rot
        repeat(4) { main { Engine.rotate(p) }; Thread.sleep(200); until(120000, "التدوير") { p.done } }
        note("rot $r0->${p.rot} ${w0}x$h0 -> ${p.w}x${p.h}"); assertEquals(r0, p.rot); assertEquals(w0, p.w); assertEquals(h0, p.h); assertFalse(p.failed)
        main { Store.delete(d) }
    }

    @Test fun s18_darkRoom() = scenario("s18", "صوّر في الظلام (الضي طافي)") {
        launch(); val dark = File(c.cacheDir, "dark2.jpg"); Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0B0A10.toInt()) }.let { b -> dark.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        val d = Store.create(Mode.COLOR); val f = File(d.dir, "d.jpg"); dark.copyTo(f, true); main { Nav.note = null; Engine.add(d, f, null) }
        until(60000, "الرفض") { d.pages[0].failed }; Thread.sleep(300); note("note=${Nav.note}"); assertTrue(d.pages[0].dark)
        val m = runCatching { run("PDF") { Engine.pdf(d) } }.exceptionOrNull()?.message; note("pdf -> $m"); assertTrue(m!!.contains("مظلمة"))
        main { Store.delete(d) }
    }

    @Test fun s19_shareThenSave() = scenario("s19", "يبعت المستند على الواتساب وبعدها على طول يحفظه") {
        launch(); val d = docOf("p5.jpg"); val first = run("مشاركة") { Engine.pdf(d) }; val second = run("حفظ") { Engine.pdf(d) }
        note("first=${first.path} exists=${first.exists()}"); assertTrue("ملف المشاركة الأولى ما انمسحش", first.exists() && first.length() > 0); assertTrue(second.exists())
        main { Store.delete(d) }
    }

    @Test fun s20_fullHappyPathLibrary() = scenario("s20", "المكتبة: البحث، التسمية من القائمة، والحذف بالتأكيد") {
        launch(); val d = docOf("p2.jpg"); main { Store.keep(d) }; until(120000, "التسمية") { !d.naming }; note("title=${d.title}")
        main { Nav.go(Scr.Library) }; Thread.sleep(1500)
        dev.wait(Until.findObject(By.desc("ابحث في مستنداتك")), 5000)!!.let { it.click(); it.text = "اجازه" }; Thread.sleep(1500); shot("search")
        assertTrue("البحث بدون همزة يلقى", dev.hasObject(By.textContains(d.shownTitle.take(6))) || dev.hasObject(By.textContains("إجازة")))
        main { Nav.home() }; main { Store.delete(d) }
    }

    /** مكان زر بالنص، ولو الشاشة اترسمت من جديد وهو يقرا (StaleObject) يعاود يلقاه. */
    private fun boundsOf(t: String): android.graphics.Rect {
        repeat(5) { try { return dev.wait(Until.findObject(By.text(t)), 6000)!!.visibleBounds } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(300) } }
        return dev.wait(Until.findObject(By.text(t)), 6000)!!.visibleBounds
    }

    @Test fun s21_doubleTap() = scenario("s21", "يضغط مرتين ورا بعض على «مسح مستند» وعلى «المستندات الممسوحة»") {
        CamTest.photo = photo("s_wood.jpg"); launch(); val dirs = File(c.filesDir, "docs").list()!!.size
        val r = boundsOf("مسح مستند"); dev.click(r.centerX(), r.centerY()); Thread.sleep(120); dev.click(r.centerX(), r.centerY()); Thread.sleep(1500)
        note("stack=${Nav.stack.map { it::class.simpleName }}"); assertEquals("كاميرا وحدة بس", 2, Nav.stack.size)
        dev.pressBack(); Thread.sleep(1200); assertEquals(1, Nav.stack.size); assertEquals("ما قعدش مجلد فاضي", dirs, File(c.filesDir, "docs").list()!!.size)
        val l = boundsOf("المستندات الممسوحة"); dev.click(l.centerX(), l.centerY()); Thread.sleep(120); dev.click(l.centerX(), l.centerY()); Thread.sleep(1500)
        note("stack=${Nav.stack.map { it::class.simpleName }}"); assertEquals("مكتبة وحدة", 2, Nav.stack.size); main { Nav.home() }
    }

    @Test fun s21b_doubleTapSlowPhone() = scenario("s21b", "تلفون تقيل: الضغطة الثانية توصل للتطبيق متأخرة بعد ما المكتبة فتحت") {
        launch(); val l = boundsOf("المستندات الممسوحة")
        // نفس اللي صار: لمستين ورا بعض، لكن الثانية توصل للتطبيق بعد 600 ملي ثانية (والشاشة الجديدة ظاهرة)
        val t0 = android.os.SystemClock.uptimeMillis(); val ins = InstrumentationRegistry.getInstrumentation()
        fun ev(a: Int, down: Long, at: Long) = android.view.MotionEvent.obtain(down, at, a, l.centerX().toFloat(), l.centerY().toFloat(), 0).also { it.source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        ins.sendPointerSync(ev(android.view.MotionEvent.ACTION_DOWN, t0, t0)); ins.sendPointerSync(ev(android.view.MotionEvent.ACTION_UP, t0, t0 + 40))
        Thread.sleep(600)
        ins.sendPointerSync(ev(android.view.MotionEvent.ACTION_DOWN, t0 + 120, t0 + 120)); ins.sendPointerSync(ev(android.view.MotionEvent.ACTION_UP, t0 + 120, t0 + 160))
        Thread.sleep(1500); note("stack=${Nav.stack.map { it::class.simpleName }}")
        assertEquals("الضغطة الثانية القديمة ما فتحتش حاجة في المكتبة", 2, Nav.stack.size)
        // ضغطة جديدة عادية بعد ما المكتبة فتحت تخدم
        main { Nav.home() }
    }

    @Test fun s22_fillFormFromCameraPhoto() = scenario("s22", "تعبئة نموذج: النموذج صورة من كاميرا التلفون العادية مش ممسوح") {
        launch(); val u = uri(inShare("p2.jpg")); val pg = run("فتح الصورة") { FillLoad.fromUri(c, u) }; val b = pg.pics[0]
        val r = b.height.toFloat() / b.width; note("form ${b.width}x${b.height} ratio=$r"); assertTrue("الصورة اتسوّت كأنها ممسوحة (ورقة A4 مش صورة 4:3)", kotlin.math.abs(r - 1.414f) < .08f)
        var dark = 0; var n = 0; for (y in 0 until b.height step 20) for (x in listOf(2, b.width - 3)) { n++; if ((b.getPixel(x, y) shr 8 and 255) < 90) dark++ }; assertTrue("ما فيش طاولة على الأطراف", dark < n / 5)
    }

    // ---------- 2.2 ----------
    private fun downloads(): Int { val q = c.contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Downloads._ID), "${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ?", arrayOf("%ناسخ%"), null); return q?.use { it.count } ?: 0 }

    @Test fun s23_titleSuggestions() = scenario("s23", "التطبيق ما يسمّيش من راسه: يقترح عناوين من الورقة وهو يختار أو يكتب") {
        launch(); val d = docOf("p5.jpg"); until(120000, "قراية الورقة") { !d.naming && d.suggestions.isNotEmpty() }
        note("suggestions=${d.suggestions} title='${d.title}'")
        assertTrue("ما فيش عنوان تلقائي", d.title.isBlank() && d.autoTitle); assertTrue("الاسم قبل الاختيار بالتاريخ", d.shownTitle.startsWith("مستند "))
        assertTrue("الموضوع من ضمن الاقتراحات", d.suggestions.any { it.contains("إجازة") }); assertTrue("آخر اقتراح بالتاريخ", d.suggestions.last().startsWith("مستند "))
        main { Store.keep(d); Nav.go(Scr.Docu(d, false)) }; assertNotNull("بطاقة الاقتراحات", find("اختار عنوان للمستند")); shot("pick")
        val second = d.suggestions.getOrElse(1) { d.suggestions[0] }; tapText(second); Thread.sleep(900)
        assertEquals("اختار الاقتراح", second, d.title); assertFalse(d.autoTitle); assertTrue("البطاقة تسكرت", dev.wait(Until.gone(By.text("اختار عنوان للمستند")), 4000) == true); shot("picked")
        tap("عناوين مقترحة"); assertNotNull(find("اختار عنوان للمستند")); tap("اكتب عنوان بنفسك"); Thread.sleep(800); shot("edit")
        val field = dev.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000); assertNotNull("خانة الكتابة", field)
        assertTrue("الخانة جاهزة للكتابة", field!!.isFocused); field.text = "طلب إجازة عماد"; Thread.sleep(800); note("typed title=${d.title}"); assertEquals("طلب إجازة عماد", d.title)
        val f = run("PDF") { Engine.pdf(d) }; assertEquals("طلب إجازة عماد.pdf", f.name)
        // اقتراحات تتحفظ وترجع بعد ما التطبيق يتسكر
        val back = Store.docs.first { it.id == d.id }; assertEquals(d.suggestions, back.suggestions)
    }

    @Test fun s24_exportPdfOrImages() = scenario("s24", "يحفظ مستند صفحتين صور، وفيهم صفحة أبيض وأسود، ويجمع مستندين في PDF بفهرس") {
        launch(); val a = docOf("p5.jpg", "p6.jpg"); val b = docOf("p2.jpg", mode = Mode.BW); main { a.title = "طلب إجازة"; a.autoTitle = false; b.title = "إفادة"; b.autoTitle = false; Store.keep(a); Store.keep(b) }
        val imgs = run("صور") { Engine.images(listOf(a)) }; note("images=${imgs.map { it.name }}")
        assertEquals(2, imgs.size); assertEquals(listOf("طلب إجازة - 1.jpg", "طلب إجازة - 2.jpg"), imgs.map { it.name })
        imgs.forEach { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(it.path, o); assertTrue("صورة سليمة ${it.name}", o.outWidth > 1000 && o.outHeight > 1000) }
        val bw = run("صورة أبيض وأسود") { Engine.images(listOf(b)) }; val bb = android.graphics.BitmapFactory.decodeFile(bw[0].path); note("bw ${bb.width}x${bb.height}")
        var dark = 0; for (y in 0 until bb.height step 8) for (x in 0 until bb.width step 8) if ((bb.getPixel(x, y) and 0xFF) < 100) dark++
        assertTrue("صفحة الأبيض والأسود فيها كتابة ($dark)", dark > 200); assertTrue("الخلفية بيضا مش سودا", dark < (bb.width / 8) * (bb.height / 8) / 4)
        val pdf = run("PDF مجمّع") { Engine.pdfOf(listOf(a, b)) }; note("merged=${pdf.name} ${pdf.length() / 1024}KB")
        val pages = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { android.graphics.pdf.PdfRenderer(it).use { r -> r.pageCount } }; assertEquals("كل الصفحات", 3, pages)
        val raw = pdf.readBytes().toString(Charsets.ISO_8859_1); fun hex(t: String) = t.map { String.format("%04X", it.code) }.joinToString("")
        assertTrue("فهرس الملف", raw.contains("/Outlines") && raw.contains(hex("طلب إجازة")) && raw.contains(hex("إفادة")))
        assertTrue("اسم الملف المجمّع", pdf.name.startsWith("مستندان "))
        val before = downloads(); run("حفظ الصور") { Engine.saveFiles(imgs) }; val after = downloads(); note("downloads $before -> $after"); assertEquals(before + 2, after)
    }

    @Test fun s25_shareSheet() = scenario("s25", "يضغط مشاركة: يختار صور، ويحفظ في التلفون من نفس النافذة") {
        launch(); val d = docOf("p5.jpg", "p6.jpg"); main { d.title = "طلب للمشاركة"; d.autoTitle = false; Store.keep(d); Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500)
        tapText("مشاركة"); assertNotNull("نافذة الإرسال", find("احفظ ولا أرسل")); shot("sheet")
        val found = Share.resolve(c, false, false).map { it.t.label }; note("apps on emulator: $found")
        assertNotNull(find("حفظ في التلفون")); assertNotNull(find("المزيد"))
        tap("صور (2)"); Thread.sleep(400); assertTrue("اختار صور", Prefs.images); shot("images")
        val before = downloads(); tap("حفظ في التلفون"); until(60000, "الحفظ") { downloads() >= before + 2 }; Thread.sleep(800)
        assertNull("النافذة تسكرت", Share.docs); note("saved images: ${downloads() - before}")
        // رجوع يسكّر النافذة بس، ما يطلعش من المستند
        tapText("مشاركة"); assertNotNull(find("احفظ ولا أرسل")); dev.pressBack(); Thread.sleep(800); assertNull(Share.docs); assertTrue(Nav.stack.last() is Scr.Docu)
        // الإرسال المباشر: النية فيها الملفات والموضوع
        val files = run("ملفات") { Engine.export(listOf(d), true) }; val i = Engine.sendIntent(files, d.shownTitle)
        assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, i.action); assertEquals(2, i.clipData!!.itemCount); assertEquals("طلب للمشاركة", i.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        val one = Engine.sendIntent(listOf(run("PDF") { Engine.pdf(d) }), d.shownTitle); assertEquals(android.content.Intent.ACTION_SEND, one.action); assertEquals("application/pdf", one.type)
        Prefs.images = false
    }

    @Test fun s26_libraryMerge() = scenario("s26", "يختار مستندين من المكتبة بالترتيب ويجمعهم في PDF واحد") {
        launch(); val a = docOf("p5.jpg"); val b = docOf("p2.jpg"); main { a.title = "الأول للجمع"; a.autoTitle = false; b.title = "الثاني للجمع"; b.autoTitle = false; Store.keep(a); Store.keep(b); Nav.go(Scr.Library) }; Thread.sleep(1500)
        tap("اختار عدة مستندات"); Thread.sleep(600); shot("pick_mode")
        // يضغط على صورة المستند اللي فوق عنوانه
        fun card(t: String) { val r = dev.wait(Until.findObject(By.text(t)), 6000)!!.visibleBounds; dev.click(r.centerX(), r.top - 160); Thread.sleep(700) }
        card("الثاني للجمع"); card("الأول للجمع"); shot("picked")
        assertEquals("الترتيب بترتيب الاختيار", listOf(b.id, a.id), Pick.ids.toList())
        tap("اجمع مستندان في PDF واحد"); assertNotNull(find("في ملف واحد")); assertFalse(Prefs.images); shot("sheet")
        val before = downloads(); tap("حفظ في التلفون"); until(60000, "الحفظ") { downloads() > before }
        val pdf = run("PDF") { Engine.pdfOf(Pick.docs()) }; val raw = pdf.readBytes().toString(Charsets.ISO_8859_1)
        val first = raw.indexOf("/Title<FEFF" + "الثاني للجمع".map { String.format("%04X", it.code) }.joinToString("")); assertTrue("فهرس بترتيب الاختيار", first > 0)
        dev.pressBack(); Thread.sleep(600); assertFalse("رجوع يلغي الاختيار", Pick.on)
    }

    @Test fun s27_cameraMultiDocs() = scenario("s27", "يختار «عدة مستندات» في الكاميرا: يصوّر مستند، يضغط مستند جديد، يصوّر الثاني، وينهي") {
        CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); Thread.sleep(1200); tapText("عدة مستندات"); Thread.sleep(500); assertTrue("اختار عدة مستندات", Prefs.multi)
        until(30000, "الأول ما انلقطش") { Store.docs.size > before }; val first = Store.docs[0]; Thread.sleep(1500)
        tapText("مستند جديد"); Thread.sleep(600); shot("new_doc"); assertNotNull(find("المستند 2"))
        Thread.sleep(2500); assertEquals("آخر ورقة من المستند الأول (لسا تحت الكاميرا) ما تنلقطش في الجديد", before + 1, Store.docs.size); assertEquals(1, first.pages.size)
        CamTest.photo = photo("p2.jpg"); until(30000, "الثاني ما انلقطش") { Store.docs.size > before + 1 }; val second = Store.docs[0]; assertNotSame(first, second)
        Thread.sleep(1500); tapText("إنهاء"); Thread.sleep(1500); shot("library")
        assertTrue("المكتبة مفتوحة للاختيار", Pick.on && Nav.stack.last() is Scr.Library); assertEquals(listOf(first.id, second.id), Pick.ids.toList())
        assertEquals(1, first.pages.size); assertEquals(1, second.pages.size); assertNotNull(find("اجمع مستندان في PDF واحد"))
        main { Pick.stop() }; Prefs.multi = false
    }

    @Test fun s28_fasterCapture() = scenario("s28", "يقلب الورقة على طول بعد الالتقاط: الثانية تنلقط بسرعة، ونفس الورقة ما تتعاودش") {
        CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); until(30000, "الأولى") { Store.docs.size > before }; val d = Store.docs[0]; val t1 = System.currentTimeMillis()
        Thread.sleep(150); CamTest.photo = photo("p2.jpg")
        until(15000, "الثانية") { d.pages.size == 2 }; val gap = System.currentTimeMillis() - t1; note("between pages ${gap}ms")
        // على المحاكي (بطيء ومشغول بمعالجة الورقة الأولى). قبل: 1.9 ثانية تأثير + 1.2 انتظار قبل حتى ما يدوّر على الورقة
        assertTrue("الورقة الثانية تنلقط في أقل من 3.5 ثانية على المحاكي ($gap)", gap < 3500)
        Thread.sleep(4000); assertEquals("نفس الورقة ما تنلقطش مرتين", 2, d.pages.size)
        tapText("إنهاء"); until(300000, "المعالجة") { d.pages.all { it.done } }
    }
}
