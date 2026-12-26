package ly.emad.qabas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** One frozen screen: its picture, what the app on it said, and the lines read so far. Reading happens off the main thread and only for what was selected. */
class Scene(private val c: Context, shown: Bitmap) {
    val shown: Bitmap = shown
    private val pic: Bitmap by lazy { Reader.soft(shown) }
    @Volatile var nodes: List<Node> = emptyList()
    /** Lines of writing, top to bottom; null until they are found. */
    @Volatile var rows: List<Box>? = null; private set
    private val raw = HashMap<Int, List<Match.Word>>(); private val lines = HashMap<Int, List<Match.Word>>()
    @Volatile private var over = false
    @Volatile var broken: Throwable? = null

    private fun work(f: () -> Unit) { if (!over) pool.execute { if (!over) try { f() } catch (e: Throwable) { broken = e; ui.post { if (!over) fail?.invoke() } } } }
    var fail: (() -> Unit)? = null
    fun find(done: () -> Unit) = work { rows = Reader.zones(c, pic).map { Box(it.left, it.top, it.right, it.bottom) }; ui.post { if (!over) done() }; Reader.warm(c) }
    /** The app's words may come after the picture; lines read before that are put beside them again. */
    fun say(n: List<Node>, done: () -> Unit) = work { nodes = n; for ((k, w) in raw) { lines[k] = settle(k, w); if (phones.containsKey(k)) note(k) }; ui.post { if (!over) done() } }
    private fun settle(k: Int, w: List<Match.Word>): List<Match.Word> { val b = rows!![k]; return Match.own(w, nodes, b.cx, b.cy) ?: w }
    /** Reads the wanted lines, then hands all of them back in the order they were asked for. */
    fun read(want: List<Int>, done: (Map<Int, List<Match.Word>>) -> Unit) = work { val o = LinkedHashMap<Int, List<Match.Word>>()
        for (k in want) { if (over) return@work; val z = rows?.getOrNull(k) ?: continue; o[k] = lines.getOrPut(k) { val w = Reader.line(c, pic, RectF(z.l, z.t, z.r, z.b)); raw[k] = w; settle(k, w) }; note(k) }
        ui.post { if (!over) done(o) } }
    /** The phone, account and IBAN numbers found so far, by line. */
    private val phones = java.util.concurrent.ConcurrentHashMap<Int, List<Kind.Spot>>(); private var hunting = false
    fun phones(): List<Box> { val r = rows ?: return emptyList(); return phones.toSortedMap().flatMap { (k, l) -> l.map { Box(it.x0, r[k].t, it.x1, r[k].b) } } }
    fun phone(k: Int, word: Int): Kind.Spot? = phones[k]?.firstOrNull { word in it.from..it.to }
    private fun note(k: Int) { val w = lines[k] ?: return; phones[k] = Kind.spots(w) }
    /** Looks for those numbers all over the screen while he looks at it, one line at a time, so that a line he asks for never waits for more than one of these. Lines too small or too short to hold a number are left alone. */
    fun hunt(small: Float, done: () -> Unit) { if (hunting) return; hunting = true; val r = rows ?: return; val left = ArrayDeque(r.indices.filter { r[it].h >= small && r[it].w > r[it].h * 3 })
        fun next() { val k = left.removeFirstOrNull() ?: return; if (over) return; pool.execute { if (over) return@execute; val ok = try { if (k !in lines) { val z = r[k]; val w = Reader.line(c, pic, RectF(z.l, z.t, z.r, z.b)); raw[k] = w; lines[k] = settle(k, w) }; note(k); true } catch (e: Throwable) { false }; ui.post { if (!over && ok) { if (!phones[k].isNullOrEmpty()) done(); next() } } } }
        next() }
    fun cut(b: Box): Bitmap { val x = b.l.toInt().coerceIn(0, pic.width - 1); val y = b.t.toInt().coerceIn(0, pic.height - 1); return Bitmap.createBitmap(pic, x, y, (b.r.toInt() - x).coerceIn(1, pic.width - x), (b.b.toInt() - y).coerceIn(1, pic.height - y)) }
    fun end() { over = true }
    companion object {
        val pool: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "reader") }
        val ui = Handler(Looper.getMainLooper())
        /** A picture that shows nothing: the app keeps its screen to itself. */
        fun dark(b: Bitmap): Boolean { val s = Bitmap.createScaledBitmap(Reader.soft(b), 54, 120, false); var n = 0; for (y in 8 until 112) for (x in 2 until 52) if (s.getPixel(x, y) and 0xffffff == 0) n++; return n >= 104 * 50 * .985f }
    }
}
