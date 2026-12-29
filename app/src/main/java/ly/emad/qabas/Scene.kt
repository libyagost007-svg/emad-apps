package ly.emad.qabas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** One frozen screen: its picture, what the app on it said, and the lines read so far. Reading happens off the main thread and only for what was selected. */
class Scene(private val c: Context, shown: Bitmap, private val told: Told? = null) {
    val shown: Bitmap = shown
    private val pic: Bitmap by lazy { Reader.soft(shown) }
    @Volatile var nodes: List<Node> = emptyList()
    /** Lines of writing, top to bottom; null until they are found. */
    @Volatile var rows: List<Box>? = null; private set
    @Volatile private var zones: List<Reader.Zone> = emptyList()
    /** A line for his eye, laid straight when it slopes. */
    fun strip(k: Int, b: Box): Bitmap { val z = zones.getOrNull(k); return if (z != null && z.leans) Reader.straight(pic, z) else cut(b) }
    private val raw = HashMap<Int, List<Match.Word>>(); private val lines = java.util.concurrent.ConcurrentHashMap<Int, List<Match.Word>>()
    /** The phone, account and IBAN numbers found so far, by line. */
    private val phones = java.util.concurrent.ConcurrentHashMap<Int, List<Kind.Spot>>()
    /** QR codes on the screen. */
    @Volatile var codes: List<Qr.Code> = emptyList(); private set
    /** Looks once over the whole picture for codes, beside the reading of words and never in its way: at a size where most can be read, and only when nothing is there in full size. */
    var looked = -1L; private set
    fun scan(done: () -> Unit) { val t0 = android.os.SystemClock.uptimeMillis(); if (told != null) { codes = told.codes; if (codes.isNotEmpty()) done(); return }; eyes.execute { if (over) return@execute; val l = runCatching { val m = maxOf(pic.width, pic.height); val s = if (m > 1500) 1500f / m else 1f; codes(pic, s).ifEmpty { if (s < .8f && !over) codes(pic, 1f) else emptyList() } }.getOrDefault(emptyList()); looked = android.os.SystemClock.uptimeMillis() - t0; ui.post { if (!over) { codes = l; done() } } } }
    /** Looks closer at a piece he has circled, small codes made larger. */
    fun look(b: Box, done: () -> Unit) { if (told != null) return; eyes.execute { if (over) return@execute; val l = runCatching { val z = cut(b); val m = maxOf(z.width, z.height); codes(z, if (m > 1500) 1500f / m else (900f / m).coerceIn(1f, 3f)).map { Qr.Code(it.text, Box(it.box.l + b.l, it.box.t + b.t, it.box.r + b.l, it.box.b + b.t)) } }.getOrDefault(emptyList()); ui.post { if (!over && l.isNotEmpty()) { codes = codes + l; done() } } } }
    private fun codes(p: Bitmap, s: Float): List<Qr.Code> { val z = if (s == 1f) p else Bitmap.createScaledBitmap(p, maxOf(1, (p.width * s).toInt()), maxOf(1, (p.height * s).toInt()), true); val q = IntArray(z.width * z.height); z.getPixels(q, 0, z.width, 0, 0, z.width, z.height); val kx = p.width / z.width.toFloat(); val ky = p.height / z.height.toFloat(); val l = Qr.find(q, z.width, z.height); if (z !== p) z.recycle(); return l.map { Qr.Code(it.text, Box(it.box.l * kx, it.box.t * ky, it.box.r * kx, it.box.b * ky)) } }
    @Volatile private var over = false
    @Volatile var broken: Throwable? = null

    private fun work(f: () -> Unit) { if (!over) pool.execute { if (!over) try { f() } catch (e: Throwable) { broken = e; ui.post { if (!over) fail?.invoke() } } } }
    var fail: (() -> Unit)? = null
    fun find(done: () -> Unit) = if (told != null) { told.lines.forEachIndexed { k, w -> lines[k] = w; phones[k] = Kind.spots(w) }; rows = told.rows; ui.post { if (!over) done() }; Unit } else work { val z = Reader.zones(c, pic); zones = z; rows = z.map { Box(it.left, it.top, it.right, it.bottom) }; ui.post { if (!over) done() }; Reader.warm(c) }
    /** The app's words may come after the picture; lines read before that are put beside them again. */
    fun say(n: List<Node>, done: () -> Unit) = work { nodes = n; for ((k, w) in raw) { lines[k] = settle(k, w); if (phones.containsKey(k)) note(k) }; ui.post { if (!over) done() } }
    private fun settle(k: Int, w: List<Match.Word>): List<Match.Word> { val b = rows!![k]; return Match.own(w, nodes, b.cx, b.cy) ?: w }
    /** The words read so far, line by line. */
    fun known(): List<List<Match.Word>> = lines.toSortedMap().values.toList()
    /** Reads the wanted lines, then hands all of them back in the order they were asked for. */
    fun read(want: List<Int>, done: (Map<Int, List<Match.Word>>) -> Unit) = work { val o = LinkedHashMap<Int, List<Match.Word>>()
        for (k in want) { if (over) return@work; val z = rows?.getOrNull(k) ?: continue; o[k] = lines.getOrPut(k) { val w = Reader.line(c, pic, zones[k]); raw[k] = w; settle(k, w) }; note(k) }
        ui.post { if (!over) done(o) } }
    /** A line that was read already, at once. */
    fun now(k: Int): List<Match.Word>? = lines[k]
    private var hunting = false
    fun phones(): List<Box> { val r = rows ?: return emptyList(); return phones.toSortedMap().flatMap { (k, l) -> l.map { Box(it.x0, r[k].t, it.x1, r[k].b) } } }
    fun phone(k: Int, word: Int): Kind.Spot? = phones[k]?.firstOrNull { word in it.from..it.to }
    private fun note(k: Int) { val w = lines[k] ?: return; phones[k] = Kind.spots(w) }
    /** Looks for those numbers all over the screen while he looks at it, one line at a time, so that a line he asks for never waits for more than one of these. Lines too small or too short to hold a number are left alone. */
    fun hunt(small: Float, done: () -> Unit) { if (hunting) return; hunting = true; val r = rows ?: return; if (told != null) { done(); return }; val left = ArrayDeque(r.indices.filter { r[it].h >= small && r[it].w > r[it].h * 3 })
        fun next() { val k = left.removeFirstOrNull() ?: return; if (over) return; pool.execute { if (over) return@execute; val ok = try { if (!lines.containsKey(k)) { val z = r[k]; val w = Reader.line(c, pic, zones[k]); raw[k] = w; lines[k] = settle(k, w) }; note(k); true } catch (e: Throwable) { false }; ui.post { if (!over && ok) { if (!phones[k].isNullOrEmpty()) done(); next() } } } }
        next() }
    fun cut(b: Box): Bitmap { val x = b.l.toInt().coerceIn(0, pic.width - 1); val y = b.t.toInt().coerceIn(0, pic.height - 1); return Bitmap.createBitmap(pic, x, y, (b.r.toInt() - x).coerceIn(1, pic.width - x), (b.b.toInt() - y).coerceIn(1, pic.height - y)) }
    fun end() { over = true }
    companion object {
        val pool: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "reader") }
        private val eyes: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "codes").apply { priority = Thread.MIN_PRIORITY + 1 } }
        val ui = Handler(Looper.getMainLooper())
        /** A picture that shows nothing: the app keeps its screen to itself. */
        fun dark(b: Bitmap) = black(b) >= .985f || message(b)
        /** All black but for one small message low on the screen, as the phone lays its own there. */
        private fun message(b: Bitmap): Boolean { if (black(b) < .88f) return false; val s = Bitmap.createScaledBitmap(Reader.soft(b), 54, 120, false); val y = (8 until 112).filter { y -> (2 until 52).any { x -> s.getPixel(x, y) and 0xffffff != 0 } }; return y.isNotEmpty() && y.first() >= 80 && y.last() - y.first() <= 13 }
        /** Black for the most part: a small message or the keyboard may lie over an app that keeps its screen to itself. */
        fun nearly(b: Bitmap) = black(b) >= .55f
        /** Words the app gives for a place where the picture is pure black: there the picture was kept back. */
        fun under(b: Bitmap, rows: List<Box>): Boolean { if (rows.isEmpty()) return false; val n = rows.count { r -> (1..9).all { i -> val y = (r.t + r.h * (if (i % 2 == 0) .35f else .6f)).toInt().coerceIn(0, b.height - 1); (0..12).all { k -> b.getPixel((r.l + r.w * (k + i * .1f) / 13f).toInt().coerceIn(0, b.width - 1), y) and 0xffffff == 0 } } }; return n >= rows.size * .6f }
        private fun black(b: Bitmap): Float { val s = Bitmap.createScaledBitmap(Reader.soft(b), 54, 120, false); var n = 0; for (y in 8 until 112) for (x in 2 until 52) if (s.getPixel(x, y) and 0xffffff == 0) n++; return n / (104 * 50f) }
    }
}
