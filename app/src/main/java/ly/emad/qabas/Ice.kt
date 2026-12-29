package ly.emad.qabas

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import ly.emad.qabas.Look.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The frozen picture and everything drawn on it: the opening light, the finger's trail, the frame with its four corners, the marked words and their two handles. */
class Ice(c: Context, val pic: Bitmap, private val to: Touch, private val whole: Boolean) : View(c) {
    interface Touch { fun drawing(y: Boolean); fun began(); fun drew(xs: FloatArray, ys: FloatArray); fun framed(b: Box); fun handle(start: Boolean, x: Float, y: Float, last: Boolean)
        /** With the writing in hand: is there any at this place, a touch on it, a long press on it (1 yes, 0 nothing there, -1 not yet known), and the finger that goes on along it. */
        fun text(x: Float, y: Float): Boolean; fun tap(x: Float, y: Float); fun hold(x: Float, y: Float): Int; fun unhold(): Boolean; fun pull(x: Float, y: Float, x0: Float, y0: Float, last: Boolean) }
    /** One end of the marked words: the edge of the writing, the top and the height of its line. [out]: its drop hangs to the right. */
    class End(val x: Float, val t: Float, val h: Float, val out: Boolean)
    var frame: Box? = null; private var marks: List<RectF> = emptyList(); private var doubts: List<RectF> = emptyList(); var ends: Pair<End, End>? = null; private set
    private val m = Matrix(); private val back = Matrix(); private var k = 1f; private var shift = 0f; private var top = 0; private var low = 0; private var x0 = 0f; private var y0 = 0f
    private val d = c.dp(1f); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val trail = Path(); private val xs = ArrayList<Float>(); private val ys = ArrayList<Float>()
    private var light = 0f; private var rest = 0f; private var dim = 0f; private var fade = 0f; private var show = 0f
    var held = 0; private set; private var hx = 0f; private var hy = 0f; private var start: Box? = null
    private var wet = 0f; private var stars = 0f; private var textual = false; private var aim = 0f
    private val runs = ArrayList<ValueAnimator>()
    init { contentDescription = "الشاشة المجمّدة" }

    private fun run(ms: Long, a: Float, b: Float, end: () -> Unit = {}, wait: Long = 0, f: (Float) -> Unit): ValueAnimator { val v = ValueAnimator.ofFloat(a, b); v.duration = ms; v.startDelay = wait; v.interpolator = DecelerateInterpolator(1.6f); v.addUpdateListener { f(it.animatedValue as Float); invalidate() }; v.addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { f(b); runs -= v; end(); invalidate() } }); runs += v; v.start(); return v }
    fun rise() { run(300, 0f, DIM) { dim = it }; dawn = listOf(run(760, 0f, 1f) { light = it }, run(1500, 0f, 1f, { stars = 0f }) { stars = it }, run(900, 0f, 1f, wait = 350) { rest = it }) }
    /** The opening colours leave at the first touch, also when they are still coming: left running they would come up again over what he chose and stay there. */
    private var dawn: List<ValueAnimator> = emptyList(); val glow get() = light
    fun calm() { for (v in dawn) { v.removeAllUpdateListeners(); v.removeAllListeners(); v.cancel(); runs -= v }; dawn = emptyList(); if (light > 0f) run(180, light, 0f) { light = it }; stars = 0f; invalidate() }
    fun stop() { runs.toList().forEach { it.cancel() }; runs.clear() }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { fit() }
    /** The space above and under the frame that the buttons need: the picture moves so that they never lie on what was chosen. */
    fun room(t: Int, b: Int) { top = t; low = b; if (!whole) { fit(); return }; frame?.let { slide(shiftFor(it, t, b)) } }
    fun shiftFor(b: Box, t0: Int, b0: Int): Float { if (!whole) return 0f; val q = k; val t = b.t * q; val e = b.b * q; val hi = t0.toFloat(); val lo = (height - b0).toFloat(); return when { e > lo -> max(lo - e, hi - t).coerceAtMost(0f); t < hi -> min(hi - t, max(0f, lo - e)); else -> 0f } }
    /** Where the frame and the picture stand once they have stopped moving. */
    fun rest(): Matrix = Matrix().apply { setScale(k, k); postTranslate(x0, y0 + aim) }
    fun spot(b: Box) = RectF(b.l, b.t, b.r, b.b).also { rest().mapRect(it) }
    private fun slide(s: Float) { if (abs(s - aim) < 1) return; aim = s; val f = shift; run(210, 0f, 1f) { q -> shift = f + (aim - f) * q; place() } }
    private fun fit() { if (width == 0) return; if (whole) { /* beside two halves the window can end above the bar at the bottom: the picture keeps its size and only its last strip is hidden */ k = width / pic.width.toFloat(); x0 = 0f; y0 = 0f } else { val h = height - top - low; k = min(width / pic.width.toFloat(), max(1, h) / pic.height.toFloat()); x0 = (width - pic.width * k) / 2; y0 = top + (h - pic.height * k) / 2 }; place() }
    private fun place() { m.setScale(k, k); m.postTranslate(x0, y0 + shift); m.invert(back) }
    fun still() = runs.isEmpty()
    fun onScreen(x: Float, y: Float): PointF { val a = floatArrayOf(x, y); m.mapPoints(a); return PointF(a[0], a[1]) }

    fun select(b: Box?, words: List<RectF>, bad: List<RectF> = emptyList(), e: End? = null, z: End? = null) { val fresh = frame == null; frame = b; marks = words; doubts = bad; ends = if (e != null && z != null) e to z else null; if (b != null) { if (dim == 0f) run(200, 0f, DIM) { dim = it }; if (fresh) { show = 0f; run(260, 0f, 1f) { show = it } } else if (runs.isEmpty()) show = 1f; dry() } else show = 0f; invalidate() }
    /** With the writing itself in hand: the words are marked and have their two handles, and the frame steps back. */
    fun text(y: Boolean) { if (textual != y) { textual = y; invalidate() } }
    fun home() { dry(); slide(0f) }
    private fun dry() { if (trail.isEmpty || wet < 1f || down) return; run(200, 1f, 0f, { if (!down) trail.reset() }) { if (!down) wet = it } }

    /** Phone, account and IBAN numbers on the screen, each with a thin line under it that grows from the left; seen while nothing is chosen. */
    private class Line(val b: Box) { var q = 0f }
    private var links: List<Line> = emptyList(); val lined get() = links.map { it.b }
    fun links(l: List<Box>) { val was = links; links = l.map { b -> was.firstOrNull { it.b.cy == b.cy && kotlin.math.abs(it.b.l - b.l) + kotlin.math.abs(it.b.r - b.r) < b.h } ?: Line(b).also { x -> run(320, 0f, 1f) { x.q = it } } }; invalidate() }
    private fun lines(c: Canvas) { p.style = Paint.Style.FILL; for (x in links) { val f = box(x.b); val h = 1.45f * d; val y = f.bottom - f.height() * .135f; p.color = -1; p.shader = LinearGradient(f.left, 0f, f.right, 0f, intArrayOf(0xFF35B0F6.toInt(), 0xFF3BCBD9.toInt(), 0xFF45F0AC.toInt()), null, Shader.TileMode.CLAMP); c.drawRect(f.left, y - h / 2, f.left + f.width() * x.q, y + h / 2, p) }; p.shader = null }

    /** QR codes on the screen, each in a thin frame of the same colours. */
    private var codes: List<Line> = emptyList(); val framed get() = codes.map { it.b }
    fun codes(l: List<Box>) { codes = l.map { b -> codes.firstOrNull { it.b === b } ?: Line(b).also { x -> run(320, 0f, 1f) { x.q = it } } }; invalidate() }
    private fun squares(c: Canvas) { p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * d; p.color = -1; for (x in codes) { val f = box(x.b); f.inset(-3 * d, -3 * d); val r = min(14 * d, f.width() * .12f); p.shader = LinearGradient(f.left, f.top, f.right, f.bottom, intArrayOf(0xFF35B0F6.toInt(), 0xFF3BCBD9.toInt(), 0xFF45F0AC.toInt()), null, Shader.TileMode.CLAMP); p.alpha = (255 * x.q).toInt(); c.drawRoundRect(f, r, r, p) }; p.shader = null; p.alpha = 255 }

    private fun box(b: Box): RectF { val r = RectF(b.l, b.t, b.r, b.b); m.mapRect(r); return r }
    override fun onDraw(c: Canvas) {
        p.alpha = 255; p.shader = null; p.style = Paint.Style.FILL; c.drawColor(if (whole) Color.BLACK else 0xFFE9ECF3.toInt()); c.drawBitmap(pic, m, p)
        val f = frame?.let { box(it) }
        if (f != null) { // it opens from the middle, first as a soft white spot
            val q = show; val u = RectF(f); u.inset(f.width() * .36f * (1 - q), f.height() * .36f * (1 - q)); val r = round(u); val hole = Path(); hole.fillType = Path.FillType.EVEN_ODD; hole.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW); hole.addRoundRect(u, r, r, Path.Direction.CW); p.style = Paint.Style.FILL; p.color = alpha(0xFF000000.toInt(), dim); c.drawPath(hole, p); if (q < 1f) { p.color = alpha(-1, .75f * (1 - q)); c.drawRoundRect(u, r, r, p) }
            if (textual) for (w in marks) { val a = RectF(w); m.mapRect(a); p.color = 0x8080CDEB.toInt(); c.drawRect(a, p) }
            halo(c, u, r, q); if (textual) { for (w in doubts) { val a = RectF(w); m.mapRect(a); p.style = Paint.Style.FILL; p.color = Skin.RED; c.drawRoundRect(a.left, a.bottom - 1.6f * d, a.right, a.bottom + .4f * d, d, d, p) }
                ends?.let { (a, b) -> for (e in listOf(a, b)) { val q = onScreen(e.x, e.t + e.h); knob(c, q.x, q.y, e.out) } } } else corners(c, u, r, q)
        } else if (dim > 0) c.drawColor(alpha(0xFF000000.toInt(), dim))
        if (light > 0) { wash(c); rim(c) }; if (f == null && links.isNotEmpty()) lines(c); if (f == null && codes.isNotEmpty()) squares(c); if (stars > 0f) twinkle(c)
        if (!trail.isEmpty && wet > 0f) ink(c); lens?.let { glass(c, it) }
    }
    /** The place under his finger, larger and above it, while an end of the choice travels: the finger hides the very words he looks for. */
    private var lens: PointF? = null
    private fun glass(c: Canvas, at: PointF) { val w = min(170 * d, width - 24 * d); val h = 54 * d; val s = onScreen(at.x, at.y); val z = 1.55f; val up = s.y - 44 * d - h; val l = (s.x - w / 2).coerceIn(12 * d, max(12 * d, width - 12 * d - w)); val t = if (up > 30 * d) up else s.y + 62 * d; val b = RectF(l, t, l + w, t + h); val r = h / 2; val path = Path(); path.addRoundRect(b, r, r, Path.Direction.CW)
        p.style = Paint.Style.FILL; p.shader = null; for (i in 1..6) { p.color = alpha(0xFF000000.toInt(), .035f); val q = RectF(b); q.inset(-i * d, -i * d); q.offset(0f, 1.5f * d); c.drawRoundRect(q, r + i * d, r + i * d, p) }
        c.save(); c.clipPath(path); c.drawColor(-1); c.translate(b.centerX() - s.x * z, b.centerY() - s.y * z); c.scale(z, z); p.color = -1; p.alpha = 255; c.drawBitmap(pic, m, p); p.color = 0x8080CDEB.toInt(); for (a in marks) { val q = RectF(a); m.mapRect(q); c.drawRect(q, p) }; c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = -1; p.shader = LinearGradient(b.left, 0f, b.right, 0f, intArrayOf(0xFF8DBBFF.toInt(), 0xFF62DDE6.toInt(), 0xFF8FEFA0.toInt()), null, Shader.TileMode.CLAMP); c.drawRoundRect(b, r, r, p); p.shader = null; p.style = Paint.Style.FILL }
    private fun alpha(col: Int, a: Float) = (col and 0xffffff) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
    private fun round(f: RectF) = min(18.5f * d, min(f.width(), f.height()) * .44f)
    /** The thin line round the frame, blue on the left to lime on the right, and its light, which falls outside only. */
    private fun halo(c: Canvas, f: RectF, r: Float, a: Float) { p.style = Paint.Style.STROKE; p.color = -1; p.shader = LinearGradient(f.left, f.top, f.right, f.top + min(f.height(), f.width()) * .5f, intArrayOf(0xFFAFCCF8.toInt(), 0xFFB3DEEA.toInt(), 0xFFD9FBCB.toInt()), null, Shader.TileMode.CLAMP)
        val q = Path(); q.addRoundRect(f, r, r, Path.Direction.CW); c.save(); c.clipOutPath(q); for (i in 1..11) { p.strokeWidth = 2 * (1.5f + i * 1.85f) * d; p.alpha = ((13 - i) * 1.7f * a).toInt(); c.drawRoundRect(f, r, r, p) }; c.restore(); val l = RectF(f); l.inset(-.9f * d, -.9f * d); p.strokeWidth = 1.8f * d; p.alpha = (255 * a).toInt(); c.drawRoundRect(l, r + .9f * d, r + .9f * d, p); p.shader = null; p.alpha = 255 }
    /** Four thick corners, each in its own colour. */
    private fun corners(c: Canvas, f: RectF, r0: Float, a: Float) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; val o = .9f * d; val g = RectF(f.left - o, f.top - o, f.right + o, f.bottom + o); val r = r0 + o; p.strokeWidth = min(4.6f * d, r * .5f); val s = min(1.5f * d, max(0f, min(g.width(), g.height()) / 2 - r - 3 * d)); val q = 2 * r
        fun arc(col: Int, x: Float, y: Float, from: Float, ax: Float, ay: Float, bx: Float, by: Float) { p.color = alpha(col, a); val t = Path(); t.moveTo(ax, ay); t.arcTo(RectF(x, y, x + q, y + q), from, 90f, false); t.lineTo(bx, by); c.drawPath(t, p) }
        arc(Skin.TR, g.right - q, g.top, 270f, g.right - r - s, g.top, g.right, g.top + r + s); arc(Skin.BR, g.right - q, g.bottom - q, 0f, g.right, g.bottom - r - s, g.right - r - s, g.bottom); arc(Skin.BL, g.left, g.bottom - q, 90f, g.left + r + s, g.bottom, g.left, g.bottom - r - s); arc(Skin.TL, g.left, g.top, 180f, g.left, g.top + r + s, g.left + r + s, g.top) }
    /** The drop that hangs under one end of the marked words, its sharp corner at the writing. */
    private fun knob(c: Canvas, x: Float, y: Float, right: Boolean) { val w = 18.5f * d; val h = 21 * d; val r = w / 2; val l = if (right) x else x - w; p.style = Paint.Style.FILL; p.shader = LinearGradient(0f, y, 0f, y + h, intArrayOf(0xFF86BBFA.toInt(), 0xFF5FDDE4.toInt(), 0xFF97F08C.toInt()), floatArrayOf(0f, .62f, 1f), Shader.TileMode.CLAMP); val q = Path(); val z = .15f * d; q.addRoundRect(RectF(l, y, l + w, y + h), if (right) floatArrayOf(z, z, r, r * 1.1f, r, r, r, r) else floatArrayOf(r, r * 1.1f, z, z, r, r, r, r), Path.Direction.CW); c.drawPath(q, p); p.shader = null }

    /** The opening colours: they spread from the middle over the dimmed screen, mint above, sky blue below, a little lime on the right and a soft light in the centre. A second later the upper half is clear again and only the sky below stays. */
    private fun wash(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val s = hypot(w, h) * (.1f + .62f * light); val a = min(1f, light * 1.7f); fun mask(z: Shader, q: Float) = ComposeShader(z, RadialGradient(w / 2, h / 2, s, intArrayOf(alpha(-1, q * a), alpha(-1, q * a), 0xFFFFFF), floatArrayOf(0f, min(.98f, .3f + light * .7f), 1f), Shader.TileMode.CLAMP), PorterDuff.Mode.DST_IN)
        p.style = Paint.Style.FILL; p.color = -1; p.shader = mask(LinearGradient(0f, 0f, 0f, h, intArrayOf(alpha(0xFF8DC5B1.toInt(), 1 - .98f * rest), alpha(0xFF8AC4B6.toInt(), 1 - .7f * rest), 0xFF76DAE4.toInt(), 0xFF70F0FF.toInt(), 0xFF3CB9FF.toInt()), floatArrayOf(0f, .46f, .7f, .82f, 1f), Shader.TileMode.CLAMP), .31f); c.drawPaint(p)
        p.shader = mask(LinearGradient(0f, 0f, w, 0f, intArrayOf(0x5A6FB0E8, 0x006FB0E8, 0x00DDF06A, 0x3CDDF06A), floatArrayOf(0f, .35f, .5f, 1f), Shader.TileMode.CLAMP), .5f * (1 - .9f * rest)); c.drawPaint(p)
        p.shader = RadialGradient(w / 2, h / 2, w * .42f, intArrayOf(alpha(0xFFDCF4FF.toInt(), .34f * a * (1 - rest)), 0xDCF4FF), null, Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null; p.alpha = 255 }
    private fun rim(c: Canvas) { val a = RectF(0f, 0f, width.toFloat(), height.toFloat()); val r = if (whole) 30 * d else 4 * d; val u = .2f / width; val v = 1f / height; val n = u * u + v * v; p.style = Paint.Style.STROKE; p.color = -1; p.shader = LinearGradient(0f, 0f, u / n, v / n, intArrayOf(0xFFB3B4F6.toInt(), 0xFF8FBBF6.toInt(), 0xFF92D3E8.toInt(), 0xFFA9E6CB.toInt(), 0xFFC6EBB0.toInt()), floatArrayOf(.04f, .38f, .58f, .8f, 1f), Shader.TileMode.CLAMP); for ((w, q) in listOf(26f to 16, 20f to 24, 14f to 38, 9f to 62, 5.6f to 235)) { p.strokeWidth = w * d; p.alpha = (q * light).toInt(); c.drawRoundRect(a, r, r, p) }; p.shader = null; p.alpha = 255 }
    /** A small star with four points. */
    private fun star(c: Canvas, x: Float, y: Float, s: Float, a: Float) { if (a <= 0 || s <= 0) return; p.style = Paint.Style.FILL; p.color = alpha(-1, a); val q = Path(); val n = s * .16f; q.moveTo(x, y - s); q.quadTo(x + n, y - n, x + s * .86f, y); q.quadTo(x + n, y + n, x, y + s); q.quadTo(x - n, y + n, x - s * .86f, y); q.quadTo(x - n, y - n, x, y - s); c.drawPath(q, p) }
    private fun twinkle(c: Canvas) { val x = width / 2f; val y = height / 2f; for ((i, s) in SKY.withIndex()) { val t = ((stars - i * .1f) / .6f).coerceIn(0f, 1f); val a = kotlin.math.sin(t * Math.PI).toFloat(); star(c, x + s[0] * d, y + s[1] * d, s[2] * d * (.55f + .45f * a), a * .92f) } }
    /** The finger's trail: a white heart, coloured light round it that runs from green to blue, and small stars. */
    private fun ink(c: Canvas) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; val b = RectF(); trail.computeBounds(b, true); b.inset(-d, -d); p.color = -1; p.shader = LinearGradient(b.right, b.top, b.left, b.bottom, intArrayOf(0xFF7DF0A0.toInt(), 0xFF5CE6E4.toInt(), 0xFF6FA8FF.toInt()), null, Shader.TileMode.CLAMP)
        for ((w, a) in listOf(34f to 16, 27f to 24, 20f to 38, 14f to 70, 9.5f to 170)) { p.strokeWidth = w * d; p.alpha = (a * wet).toInt(); c.drawPath(trail, p) }; p.shader = null; p.color = alpha(-1, wet); p.strokeWidth = 4.6f * d; c.drawPath(trail, p)
        for ((i, s) in dust.withIndex()) star(c, s.x, s.y, (1.6f + i * 7 % 5 * .55f) * d, wet * (.45f + i * 3 % 4 * .16f)); p.alpha = 255 }
    private val dust = ArrayList<PointF>(); private var lastDust = PointF(); private var down = false
    private fun dust(x: Float, y: Float) { if (dust.size < 60 && hypot(x - lastDust.x, y - lastDust.y) > 15 * d) { lastDust = PointF(x, y); val i = dust.size; dust += PointF(x + ((i * 37 % 23) - 11) * d, y + ((i * 53 % 25) - 12) * d) } }

    private fun near(x: Float, y: Float): Int { val f = frame?.let { box(it) } ?: return 0
        // with the writing in hand there are no corners, only the two drops
        if (textual) { val (a, b) = ends ?: return 0; fun far(e: End): Float { val q = onScreen(e.x, e.t + e.h); return hypot(x - (q.x + if (e.out) 9 * d else -9 * d), y - (q.y + 9 * d)) }; val s = far(a); val e = far(b); return if (min(s, e) > 21 * d) 0 else if (s <= e) 5 else 6 }
        val all = listOf(hypot(x - f.right, y - f.top), hypot(x - f.right, y - f.bottom), hypot(x - f.left, y - f.bottom), hypot(x - f.left, y - f.top)); val i = all.indices.minByOrNull { all[it] }!!; val beside = y >= f.top - 4 * d && y <= f.bottom + 4 * d; return if (all[i] < (if (beside) 24 else 14) * d) i + 1 else 0 /* above and under the frame other lines are near, and a stroke that starts there means them */ }
    @Suppress("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = floatArrayOf(e.x, e.y); back.mapPoints(a); val x = a[0].coerceIn(0f, pic.width - 1f); val y = a[1].coerceIn(0f, pic.height - 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { calm(); held = near(e.x, e.y); hx = x; hy = y; start = frame; far = false; tx = e.x; ty = e.y; since = e.eventTime; lens = null; owed = false; removeCallbacks(long); chose = textual && frame != null; if (held == 0) { if (chose) { held = 8; words = to.text(x, y); xs.clear(); ys.clear(); xs += x; ys += y } else begin(x, y); val w = ViewConfiguration.getLongPressTimeout().toLong(); due = android.os.SystemClock.uptimeMillis() + w; wait = 12; postDelayed(long, w) } else if (held > 4) { val q = if (held == 5) ends!!.first else ends!!.second; gx = q.x - x; gy = q.t + q.h * .5f - y } }
            MotionEvent.ACTION_MOVE -> { val left = if (far) -1L else left(e); if (left >= 0) rested(left - since)
                if (left >= 0) { far = true; removeCallbacks(long); if (held == 8) { if (words) held = 9 else { held = 0; begin(hx, hy) } }; if (held == 0 || held > 4) to.drawing(true) }; if (held != 0 && held != 7 && held != 11 && !far) return true; if (held == 11) { xs += x; ys += y; lastX = x; lastY = y; lens = PointF(x, y); invalidate(); return true }
                if (held == 0) { for (i in 0 until e.historySize) point(e.getHistoricalX(i), e.getHistoricalY(i)); point(e.x, e.y); invalidate() } else if (held < 5) { frame = moved(x, y); invalidate() } else { if (held == 9) { for (i in 0 until e.historySize) way(e.getHistoricalX(i), e.getHistoricalY(i)); xs += x; ys += y }; along(x, y, false) } }
            MotionEvent.ACTION_UP -> { if (!far) rested(e.eventTime - since); if (held != 11) owed = false; removeCallbacks(long); to.drawing(false); down = false; lens = null; if (held == 0) { if (!far) trail.reset(); invalidate(); to.drew(xs.toFloatArray(), ys.toFloatArray()) } else if (held == 7) along(x, y, true) else if (held == 9 && Aim.loop(xs.toFloatArray(), ys.toFloatArray(), (start?.h ?: 0f).coerceAtMost(24 * d / k))) { /* a whole loop drawn from beside a word means what it goes round, as anywhere */ lens = null; to.began(); to.drew(xs.toFloatArray(), ys.toFloatArray()) } else if (held == 11) { lastX = x; lastY = y; owed = true; postDelayed(long, 60); lens = null; held = 0; invalidate(); return true } else if (!far) { if (held > 4) to.tap(x, y) else { held = 0; frame = start; to.began(); to.drew(floatArrayOf(x), floatArrayOf(y)) } } else if (held < 5) moved(x, y)?.let { to.framed(it) } else along(x, y, true); lens = null; held = 0; invalidate() }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(long); owed = false; to.drawing(false); down = false; if (held in 1..4) frame = start; if (held > 4 && (far || held == 7)) along(lastX, lastY, true); lens = null; trail.reset(); held = 0; invalidate() }
        }
        return true
    }
    /** The hour at which the finger left its first place, or -1 while it rests there. */
    private fun left(e: MotionEvent): Long { for (i in 0 until e.historySize) if (hypot(e.getHistoricalX(i) - tx, e.getHistoricalY(i) - ty) > 7 * d) return e.getHistoricalEventTime(i); return if (hypot(e.x - tx, e.y - ty) > 7 * d) e.eventTime else -1 }
    /** A busy phone hands things over late and all together, so the hours written on them say what it was: a finger that rested long pressed, also when nobody noticed it in time, and one that went on or left at once did not, also when it was taken for a press meanwhile. */
    private fun rested(ms: Long) { val press = ms >= ViewConfiguration.getLongPressTimeout(); if (press && (held == 0 || held == 8)) { removeCallbacks(long); due = 0; long.run() } else if (!press && (held == 7 || held == 11)) { removeCallbacks(long); lens = null; if (chose && to.unhold()) held = if (words) 8 else { begin(hx, hy); 0 } else { held = 0; begin(hx, hy) } } }
    private var chose = false
    /** A touch near a handle that never moves is a touch on the writing there. */
    private var far = false; private var tx = 0f; private var ty = 0f
    /** Where he took hold of the drop: from there on the end moves just as the finger does. */
    private var gx = 0f; private var gy = 0f; private var words = false; private var lastX = 0f; private var lastY = 0f
    private fun along(x: Float, y: Float, last: Boolean) { lastX = x; lastY = y; if (held == 5 || held == 6) { lens = PointF(x + gx, y + gy); to.handle(held == 5, x + gx, y + gy, last) } else { lens = PointF(x, y); to.pull(x, y, hx, hy, last) }; invalidate() }
    private fun begin(x: Float, y: Float) { down = true; wet = 1f; dust.clear(); lastDust = PointF(tx, ty); trail.reset(); trail.moveTo(tx, ty); xs.clear(); ys.clear(); xs += x; ys += y; to.began() }
    /** The finger rests on a word: from here it takes the writing itself, word by word. Pressed before the lines are found, it is remembered, also when the finger has gone on or has left by then. */
    private var owed = false; private var since = 0L
    private var due = 0L; private var wait = 0
    private val long = object : Runnable { override fun run() { if (!owed && held != 11 && (far || held != 0 && held != 8)) return
        // the phone was busy just now and this comes late: the finger may have gone on long ago, and what it did is still on its way here
        val now = android.os.SystemClock.uptimeMillis(); if (!owed && held != 11 && due > 0 && now - due > 32 && wait-- > 0) { due = now + 48; postDelayed(this, 48); return }
        when (to.hold(hx, hy)) {
        1 -> if (owed) { owed = false; lens = null; to.pull(lastX, lastY, hx, hy, true) } else { val on = held == 11; held = 7; down = false; trail.reset(); if (!on) { lastX = hx; lastY = hy }; lens = PointF(lastX, lastY); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); to.drawing(true); if (on) along(lastX, lastY, false); invalidate() }
        -1 -> { if (!owed && held != 11) { held = 11; down = false; trail.reset(); lastX = hx; lastY = hy }; postDelayed(this, 60) }
        else -> if (owed) { owed = false; to.drew(xs.toFloatArray(), ys.toFloatArray()) } else if (held == 11) { held = 0; down = true; wet = 1f; trail.moveTo(tx, ty) } } } }
    private fun point(x: Float, y: Float) { trail.lineTo(x, y); dust(x, y); way(x, y) }
    private fun way(x: Float, y: Float) { val a = floatArrayOf(x, y); back.mapPoints(a); xs += a[0]; ys += a[1] }
    private fun moved(x: Float, y: Float): Box? { val s = start ?: return null; val dx = x - hx; val dy = y - hy; val g = 24 * d / k; val w = pic.width.toFloat(); val h = pic.height.toFloat(); var l = s.l; var t = s.t; var r = s.r; var b = s.b
        if (held == 1 || held == 2) r = (r + dx).coerceIn(l + g, w) else l = (l + dx).coerceIn(0f, r - g); if (held == 1 || held == 4) t = (t + dy).coerceIn(0f, b - g) else b = (b + dy).coerceIn(t + g, h); return Box(l, t, r, b) }
    companion object { const val DIM = .2f; private val SKY = listOf(floatArrayOf(0f, 0f, 9.5f), floatArrayOf(-16f, -11f, 5.4f), floatArrayOf(17f, 9f, 4.6f), floatArrayOf(3f, 16f, 4.4f)) }
}
