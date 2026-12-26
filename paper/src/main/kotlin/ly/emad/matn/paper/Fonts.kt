package ly.emad.matn.paper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import java.nio.ByteBuffer
import java.text.Bidi
import java.util.Locale
import kotlin.math.ceil

/** خطوط المطابقة التي عند التطبيق لا هنا. [face] رقم العائلة: أول 26 ملفاتها هنا إلا ستًا، وما بعدها كله عند التطبيق. */
interface OwnFonts {
    /** عائلة لكل رقم: هل فيها حروف عربية. تُقرأ مرة عند فتح الورقة. */
    val arabic: BooleanArray
    fun bytes(face: Int, bold: Boolean): ByteArray?
    /** رمز العائلة الذي يُحفظ مع التغيير، فرقمها قد يتبدل حين يضيف المستخدم خطًا. */
    fun code(face: Int): String
}

/** خطوط المطابقة، ورسم كلمة بأي منها. الملف يُفتح عند أول حاجة ويُغلق مع الورقة. */
internal class Fonts(private val c: Context, private val own: OwnFonts) {
    private class Loaded(val face: Typeface, val has: java.util.BitSet)
    private val open = HashMap<Int, Loaded?>()
    private fun load(id: Int): Loaded? = open.getOrPut(id) {
        val name = NAMES.getOrNull(id / 2)?.plus(if (id % 2 == 1) "_b" else "")
        val b = own.bytes(id / 2, id % 2 == 1) ?: if (name == null) return@getOrPut null else try { c.assets.open("f/$name.ttf").use { it.readBytes() } } catch (_: java.io.IOException) { return@getOrPut null }
        val d = ByteBuffer.allocateDirect(b.size).put(b); d.flip()
        Loaded(Typeface.CustomFallbackBuilder(FontFamily.Builder(Font.Builder(d).build()).build()).build(), Cmap.of(ByteBuffer.wrap(b)))
    }
    private var page: Bitmap? = null; private var ink: ByteBuffer? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { color = Color.BLACK; textLocale = Locale.ENGLISH; hinting = Paint.HINTING_OFF }

    fun draw(text: String, face: Int, size: Int, m: FloatArray): ByteBuffer? {
        val f = load(face) ?: return null; var i = 0
        while (i < text.length) { val p = text.codePointAt(i); if (!Character.isWhitespace(p) && !invisible(p) && !f.has.get(p)) return null; i += Character.charCount(p) }
        paint.typeface = f.face; paint.textSize = size.toFloat(); val rtl = !Letters.latin(text); val runs = visual(text, rtl)
        val wide = runs.sumOf { r -> paint.getRunAdvance(text, r.a, r.b, r.a, r.b, r.rtl, r.b).toDouble() }.toFloat(); val fm = paint.fontMetrics; val pad = size
        val w = ceil(wide).toInt() + 2 * pad; val top = ceil(-fm.top).toInt() + size / 2; val h = top + ceil(fm.bottom).toInt() + size / 2
        val b = page?.takeIf { it.width >= w && it.height >= h } ?: Bitmap.createBitmap(maxOf(w, page?.width ?: 0), maxOf(h, page?.height ?: 0), Bitmap.Config.ALPHA_8).also { page?.recycle(); page = it; ink = ByteBuffer.allocateDirect(it.rowBytes * it.height) }
        b.eraseColor(0); val c = Canvas(b); var x = pad.toFloat()
        for (r in runs) { c.drawTextRun(text, r.a, r.b, r.a, r.b, x, top.toFloat(), r.rtl, paint); x += paint.getRunAdvance(text, r.a, r.b, r.a, r.b, r.rtl, r.b) }
        val o = ink!!; o.clear(); b.copyPixelsToBuffer(o); m[0] = w.toFloat(); m[1] = h.toFloat(); m[2] = b.rowBytes.toFloat(); m[3] = pad + wide; m[4] = top.toFloat(); m[5] = wide; return o
    }
    private class Run(val a: Int, val b: Int, val rtl: Boolean)
    /** مقاطع الكلمة كما تُرسم من اليسار إلى اليمين. */
    private fun visual(t: String, rtl: Boolean): List<Run> {
        val b = Bidi(t, if (rtl) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT); if (b.runCount == 1) return listOf(Run(0, t.length, b.getRunLevel(0) % 2 == 1))
        val l = ByteArray(b.runCount) { b.getRunLevel(it).toByte() }; val r = Array<Any>(b.runCount) { Run(b.getRunStart(it), b.getRunLimit(it), b.getRunLevel(it) % 2 == 1) }; Bidi.reorderVisually(l, 0, r, 0, r.size); return r.map { it as Run }
    }
    private fun invisible(p: Int) = p in 0x200B..0x200F || p == 0x640
    fun close() { page?.recycle(); page = null; ink = null; open.clear() }
    companion object { val NAMES = listOf("amiri", "naskh", "cairo", "almarai", "plex", "markazi", "tajawal", "kufi", "scheherazade", "readex", "messiri", "changa", "alexandria", "lemonada", "reemkufi", "ruqaa", "harmattan", "rubik", "zain", "lateef", "vazir", "kufam", "estedad", "mada", "mirza", "baloo") }
}

/** الحروف الموجودة في ملف الخط نفسه، فأندرويد يستعير الناقص من خط آخر بلا خبر. */
internal object Cmap {
    fun of(b: ByteBuffer): java.util.BitSet {
        val out = java.util.BitSet()
        fun u16(i: Int) = b.getShort(i).toInt() and 0xFFFF
        fun u32(i: Int) = b.getInt(i)
        val n = u16(4); val at = (0 until n).firstOrNull { u32(12 + it * 16) == 0x636D6170 }?.let { u32(12 + it * 16 + 8) } ?: return out
        for (k in 0 until u16(at + 2)) { val t = at + u32(at + 4 + k * 8 + 4)
            when (u16(t)) {
                4 -> { val s = u16(t + 6) / 2; for (i in 0 until s) { val e = u16(t + 14 + i * 2); val a = u16(t + 16 + s * 2 + i * 2); val delta = u16(t + 16 + s * 4 + i * 2); val ro = t + 16 + s * 6 + i * 2; val r = u16(ro); if (a == 0xFFFF) continue; for (c in a..e) { val g = if (r == 0) (c + delta) and 0xFFFF else { val p = ro + r + (c - a) * 2; if (p + 2 > b.limit()) 0 else u16(p).let { if (it == 0) 0 else (it + delta) and 0xFFFF } }; if (g != 0) out.set(c) } } }
                12 -> for (i in 0 until u32(t + 12)) { val g = t + 16 + i * 12; val a = u32(g); val e = u32(g + 4); if (a in 0..0x10FFFF && e in a..0x10FFFF) out.set(a, e + 1) }
            } }
        return out
    }
}
