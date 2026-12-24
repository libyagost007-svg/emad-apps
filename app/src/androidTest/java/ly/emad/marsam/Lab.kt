package ly.emad.marsam

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.max

object Lab {
    const val IN = "/data/local/tmp/marsam/"
    val ins get() = InstrumentationRegistry.getInstrumentation(); val c: Context get() = ins.targetContext.applicationContext
    val dev: UiDevice by lazy { UiDevice.getInstance(ins).also { it.wakeUp(); it.executeShellCommand("wm dismiss-keyguard") } }
    val shots by lazy { File(c.getExternalFilesDir(null), "shots").apply { mkdirs() } }; val out by lazy { File(c.cacheDir, "lab").apply { deleteRecursively(); mkdirs() } }
    fun log(k: String, vararg kv: Any?) { val s = "LAB $k " + kv.toList().chunked(2).joinToString(" ") { "${it[0]}=${it.getOrNull(1)}" }; Log.i("MARSAM", s); File(c.getExternalFilesDir(null), "log.txt").appendText(s + "\n") }
    fun f(x: Double, n: Int = 3) = String.format(java.util.Locale.US, "%.${n}f", x)
    /** A sample, copied into the app's own folder. */
    fun file(n: String): File = File(File(c.filesDir, "in").apply { mkdirs() }, n.replace('/', '_')).also { if (!it.exists()) File(IN + n).copyTo(it) }
    fun list(d: String, end: String = ".jpg") = (File(IN + d).list() ?: emptyArray()).filter { it.endsWith(end) }.sorted().map { "$d/$it" }
    fun pic(n: String): Bitmap = BitmapFactory.decodeFile(IN + n, BitmapFactory.Options().apply { inMutable = true })!!
    fun json(n: String) = JSONObject(File(IN + n).readText())
    fun save(b: Bitmap, n: String) = File(shots, "$n.jpg").outputStream().use { Pic.fit(b, 1000).compress(Bitmap.CompressFormat.JPEG, 84, it) }
    fun px(b: Bitmap): IntArray { val s = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b; return IntArray(s.width * s.height).also { s.getPixels(it, 0, s.width, 0, 0, s.width, s.height) } }
    /** Mean and largest difference between two pictures, over the pixels [w] says yes to. */
    fun diff(a: Bitmap, b: Bitmap, w: (Int, Int) -> Boolean = { _, _ -> true }): Pair<Double, Int> { check(a.width == b.width && a.height == b.height) { "${a.width}x${a.height} ${b.width}x${b.height}" }; val x = px(a); val y = px(b); var s = 0L; var n = 0L; var m = 0; for (i in x.indices) if (w(i % a.width, i / a.width)) { n++; for (k in intArrayOf(0, 8, 16)) { val d = abs((x[i] shr k and 255) - (y[i] shr k and 255)); s += d; if (d > m) m = d } }; return s / 3.0 / max(1, n) to m }
    /** A made-up scene: sky, hills, grass with grain, a few things. No writing. */
    fun scene(w: Int, h: Int, seed: Long = 5): Bitmap { val b = Pic.blank(w, h); val cv = Canvas(b); val r = java.util.Random(seed); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * .55f, Color.rgb(70, 130, 200), Color.rgb(190, 215, 235), android.graphics.Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, w.toFloat(), h * .56f, p); p.shader = null
        for (i in 0..5) { p.color = Color.rgb(60 + 14 * i, 100 + 9 * i, 70 + 6 * i); cv.drawOval(w * (.2f * i - .3f), h * (.42f + .02f * i), w * (.2f * i + .35f), h * .9f, p) }; p.color = Color.rgb(96, 128, 58); cv.drawRect(0f, h * .6f, w.toFloat(), h.toFloat(), p)
        val z = px(b); for (i in z.indices) { val y = i / w; val k = if (y > h * .55f) 34 else 5; val d = r.nextInt(k) - k / 2; var v = 255 shl 24; for (s in intArrayOf(0, 8, 16)) v = v or ((z[i] shr s and 255) + d).coerceIn(0, 255).shl(s); z[i] = v }; b.setPixels(z, 0, w, 0, 0, w, h); return b }
    fun ball(b: Bitmap, x: Float, y: Float, r: Float, color: Int = Color.rgb(214, 40, 50)) = Canvas(b).drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.RadialGradient(x - r * .3f, y - r * .3f, r * 1.3f, Color.WHITE, color, android.graphics.Shader.TileMode.CLAMP) })
    fun disc(w: Int, h: Int, x: Float, y: Float, r: Float) = Pic.blank(w, h).also { Canvas(it).drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }) }
    fun jpeg(b: Bitmap, n: String, q: Int = 94): File = File(out, n).also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, q, it) } }
    fun photo(f: File, kind: Kind = Kind(false, "", emptyList(), null)) = Photo(Source.open(f, f.name), kind)
    /** The red band and words that every changed page carries. */
    fun marked(b: Bitmap): Boolean { var n = 0; val y = b.height - max(2, (Math.min(b.width, b.height) * .004f).toInt() + 1); for (x in 0 until b.width) { val p = b.getPixel(x, y); if (abs(Color.red(p) - 200) < 28 && abs(Color.green(p) - 30) < 34 && abs(Color.blue(p) - 40) < 34) n++ }; return n > b.width * .9 }
    fun pdf(f: File): Bitmap { val d = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY); return android.graphics.pdf.PdfRenderer(d).use { r -> r.openPage(0).use { p -> Pic.blank(p.width * 2, p.height * 2).also { it.eraseColor(Color.WHITE); p.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
    fun <T> main(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    fun until(sec: Int, what: String, f: () -> Boolean) { val end = SystemClock.elapsedRealtime() + sec * 1000L; while (!f()) { if (SystemClock.elapsedRealtime() > end) { shot("stuck"); throw AssertionError("still waiting after $sec s: $what") }; SystemClock.sleep(80) } }

    // ---- a pretend Gemini
    fun good(json: String) = 200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", "STOP").put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", json)))))).toString()
    fun image(b: Bitmap): Pair<Int, String> { val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o); return 200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", "STOP").put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/png").put("data", java.util.Base64.getEncoder().encodeToString(o.toByteArray())))))))).toString() }
    class Server(var say: (String, JSONObject) -> Pair<Int, String>) { val asked = ArrayList<Pair<String, JSONObject>>(); val keys = ArrayList<String>(); val gemini = Gemini({ "a-pretend-key" }) { u, k, b -> val j = JSONObject(b ?: "{}"); synchronized(asked) { asked += u to j; keys += k }; say(u, j) } }
    fun work(s: Server, n: String = "w${System.nanoTime()}") = Work(c, s.gemini, Ledger(File(out, "$n-refused.txt")), Guard.Log(File(out, "$n-log.txt")))

    // ---- hands
    fun clear() { for (i in 0..2) { val w = dev.findObject(By.text("Wait")) ?: return; runCatching { w.click() }; SystemClock.sleep(500) } }
    fun shot(n: String) { clear(); SystemClock.sleep(350); val b = ins.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return; File(shots, "$n.jpg").outputStream().use { Bitmap.createScaledBitmap(b, 432, 432 * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 82, it) } }
    fun open(i: Intent = Intent()): MainActivity { i.setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); val m = ins.addMonitor(MainActivity::class.java.name, null, false); c.startActivity(i); val a = ins.waitForMonitorWithTimeout(m, 20_000) as? MainActivity ?: throw AssertionError("the app did not open"); ins.removeMonitor(m); dev.wait(Until.hasObject(By.pkg("ly.emad.marsam")), 10_000); clear(); return a }
    fun send(f: File) = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f))
    fun find(t: String, sec: Int = 15): UiObject2 = run { clear(); null } ?: dev.wait(Until.findObject(By.text(t)), sec * 1000L) ?: dev.wait(Until.findObject(By.desc(t)), 1500) ?: dev.findObject(By.text(Pattern.compile(".*" + Pattern.quote(t) + ".*", Pattern.DOTALL))) ?: throw AssertionError("«$t» is not on the screen").also { shot("missing") }
    fun has(t: String) = dev.hasObject(By.textContains(t)) || dev.hasObject(By.desc(t))
    fun tap(t: String, sec: Int = 15) { try { find(t, sec).click() } catch (e: androidx.test.uiautomator.StaleObjectException) { SystemClock.sleep(400); find(t, sec).click() }; SystemClock.sleep(400) }
    fun type(s: String) { val e = dev.wait(Until.findObject(By.clazz("android.widget.EditText")), 8000) ?: throw AssertionError("no box to type in"); e.text = s; SystemClock.sleep(900) }
    /** Inside a list that scrolls up and down, its last row may show only its top. */
    private fun rolls(o: UiObject2): Boolean { var p: UiObject2? = o; for (i in 0..8) { p = runCatching { p?.parent }.getOrNull() ?: return false; if (p.isScrollable) return true }; return false }
    fun fits(n: String) { val w = dev.displayWidth; val h = dev.displayHeight; for (o in dev.findObjects(By.pkg("ly.emad.marsam").clickable(true))) { val (r, d) = try { o.visibleBounds to (o.contentDescription ?: o.text ?: o.children.firstOrNull()?.text) } catch (e: androidx.test.uiautomator.StaleObjectException) { continue }; if (r.left < 0 || r.right > w || r.top < 0 || r.bottom > h || (r.width() < 40 || r.height() < 40 && !rolls(o)) && sheets == 0 && r.left > 60 && r.right < w - 60) { shot("bad_$n"); throw AssertionError("$n: $d $r of $w x $h") } } }
}
