package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.IOException

/** الصور وPDF إلى Word، وصفحات جيمناي بسيرفر وهمي. الأوراق كلها مصنوعة للتجربة، بأسماء مخترعة. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ToWordTest {
    private lateinit var c: Context; private lateinit var out: File; private lateinit var dir: File
    private var asked = ArrayList<ToWord.Ask>()
    private val real = GeminiApi.transport

    @Before fun setup() { c = InstrumentationRegistry.getInstrumentation().targetContext; Store.init(c); out = File(c.getExternalFilesDir(null), "pic").apply { mkdirs() }; dir = File(c.cacheDir, "tw").apply { deleteRecursively(); mkdirs() }; asked.clear() }
    @After fun clean() { GeminiApi.transport = real; ApiKey.clear(c) }

    private fun note(s: String) { File(out, "log.txt").appendText(s + "\n"); android.util.Log.i("khana", s) }
    private fun asset(p: String): Uri { val f = File(dir, p.substringAfterLast('/')); InstrumentationRegistry.getInstrumentation().context.assets.open(p).use { i -> f.outputStream().use { i.copyTo(it) } }; return Uri.fromFile(f) }
    private fun truth(n: String) = InstrumentationRegistry.getInstrumentation().context.assets.open("pic/$n.txt").bufferedReader().readLines().filter { it.isNotBlank() }
    private fun go(vararg p: String, kind: Kind = Kind.IMAGE, ai: Boolean = false, pw: (Boolean) -> String? = { fail("ما طلبناش كلمة سر"); null }) = runBlocking {
        val t = System.currentTimeMillis(); ToWord.convert(c, p.map { asset(it) }, kind, "تجربة", { w -> pw(w) }, { a -> asked += a; ai }).also { d -> d.file.copyTo(File(out, p[0].substringAfterLast('/').substringBefore('.') + (if (ai) "_ai" else "") + ".docx"), true); note("${p.toList()} ai=$ai pages=${d.pages} unsure=${d.unsure} unread=${d.unread} aiPages=${d.aiPages} note=${d.note} ${System.currentTimeMillis() - t}ms ${d.file.length() / 1024}KB") } }
    private fun xml(d: ToWord.Done) = String(Docx.unzip(d.file.readBytes())["word/document.xml"]!!)
    /** نص الملف بالترتيب: كل سطر من سطور Word، من غير علامات الاتجاه. */
    private fun lines(x: String) = Regex("<w:p[ >].*?</w:p>", RegexOption.DOT_MATCHES_ALL).findAll(x).map { p -> Regex("<w:t[^>]*>([^<]*)</w:t>|<w:tab/>").findAll(p.value).joinToString("") { it.groupValues[1].ifEmpty { " " } }.replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E]"), "") }.toList()
    private fun yellow(x: String) = Regex("<w:r>(?:(?!</w:r>).)*?<w:highlight(?:(?!</w:r>).)*?<w:t[^>]*>([^<]*)</w:t>").findAll(x).map { it.groupValues[1].trim() }.toList()
    /** الأرقام تتقارن حرف بحرف وبترتيبها، والكلام من غير علامات. */
    private fun norm(s: String) = if (s.any { it.isDigit() }) s.trim('.', '،', ',', ':', '(', ')', ';') else AiMerge.key(s)
    /** نسبة كلمات الأصل الموجودة في Word، ونسبة أرقامه. */
    private fun score(x: String, n: String): Pair<Float, Float> { val got = lines(x).flatMap { it.split(Regex("\\s+")) }.map { norm(it) }.toMutableList(); fun hit(l: List<String>): Float { val g = got.toMutableList(); return l.count { g.remove(norm(it)) } / l.size.toFloat() }
        val w = truth(n).filter { norm(it).isNotEmpty() }; return (hit(w) to hit(w.filter { s -> s.any { it.isDigit() } })).also { note("  كلام ${(it.first * 100).toInt()}% أرقام ${(it.second * 100).toInt()}%") } }
    private fun onePage(d: ToWord.Done) { val p = File(dir, "check.pdf"); assertEquals(d.pages, runBlocking { WordRender.toPdf(c, d.file, p) }.pages); p.copyTo(File(out, d.file.name + ".pdf"), true) }

    @Test fun a_table() {
        val d = go("pic/invoice.png"); val x = xml(d); val (w, n) = score(x, "invoice")
        assertTrue("$w", w > .95f); assertTrue("$n", n > .97f); assertEquals("ما نسألوش على صورة واضحة", 0, asked.size); assertEquals(1, d.pages); onePage(d)
        assertEquals("جدول حقيقي واحد", 1, Regex("<w:tbl>").findAll(x).count()); assertEquals("رأس الجدول و7 أصناف والإجمالي", 9, Regex("<w:tr[ >]").findAll(x).count()); assertTrue("خانة الإجمالي مدموجة", x.contains("w:gridSpan"))
        assertFalse("ما فيش صورة صفحة ورا الكلام", Docx.unzip(d.file.readBytes()).keys.any { it.startsWith("word/media/") }); assertTrue(x.contains("<w:bidi/>") && x.contains("w:pgSz"))
    }

    /** الترتيب المرسوم: Word يتحول PDF على الهاتف، والصفحة المرسومة تنقرا من جديد. لازم كل رقم يطلع زي ما هو في الصورة الأصلية، من اليسار لليمين. */
    @Test fun a_drawnNumbers() {
        val d = go("pic/nums.png"); score(xml(d), "nums"); onePage(d); val p = File(dir, "check.pdf"); val n = File(dir, "drawn.png")
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(p, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> val b = Convert.page(r, 0) { w, h -> 2339f / maxOf(w, h) }; n.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
        n.copyTo(File(out, "nums_drawn.png"), true)
        val again = runBlocking { ToWord.convert(c, listOf(Uri.fromFile(n)), Kind.IMAGE, "x", { null }, { false }) }; val got = lines(xml(again)).flatMap { it.split(Regex("\\s+")) }.map { it.trim('.', '،', ':', '(', ')') }.filter { s -> s.any { it.isDigit() } }
        val want = truth("nums").map { it.trim('.', '،', ':', '(', ')') }.filter { s -> s.any { it.isDigit() } }; val left = got.toMutableList(); val miss = want.filter { !left.remove(it) }; note("  الأرقام المرسومة: ${want.size - miss.size}/${want.size} ناقص=$miss زايد=$left")
        for (x in listOf("2026/12/24", "15-01-2027", "2026-12-24", "555-0142", "7654321-091", "2026/114", "1,250.750-", "15:30")) assertTrue("$x انرسم غلط: $left", x !in miss)
        assertTrue("$miss", miss.size <= 2)
        // وترتيبهم في السطر: رقمين في سطر واحد ما يتبادلوش مكانهم
        fun seq(x: String) = lines(x).map { l -> l.split(Regex("\\s+")).map { it.trim('.', '،', ':', '(', ')') }.filter { s -> s.length > 2 && s.any { it.isDigit() } } }.filter { it.size > 1 }
        val a = seq(xml(d)); val b = seq(xml(again)).toSet(); val bad = a.filter { it !in b }; note("  أسطر فيها أكثر من رقم: ${a.size - bad.size}/${a.size} $bad"); assertTrue("ترتيب الأرقام في السطر: $bad", bad.size <= 1)
    }

    @Test fun b_photo() {
        val d = go("pic/letter2_photo.jpg"); val x = xml(d); val (w, n) = score(x, "letter2"); assertTrue("$w", w > .95f); assertEquals(1f, n, .01f); assertEquals(0, asked.size); onePage(d)
        // الطاولة اللي حوالين الورقة ما تدخلش: الصور في الملف شعار صغير بس
        Docx.unzip(d.file.readBytes()).filter { it.key.startsWith("word/media/") }.values.forEach { b -> val m = BitmapFactory.decodeByteArray(b, 0, b.size); assertTrue("${m.width}x${m.height}", m.width < 420 && m.height < 420) }
        val l = lines(x).filter { it.isNotBlank() }; val a = l.indexOfFirst { "الموضوع" in it }; val b = l.indexOfFirst { "سالم" in it }; assertTrue("الترتيب من فوق لتحت: $l", a in 1 until b)
        assertTrue("سطر الموضوع كامل: ${l[a]}", l[a].trim().startsWith("الموضوع") && l[a].contains("طلب عرض أسعار"))
    }

    @Test fun c_severalPagesInOrder() { val d = go("pic/form.png", "pic/invoice.png"); val l = lines(xml(d)); assertEquals(2, d.pages); assertTrue(l.indexOfFirst { "الكمية" in it } >= 0); assertEquals(1, Regex("<w:sectPr").findAll(xml(d)).count() - 1); onePage(d) }

    @Test fun d_weakAsksAndStaysOnPhone() {
        GeminiApi.transport = { _, _, _ -> throw AssertionError("ما وافقش: ما يمشي شي") }; ApiKey.save(c, "test-only-not-a-real-key-0000")
        val d = go("pic/letter2_bad.jpg"); assertEquals(1, asked.size); assertEquals(listOf(1), asked[0].pages); assertTrue(asked[0].why.isNotBlank() && asked[0].sample.width > 100)
        assertEquals(0, d.aiPages); assertNull(d.note); assertTrue("كلمات متعلّمة", d.unsure > 0 && yellow(xml(d)).isNotEmpty()); assertTrue(score(xml(d), "letter2").first > .8f); onePage(d)
    }

    private val good = listOf(60 to "Palm Trading Co.", 92 to "Purchasing Department", 76 to "شركة النخيل للتجارة", 109 to "الإدارة العامة - قسم المشتريات", 169 to "التاريخ: 2026/12/24", 200 to "الرقم الإشاري: 1467/ش.م", 241 to "السادة / مكتب الأفق للخدمات المكتبية", 280 to "بعد التحية،",
        320 to "الموضوع: طلب عرض أسعار لتوريد أثاث مكتبي", 365 to "نهديكم أطيب التحيات، ونود إفادتكم بأن الشركة ترغب في شراء عدد من المكاتب والكراسي لفرعها الجديد.", 400 to "وعليه نأمل منكم موافاتنا بعرض أسعار تفصيلي يشمل التوريد والتركيب والضمان لمدة سنتين على الأقل من", 435 to "تاريخ التسليم.",
        474 to "يرجى أن يوضح العرض مدة التوريد وطريقة الدفع والخصم الممنوح عند شراء أكثر من 25 قطعة، مع إرفاق", 508 to "صور ومواصفات كل صنف، على أن يصلنا قبل يوم الخميس الموافق 2027/01/07 حتى نتمكن من دراسته.", 551 to "نشكر لكم حسن تعاونكم، وتفضلوا بقبول فائق الاحترام والتقدير.", 609 to "سالم محمد أحمد الورفلي", 641 to "مدير [?]", 693 to "صورة إلى: الملف العام - قسم الحسابات")
    private fun reply(t: String) = 200 to org.json.JSONObject().put("candidates", org.json.JSONArray().put(org.json.JSONObject().put("content", org.json.JSONObject().put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", t)))))).toString()
    private fun parts(b: String) = org.json.JSONObject(b).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
    /** سيرفر وهمي: يجاوب على كل سطر حسب مكانه (من 1000) من النص الصحيح، وفيه غلطات مقصودة: رقم متبدّل، واسم زايد، وكلمة ما انقرتش. */
    private fun server(body: String): Pair<Int, String> {
        val p = parts(body); val q = (0 until p.length()).firstNotNullOf { p.getJSONObject(it).optString("text").takeIf { s -> s.isNotEmpty() } }; val a = org.json.JSONArray()
        for (m in Regex("(\\d+): \\[(\\d+), (\\d+), (\\d+), (\\d+)]").findAll(q)) { val (id, y0, x0, y1, _) = m.destructured; val y = (y0.toInt() + y1.toInt()) / 2; val left = x0.toInt() < 400 && y < 130
            val t = good.withIndex().filter { (i, _) -> y >= 130 || (i < 2) == left }.minByOrNull { kotlin.math.abs(it.value.first - y) }!!.value; if (kotlin.math.abs(t.first - y) < 14) a.put(org.json.JSONObject().put("id", id.toInt()).put("text", t.second)) }
        return reply(org.json.JSONObject().put("lines", a).toString())
    }

    @Test fun e_geminiHelpsAndInventsNothing() {
        ApiKey.save(c, "test-only-not-a-real-key-0000"); var n = 0; var pic: Bitmap? = null
        GeminiApi.transport = { url, key, body -> n++; assertTrue(url.endsWith("${GeminiApi.FREE}:generateContent")); assertFalse("المفتاح ما يطلعش في الرابط", key in url); assertTrue("Never guess" in body!! && "[?]" in body)
            val d = parts(body).getJSONObject(0).getJSONObject("inline_data"); val b = android.util.Base64.decode(d.getString("data"), 0); pic = BitmapFactory.decodeByteArray(b, 0, b.size); server(body) }
        val d = go("pic/letter2_bad.jpg", ai = true); val x = xml(d); val y = yellow(x); val l = lines(x); note("  أصفر: $y")
        assertEquals("طلب واحد للصفحة، بالنموذج المجاني", 1, n); assertTrue("الصفحة كاملة", pic!!.height > 1000 && pic!!.height > pic!!.width); assertEquals(1, d.aiPages); assertNull(d.note)
        assertTrue(score(x, "letter2").first > .93f); onePage(d)
        assertTrue("رقم اختلفوا فيه يتعلّم", y.any { "1467" in it || "1457" in it }); assertTrue("اسم زاده جيمناي يتعلّم", "محمد" in y); assertFalse("كلمة اتفقوا عليها ما تتعلّمش", y.any { "الموضوع" in it })
        val boss = l.first { "مدير" in it }; assertTrue("ما ينقراش: [؟] ولا قراءتنا بالأصفر: $boss", GAP in boss || y.any { it in boss && it.length > 3 })
        assertTrue(l.any { "نهديكم أطيب التحيات" in it && "سنتين" !in it })
    }

    /** كل غلط من جيمناي: نكملوا على الهاتف بنفس النتيجة، ومعاها ملاحظة. */
    @Test fun f_geminiFailures() {
        val err = { code: Int, m: String -> code to "{\"error\":{\"code\":$code,\"message\":\"$m\",\"status\":\"X\"}}" }
        val cases = listOf<Triple<String, Boolean, (String, String, String?) -> Pair<Int, String>>>(
            Triple("لا يوجد مفتاح", false, { _, _, _ -> throw AssertionError("من غير مفتاح ما فيش طلب") }), Triple("الحد المجاني", true, { _, _, _ -> err(429, "Quota exceeded") }), Triple("غير صحيح", true, { _, _, _ -> err(400, "API key not valid") }),
            Triple("لا يوجد اتصال", true, { _, _, _ -> throw IOException("offline") }), Triple("غير مفهوم", true, { _, _, _ -> 200 to "<html>" }), Triple("غير مفهوم", true, { _, _, _ -> 200 to "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}" }),
            Triple("غير مفهوم", true, { _, _, _ -> reply("{\"lines\":[{\"id\":999,\"text\":\"كلام من عنده\"}]}") }), Triple("لم يستجب", true, { _, _, _ -> err(503, "overloaded") }))
        for ((msg, key, h) in cases) { if (key) ApiKey.save(c, "test-only-not-a-real-key-0000") else ApiKey.clear(c); GeminiApi.transport = h
            val d = go("pic/letter2_bad.jpg", ai = true); assertEquals(msg, 0, d.aiPages); assertTrue("$msg ← ${d.note}", d.note!!.contains(msg)); assertTrue(d.unsure > 0); assertFalse(xml(d).contains("كلام من عنده")) }
    }

    /** أسطر ملخبطة من جيمناي (كل سطر بنص اللي بعده): ما ندخّلوهاش مكان كلامنا. */
    @Test fun g_shiftedAnswerIgnored() {
        ApiKey.save(c, "test-only-not-a-real-key-0000")
        GeminiApi.transport = { _, _, body -> val (_, t) = server(body!!); val a = org.json.JSONObject(org.json.JSONObject(t).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")).getJSONArray("lines")
            val s = (0 until a.length()).map { a.getJSONObject(it) }; val o = org.json.JSONArray(); s.forEachIndexed { i, j -> o.put(org.json.JSONObject().put("id", j.getInt("id")).put("text", s[(i + 1) % s.size].getString("text"))) }; reply(org.json.JSONObject().put("lines", o).toString()) }
        val d = go("pic/letter2_bad.jpg", ai = true); assertTrue("قراءة الهاتف تقعد", score(xml(d), "letter2").first > .78f); val l = lines(xml(d)).filter { it.isNotBlank() }; assertTrue(l.indexOfFirst { "الموضوع" in it } < l.indexOfFirst { "الورفلي" in it }); assertTrue(d.unsure > 0)
    }

    @Test fun h_mergeRules() {
        fun w(s: String, cf: Float) = PicPage.Word(s, intArrayOf(0, 0, 10, 10), cf, hasArabic(s))
        fun t(vararg x: PicPage.Word): PicPage.Text { val a = PicPage.Text(intArrayOf(0, 0, 100, 20), emptyList(), x.toList()); a.conf = x.map { it.conf }.average().toFloat(); return a }
        fun run(a: PicPage.Text, s: String): String { AiMerge.line(c, a, s); return a.words.joinToString(" ") { it.text + if (it.sure) "" else "*" } }
        assertEquals("المبلغ 1250 دينار", run(t(w("المبلغ", 90f), w("1250", 90f), w("دينار", 90f)), "المبلغ 1250 دينار"))
        assertEquals("رقم مختلف: قراءتنا القوية تقعد وتتعلّم", "المبلغ 1250* دينار", run(t(w("المبلغ", 90f), w("1250", 90f), w("دينار", 90f)), "المبلغ 1280 دينار"))
        assertEquals("رقم ما قريناهش باهي", "المبلغ 1280* دينار", run(t(w("المبلغ", 90f), w("125", 40f), w("دينار", 90f)), "المبلغ 1280 دينار"))
        assertEquals("كلمة مقسومة تنلصق", "مع المكاتب والكراسي", run(t(w("مع", 90f), w("المكاتب", 90f), w("والكرا", 70f), w("سي", 60f)), "مع المكاتب والكراسي"))
        assertEquals("أرقام شرقية", "العدد 25", run(t(w("العدد", 90f), w("25", 95f)), "العدد ٢٥"))
        assertTrue(run(t(w("السيد", 90f), w("خلد", 35f), w("المبروك", 90f)), "السيد [?] المبروك").contains("$GAP*"))
        assertTrue("ما ناخذوش جواب فاضي", run(t(w("السيد", 90f), w("خالد", 90f)), "[?]").startsWith("السيد"))
    }

    @Test fun i_pdfTextAndScan() {
        val d = go("pdf/scanmix.pdf", kind = Kind.PDF); val x = xml(d); assertEquals(2, d.pages); assertEquals("صورة لكل صفحة من الأصل", 2, d.originals.size); d.originals.forEach { assertTrue(BitmapFactory.decodeFile(it.path).height > 800) }
        assertTrue("الصفحة الممسوحة انقرت كذلك", lines(x).sumOf { it.length } > 500); onePage(d); note("  ${lines(x).filter { it.isNotBlank() }.takeLast(12)}")
        val m = go("pdf/mixed.pdf", kind = Kind.PDF); assertEquals(3, m.pages); assertEquals(0, m.unsure); assertTrue(xml(m).contains("w:orient=\"landscape\"")); onePage(m)
        val z = go("pdf/nomap.pdf", kind = Kind.PDF); assertTrue("نص بلا جدول حروف ينقرا من صورته", lines(xml(z)).sumOf { it.length } > 100)
    }

    @Test fun j_pdfPassword() {
        val tries = ArrayList<Boolean>(); val d = go("pdf/userpw.pdf", kind = Kind.PDF, pw = { w -> tries += w; if (tries.size == 1) "0000" else "1234" }); assertEquals(listOf(false, true), tries); assertTrue(lines(xml(d)).any { "إعلان عن دورة تدريبية" in it }); assertEquals(1, d.originals.size)
        assertFalse("كلمة السر ما تنحفظش", dir.walk().filter { it.isFile && it.extension != "pdf" }.any { String(it.readBytes(), Charsets.ISO_8859_1).contains("1234") && it.extension == "txt" })
        assertTrue(runCatching { go("pdf/userpw.pdf", kind = Kind.PDF, pw = { null }) }.exceptionOrNull() is ToWord.Bad.Cancelled); assertTrue(runCatching { go("pdf/owneronly.pdf", kind = Kind.PDF) }.exceptionOrNull() is ToWord.Bad.Forbidden)
        assertTrue(runCatching { go("pdf/trunc.pdf", kind = Kind.PDF) }.exceptionOrNull() is ToWord.Bad.Broken)
    }

    @Test fun k_blankAndCancel() {
        val b = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }; val f = File(dir, "blank.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(runCatching { runBlocking { ToWord.convert(c, listOf(Uri.fromFile(f)), Kind.IMAGE, "x", { null }, { false }) } }.exceptionOrNull() is ToWord.Bad.NoText)
        val u = asset("pic/invoice.png"); runBlocking { var started = false; val j = async(Dispatchers.IO) { ToWord.convert(c, listOf(u, u, u, u), Kind.IMAGE, "x", { null }, { false }) { _, _, _ -> started = true } }
            while (!started) delay(20); delay(1500); val t = System.currentTimeMillis(); j.cancel(); try { j.await(); fail("ما وقفش") } catch (e: CancellationException) { }; j.join(); val ms = System.currentTimeMillis() - t; note("  الإلغاء وقف بعد ${ms}ms"); assertTrue("$ms", ms < 8000) }
        assertTrue("ما يقعدش ملف ناقص", dir.listFiles()!!.none { it.name.startsWith("out-") })
    }
}
