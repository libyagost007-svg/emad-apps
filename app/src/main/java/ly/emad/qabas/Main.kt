package ly.emad.qabas

import android.Manifest
import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** The settings: how it stands at the top, the choices in the middle, the next step at the bottom. */
class Main : Activity() {
    private lateinit var root: LinearLayout
    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; Look.init(this); root = Look.col(this); root.layoutDirection = View.LAYOUT_DIRECTION_RTL; root.setBackgroundColor(Look.NIGHT); setContentView(root); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false
        root.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); val t = s.top + dp(6); val e = s.bottom + dp(8); if (v.paddingTop != t || v.paddingBottom != e) { v.setPadding(dp(14), t, dp(14), e); v.post { draw() } }; i }
        // in half a screen, or with big letters, what is not needed now gives way: the next step is always there to be pressed
        root.addOnLayoutChangeListener { v, l, u, r, d, a, b, c, e -> if (r - l != c - a || d - u != e - b) v.post { draw() } } }
    private var came = 0L
    override fun onResume() { super.onResume(); came = android.os.SystemClock.uptimeMillis(); draw(); Keep.wake(this); root.postDelayed({ again() }, SOON + 50) }
    /** The assistant has just started, or has had its time and did not. */
    fun redraw() { if (!isDestroyed && ::root.isInitialized) draw() }
    fun again() { if (!isDestroyed && ::root.isInitialized && state() != drawn) draw() }
    private var drawn: State? = null
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }

    enum class State { CHOOSE, ROLE, WAKING, ASLEEP, SEES, READY, ASKS }
    fun state(): State { val w = P.way(this); return if (w == "ask") State.ASKS else if (Keep.held(this)) { if (Keep.me == null) { if (android.os.SystemClock.uptimeMillis() - came < SOON && !late) State.WAKING else State.ASLEEP } else if (Keep.sees(this) == false) State.SEES else State.READY } else if (w == "own") State.ROLE else State.CHOOSE }
    private fun draw() { if (isDestroyed) return; val b = windowManager.currentWindowMetrics.bounds; val w = if (root.width > 0) root.width else b.width(); val h = if (root.height > 0) root.height else b.height()
        for (n in 0..5) { fill(n); root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); level = n; if (root.measuredHeight <= h) break }; root.requestLayout() }
    /** How much had to give way, 0 to 5. */
    var level = 0; private set
    private fun fill(n: Int) { root.removeAllViews(); val s = state(); drawn = s; val good = s == State.READY || s == State.ASKS
        val (t, d) = when (s) { State.CHOOSE -> "أهلًا بك في «قَبَس»" to "اختر طريقة الالتقاط أولًا، ثم ضع أيقونته في الشريط الجانبي."; State.ROLE -> if (P.sent(this) > 0) "لم يُختر «قَبَس» بعد" to "اضغط الزر مرة أخرى، أو افتح ${Setup.PATH}، واختر «قَبَس»." else "بقيت خطوة واحدة" to "اضغط الزر الأصفر، ثم اختر «قَبَس» تطبيقًا للمساعد الرقمي."; State.WAKING -> "يبدأ «قَبَس»…" to "ينتظر أن يشغّله الهاتف مساعدًا."; State.ASLEEP -> "الهاتف لم يشغّل المساعد" to "«قَبَس» مختار، لكن الهاتف لم يبدأ تشغيله. اختر مساعدًا آخر ثم أعد اختيار «قَبَس»، أو أعد تشغيل الهاتف."; State.SEES -> "بقي إذن واحد" to "اسمح له بالاطّلاع على محتوى الشاشة عندما تفتحه."; State.READY -> "«قَبَس» جاهز" to "اضغط أيقونته فوق أي تطبيق، ثم مرّر إصبعك على ما تريد."; State.ASKS -> "«قَبَس» جاهز" to "سيسألك الهاتف قبل كل صورة، فاختر «الشاشة كاملة» ثم ابدأ." }
        root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(26f), if (good) 0x665BD8CB else 0x66F6B94A, dp(1)); setPadding(dp(18), dp(15), dp(18), dp(15)); addView(Look.row(this@Main).apply { addView(Look.icon(this@Main, if (good) R.drawable.i_check else R.drawable.i_bolt, if (good) Look.AQUA else Look.EMBER), lp(dp(26), dp(26))); addView(Look.text(this@Main, t, 20f, Look.bold, Look.PEARL).one(), lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) }); if (n < 5) addView(Look.text(this@Main, d, 14f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.12f) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(7))) }, lp(Look.FULL, Look.WRAP))
        if (n < 3) title("طريقة الالتقاط"); val own = P.way(this) != "ask" && (P.way(this) == "own" || Keep.held(this)); val ask = P.way(this) == "ask"
        fun one() = way("مباشرة", if (n < 3) "بضغطة واحدة، والنص من التطبيق نفسه. يحلّ «قَبَس» محلّ مساعد الهاتف الحالي." else "", R.drawable.i_bolt, own) { P.way(this, "own"); draw() }
        fun two() = way(if (n < 4) "بسؤال قبل كل صورة" else "بسؤال", if (n < 3) "يبقى مساعد هاتفك كما هو، والنص يُقرأ من الصورة." else "", R.drawable.i_image, ask) { P.way(this, "ask"); draw() }
        if (n < 4) { root.addView(one(), lp(Look.FULL, Look.WRAP, 0f, 0, if (n < 3) 0 else dp(8))); root.addView(two(), lp(Look.FULL, Look.WRAP, 0f, 0, dp(8))) } else if (n < 5 || s == State.CHOOSE) root.addView(Look.row(this).apply { addView(one(), lp(0, Look.WRAP, 1f)); addView(two(), lp(0, Look.WRAP, 1f).apply { marginStart = dp(8) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(8)))
        if (n < 2) {title("من أين يفتح"); root.addView(Look.row(this).apply { listOf(Triple("الشريط الجانبي", R.drawable.i_panel, "افتح الشريط، ثم «إضافة تطبيق»، واختر «قَبَس»."), Triple("الزر الجانبي", R.drawable.i_key, "في الطريقة المباشرة: من إعدادات الهاتف، الميزات المتقدمة، الزر الجانبي، اختر المساعد الرقمي للضغط المطوّل."), Triple("الإعدادات السريعة", R.drawable.i_tile, "")).forEachIndexed { i, (l, r, h) -> addView(place(l, r) { if (h.isEmpty()) tile() else Toast.makeText(this@Main, h, Toast.LENGTH_LONG).show() }, lp(0, dp(76), 1f).apply { if (i > 0) marginStart = dp(8) }) } }) }
        if (n < 1) {title("الخيارات"); root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(22f), Look.HAIR, dp(1)); setPadding(dp(16), dp(4), dp(12), dp(4))
            addView(switch("النسخ الفوري", "ينسخ ما تمرّر عليه ويغلق وحده، إلا إذا شكّ في رقم.", P.quick(this@Main)) { P.quick(this@Main, it) }); addView(line())
            addView(switch("الاتصال المباشر", "زر «اتصال» يبدأ المكالمة دون فتح لوحة الأرقام.", P.direct(this@Main)) { y -> if (y && checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 5) else P.direct(this@Main, y); }); addView(line())
            addView(switch("نص الشاشات المحميّة", if (Hear.chosen(this@Main)) "يقرأ ما يتيحه التطبيق من نصّ شاشته." else "متوقّف. اضغط لتعرف ما يعنيه قبل تفعيله.", Hear.chosen(this@Main)) { startActivity(Intent(this@Main, Listen::class.java)) }); addView(line())
            addView(Look.row(this@Main).apply { minimumHeight = dp(50); addView(Look.text(this@Main, "انتظار إغلاق الشريط", 15f, Look.med, Look.PEARL).one(), lp(0, Look.WRAP, 1f)); for ((l, v) in listOf("قصير" to 250, "عادي" to 400, "طويل" to 700)) addView(Look.text(this@Main, l, 13.5f, Look.med, if (P.wait(this@Main) == v) Look.INK else Look.MUTED).center().apply { background = Look.press(Look.round(if (P.wait(this@Main) == v) Look.EMBER else Look.LIFT, dp(15f)), dp(15f)); isClickable = true; contentDescription = "انتظار $l"; setOnClickListener { P.wait(this@Main, v); draw() } }, lp(dp(56), dp(34)).apply { marginStart = dp(6) }) }) }) }
        root.addView(View(this), lp(1, 0, 1f)); if (n < 2) root.addView(Look.button(this, "قراءة صورة من المعرض", R.drawable.i_image, 0) { startActivity(Ask.gallery(this)) }, lp(Look.FULL, dp(50), 0f, 0, dp(10))); if (s == State.CHOOSE && n > 1) return; val (l, r) = when (s) { State.CHOOSE -> "اختر طريقة الالتقاط" to 0; State.ROLE -> "اختيار «قَبَس» مساعدًا" to R.drawable.i_bolt; State.WAKING, State.ASLEEP -> "إعادة اختيار المساعد" to R.drawable.i_bolt; State.SEES -> "السماح بمحتوى الشاشة" to R.drawable.i_bolt; else -> "جرّبه الآن" to R.drawable.i_full }
        root.addView(Look.row(this).apply { addView(Look.button(this@Main, l, r, if (s == State.CHOOSE) 0 else 2) { step(s) }, lp(0, dp(56), 1f)); if (s == State.ASLEEP || n < 3 && s != State.CHOOSE) addView(Look.button(this@Main, "فحص", 0, 0) { startActivity(Intent(this@Main, Check::class.java)) }.apply { contentDescription = "فحص التشغيل" }, lp(dp(74), dp(56)).apply { marginStart = dp(9) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10)))
    }
    private fun step(s: State) { when (s) { State.CHOOSE -> Toast.makeText(this, "اختر «مباشرة» أو «بسؤال قبل كل صورة».", Toast.LENGTH_LONG).show()
        State.ROLE, State.WAKING, State.ASLEEP -> { P.sent(this, System.currentTimeMillis()); if (!Setup.open(this)) Toast.makeText(this, "افتح ${Setup.PATH}.", Toast.LENGTH_LONG).show() }
        State.SEES -> try { startActivity(Intent(this, Permit::class.java)) } catch (e: Exception) { Setup.open(this) }
        else -> startActivity(Intent(this, Practice::class.java)) } }
    override fun onRequestPermissionsResult(q: Int, p: Array<out String>, r: IntArray) { if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) P.direct(this, true) else Toast.makeText(this, "من غير إذن الهاتف يفتح زر «اتصال» لوحة الأرقام.", Toast.LENGTH_LONG).show(); draw() }
    private fun tile() { if (Build.VERSION.SDK_INT >= 33) getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(this, Quick::class.java), getString(R.string.app), Icon.createWithResource(this, R.drawable.i_full), mainExecutor) { } else Toast.makeText(this, "أضف مربع «قَبَس» من تحرير الإعدادات السريعة.", Toast.LENGTH_LONG).show() }
    private fun title(s: String) = root.addView(Look.text(this, s, 13.5f, Look.med, Look.EMBER), lp(Look.FULL, Look.WRAP, 0f, dp(6), dp(14), dp(6), dp(7)))
    private fun line() = View(this).apply { setBackgroundColor(Look.HAIR); layoutParams = lp(Look.FULL, 1) }
    private fun way(t: String, d: String, res: Int, on: Boolean, go: () -> Unit) = Look.row(this).apply { background = Look.press(Look.round(if (on) 0xFF252A4A.toInt() else Look.CARD, dp(22f), if (on) Look.EMBER else Look.HAIR, dp(1)), dp(22f)); setPadding(dp(15), dp(11), dp(15), dp(11)); isClickable = true; contentDescription = t; isSelected = on; addView(Look.icon(this@Main, res, if (on) Look.EMBER else Look.MUTED), lp(dp(24), dp(24))); addView(Look.col(this@Main).apply { addView(Look.text(this@Main, t, 16f, Look.bold, Look.PEARL).one()); if (d.isNotEmpty()) addView(Look.text(this@Main, d, 13f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.1f) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(3))) }, lp(0, Look.WRAP, 1f).apply { marginStart = dp(12); marginEnd = dp(8) }); addView(if (on) Look.icon(this@Main, R.drawable.i_check, Look.EMBER) else View(this@Main), lp(dp(20), dp(20))); setOnClickListener { go() } }
    private fun place(l: String, r: Int, go: () -> Unit) = Look.col(this).apply { gravity = Gravity.CENTER; background = Look.press(Look.round(Look.CARD, dp(20f), Look.HAIR, dp(1)), dp(20f)); isClickable = true; contentDescription = l; addView(Look.icon(this@Main, r, Look.EMBER), lp(dp(24), dp(24))); addView(Look.text(this@Main, l, 12.5f, Look.med, Look.PEARL).apply { setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 12.5f * minOf(resources.configuration.fontScale, 1.08f)) }.one().center(), lp(Look.FULL, Look.WRAP, 0f, 0, dp(6))); setOnClickListener { go() } }
    private fun switch(t: String, d: String, on: Boolean, f: (Boolean) -> Unit) = Look.row(this).apply { minimumHeight = dp(54); isClickable = true; contentDescription = t; addView(Look.col(this@Main).apply { addView(Look.text(this@Main, t, 15f, Look.med, Look.PEARL).one()); addView(Look.text(this@Main, d, 12f, Look.reg, Look.MUTED), lp(Look.FULL, Look.WRAP, 0f, 0, dp(1))) }, lp(0, Look.WRAP, 1f)); val w = dp(46); addView(android.widget.FrameLayout(this@Main).apply { background = Look.round(if (on) Look.EMBER else Look.LIFT, dp(14f)); addView(View(this@Main).apply { background = Look.round(if (on) Look.INK else Look.MUTED, dp(11f)) }, android.widget.FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER_VERTICAL or if (on) Gravity.END else Gravity.START).apply { marginStart = dp(4); marginEnd = dp(4) }) }, lp(w, dp(28)).apply { marginStart = dp(10) }); setOnClickListener { f(!on); draw() } }
    companion object { @Volatile var live: Main? = null; private set; private const val SOON = 3500L
        /** The assistant was just waited for in vain: nothing more to wait for here. */
        @Volatile var late = false }
}

/** A page to try it on. The names and numbers are invented. */
class Practice : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); Look.init(this); val r = Look.col(this); r.layoutDirection = View.LAYOUT_DIRECTION_RTL; r.setBackgroundColor(0xFFF4F1EA.toInt()); r.gravity = Gravity.CENTER_VERTICAL; r.setPadding(dp(18), dp(40), dp(18), dp(40)); window.statusBarColor = 0xFFF4F1EA.toInt(); window.navigationBarColor = 0xFFF4F1EA.toInt()
        r.addView(Look.text(this, "صفحة للتجربة", 22f, Look.bold, 0xFF24264A.toInt())); r.addView(Look.text(this, "البيانات هنا غير حقيقية.", 14f, Look.reg, 0xFF7A7C92.toInt()), lp(Look.FULL, Look.WRAP, 0f, 0, dp(4), 0, dp(14)))
        for ((n, d) in listOf("متجر الزيتونة" to "0910000123", "رقم الحساب" to "099123456780012", "ملاحظة" to "التسليم يوم الأحد بعد الساعة العاشرة، ويُرجى الاتصال قبل الوصول.")) r.addView(Look.col(this).apply { background = Look.round(-1, dp(20f)); setPadding(dp(18), dp(14), dp(18), dp(14)); addView(Look.text(this@Practice, n, 16f, Look.bold, 0xFF24264A.toInt())); addView(Look.text(this@Practice, d, 16f, Look.reg, 0xFF62647A.toInt()), lp(Look.FULL, Look.WRAP, 0f, 0, dp(6))) }, lp(Look.FULL, Look.WRAP, 0f, 0, 0, 0, dp(10)))
        setContentView(r); if (b == null) r.postDelayed({ if (!isFinishing) startActivity(Intent(this, Go::class.java)) }, 650) }
}
