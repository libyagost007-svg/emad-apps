package ly.emad.roam;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/** «كل التطبيقات»: الأرقام فوق، القائمة في النص، والاختيارات تحت الإبهام. */
public class BaqaAppsActivity extends Activity {
    private LinearLayout top, list, controls;
    int period, type = BaqaStats.MOBILE, sub = -1;
    private int gen;
    static volatile List<BaqaStats.AppRow> lastRows;   // للاختبار
    static volatile BaqaAppsActivity shown;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        period = getIntent().getIntExtra("period", 2);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(24), dp(16), dp(16));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD2);
        back.setPadding(dp(6), 0, dp(12), dp(4));
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(new MainActivity.GoldTitle(this, "كل التطبيقات"), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(head);
        top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        col.addView(top);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1);
        sl.topMargin = dp(8);
        col.addView(sv, sl);
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        col.addView(controls);
    }

    @Override protected void onResume() { super.onResume(); shown = this; reload(); }

    @Override protected void onDestroy() { if (shown == this) shown = null; super.onDestroy(); }

    void reload() {
        final int g = ++gen;
        final Context app = getApplicationContext();
        final int p = period, t = type, s = sub;
        final List<Lines.Line> lines = Lines.load(this);
        new Thread(() -> {
            long now = System.currentTimeMillis();
            TimeZone tz = TimeZone.getDefault();
            int dsub = BaqaStats.dataSub();
            long from = BaqaUi.periodStart(p, now, BaqaStore.limit(app, dsub).startDay, tz);
            BaqaStats.Source src = BaqaStats.source(app);
            List<BaqaLogic.Mark> marks = BaqaStore.marks(app);
            long mob = Math.max(0, src.device(BaqaStats.MOBILE, from, now));
            long wifi = Math.max(0, src.device(BaqaStats.WIFI, from, now));
            Map<Integer, BaqaStats.Use> m = BaqaStats.apps(src, marks, t, s, from, now);
            long roam = 0;
            for (BaqaStats.Use u : BaqaStats.apps(src, marks, BaqaStats.MOBILE, s, from, now).values()) roam += u.roam;
            long dev = s >= 0 && t == BaqaStats.MOBILE ? sumOf(m) : t == BaqaStats.MOBILE ? mob : wifi;
            List<BaqaStats.AppRow> rows = BaqaStats.rows(app, m, dev);
            Map<Integer, Long> per = BaqaStats.perSub(src, marks, from, now);
            long mobShown = s >= 0 ? (per.containsKey(s) ? per.get(s) : 0) : mob;
            final long fr = roam, fw = wifi, fm = mobShown, ff = from;
            runOnUiThread(() -> { if (g == gen && !isFinishing()) render(rows, fm, fr, fw, ff, per, lines); });
        }, "baqa-apps").start();
    }

    private static long sumOf(Map<Integer, BaqaStats.Use> m) { long s = 0; for (BaqaStats.Use u : m.values()) s += u.bytes; return s; }

    private void render(List<BaqaStats.AppRow> rows, long mob, long roam, long wifi, long from, Map<Integer, Long> per, List<Lines.Line> lines) {
        lastRows = rows;
        top.removeAllViews();
        String lineWord = sub < 0 ? "كل الخطوط" : BaqaStore.name(this, sub);
        TextView sub2 = Ui.text(this, BaqaUi.PERIODS[period] + " · " + lineWord, 13, Ui.reg, Ui.MUTED);
        sub2.setPadding(dp(6), dp(4), dp(6), dp(10));
        top.addView(sub2);
        LinearLayout k = BaqaUi.card(this);
        k.setOrientation(LinearLayout.HORIZONTAL);
        k.setTag("apps.summary");
        String[][] cols = {{"بيانات", BaqaLogic.fmt(mob)}, {"منها تجوال", BaqaLogic.fmt(roam)}, {"واي فاي", BaqaLogic.fmt(wifi)}};
        for (int i = 0; i < 3; i++) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.addView(Ui.text(this, cols[i][0], 11.5f, Ui.bold, Ui.LABEL));
            TextView v = Ui.text(this, cols[i][1], 17, Ui.bold, i < 2 ? Ui.GOLD1 : Ui.TEXT);
            v.setPadding(0, dp(6), 0, 0);
            v.setTag("apps.sum." + i);
            c.addView(v);
            k.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        top.addView(k);

        list.removeAllViews();
        long max = rows.isEmpty() ? 1 : Math.max(1, rows.get(0).bytes);
        for (BaqaStats.AppRow a : rows) {
            if (a.bytes <= 0) continue;
            LinearLayout r = BaqaUi.hrow(this);
            r.setPadding(dp(4), dp(8), dp(4), dp(8));
            r.setTag("apps.row." + a.name);
            r.addView(BaqaUi.appIcon(this, a, 30));
            LinearLayout nm = new LinearLayout(this);
            nm.setOrientation(LinearLayout.VERTICAL);
            nm.setPadding(dp(10), 0, dp(8), 0);
            TextView n = Txt.name(Ui.text(this, a.name, 13.5f, Ui.bold, Ui.TEXT));
            n.setSingleLine(true);
            nm.addView(n);
            String note = a.kind == 1 ? "خدمات أندرويد وسامسونج" : a.kind == 2 ? "ما شاركته مع أجهزة أخرى" : a.kind == 4 ? "واتساب الثاني والمجلد الآمن · المجموع فقط" : "";
            if (a.roam > 0 && type == BaqaStats.MOBILE) note = (note.isEmpty() ? "" : note + " · ") + "منها " + BaqaLogic.fmt(a.roam) + " تجوال";
            if (!note.isEmpty()) nm.addView(Ui.text(this, note, 10.5f, Ui.reg, Ui.MUTED));
            r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout val = new LinearLayout(this);
            val.setOrientation(LinearLayout.VERTICAL);
            val.setGravity(Gravity.END);
            val.addView(Ui.text(this, BaqaLogic.fmt(a.bytes), 13, Ui.bold, Ui.TEXT));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(70), dp(5));
            bl.topMargin = dp(4);
            val.addView(new BaqaUi.Bar(this, a.bytes / (float) max, Ui.GOLD1), bl);
            r.addView(val);
            list.addView(r);
            View line = new View(this);
            line.setBackgroundColor(0x662B3550);
            list.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }
        if (list.getChildCount() == 0) {
            TextView e = Ui.text(this, "لا يوجد استهلاك في هذه الفترة.", 14, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(30), 0, dp(30));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }

        controls.removeAllViews();
        LinearLayout r1 = BaqaUi.hrow(this);
        r1.addView(BaqaUi.segment(this, new String[]{"بيانات", "واي فاي"}, type == BaqaStats.MOBILE ? 0 : 1,
                i -> { type = i == 0 ? BaqaStats.MOBILE : BaqaStats.WIFI; if (type == BaqaStats.WIFI) sub = -1; reload(); }), new LinearLayout.LayoutParams(0, -1, 1));
        controls.addView(r1, lp(40, 10));
        // الخطوط اللي صرفت في الفترة
        List<View> chips = new ArrayList<>();
        chips.add(BaqaUi.chip(this, "كل الخطوط", sub < 0, v -> { sub = -1; reload(); }));
        for (Map.Entry<Integer, Long> e : per.entrySet()) {
            if (e.getValue() <= 0 || chips.size() >= 6) continue;
            final int s = e.getKey();
            String nm = BaqaStore.name(this, s);
            for (Lines.Line l : lines) if (l.id == s) nm = l.name;
            TextView ch = BaqaUi.chip(this, nm, sub == s, v -> { sub = s; type = BaqaStats.MOBILE; reload(); });
            ch.setTag("apps.line." + nm);
            chips.add(ch);
        }
        controls.addView(BaqaUi.chipGrid(this, chips, 3, 30), lp(-2, 8));
        controls.addView(BaqaUi.segment(this, BaqaUi.PERIODS, period, i -> { period = i; reload(); }), lp(40, 8));
    }

    private LinearLayout.LayoutParams lp(int h, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, h < 0 ? -2 : dp(h));
        l.topMargin = dp(top);
        return l;
    }
}
