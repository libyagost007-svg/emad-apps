package ly.emad.madd;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

/** ألوان وقياسات مشتركة: بحر عميق ولؤلؤ. */
final class Ui {
    static final int SEA = 0xFF0A2328, DEEP = 0xFF081E23, INK = 0xFF05171B, TEAL = 0xFF17434A, CARD = 0xFF12363D,
        PEARL = 0xFFF1E9DA, AQUA = 0xFF7FD9CB, MUTED = 0xFF9DBBB8, CORAL = 0xFFFF9B7B, FAINT = 0x14FFFFFF, HAIR = 0x1FFFFFFF;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static Typeface bold, med, reg;

    private Ui() { }

    static void init(Context c) {
        if (bold != null) return;
        try {
            bold = c.getResources().getFont(R.font.tajawal_bold);
            med = c.getResources().getFont(R.font.tajawal_medium);
            reg = c.getResources().getFont(R.font.tajawal_regular);
        } catch (RuntimeException e) { bold = Typeface.DEFAULT_BOLD; med = reg = Typeface.DEFAULT; }
    }

    static float dpf(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }
    static int dp(Context c, float v) { return Math.round(dpf(c, v)); }

    static Txt text(Context c, CharSequence s, float sp, Typeface f, int color) {
        Txt t = new Txt(c);
        t.setTypeface(f);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setText(s);
        return t;
    }

    static ImageView icon(Context c, int res, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.CENTER);
        return v;
    }

    static GradientDrawable round(Context c, int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dpf(c, r));
        return g;
    }

    static Drawable press(Context c, int color, float r) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(c, color, r), round(c, 0xFFFFFFFF, r));
    }

    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static LinearLayout.LayoutParams top(LinearLayout.LayoutParams p, int m) { p.topMargin = m; return p; }
    static View gap(Context c, int h) { View v = new View(c); v.setLayoutParams(lp(1, h)); return v; }

    static void buzz(Context c, boolean strong) {
        if (!P.haptic(c)) return;
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createPredefined(strong ? VibrationEffect.EFFECT_CLICK : VibrationEffect.EFFECT_TICK));
        } catch (RuntimeException ignored) { }
    }

    static void toast(Context c, String s) { try { Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) { } }

    /** أرقام لاتينية دائمًا، كما في هاتفه. */
    static String num(int n) { return String.format(java.util.Locale.US, "%d", n); }
}
