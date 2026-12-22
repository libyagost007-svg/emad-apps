package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.max

/** خط من الخطوط اللي معانا، وأقرب خط معروف في Word يشبهه (باش ملف Word يطلع قريب). */
class Face(val key: String, val label: String, val file: String, val bold: Boolean, val arabic: Boolean, val word: String) {
    lateinit var tf: Typeface
}

/** نص مرسوم في قناع: inkRect حدود الحبر، وbaseline خط الكتابة داخل القناع. */
class Drawn(val mask: Mask, val inkRect: RectF, val baseline: Float)

object Fonts {
    val all = listOf(
        Face("naskh", "نسخ", "naskh.ttf", false, true, "Simplified Arabic"),
        Face("naskh_b", "نسخ عريض", "naskh_b.ttf", true, true, "Simplified Arabic"),
        Face("amiri", "أميري (تقليدي)", "amiri.ttf", false, true, "Traditional Arabic"),
        Face("sans", "عادي", "sans.ttf", false, true, "Arial"),
        Face("sans_b", "عادي عريض", "sans_b.ttf", true, true, "Arial"),
        Face("tajawal", "حديث", "tajawal.ttf", false, true, "Tajawal"),
        Face("tajawal_b", "حديث عريض", "tajawal_b.ttf", true, true, "Tajawal"),
        Face("kufi", "كوفي", "kufi.ttf", false, true, "Noto Kufi Arabic"),
        Face("kufi_b", "كوفي عريض", "kufi_b.ttf", true, true, "Noto Kufi Arabic"),
        Face("latin", "لاتيني", "latin.ttf", false, false, "Arial"),
        Face("latin_b", "لاتيني عريض", "latin_b.ttf", true, false, "Arial"),
        Face("serif", "لاتيني رسمي", "serif.ttf", false, false, "Times New Roman"),
        Face("serif_b", "لاتيني رسمي عريض", "serif_b.ttf", true, false, "Times New Roman"),
    )
    private var ready = false

    @Synchronized fun init(c: Context) {
        if (ready) return
        for (f in all) f.tf = Typeface.createFromAsset(c.assets, "fonts/${f.file}")
        ready = true
    }

    fun get(key: String) = all.firstOrNull { it.key == key } ?: all[0]

    /** الخطوط اللي تنفع لنص معيّن: العربي ياخذ خطوط عربية، والأرقام واللاتيني ياخذوا الكل. */
    fun candidates(text: String) = if (hasArabic(text)) all.filter { it.arabic } else all

    fun paint(f: Face, size: Float, color: Int = 0xFF000000.toInt()) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = f.tf; textSize = size; this.color = color
    }

    /** يرسم سطر نص (عربي ولا مخلوط) في قناع، مع اتجاه الكتابة الصحيح. */
    fun draw(text: String, f: Face, size: Float, rtl: Boolean): Drawn {
        val p = paint(f, size)
        val width = max(1, ceil(Layout.getDesiredWidth(text, p)).toInt() + 2)
        val dir = if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width).setTextDirection(dir).setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).setMaxLines(1).build()
        val pad = ceil(size * .6f).toInt()
        val w = width + pad * 2; val h = ceil(size * 2.4f).toInt() + pad
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val c = Canvas(b); val base = pad + size * 1.3f
        c.translate(pad.toFloat(), base - layout.getLineBaseline(0)); layout.draw(c)
        val bytes = java.nio.ByteBuffer.allocate(b.byteCount); b.copyPixelsToBuffer(bytes); b.recycle()
        val arr = bytes.array(); val rowBytes = arr.size / h
        val a = FloatArray(w * h); for (y in 0 until h) for (x in 0 until w) a[y * w + x] = (arr[y * rowBytes + x].toInt() and 255) / 255f
        val m = Mask(w, h, a)
        return Drawn(m, m.ink(.3f) ?: RectF(pad.toFloat(), base - size * .7f, pad + 1f, base), base)
    }
}
