package ly.emad.midad.app;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;

/** Opens the locked clipboard (🔒, 3.1.1): the phone's own fingerprint / face / PIN sheet. Nothing of his is seen or kept here;
 *  on success the clipboard stays open for five minutes or until the keyboard goes down. */
public class UnlockActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
        BiometricPrompt p = new BiometricPrompt.Builder(this)
                .setTitle("افتح الحافظة")
                .setSubtitle("ببصمتك ولا قفل تليفونك")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build();
        p.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                ly.emad.midad.clip.ClipTabs.unlocked();
                ly.emad.midad.kb.Pending.openClipboard();
                finish();
            }
            @Override public void onAuthenticationError(int code, CharSequence msg) { finish(); }
        });
    }
}
