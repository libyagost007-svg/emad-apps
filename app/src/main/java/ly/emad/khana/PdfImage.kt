package ly.emad.khana

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.InputStream
import kotlin.math.max

/**
 * يفك صورة من داخل PDF: مكتبة PDFBox على أندرويد ما تعرفش الصور الملوّنة بفهرس ولا CMYK ولا أغلب الأقنعة، فتطلع سودا.
 * يقرا صف صف باش الصور الكبيرة ما تعبّيش الذاكرة. JPEG2000 وJBIG2 ما ينفكوش (null).
 */
object PdfImage {
    private class Img(val w: Int, val h: Int, val px: IntArray)

    /** step: ياخذ بكسل من كل step. stencil: لون الصور اللي هي قالب بس. */
    fun bitmap(im: PDImage, stencil: Int, step: Int, res: PDResources? = null): Bitmap? {
        var st = max(1, step); while ((im.width / st).toLong() * (im.height / st) > 24_000_000L) st++
        val i = if (im.isStencil) { val m = bits(im, st) ?: return null; Img(m.w, m.h, IntArray(m.px.size) { if (m.px[it] == 0) (0xFF shl 24) or stencil else 0 }) }
            else { val c = color(im, st, res) ?: return null; val x = im as? PDImageXObject
                val soft = x?.softMask; val hard = x?.mask
                if (soft != null) color(soft, max(1, soft.width / c.w), res)?.let { m -> alpha(c, m) { it and 255 } }
                else if (hard != null && hard.isStencil) bits(hard, max(1, hard.width / c.w))?.let { m -> alpha(c, m) { if (it == 0) 255 else 0 } }
                c }
        return Bitmap.createBitmap(i.px, i.w, i.h, Bitmap.Config.ARGB_8888)
    }

    private inline fun alpha(c: Img, m: Img, f: (Int) -> Int) {
        for (y in 0 until c.h) { val my = (y * m.h / c.h) * m.w; for (x in 0 until c.w) { val i = y * c.w + x; c.px[i] = c.px[i] and 0xFFFFFF or (f(m.px[my + x * m.w / c.w]) shl 24) } }
    }

    private fun InputStream.full(b: ByteArray): Boolean { var n = 0; while (n < b.size) { val r = read(b, n, b.size - n); if (r < 0) return n > 0; n += r }; return true }

    /** 0 = ينطلى بالحبر. */
    private fun bits(im: PDImage, st: Int): Img? {
        val w = im.width; val h = im.height; val ow = (w + st - 1) / st; val oh = (h + st - 1) / st; val o = IntArray(ow * oh) { 1 }; val row = ByteArray((w + 7) / 8)
        val inv = im.decode?.let { it.size() > 0 && it.toFloatArray()[0] > .5f } == true
        im.createInputStream().use { s -> for (y in 0 until h) { if (!s.full(row)) break; if (y % st == 0) for (x in 0 until ow) { val v = row[x * st shr 3].toInt() shr (7 - (x * st and 7)) and 1; o[y / st * ow + x] = if (inv) 1 - v else v } } }
        return Img(ow, oh, o)
    }

    /** عدد مكوّنات اللون: 1 رمادي، 3 ألوان، 4 طباعة. */
    fun space(im: PDImage, res: PDResources?): PdfColor { val d = im.cosObject as? COSDictionary; return PdfColor.of(d?.getDictionaryObject(COSName.COLORSPACE) ?: d?.getDictionaryObject("CS"), res) }

    private fun color(im: PDImage, st: Int, res: PDResources?): Img? {
        val fl = (im as? PDImageXObject)?.stream?.filters?.lastOrNull()?.name; val dec = im.decode?.toFloatArray()
        if (fl == "JPXDecode" || fl == "JBIG2Decode") return null
        if (fl == "DCTDecode" || fl == "DCT") {
            val raw = im.createInputStream(listOf("DCTDecode", "DCT")).use { it.readBytes() }
            val op = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(st); inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val b = BitmapFactory.decodeByteArray(raw, 0, raw.size, op) ?: return null
            val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); val r = Img(b.width, b.height, p); b.recycle()
            if (dec != null && dec.size in 2..6 && dec[0] > dec[1]) for (i in p.indices) p[i] = p[i] xor 0xFFFFFF
            return r
        }
        val cs = space(im, res); val n = max(1, cs.n); val bpc = im.bitsPerComponent.let { if (it in listOf(1, 2, 4, 8, 16)) it else 8 }; val top = (1 shl minOf(bpc, 8)) - 1
        val w = im.width; val h = im.height; val ow = (w + st - 1) / st; val oh = (h + st - 1) / st; val o = IntArray(ow * oh) { -1 }
        val row = ByteArray(((w.toLong() * n * bpc + 7) / 8).toInt()); val v = IntArray(n); val key = (im as? PDImageXObject)?.colorKeyMask?.toFloatArray()
        val plain = dec == null || dec.withIndex().all { (i, d) -> d == (i % 2).toFloat() }
        fun norm(c: Int, x: Int): Float { // القيمة الخام ← قيمة اللون
            val a = dec?.getOrNull(c * 2); val b = dec?.getOrNull(c * 2 + 1); if (a != null && b != null) return a + x * (b - a) / top
            val (lo, hi) = cs.range(c); return if (hi < lo) x.toFloat() else lo + x * (hi - lo) / top
        }
        fun rgb(f: FloatArray) = (0xFF shl 24) or cs.rgb(f)
        // لون واحد: جدول جاهز لكل القيم
        val lut = if (n == 1) IntArray(top + 1) { rgb(floatArrayOf(norm(0, it))) } else null; val simple = cs === PdfColor.Rgb
        var last = -1L; var lastRgb = 0
        im.createInputStream().use { s ->
            for (y in 0 until h) {
                if (!s.full(row)) break; if (y % st != 0) continue; val base = y / st * ow
                for (x in 0 until ow) {
                    val at = x * st * n; var sig = 0L
                    for (c in 0 until n) { val i = at + c; v[c] = when (bpc) { 8 -> row[i].toInt() and 255; 16 -> row[i * 2].toInt() and 255; else -> { val bit = i * bpc; row[bit shr 3].toInt() shr (8 - bpc - (bit and 7)) and top } }; sig = sig * 257 + v[c] }
                    var r = if (lut != null) lut[v[0]] else if (simple && plain) { if (bpc >= 8) (0xFF shl 24) or (v[0] shl 16) or (v[1] shl 8) or v[2] else (0xFF shl 24) or (v[0] * 255 / top shl 16) or (v[1] * 255 / top shl 8) or v[2] * 255 / top }
                        else { if (sig != last) { last = sig; lastRgb = rgb(FloatArray(n) { norm(it, v[it]) }) }; lastRgb }
                    if (key != null && key.size >= n * 2 && (0 until n).all { v[it] >= key[it * 2] && v[it] <= key[it * 2 + 1] }) r = 0
                    o[base + x] = r
                }
            }
        }
        return Img(ow, oh, o)
    }
}
