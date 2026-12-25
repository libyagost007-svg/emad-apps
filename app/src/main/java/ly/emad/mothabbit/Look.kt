package ly.emad.mothabbit

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Night and ember: the colours and pieces every screen is made of. */
object Look {
    const val NIGHT = 0xFF0E0F1F.toInt(); const val DEEP = 0xF21A1C33.toInt(); const val CARD = 0xFF1C1F38.toInt(); const val LIFT = 0xFF2A2E4E.toInt(); const val HAIR = 0x24FFFFFF
    const val EMBER = 0xFFF6B94A.toInt(); const val CORAL = 0xFFFF8166.toInt(); const val VIOLET = 0xFF9C8CFF.toInt(); const val AQUA = 0xFF5BD8CB.toInt(); const val PEARL = 0xFFF7F2E8.toInt(); const val MUTED = 0xFFA9ACC8.toInt(); const val INK = 0xFF1A1205.toInt()
    const val FULL = ViewGroup.LayoutParams.MATCH_PARENT; const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    lateinit var bold: Typeface; lateinit var med: Typeface; lateinit var reg: Typeface
    fun init(c: Context) { if (!::bold.isInitialized) try { bold = c.resources.getFont(R.font.tajawal_bold); med = c.resources.getFont(R.font.tajawal_medium); reg = c.resources.getFont(R.font.tajawal_regular) } catch (e: RuntimeException) { bold = Typeface.DEFAULT_BOLD; med = Typeface.DEFAULT; reg = Typeface.DEFAULT } }
    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dp(v: Int) = Math.round(v * resources.displayMetrics.density)
    fun text(c: Context, s: CharSequence, sp: Float, f: Typeface, color: Int) = Txt(c).apply { typeface = f; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(color); text = s }
    /** On buttons the letters grow with the phone's own size, but only as far as the button can hold them. */
    private fun Txt.held(c: Context, dp: Float, most: Float) = apply { setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp * minOf(c.resources.configuration.fontScale, most)) }
    fun icon(c: Context, res: Int, color: Int) = ImageView(c).apply { setImageResource(res); imageTintList = ColorStateList.valueOf(color); scaleType = ImageView.ScaleType.CENTER_INSIDE }
    fun round(color: Int, r: Float, line: Int = 0, w: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = r; if (w > 0) setStroke(w, line) }
    fun press(d: Drawable, r: Float): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, round(-1, r))
    fun row(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    fun col(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) = LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }
    /** A wide button. The strong one is the thing the hand came for. */
    fun button(c: Context, label: String, res: Int, strong: Int, go: () -> Unit): LinearLayout = row(c).apply {
        val fill = when (strong) { 2 -> EMBER; 1 -> AQUA; else -> LIFT }; val ink = if (strong > 0) INK else PEARL; val r = c.dp(18f); gravity = Gravity.CENTER; background = press(round(fill, r), r); setPadding(c.dp(12), 0, c.dp(12), 0); isClickable = true; isFocusable = true; contentDescription = label
        if (res != 0) addView(icon(c, res, ink), lp(c.dp(20), c.dp(20))); addView(text(c, label, 15.5f, bold, ink).held(c, 15.5f, 1.12f).one().center().apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(WRAP, WRAP, 0f, if (res != 0) c.dp(7) else 0)); setOnClickListener { go() } }
    /** A small tool: a sign and its name under it. */
    fun tool(c: Context, label: String, res: Int, go: () -> Unit): LinearLayout = col(c).apply { gravity = Gravity.CENTER; isClickable = true; isFocusable = true; contentDescription = label; background = press(round(0, c.dp(14f)), c.dp(14f)); setPadding(0, c.dp(6), 0, c.dp(5))
        addView(icon(c, res, PEARL), lp(c.dp(22), c.dp(22))); addView(text(c, label, 11.5f, med, MUTED).held(c, 11.5f, 1.08f).one().center().apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(FULL, WRAP, 0f, 0, c.dp(3))); setOnClickListener { go() } }
}

/** Tajawal text. The hamza above the alef stands higher than the font says, so the first line gets that much more room. */
class Txt(c: Context) : TextView(c) {
    private var size0 = 0f; private var face0: Any? = null; private var rise = 0
    init { includeFontPadding = false; gravity = Gravity.START; textAlignment = TEXT_ALIGNMENT_VIEW_START }
    private fun rise(): Int { val p = paint ?: return 0; if (p.textSize != size0 || p.typeface !== face0) { size0 = p.textSize; face0 = p.typeface; val r = Rect(); p.getTextBounds("أآٱ", 0, 3, r); rise = maxOf(0, Math.ceil((p.fontMetrics.ascent - r.top).toDouble()).toInt() + 1) }; return rise }
    override fun getCompoundPaddingTop() = super.getCompoundPaddingTop() + rise()
    fun one() = apply { setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END }
    fun center() = apply { gravity = Gravity.CENTER; textAlignment = TEXT_ALIGNMENT_CENTER }
}
