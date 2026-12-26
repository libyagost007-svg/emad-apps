package ly.emad.nasikh

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import kotlinx.coroutines.launch
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** الرحلة كاملة على ثلاث صور مائلة: التقاط تلقائي، إنهاء، تسمية، أنماط، حفظ. */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "shots").apply { deleteRecursively(); mkdirs() }; private var n = 0; private val log = StringBuilder()
    private fun shot(s: String) { dev.takeScreenshot(File(out, "%02d_%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) }
    private fun tap(t: String) {
        repeat(10) { // العنصر قد يُعاد رسمه بين إيجاده والضغط عليه
            val o = dev.wait(Until.findObject(By.textContains(t)), 15000) ?: dev.wait(Until.findObject(By.descContains(t)), 3000)
            if (o == null) { shot("missing"); fail("لم يظهر: $t") }
            try { o!!.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(700) }
        }
        fail("ما قدرناش نضغط: $t")
    }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what) }; Thread.sleep(50) } }
    private fun addPage(a: String): PageItem { val dd = Store.create(Mode.COLOR); val f = File(dd.dir, "t.jpg"); photo(a).copyTo(f, true); ins.runOnMainSync { Engine.add(dd, f, null) }; val p = dd.pages[0]; Thread.sleep(300); until(300000, a) { p.done }; assertFalse(a, p.failed); return p }
    private fun bmp(p: PageItem) = android.graphics.BitmapFactory.decodeFile(p.out().path)
    /** نسبة البكسلات اللي تحقق الشرط داخل مستطيل محدد بإطار الصفحة الأصلي. */
    private fun frac(p: PageItem, b: android.graphics.Bitmap, u0: Float, v0: Float, u1: Float, v1: Float, f: (Int, Int, Int) -> Boolean): Float {
        val cs = listOf(u0 to v0, u1 to v0, u1 to v1, u0 to v1).map { Frame.fromBase(it.first, it.second, p.rot) }
        val x0 = (cs.minOf { it.first } * b.width).toInt(); val x1 = (cs.maxOf { it.first } * b.width).toInt().coerceAtMost(b.width - 1); val y0 = (cs.minOf { it.second } * b.height).toInt(); val y1 = (cs.maxOf { it.second } * b.height).toInt().coerceAtMost(b.height - 1)
        var n = 0; var k = 0; for (y in y0..y1 step 2) for (x in x0..x1 step 2) { val c = b.getPixel(x, y); n++; if (f(c shr 16 and 255, c shr 8 and 255, c and 255)) k++ }
        return k.toFloat() / maxOf(1, n)
    }
    /** ضغط مطوّل ثم سحب، بأحداث لمس حقيقية. */
    private fun longDrag(a: android.graphics.Point, b: android.graphics.Point) {
        val ua = ins.uiAutomation; val t0 = android.os.SystemClock.uptimeMillis()
        fun ev(act: Int, t: Long, x: Float, y: Float) { val e = android.view.MotionEvent.obtain(t0, t, act, x, y, 0); e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN; ua.injectInputEvent(e, true); e.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN, t0, a.x.toFloat(), a.y.toFloat())
        for (i in 1..10) { Thread.sleep(90); ev(android.view.MotionEvent.ACTION_MOVE, android.os.SystemClock.uptimeMillis(), a.x.toFloat(), a.y.toFloat()) }
        for (i in 1..30) { Thread.sleep(16); val k = i / 30f; ev(android.view.MotionEvent.ACTION_MOVE, android.os.SystemClock.uptimeMillis(), a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k) }
        Thread.sleep(200); ev(android.view.MotionEvent.ACTION_UP, android.os.SystemClock.uptimeMillis(), b.x.toFloat(), b.y.toFloat())
    }
    private fun tapExact(t: String) { repeat(5) { try { dev.wait(Until.findObject(By.text(t)), 8000)!!.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) } }; fail("ما قدرناش نضغط: $t") }
    private fun photo(a: String) = File(c.cacheDir, a).also { f -> ins.context.assets.open(a).use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun flow() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        try {
            CamTest.slow = 3; CamTest.photo = photo("p1.jpg"); Prefs.init(c); Prefs.passMode = false; Prefs.auto = true; Prefs.modeBtn = true; Prefs.askEach = false
            ins.runOnMainSync { Tabs.cur = 0; Nav.home() }
            c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            dev.wait(Until.findObject(By.text("مسح مستند")), 30000); Thread.sleep(900); shot("home_a"); Thread.sleep(2500); shot("home_b")
            dev.findObject(By.text("مسح مستند")).click(); Thread.sleep(700); shot("live_a"); Thread.sleep(300); shot("live_b")
            until(30000, "لم يلتقط تلقائيا") { Store.docs.isNotEmpty() }
            repeat(12) { shot("fx$it") }; CamTest.slow = 1; until(300000, "الأولى") { Store.docs[0].pages[0].done }; Thread.sleep(1500); Thread.sleep(2500); assertEquals("نفس الورقة ما تنلقطش مرتين", 1, Store.docs[0].pages.size)
            CamTest.photo = photo("p2.jpg"); until(30000, "الثانية") { Store.docs[0].pages.size == 2 }; Thread.sleep(2500)
            until(300000, "الثانية جاهزة") { Store.docs[0].pages.all { it.done } }; Thread.sleep(1500); CamTest.photo = photo("p3.jpg"); until(30000, "الثالثة") { Store.docs[0].pages.size == 3 }; Thread.sleep(2000); shot("cam3")
            assertEquals("لا يكرر نفس الورقة", 3, Store.docs[0].pages.size)
            tap("إنهاء"); repeat(5) { shot("merge$it") }
            val d = Store.docs[0]; until(240000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(1600); shot("doc")
            until(120000, "الاقتراحات") { !d.naming }; log.append("title=${d.title} suggestions=${d.suggestions}\n")
            if (d.suggestions.isNotEmpty()) { tapExact(d.suggestions[0]); Thread.sleep(800); assertEquals("اختار العنوان", d.suggestions[0], d.title); shot("titled") }
            d.pages.forEach { log.append("rot=${it.rot} ${it.w}x${it.h} ${it.out().length() / 1024}KB\n") }
            tap("حفظ"); Thread.sleep(1500); shot("saved")
            tap("أبيض وأسود"); Thread.sleep(250); shot("bw_a"); until(240000, "أبيض وأسود") { d.pages.all { it.done && it.bw } }; Thread.sleep(900); shot("bw_b")
            d.pages.forEach { log.append("bw ${it.w}x${it.h} ${it.out().length() / 1024}KB\n") }
            tap("حفظ"); Thread.sleep(1500)
            tap("ملوّن"); until(240000, "ملون") { d.pages.all { it.done && !it.bw } }; Thread.sleep(700)
            dev.findObject(By.text("1")).click(); Thread.sleep(1200); shot("view")
            tap("الحواف"); Thread.sleep(1200); shot("crop"); tap("إلغاء"); Thread.sleep(500)
            tap("إعادة"); until(30000, "الإعادة") { d.pages[0].busy }; until(240000, "الإعادة") { d.pages[0].done }; Thread.sleep(2500); shot("retaken"); assertEquals(3, d.pages.size)
            tap("حذف"); Thread.sleep(700); shot("ask"); (dev.wait(Until.findObject(By.text("حذف الصفحة")), 8000) ?: dev.wait(Until.findObject(By.textStartsWith("حذف الصفحة")), 4000)).also { if (it == null) shot("nodelete") }!!.click(); Thread.sleep(900); assertEquals(2, d.pages.size); shot("deleted")
            dev.pressBack(); Thread.sleep(900); Thread.sleep(800); for (i in 0..2) { dev.wait(Until.findObject(By.desc("الرئيسية")), 5000)?.click(); if (dev.wait(Until.hasObject(By.text("المستندات الممسوحة")), 4000)) break }; Thread.sleep(800); shot("home_after"); run { val b = dev.findObject(By.text("مستند واحد")); assertNotNull("عدد المستندات ظاهر", b); val t = dev.findObject(By.text("مسح مستند")).parent.visibleBounds; assertTrue("العدد كامل داخل البطاقة", b.visibleBounds.bottom <= t.bottom - 4 && b.visibleBounds.height() >= 12) }; assertNull("الشاشة الأولى ما تعرضش المستندات", dev.findObject(By.desc("مشاركة"))); tap("المستندات الممسوحة"); Thread.sleep(1200); shot("library"); tap("مشاركة"); Thread.sleep(2500); shot("share")
            dev.pressBack(); Thread.sleep(800); tap("خيارات"); Thread.sleep(800); shot("menu"); dev.pressBack(); Thread.sleep(600)
            // صورة مظلمة: ترفض وتظهر رسالة الإضاءة
            val dark = File(c.cacheDir, "dark.jpg"); android.graphics.Bitmap.createBitmap(1200, 1600, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0A0812.toInt()) }.let { b -> dark.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
            val dd = Store.create(Mode.COLOR); val f = File(dd.dir, "x.jpg"); dark.copyTo(f, true)
            val pg = ins.runOnMainSync { Engine.add(dd, f, null) }.let { dd.pages[0] }
            until(60000, "الصورة المظلمة") { pg.failed }; assertTrue("الصورة المظلمة تنرفض", pg.dark); Thread.sleep(300); shot("dark")
            log.append("dark rejected ok\n")
            // صفحة من هاتفك عليها شريط خشب في الحافة: لازم ينقص
            val wd = Store.create(Mode.COLOR); val wf = File(wd.dir, "w.jpg"); photo("p4.jpg").copyTo(wf, true)
            ins.runOnMainSync { Engine.add(wd, wf, null) }; val wp = wd.pages[0]
            until(300000, "صفحة الخشب") { wp.done }; assertFalse(wp.failed)
            val ob = android.graphics.BitmapFactory.decodeFile(wp.out().path); var worst = 255
            for (y in ob.height / 10 until ob.height * 9 / 10 step 8) { var s = 0; for (x in 0 until ob.width / 40) { val c = ob.getPixel(x, y); s += ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3 }; worst = minOf(worst, s / (ob.width / 40)) }
            log.append("wood edge darkest=$worst\n"); assertTrue("شريط الخشب انقص", worst > 200)

            // ---------- 1.5 ----------
            // الصبع على الحافة والزاوية المطوية ينشالوا وحدهم
            val fp = addPage("p5.jpg"); val fo = bmp(fp)
            val skin = frac(fp, fo, .80f, .50f, .99f, .62f) { r, g, b -> r - b > 45 && r > 120 }
            log.append("finger rot=${fp.rot} skin=$skin\n"); assertTrue("الصبع انشال", skin < .01f)
            val kp = addPage("p6.jpg"); val ko = bmp(kp)
            val wood = frac(kp, ko, .0f, .0f, .12f, .08f) { r, g, b -> r - b > 40 && r < 220 }
            log.append("fold wood=$wood\n"); assertTrue("الزاوية المطوية تكمّلت", wood < .01f)
            // نفس الصفحة النظيفة ما تتغيّرش: الكتابة في الوسط تقعد
            val ink = frac(kp, ko, .25f, .25f, .95f, .75f) { r, g, b -> r + g + b < 300 }
            log.append("fold ink=$ink\n"); assertTrue("الكتابة باقية", ink > .02f)
            // الممحاة: خط على القلم في إطار الصفحة الأصلي
            val pp = addPage("p7.jpg"); val before = frac(pp, bmp(pp), .2f, .40f, .75f, .56f) { r, g, b -> b - r > 60 }
            val pts = floatArrayOf(.807f, .366f, .119f, .582f).let { a -> FloatArray(4) { i -> val q = Frame.fromBase(a[i / 2 * 2], a[i / 2 * 2 + 1], pp.rot); if (i % 2 == 0) q.first else q.second } }
            ins.runOnMainSync { Engine.erase(pp, listOf(Stroke(.034f, pts))) }; Thread.sleep(200); until(240000, "الممحاة") { pp.done }
            val after = frac(pp, bmp(pp), .2f, .40f, .75f, .56f) { r, g, b -> b - r > 60 }
            log.append("pen before=$before after=$after strokes=${pp.strokes.size}\n"); assertTrue("القلم انمسح", before > .01f && after < before / 5)
            // البحث داخل الكتابة
            assertNotNull("البحث يلقى كلمة من داخل الصفحة", Search.match(d, "اللوائح")); assertNull(Search.match(d, "كلمةغيرموجودة"))
            // وضع البطاقة: وجه وظهر في صفحة A4 وحدة
            Prefs.cardMode = true; CamTest.photo = photo("c1.jpg"); val before2 = Store.docs.size
            ins.runOnMainSync { Nav.home() }; Thread.sleep(1500)
            tapExact("مسح مستند"); Thread.sleep(800); shot("card_live")
            until(30000, "وجه البطاقة") { Store.docs.size > before2 || dev.hasObject(By.textContains("اقلب البطاقة")) }; Thread.sleep(2600)
            CamTest.photo = photo("c2.jpg"); until(60000, "ظهر البطاقة") { Store.docs.size > before2 }
            val cd = Store.docs[0]; until(240000, "البطاقة جاهزة") { cd.pages.isNotEmpty() && cd.pages[0].done }; Thread.sleep(2500)
            assertEquals("بطاقة = صفحة وحدة", 1, cd.pages.size); val cp = cd.pages[0]; assertTrue(cp.card); assertFalse(cp.failed)
            log.append("card ${cp.w}x${cp.h}\n"); assertTrue("صفحة A4", kotlin.math.abs(cp.h.toFloat() / cp.w - 1.414f) < .02f); shot("card_cam")
            Prefs.cardMode = false; tap("إنهاء"); until(60000, "شاشة البطاقة") { dev.hasObject(By.desc("الرئيسية")) }; Thread.sleep(2500); shot("card_doc")
            // ترتيب الصفحات بالسحب: الأولى تنزل مكان الثانية
            ins.runOnMainSync { Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1500); val ids = d.pages.map { it.id }
            // الأرقام ممكن تتحرك شوية وهي تبان: نعاودوا لين نقروا مكانها ثابت
            fun at(t: String): android.graphics.Rect { repeat(8) { try { return dev.wait(Until.findObject(By.text(t)), 5000)!!.visibleBounds } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(400) } }; fail("ما لقيناش $t"); throw IllegalStateException() }
            Thread.sleep(800); val n1 = at("1"); val n2 = at("2")
            val a = android.graphics.Point(n1.centerX(), n1.top - 140); val b = android.graphics.Point(n2.centerX(), n2.top - 140)
            longDrag(a, b); Thread.sleep(1500); shot("reorder")
            log.append("order before=$ids after=${d.pages.map { it.id }}\n"); assertEquals("انسحبت الصفحة", ids[1], d.pages[0].id)
            // البحث من الواجهة، والإعدادات
            ins.runOnMainSync { Nav.home(); Nav.go(Scr.Library) }; Thread.sleep(1200)
            dev.wait(Until.findObject(By.desc("ابحث في مستنداتك")), 5000)?.let { it.click(); it.text = "اللوائح" } ?: run { shot("nosearch"); fail("خانة البحث") }
            Thread.sleep(1500); shot("search"); assertTrue("نتيجة البحث", dev.hasObject(By.textContains("اللوائح")))
            ins.runOnMainSync { Nav.home(); Nav.go(Scr.Settings) }; Thread.sleep(1200); shot("settings")
            assertTrue(dev.hasObject(By.desc("إرسال مباشر لأوتلوك")) || dev.hasObject(By.textContains("إرسال مباشر لأوتلوك"))); tap("إرسال مباشر لأوتلوك"); Thread.sleep(500); val on = Prefs.outlook; tap("إرسال مباشر لأوتلوك"); Thread.sleep(500)
            assertEquals("زر التفعيل يبدّل", !on, Prefs.outlook); shot("settings2")
            ins.runOnMainSync { Nav.home(); Nav.go(Scr.Docu(d, false)) }; Thread.sleep(1200)
            assertFalse("زر أوتلوك ما يطلعش وأوتلوك مش مثبّت", dev.hasObject(By.text("أوتلوك")))
            // شاشة الممحاة من الواجهة
            dev.wait(Until.findObject(By.text("1")), 10000).also { if (it == null) { shot("no_page1"); dev.dumpWindowHierarchy(File(out, "no_page1.xml")) } }!!.click(); Thread.sleep(1200); tap("ممحاة"); Thread.sleep(1500); shot("eraser")
            val area = dev.wait(Until.findObject(By.desc("منطقة المسح")), 5000)!!.visibleBounds
            dev.swipe(area.left + area.width() / 4, area.centerY(), area.right - area.width() / 4, area.centerY() + 30, 40); Thread.sleep(600); shot("eraser2")
            // كلمة «تراجع» كاملة داخل زرها: عرض النص يتّسع للكلمة
            run { val o = dev.findObject(By.text("تراجع")); val w = o.visibleBounds.width(); val p = android.graphics.Paint().apply { textSize = 17f * c.resources.displayMetrics.scaledDensity; typeface = androidx.core.content.res.ResourcesCompat.getFont(c, R.font.tajawal_bold) }
                log.append("undo text w=$w need=${p.measureText("تراجع")}\n"); assertTrue("تراجع مش مقصوصة", w >= p.measureText("تراجع") - 2) }
            tap("تراجع"); Thread.sleep(300); tap("إلغاء"); Thread.sleep(800)

            // ---------- 1.7: أدوات الملفات ----------
            ins.runOnMainSync { Nav.home() }; Thread.sleep(1500); shot("home_tools")
            assertFalse("«تعبئة نموذج» انشالت", dev.hasObject(By.text("تعبئة نموذج")))
            for (t in listOf("صور إلى PDF", "PDF إلى صور", "نسخ النص")) if (!dev.wait(Until.hasObject(By.text(t)), 8000)) { dev.dumpWindowHierarchy(File(out, "tools_tree.xml")); fail("أداة $t في الشاشة الأولى") }
            // صور إلى PDF «كما هي»: صورتين بأبعادهم الأصلية
            val sh = File(c.cacheDir, "share").apply { mkdirs() }
            val imgs = listOf("p5.jpg", "c1.jpg").map { a -> File(sh, a).also { f -> photo(a).copyTo(f, true) }.let { androidx.core.content.FileProvider.getUriForFile(c, "ly.emad.nasikh.files", it) } }
            val td = Store.create(Mode.RAW); var bad = -1
            ins.runOnMainSync { Engine.scope.launch { bad = Engine.importAll(td, imgs, true) } }; until(30000, "استيراد الصور") { bad >= 0 }
            until(240000, "صور إلى PDF") { td.pages.size == 2 && td.pages.all { it.done } }; assertEquals(0, bad)
            td.pages.forEach { log.append("plain ${it.w}x${it.h} failed=${it.failed}\n"); assertFalse(it.failed); assertEquals("بأبعادها الأصلية", .75f, it.w.toFloat() / it.h, .01f) }
            var pdf: File? = null; ins.runOnMainSync { Engine.scope.launch { pdf = Engine.pdf(td) } }; until(60000, "ملف PDF") { pdf != null }
            val pu = androidx.core.content.FileProvider.getUriForFile(c, "ly.emad.nasikh.files", File(sh, "t.pdf").also { pdf!!.copyTo(it, true) })
            assertEquals("صفحتين في الملف", 2, Tools.pageCount(pu))
            // PDF إلى صور
            val pg0 = Tools.renderPage(pu, 0, 800); var inkN = 0; for (y in 0 until pg0.height step 10) for (x in 0 until pg0.width step 10) if ((pg0.getPixel(x, y) and 0xff) < 128) inkN++
            log.append("pdf page0 ${pg0.width}x${pg0.height} dark=$inkN\n"); assertTrue("الصفحة فيها محتوى", inkN > 50)
            var saved = -1; ins.runOnMainSync { Engine.scope.launch { saved = Tools.savePages(pu, listOf(0, 1), "اختبار") {} } }; until(60000, "حفظ الصور") { saved >= 0 }
            assertEquals(2, saved)
            val cnt = c.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Images.Media._ID), android.provider.MediaStore.Images.Media.DISPLAY_NAME + " LIKE ?", arrayOf("اختبار%"), null)?.use { it.count } ?: 0
            log.append("gallery images=$cnt\n"); assertTrue("الصور في المعرض", cnt >= 2)
            // نسخ النص من PDF ومن صورة
            var docPdf: File? = null; ins.runOnMainSync { Engine.scope.launch { docPdf = Engine.pdf(d) } }; until(60000, "PDF المستند") { docPdf != null }
            val du = androidx.core.content.FileProvider.getUriForFile(c, "ly.emad.nasikh.files", File(sh, "d.pdf").also { docPdf!!.copyTo(it, true) })
            var txt: String? = null; ins.runOnMainSync { Engine.scope.launch { txt = Tools.read(du) { _, _ -> } } }; until(240000, "قراءة PDF") { txt != null }
            log.append("pdf text chars=${txt!!.length} has=${txt!!.contains("الإجازات") || txt!!.contains("إجازة")}\n"); assertTrue("نص الـPDF", txt!!.contains("إجازة") || txt!!.contains("الإجازات"))
            val iu = androidx.core.content.FileProvider.getUriForFile(c, "ly.emad.nasikh.files", File(sh, "p2.jpg").also { photo("p2.jpg").copyTo(it, true) })
            var itxt: String? = null; ins.runOnMainSync { Engine.scope.launch { itxt = Tools.read(iu) { _, _ -> } } }; until(240000, "قراءة الصورة") { itxt != null }
            log.append("image text chars=${itxt!!.length}\n"); assertTrue("نص الصورة", itxt!!.contains("إجازة") || itxt!!.contains("الإجازات"))
            // الشاشات نفسها
            tapExact("صور إلى PDF"); Thread.sleep(1200); shot("tool_topdf"); assertTrue("كما هي", dev.wait(Until.hasObject(By.text("كما هي")), 6000)); dev.pressBack(); Thread.sleep(900)
            tapExact("PDF إلى صور"); Thread.sleep(1200); shot("tool_split"); assertTrue("اختار ملف PDF", dev.wait(Until.hasObject(By.text("اختار ملف PDF")), 6000)); dev.pressBack(); Thread.sleep(900)
            tapExact("نسخ النص"); Thread.sleep(1200); shot("tool_text"); assertTrue("اختار PDF أو صورة", dev.wait(Until.hasObject(By.text("اختار PDF أو صورة")), 6000)); dev.pressBack(); Thread.sleep(900)
        } catch (t: Throwable) { log.append(t.stackTraceToString()); throw t } finally { File(out, "log.txt").writeText(log.toString()) }
    }
}
