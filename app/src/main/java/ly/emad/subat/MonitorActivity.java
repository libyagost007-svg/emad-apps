package ly.emad.subat;

import ly.emad.roam.R;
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

/**
 * مراقبة النشاط آخر 24 ساعة من سجل الاستخدام في أندرويد (بلا ADB):
 * الشاشة مطفأة (وقت العمل في الخلفية) / الشاشة مفتوحة / يشتغل في الخلفية (عدد المرات) — مع التنويم من نفس الشاشة.
 * ملاحظة: هذا وقت نشاط وليس mAh؛ قراءة mAh لكل تطبيق تحتاج صلاحية نظام ما تنعطاش بدون ADB.
 */
public class MonitorActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int tab;
    private Map<String, Engine.App> byPkg = new HashMap<>();
    private Meter.Result res;
    private boolean loading, busy;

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

        root.addView(Ui.text(this, "مراقبة النشاط", 28, Ui.bold, Ui.GOLD1));
        root.addView(Ui.text(this, "آخر 24 ساعة · مرتّب من الأكثر شغلًا في الخلفية", 12.5f, Ui.med, Ui.MUTED), lp(-1, -2, 6));

        tabs = new LinearLayout(this);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        String[] names = {"الشاشة مطفأة", "الشاشة مفتوحة", "ينشط في الخلفية"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.text(this, names[i], 13.5f, Ui.bold, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { tab = k; Ui.buzz(this, false); render(); });
            tabBtn[i] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, dp(42), 1));
        }
        root.addView(tabs, lp(-1, -2, 18));

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, lp(-1, -2, 14));

        MonitorService.kick(this, MonitorService.ACT_START);
        render();
    }

    @Override protected void onResume() { super.onResume(); load(); }

    @Override protected void onDestroy() { bg.shutdownNow(); super.onDestroy(); }

    private int dp(float v) { return Ui.dpi(this, v); }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    private void load() {
        if (loading) return;
        loading = true;
        render();
        bg.execute(() -> {
            Map<String, Engine.App> m = Engine.byPkg(this);
            long now = System.currentTimeMillis();
            Meter.Result r = Engine.usage(this, now - Engine.DAY, now);
            ui.post(() -> { byPkg = m; res = r; loading = false; render(); });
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
        if (!Engine.usageAccess(this)) { needAccess(); return; }
        if (res == null) { empty(loading ? "جارِ القراءة…" : "لا توجد قراءة بعد"); return; }

        long total = 0;
        Map<String, Double> score = new HashMap<>();
        for (Map.Entry<String, Meter.Stat> e : res.apps.entrySet()) {
            Meter.Stat s = e.getValue();
            double v = tab == 0 ? s.bgOffMs : tab == 1 ? s.fgMs + s.bgOnMs : s.startsOff;
            if (v > 0) score.put(e.getKey(), v);
            total += tab == 0 ? s.bgOffMs : tab == 1 ? s.fgMs + s.bgOnMs : 0;
        }
        LinearLayout stats = new LinearLayout(this);
        if (tab == 2) {
            int n = 0;
            for (Meter.Stat s : res.apps.values()) n += s.startsOff;
            stat(stats, "مرات تشغيل في الخلفية", String.valueOf(n), 0);
            stat(stats, "والشاشة مطفأة", duration(res.offMs), 12);
        } else {
            stat(stats, tab == 0 ? "نشاط والشاشة مطفأة" : "نشاط والشاشة مفتوحة", total == 0 ? "—" : duration(total), 0);
            stat(stats, "مدة الشاشة " + (tab == 0 ? "مطفأة" : "مفتوحة"), duration(tab == 0 ? res.offMs : res.onMs), 12);
        }
        body.addView(stats);
        TextView hint = Ui.text(this, tab == 0 ? "وقت عمل كل تطبيق في الخلفية والشاشة مطفأة. تقدير للنشاط، وليس mAh."
                : tab == 1 ? "وقت ظهوره في الواجهة مع عمله في الخلفية والشاشة مفتوحة."
                : "كم مرة شغّل التطبيق نفسه في الخلفية والشاشة مطفأة.", 12.5f, Ui.reg, Ui.MUTED);
        body.addView(hint, lp(-1, -2, 10));

        List<String> order = new ArrayList<>(score.keySet());
        order.sort((x, y) -> Double.compare(score.get(y), score.get(x)));
        if (order.size() > 40) order = order.subList(0, 40);
        if (order.isEmpty()) { empty(tab == 1 ? "لا يوجد نشاط مسجّل." : "لم يعمل أي تطبيق في الخلفية والشاشة مطفأة."); return; }
        Set<String> nv = Engine.never(this);

        if (tab == 0) {
            final List<String> top3 = new ArrayList<>();
            for (String p : order) {
                Engine.App a = byPkg.get(p);
                if (a == null || a.frozen || a.slept || nv.contains(p)) continue;
                if (top3.size() < 3) top3.add(p);
            }
            if (!top3.isEmpty()) {
                TextView b = Ui.text(this, "نوّم أعلى " + top3.size(), 15.5f, Ui.bold, Ui.INK);
                b.setGravity(Gravity.CENTER);
                b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.TL_BR));
                b.setOnClickListener(v -> freeze(top3));
                body.addView(b, lp(-1, dp(50), 12));
            }
        }

        double max = score.get(order.get(0));
        int rank = 0;
        for (String p : order) {
            rank++;
            Meter.Stat s = res.get(p);
            String sub = tab == 0 ? duration(s.bgOffMs) + " في الخلفية · " + s.startsOff + " مرة"
                    : tab == 1 ? "في الواجهة " + duration(s.fgMs) + " · خلفية " + duration(s.bgOnMs)
                    : s.startsOff + " مرة · " + duration(s.bgOffMs);
            body.addView(row(rank, byPkg.get(p), p, sub, (float) (score.get(p) / max), nv));
        }
    }

    private void needAccess() {
        empty("سُبات يحتاج إذن «الوصول لبيانات الاستخدام» ليعرف ما يعمل في الخلفية. لا يحتاج تصحيحًا لاسلكيًا.");
        TextView b = Ui.text(this, "فتح الإذن", 15.5f, Ui.bold, Ui.INK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.TL_BR));
        b.setOnClickListener(v -> MainActivity.openUsageAccess(this));
        body.addView(b, lp(-1, dp(50), 8));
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

    private View row(int rank, Engine.App a, String pkg, String sub, float frac, Set<String> nv) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        TextView n = Ui.text(this, String.valueOf(rank), 13, Ui.bold, Ui.LABEL);
        r.addView(n, new LinearLayout.LayoutParams(dp(24), -2));
        ImageView ic = new ImageView(this);
        if (a != null && a.icon != null) ic.setImageDrawable(a.icon); else ic.setImageResource(R.drawable.subat_app);
        if (a != null && a.frozen) ic.setAlpha(0.4f);
        r.addView(ic, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView name = ly.emad.roam.Txt.name(Ui.text(this, a != null ? a.label : pkg, 15, Ui.bold, Ui.TEXT));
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
        else if (a.slept) act = Ui.text(this, "نائم", 12, Ui.bold, Ui.GOLD1);
        else {
            act = Ui.text(this, "نوّمه", 12.5f, Ui.bold, Ui.INK);
            act.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.TL_BR));
            final String p = a.pkg;
            act.setOnClickListener(v -> freeze(Collections.singletonList(p)));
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
        if (!Engine.ready()) { Toast.makeText(this, "فعّل «إدارة» في إمكانية الوصول أولًا", Toast.LENGTH_LONG).show(); return; }
        busy = true;
        Ui.buzz(this, true);
        Toast.makeText(this, "جارِ التنويم…", Toast.LENGTH_SHORT).show();
        bg.execute(() -> {
            String msg;
            try { msg = Engine.say(Engine.apply(this, pkgs, true, false, false), true); }
            catch (Throwable t) { msg = "تعذر التنفيذ: " + t.getMessage(); }
            final String m = msg;
            ui.post(() -> {
                busy = false;
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                // نرجع لشاشة المراقبة بعد صفحات الإعدادات
                startActivity(new android.content.Intent(this, MonitorActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                load();
            });
        });
    }

    static String duration(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "أقل من دقيقة";
        if (m < 60) return m + " د";
        return (m / 60) + " س " + (m % 60) + " د";
    }
}
