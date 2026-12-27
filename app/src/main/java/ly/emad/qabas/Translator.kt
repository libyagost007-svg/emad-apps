package ly.emad.qabas

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Arabic to English and back inside the phone: the small models that Firefox translates with, one for each direction. Nothing is sent anywhere, the app has no way to do so. */
class Translator(open: (String) -> java.io.InputStream, private val dir: String, threads: Int) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment(); private val pieces = open("m/$dir/words.txt").bufferedReader().use { Pieces(it.lineSequence()) }
    private val wemb: OnnxTensor; private val enc: OrtSession; private val dec: OrtSession
    init { val b = open("m/$dir/wemb.bin").use { it.readBytes() }; val d = ByteBuffer.allocateDirect(b.size).order(ByteOrder.nativeOrder()); d.put(b); d.rewind(); wemb = OnnxTensor.createTensor(env, d, longArrayOf(b.size / DIM.toLong(), DIM.toLong()), OnnxJavaType.INT8)
        fun net(n: String) = open("m/$dir/$n.onnx").use { it.readBytes() }.let { x -> OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(threads); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); o.addExternalInitializers(mapOf("Wemb" to wemb)); env.createSession(x, o) } }
        enc = net("enc"); dec = net("dec") }
    override fun close() { enc.close(); dec.close(); wemb.close() }

    private class Hyp(val w: List<Int>, val s: Float)
    /** The best ways to say one sentence, the best first. [wide] = how many are followed at once. */
    fun say(src: String, wide: Int, stop: () -> Boolean = { false }): List<String> {
        val ids = pieces.ids(src).take(MOST) + 0; val most = minOf(MOST + 60, ids.size * 2 + 12); val done = ArrayList<Hyp>()
        OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(ids.size) { ids[it].toLong() }), longArrayOf(1, ids.size.toLong())).use { t -> enc.run(mapOf("ids" to t)).use { kv ->
            val seen = kv.associate { it.key to it.value as OnnxTensor }; var hyp = listOf(Hyp(emptyList(), 0f)); var cell = List(4) { FloatArray(DIM) }
            for (at in 0 until most) { if (stop()) return emptyList(); val n = hyp.size.toLong(); val own = ArrayList<OnnxTensor>(); val feed = HashMap<String, OnnxTensor>(seen)
                fun put(k: String, v: OnnxTensor) { feed[k] = v; own += v }
                put("ids", OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(hyp.size) { hyp[it].w.lastOrNull()?.toLong() ?: 0L }), longArrayOf(n, 1))); put("go", OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(if (at == 0) 0f else 1f)), longArrayOf())); put("at", OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(at.toLong())), longArrayOf(1)))
                for (k in 0 until 4) put("c${k + 1}", OnnxTensor.createTensor(env, FloatBuffer.wrap(cell[k]), longArrayOf(n, 1, DIM.toLong())))
                try { dec.run(feed).use { r -> val p = (r.get("p").get() as OnnxTensor).floatBuffer; val w = (r.get("w").get() as OnnxTensor).longBuffer; val all = ArrayList<Triple<Float, Int, Int>>(); for (j in hyp.indices) for (k in 0 until TOP) { val v = w.get(j * TOP + k).toInt(); if (v != 1) all += Triple(hyp[j].s + p.get(j * TOP + k), j, v) }; all.sortByDescending { it.first }
                    val next = ArrayList<Hyp>(); val from = ArrayList<Int>(); for ((s, j, v) in all) { if (v == 0) { done += Hyp(hyp[j].w, s / (hyp[j].w.size + 1)); if (wide == 1) break } else { next += Hyp(hyp[j].w + v, s); from += j; if (next.size >= wide) break } }
                    hyp = next; if (done.size < wide && next.isNotEmpty()) cell = List(4) { k -> val b = (r.get("d${k + 1}").get() as OnnxTensor).floatBuffer; FloatArray(DIM * from.size).also { o -> from.forEachIndexed { i, j -> b.position(j * DIM); b.get(o, i * DIM, DIM) } } } } } finally { own.forEach { it.close() } }
                if (done.size >= wide || hyp.isEmpty()) break }
            if (done.isEmpty()) hyp.forEach { done += Hyp(it.w, it.s / maxOf(1, it.w.size)) } } }
        return done.sortedByDescending { it.s }.map { pieces.text(it.w) }.filter { it.isNotEmpty() }.distinct() }
    companion object { private const val DIM = 384; private const val TOP = 6; private const val MOST = 180 }
}
