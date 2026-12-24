package ly.emad.khana

import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.function.PDFunction
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColorSpace
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import kotlin.math.pow

/** فضاء ألوان PDF. مكتبة PDFBox على أندرويد تعرف RGB والرمادي بس، والباقي (CMYK، ICC، Separation…) تحسبه RGB فيطلع اللون غلط. */
sealed class PdfColor(val n: Int) {
    /** القيم زي ما هي مكتوبة في الملف ← 0xRRGGBB. */
    abstract fun rgb(v: FloatArray): Int
    open fun range(i: Int): Pair<Float, Float> = 0f to 1f
    open val first: FloatArray get() = FloatArray(n)

    object Gray : PdfColor(1) { override fun rgb(v: FloatArray): Int = b(v.getOrElse(0) { 0f }) * 0x010101 }
    object Rgb : PdfColor(3) { override fun rgb(v: FloatArray): Int = pack(v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f }, v.getOrElse(2) { 0f }) }
    object Cmyk : PdfColor(4) {
        override val first get() = floatArrayOf(0f, 0f, 0f, 1f)
        override fun rgb(v: FloatArray): Int {
            val c = v.getOrElse(0) { 0f }.coerceIn(0f, 1f); val m = v.getOrElse(1) { 0f }.coerceIn(0f, 1f); val y = v.getOrElse(2) { 0f }.coerceIn(0f, 1f); val k = v.getOrElse(3) { 0f }.coerceIn(0f, 1f)
            if (c + m + y < .01f) return Gray.rgb(floatArrayOf(1 - k)) // أسود الكلام يقعد أسود
            val r = 255 + c * (-4.3873f * c + 54.4862f * m + 18.8229f * y + 212.2566f * k - 285.2331f) + m * (1.7150f * m - 5.6097f * y - 17.8739f * k - 5.4970f) + y * (-2.5217f * y - 21.2489f * k + 17.5119f) + k * (-21.8612f * k - 189.4818f)
            val g = 255 + c * (8.8410f * c + 60.1180f * m + 6.8714f * y + 31.1591f * k - 79.2971f) + m * (-15.3104f * m + 17.5753f * y + 131.3525f * k - 190.9453f) + y * (4.4443f * y + 9.8633f * k - 24.8674f) + k * (-20.7373f * k - 187.8045f)
            val b = 255 + c * (.8843f * c + 8.0787f * m + 30.8998f * y - .2388f * k - 14.1836f) + m * (10.4959f * m + 63.0238f * y + 50.6070f * k - 112.2388f) + y * (.0330f * y + 115.6038f * k - 193.5821f) + k * (-22.3382f * k - 180.1261f)
            return pack(r / 255, g / 255, b / 255)
        }
    }
    class Lab(d: COSDictionary?) : PdfColor(3) {
        private val w = (d?.getDictionaryObject("WhitePoint") as? COSArray)?.toFloatArray() ?: floatArrayOf(.9505f, 1f, 1.089f); private val r = (d?.getDictionaryObject("Range") as? COSArray)?.toFloatArray() ?: floatArrayOf(-100f, 100f, -100f, 100f)
        override fun range(i: Int) = if (i == 0) 0f to 100f else r[i * 2 - 2] to r[i * 2 - 1]
        override fun rgb(v: FloatArray): Int {
            val m = (v[0] + 16) / 116; fun g(t: Float) = if (t >= 6f / 29) t * t * t else 108f / 841 * (t - 4f / 29)
            val x = w[0] * g(m + v[1] / 500); val y = w[1] * g(m); val z = w[2] * g(m - v[2] / 200)
            fun s(l: Float) = if (l <= .0031308f) 12.92f * l else 1.055f * l.coerceAtLeast(0f).pow(1 / 2.4f) - .055f
            return pack(s(3.1339f * x - 1.6169f * y - .4906f * z), s(-.9785f * x + 1.9160f * y + .0333f * z), s(.0720f * x - .2290f * y + 1.4057f * z))
        }
    }
    class Indexed(base: PdfColor, hi: Int, t: ByteArray) : PdfColor(1) {
        private val pal = IntArray(hi.coerceIn(0, 255) + 1) { i -> base.rgb(FloatArray(base.n) { c -> val (a, b) = base.range(c); a + (b - a) * ((t.getOrElse(i * base.n + c) { 0 }.toInt() and 255) / 255f) }) }
        override fun range(i: Int) = 0f to -1f // القيمة نفسها رقم في الجدول
        override fun rgb(v: FloatArray) = pal[v.getOrElse(0) { 0f }.toInt().coerceIn(0, pal.size - 1)]
    }
    /** لون طباعة مفرد أو أكثر: دالة تحوّله للون معروف. */
    class Tint(n: Int, private val alt: PdfColor, private val f: PDFunction, private val none: Boolean) : PdfColor(n) {
        override val first get() = FloatArray(n) { 1f }
        override fun rgb(v: FloatArray): Int = if (none) 0xFFFFFF else runCatching { alt.rgb(f.eval(v)) }.getOrDefault(0)
    }
    /** نمط (تدرّج أو نقش). */
    class Pattern(val under: PdfColor?) : PdfColor(under?.n ?: 0) { override fun rgb(v: FloatArray) = under?.rgb(v) ?: 0 }

    /** نحطوا فضاءنا داخل حالة الرسم متاع المكتبة، باش يتحفظ ويرجع معاها (q/Q). */
    class Holder(val c: PdfColor) : PDColorSpace() {
        override fun getName() = "Khana"; override fun getNumberOfComponents() = c.n; override fun getDefaultDecode(b: Int) = FloatArray(c.n * 2) { (it % 2).toFloat() }
        override fun getInitialColor(): PDColor = PDColor(c.first, this); override fun toRGB(v: FloatArray): FloatArray = c.rgb(v).let { floatArrayOf((it shr 16 and 255) / 255f, (it shr 8 and 255) / 255f, (it and 255) / 255f) }
        override fun toRGBImage(b: Bitmap): Bitmap = b
    }

    companion object {
        private fun b(x: Float) = (x * 255 + .5f).toInt().coerceIn(0, 255)
        private fun pack(r: Float, g: Float, b: Float) = b(r) shl 16 or (b(g) shl 8) or b(b)
        fun solid(rgb: Int) = PDColor(floatArrayOf((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f), PDDeviceRGB.INSTANCE)

        fun of(o: COSBase?, res: PDResources?, deep: Int = 0): PdfColor {
            if (deep > 6) return Gray
            fun sub(x: COSBase?) = of(x, res, deep + 1)
            return when (o) {
                is COSName -> when (o.name) {
                    "DeviceGray", "G", "CalGray" -> Gray; "DeviceRGB", "RGB", "CalRGB" -> Rgb; "DeviceCMYK", "CMYK" -> Cmyk; "Pattern" -> Pattern(null)
                    else -> (res?.cosObject?.getDictionaryObject(COSName.COLORSPACE) as? COSDictionary)?.getDictionaryObject(o)?.let { if (it == o) null else sub(it) } ?: Gray
                }
                is COSArray -> when ((o.getObject(0) as? COSName)?.name) {
                    "DeviceGray", "G", "CalGray" -> Gray; "DeviceRGB", "RGB", "CalRGB" -> Rgb; "DeviceCMYK", "CMYK" -> Cmyk; "Lab" -> Lab(o.getObject(1) as? COSDictionary)
                    "ICCBased" -> { val s = o.getObject(1) as? COSStream; when (s?.getInt("N")) { 1 -> Gray; 3 -> s.getDictionaryObject("Alternate")?.let { sub(it) }?.takeIf { it is Lab } ?: Rgb; 4 -> Cmyk; else -> s?.getDictionaryObject("Alternate")?.let { sub(it) } ?: Rgb } }
                    "Indexed", "I" -> { val t = o.getObject(3); Indexed(sub(o.getObject(1)), (o.getObject(2) as? COSNumber)?.intValue() ?: 255, when (t) { is COSString -> t.bytes; is COSStream -> t.createInputStream().use { it.readBytes() }; else -> ByteArray(0) }) }
                    "Separation" -> Tint(1, sub(o.getObject(2)), PDFunction.create(o.getObject(3)), (o.getObject(1) as? COSName)?.name == "None")
                    "DeviceN" -> Tint((o.getObject(1) as COSArray).size(), sub(o.getObject(2)), PDFunction.create(o.getObject(3)), false)
                    "Pattern" -> Pattern(if (o.size() > 1) sub(o.getObject(1)) else null)
                    else -> Gray
                }
                else -> Gray
            }
        }
    }
}
