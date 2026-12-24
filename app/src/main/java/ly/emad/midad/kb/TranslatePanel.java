package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** The bar's 文A (3.1.1): translates the selected text, or the whole field when nothing is selected, into the chosen language
 *  (ML Kit on the phone; the language pack downloads once). Nothing changes in the field until he taps «بدّل النص». */
final class TranslatePanel implements Panel {
    static final String[][] LANGS = {{"auto", "تلقائي"}, {"en", "إنجليزي"}, {"ar", "عربي"}, {"fr", "فرنسي"}, {"it", "إيطالي"}, {"tr", "تركي"}};
    static final int MAX = 1500;

    private final PanelHost host;
    private final Context c;
    private final int[] col;
    private final float d;
    private final LinearLayout root;
    private final TextView[] chips = new TextView[LANGS.length];
    private final TextView status, result, replace, copy;
    private String to, source = "", out = "";
    private boolean whole;
    private int run;

    TranslatePanel(PanelHost host) {
        this.host = host;
        c = host.ctx();
        col = host.colors();
        d = c.getResources().getDisplayMetrics().density;
        to = ly.emad.midad.clip.Translate.target(host.src());
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(col[0]);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = dp(8);
        root.setPadding(p, p, p, p);

        LinearLayout langs = new LinearLayout(c);
        langs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < LANGS.length; i++) {
            final String id = LANGS[i][0];
            chips[i] = button(LANGS[i][1], 13, false);
            chips[i].setOnClickListener(v -> { to = id; paint(); translate(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(34), 1f);
            l.setMargins(dp(3), 0, dp(3), 0);
            langs.addView(chips[i], l);
        }
        root.addView(langs, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(c);
        status.setTextSize(12.5f);
        status.setTextColor((col[2] & 0x00FFFFFF) | 0xAA000000);
        status.setPadding(dp(6), dp(6), dp(6), dp(2));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(c);
        result = new TextView(c);
        result.setTextSize(16);
        result.setTextColor(col[2]);
        result.setTextIsSelectable(false);
        result.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable rg = new GradientDrawable();
        rg.setCornerRadius(dp(12));
        rg.setColor(col[1]);
        sv.setBackground(rg);
        sv.addView(result, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.setMargins(0, dp(4), 0, dp(6));
        root.addView(sv, sl);

        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        replace = button("بدّل النص", 15, true);
        replace.setOnClickListener(v -> doReplace());
        copy = button("نسخ", 15, false);
        copy.setOnClickListener(v -> doCopy());
        TextView back = button("أبج", 15, false);
        back.setContentDescription("رجوع للحروف");
        back.setOnClickListener(v -> host.close());
        acts.addView(replace, actLp(1.4f));
        acts.addView(copy, actLp(1f));
        acts.addView(back, actLp(0.8f));
        root.addView(acts, new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private LinearLayout.LayoutParams actLp(float w) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, w);
        l.setMargins(dp(3), 0, dp(3), 0);
        return l;
    }

    private int dp(float v) { return Math.round(v * d); }

    private TextView button(String label, float sp, boolean accent) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(sp);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        style(t, accent);
        return t;
    }

    private void style(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(17));
        g.setColor(on ? col[3] : col[1]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setTextColor(on ? 0xFFFFFFFF : col[2]);
    }

    private void paint() { for (int i = 0; i < LANGS.length; i++) style(chips[i], LANGS[i][0].equals(to)); }

    @Override public View view() { return root; }

    @Override public String id() { return "translate"; }

    @Override public void onShow() {
        paint();
        Editor e = host.editor();
        CharSequence sel = e.selected();
        whole = sel == null || sel.length() == 0;
        if (whole) {
            CharSequence b = e.before(MAX + 1), a = e.after(MAX + 1);
            source = (b == null ? "" : b.toString()) + (a == null ? "" : a.toString());
        } else source = sel.toString();
        translate();
    }

    @Override public void onHide() { run++; }

    private void translate() {
        out = "";
        result.setText("");
        replace.setEnabled(false);
        copy.setEnabled(false);
        if (source.trim().isEmpty()) { status.setText("اكتب ولا حدد نص، وبعدين اضغط 文A"); host.changed(); return; }
        if (source.length() > MAX) { status.setText("النص طويل، حدد الجزء اللي تبي تترجمه"); host.changed(); return; }
        ly.emad.midad.clip.Translate t = ly.emad.midad.clip.Translate.get();
        if (t == null) { status.setText("الترجمة مش موجودة في النسخة هذي"); host.changed(); return; }
        final int my = ++run;
        status.setText("نترجم…");
        host.changed();
        t.run(c, source, to, new ly.emad.midad.clip.Translate.Cb() {
            @Override public void progress(String line) { if (my == run) { status.setText(line); host.changed(); } }
            @Override public void ok(String text) {
                if (my != run) return;
                out = text == null ? "" : text;
                result.setText(out);
                status.setText(whole ? "ترجمة كل اللي في الخانة" : "ترجمة النص المحدد");
                replace.setEnabled(!out.isEmpty());
                copy.setEnabled(!out.isEmpty());
                host.changed();
            }
            @Override public void err(String msg) { if (my == run) { status.setText(msg); host.changed(); } }
        });
    }

    private void doReplace() {
        if (out.isEmpty()) return;
        Editor e = host.editor();
        if (whole) e.select(0, source.length());
        e.commit(out);
        host.close();
    }

    private void doCopy() {
        if (out.isEmpty()) return;
        try {
            android.content.ClipboardManager cm = c.getSystemService(android.content.ClipboardManager.class);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("ترجمة", out));
        } catch (Throwable ignored) { }
        host.close();
    }

    /** state.tsv: «tr_status …», «tr_result …», «tr_btn <label> <cx> <cy>». */
    public void stateLines(StringBuilder sb) {
        sb.append("tr_to ").append(to).append('\n');
        sb.append("tr_status ").append(KeyboardView.clean(status.getText().toString())).append('\n');
        if (!out.isEmpty()) sb.append("tr_result ").append(KeyboardView.clean(out)).append('\n');
        int[] loc = new int[2];
        TextView[] all = {replace, copy};
        for (TextView b : all) {
            if (b.getWidth() <= 0) continue;
            b.getLocationOnScreen(loc);
            sb.append("tr_btn ").append(b.getText().toString().replace(' ', '_')).append(' ')
                    .append(loc[0] + b.getWidth() / 2).append(' ').append(loc[1] + b.getHeight() / 2).append('\n');
        }
    }
}
