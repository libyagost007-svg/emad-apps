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
    /** نوع الشبكة المفضّل لكل خط ("5G"/"LTE"/"3G"/"2G")؛ المفتاح "*" للصف العام. */
    public static final Map<String, String> mode = new LinkedHashMap<>();
    public static volatile int optionClicks;

    public static void reset() {
        twoG.clear();
        twoG.put("MADAR", true);
        twoG.put("z900000002", true);
        mode.clear();
        mode.put("MADAR", "5G");
        mode.put("z900000002", "5G");
        mode.put("*", "5G");
        optionClicks = 0;
    }

    // نصوص سامسونج الحديثة (كما في صورة المستخدم) والقديمة
    static final String[] NEW_OPTS = {"شبكة 5G المفضلة", "شبكة LTE المفضلة", "3G المفضل"};
    static final String[] NEW_KEYS = {"5G", "LTE", "3G"};
    static final String[] OLD_OPTS = {"5G/LTE/3G/2G (اتصال تلقائي)", "LTE/3G/2G (اتصال تلقائي)", "3G/2G (اتصال تلقائي)", "2G فقط"};
    static final String[] OLD_KEYS = {"5G", "LTE", "3G", "2G"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (twoG.isEmpty()) reset();
        boolean tall = getIntent().getBooleanExtra("tall", false);
        // modeLayout: perLine (صف لكل خط) | single (صف واحد بلا عنوان، مثل صورة المستخدم) | legacy (نافذة اختيار بالنصوص القديمة) | none
        String layout = getIntent().getStringExtra("modeLayout");
        if (layout == null) layout = "perLine";
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 245));
        TextView title = new TextView(this);
        title.setText("الشبكات المحمولة");
        title.setTextSize(22);
        title.setPadding(40, 60, 40, 30);
        root.addView(title);

        if (layout.equals("oneui")) {
            // نسخة من صفحة المستخدم (S25 Ultra، أندرويد 17): بطاقة فيها «نمط الشبكة (الخط)» لكل خط مفعّل، والقيمة تحته
            LinearLayout cardBox = new LinearLayout(this);
            cardBox.setOrientation(LinearLayout.VERTICAL);
            cardBox.addView(modeRow("نمط الشبكة (MADAR)", "MADAR", false));
            cardBox.addView(modeRow("نمط الشبكة (z900000002)", "z900000002", false));
            root.addView(cardBox);
        } else if (layout.equals("perLine")) {
            root.addView(modeRow("وضع الشبكة (MADAR)", "MADAR", false));
            root.addView(modeRow("وضع الشبكة (z900000002)", "z900000002", false));
        } else if (layout.equals("single")) {
            root.addView(modeRow(null, "*", false));
        } else if (layout.equals("legacy")) {
            root.addView(modeRow("وضع الشبكة", "*", true));
        }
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

    private static String label(String key, boolean legacy) {
        String[] keys = legacy ? OLD_KEYS : NEW_KEYS, opts = legacy ? OLD_OPTS : NEW_OPTS;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return opts[i];
        return opts[0];
    }

    /** صف «وضع الشبكة»: العنوان (أو بدون) والقيمة الحالية تحته، والضغط يفتح القائمة. */
    private LinearLayout modeRow(String title, final String key, final boolean legacy) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(40, 30, 40, 30);
        row.setBackgroundColor(Color.WHITE);
        if (title != null) { TextView t = new TextView(this); t.setText(title); t.setTextSize(17); row.addView(t); }
        final TextView v = new TextView(this);
        v.setText(label(mode.get(key), legacy));
        v.setTextSize(14);
        v.setTextColor(Color.rgb(30, 90, 200));
        row.addView(v);
        row.setClickable(true);
        row.setOnClickListener(x -> {
            final String[] opts = legacy ? OLD_OPTS : NEW_OPTS;
            final String[] keys = legacy ? OLD_KEYS : NEW_KEYS;
            if (legacy) {
                int sel = 0;
                for (int i = 0; i < keys.length; i++) if (keys[i].equals(mode.get(key))) sel = i;
                new android.app.AlertDialog.Builder(this).setTitle("وضع الشبكة")
                        .setSingleChoiceItems(opts, sel, (d, i) -> { optionClicks++; mode.put(key, keys[i]); v.setText(opts[i]); d.dismiss(); })
                        .setNegativeButton("إلغاء", null).show();
            } else {
                android.widget.ListPopupWindow pw = new android.widget.ListPopupWindow(this);
                pw.setAnchorView(row);
                pw.setModal(true);
                pw.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_1, opts));
                pw.setOnItemClickListener((a, view, i, id) -> { optionClicks++; mode.put(key, keys[i]); v.setText(opts[i]); pw.dismiss(); });
                pw.show();
            }
        });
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
