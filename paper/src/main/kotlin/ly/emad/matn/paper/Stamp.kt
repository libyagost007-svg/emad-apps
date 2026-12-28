package ly.emad.matn.paper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** كلام العلامة المائية: «نسخة لغرض …» ثم التاريخ. */
object StampWords {
    const val MOST = 60; private const val LINE = 34
    /** ما يُقبل أثناء الكتابة: سطر واحد بلا رموز خفية تقلب اتجاه الكلام، وحتى 60 حرفًا. */
    fun typed(s: String, most: Int = MOST): String { val t = s.map { if (it == '\n' || it == '\t' || it == '\r') ' ' else it }.filter { it >= ' ' && it !in '\u200B'..'\u200F' && it !in '\u202A'..'\u202E' && it !in '\u2060'..'\u2069' && it != '\uFEFF' }.joinToString(""); if (t.length <= most) return t; val c = t.take(most); return if (c.last().isHighSurrogate()) c.dropLast(1) else c }
    /** [head] مثل «نسخة لغرض %s». الكلام الطويل سطران، والتاريخ سطر وحده. فارغة إذا لم يُكتب غرض. */
    fun lines(head: String, purpose: String, date: String): List<String> {
        val p = purpose.trim().replace(Regex("\\s+"), " "); if (p.isEmpty()) return emptyList(); val t = head.replace("%s", p)
        val cut = if (t.length <= LINE) -1 else t.indices.filter { t[it] == ' ' }.minByOrNull { abs(it - t.length / 2) } ?: -1
        return (if (cut < 0) listOf(t) else listOf(t.take(cut), t.drop(cut + 1))) + listOfNotNull(date.trim().ifEmpty { null })
    }
}

/**
 * علامة مائية فوق صورة كما هي. لا تقرأ ما في الصورة ولا تغيّره: تُكتب فوقها كلمات شفافة مائلة، مكررة عليها كلها.
 * النتيجة صورة واحدة، فلا توجد طبقة تُرفع، ولا يوجد في التطبيق ما يزيلها.
 */
object Stamp {
    enum class Level(val alpha: Int) { LIGHT(74), MEDIUM(104), STRONG(150) }
    private val INK = Color.rgb(38, 42, 110); private val PALE = Color.rgb(214, 218, 255); private const val TILT = -24f
    /** ارتفاع الحرف من أقصر ضلع. صغير حتى يمر أكثر من سطر فوق بطاقة لا تملأ الصورة. */
    const val SIZE = 1f / 25; private const val ROW = 4.1f

    /** يكتب على [b] نفسها، فلا تُحمل الصورة الكبيرة مرتين. */
    fun on(b: Bitmap, lines: List<String>, level: Level, bold: Typeface): Bitmap {
        if (lines.isEmpty()) return b
        val w = b.width.toFloat(); val h = b.height.toFloat(); val size = maxOf(7f, minOf(w, h) * SIZE); val light = Light(b)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = bold; textSize = size; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND; textLocale = java.util.Locale.ENGLISH }
        // سطر الغرض الطويل يصغر حتى لا يخرج أوله وآخره معًا من صورة ضيقة
        val wide = lines.maxOf(paint::measureText); if (wide > minOf(w, h) * .82f) paint.textSize = maxOf(size * .72f, size * minOf(w, h) * .82f / wide)
        val s = paint.textSize; val step = lines.maxOf(paint::measureText) + s * 1.9f; val row = s * (ROW + (lines.size - 2).coerceAtLeast(0) * 1.15f); val a = Math.toRadians(TILT.toDouble()); val ca = cos(a).toFloat(); val sa = sin(a).toFloat(); val far = hypot(w, h) / 2
        val c = Canvas(b); c.translate(w / 2, h / 2); c.rotate(TILT); val rows = (far / row).toInt() + 1; val cols = (far / step).toInt() + 2
        for (r in -rows..rows) for (k in -cols..cols) {
            val x = k * step + if (r and 1 == 0) 0f else step / 2; val y = r * row; val px = w / 2 + x * ca - y * sa; val py = h / 2 + x * sa + y * ca
            if (px < -step || py < -step || px > w + step || py > h + step) continue
            lines.forEachIndexed { i, t -> val ly = y + i * s * 1.15f; val dark = light.dark(w / 2 + x * ca - ly * sa, h / 2 + x * sa + ly * ca, paint.measureText(t) / 2, ca, sa)
                // حد رفيع باللون المقابل: تبقى الكلمة مقروءة إذا مرّت من فاتح إلى داكن
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s * .1f; paint.color = if (dark) INK else Color.WHITE; paint.alpha = level.alpha * 2 / 5; c.drawText(t, x, ly, paint)
                paint.style = Paint.Style.FILL; paint.color = if (dark) PALE else INK; paint.alpha = level.alpha; c.drawText(t, x, ly, paint) }
        }
        return b
    }
    /** إضاءة الصورة مصغّرة، لاختيار لون الكلام في كل مكان. */
    private class Light(b: Bitmap) {
        private val n = 48; private val w = b.width; private val h = b.height; private val p = IntArray(n * n).also { val s = Bitmap.createScaledBitmap(b, n, n, true); s.getPixels(it, 0, n, 0, 0, n, n); if (s !== b) s.recycle() }
        private fun at(x: Float, y: Float): Float { val i = (x / w * n).toInt(); val j = (y / h * n).toInt(); if (i !in 0 until n || j !in 0 until n) return -1f; val c = p[j * n + i]; return (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) / 65280f }
        fun dark(x: Float, y: Float, half: Float, ca: Float, sa: Float): Boolean { var sum = 0f; var k = 0; for (i in -4..4) { val v = at(x + half * i / 4 * ca, y + half * i / 4 * sa); if (v >= 0) { sum += v; k++ } }; return k > 0 && sum / k < .42f }
    }

    /** ربع دورة أو أكثر. الصورة نفسها، بلا قص. */
    fun turned(b: Bitmap, turn: Int): Bitmap = if (turn % 4 == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * (turn % 4)) }, false).also { if (it !== b) b.recycle() }
}

/**
 * الصور التي تنتظر علامتها. في مساحة مؤقتة خاصة بالتطبيق، وتُمسح عند الخروج من الشاشة وعند فتح التطبيق من جديد.
 * تُكتب من النقاط وحدها، فلا ينتقل مكان التصوير ولا وقته ولا اسم الهاتف.
 */
class StampDesk(private val context: Context, private val store: PaperStore) {
    private val root = File(context.cacheDir, "stamp"); private val dir = File(root, java.util.UUID.randomUUID().toString().take(8))
    private fun file(n: Int) = File(dir, "$n.jpg")
    private fun put(n: Int, b: Bitmap) { dir.mkdirs(); val t = File(dir, "$n.tmp"); try { t.outputStream().use { if (!PaperEngine.argb(b).compress(Bitmap.CompressFormat.JPEG, 97, it)) throw IOException("jpeg"); it.flush(); it.fd.sync() }; if (!t.renameTo(file(n))) throw IOException("rename") } finally { t.delete() } }
    /** صورة أو ملف PDF. يعيد أرقام ما أُضيف، ولا يتجاوز [room]. */
    fun add(uri: Uri, from: Int, room: Int): List<Int> {
        val head = try { (context.contentResolver.openInputStream(uri) ?: throw NotAPicture("gone")).use { i -> ByteArray(4).also { if (i.read(it) <= 0) throw NotAPicture("empty") } } } catch (e: SecurityException) { throw NotAPicture("denied") }
        if (!head.contentEquals("%PDF".toByteArray())) { val b = store.decode(ImageDecoder.createSource(context.contentResolver, uri)); put(from, b); b.recycle(); return listOf(from) }
        val made = ArrayList<Int>(); dir.mkdirs(); val copy = File(dir, "in.pdf")
        try { context.contentResolver.openInputStream(uri)!!.use { i -> copy.outputStream().use { i.copyTo(it) } }
            val r = try { PdfRenderer(ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)) } catch (_: SecurityException) { throw LockedPdf() } catch (_: IOException) { throw NotAPicture("pdf") }
            r.use { for (k in 0 until minOf(it.pageCount, room)) it.openPage(k).use { p -> val z = 2600f / maxOf(p.width, p.height); val b = Bitmap.createBitmap(maxOf(1, (p.width * z).toInt()), maxOf(1, (p.height * z).toInt()), Bitmap.Config.ARGB_8888); b.eraseColor(-1); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT); put(from + k, b); b.recycle(); made += from + k } }
        } catch (e: Throwable) { made.forEach(::drop); throw e } finally { copy.delete() }
        return made
    }
    /** الصورة الأصلية لصفحة من ورقة محفوظة، كما وصلت أول مرة. */
    fun add(paper: Long, page: Int, from: Int): Int { val b = store.source(paper, page); put(from, b); b.recycle(); return from }
    /** نسخة يُكتب عليها. [longest] للعرض على الشاشة، وصفر للحجم الكامل. */
    fun open(n: Int, longest: Int = 0): Bitmap {
        val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inMutable = true }
        if (longest > 0) { o.inJustDecodeBounds = true; BitmapFactory.decodeFile(file(n).path, o); o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= longest) o.inSampleSize *= 2 }
        return BitmapFactory.decodeFile(file(n).path, o) ?: throw NotAPicture("missing")
    }
    fun drop(n: Int) { file(n).delete() }
    fun close() { dir.deleteRecursively() }
    companion object { const val MOST = 10
        /** عند فتح التطبيق: ما بقي من مرة أغلقه فيها الهاتف، ونسخ شُوركت قبل ساعة أو أكثر. */
        fun sweep(c: Context) { File(c.cacheDir, "stamp").deleteRecursively(); val old = System.currentTimeMillis() - 3_600_000; File(c.cacheDir, "share").listFiles()?.forEach { if (it.lastModified() < old) it.delete() } } }
}
