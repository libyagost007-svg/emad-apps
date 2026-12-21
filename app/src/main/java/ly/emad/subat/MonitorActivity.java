package ly.emad.subat;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** ترتيب الاستهلاك: الشاشة مطفأة / الشاشة مفتوحة / مين يصحّي الجوال — مع التجميد من نفس الشاشة. */
public class MonitorActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int tab;
    private Map<Integer, Engine.App> byUid = new HashMap<>();
    private WakeParser wake;
    private String wakeErr;
    private boolean wakeLoading, busy;

    private LinearLayout tabs, body;
    private TextView[] tabBtn = new TextView[3];

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(28));
        sv.addView(root);
        setContentView(sv);

        root.addView(Ui.text(this, "مراقبة الاستهلاك", 28, Ui.bold, Ui.GOLD1));
        root.addView(Ui.text(this, "مرتّب من الأعلى استهلاكًا · منذ " + sinceText(), 12.5f, Ui.med, Ui.MUTED), lp(-1, -2, 6));

        tabs = new LinearLayout(this);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        String[] names = {"الشاشة مطفأة", "الشاشة مفتوحة", "يصحّي الجوال"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.text(this, names[i], 13.5f, Ui.bold, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { tab = k; Ui.buzz(this, false); render(); if (k == 2) loadWake(false); });
            tabBtn[i] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, dp(42), 1));
        }
        root.addView(tabs, lp(-1, -2, 18));

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, lp(-1, -2, 14));

        MonitorService.kick(this, MonitorService.ACT_START);
        render();
        load();
    }

    @Override protected void onDestroy() { bg.shutdownNow(); super.onDestroy(); }

    private int dp(float v) { return Ui.dpi(this, v); }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    private String sinceText() {
        long s = Tracker.since(this);
        if (s == 0) return "بدء المراقبة";
        long h = (System.currentTimeMillis() - s) / 3_600_000;
        return h < 1 ? "أقل من ساعة" : h < 48 ? h + " ساعة" : (h / 24) + " يوم";
    }

    private void load() {
        bg.execute(() -> {
            Map<Integer, Engine.App> m = new HashMap<>();
            try { for (Engine.App a : Engine.apps(this)) m.put(a.uid, a); } catch (Throwable ignored) { }
            ui.post(() -> { byUid = m; render(); });
        });
    }

    private void loadWake(boolean force) {
        if (wakeLoading || (wake != null && !force)) return;
        wakeLoading = true;
        wakeErr = null;
        render();
        bg.execute(() -> {
            WakeParser w = null;
            String err = null;
            try {
                if (!Shell.ensure(this)) err = "المحرك غير متصل — تأكد من الواي فاي";
                else w = Engine.wake(this);
                if (w != null && w.wakeups.isEmpty() && w.lockMs.isEmpty())
                    err = "لم تُقرأ بيانات (" + w.lines + " سطر). أرسل لقطة شاشة لهذه الرسالة لـClaude";
            } catch (Throwable t) { err = "تعذرت القراءة: " + t.getMessage(); }
            final WakeParser fw = w;
            final String fe = err;
            ui.post(() -> { wake = fw; wakeErr = fe; wakeLoading = false; render(); });
        });
    }

    // ───────────── العرض ─────────────
    private void render() {
        for (int i = 0; i < 3; i++) {
            boolean on = i == tab;
            tabBtn[i].setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
            tabBtn[i].setTextColor(on ? Ui.INK : Ui.MUTED);
        }
        body.removeAllViews();
        if (tab == 2) renderWake();
        else renderUsage(tab == 0);
        renderStatus();
    }

    private void renderUsage(boolean off) {
        Map<Integer, Double> acc = off ? Tracker.offAcc(this) : Tracker.onAcc(this);
        long ms = off ? Tracker.offMs(this) : Tracker.onMs(this);
        double total = Ledger.sum(acc);

        LinearLayout stats = new LinearLayout(this);
        stat(stats, off ? "استهلاك والشاشة مطفأة" : "استهلاك والشاشة مفتوحة",
                acc.isEmpty() ? "—" : String.format(Locale.US, "%,.0f mAh", total), 0);
        stat(stats, "المدة المرصودة", duration(ms), 12);
        body.addView(stats);

        if (acc.isEmpty()) {
            empty(off ? "تظهر الأرقام بعد أول إطفاء للشاشة (دقيقتين على الأقل) ثم فتحها."
                      : "تظهر الأرقام بعد أول فترة استخدام تنتهي بإطفاء الشاشة.");
            return;
        }

        List<Integer> order = Ledger.top(acc, 40);
        Set<String> nv = Engine.never(this);
        if (off) {
            // تنبيه أعلى مستنزف + زر تجميد أعلى ثلاثة
            final List<String> top3 = new ArrayList<>();
            Engine.App worst = null;
            for (Integer uid : order) {
                Engine.App a = byUid.get(uid);
                if (a == null || a.frozen || nv.contains(a.pkg)) continue;
                if (worst == null) worst = a;
                if (top3.size() < 3) top3.add(a.pkg);
            }
            if (worst != null) {
                double ph = Ledger.perHour(acc.get(worst.uid), ms);
                TextView w = Ui.text(this, String.format(Locale.US, "%s يستهلك %.1f mAh/ساعة والشاشة مطفأة — يُنصح بتجميده", worst.label, ph),
                        13, Ui.med, 0xFFFFB3BC);
                w.setPadding(dp(12), dp(10), dp(12), dp(10));
                w.setBackground(Ui.round(this, 0x33FF5A6E, Ui.RED, 0.8f, 12));
                body.addView(w, lp(-1, -2, 12));
            }
            if (!top3.isEmpty()) {
                TextView b = Ui.text(this, "جمّد أعلى " + top3.size() + " مستنزفين", 15.5f, Ui.bold, Ui.INK);
                b.setGravity(Gravity.CENTER);
                b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.TL_BR));
                b.setOnClickListener(v -> freeze(top3));
                body.addView(b, lp(-1, dp(50), 12));
            }
        }

        double max = acc.get(order.get(0));
        int rank = 0;
        for (Integer uid : order) {
            double mah = acc.get(uid);
            if (mah < 0.5) continue;
            rank++;
            Engine.App a = byUid.get(uid);
            String sub = String.format(Locale.US, "%.1f mAh · %.1f/ساعة · %.0f%%", mah, Ledger.perHour(mah, ms), total > 0 ? mah * 100 / total : 0);
            body.addView(row(rank, a, uid, sub, (float) (mah / max), nv));
        }
    }

    private void renderWake() {
        if (wakeLoading) { empty("جارِ قراءة من يصحّي الجوال… (قد تأخذ حتى نصف دقيقة)"); return; }
        if (wakeErr != null) { empty(wakeErr); retry(); return; }
        if (wake == null) { empty("اضغط للقراءة"); retry(); return; }
        Map<Integer, Double> score = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : wake.wakeups.entrySet()) score.put(e.getKey(), (double) e.getValue());
        for (Map.Entry<Integer, Long> e : wake.lockMs.entrySet()) {
            Double o = score.get(e.getKey());
            // دقيقة صحيان = منبّه واحد تقريبًا في الترتيب
            score.put(e.getKey(), (o == null ? 0 : o) + e.getValue() / 60_000.0);
        }
        TextView hint = Ui.text(this, "منذ آخر شحن كامل: عدد مرات إيقاظ الجوال من النوم، ومدة إبقائه صاحيًا.", 12.5f, Ui.reg, Ui.MUTED);
        body.addView(hint, lp(-1, -2, 4));
        List<Integer> order = Ledger.top(score, 30);
        if (order.isEmpty()) { empty("لا توجد بيانات."); return; }
        double max = score.get(order.get(0));
        Set<String> nv = Engine.never(this);
        int rank = 0;
        for (Integer uid : order) {
            rank++;
            Integer n = wake.wakeups.get(uid);
            Long lm = wake.lockMs.get(uid);
            String sub = (n == null ? 0 : n) + " مرة إيقاظ · صاحٍ " + duration(lm == null ? 0 : lm);
            body.addView(row(rank, byUid.get(uid), uid, sub, (float) (score.get(uid) / max), nv));
        }
        retry();
    }

    private void retry() {
        TextView r = Ui.text(this, "تحديث القراءة", 14, Ui.med, Ui.GOLD1);
        r.setGravity(Gravity.CENTER);
        r.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 14));
        r.setOnClickListener(v -> loadWake(true));
        body.addView(r, lp(-1, dp(44), 14));
    }

    private void renderStatus() {
        long ok = Tracker.lastOk(this);
        String last = ok == 0 ? "لا توجد قراءة بعد" : "آخر قراءة ناجحة منذ " + duration(System.currentTimeMillis() - ok);
        String s = "حالة المراقبة: " + last + " · لقطات: " + Tracker.snaps(this) + " · فترات غير مرصودة: " + Tracker.gaps(this);
        String e = Tracker.lastErr(this);
        if (!e.isEmpty()) s += "\nآخر خطأ: " + e;
        TextView t = Ui.text(this, s, 11.5f, Ui.reg, Ui.MUTED);
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        t.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 12));
        body.addView(t, lp(-1, -2, 20));
        TextView reset = Ui.text(this, "تصفير الإحصائيات", 13, Ui.med, Ui.RED);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, dp(12), 0, dp(4));
        reset.setOnClickListener(v -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("تصفير أرقام الشاشة المطفأة والمفتوحة والبدء من الآن؟")
                .setPositiveButton("تصفير", (d, w) -> { Tracker.reset(this); render(); })
                .setNegativeButton("إلغاء", null).show());
        body.addView(reset);
    }

    // ───────────── عناصر ─────────────
    private void stat(LinearLayout parent, String label, String value, int start) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 20, GradientDrawable.Orientation.TL_BR));
        c.addView(Ui.text(this, label, 12, Ui.med, Ui.MUTED));
        c.addView(Ui.text(this, value, 22, Ui.bold, Ui.TEXT), lp(-2, -2, 6));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMarginStart(dp(start));
        parent.addView(c, p);
    }

    private void empty(String s) {
        TextView t = Ui.text(this, s, 14, Ui.reg, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(28), dp(16), dp(20));
        body.addView(t, lp(-1, -2, 8));
    }

    private View row(int rank, Engine.App a, int uid, String sub, float frac, Set<String> nv) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        TextView n = Ui.text(this, String.valueOf(rank), 13, Ui.bold, Ui.LABEL);
        r.addView(n, new LinearLayout.LayoutParams(dp(24), -2));
        ImageView ic = new ImageView(this);
        if (a != null && a.icon != null) ic.setImageDrawable(a.icon); else ic.setImageResource(R.drawable.ic_app);
        if (a != null && a.frozen) ic.setAlpha(0.4f);
        r.addView(ic, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(this, a != null ? a.label : MonitorService.uidName(uid), 15, Ui.bold, Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(name);
        mid.addView(Ui.text(this, sub, 11.5f, Ui.med, Ui.MUTED), lp(-2, -2, 4));
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(this, Ui.LINE, 0, 0, 3));
        View bar = new View(this);
        bar.setBackground(Ui.grad(this, tab == 0 ? 0xFF7F77DD : Ui.GOLD2, tab == 0 ? 0xFFAFA9EC : Ui.GOLD1, 3, GradientDrawable.Orientation.RIGHT_LEFT));
        track.addView(bar, new FrameLayout.LayoutParams(0, -1));
        track.post(() -> {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
            p.width = Math.round(track.getWidth() * Math.max(0.02f, frac));
            bar.setLayoutParams(p);
        });
        mid.addView(track, lp(-1, dp(5), 6));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1);
        mp.setMarginStart(dp(12));
        mp.setMarginEnd(dp(12));
        r.addView(mid, mp);

        TextView act;
        if (a == null) act = Ui.text(this, "", 12, Ui.med, Ui.OFF);
        else if (nv.contains(a.pkg)) act = Ui.text(this, "مستثنى", 12, Ui.bold, Ui.GREEN);
        else if (a.frozen) act = Ui.text(this, "مجمّد", 12, Ui.bold, 0xFF85B7EB);
        else {
            act = Ui.text(this, "تجميد", 12.5f, Ui.bold, Ui.INK);
            act.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.TL_BR));
            final String pkg = a.pkg;
            act.setOnClickListener(v -> freeze(Collections.singletonList(pkg)));
        }
        act.setGravity(Gravity.CENTER);
        act.setPadding(dp(10), dp(7), dp(10), dp(7));
        r.addView(act, new LinearLayout.LayoutParams(dp(68), -2));

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(r);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(-1, 1));
        return wrap;
    }

    private void freeze(List<String> pkgs) {
        if (busy) return;
        busy = true;
        Ui.buzz(this, true);
        Toast.makeText(this, "جارِ التجميد…", Toast.LENGTH_SHORT).show();
        bg.execute(() -> {
            String msg;
            try {
                if (!Shell.ensure(this)) msg = "المحرك غير متصل — تأكد من الواي فاي";
                else msg = (Engine.freezeMode(this) ? "تم تجميد " : "تم تنويم ") + Engine.apply(this, pkgs, true) + " تطبيق";
            } catch (Throwable t) { msg = "تعذر التنفيذ: " + t.getMessage(); }
            final String m = msg;
            ui.post(() -> { busy = false; Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); load(); });
        });
    }

    static String duration(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "أقل من دقيقة";
        if (m < 60) return m + " د";
        return (m / 60) + " س " + (m % 60) + " د";
    }
}
