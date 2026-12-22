package ly.emad.midad.kb;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;

/** Transparent activity that shows the system keyboard picker (from the "return" notification). Owner: kb. */
public final class PickerActivity extends Activity {
    private boolean shown;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !shown) {
            shown = true;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                InputMethodManager imm = getSystemService(InputMethodManager.class);
                try {
                    if (imm != null) imm.showInputMethodPicker();
                    else throw new IllegalStateException();
                } catch (Throwable e) {
                    try { startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                }
                BankSwitch.clear(this);
            }, 150);
            new Handler(Looper.getMainLooper()).postDelayed(this::finish, 900);
        }
    }

    @Override public void finish() { super.finish(); overridePendingTransition(0, 0); }
}
