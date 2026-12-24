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
    private final Editor editor;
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
    private boolean destroyed;

    // autocorrect undo (a delete right after an autocorrect restores the word)
    private boolean acArmed;
    private String acOriginal, acFix, acSep;

    // lens
    private boolean lensActive;
    private int lensPos = -1;

    private String lastEffect;
    private int lastEffectMs = -1;

    private final Feedback fb;
    private final TestOut out;
    private final Runnable sugTask = this::updateSuggestions;

    public Keyboard(Context ctx, Editor editor, Prefs.Src src, Suggester sug, boolean live) {
        this.ctx = ctx;
        this.editor = editor;
        this.src = src;
        this.sug = sug;
        this.live = live;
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
        reload();
    }

    // ================================================================== public API
    public View view() { return root; }

    /** The keyboard's own area (bar + keys) inside {@link #view()}: the IME's content and touch region. */
    public View contentView() { return column; }

    public static Design design(Prefs.Src src) { return Design.load(src.s(Prefs.DESIGN, "")); }

    public void start(EditorInfo info) {
        // theme: day/night member, time of day or the app's colour may have changed since the look was built
        if (look.outdated(ctx, src, info == null ? null : info.packageName)) reload();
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
        noCorrect = noSuggest || addr;
        noLearn = password || (info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
        closePanelQuiet();
        closeStrip();
        kv.cancelAll();
        hideLens();
        acArmed = false;
        shift = 0;
        page = lang;
        if (AUTO_NUMPAD && info != null && (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
                || cls == InputType.TYPE_CLASS_DATETIME)) page = "numpad";
        updateKv();
        // text from a photo («إدراج» in استخراج النص) goes into the field he came back to
        String pend = Pending.take();
        if (pend != null) try { editor.commit(pend); } catch (Throwable ignored) { }
        if (Pending.takeClipboard()) openPanel("clipboard");
        requestSuggestions();
        out.schedule();
    }

    public void finish() {
        kv.cancelAll();
        // the clipboard locks again once he leaves the field (the unlock sheet opens it after this)
        if (!live) ly.emad.midad.clip.ClipTabs.relock();
        hideLens();
        closePanelQuiet();
        closeStrip();
        acArmed = false;
        bar.set(null, 0, isRtlLang());
        out.schedule();
    }

    public void reload() {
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
        updateKv();
        // panels are built again with the new colours/settings
        String open = panel == null ? null : panel.id();
        closePanelQuiet();
        clipPanel = emojiPanel = textMenu = moreMenu = null;
        if (open != null) openPanel(open);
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
        kv.cancelAll();
        h.removeCallbacksAndMessages(null);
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
    static String clipClosed;                   // id of the copy he closed with ×: hidden until a new copy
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
        if (!src.b(Prefs.CLIP_CHIP, true) || noSuggest || ly.emad.midad.clip.ClipTabs.locked(ctx)) return null;
        if (!TextLogic.currentWord(b).isEmpty()) return null;
        ly.emad.midad.clip.ClipRules.Item it;
        try { it = ly.emad.midad.clip.ClipStore.latest(ctx); } catch (Throwable t) { return null; }
        if (it == null || it.id.equals(clipClosed)) return null;
        String one = it.text.replace('\n', ' ').trim();
        List<Suggester.Sug> l = new ArrayList<>();
        l.add(new Suggester.Sug(one, Suggester.Sug.CLIP, it.id, it.text, 0));
        boolean fresh = System.currentTimeMillis() - it.time < CLIP_FRESH_MS;
        return fresh ? l : null;
    }

    private void updateSuggestions() {
        if (destroyed) return;
        editRow.setRtl(isRtlLang());
        List<Suggester.Sug> l = null;
        sugFor = "";
        if (sug != null && !noSuggest && !lensActive) {
            try {
                if (editor.selected().length() == 0) {
                    // a long look back: the words of this field count first in the suggestions
                    CharSequence b = editor.before(800);
                    l = ownItems(b);
                    if (l == null) {
                        l = sug.suggest(src, b, lang);
                        // an older copy still shows when the bar would show nothing else
                        if ((l == null || l.isEmpty()) && emojiOne == null) l = clipWhenIdle(b);
                    }
                    String bs = b == null ? "" : b.toString();
                    int i = bs.length();
                    while (i > 0 && !Character.isWhitespace(bs.charAt(i - 1))) i--;
                    sugFor = bs.substring(i);
                }
            } catch (Throwable ignored) { }
        }
        try { bar.setKeyHeight(kv.baseKey() - look.dp(9)); } catch (Throwable ignored) { }
        bar.set(l, clamp(src.i(Prefs.SUG_COUNT, 3), 1, 7), isRtlLang());
        out.schedule();
    }

    // ================================================================== key actions
    @Override public void onPress(KeyDef k) { fb.key(k); }

    @Override public void onText(KeyDef k, String text) {
        if (text == null || text.isEmpty()) return;
        acArmed = false;
        boolean done = false;
        if (TextLogic.isEndPunct(text)) done = autocorrectAndCommit(text);
        if (!done) editor.commit(text);
        if (shift == 1 && "en".equals(page)) { shift = 0; updateKv(); }
        afterEdit();
    }

    @Override public void onCommand(KeyDef k, String cmd, boolean longPress) {
        if (cmd == null) return;
        if (longPress) fb.longPress();
        switch (cmd) {
            case Cmd.SHIFT: doShift(); break;
            case Cmd.DELETE: doDelete(); break;
            case Cmd.ENTER: acArmed = false; editor.enter(); afterEdit(); break;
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

    /** Copy / paste / cut / select all / select word (keys and the text menu). */
    void runEdit(String cmd) {
        acArmed = false;
        switch (cmd) {
            case Cmd.COPY: editor.contextAction(android.R.id.copy); break;
            case Cmd.CUT: editor.contextAction(android.R.id.cut); break;
            case Cmd.PASTE:
                editor.contextAction(android.R.id.paste);
                try { ly.emad.midad.clip.ClipStore.onPasted(ctx, null); } catch (Throwable ignored) { }
                break;
            case Cmd.SELECT_ALL: editor.contextAction(android.R.id.selectAll); break;
            case Cmd.SELECT_WORD: selectWord(); break;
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
        acArmed = false;
        editor.commit("\u0640");
        afterEdit();
    }

    private void doDelete() {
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
        if (acArmed && acFix != null) {
            acArmed = false;
            String done = acFix + acSep;
            CharSequence b = editor.before(done.length());
            if (done.contentEquals(b)) {
                editor.replaceBefore(done.length(), acOriginal);
                try { if (sug != null) sug.rejected(acOriginal, lang); } catch (Throwable ignored) { }
                afterEdit();
                return;
            }
        }
        int n = TextLogic.deleteLen(editor.before(32));
        editor.deleteBefore(Math.max(1, n));
        afterEdit();
    }

    private void doSpace() {
        acArmed = false;
        String word = TextLogic.currentWord(editor.before(60));
        if (!autocorrectAndCommit(" ")) {
            editor.commit(" ");
            if (!word.isEmpty() && sug != null && !noLearn) try { sug.typed(word, lang); } catch (Throwable ignored) { }
        }
        if (shift == 1 && "en".equals(page)) { shift = 0; updateKv(); }
        afterEdit();
    }

    /** When space/punctuation ends a word: replace the word with its correction and type sep. False = nothing changed. */
    private boolean autocorrectAndCommit(String sep) {
        if (sug == null || noCorrect || !src.b(Prefs.AUTOCORRECT, true)) return false;
        CharSequence before = editor.before(800);
        String word = TextLogic.currentWord(before);
        if (word.isEmpty() || editor.selected().length() > 0) return false;
        String fix;
        try { fix = sug.autocorrect(src, word, before, lang); } catch (Throwable t) { fix = null; }
        if (fix == null || fix.isEmpty() || fix.equals(word)) return false;
        editor.replaceBefore(word.length(), fix + sep);
        acArmed = true;
        acOriginal = word;
        acFix = fix;
        acSep = sep;
        return true;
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
        acArmed = false;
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
        lensAbs0 = start >= 0 ? start - bs.length() : -1;
        lensPos = start;
        fb.longPress();
        showLens();
        h.removeCallbacks(sugTask);
        out.schedule();
    }

    @Override public void onLensMove(int steps, boolean words) {
        if (!lensActive || steps == 0) return;
        String all = lensText;
        int cur = Math.max(0, Math.min(all.length(), lensCur));
        int dir = TextLogic.rtlAt(all.substring(0, cur), all.substring(cur));
        boolean rtl = dir == 1 || (dir == -1 && "ar".equals(lang));
        int logical = TextLogic.logical(steps, rtl);
        int was = cur;
        for (int i = 0; i < Math.abs(logical); i++) {
            int d;
            if (logical > 0) {
                String rest = all.substring(cur);
                d = words ? TextLogic.wordForward(rest) : TextLogic.clusterAfter(rest);
                cur += d;
            } else {
                String pre = all.substring(0, cur);
                d = words ? TextLogic.wordBack(pre) : TextLogic.clusterBefore(pre);
                cur -= d;
            }
            if (d == 0) break;
        }
        int delta = cur - was;
        if (delta == 0) return;   // at the start or end: the cursor stays, nothing typed
        lensCur = cur;
        if (lensAbs0 >= 0) { lensPos = lensAbs0 + cur; editor.select(lensPos, lensPos); }
        else editor.moveCursor(delta);
        fb.tick();
        showLens();
        out.schedule();
    }

    @Override public int onLensRoom(int dir) {
        if (!lensActive) return -1;
        String all = lensText;
        int cur = Math.max(0, Math.min(all.length(), lensCur));
        int d = TextLogic.rtlAt(all.substring(0, cur), all.substring(cur));
        boolean rtl = d == 1 || (d == -1 && "ar".equals(lang));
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
        popups.showLens(bs, as, rtl, barRect(), look.dp(19));
    }

    private void hideLens() {
        lensActive = false;
        lensPos = -1;
        popups.hideLens();
    }

    @Override public void onVisualChange() { out.schedule(); }

    // ================================================================== suggestions
    @Override public void onTool(String cmd) {
        KeyDef k = new KeyDef();
        k.cmd = cmd;
        onCommand(k, cmd, false);
    }

    private List<Suggester.Sug> clipWhenIdle(CharSequence before) {
        if (!src.b(Prefs.CLIP_CHIP, true) || noSuggest || ly.emad.midad.clip.ClipTabs.locked(ctx)) return null;
        if (!TextLogic.currentWord(before == null ? "" : before.toString()).isEmpty()) return null;
        ly.emad.midad.clip.ClipRules.Item it;
        try { it = ly.emad.midad.clip.ClipStore.latest(ctx); } catch (Throwable t) { return null; }
        if (it == null || it.id.equals(clipClosed)) return null;
        List<Suggester.Sug> l = new ArrayList<>();
        l.add(new Suggester.Sug(it.text.replace('\n', ' ').trim(), Suggester.Sug.CLIP, it.id, it.text, 0));
        return l;
    }

    /** 3.1.3: a word held in the bar leaves his words (it comes back only if he types it again). */
    @Override public void onSugLong(Suggester.Sug s) {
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
        clipClosed = s.data;
        afterEdit();
    }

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
        if (s.kind == Suggester.Sug.EMOJI_X) { multiplyEmoji(s); return; }
        if (s.kind == Suggester.Sug.CLIP) {
            editor.commit(s.full == null ? s.text : s.full);
            try { ly.emad.midad.clip.ClipStore.onPasted(ctx, s.data); } catch (Throwable ignored) { }
            acArmed = false;
            afterEdit();
            return;
        }
        CharSequence b = editor.before(60);
        String word = TextLogic.currentWord(b);
        String text = s.text + " ";
        if (word.isEmpty()) editor.commit(text);
        else editor.replaceBefore(word.length(), text);
        acArmed = false;
        if (s.kind != Suggester.Sug.PHRASE && sug != null && !noLearn)
            try { sug.picked(src, word, s.text, lang); } catch (Throwable ignored) { }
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
        closePanelQuiet();
        View v;
        try { v = p.view(); } catch (Throwable t) { return; }
        if (v == null) return;
        kv.cancelAll();
        hideLens();
        closeStrip();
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
        closePanelQuiet();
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
        s.append("lang ").append(lang).append('\n');
        s.append("page ").append(page).append('\n');
        s.append("shift ").append(shift).append('\n');
        s.append("numrow ").append(src.b(Prefs.NUMBER_ROW, true) ? 1 : 0).append('\n');
        s.append("design ").append(KeyboardView.clean(design.name)).append('\n');
        s.append("lens ").append(lensActive && popups.lensShown() ? 1 : 0).append('\n');
        if (lensActive) s.append("lens_text ").append(lensText.length()).append(' ').append(lensCur).append('\n');
        if (lensActive) s.append("lens_dbg ").append(kv.lensDebug()).append('\n');
        if (lensActive && popups.lensShown()) {
            RectF lb = popups.lensBox();
            popups.getLocationOnScreen(loc);
            s.append("lens_box ").append(Math.round(loc[0] + lb.left)).append(' ').append(Math.round(loc[1] + lb.top)).append(' ')
                    .append(Math.round(loc[0] + lb.right)).append(' ').append(Math.round(loc[1] + lb.bottom)).append('\n');
            String all = lensText;
            int cur = Math.max(0, Math.min(all.length(), lensCur));
            s.append("lens_at ").append(KeyboardView.clean(all.substring(Math.max(0, cur - 3), cur))).append('|')
                    .append(KeyboardView.clean(all.substring(cur, Math.min(all.length(), cur + 3)))).append('\n');
        }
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
        s.append("sug_for ").append(KeyboardView.clean(sugFor)).append('\n');
        List<Suggester.Sug> items = bar.items();
        if (!items.isEmpty() && bar.getWidth() > 0) {
            bar.getLocationOnScreen(loc);
            for (int i = 0; i < items.size(); i++) {
                RectF r = bar.cell(i);
                if (r == null) continue;
                Suggester.Sug it = items.get(i);
                String tag = it.kind == Suggester.Sug.CLIP ? "clip_chip " : it.kind == Suggester.Sug.EMOJI_X ? "emoji_x " + it.n + " " : "sug ";
                s.append(tag).append(KeyboardView.clean(it.text)).append(' ')
                        .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY()));
                if (it.kind == Suggester.Sug.CLIP) s.append(' ').append(Math.round(r.height()));
                s.append('\n');
            }
            RectF cc = bar.closeCell();
            if (cc != null) s.append("clip_close ").append(Math.round(loc[0] + cc.centerX())).append(' ').append(Math.round(loc[1] + cc.centerY())).append('\n');
        }
        for (int i = 0; i < SugBar.TOOLS.length; i++) {
            RectF r = bar.toolCell(i);
            if (r == null) continue;
            int[] loc = new int[2];
            bar.getLocationOnScreen(loc);
            s.append("bar_tool ").append(Cmd.name(SugBar.TOOLS[i]).replace(" ", "_")).append(' ')
                    .append(Math.round(loc[0] + r.centerX())).append(' ').append(Math.round(loc[1] + r.centerY())).append('\n');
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
