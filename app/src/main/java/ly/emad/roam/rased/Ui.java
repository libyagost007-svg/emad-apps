package ly.emad.roam.rased;

import ly.emad.roam.R;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** ألوان وخطوط «رصيد»: أسود كحلي وذهبي، بخط تجوال. */
final class Ui {
    static final int BG1 = 0xFF0A0E16, BG2 = 0xFF121A28, CARD = 0xFF151C2A, CARD2 = 0xFF1A2333, WARM = 0xFF1B1A16;
    static final int GOLD = 0xFFD9B46C, GOLD_L = 0xFFF3DDA6, GOLD_D = 0xFFA9823F, CREAM = 0xFFF6E7C1;
    static final int TXT = 0xFFF4EFE4, SUB = 0xFF97A0B0, MUTE = 0xFF5E6878, LINE = 0xFF262F40, TRACK = 0xFF2A3344;
    static final int UP = 0xFFFF7A6B, DOWN = 0xFF3DD68C, BLUE = 0xFF7FA7D9, INK = 0xFF0A0E16;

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
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.15f);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        return t;
    }

    /** رقم إنجليزي يتكتب من الشمال لليمين حتى في واجهة عربية. */
    static TextView num(Context c, CharSequence s, float sp, int color) {
        TextView t = text(c, s, sp, bold, color);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        return t;
    }

    /** نص من الشمال لليمين (كود ولا رقم) جوّا جملة عربية، معزول باش ما يتقلبش. */
    static String ltr(String s) { return "\u202A" + s + "\u202C"; }

    static GradientDrawable round(Context c, int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dpi(c, strokeDp)), stroke);
        return g;
    }

    static GradientDrawable grad(Context c, int[] colors, float radiusDp, GradientDrawable.Orientation o) {
        GradientDrawable g = new GradientDrawable(o, colors);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable goldFill(Context c, float radius) {
        return grad(c, new int[]{0xFFF6E3B0, GOLD, GOLD_D}, radius, GradientDrawable.Orientation.TL_BR);
    }

    /** كرت كحلي بحافة ذهبية خفيفة. */
    static android.graphics.drawable.Drawable card(Context c, float radius, boolean hero) {
        GradientDrawable fill = hero ? grad(c, new int[]{0xFF1F2738, 0xFF111723}, radius, GradientDrawable.Orientation.TL_BR)
                : round(c, CARD, 0, 0, radius);
        GradientDrawable edge = round(c, Color.TRANSPARENT, hero ? 0x80D9B46C : 0x40D9B46C, 1, radius);
        return new LayerDrawable(new android.graphics.drawable.Drawable[]{fill, edge});
    }

    static android.graphics.drawable.Drawable warm(Context c, float radius) {
        return round(c, WARM, 0x99D9B46C, 1, radius);
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static TextView pill(Context c, CharSequence s, int color, float sp) {
        TextView t = text(c, s, sp, bold, color);
        t.setPadding(dpi(c, 10), dpi(c, 5), dpi(c, 10), dpi(c, 5));
        t.setBackground(round(c, (color & 0x00FFFFFF) | 0x24000000, 0, 0, 14));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static TextView goldButton(Context c, CharSequence s) {
        TextView t = text(c, s, 15, bold, INK);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dpi(c, 16), dpi(c, 14), dpi(c, 16), dpi(c, 14));
        t.setBackground(goldFill(c, 26));
        return t;
    }

    static TextView lineButton(Context c, CharSequence s) {
        TextView t = text(c, s, 14, bold, GOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dpi(c, 14), dpi(c, 13), dpi(c, 14), dpi(c, 13));
        t.setBackground(round(c, Color.TRANSPARENT, 0xB3D9B46C, 1, 26));
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static LinearLayout.LayoutParams margins(Context c, int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        // بداية ونهاية (مش يمين ويسار) عشان الواجهة العربية من اليمين للشمال
        p.setMargins(0, dpi(c, t), 0, dpi(c, b));
        p.setMarginStart(dpi(c, l));
        p.setMarginEnd(dpi(c, r));
        return p;
    }
}
