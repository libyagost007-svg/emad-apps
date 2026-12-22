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
    public static volatile boolean showUpdate;     // محاكاة نافذة «تحديث بطاقات SIM؟»
    public static volatile boolean updateClicked;  // هل ضُغط «تحديث» بالخطأ؟

    public static void reset() {
        state.clear(); esim.clear();
        put("MADAR", true, false); put("Orange", false, false);
        put("z900000002", false, true); put("0910000001", true, true); put("eSIM.tunis", false, true);
        dialogs = 0; backup = false; maxDialogs = 0; lingerMs = 1500; wizardDelayMs = 600; showUpdate = false; updateClicked = false; FakeWizardActivity.completed = 0;
    }

    private static void put(String n, boolean on, boolean e) { state.put(n, on); esim.put(n, e); }

    private static final String[][] CARRIER = {
            {"MADAR", "ALMADAR"}, {"Orange", "غير معروف"}, {"z900000002", "Libyana"}, {"0910000001", "ALMADAR"}, {"eSIM.tunis", "Plus"}};

    private final List<Object[]> items = new ArrayList<>();
    private RecyclerView rv;
    private boolean samsung;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        samsung = getIntent().getBooleanExtra("samsung", false);
        // صفحة طويلة: صفوف إعدادات حقيقية فوق البطاقات، فلا تظهر البطاقات إلا بالتمرير
        if (getIntent().getBooleanExtra("tall", false))
            for (int i = 1; i <= 14; i++) items.add(new Object[]{"pref", "خيار عام " + i, "وصف الخيار " + i});
        items.add(new Object[]{"head", "بطاقات SIM"});
        items.add(new Object[]{"sim", "MADAR"});
        items.add(new Object[]{"sim", "Orange"});
        items.add(new Object[]{"head", "بطاقات eSIM"});
        items.add(new Object[]{"sim", "z900000002"});
        items.add(new Object[]{"sim", "0910000001"});
        items.add(new Object[]{"sim", "eSIM.tunis"});
        items.add(new Object[]{"add", "إضافة eSIM"});
        items.add(new Object[]{"head", "بطاقات SIM المفضلة"});
        items.add(new Object[]{"pref", "المكالمات", "MADAR"});
        items.add(new Object[]{"pref", "الرسائل", "MADAR"});
        items.add(new Object[]{"pref", "بيانات الهاتف المحمول", "0910000001"});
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
        if (showUpdate) {
            showUpdate = false; // مرة واحدة
            rv.post(() -> new AlertDialog.Builder(this)
                    .setTitle("هل تريد تحديث بطاقات SIM؟")
                    .setMessage("سيقوم هذا بالتحقق من بطاقات SIM الجديدة. سيتم قطع اتصال z900000002 بضع ثوانٍ.")
                    .setPositiveButton("تحديث", (d, w) -> updateClicked = true)
                    .setNegativeButton("ليس الآن", null)
                    .show());
        }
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

    public static volatile int maxDialogs;
    public static volatile long lingerMs = 1500, wizardDelayMs = 600;

    private void change(String n, boolean on) {
        int active = 0;
        for (Map.Entry<String, Boolean> e : state.entrySet()) if (e.getValue() && !e.getKey().equals(n)) active++;
        if (on && samsung && active >= 2) {
            // مثل سامسونج: حد أقصى خطان مفعّلان
            rv.post(() -> rv.getAdapter().notifyDataSetChanged());
            maxDialogs++;
            List<String> act = new ArrayList<>();
            for (Map.Entry<String, Boolean> e : state.entrySet()) if (e.getValue()) act.add(e.getKey());
            // مثل سامسونج الحقيقي (من فيديو المستخدم): بعد الاختيار يختفي الزر المختار
            // لكن الرسالة تبقى ظاهرة لحظات بالزر الآخر قبل أن يتم التبديل
            AlertDialog dlg = new AlertDialog.Builder(this).setTitle("الحد الأقصى لعدد بطاقات SIM النشطة")
                    .setMessage("لديك بالفعل بطاقتي SIM مفعلتين. لاستخدام " + n + "، يجب إيقاف تشغيل إحدى بطاقتي SIM الحالية لديك.")
                    .setPositiveButton("إيقاف تشغيل " + act.get(0), null)
                    .setNeutralButton("إيقاف تشغيل " + act.get(1), null)
                    .setNegativeButton("إلغاء", null)
                    .create();
            dlg.show();
            android.widget.Button b0 = dlg.getButton(AlertDialog.BUTTON_POSITIVE), b1 = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
            View.OnClickListener pick = v -> {
                String off = v == b0 ? act.get(0) : act.get(1);
                v.setVisibility(View.GONE);
                rv.postDelayed(() -> {
                    state.put(off, false); state.put(n, true);
                    dlg.dismiss();
                    rv.getAdapter().notifyDataSetChanged();
                    wizard(n);
                }, lingerMs);
            };
            b0.setAllCaps(false); b1.setAllCaps(false);
            b0.setOnClickListener(pick);
            b1.setOnClickListener(pick);
            return;
        }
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
        if (on) wizard(n);
    }

    /** سامسونج تفتح صفحات إعداد بعد تفعيل الخط */
    private void wizard(String n) {
        // سامسونج تفتح الصفحة بعد لحظات من التفعيل، لا فورًا
        if (samsung) rv.postDelayed(() -> startActivity(new android.content.Intent(this, FakeWizardActivity.class).putExtra("n", n)), wizardDelayMs);
    }
}
