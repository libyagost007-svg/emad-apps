package ly.emad.qabas

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/** The second, light icon: the very same press. */
class Smart : Go()

/** The icon. It shows no page of its own: the screen under it freezes. The phone's assistant takes the picture; from Android 17 only a call from a page in front gets one, so a page that shows nothing makes that call and leaves. It never leaves without something to see: the frozen screen, the phone's own question for a picture, or the page that says what is missing. */
open class Go : Activity() {
    private val h = Handler(Looper.getMainLooper()); private var called = false; private var half: (() -> Unit)? = null; private var free: (() -> Unit)? = null; private var sign: View? = null
    private val n get() = intent.getIntExtra("again", 0)
    override fun onEnterAnimationComplete() { super.onEnterAnimationComplete(); if (half != null) h.postDelayed({ half?.invoke() }, 80) }
    override fun onCreate(b: Bundle?) { super.onCreate(b); val app = applicationContext; val tile = intent.getBooleanExtra("tile", false)
        // two quick presses are one: the second would only throw away the screen that was just frozen
        if (b == null && n == 0 && now() - last < 1300 || Sess.live?.let { it.shown && it.board != null } == true) { if (cut()) { setContentView(View(this)); called = true; half = { half = null; finishAndRemoveTask() }; h.postDelayed({ half?.invoke() }, 900) } else finish(); return }; if (n == 0) Sess.live?.let { if (it.shown) it.hide() }; last = now(); live = this; val held = Keep.held(app); val asks = P.way(app) == "ask"
        Track.add(app, (if (n == 0) "press" else "again $n") + (if (tile) " tile" else "") + (if (cut()) " half" else "") + " role=" + (if (held) 1 else 0) + " service=" + (if (Keep.me != null) 1 else 0) + (if (asks) " way=ask" else ""))
        if (n > 0) { seen = n; if (intent.getBooleanExtra("brought", false)) Sess.live?.hide() else P.back(app, true) }; if (held && !asks) Keep.wake(app); if (n == 0) { Sess.anew(); Sess.careful = tile && held && !asks; Sess.shade = tile; Sess.panel = if (!tile) 0L else if (Build.VERSION.SDK_INT < 37) 1200L else 500L }
        if (intent.getBooleanExtra("other", false)) { other("no picture"); return }
        // opened in half a screen all the same: the half is given back first, and only when the app under it has the whole screen again is it frozen
        if (cut() && split()) return
        // from the quick settings: this page gets the screen's attention only when their panel has gone, however slow the phone is
        val wait = P.wait(app) + if (tile) 150 else 0
        if (tile && n == 0 && !hasWindowFocus()) { setContentView(View(this)); free = { free = null; h.removeCallbacksAndMessages(null); go(if (Build.VERSION.SDK_INT < 37) 450L else 200L, held, asks) }; h.postDelayed({ if (free != null) { Sess.panel = 2600L; Track.add(app, "panel still open") }; free?.invoke() }, 3000) } else go(wait.toLong(), held, asks) }
    override fun onWindowFocusChanged(y: Boolean) { super.onWindowFocusChanged(y); if (y) free?.invoke() }
    private fun go(wait: Long, held: Boolean, asks: Boolean) { val app = applicationContext
        if (asks || !held) { if (n == 0) open(if (asks) Ask::class.java else Main::class.java) else { setContentView(View(this)); h.postDelayed({ if (!isFinishing) open(if (asks) Ask::class.java else Main::class.java) }, 500) }; return }
        if (Build.VERSION.SDK_INT < 37 && Keep.me != null) { finish(); call(if (n > 0) 120 else wait, app); return }
        window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false; if (sign == null) setContentView(View(this)); ask(if (n > 0) 120 else wait, now()) }
    /** The next page is opened while this one is still in front, where no phone refuses it. */
    private fun open(k: Class<*>) { called = true; half = null; h.removeCallbacksAndMessages(null); runCatching { startActivity(Intent(this, k).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }.onFailure { Track.add(applicationContext, "page refused") }; finish() }
    /** Asks until the frozen screen is really there: right after an update the phone can say yes and then show nothing. When it doesn't come, the other way takes the picture. */
    private fun ask(ms: Long, since: Long) { h.postDelayed({ if (!isFinishing && !called) { val app = applicationContext
        if (Keep.me == null) { if (now() - since > PATIENCE) other("service off") else { if (now() - since > 700) wait(true); ask(100, since) } }
        else if (sign != null) { wait(false); ask(120, since) }
        else if (Build.VERSION.SDK_INT < 37) { called = true; finish(); call(0, app) }
        else { val s = Sess.shows; Sess.asked = now(); if (showAssist(Bundle().apply { putBoolean("icon", true) })) { called = true; h.postDelayed({ if (Sess.shows != s) finish() else if (now() - since > PATIENCE) other("nothing shown") else { called = false; ask(0, since) } }, 2500) } else if (now() - since > PATIENCE) other("call refused") else ask(150, since) } } }, ms) }
    /** A small sign while the phone is still starting the assistant. It is taken away before the picture. */
    private fun wait(y: Boolean) { if (y == (sign != null)) return; if (!y) { sign = null; setContentView(View(this)); return }; val v = small("يبدأ «قَبَس»…")
        sign = v; setContentView(FrameLayout(this).apply { addView(v, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (resources.displayMetrics.density * 96).toInt() }) }) }
    private fun small(s: String): View { Look.init(this); return Look.text(this, s, 15f, Look.med, Look.PEARL).apply { background = Look.round(Look.DEEP or (0xFF shl 24), resources.displayMetrics.density * 22, Look.HAIR, 2); val p = (resources.displayMetrics.density * 18).toInt(); setPadding(p, p * 2 / 3, p, p * 2 / 3) } }
    /** The assistant gives nothing: the phone's own question for one picture works without it, and the settings page says what is wrong. */
    private fun other(why: String) { val app = applicationContext; Track.add(app, "other way: $why"); if (Keep.me == null) Main.late = true; word(app, "لم يبدأ الهاتف تشغيل المساعد، فالالتقاط هذه المرة بسؤال."); open(Ask::class.java) }
    private fun cut() = isInMultiWindowMode || windowManager.let { val c = it.currentWindowMetrics.bounds; val m = it.maximumWindowMetrics.bounds; c.height() < m.height() * .92f || c.width() < m.width() * .92f }
    /** In half a screen. Leaving it means coming back from behind, which only the running assistant may do on every phone. So whatever ends on the settings page opens it right here, in front. */
    private fun split(): Boolean { val app = applicationContext; if (P.way(app) == "ask") { if (P.back(app)) return aside(false); open(Ask::class.java); return true }; if (!Keep.held(app)) { open(Main::class.java); return true }; if (Keep.me != null) return aside(true)
        h.removeCallbacksAndMessages(null); free = null; called = true; halves++; val t = now(); wait(true); fun look() { h.postDelayed({ if (!isFinishing) { if (Keep.me != null) { called = false; if (!aside(true)) go(0, true, false) } else if (now() - t > PATIENCE) { Track.add(app, "service off, in half"); Main.late = true; open(Main::class.java) } else look() } }, 100) }; look(); return true }
    /** Gives the half back and comes again alone. Leaving before the split has finished opening makes the phone complain in a message over the screen, so it opens and is closed at once. */
    private fun aside(direct: Boolean): Boolean { halves++; val app = applicationContext; Sess.careful = direct; if (n >= 3) return false
        h.removeCallbacksAndMessages(null); free = null; sign = null; setContentView(FrameLayout(this).apply { addView(small("لحظة…"), FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER)) }); val k = n + 1; half = { half = null; closing = true; closed { again(app, k, direct) }; finishAndRemoveTask() }; h.postDelayed({ half?.invoke() }, 900); return true }
    /** Put into half a screen a moment after it opened. */
    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); if (half == null && !called && !isFinishing && cut()) split() }
    /** The split was still closing and put his app back in front of this page before it could ask: it comes again. */
    private fun lost(): Boolean { if (n == 0 || called || half != null || isFinishing) return false; called = true; val app = applicationContext; val k = n + 1; Track.add(app, "put behind"); finishAndRemoveTask(); if (n > 4) { P.back(app, false); Keep.me?.tell(Words.HALF); return true }; again(app, k, Keep.held(app) && P.way(app) != "ask"); return true }
    override fun onPause() { super.onPause(); lost() }
    override fun onStop() { super.onStop(); val f = half; if (f != null) f() else if (!lost()) finish() }
    private var closing = false
    override fun onDestroy() { if (live === this) live = null; h.removeCallbacksAndMessages(null); super.onDestroy(); if (closing) then?.run() }
    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }
    companion object { @Volatile private var live: Go? = null; private var last = -9999L; private fun now() = android.os.SystemClock.uptimeMillis(); private val ui = Handler(Looper.getMainLooper())
        /** How long the assistant is waited for before the other way is taken. */
        private const val PATIENCE = 4500L
        /** Not before the split has finished closing: a page opened in the middle of that is put behind his app, and Android 14's own screen stumbled over it. */
        private const val CLOSING = 600L
        private var seen = 0
        /** What comes when the half is really gone: the phone tells that by taking the page away, a slow one late. */
        private var then: Runnable? = null
        private fun closed(f: () -> Unit) { then?.let { ui.removeCallbacks(it) }; val r = object : Runnable { override fun run() { if (then === this) { then = null; ui.removeCallbacks(this); f() } } }; then = r; ui.postDelayed(r, 2500) }
        /** For the tests: how often it was put into half a screen, and a phone that lets no page come back from behind. */
        @Volatile var halves = 0; private set
        @Volatile var shut = false
        /** For the tests: a phone that gives no second picture. */
        @Volatile var once = false
        /** The picture is here: the empty page has done its work. */
        fun leave() { live?.finish() }
        /** The word under the question is taken away before the picture, so that it is not in it. */
        fun quiet() { word?.cancel(); word = null }
        private var word: android.widget.Toast? = null
        private fun page(app: Context, i: Intent) { if (!shut) runCatching { app.startActivity(i.setClass(app, Go::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) } }
        /** Up to Android 16: the assistant is called with no page in front. */
        private fun call(ms: Long, app: Context, tries: Int = 0) { ui.postDelayed({ val s = Sess.shows; Sess.asked = now(); Keep.me?.call(); ui.postDelayed({ if (Sess.shows == s) { if (tries == 0) call(0, app, 1) else { Track.add(app, "call without an answer"); page(app, Intent().putExtra("other", true)) } } }, 2500) }, ms) }
        /** Once more from the start, on its own and without the half. Up to Android 16 no page is needed at all. From Android 17, should the phone not let a page come back, the assistant itself comes to the front and brings it. */
        private fun again(app: Context, n: Int, direct: Boolean) { seen = 0; if (direct && Build.VERSION.SDK_INT < 37 && Keep.me != null) { call(CLOSING, app); return }
            ui.postDelayed({ page(app, Intent().putExtra("again", n)); ui.postDelayed({ if (seen < n) { Track.add(app, "return refused"); P.back(app, false); val k = Keep.me; if (direct && k != null) k.bring(n) else page(app, Intent().putExtra("again", n)) } }, 900) }, CLOSING) }
        /** The picture was taken while the screen was still moving: another one. */
        fun more() { if (once) return; val g = live; if (Build.VERSION.SDK_INT >= 37) { if (g != null && !g.isFinishing) { g.called = false; g.h.removeCallbacksAndMessages(null); g.ask(Sess.pause, now()) } else Keep.me?.let { page(it, Intent().putExtra("again", 1)) } } else ui.postDelayed({ Sess.asked = now(); Keep.me?.call() }, Sess.pause) }
        /** A word over the phone's own question. */
        fun word(app: Context, s: String) { quiet(); word = android.widget.Toast.makeText(app, s, android.widget.Toast.LENGTH_LONG).also { it.show() } } }
}

class Quick : TileService() {
    override fun onStartListening() { qsTile?.let { it.state = android.service.quicksettings.Tile.STATE_INACTIVE; it.updateTile() } }
    override fun onClick() { val i = Intent(this, Go::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("tile", true); if (isLocked) unlockAndRun { open(i) } else open(i) }
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") private fun open(i: Intent) { if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) else startActivityAndCollapse(i) }
}

/** The phone wants every assistant to name a speech service. This one hears nothing and asks for no microphone. */
class Deaf : RecognitionService() { override fun onStartListening(i: Intent?, l: Callback?) { runCatching { l?.error(SpeechRecognizer.ERROR_CLIENT) } }; override fun onCancel(l: Callback?) {}; override fun onStopListening(l: Callback?) {} }

/** The other way: the phone asks before each picture. The same page opens a picture shared from another app. */
class Ask : Activity(), Board.Host {
    private lateinit var root: FrameLayout; var board: Board? = null; private set; private var asked = false
    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; Look.init(this); root = FrameLayout(this); root.layoutDirection = View.LAYOUT_DIRECTION_RTL; setContentView(root); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false; window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        if (b != null) { finish(); return }
        if (intent.action == PASTE) { given = true; root.setBackgroundColor(Look.NIGHT); return }
        if (intent.action == PICK) { given = true; root.setBackgroundColor(Look.NIGHT); root.post { pick() }; return }
        // what an app hands out by itself: the words he marked in it, a text or a paper it shares
        val said = when (intent.action) { Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT); Intent.ACTION_SEND -> if (intent.type?.startsWith("text/") == true) intent.getCharSequenceExtra(Intent.EXTRA_TEXT) else null; else -> null }?.toString()?.trim()
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_PROCESS_TEXT) Unit else { given = true; root.setBackgroundColor(Look.NIGHT) }
        if (!said.isNullOrEmpty()) { words(said); return }
        if (intent.action == Intent.ACTION_PROCESS_TEXT || intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) { sorry("لا يوجد نص هنا"); return }
        if (intent.action == Intent.ACTION_SEND && intent.type == "application/pdf") { paper(@Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)); return }
        val u = if (intent.action == Intent.ACTION_SEND) @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri) else null
        if (intent.action == Intent.ACTION_SEND) { root.setBackgroundColor(Look.NIGHT); if (u == null) note(Words.LATE) else pictures(listOf(u)); return }
        // while the screen is still being split, Android 14 starts its own question anew and takes that for a no: it is asked when the halves stand still
        root.postDelayed({ question() }, if (isInMultiWindowMode) 1100 else 30)
    }
    private fun words(said: String) { root.post { Scene.pool.execute { val l = runCatching { Told.pages(this, said, root.width.coerceAtLeast(320), (root.height - dp(150)).toInt().coerceAtLeast(400)) }.getOrDefault(emptyList()); runOnUiThread { if (!isDestroyed) { if (l.isEmpty()) sorry("لا يوجد نص هنا") else { count = l.size; turn = { n -> show(l[n].pic, false, l[n]) }; page(0) } } } } } }
    /** What he copied in the app himself, words or a picture of its code. Android lets only the page in front look at it. */
    private var pasted = false
    override fun onWindowFocusChanged(y: Boolean) { super.onWindowFocusChanged(y); if (!y || pasted || intent.action != PASTE) return; pasted = true; val i = runCatching { getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0) }.getOrNull(); val u = i?.uri; val s = i?.text?.toString()?.trim()
        if (u != null) pictures(listOf(u)) else if (!s.isNullOrEmpty()) words(s) else sorry("لم تنسخ شيئًا بعد") }
    /** One picture or several, from the gallery or handed over: each is turned the way he left it. */
    private var shots: List<Uri> = emptyList(); private var angles = IntArray(0)
    private fun pictures(l: List<Uri>) { shots = l; angles = IntArray(l.size); count = l.size; turn = { n -> picture(n) }; page(0) }
    private fun picture(n: Int) { val u = shots[n]; val a = angles[n]; Scene.pool.execute { val p = runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val m = maxOf(i.size.width, i.size.height); if (m > 3200) d.setTargetSize(maxOf(1, i.size.width * 3200 / m), maxOf(1, i.size.height * 3200 / m)) }.let { if (a == 0) it else Bitmap.createBitmap(it, 0, 0, it.width, it.height, android.graphics.Matrix().apply { postRotate(a.toFloat()) }, true) } }.getOrNull()
        runOnUiThread { if (!isDestroyed && at == n && shots.getOrNull(n) == u && angles[n] == a) { if (p != null) { good = n; show(p, false) } else if (board != null && good in shots.indices && good != n) { say("تعذّر فتح الصورة"); at = good } else if (intent.action == PICK) { say("تعذّر فتح الصورة"); board?.end(); board = null; root.removeAllViews(); root.addView(tools(), low()) } else sorry("تعذّر فتح الصورة") } } } }
    private var good = -1; private fun say(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()
    /** The phone's own gallery page: it hands over only what he picks there, so no permission is needed. */
    fun pick() { val many = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); val own = if (Build.VERSION.SDK_INT >= 33) Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*").putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, minOf(10, android.provider.MediaStore.getPickImagesMaxLimit())) else many
        for (i in listOf(own, many)) if (runCatching { @Suppress("DEPRECATION") startActivityForResult(i, 2) }.isSuccess) return; sorry("لا يوجد تطبيق لاختيار الصور") }
    private fun picked(d: Intent?) { val l = d?.clipData?.let { k -> (0 until k.itemCount).mapNotNull { k.getItemAt(it).uri } }?.ifEmpty { null } ?: listOfNotNull(d?.data); if (l.isEmpty()) { if (board == null) close() } else { good = -1; pictures(l.take(10)) } }
    private fun low() = FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.systemBars())?.bottom ?: 0) + dp(8).toInt() }
    /** What can be done with the picture itself, at the foot of the screen: another one, a quarter turn, all its text, and the one before and after. */
    private fun tools(): View { val v = Look.row(this); v.layoutDirection = View.LAYOUT_DIRECTION_RTL; v.background = Look.round(Look.DEEP or (0xFF shl 24), dp(24), Look.HAIR, 2); v.setPadding(dp(6).toInt(), 0, dp(6).toInt(), 0); v.isClickable = true; val w = minOf(dp(78), (resources.displayMetrics.widthPixels - dp(28)) / (if (count > 1) 5 else 3)).toInt()
        fun key(l: String, res: Int, y: Boolean, go: () -> Unit) = v.addView(Look.col(this).apply { gravity = android.view.Gravity.CENTER; contentDescription = l; isClickable = y; isEnabled = y; alpha = if (y) 1f else .4f; if (y) setOnClickListener { go() }; background = Look.press(Look.round(0, dp(20)), dp(20)); addView(Look.icon(this@Ask, res, Look.PEARL), android.widget.LinearLayout.LayoutParams(dp(21).toInt(), dp(21).toInt())); addView(Look.text(this@Ask, l, 12.5f, Look.med, Look.PEARL).one().center().apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4).toInt() }) }, android.widget.LinearLayout.LayoutParams(w, dp(60).toInt()))
        if (count > 1) key("السابقة", R.drawable.s_prev, at > 0) { page(at - 1) }; key("صورة أخرى", R.drawable.i_image, true) { pick() }; key("تدوير", R.drawable.s_turn, board != null) { angles[at] = (angles[at] + 90) % 360; page(at) }; key("النص كله", R.drawable.s_all, board != null) { board?.everything() }; if (count > 1) key("التالية", R.drawable.s_next, at < count - 1) { page(at + 1) }; return v }
    private fun sorry(s: String) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); finish() }
    private fun dp(v: Int) = v * resources.displayMetrics.density
    /** Something was handed to it: a page of its own, not a frozen screen. */
    private var given = false; private var count = 1; private var at = 0; private var turn: ((Int) -> Unit)? = null; private var file: java.io.File? = null; private var book: android.graphics.pdf.PdfRenderer? = null
    /** A receipt or a statement an app exports as PDF: its pages are drawn and read like any picture. The copy it is read from is taken away at the end. */
    private fun paper(u: Uri?) { if (u == null) { sorry("تعذّر فتح الملف"); return }; Scene.pool.execute { var why = "تعذّر فتح الملف"; val r = try { val f = java.io.File.createTempFile("paper", ".pdf", cacheDir); file = f; contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }; android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)) } catch (e: SecurityException) { why = "الملف محميّ بكلمة مرور"; null } catch (e: Exception) { null }
        runOnUiThread { if (isDestroyed) { runCatching { r?.close() }; file?.delete() } else if (r == null || r.pageCount < 1) { file?.delete(); sorry(why) } else { book = r; count = r.pageCount; turn = { n -> leaf(n) }; page(0) } } } }
    private fun leaf(n: Int) { Scene.pool.execute { val b = runCatching { book!!.openPage(n).use { p -> val s = minOf(2600f / maxOf(p.width, p.height), 4f); Bitmap.createBitmap(maxOf(1, (p.width * s).toInt()), maxOf(1, (p.height * s).toInt()), Bitmap.Config.ARGB_8888).also { it.eraseColor(-1); p.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } }.getOrNull(); runOnUiThread { if (!isDestroyed && at == n) { if (b == null) sorry("تعذّر فتح الصفحة") else show(b, false) } } } }
    private fun page(n: Int) { at = n; turn?.invoke(n) }
    /** Under the page, within reach of the thumb: the one before, where he is, the next one. */
    private fun pager() { if (count < 2) return; val v = Look.row(this); v.layoutDirection = View.LAYOUT_DIRECTION_RTL; v.background = Look.round(Look.DEEP or (0xFF shl 24), dp(24), Look.HAIR, 2)
        fun key(l: String, y: Boolean, go: () -> Unit) = v.addView(Look.text(this, l, 14f, Look.med, if (y) Look.EMBER else Look.MUTED).one().center().apply { contentDescription = l; isClickable = y; if (y) setOnClickListener { go() } }, android.widget.LinearLayout.LayoutParams(dp(92).toInt(), dp(46).toInt()))
        key("السابقة", at > 0) { page(at - 1) }; v.addView(Look.text(this, "${at + 1} من $count", 14f, Look.reg, Look.PEARL).one().center(), android.widget.LinearLayout.LayoutParams(dp(82).toInt(), -2)); key("التالية", at < count - 1) { page(at + 1) }
        val low = root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.systemBars())?.bottom ?: 0; root.addView(v, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = low + dp(10).toInt() }) }
    private var turned = false; private var again = false
    private fun question() { if (asked || isFinishing) return; asked = true; turned = false; val m = getSystemService(MediaProjectionManager::class.java); try { startActivityForResult(if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent(), 1) } catch (e: Exception) { finish() } }
    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { if (q == 2) { picked(if (r == RESULT_OK) d else null); return }; if ((r != RESULT_OK || d == null) && turned && !again) { again = true; asked = false; Track.add(applicationContext, "question asked again"); root.postDelayed({ question() }, 700); return }; if (r != RESULT_OK || d == null) { close(); return }; Go.quiet(); Shoot.done = { p -> if (!isDestroyed) { if (p == null) note(Words.LATE) else if (Scene.dark(p)) shut(p, true) else if (Hear.me != null && Scene.nearly(p)) shut(p, false) else half(p).let { show(it, it === p) } } }; startForegroundService(Intent(this, Shoot::class.java).putExtra("d", d)) }
    /** Opened in half a screen on a phone that may not let a page come back: the half is kept, and the other half, with his app in it, is what is frozen here. */
    private fun half(p: Bitmap): Bitmap { val w = windowManager.currentWindowMetrics.bounds; if (!isInMultiWindowMode || w.height() > p.height * .92f && w.width() > p.width * .92f) return p; Track.add(applicationContext, "frozen in half")
        val up = w.top; val low = p.height - w.bottom; val r = if (w.width() > p.width * .92f) { if (up >= low) android.graphics.Rect(0, 0, p.width, up) else android.graphics.Rect(0, w.bottom, p.width, p.height) } else { if (w.left >= p.width - w.right) android.graphics.Rect(0, 0, w.left, p.height) else android.graphics.Rect(w.right, 0, p.width, p.height) }
        return if (r.width() < 100 || r.height() < 100) p else Bitmap.createBitmap(p, r.left, r.top, r.width(), r.height()) }
    private fun show(p: Bitmap, whole: Boolean, told: Told? = null) { held(false); board?.end(); root.removeAllViews(); val v = Board(this, p, this, whole, told); board = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); if (whole) v.start() else if (shots.isNotEmpty()) v.foot(tools()) else pager() }
    /** The app forbids pictures of itself: its words are asked for when he has allowed that. While they are fetched this page lets everything through, so that his app counts as the one on the screen. */
    private fun shut(p: Bitmap, sure: Boolean) { val e = Hear.me; if (e == null) { note(Words.SHUT); return }
        // the phone names no page that another one covers, not even with a page as clear and small as can be: for this moment this page steps behind his app
        var tries = 0
        fun answer(t: Told?, why: String) { if (isDestroyed || isFinishing) return
            if (!front || root.width < 50) { if (tries % 8 == 0) back(tries > 0, e); if (++tries > 60) { Track.add(applicationContext, "not let back"); sorry("اضغط «قَبَس» مرة أخرى"); return }; root.postDelayed({ answer(t, why) }, 50); return }
            if (!sure && (t == null || !Scene.under(p, t.rows))) half(p).let { show(it, it === p) } else if (t == null) note(if (why.startsWith("drawn")) Words.DRAWN else Words.MUTE) else { root.removeAllViews(); val v = Board(this, t.pic, this, true, t); board = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); v.start() } }
        if (!isInMultiWindowMode) { front = false; if (!moveTaskToBack(true)) front = true }; root.postDelayed({ e.listen(this, p.width, p.height) { t, why -> Track.add(applicationContext, "words: $why"); answer(t, why) } }, 90) }
    private var front = false
    override fun onResume() { super.onResume(); front = true }
    override fun onPause() { super.onPause(); front = false }
    /** In front again: by its own task, and where the phone doesn't let that happen, by the service that he turned on. */
    private fun back(other: Boolean, e: Hear) { runCatching { if (!other) getSystemService(android.app.ActivityManager::class.java).appTasks.first { it.taskInfo.taskId == taskId }.moveToFront() else e.startActivity(Intent(intent).setClass(e, Ask::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } }
    private fun note(w: Words) { root.removeAllViews(); root.addView(Notice(this, w, this), FrameLayout.LayoutParams(-1, -1)) }
    override fun onConfigurationChanged(n: android.content.res.Configuration) { super.onConfigurationChanged(n); turned = true; if (board != null && !given) { val p = board!!.scene.shown; if ((root.width > root.height) == (p.width > p.height) && n.orientation == (if (p.width > p.height) 1 else 2)) close() } }
    override fun close() { finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }
    /** Going back closes the sheet that lies over the board, and only then the page. */
    private var way: Any? = null
    override fun held(y: Boolean) { if (Build.VERSION.SDK_INT < 33 || y == (way != null)) return; if (y) way = android.window.OnBackInvokedCallback { board?.shut() }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) } else { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(way as android.window.OnBackInvokedCallback); way = null } }
    @Deprecated("") override fun onBackPressed() { if (board?.shut() != true) @Suppress("DEPRECATION") super.onBackPressed() }
    override fun go(i: Intent): Boolean = if (given && i.action == PICK) { pick(); true } else run { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    override fun run(f: () -> Unit): Boolean = try { f(); if (!given) close(); true } catch (e: Exception) { false }
    override fun onDestroy() { if (live === this) live = null; board?.end(); Scene.pool.execute { runCatching { book?.close() }; file?.delete(); if (live == null && Sess.live?.shown != true) { Reader.close(); Talk.close() } }; super.onDestroy() }
    companion object { @Volatile var live: Ask? = null; private set; const val PASTE = "ly.emad.qabas.PASTE"; const val PICK = "ly.emad.qabas.PICK"
        fun gallery(c: android.content.Context): Intent = Intent(c, Ask::class.java).setAction(PICK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
}

/** Takes one single picture after he agreed, then stops. */
class Shoot : android.app.Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("shot", "التقاط الشاشة", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "shot").setSmallIcon(R.drawable.i_full).setContentTitle("يلتقط «قَبَس» صورة واحدة").build(); val h = Handler(Looper.getMainLooper())
        try { startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION); @Suppress("DEPRECATION") val d = i!!.getParcelableExtra<Intent>("d")!!; val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, d)!!
            p.registerCallback(object : MediaProjection.Callback() {}, h); val s = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds; val w = s.width(); val e = s.height(); var got = false; var v: VirtualDisplay? = null; var r: ImageReader? = null
            fun end(b: Bitmap?) { if (got) return; got = true; v?.release(); r?.close(); runCatching { p.stop() }; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); done?.invoke(b); done = null }
            // the question itself needs a moment to leave the screen
            h.postDelayed({ try { val q = ImageReader.newInstance(w, e, PixelFormat.RGBA_8888, 2); r = q; q.setOnImageAvailableListener({ val g = it.acquireLatestImage(); if (g != null) { val a = g.planes[0]; val b = Bitmap.createBitmap(a.rowStride / a.pixelStride, e, Bitmap.Config.ARGB_8888); b.copyPixelsFromBuffer(a.buffer); g.close(); end(if (b.width == w) b else Bitmap.createBitmap(b, 0, 0, w, e)) } }, h); v = p.createVirtualDisplay("qabas", w, e, resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, q.surface, null, h) } catch (x: Exception) { end(null) } }, 900)
            // a screen that stands quite still can send no picture by itself: its surface is handed over anew
            for (z in longArrayOf(2400, 4000, 5600)) h.postDelayed({ if (!got) runCatching { val o = r?.surface; v?.surface = null; v?.surface = o } }, z)
            h.postDelayed({ end(null) }, 8000) } catch (e: Exception) { runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }; stopSelf(); done?.invoke(null); done = null }
        return START_NOT_STICKY }
    companion object { var done: ((Bitmap?) -> Unit)? = null }
}
