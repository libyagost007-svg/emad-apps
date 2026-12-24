package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * تحويل الملفات بين الصور وPDF وWord. المدخل واحد: [run].
 * الملف المختار يُنسخ أولًا إلى مجلد مؤقت، ونوعه يُعرف من محتواه لا من اسمه.
 */
object Convert {
    /** غلط برسالة جاهزة للعرض. */
    class Bad(why: String) : Exception(why)

    /** أين وصلنا. percent: ‏i من n نسبة مئوية، وإلا فالصفحة i (من 1) من n. ‏n = 0: غير معروف بعد. */
    class Step(val stage: ToWord.Stage, val i: Int, val n: Int, val percent: Boolean = false)

    /**
     * النتيجة. files: الملف الناتج، أو صورة PNG لكل صفحة (الملفات التي تُحفظ وتُرسل من [deliver]).
     * originals: صور صفحات الأصل بالترتيب، وفارغة عندما لا معنى للمقارنة. fonts: خط الأصل → الخط الذي حلّ محله.
     */
    class Out(val from: Kind, val to: Kind, val name: String, val files: List<File>, val pages: Int, val originals: List<File>, val work: File, val share: File,
              val unsure: Int = 0, val unread: Int = 0, val aiPages: Int = 0, val note: String? = null, val fonts: List<Pair<String, String>> = emptyList(), val lost: Int = 0) {
        /** صور صفحات ملف Word الناتج للمعاينة، تُرسم أول مرة تُعرض فيها. */
        @Volatile var preview: List<File>? = null
    }

    const val MAX_PICTURES = 30
    private const val NO_SPACE = "المساحة المتبقية في هاتفك لا تكفي. احذف بعض الملفات ثم أعد المحاولة"
    private const val KEEP_FREE = 60L * 1024 * 1024

    /** تُستبدل في الاختبارات فقط. */
    internal var toWord: suspend (Context, List<Uri>, Kind, String, suspend (Boolean) -> String?, suspend (ToWord.Ask) -> Boolean, (ToWord.Stage, Int, Int) -> Unit) -> ToWord.Done =
        { c, u, k, n, p, a, s -> ToWord.convert(c, u, k, n, p, a, s) }
    internal var free: (File) -> Long = { it.usableSpace }
    internal var open: (Context, android.content.Intent) -> Unit = { c, i -> c.startActivity(i) }

    fun ok(from: Kind, to: Kind) = from != to
    fun mime(k: Kind, jpg: Boolean) = when (k) { Kind.PDF -> "application/pdf"; Kind.DOCX -> Store.mimeDocx; Kind.IMAGE -> if (jpg) "image/jpeg" else "image/png" }

    /**
     * يحوّل uris (صورة أو أكثر، أو ملف واحد) من from إلى to. كل خطأ يخرج برسالة تصلح للعرض عبر [message].
     * password(wrong): كلمة مرور PDF، وnull إلغاء. askAi: موافقة هذه المرة فقط. الإلغاء بإلغاء الكوروتين، ولا يبقى بعده ملف.
     */
    suspend fun run(c: Context, uris: List<Uri>, from: Kind, to: Kind, name: String, password: suspend (wrong: Boolean) -> String?,
                    askAi: suspend (ToWord.Ask) -> Boolean, progress: (Step) -> Unit = {}): Out = withContext(Dispatchers.IO) {
        require(ok(from, to) && uris.isNotEmpty())
        val app = c.applicationContext; val id = Store.newId()
        val work = File(app.cacheDir, "convert/$id"); val share = File(app.cacheDir, "share/convert/$id"); var done = false
        try {
            sweep(app); work.mkdirs(); share.mkdirs(); space(work)
            progress(Step(ToWord.Stage.OPEN, 0, 0))
            val src = uris.mapIndexed { i, u -> if (uris.size > 1) progress(Step(ToWord.Stage.OPEN, i + 1, uris.size)); take(app, u, from, work, i + 1) }
            val file = File(share, Store.safe(name) + if (to == Kind.PDF) ".pdf" else ".docx")
            val out = when {
                to == Kind.DOCX -> {
                    val d = toWord(app, src.map { Uri.fromFile(it) }, from, name, password, askAi) { s, i, n -> progress(Step(s, i, n)) }
                    if (d.file != file && !d.file.renameTo(file)) { d.file.copyTo(file, true); d.file.delete() }
                    Out(from, to, name, listOf(file), d.pages, d.originals.ifEmpty { if (from == Kind.IMAGE) src else emptyList() }, work, share, d.unsure, d.unread, d.aiPages, d.note, d.fonts)
                }
                from == Kind.DOCX && to == Kind.PDF -> {
                    val r = WordRender.toPdf(app, src[0], file) { a, b -> progress(Step(ToWord.Stage.WRITE, a, b, true)) }
                    Out(from, to, name, listOf(file), r.pages, emptyList(), work, share, fonts = r.replaced, lost = r.lost)
                }
                from == Kind.DOCX -> {
                    val (r, fs) = WordRender.toImages(app, src[0], File(work, "pages"), false) { a, b -> progress(Step(ToWord.Stage.WRITE, a, b, true)) }
                    Out(from, to, name, fs, r.pages, emptyList(), work, share, fonts = r.replaced, lost = r.lost)
                }
                from == Kind.PDF -> { val fs = pdfToImages(src[0], File(work, "pages"), password, progress); Out(from, to, name, fs, fs.size, emptyList(), work, share) }
                else -> { imagesToPdf(src, file, progress); Out(from, to, name, listOf(file), src.size, src, work, share) }
            }
            coroutineContext.ensureActive(); done = true; out
        } finally { if (!done) { work.deleteRecursively(); share.deleteRecursively() } }
    }

    /** رسالة لأي خطأ، ولا تخرج فيها تفاصيل تقنية. */
    fun message(e: Throwable): String = when {
        generateSequence(e) { it.cause }.take(6).any { x -> listOf(x.message, (x as? WordRender.Bad.Failed)?.why).any { it != null && (it.contains("ENOSPC") || it.contains("No space left")) } } -> NO_SPACE
        e is Bad || e is ToWord.Bad || e is WordRender.Bad || e is GeminiApi.Fail -> e.message ?: "تعذّر تحويل الملف"
        e is OutOfMemoryError -> "الملف أكبر من ذاكرة الهاتف. جرّب ملفًا أصغر أو عدد صور أقل"
        else -> "تعذّر تحويل الملف. أعد المحاولة"
    }

    /** اسم الناتج من اسم الملف المختار. */
    fun nameOf(c: Context, u: Uri): String = if (u.scheme == "file") u.lastPathSegment?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "ملف" else Store.name(c, u)

    /** الملفات التي تُحفظ أو تُرسل، بأسمائها. الصور بالصيغة المختارة. */
    suspend fun deliver(o: Out, jpg: Boolean): List<File> = withContext(Dispatchers.IO) {
        if (o.files.any { !it.exists() }) throw Bad("حذف الهاتف الملف المؤقت. أعد التحويل ثم احفظه")
        if (o.to != Kind.IMAGE) return@withContext o.files
        o.files.mapIndexed { i, f ->
            coroutineContext.ensureActive()
            val t = File(o.share, Store.safe(o.name) + (if (o.files.size > 1) "-${i + 1}" else "") + if (jpg) ".jpg" else ".png")
            if (!t.exists()) {
                space(f.parentFile!!, f.length()); val tmp = File(o.work, "one.tmp"); o.share.mkdirs()
                if (jpg) { val b = BitmapFactory.decodeFile(f.path) ?: throw Bad("تعذّرت قراءة الصورة"); try { tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 93, it) } } finally { b.recycle() } }
                else f.copyTo(tmp, true)
                if (!tmp.renameTo(t)) { tmp.copyTo(t, true); tmp.delete() }
            }
            t
        }
    }

    /** صورة صغيرة لترتيب الصفحات. من النظام إن وُجدت، وإلا فمن الملف نفسه. */
    fun thumb(c: Context, u: Uri): Bitmap? = runCatching { c.contentResolver.loadThumbnail(u, android.util.Size(260, 340), null) }.getOrNull() ?: runCatching {
        fun <T> read(f: (java.io.InputStream) -> T) = c.contentResolver.openInputStream(u)!!.use(f)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; read { BitmapFactory.decodeStream(it, null, o) }
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 340) o.inSampleSize *= 2
        read { BitmapFactory.decodeStream(it, null, o) }
    }.getOrNull()

    // ===================== الفتح =====================

    private fun space(d: File, need: Long = 0) { if (free(d) < KEEP_FREE + need) throw Bad(NO_SPACE) }

    /** يحذف بقايا التحويلات القديمة، ويترك ما أُرسل قبل قليل حتى يكتمل إرساله. */
    private fun sweep(app: Context) {
        val old = if (free(app.cacheDir) < KEEP_FREE * 3) 0L else System.currentTimeMillis() - 3_600_000L
        listOf("convert", "share/convert").forEach { d -> File(app.cacheDir, d).listFiles()?.forEach { if (old == 0L || it.lastModified() < old) it.deleteRecursively() } }
    }

    private suspend fun take(app: Context, u: Uri, from: Kind, dir: File, no: Int): File {
        val tmp = File(dir, "in$no.tmp")
        val i = (try { app.contentResolver.openInputStream(u) } catch (e: Exception) { null }) ?: throw Bad("تعذّر فتح الملف. اختره من جديد")
        i.use { s -> tmp.outputStream().use { o ->
            val b = ByteArray(1 shl 16); var k = 0
            while (true) { coroutineContext.ensureActive(); val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (++k % 128 == 0) space(dir) }
        } }
        if (tmp.length() == 0L) throw Bad("الملف فارغ")
        val (got, ext) = sniff(tmp)
        if (got == null) throw when (from) { Kind.IMAGE -> Bad("تعذّر فتح الصورة. قد تكون تالفة أو بصيغة غير مدعومة"); Kind.PDF -> Bad("هذا الملف ليس PDF، أو أنه تالف"); Kind.DOCX -> WordRender.Bad.Broken() }
        if (got != from) throw Bad("نوع الملف المختار ${kindName(got)}، والمطلوب ${kindName(from)}. غيّر الصيغة في «من» أو اختر ملفًا آخر")
        if (from == Kind.DOCX) WordRender.check(tmp)
        val f = File(dir, "src$no.$ext"); if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
        return f
    }

    /** نوع الملف من بدايته، والامتداد المناسب. ملف Word القديم (doc) يُعد Word، ثم يرفضه WordRender.check برسالته. */
    private fun sniff(f: File): Pair<Kind?, String> {
        val h = ByteArray(1024); val n = f.inputStream().use { it.read(h) }.coerceAtLeast(0); val s = String(h, 0, n, Charsets.ISO_8859_1)
        if (s.contains("%PDF-")) return Kind.PDF to "pdf"
        if (s.startsWith("PK\u0003\u0004") || s.startsWith("\u00D0\u00CF\u0011\u00E0")) return Kind.DOCX to "docx"
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null to ""
        return Kind.IMAGE to when (o.outMimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
    }

    // ===================== PDF =====================

    /** يفتح PDF، ويطلب كلمة المرور إن لزم. فتح المحمي متاح من أندرويد 15، وقبله رسالة واضحة. */
    private suspend fun <T> pdf(f: File, password: suspend (Boolean) -> String?, body: suspend (PdfRenderer) -> T): T {
        var pw: String? = null; var wrong = false
        while (true) {
            val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); var locked = false
            val r = try { val p = pw; if (p != null && Build.VERSION.SDK_INT >= 35) Pdf35.open(fd, p) else PdfRenderer(fd) }
                catch (e: SecurityException) { locked = true; null } catch (e: Exception) { null }
            if (r != null) return r.use { body(it) }
            runCatching { fd.close() }
            if (!locked) throw Bad("تعذّر فتح ملف PDF، فقد يكون تالفًا")
            if (Build.VERSION.SDK_INT < 35) throw Bad("ملف PDF هذا محمي بكلمة مرور، وإصدار أندرويد في هاتفك لا يفتحه. أزل الحماية ثم أعد المحاولة")
            pw = password(wrong) ?: throw ToWord.Bad.Cancelled; wrong = true
        }
    }

    @RequiresApi(35) internal object Pdf35 {
        fun open(fd: ParcelFileDescriptor, pw: String) = PdfRenderer(fd, android.graphics.pdf.LoadParams.Builder().setPassword(pw).build())
    }

    /** صورة PNG لكل صفحة بدقة 200 نقطة في البوصة، وأقصى مساحة 16 ميغابكسل للصفحات الكبيرة. */
    private suspend fun pdfToImages(f: File, dir: File, password: suspend (Boolean) -> String?, progress: (Step) -> Unit): List<File> = pdf(f, password) { r ->
        if (r.pageCount <= 0) throw Bad("ملف PDF فارغ")
        dir.mkdirs()
        List(r.pageCount) { i ->
            coroutineContext.ensureActive(); space(dir); progress(Step(ToWord.Stage.WRITE, i + 1, r.pageCount))
            val b = page(r, i) { w, h -> min(200f / 72f, sqrt(16_000_000f / (w.toFloat() * h))) }
            File(dir, "p${i + 1}.png").also { o -> try { o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { b.recycle() } }
        }
    }

    internal fun page(r: PdfRenderer, i: Int, scale: (Int, Int) -> Float): Bitmap = r.openPage(i).use { pg ->
        val k = scale(pg.width, pg.height)
        Bitmap.createBitmap(max(1, (pg.width * k).roundToInt()), max(1, (pg.height * k).roundToInt()), Bitmap.Config.ARGB_8888).also { b ->
            b.eraseColor(Color.WHITE); pg.render(b, null, Matrix().apply { setScale(k, k) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        }
    }

    /** صفحة من PDF الناتج للمعاينة. */
    fun preview(f: File, i: Int, px: Int): Bitmap? = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
        if (i >= r.pageCount) null else page(r, i) { w, h -> px.toFloat() / max(w, h) }
    }

    /** كل صورة في صفحة بشكلها نفسه، وأكبر مقاس A4. الصور تُضمَّن JPEG فيبقى الملف صغيرًا وواضحًا. */
    private suspend fun imagesToPdf(src: List<File>, out: File, progress: (Step) -> Unit) {
        out.outputStream().buffered().use { o ->
            val p = JpgPdf(o)
            src.forEachIndexed { i, f ->
                coroutineContext.ensureActive(); space(out.parentFile!!); progress(Step(ToWord.Stage.WRITE, i + 1, src.size))
                val b = Store.decode(f, 3000) ?: throw Bad("تعذّر فتح الصورة رقم ${i + 1}")
                val w = b.width; val h = b.height
                val jpg = try { ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() } finally { b.recycle() }
                val k = min(595.28f / min(w, h), 841.89f / max(w, h))
                p.page(jpg, w, h, w * k, h * k)
            }
            p.close()
        }
    }

    /** أبسط كاتب PDF: صورة JPEG واحدة تملأ كل صفحة. */
    internal class JpgPdf(private val o: OutputStream) {
        private var at = 0L; private val off = ArrayList<Long>(); private var pages = 0
        init { w("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n") }
        private fun w(b: ByteArray) { o.write(b); at += b.size }
        private fun w(s: String) = w(s.toByteArray(Charsets.ISO_8859_1))
        /** الكائن 1 الفهرس و2 قائمة الصفحات، ويُكتبان في الآخر. ثم 3 لكل صفحة: الصفحة، والرسم، والصورة. */
        private fun obj(id: Int, body: () -> Unit) { while (off.size <= id) off += 0L; off[id] = at; w("$id 0 obj\n"); body(); w("\nendobj\n") }
        private fun f(v: Float) = "%.2f".format(Locale.US, v)
        fun page(jpg: ByteArray, w: Int, h: Int, pw: Float, ph: Float) {
            val a = 3 + pages * 3; pages++
            obj(a) { w("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pw)} ${f(ph)}] /Resources << /XObject << /I ${a + 2} 0 R >> >> /Contents ${a + 1} 0 R >>") }
            val s = "q ${f(pw)} 0 0 ${f(ph)} 0 0 cm /I Do Q"
            obj(a + 1) { w("<< /Length ${s.length} >>\nstream\n$s\nendstream") }
            obj(a + 2) { w("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpg.size} >>\nstream\n"); w(jpg); w("\nendstream") }
        }
        fun close() {
            obj(1) { w("<< /Type /Catalog /Pages 2 0 R >>") }
            obj(2) { w("<< /Type /Pages /Count $pages /Kids [${(0 until pages).joinToString(" ") { "${3 + it * 3} 0 R" }}] >>") }
            val x = at; w("xref\n0 ${off.size}\n0000000000 65535 f \n")
            for (i in 1 until off.size) w("%010d 00000 n \n".format(Locale.US, off[i]))
            w("trailer\n<< /Size ${off.size} /Root 1 0 R >>\nstartxref\n$x\n%%EOF\n")
        }
    }
}
