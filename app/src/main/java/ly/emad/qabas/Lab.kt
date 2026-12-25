package ly.emad.qabas

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.app.assist.AssistStructure
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.*
import android.os.*
import android.service.quicksettings.TileService
import android.service.voice.*
import android.speech.RecognitionService
import android.view.*
import android.widget.ImageView

object Lab {
    val t = LinkedHashMap<String, Long>(); var bmp: Bitmap? = null; var shotCame = false; val texts = ArrayList<String>(); var blocked = false; var session: Sess? = null; var eye: Eye? = null; var delay = 0L; var err = ""
    fun mark(k: String) { synchronized(t) { if (k !in t) t[k] = SystemClock.uptimeMillis() } }
    fun reset() { synchronized(t) { t.clear() }; bmp = null; shotCame = false; texts.clear(); blocked = false; err = "" }
    fun soft(b: Bitmap?): Bitmap? = if (b?.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
    fun black(b: Bitmap): Float { var n = 0; var k = 0; for (y in b.height / 5 until b.height * 4 / 5 step 23) for (x in 0 until b.width step 17) { n++; if (b.getPixel(x, y) and 0xffffff == 0) k++ }; return k / n.toFloat() }
}
class Go : Activity() { override fun onCreate(b: Bundle?) { super.onCreate(b); Lab.mark("go"); finish(); overridePendingTransition(0, 0); val k = Keep.me; if (k == null) { startActivity(Intent(this, Ask::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }; Handler(Looper.getMainLooper()).postDelayed({ k.go("icon") }, Lab.delay) } }
class Via : Activity() { override fun onCreate(b: Bundle?) { super.onCreate(b); Lab.mark("via") }
    override fun onResume() { super.onResume(); window.decorView.postDelayed({ Lab.mark("show"); Lab.err += " showAssist=" + showAssist(Bundle()); window.decorView.postDelayed({ finish() }, 600) }, Lab.delay) } }
class Keep : VoiceInteractionService() {
    companion object { var me: Keep? = null }
    override fun onReady() { super.onReady(); me = this; Lab.mark("ready") }
    override fun onShutdown() { me = null; super.onShutdown() }
    fun go(from: String) { Lab.mark("show"); showSession(Bundle().apply { putString("from", from) }, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
}
class Board : VoiceInteractionSessionService() { override fun onNewSession(a: Bundle?): VoiceInteractionSession = Sess(this) }
class Sess(c: Context) : VoiceInteractionSession(c) {
    lateinit var im: ImageView; var shown = false
    override fun onCreate() { super.onCreate(); Lab.session = this; val w = window.window!!; w.setDecorFitsSystemWindows(false); w.attributes = w.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS } }
    override fun onCreateContentView(): View { im = ImageView(context); im.scaleType = ImageView.ScaleType.FIT_XY; im.setBackgroundColor(0x5500ff00); return im }
    override fun onComputeInsets(o: Insets) { super.onComputeInsets(o); o.contentInsets.set(0, 0, 0, 0); o.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME }
    override fun onShow(a: Bundle?, f: Int) { super.onShow(a, f); shown = true; Lab.mark("onShow"); Lab.err += " flags=$f" }
    override fun onHide() { shown = false; Lab.mark("onHide"); super.onHide() }
    override fun onHandleScreenshot(b: Bitmap?) { Lab.mark("screenshot"); Lab.shotCame = true; Lab.bmp = Lab.soft(b); im.setImageBitmap(b); im.viewTreeObserver.registerFrameCommitCallback { Lab.mark("drawn") }; im.invalidate() }
    override fun onHandleAssist(s: AssistState) { val st = s.assistStructure; if (st == null) { Lab.texts += "NULL structure ${s.activityId}"; Lab.mark("assist"); return }
        for (i in 0 until st.windowNodeCount) { val w = st.getWindowNodeAt(i); walk(w.rootViewNode, w.left, w.top) }; Lab.texts += "home=${st.isHomeActivity} act=${st.activityComponent}"; Lab.mark("assist") }
    private fun walk(n: AssistStructure.ViewNode, x: Int, y: Int) { val l = x + n.left; val t = y + n.top; if (n.isAssistBlocked) Lab.blocked = true
        if (!n.text.isNullOrEmpty()) Lab.texts += "[$l,$t ${n.width}x${n.height} v=${n.visibility} size=${n.textSize} base=${n.textLineBaselines?.toList()} off=${n.textLineCharOffsets?.toList()} ${n.className}] ${n.text}"
        for (i in 0 until n.childCount) walk(n.getChildAt(i), l - n.scrollX, t - n.scrollY) }
}
class Deaf : RecognitionService() { override fun onStartListening(i: Intent?, l: Callback?) { l?.error(android.speech.SpeechRecognizer.ERROR_CLIENT) }; override fun onCancel(l: Callback?) {}; override fun onStopListening(l: Callback?) {} }
class Quick : TileService() { override fun onClick() { Lab.mark("tile"); val i = Intent(this, Go::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)) else @Suppress("DEPRECATION") startActivityAndCollapse(i) } }
class Eye : AccessibilityService() {
    override fun onServiceConnected() { Lab.eye = this }
    override fun onAccessibilityEvent(e: android.view.accessibility.AccessibilityEvent?) {}
    override fun onInterrupt() {}
    fun go() { Lab.mark("eye"); takeScreenshot(0, mainExecutor, object : TakeScreenshotCallback { override fun onSuccess(r: ScreenshotResult) { Lab.bmp = Lab.soft(Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)); Lab.shotCame = true; Lab.mark("screenshot") }; override fun onFailure(c: Int) { Lab.err += " eyeFail=$c"; Lab.mark("screenshot") } }) }
}
class Ask : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); Lab.mark("ask"); val m = getSystemService(MediaProjectionManager::class.java); startActivityForResult(if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent(), 1) }
    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { Lab.mark("answer"); if (r == RESULT_OK) startForegroundService(Intent(this, Shoot::class.java).putExtra("d", d)) else Lab.err += " refused"; finish(); overridePendingTransition(0, 0) }
}
class Shoot : android.app.Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("s", "s", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "s").setSmallIcon(android.R.drawable.ic_menu_crop).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val h = Handler(Looper.getMainLooper()); val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, i.getParcelableExtra("d")!!)!!
        p.registerCallback(object : MediaProjection.Callback() {}, h)
        h.postDelayed({ val s = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds; val r = ImageReader.newInstance(s.width(), s.height(), PixelFormat.RGBA_8888, 2); var v: android.hardware.display.VirtualDisplay? = null
            r.setOnImageAvailableListener({ val g = it.acquireLatestImage() ?: return@setOnImageAvailableListener; if (Lab.shotCame) { g.close(); return@setOnImageAvailableListener }; val a = g.planes[0]; val w = a.rowStride / a.pixelStride; val b = Bitmap.createBitmap(w, g.height, Bitmap.Config.ARGB_8888); b.copyPixelsFromBuffer(a.buffer); g.close(); Lab.bmp = Bitmap.createBitmap(b, 0, 0, s.width(), s.height()); Lab.shotCame = true; Lab.mark("screenshot"); v?.release(); p.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }, h)
            v = p.createVirtualDisplay("q", s.width(), s.height(), resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, h) }, 350)
        return START_NOT_STICKY
    }
}
