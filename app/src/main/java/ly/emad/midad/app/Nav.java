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

    public Nav(Activity act, FrameLayout container) {
        this.act = act;
        this.container = container;
    }

    public int depth() { return stack.size(); }

    public void push(String id) {
        Screen s = new Screen(act, id, this);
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

    public boolean pop() {
        if (stack.isEmpty()) return false;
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

    // ---------------- top bar ----------------
    /** Top bar: 54 dp below the status bar, optional 42 dp round back button, title 17 sp / 600, optional ⋮; then an 18 dp fade. */
    static LinearLayout topBar(Activity a, String title, Runnable onBack, Runnable onMenu) {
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
        Page page;
        final ScrollView scroll;
        final LinearLayout holder;
        LinearLayout bar;
        int topInset, bottomInset;

        Screen(Activity a, String id, Nav nav) {
            super(a);
            this.a = a;
            this.id = id;
            this.nav = nav;
            setLayoutDirection(LAYOUT_DIRECTION_RTL);
            setBackgroundColor(Ui.BG);
            setClickable(true);
            scroll = new ScrollView(a);
            scroll.setClipToPadding(false);
            scroll.setFillViewport(true);
            holder = Ui.vbox(a);
            scroll.addView(holder);
            addView(scroll, new LayoutParams(Ui.MATCH, Ui.MATCH));
            setOnApplyWindowInsetsListener((v, ins) -> {
                topInset = ins.getInsets(WindowInsets.Type.statusBars()).top;
                bottomInset = ins.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
                scroll.setPadding(0, topInset + Ui.dp(a, 54) + Ui.dp(a, 6), 0, bottomInset + Ui.dp(a, 40));
                if (ins.getInsets(WindowInsets.Type.ime()).bottom > 0) MainActivity.keepFocusVisible(scroll);
                return ins;
            });
            rebuild();
        }

        void rebuild() {
            int y = scroll.getScrollY();
            holder.removeAllViews();
            page = new Page(a, id);
            page.rebuilder = this::rebuild;
            try { Pages.build(page); } catch (Throwable e) { page.note("تعذّر فتح هذه الصفحة."); }
            holder.addView(page.content, Ui.lp(Ui.MATCH, Ui.WRAP));
            if (bar != null) removeView(bar);
            boolean menu = !page.owned.isEmpty();
            bar = topBar(a, Pages.title(id), nav::pop, menu ? () -> PageMenu.show(a, page, nav) : null);
            addView(bar, new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));
            requestApplyInsets();
            scroll.post(() -> scroll.scrollTo(0, y));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            Prefs.get(a).registerOnSharedPreferenceChangeListener(this);
            requestApplyInsets();
        }

        @Override protected void onDetachedFromWindow() {
            Prefs.get(a).unregisterOnSharedPreferenceChangeListener(this);
            super.onDetachedFromWindow();
        }

        boolean pending;

        @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (pending) return;
            pending = true;
            postDelayed(() -> { pending = false; if (page != null) page.refresh(); }, 60);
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
