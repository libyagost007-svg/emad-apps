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

/** The frozen screen he works on. What was understood stands at the top; everything to press stands at the bottom, near the thumb. */
class Board(private val c: Context, pic: Bitmap, private val host: Host, whole: Boolean = true) : FrameLayout(c), Ice.Touch {
    /** Where the board lives: over any app (the phone's assistant) or in a page of its own. */
    interface Host { fun close(); fun go(i: Intent): Boolean }
    private class Ref(val row: Int, val w: Match.Word)
    private class Offer(val label: String, val icon: Int, val text: String, val k: Kind.K?, val bad: Set<Int>)

    val scene = Scene(c, pic); val ice = Ice(c, pic, this, whole)
    private val banner = Look.col(c); private val dock = Look.col(c); private val bubble = Look.text(c, "", 15f, Look.med, Look.PEARL).center()
    private var goal: Aim.Goal? = null; private var frame: Box? = null; private var flat: List<Ref> = emptyList(); private var from = 0; private var till = -1
    private var offers: List<Offer> = emptyList(); private var active = 0; private var busy = false; private var pending: Aim.Goal? = null; private var gone = false; private var turn = 0
    private var fixed: String? = null; private var moved = false
    /** For the tests: what is chosen now, and what would be copied. */
    val chosen get() = if (till < from) "" else join(); val target get() = offers.getOrNull(active)?.let { fixed ?: it.text } ?: ""; val sure get() = offers.getOrNull(active)?.bad?.isEmpty() ?: false; val own get() = till >= from && flat.subList(from, till + 1).all { it.w.own }; val ready get() = scene.rows != null && !busy; val said get() = offers.map { it.label }; var last = ""; private set; var trace = ""; private set

    init {
        Look.init(c); layoutDirection = LAYOUT_DIRECTION_RTL; addView(ice, LayoutParams(Look.FULL, Look.FULL))
        val g = c.dp(10); banner.background = Look.round(Look.DEEP, c.dp(24f), Look.HAIR, c.dp(1)); banner.setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(13)); addView(banner, LayoutParams(Look.FULL, Look.WRAP, Gravity.TOP).apply { setMargins(g, g, g, 0) })
        dock.background = Look.round(Look.DEEP, c.dp(28f), Look.HAIR, c.dp(1)); dock.setPadding(c.dp(12), c.dp(11), c.dp(12), c.dp(9)); addView(dock, LayoutParams(Look.FULL, Look.WRAP, Gravity.BOTTOM).apply { setMargins(g, 0, g, g) })
        bubble.background = Look.round(0xF2303358.toInt(), c.dp(22f)); bubble.setPadding(c.dp(22), c.dp(12), c.dp(22), c.dp(11)); bubble.visibility = GONE; addView(bubble, LayoutParams(Look.WRAP, Look.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = c.dp(180) })
        dock.isClickable = true // a stroke may begin on the banner: what lies under it can be meant too
        setOnApplyWindowInsetsListener { _, i -> val s = i.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); if (i.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom == 0) edges(); val k = i.getInsets(android.view.WindowInsets.Type.ime()).bottom
            (banner.layoutParams as LayoutParams).topMargin = s.top + c.dp(6); (dock.layoutParams as LayoutParams).bottomMargin = maxOf(s.bottom + c.dp(6), if (k > 0) k + c.dp(6) else 0); banner.requestLayout(); dock.requestLayout(); i }
        val l = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (height > 0) ice.room(banner.bottom, height - dock.top) }; banner.addOnLayoutChangeListener(l); dock.addOnLayoutChangeListener(l)
        idle(); scene.fail = { busy = false; pending = null; if (!gone) { empty("تعذّرت قراءة النص", "ما زال بإمكانك نسخ الصورة أو حفظها أو مشاركتها.") } }
        scene.find { pending?.let { pending = null; take(it) } }
    }
    fun start() = ice.rise()
    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
    override fun onLayout(z: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(z, l, t, r, b); if (z) systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, r - l, b - t)) }
    private var edged = false
    /** With the phone's swipe navigation, a stroke that starts at the edge would count as "back" and close everything. The phone honours a whole-height exclusion only while its bar is hidden. */
    private fun edges() { if (edged) return; edged = true; windowInsetsController?.let { it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; it.hide(android.view.WindowInsets.Type.navigationBars()) } }
    fun say(n: List<Node>) { if (n.isNotEmpty()) scene.say(n) { if (!busy && !moved && fixed == null && scene.rows != null) goal?.let { take(it, quiet = true) } } }
    fun end() { gone = true; ice.stop(); scene.end(); Scene.pool.execute { } }

    // ---- choosing
    /** While the finger draws, nothing covers the screen. */
    override fun drawing(y: Boolean) { for (v in listOf(banner, dock)) v.animate().alpha(if (y) .12f else 1f).setDuration(if (y) 110 else 160).start() }
    override fun began() { turn++; moved = false; goal = null; pending = null; fixed = null; frame = null; from = 0; till = -1; offers = emptyList(); ice.select(null, emptyList(), emptyList(), null, true, 0f); hideKeys() }
    override fun drew(xs: FloatArray, ys: FloatArray) { val r = scene.rows; val dp = c.dp(1f) * (scene.shown.width / width.toFloat().coerceAtLeast(1f)).coerceAtLeast(.5f); val g = Aim.goal(xs, ys, r ?: emptyList(), dp); if (r == null) { again = { Aim.goal(xs, ys, scene.rows!!, dp) }; pending = g; reading() } else { again = null; take(g) } }
    private var again: (() -> Aim.Goal)? = null
    override fun framed(b: Box) { val r = scene.rows ?: return; val inside = r.indices.filter { val z = r[it]; z.cy > b.t && z.cy < b.b && minOf(z.r, b.r) - maxOf(z.l, b.l) > 0 }; fixed = null; take(Aim.Goal(Aim.How.AREA, inside, b), keep = true) }
    /** Reads the meant lines and marks the meant words. */
    private fun take(g0: Aim.Goal, quiet: Boolean = false, keep: Boolean = false) {
        val g = again?.invoke() ?: g0; again = null; goal = g; val me = ++turn; val dp = c.dp(1f) * (scene.shown.width / width.toFloat().coerceAtLeast(1f)).coerceAtLeast(.5f); val rows = scene.rows!!
        if (g.rows.isEmpty()) { trace = "${g.how} nothing at ${g.box.l.toInt()},${g.box.t.toInt()},${g.box.r.toInt()},${g.box.b.toInt()}"; flat = emptyList(); from = 0; till = -1; frame = if (g.how == Aim.How.TOUCH) null else clip(g.box); if (frame == null) { idle("لا يوجد نص هنا", "مرّر إصبعك على رقم أو نص، أو ارسم دائرة حول جزء من الشاشة."); return }; mark(); empty("لم يُعثر على نص هنا", "يمكنك نسخ هذا الجزء صورةً أو حفظه أو مشاركته."); return }
        busy = true; trace = "${g.how} rows=${g.rows} box=${g.box.l.toInt()},${g.box.t.toInt()},${g.box.r.toInt()},${g.box.b.toInt()} quiet=$quiet"; if (!quiet) reading()
        scene.read(order(g.rows, rows)) { lines -> busy = false; if (me != turn || gone) return@read
            val all = ArrayList<Ref>(); val yes = ArrayList<Int>()
            for ((k, ws) in lines) { val at = all.size; for (w in ws) all += Ref(k, w); val b = ws.map { Box(it.x0, rows[k].t, it.x1, rows[k].b) }; for (i in Aim.words(g, b, { n -> ws[n].text.count { it.isDigit() } >= 2 }, dp)) yes += at + i }
            flat = all; if (yes.isEmpty()) { from = 0; till = -1; frame = clip(g.box); mark(); empty("لم يُعثر على نص هنا", "يمكنك نسخ هذا الجزء صورةً أو حفظه أو مشاركته."); return@read }
            from = yes.min(); till = yes.max(); val pad = 7 * dp; val u = union().grow(pad, pad * .6f); frame = clip(if (keep) g.box else if (g.how == Aim.How.AREA) u.join(g.box) else u); mark(); if (!quiet) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); tell(g)
            if (!quiet && !keep && g.how != Aim.How.AREA && P.quick(c) && sure && offers.isNotEmpty()) copy() }
    }
    private fun clip(b: Box) = Box(b.l.coerceAtLeast(0f), b.t.coerceAtLeast(0f), b.r.coerceAtMost(scene.shown.width.toFloat()), b.b.coerceAtMost(scene.shown.height.toFloat()))
    /** Top to bottom, and on one height from the right. */
    private fun order(k: List<Int>, r: List<Box>): List<Int> { val left = k.sortedBy { r[it].cy }.toMutableList(); val o = ArrayList<Int>(); while (left.isNotEmpty()) { val a = r[left[0]]; val row = left.filter { kotlin.math.abs(r[it].cy - a.cy) < a.h * .5f }; left.removeAll(row); o += row.sortedByDescending { r[it].cx } }; return o }
    private fun union(): Box { val r = scene.rows!!; return flat.subList(from, till + 1).map { Box(it.w.x0, r[it.row].t, it.w.x1, r[it.row].b) }.reduce { a, b -> a.join(b) } }
    override fun handle(start: Boolean, x: Float, y: Float, last: Boolean) {
        val r = scene.rows ?: return; if (flat.isEmpty()) return
        moved = true; val k = flat.indices.minByOrNull { val z = r[flat[it].row]; val w = flat[it].w; maxOf(0f, maxOf(z.t - y, y - z.b)) * 3 + kotlin.math.abs(z.cy - y) * .2f + maxOf(0f, maxOf(w.x0 - x, x - w.x1)) }!!
        val a = if (start) minOf(k, till) else from; val b = if (start) till else maxOf(k, from); if (a != from || b != till) { from = a; till = b; fixed = null; performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE); val d = c.dp(6f); val u = union().grow(d, d * .6f); frame = clip(if (goal?.how == Aim.How.AREA) goal!!.box.join(u) else u); mark() }; if (last) tell(goal!!)
    }
    private fun mark() {
        if (till < from) { ice.select(frame, emptyList(), emptyList(), null, true, 0f); return }
        val r = scene.rows!!; val s = flat.subList(from, till + 1); val marks = s.groupBy { it.row }.map { (k, l) -> RectF(l.minOf { it.w.x0 }, r[k].t, l.maxOf { it.w.x1 }, r[k].b) }; val bad = s.filter { it.w.bad.isNotEmpty() }.map { RectF(it.w.x0, r[it.row].t, it.w.x1, r[it.row].b) }
        val a = s.first(); val b = s.last(); val rtl = s.any { x -> x.w.text.any(Order::rtl) }; val ra = r[a.row]; val rb = r[b.row]
        ice.select(frame, marks, bad, PointF(if (rtl) a.w.x1 else a.w.x0, ra.t) to PointF(if (rtl) b.w.x0 else b.w.x1, rb.t), rtl, rb.h)
    }

    // ---- understanding
    private fun join(): String { val s = flat.subList(from, till + 1); val o = StringBuilder(); var row = -1; for (x in s) { if (o.isNotEmpty()) o.append(if (x.row != row && !beside(row, x.row)) "\n" else " "); o.append(x.w.text); row = x.row }; return o.toString() }
    private fun beside(a: Int, b: Int): Boolean { val r = scene.rows!!; return kotlin.math.abs(r[a].cy - r[b].cy) < r[a].h * .5f }
    private fun tell(g: Aim.Goal) {
        val t = join(); val bad = HashSet<Int>(); var at = 0; for (x in flat.subList(from, till + 1)) { for (i in x.w.bad) bad += at + i; at += x.w.text.length + 1 }
        // a bank number carries its own proof: read from a picture, it must pass it
        val mine = flat.subList(from, till + 1).all { it.w.own }; val f = Kind.all(t); val o = ArrayList<Offer>()
        for (x in f) { if (x.k == Kind.K.NUMBER && f.size > 1 || x.k == Kind.K.AMOUNT && f.any { it.k != Kind.K.AMOUNT }) continue; val q = if (x.k != Kind.K.IBAN || mine) bad.filter { it in x.at } else if (Kind.proven(x.clean)) emptyList() else x.at.toList(); val pos = if (q.isEmpty()) emptySet() else if (x.text.length == x.clean.length) q.map { it - x.at.first }.toSet() else places(x, q); if (o.none { it.text == x.clean }) o += Offer(name(x.k), sign(x.k), x.clean, x.k, pos) }
        val only = f.size == 1 && t.trim().length - f[0].text.length <= 2; if (!only) o += Offer(if (o.isEmpty()) "النص المحدّد" else "النص كله", R.drawable.i_text, t, null, bad)
        val main = o.indexOfFirst { it.k == Kind.K.PHONE }.takeIf { it >= 0 } ?: o.indexOfFirst { it.k != null }; offers = o; active = if (only) 0 else if (g.how != Aim.How.AREA && main >= 0) main else o.size - 1; fixed = null; draw()
    }
    /** The digits in doubt, counted inside the cleaned number. */
    private fun places(x: Kind.Found, q: List<Int>): Set<Int> { val raw = Kind.west(x.text); val o = HashSet<Int>(); val lead = x.clean.count { it.isDigit() } - raw.count { it.isDigit() }; var n = 0; val pos = x.clean.indices.filter { x.clean[it].isDigit() }; for (i in raw.indices) { if (raw[i].isDigit()) { if (i + x.at.first in q) pos.getOrNull(n + lead)?.let { o += it }; n++ } }; return o.ifEmpty { x.clean.indices.toSet() } }
    private fun name(k: Kind.K) = when (k) { Kind.K.PHONE -> "رقم هاتف"; Kind.K.IBAN -> "رقم آيبان"; Kind.K.ACCOUNT -> "رقم طويل"; Kind.K.AMOUNT -> "مبلغ"; Kind.K.EMAIL -> "بريد إلكتروني"; Kind.K.LINK -> "رابط"; Kind.K.NUMBER -> "رقم" }
    private fun sign(k: Kind.K) = when (k) { Kind.K.PHONE -> R.drawable.i_call; Kind.K.IBAN, Kind.K.ACCOUNT -> R.drawable.i_bank; Kind.K.EMAIL -> R.drawable.i_mail; Kind.K.LINK -> R.drawable.i_link; else -> R.drawable.i_hash }
    private fun copyName(o: Offer) = when (o.k) { null -> "نسخ النص"; Kind.K.LINK -> "نسخ الرابط"; Kind.K.EMAIL -> "نسخ البريد"; Kind.K.AMOUNT -> "نسخ المبلغ"; else -> "نسخ الرقم" }
    private fun count(o: Offer): String { val t = fixed ?: o.text; return if (o.k == null) { val n = t.split(Regex("\\s+")).count { it.isNotEmpty() }; when { n == 1 -> "كلمة واحدة"; n == 2 -> "كلمتان"; n <= 10 -> "$n كلمات"; else -> "$n كلمة" } } else if (o.k == Kind.K.EMAIL || o.k == Kind.K.LINK) "" else { val n = t.count { it.isDigit() }; if (n in 3..10) "$n أرقام" else "$n رقمًا" } }

    // ---- what is shown
    private fun head(title: String, res: Int, side: String, col: Int) = Look.row(c).apply { addView(Look.icon(c, res, col), lp(c.dp(19), c.dp(19))); addView(Look.text(c, title, 14.5f, Look.bold, Look.PEARL).one(), lp(0, Look.WRAP, 1f, 0, 0, c.dp(8), 0).apply { marginStart = c.dp(8) }); if (side.isNotEmpty()) addView(Look.text(c, side, 12f, Look.med, Look.MUTED).one(), lp(Look.WRAP, Look.WRAP)) }
    private fun note(title: String, body: String, res: Int, col: Int) { banner.removeAllViews(); banner.addView(head(title, res, "", col)); banner.addView(Look.text(c, body, 13.5f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.12f) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(6))) }
    private fun idle(t: String = "حدّد ما تريد", b: String = "مرّر إصبعك على رقم أو نص، أو ارسم دائرة حول جزء من الشاشة.") { note(t, b, R.drawable.i_full, Look.EMBER); dock.removeAllViews(); dock.addView(Look.row(c).apply { addView(Look.button(c, "إغلاق", R.drawable.i_x, 0) { host.close() }, lp(0, c.dp(50), 1f)); addView(Look.button(c, "الشاشة كلها", R.drawable.i_full, 0) { allOf() }, lp(0, c.dp(50), 1f).apply { marginStart = c.dp(9) }) }); offers = emptyList(); ice.home() }
    private fun allOf() { ice.calm(); val b = Box(0f, 0f, scene.shown.width.toFloat(), scene.shown.height.toFloat()); val inset = c.dp(4f); val r = scene.rows; if (r == null) { again = { Aim.Goal(Aim.How.AREA, scene.rows!!.indices.toList(), b.grow(-inset)) }; pending = Aim.Goal(Aim.How.AREA, emptyList(), b.grow(-inset)); reading() } else take(Aim.Goal(Aim.How.AREA, r.indices.toList(), b.grow(-inset))) }
    private fun reading() { note("جارٍ القراءة…", "لحظة واحدة.", R.drawable.i_text, Look.AQUA) }
    private fun empty(t: String, b: String) { offers = emptyList(); note(t, b, R.drawable.i_image, Look.MUTED); dock.removeAllViews(); dock.addView(Look.row(c).apply { addView(Look.button(c, "نسخ الصورة", R.drawable.i_image, 2) { image() }, lp(0, c.dp(52), 1f)) }); tools() }
    private fun draw() {
        val o = offers[active]; val t = fixed ?: o.text; val bad = if (fixed == null) o.bad else emptySet(); val s = flat.subList(from, till + 1); banner.removeAllViews()
        banner.addView(head(o.label, o.icon, count(o), if (bad.isEmpty()) Look.EMBER else Look.CORAL))
        val number = o.k != null && o.k != Kind.K.EMAIL && o.k != Kind.K.LINK; val sp = SpannableString(if (number) spaced(t, bad).first else t); val marks = if (number) spaced(t, bad).second else bad
        for (i in marks) if (i < sp.length) { sp.setSpan(ForegroundColorSpan(Look.CORAL), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sp.setSpan(UnderlineSpan(), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sp.setSpan(BackgroundColorSpan(0x30FF8166), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        val v = Look.text(c, sp, if (number) (if (t.length > 20) 19f else 25f) else if (t.length < 60) 18f else 15.5f, if (number) Look.bold else Look.med, Look.PEARL)
        if (number || o.k != null) { v.textDirection = TEXT_DIRECTION_LTR; v.center(); v.isSingleLine = number } else { v.maxLines = 5; v.ellipsize = android.text.TextUtils.TruncateAt.END; v.textDirection = TEXT_DIRECTION_FIRST_STRONG_RTL; v.setLineSpacing(0f, 1.1f) }
        v.contentDescription = t; banner.addView(v, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9)))
        if (bad.isNotEmpty()) { // the same place in the picture, enlarged, right under what was read
            val r = scene.rows!!; val w = s.filter { it.w.bad.isNotEmpty() }; val b = w.map { Box(it.w.x0, r[it.row].t, it.w.x1, r[it.row].b) }.take(1).reduce { a, x -> a.join(x) }.grow(c.dp(6f), c.dp(3f)); val im = ImageView(c); val z = scene.cut(clip(b)); im.setImageBitmap(z); im.scaleType = ImageView.ScaleType.FIT_CENTER; im.background = Look.round(z.getPixel(0, z.height / 2) or 0xFF000000.toInt(), c.dp(10f)); im.clipToOutline = true; im.contentDescription = "الصورة الأصلية مكبّرة"; banner.addView(im, lp(Look.FULL, c.dp(46), 0f, 0, c.dp(9)))
            banner.addView(Look.row(c).apply { addView(Look.icon(c, R.drawable.i_warn, Look.CORAL), lp(c.dp(18), c.dp(18))); addView(Look.text(c, "قارن الأرقام المعلّمة بالصورة قبل النسخ.", 13f, Look.med, Look.CORAL), lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(7) }); addView(Look.button(c, "تصحيح", 0, 0) { correct(t) }, lp(Look.WRAP, c.dp(38))) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9))) }
        else { val mine = s.all { it.w.own }; banner.addView(Look.row(c).apply { gravity = Gravity.CENTER_VERTICAL; addView(Look.icon(c, R.drawable.i_check, Look.AQUA), lp(c.dp(16), c.dp(16))); addView(Look.text(c, if (fixed != null) "صحّحته بنفسك" else if (mine) "النص من التطبيق نفسه" else if (number) "قُرئ من الصورة أكثر من مرة وتطابق" else "قُرئ من الصورة", 12.5f, Look.med, Look.MUTED).one(), lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(6) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(8))) }
        dock.removeAllViews()
        if (offers.size > 1) { val line = Look.row(c); offers.forEachIndexed { i, x -> val on = i == active; val r = c.dp(17f); val q = Look.row(c).apply { gravity = Gravity.CENTER; background = Look.press(Look.round(if (on) 0x33F6B94A else Look.CARD, r, if (on) Look.EMBER else Look.HAIR, c.dp(1)), r); setPadding(c.dp(13), 0, c.dp(13), 0); isClickable = true; val l = if (x.k == null) x.label else if (x.text.length > 18) x.label else "\u2066${x.text}\u2069"; contentDescription = "اختيار " + (if (x.k == null) x.label else x.text); addView(Look.icon(c, x.icon, if (on) Look.EMBER else Look.MUTED), lp(c.dp(15), c.dp(15))); addView(Look.text(c, l, 13f, Look.med, if (on) Look.PEARL else Look.MUTED).one().apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(Look.WRAP, Look.WRAP).apply { marginStart = c.dp(6) }); setOnClickListener { active = i; fixed = null; draw() } }; line.addView(q, lp(Look.WRAP, c.dp(36)).apply { if (i > 0) marginStart = c.dp(7) }) }
            dock.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(line) }, lp(Look.FULL, Look.WRAP, 0f, 0, 0, 0, c.dp(9))) }
        dock.addView(Look.row(c).apply {
            addView(Look.button(c, copyName(o), R.drawable.i_copy, 2) { copy() }, lp(0, c.dp(52), 1.2f))
            val second = when (o.k) { Kind.K.PHONE -> Look.button(c, "اتصال", R.drawable.i_call, 1) { val x = target; if (host.go(Out.call(c, x, bad.isEmpty()))) last = "call:$x" else flash("لا يوجد تطبيق للاتصال") }; Kind.K.LINK -> Look.button(c, "فتح الرابط", R.drawable.i_link, 1) { if (host.go(Out.open(target))) last = "open:$target" else flash("لا يوجد تطبيق يفتح الرابط") }; Kind.K.EMAIL -> Look.button(c, "كتابة رسالة", R.drawable.i_mail, 1) { if (host.go(Out.mail(target))) last = "mail:$target" else flash("لا يوجد تطبيق بريد") }; else -> null }
            if (second != null) addView(second, lp(0, c.dp(52), 1f).apply { marginStart = c.dp(9) })
            addView(Look.button(c, "", R.drawable.i_share, 0) { if (host.go(Out.shareWords(target))) last = "share:$target" }.apply { contentDescription = "مشاركة النص"; setPadding(0, 0, 0, 0); (getChildAt(0).layoutParams as LinearLayout.LayoutParams).marginStart = 0; removeViewAt(1) }, lp(c.dp(52), c.dp(52)).apply { marginStart = c.dp(9) }) })
        tools()
    }
    private fun spaced(t: String, bad: Set<Int>): Pair<String, Set<Int>> { val g = Kind.group(t); if (g == t) return t to bad; val o = HashSet<Int>(); var n = 0; g.forEachIndexed { i, ch -> if (ch != ' ') { if (n in bad) o += i; n++ } }; return g to o }
    private fun tools() { dock.addView(Look.row(c).apply { for ((l, r, f) in listOf<Triple<String, Int, () -> Unit>>(Triple("تحرير", R.drawable.i_edit) { edit() }, Triple("تثبيت", R.drawable.i_pin) { pin() }, Triple("نسخ صورة", R.drawable.i_image) { image() }, Triple("مشاركة", R.drawable.i_share) { sharePic() }, Triple("حفظ", R.drawable.i_save) { save() }, Triple("إغلاق", R.drawable.i_x) { host.close() })) addView(Look.tool(c, l, r, f), lp(0, Look.WRAP, 1f)) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(7))) }

    // ---- doing, each on its own press
    private fun copy() { val t = target; if (t.isEmpty()) return; if (Out.words(c, t)) { last = "copy:$t"; done("تم النسخ") } else flash("تعذّر النسخ") }
    private fun piece() = scene.cut(frame ?: Box(0f, 0f, scene.shown.width.toFloat(), scene.shown.height.toFloat()))
    private fun image() { if (Out.copyPic(c, piece())) { last = "image"; done("تم نسخ الصورة") } else flash("تعذّر نسخ الصورة") }
    private fun save() { val u = Out.save(c, piece()); if (u != null) { last = "save:$u"; done("تم الحفظ في الصور") } else flash("تعذّر الحفظ، تحقّق من المساحة المتبقية") }
    private fun sharePic() { if (host.go(Out.sharePic(c, piece()))) last = "sharePic" }
    private fun edit() { val u = Out.temp(c, piece()); if (host.go(Intent(c, Edit::class.java).setData(u))) last = "edit" }
    private fun pin() { val u = Out.temp(c, piece()); if (host.go(Intent(c, Pin::class.java).setData(u))) last = "pin" }
    private fun done(s: String) { flash(s); turn++; performHapticFeedback(HapticFeedbackConstants.CONFIRM); postDelayed({ if (!gone) host.close() }, 620) }
    private fun flash(s: String) { bubble.text = s; bubble.visibility = VISIBLE; bubble.announceForAccessibility(s); bubble.removeCallbacks(hush); bubble.postDelayed(hush, 1500) }
    private val hush = Runnable { bubble.visibility = GONE }

    private var field: android.widget.EditText? = null
    /** He types the right digits himself, with the picture in front of him. */
    private fun correct(t: String) { val e = android.widget.EditText(c); val o = offers[active]; e.setText(t); e.typeface = Look.bold; e.textSize = 21f; e.setTextColor(Look.PEARL); e.background = Look.round(Look.LIFT, c.dp(12f), Look.AQUA, c.dp(1)); e.setPadding(c.dp(12), c.dp(9), c.dp(12), c.dp(8)); e.contentDescription = "تصحيح الرقم"; e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        if (o.k != null && o.k != Kind.K.IBAN && o.k != Kind.K.EMAIL && o.k != Kind.K.LINK) { e.inputType = android.text.InputType.TYPE_CLASS_PHONE; e.textDirection = TEXT_DIRECTION_LTR; e.gravity = Gravity.CENTER } else e.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or if (o.k == null) android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        banner.removeViewAt(banner.childCount - 1); banner.removeViewAt(1); banner.addView(e, 1, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(9))); banner.addView(Look.button(c, "اعتماد التصحيح", R.drawable.i_check, 1) { accept(e) }, lp(Look.FULL, c.dp(44), 0f, 0, c.dp(9))); e.setOnEditorActionListener { _, _, _ -> accept(e); true }; field = e
        e.requestFocus(); e.setSelection(e.text.length); e.postDelayed({ c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(e, 0) }, 120) }
    private fun accept(e: android.widget.EditText) { fixed = e.text.toString().trim().ifEmpty { null }; hideKeys(); if (offers.isNotEmpty()) draw() }
    private fun hideKeys() { field?.let { c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }; field = null }
}
