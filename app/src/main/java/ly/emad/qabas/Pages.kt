package ly.emad.qabas

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** The cut piece in a small window that stays over other apps, moves and closes like any small window of the phone. */
class Pin : Activity() {
    private var pic: Bitmap? = null; private var small = false
    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; pic = Pages.load(this, intent); val p = pic; if (p == null) { finish(); return }; val v = ImageView(this); v.setImageBitmap(p); v.scaleType = ImageView.ScaleType.FIT_CENTER; v.setBackgroundColor(Look.NIGHT); v.contentDescription = "الجزء المثبّت"; v.setOnClickListener { finish() }; setContentView(v); setPictureInPictureParams(params()) }
    /** The hint says where the piece stands on the page, so that it shrinks into the small window itself, with no app icon in between. */
    private fun params(): PictureInPictureParams { val a = pic!!.let { val r = it.width / it.height.toFloat(); if (r > 2.35f) Rational(235, 100) else if (r < .43f) Rational(43, 100) else Rational(it.width, it.height) }; val o = PictureInPictureParams.Builder().setAspectRatio(a); val v = window.decorView; val W = v.width; val H = v.height
        if (W > 0 && H > 0 && !small) { val r = a.toFloat(); val w = minOf(W.toFloat(), H * r); val h = w / r; val l = ((W - w) / 2).toInt(); val t = ((H - h) / 2).toInt(); o.setSourceRectHint(android.graphics.Rect(l, t, l + w.toInt(), t + h.toInt())) }; return o.build() }
    override fun onResume() { super.onResume(); if (!small && pic != null) window.decorView.post { if (!isFinishing && !small) small = runCatching { enterPictureInPictureMode(params()) }.getOrDefault(false) } }
    override fun onPictureInPictureModeChanged(y: Boolean, c: android.content.res.Configuration) { super.onPictureInPictureModeChanged(y, c); if (y) small = true }
    override fun onStop() { super.onStop(); if (small) finish() }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }
    companion object { @Volatile var live: Pin? = null; private set }
}

object Pages { fun load(c: Context, i: Intent): Bitmap? = i.data?.let { u -> runCatching { c.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) } }.getOrNull() } }

/** A few quick marks on the cut piece: pen, marker, and a solid cover for what others should not see. */
class Edit : Activity() {
    lateinit var sheet: Sheet; private set
    private val tools = ArrayList<LinearLayout>()
    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; Look.init(this); val p = Pages.load(this, intent); if (p == null) { finish(); return }; sheet = Sheet(this, p); val root = Look.col(this); root.layoutDirection = View.LAYOUT_DIRECTION_RTL; root.setBackgroundColor(Look.NIGHT); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0
        root.addView(Look.row(this).apply { addView(Look.icon(this@Edit, R.drawable.i_edit, Look.EMBER), lp(dp(22), dp(22))); addView(Look.text(this@Edit, "تحرير الجزء المحدّد", 18f, Look.bold, Look.PEARL), lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) }, lp(Look.FULL, dp(54), 0f, dp(18), 0, dp(18), 0)); root.addView(sheet, lp(Look.FULL, 0, 1f, dp(12), 0, dp(12), dp(10)))
        val dock = Look.col(this); dock.background = Look.round(Look.CARD, dp(26f), Look.HAIR, dp(1)); dock.setPadding(dp(12), dp(10), dp(12), dp(12)); val row = Look.row(this)
        listOf(Triple("قلم", R.drawable.i_edit, 0), Triple("تظليل", R.drawable.i_marker, 1), Triple("إخفاء", R.drawable.i_hide, 2)).forEach { (l, r, k) -> val t = Look.tool(this, l, r) { sheet.kind = k; lit() }; tools += t; row.addView(t, lp(0, Look.WRAP, 1f)) }; row.addView(Look.tool(this, "تراجع", R.drawable.i_undo) { sheet.undo() }, lp(0, Look.WRAP, 1f)); dock.addView(row)
        dock.addView(Look.row(this).apply { addView(Look.button(this@Edit, "نسخ الصورة", R.drawable.i_image, 2) { say(if (Out.copyPic(this@Edit, sheet.out())) "تم نسخ الصورة" else "تعذّر نسخ الصورة", true) }, lp(0, dp(52), 1.5f)); addView(Look.button(this@Edit, "مشاركة", R.drawable.i_share, 0) { runCatching { startActivity(Out.sharePic(this@Edit, sheet.out())) } }, lp(0, dp(52), 1.06f).apply { marginStart = dp(8) }); addView(Look.button(this@Edit, "حفظ", R.drawable.i_save, 0) { val ok = Out.save(this@Edit, sheet.out()) != null; say(if (ok) "تم الحفظ في الصور" else "تعذّر الحفظ، تحقّق من المساحة المتبقية", ok) }, lp(0, dp(52), .8f).apply { marginStart = dp(8) }) }, lp(Look.FULL, Look.WRAP, 0f, 0, dp(8)))
        root.addView(dock, lp(Look.FULL, Look.WRAP, 0f, dp(10), 0, dp(10), dp(10))); setContentView(root); lit(); root.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); v.setPadding(0, s.top, 0, s.bottom); i } }
    private fun lit() { tools.forEachIndexed { i, t -> val on = i == sheet.kind; t.background = Look.press(Look.round(if (on) 0x33F6B94A else 0, dp(14f)), dp(14f)); t.isSelected = on } }
    private fun say(s: String, end: Boolean) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); if (end) finish() }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }
    companion object { @Volatile var live: Edit? = null; private set }

    class Sheet(c: Context, private val pic: Bitmap) : View(c) {
        private class Mark(val k: Int, val p: Path, val a: PointF, var b: PointF)
        var kind = 0; private val marks = ArrayList<Mark>(); private val m = Matrix(); private val back = Matrix(); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private var k = 1f
        init { contentDescription = "الجزء المحدّد" }
        override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { k = minOf(w / pic.width.toFloat(), h / pic.height.toFloat(), 4f * resources.displayMetrics.density / 2); m.setScale(k, k); m.postTranslate((w - pic.width * k) / 2, (h - pic.height * k) / 2); m.invert(back) }
        fun undo() { if (marks.isNotEmpty()) { marks.removeAt(marks.size - 1); invalidate() } }
        private fun paint(c: Canvas) { val d = resources.displayMetrics.density / k; for (x in marks) { if (x.k == 2) { p.style = Paint.Style.FILL; p.color = 0xFF14162B.toInt(); c.drawRect(minOf(x.a.x, x.b.x), minOf(x.a.y, x.b.y), maxOf(x.a.x, x.b.x), maxOf(x.a.y, x.b.y), p) } else { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = (if (x.k == 0) 3.5f else 15f) * d; p.color = if (x.k == 0) Look.CORAL else 0x66F6B94A; c.drawPath(x.p, p) } } }
        override fun onDraw(c: Canvas) { c.save(); c.concat(m); p.alpha = 255; c.drawBitmap(pic, 0f, 0f, p); c.clipRect(0, 0, pic.width, pic.height); paint(c); c.restore() }
        fun out(): Bitmap { val b = pic.copy(Bitmap.Config.ARGB_8888, true); paint(Canvas(b)); return b }
        @Suppress("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean { val a = floatArrayOf(e.x, e.y); back.mapPoints(a); when (e.actionMasked) { MotionEvent.ACTION_DOWN -> marks += Mark(kind, Path().apply { moveTo(a[0], a[1]); lineTo(a[0] + .1f, a[1]) }, PointF(a[0], a[1]), PointF(a[0], a[1])); MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> marks.lastOrNull()?.let { it.p.lineTo(a[0], a[1]); it.b = PointF(a[0], a[1]) } }; invalidate(); return true }
    }
}
