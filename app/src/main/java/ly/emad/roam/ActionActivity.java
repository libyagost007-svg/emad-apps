package ly.emad.roam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** يستقبل ضغطة الاختصار ويسلّمها لخدمة الحارس دون أن يظهر شيء. */
public class ActionActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        String target = i.getStringExtra("target");
        int op = i.getIntExtra("op", GuardService.TOGGLE);
        if (target == null) target = Lines.target(this);
        GuardService g = GuardService.self;
        if (g == null || target == null) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            g.run(target, op, null);
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
