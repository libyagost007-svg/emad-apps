package ly.emad.midad.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.AppIcons;

/** Home tab: header, the setup card «لنبدأ — خطوتان فقط» (while needed) and the theme gallery from theme.ThemeUi.homeView(). */
final class HomeTab extends FrameLayout implements MainActivity.TabView {
    final MainActivity a;
    View gallery;
    ScrollView ownScroll;
    final LinearLayout column, setup;
    final View status;
    Step step1, step2;
    boolean setupShown = true;

    int galleryY;
    boolean inGallery;

    HomeTab(MainActivity a) {
        super(a);
        this.a = a;
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        setBackgroundColor(Ui.BG);
        column = Ui.vbox(a);
        status = new View(a);
        column.addView(status, Ui.lp(Ui.MATCH, 0));
        column.addView(header(), Ui.lp(Ui.MATCH, Ui.WRAP));
        setup = Ui.vbox(a);
        buildSetup();
        column.addView(setup, Ui.lp(Ui.MATCH, Ui.WRAP));
        // Preferred: the header and setup card scroll inside the gallery, above its search field (theme.ThemeUi.setHomeHeader).
        try {
            ly.emad.midad.theme.ThemeUi.setHomeHeader(column);
            ly.emad.midad.theme.ThemeUi.setHomeScrollListener(y -> { galleryY = y; a.onTabScrolled(y > Ui.dp(a, 12)); });
            gallery = ly.emad.midad.theme.ThemeUi.homeView(a);
            inGallery = column.getParent() != null;
        } catch (Throwable e) {
            gallery = null;
        } finally {
            try { ly.emad.midad.theme.ThemeUi.setHomeHeader(null); } catch (Throwable ignored) { }
        }
        if (inGallery) {
            if (gallery.getParent() != null) ((ViewGroup) gallery.getParent()).removeView(gallery);
            addView(gallery, new LayoutParams(Ui.MATCH, Ui.MATCH));
            // the gallery pads for the status bar itself
            setOnApplyWindowInsetsListener((v, ins) -> ins);
        } else {
            if (column.getParent() instanceof ViewGroup) ((ViewGroup) column.getParent()).removeView(column);
            if (gallery == null) gallery = new View(a);
            if (gallery.getParent() != null) ((ViewGroup) gallery.getParent()).removeView(gallery);
            boolean scrolls = gallery instanceof ScrollView || gallery instanceof AbsListView || gallery.isScrollContainer();
            if (scrolls) {
                column.addView(gallery, Ui.lp(Ui.MATCH, 0, 1));
                addView(column, new LayoutParams(Ui.MATCH, Ui.MATCH));
                gallery.setOnScrollChangeListener((v, x, y, ox, oy) -> a.onTabScrolled(y > Ui.dp(a, 12)));
            } else {
                column.addView(gallery, Ui.lp(Ui.MATCH, Ui.WRAP));
                ownScroll = new ScrollView(a);
                ownScroll.setClipToPadding(false);
                ownScroll.addView(column);
                addView(ownScroll, new LayoutParams(Ui.MATCH, Ui.MATCH));
                ownScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> a.onTabScrolled(y > Ui.dp(a, 12)));
            }
            setOnApplyWindowInsetsListener((v, ins) -> {
                int st = ins.getInsets(WindowInsets.Type.statusBars()).top;
                int nb = ins.getInsets(WindowInsets.Type.navigationBars()).bottom;
                LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) status.getLayoutParams();
                if (l.height != st) { l.height = st; status.setLayoutParams(l); }
                int bottom = nb + Ui.dp(a, 32 + 58 + 24);
                if (ownScroll != null) ownScroll.setPadding(0, 0, 0, bottom);
                else {
                    gallery.setPadding(gallery.getPaddingLeft(), gallery.getPaddingTop(), gallery.getPaddingRight(), bottom);
                    if (gallery instanceof ViewGroup) ((ViewGroup) gallery).setClipToPadding(false);
                }
                return ins;
            });
        }
        refreshSetup();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestApplyInsets();
    }

    View header() {
        LinearLayout h = Ui.hbox(a);
        h.setPaddingRelative(Ui.dp(a, 20), Ui.dp(a, 14), Ui.dp(a, 20), Ui.dp(a, 6));
        Ui.Bubble logo = new Ui.Bubble(a, "keyboard").iconSize(22);
        LinearLayout.LayoutParams ll = Ui.lp(Ui.dp(a, 44), Ui.dp(a, 44));
        ll.setMarginEnd(Ui.dp(a, 12));
        h.addView(logo, ll);
        LinearLayout tx = Ui.vbox(a);
        TextView t = Ui.text(a, "مِداد", 24, 700, Ui.TEXT);
        tx.addView(t);
        tx.addView(Ui.text(a, "كيبوردك العربي بثيمات تختارها", 13, 400, Ui.MUTED));
        h.addView(tx, Ui.lp(0, Ui.WRAP, 1));
        View settings = Nav.roundIcon(a, "settings", "الإعدادات", false, () -> a.selectTab(1));
        h.addView(settings, Ui.lp(Ui.dp(a, 42), Ui.dp(a, 42)));
        return h;
    }

    // ---------------- setup card ----------------
    void buildSetup() {
        setup.addView(Ui.sectionHeader(a, "لنبدأ — خطوتان فقط"));
        LinearLayout card = Ui.vbox(a);
        Ui.card(card, null);
        step1 = new Step(a, "1", "فعّل مِداد", "من إعدادات لوحات المفاتيح في الهاتف", "تفعيل",
                () -> { try { a.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); } catch (Exception e) { Sheets.toast(a, "تعذّر فتح الإعدادات"); } });
        step2 = new Step(a, "2", "اختره كلوحة المفاتيح الافتراضية", "من نافذة اختيار لوحة المفاتيح", "اختيار",
                () -> { InputMethodManager im = a.getSystemService(InputMethodManager.class); if (im != null) im.showInputMethodPicker(); });
        card.addView(step1, Ui.lp(Ui.MATCH, Ui.WRAP));
        card.addView(Ui.divider(a));
        card.addView(step2, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout.LayoutParams cl = Ui.lp(Ui.MATCH, Ui.WRAP);
        cl.setMargins(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 10));
        setup.addView(card, cl);
    }

    static boolean enabled(Context c) {
        InputMethodManager im = c.getSystemService(InputMethodManager.class);
        if (im == null) return false;
        for (InputMethodInfo i : im.getEnabledInputMethodList()) if (i.getPackageName().equals(c.getPackageName())) return true;
        return false;
    }

    static boolean selected(Context c) {
        String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return id != null && id.startsWith(c.getPackageName() + "/");
    }

    void refreshSetup() {
        boolean en = enabled(a), sel = en && selected(a);
        step1.state(en ? Step.DONE : Step.CURRENT);
        step2.state(sel ? Step.DONE : en ? Step.CURRENT : Step.PENDING);
        boolean need = !(en && sel);
        if (need == setupShown) return;
        setupShown = need;
        if (need) {
            setup.setVisibility(View.VISIBLE);
            setup.setAlpha(0f);
            setup.animate().alpha(1f).setDuration(240).start();
            setup.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
            setup.requestLayout();
        } else {
            int h = setup.getHeight();
            if (h == 0) { setup.setVisibility(View.GONE); return; }
            ValueAnimator an = ValueAnimator.ofInt(h, 0);
            an.setDuration(320);
            an.setInterpolator(Ui.EASE);
            an.addUpdateListener(x -> { setup.getLayoutParams().height = (int) x.getAnimatedValue(); setup.requestLayout(); });
            an.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator x) { setup.setVisibility(View.GONE); }
            });
            setup.animate().alpha(0f).setDuration(200).start();
            an.start();
        }
    }

    @Override public boolean scrolled() {
        if (inGallery) return galleryY > Ui.dp(a, 12);
        return ownScroll != null ? ownScroll.getScrollY() > Ui.dp(a, 12) : gallery.getScrollY() > Ui.dp(a, 12);
    }

    @Override public void scrollTop() {
        if (inGallery) { try { ly.emad.midad.theme.ThemeUi.scrollHomeTop(gallery); } catch (Throwable ignored) { } return; }
        if (ownScroll != null) ownScroll.smoothScrollTo(0, 0);
        else if (gallery instanceof ScrollView) ((ScrollView) gallery).smoothScrollTo(0, 0);
        else if (gallery instanceof AbsListView) ((AbsListView) gallery).smoothScrollToPosition(0);
    }

    /** One setup step: 40 dp state bubble, title + subtitle, small action button. */
    static final class Step extends LinearLayout {
        static final int DONE = 0, CURRENT = 1, PENDING = 2;
        final StepBubble bubble;
        final TextView title, sub, btn;
        int state = -1;

        Step(Context c, String num, String t, String s, String action, Runnable onClick) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPaddingRelative(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14));
            bubble = new StepBubble(c, num);
            LayoutParams bl = new LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40));
            bl.setMarginEnd(Ui.dp(c, 14));
            addView(bubble, bl);
            LinearLayout tx = Ui.vbox(c);
            title = Ui.text(c, t, 15, 600, Ui.TEXT);
            sub = Ui.text(c, s, 12, 400, Ui.MUTED);
            tx.addView(title);
            tx.addView(sub);
            addView(tx, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            btn = Ui.primary(c, action, v -> onClick.run());
            btn.setTextSize(14);
            btn.setPadding(Ui.dp(c, 18), Ui.dp(c, 8), Ui.dp(c, 18), Ui.dp(c, 8));
            LayoutParams l = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            l.setMarginStart(Ui.dp(c, 10));
            addView(btn, l);
        }

        void state(int s) {
            if (s == state) return;
            state = s;
            bubble.setState(s);
            title.setTextColor(s == PENDING ? Ui.MUTED : Ui.TEXT);
            btn.setEnabled(s == CURRENT);
            btn.animate().alpha(s == CURRENT ? 1f : s == DONE ? 0f : 0.4f).setDuration(200).start();
            btn.setVisibility(s == DONE ? View.INVISIBLE : View.VISIBLE);
        }
    }

    static final class StepBubble extends View {
        final String num;
        int state = Step.PENDING;
        float prog = 1f;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);

        StepBubble(Context c, String num) {
            super(c);
            this.num = num;
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(Ui.dpf(c, 16));
            tp.setTypeface(Ui.font(c, 600));
        }

        void setState(int s) {
            state = s;
            prog = 0f;
            ValueAnimator an = ValueAnimator.ofFloat(0f, 1f);
            Ui.Spring sp = new Ui.Spring(0.55, 500);
            an.setDuration(sp.duration());
            an.setInterpolator(sp);
            an.addUpdateListener(x -> { prog = (float) x.getAnimatedValue(); invalidate(); });
            an.start();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f * (0.85f + 0.15f * prog);
            if (state == Step.DONE) {
                p.setShader(null);
                p.setColor(Ui.SUCCESS);
                c.drawCircle(w / 2, h / 2, r, p);
                AppIcons.draw(c, "check", w / 2, h / 2, Ui.dpf(getContext(), 20), Color.WHITE);
            } else if (state == Step.CURRENT) {
                p.setShader(new LinearGradient(0, 0, w, h, Ui.G1, Ui.G2, Shader.TileMode.CLAMP));
                c.drawCircle(w / 2, h / 2, r, p);
                tp.setColor(Color.WHITE);
                c.drawText(num, w / 2, h / 2 - (tp.descent() + tp.ascent()) / 2, tp);
            } else {
                p.setShader(null);
                p.setColor(Ui.ink(0.08f));
                c.drawCircle(w / 2, h / 2, r, p);
                tp.setColor(Ui.MUTED);
                c.drawText(num, w / 2, h / 2 - (tp.descent() + tp.ascent()) / 2, tp);
            }
        }
    }
}
