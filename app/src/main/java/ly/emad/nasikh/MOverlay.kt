package ly.emad.nasikh

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.os.Build
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** صاحب دورة حياة لشاشة مِرسال اللي فوق أوتلوك (مش نشاط، نافذة من خدمة إمكانية الوصول). */
private class Owner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val reg = LifecycleRegistry(this)
    private val ctl = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    override val lifecycle: Lifecycle get() = reg
    override val savedStateRegistry: SavedStateRegistry get() = ctl.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store
    fun start() { ctl.performRestore(Bundle()); reg.currentState = Lifecycle.State.RESUMED }
    fun stop() { reg.currentState = Lifecycle.State.DESTROYED; store.clear() }
}

/**
 * شاشة مِرسال فوق أوتلوك. أوتلوك يقعد شغّال تحتها، ومِرسال يقرا ويكتب فيه.
 * تنفتح بس لما تفتح البريد ولا تدوّر في دليل الشغل، وتسكّر لما تطلع ولا تطفي الشاشة.
 */
object Overlay {
    private var root: FrameLayout? = null
    private var owner: Owner? = null
    private var off: BroadcastReceiver? = null
    private var host: Context? = null
    val shown get() = root != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(s: SendService): Boolean {
        if (root != null) return true
        val wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val o = Owner().also { it.start() }
        val box = object : FrameLayout(s) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) Mail.back(s); return true }
                return super.dispatchKeyEvent(e)
            }
        }
        box.setViewTreeLifecycleOwner(o); box.setViewTreeSavedStateRegistryOwner(o); box.setViewTreeViewModelStoreOwner(o)
        val cv = ComposeView(s).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { MailRoot() }
        }
        box.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT)
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        p.title = "مِرسال"
        // الغطاء يغطي شريط الحالة كمان (بألوان مِرسال بدل لون أوتلوك اللي تحته)، والمحتوى ينزل تحته بـ statusBarsPadding
        if (Build.VERSION.SDK_INT >= 30) { p.fitInsetsTypes = p.fitInsetsTypes and android.view.WindowInsets.Type.statusBars().inv(); p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        if (runCatching { wm.addView(box, p) }.isFailure) { o.stop(); return false }
        // أيقونات شريط الحالة غامقة فوق الخلفية الثلجية
        if (Build.VERSION.SDK_INT >= 30) runCatching { box.windowInsetsController?.setSystemBarsAppearance(android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) }
        root = box; owner = o; host = s
        // الشاشة طفت: نسكّروا كل شي، ما يقعد شي يخدم
        // ومع زر الرئيسية ولا التطبيقات الأخيرة (لو النظام بعت الإشارة؛ والخدمة تراقب التطبيق اللي قدّام زيادة)
        off = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF || i.getStringExtra("reason") in setOf("homekey", "recentapps", "assist")) { Mail.why = "إشارة النظام: ${i.action?.substringAfterLast('.')} ${i.getStringExtra("reason") ?: ""}"; Mail.leave(c) }
        } }
        ContextCompat.registerReceiver(s, off, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { @Suppress("DEPRECATION") addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        return true
    }

    fun hide(c: Context) {
        val r = root ?: return
        root = null
        val h = host ?: c; host = null
        runCatching { (h.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(r) }
        owner?.stop(); owner = null
        off?.let { runCatching { h.unregisterReceiver(it) } }; off = null
    }
}
