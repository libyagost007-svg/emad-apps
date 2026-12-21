package ly.emad.nasikh

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** تعبئة نموذج: قراءة رد Gemini، كشف الكتابة المطبوعة، الكتابة في الخانة، والرحلة كاملة من الشاشة الأولى. */
@RunWith(AndroidJUnit4::class)
class FillTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "fillshots").apply { mkdirs() }; private var n = 0
    private fun shot(s: String) { dev.takeScreenshot(File(out, "fill_%02d_%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) }
    private fun tap(t: String) {
        repeat(4) {
            val o = dev.wait(Until.findObject(By.textContains(t)), 15000) ?: dev.wait(Until.findObject(By.descContains(t)), 3000)
            if (o == null) { shot("missing"); fail("لم يظهر: $t") }
            try { o!!.click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(400) }
        }
        fail("ما قدرناش نضغط: $t")
    }
    private fun until(ms: Long, what: String, f: () -> Boolean) { val e = System.currentTimeMillis() + ms; while (!f()) { if (System.currentTimeMillis() > e) { shot("timeout"); fail(what) }; Thread.sleep(100) } }

    // نموذج A4 صناعي: «الاسم:» يمين وتحته خط فاضي على اليسار، و«رقم الهاتف:» وخطه تحت
    private val W = 1240; private val H = 1754
    private fun form(): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE); val cv = Canvas(this)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 40f; typeface = FillInk.font(c); textAlign = Paint.Align.RIGHT }
        cv.drawText("طلب خدمة مصرفية", W / 2f + 160, 140f, p.apply { textSize = 52f })
        p.textSize = 40f; cv.drawText("الاسم:", 1150f, 300f, p); cv.drawText("رقم الهاتف:", 1150f, 420f, p)
        val l = Paint().apply { color = android.graphics.Color.BLACK; strokeWidth = 3f }
        cv.drawLine(150f, 305f, 920f, 305f, l)
        var x = 150f; while (x < 880f) { cv.drawCircle(x, 425f, 2.5f, l); x += 12f }
    }
    private fun source(): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; typeface = FillInk.font(c); textAlign = Paint.Align.RIGHT }
        Canvas(this).apply { drawText("الاسم الكامل: عماد سالم بكار", 1150f, 300f, p); drawText("الهاتف: 0912345678", 1150f, 400f, p) }
    }
    private fun y(v: Float) = (v / H * 1000).toInt(); private fun x(v: Float) = (v / W * 1000).toInt()
    private val reply get() = """{"title":"طلب خدمة مصرفية","fields":[
        {"page":1,"label":"الاسم:","value":"عماد سالم بكار","box":[${y(245f)},${x(150f)},${y(303f)},${x(920f)}],"from":"الاسم الكامل"},
        {"page":1,"label":"رقم الهاتف","value":"0912345678","box":[${y(365f)},${x(150f)},${y(428f)},${x(880f)}],"from":"الهاتف"},
        {"page":1,"label":"عنوان مطبوع","value":"شي","box":[${y(255f)},${x(960f)},${y(310f)},${x(1160f)}],"from":""},
        {"page":1,"label":"التوقيع","value":"","box":[${y(600f)},${x(150f)},${y(660f)},${x(600f)}],"from":""},
        {"page":1,"label":"غلط","value":"x","box":[1,2,3],"from":""}]}"""

    @Test fun logic() {
        val (t, fs) = FillAi.parse("```json\n$reply\n```", 1)
        assertEquals("طلب خدمة مصرفية", t); assertEquals("المربع الغلط ينرمى", 4, fs.size)
        assertEquals("الاسم", fs.first { it.value.startsWith("عماد") }.label)
        assertFalse("الفاضية ما تنكتبش", fs.first { it.label == "التوقيع" }.on)
        val f = form(); FillInk.check(c, listOf(f), fs)
        val name = fs.first { it.label == "الاسم" }; val phone = fs.first { it.label == "رقم الهاتف" }; val printed = fs.first { it.label == "عنوان مطبوع" }
        assertNull("الخط المسطّر مش كتابة: ${FillInk.printedInk(f, name)}", name.problem); assertNull("المنقّط مش كتابة: ${FillInk.printedInk(f, phone)}", phone.problem)
        assertNotNull("الكلام المطبوع ينكشف: ${FillInk.printedInk(f, printed)}", printed.problem); assertFalse(printed.on)
        // نص طويل جدا ما يخشش
        val long = Field(0, "قصير", "نص طويل جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا", RectF(.1f, .2f, .2f, .22f), ""); FillInk.check(c, listOf(f), listOf(long)); assertNotNull("الطويل ينكشف", long.problem)
        // الكتابة: حبر أزرق داخل الخانة، والكلام المطبوع ما يتلمسش
        val o = FillInk.write(c, f, fs, true)
        fun blue(r: RectF): Int { var k = 0; for (yy in (r.top * H).toInt() until (r.bottom * H).toInt()) for (xx in (r.left * W).toInt() until (r.right * W).toInt() step 2) { val p = o.getPixel(xx, yy); if ((p and 255) > (p shr 16 and 255) + 50) k++ }; return k }
        assertTrue("الاسم انكتب", blue(name.box) > 200); assertTrue("الهاتف انكتب", blue(phone.box) > 150); assertEquals("المطبوع ما انكتبش فوقه", 0, blue(printed.box))
        val sf = File(out, "fill_written.png"); sf.outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // الفحص قبل الإرسال
        assertTrue(Sensitive.found("رقم الحساب: ١٢٣٤٥٦٧٨٩٠١")); assertTrue(Sensitive.found("LY38 0010 2030")); assertTrue(Sensitive.found("0912 345 678 90")); assertFalse(Sensitive.found("الاسم عماد، الهاتف 0912345678"))
        assertEquals("مفتاح Gemini غلط، راجعه في الإعدادات", FillAi.why(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""))
        assertEquals("Gemini مش متاح من منطقتك", FillAi.why(400, """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}"""))
    }

    /** الشبكة: النموذج الأول مش موجود، والثاني يرفض إطفاء التفكير، فيعاود بدونه وينجح. */
    @Test fun network() {
        FillPrefs.init(c); FillPrefs.model = ""
        val calls = mutableListOf<String>()
        fun ok(t: String) = 200 to org.json.JSONObject().put("candidates", org.json.JSONArray().put(org.json.JSONObject().put("content", org.json.JSONObject().put("parts",
            org.json.JSONArray().put(org.json.JSONObject().put("text", "نفكر…").put("thought", true)).put(org.json.JSONObject().put("text", t)))))).toString()
        try {
            FillAi.transport = { m, j -> calls.add(m + if (j.contains("thinkingConfig")) "+t" else ""); when {
                m == FillAi.models[0] -> 404 to """{"error":{"code":404,"message":"models/x is not found","status":"NOT_FOUND"}}"""
                j.contains("thinkingConfig") -> 400 to """{"error":{"code":400,"message":"Thinking budget is not supported for this model.","status":"INVALID_ARGUMENT"}}"""
                // الخطوة 1: قراءة المستند الأول. الخطوة 2: المطابقة، ولازم يوصلها اللي انقرا
                j.contains("EXTRACT_FACTS") -> ok("""{"facts":[{"label":"الاسم الكامل","value":"عماد سالم بكار"},{"label":"الهاتف","value":"0912345678"},{"label":"فاضي","value":""}]}""")
                else -> { assertTrue("المعلومات وصلت للمطابقة", j.contains("عماد سالم بكار") && j.contains("FACTS")); ok(reply) }
            } }
            val r = kotlinx.coroutines.runBlocking { FillAi.ask("k", Pages("s", listOf(source()), null), Pages("f", listOf(form()), null)) }
            // القراءة: الأول مش موجود، الثاني يرفض التفكير ثم ينجح. المطابقة: تبدا مباشرة بالنموذج اللي نجح
            assertEquals(listOf(FillAi.models[0] + "+t", FillAi.models[1] + "+t", FillAi.models[1], FillAi.models[1] + "+t", FillAi.models[1]), calls)
            assertEquals(4, r.second.size); assertEquals("طلب خدمة مصرفية", r.first); assertEquals("المعلومة الفاضية تنرمى", 2, r.third.size)
            // ورقة ما انقرا منها شي: رسالة واضحة بدل نموذج فاضي
            FillAi.transport = { _, j -> if (j.contains("EXTRACT_FACTS")) ok("""{"facts":[]}""") else ok(reply) }
            val empty = runCatching { kotlinx.coroutines.runBlocking { FillAi.ask("k", Pages("s", listOf(source()), null), Pages("f", listOf(form()), null)) } }.exceptionOrNull()?.message ?: ""
            assertTrue(empty, empty.contains("ما قدرش يقرا"))
            // اختبار المفتاح: رد سريع بالنموذج والوقت
            calls.clear(); FillPrefs.model = ""; FillAi.transport = { m, _ -> calls.add(m); ok("OK") }
            val p = kotlinx.coroutines.runBlocking { FillAi.ping("k") }; assertTrue(p, p.startsWith("المفتاح شغال") && p.contains(FillAi.models[0]))
            // حد الاستخدام: رسالة واضحة فيها الكود
            FillAi.transport = { _, _ -> 429 to """{"error":{"code":429,"message":"Resource has been exhausted","status":"RESOURCE_EXHAUSTED"}}""" }
            val e = runCatching { kotlinx.coroutines.runBlocking { FillAi.ping("k") } }.exceptionOrNull()?.message ?: ""
            assertTrue(e, e.contains("حد الاستخدام") && e.contains("429"))
        } finally { FillAi.transport = null }
    }

    @Test fun flow() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        FillPrefs.init(c); FillPrefs.key = "test-key"; FillPrefs.paid = false
        FillAi.fake = { _, _ -> Thread.sleep(2500); reply }
        try {
            c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            dev.wait(Until.findObject(By.text("مسح مستند")), 30000); Thread.sleep(1500); shot("home")
            tap("تعبئة نموذج"); Thread.sleep(1200); shot("pick_empty")
            ins.runOnMainSync { FillState.src = Pages("بيانات الزبون", listOf(source()), "الاسم الكامل: عماد سالم بكار\nالهاتف: 0912345678"); FillState.form = Pages("طلب خدمة", listOf(form()), null) }
            Thread.sleep(900); shot("pick_ready")
            tap("عبّي النموذج"); Thread.sleep(700); shot("asking")
            assertTrue("المرحلة والعدّاد ظاهرين", dev.wait(Until.hasObject(By.textContains("نطابقوا مع النموذج")), 3000)); assertNotNull("زر الإلغاء", dev.findObject(By.text("إلغاء")))
            assertTrue("شاشة المراجعة", dev.wait(Until.hasObject(By.textContains("راجع قبل الكتابة")), 30000)); Thread.sleep(1200); shot("review")
            assertNotNull("تنبيه المطبوع ظاهر", dev.findObject(By.textContains("كتابة مطبوعة")))
            val before = Store.docs.size
            tap("اكتب في النموذج")
            until(60000, "ما انعملش مستند جديد") { Store.docs.size == before + 1 }
            val d = Store.docs[0]; until(240000, "الصفحة ما جهزتش") { d.pages.all { it.done } }; Thread.sleep(2500); shot("result")
            assertTrue("الاسم: ${d.title}", d.title.contains("معبّأ"))
            val b = android.graphics.BitmapFactory.decodeFile(d.pages[0].out(false).path); assertNotNull(b)
            var k = 0; for (yy in (b.height * 245f / H).toInt() until (b.height * 303f / H).toInt()) for (xx in (b.width * 150f / W).toInt() until (b.width * 920f / W).toInt() step 2) { val p = b.getPixel(xx, yy); if ((p and 255) > (p shr 16 and 255) + 50) k++ }
            assertTrue("الحبر الأزرق في النسخة المحفوظة ($k)", k > 80)
            // المفتاح في الإعدادات
            dev.pressBack(); Thread.sleep(1000); dev.wait(Until.findObject(By.desc("الإعدادات")), 8000)?.click(); Thread.sleep(1200)
            assertTrue("قسم المفتاح", dev.wait(Until.hasObject(By.textContains("مفتاح Gemini")), 8000))
            // الفحص خطوة بخطوة: قائمة النماذج فيها نموذجين بس، الأول مش موجود عند المفتاح
            FillAi.transport = { m, _ -> if (m == "models") 200 to """{"models":[{"name":"models/${FillAi.models[1]}"},{"name":"models/${FillAi.models[2]}"}]}""" else 200 to """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}""" }
            tap("اختبار المفتاح"); assertTrue("نتيجة الفحص", dev.wait(Until.hasObject(By.textContains("التعبئة تستعمل")), 15000)); shot("settings")
            assertNotNull("النموذج الناقص معلّم", dev.findObject(By.textContains("مش متاح لمفتاحك"))); assertNotNull(dev.findObject(By.textContains("نسخ التقرير")))
            assertEquals("الأقوى المتاح صار الأول", FillAi.models[1], FillPrefs.model); FillAi.transport = null
            ins.runOnMainSync { Store.delete(d) }
        } finally { FillAi.fake = null; FillAi.transport = null; FillPrefs.key = ""; FillPrefs.model = ""; FillState.reset(); ins.runOnMainSync { Nav.home() } }
    }
}
