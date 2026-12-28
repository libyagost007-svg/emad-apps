package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.clip.ClipActs;
import ly.emad.midad.clip.ClipIcons;
import ly.emad.midad.clip.ClipRules;
import ly.emad.midad.clip.ClipSearch;
import ly.emad.midad.clip.ClipStore;
import ly.emad.midad.clip.ClipTabs;

/** 3.1.21 «بحث في الحافظة»: the letters come back and type into the search line, the copies that match stand above it. A tap types
 *  the copy into the app's field and the search is over. What he searches for is never learned, kept or sent anywhere. */
final class ClipFind implements ClipStore.Listener {
    interface Host {
        Context ctx();
        int[] colors();
        ly.emad.midad.core.Prefs.Src src();
        void pasteClip(ClipRules.Item it);
        void closeFind(boolean backToPanel);
        void changed();
    }

    /** Rows made at most: more than that is a longer word away. */
    static final int MAX = 40;
    static final float ROW = 43f, LINE = 42f;

    private final Host host;
    private final Context c;
    private final float d;
    private final int[] col;
    private final LinearLayout root, list;
    private final ScrollView scroll;
    private final TextView field, hint, close;
    private final StringBuilder q = new StringBuilder();
    private final List<Object[]> rows = new ArrayList<>();
    private final Map<String, Object> folded = new HashMap<>();
    private int found;
    private boolean open;

    final Editor buffer = new Editor() {
        @Override public CharSequence before(int n) { return q.length() <= n ? q.toString() : q.substring(q.length() - n); }
        @Override public CharSequence after(int n) { return ""; }
        @Override public CharSequence selected() { return ""; }
        @Override public void commit(CharSequence s) {
            if (s == null) return;
            for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (q.length() < 60) q.append(ch == '\n' ? ' ' : ch); }
            update();
        }
        @Override public void deleteBefore(int n) {
            int cut = Math.min(Math.max(n, 1), q.length());
            if (cut > 0 && Character.isLowSurrogate(q.charAt(q.length() - cut)) && q.length() > cut) cut++;
            q.setLength(q.length() - cut);
            update();
        }
        @Override public void replaceBefore(int n, CharSequence s) { q.setLength(Math.max(0, q.length() - n)); commit(s); }
        @Override public void enter() { host.closeFind(false); }
        @Override public void moveCursor(int chars) { }
        @Override public boolean select(int start, int end) { return false; }
        @Override public int[] selection() { return new int[]{q.length(), q.length()}; }
        @Override public boolean contextAction(int id) { return false; }
        @Override public boolean commitImage(File f, String mime) { return false; }
    };

    ClipFind(Host host) {
        this.host = host;
        c = host.ctx();
        d = c.getResources().getDisplayMetrics().density;
        col = host.colors();
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(col[0] | 0xFF000000);
        scroll = new ScrollView(c) {
            // three rows at most, fewer when there are fewer: the app above keeps its room
            @Override protected void onMeasure(int ws, int hs) {
                super.onMeasure(ws, MeasureSpec.makeMeasureSpec(dp(ROW * 3), MeasureSpec.AT_MOST));
            }
        };
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> host.changed());
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        hint = new TextView(c);
        hint.setTextSize(13.5f);
        hint.setTextColor(col[2]);
        hint.setAlpha(0.7f);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12), dp(8), dp(12), dp(4));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(12), 0, dp(2), 0);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(col[1]);
        g.setStroke(dp(1), col[3]);
        line.setBackground(g);
        View icon = new View(c);
        icon.setBackground(ClipIcons.of(ClipIcons.SEARCH, dp(20), col[3], 0));
        line.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        field = new TextView(c);
        field.setTextSize(16);
        field.setTextColor(col[2]);
        field.setSingleLine(true);
        field.setEllipsize(TextUtils.TruncateAt.START);
        field.setPadding(dp(8), 0, dp(8), 0);
        field.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        line.addView(field, new LinearLayout.LayoutParams(0, dp(LINE - 2), 1f));
        close = new TextView(c);
        close.setText("✕");
        close.setTextSize(16);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setTextColor(col[2]);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("إغلاق البحث");
        close.setOnClickListener(v -> host.closeFind(true));
        line.addView(close, new LinearLayout.LayoutParams(dp(44), dp(LINE - 2)));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, dp(LINE));
        ll.setMargins(dp(6), dp(5), dp(6), dp(5));
        root.addView(line, ll);
    }

    View view() { return root; }

    boolean shown() { return open; }

    void onShow() {
        open = true;
        q.setLength(0);
        ClipStore.addListener(this);
        update();
    }

    void onHide() {
        open = false;
        ClipStore.removeListener(this);
        folded.clear();
        q.setLength(0);
        list.removeAllViews();
        rows.clear();
    }

    @Override public void onClipChanged() { if (open) update(); }

    private void update() {
        // the lock came back while he was searching: nothing of the clipboard stays on the screen
        if (ClipTabs.locked(c)) { host.closeFind(true); return; }
        String s = q.toString();
        field.setText(s.isEmpty() ? "اكتب أول الكلمة أو الرقم" : s + "|");
        field.setAlpha(s.isEmpty() ? 0.55f : 1f);
        List<ClipSearch.Hit> l = ClipSearch.find(ClipStore.view(c, host.src()).all(), s, folded);
        found = l.size();
        list.removeAllViews();
        rows.clear();
        for (ClipSearch.Hit x : l) { if (rows.size() >= MAX) break; list.addView(row(x)); }
        scroll.scrollTo(0, 0);
        String h = found > 0 ? null : s.trim().isEmpty() ? "لا يوجد منسوخ حتى الآن" : "لا يوجد منسوخ فيه «" + s.trim() + "»";
        hint.setText(h == null ? "" : h);
        hint.setVisibility(h == null ? View.GONE : View.VISIBLE);
        ly.emad.midad.core.Style.phoneTree(list);
        host.changed();
    }

    private View row(ClipSearch.Hit x) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        FrameLayout card = new FrameLayout(c);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000 | (col[2] & 0xFFFFFF)), null, null));
        Object[] ln = ClipSearch.line(x.item.text, x.from, x.to);
        SpannableString sp = new SpannableString((String) ln[0]);
        int a = (Integer) ln[1], b = (Integer) ln[2];
        if (b > a && a >= 0 && b <= sp.length()) {
            sp.setSpan(new ForegroundColorSpan(col[3]), a, b, 0);
            sp.setSpan(new StyleSpan(Typeface.BOLD), a, b, 0);
        }
        TextView t = new TextView(c);
        t.setText(sp);
        t.setTextSize(16);
        t.setTextColor(col[2]);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -1);
        tl.setMargins(dp(40), 0, dp(14), 0);
        card.addView(t, tl);
        if (x.item.pinned) {
            View pin = new View(c);
            pin.setBackground(ClipIcons.of(ClipIcons.PIN, dp(18), (col[2] & 0xFFFFFF) | 0x99000000, 0));
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.LEFT | Gravity.CENTER_VERTICAL);
            pl.leftMargin = dp(12);
            card.addView(pin, pl);
        }
        card.setContentDescription(x.item.text.length() > 200 ? x.item.text.substring(0, 200) : x.item.text);
        card.setClickable(true);
        card.setSoundEffectsEnabled(false);
        card.setOnClickListener(v -> host.pasteClip(x.item));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, dp(ROW) - 1));
        View div = new View(c);
        div.setBackgroundColor((col[2] & 0xFFFFFF) | 0x33000000);
        wrap.addView(div, new LinearLayout.LayoutParams(-1, 1));
        rows.add(new Object[]{card, x.item});
        return wrap;
    }

    /** state.tsv: «find 1», «find_q», «find_count», «find_r <cx> <cy> <text>», «find_close», «find_hint». */
    void stateLines(StringBuilder sb) {
        sb.append("find 1\nfind_q ").append(KeyboardView.clean(q.toString())).append("\nfind_count ").append(found).append('\n');
        int[] l = new int[2], s = new int[2];
        scroll.getLocationOnScreen(s);
        for (Object[] r : rows) {
            View v = (View) r[0];
            if (!v.isShown() || v.getWidth() <= 0) continue;
            v.getLocationOnScreen(l);
            int cy = l[1] + v.getHeight() / 2;
            if (cy < s[1] || cy > s[1] + scroll.getHeight()) continue;
            String t = ((ClipRules.Item) r[1]).text;
            sb.append("find_r ").append(l[0] + v.getWidth() / 2).append(' ').append(cy).append(' ').append(KeyboardView.clean(t.length() > 120 ? t.substring(0, 120) : t)).append('\n');
        }
        close.getLocationOnScreen(l);
        sb.append("find_close ").append(l[0] + close.getWidth() / 2).append(' ').append(l[1] + close.getHeight() / 2).append('\n');
        if (hint.getVisibility() == View.VISIBLE) sb.append("find_hint ").append(KeyboardView.clean(hint.getText().toString())).append('\n');
    }

    private int dp(float v) { return Math.round(v * d); }
}
