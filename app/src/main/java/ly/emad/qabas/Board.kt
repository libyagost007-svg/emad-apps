package ly.emad.qabas

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** The frozen screen he works on. What fits the chosen part stands in pills right above its frame, the tools on a strip of glass right under it. */
class Board(private val c: Context, pic: Bitmap, private val host: Host, private val whole: Boolean = true, val told: Told? = null) : FrameLayout(c), Ice.Touch {
    /** Where the board lives: over any app (the phone's assistant) or in a page of its own. */
    interface Host { fun close(); fun go(i: Intent): Boolean; /** Opens something that no intent of ours can name. */ fun run(f: () -> Unit): Boolean; /** A sheet lies over the board: going back closes that first. */ fun held(y: Boolean) {} }
    private class Offer(val label: String, val icon: Int, val text: String, val k: Kind.K?, val bad: Set<Int>, val code: Qr.Say? = null, val hand: Boolean = false, val of: Kind.Found? = null) { val sure get() = bad.isEmpty() && !hand }

    val scene = Scene(c, pic, told); val ice = Ice(c, pic, this, whole)
    private val pills = Look.col(c); private var bar: LinearLayout? = null; private var card: LinearLayout? = null; private var menu: LinearLayout? = null; private val cross = Skin.disk(c, "إغلاق", R.drawable.s_x) { host.close() }; private val bubble = Skin.text(c, "", 13.5f)
    /** Over a page made of an app's words only: says what it is, and steps aside after a while. */
    private val sign = if (told == null) null else Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; background = Look.round(0xFAFFFFFF.toInt(), c.dp(20f)); elevation = c.dp(4f); setPadding(c.dp(14), c.dp(9), c.dp(16), c.dp(9)); contentDescription = told!!.name; addView(Skin.icon(c, R.drawable.i_lock), lp(c.dp(17), c.dp(17))); addView(Skin.text(c, told!!.name, 13f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, lp(Look.WRAP, Look.WRAP).apply { marginStart = c.dp(8) }) }
    private fun top(y: Boolean) { cross.visibility = if (y) VISIBLE else GONE; if (!y) sign?.visibility = GONE }
    private val edge = c.dp(13.5f); private val halo = c.dp(Skin.HALO).toInt(); private var inTop = 0; private var inLow = 0; private var textual = false; private var none = false
    private var goal: Aim.Goal? = null; private var frame: Box? = null; private var sel: List<Page.W> = emptyList()
    private var offers: List<Offer> = emptyList(); private var active = 0; private var busy = false; private var pending: Aim.Goal? = null; private var gone = false; private var turn = 0
    private var fixed: String? = null; private var moved = false; private var many: List<Offer> = emptyList(); private var words = ""; private val copied = HashSet<String>()
    /** For the tests: what is chosen now, and what would be copied. */
    val chosen get() = if (sel.isEmpty()) "" else join(); val target get() = offers.getOrNull(active)?.let { fixed ?: it.text } ?: ""; val sure get() = offers.getOrNull(active)?.sure ?: false; val hand get() = offers.getOrNull(active)?.hand ?: false; val flaw get() = offers.getOrNull(active)?.of?.flaw ?: ""; val marked: Set<Int> get() = offers.getOrNull(active)?.bad ?: emptySet(); val own get() = sel.isNotEmpty() && sel.all { it.w.own }; val ready get() = scene.rows != null && !busy; val said get() = offers.map { it.label }; var last = ""; private set; var trace = ""; private set

    init {
        Look.init(c); layoutDirection = LAYOUT_DIRECTION_RTL; clipChildren = false; addView(ice, LayoutParams(Look.FULL, Look.FULL))
        pills.layoutDirection = LAYOUT_DIRECTION_RTL; pills.clipChildren = false; pills.visibility = GONE; val side = (edge - halo).toInt(); addView(pills, LayoutParams(Look.WRAP, Look.WRAP, Gravity.TOP or Gravity.LEFT).apply { leftMargin = side; rightMargin = side })
        addView(cross, LayoutParams(c.dp(48), c.dp(48), Gravity.TOP or Gravity.LEFT).apply { leftMargin = c.dp(22) })
        bubble.background = Look.round(0xFAFFFFFF.toInt(), c.dp(24f)); bubble.elevation = c.dp(6f); bubble.gravity = Gravity.CENTER; bubble.maxWidth = c.resources.displayMetrics.widthPixels - c.dp(44); bubble.setLineSpacing(0f, 1.12f); bubble.setPadding(c.dp(20), c.dp(11), c.dp(20), c.dp(11)); bubble.visibility = GONE; addView(bubble, LayoutParams(Look.WRAP, Look.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = c.dp(72) })
        sign?.let { v -> addView(v, LayoutParams(Look.WRAP, Look.WRAP, Gravity.TOP or Gravity.RIGHT).apply { rightMargin = edge.toInt(); leftMargin = c.dp(76) }); v.postDelayed({ v.animate().alpha(0f).setDuration(400).withEndAction { v.visibility = GONE }.start() }, 5000) }
        setOnApplyWindowInsetsListener { _, i -> val s = i.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); if (i.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom == 0) edges(); val k = i.getInsets(android.view.WindowInsets.Type.ime()).bottom
            sys = s.bottom; inTop = s.top; inLow = maxOf(s.bottom + footRoom(), k); foot?.let { (it.layoutParams as LayoutParams).bottomMargin = s.bottom + c.dp(8); it.requestLayout() }; panel?.lift(maxOf(s.bottom, k)); (cross.layoutParams as LayoutParams).topMargin = s.top - c.dp(4); sign?.let { (it.layoutParams as LayoutParams).topMargin = s.top + c.dp(2); it.requestLayout() }; (bubble.layoutParams as LayoutParams).bottomMargin = maxOf(s.bottom + footRoom(), k) + c.dp(64); cross.requestLayout(); bubble.requestLayout(); if (!whole) { val tall = if (height > 0) height else (c as? android.app.Activity)?.windowManager?.currentWindowMetrics?.bounds?.height() ?: 9999; val low = tall < c.dp(560); ice.room(inTop + c.dp(if (low) 40 else 104), s.bottom + c.dp(if (low) 14 else 72) + (if (foot != null) c.dp(18) else 0)) }; post { place(false) }; i }
        idle(); scene.fail = { busy = false; if (!gone) { frame = frame ?: pendingBox(); mark(); pending = null; empty("تعذّرت قراءة النص") } }
        scene.find { if (foot != null && scene.rows!!.isEmpty()) bare(); pending?.let { pending = null; take(it) }; hunt(); seek(); if (frame == null && !waiting && drag == 0 && scene.rows!!.isNotEmpty() && told == null && scene.codes.isEmpty() && P.hints(c, "press") < 3) { P.hint(c, "press"); flash("لتحديد جزء من النص: اضغط مطوّلًا على كلمة ثم اسحب", 3000) } }
    }
    private var sys = 0; private var foot: View? = null; private fun footRoom() = if (foot == null) 0 else c.dp(72)
    /** Tools of the page itself, for a picture from the gallery: they stay at the foot of the screen, under everything of the board. */
    fun foot(v: View) { foot = v; addView(v, 1, LayoutParams(Look.WRAP, Look.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)); requestApplyInsets() }
    /** A picture with no writing in it at all: said at once, with what can still be tried. */
    private fun bare() { if (gone || frame != null) return; clear(); val k = Skin.card(c); k.setPadding(c.dp(18), c.dp(14), c.dp(18), c.dp(15)); k.contentDescription = "لا يوجد نص في هذه الصورة"; k.addView(Skin.text(c, "لا يوجد نص في هذه الصورة", 15.5f, Skin.strong)); k.addView(Skin.text(c, "إن كان النص مائلًا على جنبه فاضغط «تدوير»، أو اختر صورة أخرى.", 13.5f, color = Skin.SOFT).apply { setLineSpacing(0f, 1.12f) }, lp(Look.WRAP, Look.WRAP, 0f, 0, c.dp(6))); addView(k, indexOfChild(bubble), LayoutParams(minOf(c.resources.displayMetrics.widthPixels - c.dp(40), c.dp(340)), Look.WRAP, Gravity.CENTER)); card = k }
    fun start() = ice.rise()
    /** Made of words that were handed over, with no picture of the screen behind them. */
    val spoken get() = told != null
    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
    override fun onLayout(z: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(z, l, t, r, b); if (z) systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, r - l, b - t)) }
    private var edged = false
    /** With the phone's swipe navigation, a stroke that starts at the edge would count as "back" and close everything. The phone honours a whole-height exclusion only while its bar is hidden. */
    private fun edges() { if (edged) return; edged = true; windowInsetsController?.let { it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; it.hide(android.view.WindowInsets.Type.navigationBars()) } }
    /** Every phone, account and IBAN number on the screen gets its line by itself. */
    private fun hunt() { scene.hunt(c.dp(9f)) { if (!gone) ice.links(scene.phones()) } }
    /** QR codes: each gets its frame; a stroke that was drawn over one before it was found gets its answer now. */
    private fun seek() { scene.scan { if (!gone && scene.codes.isNotEmpty()) { ice.codes(scene.codes.map { it.box }); val g = goal; if (g == null) { if (frame == null && !waiting) flash("المس رمز QR لقراءته") } else if (!busy && !moved && fixed == null && offers.none { it.code != null } && hits(g).isNotEmpty()) take(g, quiet = true) } } }
    /** The codes he means: touched, crossed by the stroke, or inside the loop. */
    private fun hits(g: Aim.Goal): List<Qr.Code> { val b = g.box; return scene.codes.filter { val z = it.box; if (g.how == Aim.How.AREA) z.cx in b.l..b.r && z.cy in b.t..b.b || minOf(z.r, b.r) - maxOf(z.l, b.l) > z.w * .6f && minOf(z.b, b.b) - maxOf(z.t, b.t) > z.h * .6f else b.cx in z.l..z.r && b.cy in z.t..z.b } }
    private var found: List<Qr.Code> = emptyList()
    private fun named(l: List<Qr.Code>) = l.mapIndexed { i, x -> val s = Qr.say(x.text); Offer(if (l.size > 1) "رمز QR ${i + 1}" else "رمز QR", if (s.k == null) R.drawable.i_tile else sign(s.k), s.copy, s.k, emptySet(), s) }
    fun say(n: List<Node>) { if (n.isNotEmpty()) scene.say(n) { if (!gone) ice.links(scene.phones()); if (!gone && moved && fixed == null) { if (drag != 0) late = true else if (sel.isNotEmpty()) { val was = join(); renew(); if (join() != was) goal?.let { tell(it, false, true) } } }; if (!busy && !moved && fixed == null && scene.rows != null) goal?.let { take(it, quiet = true) } } }
    fun end() { gone = true; ice.stop(); scene.end(); Scene.pool.execute { } }

    // ---- choosing
    /** While the finger draws, nothing covers the screen. */
    override fun drawing(y: Boolean) { for (v in listOf(pills, bar, card)) v?.animate()?.alpha(if (y) 0f else 1f)?.setDuration(if (y) 90 else 160)?.start(); if (y) top(false) else if (frame == null && !waiting) top(true) }
    // A stroke may begin on a button or on the strip: what lies under it can be meant too. A press that starts to travel becomes a stroke.
    private var sx = 0f; private var sy = 0f; private var over = false; private var eat = false
    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean { if (panel != null || foot.let { it != null && it.visibility == VISIBLE && e.actionMasked == 0 && under(it, e.x, e.y) }) return false; when (e.actionMasked) { 0 -> { eat = false; shut = false; sx = e.x; sy = e.y
            // beside an open menu or the correction a touch only closes that, and what he chose stays; a stroke over the picture is a new choice
            if (menu.let { it != null && !under(it, e.x, e.y) }) { unmenu(); eat = true; return true }; if (field != null && card.let { it != null && !under(it, e.x, e.y) }) { hideKeys(); draw(); eat = true; shut = true; return true }
            sx = e.x; sy = e.y; over = field == null && listOf(pills, bar, card).any { it != null && it.visibility == VISIBLE && under(it, e.x, e.y) } }
        2 -> if (over && kotlin.math.hypot(e.x - sx, e.y - sy) > c.dp(9f)) { over = false; val i = (0 until pills.childCount).map { pills.getChildAt(it) }.firstOrNull { sy >= pills.translationY + it.top && sy < pills.translationY + it.bottom }; if (kotlin.math.abs(e.x - sx) > kotlin.math.abs(e.y - sy) && under(pills, sx, sy) && i is HorizontalScrollView && (i.canScrollHorizontally(1) || i.canScrollHorizontally(-1))) return false; val q = android.view.MotionEvent.obtain(e.downTime, e.eventTime, 0, sx, sy, 0); ice.onTouchEvent(q); q.recycle(); return true } }; return false }
    private fun under(v: View, x: Float, y: Float) = x >= v.left + v.translationX && x < v.right + v.translationX && y >= v.top + v.translationY && y < v.bottom + v.translationY
    @Suppress("ClickableViewAccessibility") override fun onTouchEvent(e: android.view.MotionEvent): Boolean { if (eat) { if (e.actionMasked != 2 || field != null || shut || kotlin.math.hypot(e.x - sx, e.y - sy) < c.dp(9f)) return true; eat = false; val q = android.view.MotionEvent.obtain(e.downTime, e.eventTime, 0, sx, sy, 0); ice.onTouchEvent(q); q.recycle() }; return ice.onTouchEvent(e) }
    private var shut = false
    private val waiting get() = busy || pending != null
    override fun began() { turn++; moved = false; goal = null; pending = null; fixed = null; many = emptyList(); copied.clear(); frame = null; sel = emptyList(); offers = emptyList(); textual = false; drag = 0; busy = false; late = false; ice.text(false); ice.select(null, emptyList()); hideKeys(); clear() }
    /** Takes everything he could press off the screen. */
    private fun clear() { bubble.translationY = 0f; bar?.let { removeView(it) }; bar = null; card?.let { removeView(it) }; card = null; unmenu(); pills.removeAllViews(); pills.visibility = GONE }
    private fun unmenu() { menu?.let { removeView(it) }; menu = null }
    override fun drew(xs: FloatArray, ys: FloatArray) { val r = scene.rows; val dp = c.dp(1f) * (scene.shown.width / width.toFloat().coerceAtLeast(1f)).coerceAtLeast(.5f); val g = Aim.goal(xs, ys, r ?: emptyList(), dp); if (r == null) { again = { Aim.goal(xs, ys, scene.rows!!, dp) }; pending = g; reading() } else { again = null; take(g) } }
    private var again: (() -> Aim.Goal)? = null
    override fun framed(b: Box) { val r = scene.rows ?: return; val inside = r.indices.filter { val z = r[it]; z.cy > b.t && z.cy < b.b && minOf(z.r, b.r) - maxOf(z.l, b.l) > 0 }; fixed = null; take(Aim.Goal(Aim.How.AREA, inside, b), keep = true) }
    /** Reads the meant lines and marks the meant words. */
    private fun take(g0: Aim.Goal, quiet: Boolean = false, keep: Boolean = false) {
        val g = again?.invoke() ?: g0; again = null; goal = g; val me = ++turn; val dp = c.dp(1f) * (scene.shown.width / width.toFloat().coerceAtLeast(1f)).coerceAtLeast(.5f); val rows = scene.rows!!
        // a code among what he meant: its patches are no writing, and alone it is the answer
        found = hits(g); val lines0 = if (scene.codes.isEmpty()) g.rows else g.rows.filter { k -> scene.codes.none { z -> rows[k].cx in z.box.l..z.box.r && rows[k].cy in z.box.t..z.box.b } }
        if (found.isNotEmpty() && (g.how != Aim.How.AREA || lines0.isEmpty())) { trace = "${g.how} code"; busy = false; sel = emptyList(); many = emptyList(); words = ""; textual = false; ice.text(false); val d = c.dp(4f); frame = clip(if (keep) g.box else found.map { it.box }.reduce { a, b -> a.join(b) }.grow(d)); mark(); if (!quiet) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); offers = named(found); active = 0; fixed = null; bubble.removeCallbacks(hush); hush.run(); draw(!quiet); return }
        if (g.how == Aim.How.AREA && found.isEmpty() && !quiet && g.box.w > 40 * dp && g.box.h > 40 * dp && maxOf(g.box.w, g.box.h) < 3 * minOf(g.box.w, g.box.h)) scene.look(clip(g.box)) { if (!gone) { ice.codes(scene.codes.map { it.box }); if (goal === g && !busy && !moved && fixed == null && hits(g).isNotEmpty()) take(g, quiet = true, keep = keep) } }
        if (lines0.isEmpty()) { trace = "${g.how} nothing at ${g.box.l.toInt()},${g.box.t.toInt()},${g.box.r.toInt()},${g.box.b.toInt()}"; sel = emptyList(); frame = if (g.how == Aim.How.TOUCH) null else clip(g.box); if (frame == null || told != null) { frame = null; ice.select(null, emptyList()); val z = told?.gaps?.firstOrNull { z -> if (g.how == Aim.How.AREA) z.cx in g.box.l..g.box.r && z.cy in g.box.t..g.box.b else g.box.cx in z.l..z.r && g.box.cy in z.t..z.b }; if (z == null) idle("لا يوجد نص هنا") else kept(z); return }; mark(); empty("لم يُعثر على نص هنا"); return }
        busy = true; trace = "${g.how} rows=${g.rows} box=${g.box.l.toInt()},${g.box.t.toInt()},${g.box.r.toInt()},${g.box.b.toInt()} quiet=$quiet"; if (!quiet) reading()
        scene.read(order(lines0, rows)) { lines -> busy = false; if (me != turn || gone) return@read
            val yes = ArrayList<Page.W>(); val p = page()
            for ((k, ws) in lines) { val l = p.put(k, ws); val b = ws.map { Box(it.x0, rows[k].t, it.x1, rows[k].b) }; val i = Aim.words(g, b, { n -> ws[n].text.count { it.isDigit() } >= 2 }, dp, k); yes += l.filter { it.at in i } }
            // a touch on a number written in groups means all of it
            if (g.how == Aim.How.TOUCH && yes.size == 1) yes += whole(yes[0])
            sel = p.read(yes); if (sel.isEmpty()) { frame = clip(g.box); mark(); empty("لم يُعثر على نص هنا"); return@read }
            val pad = 7 * dp; val u = union().grow(pad, pad * .6f); frame = clip(if (keep) g.box else if (g.how == Aim.How.AREA) u.join(g.box) else u); mark(); if (!quiet) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); tell(g, !quiet)
            if (!quiet && !keep && g.how != Aim.How.AREA && many.size < 2 && P.quick(c) && sure && offers.isNotEmpty()) copy() }
    }
    private fun clip(b: Box) = Box(b.l.coerceAtLeast(0f), b.t.coerceAtLeast(0f), b.r.coerceAtMost(scene.shown.width.toFloat()), b.b.coerceAtMost(scene.shown.height.toFloat()))
    private fun order(k: List<Int>, r: List<Box>) = Page.order(k, r)
    private fun union(): Box { val r = scene.rows!!; return sel.map { Box(it.l, r[it.row].t, it.r, r[it.row].b) }.reduce { a, b -> a.join(b) } }

    // ---- the writing in hand: from one word to another, and word by word
    private var leaf: Page? = null
    /** The lines of this screen; those that were read already are at hand. */
    private fun page(): Page = leaf ?: Page(scene.rows!!) { k -> val z = scene.rows!![k]; scene.codes.any { q -> z.cx in q.box.l..q.box.r && z.cy in q.box.t..q.box.b } }.also { leaf = it }
    private fun line(k: Int): Boolean { if (drag == 0 || !page().has(k)) scene.now(k)?.let { page().put(k, it) }; return page().has(k) }
    /** A number written in groups, or the word alone. */
    private fun whole(w: Page.W): List<Page.W> { val s = scene.phone(w.row, w.at) ?: return listOf(w); return page().line(w.row).filter { it.at in s.from..s.to } }
    private fun unit() = c.dp(1f) * (scene.shown.width / width.toFloat().coerceAtLeast(1f)).coerceAtLeast(.5f)
    /** 1: from the word he pressed on; 2: one more stretch beside what he has; 3, 4: the handle at the beginning, at the end; 5: one word in or out. */
    private var drag = 0; private var base: List<Page.W> = emptyList(); private var pin: List<Page.W> = emptyList(); private var on = 0; private var fx = 0f; private var fy = 0f; private var rest = false; private val asked = HashSet<Int>(); private var late = false
    override fun text(x: Float, y: Float): Boolean = scene.rows != null && page().under(x, y, 16 * unit(), 5 * unit()) != null
    /** A long press on a word takes the writing in hand there: 1 = yes, 0 = nothing is written there, -1 = the lines are not found yet. */
    override fun hold(x: Float, y: Float): Int { if (scene.rows == null) return -1; val k = page().under(x, y, 16 * unit(), 10 * unit()) ?: return 0; if (hits(Aim.Goal(Aim.How.TOUCH, listOf(k), Box(x, y, x, y))).isNotEmpty()) return 0; begin(1, k, x, y); return 1 }
    /** It was no press after all: what was chosen before is chosen again. */
    override fun unhold(): Boolean { val g = prior; prior = emptyList(); turn++; drag = 0; busy = false; sel = g; return g.isNotEmpty() }
    private var prior: List<Page.W> = emptyList()
    override fun tap(x: Float, y: Float) { if (scene.rows == null) return; val k = page().under(x, y, 16 * unit(), 10 * unit()) ?: return; begin(5, k, x, y); rest = true; follow() }
    private fun begin(m: Int, k: Int, x: Float, y: Float) { if (m != 1) base = sel else { prior = if (textual) sel else emptyList(); base = emptyList(); clear(); top(false) }; turn++; drag = m; on = k; fx = x; fy = y; pin = emptyList(); rest = false; asked.clear(); moved = true; fixed = null; goal = null; busy = false; found = emptyList(); px = x; if (line(k)) pinned() else ask(k); if (m == 1) follow() }
    private var px = 0f; private fun pinned() { pin = page().word(on, px)?.let { whole(it) } ?: emptyList() }
    override fun pull(x: Float, y: Float, x0: Float, y0: Float, last: Boolean) { if (drag == 0) { val k = page().under(x0, y0, 16 * unit(), 5 * unit()) ?: return; begin(2, k, x0, y0) }; fx = x; fy = y; rest = last; follow() }
    override fun handle(start: Boolean, x: Float, y: Float, last: Boolean) { if (scene.rows == null || sel.isEmpty()) return; val m = if (start) 3 else 4; if (drag != m) { val g = sel; begin(m, (if (start) g.minBy { page().pos(it) } else g.maxBy { page().pos(it) }).row, x, y) }; fx = x; fy = y; rest = last; follow() }
    /** A line that nobody has read yet: what he sees follows as soon as it is. */
    private fun ask(k: Int) { if (!asked.add(k)) return; val me = turn; busy = true; scene.read(listOf(k)) { m -> if (gone || me != turn || drag == 0) return@read; m[k]?.let { page().put(k, it) }; if (!page().has(k)) page().put(k, emptyList()); if (pin.isEmpty() && k == on) pinned(); follow() } }
    private fun follow() { val p = page(); if (pin.isEmpty() && drag != 3 && drag != 4) { if (p.has(on) && p.line(on).isEmpty()) { if (base.isEmpty()) stop() else if (rest) { sel = base; settle() } }; return }
        val k = if (drag == 5) on else p.row(fx, fy, on) ?: return; if (!line(k)) { ask(k); return }
        val was = sel; val q = (if (drag == 3 || drag == 4) p.edge(k, fx, drag == 3) else p.word(k, fx)) ?: return
        val far = if (drag == 5) emptyList() else p.between(on, k).filter { !line(it) }; far.forEach { ask(it) }
        sel = p.read(when (drag) { 5 -> if (base.containsAll(pin)) base - pin.toSet() else base + pin; 3, 4 -> p.pull(base, q, drag == 3); else -> { val a = pin.minBy { p.pos(it) }; val b = pin.maxBy { p.pos(it) }; (if (drag == 2) base else emptyList()) + if (p.pos(q) < p.pos(a)) p.range(q, b) else p.range(a, if (p.pos(q) > p.pos(b)) q else b) } })
        if (sel.isEmpty()) { stop(); return }
        if (sel != was || frame == null) { performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE); val d = 6 * unit(); frame = clip(union().grow(d, d * .6f)); if (!textual) { textual = true; ice.text(true) }; mark() }
        busy = !rest || far.isNotEmpty(); if (!busy) settle() }
    private fun settle() { drag = 0; busy = false; if (late) renew(); goal = Aim.Goal(Aim.How.AREA, sel.map { it.row }.distinct(), frame!!); trace = "TEXT ${sel.size} words"; tell(goal!!, false, true); hint() }
    /** Nothing is left in hand. */
    private fun stop() { drag = 0; busy = false; sel = emptyList(); frame = null; textual = false; ice.text(false); ice.select(null, emptyList()); idle() }
    /** The app's own words came while he was choosing: the same places, in its spelling. */
    private fun renew() { late = false; if (sel.isEmpty()) return; val p = page(); val old = p.runs(sel); old.map { it[0].row }.distinct().forEach { line(it) }; val l = p.read(p.again(old)); if (l.isNotEmpty()) { sel = l; mark() } }
    /** Said the first few times only. */
    private fun hint() { val n = P.hints(c, "words"); if (n < 3 && told == null) { P.hint(c, "words"); flash("المس كلمة لإضافتها أو إزالتها، واسحب المقبضين لتغيير النطاق", 3400) } }
    private fun mark() { val p = scene.rows ?: return; if (sel.isEmpty()) { ice.select(frame, emptyList()); return }
        fun box(l: List<Page.W>) = RectF(l.minOf { it.l }, p[l[0].row].t, l.maxOf { it.r }, p[l[0].row].b)
        val a = sel.minBy { page().pos(it) }; val b = sel.maxBy { page().pos(it) }; val ra = page().rtl(a.row); val rb = page().rtl(b.row)
        ice.select(frame, page().runs(sel).map(::box), sel.filter { it.w.bad.isNotEmpty() }.map { box(listOf(it)) }, Ice.End(if (ra) a.r else a.l, p[a.row].t, p[a.row].h, ra), Ice.End(if (rb) b.l else b.r, p[b.row].t, p[b.row].h, !rb))
    }

    // ---- understanding
    private fun join(): String { val o = StringBuilder(); var row = -1; for (x in sel) { if (o.isNotEmpty()) o.append(if (x.row != row && !beside(row, x.row)) "\n" else " "); o.append(x.w.text); row = x.row }; return o.toString() }
    /** The same text, letter for letter, with a break wherever a word was left out: two numbers that only stand beside each other because of that are two. */
    private fun apart(t: String): String { val o = StringBuilder(t); var at = 0; for (i in 1 until sel.size) { at += sel[i - 1].w.text.length; if (sel[i].row == sel[i - 1].row && sel[i].at != sel[i - 1].at + 1) o.setCharAt(at, '\n'); at++ }; return o.toString() }
    private fun beside(a: Int, b: Int): Boolean { val r = scene.rows!!; return kotlin.math.abs(r[a].cy - r[b].cy) < r[a].h * .5f }
    private fun tell(g: Aim.Goal, fresh: Boolean = true, exact: Boolean = false) {
        val t = join(); val bad = HashSet<Int>(); val pen = HashSet<Int>(); var at = 0; for (x in sel) { for (i in x.w.bad) bad += at + i; if (x.w.hand) pen += at until at + x.w.text.length; at += x.w.text.length + 1 }
        // a bank number carries its own proof: read from a picture, it must pass it
        val mine = own; val f = Kind.all(apart(t)); val o = ArrayList<Offer>(); val nums = Kind.numbers(f).takeIf { l -> l.distinctBy { it.clean }.size > 1 } ?: emptyList()
        for (x in f) { if (x !in nums && (x.k == Kind.K.NUMBER && f.count { it.k != Kind.K.DATE } > 1 || x.k == Kind.K.AMOUNT && f.any { it.k != Kind.K.AMOUNT && it.k != Kind.K.DATE })) continue; val q = if (x.k != Kind.K.IBAN || mine) bad.filter { it in x.at } else if (Kind.proven(x.clean)) emptyList() else x.at.toList(); val pos = if (q.isEmpty()) emptySet() else if (x.text.length == x.clean.length) q.map { it - x.at.first }.toSet() else places(x, q); if (o.none { it.text == x.clean }) o += Offer(name(x.k), sign(x.k), x.clean, x.k, pos, hand = x.at.any { it in pen }, of = x) }
        val only = f.size == 1 && t.trim().length - f[0].text.length <= 2; if (!only) o += Offer(if (o.isEmpty()) "النص المحدّد" else "النص كله", R.drawable.s_text, t, null, bad + pen.filter { t.getOrNull(it)?.isDigit() == true })
        val seen = named(found); val main = o.indexOfFirst { it.k == Kind.K.PHONE }.takeIf { it >= 0 } ?: o.indexOfFirst { it.k != null && it.k != Kind.K.DATE }; many = o.filter { x -> nums.any { it.clean == x.text } }; words = if (many.isEmpty()) "" else Kind.words(t, nums.map { it.at }); offers = seen + o; active = seen.size + (if (only) 0 else if (many.isNotEmpty()) o.size - 1 else if (!exact && g.how != Aim.How.AREA && main >= 0) main else o.size - 1); fixed = null; draw(fresh)
    }
    /** The digits in doubt, counted inside the cleaned number. */
    private fun places(x: Kind.Found, q: List<Int>): Set<Int> { val raw = Kind.west(x.text); val o = HashSet<Int>(); val lead = x.clean.count { it.isDigit() } - raw.count { it.isDigit() }; var n = 0; val pos = x.clean.indices.filter { x.clean[it].isDigit() }; for (i in raw.indices) { if (raw[i].isDigit()) { if (i + x.at.first in q) pos.getOrNull(n + lead)?.let { o += it }; n++ } }; return o.ifEmpty { x.clean.indices.toSet() } }
    private fun name(k: Kind.K) = when (k) { Kind.K.PHONE -> "رقم هاتف"; Kind.K.IBAN -> "رقم آيبان"; Kind.K.ACCOUNT -> "رقم طويل"; Kind.K.AMOUNT -> "مبلغ"; Kind.K.EMAIL -> "بريد إلكتروني"; Kind.K.LINK -> "رابط"; Kind.K.NUMBER -> "رقم"; Kind.K.DATE -> "تاريخ" }
    private fun sign(k: Kind.K) = when (k) { Kind.K.PHONE -> R.drawable.s_call; Kind.K.IBAN, Kind.K.ACCOUNT -> R.drawable.i_bank; Kind.K.EMAIL -> R.drawable.s_mail; Kind.K.LINK -> R.drawable.s_link; Kind.K.DATE -> R.drawable.s_cal; else -> R.drawable.i_hash }
    private fun copyName(o: Offer) = when (o.k) { null -> "نسخ النص"; Kind.K.LINK -> "نسخ الرابط"; Kind.K.EMAIL -> "نسخ البريد"; Kind.K.AMOUNT -> "نسخ المبلغ"; Kind.K.IBAN -> "نسخ الآيبان"; Kind.K.DATE -> "نسخ التاريخ"; else -> "نسخ الرقم" }

    // ---- what is shown
    private fun idle(t: String = "") { clear(); offers = emptyList(); top(true); if (t.isNotEmpty()) flash(t); ice.home() }
    fun everything() { unmenu(); allOf() }
    private fun allOf() { ice.calm(); textual = false; ice.text(false); val b = Box(0f, 0f, scene.shown.width.toFloat(), scene.shown.height.toFloat()).grow(-c.dp(4f)); val r = scene.rows; if (r == null) { again = { Aim.Goal(Aim.How.AREA, scene.rows!!.indices.toList(), b) }; pending = Aim.Goal(Aim.How.AREA, emptyList(), b); reading() } else take(Aim.Goal(Aim.How.AREA, r.indices.toList(), b)) }
    private fun pendingBox() = clip(pending?.box ?: Box(0f, 0f, scene.shown.width.toFloat(), scene.shown.height.toFloat()))
    /** Reading takes a moment; only when it takes longer than that is it worth a word. */
    private fun reading() { clear(); top(false); val me = turn; postDelayed({ if (!gone && waiting && me == turn) { flash("جارٍ القراءة…"); bubble.removeCallbacks(hush); wait(me) } }, 700) }
    private fun wait(me: Int) { postDelayed({ if (waiting && me == turn && !gone) wait(me) else if (bubble.text == "جارٍ القراءة…") hush.run() }, 60) }
    private fun empty(t: String) { if (told != null) { frame = null; ice.select(null, emptyList()); idle(t); return }; offers = emptyList(); clear(); none = true; top(false); val a = line(); a.pill(dots()); pills.addView(a); pills.visibility = VISIBLE; tools(); flash(t); place(true) }
    /** A picture that the app keeps to itself, a code perhaps: said plainly, with the way that the app itself may offer. */
    private fun kept(z: Box) { offers = emptyList(); clear(); none = true; top(false); frame = clip(z.grow(c.dp(3f))); ice.select(frame, emptyList()); val k = Skin.card(c); k.setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(14)); k.contentDescription = "صورة لا يتيحها التطبيق"
        k.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; addView(Skin.icon(c, R.drawable.i_lock), lp(c.dp(17), c.dp(17))); addView(Skin.text(c, "صورة لا يتيحها التطبيق", 14.5f, Skin.strong).apply { textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(7) }) }, lp(Look.FULL, Look.WRAP))
        k.addView(Skin.text(c, "إن كانت رمز QR فلا يمكن قراءته من هنا. انسخ الرمز من التطبيق نفسه ثم اضغط الزر، أو شاركه منه إلى «قَبَس».", 13.5f, color = Skin.SOFT).apply { setLineSpacing(0f, 1.12f); textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(7))); put(k); card = k
        val a = line(); a.pill(Skin.pill(c, "قراءة المنسوخ", R.drawable.s_copy) { host.go(Intent(c, Ask::class.java).setAction(Ask.PASTE)) }); pills.addView(a); pills.visibility = VISIBLE; place(true) }
    private fun line() = Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; clipChildren = false }
    /** What can be done with a phone number stands whole on the screen: what doesn't fit beside the rest goes to a second line, and nothing hides at the side. */
    private fun fold(a: LinearLayout) { val any = MeasureSpec.UNSPECIFIED; a.measure(any, any); if (width == 0 || a.measuredWidth <= width - 2 * (edge - halo)) { slide(a, 0, false); return }
        val v = (0 until a.childCount).map { a.getChildAt(it) }; a.removeAllViews(); val act = setOf("اتصال", "واتساب", "حفظ جهة"); val up = line(); val low = line(); for (x in v) (if (x.contentDescription in act) up else low).pill(x); slide(up, 0, true); slide(low, 0, false) }
    /** Pills that may be wider than the screen slide under the finger. */
    private fun slide(l: LinearLayout, at: Int, up: Boolean) { val v = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; layoutDirection = LAYOUT_DIRECTION_RTL; clipToPadding = false; addView(l); post { l.getChildAt(at)?.let { scrollTo(if (at == 0) maxOf(0, l.width - width) else (it.left + it.width / 2 - width / 2).coerceIn(0, maxOf(0, l.width - width)), 0) } } }; pills.addView(v, LinearLayout.LayoutParams(Look.WRAP, Look.WRAP).apply { if (up) bottomMargin = -c.dp(7) }) }
    private fun LinearLayout.pill(v: View) { addView(v, LinearLayout.LayoutParams(Look.WRAP, Skin.pillHeight(c)).apply { if (childCount > 0) marginStart = -c.dp(6) }) }
    private fun dots() = Skin.pill(c, "", R.drawable.s_more, "المزيد") { more() }
    private fun draw(fresh: Boolean = true) {
        val o = offers[active]; val bad = if (fixed == null) o.bad else emptySet(); clear(); none = false; top(false)
        // several things in one block: each has its pill, and the one in use is filled
        val each = many.isNotEmpty() && o.k == null && o.code == null && fixed == null
        if (each) each() else if (offers.size > 1) { val l = line(); offers.forEachIndexed { i, x -> l.pill(Skin.pill(c, if (x.k == null || x.code != null || x.text.length > 18) x.label else "\u2066${x.text}\u2069", x.icon, "اختيار " + (if (x.k == null || x.code != null) x.label else x.text), i == active) { active = i; fixed = null; draw(false) }) }; slide(l, active, true) }
        val a = line(); if (o.code == null) a.pill(Skin.pill(c, "", R.drawable.s_text, "تحديد النص", textual) { textual = !textual; ice.text(textual); if (textual) { /* with the words marked, all that is marked is meant */ if (fixed == null) offers.indexOfLast { it.k == null && it.code == null }.let { if (it >= 0) active = it }; hint() }; draw(false) })
        when (o.k) { Kind.K.PHONE -> { a.pill(Skin.pill(c, "اتصال", R.drawable.s_call) { val x = target; if (host.go(Out.call(c, x, o.sure))) last = "call:$x" else flash("لا يوجد تطبيق للاتصال") }); chat { target }?.let { a.pill(it) }; a.pill(keep { target }) }; Kind.K.DATE -> o.of?.let { f -> a.pill(plan(f)) }; Kind.K.LINK -> if (o.of?.flaw == null) a.pill(Skin.pill(c, "فتح الرابط", R.drawable.s_link) { if (host.go(Out.open(target))) last = "open:$target" else flash("لا يوجد تطبيق يفتح الرابط") }); Kind.K.EMAIL -> a.pill(Skin.pill(c, "كتابة رسالة", R.drawable.s_mail) { if (host.go(Out.mail(target))) last = "mail:$target" else flash("لا يوجد تطبيق بريد") }); else -> {} }
        if (each && words.isNotEmpty()) a.pill(Skin.pill(c, "نسخ الكلمات", R.drawable.s_copy) { copy(words) })
        // words with one number among them: what can be done with the number stands ready beside the text itself
        if (o.k == null && o.code == null && fixed == null) offers.filter { it.k != null && it.code == null }.singleOrNull()?.takeIf { it.k == Kind.K.PHONE || it.k == Kind.K.ACCOUNT || it.k == Kind.K.IBAN }?.let { x ->
            if (x.k == Kind.K.PHONE) a.pill(Skin.pill(c, "اتصال", R.drawable.s_call) { if (host.go(Out.call(c, x.text, x.sure))) last = "call:${x.text}" else flash("لا يوجد تطبيق للاتصال") }); if (x.k == Kind.K.PHONE) chat { x.text }?.let { a.pill(it) }; a.pill(Skin.pill(c, copyName(x), R.drawable.s_copy) { copy(x.text) }) }
        a.pill(Skin.pill(c, o.code?.button ?: copyName(o), R.drawable.s_copy) { copy() })
        if (o.code == null && (o.of?.flaw == null || fixed != null) && (o.k == Kind.K.IBAN || o.k == Kind.K.ACCOUNT)) { val g = Kind.group(target); if (g != target) a.pill(Skin.pill(c, "نسخ منسّق", R.drawable.i_bank) { copy(Kind.group(target)) }) }
        // the words themselves: said in the other language, or handed to one of his apps
        if (o.k == null && o.code == null) { if (Tongue.aim(fixed ?: o.text).first != Tongue.Why.NOTHING) a.pill(Skin.pill(c, "ترجمة", R.drawable.s_lang) { translate() }); offers.filter { it.k == Kind.K.DATE }.singleOrNull()?.of?.let { f -> a.pill(plan(f)) }; offers.filter { it.k == Kind.K.PHONE }.singleOrNull()?.takeIf { fixed == null && !each }?.let { x -> a.pill(keep { x.text }) }; a.pill(Skin.pill(c, "إرسال", R.drawable.s_send) { words() }) }
        a.pill(dots()); if (o.k == Kind.K.PHONE) fold(a) else slide(a, 0, false); pills.visibility = VISIBLE
        if (bad.isNotEmpty() || fixed != null || o.hand) doubt(o, bad) else if (o.code != null) reveal(o.code) else o.of?.let { about(it) }
        tools(); place(fresh)
    }
    /** The phone's own page for a new contact, with the number in it, and the words beside it as a name when they can be one. He saves it there himself. */
    private fun keep(n: () -> String) = Skin.pill(c, "حفظ جهة", R.drawable.s_person) { val x = n(); val f = if (sel.isEmpty()) emptyList() else Kind.all(join()); val w = if (f.isEmpty()) "" else Kind.words(join(), f.map { it.at }).trim(' ', ':', '.', '،', '-'); if (host.go(Out.person(x, w.takeIf { it.length in 2..40 && '\n' !in it && it.split(' ').size <= 4 && it.any(Char::isLetter) } ?: ""))) last = "keep:$x" else flash("لا يوجد تطبيق لجهات الاتصال") }
    // ---- WhatsApp
    private val copies: List<Chat.Copy> by lazy { chats ?: Chat.copies(c) }
    /** Only where a WhatsApp is on the phone, and only for a whole number. */
    private fun chat(n: () -> String): View? = if (copies.isEmpty() || Chat.digits(n()) == null) null else Skin.pill(c, "واتساب", R.drawable.s_chat) { talk(n()) }
    /** One copy opens at once; of several he picks one, near his thumb, with the number standing over them. */
    private fun talk(n: String) { val d = Chat.digits(n) ?: return; val l = copies; if (l.size == 1 && !l[0].twin) { chatIn(l[0], d); return }
        open("فتح المحادثة في واتساب") { val doubt = offers.getOrNull(active)?.let { fixed == null && it.text == n && !it.sure } == true; note().apply { visibility = VISIBLE; textDirection = TEXT_DIRECTION_LTR; textAlignment = TEXT_ALIGNMENT_VIEW_START; setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 17f); typeface = Skin.strong; setTextColor(Skin.INK); text = Chat.show(d); contentDescription = "الرقم +$d" }
            if (doubt) note().apply { visibility = VISIBLE; setTextColor(Skin.RED); text = "في الرقم خانات غير مؤكدة، فقارنه بالصورة أولًا." } else if (Chat.wired(d)) note().apply { visibility = VISIBLE; text = "هذا رقم أرضي، وقد لا يكون عليه واتساب." }
            copies(l) { chatIn(it, d) }
            // the way he took to the double last time is the one behind its line now, and the other one stands under it
            l.firstOrNull { it.twin }?.let { k -> if (P.door(c)) line("اختيار من نافذة الهاتف") { P.door(c, false); list(k, d) } else line("فتح النسخة المكررة والرقم منسوخ") { P.door(c, true); door(k, d) } } } }
    private fun chatIn(k: Chat.Copy, d: String) { if (k.twin) { if (P.door(c)) door(k, d) else list(k, d) } else if (host.go(Chat.straight(k, d))) last = "chat:${k.pkg}:$d" else flash("تعذّر فتح المحادثة") }
    /** No app can hand the double a number. The phone's own list can, where the phone offers both in it. */
    private fun list(k: Chat.Copy, d: String) { if (host.go(Chat.list(k, d))) last = "chat:list:$d" else flash("تعذّر فتح نافذة الهاتف") }
    /** Where it doesn't, the double opens on its first page with the number copied, ready to be pasted into its search. */
    private fun door(k: Chat.Copy, d: String) { if (!Out.words(c, "+$d")) { flash("تعذّر النسخ"); return }; val app = c.applicationContext; if (host.run { Chat.door(c, k) }) { last = "chat:door:$d"; Go.word(app, "نُسخ الرقم. اضغط «محادثة جديدة» ثم الصقه في البحث.") } else flash("تعذّر فتح النسخة المكررة") }
    /** The calendar's own page for a new event. Nothing is kept before he presses save there. */
    private fun plan(f: Kind.Found) = Skin.pill(c, "إضافة إلى التقويم", R.drawable.s_cal) { val d = f.date!!; if (host.go(Out.event(d.day!!, d.time, join()))) last = "event:${d.day}" + (d.time?.let { " $it" } ?: "") else flash("لا يوجد تطبيق تقويم") }
    /** What is known of the thing he chose, before he does anything with it: the whole day, a bank number that proves itself, or what is missing. */
    private fun about(f: Kind.Found) { val d = f.date; if (f.flaw != null) info(f.flaw, when (f.k) { Kind.K.LINK -> "ربما قطعه التطبيق أو بقي جزء منه خارج التحديد. يمكنك نسخه كما هو."; Kind.K.IBAN -> "قارنه بالأصل قبل التحويل. يمكنك نسخه كما هو."; else -> "لذلك لا يظهر «اتصال» ولا «حفظ جهة». يمكنك نسخه كما هو." }, R.drawable.s_warn, Skin.RED)
        else if (d?.day != null) info(When.say(d.day), (d.time?.let { "الساعة ${When.say(it)}. " } ?: "طوال اليوم. ") + (if (d.guessed) "السنة غير مكتوبة، فهذا أقرب موعد قادم. " else if (d.day.isBefore(java.time.LocalDate.now())) "هذا التاريخ مضى. " else "") + "تراجعه في التقويم قبل الحفظ.", R.drawable.s_cal, 0xFF1E9E77.toInt())
        else if (f.k == Kind.K.IBAN) info("رقم آيبان صحيح", "\u2066${Kind.group(f.clean)}\u2069", R.drawable.i_check, 0xFF1E9E77.toInt()) }
    private fun info(head: String, body: String, res: Int, color: Int) { val k = Skin.card(c); k.setPadding(c.dp(16), c.dp(11), c.dp(16), c.dp(13)); k.contentDescription = head; k.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; addView(Skin.icon(c, res, color), lp(c.dp(17), c.dp(17))); addView(Skin.text(c, head, 14.5f, Skin.strong, if (color == Skin.RED) color else Skin.INK).apply { maxLines = 2; textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(7) }) }, lp(Look.FULL, Look.WRAP))
        k.addView(Skin.text(c, body, 13f, color = Skin.SOFT).apply { setLineSpacing(0f, 1.12f); textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(5))); put(k); card = k }

    // ---- sheets over the board
    private var panel: Panel? = null; private var talk = 0
    /** For the tests: the translation that stands there, and whether it is all. */
    var spokenNow = ""; private set; var spokenAll = false; private set; var spokenLost: List<String> = emptyList(); private set
    private fun open(t: String, f: Panel.() -> Unit): Panel { unmenu(); panel?.let { removeView(it) }; val p = Panel(c, t, maxOf(sys, 0)) { shut() }; p.f(); addView(p, LayoutParams(Look.FULL, Look.FULL)); if (panel == null) p.rise(); panel = p; bubble.bringToFront(); host.held(true); return p }
    /** Closes what lies over the board. False when there was nothing. */
    fun shut(): Boolean { val p = panel ?: return false; talk++; panel = null; removeView(p); host.held(false); return true }
    /** The chosen lines as they stand on the screen, so that a sentence that ran on into the next line is one again. */
    private fun lines(): List<Tongue.Line> { val r = scene.rows ?: return emptyList(); val o = ArrayList<Tongue.Line>(); var low = Float.NaN; var i = 0; while (i < sel.size) { var j = i; while (j + 1 < sel.size && (sel[j + 1].row == sel[i].row || beside(sel[j].row, sel[j + 1].row))) j++; val s = sel.subList(i, j + 1); val t = s.minOf { r[it.row].t }; val b = s.maxOf { r[it.row].b }; o += Tongue.Line(s.joinToString(" ") { it.w.text }, s.maxOf { it.r } - s.minOf { it.l }, b - t, if (low.isNaN()) 0f else t - low); low = b; i = j + 1 }; return o }
    private fun translate(want: Tongue.To? = null) { val src = fixed ?: join(); if (src.isBlank()) return; val (why, best) = Tongue.aim(src); val to = want ?: best; val me = ++talk; spokenNow = ""; spokenAll = false; spokenLost = emptyList()
        if (why == Tongue.Why.OTHER && want == null) { open("الترجمة بين العربية والإنجليزية فقط") { body(14.5f).text = "النص مكتوب بلغة أخرى، فلا يترجمه «قَبَس» حتى لا يعطيك معنى خاطئًا. يمكنك نسخه وإرساله إلى تطبيق آخر."; buttons(Triple("نسخ النص", R.drawable.s_copy) { copy(src) }, Triple("إغلاق", 0) { shut() }) }; return }
        val l = if (fixed != null) src.split('\n') else Tongue.flow(lines()); val doubt = offers.getOrNull(active)?.bad?.isNotEmpty() == true && fixed == null
        lateinit var t: android.widget.TextView; lateinit var n: android.widget.TextView
        open(if (to == Tongue.To.ARABIC) "من الإنجليزية إلى العربية" else "من العربية إلى الإنجليزية") { round("تبديل الاتجاه", R.drawable.s_swap) { translate(if (to == Tongue.To.ARABIC) Tongue.To.ENGLISH else Tongue.To.ARABIC) }; t = body(); n = note(); buttons(Triple("نسخ الترجمة", R.drawable.s_copy) { if (spokenNow.isNotEmpty()) copy(spokenNow) }, Triple("إرسال", R.drawable.s_send) { if (spokenNow.isNotEmpty()) send(spokenNow) }) }
        t.setTextColor(Skin.SOFT); t.text = "جارٍ الترجمة…"; t.contentDescription = "نص الترجمة"
        if (Tongue.pieces(l, to).none { it.go }) { t.text = if (to == Tongue.To.ARABIC) "النص مكتوب بالعربية أصلًا." else "النص مكتوب بالإنجليزية أصلًا."; spokenAll = true; return }
        Talk.run(c, l, to, { gone || me != talk }) { s, all, lost -> if (s == null) { t.text = "تعذّرت الترجمة. أغلق بعض التطبيقات ثم حاول مرة أخرى."; spokenAll = true; return@run }; spokenNow = s; spokenAll = all; spokenLost = lost; t.setTextColor(Skin.INK); t.text = if (all) s else "$s …"
            val num = src.any { it.isDigit() }; n.visibility = if (all && (num || doubt) || lost.isNotEmpty()) VISIBLE else GONE; if (lost.isNotEmpty()) { n.setTextColor(Skin.RED); n.text = "قارن بالأصل: " + lost.distinct().take(4).joinToString("، ") { "\u2068$it\u2069" } } else if (doubt) { n.setTextColor(Skin.RED); n.text = "في الأصل كلمات غير مؤكدة القراءة، فراجعها قبل الاعتماد على الترجمة." } else { n.setTextColor(0xFF1E9E77.toInt()); n.text = "الأرقام مطابقة للأصل" }; if (all) t.announceForAccessibility(s) } }
    /** Straight to one of his apps, or through the phone's own list. Only apps that are on this phone are shown. */
    private fun send(s: String, link: Boolean = false) { if (s.isEmpty()) return; val l = ArrayList<Panel.App>()
        if (Mine.here(c, Mine.SMS)) l += Panel.App("رسائلي", Mine.icon(c, Mine.SMS), R.drawable.s_mail) { if (host.go(Mine.text(Mine.SMS, s))) last = "sms:$s" else flash("تعذّر فتح «رسائلي»") }
        if (Mine.here(c, Mine.KEYS)) l += Panel.App("مِداد", Mine.icon(c, Mine.KEYS), R.drawable.s_keys) { keys(s) }
        if (link && Mine.here(c, Mine.LOAD)) l += Panel.App("جالب", Mine.icon(c, Mine.LOAD), R.drawable.s_save) { if (host.go(Mine.text(Mine.LOAD, s))) last = "load:$s" else flash("تعذّر فتح «جالب»") }
        fun other() { if (host.go(Out.shareWords(s))) last = "share:$s" else flash("لا يوجد تطبيق للمشاركة") }
        if (l.isEmpty()) { other(); return }; l += Panel.App("تطبيق آخر", null, R.drawable.s_share) { other() }; open("إرسال النص إلى") { apps(l); if (Mine.here(c, Mine.KEYS)) note().apply { visibility = VISIBLE; text = "«مِداد» يضع النص في حافظة لوحة المفاتيح، جاهزًا للّصق في أي مكان." } } }
    /** His keyboard takes what was copied by itself. When another keyboard is in use, that is said, and the phone's own list is one press away. */
    private fun keys(s: String) { if (!Out.words(c, s)) { flash("تعذّر النسخ"); return }; last = "keys:$s"; when (Mine.keys(c)) { 2 -> { shut(); done("النص جاهز في «مِداد»") }; 1 -> open("نُسخ النص، لكن «مِداد» ليس لوحة المفاتيح الحالية") { buttons(Triple("تبديل لوحة المفاتيح", R.drawable.s_keys) { c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker() }, Triple("إغلاق", 0) { shut() }) }
        else -> open("نُسخ النص، لكن «مِداد» غير مفعّل في لوحات المفاتيح") { buttons(Triple("فتح الإعدادات", R.drawable.s_keys) { host.go(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)) }, Triple("إغلاق", 0) { shut() }) } } }

    /** Several numbers: each has its own copy, a phone its call beside it, and the board stays open so that the next one can be taken too. A number read without certainty is shown on its card first. They stand in up to three rows; more of them slide. */
    private fun each() { val room = (width - 2 * (edge - halo)).toInt(); val any = MeasureSpec.UNSPECIFIED; val sets = offers.filter { it.k != null || it.code != null }.map { x -> val g = line(); val short = if (x.text.length > 18) "${x.text.take(4)}…${x.text.takeLast(4)}" else x.text
            if (x !in many) { g.pill(Skin.pill(c, if (x.code != null || x.text.length > 18) x.label else "\u2066${x.text}\u2069", x.icon, "اختيار " + (if (x.code != null) x.label else x.text)) { active = offers.indexOf(x); fixed = null; draw(false) }); return@map g }
            val done = x.text in copied; g.pill(if (!x.sure) Skin.pill(c, "\u2066$short\u2069", R.drawable.s_warn, "مراجعة " + x.text, tint = Skin.RED) { active = offers.indexOf(x); fixed = null; draw(false) } else Skin.pill(c, "\u2066$short\u2069", if (done) R.drawable.i_check else R.drawable.s_copy, "نسخ " + x.text, done) { one(x.text) })
            if (x.k == Kind.K.PHONE) g.addView(Skin.pill(c, "", R.drawable.s_call, "اتصال " + x.text) { if (host.go(Out.call(c, x.text, x.sure))) last = "call:${x.text}" else flash("لا يوجد تطبيق للاتصال") }, LinearLayout.LayoutParams(Look.WRAP, Skin.pillHeight(c)).apply { marginStart = -c.dp(12) })
            if (x.k == Kind.K.PHONE && copies.isNotEmpty() && Chat.digits(x.text) != null) g.addView(Skin.pill(c, "", R.drawable.s_chat, "واتساب " + x.text) { talk(x.text) }, LinearLayout.LayoutParams(Look.WRAP, Skin.pillHeight(c)).apply { marginStart = -c.dp(12) }); g }
        val rows = ArrayList<ArrayList<LinearLayout>>(); var wide = 0; for (g in sets) { g.measure(any, any); val w = g.measuredWidth - c.dp(4); if (rows.isEmpty() || wide + w > room) { rows += arrayListOf(g); wide = w + c.dp(4) } else { rows.last() += g; wide += w } }
        for (r in if (rows.size > 3) sets.chunked((sets.size + 2) / 3) else rows) { val l = line(); for (g in r) l.addView(g, LinearLayout.LayoutParams(Look.WRAP, Skin.pillHeight(c)).apply { if (l.childCount > 0) marginStart = -c.dp(4) }); slide(l, 0, true) } }
    private fun one(t: String) { if (Out.words(c, t)) { last = "copy:$t"; copied += t; performHapticFeedback(HapticFeedbackConstants.CONFIRM); draw(false); flash("تم نسخ الرقم") } else flash("تعذّر النسخ") }
    /** What was read without certainty stands on a card with the same place in the picture enlarged; nothing hides that it needs his eye. */
    private fun doubt(o: Offer, bad: Set<Int>) { val t = fixed ?: o.text; val number = o.k != null && o.k != Kind.K.EMAIL && o.k != Kind.K.LINK; val r = scene.rows!!; val s = sel; val pen = o.hand && fixed == null; val w = s.filter { it.w.bad.isNotEmpty() || it.w.hand }; val k = Skin.card(c); k.setPadding(c.dp(16), c.dp(10), c.dp(8), c.dp(13))
        k.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; addView(Skin.icon(c, if (bad.isEmpty() && !pen) R.drawable.i_check else R.drawable.s_warn, if (bad.isEmpty() && !pen) 0xFF1E9E77.toInt() else Skin.RED), lp(c.dp(17), c.dp(17))); addView(Skin.text(c, if (pen) "رقم بخطّ اليد، قارنه بالصورة" else if (bad.isEmpty()) "صحّحته بنفسك" else o.of?.flaw ?: "قارن الأرقام المعلّمة بالصورة", 13f, Skin.strong, if (bad.isEmpty() && !pen) Skin.INK else Skin.RED).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(7) }); addView(Skin.pill(c, "تصحيح", R.drawable.s_edit) { correct(t) }, LinearLayout.LayoutParams(Look.WRAP, Skin.pillHeight(c))) }, lp(Look.FULL, Look.WRAP))
        if ((bad.isNotEmpty() || pen) && w.isNotEmpty()) { val b = w[0].let { Box(it.w.x0, r[it.row].t, it.w.x1, r[it.row].b) }.grow(c.dp(6f), c.dp(3f)); val z = if (w[0].w.hand) scene.strip(w[0].row, clip(b)) else scene.cut(clip(b)); k.addView(ImageView(c).apply { setImageBitmap(z); scaleType = ImageView.ScaleType.FIT_CENTER; background = Look.round(z.getPixel(0, z.height / 2) or 0xFF000000.toInt(), c.dp(12f)); clipToOutline = true; contentDescription = "الصورة الأصلية مكبّرة" }, lp(Look.FULL, c.dp(if (w[0].w.hand) 56 else 44), 0f, 0, c.dp(2), c.dp(8))) }
        val shown: String; val marks: Set<Int>; if (number) { val q = spaced(t, bad); shown = q.first; marks = q.second } else if (bad.isEmpty()) { shown = t.replace("\n", "  "); marks = emptySet() } else { val b = StringBuilder(); val m = HashSet<Int>(); var at = 0; for (x in t.split(' ', '\n')) { if (x.indices.any { at + it in bad }) { if (b.isNotEmpty()) b.append("   "); for (i in x.indices) { if (at + i in bad) m += b.length; b.append(x[i]) } }; at += x.length + 1 }; shown = b.toString(); marks = m }
        val sp = SpannableString(shown); for (i in marks) if (i < sp.length) { sp.setSpan(ForegroundColorSpan(Skin.RED), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sp.setSpan(UnderlineSpan(), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sp.setSpan(BackgroundColorSpan(0x22D64545), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        k.addView(Skin.text(c, sp, if (number) (if (shown.length > 26) 14.5f else if (shown.length > 20) 17.5f else 22f) else 17f, Skin.strong).apply { gravity = Gravity.CENTER; textDirection = if (number || o.k != null) TEXT_DIRECTION_LTR else TEXT_DIRECTION_FIRST_STRONG_RTL; textAlignment = TEXT_ALIGNMENT_CENTER; if (number) isSingleLine = true else { maxLines = 5; ellipsize = android.text.TextUtils.TruncateAt.END }; contentDescription = t }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9), c.dp(8)))
        put(k); card = k }
    /** What a code holds, all of it, before anything can be done with it: a link says which site it leads to. */
    private fun reveal(s: Qr.Say) { val k = Skin.card(c); k.setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(14)); k.contentDescription = "محتوى الرمز"
        k.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; addView(Skin.icon(c, R.drawable.i_check, 0xFF1E9E77.toInt()), lp(c.dp(17), c.dp(17))); addView(Skin.text(c, s.head, 14.5f, Skin.strong).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; textDirection = TEXT_DIRECTION_RTL; textAlignment = TEXT_ALIGNMENT_VIEW_START }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(7) }) }, lp(Look.FULL, Look.WRAP))
        val rtl = s.show.any(Order::rtl); k.addView(Skin.text(c, s.show, if (s.show.length > 120) 12.5f else 14.5f, color = Skin.SOFT).apply { maxLines = 7; ellipsize = if (s.k == Kind.K.LINK) null else android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.12f); textDirection = if (rtl) TEXT_DIRECTION_RTL else TEXT_DIRECTION_LTR; textAlignment = TEXT_ALIGNMENT_VIEW_START; layoutDirection = if (rtl) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR; contentDescription = s.show }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(7)))
        put(k); card = k }
    private fun put(k: View) { val e = edge.toInt(); addView(k, indexOfChild(bubble), LayoutParams(minOf(width - 2 * e, c.dp(360)).coerceAtLeast(c.dp(200)), Look.WRAP, Gravity.TOP or Gravity.LEFT)) }

    /** The strip under the frame: five tools for the picture, or three for the writing once it is in hand. */
    private fun tools() { val l = if (told != null) listOf<Triple<String, Int, () -> Unit>>(Triple("نسخ النص المحدّد", R.drawable.s_copy) { copy() }, Triple("مشاركة النص", R.drawable.s_share) { words() }) else if (textual) listOf<Triple<String, Int, () -> Unit>>(Triple("تثبيت", R.drawable.s_pin) { pin() }, Triple("نسخ النص المحدّد", R.drawable.s_copy) { copy() }, Triple("مشاركة النص", R.drawable.s_share) { words() }) else listOf<Triple<String, Int, () -> Unit>>(Triple("تحرير", R.drawable.s_edit) { edit() }, Triple("تثبيت", R.drawable.s_pin) { pin() }, Triple("نسخ الصورة", R.drawable.s_copy) { image() }, Triple("مشاركة الصورة", R.drawable.s_share) { sharePic() }, Triple("حفظ", R.drawable.s_save) { save() })
        val b = Look.row(c); b.layoutDirection = LAYOUT_DIRECTION_RTL; b.isClickable = true; for ((n, r, f) in l) b.addView(Skin.disk(c, n, r, f).apply { tooltipText = n }, LinearLayout.LayoutParams(c.dp(43), c.dp(39)))
        b.background = Skin.Glass(c.dp(1f), tiny) { m -> m.setScale(scene.shown.width / tiny.width.toFloat(), scene.shown.height / tiny.height.toFloat()); m.postConcat(ice.rest()); m.postTranslate(-b.translationX, -b.translationY) }; addView(b, indexOfChild(bubble), LayoutParams(Look.WRAP, Look.WRAP, Gravity.TOP or Gravity.LEFT)); bar = b }
    private val tiny: Bitmap by lazy { val p = scene.shown; val a = Bitmap.createScaledBitmap(p, maxOf(4, p.width / 8), maxOf(4, p.height / 8), true); Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(a, maxOf(3, p.width / 32), maxOf(3, p.height / 32), true), maxOf(2, p.width / 72), maxOf(2, p.height / 72), true) }
    private fun more() { if (menu != null) { unmenu(); return }; val k = Skin.card(c); k.setPadding(0, c.dp(7), 0, c.dp(7)); val l = ArrayList<Triple<String, Int, () -> Unit>>(); if (offers.isNotEmpty()) l += Triple("مشاركة النص", R.drawable.s_share) { words() }; l += Triple("تحديد الشاشة كلها", R.drawable.s_all) { unmenu(); allOf() }; l += Triple("صورة من المعرض", R.drawable.i_image) { unmenu(); host.go(Ask.gallery(c)) }; l += Triple("إغلاق", R.drawable.s_x) { host.close() }
        for ((n, r, f) in l) k.addView(Look.row(c).apply { layoutDirection = LAYOUT_DIRECTION_RTL; contentDescription = n; isClickable = true; isFocusable = true; background = Look.press(android.graphics.drawable.ColorDrawable(0), 0f); setPadding(c.dp(18), 0, c.dp(18), 0); addView(Skin.icon(c, r), lp(c.dp(18), c.dp(18))); addView(Skin.text(c, n, 14.5f).apply { maxLines = 1; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(13) }); setOnClickListener { f() } }, lp(Look.FULL, c.dp(44)))
        addView(k, indexOfChild(bubble), LayoutParams(c.dp(206), Look.WRAP, Gravity.TOP or Gravity.LEFT)); menu = k; k.measure(MeasureSpec.makeMeasureSpec(c.dp(206), MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED); val y = pills.translationY + pills.measuredHeight - halo + c.dp(6); k.translationX = (pills.left + pills.translationX + halo).coerceIn(edge, maxOf(edge, width - edge - c.dp(206))); k.translationY = minOf(y, height - inLow - c.dp(6f) - k.measuredHeight); appear(k, false) }
    /** Lays the pills above the frame and the strip under it, and moves the picture when there is no room for them. */
    private fun place(fresh: Boolean) { val f = frame ?: return; if (width == 0) { post { place(fresh) }; return }; if (pills.visibility == GONE && bar == null && field == null) return
        val t0 = inTop + c.dp(6f); val b0 = height - inLow - c.dp(6f); val any = MeasureSpec.UNSPECIFIED; card?.let { it.measure(MeasureSpec.makeMeasureSpec(it.layoutParams.width, MeasureSpec.EXACTLY), any); it.translationX = (width - it.measuredWidth) / 2f }
        if (field != null) { val k = card!!; k.translationY = b0 - k.measuredHeight; if (whole) ice.room(t0.toInt(), (height - k.translationY + c.dp(14)).toInt()); return }
        if (bar == null) { val k = card ?: return; val z = ice.spot(f); pills.measure(any, any); val h = k.measuredHeight + pills.measuredHeight; k.translationY = (z.bottom + c.dp(14f)).coerceIn(t0, maxOf(t0, b0 - h)); pills.translationX = (width - pills.measuredWidth) / 2f - (pills.layoutParams as LayoutParams).leftMargin; pills.translationY = k.translationY + k.measuredHeight + c.dp(4f); if (fresh) { appear(k, false); appear(pills, false) }; return }
        val b = bar!!; if (low(b, fresh, t0, b0)) return; b.measure(any, any); pills.measure(MeasureSpec.makeMeasureSpec((width - 2 * (edge - halo)).toInt(), MeasureSpec.AT_MOST), any); val ph = pills.measuredHeight - 2f * halo; val bh = b.measuredHeight.toFloat(); val gp = c.dp(12f); val gb = c.dp(17f)
        if (whole) ice.room(0, 0); val z = ice.spot(f); var hi = z.top; var lo = z.bottom; var inUp = t0; var inDn = b0; val gc = c.dp(12f)
        // around the frame wherever there is room, the pills over it and the strip under it when both can be; what finds no room lies inside, at the edge of the screen
        fun over(h: Float, g: Float): Float? = if (hi - g - h >= t0) { hi -= g + h; hi } else null
        fun under(h: Float, g: Float): Float? = if (lo + g + h <= b0) { val y = lo + g; lo = y + h; y } else null
        val first = hi - gp - ph >= t0; val by: Float; val py: Float
        if (first) { py = over(ph, gp)!!; by = under(bh, gb) ?: over(bh, gc) ?: (inDn - bh).also { inDn = it - gc } } else { by = under(bh, gb) ?: (inDn - bh).also { inDn = it - gc }; py = under(ph, gp) ?: Float.NaN }
        val cy = card?.let { k -> val h = k.measuredHeight.toFloat(); over(h, gc) ?: under(h, gc) ?: (if (py.isNaN() || z.centerY() > (t0 + b0) / 2) inUp.also { inUp += h + gc } else inDn - h) } ?: 0f; val y0 = if (py.isNaN()) inUp else py
        val pw = pills.measuredWidth; val right = minOf(z.right + halo, width - edge + halo).coerceAtLeast(edge - halo + pw); val lead = (pills.layoutParams as LayoutParams).leftMargin
        pills.translationX = right - pw - lead; pills.translationY = y0 - halo; b.translationX = (z.centerX() - b.measuredWidth / 2f).coerceIn(edge, maxOf(edge, width - edge - b.measuredWidth)); b.translationY = by; b.background?.invalidateSelf(); card?.translationY = cy
        if (fresh) { appear(pills, false); appear(b, true); card?.let { appear(it, false) } } }
    /** With the writing in hand the lines beside it are wanted too, to go on into them or to touch a word there: the same tools stand at the foot of the screen, under his thumb, as long as the choice itself is not there. */
    private fun low(b: View, fresh: Boolean, t0: Float, b0: Float): Boolean { bubble.translationY = 0f; if (!textual || foot != null) return false; val any = MeasureSpec.UNSPECIFIED; b.measure(any, any); pills.measure(MeasureSpec.makeMeasureSpec((width - 2 * (edge - halo)).toInt(), MeasureSpec.AT_MOST), any); val y = b0 - b.measuredHeight; val py = y - c.dp(12f) - (pills.measuredHeight - 2f * halo); val k = card; val cy = if (k == null) py else py - c.dp(12f) - k.measuredHeight
        if (whole) ice.room(0, 0); if (ice.spot(frame!!).bottom + c.dp(30f) > cy || cy < t0) return false
        b.translationX = (width - b.measuredWidth) / 2f; b.translationY = y; b.background?.invalidateSelf(); pills.translationX = (width - pills.measuredWidth) / 2f - (pills.layoutParams as LayoutParams).leftMargin; pills.translationY = py - halo; k?.translationY = cy; bubble.translationY = minOf(0f, cy - c.dp(12f) - (height - (bubble.layoutParams as LayoutParams).bottomMargin)); if (fresh) { appear(pills, false); appear(b, true); k?.let { appear(it, false) } }; return true }
    /** The strip unfolds from its middle; the pills and cards only grow a little. */
    private fun appear(v: View, unfold: Boolean) { v.alpha = 0f; v.scaleX = if (unfold) .35f else .94f; v.scaleY = if (unfold) .8f else .94f; v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(if (unfold) 60 else 30).setDuration(230).setInterpolator(android.view.animation.DecelerateInterpolator(1.7f)).start(); if (unfold && v is ViewGroup) for (i in 0 until v.childCount) v.getChildAt(i).let { it.alpha = 0f; it.animate().alpha(1f).setStartDelay(110).setDuration(170).start() } }
    private fun spaced(t: String, bad: Set<Int>): Pair<String, Set<Int>> { val g = Kind.group(t); if (g == t) return t to bad; val o = HashSet<Int>(); var n = 0; g.forEachIndexed { i, ch -> if (ch != ' ') { if (n in bad) o += i; n++ } }; return g to o }

    // ---- doing, each on its own press
    private fun copy(t: String = target) { if (t.isEmpty()) return; if (Out.words(c, t)) { last = "copy:$t"; done("تم النسخ") } else flash("تعذّر النسخ") }
    private fun piece() = scene.cut(frame ?: Box(0f, 0f, scene.shown.width.toFloat(), scene.shown.height.toFloat()))
    private fun image() { if (Out.copyPic(c, piece())) { last = "image"; done("تم نسخ الصورة") } else flash("تعذّر نسخ الصورة") }
    private fun save() { val u = Out.save(c, piece()); if (u != null) { last = "save:$u"; done("تم الحفظ في الصور") } else flash("تعذّر الحفظ، تحقّق من المساحة المتبقية") }
    private fun sharePic() { if (host.go(Out.sharePic(c, piece()))) last = "sharePic" }
    private fun words() = send(target, offers.getOrNull(active)?.k == Kind.K.LINK)
    private fun edit() { val u = Out.temp(c, piece()); if (host.go(Intent(c, Edit::class.java).setData(u))) last = "edit" }
    private fun pin() { val u = Out.temp(c, piece()); if (host.go(Intent(c, Pin::class.java).setData(u))) last = "pin" }
    private fun done(s: String) { flash(s); turn++; performHapticFeedback(HapticFeedbackConstants.CONFIRM); postDelayed({ if (!gone) host.close() }, 620) }
    private fun flash(s: String, ms: Long = 1500) { bubble.text = s; bubble.visibility = VISIBLE; bubble.announceForAccessibility(s); bubble.removeCallbacks(hush); bubble.postDelayed(hush, ms) }
    private val hush = Runnable { bubble.visibility = GONE }

    private var field: android.widget.EditText? = null
    /** He types the right digits himself, with the picture in front of him. */
    private fun correct(t: String) { val k = card ?: return; val e = android.widget.EditText(c); val o = offers[active]; e.setText(t); e.typeface = Skin.strong; e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 20f); e.setTextColor(Skin.INK); e.background = Look.round(0xFFF0F3FA.toInt(), c.dp(14f), 0xFF9CC4FF.toInt(), c.dp(1)); e.setPadding(c.dp(12), c.dp(9), c.dp(12), c.dp(9)); e.contentDescription = "تصحيح الرقم"; e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        if (o.k != null && o.k != Kind.K.IBAN && o.k != Kind.K.EMAIL && o.k != Kind.K.LINK) { e.inputType = android.text.InputType.TYPE_CLASS_PHONE; e.textDirection = TEXT_DIRECTION_LTR; e.gravity = Gravity.CENTER } else { e.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or if (o.k == null) android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0; e.maxLines = 6 }
        pills.visibility = GONE; bar?.let { removeView(it) }; bar = null; unmenu(); k.removeViewAt(k.childCount - 1); (k.getChildAt(0) as ViewGroup).removeViewAt(2); k.addView(e, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9), c.dp(8))); k.addView(Skin.pill(c, "اعتماد التصحيح", R.drawable.i_check, on = true) { accept(e) }, LinearLayout.LayoutParams(Look.WRAP, c.dp(38) + 2 * halo).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = c.dp(4); marginEnd = c.dp(4) }); e.setOnEditorActionListener { _, a, _ -> if (o.k != null || a == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { accept(e); true } else false }; field = e; place(false)
        e.requestFocus(); e.setSelection(e.text.length); e.postDelayed({ c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(e, 0) }, 120) }
    private fun accept(e: android.widget.EditText) { fixed = e.text.toString().trim().ifEmpty { null }; hideKeys(); if (offers.isNotEmpty()) draw() }
    private fun hideKeys() { field?.let { c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }; field = null }
    companion object { /** For the tests: the copies that count as being here. */ @JvmField @Volatile var chats: List<Chat.Copy>? = null }
}
