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
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

object Engine {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val work = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val read = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private lateinit var app: Context

    fun init(c: Context) { app = c.applicationContext }

    /** يكمل أي صفحة قُطعت معالجتها عند إغلاق التطبيق. */
    fun resume() { Store.docs.forEach { d -> d.pages.filter { it.raw.exists() || !it.out().exists() }.forEach { p -> scope.launch { full(p) } } } }

    fun add(d: Doc, photo: File, replace: PageItem?): PageItem {
        val p = replace ?: PageItem(d)
        if (!photo.renameTo(p.raw)) { photo.copyTo(p.raw, true); photo.delete() }
        p.quad = null; p.rot = 0; p.upright = false; p.failed = false; p.dark = false
        if (replace == null) d.pages.add(p)
        Store.keep(d); Store.save(d)
        scope.launch { full(p) }
        return p
    }

    private suspend fun full(p: PageItem) { render(p); if (!p.upright && !p.failed) readText(p) }

    suspend fun render(p: PageItem) {
        val t = ++p.token; p.busy = true; p.failed = false; p.dark = false
        val d = p.doc; val mode = d.mode
        try {
            var q = p.quad; val rot = p.rot
            val size = withContext(work) {
                if (p.token != t) return@withContext null
                if (p.raw.exists()) {
                    val b = upright(p.raw, 3700)
                    write(p.src, b, 88); b.recycle(); p.raw.delete()
                }
                val src = upright(p.src, 3700)
                if (brightness(src) < 26) { src.recycle(); throw Dark() }
                if (q == null) {
                    val r = Native.detect(src)
                    q = if (r[8] > 0f) FloatArray(8) { r[it] / if (it % 2 == 0) src.width else src.height } else floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
                }
                val px = pixels(q!!, rot, src.width, src.height)
                val s = Native.outSize(px, src.width, src.height, mode.long, mode == Mode.BW)
                val dst = Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888)
                check(Native.render(src, px, dst, mode.native)); src.recycle()
                val bw = mode == Mode.BW
                if (bw) { val tmp = File(d.dir, p.id + ".tmp"); check(Native.g4(dst, tmp.path)); check(tmp.renameTo(p.out(true))) } else write(p.out(false), dst, 64)
                val k = 1500f / max(s[0], s[1])
                val v = if (k < 1f) halfThen(dst, (s[0] * k).roundToInt(), (s[1] * k).roundToInt()) else dst
                write(p.view, v, 84); if (v !== dst) v.recycle(); dst.recycle()
                p.out(!bw).delete()
                intArrayOf(s[0], s[1], if (bw) 1 else 0)
            }
            if (size != null && p.token == t) {
                if (p.quad == null) p.quad = q
                p.w = size[0]; p.h = size[1]; p.bw = size[2] == 1; p.ver++; Store.save(d)
            }
        } catch (e: CancellationException) { throw e
        } catch (e: Dark) { if (p.token == t) { p.failed = true; p.dark = true; Nav.say("الصورة مظلمة. شغّل الكشاف وعاود التقاطها", true) }
        } catch (e: Throwable) { android.util.Log.e("nasikh", "render", e); if (p.token == t) p.failed = true
        } finally { if (p.token == t) p.busy = false }
    }

    class Dark : Exception()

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

    fun setMode(d: Doc, m: Mode) { if (d.mode == m) return; d.mode = m; Store.save(d); d.pages.forEach { p -> scope.launch { render(p) } } }

    fun rotate(p: PageItem) { p.rot = (p.rot + 1) % 4; p.upright = true; scope.launch { render(p) } }

    fun recrop(p: PageItem, q: FloatArray) { p.quad = q; scope.launch { render(p) } }

    // ---------- قراءة النص: عدل الاتجاه واقتراح الاسم ----------
    private class Line(val text: String, val conf: Float, val top: Int, val height: Int)
    private var tess: TessBaseAPI? = null

    private fun ocr(b: Bitmap): List<Line> {
        val api = tess ?: TessBaseAPI().also { a ->
            val dir = File(app.filesDir, "ocr/tessdata").apply { mkdirs() }
            for (l in listOf("ara", "eng")) { val f = File(dir, "$l.traineddata"); if (!f.exists()) { val t = File(dir, "$l.tmp"); app.assets.open("tessdata/$l.traineddata").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) } }
            check(a.init(dir.parentFile!!.path, "ara+eng", TessBaseAPI.OEM_LSTM_ONLY)); tess = a
        }
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        api.setImage(b); api.utF8Text
        val out = ArrayList<Line>(); val it = api.resultIterator
        if (it != null) {
            val lv = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE; it.begin()
            do { val s = it.getUTF8Text(lv)?.trim(); if (!s.isNullOrEmpty()) { val r = it.getBoundingRect(lv); out.add(Line(s, it.confidence(lv), r.top, r.height())) } } while (it.next(lv))
            it.delete()
        }
        api.clear(); return out.sortedBy { l -> l.top }
    }

    private suspend fun readText(p: PageItem) {
        val d = p.doc; val first = d.pages.firstOrNull() === p
        if (first && d.autoTitle) d.naming = true
        p.reading = true
        try {
            val q = p.quad ?: return; val t = p.token; val rot0 = p.rot
            val (rot, name) = withContext(read) {
                val src = upright(p.src, 2600); val px = pixels(q, rot0, src.width, src.height)
                val s = Native.outSize(px, src.width, src.height, 1500, false); var b = Bitmap.createBitmap(s[0], s[1], Bitmap.Config.ARGB_8888)
                Native.render(src, px, b, Mode.GRAY.native); src.recycle()
                var r = 0
                if (Native.textDir(b) == 1) { b = turn(b, 270); r = 3 }
                // الصفحة الأولى تُقرأ كاملة لأجل الاسم، وغيرها يكفي وسطها لمعرفة الاتجاه
                if (!first && b.height > 700) b = Bitmap.createBitmap(b, 0, b.height / 4, b.width, b.height / 2)
                fun chars(l: List<Line>) = l.sumOf { it.text.length }
                fun mean(l: List<Line>) = l.sumOf { (it.text.length * it.conf).toDouble() } / maxOf(1, chars(l))
                fun score(l: List<Line>) = l.sumOf { if (it.conf > 55) (it.text.length * it.conf).toDouble() else 0.0 }
                var best = ocr(b)
                if (chars(best) < 50 || mean(best) < 76) {
                    val other = ocr(turn(b, 180))
                    if (score(other) > score(best) * 1.3 && score(other) > 900) { best = other; r = (r + 2) % 4 } else if (score(best) < 900) r = 0 // لا نص كافيا للحكم
                }
                Pair(r, Namer.suggest(best.filter { it.conf > 30 }.map { it.text }, best.filter { it.conf > 30 }.map { it.height }))
            }
            if (p.token != t || p !in d.pages) return
            p.upright = true
            if (d.autoTitle && d.pages.firstOrNull() === p && name != null) d.title = name
            if (rot != 0) { p.rot = (rot0 + rot) % 4; render(p) } else Store.save(d)
        } catch (e: CancellationException) { throw e
        } catch (e: Throwable) { android.util.Log.e("nasikh", "ocr", e)
        } finally { p.reading = false; if (first) d.naming = false }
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

    private fun write(f: File, b: Bitmap, q: Int) {
        val t = File(f.parentFile, f.name + ".part"); t.outputStream().buffered().use { check(b.compress(Bitmap.CompressFormat.JPEG, q, it)) }; check(t.renameTo(f))
    }

    // ---------- الملف النهائي ----------
    private fun fileName(d: Doc) = Namer.clean(d.shownTitle).ifEmpty { "مستند" } + ".pdf"

    suspend fun pdf(d: Doc): File {
        snapshotFlow { d.pages.any { !it.done } }.first { !it }
        check(d.pages.isNotEmpty() && d.pages.none { it.failed || !it.out().exists() }) { if (d.pages.any { it.dark }) "فيه صفحة مظلمة، عاود التقاطها" else "فيه صفحة ما انضبطتش، عاود التقاطها" }
        val ps = d.pages.toList(); val title = d.shownTitle
        return withContext(work) {
            val dir = File(app.cacheDir, "share"); dir.deleteRecursively(); dir.mkdirs(); val f = File(dir, fileName(d))
            check(Native.pdf(Array(ps.size) { ps[it].out().path }, IntArray(ps.size * 2) { val p = ps[it / 2]; if (it % 2 == 0) p.w else p.h }, f.path, title)) { "المساحة غير كافية لكتابة الملف" }
            f
        }
    }

    suspend fun shareIntent(d: Doc): Intent {
        val u = FileProvider.getUriForFile(app, "ly.emad.nasikh.files", pdf(d))
        val s = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, d.shownTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        s.clipData = android.content.ClipData.newRawUri(d.shownTitle, u)
        return Intent.createChooser(s, d.shownTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** أندرويد 10 فما فوق: مباشرة إلى مجلد التنزيلات. */
    suspend fun download(d: Doc) {
        val f = pdf(d)
        withContext(Dispatchers.IO) {
            check(Build.VERSION.SDK_INT >= 29)
            val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, "application/pdf"); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ناسخ"); put(MediaStore.Downloads.IS_PENDING, 1) }
            val r = app.contentResolver; val u = checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)) { "ما قدرناش نفتح مجلد التنزيلات" }
            try { checkNotNull(r.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) } catch (e: Throwable) { r.delete(u, null, null); throw e }
        }
    }

    suspend fun copyTo(d: Doc, u: Uri) { val f = pdf(d); withContext(Dispatchers.IO) { checkNotNull(app.contentResolver.openOutputStream(u)).use { o -> f.inputStream().use { it.copyTo(o) } } } }

    suspend fun importAll(d: Doc, uris: List<Uri>): Int {
        var bad = 0
        for (u in uris) {
            val f = File(d.dir, "in" + System.nanoTime())
            val ok = withContext(Dispatchers.IO) { runCatching { checkNotNull(app.contentResolver.openInputStream(u)).use { i -> f.outputStream().use { i.copyTo(it) } } }.isSuccess }
            if (ok) add(d, f, null) else bad++
        }
        return bad
    }
}
