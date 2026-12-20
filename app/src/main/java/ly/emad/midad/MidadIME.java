package ly.emad.midad;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** خدمة الكيبورد «مِداد». */
public class MidadIME extends InputMethodService implements KeyboardView.Listener {
    private static final int LETTERS = 0, SYM = 1, SYM2 = 2;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private LinearLayout root, sugRow, toolRow, kbdRow;
    private FrameLayout host, bar;
    private KeyboardView kbd;
    private TextView[] sug = new TextView[3];
    private TextView status;
    private Theme theme;
    private boolean arabic = true, shift, caps, incognito, noSuggest, numericField;
    private int mode = LETTERS;
    private long lastShiftTap, lastSpaceTime;
    private String otp;
    private Map<String, String> shortcuts;
    private SpeechRecognizer speech;
    private ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::onClipChanged;

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    @Override public void onCreate() {
        super.onCreate();
        arabic = P.get(this).getString(P.LAST_LANG, "ar").equals("ar");
        bg.execute(() -> { Store.dict(this, true); Store.dict(this, false); Store.get(this).purgeClips(); });
        clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) clipboard.addPrimaryClipChangedListener(clipListener);
    }

    @Override public void onDestroy() {
        if (clipboard != null) clipboard.removePrimaryClipChangedListener(clipListener);
        if (speech != null) speech.destroy();
        super.onDestroy();
    }

    // ---------------- الواجهة ----------------
    @Override public View onCreateInputView() {
        theme = Theme.current(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        bar = new FrameLayout(this);
        bar.setBackgroundColor(theme.bar);
        sugRow = new LinearLayout(this);
        sugRow.setOrientation(LinearLayout.HORIZONTAL);
        sugRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 3; i++) {
            TextView t = new TextView(this);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(17);
            t.setTextColor(theme.barText);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding((int) dp(6), 0, (int) dp(6), 0);
            final int idx = i;
            t.setOnClickListener(v -> pickSuggestion(idx));
            sug[i] = t;
        }
        // زر صغير يفتح الأدوات حتى والاقتراحات ظاهرة
        sugRow.addView(iconBtn(Ico.TOOLS, "الأدوات", v -> { toolsForced = true; sugRow.setVisibility(View.INVISIBLE); toolRow.setVisibility(View.VISIBLE); writeState("keyboard"); }));
        // الترتيب على الشاشة: [2][0][1] — الأفضل في الوسط مثل سامسونق
        int[] order = {2, 0, 1};
        for (int k = 0; k < 3; k++) {
            if (k > 0) {
                View sep = new View(this);
                sep.setBackgroundColor(theme.hint & 0x55FFFFFF);
                sugRow.addView(sep, new LinearLayout.LayoutParams((int) dp(1), (int) dp(20)));
            }
            sugRow.addView(sug[order[k]], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        bar.addView(sugRow, new FrameLayout.LayoutParams(-1, -1));
        toolRow = new LinearLayout(this);
        toolRow.setOrientation(LinearLayout.HORIZONTAL);
        toolRow.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(toolRow, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bar, new LinearLayout.LayoutParams(-1, (int) dp(46)));

        host = new FrameLayout(this);
        kbdRow = new LinearLayout(this);
        kbdRow.setOrientation(LinearLayout.HORIZONTAL);
        kbd = new KeyboardView(this);
        kbd.listener = this;
        host.addView(kbdRow, new FrameLayout.LayoutParams(-1, -2));
        root.addView(host, new LinearLayout.LayoutParams(-1, -2));
        applySettings();
        return root;
    }

    private void applySettings() {
        theme = Theme.current(this);
        root.setBackgroundColor(theme.bg);
        bar.setBackgroundColor(theme.bar);
        for (TextView t : sug) t.setTextColor(theme.barText);
        kbd.configure(theme, P.i(this, P.HEIGHT, 100), P.i(this, P.LONGPRESS_MS, 350));
        kbd.hints = P.on(this, P.HINTS, true);
        kbd.popupOn = P.on(this, P.POPUP, true);
        kbd.spaceCursor = P.on(this, P.SPACE_CURSOR, true);
        shortcuts = Store.get(this).shortcuts();
        buildKbdRow();
        buildTools();
    }

    /** وضع اليد الواحدة: الكيبورد 82% من العرض وعمود صغير للتبديل. */
    private void buildKbdRow() {
        kbdRow.removeAllViews();
        int hand = P.i(this, P.ONE_HAND, 0);
        if (kbd.getParent() != null) ((ViewGroup) kbd.getParent()).removeView(kbd);
        if (hand == 0) { kbdRow.addView(kbd, new LinearLayout.LayoutParams(-1, -2)); return; }
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER);
        side.addView(iconBtn(Ico.HAND, "تبديل الجهة", v -> { P.get(this).edit().putInt(P.ONE_HAND, hand == 1 ? 2 : 1).apply(); buildKbdRow(); }));
        side.addView(iconBtn(Ico.HIDE, "إلغاء اليد الواحدة", v -> { P.get(this).edit().putInt(P.ONE_HAND, 0).apply(); buildKbdRow(); }));
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, -2, 0.82f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -1, 0.18f);
        if (hand == 1) { kbdRow.addView(side, sp); kbdRow.addView(kbd, kp); }
        else { kbdRow.addView(kbd, kp); kbdRow.addView(side, sp); }
    }

    private View iconBtn(int icon, String desc, View.OnClickListener l) {
        View v = new View(this) {
            @Override protected void onDraw(Canvas c) { Ico.draw(c, icon, getWidth() / 2f, getHeight() / 2f, dp(22), theme.barText); }
        };
        v.setContentDescription(desc);
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams((int) dp(44), (int) dp(44)));
        return v;
    }

    /** شريط الأدوات عندما لا توجد اقتراحات. */
    private void buildTools() {
        toolRow.removeAllViews();
        toolRow.setPadding((int) dp(6), 0, (int) dp(6), 0);
        toolRow.addView(iconBtn(Ico.GEAR, "الإعدادات", v -> openSettings(null)));
        toolRow.addView(iconBtn(Ico.CLIP, "الحافظة", v -> showClips()));
        toolRow.addView(iconBtn(Ico.EMOJI, "الإيموجي", v -> showEmoji()));
        toolRow.addView(iconBtn(Ico.MIC, "الكتابة بالصوت", v -> voice()));
        toolRow.addView(iconBtn(Ico.HAND, "وضع اليد الواحدة", v -> {
            P.get(this).edit().putInt(P.ONE_HAND, P.i(this, P.ONE_HAND, 0) == 0 ? 1 : 0).apply(); buildKbdRow();
        }));
        View space = new View(this);
        toolRow.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
        status = new TextView(this);
        status.setTextColor(theme.barText);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding((int) dp(12), (int) dp(5), (int) dp(12), (int) dp(5));
        status.setVisibility(View.GONE);
        toolRow.addView(status);
        toolRow.addView(iconBtn(Ico.HIDE, "إخفاء الكيبورد", v -> requestHideSelf(0)));
    }

    // ---------------- بداية الكتابة في خانة ----------------
    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (root == null) return;
        applySettings();
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        boolean password = (cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        incognito = password || P.on(this, P.INCOGNITO, false) || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        noSuggest = password || !P.on(this, P.SUGGEST, true) || (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
                || var == InputType.TYPE_TEXT_VARIATION_URI || var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        numericField = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
        mode = numericField ? SYM : LETTERS;
        shift = false; caps = false;
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean noAction = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        kbd.enterIcon = noAction ? Ico.ENTER : action == EditorInfo.IME_ACTION_SEARCH ? Ico.SEARCH : action == EditorInfo.IME_ACTION_SEND ? Ico.SEND
                : action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_NEXT ? Ico.NEXT : Ico.ENTER;
        showKeyboard();
        autoCap();
        findOtp();
        updateSuggestions();
    }

    @Override public void onFinishInputView(boolean finishing) {
        super.onFinishInputView(finishing);
        if (speech != null) { speech.cancel(); }
    }

    private void showKeyboard() {
        host.removeAllViews();
        host.addView(kbdRow, new FrameLayout.LayoutParams(-1, -2));
        bar.setVisibility(View.VISIBLE);
        setLayout();
    }

    private void setLayout() {
        boolean ad = P.on(this, P.AR_DIGITS, false);
        List<List<Layouts.Key>> rows;
        if (mode == SYM) rows = Layouts.symbols(arabic, ad);
        else if (mode == SYM2) rows = Layouts.symbols2(arabic);
        else {
            rows = arabic ? (P.on(this, P.IPHONE, false) ? Layouts.arabicIphone() : Layouts.arabic()) : Layouts.english();
            if (P.on(this, P.NUM_ROW, false)) { rows = new ArrayList<>(rows); rows.add(0, Layouts.numberRow(ad)); }
        }
        kbd.arabic = arabic && mode == LETTERS;
        kbd.shift = shift; kbd.caps = caps;
        kbd.spaceLabel = arabic ? "العربية" : "English";
        kbd.setRows(rows);
    }

    // ---------------- مستمع المفاتيح ----------------
    @Override public void onPress() {
        toolsForced = false;
        if (P.on(this, P.VIBRATE, true)) {
            int ms = P.i(this, P.VIB_MS, 0);
            if (ms <= 0) kbd.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            else {
                Vibrator vb = getSystemService(Vibrator.class);
                if (vb != null) vb.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        }
        if (P.on(this, P.SOUND, false)) {
            AudioManager am = getSystemService(AudioManager.class);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.6f);
        }
    }

    @Override public void onText(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean punct = s.length() == 1 && ".,!?;:،؛؟)".indexOf(s.charAt(0)) >= 0;
        if (punct) {
            // تعلّم الكلمة قبل علامة الترقيم، وإزالة المسافة قبلها
            learnCurrent(ic);
            CharSequence b = ic.getTextBeforeCursor(1, 0);
            if (b != null && b.length() == 1 && b.charAt(0) == ' ' && System.currentTimeMillis() - lastSpaceTime < 8000) ic.deleteSurroundingText(1, 0);
        }
        ic.commitText(s, 1);
        if (shift && !caps) { shift = false; kbd.shift = false; kbd.invalidate(); }
        if (mode != LETTERS && s.equals("'")) { mode = LETTERS; setLayout(); }
        updateSuggestions();
    }

    @Override public void onKey(Layouts.Key k) {
        InputConnection ic = getCurrentInputConnection();
        switch (k.type) {
            case Layouts.DEL:
                if (ic == null) return;
                CharSequence sel = ic.getSelectedText(0);
                if (sel != null && sel.length() > 0) ic.commitText("", 1);
                else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                updateSuggestions();
                autoCap();
                break;
            case Layouts.SPACE: space(ic); break;
            case Layouts.ENTER: enter(ic); break;
            case Layouts.SHIFT: {
                long now = System.currentTimeMillis();
                if (caps) { caps = false; shift = false; }
                else if (shift && now - lastShiftTap < 350) caps = true;
                else shift = !shift;
                lastShiftTap = now;
                kbd.shift = shift; kbd.caps = caps; kbd.invalidate();
                break;
            }
            case Layouts.LANG:
                arabic = !arabic;
                P.get(this).edit().putString(P.LAST_LANG, arabic ? "ar" : "en").apply();
                mode = LETTERS; shift = false; caps = false;
                setLayout(); autoCap(); updateSuggestions();
                break;
            case Layouts.SYM: mode = SYM; setLayout(); break;
            case Layouts.SYM2: mode = SYM2; setLayout(); break;
            case Layouts.ABC: mode = LETTERS; setLayout(); break;
            case Layouts.EMOJI: showEmoji(); break;
            case Layouts.COMMA: case Layouts.PERIOD: onText(k.text); break;
            default: onText(k.text);
        }
    }

    private void space(InputConnection ic) {
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        String word = Text.currentWord(before);
        long now = System.currentTimeMillis();
        // مسافتان = نقطة
        if (word.isEmpty() && P.on(this, P.DOUBLE_SPACE, true) && now - lastSpaceTime < 450 && before != null && before.length() >= 2
                && before.charAt(before.length() - 1) == ' ' && Text.isWordChar(before.charAt(before.length() - 2))) {
            ic.deleteSurroundingText(1, 0);
            ic.commitText(". ", 1);
            lastSpaceTime = 0;
            autoCap(); updateSuggestions();
            return;
        }
        String phrase = Text.expand(shortcuts, word);
        if (phrase != null) {
            ic.deleteSurroundingText(word.length(), 0);
            ic.commitText(phrase + " ", 1);
        } else {
            if (!word.isEmpty() && !Text.isArabic(word) && P.on(this, P.AUTOCORRECT, true) && !noSuggest) {
                String fix = Store.dict(this, false).correction(word);
                if (fix != null) {
                    if (Character.isUpperCase(word.charAt(0))) fix = Character.toUpperCase(fix.charAt(0)) + fix.substring(1);
                    ic.deleteSurroundingText(word.length(), 0);
                    ic.commitText(fix, 1);
                    word = fix;
                }
            }
            learn(word, Text.previousWord(before));
            ic.commitText(" ", 1);
        }
        lastSpaceTime = now;
        autoCap();
        updateSuggestions();
    }

    private void enter(InputConnection ic) {
        if (ic == null) return;
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei == null ? 0 : ei.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean noAction = ei == null || (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        learnCurrent(ic);
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(action);
        else ic.commitText("\n", 1);
        autoCap();
        updateSuggestions();
    }

    @Override public void onCursor(int steps) {
        int code = steps > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        for (int i = 0; i < Math.abs(steps); i++) sendDownUpKeyEvents(code);
        updateSuggestions();
    }

    @Override public void onDeleteWord() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence b = ic.getTextBeforeCursor(64, 0);
        if (b == null || b.length() == 0) return;
        int i = b.length();
        while (i > 0 && !Text.isWordChar(b.charAt(i - 1))) i--;
        while (i > 0 && Text.isWordChar(b.charAt(i - 1))) i--;
        ic.deleteSurroundingText(b.length() - i, 0);
        updateSuggestions();
    }

    // ---------------- الأحرف الكبيرة تلقائياً ----------------
    private void autoCap() {
        if (arabic || mode != LETTERS || caps || !P.on(this, P.AUTOCAP, true)) return;
        InputConnection ic = getCurrentInputConnection();
        EditorInfo ei = getCurrentInputEditorInfo();
        if (ic == null || ei == null || ei.inputType == InputType.TYPE_NULL) return;
        boolean want = ic.getCursorCapsMode(ei.inputType) != 0;
        if (want != shift) { shift = want; kbd.shift = want; kbd.invalidate(); }
    }

    // ---------------- الاقتراحات ----------------
    private String currentWordCache = "";
    private boolean toolsForced;

    private void updateSuggestions() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || sugRow == null) return;
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        String word = Text.currentWord(before);
        String prev = Text.previousWord(before);
        currentWordCache = word;
        List<String> list = new ArrayList<>();
        if (!noSuggest && mode == LETTERS) {
            boolean ar = word.isEmpty() ? arabic : Text.isArabic(word) || (arabic && !word.matches(".*[a-zA-Z].*"));
            if (!word.isEmpty() || prev != null) list.addAll(Store.dict(this, ar).suggest(word, prev, 3));
            String em = word.isEmpty() ? null : Emoji.forWord(word);
            if (em != null) { if (list.size() >= 3) list.set(2, em); else list.add(em); }
            if (!word.isEmpty() && !list.contains(word) && !word.matches("\\d+")) {
                // الكلمة كما كُتبت تظهر كخيار (مثل سامسونق) إن لم تكن ضمن الاقتراحات
                if (list.size() >= 3) list.set(2, word); else list.add(word);
            }
            if (!arabic || !ar) for (int i = 0; i < list.size(); i++) {
                String s = list.get(i);
                if (!word.isEmpty() && Character.isUpperCase(word.charAt(0)) && !s.isEmpty()) list.set(i, Character.toUpperCase(s.charAt(0)) + s.substring(1));
            }
        }
        boolean show = !list.isEmpty() && !toolsForced;
        for (int i = 0; i < 3; i++) {
            sug[i].setText(i < list.size() ? list.get(i) : "");
            sug[i].setTypeface(i == 0 ? Typeface.create("sans-serif-medium", Typeface.BOLD) : Typeface.DEFAULT);
            sug[i].setContentDescription(i < list.size() ? "اقتراح " + list.get(i) : null);
        }
        sugRow.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        toolRow.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
        writeState("keyboard");
        if (!show && otp != null) showStatus("الرمز " + otp, v -> { InputConnection c = getCurrentInputConnection(); if (c != null) c.commitText(otp, 1); otp = null; hideStatus(); });
    }

    private void pickSuggestion(int i) {
        String s = sug[i].getText().toString();
        if (s.isEmpty()) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        String word = Text.currentWord(before);
        if (!word.isEmpty()) ic.deleteSurroundingText(word.length(), 0);
        boolean emoji = !Character.isLetterOrDigit(s.codePointAt(0));
        if (emoji && !word.isEmpty()) ic.commitText(word + " " + s + " ", 1);
        else ic.commitText(s + " ", 1);
        if (!emoji) learn(s, Text.previousWord(before));
        lastSpaceTime = System.currentTimeMillis();
        autoCap();
        updateSuggestions();
    }

    private void learnCurrent(InputConnection ic) {
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        learn(Text.currentWord(before), Text.previousWord(before));
    }

    private void learn(String word, String prev) {
        if (incognito || !P.on(this, P.LEARN, true) || word == null || word.length() < 2) return;
        boolean ar = Text.isArabic(word);
        bg.execute(() -> Store.get(this).learn(this, ar, word, prev));
    }

    // ---------------- رمز التحقق ----------------
    private void findOtp() {
        otp = null;
        hideStatus();
        long now = System.currentTimeMillis();
        try {
            ClipData cd = clipboard == null ? null : clipboard.getPrimaryClip();
            ClipDescription desc = clipboard == null ? null : clipboard.getPrimaryClipDescription();
            if (cd != null && cd.getItemCount() > 0 && desc != null && now - desc.getTimestamp() < 10 * 60 * 1000) {
                CharSequence t = cd.getItemAt(0).getText();
                if (t != null && t.toString().trim().matches("\\d{4,8}")) otp = t.toString().trim();
            }
        } catch (Exception ignored) { }
        if (otp == null && P.on(this, P.OTP_SMS, true) && checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor c = getContentResolver().query(Uri.parse("content://sms/inbox"), new String[]{"body", "date"}, "date>?",
                    new String[]{"" + (now - 10 * 60 * 1000)}, "date DESC LIMIT 3")) {
                while (c != null && c.moveToNext() && otp == null) otp = Text.otp(c.getString(0));
            } catch (Exception ignored) { }
        }
    }

    private void showStatus(String text, View.OnClickListener l) {
        if (status == null) return;
        status.setText(text);
        GradientDrawable g = new GradientDrawable();
        g.setColor(theme.accent);
        g.setCornerRadius(dp(16));
        status.setBackground(g);
        status.setTextColor(0xFFFFFFFF);
        status.setOnClickListener(l);
        status.setContentDescription(text);
        status.setVisibility(View.VISIBLE);
    }

    private void hideStatus() { if (status != null) status.setVisibility(View.GONE); }

    // ---------------- الحافظة ----------------
    private void onClipChanged() {
        if (!P.on(this, P.CLIP_HISTORY, true) || incognito) return;
        try {
            ClipData cd = clipboard.getPrimaryClip();
            ClipDescription d = clipboard.getPrimaryClipDescription();
            if (cd == null || cd.getItemCount() == 0) return;
            if (d != null && d.getExtras() != null && d.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)) return; // كلمات السر المنسوخة لا تُحفظ
            CharSequence t = cd.getItemAt(0).getText();
            if (t != null) { String s = t.toString(); bg.execute(() -> Store.get(this).addClip(s)); }
        } catch (Exception ignored) { }
    }

    private void showClips() {
        host.removeAllViews();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(theme.bg);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(iconBtn(Ico.BACK, "رجوع للكيبورد", v -> showKeyboard()));
        TextView title = label("الحافظة", 16, theme.barText);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView clear = label("مسح غير المثبّت", 13, theme.accent);
        clear.setPadding((int) dp(12), (int) dp(8), (int) dp(12), (int) dp(8));
        clear.setOnClickListener(v -> { Store.get(this).clearClips(); showClips(); });
        head.addView(clear);
        panel.addView(head);
        List<Store.Clip> clips = Store.get(this).clips();
        if (clips.isEmpty()) {
            TextView e = label(incognito ? "الحافظة لا تُحفظ في هذه الخانة" : "انسخ أي نص ويظهر هنا. المثبّت يبقى، والباقي يُحذف بعد 3 أيام.", 14, theme.hint);
            e.setGravity(Gravity.CENTER);
            e.setPadding((int) dp(24), (int) dp(30), (int) dp(24), (int) dp(30));
            panel.addView(e, new LinearLayout.LayoutParams(-1, (int) (kbd.getHeight() > 0 ? kbd.getHeight() - dp(44) : dp(200))));
        } else {
            ListView lv = new ListView(this);
            lv.setDivider(null);
            lv.setAdapter(new BaseAdapter() {
                public int getCount() { return clips.size(); }
                public Object getItem(int i) { return clips.get(i); }
                public long getItemId(int i) { return clips.get(i).id; }
                public View getView(int i, View v, ViewGroup p) {
                    Store.Clip c = clips.get(i);
                    TextView t = label((c.pinned ? "📌 " : "") + c.text, 15, theme.keyText);
                    t.setMaxLines(2);
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    GradientDrawable g = new GradientDrawable();
                    g.setColor(theme.key);
                    g.setCornerRadius(dp(10));
                    t.setBackground(g);
                    t.setPadding((int) dp(14), (int) dp(10), (int) dp(14), (int) dp(10));
                    FrameLayout f = new FrameLayout(MidadIME.this);
                    f.setPadding((int) dp(8), (int) dp(4), (int) dp(8), (int) dp(4));
                    f.addView(t);
                    return f;
                }
            });
            lv.setOnItemClickListener((p, v, i, id) -> { InputConnection ic = getCurrentInputConnection(); if (ic != null) ic.commitText(clips.get(i).text, 1); showKeyboard(); });
            lv.setOnItemLongClickListener((p, v, i, id) -> {
                Store.Clip c = clips.get(i);
                Store.get(this).pinClip(c.id, !c.pinned);
                showClips();
                return true;
            });
            panel.addView(lv, new LinearLayout.LayoutParams(-1, (int) (kbd.getHeight() > 0 ? kbd.getHeight() - dp(44) : dp(200))));
            TextView hint = label("المس للصق · اضغط مطولاً للتثبيت أو إلغائه", 11.5f, theme.hint);
            hint.setGravity(Gravity.CENTER);
            panel.addView(hint, new LinearLayout.LayoutParams(-1, (int) dp(22)));
        }
        host.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        bar.setVisibility(View.GONE);
        writeState("clips");
    }

    private TextView label(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    // ---------------- الإيموجي ----------------
    private void showEmoji() {
        host.removeAllViews();
        bar.setVisibility(View.GONE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(theme.bg);
        int h = kbd.getHeight() > 0 ? kbd.getHeight() + (int) dp(46) : (int) dp(280);
        GridView grid = new GridView(this);
        grid.setNumColumns(8);
        grid.setVerticalSpacing((int) dp(2));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        hs.addView(tabs);
        String[] recents = recentEmoji();
        int start = recents.length > 0 ? 0 : 1;
        for (int i = 0; i < Emoji.TABS.length; i++) {
            final int idx = i;
            TextView t = label(Emoji.TABS[i], 20, theme.keyText);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(Emoji.NAMES[i]);
            t.setOnClickListener(v -> fillEmoji(grid, idx));
            tabs.addView(t, new LinearLayout.LayoutParams((int) dp(46), (int) dp(42)));
        }
        panel.addView(hs);
        panel.addView(grid, new LinearLayout.LayoutParams(-1, h - (int) dp(42 + 46)));
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        TextView abc = label(arabic ? "أبج" : "ABC", 15, theme.keyText);
        abc.setGravity(Gravity.CENTER);
        abc.setContentDescription("الحروف");
        abc.setOnClickListener(v -> showKeyboard());
        bottom.addView(abc, new LinearLayout.LayoutParams((int) dp(70), (int) dp(46)));
        View sp = new View(this);
        bottom.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        bottom.addView(iconBtn(Ico.DEL, "حذف", v -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)));
        panel.addView(bottom);
        fillEmoji(grid, start);
        host.addView(panel, new FrameLayout.LayoutParams(-1, h));
        writeState("emoji");
    }

    private void fillEmoji(GridView grid, int tab) {
        String[] items = tab == 0 ? recentEmoji() : Emoji.SETS[tab];
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return items.length; }
            public Object getItem(int i) { return items[i]; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup p) {
                TextView t = v instanceof TextView ? (TextView) v : label("", 26, theme.keyText);
                t.setText(items[i]);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight((int) dp(44));
                t.setContentDescription(items[i]);
                return t;
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(items[i], 1);
            addRecentEmoji(items[i]);
        });
    }

    private String[] recentEmoji() {
        String s = P.get(this).getString("recent_emoji", "");
        return s.isEmpty() ? new String[0] : s.split("\u0001");
    }

    private void addRecentEmoji(String e) {
        List<String> l = new ArrayList<>(Arrays.asList(recentEmoji()));
        l.remove(e);
        l.add(0, e);
        while (l.size() > 128) l.remove(l.size() - 1);
        P.get(this).edit().putString("recent_emoji", String.join("\u0001", l)).apply();
    }

    // ---------------- الصوت ----------------
    private void voice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { openSettings("mic"); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { sugRow.setVisibility(View.INVISIBLE); showStatus("الكتابة بالصوت غير متاحة", null); return; }
        if (speech == null) speech = SpeechRecognizer.createSpeechRecognizer(this);
        speech.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) { showStatus("تكلّم الآن…", v -> speech.stopListening()); }
            public void onBeginningOfSpeech() { }
            public void onRmsChanged(float v) { }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { showStatus("…", null); }
            public void onError(int e) { showStatus("لم أسمع جيداً، حاول مجدداً", null); ui.postDelayed(MidadIME.this::hideStatus, 2000); }
            public void onResults(Bundle r) {
                ArrayList<String> res = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                hideStatus();
                if (res != null && !res.isEmpty()) {
                    InputConnection ic = getCurrentInputConnection();
                    if (ic != null) ic.commitText(res.get(0) + " ", 1);
                }
            }
            public void onPartialResults(Bundle b) { }
            public void onEvent(int t, Bundle b) { }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, arabic ? "ar-LY" : "en-US");
        speech.startListening(i);
    }

    private void openSettings(String extra) {
        Intent i = new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (extra != null) i.putExtra("ask", extra);
        startActivity(i);
        requestHideSelf(0);
    }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        if (ns == ne && (ns != os + 1 && ns != os - 1)) ui.post(this::updateSuggestions); // تحريك المؤشر يدوياً
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    /** حالة صغيرة لاختبارات المحاكي: اللوحة الظاهرة والاقتراحات وأماكنها وأدوات الشريط. */
    private void writeState(String panel) {
        ui.post(() -> {
            try {
                java.io.File dir = getExternalFilesDir(null);
                if (dir == null) return;
                StringBuilder b = new StringBuilder("panel\t").append(panel).append("\n").append("lang\t").append(arabic ? "ar" : "en").append("\n").append("theme\t").append(theme.name).append("\n");
                int[] loc = new int[2];
                for (TextView t : sug) {
                    t.getLocationOnScreen(loc);
                    b.append("sug\t").append(t.getText()).append('\t').append(loc[0] + t.getWidth() / 2).append('\t').append(loc[1] + t.getHeight() / 2).append('\n');
                }
                List<View> tools = new ArrayList<>();
                for (int i = 0; toolRow != null && i < toolRow.getChildCount(); i++) if (toolRow.getVisibility() == View.VISIBLE) tools.add(toolRow.getChildAt(i));
                if (sugRow.getVisibility() == View.VISIBLE) tools.add(sugRow.getChildAt(0));
                for (View v : tools) {
                    if (v.getContentDescription() == null) continue;
                    v.getLocationOnScreen(loc);
                    b.append("tool\t").append(v.getContentDescription()).append('\t').append(loc[0] + v.getWidth() / 2).append('\t').append(loc[1] + v.getHeight() / 2).append('\n');
                }
                java.nio.file.Files.write(new java.io.File(dir, "state.tsv").toPath(), b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ignored) { }
        });
    }
}
