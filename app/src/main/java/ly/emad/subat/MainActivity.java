package ly.emad.subat;

import ly.emad.roam.R;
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


public class MainActivity extends Activity {
    // «إدارة»: السحب يمين ويسار يكمّل للتبويبات اللي بعد/قبل
    private ly.emad.idara.Tabs.Swiper idaraSwipe;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (idaraSwipe == null) idaraSwipe = new ly.emad.idara.Tabs.Swiper(this, ly.emad.idara.Tabs.APPS);
        if (idaraSwipe.onTouch(e, getWindow())) return true;
        return super.dispatchTouchEvent(e);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private final List<Engine.App> all = new ArrayList<>();
    private final List<Engine.App> shown = new ArrayList<>();
    private String query = "";
    private boolean busy;

    private LinearLayout setupCard;
    private TextView coexist;
    private TextView diag, status, statFrozen, statUsage, statUsageSub, mainBtn, note, listTitle, selAll;
    private Adapter adapter;
    /** 0 الساكنة · 1 النشطة · 2 الأكثر استنزافًا */
    private int listTab = 1;
    private final TextView[] tabViews = new TextView[3];
    private Set<String> neverSet = new HashSet<>();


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
        // «إدارة»: نفس شريط التبويبات الست تحت، وسُبات هو تبويب «التطبيقات»
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(ly.emad.idara.Tabs.bar(this, ly.emad.idara.Tabs.APPS, null), new LinearLayout.LayoutParams(-1, -2));
        setContentView(page);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
    }

    @Override protected void onResume() {
        super.onResume();
        ly.emad.idara.Coexist.markAppsUsed(this);
        String w = ly.emad.idara.Coexist.freezeWarning(this);
        if (coexist != null) { coexist.setText(w == null ? "" : w); coexist.setVisibility(w == null ? View.GONE : View.VISIBLE); }
        refresh();
        MonitorService.kick(this, MonitorService.ACT_START);
    }

    @Override protected void onDestroy() {
        bg.shutdownNow();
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
        titles.addView(Ui.text(this, "التطبيقات", 30, Ui.bold, Ui.GOLD1));
        status = Ui.text(this, "", 13, Ui.med, Ui.MUTED);
        titles.addView(status, lp(-2, -2, 6));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.subat_app);
        top.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        root.addView(top);

        coexist = Ui.text(this, "", 12.5f, Ui.med, Ui.GOLD1);
        coexist.setPadding(dp(14), dp(12), dp(14), dp(12));
        coexist.setBackground(Ui.round(this, 0x1FC79A3E, 0x73C79A3E, 1, 16));
        coexist.setVisibility(View.GONE);
        coexist.setOnClickListener(v -> {
            if (ly.emad.idara.Coexist.freezeByOld(this)) ly.emad.idara.Coexist.openOld(this, ly.emad.idara.Coexist.OLD_SUBAT);
            else ly.emad.idara.Coexist.openA11y(this);
        });
        root.addView(coexist, lp(-1, -2, 14));

        setupCard = new LinearLayout(this);
        setupCard.setOrientation(LinearLayout.VERTICAL);
        setupCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        setupCard.setBackground(Ui.round(this, 0xFF1A1420, Ui.RED, 1, 20));
        root.addView(setupCard, lp(-1, -2, 18));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] f = statCard(stats, "نائمة", 0);
        statFrozen = f[0];
        TextView[] u = statCard(stats, "عمل في الخلفية · 24 ساعة", 12);
        statUsage = u[0];
        statUsageSub = u[1];
        root.addView(stats, lp(-1, -2, 18));

        LinearLayout nav = new LinearLayout(this);
        TextView mon = navBtn("مراقبة النشاط", "الشاشة مطفأة · مفتوحة · ما ينشط");
        mon.setOnClickListener(v -> startActivity(new Intent(this, MonitorActivity.class)));
        TextView aut = navBtn("الأتمتة", "نوّم واقفل · تنبيهات · تقرير");
        aut.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        nav.addView(mon, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.setMarginStart(dp(12));
        nav.addView(aut, np);
        root.addView(nav, lp(-1, -2, 12));
        TextView drain = navBtn("الأكثر استنزاف", "تطبيقات · خدمات النظام · اتصالات · بالنسبة المئوية");
        drain.setOnClickListener(v -> startActivity(new Intent(this, DrainActivity.class)));
        root.addView(drain, lp(-1, -2, 12));
        TextView health = navBtn("صحة البطارية", "النسبة الحقيقية · السعة · دورات الشحن");
        health.setOnClickListener(v -> startActivity(new Intent(this, HealthActivity.class)));
        root.addView(health, lp(-1, -2, 12));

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
        TextView a = shortcutBtn("إضافة «نوّم الآن»");
        TextView b = shortcutBtn("إضافة «أيقظ الكل»");
        a.setOnClickListener(v -> pin("freeze", "نوّم الآن", R.drawable.ic_freeze, QuickActivity.FREEZE));
        b.setOnClickListener(v -> pin("wake", "أيقظ الكل", R.drawable.ic_wake, QuickActivity.WAKE));
        r.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, dp(46), 1);
        pb.setMarginStart(dp(10));
        r.addView(b, pb);
        f.addView(r, lp(-1, -2, 10));
        TextView credit = Ui.text(this, "سُبات داخل إدارة · بلا تصحيح لاسلكي · تطوير م. عماد بكار", 11.5f, Ui.reg, Ui.OFF);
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
    private final java.util.concurrent.atomic.AtomicBoolean listBusy = new java.util.concurrent.atomic.AtomicBoolean();

    private void refresh() {
        renderSetup();
        if (!listBusy.compareAndSet(false, true)) return;
        bg.execute(() -> {
            try {
                Engine.diag = "جارِ جلب القائمة…";
                ui.post(this::render);
                List<Engine.App> apps;
                try { apps = Engine.apps(this); }
                catch (Throwable t) { apps = new ArrayList<>(); Engine.diag = "تعذر جلب القائمة: " + t; }
                final List<Engine.App> fa = apps;
                ui.post(() -> {
                    if (isFinishing()) return;
                    sortApps(fa);
                    all.clear();
                    all.addAll(fa);
                    renderSetup();
                    filter();
                });
            } finally {
                listBusy.set(false);
            }
        });
    }

    private static void sortApps(List<Engine.App> apps) {
        apps.sort((x, y) -> {
            int c = Long.compare(y.bg, x.bg);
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
            // «الأكثر شغلًا»: بالشغل الفعلي (تصحيات ونت في الخلفية)، مش بطول بقاء الخدمة
            if (listTab == 2 && a.busy <= 0) continue;
            shown.add(a);
        }
        if (listTab == 0) shown.sort((x, y) -> x.label.compareToIgnoreCase(y.label));
        else shown.sort((x, y) -> {
            int c = listTab == 2 ? Double.compare(y.busy, x.busy) : Long.compare(y.bg, x.bg);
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
            if (p.isEmpty()) toast("لا يوجد تطبيق نائم");
            else act(p, false);
        } else if (listTab == 1) {
            act(new ArrayList<>(Engine.selected(this)), true);
        } else {
            List<String> p = topDrainers();
            if (p.isEmpty()) toast("لا توجد تطبيقات نشطة تعمل في الخلفية");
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

    static void openUsageAccess(Context c) {
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS,
                    android.net.Uri.parse("package:" + c.getPackageName())));
        } catch (RuntimeException e) {
            try { c.startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (RuntimeException ignored) { }
        }
    }

    private void restrictedHelp() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("الخيار رمادي ولا يتفعّل؟")
                .setMessage("يقفل أندرويد إذن «إمكانية الوصول» للتطبيقات المثبّتة من خارج المتجر. جرّب تفعيله مرة، ثم افتح معلومات التطبيق ← النقاط الثلاث ⋮ ← «السماح بالإعدادات المقيّدة»، ثم عُد وفعّله.")
                .setPositiveButton("فتح معلومات إدارة", (d, w) -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton("إغلاق", null).show();
    }

    private void renderSetup() {
        setupCard.removeAllViews();
        boolean hand = Engine.ready(), ua = Engine.usageAccess(this);
        int frozen = 0;
        for (Engine.App a : all) if (a.frozen) frozen++;
        if (hand && ua) { status.setText("جاهز · بلا تصحيح لاسلكي"); status.setTextColor(Ui.GREEN); }
        else { status.setText(hand ? "ينقصه إذن بيانات الاستخدام" : "الموصّل غير مفعّل"); status.setTextColor(Ui.RED); }
        boolean show = !hand || !ua || frozen > 0;
        setupCard.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;

        if (!hand || !ua) {
            setupCard.addView(Ui.text(this, "إعداد لمرة واحدة — بدون خيارات المطوّر", 16, Ui.bold, Ui.TEXT));
            setupCard.addView(Ui.text(this, "التنويم لا يستخدم التصحيح اللاسلكي. يحتاج إذنين من الإعدادات فقط:", 13.5f, Ui.reg, Ui.MUTED), lp(-1, -2, 8));
            if (!hand) {
                setupCard.addView(Ui.text(this, "١. «إدارة» في إمكانية الوصول (نفس الإذن الذي يقفل الخطوط): هي التي تضغط «فرض الإيقاف» على التطبيقات التي تختارها.", 13.5f, Ui.reg, Ui.TEXT), lp(-1, -2, 10));
                TextView go = goldBtn("تفعيل الموصّل");
                go.setOnClickListener(v -> { toast("اختر «إدارة» وفعّلها"); Hand.openSettings(this); });
                setupCard.addView(go, lp(-1, dp(46), 10));
                TextView locked = lineBtn("الخيار رمادي ولا يتفعّل؟");
                locked.setOnClickListener(v -> restrictedHelp());
                setupCard.addView(locked, lp(-1, dp(42), 8));
            }
            if (!ua) {
                setupCard.addView(Ui.text(this, (hand ? "١" : "٢") + ". «الوصول لبيانات الاستخدام»: ليعرف ما يعمل في الخلفية.", 13.5f, Ui.reg, Ui.TEXT), lp(-1, -2, 12));
                TextView go2 = goldBtn("فتح الإذن");
                go2.setOnClickListener(v -> openUsageAccess(this));
                setupCard.addView(go2, lp(-1, dp(46), 10));
            }
        }
        if (frozen > 0) {
            setupCard.addView(Ui.text(this, frozen + " تطبيق مجمّد من النسخة القديمة", 16, Ui.bold, Ui.TEXT), lp(-1, -2, hand && ua ? 0 : 18));
            setupCard.addView(Ui.text(this, "جُمّدت هذه بالتصحيح اللاسلكي. من تبويب «الساكنة» اضغط «أيقظ الكل» وسيحاول الموصّل تمكينها. إن لم يتمكّن تطبيق، فمكّنه من الإعدادات ← التطبيقات ← اسمه ← تمكين.", 13.5f, Ui.reg, Ui.MUTED), lp(-1, -2, 8));
        }
    }

    private void render() {
        note.setText("التنويم = «فرض الإيقاف» من صفحة التطبيق: يتوقف كليًا ولا يعمل في الخلفية ولا تصل إشعاراته حتى تفتحه أنت. تبقى أيقونته.");

        int sel = 0, sleeping = 0, drainers = 0;
        for (Engine.App a : all) { if (a.selected && !dormant(a)) sel++; if (dormant(a)) sleeping++; if (a.bg > 0) drainers++; }
        String[] tn = {"الساكنة", "النشطة", "الأكثر شغلًا"};
        String[] tc = {String.valueOf(sleeping), String.valueOf(all.size() - sleeping), drainers == 0 ? "—" : "أعلى " + Math.min(10, drainers)};
        for (int i = 0; i < 3; i++) {
            boolean on = i == listTab;
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(tn[i] + "\n" + tc[i]);
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.8f), tn[i].length() + 1, sb.length(), 0);
            tabViews[i].setText(sb);
            tabViews[i].setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
            tabViews[i].setTextColor(on ? Ui.INK : Ui.MUTED);
        }
        String verb = "نوّم";
        if (busy) mainBtn.setText("جارٍ التنفيذ…");
        else if (listTab == 0) mainBtn.setText(sleeping == 0 ? "لا يوجد تطبيق نائم" : "أيقظ الكل (" + sleeping + ")");
        else if (listTab == 1) mainBtn.setText(sel == 0 ? "اختر تطبيقات من القائمة" : verb + " المختارة (" + sel + ")");
        else { int n = topDrainers().size(); mainBtn.setText(n == 0 ? "لا توجد قراءة بعد" : verb + " أعلى " + n); }
        statFrozen.setText(String.valueOf(sleeping));
        long tot = appsTotal();
        statUsage.setText(Engine.usageAccess(this) ? (tot > 0 ? MonitorActivity.duration(tot) : "—") : "—");
        statUsageSub.setText(Engine.usageAccess(this) ? "مجموع وقت الخلفية لتطبيقاتك" : "يحتاج إذن بيانات الاستخدام");
        listTitle.setText(listTab == 0 ? "نائمة — لا تعمل في الخلفية · المس «فتح» لفتحها"
                : listTab == 1 ? "نشطة (" + shown.size() + ") · اختر ونوّم"
                : "مرتّبة من الأكثر شغلًا في الخلفية آخر 24 ساعة");
        selAll.setVisibility(listTab == 1 ? View.VISIBLE : View.GONE);
        boolean allSel = !shown.isEmpty();
        for (Engine.App a : shown) if (!a.selected) { allSel = false; break; }
        selAll.setText(allSel ? "إلغاء الكل" : "اختيار الكل");
        diag.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        diag.setText("تشخيص (اضغط للنسخ)\n" + Engine.diag);
        neverSet = Engine.never(this);
        adapter.notifyDataSetChanged();
    }

    private long appsTotal() {
        long t = 0;
        for (Engine.App a : all) if (a.bg > 0) t += a.bg;
        return t;
    }

    private double maxBusy() {
        double m = 0;
        for (Engine.App a : all) m = Math.max(m, a.busy);
        return m;
    }

    private long maxBg() {
        long m = 0;
        for (Engine.App a : all) m = Math.max(m, a.bg);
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
        if (on && !Engine.ready()) { toast("فعّل «إدارة» في إمكانية الوصول أولًا"); return; }
        if (on && pkgs.isEmpty()) { toast("اختر تطبيقًا واحدًا على الأقل"); return; }
        busy = true;
        Ui.buzz(this, true);
        render();
        bg.execute(() -> {
            String msg;
            try { msg = Engine.say(Engine.apply(this, pkgs, on, false, true), on); }
            catch (Throwable e) { msg = "تعذر التنفيذ: " + e.getMessage(); }
            final String m = msg;
            ui.post(() -> { busy = false; toast(m); refresh(); });
        });
    }

    private void menu(Engine.App a) {
        boolean nv = Engine.never(this).contains(a.pkg);
        String[] items = {"فتح", "نوّم الآن", a.frozen ? "تمكين (فك تجميد قديم)" : "إيقاظ",
                nv ? "إلغاء الاستثناء (يسمح بتنويمه)" : "لا يُنوَّم أبدًا (استثناء)", "صفحة التطبيق في الإعدادات"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(a.label)
                .setItems(items, (d, w) -> {
                    List<String> one = new ArrayList<>();
                    one.add(a.pkg);
                    if (w == 0) open(a);
                    else if (w == 1) act(one, true);
                    else if (w == 2) act(one, false);
                    else if (w == 3) {
                        Set<String> s2 = Engine.never(this);
                        if (nv) s2.remove(a.pkg); else { s2.add(a.pkg); a.selected = false; saveSel(); }
                        Engine.setNever(this, s2);
                        toast(nv ? "أُلغي الاستثناء" : a.label + " لن يُنوَّم أبدًا");
                        render();
                    } else startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", a.pkg, null)));
                }).show();
    }

    /** فتح التطبيق: النائم ينفتح عادي ويصحى، والمجمّد القديم يحتاج تمكين أولًا. */
    private void open(Engine.App a) {
        if (a.frozen) { act(java.util.Collections.singletonList(a.pkg), false); return; }
        Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
        if (i != null) startActivity(i);
        else toast("هذا التطبيق ليست له واجهة تُفتح");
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
            name = ly.emad.roam.Txt.name(Ui.text(c, "", 15.5f, Ui.bold, Ui.TEXT));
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
                if (dormant(app)) open(app);
                else act(java.util.Collections.singletonList(app.pkg), true);
            });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
            op.setMarginEnd(dp(10));
            root.addView(open, op);

            check = Ui.text(c, "", 16, Ui.bold, Ui.INK);
            check.setGravity(Gravity.CENTER);
            root.addView(check, new LinearLayout.LayoutParams(dp(30), dp(30)));

            root.setOnClickListener(v -> { if (listTab == 1) toggle(app); else if (listTab == 0) open(app); });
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
            else if (listTab == 2 && !exc) { open.setText("نوّمه"); open.setVisibility(View.VISIBLE); }
            else open.setVisibility(View.GONE);
            check.setVisibility(listTab == 1 ? View.VISIBLE : View.GONE);
            if (neverSet.contains(a.pkg)) { badge.setText("مستثنى"); badge.setTextColor(Ui.GREEN); badge.setBackground(Ui.round(root.getContext(), 0x223DDC97, Ui.GREEN, 0.6f, 10)); }
            else if (a.frozen) { badge.setText("مجمّد قديم"); badge.setTextColor(0xFF85B7EB); badge.setBackground(Ui.round(root.getContext(), 0x2285B7EB, 0, 0, 10)); }
            else if (a.slept) { badge.setText("نائم"); badge.setTextColor(Ui.GOLD1); badge.setBackground(Ui.round(root.getContext(), 0x22C79A3E, 0, 0, 10)); }
            else { badge.setText("نشط"); badge.setTextColor(Ui.GREEN); badge.setBackground(Ui.round(root.getContext(), 0x223DDC97, 0, 0, 10)); }
            if (a.bg < 0) mah.setText("النشاط: يحتاج إذن بيانات الاستخدام");
            else if (a.bg == 0 && listTab != 2) mah.setText("لم يعمل في الخلفية آخر 24 ساعة");
            else if (listTab == 2) {
                Meter.Stat st = new Meter.Stat(); st.startsOff = a.startsOff;
                String bt = Drain.busyText(st, a.bgBytes);
                mah.setText(bt + (a.bg > 0 ? (bt.isEmpty() ? "" : " · ") + "موجود في الخلفية " + MonitorActivity.duration(a.bg) : ""));
            }
            else mah.setText("موجود في الخلفية " + MonitorActivity.duration(a.bg) + " · منها " + MonitorActivity.duration(a.bgOff) + " والشاشة مطفأة");
            final float frac;
            if (listTab == 2) { double mb = maxBusy(); frac = (float) (mb > 0 ? a.busy / mb : 0); }
            else { long max = maxBg(); frac = (float) (max > 0 && a.bg > 0 ? (double) a.bg / max : 0); }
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
