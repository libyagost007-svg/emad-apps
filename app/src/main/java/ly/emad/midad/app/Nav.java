package ly.emad.midad.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.PersistableBundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.function.Consumer;

import ly.emad.midad.core.Prefs;

/** In-window page stack (settings sub-pages slide over the tabs) and the page screen itself. Owner: app. */
public final class Nav {
    public interface Host { Nav nav(); }

    final Activity act;
    final FrameLayout container;
    final ArrayList<Screen> stack = new ArrayList<>();
    Consumer<Integer> onDepth;
    Runnable onEmpty;
    /** Index of the screen that opened the staging session («تجربة حية وحفظ»), or -1. */
    int sessionRoot = -1;

    public Nav(Activity act, FrameLayout container) {
        this.act = act;
        this.container = container;
    }

    public int depth() { return stack.size(); }

    public void push(String id) {
        Activity o = Staging.owner;
        if (o != null && o != act && (o.isFinishing() || o.isDestroyed())) Staging.end(); // a closed window's session
        boolean staged = Staging.active(act);
        if (!staged && Staging.owner == null && Staging.isPage(id)) {
            Staging.begin(act);
            sessionRoot = stack.size();
            staged = true;
        }
        // a field left focused on the screen underneath keeps the phone keyboard up over the new page (and hides its test keyboard)
        View f = act.getCurrentFocus();
        if (f != null) {
            try {
                android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (im != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
            } catch (Throwable ignored) { }
            f.clearFocus();
        }
        Screen s = new Screen(act, id, this, staged);
        container.addView(s, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        float dx = Ui.dpf(act, 48) * (Ui.rtl(container) ? -1 : 1);
        s.setAlpha(0f);
        s.setTranslationX(dx);
        s.animate().alpha(1f).translationX(0).setDuration(260).setInterpolator(Ui.EASE).start();
        if (!stack.isEmpty()) {
            Screen under = stack.get(stack.size() - 1);
            under.animate().translationX(-dx * 0.25f).setDuration(260).setInterpolator(Ui.EASE).start();
        }
        stack.add(s);
        if (onDepth != null) onDepth.accept(stack.size());
    }

    public boolean pop() { return pop(false); }

    /** Pops the top page. Leaving the page that opened a staging session with unsaved edits asks «تحفظ التعديلات؟» first,
     *  unless force (tab switches from outside): then the unsaved edits are dropped. */
    public boolean pop(boolean force) {
        if (stack.isEmpty()) return false;
        if (sessionRoot == stack.size() - 1 && Staging.active(act)) {
            boolean dirty = Staging.dirty(act);
            if (dirty && !force) {
                Screen top = stack.get(stack.size() - 1);
                Profiles.askLeave(act, () -> { if (!stack.isEmpty() && stack.get(stack.size() - 1) == top) pop(true); });
                return true;
            }
            if (dirty) Sheets.toast(act, "ما انحفظتش التعديلات");
            Staging.end();
            sessionRoot = -1;
        }
        Screen s = stack.remove(stack.size() - 1);
        float dx = Ui.dpf(act, 48) * (Ui.rtl(container) ? -1 : 1);
        s.animate().alpha(0f).translationX(dx).setDuration(200).setInterpolator(Ui.EASE)
                .withEndAction(() -> container.removeView(s)).start();
        if (!stack.isEmpty()) {
            Screen under = stack.get(stack.size() - 1);
            under.animate().translationX(0).setDuration(200).setInterpolator(Ui.EASE).start();
            under.page.refresh();
        }
        if (onDepth != null) onDepth.accept(stack.size());
        if (stack.isEmpty() && onEmpty != null) container.postDelayed(onEmpty, 190);
        return true;
    }

    /** Re-builds the top page (after paste / reset). */
    void rebuildTop() {
        if (!stack.isEmpty()) stack.get(stack.size() - 1).rebuild();
    }

    /** Pops every page without asking (unsaved staged edits are dropped). */
    public void popAll() {
        while (!stack.isEmpty()) pop(true);
    }

    /** The activity is going away: an open staging session ends without saving. */
    void destroyed() {
        if (Staging.active(act)) { Staging.end(); sessionRoot = -1; }
    }

    // ---------------- top bar ----------------
    /** Top bar: 54 dp below the status bar, optional 42 dp round back button, title 17 sp / 600, optional ⋮; then an 18 dp fade. */
    static LinearLayout topBar(Activity a, String title, Runnable onBack, Runnable onMenu) { return topBar(a, title, onBack, onMenu, null); }

    /** extra: a view placed before the ⋮ button (the «حفظ» button of staged pages). */
    static LinearLayout topBar(Activity a, String title, Runnable onBack, Runnable onMenu, View extra) {
        LinearLayout box = Ui.vbox(a);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        View status = new View(a);
        status.setBackgroundColor(Ui.alpha(Ui.BG, 0.92f));
        box.addView(status, Ui.lp(Ui.MATCH, 0));
        box.setOnApplyWindowInsetsListener((v, ins) -> {
            int top = ins.getInsets(WindowInsets.Type.statusBars()).top;
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) status.getLayoutParams();
            if (l.height != top) { l.height = top; status.setLayoutParams(l); }
            return ins;
        });
        LinearLayout bar = Ui.hbox(a);
        bar.setBackgroundColor(Ui.alpha(Ui.BG, 0.92f));
        bar.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), 0);
        if (onBack != null) bar.addView(roundIcon(a, "back", "رجوع", true, onBack), Ui.lp(Ui.dp(a, 42), Ui.dp(a, 42)));
        TextView t = Ui.text(a, title, 17, 600, Ui.TEXT);
        Ui.ellipsize(t, 1);
        t.setPaddingRelative(Ui.dp(a, onBack != null ? 10 : 12), 0, Ui.dp(a, 8), 0);
        t.setTag("title");
        bar.addView(t, Ui.lp(0, Ui.WRAP, 1));
        if (extra != null) {
            LinearLayout.LayoutParams el = Ui.lp(Ui.WRAP, Ui.dp(a, 36));
            el.setMarginEnd(Ui.dp(a, onMenu != null ? 6 : 2));
            bar.addView(extra, el);
        }
        if (onMenu != null) bar.addView(roundIcon(a, "more", "خيارات الصفحة", false, onMenu), Ui.lp(Ui.dp(a, 42), Ui.dp(a, 42)));
        box.addView(bar, Ui.lp(Ui.MATCH, Ui.dp(a, 54)));
        View fade = new View(a) {
            final Paint p = new Paint();
            @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                p.setShader(new LinearGradient(0, 0, 0, h, Ui.alpha(Ui.BG, 0.92f), Ui.alpha(Ui.BG, 0f), Shader.TileMode.CLAMP));
            }
            @Override protected void onDraw(Canvas c) { c.drawRect(0, 0, getWidth(), getHeight(), p); }
        };
        box.addView(fade, Ui.lp(Ui.MATCH, Ui.dp(a, 18)));
        return box;
    }

    static View roundIcon(Activity a, String icon, String desc, boolean mirror, Runnable onClick) {
        Ui.Icon v = new Ui.Icon(a, icon, 22, Ui.TEXT, mirror);
        v.setBackground(Ui.round(Ui.ink(0.07f), Ui.dp(a, 21)));
        v.setContentDescription(desc);
        v.setOnClickListener(x -> onClick.run());
        Ui.pressScale(v, 0.92f);
        v.setClickable(true);
        return v;
    }

    // ---------------- page screen ----------------
    static final class Screen extends FrameLayout implements SharedPreferences.OnSharedPreferenceChangeListener {
        final Activity a;
        final String id;
        final Nav nav;
        /** Inside a staging session: edits wait for «حفظ». */
        final boolean staged;
        Page page;
        final ScrollView scroll;
        final LinearLayout holder;
        LinearLayout bar;
        TextView save;
        /** The live test keyboard docked at the bottom (staged pages), or null. */
        LiveKeyboard dock;
        int topInset, bottomInset, navInset;
        boolean imeShown;
        SharedPreferences listening;

        Screen(Activity a, String id, Nav nav, boolean staged) {
            super(a);
            this.a = a;
            this.id = id;
            this.nav = nav;
            this.staged = staged;
            setLayoutDirection(LAYOUT_DIRECTION_RTL);
            setBackgroundColor(Ui.BG);
            setClickable(true);
            scroll = new ScrollView(a);
            scroll.setClipToPadding(false);
            scroll.setFillViewport(true);
            holder = Ui.vbox(a);
            scroll.addView(holder);
            addView(scroll, new LayoutParams(Ui.MATCH, Ui.MATCH));
            if (staged && !Staging.NO_DOCK.contains(id)) {
                dock = new LiveKeyboard(a);
                dock.onStaged = this::updateStaged;
                addView(dock, new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
                setClipChildren(false);
                dock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) post(this::placeScroll); });
            }
            setOnApplyWindowInsetsListener((v, ins) -> {
                topInset = ins.getInsets(WindowInsets.Type.statusBars()).top;
                navInset = ins.getInsets(WindowInsets.Type.navigationBars()).bottom;
                bottomInset = ins.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
                imeShown = ins.getInsets(WindowInsets.Type.ime()).bottom > 0;
                placeScroll();
                if (imeShown) MainActivity.keepFocusVisible(scroll);
                return ins;
            });
            rebuild();
        }

        /** Scroll area ends above the docked keyboard (hidden while the phone keyboard is up for a field of the page). */
        void placeScroll() {
            boolean docked = dock != null && !imeShown;
            if (dock != null) {
                dock.setVisibility(docked ? VISIBLE : GONE);
                dock.setBottomInset(navInset);
            }
            int dh = docked ? dock.getHeight() : 0;
            LayoutParams sl = (LayoutParams) scroll.getLayoutParams();
            if (sl.bottomMargin != dh) { sl.bottomMargin = dh; scroll.setLayoutParams(sl); }
            scroll.setPadding(0, topInset + Ui.dp(a, 54) + Ui.dp(a, 6), 0, docked ? Ui.dp(a, 24) : bottomInset + Ui.dp(a, 40));
        }

        void rebuild() {
            int y = scroll.getScrollY();
            holder.removeAllViews();
            page = new Page(a, id);
            page.rebuilder = this::rebuild;
            Staging.direct(() -> { try { Pages.build(page); } catch (Throwable e) { page.note("تعذّر فتح هذه الصفحة."); } });
            holder.addView(page.content, Ui.lp(Ui.MATCH, Ui.WRAP));
            if (bar != null) removeView(bar);
            boolean menu = !page.owned.isEmpty();
            save = staged ? saveButton() : null;
            bar = topBar(a, Pages.title(id), nav::pop, menu ? () -> PageMenu.show(a, page, nav) : null, save);
            addView(bar, new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));
            updateStaged();
            requestApplyInsets();
            scroll.post(() -> scroll.scrollTo(0, y));
        }

        TextView saveButton() {
            TextView b = Ui.text(a, "حفظ", 14, 600, Ui.TEXT);
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
            b.setContentDescription("حفظ الإعدادات");
            Ui.pressScale(b, 0.95f);
            b.setOnClickListener(v -> Profiles.savePressed(a, null));
            return b;
        }

        /** «حفظ» lights up while there are unsaved edits; the docked keyboard shows how many. */
        void updateStaged() {
            if (!staged) return;
            int n = Staging.active(a) ? Staging.changes(a).size() : 0;
            if (save != null) {
                save.setBackground(n > 0 ? Ui.gradient(Ui.dp(a, 18)) : Ui.round(Ui.ink(0.07f), Ui.dp(a, 18)));
                save.setTextColor(n > 0 ? 0xFFFFFFFF : Ui.MUTED);
            }
            if (dock != null) dock.showCount(n);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            listening = Prefs.get(a);
            listening.registerOnSharedPreferenceChangeListener(this);
            requestApplyInsets();
        }

        @Override protected void onDetachedFromWindow() {
            if (listening != null) listening.unregisterOnSharedPreferenceChangeListener(this);
            listening = null;
            super.onDetachedFromWindow();
        }

        boolean pending;

        @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (pending) return;
            pending = true;
            postDelayed(() -> { pending = false; if (page != null) page.refresh(); updateStaged(); }, 60);
        }
    }

    // ---------------- page options (⋮) ----------------
    static final class PageMenu {
        static final String MARK = "midad-page-settings";

        static void show(Activity a, Page p, Nav nav) {
            String name = Pages.title(p.id);
            Sheets.Sheet s = new Sheets.Sheet(a, name);
            menuRow(a, s, "copy", "نسخ الإعدادات", "إعدادات هذه الصفحة كنص، تلصقها هنا لاحقاً أو في هاتف آخر", () -> { s.dismiss(); copy(a, p, name); });
            menuRow(a, s, "paste", "لصق الإعدادات", "تطبيق إعدادات نسختها من هذه الصفحة", () -> { s.dismiss(); paste(a, p, nav); });
            menuRow(a, s, "undo", "الرجوع للافتراضي", "كل إعدادات هذه الصفحة كما كانت أول مرة", () -> {
                s.dismiss();
                Sheets.confirm(a, "undo", "إرجاع «" + name + "» للافتراضي؟", "ترجع كل إعدادات هذه الصفحة كما كانت. انسخها أولاً إذا أردت الرجوع لها.",
                        "إرجاع", true, () -> {
                            SharedPreferences.Editor e = Prefs.get(a).edit();
                            for (String k : p.owned) { e.remove(k); e.remove(k + "_sideways"); }
                            e.apply();
                            Sheets.toast(a, "رجعت الإعدادات للافتراضي");
                            nav.rebuildTop();
                        });
            });
            s.show();
        }

        static void menuRow(Activity a, Sheets.Sheet s, String icon, String title, String sub, Runnable r) {
            LinearLayout row = Ui.hbox(a);
            row.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12));
            row.setMinimumHeight(Ui.dp(a, 66));
            Ui.Bubble b = new Ui.Bubble(a, icon);
            LinearLayout.LayoutParams bl = Ui.lp(Ui.dp(a, 40), Ui.dp(a, 40));
            bl.setMarginEnd(Ui.dp(a, 14));
            row.addView(b, bl);
            LinearLayout tx = Ui.vbox(a);
            tx.addView(Ui.text(a, title, 15, 500, Ui.TEXT));
            TextView st = Ui.text(a, sub, 12, 400, Ui.MUTED);
            tx.addView(st);
            row.addView(tx, Ui.lp(0, Ui.WRAP, 1));
            Ui.pressable(row, 0.98f);
            row.setContentDescription(title);
            row.setOnClickListener(v -> r.run());
            s.body.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));
        }

        static void copy(Activity a, Page p, String name) {
            try {
                JSONObject o = new JSONObject();
                o.put("type", MARK);
                o.put("page", p.id);
                o.put("title", name);
                JSONObject prefs = Backup.prefsToJson(a, p.owned, true);
                o.put("prefs", prefs);
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText(name, o.toString());
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
                cm.setPrimaryClip(clip);
                Sheets.toast(a, "نُسخت إعدادات «" + name + "»");
            } catch (Exception e) {
                Sheets.toast(a, "تعذّر النسخ");
            }
        }

        static void paste(Activity a, Page p, Nav nav) {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            String text = null;
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence t = clip.getItemAt(0).coerceToText(a);
                if (t != null) text = t.toString().trim();
            }
            JSONObject o = null;
            try { if (text != null) o = new JSONObject(text); } catch (Exception ignored) { }
            if (o == null || !MARK.equals(o.optString("type"))) {
                Sheets.toast(a, "لا توجد إعدادات منسوخة. انسخها أولاً من نفس الصفحة.");
                return;
            }
            if (!p.id.equals(o.optString("page"))) {
                Sheets.toast(a, "المنسوخ إعدادات صفحة «" + o.optString("title", o.optString("page")) + "»، الصقها هناك.");
                return;
            }
            JSONObject prefs = o.optJSONObject("prefs");
            if (prefs != null) {
                SharedPreferences.Editor e = Prefs.get(a).edit();
                for (String k : p.owned) { e.remove(k); }
                Iterator<String> it = prefs.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    String base = k.endsWith("_sideways") ? k.substring(0, k.length() - 9) : k;
                    if (p.owned.contains(base)) Backup.putJson(e, k, prefs.optJSONObject(k));
                }
                e.apply();
            }
            Sheets.toast(a, "طُبّقت الإعدادات الملصوقة");
            nav.rebuildTop();
        }
    }
}
