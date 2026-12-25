package ly.emad.subat;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * «الأكثر استنزاف»: ثلاث تبويبات (التطبيقات / خدمات النظام / الاتصالات)، كل بند بنسبة من مجموع اللي نزل من البطارية.
 * التقدير بلا تصحيح لاسلكي؛ و«قياس دقيق» يشعّله وقت القراءة بس ويطفيه أول ما تطلع النتيجة.
 */
public class DrainActivity extends Activity {
    static final String PRECISE_ON = "precise_on";
    private static final long AUTO_EVERY = 10 * 60_000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int tab;
    private Drain.Result est, pre;
    private boolean loading, measuring;
    private String err = "";

    private LinearLayout body;
    private TextView sub, pTitle, pText, pToggle, pNow;
    private final TextView[] tabBtn = new TextView[3];

    /** للاختبار. */
    static volatile DrainActivity live;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(28));
        sv.addView(root);
        setContentView(sv);

        root.addView(Ui.text(this, "الأكثر استنزاف", 28, Ui.bold, Ui.GOLD1));
        sub = Ui.text(this, "", 12.5f, Ui.med, Ui.MUTED);
        root.addView(sub, lp(-1, -2, 6));

        // بطاقة «قياس دقيق»
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 20, GradientDrawable.Orientation.TL_BR));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        pTitle = Ui.text(this, "قياس دقيق", 16, Ui.bold, Ui.TEXT);
        pText = Ui.text(this, "", 12, Ui.reg, Ui.MUTED);
        tx.addView(pTitle);
        tx.addView(pText, lp(-1, -2, 4));
        top.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        pToggle = Ui.text(this, "", 13.5f, Ui.bold, Ui.INK);
        pToggle.setGravity(Gravity.CENTER);
        pToggle.setPadding(dp(16), dp(8), dp(16), dp(8));
        pToggle.setOnClickListener(v -> togglePrecise());
        top.addView(pToggle);
        card.addView(top);
        pNow = Ui.text(this, "قِس الآن", 14, Ui.bold, Ui.GOLD1);
        pNow.setGravity(Gravity.CENTER);
        pNow.setPadding(0, dp(10), 0, dp(10));
        pNow.setBackground(Ui.round(this, 0, Ui.GOLD3, 1, 14));
        pNow.setOnClickListener(v -> measure());
        card.addView(pNow, lp(-1, -2, 12));
        root.addView(card, lp(-1, -2, 16));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        String[] names = {"التطبيقات", "خدمات النظام", "الاتصالات"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.text(this, names[i], 13.5f, Ui.bold, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { tab = k; Ui.buzz(this, false); render(); });
            tabBtn[i] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, dp(42), 1));
        }
        root.addView(tabs, lp(-1, -2, 16));

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, lp(-1, -2, 10));
        MonitorService.kick(this, MonitorService.ACT_START);
        Radio.start(this);
        Precise.cleanup(this);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        load();
        if (preciseOn() && ready() && System.currentTimeMillis() - Precise.at(this) > AUTO_EVERY) measure();
    }

    @Override protected void onDestroy() { if (live == this) live = null; bg.shutdownNow(); super.onDestroy(); }

    int tab() { return tab; }
    void setTab(int t) { tab = t; render(); }
    /** للاختبارات فقط: قراءة ثابتة بأسماء نختاروها. */
    static volatile Drain.Result testResult;

    Drain.Result shown() { Drain.Result t = testResult; if (t != null) return t; return preciseOn() && pre != null ? pre : est; }

    private int dp(float v) { return Ui.dpi(this, v); }
    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    boolean preciseOn() { return Engine.flag(this, PRECISE_ON, false); }
    boolean ready() { return Engine.prefs(this).getBoolean("paired", false) && Adb.canToggle(this); }

    // ───────────── القراءة ─────────────
    private void load() {
        if (loading) return;
        loading = true;
        render();
        bg.execute(() -> {
            Drain.Result e = estimate(this);
            Drain.Result p = Precise.load(this);
            ui.post(() -> { est = e; pre = p; loading = false; render(); });
        });
    }

    /** التقدير بلا تصحيح لاسلكي، آخر 24 ساعة. */
    static Drain.Result estimate(android.content.Context c) {
        long now = System.currentTimeMillis(), t0 = now - Engine.DAY;
        Drain.In in = new Drain.In();
        Meter.Result m = Engine.usage(c, t0, now);
        if (m != null) { in.apps = m.apps; in.onMs = m.onMs; in.offMs = m.offMs; }
        in.mobileBytes = Radio.bytes(c, true, t0, now);
        in.wifiBytes = Radio.bytes(c, false, t0, now);
        in.lines = Radio.lines(c, t0, now);
        in.callMs = Radio.callMs(c, t0, now);
        in.bgBytes = Radio.bgBytesByApp(c, t0, now);
        in.ownPkg = c.getPackageName();
        in.ownCpuMs = Radio.ownCpuMs(Engine.DAY);
        PackageManager pm = c.getPackageManager();
        Map<String, Boolean> sys = new HashMap<>();
        return Drain.estimate(in, p -> Precise.label(pm, p), p -> {
            Boolean v = sys.get(p);
            if (v != null) return v;
            boolean s;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                s = p.equals("android") || p.equals("com.google.android.gms")
                        || ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && pm.getLaunchIntentForPackage(p) == null);
            } catch (PackageManager.NameNotFoundException e) { s = true; }
            sys.put(p, s);
            return s;
        });
    }

    private void togglePrecise() {
        boolean on = !preciseOn();
        Engine.setFlag(this, PRECISE_ON, on);
        Ui.buzz(this, true);
        if (on && !ready()) setup();
        else if (on) measure();
        render();
    }

    private void measure() {
        if (measuring) return;
        if (!ready()) { setup(); return; }
        measuring = true;
        err = "";
        render();
        bg.execute(() -> {
            Drain.Result r = null;
            String e = "";
            try { r = Precise.measure(this, new Precise.AdbLink()); }
            catch (Throwable t) { e = t.getMessage() == null ? "تعذر القياس" : t.getMessage(); }
            Drain.Result fr = r;
            String fe = e;
            ui.post(() -> {
                measuring = false; if (fr != null) pre = fr; err = fe; render();
                if (fr != null) toast("تم القياس ✓ " + new java.text.SimpleDateFormat("h:mm a", new java.util.Locale("ar")).format(new java.util.Date()));
            });
        });
        ui.postDelayed(this::tick, 400);
    }

    private void tick() { if (measuring) { render(); ui.postDelayed(this::tick, 400); } }

    /** إعداد لمرة واحدة: خيارات المطور، ثم رمز الاقتران في الإشعار. */
    private void setup() {
        if (!Adb.developer(this)) {
            toast("اضغط «رقم الإصدار» 7 مرات ثم ارجع إلى سُبات");
            startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
            return;
        }
        if (!getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            toast("اسمح بإشعارات سُبات أولًا، فالرمز يُكتب في الإشعار");
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        startForegroundService(new Intent(this, PairService.class));
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", "toggle_adb_wireless");
        Intent i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", "toggle_adb_wireless").putExtra(":settings:show_fragment_args", args);
        try { startActivity(i); } catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ───────────── العرض ─────────────
    void render() {
        boolean on = preciseOn();
        pToggle.setText(on ? "مشغّل" : "شغّل");
        pToggle.setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : Ui.round(this, 0, Ui.LINE, 1, 14));
        pToggle.setTextColor(on ? Ui.INK : Ui.TEXT);
        String status;
        if (!on) status = "مطفأ: النسب تقدير من وقت الشاشة ومرات إيقاظ الهاتف وبيانات الخلفية، بلا تصحيح لاسلكي. الخدمة الخاملة لا تُحتسب.";
        else if (!ready()) status = PairService.line.isEmpty() ? "إعداد لمرة واحدة: شغّل خيارات المطور مرة، اتصل بالواي فاي واكتب رمز الاقتران في إشعار سُبات. بعدها يطفئها سُبات ويديرها وحده." : PairService.line;
        else if (measuring) status = Precise.line.isEmpty() ? "جارٍ القياس…" : Precise.line;
        else if (!err.isEmpty()) status = err;
        else {
            long at = Precise.at(this);
            String when = at <= 0 ? "لا يوجد قياس بعد" : "آخر قياس " + new java.text.SimpleDateFormat("h:mm a", new java.util.Locale("ar")).format(new java.util.Date(at));
            status = when + "\n" + (Adb.developer(this) ? "خيارات المطور: مشغّلة" : "خيارات المطور: مطفأة ✓")
                    + " · " + (Adb.wireless(this) ? "التصحيح اللاسلكي: مشغّل" : "التصحيح اللاسلكي: مطفأ ✓")
                    + (Adb.usb(this) ? "\nالتصحيح عبر USB مشغّل، وتطبيقات المصارف تكشفه. أطفئه من خيارات المطور." : "")
                    + (Precise.line.isEmpty() ? "" : "\n" + Precise.line)
                    + "\nيشغّلهما وقت القياس فقط ويطفئهما فور ظهور النتيجة. يحتاج إلى واي فاي.";
        }
        pText.setText(status);
        pText.setTextColor(on && !err.isEmpty() && !measuring ? Ui.RED : Ui.MUTED);
        pNow.setVisibility(on ? View.VISIBLE : View.GONE);
        pNow.setText(!ready() ? "ابدأ الإعداد" : measuring ? "جارٍ القياس…" : "قِس الآن");

        Drain.Result r = shown();
        boolean p = r != null && r.precise;
        long ago = (System.currentTimeMillis() - Precise.at(this)) / 60_000;
        sub.setText(p ? "منذ آخر شحن · قياس دقيق " + (ago < 1 ? "الآن" : "قبل " + Drain.dur(ago * 60_000)) : "آخر 24 ساعة · تقدير من الاستعمال الفعلي");

        for (int i = 0; i < 3; i++) {
            boolean s = i == tab;
            tabBtn[i].setBackground(s ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
            tabBtn[i].setTextColor(s ? Ui.INK : Ui.MUTED);
        }
        body.removeAllViews();
        if (!Engine.usageAccess(this) && !p && testResult == null) {
            empty("التقدير يحتاج إذن «الوصول لبيانات الاستخدام». لا يحتاج تصحيحًا لاسلكيًا.");
            button("فتح الإذن", v -> MainActivity.openUsageAccess(this));
            return;
        }
        if (r == null) { empty(loading ? "جارِ القراءة…" : "لا توجد قراءة بعد"); return; }
        List<Drain.Row> rows = r.tab(tab);
        double tabSum = 0;
        for (Drain.Row x : rows) tabSum += x.pct;
        body.addView(Ui.text(this, (tab == 0 ? "التطبيقات" : tab == 1 ? "خدمات النظام" : "الاتصالات") + " معًا: " + Drain.pct(tabSum)
                + " مما استُهلك من البطارية", 12.5f, Ui.med, Ui.LABEL), lp(-1, -2, 4));
        if (tab == 2 && !Radio.phoneState(this)) button("اسمح بحالة الهاتف لتفصيل الخطين", v -> requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, 7));
        if (tab == 1 && !p) body.addView(Ui.text(this, "نظام أندرويد وOne UI يظهران بالنسبة في القياس الدقيق فقط.", 12, Ui.reg, Ui.MUTED), lp(-1, -2, 8));
        if (rows.isEmpty()) { empty("لا يوجد شيء هنا."); return; }
        double max = rows.get(0).pct;
        int rank = 0;
        for (Drain.Row x : rows) body.addView(row(++rank, x, (float) (x.pct / Math.max(0.01, max))));
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        if (code == 7 && Radio.phoneState(this)) { Radio.restart(this); toast("تم، من الآن سيفصل بين الخطين"); }
        render();
    }

    private void button(String s, View.OnClickListener l) {
        TextView b = Ui.text(this, s, 15, Ui.bold, Ui.INK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.TL_BR));
        b.setOnClickListener(l);
        body.addView(b, lp(-1, dp(48), 10));
    }

    private void empty(String s) {
        TextView t = Ui.text(this, s, 14, Ui.reg, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(24), dp(16), dp(16));
        body.addView(t, lp(-1, -2, 8));
    }

    private Drawable icon(Drain.Row x) {
        PackageManager pm = getPackageManager();
        try {
            String pkg = x.key;
            if (x.key.startsWith("uid")) {
                String[] p = pm.getPackagesForUid(Integer.parseInt(x.key.substring(3)));
                pkg = p == null || p.length == 0 ? null : p[0];
            }
            if (pkg != null && !pkg.isEmpty() && pkg.contains(".")) return pm.getApplicationIcon(pkg);
        } catch (Throwable ignored) { }
        return null;
    }

    private View row(int rank, Drain.Row x, float frac) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        r.addView(Ui.text(this, String.valueOf(rank), 13, Ui.bold, Ui.LABEL), new LinearLayout.LayoutParams(dp(24), -2));
        Drawable d = icon(x);
        if (d != null) {
            ImageView ic = new ImageView(this);
            ic.setImageDrawable(d);
            r.addView(ic, new LinearLayout.LayoutParams(dp(36), dp(36)));
        } else {
            TextView g = Ui.text(this, glyph(x), 15, Ui.bold, Ui.GOLD1);
            g.setGravity(Gravity.CENTER);
            g.setBackground(Ui.round(this, Ui.NAVY2, Ui.LINE, 1, 18));
            r.addView(g, new LinearLayout.LayoutParams(dp(36), dp(36)));
        }
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        TextView name = ly.emad.roam.Txt.name(Ui.text(this, x.name, 15, Ui.bold, Ui.TEXT));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.text(this, Drain.pct(x.pct), 15.5f, Ui.bold, Ui.GOLD1));
        mid.addView(head);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(this, Ui.LINE, 0, 0, 3));
        View bar = new View(this);
        bar.setBackground(Ui.grad(this, Ui.GOLD2, Ui.GOLD1, 3, GradientDrawable.Orientation.RIGHT_LEFT));
        track.addView(bar, new FrameLayout.LayoutParams(0, -1));
        track.post(() -> {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
            p.width = Math.round(track.getWidth() * Math.max(0.02f, Math.min(1f, frac)));
            bar.setLayoutParams(p);
        });
        mid.addView(track, lp(-1, dp(5), 7));
        if (!x.detail.isEmpty()) mid.addView(Ui.text(this, x.detail, 11.5f, Ui.med, Ui.MUTED), lp(-2, -2, 5));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1);
        mp.setMarginStart(dp(12));
        r.addView(mid, mp);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(r);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(-1, 1));
        return wrap;
    }

    private static String glyph(Drain.Row x) {
        switch (x.key) {
            case "screen": return "▣";
            case "idle": return "☾";
            case "wifi": return "◠";
            case "mobile": return "⇅";
            case "calls": return "✆";
            case "bt": return "ᛒ";
            default: return x.key.startsWith("line") || x.key.equals("cell") ? "▮" : "⚙";
        }
    }
}
