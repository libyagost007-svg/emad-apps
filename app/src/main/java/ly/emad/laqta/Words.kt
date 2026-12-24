package ly.emad.laqta

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Our own letters in their bold cut, with the system's for anything they lack. */
fun face(c: Context, res: Int): Typeface = Typeface.CustomFallbackBuilder(FontFamily.Builder(Font.Builder(c.resources, res).setFontVariationSettings("'wght' 700").setWeight(700).build()).build()).setSystemFallback("sans-serif").build()

/** Draws a spoken line with its word movement. The same pen serves the preview, the export and the style samples. */
class Words(ctx: Context) {
    private val face: Typeface = face(ctx, R.font.alexandria)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER }

    fun bandHeight(w: Int, h: Int) = min(h, (min(w, h) * .46f).toInt())
    fun centre(l: Look, h: Int) = when (l.place) { 1 -> h * .5f; 2 -> h * .2f; else -> h * .74f }

    private fun now(line: Timeline.Line, ms: Long): Int = line.words.indexOfLast { ms >= it.a }
    /** What decides the drawing: same key, same picture. */
    fun key(line: Timeline.Line, l: Look, ms: Long): String {
        val i = now(line, ms); val since = if (i < 0) 0 else ms - line.words[i].a
        val move = when (l.style) { "lit" -> 0; "word" -> min(since, 90L) / 15; "fill" -> if (i < 0) 0 else min(since, line.words[i].b - line.words[i].a) / 33; else -> min(since, 340L) / 15 }
        return "${line.cue.id}|${line.cue.text}|${l.style}|${l.color}|$i|$move"
    }

    /** Draws into a band as wide as the frame; the band sits on the line's place. */
    fun draw(c: Canvas, w: Int, h: Int, line: Timeline.Line, l: Look, ms: Long) = draw(c, w.toFloat(), bandHeight(w, h).toFloat(), min(w, h) * .092f, line.words.map { it.t }, line.words.map { it.a }, line.words.map { it.b }, l, ms)

    fun draw(c: Canvas, w: Float, h: Float, size: Float, ws: List<String>, from: List<Long>, to: List<Long>, l: Look, ms: Long) {
        if (ws.isEmpty()) return
        val hot = COLORS.getOrElse(l.color) { COLORS[0] }; val dark = 0xFF24120E.toInt()
        val rtl = ws.joinToString("").firstOrNull { Character.isLetter(it) }?.let { Character.getDirectionality(it).toInt() in 1..2 } ?: true
        p.textSize = size; var sp = size * .3f
        // up to two rows, then smaller letters: nothing ever leaves the frame
        var rows = wrap(ws, w * .88f, sp); var guard = 0
        while ((rows.size > 2 || rows.any { width(it, ws, sp) > w * .88f }) && guard++ < 40) { p.textSize *= .93f; sp = p.textSize * .3f; rows = wrap(ws, w * .88f, sp) }
        val fs = p.textSize; val rowH = fs * 1.62f; val cur = from.indexOfLast { ms >= it }
        rows.forEachIndexed { r, row ->
            val y = h / 2 + (r - (rows.size - 1) / 2f) * rowH; val tot = width(row, ws, sp); var x = if (rtl) w / 2 + tot / 2 else w / 2 - tot / 2
            for (i in row) {
                val m = p.measureText(ws[i]); val cx = if (rtl) x - m / 2 else x + m / 2; x += (if (rtl) -1 else 1) * (m + sp)
                val t = (ms - from[i]) / 1000f; if (l.style != "lit" && l.style != "fill" && t < 0) continue
                val e = min(1f, max(0f, t / .28f)); var dy = 0f; var z = 1f; var al = 1f
                when (l.style) {
                    "word" -> al = min(1f, .25f + t / .08f)
                    "bounce" -> { dy = -abs(sin(e * PI.toFloat() * 1.5f)) * (1 - e) * fs * .7f; z = .6f + .4f * e }
                    "rise" -> { dy = (1 - e) * (1 - e) * fs * .9f; al = e }
                    "pop" -> z = if (e < .6f) e / .6f * 1.2f else 1.2f - .2f * (e - .6f) / .4f
                }
                c.save(); c.translate(cx, y + dy); c.scale(z, z); val base = -(p.ascent() + p.descent()) / 2; val lit = l.style == "lit" && i == cur
                if (lit) { p.color = hot; p.clearShadowLayer(); c.drawRoundRect(RectF(-m / 2 - fs * .2f, -fs * .72f, m / 2 + fs * .2f, fs * .72f), fs * .3f, fs * .3f, p) }
                else p.setShadowLayer(fs * .16f, 0f, fs * .04f, 0xC0000000.toInt())
                p.color = if (lit) dark else WHITE; p.alpha = (al * 255).toInt().coerceIn(0, 255); c.drawText(ws[i], 0f, base, p)
                if (l.style == "fill") { val q = ((ms - from[i]).toFloat() / max(1L, to[i] - from[i])).coerceIn(0f, 1f); p.clearShadowLayer(); if (rtl) c.clipRect(m / 2 - m * q, -fs * 1.2f, m / 2 + 1, fs * 1.2f) else c.clipRect(-m / 2 - 1, -fs * 1.2f, -m / 2 + m * q, fs * 1.2f); p.color = hot; c.drawText(ws[i], 0f, base, p) }
                c.restore()
            }
        }
        p.clearShadowLayer()
    }
    private fun width(row: List<Int>, ws: List<String>, sp: Float) = row.fold(-sp) { a, i -> a + p.measureText(ws[i]) + sp }
    private fun wrap(ws: List<String>, max: Float, sp: Float): List<List<Int>> {
        if (width(ws.indices.toList(), ws, sp) <= max) return listOf(ws.indices.toList())
        val out = ArrayList<MutableList<Int>>()
        for (i in ws.indices) { val r = out.lastOrNull(); if (r != null && width(r + i, ws, sp) <= max) r += i else out += mutableListOf(i) }
        return out
    }
    companion object {
        const val WHITE = -1
        val COLORS = intArrayOf(0xFFECD3AA.toInt(), 0xFFFF8A5C.toInt(), 0xFF9BE3C8.toInt(), 0xFFFFD84D.toInt(), 0xFFFFA9C0.toInt())
        val STYLES = listOf("lit" to "إضاءة الكلمة", "word" to "كلمة بكلمة", "bounce" to "قفزة", "rise" to "صعود", "pop" to "انبثاق", "fill" to "تلوين")
    }
}
