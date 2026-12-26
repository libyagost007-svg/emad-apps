package ly.emad.matn.paper

import android.graphics.Bitmap
import java.nio.ByteBuffer

/** ما يطلبه المحرّك من الهاتف أثناء عمله. الأسماء ثابتة لأن المحرّك يناديها بنصها. */
interface Host {
    fun lines(input: ByteBuffer, w: Int, h: Int): FloatArray
    /** [size] يعود فيه عدد الخطوات وعدد الحروف الممكنة. */
    fun read(input: ByteBuffer, x: Int, w: Int, size: IntArray): FloatArray
    /** [m]: العرض والارتفاع وطول الصف، ثم نهاية الكلمة اليمنى وسطرها وعرضها. null إذا لم يكن في الخط أحد الحروف. */
    fun glyph(text: String, face: Int, size: Int, m: FloatArray): ByteBuffer?
    fun stop(): Boolean
    fun step(at: Int, of: Int)
}

internal object Native {
    init { System.loadLibrary("paper") }
    @JvmStatic external fun page(b: Bitmap): FloatArray
    @JvmStatic external fun flatSize(q: FloatArray, w: Int, h: Int, longest: Int): IntArray
    @JvmStatic external fun flatten(src: Bitmap, q: FloatArray, dst: Bitmap): Boolean
    @JvmStatic external fun open(b: Bitmap): Long
    @JvmStatic external fun close(h: Long)
    /** عائلة لكل رقم: هل فيها حروف عربية. */
    @JvmStatic external fun faces(h: Long, arabic: BooleanArray)
    /** أقرب الخطوط إلى كلمة، الأقرب أولًا: رقم الخط ثم فرقه بالألف. */
    @JvmStatic external fun near(h: Long, host: Host, line: Int, word: Int, n: Int): IntArray?
    @JvmStatic external fun read(h: Long, host: Host, abc: Array<String>): String?
    @JvmStatic external fun load(h: Long, q: FloatArray, n: IntArray, t: Array<String>, s: FloatArray, p: FloatArray)
    @JvmStatic external fun change(h: Long, host: Host, line: Int, words: IntArray, texts: Array<String>, tune: IntArray): IntArray?
    /** أين وقف آخر تغيير، بالأرقام وحدها. لا كلمة فيه من الورقة. */
    @JvmStatic external fun trace(h: Long): String
    @JvmStatic external fun pixels(b: Bitmap): Boolean
    @JvmStatic external fun family(h: Long, host: Host): Int
    @JvmStatic external fun structure(h: Long, host: Host, family: Int): String?
    @JvmStatic external fun spots(h: Long, b: Bitmap, boxes: IntArray, tw: Int, th: Int): IntArray?
}
