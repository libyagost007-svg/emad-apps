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
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** Keyboard Pass: locked card until the fingerprint / screen lock, then search, the four kinds (كلمات المرور · الدفع ·
 *  معلوماتي · ملاحظات) with their list, and the sections الإعدادات, استيراد, الملء التلقائي — the order of the original screen. */
public class VaultActivity extends Activity {
    public static final String EXTRA_TAB = "tab", EXTRA_IMPORT = "import";
    public static final int IMPORT_CSV = 1, IMPORT_SPASS = 2;
    static final int REQ_CSV = 3, REQ_SPASS = 4;
    static final String[] TABS = {"كلمات المرور", "الدفع", "معلوماتي", "ملاحظات"};
    static final int[][] TAB_KINDS = {{Vault.ACCOUNT}, {Vault.CARD, Vault.IBAN}, {Vault.ID, Vault.ADDRESS}, {Vault.TEXT}};
    AppUi.Pal p;
    LinearLayout content;
    int tab;
    int pendingImport;
    String search = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = AppUi.pal(this);
        tab = Math.max(0, Math.min(3, getIntent().getIntExtra(EXTRA_TAB, 0)));
        pendingImport = b == null ? getIntent().getIntExtra(EXTRA_IMPORT, 0) : 0;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        content = AppUi.page(this, "Keyboard Pass");
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (content != null && Vault.unlocked() && !editing) render();
    }

    boolean editing;

    void render() {
        editing = false;
        content.removeAllViews();
        if (!Vault.unlocked()) { locked(); return; }
        if (pendingImport != 0) { int k = pendingImport; pendingImport = 0; startImport(k); }
        // search
        EditText s = AppUi.field(this, "ابحث…", search, false);
        s.setContentDescription("ابحث في Keyboard Pass");
        content.addView(AppUi.pad(this, s, 16, 6));
        LinearLayout tabsBox = PanelUi.col(this);
        content.addView(tabsBox);
        LinearLayout card = AppUi.card(this);
        card.setTag("list");
        content.addView(card, AppUi.cardLp(this));
        LinearLayout addRow = PanelUi.row(this);
        content.addView(AppUi.pad(this, addRow, 12, 10));
        TextView cvv = (TextView) AppUi.note(this, "رمز الأمان (CVV) لا يُحفظ أبداً.");
        content.addView(cvv);
        Runnable fill = () -> {
            boolean searching = !search.trim().isEmpty();
            tabsBox.removeAllViews();
            if (!searching) tabsBox.addView(PanelUi.hscroll(this, tabRow()));
            int[] kinds = searching ? new int[]{Vault.ACCOUNT, Vault.CARD, Vault.IBAN, Vault.ID, Vault.ADDRESS, Vault.TEXT} : TAB_KINDS[tab];
            fillList(kinds);
            addRow.removeAllViews();
            addRow.setVisibility(searching ? View.GONE : View.VISIBLE);
            for (int k : TAB_KINDS[tab]) {
                TextView b = AppUi.primary(this, "إضافة " + Vault.KINDS[k], v -> edit(null, k));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(AppUi.dp(this, 4), 0, AppUi.dp(this, 4), 0);
                addRow.addView(b, lp);
            }
            cvv.setVisibility(!searching && tab == 1 ? View.VISIBLE : View.GONE);
        };
        s.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) { search = e.toString(); fill.run(); }
        });
        tabFill = fill;
        fill.run();
        settings();
        importSection();
        autofill();
        content.addView(AppUi.note(this, "في الكيبورد: زر «كلمات المرور» في الشريط يعرض Keyboard Pass، ويتعلم في أي تطبيق تستخدم كل حساب فيقترحه فيه أولاً."));
    }

    Runnable tabFill;

    LinearLayout tabRow() {
        LinearLayout row = PanelUi.row(this);
        row.setPadding(AppUi.dp(this, 12), 0, AppUi.dp(this, 12), AppUi.dp(this, 4));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView v = AppUi.text(this, TABS[i], 13.5f, i == tab ? Color.WHITE : p.text, i == tab);
            v.setPadding(AppUi.dp(this, 14), AppUi.dp(this, 8), AppUi.dp(this, 14), AppUi.dp(this, 8));
            v.setBackground(i == tab ? AppUi.grad(this, 0xFF2B47C9, p.g1, 99) : PanelUi.round(this, p.field, 99));
            v.setOnClickListener(x -> { tab = idx; if (tabFill != null) tabFill.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(AppUi.dp(this, 3), AppUi.dp(this, 4), AppUi.dp(this, 3), AppUi.dp(this, 4));
            row.addView(v, lp);
        }
        return row;
    }

    /** «Keyboard Pass مقفل»: icon, text, «فتح Keyboard Pass» (or the screen-lock notice). */
    void locked() {
        LinearLayout box = PanelUi.col(this);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        box.setPadding(AppUi.dp(this, 24), AppUi.dp(this, 48), AppUi.dp(this, 24), 0);
        IconView iv = new IconView(this, "lock", p.accent, AppUi.dp(this, 44));
        iv.setBackground(PanelUi.round(this, (p.accent & 0x00FFFFFF) | 0x29000000, 99));
        box.addView(iv, new LinearLayout.LayoutParams(AppUi.dp(this, 84), AppUi.dp(this, 84)));
        TextView t = AppUi.text(this, "Keyboard Pass مقفل", 19, p.text, true);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(0, AppUi.dp(this, 16), 0, 0);
        box.addView(t);
        boolean secure = Vault.deviceSecure(this);
        TextView s = AppUi.text(this, secure ? "افتحها بالبصمة أو رمز قفل الهاتف." : "فعّل قفل الشاشة (رمز أو نمط أو بصمة) في جوالك لتستخدم Keyboard Pass.", 14, p.sub, false);
        s.setGravity(android.view.Gravity.CENTER);
        s.setPadding(0, AppUi.dp(this, 6), 0, AppUi.dp(this, 20));
        box.addView(s);
        if (secure) box.addView(AppUi.primary(this, "فتح Keyboard Pass", v -> unlock()), new LinearLayout.LayoutParams(-1, -2));
        else box.addView(AppUi.primary(this, "فتح إعدادات الأمان", v -> startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS))), new LinearLayout.LayoutParams(-1, -2));
        content.addView(box);
        if (secure) unlock();
    }

    void unlock() { Vault.unlock(this, this::startActivity, () -> Net.ui(this::render)); }

    // ---------------------------------------------------------------- lists
    void fillList(int[] kinds) {
        LinearLayout card = content.findViewWithTag("list");
        if (card == null) return;
        card.removeAllViews();
        List<Vault.Item> l = Vault.matching(null, null, kinds);
        String q = search.trim().toLowerCase(java.util.Locale.ROOT);
        int n = 0;
        for (Vault.Item it : l) {
            if (!q.isEmpty() && !it.title.toLowerCase(java.util.Locale.ROOT).contains(q) && !it.user.toLowerCase(java.util.Locale.ROOT).contains(q)
                    && !it.extra.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            if (n > 0) card.addView(AppUi.divider(this));
            card.addView(AppUi.navRow(this, Vault.ICONS[it.kind], it.title.isEmpty() ? Vault.KINDS[it.kind] : it.title, it.subtitle(), v -> edit(it, it.kind)));
            n++;
        }
        if (n == 0) {
            TextView e = AppUi.text(this, q.isEmpty() ? "لا توجد عناصر بعد" : "لا توجد نتائج", 14, p.muted, false);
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
        editing = true;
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

    // ---------------------------------------------------------------- الإعدادات
    void settings() {
        content.addView(AppUi.section(this, "الإعدادات"));
        LinearLayout card = AppUi.card(this);
        TextView n = AppUi.text(this, "تُحفظ مشفّرة على هذا الهاتف فقط ولا تخرج منه: لا تُنسخ احتياطياً ولا تُزامَن. تكتبها من الكيبورد بالبصمة أو رمز القفل، دون أن تمر على الحافظة.", 12.5f, p.sub, false);
        n.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 12), AppUi.dp(this, 18), AppUi.dp(this, 10));
        card.addView(n);
        if (Prefs.b(this, "vault_notice", false)) {
            card.addView(AppUi.divider(this));
            TextView w = AppUi.text(this, "تعذّر فتح ما حُفظ سابقاً على هذا الهاتف (بعد إعادة تثبيت التطبيق مثلاً)، فبدأ Keyboard Pass من جديد.", 12.5f, p.danger, false);
            w.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 10), AppUi.dp(this, 18), AppUi.dp(this, 10));
            card.addView(w);
        }
        card.addView(AppUi.divider(this));
        card.addView(AppUi.switchRow(this, "اقتراح الحسابات وبطاقات الدفع", "يقترح Keyboard Pass حساباتك في حقول تسجيل الدخول وبطاقاتك في حقول الدفع التي يتعرّف عليها.",
                Prefs.b(this, "vault_suggest", true), v -> Prefs.put(this, "vault_suggest", v)));
        content.addView(card, AppUi.cardLp(this));
    }

    // ---------------------------------------------------------------- استيراد
    void importSection() {
        content.addView(AppUi.section(this, "استيراد"));
        LinearLayout card = AppUi.card(this);
        card.addView(AppUi.navRow(this, "upload", "من ملف CSV", "من Google وChrome وBitwarden و1Password وLastPass وFirefox", v -> startImport(IMPORT_CSV)));
        card.addView(AppUi.divider(this));
        card.addView(AppUi.navRow(this, "password", "من Samsung Pass", "ملف \u200e.spass\u200e تصدّره من Samsung Pass بكلمة مرور تختارها", v -> startImport(IMPORT_SPASS)));
        card.addView(AppUi.divider(this));
        TextView n = AppUi.text(this, "بعد الاستيراد احذف ملف التصدير من جوالك: ملف CSV يحفظ كلمات المرور بلا تشفير.", 12.5f, p.sub, false);
        n.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 10), AppUi.dp(this, 18), AppUi.dp(this, 12));
        card.addView(n);
        content.addView(card, AppUi.cardLp(this));
    }

    void startImport(int kind) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (kind == IMPORT_CSV) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"});
        try { startActivityForResult(i, kind == IMPORT_CSV ? REQ_CSV : REQ_SPASS); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد مدير ملفات"); }
    }

    // ---------------------------------------------------------------- الملء التلقائي
    void autofill() {
        content.addView(AppUi.section(this, "الملء التلقائي"));
        boolean ours = SmartPages.autofillOurs(this);
        LinearLayout card = AppUi.card(this);
        TextView n = AppUi.text(this, "اجعل مِداد خدمة الملء التلقائي في هاتفك: يعبّي اسم المستخدم وكلمة المرور معاً في التطبيقات والمواقع بالبصمة، ويعرض حفظ كل حساب جديد تسجّل به. الهاتف يسمح بخدمة واحدة، فتحل محل Google أو Samsung Pass.", 12.5f, p.sub, false);
        n.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 12), AppUi.dp(this, 18), AppUi.dp(this, 10));
        card.addView(n);
        card.addView(AppUi.divider(this));
        card.addView(AppUi.navRow(this, "password", ours ? "مِداد هو خدمة الملء التلقائي" : "اختيار مِداد للملء التلقائي",
                ours ? "مفعّل. اضغط لتغييره من إعدادات الهاتف" : "من إعدادات الهاتف", v -> SmartPages.pickAutofill(this)));
        if (ours) {
            card.addView(AppUi.divider(this));
            TextView c = AppUi.text(this, "في Chrome: الإعدادات ← خدمة الملء التلقائي ← «الملء التلقائي باستخدام خدمة أخرى»، ليعمل في المواقع أيضاً.", 12.5f, p.sub, false);
            c.setPadding(AppUi.dp(this, 18), AppUi.dp(this, 10), AppUi.dp(this, 18), AppUi.dp(this, 12));
            card.addView(c);
        }
        content.addView(card, AppUi.cardLp(this));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (!Vault.unlocked()) { AppUi.toast(this, "افتح Keyboard Pass أولاً ثم استورد"); unlock(); return; }
        byte[] b;
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            if (in == null) { AppUi.toast(this, "تعذّر فتح الملف."); return; }
            b = Net.readAll(in);
        } catch (Exception e) { AppUi.toast(this, "تعذّر فتح الملف."); return; }
        if (b.length > 20_000_000) { AppUi.toast(this, "الملف كبير جداً."); return; }
        String text = new String(b, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        if (req == REQ_SPASS) { spassPassword(text); return; }
        if (req != REQ_CSV) return;
        int n = Vault.importCsv(text);
        if (n < 0) { AppUi.dialog(this, "تعذّر الاستيراد", "الملف لا يحتوي على عمود كلمة المرور.", null, "حسناً", null, null); return; }
        imported(n);
    }

    void imported(int n) {
        if (!Vault.save(this)) { AppUi.toast(this, "انتهت مهلة الفتح، افتح Keyboard Pass واستورد مجدداً"); Vault.lock(); return; }
        AppUi.dialog(this, "تم الاستيراد", n == 0 ? "كل الحسابات في الملف موجودة من قبل." : "استُورد " + n + " حساباً. احذف ملف التصدير من جوالك الآن لأنه غير مشفّر.", null, "حسناً", null, null);
        tab = 0;
        search = "";
        render();
    }

    /** Asks the .spass file's password, then decrypts off the main thread (70,000 PBKDF2 rounds). */
    void spassPassword(String text) {
        EditText e = AppUi.field(this, "كلمة مرور الملف", "", false);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AppUi.dialog(this, "من Samsung Pass", "اكتب كلمة المرور التي اخترتها عند التصدير من Samsung Pass.", e, "استيراد", () -> {
            char[] pw = e.getText().toString().toCharArray();
            AppUi.toast(this, "جارٍ الاستيراد…");
            Net.io(() -> {
                int n; String err = null;
                try { n = Vault.importSamsungPass(text, pw); } catch (Exception ex) { n = -1; err = ex.getMessage(); }
                java.util.Arrays.fill(pw, '\0');
                final int fn = n; final String ferr = err;
                Net.ui(() -> {
                    if (fn < 0) AppUi.dialog(this, "تعذّر الاستيراد", ferr == null ? "هذا ليس ملف Samsung Pass" : ferr, null, "حسناً", null, null);
                    else imported(fn);
                });
            });
        }, "إلغاء");
    }

}
