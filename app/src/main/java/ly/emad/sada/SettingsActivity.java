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
    private ActivityResultLauncher<Intent> contactPicker;
    private LinearLayout ruleRows;
    private TextView asrStatus;
    private Button asrBtn;
    private volatile boolean downloading;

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
                            : "لم يُعثر على تسجيلات في هذا المجلد. اختر مجلد كيوب الصحيح.", Toast.LENGTH_LONG).show();
                });
            }).start();
        });

        contactPicker = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), res -> {
            if (res.getData() == null || res.getData().getData() == null) return;
            try (android.database.Cursor c = getContentResolver().query(res.getData().getData(),
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                            android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String num = c.getString(0), nm = c.getString(1);
                    addRule((nm == null ? "" : nm + " · ") + num);
                }
            } catch (Exception e) {
                Toast.makeText(this, "تعذّر قراءة جهة الاتصال", Toast.LENGTH_SHORT).show();
            }
        });

        title("الإعدادات", 28, true);

        // الصيغة
        header("صيغة التسجيل");
        final String[] fmts = {"Opus — موصى بها · أصغر حجم وأعلى وضوح",
                "AMR-WB — حجم صغير، وضوح متوسط",
                "AMR-NB — الأخف، صوت هاتف قديم",
                "AAC — يعمل على أي جهاز"};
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
        qg.setGravity(Gravity.CENTER_VERTICAL);
        final String[] qs = {"عادية", "HD ★", "عالية جدًا"};
        for (int i = 0; i < qs.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(2000 + i);
            rb.setText(qs[i]);
            rb.setSingleLine(true);
            rb.setTextSize(15);
            rb.setGravity(Gravity.CENTER_VERTICAL);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.quality() == i);
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(0, -2, 1f);
            lp.gravity = Gravity.CENTER_VERTICAL;
            rb.setLayoutParams(lp);
            qg.addView(rb);
        }
        qg.setOnCheckedChangeListener((group, id) -> store.setQuality(id - 2000));
        LinearLayout qbox = col();
        qbox.addView(qg);
        TextView qh = new TextView(this);
        qh.setText("النجمة ★ تعني الموصى بها: وضوح عالٍ بحجم صغير");
        qh.setTextColor(ContextCompat.getColor(this, R.color.sub));
        qh.setTextSize(12);
        qh.setPadding(0, dp(6), 0, 0);
        qbox.addView(qh);
        card(qbox);

        // صدى 8
        header("الحجم");
        LinearLayout s8 = col();
        View s8t = toggle("صدى 8: الدقيقة نحو 58 كيلوبايت بدل 117", store.sada8(), (bv, on) -> store.setSada8(on));
        s8t.setContentDescription("sada8");
        s8.addView(s8t);
        TextView s8h = new TextView(this);
        s8h.setText("بعد انتهاء المكالمة يُضغط التسجيل بالمستوى الذي تختاره: يأخذ الكلام معظم البيانات ويكاد السكوت لا يأخذ شيئاً. يُرفع صوت الطرف الآخر المنخفض إلى مستوى صوتك، وتُزال الضوضاء الخفيفة، ويأخذ صوتك نطاقه العريض حتى في مكالمات الخط. الحجم نفسه، والملف يعمل في أي مشغّل.");
        s8h.setTextColor(ContextCompat.getColor(this, R.color.ink));
        s8h.setAlpha(0.7f);
        s8h.setTextSize(13);
        s8h.setPadding(0, 6, 0, 0);
        s8.addView(s8h);
        TextView s8l = new TextView(this);
        s8l.setText("مستوى الضغط (كلما زاد الرقم كان الصوت أوضح والملف أكبر):");
        s8l.setTextColor(ContextCompat.getColor(this, R.color.sub));
        s8l.setTextSize(13);
        s8l.setPadding(0, dp(10), 0, dp(2));
        s8.addView(s8l);
        RadioGroup kg = new RadioGroup(this);
        kg.setOrientation(RadioGroup.HORIZONTAL);
        final int[] kbs = {8, 12, 16, 24};
        final String[] kls = {"8", "12", "16", "24"};
        for (int i = 0; i < kbs.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(2100 + kbs[i]);
            rb.setText(kls[i]);
            rb.setSingleLine(true);
            rb.setTextSize(13);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.sada8Kbps() == kbs[i]);
            rb.setContentDescription("sada8k:" + kbs[i]);
            rb.setLayoutParams(new RadioGroup.LayoutParams(0, -2, 1f));
            kg.addView(rb);
        }
        final TextView s8size = new TextView(this);
        s8size.setTextColor(ContextCompat.getColor(this, R.color.gold_soft));
        s8size.setTextSize(13);
        s8size.setText(sada8SizeText(store.sada8Kbps()));
        kg.setOnCheckedChangeListener((g, id) -> { store.setSada8Kbps(id - 2100); s8size.setText(sada8SizeText(id - 2100)); });
        s8.addView(kg);
        s8.addView(s8size);
        TextView s8q = new TextView(this);
        s8q.setText("مع صدى 8 يتحدد الملف النهائي بهذا المستوى، لا بالجودة أعلاه.");
        s8q.setTextColor(ContextCompat.getColor(this, R.color.sub));
        s8q.setTextSize(12);
        s8q.setPadding(0, dp(4), 0, 0);
        s8.addView(s8q);
        card(s8);

        // عرض الشاشة
        header("ترتيب التبويبات");
        LinearLayout tb = col();
        TextView tbh = new TextView(this);
        tbh.setText("اسحب من ≡ أو استخدم الأسهم. يظهر الأول على اليمين. العين تخفي التبويب أو تظهره. وفي الشاشة الرئيسية: اضغط مطوّلاً على أي تبويب واسحبه إلى مكانه.");
        tbh.setTextColor(ContextCompat.getColor(this, R.color.sub));
        tbh.setTextSize(12);
        tbh.setPadding(0, 0, 0, dp(6));
        tb.addView(tbh);
        tb.addView(TabOrderView.create(this, store));
        card(tb);

        header("عرض الخط");
        LinearLayout sm = col();
        TextView smh = new TextView(this);
        smh.setText("على كل مكالمة خط: الشريحة التي أُجريت منها المكالمة أو وردت عليها.");
        smh.setTextColor(ContextCompat.getColor(this, R.color.sub));
        smh.setTextSize(12);
        sm.addView(smh);
        RadioGroup sg = new RadioGroup(this);
        final String[] sms = {"الرقم والأيقونة", "الرقم فقط", "الأيقونة فقط", "لا شيء"};
        for (int i = 0; i < sms.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(3200 + i);
            rb.setText(sms[i]);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.simShow() == i);
            rb.setContentDescription("simShow:" + i);
            sg.addView(rb);
        }
        sg.setOnCheckedChangeListener((g, id) -> store.setSimShow(id - 3200));
        sm.addView(sg);
        TextView smn = new TextView(this);
        smn.setText("إذا لم تُظهر الشريحة رقمها، تظهر الأيقونة فقط.");
        smn.setTextColor(ContextCompat.getColor(this, R.color.sub));
        smn.setTextSize(12);
        sm.addView(smn);
        card(sm);

        // ما يتم تسجيله
        header("ما يُسجَّل");
        LinearLayout apps = col();
        apps.addView(toggle("مكالمات الخط", store.recordLine(), (bv, on) -> store.setRecordLine(on)));
        apps.addView(toggle("واتساب", store.recordApp("wa", true), (bv, on) -> store.setRecordApp("wa", on)));
        apps.addView(toggle("تيليجرام", store.recordApp("tg", true), (bv, on) -> store.setRecordApp("tg", on)));
        apps.addView(toggle("ماسنجر", store.recordApp("ms", true), (bv, on) -> store.setRecordApp("ms", on)));
        apps.addView(toggle("فايبر", store.recordApp("vb", true), (bv, on) -> store.setRecordApp("vb", on)));
        for (String lb : new String[]{"إيمو", "سيجنال", "بوتيم", "زووم", "قوقل ميت", "سكايب", "تيمز", "إنستغرام", "ديسكورد", "سناب شات"})
            apps.addView(toggle(lb, store.recordApp(lb, true), (bv, on) -> store.setRecordApp(lb, on)));
        card(apps);

        // قواعد التسجيل
        header("قواعد التسجيل");
        LinearLayout rules = col();
        RadioGroup rmg = new RadioGroup(this);
        final String[] rms = {"سجّل الكل", "سجّل أرقاماً معيّنة فقط", "سجّل الكل باستثناء أشخاص معيّنين"};
        for (int i = 0; i < rms.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(3000 + i);
            rb.setText(rms[i]);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.ruleMode() == i);
            rmg.addView(rb);
        }
        rules.addView(rmg);
        ruleRows = col();
        rules.addView(ruleRows);
        final LinearLayout ruleBtns = new LinearLayout(this);
        ruleBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button addNum = smallBtn("+ رقم أو اسم");
        addNum.setOnClickListener(v -> {
            final android.widget.EditText et = new android.widget.EditText(this);
            et.setHint("مثلاً 0912345678 أو اسم جهة الاتصال");
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("إضافة إلى القائمة").setView(et)
                    .setPositiveButton("إضافة", (d, w) -> addRule(et.getText().toString().trim()))
                    .setNegativeButton("إلغاء", null).show();
        });
        Button addContact = smallBtn("من جهات الاتصال");
        addContact.setOnClickListener(v -> {
            try {
                contactPicker.launch(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI));
            } catch (Exception e) { Toast.makeText(this, "لا يوجد تطبيق جهات اتصال", Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, -2, 1f);
        blp.setMarginEnd(dp(8));
        ruleBtns.addView(addNum, blp);
        ruleBtns.addView(addContact, new LinearLayout.LayoutParams(0, -2, 1f));
        rules.addView(ruleBtns);
        rmg.setOnCheckedChangeListener((group, id) -> { store.setRuleMode(id - 3000); paintRules(ruleBtns); });
        paintRules(ruleBtns);
        card(rules);

        // التفريغ النصي
        header("تحويل المكالمة إلى نص (على الهاتف، دون إنترنت)");
        LinearLayout tx = col();
        asrStatus = new TextView(this);
        asrStatus.setTextColor(ContextCompat.getColor(this, R.color.ink));
        asrStatus.setTextSize(14);
        tx.addView(asrStatus);
        TextView txHint = new TextView(this);
        txHint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        txHint.setTextSize(12);
        txHint.setText("يُنزَّل نموذج الكلام مرة واحدة (نحو 870 ميجابايت، ويُفضَّل عبر الواي فاي). بعدها يتم التفريغ كله على الجهاز دون إنترنت، ويمكنك البحث عن أي كلمة قيلت في المكالمة.");
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(-1, -2);
        thp.topMargin = dp(4); thp.bottomMargin = dp(8);
        txHint.setLayoutParams(thp);
        tx.addView(txHint);
        asrBtn = new Button(this);
        asrBtn.setTextColor(ContextCompat.getColor(this, R.color.bg));
        asrBtn.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        asrBtn.setOnClickListener(v -> downloadModel());
        tx.addView(asrBtn);
        final Button asrTest = new Button(this);
        asrTest.setText("جرّب التفريغ على جملة جاهزة");
        asrTest.setAllCaps(false);
        asrTest.setTextColor(ContextCompat.getColor(this, R.color.gold));
        asrTest.setBackgroundResource(R.drawable.bg_btn_dark);
        LinearLayout.LayoutParams atp = new LinearLayout.LayoutParams(-1, -2);
        atp.topMargin = dp(8);
        asrTest.setLayoutParams(atp);
        asrTest.setOnClickListener(v -> testAsr(asrTest));
        tx.addView(asrTest);
        tx.addView(toggle("فرّغ كل مكالمة تلقائياً بعد انتهائها", store.autoTranscribe(), (bv, on) -> store.setAutoTranscribe(on)));
        card(tx);
        paintAsr();

        // Gemini: أدق للهجة لما فيه نت، والمحرك الداخلي لما ما فيش
        header("تفريغ أدق عبر Gemini (عند توفر الإنترنت)");
        LinearLayout gm = col();
        TextView gHint = new TextView(this);
        gHint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        gHint.setTextSize(12);
        gHint.setText("عند توفر الإنترنت يُفرَّغ التسجيل عبر Gemini (أدق في اللهجة)، وعند انقطاعه أو فشله يعمل المحرك الموجود على الهاتف. "
                + "يُرسَل صوت المكالمة إلى Google في هذه الحالة فقط. الصق مفتاحك (نفسه المستخدم في ناسخ):");
        gm.addView(gHint);
        final android.widget.EditText gKey = new android.widget.EditText(this);
        gKey.setId(View.generateViewId());
        gKey.setContentDescription("geminiKey");
        gKey.setSingleLine(true);
        gKey.setHint("مفتاح Gemini (يبدأ بـ AIza)");
        gKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        gKey.setTextColor(ContextCompat.getColor(this, R.color.ink));
        gKey.setHintTextColor(ContextCompat.getColor(this, R.color.sub));
        gKey.setText(store.geminiKey());
        gKey.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c2, int d) {}
            public void onTextChanged(CharSequence a, int b, int c2, int d) {}
            public void afterTextChanged(android.text.Editable e) { store.setGeminiKey(e.toString()); paintGem(); }
        });
        gm.addView(gKey);
        gemStatus = new TextView(this);
        gemStatus.setTextColor(ContextCompat.getColor(this, R.color.ink));
        gemStatus.setTextSize(13);
        gm.addView(gemStatus);
        gm.addView(toggle("استخدم Gemini عند توفر الإنترنت", store.geminiOn(), (bv, on) -> { store.setGeminiOn(on); paintGem(); }));
        final Button gTest = new Button(this);
        gTest.setText("جرّب Gemini على جملة جاهزة");
        gTest.setAllCaps(false);
        gTest.setTextColor(ContextCompat.getColor(this, R.color.gold));
        gTest.setBackgroundResource(R.drawable.bg_btn_dark);
        gTest.setOnClickListener(v -> testGemini(gTest));
        gm.addView(gTest);
        card(gm);
        paintGem();

        // التنظيف التلقائي
        header("التنظيف التلقائي");
        LinearLayout cl = col();
        RadioGroup cg = new RadioGroup(this);
        final String[] cls = {"لا تحذف شيئاً", "احذف الأقدم من 7 أيام", "احذف الأقدم من 30 يوماً", "احذف الأقدم من 90 يوماً"};
        final int[] dys = {0, 7, 30, 90};
        for (int i = 0; i < cls.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(4000 + i);
            rb.setText(cls[i]);
            rb.setTextColor(ContextCompat.getColor(this, R.color.ink));
            rb.setButtonTintList(ContextCompat.getColorStateList(this, R.color.gold));
            rb.setChecked(store.autoDeleteDays() == dys[i]);
            cg.addView(rb);
        }
        cg.setOnCheckedChangeListener((group, id) -> {
            int d = dys[id - 4000];
            store.setAutoDeleteDays(d);
            if (d > 0) new Thread(() -> {
                int n = store.cleanup();
                if (n > 0) runOnUiThread(() -> Toast.makeText(this, "حُذف " + n + " تسجيل قديم", Toast.LENGTH_SHORT).show());
            }).start();
        });
        cl.addView(cg);
        TextView clHint = new TextView(this);
        clHint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        clHint.setTextSize(12);
        clHint.setText("يحذف تسجيلات صدى الأقدم من المدة المختارة. المكالمات المميّزة بنجمة لا تُحذف أبداً.");
        cl.addView(clHint);
        card(cl);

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
        fhint.setText("إذا لم تظهر تسجيلات كيوب تلقائياً، اضغط واختر مجلد CubeCallRecorder (أو مجلد التسجيلات في إعدادات كيوب).");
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
        g.setText("يسجّل صدى مكالمات الخط بنفسه عبر خدمة «الموصّل» في إمكانية الوصول (بطريقة كيوب وACR نفسها)، دون خيارات المطوّر ودون التصحيح اللاسلكي. وتُسجَّل مكالمات واتساب وتيليجرام وماسنجر وفايبر عبر الخدمة نفسها.");
        g.setTextColor(ContextCompat.getColor(this, R.color.sub));
        g.setTextSize(12);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = dp(8);
        g.setLayoutParams(glp);
        box.addView(g);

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

    // ----- قواعد التسجيل -----
    private void addRule(String e) {
        if (e == null || e.isEmpty()) return;
        java.util.List<String> l = new java.util.ArrayList<>(store.ruleList());
        if (!l.contains(e)) l.add(e);
        store.setRuleList(l);
        paintRules(null);
    }

    private void paintRules(View btns) {
        if (ruleRows == null) return;
        ruleRows.removeAllViews();
        boolean show = store.ruleMode() != Rules.ALL;
        ruleRows.setVisibility(show ? View.VISIBLE : View.GONE);
        if (btns != null) btns.setVisibility(show ? View.VISIBLE : View.GONE);
        else if (ruleRows.getParent() instanceof LinearLayout) {
            LinearLayout p = (LinearLayout) ruleRows.getParent();
            View b = p.getChildAt(p.indexOfChild(ruleRows) + 1);
            if (b != null) b.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (!show) return;
        java.util.List<String> l = store.ruleList();
        if (l.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(store.ruleMode() == Rules.ONLY ? "القائمة فارغة: لن يُسجَّل شيء حتى تضيف أرقاماً." : "القائمة فارغة: يُسجَّل الكل.");
            t.setTextColor(ContextCompat.getColor(this, R.color.sub));
            t.setTextSize(12);
            t.setPadding(0, dp(6), 0, dp(6));
            ruleRows.addView(t);
        }
        for (String e : l) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            TextView t = new TextView(this);
            t.setText(e);
            t.setTextColor(ContextCompat.getColor(this, R.color.ink));
            t.setTextSize(14);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView x = new TextView(this);
            x.setText("حذف");
            x.setTextColor(ContextCompat.getColor(this, R.color.red));
            x.setPadding(dp(10), dp(6), dp(10), dp(6));
            x.setOnClickListener(v -> {
                java.util.List<String> m = new java.util.ArrayList<>(store.ruleList());
                m.remove(e);
                store.setRuleList(m);
                paintRules(null);
            });
            row.addView(x);
            ruleRows.addView(row);
        }
    }

    private Button smallBtn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(ContextCompat.getColor(this, R.color.gold));
        b.setBackgroundResource(R.drawable.bg_btn_dark);
        return b;
    }

    // ----- نموذج التفريغ -----
    /** تجربة حقيقية على الجوال: يفرّغ جملة مسجّلة داخل التطبيق ويقول قداش خذا وقت (أو الخطأ بالضبط). */
    private void testAsr(Button b) {
        if (!Asr.modelReady(this)) { Toast.makeText(this, "نزّل نموذج الكلام أولاً", Toast.LENGTH_SHORT).show(); return; }
        b.setEnabled(false);
        asrStatus.setText("جارٍ تجربة التفريغ…");
        new Thread(() -> {
            String msg;
            try {
                java.io.File f = new java.io.File(getCacheDir(), "asr_test.ogg");
                try (java.io.InputStream in = getAssets().open("asr_test.ogg"); java.io.OutputStream o = new java.io.FileOutputStream(f)) {
                    byte[] buf = new byte[8192]; int r; while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                }
                AudioEdit.Pcm p = AudioEdit.decode(this, f.getPath());
                long t = System.currentTimeMillis();
                java.util.List<Asr.Seg> segs = Asr.transcribe(this, AudioEdit.toFloat16k(p), null, null);
                long took = System.currentTimeMillis() - t;
                if (segs == null) msg = "لم ينجح: " + Asr.lastError;
                else {
                    StringBuilder sb = new StringBuilder();
                    for (Asr.Seg s : segs) sb.append(s.text).append(' ');
                    msg = "✓ " + (p.durationMs() / 1000) + " ث كلام في " + String.format(java.util.Locale.US, "%.1f", took / 1000f) + " ث:\n" + sb.toString().trim();
                }
                Diag.log(this, "تفريغ", "تجربة الإعدادات: " + msg.replace('\n', ' '));
            } catch (Throwable t) { msg = "لم ينجح: " + t.getClass().getSimpleName() + " " + t.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { b.setEnabled(true); asrStatus.setText(m); });
        }).start();
    }

    private TextView gemStatus;

    private void paintGem() {
        if (gemStatus == null) return;
        boolean key = !store.geminiKey().isEmpty();
        gemStatus.setText(!key ? "لا يوجد مفتاح: التفريغ بمحرك الهاتف فقط"
                : !store.geminiOn() ? "Gemini معطّل: التفريغ بمحرك الهاتف فقط"
                : GeminiAsr.online(this) ? "✓ الإنترنت متوفر: التفريغ عبر Gemini، ودون إنترنت بمحرك الهاتف"
                : "✓ المفتاح محفوظ. لا يوجد إنترنت الآن، فالتفريغ بمحرك الهاتف");
    }

    private void testGemini(Button b) {
        if (store.geminiKey().isEmpty()) { Toast.makeText(this, "الصق المفتاح أولاً", Toast.LENGTH_SHORT).show(); return; }
        b.setEnabled(false);
        gemStatus.setText("جارٍ تجربة Gemini…");
        new Thread(() -> {
            String msg;
            try {
                java.io.File f = new java.io.File(getCacheDir(), "asr_test.ogg");
                try (java.io.InputStream in = getAssets().open("asr_test.ogg"); java.io.OutputStream o = new java.io.FileOutputStream(f)) {
                    byte[] buf = new byte[8192]; int r; while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                }
                long t = System.currentTimeMillis();
                java.util.List<Asr.Seg> segs = GeminiAsr.transcribe(this, f.getPath());
                long took = System.currentTimeMillis() - t;
                if (segs == null) msg = "لم ينجح: " + GeminiAsr.lastError;
                else {
                    StringBuilder sb = new StringBuilder();
                    for (Asr.Seg s2 : segs) sb.append(s2.text).append(' ');
                    msg = "✓ Gemini في " + String.format(java.util.Locale.US, "%.1f", took / 1000f) + " ث:\n" + sb.toString().trim();
                }
                Diag.log(this, "تفريغ", "تجربة Gemini: " + msg.replace('\n', ' '));
            } catch (Throwable t) { msg = "لم ينجح: " + t.getClass().getSimpleName(); }
            final String m = msg;
            runOnUiThread(() -> { b.setEnabled(true); gemStatus.setText(m); });
        }).start();
    }

    private void paintAsr() {
        if (asrStatus == null) return;
        boolean ok = Asr.modelReady(this);
        if (downloading) return;
        asrStatus.setText(ok ? "✓ النموذج جاهز — التفريغ يعمل دون إنترنت" : "النموذج غير منزّل");
        asrBtn.setText(ok ? "حذف النموذج (يوفّر 870 ميجابايت)" : "تنزيل نموذج الكلام");
    }

    private void downloadModel() {
        if (downloading) return;
        if (Asr.modelReady(this)) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage("حذف نموذج الكلام؟ تبقى التفريغات السابقة، لكن التفريغ الجديد يحتاج إلى تنزيله من جديد.")
                    .setPositiveButton("احذف", (d, w) -> { Asr.modelFile(this).delete(); paintAsr(); })
                    .setNegativeButton("لا", null).show();
            return;
        }
        downloading = true;
        asrBtn.setEnabled(false);
        asrStatus.setText("جارٍ التنزيل…");
        new Thread(() -> {
            final long[] last = {0};
            boolean ok = Asr.download(this, (done, total) -> {
                long now = System.currentTimeMillis();
                if (now - last[0] < 400) return;
                last[0] = now;
                runOnUiThread(() -> asrStatus.setText(total > 0
                        ? ("جارٍ التنزيل… " + (done * 100 / total) + "%  (" + (done >> 20) + " من " + (total >> 20) + " ميجابايت)")
                        : ("جارٍ التنزيل… " + (done >> 20) + " ميجابايت")));
            });
            runOnUiThread(() -> {
                downloading = false;
                asrBtn.setEnabled(true);
                paintAsr();
                if (!ok) {
                    asrStatus.setText("تعذّر التنزيل: " + (Asr.lastError == null ? "تأكد من الاتصال بالإنترنت وأعد المحاولة" : Asr.lastError));
                } else {
                    afterModelReady();
                }
            });
        }).start();
    }

    /** بعد تنزيل النموذج: رسالة بس. ما يتحطش حتى تسجيل في طابور التفريغ (التفريغ بزر «فرّغ» بس). */
    void afterModelReady() {
        Toast.makeText(this, "النموذج جاهز. اضغط «فرّغ» في أي تسجيل لتفريغه.", Toast.LENGTH_LONG).show();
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
        // المفعّل: الزر على اليمين والمسار أخضر (في الواجهة العربية أندرويد يقلبه لليسار فيبان كأنه مطفي)
        s.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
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

    static String sada8SizeText(int k) {
        int kb = Math.round(k * 60f / 8f * 0.97f);
        String q = k <= 8 ? "أصغر حجم، كلام واضح مع بعض الخشونة" : k <= 12 ? "أنعم بكثير، بحجم معقول" : k <= 16 ? "نقي، قريب من الأصل" : "الأنقى، يكاد يطابق الأصل";
        return k + " كيلوبت: الدقيقة نحو " + kb + " كيلوبايت · " + q;
    }

    private void applyState(TextView state, boolean on) {
        state.setText(on ? "مفعّل" : "معطّل");
        state.setTextColor(ContextCompat.getColor(this, on ? R.color.green : R.color.sub));
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
