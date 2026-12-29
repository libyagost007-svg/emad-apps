package ly.emad.qabas

import android.app.KeyguardManager
import android.app.assist.AssistStructure
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/** The way that needs no question each time: the app is the phone's digital assistant, and the phone itself hands it the picture and the words of the screen when he calls it. Nothing runs in between. */
class Keep : VoiceInteractionService() {
    override fun onReady() { super.onReady(); me = this; Main.late = false; Track.add(this, "service started"); Main.live?.let { m -> m.runOnUiThread { m.again() } }
        // he has just chosen it on the phone's own page: back to the page that says what is next
        val t = P.sent(this); if (t > 0) { P.sent(this, 0); if (System.currentTimeMillis() - t in 0..180_000) runCatching { startActivity(Intent(this, Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    override fun onShutdown() { me = null; Track.add(this, "service stopped by the phone"); super.onShutdown() }
    override fun onDestroy() { me = null; super.onDestroy() }
    fun call() { showSession(Bundle().apply { putBoolean("icon", true) }, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
    /** Comes to the front with nothing on it, and opens the page that calls: an assistant that is showing may always do that. */
    fun bring(n: Int) { showSession(Bundle().apply { putInt("bring", n) }, 0) }
    /** The last good picture that was put aside, when no better one came. */
    fun last() { showSession(Bundle().apply { putBoolean("last", true) }, 0) }
    fun tell(w: Words) { showSession(Bundle().apply { putString("tell", w.name) }, 0) }
    companion object {
        @Volatile var me: Keep? = null; private set
        private var woken = -99_999L; private val ui = android.os.Handler(android.os.Looper.getMainLooper())
        /** After an update of the app Android 17 now and then leaves the assistant switched off, though it is still the chosen one, until a restart. A word that this very part of the app has changed makes the phone start it again. Nothing is done while it runs. */
        fun wake(c: Context) { val app = c.applicationContext; if (me == null) ui.postDelayed({ val t = android.os.SystemClock.uptimeMillis(); if (me == null && t - woken > 60_000 && runCatching { held(app) }.getOrDefault(false)) { woken = t; Track.add(app, "service woken"); val n = android.content.ComponentName(app, Keep::class.java); val p = app.packageManager
            runCatching { p.setComponentEnabledSetting(n, if (p.getComponentEnabledSetting(n) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP) } } }, 2500) }
        fun held(c: Context) = c.getSystemService(RoleManager::class.java).let { it.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && it.isRoleHeld(RoleManager.ROLE_ASSISTANT) }
        /** Whether the phone's own setting names this app as the assistant that runs. */
        fun active(c: Context) = runCatching { isActiveService(c, android.content.ComponentName(c, Keep::class.java)) }.getOrNull()
        /** From Android 17 the phone asks once whether the assistant may see the screen. true / false, or null where there is no such question. */
        fun sees(c: Context): Boolean? = if (Build.VERSION.SDK_INT < 37) null else runCatching { val k = Class.forName("android.app.voiceinteraction.VoiceInteractionManager"); k.getMethod("canReadScreenContext").invoke(c.getSystemService(k)) as Boolean || listOf("assist_screenshot_enabled", "assist_structure_enabled").all { android.provider.Settings.Secure.getInt(c.contentResolver, it, 0) == 1 } }.getOrNull()
        /** The phone's own switch for giving the assistant a picture. */
        fun off(c: Context) = runCatching { android.provider.Settings.Secure.getInt(c.contentResolver, "assist_screenshot_enabled", 1) == 0 }.getOrDefault(false)
        fun ask(c: Context): Intent? = runCatching { val k = Class.forName("android.app.voiceinteraction.VoiceInteractionManager"); k.getMethod("createRequestReadScreenContextIntent").invoke(c.getSystemService(k)) as Intent }.getOrNull()
    }
}

/** Runs once, right after an update. */
class Fresh : android.content.BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED || Keep.me != null) return; val r = goAsync(); Keep.wake(c); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ r.finish() }, 6000) } }

class Sessions : VoiceInteractionSessionService() { override fun onNewSession(a: Bundle?): VoiceInteractionSession = Sess(this) }

/** The frozen screen, laid over whatever app he is in. */
class Sess(c: Context) : VoiceInteractionSession(c), Board.Host {
    private lateinit var root: FrameLayout; var board: Board? = null; private set; var shown = false; private set
    private var nodes: List<Node> = emptyList(); private var blocked = false
    /** Nothing on it yet: neither a picture nor a word. */
    val empty get() = board == null && (!::root.isInitialized || root.childCount == 0)
    private val late: Runnable = Runnable { if (empty && shown) best() }
    private var brought = false
    /** The time is up: the best picture there is, however it came out, and with none at all the phone's own question for one. */
    private fun best() { val k = kept ?: rough; kept = null; rough = null; calm(); if (k != null) { Track.add(context, "no better picture"); frozen(k) } else if (Keep.sees(context) == false) say(Words.SEES) else if (Keep.off(context)) say(Words.OFF) else if (brought) say(Words.HALF) else asked("no picture") }
    private fun asked(why: String) { Track.add(context, "asks instead: $why"); Go.leave(); Go.word(context.applicationContext, "لم تصل صورة الشاشة، فالالتقاط هذه المرة بسؤال."); runCatching { startAssistantActivity(Intent(context, Ask::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }.onSuccess { root.postDelayed({ if (empty) hide() }, 400) }.onFailure { Track.add(context, "question refused"); say(Words.LATE) } }
    /** While nothing is on it, this window is clear and leaves the screen's attention where it was: a picture taken through it shows his app, and the page that called can call again. */
    private fun focus(y: Boolean) { window.window?.let { if (solid) it.setFormat(android.graphics.PixelFormat.OPAQUE) else if (!y) it.setFormat(android.graphics.PixelFormat.TRANSLUCENT); if (y) it.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) else it.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) } }
    init { setTheme(R.style.Clear) }
    override fun onCreate() { super.onCreate(); live = this; Look.init(context); window.window?.let { w -> w.setDecorFitsSystemWindows(false); w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0)); w.setFormat(android.graphics.PixelFormat.TRANSLUCENT); w.attributes = w.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; it.title = "qabas-board" }; w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING); w.statusBarColor = 0; w.navigationBarColor = 0; w.isNavigationBarContrastEnforced = false } }
    override fun onCreateContentView(): View = FrameLayout(context).also { root = it; it.layoutDirection = View.LAYOUT_DIRECTION_RTL }
    override fun onComputeInsets(o: Insets) { super.onComputeInsets(o); o.contentInsets.set(0, 0, 0, 0); o.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME }
    override fun onShow(a: Bundle?, f: Int) {
        super.onShow(a, f)
        // a second call, made while a slow phone was still answering the first: what is already there stays, or the picture would be of this very window
        if (shown && !empty && a?.getBoolean("icon") == true) { shows++; Track.add(context, "second answer ignored"); return }
        ui.removeCallbacks(net); clear(); focus(false); shown = true; var p: View? = root; while (p != null) { p.defaultFocusHighlightEnabled = false; p = p.parent as? View }; setKeepAwake(false); val first = tries == 0; if (first) { kept?.recycle(); kept = null; rough?.recycle(); rough = null }
        if (a?.getBoolean("last") == true) { Go.leave(); best(); return }
        a?.getString("tell")?.let { Track.add(context, "says $it"); say(Words.valueOf(it)); return }
        val n = a?.getInt("bring", 0) ?: 0; brought = n > 0; if (n > 0) { Track.add(context, "assistant brings the page"); runCatching { startAssistantActivity(Intent(context, Go::class.java).putExtra("again", n).putExtra("brought", true)) }.onFailure { Track.add(context, "refused too") }; root.postDelayed(late, 3500); return }
        shows++; Track.add(context, "shown flags=$f")
        // over the lock screen nothing is taken
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) { say(Words.LOCKED); return }
        if (f and SHOW_WITH_SCREENSHOT == 0) { say(if (Keep.sees(context) == false) Words.SEES else Words.OFF); return }
        // with the phone's switch off no picture will come: that is said soon, otherwise the picture gets its time
        root.postDelayed(late, if (Keep.off(context) || Keep.sees(context) == false) 900 else if (first) 4000 else patience)
    }
    override fun onHandleScreenshot(b: Bitmap?) { if (b == null) Go.leave(); root.removeCallbacks(late); if (!shown || root.childCount > 0) return; if (b == null) { calm(); Track.add(context, "empty picture"); say(if (Keep.sees(context) == false) Words.SEES else Words.OFF); return }; // the phone's own copy lives on the graphics chip: one plain copy is taken and that one is given back at once
        var s = Reader.soft(b); if (s !== b) b.recycle(); if (blind > 0) { blind--; s = Bitmap.createBitmap(s.width, s.height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt()) } }
        lag = (android.os.SystemClock.uptimeMillis() - asked).coerceIn(0, 4000); val none = nothing(s)
        // not even the clock on it: that is no picture of a screen, so another one is taken
        if (none) careful = true else if (!careful) Go.leave()
        // should no better one come in time, the best of those before is shown
        if (careful) { if (moving(s)) { Track.add(context, "picture put aside: " + (if (none) "black" else if (half) "half" else "moving") + ", came in $lag ms"); if (none) s.recycle() else if (half) { rough?.recycle(); rough = s } else { kept?.recycle(); kept = s }; if (shade) runCatching { closeSystemDialogs() }; Go.more(); ui.removeCallbacks(net); ui.postDelayed(net, patience); return }; Go.leave() }
        ui.removeCallbacks(net); kept?.recycle(); kept = null; rough?.recycle(); rough = null; if (none) asked("black") else frozen(s) }
    private fun frozen(s: Bitmap) { Go.leave(); if (blocked || Scene.dark(s)) { Track.add(context, "protected screen"); shut(s, true); return }; if (Hear.me != null && Scene.nearly(s)) { shut(s, false); return }; plain(s) }
    private fun plain(s: Bitmap) { Track.add(context, "frozen after $aside, came in $lag ms"); focus(true)
        val v = Board(context, s, this); board = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); v.start(); if (nodes.isNotEmpty()) v.say(nodes) }
    /** The app forbids pictures of itself: its words are asked for when he has allowed that. While they are fetched this clear window lets everything through, so that his app counts as the one on the screen. */
    private fun shut(s: Bitmap, sure: Boolean) { val e = Hear.me; if (e == null) { say(Words.SHUT); return }; val me = ++ear; val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; window.window?.addFlags(f)
        root.postDelayed({ e.listen(context, s.width, s.height) { t, why -> if (me == ear && shown && empty) { window.window?.clearFlags(f); Track.add(context, "words: $why"); if (!sure && (t == null || !Scene.under(s, t.rows))) plain(s) else if (t == null) say(if (why.startsWith("drawn")) Words.DRAWN else Words.MUTE) else { focus(true); val v = Board(context, t.pic, this, true, t); board = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); v.start() } } } }, 60) }
    private var ear = 0
    override fun onHandleAssist(s: AssistState) { s.assistContent?.let { handed = it }; val t = s.assistStructure ?: return; if (t.activityComponent?.packageName == context.packageName && t.activityComponent.className.endsWith(".Go")) return; val o = ArrayList<Node>(); var shut = false
        fun walk(n: AssistStructure.ViewNode, x: Float, y: Float, d: Int) { if (n.isAssistBlocked) { shut = true; return }; if (n.visibility != View.VISIBLE || d > 200 || o.size > 3000) return; val l = x + n.left; val u = y + n.top; val q = n.text; if (!q.isNullOrBlank() && n.width > 0 && n.height > 0) o += Node(q.toString().take(6000), l, u, l + n.width, u + n.height); for (i in 0 until n.childCount) walk(n.getChildAt(i), l - n.scrollX, u - n.scrollY, d + 1) }
        for (i in 0 until t.windowNodeCount) { val w = t.getWindowNodeAt(i); runCatching { walk(w.rootViewNode, w.left.toFloat(), w.top.toFloat(), 0) } }
        if (shut && o.isEmpty()) blocked = true; if (!shown) return
        if (board?.spoken == true) return; nodes = nodes + o; if (blocked && nodes.isEmpty() && board == null && root.childCount == 0) return; board?.say(nodes) }
    private fun say(w: Words) { Go.leave(); focus(true); root.removeAllViews(); root.addView(Notice(context, w, this), FrameLayout.LayoutParams(-1, -1)) }
    private fun clear() { ear++; window.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE); root.removeCallbacks(late); board?.end(); board = null; nodes = emptyList(); blocked = false; root.removeAllViews() }
    override fun onHide() { shown = false; clear(); Scene.pool.execute { if (!shown) { Reader.close(); Talk.close() } }; super.onHide() }
    override fun onDestroy() { if (live === this) live = null; board?.end(); super.onDestroy() }
    override fun onBackPressed() { if (board?.shut() != true) hide() }
    override fun onCloseSystemDialogs() { if (!empty) hide() }
    override fun onConfigurationChanged(n: android.content.res.Configuration) { super.onConfigurationChanged(n); if (shown && board != null) { val s = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds; val p = board!!.scene.shown; if ((s.width() > s.height()) != (p.width > p.height)) hide() } }
    override fun close() = hide()
    override fun go(i: Intent): Boolean = run { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    override fun run(f: () -> Unit): Boolean = try { f(); hide(); true } catch (e: Exception) { false }
    companion object { @Volatile var live: Sess? = null; private set
        /** What the app in front told the assistant about its page, of its own accord. */
        @Volatile var handed: android.app.assist.AssistContent? = null
        /** After half a screen: a picture counts only when the screen stands still and no half of it is empty. */
        @Volatile var careful = false
        /** Called from the quick settings: their panel is asked to close before the picture that counts. */
        @Volatile var shade = false; private var blacks = 0
        /** How long the next picture waits. */
        val pause get() = if (blacks > 0) 250L * blacks else 340L
        /** When the last picture was asked for, and how long it took: a fast phone is not made to wait for what a slow one needs. */
        @Volatile var asked = 0L; private var lag = 0L; private val patience get() = pause + (lag * 5).coerceIn(900, 3400)
        private var rough: Bitmap? = null
        /** For the tests: so many pictures come black, and a window that is not clear while it is empty. */
        @Volatile var blind = 0
        @Volatile var solid = false
        private fun nothing(s: Bitmap): Boolean { val q = IntArray(54 * 120); Bitmap.createScaledBitmap(s, 54, 120, true).getPixels(q, 0, 54, 0, 0, 54, 120); return (1 until 116).all { y -> (2 until 52).all { q[y * 54 + it] and 0xF8F8F8 == 0 } } }
        /** Their panel stands as still as a page does, and this page can get the screen's attention before it has gone: so long after the first picture two alike prove nothing. */
        @Volatile var panel = 0L; private var half = false; private var kept: Bitmap? = null; private val ui = android.os.Handler(android.os.Looper.getMainLooper()); private val net = Runnable { val l = live; if (l?.shown != true) Keep.me?.last() else if (l.empty) l.best() }
        private var before: IntArray? = null; private var tries = 0
        /** For the tests: how many pictures were put aside the last time. */
        @Volatile var aside = 0; private set
        private var since = 0L; private var slow = 0L
        /** A new press: nothing of the last one counts. */
        fun anew() { calm(); ui.removeCallbacks(net) }
        private fun calm() { careful = false; before = null; tries = 0; blacks = 0 }
        /** Two pictures exactly alike, or a video going on in a screen that has long come to rest. A half that is still black is waited for a little longer. */
        private fun moving(s: Bitmap): Boolean { val w = 270; val h = 600; val q = IntArray(w * h); Bitmap.createScaledBitmap(s, w, h, true).getPixels(q, 0, w, 0, 0, w, h); for (i in q.indices) q[i] = ((q[i] shr 16 and 255) + (q[i] shr 8 and 255) + (q[i] and 255)) / 3
            val t = android.os.SystemClock.uptimeMillis(); slow = if (tries == 0) lag else maxOf(slow, lag); if (tries == 0) since = t
            val p = before; val same = p != null && (w * h / 16 until w * h).count { kotlin.math.abs(p[it] - q[it]) > 10 } < w * h / 500
            // the very edge doesn't count: an empty window of this app has a thin bright line round it
            fun dark(a: Int, e: Int) = (a until e).all { y -> (w * 4 / 100 until w * 96 / 100).all { q[y * w + it] < 7 } }
            val empty = dark(h * 62 / 100, h * 96 / 100) || dark(h * 6 / 100, h * 40 / 100) || Veil.on(q, w, h)
            if (dark(h * 6 / 100, h * 96 / 100) ) { if (blacks < 2) { blacks++; tries++; before = null; half = true; return true }; careful = false; panel = 0L; before = null; aside = tries; tries = 0; blacks = 0; return false }
            // after half a screen the phone itself has said that the half is gone: where pictures come fast, the first whole one is his screen
            if (tries == 0 && !shade && !empty && lag < 450) { careful = false; aside = 0; blacks = 0; return false }
            // a phone that is slow with pictures is slow with closing its panel too: it can stand there whole for a second and more
            val soon = t - since < (if (shade) maxOf(panel, slow * 4) else panel)
            if (!soon && !empty && (same || t - since > 1800) || !soon && same && tries >= 4 || tries >= 8) { careful = false; panel = 0L; before = null; aside = tries; tries = 0; blacks = 0; return false }; before = q; tries++; half = empty; return true }
        /** How often the frozen screen has come up. */
        @Volatile var shows = 0; private set }
}
