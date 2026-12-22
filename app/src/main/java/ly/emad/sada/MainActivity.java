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
    private RecyclerView list;
    private TextView empty, bannerSub, bannerState;
    private boolean unlocked;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        store.migrateV80();
        new Thread(() -> { try { store.cleanup(); } catch (Throwable ignore) {} }).start();
        Transcripts.checkCrashMark(this);
        setContentView(R.layout.activity_main);

        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        bannerSub = findViewById(R.id.bannerSub);
        bannerState = findViewById(R.id.bannerState);
        list.setLayoutManager(new LinearLayoutManager(this));
        setupFilters();

        android.widget.EditText search = findViewById(R.id.search);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { query = s.toString().trim(); apply(); }
            public void afterTextChanged(android.text.Editable s) {}
        });

        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.banner).setOnClickListener(v -> showSetup());

        requestRuntimePermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (store.biometricLock() && !unlocked && canBiometric()) {
            promptBiometric();
        } else {
            unlocked = true;
            maybeStartService();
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
    private int filter = 0;
    private String query = "";
    // 0 الكل، 1 صدى، 2 كيوب، 3 سامسونج، 4 خط، 5 تطبيقات، 6 مفضلة، 7 المعدلة، 8 وارد، 9 صادر
    private final String[] FILTERS = {"الكل", "صدى", "كيوب", "سامسونج", "خط", "تطبيقات", "★ مفضلة", "المعدلة", "وارد", "صادر"};

    static boolean inTab(Rec r, int i) { return Tabs.inTab(r, i); }

    /** نص التبويب مع عدد تسجيلاته بخط أصغر. */
    private CharSequence chipText(int i) {
        if (allData == null || allData.isEmpty()) return FILTERS[i];
        int n = 0;
        for (Rec r : allData) if (inTab(r, i)) n++;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(FILTERS[i]);
        int st = b.length();
        b.append(" ").append(String.valueOf(n));
        b.setSpan(new android.text.style.RelativeSizeSpan(0.82f), st, b.length(), 0);
        return b;
    }

    private void setupFilters() {
        android.widget.LinearLayout row = findViewById(R.id.filters);
        row.removeAllViews();
        for (int i = 0; i < FILTERS.length; i++) {
            final int idx = i;
            android.widget.TextView chip = new android.widget.TextView(this);
            chip.setText(chipText(i));
            chip.setTextSize(14);
            int pad = (int) (12 * getResources().getDisplayMetrics().density);
            chip.setPadding(pad, pad / 2, pad, pad / 2);
            chip.setTag(idx);
            styleChip(chip, i == filter);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd((int) (8 * getResources().getDisplayMetrics().density));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> { filter = idx; refreshChips(); apply(); });
            row.addView(chip);
        }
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
            if (!Tabs.inTab(r, 5)) continue;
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
        for (int i = 0; i < row.getChildCount(); i++) {
            android.widget.TextView t = (android.widget.TextView) row.getChildAt(i);
            t.setText(chipText(i));
            styleChip(t, i == filter);
        }
        refreshAppChips();
    }

    private void styleChip(android.widget.TextView t, boolean on) {
        t.setBackgroundResource(R.drawable.bg_pill_gold);
        t.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, on ? R.color.gold : R.color.card)));
        t.setTextColor(ContextCompat.getColor(this, on ? R.color.bg : R.color.ink));
    }

    private void refresh() {
        updateBanner();
        new Thread(() -> {
            // 1) على طول: تسجيلات صدى + ملفات كيوب/سامسونج من آخر قراءة
            List<Rec> quick = new java.util.ArrayList<>(store.all());
            List<Rec> prev = lastData;
            if (prev != null) for (Rec r : prev) if (r.external) quick.add(r);
            java.util.Collections.sort(quick, (a, b) -> Long.compare(b.time, a.time));
            names(quick);
            post(quick);
            if (!oldFixed) {
                oldFixed = true;
                try { CallWatch.backfillOld(MainActivity.this, store); } catch (Throwable ignore) {}
                store.syncAllLater();
            }
            // 2) قراءة المجلدات الخارجية (وحدة بس في نفس الوقت)، وبعدها المدد الناقصة في الخلفية
            if (!scanning.compareAndSet(false, true)) return;
            try {
                long t = android.os.SystemClock.uptimeMillis();
                final List<Rec> data = store.merged();
                names(data);
                lastData = data;
                post(data);
                Diag.log(MainActivity.this, "مكتبة", "القراءة كاملة: " + data.size() + " تسجيل في " + (android.os.SystemClock.uptimeMillis() - t) + " مل");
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

    /** اسم الجهة للأرقام اللي بلا اسم (مرة وحدة لكل رقم). */
    private void names(List<Rec> data) {
        for (Rec r : data) {
            if (r.number != null && !r.number.isEmpty() && (r.name == null || r.name.isEmpty() || r.name.equals(r.number))) {
                String nm = NAMES.get(r.number);
                if (nm == null) {
                    nm = Contacts.nameFor(MainActivity.this, r.number);
                    NAMES.put(r.number, nm == null ? "" : nm);
                }
                if (nm != null && !nm.isEmpty()) r.name = nm;
            }
        }
    }

    private void post(List<Rec> data) {
        final List<Rec> d = new java.util.ArrayList<>(data);
        runOnUiThread(() -> { if (isFinishing()) return; allData = d; refreshChips(); apply(); });
    }

    private static boolean oldFixed;
    private int searchSeq;

    private void apply() {
        if (!query.isEmpty()) {
            final int seq = ++searchSeq;
            final List<Rec> pool = filtered("");
            final String q0 = query;
            new Thread(() -> {
                final List<Transcripts.Hit> hits = Transcripts.search(MainActivity.this, pool, q0);
                runOnUiThread(() -> { if (seq == searchSeq) show(hits); });
            }).start();
            return;
        }
        List<Transcripts.Hit> hits = new java.util.ArrayList<>();
        for (Rec r : filtered("")) hits.add(new HitWrap(r).hit());
        show(hits);
    }

    /** غلاف بسيط لصف بدون نتيجة بحث. */
    private static final class HitWrap { final Rec r; HitWrap(Rec r) { this.r = r; } Transcripts.Hit hit() { return Transcripts.plain(r); } }

    private void show(List<Transcripts.Hit> out) {
        list.setAdapter(new Adapter(out));
        boolean em = out.isEmpty();
        if (em) {
            empty.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
            if ((filter == 2 || filter == 3) && query.isEmpty()) {
                String who = filter == 2 ? "كيوب" : "سامسونج";
                if (!hasFilesAccess()) {
                    empty.setText("صدى يحتاج «الوصول لكل الملفات» حتى يقرا تسجيلات " + who + ".\n\nاضغط هنا وفعّله لصدى.");
                    empty.setOnClickListener(v -> requestFilesAccess());
                } else if (filter == 2) {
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

    private List<Rec> filtered(String unused) {
        List<Rec> out = new java.util.ArrayList<>();
        for (Rec r : allData) {
            if (!inTab(r, filter)) continue;
            if (filter == 5 && appFilter != null && !appFilter.equals(Kind.label(r))) continue;
            out.add(r);
        }
        return out;
    }

    private void updateBanner() {
        boolean mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean notif = isNotifEnabled();
        String[] fmt = {"Opus", "AMR-WB", "AMR-NB", "AAC"};
        boolean conn = CallConnectorService.isEnabled(this);
        boolean calls = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        if (mic && (!conn || !calls)) {
            bannerState.setText("● ناقص خطوة");
            bannerState.setTextColor(ContextCompat.getColor(this, R.color.gold_soft));
            bannerSub.setText(!conn ? "«الموصّل» مطفي: صوت الطرف الثاني في الخط ما يتسجّلش · اضغط" : "إذن سجل المكالمات ناقص: الرنين ما يتقصّش · اضغط");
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
        final List<Transcripts.Hit> data;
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
            android.text.SpannableStringBuilder m = new android.text.SpannableStringBuilder(kind);
            m.setSpan(new android.text.style.ForegroundColorSpan(Kind.color(kind)), 0, kind.length(), 0);
            m.append(" · ").append(r.incoming ? "وارد" : "صادر");
            if (!TextUtils.isEmpty(r.number) && !nm.equals(r.number)) m.append(" · ").append(r.number);
            if (r.silent) m.append(" · بدون صوت");
            h.meta.setText(m);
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

    static class VH extends RecyclerView.ViewHolder {
        android.widget.ImageView kind;
        TextView name, when, meta, dur, star, snippet;
        VH(View v) {
            super(v);
            kind = v.findViewById(R.id.kind);
            name = v.findViewById(R.id.name);
            when = v.findViewById(R.id.when);
            meta = v.findViewById(R.id.meta);
            dur = v.findViewById(R.id.dur);
            star = v.findViewById(R.id.star);
            snippet = v.findViewById(R.id.snippet);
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
