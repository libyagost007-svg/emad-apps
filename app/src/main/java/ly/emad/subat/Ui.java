package ly.emad.subat;

import ly.emad.roam.R;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.SeekBar;
import android.widget.TextView;

/** ألوان وخطوط مشتركة: كحلي وذهبي بخط تجوال. */
final class Ui {
    static final int GOLD1 = 0xFFF7E3A6, GOLD2 = 0xFFC79A3E, GOLD3 = 0xFFA8772A, INK = 0xFF1A1307;
    static final int BG = 0xFF07090F, NAVY = 0xFF0B0F1A, NAVY2 = 0xFF1D2A44, LINE = 0xFF2B3550;
    static final int TEXT = 0xFFF3EAD6, MUTED = 0xFF8F9BB5, LABEL = 0xFFA8946A;
    static final int GREEN = 0xFF3DDC97, OFF = 0xFF5D6A87, RED = 0xFFFF5A6E;

    static Typeface bold, med, reg;

    static void init(Context c) {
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

    static float dp(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }
    static int dpi(Context c, float v) { return Math.round(dp(c, v)); }

    static TextView text(Context c, CharSequence s, float sp, Typeface tf, int color) {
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

    static GradientDrawable round(Context c, int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dpi(c, strokeDp)), stroke);
        return g;
    }

    static GradientDrawable grad(Context c, int a, int b, float radiusDp, GradientDrawable.Orientation o) {
        GradientDrawable g = new GradientDrawable(o, new int[]{a, b});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static void gold(SeekBar s) {
        s.setProgressTintList(ColorStateList.valueOf(GOLD2));
        s.setThumbTintList(ColorStateList.valueOf(GOLD1));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
    }

    static void buzz(Context c, boolean strong) {
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            if (android.os.Build.VERSION.SDK_INT >= 29)
                v.vibrate(VibrationEffect.createPredefined(strong ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_TICK));
            else v.vibrate(VibrationEffect.createOneShot(strong ? 30 : 12, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException ignored) { }
    }
}
