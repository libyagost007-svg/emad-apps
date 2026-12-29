package ly.emad.nasikh

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

object Engine {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** المعالجة والقراية بأولوية أقل شوية من الكاميرا: الورقة الجاية تنلقط بسرعة حتى والصفحة اللي قبلها تتعالج. */
    private fun lowThread() = Executors.newSingleThreadExecutor { r -> Thread { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT + 4); r.run() } }
    private val work = lowThread().asCoroutineDispatcher()
    private val read = lowThread().asCoroutineDispatcher()
    private lateinit var app: Context

    fun init(c: Context) { app = c.applicationContext }

    /** يكمل أي صفحة قُطعت معالجتها عند إغلاق التطبيق. */
    fun resume() {
        (Store.docs + Vault.docs).forEach { d -> d.pages.filter { it.raw.exists() || !it.out().exists() || it.vrot != it.rot }.forEach { p -> scope.launch { full(p) } } }
        // صفحات من نسخ قديمة ما عندهاش نص محفوظ للبحث
        Store.docs.forEach { d -> d.pages.filter { it.text == null && it.out().exists() && it.quad != null }.forEach { p -> scope.launch { readText(p, rotate = false) } } }
    }

    fun add(d: Doc, photo: File, replace: PageItem?, plain: Boolean = false): PageItem {
        val p = replace ?: PageItem(d)
        if (!photo.renameTo(p.raw)) { photo.copyTo(p.raw, true); photo.delete() }
        p.quad = null; p.rot = 0; p.upright = false; p.failed = false; p.dark = false; p.strokes = listOf(); p.text = null; p.card = false; p.plain = plain
        if (plain) { p.quad = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f); p.upright = true }
        if (replace == null) d.pages.add(p)
        Store.keep(d); Store.save(d)
        scope.launch { full(p) }
        return p
    }

    /** بطاقة: الوجه فوق والظهر تحته على صفحة A4 بالحجم الحقيقي (85.6 × 54 مم). */
    fun addCard(d: Doc, front: File, back: File, replace: PageItem?): PageItem {
        val p = replace ?: PageItem(d)
        p.quad = null; p.rot = 0; p.upright = true; p.failed = false; p.dark = false; p.strokes = listOf(); p.text = null; p.card = true
        p.busy = true
        if (replace == null) d.pages.add(p)
        Store.keep(d); Store.save(d)
        scope.launch {
            try {
                withContext(work) {
                    // وثيقة شخصية: 400 نقطة في البوصة وكل وجه بـ«ممسوح ضوئيًا». غير هذا: 300 نقطة، بلا تعديل
                    val hi = d.personal; val k = if (hi) 4f / 3 else 1f
                    val W = (2480 * k).roundToInt(); val H = (3508 * k).roundToInt(); val cw = (1011 * k).roundToInt(); val ch = (638 * k).roundToInt()
                    val page = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); page.eraseColor(android.graphics.Color.WHITE)
                    val cv = android.graphics.Canvas(page); val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                    listOf(front, back).forEachIndexed { i, f ->
                        val src = upright(f, 3000)
                        if (brightness(src) < 26) { src.recycle(); throw Dark() }
                        val r = Native.detect(src); val w = src.width.toFloat(); val h = src.height.toFloat()
                        var q = if (r[8] > 0f) r.copyOf(8) else floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
                        val s = Native.outSize(q, src.width, src.height, 1200, true)
                        if (s[1] > s[0]) q = FloatArray(8) { q[(it + 6) % 8] } // البطاقة عرضية دايما
                        val card = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                        check(Native.render(src, q, card, if (hi) Mode.SCAN.native else Mode.RAW.native, false, null)); src.recycle()
                        val top = ((if (i == 0) 700 else 700 + 638 + 380) * k).roundToInt(); val left = (W - cw) / 2
                        cv.drawBitmap(card, null, android.graphics.Rect(left, top, left + cw, top + ch), paint); card.recycle(); f.delete()
                    }
                    write(p.src, page, 92); page.recycle(); p.raw.delete()
                }
                p.quad = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
                full(p)
            } catch (e: CancellationException) { throw e
            } catch (e: Dark) { p.failed = true; p.dark = true; p.busy = false; Nav.say("الصورة مظلمة. شغّل الكشاف وأعد التقاطها", true)
            } catch (e: Throwable) { android.util.Log.e("nasikh", "card", e); p.failed = true; p.busy = false }
        }
        return p
    }

    /** calm: بعد التدوير نستنوا شوية قبل القراية، باش اللي يضغط مرات ورا بعض ما تنقراش صفحته كل مرة. */
    private suspend fun full(p: PageItem, calm: Long = 0) {
        if (!render(p)) return // جا تعديل أحدث، وهو اللي يكمّل
        if (calm > 0) { val t = p.token; kotlinx.coroutines.delay(calm); if (p.token != t) return }
        if (!p.failed && p.text == null) readText(p, rotate = !p.upright)
    }

    /** يرجع true لو هذي آخر معالجة للصفحة (ما جاش بعدها تعديل). */
    suspend fun render(p: PageItem): Boolean {
        val t = ++p.token; p.busy = true; p.failed = false; p.dark = false
        val d = p.doc; val mode = d.mode
        try {
            var q = p.quad; val rot = p.rot; val turns = p.turns
            val size = withContext(work) {
                if (p.token != t) return@withContext null
                if (p.raw.exists()) {
                    val b = upright(p.raw, 4096)
                    write(p.src, b, 95); b.recycle(); p.raw.delete() // الأصل بجودة عالية: كل تفصيلة في الصورة تقعد للمعالجة
                }
                val src = upright(p.src, if (p.card) 4700 else 4096)
                if (!p.plain && brightness(src) < 26) { src.recycle(); throw Dark() }
                if (q == null) {
                    val r = Native.detect(src)
                    // بعد الكشف: قص أي شي ملتصق بالحافة مش من الورقة (طاولة، أرضية، ظل)
                    // ولو الورقة مالية الصورة كلها وما لقيناش حوافها، نبدأ من الصورة كاملة ونقص منها برضو
                    val w = src.width.toFloat(); val h = src.height.toFloat()
                    val px = Native.tighten(src, if (r[8] > 0f) r.copyOf(8) else floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h))
                    q = FloatArray(8) { px[it] / if (it % 2 == 0) w else h }
                }
                val px = pixels(q!!, rot, src.width, src.height)
                val s = if (p.plain) { val o = if (rot % 2 == 0) intArrayOf(src.width, src.height) else intArrayOf(src.height, src.width); val k = minOf(1f, mode.long.toFloat() / max(o[0], o[1])); intArrayOf(maxOf(16, (o[0] * k).roundToInt()), maxOf(16, (o[1] * k).roundToInt())) }
                    else Native.outSize(px, src.width, src.height, if (p.card && mode == Mode.SCAN) 4700 else mode.long, mode == Mode.BW)
                val dst = Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888)
                // صفحة بطاقة بـ«ممسوح ضوئيًا»: كل وجه تعالج لوحده وقت التجميع، فالصفحة ما تتعالجش مرة ثانية
                check(Native.render(src, px, dst, if (p.card && mode == Mode.SCAN) Mode.RAW.native else mode.native, !p.card && !p.plain, mask(p.strokes, rot, s[0], s[1])))
                val bw = mode == Mode.BW
                p.mrcMask.delete(); p.mrcBg.delete()
                // ورقة كتابة ملونة ولا رمادي: نسخة بدقة عالية للـPDF «طبقتين» (أخف وأوضح)
                val hi = if (!bw && !p.card && !p.plain && (mode == Mode.COLOR || mode == Mode.GRAY)) runCatching {
                    val o = Native.outSize(px, src.width, src.height, MRC_LONG, false)
                    if (max(o[0], o[1]) <= max(s[0], s[1])) null else Bitmap.createBitmap(o[0], o[1], Bitmap.Config.ARGB_8888).also { check(Native.render(src, px, it, mode.native, true, mask(p.strokes, rot, o[0], o[1]))) }
                }.getOrNull() else null
                src.recycle()
                if (bw) { val tmp = File(d.dir, p.id + ".tmp"); check(Native.g4(dst, tmp.path)); check(tmp.renameTo(p.out(true))) } else write(p.out(false), dst, if (mode == Mode.SCAN) 92 else 64)
                val k = 1500f / max(s[0], s[1])
                val v = if (k < 1f) halfThen(dst, (s[0] * k).roundToInt(), (s[1] * k).roundToInt()) else dst
                write(p.view, v, 84); if (v !== dst) v.recycle(); dst.recycle()
                p.out(!bw).delete()
                val mm = hi?.let { b -> runCatching { mrc(b, p) }.onFailure { android.util.Log.e("nasikh", "mrc", it) }.getOrNull().also { b.recycle() } }
                if (mm == null) { p.mrcMask.delete(); p.mrcBg.delete() }
                intArrayOf(s[0], s[1], if (bw) 1 else 0, mm?.get(0) ?: 0, mm?.get(1) ?: 0)
            }
            if (size != null && p.token == t) {
                if (p.quad == null) p.quad = q
                p.w = size[0]; p.h = size[1]; p.bw = size[2] == 1; p.mw = size[3]; p.mh = size[4]; p.vrot = rot; p.vturns = turns; p.ver++; Store.save(d)
            }
        } catch (e: CancellationException) { throw e
        } catch (e: Dark) { if (p.token == t) { p.failed = true; p.dark = true; Nav.say("الصورة مظلمة. شغّل الكشاف وأعد التقاطها", true) }
        } catch (e: Throwable) { android.util.Log.e("nasikh", "render", e); if (p.token == t) { p.failed = true; if (lowSpace()) Nav.say(FULL, true) }
        } finally { if (p.token == t) p.busy = false }
        return p.token == t
    }

    class Dark : Exception()

    const val FULL = "ذاكرة الهاتف ممتلئة. أفرغ بعض المساحة ثم أعد المحاولة"
    /** أقل من 40 ميغا فاضية: الكتابة تفشل وأغلب السبب المساحة. */
    fun lowSpace() = runCatching { app.filesDir.usableSpace < 40L * 1024 * 1024 }.getOrDefault(false)

    /** متوسط الإضاءة من 0 إلى 255. */
    fun brightness(b: Bitmap): Int {
        val s = Bitmap.createScaledBitmap(b, 48, 64, true); var sum = 0L
        for (y in 0 until s.height) for (x in 0 until s.width) { val c = s.getPixel(x, y); sum += ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8 }
        if (s !== b) s.recycle(); return (sum / (48 * 64)).toInt()
    }

    private fun halfThen(b: Bitmap, w: Int, h: Int): Bitmap {
        var c = b
        while (c.width >= w * 2) { val n = Bitmap.createScaledBitmap(c, c.width / 2, c.height / 2, true); if (c !== b) c.recycle(); c = n }
        val r = Bitmap.createScaledBitmap(c, w, h, true); if (r !== c && c !== b) c.recycle(); return r
    }

    fun pixels(q: FloatArray, rot: Int, w: Int, h: Int) = FloatArray(8) { val k = (it / 2 - rot + 8) % 4; if (it % 2 == 0) q[k * 2] * w else q[k * 2 + 1] * h }

    fun setMode(d: Doc, m: Mode) { if (d.mode == m) return; d.mode = m; Store.save(d); d.pages.forEach { p -> scope.launch { full(p, 700) } } }

    /** ربع لفة مع عقارب الساعة. اختياره يغلب العدل التلقائي (upright)، والصفحة تتجهز من الأصل فما تنقصش دقتها،
     *  وتنقرا من جديد لأن القراية الأولى كانت على اتجاه غلط. */
    fun rotate(p: PageItem) { p.rot = (p.rot + 1) % 4; p.turns++; p.upright = true; p.text = null; Store.save(p.doc)
        if (p.card && p.quad == null) return // البطاقة لسا تتجمّع من وجهين: لما تكمّل تطلع باللفة هذي
        scope.launch { full(p, 700) } }

    fun recrop(p: PageItem, q: FloatArray) { p.quad = q; p.strokes = listOf(); scope.launch { full(p, 700) } }

    /** يضيف خطوط ممحاة مرسومة على الصفحة كما تظهر الآن. */
    fun erase(p: PageItem, drawn: List<Stroke>) {
        p.strokes = p.strokes + drawn.map { s -> Stroke(s.width, FloatArray(s.pts.size).also { o -> for (i in 0 until s.pts.size / 2) { val (u, v) = Frame.toBase(s.pts[2 * i], s.pts[2 * i + 1], p.rot); o[2 * i] = u; o[2 * i + 1] = v } }) }
        scope.launch { full(p, 700) }
    }

    fun clearErase(p: PageItem) { if (p.strokes.isEmpty()) return; p.strokes = listOf(); scope.launch { full(p, 700) } }

    /** قناع الممحاة بحجم الصفحة الناتجة. */
    private fun mask(st: List<Stroke>, rot: Int, w: Int, h: Int): ByteArray? {
        if (st.isEmpty()) return null
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8); val c = android.graphics.Canvas(b)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND; color = android.graphics.Color.BLACK }
        for (s in st) {
            paint.strokeWidth = s.width * max(w, h); val path = android.graphics.Path()
            for (i in 0 until s.pts.size / 2) { val (x, y) = Frame.fromBase(s.pts[2 * i], s.pts[2 * i + 1], rot); if (i == 0) { path.moveTo(x * w, y * h); path.lineTo(x * w + .1f, y * h) } else path.lineTo(x * w, y * h) }
            c.drawPath(path, paint)
        }
        val buf = java.nio.ByteBuffer.allocate(b.rowBytes * h); b.copyPixelsToBuffer(buf); b.recycle()
        val all = buf.array(); if (b.rowBytes == w) return all
        return ByteArray(w * h).also { o -> for (y in 0 until h) System.arraycopy(all, y * b.rowBytes, o, y * w, w) }
    }

    // ---------- قراءة النص: عدل الاتجاه واقتراح الاسم ----------
    /** قراءة نص صورة جاهزة (صفحة PDF أو صورة) للأداة «نسخ النص». */
    suspend fun recognize(b: Bitmap): String = withContext(read) { readPage(b) }

    /** خطوط الجداول والإطارات تخلي محرك القراية يحسب الجدول رسمة ويتخطى كل اللي فيه (شهادة ميلاد مثلا:
     *  41% بس من الكلمات انقرت، وبعد شيل الخطوط 95%). نشيلوا أي خط طويل أفقي ولا عمودي، ونخلّوا الكتابة. */
    private fun noLines(b: Bitmap): Bitmap? {
        val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val dark = BooleanArray(w * h) { val c = px[it]; ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8 < 140 }
        val kill = BooleanArray(w * h)
        // نسامحوا ميلان بكسل: الأفقي نقروه على الغامق ومع اللي فوقه وتحته، والعمودي مع اللي يمينه وشماله
        val dh = BooleanArray(w * h) { val y = it / w; dark[it] || (y > 0 && dark[it - w]) || (y < h - 1 && dark[it + w]) }
        val dv = BooleanArray(w * h) { val x = it % w; dark[it] || (x > 0 && dark[it - 1]) || (x < w - 1 && dark[it + 1]) }
        // أفقي: سطر طوله سدس عرض الصفحة على الأقل
        val L = w / 6
        for (y in 0 until h) { var x = 0; val o = y * w
            while (x < w) { if (!dh[o + x]) { x++; continue }; val s0 = x; while (x < w && dh[o + x]) x++
                if (x - s0 >= L) for (yy in maxOf(0, y - 1)..minOf(h - 1, y + 1)) java.util.Arrays.fill(kill, yy * w + s0, yy * w + x, true) } }
        // عمودي: طوله جزء من 12 من طول الصفحة (أطول من أي حرف)
        val L2 = h / 12
        for (x in 0 until w) { var y = 0
            while (y < h) { if (!dv[y * w + x]) { y++; continue }; val s0 = y; while (y < h && dv[y * w + x]) y++
                if (y - s0 >= L2) for (yy in s0 until y) for (xx in maxOf(0, x - 1)..minOf(w - 1, x + 1)) kill[yy * w + xx] = true } }
        var n = 0; for (i in px.indices) if (kill[i] && dark[i]) { px[i] = -1; n++ }
        if (n < w * h / 2000) return null // ما فيش جدول ولا إطار: القراية العادية تكفي
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** «نسخ النص»: نقروا الصفحة ثلاث مرات (بلا خطوط الجدول، كما هي، وكتلة وحدة) وناخذوا كل سطر مرة وحدة،
     *  وبعدها نرتبوها صفوف: اللي على نفس الارتفاع (خانة الجدول وقيمتها) في سطر واحد من اليمين للشمال. */
    private fun readPage(b: Bitmap, base: List<Line>? = null): String {
        val g = noLines(b); val plain = base ?: ocr(b)
        val passes = if (g == null) listOf(plain) else listOf(ocr(g), plain, ocr(g, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)).also { g.recycle() }
        fun key(t: String) = Namer.norm(t).filter { it.isLetterOrDigit() }
        fun arabic(t: String) = t.count { it in '\u0600'..'\u06FF' }
        fun latin(t: String) = t.count { it in 'a'..'z' || it in 'A'..'Z' }
        val kept = ArrayList<Line>()
        for (ls in passes) for (l in ls) {
            val k = key(l.text); if (l.conf <= 30 || k.length < 2) continue
            val dup = kept.any { o ->
                if (l.height > 0 && o.height > 0 && l.width > 0 && o.width > 0) {
                    val ix = minOf(l.left + l.width, o.left + o.width) - maxOf(l.left, o.left); val iy = minOf(l.top + l.height, o.top + o.height) - maxOf(l.top, o.top)
                    ix > 0 && iy > 0 && ix.toLong() * iy >= minOf(l.width.toLong() * l.height, o.width.toLong() * o.height) * 6 / 10
                } else { val ko = key(o.text); ko == k || (ko.length >= 4 && k.contains(ko)) || (k.length >= 4 && ko.contains(k)) } }
            if (!dup) kept.add(l)
        }
        // صفحة عربية: سطر إنجليزي بثقة ضعيفة غالبا شعار ولا زخرفة انقرت غلط
        val ar = kept.sumOf { arabic(it.text) }; val la = kept.sumOf { latin(it.text) }
        val clean = if (ar > la * 2) kept.filter { arabic(it.text) > 0 || latin(it.text) == 0 || it.conf >= 75 } else kept
        // صفوف
        val rows = ArrayList<MutableList<Line>>()
        for (l in clean.sortedBy { it.top + it.height / 2 }) {
            val r = rows.lastOrNull()?.takeIf { row -> l.height > 0 && row.all { o -> o.height > 0 && minOf(l.top + l.height, o.top + o.height) - maxOf(l.top, o.top) >= minOf(l.height, o.height) / 2 } }
            if (r != null) r.add(l) else rows.add(mutableListOf(l))
        }
        return rows.joinToString("\n") { row -> val rtl = row.sumOf { arabic(it.text) } >= row.sumOf { latin(it.text) }
            (if (rtl) row.sortedByDescending { it.left + it.width } else row.sortedBy { it.left }).joinToString("   ") { it.text } }
    }

    /** صورة من الهاتف: نعدلها لو فيها ورقة مصوّرة، وإلا نقراها كما هي. */
    suspend fun recognizePhoto(f: File): String {
        val b = withContext(work) {
            val src = upright(f, 2600); val r = Native.detect(src)
            if (r[8] <= 0f) return@withContext src
            val q = r.copyOf(8); val s = Native.outSize(q, src.width, src.height, 1800, false)
            Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888).also { Native.render(src, q, it, Mode.GRAY.native, true, null); src.recycle() }
        }
        return recognize(b).also { b.recycle() }
    }

    class Snap(val lines: List<String>, val view: File)
    /** للاختبارات: كل سطر انقرا وثقته. */
    @Volatile var snapLog = ""
    /** للاختبارات: مجلد نحطوا فيه الصور اللي انقرت بالضبط، باش نقارنوها برا. */
    @Volatile var snapDebug: File? = null
    fun snapFile(): File = File(app.cacheDir, "snap").apply { mkdirs() }.let { File(it, "s" + System.nanoTime() + ".jpg") }

    /** «صلاحية وثائق» و«كَرت»: صورة وثيقة ولا كرت ولا لافتة. نقصّوها ونعدلوها، ونقروا نصها مهما كان اتجاهها. */
    suspend fun readSnap(f: File, view: File, latin: Boolean = false): Snap = withContext(read) {
        val src = upright(f, 2600); val w = src.width.toFloat(); val h = src.height.toFloat(); val r = Native.detect(src)
        val found = r[8] > .5f
        var q = if (found) r.copyOf(8) else floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        val sv = Native.outSize(q, src.width, src.height, 1600, false); var shown = Bitmap.createBitmap(sv[0], sv[1], Bitmap.Config.ARGB_8888)
        Native.render(src, q, shown, Mode.RAW.native, false, null)
        // نفس مقاس وتنظيف قراية المستندات (1500 والتنظيف شغّال): يشيل الظل ويخلي الكتابة العادية واضحة
        fun gray(qq: FloatArray): Bitmap { val so = Native.outSize(qq, src.width, src.height, 1500, false); return Bitmap.createBitmap(so[0], so[1], Bitmap.Config.ARGB_8888).also { Native.render(src, qq, it, Mode.GRAY.native, true, null) } }
        fun plain(qq: FloatArray): Bitmap { val so = Native.outSize(qq, src.width, src.height, 1500, false); return Bitmap.createBitmap(so[0], so[1], Bitmap.Config.ARGB_8888).also { Native.render(src, qq, it, Mode.RAW.native, false, null) } }
        fun chars(l: List<Line>) = l.sumOf { it.text.length }
        fun mean(l: List<Line>) = l.sumOf { (it.text.length * it.conf).toDouble() } / maxOf(1, chars(l))
        fun score(l: List<Line>) = l.sumOf { if (it.conf > 50) (it.text.length * it.conf).toDouble() else 0.0 }
        class Seen(val lines: List<Line>, val rot: Int, val img: Bitmap)
        fun look(b0: Bitmap): Seen {
            var b = b0; var rot = 0
            if (Native.textDir(b) == 1) { b = turn(b, 270); rot = 270 }
            var best = ocr(b)
            if (chars(best) < 40 || mean(best) < 72) { val t = turn(b, 180); val o = ocr(t); if (score(o) > score(best) * 1.3 && score(o) > 300) { best = o; rot = (rot + 180) % 360; b = t } }
            return Seen(best, rot, b)
        }
        var seen = look(gray(q))
        // لافتة ولا صورة بلا حواف واضحة: لو القص طلّع كلام قليل، نقروا الصورة كاملة
        if (found && chars(seen.lines.filter { it.conf > 20 }) < 25) {
            val all = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h); val s2 = look(gray(all))
            if (score(s2.lines) > score(seen.lines)) { seen = s2; q = all; shown.recycle(); val o = Native.outSize(all, src.width, src.height, 1600, false); shown = Bitmap.createBitmap(o[0], o[1], Bitmap.Config.ARGB_8888); Native.render(src, all, shown, Mode.RAW.native, false, null) }
        }
        val rot = seen.rot
        fun key(t: String) = Namer.norm(t).filter { it.isLetterOrDigit() }
        val merged = ArrayList<Pair<Float, Line>>(); seen.lines.forEach { merged.add(it.top / seen.img.height.toFloat() to it) }
        fun add(ls: List<Line>, hgt: Int, keep: (Line) -> Boolean) {
            for (l in ls) {
                val kk = key(l.text); if (kk.length < 3 || !keep(l)) continue
                if (merged.any { (_, o) -> val ko = key(o.text); ko.isNotEmpty() && (ko.contains(kk) || kk.contains(ko) && ko.length >= kk.length * .7) }) continue
                merged.add(l.top / hgt.toFloat() to l)
            }
        }
        // الكلام العريض الكبير (عنوان الوثيقة، اسم المحل) التنظيف يفرّغ حروفه الغليظة فما ينقراش:
        // نقروا الصورة كما هي بلا تنظيف، ونزيدوا السطور الناقصة
        var raw = plain(q); if (rot != 0) raw = turn(raw, rot)
        val second = ocr(raw)
        snapDebug?.let { d -> d.mkdirs(); val n = System.currentTimeMillis(); runCatching { write(File(d, "snap_${n}_gray.jpg"), seen.img, 95); write(File(d, "snap_${n}_raw.jpg"), raw, 95) }
            File(d, "snap_${n}.txt").writeText("full2:\n" + lastFull + "\npass1:\n" + seen.lines.joinToString("\n") { "${it.conf.toInt()} [${it.left},${it.top},${it.width}x${it.height}] ${it.text}" } + "\npass2:\n" + second.joinToString("\n") { "${it.conf.toInt()} [${it.left},${it.top},${it.width}x${it.height}] ${it.text}" }) }
        add(second, raw.height) { it.conf >= 50 }
        // أكبر كلام عربي في الصورة (اسم المحل في اللافتة) محرك التلفون ساعات يحسبه رسمة ويتخطاه:
        // نقروا الصورة كتلة وحدة بلا تحليل للصفحة، وناخذوا منها السطور العربية بس (الأرقام فيها تنقلب)
        val third = ocr(raw, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
        add(third, raw.height) { l -> l.conf >= 60 && l.text.count { it in '\u0600'..'\u06FF' } >= 3 }
        snapDebug?.let { d -> File(d, "snap_extra_${System.currentTimeMillis()}.txt").writeText("block:\n" + third.joinToString("\n") { "${it.conf.toInt()} ${it.text}" }) }
        // الأرقام والإيميل بالإنجليزي: القراية العربية تطيّح أرقام من آخر الرقم، فنقروهم بالإنجليزي وحده
        if (latin) add(ocrEn(raw), raw.height) { l -> l.conf >= 60 && (l.text.contains('@') || l.text.contains("www", true) || l.text.count { it.isDigit() } >= 7) && l.text.none { it in '\u0600'..'\u06FF' } }
        raw.recycle(); src.recycle()
        val best = merged.sortedBy { it.first }.map { it.second }
        if (rot != 0) shown = turn(shown, rot)
        write(view, shown, 90); shown.recycle()
        snapLog = best.joinToString(" | ") { "${it.conf.toInt()}:${it.text}" }
        Snap(best.filter { it.conf > 20 }.map { it.text }, view)
    }

    /** صورة فيها ورقة متصوّرة بزاوية: نرجّعوها مستوية ومقصوصة (بلا تنقية)، أو null لو ما فيهاش ورقة واضحة. */
    fun flatten(f: File, long: Int): Bitmap? = runCatching {
        val src = upright(f, maxOf(long, 2600)); val r = Native.detect(src)
        if (r[8] <= .7f) { src.recycle(); return@runCatching null }
        val w = src.width.toFloat(); val h = src.height.toFloat(); val q = r.copyOf(8)
        // الورقة مالية الصورة تقريبا (سكان جاهز): ما نلمسوهاش
        var area = 0f; for (i in 0..3) { val j = (i + 1) % 4; area += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1] }
        if (kotlin.math.abs(area) / 2 > w * h * .93f) { src.recycle(); return@runCatching null }
        val px = Native.tighten(src, q); val s = Native.outSize(px, src.width, src.height, long, false)
        Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888).also { o -> if (!Native.render(src, px, o, Mode.RAW.native, true, null)) { o.recycle(); src.recycle(); return@runCatching null } }.also { src.recycle() }
    }.getOrNull()

    private class Line(val text: String, val conf: Float, val top: Int, val height: Int, val left: Int = 0, val width: Int = 0)
    private var tess: TessBaseAPI? = null

    private var tessEn: TessBaseAPI? = null
    /** قراية بالإنجليزي بس: للأرقام والإيميلات في الكروت. */
    private fun ocrEn(b: Bitmap): List<Line> {
        val api = tessEn ?: TessBaseAPI().also { a -> ocr(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)); check(a.init(File(app.filesDir, "ocr").path, "eng", TessBaseAPI.OEM_LSTM_ONLY)); tessEn = a }
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO; api.setImage(b); api.utF8Text
        val out = ArrayList<Line>(); val it = api.resultIterator
        if (it != null) { val lv = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE; it.begin()
            do { val s = it.getUTF8Text(lv)?.trim(); if (!s.isNullOrEmpty()) { val r = it.getBoundingRect(lv); out.add(Line(s, it.confidence(lv), r.top, r.height(), r.left, r.width())) } } while (it.next(lv))
            it.delete() }
        api.clear(); return out.sortedBy { l -> l.top }
    }

    private fun ocr(b: Bitmap, psm: Int = TessBaseAPI.PageSegMode.PSM_AUTO): List<Line> {
        val api = tess ?: TessBaseAPI().also { a ->
            val dir = File(app.filesDir, "ocr/tessdata").apply { mkdirs() }
            for (l in listOf("ara", "eng")) { val f = File(dir, "$l.traineddata"); if (!f.exists()) { val t = File(dir, "$l.tmp"); app.assets.open("tessdata/$l.traineddata").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) } }
            check(a.init(dir.parentFile!!.path, "ara+eng", TessBaseAPI.OEM_LSTM_ONLY)); tess = a
        }
        api.pageSegMode = psm
        api.setImage(b); val full = api.utF8Text.orEmpty(); lastFull = full
        val out = ArrayList<Line>(); val it = api.resultIterator
        if (it != null) {
            val lv = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE; it.begin()
            do { val s = it.getUTF8Text(lv)?.trim(); if (!s.isNullOrEmpty()) { val r = it.getBoundingRect(lv); out.add(Line(s, it.confidence(lv), r.top, r.height(), r.left, r.width())) } } while (it.next(lv))
            it.delete()
        }
        api.clear(); return withFull(out, full).sortedBy { l -> l.top }
    }
    @Volatile private var lastFull = ""

    /** المرور سطر سطر على المحاكي كان يفوّت أول كتلة (عنوان الوثيقة، اسم المحل)، والنص الكامل فيها:
     *  نزيدوا من النص الكامل أي سطر ناقص، في مكانه بين السطور اللي قبله واللي بعده. */
    private fun withFull(out: List<Line>, full: String): List<Line> {
        fun key(t: String) = Namer.norm(t).filter { it.isLetterOrDigit() }
        val res = ArrayList(out); var lastTop = -1
        for (raw in full.lines()) {
            val t = raw.trim(); val k = key(t); if (k.length < 3) continue
            val hit = out.firstOrNull { o -> val ko = key(o.text); ko == k || ko.contains(k) || k.contains(ko) && ko.length >= k.length * .8 }
            if (hit != null) { lastTop = hit.top; continue }
            res.add(Line(t, 70f, lastTop + 1, 0)); lastTop += 1
        }
        return res
    }

    private suspend fun readText(p: PageItem, rotate: Boolean = true) {
        val d = p.doc; val first = d.pages.firstOrNull() === p
        if (first && d.autoTitle) d.naming = true
        p.readers++; p.reading = true
        try {
            val q = p.quad ?: return; val t = p.token; val rot0 = p.rot
            val (rot, name, text) = withContext(read) {
                val src = upright(p.src, 2600); val px = pixels(q, rot0, src.width, src.height)
                val s = Native.outSize(px, src.width, src.height, 1500, false); var b = Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888)
                Native.render(src, px, b, Mode.GRAY.native, !p.card, mask(p.strokes, rot0, s[0], s[1])); src.recycle()
                var r = 0
                if (rotate && Native.textDir(b) == 1) { b = turn(b, 270); r = 3 }
                fun chars(l: List<Line>) = l.sumOf { it.text.length }
                fun mean(l: List<Line>) = l.sumOf { (it.text.length * it.conf).toDouble() } / maxOf(1, chars(l))
                fun score(l: List<Line>) = l.sumOf { if (it.conf > 55) (it.text.length * it.conf).toDouble() else 0.0 }
                var best = ocr(b); var seenB = b
                if (rotate && (chars(best) < 50 || mean(best) < 76)) {
                    val tb = turn(b, 180); val other = ocr(tb)
                    if (score(other) > score(best) * 1.3 && score(other) > 900) { best = other; seenB = tb; r = (r + 2) % 4 } else if (score(best) < 900) r = 0 // لا نص كافيا للحكم
                }
                val good = best.filter { it.conf > 30 }
                // نص الصفحة (للنسخ والبحث): لو فيها جدول نقروها بلا خطوطه زي «نسخ النص»
                val all = runCatching { readPage(seenB, best) }.getOrElse { good.joinToString("\n") { it.text } }
                Triple(r, Namer.suggestions(good.map { it.text }, good.map { it.height }, SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(d.created))), all)
            }
            if (p.token != t || p !in d.pages) return
            p.upright = true; p.text = text
            // ما نسمّيوش من راسنا: نحطوا اقتراحات، والمستخدم يختار
            if (d.pages.firstOrNull() === p) d.suggestions = name
            if (rot != 0) { p.rot = (rot0 + rot) % 4; p.turns += if (rot == 3) -1 else rot; render(p) } else Store.save(d)
        } catch (e: CancellationException) { throw e
        } catch (e: Throwable) { android.util.Log.e("nasikh", "ocr", e)
        } finally { p.reading = --p.readers > 0; if (first && !p.reading) d.naming = false }
    }

    private fun turn(b: Bitmap, deg: Int): Bitmap = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)

    // ---------- الصور ----------
    private fun upright(f: File, maxLong: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        val long = max(o.outWidth, o.outHeight); check(long > 0) { "صورة غير صالحة" }
        o.inJustDecodeBounds = false; o.inPreferredConfig = Bitmap.Config.ARGB_8888; o.inSampleSize = 1
        while (long / (o.inSampleSize * 2) >= maxLong) o.inSampleSize *= 2
        val b = checkNotNull(BitmapFactory.decodeFile(f.path, o))
        val k = minOf(1f, maxLong.toFloat() / max(b.width, b.height))
        val m = Matrix().apply { if (k < 1f) postScale(k, k) }
        when (ExifInterface(f).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> m.postRotate(180f); 6 -> m.postRotate(90f); 8 -> m.postRotate(270f) }
        if (m.isIdentity) return b
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true); if (r !== b) b.recycle(); return r
    }

    /** أطول ضلع لقناع الكتابة في «الطبقتين»: نفس دقة وضع الأبيض والأسود (حوالي 280 نقطة في البوصة لورقة A4). */
    const val MRC_LONG = 3300

    /** PDF «طبقتين»: الكتابة السودة قناع أبيض وأسود بدقة عالية (G4)، والباقي (أختام، توقيع، ألوان، ظل)
     *  صورة JPG بدقة قريبة من الصفحة العادية. يرجع أبعاد القناع، ولا null لو الصفحة مش ورقة كتابة
     *  (صورة، خلفية ملونة) ولا لو الطبقتين ما طلعوش أخف من الصورة العادية. */
    private fun mrc(hi: Bitmap, p: PageItem): IntArray? {
        val w = hi.width; val h = hi.height; val n = w * h
        val px = IntArray(n); hi.getPixels(px, 0, w, 0, 0, w, h)
        val m = ByteArray(n); var white = 0L; var ink = 0L
        for (i in 0 until n) { val c = px[i]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            val y = (r * 77 + g * 150 + b * 29) shr 8
            if (y >= 225) white++ else if (y < 165 && maxOf(r, g, b) - minOf(r, g, b) < 50) { m[i] = 1; ink++ } }
        if (white < n * 55L / 100 || ink < n / 2000) return null
        // قطعة فيها صورة ولا تظليل (بلا ورق أبيض بين الكتابة): ما نحولوهاش أبيض وأسود، تقعد في الصورة
        val T = 32
        for (ty in 0 until h step T) for (tx in 0 until w step T) {
            val y1 = minOf(h, ty + T); val x1 = minOf(w, tx + T); var wt = 0; var dk = 0; val cnt = (y1 - ty) * (x1 - tx)
            for (y in ty until y1) { var i = y * w + tx; for (x in tx until x1) { val c = px[i]; if (((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8 >= 225) wt++; if (m[i].toInt() == 1) dk++; i++ } }
            if (dk == 0 || wt * 100 >= cnt * 12 || dk * 100 >= cnt * 85) continue
            for (y in ty until y1) java.util.Arrays.fill(m, y * w + tx, y * w + x1, 0.toByte())
        }
        // الخلفية: نمسحوا الكتابة وحوافها (بكسلين) من الصورة، باش الـJPG يبقى خفيف
        val t = ByteArray(n)
        for (y in 0 until h) { val o = y * w; for (x in 0 until w) if (m[o + x].toInt() == 1) { for (k in maxOf(0, x - 2)..minOf(w - 1, x + 2)) t[o + k] = 1 } }
        for (y in 0 until h) { val o = y * w; for (x in 0 until w) if (t[o + x].toInt() == 1) { for (k in maxOf(0, y - 2)..minOf(h - 1, y + 2)) { val j = k * w + x; val c = px[j]
            if (maxOf(c shr 16 and 255, c shr 8 and 255, c and 255) - minOf(c shr 16 and 255, c shr 8 and 255, c and 255) < 50) px[j] = -1 } } }
        val mt = File(p.doc.dir, p.id + ".m.tmp"); check(Native.g4m(m, w, h, mt.path)); check(mt.renameTo(p.mrcMask))
        hi.setPixels(px, 0, w, 0, 0, w, h)
        val bg = Bitmap.createScaledBitmap(hi, maxOf(16, w * 2 / 3), maxOf(16, h * 2 / 3), true); write(p.mrcBg, bg, 64); if (bg !== hi) bg.recycle()
        val plainSize = p.out(false).length()
        if (plainSize > 0 && p.mrcMask.length() + p.mrcBg.length() >= plainSize) { p.mrcMask.delete(); p.mrcBg.delete(); return null }
        return intArrayOf(w, h)
    }

    private fun write(f: File, b: Bitmap, q: Int) {
        val t = File(f.parentFile, f.name + ".part"); t.outputStream().buffered().use { check(b.compress(Bitmap.CompressFormat.JPEG, q, it)) }; check(t.renameTo(f))
    }

    // ---------- الملف النهائي ----------
    private fun fileName(d: Doc) = Namer.clean(d.shownTitle).ifEmpty { "مستند" } + ".pdf"

    suspend fun pdf(d: Doc): File = pdfOf(listOf(d), d.shownTitle)

    /** المستندات لازم تكمّل معالجتها، وما فيهاش صفحة فاشلة. */
    private suspend fun ready(ds: List<Doc>) {
        for (d in ds) {
            snapshotFlow { d.pages.any { !it.done } }.first { !it }
            check(d.pages.isNotEmpty() && d.pages.none { it.failed || !it.out().exists() }) { if (d.pages.any { it.dark }) "توجد صفحة مظلمة، أعد التقاطها" else "توجد صفحة لم تُضبط، أعد التقاطها" }
        }
    }

    /** عنوان ملف فيه كذا مستند: «3 مستندات 22-12-2026». */
    fun groupTitle(ds: List<Doc>) = if (ds.size == 1) ds[0].shownTitle else pagesOf(ds.size) + " " + SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    /** ورقة ممسوحة حوافها بيضاء (هوامشها فيها)؟ الصورة الملونة لا، فتاخذ هامش أبيض حواليها في الـPDF. */
    fun papery(p: PageItem): Boolean = runCatching {
        val b = checkNotNull(BitmapFactory.decodeFile(p.view.path, BitmapFactory.Options().apply { inSampleSize = 4 })); val w = b.width; val h = b.height; val m = maxOf(2, minOf(w, h) / 50); var white = 0; var all = 0
        for (y in 0 until h step 2) for (x in 0 until w step 2) { if (x >= m && x < w - m && y >= m && y < h - m) continue
            val c = b.getPixel(x, y); val lo = minOf(c shr 16 and 255, c shr 8 and 255, c and 255); val hi = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255); all++; if (lo > 205 && hi - lo < 28) white++ }
        b.recycle(); white * 100 >= all * 85
    }.getOrDefault(false)

    /** PDF واحد لمستند أو أكثر. لو أكثر من مستند: كل واحد يبدأ من صفحة جديدة، وعنوانه يطلع في فهرس الملف. */
    suspend fun pdfOf(ds: List<Doc>, title: String = groupTitle(ds)): File {
        ready(ds)
        val ps = ds.flatMap { it.pages.toList() }
        val marks = if (ds.size > 1) ds.runningFold(0) { n, d -> n + d.pages.size }.dropLast(1) else emptyList()
        val names = ds.map { it.shownTitle }
        return withContext(work) {
            val f = File(shareDir(), Namer.clean(title).ifEmpty { "مستند" } + ".pdf")
            // صفحة «طبقتين» لو موجودة (أخف وأوضح)، وإلا الصورة العادية
            // صفحة جواز: صفحة الـPDF بمقاسها الحقيقي (125×88 ملم)، فالدقة المكتوبة حقيقية والطباعة بنفس الحجم
            // غيرها (من 2.7): كل صورة على ورقة A4 بروحها. قبلها كانت الصفحة بقد الصورة بالضبط، والصورتين ورا بعض تتلاصقا في القارئ كأنهن وحدة
            val paths = Array(ps.size) { val p = ps[it]; (if (p.hasMrc) p.mrc.path else p.out().path) + if (p.doc.paper == "passport" && !p.card) "#mm=125x88" else if (p.card || papery(p)) "#a4=1" else "#a4=2" }
            val wh = IntArray(ps.size * 2) { val p = ps[it / 2]; if (p.hasMrc) (if (it % 2 == 0) p.mw else p.mh) else if (it % 2 == 0) p.w else p.h }
            val ok = if (marks.isEmpty()) Native.pdf(paths, wh, f.path, title) else Native.pdfMarked(paths, wh, f.path, title, marks.toIntArray(), names.toTypedArray())
            check(ok) { if (lowSpace()) FULL else "تعذّرت كتابة الملف، أعد المحاولة" }
            f
        }
    }

    /** كل صفحة صورة JPG لحالها، باسم المستند ورقم الصفحة. */
    suspend fun images(ds: List<Doc>): List<File> {
        ready(ds)
        val list = ds.map { d -> d to d.pages.toList() }
        return withContext(work) {
            val dir = shareDir(); val out = ArrayList<File>()
            for ((d, ps) in list) for ((i, p) in ps.withIndex()) {
                val base = Namer.clean(d.shownTitle).ifEmpty { "مستند" } + if (ps.size > 1) " - ${i + 1}" else ""
                var f = File(dir, "$base.jpg"); var k = 2; while (f.exists()) f = File(dir, "$base (${k++}).jpg")
                if (!p.bw) p.out(false).copyTo(f) else {
                    // صفحة أبيض وأسود محفوظة G4: نرسموها من PDF صفحة وحدة
                    val tmp = File(dir, "bw" + System.nanoTime() + ".pdf")
                    check(Native.pdf(arrayOf(p.out(true).path), intArrayOf(p.w, p.h), tmp.path, "")) { if (lowSpace()) FULL else "تعذّر تجهيز الصور، أعد المحاولة" }
                    android.os.ParcelFileDescriptor.open(tmp, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> android.graphics.pdf.PdfRenderer(fd).use { r -> r.openPage(0).use { pg ->
                        val b = Bitmap.createBitmap(p.w, p.h, Bitmap.Config.ARGB_8888); b.eraseColor(android.graphics.Color.WHITE); pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        f.outputStream().buffered().use { o -> check(b.compress(Bitmap.CompressFormat.JPEG, 90, o)) { FULL } }; b.recycle() } } }
                    tmp.delete()
                }
                out.add(f)
            }
            out
        }
    }

    /** الملفات حسب اختيار المستخدم: PDF واحد، ولا صورة لكل صفحة. */
    suspend fun export(ds: List<Doc>, asImages: Boolean): List<File> = if (asImages) images(ds) else listOf(pdfOf(ds))

    /** ملفات PDF: مجلد ناسخ الخاص Documents/ناسخ (من 2.5؛ قبلها كان Download/ناسخ). */
    val FOLDER = Environment.DIRECTORY_DOCUMENTS + "/ناسخ"
    const val FOLDER_SHOWN = "مجلد «ناسخ» داخل مجلد Documents في الذاكرة الداخلية"
    /** الصور: ألبوم «ناسخ» في الاستوديو (من 2.7؛ 2.5 و2.6 كانت تحطها في Documents، وتطبيقات الصور تعرض DCIM وPictures). */
    val ALBUM = Environment.DIRECTORY_PICTURES + "/ناسخ"
    const val ALBUM_SHOWN = "الاستوديو (المعرض)، ألبوم «ناسخ»"
    /** صور «مستنداتي الخاصة»: ما تدخلش للألبوم إلا لو طلبها بنفسه. */
    val PRIVATE = "$FOLDER/خاص"
    const val PRIVATE_SHOWN = "مجلد «ناسخ» ثم «خاص» داخل مجلد Documents في الذاكرة الداخلية"
    private val files get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val pics get() = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** وقت الحفظ داخل الصورة نفسها: الاستوديو يرتب بتاريخ التصوير، وصورة بلا تاريخ تضيع بين القديمات.
     *  الصفحة الأولى أحدث بثانية من الثانية، فتطلع قبلها. البكسلات ما تتلمسش. */
    private fun stamp(fs: List<File>) { val now = System.currentTimeMillis()
        fs.filter { it.name.endsWith(".jpg") }.forEachIndexed { i, f -> runCatching {
            val t = Date(now - i * 1000L); val z = SimpleDateFormat("Z", Locale.US).format(t).let { it.take(3) + ":" + it.drop(3) }; val s = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(t)
            ExifInterface(f).apply { for (k in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED)) setAttribute(k, s); for (k in listOf(ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL)) setAttribute(k, z); saveAttributes() } }.onFailure { android.util.Log.e("nasikh", "exif", it) } } }

    /** يحفظ الملفات (أندرويد 10 فما فوق): الـPDF في مجلد ناسخ، والصور في ألبوم ناسخ. ويتأكد إن كل ملف موجود بحجمه الكامل. */
    suspend fun saveFiles(files: List<File>, album: Boolean = true): List<Saved> = withContext(Dispatchers.IO) {
        check(Build.VERSION.SDK_INT >= 29); val out = mutableListOf<Saved>(); stamp(files)
        for (f in files) {
            val pdf = f.name.endsWith(".pdf"); val mime = if (pdf) "application/pdf" else "image/jpeg"; val shown = !pdf && album
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, if (pdf) FOLDER else if (album) ALBUM else PRIVATE); put(MediaStore.MediaColumns.IS_PENDING, 1) }
            val r = app.contentResolver; val u = checkNotNull(r.insert(if (shown) pics else this@Engine.files, v)) { if (shown) "تعذّر فتح المعرض" else "تعذّر فتح مجلد ناسخ" }
            try { checkNotNull(r.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) } catch (e: Throwable) { r.delete(u, null, null); throw if (lowSpace()) IllegalStateException(FULL) else e }
            // نتأكدوا إن الملف فعلا موجود بحجمه، وناخذوا اسمه الحقيقي (لو فيه ملف بنفس الاسم، أندرويد يزيد «(1)»)
            val (name, len) = nameSize(u) ?: (null to 0L)
            if (name == null || len != f.length()) { r.delete(u, null, null); error("لم يكتمل حفظ الملف، أعد المحاولة") }
            out.add(Saved(name, u, mime, shown))
        }
        out
    }

    private fun nameSize(u: Uri): Pair<String, Long>? = app.contentResolver.query(u, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getLong(1) else null }

    fun asPic(u: Uri): Uri = android.content.ContentUris.withAppendedId(pics, android.content.ContentUris.parseId(u))

    /** ينقل ملف لمكان ثاني بلا نسخ ولا حذف. لو فيه هناك ملف بنفس الاسم ياخذ رقم، والاثنين يقعدوا. */
    private fun move(u0: Uri, to: String): Boolean {
        // مجلدات الصور يفتحها أندرويد لرابط «صورة» بس، مش لرابط «ملف» (نفس الصف ونفس الرقم)
        val u = if (to == ALBUM) asPic(u0) else u0
        val (name, size) = nameSize(u) ?: return false; val dot = name.lastIndexOf('.').let { if (it < 0) name.length else it }
        for (k in 0..50) {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, to); if (k > 0) put(MediaStore.MediaColumns.DISPLAY_NAME, name.take(dot) + " (${k + 1})" + name.drop(dot)) }
            if (runCatching { app.contentResolver.update(u, v, null, null) > 0 }.getOrDefault(false)) return nameSize(u)?.second == size
        }
        return false
    }

    /** ملفات حفظتها النسخ القديمة (وما زالت ملك التطبيق) في مكانها القديم. */
    private fun strays(images: Boolean, vararg dirs: String): List<Uri> {
        val c = MediaStore.MediaColumns.RELATIVE_PATH; val at = dirs.flatMap { listOf("$it/", it) }
        return app.contentResolver.query(files, arrayOf(MediaStore.MediaColumns._ID), "(${at.joinToString(" OR ") { "$c = ?" }}) AND ${MediaStore.MediaColumns.MIME_TYPE} ${if (images) "LIKE" else "NOT LIKE"} 'image/%'", at.toTypedArray(), null)?.use { q -> buildList { while (q.moveToNext()) add(android.content.ContentUris.withAppendedId(files, q.getLong(0))) } } ?: listOf()
    }

    /** ملفات PDF اللي حفظتها نسخ قبل 2.5 في Download/ناسخ. */
    fun oldSaved(): List<Uri> = runCatching { strays(false, Environment.DIRECTORY_DOWNLOADS + "/ناسخ") }.getOrDefault(listOf())

    /** الصور اللي حفظتها النسخ القديمة برا مجلدات الصور، فما تبانش في الاستوديو. null = ما قدرناش نقروا. */
    fun oldPics(): List<Uri>? = if (Build.VERSION.SDK_INT < 29) listOf() else runCatching { strays(true, FOLDER, Environment.DIRECTORY_DOWNLOADS + "/ناسخ") }.getOrNull()

    /** ينقل ملفات PDF القديمة لمجلد ناسخ (نقل بس، ما يمسح شي). يرجع عدد اللي انتقلوا. */
    suspend fun moveOld(): Int = withContext(Dispatchers.IO) { oldSaved().count { move(it, FOLDER) } }

    /** ينقل الصور القديمة لألبوم ناسخ في الاستوديو (نقل بس، ما يمسح شي). */
    suspend fun movePics(us: List<Uri>? = null): Int = withContext(Dispatchers.IO) { (us ?: oldPics() ?: listOf()).count { move(it, ALBUM) } }

    /** يحفظ الملفات في مجلد اختاره المستخدم. يرجع اسم المجلد. */
    suspend fun saveFilesTo(tree: Uri, files: List<File>): String = withContext(Dispatchers.IO) {
        val r = app.contentResolver; val id = android.provider.DocumentsContract.getTreeDocumentId(tree); val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id); stamp(files)
        for (f in files) {
            val mime = if (f.name.endsWith(".pdf")) "application/pdf" else "image/jpeg"
            val u = checkNotNull(android.provider.DocumentsContract.createDocument(r, parent, mime, f.name)) { "تعذّرت الكتابة في هذا المجلد" }
            checkNotNull(r.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } }
        }
        runCatching { r.query(parent, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull().orEmpty()
    }

    /** نية إرسال الملفات: ملف واحد SEND، وأكثر SEND_MULTIPLE، والموضوع اسم المستند. */
    fun sendIntent(files: List<File>, subject: String): Intent {
        val uris = files.map { FileProvider.getUriForFile(app, "ly.emad.nasikh.files", it) }
        val mime = if (files.all { it.name.endsWith(".pdf") }) "application/pdf" else "image/jpeg"
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.setType(mime).putExtra(Intent.EXTRA_SUBJECT, subject).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(subject, uris[0]).also { c -> uris.drop(1).forEach { c.addItem(android.content.ClipData.Item(it)) } }
        return i
    }

    /** مجلد جديد لكل ملف: المشاركة السابقة (واتساب مثلا) تقعد تلقى ملفها، ونمسحوا اللي فات عليه ساعة. */
    fun shareDir(): File {
        val root = File(app.cacheDir, "share"); val now = System.currentTimeMillis()
        root.listFiles().orEmpty().forEach { if (now - it.lastModified() > 3600_000) it.deleteRecursively() }
        return File(root, now.toString(36) + System.nanoTime().toString(36).takeLast(4)).apply { mkdirs() }
    }

    suspend fun shareIntent(d: Doc): Intent {
        val u = FileProvider.getUriForFile(app, "ly.emad.nasikh.files", pdf(d))
        val s = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, d.shownTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        s.clipData = android.content.ClipData.newRawUri(d.shownTitle, u)
        return Intent.createChooser(s, d.shownTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    const val OUTLOOK = "com.microsoft.office.outlook"
    fun hasOutlook() = runCatching { app.packageManager.getPackageInfo(OUTLOOK, 0); true }.getOrDefault(false)

    /** رسالة جديدة في أوتلوك: الملف مرفق والموضوع اسم المستند. */
    suspend fun outlookIntent(d: Doc): Intent {
        val u = FileProvider.getUriForFile(app, "ly.emad.nasikh.files", pdf(d))
        return Intent(Intent.ACTION_SEND).setPackage(OUTLOOK).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, d.shownTitle)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = android.content.ClipData.newRawUri(d.shownTitle, u) }
    }

    /** أندرويد 10 فما فوق: مباشرة إلى مجلد التنزيلات. */
    suspend fun download(d: Doc) {
        val f = pdf(d)
        withContext(Dispatchers.IO) {
            check(Build.VERSION.SDK_INT >= 29)
            val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, "application/pdf"); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ناسخ"); put(MediaStore.Downloads.IS_PENDING, 1) }
            val r = app.contentResolver; val u = checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)) { "تعذّر فتح مجلد التنزيلات" }
            try { checkNotNull(r.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) } catch (e: Throwable) { r.delete(u, null, null); throw e }
        }
    }

    suspend fun copyTo(d: Doc, u: Uri) { val f = pdf(d); withContext(Dispatchers.IO) { checkNotNull(app.contentResolver.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } } } }

    suspend fun importAll(d: Doc, uris: List<Uri>, plain: Boolean = false): Int {
        var bad = 0
        for (u in uris) {
            val f = File(d.dir, "in" + System.nanoTime())
            val ok = withContext(Dispatchers.IO) { runCatching { checkNotNull(app.contentResolver.openInputStream(u)).use { i -> f.outputStream().use { i.copyTo(it) } } }.isSuccess }
            // الملف لازم يكون صورة تنفتح فعلا، وإلا ما نضيفوهش صفحة خربانة
            val img = ok && withContext(Dispatchers.IO) { BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(f.path, it) }.let { it.outWidth > 0 && it.outHeight > 0 } }
            if (img) add(d, f, null, plain) else { f.delete(); bad++ }
        }
        return bad
    }
}
