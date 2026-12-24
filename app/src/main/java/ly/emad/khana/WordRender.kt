package ly.emad.khana

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PdfPrint
import android.print.PrintAttributes
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * ملف Word (docx) → PDF نصّه حقيقي بخطوط مضمّنة، أو صورة لكل صفحة. كله داخل الهاتف، بلا إنترنت.
 *
 * صفحة ويب مخفية (assets/word) تقرأ أجزاء الملف وترتّبها صفحاتٍ كما يرتّبها Word، ثم تُطبع إلى PDF،
 * ثم يضبط PdfFix مقاس كل صفحة ونص الحروف المركّبة. الصور تُرسم من ملف PDF نفسه، فالنتيجتان متطابقتان.
 */
object WordRender {
    /**
     * pages: عدد الصفحات. replaced: خط غير موجود في الهاتف → الخط الذي حلّ محله.
     * lost: عدد الصور والرسوم التي لا يعرضها الهاتف (EMF وWMF وTIFF ومخططات Word)، مكانها فارغ في الناتج.
     */
    class Result(val pages: Int, val replaced: List<Pair<String, String>>, val lost: Int = 0)

    sealed class Bad(msg: String) : Exception(msg) {
        class OldDoc : Bad("هذا ملف Word قديم (doc). احفظه بصيغة docx ثم أعد المحاولة")
        class Locked : Bad("الملف محمي بكلمة مرور. أزل الحماية ثم أعد المحاولة")
        class Broken : Bad("الملف تالف أو ليس ملف Word")
        class Empty : Bad("المستند فارغ")
        class TooBig : Bad("الملف كبير جدًا. الحد الأقصى 50 ميغابايت")
        class Failed(val why: String) : Bad("تعذّر تحويل الملف")
    }

    private const val HOST = "https://khana.local/"
    private const val MAX = 50L * 1024 * 1024
    private const val MAX_XML = 80L * 1024 * 1024
    private const val MAX_ALL = 600L * 1024 * 1024
    /** أطول مدة بلا أي تقدّم، وأطول مدة للتحويل كله. */
    private const val STALL = 60_000L
    private const val TOTAL = 6 * 60_000L

    /** تحويل واحد في كل مرة: صفحة ويب واحدة في الذاكرة. */
    private val one = Mutex()

    /** زمن كل مرحلة، في النسخة التجريبية فقط. */
    private var t0 = 0L
    private fun mark(s: String) { if (BuildConfig.DEBUG) { android.util.Log.i("khana", "word $s +${System.currentTimeMillis() - t0} ms"); t0 = System.currentTimeMillis() } }

    /** يفحص الملف قبل أي عمل، ويرمي الخطأ المناسب. */
    fun check(docx: File) {
        if (!docx.isFile) throw Bad.Broken()
        if (docx.length() > MAX) throw Bad.TooBig()
        if (docx.length() == 0L) throw Bad.Empty()
        val head = ByteArray(8); val n = docx.inputStream().use { it.read(head) }
        if (n == 8 && head[0] == 0xD0.toByte() && head[1] == 0xCF.toByte() && head[2] == 0x11.toByte() && head[3] == 0xE0.toByte()) {
            // حاوية OLE: docx بكلمة مرور فيها EncryptedPackage، وdoc القديم فيه WordDocument
            throw when { has(docx, "EncryptedPackage") -> Bad.Locked(); has(docx, "WordDocument") || docx.length() < 4096 -> Bad.OldDoc(); else -> Bad.Broken() }
        }
        if (n < 4 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) throw Bad.Broken()
        try {
            ZipFile(docx).use { z ->
                if (z.getEntry("[Content_Types].xml") == null) throw Bad.Broken()
                var all = 0L
                for (e in z.entries()) { val s = max(0L, e.size); all += s; if (all > MAX_ALL || (e.name.endsWith(".xml") && s > MAX_XML)) throw Bad.TooBig() }
                val main = mainPart(z) ?: throw Bad.Broken()
                z.getInputStream(z.getEntry(main)).use { i -> val b = ByteArray(8192); while (i.read(b) >= 0) { /* يتأكد من سلامة الضغط والمجموع */ } }
            }
        } catch (e: Bad) { throw e } catch (e: Exception) { throw Bad.Broken() }
    }

    /** يبحث عن اسم (UTF-16LE) في فهرس حاوية OLE. */
    private fun has(f: File, name: String): Boolean {
        val pat = name.toByteArray(Charsets.UTF_16LE); var k = 0
        f.inputStream().buffered(1 shl 16).use { i ->
            while (true) { val b = i.read(); if (b < 0) return false; k = if (b.toByte() == pat[k]) k + 1 else if (b.toByte() == pat[0]) 1 else 0; if (k == pat.size) return true }
        }
    }

    /** مسار النص الرئيسي من _rels/.rels (غالبًا word/document.xml). */
    private fun mainPart(z: ZipFile): String? {
        val rels = z.getEntry("_rels/.rels")?.let { e -> z.getInputStream(e).use { it.readBytes().toString(Charsets.UTF_8) } }
        val m = rels?.let { r -> Regex("<(?:\\w+:)?Relationship\\b[^>]*>").findAll(r).map { it.value }.firstOrNull { it.contains("/officeDocument\"") } }
        val t = m?.let { Regex("Target=\"([^\"]+)\"").find(it) }?.groupValues?.get(1)?.removePrefix("/")
        return listOfNotNull(t, "word/document.xml").firstOrNull { z.getEntry(it) != null && it.startsWith("word/") } ?: t?.takeIf { z.getEntry(it) != null && it.contains("document") }
    }

    /** يحوّل الملف إلى PDF في out. progress(تم، من 100). الإلغاء يغلق صفحة الويب ويحذف المؤقت. */
    suspend fun toPdf(c: Context, docx: File, out: File, progress: (Int, Int) -> Unit = { _, _ -> }): Result = one.withLock {
        val app = c.applicationContext
        val raw = File(app.cacheDir, "word_${System.nanoTime()}.pdf"); var made = false
        try {
            val main = withContext(Dispatchers.IO) { check(docx); Fonts.init(app); ZipFile(docx).use { mainPart(it)!! } }
            progress(1, 100); t0 = System.currentTimeMillis()
            val zip = withContext(Dispatchers.IO) { ZipFile(docx) }
            val done = try { withContext(Dispatchers.Main) { web(app, zip, main, raw, progress) } } finally { withContext(NonCancellable + Dispatchers.IO) { zip.close() } }
            withContext(Dispatchers.IO) {
                val tmp = File(out.path + ".tmp")
                try {
                    out.absoluteFile.parentFile?.mkdirs()
                    val pages = PdfFix.fix(raw, tmp, done.sizes)
                    mark("fixed")
                    if (pages != done.sizes.size) throw Bad.Failed("pages $pages of ${done.sizes.size}")
                    coroutineContext.ensureActive(); made = true
                    if (!tmp.renameTo(out)) { tmp.copyTo(out, true) }
                } finally { tmp.delete() }
            }
            progress(100, 100)
            Result(done.sizes.size, done.replaced, done.lost).also { made = false }
        } catch (e: TimeoutCancellationException) { throw Bad.Failed("timeout")
        } catch (e: Bad) { throw e
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: OutOfMemoryError) { throw Bad.Failed("memory")
        } catch (e: Exception) { throw Bad.Failed(e.toString())
        } finally { raw.delete(); if (made) out.delete() } // أُلغي في آخر لحظة: لا يبقى ملف لم يُسلَّم
    }

    /** صورة لكل صفحة (قرابة 200 نقطة في البوصة) في dir: p1.png، p2.png… أو jpg. */
    suspend fun toImages(c: Context, docx: File, dir: File, jpg: Boolean, progress: (Int, Int) -> Unit = { _, _ -> }): Pair<Result, List<File>> {
        val pdf = File(c.applicationContext.cacheDir, "wordimg_${System.nanoTime()}.pdf")
        val made = ArrayList<File>(); var ok = false
        try {
            val r = toPdf(c, docx, pdf) { a, _ -> progress(a * 7 / 10, 100) }
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { p ->
                    for (i in 0 until p.pageCount) {
                        coroutineContext.ensureActive()
                        val f = File(dir, "p${i + 1}.${if (jpg) "jpg" else "png"}"); made += f
                        p.openPage(i).use { pg ->
                            // 200 نقطة في البوصة، وأقصى مساحة 16 ميغابكسل للصفحات الكبيرة
                            val k = min(200f / 72f, sqrt(16_000_000f / (pg.width * pg.height)))
                            val bm = Bitmap.createBitmap(max(1, (pg.width * k).roundToInt()), max(1, (pg.height * k).roundToInt()), Bitmap.Config.ARGB_8888)
                            try {
                                bm.eraseColor(Color.WHITE)
                                pg.render(bm, null, Matrix().apply { setScale(k, k) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                bm.density = 200
                                f.outputStream().use { bm.compress(if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 93, it) }
                            } finally { bm.recycle() }
                        }
                        progress(70 + 30 * (i + 1) / p.pageCount, 100)
                    }
                } }
            }
            ok = true
            return r to made
        } catch (e: Bad) { throw e
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: OutOfMemoryError) { throw Bad.Failed("memory")
        } catch (e: Exception) { throw Bad.Failed(e.toString())
        } finally { pdf.delete(); if (!ok) made.forEach { it.delete() } }
    }

    /** sizes: عرض كل صفحة وارتفاعها بالنقاط. */
    private class Laid(val sizes: List<FloatArray>, val replaced: List<Pair<String, String>>, val lost: Int)

    /** ما تناديه صفحة الويب. ينادى من خيط آخر. */
    private class Bridge(val laid: CompletableDeferred<JSONObject>, val step: (Int) -> Unit) {
        @JavascriptInterface fun step(done: Int, total: Int) { if (total > 0) step(done * 100 / total) }
        @JavascriptInterface fun done(json: String) { runCatching { laid.complete(JSONObject(json)) }.onFailure { laid.completeExceptionally(Bad.Failed("json")) } }
        @JavascriptInterface fun fail(kind: String, why: String) { laid.completeExceptionally(when (kind) { "empty" -> Bad.Empty(); "broken" -> Bad.Broken(); else -> Bad.Failed(why) }) }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private suspend fun web(app: Context, zip: ZipFile, main: String, raw: File, progress: (Int, Int) -> Unit): Laid {
        val laid = CompletableDeferred<JSONObject>()
        var last = System.currentTimeMillis()
        val w = try { WebView(app) } catch (e: Throwable) { throw Bad.Failed("webview: ${e.message}") }
        val cs = CancellationSignal()
        try {
            w.setBackgroundColor(Color.WHITE)
            w.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            w.settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true // لا شيء يخرج إلى الشبكة: كل ما تطلبه الصفحة يأتي من serve
                allowFileAccess = false; allowContentAccess = false; domStorageEnabled = false; setGeolocationEnabled(false)
                cacheMode = WebSettings.LOAD_NO_CACHE; textZoom = 100; minimumFontSize = 1; minimumLogicalFontSize = 1
                safeBrowsingEnabled = false; useWideViewPort = true; loadWithOverviewMode = false
                layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
            }
            val fonts = fontsJson()
            w.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, q: WebResourceRequest) = serve(app, zip, main, fonts, q.url.toString())
                override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest) = true
                override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { laid.completeExceptionally(Bad.Failed("renderer gone")); cs.cancel(); return true }
            }
            w.webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean { if (BuildConfig.DEBUG) android.util.Log.i("khana", "word.js: ${m.message()} (${m.lineNumber()})"); return true }
            }
            w.addJavascriptInterface(Bridge(laid) { p -> last = System.currentTimeMillis(); w.post { progress(2 + p * 78 / 100, 100) } }, "Khana")
            w.layout(0, 0, 1080, 1920)
            w.loadUrl(HOST + "index.html")
            val o = withTimeout(TOTAL) {
                while (true) {
                    val r = kotlinx.coroutines.withTimeoutOrNull(2000) { laid.await() }
                    if (r != null) return@withTimeout r
                    if (System.currentTimeMillis() - last > STALL) throw Bad.Failed("stalled")
                }
                @Suppress("UNREACHABLE_CODE") error("")
            }
            mark("laid")
            val a = o.getJSONArray("pages")
            val sizes = List(a.length()) { i -> a.getJSONArray(i).let { floatArrayOf(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) } }
            if (sizes.isEmpty()) throw Bad.Empty()
            val rep = o.optJSONArray("replaced") ?: JSONArray()
            progress(82, 100)
            // ورقة الطباعة أكبر قليلًا من أكبر صفحة، فلا يقسمها التقريب، ثم يضبط PdfFix المقاس الصحيح
            val wp = ceil(sizes.maxOf { it[0] }) + 6; val hp = ceil(sizes.maxOf { it[1] }) + 6
            val at = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize("w", "w", (wp * 1000 / 72).roundToInt(), (hp * 1000 / 72).roundToInt()))
                .setResolution(PrintAttributes.Resolution("r", "r", 600, 600)).setMinMargins(PrintAttributes.Margins.NO_MARGINS).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
            val printed = CompletableDeferred<Unit>()
            ParcelFileDescriptor.open(raw, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use { fd ->
                PdfPrint.print(w.createPrintDocumentAdapter("word"), at, fd, cs, object : PdfPrint.Done {
                    override fun ok() { printed.complete(Unit) }
                    override fun fail(why: String) { printed.completeExceptionally(Bad.Failed(why)) }
                })
                withTimeout(120_000) { printed.await() }
            }
            mark("printed")
            progress(94, 100)
            return Laid(sizes, List(rep.length()) { i -> rep.getJSONArray(i).let { it.getString(0) to it.getString(1) } }, o.optInt("lost"))
        } finally {
            cs.cancel(); w.stopLoading(); w.removeJavascriptInterface("Khana"); w.webViewClient = WebViewClient(); w.destroy()
        }
    }

    private fun fontsJson() = JSONArray().apply {
        Fonts.all.forEach { f -> put(JSONObject().put("key", f.key).put("family", f.family).put("word", f.word).put("bold", f.bold).put("arabic", f.arabic).put("wght", f.wght ?: 0).put("user", f.user)) }
    }.toString().toByteArray()

    /** كل ما تطلبه الصفحة يُجاب من هنا: ملفاتنا، والخطوط، وأجزاء المستند. وما عداها يُرفض. */
    private fun serve(app: Context, zip: ZipFile, main: String, fonts: ByteArray, url: String): WebResourceResponse {
        fun res(type: String, i: InputStream) = WebResourceResponse(type, if (type.startsWith("font") || type.startsWith("image")) null else "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), i)
        try {
            if (url.startsWith(HOST)) {
                val p = java.net.URLDecoder.decode(url.removePrefix(HOST).replace("+", "%2B"), "UTF-8")
                when {
                    p == "index.html" -> return res("text/html", app.assets.open("word/index.html"))
                    p == "word.js" -> return res("text/javascript", app.assets.open("word/word.js"))
                    p == "fonts.json" -> return res("application/json", ByteArrayInputStream(fonts))
                    p == "main" -> return res("text/plain", ByteArrayInputStream(main.toByteArray()))
                    p.startsWith("wf/") && !p.contains("..") -> return res("font/woff2", app.assets.open("word/fonts/" + p.removePrefix("wf/")))
                    p.startsWith("font/") -> { val f = Fonts.all.firstOrNull { it.key == p.removePrefix("font/") }; if (f != null) return res("font/ttf", if (f.user) File(f.file).inputStream() else app.assets.open("fonts/${f.file}")) }
                    p.startsWith("docx/") -> { val e = zip.getEntry(p.removePrefix("docx/")); if (e != null) return res(if (e.name.endsWith(".xml") || e.name.endsWith(".rels")) "text/plain" else "application/octet-stream", zip.getInputStream(e)) }
                }
            }
        } catch (e: Exception) { /* يُعامل كغير موجود */ }
        return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
