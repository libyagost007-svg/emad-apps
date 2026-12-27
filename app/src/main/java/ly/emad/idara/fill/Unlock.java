package ly.emad.idara.fill;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;

import java.security.GeneralSecurityException;

import javax.crypto.Cipher;

/** البصمة أو قفل الهاتف، ثم فتح كلمة مرور واحدة. المفتاح نفسه لا يعمل قبل البصمة، فليس مجرد سؤال. */
final class Unlock {
    interface Got { void value(String v); }
    interface Not { void reason(String why); }

    static final String DEAD = "dead", CANCEL = "cancel";

    private Unlock() { }

    static CancellationSignal ask(Activity a, Vault.Secret s, String why, Got got, Not not) {
        CancellationSignal stop = new CancellationSignal();
        // بلا قفل للشاشة مات المفتاح: أندرويد يلغيه مع القفل
        if (!Vault.locked(a)) { not.reason(DEAD); return stop; }
        Cipher c;
        try { c = Vault.opener(); } catch (GeneralSecurityException | RuntimeException e) { not.reason(DEAD); return stop; }
        BiometricPrompt p = new BiometricPrompt.Builder(a).setTitle(s.name.isEmpty() ? "كلمة المرور" : s.name).setSubtitle(why)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .setConfirmationRequired(false).build();
        p.authenticate(new BiometricPrompt.CryptoObject(c), stop, a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                String v;
                try { v = Vault.open(s, r.getCryptoObject().getCipher()); }
                catch (GeneralSecurityException | RuntimeException e) { not.reason(DEAD); return; }
                got.value(v);
            }
            @Override public void onAuthenticationError(int code, CharSequence m) { not.reason(CANCEL); }
        });
        return stop;
    }
}
