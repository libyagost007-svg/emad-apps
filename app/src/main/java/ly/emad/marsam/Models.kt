package ly.emad.marsam

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/** One place that opens the networks. At most one big one is open at a time, and all close when the app leaves the screen. */
object Models {
    enum class Net(val file: String, val big: Boolean) { LINES("lines", false), READER("reader", false), THINGS("things", false), LOOK("look", true), CUT("cut", false), FILL("migan", true) }
    private val open = LinkedHashMap<Net, OrtSession>()
    val threads get() = min(4, max(2, Runtime.getRuntime().availableProcessors() / 2))
    val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    @Synchronized fun <T> use(c: Context, n: Net, f: (OrtSession) -> T): T {
        if (n.big) open.keys.filter { it.big && it != n }.forEach { open.remove(it)?.close() }
        val s = open.getOrPut(n) { val b = c.assets.open("m/${n.file}.onnx").use { it.readBytes() }
            OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(threads); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); env.createSession(b, o) } }
        return f(s)
    }
    @Synchronized fun closeAll() { open.values.forEach { it.close() }; open.clear() }
    fun floats(f: FloatArray, vararg shape: Long): OnnxTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(f), shape)
    fun OnnxTensor.array(): FloatArray = floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
}
