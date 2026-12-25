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

/** The icon. It shows no page of its own: the screen under it freezes. Up to Android 16 it steps aside and calls the assistant. From Android 17 the phone gives the picture only to a call from a page in front, so a page that shows nothing makes that call and leaves. */
class Go : Activity() {
    private val h = Handler(Looper.getMainLooper()); private var called = false; private var half: (() -> Unit)? = null
    override fun onEnterAnimationComplete() { super.onEnterAnimationComplete(); if (half != null) h.postDelayed({ half?.invoke() }, 80) }
    override fun onCreate(b: Bundle?) { super.onCreate(b); val app = applicationContext
        // two quick presses are one: the second would only throw away the screen that was just frozen
        val n = intent.getIntExtra("again", 0); if (b == null && n == 0 && now() - last < 1300 || Sess.live?.shown == true) { finish(); return }; last = now(); live = this; val wait = P.wait(app) + if (intent.getBooleanExtra("tile", false)) 150 else 0; val held = Keep.held(app); val asks = P.way(app) == "ask"
        if (n > 0) seen = n; if (held && !asks) Keep.wake(app)
        // opened in half a screen all the same: the half is given back first, and only when the app under it has the whole screen again is it frozen
        val tile = intent.getBooleanExtra("tile", false); if (n == 0) { Sess.careful = tile && held && !asks; Sess.shade = tile }; if (cut() && aside(n)) return
        // from the quick settings: this page gets the screen's attention only when their panel has gone, however slow the phone is
        if (tile && n == 0 && !hasWindowFocus()) { setContentView(View(this)); free = { free = null; h.removeCallbacksAndMessages(null); go(n, 200L, held, asks) }; h.postDelayed({ free?.invoke() }, 4000) } else go(n, wait.toLong(), held, asks) }
    private var free: (() -> Unit)? = null
    override fun onWindowFocusChanged(y: Boolean) { super.onWindowFocusChanged(y); if (y) free?.invoke() }
    private fun go(n: Int, wait: Long, held: Boolean, asks: Boolean) { val app = applicationContext
        if (asks || !held) { val go = { called = true; finish(); startActivity(Intent(app, if (asks) Ask::class.java else Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }; if (n == 0) go() else { setContentView(View(this)); h.postDelayed({ if (!isFinishing) go() }, 500) }; return }
        if (Build.VERSION.SDK_INT < 37) { finish(); call(if (n > 0) 120 else wait, now(), app); return }
        window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false; setContentView(View(this)); ask(if (n > 0) 120 else wait, now()) }
    /** Asks until the frozen screen is really there: right after an update the phone can say yes and then show nothing. */
    private fun ask(ms: Long, since: Long) { h.postDelayed({ if (!isFinishing && !called) { val n = Sess.shows; if (Keep.me != null && showAssist(Bundle())) { called = true; h.postDelayed({ if (Sess.shows != n || now() - since > PATIENCE) finish() else { called = false; ask(0, since) } }, 2500) } else if (now() - since < PATIENCE) ask(100, since) else { sorry(applicationContext); finish() } } }, ms) }
    private fun cut() = isInMultiWindowMode || windowManager.let { val c = it.currentWindowMetrics.bounds; val m = it.maximumWindowMetrics.bounds; c.height() < m.height() * .92f || c.width() < m.width() * .92f }
    /** Gives the half back and comes again alone. Leaving before the split has finished opening makes the phone complain in a message over the screen, so it opens and is closed at once. */
    private fun aside(n: Int): Boolean { halves++; val app = applicationContext; val direct = Keep.held(app) && P.way(app) != "ask"; Sess.careful = direct; if (n >= 3) return false
        h.removeCallbacksAndMessages(null); free = null; setContentView(View(this)); half = { half = null; finishAndRemoveTask(); again(app, n + 1, direct) }; h.postDelayed({ half?.invoke() }, 900); return true }
    /** Put into half a screen a moment after it opened. */
    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); if (half == null && !called && !isFinishing && cut()) aside(intent.getIntExtra("again", 0)) }
    /** The split was still closing and put his app back in front of this page before it could ask: it comes again. */
    private fun lost(): Boolean { val n = intent.getIntExtra("again", 0); if (n == 0 || n > 4 || called || half != null || isFinishing) return false; called = true; val app = applicationContext; finishAndRemoveTask(); again(app, n + 1, Keep.held(app) && P.way(app) != "ask"); return true }
    override fun onPause() { super.onPause(); lost() }
    override fun onStop() { super.onStop(); val f = half; if (f != null) f() else if (!lost()) { if (!called && !isFinishing && intent.getIntExtra("again", 0) > 0) sorry(applicationContext); finish() } }
    override fun onDestroy() { if (live === this) live = null; h.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }
    companion object { @Volatile private var live: Go? = null; private var last = -9999L; private fun now() = android.os.SystemClock.uptimeMillis()
        /** The picture is here: the empty page has done its work. */
        fun leave() { live?.finish() }
        /** Right after an update or a restart the phone may still be starting the assistant: it is waited for, not missed. */
        private fun call(ms: Long, since: Long, app: android.content.Context) { val h = Handler(Looper.getMainLooper()); h.postDelayed({ val k = Keep.me; if (k != null) { val n = Sess.shows; k.call(); h.postDelayed({ if (Sess.shows == n && now() - since < PATIENCE) Keep.me?.call() }, 2500) } else if (now() - since < PATIENCE) call(80, since, app) else sorry(app) }, ms) }
        private const val PATIENCE = 14_000L
        private var seen = 0
        /** For the tests: how often it was put into half a screen. */
        @Volatile var halves = 0; private set
        /** Once more from the start, on its own and without the half. Should the phone not let it, the assistant is called directly. */
        /** Not before the split has finished closing: a page opened in the middle of that is put behind his app, and Android 14's own screen stumbled over it. Up to Android 16 no page is needed at all. */
        private const val CLOSING = 600L
        private fun again(app: android.content.Context, n: Int, direct: Boolean) { val h = Handler(Looper.getMainLooper()); seen = 0; if (direct && Build.VERSION.SDK_INT < 37) { call(CLOSING, now(), app); return }
            h.postDelayed({ runCatching { app.startActivity(Intent(app, Go::class.java).putExtra("again", n).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }; if (direct) h.postDelayed({ if (seen < n) call(0, now(), app) }, 1200) }, CLOSING) }
        /** The picture was taken while the screen was still moving: another one. */
        fun more() { val g = live; if (g != null && !g.isFinishing) { g.called = false; g.h.removeCallbacksAndMessages(null); g.ask(340, now()) } else Handler(Looper.getMainLooper()).postDelayed({ Keep.me?.call() }, 340) }
        private fun sorry(c: android.content.Context) { runCatching { android.widget.Toast.makeText(c, "لم يجهز «قَبَس» بعد. أعد المحاولة بعد لحظات.", android.widget.Toast.LENGTH_LONG).show() } } }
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
        val u = if (intent.action == Intent.ACTION_SEND) @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri) else null
        if (intent.action == Intent.ACTION_SEND) { root.setBackgroundColor(Look.NIGHT); if (u == null) note(Words.LATE) else Scene.pool.execute { val p = runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val m = maxOf(i.size.width, i.size.height); if (m > 3200) d.setTargetSize(maxOf(1, i.size.width * 3200 / m), maxOf(1, i.size.height * 3200 / m)) } }.getOrNull(); runOnUiThread { if (!isDestroyed) { if (p == null) { android.widget.Toast.makeText(this, "تعذّر فتح الصورة", android.widget.Toast.LENGTH_LONG).show(); finish() } else show(p, false) } } }; return }
        root.postDelayed({ if (!asked) { asked = true; val m = getSystemService(MediaProjectionManager::class.java); try { startActivityForResult(if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent(), 1) } catch (e: Exception) { finish() } } }, 30)
    }
    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { if (r != RESULT_OK || d == null) { close(); return }; Shoot.done = { p -> if (!isDestroyed) { if (p == null) note(Words.LATE) else if (Scene.dark(p)) note(Words.SHUT) else show(p, true) } }; startForegroundService(Intent(this, Shoot::class.java).putExtra("d", d)) }
    private fun show(p: Bitmap, whole: Boolean) { root.removeAllViews(); val v = Board(this, p, this, whole); board = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); if (whole) v.start() }
    private fun note(w: Words) { root.removeAllViews(); root.addView(Notice(this, w, this), FrameLayout.LayoutParams(-1, -1)) }
    override fun onConfigurationChanged(n: android.content.res.Configuration) { super.onConfigurationChanged(n); if (board != null && intent.action != Intent.ACTION_SEND) { val p = board!!.scene.shown; if ((root.width > root.height) == (p.width > p.height) && n.orientation == (if (p.width > p.height) 1 else 2)) close() } }
    override fun close() { finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }
    override fun go(i: Intent): Boolean = try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); if (intent.action != Intent.ACTION_SEND) close(); true } catch (e: Exception) { false }
    override fun onDestroy() { if (live === this) live = null; board?.end(); Scene.pool.execute { if (live == null && Sess.live?.shown != true) Reader.close() }; super.onDestroy() }
    companion object { @Volatile var live: Ask? = null; private set }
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
