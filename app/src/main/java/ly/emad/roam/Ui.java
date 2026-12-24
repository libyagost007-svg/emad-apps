package ly.emad.roam;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/** ألوان وخطوط ورسومات مشتركة بين شاشات التطبيق. */
public final class Ui {
    public static final int GOLD1 = 0xFFF7E3A6, GOLD2 = 0xFFC79A3E, GOLD3 = 0xFFA8772A, INK = 0xFF1A1307;
    public static final int BG = 0xFF07090F, NAVY = 0xFF0B0F1A, NAVY2 = 0xFF1D2A44, LINE = 0xFF2B3550;
    public static final int TEXT = 0xFFF3EAD6, MUTED = 0xFF8F9BB5, LABEL = 0xFFA8946A;
    public static final int RED1 = 0xFFFF5A6E, RED2 = 0xFF8C1426, GREEN = 0xFF3DDC97, OFF = 0xFF5D6A87;

    public static Typeface bold, med, reg;

    public static void init(Context c) {
        if (bold != null) return;
        Resources r = c.getResources();
        try {
            bold = r.getFont(R.font.tajawal_bold);
            med = r.getFont(R.font.tajawal_medium);
            reg = r.getFont(R.font.tajawal_regular);
        } catch (RuntimeException e) {
            bold = Typeface.DEFAULT_BOLD; med = Typeface.DEFAULT; reg = Typeface.DEFAULT;
        }
    }

    public static float dp(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }
    public static int dpi(Context c, float v) { return Math.round(dp(c, v)); }

    public static TextView text(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    public static GradientDrawable round(Context c, int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dpi(c, strokeDp)), stroke);
        return g;
    }

    public static GradientDrawable grad(Context c, int a, int b, float radiusDp, GradientDrawable.Orientation o) {
        GradientDrawable g = new GradientDrawable(o, new int[]{a, b});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static void buzz(Context c, boolean strong) {
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator())
                v.vibrate(VibrationEffect.createPredefined(strong ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_TICK));
        } catch (RuntimeException ignored) { }
    }

    /** شكل شريحة بزاوية مقطوعة، مركزها cx,cy. */
    public static Path sim(float cx, float cy, float w, float h) {
        float l = cx - w / 2, t = cy - h / 2, r = cx + w / 2, b = cy + h / 2, cut = w * 0.3f, rad = w * 0.12f;
        Path p = new Path();
        p.moveTo(l + rad, t);
        p.lineTo(r - cut, t);
        p.lineTo(r, t + cut);
        p.lineTo(r, b - rad);
        p.quadTo(r, b, r - rad, b);
        p.lineTo(l + rad, b);
        p.quadTo(l, b, l, b - rad);
        p.lineTo(l, t + rad);
        p.quadTo(l, t, l + rad, t);
        p.close();
        return p;
    }

    /** شريحة صغيرة على الشريحة (المربع الذهبي). */
    public static void chip(Canvas cv, float cx, float cy, float w, float h, int fill, int line) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(fill);
        RectF r = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        cv.drawRoundRect(r, w * 0.18f, w * 0.18f, p);
        p.setColor(line);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, w * 0.05f));
        cv.drawLine(r.left, cy, r.right, cy, p);
        cv.drawLine(cx, r.top, cx, r.bottom, p);
        cv.drawLine(r.left, cy - h * 0.22f, cx - w * 0.15f, cy - h * 0.22f, p);
        cv.drawLine(cx + w * 0.15f, cy + h * 0.22f, r.right, cy + h * 0.22f, p);
    }

    /** رمز الإيقاف ⏻ */
    public static void power(Canvas cv, float cx, float cy, float r, int color, float stroke) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(stroke);
        p.setColor(color);
        cv.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -60, 300, false, p);
        cv.drawLine(cx, cy - r * 1.25f, cx, cy - r * 0.1f, p);
    }

    /** أعمدة الإشارة (للتفعيل). */
    public static void bars(Canvas cv, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float w = r * 0.36f, gap = r * 0.18f, total = 4 * w + 3 * gap, x = cx - total / 2, base = cy + r * 0.8f;
        for (int i = 0; i < 4; i++) {
            float hgt = r * (0.5f + i * 0.38f);
            cv.drawRoundRect(new RectF(x, base - hgt, x + w, base), w * 0.3f, w * 0.3f, p);
            x += w + gap;
        }
    }

    /** أيقونة الاختصار على الشاشة الرئيسية. */
    public static Bitmap shortcutIcon(boolean lock) {
        int s = 216;
        Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, s, s, lock ? RED1 : GOLD1, lock ? RED2 : GOLD3, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, s, s, p);
        p.setShader(new RadialGradient(s * 0.3f, s * 0.25f, s * 0.6f, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, s, s, p);
        if (lock) power(cv, s / 2f, s / 2f + 6, s * 0.17f, 0xFFFFFFFF, s * 0.055f);
        else bars(cv, s / 2f, s / 2f, s * 0.17f, INK);
        return bm;
    }
}
