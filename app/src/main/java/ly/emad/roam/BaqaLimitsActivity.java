package ly.emad.roam;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/** «الحدود والتنبيه»: حال الخط فوق، والضبط تحت الإبهام. كل خط حده بروحه. */
public class BaqaLimitsActivity extends Activity {
    private LinearLayout col;
    int sub = -1;
    BaqaLogic.Limit lim;
    private List<Lines.Line> lines = new ArrayList<>();
    static volatile BaqaLimitsActivity shown;
    private boolean saved;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        MainActivity.FitFrame fit = new MainActivity.FitFrame(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(24), dp(16), dp(16));
        fit.addView(col, new FrameLayout.LayoutParams(-1, -2));
        root.addView(fit, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        lines = Lines.load(this);
        sub = getIntent().getIntExtra("sub", -1);
        if (sub < 0) sub = BaqaStats.dataSub();
        if (sub < 0 && !lines.isEmpty()) sub = lines.get(0).id;
        lim = BaqaStore.limit(this, sub);
    }

    @Override protected void onResume() { super.onResume(); shown = this; render(); }

    @Override protected void onDestroy() { if (shown == this) shown = null; super.onDestroy(); }

    String nameOf(int s) {
        for (Lines.Line l : lines) if (l.id == s) return l.name;
        return BaqaStore.name(this, s);
    }

    void render() {
        col.removeAllViews();
        Context c = this;
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD2);
        back.setPadding(dp(6), 0, dp(12), dp(4));
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(new MainActivity.GoldTitle(this, "الحدود والتنبيه"), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(head);
        TextView sub2 = Ui.text(this, "لكل خط حدّه، والتنبيه يصلك تلقائيًا", 13, Ui.reg, Ui.MUTED);
        sub2.setPadding(dp(6), dp(4), dp(6), dp(10));
        col.addView(sub2);

        // ===== فوق: حال الخط =====
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        BaqaStats.Source src = BaqaStats.source(this);
        List<BaqaLogic.Mark> marks = BaqaStore.marks(this);
        boolean access = BaqaStats.hasAccess(this);
        long ds = BaqaLogic.dayStart(now, tz), ms = BaqaLogic.monthStart(now, lim.startDay, tz);
        Map<Integer, Long> d = access ? BaqaStats.perSub(src, marks, ds, now) : new java.util.HashMap<>();
        Map<Integer, Long> m = access ? BaqaStats.perSub(src, marks, ms, now) : new java.util.HashMap<>();
        long ud = d.containsKey(sub) ? d.get(sub) : 0, um = m.containsKey(sub) ? m.get(sub) : 0;
        long ld = lim.day > 0 ? lim.day + BaqaStore.extra(this, sub, ds) : 0;
        LinearLayout k = BaqaUi.card(this);
        k.setTag("lim.state");
        LinearLayout r = BaqaUi.hrow(this);
        LinearLayout nm = new LinearLayout(this);
        nm.setOrientation(LinearLayout.VERTICAL);
        nm.addView(BaqaUi.ltr(Ui.text(this, nameOf(sub), 17, Ui.bold, Ui.TEXT)));
        nm.addView(Ui.text(this, sub == BaqaStats.dataSub() ? "يحمل البيانات الآن" : "لا يحمل البيانات الآن", 11.5f, Ui.reg, Ui.MUTED));
        r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
        boolean warn = BaqaLogic.near(ud, ld, lim.pct);
        TextView dt = Ui.text(this, "اليوم " + BaqaLogic.fmt(ud) + (ld > 0 ? " / " + BaqaLogic.fmt(ld) : ""), 12.5f, Ui.bold, warn ? BaqaUi.AMBER : Ui.GOLD1);
        dt.setTag("lim.today");
        r.addView(dt);
        k.addView(r);
        if (ld > 0) k.addView(bar(ud / (float) ld, warn), barLp(8));
        TextView mt = Ui.text(this, "الشهر " + BaqaLogic.fmt(um) + (lim.month > 0 ? " / " + BaqaLogic.fmt(lim.month) : ""), 12.5f, Ui.bold, Ui.GOLD1);
        mt.setPadding(0, dp(8), 0, 0);
        mt.setTag("lim.month");
        k.addView(mt);
        if (lim.month > 0) k.addView(bar(um / (float) lim.month, BaqaLogic.near(um, lim.month, lim.pct)), barLp(5));
        col.addView(k);

        Double left = ly.emad.roam.rased.Bridge.dataLeftMb(this, sub);
        if (left != null) {
            LinearLayout rk = BaqaUi.card(this);
            rk.setTag("lim.rased");
            rk.addView(Ui.text(this, "المتبقي حسب الشركة: " + BaqaLogic.fmt((long) (left * BaqaLogic.MB)), 13.5f, Ui.bold, Ui.TEXT));
            rk.addView(Ui.text(this, "من «رصيد» · " + ly.emad.roam.rased.Bridge.when(this, sub), 11, Ui.reg, Ui.MUTED));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            rl.topMargin = dp(8);
            col.addView(rk, rl);
        }

        // ===== تحت: الضبط =====
        col.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        col.addView(BaqaUi.label(this, "الخط الذي تضبطه"));
        List<View> chips = new ArrayList<>();
        for (Lines.Line l : lines) {
            if (l.id < 0) continue;
            final int s = l.id;
            TextView ch = BaqaUi.chip(this, l.name, s == sub, v -> { sub = s; lim = BaqaStore.limit(c, s); saved = false; render(); });
            ch.setTag("lim.line." + l.name);
            chips.add(ch);
        }
        col.addView(BaqaUi.chipGrid(this, chips, 3, 30));
        col.addView(stepper("حد اليوم", BaqaLogic.limitText(lim.day), "day",
                dir -> lim.day = BaqaLogic.step(BaqaLogic.DAY_STEPS, lim.day, dir)), lp(48, 10));
        col.addView(stepper("حد الشهر", BaqaLogic.limitText(lim.month), "month",
                dir -> lim.month = BaqaLogic.step(BaqaLogic.MONTH_STEPS, lim.month, dir)), lp(48, 7));
        col.addView(stepper("يبدأ الشهر يوم", String.valueOf(lim.startDay), "start",
                dir -> lim.startDay = BaqaLogic.clampDay(lim.startDay + dir)), lp(48, 7));
        col.addView(stepper("نبّهني عند", lim.pct + "%", "pct",
                dir -> lim.pct = Math.max(50, Math.min(95, lim.pct + 5 * dir))), lp(48, 7));
        col.addView(toggle(), lp(48, 7));
        if (lim.roamOn) col.addView(stepper("حد التجوال في الشهر", BaqaLogic.limitText(lim.roam), "roam",
                dir -> lim.roam = BaqaLogic.step(BaqaLogic.MONTH_STEPS, lim.roam, dir)), lp(48, 7));
        TextView save = BaqaUi.button(this, saved ? "✓ تم الحفظ" : "احفظ الحدود", true, v -> save());
        save.setTag("lim.save");
        save.setTextSize(16);
        col.addView(save, lp(54, 12));
    }

    void save() {
        BaqaStore.setLimit(this, sub, lim);
        BaqaStore.setName(this, sub, nameOf(sub));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 5);
        BaqaCheck.kick(this);
        saved = true;
        Ui.buzz(this, true);
        render();
    }

    private View bar(float f, boolean warn) { return new BaqaUi.Bar(this, f, warn ? BaqaUi.AMBER : Ui.GOLD1); }

    private LinearLayout.LayoutParams barLp(int h) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(h));
        l.topMargin = dp(8);
        return l;
    }

    private LinearLayout.LayoutParams lp(int h, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(h));
        l.topMargin = dp(top);
        return l;
    }

    interface Step { void go(int dir); }

    private View stepper(String label, String value, String tag, Step st) {
        LinearLayout r = BaqaUi.hrow(this);
        r.setPadding(dp(14), 0, dp(10), 0);
        r.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 16));
        r.addView(Ui.text(this, label, 13.5f, Ui.med, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        TextView minus = round("−");
        minus.setTag("lim." + tag + ".minus");
        minus.setOnClickListener(v -> { Ui.buzz(this, false); st.go(-1); saved = false; render(); });
        TextView val = BaqaUi.ltr(Ui.text(this, value, 14.5f, Ui.bold, Ui.GOLD1));
        val.setGravity(Gravity.CENTER);
        val.setTag("lim." + tag + ".value");
        TextView plus = round("+");
        plus.setTag("lim." + tag + ".plus");
        plus.setOnClickListener(v -> { Ui.buzz(this, false); st.go(1); saved = false; render(); });
        // في RTL: + على اليمين (أقرب لنص الخانة) و − على اليسار
        r.addView(plus, new LinearLayout.LayoutParams(dp(32), dp(32)));
        r.addView(val, new LinearLayout.LayoutParams(dp(80), -2));
        r.addView(minus, new LinearLayout.LayoutParams(dp(32), dp(32)));
        return r;
    }

    private TextView round(String s) {
        TextView t = Ui.text(this, s, 18, Ui.bold, Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, 0x2EC79A3E, 0x00000000, 0, 16));
        MainActivity.press(t);
        return t;
    }

    private View toggle() {
        LinearLayout r = BaqaUi.hrow(this);
        r.setPadding(dp(14), 0, dp(10), 0);
        r.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 16));
        r.addView(Ui.text(this, "حد منفصل للتجوال خارج ليبيا", 13.5f, Ui.med, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        TextView sw = Ui.text(this, lim.roamOn ? "مُفعّل" : "متوقف", 12.5f, Ui.bold, lim.roamOn ? Ui.INK : Ui.MUTED);
        sw.setGravity(Gravity.CENTER);
        sw.setBackground(lim.roamOn ? Ui.round(this, Ui.GOLD2, Ui.GOLD2, 1, 14) : Ui.round(this, 0xFF2A3344, 0x00000000, 0, 14));
        sw.setTag("lim.roam.toggle");
        r.addView(sw, new LinearLayout.LayoutParams(dp(64), dp(28)));
        r.setOnClickListener(v -> { Ui.buzz(this, false); lim.roamOn = !lim.roamOn; if (lim.roamOn && lim.roam == 0) lim.roam = 2 * BaqaLogic.GB; saved = false; render(); });
        sw.setOnClickListener(v -> r.performClick());
        return r;
    }
}
