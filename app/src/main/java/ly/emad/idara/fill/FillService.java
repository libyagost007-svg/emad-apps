package ly.emad.idara.fill;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveInfo;
import android.service.autofill.SaveRequest;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ly.emad.roam.R;

/**
 * «إدارة» 1.6: خدمة التعبئة الرسمية في أندرويد. النظام يشغّلها عندما تضغط خانة كتابة، ثم يوقفها: لا عمل في الخلفية.
 * خانة رقم الهاتف: كل أرقامك المحفوظة، والثابت أولًا. خانة كلمة المرور: أسماء كلمات هذا التطبيق نفسه، وتُملأ بعد البصمة.
 * لا تضغط زر الدخول أبدًا، ولا تتجاوز تطبيقًا يمنع التعبئة: أندرويد لا يستدعيها فيه أصلًا.
 */
public class FillService extends AutofillService {
    /** شاشات فيها أرقام غيرك أو قفل الهاتف نفسه: لا نظهر فيها. */
    private static final Set<String> QUIET = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", "com.android.contacts", "com.google.android.contacts",
            "com.samsung.android.app.contacts", "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.phone"));

    /** للاختبارات: آخر طلب (الحزمة وأنواع الخانات فقط، بلا أي قيمة). */
    static volatile String trace = "";
    static volatile int calls;
    private static int req = 100;

    static boolean quiet(Context c, String pkg) { return pkg.isEmpty() || pkg.equals(c.getPackageName()) || QUIET.contains(pkg); }

    @Override public void onFillRequest(FillRequest r, CancellationSignal cancel, FillCallback cb) {
        FillResponse out = null;
        try {
            List<FillContext> l = r.getFillContexts();
            FillContext last = l.get(l.size() - 1);
            Page p = new Page(last.getStructure());
            boolean manual = (r.getFlags() & FillRequest.FLAG_MANUAL_REQUEST) != 0;
            StringBuilder t = new StringBuilder(p.pkg).append(manual ? " manual" : "").append(r.getInlineSuggestionsRequest() != null ? " inline" : "");
            for (Page.Field f : p.fields) t.append(' ').append(f.id.equals(last.getFocusedId()) ? "*" : "").append(f.kind).append(f.domain.isEmpty() ? "" : "@" + f.domain);
            trace = t.toString();
            calls++;
            if (!quiet(this, p.pkg)) out = build(p, last.getFocusedId(), manual);
        } catch (RuntimeException e) { trace = "error " + e.getClass().getSimpleName(); }
        cb.onSuccess(out);
    }

    private FillResponse build(Page p, AutofillId focus, boolean manual) {
        Vault v = Vault.get(this);
        FillResponse.Builder b = new FillResponse.Builder();
        int rows = 0;
        boolean known = false;
        for (Vault.Secret s : v.secrets) for (Vault.Link k : s.links) if (k.pkg.equals(p.pkg)) known = true;
        if (known) Seen.mark(this, p.pkg);
        for (Page.Field f : p.fields) {
            if (f.kind == Fields.PHONE) rows += phones(b, v, p, f);
            else if (f.kind == Fields.PASSWORD) { if (!nameless(p, f)) rows += passwords(b, v, p, f); }
            else if (f.id.equals(focus) && !nameless(p, f) && (manual || f.kind == Fields.UNKNOWN && (known || f.f.withPassword))) {
                b.addDataset(door(f, p, "اختر رقمًا أو كلمة مرور", "من محفوظات إدارة", R.drawable.fill_key, GateActivity.PICK));
                rows++;
            }
        }
        SaveInfo save = saver(v, p);
        if (save != null) b.setSaveInfo(save);
        return rows == 0 && save == null ? null : b.build();
    }

    /** متصفح لم يقل أي موقع مفتوح: لا نعرض كلمة مرور، فقد تكون الصفحة أي صفحة. */
    private boolean nameless(Page p, Page.Field f) { return f.web && f.domain.isEmpty() && browser(this, p.pkg); }

    static boolean browser(Context c, String pkg) {
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
        try { return !c.getPackageManager().queryIntentActivities(i, android.content.pm.PackageManager.MATCH_ALL).isEmpty(); } catch (RuntimeException e) { return true; }
    }

    private int phones(FillResponse.Builder b, Vault v, Page p, Page.Field f) {
        int n = 0;
        for (Vault.Phone x : v.ordered()) {
            if (n >= 12) break;
            String value = Fields.forField(x.number, f.maxLen, f.around);
            RemoteViews row = row(this, x.number, x.fixed ? (x.name.isEmpty() ? "الرقم الثابت" : x.name + " · ثابت") : x.name.isEmpty() ? "رقم محفوظ" : x.name, R.drawable.fill_phone, true);
            b.addDataset(new Dataset.Builder(row).setValue(f.id, AutofillValue.forText(value), java.util.regex.Pattern.compile(Fields.stays(value))).build());
            n++;
        }
        // دعوة الحفظ في صفحات الدخول فقط، حتى لا نزعجك في كل خانة هاتف
        if (n == 0 && !f.f.withPassword) return 0;
        if (n == 0) b.addDataset(door(f, p, "احفظ رقم هاتفك", "ليظهر هنا في كل مرة", R.drawable.fill_add, GateActivity.ADD_PHONE));
        return Math.max(1, n);
    }

    private int passwords(FillResponse.Builder b, Vault v, Page p, Page.Field f) {
        int n = 0;
        for (Vault.Secret s : v.forApp(p.pkg, f.domain)) {
            Intent i = gate(f, p, GateActivity.FILL).putExtra("secret", s.id);
            RemoteViews row = row(this, s.name.isEmpty() ? "كلمة مرور" : s.name, "••••••••  ·  تُملأ بعد البصمة", R.drawable.fill_lock, false);
            b.addDataset(new Dataset.Builder(row).setValue(f.id, null).setAuthentication(sender(this, i)).build());
            n++;
        }
        if (n == 0 && v.impostor(p.pkg)) {
            b.addDataset(door(f, p, "لن تُعرض كلمة المرور هنا", "توقيع هذا التطبيق تغيّر. اضغط للتفاصيل", R.drawable.fill_warn, GateActivity.WARN));
            return 1;
        }
        boolean any = false;
        for (Vault.Secret s : v.secrets) if (!s.box.isEmpty()) any = true;
        if (any) b.addDataset(door(f, p, n == 0 ? "اختر كلمة مرور" : "كلمات مرور أخرى", "من محفوظات إدارة", R.drawable.fill_key, GateActivity.PICK));
        else b.addDataset(door(f, p, "احفظ كلمة مرور هذا التطبيق", "ليظهر اسمها هنا في كل مرة", R.drawable.fill_add, GateActivity.ADD_SECRET));
        return n + 1;
    }

    /** سطر يفتح شاشة صغيرة من إدارة بدل أن يملأ مباشرة. */
    private Dataset door(Page.Field f, Page p, String title, String sub, int icon, String mode) {
        return new Dataset.Builder(row(this, title, sub, icon, false)).setValue(f.id, null).setAuthentication(sender(this, gate(f, p, mode))).build();
    }

    private Intent gate(Page.Field f, Page p, String mode) {
        return new Intent(this, GateActivity.class).setAction(mode).putExtra("pkg", p.pkg).putExtra("domain", f.domain)
                .putExtra("id", f.id).putExtra("max", f.maxLen).putExtra("around", f.around).putExtra("kind", f.kind);
    }

    static IntentSender sender(Context c, Intent i) {
        // قابل للتعديل لأن أندرويد يضيف إليه حالة الصفحة؛ الوجهة صريحة وغير مفتوحة لتطبيقات أخرى
        return PendingIntent.getActivity(c, req++ & 0xffff, i, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender();
    }

    static RemoteViews row(Context c, String title, String sub, int icon, boolean ltr) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.fill_row);
        v.setTextViewText(R.id.fill_title, ltr ? "\u2066" + title + "\u2069" : title);
        v.setTextViewText(R.id.fill_sub, sub);
        v.setImageViewResource(R.id.fill_icon, icon);
        return v;
    }

    // ===== الحفظ بعد أن تكتبها بنفسك في التطبيق =====
    private SaveInfo saver(Vault v, Page p) {
        Page.Field pass = p.first(Fields.PASSWORD), phone = p.first(Fields.PHONE);
        if (pass == null || nameless(p, pass) || v.broken || v.never.contains(p.pkg) || !Vault.locked(this) || v.impostor(p.pkg) || !v.forApp(p.pkg, pass.domain).isEmpty()) return null;
        SaveInfo.Builder s = new SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, new AutofillId[]{pass.id})
                .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
                .setDescription("تُحفظ مشفّرة في هاتفك فقط، ولا تُملأ إلا بعد البصمة.");
        if (phone != null) s.setOptionalIds(new AutofillId[]{phone.id});
        Intent n = new Intent(this, NeverReceiver.class).putExtra("pkg", p.pkg);
        s.setNegativeAction(SaveInfo.NEGATIVE_BUTTON_STYLE_NEVER, PendingIntent.getBroadcast(this, p.pkg.hashCode(), n,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE).getIntentSender());
        return s.build();
    }

    @Override public void onSaveRequest(SaveRequest r, SaveCallback cb) {
        String pass = "", phone = "", pkg = "", domain = "";
        for (FillContext x : r.getFillContexts()) {
            Page p = new Page(x.getStructure());
            pkg = p.pkg;
            for (Page.Field f : p.fields) {
                if (f.text.isEmpty()) continue;
                if (f.kind == Fields.PASSWORD) { pass = f.text; domain = f.domain; }
                else if (f.kind == Fields.PHONE) phone = f.text;
            }
        }
        if (pass.isEmpty() || quiet(this, pkg)) { cb.onSuccess(); return; }
        boolean ok = store(this, pkg, domain, phone, pass);
        cb.onSuccess();
        try { Toast.makeText(this, ok ? "حُفظت كلمة المرور في «إدارة»" : "لم تُحفظ كلمة المرور", Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) { }
    }

    static boolean store(Context c, String pkg, String domain, String phone, String pass) {
        Vault v = Vault.get(c);
        try {
            if (!Vault.locked(c) || v.broken) return false;
            Vault.Secret s = null;
            String tag = Vault.tag(pass);
            for (Vault.Secret x : v.forApp(pkg, domain)) if (x.tag.equals(tag)) s = x;
            if (s == null) {
                s = new Vault.Secret();
                s.id = Vault.newId();
                s.name = Vault.appName(c, pkg);
                v.seal(s, pass);
                if (v.link(s, pkg, domain) == null) return false;
                v.secrets.add(s);
            }
            if (Fields.validPhone(phone) && v.phoneOf(phone) == null) {
                Vault.Phone p = new Vault.Phone();
                p.id = Vault.newId();
                p.number = Fields.local(phone) != null ? Fields.local(phone) : Fields.digits(phone);
                p.fixed = v.phones.isEmpty();
                v.phones.add(p);
            }
            return v.save();
        } catch (GeneralSecurityException | RuntimeException e) { return false; }
    }

    /** «أبدًا» في سؤال الحفظ: لا نسأل مرة ثانية في هذا التطبيق. */
    public static class NeverReceiver extends android.content.BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String p = i.getStringExtra("pkg");
            Vault v = Vault.get(c);
            if (p != null && !v.never.contains(p)) { v.never.add(p); v.save(); }
        }
    }

    /** آخر مرة طلب فيها تطبيق مربوط التعبئة: نعرف منها أنه يقبلها، وإلا نقول لصاحبها إنه قد يمنعها. */
    static final class Seen {
        static void mark(Context c, String pkg) { c.getSharedPreferences("idara_fill", MODE_PRIVATE).edit().putLong("seen_" + pkg, System.currentTimeMillis()).apply(); }
        static boolean ever(Context c, String pkg) { return c.getSharedPreferences("idara_fill", MODE_PRIVATE).contains("seen_" + pkg); }
    }
}
