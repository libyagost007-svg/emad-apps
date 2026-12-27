package ly.emad.qabas

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** Whether the phone really runs the assistant, and where the last press stopped. One button copies it all: steps and times only, nothing of any screen. */
class Check : Activity() {
    private lateinit var root: LinearLayout
    override fun onCreate(b: Bundle?) { super.onCreate(b); Look.init(this); root = Look.col(this); root.layoutDirection = View.LAYOUT_DIRECTION_RTL; root.setBackgroundColor(Look.NIGHT); setContentView(root); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false
        root.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); v.setPadding(dp(14), s.top + dp(6), dp(14), s.bottom + dp(8)); i }; root.addOnLayoutChangeListener { v, l, u, r, d, a, c, e, f -> if (d - u != f - c || r - l != e - a) v.post { draw() } } }
    override fun onResume() { super.onResume(); draw() }
    private fun draw() { if (isDestroyed) return; val w = if (root.width > 0) root.width else windowManager.currentWindowMetrics.bounds.width(); val h = if (root.height > 0) root.height else windowManager.currentWindowMetrics.bounds.height()
        for (n in 0..3) { fill(n); root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); if (root.measuredHeight <= h) break }; root.requestLayout() }
    private fun fill(n: Int) { root.removeAllViews(); val asks = P.way(this) == "ask"; val held = Keep.held(this); val on = Keep.me != null; val sees = Keep.sees(this); val good = asks || held && on && sees != false && !Keep.off(this)
        root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(26f), if (good) 0x665BD8CB else 0x66F6B94A, dp(1)); setPadding(dp(18), dp(15), dp(18), dp(15)); addView(Look.row(this@Check).apply { addView(Look.icon(this@Check, if (good) R.drawable.i_check else R.drawable.i_warn, if (good) Look.AQUA else Look.EMBER), lp(dp(26), dp(26))); addView(Look.text(this@Check, if (good) "كل شيء يعمل" else if (!held) "«قَبَس» ليس المساعد المختار" else if (!on) "الهاتف لم يشغّل المساعد" else "الهاتف لا يسلّم صورة الشاشة", 20f, Look.bold, Look.PEARL), lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) })
            if (n < 2) addView(Look.text(this@Check, "انسخ النتيجة وأرسلها عند وجود خلل. لا تحوي شيئًا من شاشتك.", 14f, Look.reg, Look.MUTED), lp(Look.FULL, Look.WRAP, 0f, 0, dp(7))) }, lp(Look.FULL, Look.WRAP))
        root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(22f), Look.HAIR, dp(1)); setPadding(dp(16), dp(6), dp(16), dp(6)); row("«قَبَس» مختار مساعدًا", held, asks, n); row("الهاتف شغّل المساعد", on, asks, n); row("الهاتف يسمح بصورة الشاشة", sees != false && !Keep.off(this@Check), asks, n) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10)))
        if (n < 3) { val l = Track.read(this).takeLast(if (n == 0) 9 else if (n == 1) 5 else 2); root.addView(Look.text(this, "آخر الخطوات", 13.5f, Look.med, Look.EMBER), lp(Look.FULL, Look.WRAP, 0f, dp(6), dp(14), dp(6), dp(7)))
            root.addView(Look.text(this, if (l.isEmpty()) "لا توجد خطوات بعد." else l.joinToString("\n") { it.drop(6) }, 12f, Look.reg, Look.MUTED).apply { background = Look.round(Look.CARD, dp(22f), Look.HAIR, dp(1)); setPadding(dp(16), dp(12), dp(16), dp(12)); if (l.isNotEmpty()) { textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; layoutDirection = View.LAYOUT_DIRECTION_LTR }; setLineSpacing(0f, 1.2f) }, lp(Look.FULL, Look.WRAP)) }
        root.addView(View(this), lp(1, 0, 1f))
        root.addView(Look.row(this).apply { addView(Look.button(this@Check, "نسخ النتيجة", R.drawable.i_copy, 2) { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("قَبَس", report(this@Check))); Toast.makeText(this@Check, "تم نسخ النتيجة", Toast.LENGTH_SHORT).show() }, lp(0, dp(56), 1.6f)); addView(Look.button(this@Check, "رجوع", 0, 0) { finish() }, lp(0, dp(56), 1f).apply { marginStart = dp(9) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10))) }
    private fun LinearLayout.row(t: String, y: Boolean, idle: Boolean, n: Int) = addView(Look.row(this@Check).apply { minimumHeight = dp(if (n < 2) 44 else 34); addView(Look.text(this@Check, t, 15f, Look.med, Look.PEARL), lp(0, Look.WRAP, 1f)); addView(Look.text(this@Check, if (y) "نعم" else if (idle) "غير لازم" else "لا", 14f, Look.bold, if (y) Look.AQUA else if (idle) Look.MUTED else Look.CORAL)) })
    companion object {
        fun report(c: Context): String { val p = c.packageManager.getPackageInfo(c.packageName, 0); fun set(k: String) = runCatching { android.provider.Settings.Secure.getInt(c.contentResolver, k).toString() }.getOrDefault("?")
            return "Qabas ${p.versionName} | Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) | ${Build.MODEL}\nway=${P.way(c).ifEmpty { "-" }} role=${Keep.held(c)} service=${Keep.me != null} active=${Keep.active(c)} sees=${Keep.sees(c)} words=${Hear.me != null} screenshot=${set("assist_screenshot_enabled")} text=${set("assist_structure_enabled")} wait=${P.wait(c)}\ninstalled ${stamp(p.firstInstallTime)}, updated ${stamp(p.lastUpdateTime)}, now ${stamp(System.currentTimeMillis())}\n" + Track.read(c).joinToString("\n") }
        private fun stamp(t: Long) = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(t))
    }
}
