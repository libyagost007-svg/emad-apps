package ly.emad.munazzif;

import ly.emad.roam.R;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** واجهة فخمة: كحلي وذهبي بخط تجوال. */
final class Ui {
    static final int GOLD = 0xFFD9B46C, GOLD_L = 0xFFF3DDA6, GOLD_HI = 0xFFF6E3B0, GOLD_LO = 0xFFA9823F, INK = 0xFF0A0E16;
    static final int BG1 = 0xFF0A0E16, BG2 = 0xFF121A28, CARD = 0xFF151C2A, CARD2 = 0xFF1A2333, WARM = 0xFF1C1911, GREENCARD = 0xFF121A16;
    static final int TXT = 0xFFF4EFE4, SUB = 0xFF97A0B0, MUTE = 0xFF5E6878, LINE = 0xFF2B3446;
    static final int GREEN = 0xFF3DD68C, RED = 0xFFFF6B6B, AMBER = 0xFFF2B544, GREENLINE = 0xFF2D5A43;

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
        t.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        return t;
    }

    /** رقم: من اليسار لليمين دايماً، باش + ما تطيرش للجهة الثانية. */
    static TextView num(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = text(c, s, sp, tf, color);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable round(Context c, int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dpi(c, strokeDp)), stroke);
        return g;
    }

    static GradientDrawable goldGrad(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{GOLD_HI, GOLD, GOLD_LO});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static LinearLayout card(Context c, int fill, int stroke) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(c, fill, stroke, 1, 20));
        int p = dpi(c, 16);
        l.setPadding(p, dpi(c, 14), p, dpi(c, 14));
        return l;
    }

    static LinearLayout card(Context c) { return card(c, CARD, 0x55D9B46C); }

    static LinearLayout.LayoutParams lp(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dpi(c, topDp);
        return p;
    }

    static TextView goldButton(Context c, String label) {
        TextView b = text(c, label, 17, bold, INK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(goldGrad(c, 18));
        b.setElevation(dp(c, 8));
        b.setMinHeight(dpi(c, 56));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static TextView ghostButton(Context c, String label, int color) {
        TextView b = text(c, label, 14.5f, bold, color);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(c, CARD2, LINE, 1, 16));
        b.setMinHeight(dpi(c, 50));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static TextView pill(Context c, String label, int color) {
        TextView t = text(c, label, 12.5f, med, color);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(c, CARD2, 0x59D9B46C, 1, 15));
        t.setPadding(dpi(c, 14), dpi(c, 7), dpi(c, 14), dpi(c, 7));
        return t;
    }

    static View gap(Context c, int dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dpi(c, dp)));
        return v;
    }

    static View line(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0x1AD9B46C);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dpi(c, 1)));
        p.topMargin = dpi(c, 10); p.bottomMargin = dpi(c, 10);
        v.setLayoutParams(p);
        return v;
    }

    /** مربع تحديد ذهبي. */
    static final class Check extends View {
        boolean on = true;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        Check(Context c) { super(c); setLayoutParams(new LinearLayout.LayoutParams(dpi(c, 26), dpi(c, 26))); }
        void set(boolean v) { on = v; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = dp(getContext(), 7), s = dp(getContext(), 2);
            RectF rc = new RectF(s, s, w - s, h - s);
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0, 0, w, h, new int[]{GOLD_HI, GOLD, GOLD_LO}, null, Shader.TileMode.CLAMP));
                cv.drawRoundRect(rc, r, r, p);
                p.setShader(null);
                p.setColor(INK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(getContext(), 2.4f));
                p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
                path.reset(); path.moveTo(w * 0.28f, h * 0.52f); path.lineTo(w * 0.45f, h * 0.68f); path.lineTo(w * 0.74f, h * 0.33f);
                cv.drawPath(path, p);
            } else {
                p.setShader(null); p.setColor(MUTE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(getContext(), 1.6f));
                cv.drawRoundRect(rc, r, r, p);
            }
        }
    }

    /** مفتاح تشغيل ذهبي. */
    static final class Toggle extends View {
        boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Toggle(Context c, boolean on) { super(c); this.on = on; setLayoutParams(new LinearLayout.LayoutParams(dpi(c, 48), dpi(c, 28))); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            if (on) p.setShader(new LinearGradient(0, 0, w, h, new int[]{GOLD_HI, GOLD, GOLD_LO}, null, Shader.TileMode.CLAMP));
            else { p.setShader(null); p.setColor(0xFF2A3344); }
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setShader(null);
            p.setColor(on ? INK : 0xFF8C95A5);
            float cx = on ? w - r : r;
            cv.drawCircle(cx, r, r - dp(getContext(), 3.5f), p);
        }
    }

    /** خلفية الشاشة: تدرّج كحلي مع وهج ذهبي خفيف. */
    static void screenBg(View v) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG2, BG1});
        v.setBackground(g);
    }

    static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    }
}
