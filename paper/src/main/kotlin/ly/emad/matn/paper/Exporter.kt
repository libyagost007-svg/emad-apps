package ly.emad.matn.paper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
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
    /** ملف PDF، كل صفحة بعرض ورقة A4 وبنسبة الصورة. */
    class Pdf(private val to: File) : AutoCloseable { private val d = PdfDocument(); private var n = 0
        fun add(b: Bitmap) { val across = b.width > b.height; val w = if (across) 842 else 595; val h = maxOf(1, w * b.height / b.width); val p = d.startPage(PdfDocument.PageInfo.Builder(w, h, ++n).create()); p.canvas.drawBitmap(b, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)); d.finishPage(p) }
        fun write() { to.outputStream().use { d.writeTo(it) } }
        override fun close() = d.close() }
}
