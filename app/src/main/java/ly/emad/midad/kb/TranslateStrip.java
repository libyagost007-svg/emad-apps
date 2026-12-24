package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 3.1.5: the bar's 文A as a short strip above the keys (his video: the old panel took the letters' place, so in an empty
 *  field he could not type, and the white result box did nothing when tapped). The letters stay and type; the strip
 *  translates what is in the field a moment after he stops typing, or the selected text when he opens it with a selection.
 *  Tapping the result, or «استبدال النص», puts the translation in place of the text; «نسخ» copies it.
 *
 *  Translation runs on the phone (ML Kit); only the language file downloads once, so nothing he types leaves the phone.
 *  It is off in password fields. While the strip is closed it does nothing at all (no listener, no timer). */
final class TranslateStrip {
    static final String[][] LANGS = {{"auto", "تلقائي"}, {"en", "الإنجليزية"}, {"ar", "العربية"}, {"fr", "الفرنسية"}, {"it", "الإيطالية"}, {"tr", "التركية"}};
    static final int MAX = 1500;
    /** The pause after the last letter before translating (his typing is not interrupted by work on every key). */
    static final int PAUSE_MS = 700;

    interface Host {
        Editor editor();
        Context ctx();
        int[] colors();
        ly.emad.midad.core.Prefs.Src src();
        void closeStrip();
        void changed();
    }

    private final Host host;
    private final Context c;
    private final int[] col;
    private final float d;
    private final LinearLayout root;
    private final TextView[] chips = new TextView[LANGS.length];
    private final TextView result, replace, copy, close;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable later = this::translateNow;
    private String to, source = "", out = "", status = "";
    private boolean whole = true, shown, locked;
    private int run;

    TranslateStrip(Host host) {
        this.host = host;
        c = host.ctx();
        col = host.colors();
        d = c.getResources().getDisplayMetrics().density;
        to = ly.emad.midad.clip.Translate.target(host.src());
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(6), dp(4), dp(6), dp(4));
        root.setBackgroundColor((col[0] & 0x00FFFFFF) | 0xF2000000);

        // row 1: the languages (they scroll sideways when the screen is narrow) and × on the left
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout langs = new LinearLayout(c);
        langs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < LANGS.length; i++) {
            final String id = LANGS[i][0];
            chips[i] = pill(LANGS[i][1], 12.5f);
            chips[i].setPadding(dp(11), 0, dp(11), 0);
            chips[i].setOnClickListener(v -> { to = id; paint(); source = ""; translateNow(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, dp(28));
            l.setMarginEnd(dp(5));
            langs.addView(chips[i], l);
        }
        hs.addView(langs, new HorizontalScrollView.LayoutParams(-2, dp(28)));
        top.addView(hs, new LinearLayout.LayoutParams(0, dp(30), 1f));
        close = pill("✕", 14);
        close.setContentDescription("إغلاق الترجمة");
        close.setOnClickListener(v -> host.closeStrip());
        top.addView(close, new LinearLayout.LayoutParams(dp(34), dp(28)));
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // row 2: the result (tap = put it in place of the text), «استبدال النص», «نسخ»
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        result = new TextView(c);
        result.setTextSize(15);
        result.setTextColor(col[2]);
        result.setMaxLines(2);
        result.setEllipsize(TextUtils.TruncateAt.END);
        result.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        result.setPadding(dp(10), dp(2), dp(10), dp(2));
        GradientDrawable rg = new GradientDrawable();
        rg.setCornerRadius(dp(10));
        rg.setColor(col[1]);
        result.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), rg, null));
        result.setClickable(true);
        result.setSoundEffectsEnabled(false);
        result.setContentDescription("نص الترجمة، اضغط لاستبدال النص به");
        result.setOnClickListener(v -> doReplace());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, dp(44), 1f);
        rl.setMarginEnd(dp(5));
        row.addView(result, rl);
        replace = pill("استبدال النص", 13);
        replace.setPadding(dp(10), 0, dp(10), 0);
        replace.setOnClickListener(v -> doReplace());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, dp(40));
        bl.setMarginEnd(dp(5));
        row.addView(replace, bl);
        copy = pill("نسخ", 13);
        copy.setPadding(dp(12), 0, dp(12), 0);
        copy.setOnClickListener(v -> doCopy());
        row.addView(copy, new LinearLayout.LayoutParams(-2, dp(40)));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(4);
        root.addView(row, rowLp);
    }

    View view() { return root; }

    boolean shown() { return shown; }

    private int dp(float v) { return Math.round(v * d); }

    private TextView pill(String label, float sp) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        style(t, false);
        return t;
    }

    private void style(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(on ? col[3] : col[1]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setTextColor(on ? 0xFFFFFFFF : col[2]);
    }

    private void paint() {
        for (int i = 0; i < LANGS.length; i++) style(chips[i], LANGS[i][0].equals(to));
        boolean has = !out.isEmpty();
        style(replace, has);
        replace.setEnabled(has);
        copy.setEnabled(has);
        replace.setAlpha(has ? 1f : 0.45f);
        copy.setAlpha(has ? 1f : 0.45f);
    }

    /** Opens on the selection when there is one (as before), otherwise on the whole field. passwordField: off. */
    void onShow(boolean passwordField) {
        shown = true;
        locked = passwordField;
        run++;
        out = "";
        source = "";
        CharSequence sel = host.editor().selected();
        whole = sel == null || sel.length() == 0;
        paint();
        if (locked) { setStatus("الترجمة متوقفة في خانات كلمات المرور"); return; }
        translateNow();
    }

    void onHide() {
        shown = false;
        run++;
        h.removeCallbacks(later);
    }

    /** The field changed (a key, a delete, the app itself): translate again after a short pause. */
    void onText() {
        if (!shown || locked) return;
        if (!whole) {
            CharSequence sel = host.editor().selected();
            if (sel != null && sel.length() > 0) return;   // still on the selection he opened it with
            whole = true;
        }
        h.removeCallbacks(later);
        h.postDelayed(later, PAUSE_MS);
    }

    private String readSource() {
        Editor e = host.editor();
        if (!whole) {
            CharSequence sel = e.selected();
            if (sel != null && sel.length() > 0) return sel.toString();
            whole = true;
        }
        CharSequence b = e.before(MAX + 1), a = e.after(MAX + 1);
        return (b == null ? "" : b.toString()) + (a == null ? "" : a.toString());
    }

    private void setStatus(String s) {
        status = s;
        out = "";
        result.setText(s);
        result.setTextColor((col[2] & 0x00FFFFFF) | 0x99000000);
        paint();
        host.changed();
    }

    private void translateNow() {
        h.removeCallbacks(later);
        if (!shown || locked) return;
        String now = readSource();
        if (now.equals(source) && !out.isEmpty()) return;     // nothing new since the last translation
        source = now;
        final int my = ++run;
        if (now.trim().isEmpty()) { setStatus("اكتب، وتظهر الترجمة هنا"); return; }
        if (now.length() > MAX) { setStatus("النص طويل، حدّد الجزء الذي تريد ترجمته"); return; }
        ly.emad.midad.clip.Translate t = ly.emad.midad.clip.Translate.get();
        if (t == null) { setStatus("الترجمة غير موجودة في هذه النسخة"); return; }
        setStatus("جارٍ الترجمة…");
        t.run(c, now, to, new ly.emad.midad.clip.Translate.Cb() {
            @Override public void progress(String line) { if (my == run && shown) setStatus(line); }
            @Override public void ok(String text) {
                if (my != run || !shown) return;
                out = text == null ? "" : text;
                result.setText(out);
                result.setTextColor(col[2]);
                status = whole ? "ترجمة كل ما في الخانة" : "ترجمة النص المحدد";
                paint();
                host.changed();
            }
            @Override public void err(String msg) { if (my == run && shown) setStatus(msg); }
        });
    }

    /** Puts the translation in place of the text it came from. If the field changed since, it translates again first. */
    private void doReplace() {
        if (out.isEmpty()) return;
        String now = readSource();
        if (!now.equals(source)) { translateNow(); return; }
        Editor e = host.editor();
        if (whole) {
            int len = (e.before(MAX + 1) == null ? 0 : e.before(MAX + 1).length());
            int total = source.length();
            if (!e.select(0, total)) { e.moveCursor(total - len); e.deleteBefore(total); }
        }
        String put = out;
        host.closeStrip();      // closed first: the new text must not be translated again
        e.commit(put);
    }

    private void doCopy() {
        if (out.isEmpty()) return;
        try {
            android.content.ClipboardManager cm = c.getSystemService(android.content.ClipboardManager.class);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("ترجمة", out));
        } catch (Throwable ignored) { }
        host.closeStrip();
    }

    /** state.tsv: «tr_strip 1», «tr_to», «tr_status», «tr_result», «tr_btn <label> <cx> <cy>», «tr_box <cx> <cy>». */
    void stateLines(StringBuilder sb) {
        sb.append("tr_strip 1\n");
        sb.append("tr_to ").append(to).append('\n');
        sb.append("tr_status ").append(KeyboardView.clean(status)).append('\n');
        if (!out.isEmpty()) sb.append("tr_result ").append(KeyboardView.clean(out)).append('\n');
        int[] loc = new int[2];
        TextView[] all = {replace, copy, close};
        for (TextView b : all) {
            if (b.getWidth() <= 0) continue;
            b.getLocationOnScreen(loc);
            sb.append("tr_btn ").append(b == close ? "إغلاق" : b.getText().toString().replace(' ', '_')).append(' ')
                    .append(loc[0] + b.getWidth() / 2).append(' ').append(loc[1] + b.getHeight() / 2).append('\n');
        }
        if (result.getWidth() > 0) {
            result.getLocationOnScreen(loc);
            sb.append("tr_box ").append(loc[0] + result.getWidth() / 2).append(' ').append(loc[1] + result.getHeight() / 2).append('\n');
        }
        if (root.getHeight() > 0) {
            root.getLocationOnScreen(loc);
            sb.append("tr_strip_box ").append(loc[1]).append(' ').append(loc[1] + root.getHeight()).append('\n');
        }
    }
}
