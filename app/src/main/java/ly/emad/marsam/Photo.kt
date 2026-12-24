package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Light and colour, as four numbers from -1 to 1. Kept as numbers, applied only when shown or saved. */
data class Look(val light: Float = 0f, val contrast: Float = 0f, val warm: Float = 0f, val sat: Float = 0f) {
    val none get() = this == Look()
    val s get() = 1f + sat * if (sat > 0) .8f else 1f
    fun lut(): ByteArray { val o = ByteArray(768); for (c in 0..2) for (i in 0..255) { var v = (i / 255f).toDouble(); v = v.pow(2.0.pow(-light.toDouble())); val k = contrast * .9; v = if (k >= 0) v + (smooth(v) - v) * k else .5 + (v - .5) * (1 + k * .7); v *= when (c) { 0 -> 1 + warm * .12; 2 -> 1 - warm * .12; else -> 1.0 }; o[c * 256 + i] = (v * 255).roundToInt().coerceIn(0, 255).toByte() }; return o }
    private fun smooth(v: Double) = if (v < .5) 2 * v * v else 1 - 2 * (1 - v) * (1 - v)
}
/** One moment of the work. Undo is simply going back to an earlier one. */
class Step(val patches: List<Patch> = emptyList(), val look: Look = Look(), val crop: Rect? = null, val pasted: List<RectF> = emptyList())

class Photo(val src: Source, val kind: Kind) {
    private val past = ArrayList<Step>().apply { add(Step()) }; private var at = 0
    val now get() = past[at]; val canUndo get() = at > 0; val canRedo get() = at < past.size - 1; val changed get() = at > 0
    fun push(s: Step) { while (past.size > at + 1) past.removeAt(past.size - 1); past += s; at = past.size - 1; if (past.size > 40) { past.removeAt(1); at-- } }
    fun undo() { if (canUndo) at-- }; fun redo() { if (canRedo) at++ }
    val text get() = kind.text // in the view's pixels
    /** Full-size pixels of a part, with the changes made so far. */
    fun full(r: Rect, s: Step = now): Bitmap { val b = src.region(r); val c = Canvas(b); for (p in s.patches) if (Rect.intersects(p.at, r)) c.drawBitmap(p.cut.also { it.setColorSpace(b.colorSpace!!) }, (p.at.left - r.left).toFloat(), (p.at.top - r.top).toFloat(), null); return b }
    /** What the screen shows. */
    fun shown(s: Step = now): Bitmap { val b = Pic.like(src.view); val c = Canvas(b); val f = Paint(Paint.FILTER_BITMAP_FLAG); val k = src.k; for (p in s.patches) { p.cut.setColorSpace(b.colorSpace!!); val w = max(1, (p.at.width() * k).roundToInt()); val h = max(1, (p.at.height() * k).roundToInt()); c.drawBitmap(Pic.shrink(p.cut, w, h), null, RectF(p.at.left * k, p.at.top * k, p.at.right * k, p.at.bottom * k), f) }; if (!s.look.none) Core.tone(b, s.look.lut(), s.look.s); return b }

    /** Patches that touch are joined first, so one never undoes the edge of another. */
    fun joined(s: Step = now): List<Patch> { val left = s.patches.toMutableList(); val out = ArrayList<Patch>()
        while (left.isNotEmpty()) { val g = arrayListOf(left.removeAt(0)); val u = Rect(g[0].at); var more = true; while (more) { val n = left.filter { val q = Rect(it.at); q.inset(-32, -32); Rect.intersects(q, u) }; more = n.isNotEmpty(); g += n; left.removeAll(n); n.forEach { u.union(it.at) } }
            if (g.size == 1) { out += g[0]; continue }; val o = Pic.blank(u.width(), u.height()); o.setColorSpace(g[0].cut.colorSpace!!); val c = Canvas(o); for (p in s.patches) if (p in g) c.drawBitmap(p.cut, (p.at.left - u.left).toFloat(), (p.at.top - u.top).toFloat(), null); out += Patch(u, o, "معًا") }
        return out }
    class Saved(val file: File, val w: Int, val h: Int, val exact: Boolean, val blocks: Long, val touched: Long, val marked: Boolean)
    /**
     * The finished picture. A JPEG that only lost or gained parts keeps every untouched 8x8 block, its colour profile, its EXIF and its HDR map.
     * A page whose content was changed goes through [Mark] and nowhere else.
     */
    fun save(dir: File, png: Boolean): Saved {
        val s = now; val mark = s.pasted.isNotEmpty(); val name = src.name.substringBeforeLast('.').ifBlank { "صورة" }.take(40).replace(Regex("[\\\\/:*?\"<>|]"), " ")
        dir.mkdirs(); val o = File(dir, "$name-${java.text.SimpleDateFormat("HHmmss", java.util.Locale.US).format(java.util.Date())}.${if (png) "png" else "jpg"}")
        if (src.jpeg != null && !png && s.crop == null && !mark) {
            val j = joined(s); val t = File(dir, "part.jpg"); val st = Core.jpegPatch(src.file.path, (if (s.look.none) o else t).path, IntArray(j.size * 2) { i -> src.stored(j[i / 2].at).let { if (i % 2 == 0) it.left else it.top } }, Array(j.size) { src.lay(j[it].cut) }, Array(j.size) { src.lay(j[it].cut) })
            if (!s.look.none) { Core.jpegTone(t.path, o.path, s.look.lut(), s.look.s); t.delete() }
            return Saved(o, src.w, src.h, s.look.none, st[0], if (s.look.none) st[1] else st[0], false)
        }
        val r = s.crop ?: Rect(0, 0, src.w, src.h); if (r.width().toLong() * r.height() > 64_000_000L) throw Say("هذه الصورة كبيرة على الحفظ بهذه الصيغة. احفظها بصيغة JPEG من غير اقتصاص")
        val b = try { full(r, s) } catch (e: OutOfMemoryError) { throw Say("لا تكفي ذاكرة الهاتف لحفظ الصورة كاملة. أغلق بعض التطبيقات ثم أعد المحاولة") }; if (!s.look.none) Core.tone(b, s.look.lut(), s.look.s)
        if (mark) Mark.draw(b, s.pasted.map { p -> RectF(p.left / src.k - r.left, p.top / src.k - r.top, p.right / src.k - r.left, p.bottom / src.k - r.top) })
        o.outputStream().use { b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 97, it) }; if (!png) Save.exif(src.file, o); return Saved(o, b.width, b.height, png && s.look.none, 0, 0, mark)
    }
}

/** The work in hand is written after every step, so a closed app or a flat battery loses nothing. */
object Draft {
    private fun dir(c: Context) = File(c.filesDir, "draft")
    fun has(c: Context) = File(dir(c), "state.json").exists()
    @Synchronized fun put(c: Context, p: Photo) { runCatching { val d = dir(c); d.mkdirs(); val s = p.now; val j = JSONObject().put("name", p.src.name).put("light", s.look.light.toDouble()).put("contrast", s.look.contrast.toDouble()).put("warm", s.look.warm.toDouble()).put("sat", s.look.sat.toDouble())
        s.crop?.let { j.put("crop", JSONArray(listOf(it.left, it.top, it.right, it.bottom))) }; j.put("page", p.kind.page).put("why", p.kind.why).put("text", JSONArray(p.kind.text.map { JSONArray(listOf(it.left, it.top, it.right, it.bottom).map { v -> v.toDouble() }) })).put("pasted", JSONArray(s.pasted.map { JSONArray(listOf(it.left, it.top, it.right, it.bottom).map { v -> v.toDouble() }) }))
        val a = JSONArray(); for (q in s.patches) { val n = "p${System.identityHashCode(q)}.png"; val f = File(d, n); if (!f.exists()) f.outputStream().use { q.cut.compress(Bitmap.CompressFormat.PNG, 100, it) }; a.put(JSONObject().put("f", n).put("x", q.at.left).put("y", q.at.top).put("by", q.by).put("what", q.what)) }; j.put("patches", a)
        val src = File(d, "source"); if (p.src.file.path != src.path) p.src.file.copyTo(src, true); val t = File(d, "state.tmp"); t.writeText(j.toString()); t.renameTo(File(d, "state.json")) }.onFailure { android.util.Log.w("MARSAM", "draft", it) } }
    fun get(c: Context): Photo? = runCatching { val d = dir(c); val j = JSONObject(File(d, "state.json").readText()); val src = Source.open(File(d, "source"), j.getString("name"))
        fun rects(k: String) = j.getJSONArray(k).let { a -> List(a.length()) { a.getJSONArray(it).run { RectF(getDouble(0).toFloat(), getDouble(1).toFloat(), getDouble(2).toFloat(), getDouble(3).toFloat()) } } }
        val ps = j.getJSONArray("patches").let { a -> List(a.length()) { i -> val q = a.getJSONObject(i); val b = android.graphics.BitmapFactory.decodeFile(File(d, q.getString("f")).path).let { if (it.isMutable) it else Pic.like(it) }; Patch(Rect(q.getInt("x"), q.getInt("y"), q.getInt("x") + b.width, q.getInt("y") + b.height), b, q.getString("by"), q.getString("what")) } }
        val crop = j.optJSONArray("crop")?.let { Rect(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) }
        Photo(src, Kind(j.getBoolean("page"), j.getString("why"), rects("text"), null)).also { it.push(Step(ps, Look(j.getDouble("light").toFloat(), j.getDouble("contrast").toFloat(), j.getDouble("warm").toFloat(), j.getDouble("sat").toFloat()), crop, rects("pasted"))) } }.getOrNull()
    fun drop(c: Context) { dir(c).deleteRecursively() }
}
