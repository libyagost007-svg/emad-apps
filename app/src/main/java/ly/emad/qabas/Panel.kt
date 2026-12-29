package ly.emad.qabas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** A sheet at the foot of the screen, where the thumb is: what it says stands above, what can be pressed below. A touch beside it closes it. */
class Panel(private val c: Context, title: String, private val low: Int, private val shut: () -> Unit) : FrameLayout(c) {
    private val sheet = Skin.card(c); private val head = Look.row(c); val name: TextView = Skin.text(c, title, 15.5f, Skin.strong)
    init { layoutDirection = LAYOUT_DIRECTION_RTL; setBackgroundColor(0x33101424); isClickable = true; contentDescription = "إغلاق اللوحة"; setOnClickListener { shut() }; sheet.setPadding(c.dp(18), c.dp(15), c.dp(18), c.dp(15)); sheet.contentDescription = title; sheet.elevation = c.dp(12f)
        (sheet.background as android.graphics.drawable.GradientDrawable).cornerRadius = c.dp(28f); head.layoutDirection = LAYOUT_DIRECTION_RTL; name.textDirection = TEXT_DIRECTION_RTL; name.textAlignment = TEXT_ALIGNMENT_VIEW_START; name.maxLines = 2; head.addView(name, lp(0, Look.WRAP, 1f)); sheet.addView(head, lp(Look.FULL, Look.WRAP)); addView(sheet, LayoutParams(Look.FULL, Look.WRAP, Gravity.BOTTOM).apply { setMargins(c.dp(10), c.dp(60), c.dp(10), low + c.dp(10)) }) }
    fun lift(px: Int) { (sheet.layoutParams as LayoutParams).bottomMargin = px + c.dp(10); sheet.requestLayout() }
    /** A small round button beside the title. */
    fun round(label: String, res: Int, go: () -> Unit) { head.addView(FrameLayout(c).apply { contentDescription = label; isClickable = true; isFocusable = true; tooltipText = label; background = Look.press(Look.round(0xFFEEF1FA.toInt(), c.dp(20f)), c.dp(20f)); addView(Skin.icon(c, res), LayoutParams(c.dp(19), c.dp(19), Gravity.CENTER)); setOnClickListener { go() } }, lp(c.dp(40), c.dp(40)).apply { marginStart = c.dp(8) }) }
    /** Text that may be long: it scrolls inside the sheet, and the buttons under it stay where they are. */
    fun body(size: Float = 17f): TextView { val t = Skin.text(c, "", size).apply { setLineSpacing(0f, 1.28f); textDirection = TEXT_DIRECTION_FIRST_STRONG; textAlignment = TEXT_ALIGNMENT_TEXT_START; setTextIsSelectable(false) }; sheet.addView(Tall(c, c.resources.displayMetrics.heightPixels * 42 / 100).apply { isVerticalScrollBarEnabled = true; addView(t, LayoutParams(Look.FULL, Look.WRAP)) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9))); return t }
    fun note(): TextView = Skin.text(c, "", 13f, color = Skin.SOFT).apply { visibility = GONE; setLineSpacing(0f, 1.1f); textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }.also { sheet.addView(it, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9))) }
    fun buttons(vararg b: Triple<String, Int, () -> Unit>): List<View> { val r = Look.row(c); r.layoutDirection = LAYOUT_DIRECTION_RTL; val o = b.mapIndexed { i, (l, res, go) -> LinearLayout(c).apply { gravity = Gravity.CENTER; layoutDirection = LAYOUT_DIRECTION_RTL; contentDescription = l; isClickable = true; isFocusable = true; background = Look.press(Look.round(if (i == 0 && b.size > 1) Look.EMBER else 0xFFECEFF8.toInt(), c.dp(18f)), c.dp(18f)); setOnClickListener { go() }
            if (res != 0) addView(Skin.icon(c, res, Skin.INK), lp(c.dp(18), c.dp(18))); addView(Skin.text(c, l, 15f, Skin.strong).apply { maxLines = 1; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(Look.WRAP, Look.WRAP).apply { if (res != 0) marginStart = c.dp(7) }) }.also { v -> r.addView(v, lp(0, c.dp(50), if (i == 0) 1.35f else 1f).apply { if (i > 0) marginStart = c.dp(9) }) } }
        sheet.addView(r, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(13))); return o }
    class App(val name: String, val icon: Drawable?, val res: Int, val go: () -> Unit)
    fun apps(l: List<App>) { val r = Look.row(c); r.layoutDirection = LAYOUT_DIRECTION_RTL; r.gravity = Gravity.CENTER; for (a in l) r.addView(Look.col(c).apply { gravity = Gravity.CENTER_HORIZONTAL; isClickable = true; isFocusable = true; contentDescription = "إرسال إلى " + a.name; background = Look.press(Look.round(0, c.dp(18f)), c.dp(18f)); setPadding(0, c.dp(8), 0, c.dp(8)); setOnClickListener { a.go() }
            addView(FrameLayout(c).apply { background = Look.round(0xFFECEFF8.toInt(), c.dp(19f)); clipToOutline = true; addView(ImageView(c).apply { if (a.icon != null) setImageDrawable(a.icon) else { setImageResource(a.res); imageTintList = android.content.res.ColorStateList.valueOf(Skin.LINE) } }, LayoutParams(c.dp(if (a.icon != null) 56 else 25), c.dp(if (a.icon != null) 56 else 25), Gravity.CENTER)) }, lp(c.dp(56), c.dp(56))); addView(Skin.text(c, a.name, 13.5f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(Look.WRAP, Look.WRAP, 0f, 0, c.dp(7))) }, lp(0, Look.WRAP, 1f)); sheet.addView(r, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(10))) }
    /** The copies of one app, each on its own line with its own sign as the phone draws it. */
    fun copies(l: List<Chat.Copy>, go: (Chat.Copy) -> Unit) { val o = Look.col(c); for (k in l) o.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; isClickable = true; isFocusable = true; contentDescription = "فتح في ${k.name}، ${k.note}"; background = Look.press(Look.round(0xFFF1F3FA.toInt(), c.dp(20f)), c.dp(20f)); setPadding(c.dp(13), 0, c.dp(13), 0); setOnClickListener { go(k) }
            addView(ImageView(c).apply { if (k.icon != null) setImageDrawable(k.icon) else { setImageResource(R.drawable.s_chat); imageTintList = android.content.res.ColorStateList.valueOf(Skin.LINE) } }, lp(c.dp(40), c.dp(40)))
            addView(Look.col(c).apply { addView(Skin.text(c, k.name, 15.5f, Skin.strong).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; textAlignment = TEXT_ALIGNMENT_VIEW_START; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(Look.FULL, Look.WRAP)); addView(Skin.text(c, k.note, 13f, color = Skin.SOFT).apply { maxLines = 1; textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(4))) }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(13) })
            addView(Skin.icon(c, R.drawable.s_next, Skin.SOFT), lp(c.dp(16), c.dp(16))) }, lp(Look.FULL, c.dp(62), 0f, 0, c.dp(9)))
        if (l.size <= 4) sheet.addView(o, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(4))) else sheet.addView(Tall(c, c.dp(62 * 4 + 9 * 4 + 24)).apply { addView(o, LayoutParams(Look.FULL, Look.WRAP)) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(4))) }
    /** A quiet way more, under the rest. */
    fun line(label: String, go: () -> Unit) { sheet.addView(Skin.text(c, label, 14.5f, Skin.strong, 0xFF2F6FD6.toInt()).apply { gravity = Gravity.CENTER; contentDescription = label; isClickable = true; isFocusable = true; background = Look.press(Look.round(0, c.dp(16f)), c.dp(16f)); setOnClickListener { go() } }, lp(Look.FULL, c.dp(46), 0f, 0, c.dp(7))) }
    fun rise() { sheet.translationY = c.dp(60f); sheet.alpha = 0f; sheet.animate().translationY(0f).alpha(1f).setDuration(210).setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start() }
    /** As high as its text, up to [most]. */
    private class Tall(c: Context, val most: Int) : ScrollView(c) { override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST)) }
}

/** The translator at work, off the main thread; its model stays in memory only while a screen is frozen. */
object Talk {
    private val pool = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "talk") }; private var t: Translator? = null; private var dir = ""
    /** For the tests: how long the last one took, from the press to its end. */
    @Volatile var took = 0L; private set
    /** Hands out what is ready after every sentence. [step]: the text so far, whether it is all, the numbers that don't match. A null text: it could not be done. */
    fun run(c: Context, l: List<String>, to: Tongue.To, stop: () -> Boolean, step: (String?, Boolean, List<String>) -> Unit) { val app = c.applicationContext; val t0 = android.os.SystemClock.uptimeMillis()
        pool.execute { if (stop()) return@execute; try { val d = if (to == Tongue.To.ENGLISH) "aren" else "enar"; if (d != dir || t == null) { close0(); t = Translator({ app.assets.open(it) }, d, minOf(4, maxOf(2, Runtime.getRuntime().availableProcessors() / 2))); dir = d }
            val p = Tongue.pieces(l, to); val o = ArrayList<String?>(); val lost = ArrayList<String>()
            for ((i, x) in p.withIndex()) { if (stop()) return@execute; if (!x.go) o += x.text else { val s = say(x.text, to, stop); if (stop()) return@execute; o += s; lost += Tongue.lost(x.text, s) }; took = android.os.SystemClock.uptimeMillis() - t0; val all = i == p.size - 1; val s = Tongue.join(p, o); val q = lost.toList(); Scene.ui.post { if (!stop()) step(s, all, q) } }
            if (p.isEmpty()) Scene.ui.post { if (!stop()) step("", true, emptyList()) } } catch (e: Throwable) { runCatching { close0() }; Scene.ui.post { if (!stop()) step(null, true, emptyList()) } } } }
    /** One sentence. Where a number or an address got lost on the way, other ways to say it are tried, and the one that keeps most is taken. */
    private fun say(s: String, to: Tongue.To, stop: () -> Boolean): String { val q = if (to == Tongue.To.ENGLISH) Tongue.plain(s) else s; val a = t!!.say(q, 1, stop).map { Tongue.mend(s, it, to) }; if (a.isNotEmpty() && Tongue.lost(s, a[0]).isEmpty()) return a[0]; val b = a + t!!.say(q, 4, stop).map { Tongue.mend(s, it, to) }; return b.minByOrNull { Tongue.lost(s, it).size } ?: s }
    private fun close0() { t?.close(); t = null; dir = "" }
    fun close() = pool.execute { runCatching { close0() } }
}

/** His own apps, and whether they are on this phone. */
object Mine {
    const val SMS = "ly.emad.rasaili"; const val KEYS = "ly.emad.midad"; const val LOAD = "ly.emad.jalib"
    /** For the tests: apps that count as being here. */
    @Volatile var pretend: Set<String> = emptySet()
    fun here(c: Context, p: String) = p in pretend || runCatching { c.packageManager.getApplicationInfo(p, 0).enabled }.getOrDefault(false)
    fun icon(c: Context, p: String): Drawable? = runCatching { c.packageManager.getApplicationIcon(p) }.getOrNull()
    fun text(p: String, s: String) = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").setPackage(p).putExtra(android.content.Intent.EXTRA_TEXT, s)
    /** Is his keyboard the one that is in use, only switched on, or neither? 2, 1, 0. */
    fun keys(c: Context): Int { val now = runCatching { android.provider.Settings.Secure.getString(c.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD) }.getOrNull().orEmpty(); if (now.startsWith("$KEYS/")) return 2; return if (runCatching { c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == KEYS } }.getOrDefault(false)) 1 else 0 }
}
