package ly.emad.qabas

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.Toast
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** For a screen whose app forbids pictures of it: reads the words that this app itself hands to accessibility services, once for each press. The picture stays forbidden, passwords are passed over, and what the app keeps from other apps comes out empty and is left so. It listens to nothing and sleeps between presses. */
class Hear : AccessibilityService() {
    override fun onServiceConnected() { me = this; if (Build.VERSION.SDK_INT >= 33) runCatching { setCacheEnabled(false) }; Main.live?.let { m -> m.runOnUiThread { m.redraw() } } }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(i: Intent?): Boolean { if (me === this) me = null; return super.onUnbind(i) }
    override fun onDestroy() { if (me === this) me = null; super.onDestroy() }

    /** The words on his screen, or null when the app gives none. His app may still be coming back to the front, and a page in a browser hands its words over a little late: it is asked until two answers are alike. */
    fun listen(c: Context, w: Int, h: Int, done: (Told?, String) -> Unit) { pool.execute { val t0 = SystemClock.uptimeMillis(); var best: List<Node> = emptyList(); var was = -1; var looks = 0
        while (true) { web = false; drawn = false; views = 0; looks++; pics.clear(); gaps.clear(); val l = runCatching { texts(w, h) }.getOrDefault(emptyList()); val n = l.sumOf { it.text.length }; if (l.isNotEmpty()) best = l; if (n > 0 && n == was || SystemClock.uptimeMillis() - t0 > if (web && best.isEmpty()) WEB else PATIENCE) break; was = n; SystemClock.sleep(130) }
        runCatching { places() }; val seen = runCatching { codes(c) }.getOrDefault(emptyList()); val p = runCatching { Told.of(c, best, w, h, seen, gaps.map { Box(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }) }.getOrNull(); val why = (if (p != null) "given, ${p.rows.size} lines, ${seen.size} codes of ${pics.size} pictures" else if (drawn && !web) "drawn" else "withheld") + (if (web) ", web" else "") + ", $views views, $looks looks, ${SystemClock.uptimeMillis() - t0} ms"; Scene.ui.post { done(p, why) } } }
    /** What the last look met: a page of a browser inside, one large view that says nothing of what it paints, and how many views there were at all. */
    private var web = false; private var drawn = false; private var views = 0; private var room = 0f
    /** Pictures of a page in a browser that may be a code: the browser's engine gives them to services like this one when they ask, and only so are they known here. And the places of pictures that nobody gives. */
    private val pics = ArrayList<AccessibilityNodeInfo>(); private val gaps = ArrayList<Rect>()
    /** Pieces that the app calls unimportant to such services are looked at only for where they stand: a picture, or one large painted sheet. Their words, had they any, are left alone. */
    private fun places() { val i = serviceInfo ?: return; val was = i.flags; i.flags = was or android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS; serviceInfo = i; val big = resources.displayMetrics.density * 84; val end = SystemClock.uptimeMillis() + 700; var n = 0
        fun go(v: AccessibilityNodeInfo, d: Int) { if (d > 90 || n++ > 1500 || SystemClock.uptimeMillis() > end || !v.isVisibleToUser) return; val k = v.className?.toString().orEmpty(); if (k.endsWith("WebView")) return; for (x in 0 until v.childCount) v.getChild(x)?.let { go(it, d + 1) }
            if (v.childCount > 0 || !v.text.isNullOrBlank() || !v.contentDescription.isNullOrBlank() && !k.contains("Image")) return; val b = Rect(); v.getBoundsInScreen(b); if (k.contains("Image") && b.width() > big && b.height() > big && b.width() < 1.7f * b.height() && b.height() < 1.7f * b.width()) gaps += b; if (!k.endsWith("Layout") && b.width().toFloat() * b.height() > room * .4f) drawn = true }
        try { for (w in windows) if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) w.root?.let { if (it.packageName != packageName) go(it, 0) } } finally { i.flags = was; serviceInfo = i } }
    /** Of these pictures only the ones with a QR code in them count; all others are forgotten at once. The engine needs a moment for each. */
    private fun codes(c: Context): List<Told.Seen> { val o = ArrayList<Told.Seen>(); val left = pics.take(6).toMutableList(); val end = SystemClock.uptimeMillis() + PATIENCE + 900
        while (left.isNotEmpty() && SystemClock.uptimeMillis() < end) { val it = left.iterator(); while (it.hasNext()) { val n = it.next(); n.refreshWithExtraData(ASK, Bundle()); val d = n.extras.getByteArray(GIVE)?.takeIf { it.isNotEmpty() } ?: continue; it.remove(); val b = Rect(); n.getBoundsInScreen(b)
                val p = android.graphics.BitmapFactory.decodeByteArray(d, 0, d.size) ?: continue; val white = Bitmap.createBitmap(p.width + 48, p.height + 48, Bitmap.Config.ARGB_8888).also { w -> w.eraseColor(-1); Canvas(w).drawBitmap(p, 24f, 24f, null) }; val q = IntArray(white.width * white.height); white.getPixels(q, 0, white.width, 0, 0, white.width, white.height)
                val l = Qr.find(q, white.width, white.height); white.recycle(); if (l.isEmpty()) { p.recycle(); gaps += b } else o += Told.Seen(l[0].text, p, Box(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())) }; if (left.isNotEmpty()) SystemClock.sleep(90) }
        for (n in left) gaps += Rect().also { n.getBoundsInScreen(it) }; return o }
    private fun texts(w0: Int, h0: Int): List<Node> { room = w0.toFloat() * h0; val o = ArrayList<Node>(); val over = ArrayList<Rect>(); val end = SystemClock.uptimeMillis() + PATIENCE
        for (w in windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.sortedByDescending { it.layer }) { val r = w.root ?: continue; if (r.packageName == packageName) continue; val l = ArrayList<Node>(); walk(r, l, 0, end)
            // what lies under a window of its own over the page can't be seen, so it is not read either
            o += l.filter { n -> over.none { it.contains(((n.l + n.r) / 2).toInt(), ((n.t + n.b) / 2).toInt()) } }; over += Rect().also { w.getBoundsInScreen(it) } }
        return o }
    /** True when something under here had words, so that a group that repeats them is not read twice. */
    private fun walk(n: AccessibilityNodeInfo, o: MutableList<Node>, d: Int, end: Long): Boolean { if (d > 90 || o.size >= 500 || SystemClock.uptimeMillis() > end || !n.isVisibleToUser) return false; views++; if (n.isPassword) return true
        if (n.className?.toString()?.endsWith("WebView") == true) web = true
        var under = false; for (i in 0 until n.childCount) { val k = n.getChild(i) ?: continue; if (walk(k, o, d + 1, end)) under = true }; if (under) return true
        val s = n.text?.takeIf { it.isNotBlank() && !n.isShowingHintText } ?: n.contentDescription?.takeIf { it.isNotBlank() }; val b = Rect(); n.getBoundsInScreen(b); if (n.childCount == 0) { val big = resources.displayMetrics.density * 84; if (b.width() > big && b.height() > big && b.width() < 1.7f * b.height() && b.height() < 1.7f * b.width()) { if (n.availableExtraData?.contains(ASK) == true || n.extras.containsKey(GIVE)) pics += n } }; if (s == null) return false; if (b.width() < 4 || b.height() < 4) return false
        val z = if (n.availableExtraData?.contains(AccessibilityNodeInfo.EXTRA_DATA_RENDERING_INFO_KEY) == true && n.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_RENDERING_INFO_KEY, Bundle())) n.extraRenderingInfo?.textSizeInPx ?: 0f else 0f
        o += Node(s.toString().take(6000), b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), z); return true }

    companion object { @Volatile var me: Hear? = null; private set; private const val PATIENCE = 1600L; private const val WEB = 5000L; private const val ASK = "AccessibilityNodeInfo.requestImageData"; private const val GIVE = "AccessibilityNodeInfo.imageData"; private val pool = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "words") }
        private fun part(c: Context) = ComponentName(c, Hear::class.java)
        /** Turned on in the phone's own settings. */
        fun chosen(c: Context) = runCatching { Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == part(c) } }.getOrDefault(false)
        /** Whether the phone knows of this service at all. Unknown, it stands on no list, and the app is what it was without it. */
        fun known(c: Context) = c.packageManager.getComponentEnabledSetting(part(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        fun known(c: Context, y: Boolean) { if (known(c) != y) runCatching { val m = c.packageManager; m.setComponentEnabledSetting(part(c), if (y) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
            // the phone reads its list of such services anew when an app as a whole has changed, not when one part of it has: "on" and "as installed" are the same to it, and going from one to the other is such a change
            m.setApplicationEnabledSetting(c.packageName, if (m.getApplicationEnabledSetting(c.packageName) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP) } }
        /** The phone's own list holds it: only then is there anything to turn on in its settings. */
        fun listed(c: Context) = runCatching { c.getSystemService(android.view.accessibility.AccessibilityManager::class.java).installedAccessibilityServiceList.any { it.resolveInfo.serviceInfo.let { s -> s.packageName == c.packageName && s.name == Hear::class.java.name } } }.getOrDefault(false)
        /** Off, and off the phone's list too. */
        fun stop(c: Context) { me?.let { s -> runCatching { s.disableSelf() } }; me = null; Scene.ui.postDelayed({ if (me == null) known(c.applicationContext, false) }, 400) }
    }
}

/** The app's words set down where they stand on his screen: a page to select from, with no picture of the real one. */
class Told(val pic: Bitmap, val rows: List<Box>, val lines: List<List<Match.Word>>, val name: String = "نص الشاشة كما يتيحه التطبيق", val codes: List<Qr.Code> = emptyList(), val gaps: List<Box> = emptyList()) {
    /** A code on the page, with the very picture that the page gave. */
    class Seen(val text: String, val pic: Bitmap, val box: Box)
    companion object {
        private val word = Regex("[^\\s\\u00a0]+")
        fun of(c: Context, nodes: List<Node>, w: Int, h: Int, seen: List<Seen> = emptyList(), gaps: List<Box> = emptyList()): Told? { val d = c.resources.displayMetrics.density; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFF5F6FB.toInt()); val g = Canvas(b); val out = ArrayList<Pair<Box, List<Match.Word>>>(); val had = ArrayList<Node>()
            val soft = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); for (z in gaps) { soft.color = 0xFFE6E8F2.toInt(); g.drawRoundRect(RectF(z.l, z.t, z.r, z.b), 14 * d, 14 * d, soft); c.getDrawable(R.drawable.i_lock)?.mutate()?.let { x -> val m = 13 * d; x.setTint(0xFFA3A8C0.toInt()); x.setBounds((z.cx - m).toInt(), (z.cy - m).toInt(), (z.cx + m).toInt(), (z.cy + m).toInt()); x.draw(g) } }
            for (z in seen) g.drawBitmap(z.pic, null, RectF(z.box.l, z.box.t, z.box.r, z.box.b), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            for (n in nodes) { if (seen.any { z -> kotlin.math.abs(z.box.l - n.l) < 3 * d && kotlin.math.abs(z.box.t - n.t) < 3 * d && kotlin.math.abs(z.box.b - n.b) < 3 * d }) continue; val l = n.l.coerceIn(0f, w.toFloat()); val r = n.r.coerceIn(0f, w.toFloat()); val t = n.t.coerceIn(0f, h.toFloat()); val e = n.b.coerceIn(0f, h.toFloat()); if (r - l < 8 * d || e - t < 6 * d || had.any { it.text == n.text && kotlin.math.abs(it.t - n.t) < 4 * d && kotlin.math.abs(it.r - n.r) < 4 * d }) continue; had += n
                val y = lay(n, (r - l).toInt(), e - t, d, (l + r) / 2 > w * .45f); val y0 = t + maxOf(0f, (e - t - y.height) / 2); g.save(); g.translate(l, y0)
                val path = Path(); val f = RectF(); var last = 0
                for (i in 0 until y.lineCount) { if (i > 0 && y0 + y.getLineBottom(i) > e + y.getLineBottom(0) * .3f) break; last = y.getLineBottom(i); val a = y.getLineStart(i); val ws = word.findAll(y.text.subSequence(a, y.getLineEnd(i))).mapNotNull { m -> path.reset(); y.getSelectionPath(a + m.range.first, a + m.range.last + 1, path); path.computeBounds(f, true); if (f.width() < 1) null else Match.Word(m.value, l + f.left, l + f.right, 1f, own = true) }.toList()
                    if (ws.isNotEmpty()) out += Box(ws.minOf { it.x0 }, y0 + y.getLineTop(i), ws.maxOf { it.x1 }, y0 + y.getLineBottom(i)) to ws }
                g.clipRect(0, 0, y.width, last); y.draw(g); g.restore() }
            if (out.isEmpty() && seen.isEmpty()) { b.recycle(); return null }; out.sortWith(compareBy({ it.first.t }, { -it.first.r })); return Told(b, out.map { it.first }, out.map { it.second }, codes = seen.map { Qr.Code(it.text, it.box) }, gaps = gaps) }
        /** A text he shared or marked, set out on pages as large as the screen. */
        fun pages(c: Context, s: String, w: Int, h: Int): List<Told> { val d = c.resources.displayMetrics.density; val rtl = s.any(Order::rtl); val m = 22 * d; val p = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG); p.color = Skin.INK; p.typeface = Typeface.DEFAULT; val t = s.take(60_000)
            fun at(z: Float): StaticLayout { p.textSize = z; return StaticLayout.Builder.obtain(t, 0, t.length, TextPaint(p), maxOf(1, (w - 2 * m).toInt())).setLineSpacing(0f, 1.3f).setTextDirection(if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).build() }
            var z = 21 * d; var y = at(z); while (z > 15 * d && (y.height > h - 2 * m || wide(y, y.width))) { z *= .93f; y = at(z) }
            val o = ArrayList<Told>(); var from = 0; val path = Path(); val f = RectF()
            while (from < y.lineCount && o.size < 40) { val y0 = y.getLineTop(from); var to = from; while (to < y.lineCount && y.getLineBottom(to) - y0 <= h - 2 * m) to++; if (to == from) to++; val high = if (from == 0 && to == y.lineCount) maxOf((y.getLineBottom(to - 1) - y0 + 2 * m).toInt(), minOf(h, (w * .9f).toInt())) else h
                val b = Bitmap.createBitmap(w, high, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFF5F6FB.toInt()); val g = Canvas(b); g.translate(m, m - y0); g.clipRect(0, y0, y.width, y.getLineBottom(to - 1)); y.draw(g); val out = ArrayList<Pair<Box, List<Match.Word>>>()
                for (i in from until to) { val a = y.getLineStart(i); val ws = word.findAll(t.substring(a, y.getLineEnd(i))).mapNotNull { q -> path.reset(); y.getSelectionPath(a + q.range.first, a + q.range.last + 1, path); path.computeBounds(f, true); if (f.width() < 1) null else Match.Word(q.value, m + f.left, m + f.right, 1f, own = true) }.toList(); if (ws.isNotEmpty()) out += Box(ws.minOf { it.x0 }, m - y0 + y.getLineTop(i), ws.maxOf { it.x1 }, m - y0 + y.getLineBottom(i)) to ws }
                if (out.isNotEmpty()) o += Told(b, out.map { it.first }, out.map { it.second }, "النص الذي أرسلته") else b.recycle(); from = to }
            return o }
        /** As large as the app writes it, or as large as its box holds. */
        private fun lay(n: Node, w: Int, h: Float, d: Float, right: Boolean): StaticLayout { val rtl = n.text.any(Order::rtl); val p = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG); p.color = Skin.INK; p.typeface = Typeface.DEFAULT
            fun at(s: Float): StaticLayout { p.textSize = s; return StaticLayout.Builder.obtain(n.text, 0, n.text.length, TextPaint(p), maxOf(1, w)).setIncludePad(false).setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).setAlignment(if (rtl || !right) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE).build() }
            var s = if (n.size > 0) n.size.coerceIn(7 * d, 40 * d) else 19 * d; var y = at(s); while (s > 7 * d && (y.height > h * 1.06f || wide(y, w))) { s *= .94f; y = at(s) }; return y }
        /** A long number is not broken over two lines when smaller letters keep it whole. */
        private fun wide(y: StaticLayout, w: Int) = (0 until y.lineCount - 1).any { val e = y.getLineEnd(it); e in 1 until y.text.length && !y.text[e - 1].isWhitespace() && !y.text[e].isWhitespace() && y.text[e - 1].isLetterOrDigit() && y.text[e].isLetterOrDigit() } || (0 until y.lineCount).any { y.getLineWidth(it) > w + 1 }
    }
}

/** What reading a protected screen's words means, said before it is turned on; and the button that turns it off again. */
class Listen : Activity() {
    private lateinit var root: LinearLayout; private var tried = false
    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; Look.init(this); tried = b?.getBoolean("tried") ?: intent.getBooleanExtra("tried", false); root = Look.col(this); root.layoutDirection = View.LAYOUT_DIRECTION_RTL; root.setBackgroundColor(Look.NIGHT); setContentView(root); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false
        root.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); v.setPadding(dp(14), s.top + dp(6), dp(14), s.bottom + dp(8)); i }; root.addOnLayoutChangeListener { v, l, u, r, d, a, c, e, f -> if (d - u != f - c || r - l != e - a) v.post { draw() } } }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putBoolean("tried", tried) }
    override fun onResume() { super.onResume(); draw(); root.postDelayed({ if (!isDestroyed) draw() }, 900) }
    /** Left without turning it on: the phone forgets the service again. */
    override fun onDestroy() { if (live === this) live = null; if (isFinishing && !Hear.chosen(this)) Hear.known(this, false); super.onDestroy() }
    private fun draw() { if (isDestroyed) return; val w = if (root.width > 0) root.width else windowManager.currentWindowMetrics.bounds.width(); val h = if (root.height > 0) root.height else windowManager.currentWindowMetrics.bounds.height()
        for (n in 0..4) { fill(n); root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); if (root.measuredHeight <= h) break }; root.requestLayout() }
    private fun fill(n: Int) { root.removeAllViews(); val on = Hear.chosen(this); val help = tried && !on
        root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(26f), if (on) 0x665BD8CB else 0x66F6B94A, dp(1)); setPadding(dp(18), dp(15), dp(18), dp(15)); addView(Look.row(this@Listen).apply { addView(Look.icon(this@Listen, if (on) R.drawable.i_check else R.drawable.i_lock, if (on) Look.AQUA else Look.EMBER), lp(dp(26), dp(26))); addView(Look.text(this@Listen, if (on) "قراءة النص مفعّلة" else "قراءة النص متوقّفة", 20f, Look.bold, Look.PEARL).one(), lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) })
            if (n < 3) addView(Look.text(this@Listen, "عندما تمنع شاشةٌ التقاطها، يقرأ «قَبَس» النص الذي يتيحه التطبيق نفسه لتنسخه.", 14f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.12f) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(7))) }, lp(Look.FULL, Look.WRAP))
        if (help) { card("إن منعك الهاتف", if (n > 2) "«معلومات التطبيق»، ثم النقاط الثلاث، ثم «السماح بالإعدادات المقيّدة»." else "اضغط «معلومات التطبيق» أدناه، ثم النقاط الثلاث في أعلى الصفحة، ثم «السماح بالإعدادات المقيّدة». بعدها ارجع واضغط «تفعيل القراءة»." + if (n < 2) " ولا يسمح بها الهاتف ما دامت «الحماية المتقدمة» مفعّلة فيه." else "", Look.EMBER) }
        else if (n < 2) map(n)
        if (n > 3) { if (!help) root.addView(Look.text(this, "قد يعترض عليها بعض تطبيقات المصارف ما دامت مفعّلة.", 13f, Look.reg, Look.MUTED), lp(Look.FULL, Look.WRAP, 0f, dp(6), dp(8), dp(6))) }
        else if (n < 3 || !on && !help) card(if (on) "إن اعترض تطبيق مصرفي" else "قبل أن تفعّلها", if (on) "بعض تطبيقات المصارف تنبّهك أو تتوقّف ما دامت هذه الخدمة مفعّلة. اضغط «إيقاف القراءة»، ويبقى «قَبَس» يعمل كما كان." else "بعض تطبيقات المصارف تنبّهك أو تتوقّف ما دامت خدمةٌ كهذه مفعّلة. إن حدث ذلك فأوقفها من هنا بضغطة، ويبقى «قَبَس» يعمل كما كان.", Look.EMBER)
        root.addView(View(this), lp(1, 0, 1f))
        root.addView(Look.row(this).apply { if (on) addView(Look.button(this@Listen, "إيقاف القراءة", 0, 2) { Hear.stop(this@Listen); tried = false; Toast.makeText(this@Listen, "توقّفت قراءة النص", Toast.LENGTH_SHORT).show(); root.postDelayed({ draw() }, 700) }, lp(0, dp(56), 1.6f)) else addView(Look.button(this@Listen, if (help) "تفعيل القراءة" else "فهمت، تفعيل القراءة", 0, 2) { open() }, lp(0, dp(56), 1.6f))
            addView(if (help) Look.button(this@Listen, "معلومات التطبيق", 0, 0) { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) } } else Look.button(this@Listen, "رجوع", 0, 0) { finish() }, lp(0, dp(56), if (help) 1.5f else 1f).apply { marginStart = dp(9) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10))) }
    /** What can be read and what can't, kind by kind of screen, as the tests on Android 14, 16 and 17 found it. */
    private fun map(n: Int) { val k = Look.col(this); k.background = Look.round(Look.CARD, dp(22f), Look.HAIR, dp(1)); k.setPadding(dp(16), dp(10), dp(16), dp(10)); val l = listOf(true to "نص التطبيق العادي، حتى إن مَنَع التقاط شاشته", true to "صفحات الويب داخل التطبيق", true to "نص أو إيصال أو ملف PDF تشاركه إلى «قَبَس»", false to "نص يحجبه التطبيق عن القراءة", true to "رمز QR في صفحة ويب محميّة، أو رمز تنسخه أو تشاركه", false to "الصور والرموز والنص المرسوم في تطبيق محميّ", false to "كلمات المرور")
        k.addView(Look.text(this, "ما يقرؤه وما لا يقرؤه", 15f, Look.bold, Look.AQUA).one(), lp(Look.FULL, Look.WRAP, 0f, 0, dp(2), 0, dp(3)))
        for ((y, s) in l) k.addView(Look.row(this).apply { minimumHeight = dp(if (n == 0) 29 else 24); contentDescription = (if (y) "يقرأ: " else "لا يقرأ: ") + s; addView(Look.icon(this@Listen, if (y) R.drawable.i_check else R.drawable.i_x, if (y) Look.AQUA else Look.CORAL), lp(dp(17), dp(17))); addView(Look.text(this@Listen, s, 14f, Look.reg, if (y) Look.PEARL else Look.MUTED), lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) })
        if (n == 0) k.addView(Look.text(this, "يعمل عند ضغطك وحده، ولا يحفظ شيئًا ولا يرسله.", 13f, Look.reg, Look.MUTED), lp(Look.FULL, Look.WRAP, 0f, 0, dp(4), 0, dp(2))); root.addView(k, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10))) }
    private fun card(t: String, s: String, col: Int) = root.addView(Look.col(this).apply { background = Look.round(Look.CARD, dp(22f), Look.HAIR, dp(1)); setPadding(dp(16), dp(12), dp(16), dp(12)); addView(Look.text(this@Listen, t, 15f, Look.bold, col).one()); addView(Look.text(this@Listen, s, 14f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.14f) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(5))) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(10)))
    /** The phone's list of such services, a moment after it has heard of this one. */
    private var opening = false
    private fun open() { if (opening) return; opening = true; Hear.known(this, true); tried = true; val since = SystemClock.uptimeMillis(); val app = applicationContext
        fun look() { if (isDestroyed) return; if (Hear.listed(app) || SystemClock.uptimeMillis() - since > 6000) { opening = false; show() } else { if (!said && SystemClock.uptimeMillis() - since > 500) { said = true; Toast.makeText(app, "لحظة…", Toast.LENGTH_SHORT).show() }; root.postDelayed({ look() }, 150) } }
        said = false; look() }
    private var said = false
    private fun show() { val k = ComponentName(this, Hear::class.java).flattenToString(); val i = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(":settings:fragment_args_key", k).putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", k) })
        if (runCatching { startActivity(i) }.isSuccess) Toast.makeText(this, "افتح «التطبيقات المثبّتة» إن وجدتها، ثم «${getString(R.string.hear)}»، وفعّلها.", Toast.LENGTH_LONG).show() else Toast.makeText(this, "افتح إعدادات الهاتف، ثم «إمكانية الوصول».", Toast.LENGTH_LONG).show() }
    companion object { @Volatile var live: Listen? = null; private set }
}
