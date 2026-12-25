package ly.emad.qabas

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.emad.qabas.Look.dp

/** The look of the selecting screen: white pills with a coloured edge, a strip of frosted glass with white round buttons, and the phone's own letters. Everything is drawn here. */
object Skin {
    const val INK = 0xFF1B1D29.toInt(); const val LINE = 0xFF3A3A3C.toInt(); const val DISK = 0xFFFCFCFF.toInt(); const val RED = 0xFFD64545.toInt(); const val SOFT = 0xFF6B6E7B.toInt()
    /** Corners: top left, top right, bottom right, bottom left. */
    val TL = 0xFF87B4FF.toInt(); val TR = 0xFF8CDFE5.toInt(); val BR = 0xFF7FE1B0.toInt(); val BL = 0xFF8ACBF1.toInt()
    /** How far a pill's light reaches beyond it; the room around it is also room for the finger. */
    const val HALO = 8f
    val face: Typeface by lazy { Typeface.create(Typeface.DEFAULT, 500, false) }; val strong: Typeface by lazy { Typeface.create(Typeface.DEFAULT, 700, false) }
    fun text(c: Context, s: CharSequence, dp: Float, f: Typeface = face, color: Int = INK) = TextView(c).apply { typeface = f; val k = minOf(c.resources.configuration.fontScale, 1.12f); setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp * k); setTextColor(color); text = s; includeFontPadding = false }
    fun icon(c: Context, res: Int, color: Int = LINE) = ImageView(c).apply { setImageResource(res); imageTintList = ColorStateList.valueOf(color); scaleType = ImageView.ScaleType.FIT_CENTER }
    private fun ripple(d: Drawable, inset: Int, r: Float): Drawable = RippleDrawable(ColorStateList.valueOf(0x22304080), d, android.graphics.drawable.InsetDrawable(GradientDrawable().apply { setColor(-1); cornerRadius = r }, inset))

    /** A white pill with its light. [on]: filled with the colours, the way a button that is in use looks. */
    class Pill(private val d: Float, private val on: Boolean) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var fill: Shader? = null; private var edge: Shader? = null
        override fun onBoundsChange(b: Rect) { val l = b.left + HALO * d; val r = b.right - HALO * d; val t = b.top + HALO * d; val e = b.bottom - HALO * d
            fill = if (on) LinearGradient(l, t, r, e, intArrayOf(0xFF8DBBFF.toInt(), 0xFF62DDE6.toInt(), 0xFF8FEFA0.toInt()), null, Shader.TileMode.CLAMP) else LinearGradient(l, 0f, r, 0f, intArrayOf(0xFFF6F1FF.toInt(), 0xFFECF2FF.toInt(), 0xFFF2FBFA.toInt()), null, Shader.TileMode.CLAMP)
            edge = LinearGradient(l, t, r, e, intArrayOf(0xFFDCCBFF.toInt(), 0xFFBFD5FF.toInt(), 0xFFB6F0E1.toInt()), null, Shader.TileMode.CLAMP) }
        override fun draw(c: Canvas) { val b = RectF(bounds); b.inset(HALO * d, HALO * d); val r = b.height() / 2; p.style = Paint.Style.STROKE; p.shader = edge
            for ((w, a) in GLOW) { p.strokeWidth = w * d; p.alpha = a; c.drawRoundRect(b, r, r, p) }
            p.style = Paint.Style.FILL; p.alpha = 255; p.shader = fill; c.drawRoundRect(b, r, r, p)
            if (!on) { p.style = Paint.Style.STROKE; p.shader = edge; val q = RectF(b); q.inset(.5f * d, .5f * d); p.strokeWidth = 2.6f * d; p.alpha = 70; c.drawRoundRect(q, r, r, p); p.strokeWidth = 1.1f * d; p.alpha = 235; c.drawRoundRect(q, r, r, p) }; p.shader = null }
        override fun setAlpha(a: Int) {}; override fun setColorFilter(f: ColorFilter?) {}; @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
    private val GLOW = listOf(15f to 20, 11f to 28, 7.5f to 40, 4.5f to 56, 2f to 80)

    /** Frosted glass: the frozen picture under it, made tiny and so without any detail, washed with pale blue and mint. */
    class Glass(private val d: Float, private val tiny: Bitmap, private val at: (Matrix) -> Unit) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val sh = BitmapShader(tiny, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); private val m = Matrix()
        override fun draw(c: Canvas) { val b = RectF(bounds); val r = b.height() / 2; m.reset(); at(m); sh.setLocalMatrix(m); p.shader = sh; p.alpha = 255; c.drawRoundRect(b, r, r, p); p.shader = null; p.color = 0x33000000; c.drawRoundRect(b, r, r, p)
            p.color = -1; p.shader = LinearGradient(b.left, 0f, b.right, 0f, intArrayOf(0x86CCE0F9.toInt(), 0x86D2EBF5.toInt(), 0x86D8F3EC.toInt()), null, Shader.TileMode.CLAMP); c.drawRoundRect(b, r, r, p); p.shader = null }
        override fun setAlpha(a: Int) {}; override fun setColorFilter(f: ColorFilter?) {}; @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** A pill to press: its sign, then its words. Without words it is round. */
    fun pill(c: Context, label: String, res: Int, name: String = label, on: Boolean = false, tint: Int = INK, go: () -> Unit) = LinearLayout(c).apply { val h = c.dp(HALO).toInt(); gravity = Gravity.CENTER; layoutDirection = View.LAYOUT_DIRECTION_RTL; background = ripple(Pill(c.dp(1f), on), h, c.dp(14f)); contentDescription = name; isClickable = true; isFocusable = true; setOnClickListener { go() }
        val round = label.isEmpty(); minimumWidth = c.dp(28) + 2 * h; if (round) setPadding(h, h, h, h) else setPaddingRelative(c.dp(10.5f).toInt() + h, h, c.dp(12) + h, h)
        addView(icon(c, res, tint), LinearLayout.LayoutParams(c.dp(16), c.dp(16))); if (!round) addView(text(c, label, 12f, face, tint).apply { maxLines = 1; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = c.dp(6) }) }
    fun pillHeight(c: Context) = c.dp(28) + 2 * c.dp(HALO).toInt()

    /** One round white button of the glass strip; the whole cell takes the touch. */
    fun disk(c: Context, name: String, res: Int, go: () -> Unit) = FrameLayout(c).apply { contentDescription = name; isClickable = true; isFocusable = true; setOnClickListener { go() }
        addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(DISK) } }, FrameLayout.LayoutParams(c.dp(28), c.dp(28), Gravity.CENTER)); addView(icon(c, res), FrameLayout.LayoutParams(c.dp(17), c.dp(17), Gravity.CENTER)); foreground = RippleDrawable(ColorStateList.valueOf(0x22304080), null, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(-1) }) }

    fun card(c: Context) = Look.col(c).apply { background = GradientDrawable().apply { setColor(0xFFFBFBFE.toInt()); cornerRadius = c.dp(22f); setStroke(c.dp(1), 0x18304080) }; elevation = c.dp(8f); isClickable = true; layoutDirection = View.LAYOUT_DIRECTION_RTL }
}
