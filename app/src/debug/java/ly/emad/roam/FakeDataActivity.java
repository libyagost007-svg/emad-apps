package ly.emad.roam;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * نسخة مقلّدة من صفحة اختيار «بيانات الهاتف المحمول» على صفحة الشرائح (سامسونج):
 * صف يحمل اسم خط البيانات الحالي، وبالضغط تظهر قائمة الخطوط لاختيار أحدها.
 */
public class FakeDataActivity extends Activity {
    public static volatile String dataLine;        // خط البيانات الحالي
    public static final List<String> LINES = new ArrayList<>();

    public static void reset() {
        dataLine = "0910000001";
        LINES.clear();
        LINES.add("MADAR"); LINES.add("z900000002"); LINES.add("0910000001");
    }

    private TextView valueView;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (dataLine == null) reset();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 245));

        TextView title = new TextView(this);
        title.setText("إدارة SIM");
        title.setTextSize(22);
        title.setPadding(40, 60, 40, 30);
        root.addView(title);

        // صفوف تشتيت (لا علاقة لها)
        root.addView(simpleRow("المكالمات", "MADAR", false));
        root.addView(simpleRow("الرسائل", "MADAR", false));
        // صف خط البيانات
        root.addView(dataRow());
        root.addView(simpleRow("مزيد من ضبط SIM", "", false));

        setContentView(root);
    }

    private LinearLayout dataRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(40, 30, 40, 30);
        row.setBackgroundColor(Color.WHITE);
        row.setClickable(true);
        TextView t = new TextView(this); t.setText("بيانات الهاتف المحمول"); t.setTextSize(17);
        valueView = new TextView(this); valueView.setText(dataLine); valueView.setTextSize(13);
        row.addView(t); row.addView(valueView);
        row.setOnClickListener(v -> chooser());
        return row;
    }

    private void chooser() {
        final String[] opts = LINES.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("بيانات الهاتف المحمول")
                .setItems(opts, (d, which) -> {
                    dataLine = opts[which];
                    valueView.setText(dataLine);
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private LinearLayout simpleRow(String a, String b, boolean click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(40, 30, 40, 30);
        row.setBackgroundColor(Color.WHITE);
        row.setClickable(click);
        TextView t = new TextView(this); t.setText(a); t.setTextSize(17);
        row.addView(t);
        if (!b.isEmpty()) { TextView s = new TextView(this); s.setText(b); s.setTextSize(13); row.addView(s); }
        return row;
    }
}
