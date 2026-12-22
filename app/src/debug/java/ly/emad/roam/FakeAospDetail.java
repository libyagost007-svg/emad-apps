package ly.emad.roam;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

public class FakeAospDetail extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String n = getIntent().getStringExtra("n");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 60, 40, 40);
        TextView t = new TextView(this); t.setText(n); t.setTextSize(22); col.addView(t);
        LinearLayout other = new LinearLayout(this);
        other.setPadding(0, 40, 0, 0);
        TextView o = new TextView(this); o.setText("تجوال البيانات"); other.addView(o, new LinearLayout.LayoutParams(0, -2, 1));
        Switch r = new Switch(this); other.addView(r);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 40, 0, 0);
        TextView l = new TextView(this); l.setText("استخدام SIM"); row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(FakeAospActivity.state.get(n));
        s.setOnCheckedChangeListener((x, on) -> FakeAospActivity.state.put(n, on));
        row.addView(s);
        col.addView(row);
        col.addView(other);
        setContentView(col);
    }
}
