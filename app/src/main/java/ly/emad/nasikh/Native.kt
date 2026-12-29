package ly.emad.nasikh

import android.graphics.Bitmap
import java.nio.ByteBuffer

object Native {
    init { System.loadLibrary("nasikh") }
    /** ثماني إحداثيات بالبكسل ثم درجة الثقة (صفر = لم يُعثر على مستند). */
    @JvmStatic external fun detect(b: Bitmap): FloatArray
    @JvmStatic external fun detectLive(buf: ByteBuffer, w: Int, h: Int, stride: Int): FloatArray
    @JvmStatic external fun outSize(quad: FloatArray, w: Int, h: Int, maxLong: Int, up: Boolean): IntArray
    /** clean: يشيل الصبع والزاوية المطوية. mask: بايت لكل بكسل من dst، غير الصفر = امسح. */
    @JvmStatic external fun render(src: Bitmap, quad: FloatArray, dst: Bitmap, mode: Int, clean: Boolean, mask: ByteArray?): Boolean
    /** يرجع الزوايا نفسها لو ما فيش شي يتقص. */
    @JvmStatic external fun tighten(src: Bitmap, quad: FloatArray): FloatArray
    @JvmStatic external fun textDir(b: Bitmap): Int
    @JvmStatic external fun g4(b: Bitmap, path: String): Boolean
    @JvmStatic external fun g4m(mask: ByteArray, w: Int, h: Int, path: String): Boolean
    @JvmStatic external fun pdf(paths: Array<String>, wh: IntArray, out: String, title: String): Boolean
    @JvmStatic external fun pdfMarked(paths: Array<String>, wh: IntArray, out: String, title: String, markPages: IntArray, markTitles: Array<String>): Boolean
    @JvmStatic external fun sheet(w: Int, h: Int, kind: Int): FloatArray
}
