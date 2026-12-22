package ly.emad.midad.smart;

import android.app.Activity;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;

/** Transparent activity: fingerprint / face / screen lock check, then opens the vault for whoever asked. */
public class VaultUnlockActivity extends Activity {
    CancellationSignal cancel;
    boolean done;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Vault.deviceSecure(this)) {
            AppUi.dialog(this, "كلمات المرور", "فعّل قفل الشاشة (رمز أو نمط أو بصمة) في جوالك لتستخدم كلمات المرور.", null,
                    "فتح الإعدادات", () -> { try { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); } catch (Exception ignored) { } finishCancelled(); },
                    "إلغاء").setOnDismissListener(d -> finishCancelled());
            return;
        }
        prompt();
    }

    void prompt() {
        BiometricPrompt bp = new BiometricPrompt.Builder(this)
                .setTitle("كلمات المرور")
                .setSubtitle("افتحها بالبصمة أو برمز الجوال")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .setConfirmationRequired(false)
                .build();
        cancel = new CancellationSignal();
        bp.authenticate(cancel, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                String err = Vault.load(VaultUnlockActivity.this);
                if (err != null) { AppUi.toast(VaultUnlockActivity.this, err); finishCancelled(); return; }
                done = true;
                finish();
                overridePendingTransition(0, 0);
                Net.uiLater(Vault::opened, 150);
            }
            @Override public void onAuthenticationError(int code, CharSequence msg) {
                if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED && msg != null)
                    AppUi.toast(VaultUnlockActivity.this, msg.toString());
                finishCancelled();
            }
        });
    }

    void finishCancelled() {
        if (done) return;
        done = true;
        Vault.cancelled();
        finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (!done) Vault.cancelled();
    }
}
