package ly.emad.marsam

import android.graphics.Bitmap

/** The door to the C++ engine. Nothing in it can reach the network. */
object Core {
    init { System.loadLibrary("marsam") }
    /** width, height, EXIF orientation, components, h sampling, v sampling, progressive, extra pictures (HDR map), has ICC */
    @JvmStatic external fun jpegInfo(file: String): IntArray?
    @JvmStatic external fun jpegRegion(file: String, x: Int, y: Int, out: Bitmap)
    /** Only the 8x8 blocks under a mask are written anew. Returns blocks in all, blocks replaced, markers kept, extra pictures kept. */
    @JvmStatic external fun jpegPatch(from: String, to: String, xy: IntArray, pics: Array<Bitmap>, masks: Array<Bitmap>): LongArray
    @JvmStatic external fun jpegTone(from: String, to: String, lut: ByteArray, sat: Float)
    @JvmStatic external fun tone(b: Bitmap, lut: ByteArray, sat: Float)
    @JvmStatic external fun refine(img: Bitmap, coarse: Bitmap, mask: Bitmap, scale: Float, threads: Int, rim: Int)
    @JvmStatic external fun page(b: Bitmap): FloatArray
    @JvmStatic external fun pageSize(q: FloatArray, w: Int, h: Int, longest: Int): IntArray
    @JvmStatic external fun flatten(src: Bitmap, q: FloatArray, dst: Bitmap): Boolean
    @JvmStatic external fun clean(b: Bitmap, mode: Int)
}
