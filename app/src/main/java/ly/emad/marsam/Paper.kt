package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One written change on a page. */
class Fix(val at: RectF, val before: String, val after: String)

/** A photographed or scanned page: pulled flat, evenly lit, read. Its writing is never wiped; a change is laid over it, plainly, and marks the page. */
class Paper(val src: Source, val quad: FloatArray?) {
    enum class Tone(val say: String, val mode: Int) { ORIGINAL("الأصل", -1), COLOR("ألوان", 0), GREY("رمادي", 1), INK("أبيض وأسود", 2) }
    /** Straight page before cleaning, at most [LONG] on its long side. */
    val flat: Bitmap by lazy {
        val whole = src.sized(4200)
        val q = quad ?: return@lazy whole; val z = whole.width / src.view.width.toFloat(); val Q = FloatArray(8) { q[it] * z }; val s = Core.pageSize(Q, whole.width, whole.height, LONG)
        if (s[0] < 64 || s[1] < 64) return@lazy whole; val o = Pic.blank(s[0], s[1]); if (Core.flatten(whole, Q, o)) o else whole
    }
    private val done = HashMap<Tone, Bitmap>()
    fun look(t: Tone): Bitmap = if (t == Tone.ORIGINAL) flat else synchronized(done) { done.getOrPut(t) { if (done.size > 1) done.clear(); Pic.like(flat).also { Core.clean(it, t.mode) } } }
    /** A dark card or a white-on-black sheet: evening out its «paper» would wash the writing away, so it is shown and read as it is. */
    val dark: Boolean by lazy { val s = Pic.fit(flat, 200); val p = IntArray(s.width * s.height); s.getPixels(p, 0, s.width, 0, 0, s.width, s.height); IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }.sortedArray()[p.size / 2] < 90 }
    val best get() = if (dark) Tone.ORIGINAL else Tone.COLOR
    /** The look that is read. */
    fun forReading(): Bitmap = look(best)
    var lines: List<Line>? = null
    fun read(c: Context, stop: () -> Boolean = { false }, step: (Int, Int) -> Unit = { _, _ -> }): List<Line> = lines ?: Reader.read(c, forReading(), stop = stop, step = step).also { if (!stop()) lines = it }

    /** The page as it will be saved. With any change in it, the mark is part of the picture. */
    fun final(t: Tone, fixes: List<Fix>): Bitmap { val b = Pic.like(look(t)); if (fixes.isEmpty()) return b; val c = Canvas(b)
        for (f in fixes) { val r = RectF(f.at); r.inset(-r.height() * .12f, -r.height() * .06f); c.drawRect(r, Paint().apply { color = Color.rgb(255, 243, 205) }); if (f.after.isBlank()) continue
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 20, 30); textSize = r.height() * .62f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL) }; val w = p.measureText(f.after); if (w > r.width() - 8) p.textSize *= max(.3f, (r.width() - 8) / w)
            val l = StaticLayout.Builder.obtain(f.after, 0, f.after.length, p, max(1, r.width().toInt() - 4)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(android.text.TextDirectionHeuristics.FIRSTSTRONG_RTL).setMaxLines(1).build(); c.save(); c.translate(r.left + 2, r.top + (r.height() - l.height) / 2); l.draw(c); c.restore() }
        Mark.draw(b, fixes.map { it.at }); return b }
    fun save(dir: File, t: Tone, fixes: List<Fix>, kind: String): File { dir.mkdirs(); val b = final(t, fixes); val o = File(dir, "مستند-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())}.$kind")
        when (kind) { "pdf" -> Save.pdf(listOf(b), o); "png" -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; else -> o.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) } }; return o }
    companion object { const val LONG = 3200 }
}
