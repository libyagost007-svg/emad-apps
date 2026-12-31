package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** شكل One UI كما في تطبيق رسائل سامسونق: الألوان والقياسات والعناصر المشتركة. */
final class Ui {
    private Ui() { }

    // الألوان مأخوذة من تسجيل شاشة هاتف عماد (One UI)
    static int BG, TEXT, SUB, DATE, BADGE = 0xFFE35A16, SENT = 0xFF1AAB93, SENT_TEXT = Color.WHITE, RECV, RECV_TEXT,
            PILL, PILL_TEXT, SET_BG, CARD, DIVIDER, TOGGLE_ON = 0xFF3E7BFA, TOGGLE_OFF, AVATAR, ICON, CHIP, CHIP_TEXT,
            STICKY_BG = 0xD146464A, LINK = 0xFF2F5FD0, RED = 0xFFD93025, SEL;
    static boolean dark;

    static void init(Context c) {
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (!dark) {
            BG = 0xFFFCFBFE; TEXT = 0xFF000000; SUB = 0xFF77767A; DATE = 0xFF8A898C; RECV = 0xFFF3F3F3; RECV_TEXT = 0xFF000000;
            PILL = 0xFFDEDEDE; PILL_TEXT = 0xFF222222; SET_BG = 0xFFF2F1F4; CARD = 0xFFFCFBFE; DIVIDER = 0xFFEFEEF1;
            TOGGLE_OFF = 0xFFCFCED3; AVATAR = 0xFFDDDCDF; ICON = 0xFF111111; CHIP = 0xFFF0EFF2; CHIP_TEXT = 0xFF333333; SEL = 0xFFE9E8EC;
            LINK = 0xFF2F5FD0;
        } else {
            BG = 0xFF010101; TEXT = 0xFFFAFAFA; SUB = 0xFF9C9BA0; DATE = 0xFF8E8D92; RECV = 0xFF262628; RECV_TEXT = 0xFFF2F2F2;
            PILL = 0xFF3A3A3C; PILL_TEXT = 0xFFEDEDED; SET_BG = 0xFF010101; CARD = 0xFF171717; DIVIDER = 0xFF2A2A2C;
            TOGGLE_OFF = 0xFF55545A; AVATAR = 0xFF4A4A4E; ICON = 0xFFF0F0F0; CHIP = 0xFF2A2A2C; CHIP_TEXT = 0xFFE6E6E6; SEL = 0xFF222224;
            LINK = 0xFF8AB4F8;
        }
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** الخط: خط النظام نفسه، وهو على جوال سامسونق خط One UI الأصلي. */
    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(true);
        return t;
    }

    static TextView oneLine(TextView t) { t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); return t; }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    static void ripple(View v, boolean bounded) {
        int rc = dark ? 0x33FFFFFF : 0x1F000000;
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rc), v.getBackground(), bounded ? new android.graphics.drawable.ColorDrawable(Color.WHITE) : null));
        v.setClickable(true);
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

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lpw(float weight) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight); }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** زر أيقونة دائري بحجم لمس 44dp. */
    static Icons iconButton(Context c, int icon, String desc, View.OnClickListener l) {
        Icons v = new Icons(c, icon, ICON);
        v.setContentDescription(desc);
        v.setPadding(dp(c, 11), dp(c, 11), dp(c, 11), dp(c, 11));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        v.setBackground(null);
        ripple(v, false);
        v.setOnClickListener(l);
        return v;
    }

    /** نافذة الإعدادات والحالة: خلفية الشريط مثل سامسونق. */
    static void window(Activity a, int bg) {
        Window w = a.getWindow();
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        View d = w.getDecorView();
        int flags = d.getSystemUiVisibility();
        if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        d.setSystemUiVisibility(flags);
        d.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        w.getDecorView().setBackgroundColor(bg);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    /** قائمة منبثقة بشكل One UI (بطاقة بيضاء مدورة). */
    static void popup(View anchor, String[] items, java.util.function.IntConsumer onPick) {
        Context c = anchor.getContext();
        LinearLayout box = col(c);
        box.setBackground(round(dark ? 0xFF252527 : 0xFFFFFFFF, dp(c, 22)));
        box.setElevation(dp(c, 8));
        box.setPadding(0, dp(c, 8), 0, dp(c, 8));
        ScrollView sc = new ScrollView(c);
        sc.setBackground(round(dark ? 0xFF252527 : 0xFFFFFFFF, dp(c, 22)));
        sc.setElevation(dp(c, 8));
        sc.setClipToOutline(true);
        box.setBackground(null);
        sc.addView(box);
        int maxH = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.8f);
        PopupWindow p = new PopupWindow(sc, dp(c, 250), WRAP, true);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView t = text(c, items[i], 15.5f, TEXT, false);
            t.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 12));
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setMinHeight(dp(c, 46));
            ripple(t, true);
            t.setOnClickListener(v -> { p.dismiss(); onPick.accept(idx); });
            box.addView(t, lp(MATCH, WRAP));
        }
        p.setElevation(dp(c, 8));
        p.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        p.setOutsideTouchable(true);
        box.measure(View.MeasureSpec.makeMeasureSpec(dp(c, 250), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        p.setHeight(Math.min(maxH, box.getMeasuredHeight()));
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        int screenH = c.getResources().getDisplayMetrics().heightPixels;
        int h = Math.min(maxH, box.getMeasuredHeight());
        int y = Math.max(dp(c, 24), Math.min(loc[1], screenH - h - dp(c, 24)));
        boolean leftSide = loc[0] < c.getResources().getDisplayMetrics().widthPixels / 2;
        p.showAtLocation(anchor, Gravity.TOP | (leftSide ? Gravity.LEFT : Gravity.RIGHT), dp(c, 12), y);
    }

    /** حوار بشكل One UI: عنوان، محتوى، وأزرار نصية. */
    static AlertDialog dialog(Context c, String title, View content, String ok, Runnable onOk, String cancel) {
        LinearLayout box = col(c);
        box.setPadding(dp(c, 24), dp(c, 22), dp(c, 24), dp(c, 8));
        if (title != null) {
            TextView t = text(c, title, 18, TEXT, true);
            t.setPadding(0, 0, 0, dp(c, 14));
            box.addView(t);
        }
        if (content != null) box.addView(content, lp(MATCH, WRAP));
        LinearLayout btns = row(c);
        btns.setPadding(0, dp(c, 10), 0, 0);
        AlertDialog d = new AlertDialog.Builder(c).setView(box).create();
        if (cancel != null) {
            TextView b = text(c, cancel, 15.5f, TEXT, true);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(dp(c, 46));
            ripple(b, true);
            b.setOnClickListener(v -> d.dismiss());
            btns.addView(b, lpw(1));
        }
        if (ok != null) {
            TextView b = text(c, ok, 15.5f, TEXT, true);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(dp(c, 46));
            ripple(b, true);
            b.setOnClickListener(v -> { d.dismiss(); if (onOk != null) onOk.run(); });
            btns.addView(b, lpw(1));
        }
        box.addView(btns, lp(MATCH, WRAP));
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(round(dark ? 0xFF252527 : 0xFFFFFFFF, dp(c, 26)));
            d.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }
        d.show();
        return d;
    }

    static void choose(Context c, String title, String[] items, java.util.function.IntConsumer onPick) {
        LinearLayout list = col(c);
        AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView t = text(c, items[i], 16, TEXT, false);
            t.setPadding(0, dp(c, 13), 0, dp(c, 13));
            ripple(t, true);
            t.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); onPick.accept(idx); });
            list.addView(t, lp(MATCH, WRAP));
        }
        ScrollView sv = new ScrollView(c);
        sv.addView(list);
        holder[0] = dialog(c, title, sv, null, null, "إلغاء");
    }

    // ---------------- شاشات الضبط بشكل One UI ----------------

    /** عنوان كبير في الوسط مثل «ضبط الرسائل». */
    static View bigTitle(Context c, String s) {
        TextView t = text(c, s, 29, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 20), dp(c, 70), dp(c, 20), dp(c, 34));
        return t;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(round(CARD, dp(c, 22)));
        l.setPadding(0, dp(c, 4), 0, dp(c, 4));
        LinearLayout.LayoutParams p = lp(MATCH, WRAP);
        p.setMargins(dp(c, 10), 0, dp(c, 10), dp(c, 12));
        l.setLayoutParams(p);
        return l;
    }

    static TextView section(Context c, String s) {
        TextView t = text(c, s, 13, SUB, false);
        t.setPadding(dp(c, 28), dp(c, 6), dp(c, 28), dp(c, 8));
        return t;
    }

    static View item(Context c, String title, String sub, View.OnClickListener l) {
        LinearLayout r = col(c);
        r.setPadding(dp(c, 22), dp(c, 14), dp(c, 22), dp(c, 14));
        r.setMinimumHeight(dp(c, 54));
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(start(text(c, title, 16.5f, TEXT, false)));
        if (sub != null && !sub.isEmpty()) r.addView(start(text(c, sub, 12.5f, SUB, false)));
        if (l != null) { ripple(r, true); r.setOnClickListener(l); }
        return r;
    }

    /** النص يبدأ من يمين السطر حتى لو كان إنجليزي (اسم الخط مثلاً). */
    static TextView start(TextView t) {
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    /** صف بقيمة زرقاء تحت العنوان، زي «الافتراضي (إخفاء عند القفل)» في ضبط سامسونق. */
    static View value(Context c, String title, String value, View.OnClickListener l) {
        LinearLayout r = col(c);
        r.setPadding(dp(c, 22), dp(c, 14), dp(c, 22), dp(c, 14));
        r.setMinimumHeight(dp(c, 54));
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(start(text(c, title, 16.5f, TEXT, false)));
        if (value != null && !value.isEmpty()) r.addView(start(text(c, value, 13.5f, dark ? 0xFF7DA6FF : TOGGLE_ON, false)));
        if (l != null) { ripple(r, true); r.setOnClickListener(l); }
        return r;
    }

    /** نفس الصف وفي طرفه أيقونة (أيقونة الخط مثلاً). */
    static View valueWithIcon(Context c, String title, String value, android.graphics.drawable.Drawable icon, String iconDesc, View.OnClickListener l) {
        LinearLayout r = row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(value(c, title, value, null), lpw(1));
        View ic = new View(c);
        ic.setBackground(icon);
        ic.setContentDescription(iconDesc);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 30), dp(c, 32));
        p.setMarginEnd(dp(c, 22));
        r.addView(ic, p);
        if (l != null) { ripple(r, true); r.setOnClickListener(l); }
        return r;
    }

    /** مفتاح One UI: مسار أزرق ودائرة بيضاء، وفي الواجهة العربية «مفعّل» = الدائرة على اليسار. */
    static final class Toggle extends View {
        boolean on; private float pos; private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Toggle(Context c, boolean on) { super(c); this.on = on; pos = on ? 1 : 0; setContentDescription(on ? "مفعّل" : "متوقف"); }
        void set(boolean v) {
            on = v;
            setContentDescription(v ? "مفعّل" : "متوقف");
            android.animation.ValueAnimator an = android.animation.ValueAnimator.ofFloat(pos, v ? 1 : 0).setDuration(160);
            an.addUpdateListener(x -> { pos = (float) x.getAnimatedValue(); invalidate(); });
            an.start();
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), th = dp(getContext(), 22), tw = dp(getContext(), 40);
            float l = (w - tw) / 2, t = (h - th) / 2;
            int onC = TOGGLE_ON, offC = dark ? 0xFF3A3A3C : 0xFFFFFFFF;
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(android.graphics.Color.rgb(
                    (int) (Color.red(offC) + (Color.red(onC) - Color.red(offC)) * pos),
                    (int) (Color.green(offC) + (Color.green(onC) - Color.green(offC)) * pos),
                    (int) (Color.blue(offC) + (Color.blue(onC) - Color.blue(offC)) * pos)));
            c.drawRoundRect(l, t, l + tw, t + th, th / 2, th / 2, p);
            if (pos < 1) {
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(getContext(), 1.6f));
                p.setColor(dark ? 0xFF8E8D92 : 0xFF8E8D92);
                p.setAlpha((int) (255 * (1 - pos)));
                c.drawRoundRect(l, t, l + tw, t + th, th / 2, th / 2, p);
                p.setAlpha(255);
            }
            // متوقف: الدائرة يمين، مفعّل: الدائرة يسار (اتجاه عربي)
            float r = th / 2 - dp(getContext(), 4);
            float cxOff = l + tw - th / 2, cxOn = l + th / 2;
            float cx = cxOff + (cxOn - cxOff) * pos;
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(pos > 0.5f ? 0xFFFFFFFF : (dark ? 0xFFBDBCC2 : 0xFF8E8D92));
            c.drawCircle(cx, t + th / 2, r, p);
        }
    }

    /** صف بمفتاح تشغيل مثل «فئات المحادثة». مع onOpen يظهر خط فاصل قبل المفتاح والنص يفتح شاشة. */
    static View toggle(Context c, String title, String sub, boolean on, java.util.function.Consumer<Boolean> changed) {
        return toggle(c, title, sub, on, changed, null);
    }

    static View toggle(Context c, String title, String sub, boolean on, java.util.function.Consumer<Boolean> changed, View.OnClickListener onOpen) {
        LinearLayout r = row(c);
        r.setPadding(dp(c, 22), dp(c, 12), dp(c, 14), dp(c, 12));
        r.setMinimumHeight(dp(c, 58));
        LinearLayout tx = col(c);
        tx.addView(text(c, title, 16.5f, TEXT, false));
        if (sub != null) tx.addView(text(c, sub, 12.5f, SUB, false));
        r.addView(tx, lpw(1));
        Toggle t = new Toggle(c, on);
        if (onOpen != null) {
            View bar = new View(c);
            bar.setBackgroundColor(DIVIDER == 0 ? 0xFFDDDDDD : (dark ? 0xFF3A3A3C : 0xFFD9D8DD));
            LinearLayout.LayoutParams bp = lp(dp(c, 1), dp(c, 26));
            bp.setMarginStart(dp(c, 10));
            r.addView(bar, bp);
            tx.setOnClickListener(onOpen);
            t.setOnClickListener(v -> { t.set(!t.on); changed.accept(t.on); });
            r.addView(t, lp(dp(c, 62), dp(c, 44)));
        } else {
            r.addView(t, lp(dp(c, 62), dp(c, 44)));
            ripple(r, true);
            r.setOnClickListener(v -> { t.set(!t.on); changed.accept(t.on); });
        }
        return r;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams p = lp(MATCH, 1);
        p.setMargins(dp(c, 22), 0, dp(c, 22), 0);
        v.setLayoutParams(p);
        return v;
    }

    /** شاشة ضبط كاملة: شريط رجوع + عنوان كبير + محتوى قابل للتمرير. */
    static LinearLayout settingsScreen(Activity a, String title) {
        init(a);
        window(a, SET_BG);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(SET_BG);
        ScrollView sv = new ScrollView(a);
        LinearLayout body = col(a);
        body.setPadding(0, 0, 0, dp(a, 30));
        body.addView(bigTitle(a, title));
        sv.addView(body);
        root.addView(sv);
        LinearLayout bar = row(a);
        bar.setPadding(dp(a, 6), dp(a, 4), dp(a, 6), dp(a, 4));
        bar.addView(iconButton(a, Icons.BACK, "رجوع", v -> a.finish()));
        TextView small = text(a, title, 20, TEXT, true);
        small.setAlpha(0f);
        bar.addView(small, lpw(1));
        root.addView(bar, new FrameLayout.LayoutParams(MATCH, WRAP));
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            float k = Math.max(0f, Math.min(1f, (y - dp(a, 60)) / (float) dp(a, 50)));
            small.setAlpha(k);
            bar.setBackgroundColor(k > 0.05f ? SET_BG : 0);
        });
        root.setFitsSystemWindows(true);
        a.setContentView(root);
        return body;
    }

    /**
     * يضيف صفوف قائمة طويلة: أول شاشة فوراً، والباقي على دفعات قصيرة بين إطار وآخر، فالصفحة تفتح وتتحرك من أول لحظة.
     * alive: ينتهي لو الشاشة انقفلت أو انرسمت من جديد. atOnce: كلها دفعة واحدة (تحديث صفحة مفتوحة، حتى لا يتحرك مكان التمرير).
     */
    static void rows(LinearLayout box, int n, boolean atOnce, java.util.function.BooleanSupplier alive, java.util.function.IntFunction<View> make) {
        int first = atOnce ? n : Math.min(n, 14);
        for (int i = 0; i < first; i++) box.addView(make.apply(i));
        if (first == n) return;
        box.postOnAnimation(new Runnable() {
            int i = first;
            @Override public void run() {
                if (!alive.getAsBoolean()) return;
                long t = System.nanoTime();
                do box.addView(make.apply(i++)); while (i < n && System.nanoTime() - t < 6_000_000L);
                if (i < n) box.postOnAnimation(this);
            }
        });
    }

    static String money(double v) {
        if (Double.isNaN(v)) return "—";
        return String.format(java.util.Locale.US, "%,.3f", v);
    }

    static final int[] AVATAR_COLORS = {0xFFF68EB8, 0xFF7CC4F2, 0xFF7FD3B6, 0xFFF7A27A, 0xFFB79CF2, 0xFF8FD27E, 0xFFF2C36B};

    static int avatarColor(String key) {
        return AVATAR_COLORS[Math.abs((key == null ? "" : key).hashCode()) % AVATAR_COLORS.length];
    }
}
