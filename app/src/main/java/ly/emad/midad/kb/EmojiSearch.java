package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.text.EmojiSuggest;

/** 3.1.6 (his second picture): the emoji panel's search. It sits in the strip above the letters: the results row on top, the
 *  search line low, right above the keys. While it is open the keyboard's letters type into {@link #buffer} (the app's field is
 *  not touched); a tapped result goes into the app's field and the search stays for another. × goes back to the emoji panel.
 *  Uses the same index as the suggestion bar ({@link EmojiSuggest}), Arabic and English. */
final class EmojiSearch {
    interface Host {
        Editor appEditor();
        Context ctx();
        int[] colors();
        void typed(String emoji);
        void closeSearch(boolean backToPanel);
        void changed();
    }

    static final int MAX = 24;

    private final Host host;
    private final Context c;
    private final float d;
    private final LinearLayout root, results;
    private final TextView field, hint, close;
    private final StringBuilder q = new StringBuilder();
    private final List<String> shown = new ArrayList<>();
    private final List<TextView> cells = new ArrayList<>();
    private boolean open;

    /** The search line as an {@link Editor}: the letters, ⌫ and space go here; the cursor is always at its end. */
    final Editor buffer = new Editor() {
        @Override public CharSequence before(int n) { return q.length() <= n ? q.toString() : q.substring(q.length() - n); }
        @Override public CharSequence after(int n) { return ""; }
        @Override public CharSequence selected() { return ""; }
        @Override public void commit(CharSequence s) {
            if (s == null) return;
            for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch != '\n' && q.length() < 40) q.append(ch); }
            update();
        }
        @Override public void deleteBefore(int n) {
            int cut = Math.min(Math.max(n, 1), q.length());
            if (cut > 0 && Character.isLowSurrogate(q.charAt(q.length() - cut)) && q.length() > cut) cut++;
            q.setLength(q.length() - cut);
            update();
        }
        @Override public void replaceBefore(int n, CharSequence s) { q.setLength(Math.max(0, q.length() - n)); commit(s); }
        @Override public void enter() { host.closeSearch(false); }
        @Override public void moveCursor(int chars) { }
        @Override public boolean select(int start, int end) { return false; }
        @Override public int[] selection() { return new int[]{q.length(), q.length()}; }
        @Override public boolean contextAction(int id) { return false; }
        @Override public boolean commitImage(File f, String mime) { return false; }
    };

    EmojiSearch(Host host) {
        this.host = host;
        this.c = host.ctx();
        this.d = c.getResources().getDisplayMetrics().density;
        int[] col = host.colors();
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(6), dp(4), dp(6), dp(4));
        root.setBackgroundColor(col[0]);

        HorizontalScrollView sc = new HorizontalScrollView(c);
        sc.setHorizontalScrollBarEnabled(false);
        results = new LinearLayout(c);
        results.setOrientation(LinearLayout.HORIZONTAL);
        results.setGravity(Gravity.CENTER_VERTICAL);
        sc.addView(results, new HorizontalScrollView.LayoutParams(-2, dp(46)));
        hint = new TextView(c);
        hint.setTextSize(13);
        hint.setTextColor(col[2]);
        hint.setAlpha(0.7f);
        hint.setGravity(Gravity.CENTER);
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(sc, new LinearLayout.LayoutParams(-1, dp(46)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(46)));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(12), 0, dp(4), 0);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(col[1]);
        g.setStroke(dp(1), col[3]);
        line.setBackground(g);
        TextView icon = new TextView(c);
        icon.setText("⌕");
        icon.setTextSize(18);
        icon.setTextColor(col[3]);
        line.addView(icon, new LinearLayout.LayoutParams(-2, -2));
        field = new TextView(c);
        field.setTextSize(16);
        field.setTextColor(col[2]);
        field.setSingleLine(true);
        field.setPadding(dp(8), 0, dp(8), 0);
        field.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        line.addView(field, new LinearLayout.LayoutParams(0, dp(40), 1f));
        close = new TextView(c);
        close.setText("✕");
        close.setTextSize(16);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setTextColor(col[2]);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("إغلاق البحث");
        close.setOnClickListener(v -> host.closeSearch(true));
        line.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, dp(42));
        ll.topMargin = dp(4);
        root.addView(line, ll);
    }

    View view() { return root; }

    boolean shown() { return open; }

    void onShow() {
        open = true;
        q.setLength(0);
        update();
    }

    void onHide() { open = false; }

    String query() { return q.toString(); }

    List<String> results() { return new ArrayList<>(shown); }

    private void update() {
        if (q.length() == 0) {
            field.setText("ابحث عن رمز: «قلب»، «ليبيا»، heart");
            field.setAlpha(0.55f);
        } else {
            field.setText(q + "|");
            field.setAlpha(1f);
        }
        shown.clear();
        EmojiSuggest es = EmojiSuggest.shared();
        if (es != null && q.toString().trim().length() > 0) shown.addAll(es.search(q, MAX));
        results.removeAllViews();
        cells.clear();
        for (String e : shown) {
            TextView t = new TextView(c);
            t.setText(e);
            t.setTextSize(26);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(e);
            t.setOnClickListener(v -> host.typed(e));
            results.addView(t, new LinearLayout.LayoutParams(dp(46), dp(46)));
            cells.add(t);
        }
        String h = es == null ? "تُحمَّل قائمة الرموز…" : q.toString().trim().isEmpty() ? "اكتب اسم الرمز بالعربية أو الإنجليزية"
                : shown.isEmpty() ? "لا توجد رموز بهذا الاسم" : null;
        hint.setText(h == null ? "" : h);
        hint.setVisibility(h == null ? View.GONE : View.VISIBLE);
        host.changed();
    }

    /** state.tsv: «esearch 1», «esearch_q», «esearch_r <emoji> <cx> <cy>», «esearch_close <cx> <cy>», «esearch_field <cx> <cy>». */
    void stateLines(StringBuilder sb) {
        sb.append("esearch 1\n");
        sb.append("esearch_q ").append(KeyboardView.clean(q.toString())).append('\n');
        int[] loc = new int[2];
        for (TextView t : cells) {
            if (!t.isShown() || t.getWidth() <= 0) continue;
            t.getLocationOnScreen(loc);
            sb.append("esearch_r ").append(t.getText()).append(' ').append(loc[0] + t.getWidth() / 2).append(' ')
                    .append(loc[1] + t.getHeight() / 2).append('\n');
        }
        pos(sb, "esearch_close", close);
        pos(sb, "esearch_field", field);
        if (hint.getVisibility() == View.VISIBLE) sb.append("esearch_hint ").append(KeyboardView.clean(hint.getText().toString())).append('\n');
    }

    private static void pos(StringBuilder sb, String name, View v) {
        if (v.getWidth() <= 0) return;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        sb.append(name).append(' ').append(loc[0] + v.getWidth() / 2).append(' ').append(loc[1] + v.getHeight() / 2).append('\n');
    }

    private int dp(float v) { return Math.round(v * d); }
}
