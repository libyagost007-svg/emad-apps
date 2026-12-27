package ly.emad.idara.fill;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.service.autofill.Dataset;
import android.view.View;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.roam.R;
import ly.emad.roam.Ui;

/**
 * تظهر فوق التطبيق عندما تختار سطرًا يحتاجك: البصمة، أو الاختيار من كل المحفوظات، أو حفظ جديد.
 * ترجع قيمة واحدة لخانة واحدة، ولا تضغط أي زر في التطبيق.
 */
public class GateActivity extends Activity {
    static final String FILL = "fill", PICK = "pick", WARN = "warn", ADD_PHONE = "add_phone", ADD_SECRET = "add_secret";
    static final String DEAD_TITLE = "تعذّر فتح كلمات المرور";
    static final String DEAD_TEXT = "أُلغي قفل الشاشة بعد حفظها، فأوقف الهاتف مفتاحها نهائيًا، ولا يستطيع أحد فتحها. اكتبها من جديد في إدارة. أرقام الهاتف باقية.";
    private String pkg, domain, around;
    private AutofillId id;
    private int max;
    private Dialog shown;
    private CancellationSignal prompt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        ly.emad.roam.BuildInfo.read(this);
        Look.guard(getWindow());
        setResult(RESULT_CANCELED);
        Intent i = getIntent();
        pkg = s(i.getStringExtra("pkg")); domain = s(i.getStringExtra("domain")); around = s(i.getStringExtra("around"));
        id = i.getParcelableExtra("id");
        max = i.getIntExtra("max", -1);
        String m = s(i.getAction());
        Vault v = Vault.get(this);
        if (id == null || pkg.isEmpty()) { finish(); return; }
        if (m.equals(FILL)) {
            Vault.Secret x = v.secret(s(i.getStringExtra("secret")));
            // نتأكد من جديد: التطبيق نفسه بتوقيعه نفسه، وقت التعبئة لا وقت العرض
            if (x == null || v.linkOf(x, pkg, domain) == null) { finish(); return; }
            unlock(x);
        } else if (m.equals(ADD_PHONE) || m.equals(ADD_SECRET)) {
            if (b == null) startActivityForResult(new Intent(this, EditActivity.class).putExtra("type", m.equals(ADD_PHONE) ? "phone" : "secret")
                    .putExtra("pkg", pkg).putExtra("domain", domain), 1);
        } else if (m.equals(WARN)) warn();
        else pick(v);
    }

    private static String s(String x) { return x == null ? "" : x; }

    private void show(Dialog d) { shown = d; d.setOnDismissListener(x -> { if (shown == d) finish(); }); d.show(); }

    private void unlock(Vault.Secret x) {
        shown = null;
        prompt = Unlock.ask(this, x, "ليُملأ في " + where(), this::done, why -> {
            if (why.equals(Unlock.CANCEL)) { finish(); return; }
            show(Look.message(this, DEAD_TITLE, DEAD_TEXT, "حسنًا", null));
        });
    }

    private String where() { return domain.isEmpty() ? Vault.appName(this, pkg) : domain; }

    private void done(String value) {
        // العرض مطلوب في الكائن فقط؛ القائمة أُغلقت ولا يظهر منه شيء
        Dataset d = new Dataset.Builder(FillService.row(this, " ", " ", R.drawable.fill_key, false)).setValue(id, AutofillValue.forText(value)).build();
        Intent r = new Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, d)
                .putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT_EPHEMERAL_DATASET, true);
        setResult(RESULT_OK, r);
        finish();
    }

    private void pick(Vault v) {
        LinearLayout b = Look.col(this);
        b.addView(Ui.text(this, "اختر من محفوظاتك", 19, Ui.bold, Ui.GOLD1));
        b.addView(Ui.text(this, "ليُملأ في " + where(), 13, Ui.reg, Ui.MUTED), Look.lp(this, 4));
        LinearLayout list = Look.col(this);
        ScrollView sc = new ScrollView(this);
        sc.addView(list);
        int kind = getIntent().getIntExtra("kind", 0), n = 0;
        if (kind != Fields.PASSWORD) for (Vault.Phone p : v.ordered()) {
            list.addView(item("\u2066" + p.number + "\u2069", p.fixed ? "الرقم الثابت" : p.name.isEmpty() ? "رقم محفوظ" : p.name, R.drawable.fill_phone,
                    x -> { keep(); done(Fields.forField(p.number, max, around)); }), Look.lp(this, 8));
            n++;
        }
        for (Vault.Secret s : v.secrets) {
            if (s.box.isEmpty()) continue;
            boolean mine = v.linkOf(s, pkg, domain) != null;
            list.addView(item(s.name.isEmpty() ? "كلمة مرور" : s.name, mine ? "••••••••  ·  لهذا التطبيق" : "••••••••  ·  غير مربوطة بهذا التطبيق", R.drawable.fill_lock,
                    x -> { keep(); if (mine) unlock(s); else confirm(v, s); }), Look.lp(this, 8));
            n++;
        }
        if (n == 0) list.addView(Ui.text(this, "لا توجد محفوظات بعد.", 14, Ui.reg, Ui.TEXT), Look.lp(this, 8));
        b.addView(sc, new LinearLayout.LayoutParams(-1, n > 5 ? Look.dp(this, 360) : -2));
        Dialog d = Look.sheet(this, b);
        b.addView(Look.dark(this, "إلغاء", Ui.GOLD1, x -> d.dismiss()), Look.lp(this, 14));
        show(d);
    }

    /** نغلق الورقة ونكمل، بلا أن يُغلق الإغلاقُ الشاشة كلها. */
    private void keep() { Dialog d = shown; shown = null; if (d != null) d.dismiss(); }

    private void confirm(Vault v, Vault.Secret s) {
        LinearLayout b = Look.col(this);
        b.addView(Ui.text(this, "تأكد من التطبيق أولًا", 19, Ui.bold, Ui.GOLD1));
        b.addView(Ui.text(this, "كلمة المرور «" + s.name + "» لم تُستعمل هنا من قبل. أكمل فقط إن كنت أنت من فتح هذا التطبيق وتثق به:", 14, Ui.reg, Ui.TEXT), Look.lp(this, 8));
        LinearLayout c = Look.card(this);
        c.addView(Ui.text(this, where(), 16, Ui.bold, Ui.TEXT));
        c.addView(Ui.text(this, "\u2066" + pkg + "\u2069", 12, Ui.reg, Ui.MUTED), Look.lp(this, 2));
        b.addView(c, Look.lp(this, 12));
        Dialog d = Look.sheet(this, b);
        TextView go = Look.gold(this, "ربطها بهذا التطبيق وملؤها", x -> {
            keep();
            if (v.link(s, pkg, domain) == null) { finish(); return; }
            v.save();
            unlock(s);
        });
        b.addView(go, Look.lp(this, 16));
        b.addView(Look.dark(this, "إلغاء", Ui.GOLD1, x -> d.dismiss()), Look.lp(this, 10));
        show(d);
    }

    private void warn() {
        show(Look.message(this, "لم نعرض كلمة مرورك",
                "حُفظت كلمة المرور لتطبيق بالاسم نفسه لكن بتوقيع آخر. قد يكون هذا تطبيقًا يقلّد الأصلي، أو نسخة من مكان آخر. نزّل التطبيق من متجره الرسمي. وإن كنت واثقًا منه، فاربط كلمة المرور به من «المحفوظات» في إدارة.",
                "حسنًا", null));
    }

    private View item(String t, String sub, int icon, View.OnClickListener go) {
        LinearLayout r = Look.line(this);
        r.setPadding(Look.dp(this, 12), Look.dp(this, 10), Look.dp(this, 12), Look.dp(this, 10));
        r.setBackground(Ui.round(this, 0xFF141D2F, 0x40C79A3E, 1, 16));
        r.addView(Look.icon(this, icon, 38));
        LinearLayout c = Look.col(this);
        c.addView(ly.emad.roam.Txt.name(Ui.text(this, t, 16, Ui.bold, Ui.TEXT)));
        c.addView(Ui.text(this, sub, 12, Ui.reg, Ui.MUTED), Look.lp(this, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(Look.dp(this, 12));
        r.addView(c, lp);
        r.setOnClickListener(v -> { Ui.buzz(this, false); go.onClick(v); });
        return r;
    }

    @Override protected void onActivityResult(int q, int r, Intent d) {
        // رجع من شاشة الحفظ: الرقم يُملأ مباشرة، وكلمة المرور بعد البصمة
        Vault v = Vault.get(this);
        String x = d == null ? null : d.getStringExtra("saved");
        if (r != RESULT_OK || x == null) { finish(); return; }
        for (Vault.Phone p : v.phones) if (p.id.equals(x)) { done(Fields.forField(p.number, max, around)); return; }
        Vault.Secret s = v.secret(x);
        if (s != null && v.linkOf(s, pkg, domain) != null) unlock(s); else finish();
    }

    @Override protected void onDestroy() { Dialog d = shown; shown = null; if (d != null) d.dismiss(); if (prompt != null) prompt.cancel(); super.onDestroy(); }
}
