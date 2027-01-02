package ly.emad.midad.kb;

import android.content.Context;
import android.content.Intent;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.text.Suggester;

/** The whole keyboard: suggestion bar + keys (or a panel in place of the keys) + the popup layer. Used by MidadIME (the real
 *  keyboard) and by the app's live test keyboard (live = true). Talks to the field only through {@link Editor}. */
public final class Keyboard implements KeyboardView.Listener, SugBar.Listener, PanelHost {

    /** Number, phone and date fields open on the number pad (like any keyboard). */
    static final boolean AUTO_NUMPAD = true;

    private final Context ctx;
    /** Where the keys type: the app's field, or (3.1.6) the emoji search line while it is open. */
    private Editor editor;
    private final Editor appEditor;
    private EmojiSearch eSearch;
    private ClipFind find;
    private ActStrip actStrip;
    private android.widget.HorizontalScrollView afScroll;
    private LinearLayout afWrap;
    private LinearLayout afRow;
    private int afCount;
    private Prefs.Src src;
    private final Suggester sug;
    private final boolean live;
    private final Handler h = new Handler(Looper.getMainLooper());

    private Look look;
    private Design design = Defaults.design();

    // views
    private final Root root;
    private final LinearLayout column;
    private final SugBar bar;
    private final EditRow editRow;
    private final KeyArea keyArea;
    private final KeyboardView kv;
    private final Popups popups;

    // state
    private List<String> langs = new ArrayList<>(Collections.singletonList("ar"));
    private String lang = "ar";
    private String page = "ar";
    private int shift;
    private long lastShiftTap;
    private Panel panel;
    private Panel clipPanel, emojiPanel, textMenu, moreMenu;
    private android.widget.FrameLayout stripBox;
    private TranslateStrip trStrip;
    private boolean passwordField;
    private EditorInfo info;
    private boolean noSuggest, noCorrect, noLearn;
    /** 3.1.20: no pill here (a password); not the same as noSuggest, see {@link ChipField}. */
    private boolean noChip;
    /** 3.1.15: a plain field that asks for a password, a code, a card or an account number: nothing learned, no words offered. */
    private boolean privateField;
    /** 3.1.15: what he writes here teaches sentences (SentenceTracker). */
    private boolean teaches;
    /** The word before the cursor holds letters he typed himself and no space ended it yet. */
    private boolean typing;
    private long lastDeleteAt = -10_000;
    private int fieldIdWas;
    private String fieldPkgWas;
    private boolean destroyed;

    // lens
    private boolean lensActive;
    /** 3.1.7: the lens's direction, fixed when the hold began (the paragraph's direction), see {@link TextLogic#lensStep}. */
    private boolean lensRtl;
    private int lensPos = -1;

    private String lastEffect;
    private int lastEffectMs = -1;

    private final Feedback fb;
    private final TestOut out;
    private final Runnable sugTask = this::updateSuggestions;

    public Keyboard(Context ctx, Editor editor, Prefs.Src src, Suggester sug, boolean live) {
        this.ctx = ctx;
        this.editor = editor;
        this.appEditor = editor;
        this.src = src;
        this.sug = sug;
        this.live = live;
        noCount = ly.emad.midad.core.TestMode.flag(ctx, "nocount");
        look = new Look(ctx, src);
        fb = new Feedback(ctx);
        root = new Root(ctx);
        column = new LinearLayout(ctx);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar = new SugBar(ctx, look);
        bar.listener = this;
        editRow = new EditRow(ctx, look);
        editRow.runner = cmd -> { fb.key(null); runEdit(cmd); };
        kv = new KeyboardView(ctx, look, true);
        kv.listener = this;
        keyArea = new KeyArea(ctx, kv);
        column.addView(editRow, new LinearLayout.LayoutParams(-1, -2));
        // 3.1.6: the phone's autofill suggestions take the bar's place while the service offers them
        afScroll = new android.widget.HorizontalScrollView(ctx);
        afScroll.setHorizontalScrollBarEnabled(false);
        afRow = new LinearLayout(ctx);
        afRow.setOrientation(LinearLayout.HORIZONTAL);
        afRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        afRow.setPadding(Math.round(look.dp(6)), Math.round(look.dp(4)), Math.round(look.dp(6)), Math.round(look.dp(4)));
        afScroll.addView(afRow, new android.widget.HorizontalScrollView.LayoutParams(-2, -1));
        // the emoji button stays beside the autofill items too (3.1.6)
        afWrap = new LinearLayout(ctx);
        afWrap.setOrientation(LinearLayout.HORIZONTAL);
        afWrap.setGravity(android.view.Gravity.CENTER_VERTICAL);
        afWrap.addView(afScroll, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.TextView afEmoji = new android.widget.TextView(ctx);
        afEmoji.setText("☺");
        afEmoji.setTextSize(22);
        afEmoji.setGravity(android.view.Gravity.CENTER);
        afEmoji.setContentDescription("الرموز التعبيرية");
        afEmoji.setOnClickListener(v -> { fb.key(null); openPanel("emoji"); });
        afWrap.addView(afEmoji, new LinearLayout.LayoutParams(Math.round(look.dp(SugBar.EMOJI_DP)), -1));
        afWrap.setVisibility(View.GONE);
        // comparison run «no autofill strip»: the strip is never put in the keyboard at all
        noAfStrip = ly.emad.midad.core.TestMode.flag(ctx, "noafstrip");
        if (!noAfStrip) column.addView(afWrap, new LinearLayout.LayoutParams(-1, -2));
        column.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        // 3.1.5: the translation strip sits between the bar and the keys; the letters stay usable under it
        stripBox = new android.widget.FrameLayout(ctx);
        stripBox.setVisibility(View.GONE);
        column.addView(stripBox, new LinearLayout.LayoutParams(-1, -2));
        column.addView(keyArea, new LinearLayout.LayoutParams(-1, -2));
        popups = new Popups(ctx, look);
        kv.popups = popups;
        root.addView(column);
        root.addView(popups);
        out = new TestOut(ctx, live, this::buildTest);
        if (!live) ly.emad.midad.keys.KeyVault.listen(keepRefresh);
        reload();
    }

    // ================================================================== public API
    public View view() { return root; }

    int touchDowns;
    String touchLast = "-";
    /** The touchable area the service last gave Android (test lines only). */
    public String insetsLine = "-";
    boolean noAfStrip;
    /** Comparison run «no touch counter»: the test-mode count of finger-downs is not kept. */
    final boolean noCount;
    /** Android's last «show the keys?» answer and its configuration (test lines only). */
    public String showLine = "-";
    /** Test mode: the slowest main-thread tasks (test lines only). */
    public String slowLine = "-";
    /** Test lines: how long after the last box the next one opened, and whether the rest of the code was dropped as late. */
    String otpNextLine = "-";
    /** Test lines: what the last code's auto-fill decision saw (never the code). */
    String otpAutoLine = "-";
    /** Test lines: the lens's last move as the keyboard took it. */
    String lensMoveLine = "-";
    public void writeTestLines() { out.schedule(); }

    /** The keyboard's own area (bar + keys) inside {@link #view()}: the IME's content and touch region. */
    public View contentView() { return column; }

    public static Design design(Prefs.Src src) { return Design.load(src.s(Prefs.DESIGN, "")); }

    public void start(EditorInfo info) {
        long t0 = Timing.start();
        try { startTimed(info); } finally { Timing.end("start", t0); }
    }

    private void startTimed(EditorInfo info) {
        // theme: day/night member, time of day or the app's colour may have changed since the look was built
        if (look.outdated(ctx, src, info == null ? null : info.packageName)) reload();
        boolean goesOn = endField(info);
        this.info = info;
        int type = info == null ? 0 : info.inputType;
        int cls = type & InputType.TYPE_MASK_CLASS, var = type & InputType.TYPE_MASK_VARIATION;
        boolean password = cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        boolean noSug = cls == InputType.TYPE_CLASS_TEXT && (type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0;
        boolean addr = cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_URI);
        noSuggest = password || noSug || (info != null && cls != InputType.TYPE_CLASS_TEXT && cls != 0);
        passwordField = password;
        noChip = info != null && ChipField.secret(type, info.hintText, info.label, info.fieldName);
        noCorrect = noSuggest || addr;
        noLearn = password || (info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
        CharSequence hint = info == null ? null : info.hintText, label = info == null ? null : info.label;
        String fname = info == null ? null : info.fieldName;
        privateField = !password && ly.emad.midad.text.FieldRules.isPrivate(type, hint, label, fname);
        noLearn |= privateField;
        teaches = sug != null && !noLearn && src.b(Prefs.NEXT_WORD, true)
                && ly.emad.midad.text.FieldRules.teaches(info != null, type, hint, label, fname);
        if (!goesOn || !teaches) {
            if (sug != null) try { sug.field(teaches); } catch (Throwable ignored) { }
            typing = false;
        }
        fieldIdWas = info == null ? 0 : info.fieldId;
        fieldPkgWas = info == null ? null : info.packageName;
        otpKind = ly.emad.midad.otp.Otp.fieldKind(type, info == null ? null : info.hintText,
                info == null ? null : info.label, info == null ? null : info.fieldName);
        startSeq++;
        // the same field started again by its app goes on being typed into (checked against what it holds); any other stops it
        if (typer.busy()) {
            if (info != null && java.util.Objects.equals(info.packageName, keepPkg) && info.inputType == keepType) typer.restarted(); else typer.stop();
        }
        codeLeft();
        keepField();
        codeField(info);
        // 3.1.11: when this field opened, and the code already there then (that one is only offered in the bar)
        fieldAt = System.currentTimeMillis();
        fieldOtpId = otp == null ? null : otp.id;
        closeSearch(false);
        closePanelQuiet();
        closeStrip();
        closeActs();
        waSeen = null;
        kv.cancelAll();
        hideLens();
        shift = 0;
        page = lang;
        if (AUTO_NUMPAD && info != null && (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
                || cls == InputType.TYPE_CLASS_DATETIME)) page = "numpad";
        updateKv();
        // text from a photo («إدراج» in استخراج النص) goes into the field he came back to
        String pend = Pending.take();
        if (pend != null) try { editor.commit(pend); } catch (Throwable ignored) { }
        if (Pending.takeClipboard()) openPanel("clipboard");
        otpNextBox();
        yesAgain(info);
        // the fingerprint he chose to ask for was given: the password goes into the field he came back to
        // (taken only when it is used: Android can start the field twice on the way back, and the first start's yes was lost)
        if ((keepKind == ly.emad.midad.keys.KeyRules.PASS || codeLook != null) && ly.emad.midad.keys.KeyVault.hasGrant(info.packageName)) {
            final int seq = startSeq;
            final String pkg = info.packageName;
            h.postDelayed(() -> {
                String yes = seq == startSeq && !destroyed ? ly.emad.midad.keys.KeyVault.granted(pkg) : null;
                if (yes == null) return;
                yesId = yes;
                yesField = info.fieldId;
                yesAt = SystemClock.uptimeMillis();
                yesCut = 0;
                useKeep(new Suggester.Sug("•", Suggester.Sug.KEEP, yes, null, 1), true);
                if (!testCut && ly.emad.midad.core.TestMode.flag(ctx, "yes_cut")) { testCut = true; h.postDelayed(() -> { finish(); start(info); }, 60); }
            }, 250);
        }
        requestSuggestions();
        out.schedule();
    }

    /** 3.1.22: on the way back from the unlock sheet Android can close the field and open it again a moment after it opened (350 ms,
     *  seen on a slow Android 16): the password stopped after its second letter. Cut like that in its first moments, it is
     *  written again from its start when the same field comes back at once. */
    private String yesId;
    private int yesField;
    private long yesAt, yesCut;
    private boolean testCut;
    static final long YES_MS = 1500;

    private void yesAgain(EditorInfo info) {
        String id = yesId;
        long cut = yesCut;
        if (cut == 0) return;                                  // not cut: nothing to write again
        yesId = null;
        yesCut = 0;
        if (id != null && info != null && SystemClock.uptimeMillis() - cut < YES_MS && info.fieldId == yesField && info.inputType == keepType
                && java.util.Objects.equals(info.packageName, keepPkg)) ly.emad.midad.keys.KeyVault.grant(id, info.packageName);
    }

    private void yesCutNow() {
        if (yesId == null || !typer.busy()) return;
        long now = SystemClock.uptimeMillis();
        if (now - yesAt < YES_MS) yesCut = now; else yesId = null;
    }

    /** 3.1.15: the field he was in ends. An app that empties the field when the message is sent often opens the same field again
     *  before the keyboard sees it empty: that is a sent message too. True = the same field with the same text: it goes on. */
    private boolean endField(EditorInfo now) {
        if (sug == null || !teaches) return false;
        try {
            boolean same = now != null && now.fieldId == fieldIdWas && java.util.Objects.equals(now.packageName, fieldPkgWas);
            if (same && sug.goesOn(editor.before(ly.emad.midad.text.SentenceTracker.READ))) return true;
            if (sug.hasText() && same && editor.before(1).length() == 0 && editor.after(1).length() == 0) {
                if (justDeleted()) sug.drop(); else sug.sent(null, typing);
            } else sug.left(typing);
        } catch (Throwable ignored) { }
        typing = false;
        return false;
    }

    private boolean justDeleted() { return SystemClock.uptimeMillis() - lastDeleteAt < 600; }

    /** 3.1.15: the text before the cursor as the suggestions just read it; empty now after having text = sent (or deleted). */
    private void seenText(CharSequence b) {
        if (!teaches) return;
        try {
            if (b != null && b.length() == 0 && sug.hasText() && editor.after(1).length() == 0) {
                if (justDeleted()) sug.drop(); else sug.sent(null, typing);
                typing = false;
            } else sug.seen(b);
        } catch (Throwable ignored) { }
    }

    /** 3.1.15: he finished a word; before = the text up to and with it. */
    private void wordDone(CharSequence before, boolean taught) {
        typing = false;
        if (!teaches || searching()) return;
        try { sug.word(before, taught); } catch (Throwable ignored) { }
    }

    public void finish() {
        if (sug != null) {
            if (teaches) try { sug.left(typing); } catch (Throwable ignored) { }
            typing = false;
            teaches = false;
            try { sug.save(); } catch (Throwable ignored) { }
        }
        kv.cancelAll();
        // the clipboard locks again once he leaves the field (the unlock sheet opens it after this)
        yesCutNow();
        typer.stop();
        codeLeft();
        codeTyper.away();
        codeGoneBy();
        h.removeCallbacks(codeAuto);
        if (!codeTyper.busy()) endFx();              // six boxes: the keyboard is told «finished» between one box and the next
        if (!live) ly.emad.midad.clip.ClipTabs.relock();
        hideLens();
        closeSearch(false);
        closePanelQuiet();
        closeStrip();
        closeActs();
        setAutofill(null);
        bar.set(null, 0, barRtl());
        out.schedule();
    }

    public void reload() {
        long t0 = Timing.start();
        try { reloadTimed(); } finally { Timing.end("reload", t0); }
    }

    private void reloadTimed() {
        if (destroyed) return;
        look = new Look(ctx, src);
        kv.setLook(look);
        bar.setLook(look);
        editRow.setLook(look);
        // the settings' test keyboard leaves the pills out: it must stay low so the page above keeps its room
        editRow.setVisibility(!live && src.b(Prefs.EDIT_ROW, true) ? View.VISIBLE : View.GONE);
        popups.setLook(look);
        column.setBackground(look.background()); // a theme's background (picture / scene) spans bar + keys
        design = design(src);
        langs = parseLangs(src.s(Prefs.LANGS, "ar,en"));
        if (!langs.contains(lang)) {
            boolean onLetters = page.equals(lang);
            lang = langs.get(0);
            if (onLetters) page = lang;
        }
        fb.reload(src);
        popups.setMotion(KbGeom.duration(70, clamp(src.i(Prefs.PREVIEW_SPEED, 100), 25, 300)),
                KbGeom.duration(180, clamp(src.i(Prefs.POPUP_SPEED, 100), 25, 300)), src.s(Prefs.POPUP_EFFECT, "expand"));
        hideLens();
        kv.configure(design, page, lang, src);
        kv.smartTouch = src.b(Prefs.SMART_TOUCH, false);
        updateKv();
        // panels are built again with the new colours/settings
        String open = panel == null ? null : panel.id();
        closePanelQuiet();
        clipPanel = emojiPanel = textMenu = moreMenu = null;
        if (open != null) openPanel(open);
        closeSearch(false);
        eSearch = null;
        closeActs();
        actStrip = null;
        find = null;
        boolean stripWas = trStrip != null && trStrip.shown();
        closeStrip();
        trStrip = null;
        if (stripWas) openStrip();
        requestSuggestions();
        out.schedule();
    }

    public void setSrc(Prefs.Src src) {
        this.src = src;
        reload();
    }

    public void selectionChanged(int oldS, int oldE, int s, int e) {
        if (trStrip != null && trStrip.shown()) trStrip.onText();
        requestSuggestions();
        out.schedule();
    }

    public void destroy() {
        destroyed = true;
        typer.stop();
        codeTyper.stop();
        endFx();
        ly.emad.midad.keys.KeyVault.unlisten(keepRefresh);
        kv.cancelAll();
        h.removeCallbacksAndMessages(null);
        closeSearch(false);
        closePanelQuiet();
        closeStrip();
        out.stop();
    }

    // ================================================================== helpers
    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    static List<String> parseLangs(String s) {
        List<String> l = new ArrayList<>();
        if (s != null) for (String p : s.split(",")) {
            String t = p.trim();
            if (("ar".equals(t) || "en".equals(t)) && !l.contains(t)) l.add(t);
        }
        if (l.isEmpty()) l.add("ar");
        return l;
    }

    private boolean isRtlLang() { return "ar".equals(lang); }

    /** 3.1.9 his words «نسخ منسوخ يكون يمين وكل شي يمين ف لغة انجليزية»: the bar above the keys and the select/copy/paste row
     *  keep the Arabic order (pill on the right, tools after it) in English too; the letter keys don't change. */
    private boolean barRtl() { return true; }

    private boolean swipeOn() {
        if (!"key".equals(src.s(Prefs.LANG_SWITCH, "both"))) return true;
        // «زر اللغة» chosen but this letter page has no language key: keep the space swipe, or he could be stuck in one language
        return !hasLangKey(page);
    }

    private boolean hasLangKey(String pg) {
        for (java.util.List<KeyDef> r : design.rows(pg)) for (KeyDef k : r) if (Cmd.LANG.equals(k.cmd) || Cmd.LANG.equals(k.longCmd)) return true;
        return false;
    }

    private String spaceText() {
        String name = "en".equals(lang) ? "English" : "العربية";
        if (swipeOn() && langs.size() > 1) return "‹ " + name + " ›";
        return name;
    }

    private int enterAction() {
        if (info == null) return EditorInfo.IME_ACTION_UNSPECIFIED;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return EditorInfo.IME_ACTION_UNSPECIFIED;
        return info.imeOptions & EditorInfo.IME_MASK_ACTION;
    }

    private void updateKv() {
        long t0 = Timing.start();
        try { updateKvTimed(); } finally { Timing.end("updateKv", t0); }
    }

    private void updateKvTimed() {
        if ("ar".equals(page)) shift = 0;
        kv.setState(page, lang, shift, spaceText(), enterAction());
    }

    private void afterEdit() {
        if (trStrip != null && trStrip.shown()) trStrip.onText();
        requestSuggestions();
        out.schedule();
    }

    private void requestSuggestions() {
        h.removeCallbacks(sugTask);
        h.postDelayed(sugTask, 10);
    }

    private String sugFor = "";                 // test hook: the last word the bar was worked out for

    // emoji ×n (his words: «نضغط يطلع ايموجي واحد بعدين يطلع مقترح 😄10x 20😁», only the emoji he just tapped)
    static final int[] EMOJI_TIMES = {3, 5, 10, 20};
    private String emojiOne, emojiOneAt;        // the emoji just typed, and the text before the cursor right after it
    private String multE, multAt;               // the emoji multiplied, and the text before the cursor right after (one ⌫ = back to one)
    private int multN;
    private boolean emojiAdd;                   // 3.1.2: the ×n strip stays after a tap, and the next tap adds n more
    // the newest copy in the bar (his words: «يظهر اخر نص منسوخ ف تبويب مقترحات ك ايقونة وجنبها علامة اكس لاغلاقها»)
    static final long CLIP_FRESH_MS = 10 * 60_000L;

    @Override public void typedEmoji(String e) {
        if (e == null || e.isEmpty()) return;
        emojiOne = e;
        CharSequence b = editor.before(800);
        emojiOneAt = b == null ? "" : b.toString();
        multE = null;
        emojiAdd = false;
    }

    /** The bar's own items before the word suggestions: the emoji ×n, or the newest copy. null = the usual suggestions. */
    // ================================================================== 3.1.6 verification codes from رسائلي
    private ly.emad.midad.otp.Otp otp;
    private int otpKind = ly.emad.midad.otp.Otp.NONE;
    /** 3.1.11: when the field opened (epoch ms), and the code already offered then. A code that came (رسائلي's arrival time)
     *  before the field opened, beyond ARRIVE_MS, is only offered in the bar: it was meant for another screen or is older. */
    private long fieldAt;
    private String fieldOtpId;
    static final long ARRIVE_MS = 1500;
    private String otpLeft;                     // split one-digit boxes: what is still to type as the focus moves
    private long otpLeftUntil;
    /** Tells رسائلي a code was used (set by MidadIME). */
    public java.util.function.Consumer<String> onOtpUsed;
    private final Runnable otpExpire = () -> { requestSuggestions(); Keyboard.this.out.schedule(); };

    /** A code from رسائلي, or null. Main thread. */
    public void setOtp(ly.emad.midad.otp.Otp o) {
        long t0 = Timing.start();
        try { setOtpTimed(o); } finally { Timing.end("setOtp", t0); }
    }

    private void setOtpTimed(ly.emad.midad.otp.Otp o) {
        long now = System.currentTimeMillis();
        ly.emad.midad.otp.Otp was = otp;
        // 3.1.17: one he closed with × or used is never taken again, whatever رسائلي still answers
        otp = o != null && o.fresh(now) && !(o.id.length() > 0 && o.id.equals(otpDoneId)) ? o : null;
        if (otp != null) {
            CharSequence b0 = editor.before(40), a0 = editor.after(40);
            otpAutoLine = "kind " + otpKind + " on " + (src.b(Prefs.OTP_AUTO, true) ? 1 : 0) + " money " + (otp.money ? 1 : 0)
                    + " before " + (b0 == null ? "null" : b0.length()) + " after " + (a0 == null ? "null" : a0.length()) + " seq " + startSeq;
        }
        // 3.1.11 his words «نبي بعد يجي الكود يتعبي تلقاي في تطبيق المعني»: a new code that arrives while a code field is open
        // and focused (it opened before the code came) and empty is typed by itself, once, with no Enter or send. Not a bank
        // or payment code, not with the screen locked, never a code that was already there when the field opened.
        boolean arrivedOpen = otp != null && !otp.id.equals(fieldOtpId) && (was == null || !was.id.equals(otp.id))
                && otp.at >= fieldAt - ARRIVE_MS && !screenLocked() && !live;
        if (otp != null) otpAutoLine += " open " + (arrivedOpen ? 1 : 0);
        if (arrivedOpen && otp.autoFill(otpKind, src.b(Prefs.OTP_AUTO, true), editor.before(40), editor.after(40), now)) {
            otpAutoLine += " typed";
            fillOtp();
            return;
        }
        // the same code again (رسائلي tells about each change, and each field asks): nothing to redraw
        if (was != null && otp != null && was.id.equals(otp.id) && was.code.equals(otp.code)) return;
        if (was == null && otp == null) return;
        h.removeCallbacks(otpExpire);
        if (otp != null)
            h.postDelayed(otpExpire, Math.max(500, Math.min(otp.expires, otp.at + ly.emad.midad.otp.Otp.FIVE_MIN) - now + 200));
        requestSuggestions();
        out.schedule();
    }

    /** True when text is the code رسائلي just handed over: it never goes into the clipboard history. */
    public boolean isOtp(String text) {
        ly.emad.midad.otp.Otp o = otp;
        if (text == null) return false;
        String t = text.trim();
        return o != null && t.equals(o.code) || t.equals(doneCode);
    }

    private boolean otpOn() { return src.b(Prefs.OTP_STRIP, true) && !live; }

    /** The code first in the bar: in a code or number field always, in any other text field only where the newest copy would
     *  show (nothing being typed). Never in an address field, and in a password field only when it says it is for a code. */
    private List<Suggester.Sug> otpItems() {
        if (otp == null || !otpOn() || otpKind == ly.emad.midad.otp.Otp.NONE) return null;
        if (!otp.fresh(System.currentTimeMillis())) { otp = null; return null; }
        if (otpKind == ly.emad.midad.otp.Otp.TEXT && !TextLogic.currentWord(editor.before(60)).isEmpty()) return null;
        List<Suggester.Sug> l = new ArrayList<>();
        l.add(new Suggester.Sug(otp.label(), Suggester.Sug.OTP, otp.code, null, otp.money ? 1 : 0));
        return l;
    }

    /** Types the code (no Enter, no send). A field that kept only the first character (one-digit boxes) gets the rest as the
     *  app moves the focus on. Then the code is gone, here and in رسائلي. */
    private void fillOtp() {
        codeOther(false);
        ly.emad.midad.otp.Otp o = otp;
        if (o == null || !o.fresh(System.currentTimeMillis())) { otp = null; requestSuggestions(); return; }
        codeGone(o.code);
        smartUndo = null;
        typeCodePart(o.code);
        afterEdit();
    }

    // ================================================================== 3.1.18 «المحفوظات»: saved numbers and passwords
    private int keepKind = ly.emad.midad.keys.KeyRules.NONE;
    private ly.emad.midad.keys.KeyVault.App keepApp;
    private String keepPkg;
    private int keepType;
    /** Test lines: how the last tap ended (0 done, 1 stopped, 2 lost), never what was typed. */
    private int keepEnd = -1;
    private final Runnable keepRefresh = () -> { if (!destroyed) { refreshKeep(); updateSuggestions(); } };
    private final ly.emad.midad.keys.KeyTyper typer = new ly.emad.midad.keys.KeyTyper(new ly.emad.midad.keys.KeyTyper.Host() {
        @Override public Editor editor() { return appEditor; }
        @Override public void post(Runnable r, long ms) { h.postDelayed(r, ms); }
        @Override public void cancel(Runnable r) { h.removeCallbacks(r); }
        @Override public void progress(String id, float p) { bar.keep(id, false); if (keepRun != null) keepRun.p = p; }
        @Override public void ended(String id, int result) {
            keepEnd = result;
            boolean ok = result == ly.emad.midad.keys.KeyTyper.DONE;
            bar.keep(ok ? id : null, ok);
            if (ok && keepRun != null) {
                keepRun.done = SystemClock.uptimeMillis();
                // a field that says nothing about itself hides the saved items once it holds text: not before the effect is over
                h.postDelayed(keepOver, keepRun.left(keepRun.done) + 30);
            } else cutFx();
            if (result == ly.emad.midad.keys.KeyTyper.LOST) say("لم تأخذ الخانة القيمة كاملة، راجعها قبل المتابعة");
            if (!destroyed) afterEdit();
        }
    });

    /** The app he picked (its package and its signature) and a field for a number or a password: what is offered here. */
    private void keepField() {
        keepKind = ly.emad.midad.keys.KeyRules.NONE;
        keepApp = null;
        codeKind = ly.emad.midad.keys.KeyRules.NOT;
        codeLook = null;
        if (live || info == null) return;
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        if (v == null || v.apps.isEmpty()) return;
        ly.emad.midad.keys.KeyVault.App a = v.here(info.packageName);
        if (a == null) return;
        keepApp = a;
        keepKind = ly.emad.midad.keys.KeyRules.kind(info.inputType, info.hintText, info.label, info.fieldName, otpKind == ly.emad.midad.otp.Otp.CODE);
        // 3.1.22: an app he saved a transaction code for, and a field that may be the one asking for it
        codeKind = v.codes(a).isEmpty() ? ly.emad.midad.keys.KeyRules.NOT
                : ly.emad.midad.keys.KeyRules.codeField(info.inputType, info.hintText, info.label, info.fieldName);
        codeLook = codeKind == ly.emad.midad.keys.KeyRules.NOT ? null
                : ly.emad.midad.keys.KeyRules.look(info.inputType, info.imeOptions, info.hintText, info.label, info.fieldName);
        codePkg = info.packageName;
        if (codeLook != null) { noLearn = true; teaches = false; }
        // what goes in these fields teaches nothing, whatever their type says
        if (keepKind != ly.emad.midad.keys.KeyRules.NONE && keepKind != ly.emad.midad.keys.KeyRules.MAYBE) { noLearn = true; teaches = false; }
    }

    // ------------------------------------------------------------------ 3.1.19 «تأثيرات الكتابة»: the twelve effects
    private KeepFx.Run keepRun;
    private final int[] lp = new int[2];
    private String fxLast = "0 0 0";
    private final Runnable keepOver = () -> { endFx(); if (!destroyed) updateSuggestions(); };

    /** Animations taken off on the phone («إزالة الحركات»): typed at once, unless he asked for the effect all the same. Power
     *  saving is not that: it stops animations too, without his word, and the effect he chose still plays. */
    private boolean fxMoves() {
        float s = 1;
        try { s = android.provider.Settings.Global.getFloat(ctx.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f); } catch (Throwable ignored) { }
        return s != 0 || src.b(Prefs.KEEP_FX_ALWAYS, false);
    }

    // ------------------------------------------------------------------ 3.1.22 «رمز العمليات»: typed by itself in its own field
    /** KeyRules.NOT / MAY / LAST, and what the field looks like (null where no code of his can go). */
    private int codeKind;
    private String codeLook;
    /** When the code was last in such a field (uptime), by app and look: not typed again by itself within a minute of that. */
    private static final java.util.HashMap<String, Long> codeLast = new java.util.HashMap<>();
    private String codeInLook, codePkg;
    private int boxKeys;
    private long boxHandAt;
    private String codeIn;                      // the field the code is being typed into, or was typed into last in this opening
    private ly.emad.midad.keys.KeyVault.App codeApp;
    private long codeSentAt;
    private boolean codeByItself;
    private int handKeys, handIn, handMost;     // his own digits in the code's field: how many, never which
    private String codeLine = "- -";

    private final ly.emad.midad.keys.CodeTyper codeTyper = new ly.emad.midad.keys.CodeTyper(new ly.emad.midad.keys.CodeTyper.Host() {
        @Override public Editor editor() { return appEditor; }
        @Override public void post(Runnable r, long ms) { h.postDelayed(r, ms); }
        @Override public void cancel(Runnable r) { h.removeCallbacks(r); }
        @Override public void progress(String id, float p) {
            bar.keep(id, false);
            if (keepRun != null) keepRun.p = p;
            if (p >= 1) codeSentAt = SystemClock.uptimeMillis();
        }
        @Override public void ended(String id, int result) {
            keepEnd = result;
            boolean ok = result == ly.emad.midad.keys.KeyTyper.DONE;
            bar.keep(ok ? id : null, ok);
            if (ok && keepRun != null) {
                keepRun.done = SystemClock.uptimeMillis();
                h.postDelayed(keepOver, keepRun.left(keepRun.done) + 30);
            } else cutFx();
            if (result == ly.emad.midad.keys.KeyTyper.LOST) say("لم تأخذ الخانات الرمز كاملًا، راجعها قبل المتابعة");
            if (!destroyed) afterEdit();
        }
    });

    /** The saved file was just read (the first field after the keyboard started) or changed. */
    private void refreshKeep() {
        boolean had = codeLook != null;
        keepField();
        if (!had && codeLook != null && !codeTyper.busy() && autoCode() != null) { h.removeCallbacks(codeAuto); h.postDelayed(codeAuto, 120); }
    }

    public void hidden() { codeTyper.stop(); endFx(); codeShown = null; }

    /** The field that got its code since the keyboard came up: not again while it stays up, however long that is (boxes emptied
     *  after a refused code). */
    private String codeShown;

    private String codeKey() { return codePkg == null || codeLook == null ? null : codePkg + " " + codeLook; }

    private long sinceCode(String key) {
        Long t = codeLast.get(key); return t == null ? Long.MAX_VALUE : SystemClock.uptimeMillis() - t; }

    /** A field starts: the next box of a code being typed, or a field that gets its code by itself. */
    private void codeField(EditorInfo info) {
        handKeys = handIn = handMost = 0;
        h.removeCallbacks(codeAuto);
        if (codeTyper.busy()) {
            codeTyper.field(info != null && codeLook != null && java.util.Objects.equals(info.packageName, keepPkg));
            return;
        }
        if (codeLook != null && autoCode() != null) h.postDelayed(codeAuto, CODE_WAIT_MS);
    }

    /** Time for the field to settle and for رسائلي to hand over a code that just came (it goes first, and then nothing is typed). */
    static final long CODE_WAIT_MS = 420;

    private final Runnable codeAuto = this::codeAutoNow;

    private void codeAutoNow() {
        ly.emad.midad.keys.KeyVault.Pass p = autoCode();
        if (p == null || typer.busy() || codeTyper.busy() || handKeys > 0 || !appEditor.surelyEmpty()) return;
        codeByItself = true;
        typeCode(new Suggester.Sug(p.name, Suggester.Sug.KEEP, p.id, null, 1));
    }

    /** The code that types itself here now: his switch on, no fingerprint asked for, the field he once put it in, nothing else
     *  ever in such a field, no code from an SMS waiting, the phone unlocked, and not a minute after the last time. */
    private ly.emad.midad.keys.KeyVault.Pass autoCode() {
        if (destroyed || live || codeLook == null || keepApp == null || info == null || searching() || screenLocked()) return null;
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        ly.emad.midad.keys.CodeMark m = v == null || v.ask ? null : v.mark(keepApp, codeLook);
        if (m == null || m.code == null || otp != null && otp.fresh(System.currentTimeMillis()) || secretCode != null) return null;
        if (codeKey().equals(codeShown)) return null;
        if (SystemClock.uptimeMillis() - boxHandAt < 10_000 && boxHandAt > 0) return null;       // he is filling the boxes himself
        long since = ly.emad.midad.core.TestMode.flag(ctx, "code_no_wait") ? Long.MAX_VALUE : sinceCode(codeKey());   // (test mode only)
        for (ly.emad.midad.keys.KeyVault.Pass p : v.codes(keepApp)) if (m.auto(p.id, p.auto, since)) return p;
        return null;
    }

    /** Types the code; the field is now known as the code's own. */
    private void typeCode(Suggester.Sug s) {
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        ly.emad.midad.keys.KeyVault.Pass p = v == null ? null : v.pass(s.data);
        String value = p == null || info == null ? null : v.take(s.data, info.packageName);
        boolean self = codeByItself;
        codeByItself = false;
        if (value == null) { if (!self) say("تعذّر فتح الرمز. اكتبه من جديد في «المحفوظات»"); return; }
        // the boxes are full and the cursor stands in the last one: a second tap would put the first digit there
        if (!self && codeTyper.wasBoxes() && codeKey().equals(codeShown) && !appEditor.surelyEmpty()) { say("المربعات ممتلئة. امسحها ثم اضغط اسم الرمز"); return; }
        smartUndo = null;
        otpLeft = null;
        keepPkg = info.packageName;
        keepType = info.inputType;
        codeIn = codeKey();
        codeInLook = codeLook;
        boxKeys = 0;
        codeApp = keepApp;
        codeSentAt = 0;
        handKeys = handIn = handMost = 0;
        codeLast.put(codeIn, SystemClock.uptimeMillis());
        codeShown = codeIn;
        codeLine = (self ? "auto " : "tap ") + value.length();
        if (!self) {
            // his own tap says: this is the field. A look he shares with other fields stays one tap, and he is told once
            ly.emad.midad.keys.CodeMark was = v.mark(keepApp, codeLook);
            boolean first = was == null || !s.data.equals(was.code);
            v.note(keepApp, codeLook, m -> { m.code = s.data; m.old = false; });
            ly.emad.midad.keys.CodeMark m = v.mark(keepApp, codeLook);
            if (first && p.auto && !v.ask && m != null)
                say(m.held() ? "خانة أخرى في هذا التطبيق تشبه هذه، فيُكتب الرمز بلمسة" : "عُرفت الخانة، وسيُكتب الرمز فيها تلقائيًا من المرة القادمة");
        }
        endFx();
        keepEnd = -1;
        if (fxMoves()) showFx(s, value, true, ly.emad.midad.keys.KeyRules.effect(src.s(Prefs.KEEP_FX, "1")));
        codeTyper.start(s.data, value);
    }

    /** He leaves the field: his own digits there tell whether it was the code's field and whether the saved code is old. */
    private void codeLeft() {
        String look = codeLook, key = codeKey();
        if (look == null || keepApp == null || codeTyper.busy()) return;
        boolean typed = key != null && key.equals(codeIn) && sinceCode(key) < ly.emad.midad.keys.CodeMark.AGAIN_MS;
        if (handKeys == 0) return;
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        if (v == null) return;
        ly.emad.midad.keys.CodeMark m = v.mark(keepApp, look);
        int len = 0;
        for (ly.emad.midad.keys.KeyVault.Pass p : v.codes(keepApp)) if (len == 0 || m != null && p.id.equals(m.code)) len = p.len;
        int k = handKeys;
        String at = look;
        if (handMost <= 1) {
            // one of six boxes: what counts is how many he filled by hand after the saved code went in
            boxHandAt = SystemClock.uptimeMillis();
            k = boxKeys += handKeys;
            typed = codeIn != null && codeIn.startsWith(codePkg + " ") && sinceCode(codeIn) < ly.emad.midad.keys.CodeMark.AGAIN_MS;
            if (typed) at = codeInLook;
        }
        final int keys = k, in = handIn, most = handMost, l = len;
        final boolean after = typed;
        handKeys = handIn = handMost = 0;
        v.note(keepApp, at, x -> x.hand(keys, in, most, l, after));
    }

    /** The page closed the field by itself the moment the last digit went in: it may also send the form by itself. */
    private void codeGoneBy() {
        final ly.emad.midad.keys.KeyVault.App a = codeApp;
        final String look = codeInLook;
        if (a == null || look == null || codeSentAt == 0) return;
        long after = SystemClock.uptimeMillis() - codeSentAt;
        codeLine = codeLine.split(" ")[0] + " " + after;
        if (after > SELF_MS) { codeSentAt = 0; return; }
        codeSentAt = 0;
        final int seq = startSeq;
        h.postDelayed(() -> {
            if (destroyed || seq != startSeq) return;            // the next box or field started: the page is still here
            ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
            ly.emad.midad.keys.CodeMark m = v == null ? null : v.mark(a, look);
            if (m == null || m.self) return;
            v.note(a, look, x -> x.self = true);
            if (!m.allow) say("أغلقت الصفحة الخانة وحدها بعد آخر رقم، فيبقى الرمز بلمسة. غيّر ذلك من «المحفوظات»");
        }, 900);
    }

    /** A page that closes at the sixth digit does it at once; his finger on a confirm button comes later. */
    static final long SELF_MS = 600;

    /** Something that isn't his code went into this field: a code from an SMS, a saved number or password. */
    private void codeOther(boolean saved) {
        if (codeLook == null || keepApp == null) return;
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        if (v != null) v.note(keepApp, codeLook, m -> { if (saved) m.saved = true; else m.other = true; });
    }

    /** His own key in a field that may be the code's. */
    private void codeHand(String text) {
        if (codeLook == null) return;
        h.removeCallbacks(codeAuto);
        for (int i = 0; i < text.length(); i++) if (Character.isDigit(text.charAt(i))) handKeys++;
        codeSize();
    }

    private void codeSize() {
        if (codeLook == null || handKeys == 0) return;
        handIn = editor.before(24).length() + editor.after(24).length();
        handMost = Math.max(handMost, handIn);
    }

    private void typeKeep(Suggester.Sug s, String value) {
        boolean secret = s.n == 1;
        endFx();
        keepEnd = -1;
        if (!fxMoves()) { typer.start(s.data, value, secret, ly.emad.midad.keys.KeyRules.atOnce(value)); return; }
        typer.start(s.data, value, secret, showFx(s, value, secret, ly.emad.midad.keys.KeyRules.effect(src.s(Prefs.KEEP_FX, "1"))));
        if (keepRun != null && keepRun.fx == 2 && live) h.post(caretLive);
    }

    /** The chosen effect, over the keys; the typing itself is started by the caller. */
    private ly.emad.midad.keys.KeyRules.Plan showFx(Suggester.Sug s, String value, boolean secret, int fx) {
        ly.emad.midad.keys.KeyRules.Plan plan = ly.emad.midad.keys.KeyRules.plan(fx, value, secret);
        // a password only as a fixed row of dots, whatever its length
        KeepFx.Run r = new KeepFx.Run(fx, SystemClock.uptimeMillis(), secret ? KeepFx.DOTS : s.text, s, plan);
        popups.getLocationInWindow(lp);
        column.getLocationInWindow(loc);
        float l = loc[0] - lp[0], t = loc[1] - lp[1];
        r.k.set(l, t, l + column.getWidth(), t + column.getHeight());
        bar.getLocationInWindow(loc);
        l = loc[0] - lp[0];
        t = loc[1] - lp[1];
        RectF cell = null;
        List<Suggester.Sug> on = bar.items();
        for (int i = 0; i < on.size(); i++) if (s.data.equals(on.get(i).data)) cell = bar.visibleCell(i);
        if (cell == null) cell = new RectF(bar.getWidth() / 2f - look.dp(50), 0, bar.getWidth() / 2f + look.dp(50), bar.getHeight());
        r.chip.set(l + cell.left + look.dp(3), t + cell.top + look.dp(5), l + cell.right - look.dp(3), t + cell.bottom - look.dp(5));
        keepRun = r;
        bar.keepRun(r);
        popups.keepFx(r, bar);
        if (fx == 2) { caretAt(appEditor.caret()); appEditor.watchCaret(true); }
        return plan;
    }

    /** From the field's app, only while a value flies to it. */
    public void caretMoved(android.view.inputmethod.CursorAnchorInfo a) {
        if (keepRun == null || a == null) return;
        float x = a.getInsertionMarkerHorizontal(), t = a.getInsertionMarkerTop(), b = a.getInsertionMarkerBottom();
        if (Float.isNaN(x) || Float.isNaN(t) || Float.isNaN(b)) return;
        float[] q = {x, (t + b) / 2f};
        a.getMatrix().mapPoints(q);
        caretAt(q);
    }

    private void caretAt(float[] screen) {
        if (keepRun == null || screen == null) return;
        popups.getLocationOnScreen(lp);
        keepRun.caret = new float[]{screen[0] - lp[0], screen[1] - lp[1]};
    }

    private final Runnable caretLive = new Runnable() {
        @Override public void run() { if (keepRun != null && typer.busy()) { caretAt(appEditor.caret()); h.postDelayed(this, 40); } }
    };

    /** Another field, his own key, a value the field didn't take: the effect leaves at once. */
    private void cutFx() {
        if (keepRun == null) return;
        if (keepRun.cut == 0) keepRun.cut = SystemClock.uptimeMillis();
        h.removeCallbacks(keepOver);
        h.postDelayed(keepOver, 160);
    }

    private void endFx() {
        h.removeCallbacks(keepOver);
        if (keepRun == null) return;
        fxLast = keepRun.fx + " " + keepRun.frames + " " + (keepRun.caret == null ? 0 : 1);
        if (keepRun.fx == 2) appEditor.watchCaret(false);
        keepRun = null;
        bar.keepRun(null);
        popups.keepFx(null, bar);
    }

    // ---- the settings page «تأثيرات الكتابة»: a made-up number and password in the test keyboard
    private static final String TRY_NUMBER = "0910000001";
    private boolean tryKeep;

    public void tryKeep(boolean on) { tryKeep = on && live; endFx(); typer.stop(); updateSuggestions(); }

    public void playKeep(boolean secret) {
        List<Suggester.Sug> l = tryKeep ? keepItems() : null;
        if (l == null) return;
        typer.stop();
        typeKeep(l.get(secret ? 1 : 0), secret ? KeepFx.DOTS : TRY_NUMBER);
    }

    private List<Suggester.Sug> keepItems() {
        if (tryKeep) {
            List<Suggester.Sug> l = new ArrayList<>();
            l.add(new Suggester.Sug(TRY_NUMBER, Suggester.Sug.KEEP, "try-phone", null, 0));
            l.add(new Suggester.Sug("كلمة المرور", Suggester.Sug.KEEP, "try-pass", null, 1));
            return l;
        }
        if (keepKind == ly.emad.midad.keys.KeyRules.NONE && codeLook == null || keepApp == null) return null;
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        if (v == null) return null;
        List<Suggester.Sug> codes = codeItems(v);
        ly.emad.midad.keys.CodeMark mark = codes == null ? null : v.mark(keepApp, codeLook);
        // the code's own field: the code alone, his phone numbers gone from there
        if (mark != null && mark.code != null && !mark.saved) return codes;
        if (keepKind == ly.emad.midad.keys.KeyRules.MAYBE && !typer.busy() && keepRun == null && editor.before(1).length() + editor.after(1).length() > 0) return null;
        List<Suggester.Sug> l = new ArrayList<>();
        for (Object o : v.items(keepApp, keepKind)) {
            if (o instanceof ly.emad.midad.keys.KeyVault.Phone) {
                ly.emad.midad.keys.KeyVault.Phone p = (ly.emad.midad.keys.KeyVault.Phone) o;
                l.add(new Suggester.Sug(p.number, Suggester.Sug.KEEP, p.id, null, 0));
            } else {
                ly.emad.midad.keys.KeyVault.Pass p = (ly.emad.midad.keys.KeyVault.Pass) o;
                l.add(new Suggester.Sug(p.name, Suggester.Sug.KEEP, p.id, null, 1));
            }
        }
        if (codes != null) l.addAll(codeKind == ly.emad.midad.keys.KeyRules.LAST || mark != null && mark.saved && mark.code == null ? l.size() : 0, codes);
        return l.isEmpty() ? null : l;
    }

    private List<Suggester.Sug> codeItems(ly.emad.midad.keys.KeyVault v) {
        if (codeLook == null || !ly.emad.midad.keys.KeyVault.secure(ctx) || screenLocked()) return null;
        List<Suggester.Sug> l = new ArrayList<>();
        for (ly.emad.midad.keys.KeyVault.Pass p : v.codes(keepApp)) l.add(new Suggester.Sug(p.name, Suggester.Sug.KEEP, p.id, null, 1));
        return l.isEmpty() ? null : l;
    }

    private void useKeep(Suggester.Sug s, boolean allowed) {
        if (tryKeep) { if (!typer.busy()) playKeep(s.n == 1); return; }
        if (typer.busy() || codeTyper.busy() || info == null || keepApp == null) return;
        h.removeCallbacks(codeAuto);
        ly.emad.midad.keys.KeyVault v = ly.emad.midad.keys.KeyVault.now(ctx);
        if (v == null) return;
        if (s.n == 1 && v.ask && !allowed) {
            try {
                ctx.startActivity(new Intent().setClassName(ctx, "ly.emad.midad.app.KeysActivity").putExtra("ask", s.data).putExtra("pkg", info.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            } catch (Throwable ignored) { }
            return;
        }
        ly.emad.midad.keys.KeyVault.Pass code = s.n == 1 ? v.pass(s.data) : null;
        if (code != null && code.code) { typeCode(s); return; }
        codeOther(true);
        String value = v.take(s.data, info.packageName);
        if (value == null) { say(s.n == 1 ? "تعذّر فتح كلمة المرور. اكتبها من جديد في «المحفوظات»" : "تعذّر فتح الرقم"); return; }
        smartUndo = null;
        otpLeft = null;
        keepPkg = info.packageName;
        keepType = info.inputType;
        typeKeep(s, value);
    }

    private void say(String s) {
        try { android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ 3.1.17 a code leaves for good
    /** The code (its id, never its digits) that was used or closed last. */
    private String otpDoneId;
    /** The digits of the code just used or closed, for DONE_MS only: رسائلي copies each new code by itself, and that copy can
     *  reach the keyboard a moment after the code was typed. */
    private String doneCode;
    static final long DONE_MS = 5_000;
    private final Runnable doneForget = () -> doneCode = null;
    /** Fields seen without the code since it came, so a code already in the field before that isn't read as «typed now». */
    private final java.util.HashSet<String> codeMissing = new java.util.HashSet<>();
    private int typedOtp, typedSecret;

    /** Used (by a tap, by his own keys, by a paste or by the app itself) or closed: the code goes from both of its places, the
     *  one handed over by رسائلي and its copy in the pill, and رسائلي forgets it. Before, the copy رسائلي makes of each code
     *  took its place in the bar once it was used, for the rest of the five minutes. */
    private void codeGone(String code) {
        if (code == null) return;
        if (otp != null && code.equals(otp.code)) {
            String id = otp.id;
            otp = null;
            otpDoneId = id;
            h.removeCallbacks(otpExpire);
            if (onOtpUsed != null) try { onOtpUsed.accept(id); } catch (Throwable ignored) { }
        }
        if (code.equals(secretCode)) {
            ChipClosed.close(ctx, secretAt > 0 ? secretAt : System.currentTimeMillis());
            secretCode = null;
            h.removeCallbacks(secretExpire);
        }
        codeMissing.clear();
        typedOtp = typedSecret = 0;
        doneCode = code;
        h.removeCallbacks(doneForget);
        h.postDelayed(doneForget, DONE_MS);
    }

    /** × on the code: it goes at once and types nothing. Whatever was copied until now stays out of the bar too (his rule of
     *  27 Dec: nothing older takes its place); the clipboard and «الصور» keep it. A code that comes later shows. */
    private void closeOtp() {
        ly.emad.midad.otp.Otp o = otp;
        if (o != null) codeGone(o.code);
        secretCode = null;
        h.removeCallbacks(secretExpire);
        ChipClosed.close(ctx, System.currentTimeMillis());
        afterEdit();
    }

    /** The code is in the field now and wasn't before: he typed or pasted it, or the app read it from the message. */
    private void seeCode() {
        if (otp == null && secretCode == null) { if (!codeMissing.isEmpty()) codeMissing.clear(); return; }
        if (live || passwordField || otpKind == ly.emad.midad.otp.Otp.NONE || searching()) return;
        CharSequence b = editor.before(40);
        for (String c : new String[]{otp == null ? null : otp.code, secretCode}) {
            if (c == null) continue;
            String key = fieldIdWas + "/" + fieldPkgWas + "/" + c;
            if (!ly.emad.midad.otp.Otp.endsWithCode(b, c)) codeMissing.add(key);
            else if (codeMissing.contains(key)) { codeGone(c); return; }
        }
    }

    /** One of his keys: the whole code typed by hand, also one digit to a box. */
    private void codeKey(String text) {
        if (otp != null) {
            typedOtp = ly.emad.midad.otp.Otp.typedNext(otp.code, typedOtp, text);
            if (typedOtp == otp.code.length()) { codeGone(otp.code); return; }
        } else typedOtp = 0;
        if (secretCode != null) {
            typedSecret = ly.emad.midad.otp.Otp.typedNext(secretCode, typedSecret, text);
            if (typedSecret == secretCode.length()) codeGone(secretCode);
        } else typedSecret = 0;
    }

    /** 3.1.17: the screen is on again: a code whose time ended meanwhile goes. */
    @Override public void onBarWake() { if (!destroyed && (otp != null || secretCode != null)) requestSuggestions(); }

    private int startSeq;

    /** Android has moved the keyboard to another field (its InputConnection now writes there), before the keys start on it.
     *  Seen on Android 17: the next box's start can come more than 220 ms after the focus moved, so the check of the box just
     *  filled read the new, empty box, took it for a box that kept nothing and dropped the rest of the code («5» in six
     *  boxes). Counting the field here makes that check stand aside, and the rest waits for the next box. */
    public void inputMoved() { startSeq++; yesCutNow(); typer.stop(); codeTyper.away(); }

    /** Test mode only: the field starts and the code carry, in order (for the six-box check). */
    private String otpTrace = "";
    public void trace(String s) {
        if (!ly.emad.midad.core.TestMode.on(ctx)) return;
        String t = otpTrace + " " + (android.os.SystemClock.uptimeMillis() % 100000) + ":" + s;
        otpTrace = t.length() > 700 ? t.substring(t.length() - 700) : t;
    }
    private static int len(String s) { return s == null ? 0 : s.length(); }

    /** Commits part of a code. In a number or code field the rest after its first character is kept for a moment, in case
     *  this is a one-digit box and the app moves the focus to the next one (which may happen before the check below). */
    private void typeCodePart(String part) {
        editor.commit(part);
        boolean boxes = otpKind == ly.emad.midad.otp.Otp.NUMBER || otpKind == ly.emad.midad.otp.Otp.CODE;
        otpLeft = boxes && part.length() > 1 ? part.substring(1) : null;
        otpLeftUntil = System.currentTimeMillis() + carryMs();
        trace("T k" + otpKind + " L" + len(otpLeft) + " s" + startSeq);
        final int seq = startSeq;
        h.postDelayed(() -> checkOtpLeft(part, seq), 220);
    }

    /** Still in the same field: it took the whole part (nothing left) or only its first characters. */
    private void checkOtpLeft(String typed, int seq) {
        if (seq != startSeq) { trace("C bail s" + startSeq); return; }   // the focus moved on: the rest waits for the next box
        CharSequence bb = editor.before(typed.length() + 4);
        if ((bb == null || bb.length() == 0) && !ly.emad.midad.core.TestMode.flag(ctx, "no_move_count")) {
            // the box just filled reads empty: the app has already moved its focus on and the old connection answers nothing,
            // before Android tells the keyboard (seen on Android 17, «5» in six boxes). The rest keeps waiting for the next box.
            // Asked once more later: still the same field and still empty means the box really took nothing, and then nothing
            // more is typed, as before.
            trace("C keep b" + (bb == null ? -1 : 0));
            h.postDelayed(() -> {
                if (seq != startSeq) { trace("C2 bail s" + startSeq); return; }
                CharSequence b2 = editor.before(typed.length() + 4);
                if (b2 == null || b2.length() == 0) { otpLeft = null; trace("C2 drop"); }
                else { String l2 = ly.emad.midad.otp.Otp.leftAfter(typed, b2); otpLeft = l2.isEmpty() ? null : l2; trace("C2 L" + len(otpLeft)); }
            }, 600);
            return;
        }
        String left = ly.emad.midad.otp.Otp.leftAfter(typed, bb);
        otpLeft = left.isEmpty() ? null : left;
        trace("C L" + len(otpLeft) + " b" + (bb == null ? -1 : bb.length()));
        otpLeftUntil = System.currentTimeMillis() + carryMs();
    }

    /** The rest of a split code waits for the next box this long at most. It used to be 1.5 s, which a busy phone can miss
     *  (the emulator once took 1.3 s on one step and the last four digits were lost); what really ends the wait is the
     *  chain itself: a key he types, or a field that isn't a code or number box. */
    static final long OTP_CARRY_MS = 30_000;

    /** Test mode only: «midad_otp_carry_ms» brings the old wait back, so the check can show it failing before the fix. */
    private long carryMs() {
        try {
            if (ly.emad.midad.core.TestMode.on(ctx)) {
                String v = android.provider.Settings.Global.getString(ctx.getContentResolver(), "midad_otp_carry_ms");
                if (v != null && !v.isEmpty()) return Long.parseLong(v.trim());
            }
        } catch (Throwable ignored) { }
        return OTP_CARRY_MS;
    }

    /** A new field after a one-digit box: its next character goes in, while the boxes keep moving on. */
    private void otpNextBox() {
        String left = otpLeft;
        trace("N k" + otpKind + " L" + len(left) + " s" + startSeq);
        if (left != null && !left.isEmpty())
            otpNextLine = (System.currentTimeMillis() - (otpLeftUntil - carryMs())) + "ms" + (System.currentTimeMillis() > otpLeftUntil ? " late" : "");
        if (left == null || left.isEmpty() || System.currentTimeMillis() > otpLeftUntil) { otpLeft = null; return; }
        // a field that isn't a code or number box ends the chain
        if (otpKind != ly.emad.midad.otp.Otp.NUMBER && otpKind != ly.emad.midad.otp.Otp.CODE) { otpLeft = null; return; }
        // a box that already has its digit (Android can start the same box twice while the app moves the focus on) keeps
        // the rest waiting for the next empty box, instead of dropping it (seen once on Android 14: «59» then nothing)
        CharSequence b = editor.before(4), a = editor.after(4);
        if ((b != null && b.length() > 0) || (a != null && a.length() > 0)) { otpNextLine += " full"; return; }
        otpLeft = null;
        typeCodePart(left);
    }

    private List<Suggester.Sug> ownItems(CharSequence before) {
        String b = before == null ? "" : before.toString();
        if (emojiOne != null) {
            if (b.equals(emojiOneAt) && b.endsWith(emojiOne)) {
                List<Suggester.Sug> l = new ArrayList<>();
                for (int n : EMOJI_TIMES) l.add(new Suggester.Sug(emojiOne + " ×" + n, Suggester.Sug.EMOJI_X, emojiOne, null, n));
                return l;
            }
            emojiOne = null;
        }
        return null;
    }

    /** 3.1.9: the newest picture shown in the pill (kept for the tap). */
    private ly.emad.midad.clip.Pics.Pic chipPic;
    /** The time of the copy or picture in the pill now (what × closes up to). */
    private long chipTime;
    /** For the test file: the times of the newest copy and picture the pill looked at, shown or not. */
    private long seenText, seenPic;

    /** 3.1.9 his words «ليش بعد نكتب نس منسوخ يعقد يختفي»: in 3.1.8 the pill showed only while no word was being typed (a
     *  letter brought the suggestions or the tools without it), so it came and went between words. Now it is its own part of
     *  the bar and stays, beside the words or the tools, until it is used, closed with × or replaced by a newer copy: the
     *  newest of the copied text and the newest picture (a copied picture or a screenshot) he hasn't sent yet. Never in a
     *  password field (noChip), with the clipboard locked, or (a picture) on the lock screen.
     *  3.1.20: also in the fields that want no word suggestions (search boxes, numbers, phone numbers), which had no pill. On the
     *  lock screen those stay without it, as they were. */
    private Suggester.Sug chipItem() {
        chipPic = null;
        chipTime = 0;
        Suggester.Sug sec = secretItem();
        if (sec != null) return sec;
        if (!src.b(Prefs.CLIP_CHIP, true) || noChip || noSuggest && screenLocked() || ly.emad.midad.clip.ClipTabs.locked(ctx)) return null;
        ly.emad.midad.clip.ClipRules.Item it = null;
        try { it = ly.emad.midad.clip.ClipStore.latest(ctx); } catch (Throwable ignored) { }
        // 3.1.14: × closes the pill as a whole: nothing up to the closed item's time comes back in it (was one closed id,
        // so closing the text brought the picture back and closing the picture brought the text back)
        long closed = ChipClosed.get(ctx);
        seenText = it == null ? 0 : it.time;
        if (it != null && !ChipClosed.shows(it.time, closed)) it = null;
        ly.emad.midad.clip.Pics.Pic p = null;
        if (!screenLocked()) {
            try { p = ly.emad.midad.clip.Pics.newest(ctx, src); } catch (Throwable ignored) { }
        }
        seenPic = p == null ? 0 : p.time;
        if (p != null && !ChipClosed.shows(p.time, closed)) p = null;
        int type = info == null ? 0 : info.inputType;
        if (p != null && (it == null || p.time > it.time)) {
            if (ChipField.digitsOnly(type)) return null;   // a number field takes no picture, and nothing older takes its place
            chipPic = p;
            chipTime = p.time;
            return new Suggester.Sug(p.isShot() ? "لقطة شاشة" : "صورة", Suggester.Sug.PIC, p.id, null, 0);
        }
        if (it == null || !ChipField.takes(type, it.text)) return null;
        chipTime = it.time;
        return new Suggester.Sug(it.text.replace('\n', ' ').trim(), Suggester.Sug.CLIP, it.id, it.text, 0);
    }

    private boolean screenLocked() {
        try {
            android.app.KeyguardManager km = ctx.getSystemService(android.app.KeyguardManager.class);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable t) { return false; }
    }

    // ------------------------------------------------------------------ 3.1.10 a code he copied himself
    /** His video (Dec 25): «نسخ الرمز» under a bank's code in رسائلي, then a payment page with nothing to paste. رسائلي marks
     *  that copy secret, and مِداد dropped every secret copy (and every copy equal to the handed-over code), so it reached
     *  neither the bar nor the clipboard. Now a secret copy that is a code is kept here, in memory only (never in the history,
     *  a file or a log), for 5 minutes from the copy: it shows in the pill in any field that may take a code (a code, number or
     *  text field, and a password field only when it says it is for a code), one tap types it, then it is gone. */
    private String secretCode;
    private long secretAt;
    private final Runnable secretExpire = () -> { secretCode = null; if (!destroyed) updateSuggestions(); };

    public void secretCopied(String text, long at) {
        h.removeCallbacks(secretExpire);
        String code = ly.emad.midad.otp.Otp.pastableCode(text);
        long now = System.currentTimeMillis();
        long t = at > 0 && at <= now + 5_000 ? Math.min(at, now) : now;
        typedSecret = 0;
        if (code != null && code.equals(doneCode)) {
            // 3.1.17: رسائلي's own copy of the code just used or closed, arriving after it
            secretCode = null;
            ChipClosed.close(ctx, t);
        }
        else if (code == null || now - t >= ly.emad.midad.otp.Otp.FIVE_MIN) { secretCode = null; secretAt = 0; }
        else {
            secretCode = code;
            secretAt = t;
            h.postDelayed(secretExpire, ly.emad.midad.otp.Otp.FIVE_MIN - (now - t) + 100);
        }
        if (!destroyed) updateSuggestions();
    }

    private Suggester.Sug secretItem() {
        String c = secretCode;
        if (c == null) return null;
        if (System.currentTimeMillis() - secretAt >= ly.emad.midad.otp.Otp.FIVE_MIN) { secretCode = null; return null; }
        if (otpKind == ly.emad.midad.otp.Otp.NONE || screenLocked() || live) return null;
        return new Suggester.Sug(c, Suggester.Sug.SECRET, c, null, 0);
    }

    private void useSecret() {
        String c = secretCode;
        secretCode = null;
        h.removeCallbacks(secretExpire);
        if (c == null) { updateSuggestions(); return; }
        ChipClosed.close(ctx, secretAt > 0 ? secretAt : System.currentTimeMillis());   // used: nothing older takes its place
        codeGone(c);
        codeOther(false);
        smartUndo = null;
        typeCodePart(c);
        afterEdit();
    }

    /** 3.1.9: a copy or a picture came in while the keyboard shows: the pill follows at once. */
    public void clipRefresh() { if (!destroyed) updateSuggestions(); }

    private void updateSuggestions() {
        long t0 = Timing.start();
        try { updateSuggestionsTimed(); } finally { Timing.end("suggest", t0); }
    }

    private void updateSuggestionsTimed() {
        if (destroyed) return;
        editRow.setRtl(barRtl());
        List<Suggester.Sug> l = null;
        sugFor = "";
        seeCode();
        List<Suggester.Sug> code = lensActive || searching() ? null : otpItems();
        List<Suggester.Sug> keep = lensActive || searching() ? null : keepItems();
        // several at once: the code that just came, then his saved numbers or passwords; the pill of a copied code stays first
        if (code != null && keep != null) { l = new ArrayList<>(code); l.addAll(keep); }
        else if (code != null) l = code;
        else if (keep != null) l = keep;
        else if (sug != null && !noSuggest && !lensActive && !searching()) {
            try {
                if (editor.selected().length() == 0) {
                    // a long look back: the words of this field count first in the suggestions
                    CharSequence b = editor.before(800);
                    seenText(b);
                    l = ownItems(b);
                    if (l == null && !privateField) {
                        l = sug.suggest(src, b, lang);
                        // an e-mail or a link isn't a word with a slip
                        if (l != null && noCorrect) { l = new ArrayList<>(l); l.removeIf(x -> x.kind == Suggester.Sug.CORRECTION); }
                    }
                    String bs = b == null ? "" : b.toString();
                    int i = bs.length();
                    while (i > 0 && !Character.isWhitespace(bs.charAt(i - 1))) i--;
                    sugFor = bs.substring(i);
                }
            } catch (Throwable ignored) { }
        }
        try { bar.setKeyHeight(kv.baseKey() - look.dp(9)); } catch (Throwable ignored) { }
        // the pill: not beside a code from رسائلي, the emoji counts, the lens or the emoji search
        boolean emojiStrip = l != null && !l.isEmpty() && l.get(0).kind == Suggester.Sug.EMOJI_X;
        Suggester.Sug chip = code != null || emojiStrip || lensActive || searching() ? null : chipItem();
        if (chip == null) chipPic = null;
        // 3.1.21: the copied text's buttons, right after the copy and whenever the bar has no words. Right after a copy the next
        // words wait until he writes a letter (a word half written keeps its suggestions)
        List<String[]> acts = chipActs(chip);
        if (!acts.isEmpty() && keep == null && chip.data.equals(actsFor) && sugFor.isEmpty()) l = null;
        bar.setActs(acts);
        bar.set(l, keep != null ? 12 : clamp(src.i(Prefs.SUG_COUNT, 3), 1, 7), barRtl(), chip);
        keepOverAutofill();
        if (chipPic != null) {
            try { bar.setChipThumb(ly.emad.midad.clip.Pics.thumb(ctx, chipPic, Math.round(look.dp(48)))); } catch (Throwable ignored) { }
        }
        out.schedule();
    }

    // ================================================================== key actions
    @Override public void onPress(KeyDef k) { fb.key(k); }

    /** 3.1.6 smart touch: {letter typed, letter tapped, text before the cursor right after} — one ⌫ then types the tapped one. */
    private String[] smartUndo;
    String smartLast = "";                       // test hook: «tapped>typed» of the last choice

    private boolean smartOn() {
        return src.b(Prefs.SMART_TOUCH, false) && SmartTouch.fieldAllows(info == null ? 0x1 : info.inputType) && !noCorrect
                && !passwordField && !searching() && sug != null && page.equals(lang);
    }

    @Override public void onTextAlt(KeyDef k, String text, String alt) {
        if (!smartOn()) { onText(k, text); return; }
        String word = TextLogic.currentWord(editor.before(60));
        String pick = SmartTouch.choose(word, text, alt, p -> sug.knownPrefix(p));
        if (pick.equals(text)) { smartLast = text + ">" + text; onText(k, text); return; }
        onText(k, pick);
        CharSequence b = editor.before(60);
        smartUndo = new String[]{pick, text, b == null ? "" : b.toString()};
        smartLast = text + ">" + pick;
    }

    @Override public void onText(KeyDef k, String text) {
        typer.rush();
        codeTyper.stop();
        cutFx();
        smartUndo = null;
        if (otpLeft != null) trace("U text");
        otpLeft = null;                         // he types himself: a code still waiting for the next box is dropped
        if (text == null || text.isEmpty()) return;
        codeKey(text);
        if (TextLogic.isEndPunct(text)) {
            // 3.1.15: a word ended by a full stop, a comma or a question mark is finished like one ended by a space
            if (typing) {
                CharSequence b = editor.before(ly.emad.midad.text.SentenceTracker.READ);
                String w = TextLogic.currentWord(b);
                if (!w.isEmpty()) wordDone(b, wordTyped(w));
            }
        } else if (Character.isLetter(text.codePointAt(0))) typing = true;
        actsFor = null;                         // he writes: the words have the bar again, the pill stays
        editor.commit(text);
        codeHand(text);
        if (shift == 1 && "en".equals(page)) { shift = 0; updateKv(); }
        afterEdit();
    }

    @Override public void onCommand(KeyDef k, String cmd, boolean longPress) {
        if (cmd == null) return;
        typer.rush();
        codeTyper.stop();
        h.removeCallbacks(codeAuto);
        cutFx();
        if (otpLeft != null) trace("U cmd");
        otpLeft = null;
        if (!Cmd.DELETE.equals(cmd)) smartUndo = null;
        if (longPress) fb.longPress();
        switch (cmd) {
            case Cmd.SHIFT: doShift(); break;
            case Cmd.DELETE: doDelete(); codeSize(); break;
            case Cmd.ENTER: sentByEnter(); editor.enter(); afterEdit(); break;
            case Cmd.SPACE: doSpace(); break;
            case Cmd.LANG: switchLang(1, -1); break;
            case Cmd.SYMBOLS: setPage("sym1"); break;
            case Cmd.NUMPAD: setPage("numpad"); break;
            case Cmd.LETTERS: closePanelQuiet(); setPage(lang); break;
            case Cmd.NEXT: setPage(nextSym(page)); break;
            case Cmd.PREV: setPage(prevSym(page)); break;
            case Cmd.EMOJI: openPanel("emoji"); break;
            case Cmd.CLIPBOARD: openPanel("clipboard"); break;
            case Cmd.TEXT_MENU: openPanel("text_menu"); break;
            case Cmd.TRANSLATE: toggleStrip(); break;
            case Cmd.MORE: openPanel("more"); break;
            case Cmd.SCAN:
                closePanelQuiet();
                if (!live) try {
                    ctx.startActivity(new Intent().setClassName(ctx, "ly.emad.midad.app.ScanTextActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                } catch (Throwable ignored) { }
                out.schedule();
                break;
            case MoreMenu.EDIT_KEYS:
                if (!live) try {
                    ctx.startActivity(new Intent().setClassName(ctx, "ly.emad.midad.app.MainActivity").putExtra("page", "editor")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
                } catch (Throwable ignored) { }
                break;
            case Cmd.TASHKEEL: onText(k, "\u0651"); break;
            case Cmd.TATWEEL: doTatweel(); break;
            case Cmd.SETTINGS:
                if (!live) try {
                    Intent i = new Intent().setClassName(ctx, "ly.emad.midad.app.MainActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    ctx.startActivity(i);
                } catch (Throwable ignored) { }
                break;
            default: runEdit(cmd);
        }
    }

    /** 3.1.15: Enter sends the message or ends the line: its last word is finished. */
    private void sentByEnter() {
        if (!teaches || searching()) return;
        try { sug.sent(editor.before(ly.emad.midad.text.SentenceTracker.READ), typing); } catch (Throwable ignored) { }
        typing = false;
    }

    /** Copy / paste / cut / select all / select word (keys and the text menu). */
    void runEdit(String cmd) {
        switch (cmd) {
            case Cmd.COPY: { String sel = selectedNow(); editor.contextAction(android.R.id.copy); keepCopy(sel); break; }
            case Cmd.CUT: { lastDeleteAt = SystemClock.uptimeMillis(); String sel = selectedNow(); editor.contextAction(android.R.id.cut); keepCopy(sel); break; }
            case Cmd.PASTE:
                editor.contextAction(android.R.id.paste);
                try { ly.emad.midad.clip.ClipStore.onPasted(ctx, null); } catch (Throwable ignored) { }
                break;
            case Cmd.SELECT_ALL: editor.contextAction(android.R.id.selectAll); break;
            case Cmd.SELECT_WORD: selectWord(); break;
            case Cmd.COPY_WORD: wordCopy(false); break;
            case Cmd.CUT_WORD: wordCopy(true); break;
            case Cmd.WORD_START: wordCursor(0); break;
            case Cmd.WORD_MID: wordCursor(1); break;
            case Cmd.WORD_END: wordCursor(2); break;
            case Cmd.TEXT_MENU: openPanel("text_menu"); return;
            default: return;
        }
        afterEdit();
    }

    static String nextSym(String p) {
        switch (p) {
            case "sym1": return "sym2";
            case "sym2": return "sym3";
            case "sym3": return "sym3";
            default: return "sym1";
        }
    }

    static String prevSym(String p) {
        switch (p) {
            case "sym3": return "sym2";
            case "sym2": return "sym1";
            default: return "sym1";
        }
    }

    private void setPage(String p) {
        if (p == null || p.equals(page)) { out.schedule(); return; }
        page = p;
        updateKv();
        out.schedule();
    }

    private void doShift() {
        if (!"en".equals(page)) return;
        long now = SystemClock.uptimeMillis();
        if (shift == 2) shift = 0;
        else if (shift == 1) shift = now - lastShiftTap < 350 ? 2 : 0;
        else shift = 1;
        lastShiftTap = now;
        updateKv();
        out.schedule();
    }

    /** «ـ» types after anything (3.1.3, his words «زر المد … لايعمل»: 3.1 refused after ا د ذ ر ز و ة ء, a space and an empty
     *  field); held, it repeats until he lifts (Gestures). */
    private void doTatweel() {
        editor.commit("\u0640");
        afterEdit();
    }

    private void doDelete() {
        if (typedOtp > 0) typedOtp--;
        if (typedSecret > 0) typedSecret--;
        lastDeleteAt = SystemClock.uptimeMillis();
        String[] su = smartUndo;
        smartUndo = null;
        if (su != null) {
            CharSequence b = editor.before(60);
            if (b != null && b.toString().equals(su[2])) {
                // one ⌫ right after smart touch changed a letter: the letter he tapped comes back
                editor.replaceBefore(su[0].length(), su[1]);
                smartLast = su[0] + "<" + su[1];
                afterEdit();
                return;
            }
        }
        if (multE != null) {
            String e = multE;
            int n = multN;
            String at = multAt;
            multE = null;
            CharSequence b = editor.before(800);
            if (b != null && b.toString().equals(at)) {
                // one ⌫ right after ×n: back to the one he typed (his case «غلطت وتبي ترجّع واحد»)
                String bs = b.toString();
                int k = 0;
                int len = bs.length();
                while (k < n && len >= e.length() && bs.startsWith(e, len - e.length())) { len -= e.length(); k++; }
                if (k > 1) {
                    editor.deleteBefore((k - 1) * e.length());
                    afterEdit();
                    return;
                }
            }
        }
        int n = TextLogic.deleteLen(editor.before(32));
        editor.deleteBefore(Math.max(1, n));
        afterEdit();
    }

    /** 3.1.16 his words «نبيش يصحح لما نضغط سبيس نبيه يقترح فقط»: a space only ends the word, which stays exactly as he typed it. */
    private void doSpace() {
        CharSequence b = editor.before(ly.emad.midad.text.SentenceTracker.READ);
        String word = TextLogic.currentWord(b);
        editor.commit(" ");
        if (!word.isEmpty()) wordDone(b, wordTyped(word));
        if (shift == 1 && "en".equals(page)) { shift = 0; updateKv(); }
        afterEdit();
    }

    /** He ended word himself: one of his words from now on. False = not learned (a private field, or it looks like a slip and
     *  waits until he writes it again). */
    private boolean wordTyped(String word) {
        if (sug == null || noLearn || searching()) return false;
        try { return sug.typed(word, lang); } catch (Throwable t) { return false; }
    }

    /** 3.1.16: he tapped the right spelling of the word he had already ended (s.data, then s.full): the word is swapped and what
     *  ended it stays. Nothing happens when the text changed meanwhile. */
    private void swapLast(Suggester.Sug s) {
        CharSequence b = editor.before(ly.emad.midad.text.SentenceTracker.READ);
        String t = b == null ? "" : b.toString(), done = s.data + s.full;
        if (t.endsWith(done) && TextLogic.currentWord(t.substring(0, t.length() - s.full.length())).equals(s.data)) {
            editor.replaceBefore(done.length(), s.text + s.full);
            if (sug != null && !noLearn) try { sug.picked(src, s.data, s.text, lang); } catch (Throwable ignored) { }
            wordDone(t.substring(0, t.length() - done.length()) + s.text, false);
        }
        afterEdit();
    }

    /** 3.1.6: copies (or cuts) the whole word around the cursor; after a copy the cursor goes back where it was. */
    private void wordCopy(boolean cut) {
        int[] s = editor.selection();
        if (s[0] < 0) return;
        int cur = Math.min(s[0], s[1]);
        int[] w = TextLogic.wordAround(editor.before(200), editor.after(200));
        if (w == null) return;
        if (!editor.select(cur + w[0], cur + w[1])) return;
        String word = selectedNow();
        if (word.isEmpty()) {
            String all = String.valueOf(editor.before(200)) + editor.after(200);
            int b0 = String.valueOf(editor.before(200)).length();
            word = all.substring(Math.max(0, b0 + w[0]), Math.min(all.length(), b0 + w[1]));
        }
        keepCopy(word);
        if (cut) editor.contextAction(android.R.id.cut);
        else {
            editor.contextAction(android.R.id.copy);
            editor.select(s[0], s[1]);
        }
    }

    private String selectedNow() {
        CharSequence s = editor.selected();
        return s == null ? "" : s.toString();
    }

    /** 3.1.6 his words «لما نسخ بحرف مخصصه للنسخ زي ن يعطي تم نسخ ومانلقاش ف حافطة»: a copy or cut made by the keyboard goes
     *  into the history straight away, from the text the keyboard itself copied. It no longer depends only on the phone telling
     *  the keyboard that the clipboard changed, which his phone doesn't do for every copy. Never a password or a code. */
    private void keepCopy(String text) {
        if (text == null || text.trim().isEmpty() || passwordField || isOtp(text)) return;
        try { ly.emad.midad.clip.ClipStore.onCopied(ctx, text); } catch (Throwable ignored) { }
    }

    /** 3.1.6: the cursor to the start (0), middle (1) or end (2) of the word around it. */
    private void wordCursor(int where) {
        int[] s = editor.selection();
        if (s[0] < 0) return;
        int cur = Math.min(s[0], s[1]);
        CharSequence b = editor.before(200), a = editor.after(200);
        int[] w = TextLogic.wordAround(b, a);
        if (w == null) return;
        int to = TextLogic.wordPoint(b, a, w, where);
        editor.select(cur + to, cur + to);
    }

    private void selectWord() {
        CharSequence b = editor.before(200), a = editor.after(200);
        int[] w = TextLogic.wordAround(b, a);
        if (w == null) return;
        int[] s = editor.selection();
        if (s[0] < 0) return;
        int cur = Math.min(s[0], s[1]);
        editor.select(cur + w[0], cur + w[1]);
    }

    /** step = +1 next language / -1 previous; dir = the side the old keys leave to in the transition. */
    private void switchLang(int step, int dir) {
        if (langs.size() < 2) return;
        int i = Math.max(0, langs.indexOf(lang)), n = langs.size();
        String next = langs.get(((i + (step >= 0 ? 1 : -1)) % n + n) % n);
        String eff = src.s(Prefs.LANG_EFFECT, "slide");
        int ms = "none".equals(eff) ? 0 : KbGeom.duration(220, clamp(src.i(Prefs.LANG_SPEED, 100), 25, 300));
        boolean onLetters = KeyboardView.isLetterPage(page);
        if (onLetters && panel == null) kv.startTransition(eff, ms, dir);
        lastEffect = eff;
        lastEffectMs = ms;
        lang = next;
        if (onLetters) page = lang;
        shift = 0;
        updateKv();
        requestSuggestions();
        out.schedule();
    }

    @Override public void onSpaceSwipe(int dir) {
        if (!swipeOn()) return;
        fb.longPress();
        switchLang(dir, dir);
    }

    // ================================================================== lens
    // The lens keeps its own copy of the text around the cursor from the moment it opens, and its own cursor in it (his words:
    // «نبي عملها دقيق»): every step is worked out there, never from what a slow app reports back, so the cursor lands exactly on
    // the letter the lens shows when the finger lifts.
    private String lensText = "";
    private int lensCur, lensAbs0 = -1;

    @Override public void onLensStart() {
        lensActive = true;
        int[] s = editor.selection();
        CharSequence b = editor.before(4000), a = editor.after(4000);
        String bs = b == null ? "" : b.toString(), as = a == null ? "" : a.toString();
        int start = s[0] >= 0 ? Math.min(s[0], s[1]) : -1;
        if (bs.isEmpty() && as.isEmpty() && start != 0) {
            // the field answered with nothing (it can, for a moment, right after a panel closed): ask once more, or the lens
            // opens on an empty text and can't move
            b = editor.before(4000);
            a = editor.after(4000);
            bs = b == null ? "" : b.toString();
            as = a == null ? "" : a.toString();
        }
        if (start >= 0 && s[0] != s[1]) {
            // a selection: the lens starts at its start
            CharSequence sel = editor.selected();
            int n = sel == null ? 0 : sel.length();
            if (as.length() >= n) as = as.substring(n);
            editor.select(start, start);
        }
        lensText = bs + as;
        lensCur = bs.length();
        int pd = TextLogic.paragraphDir(lensText, lensCur);
        lensRtl = pd == 1 || (pd == -1 && "ar".equals(lang));
        lensAbs0 = start >= 0 ? start - bs.length() : -1;
        lensPos = start;
        if (ly.emad.midad.core.TestMode.on(ctx)) lensMoveLine = "start sel " + s[0] + "," + s[1] + " b " + bs.length() + " a " + as.length() + " abs " + lensAbs0;
        fb.longPress();
        showLens();
        h.removeCallbacks(sugTask);
        out.schedule();
    }

    @Override public void onLensMove(int steps, boolean words) {
        if (!lensActive || steps == 0) {
            if (ly.emad.midad.core.TestMode.on(ctx) && lensMoveLine.length() < 900) lensMoveLine += " | skip " + steps + " active " + (lensActive ? 1 : 0);
            return;
        }
        String all = lensText;
        int was = Math.max(0, Math.min(all.length(), lensCur));
        boolean rtl = lensRtl;
        int dir = rtl ? 1 : 0;
        int cur = TextLogic.lensStep(all, was, steps, words, rtl);
        int delta = cur - was;
        boolean log = ly.emad.midad.core.TestMode.on(ctx) && lensMoveLine.length() < 900;
        if (log) lensMoveLine += " | " + steps + " rtl " + (rtl ? 1 : 0) + " dir " + dir + " from " + was + " d " + delta;
        if (delta == 0) { out.schedule(); return; }   // at the start or end: the cursor stays, nothing typed
        lensCur = cur;
        if (lensAbs0 >= 0) {
            lensPos = lensAbs0 + cur;
            boolean ok = editor.select(lensPos, lensPos);
            if (log) lensMoveLine += " sel " + lensPos + " " + (ok ? 1 : 0);
        } else {
            editor.moveCursor(delta);
            if (log) lensMoveLine += " move";
        }
        if (log) { int[] now = editor.selection(); lensMoveLine += " now " + now[0]; }
        fb.tick();
        showLens();
        out.schedule();
    }

    @Override public int onLensRoom(int dir) {
        if (!lensActive) return -1;
        String all = lensText;
        int cur = Math.max(0, Math.min(all.length(), lensCur));
        boolean rtl = lensRtl;
        int before = cur, after = all.length() - cur;
        return (dir > 0) != rtl ? after : before;   // right on screen = later in LTR text, earlier in RTL text
    }

    @Override public void onLensEnd() {
        if (!lensActive) return;
        hideLens();
        requestSuggestions();
        out.schedule();
    }

    private final int[] lb = new int[2], lp2 = new int[2];

    /** The lens sits where the suggestions bar is (his words: «عدسة اليوم نبيها في موقع شريط المقترحات»), so no key is
     *  covered. Overlay coordinates. */
    private RectF barRect() {
        bar.getLocationInWindow(lb);
        popups.getLocationInWindow(lp2);
        float l = lb[0] - lp2[0], t = lb[1] - lp2[1];
        return new RectF(l, t, l + bar.getWidth(), t + bar.getHeight());
    }

    private void showLens() {
        if (bar.getWidth() <= 0) return;
        String all = lensText;
        int cur = Math.max(0, Math.min(all.length(), lensCur));
        String bs = all.substring(Math.max(0, cur - 14), cur), as = all.substring(cur, Math.min(all.length(), cur + 14));
        if (!bs.isEmpty() && Character.isLowSurrogate(bs.charAt(0))) bs = bs.substring(1);
        if (!as.isEmpty() && Character.isHighSurrogate(as.charAt(as.length() - 1))) as = as.substring(0, as.length() - 1);
        int dir = TextLogic.rtlAt(bs, as);
        boolean rtl = dir == 1 || (dir == -1 && "ar".equals(lang));
        // 3.1.12: a password field never shows its letters in the lens, only a dot for each (the cursor still moves)
        if (passwordField) { bs = dots(bs); as = dots(as); rtl = false; }
        popups.showLens(bs, as, rtl, barRect(), look.dp(19));
    }

    private static String dots(String t) {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < t.length(); i++) if (!Character.isLowSurrogate(t.charAt(i))) d.append('•');
        return d.toString();
    }

    private void hideLens() {
        lensActive = false;
        lensPos = -1;
        popups.hideLens();
    }

    @Override public void onVisualChange() { out.schedule(); }

    /** 3.1.13: the bar's words slid (or a touch on it ended): the test state follows, so it never lists words where they were. */
    @Override public void onBarMoved() { out.schedule(); }

    // ================================================================== suggestions
    @Override public void onTool(String cmd) {
        KeyDef k = new KeyDef();
        k.cmd = cmd;
        onCommand(k, cmd, false);
    }

    /** 3.1.3: a word held in the bar leaves his words (it comes back only if he types it again). */
    @Override public void onSugLong(Suggester.Sug s) {
        if (s != null && s.kind == Suggester.Sug.KEEP) {   // a saved one held: its page
            try {
                ctx.startActivity(new Intent().setClassName(ctx, "ly.emad.midad.app.KeysActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) { }
            return;
        }
        if (s == null || sug == null || noLearn) return;
        try { sug.forget(s.text); } catch (Throwable ignored) { }
        lastForgot = s.text;
        try { android.widget.Toast.makeText(ctx, "حُذفت «" + s.text + "» من كلماتك", android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
        requestSuggestions();
        out.schedule();
    }

    private String lastForgot;

    /** × on the newest copy in the bar: hidden until something new is copied. */
    @Override public void onClipClose(Suggester.Sug s) {
        if (s == null) return;
        if (s.kind == Suggester.Sug.EMOJI_X) { emojiOne = null; afterEdit(); return; }
        if (s.kind == Suggester.Sug.OTP) { closeOtp(); return; }
        if (s.kind == Suggester.Sug.SECRET) {
            // the code goes, and so does what it covered: an older copy or picture doesn't take its place
            ChipClosed.close(ctx, secretAt > 0 ? secretAt : System.currentTimeMillis());
            codeGone(s.data);           // 3.1.17: also the same code from رسائلي, which came back once a word was ended
            secretCode = null;
            h.removeCallbacks(secretExpire);
            afterEdit();
            return;
        }
        ChipClosed.close(ctx, chipTime > 0 ? chipTime : System.currentTimeMillis());
        afterEdit();
    }

    /** 3.1.9: the picture in the pill goes into the field; once sent it leaves the pill and the clipboard. A field that takes
     *  no pictures keeps it, with a word why (it wasn't used). */
    private void sendPic() {
        final ly.emad.midad.clip.Pics.Pic p = chipPic;
        if (p == null) return;
        ly.emad.midad.clip.Pics.file(ctx, p, f -> {
            if (destroyed) return;
            boolean ok = false;
            if (f != null) try { ok = editor.commitImage(f, p.mime); } catch (Throwable ignored) { }
            picLast = (ok ? "sent " : f == null ? "unread " : "refused ") + p.id;
            if (ok) ly.emad.midad.clip.Pics.markUsed(ctx, p);
            else try {
                android.widget.Toast.makeText(ctx, f == null ? "تعذّرت قراءة الصورة" : "هذه الخانة لا تقبل الصور", android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
            updateSuggestions();
        });
    }

    /** Test hook: what became of the last picture tap («sent|refused|unread <id>»). */
    String picLast = "-";

    /** Emoji ×n: the one he typed becomes n (a field with a length limit keeps whole emoji only). */
    private void multiplyEmoji(Suggester.Sug s) {
        String e = s.data;
        if (e == null || s.n <= 1) return;
        CharSequence b = editor.before(60);
        if (b == null || !b.toString().endsWith(e)) { emojiOne = null; afterEdit(); return; }
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < s.n; i++) all.append(e);
        // his words «نبي لما نضغط الإيموجي 20 يسمح لي نضغط أخرى إيموجي 20»: the first tap makes the one he typed n, every
        // tap after it adds n more, and the strip stays until he types something else or taps ✕
        boolean add = emojiAdd;
        if (add) editor.commit(all.toString()); else editor.replaceBefore(e.length(), all.toString());
        // a field that takes only part of it (a length limit) may have cut the last emoji: drop that piece
        CharSequence after = editor.before(e.length() * s.n + 8);
        String a = after == null ? "" : after.toString();
        if (!a.endsWith(e)) {
            int cut = TextLogic.lastCluster(a);
            if (cut > 0) editor.deleteBefore(cut);
        }
        multE = e;
        multN = add ? s.n + 1 : s.n;  // one ⌫ right after takes back just this tap (to one after the first)
        CharSequence b2 = editor.before(800);
        multAt = b2 == null ? "" : b2.toString();
        String now = multAt;
        emojiOne = now.endsWith(e) ? e : null;
        emojiOneAt = now;
        emojiAdd = emojiOne != null;
        afterEdit();
    }

    @Override public void onPick(Suggester.Sug s) {
        if (s == null || s.text == null) return;
        fb.key(null);
        if (s.kind == Suggester.Sug.KEEP) { useKeep(s, false); return; }
        codeTyper.stop();
        typer.rush();
        cutFx();
        if (s.kind == Suggester.Sug.EMOJI_X) { multiplyEmoji(s); return; }
        if (s.kind == Suggester.Sug.OTP) { fillOtp(); return; }
        if (s.kind == Suggester.Sug.EMOJI) {
            // 3.1.6: the emoji or flag goes after the word, which stays as he typed it
            CharSequence bb = editor.before(2);
            boolean afterSpace = bb != null && bb.length() > 0 && bb.charAt(bb.length() - 1) == ' ';
            editor.commit((afterSpace ? "" : " ") + s.text + " ");
            afterEdit();
            return;
        }
        if (s.kind == Suggester.Sug.PIC) { sendPic(); return; }
        if (s.kind == Suggester.Sug.SECRET) { useSecret(); return; }
        if (s.kind == Suggester.Sug.CLIP) {
            int type = info == null ? 0 : info.inputType;
            String clip = ChipField.forField(type, s.full == null ? s.text : s.full);
            if (ChipField.maybeBoxes(type, clip)) typeCodePart(clip); else editor.commit(clip);
            try { ly.emad.midad.clip.ClipStore.onPasted(ctx, s.data); } catch (Throwable ignored) { }
            ChipClosed.close(ctx, chipTime > 0 ? chipTime : System.currentTimeMillis());
            afterEdit();
            return;
        }
        if (s.kind == Suggester.Sug.CORRECTION && s.data != null) { swapLast(s); return; }
        CharSequence b = editor.before(ly.emad.midad.text.SentenceTracker.READ);
        String word = TextLogic.currentWord(b);
        String text = s.text + " ";
        if (word.isEmpty()) editor.commit(text);
        else editor.replaceBefore(word.length(), text);
        if (s.kind != Suggester.Sug.PHRASE && sug != null && !noLearn)
            try { sug.picked(src, word, s.text, lang); } catch (Throwable ignored) { }
        if (s.kind != Suggester.Sug.PHRASE) wordDone(b.subSequence(0, b.length() - word.length()) + s.text, true);
        else typing = false;
        if (shift == 1 && "en".equals(page)) { shift = 0; updateKv(); }
        afterEdit();
    }

    // ================================================================== panels
    private Panel panelFor(String id) {
        try {
            switch (id) {
                case "clipboard":
                    if (clipPanel == null) clipPanel = new ly.emad.midad.clip.ClipPanel(this);
                    return clipPanel;
                case "emoji":
                    if (emojiPanel == null) emojiPanel = new ly.emad.midad.emoji.EmojiPanel(this);
                    return emojiPanel;
                case "more":
                    if (moreMenu == null) moreMenu = new MoreMenu(this, cmd -> { closePanelQuiet(); page = lang; updateKv(); onTool(cmd); });
                    return moreMenu;
                case "text_menu":
                    if (textMenu == null) textMenu = new TextMenu(this, this::runEdit);
                    return textMenu;
                default: return null;
            }
        } catch (Throwable t) {
            android.util.Log.w("Midad", "panel " + id, t);
            return null;
        }
    }

    void openPanel(String id) {
        Panel p = panelFor(id);
        if (p == null) return;
        if (panel == p) return;
        closeSearch(false);
        closePanelQuiet();
        View v;
        try { v = p.view(); } catch (Throwable t) { return; }
        if (v == null) return;
        kv.cancelAll();
        hideLens();
        closeStrip();
        closeActs();
        page = lang;
        shift = 0;
        updateKv();
        ViewGroup parent = (ViewGroup) v.getParent();
        if (parent != null) parent.removeView(v);
        panel = p;
        keyArea.setPanel(v);
        kv.setVisibility(View.INVISIBLE);
        try { p.onShow(); } catch (Throwable ignored) { }
        ly.emad.midad.core.Style.phoneTree(v);
        out.schedule();
    }

    // ================================================================== 3.1.5 translation strip
    private void toggleStrip() {
        if (trStrip != null && trStrip.shown()) closeStrip();
        else openStrip();
    }

    private void openStrip() {
        closeSearch(false);
        closePanelQuiet();
        closeActs();
        if (trStrip == null) {
            trStrip = new TranslateStrip(new TranslateStrip.Host() {
                @Override public Editor editor() { return editor; }
                @Override public Context ctx() { return ctx; }
                @Override public int[] colors() { return Keyboard.this.colors(); }
                @Override public Prefs.Src src() { return src; }
                @Override public void closeStrip() { Keyboard.this.closeStrip(); }
                @Override public void changed() { out.schedule(); }
            });
        }
        View v = trStrip.view();
        if (v.getParent() == null) stripBox.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        stripBox.setVisibility(View.VISIBLE);
        ly.emad.midad.core.Style.phoneTree(v);
        trStrip.onShow(passwordField);
        out.schedule();
    }

    private void closeStrip() {
        if (trStrip == null || !trStrip.shown()) return;
        trStrip.onHide();
        stripBox.setVisibility(View.GONE);
        out.schedule();
    }

    private void closePanelQuiet() {
        if (panel == null) return;
        Panel p = panel;
        panel = null;
        try { p.onHide(); } catch (Throwable ignored) { }
        keyArea.setPanel(null);
        kv.setVisibility(View.VISIBLE);
    }

    // ================================================================== 3.1.6 autofill
    /** The views the phone's autofill service made (null = none): shown in the bar's place, in the service's own drawing. */
    public void setAutofill(List<View> views) {
        if (noAfStrip) views = null;
        h.removeCallbacks(afCheck);
        afRow.removeAllViews();
        afCount = views == null ? 0 : views.size();
        if (afCount == 0 || searching()) {
            afWrap.setVisibility(View.GONE);
            bar.setVisibility(aside() ? View.GONE : View.VISIBLE);
            out.schedule();
            return;
        }
        for (View v : views) {
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            // the system's view arrives sized to what the autofill service drew (it holds a surface, which has no size of its
            // own): keep that size; plain «wrap content» would measure it as nothing and the strip would look empty
            ViewGroup.LayoutParams own = v.getLayoutParams();
            LinearLayout.LayoutParams lp = own != null ? new LinearLayout.LayoutParams(own.width, own.height)
                    : new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(Math.round(look.dp(6)));
            afRow.addView(v, lp);
        }
        // the strip takes the bar's place only once a suggestion has its size (the system sets it when the service's drawing
        // arrives): until then the bar stays, so the row is never an empty strip. A short check, for 2 s at most.
        afWait = 0;
        h.removeCallbacks(afCheck);
        h.post(afCheck);
        out.schedule();
    }


    private int afWait;
    private final Runnable afCheck = new Runnable() {
        @Override public void run() {
            if (afCount == 0) return;
            for (int i = 0; i < afRow.getChildCount(); i++) {
                ViewGroup.LayoutParams p = afRow.getChildAt(i).getLayoutParams();
                if (p != null && p.width > 0 && p.height > 0) { showAfStrip(); return; }
            }
            if (++afWait < 40) h.postDelayed(this, 50);
        }
    };

    /** He picked this app for his saved ones: they keep the bar, and the phone's own strip waits. */
    private void keepOverAutofill() {
        if (keepItems() != null && afWrap.getVisibility() == View.VISIBLE) { afWrap.setVisibility(View.GONE); bar.setVisibility(View.VISIBLE); }
    }

    private void showAfStrip() {
        if (keepItems() != null) return;
        if (afCount == 0 || searching() || aside() || afWrap.getVisibility() == View.VISIBLE) return;
        afWrap.setVisibility(View.VISIBLE);
        bar.setVisibility(View.GONE);
        out.schedule();
    }

    public int[] colorsNow() { return look.colors(); }

    // ================================================================== 3.1.6 emoji search
    @Override public void emojiSearch() {
        closePanelQuiet();
        closeStrip();
        closeActs();
        if (eSearch == null) {
            eSearch = new EmojiSearch(new EmojiSearch.Host() {
                @Override public Editor appEditor() { return appEditor; }
                @Override public Context ctx() { return ctx; }
                @Override public int[] colors() { return Keyboard.this.colors(); }
                @Override public void typed(String e) {
                    try { appEditor.commit(e); } catch (Throwable ignored) { }
                    ly.emad.midad.emoji.EmojiPanel.addRecent(ctx, e);
                    fb.key(null);
                    out.schedule();
                }
                @Override public void closeSearch(boolean backToPanel) { Keyboard.this.closeSearch(backToPanel); }
                @Override public void changed() { out.schedule(); }
            });
        }
        View v = eSearch.view();
        if (v.getParent() == null) stripBox.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        stripBox.setVisibility(View.VISIBLE);
        ly.emad.midad.core.Style.phoneTree(v);
        editor = eSearch.buffer;
        shift = 0;
        page = lang;
        updateKv();
        eSearch.onShow();
        bar.set(null, 0, barRtl());
        out.schedule();
    }

    private void closeSearch(boolean backToPanel) {
        closeFind(backToPanel);
        if (eSearch == null || !eSearch.shown()) { editor = appEditor; return; }
        eSearch.onHide();
        editor = appEditor;
        View v = eSearch.view();
        if (v.getParent() == stripBox) stripBox.removeView(v);
        stripBox.setVisibility(trStrip != null && trStrip.shown() ? View.VISIBLE : View.GONE);
        if (backToPanel) openPanel("emoji");
        else requestSuggestions();
        out.schedule();
    }

    private boolean searching() { return eSearch != null && eSearch.shown() || finding(); }

    // ================================================================== 3.1.21 the clipboard's search and the copied text's buttons
    private boolean finding() { return find != null && find.shown(); }

    /** The search or a question stands above the letters: the bar and the select/copy/paste row make room for it. */
    private boolean aside() { return finding() || actStrip != null && actStrip.shown(); }

    private void rows() {
        boolean a = aside();
        editRow.setVisibility(!a && !live && src.b(Prefs.EDIT_ROW, true) ? View.VISIBLE : View.GONE);
        if (a) { bar.setVisibility(View.GONE); afWrap.setVisibility(View.GONE); }
        else if (afWrap.getVisibility() != View.VISIBLE) {
            bar.setVisibility(View.VISIBLE);
            if (afCount > 0) { afWait = 0; h.removeCallbacks(afCheck); h.post(afCheck); }
        }
    }

    @Override public void clipSearch() {
        if (!src.b(Prefs.CLIP_SEARCH, true) || ly.emad.midad.clip.ClipTabs.locked(ctx)) return;
        closeSearch(false);
        closePanelQuiet();
        closeStrip();
        closeActs();
        if (find == null) find = new ClipFind(new ClipFind.Host() {
            @Override public Context ctx() { return ctx; }
            @Override public int[] colors() { return Keyboard.this.colors(); }
            @Override public Prefs.Src src() { return src; }
            @Override public void pasteClip(ly.emad.midad.clip.ClipRules.Item it) {
                fb.key(null);
                closeSearch(false);
                pasteAs(it.id, it.text);
            }
            @Override public void closeFind(boolean back) { Keyboard.this.closeSearch(back); }
            @Override public void changed() { out.schedule(); }
        });
        View v = find.view();
        if (v.getParent() == null) stripBox.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        stripBox.setVisibility(View.VISIBLE);
        editor = find.buffer;
        shift = 0;
        page = lang;
        updateKv();
        find.onShow();
        rows();
        bar.set(null, 0, barRtl());
        out.schedule();
    }

    private void closeFind(boolean backToPanel) {
        if (!finding()) return;
        find.onHide();
        editor = appEditor;
        View v = find.view();
        if (v.getParent() == stripBox) stripBox.removeView(v);
        stripBox.setVisibility(trStrip != null && trStrip.shown() ? View.VISIBLE : View.GONE);
        rows();
        if (backToPanel) openPanel("clipboard"); else requestSuggestions();
        out.schedule();
    }

    /** Types text as the use of this copy: the pill closes and the copy stays in the clipboard as it was. */
    private void pasteAs(String itemId, String text) {
        try { appEditor.commit(text); } catch (Throwable ignored) { }
        used(itemId);
        afterEdit();
    }

    private void used(String itemId) {
        try { ly.emad.midad.clip.ClipStore.onPasted(ctx, itemId); } catch (Throwable ignored) { }
    }

    private String actsFor;                     // the copy that came while the keyboard shows and he hasn't written since
    private String actsSeen;
    private List<String[]> waSeen;              // WhatsApp apps on the phone, looked at once per field

    private final ly.emad.midad.clip.ClipActs.Picked picked = this::pickedCountry;

    private String pickedCountry(String shape) {
        try { return Prefs.get(ctx).getString("cc_" + shape, null); } catch (Throwable t) { return null; }
    }

    private static final String[] CLEAN = {"clean", "تنظيف"};

    private boolean actOn(String pref) { return src.b(pref, true); }

    /** All five switched off: the copied text isn't even looked at, and the pill stands as in 3.1.20. */
    private boolean anyAct() {
        for (String k : Prefs.CLIP_ACTS) if (actOn(k)) return true;
        return false;
    }

    private boolean fromBar;                    // the open question came from the bar's buttons, where his switches count

    private List<String[]> chipActs(Suggester.Sug chip) {
        if (chip == null || chip.kind != Suggester.Sug.CLIP || live || !anyAct() || screenLocked()) return new ArrayList<>();
        if (!chip.data.equals(actsSeen)) { actsSeen = chip.data; actsFor = chip.data; }
        return clipChips(chip.data, chip.full == null ? chip.text : chip.full, null, true);
    }

    @Override public List<String[]> clipChips(String id, String text, Runnable done) {
        return live || screenLocked() ? new ArrayList<>() : clipChips(id, text, done, false);
    }

    private List<String[]> clipChips(String id, String text, Runnable done, boolean inBar) {
        List<String[]> l = new ArrayList<>();
        ly.emad.midad.clip.ClipActs.Found f = ly.emad.midad.clip.ClipActs.ready(id);
        if (f == null) {
            ly.emad.midad.clip.ClipActs.read(id, text, picked, () -> h.post(() -> {
                if (destroyed) return;
                if (done != null) done.run();
                updateSuggestions();
            }));
            if (!inBar) l.add(CLEAN);
            return l;
        }
        if (f.phones.size() == 1 && f.links.isEmpty()) l.addAll(phoneChips(f.phones.get(0), inBar));
        else if (!f.phones.isEmpty() && anyPhone(f, inBar)) l.add(new String[]{"phones", f.phones.size() == 1 ? "الرقم" : "الأرقام " + f.phones.size()});
        boolean open = !inBar || actOn(Prefs.ACT_OPEN);
        if (open && f.links.size() == 1) l.add(new String[]{"open", f.phones.isEmpty() ? "فتح الرابط" : "الرابط"});
        else if (open && !f.links.isEmpty()) l.add(new String[]{"links", "الروابط " + f.links.size()});
        if (!inBar || l.isEmpty() && f.dirty && actOn(Prefs.ACT_CLEAN)) l.add(CLEAN);
        return l;
    }

    private boolean anyPhone(ly.emad.midad.clip.ClipActs.Found f, boolean inBar) {
        for (ly.emad.midad.clip.ClipActs.Phone p : f.phones) if (!phoneChips(p, inBar).isEmpty()) return true;
        return false;
    }

    private List<String[]> phoneChips(ly.emad.midad.clip.ClipActs.Phone p, boolean inBar) {
        List<String[]> l = new ArrayList<>();
        if (!p.weak && (!inBar || actOn(Prefs.ACT_CALL))) l.add(new String[]{"call", "اتصال"});
        if (p.chat && p.sure() && (!inBar || actOn(Prefs.ACT_WA)) && !waApps().isEmpty()) l.add(new String[]{"wa", "واتساب"});
        if (inBar && !actOn(Prefs.ACT_CODE)) return l;
        if (p.hadCode) { if (p.local != null) l.add(new String[]{"code", "حذف \u2066+" + p.code + "\u2069"}); }
        else if (!p.places.isEmpty()) {
            ly.emad.midad.clip.PhoneBook.Place x = p.places.get(0);
            l.add(new String[]{"code", "LY".equals(x.region) ? "أضف \u2066+218\u2069" : "\u2066+" + x.code + "\u2069 " + x.name});
            if (p.places.size() > 1) l.add(new String[]{"other", "▾"});
        }
        return l;
    }

    private List<String[]> waApps() {
        if (waSeen == null) {
            waSeen = new ArrayList<>();
            for (String[] a : new String[][]{{"com.whatsapp", "واتساب"}, {"com.whatsapp.w4b", "واتساب للأعمال"}})
                try { if (ctx.getPackageManager().getApplicationInfo(a[0], 0).enabled) waSeen.add(a); } catch (Throwable ignored) { }
        }
        return waSeen;
    }

    @Override public void onChipAct(String id) {
        Suggester.Sug s = bar.chip();
        fb.key(null);
        if (s != null && s.kind == Suggester.Sug.CLIP) act(s.data, s.full == null ? s.text : s.full, id, true);
    }

    private String actId;                       // the copy the open question is about

    @Override public void clipAct(String id, String text, String act) { act(id, text, act, false); }

    private void act(String id, String text, String act, boolean bar) {
        if (live) return;
        fromBar = bar;
        ly.emad.midad.clip.ClipActs.Found f = ly.emad.midad.clip.ClipActs.ready(id);
        actId = id;
        switch (act) {
            case "clean": strip().clean(text); break;
            case "phones": if (f != null) strip().phones(f.phones); break;
            case "links": if (f != null) strip().links(f.links); break;
            case "open": if (f != null && !f.links.isEmpty()) strip().link(f.links.get(0)); break;
            default: if (f != null && !f.phones.isEmpty()) phoneAct(f.phones.get(0), act);
        }
        if (actStrip != null && actStrip.shown()) showActs();
    }

    private void phoneAct(ly.emad.midad.clip.ClipActs.Phone p, String act) {
        switch (act) {
            // the dialer opens with the number written in it; calling is his press there
            case "call": go(new Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", p.dial, null)), "لا يوجد تطبيق اتصال في الهاتف"); break;
            case "wa":
                if (waApps().size() > 1) { strip().whatsApps(p, waApps().toArray(new String[0][])); showActs(); }
                else if (!waApps().isEmpty()) chat(waApps().get(0)[0], p);
                break;
            case "other": strip().countries(p); showActs(); break;
            default: pasteNumber(p.hadCode ? p.local : codeText(p.full));
        }
    }

    /** With + where the field takes it, with 00 in a field of digits only. */
    private String codeText(String full) {
        int type = info == null ? 0 : info.inputType;
        return ly.emad.midad.clip.PhoneBook.shown(full, (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER);
    }

    private void pasteNumber(String t) {
        if (t == null) return;
        String id = actId;
        closeActs();
        closePanelQuiet();
        pasteAs(id, t);
    }

    private void chat(String pkg, ly.emad.midad.clip.ClipActs.Phone p) {
        go(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/" + p.full)).setPackage(pkg), "تعذّر فتح واتساب");
    }

    private void go(Intent i, String none) {
        String id = actId;
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            try { android.widget.Toast.makeText(ctx, none, android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
            lastGo = "none";
            out.schedule();
            return;
        }
        lastGo = i.getAction() + " " + i.getDataString() + " " + i.getPackage();
        closeActs();
        closePanelQuiet();
        used(id);
        requestSuggestions();
    }

    /** Test line: the last thing a button opened. */
    private String lastGo = "-";

    private ActStrip strip() {
        if (actStrip == null) actStrip = new ActStrip(new ActStrip.Host() {
            @Override public Context ctx() { return ctx; }
            @Override public int[] colors() { return Keyboard.this.colors(); }
            @Override public void phone(ly.emad.midad.clip.ClipActs.Phone p, String act) { fb.key(null); phoneAct(p, act); }
            @Override public void askLink(ly.emad.midad.clip.ClipActs.Link l) { fb.key(null); actStrip.link(l); }
            @Override public void open(ly.emad.midad.clip.ClipActs.Link l) {
                fb.key(null);
                go(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(l.url)).addCategory(Intent.CATEGORY_BROWSABLE), "لا يوجد متصفح يفتح الرابط");
            }
            @Override public void askCountry(ly.emad.midad.clip.ClipActs.Phone p) { actStrip.countries(p); }
            @Override public void country(ly.emad.midad.clip.ClipActs.Phone p, ly.emad.midad.clip.PhoneBook.Place at) {
                fb.key(null);
                // the next number of this shape offers the country he chose first
                try { Prefs.get(ctx).edit().putString("cc_" + ly.emad.midad.clip.PhoneBook.shape(p.dial), at.region).apply(); } catch (Throwable ignored) { }
                ly.emad.midad.clip.ClipActs.forgetAll();
                pasteNumber(codeText(at.full));
            }
            @Override public void whatsApp(String pkg, ly.emad.midad.clip.ClipActs.Phone p) { fb.key(null); chat(pkg, p); }
            @Override public void paste(String text) {
                fb.key(null);
                String id = actId;
                closeActs();
                pasteAs(id, text);
            }
            @Override public List<String[]> phoneChips(ly.emad.midad.clip.ClipActs.Phone p) { return Keyboard.this.phoneChips(p, fromBar); }
            @Override public void close() { fb.key(null); closeActs(); }
            @Override public void changed() { out.schedule(); }
        });
        return actStrip;
    }

    private void showActs() {
        closePanelQuiet();
        closeStrip();
        View v = strip().view();
        if (v.getParent() == null) stripBox.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        stripBox.setVisibility(View.VISIBLE);
        rows();
        out.schedule();
    }

    private void closeActs() {
        if (actStrip == null || !actStrip.shown()) return;
        actStrip.onHide();
        View v = actStrip.view();
        if (v.getParent() == stripBox) stripBox.removeView(v);
        stripBox.setVisibility(trStrip != null && trStrip.shown() ? View.VISIBLE : View.GONE);
        rows();
        requestSuggestions();
        out.schedule();
    }

    @Override public boolean oneLine() {
        int type = info == null ? 0 : info.inputType;
        return info != null && (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0;
    }

    // PanelHost
    @Override public Context ctx() { return ctx; }
    @Override public Prefs.Src src() { return src; }
    @Override public Editor editor() { return editor; }

    @Override public void close() {
        closePanelQuiet();
        page = lang;
        updateKv();
        requestSuggestions();
        out.schedule();
    }

    @Override public int[] colors() { return look.colors(); }

    @Override public void restyle(View v) { ly.emad.midad.core.Style.phoneTree(v); }

    @Override public void changed() {
        if (panel != null) afterEdit(); else out.schedule();
    }

    @Override public void stateLines(StringBuilder sb) {
        Panel p = panel;
        if (p == null) return;
        try {
            if (p instanceof PanelHost && (Object) p != this) { ((PanelHost) p).stateLines(sb); return; }
            Method m = p.getClass().getMethod("stateLines", StringBuilder.class);
            m.invoke(p, sb);
        } catch (NoSuchMethodException ignored) {
        } catch (Throwable t) {
            android.util.Log.w("Midad", "stateLines", t);
        }
    }

    // ================================================================== test files
    private final int[] loc = new int[2];

    private String[] buildTest() {
        StringBuilder k = new StringBuilder();
        if (panel == null && kv.getWidth() > 0 && kv.isShown()) {
            kv.getLocationOnScreen(loc);
            kv.testLines(k, loc[0], loc[1]);
        }
        StringBuilder s = new StringBuilder();
        s.append("panel ").append(panel == null ? "keyboard" : panel.id()).append('\n');
        if (trStrip != null && trStrip.shown()) trStrip.stateLines(s);
        if (eSearch != null && eSearch.shown()) eSearch.stateLines(s);
        if (finding()) find.stateLines(s);
        if (actStrip != null && actStrip.shown()) actStrip.stateLines(s);
        s.append("act_last ").append(KeyboardView.clean(lastGo)).append('\n');
        for (int i = 0; i < bar.acts().size(); i++) {
            RectF r = bar.actCell(i);
            if (r == null || bar.getWidth() <= 0 || !bar.isShown()) continue;
            bar.getLocationOnScreen(loc);
            s.append("chip_act ").append(bar.acts().get(i)[0]).append(' ').append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY()))
                    .append(' ').append(KeyboardView.clean(bar.acts().get(i)[1])).append('\n');
        }
        if (afCount > 0 && afWrap.getVisibility() == View.VISIBLE) {
            s.append("autofill ").append(afCount).append('\n');
            StringBuilder dims = new StringBuilder();
            for (int i = 0; i < afRow.getChildCount(); i++) {
                View c = afRow.getChildAt(i);
                dims.append(c.getClass().getSimpleName()).append(':').append(c.getWidth()).append('x').append(c.getHeight())
                        .append(c.getVisibility() == View.VISIBLE ? "" : "-hidden").append(' ');
            }
            s.append("autofill_views ").append(dims.toString().trim()).append(" row ").append(afRow.getWidth()).append('x')
                    .append(afRow.getHeight()).append(" wrap ").append(afWrap.getWidth()).append('x').append(afWrap.getHeight()).append('\n');
            if (afRow.getChildCount() > 0 && afRow.getChildAt(0).getWidth() > 0) {
                View f = afRow.getChildAt(0);
                f.getLocationOnScreen(loc);
                s.append("autofill_box ").append(loc[0]).append(' ').append(loc[1]).append(' ').append(loc[0] + f.getWidth()).append(' ')
                        .append(loc[1] + f.getHeight()).append('\n');
            }
        }
        s.append("otp_field ").append(otpKind).append('\n');
        if (otp != null) s.append("otp ").append(otp.money ? "money" : "plain").append('\n');   // never the code itself
        s.append("keep ").append(keepKind).append(' ').append(keepEnd).append(' ').append(typer.busy() ? 1 : 0).append('\n');
        ly.emad.midad.keys.KeyVault kvt = ly.emad.midad.keys.KeyVault.now(ctx);
        ly.emad.midad.keys.CodeMark km = kvt == null || keepApp == null ? null : kvt.mark(keepApp, codeLook);
        s.append("code ").append(codeKind).append(' ').append(codeTyper.busy() ? 1 : 0).append(' ').append(codeLine).append(km == null ? " none" : " mark"
                + (km.code != null ? " code" : "") + (km.other ? " other" : "") + (km.saved ? " saved" : "") + (km.self ? " self" : "") + (km.old ? " old" : "") + (km.allow ? " allow" : "")).append('\n');
        s.append("keep_fx ").append(keepRun != null ? keepRun.fx + " " + keepRun.frames + " " + (keepRun.caret == null ? 0 : 1) + " on" : fxLast + " off").append('\n');
        s.append("lang ").append(lang).append('\n');
        s.append("page ").append(page).append('\n');
        if (!smartLast.isEmpty()) s.append("smart ").append(smartLast).append('\n');
        s.append("shift ").append(shift).append('\n');
        s.append("numrow ").append(src.b(Prefs.NUMBER_ROW, true) ? 1 : 0).append('\n');
        s.append("design ").append(KeyboardView.clean(design.name)).append('\n');
        s.append("lens ").append(lensActive && popups.lensShown() ? 1 : 0).append('\n');
        if (lensActive) s.append("lens_text ").append(lensText.length()).append(' ').append(lensCur).append('\n');
        if (lensActive) s.append("lens_dbg ").append(kv.lensDebug()).append('\n');
        s.append("lens_move ").append(lensMoveLine).append('\n');
        if (lensActive && popups.lensShown()) {
            RectF lb = popups.lensBox();
            popups.getLocationOnScreen(loc);
            s.append("lens_box ").append(Math.round(loc[0] + lb.left)).append(' ').append(Math.round(loc[1] + lb.top)).append(' ')
                    .append(Math.round(loc[0] + lb.right)).append(' ').append(Math.round(loc[1] + lb.bottom)).append('\n');
            String all = passwordField ? dots(lensText) : lensText;   // never a password's letters, here either
            int cur = Math.max(0, Math.min(all.length(), lensCur));
            s.append("lens_at ").append(KeyboardView.clean(all.substring(Math.max(0, cur - 3), cur))).append('|')
                    .append(KeyboardView.clean(all.substring(cur, Math.min(all.length(), cur + 3)))).append('\n');
        }
        s.append("touch_root ").append(touchDowns).append(' ').append(touchLast).append('\n');
        s.append("touch_bar ").append(bar.downs).append('\n');
        s.append("touch_keys ").append(kv.downs).append('\n');
        s.append("insets ").append(insetsLine).append('\n');
        s.append("show ").append(showLine).append('\n');
        s.append("slow ").append(slowLine).append('\n');
        s.append("timing ").append(Timing.line()).append('\n');
        s.append("otp_next ").append(otpNextLine).append('\n');
        s.append("otp_trace").append(otpTrace).append('\n');
        s.append("otp_auto ").append(otpAutoLine).append('\n');
        s.append("accent ").append(String.format("%06X", look.accent & 0xFFFFFF)).append('\n');
        s.append("font phone\n");
        s.append("look ").append(look.tamam ? "tamam" : look.themed() ? "theme" : "default").append('\n');  // the keys always draw with the phone's font (3.1.2)
        s.append("ui_font ").append(ly.emad.midad.core.Style.fontId(src)).append('\n');
        if (lastForgot != null) s.append("forgot ").append(lastForgot.replace(' ', '_')).append('\n');
        if (bar.getWidth() > 0) {
            bar.getLocationOnScreen(loc);
            s.append("bar_box ").append(loc[0]).append(' ').append(loc[1]).append(' ').append(loc[0] + bar.getWidth()).append(' ')
                    .append(loc[1] + bar.getHeight()).append('\n');
        }
        int[] sel;
        try { sel = editor.selection(); } catch (Throwable t) { sel = new int[]{-1, -1}; }
        s.append("cursor ").append(sel[0]).append('\n');
        List<String> pc = popups.popupChoices();
        if (pc != null) {
            s.append("popup");
            for (String c : pc) s.append(' ').append(KeyboardView.clean(c));
            s.append('\n');
        }
        String pv = popups.previewText();
        if (pv != null) s.append("preview ").append(KeyboardView.clean(pv)).append('\n');
        s.append("teaches ").append(teaches ? 1 : 0).append('\n');
        s.append("sug_for ").append(KeyboardView.clean(sugFor)).append('\n');
        List<Suggester.Sug> items = bar.items();
        if ((!items.isEmpty() || bar.chipCell() != null) && bar.getWidth() > 0) {
            bar.getLocationOnScreen(loc);
            s.append("sug_scroll ").append(Math.round(bar.slide())).append(' ').append(Math.round(bar.slideMax())).append('\n');
            s.append("sug_cut ").append(bar.cutCount()).append(' ').append(items.size()).append('\n');
            s.append("sug_slide ").append(bar.slideLine).append('\n');
            s.append("sug_gesture ").append(bar.gesture).append('\n');
            for (int i = 0; i < items.size(); i++) {
                RectF r = bar.visibleCell(i);   // 3.1.12: a word slid out of sight isn't listed (nothing taps it)
                if (r == null) continue;
                Suggester.Sug it = items.get(i);
                if (it.kind == Suggester.Sug.OTP) {   // the test file names the chip, never the code
                    s.append("otp_chip ").append(it.n == 1 ? "money" : "plain").append(' ').append(Math.round(loc[0] + r.centerX()))
                            .append(' ').append(Math.round(loc[1] + r.centerY())).append('\n');
                    continue;
                }
                if (it.kind == Suggester.Sug.KEEP) {
                    s.append("keep_chip ").append(it.n == 1 ? "pass " : "phone ").append(KeyboardView.clean(it.text)).append(' ')
                            .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY())).append('\n');
                    continue;
                }
                String tag = it.kind == Suggester.Sug.CLIP ? "clip_chip " : it.kind == Suggester.Sug.EMOJI_X ? "emoji_x " + it.n + " " : "sug ";
                s.append(tag).append(KeyboardView.clean(it.text)).append(' ')
                        .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY()));
                if (it.kind == Suggester.Sug.CLIP) s.append(' ').append(Math.round(r.height()));
                s.append('\n');
                // 3.1.16: the right spelling, for the word being typed or the one just left
                if (it.kind == Suggester.Sug.CORRECTION) s.append("sug_fix ").append(it.data == null ? "typing " : "left ").append(KeyboardView.clean(it.text)).append('\n');
            }
            RectF ch = bar.chipCell();
            Suggester.Sug chs = bar.chip();
            if (ch != null && chs != null) {
                // 3.1.9: the pill apart from the words; a picture by its kind only
                if (chs.kind == Suggester.Sug.PIC) s.append("pic_chip ").append(chs.data.charAt(0) == 's' ? "shot" : "copied");
                else if (chs.kind == Suggester.Sug.SECRET) s.append("code_chip ").append(chs.data.length());   // never the code
                else s.append("clip_chip ").append(KeyboardView.clean(chs.text));
                s.append(' ').append(Math.round(loc[0] + ch.centerX())).append(' ').append(Math.round(loc[1] + ch.centerY()))
                        .append(' ').append(Math.round(ch.height())).append('\n');
                s.append("chip_box ").append(Math.round(ch.width())).append(' ').append(Math.round(ch.left)).append(' ')
                        .append(Math.round(ch.right)).append(' ').append(bar.getWidth()).append('\n');
            }
            RectF cc = bar.closeCell();
            if (cc != null) s.append(bar.codeShown() ? "otp_close " : "clip_close ").append(Math.round(loc[0] + cc.centerX())).append(' ').append(Math.round(loc[1] + cc.centerY())).append('\n');
        }
        // 3.1.14: written whatever the bar shows (a sent picture leaves the bar empty now, and the line went with it)
        s.append("pic_last ").append(picLast).append('\n');
        s.append("chip_seen ").append(seenText).append(' ').append(seenPic).append(' ').append(ChipClosed.get(ctx)).append(' ')
                .append(System.currentTimeMillis()).append('\n');
        for (int i = 0; i < SugBar.TOOLS.length; i++) {
            RectF r = bar.toolCell(i);
            if (r == null) continue;
            int[] loc = new int[2];
            bar.getLocationOnScreen(loc);
            s.append("bar_tool ").append(Cmd.name(SugBar.TOOLS[i]).replace(" ", "_")).append(' ')
                    .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY())).append('\n');
        }
        RectF ek = bar.emojiKey();
        if (ek != null) {
            int[] l2 = new int[2];
            bar.getLocationOnScreen(l2);
            s.append("bar_emoji ").append(Math.round(l2[0] + ek.centerX())).append(' ').append(Math.round(l2[1] + ek.centerY())).append('\n');
        }
        if (editRow.getVisibility() == View.VISIBLE && editRow.getWidth() > 0) {
            editRow.getLocationOnScreen(loc);
            for (int i = 0; i < EditRow.ITEMS.length; i++) {
                RectF r = editRow.cell(i);
                if (r == null) continue;
                s.append("edit_row ").append(EditRow.ITEMS[i][1].replace(' ', '_')).append(' ')
                        .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY())).append('\n');
            }
        }
        if (lastEffect != null) s.append("effect ").append(lastEffect).append(' ').append(lastEffectMs).append('\n');
        if (!kv.lastSpace().isEmpty()) s.append("space_last ").append(kv.lastSpace()).append('\n');
        s.append("key_up ").append(kv.lastUp()).append('\n');
        s.append("long_ms ").append(kv.longMs()).append('\n');
        s.append("press ").append(kv.press.effect).append(' ').append(kv.press.ms).append('\n');
        s.append("preview_ms ").append(popups.previewMs()).append('\n');
        s.append("popup_ms ").append(popups.popupMs()).append(' ').append(popups.effect()).append('\n');
        s.append("langs ").append(String.join(",", langs)).append('\n');
        if (keyArea.getWidth() > 0) {
            keyArea.getLocationOnScreen(loc);
            s.append("keys_area ").append(loc[0]).append(' ').append(loc[1]).append(' ')
                    .append(keyArea.getWidth()).append(' ').append(keyArea.getHeight()).append('\n');
        }
        stateLines(s);
        return new String[]{k.toString(), s.toString()};
    }

    // ================================================================== views
    /** Root: in the IME it fills the window height it is given (room above the keys for previews, popups and the lens; the
     *  IME's insets make only the keys area content/touchable). In the dock it is exactly as tall as bar + keys (the dock's
     *  parents must not clip children so popups can draw above it). */
    private final class Root extends ViewGroup {
        Root(Context c) {
            super(c);
            setClipChildren(false);
            setClipToPadding(false);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setForceDarkAllowed(false);
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
            column.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int ch = column.getMeasuredHeight();
            int hgt = ch;
            if (!live && MeasureSpec.getMode(hs) != MeasureSpec.UNSPECIFIED) hgt = Math.max(ch, MeasureSpec.getSize(hs));
            popups.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hgt, MeasureSpec.EXACTLY));
            setMeasuredDimension(w, hgt);
        }

        // test mode only: where each finger-down went, so a keyboard that stops answering shows whether touches still reach it
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
            boolean r = super.dispatchTouchEvent(e);
            if (!noCount && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                touchDowns++;
                touchLast = Math.round(e.getRawX()) + " " + Math.round(e.getRawY()) + " " + (r ? 1 : 0);
                if (ly.emad.midad.core.TestMode.on(ctx)) out.schedule();
            }
            return r;
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, hgt = b - t;
            int ch = column.getMeasuredHeight();
            column.layout(0, hgt - ch, w, hgt);
            popups.layout(0, 0, w, hgt);
            out.schedule();
        }
    }

    /** Holds the keys and, when open, a panel exactly as tall as the keys (a panel can never grow the keyboard). */
    private static final class KeyArea extends ViewGroup {
        private final KeyboardView kv;
        private View panelView;

        KeyArea(Context c, KeyboardView kv) {
            super(c);
            this.kv = kv;
            addView(kv);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
        }

        void setPanel(View v) {
            if (panelView != null) removeView(panelView);
            panelView = v;
            if (v != null) addView(v);
            requestLayout();
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
            kv.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int hgt = kv.getMeasuredHeight();
            if (panelView != null)
                panelView.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hgt, MeasureSpec.EXACTLY));
            setMeasuredDimension(w, hgt);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            kv.layout(0, 0, r - l, b - t);
            if (panelView != null) panelView.layout(0, 0, r - l, b - t);
        }
    }

    // ================================================================== feedback
    private static final class Feedback {
        private final Vibrator vib;
        private final AudioManager am;
        private boolean vibOn = true, soundOn;

        Feedback(Context c) {
            Vibrator v = null;
            AudioManager a = null;
            try { v = c.getSystemService(Vibrator.class); } catch (Throwable ignored) { }
            try { a = c.getSystemService(AudioManager.class); } catch (Throwable ignored) { }
            vib = v;
            am = a;
        }

        void reload(Prefs.Src s) {
            vibOn = s.b(Prefs.VIBRATE, true);
            soundOn = s.b(Prefs.SOUND, false);
        }

        void key(KeyDef k) {
            if (vibOn) vibrate(12, 110);
            if (soundOn && am != null) {
                int fx = AudioManager.FX_KEYPRESS_STANDARD;
                if (k != null && k.cmd != null) {
                    if (Cmd.DELETE.equals(k.cmd)) fx = AudioManager.FX_KEYPRESS_DELETE;
                    else if (Cmd.SPACE.equals(k.cmd)) fx = AudioManager.FX_KEYPRESS_SPACEBAR;
                    else if (Cmd.ENTER.equals(k.cmd)) fx = AudioManager.FX_KEYPRESS_RETURN;
                }
                try { am.playSoundEffect(fx, -1f); } catch (Throwable ignored) { }
            }
        }

        void longPress() { if (vibOn) vibrate(22, 160); }

        void tick() { if (vibOn) vibrate(6, 70); }

        private void vibrate(int ms, int amp) {
            if (vib == null) return;
            try {
                if (vib.hasAmplitudeControl()) vib.vibrate(VibrationEffect.createOneShot(ms, amp));
                else vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } catch (Throwable ignored) { }
        }
    }
}
