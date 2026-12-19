package ly.emad.roam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

/** نسخة مقلّدة من صفحة الشرائح في أندرويد الأصلي: صفوف بلا مفاتيح، وكل خط له صفحة فيها «استخدام SIM». */
public class FakeAospActivity extends Activity {
    public static final Map<String, Boolean> state = new LinkedHashMap<>();

    public static void reset() { state.clear(); state.put("Libyana", true); state.put("Vodafone", false); }

    @Override protected void onResume() {
        super.onResume();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 60, 40, 40);
        TextView t = new TextView(this); t.setText("شرائح SIM"); t.setTextSize(22); col.addView(t);
        for (String n : state.keySet()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, 40, 0, 40);
            row.setClickable(true);
            TextView a = new TextView(this); a.setText(n); a.setTextSize(18);
            TextView b = new TextView(this); b.setText(state.get(n) ? "نشط" : "غير نشط");
            row.addView(a); row.addView(b);
            row.setOnClickListener(v -> startActivity(new Intent(this, FakeAospDetail.class).putExtra("n", n)));
            col.addView(row);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        setContentView(sv);
    }
}
