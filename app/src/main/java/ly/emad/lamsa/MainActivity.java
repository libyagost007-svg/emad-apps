package ly.emad.lamsa;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** الشاشة الرئيسية: الحالة الآن، إضافة الأدوات، وتعديلها، والخدمة الاحتياطية. */
public class MainActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ImageView[] icons = new ImageView[2];
    private final TextView[] states = new TextView[2];
    private LinearLayout placed, svcBox;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refresh(); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dpi(this, 20);
        col.setPadding(pad, Ui.dpi(this, 34), pad, pad);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(col);

        TextView title = Ui.text(this, "لمسة", 40, Ui.bold, Ui.GOLD1);
        col.addView(title);
        TextView sub = Ui.text(this, "لمسة تطفئ، ولمسة تشغّل", 16, Ui.reg, Ui.LABEL);
        sub.setPadding(0, Ui.dpi(this, 6), 0, 0);
        col.addView(sub);

        LinearLayout tiles = new LinearLayout(this);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Ui.dpi(this, 22);
        col.addView(tiles, tp);
        tile(tiles, Cfg.WIFI);
        View gap = new View(this);
        tiles.addView(gap, new LinearLayout.LayoutParams(Ui.dpi(this, 12), 1));
        tile(tiles, Cfg.BT);

        LinearLayout add = card(col, "ضعها على الشاشة الرئيسية", "كل أداة مستقلة: ضع واحدة أو الاثنتين، وفي أي مكان.");
        LinearLayout btns = new LinearLayout(this);
        add.addView(btns, new LinearLayout.LayoutParams(-1, -2));
        button(btns, "أداة الواي فاي", true, v -> pin(Cfg.WIFI));
        View g2 = new View(this);
        btns.addView(g2, new LinearLayout.LayoutParams(Ui.dpi(this, 10), 1));
        button(btns, "أداة البلوتوث", true, v -> pin(Cfg.BT));

        LinearLayout mine = card(col, "أدواتك على الشاشة", "المس أي أداة هنا لتعديل حجمها وألوانها. أو اضغط عليها مطولًا في الشاشة الرئيسية.");
        placed = new LinearLayout(this);
        placed.setOrientation(LinearLayout.VERTICAL);
        mine.addView(placed);

        LinearLayout svc = card(col, "طريقة التبديل", "تحاول «لمسة» التبديل المباشر أولًا. إن رفضه هاتفك تستعمل الخدمة الاحتياطية: تفتح الإعدادات خلف واجهة متحركة وتضغط المفتاح بنفسها.");
        svcBox = new LinearLayout(this);
        svcBox.setOrientation(LinearLayout.VERTICAL);
        svc.addView(svcBox);

        LinearLayout watch = card(col, "تحديث الأدوات لحظيًا", null);
        Switch w = new Switch(this);
        w.setText("أبقِ شكل الأدوات مطابقًا للحالة حتى لو غيّرتها من مكان آخر (يظهر إشعار صامت يمكن إخفاؤه)");
        w.setTypeface(Ui.reg);
        w.setTextSize(14);
        w.setTextColor(Ui.TEXT);
        w.setChecked(WatchService.wanted(this));
        w.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD1, Ui.MUTED}));
        w.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD3, Ui.LINE}));
        w.setOnCheckedChangeListener((x, on) -> {
            Cfg.sp(this).edit().putBoolean(WatchService.PREF, on).apply();
            WatchService.ensure(this);
        });
        watch.addView(w);

        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        registerReceiver(rx, f);
        WatchService.ensure(this);
        refresh();
    }

    @Override protected void onPause() {
        try { unregisterReceiver(rx); } catch (RuntimeException ignored) { }
        super.onPause();
    }

    private void refresh() {
        for (int k = 0; k < 2; k++) {
            boolean on = Radio.isOn(this, k);
            Cfg f = new Cfg();
            f.size = 76; f.label = false; f.bgA = 0;
            icons[k].setImageBitmap(Icons.render(this, k, on, f));
            states[k].setText(Radio.available(this, k) ? (on ? "يعمل" : "مطفأ") : "غير متوفر");
            states[k].setTextColor(on ? Ui.GREEN : Ui.MUTED);
        }
        placed.removeAllViews();
        int n = 0;
        for (int k = 0; k < 2; k++) {
            int[] ids = Widgets.ids(this, k);
            for (int i = 0; i < ids.length; i++) {
                final int id = ids[i];
                TextView row = Ui.text(this, "أداة " + Cfg.name(k) + (ids.length > 1 ? " " + (i + 1) : "") + "   ‹ تعديل", 15, Ui.med, Ui.GOLD1);
                row.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 12));
                row.setOnClickListener(v -> startActivity(new Intent(this, ConfigActivity.class)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)));
                placed.addView(row);
                n++;
            }
        }
        if (n == 0) placed.addView(Ui.text(this, "لا توجد أدوات بعد.", 14, Ui.reg, Ui.MUTED));

        svcBox.removeAllViews();
        boolean en = FlipService.enabled(this);
        TextView st = Ui.text(this, en ? "● الخدمة الاحتياطية مفعّلة" : "○ الخدمة الاحتياطية غير مفعّلة", 15, Ui.med, en ? Ui.GREEN : Ui.LABEL);
        st.setPadding(0, 0, 0, Ui.dpi(this, 10));
        svcBox.addView(st);
        if (!en) {
            LinearLayout r = new LinearLayout(this);
            svcBox.addView(r, new LinearLayout.LayoutParams(-1, -2));
            button(r, "تفعيل الخدمة", false, v -> {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (RuntimeException ignored) { }
                Toast.makeText(this, "اختر «لمسة» من القائمة وفعّلها", Toast.LENGTH_LONG).show();
            });
        }
    }

    private void tile(LinearLayout parent, int kind) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        int p = Ui.dpi(this, 16);
        t.setPadding(p, Ui.dpi(this, 20), p, Ui.dpi(this, 18));
        t.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 24, GradientDrawable.Orientation.TL_BR));
        ImageView iv = new ImageView(this);
        icons[kind] = iv;
        t.addView(iv);
        TextView name = Ui.text(this, kind == Cfg.WIFI ? "واي فاي" : "بلوتوث", 17, Ui.bold, Ui.TEXT);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dpi(this, 8), 0, Ui.dpi(this, 4));
        t.addView(name);
        TextView s = Ui.text(this, "", 14, Ui.med, Ui.MUTED);
        s.setGravity(Gravity.CENTER);
        states[kind] = s;
        t.addView(s);
        t.setOnClickListener(v -> {
            v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).withEndAction(() ->
                    v.animate().scaleX(1).scaleY(1).setDuration(160).start()).start();
            Toggler.toggle(this, kind);
            h.postDelayed(this::refresh, 700);
        });
        parent.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private LinearLayout card(LinearLayout parent, String title, String note) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dpi(this, 18);
        c.setPadding(p, p, p, p);
        c.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 22));
        c.addView(Ui.text(this, title, 18, Ui.bold, Ui.GOLD1));
        if (note != null) {
            TextView n = Ui.text(this, note, 14, Ui.reg, Ui.MUTED);
            n.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 12));
            c.addView(n);
        } else {
            View s = new View(this);
            c.addView(s, new LinearLayout.LayoutParams(1, Ui.dpi(this, 8)));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dpi(this, 16);
        parent.addView(c, lp);
        return c;
    }

    private void button(LinearLayout row, String label, boolean primary, View.OnClickListener l) {
        TextView b = Ui.text(this, label, 15, Ui.bold, primary ? Ui.INK : Ui.GOLD1);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 13), Ui.dpi(this, 12), Ui.dpi(this, 13));
        b.setBackground(primary ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.TL_BR)
                : Ui.round(this, 0, Ui.GOLD3, 1, 16));
        b.setOnClickListener(v -> { Ui.buzz(this, false); l.onClick(v); });
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void pin(int kind) {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        ComponentName cn = new ComponentName(this, Widgets.cls(kind));
        boolean ok = false;
        try {
            if (m.isRequestPinAppWidgetSupported()) {
                PendingIntent cb = PendingIntent.getActivity(this, 40 + kind,
                        new Intent(this, ConfigActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
                ok = m.requestPinAppWidget(cn, null, cb);
            }
        } catch (RuntimeException ignored) { }
        if (!ok) Toast.makeText(this, "اضغط مطولًا على الشاشة الرئيسية ← الأدوات ← «لمسة»", Toast.LENGTH_LONG).show();
    }
}
