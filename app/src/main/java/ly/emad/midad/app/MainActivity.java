package ly.emad.midad.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** مِداد 3.0 settings app: setup steps + test field, then the settings pages. Every page edits one shared {@link Draft}; the live
 *  dock at the bottom of every page shows the draft at once; only «حفظ» writes it (first save straight to the profile in use,
 *  every later one asks: over it, under a new name, or drop the edits).
 *  Deep link for tests: {@code am start -n ly.emad.midad/.app.MainActivity --es page <id>} (ids in {@link Pages#ALL}). */
public final class MainActivity extends Activity {
    final Draft draft = new Draft();
    Saver saver;
    private final Handler h = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private LinearLayout column;
    private FrameLayout body;
    LiveDock dock;
    private View home;
    private Page page;

    // top bar
    private TextView back, title, count, save, undoBtn, redoBtn;
    private Boolean foldedBeforeEditor;  // 3.1.3: the test keyboard folds on the key editor (one big keyboard), and comes back after
    // setup card
    private TextView step1State, step2State, readyLine;
    private View step1Btn, step2Btn;

    // overlays
    private FrameLayout sheet;
    private TextView toastView;
    private final Runnable hideToast = () -> { if (toastView != null) toastView.animate().alpha(0f).setDuration(200).start(); };

    private final Runnable onDraft = () -> {
        // a new blue or font: the whole screen redraws in it at once (the keyboard below already follows the draft)
        if (Ui.apply(this, draft)) restyle();
        refreshBar();
    };

    // ================================================================== lifecycle
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        saver = new Saver(new AndroidStore(this), draft);
        saver.load();
        Ui.apply(this, draft);

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setClipChildren(false);
        column = Ui.vbox(this);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        column.addView(topBar(), Ui.lp(Ui.MATCH, Ui.WRAP));
        body = new FrameLayout(this);
        column.addView(body, Ui.lp(Ui.MATCH, 0, 1));
        dock = new LiveDock(this, draft);
        dock.onFold = () -> { if (page != null) page.dockFolded(dock.folded()); };
        column.addView(dock, Ui.lp(Ui.MATCH, Ui.WRAP));
        root.addView(column, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> Ui.fontTree(root));

        home = buildHome();
        showHome();
        draft.listen(onDraft);
        remember(getResources().getConfiguration());
        // the phone keyboard up for a field of a page: the test keyboard steps aside. It has to step aside while the
        // window insets arrive, before the smaller window is measured: measured with the dock still in it, the page gets
        // no height for a moment, and Android takes the focus off the field he just tapped (his typing went nowhere).
        root.setOnApplyWindowInsetsListener((v, wi) -> {
            dock.setImeUp(wi.isVisible(WindowInsets.Type.ime()));
            if (page != null) page.imeUp(wi.isVisible(WindowInsets.Type.ime()));
            return v.onApplyWindowInsets(wi);
        });
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            WindowInsets wi = root.getRootWindowInsets();
            dock.setImeUp(wi != null && wi.isVisible(WindowInsets.Type.ime()));
            if (page != null) page.imeUp(wi != null && wi.isVisible(WindowInsets.Type.ime()));
        });
        handle(getIntent());
    }


    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handle(i);
    }

    private boolean pinNew;

    /** True once after the clipboard's «+ نص جديد» opened this page (the field gets the focus). */
    boolean takePinNew() { boolean b = pinNew; pinNew = false; return b; }

    private String tabNew;
    String takeTabNew() { String t = tabNew; tabNew = null; return t; }

    private void handle(Intent i) {
        String id = i == null ? null : i.getStringExtra("page");
        if (id == null) return;
        i.removeExtra("page");
        if (i.getBooleanExtra("pin_new", false)) { pinNew = true; i.removeExtra("pin_new"); }
        if (i.getStringExtra("tab_new") != null) { tabNew = i.getStringExtra("tab_new"); i.removeExtra("tab_new"); }
        if (Pages.title(id) == null) return;
        if (page != null && id.equals(page.id())) return;
        closeSheet();
        whenSettled(() -> open(id));
    }

    @Override protected void onResume() {
        super.onResume();
        checkSetup();
        if (page != null) page.onResume();
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) checkSetup(); // the keyboard picker closes without onResume
    }

    private int lastW = -1, lastH = -1, lastDpi = -1, lastOrient = -1, lastNight = -1;

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        int night = c.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean layout = c.screenWidthDp != lastW || c.screenHeightDp != lastH || c.densityDpi != lastDpi
                || c.orientation != lastOrient || night != lastNight;
        remember(c);
        dock.kb.reload();
        // only a real change of the screen rebuilds the page: a rebuild drops the field he is typing in (and what he
        // typed), so the phone keyboard opening (keyboard flags) must never rebuild it
        if (layout && page != null) showPage(page.id());
    }

    private void remember(Configuration c) {
        lastW = c.screenWidthDp;
        lastH = c.screenHeightDp;
        lastDpi = c.densityDpi;
        lastOrient = c.orientation;
        lastNight = c.uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }

    @Override protected void onDestroy() {
        draft.unlisten(onDraft);
        if (page != null) page.destroy();
        dock.destroy();
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (sheet != null) { closeSheet(); return; }
        if (page != null) {
            if (page.onBack()) return;
            whenSettled(this::showHome);
            return;
        }
        super.onBackPressed();
    }

    // ================================================================== top bar
    private View topBar() {
        LinearLayout bar = Ui.hbox(this);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        bar.setBackgroundColor(Ui.BG);
        back = Ui.small(this, "→", "رجوع", v -> onBackPressed());
        back.setTextSize(18);
        bar.addView(back);
        title = Ui.text(this, "مِداد", 19, 700, Ui.TEXT);
        Ui.ellipsize(title, 1);
        LinearLayout.LayoutParams tl = Ui.lp(0, Ui.WRAP, 1);
        tl.setMarginStart(Ui.dp(this, 10));
        bar.addView(title, tl);
        // 3.1.3 his words «زر التراجع نبيه فوق»: ↶ تراجع and ↷ beside «حفظ» on a page that has them (the key editor)
        undoBtn = Ui.text(this, "↶ تراجع", 14, 700, Ui.TEXT);
        undoBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        undoBtn.setContentDescription("تراجع");
        undoBtn.setOnClickListener(v -> { if (page != null) page.undoStep(); });
        Ui.press(undoBtn);
        bar.addView(undoBtn);
        redoBtn = Ui.text(this, "↷", 17, 700, Ui.TEXT);
        redoBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        redoBtn.setContentDescription("إعادة");
        redoBtn.setOnClickListener(v -> { if (page != null) page.redoStep(); });
        Ui.press(redoBtn);
        bar.addView(redoBtn);
        count = Ui.text(this, "", 11.5f, 600, Ui.WARN);
        count.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        bar.addView(count);
        save = Ui.text(this, "حفظ", 15, 700, Ui.MUTED);
        save.setGravity(Gravity.CENTER);
        save.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
        save.setContentDescription("حفظ الإعدادات");
        save.setOnClickListener(v -> onSave());
        Ui.press(save);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.WRAP, Ui.WRAP);
        sl.setMarginStart(Ui.dp(this, 4));
        bar.addView(save, sl);
        return bar;
    }

    /** Count and «حفظ» colour follow the draft. */
    void refreshBar() {
        boolean onPage = page != null;
        back.setVisibility(onPage ? View.VISIBLE : View.GONE);
        save.setVisibility(onPage ? View.VISIBLE : View.GONE);
        boolean u = onPage && page.hasUndo();
        undoBtn.setVisibility(u ? View.VISIBLE : View.GONE);
        redoBtn.setVisibility(u ? View.VISIBLE : View.GONE);
        if (u) { undoBtn.setAlpha(page.canUndo() ? 1f : 0.4f); redoBtn.setAlpha(page.canRedo() ? 1f : 0.4f); }
        title.setText(onPage ? page.title() : "مِداد");
        int n = draft.count();
        count.setVisibility(onPage && n > 0 ? View.VISIBLE : View.GONE);
        count.setText(n + " تعديل غير محفوظ");
        count.setContentDescription(n + " تعديل غير محفوظ");
        if (n > 0) {
            save.setBackground(Ui.ripple(Ui.goldGradient(Ui.dp(this, 20)), null));
            save.setTextColor(Ui.ON_GOLD);
        } else {
            save.setBackground(Ui.ripple(Ui.outline(0, Ui.LINE, Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 20)), null));
            save.setTextColor(Ui.MUTED);
        }
        save.setSelected(n > 0);
    }

    // ================================================================== saving
    private void onSave() {
        if (!draft.dirty()) { toast("لا توجد تعديلات جديدة"); return; }
        hideKeyboard();
        if (!saver.askBeforeSave()) {
            saver.saveInUse();
            toast("حُفظت على «" + saver.inUse() + "» ✓");
            return;
        }
        askSave(null);
    }

    /** Runs after when nothing is left unsaved, else asks first (save / save as / drop / back). */
    void whenSettled(Runnable after) {
        if (!draft.dirty()) { after.run(); return; }
        hideKeyboard();
        askSave(after);
    }

    /** «تحفظ التعديلات؟» — after = what follows a save or a drop (null = stay on the page). */
    void askSave(Runnable after) {
        String name = saver.inUse();
        LinearLayout content = sheetBox("هل تريد حفظ التعديلات؟", draft.count() + " تعديل غير محفوظ");
        content.addView(sheetItem("احفظ على «" + name + "»", true, v -> {
            closeSheet();
            saver.saveInUse();
            toast("حُفظت على «" + name + "» ✓");
            if (after != null) after.run();
        }));
        content.addView(sheetItem("احفظ باسم جديد", false, v -> {
            closeSheet();
            askName("اسم الإعدادات الجديدة", "", "احفظ", n -> {
                String err = saver.saveAsNew(n);
                if (err == null) {
                    toast("حُفظت باسم «" + saver.inUse() + "» ✓");
                    if (after != null) h.post(after);
                }
                return err;
            });
        }));
        TextView drop = sheetItem("تجاهل", false, v -> {
            closeSheet();
            saver.discard();
            toast("استُعيدت الإعدادات المحفوظة");
            if (after != null) after.run();
            else if (page != null) showPage(page.id());
        });
        drop.setTextColor(Ui.DANGER);
        content.addView(drop);
        content.addView(sheetItem("رجوع", false, v -> closeSheet()));
        showSheet(content);
    }

    interface NameOk { String ok(String name); }

    /** A name prompt; ok returns a problem (shown, prompt stays) or null (closes). */
    void askName(String head, String initial, String okLabel, NameOk ok) {
        LinearLayout content = sheetBox(head, null);
        EditText f = Ui.field(this, "الاسم", "الاسم");
        f.setSingleLine(true);
        f.setText(initial);
        f.setSelection(f.getText().length());
        content.addView(f, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 6, 0, 0));
        TextView err = Ui.text(this, "", 13, 600, Ui.DANGER);
        err.setVisibility(View.GONE);
        content.addView(err, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 6, 0, 0));
        LinearLayout btns = Ui.hbox(this);
        btns.addView(Ui.primary(this, okLabel, v -> {
            String e = ok.ok(f.getText().toString());
            if (e != null) { err.setText(e); err.setVisibility(View.VISIBLE); return; }
            hideKeyboard();
            closeSheet();
        }), Ui.lp(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams bl = Ui.lp(Ui.WRAP, Ui.WRAP);
        bl.setMarginStart(Ui.dp(this, 8));
        btns.addView(Ui.secondary(this, "رجوع", v -> { hideKeyboard(); closeSheet(); }), bl);
        content.addView(btns, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 12, 0, 0));
        showSheet(content);
        f.requestFocus();
        h.postDelayed(() -> {
            InputMethodManager im = getSystemService(InputMethodManager.class);
            if (im != null && sheet != null) im.showSoftInput(f, 0);
        }, 150);
    }

    /** A yes/back question. */
    void confirm(String question, String yes, Runnable onYes) {
        LinearLayout content = sheetBox(question, null);
        TextView y = sheetItem(yes, true, v -> { closeSheet(); onYes.run(); });
        content.addView(y);
        content.addView(sheetItem("رجوع", false, v -> closeSheet()));
        showSheet(content);
    }

    /** A list of choices {label, …}; pick(i). */
    void choose(String head, String note, String[] labels, Ui.OnInt pick) {
        LinearLayout content = sheetBox(head, note);
        LinearLayout items = Ui.vbox(this);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            items.addView(sheetItem(labels[i], false, v -> { closeSheet(); pick.on(idx); }));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(items);
        int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.55f);
        content.addView(new Bounded(this, sv, max), Ui.lp(Ui.MATCH, Ui.WRAP));
        content.addView(sheetItem("رجوع", false, v -> closeSheet()));
        showSheet(content);
    }

    /** A sheet with a page-made body and «رجوع». */
    void custom(String head, String note, View content) {
        LinearLayout box = sheetBox(head, note);
        int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f);
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        box.addView(new Bounded(this, sv, max), Ui.lp(Ui.MATCH, Ui.WRAP));
        box.addView(sheetItem("رجوع", false, v -> { hideKeyboard(); closeSheet(); }));
        showSheet(box);
    }

    /** Wraps a child and caps its height (a long list scrolls inside the sheet). */
    static final class Bounded extends FrameLayout {
        final int max;
        Bounded(android.content.Context c, View child, int max) { super(c); this.max = max; addView(child); }
        @Override protected void onMeasure(int ws, int hs) {
            super.onMeasure(ws, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    // ================================================================== sheet + toast
    private LinearLayout sheetBox(String head, String sub) {
        LinearLayout box = Ui.vbox(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.CARD2, Ui.BG2});
        float r = Ui.dp(this, 24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.ga(0x44));
        box.setBackground(g);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 22));
        box.setClickable(true);
        View grip = new View(this);
        grip.setBackground(Ui.round(0x55FFFFFF, Ui.dp(this, 2)));
        LinearLayout.LayoutParams gl = Ui.lp(Ui.dp(this, 40), Ui.dp(this, 4));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.bottomMargin = Ui.dp(this, 12);
        box.addView(grip, gl);
        TextView t = Ui.text(this, head, 18, 700, Ui.TEXT);
        box.addView(t);
        if (sub != null) {
            TextView s = Ui.note(this, sub);
            s.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 4));
            box.addView(s);
        }
        return box;
    }

    private TextView sheetItem(String label, boolean gold, View.OnClickListener l) {
        TextView t = gold ? Ui.primary(this, label, l) : Ui.secondary(this, label, l);
        t.setTextSize(15);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        t.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 10, 0, 0));
        return t;
    }

    private void showSheet(View content) {
        closeSheet();
        sheet = new FrameLayout(this);
        sheet.setBackgroundColor(0x99000000);
        sheet.setClickable(true);
        sheet.setOnClickListener(v -> { hideKeyboard(); closeSheet(); });
        sheet.addView(content, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        root.addView(sheet, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        sheet.setAlpha(0f);
        sheet.animate().alpha(1f).setDuration(140).start();
        content.setTranslationY(Ui.dp(this, 60));
        content.animate().translationY(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    void closeSheet() {
        if (sheet == null) return;
        root.removeView(sheet);
        sheet = null;
    }

    boolean sheetOpen() { return sheet != null; }

    void toast(String s) {
        if (toastView == null) {
            toastView = Ui.text(this, "", 14, 600, Ui.TEXT);
            toastView.setGravity(Gravity.CENTER);
            toastView.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            toastView.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
            toastView.setBackground(Ui.outline(0xF01A2647, Ui.ga(0x66), Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 20)));
            toastView.setElevation(Ui.dp(this, 12));
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            l.topMargin = Ui.dp(this, 64);
            l.leftMargin = l.rightMargin = Ui.dp(this, 24);
            root.addView(toastView, l);
        }
        toastView.bringToFront();
        toastView.setText(s);
        toastView.setContentDescription(s);
        toastView.animate().cancel();
        toastView.setAlpha(1f);
        h.removeCallbacks(hideToast);
        h.postDelayed(hideToast, 2600);
    }

    /** A new blue or font: the home list and the open page are built again in it (after the tap that changed it). */
    private void restyle() {
        h.post(() -> {
            home = buildHome();
            if (page != null) {
                String id = page.id();
                View sc = body.getChildCount() > 0 ? body.getChildAt(0) : null;
                int y = sc instanceof android.widget.ScrollView ? sc.getScrollY() : 0;
                showPage(id);
                View n = body.getChildCount() > 0 ? body.getChildAt(0) : null;
                if (n instanceof android.widget.ScrollView) n.post(() -> n.scrollTo(0, y));
            } else showHome();
            Ui.fontTree(root);
        });
    }

    // ================================================================== navigation
    void open(String id) { showPage(id); }

    private void showPage(String id) {
        Page p = Pages.make(this, id);
        if (p == null) return;
        hideKeyboard();
        View f = getCurrentFocus();
        if (f != null) f.clearFocus();
        if (page != null) page.destroy();
        page = p;
        body.removeAllViews();
        View v = p.build();
        body.addView(v, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        dock.setOff(false);
        if ("editor".equals(id)) {
            if (foldedBeforeEditor == null) foldedBeforeEditor = dock.folded();
            dock.setFolded(true);
            p.dockFolded(true);
        } else if (foldedBeforeEditor != null) {
            dock.setFolded(foldedBeforeEditor);
            foldedBeforeEditor = null;
        }
        refreshBar();
    }

    private void showHome() {
        hideKeyboard();
        View f = getCurrentFocus();
        if (f != null) f.clearFocus();
        if (page != null) page.destroy();
        page = null;
        body.removeAllViews();
        if (home.getParent() != null) ((ViewGroup) home.getParent()).removeView(home);
        body.addView(home, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        if (foldedBeforeEditor != null) { dock.setFolded(foldedBeforeEditor); foldedBeforeEditor = null; }
        dock.setOff(true);
        refreshBar();
        checkSetup();
    }

    void showKeyboard(View v) {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im != null) im.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
    }

    void hideKeyboard() {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ================================================================== home
    private View buildHome() {
        LinearLayout col = Ui.vbox(this);
        col.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 28));

        LinearLayout setup = Ui.cardBox(this);
        setup.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        TextView hello = Ui.text(this, "أهلًا بك في مِداد", 20, 700, Ui.GOLD2);
        setup.addView(hello);
        readyLine = Ui.note(this, "خطوتان وتبدأ الكتابة به:");
        setup.addView(readyLine);
        LinearLayout r1 = Ui.hbox(this);
        r1.setPadding(0, Ui.dp(this, 10), 0, 0);
        step1State = Ui.text(this, "", 14, 600, Ui.TEXT2);
        r1.addView(step1State, Ui.lp(0, Ui.WRAP, 1));
        step1Btn = Ui.primary(this, "1. فعّل مِداد", v -> {
            try { startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); } catch (Throwable t) { toast("تعذّر فتح الإعداد"); }
        });
        r1.addView(step1Btn);
        setup.addView(r1);
        LinearLayout r2 = Ui.hbox(this);
        r2.setPadding(0, Ui.dp(this, 10), 0, 0);
        step2State = Ui.text(this, "", 14, 600, Ui.TEXT2);
        r2.addView(step2State, Ui.lp(0, Ui.WRAP, 1));
        step2Btn = Ui.primary(this, "2. اختاره", v -> {
            InputMethodManager im = getSystemService(InputMethodManager.class);
            if (im != null) im.showInputMethodPicker();
        });
        r2.addView(step2Btn);
        setup.addView(r2);
        setup.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 8, 14, 6));
        col.addView(setup);

        col.addView(Ui.section(this, "جرّب لوحة المفاتيح"));
        EditText test = Ui.field(this, "جرّب مِداد هنا…", "حقل تجربة لوحة المفاتيح");
        test.setMinLines(2);
        col.addView(test, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 2, 14, 6));

        col.addView(Ui.section(this, "الإعدادات"));
        LinearLayout list = Ui.vbox(this);
        Ui.card(list);
        list.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        String[] subs = {"12 تأثيرًا عند كتابة رقم أو كلمة مرور محفوظة", "كل سمات مِداد", "الأزرق، الخط، أزرار النسخ واللصق", "انقل، كبّر، لوّن، وأضف أزرارًا وصفوفًا", "الاقتراحات، الليبي، التصحيح، صف الأرقام",
                "حروف تكتبها فتظهر جملة", "مدة البقاء، العدد، صور الشاشة", "شكل الرموز التعبيرية", "السرعات والتأثيرات",
                "تبديل اللغة والعدسة", "زر يترجم المنسوخ", "صوت واهتزاز الأزرار", "نسخك المحفوظة من الإعدادات"};
        list.addView(Ui.navRow(this, "المحفوظات", "أرقامك وكلمات مرورك في الشريط، في تطبيقات تختارها", v -> {
            try { startActivity(new Intent(this, KeysActivity.class)); } catch (Throwable t) { toast("تعذّر فتح الصفحة"); }
        }));
        for (int i = 0; i < Pages.ALL.length; i++) {
            final String id = Pages.ALL[i][0];
            if (list.getChildCount() > 0) list.addView(Ui.divider(this));
            list.addView(Ui.navRow(this, Pages.ALL[i][1], subs[i], v -> open(id)));
        }
        list.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 4, 14, 6));
        col.addView(list);

        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        s.addView(col, new ScrollView.LayoutParams(Ui.MATCH, Ui.WRAP));
        return s;
    }

    private boolean enabled() {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im == null) return false;
        try {
            List<InputMethodInfo> l = im.getEnabledInputMethodList();
            for (InputMethodInfo i : l) if (getPackageName().equals(i.getPackageName())) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    private boolean chosen() {
        try {
            String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            return id != null && id.startsWith(getPackageName() + "/");
        } catch (Throwable t) {
            return false;
        }
    }

    private void checkSetup() {
        if (step1State == null) return;
        boolean e = enabled(), ch = chosen();
        step1State.setText(e ? "✓ مِداد مفعّل" : "مِداد غير مفعّل");
        step1State.setTextColor(e ? Ui.OK : Ui.TEXT2);
        step1State.setContentDescription(e ? "مِداد مفعّل" : "مِداد غير مفعّل");
        step2State.setText(ch ? "✓ مِداد هو لوحة المفاتيح" : "غير مختار");
        step2State.setTextColor(ch ? Ui.OK : Ui.TEXT2);
        step2State.setContentDescription(ch ? "مِداد مختار" : "مِداد غير مختار");
        step1Btn.setVisibility(e ? View.GONE : View.VISIBLE);
        step2Btn.setVisibility(ch ? View.GONE : View.VISIBLE);
        step2Btn.setEnabled(e);
        step2Btn.setAlpha(e ? 1f : 0.5f);
        readyLine.setText(e && ch ? "مِداد جاهز ✓ جرّبه في الحقل بالأسفل." : "خطوتان وتبدأ الكتابة به:");
    }

    // ================================================================== permissions
    void askPhotos() {
        String p = Pages.photoPermission();
        if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) { toast("مسموح مسبقًا ✓"); return; }
        requestPermissions(new String[]{p}, 41);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != 41) return;
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (ok) toast("تم ✓ ستظهر صور الشاشة في الحافظة");
        else if (perms.length > 0 && !shouldShowRequestPermissionRationale(perms[0])) {
            toast("افتح «الأذونات» ← «الصور» واسمح لمِداد");
            try { ly.emad.midad.clip.Screens.openPermission(this); } catch (Throwable ignored) { }
        } else toast("لا تسمح، فلا تظهر صور الشاشة");
        if (page != null) page.onResume();
    }
}
