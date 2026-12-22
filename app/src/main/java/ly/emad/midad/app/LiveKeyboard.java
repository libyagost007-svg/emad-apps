package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Feedback;
import ly.emad.midad.kb.KLayout;
import ly.emad.midad.kb.Key;
import ly.emad.midad.kb.KeyView;
import ly.emad.midad.kb.Layouts;
import ly.emad.midad.kb.Overlay;
import ly.emad.midad.kb.QuickBar;
import ly.emad.midad.kb.TopBar;
import ly.emad.midad.theme.KTheme;

/** «كيبورد التجربة»: our own key view drawn inside a settings page (not the system keyboard), docked at the bottom with a
 *  small field to type in. It reads the settings through the page's context, so staged (unsaved) edits show at once.
 *  The key view's description lists the letter keys («كيبورد التجربة: ض ص ث…») for the device tests. Owner: app. */
final class LiveKeyboard extends FrameLayout implements KeyView.Listener, TopBar.Listener, SharedPreferences.OnSharedPreferenceChangeListener {
    /** Folded state, kept while the app runs (the user folds it to see a long page). */
    static boolean folded;
    static final String DEFAULT_TOOLS = "ai,clipboard,emoji,translate,resize,settings";
    static final Set<String> IGNORE = new HashSet<>(Arrays.asList("kb_in_use_at", "cur_lang", "float_x", "float_y", "emoji_counts", "recent_emoji"));

    final Activity a;
    final float d;
    final LinearLayout column, header;
    final EditText field;
    final TextView badge;
    final Ui.Icon foldIcon;
    final View foldBtn;
    final Body card;
    final QuickBar quick;
    final TopBar bar;
    final KeyView kv;
    final View gap;
    final Overlay overlay;
    final Feedback fb;
    final Handler h = new Handler(Looper.getMainLooper());
    KTheme theme = new KTheme();
    List<String> langs = new ArrayList<>();
    String lang;
    int page = Key.P_LETTERS, shift;
    long lastShiftTap;
    boolean toolHint;
    /** Called when the count of unsaved edits may have changed. */
    Runnable onStaged;

    LiveKeyboard(Activity act) {
        super(act);
        a = act;
        d = act.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        column = Ui.vbox(act);
        // ---- header: field + unsaved badge + fold
        header = Ui.hbox(act);
        header.setLayoutDirection(LAYOUT_DIRECTION_RTL);
        header.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
        android.graphics.drawable.GradientDrawable hb = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.SHEET1, Ui.SHEET2});
        float r = Ui.dpf(act, 22);
        hb.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        header.setBackground(hb);
        field = Sheets.field(act, "جرّب الكتابة هنا…", null, false);
        field.setContentDescription("خانة التجربة الحية");
        field.setShowSoftInputOnFocus(false);
        field.setSingleLine(false);
        field.setMaxLines(2);
        field.setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8));
        field.setOnFocusChangeListener((v, f) -> { if (f) hideSystemKeyboard(); });
        field.setOnClickListener(v -> { hideSystemKeyboard(); if (folded) setFolded(false); });
        header.addView(field, Ui.lp(0, Ui.WRAP, 1));
        badge = Ui.text(act, "", 12, 600, Ui.WARN);
        badge.setBackground(Ui.round(Ui.alpha(Ui.WARN, 0.14f), Ui.dp(act, 12)));
        badge.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        badge.setVisibility(GONE);
        LinearLayout.LayoutParams bl = Ui.lp(Ui.WRAP, Ui.WRAP);
        bl.setMarginStart(Ui.dp(act, 8));
        header.addView(badge, bl);
        foldIcon = new Ui.Icon(act, "chevron", 18, Ui.TEXT2, false);
        FrameLayout fbx = new FrameLayout(act);
        fbx.addView(foldIcon, new FrameLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20), Gravity.CENTER));
        fbx.setBackground(Ui.round(Ui.ink(0.07f), Ui.dp(act, 18)));
        Ui.pressScale(fbx, 0.92f);
        fbx.setOnClickListener(v -> setFolded(!folded));
        foldBtn = fbx;
        LinearLayout.LayoutParams fl = Ui.lp(Ui.dp(act, 36), Ui.dp(act, 36));
        fl.setMarginStart(Ui.dp(act, 8));
        header.addView(fbx, fl);
        column.addView(header, Ui.lp(Ui.MATCH, Ui.WRAP));
        // ---- keyboard body (theme background behind bar + keys, like the real one)
        card = new Body(act);
        quick = new QuickBar(act);
        card.addView(quick, new LinearLayout.LayoutParams(-1, (int) (40 * d)));
        bar = new TopBar(act);
        bar.listener = this;
        card.addView(bar, new LinearLayout.LayoutParams(-1, (int) (46 * d)));
        kv = new KeyView(act);
        kv.setForceDarkAllowed(false);
        kv.listener = this;
        kv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        card.addView(kv, new LinearLayout.LayoutParams(-1, -2));
        gap = new View(act);
        card.addView(gap, new LinearLayout.LayoutParams(-1, 0));
        column.addView(card, Ui.lp(Ui.MATCH, Ui.WRAP));
        addView(column, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        overlay = new Overlay(act);
        kv.overlay = overlay;
        addView(overlay, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        setClipChildren(false);
        fb = new Feedback(act);
        applyFold();
        refresh();
    }

    /** The dock is as tall as its keyboard column. The popup overlay (MATCH) must not make it fill the page:
     *  under a WRAP parent it would measure to the whole screen and leave the page's settings with no room. */
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        measureChildWithMargins(column, widthSpec, 0, heightSpec, 0);
        int w = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) w = column.getMeasuredWidth();
        int h = column.getMeasuredHeight() + getPaddingTop() + getPaddingBottom();
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) h = Math.min(h, MeasureSpec.getSize(heightSpec));
        if (overlay.getVisibility() != GONE)
            overlay.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }

    // ------------------------------------------------------------------ fold
    void setFolded(boolean f) {
        folded = f;
        applyFold();
    }

    void applyFold() {
        card.setVisibility(folded ? GONE : VISIBLE);
        foldIcon.setRotation(folded ? 180 : 0);
        foldBtn.setContentDescription(folded ? "إظهار كيبورد التجربة" : "إخفاء كيبورد التجربة");
        overlay.setVisibility(folded ? GONE : VISIBLE);
        column.setBackgroundColor(folded ? Ui.SHEET2 : 0);
        column.setPadding(0, 0, 0, folded ? bottomInset : 0);
        card.setPadding(0, 0, 0, folded ? 0 : bottomInset);
    }

    int bottomInset;

    /** Navigation bar height: the keyboard body (or the folded header) reaches down behind it. */
    void setBottomInset(int px) {
        if (px == bottomInset) return;
        bottomInset = px;
        applyFold();
    }

    void hideSystemKeyboard() {
        InputMethodManager im = a.getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ prefs → views (mirrors kb.Keyboard.refresh)
    private final Runnable refreshRun = this::refresh;

    @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (onStaged != null) onStaged.run();
        if (key != null && IGNORE.contains(key)) return;
        h.removeCallbacks(refreshRun);
        h.postDelayed(refreshRun, 80);
    }

    SharedPreferences listening;

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        listening = Prefs.get(a);
        listening.registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        if (listening != null) listening.unregisterOnSharedPreferenceChangeListener(this);
        listening = null;
        h.removeCallbacks(refreshRun);
        fb.release();
        super.onDetachedFromWindow();
    }

    private boolean land() { return a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }

    /** Landscape variant of a pref (key_sideways) when it exists, like the keyboard. */
    private String k(String key) {
        if (land() && Prefs.b(a, "landscape_apart", false) && Prefs.get(a).contains(key + "_sideways")) return key + "_sideways";
        return key;
    }

    void refresh() { Staging.direct(this::refreshNow); }

    private void refreshNow() {
        Context c = a;
        try { theme = KTheme.current(c); } catch (Throwable e) { theme = new KTheme(); }
        try { fb.reload(); } catch (Throwable ignored) { }
        try { overlay.setSpeed(Prefs.i(c, "preview_speed", 1)); overlay.setPopupMotion(Prefs.i(c, "popup_anim_speed", 100), Prefs.s(c, "popup_effect", "expand")); } catch (Throwable ignored) { }
        List<String> all = ly.emad.midad.kb.Langs.enabled(c);
        if (all.isEmpty()) all = new ArrayList<>(Arrays.asList("ar"));
        langs = Langs.cycle(c, all);
        if (langs.isEmpty()) langs = all;
        if (lang == null || !langs.contains(lang)) {
            // Arabic first (the pages are about his Arabic keyboard); the globe / space swipe switches like the real one
            String cur = langs.contains("ar") ? "ar" : Langs.head(c, all, Prefs.s(c, "cur_lang", langs.get(0)));
            lang = langs.contains(cur) ? cur : langs.get(0);
        }
        boolean swipe1 = Prefs.b(c, "swipe1_on", false);
        float screenHdp = c.getResources().getDisplayMetrics().heightPixels / d;
        boolean shortLand = land() && screenHdp < 500;
        card.setLook(theme, Prefs.i(c, "kb_corners", 20) * d);
        int height = shortLand ? Prefs.i(c, k("landscape_height"), 100) : Prefs.i(c, k("height"), 100);
        kv.setTheme(theme);
        kv.heightScale = height / 100f;
        kv.landscapeShort = shortLand;
        kv.rowGapPct = Prefs.i(c, "key_row_gap", 100) / 100f;
        kv.topPct = Prefs.i(c, "key_top_gap", 50) / 100f;
        kv.bottomPct = Prefs.i(c, "key_bottom_gap", 50) / 100f;
        kv.gapXPct = Prefs.i(c, "key_gap_x", 100) / 100f;
        kv.textScale = Prefs.i(c, k("text_scale"), 100) / 100f;
        kv.sidePadDp = Prefs.i(c, k("side_padding"), 0);
        kv.oneHanded = Prefs.i(c, k("one_handed"), 0);
        int split = Prefs.i(c, k("split_keyboard"), 0);
        kv.split = split == 2 || (split == 1 && c.getResources().getConfiguration().screenWidthDp >= 600);
        kv.longPressMs = Prefs.i(c, "long_press", 300);
        kv.spaceSwipe = Prefs.i(c, "space_swipe", 1);
        kv.gesture = Prefs.b(c, "gesture", true) && !swipe1;
        kv.swipe1 = swipe1;
        kv.trail = Prefs.b(c, "gesture_trail", true);
        kv.deleteSwipe = Prefs.b(c, "delete_swipe", true);
        kv.showHints = Prefs.b(c, "show_hints", true);
        kv.iosLayout = Prefs.b(c, "ios_layout", false);
        kv.labelFade = Prefs.b(c, "cursor_label_fade", true);
        kv.smartTouch = false;
        kv.bigLetters = Prefs.b(c, "big_letters", false);
        kv.keyBorders = Prefs.b(c, "key_borders", true);
        kv.keyRoundPct = Prefs.i(c, "key_round", 50);
        kv.keyPopup = Prefs.b(c, "key_popup", true);
        // ---- bar
        float tsize = Prefs.i(c, "toolbar_size", 100) / 100f;
        boolean mirror = Prefs.b(c, "toolbar_mirror", false);
        bar.configure(theme, tsize, mirror, Prefs.b(c, "toolbar_borders", true), Prefs.i(c, "toolbar_shape", 0),
                Prefs.b(c, "toolbar_animation", true), Prefs.i(c, "suggestion_count", 0), Prefs.i(c, "suggestion_text_scale", 100) / 100f,
                Prefs.b(c, "literal_quotes", true), Prefs.b(c, "suggestion_contrast", true), Prefs.i(c, "suggestion_color", 0),
                Prefs.i(c, "suggestion_highlight_color", 0), Prefs.b(c, "bar_emoji_button", true));
        bar.setMode(TopBar.TOOLS);
        bar.setTools(toolbarTools(), new HashSet<>());
        LinearLayout.LayoutParams bpl = (LinearLayout.LayoutParams) bar.getLayoutParams();
        int bh = bar.barHeight();
        if (bpl.height != bh) { bpl.height = bh; bar.setLayoutParams(bpl); }
        bar.setVisibility(Prefs.b(c, "toolbar_hidden", false) ? GONE : VISIBLE);
        // ---- quick row
        boolean qr = Prefs.b(c, "quick_row", false);
        quick.setVisibility(qr ? VISIBLE : GONE);
        if (qr) {
            List<String> items;
            try { items = new ArrayList<>(Arrays.asList(ly.emad.midad.tools.Tools.quickRowItems(c))); }
            catch (Throwable e) { items = split(Prefs.s(c, "quick_row_items", "copy,paste,select_all,cut,delete_all,undo,redo")); }
            boolean qRtl = (android.text.TextUtils.getLayoutDirectionFromLocale(java.util.Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL) ^ mirror;
            quick.set(theme, items, tsize, qRtl, id -> quickAction(id));
            LinearLayout.LayoutParams ql = (LinearLayout.LayoutParams) quick.getLayoutParams();
            ql.height = QuickBar.rowHeight(d, tsize);
            quick.setLayoutParams(ql);
        }
        // ---- bottom gap
        LinearLayout.LayoutParams gl = (LinearLayout.LayoutParams) gap.getLayoutParams();
        gl.height = (int) (Prefs.i(c, k("bottom_gap"), 0) * d);
        gap.setLayoutParams(gl);
        rebuild(null, 0);
        if (onStaged != null) onStaged.run();
    }

    List<String> toolbarTools() {
        List<String> l = split(Prefs.s(a, "toolbar_tools", DEFAULT_TOOLS));
        l.removeAll(new HashSet<>(split(Prefs.s(a, "hidden_tools", ""))));
        return l;
    }

    static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        if (s == null) return l;
        for (String p : s.split(",")) { p = p.trim(); if (!p.isEmpty() && !l.contains(p)) l.add(p); }
        return l;
    }

    /** Same choices as kb.Keyboard.cfg(), for a plain text field. */
    Layouts.Cfg cfg() {
        Context x = a;
        Layouts.Cfg c = new Layouts.Cfg();
        c.lang = lang;
        c.page = page;
        c.field = Layouts.F_TEXT;
        c.layoutId = ly.emad.midad.kb.Langs.layoutFor(x, lang);
        try { c.design = ly.emad.midad.kb.Designs.current(x); } catch (Throwable ignored) { }
        c.pcDhalLetters = Prefs.b(x, "pc_dhal_letters", false);
        c.popupHint = Prefs.b(x, "popup_hint", false);
        c.numberRow = Prefs.b(x, "number_row", true);
        c.arDigits = Prefs.b(x, "ar_digits", false);
        c.letterDigits = Prefs.b(x, "letter_digits", true);
        c.symbolHints = Prefs.b(x, "symbol_hints", true); // same as Keyboard.cfg()
        c.dateStamps = Prefs.b(x, "date_stamps", true);
        c.emojiKey = Prefs.b(x, "emoji_key", true);
        boolean iosBarOn = Prefs.b(x, "ios_bottom_bar", false);
        c.globe = !iosBarOn && (Prefs.b(x, "globe_key", false) || (langs.size() > 1 && Prefs.i(x, "space_swipe", 1) != 1));
        c.emojiWithGlobe = Prefs.b(x, "emoji_with_globe", false);
        c.tashkeelKey = Prefs.b(x, "tashkeel_key", false);
        c.iosLayout = Prefs.b(x, "ios_layout", false);
        c.smallDelete = Prefs.b(x, "small_delete", false);
        c.rowDigitsSwitch = Prefs.b(x, "row_digits_switch", false);
        c.topRowEmoji = Prefs.b(x, "top_row_emoji", false);
        if (c.topRowEmoji) {
            try {
                List<String> l = ly.emad.midad.tools.Tools.topRowEmoji(x, 10);
                c.recentEmoji = l == null || l.isEmpty() ? null : l.toArray(new String[0]);
            } catch (Throwable ignored) { }
        }
        try { c.deleteGap = ly.emad.midad.theme.Themes.deleteGap(x, lang) / 100f; } catch (Throwable ignored) { }
        try { kv.textScale = ly.emad.midad.theme.Themes.textScale(x, lang, Prefs.i(x, k("text_scale"), 100)) / 100f; } catch (Throwable ignored) { }
        c.multiLang = langs.size() > 1;
        c.shift = shift;
        return c;
    }

    void rebuild(String transition, int dir) { Staging.direct(() -> rebuildNow(transition, dir)); }

    private void rebuildNow(String transition, int dir) {
        KLayout l;
        try { l = Layouts.build(cfg()); } catch (Throwable e) { return; }
        kv.shift = shift;
        String name = ly.emad.midad.kb.Langs.name(lang);
        kv.spaceLabel = Prefs.i(a, "space_swipe", 1) == 1 && langs.size() > 1 ? "‹  " + name + "  ›" : name;
        kv.setLayout(l, transition, dir);
        StringBuilder b = new StringBuilder("كيبورد التجربة:");
        for (Key k : kv.letterKeys()) b.append(' ').append(k.label);
        kv.setContentDescription(b.toString());
    }

    /** Unsaved edits count on the header badge. */
    void showCount(int n) {
        badge.setText(n == 0 ? "" : Profiles.count(n) + " ما انحفظتش");
        badge.setContentDescription(n == 0 ? null : "تعديلات لم تُحفظ " + n);
        badge.setVisibility(n == 0 ? GONE : VISIBLE);
    }

    // ------------------------------------------------------------------ typing into the field
    void insert(String s) {
        Editable e = field.getText();
        int x = Math.max(0, Math.min(field.getSelectionStart(), field.getSelectionEnd()));
        int y = Math.max(0, Math.max(field.getSelectionStart(), field.getSelectionEnd()));
        if (!field.hasFocus()) { x = y = e.length(); }
        e.replace(x, y, s);
        field.setSelection(Math.min(e.length(), x + s.length()));
    }

    void deleteBefore(int n) {
        Editable e = field.getText();
        int x = Math.max(0, Math.min(field.getSelectionStart(), field.getSelectionEnd()));
        int y = Math.max(0, Math.max(field.getSelectionStart(), field.getSelectionEnd()));
        if (!field.hasFocus()) { x = y = e.length(); }
        if (x != y) { e.delete(x, y); return; }
        if (x == 0) return;
        int from = Math.max(0, x - n);
        if (from > 0 && Character.isLowSurrogate(e.charAt(from))) from--;
        e.delete(from, x);
    }

    void deleteWords(int words) {
        Editable e = field.getText();
        int x = field.hasFocus() ? Math.max(0, field.getSelectionStart()) : e.length();
        int i = x;
        for (int w = 0; w < words && i > 0; w++) {
            while (i > 0 && Character.isWhitespace(e.charAt(i - 1))) i--;
            while (i > 0 && !Character.isWhitespace(e.charAt(i - 1))) i--;
        }
        if (i < x) e.delete(i, x);
    }

    void setShift(int s) {
        if (shift == s) return;
        shift = s;
        kv.setShift(s);
    }

    void setPage(int p) {
        if (p == page) return;
        page = p;
        if (shift != 2) shift = 0;
        rebuild("fade", 1);
    }

    void switchLang(int dir) {
        if (langs.size() < 2) return;
        int i = langs.indexOf(lang);
        lang = langs.get(((i < 0 ? 0 : i) + (dir >= 0 ? 1 : -1) + langs.size()) % langs.size());
        shift = 0;
        if (page != Key.P_NUM && page != Key.P_PHONE) page = Key.P_LETTERS;
        rebuild(Prefs.s(a, "layout_transition", "slide"), dir);
    }

    void quickAction(String id) {
        fb.key(Feedback.TOOLBAR);
        Editable e = field.getText();
        switch (id) {
            case "select_all": field.requestFocus(); field.selectAll(); break;
            case "delete_all": e.clear(); break;
            default: toolNote();
        }
    }

    void toolNote() {
        if (toolHint) return;
        toolHint = true;
        Sheets.toast(a, "الأدوات تشتغل في الكيبورد الحقيقي، هنا تشوف شكلها بس");
    }

    // ------------------------------------------------------------------ KeyView.Listener
    @Override public void onPress(Key k) {
        String ev;
        switch (k.type) {
            case Key.CHAR: ev = Feedback.KEYS; break;
            case Key.SPACE: ev = Feedback.SPACE; break;
            case Key.ENTER: ev = Feedback.ENTER; break;
            case Key.DEL: ev = Feedback.DELETE; break;
            default: ev = Feedback.FUNCTION;
        }
        fb.key(ev);
    }

    @Override public void onText(Key k, String text) {
        if (text == null || text.isEmpty() || text.charAt(0) == '\u0001') return;
        insert(text);
        if (shift == 1) setShift(0);
    }

    @Override public void onFunction(Key k) {
        switch (k.type) {
            case Key.SPACE: insert(" "); break;
            case Key.ENTER: insert("\n"); break;
            case Key.SHIFT: {
                long now = SystemClock.uptimeMillis();
                if (shift == 1 && now - lastShiftTap < 300) setShift(2);
                else setShift(shift == 0 ? 1 : 0);
                lastShiftTap = now;
                break;
            }
            case Key.MODE: setPage(k.target); break;
            case Key.GLOBE: case Key.LANG: switchLang(1); break;
            case Key.TASHKEEL: setPage(page == Key.P_TASHKEEL ? Key.P_LETTERS : Key.P_TASHKEEL); break;
            case Key.EMOJI: case Key.ACTION: case Key.DIGITS: toolNote(); break;
            default:
        }
    }

    @Override public boolean onLong(Key k) {
        if (k.type == Key.SHIFT) { setShift(2); return true; }
        if (k.type == Key.MODE && k.target == Key.P_SYM1 && page == Key.P_LETTERS) { page = Key.P_SYM1; rebuild(null, 0); return true; }
        return false;
    }

    @Override public String[] popupFor(Key k) { return null; }
    @Override public void onPopupShown() { fb.key(Feedback.LONG_PRESS); }
    @Override public void onDelete(int repeat) { deleteBefore(1); }
    @Override public void onDeleteSwipe(int words, boolean end, boolean commit) { if (commit && words > 0) deleteWords(words); }
    @Override public void onSpaceSwipe(int dir) { switchLang(dir); }

    @Override public void onCursor(int dx, int dy) {
        if (!field.hasFocus()) field.requestFocus();
        int len = field.getText().length();
        int p = Math.max(0, Math.min(len, field.getSelectionEnd() - dx));
        field.setSelection(p);
    }

    @Override public void onCursorMode(boolean on) { }
    @Override public void onGlideStart() { }
    @Override public void onGlide(float[] xs, float[] ys, int n) { }
    @Override public void onTwoFinger(int dir) { }

    @Override public void onMomentaryEnd(Key k) {
        if (k != null) onText(k, k.out);
        page = Key.P_LETTERS;
        rebuild(null, 0);
    }

    @Override public void onOneHand(int action) { }
    @Override public void onLayoutReady() { }
    @Override public void onSecretLang() { switchLang(1); }
    @Override public float touchBias(Key k) { return 1f; }

    // ------------------------------------------------------------------ TopBar.Listener (look only)
    @Override public void onSuggestion(TopBar.Sug s) { }
    @Override public void onSuggestionLong(TopBar.Sug s) { }
    @Override public void onTool(String id) { fb.key(Feedback.TOOLBAR); toolNote(); }
    @Override public void onMore() { fb.key(Feedback.TOOLBAR); toolNote(); }
    @Override public void onChip(int which) { }
    @Override public void onChipClose(int which) { }
    @Override public void onClipAction(int index) { }
    @Override public void onPanelBack() { }
    @Override public void onToolsReordered(List<String> ids) { }
    @Override public void onToolRemoved(String id) { }
    @Override public void onShowBar() { }
    @Override public void onBarPress() { }

    // ------------------------------------------------------------------ body
    /** Keyboard body: draws the theme background (rounded top corners kb_corners) behind the bar and the keys. */
    static final class Body extends LinearLayout {
        KTheme theme = new KTheme();
        float corner;
        private final RectF r = new RectF();

        Body(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), (int) (v.getHeight() + corner), corner); }
            });
            setClipToOutline(true);
        }

        void setLook(KTheme t, float cornerPx) {
            theme = t;
            corner = cornerPx;
            invalidateOutline();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            r.set(0, 0, getWidth(), getHeight());
            try { theme.drawBackground(getContext(), c, r, corner, SystemClock.uptimeMillis()); } catch (Throwable ignored) { }
            if (theme.animated()) postInvalidateOnAnimation();
        }
    }
}
