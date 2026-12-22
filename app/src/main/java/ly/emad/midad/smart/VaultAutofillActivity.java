package ly.emad.midad.smart;

import android.app.Activity;
import android.app.assist.AssistStructure;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.autofill.Dataset;
import android.service.autofill.FillResponse;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;

import java.util.List;

/** Fingerprint / screen-lock check for autofill, then returns the matching accounts or cards; or saves a new login. */
public class VaultAutofillActivity extends Activity {
    public static final String EXTRA_SAVE = "save";
    boolean finished;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Vault.deviceSecure(this)) { AppUi.toast(this, "فعّل قفل الشاشة لتستخدم كلمات المرور"); done(RESULT_CANCELED, null); return; }
        Vault.unlock(this, this::startActivity, () -> {
            if (getIntent().getBooleanExtra(EXTRA_SAVE, false)) save(); else fill();
        }, () -> done(RESULT_CANCELED, null));
    }

    void fill() {
        AssistStructure s = getIntent().getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE);
        if (s == null) { done(RESULT_CANCELED, null); return; }
        AutofillFields f = AutofillFields.parse(s);
        FillResponse.Builder rb = new FillResponse.Builder();
        int n = 0;
        if (f.pass != null || f.user != null) {
            List<Vault.Item> items = Vault.matching(f.pkg, f.webDomain, Vault.ACCOUNT);
            for (Vault.Item it : items) {
                if (n >= 12) break;
                Dataset.Builder d = new Dataset.Builder(VaultAutofillService.label(getPackageName(), "🔑  " + it.title + (it.user.isEmpty() ? "" : " · " + it.user)));
                boolean any = false;
                if (f.user != null && !it.user.isEmpty()) { d.setValue(f.user, AutofillValue.forText(it.user)); any = true; }
                if (f.pass != null) { d.setValue(f.pass, AutofillValue.forText(it.secret)); any = true; }
                if (!any) continue;
                rb.addDataset(d.build());
                n++;
            }
        }
        if (f.cardNumber != null) {
            for (Vault.Item it : Vault.matching(f.pkg, f.webDomain, Vault.CARD)) {
                if (n >= 16) break;
                Dataset.Builder d = new Dataset.Builder(VaultAutofillService.label(getPackageName(), "💳  " + it.title + " · " + it.subtitle()));
                d.setValue(f.cardNumber, AutofillValue.forText(it.secret.replaceAll("\\s", "")));
                if (f.cardExpiry != null && !it.extra.isEmpty()) d.setValue(f.cardExpiry, AutofillValue.forText(it.extra));
                if (f.cardName != null && !it.user.isEmpty()) d.setValue(f.cardName, AutofillValue.forText(it.user));
                rb.addDataset(d.build());
                n++;
            }
        }
        if (n == 0) { AppUi.toast(this, "لا توجد حسابات محفوظة لهذا التطبيق"); done(RESULT_CANCELED, null); return; }
        Intent reply = new Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, rb.build());
        done(RESULT_OK, reply);
    }

    void save() {
        Intent i = getIntent();
        Vault.Item it = new Vault.Item();
        it.kind = Vault.ACCOUNT;
        it.user = str(i.getStringExtra("user"));
        it.secret = str(i.getStringExtra("pass"));
        String pkg = i.getStringExtra("pkg"), dom = i.getStringExtra("domain");
        it.extra = dom == null ? "" : dom;
        it.title = dom != null && !dom.isEmpty() ? Vault.host(dom) : appName(pkg);
        if (pkg != null) it.apps.add(pkg);
        for (Vault.Item x : Vault.items())
            if (x.kind == Vault.ACCOUNT && x.user.equals(it.user) && (x.apps.contains(pkg) || x.title.equals(it.title))) { x.secret = it.secret; it = null; break; }
        if (it != null) Vault.put(it);
        AppUi.toast(this, Vault.save(this) ? "حُفظ في كلمات المرور" : "تعذّر الحفظ");
        done(RESULT_OK, null);
    }

    String appName(String pkg) {
        if (pkg == null) return "";
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) { return pkg; }
    }

    static String str(String s) { return s == null ? "" : s; }

    void done(int code, Intent data) {
        if (finished) return;
        finished = true;
        setResult(code, data);
        finish();
        overridePendingTransition(0, 0);
    }
}
