package ly.emad.khana

import android.content.Context
import android.graphics.Paint
import kotlin.math.min

/** الخطوط المرفقة في التطبيق. */
class FontKit(private val c: Context) : FaceKit {
    private val paints = HashMap<String, Paint>(); private val maps = HashMap<String, java.util.BitSet>(); private val widths = HashMap<String, Float>()
    init { Fonts.init(c) }
    private fun find(k: String) = Fonts.bundled.firstOrNull { it.key == k }
    override fun exists(face: String) = find(face) != null
    // القياس بحجم كبير ثابت باش ما يدخلش تقريب الشاشة
    override fun measure(text: String, face: String, size: Float) = widths.getOrPut("$face|$text") { if (widths.size > 20000) widths.clear(); paints.getOrPut(face) { Fonts.paint(find(face) ?: Fonts.bundled[0], 200f).apply { isLinearText = true } }.measureText(text) } * size / 200f
    override fun has(face: String, cp: Int) = maps.getOrPut(face) { runCatching { c.assets.open("fonts/" + find(face)!!.file).use { cmap(it.readBytes()) } }.getOrDefault(java.util.BitSet()) }.get(cp)
}

/** الحروف الموجودة فعلًا في ملف الخط (Paint.hasGlyph يحسب خطوط النظام كذلك). */
fun cmap(b: ByteArray): java.util.BitSet {
    val d = java.nio.ByteBuffer.wrap(b); val r = java.util.BitSet(); fun u16(p: Int) = d.getShort(p).toInt() and 0xFFFF
    val n = u16(4); val rec = (0 until n).map { 12 + it * 16 }.first { d.getInt(it) == 0x636D6170 }; val base = d.getInt(rec + 8)
    for (i in 0 until u16(base + 2)) {
        val t = base + d.getInt(base + 4 + i * 8 + 4)
        when (u16(t)) {
            4 -> { val sc = u16(t + 6) / 2; for (s in 0 until sc) { val e = u16(t + 14 + s * 2); val a = u16(t + 16 + sc * 2 + s * 2); if (a <= e && a != 0xFFFF) r.set(a, min(e, 0xFFFE) + 1) } }
            12 -> for (g in 0 until d.getInt(t + 12)) { val a = d.getInt(t + 16 + g * 12); val e = d.getInt(t + 20 + g * 12); if (a in 0..e && e < 0x110000) r.set(a, e + 1) }
        }
    }
    return r
}
