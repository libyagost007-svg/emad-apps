package ly.emad.matn.paper

import ly.emad.matn.model.Align
import ly.emad.matn.model.Block
import ly.emad.matn.model.Face
import ly.emad.matn.model.Fmt
import ly.emad.matn.model.Ink
import ly.emad.matn.model.Look
import ly.emad.matn.model.Mark
import ly.emad.matn.model.ParaStyle
import ly.emad.matn.model.Runs
import ly.emad.matn.model.Sizes
import kotlin.math.abs

/** كلام الورقة كمستند: فقرات وعناوين ومحاذاة وألوان. لا صورة ولا ختم ولا توقيع ولا خط يد، لأن ما يُنقل هو الكلام المقروء وحده. */
object CleanDoc {
    fun hasTable(s: Structure?) = s != null && s.tables.isNotEmpty() && s.lines.any { it.t >= 0 }
    private class Part(val look: LineLook, val line: Int)
    private class Row(val parts: List<Part>) { val y = parts.map { it.look.y }.average().toFloat(); val h = parts.maxOf { it.look.h }; val x0 = parts.minOf { it.look.x0 }; val x1 = parts.maxOf { it.look.x1 }; val a get() = parts[0].look }
    private fun near(c: List<Int>, all: (Ink) -> Int): Ink? { if (c.max() - c.min() <= 38) return null; return Ink.entries.minByOrNull { i -> val v = all(i); val r = c[0] - (v shr 16 and 255); val g = c[1] - (v shr 8 and 255); val b = c[2] - (v and 255); r * r + g * g + b * b } }
    private val FACE = mapOf(0 to Face.AMIRI, 1 to Face.AMIRI, 8 to Face.AMIRI, 24 to Face.AMIRI, 19 to Face.AMIRI, 16 to Face.AMIRI, 3 to Face.ALMARAI, 6 to Face.ALMARAI, 12 to Face.ALMARAI, 18 to Face.ALMARAI, 4 to Face.PLEX, 9 to Face.PLEX, 20 to Face.PLEX, 22 to Face.PLEX, 17 to Face.PLEX, 23 to Face.PLEX, 5 to Face.MARKAZI, 10 to Face.MARKAZI, 15 to Face.RUQAA)
    fun face(family: Int) = FACE[family] ?: Face.CAIRO
    private fun size(pt: Float) = Sizes.all.minBy { abs(it - pt) }

    fun blocks(p: PageState, newId: () -> Long, from: Long = 0): List<Block> {
        val s = p.structure ?: return emptyList(); val lines = p.lines ?: return emptyList(); val left = s.lines.map { Part(it, it.i) }.sortedBy { it.look.y }.toMutableList(); val rows = ArrayList<Row>()
        while (left.isNotEmpty()) { val a = left[0]; val r = left.filter { abs(it.look.y - a.look.y) < a.look.h * .4f }; left.removeAll(r); rows += Row(r.sortedByDescending { it.look.x1 }) }
        val gaps = rows.zipWithNext { a, b -> b.y - a.y }.sorted(); val step = if (gaps.isEmpty()) 0f else gaps[gaps.size / 2]; val body = size(s.body); val wide = maxOf(1f, s.right - s.left); val face = face(s.family)
        val out = ArrayList<Block>(); var text = StringBuilder(); var runs = Runs.Builder(); var style = ParaStyle.PLAIN; var last: Row? = null; var pos = from
        fun flush() { if (text.isNotEmpty()) { pos += STEP; out += Block(newId(), pos, text.toString(), style = style, runs = runs.build()) }; text = StringBuilder(); runs = Runs.Builder() }
        fun ltr(r: Row) = r.parts.all { Letters.ltr(lines[it.line].words.map { w -> w.text }) }
        var headed = false
        for (r in rows) {
            val l = last; val english = ltr(r)
            // سطر يكمّل فقرته: الذي قبله وصل إلى آخر الصفحة، وهذا يبدأ من أولها وبالشكل نفسه
            val joins = l != null && !r.a.mid && !l.a.mid && r.parts.size == 1 && l.parts.size == 1 && r.a.bold == l.a.bold && r.a.inv == l.a.inv && size(r.a.pt) == size(l.a.pt) && english == ltr(l) && r.y - l.y < step * 1.3f + 1 && !text.endsWith(":") &&
                (if (english) s.right - l.x1 < wide * .09f && r.x0 - s.left < wide * .03f else l.x0 - s.left < wide * .09f && s.right - r.x1 < wide * .03f)
            if (!joins) { flush(); val big = r.a.pt >= s.body * 1.3f; val look = if (!big) Look.BODY else if (!headed) Look.TITLE.also { headed = true } else Look.HEADING; style = ParaStyle(look = look, align = if (r.a.mid) Align.CENTER else Align.START) }
            for ((k, part) in r.parts.withIndex()) { val x = part.look; val sz = size(x.pt); val base = Fmt(bold = x.bold, ink = if (x.inv) near(x.bg) { it.light } else near(x.ink) { it.light }, face = face.takeIf { it != Face.AMIRI }, size = if (sz == style.look.size) 0 else if (style.look == Look.BODY && sz == body && body == Look.BODY.size) 0 else sz)
                if (text.isNotEmpty()) { val sep = if (k == 0) " " else "    "; text.append(sep); runs.add(sep.length, base) }
                lines[part.line].order.forEachIndexed { n, w -> val t = p.cleanText(part.line, w); if (t.isEmpty()) return@forEachIndexed; if (n > 0 && text.isNotEmpty() && !text.endsWith(" ")) { text.append(' '); runs.add(1, base) }; text.append(t); val key = "${part.line}:$w"; runs.add(t.length, if (key !in p.reviewed && Letters.doubtful(lines[part.line].words[w])) base.copy(mark = Mark.YELLOW) else base) } }
            last = r
        }
        flush(); return out
    }
    /** نص الورقة سطرًا سطرًا، للبحث عنها من القائمة. */
    fun plain(p: PageState): List<String> { val s = p.lines ?: return emptyList(); val left = s.indices.sortedBy { s[it].q[1] + s[it].q[5] }.toMutableList(); val out = ArrayList<String>(); while (left.isNotEmpty()) { val a = s[left[0]]; val y = (a.q[1] + a.q[5]) / 2; val r = left.filter { abs((s[it].q[1] + s[it].q[5]) / 2 - y) < a.height * .4f }; left.removeAll(r); out += r.sortedByDescending { s[it].q[2] }.joinToString("    ") { l -> s[l].order.joinToString(" ") { p.textOf(l, it) }.trim() } }; return out }
    private const val STEP = 1L shl 20
}
