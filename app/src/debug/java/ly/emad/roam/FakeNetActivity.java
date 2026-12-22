package ly.emad.roam;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * نسخة مقلّدة من صفحة «الشبكات المحمولة» كما ظهرت في هاتف المستخدم (One UI / أندرويد 17):
 * لا يوجد اختيار 5G/4G/3G، فقط مفاتيح «السماح بخدمة 2G (اسم الخط)» لكل خط، مع صفوف تشتيت (VoLTE، تجوال).
 * tall=true: المفاتيح أسفل الصفحة فلا تظهر إلا بالتمرير.
 */
public class FakeNetActivity extends Activity {
    public static final Map<String, Boolean> twoG = new LinkedHashMap<>();

    public static void reset() {
        twoG.clear();
        twoG.put("MADAR", true);
        twoG.put("z900000002", true);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (twoG.isEmpty()) reset();
        boolean tall = getIntent().getBooleanExtra("tall", false);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 245));
        TextView title = new TextView(this);
        title.setText("الشبكات المحمولة");
        title.setTextSize(22);
        title.setPadding(40, 60, 40, 30);
        root.addView(title);

        root.addView(toggleRow("البيانات أثناء التجوال (z900000002)", null)); // تشتيت
        root.addView(toggleRow("مكالمات VoLTE (MADAR)", null));                // تشتيت
        root.addView(toggleRow("مكالمات VoLTE (z900000002)", null));          // تشتيت
        if (tall) for (int i = 1; i <= 10; i++) root.addView(plainRow("خيار عام " + i));
        root.addView(toggleRow("السماح بخدمة 2G (MADAR)", "MADAR"));
        root.addView(toggleRow("السماح بخدمة 2G (z900000002)", "z900000002"));
        root.addView(plainRow("أسماء نقاط الوصول"));
        root.addView(plainRow("مشغّلو الشبكة"));

        sv.addView(root);
        setContentView(sv);
    }

    private LinearLayout toggleRow(String label, final String lineFor2g) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(40, 30, 40, 30);
        row.setBackgroundColor(Color.WHITE);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this); t.setText(label); t.setTextSize(17);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        if (lineFor2g != null) {
            sw.setChecked(Boolean.TRUE.equals(twoG.get(lineFor2g)));
            sw.setOnCheckedChangeListener((x, on) -> twoG.put(lineFor2g, on));
        }
        row.addView(sw);
        return row;
    }

    private LinearLayout plainRow(String label) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(40, 30, 40, 30);
        row.setBackgroundColor(Color.WHITE);
        TextView t = new TextView(this); t.setText(label); t.setTextSize(17);
        row.addView(t);
        return row;
    }
}
