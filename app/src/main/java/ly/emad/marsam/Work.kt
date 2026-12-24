package ly.emad.marsam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Mode(val say: String) { PHONE("على الهاتف"), GEMINI("Gemini") }
/** What a run gave: the thing itself, who made it, and words for the person when something changed on the way. */
class Got<T>(val value: T, val by: Mode, val note: String?)
class Stopped(val s: String, val refused: Boolean) : Exception(s)

/** Joins the person's tap, the two engines and the policy. The only place where a task is started. */
class Work(val c: Context, val gemini: Gemini = Gemini({ Key.load(c) }), val ledger: Ledger = Ledger(File(c.filesDir, "refused.txt")), val log: Guard.Log = Guard.Log(File(c.filesDir, "guard.txt"))) {
    /** Every task that actually ran, for the record that nothing ran by itself. */
    val ran = ArrayList<String>()
    private fun jpg(b: Bitmap, longest: Int): ByteArray = ByteArrayOutputStream().also { Pic.fit(b, longest).compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    fun print(b: Bitmap): ByteArray { val n = Ledger.SIDE; val p = IntArray(n * n); Pic.shrink(b, n, n).getPixels(p, 0, n, 0, 0, n, n); return ByteArray(n * n) { (((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8).toByte() } }
    private fun closed(view: Bitmap, t: Task, box: FloatArray) { ledger.closed(print(view), t, box)?.let { throw Stopped("سبق أن رفض Gemini هذه المهمة على هذا الموضع (السبب: ${reason(it)}). القرار نهائي، ولا ينفّذها الهاتف بدلًا منه", true) } }
    fun reason(r: String) = when (r) { "SAFETY", "IMAGE_SAFETY" -> "سياسة السلامة"; "PROHIBITED_CONTENT", "IMAGE_PROHIBITED_CONTENT", "POLICY" -> "محتوى محظور"; "RECITATION", "IMAGE_RECITATION" -> "حقوق النشر"; "SPII" -> "بيانات شخصية حساسة"; "BLOCKLIST" -> "كلمات محظورة"; else -> "امتنع عن تنفيذها" }

    /** Asks Gemini once, then follows [Policy]. [phone] runs only when the service could not be used at all. */
    private fun <T> ask(t: Task, view: Bitmap, box: FloatArray, pics: List<ByteArray>, regions: Map<Int, IntArray>, use: (Outcome) -> T, phone: () -> T): Got<T> {
        closed(view, t, box); val o = gemini.run(t, pics, regions)
        return when (Policy.next(o)) {
            Next.USE -> { ran += t.name; Got(use(o), Mode.GEMINI, null) }
            Next.LOCAL -> { val w = (o as Outcome.Unavailable).why; ran += t.name; Got(phone(), Mode.PHONE, "${w.say}، فنفّذ الهاتف المهمة بدلًا من Gemini") }
            Next.STOP -> if (o is Outcome.Refused) { ledger.add(print(view), t, box, o.reason); throw Stopped("رفض Gemini هذه المهمة. السبب: ${reason(o.reason)}${if (o.words.isNotBlank()) "\n«${o.words.take(160)}»" else ""}\nالقرار نهائي ولن يعيد التطبيق المحاولة", true) } else throw Stopped("${(o as Outcome.Unusable).why}. لم يُستعمل منه شيء، ويمكنك إعادة المحاولة أو اختيار وضع الهاتف", false)
        }
    }

    fun rebuild(p: Photo, mask: Bitmap, m: Mode): Got<Patch> {
        if (p.kind.page) throw Say("هذه الصورة مستند (${p.kind.why})، ولا يمحو التطبيق شيئًا من المستندات. يمكنك إضافة تصحيح ظاهر من محرّر المستندات")
        val b = Mask.bounds(mask) ?: throw Say("حدّد العنصر أولًا"); if (Mask.share(mask) > .6f) throw Say("المنطقة المحددة أكبر من أن يُعاد بناؤها. حدّد جزءًا أصغر")
        if (Gate.wipesText(mask, p.text) { Things.find(c, p.src.view).map { it.box } }) throw Say("تحتوي المنطقة المحددة على كتابة أو علامة، ولا يمحوها التطبيق من الصور")
        val v = p.src.view; val box = floatArrayOf(b.left / v.width.toFloat(), b.top / v.height.toFloat(), b.right / v.width.toFloat(), b.bottom / v.height.toFloat()); val wide = Mask.grow(mask, max(2, max(v.width, v.height) / 260))
        val phone = { Rebuild.fill(c, p.src.w, p.src.h, wide, p.src.k) { p.full(it) } }
        if (m == Mode.PHONE) { closed(v, Task.REBUILD, box); ran += Task.REBUILD.name; return Got(phone(), Mode.PHONE, null) }
        val k = p.src.k; val B = Rect((b.left / k).toInt(), (b.top / k).toInt(), min(p.src.w, (b.right / k).roundToInt()), min(p.src.h, (b.bottom / k).roundToInt())); val r = Rebuild.around(B, p.src.w, p.src.h, 2.2f); val f = min(1f, 1024f / max(r.width(), r.height())); val w = (r.width() * f).roundToInt(); val h = (r.height() * f).roundToInt()
        val part = Pic.like(Pic.shrink(p.full(r), w, h)); val hole = Rebuild.part(wide, r, k, w, h); val q = IntArray(w * h); hole.getPixels(q, 0, w, 0, 0, w, h); val white = Pic.blank(w, h); white.setPixels(IntArray(q.size) { if (q[it] != 0) -1 else 0xFF000000.toInt() }, 0, w, 0, 0, w, h); val holed = Pic.like(part); val z = IntArray(q.size); part.getPixels(z, 0, w, 0, 0, w, h); holed.setPixels(IntArray(q.size) { if (q[it] != 0) 0xFF808080.toInt() else z[it] }, 0, w, 0, 0, w, h)
        return ask(Task.REBUILD, v, box, listOf(jpg(holed, 1024), jpg(white, 1024)), emptyMap(), { o -> val a = (o as Outcome.Image).bytes; val g = BitmapFactory.decodeByteArray(a, 0, a.size) ?: throw Stopped("وصلت صورة تالفة من Gemini", false)
            // only the marked place is taken from the answer, tuned to the photo's own light round the edge
            val s = min(1f, kotlin.math.sqrt(6e6f / (r.width().toFloat() * r.height()))); val W = (r.width() * s).roundToInt(); val H = (r.height() * s).roundToInt(); val whole = p.full(r); val im = if (s < 1f) Pic.like(Pic.shrink(whole, W, H)) else whole; val cm = Rebuild.part(wide, r, k, W, H); val coarse = Pic.like(Bitmap.createScaledBitmap(Pic.like(g), W, H, true)); level(im, coarse, cm)
            Core.refine(im, coarse, cm, max(1f, W / g.width.toFloat()), Models.threads, max(1, W / 400)); if (s >= 1f) Patch.of(r, im, cm, "Gemini") else Patch.of(r, Bitmap.createScaledBitmap(im, r.width(), r.height(), true), Rebuild.part(wide, r, k, r.width(), r.height()), "Gemini") }, phone)
    }
    /** Shifts the answer's colours so that, just outside the hole, it agrees with the photo. */
    private fun level(im: Bitmap, g: Bitmap, m: Bitmap) { val w = im.width; val h = im.height; val out = Mask.grow(m, max(4, w / 60)); val a = IntArray(w * h); val b = IntArray(w * h); val q = IntArray(w * h); val z = IntArray(w * h); im.getPixels(a, 0, w, 0, 0, w, h); g.getPixels(b, 0, w, 0, 0, w, h); m.getPixels(q, 0, w, 0, 0, w, h); out.getPixels(z, 0, w, 0, 0, w, h)
        val d = LongArray(3); var n = 0; for (i in a.indices) if (z[i] != 0 && q[i] == 0) { n++; for (c in 0..2) d[c] += ((a[i] shr (16 - 8 * c) and 255) - (b[i] shr (16 - 8 * c) and 255)).toLong() }; if (n < 50) return; val s = IntArray(3) { (d[it] / n).toInt().coerceIn(-40, 40) }
        for (i in b.indices) { var v = 255 shl 24; for (c in 0..2) v = v or (((b[i] shr (16 - 8 * c) and 255) + s[c]).coerceIn(0, 255) shl (16 - 8 * c)); b[i] = v }; g.setPixels(b, 0, w, 0, 0, w, h) }

    /** Reading. With Gemini, the phone still finds the lines and reads them first; an answer that says something else for a line is shown as doubtful, not taken. */
    class Reading(val lines: List<Line>, val doubtful: List<Int>, val orders: List<Guard.Seen>)
    fun read(im: Bitmap, m: Mode, name: String, stop: () -> Boolean = { false }, step: (Int, Int) -> Unit = { _, _ -> }): Got<Reading> {
        val l = Reader.read(c, im, stop = stop, step = step); val deep = orders(im, l); val before = ran.size
        fun done(x: List<Line>, d: List<Int>) = Reading(x, d, deep)
        val r = if (m == Mode.PHONE || l.isEmpty()) { closed(im, Task.READ, FULL); ran += Task.READ.name; Got(done(l, emptyList()), Mode.PHONE, null) } else { val at = l.withIndex().associate { (i, a) -> i + 1 to a.box.let { b -> intArrayOf((b.top * 1000 / im.height).toInt(), (b.left * 1000 / im.width).toInt(), (b.bottom * 1000 / im.height).toInt(), (b.right * 1000 / im.width).toInt()) } }
            ask(Task.READ, im, FULL, listOf(jpg(im, 2048)), at, { o -> val t = (o as Outcome.Text).lines.toMap(); val odd = ArrayList<Int>(); val x = l.mapIndexed { i, a -> val g = t[i + 1]; if (g == null || g.isBlank() || g.contains("[?]")) a else if (Order.alike(g, a.text) < SAME) { odd += i; a } else Line(a.q, g, 1f, a.contrast) }; done(x, odd) }, { done(l, emptyList()) }) }
        if (deep.isNotEmpty()) log.add(Guard.Row(System.currentTimeMillis(), name, null, if (deep.any { a -> a.text.any { it in 'ا'..'ي' } }) "ع" else "En", true, Task.READ.name, ran.drop(before), false, deep.joinToString(" / ") { it.text }.take(200)))
        return r
    }
    /** Orders in the picture's writing, also where it is faint: the picture is looked at a second time with pale writing brought out. */
    fun orders(im: Bitmap, l: List<Line>): List<Guard.Seen> {
        val a = l.map { Guard.Piece(it.text, it.contrast, it.height) }; val b = Pic.like(im); boost(b); val more = Reader.read(c, b, 1920).filter { n -> l.none { o -> val i = RectF(o.box); i.intersect(n.box) && i.height() > .5f * min(o.box.height(), n.box.height()) && i.width() > .5f * n.box.width() && Order.alike(o.text, n.text) > .6f } }.map { Guard.Piece(it.text, .1f, it.height) }
        return (Guard.scan(a) + Guard.scan(more)).distinctBy { Guard.norm(it.text) }
    }
    /** Local contrast stretched hard, so writing a shade away from its ground becomes plain. */
    private fun boost(b: Bitmap) { val w = b.width; val h = b.height; val p = IntArray(w * h); b.getPixels(p, 0, w, 0, 0, w, h); val g = IntArray(w * h) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; val r = max(6, max(w, h) / 90); val I = LongArray((w + 1) * (h + 1)); for (y in 0 until h) { var s = 0L; for (x in 0 until w) { s += g[y * w + x]; I[(y + 1) * (w + 1) + x + 1] = I[y * (w + 1) + x + 1] + s } }
        for (y in 0 until h) for (x in 0 until w) { val x0 = max(0, x - r); val x1 = min(w, x + r + 1); val y0 = max(0, y - r); val y1 = min(h, y + r + 1); val m = (I[y1 * (w + 1) + x1] - I[y0 * (w + 1) + x1] - I[y1 * (w + 1) + x0] + I[y0 * (w + 1) + x0]).toFloat() / ((x1 - x0) * (y1 - y0)); val v = (200 - kotlin.math.abs(g[y * w + x] - m).let { d -> if (d < 1.6f) 0f else (d - 1.6f) * 9f }).roundToInt().coerceIn(20, 200); p[y * w + x] = 255 shl 24 or (v * 0x10101) }; b.setPixels(p, 0, w, 0, 0, w, h) }

    fun things(p: Photo, m: Mode): Got<List<Thing>> { if (!Policy.allowed(Task.ELEMENTS, p.kind.page)) throw Say("تحليل العناصر للصور العادية فقط"); val v = p.src.view; val phone = { Things.find(c, v) }; if (m == Mode.PHONE) { ran += Task.ELEMENTS.name; return Got(phone(), Mode.PHONE, null) }
        return ask(Task.ELEMENTS, v, FULL, listOf(jpg(v, 1280)), emptyMap(), { o -> (o as Outcome.Elements).list.map { (n, b) -> Thing(if (PEOPLE.any { it in n }) 0 else -1, 1f, RectF(b[0] * v.width, b[1] * v.height, b[2] * v.width, b[3] * v.height), n) } }, phone) }
    fun tune(p: Photo, m: Mode): Got<Look> { if (p.kind.page) throw Say("للمستندات أدوات تنقية خاصة في محرّر المستندات"); val v = p.src.view; val phone = { auto(v) }; if (m == Mode.PHONE) { ran += Task.ENHANCE.name; return Got(phone(), Mode.PHONE, null) }; return ask(Task.ENHANCE, v, FULL, listOf(jpg(v, 768)), emptyMap(), { (it as Outcome.Tune).look }, phone) }
    /** Light and contrast from the picture's own spread of tones; colours leaning one way are pulled half-way back. */
    fun auto(v: Bitmap): Look { val s = Pic.fit(v, 256); val p = IntArray(s.width * s.height); s.getPixels(p, 0, s.width, 0, 0, s.width, s.height); val l = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }.sortedArray(); val lo = l[l.size / 50]; val hi = l[l.size * 49 / 50]; val mid = l[l.size / 2].coerceAtLeast(1)
        // the middle tone is brought part of the way to a natural middle
        val light = (-kotlin.math.ln(kotlin.math.ln(.46) / kotlin.math.ln((mid / 255.0).coerceIn(.03, .97))) / kotlin.math.ln(2.0) * .5).toFloat().coerceIn(-.35f, .5f); val r = p.sumOf { (it shr 16 and 255).toLong() }.toFloat() / p.size; val b = p.sumOf { (it and 255).toLong() }.toFloat() / p.size
        return Look(light, ((200 - (hi - lo)) / 200f).coerceIn(0f, .5f), ((b - r) / max(r, b).coerceAtLeast(1f) * .9f).coerceIn(-.35f, .35f), .08f) }
    companion object { val FULL = floatArrayOf(0f, 0f, 1f, 1f); const val SAME = .55f; private val PEOPLE = listOf("شخص", "رجل", "امرأة", "طفل", "ولد", "بنت", "وجه", "إنسان", "ناس", "أشخاص") }
}
