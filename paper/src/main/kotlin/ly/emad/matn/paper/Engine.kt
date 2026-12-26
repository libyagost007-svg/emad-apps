package ly.emad.matn.paper

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer

/** سبب رفض تغيير كلمة. */
/** UNCLEAR: لا مكان صالحًا للكلمة في الصورة. LOCKED: ورقة لا تُعدَّل صورتها. */
enum class Refusal { UNCLEAR, NO_ROOM, NO_LETTER, LOCKED }
sealed interface ChangeResult { class Done(val patch: LinePatch, val image: Bitmap) : ChangeResult; class Refused(val why: Refusal, /** أين توقف المحرّك، بالأرقام وحدها. */ val detail: String = "") : ChangeResult }
/** مواضع علامة «نسخة معدّلة». [dark] الورقة تحتها داكنة فتُكتب بلون فاتح. */
class MarkSpot(val x: Int, val y: Int, val near: Boolean, val dark: Boolean)
class MarkPlan(val spots: List<MarkSpot>, val underDark: List<Boolean>)

/** شبكتا القراءة. تُفتحان عند القراءة وتُغلقان بعدها مباشرة، فلا تبقيان في الذاكرة. */
internal class Nets(private val c: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment(); private var lines: OrtSession? = null; private var reader: OrtSession? = null
    private fun open(name: String): OrtSession { val b = c.assets.open("m/$name.onnx").use { it.readBytes() }; return OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(minOf(4, maxOf(2, Runtime.getRuntime().availableProcessors() / 2))); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); env.createSession(b, o) } }
    val alphabet: Array<String> by lazy { Json.parseToJsonElement(reader().metadata.customMetadata["alphabet"]!!).jsonArray.map { it.jsonPrimitive.content }.toTypedArray() }
    private fun reader() = reader ?: open("reader").also { reader = it }
    fun lines(b: ByteBuffer, w: Int, h: Int): FloatArray { val s = lines ?: open("lines").also { lines = it }; return OnnxTensor.createTensor(env, b.order(ByteOrder.nativeOrder()).asFloatBuffer(), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { f -> FloatArray(f.remaining()).also { f.get(it) } } } } }
    fun read(b: ByteBuffer, x: Int, w: Int, size: IntArray): FloatArray { lines?.close(); lines = null
        return OnnxTensor.createTensor(env, b.order(ByteOrder.nativeOrder()).asFloatBuffer(), longArrayOf(1, 1, 64, x.toLong())).use { a -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(w.toLong())), longArrayOf(1)).use { n -> reader().run(mapOf("image" to a, "widths" to n)).use { r ->
            val t = r[0] as OnnxTensor; val k = t.info.shape[2].toInt(); val steps = minOf((r[1] as OnnxTensor).longBuffer.get(0).toInt(), t.info.shape[1].toInt()); size[0] = steps; size[1] = k; FloatArray(steps * k).also { t.floatBuffer.get(it) } } } } }
    override fun close() { lines?.close(); reader?.close(); lines = null; reader = null }
}

/** ورقة مفتوحة للعمل. كل نداء عليها يعمل وحده، ومن أي خيط. */
class PaperEngine(context: Context, private val own: OwnFonts, flat: Bitmap) : AutoCloseable {
    private val app = context.applicationContext; private val fonts = Fonts(app, own); private var h = Native.open(flat); private val lock = Any()
    /** القفل هنا أيضًا، فلا يصل إلى الصورة أي طريق لا يمر من الشاشة. */ var locked: Guard.Kind? = null; private set
    private fun <T : List<ReadLine>?> watch(l: T): T { locked = l?.let(Guard::of); return l }
    val width = flat.width; val height = flat.height; init { check(h != 0L) { "not an ARGB picture" }; Native.faces(h, own.arabic) }
    private inner class Phone(val nets: Nets?, val asked: () -> Boolean, val say: (Int, Int) -> Unit) : Host {
        override fun lines(input: ByteBuffer, w: Int, h: Int) = nets!!.lines(input, w, h)
        override fun read(input: ByteBuffer, x: Int, w: Int, size: IntArray) = nets!!.read(input, x, w, size)
        override fun glyph(text: String, face: Int, size: Int, m: FloatArray) = fonts.draw(text, face, size, m)
        override fun stop() = asked()
        override fun step(at: Int, of: Int) = say(at, of)
    }
    /** null إذا طُلب التوقف قبل أن تنتهي. */
    fun read(stop: () -> Boolean = { false }, step: (Int, Int) -> Unit = { _, _ -> }): List<ReadLine>? = synchronized(lock) { Nets(app).use { n -> watch(Native.read(open(), Phone(n, stop, step), n.alphabet)?.let { PaperJson.decodeFromString<List<ReadLine>>(it) }) } }
    fun load(lines: List<ReadLine>) = synchronized(lock) { watch(lines); val w = lines.flatMap { it.words }; Native.load(open(), lines.flatMap { it.q + if (it.inv) 1f else 0f }.toFloatArray(), IntArray(lines.size) { lines[it].words.size }, Array(w.size) { w[it].text }, FloatArray(w.size) { w[it].sure }, w.flatMap { it.p }.toFloatArray()) }
    fun structure(stop: () -> Boolean = { false }): Structure? = synchronized(lock) { val p = Phone(null, stop) { _, _ -> }; val f = Native.family(open(), p); Native.structure(open(), p, f)?.let { PaperJson.decodeFromString<Structure>(it).copy(family = f) } }
    fun change(line: Int, words: Map<Int, Change>): ChangeResult = synchronized(lock) {
        locked?.let { return ChangeResult.Refused(Refusal.LOCKED, it.name) }
        val k = words.keys.sorted(); val r = Native.change(open(), Phone(null, { false }) { _, _ -> }, line, k.toIntArray(), Array(k.size) { words[k[it]]!!.text }, k.flatMap { words[it]!!.let { c -> listOf(c.weight, c.ink, c.size, c.up) } }.toIntArray()) ?: error("the engine stopped")
        if (r[0] != 0) return ChangeResult.Refused(Refusal.entries[r[0] - 1], Native.trace(open()))
        var i = 7 + r[5]; val shift = List(r[5]) { r[7 + it] / 100f }; val done = List(r[6]) { DoneWord(r[i], r.slice(i + 1..i + 4), r[i + 5], r[i + 6] / 1000f, r[i + 7] != 0, own.code(r[i + 5] / 2)).also { i += 8 } }
        val b = Bitmap.createBitmap(r[3], r[4], Bitmap.Config.ARGB_8888); check(Native.pixels(b)); ChangeResult.Done(LinePatch(r[1], r[2], r[3], r[4], shift, done), b)
    }
    /** خط الكلمة في الورقة، والأقرب إليه بعده. فارغ إن لم يكن في مكانها حبر، أو كانت الورقة مقفلة. */
    fun fonts(line: Int, word: Int, n: Int = 1): List<PaperFont> = synchronized(lock) { if (locked != null) return emptyList(); val v = Native.near(open(), Phone(null, { false }) { _, _ -> }, line, word, n) ?: error("the engine stopped"); List(v.size / 2) { PaperFont(own.code(v[it * 2] / 2), v[it * 2] % 2 == 1, v[it * 2 + 1] / 1000f) } }
    /** أماكن العلامة على الورقة المعدّلة. */
    fun marks(whole: Bitmap, boxes: List<List<Int>>, tw: Int, th: Int): MarkPlan = synchronized(lock) { val v = Native.spots(open(), whole, boxes.flatten().toIntArray(), tw, th) ?: error("wrong size"); val e = v.indexOfFirst2(); MarkPlan((0 until e step 4).map { MarkSpot(v[it], v[it + 1], v[it + 2] == 1, v[it + 3] == 1) }, (e + 1 until v.size).map { v[it] == 1 }) }
    private fun IntArray.indexOfFirst2(): Int { var i = 0; while (this[i] >= 0) i += 4; return i }
    private fun open(): Long { check(h != 0L) { "closed" }; return h }
    override fun close() = synchronized(lock) { if (h != 0L) Native.close(h); h = 0; fonts.close() }

    companion object {
        const val LONGEST = 3200
        /** صورة صغيرة، كالتي تصل من المحادثات، تُكبَّر إلى هذا الطول حتى مرتين ونصفًا، فلا تلتصق حروفها عند التعديل. */
        const val SHORTEST = 2400
        private fun bigger(w: Int, h: Int) = (SHORTEST.toFloat() / maxOf(w, h)).coerceIn(1f, 2.5f)
        /** زوايا الورقة كنسبة من الصورة، والثقة بها. */
        fun corners(b: Bitmap): Pair<List<Float>, Float> { val k = minOf(1f, 1200f / maxOf(b.width, b.height)); val s = if (k < 1f) scaled(b, k) else b; val v = Native.page(s); return List(8) { (v[it] / if (it % 2 == 0) s.width else s.height).coerceIn(0f, 1f) } to v[8] }
        private fun scaled(b: Bitmap, k: Float): Bitmap { var s = b; while (s.width * .5f > b.width * k) s = Bitmap.createScaledBitmap(s, s.width / 2, s.height / 2, true); return argb(Bitmap.createScaledBitmap(s, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true)) }
        fun argb(b: Bitmap): Bitmap = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
        /** يفرد الورقة. [turn] عدد الأرباع مع عقارب الساعة. */
        fun flatten(src: Bitmap, quad: List<Float>, turn: Int): Bitmap {
            val a = argb(src); val whole = quad == PageState.FULL; val out = if (whole && maxOf(a.width, a.height) <= LONGEST) { val k = bigger(a.width, a.height); if (k <= 1f) a else argb(Bitmap.createScaledBitmap(a, (a.width * k).toInt(), (a.height * k).toInt(), true)) } else { val q = FloatArray(8) { quad[it] * if (it % 2 == 0) a.width else a.height }; val s = Native.flatSize(q, a.width, a.height, LONGEST); if (minOf(s[0], s[1]) < 64) a else { val k = bigger(s[0], s[1]); val d = Bitmap.createBitmap((s[0] * k).toInt(), (s[1] * k).toInt(), Bitmap.Config.ARGB_8888); if (Native.flatten(a, q, d)) d else a } }
            return if (turn % 4 == 0) out else argb(Bitmap.createBitmap(out, 0, 0, out.width, out.height, Matrix().apply { postRotate(90f * turn) }, true))
        }
        /** عيوب الصورة التي تضعف القراءة: الظلام والاهتزاز. البعد يُعرف بعد القراءة من حجم الكلام. */
        fun flaws(flat: Bitmap): List<Flaw> { val k = 900f / maxOf(flat.width, flat.height); val s = if (k < 1f) scaled(flat, k) else flat; val w = s.width; val h = s.height; val p = IntArray(w * h); s.getPixels(p, 0, w, 0, 0, w, h); val g = IntArray(p.size) { ((p[it] shr 16 and 255) * 77 + (p[it] shr 8 and 255) * 150 + (p[it] and 255) * 29) shr 8 }; val hist = IntArray(256); for (v in g) hist[v]++; var n = 0; val mid = hist.indexOfFirst { n += it; n >= g.size / 2 }; return buildList { if (mid < 92) add(Flaw.DARK) } }
    }
}
