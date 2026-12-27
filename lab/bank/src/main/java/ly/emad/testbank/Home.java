package ly.emad.testbank;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class Home extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); TextView t = new TextView(this); t.setText("تم الدخول"); t.setPadding(60, 200, 60, 60); setContentView(t); }
}
