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
        cv.drawRect(100f, 1250f, 370f, 1520f, Paint().apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = android.graphics.Color.BLACK }); cv.drawText("رمز التحقق QR", 360f, 1560f, p.apply { textSize = 28f })
    }
    private fun source(): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; typeface = FillInk.font(c); textAlign = Paint.Align.RIGHT }
        Canvas(this).apply { drawText("الاسم الكامل: عماد سالم بكار", 1150f, 300f, p); drawText("الهاتف: 0912345678", 1150f, 400f, p); drawBitmap(qr(300), 120f, 1320f, null) }
    }
    private val QR = "https://verify.example.ly/doc/7F3A-22B9"
    private fun qr(n: Int): Bitmap { val m = com.google.zxing.qrcode.QRCodeWriter().encode(QR, com.google.zxing.BarcodeFormat.QR_CODE, n, n); return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply { for (yy in 0 until n) for (xx in 0 until n) setPixel(xx, yy, if (m[xx, yy]) android.graphics.Color.BLACK else android.graphics.Color.WHITE) } }
    private fun decode(b: Bitmap): String? = runCatching {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        com.google.zxing.MultiFormatReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(b.width, b.height, px))), mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)).text
    }.getOrNull()
    private fun y(v: Float) = (v / H * 1000).toInt(); private fun x(v: Float) = (v / W * 1000).toInt()
    private val reply get() = """{"title":"طلب خدمة مصرفية","fields":[
        {"page":1,"label":"الاسم:","value":"عماد سالم بكار","box":[${y(245f)},${x(150f)},${y(303f)},${x(920f)}],"from":"الاسم الكامل"},
        {"page":1,"label":"رقم الهاتف","value":"0912345678","box":[${y(365f)},${x(150f)},${y(428f)},${x(880f)}],"from":"الهاتف"},
        {"page":1,"label":"عنوان مطبوع","value":"شي","box":[${y(255f)},${x(960f)},${y(310f)},${x(1160f)}],"from":""},
        {"page":1,"label":"التوقيع","value":"","box":[${y(600f)},${x(150f)},${y(660f)},${x(600f)}],"from":""},
        {"page":1,"label":"غلط","value":"x","box":[1,2,3],"from":""}],
        "font":"geometric",
        "elements":[{"kind":"qr","src_page":1,"src_box":[${y(1300f)},${x(100f)},${y(1640f)},${x(440f)}],"page":1,"box":[${y(1250f)},${x(100f)},${y(1520f)},${x(370f)}]},
                    {"kind":"stamp","src_page":1,"src_box":[10,10,100,100],"page":1,"box":[10,10,100,100]},
                    {"kind":"signature","src_page":1,"src_box":[10,10,100,100],"page":1,"box":[10,10,100,100]}]}"""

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
        // العناصر: QR بس، والختم والتوقيع يترموا
        val els = FillAi.elements(reply, 1, 1); assertEquals("الختم والتوقيع ما ينقلوش", listOf("qr"), els.map { it.kind }); assertEquals("geometric", FillAi.fontOf(reply))
        val o2 = FillInk.write(c, f, fs, false, "geometric", els, listOf(source())); File(out, "fill_written_qr.png").outputStream().use { o2.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals("رمز QR انتقل للمربع وينقرا", QR, decode(Bitmap.createBitmap(o2, 90, 1240, 290, 290)))
        // حجم الكتابة قريب من حجم «الاسم:» المطبوع، والكتابة فوق الخط مش عليه
        fun inkRows(b: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): IntRange? { var a = -1; var z = -1; for (yy in y0 until y1) { var n = 0; for (xx in x0 until x1 step 2) if ((b.getPixel(xx, yy) shr 8 and 255) < 120) n++; if (n in 2..((x1 - x0) / 3)) { if (a < 0) a = yy; z = yy } }; return if (a < 0) null else a..z }
        val lab = inkRows(o2, 960, 1160, 240, 320)!!; val wr = inkRows(o2, 160, 900, 230, 302)!!
        val ratio = (wr.last - wr.first).toFloat() / (lab.last - lab.first); android.util.Log.i("nasikh", "label=$lab written=$wr ratio=$ratio")
        assertTrue("حجم الكتابة قريب من المطبوع ($ratio)", ratio in .6f..1.45f); assertTrue("الكتابة فوق الخط", wr.last <= 303)
        // الفحص قبل الإرسال
        assertTrue(Sensitive.found("رقم الحساب: ١٢٣٤٥٦٧٨٩٠١")); assertTrue(Sensitive.found("LY38 0010 2030")); assertTrue(Sensitive.found("0912 345 678 90")); assertFalse(Sensitive.found("الاسم عماد، الهاتف 0912345678"))
        assertEquals("مفتاح Gemini غلط، راجعه في الإعدادات", FillAi.why(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""))
        assertEquals("Google ما تسمحش باستعمال Gemini من موقعك الحالي", FillAi.why(400, """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}"""))
    }

    private fun okReply(t: String) = 200 to org.json.JSONObject().put("candidates", org.json.JSONArray().put(org.json.JSONObject().put("content", org.json.JSONObject().put("parts",
        org.json.JSONArray().put(org.json.JSONObject().put("text", "نفكر…").put("thought", true)).put(org.json.JSONObject().put("text", t)))))).toString()
    private val listJson = """{"models":[
        {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},
        {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.6-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.1-flash-lite","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3-flash-preview","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-embedding-2","supportedGenerationMethods":["embedContent"]},
        {"name":"models/gemini-flash-latest","supportedGenerationMethods":["generateContent"]}]}"""
    private fun pingErr() = runCatching { kotlinx.coroutines.runBlocking { FillAi.ping("k") } }.exceptionOrNull()?.message ?: "نجح"

    /** الشبكة: النموذج الأول مش موجود، والثاني يرفض إعدادات التفكير، فيعاود بأقل منها وينجح. */
    @Test fun network() {
        val calls = mutableListOf<String>(); FillPrefs.models = emptyList()
        try {
            FillAi.transport = { m, j -> calls.add(m + if (j.contains("thinkingConfig")) "+t" else ""); when {
                m == "LIST" -> 503 to """{"error":{"code":503,"message":"unavailable","status":"UNAVAILABLE"}}"""
                m == FillAi.fallback[0] -> 404 to """{"error":{"code":404,"message":"models/x is not found","status":"NOT_FOUND"}}"""
                j.contains("thinkingConfig") -> 400 to """{"error":{"code":400,"message":"Thinking level is not supported for this model.","status":"INVALID_ARGUMENT"}}"""
                else -> okReply(reply)
            } }
            val r = kotlinx.coroutines.runBlocking { FillAi.ask("k", Pages("s", listOf(source()), null), Pages("f", listOf(form()), null)) }
            val m0 = FillAi.fallback[0]; val m1 = FillAi.fallback[1]
            assertEquals(listOf("LIST", "$m0+t", "$m1+t", "$m1+t", m1), calls); assertEquals(4, r.second.size); assertEquals("طلب خدمة مصرفية", r.first)
            // حد الاستخدام: رسالة واضحة فيها الكود
            FillAi.transport = { _, _ -> 429 to """{"error":{"code":429,"message":"Resource has been exhausted","status":"RESOURCE_EXHAUSTED"}}""" }
            val e = pingErr(); assertTrue(e, e.contains("حد الاستخدام") && e.contains("429"))
        } finally { FillAi.transport = null; FillPrefs.models = emptyList() }
    }

    /** اختبار المفتاح زي ما صار في تلفون عماد: 2.5 مش متاح للمفاتيح الجديدة، والنموذج العام ما ردّش. */
    @Test fun keyTest() {
        val calls = mutableListOf<String>(); FillPrefs.models = emptyList(); val log = StringBuilder()
        try {
            // يختار من قائمة المفتاح: أحدث Flash ثابتين، أحدث Lite، والاسم العام، بدون tts ولا preview ولا embedding
            val picked = FillAi.pick(listJson); log.append("picked=$picked\n")
            assertEquals(listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-flash-latest"), picked)
            assertEquals("Gemini 3: أقل تفكير أول", "minimal", FillAi.thinkings("gemini-3.8-flash")[0]?.optString("thinkingLevel"))
            assertEquals("Gemini 2.5: التفكير مطفي", 0, FillAi.thinkings("gemini-2.5-flash")[0]?.optInt("thinkingBudget", -1))
            // 3.8 ما يقبلش minimal فيعاود بـ low وينجح، والنتيجة فيها اسم النموذج
            FillAi.transport = { m, j -> calls.add(m + (Regex("\"thinkingLevel\":\"(\\w+)\"").find(j)?.groupValues?.get(1)?.let { "+$it" } ?: "")); when {
                m == "LIST" -> 200 to listJson
                j.contains("minimal") -> 400 to """{"error":{"code":400,"message":"thinking_level minimal is not supported by this model","status":"INVALID_ARGUMENT"}}"""
                else -> okReply("OK")
            } }
            val p = kotlinx.coroutines.runBlocking { FillAi.ping("k") }; log.append("ok: $p $calls\n")
            assertTrue(p, p.startsWith("المفتاح شغال") && p.contains("gemini-3.8-flash")); assertEquals(listOf("LIST", "gemini-3.8-flash+minimal", "gemini-3.8-flash+low"), calls)
            assertEquals("النموذج اللي ردّ يتحفظ للتعبئة", "gemini-3.8-flash", FillPrefs.models[0])
            // النموذج الأول ما ردّش (زي اللي صار): يجرب اللي بعده بدل ما يوقف، واللي ردّ يولّي الأول
            calls.clear(); FillPrefs.models = emptyList()
            FillAi.transport = { m, j -> calls.add(m); when { m == "LIST" -> 200 to listJson; m == "gemini-3.8-flash" -> throw FillAi.Slow("Gemini ما ردّش خلال 20 ثانية ($m)"); else -> okReply("OK") } }
            val p2 = kotlinx.coroutines.runBlocking { FillAi.ping("k") }; log.append("slow first: $p2\n")
            assertTrue(p2, p2.startsWith("المفتاح شغال") && p2.contains("gemini-3.6-flash")); assertEquals("gemini-3.6-flash", FillPrefs.models[0])
            // كلهم ما ردّوش: يقول إن الإنترنت والمفتاح تمام والمشكلة في رد النماذج، ويسمّيهم
            FillPrefs.models = emptyList(); FillAi.transport = { m, _ -> if (m == "LIST") 200 to listJson else throw FillAi.Slow("Gemini ما ردّش خلال 20 ثانية ($m)") }
            val e1 = pingErr(); log.append("all slow: $e1\n"); assertTrue(e1, e1.startsWith("الإنترنت والمفتاح تمام") && e1.contains("gemini-3.8-flash") && e1.contains("ما ردّتش") && !e1.contains("gemini-flash-latest"))
            // المنطقة مش مدعومة: Google ترد فورا بـ 400 FAILED_PRECONDITION
            FillAi.transport = { _, _ -> 400 to """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}""" }
            val e2 = pingErr(); log.append("region: $e2\n"); assertTrue(e2, e2.contains("موقعك"))
            // مفتاح غلط: نفس رد Google الحقيقي
            FillAi.transport = { _, _ -> 400 to """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""" }
            val e3 = pingErr(); log.append("bad key: $e3\n"); assertTrue(e3, e3.contains("مفتاح Gemini غلط"))
            // تغيير المفتاح يمسح النماذج المحفوظة
            FillPrefs.models = listOf("gemini-3.8-flash"); FillPrefs.key = "مفتاح-جديد-للاختبار"; assertTrue(FillPrefs.models.isEmpty())
        } finally { FillAi.transport = null; FillPrefs.models = emptyList(); FillPrefs.key = ""; File(out, "keytest.txt").writeText(log.toString()) }
    }

    /** الطريق الحقيقي عبر الإنترنت لخوادم Google بمفتاح وهمي: لازم يرجع «مفتاح غلط» بسرعة، مش انتظار. */
    @Test fun realNetwork() {
        FillPrefs.models = emptyList(); val t0 = System.currentTimeMillis()
        val e = runCatching { kotlinx.coroutines.runBlocking { FillAi.ping("AIzaSyDUMMY-not-a-real-key-000000000000") } }.exceptionOrNull()?.message ?: "نجح"
        val ms = System.currentTimeMillis() - t0; File(out, "realnet.txt").writeText("$e\n${ms}ms\n")
        org.junit.Assume.assumeFalse("المحاكي ما عندهش إنترنت: $e", e.contains("ما فيش إنترنت") || e.contains("ما قدرناش نتصلوا"))
        assertTrue(e, e.contains("مفتاح Gemini غلط")); assertTrue("سريع ($ms)", ms < 15000)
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
            assertTrue("المرحلة والعدّاد ظاهرين", dev.wait(Until.hasObject(By.textContains("ننتظروا رد Gemini")), 3000)); assertNotNull("زر الإلغاء", dev.findObject(By.text("إلغاء")))
            assertTrue("شاشة المراجعة", dev.wait(Until.hasObject(By.textContains("راجع قبل الكتابة")), 30000)); Thread.sleep(1200); shot("review")
            assertNotNull("تنبيه المطبوع ظاهر", dev.findObject(By.textContains("كتابة مطبوعة")))
            val before = Store.docs.size
            tap("اكتب في النموذج")
            until(60000, "ما انعملش مستند جديد") { Store.docs.size == before + 1 }
            val d = Store.docs[0]; until(240000, "الصفحة ما جهزتش") { d.pages.all { it.done } }; Thread.sleep(2500); shot("result")
            assertTrue("الاسم: ${d.title}", d.title.contains("معبّأ"))
            val b = android.graphics.BitmapFactory.decodeFile(d.pages[0].out(false).path); assertNotNull(b)
            var k = 0; for (yy in (b.height * 245f / H).toInt() until (b.height * 303f / H).toInt()) for (xx in (b.width * 150f / W).toInt() until (b.width * 920f / W).toInt() step 2) { val p = b.getPixel(xx, yy); if ((p shr 8 and 255) < 100) k++ }
            assertTrue("الكتابة في النسخة المحفوظة ($k)", k > 80)
            assertEquals("الحبر الافتراضي: كأنه مطبوع، والصفحة ممسوحة رمادي", Mode.GRAY, d.mode)
            assertEquals("رمز QR انتقل وينقرا في النسخة المحفوظة", QR, decode(b))
            // المفتاح في الإعدادات
            dev.pressBack(); Thread.sleep(1000); dev.wait(Until.findObject(By.desc("الإعدادات")), 8000)?.click(); Thread.sleep(1200)
            assertTrue("قسم المفتاح", dev.wait(Until.hasObject(By.textContains("مفتاح Gemini")), 8000))
            FillAi.transport = { _, _ -> 200 to """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}""" }
            tap("اختبار المفتاح"); assertTrue("نتيجة الاختبار", dev.wait(Until.hasObject(By.textContains("المفتاح شغال")), 8000)); shot("settings"); FillAi.transport = null
            ins.runOnMainSync { Store.delete(d) }
        } finally { FillAi.fake = null; FillPrefs.key = ""; FillState.reset(); ins.runOnMainSync { Nav.home() } }
    }

    /** نماذج بأشكال مختلفة: مسطّر إنجليزي، مربعات للرقم الوطني، خط نسخ، خط صغير مزحوم. الكتابة في مكانها وبحجم قريب من المطبوع. */
    @Test fun layouts() {
        val log = StringBuilder()
        fun page() = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        fun pen(face: android.graphics.Typeface, size: Float, align: Paint.Align) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = size; typeface = face; textAlign = align }
        val line = Paint().apply { color = android.graphics.Color.BLACK; strokeWidth = 3f }
        fun inkIn(b: Bitmap, r: RectF, x0: Float = r.left, x1: Float = r.right): Int { var k = 0; for (yy in r.top.toInt() until r.bottom.toInt()) for (xx in x0.toInt() until x1.toInt() step 2) if ((b.getPixel(xx, yy) shr 8 and 255) < 120) k++; return k }
        fun rows(b: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Int { var a = -1; var z = -1; for (yy in y0 until y1) { var n = 0; for (xx in x0 until x1 step 2) if ((b.getPixel(xx, yy) shr 8 and 255) < 120) n++; if (n in 2..((x1 - x0) / 3)) { if (a < 0) a = yy; z = yy } }; return if (a < 0) 0 else z - a }
        fun box(x0: Float, y0: Float, x1: Float, y1: Float) = RectF(x0 / W, y0 / H, x1 / W, y1 / H)
        // 1) إنجليزي: العنوان يسار والخط المسطّر يمينه
        run {
            val f = page(); val cv = Canvas(f); cv.drawText("Full name:", 120f, 300f, pen(android.graphics.Typeface.SERIF, 38f, Paint.Align.LEFT)); cv.drawLine(330f, 305f, 1100f, 305f, line)
            val fld = Field(0, "Full name", "Emad Salem Bkkar", box(330f, 245f, 1100f, 303f), "")
            val o = FillInk.write(c, f, listOf(fld), false, "sans"); val lab = rows(o, 120, 320, 250, 320); val wr = rows(o, 340, 1090, 240, 302)
            log.append("english label=$lab written=$wr ${FillInk.debug}\n"); File(out, "layouts.txt").writeText(log.toString()); assertTrue("الإنجليزي انكتب فوق الخط", inkIn(o, RectF(330f, 245f, 1100f, 301f)) > 150); assertTrue("حجم قريب ($lab/$wr)", wr > lab * .55f && wr < lab * 1.5f)
        }
        // 2) الرقم الوطني: 12 مربع، كل رقم في مربعه
        run {
            val f = page(); val cv = Canvas(f); cv.drawText("الرقم الوطني:", 1150f, 520f, pen(FillInk.font(c), 38f, Paint.Align.RIGHT))
            val cw = 56f; val x0 = 150f; for (i in 0..12) cv.drawLine(x0 + i * cw, 470f, x0 + i * cw, 540f, line); cv.drawLine(x0, 470f, x0 + 12 * cw, 470f, line); cv.drawLine(x0, 540f, x0 + 12 * cw, 540f, line)
            val fld = Field(0, "الرقم الوطني", "119880123456", box(x0, 470f, x0 + 12 * cw, 540f), "")
            val o = FillInk.write(c, f, listOf(fld), false, "sans"); File(out, "fill_comb.png").outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val filled = (0 until 12).count { i -> inkIn(o, RectF(x0 + i * cw + 8, 478f, x0 + (i + 1) * cw - 8, 532f)) > 12 }
            log.append("comb cells with digit=$filled\n"); assertEquals("كل رقم في مربعه", 12, filled)
        }
        // 3) نموذج بخط نسخ: الكتابة بخط نسخ وبنفس الحجم
        run {
            val naskh = c.resources.getFont(R.font.amiri_regular); val f = page(); val cv = Canvas(f)
            cv.drawText("اسم الأب:", 1150f, 700f, pen(naskh, 40f, Paint.Align.RIGHT)); var x = 150f; while (x < 900f) { cv.drawCircle(x, 712f, 2.5f, line); x += 12f }
            val fld = Field(0, "اسم الأب", "سالم بكار", box(150f, 650f, 900f, 710f), "")
            val o = FillInk.write(c, f, listOf(fld), false, "naskh"); val lab = rows(o, 960, 1160, 640, 720); val wr = rows(o, 160, 890, 640, 708)
            FillInk.lastProbe?.let { pb -> File(out, "probe_naskh.png").outputStream().use { pb.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            File(out, "fill_naskh.png").outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }
            log.append("naskh label=$lab written=$wr ink=${inkIn(o, RectF(150f, 650f, 900f, 708f))} ${FillInk.debug}\n"); File(out, "layouts.txt").writeText(log.toString()); assertTrue("النسخ انكتب: $log", inkIn(o, RectF(150f, 650f, 900f, 708f)) > 100); assertTrue("حجم قريب ($lab/$wr)", wr > lab * .55f && wr < lab * 1.5f)
        }
        // 4) خط صغير مزحوم: الكتابة صغيرة زيه، مش ضخمة
        run {
            val f = page(); val cv = Canvas(f); cv.drawText("المؤهل العلمي:", 1150f, 900f, pen(FillInk.font(c), 22f, Paint.Align.RIGHT)); var x = 150f; while (x < 950f) { cv.drawCircle(x, 906f, 1.8f, line); x += 9f }
            val fld = Field(0, "المؤهل العلمي", "بكالوريوس محاسبة", box(150f, 860f, 960f, 905f), "")
            val o = FillInk.write(c, f, listOf(fld), false, "geometric"); val lab = rows(o, 990, 1160, 870, 912); val wr = rows(o, 160, 950, 855, 904)
            log.append("small label=$lab written=$wr\n"); assertTrue("الخط الصغير ما يتضخّمش ($lab/$wr)", wr < lab * 1.6f && wr > lab * .5f)
        }
        File(out, "layouts.txt").writeText(log.toString())
    }
}
