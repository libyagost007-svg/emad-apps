package ly.emad.sada;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

public class MainActivity extends AppCompatActivity {

    private Store store;
    private androidx.viewpager2.widget.ViewPager2 pager;
    private PagerAdapter pagerAdapter;
    private List<Integer> tabs = new java.util.ArrayList<>();
    private TextView bannerSub, bannerState, ringBar;
    private boolean unlocked;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        store.migrateV80();
        new Thread(() -> { try { store.cleanup(); } catch (Throwable ignore) {} }).start();
        Transcripts.checkCrashMark(this);
        setContentView(R.layout.activity_main);

        bannerSub = findViewById(R.id.bannerSub);
        bannerState = findViewById(R.id.bannerState);
        ringBar = findViewById(R.id.ringBar);
        ringBar.setOnClickListener(v -> { store.setShowRings(!store.showRings()); refreshChips(); apply(); });
        pager = findViewById(R.id.pager);
        pager.setOffscreenPageLimit(1);
        pager.registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int pos) {
                if (pos < 0 || pos >= tabs.size()) return;
                filter = tabs.get(pos);
                refreshChips();
                showChip(pos);
                if (!query.isEmpty()) apply();
            }
        });
        setupTabs();

        android.widget.EditText search = findViewById(R.id.search);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { query = s.toString().trim(); apply(); }
            public void afterTextChanged(android.text.Editable s) {}
        });

        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.banner).setOnClickListener(v -> {
            if (CallConnectorService.isEnabled(this) && !Contacts.allowed(this)) askContacts(); else showSetup();
        });

        requestRuntimePermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        CubeTalk.onScreen = true;
        if (store.biometricLock() && !unlocked && canBiometric()) {
            promptBiometric();
        } else {
            unlocked = true;
            maybeStartService();
            if (!store.visibleTabs().equals(tabs)) setupTabs();
            simMode = store.simShow();
            refresh();
            maybePromptConnector();
        }
    }

    private boolean connectorPrompted;
    private AlertDialog connectorDialog;
    /** تنبيه لتفعيل خدمة الإتاحة «الموصّل» — ضرورية ليلتقط التسجيل صوت المكالمة. */
    private void maybePromptConnector() {
        if (CallConnectorService.isEnabled(this)) {
            if (connectorDialog != null && connectorDialog.isShowing()) connectorDialog.dismiss();
            return;
        }
        if (connectorPrompted) return;
        connectorPrompted = true;
        connectorDialog = new AlertDialog.Builder(this)
                .setTitle("تفعيل التقاط صوت المكالمة")
                .setMessage("ليسجّل «صدى» مكالمات الخط، فعّل خدمة «الموصّل» (نفس طريقة كيوب وACR):\n\n1) إذا طلعتلك «إعداد مقيّد»: معلومات التطبيق ← ⋮ فوق ← السماح بالإعدادات المقيدة.\n2) الإعدادات ← إمكانية الوصول ← التطبيقات المثبتة ← صدى ← تشغيل.\n\nبدونها أندرويد يكتم تسجيل مكالمات الخط.")
                .setNeutralButton("معلومات التطبيق", (d, w) -> {
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); }
                    catch (Throwable ignore) {}
                })
                .setPositiveButton("فتح الإعدادات", (d, w) -> {
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Throwable ignore) {}
                })
                .setNegativeButton("لاحقًا", null)
                .show();
    }

    private void maybeStartService() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            MicService.start(this);
        }
    }

    private List<Rec> allData = new java.util.ArrayList<>();
    private int filter = -1;   // أول ما تنفتح: أول تبويب في ترتيبك
    private String query = "";
    private int simMode = Sims.SHOW_BOTH;

    static boolean inTab(Rec r, int i) { return Tabs.inTab(r, i); }

    private boolean shows(Rec r, int i) { return Tabs.shows(r, i, store.showRings()); }

    /** نص التبويب مع عدد تسجيلاته بخط أصغر (الرنين المخفي ما ينحسبش). */
    private CharSequence chipText(int tab) {
        if (allData == null || allData.isEmpty()) return Tabs.NAMES[tab];
        int n = 0;
        for (Rec r : allData) if (shows(r, tab)) n++;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(Tabs.NAMES[tab]);
        int st = b.length();
        b.append(" ").append(String.valueOf(n));
        b.setSpan(new android.text.style.RelativeSizeSpan(0.82f), st, b.length(), 0);
        return b;
    }

    /** التبويبات حسب ترتيبك (الإعدادات > ترتيب التبويبات)، وصفحة لكل وحدة تتنقل بينهم بالمسح. */
    private void setupTabs() {
        int keep = filter;
        tabs = store.visibleTabs();
        android.widget.LinearLayout row = findViewById(R.id.filters);
        row.removeAllViews();
        for (int pos = 0; pos < tabs.size(); pos++) {
            final int p = pos, tab = tabs.get(pos);
            android.widget.TextView chip = new android.widget.TextView(this);
            chip.setText(chipText(tab));
            chip.setTextSize(14);
            int pad = (int) (12 * getResources().getDisplayMetrics().density);
            chip.setPadding(pad, pad / 2, pad, pad / 2);
            chip.setTag(tab);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd((int) (8 * getResources().getDisplayMetrics().density));
            chip.setLayoutParams(lp);
            // الضغط على التبويب ينقل على طول (المسح هو اللي فيه حركة)
            chip.setOnClickListener(v -> pager.setCurrentItem(p, false));
            // ضغط مستمر على التبويب واسحبه يمين ولا يسار: الترتيب يتبدل وينحفظ
            chip.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                v.setAlpha(0.35f);
                v.startDragAndDrop(null, new View.DragShadowBuilder(v), v, 0);
                return true;
            });
            chip.setOnDragListener(this::onChipDrag);
            row.addView(chip);
        }
        int start = Math.max(0, tabs.indexOf(keep));
        filter = tabs.get(start);
        pagerAdapter = new PagerAdapter();
        pager.setAdapter(pagerAdapter);
        pager.setCurrentItem(start, false);
        refreshChips();
    }

    /** السحب بعد الضغط المستمر: التبويب ينقل مكان اللي تحته، والصف يتمرر لو وصلت للحافة. */
    private boolean onChipDrag(View v, android.view.DragEvent e) {
        android.widget.LinearLayout row = findViewById(R.id.filters);
        android.widget.HorizontalScrollView box = findViewById(R.id.filtersBox);
        Object dragged = e.getLocalState();
        if (!(dragged instanceof View) || row == null) return false;
        View d = (View) dragged;
        switch (e.getAction()) {
            case android.view.DragEvent.ACTION_DRAG_STARTED:
                return true;
            case android.view.DragEvent.ACTION_DRAG_ENTERED:
                if (v != d) {
                    int to = row.indexOfChild(v);
                    row.removeView(d);
                    row.addView(d, to);
                }
                return true;
            case android.view.DragEvent.ACTION_DRAG_LOCATION:
                if (box != null) {
                    float x = v.getLeft() + e.getX() - box.getScrollX();
                    int edge = (int) (48 * getResources().getDisplayMetrics().density);
                    if (x < edge) box.smoothScrollBy(-40, 0);
                    else if (x > box.getWidth() - edge) box.smoothScrollBy(40, 0);
                }
                return true;
            case android.view.DragEvent.ACTION_DROP:
                return true;
            case android.view.DragEvent.ACTION_DRAG_ENDED:
                if (v == d) {
                    d.setAlpha(1f);
                    List<Integer> now = new java.util.ArrayList<>();
                    for (int i = 0; i < row.getChildCount(); i++) now.add((Integer) row.getChildAt(i).getTag());
                    if (!now.equals(tabs)) {
                        store.setTabOrder(Tabs.withVisibleOrder(store.tabOrder(), store.hiddenTabs(), now));
                        Diag.log(this, "تبويبات", "ترتيب جديد بالسحب: " + Tabs.joinOrder(store.tabOrder()));
                        ui.post(this::setupTabs);
                    }
                }
                return true;
        }
        return true;
    }

    /** داخل «تطبيقات»: تطبيق واحد (null = كلهم). */
    private String appFilter = null;

    /** صف التبويبات الصغار تحت «تطبيقات»: كل تطبيق عنده تسجيل، بأيقونته الحقيقية وعدده. */
    private void refreshAppChips() {
        android.widget.HorizontalScrollView box = findViewById(R.id.appFiltersBox);
        android.widget.LinearLayout row = findViewById(R.id.appFilters);
        if (box == null || row == null) return;
        if (filter != 5) { box.setVisibility(View.GONE); return; }
        java.util.LinkedHashMap<String, Integer> counts = new java.util.LinkedHashMap<>();
        int total = 0;
        for (Rec r : allData) {
            if (!shows(r, 5)) continue;
            String k = Kind.label(r);
            counts.put(k, (counts.containsKey(k) ? counts.get(k) : 0) + 1);
            total++;
        }
        java.util.List<java.util.Map.Entry<String, Integer>> apps = new java.util.ArrayList<>(counts.entrySet());
        java.util.Collections.sort(apps, (a, b) -> b.getValue() - a.getValue());
        if (appFilter != null && !counts.containsKey(appFilter)) appFilter = null;
        row.removeAllViews();
        float dn = getResources().getDisplayMetrics().density;
        addAppChip(row, null, "الكل " + total, null, dn);
        for (java.util.Map.Entry<String, Integer> e : apps)
            addAppChip(row, e.getKey(), e.getKey() + " " + e.getValue(), Kind.iconFor(this, e.getKey()), dn);
        box.setVisibility(apps.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void addAppChip(android.widget.LinearLayout row, String app, String text, android.graphics.drawable.Drawable icon, float dn) {
        android.widget.TextView t = new android.widget.TextView(this);
        t.setText(text);
        t.setTextSize(13);
        int pad = (int) (10 * dn);
        t.setPadding(pad, (int) (5 * dn), pad, (int) (5 * dn));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (icon != null) {
            int sz = (int) (18 * dn);
            icon.setBounds(0, 0, sz, sz);
            t.setCompoundDrawablesRelative(icon, null, null, null);
            t.setCompoundDrawablePadding((int) (6 * dn));
        }
        boolean on = app == null ? appFilter == null : app.equals(appFilter);
        t.setBackgroundResource(R.drawable.bg_pill_gold);
        t.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, on ? R.color.gold_soft : R.color.card)));
        t.setTextColor(ContextCompat.getColor(this, on ? R.color.bg : R.color.sub));
        t.setContentDescription("app-chip:" + (app == null ? "all" : app));
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd((int) (6 * dn));
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> { appFilter = app; refreshAppChips(); apply(); });
        row.addView(t);
    }

    private void refreshChips() {
        android.widget.LinearLayout row = findViewById(R.id.filters);
        for (int i = 0; i < row.getChildCount() && i < tabs.size(); i++) {
            android.widget.TextView t = (android.widget.TextView) row.getChildAt(i);
            t.setText(chipText(tabs.get(i)));
            styleChip(t, tabs.get(i) == filter);
        }
        refreshAppChips();
        refreshRingBar();
    }

    /** يجيب التبويب المختار لقدام العين في الشريط (بعد ما يتقاس، وإلا في العربي يروح للطرف الثاني). */
    private void showChip(int pos) {
        final View chip = ((android.widget.LinearLayout) findViewById(R.id.filters)).getChildAt(pos);
        if (chip == null) return;
        final android.widget.HorizontalScrollView box = findViewById(R.id.filtersBox);
        // نحسبوا المكان بأيدينا: requestRectangleOnScreen في الواجهة العربية يرمي الشريط للطرف الثاني
        chip.post(() -> {
            if (chip.getWidth() == 0 || box.getWidth() == 0) return;
            int x = box.getPaddingLeft() + chip.getLeft() - (box.getWidth() - chip.getWidth()) / 2;
            box.smoothScrollTo(Math.max(0, x), 0);
        });
    }

    /** شريط صغير: كم ملف كيوب رنين بس انخفى، وزر يعرضهم. */
    private void refreshRingBar() {
        int rings = 0;
        for (Rec r : allData) if (Tabs.isRing(r) && inTab(r, filter)) rings++;
        if (rings == 0) { ringBar.setVisibility(View.GONE); return; }
        ringBar.setVisibility(View.VISIBLE);
        ringBar.setText(store.showRings()
                ? "تعرض حتى " + rings + " ملف كيوب رنين بس (ما ردّوش) · اضغط لإخفائهم"
                : "خفّيت " + rings + " ملف كيوب رنين بس (ما ردّوش) · اعرض الكل");
    }

    private void styleChip(android.widget.TextView t, boolean on) {
        t.setContentDescription(on ? "tab-on" : null);
        t.setBackgroundResource(R.drawable.bg_pill_gold);
        t.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, on ? R.color.gold : R.color.card)));
        t.setTextColor(ContextCompat.getColor(this, on ? R.color.bg : R.color.ink));
    }

    /** تسجيلات صدى (من الفهرس) + ملفات كيوب/سامسونج من آخر قراءة، الأحدث فوق. */
    private List<Rec> quickList() {
        List<Rec> quick = new java.util.ArrayList<>(store.all());
        List<Rec> prev = lastData;
        if (prev != null) for (Rec r : prev) if (r.external) quick.add(r);
        java.util.Collections.sort(quick, (a, b) -> Long.compare(b.time, a.time));
        return quick;
    }

    // تسجيل جديد انحفظ والشاشة مفتوحة: نعرضوه على طول (نجمعوا التغييرات اللي في نفس اللحظة)
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable live = () -> new Thread(() -> {
        List<Rec> q = quickList();
        namesCached(q);
        post(q);
    }, "sada-live").start();

    @Override
    protected void onPause() {
        super.onPause();
        CubeTalk.onScreen = false;
        Store.listener = null;
        ui.removeCallbacks(live);
    }

    private void refresh() {
        updateBanner();
        Store.listener = () -> { ui.removeCallbacks(live); ui.postDelayed(live, 120); };
        new Thread(() -> {
            // 1) على طول: القائمة تبان بالأسماء اللي نعرفوها، قبل أي قراءة لجهات الاتصال
            // (قبل 1.02: الأسماء كانت تتجاب قبل العرض، ولما جهات الاتصال تتبدل بعد كل مكالمة
            // كانت تاخذ ثواني مع ملفات كيوب اللي اسمها رقم، فالتسجيل الجديد يتأخر يبان)
            long t0 = android.os.SystemClock.uptimeMillis();
            List<Rec> quick = quickList();
            List<Rec> prev = lastData;
            namesCached(quick);
            post(quick);
            Diag.log(MainActivity.this, "مكتبة", "القائمة بانت في " + (android.os.SystemClock.uptimeMillis() - t0) + " مل (" + quick.size() + " تسجيل)");
            long t1 = android.os.SystemClock.uptimeMillis();
            int slow = names(quick);
            post(quick);
            Diag.log(MainActivity.this, "اسم", "الأسماء جت بعد العرض في " + (android.os.SystemClock.uptimeMillis() - t1) + " مل (" + slow + " بحث بطيء)");
            if (!oldFixed) {
                oldFixed = true;
                try { CallWatch.backfillOld(MainActivity.this, store); } catch (Throwable ignore) {}
                try { if (CallWatch.backfillSims(MainActivity.this, store) > 0) { quick = new java.util.ArrayList<>(store.all()); if (prev != null) for (Rec r : prev) if (r.external) quick.add(r); java.util.Collections.sort(quick, (a, b) -> Long.compare(b.time, a.time)); names(quick); post(quick); } } catch (Throwable ignore) {}
                try { fixOwnNames(); } catch (Throwable ignore) {}
                store.syncAllLater();
            }
            Sims.forAccount(MainActivity.this, "warm");
            // 2) قراءة المجلدات الخارجية (وحدة بس في نفس الوقت)، وبعدها المدد الناقصة في الخلفية
            if (!scanning.compareAndSet(false, true)) return;
            try {
                long t = android.os.SystemClock.uptimeMillis();
                final List<Rec> data = store.merged();
                names(data);
                CubeTalk.apply(MainActivity.this, data);
                lastData = data;
                post(data);
                Diag.log(MainActivity.this, "مكتبة", "القراءة كاملة: " + data.size() + " تسجيل في " + (android.os.SystemClock.uptimeMillis() - t) + " مل");
                // ملفات كيوب: نفحصوا اللي فيها حديث واللي رنين بس (مرة وحدة لكل ملف، الأحدث أولاً) في خيط بروحه
                final Context app = getApplicationContext();
                new Thread(() -> CubeTalk.fill(app, data, 20 * 60_000L, () -> {
                    List<Rec> d = lastData;
                    if (d == null) return;
                    CubeTalk.apply(app, d);
                    post(d);
                }), "sada-cube-talk").start();
                if (ExtDurations.fill(MainActivity.this, data, 180_000) > 0) post(data);
            } catch (Throwable e) {
                Diag.log(MainActivity.this, "مكتبة", "القراءة وقفت: " + e.getClass().getSimpleName());
            } finally {
                scanning.set(false);
            }
        }).start();
    }

    private static volatile List<Rec> lastData;
    private static final java.util.concurrent.atomic.AtomicBoolean scanning = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.Map<String, String> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    private static int namesVersion = -1;

    /** الاسم اللي على التسجيل رقم بس، ولا كلمة عامة («مكالمة»، «مكالمة واتساب»)، ولا فاضي؟ */
    static boolean needsName(Rec r) {
        if (r.number == null || r.number.isEmpty()) return false;
        return !Names.realName(r);
    }

    /** اسم الجهة من جهات الاتصال لأي تسجيل اسمه رقم أو عام، في كل التبويبات (صدى وكيوب وسامسونج والقديم). */
    /** الأسماء من الذاكرة بس، بدون أي قراءة: للعرض الفوري. */
    private static void namesCached(List<Rec> data) {
        for (Rec r : data) {
            if (!needsName(r)) continue;
            String nm = NAMES.get(Phone.key(r.number));
            if (nm != null && !nm.isEmpty()) r.name = nm;
        }
    }

    // أرقام سألنا عليها أندرويد (البحث البطيء) مرة: ما نعاودوش لكل رقم بعد كل مكالمة
    private static final java.util.Set<String> SLOW_TRIED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static boolean namesAllowed;

    /** يرجّع كم رقم احتاج البحث البطيء. */
    private int names(List<Rec> data) {
        int v = Contacts.version(MainActivity.this);
        boolean ok = Contacts.allowed(MainActivity.this);
        if (ok != namesAllowed) { SLOW_TRIED.clear(); namesAllowed = ok; }
        if (v != namesVersion) { NAMES.clear(); namesVersion = v; }   // الإذن تعطى أو جهات الاتصال تغيرت
        int slow = 0;
        for (Rec r : data) {
            if (!needsName(r)) continue;
            String k = Phone.key(r.number);
            String nm = NAMES.get(k);
            if (nm == null) {
                nm = Contacts.lookupIndex(MainActivity.this, r.number);
                if (nm == null && SLOW_TRIED.add(k)) { nm = Contacts.lookup(MainActivity.this, r.number); slow++; }
                NAMES.put(k, nm == null ? "" : nm);
            }
            if (nm != null && !nm.isEmpty()) r.name = nm;
        }
        return slow;
    }

    /** تسجيلات صدى نفسها اللي انحفظت بلا اسم: نكتبوا الاسم فيها (وفي اسم نسخة الكمبيوتر). */
    private void fixOwnNames() {
        int n = 0;
        for (Rec r : store.all()) {
            if (r.external || !needsName(r)) continue;
            String nm = Contacts.lookup(MainActivity.this, r.number);
            if (nm != null && !nm.isEmpty() && store.setCaller(r.file, null, nm)) n++;
        }
        if (n > 0) Diag.log(MainActivity.this, "اسم", "حطّيت اسم جهة الاتصال على " + n + " تسجيل قديم");
    }

    private void post(List<Rec> data) {
        final List<Rec> d = new java.util.ArrayList<>(data);
        runOnUiThread(() -> { if (isFinishing()) return; allData = d; refreshChips(); apply(); updateBanner(); });
    }

    private static boolean oldFixed;
    private int searchSeq;

    /** يعرض البيانات في الصفحات المفتوحة (الحالية واللي جنبها). */
    private void apply() {
        if (pagerAdapter == null) return;
        for (PageVH h : pagerAdapter.bound) h.bind();
    }

    private List<Rec> filtered(int tab) {
        List<Rec> out = new java.util.ArrayList<>();
        for (Rec r : allData) {
            if (!shows(r, tab)) continue;
            if (tab == 5 && appFilter != null && !appFilter.equals(Kind.label(r))) continue;
            out.add(r);
        }
        return out;
    }

    /** صفحة لكل تبويب: قائمة + رسالة فاضية. */
    private class PagerAdapter extends RecyclerView.Adapter<PageVH> {
        final java.util.Set<PageVH> bound = new java.util.HashSet<>();
        @NonNull @Override public PageVH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            View v = LayoutInflater.from(p.getContext()).inflate(R.layout.page_list, p, false);
            return new PageVH(v);
        }
        @Override public void onBindViewHolder(@NonNull PageVH h, int pos) {
            h.tab = tabs.get(pos);
            bound.add(h);
            h.bind();
        }
        @Override public void onViewRecycled(@NonNull PageVH h) { bound.remove(h); }
        @Override public int getItemCount() { return tabs.size(); }
    }

    private class PageVH extends RecyclerView.ViewHolder {
        final RecyclerView list;
        final TextView empty;
        final Adapter adapter = new Adapter(new java.util.ArrayList<>());
        int tab;
        int searchSeq;
        PageVH(View v) {
            super(v);
            list = v.findViewById(R.id.list);
            empty = v.findViewById(R.id.empty);
            list.setLayoutManager(new LinearLayoutManager(MainActivity.this));
            list.setAdapter(adapter);
        }

        void bind() {
            final List<Rec> pool = filtered(tab);
            if (!query.isEmpty() && tab == filter) {
                final int seq = ++searchSeq;
                final String q0 = query;
                new Thread(() -> {
                    final List<Transcripts.Hit> hits = Transcripts.search(MainActivity.this, pool, q0);
                    runOnUiThread(() -> { if (seq == searchSeq) show(hits); });
                }).start();
                return;
            }
            searchSeq++;
            List<Transcripts.Hit> hits = new java.util.ArrayList<>();
            for (Rec r : pool) hits.add(Transcripts.plain(r));
            show(hits);
        }

        void show(List<Transcripts.Hit> out) {
            adapter.setData(out);
            boolean em = out.isEmpty();
            if (em) {
                empty.setOnClickListener(v -> startActivity(new Intent(MainActivity.this, SettingsActivity.class)));
                if ((tab == 2 || tab == 3) && query.isEmpty()) {
                    String who = tab == 2 ? "كيوب" : "سامسونج";
                    if (!hasFilesAccess()) {
                        empty.setText("صدى يحتاج «الوصول لكل الملفات» حتى يقرا تسجيلات " + who + ".\n\nاضغط هنا وفعّله لصدى.");
                        empty.setOnClickListener(v -> requestFilesAccess());
                    } else if (tab == 2) {
                        empty.setText("ما لقيت تسجيلات كيوب في مجلده المعتاد.\n\nلو كيوب يحفظ في مجلد ثاني، اضغط هنا واختاره من «مجلد تسجيلات كيوب».");
                    } else {
                        empty.setText("ما لقيت تسجيلات سامسونج في مجلد Recordings/Call.");
                    }
                } else {
                    empty.setText(allData.isEmpty()
                            ? "لا توجد تسجيلات بعد.\n\nمكالمات الخط والتطبيقات يسجّلها صدى تلقائيًا."
                            : "لا نتائج مطابقة.");
                }
            }
            empty.setVisibility(em ? View.VISIBLE : View.GONE);
            list.setVisibility(em ? View.GONE : View.VISIBLE);
        }
    }

    private void updateBanner() {
        boolean mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean notif = isNotifEnabled();
        String[] fmt = {"Opus", "AMR-WB", "AMR-NB", "AAC"};
        boolean conn = CallConnectorService.isEnabled(this);
        boolean calls = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        boolean contacts = Contacts.allowed(this);
        if (mic && (!conn || !calls || !contacts)) {
            bannerState.setText("● ناقص خطوة");
            bannerState.setTextColor(ContextCompat.getColor(this, R.color.gold_soft));
            bannerSub.setText(!conn ? "«الموصّل» مطفي: صوت الطرف الثاني في الخط ما يتسجّلش · اضغط"
                    : !contacts ? "إذن جهات الاتصال مقفول: الأسماء ما تبانش · اضغط"
                    : "إذن سجل المكالمات ناقص: الرنين ما يتقصّش · اضغط");
        } else if (mic) {
            bannerState.setText("● يعمل");
            bannerState.setTextColor(ContextCompat.getColor(this, R.color.green));
            bannerSub.setText("الخط" + (notif ? " + التطبيقات" : "") + " · " + fmt[store.format()] + " · جودة عالية");
        } else {
            bannerState.setText("○ غير مُفعّل");
            bannerState.setTextColor(ContextCompat.getColor(this, R.color.sub));
            bannerSub.setText("اضغط لإكمال التفعيل");
        }
    }

    // ----- الصلاحيات والتفعيل -----
    private void requestRuntimePermissions() {
        java.util.List<String> perms = new java.util.ArrayList<>();
        perms.add(Manifest.permission.RECORD_AUDIO);
        perms.add(Manifest.permission.READ_PHONE_STATE);
        perms.add(Manifest.permission.READ_CALL_LOG);
        perms.add(Manifest.permission.READ_CONTACTS);
        perms.add(Manifest.permission.READ_PHONE_NUMBERS);
        if (android.os.Build.VERSION.SDK_INT >= 33) perms.add("android.permission.POST_NOTIFICATIONS");
        java.util.List<String> need = new java.util.ArrayList<>();
        for (String p : perms) if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) ActivityCompat.requestPermissions(this, need.toArray(new String[0]), 1);
        else maybeStartService();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        maybeStartService();
        updateBanner();
        refresh();   // الأسماء تبان على طول لما يتعطى إذن جهات الاتصال
    }

    /** إذن جهات الاتصال: نطلبوه، ولو رفضه قبل بـ«لا تسأل» نفتحوا أذونات التطبيق. */
    private void askContacts() {
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.READ_CONTACTS) || !store.contactsAsked()) {
            store.setContactsAsked();
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CONTACTS}, 3);
        } else {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); }
            catch (Throwable ignore) {}
        }
    }

    private boolean isNotifEnabled() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName());
    }

    private boolean hasFilesAccess() {
        if (android.os.Build.VERSION.SDK_INT >= 30) return android.os.Environment.isExternalStorageManager();
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void showSetup() {
        boolean mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        StringBuilder msg = new StringBuilder();
        msg.append(CallConnectorService.isEnabled(this) ? "✓ " : "• ").append("خدمة «الموصّل» في إمكانية الوصول (أساسية لمكالمات الخط، بدون خيارات مطور)\n");
        msg.append(mic ? "✓ " : "• ").append("الميكروفون (أساسي للتسجيل)\n");
        msg.append(isNotifEnabled() ? "✓ " : "• ").append("الوصول للإشعارات (لمكالمات واتساب وتيلجرام)\n");
        boolean calls = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        msg.append(calls ? "✓ " : "• ").append("سجل المكالمات (يعرف لحظة الرد ويشيل الرنين من التسجيل)\n");
        msg.append(Contacts.allowed(this) ? "✓ " : "• ").append("جهات الاتصال (اسم المتصل على كل تسجيل)\n");
        msg.append(hasFilesAccess() ? "✓ " : "• ").append("قراءة الملفات (لعرض تسجيلات كيوب وسامسونج)\n\n");
        msg.append("التسجيل يبدأ من لحظة الرد، والمكالمة اللي ما يتردّش عليها ما تنحفظش.");
        new AlertDialog.Builder(this)
                .setTitle("إكمال التفعيل")
                .setMessage(msg.toString())
                .setPositiveButton("الإشعارات (التطبيقات)", (d, w) ->
                        startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
                .setNeutralButton("قراءة الملفات", (d, w) -> requestFilesAccess())
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void requestFilesAccess() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                Intent it = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName()));
                startActivity(it);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 2);
        }
    }

    // ----- البصمة -----
    private boolean canBiometric() {
        return BiometricManager.from(this).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                == BiometricManager.BIOMETRIC_SUCCESS;
    }

    private void promptBiometric() {
        Executor ex = ContextCompat.getMainExecutor(this);
        BiometricPrompt bp = new BiometricPrompt(this, ex, new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult r) {
                unlocked = true; refresh();
            }
            @Override public void onAuthenticationError(int code, @NonNull CharSequence msg) {
                finish();
            }
        });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("صدى")
                .setSubtitle("افتح بالبصمة")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build();
        bp.authenticate(info);
    }

    // ----- القائمة -----
    private class Adapter extends RecyclerView.Adapter<VH> {
        List<Transcripts.Hit> data;
        void setData(List<Transcripts.Hit> d) { data = d; notifyDataSetChanged(); }
        final SimpleDateFormat tf = new SimpleDateFormat("hh:mm a", new Locale("ar"));
        final SimpleDateFormat df = new SimpleDateFormat("d MMM", new Locale("ar"));
        Adapter(List<Transcripts.Hit> d) { data = d; }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            View v = LayoutInflater.from(p.getContext()).inflate(R.layout.row_rec, p, false);
            return new VH(v);
        }

        @Override public void onBindViewHolder(@NonNull VH h, int i) {
            Transcripts.Hit hit = data.get(i);
            Rec r = hit.rec;
            String nm = TextUtils.isEmpty(r.name) ? (TextUtils.isEmpty(r.number) ? "مكالمة" : r.number) : r.name;
            h.name.setText(nm);
            Kind.bind(MainActivity.this, h.kind, r);
            boolean today = android.text.format.DateUtils.isToday(r.time);
            h.when.setText(today ? tf.format(r.time) : df.format(r.time));
            String kind = Kind.label(r);
            String type = Kind.typeText(r);
            android.text.SpannableStringBuilder m = new android.text.SpannableStringBuilder(type);
            m.setSpan(new android.text.style.ForegroundColorSpan(Kind.color(kind)), 0, type.length(), 0);
            m.append(" · ").append(r.incoming ? "وارد" : "صادر");
            if (!TextUtils.isEmpty(r.number) && !nm.equals(r.number)) m.append(" · ").append("\u200E").append(Phone.local(r.number)).append("\u200F");
            if (Tabs.isRing(r)) m.append(" · رنين بس");
            if (r.silent) m.append(" · بدون صوت");
            h.meta.setText(m);
            h.meta.setContentDescription("type:" + type);
            bindSim(h.sim, r);
            h.dur.setText(fmtDur(r.durationMs) + " · " + fmtSize(r.sizeBytes));
            h.star.setVisibility(r.favorite ? View.VISIBLE : View.GONE);
            if (hit.snippet != null) {
                h.snippet.setVisibility(View.VISIBLE);
                h.snippet.setText("«" + hit.snippet + "» · عند " + fmtDur(hit.ms));
            } else h.snippet.setVisibility(View.GONE);
            h.itemView.setOnClickListener(v -> {
                Intent it = new Intent(MainActivity.this, PlayerActivity.class);
                it.putExtra("file", r.file);
                if (hit.ms >= 0) it.putExtra("seekMs", hit.ms);
                startActivity(it);
            });
        }

        @Override public int getItemCount() { return data.size(); }
    }

    /** الشريحة على مكالمة الخط حسب «عرض الخط»: الأيقونة بلونها ورقم الفتحة، ورقم الخط لو معروف. */
    private void bindSim(TextView v, Rec r) {
        Sims.Info si = TextUtils.isEmpty(r.sim) ? null : Sims.forAccount(this, r.sim);
        if (si == null || simMode == Sims.SHOW_NONE) { v.setVisibility(View.GONE); return; }
        String txt = Sims.label(si, simMode);
        boolean icon = Sims.showIcon(si, simMode);
        if (txt.isEmpty() && !icon) { v.setVisibility(View.GONE); return; }
        v.setVisibility(View.VISIBLE);
        v.setText(txt);
        if (icon) {
            int sz = (int) (16 * getResources().getDisplayMetrics().density);
            android.graphics.drawable.Drawable d = Sims.icon(this, si, sz);
            d.setBounds(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
            v.setCompoundDrawablesRelative(d, null, null, null);
            v.setCompoundDrawablePadding(txt.isEmpty() ? 0 : (int) (4 * getResources().getDisplayMetrics().density));
        } else v.setCompoundDrawablesRelative(null, null, null, null);
        v.setContentDescription("sim:" + si.slot + ":" + si.number + ":" + (icon ? "icon" : "noicon"));
    }

    static class VH extends RecyclerView.ViewHolder {
        android.widget.ImageView kind;
        TextView name, when, meta, dur, star, snippet, sim;
        VH(View v) {
            super(v);
            kind = v.findViewById(R.id.kind);
            name = v.findViewById(R.id.name);
            when = v.findViewById(R.id.when);
            meta = v.findViewById(R.id.meta);
            dur = v.findViewById(R.id.dur);
            star = v.findViewById(R.id.star);
            snippet = v.findViewById(R.id.snippet);
            sim = v.findViewById(R.id.sim);
        }
    }

    static String fmtDur(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    static String fmtSize(long b) {
        if (b < 1024) return b + " ب";
        double kb = b / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.0f ك.ب", kb);
        return String.format(Locale.US, "%.1f م.ب", kb / 1024.0);
    }
}
