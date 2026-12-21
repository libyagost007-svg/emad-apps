package ly.emad.zil;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** ألوان «ظِل»: أخضر زمردي غامق مع ذهبي، وخط تجوال (Tajawal). */
final class Ui {
    static final int BG = 0xFF07130E, BAR = 0xFF0B1D15, CARD = 0xFF0E2419, CARD2 = 0xFF12291F,
            FIELD = 0xFF102A1F, LINE = 0xFF1F4A39, LINE2 = 0xFF16352A;
    static final int GREEN = 0xFF1FA855, MINT = 0xFF7FE0A6, GOLD = 0xFFD9B66E, GOLD_HI = 0xFFF0D493,
            INK = 0xFF04110A, TEXT = 0xFFEDF3EF, SOFT = 0xFFD5E5DC, MUTED = 0xFF9DBAAD, DIM = 0xFF7E9C8F,
            AMBER_BG = 0xFF241B0C, AMBER = 0xFFF0C77A, RED_BG = 0xFF3A1E1E, RED = 0xFFFFB4A8, BLUE = 0xFF9FD3FF;

    static Typeface bold, med, reg;

    private Ui() {}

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

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    static GradientDrawable round(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    static void bg(View v, int fill, int stroke, float radiusDp) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                round(v.getContext(), fill, stroke, radiusDp), round(v.getContext(), 0xFFFFFFFF, 0, radiusDp)));
    }

    /** زر بحواف دائرية. ذهبي أو أخضر أو شفاف بإطار. */
    static TextView button(Context c, String label, int fill, int textColor, int stroke) {
        TextView b = text(c, label, 14, bold, textColor);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setMinHeight(dp(c, 44));
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(label);
        bg(b, fill, stroke, 14);
        return b;
    }

    static TextView chip(Context c, String label, int fill, int textColor) {
        TextView b = text(c, label, 13, bold, textColor);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        b.setMinHeight(dp(c, 34));
        b.setClickable(true);
        bg(b, fill, fill == 0 ? LINE : 0, 17);
        return b;
    }

    static TextView tag(Context c, String label, int fill, int color) {
        TextView t = text(c, label, 11, bold, color);
        t.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        t.setBackground(round(c, fill, 0, 8));
        return t;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    static LinearLayout.LayoutParams margins(Context c, int w, int h, int start, int top, int end, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMarginStart(dp(c, start)); p.topMargin = dp(c, top);
        p.setMarginEnd(dp(c, end)); p.bottomMargin = dp(c, bottom);
        return p;
    }

    static void copy(Context c, String label, String value) {
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText(label, value));
        buzz(c);
        Toast.makeText(c, "تم النسخ: " + value, Toast.LENGTH_SHORT).show();
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); }

    static void buzz(Context c) {
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
        } catch (RuntimeException ignored) { }
    }

    /** وقت قصير: 2:41 اليوم، «أمس»، أو التاريخ. */
    static String when(long ts) {
        Calendar now = Calendar.getInstance(), t = Calendar.getInstance();
        t.setTimeInMillis(ts);
        Locale en = Locale.ENGLISH;
        if (now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR))
            return new SimpleDateFormat("h:mm", en).format(new Date(ts));
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR))
            return "أمس";
        return new SimpleDateFormat("d/M", en).format(new Date(ts));
    }

    static String clock(long ts) { return new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(ts)); }

    static String dateTime(long ts) { return new SimpleDateFormat("d/M/yyyy h:mm a", Locale.ENGLISH).format(new Date(ts)); }

    static void statusBars(Activity a) {
        a.getWindow().setStatusBarColor(BAR);
        a.getWindow().setNavigationBarColor(BAR);
    }

    static String minutes(long ms) {
        long m = ms / 60000;
        if (m < 60) return m + " د";
        return (m / 60) + " س " + (m % 60) + " د";
    }
}
