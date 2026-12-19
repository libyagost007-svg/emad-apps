package ly.emad.rasaili;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.text.InputType;
import android.widget.EditText;

import java.util.HashSet;
import java.util.Set;

/** القفل بالبصمة (أو رمز الجهاز) ورمز المحادثات المخفية. */
final class Lock {
    private Lock() { }

    /** المحادثات التي فُتحت في هذه الجلسة (تُقفل من جديد عند إغلاق التطبيق). */
    static final Set<String> unlocked = new HashSet<>();

    static void auth(Activity a, String title, Runnable ok, Runnable fail) {
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a).setTitle(title).setSubtitle("رسائلي");
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT == 29) {
                //noinspection deprecation
                b.setDeviceCredentialAllowed(true);
            } else {
                b.setNegativeButton("إلغاء", a.getMainExecutor(), (d, w) -> { if (fail != null) fail.run(); });
            }
            b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { ok.run(); }
                @Override public void onAuthenticationError(int code, CharSequence msg) { if (fail != null) fail.run(); }
            });
        } catch (Exception e) {
            // جهاز بدون قفل شاشة: نطلب من المستخدم ضبط قفل الشاشة أولاً
            Ui.toast(a, "اضبط قفل الشاشة أو البصمة في الجوال أولاً");
            if (fail != null) fail.run();
        }
    }

    static void openLocked(Activity a, String address, Runnable ok) {
        if (!Db.get(a).flags(address).locked || unlocked.contains(Db.key(address))) { ok.run(); return; }
        auth(a, "فتح المحادثة المقفلة", () -> { unlocked.add(Db.key(address)); ok.run(); }, null);
    }

    /** رمز المحادثات المخفية: يُطلب ضبطه أول مرة. */
    static void pin(Activity a, Runnable ok) {
        String saved = Prefs.get(a).getString("hidden_pin", null);
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint(saved == null ? "رمز جديد (4 أرقام أو أكثر)" : "الرمز");
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SUB);
        if (saved == null) {
            Ui.dialog(a, "رمز المحادثات المخفية", e, "حفظ", () -> {
                String s = e.getText().toString().trim();
                if (s.length() < 4) { Ui.toast(a, "الرمز 4 أرقام على الأقل"); return; }
                Prefs.get(a).edit().putString("hidden_pin", Db.sha(s)).apply();
                ok.run();
            }, "إلغاء");
        } else {
            Ui.dialog(a, "المحادثات المخفية", e, "فتح", () -> {
                if (Db.sha(e.getText().toString().trim()).equals(saved)) ok.run();
                else Ui.toast(a, "الرمز غير صحيح");
            }, "إلغاء");
        }
    }
}
