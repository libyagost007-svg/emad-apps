package ly.emad.lamsa;

import android.app.Activity;
import android.os.Bundle;

/** نافذة غير مرئية تستقبل لمسة الأداة وتنتهي فورًا. */
public class ToggleActivity extends Activity {
    static final String KIND = "kind";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int kind = getIntent().getIntExtra(KIND, Cfg.WIFI);
        Toggler.toggle(this, kind);
        finish();
        overridePendingTransition(0, 0);
    }
}
