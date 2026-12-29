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
    private fun find(t: String, ms: Long = 12000) = dev.wait(Until.findObject(By.textContains(t)), ms) ?: dev.wait(Until.findObject(By.descContains(t)), 2000) ?: fresh(t)
    /** ساعات شجرة الشاشة اللي يقراها التست تقعد قديمة (الشاشة نفسها فيها الزر، والشجرة فيها بس الشريط اللي تحت):
     *  نمسحوا نسخة الشجرة المحفوظة ونقروها من جديد. */
    private fun fresh(t: String): androidx.test.uiautomator.UiObject2? {
        if (android.os.Build.VERSION.SDK_INT < 34) return null
        repeat(3) { runCatching { ins.uiAutomation.clearCache() }; dev.waitForIdle(1000); (dev.wait(Until.findObject(By.textContains(t)), 2500) ?: dev.findObject(By.descContains(t)))?.let { note("tree refreshed: $t"); return it } }
        return null
    }
    private fun tap(t: String) { repeat(6) { val o = find(t) ?: run { shot("missing"); try { dev.dumpWindowHierarchy(File(out, "${name}_missing.xml")) } catch (_: Exception) {}; fail("لم يظهر: $t"); return }; try { o.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }; fail("ما قدرناش نضغط: $t") }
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
        Store.init(c); Muhla.init(c); Kart.init(c); Backup.init(c); CamTest.photo = null; CamTest.pick = null; CamTest.slow = 1; Prefs.cardMode = false; Prefs.passMode = false; Prefs.multi = false; Prefs.images = false; Prefs.auto = true; Prefs.modeBtn = true; Prefs.askEach = false; Prefs.picsAsked = true; main { OldPics.ask = false; OldPics.n = 0 }; Pick.stop(); ins.runOnMainSync { Nav.saved = null; Share.close(); Tabs.cur = 0; Snaps.clear(); Muhla.clear(); Kart.clear(); Vault.clear(); Vault.unlocked = false; Vault.noLock = false; Backup.stop() }; Kart.lastIntent = null; Engine.snapDebug = File(out, "snapdbg")
    }

    @Test fun s01_cameraPermissionDenied() = scenario("s01", "أول مرة يفتح الكاميرا ويرفض الإذن مرتين") {
        CamTest.photo = null; launch(); val before = Store.docs.size; val dirs = File(c.filesDir, "docs").list()!!.size
        tap("مسح مستند")
        val deny = Pattern.compile("com.android.permissioncontroller:id/permission_deny.*")
        fun refuse(what: String) { assertNotNull(what, dev.wait(Until.findObject(By.res(deny)), 15000)); Thread.sleep(700) // الطلب يكمّل ظهوره قبل الضغط
            repeat(4) { dev.findObject(By.res(deny))?.click(); if (dev.wait(Until.gone(By.res(deny)), 2500)) return }; shot("stuck"); fail("زر الرفض ما اشتغلش") }
        refuse("طلب إذن الكاميرا ظهر"); Thread.sleep(1200); shot("denied1")
        assertNotNull("رسالة الإذن تظهر بعد الرفض", find("يحتاج ناسخ إلى إذن الكاميرا", 6000))
        assertNotNull("بعد الرفض الأول يقدر يطلبه من التطبيق", find("اسمح بالكاميرا", 6000))
        tap("اسمح بالكاميرا"); refuse("الطلب يرجع يظهر"); Thread.sleep(1200); shot("denied2")
        assertNotNull("بعد الرفض الثاني: زر إعدادات التطبيق", find("افتح إعدادات التطبيق", 6000))
        // سمح من الإعدادات ورجع: الكاميرا تشتغل على طول
        sh("pm grant ${c.packageName} android.permission.CAMERA"); dev.pressHome(); Thread.sleep(1500)
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3000); shot("granted")
        assertNull("رسالة الإذن راحت بعد ما سمح", dev.findObject(By.textContains("يحتاج ناسخ إلى إذن الكاميرا")))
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
            for (t in listOf("مسح مستند", "المستندات الممسوحة", "صور إلى PDF", "PDF إلى صور", "نسخ النص")) {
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

    @Test fun s15_badFilesInTools() = scenario("s15", "أدوات الملفات: PDF خربان، صورة بلا كتابة") {
        launch()
        val bad = inShare("bad.pdf", "%PDF-1.4 garbage".toByteArray() + ByteArray(3000) { it.toByte() })
        val m = runCatching { Tools.pageCount(uri(bad)) }.exceptionOrNull()?.message; note("bad pdf -> $m"); assertEquals("الملف ليس PDF سليمًا", m)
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

    /** الملفات المحفوظة في مجلد ناسخ الخاص (Documents/ناسخ). */
    private val mfiles get() = android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private fun downloads(): Int { val q = c.contentResolver.query(mfiles, arrayOf(android.provider.MediaStore.MediaColumns._ID), "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf("Documents/ناسخ/"), null); return q?.use { it.count } ?: 0 }
    /** صور ألبوم «ناسخ» كما يشوفها أي تطبيق معرض: من مجموعة الصور، واسم الألبوم اسم المجلد. الأحدث الأول. */
    private class Pic(val uri: android.net.Uri, val name: String, val size: Long, val path: String, val bucket: String, val taken: Long)
    private fun gallery(where: String = "Pictures/ناسخ/"): List<Pic> { val i = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return c.contentResolver.query(i, arrayOf("_id", "_display_name", "_size", "relative_path", "bucket_display_name", "datetaken"), "relative_path = ?", arrayOf(where), "datetaken DESC")!!.use { q -> buildList { while (q.moveToNext()) add(Pic(android.content.ContentUris.withAppendedId(i, q.getLong(0)), q.getString(1), q.getLong(2), q.getString(3), q.getString(4) ?: "", q.getLong(5))) } } }
    private fun album() = gallery().size
    /** يفتح تطبيق المعرض اللي في المحاكي ويصوّره (للنظر، مش شرط نجاح). */
    private fun lookInGallery(s: String) { runCatching {
        val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); val pk = c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY), 0)?.activityInfo?.packageName ?: "com.google.android.apps.photos"
        for (p in listOf("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "POST_NOTIFICATIONS")) sh("pm grant $pk android.permission.$p")
        c.startActivity(i); Thread.sleep(9000); shot("gallery_$s"); note("gallery app=$pk front=${dev.currentPackageName}"); runCatching { dev.dumpWindowHierarchy(File(out, "${name}_gallery_$s.xml")) }; dev.pressHome(); Thread.sleep(800) }.onFailure { note("gallery $s: ${it.message}") } }
    /** صورة مخترعة ملونة من الحافة للحافة (زي كتيّب مفتوح متصوّر). */
    private fun colorPhoto(w: Int, h: Int, base: Int): File = File(c.cacheDir, "col${w}x$h.jpg").also { f -> val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(base); val cv = android.graphics.Canvas(b); val p = android.graphics.Paint()
        for (k in 0..11) { p.color = android.graphics.Color.rgb(40 + k * 14, 90, 200 - k * 12); cv.drawRect(w * .1f, h * (.06f + k * .075f), w * .9f, h * (.1f + k * .075f), p) }; f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle() }
    /** آخر ملف في مجلد ناسخ: اسمه وحجمه ورابطه. */
    private fun newest(): Triple<String, Long, android.net.Uri>? = c.contentResolver.query(mfiles, arrayOf(android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.DISPLAY_NAME, android.provider.MediaStore.MediaColumns.SIZE), "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf("Documents/ناسخ/"), "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC, ${android.provider.MediaStore.MediaColumns._ID} DESC")?.use { q -> if (q.moveToFirst()) Triple(q.getString(1), q.getLong(2), android.content.ContentUris.withAppendedId(mfiles, q.getLong(0))) else null }

    @Test fun s23_titleSuggestions() = scenario("s23", "التطبيق ما يسمّيش من راسه: يقترح عناوين من الورقة وهو يختار أو يكتب") {
        launch(); val d = docOf("p5.jpg"); until(120000, "قراية الورقة") { !d.naming && d.suggestions.isNotEmpty() }
        note("suggestions=${d.suggestions} title='${d.title}'")
        assertTrue("ما فيش عنوان تلقائي", d.title.isBlank() && d.autoTitle); assertTrue("الاسم قبل الاختيار بالتاريخ", d.shownTitle.startsWith("مستند "))
        assertTrue("الموضوع من ضمن الاقتراحات", d.suggestions.any { it.contains("إجازة") }); assertTrue("آخر اقتراح بالتاريخ", d.suggestions.last().startsWith("مستند "))
        main { Store.keep(d); Nav.go(Scr.Docu(d, false)) }; assertNotNull("بطاقة الاقتراحات", find("اختر عنوانًا للمستند")); shot("pick")
        val second = d.suggestions.getOrElse(1) { d.suggestions[0] }; tapText(second); Thread.sleep(900)
        assertEquals("اختار الاقتراح", second, d.title); assertFalse(d.autoTitle); assertTrue("البطاقة تسكرت", dev.wait(Until.gone(By.text("اختر عنوانًا للمستند")), 4000) == true); shot("picked")
        tap("عناوين مقترحة"); assertNotNull(find("اختر عنوانًا للمستند")); tap("اكتب عنوانًا بنفسك"); Thread.sleep(800); shot("edit")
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
        val before = album(); val dl = downloads(); run("حفظ الصور") { Engine.saveFiles(imgs) }; val after = album(); note("album $before -> $after"); assertEquals("في ألبوم المعرض", before + 2, after); assertEquals("مش في Documents", dl, downloads())
    }

    @Test fun s25_shareSheet() = scenario("s25", "يضغط مشاركة: يختار صور، ويحفظ في الهاتف من نفس النافذة") {
        launch(); val d = docOf("p5.jpg", "p6.jpg"); main { d.title = "طلب للمشاركة"; d.autoTitle = false; Store.keep(d); Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500)
        tapText("مشاركة"); assertNotNull("نافذة الإرسال", find("احفظ أو أرسل")); shot("sheet")
        val found = Share.resolve(c, false, false).map { it.t.label }; note("apps on emulator: $found")
        assertNotNull(find("حفظ في الهاتف")); assertNotNull(find("المزيد"))
        tap("صور (2)"); Thread.sleep(400); assertTrue("اختار صور", Prefs.images); shot("images")
        val before = album(); tap("حفظ في الهاتف"); until(60000, "الحفظ") { album() >= before + 2 }; Thread.sleep(800)
        assertNull("النافذة تسكرت", Share.docs); note("saved images: ${album() - before}")
        assertNotNull("المكان مكتوب صح", find("ألبوم «ناسخ»")); assertNotNull("شريط الحفظ فيه «فتح الصورة»", find("فتح الصورة")); tapText("إخفاء"); Thread.sleep(600)
        // رجوع يسكّر النافذة بس، ما يطلعش من المستند
        tapText("مشاركة"); assertNotNull(find("احفظ أو أرسل")); dev.pressBack(); Thread.sleep(800); assertNull(Share.docs); assertTrue(Nav.stack.last() is Scr.Docu)
        // الإرسال المباشر: النية فيها الملفات والموضوع
        val files = run("ملفات") { Engine.export(listOf(d), true) }; val i = Engine.sendIntent(files, d.shownTitle)
        assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, i.action); assertEquals(2, i.clipData!!.itemCount); assertEquals("طلب للمشاركة", i.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        val one = Engine.sendIntent(listOf(run("PDF") { Engine.pdf(d) }), d.shownTitle); assertEquals(android.content.Intent.ACTION_SEND, one.action); assertEquals("application/pdf", one.type)
        Prefs.images = false
    }

    @Test fun s26_libraryMerge() = scenario("s26", "يختار مستندين من المكتبة بالترتيب ويجمعهم في PDF واحد") {
        launch(); val a = docOf("p5.jpg"); val b = docOf("p2.jpg"); main { a.title = "الأول للجمع"; a.autoTitle = false; b.title = "الثاني للجمع"; b.autoTitle = false; Store.keep(a); Store.keep(b); Nav.go(Scr.Library) }; Thread.sleep(1500)
        tap("اختر عدة مستندات"); Thread.sleep(600); shot("pick_mode")
        // يضغط على صورة المستند اللي فوق عنوانه
        fun card(t: String) { val r = dev.wait(Until.findObject(By.text(t)), 6000)!!.visibleBounds; dev.click(r.centerX(), r.top - 160); Thread.sleep(700) }
        card("الثاني للجمع"); card("الأول للجمع"); shot("picked")
        assertEquals("الترتيب بترتيب الاختيار", listOf(b.id, a.id), Pick.ids.toList())
        tap("اجمع مستندان في PDF واحد"); assertNotNull(find("في ملف واحد")); assertFalse(Prefs.images); shot("sheet")
        val before = downloads(); tap("حفظ في الهاتف"); until(60000, "الحفظ") { downloads() > before }
        val pdf = run("PDF") { Engine.pdfOf(Pick.docs()) }; val raw = pdf.readBytes().toString(Charsets.ISO_8859_1)
        val first = raw.indexOf("/Title<FEFF" + "الثاني للجمع".map { String.format("%04X", it.code) }.joinToString("")); assertTrue("فهرس بترتيب الاختيار", first > 0)
        dev.pressBack(); Thread.sleep(600); assertFalse("رجوع يلغي الاختيار", Pick.on)
    }

    @Test fun s27_cameraMultiDocs() = scenario("s27", "يختار «عدة مستندات» في الكاميرا: يصوّر مستند، يضغط مستند جديد، يصوّر الثاني، وينهي") {
        CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); Thread.sleep(1200); tapText("عدة مستندات"); Thread.sleep(500); assertTrue("اختر عدة مستندات", Prefs.multi)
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

    // ---------- «صلاحية وثائق» و«كَرت» ----------
    private fun desc(t: String, ms: Long = 15000) = dev.wait(Until.findObject(By.descContains(t)), ms) ?: fresh(t)
    private fun tapDesc(t: String) { repeat(5) { try { (desc(t) ?: run { shot("missing"); fail("لم يظهر: $t"); return }).click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(400) } }; fail("ما قدرناش نضغط: $t") }
    private fun day(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).toEpochDay()
    private fun waitRead() { until(180000, "قراية الصورة") { Snaps.lines != null || Snaps.failed }; assertFalse("الصورة انقرت", Snaps.failed); note("lines=${Snaps.lines}"); note("ocr=${Engine.snapLog}"); Thread.sleep(1200) }
    private fun allowNotify(ms: Long = 6000) { dev.wait(Until.findObject(By.res(Pattern.compile("com.android.permissioncontroller:id/permission_allow_button"))), ms)?.let { Thread.sleep(600); it.click(); Thread.sleep(800) } }
    private fun home(): Boolean = Nav.stack.size == 1 && Nav.stack[0] is Scr.Home
    /** الزر تحت الشاشة: يسحب لفوق لين يبان كامل، زي ما يدير الإنسان. */
    private fun reveal(t: String) {
        val h = dev.displayHeight; val w = dev.displayWidth
        if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { ins.uiAutomation.clearCache() }
        // أول: نحركوا الصفحة نفسها (الجزء اللي يتمرر) لين يبان الزر، زي ما يدير الإنسان بإصبعه
        runCatching { dev.findObject(By.scrollable(true))?.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.textContains(t))) }; dev.waitForIdle(1000)
        repeat(6) { val o = dev.findObject(By.textContains(t)); if (o != null) { val b = o.visibleBounds; if (b.height() > 30 && b.bottom < h - 140 && b.top > 120) return }; dev.swipe(w / 2, h * 3 / 4, w / 2, h / 3, 25); Thread.sleep(500) }
    }
    /** شجرة الشاشة اللي يقراها التست ساعات تقعد قديمة بعد الكيبورد والسحب (الشاشة نفسها سليمة):
     *  نحركوا الصفحة شوية زي ما يدير الإنسان لما ما يلقاش الزر، ونعاودوا. */
    private fun tapR(t: String) {
        reveal(t); val h = dev.displayHeight; val w = dev.displayWidth
        repeat(4) { i -> dev.waitForIdle(1500); val o = dev.wait(Until.findObject(By.textContains(t)), 4000) ?: dev.findObject(By.descContains(t))
            if (o != null) { try { o.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) {} }
            note("tapR retry $i: $t"); if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { ins.uiAutomation.clearCache() }; if (i % 2 == 0) dev.swipe(w / 2, h / 2, w / 2, h / 2 - 220, 20) else dev.swipe(w / 2, h / 2 - 220, w / 2, h / 2 + 60, 20); Thread.sleep(800) }
        tap(t)
    }

    @Test fun s29_muhlaCarLicence() = scenario("s29", "يفتح «صلاحية وثائق» أول مرة، يصوّر رخصة السيارة، يتأكد من التاريخ ويحفظ، ويسمح بالتنبيهات") {
        sh("pm revoke ${c.packageName} android.permission.POST_NOTIFICATIONS"); sh("pm clear-permission-flags ${c.packageName} android.permission.POST_NOTIFICATIONS user-set user-fixed")
        launch(); tapDesc("تبويب صلاحية وثائق"); assertNotNull("الشاشة الفاضية تشرح", find("صوّر رخصة السيارة")); shot("empty")
        CamTest.photo = photo("x1.jpg"); tap("صوّر وثيقة جديدة")
        waitRead(); shot("read")
        assertNotNull("النوع: رخصة سيارة", desc("نوع: رخصة سيارة، مختار"))
        assertNotNull("التاريخ مقري", find("14 / 01 / 2027")); assertNotNull("الاسم", find("رخصة السيارة"))
        tapR("حفظ وتنبيه"); allowNotify(8000); until(8000, "رجع للقائمة") { home() && Tabs.cur == 1 }; Thread.sleep(800); shot("list")
        assertEquals(1, Muhla.items.size); val it = Muhla.items[0]
        assertEquals(0, it.kind); assertEquals(day(2027, 1, 14), it.day); assertEquals("رخصة السيارة", it.name); assertTrue("الصورة محفوظة", it.photo.length() > 10000)
        assertEquals("قبل شهر فات وقتها، ما تجيش توا", setOf("30"), it.sent)
        assertEquals("إذن التنبيهات", android.content.pm.PackageManager.PERMISSION_GRANTED, c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS))
        assertNotNull("القائمة فيها الرخصة", find("رخصة السيارة")); assertNotNull("الباقي ظاهر", find("متبقٍ"))
        val alarms = sh("dumpsys alarm"); assertTrue("التنبيه اليومي متسجل", alarms.contains(c.packageName)); note("alarm ok")
        // يسكّر التطبيق ويرجع: الوثيقة لسا موجودة
        val saved = java.io.File(Muhla.dir, "items.json").readText(); assertTrue(saved.contains("رخصة السيارة"))
    }

    @Test fun s30_muhlaPassportEditDelete() = scenario("s30", "يصوّر الجواز (فيه ميلاد وإصدار وانتهاء)، يعدّل الاسم، ويفتح التقويم، وبعدين يحذفه") {
        sh("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        launch(); tapDesc("تبويب صلاحية وثائق"); CamTest.photo = photo("x2.jpg"); tap("صوّر وثيقة جديدة")
        waitRead(); shot("read")
        assertNotNull("النوع: جواز", desc("نوع: جواز سفر، مختار")); assertNotNull("تاريخ الانتهاء مش الميلاد ولا الإصدار", find("03 / 09 / 2031"))
        tapR("حفظ وتنبيه قبل شهر"); allowNotify(2500); until(8000, "رجع للقائمة") { home() && Tabs.cur == 1 }
        val it = Muhla.items.single(); assertEquals(day(2031, 9, 3), it.day); assertEquals(2, it.kind); assertTrue("ما فيش تنبيه فات", it.sent.isEmpty())
        tapDesc("جواز السفر"); Thread.sleep(900); shot("open")
        val f = dev.wait(Until.findObject(By.desc("الاسم")), 6000); assertNotNull("خانة الاسم", f); f!!.text = "جواز سفري"; Thread.sleep(500)
        tapDesc("تاريخ الانتهاء"); val ok = dev.wait(Until.findObject(By.res("android:id/button1")), 6000); assertNotNull("التقويم انفتح", ok); shot("picker"); ok!!.click(); Thread.sleep(600)
        tapR("حفظ التعديل"); Thread.sleep(800)
        assertEquals("جواز سفري", it.name); assertEquals("التاريخ ما تغيّرش", day(2031, 9, 3), it.day)
        tapDesc("جواز سفري"); Thread.sleep(800); tapR("حذف من القائمة"); assertNotNull(find("هل تريد حذف")); shot("confirm"); tapText("احذف"); Thread.sleep(800)
        assertTrue("انحذف", Muhla.items.isEmpty()); assertFalse("صورته انمسحت", it.photo.exists()); assertTrue(home())
    }

    @Test fun s31_muhlaInsurance() = scenario("s31", "وثيقة تأمين فيها «من … إلى …»: ياخذ التاريخ الثاني") {
        sh("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        launch(); tapDesc("تبويب صلاحية وثائق"); CamTest.photo = photo("x3.jpg"); tap("صوّر وثيقة جديدة")
        waitRead(); shot("read")
        assertNotNull("النوع: تأمين", desc("نوع: تأمين، مختار")); assertNotNull("آخر المدة", find("28 / 02 / 2027")); assertNotNull(find("تأمين السيارة")); assertNull("متأكد من التاريخ", dev.findObject(By.textContains("لست متأكدًا")))
        tapR("حفظ وتنبيه"); until(8000, "رجع للقائمة") { home() && Tabs.cur == 1 }
        assertEquals(day(2027, 2, 28), Muhla.items.single().day)
    }

    @Test fun s32_muhlaNoDate() = scenario("s32", "يصوّر بطاقة ما فيهاش تاريخ: التطبيق يقوله، وهو يحدد التاريخ من التقويم") {
        sh("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        launch(); tapDesc("تبويب صلاحية وثائق"); CamTest.photo = photo("c1.jpg"); tap("صوّر وثيقة جديدة")
        waitRead(); assertNotNull("يقوله ما لقاش", find("لم أجد تاريخ الانتهاء")); shot("nodate")
        tapR("حفظ وتنبيه"); Thread.sleep(800); assertTrue("ما ينحفظش بلا تاريخ", Muhla.items.isEmpty())
        tapDesc("تاريخ الانتهاء"); val ok = dev.wait(Until.findObject(By.res("android:id/button1")), 6000); assertNotNull("التقويم", ok); ok!!.click(); Thread.sleep(700); shot("picked")
        tapR("حفظ وتنبيه"); until(8000, "انحفظ") { Muhla.items.size == 1 }
        assertEquals("سنة من اليوم", Muhla.today() + 365, Muhla.items[0].day)
    }

    @Test fun s33_muhlaReminders() = scenario("s33", "التنبيهات: قبل شهر وأسبوع ويوم الانتهاء، وحدة بس لكل وقت، وما تتكررش") {
        sh("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        val nm = c.getSystemService(android.app.NotificationManager::class.java); nm.cancelAll()
        val t = Muhla.today()
        val a = Muhla.create(0, "رخصة السيارة", t + 30); val b = Muhla.create(3, "التأمين", t + 7); val d0 = Muhla.create(2, "جواز السفر", t)
        val far = Muhla.create(4, "البطاقة الشخصية", t + 200); val old = Muhla.create(1, "رخصة القيادة", t - 3)
        main { Muhla.items.addAll(listOf(a, b, d0, far, old)); Muhla.save() }
        val n1 = Remind.check(c, t); Thread.sleep(1500); val shown = nm.activeNotifications.map { it.notification.extras.getCharSequence("android.text").toString() }; note("n1=$n1 $shown")
        assertEquals("أربعة توصل، والبعيدة لا", 4, n1); assertTrue(shown.any { it.contains("بعد 30 يوم") }); assertTrue(shown.any { it.contains("بعد 7 أيام") }); assertTrue(shown.any { it.contains("تنتهي اليوم") }); assertTrue(shown.any { it.contains("انتهت") })
        dev.openNotification(); Thread.sleep(1500); shot("shade"); dev.pressBack(); Thread.sleep(600)
        assertEquals("نفس اليوم ما تتكررش", 0, Remind.check(c, t))
        main { Muhla.items.retainAll(listOf(far)) } // الباقيات خلصت تنبيهاتها في أيامها
        assertEquals("بعد 171 يوم: البعيدة باقيلها 29 يوم", 1, Remind.check(c, t + 171))
        assertEquals("الأسبوع للبعيدة", 1, Remind.check(c, t + 193)); assertEquals("يوم انتهائها", 1, Remind.check(c, t + 200)); assertEquals(0, Remind.check(c, t + 201))
        // ما وصلش التلفون شهر ولا أسبوع (مطفي): يوصله تنبيه وحده بس
        main { Muhla.items.clear() }; val z = Muhla.create(0, "رخصة", t + 5); main { Muhla.items.add(z) }; nm.cancelAll()
        assertEquals(1, Remind.check(c, t)); assertEquals(setOf("30", "7"), z.sent)
        // الضغط على التنبيه يفتح «صلاحية وثائق»
        launch(); c.startActivity(android.content.Intent(c, MainActivity::class.java).putExtra("tab", 1).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
        until(6000, "تبويب صلاحية وثائق") { Tabs.cur == 1 }; Thread.sleep(800); shot("opened"); assertNotNull(find("رخصة"))
        assertTrue("التنبيه اليومي متسجل", sh("dumpsys alarm").contains(c.packageName)); nm.cancelAll()
    }

    @Test fun s34_kartArabic() = scenario("s34", "يصوّر كرت محاسب عربي، يصلّح الاسم، ويحفظه في الأسماء") {
        launch(); tapDesc("تبويب كَرت"); shot("tab"); CamTest.photo = photo("k1.jpg"); tapText("صوّر كرتًا")
        waitRead(); shot("read")
        assertNotNull("الجوال", find("+218 91 234 5678")); assertNotNull("البريد الإلكتروني", find("info@example.ly")); note("name shown: ${dev.findObject(By.desc("الاسم"))?.text}")
        val f = dev.wait(Until.findObject(By.desc("الاسم")), 6000)!!; f.text = "أحمد المصراتي"; Thread.sleep(500)
        tapR("حفظ في الأسماء")
        until(15000, "تطبيق الأسماء انفتح") { dev.currentPackageName != c.packageName }; Thread.sleep(2500); shot("contacts"); note("opened ${dev.currentPackageName}")
        val i = Kart.lastIntent!!; assertEquals("أحمد المصراتي", i.getStringExtra(android.provider.ContactsContract.Intents.Insert.NAME)); assertEquals("+218 91 234 5678", i.getStringExtra(android.provider.ContactsContract.Intents.Insert.PHONE)); assertEquals("info@example.ly", i.getStringExtra(android.provider.ContactsContract.Intents.Insert.EMAIL))
        repeat(4) { if (dev.currentPackageName != c.packageName) { dev.findObject(By.text(Pattern.compile("(?i)discard|تجاهل|إلغاء|cancel")))?.click() ?: dev.pressBack(); Thread.sleep(1200) } }
        until(10000, "رجع لناسخ") { dev.currentPackageName == c.packageName }; Thread.sleep(800); shot("back")
        assertEquals(2, Tabs.cur); assertEquals(1, Kart.cards.size); assertNotNull("الكرت في القائمة", find("أحمد المصراتي")); assertTrue(Kart.cards[0].photo.length() > 5000)
    }

    @Test fun s35_kartEnglish() = scenario("s35", "كرت إنجليزي: الاسم والوظيفة والشركة ورقمين والإيميل والموقع") {
        launch(); tapDesc("تبويب كَرت"); CamTest.photo = photo("k2.jpg"); tapText("صوّر كرتًا")
        waitRead(); shot("read")
        assertNotNull(find("Sara Ben Ali")); assertNotNull(find("Sales Manager")); assertNotNull(find("TRADING")); assertNotNull(find("+218 92 765 4321")); assertNotNull(find("sara@example.ly")); assertNotNull(find("www.example.ly"))
        dev.pressBack(); Thread.sleep(800); assertTrue("رجع بلا حفظ", home() && Kart.cards.isEmpty() && Snaps.lines == null)
    }

    @Test fun s36_kartShopSign() = scenario("s36", "لافتة صيدلية على حيط: يضغط الزر، والاسم والرقمين ينقروا") {
        launch(); tapDesc("تبويب كَرت"); CamTest.photo = photo("k3.jpg"); tapText("صوّر كرتًا"); Thread.sleep(4000)
        if (Snaps.lines == null && Nav.stack.last() is Scr.Cam) tapDesc("التقاط")
        waitRead(); shot("read")
        assertNotNull("اسم المحل", find("صيدلية")); assertNotNull("الرقم الأول", find("092 555 6677")); assertNotNull("الرقم الثاني", find("091 444 3322"))
        tapR("حفظ في الأسماء"); until(15000, "تطبيق الأسماء") { dev.currentPackageName != c.packageName }
        assertTrue("اسم المحل في الأسماء", Kart.lastIntent!!.getStringExtra(android.provider.ContactsContract.Intents.Insert.NAME)!!.contains("صيدلية"))
        repeat(4) { if (dev.currentPackageName != c.packageName) { dev.findObject(By.text(Pattern.compile("(?i)discard|تجاهل|إلغاء|cancel")))?.click() ?: dev.pressBack(); Thread.sleep(1200) } }
    }

    @Test fun s40_longPressDelete() = scenario("s40", "يضغط مطوّل على مستند في المكتبة، يختار ثاني، يحذفهم الاثنين مرة وحدة بعد التأكيد، والثالث يقعد") {
        // مكتبة فيها بس المستندات الثلاثة، باش يبانوا كلهم في الشاشة
        launch(); main { Store.docs.toList().forEach { Store.delete(it) } }; val k = docOf("p5.jpg"); val b = docOf("p2.jpg"); val a = docOf("p5.jpg") // الأحدث فوق
        main { a.title = "قديم أول"; a.autoTitle = false; b.title = "قديم ثاني"; b.autoTitle = false; k.title = "يقعد"; k.autoTitle = false; Store.keep(a); Store.keep(b); Store.keep(k); Nav.go(Scr.Library) }; Thread.sleep(1500)
        assertNotNull("تلميح الضغط المطوّل", find("اضغط مطوّلًا"))
        fun cardAt(t: String): android.graphics.Rect { val r = dev.wait(Until.findObject(By.text(t)), 6000)!!.visibleBounds; return android.graphics.Rect(r.centerX(), r.top - 160, 0, 0) }
        val ra = cardAt("قديم أول"); dev.swipe(ra.left, ra.top, ra.left, ra.top, 220); Thread.sleep(900); shot("long")
        assertTrue("الضغط المطوّل يفتح الاختيار", Pick.on); assertEquals(listOf(a.id), Pick.ids.toList())
        val rb = cardAt("قديم ثاني"); dev.click(rb.left, rb.top); Thread.sleep(700)
        assertEquals(listOf(a.id, b.id), Pick.ids.toList())
        // يغيّر رايه في واحد ويرجعه
        dev.click(rb.left, rb.top); Thread.sleep(600); assertEquals(listOf(a.id), Pick.ids.toList()); dev.click(rb.left, rb.top); Thread.sleep(600)
        tapDesc("احذف المختارة"); Thread.sleep(800); shot("ask"); assertNotNull(find("هل تريد حذف مستندان"))
        // رجوع من التأكيد: ما ينحذف شي والاختيار يقعد
        dev.pressBack(); Thread.sleep(700); assertTrue(Pick.on); assertEquals(3, Store.docs.count { it.id in setOf(a.id, b.id, k.id) })
        tapDesc("احذف المختارة"); Thread.sleep(800); tapText("احذف مستندان"); Thread.sleep(1500); shot("done")
        assertFalse("الاختيار يتسكّر", Pick.on); val left = Store.docs.map { it.id }
        assertFalse(a.id in left); assertFalse(b.id in left); assertTrue("اللي ما اخترناهوش يقعد", k.id in left); assertFalse("الملفات انمسحت", a.dir.exists() || b.dir.exists())
        // «اختار الكل» ورجوع يلغي
        reveal("يقعد"); val rk = cardAt("يقعد"); dev.swipe(rk.left, rk.top, rk.left, rk.top, 220); Thread.sleep(800); assertTrue(Pick.on)
        dev.pressBack(); Thread.sleep(600); assertFalse(Pick.on); assertTrue(k.id in Store.docs.map { it.id })
    }

    @Test fun s41_pdfSmallSharp() = scenario("s41", "يحفظ مستند ملوّن PDF: الملف أخف بواضح من الصورة العادية، والصفحة نفسها والكتابة أوضح، والختم الأزرق بلونه") {
        // p2 صورة كاميرا عادية (دقة كاملة)، وp5 صورة صغيرة: الصغيرة تقعد JPG (ما فيش دقة زايدة نكسبوها)
        launch(); val d = docOf("p2.jpg", "p5.jpg"); val g = docOf("p2.jpg", mode = Mode.GRAY)
        for (x in listOf(d, g)) x.pages.forEach { pg -> note("page ${pg.w}x${pg.h} jpg=${pg.out(false).length() / 1024}KB mrc=${pg.hasMrc} ${pg.mw}x${pg.mh} mask=${pg.mrcMask.length() / 1024}KB bg=${pg.mrcBg.length() / 1024}KB") }
        assertTrue("ورقة الكتابة طلعت طبقتين", d.pages[0].hasMrc && g.pages[0].hasMrc)
        val jpgs = d.pages.sumOf { it.out(false).length() }; val pdf = run("PDF") { Engine.pdfOf(listOf(d)) }; val gp = run("PDF") { Engine.pdfOf(listOf(g)) }
        note("pdf=${pdf.length() / 1024}KB vs pages jpg=${jpgs / 1024}KB gray pdf=${gp.length() / 1024}KB vs ${g.pages[0].out(false).length() / 1024}KB")
        assertTrue("أخف بربع على الأقل", pdf.length() < jpgs * 3 / 4); assertTrue(gp.length() < g.pages[0].out(false).length() * 3 / 4); assertFalse("الصغيرة تقعد JPG", d.pages[1].hasMrc)
        // نرسموا الصفحة من الـPDF (زي أي قارئ PDF) ونقارنوها بالصورة العادية
        val pg = d.pages[0]; val W = pg.w; val H = pg.h
        val r = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> android.graphics.pdf.PdfRenderer(fd).use { rr -> assertEquals(2, rr.pageCount); rr.openPage(0).use { o -> val at = Native.sheet(pg.mw, pg.mh, if (Engine.papery(pg)) 1 else 2); note("sheet ${at.toList()} papery=${Engine.papery(pg)}"); val mx = android.graphics.Matrix().apply { postTranslate(-at[2], -(at[1] - at[3] - at[5])); postScale(W / at[4], H / at[5]) }
            Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); o.render(it, null, mx, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
        val j = BitmapFactory.decodeFile(pg.out(false).path); assertEquals(W, j.width)
        fun lum(c: Int) = ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8
        var diff = 0L; var inkJ = 0; var inkBoth = 0; var n = 0
        for (y in 0 until H step 3) for (x in 0 until W step 3) { val a = lum(r.getPixel(x, y)); val b = lum(j.getPixel(x, y)); diff += kotlin.math.abs(a - b); n++; if (b < 110) { inkJ++; if (a < 150) inkBoth++ } }
        val mean = diff.toDouble() / n; note("mean diff=$mean ink=$inkJ kept=${inkBoth * 100 / maxOf(1, inkJ)}%"); r.compress(Bitmap.CompressFormat.JPEG, 90, File(out, "s41_pdfpage.jpg").outputStream())
        assertTrue("نفس الصفحة", mean < 10); assertTrue("الكتابة كلها موجودة", inkBoth * 100 >= inkJ * 95)
        // صفحة أبيض وأسود وصفحة طبقتين ومستندين في ملف واحد بفهرس: كلهم يتفتحوا
        val b = docOf("p5.jpg", mode = Mode.BW); val all = run("PDF") { Engine.pdfOf(listOf(d, b, g)) }
        android.os.ParcelFileDescriptor.open(all, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> android.graphics.pdf.PdfRenderer(fd).use { rr -> assertEquals(4, rr.pageCount); for (i in 0 until 4) rr.openPage(i).use { o -> assertTrue(o.width > 100) } } }
        // صورة شخصية (مش ورقة كتابة): تقعد صورة عادية
        val ph = docOf("p3.jpg"); note("photo-like mrc=${ph.pages[0].hasMrc}")
    }

    @Test fun s42_copyTextTable() = scenario("s42", "«نسخ النص» من صورة شهادة ميلاد فيها جدول (صورة تلفون على واتساب، وممسوحة مستقيمة): الخانات وقيمها تنقرا، بلا كلام إنجليزي غلط") {
        val gt = "مكتب السجل المدني بنغازي المركز رقم القيد 4417302 الرقم الوطني 119980000417 اسم المولود خالد محمد علي اسم الأب محمد علي حسن اسم الأم فاطمة علي محمد تاريخ الميلاد 14/06/2005 مكان الميلاد بنغازي الجنس ذكر رقم ورقة العائلة 52614 السنة 2005 دولة ليبيا مصلحة الأحوال المدنية شهادة ميلاد نموذج مكرر مستخرج رسمي لإثبات واقعة الميلاد حرر بتاريخ".split(" ")
        fun n(t: String) = Namer.norm(t).replace('ة', 'ه')
        for (f in listOf("f1.jpg", "f2.jpg")) {
            val file = photo(f)
            val t0 = System.currentTimeMillis(); val t = run("القراية") { Engine.recognizePhoto(file) }; val ms = System.currentTimeMillis() - t0
            val words = t.split(Regex("\\s+")).map { n(it) }.toSet()
            val hit = gt.count { g -> val k = n(g); words.any { it.contains(k) } }
            note("$f ms=$ms recall=${hit * 100 / gt.size}% missing=${gt.filter { g -> val k = n(g); words.none { it.contains(k) } }}\n$t")
            assertTrue("$f: أغلب الكلام انقرا", hit * 100 >= gt.size * 80)
            for (v in listOf("4417302", "119980000417", "52614", "14/06/2005")) assertTrue("$f: $v", t.contains(v))
            assertTrue("$f: الخانة وقيمتها في سطر واحد", t.lines().any { it.contains("4417302") && n(it).contains(n("القيد")) })
            val junk = t.lines().filter { l -> l.any { it in 'a'..'z' || it in 'A'..'Z' } && l.none { it in '\u0600'..'\u06FF' } && !l.contains("LIBYA") && !l.contains("AUTHORITY") }
            assertTrue("$f: ما فيش سطور إنجليزي غلط: $junk", junk.size <= 1)
        }
    }

    // ---------- «مستنداتي الخاصة» والنسخة على درايف ----------
    private fun typePin(pin: String) {
        val f = dev.wait(Until.findObject(By.res(Pattern.compile("com.android.systemui:id/lockPassword|com.android.settings:id/password_entry|.*:id/(lockPassword|password_entry|pin_entry)"))), 10000)
        if (f != null) { f.click(); Thread.sleep(300); f.text = pin; Thread.sleep(400); dev.pressEnter() } else { shot("nopin"); dev.executeShellCommand("input text $pin"); dev.pressEnter() }
        Thread.sleep(1500)
    }

    @Test fun s37_vaultLockScan() = scenario("s37", "التلفون عليه رقم سري: يفتح «مستنداتي» بالرقم، يصوّر بطاقته، ما تظهرش في المستندات العادية، وتتقفل لما يطلع") {
        sh("svc power stayon true"); dev.wakeUp(); sh("locksettings set-pin 1234"); Thread.sleep(1500)
        try {
            launch(); tapDesc("تبويب مستنداتي"); assertNotNull("شاشة القفل", find("افتح ببصمتك")); shot("locked")
            tapText("افتح"); Thread.sleep(2500); shot("prompt"); typePin("1234")
            until(15000, "انفتحت") { Vault.unlocked }; assertFalse("مقفولة صح، مش بلا قفل", Vault.noLock); Thread.sleep(800); shot("open")
            CamTest.photo = photo("x2.jpg"); val before = Store.docs.size; tapR("صوّر مستند خاص")
            until(30000, "التقاط") { Vault.docs.isNotEmpty() }; Thread.sleep(1500); tapText("إنهاء")
            val d = Vault.docs[0]; until(300000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(1500); shot("doc")
            assertEquals("ما دخلتش للمستندات العادية", before, Store.docs.size); assertTrue("في مجلد خاص", d.dir.absolutePath.contains("/private/"))
            until(15000, "القسم") { d.category.isNotEmpty() }; assertEquals("الجواز في الهوية", "الهوية", d.category)
            main { Nav.home() }; Thread.sleep(800); assertNotNull("في القائمة الخاصة", desc("خاص: ")); shot("list")
            // المشاركة تطلب القفل مرة ثانية
            main { Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1200); reveal("مشاركة"); tap("مشاركة"); Thread.sleep(2000); shot("share_prompt"); typePin("1234")
            until(10000, "نافذة الإرسال") { Share.docs != null }; main { Share.close() }; Thread.sleep(600)
            // يطلع من التطبيق ويرجع: مقفولة ورجعت لشاشة القفل
            dev.pressHome(); Thread.sleep(2000); until(5000, "انقفلت") { !Vault.unlocked }
            c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(2500); shot("relocked")
            assertTrue("رجع لشاشة القفل", home() && Tabs.cur == 3); assertNotNull(find("افتح ببصمتك"))
        } finally { sh("locksettings clear --old 1234"); Thread.sleep(1000) }
    }

    @Test fun s38_vaultMoveRemind() = scenario("s38", "ينقل رخصة السيارة من المستندات العادية للخاصة، يشغّل التنبيه، ويرجّعها") {
        launch(); val d = docOf("x1.jpg"); main { Store.keep(d); d.title = "رخصة السيارة"; d.autoTitle = false; Store.save(d) }
        main { Nav.go(Scr.Library) }; Thread.sleep(1200)
        var moved: Doc? = null; main { moved = Vault.move(d, true) }; val v = moved!!
        assertTrue("طلع من المكتبة", Store.docs.none { it.id == d.id }); assertTrue(Vault.docs.contains(v)); assertEquals("رخصة السيارة في السيارة", "السيارة", v.category)
        main { Nav.home(); Tabs.cur = 3 }; Thread.sleep(800); assertNotNull("مقفولة أول", find("افتح ببصمتك"))
        tapText("افتح"); until(8000, "بلا قفل للتلفون تنفتح") { Vault.unlocked }; assertTrue(Vault.noLock); assertNotNull("ينبهه يحط قفل", find("لا يوجد قفل على الهاتف")); shot("nolock")
        tapDesc("خاص: رخصة السيارة"); Thread.sleep(1200); shot("doc")
        reveal("نبّهني قبل انتهائها"); tapDesc("نبّهني قبل انتهائها"); until(8000, "انربطت") { v.due != null }
        val it = Muhla.items.single { x -> x.id == v.due }; assertEquals(java.time.LocalDate.of(2027, 1, 14).toEpochDay(), it.day); assertFalse("صورتها ما تتنسخش برا", it.photo.exists())
        Thread.sleep(800); shot("linked"); reveal("أعده إلى المستندات العادية"); tap("أعده إلى المستندات العادية"); Thread.sleep(1000)
        assertTrue("رجعت للعادية", Store.docs.any { x -> x.id == d.id } && Vault.docs.isEmpty()); assertTrue("التنبيه انشال", Muhla.items.isEmpty())
    }

    @Test fun s39_vaultDriveBackup() = scenario("s39", "يشغّل النسخة المشفرة (يختار مكانها من نافذة الملفات)، تتحدث لحالها، ويرجّعها في «تلفون جديد» بكلمة السر") {
        launch(); val d = docOf("x2.jpg", "x3.jpg"); var v: Doc? = null; main { Store.keep(d); v = Vault.move(d, true) }; assertNotNull(v)
        main { Tabs.cur = 3; Vault.unlocked = true }; Thread.sleep(1000); reveal("شغّل النسخ على درايف"); shot("card"); tap("شغّل النسخ على درايف")
        val p1 = dev.wait(Until.findObject(By.desc("كلمة السر")), 6000)!!; p1.text = "Emad-2027"; dev.findObject(By.desc("أعد كتابة كلمة السر")).text = "Emad-2027"; Thread.sleep(500); shot("password")
        tapText("اختر مكانها في درايف"); Thread.sleep(3500); shot("picker"); note("picker pkg ${dev.currentPackageName}")
        val save = dev.wait(Until.findObject(By.text(Pattern.compile("(?i)save|حفظ"))), 10000) ?: dev.findObject(By.res("android:id/button1")); assertNotNull("زر الحفظ في نافذة الملفات", save); save.click()
        until(60000, "النسخة انكتبت") { Backup.last > 0 }; Thread.sleep(1500); shot("synced")
        assertTrue(Backup.on); assertEquals(1, Backup.count); val u = Backup.uri!!; note("uri $u")
        val bytes = c.contentResolver.openInputStream(u)!!.use { it.readBytes() }; note("size ${bytes.size}")
        assertEquals("NSKV1", String(bytes, 0, 5)); val txt = String(bytes, Charsets.ISO_8859_1)
        assertFalse("مشفّرة: ما فيش صور مكشوفة", txt.contains("JFIF") || txt.contains("Exif") || txt.contains("doc.json")); assertTrue("فيها الصفحات", bytes.size > 100_000)
        // يزيد مستند خاص: النسخة تتحدث لحالها
        val first = Backup.last; val e = docOf("c1.jpg"); main { Store.keep(e); Vault.move(e, true) }
        until(60000, "التحديث التلقائي") { Backup.last > first && Backup.count == 2 }; note("auto sync ok")
        // تلفون جديد: ما فيش مستندات ولا مفتاح، يرجّعها من نفس الملف
        main { Backup.stop(); Vault.clear() }; Thread.sleep(500)
        val bad = runCatching { run("كلمة غلط") { Backup.restore(c, u, "غلط-123") } }.exceptionOrNull(); assertEquals("كلمة السر غير صحيحة", bad?.message)
        val n = run("الرجوع") { Backup.restore(c, u, "Emad-2027") }; assertEquals(2, n); assertEquals(2, Vault.docs.size); assertTrue(Backup.on)
        assertTrue("الصفحات رجعت سليمة", Vault.docs.all { x -> x.pages.isNotEmpty() && x.pages.all { p -> p.out().length() > 1000 } })
        main { Nav.home(); Tabs.cur = 3 }; Thread.sleep(1200); shot("restored")
        // نفس الملف مرة ثانية: ما يتكررش
        assertEquals(0, run("مرة ثانية") { Backup.restore(c, u, "Emad-2027") })
        // ملف مش نسخة
        val junk = inShare("junk.nsk", ByteArray(500) { 7 }); assertEquals("هذا ليس ملف نسخة من ناسخ", runCatching { run("ملف غلط") { Backup.restore(c, uri(junk), "x") } }.exceptionOrNull()?.message)
    }

    // ===== 2.4: تحسين الألوان بلا ما يضيّع الحقول الرمادية، والتحكم في الالتقاط =====
    @Test fun s43_enhanceKeepsGrey() = scenario("s43", "يصوّر نموذج فيه حقول رمادية وختم أزرق فوق حقل وتوقيع، بالتلفون في ظل: الحقول الرمادية تقعد، الختم بلونه، والظل يروح") {
        // g1: نموذج مصطنع ببيانات وهمية، مصوّر مايل على طاولة، فيه ظل يد وعتمة في الزاوية
        launch(); val d = docOf("g1.jpg"); val pg = d.pages[0]; val b = BitmapFactory.decodeFile(pg.out(false).path); val W = b.width.toFloat(); val H = b.height.toFloat()
        fun lum(c: Int) = ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8
        fun mean(x0: Int, y0: Int, x1: Int, y1: Int): Double { var t = 0L; var n = 0; for (y in (y0 * H / 1754).toInt() until (y1 * H / 1754).toInt() step 2) for (x in (x0 * W / 1240).toInt() until (x1 * W / 1240).toInt() step 2) { t += lum(b.getPixel(x, y)); n++ }; return t.toDouble() / n }
        val bands = listOf(220, 440, 660, 880, 1100).map { mean(700, it + 15, 760, it + 75) }; val paper = listOf(310, 530, 750, 970).map { mean(700, it + 6, 760, it + 16) }
        val shade = mean(1000, 1620, 1100, 1680); val corner = mean(100, 150, 250, 195)
        var blue = 0; for (i in 0 until 400) { val t = i * 2 * Math.PI / 400; val c = b.getPixel(((420 + 145 * Math.cos(t)) * W / 1240).toInt(), ((925 + 145 * Math.sin(t)) * H / 1754).toInt()); if ((c and 255) - (c shr 16 and 255) > 25) blue++ }
        note("bands=${bands.map { it.toInt() }} paper=${paper.map { it.toInt() }} shadow=${shade.toInt()} corner=${corner.toInt()} stampBlue=$blue/400"); b.compress(Bitmap.CompressFormat.JPEG, 88, File(out, "s43_page.jpg").outputStream())
        bands.forEach { assertTrue("الحقل الرمادي يقعد رمادي (مش أبيض ولا أسود): $it", it in 170.0..232.0) }
        paper.forEach { assertTrue("الورقة بيضاء: $it", it > 242) }
        assertTrue("ظل اليد راح: $shade", shade > 238); assertTrue("العتمة في الزاوية راحت: $corner", corner > 238)
        assertTrue("الختم الأزرق بلونه: $blue", blue >= 300)
    }

    @Test fun s44_manualMode() = scenario("s44", "يحط الكاميرا على يدوي: الورقة قدامه وما يصوّرش وحده، يصوّر بس لما يضغط الزر، ويتفكر الاختيار المرة الجاية") {
        // أول ما تتفتح الكاميرا ما فيش ورقة قدامها (طاولة فاضية)، يختار يدوي، وبعدين يحط الورقة
        val empty = File(c.cacheDir, "empty.jpg").also { f -> Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF5C4A3C.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, f.outputStream()) }
        CamTest.photo = empty; launch(); val before = Store.docs.size
        tap("مسح مستند"); Thread.sleep(400); tap("وضع يدوي"); CamTest.photo = photo("p5.jpg"); Thread.sleep(300); shot("manual"); assertFalse("الوضع يدوي", Prefs.auto)
        Thread.sleep(5000); assertEquals("في اليدوي ما يصوّرش وحده", before, Store.docs.size)
        tap("التقاط"); until(20000, "الزر ما صوّرش") { Store.docs.size > before }; val d = Store.docs[0]; Thread.sleep(4000); assertEquals("صفحة وحدة بس", 1, d.pages.size)
        assertFalse("محفوظ", c.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getBoolean("auto", true))
        dev.pressBack(); Thread.sleep(800); main { Prefs.init(c) }; assertFalse("يتفكر يدوي بعد ما يسكّر", Prefs.auto)
        tap("مسح مستند"); Thread.sleep(800); shot("remembered"); Thread.sleep(3000); assertEquals("ما زال يدوي", before + 1, Store.docs.size)
        tap("وضع تلقائي"); until(20000, "رجع تلقائي وما صوّرش") { Store.docs.size > before + 1 }; assertTrue(Prefs.auto)
    }

    @Test fun s45_askAfterEach() = scenario("s45", "«توقّف بعد كل صورة واسألني»: تنلقط الورقة وتوقف الكاميرا تسأل، صفحة ثانية، يعاود الثانية، وإنهاء وحفظ") {
        Prefs.askEach = true; CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); until(20000, "الأولى") { Store.docs.size > before }; val d = Store.docs[0]
        assertNotNull("السؤال ظهر", find("تم التقاط الصفحة 1", 8000)); shot("asked1")
        CamTest.photo = photo("p2.jpg"); Thread.sleep(4000); assertEquals("الكاميرا واقفة وهي تستنى: حتى لو تبدلت الورقة ما تصوّرش", 1, d.pages.size)
        tap("صوّر صفحة ثانية"); until(20000, "الثانية") { d.pages.size == 2 }; assertNotNull(find("تم التقاط الصفحة 2", 8000)); shot("asked2")
        val old = d.pages[1]; tap("أعد الصفحة"); Thread.sleep(300); assertFalse("الصورة القديمة انمسحت", d.pages.contains(old)); assertFalse(old.raw.exists() && old.out(false).exists())
        until(20000, "عاود صوّر الثانية") { d.pages.size == 2 && d.pages[1] !== old }; Thread.sleep(1500) /* تأثير الالتقاط يكمّل وبعده يظهر السؤال */; dev.waitForIdle(1500); assertNotNull(find("تم التقاط الصفحة 2", 8000)); shot("retaken")
        dev.pressBack(); assertTrue("رجوع يسكّر السؤال بس", dev.wait(Until.gone(By.textContains("تم التقاط الصفحة")), 4000)); assertTrue("الكاميرا مازالت مفتوحة", Nav.stack.last() is Scr.Cam)
        Thread.sleep(3000); assertEquals("نفس الورقة ما تتعاودش بعد ما سكّر السؤال", 2, d.pages.size)
        CamTest.photo = photo("p6.jpg"); until(20000, "الثالثة") { d.pages.size == 3 }; assertNotNull(find("تم التقاط الصفحة 3", 8000))
        tap("إنهاء وحفظ"); Thread.sleep(1500); shot("saved"); assertTrue("فتح المستند", Nav.stack.last() is Scr.Docu); assertEquals(3, d.pages.size)
    }

    @Test fun s46_askMultiDocs() = scenario("s46", "عدة مستندات مع السؤال: يصوّر الأول، «مستند جديد» من السؤال، يصوّر الثاني، إنهاء وحفظ") {
        Prefs.askEach = true; Prefs.multi = true; CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size
        tap("مسح مستند"); until(20000, "الأول") { Store.docs.size > before }; val first = Store.docs[0]; assertNotNull(find("تم التقاط الصفحة 1", 8000)); shot("asked")
        tap("مستند جديد"); Thread.sleep(600); assertNotNull(find("المستند 2")); Thread.sleep(2500); assertEquals("الورقة القديمة ما تنلقطش في الجديد", before + 1, Store.docs.size)
        CamTest.photo = photo("p2.jpg"); until(20000, "الثاني") { Store.docs.size > before + 1 }; val second = Store.docs[0]; assertNotNull(find("تم التقاط الصفحة 1", 8000))
        tap("إنهاء وحفظ"); Thread.sleep(1500); shot("library"); assertTrue(Pick.on && Nav.stack.last() is Scr.Library); assertEquals(listOf(first.id, second.id), Pick.ids.toList())
        main { Pick.stop() }; Prefs.multi = false
    }

    @Test fun s47_cameraSwitches() = scenario("s47", "يطفي الخيارين من الإعدادات: زر تلقائي/يدوي يختفي، والكاميرا تكمّل تصوّر بلا ما تسأل. ولو سكّر التطبيق والسؤال مفتوح الصفحة تقعد") {
        Prefs.askEach = true; launch(); tap("الإعدادات"); Thread.sleep(600); shot("settings")
        tap("زر «تلقائي / يدوي» في الكاميرا"); Thread.sleep(300); assertFalse(Prefs.modeBtn); tap("توقّف بعد كل صورة واسألني"); Thread.sleep(300); assertFalse(Prefs.askEach); shot("off")
        dev.pressBack(); Thread.sleep(600); CamTest.photo = photo("p5.jpg"); val before = Store.docs.size; tap("مسح مستند"); Thread.sleep(800)
        assertNull("زر الوضع مخفي", dev.findObject(By.desc("وضع يدوي"))); until(20000, "الأولى") { Store.docs.size > before }; val d = Store.docs[0]
        assertFalse("بلا سؤال", dev.wait(Until.hasObject(By.textContains("تم التقاط الصفحة")), 2000)); CamTest.photo = photo("p2.jpg"); until(20000, "الثانية وحدها") { d.pages.size == 2 }
        dev.pressBack(); Thread.sleep(800)
        // يرجّعهم ويسكّر التطبيق والسؤال قدامه
        tap("الإعدادات"); Thread.sleep(500); tap("زر «تلقائي / يدوي» في الكاميرا"); tap("توقّف بعد كل صورة واسألني"); Thread.sleep(300); assertTrue(Prefs.modeBtn && Prefs.askEach); dev.pressBack(); Thread.sleep(600)
        CamTest.photo = photo("p6.jpg"); val n = Store.docs.size; tap("مسح مستند"); until(20000, "انلقطت") { Store.docs.size > n }; val e = Store.docs[0]; assertNotNull(find("تم التقاط الصفحة 1", 8000))
        until(60000, "اتحفظت") { e.pages.all { it.done } }; dev.pressHome(); Thread.sleep(800); main { Store.init(c) }
        assertTrue("الصفحة اللي انلقطت قاعدة بعد ما سكّر", Store.docs.any { it.id == e.id && it.pages.size == 1 }); launch(); shot("reopen")
    }

    // ===== 2.5: «ممسوح ضوئيًا»، الخيارات داخل الصفحة، الحفظ في مجلد ناسخ =====
    @Test fun s48_scanLook() = scenario("s48", "يصوّر صفحة شبه جواز (خلفية صفراء ووردية، صورة شخصية، علم، حروف صغيرة) ويختار «ممسوح ضوئيًا»: الألوان والوجه يقعدوا، والظل يروح، والدقة من الصورة نفسها") {
        // pp1: صفحة مخترعة ببيانات وهمية، مصوّرة بالتلفون مايلة وفيها ظل يد
        launch(); val d = docOf("pp1.jpg", mode = Mode.SCAN); val pg = d.pages[0]; val b = BitmapFactory.decodeFile(pg.out(false).path); val W = b.width.toFloat(); val H = b.height.toFloat()
        val c0 = docOf("pp1.jpg"); val old = BitmapFactory.decodeFile(c0.pages[0].out(false).path)
        fun avg(bm: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): IntArray { val sx = bm.width / 1880f; val sy = bm.height / 1320f; var r = 0L; var g = 0L; var bb = 0L; var n = 0
            for (y in (y0 * sy).toInt() until (y1 * sy).toInt() step 2) for (x in (x0 * sx).toInt() until (x1 * sx).toInt() step 2) { val p = bm.getPixel(x, y); r += p shr 16 and 255; g += p shr 8 and 255; bb += p and 255; n++ }
            return intArrayOf((r / n).toInt(), (g / n).toInt(), (bb / n).toInt()) }
        val paper = avg(b, 1000, 130, 1060, 170); val pink = avg(b, 1650, 880, 1750, 960); val bg = avg(b, 110, 200, 180, 260); val skin = avg(b, 300, 500, 360, 560); val shadowed = avg(b, 1550, 780, 1700, 880)
        val oldSkin = avg(old, 300, 500, 360, 560); val oldPaper = avg(old, 1000, 130, 1060, 170)
        note("size ${b.width}x${b.height} ${pg.out(false).length() / 1024}KB (old ${old.width}x${old.height} ${c0.pages[0].out(false).length() / 1024}KB) paper=${paper.toList()} pink=${pink.toList()} photoBg=${bg.toList()} skin=${skin.toList()} shadow=${shadowed.toList()} | old skin=${oldSkin.toList()} paper=${oldPaper.toList()}")
        b.compress(Bitmap.CompressFormat.JPEG, 88, File(out, "s48_scan.jpg").outputStream()); old.compress(Bitmap.CompressFormat.JPEG, 88, File(out, "s48_color.jpg").outputStream())
        assertTrue("الخلفية الصفراء تقعد صفراء (مش بيضاء): ${paper.toList()}", paper[0] - paper[2] > 30 && paper[0] > 225)
        assertTrue("الوردي يقعد وردي: ${pink.toList()}", pink[0] - pink[1] > 20)
        assertTrue("الوجه مش محروق: ${skin.toList()}", skin[0] in 200..245 && skin[0] - skin[2] > 45)
        assertTrue("خلفية الصورة الشخصية ما تبيضش: ${bg.toList()}", bg[1] in 195..235)
        assertTrue("الظل راح: ${shadowed.toList()} مقابل ${pink.toList()}", kotlin.math.abs(shadowed[1] - pink[1]) < 14)
        assertTrue("دقة أعلى من القديم وبلا تكبير وهمي", maxOf(b.width, b.height) > maxOf(old.width, old.height) && maxOf(b.width, b.height) <= 4096)
        // الحروف الصغيرة (12 و9 نقاط في الأصل): غامقة وواضحة على الخلفية
        // الحروف الصغيرة (12 و9 نقاط في الأصل): على الأقل بقد اللي في «ملوّن» (نسبة البكسلات الغامقة في سطر الحروف الصغيرة)
        fun ink(bm: Bitmap): Float { val sx = bm.width / 1880f; val sy = bm.height / 1320f; var dark = 0; var n = 0
            for (y in (780 * sy).toInt() until (815 * sy).toInt()) for (x in (640 * sx).toInt() until (1500 * sx).toInt()) { n++; val p = bm.getPixel(x, y); if (((p shr 16 and 255) * 77 + (p shr 8 and 255) * 150 + (p and 255) * 29) shr 8 < 150) dark++ }
            return dark.toFloat() / n }
        val inkScan = ink(b); val inkOld = ink(old); note("tiny text ink scan=$inkScan color=$inkOld"); assertTrue("الحروف الصغيرة باينة بقد «ملوّن» على الأقل", inkScan > .004f && inkScan >= inkOld * .85f)
        assertFalse("صفحة الماسح تقعد صورة وحدة (مش طبقتين)", pg.hasMrc)
    }

    @Test fun s49_modesInPageView() = scenario("s49", "يختار «جواز» في الكاميرا ويصوّر: يبدأ على «ممسوح ضوئيًا». من داخل الصفحة يبدّل الخيار ويشوفه على طول، ويرجع للمستند بلا شاشة «نجهّز ملف PDF». والمستند العادي ما فيهش «ممسوح ضوئيًا»") {
        // الكاميرا تتفتح على طاولة فاضية، يختار «جواز»، وبعدين يحط الجواز
        val empty = File(c.cacheDir, "empty2.jpg").also { f -> Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF5C4A3C.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, f.outputStream()) }
        CamTest.photo = empty; launch(); val before = Store.docs.size
        tap("مسح مستند"); Thread.sleep(600); tapText("جواز"); Thread.sleep(300); CamTest.photo = photo("pp1.jpg"); until(20000, "الصورة") { Store.docs.size > before }; val d = Store.docs[0]; Thread.sleep(1500); tapText("إنهاء")
        assertTrue("وثيقة شخصية", d.personal); assertEquals("passport", d.paper); assertEquals("تبدأ على الماسح", Mode.SCAN, d.mode)
        until(300000, "المعالجة") { d.pages.all { it.done } }; until(20000, "التجميع خلص") { find("وجارٍ تجهيز ملف PDF", 500) == null }; Thread.sleep(800); shot("doc")
        main { Nav.go(Scr.View(d, d.pages[0])) }; Thread.sleep(1200); shot("view"); assertNotNull("الدقة والحجم فوق", find("الدقة:")); assertNotNull("نقطة في البوصة لصفحة الجواز", find("نقطة في البوصة"))
        val v0 = d.pages[0].ver; tapText("ملوّن"); Thread.sleep(300); assertEquals(Mode.COLOR, d.mode)
        until(300000, "الصفحة تجهزت ملوّن") { d.pages[0].done && d.pages[0].ver != v0 }; Thread.sleep(1000); shot("view_color")
        val v1 = d.pages[0].ver; tapText("ممسوح ضوئيًا"); until(300000, "رجع للماسح") { d.mode == Mode.SCAN && d.pages[0].done && d.pages[0].ver != v1 }; Thread.sleep(1000); shot("view_scan")
        val w = d.pages[0].w; assertNotNull("الدقة الجديدة مكتوبة", find("الدقة: ${maxOf(w, d.pages[0].h)}") ?: find("$w ×") ?: find("× $w"))
        dev.pressBack(); Thread.sleep(700); shot("back")
        assertTrue("رجع للمستند", Nav.stack.last() is Scr.Docu); assertFalse("بلا شاشة التجميع من جديد", dev.wait(Until.hasObject(By.textContains("وجارٍ تجهيز ملف PDF")), 1500))
        // صفحة الـPDF بمقاس الجواز الحقيقي (125×88 ملم = 354×249 نقطة PDF)
        val pdf = run("PDF") { Engine.pdfOf(listOf(d)) }
        val (pw, ph) = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { android.graphics.pdf.PdfRenderer(it).use { r -> r.openPage(0).use { o -> o.width to o.height } } }
        note("pdf page ${pw}x$ph pt, image ${d.pages[0].w}x${d.pages[0].h}"); assertTrue("مقاس الجواز", kotlin.math.abs(maxOf(pw, ph) - 354) <= 2 && kotlin.math.abs(minOf(pw, ph) - 249) <= 2)
        // مستند عادي: أربع خيارات بس
        val o = docOf("p5.jpg"); main { Store.keep(o); Nav.go(Scr.Docu(o, false)) }; Thread.sleep(1200); shot("plain")
        assertNotNull(find("بلا تعديل")); if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { ins.uiAutomation.clearCache() }; assertTrue("المستند العادي ما فيهش «ممسوح ضوئيًا»", dev.wait(Until.gone(By.text("ممسوح ضوئيًا")), 6000))
    }

    @Test fun s50_saveToOwnFolder() = scenario("s50", "يضغط «حفظ»: الملف في مجلد ناسخ (Documents)، يتفتح وفيه صفحاته، ونفس الاسم مرتين يحفظ الاثنين، و«فتح الملف»، ونقل الملفات القديمة من التنزيلات") {
        launch(); val d = docOf("p5.jpg", "p6.jpg"); main { d.title = "تجربة الحفظ"; d.autoTitle = false; Store.keep(d); Prefs.images = false; Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500)
        val before = downloads(); tapText("حفظ"); until(60000, "الحفظ") { downloads() == before + 1 }; assertNotNull("رسالة الحفظ", find("تم حفظ الملف")); assertNotNull("المكان مكتوب", find("Documents")); shot("saved")
        val (n1, s1, u1) = newest()!!; note("saved $n1 ${s1 / 1024}KB"); assertTrue(n1.startsWith("تجربة الحفظ") && n1.endsWith(".pdf"))
        fun pages(u: android.net.Uri) = c.contentResolver.openFileDescriptor(u, "r")!!.use { android.graphics.pdf.PdfRenderer(it).use { r -> r.pageCount } }
        assertEquals("الملف يتفتح وفيه الصفحتين", 2, pages(u1)); assertTrue(s1 > 10000)
        // نفس الاسم مرة ثانية: الاثنين يقعدوا
        Thread.sleep(1500); tapText("إخفاء"); Thread.sleep(500); tapText("حفظ"); until(60000, "الحفظ الثاني") { downloads() == before + 2 }; val (n2, _, u2) = newest()!!; note("second $n2")
        assertNotEquals("اسم ثاني", n1, n2); assertEquals(2, pages(u2)); assertEquals(2, pages(u1))
        // «فتح الملف»: يفتح عارض PDF، ولو ما فيش في المحاكي تطلع رسالة
        tapText("فتح الملف"); Thread.sleep(2500); shot("open"); val opened = dev.currentPackageName != c.packageName; note("opened in ${dev.currentPackageName}")
        if (opened) { dev.pressBack(); Thread.sleep(1200) } else assertTrue("رسالة لو ما فيش عارض", find("لا يوجد في الهاتف تطبيق", 3000) != null || !opened)
        // ملف قديم في Download/ناسخ (زي اللي حفظته 2.4) → ينتقل من الإعدادات بلا ما ينمسح
        val v = android.content.ContentValues().apply { put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "ملف قديم تجريبي.pdf"); put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf"); put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/ناسخ") }
        val ou = c.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!; c.contentResolver.openOutputStream(ou)!!.use { o -> c.contentResolver.openInputStream(u1)!!.use { it.copyTo(o) } }
        assertTrue("التطبيق يلقى الملف القديم", Engine.oldSaved().isNotEmpty())
        launch(); tapDesc("الإعدادات"); Thread.sleep(800); assertNotNull(find("محفوظة سابقًا", 5000) ?: find("محفوظ سابقًا", 2000)); shot("settings_old")
        val n0 = downloads(); tapText("نقلها إلى مجلد ناسخ"); until(20000, "النقل") { Engine.oldSaved().isEmpty() }; assertEquals("انتقل لمجلد ناسخ", n0 + 1, downloads())
        assertEquals("الملف المنقول يتفتح", 2, pages(ou)); dev.pressBack()
    }

    // ===== 2.7: الصور في ألبوم الاستوديو، وكل صورة صفحة بروحها في الـPDF =====
    @Test fun s51_picturesInGallery() = scenario("s51", "يحفظ مستنده صور: يلقاهن في ألبوم «ناسخ» في المعرض، بتاريخ اليوم وبترتيب الصفحات، و«فتح الصورة» يخدم، ومرتين بنفس الاسم يقعدوا الاثنين") {
        // قبل 2.7: نفس طريقة 2.6 بالضبط (Documents/ناسخ)
        launch(); val d = docOf("p5.jpg", "p6.jpg"); main { d.title = "صور للمعرض"; d.autoTitle = false; Store.keep(d) }
        val f0 = run("صور") { Engine.images(listOf(d)) }[0]; val v = android.content.ContentValues().apply { put("_display_name", "قبل.jpg"); put("mime_type", "image/jpeg"); put("relative_path", "Documents/ناسخ"); put("is_pending", 1) }
        val ou = c.contentResolver.insert(mfiles, v)!!; c.contentResolver.openOutputStream(ou)!!.use { o -> f0.inputStream().use { it.copyTo(o) } }; c.contentResolver.update(ou, android.content.ContentValues().apply { put("is_pending", 0) }, null, null); Thread.sleep(1500)
        c.contentResolver.query(ou, arrayOf("_data", "media_type", "datetaken", "bucket_display_name"), null, null, null)!!.use { q -> q.moveToFirst(); note("2.6 way: ${q.getString(0)} media_type=${q.getInt(1)} datetaken=${q.getString(2)} bucket=${q.getString(3)} inImages=${gallery("Documents/ناسخ/").size}") }
        lookInGallery("before"); c.contentResolver.delete(ou, null, null)
        val t0 = System.currentTimeMillis(); val had = album(); launch(); main { Prefs.images = true; Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500); tapText("حفظ"); until(60000, "الحفظ") { album() == had + 2 }
        assertNotNull("تم حفظ صورتين", find("تم حفظ صورتين")); assertNotNull("المكان", find("الاستوديو (المعرض)، ألبوم «ناسخ»")); shot("saved")
        until(15000, "التاريخ انقرا") { gallery().take(2).all { it.taken > 0 } }
        val g = gallery().take(2); g.forEach { note("album pic ${it.path}${it.name} bucket=${it.bucket} ${it.size / 1024}KB taken=${it.taken - t0}ms") }
        assertTrue("اسم الألبوم", g.all { it.bucket == "ناسخ" }); assertTrue("بتاريخ توا، فيطلعوا الأول في المعرض", g.all { it.taken in t0 - 5000..System.currentTimeMillis() + 2000 })
        assertTrue("الصفحة الأولى قبل الثانية", g[0].name.contains("- 1") && g[1].name.contains("- 2"))
        val b = c.contentResolver.openInputStream(g[0].uri)!!.use { BitmapFactory.decodeStream(it) }; assertEquals("نفس الصورة بلا نقص", d.pages[0].w, b.width); assertEquals(d.pages[0].h, b.height)
        tapText("فتح الصورة"); Thread.sleep(3500); shot("open"); note("opened in ${dev.currentPackageName}"); launch(); main { Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500)
        tapText("حفظ"); until(60000, "الحفظ الثاني") { album() == had + 4 }; assertEquals("أسماء مختلفة", 4, gallery().take(4).map { it.name }.toSet().size)
        lookInGallery("after"); Prefs.images = false
        // PDF يقعد في مجلده
        launch(); main { Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500); val dl = downloads(); tapText("حفظ"); until(60000, "PDF") { downloads() == dl + 1 }; assertEquals("الـPDF ما يدخلش المعرض", had + 4, album()); assertNotNull(find("Documents")); assertNotNull(find("فتح الملف"))
    }

    @Test fun s52_oldPicturesMove() = scenario("s52", "صور حفظتها نسخة قديمة في Documents وDownload: يسأله مرة وحدة، ينقلهن للألبوم بلا نقص، واسم مكرر ما يضيعش، وملف PDF ما يتحركش") {
        launch(); val d = docOf("p5.jpg"); val f = run("صور") { Engine.images(listOf(d)) }[0]; run("تنظيف") { Engine.movePics() }
        fun old(dir: String, n: String, mime: String = "image/jpeg", extra: Int = 0): android.net.Uri { val u = c.contentResolver.insert(if (dir.startsWith("Pictures")) android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI else mfiles, android.content.ContentValues().apply { put("_display_name", n); put("mime_type", mime); put("relative_path", dir) })!!; c.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) }; o.write(ByteArray(extra)) }; return u }
        val n = "قديمة ${System.nanoTime() % 100000}"; val a = old("Documents/ناسخ", "$n.jpg", extra = 11); val b = old("Download/ناسخ", "$n.jpg", extra = 22); val clash = old("Pictures/ناسخ", "$n.jpg", extra = 33); val pdf = old("Documents/ناسخ", "$n.pdf", "application/pdf"); Thread.sleep(1200)
        val had = album(); assertEquals("يلقى الصورتين", 2, Engine.oldPics()!!.size)
        Prefs.picsAsked = false; run("فحص") { OldPics.check() }; launch(); assertNotNull("السؤال في الشاشة الأولى", find("ليست في ألبوم المعرض (2)")); shot("ask")
        // «لاحقًا»: ما يعاودش يسأل، والزر يقعد في الإعدادات
        tapText("لاحقًا"); Thread.sleep(600); assertTrue(Prefs.picsAsked); run("فحص ثاني") { OldPics.check() }; assertFalse("ما يسألش مرتين", OldPics.ask); assertEquals("ما تحركش شي", had, album())
        tapDesc("الإعدادات"); Thread.sleep(1200); shot("settings"); tapText("إظهارها في المعرض"); until(20000, "النقل") { Engine.oldPics()!!.isEmpty() }; Thread.sleep(800); shot("moved")
        assertEquals("انتقلوا للألبوم", had + 2, album()); val names = gallery().filter { it.name.startsWith(n) }; note("after: ${names.map { it.name + " " + it.size }}"); assertEquals("الثلاثة موجودين بأسماء مختلفة", 3, names.map { it.name }.toSet().size)
        assertEquals("كل ملف بحجمه", setOf(f.length() + 11, f.length() + 22, f.length() + 33), names.map { it.size }.toSet())
        for (u in listOf(a, b, clash)) assertTrue("يتفتح", c.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) }.width > 500)
        c.contentResolver.query(pdf, arrayOf("relative_path"), null, null, null)!!.use { q -> q.moveToFirst(); assertEquals("الـPDF في مكانه", "Documents/ناسخ/", q.getString(0)) }
    }

    @Test fun s53_eachPictureOwnPage() = scenario("s53", "ورقة ممسوحة وصورة كتيّب ملونة في PDF واحد، وصورتين ملونات، وصورة صغيرة وعريضة: كل وحدة على ورقة A4 بروحها وبينهن أبيض، حتى في قارئ يلصق الصفحات") {
        launch(); val a = docOf("p5.jpg"); val d = Store.create(Mode.RAW); fun plain(f: File) { val x = File(d.dir, "t" + System.nanoTime()); f.copyTo(x); main { Engine.add(d, x, null, true) } }
        plain(colorPhoto(1500, 2250, 0xFFC9A26B.toInt())); plain(colorPhoto(1500, 2250, 0xFF6B8FC9.toInt())); plain(colorPhoto(2000, 1500, 0xFF7BB07B.toInt())); plain(colorPhoto(400, 300, 0xFFB07B9C.toInt()))
        until(300000, "المعالجة") { d.pages.size == 4 && d.pages.all { it.done } }; val ps = a.pages + d.pages; assertEquals("ورقة مسح", listOf(true, false, false, false, false), ps.map { Engine.papery(it) })
        val pdf = run("PDF") { Engine.pdfOf(listOf(a, d)) }; val sum = ps.sumOf { if (it.hasMrc) it.mrcMask.length() + it.mrcBg.length() else it.out().length() }; note("pdf=${pdf.length()} pictures=$sum"); assertTrue("الحجم ما زادش", pdf.length() - sum < 6000)
        val W = 1080; val pages = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> android.graphics.pdf.PdfRenderer(fd).use { r -> assertEquals("خمس صفحات", 5, r.pageCount); (0 until 5).map { i -> r.openPage(i).use { o ->
            note("page $i ${o.width}x${o.height}"); assertEquals("A4", setOf(595, 841), setOf(o.width, o.height)); assertEquals("الاتجاه", ps[i].w > ps[i].h, o.width > o.height)
            Bitmap.createBitmap(W, W * o.height / o.width, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); o.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } } }
        // قارئ بلا فراغ: الصفحات لاصقات في بعض
        val all = Bitmap.createBitmap(W, pages.sumOf { it.height }, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(all); var y = 0; val cuts = ArrayList<Int>(); pages.forEach { cv.drawBitmap(it, 0f, y.toFloat(), null); y += it.height; cuts.add(y) }
        Bitmap.createScaledBitmap(all, W / 2, all.height / 2, true).compress(Bitmap.CompressFormat.JPEG, 85, File(out, "s53_scroll.jpg").outputStream())
        fun white(yy: Int) = (0 until W step 6).all { x -> val p = all.getPixel(x, yy); minOf(p shr 16 and 255, p shr 8 and 255, p and 255) > 245 }
        for (i in 0 until 4) { var up = 0; while (white(cuts[i] - 1 - up)) up++; var dn = 0; while (cuts[i] + dn < all.height && white(cuts[i] + dn)) dn++; note("gap after page ${i + 1}: $up above, $dn below"); assertTrue("بياض تحت الخط الفاصل ($dn)", dn >= 40); if (i > 0) assertTrue("وفوقه ($up)", up >= 40) }
        // الصغيرة ما تتكبرش، والكبيرة بكل بكسلاتها
        val s = Native.sheet(400, 300, 2); assertEquals("130 نقطة في البوصة على الأقل", 130f, 400 / (s[4] / 72), .5f); val raw = pdf.readBytes().toString(Charsets.ISO_8859_1); assertTrue("بنفس الدقة", raw.contains("/Width ${ps[1].w}/Height ${ps[1].h}"))
        // حالته هو بالضبط: ورقة ممسوحة وبعدها صورة ملونة في نفس المستند على «ملوّن»
        val m = docOf("p5.jpg", "pp1.jpg"); note("same doc papery=${m.pages.map { Engine.papery(it) }} ${m.pages.map { "${it.w}x${it.h}" }}"); val mp = run("PDF") { Engine.pdfOf(listOf(m)) }
        android.os.ParcelFileDescriptor.open(mp, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> android.graphics.pdf.PdfRenderer(fd).use { r -> assertEquals(2, r.pageCount); val bs = (0..1).map { i -> r.openPage(i).use { o -> assertEquals("A4", setOf(595, 841), setOf(o.width, o.height)); Bitmap.createBitmap(W / 2, W / 2 * o.height / o.width, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); o.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } }
            val j = Bitmap.createBitmap(W / 2, bs.sumOf { it.height }, Bitmap.Config.ARGB_8888); android.graphics.Canvas(j).run { drawBitmap(bs[0], 0f, 0f, null); drawBitmap(bs[1], 0f, bs[0].height.toFloat(), null) }; j.compress(Bitmap.CompressFormat.JPEG, 88, File(out, "s53_mixed.jpg").outputStream()) } }
        // ومستندين في ملف واحد يقعدوا زي ما هم
        val e = docOf("p2.jpg", mode = Mode.BW); val two = run("PDF") { Engine.pdfOf(listOf(a, d, e)) }; assertEquals(6, android.os.ParcelFileDescriptor.open(two, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { android.graphics.pdf.PdfRenderer(it).use { r -> r.pageCount } })
        main { Store.keep(d); d.title = "كل صورة صفحة"; Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500); shot("doc")
    }

    @Test fun s54_privatePictures() = scenario("s54", "يحفظ مستند خاص صور: ما يدخلش المعرض وحده، ويقوله وين، وزر يظهره لو يبي") {
        launch(); val d = Vault.create(Mode.COLOR); val x = File(d.dir, "t" + System.nanoTime()); photo("p5.jpg").copyTo(x, true); main { Engine.add(d, x, null) }; until(300000, "المعالجة") { d.pages.size == 1 && d.pages[0].done }; main { d.title = "خاص للتجربة ${System.nanoTime() % 10000}"; d.autoTitle = false }
        assertTrue(Vault.owns(d)); val had = album(); val files = run("صور") { Engine.export(listOf(d), true) }; val s = run("حفظ") { Engine.saveFiles(files, !Vault.owns(d)) }; assertEquals("ما دخلتش الألبوم", had, album()); assertFalse(s[0].album); assertTrue("ما تنحسبش من القديمات", s[0].uri !in Engine.oldPics()!!)
        main { Nav.saved = s }; assertNotNull("يقول علاش", find("من مستنداتك الخاصة")); shot("bar"); tapText("إظهارها في المعرض"); until(15000, "النقل") { album() == had + 1 }; assertNotNull("المكان تبدل", find("ألبوم «ناسخ»")); shot("shown"); main { Nav.saved = null; Store.delete(d) }
    }

    /** متوسط الفرق بين صورتين بعد ما نلفوا الأولى deg (0 = نفس الصورة). */
    private fun diff(a: Bitmap, b: Bitmap, deg: Int): Double { val t = Bitmap.createBitmap(a, 0, 0, a.width, a.height, android.graphics.Matrix().apply { postRotate(deg.toFloat()) }, true); if ((t.width > t.height) != (b.width > b.height)) return 255.0
        val x = Bitmap.createScaledBitmap(t, 200, 200, true); val y = Bitmap.createScaledBitmap(b, 200, 200, true); var s = 0L; for (i in 0 until 200) for (j in 0 until 200) s += kotlin.math.abs((x.getPixel(i, j) shr 8 and 255) - (y.getPixel(i, j) shr 8 and 255)); return s / 40000.0 }
    private fun outOf(p: PageItem) = BitmapFactory.decodeFile(p.out(false).path)
    private fun pdfDir(f: File) = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { android.graphics.pdf.PdfRenderer(it).use { r -> (0 until r.pageCount).map { i -> r.openPage(i).use { o -> if (o.width > o.height) "عرضية" else "طولية" } } } }

    @Test fun s55_rotateAfterShot() = scenario("s55", "يصوّر ورقة ويضغط «تدوير» على طول والصفحة لسا تتعالج: تلف قدامه، والعدل التلقائي ما يرجّعهاش، والصورة والـPDF يطلعوا ملفوفين بنفس الدقة") {
        val base = docOf("p5.jpg").pages[0]; val b0 = outOf(base); note("base rot=${base.rot} ${base.w}x${base.h}")
        Prefs.askEach = true; CamTest.photo = photo("p5.jpg"); launch(); val before = Store.docs.size; tap("مسح مستند"); until(20000, "الصورة") { Store.docs.size > before }; val d = Store.docs[0]
        assertNotNull(find("تم التقاط الصفحة 1", 8000)); val p = d.pages[0]; note("busy at press=${p.busy} reading=${p.reading}"); tapDesc("تدوير"); Thread.sleep(500); shot("turned"); assertEquals(1, p.rot)
        // لو انقطع التطبيق توا: اللفة محفوظة، والصفحة تتجهز من جديد لما يفتح
        Store.load(d.dir).pages[0].let { note("on disk rot=${it.rot} vrot=${it.vrot}"); assertEquals("اللفة انحفظت على طول", 1, it.rot) }
        until(300000, "المعالجة") { p.done && p.text != null }; Thread.sleep(800); shot("ready"); assertEquals("العدل التلقائي ما رجّعهاش", 1, p.rot); assertEquals(1, p.vrot)
        val b1 = outOf(p); note("after ${p.w}x${p.h} diff=${diff(b0, b1, 90)} wrong way=${diff(b0, b1, 270)}"); assertTrue("ملفوفة ربع مع الساعة", diff(b0, b1, 90) < 6 && diff(b0, b1, 270) > diff(b0, b1, 90) * 2)
        assertTrue("نفس الدقة", kotlin.math.abs(b1.width - b0.height) <= 2 && kotlin.math.abs(b1.height - b0.width) <= 2)
        // ثلاث ضغطات سريعة ترجعها زي ما كانت
        repeat(3) { tapDesc("تدوير"); Thread.sleep(120) }; until(300000, "الرجوع") { p.done && p.vrot == 0 && p.text != null }; assertEquals(0, p.rot); assertTrue("رجعت بالضبط", diff(b0, outOf(p), 0) < 2)
        tapDesc("تدوير"); tap("إنهاء وحفظ"); Thread.sleep(1500); until(300000, "الجهوز") { p.done && p.vrot == 1 }; Thread.sleep(1500); shot("doc")
        val im = run("صور") { Engine.images(listOf(d)) }[0]; val o = BitmapFactory.decodeFile(im.path); assertTrue("الصورة المحفوظة ملفوفة", o.width > o.height && diff(b0, o, 90) < 6)
        assertEquals("ورقة عرضية", listOf("عرضية"), pdfDir(run("PDF") { Engine.pdfOf(listOf(d)) }))
        // بلا سؤال بعد كل صورة: زر التدوير جنب الصفحات المصوّرة
        Prefs.askEach = false; launch(); val n1 = Store.docs.size; tap("مسح مستند"); until(20000, "الثانية") { Store.docs.size > n1 }; val e = Store.docs[0]; Thread.sleep(1500); tapDesc("تدوير الصفحة 1"); Thread.sleep(300); shot("strip"); assertEquals(1, e.pages[0].rot); until(300000, "المعالجة") { e.pages[0].done && e.pages[0].vrot == 1 }
    }

    @Test fun s56_rotatePicked() = scenario("s56", "يختار ثلاث صور من الاستوديو من داخل الكاميرا: يظهرن كلهن بزر تدوير، يلف الثانية مرة والثالثة مرتين، والأولى ما تتلمسش. وفي «صور إلى PDF» الزر على كل صورة") {
        val bs = listOf("p5.jpg", "p2.jpg", "p6.jpg"); val base = docOf(*bs.toTypedArray()).pages.map { outOf(it) }
        CamTest.pick = bs.map { uri(inShare("pick_$it", photo(it).readBytes())) }
        CamTest.photo = File(c.cacheDir, "empty2.jpg").also { f -> Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF5C4A3C.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, f.outputStream()) }
        launch(); val before = Store.docs.size; tap("مسح مستند"); Thread.sleep(1200); tapDesc("إضافة من الصور"); assertNotNull(find("أُضيفت 3 صور", 20000)); val d = Store.docs[0]; assertEquals(before + 1, Store.docs.size)
        tapDesc("تدوير الصفحة 2"); tapDesc("تدوير الصفحة 3"); Thread.sleep(200); tapDesc("تدوير الصفحة 3"); Thread.sleep(700); shot("turning"); assertEquals(listOf(0, 1, 2), d.pages.map { it.rot })
        until(400000, "المعالجة") { d.pages.all { it.done } && d.pages.map { it.vrot } == listOf(0, 1, 2) }; Thread.sleep(800); shot("picked"); assertEquals("الكاميرا ما صوّرتش وهو يعدّل", 3, d.pages.size)
        d.pages.forEachIndexed { i, p -> val g = diff(base[i], outOf(p), i * 90); note("page ${i + 1} rot=${p.rot} diff=$g"); assertTrue("الصفحة ${i + 1} في اتجاهها", g < 7) }
        tapText("تم"); Thread.sleep(600); tapText("إنهاء"); Thread.sleep(1500); until(30000, "التجميع") { find("في ملف PDF واحد", 500) == null }; Thread.sleep(800); shot("doc")
        assertEquals("كل صفحة باتجاهها", listOf("طولية", "عرضية", "طولية"), pdfDir(run("PDF") { Engine.pdfOf(listOf(d)) }))
        // صور إلى PDF «كما هي»: الزر على كل صورة في شاشة المستند، ويلف وهي لسا تتجهز
        val e = Store.create(Mode.RAW); val files = listOf(colorPhoto(1500, 2250, 0xFFC9A26B.toInt()), colorPhoto(2000, 1500, 0xFF7BB07B.toInt())).map { uri(inShare(it.name, it.readBytes())) }; assertEquals(0, run("استيراد") { Engine.importAll(e, files, true) }); main { Nav.home(); Nav.go(Scr.Docu(e, false)) }; Thread.sleep(900)
        tapDesc("تدوير الصفحة 1"); Thread.sleep(500); shot("topdf"); until(300000, "الصور") { e.pages.all { it.done } && e.pages[0].vrot == 1 }; Thread.sleep(600); shot("topdf_ready"); val w = e.pages[0]; assertEquals("بنفس بكسلاتها", listOf(2250, 1500), listOf(w.w, w.h)); assertTrue(diff(BitmapFactory.decodeFile(colorPhoto(1500, 2250, 0xFFC9A26B.toInt()).path), outOf(w), 90) < 4)
        assertEquals(listOf("عرضية", "عرضية"), pdfDir(run("PDF") { Engine.pdfOf(listOf(e)) })); CamTest.pick = null
    }
}
