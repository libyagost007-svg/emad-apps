package ly.emad.matn.model

import java.nio.ByteBuffer

/**
 * يفحص ملف خط قبل قبوله: هل هو خط فعلًا، وهل هو كامل، وأي حروف فيه. لا يثق بأي رقم في الملف، فكل موضع يُقاس على طول الملف أولًا.
 * الملف التالف لا يصل إلى نظام الهاتف أبدًا.
 */
object FontProbe {
    enum class Bad { EMPTY, TYPE, DAMAGED, NO_LETTERS }
    /** [name] اسم الخط كما كتبه صانعه، أو فارغ. [bold] الملف نفسه غامق. */
    data class Info(val name: String, val arabic: Boolean, val latin: Boolean, val bold: Boolean)
    class Refused(val why: Bad) : Exception(why.name)
    private const val ARABIC = "ابتثجحخدذرزسشصضطظعغفقكلمنهويةىءأإآؤئ"
    private const val LATIN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val MAX_TABLES = 128

    fun read(file: ByteBuffer): Info {
        val b = file.duplicate(); val size = b.limit(); if (size == 0) throw Refused(Bad.EMPTY)
        if (size < 12) throw Refused(Bad.TYPE)
        return try { parse(b, size) } catch (e: IndexOutOfBoundsException) { throw Refused(Bad.DAMAGED) }
    }
    private fun ByteBuffer.u16(at: Int) = getShort(at).toInt() and 0xFFFF
    private fun ByteBuffer.u32(at: Int) = getInt(at).toLong() and 0xFFFFFFFFL
    private fun damaged(): Nothing = throw Refused(Bad.DAMAGED)
    private class Table(val at: Int, val size: Int)

    private fun parse(b: ByteBuffer, size: Int): Info {
        var start = 0; var magic = b.getInt(0)
        if (magic == 0x74746366) { if (b.u32(8) == 0L) damaged(); val o = b.u32(12); if (o > size - 12) damaged(); start = o.toInt(); magic = b.getInt(start) }   // ttcf: الخط الأول في المجموعة
        if (magic != 0x00010000 && magic != 0x4F54544F && magic != 0x74727565) throw Refused(if (start == 0) Bad.TYPE else Bad.DAMAGED)
        val n = b.u16(start + 4); if (n == 0 || n > MAX_TABLES || start + 12 + n * 16 > size) damaged()
        val tables = HashMap<Int, Table>()
        for (i in 0 until n) { val r = start + 12 + i * 16; val o = b.u32(r + 8); val l = b.u32(r + 12); if (o + l > size) damaged(); tables[b.getInt(r)] = Table(o.toInt(), l.toInt()) }
        fun need(t: String, least: Int) = tables[tag(t)]?.takeIf { it.size >= least } ?: damaged()
        val head = need("head", 54); if (b.getInt(head.at + 12) != 0x5F0F3CF5 || b.u16(head.at + 18) !in 16..16384) damaged()
        val glyphs = b.u16(need("maxp", 6).at + 4); if (glyphs == 0) damaged()
        val wide = b.u16(need("hhea", 36).at + 34); if (wide == 0 || wide > glyphs || need("hmtx", 1).size < wide * 4 + (glyphs - wide) * 2) damaged()
        if (tables.containsKey(tag("glyf"))) outlines(b, need("loca", 1), need("glyf", 0), glyphs, b.u16(head.at + 50) == 0)
        else if (!tables.containsKey(tag("CFF ")) && !tables.containsKey(tag("CFF2"))) throw Refused(Bad.NO_LETTERS)   // خط صور فقط
        val map = map(b, need("cmap", 4)); val arabic = ARABIC.count { map(it.code) in 1 until glyphs }; val latin = LATIN.count { map(it.code) in 1 until glyphs }
        val a = arabic >= 28; val l = latin >= 50; if (!a && !l) throw Refused(Bad.NO_LETTERS)
        val bold = tables[tag("OS/2")]?.takeIf { it.size >= 6 }?.let { b.u16(it.at + 4) >= 600 } ?: false
        return Info(tables[tag("name")]?.let { name(b, it) } ?: "", a, l, bold)
    }
    private fun tag(t: String) = (t[0].code shl 24) or (t[1].code shl 16) or (t[2].code shl 8) or t[3].code
    /** مواضع أشكال الحروف تتزايد ولا تخرج عن جدولها. */
    private fun outlines(b: ByteBuffer, loca: Table, glyf: Table, glyphs: Int, short: Boolean) {
        if (loca.size < (glyphs + 1) * (if (short) 2 else 4)) damaged(); var last = 0L
        for (i in 0..glyphs) { val o = if (short) b.u16(loca.at + i * 2) * 2L else b.u32(loca.at + i * 4); if (o < last || o > glyf.size) damaged(); last = o }
    }
    /** جدول الحروف: النوع 12 إن وُجد، وإلا 4. */
    private fun map(b: ByteBuffer, t: Table): (Int) -> Int {
        val n = b.u16(t.at + 2); if (t.size < 4 + n * 8) damaged(); var four = -1; var twelve = -1
        for (i in 0 until n) { val r = t.at + 4 + i * 8; val platform = b.u16(r); val o = b.u32(r + 4); if (o + 8 > t.size) damaged(); val at = t.at + o.toInt()
            if (platform == 0 || platform == 3) when (b.u16(at)) { 4 -> if (four < 0) four = at; 12 -> if (twelve < 0) twelve = at } }
        val end = t.at + t.size
        if (twelve >= 0) { val g = b.u32(twelve + 12); if (twelve + 16 + g * 12 > end) damaged(); val at = twelve; val groups = g.toInt()
            return { c -> var lo = 0; var hi = groups - 1; var r = 0; while (lo <= hi) { val m = (lo + hi) ushr 1; val p = at + 16 + m * 12; if (c < b.u32(p)) hi = m - 1 else if (c > b.u32(p + 4)) lo = m + 1 else { r = (b.u32(p + 8) + c - b.u32(p)).coerceAtMost(0xFFFF).toInt(); break } }; r } }
        if (four < 0) throw Refused(Bad.NO_LETTERS)
        val seg = b.u16(four + 6) / 2; if (four + 16 + seg * 8 > end) damaged(); val ends = four + 14; val starts = ends + seg * 2 + 2; val deltas = starts + seg * 2; val offsets = deltas + seg * 2
        return f@{ c -> for (i in 0 until seg) if (c <= b.u16(ends + i * 2)) { val s = b.u16(starts + i * 2); if (c < s) return@f 0; val d = b.u16(deltas + i * 2); val o = b.u16(offsets + i * 2)
            if (o == 0) return@f (c + d) and 0xFFFF; val p = offsets + i * 2 + o + (c - s) * 2; if (p + 2 > end) return@f 0; val g = b.u16(p); return@f if (g == 0) 0 else (g + d) and 0xFFFF }; 0 }
    }
    /** اسم العائلة: 16 ثم 1، والإنجليزي أولًا لأن كل الخطوط تحمله. */
    private fun name(b: ByteBuffer, t: Table): String {
        if (t.size < 6) return ""; val n = b.u16(t.at + 2); val text = t.at + b.u16(t.at + 4); val end = t.at + t.size; var best = ""; var rank = 0
        for (i in 0 until n) { val r = t.at + 6 + i * 12; if (r + 12 > end) break
            val platform = b.u16(r); val id = b.u16(r + 6); val len = b.u16(r + 8); val at = text + b.u16(r + 10); if (id != 1 && id != 16 || at + len > end || len > 400) continue
            val k = (if (id == 16) 4 else 2) + (if (platform == 3 && b.u16(r + 4) == 0x409) 1 else 0); if (k <= rank) continue
            val raw = ByteArray(len); val d = b.duplicate(); d.position(at); d.get(raw); val s = String(raw, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE)
            val clean = s.filter { !it.isISOControl() && it.code !in 0x200B..0x200F && it.code !in 0x202A..0x202E && it.code !in 0x2066..0x2069 }.trim().take(60); if (clean.isNotEmpty()) { best = clean; rank = k } }
        return best
    }
}
