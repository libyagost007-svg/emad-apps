package ly.emad.chatstub;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Shows which address it was opened with. */
public class StubActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setPadding(40, 200, 40, 40);
        t.setTextSize(20);
        t.setText("stub " + getPackageName() + " " + getIntent().getDataString());
        t.setContentDescription("stub");
        setContentView(t);
    }
}
