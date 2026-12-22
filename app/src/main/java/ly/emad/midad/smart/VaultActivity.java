package ly.emad.midad.smart;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.autofill.AutofillManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** Passwords screen: tabs كلمات المرور · الدفع · معلوماتي · ملاحظات · الملء التلقائي · الإعدادات · استيراد. */
public class VaultActivity extends Activity {
    public static final String EXTRA_TAB = "tab";
    static final int REQ_CSV = 3;
    static final String[] TABS = {"كلمات المرور", "الدفع", "معلوماتي", "ملاحظات", "الملء التلقائي", "الإعدادات", "استيراد"};
    AppUi.Pal p;
    LinearLayout content, tabRow;
    int tab;
    String search = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = AppUi.pal(this);
        tab = getIntent().getIntExtra(EXTRA_TAB, 0);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        content = AppUi.page(this, "كلمات المرور");
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (tab == 4 && content != null) render();
    }

    boolean needsUnlock() { return tab <= 3 || tab == 6; }

    void render() {
        content.removeAllViews();
        tabRow = PanelUi.row(this);
        tabRow.setPadding(AppUi.dp(this, 12), 0, AppUi.dp(this, 12), AppUi.dp(this, 4));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView v = AppUi.text(this, TABS[i], 13.5f, i == tab ? Color.WHITE : p.text, i == tab);
            v.setPadding(AppUi.dp(this, 14), AppUi.dp(this, 8), AppUi.dp(this, 14), AppUi.dp(this, 8));
            v.setBackground(i == tab ? AppUi.grad(this, 0xFF2B47C9, p.g1, 99) : PanelUi.round(this, p.field, 99));
            v.setOnClickListener(x -> { tab = idx; render(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(AppUi.dp(this, 3), AppUi.dp(this, 4), AppUi.dp(this, 3), AppUi.dp(this, 4));
            tabRow.addView(v, lp);
        }
        content.addView(PanelUi.hscroll(this, tabRow));
        if (Prefs.b(this, "vault_notice", false)) {
            content.addView(AppUi.note(this, "تعذّر فتح الخزنة السابقة (تغيّر قفل الشاشة أو تلف الملف)، فبدأت خزنة جديدة."));
            Prefs.put(this, "vault_notice", false);
        }
        if (needsUnlock() && !Vault.unlocked()) {
            if (!Vault.deviceSecure(this)) {
                content.addView(AppUi.note(this, "فعّل قفل الشاشة (رمز أو نمط أو بصمة) في جوالك لتستخدم كلمات المرور."));
                content.addView(AppUi.pad(this, AppUi.primary(this, "فتح إعدادات الأمان", v -> startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS))), 16, 8));
                return;
            }
            LinearLayout card = AppUi.card(this);
            card.addView(AppUi.navRow(this, "lock", "كلمات المرور مقفلة", "افتحها بالبصمة أو رمز الجوال", v -> unlock()));
            content.addView(card, AppUi.cardLp(this));
            content.addView(AppUi.note(this, "تُحفظ مشفّرة على هذا الهاتف فقط، ولا تدخل في النسخ الاحتياطي ولا المزامنة، ولا تمر بالحافظة."));
            unlock();
            return;
        }
        switch (tab) {
            case 0: list(new int[]{Vault.ACCOUNT}, Vault.ACCOUNT); break;
            case 1: list(new int[]{Vault.CARD, Vault.IBAN}, Vault.CARD); break;
            case 2: list(new int[]{Vault.ID, Vault.ADDRESS}, Vault.ID); break;
            case 3: list(new int[]{Vault.TEXT}, Vault.TEXT); break;
            case 4: autofill(); break;
            case 5: settings(); break;
            case 6: importTab(); break;
        }
    }

    void unlock() { Vault.unlock(this, this::startActivity, () -> Net.ui(this::render)); }

    // ---------------------------------------------------------------- lists
    void list(int[] kinds, int defKind) {
        EditText s = AppUi.field(this, "ابحث…", search, false);
        s.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) { search = e.toString(); fillList(kinds); }
        });
        content.addView(AppUi.pad(this, s, 16, 6));
        LinearLayout card = AppUi.card(this);
        card.setTag("list");
        content.addView(card, AppUi.cardLp(this));
        fillList(kinds);
        LinearLayout add = PanelUi.row(this);
        for (int k : kinds) {
            TextView b = AppUi.primary(this, "إضافة " + Vault.KINDS[k], v -> edit(null, k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(AppUi.dp(this, 4), 0, AppUi.dp(this, 4), 0);
            add.addView(b, lp);
        }
        content.addView(AppUi.pad(this, add, 12, 10));
        if (defKind == Vault.CARD) content.addView(AppUi.note(this, "رمز الأمان (CVV) لا يُحفظ أبداً."));
    }

    void fillList(int[] kinds) {
        LinearLayout card = content.findViewWithTag("list");
        if (card == null) return;
        card.removeAllViews();
        List<Vault.Item> l = Vault.matching(null, null, kinds);
        String q = search.trim().toLowerCase(java.util.Locale.ROOT);
        int n = 0;
        for (Vault.Item it : l) {
            if (!q.isEmpty() && !it.title.toLowerCase(java.util.Locale.ROOT).contains(q) && !it.user.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            if (n > 0) card.addView(AppUi.divider(this));
            card.addView(AppUi.navRow(this, Vault.ICONS[it.kind], it.title.isEmpty() ? Vault.KINDS[it.kind] : it.title, it.subtitle(), v -> edit(it, it.kind)));
            n++;
        }
        if (n == 0) {
            TextView e = AppUi.text(this, Vault.items().isEmpty() ? "لا توجد عناصر بعد" : "لا توجد نتائج", 14, p.muted, false);
            e.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 18), AppUi.dp(this, 18), AppUi.dp(this, 18));
            card.addView(e);
        }
    }

    // ---------------------------------------------------------------- edit form
    void edit(Vault.Item orig, int kind) {
        final Vault.Item it = new Vault.Item();
        if (orig != null) {
            it.id = orig.id; it.kind = orig.kind; it.title = orig.title; it.user = orig.user; it.secret = orig.secret; it.extra = orig.extra;
            it.apps.addAll(orig.apps); it.used = orig.used; it.last = orig.last;
        } else it.kind = kind;
        content.removeAllViews();
        content.addView(AppUi.section(this, orig == null ? "إضافة " + Vault.KINDS[it.kind] : Vault.KINDS[it.kind]));
        LinearLayout card = AppUi.card(this);
        int pd = AppUi.dp(this, 16);
        card.setPadding(pd, pd, pd, pd);
        String[] titleHint = {"مثلاً: Gmail", "مثلاً: فيزا الراجحي", "مثلاً: الراجحي", "مثلاً: الهوية الوطنية", "مثلاً: البيت", "مثلاً: رقم العضوية"};
        EditText title = labeled(card, "الاسم", titleHint[it.kind], it.title, 0);
        EditText user = null, secret, extra = null;
        switch (it.kind) {
            case Vault.ACCOUNT:
                user = labeled(card, "اسم المستخدم أو البريد", "name@example.com", it.user, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                secret = labeled(card, "كلمة المرور", "", it.secret, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                final EditText sec = secret;
                LinearLayout pr = PanelUi.row(this);
                pr.addView(AppUi.secondary(this, "توليد كلمة مرور قوية", v -> { sec.setText(Vault.generate(16)); sec.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD); }), new LinearLayout.LayoutParams(0, -2, 1));
                pr.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
                pr.addView(AppUi.secondary(this, "إظهار", v -> sec.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)), new LinearLayout.LayoutParams(-2, -2));
                card.addView(pr, top(8));
                extra = labeled(card, "الموقع أو ملاحظة", "example.com", it.extra, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                break;
            case Vault.CARD:
                secret = labeled(card, "رقم البطاقة", "0000 0000 0000 0000", it.secret, InputType.TYPE_CLASS_NUMBER);
                user = labeled(card, "الاسم على البطاقة", "", it.user, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                extra = labeled(card, "تاريخ الانتهاء", "MM/YY", it.extra, InputType.TYPE_CLASS_DATETIME);
                card.addView(AppUi.note(this, "رمز الأمان (CVV) لا يُحفظ أبداً."));
                break;
            case Vault.IBAN:
                secret = labeled(card, "الآيبان أو رقم الحساب", "SA00 0000 0000 0000 0000 0000", it.secret, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                user = labeled(card, "اسم صاحب الحساب", "", it.user, InputType.TYPE_CLASS_TEXT);
                break;
            case Vault.ID:
                secret = labeled(card, "الرقم", "", it.secret, InputType.TYPE_CLASS_TEXT);
                extra = labeled(card, "تاريخ الانتهاء (اختياري)", "MM/YY", it.extra, InputType.TYPE_CLASS_TEXT);
                break;
            case Vault.ADDRESS:
                secret = labeled(card, "العنوان", "", it.secret, -1);
                break;
            default:
                secret = labeled(card, "النص", "", it.secret, -1);
        }
        content.addView(card, AppUi.cardLp(this));
        final EditText fu = user, fs = secret, fe = extra;
        LinearLayout btns = PanelUi.row(this);
        btns.addView(AppUi.primary(this, "حفظ", v -> {
            it.title = title.getText().toString().trim();
            if (fu != null) it.user = fu.getText().toString().trim();
            it.secret = it.kind == Vault.ADDRESS || it.kind == Vault.TEXT ? fs.getText().toString() : fs.getText().toString().trim();
            if (fe != null) it.extra = fe.getText().toString().trim();
            if (it.secret.isEmpty()) { AppUi.toast(this, "املأ الحقل الأساسي أولاً"); return; }
            if (it.kind == Vault.CARD) {
                if (!Vault.luhn(it.secret)) { AppUi.toast(this, "رقم البطاقة غير صحيح"); return; }
                if (!it.extra.isEmpty() && !Vault.expiryOk(it.extra)) { AppUi.toast(this, "اكتب تاريخ الانتهاء بالشكل MM/YY"); return; }
            }
            if (!Vault.unlocked()) { unlock(); return; }
            Vault.put(it);
            if (!Vault.save(this)) { AppUi.toast(this, "انتهت مهلة الفتح، افتح كلمات المرور مجدداً ثم احفظ"); Vault.lock(); unlock(); return; }
            AppUi.toast(this, "حُفظ");
            render();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        if (orig != null) btns.addView(AppUi.secondary(this, "حذف", v -> AppUi.dialog(this, "حذف «" + (orig.title.isEmpty() ? Vault.KINDS[orig.kind] : orig.title) + "»؟", "لا يمكن التراجع عن الحذف.", null, "حذف", () -> {
            Vault.remove(orig);
            Vault.save(this);
            render();
        }, "إلغاء")), new LinearLayout.LayoutParams(0, -2, 1));
        else btns.addView(AppUi.secondary(this, "إلغاء", v -> render()), new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(AppUi.pad(this, btns, 16, 10));
    }

    LinearLayout.LayoutParams top(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(this, dp);
        return lp;
    }

    EditText labeled(LinearLayout card, String label, String hint, String value, int type) {
        TextView l = AppUi.text(this, label, 13, p.sub, true);
        card.addView(l, top(card.getChildCount() == 0 ? 0 : 12));
        EditText e = AppUi.field(this, hint, value, type < 0);
        if (type > 0) e.setInputType(type);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        card.addView(e, top(6));
        return e;
    }

    // ---------------------------------------------------------------- autofill
    void autofill() {
        AutofillManager am = getSystemService(AutofillManager.class);
        boolean ours = am != null && am.hasEnabledAutofillServices();
        LinearLayout card = AppUi.card(this);
        card.addView(AppUi.navRow(this, "password", ours ? "مِداد هو خدمة الملء التلقائي ✓" : "اختر مِداد للملء التلقائي",
                "يملأ اسم المستخدم وكلمة المرور والبطاقات في التطبيقات بعد البصمة، ويعرض حفظ الحسابات الجديدة", v -> {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + getPackageName()));
                    try { startActivity(i); } catch (ActivityNotFoundException e) { AppUi.toast(this, "افتح إعدادات الملء التلقائي في جوالك واختر مِداد"); }
                }));
        content.addView(card, AppUi.cardLp(this));
        content.addView(AppUi.note(this, "في Chrome: الإعدادات ← خدمات الملء التلقائي ← «الملء التلقائي باستخدام خدمة أخرى»."));
    }

    // ---------------------------------------------------------------- settings
    void settings() {
        LinearLayout card = AppUi.card(this);
        card.addView(AppUi.switchRow(this, "اقتراح الحسابات والبطاقات في الشريط", "في حقول الدخول والدفع", Prefs.b(this, "vault_suggest", true), v -> Prefs.put(this, "vault_suggest", v)));
        card.addView(AppUi.divider(this));
        card.addView(AppUi.navRow(this, "lock", "قفل الآن", "يُطلب التحقق في المرة القادمة", v -> { Vault.lock(); AppUi.toast(this, "قُفلت كلمات المرور"); }));
        content.addView(card, AppUi.cardLp(this));
        content.addView(AppUi.note(this, "تُحفظ مشفّرة بمفتاح في شريحة الأمان بجوالك، ولا تدخل في النسخ الاحتياطي ولا المزامنة، وتُكتب في الحقول مباشرة دون الحافظة."));
        LinearLayout danger = AppUi.card(this);
        TextView del = AppUi.text(this, "حذف كل كلمات المرور", 15, p.danger, true);
        del.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 16), AppUi.dp(this, 18), AppUi.dp(this, 16));
        del.setOnClickListener(v -> AppUi.dialog(this, "حذف كل كلمات المرور؟", "يُحذف كل ما في الخزنة من هذا الهاتف ولا يمكن استعادته.", null, "حذف الكل", () -> {
            Vault.file(this).delete();
            KeyBox.deleteKey(KeyBox.VAULT);
            Vault.lock();
            AppUi.toast(this, "حُذفت كلمات المرور");
            tab = 0;
            render();
        }, "إلغاء"));
        danger.addView(del);
        content.addView(danger, AppUi.cardLp(this));
    }

    // ---------------------------------------------------------------- import
    void importTab() {
        LinearLayout card = AppUi.card(this);
        card.addView(AppUi.navRow(this, "upload", "استيراد من ملف CSV", "من Google وChrome وBitwarden و1Password وLastPass وFirefox", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"});
            try { startActivityForResult(i, REQ_CSV); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد مدير ملفات"); }
        }));
        content.addView(card, AppUi.cardLp(this));
        content.addView(AppUi.note(this, "صدّر كلمات المرور من التطبيق الآخر كملف CSV فيه عمود كلمة المرور، ثم اختره هنا. بعد الاستيراد احذف ملف CSV من جوالك لأنه غير مشفّر."));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CSV || res != RESULT_OK || data == null || data.getData() == null) return;
        if (!Vault.unlocked()) { AppUi.toast(this, "افتح كلمات المرور أولاً ثم استورد"); unlock(); return; }
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            byte[] b = Net.readAll(in);
            if (b.length > 5_000_000) { AppUi.toast(this, "الملف كبير جداً"); return; }
            int n = Vault.importCsv(new String(b, StandardCharsets.UTF_8));
            if (n < 0) { AppUi.dialog(this, "تعذّر الاستيراد", "الملف لا يحتوي على عمود كلمة المرور.", null, "حسناً", null, null); return; }
            if (!Vault.save(this)) { AppUi.toast(this, "انتهت مهلة الفتح، افتح كلمات المرور واستورد مجدداً"); Vault.lock(); return; }
            AppUi.dialog(this, "تم الاستيراد", "استُورد " + n + " حساباً. احذف ملف CSV من جوالك الآن لأنه غير مشفّر.", null, "حسناً", null, null);
            tab = 0;
            render();
        } catch (Exception e) { AppUi.toast(this, "تعذّرت قراءة الملف"); }
    }

}
