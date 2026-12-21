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
    private int filter = 0; // 0 الكل، 1 خط، 2 تطبيقات، 3 مفضلة، 4 وارد، 5 صادر
    private String query = "";
    private final String[] FILTERS = {"الكل", "خط", "تطبيقات", "★ مفضلة", "وارد", "صادر"};

    private void setupFilters() {
        android.widget.LinearLayout row = findViewById(R.id.filters);
        row.removeAllViews();
        for (int i = 0; i < FILTERS.length; i++) {
            final int idx = i;
            android.widget.TextView chip = new android.widget.TextView(this);
            chip.setText(FILTERS[i]);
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

    private void refreshChips() {
        android.widget.LinearLayout row = findViewById(R.id.filters);
        for (int i = 0; i < row.getChildCount(); i++) styleChip((android.widget.TextView) row.getChildAt(i), i == filter);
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
            final List<Rec> data = store.merged();
            runOnUiThread(() -> { allData = data; apply(); });
        }).start();
    }

    private void apply() {
        List<Rec> out = new java.util.ArrayList<>();
        String q = query.toLowerCase(java.util.Locale.ROOT);
        for (Rec r : allData) {
            if (filter == 1 && !"خط".equals(r.source)) continue;
            if (filter == 2 && "خط".equals(r.source)) continue;
            if (filter == 3 && !r.favorite) continue;
            if (filter == 4 && !r.incoming) continue;
            if (filter == 5 && r.incoming) continue;
            if (!q.isEmpty()) {
                String n = (r.name != null ? r.name : "") + " " + (r.number != null ? r.number : "");
                if (!n.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            }
            out.add(r);
        }
        list.setAdapter(new Adapter(out));
        boolean em = out.isEmpty();
        if (em) {
            empty.setText(allData.isEmpty()
                    ? "لا توجد تسجيلات بعد.\n\nمكالمات واتساب/تيلجرام يسجّلها صدى تلقائيًا."
                    : "لا نتائج مطابقة.");
            empty.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        }
        empty.setVisibility(em ? View.VISIBLE : View.GONE);
        list.setVisibility(em ? View.GONE : View.VISIBLE);
    }

    private void updateBanner() {
        boolean mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean notif = isNotifEnabled();
        String[] fmt = {"Opus", "AMR-WB", "AMR-NB", "AAC"};
        if (mic) {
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
        msg.append(mic ? "✓ " : "• ").append("الميكروفون (أساسي للتسجيل)\n");
        msg.append(isNotifEnabled() ? "✓ " : "• ").append("الوصول للإشعارات (لمكالمات واتساب وتيلجرام)\n");
        msg.append(hasFilesAccess() ? "✓ " : "• ").append("قراءة الملفات (لعرض تسجيلات سامسونج)\n\n");
        msg.append("صدى يسجّل تلقائيًا عبر خدمة أمامية (يظهر إشعار صغير أثناء التسجيل — ضروري لالتقاط الصوت).");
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
        final List<Rec> data;
        final SimpleDateFormat tf = new SimpleDateFormat("hh:mm a", new Locale("ar"));
        Adapter(List<Rec> d) { data = d; }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            View v = LayoutInflater.from(p.getContext()).inflate(R.layout.row_rec, p, false);
            return new VH(v);
        }

        @Override public void onBindViewHolder(@NonNull VH h, int i) {
            Rec r = data.get(i);
            String nm = TextUtils.isEmpty(r.name) ? "مكالمة" : r.name;
            h.avatar.setText(nm.substring(0, 1));
            h.name.setText(nm);
            h.src.setText(TextUtils.isEmpty(r.source) ? "خط" : r.source);
            h.src.setBackgroundColor(srcColor(r.source));
            String base = (r.incoming ? "وارد" : "صادر") + " · " + tf.format(r.time) + " · " + fmtSize(r.sizeBytes);
            if (r.silent) {
                h.meta.setText("⚠ لا صوت — جرّب مصدرًا آخر · " + base);
                h.meta.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.red));
            } else {
                h.meta.setText(base);
                h.meta.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.sub));
            }
            h.dur.setText(fmtDur(r.durationMs));
            h.star.setTextColor(ContextCompat.getColor(MainActivity.this, r.favorite ? R.color.gold : R.color.stroke));
            h.itemView.setOnClickListener(v -> {
                Intent it = new Intent(MainActivity.this, PlayerActivity.class);
                it.putExtra("file", r.file);
                startActivity(it);
            });
        }

        @Override public int getItemCount() { return data.size(); }
    }

    private int srcColor(String s) {
        int c = R.color.gold;
        if ("واتساب".equals(s)) c = R.color.wa;
        else if ("تيلجرام".equals(s)) c = R.color.tg;
        else if ("ماسنجر".equals(s)) c = R.color.ms;
        else if ("فايبر".equals(s)) c = R.color.vb;
        else if ("كيوب".equals(s)) c = R.color.cube;
        else if ("سامسونج".equals(s)) c = R.color.samsung;
        return ContextCompat.getColor(this, c);
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView avatar, name, src, meta, dur, star;
        VH(View v) {
            super(v);
            avatar = v.findViewById(R.id.avatar);
            name = v.findViewById(R.id.name);
            src = v.findViewById(R.id.src);
            meta = v.findViewById(R.id.meta);
            dur = v.findViewById(R.id.dur);
            star = v.findViewById(R.id.star);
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
