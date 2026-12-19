package ly.emad.roam;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * نسخة مقلّدة من صفحة «إدارة SIM» كما ظهرت في تسجيل الشاشة (سامسونج One UI):
 * قائمة RecyclerView، ونافذة تأكيد عند إيقاف eSIM.
 * samsung=true: مفتاح Switch بعد خط فاصل، والأرقام محاطة بعلامات اتجاه خفية كما في الواجهة العربية.
 * samsung=false: مفتاح يُعرض كـ CheckBox (واجهات أخرى).
 */
public class FakeSimActivity extends Activity {
    public static final Map<String, Boolean> state = new LinkedHashMap<>();
    public static final Map<String, Boolean> esim = new LinkedHashMap<>();
    public static volatile int dialogs;
    public static volatile boolean backup;

    public static void reset() {
        state.clear(); esim.clear();
        put("MADAR", true, false); put("Orange", false, false);
        put("z946419373", false, true); put("0916595174", true, true); put("eSIM.tunis", false, true);
        dialogs = 0; backup = false;
    }

    private static void put(String n, boolean on, boolean e) { state.put(n, on); esim.put(n, e); }

    private static final String[][] CARRIER = {
            {"MADAR", "ALMADAR"}, {"Orange", "غير معروف"}, {"z946419373", "Libyana"}, {"0916595174", "ALMADAR"}, {"eSIM.tunis", "Plus"}};

    private final List<Object[]> items = new ArrayList<>();
    private RecyclerView rv;
    private boolean samsung;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        samsung = getIntent().getBooleanExtra("samsung", false);
        if (getIntent().getBooleanExtra("tall", false)) items.add(new Object[]{"space"});
        items.add(new Object[]{"head", "بطاقات SIM"});
        items.add(new Object[]{"sim", "MADAR"});
        items.add(new Object[]{"sim", "Orange"});
        items.add(new Object[]{"head", "بطاقات eSIM"});
        items.add(new Object[]{"sim", "z946419373"});
        items.add(new Object[]{"sim", "0916595174"});
        items.add(new Object[]{"sim", "eSIM.tunis"});
        items.add(new Object[]{"add", "إضافة eSIM"});
        items.add(new Object[]{"head", "بطاقات SIM المفضلة"});
        items.add(new Object[]{"pref", "المكالمات", "MADAR"});
        items.add(new Object[]{"pref", "الرسائل", "MADAR"});
        items.add(new Object[]{"pref", "بيانات الهاتف المحمول", "0916595174"});
        items.add(new Object[]{"switch", "تبديل بيانات ونسخ احتياطي للاتصال"});
        items.add(new Object[]{"pref", "مزيد من ضبط SIM", ""});

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 245));
        TextView title = new TextView(this);
        title.setText("إدارة SIM");
        title.setTextSize(22);
        title.setPadding(40, 60, 40, 30);
        root.addView(title);
        rv = new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(new Ad());
        root.addView(rv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private final class Ad extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override public int getItemViewType(int p) { return p; }
        @Override public int getItemCount() { return items.size(); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int pos) {
            View v = build(items.get(pos));
            v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new RecyclerView.ViewHolder(v) { };
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder h, int pos) {
            Object[] it = items.get(pos);
            if ("sim".equals(it[0])) {
                android.widget.CompoundButton cb = h.itemView.findViewWithTag("cb");
                cb.setOnCheckedChangeListener(null);
                cb.setChecked(state.get((String) it[1]));
                cb.setOnCheckedChangeListener((x, on) -> change((String) it[1], on));
            }
        }
    }

    private View build(Object[] it) {
        String kind = (String) it[0];
        if (kind.equals("space")) { View v = new View(this); v.setMinimumHeight(4000); return v; }
        if (kind.equals("head")) {
            TextView t = new TextView(this); t.setText((String) it[1]); t.setTextSize(13); t.setPadding(40, 40, 40, 12); return t;
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(40, 28, 40, 28);
        row.setBackgroundColor(Color.WHITE);
        row.setClickable(true);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        if (kind.equals("sim")) {
            View icon = new View(this); icon.setBackgroundColor(Color.rgb(30, 160, 90));
            row.addView(icon, new LinearLayout.LayoutParams(60, 60));
            String n = (String) it[1], car = "";
            for (String[] c : CARRIER) if (c[0].equals(n)) car = c[1];
            String shown = samsung && n.matches("[0-9]+") ? "\u202A" + n + "\u202C" : n;
            texts.addView(tv(shown, 18)); texts.addView(tv(car, 13)); texts.addView(tv("رقم غير معروف", 13));
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            android.widget.CompoundButton cb;
            if (samsung) {
                View div = new View(this); div.setBackgroundColor(Color.LTGRAY);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(2, 70); dl.setMargins(20, 0, 20, 0);
                row.addView(div, dl);
                LinearLayout frame = new LinearLayout(this);
                cb = new android.widget.Switch(this);
                frame.addView(cb);
                row.addView(frame);
            } else { cb = new CheckBox(this); row.addView(cb); }
            cb.setTag("cb");
        } else if (kind.equals("add")) {
            texts.addView(tv((String) it[1], 17));
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        } else if (kind.equals("pref")) {
            texts.addView(tv((String) it[1], 17));
            if (!((String) it[2]).isEmpty()) texts.addView(tv((String) it[2], 13));
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            texts.addView(tv((String) it[1], 17));
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            android.widget.CompoundButton cb = samsung ? new android.widget.Switch(this) : new CheckBox(this);
            cb.setChecked(backup);
            cb.setOnCheckedChangeListener((x, on) -> backup = on);
            row.addView(cb);
        }
        return row;
    }

    private TextView tv(String s, float sp) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); return t; }

    private void change(String n, boolean on) {
        if (!on && esim.get(n)) {
            // مثل شاومي: إيقاف eSIM يحتاج تأكيدًا، والمفتاح يرجع حتى التأكيد
            rv.post(() -> rv.getAdapter().notifyDataSetChanged());
            dialogs++;
            new AlertDialog.Builder(this).setTitle("إيقاف eSIM؟")
                    .setMessage("لن تتمكن من استخدام " + n + " للمكالمات أو البيانات.")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("إيقاف", (d, w) -> { state.put(n, false); rv.getAdapter().notifyDataSetChanged(); })
                    .show();
            return;
        }
        state.put(n, on);
    }
}
