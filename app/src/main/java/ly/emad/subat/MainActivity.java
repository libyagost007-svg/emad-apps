package ly.emad.subat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private final List<Engine.App> all = new ArrayList<>();
    private final List<Engine.App> shown = new ArrayList<>();
    private Engine.Usage usage;
    private String query = "";
    private boolean busy;

    private LinearLayout setupCard;
    private TextView diag, status, statFrozen, statUsage, statUsageSub, mainBtn, modeFreeze, modeSleep, note, listTitle, selAll;
    private Adapter adapter;
    /** 0 الساكنة · 1 النشطة · 2 الأكثر استنزافًا */
    private int listTab = 1;
    private final TextView[] tabViews = new TextView[3];
    private Set<String> neverSet = new HashSet<>();

    private final Shizuku.OnBinderReceivedListener onBinder = () -> ui.post(this::refresh);
    private final Shizuku.OnBinderDeadListener onDead = () -> ui.post(this::refresh);
    private final Shizuku.OnRequestPermissionResultListener onPerm = (code, res) -> ui.post(this::refresh);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ListView list = new ListView(this);
        list.setBackgroundColor(Ui.BG);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dpi(this, 24));
        list.addHeaderView(header(), null, false);
        list.addFooterView(footer(), null, false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        setContentView(list);
        try {
            Shizuku.addBinderReceivedListenerSticky(onBinder);
            Shizuku.addBinderDeadListener(onDead);
            Shizuku.addRequestPermissionResultListener(onPerm);
        } catch (Throwable ignored) { }
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (Adb.paired(this) || Shell.shizukuGranted()) MonitorService.kick(this, MonitorService.ACT_START);
    }

    @Override protected void onDestroy() {
        try {
            Shizuku.removeBinderReceivedListener(onBinder);
            Shizuku.removeBinderDeadListener(onDead);
            Shizuku.removeRequestPermissionResultListener(onPerm);
        } catch (Throwable ignored) { }
        bg.shutdownNow();
        bgUsage.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) { return Ui.dpi(this, v); }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    // ───────────── الواجهة العلوية ─────────────
    private View header() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(4));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "سُبات", 34, Ui.bold, Ui.GOLD1));
        status = Ui.text(this, "", 13, Ui.med, Ui.MUTED);
        titles.addView(status, lp(-2, -2, 6));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_app);
        top.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        root.addView(top);

        setupCard = new LinearLayout(this);
        setupCard.setOrientation(LinearLayout.VERTICAL);
        setupCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        setupCard.setBackground(Ui.round(this, 0xFF1A1420, Ui.RED, 1, 20));
        root.addView(setupCard, lp(-1, -2, 18));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] f = statCard(stats, "مجمّدة ونائمة", 0);
        statFrozen = f[0];
        TextView[] u = statCard(stats, "الاستهلاك منذ آخر شحن", 12);
        statUsage = u[0];
        statUsageSub = u[1];
        root.addView(stats, lp(-1, -2, 18));

        LinearLayout nav = new LinearLayout(this);
        TextView mon = navBtn("مراقبة الاستهلاك", "الشاشة مطفأة · مفتوحة · من يصحّيه");
        mon.setOnClickListener(v -> startActivity(new Intent(this, MonitorActivity.class)));
        TextView aut = navBtn("الأتمتة", "تجميد تلقائي · تنبيهات · تقرير");
        aut.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        nav.addView(mon, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.setMarginStart(dp(12));
        nav.addView(aut, np);
        root.addView(nav, lp(-1, -2, 12));

        LinearLayout modes = new LinearLayout(this);
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        modes.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        modeFreeze = chip("تجميد كامل");
        modeSleep = chip("سكون عميق");
        modes.addView(modeFreeze, new LinearLayout.LayoutParams(0, dp(42), 1));
        modes.addView(modeSleep, new LinearLayout.LayoutParams(0, dp(42), 1));
        modeFreeze.setOnClickListener(v -> setMode(true));
        modeSleep.setOnClickListener(v -> setMode(false));
        root.addView(modes, lp(-1, -2, 18));

        note = Ui.text(this, "", 12.5f, Ui.reg, Ui.MUTED);
        root.addView(note, lp(-1, -2, 10));

        mainBtn = Ui.text(this, "", 17, Ui.bold, Ui.INK);
        mainBtn.setGravity(Gravity.CENTER);
        mainBtn.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR));
        mainBtn.setOnClickListener(v -> bulk());
        root.addView(mainBtn, lp(-1, dp(56), 16));

        // تبويبات: الساكنة · النشطة · الأكثر استنزافًا
        LinearLayout tb = new LinearLayout(this);
        tb.setPadding(dp(4), dp(4), dp(4), dp(4));
        tb.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.text(this, "", 13.5f, Ui.bold, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setLineSpacing(0, 1.05f);
            t.setOnClickListener(v -> { listTab = k; Ui.buzz(this, false); filter(); });
            tabViews[i] = t;
            tb.addView(t, new LinearLayout.LayoutParams(0, dp(54), 1));
        }
        root.addView(tb, lp(-1, -2, 18));

        EditText search = new EditText(this);
        search.setHint("ابحث عن تطبيق");
        search.setHintTextColor(Ui.OFF);
        search.setTextColor(Ui.TEXT);
        search.setTypeface(Ui.med);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setPadding(dp(16), 0, dp(16), 0);
        search.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 16));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); filter(); }
        });
        root.addView(search, lp(-1, dp(48), 12));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        listTitle = Ui.text(this, "", 13, Ui.med, Ui.LABEL);
        row.addView(listTitle, new LinearLayout.LayoutParams(0, -2, 1));
        selAll = Ui.text(this, "اختيار الكل", 13, Ui.bold, Ui.GOLD2);
        selAll.setPadding(dp(8), dp(8), dp(8), dp(8));
        selAll.setOnClickListener(v -> toggleAll());
        row.addView(selAll);
        root.addView(row, lp(-1, -2, 16));

        diag = Ui.text(this, "", 11.5f, Ui.reg, Ui.MUTED);
        diag.setPadding(dp(12), dp(10), dp(12), dp(10));
        diag.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 12));
        diag.setTextDirection(View.TEXT_DIRECTION_RTL);
        diag.setOnClickListener(v -> {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("subat", diag.getText()));
            toast("نُسخ التشخيص — أرسله لـClaude");
        });
        root.addView(diag, lp(-1, -2, 8));
        return root;
    }

    private TextView[] statCard(LinearLayout parent, String label, int startMargin) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 20, GradientDrawable.Orientation.TL_BR));
        c.addView(Ui.text(this, label, 12, Ui.med, Ui.MUTED));
        TextView v = Ui.text(this, "—", 26, Ui.bold, Ui.TEXT);
        c.addView(v, lp(-2, -2, 8));
        TextView sub = Ui.text(this, "", 11.5f, Ui.reg, Ui.MUTED);
        c.addView(sub, lp(-2, -2, 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMarginStart(dp(startMargin));
        parent.addView(c, p);
        return new TextView[]{v, sub};
    }

    private TextView navBtn(String title, String sub) {
        TextView t = Ui.text(this, "", 14, Ui.bold, Ui.GOLD1);
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(title + "\n" + sub);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.78f), title.length() + 1, b.length(), 0);
        b.setSpan(new android.text.style.ForegroundColorSpan(Ui.MUTED), title.length() + 1, b.length(), 0);
        t.setText(b);
        t.setLineSpacing(dp(3), 1f);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 16));
        return t;
    }

    private TextView chip(String s) {
        TextView t = Ui.text(this, s, 14.5f, Ui.bold, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private View footer() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(20), dp(22), dp(20), dp(8));
        f.addView(Ui.text(this, "اختصارات الشاشة الرئيسية", 13, Ui.med, Ui.LABEL));
        LinearLayout r = new LinearLayout(this);
        TextView a = shortcutBtn("إضافة «جمّد الآن»");
        TextView b = shortcutBtn("إضافة «أيقظ الكل»");
        a.setOnClickListener(v -> pin("freeze", "جمّد الآن", R.drawable.ic_freeze, QuickActivity.FREEZE));
        b.setOnClickListener(v -> pin("wake", "أيقظ الكل", R.drawable.ic_wake, QuickActivity.WAKE));
        r.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, dp(46), 1);
        pb.setMarginStart(dp(10));
        r.addView(b, pb);
        f.addView(r, lp(-1, -2, 10));
        TextView credit = Ui.text(this, "سُبات 1.5 · تطوير م. عماد بكار", 11.5f, Ui.reg, Ui.OFF);
        credit.setGravity(Gravity.CENTER);
        f.addView(credit, lp(-1, -2, 22));
        return f;
    }

    private TextView shortcutBtn(String s) {
        TextView t = Ui.text(this, s, 13, Ui.med, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 14));
        return t;
    }

    private void pin(String id, String label, int icon, String action) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { toast("الشاشة الرئيسية لا تدعم الاختصارات"); return; }
        Intent i = new Intent(action).setClass(this, QuickActivity.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, id).setShortLabel(label)
                .setIcon(Icon.createWithResource(this, icon)).setIntent(i).build();
        sm.requestPinShortcut(s, null);
    }

    // ───────────── الحالة ─────────────
    private void setMode(boolean freeze) {
        Engine.setFreezeMode(this, freeze);
        Ui.buzz(this, false);
        render();
    }

    private volatile boolean connecting;

    private final ExecutorService bgUsage = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean listBusy = new java.util.concurrent.atomic.AtomicBoolean(),
            usageBusy = new java.util.concurrent.atomic.AtomicBoolean();

    /** القائمة أولًا وتظهر فورًا، ثم قراءة البطارية منفصلة حتى لا تؤخرها. */
    private void refresh() {
        renderSetup();
        if (!listBusy.compareAndSet(false, true)) return;
        bg.execute(() -> {
            try {
                if (!Shell.ready() || Adb.live) {
                    connecting = Adb.paired(this);
                    if (connecting) ui.post(this::renderSetup);
                    try { Shell.ensure(this); } catch (Throwable t) { Engine.diagApps = "تعذر الاتصال: " + t; }
                    connecting = false;
                }
                Engine.diagApps = "جارِ جلب القائمة…";
                ui.post(this::render);
                List<Engine.App> apps;
                try { apps = Engine.apps(this); }
                catch (Throwable t) { apps = new ArrayList<>(); Engine.diagApps = "تعذر جلب القائمة: " + t; }
                final List<Engine.App> fa = apps;
                ui.post(() -> {
                    if (isFinishing()) return;
                    // نحافظ على أرقام الاستهلاك السابقة إن وُجدت
                    if (usage != null) applyUsage(fa, usage);
                    sortApps(fa);
                    all.clear();
                    all.addAll(fa);
                    renderSetup();
                    filter();
                    loadUsage();
                });
            } finally {
                listBusy.set(false);
            }
        });
    }

    private void loadUsage() {
        if (!Shell.ready()) { Engine.diagUsage = "المحرك غير متصل"; render(); return; }
        if (!usageBusy.compareAndSet(false, true)) return;
        Engine.diagUsage = "جارِ قراءة إحصائيات البطارية…";
        render();
        bgUsage.execute(() -> {
            Engine.Usage u = null;
            try { u = Engine.usage(this); }
            catch (Throwable t) { Engine.diagUsage = "تعذر قراءة البطارية: " + t.getMessage(); }
            finally { usageBusy.set(false); }
            final Engine.Usage fu = u;
            ui.post(() -> {
                if (isFinishing()) return;
                if (fu != null) {
                    usage = fu;
                    applyUsage(all, fu);
                    sortApps(all);
                }
                filter();
            });
        });
    }

    private static void applyUsage(List<Engine.App> apps, Engine.Usage u) {
        for (Engine.App a : apps) {
            Double v = u.byUid.get(a.uid);
            a.mah = v == null ? 0 : v;
        }
    }

    private static void sortApps(List<Engine.App> apps) {
        apps.sort((x, y) -> {
            int c = Double.compare(y.mah, x.mah);
            return c != 0 ? c : x.label.compareToIgnoreCase(y.label);
        });
    }

    private static boolean dormant(Engine.App a) { return a.frozen || a.slept; }

    private void filter() {
        shown.clear();
        for (Engine.App a : all) {
            if (!query.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(query) && !a.pkg.contains(query)) continue;
            if (listTab == 0 && !dormant(a)) continue;
            if (listTab == 1 && dormant(a)) continue;
            if (listTab == 2 && a.mah <= 0) continue;
            shown.add(a);
        }
        if (listTab == 0) shown.sort((x, y) -> x.label.compareToIgnoreCase(y.label));
        else shown.sort((x, y) -> {
            int c = Double.compare(y.mah, x.mah);
            return c != 0 ? c : x.label.compareToIgnoreCase(y.label);
        });
        if (listTab == 2 && shown.size() > 10) shown.subList(10, shown.size()).clear();
        render();
    }

    /** الزر الكبير يتغير حسب التبويب. */
    private void bulk() {
        if (listTab == 0) {
            List<String> p = new ArrayList<>();
            for (Engine.App a : all) if (dormant(a)) p.add(a.pkg);
            if (p.isEmpty()) toast("لا يوجد تطبيق ساكن");
            else act(p, false);
        } else if (listTab == 1) {
            act(new ArrayList<>(Engine.selected(this)), true);
        } else {
            List<String> p = topDrainers();
            if (p.isEmpty()) toast("لا توجد تطبيقات نشطة مستنزفة");
            else act(p, true);
        }
    }

    private List<String> topDrainers() {
        Set<String> nv = Engine.never(this);
        List<String> p = new ArrayList<>();
        for (Engine.App a : shown) if (!dormant(a) && !nv.contains(a.pkg) && p.size() < 3) p.add(a.pkg);
        return p;
    }

    private TextView goldBtn(String label) {
        TextView b = Ui.text(this, label, 15, Ui.bold, Ui.INK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR));
        return b;
    }

    private TextView lineBtn(String label) {
        TextView b = Ui.text(this, label, 14, Ui.med, Ui.GOLD1);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 14));
        return b;
    }

    private void startPairing() {
        if (!Pairing.canNotify(this)) { requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9); return; }
        Pairing.start(this);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 9) {
            if (Pairing.canNotify(this)) Pairing.start(this);
            else toast("بدون إذن الإشعارات استخدم الطريقة البديلة: اكتب الرمز هنا بتقسيم الشاشة");
        }
    }

    private void renderSetup() {
        setupCard.removeAllViews();
        String engine = Shell.engineName();
        boolean ok = engine != null;
        if (ok) { status.setText("متصل · " + engine); status.setTextColor(Ui.GREEN); }
        else if (connecting) { status.setText("جارِ الاتصال بالمحرك الداخلي…"); status.setTextColor(Ui.GOLD1); }
        else { status.setText("المحرك غير متصل"); status.setTextColor(Ui.RED); }
        setupCard.setVisibility(ok || connecting ? View.GONE : View.VISIBLE);
        if (ok || connecting) return;

        if (Adb.paired(this)) {
            setupCard.addView(Ui.text(this, "المحرك الداخلي غير متصل", 16, Ui.bold, Ui.TEXT));
            String body = Adb.canAutoEnable(this)
                    ? "سُبات يشغّل «تصحيح الأخطاء اللاسلكي» بنفسه. يكفي أن يكون الجوال متصلًا بشبكة واي فاي، ثم اضغط «إعادة الاتصال»."
                    : "تأكد أن الجوال متصل بشبكة واي فاي وأن «تصحيح الأخطاء اللاسلكي» مفعّل في خيارات المطوّر، ثم اضغط «إعادة الاتصال».";
            setupCard.addView(Ui.text(this, body, 13.5f, Ui.reg, Ui.MUTED), lp(-1, -2, 8));
            TextView re = goldBtn("إعادة الاتصال");
            re.setOnClickListener(v -> refresh());
            setupCard.addView(re, lp(-1, dp(46), 14));
            LinearLayout row = new LinearLayout(this);
            TextView dev = lineBtn("خيارات المطوّر");
            dev.setOnClickListener(v -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
                catch (RuntimeException e) { toast("تعذر الفتح"); }
            });
            TextView again = lineBtn("إقران من جديد");
            again.setOnClickListener(v -> startPairing());
            row.addView(dev, new LinearLayout.LayoutParams(0, dp(42), 1));
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, dp(42), 1);
            p2.setMarginStart(dp(10));
            row.addView(again, p2);
            setupCard.addView(row, lp(-1, -2, 10));
        } else {
            setupCard.addView(Ui.text(this, "تفعيل المحرك الداخلي — مرة واحدة فقط", 16, Ui.bold, Ui.TEXT));
            String body = "سُبات فيه محرك مدمج بدل تطبيق Shizuku، بدون روت.\n"
                    + "١. فعّل «خيارات المطوّر»: الإعدادات ← حول الهاتف ← معلومات البرنامج ← اضغط «رقم الإصدار» سبع مرات.\n"
                    + "٢. اتصل بأي شبكة واي فاي.\n"
                    + "٣. اضغط «بدء الإقران» ← فعّل «تصحيح الأخطاء اللاسلكي» ← «إقران الجهاز برمز إقران».\n"
                    + "٤. اسحب إشعار سُبات من الأعلى واكتب الرمز. وانتهى، ما تحتاجه مرة ثانية.";
            setupCard.addView(Ui.text(this, body, 13.5f, Ui.reg, Ui.MUTED), lp(-1, -2, 8));
            TextView go = goldBtn("بدء الإقران");
            go.setOnClickListener(v -> startPairing());
            setupCard.addView(go, lp(-1, dp(46), 14));
        }

        // طريقة بديلة: كتابة الرمز داخل سُبات مع تقسيم الشاشة
        setupCard.addView(Ui.text(this, "طريقة بديلة: افتح الإعدادات وسُبات بتقسيم الشاشة واكتب الرمز هنا", 12, Ui.reg, Ui.MUTED), lp(-1, -2, 16));
        LinearLayout row = new LinearLayout(this);
        EditText code = new EditText(this);
        code.setHint("رمز الإقران");
        code.setHintTextColor(Ui.OFF);
        code.setTextColor(Ui.TEXT);
        code.setTypeface(Ui.bold);
        code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        code.setGravity(Gravity.CENTER);
        code.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 12));
        row.addView(code, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView pairNow = lineBtn("إقران");
        pairNow.setOnClickListener(v -> {
            String k = code.getText().toString();
            if (Cmds.pairCode(k) == null) { toast("الرمز ستة أرقام"); return; }
            toast("جارِ الإقران…");
            bg.execute(() -> {
                String err = Adb.pair(this, k);
                boolean ok2 = err == null && Adb.ensure(this);
                ui.post(() -> { toast(err != null ? err : ok2 ? "سُبات جاهز ✓" : "تم الإقران — جارِ إكمال الاتصال"); refresh(); });
            });
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(90), dp(44));
        pp.setMarginStart(dp(10));
        row.addView(pairNow, pp);
        setupCard.addView(row, lp(-1, -2, 8));

        if (Shell.shizukuRunning()) {
            TextView sh = Ui.text(this, "عندك تطبيق Shizuku مشغّل؟ اضغط هنا لاستخدامه بدلًا من ذلك", 12.5f, Ui.med, Ui.GOLD2);
            sh.setPadding(0, dp(12), 0, 0);
            sh.setOnClickListener(v -> Shell.askShizuku());
            setupCard.addView(sh);
        }
    }

    private void render() {
        boolean fm = Engine.freezeMode(this);
        modeFreeze.setBackground(fm ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
        modeFreeze.setTextColor(fm ? Ui.INK : Ui.MUTED);
        modeSleep.setBackground(!fm ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
        modeSleep.setTextColor(!fm ? Ui.INK : Ui.MUTED);
        note.setText(fm
                ? "صفر استهلاك: التطبيق يتوقف كليًا وتختفي أيقونته وتتوقف إشعاراته حتى تفكّه."
                : "يتوقف التطبيق ويُمنع من الخلفية، وتبقى أيقونته. يعمل فقط حين تفتحه أنت.");

        int sel = 0, sleeping = 0, drainers = 0;
        for (Engine.App a : all) { if (a.selected && !dormant(a)) sel++; if (dormant(a)) sleeping++; if (a.mah > 0) drainers++; }
        String[] tn = {"الساكنة", "النشطة", "الأكثر استنزافًا"};
        String[] tc = {String.valueOf(sleeping), String.valueOf(all.size() - sleeping), drainers == 0 ? "—" : "أعلى " + Math.min(10, drainers)};
        for (int i = 0; i < 3; i++) {
            boolean on = i == listTab;
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(tn[i] + "\n" + tc[i]);
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.8f), tn[i].length() + 1, sb.length(), 0);
            tabViews[i].setText(sb);
            tabViews[i].setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
            tabViews[i].setTextColor(on ? Ui.INK : Ui.MUTED);
        }
        String verb = fm ? "جمّد" : "نوّم";
        if (busy) mainBtn.setText("جارٍ التنفيذ…");
        else if (listTab == 0) mainBtn.setText(sleeping == 0 ? "لا يوجد تطبيق ساكن" : "أيقظ الكل (" + sleeping + ")");
        else if (listTab == 1) mainBtn.setText(sel == 0 ? "اختر تطبيقات من القائمة" : verb + " المختارة (" + sel + ")");
        else { int n = topDrainers().size(); mainBtn.setText(n == 0 ? "لا توجد قراءة استنزاف بعد" : verb + " أعلى " + n + " مستنزفين"); }
        statFrozen.setText(String.valueOf(sleeping));
        if (usage != null && usage.total > 0) {
            statUsage.setText(String.format(Locale.US, "%,.0f mAh", appsTotal()));
            statUsageSub.setText(usage.capacity > 0
                    ? String.format(Locale.US, "تطبيقاتك من %,.0f mAh للجهاز كله", usage.total) : "تطبيقاتك المثبّتة");
        } else {
            statUsage.setText("—");
            statUsageSub.setText(Shell.ready() ? "لا توجد قراءة بعد" : "يحتاج تفعيل المحرك");
        }
        listTitle.setText(listTab == 0 ? "مجمّدة ونائمة — لا تستهلك بطارية · المس «فتح» لفتحها مؤقتًا"
                : listTab == 1 ? "تشتغل الآن (" + shown.size() + ") · اختر وجمّد"
                : "مرتّبة من الأعلى استهلاكًا منذ آخر شحن كامل");
        selAll.setVisibility(listTab == 1 ? View.VISIBLE : View.GONE);
        boolean allSel = !shown.isEmpty();
        for (Engine.App a : shown) if (!a.selected) { allSel = false; break; }
        selAll.setText(allSel ? "إلغاء الكل" : "اختيار الكل");
        boolean showDiag = all.isEmpty() || usage == null || usage.total <= 0;
        diag.setVisibility(showDiag ? View.VISIBLE : View.GONE);
        diag.setText("تشخيص (اضغط للنسخ)\nالتطبيقات ← " + Engine.diagApps + "\nالبطارية ← " + Engine.diagUsage);
        neverSet = Engine.never(this);
        adapter.notifyDataSetChanged();
    }

    private double appsTotal() {
        double t = 0;
        for (Engine.App a : all) if (a.mah > 0) t += a.mah;
        return t;
    }

    private double maxMah() {
        double m = 0;
        for (Engine.App a : all) m = Math.max(m, a.mah);
        return m;
    }

    private void toggle(Engine.App a) {
        a.selected = !a.selected;
        saveSel();
        Ui.buzz(this, false);
        render();
    }

    private void toggleAll() {
        boolean allSel = true;
        for (Engine.App a : shown) if (!a.selected) { allSel = false; break; }
        Set<String> nv = Engine.never(this);
        for (Engine.App a : shown) a.selected = !allSel && !nv.contains(a.pkg);
        saveSel();
        render();
    }

    private void saveSel() {
        Set<String> s = new HashSet<>();
        for (Engine.App a : all) if (a.selected) s.add(a.pkg);
        Engine.setSelected(this, s);
    }

    private void act(List<String> pkgs, boolean on) {
        if (busy) return;
        if (!Shell.ready()) { toast("فعّل المحرك الداخلي أولًا"); return; }
        if (pkgs.isEmpty()) { toast("اختر تطبيقًا واحدًا على الأقل"); return; }
        busy = true;
        Ui.buzz(this, true);
        render();
        final boolean fm = Engine.freezeMode(this);
        bg.execute(() -> {
            String msg;
            try {
                int n = Engine.apply(this, pkgs, on);
                msg = on ? (fm ? "تم تجميد " : "تم تنويم ") + n + " تطبيق" : "تم إيقاظ " + n + " تطبيق";
            } catch (Throwable e) { msg = "تعذر التنفيذ: " + e.getMessage(); }
            final String m = msg;
            ui.post(() -> { busy = false; toast(m); refresh(); });
        });
    }

    private void menu(Engine.App a) {
        boolean fm = Engine.freezeMode(this);
        boolean nv = Engine.never(this).contains(a.pkg);
        String[] items = {"فتح مؤقت (يرجع يتجمّد بعد خروجك)", "فك وفتح دائمًا", fm ? "تجميد الآن" : "تنويم الآن", "إيقاظ",
                nv ? "إلغاء الاستثناء (يسمح بتجميده)" : "لا تُجمَّد أبدًا (استثناء)"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(a.label)
                .setItems(items, (d, w) -> {
                    List<String> one = new ArrayList<>();
                    one.add(a.pkg);
                    if (w == 0) openTemp(a);
                    else if (w == 1) {
                        if (!Shell.ready() && a.frozen) { toast("يحتاج المحرك لفك التجميد"); return; }
                        bg.execute(() -> {
                            try { if (a.frozen || a.slept) Engine.open(this, a.pkg);
                                  else { Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
                                         if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } }
                            catch (Throwable e) { ui.post(() -> toast("تعذر الفتح")); }
                        });
                    } else if (w == 4) {
                        Set<String> s2 = Engine.never(this);
                        if (nv) s2.remove(a.pkg); else { s2.add(a.pkg); a.selected = false; saveSel(); }
                        Engine.setNever(this, s2);
                        toast(nv ? "أُلغي الاستثناء" : "لن يُجمَّد " + a.label + " أبدًا");
                        render();
                    } else act(one, w == 2);
                }).show();
    }

    private void openTemp(Engine.App a) {
        if (!a.frozen && !a.slept) {
            Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
            if (i != null) startActivity(i);
            return;
        }
        if (!Shell.ready()) { toast("يحتاج المحرك لفك التجميد"); return; }
        toast("جارِ الفتح…");
        bg.execute(() -> {
            try { Engine.openTemp(this, a.pkg); }
            catch (Throwable e) { ui.post(() -> toast("تعذر الفتح")); }
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ───────────── صفوف القائمة ─────────────
    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View v, ViewGroup parent) {
            Holder h;
            if (v == null) { h = new Holder(MainActivity.this); v = h.root; v.setTag(h); }
            else h = (Holder) v.getTag();
            h.bind(shown.get(i));
            return v;
        }
    }

    private final class Holder {
        final LinearLayout root;
        final ImageView icon;
        final TextView name, badge, mah, check, open;
        final FrameLayout track;
        final View bar;
        Engine.App app;

        Holder(Context c) {
            root = new LinearLayout(c);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(dp(14), dp(12), dp(14), dp(12));
            root.setLayoutParams(new ListView.LayoutParams(-1, -2));

            icon = new ImageView(c);
            root.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

            LinearLayout mid = new LinearLayout(c);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout l1 = new LinearLayout(c);
            l1.setGravity(Gravity.CENTER_VERTICAL);
            name = Ui.text(c, "", 15.5f, Ui.bold, Ui.TEXT);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l1.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            badge = Ui.text(c, "", 11, Ui.bold, Ui.TEXT);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            l1.addView(badge);
            mid.addView(l1);
            mah = Ui.text(c, "", 12, Ui.med, Ui.MUTED);
            mid.addView(mah, lp(-2, -2, 6));
            track = new FrameLayout(c);
            track.setBackground(Ui.round(c, Ui.LINE, 0, 0, 3));
            bar = new View(c);
            bar.setBackground(Ui.grad(c, Ui.GOLD2, Ui.GOLD1, 3, GradientDrawable.Orientation.RIGHT_LEFT));
            track.addView(bar, new FrameLayout.LayoutParams(0, -1));
            mid.addView(track, lp(-1, dp(5), 6));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1);
            mp.setMarginStart(dp(14));
            mp.setMarginEnd(dp(14));
            root.addView(mid, mp);

            open = Ui.text(c, "فتح", 12.5f, Ui.bold, Ui.INK);
            open.setGravity(Gravity.CENTER);
            open.setPadding(dp(10), dp(6), dp(10), dp(6));
            open.setBackground(Ui.grad(c, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.TL_BR));
            open.setOnClickListener(v -> {
                if (dormant(app)) openTemp(app);
                else act(java.util.Collections.singletonList(app.pkg), true);
            });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
            op.setMarginEnd(dp(10));
            root.addView(open, op);

            check = Ui.text(c, "", 16, Ui.bold, Ui.INK);
            check.setGravity(Gravity.CENTER);
            root.addView(check, new LinearLayout.LayoutParams(dp(30), dp(30)));

            root.setOnClickListener(v -> { if (listTab == 1) toggle(app); else if (listTab == 0) openTemp(app); });
            root.setOnLongClickListener(v -> { menu(app); return true; });
        }

        void bind(Engine.App a) {
            app = a;
            icon.setImageDrawable(a.icon);
            icon.setAlpha(a.frozen ? 0.4f : 1f);
            name.setText(a.label);
            if (listTab == 2) name.setText((shown.indexOf(a) + 1) + ".  " + a.label);
            boolean exc = neverSet.contains(a.pkg);
            if (dormant(a)) { open.setText("فتح"); open.setVisibility(View.VISIBLE); }
            else if (listTab == 2 && !exc) { open.setText(Engine.freezeMode(root.getContext()) ? "تجميد" : "تنويم"); open.setVisibility(View.VISIBLE); }
            else open.setVisibility(View.GONE);
            check.setVisibility(listTab == 1 ? View.VISIBLE : View.GONE);
            if (neverSet.contains(a.pkg)) { badge.setText("مستثنى"); badge.setTextColor(Ui.GREEN); badge.setBackground(Ui.round(root.getContext(), 0x223DDC97, Ui.GREEN, 0.6f, 10)); }
            else if (a.frozen) { badge.setText("مجمّد"); badge.setTextColor(0xFF85B7EB); badge.setBackground(Ui.round(root.getContext(), 0x2285B7EB, 0, 0, 10)); }
            else if (a.slept) { badge.setText("نائم"); badge.setTextColor(Ui.GOLD1); badge.setBackground(Ui.round(root.getContext(), 0x22C79A3E, 0, 0, 10)); }
            else { badge.setText("نشط"); badge.setTextColor(Ui.GREEN); badge.setBackground(Ui.round(root.getContext(), 0x223DDC97, 0, 0, 10)); }
            if (a.mah < 0) mah.setText("الاستهلاك: يحتاج تفعيل المحرك");
            else {
                double tot = appsTotal();
                mah.setText(String.format(Locale.US, "%.1f mAh · %.0f%%", a.mah, tot > 0 ? a.mah * 100 / tot : 0));
            }
            double max = maxMah();
            final float frac = (float) (max > 0 && a.mah > 0 ? a.mah / max : 0);
            track.post(() -> {
                ViewGroup.LayoutParams p = bar.getLayoutParams();
                p.width = Math.round(track.getWidth() * frac);
                bar.setLayoutParams(p);
            });
            check.setText(a.selected ? "✓" : "");
            check.setBackground(a.selected
                    ? Ui.grad(root.getContext(), Ui.GOLD1, Ui.GOLD2, 15, GradientDrawable.Orientation.TL_BR)
                    : Ui.round(root.getContext(), 0, Ui.OFF, 1.5f, 15));
            root.setBackground(a.selected ? Ui.round(root.getContext(), 0xFF0F1626, Ui.GOLD3, 1, 18) : null);
        }
    }
}
