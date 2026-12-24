package ly.emad.subat;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** الأتمتة: القفل بعد التنويم، كاشف المستنزف، تقرير الصباح، والاستثناءات. */
public class SettingsActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private final Map<String, String> labels = new HashMap<>();
    private List<Engine.App> apps = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(28));
        sv.addView(root);
        setContentView(sv);
        build();
        new Thread(() -> {
            List<Engine.App> l;
            try { l = Engine.apps(this); } catch (Throwable t) { l = new ArrayList<>(); }
            final List<Engine.App> fl = l;
            ui.post(() -> {
                apps = fl;
                for (Engine.App a : fl) labels.put(a.pkg, a.label);
                build();
            });
        }).start();
    }

    private int dp(float v) { return Ui.dpi(this, v); }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    private void changed() {
        MonitorService.kick(this, MonitorService.ACT_START);
        build();
    }

    private void build() {
        root.removeAllViews();
        root.addView(Ui.text(this, "الأتمتة", 28, Ui.bold, Ui.GOLD1));
        root.addView(Ui.text(this, "تعمل عبر خدمة خفيفة تصحى فقط عند إطفاء الشاشة وفتحها. بلا تصحيح لاسلكي.", 12.5f, Ui.med, Ui.MUTED), lp(-1, -2, 6));

        // ١) نوّم واقفل
        LinearLayout c1 = card("اختصار «نوّم الآن» يقفل الشاشة بعدها",
                "إمكانية الوصول ما تقدرش تخدم والشاشة مطفأة، فبدل التنويم التلقائي عند الإطفاء: اضغط اختصار «نوّم الآن» بدل زر القفل، ينوّم المختارة ويقفل الشاشة.");
        toggle(c1, Engine.LOCK, false);

        // ٢) كاشف المستنزف
        LinearLayout c3 = card("كاشف المستنزف",
                "إشعار عندما يشتغل تطبيق في الخلفية أكثر من الحد والشاشة مطفأة (فحص كل 30 دقيقة)، مع زر «نوّمه».");
        toggle(c3, Engine.DRAIN, true);
        c3.addView(Ui.text(this, "الحد خلال فترة الإطفاء", 13, Ui.med, Ui.LABEL), lp(-1, -2, 12));
        chips(c3, Engine.DRAIN_MIN, 15, new int[]{5, 15, 30, 60}, new String[]{"5 د", "15 د", "30 د", "60 د"});

        // ٨) تقرير الصباح
        LinearLayout c4 = card("تقرير الصباح",
                "إشعار يومي: كم اشتغلت التطبيقات في الخلفية بالليل، وأكثر ثلاثة، وعدد النائمة.");
        toggle(c4, Engine.REPORT, true);
        c4.addView(Ui.text(this, "الساعة", 13, Ui.med, Ui.LABEL), lp(-1, -2, 12));
        chips(c4, Engine.REPORT_HOUR, 7, new int[]{6, 7, 8, 9}, new String[]{"6:00", "7:00", "8:00", "9:00"});

        // ١٠) لا تُجمَّد أبدًا
        LinearLayout c5 = card("لا تُنوَّم أبدًا",
                "هذه التطبيقات ما تتنوّمش مهما ضغطت «نوّم المختارة» أو من الإشعارات.");
        LinearLayout flow = new LinearLayout(this);
        flow.setOrientation(LinearLayout.VERTICAL);
        Set<String> nv = Engine.never(this);
        for (String pkg : nv) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(12), dp(8), dp(12), dp(8));
            r.setBackground(Ui.round(this, 0x223DDC97, Ui.GREEN, 0.8f, 14));
            String l = labels.containsKey(pkg) ? labels.get(pkg) : pkg;
            r.addView(Ui.text(this, "🔒  " + l, 14, Ui.med, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
            TextView x = Ui.text(this, "إزالة", 13, Ui.bold, Ui.RED);
            x.setPadding(dp(8), dp(4), dp(8), dp(4));
            x.setOnClickListener(v -> { Set<String> s = Engine.never(this); s.remove(pkg); Engine.setNever(this, s); build(); });
            r.addView(x);
            flow.addView(r, lp(-1, -2, 8));
        }
        c5.addView(flow);
        TextView add = Ui.text(this, "+ إضافة تطبيق", 14, Ui.med, Ui.GOLD1);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 14));
        add.setOnClickListener(v -> pickNever());
        c5.addView(add, lp(-1, dp(44), 12));
    }

    private LinearLayout card(String title, String desc) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(18));
        c.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 20, GradientDrawable.Orientation.TL_BR));
        c.addView(Ui.text(this, title, 17, Ui.bold, Ui.TEXT));
        c.addView(Ui.text(this, desc, 12.5f, Ui.reg, Ui.MUTED), lp(-1, -2, 6));
        root.addView(c, lp(-1, -2, 16));
        return c;
    }

    /** مفتاح واضح: ذهبي = مفعّل، رمادي = معطّل. */
    private void toggle(LinearLayout parent, String key, boolean def) {
        boolean on = Engine.flag(this, key, def);
        TextView t = Ui.text(this, on ? "مفعّل" : "معطّل", 15, Ui.bold, on ? Ui.INK : Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR)
                : Ui.round(this, Ui.NAVY, Ui.OFF, 1, 14));
        t.setOnClickListener(v -> { Engine.setFlag(this, key, !on); Ui.buzz(this, false); changed(); });
        parent.addView(t, lp(-1, dp(46), 14));
    }

    private void chips(LinearLayout parent, String key, int def, int[] vals, String[] names) {
        int cur = Engine.num(this, key, def);
        LinearLayout r = new LinearLayout(this);
        for (int i = 0; i < vals.length; i++) {
            final int v = vals[i];
            boolean on = v == cur;
            TextView t = Ui.text(this, names[i], 13.5f, Ui.bold, on ? Ui.INK : Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.TL_BR)
                    : Ui.round(this, Ui.NAVY, Ui.LINE, 1, 12));
            t.setOnClickListener(x -> { Engine.setNum(this, key, v); Ui.buzz(this, false); changed(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(40), 1);
            if (i > 0) p.setMarginStart(dp(8));
            r.addView(t, p);
        }
        parent.addView(r, lp(-1, -2, 8));
    }

    private void pickNever() {
        if (apps.isEmpty()) { android.widget.Toast.makeText(this, "جارِ تحميل التطبيقات…", android.widget.Toast.LENGTH_SHORT).show(); return; }
        Set<String> nv = Engine.never(this);
        List<Engine.App> list = new ArrayList<>();
        for (Engine.App a : apps) if (!nv.contains(a.pkg)) list.add(a);
        list.sort((x, y) -> x.label.compareToIgnoreCase(y.label));
        String[] names = new String[list.size()];
        boolean[] checked = new boolean[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).label;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("لا تُنوَّم أبدًا")
                .setMultiChoiceItems(names, checked, (d, w, c) -> checked[w] = c)
                .setPositiveButton("إضافة", (d, w) -> {
                    Set<String> s = Engine.never(this);
                    for (int i = 0; i < checked.length; i++) if (checked[i]) s.add(list.get(i).pkg);
                    Engine.setNever(this, s);
                    build();
                })
                .setNegativeButton("إلغاء", null).show();
    }
}
