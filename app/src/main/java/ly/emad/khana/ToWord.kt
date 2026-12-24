package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** تحويل صور أو PDF إلى ملف Word يتعدّل ويطابق الأصل. */
object ToWord {
    enum class Stage { OPEN, READ, AI, WRITE }

    /** صفحات مش واضحة: نسألوا قبل ما تمشي لجيمناي. pages: أرقام الصفحات (من 1)، why: السبب بكلام قصير، sample: صورة أول صفحة منهم. */
    class Ask(val pages: List<Int>, val total: Int, val why: String, val sample: Bitmap)

    /**
     * النتيجة. unsure: كلمات متعلّمة بالأصفر، unread: كلمات ما انقرتش، aiPages: صفحات قراها جيمناي،
     * note: ملاحظة للمستخدم لو جيمناي ما خدمش (فصحى)، fonts: خطوط الأصل واللي حل مكانها، originals: صور صفحات الأصل بالترتيب.
     */
    class Done(val file: File, val pages: Int, val unsure: Int, val unread: Int, val aiPages: Int, val note: String?, val fonts: List<Pair<String, String>>, val originals: List<File>)

    /** غلط برسالة جاهزة للعرض. */
    sealed class Bad(why: String) : Exception(why) {
        object Broken : Bad("تعذّر فتح الملف، فقد يكون تالفًا")
        object Forbidden : Bad("لا يسمح صاحب هذا الملف باستخراج النص منه")
        object NoText : Bad("لا يوجد في الصورة نص واضح يمكن تحويله")
        object TooBig : Bad("الملف كبير جدًا")
        object Cancelled : Bad("أُلغي التحويل")
    }

    /**
     * password(wrong): يطلب كلمة سر PDF مقفول (wrong = الكلمة اللي قبلها غلط)، null = إلغاء. ما تنحفظش.
     * askAi: يرجّع true لو المستخدم وافق تمشي الصفحات هذي لجيمناي المرة هذي بس.
     * الإلغاء بإلغاء الكوروتين.
     */
    suspend fun convert(c: Context, uris: List<Uri>, kind: Kind, name: String, password: suspend (wrong: Boolean) -> String?,
                        askAi: suspend (Ask) -> Boolean, progress: (Stage, Int, Int) -> Unit = { _, _, _ -> }): Done {
        val job = coroutineContext[Job]; val live = { job?.ensureActive(); Unit }
        try {
            return if (kind == Kind.PDF) pdf(c, File(uris[0].path!!), password, askAi, live, progress) else {
                val fs = uris.map { File(it.path!!) }
                make(c, fs.size, fs[0].parentFile!!, askAi, live, progress, { null }, { i -> Store.decode(fs[i], PX) ?: throw Bad.Broken }, { null }, emptyList()) { emptyList() }
            }
        } catch (e: OutOfMemoryError) { throw Bad.TooBig } finally { Ocr.release() }
    }

    /** صور صفحات نموذج معبّى → Word، على الهاتف بس. said: الكلام اللي كتبه المستخدم بنفسه: ينكتب زي ما كتبه، مش زي ما انقرا. */
    suspend fun pages(c: Context, fs: List<File>, width: (Int) -> Float?, said: List<String>): File = try {
        make(c, fs.size, c.cacheDir, { false }, {}, { _, _, _ -> }, { null }, { i -> Store.decode(fs[i], PX) ?: throw Bad.Broken }, width, emptyList(), said) { emptyList() }.file
    } catch (e: OutOfMemoryError) { throw Bad.TooBig } finally { Ocr.release() }

    /** أطول ضلع للصورة وقت القراءة: 200 نقطة في البوصة لورقة A4. */
    private const val PX = 2400
    private const val AI_PX = 2000

    private suspend fun pdf(c: Context, f: File, password: suspend (Boolean) -> String?, askAi: suspend (Ask) -> Boolean, live: () -> Unit, progress: (Stage, Int, Int) -> Unit): Done {
        var pw: String? = null; progress(Stage.OPEN, 0, 0)
        val d = run { while (true) { live(); try { return@run PdfPages.open(c, f, pw) } catch (e: PdfPages.NeedPassword) { pw = password(e.wrong) ?: throw Bad.Cancelled } catch (e: PdfPages.Forbidden) { throw Bad.Forbidden } catch (e: PdfPages.Broken) { throw Bad.Broken } }; @Suppress("UNREACHABLE_CODE") error("") }
        d.use { doc -> Drawer(doc, f, pw).use { dr ->
            pw = null; val dir = File(f.parentFile, "orig"); dir.mkdirs()
            val shots = ArrayList<File>()
            return make(c, doc.count, f.parentFile!!, askAi, live, progress, { i ->
                // صورة الأصل للمقارنة
                runCatching { val b = dr.draw(i, 1200); val o = File(dir, "o${i + 1}.jpg"); try { o.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } } finally { b.recycle() }; shots += o }
                doc.page(i) }, { i -> dr.draw(i, PX) }, { i -> doc.size(i).first }, shots) { doc.fonts }
        } }
    }

    /** رسم صفحات PDF: محرّك النظام أولًا، ومكتبة PDF للملف المقفول على الهواتف الأقدم. */
    private class Drawer(private val doc: PdfPages.Doc, f: File, pw: String?) : Closeable {
        private val r: PdfRenderer? = runCatching { val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            try { if (pw != null && Build.VERSION.SDK_INT >= 35) Convert.Pdf35.open(fd, pw) else PdfRenderer(fd) } catch (e: Exception) { runCatching { fd.close() }; null } }.getOrNull()
        fun draw(i: Int, px: Int): Bitmap = if (r != null) Convert.page(r, i) { w, h -> px.toFloat() / max(w, h) } else doc.size(i).let { (w, h) -> doc.draw(i, px / max(w, h)) }
        override fun close() { runCatching { r?.close() } }
    }

    private class Weak(val i: Int, val why: String, val saved: PicPage.Saved)

    /**
     * text: عناصر الصفحة لو نصها حقيقي، وnull = تنقرا من صورتها. shot: صورة الصفحة. width: عرضها بالنقاط لو معروف.
     * صفحة وحدة في الذاكرة كل مرة. الصفحات الضعيفة تنقرا على الهاتف أولًا، وبعدين نسألوا مرة وحدة عليها كلها.
     */
    private suspend fun make(c: Context, n: Int, dir: File, askAi: suspend (Ask) -> Boolean, live: () -> Unit, progress: (Stage, Int, Int) -> Unit,
                             text: (Int) -> DPage?, shot: (Int) -> Bitmap, width: (Int) -> Float?, originals: List<File>, said: List<String> = emptyList(), fonts: () -> List<Pair<String, String>>): Done {
        Fonts.init(c)
        val out = arrayOfNulls<DPage>(n); val weak = ArrayList<Weak>(); val unsure = IntArray(n); val unread = IntArray(n); var words = 0; var sample: Bitmap? = null; var ai = 0; var note: String? = null
        for (i in 0 until n) {
            live(); progress(Stage.READ, i + 1, n)
            val t = text(i); if (t != null) { out[i] = t; words++; continue }
            val b = shot(i)
            try {
                val g = PicPage(c, b, width(i), live); out[i] = g.build(said = said); unsure[i] = g.unsure; unread[i] = g.unread; words += g.wordCount
                g.poor()?.let { why -> weak += Weak(i, why, g.save()); if (sample == null) sample = small(b, 700) }
            } finally { b.recycle() }
        }
        if (weak.isNotEmpty()) {
            live()
            if (askAi(Ask(weak.map { it.i + 1 }, n, weak.groupingBy { it.why }.eachCount().maxByOrNull { it.value }!!.key, sample!!))) {
                val key = ApiKey.load(c); var k = 0
                try {
                    for (w in weak) {
                        live(); progress(Stage.AI, ++k, weak.size); val b = shot(w.i)
                        try {
                            val g = PicPage(c, b, width(w.i), live); if (!g.restore(w.saved)) continue
                            val asks = g.asks(); if (asks.isEmpty()) continue
                            val jpg = g.paper.px.bitmap().let { p -> val s = small(p, AI_PX); if (s !== p) p.recycle(); val o = ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, 90, o); s.recycle(); o.toByteArray() }
                            // الطلب في مساره: الإلغاء يرجع فورًا وما ينتظرش الشبكة
                            val got = CoroutineScope(Dispatchers.IO).async { runCatching { GeminiApi.page(key, jpg, asks) } }.await().getOrThrow()
                            live(); if (g.merge(got) == 0) throw GeminiApi.Fail.Garbled
                            out[w.i] = g.compose(); unsure[w.i] = g.unsure; unread[w.i] = g.unread; words += g.wordCount; ai++
                        } catch (e: GeminiApi.Fail.Garbled) { note = note ?: e.why } finally { b.recycle() }
                    }
                } catch (e: GeminiApi.Fail) { note = e.why } // المفتاح ولا الحد ولا الشبكة: ما فيش فايدة نكملوا، والباقي قراءة الهاتف
            }
        }
        if (words == 0) throw Bad.NoText
        live(); progress(Stage.WRITE, 0, 0)
        val f = File(dir, "out-${Store.newId()}.docx")
        f.writeBytes(DocxOut { k -> c.assets.open("fonts/" + Fonts.get(k).file).use { it.readBytes() } }.write(out.map { it!! }))
        live()
        return Done(f, n, unsure.sum(), unread.sum(), ai, note, fonts(), if (originals.size == n) originals.toList() else emptyList())
    }

    private fun small(b: Bitmap, px: Int): Bitmap { val k = min(1f, px.toFloat() / max(b.width, b.height)); return if (k >= 1f) b.copy(Bitmap.Config.ARGB_8888, false) else Bitmap.createScaledBitmap(b, (b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), true) }
}
