package ly.emad.laqta

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import kotlin.math.abs

object Kit {
    const val IN = "/data/local/tmp/laqta/"
    val ins get() = InstrumentationRegistry.getInstrumentation(); val c: Context get() = ins.targetContext.applicationContext
    val dev: UiDevice by lazy { UiDevice.getInstance(ins).also { it.wakeUp(); it.executeShellCommand("wm dismiss-keyguard") } }
    val shots by lazy { File(c.getExternalFilesDir(null), "shots").apply { mkdirs() } }
    fun log(k: String, vararg kv: Any?) { val s = "LAB $k " + kv.toList().chunked(2).joinToString(" ") { "${it[0]}=${it.getOrNull(1)}" }; Log.i("LAQTA", s); File(c.getExternalFilesDir(null), "log.txt").appendText(s + "\n") }
    /** Samples are read from the app's own folder: the system's media service may not open the shell's. */
    fun uri(f: String): Uri = Uri.fromFile(File(File(c.filesDir, "in").apply { mkdirs() }, f).also { if (!it.exists()) File(IN + f).copyTo(it) })
    fun <T> main(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    fun until(sec: Int, what: String, f: () -> Boolean) { val end = SystemClock.elapsedRealtime() + sec * 1000L; while (!f()) { if (SystemClock.elapsedRealtime() > end) throw AssertionError("still waiting after $sec s: $what"); SystemClock.sleep(80) } }
    fun save(b: Bitmap, n: String) = File(shots, "$n.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
    fun shot(n: String): Bitmap { clear(); SystemClock.sleep(350); val b = ins.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); save(Bitmap.createScaledBitmap(b, 432, 432 * b.height / b.width, true), n); return b }
    fun open(i: Intent = Intent(c, MainActivity::class.java)): MainActivity {
        i.setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); val m = ins.addMonitor(MainActivity::class.java.name, null, false); c.startActivity(i)
        val a = ins.waitForMonitorWithTimeout(m, 20_000) as? MainActivity ?: throw AssertionError("the app did not open"); ins.removeMonitor(m); dev.wait(Until.hasObject(By.pkg("ly.emad.laqta")), 10_000); clear(); return a
    }
    fun clip(f: String, id: String = f.substringBefore('.')) = Media.clip(c, uri(f), Store.dir(c, "src")).copy(id = id)
    fun project(vararg k: Clip) = Project(Media.id(), "تجربة", clips = k.toList())
    /** The real reason, at the bottom of the pile. */
    fun why(t: Throwable? = Exporter.lastCause): String { var e = t ?: return ""; while (e.cause != null) e = e.cause!!; return e.toString() + e.stackTrace.take(7).joinToString("") { " < ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } }
    /** Runs the app's own export, service and all, and gives back its last word. */
    fun export(p: Project, short: Int = 540, sec: Int = 240): ExportState {
        main { Exporter.state.value = ExportState.Idle; Exporter.start(c, p, short) }; until(sec, "export") { Exporter.state.value !is ExportState.Running }
        val s = Exporter.state.value; log("export", "ms", (s as? ExportState.Done)?.ms, "bytes", (s as? ExportState.Done)?.bytes, "wh", (s as? ExportState.Done)?.let { "${it.w}x${it.h}" }, "say", (s as? ExportState.Failed)?.say, "cause", if (s is ExportState.Failed) why() else ""); return s
    }
    fun done(p: Project, short: Int = 540): Film { val s = export(p, short); if (s !is ExportState.Done) throw AssertionError("export: $s · ${why()}"); return Film(s) }
    class Film(val s: ExportState.Done) {
        val f = File(c.cacheDir, "check.mp4").also { t -> c.contentResolver.openInputStream(s.uri)!!.use { i -> t.outputStream().use { i.copyTo(it) } } }
        private val r = MediaMetadataRetriever().apply { setDataSource(f.path) }; val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); val audio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt(); val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt(); val turn = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
        fun at(t: Long, n: String? = null): Bitmap = r.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!.copy(Bitmap.Config.ARGB_8888, false).also { if (n != null) save(Bitmap.createScaledBitmap(it, 270 * it.width / maxOf(it.width, it.height), 270 * it.height / maxOf(it.width, it.height), true), n) }
        fun strip(n: String, vararg t: Long) { val b = t.map { at(it) }; val h = 240; val w = h * b[0].width / b[0].height; val o = Bitmap.createBitmap(w * b.size, h, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(o); b.forEachIndexed { i, x -> cv.drawBitmap(Bitmap.createScaledBitmap(x, w, h, true), i * w.toFloat(), 0f, null) }; save(o, n) }
        fun sound() = Media.sound(c, Uri.fromFile(f).toString(), 16000) ?: FloatArray(0)
    }
    /** Mean colour of a small patch; positions are shares of the picture. */
    fun patch(b: Bitmap, x: Float, y: Float): IntArray { val s = IntArray(3); var n = 0; for (i in -4..4) for (j in -4..4) { val p = b.getPixel((x * b.width).toInt().plus(i).coerceIn(0, b.width - 1), (y * b.height).toInt().plus(j).coerceIn(0, b.height - 1)); s[0] += Color.red(p); s[1] += Color.green(p); s[2] += Color.blue(p); n++ }; return IntArray(3) { s[it] / n } }
    fun near(want: Int, b: Bitmap, x: Float = .5f, y: Float = .5f, tol: Int = 40) { val g = patch(b, x, y); val w = intArrayOf(Color.red(want), Color.green(want), Color.blue(want)); if ((0..2).any { abs(g[it] - w[it]) > tol }) throw AssertionError("at $x,$y wanted ${w.toList()} got ${g.toList()}") }
    fun loud(x: FloatArray, a: Int, b: Int): Double { var s = 0.0; val p = (a * 16).coerceAtMost(x.size); val q = (b * 16).coerceAtMost(x.size); for (i in p until q) s += x[i] * x[i]; return Math.sqrt(s / maxOf(1, q - p)) }

    // ---- hands
    /** The test robot keeps old words of the screen in its own memory; ask it to forget them before giving up. */
    /** The slow emulator's own launcher sometimes says that it is not responding, over our screen. */
    fun clear() { for (i in 0..2) { val w = dev.findObject(By.text("Wait")) ?: return; runCatching { w.click() }; SystemClock.sleep(500) } }
    fun fresh() { clear(); if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache() } }
    fun find(t: String, sec: Int = 15): UiObject2 = run { clear(); null } ?: dev.wait(Until.findObject(By.text(t)), minOf(sec, 6) * 1000L) ?: run { fresh(); dev.wait(Until.findObject(By.text(t)), sec * 1000L) } ?: dev.wait(Until.findObject(By.desc(t)), 1500) ?: dev.findObject(By.text(Pattern.compile(".*" + Pattern.quote(t) + ".*"))) ?: throw AssertionError("«$t» is not on the screen").also { shot("missing") }
    fun has(t: String) = dev.hasObject(By.textContains(t)) || dev.hasObject(By.desc(t))
    fun tap(t: String, sec: Int = 15) { try { find(t, sec).click() } catch (e: androidx.test.uiautomator.StaleObjectException) { SystemClock.sleep(400); find(t, sec).click() }; SystemClock.sleep(350) }
    /** Brings a tile into view along its row, then taps it. */
    fun tile(t: String) { val y = dev.displayHeight; clear(); for (i in 0..11) { val o = dev.findObject(By.text(t)); try { if (o != null && o.visibleBounds.width() > 60) { o.click(); SystemClock.sleep(400); return } } catch (e: androidx.test.uiautomator.StaleObjectException) { continue }; val r = runCatching { (dev.findObject(By.text("بلا")) ?: dev.findObject(By.text("قطع")))?.visibleBounds?.centerY() }.getOrNull() ?: row; row = r; dev.swipe(dev.displayWidth / 4, r - 60, dev.displayWidth * 3 / 4, r - 60, 25); SystemClock.sleep(500) }; shot("missing"); throw AssertionError("tile «$t» is not in the row") }
    private var row = 1500
    fun type(hint: String, s: String) { tap(hint); SystemClock.sleep(300); (dev.findObject(By.focused(true)) ?: dev.findObject(By.clazz("android.widget.EditText"))).text = s; still() }
    /** The keyboard rises late on a slow emulator and moves everything: go on when the box has stopped moving. */
    fun still() { var last = -1; var same = 0; for (i in 0..16) { SystemClock.sleep(300); val y = runCatching { dev.findObject(By.clazz("android.widget.EditText"))?.visibleBounds?.top }.getOrNull() ?: 0; if (y == last) same++ else same = 0; last = y; if (same >= 5) return } }
    /** Taps, and taps once more if the first one missed because the screen moved under it. */
    fun tapFor(t: String, f: () -> Boolean) { tap(t); val end = SystemClock.elapsedRealtime() + 5000; while (!f() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(80); if (!f() && has(t)) tap(t) }
    fun send(vararg f: Uri, type: String = "video/*") = if (f.size == 1) Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, f[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(f.toList()))
}
