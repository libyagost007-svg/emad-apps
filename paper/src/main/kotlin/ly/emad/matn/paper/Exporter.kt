package ly.emad.matn.paper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.IOException

/**
 * كل صفحة تخرج من التطبيق تمر من هنا. إن تغيّر فيها شيء كُتبت عليها «نسخة معدّلة» في الفراغات، وتحت كل تغيير خط، وأسفلها شريط.
 * لا يوجد إعداد ولا معامل ولا قيمة محفوظة تلغي ذلك.
 */
object Exporter {
    const val TEXT = "نسخة معدّلة"; const val BAND = "نسخة معدّلة · ليست النسخة الأصلية"
    private val RED = Color.rgb(196, 30, 44); private val PALE = Color.rgb(255, 176, 170)
    fun page(store: PaperStore, id: Long, p: PageState, flat: Bitmap, engine: PaperEngine, bold: Typeface): Bitmap {
        val b = store.whole(id, p, flat); val boxes = p.patches.values.flatMap { l -> l.done.map { it.box } }; if (boxes.isEmpty()) return b
        val w = b.width; val h = b.height; val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = h * .0112f; textLocale = java.util.Locale.ENGLISH }; val r = Rect(); paint.getTextBounds(TEXT, 0, TEXT.length, r)
        val plan = engine.marks(b, boxes, r.width(), r.height()); val band = (h * .042f).toInt(); val o = Bitmap.createBitmap(w, h + band, Bitmap.Config.ARGB_8888); val c = Canvas(o); c.drawColor(RED); c.drawBitmap(b, 0f, 0f, null); b.recycle()
        for (s in plan.spots) { paint.color = if (s.dark) PALE else RED; paint.alpha = if (s.near) (if (s.dark) 245 else 175) else if (s.dark) 205 else 135; c.drawText(TEXT, (s.x - r.left).toFloat(), (s.y - r.top).toFloat(), paint) }
        paint.style = Paint.Style.FILL; val thick = maxOf(2f, h / 1300f)
        boxes.forEachIndexed { i, q -> paint.color = if (plan.underDark.getOrElse(i) { false }) PALE else RED; paint.alpha = 215; val y = q[3] + h * .0035f; c.drawRect(RectF(q[0].toFloat(), y, q[2].toFloat(), y + thick), paint) }
        paint.color = Color.WHITE; paint.textSize = band * .46f; paint.textAlign = Paint.Align.CENTER; val f = paint.fontMetrics; c.drawText(BAND, w / 2f, h + band / 2f - (f.ascent + f.descent) / 2, paint); return o
    }
    fun jpeg(b: Bitmap, to: File) { to.outputStream().use { if (!b.compress(Bitmap.CompressFormat.JPEG, 93, it)) throw IOException("jpeg") } }
    /** ملف PDF صفحاته صور، يُكتب صفحة صفحة فلا يبقى في الذاكرة إلا صفحة واحدة. */
    class Pdf(to: File) : AutoCloseable {
        private val o = java.io.BufferedOutputStream(to.outputStream()); private var at = 0L; private val where = java.util.TreeMap<Int, Long>(); private val pages = ArrayList<Int>()
        private fun put(b: ByteArray) { o.write(b); at += b.size }; private fun put(s: String) = put(s.toByteArray(Charsets.ISO_8859_1)); private fun obj(n: Int, body: () -> Unit) { where[n] = at; put("$n 0 obj\n"); body(); put("\nendobj\n") }
        init { put("%PDF-1.4\n"); put(byteArrayOf(37, -30, -29, -49, -45, 10)) }
        fun add(b: Bitmap) { val j = java.io.ByteArrayOutputStream().also { if (!b.compress(Bitmap.CompressFormat.JPEG, 90, it)) throw IOException("jpeg") }.toByteArray(); val across = b.width > b.height; val w = if (across) 842f else 595f; val h = w * b.height / b.width; val n = 3 + pages.size * 3; pages += n; val c = String.format(java.util.Locale.US, "q %.2f 0 0 %.2f 0 0 cm /I Do Q", w, h)
            obj(n) { put(String.format(java.util.Locale.US, "<</Type/Page/Parent 2 0 R/MediaBox[0 0 %.2f %.2f]/Contents ${n + 1} 0 R/Resources<</XObject<</I ${n + 2} 0 R>>>>>>", w, h)) }; obj(n + 1) { put("<</Length ${c.length}>>stream\n$c\nendstream") }
            obj(n + 2) { put("<</Type/XObject/Subtype/Image/Width ${b.width}/Height ${b.height}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${j.size}>>stream\n"); put(j); put("\nendstream") } }
        fun finish() { obj(1) { put("<</Type/Catalog/Pages 2 0 R>>") }; obj(2) { put("<</Type/Pages/Count ${pages.size}/Kids[${pages.joinToString(" ") { "$it 0 R" }}]>>") }; val x = at; put("xref\n0 ${where.size + 1}\n0000000000 65535 f \n"); for ((_, p) in where) put(String.format(java.util.Locale.US, "%010d 00000 n \n", p)); put("trailer<</Size ${where.size + 1}/Root 1 0 R>>\nstartxref\n$x\n%%EOF\n"); o.flush() }
        override fun close() = o.close()
    }
}
