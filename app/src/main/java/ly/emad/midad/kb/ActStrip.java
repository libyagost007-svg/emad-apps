package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.clip.ClipActs;
import ly.emad.midad.clip.ClipClean;
import ly.emad.midad.clip.PhoneBook;

/** 3.1.21: what a button of a copied text asks before it does anything: the link's real address, which number of several, which
 *  country, or the cleaned text. It stands above the letters: what it tells on top, its buttons low, next to the keys. Nothing
 *  opens or is typed from here without a press. */
final class ActStrip {
    interface Host {
        Context ctx();
        int[] colors();
        /** «call» / «wa» / «code» for this number. */
        void phone(ClipActs.Phone p, String act);
        void open(ClipActs.Link l);
        void askLink(ClipActs.Link l);
        void country(ClipActs.Phone p, PhoneBook.Place at);
        void askCountry(ClipActs.Phone p);
        void whatsApp(String pkg, ClipActs.Phone p);
        void paste(String text);
        /** {id, label} of the buttons this number gets. */
        List<String[]> phoneChips(ClipActs.Phone p);
        void close();
        void changed();
    }

    private final Host host;
    private final Context c;
    private final float d;
    private final int[] col;
    private final LinearLayout root;
    private final List<Object[]> hit = new ArrayList<>();   // {View, String test name}
    private String mode, told = "";
    private int what;

    ActStrip(Host host) {
        this.host = host;
        c = host.ctx();
        d = c.getResources().getDisplayMetrics().density;
        col = host.colors();
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(col[0] | 0xFF000000);
        root.setPadding(dp(12), dp(6), dp(12), dp(8));
    }

    View view() { return root; }

    boolean shown() { return mode != null; }

    void onHide() { mode = null; root.removeAllViews(); hit.clear(); told = ""; }

    // ------------------------------------------------------------------ what it asks
    void link(ClipActs.Link l) {
        start("link", "يفتح هذا الموقع");
        TextView h = text(l.host, 20, true);
        h.setTextDirection(View.TEXT_DIRECTION_LTR);
        h.setGravity(Gravity.CENTER);
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.START);   // the end of a site's name is what tells whose it is
        root.addView(h, lp(-1, -2, 2));
        TextView u = text(l.url.length() > 600 ? l.url.substring(0, 600) + "…" : l.url, 13, false);
        u.setTextDirection(View.TEXT_DIRECTION_LTR);
        u.setGravity(Gravity.CENTER);
        u.setAlpha(0.75f);
        root.addView(box(u, 54), lp(-1, -2, 2));
        String warn = l.odd ? "انتبه: يحاول هذا العنوان أن يشبه موقعًا آخر" : l.url.startsWith("http://") ? "الاتصال بهذا الموقع غير مشفّر" : null;
        if (warn != null) {
            TextView w = text(warn, 13.5f, true);
            w.setTextColor(0xFFD93025);
            w.setGravity(Gravity.CENTER);
            root.addView(w, lp(-1, -2, 4));
        }
        told = l.host + " | " + l.url + (warn == null ? "" : " | " + warn);
        buttons("open", "فتح", () -> host.open(l));
    }

    void phones(List<ClipActs.Phone> l) {
        start("phones", "أي رقم تريد؟");
        LinearLayout rows = rows();
        int i = 0;
        for (ClipActs.Phone p : l) {
            LinearLayout r = row(rows, p.dial, null);
            for (String[] b : host.phoneChips(p)) {
                TextView t = chip(b[1], false);
                t.setOnClickListener(v -> host.phone(p, b[0]));
                r.addView(t, gap());
                hit(t, "row" + i + "_" + b[0]);
            }
            i++;
        }
        done();
    }

    void links(List<ClipActs.Link> l) {
        start("links", "أي رابط تريد؟");
        LinearLayout rows = rows();
        int i = 0;
        for (ClipActs.Link x : l) {
            LinearLayout r = row(rows, x.host, x.url);
            TextView t = chip("فتح", false);
            t.setOnClickListener(v -> host.askLink(x));
            r.addView(t, gap());
            hit(t, "row" + i++ + "_open");
        }
        done();
    }

    void countries(ClipActs.Phone p) {
        start("countries", "دولة الرقم \u2066" + p.dial + "\u2069");
        LinearLayout rows = rows();
        int i = 0;
        for (PhoneBook.Place x : p.places) {
            if (i >= 40) break;
            LinearLayout r = row(rows, x.name, "\u2066+" + x.full + "\u2069");
            TextView t = chip("ألصق", i == 0);
            t.setOnClickListener(v -> host.country(p, x));
            r.setOnClickListener(v -> host.country(p, x));
            r.addView(t, gap());
            hit(t, "country_" + x.region);
            i++;
        }
        done();
    }

    void whatsApps(ClipActs.Phone p, String[][] apps) {
        start("whatsapps", "بأي تطبيق تفتح محادثة \u2066+" + p.full + "\u2069؟");
        LinearLayout r = new LinearLayout(c);
        for (String[] a : apps) {
            TextView t = big(a[1], true);
            t.setOnClickListener(v -> host.whatsApp(a[0], p));
            LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(0, dp(42), 1);
            x.setMarginEnd(dp(8));
            r.addView(t, x);
            hit(t, a[0]);
        }
        root.addView(r, lp(-1, -2, 8));
        done();
    }

    void clean(String text) {
        what = ClipClean.DEFAULT;
        cleanNow(text);
    }

    private void cleanNow(String text) {
        ClipClean.Result r = ClipClean.clean(text, what);
        start("clean", ClipClean.told(r));
        TextView t = text(r.text.isEmpty() ? "لا يبقى شيء بعد التنظيف" : r.text.length() > 3000 ? r.text.substring(0, 3000) + "…" : r.text, 15.5f, false);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        ScrollView s = box(t, 88);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setColor(col[1]);
        s.setBackground(g);
        root.addView(s, lp(-1, -2, 4));
        LinearLayout opts = new LinearLayout(c);
        Object[][] o = {{ClipClean.SPACES, "المسافات", "spaces"}, {ClipClean.LINES, "الأسطر", "lines"}, {ClipClean.SIGNS, "الرموز", "signs"}, {ClipClean.EMOJI, "الوجوه", "emoji"}};
        for (Object[] x : o) {
            boolean on = (what & (Integer) x[0]) != 0;
            TextView b = chip((on ? "✓ " : "") + x[1], on);
            b.setSelected(on);
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> { what ^= (Integer) x[0]; cleanNow(text); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(34), 1);
            p.setMarginEnd(dp(5));
            opts.addView(b, p);
            hit(b, "clean_" + x[2]);
        }
        root.addView(opts, lp(-1, -2, 8));
        told = r.text;
        if (r.text.isEmpty()) buttons(null, null, null);
        else buttons("paste", "ألصق النص المنظّف", () -> host.paste(r.text));
    }

    // ------------------------------------------------------------------ building
    private void start(String m, String title) {
        mode = m;
        root.removeAllViews();
        hit.clear();
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text(title, 14, true);
        t.setMaxLines(2);
        told = title;
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = text("✕", 16, true);
        x.setGravity(Gravity.CENTER);
        x.setContentDescription("إغلاق");
        x.setOnClickListener(v -> host.close());
        top.addView(x, new LinearLayout.LayoutParams(dp(44), dp(34)));
        hit(x, "close");
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
    }

    private void buttons(String id, String label, Runnable r) {
        LinearLayout l = new LinearLayout(c);
        if (id != null) {
            TextView ok = big(label, true);
            ok.setOnClickListener(v -> r.run());
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, dp(42), 2);
            a.setMarginEnd(dp(8));
            l.addView(ok, a);
            hit(ok, id);
        }
        TextView no = big("إلغاء", false);
        no.setOnClickListener(v -> host.close());
        l.addView(no, new LinearLayout.LayoutParams(0, dp(42), 1));
        hit(no, "cancel");
        root.addView(l, lp(-1, -2, 8));
        done();
    }

    private void done() {
        ly.emad.midad.core.Style.phoneTree(root);
        host.changed();
    }

    /** Rows that scroll past the third. */
    private LinearLayout rows() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        ScrollView s = new ScrollView(c) {
            @Override protected void onMeasure(int ws, int hs) { super.onMeasure(ws, MeasureSpec.makeMeasureSpec(dp(162), MeasureSpec.AT_MOST)); }
        };
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.setOnScrollChangeListener((v, a, b, x, y) -> host.changed());
        s.addView(l);
        root.addView(s, lp(-1, -2, 2));
        return l;
    }

    private LinearLayout row(LinearLayout rows, String big, String small) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = text(big, 16, true);
        a.setSingleLine(true);
        a.setEllipsize(TextUtils.TruncateAt.END);
        a.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        tx.addView(a);
        if (small != null) {
            TextView b = text(small, 12.5f, false);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setAlpha(0.75f);
            tx.addView(b);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        r.setMinimumHeight(dp(small == null ? 48 : 52));
        rows.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private ScrollView box(View v, final int most) {
        ScrollView s = new ScrollView(c) {
            @Override protected void onMeasure(int ws, int hs) { super.onMeasure(ws, MeasureSpec.makeMeasureSpec(dp(most), MeasureSpec.AT_MOST)); }
        };
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(v, new ScrollView.LayoutParams(-1, -2));
        return s;
    }

    private TextView text(String s, float sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(col[2]);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView chip(String s, boolean on) {
        TextView t = text(s, 13.5f, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(36));
        t.setPadding(dp(11), 0, dp(11), 0);
        t.setTextColor(on ? 0xFFFFFFFF : col[3]);
        paint(t, on);
        return t;
    }

    private TextView big(String s, boolean on) {
        TextView t = text(s, 15.5f, true);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(on ? 0xFFFFFFFF : col[2]);
        paint(t, on);
        return t;
    }

    private void paint(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(on ? col[3] : col[1]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(36));
        p.setMarginStart(dp(6));
        return p;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    private void hit(View v, String name) { hit.add(new Object[]{v, name}); }

    /** state.tsv: «acts <mode>», «acts_told <text>», «acts_btn <name> <cx> <cy>». */
    void stateLines(StringBuilder sb) {
        sb.append("acts ").append(mode).append("\nacts_told ").append(KeyboardView.clean(told.length() > 300 ? told.substring(0, 300) : told)).append('\n');
        android.graphics.Rect r = new android.graphics.Rect();
        for (Object[] x : hit) {
            View v = (View) x[0];
            if (!v.isShown() || v.getWidth() <= 0 || !v.getGlobalVisibleRect(r) || r.height() < v.getHeight() * 0.6f) continue;
            int[] l = new int[2];
            v.getLocationOnScreen(l);
            sb.append("acts_btn ").append(x[1]).append(' ').append(l[0] + v.getWidth() / 2).append(' ').append(l[1] + v.getHeight() / 2).append('\n');
        }
    }

    private int dp(float v) { return Math.round(v * d); }
}
