package ly.emad.sada;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

public class SettingsActivity extends AppCompatActivity {

    private Store store;
    private LinearLayout box;
    private ActivityResultLauncher<Uri> folderPicker;
    private TextView folderLabel;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_settings);
        box = findViewById(R.id.box);

        folderPicker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignore) {}
            store.setSafTree(uri.toString());
            if (folderLabel != null) folderLabel.setText("جارِ فحص المجلد…");
            new Thread(() -> {
                int n = 0;
                try { n = new SafLibrary(this).scan().size(); } catch (Exception ignore) {}
                final int count = n;
                Diag.log(this, "مجلد", "فحص مجلد كيوب: " + count + " تسجيل · " + uri.getLastPathSegment());
                runOnUiThread(() -> {
                    if (folderLabel != null)
                        folderLabel.setText(count > 0 ? ("✓ وُجد " + count + " تسجيل في المجلد") : "⚠ المجلد لا يحتوي تسجيلات مقروءة");
                    Toast.makeText(this, count > 0
                            ? ("تم العثور على " + count + " تسجيل")
                            : "ما لقيت تسجيلات في هذا المجلد — جرّب مجلد كيوب الصحيح", Toast.LENGTH_LONG).show();
                });
            }).start();
        });

        title("الإعدادات", 28, true);

        // الصيغة
        header("صيغة التسجيل");
        final String[] fmts = {"Opus — موصى بها · أصغر حجم وأعلى وضوح",
                "AMR-WB — حجم صغير، وضوح متوسط",
                "AMR-NB — الأخف، صوت هاتف قديم",
                "AAC — يشتغل في أي جهاز"};
        RadioGroup rg = new RadioGroup(this);
        for (int i = 0; i < fmts.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(fmts[i]);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.format() == i);
            rg.addView(rb);
        }
        rg.setOnCheckedChangeListener((group, id) -> store.setFormat(id - 1000));
        card(rg);

        // الجودة
        header("الجودة");
        RadioGroup qg = new RadioGroup(this);
        qg.setOrientation(RadioGroup.HORIZONTAL);
        final String[] qs = {"عادية", "عالية", "عالية جدًا"};
        for (int i = 0; i < qs.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(2000 + i);
            rb.setText(qs[i]);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.quality() == i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            rb.setLayoutParams(lp);
            qg.addView(rb);
        }
        qg.setOnCheckedChangeListener((group, id) -> store.setQuality(id - 2000));
        card(qg);

        // ما يتم تسجيله
        header("ما يتم تسجيله");
        LinearLayout apps = col();
        apps.addView(toggle("مكالمات الخط", store.recordLine(), (bv, on) -> store.setRecordLine(on)));
        apps.addView(toggle("واتساب", store.recordApp("wa", true), (bv, on) -> store.setRecordApp("wa", on)));
        apps.addView(toggle("تيلجرام", store.recordApp("tg", true), (bv, on) -> store.setRecordApp("tg", on)));
        apps.addView(toggle("ماسنجر", store.recordApp("ms", true), (bv, on) -> store.setRecordApp("ms", on)));
        apps.addView(toggle("فايبر", store.recordApp("vb", true), (bv, on) -> store.setRecordApp("vb", on)));
        card(apps);

        // مصدر الصوت
        header("مصدر الصوت");
        LinearLayout srcCard = col();
        final TextView srcLabel = new TextView(this);
        srcLabel.setTextColor(ContextCompat.getColor(this, R.color.ink));
        srcLabel.setTextSize(15);
        srcLabel.setText("الحالي: " + store.sourceName());
        srcCard.addView(srcLabel);
        TextView hint = new TextView(this);
        hint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        hint.setTextSize(12);
        hint.setText("يُختار تلقائيًا. لو خرج تسجيل بلا صوت، بدّل المصدر يدويًا وجرّب مكالمة.");
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(4); hlp.bottomMargin = dp(8);
        hint.setLayoutParams(hlp);
        srcCard.addView(hint);
        Button sw = new Button(this);
        sw.setText("تبديل المصدر");
        sw.setTextColor(ContextCompat.getColor(this, R.color.bg));
        sw.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        sw.setOnClickListener(v -> {
            store.nextSource();
            store.setSourceVerified(false);
            srcLabel.setText("الحالي: " + store.sourceName());
        });
        srcCard.addView(sw);
        srcCard.addView(toggle("وضع تسجيل سامسونج (INCALL) + رفع الصوت", store.samsungIncallMode(), (bv, on) -> store.setSamsungIncallMode(on)));
        srcCard.addView(toggle("فرض وضع الاتصال أثناء التسجيل", store.forceCommMode(), (bv, on) -> store.setForceCommMode(on)));
        srcCard.addView(toggle("السبيكر التلقائي لمكالمات الخط (مضمون)", store.speakerForLine(), (bv, on) -> store.setSpeakerForLine(on)));
        card(srcCard);

        // تسجيل الخط عبر Shizuku (الطرفين، بدون روت)
        header("تسجيل الخط عبر Shizuku (بدون روت)");
        LinearLayout shz = col();
        final TextView shzStatus = new TextView(this);
        shzStatus.setTextColor(ContextCompat.getColor(this, R.color.ink));
        shzStatus.setTextSize(14);
        shz.addView(shzStatus);
        TextView shzHint = new TextView(this);
        shzHint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        shzHint.setTextSize(12);
        shzHint.setText("يلتقط الطرفين بفتح مصدر صوت المكالمة بصلاحيات shell. يتطلب تثبيت تطبيق Shizuku وتشغيله (عبر Wireless Debugging) ثم منح صدى الإذن.");
        LinearLayout.LayoutParams shp = new LinearLayout.LayoutParams(-1, -2);
        shp.topMargin = dp(4); shp.bottomMargin = dp(8);
        shzHint.setLayoutParams(shp);
        shz.addView(shzHint);
        Runnable upd = () -> {
            ShizukuMgr m = ShizukuMgr.get(this);
            String s = !m.shizukuRunning() ? "⚠ Shizuku غير مشغّل"
                    : (!m.hasPermission() ? "• Shizuku مشغّل — امنح الإذن" : "✓ Shizuku جاهز");
            shzStatus.setText("الحالة: " + s);
        };
        upd.run();
        Button grant = new Button(this);
        grant.setText("منح إذن Shizuku");
        grant.setTextColor(ContextCompat.getColor(this, R.color.bg));
        grant.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        grant.setOnClickListener(v -> {
            ShizukuMgr m = ShizukuMgr.get(this);
            if (!m.shizukuRunning()) {
                Toast.makeText(this, "ثبّت وشغّل تطبيق Shizuku أولاً", Toast.LENGTH_LONG).show();
            } else if (!m.hasPermission()) {
                m.requestPermission(4001);
            } else {
                m.bind();
                Toast.makeText(this, "Shizuku جاهز", Toast.LENGTH_SHORT).show();
            }
            shzStatus.postDelayed(upd, 800);
        });
        shz.addView(grant);
        shz.addView(toggle("استخدم Shizuku لمكالمات الخط", store.useShizuku(), (bv, on) -> {
            store.setUseShizuku(on);
            if (on) ShizukuMgr.get(this).bind();
        }));
        card(shz);

        // الحماية والسلوك
        header("الحماية والسلوك");
        LinearLayout sec = col();
        sec.addView(toggle("قفل بالبصمة", store.biometricLock(), (bv, on) -> store.setBiometricLock(on)));
        sec.addView(toggle("زر عائم أثناء المكالمة", store.floatingButton(), (bv, on) -> store.setFloatingButton(on)));
        sec.addView(toggle("دمج تسجيلات المكالمات من سامسونج وكيوب", store.mergeSamsung(), (bv, on) -> store.setMergeSamsung(on)));
        card(sec);

        // اختيار مجلد كيوب يدويًا (الأضمن)
        header("مجلد تسجيلات كيوب");
        LinearLayout fcard = col();
        folderLabel = new TextView(this);
        folderLabel.setTextColor(ContextCompat.getColor(this, R.color.ink));
        folderLabel.setTextSize(14);
        folderLabel.setText(store.safTree() != null ? "تم اختيار مجلد ✓" : "لم يُختر مجلد بعد");
        fcard.addView(folderLabel);
        TextView fhint = new TextView(this);
        fhint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        fhint.setTextSize(12);
        fhint.setText("لو ما ظهرت تسجيلات كيوب تلقائيًا، اضغط واختر مجلد CubeCallRecorder (أو مجلد التسجيلات في إعدادات كيوب).");
        LinearLayout.LayoutParams fhp = new LinearLayout.LayoutParams(-1, -2);
        fhp.topMargin = dp(4); fhp.bottomMargin = dp(8);
        fhint.setLayoutParams(fhp);
        fcard.addView(fhint);
        Button pick = new Button(this);
        pick.setText("اختيار المجلد");
        pick.setTextColor(ContextCompat.getColor(this, R.color.bg));
        pick.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        pick.setOnClickListener(v -> {
            try { folderPicker.launch(null); } catch (Exception ignore) {}
        });
        fcard.addView(pick);
        card(fcard);

        // دليل مكالمات الخط
        TextView g = new TextView(this);
        g.setText("مكالمات الخط: يسجّلها كيوب أو مسجّل سامسونج المدمج، وصدى يقرأ تسجيلاتها ويعرضها ويديرها هنا (تظهر بعلامة «كيوب» أو «سامسونج»). مكالمات واتساب وتيلجرام يسجّلها صدى بنفسه.");
        g.setTextColor(ContextCompat.getColor(this, R.color.sub));
        g.setTextSize(12);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = dp(8);
        g.setLayoutParams(glp);
        box.addView(g);

        // اتصال ADB داخل التطبيق (تجريبي)
        header("اتصال ADB داخل صدى (تجريبي)");
        Button adb = new Button(this);
        adb.setText("فتح اتصال ADB الداخلي");
        adb.setTextColor(ContextCompat.getColor(this, R.color.bg));
        adb.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        adb.setOnClickListener(v -> startActivity(new Intent(this, AdbActivity.class)));
        box.addView(adb);

        // محلّل الأخطاء
        header("التشخيص");
        Button diag = new Button(this);
        diag.setText("فتح محلّل الأخطاء");
        diag.setTextColor(ContextCompat.getColor(this, R.color.bg));
        diag.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        diag.setOnClickListener(v -> startActivity(new Intent(this, DiagActivity.class)));
        box.addView(diag);

        // ملاحظة الخصوصية
        TextView n = new TextView(this);
        n.setText("ملاحظة: نقطة المايك التي يظهرها النظام أثناء التسجيل من أندرويد نفسه ولا يمكن إخفاؤها. لا يُنشئ «صدى» أي إشعار أو أيقونة أخرى.");
        n.setTextColor(ContextCompat.getColor(this, R.color.sub));
        n.setTextSize(12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        n.setLayoutParams(lp);
        box.addView(n);
    }

    // ----- أدوات بناء -----
    private void title(String t, int sp, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(ContextCompat.getColor(this, R.color.gold));
        v.setTextSize(sp);
        if (bold) v.setTypeface(v.getTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        v.setLayoutParams(lp);
        box.addView(v);
    }

    private void header(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(ContextCompat.getColor(this, R.color.sub));
        v.setTextSize(13);
        v.setTypeface(v.getTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(8);
        v.setLayoutParams(lp);
        box.addView(v);
    }

    private LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private void card(View inner) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        int p = dp(14);
        c.setPadding(p, p, p, p);
        c.addView(inner);
        box.addView(c);
    }

    private View toggle(String label, boolean on, CompoundButton.OnCheckedChangeListener cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pv = dp(8);
        row.setPadding(0, pv, 0, pv);

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        t.setTextSize(15);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(t);

        // كلمة واضحة لحالة الزر
        final TextView state = new TextView(this);
        state.setTextSize(12);
        state.setTypeface(state.getTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.rightMargin = dp(8);
        slp.leftMargin = dp(8);
        state.setLayoutParams(slp);
        applyState(state, on);
        row.addView(state);

        SwitchCompat s = new SwitchCompat(this);
        s.setChecked(on);
        s.setThumbTintList(ContextCompat.getColorStateList(this, R.color.switch_thumb));
        s.setTrackTintList(ContextCompat.getColorStateList(this, R.color.switch_track));
        s.setOnCheckedChangeListener((bv, checked) -> {
            applyState(state, checked);
            cb.onCheckedChanged(bv, checked);
        });
        row.addView(s);
        return row;
    }

    private void applyState(TextView state, boolean on) {
        state.setText(on ? "مفعّل" : "معطّل");
        state.setTextColor(ContextCompat.getColor(this, on ? R.color.green : R.color.sub));
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
