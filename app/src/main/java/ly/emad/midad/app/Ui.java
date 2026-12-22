package ly.emad.midad.app;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

import ly.emad.midad.core.AppIcons;
import ly.emad.midad.core.Prefs;

/** App style: palette, font, and the small building blocks (cards, rows, bubbles, buttons). Owner: app. */
public final class Ui {
    private Ui() { }

    // ---------------- palette ----------------
    public static boolean dark = true;
    public static int BG = 0xFF04060F, TEXT = 0xFFF3F0EA, TEXT2 = 0xFFD0D3E6, MUTED = 0xFFA5AAC4, ACCENT = 0xFFA0ADE6,
            DANGER = 0xFFEB5757, WARN = 0xFFE9B949, SUCCESS = 0xFF3DD68C, SHEET1 = 0xFF131316, SHEET2 = 0xFF0A0A0C;
    public static final int G1 = 0xFF0E2EA5, G2 = 0xFF020217;

    /** Resolves the app look (pref app_look: 0 dark, 1 light, 2 auto) and fills the palette. Call in every activity onCreate. */
    public static void init(Context c) {
        dark = isDarkLook(c);
        if (dark) {
            BG = 0xFF04060F; TEXT = 0xFFF3F0EA; TEXT2 = 0xFFD0D3E6; MUTED = 0xFFA5AAC4; ACCENT = 0xFFA0ADE6;
            DANGER = 0xFFEB5757; WARN = 0xFFE9B949; SUCCESS = 0xFF3DD68C; SHEET1 = 0xFF131316; SHEET2 = 0xFF0A0A0C;
        } else {
            BG = 0xFFF4F5FA; TEXT = 0xFF14172B; TEXT2 = 0xFF3A3F5A; MUTED = 0xFF5F6580; ACCENT = 0xFF0E2EA5;
            DANGER = 0xFFC62F2F; WARN = 0xFFA87400; SUCCESS = 0xFF14864F; SHEET1 = 0xFFF7F8FC; SHEET2 = 0xFFFFFFFF;
        }
    }

    public static boolean isDarkLook(Context c) {
        int look = Prefs.i(c, "app_look", 0);
        if (look == 0) return true;
        if (look == 1) return false;
        if (Prefs.b(c, "theme_schedule_enabled", false)) {
            Calendar cal = Calendar.getInstance();
            int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            int s = Prefs.i(c, "theme_night_start", 1320), e = Prefs.i(c, "theme_night_end", 420);
            return s <= e ? (m >= s && m < e) : (m >= s || m < e);
        }
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** "Ink": white in dark mode, black in light mode, at the given alpha (0..1). */
    public static int ink(float a) { return Color.argb(Math.round(a * 255), dark ? 255 : 0, dark ? 255 : 0, dark ? 255 : 0); }

    public static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(a * 255) << 24); }

    public static int dp(Context c, float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics())); }

    public static float dpf(Context c, float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()); }

    // ---------------- font ----------------
    private static final Map<Integer, Typeface> FONTS = new HashMap<>();

    /** App font (Readex Pro, OFL) at weight 400/500/600/700; falls back to the system font. */
    public static Typeface font(Context c, int weight) {
        Typeface t = FONTS.get(weight);
        if (t != null) return t;
        try {
            t = new Typeface.Builder(c.getAssets(), "app/fonts/ReadexPro.ttf").setFontVariationSettings("'wght' " + weight).build();
        } catch (Throwable e) {
            t = null;
        }
        if (t == null) t = Typeface.create(Typeface.DEFAULT, weight, false);
        FONTS.put(weight, t);
        return t;
    }

    public static TextView text(Context c, CharSequence s, float sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(font(c, weight));
        t.setTextColor(color);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return t;
    }

    // ---------------- spring ----------------
    /** Damped spring as a time interpolator (mass 1). duration() gives a matching animation length. */
    public static final class Spring implements TimeInterpolator {
        final double z, w, wd;
        final float dur;
        public Spring(double damping, double stiffness) {
            z = damping; w = Math.sqrt(stiffness); wd = w * Math.sqrt(Math.max(1e-6, 1 - z * z));
            dur = (float) Math.min(1.2, Math.max(0.2, 6.9 / (z * w)));
        }
        public long duration() { return Math.round(dur * 1000); }
        @Override public float getInterpolation(float input) {
            if (input >= 1f) return 1f;
            double t = input * dur;
            return (float) (1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + z * w / wd * Math.sin(wd * t)));
        }
    }

    public static final TimeInterpolator EASE = new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);

    // ---------------- drawables ----------------
    /** Glass card (dark) or white card (light). Corner radius 24 dp, or half the height when the card is ≤ 60 dp. */
    public static final class CardDrawable extends Drawable {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), hi = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float r24, h60, sw;
        final RectF rf = new RectF();
        Float fixed;
        public CardDrawable(Context c) {
            r24 = dpf(c, 24); h60 = dpf(c, 60); sw = dpf(c, 1);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(sw);
            hi.setStyle(Paint.Style.STROKE);
            hi.setStrokeWidth(sw);
        }
        public CardDrawable radius(float r) { fixed = r; return this; }
        float radius(Rect b) { return fixed != null ? fixed : (b.height() <= h60 ? b.height() / 2f : r24); }
        @Override protected void onBoundsChange(Rect b) {
            if (dark) {
                fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x18FFFFFF, 0x0AFFFFFF, Shader.TileMode.CLAMP));
                hi.setShader(new LinearGradient(b.left, b.top, b.left + b.width() * 0.55f, b.top + b.height() * 0.6f,
                        0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                edge.setColor(0x14FFFFFF);
            } else {
                fill.setShader(null);
                fill.setColor(0xFFFFFFFF);
                hi.setShader(null);
                hi.setColor(0);
                edge.setColor(0x0D000000);
            }
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float r = radius(b);
            rf.set(b.left + sw / 2, b.top + sw / 2, b.right - sw / 2, b.bottom - sw / 2);
            c.drawRoundRect(rf, r, r, fill);
            c.drawRoundRect(rf, r, r, edge);
            if (dark) c.drawRoundRect(rf, r, r, hi);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Outline that follows the card radius rule, for shadow and clipping. */
    public static ViewOutlineProvider cardOutline(final Context c, final Float fixed) {
        final float r24 = dpf(c, 24), h60 = dpf(c, 60);
        return new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                float r = fixed != null ? fixed : (v.getHeight() <= h60 ? v.getHeight() / 2f : r24);
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        };
    }

    /** Styles v as a card (background, shadow, clip). */
    public static void card(View v, Float radius) {
        Context c = v.getContext();
        CardDrawable d = new CardDrawable(c);
        if (radius != null) d.radius(radius);
        v.setBackground(d);
        v.setOutlineProvider(cardOutline(c, radius));
        v.setClipToOutline(true);
        v.setElevation(dpf(c, dark ? 6 : 3));
        v.setOutlineSpotShadowColor(dark ? 0x38000000 : 0x08000000);
        v.setOutlineAmbientShadowColor(dark ? 0x38000000 : 0x08000000);
    }

    public static GradientDrawable gradient(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{G1, G2});
        g.setCornerRadius(radius);
        return g;
    }

    public static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** Press feedback: ripple in ink colour (clipped by the parent outline) plus a gentle scale. */
    public static void pressable(View v, float scale) {
        v.setClickable(true);
        v.setFocusable(true);
        if (v.getBackground() == null)
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(ink(0.08f)), null, new ColorDrawable(Color.WHITE)));
        if (scale < 1f) pressScale(v, scale);
    }

    public static void pressScale(View v, final float scale) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(scale).scaleY(scale).setDuration(90).setInterpolator(EASE).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new Spring(0.6, 500)).start();
                    break;
            }
            return false;
        });
    }

    // ---------------- small views ----------------
    /** 40 dp circle with the accent gradient, gloss and a white line icon. */
    public static final class Bubble extends View {
        String icon;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), gloss = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        float iconDp = 21;
        int fillA = G1, fillB = G2, iconColor = Color.WHITE;
        public Bubble(Context c, String icon) {
            super(c);
            this.icon = icon;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dpf(c, 1));
            ring.setColor(0x24FFFFFF);
        }
        public Bubble iconSize(float dp) { iconDp = dp; invalidate(); return this; }
        public Bubble colors(int a, int b, int icon) { fillA = a; fillB = b; iconColor = icon; onSizeChanged(getWidth(), getHeight(), 0, 0); invalidate(); return this; }
        public void setIcon(String s) { icon = s; invalidate(); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            p.setShader(new LinearGradient(0, 0, w, h, fillA, fillB, Shader.TileMode.CLAMP));
            gloss.setShader(new LinearGradient(0, 0, 0, h * 0.55f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
            c.drawCircle(w / 2, h / 2, r, p);
            c.drawOval(w / 2 - r * 0.78f, h / 2 - r * 0.96f, w / 2 + r * 0.78f, h / 2 + r * 0.1f, gloss);
            c.drawCircle(w / 2, h / 2, r - ring.getStrokeWidth() / 2, ring);
            if (icon != null) AppIcons.draw(c, icon, w / 2, h / 2, dpf(getContext(), iconDp), iconColor);
        }
    }

    /** A plain line icon that mirrors itself in RTL when mirror is true (chevrons, back). */
    public static final class Icon extends View {
        String name;
        int color;
        float sizeDp;
        boolean mirror;
        public Icon(Context c, String name, float sizeDp, int color, boolean mirror) {
            super(c);
            this.name = name; this.sizeDp = sizeDp; this.color = color; this.mirror = mirror;
        }
        public void set(String n, int col) { name = n; color = col; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (mirror && getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) { c.save(); c.scale(-1, 1, w / 2, h / 2); }
            AppIcons.draw(c, name, w / 2, h / 2, dpf(getContext(), sizeDp), color);
            if (mirror && getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) c.restore();
        }
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Section header: accent pill, label 13 sp / 600, then a fading hairline. */
    public static View sectionHeader(Context c, String title) {
        LinearLayout l = hbox(c);
        l.setPaddingRelative(dp(c, 22), dp(c, 14), dp(c, 22), dp(c, 10));
        View pill = new View(c);
        pill.setBackground(gradient(dp(c, 2)));
        l.addView(pill, lp(dp(c, 3), dp(c, 14)));
        TextView t = text(c, title, 13, 600, TEXT2);
        LinearLayout.LayoutParams tl = lp(WRAP, WRAP);
        tl.setMarginStart(dp(c, 8));
        l.addView(t, tl);
        View line = new View(c) {
            final Paint p = new Paint();
            @Override protected void onDraw(Canvas cv) {
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                float w = getWidth();
                p.setShader(new LinearGradient(rtl ? w : 0, 0, rtl ? 0 : w, 0, ink(0.12f), ink(0), Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, getHeight(), p);
            }
        };
        LinearLayout.LayoutParams ll = lp(0, Math.max(1, dp(c, 1)), 1);
        ll.setMarginStart(dp(c, 10));
        l.addView(line, ll);
        l.setContentDescription(title);
        return l;
    }

    public static TextView note(Context c, String s) {
        TextView t = text(c, s, 12, 400, MUTED);
        t.setLineSpacing(dpf(c, 3), 1f);
        t.setPaddingRelative(dp(c, 22), dp(c, 6), dp(c, 22), dp(c, 10));
        return t;
    }

    /** Primary button: accent gradient, 22 dp radius, white 15 sp / 600, press scale 0.97. */
    public static TextView primary(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 15, 600, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        GradientDrawable g = gradient(dp(c, 22));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
        t.setOnClickListener(l);
        t.setContentDescription(s);
        pressScale(t, 0.97f);
        return t;
    }

    public static TextView textButton(Context c, String s, int color, View.OnClickListener l) {
        TextView t = text(c, s, 15, 600, color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(ink(0.08f)), null, round(Color.WHITE, dp(c, 18))));
        t.setOnClickListener(l);
        t.setContentDescription(s);
        return t;
    }

    /** Small pill showing a value (slider value pill). */
    public static TextView pill(Context c, String s) {
        TextView t = text(c, s, 12, 600, ACCENT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3));
        t.setBackground(round(alpha(ACCENT, 0.14f), dp(c, 20)));
        return t;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(ink(0.07f));
        LinearLayout.LayoutParams l = lp(MATCH, Math.max(1, dp(c, 1)));
        l.setMarginStart(dp(c, 18));
        l.setMarginEnd(dp(c, 18));
        v.setLayoutParams(l);
        return v;
    }

    public static void ellipsize(TextView t, int lines) {
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    public static boolean rtl(View v) { return v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL; }
}
