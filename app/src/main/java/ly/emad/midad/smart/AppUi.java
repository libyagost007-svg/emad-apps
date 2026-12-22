package ly.emad.midad.smart;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** App-side look for smart's own screens (follows the app palette: dark by default, light, or auto). */
public final class AppUi {
    private AppUi() { }

    public static final class Pal {
        public boolean dark;
        public int bg, text, sub, muted, accent, g1 = 0xFF0E2EA5, g2 = 0xFF020217, s1, s2, danger, warn, ok, divider, card, field;
    }

    public static Pal pal(Context c) {
        int look = Prefs.i(c, "app_look", 0);
        boolean dark = look == 0 || look == 2 && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Pal p = new Pal();
        p.dark = dark;
        if (dark) {
            p.bg = 0xFF04060F; p.text = 0xFFF3F0EA; p.sub = 0xFFD0D3E6; p.muted = 0xFFA5AAC4; p.accent = 0xFFA0ADE6;
            p.s1 = 0xFF131316; p.s2 = 0xFF0A0A0C; p.danger = 0xFFEB5757; p.warn = 0xFFE9B949; p.ok = 0xFF3DD68C;
            p.divider = 0x12FFFFFF; p.card = 0x14FFFFFF; p.field = 0x1AFFFFFF;
        } else {
            p.bg = 0xFFF4F5FA; p.text = 0xFF14172B; p.sub = 0xFF3A3F5A; p.muted = 0xFF5F6580; p.accent = 0xFF0E2EA5;
            p.s1 = 0xFFF7F8FC; p.s2 = 0xFFFFFFFF; p.danger = 0xFFC62F2F; p.warn = 0xFFA87400; p.ok = 0xFF14864F;
            p.divider = 0x12000000; p.card = 0xFFFFFFFF; p.field = 0x0F000000;
        }
        return p;
    }

    public static int dp(Context c, float v) { return PanelUi.dp(c, v); }

    public static GradientDrawable grad(Context c, int a, int b, float rDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(dp(c, rDp));
        return g;
    }

    public static GradientDrawable cardBg(Context c, Pal p) {
        if (p.dark) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x18FFFFFF, 0x0AFFFFFF});
            g.setCornerRadius(dp(c, 24));
            g.setStroke(dp(c, 1), 0x14FFFFFF);
            return g;
        }
        GradientDrawable g = PanelUi.round(c, p.card, 24);
        g.setStroke(dp(c, 1), 0x0A000000);
        return g;
    }

    /** Sets up a full-screen page with a top bar; returns the content column inside a scroll view. */
    public static LinearLayout page(Activity a, String title) {
        Pal p = pal(a);
        Window w = a.getWindow();
        w.setStatusBarColor(p.bg);
        w.setNavigationBarColor(p.bg);
        w.setBackgroundDrawable(new ColorDrawable(p.bg));
        if (!p.dark) w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root = PanelUi.col(a);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(p.bg);
        root.addView(topBar(a, p, title, v -> a.finish()), new LinearLayout.LayoutParams(-1, dp(a, 54)));
        LinearLayout content = PanelUi.col(a);
        content.setPadding(0, dp(a, 4), 0, dp(a, 40));
        ScrollView sv = PanelUi.vscroll(a, content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        a.setContentView(root);
        return content;
    }

    public static LinearLayout topBar(Context c, Pal p, String title, View.OnClickListener back) {
        LinearLayout bar = PanelUi.row(c);
        bar.setPadding(dp(c, 10), 0, dp(c, 10), 0);
        IconView b = new IconView(c, "back", p.text, dp(c, 22));
        b.setBackground(PanelUi.round(c, p.field, 99));
        b.setContentDescription("رجوع");
        b.setOnClickListener(back);
        bar.addView(b, new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42)));
        TextView t = text(c, title, 17, p.text, true);
        t.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        bar.setTag(t);
        return bar;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false));
        v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        return v;
    }

    /** Section header: accent pill, label, fading hairline. */
    public static View section(Context c, String title) {
        Pal p = pal(c);
        LinearLayout r = PanelUi.row(c);
        r.setPadding(dp(c, 22), dp(c, 14), dp(c, 22), dp(c, 10));
        View pill = new View(c);
        pill.setBackground(grad(c, p.g1, p.g2 == 0xFF020217 ? 0xFF3550D0 : p.g2, 2));
        r.addView(pill, new LinearLayout.LayoutParams(dp(c, 3), dp(c, 14)));
        TextView t = text(c, title, 13, p.sub, true);
        t.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        r.addView(t);
        View line = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, new int[]{p.dark ? 0x1FFFFFFF : 0x1F000000, 0});
        line.setBackground(g);
        r.addView(line, new LinearLayout.LayoutParams(0, dp(c, 1), 1));
        return r;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = PanelUi.col(c);
        l.setBackground(cardBg(c, pal(c)));
        l.setPadding(0, dp(c, 4), 0, dp(c, 4));
        return l;
    }

    public static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        return lp;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(pal(c).divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(c, 1));
        lp.setMargins(dp(c, 18), 0, dp(c, 18), 0);
        v.setLayoutParams(lp);
        return v;
    }

    public static View note(Context c, String s) {
        TextView t = text(c, s, 12, pal(c).muted, false);
        t.setPadding(dp(c, 22), dp(c, 6), dp(c, 22), dp(c, 10));
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    /** Navigation row with an icon bubble. */
    public static LinearLayout navRow(Context c, String icon, String title, String sub, View.OnClickListener l) {
        Pal p = pal(c);
        LinearLayout r = PanelUi.row(c);
        r.setMinimumHeight(dp(c, 62));
        r.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        if (icon != null) {
            IconView b = new IconView(c, icon, Color.WHITE, dp(c, 21));
            b.setBackground(grad(c, p.g1, p.g2, 99));
            r.addView(b, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        }
        LinearLayout tx = PanelUi.col(c);
        tx.setPadding(dp(c, icon != null ? 14 : 2), 0, dp(c, 8), 0);
        TextView t = text(c, title, 15, p.text, false);
        tx.addView(t);
        if (sub != null) {
            TextView s = text(c, sub, 12, p.muted, false);
            s.setLineSpacing(0, 1.15f);
            tx.addView(s);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if (l != null) {
            IconView ch = new IconView(c, "chevron", p.muted, dp(c, 18));
            r.addView(ch, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
            r.setOnClickListener(l);
            PanelUi.press(r);
        }
        return r;
    }

    public interface OnToggle { void on(boolean v); }

    public static LinearLayout switchRow(Context c, String title, String sub, boolean value, OnToggle l) {
        Pal p = pal(c);
        LinearLayout r = PanelUi.row(c);
        r.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        LinearLayout tx = PanelUi.col(c);
        tx.addView(text(c, title, 15, p.text, false));
        if (sub != null) tx.addView(text(c, sub, 12, p.muted, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(c, p, value);
        r.addView(s, new LinearLayout.LayoutParams(dp(c, 52), dp(c, 32)));
        r.setOnClickListener(v -> { s.set(!s.on, true); if (l != null) l.on(s.on); });
        return r;
    }

    /** 52x32 pill switch. */
    public static final class Switch extends View {
        boolean on;
        float pos;
        final Pal p;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Switch(Context c, Pal p, boolean on) { super(c); this.p = p; this.on = on; pos = on ? 1 : 0; }

        public void set(boolean v, boolean anim) {
            on = v;
            if (!anim) { pos = v ? 1 : 0; invalidate(); return; }
            ValueAnimator va = ValueAnimator.ofFloat(pos, v ? 1 : 0);
            va.setDuration(220);
            va.setInterpolator(new android.view.animation.OvershootInterpolator(1.4f));
            va.addUpdateListener(x -> { pos = (float) x.getAnimatedValue(); invalidate(); });
            va.start();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            RectF rf = new RectF(0, 0, w, h);
            paint.setShader(null);
            paint.setColor(p.dark ? 0x1FFFFFFF : 0x1F000000);
            c.drawRoundRect(rf, r, r, paint);
            if (pos > 0) {
                paint.setShader(new android.graphics.LinearGradient(0, 0, w, h, p.g1, 0xFF2B47C9, android.graphics.Shader.TileMode.CLAMP));
                paint.setAlpha(Math.round(255 * Math.min(1, Math.max(0, pos))));
                c.drawRoundRect(rf, r, r, paint);
                paint.setShader(null);
                paint.setAlpha(255);
            }
            float tr = h / 2 - dp(getContext(), 3);
            // RTL: on = thumb to the left
            float cx = w - r - (w - 2 * r) * pos;
            paint.setColor(0x33000000);
            c.drawCircle(cx, r + dp(getContext(), 1), tr, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(cx, r, tr, paint);
        }
    }

    public static TextView primary(Context c, String s, View.OnClickListener l) {
        Pal p = pal(c);
        TextView v = text(c, s, 15, Color.WHITE, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        v.setBackground(grad(c, 0xFF2B47C9, p.g1, 22));
        if (l != null) { v.setOnClickListener(l); PanelUi.press(v); }
        return v;
    }

    public static TextView secondary(Context c, String s, View.OnClickListener l) {
        Pal p = pal(c);
        TextView v = text(c, s, 15, p.accent, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        GradientDrawable g = PanelUi.round(c, p.field, 22);
        v.setBackground(g);
        if (l != null) { v.setOnClickListener(l); PanelUi.press(v); }
        return v;
    }

    public static EditText field(Context c, String hint, String value, boolean multi) {
        Pal p = pal(c);
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(p.text);
        e.setHintTextColor(p.muted);
        e.setTextSize(15);
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        e.setBackground(PanelUi.round(c, p.field, 16));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        if (multi) { e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); }
        else e.setSingleLine(true);
        return e;
    }

    /** Dialog in app style. body may be null; content may be null. */
    public static Dialog dialog(Context c, String title, String body, View content, String yes, Runnable onYes, String no) {
        Pal p = pal(c);
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = PanelUi.col(c);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(c, 22), dp(c, 20), dp(c, 22), dp(c, 16));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{p.s1, p.s2});
        g.setCornerRadius(dp(c, 26));
        box.setBackground(g);
        if (title != null) box.addView(text(c, title, 18, p.text, true));
        if (body != null) {
            TextView b = text(c, body, 14, p.muted, false);
            b.setLineSpacing(0, 1.2f);
            b.setPadding(0, dp(c, 8), 0, 0);
            box.addView(b);
        }
        if (content != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(c, 14);
            box.addView(content, lp);
        }
        LinearLayout btns = PanelUi.row(c);
        btns.setGravity(Gravity.END);
        btns.setPadding(0, dp(c, 16), 0, 0);
        if (no != null) {
            TextView n = text(c, no, 15, p.muted, true);
            n.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
            n.setOnClickListener(v -> d.dismiss());
            btns.addView(n);
        }
        if (yes != null) {
            TextView y = primary(c, yes, v -> { d.dismiss(); if (onYes != null) onYes.run(); });
            btns.addView(y);
        }
        box.addView(btns);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(c, 32), dp(c, 420)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
        return d;
    }

    public interface OnPick { void pick(int index); }

    /** Bottom sheet with radio rows. */
    public static Dialog sheet(Context c, String title, String[] labels, String[] subs, int selected, OnPick l) {
        Pal p = pal(c);
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = PanelUi.col(c);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(c, 8), dp(c, 18), dp(c, 8), dp(c, 24));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{p.s1, p.s2});
        float r = dp(c, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        TextView t = text(c, title, 18, p.text, true);
        t.setPadding(dp(c, 16), 0, dp(c, 16), dp(c, 10));
        box.addView(t);
        LinearLayout list = PanelUi.col(c);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout row = PanelUi.row(c);
            row.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
            View dot = new View(c);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            if (i == selected) { dg.setColor(p.accent); dg.setStroke(dp(c, 5), p.dark ? 0xFF1A1E3A : 0xFFDDE2F5); }
            else dg.setStroke(dp(c, 2), p.muted);
            dot.setBackground(dg);
            row.addView(dot, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
            LinearLayout tx = PanelUi.col(c);
            tx.setPadding(dp(c, 14), 0, 0, 0);
            tx.addView(text(c, labels[i], 15, p.text, i == selected));
            if (subs != null && subs[i] != null && !subs[i].isEmpty()) tx.addView(text(c, subs[i], 12, p.muted, false));
            row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> { d.dismiss(); l.pick(idx); });
            list.addView(row);
        }
        ScrollView sv = PanelUi.vscroll(c, list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            w.getAttributes().windowAnimations = android.R.style.Animation_InputMethod;
        }
        d.show();
        return d;
    }

    /** Wraps a view with standard side margins. */
    public static FrameLayout pad(Context c, View v, float h, float vert) {
        FrameLayout f = new FrameLayout(c);
        f.setPadding(dp(c, h), dp(c, vert), dp(c, h), dp(c, vert));
        f.addView(v, new FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    public static void toast(Context c, String s) { android.widget.Toast.makeText(c.getApplicationContext(), s, android.widget.Toast.LENGTH_SHORT).show(); }
}
