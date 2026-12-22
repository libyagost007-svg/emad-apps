package ly.emad.midad.kb;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Region;
import android.inputmethodservice.InputMethodService;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ly.emad.midad.Dict;
import ly.emad.midad.Emoji;
import ly.emad.midad.MidadIME;
import ly.emad.midad.Store;
import ly.emad.midad.Text;
import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.smart.AiCheck;
import ly.emad.midad.smart.ReadAloud;
import ly.emad.midad.smart.SmartBus;
import ly.emad.midad.smart.Translator;
import ly.emad.midad.smart.TypeSink;
import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** Everything the keyboard does while typing; implements core.Host for tools and smart. Owner: kb. */
public final class Keyboard implements Host, KeyView.Listener, TopBar.Listener, ToolsGrid.Listener {
    static final String DEFAULT_TOOLS = "ai,clipboard,emoji,translate,resize,settings";
    /** Prefs that never need a keyboard rebuild. */
    static final Set<String> IGNORE = new HashSet<>(Arrays.asList("kb_in_use_at", "cur_lang", "float_x", "float_y", "float_width", "emoji_counts",
            "key_design_edited", "theme_edited", "seen_new_themes", "layout_edit_landscape", "tools_theme_recent", "whats_new_version_seen", "requests_updated", "tr_from", "tr_to", "read_tr_to", "recent_emoji"));

    private final MidadIME ims;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final float d;
    private final long created = System.currentTimeMillis();
    private final Feedback fb;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener;
    private final ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::onClipChanged;

    // views
    private FrameLayout outer, keyArea, panelHost;
    private Parts.Card card;
    private Parts.DragStrip strip;
    private QuickBar quick;
    private QuickBar textMenu;   // surface: text selection menu (k:text_menu, two fingers held on space)
    private boolean pCursorLens = true;
    private Parts.ResizeLayer resizeLayer;
    private Parts.IosBar iosBar;
    private View gapView;
    private TopBar bar;
    private KeyView kv;
    private Overlay overlay;
    private View panel;
    private ToolsGrid grid;
    private String panelTitle;

    // state
    private KTheme theme = new KTheme();
    private List<String> langs = new ArrayList<>();
    private String lang = "ar";
    private int page = Key.P_LETTERS, shift, field = Layouts.F_TEXT;
    private long lastShiftTap, lastSpaceT;
    private final StringBuilder composing = new StringBuilder();
    private String prevWord, autoTarget;
    private String[] lastAutocorrect; // {original, replacement}
    private boolean passwordField, symbolTyped, autoSpace, pendingSpace, incognitoField, incognitoTool, noSuggest, multiLine, plainText, numberField;
    private int enterAction = EditorInfo.IME_ACTION_NONE;
    private int selStart = -1, selEnd = -1, candStart = -1, candEnd = -1;
    private long lastEditT;
    private String lastGlide;
    private List<String> glideAlts;
    private String smsCode, usedCode, clipText;
    private long clipT;
    private final StringBuilder deleted = new StringBuilder();
    private boolean showUndo, resizeMode, barShownTemp, hardwareBar, prefsDirty = true;
    private int resizeStartH;
    private String trigTool;
    // cross-area state: per-app profile, AI check offer, named texts, clipboard actions, typing panels
    private String appPkg;
    private String[] appBar;
    private int appDigits = -1;
    private String[] aiFix; // {original, fixed, label}
    private String[] clipActs = new String[0];
    private boolean sinkLayout;

    // prefs snapshot
    private boolean pSuggest, pAutocorrect, pAutocap, pDoubleSpace, pLearn, pNextWord, pEmojiSugg, pSmartPunct, pQuotes, pLiteral, pClipSuggest,
            pSmsCodes, pToolSuggest, pHideComposing, pShortcuts, pShortcutAuto, pFastDelete, pEnterEmoji, pDateStamps, pTime24, pDateArDigits,
            pIosLayout, pHardFollow, pSwipe1, pHamza;
    private int pCount;

    public Keyboard(MidadIME s) {
        ims = s;
        d = s.getResources().getDisplayMetrics().density;
        fb = new Feedback(s);
        Langs.enabled(s);
        prefListener = (sp, key) -> {
            if (key != null && IGNORE.contains(key)) return;
            prefsDirty = true;
            ui.removeCallbacks(refreshRun);
            ui.postDelayed(refreshRun, 120);
        };
        Prefs.get(s).registerOnSharedPreferenceChangeListener(prefListener);
        clipboard = s.getSystemService(ClipboardManager.class);
        if (clipboard != null) clipboard.addPrimaryClipChangedListener(clipListener);
        bg.execute(() -> { try { KTheme.current(s); } catch (Throwable ignored) { } }); // fonts and pictures off the main thread
        bg.execute(() -> { Store.dict(s, true); Store.dict(s, false); });
        bg.execute(() -> { try { Tools.start(s); } catch (Throwable ignored) { } }); // tools hook: screenshots into the clipboard history
        TypeSink.listener = () -> ui.post(this::syncSinkLayout);
    }

    private final Runnable refreshRun = this::refreshIfShown;

    private void refreshIfShown() { if (outer != null && ims.isInputViewShown()) refresh(); }

    public void destroy() {
        TypeSink.listener = null;
        Prefs.get(ims).unregisterOnSharedPreferenceChangeListener(prefListener);
        if (clipboard != null) clipboard.removePrimaryClipChangedListener(clipListener);
        fb.release();
        bg.shutdown();
    }

    // =================================================================== views
    public View createView() {
        Context c = ims;
        outer = new FrameLayout(c) {
            @Override protected void onMeasure(int ws, int hs) {
                if (floating()) {
                    int h = MeasureSpec.getSize(hs);
                    if (h <= 0) h = getResources().getDisplayMetrics().heightPixels;
                    super.onMeasure(ws, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                } else super.onMeasure(ws, hs);
            }
            @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
                super.onLayout(ch, l, t, r, b);
                if (floating()) placeFloating();
            }
        };
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        outer.setForceDarkAllowed(false);
        outer.setClipChildren(false);
        card = new Parts.Card(c);
        card.setClipChildren(false);
        strip = new Parts.DragStrip(c);
        strip.mover = new Parts.DragStrip.Mover() {
            @Override public void onMove(float dx, float dy, boolean end) { moveFloating(dx, dy, end); }
            @Override public void onResize(float dx, float dy, boolean end) { resizeFloating(dx, dy, end); }
        };
        card.addView(strip, new LinearLayout.LayoutParams(-1, (int) (22 * d)));
        quick = new QuickBar(c);
        quick.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        card.addView(quick, new LinearLayout.LayoutParams(-1, (int) (40 * d)));
        bar = new TopBar(c);
        bar.listener = this;
        card.addView(bar, new LinearLayout.LayoutParams(-1, (int) (46 * d)));
        textMenu = new QuickBar(c);
        textMenu.setVisibility(View.GONE);
        card.addView(textMenu, new LinearLayout.LayoutParams(-1, (int) (46 * d)));
        keyArea = new FrameLayout(c);
        kv = new KeyView(c);
        kv.setForceDarkAllowed(false);
        kv.listener = this;
        keyArea.addView(kv, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        panelHost = new SafeFrame(c);
        panelHost.setVisibility(View.GONE);
        keyArea.addView(panelHost, new FrameLayout.LayoutParams(-1, -1));
        resizeLayer = new Parts.ResizeLayer(c);
        resizeLayer.setVisibility(View.GONE);
        resizeLayer.sizer = new Parts.ResizeLayer.Sizer() {
            @Override public void onHeight(float dy, boolean end) { resizeHeight(dy, end); }
            @Override public void onDone() { setMode("resize", 0); }
        };
        keyArea.addView(resizeLayer, new FrameLayout.LayoutParams(-1, -1));
        card.addView(keyArea, new LinearLayout.LayoutParams(-1, -2));
        iosBar = new Parts.IosBar(c);
        iosBar.tap = this::onIosButton;
        card.addView(iosBar, new LinearLayout.LayoutParams(-1, -2));
        gapView = new View(c);
        card.addView(gapView, new LinearLayout.LayoutParams(-1, 0));
        outer.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        overlay = new Overlay(c);
        kv.overlay = overlay;
        outer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        prefsDirty = true;
        refresh();
        return outer;
    }

    private boolean floating() { return Prefs.b(ims, "floating_keyboard", false); }

    // =================================================================== prefs → views
    @Override public void refresh() {
        if (outer == null) return;
        Context c = ims;
        theme = KTheme.current(c);
        fb.reload();
        List<String> allLangs = Langs.enabled(c);
        langs = ly.emad.midad.app.Langs.cycle(c, allLangs); // app hook: «دمج اللغات» (merged languages are one keyboard)
        String cur = ly.emad.midad.app.Langs.head(c, allLangs, Prefs.s(c, "cur_lang", langs.get(0)));
        lang = langs.contains(cur) ? cur : langs.get(0);
        pSuggest = Prefs.b(c, "suggestions", true);
        pAutocorrect = Prefs.b(c, "autocorrect", false);
        pAutocap = Prefs.b(c, "autocap", true);
        pDoubleSpace = Prefs.b(c, "double_space", true);
        pLearn = Prefs.b(c, "learn", true);
        pNextWord = Prefs.b(c, "next_word", true);
        pEmojiSugg = Prefs.b(c, "emoji_sugg", true);
        pSmartPunct = Prefs.b(c, "smart_punct", true);
        pLiteral = Prefs.b(c, "literal_quotes", true);
        pClipSuggest = Prefs.b(c, "clip_suggest", true);
        pSmsCodes = Prefs.b(c, "sms_codes", true);
        pToolSuggest = Prefs.b(c, "tool_suggest", false);
        pHideComposing = Prefs.b(c, "hide_composing_line", false);
        pShortcuts = Prefs.b(c, "shortcuts_on", true);
        pShortcutAuto = Prefs.b(c, "shortcut_auto", false);
        pFastDelete = Prefs.b(c, "fast_delete", false);
        pEnterEmoji = Prefs.b(c, "enter_emoji", true);
        pDateStamps = Prefs.b(c, "date_stamps", true);
        pTime24 = Prefs.b(c, "time_24", false);
        pDateArDigits = Prefs.b(c, "date_ar_digits", false);
        pIosLayout = Prefs.b(c, "ios_layout", false);
        pHardFollow = Prefs.b(c, "hard_kb_language", true);
        pSwipe1 = Prefs.b(c, "swipe1_on", false);
        pHamza = Prefs.b(c, "hamza_fix", true);
        pCount = Prefs.i(c, "suggestion_count", 0);
        boolean fl = floating();
        boolean land = c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        float screenHdp = c.getResources().getDisplayMetrics().heightPixels / d;
        // ---- card + strip
        card.setLook(theme, Prefs.i(c, "kb_corners", 20) * d, fl);
        applyWindowBlur(fl);
        strip.theme = theme;
        strip.setVisibility(fl ? View.VISIBLE : View.GONE);
        // ---- key view geometry prefs
        int height = land && screenHdp < 500 ? Prefs.i(c, k("landscape_height"), 100) : Prefs.i(c, k("height"), 100);
        if (fl) height = Math.round(height * Prefs.i(c, "float_height", 100) / 100f);
        kv.setTheme(theme);
        kv.heightScale = height / 100f;
        kv.landscapeShort = land && screenHdp < 500;
        kv.rowGapPct = Prefs.i(c, "key_row_gap", 100) / 100f;
        kv.topPct = Prefs.i(c, "key_top_gap", 50) / 100f;
        kv.bottomPct = Prefs.i(c, "key_bottom_gap", 50) / 100f;
        kv.gapXPct = Prefs.i(c, "key_gap_x", 100) / 100f;
        kv.textScale = Prefs.i(c, k("text_scale"), 100) / 100f;
        kv.sidePadDp = Prefs.i(c, k("side_padding"), 0);
        kv.oneHanded = fl ? 0 : Prefs.i(c, k("one_handed"), 0);
        int split = Prefs.i(c, k("split_keyboard"), 0);
        kv.split = !fl && (split == 2 || (split == 1 && c.getResources().getConfiguration().screenWidthDp >= 600));
        kv.longPressMs = Prefs.i(c, "long_press", 300);
        kv.spaceSwipe = Prefs.i(c, "space_swipe", 1);
        kv.gesture = Prefs.b(c, "gesture", true) && !pSwipe1;
        kv.swipe1 = pSwipe1;
        kv.trail = Prefs.b(c, "gesture_trail", true);
        kv.deleteSwipe = Prefs.b(c, "delete_swipe", true);
        kv.showHints = Prefs.b(c, "show_hints", true);
        kv.iosLayout = pIosLayout;
        kv.labelFade = Prefs.b(c, "cursor_label_fade", true);
        kv.smartTouch = Prefs.b(c, "smart_touch", false);
        kv.bigLetters = Prefs.b(c, "big_letters", false);
        kv.keyBorders = Prefs.b(c, "key_borders", true);
        kv.keyRoundPct = Prefs.i(c, "key_round", 50);
        overlay.setTheme(theme);
        overlay.setSpeed(Prefs.i(c, "preview_speed", 1));
        overlay.setPopupMotion(Prefs.i(c, "popup_anim_speed", 100), Prefs.s(c, "popup_effect", "expand"));
        pCursorLens = Prefs.b(c, "cursor_lens", true);
        if (textMenu != null && textMenu.getVisibility() == View.VISIBLE) hideTextMenu();
        // ---- bar
        float tsize = Prefs.i(c, "toolbar_size", 100) / 100f;
        bar.clipFull = Prefs.b(c, "clip_full_bar", false); // tools hook: «عرض آخر نص منسوخ: كامل»
        bar.configure(theme, tsize, Prefs.b(c, "toolbar_mirror", false), Prefs.b(c, "toolbar_borders", true), Prefs.i(c, "toolbar_shape", 0),
                Prefs.b(c, "toolbar_animation", true), pCount, Prefs.i(c, "suggestion_text_scale", 100) / 100f, pLiteral,
                Prefs.b(c, "suggestion_contrast", true), Prefs.i(c, "suggestion_color", 0), Prefs.i(c, "suggestion_highlight_color", 0),
                Prefs.b(c, "bar_emoji_button", true));
        // ---- quick row
        boolean qr = Prefs.b(c, "quick_row", false);
        quick.setVisibility(qr ? View.VISIBLE : View.GONE);
        if (qr) {
            List<String> items;
            try { items = new ArrayList<>(Arrays.asList(Tools.quickRowItems(c))); }
            catch (Throwable e) { items = split(Prefs.s(c, "quick_row_items", "copy,paste,select_all,cut,delete_all,undo,redo")); }
            boolean qRtl = (android.text.TextUtils.getLayoutDirectionFromLocale(java.util.Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL)
                    ^ Prefs.b(c, "toolbar_mirror", false);
            quick.set(theme, items, tsize, qRtl, this::onQuick);
            ViewGroup.LayoutParams ql = quick.getLayoutParams();
            ql.height = QuickBar.rowHeight(d, tsize);
            quick.setLayoutParams(ql);
        }
        // ---- ios bar
        boolean ib = Prefs.b(c, "ios_bottom_bar", false) && !fl;
        iosBar.setVisibility(ib ? View.VISIBLE : View.GONE);
        iosBar.theme = theme;
        iosBar.left = Prefs.s(c, "ios_bar_left", "globe");
        iosBar.right = Prefs.s(c, "ios_bar_right", "voice");
        iosBar.invalidate();
        // ---- bottom gap
        ViewGroup.LayoutParams gl = gapView.getLayoutParams();
        gl.height = (int) (Prefs.i(c, k("bottom_gap"), 0) * d);
        gapView.setLayoutParams(gl);
        resizeLayer.theme = theme;
        // ---- floating layout params
        FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) card.getLayoutParams();
        if (fl) {
            int sw = c.getResources().getDisplayMetrics().widthPixels;
            int w = Prefs.i(c, "float_width", 0);
            if (w <= 0) w = (int) Math.min(0.86f * sw, 440 * d);
            cl.width = Math.min(w, sw);
            cl.gravity = Gravity.TOP | Gravity.LEFT;
        } else {
            cl.width = -1;
            cl.gravity = Gravity.BOTTOM;
            cl.leftMargin = cl.topMargin = 0;
            card.setTranslationX(0f); // leaving floating mode: the card goes back to the bottom
            card.setTranslationY(0f);
        }
        card.setLayoutParams(cl);
        prefsDirty = false;
        bg.execute(() -> { try { Tools.expandShortcut(ims, "\u0000"); } catch (Throwable ignored) { } }); // warms the shortcut cache off the main thread
        rebuild(null, 0);
        updateBar();
        outer.requestLayout();
    }

    /** «خلفية شفافة مع بلور»: the app behind the keyboard shows blurred (Android 12+, off in battery saver and when floating). */
    private void applyWindowBlur(boolean floating) {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        try {
            android.app.Dialog dlg = ims.getWindow();
            android.view.Window w = dlg == null ? null : dlg.getWindow();
            if (w == null) return;
            int radius = 0;
            if (theme.seeThrough && !floating && theme.behindBlur > 0) {
                android.os.PowerManager pm = ims.getSystemService(android.os.PowerManager.class);
                android.view.WindowManager wm = ims.getSystemService(android.view.WindowManager.class);
                boolean saver = pm != null && pm.isPowerSaveMode();
                boolean can = wm == null || wm.isCrossWindowBlurEnabled();
                if (!saver && can) radius = Math.round(theme.behindBlur * d);
            }
            w.setBackgroundBlurRadius(radius);
        } catch (Throwable ignored) { }
    }

    /** Landscape-apart pref variant (key_sideways) when it exists. */
    private String k(String key) {
        boolean land = ims.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (land && Prefs.b(ims, "landscape_apart", false) && Prefs.get(ims).contains(key + "_sideways")) return key + "_sideways";
        return key;
    }

    static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        if (s == null) return l;
        for (String p : s.split(",")) { p = p.trim(); if (!p.isEmpty() && !l.contains(p)) l.add(p); }
        return l;
    }

    // =================================================================== layout building
    private Layouts.Cfg cfg() {
        Layouts.Cfg c = new Layouts.Cfg();
        Context x = ims;
        c.lang = lang;
        c.page = page;
        c.field = field;
        c.layoutId = Langs.layoutFor(x, lang);
        c.design = Designs.current(x);
        c.pcDhalLetters = Prefs.b(x, "pc_dhal_letters", false);
        c.popupHint = Prefs.b(x, "popup_hint", false);
        c.symbolHints = Prefs.b(x, "symbol_hints", true); // kb hook: corner symbols on the Arabic letters (default on)
        c.numberRow = Prefs.b(x, "number_row", true);
        c.arDigits = Prefs.b(x, "ar_digits", false) && !(numberField && Prefs.b(x, "field_western_digits", true));
        if (appDigits == 0) c.numberRow = false;
        else if (appDigits == 1) { c.numberRow = true; c.arDigits = false; }
        else if (appDigits == 2) { c.numberRow = true; c.arDigits = !(numberField && Prefs.b(x, "field_western_digits", true)); }
        c.letterDigits = Prefs.b(x, "letter_digits", true);
        c.dateStamps = pDateStamps;
        c.emojiKey = Prefs.b(x, "emoji_key", true);
        boolean iosBarOn = Prefs.b(x, "ios_bottom_bar", false) && !floating();
        c.globe = !iosBarOn && (Prefs.b(x, "globe_key", false) || (langs.size() > 1 && Prefs.i(x, "space_swipe", 1) != 1));
        c.emojiWithGlobe = Prefs.b(x, "emoji_with_globe", false);
        c.tashkeelKey = Prefs.b(x, "tashkeel_key", false);
        c.iosLayout = pIosLayout;
        c.smallDelete = Prefs.b(x, "small_delete", false);
        c.rowDigitsSwitch = Prefs.b(x, "row_digits_switch", false);
        c.topRowEmoji = Prefs.b(x, "top_row_emoji", false);
        c.recentEmoji = c.topRowEmoji ? topRowEmoji(10) : null;
        c.deleteGap = ly.emad.midad.theme.Themes.deleteGap(x, lang) / 100f; // look hook: per-language gap
        if (kv != null) kv.textScale = ly.emad.midad.theme.Themes.textScale(x, lang, Prefs.i(x, k("text_scale"), 100)) / 100f; // look hook
        c.multiLang = langs.size() > 1;
        c.shift = shift;
        return c;
    }

    /** Recent emoji from the tools area (one store: recent_emoji / emoji_counts), or null. */
    String[] recentEmoji(int n) {
        try {
            List<String> l = Tools.recentEmoji(ims, n);
            return l == null || l.isEmpty() ? null : l.toArray(new String[0]);
        } catch (Throwable e) { return null; }
    }

    /** Emoji for the row above the letters (top_emoji_mode), or null. */
    String[] topRowEmoji(int n) {
        try {
            List<String> l = Tools.topRowEmoji(ims, n);
            return l == null || l.isEmpty() ? null : l.toArray(new String[0]);
        } catch (Throwable e) { return null; }
    }

    /** Rebuilds the current page. transition: null none, "fade" page change, or the language transition id. */
    private void rebuild(String transition, int dir) {
        if (kv == null) return;
        KLayout l = Layouts.build(cfg());
        kv.shift = shift;
        updateKeyLabels();
        kv.setLayout(l, transition, dir);
        scheduleTest();
    }

    private void updateKeyLabels() {
        String name = Langs.name(lang);
        kv.spaceLabel = Prefs.i(ims, "space_swipe", 1) == 1 && langs.size() > 1 ? "‹  " + name + "  ›" : name;
        kv.enterAccent = enterAction != EditorInfo.IME_ACTION_NONE && enterAction != EditorInfo.IME_ACTION_UNSPECIFIED;
        kv.enterIcon = enterIconFor(enterAction);
        kv.enterLabel = null;
        if (pIosLayout && kv.enterAccent && enterAction != EditorInfo.IME_ACTION_SEARCH) {
            boolean ar = Langs.arabicScript(lang);
            switch (enterAction) {
                case EditorInfo.IME_ACTION_GO: kv.enterLabel = ar ? "انتقال" : "go"; break;
                case EditorInfo.IME_ACTION_SEND: kv.enterLabel = ar ? "إرسال" : "send"; break;
                case EditorInfo.IME_ACTION_NEXT: kv.enterLabel = ar ? "التالي" : "next"; break;
                case EditorInfo.IME_ACTION_DONE: kv.enterLabel = ar ? "تم" : "done"; break;
                default:
            }
        }
    }

    static int enterIconFor(int a) {
        switch (a) {
            case EditorInfo.IME_ACTION_GO: case EditorInfo.IME_ACTION_NEXT: return Icons.GO;
            case EditorInfo.IME_ACTION_SEARCH: return Icons.SEARCH;
            case EditorInfo.IME_ACTION_SEND: return Icons.SEND;
            case EditorInfo.IME_ACTION_DONE: return Icons.DONE;
            case EditorInfo.IME_ACTION_PREVIOUS: return Icons.PREV;
            default: return Icons.RETURN;
        }
    }

    private void setPage(int p) {
        if (p == page) return;
        page = p;
        if (shift != 2) shift = 0;
        symbolTyped = false;
        rebuild("fade", 1);
        updateBar(); // look hook: the bar shows recent emoji over the symbols page (symbols_emoji)
    }

    private void setShift(int s) {
        if (shift == s) return;
        shift = s;
        kv.setShift(s);
        scheduleTest();
    }

    // =================================================================== input lifecycle
    public void startInput(EditorInfo info, boolean restarting) {
        if (!restarting) { composing.setLength(0); prevWord = null; lastAutocorrect = null; pendingSpace = false; autoSpace = false; }
        String pkg = info != null ? info.packageName : null;
        if (pkg != null && !pkg.equals(KTheme.targetPackage)) { KTheme.targetPackage = pkg; prefsDirty = true; }
        SmartBus.setHost(this);
        if (info != null && BankSwitch.maybeSwitch(ims, info.packageName, created)) return;
        if (info != null && !restarting) {
            Set<String> apps = null;
            try { apps = Prefs.get(ims).getStringSet("other_kb_apps", null); } catch (ClassCastException ignored) { }
            if (apps == null || !apps.contains(info.packageName)) BankSwitch.clear(ims);
        }
    }

    public void startInputView(EditorInfo info, boolean restarting) {
        if (outer == null) return;
        Prefs.put(ims, "kb_in_use_at", System.currentTimeMillis());
        applyProfile(info);
        if (prefsDirty) refresh();
        analyseField(info);
        if (!restarting) {
            closePanelNow();
            barShownTemp = false;
            resizeMode = false;
            resizeLayer.setVisibility(View.GONE);
        }
        selStart = info != null ? info.initialSelStart : -1;
        selEnd = info != null ? info.initialSelEnd : -1;
        int want = numberField ? (field == Layouts.F_PHONE ? Key.P_PHONE : Key.P_NUM) : Key.P_LETTERS;
        if (!restarting || page == Key.P_NUM || page == Key.P_PHONE || want != Key.P_LETTERS) page = want;
        shift = 0;
        autoCaps();
        rebuild(null, 0);
        findOtp();
        recentClipOnStart();
        updateBar();
        applyHardware();
    }

    /** Keyboard per app (tools' app profiles): toolbar, typing language and number row for the app being typed in. */
    private void applyProfile(EditorInfo info) {
        String pkg = info != null ? info.packageName : null;
        boolean changed = pkg == null ? appPkg != null : !pkg.equals(appPkg);
        appPkg = pkg;
        String[] bar0 = appBar; int dig0 = appDigits;
        appBar = null; appDigits = -1;
        if (pkg == null || pkg.equals(ims.getPackageName())) { if (bar0 != null || dig0 != -1) prefsDirty = true; return; }
        try {
            appBar = Tools.appToolbar(ims, pkg);
            appDigits = Tools.appDigits(ims, pkg);
            String l = changed ? Tools.appLang(ims, pkg) : null;
            if (l != null && !l.isEmpty() && Langs.known(l) && !l.equals(Prefs.s(ims, "cur_lang", null))) {
                List<String> en = Langs.enabled(ims);
                if (en.contains(l)) { Prefs.get(ims).edit().putString("cur_lang", l).apply(); prefsDirty = true; }
            }
        } catch (Throwable ignored) { }
        if (!Arrays.equals(bar0, appBar) || dig0 != appDigits) prefsDirty = true;
    }

    public void finishInputView() {
        if (kv != null) kv.cancelTouches();
        hideTextMenu();
        finishComposing();
        closePanelNow();
        barShownTemp = false;
    }

    public void finishInput() {
        composing.setLength(0);
        ui.removeCallbacks(aiCheckRun);
        AiCheck.cancel();
        aiFix = null;
        Translator.forgetInPlace();
        try { ReadAloud.stop(); } catch (Throwable ignored) { }
    }

    private void analyseField(EditorInfo info) {
        int type = info == null ? 0 : info.inputType;
        int cls = type & InputType.TYPE_MASK_CLASS, var = type & InputType.TYPE_MASK_VARIATION;
        numberField = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE;
        field = cls == InputType.TYPE_CLASS_PHONE ? Layouts.F_PHONE : cls == InputType.TYPE_CLASS_NUMBER ? Layouts.F_NUMBER : Layouts.F_TEXT;
        boolean password = false;
        if (cls == InputType.TYPE_CLASS_TEXT) {
            if (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) field = Layouts.F_EMAIL;
            else if (var == InputType.TYPE_TEXT_VARIATION_URI) field = Layouts.F_URL;
            password = var == InputType.TYPE_TEXT_VARIATION_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        if (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD) password = true;
        boolean noLearn = info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        passwordField = password;
        incognitoField = password || noLearn;
        noSuggest = password || cls != InputType.TYPE_CLASS_TEXT || (type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 && (type & InputType.TYPE_TEXT_FLAG_AUTO_CORRECT) == 0
                || field == Layouts.F_EMAIL || field == Layouts.F_URL;
        if (cls == 0) noSuggest = true;
        multiLine = (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        plainText = cls == InputType.TYPE_CLASS_TEXT && !password && field == Layouts.F_TEXT
                && var != InputType.TYPE_TEXT_VARIATION_FILTER;
        int opts = info == null ? 0 : info.imeOptions;
        enterAction = (opts & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? EditorInfo.IME_ACTION_NONE : opts & EditorInfo.IME_MASK_ACTION;
        kv.keyPopup = Prefs.b(ims, "key_popup", true) && !incognito();
        if (!Prefs.b(ims, "suggestions", true)) noSuggest = true;
    }

    public void updateSelection(int ns, int ne, int cs, int ce) {
        boolean moved = ns != selStart || ne != selEnd;
        selStart = ns; selEnd = ne; candStart = cs; candEnd = ce;
        if (moved && overlay != null && overlay.lensOn()) { updateLens(); scheduleTest(); }
        if (!moved || swipeBase >= 0) return;
        boolean ours = SystemClock.uptimeMillis() - lastEditT < 350;
        boolean inconsistent = composing.length() > 0 && cs != -1 && (ce != ns || ne != ns);
        if (ours && !inconsistent) return;
        // the cursor was moved by the user (tap in the text, app edit)
        if (composing.length() > 0 && (cs == -1 || ce != ns || ne != ns)) {
            composing.setLength(0);
            InputConnection ic = ic();
            if (ic != null) ic.finishComposingText();
        }
        pendingSpace = false; autoSpace = false; lastAutocorrect = null; lastGlide = null; glideAlts = null;
        if (composing.length() == 0) {
            autoCaps();
            ui.removeCallbacks(sugRun);
            ui.postDelayed(sugRun, 40);
        }
    }

    private final Runnable sugRun = this::updateBar;

    // =================================================================== hardware keyboard
    private boolean hardware() {
        Configuration c = ims.getResources().getConfiguration();
        if (android.provider.Settings.Secure.getInt(ims.getContentResolver(), "show_ime_with_hard_keyboard", 0) == 1) return false;
        return c.keyboard != Configuration.KEYBOARD_NOKEYS && c.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO;
    }

    public boolean evaluateShown(boolean sup) {
        if (!hardware()) return true;
        if (!Prefs.b(ims, "hard_kb_hide", true)) return true;
        return Prefs.b(ims, "hard_kb_bar", true);
    }

    private void applyHardware() {
        hardwareBar = hardware() && Prefs.b(ims, "hard_kb_hide", true) && Prefs.b(ims, "hard_kb_bar", true);
        keyArea.setVisibility(hardwareBar && !panelOpen() ? View.GONE : View.VISIBLE);
    }

    public void configChanged() { prefsDirty = true; if (outer != null) { refresh(); applyHardware(); } }

    static final String HW_KEYS = "qwertyuiop[]asdfghjkl;'zxcvbnm,./`";
    static final String HW_AR = "ضصثقفغعهخحجدشسيبلاتنمكطئءؤرلاىةوزظذ";

    public boolean hardKey(int code, KeyEvent e) {
        String hw = ly.emad.midad.app.HwShortcuts.match(ims, code, e); // app hook: «اختصارات الكيبورد الخارجي»
        if (hw != null) { hwShortcut(hw); return true; }
        if (!pHardFollow || e == null) return false;
        if (e.isCtrlPressed() && code == KeyEvent.KEYCODE_SPACE) { switchLang(1); return true; }
        if (!Langs.arabicScript(lang) || !"ar".equals(lang)) return false;
        if (e.isCtrlPressed() || e.isAltPressed() || e.isMetaPressed()) return false;
        int uc = e.getUnicodeChar(0);
        if (uc <= 0) return false;
        char ch = Character.toLowerCase((char) uc);
        int i = HW_KEYS.indexOf(ch);
        if (i < 0) return false;
        String out = hwArabic(i, e.isShiftPressed());
        if (out == null) return false;
        InputConnection ic = ic();
        if (ic == null) return false;
        finishComposing();
        ic.commitText(out, 1);
        return true;
    }

    /** Runs an external-keyboard shortcut (ids from app.HwShortcuts, lower case). */
    private void hwShortcut(String id) {
        switch (id) {
            case "switch_language": switchLang(1); return;
            case "copy": case "cut": case "paste": case "select_all": case "select_word": case "copy_word": case "cut_word": case "undo": case "redo":
                runAction(id); return;
            default: finishComposing(); openTool(id);
        }
    }

    private static String hwArabic(int i, boolean shifted) {
        String[] plain = {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د", "ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط",
                "ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ", "ذ"};
        if (!shifted) return i < plain.length ? plain[i] : null;
        String sh = Layouts.PC_SHIFT.get(plain[i]);
        return sh != null ? sh : plain[i];
    }

    // =================================================================== insets / floating
    public void computeInsets(InputMethodService.Insets out) {
        if (outer == null) return;
        if (!floating()) {
            // the window is as tall as the screen (room for key previews above the keys); only the keyboard card is
            // content and touchable, so the app above stays usable and resizes to the keyboard's top
            if (card == null || card.getHeight() <= 0 || outer.getHeight() <= 0) return;
            int[] loc = new int[2];
            card.getLocationInWindow(loc);
            int top = Math.max(0, loc[1]);
            out.contentTopInsets = top;
            out.visibleTopInsets = top;
            out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
            out.touchableRegion.set(0, top, outer.getWidth(), outer.getHeight());
            return;
        }
        int[] loc = new int[2];
        card.getLocationInWindow(loc);
        int h = outer.getHeight();
        out.contentTopInsets = h;
        out.visibleTopInsets = h;
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
        out.touchableRegion.set(loc[0], loc[1], loc[0] + card.getWidth(), loc[1] + card.getHeight());
    }

    private void placeFloating() {
        int W = outer.getWidth(), H = outer.getHeight();
        int cw = card.getWidth(), ch = card.getHeight();
        if (W <= 0 || cw <= 0) return;
        float fx = Prefs.f(ims, "float_x", 0.5f), fy = Prefs.f(ims, "float_y", 1f);
        int x = Math.round(fx * Math.max(0, W - cw)), y = Math.round(fy * Math.max(0, H - ch));
        card.setTranslationX(x - card.getLeft());
        card.setTranslationY(y - card.getTop());
    }

    private void moveFloating(float dx, float dy, boolean end) {
        int W = outer.getWidth(), H = outer.getHeight(), cw = card.getWidth(), ch = card.getHeight();
        float x = card.getLeft() + card.getTranslationX() + dx, y = card.getTop() + card.getTranslationY() + dy;
        x = Math.max(0, Math.min(W - cw, x)); y = Math.max(0, Math.min(H - ch, y));
        card.setTranslationX(x - card.getLeft()); card.setTranslationY(y - card.getTop());
        if (end) {
            Prefs.put(ims, "float_x", W > cw ? x / (W - cw) : 0.5f);
            Prefs.put(ims, "float_y", H > ch ? y / (H - ch) : 1f);
        }
    }

    private float resizeAccW, resizeAccH;

    private void resizeFloating(float dx, float dy, boolean end) {
        resizeAccW += dx; resizeAccH += dy;
        int sw = ims.getResources().getDisplayMetrics().widthPixels;
        if (end || Math.abs(resizeAccW) > 6 * d || Math.abs(resizeAccH) > 6 * d) {
            int w = card.getWidth() + Math.round(resizeAccW);
            w = Math.max((int) (240 * d), Math.min(sw, w));
            int fh = Prefs.i(ims, "float_height", 100);
            fh = Math.max(70, Math.min(140, fh - Math.round(resizeAccH / (2.6f * d))));
            resizeAccW = resizeAccH = 0;
            FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) card.getLayoutParams();
            cl.width = w;
            card.setLayoutParams(cl);
            if (end) { Prefs.put(ims, "float_width", w); Prefs.put(ims, "float_height", fh); }
            else {
                int base = Prefs.i(ims, k("height"), 100);
                kv.heightScale = base * fh / 10000f;
                kv.relayout();
                kv.requestLayout();
            }
        }
    }

    private void resizeHeight(float dy, boolean end) {
        if (resizeStartH == 0) resizeStartH = Prefs.i(ims, k("height"), 100);
        float rowsH = kv.getHeight();
        float pct = kv.heightScale * 100f;
        pct -= dy / Math.max(1f, rowsH) * pct;
        pct = Math.max(70, Math.min(140, pct));
        kv.heightScale = pct / 100f;
        kv.relayout();
        kv.requestLayout();
        if (end) { Prefs.put(ims, k("height"), Math.round(pct)); resizeStartH = 0; }
    }

    // =================================================================== typing
    private boolean wordChar(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (!Text.isWordChar(s.charAt(i)) && s.charAt(i) != '\u200C') return false;
        return !Character.isDigit(s.charAt(0)) || composing.length() > 0;
    }

    @Override public void onText(Key k, String text) {
        if (text == null) return;
        if (Overlay.EMOJI_ITEM.equals(text)) { openTool("emoji"); return; }
        if (shift > 0 && page == Key.P_LETTERS && !Langs.arabicScript(lang) && k != null && k.type == Key.CHAR) text = text.toUpperCase(Locale.ROOT);
        if (text.startsWith("\u0001")) { stamp(text); return; }
        TypeSink.Target sink = TypeSink.current();
        if (sink != null && panel != null) {
            try { sink.type(text); } catch (Throwable e) { TypeSink.clear(sink); }
            if (page == Key.P_TASHKEEL) setPage(Key.P_LETTERS);
            if (shift == 1) setShift(0);
            return;
        }
        typed();
        if (lastGlide != null) { lastGlide = null; glideAlts = null; }
        InputConnection ic = ic();
        if (ic == null) return;
        if (text.codePointAt(0) >= 0x2190 && !wordChar(text) && !incognito()) { // an emoji typed from a key: remembered in recents
            final String em = text;
            bg.execute(() -> { try { Tools.onClip(this, em); } catch (Throwable ignored) { } });
        }
        boolean letterPage = page == Key.P_LETTERS || page == Key.P_TASHKEEL;
        lastAutocorrect = null;
        deleted.setLength(0);
        showUndo = false;
        if (!noSuggest && letterPage && wordChar(text)) {
            if (pendingSpace) { finishComposing(); ic.commitText(" ", 1); lastEditT = SystemClock.uptimeMillis(); }
            pendingSpace = false; autoSpace = false;
            composing.append(text);
            lastEnd = k != null && k.end != null && !k.end.isEmpty() ? new String[]{text, k.end} : null;
            setComposing(ic);
        } else {
            boolean punct = text.length() == 1 && ".,?!،؟:;؛".indexOf(text.charAt(0)) >= 0;
            finishComposing();
            if (punct && pSmartPunct && (autoSpace || pendingSpace)) {
                if (autoSpace) {
                    CharSequence b = ic.getTextBeforeCursor(1, 0);
                    if (b != null && b.length() == 1 && b.charAt(0) == ' ') ic.deleteSurroundingText(1, 0);
                }
                ic.commitText(text + " ", 1);
                autoSpace = true; pendingSpace = false;
            } else {
                if (pendingSpace && wordChar(text)) ic.commitText(" ", 1);
                pendingSpace = false; autoSpace = false;
                ic.commitText(text, 1);
            }
            lastEditT = SystemClock.uptimeMillis();
        }
        if (page == Key.P_SYM1 || page == Key.P_SYM2) symbolTyped = true;
        if (page == Key.P_TASHKEEL) setPage(Key.P_LETTERS);
        if (shift == 1) setShift(0);
        autoCaps();
        updateBar();
    }

    private void setComposing(InputConnection ic) {
        CharSequence s = pHideComposing ? new SpannableString(composing) : composing.toString();
        ic.setComposingText(s, 1);
        lastEditT = SystemClock.uptimeMillis();
    }

    /** Commits the composing word (optionally with auto-correct) and learns it. */
    private void finishComposing() { finishWord(false); }

    /** Key typed last in the word that has an end-of-word letter (design): {typed, end}. */
    private String[] lastEnd;

    private void finishWord(boolean bySpace) {
        if (composing.length() == 0) return;
        InputConnection ic = ic();
        String typed = composing.toString();
        String fin = typed;
        if (bySpace && autoTarget != null && !autoTarget.equals(typed)) {
            fin = autoTarget;
            lastAutocorrect = new String[]{typed, fin, "ac"}; // smart hook: "ac" = an auto-correction (not a shortcut), counted when undone
            fb.key(Feedback.AUTOCORRECT);
        }
        boolean expanded = false;
        if (bySpace && Tools.shortcutAutoReplace(ims)) {
            String ph = Tools.expandShortcut(ims, typed);
            if (ph != null) { fin = ph; expanded = true; lastAutocorrect = new String[]{typed, ph}; } // delete right after brings «typed» back
        }
        if (!expanded && lastEnd != null && fin.equals(typed) && fin.endsWith(lastEnd[0]))
            fin = fin.substring(0, fin.length() - lastEnd[0].length()) + lastEnd[1]; // design: the key's letter at the end of a word
        lastEnd = null;
        composing.setLength(0);
        String out = expanded ? fin : deco(fin);
        if (ic != null) { ic.commitText(out, 1); lastEditT = SystemClock.uptimeMillis(); }
        if (!expanded) learn(fin);
        prevWord = fin;
    }

    /** Live zakhrafa: the finished word passes through the chosen decoration (never in password, e-mail or URL fields). */
    private String deco(String w) {
        if (w == null || w.isEmpty() || passwordField || field == Layouts.F_EMAIL || field == Layouts.F_URL || numberField) return w;
        try { return Tools.decoActive(ims) ? Tools.decorate(ims, w) : w; } catch (Throwable e) { return w; }
    }

    private void learn(String w) {
        if (!pLearn || incognito() || w == null || w.isEmpty()) return;
        String l = lang;
        if (!"ar".equals(l) && !"en".equals(l)) return;
        try { Store.get(ims).learn(ims, "ar".equals(l), w, prevWord); } catch (Throwable ignored) { }
    }

    private void stamp(String what) {
        char kind = Key.STAMP_TIME.equals(what) ? 't' : Key.STAMP_HIJRI.equals(what) ? 'h' : 'd';
        String s = null;
        try { s = Tools.dateStamp(ims, kind); } catch (Throwable ignored) { }
        if (s == null || s.isEmpty()) {
            s = new SimpleDateFormat(kind == 't' ? (pTime24 ? "HH:mm" : "h:mm a") : "d/M/yyyy", Locale.ROOT).format(new Date());
            if (pDateArDigits) s = Text.arabicDigits(s);
        }
        commit(s);
    }

    private void autoCaps() {
        if (Langs.arabicScript(lang) || page != Key.P_LETTERS) return;
        if (shift == 2) return;
        boolean on = false;
        if (pAutocap && plainText && composing.length() == 0) {
            InputConnection ic = ic();
            if (ic != null) {
                CharSequence b = ic.getTextBeforeCursor(3, 0);
                if (b == null || b.length() == 0) on = true;
                else {
                    String s = b.toString();
                    char last = s.charAt(s.length() - 1);
                    if (last == '\n') on = true;
                    else if (last == ' ' && s.length() >= 2 && ".!?؟".indexOf(s.charAt(s.length() - 2)) >= 0) on = true;
                    else if (s.trim().isEmpty() && s.length() < 3 && selStart <= s.length()) on = true;
                }
            }
        }
        setShift(on ? 1 : 0);
    }

    /** Any key that edits the app field: forgets the in-place translation undo, cancels a pending AI check and re-arms it. */
    private void typed() {
        Translator.forgetInPlace();
        AiCheck.cancel();
        if (aiFix != null) aiFix = null;
        ui.removeCallbacks(aiCheckRun);
        if (Prefs.b(ims, "ai_auto_check", false) && !incognito() && !passwordField) ui.postDelayed(aiCheckRun, 2000);
    }

    private final Runnable aiCheckRun = this::aiCheckNow;

    private void aiCheckNow() {
        if (outer == null || !ims.isInputViewShown() || panel != null || composing.length() > 0) return;
        try {
            AiCheck.onPause(this, (original, fixed, label) -> { aiFix = new String[]{original, fixed, label}; updateBar(); });
        } catch (Throwable ignored) { }
    }

    private void space() {
        TypeSink.Target sink = TypeSink.current();
        if (sink != null && panel != null) { try { sink.type(" "); } catch (Throwable e) { TypeSink.clear(sink); } return; }
        typed();
        InputConnection ic = ic();
        if (ic == null) return;
        long now = SystemClock.uptimeMillis();
        if (pDoubleSpace && plainText && composing.length() == 0 && now - lastSpaceT < 900 && !numberField) {
            CharSequence b = ic.getTextBeforeCursor(2, 0);
            if (b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
                ic.deleteSurroundingText(1, 0);
                ic.commitText(". ", 1);
                lastSpaceT = 0;
                lastEditT = SystemClock.uptimeMillis();
                autoCaps();
                updateBar();
                return;
            }
        }
        lastSpaceT = now;
        if (pendingSpace) { pendingSpace = false; autoSpace = false; ic.commitText(" ", 1); lastEditT = SystemClock.uptimeMillis(); lastGlide = null; glideAlts = null; afterSpace(); return; }
        ic.beginBatchEdit();
        finishWord(true);
        ic.commitText(" ", 1);
        ic.endBatchEdit();
        lastEditT = SystemClock.uptimeMillis();
        autoSpace = false;
        afterSpace();
    }

    private void afterSpace() {
        if (symbolTyped && (page == Key.P_SYM1 || page == Key.P_SYM2)) setPage(Key.P_LETTERS);
        autoCaps();
        updateBar();
    }

    private void enter() {
        TypeSink.Target sink = TypeSink.current();
        if (sink != null && panel != null) {
            boolean handled;
            try { handled = sink.enter(); } catch (Throwable e) { handled = false; }
            if (handled) return;
        }
        typed();
        InputConnection ic = ic();
        if (ic == null) return;
        finishComposing();
        pendingSpace = false;
        if (enterAction != EditorInfo.IME_ACTION_NONE && enterAction != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(enterAction);
        else if (multiLine) ic.commitText("\n", 1);
        else ims.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        lastEditT = SystemClock.uptimeMillis();
        autoCaps();
        updateBar();
    }

    // ------------------------------------------------------------------- delete
    @Override public void onDelete(int repeat) {
        TypeSink.Target sink = TypeSink.current();
        if (sink != null && panel != null) {
            if (repeat > 0) fb.key(Feedback.DELETE_REPEAT);
            try { sink.delete(); } catch (Throwable e) { TypeSink.clear(sink); }
            return;
        }
        InputConnection ic = ic();
        if (ic == null) return;
        if (repeat > 0) fb.key(Feedback.DELETE_REPEAT);
        // delete right after a long-press-Enter translation brings the original back
        if (repeat == 0 && composing.length() == 0) {
            boolean undone = false;
            try { undone = Translator.undoInPlace(this); } catch (Throwable ignored) { }
            if (undone) { lastEditT = SystemClock.uptimeMillis(); updateBar(); return; }
        }
        typed();
        pendingSpace = false;
        if (repeat == 0 && lastAutocorrect != null) {
            CharSequence b = ic.getTextBeforeCursor(lastAutocorrect[1].length() + 1, 0);
            if (b != null && b.toString().equals(lastAutocorrect[1] + " ")) {
                ic.deleteSurroundingText(b.length(), 0);
                ic.commitText(lastAutocorrect[0], 1);
                // smart hook: the second undo of the same word puts it in «كلمات ما يلمسهاش»
                if (lastAutocorrect.length > 2 && !incognito()) {
                    String back = lastAutocorrect[0];
                    try { if (Store.restored(ims, back)) toast("«" + back + "» زدتها لكلمات ما يلمسهاش، ما عاد نصلّحها"); } catch (Throwable ignored) { }
                }
                lastAutocorrect = null;
                lastEditT = SystemClock.uptimeMillis();
                updateBar();
                return;
            }
        }
        lastAutocorrect = null;
        boolean words = repeat >= (pFastDelete ? 8 : 22);
        if (composing.length() > 0) {
            if (words) composing.setLength(0);
            else composing.setLength(composing.length() - lastGraphemeLen(composing));
            if (composing.length() == 0) { ic.commitText("", 1); }
            else setComposing(ic);
            lastEditT = SystemClock.uptimeMillis();
            autoCaps();
            updateBar();
            return;
        }
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) { ic.commitText("", 1); lastEditT = SystemClock.uptimeMillis(); updateBar(); return; }
        CharSequence b = ic.getTextBeforeCursor(words ? 64 : 16, 0);
        if (b == null || b.length() == 0) { ims.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return; }
        int n = words ? Actions.wordBack(b) : lastGraphemeLen(b);
        if (n <= 0) n = 1;
        if (repeat > 0) { deleted.insert(0, b.subSequence(b.length() - n, b.length())); if (deleted.length() >= 12) showUndo = !Prefs.b(ims, "hide_delete_undo", false); }
        ic.deleteSurroundingText(n, 0);
        lastEditT = SystemClock.uptimeMillis();
        autoCaps();
        updateBar();
    }

    static int lastGraphemeLen(CharSequence s) {
        if (s.length() == 0) return 0;
        String str = s.toString();
        BreakIterator bi = BreakIterator.getCharacterInstance();
        bi.setText(str);
        int end = bi.last();
        int start = bi.previous();
        if (start == BreakIterator.DONE) return Character.charCount(str.codePointBefore(str.length()));
        return end - start;
    }

    private int swipeBase = -1;
    private String swipeText;

    @Override public void onDeleteSwipe(int words, boolean end, boolean commit) {
        InputConnection ic = ic();
        if (ic == null) return;
        if (swipeBase < 0) {
            finishComposing();
            CharSequence b = ic.getTextBeforeCursor(400, 0);
            swipeText = b == null ? "" : b.toString();
            swipeBase = selStart >= 0 ? selStart : swipeText.length();
        }
        if (!end) {
            int len = 0;
            for (int i = 0; i < words && len < swipeText.length(); i++) len += Actions.wordBack(swipeText.substring(0, swipeText.length() - len));
            lastEditT = SystemClock.uptimeMillis();
            ic.setSelection(swipeBase - len, swipeBase);
            fb.key(Feedback.WORD_DELETE);
            return;
        }
        if (commit) {
            CharSequence sel = ic.getSelectedText(0);
            if (sel != null && sel.length() > 0) {
                deleted.setLength(0); deleted.append(sel);
                showUndo = !Prefs.b(ims, "hide_delete_undo", false);
                ic.commitText("", 1);
            }
        } else ic.setSelection(swipeBase, swipeBase);
        swipeBase = -1;
        swipeText = null;
        lastEditT = SystemClock.uptimeMillis();
        autoCaps();
        updateBar();
    }

    // ------------------------------------------------------------------- functions
    @Override public void onPress(Key k) {
        if (textMenu != null && textMenu.getVisibility() == View.VISIBLE) hideTextMenu();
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

    @Override public void onFunction(Key k) {
        switch (k.type) {
            case Key.SPACE: space(); break;
            case Key.ENTER: enter(); break;
            case Key.SHIFT: {
                long now = SystemClock.uptimeMillis();
                if (shift == 1 && now - lastShiftTap < 300) setShift(2);
                else setShift(shift == 0 ? 1 : 0);
                lastShiftTap = now;
                break;
            }
            case Key.MODE: finishComposing(); setPage(k.target); break;
            case Key.EMOJI: finishComposing(); openTool("emoji"); break;
            case Key.GLOBE: case Key.LANG: switchLang(1); break;
            case Key.DIGITS: Prefs.put(ims, "ar_digits", !Prefs.b(ims, "ar_digits", false)); break;
            case Key.TASHKEEL: setPage(page == Key.P_TASHKEEL ? Key.P_LETTERS : Key.P_TASHKEEL); break;
            case Key.ACTION: runCommand(k.action); break;
            default:
        }
        scheduleTest();
    }

    @Override public boolean onLong(Key k) {
        if (k.lng != null) { runCommand(k.lng); return true; }
        switch (k.type) {
            case Key.GLOBE: case Key.LANG: picker(); return true;
            case Key.EMOJI: finishComposing(); openTool("emoji"); return true;
            case Key.SHIFT: setShift(2); return true;
            case Key.ENTER:
                if (!enterTranslate()) return false;
                finishComposing();
                try { Translator.translateLineInPlace(this); } catch (Throwable e) { toast("تعذّرت الترجمة"); }
                return true;
            case Key.MODE:
                if (k.target == Key.P_SYM1 && page == Key.P_LETTERS) { finishComposing(); page = Key.P_SYM1; rebuild(null, 0); scheduleTest(); return true; }
                return false;
            default: return false;
        }
    }

    /** Runs a command of a designed key (kb.Commands ids). */
    private void runCommand(String cmd) {
        if (cmd == null) return;
        finishComposing();
        switch (cmd) {
            case "k:lang": switchLang(1); return;
            case "k:symbols": setPage(Key.P_SYM1); return;
            case "k:numpad": setPage(Key.P_NUMPAD); return; // kb hook: number pad / symbol pages on long press
            case "k:syms": setPage(Key.P_SYMS); return;
            case "k:picker": picker(); return;
            case "k:text_menu": case "text_menu": toggleTextMenu(); return;
            case "d:date": stamp(Key.STAMP_DATE); return;
            case "d:hijri": stamp(Key.STAMP_HIJRI); return;
            case "d:time": stamp(Key.STAMP_TIME); return;
            case "c:select": Commands.run(this, "select_word"); return;
            default: Commands.run(this, cmd);
        }
    }

    @Override public void onMomentaryEnd(Key k) {
        if (k != null) onText(k, k.out);
        page = Key.P_LETTERS;
        rebuild(null, 0);
    }

    private boolean enterTranslate() {
        return Prefs.b(ims, "enter_translate", false) && !incognito() && !passwordField && TypeSink.current() == null;
    }

    @Override public String[] popupFor(Key k) {
        if (k.type == Key.ENTER && enterTranslate()) return null; // long-press Enter translates the line instead
        if (k.type == Key.ENTER && pEnterEmoji && !incognito()) {
            try { return ly.emad.midad.tools.EmojiBar.enterEmoji(ims); } catch (Throwable e) { // look hook: enter_emoji_source
                String[] r = recentEmoji(5);
                return r != null ? r : new String[]{"😂", "❤️", "👍", "🙏", "😍"};
            }
        }
        return null;
    }

    @Override public void onPopupShown() { fb.key(Feedback.LONG_PRESS); }

    @Override public void onSpaceSwipe(int dir) { switchLang(dir); }

    private boolean cursorStarted;

    @Override public void onCursor(int dx, int dy) {
        if (!cursorStarted) { finishComposing(); cursorStarted = true; }
        int n = Math.abs(dx);
        for (int i = 0; i < n; i++) ims.sendDownUpKeyEvents(dx > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
        int m = Math.abs(dy);
        for (int i = 0; i < m; i++) ims.sendDownUpKeyEvents(dy > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
        if (overlay != null && overlay.lensOn()) { updateLens(); scheduleTest(); }
    }

    @Override public void onCursorMode(boolean on) {
        cursorStarted = false;
        if (on) {
            finishComposing();
            hideTextMenu();
            if (pCursorLens && overlay != null && !passwordField) { updateLens(); fb.key(Feedback.LONG_PRESS); }
        } else {
            if (overlay != null) overlay.hideLens();
            autoCaps(); updateBar();
        }
        scheduleTest();
    }

    // ---- surface: space-bar cursor lens and word jumps
    /** Fast drag on the space bar: whole words, n > 0 = visually to the right. Sent as arrow keys, like the char steps. */
    @Override public void onCursorWord(int n) {
        if (!cursorStarted) { finishComposing(); cursorStarted = true; }
        InputConnection ic = ic();
        if (ic == null || n == 0) return;
        CharSequence b = ic.getTextBeforeCursor(400, 0), a = ic.getTextAfterCursor(400, 0);
        String before = b == null ? "" : b.toString(), after = a == null ? "" : a.toString();
        // right arrow moves backwards in a right-to-left line
        boolean back = (n > 0) == lineRtl(before, after);
        String full = before + after;
        int pos = before.length(), total = 0;
        for (int i = 0; i < Math.abs(n); i++) {
            int k = back ? Actions.wordBack(full.substring(0, pos)) : wordForward(full, pos);
            if (k <= 0) break;
            pos += back ? -k : k;
            total += k;
        }
        for (int i = 0; i < total; i++) ims.sendDownUpKeyEvents(n > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
        if (overlay != null && overlay.lensOn()) { updateLens(); scheduleTest(); }
    }

    /** Chars from pos to the end of the next word (spaces first, then the word). */
    static int wordForward(CharSequence s, int pos) {
        int i = pos, n = s.length();
        while (i < n && Character.isWhitespace(s.charAt(i))) i++;
        if (i < n && !Actions.isWord(s.charAt(i))) i++;
        else while (i < n && Actions.isWord(s.charAt(i))) i++;
        return i - pos;
    }

    /** Direction of the line around the cursor: its first strong character (like a text field), else the keyboard language. */
    private boolean lineRtl(String before, String after) {
        int st = before.lastIndexOf('\n') + 1;
        int en = after.indexOf('\n');
        String line = before.substring(st) + (en < 0 ? after : after.substring(0, en));
        for (int i = 0; i < line.length(); i++) {
            byte dir = Character.getDirectionality(line.charAt(i));
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
            if (dir == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
        }
        return Langs.arabicScript(lang);
    }

    private int lensChars = 40;

    private void updateLens() {
        InputConnection ic = ic();
        if (ic == null || overlay == null) return;
        CharSequence b = ic.getTextBeforeCursor(lensChars, 0), a = ic.getTextAfterCursor(lensChars, 0), sel = ic.getSelectedText(0);
        String before = (b == null ? "" : b.toString()) + (sel == null ? "" : sel.toString());
        String after = a == null ? "" : a.toString();
        overlay.showLens(before, after, lineRtl(before, after));
    }

    // ---- surface: text selection menu
    static final String[] TEXT_MENU = {"select_all", "select_word", "copy", "cut", "paste", "copy_all", "x:close"};
    static final String[] TEXT_MENU_LABELS = {"تحديد الكل", "تحديد كلمة", "نسخ", "قص", "لصق", "نسخ الكل", ""};

    @Override public void onTextMenu() { finishComposing(); showTextMenu(); }

    private void toggleTextMenu() {
        if (textMenu != null && textMenu.getVisibility() == View.VISIBLE) hideTextMenu(); else showTextMenu();
    }

    private void showTextMenu() {
        if (textMenu == null) return;
        if (panelOpen()) closePanelNow();
        fb.key(Feedback.LONG_PRESS);
        float tsize = Prefs.i(ims, "toolbar_size", 100) / 100f;
        boolean rtl = (android.text.TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL)
                ^ Prefs.b(ims, "toolbar_mirror", false);
        textMenu.set(theme, Arrays.asList(TEXT_MENU), TEXT_MENU_LABELS, tsize, rtl, this::onTextMenuItem);
        ViewGroup.LayoutParams lp = textMenu.getLayoutParams();
        int h = Math.max(bar.getLayoutParams().height, QuickBar.rowHeight(d, tsize));
        if (lp.height != h) { lp.height = h; textMenu.setLayoutParams(lp); }
        textMenu.scrollTo(0, 0);
        bar.setVisibility(View.GONE);
        textMenu.setVisibility(View.VISIBLE);
        scheduleTest();
    }

    private void hideTextMenu() {
        if (textMenu == null || textMenu.getVisibility() != View.VISIBLE) return;
        textMenu.setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        scheduleTest();
    }

    private void onTextMenuItem(String id) {
        fb.key(Feedback.TOOLBAR);
        if ("x:close".equals(id)) { hideTextMenu(); return; }
        finishComposing();
        Actions.run(ims, ic(), id);
        // after selecting, the menu stays for copy / cut; the other items close it
        if (!"select_all".equals(id) && !"select_word".equals(id)) hideTextMenu();
        updateBar();
        scheduleTest();
    }

    @Override public void onTwoFinger(int dir) {
        String key;
        if (dir >= 4) {
            key = new String[]{"swipe1_up", "swipe1_down", "swipe1_right", "swipe1_left"}[dir - 4];
            String def = dir == 7 ? "delete_word" : "none";
            runAction(Prefs.s(ims, key, def));
            return;
        }
        key = new String[]{"swipe2_up", "swipe2_down", "swipe2_right", "swipe2_left"}[dir];
        String def = dir == 0 ? "select_all" : dir == 1 ? "copy" : "none";
        runAction(Prefs.s(ims, key, def));
    }

    private void runAction(String id) {
        if (id == null || "none".equals(id)) return;
        if ("hide".equals(id)) { ims.hideSelf(); return; }
        finishComposing();
        Actions.run(ims, ic(), id);
        updateBar();
    }

    private void onQuick(String id) {
        fb.key(Feedback.TOOLBAR);
        finishComposing();
        try { Tools.runQuick(id, this); }
        catch (Throwable e) { if (id.startsWith("t:")) openTool(id.substring(2)); else runAction(id); }
        updateBar();
    }

    @Override public void onOneHand(int action) {
        int cur = Prefs.i(ims, k("one_handed"), 0);
        setMode("one_handed", action == 0 ? (cur == 1 ? 2 : 1) : 0);
    }

    @Override public void onSecretLang() { switchLang(1); }

    @Override public float touchBias(Key k) {
        if (composing.length() == 0) return 1f;
        Dict dict = Store.loaded(lang) ? Store.dictFor(ims, lang) : null;
        if (dict == null) return 1f;
        String p = Dict.norm(composing + k.out);
        return 0.15f + (float) Math.log(2 + dict.prefixCount(p));
    }

    // ------------------------------------------------------------------- glide
    @Override public void onGlideStart() { finishComposing(); if (overlay != null) overlay.hidePreviewNow(); }

    @Override public void onGlide(float[] xs, float[] ys, int n) {
        final Key[] keys = kv.letterKeys();
        final String l = lang;
        final float unit = kv.unit();
        final boolean arabic = Langs.arabicScript(l);
        final boolean caps = shift > 0;
        bg.execute(() -> {
            Dict dict = Store.dictFor(ims, l);
            List<String> res = Glide.decode(keys, xs, ys, n, dict, arabic, unit, 6);
            ui.post(() -> glideResult(res, caps));
        });
    }

    private void glideResult(List<String> res, boolean caps) {
        if (res == null || res.isEmpty()) return;
        InputConnection ic = ic();
        if (ic == null) return;
        List<String> r = new ArrayList<>();
        for (String w : res) r.add(caps ? cap(w) : w);
        String w = r.get(0);
        CharSequence b = ic.getTextBeforeCursor(1, 0);
        if (pendingSpace || (b != null && b.length() == 1 && Text.isWordChar(b.charAt(0)))) ic.commitText(" ", 1);
        typed();
        ic.commitText(w, 1);
        lastEditT = SystemClock.uptimeMillis();
        learn(w);
        prevWord = w;
        lastGlide = w;
        glideAlts = r;
        pendingSpace = true;
        autoSpace = false;
        if (shift == 1) setShift(0);
        updateBar();
    }

    static String cap(String w) { return w.isEmpty() ? w : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1); }

    // =================================================================== language
    private void switchLang(int dir) {
        if (langs.size() < 2) return;
        finishComposing();
        int i = langs.indexOf(lang);
        lang = langs.get(((i < 0 ? 0 : i) + (dir >= 0 ? 1 : -1) + langs.size()) % langs.size());
        Prefs.get(ims).edit().putString("cur_lang", lang).apply();
        prefsDirty = false;
        ui.removeCallbacks(refreshRun);
        shift = 0;
        if (page != Key.P_NUM && page != Key.P_PHONE) page = Key.P_LETTERS;
        String tr = Prefs.s(ims, "layout_transition", "slide");
        int trSpeed = Math.max(25, Math.min(400, Prefs.i(ims, "layout_transition_speed", 100))); // surface: speed %, 100 = as designed
        kv.nextTransitionScale = 100f / trSpeed;
        rebuild("none".equals(tr) ? null : tr, dir);
        autoCaps();
        updateBar();
    }

    private void picker() {
        InputMethodManager imm = ims.getSystemService(InputMethodManager.class);
        if (imm != null) imm.showInputMethodPicker();
    }

    private void onIosButton(String id, boolean longPress) {
        fb.key(Feedback.TOOLBAR);
        if ("globe".equals(id)) { if (longPress) picker(); else switchLang(1); return; }
        if (longPress) return;
        openTool(id);
    }

    // =================================================================== suggestions / bar
    private void updateBar() {
        if (bar == null) return;
        boolean hidden = Prefs.b(ims, "toolbar_hidden", false) && !barShownTemp;
        boolean keepSug = Prefs.b(ims, "bar_keep_suggestions", false);
        List<TopBar.Sug> list;
        try { list = noSuggest || incognitoTool ? new ArrayList<>() : buildSuggestions(); }
        catch (Throwable e) { list = new ArrayList<>(); }
        if (composing.length() == 0 && (lastGlide == null || glideAlts == null)) {
            try { extraOffers(list); } catch (Throwable ignored) { }
        }
        bar.setTools(toolbarTools(), toggledTools());
        bar.setGridOpen(grid != null && panel == grid);
        boolean clipOn = pClipSuggest && clipText != null && System.currentTimeMillis() - clipT < 5 * 60_000L && !incognito();
        bar.setChips(smsCode, clipOn ? clipText : null, showUndo);
        String[] labels = new String[0], icons = new String[0];
        if (clipOn && clipActs.length > 0) {
            int n = Math.min(2, clipActs.length);
            labels = new String[n]; icons = new String[n];
            for (int i = 0; i < n; i++) {
                try { labels[i] = Tools.clipActionLabel(clipActs[i]); icons[i] = Tools.clipActionIcon(clipActs[i]); }
                catch (Throwable e) { labels[i] = clipActs[i]; icons[i] = "link"; }
            }
        }
        bar.setClipActions(labels, icons);
        int mode;
        if (panelOpen() && panel != grid) mode = TopBar.PANEL;
        else if (!list.isEmpty()) mode = TopBar.SUGG;
        else mode = TopBar.TOOLS;
        if (hidden && !(keepSug && mode == TopBar.SUGG) && mode != TopBar.PANEL) mode = TopBar.HANDLE;
        bar.setSuggestions(list);
        bar.setMode(mode);
        bar.setPanelTitle(panelTitle);
        int h = mode == TopBar.HANDLE ? (int) (16 * d) : bar.barHeight();
        ViewGroup.LayoutParams lp = bar.getLayoutParams();
        if (lp.height != h) { lp.height = h; bar.setLayoutParams(lp); }
        scheduleTest();
    }

    /** Offers that show in the bar when no word is being typed: the AI check fix and Keyboard Pass in login fields. */
    private void extraOffers(List<TopBar.Sug> out) {
        if (aiFix != null) {
            TopBar.Sug s = new TopBar.Sug(aiFix[1]);
            s.label = aiFix[2]; s.aiFix = true; s.highlight = true;
            out.add(0, s);
        }
        if (loginField() && Prefs.b(ims, "vault_suggest", true) && !incognitoTool) {
            boolean has;
            try { has = ly.emad.midad.smart.Vault.file(ims).exists(); } catch (Throwable e) { has = false; }
            if (has) {
                TopBar.Sug s = new TopBar.Sug(Tools.label("passwords"));
                s.tool = "passwords"; s.highlight = true;
                out.add(0, s);
            }
        }
        // look hook: recent emoji over the symbols page (symbols_emoji) / ×3 ×5 ×7 after an emoji (emoji_repeat)
        try { if (!passwordField) ly.emad.midad.tools.EmojiBar.offers(this, out, page == Key.P_SYM1 || page == Key.P_SYM2); } catch (Throwable ignored) { }
    }

    /** Password fields and user-name / e-mail fields of a sign-in form. */
    private boolean loginField() {
        EditorInfo ei = editor();
        if (ei == null) return false;
        if (passwordField || SmartBus.isPassword(ei)) return true;
        int var = ei.inputType & InputType.TYPE_MASK_VARIATION, cls = ei.inputType & InputType.TYPE_MASK_CLASS;
        if (cls != InputType.TYPE_CLASS_TEXT) return false;
        if (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) return true;
        String hint = (ei.hintText == null ? "" : ei.hintText.toString()) + " " + (ei.fieldName == null ? "" : ei.fieldName);
        hint = hint.toLowerCase(Locale.ROOT);
        for (String w : new String[]{"user", "login", "email", "e-mail", "username", "مستخدم", "بريد", "إيميل", "ايميل", "الدخول"}) if (hint.contains(w)) return true;
        return false;
    }

    /** A dhikr or surah typed by its name («آية الكرسي»): the whole text is offered first in the bar (pref athkar_suggest). */
    private TopBar.Sug namedOffer(String word) {
        if (!Prefs.b(ims, "athkar_suggest", true) || !Langs.arabicScript(lang)) return null;
        InputConnection ic = ic();
        CharSequence bc = ic == null ? null : ic.getTextBeforeCursor(60, 0);
        String before = bc == null ? word : bc.toString();
        if (!before.endsWith(word)) before = before + word;
        int nl = before.lastIndexOf('\n');
        if (nl >= 0) before = before.substring(nl + 1);
        int end = before.length();
        // word starts, newest first: starts[0] = the word being typed
        List<Integer> starts = new ArrayList<>();
        int i = end;
        while (starts.size() < 4 && i > 0) {
            while (i > 0 && before.charAt(i - 1) == ' ') i--;
            if (i == 0) break;
            while (i > 0 && before.charAt(i - 1) != ' ') i--;
            starts.add(i);
        }
        for (int k = starts.size() - 1; k >= 0; k--) { // longest phrase first
            int st = starts.get(k);
            String phrase = before.substring(st, end).trim().replaceAll(" +", " ");
            String text = Tools.namedText(ims, phrase);
            if (text != null && !text.isEmpty() && !text.equals(phrase)) {
                TopBar.Sug s = new TopBar.Sug(text);
                s.label = phrase + " …";
                s.phrase = true; s.highlight = true;
                s.replaceBefore = Math.max(0, end - st - word.length());
                return s;
            }
        }
        return null;
    }

    private List<TopBar.Sug> buildSuggestions() {
        List<TopBar.Sug> out = new ArrayList<>();
        String word = composing.toString();
        autoTarget = null;
        trigTool = null;
        if (glideAlts != null && lastGlide != null && word.isEmpty()) {
            for (int i = 0; i < glideAlts.size(); i++) {
                TopBar.Sug s = new TopBar.Sug(glideAlts.get(i));
                s.highlight = i == 0;
                out.add(s);
            }
            return out;
        }
        Dict dict = Store.loaded(lang) ? Store.dictFor(ims, lang) : null;
        if (word.isEmpty()) {
            if (pNextWord && dict != null && prevWord != null && page == Key.P_LETTERS) {
                for (String w : dict.suggest("", prevWord, 5)) out.add(new TopBar.Sug(w));
            }
            return out;
        }
        // tool trigger words
        if (pToolSuggest) {
            String t = toolTrigger(word);
            if (t != null) {
                TopBar.Sug s = new TopBar.Sug(Tools.label(t));
                s.tool = t; s.highlight = true;
                out.add(s);
                trigTool = t;
            }
        }
        TopBar.Sug named = null;
        try { named = namedOffer(word); } catch (Throwable ignored) { }
        if (named != null) out.add(named);
        // shortcut phrase (shown first in the accent colour; tap writes it)
        if (pShortcuts) {
            String ph = Tools.expandShortcut(ims, word);
            if (ph != null) { TopBar.Sug s = new TopBar.Sug(ph); s.highlight = true; s.phrase = true; out.add(s); }
        }
        List<String> sug = dict != null ? dict.suggest(word, prevWord, pCount > 0 ? pCount + 2 : 20) : new ArrayList<>();
        boolean upper = Character.isUpperCase(word.codePointAt(0));
        boolean allUpper = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT)) && !word.equals(word.toLowerCase(Locale.ROOT));
        List<String> words = new ArrayList<>();
        for (String w : sug) {
            String x = allUpper ? w.toUpperCase(Locale.ROOT) : upper ? cap(w) : w;
            if (!words.contains(x)) words.add(x);
        }
        // auto-correct target
        if (pAutocorrect && dict != null && !incognito()) {
            boolean known = dict.contains(word) || dict.keepAsTyped(word); // smart hook: Libyan / learned / protected words stay as typed
            if (!known) {
                String c = "en".equals(lang) ? dict.correction(word) : "ar".equals(lang) ? dict.correctionAr(word) : null; // smart hook: Arabic typos
                if (c == null && "ar".equals(lang) && pHamza && !words.isEmpty() && Dict.loose(words.get(0)).equals(Dict.loose(word))) c = words.get(0);
                if (c != null) {
                    c = allUpper ? c.toUpperCase(Locale.ROOT) : upper ? cap(c) : c;
                    autoTarget = c;
                    words.remove(c);
                    words.add(0, c);
                }
            }
        }
        // spelling fix offered as a suggestion even when auto-correct is off
        if (autoTarget == null && dict != null && "en".equals(lang) && !incognito()) {
            String c = dict.correction(word);
            if (c != null) {
                c = allUpper ? c.toUpperCase(Locale.ROOT) : upper ? cap(c) : c;
                words.remove(c);
                words.add(0, c);
            }
        }
        boolean typedListed = false;
        for (String w : words) if (w.equals(word)) typedListed = true;
        // the literal typed word (in «») first unless it is the best suggestion
        if (!words.isEmpty() && words.get(0).equals(word)) {
            TopBar.Sug s = new TopBar.Sug(word);
            s.typed = false;
            out.add(s);
            words.remove(0);
        } else {
            TopBar.Sug s = new TopBar.Sug(word);
            s.typed = pLiteral;
            out.add(s);
            words.remove(word);
        }
        int emojiAt = -1;
        String emo = pEmojiSugg ? Emoji.forWord(word) : null;
        for (String w : words) {
            TopBar.Sug s = new TopBar.Sug(w);
            if (w.equals(autoTarget)) s.highlight = true;
            out.add(s);
            if (out.size() >= 20) break;
        }
        if (emo != null) { TopBar.Sug s = new TopBar.Sug(emo); s.emoji = true; out.add(Math.min(out.size(), 2), s); }
        if (pCount > 0) {
            // fixed count: best first (centre), typed word last when it is not among the first N-1
            List<TopBar.Sug> fixed = new ArrayList<>();
            TopBar.Sug typed = null;
            for (TopBar.Sug s : out) if (s.typed) typed = s; else fixed.add(s);
            while (fixed.size() > pCount - (typed != null ? 1 : 0)) fixed.remove(fixed.size() - 1);
            if (typed != null) fixed.add(typed);
            return fixed;
        }
        return out;
    }

    private String toolTrigger(String word) {
        String s = Prefs.s(ims, "tool_triggers", null);
        String lw = word.toLowerCase(Locale.ROOT);
        if (s == null) return "ai".equals(lw) ? "ai" : null;
        for (String e : s.split("\u0002")) {
            int i = e.indexOf('\u0001');
            if (i <= 0) continue;
            if (e.substring(0, i).toLowerCase(Locale.ROOT).equals(lw)) {
                String t = e.substring(i + 1);
                return t.startsWith("t:") ? t.substring(2) : t;
            }
        }
        return null;
    }

    List<String> toolbarTools() {
        if (appBar != null && appBar.length > 0) {
            List<String> l = new ArrayList<>();
            for (String id : appBar) { String x = id.startsWith("t:") ? id.substring(2) : id; if (!x.isEmpty() && !l.contains(x)) l.add(x); }
            return l;
        }
        List<String> l = split(Prefs.s(ims, "toolbar_tools", DEFAULT_TOOLS));
        Set<String> hidden = new HashSet<>(split(Prefs.s(ims, "hidden_tools", "")));
        l.removeAll(hidden);
        return l;
    }

    Set<String> toggledTools() {
        Set<String> s = new HashSet<>();
        for (String id : Tools.IDS) { try { if (Tools.isOn(id, this)) s.add(id); } catch (Throwable ignored) { } }
        if (incognito()) s.add("incognito");
        if (resizeMode) s.add("resize");
        return s;
    }

    @Override public void onSuggestion(TopBar.Sug s) {
        fb.key(Feedback.TOOLBAR);
        try { if (ly.emad.midad.tools.EmojiBar.onTap(this, s)) { updateBar(); return; } } catch (Throwable ignored) { } // look hook
        InputConnection ic = ic();
        if (ic == null) return;
        if (s.aiFix && aiFix != null) {
            String[] f = aiFix;
            aiFix = null;
            boolean ok = false;
            try { ok = AiCheck.apply(this, f[0], f[1]); } catch (Throwable ignored) { }
            if (!ok) toast("تغيّر النص، فلم يُطبّق التصحيح");
            lastEditT = SystemClock.uptimeMillis();
            updateBar();
            return;
        }
        if (s.tool != null) {
            // remove the trigger word and open the tool
            if (composing.length() > 0) { composing.setLength(0); ic.commitText("", 1); }
            openTool(s.tool);
            updateBar();
            return;
        }
        if (s.phrase) {
            ic.beginBatchEdit();
            if (composing.length() > 0) { composing.setLength(0); ic.setComposingText("", 1); }
            if (s.replaceBefore > 0) ic.deleteSurroundingText(s.replaceBefore, 0);
            else if (pendingSpace) ic.commitText(" ", 1);
            ic.commitText(s.word + " ", 1);
            ic.endBatchEdit();
            lastEditT = SystemClock.uptimeMillis();
            prevWord = null;
            autoSpace = true; pendingSpace = false;
            lastGlide = null; glideAlts = null;
            if (shift == 1) setShift(0);
            autoCaps();
            updateBar();
            return;
        }
        if (lastGlide != null && glideAlts != null && composing.length() == 0) {
            CharSequence b = ic.getTextBeforeCursor(lastGlide.length(), 0);
            if (b != null && b.toString().equals(lastGlide)) ic.deleteSurroundingText(lastGlide.length(), 0);
            ic.commitText(s.word, 1);
            lastGlide = s.word;
            prevWord = s.word;
            lastEditT = SystemClock.uptimeMillis();
            updateBar();
            return;
        }
        String w = s.word;
        boolean emoji = s.emoji;
        ic.beginBatchEdit();
        if (composing.length() > 0) {
            String typed = composing.toString();
            composing.setLength(0);
            if (emoji) { ic.commitText(deco(typed) + " " + w, 1); learn(typed); prevWord = typed; recordEmoji(w); }
            else {
                ic.commitText(deco(w), 1); learn(w); prevWord = w;
                if (pLearn && !incognito()) try { Store.picked(ims, lang, typed, w); } catch (Throwable ignored) { } // smart hook: first letters → this word
            }
        } else {
            if (pendingSpace) ic.commitText(" ", 1);
            ic.commitText(emoji ? w : deco(w), 1);
            if (!emoji) { learn(w); prevWord = w; } else recordEmoji(w);
        }
        ic.commitText(" ", 1);
        ic.endBatchEdit();
        lastEditT = SystemClock.uptimeMillis();
        autoSpace = true;
        pendingSpace = false;
        lastGlide = null; glideAlts = null;
        if (shift == 1) setShift(0);
        autoCaps();
        updateBar();
    }

    @Override public void onSuggestionLong(TopBar.Sug s) {
        if (s.typed || (composing.length() > 0 && s.word.equals(composing.toString()))) {
            Store.get(ims).addWord(ims, s.word);
            toast("أضيفت «" + s.word + "» إلى القاموس");
        } else if (!s.emoji && !s.phrase && !s.aiFix && s.tool == null && s.label == null) { // smart hook: long-press forgets a learned word
            boolean gone = false;
            try { gone = Store.forgetSuggestion(ims, lang, s.word); } catch (Throwable ignored) { }
            toast(gone ? "مسحت «" + s.word + "» من الكلمات المتعلّمة" : "«" + s.word + "» من القاموس الأساسي، ما تنمسحش");
            updateBar();
        }
    }

    @Override public void onTool(String id) {
        fb.key(Feedback.TOOLBAR);
        if (panel == grid && grid != null) closePanel();
        finishComposing();
        openTool(id);
        updateBar();
    }

    @Override public void onMore() {
        fb.key(Feedback.TOOLBAR);
        if (grid != null && panel == grid) { closePanel(); return; }
        // while suggestions cover the bar its tools are out of sight, so «كل الأدوات» lists them too
        List<String> on = bar != null && bar.mode() != TopBar.TOOLS ? new ArrayList<>() : toolbarTools();
        Set<String> hidden = new HashSet<>(split(Prefs.s(ims, "hidden_tools", "")));
        List<String> ids = new ArrayList<>();
        for (String id : Tools.IDS) if (!on.contains(id) && !hidden.contains(id) && !("decorate".equals(id) && !Prefs.b(ims, "deco_enabled", false))) ids.add(id);
        grid = new ToolsGrid(ims, theme, ids, toggledTools(), this);
        grid.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleTest());
        showPanel(grid, "كل الأدوات");
    }

    @Override public void onGridTool(String id) { fb.key(Feedback.TOOLBAR); closePanelNow(); openTool(id); updateBar(); }

    @Override public void onGridAdd(String id) {
        List<String> l = toolbarTools();
        if (!l.contains(id)) l.add(id);
        Prefs.put(ims, "toolbar_tools", Langs.join(l));
        toast("أُضيفت «" + Tools.label(id) + "» إلى الشريط");
        closePanelNow();
        onMore();
    }

    @Override public void onChip(int which) {
        fb.key(Feedback.TOOLBAR);
        InputConnection ic = ic();
        if (ic == null) return;
        if (which == TopBar.CHIP_SMS && smsCode != null) { finishComposing(); ic.commitText(smsCode, 1); usedCode = smsCode; smsCode = null; }
        else if (which == TopBar.CHIP_CLIP && clipText != null) {
            finishComposing(); ic.commitText(clipText, 1);
            final String pasted = clipText; bg.execute(() -> Tools.onClipPasted(ims, pasted)); // [tools] «آخر نسخ» drops into the list once pasted
            clipText = null; clipActs = new String[0];
        }
        else if (which == TopBar.CHIP_UNDO && deleted.length() > 0) { finishComposing(); ic.commitText(deleted.toString(), 1); deleted.setLength(0); showUndo = false; }
        lastEditT = SystemClock.uptimeMillis();
        updateBar();
    }

    @Override public void onClipAction(int index) {
        fb.key(Feedback.TOOLBAR);
        if (clipText == null || index < 0 || index >= clipActs.length) return;
        String a = clipActs[index], text = clipText;
        finishComposing();
        try {
            if ("unlock".equals(a)) Tools.openSecret(this, text);
            else Tools.runClipAction(a, text, this);
        } catch (Throwable e) { toast("تعذّر تنفيذ «" + Tools.clipActionLabel(a) + "»"); }
        updateBar();
    }

    private void recordEmoji(String e) {
        if (incognito() || e == null) return;
        try { Tools.recordEmoji(ims, e); } catch (Throwable ignored) { }
    }

    @Override public void onChipClose(int which) {
        if (which == TopBar.CHIP_SMS) { usedCode = smsCode; smsCode = null; } else { clipText = null; clipActs = new String[0]; }
        updateBar();
    }

    @Override public void onPanelBack() { fb.key(Feedback.TOOLBAR); closePanel(); }

    @Override public void onToolsReordered(List<String> ids) {
        List<String> all = new ArrayList<>(ids);
        Prefs.put(ims, "toolbar_tools", Langs.join(all));
    }

    @Override public void onToolRemoved(String id) {
        List<String> l = toolbarTools();
        l.remove(id);
        Prefs.put(ims, "toolbar_tools", Langs.join(l));
        toast("نُقلت «" + Tools.label(id) + "» إلى زر ⋯");
    }

    @Override public void onShowBar() { barShownTemp = true; updateBar(); }

    @Override public void onBarPress() { }

    // =================================================================== clipboard / otp
    private void onClipChanged() {
        if (clipboard == null) return;
        try {
            ClipData cd = clipboard.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return;
            ClipDescription desc = cd.getDescription();
            boolean sensitive = desc != null && desc.getExtras() != null && desc.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false);
            CharSequence t = cd.getItemAt(0).coerceToText(ims);
            if (t == null || t.length() == 0) return;
            if (!incognito() && !sensitive) { final CharSequence ct = t; bg.execute(() -> { try { Tools.onClip(this, ct); } catch (Throwable ignored) { } }); }
            if (sensitive) return;
            String s = t.toString();
            String code = s.trim().matches("\\d{4,8}") ? s.trim() : null;
            if (code != null && pSmsCodes) { smsCode = code; }
            else {
                clipText = s; clipT = System.currentTimeMillis();
                String[] acts;
                try { acts = Tools.clipActions(s); } catch (Throwable e) { acts = null; }
                clipActs = acts == null ? new String[0] : acts;
            }
            if (ims.isInputViewShown()) updateBar();
        } catch (Throwable ignored) { }
    }

    /** A text copied in the last minutes while the keyboard was not running still gets its chip (clip timestamp). */
    private void recentClipOnStart() {
        if (clipText != null || clipboard == null || !pClipSuggest || incognito()) return;
        try {
            ClipData cd = clipboard.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return;
            ClipDescription desc = cd.getDescription();
            long at = desc == null ? 0 : desc.getTimestamp();
            if (at <= 0 || System.currentTimeMillis() - at > 5 * 60_000L || at <= clipT) return;
            if (desc.getExtras() != null && desc.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return;
            CharSequence t = cd.getItemAt(0).coerceToText(ims);
            if (t == null || t.toString().trim().isEmpty()) return;
            String str = t.toString();
            if (str.trim().matches("\\d{4,8}")) return;
            clipText = str; clipT = at;
            String[] acts = Tools.clipActions(str);
            clipActs = acts == null ? new String[0] : acts;
        } catch (Throwable ignored) { }
    }

    /** Recent verification code from SMS (READ_SMS) — SMS User Consent needs Play services, which we do not use. */
    private void findOtp() {
        if (!pSmsCodes || incognitoTool) return;
        if (ims.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return;
        bg.execute(() -> {
            String code = null;
            try (Cursor c = ims.getContentResolver().query(Uri.parse("content://sms/inbox"), new String[]{"body", "date"}, "date>?",
                    new String[]{String.valueOf(System.currentTimeMillis() - 10 * 60_000L)}, "date DESC")) {
                while (c != null && c.moveToNext() && code == null) code = Text.otp(c.getString(0));
            } catch (Throwable ignored) { }
            final String found = code;
            ui.post(() -> {
                if (found != null && !found.equals(usedCode)) { smsCode = found; updateBar(); }
            });
        });
    }

    /** Holds the open panel: an error while a panel measures, lays out, draws or handles a touch closes it with a message
     *  instead of crashing the keyboard. */
    private final class SafeFrame extends FrameLayout {
        private boolean failing;
        SafeFrame(Context c) { super(c); }
        private void fail(Throwable e) {
            android.util.Log.w("midad", "panel", e);
            if (failing) return;
            failing = true;
            ui.post(() -> {
                String t = panelTitle;
                try { closePanelNow(); updateBar(); } catch (Throwable ignored) { }
                toast(t != null ? "تعذّر عرض «" + t + "»" : "تعذّر عرض الأداة");
                failing = false;
            });
        }
        @Override protected void onMeasure(int w, int h) {
            try {
                // panels take exactly the height of the keys (like the original), not the height of their content
                if (!sinkLayout && kv != null) {
                    int kh = kv.getMeasuredHeight();
                    if (kh <= 0) { kv.measure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); kh = kv.getMeasuredHeight(); }
                    if (kh > 0) h = MeasureSpec.makeMeasureSpec(kh, MeasureSpec.EXACTLY);
                }
                super.onMeasure(w, h);
            }
            catch (Throwable e) { setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)); fail(e); }
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            try { super.onLayout(ch, l, t, r, b); } catch (Throwable e) { fail(e); }
        }
        @Override protected void dispatchDraw(android.graphics.Canvas c) {
            int sc = c.getSaveCount();
            try { super.dispatchDraw(c); } catch (Throwable e) { try { c.restoreToCount(sc); } catch (Throwable ignored) { } fail(e); }
        }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
            try { return super.dispatchTouchEvent(ev); } catch (Throwable e) { fail(e); return true; }
        }
    }

    /** Opens a tool; a failing tool shows a short message instead of taking the keyboard down. */
    private void openTool(String id) {
        if (id == null) return;
        try {
            Tools.open(id, this);
        } catch (Throwable e) {
            android.util.Log.w("midad", "tool " + id, e);
            try { if (panel != null && panel != grid) closePanelNow(); } catch (Throwable ignored) { }
            toast("تعذّر فتح «" + Tools.label(id) + "»");
        }
    }

    // =================================================================== Host
    @Override public Context ctx() { return ims; }
    @Override public InputConnection ic() { return ims.getCurrentInputConnection(); }
    @Override public EditorInfo editor() { return ims.getCurrentInputEditorInfo(); }
    @Override public KTheme theme() { return theme; }

    @Override public void commit(CharSequence s) {
        InputConnection ic = ic();
        if (ic == null || s == null) return;
        finishComposing();
        if (pendingSpace && s.length() > 0 && Text.isWordChar(s.charAt(0))) ic.commitText(" ", 1);
        pendingSpace = false; autoSpace = false;
        ic.commitText(s, 1);
        lastEditT = SystemClock.uptimeMillis();
        autoCaps();
        updateBar();
    }

    @Override public void deleteBefore(int chars) {
        InputConnection ic = ic();
        if (ic == null) return;
        finishComposing();
        ic.deleteSurroundingText(chars, 0);
        updateBar();
    }

    @Override public void sendKey(int keyCode) { finishComposing(); ims.sendDownUpKeyEvents(keyCode); }

    @Override public void showPanel(View v, String title) {
        if (v == null) return;
        hideTextMenu();
        finishComposing();
        kv.cancelTouches();
        boolean anim = Prefs.b(ims, "panel_animation", true);
        if (panel != null && panel != v) { panelHost.removeView(panel); }
        if (v.getParent() instanceof ViewGroup && v.getParent() != panelHost) ((ViewGroup) v.getParent()).removeView(v);
        if (v.getParent() == null) panelHost.addView(v, new FrameLayout.LayoutParams(-1, -1));
        boolean wasOpen = panelHost.getVisibility() == View.VISIBLE;
        panel = v;
        panelTitle = title;
        panelHost.setVisibility(View.VISIBLE);
        keyArea.setVisibility(View.VISIBLE);
        PathInterpolator ip = new PathInterpolator(0.2f, 0f, 0f, 1f);
        if (anim && !wasOpen) {
            panelHost.setAlpha(0f); panelHost.setTranslationY(22 * d); panelHost.setScaleX(0.97f); panelHost.setScaleY(0.97f);
            panelHost.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(ip)
                    .withEndAction(() -> { panelHost.setAlpha(1f); panelHost.setTranslationY(0); panelHost.setScaleX(1f); panelHost.setScaleY(1f); }).start();
            kv.animate().alpha(0f).setDuration(140).setInterpolator(ip).withEndAction(() -> { if (panel != null && !sinkLayout) kv.setVisibility(View.INVISIBLE); }).start();
        } else {
            panelHost.setAlpha(1f); panelHost.setTranslationY(0); panelHost.setScaleX(1f); panelHost.setScaleY(1f);
            kv.setAlpha(0f); kv.setVisibility(View.INVISIBLE);
        }
        if (v != grid) grid = null;
        syncSinkLayout();
        updateBar();
    }

    /** Panels with a text box the keys type into (translate, «اكتب لي», passwords search) sit above the keys instead of over them. */
    private void syncSinkLayout() { setSinkLayout(panel != null && TypeSink.current() != null); }

    private void setSinkLayout(boolean want) {
        if (panelHost == null || kv == null || want == sinkLayout) return;
        sinkLayout = want;
        FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) panelHost.getLayoutParams();
        FrameLayout.LayoutParams kl = (FrameLayout.LayoutParams) kv.getLayoutParams();
        if (want) {
            float screenH = ims.getResources().getDisplayMetrics().heightPixels / d;
            int ph = (int) (Math.max(150, Math.min(204, screenH * 0.26f)) * d);
            pl.height = ph;
            pl.gravity = Gravity.TOP;
            kl.topMargin = ph;
            kv.animate().cancel();
            kv.setVisibility(View.VISIBLE);
            kv.setAlpha(1f); kv.setTranslationY(0); kv.setScaleX(1f); kv.setScaleY(1f);
        } else {
            pl.height = FrameLayout.LayoutParams.MATCH_PARENT;
            pl.gravity = Gravity.NO_GRAVITY;
            kl.topMargin = 0;
            if (panel != null) { kv.animate().cancel(); kv.setAlpha(0f); kv.setVisibility(View.INVISIBLE); }
        }
        panelHost.setLayoutParams(pl);
        kv.setLayoutParams(kl);
        scheduleTest();
    }

    @Override public void closePanel() {
        if (panel == null) return;
        setSinkLayout(false);
        boolean anim = Prefs.b(ims, "panel_animation", true);
        final View old = panel;
        panel = null;
        panelTitle = null;
        grid = null;
        PathInterpolator ip = new PathInterpolator(0.2f, 0f, 0f, 1f);
        kv.setVisibility(View.VISIBLE);
        if (anim) {
            kv.setAlpha(0f); kv.setTranslationY(-10 * d); kv.setScaleX(0.97f); kv.setScaleY(0.97f);
            kv.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(ip).start();
            panelHost.animate().alpha(0f).setDuration(140).setInterpolator(ip).withEndAction(() -> {
                if (panel == null) { panelHost.setVisibility(View.GONE); panelHost.removeView(old); }
            }).start();
        } else {
            kv.setAlpha(1f);
            panelHost.setVisibility(View.GONE);
            panelHost.removeView(old);
        }
        applyHardware();
        updateBar();
    }

    private void closePanelNow() {
        if (panelHost == null) return;
        setSinkLayout(false);
        panelHost.animate().cancel();
        kv.animate().cancel();
        panelHost.removeAllViews();
        panelHost.setVisibility(View.GONE);
        kv.setVisibility(View.VISIBLE);
        kv.setAlpha(1f); kv.setTranslationY(0); kv.setScaleX(1f); kv.setScaleY(1f);
        panel = null; panelTitle = null; grid = null;
    }

    @Override public boolean panelOpen() { return panel != null; }

    @Override public void toast(String s) { Toast.makeText(ims, s, Toast.LENGTH_SHORT).show(); }

    @Override public void setMode(String mode, int value) {
        Context c = ims;
        switch (mode) {
            case "one_handed": Prefs.put(c, k("one_handed"), Math.max(0, Math.min(2, value))); break;
            case "split": Prefs.put(c, k("split_keyboard"), value != 0 ? 2 : 0); break;
            case "floating": Prefs.put(c, "floating_keyboard", value != 0); break;
            case "resize":
                resizeMode = value != 0;
                if (resizeMode) closePanelNow();
                resizeLayer.setVisibility(resizeMode ? View.VISIBLE : View.GONE);
                updateBar();
                return;
            case "hide_bar": Prefs.put(c, "toolbar_hidden", value != 0); barShownTemp = false; break;
            case "ios_bar": Prefs.put(c, "ios_bottom_bar", value != 0); break;
            case "bottom_gap": Prefs.put(c, k("bottom_gap"), Math.max(0, value)); break;
            case "top_row": Prefs.put(c, "top_row_emoji", value != 0); break;
            case "quick_row": Prefs.put(c, "quick_row", value != 0); break;
            case "incognito":
                incognitoTool = value != 0;
                kv.keyPopup = Prefs.b(c, "key_popup", true) && !incognito();
                updateBar();
                return;
            case "mute": Prefs.put(c, "muted", value != 0); fb.setMuted(value != 0); break;
            case "hide": if (value != 0) ims.hideSelf(); return;
            default: return;
        }
        prefsDirty = true;
        refresh();
    }

    @Override public int mode(String mode) {
        Context c = ims;
        switch (mode) {
            case "one_handed": return Prefs.i(c, k("one_handed"), 0);
            case "split": return Prefs.i(c, k("split_keyboard"), 0) != 0 ? 1 : 0;
            case "floating": return Prefs.b(c, "floating_keyboard", false) ? 1 : 0;
            case "resize": return resizeMode ? 1 : 0;
            case "hide_bar": return Prefs.b(c, "toolbar_hidden", false) ? 1 : 0;
            case "ios_bar": return Prefs.b(c, "ios_bottom_bar", false) ? 1 : 0;
            case "bottom_gap": return Prefs.i(c, k("bottom_gap"), 0);
            case "top_row": return Prefs.b(c, "top_row_emoji", false) ? 1 : 0;
            case "quick_row": return Prefs.b(c, "quick_row", false) ? 1 : 0;
            case "incognito": return incognito() ? 1 : 0;
            case "mute": return Prefs.b(c, "muted", false) ? 1 : 0;
            default: return 0;
        }
    }

    /** null / "home" → the app's Home tab (themes); "settings" → Settings tab; "requests", "stickers", "vault", "ai" → the app's
     *  "open" extra; any other id → that settings page alone in PageActivity (back returns to the app being typed in). */
    @Override public void openApp(String pageId) {
        String pkg = ims.getPackageName();
        Intent i = new Intent();
        if (pageId == null || "home".equals(pageId) || "themes".equals(pageId)) {
            i.setComponent(new ComponentName(pkg, "ly.emad.midad.app.MainActivity"));
            i.putExtra("tab", 0);
        } else if ("settings".equals(pageId)) {
            i.setComponent(new ComponentName(pkg, "ly.emad.midad.app.MainActivity"));
            i.putExtra("tab", 1);
        } else if ("requests".equals(pageId) || "stickers".equals(pageId) || "vault".equals(pageId)) {
            i.setComponent(new ComponentName(pkg, "ly.emad.midad.app.MainActivity"));
            i.putExtra("open", pageId);
        } else {
            i.setComponent(new ComponentName(pkg, "ly.emad.midad.app.PageActivity"));
            i.putExtra("page", pageId);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        closePanelNow();
        startActivity(i, true);
    }

    @Override public void startActivity(Intent i, boolean hide) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ims.startActivity(i);
            if (hide) ims.hideSelf();
        } catch (Throwable e) { toast("تعذّر الفتح"); }
    }

    @Override public String textBefore(int n) { InputConnection ic = ic(); CharSequence s = ic == null ? null : ic.getTextBeforeCursor(n, 0); return s == null ? "" : s.toString(); }
    @Override public String textAfter(int n) { InputConnection ic = ic(); CharSequence s = ic == null ? null : ic.getTextAfterCursor(n, 0); return s == null ? "" : s.toString(); }
    @Override public String selected() { InputConnection ic = ic(); CharSequence s = ic == null ? null : ic.getSelectedText(0); return s == null ? "" : s.toString(); }
    @Override public boolean incognito() { return incognitoField || incognitoTool; }
    @Override public String lang() { return lang; }
    @Override public View root() { return outer; }

    // =================================================================== test hooks
    @Override public void onLayoutReady() { scheduleTest(); }

    private final Runnable testRun = this::writeTest;
    private static long testSeq = System.currentTimeMillis(); // grows across restarts, so the tests never skip a new process

    public void windowShown() { scheduleTest(); }

    private void scheduleTest() { ui.removeCallbacks(testRun); ui.postDelayed(testRun, 150); }

    private void writeTest() {
        try {
            File dir = ims.getExternalFilesDir(null);
            if (outer == null) return;
            if (dir == null) dir = ims.getFilesDir();
            StringBuilder keys = new StringBuilder();
            if (kv.getVisibility() == View.VISIBLE && keyArea.getVisibility() == View.VISIBLE && (panel == null || sinkLayout)) {
                kv.secretKey = true;
                kv.appendKeys(keys);
            }
            StringBuilder st = new StringBuilder();
            st.append("panel\t").append(panel == null ? "keyboard" : panelTitle == null ? "panel" : panelTitle).append('\n');
            st.append("lang\t").append(lang).append('\n');
            st.append("theme\t").append(theme.id).append('\n');
            st.append("page\t").append(Key.pageName(page)).append('\n'); // kb hook: numpad / syms pages
            st.append("shift\t").append(shift).append('\n');
            bar.appendState(st);
            if (grid != null && panel == grid) grid.appendState(st);
            st.append("lens\t").append(overlay != null && overlay.lensOn() ? 1 : 0).append('\n');
            st.append("cursor_pos\t").append(selStart).append('\n');
            boolean tm = textMenu != null && textMenu.getVisibility() == View.VISIBLE;
            st.append("text_menu\t").append(tm ? 1 : 0).append('\n');
            if (tm) textMenu.appendState(st, "tm:");
            for (String m : new String[]{"one_handed", "split", "floating", "resize", "hide_bar", "ios_bar", "bottom_gap", "top_row", "quick_row", "incognito", "mute"})
                st.append(m).append('\t').append(mode(m)).append('\n');
            testSeq++;
            android.util.Log.i("MidadTest", "keys " + testSeq + " " + android.util.Base64.encodeToString(keys.toString().getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
            android.util.Log.i("MidadTest", "state " + testSeq + " " + android.util.Base64.encodeToString(st.toString().getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
            java.nio.file.Files.write(new File(dir, "keys.tsv").toPath(), keys.toString().getBytes(StandardCharsets.UTF_8));
            java.nio.file.Files.write(new File(dir, "state.tsv").toPath(), st.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) { android.util.Log.w("MidadTest", "state write failed", t); }
    }
}
