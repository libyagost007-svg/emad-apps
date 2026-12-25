package ly.emad.qabas

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import ly.emad.qabas.Look.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The frozen picture and everything drawn on it: the opening light, the finger's trail, the frame with its four corners, the marked words and their two handles. */
class Ice(c: Context, val pic: Bitmap, private val to: Touch, private val whole: Boolean) : View(c) {
    interface Touch { fun drawing(y: Boolean); fun began(); fun drew(xs: FloatArray, ys: FloatArray); fun framed(b: Box); fun handle(start: Boolean, x: Float, y: Float, last: Boolean) }
    var frame: Box? = null; private var marks: List<RectF> = emptyList(); private var doubts: List<RectF> = emptyList(); private var ends: Pair<PointF, PointF>? = null; private var rtl = true; private var endH = 0f
    private val m = Matrix(); private val back = Matrix(); private var k = 1f; private var shift = 0f; private var top = 0; private var low = 0; private var x0 = 0f; private var y0 = 0f
    private val d = c.dp(1f); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val trail = Path(); private val xs = ArrayList<Float>(); private val ys = ArrayList<Float>()
    private var light = 0f; private var dim = 0f; private var fade = 0f; private var show = 0f
    private var held = 0; private var hx = 0f; private var hy = 0f; private var start: Box? = null
    private val colours = intArrayOf(Look.EMBER, Look.CORAL, Look.VIOLET, Look.AQUA, Look.EMBER)
    private val runs = ArrayList<ValueAnimator>()
    init { contentDescription = "الشاشة المجمّدة" }

    private fun run(ms: Long, a: Float, b: Float, end: () -> Unit = {}, f: (Float) -> Unit) { val v = ValueAnimator.ofFloat(a, b); v.duration = ms; v.interpolator = DecelerateInterpolator(1.6f); v.addUpdateListener { f(it.animatedValue as Float); invalidate() }; v.addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { f(b); runs -= v; end(); invalidate() } }); runs += v; v.start() }
    fun rise() { run(260, 0f, .3f) { dim = it }; run(620, 0f, 1f) { light = it } }
    fun calm() { if (light > 0f) run(180, light, 0f) { light = it } }
    fun stop() { runs.toList().forEach { it.cancel() }; runs.clear() }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { fit() }
    /** The space the banner and the dock leave free. */
    fun room(t: Int, b: Int) { if (t == top && b == low) return; top = t; low = b; if (!whole) fit(); frame?.let { clear(it) } }
    private fun fit() { if (width == 0) return; if (whole) { k = width / pic.width.toFloat(); x0 = 0f; y0 = 0f } else { val h = height - top - low; k = min(width / pic.width.toFloat(), max(1, h) / pic.height.toFloat()); x0 = (width - pic.width * k) / 2; y0 = top + (h - pic.height * k) / 2 }; place() }
    private fun place() { m.setScale(k, if (whole) height / pic.height.toFloat() else k); m.postTranslate(x0, y0 + shift); m.invert(back) }
    /** Moves the picture up or down so that neither the banner nor the dock lies over the selection. */
    private fun clear(b: Box) { if (!whole) return; val t = b.t * k; val e = b.b * k; val hi = top + 22 * d; val lo = height - low - 26 * d; val s = when { e > lo -> max(lo - e, hi - t).coerceAtMost(0f); t < hi -> min(hi - t, max(0f, lo - e)); else -> 0f }; if (abs(s - shift) > 1) { val f = shift; run(190, 0f, 1f, { place() }) { q -> shift = f + (s - f) * q; place() } } }
    fun still() = runs.isEmpty()
    fun onScreen(x: Float, y: Float): PointF { val a = floatArrayOf(x, y); m.mapPoints(a); return PointF(a[0], a[1]) }

    fun select(b: Box?, words: List<RectF>, bad: List<RectF>, e: Pair<PointF, PointF>?, right: Boolean, h: Float) { val fresh = frame == null; frame = b; marks = words; doubts = bad; ends = e; rtl = right; endH = h; if (b != null) { if (fresh) run(170, 0f, 1f) { show = it } else show = 1f; clear(b) } else show = 0f; invalidate() }
    fun home() { val f = shift; if (f != 0f) run(160, f, 0f) { shift = it; place() } }

    private fun box(b: Box): RectF { val r = RectF(b.l, b.t, b.r, b.b); m.mapRect(r); return r }
    override fun onDraw(c: Canvas) {
        c.drawColor(if (whole) Color.BLACK else Look.NIGHT); c.drawBitmap(pic, m, p)
        val f = frame?.let { box(it) }; val r = min(15 * d, (f?.height() ?: 99f) * .45f)
        if (f != null) { val hole = Path(); hole.fillType = Path.FillType.EVEN_ODD; hole.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW); hole.addRoundRect(f, r, r, Path.Direction.CW); fill(c, hole, alpha(0xFF05060F.toInt(), dim + .14f * show)); glow(c, f, r) } else if (dim > 0) c.drawColor(alpha(0xFF05060F.toInt(), dim))
        if (f != null && show > .5f) { p.style = Paint.Style.FILL; for (w in marks) { val a = RectF(w); m.mapRect(a); p.color = alpha(Look.AQUA, .34f); c.drawRoundRect(a, 5 * d, 5 * d, p) }; for (w in doubts) { val a = RectF(w); m.mapRect(a); p.color = Look.CORAL; c.drawRoundRect(a.left, a.bottom - 2.6f * d, a.right, a.bottom + .4f * d, 2 * d, 2 * d, p) }
            corners(c, f, r); ends?.let { (a, b) -> val y = FloatArray(2); y[1] = endH; val h = endH * (if (whole) height / pic.height.toFloat() else k); val s = onScreen(a.x, a.y); val e = onScreen(b.x, b.y); knob(c, s.x, s.y, h, rtl); knob(c, e.x, e.y, h, !rtl) } }
        if (light > 0) dawn(c)
        if (!trail.isEmpty) ink(c)
    }
    private fun fill(c: Canvas, q: Path, col: Int) { p.style = Paint.Style.FILL; p.color = col; c.drawPath(q, p) }
    private fun alpha(col: Int, a: Float) = (col and 0xffffff) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
    private fun sweep(f: RectF) = LinearGradient(f.right, f.top, f.left, f.bottom, colours, null, Shader.TileMode.CLAMP)
    private fun glow(c: Canvas, f: RectF, r: Float) { p.style = Paint.Style.STROKE; p.color = -1; p.shader = sweep(f); for ((w, a) in listOf(22f to 16, 14f to 26, 7f to 44, 1.6f to 230)) { p.strokeWidth = w * d; p.alpha = (a * show).toInt(); c.drawRoundRect(f, r, r, p) }; p.shader = null; p.alpha = 255 }
    private fun corners(c: Canvas, f: RectF, r: Float) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 5 * d; val o = 2 * d; val l = min(9 * d, min(f.width(), f.height()) * .16f); val a = RectF(f.left - o, f.top - o, f.right + o, f.bottom + o); val q = 2 * r
        fun arc(col: Int, x: Float, y: Float, from: Float, ax: Float, ay: Float, bx: Float, by: Float) { p.color = col; val t = Path(); t.moveTo(ax, ay); t.arcTo(RectF(x, y, x + q, y + q), from, 90f, false); t.lineTo(bx, by); c.drawPath(t, p) }
        arc(Look.EMBER, a.right - q, a.top, 270f, a.right - r - l, a.top, a.right, a.top + r + l); arc(Look.CORAL, a.right - q, a.bottom - q, 0f, a.right, a.bottom - r - l, a.right - r - l, a.bottom); arc(Look.VIOLET, a.left, a.bottom - q, 90f, a.left + r + l, a.bottom, a.left, a.bottom - r - l); arc(Look.AQUA, a.left, a.top, 180f, a.left, a.top + r + l, a.left + r + l, a.top) }
    private fun knob(c: Canvas, x: Float, y: Float, h: Float, right: Boolean) { p.style = Paint.Style.FILL; p.color = Look.AQUA; c.drawRoundRect(x - 1.2f * d, y, x + 1.2f * d, y + h, d, d, p); val s = 8 * d; val cx = if (right) x + s * .7f else x - s * .7f; c.drawCircle(cx, y + h + s * .8f, s, p); c.drawRect(min(x, cx), y + h - .2f * d, max(x, cx), y + h + s * .8f, p) }
    private fun dawn(c: Canvas) { val a = RectF(0f, 0f, width.toFloat(), height.toFloat()); val r = 34 * d; p.style = Paint.Style.STROKE; p.shader = SweepGradient(width / 2f, height / 2f, colours, null).also { val t = Matrix(); t.setRotate(light * 120, width / 2f, height / 2f); it.setLocalMatrix(t) }; for ((w, q) in listOf(54f to 20, 34f to 34, 17f to 66, 6f to 200)) { p.strokeWidth = w * d; p.alpha = (q * light).toInt(); c.drawRoundRect(a, r, r, p) }; p.shader = null
        val wash = (1 - light) * light * 4; if (wash > .02f) { p.style = Paint.Style.FILL; p.shader = RadialGradient(width / 2f, height * .55f, height * (.2f + light * .6f), intArrayOf(alpha(Look.VIOLET, .26f * wash), alpha(Look.EMBER, .18f * wash), 0), null, Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null }; p.alpha = 255 }
    private fun ink(c: Canvas) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; val b = RectF(); trail.computeBounds(b, true); b.inset(-d, -d); p.shader = sweep(b); for ((w, a) in listOf(26f to 34, 17f to 60, 8f to 220)) { p.strokeWidth = w * d; p.alpha = a; c.drawPath(trail, p) }; p.shader = null; p.color = -1; p.alpha = 220; p.strokeWidth = 2.6f * d; c.drawPath(trail, p); p.alpha = 255 }

    private fun near(x: Float, y: Float): Int { val f = frame?.let { box(it) } ?: return 0; val h = endH * (if (whole) height / pic.height.toFloat() else k)
        ends?.let { (a, b) -> val s = onScreen(a.x, a.y); val e = onScreen(b.x, b.y); val q = 7 * d; val ds = hypot(x - (s.x + if (rtl) q else -q), y - (s.y + h + q)); val de = hypot(x - (e.x + if (rtl) -q else q), y - (e.y + h + q)); if (min(ds, de) < 21 * d) return if (ds <= de) 5 else 6 }
        val all = listOf(hypot(x - f.right, y - f.top), hypot(x - f.right, y - f.bottom), hypot(x - f.left, y - f.bottom), hypot(x - f.left, y - f.top)); val i = all.indices.minByOrNull { all[it] }!!; return if (all[i] < 25 * d) i + 1 else 0 }
    @Suppress("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = floatArrayOf(e.x, e.y); back.mapPoints(a); val x = a[0].coerceIn(0f, pic.width - 1f); val y = a[1].coerceIn(0f, pic.height - 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { calm(); held = near(e.x, e.y); hx = x; hy = y; start = frame; far = false; tx = e.x; ty = e.y; if (held == 0) { trail.reset(); trail.moveTo(e.x, e.y); xs.clear(); ys.clear(); xs += x; ys += y; to.began() } }
            MotionEvent.ACTION_MOVE -> { if (!far && kotlin.math.hypot(e.x - tx, e.y - ty) > 7 * d) { far = true; if (held == 0) to.drawing(true) }; if (held != 0 && !far) return true; if (held == 0) { for (i in 0 until e.historySize) point(e.getHistoricalX(i), e.getHistoricalY(i)); point(e.x, e.y); invalidate() } else if (held < 5) { frame = moved(x, y); invalidate() } else to.handle(held == 5, x, y - lift(), false) }
            MotionEvent.ACTION_UP -> { to.drawing(false); if (held == 0) { trail.reset(); invalidate(); to.drew(xs.toFloatArray(), ys.toFloatArray()) } else if (!far) { frame = start; to.began(); to.drew(floatArrayOf(x), floatArrayOf(y)) } else if (held < 5) moved(x, y)?.let { to.framed(it) } else to.handle(held == 5, x, y - lift(), true); held = 0 }
            MotionEvent.ACTION_CANCEL -> { to.drawing(false); if (held in 1..4) frame = start; trail.reset(); held = 0; invalidate() }
        }
        return true
    }
    /** A touch near a handle that never moves is a touch on the writing there. */
    private var far = false; private var tx = 0f; private var ty = 0f
    /** The finger holds the drop under the line, the choice is made on the line itself. */
    private fun lift() = endH * .5f + 8 * d / k
    private fun point(x: Float, y: Float) { val a = floatArrayOf(x, y); back.mapPoints(a); trail.lineTo(x, y); xs += a[0]; ys += a[1] }
    private fun moved(x: Float, y: Float): Box? { val s = start ?: return null; val dx = x - hx; val dy = y - hy; val g = 24 * d / k; val w = pic.width.toFloat(); val h = pic.height.toFloat(); var l = s.l; var t = s.t; var r = s.r; var b = s.b
        if (held == 1 || held == 2) r = (r + dx).coerceIn(l + g, w) else l = (l + dx).coerceIn(0f, r - g); if (held == 1 || held == 4) t = (t + dy).coerceIn(0f, b - g) else b = (b + dy).coerceIn(t + g, h); return Box(l, t, r, b) }
}
