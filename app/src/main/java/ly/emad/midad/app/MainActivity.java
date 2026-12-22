package ly.emad.midad.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** The companion app: 4 tabs (الرئيسية، الإعدادات، الطلبات، المطور) under a floating bottom bar; settings pages slide over.
 *  Extras: "page" = open that settings page, "tab" = 0..3, "open" ∈ {requests, stickers, vault, ai}. Owner: app. */
public class MainActivity extends BaseActivity {
    FrameLayout tabs;
    final View[] tabViews = new View[4];
    BottomNav bar;
    int current = -1, navBottom;
    HomeTab home;
    TryKeyboard tryKb;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        tabs = new FrameLayout(this);
        root.addView(tabs, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        bar = new BottomNav(this);
        bar.listener = this::showTab;
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(navWidth(), Ui.dp(this, 58), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(bar, bl);
        addPageLayer();
        tryKb = new TryKeyboard(this);
        root.addView(tryKb, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            navBottom = ins.getInsets(WindowInsets.Type.navigationBars()).bottom;
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) bar.getLayoutParams();
            int want = navBottom + Ui.dp(this, 32);
            if (l.bottomMargin != want) { l.bottomMargin = want; bar.setLayoutParams(l); }
            return ins;
        });
        nav.onDepth = d -> {
            boolean show = d == 0;
            if (tryKb != null) tryKb.refresh(!show);
            if (show && tabViews[1] instanceof SettingsTab) ((SettingsTab) tabViews[1]).refreshProfile();
            bar.animate().alpha(show ? 1f : 0f).translationY(show ? 0 : Ui.dp(this, 24)).setDuration(220).setInterpolator(Ui.EASE)
                    .withStartAction(() -> { if (show) bar.setVisibility(View.VISIBLE); })
                    .withEndAction(() -> { if (!show) bar.setVisibility(View.GONE); }).start();
        };
        int tab = b != null ? b.getInt("tab", 0) : getIntent().getIntExtra("tab", 0);
        if ("requests".equals(getIntent().getStringExtra("open"))) tab = 2;
        bar.select(tab, false, false);
        showTab(tab);
        handleOpen(getIntent());
        if (b == null) {
            if (Prefs.b(this, "splash_intro", true)) Splash.show(this, root);
            if (Build.VERSION.SDK_INT >= 33 && !Prefs.b(this, "notif_asked", false)
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                Prefs.put(this, "notif_asked", true);
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 30);
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", Math.max(0, current));
    }

    int navWidth() {
        int screen = getResources().getDisplayMetrics().widthPixels;
        return Math.min(screen - Ui.dp(this, 24), Ui.dp(this, 325));
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i.hasExtra("tab")) {
            int t = i.getIntExtra("tab", 0);
            selectTab(t);
            if (t >= 0 && t < tabViews.length && tabViews[t] instanceof TabView) ((TabView) tabViews[t]).scrollTop();
        }
        if ("requests".equals(i.getStringExtra("open"))) selectTab(2);
        handleOpen(i);
    }

    void handleOpen(Intent i) {
        String page = i.getStringExtra("page");
        String open = i.getStringExtra("open");
        if (page == null && open != null) {
            if ("stickers".equals(open)) page = "my_stickers";
            else if ("vault".equals(open)) page = "passwords";
            else if ("ai".equals(open)) page = "ai";
        }
        if (page != null && !"requests".equals(page)) {
            if (current != 1) selectTab(1);
            nav.push(page);
        }
        i.removeExtra("page");
        i.removeExtra("open");
    }

    /** Selects a tab as if the user tapped it. */
    public void selectTab(int i) {
        nav.popAll();
        bar.select(i, true, true);
    }

    void showTab(int i) {
        if (i == current) {
            View v = tabViews[i];
            if (v instanceof TabView) ((TabView) v).scrollTop();
            return;
        }
        if (tabViews[i] == null) {
            tabViews[i] = create(i);
            tabs.addView(tabViews[i], new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        }
        View in = tabViews[i];
        View out = current >= 0 ? tabViews[current] : null;
        in.setVisibility(View.VISIBLE);
        in.setAlpha(0f);
        in.setTranslationY(Ui.dpf(this, 8));
        in.animate().alpha(1f).translationY(0).setDuration(220).setInterpolator(Ui.EASE).start();
        if (out != null) out.animate().alpha(0f).setDuration(140).withEndAction(() -> out.setVisibility(View.GONE)).start();
        current = i;
        bar.setCollapsed(in instanceof TabView && ((TabView) in).scrolled());
    }

    View create(int i) {
        switch (i) {
            case 0: home = new HomeTab(this); return home;
            case 1: return new SettingsTab(this);
            case 2: return new RequestsTab(this);
            default: return new DeveloperTab(this);
        }
    }

    /** Bottom space so content clears the floating bar. */
    int navSpace() { return navBottom + Ui.dp(this, 32 + 58 + 18); }

    void onTabScrolled(boolean scrolled) { bar.setCollapsed(scrolled); }

    @Override protected void onResume() {
        super.onResume();
        if (home != null) home.refreshSetup();
        if (tryKb != null) tryKb.refresh(nav.depth() > 0);
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f && home != null) home.refreshSetup();
        if (f && tryKb != null) tryKb.refresh(nav.depth() > 0);
    }

    @Override public void onBackPressed() {
        if (nav.pop()) return;
        if (current != 0) { selectTab(0); return; }
        super.onBackPressed();
    }

    interface TabView { boolean scrolled(); void scrollTop(); }

    /** Scrolls so the focused field sits above the keyboard (the window does not resize itself edge-to-edge). */
    static void keepFocusVisible(android.widget.ScrollView scroll) {
        scroll.post(() -> {
            View f = scroll.findFocus();
            if (f == null) return;
            android.graphics.Rect r = new android.graphics.Rect();
            f.getDrawingRect(r);
            scroll.offsetDescendantRectToMyCoords(f, r);
            int visBottom = scroll.getScrollY() + scroll.getHeight() - scroll.getPaddingBottom();
            int visTop = scroll.getScrollY() + scroll.getPaddingTop();
            if (r.bottom > visBottom) scroll.smoothScrollBy(0, r.bottom - visBottom + Ui.dp(scroll.getContext(), 16));
            else if (r.top < visTop) scroll.smoothScrollBy(0, r.top - visTop - Ui.dp(scroll.getContext(), 16));
        });
    }

    /** Common base for tab screens: a top bar (title only) and a scrolling body that reports scroll to the bottom bar. */
    static class Tab extends FrameLayout implements TabView {
        final MainActivity a;
        final android.widget.ScrollView scroll;
        final LinearLayout body;
        LinearLayout top;

        Tab(MainActivity a, String title) {
            super(a);
            this.a = a;
            setLayoutDirection(LAYOUT_DIRECTION_RTL);
            setBackgroundColor(Ui.BG);
            scroll = new android.widget.ScrollView(a);
            scroll.setClipToPadding(false);
            scroll.setFillViewport(true);
            body = Ui.vbox(a);
            scroll.addView(body);
            addView(scroll, new LayoutParams(Ui.MATCH, Ui.MATCH));
            if (title != null) {
                top = Nav.topBar(a, title, null, null);
                addView(top, new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));
            }
            setOnApplyWindowInsetsListener((v, ins) -> {
                int st = ins.getInsets(WindowInsets.Type.statusBars()).top;
                int nb = ins.getInsets(WindowInsets.Type.navigationBars()).bottom;
                int ime = ins.getInsets(WindowInsets.Type.ime()).bottom;
                scroll.setPadding(0, st + (title != null ? Ui.dp(a, 54) + Ui.dp(a, 6) : Ui.dp(a, 8)), 0,
                        Math.max(nb + Ui.dp(a, 32 + 58 + 24), ime + Ui.dp(a, 16)));
                if (ime > 0) keepFocusVisible(scroll);
                return ins;
            });
            scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> a.onTabScrolled(y > Ui.dp(a, 12)));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            requestApplyInsets();
        }

        @Override public boolean scrolled() { return scroll.getScrollY() > Ui.dp(a, 12); }

        @Override public void scrollTop() { scroll.smoothScrollTo(0, 0); }

        TextView label(String s) { return Ui.text(a, s, 13, 600, Ui.TEXT2); }
    }
}
