package ly.emad.subat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private final List<Engine.App> all = new ArrayList<>();
    private final List<Engine.App> shown = new ArrayList<>();
    private Engine.Usage usage;
    private String query = "";
    private boolean busy;

    private LinearLayout setupCard;
    private TextView status, statFrozen, statUsage, statUsageSub, mainBtn, modeFreeze, modeSleep, note, listTitle, selAll;
    private Adapter adapter;

    private final Shizuku.OnBinderReceivedListener onBinder = () -> ui.post(this::refresh);
    private final Shizuku.OnBinderDeadListener onDead = () -> ui.post(this::refresh);
    private final Shizuku.OnRequestPermissionResultListener onPerm = (code, res) -> ui.post(this::refresh);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ListView list = new ListView(this);
        list.setBackgroundColor(Ui.BG);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dpi(this, 24));
        list.addHeaderView(header(), null, false);
        list.addFooterView(footer(), null, false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        setContentView(list);
        try {
            Shizuku.addBinderReceivedListenerSticky(onBinder);
            Shizuku.addBinderDeadListener(onDead);
            Shizuku.addRequestPermissionResultListener(onPerm);
        } catch (Throwable ignored) { }
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    @Override protected void onDestroy() {
        try {
            Shizuku.removeBinderReceivedListener(onBinder);
            Shizuku.removeBinderDeadListener(onDead);
            Shizuku.removeRequestPermissionResultListener(onPerm);
        } catch (Throwable ignored) { }
        bg.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) { return Ui.dpi(this, v); }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    // ───────────── الواجهة العلوية ─────────────
    private View header() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(4));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "سُبات", 34, Ui.bold, Ui.GOLD1));
        status = Ui.text(this, "", 13, Ui.med, Ui.MUTED);
        titles.addView(status, lp(-2, -2, 6));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_app);
        top.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        root.addView(top);

        setupCard = new LinearLayout(this);
        setupCard.setOrientation(LinearLayout.VERTICAL);
        setupCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        setupCard.setBackground(Ui.round(this, 0xFF1A1420, Ui.RED, 1, 20));
        root.addView(setupCard, lp(-1, -2, 18));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] f = statCard(stats, "مجمّدة ونائمة", 0);
        statFrozen = f[0];
        TextView[] u = statCard(stats, "الاستهلاك منذ آخر شحن", 12);
        statUsage = u[0];
        statUsageSub = u[1];
        root.addView(stats, lp(-1, -2, 18));

        LinearLayout modes = new LinearLayout(this);
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        modes.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 18));
        modeFreeze = chip("تجميد كامل");
        modeSleep = chip("سكون عميق");
        modes.addView(modeFreeze, new LinearLayout.LayoutParams(0, dp(42), 1));
        modes.addView(modeSleep, new LinearLayout.LayoutParams(0, dp(42), 1));
        modeFreeze.setOnClickListener(v -> setMode(true));
        modeSleep.setOnClickListener(v -> setMode(false));
        root.addView(modes, lp(-1, -2, 18));

        note = Ui.text(this, "", 12.5f, Ui.reg, Ui.MUTED);
        root.addView(note, lp(-1, -2, 10));

        mainBtn = Ui.text(this, "", 17, Ui.bold, Ui.INK);
        mainBtn.setGravity(Gravity.CENTER);
        mainBtn.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR));
        mainBtn.setOnClickListener(v -> act(new ArrayList<>(Engine.selected(this)), true));
        root.addView(mainBtn, lp(-1, dp(56), 16));

        TextView wakeAll = Ui.text(this, "إيقاظ كل التطبيقات المجمّدة والنائمة", 14.5f, Ui.med, Ui.GOLD1);
        wakeAll.setGravity(Gravity.CENTER);
        wakeAll.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 18));
        wakeAll.setOnClickListener(v -> {
            List<String> p = new ArrayList<>();
            for (Engine.App a : all) if (a.frozen || a.slept) p.add(a.pkg);
            if (p.isEmpty()) toast("لا يوجد تطبيق مجمّد أو نائم");
            else act(p, false);
        });
        root.addView(wakeAll, lp(-1, dp(48), 10));

        EditText search = new EditText(this);
        search.setHint("ابحث عن تطبيق");
        search.setHintTextColor(Ui.OFF);
        search.setTextColor(Ui.TEXT);
        search.setTypeface(Ui.med);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setPadding(dp(16), 0, dp(16), 0);
        search.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 16));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); filter(); }
        });
        root.addView(search, lp(-1, dp(48), 22));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        listTitle = Ui.text(this, "", 13, Ui.med, Ui.LABEL);
        row.addView(listTitle, new LinearLayout.LayoutParams(0, -2, 1));
        selAll = Ui.text(this, "اختيار الكل", 13, Ui.bold, Ui.GOLD2);
        selAll.setPadding(dp(8), dp(8), dp(8), dp(8));
        selAll.setOnClickListener(v -> toggleAll());
        row.addView(selAll);
        root.addView(row, lp(-1, -2, 16));
        return root;
    }

    private TextView[] statCard(LinearLayout parent, String label, int startMargin) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 20, GradientDrawable.Orientation.TL_BR));
        c.addView(Ui.text(this, label, 12, Ui.med, Ui.MUTED));
        TextView v = Ui.text(this, "—", 26, Ui.bold, Ui.TEXT);
        c.addView(v, lp(-2, -2, 8));
        TextView sub = Ui.text(this, "", 11.5f, Ui.reg, Ui.MUTED);
        c.addView(sub, lp(-2, -2, 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMarginStart(dp(startMargin));
        parent.addView(c, p);
        return new TextView[]{v, sub};
    }

    private TextView chip(String s) {
        TextView t = Ui.text(this, s, 14.5f, Ui.bold, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private View footer() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(20), dp(22), dp(20), dp(8));
        f.addView(Ui.text(this, "اختصارات الشاشة الرئيسية", 13, Ui.med, Ui.LABEL));
        LinearLayout r = new LinearLayout(this);
        TextView a = shortcutBtn("إضافة «جمّد الآن»");
        TextView b = shortcutBtn("إضافة «أيقظ الكل»");
        a.setOnClickListener(v -> pin("freeze", "جمّد الآن", R.drawable.ic_freeze, QuickActivity.FREEZE));
        b.setOnClickListener(v -> pin("wake", "أيقظ الكل", R.drawable.ic_wake, QuickActivity.WAKE));
        r.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, dp(46), 1);
        pb.setMarginStart(dp(10));
        r.addView(b, pb);
        f.addView(r, lp(-1, -2, 10));
        TextView credit = Ui.text(this, "سُبات 1.0 · تطوير م. عماد بكار", 11.5f, Ui.reg, Ui.OFF);
        credit.setGravity(Gravity.CENTER);
        f.addView(credit, lp(-1, -2, 22));
        return f;
    }

    private TextView shortcutBtn(String s) {
        TextView t = Ui.text(this, s, 13, Ui.med, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 14));
        return t;
    }

    private void pin(String id, String label, int icon, String action) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { toast("الشاشة الرئيسية لا تدعم الاختصارات"); return; }
        Intent i = new Intent(action).setClass(this, QuickActivity.class);
        ShortcutInfo s = new ShortcutInfo.Builder(this, id).setShortLabel(label)
                .setIcon(Icon.createWithResource(this, icon)).setIntent(i).build();
        sm.requestPinShortcut(s, null);
    }

    // ───────────── الحالة ─────────────
    private void setMode(boolean freeze) {
        Engine.setFreezeMode(this, freeze);
        Ui.buzz(this, false);
        render();
    }

    private void refresh() {
        renderSetup();
        bg.execute(() -> {
            List<Engine.App> apps = Engine.apps(this);
            Engine.Usage u = null;
            if (Shell.granted()) {
                try { u = Engine.usage(); } catch (Throwable ignored) { }
            }
            if (u != null) for (Engine.App a : apps) {
                Double v = u.byUid.get(a.uid);
                a.mah = v == null ? 0 : v;
            }
            apps.sort((x, y) -> {
                int c = Double.compare(y.mah, x.mah);
                return c != 0 ? c : x.label.compareToIgnoreCase(y.label);
            });
            final Engine.Usage fu = u;
            ui.post(() -> {
                if (isFinishing()) return;
                all.clear();
                all.addAll(apps);
                usage = fu;
                filter();
            });
        });
    }

    private void filter() {
        shown.clear();
        for (Engine.App a : all)
            if (query.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(query) || a.pkg.contains(query)) shown.add(a);
        render();
    }

    private void renderSetup() {
        setupCard.removeAllViews();
        boolean run = Shell.running(), ok = Shell.granted();
        status.setText(ok ? "متصل بـ Shizuku · جاهز" : run ? "Shizuku يعمل · بانتظار الإذن" : "Shizuku غير مشغّل");
        status.setTextColor(ok ? Ui.GREEN : Ui.RED);
        setupCard.setVisibility(ok ? View.GONE : View.VISIBLE);
        if (ok) return;
        setupCard.addView(Ui.text(this, run ? "امنح سُبات إذن Shizuku" : "خطوة واحدة قبل البدء", 16, Ui.bold, Ui.TEXT));
        String body = run
                ? "اضغط الزر ثم اختر «السماح دائمًا»."
                : "سُبات يحتاج تطبيق Shizuku حتى يجمّد التطبيقات بدون روت.\n"
                + "١. ثبّت Shizuku وافتحه.\n"
                + "٢. فعّل «تصحيح الأخطاء اللاسلكي» من خيارات المطوّر واتصل بشبكة واي فاي.\n"
                + "٣. في Shizuku اضغط «إقران» ثم «بدء».\n"
                + "بعد إعادة تشغيل الجوال كرّر الخطوة ٣ فقط.";
        TextView t = Ui.text(this, body, 13.5f, Ui.reg, Ui.MUTED);
        setupCard.addView(t, lp(-1, -2, 8));
        TextView btn = Ui.text(this, run ? "منح الإذن" : "فتح Shizuku أو تحميله", 15, Ui.bold, Ui.INK);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR));
        btn.setOnClickListener(v -> {
            if (run) { Shell.ask(); return; }
            Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"));
            try { startActivity(i); } catch (RuntimeException e) { toast("تعذر الفتح"); }
        });
        setupCard.addView(btn, lp(-1, dp(46), 14));
    }

    private void render() {
        boolean fm = Engine.freezeMode(this);
        modeFreeze.setBackground(fm ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
        modeFreeze.setTextColor(fm ? Ui.INK : Ui.MUTED);
        modeSleep.setBackground(!fm ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.TL_BR) : null);
        modeSleep.setTextColor(!fm ? Ui.INK : Ui.MUTED);
        note.setText(fm
                ? "صفر استهلاك: التطبيق يتوقف كليًا وتختفي أيقونته وتتوقف إشعاراته حتى تفكّه."
                : "يتوقف التطبيق ويُمنع من الخلفية، وتبقى أيقونته. يعمل فقط حين تفتحه أنت.");

        int sel = 0, sleeping = 0;
        for (Engine.App a : all) { if (a.selected) sel++; if (a.frozen || a.slept) sleeping++; }
        mainBtn.setText(busy ? "جارٍ التنفيذ…" : sel == 0 ? "اختر تطبيقات من القائمة"
                : (fm ? "جمّد المختارة (" : "نوّم المختارة (") + sel + ")");
        statFrozen.setText(String.valueOf(sleeping));
        if (usage != null && usage.total > 0) {
            statUsage.setText(String.format(Locale.US, "%,.0f mAh", appsTotal()));
            statUsageSub.setText(usage.capacity > 0
                    ? String.format(Locale.US, "تطبيقاتك من %,.0f mAh للجهاز كله", usage.total) : "تطبيقاتك المثبّتة");
        } else {
            statUsage.setText("—");
            statUsageSub.setText(Shell.granted() ? "لا توجد قراءة بعد" : "يحتاج Shizuku");
        }
        listTitle.setText("تطبيقاتك (" + shown.size() + ") · الأكثر استهلاكًا أولًا");
        boolean allSel = !shown.isEmpty();
        for (Engine.App a : shown) if (!a.selected) { allSel = false; break; }
        selAll.setText(allSel ? "إلغاء الكل" : "اختيار الكل");
        adapter.notifyDataSetChanged();
    }

    private double appsTotal() {
        double t = 0;
        for (Engine.App a : all) if (a.mah > 0) t += a.mah;
        return t;
    }

    private double maxMah() {
        double m = 0;
        for (Engine.App a : all) m = Math.max(m, a.mah);
        return m;
    }

    private void toggle(Engine.App a) {
        a.selected = !a.selected;
        saveSel();
        Ui.buzz(this, false);
        render();
    }

    private void toggleAll() {
        boolean allSel = true;
        for (Engine.App a : shown) if (!a.selected) { allSel = false; break; }
        for (Engine.App a : shown) a.selected = !allSel;
        saveSel();
        render();
    }

    private void saveSel() {
        Set<String> s = new HashSet<>();
        for (Engine.App a : all) if (a.selected) s.add(a.pkg);
        Engine.setSelected(this, s);
    }

    private void act(List<String> pkgs, boolean on) {
        if (busy) return;
        if (!Shell.granted()) { toast("فعّل Shizuku وامنح الإذن أولًا"); return; }
        if (pkgs.isEmpty()) { toast("اختر تطبيقًا واحدًا على الأقل"); return; }
        busy = true;
        Ui.buzz(this, true);
        render();
        final boolean fm = Engine.freezeMode(this);
        bg.execute(() -> {
            String msg;
            try {
                int n = Engine.apply(this, pkgs, on);
                msg = on ? (fm ? "تم تجميد " : "تم تنويم ") + n + " تطبيق" : "تم إيقاظ " + n + " تطبيق";
            } catch (Throwable e) { msg = "تعذر التنفيذ: " + e.getMessage(); }
            final String m = msg;
            ui.post(() -> { busy = false; toast(m); refresh(); });
        });
    }

    private void menu(Engine.App a) {
        boolean fm = Engine.freezeMode(this);
        String[] items = {"فك وفتح التطبيق", fm ? "تجميد الآن" : "تنويم الآن", "إيقاظ"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(a.label)
                .setItems(items, (d, w) -> {
                    List<String> one = new ArrayList<>();
                    one.add(a.pkg);
                    if (w == 0) {
                        if (!Shell.granted() && a.frozen) { toast("يحتاج Shizuku لفك التجميد"); return; }
                        bg.execute(() -> {
                            try { if (a.frozen || a.slept) Engine.open(this, a.pkg);
                                  else { Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
                                         if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } }
                            catch (Throwable e) { ui.post(() -> toast("تعذر الفتح")); }
                        });
                    } else act(one, w == 1);
                }).show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ───────────── صفوف القائمة ─────────────
    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View v, ViewGroup parent) {
            Holder h;
            if (v == null) { h = new Holder(MainActivity.this); v = h.root; v.setTag(h); }
            else h = (Holder) v.getTag();
            h.bind(shown.get(i));
            return v;
        }
    }

    private final class Holder {
        final LinearLayout root;
        final ImageView icon;
        final TextView name, badge, mah, check;
        final FrameLayout track;
        final View bar;
        Engine.App app;

        Holder(Context c) {
            root = new LinearLayout(c);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(dp(14), dp(12), dp(14), dp(12));
            root.setLayoutParams(new ListView.LayoutParams(-1, -2));

            icon = new ImageView(c);
            root.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

            LinearLayout mid = new LinearLayout(c);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout l1 = new LinearLayout(c);
            l1.setGravity(Gravity.CENTER_VERTICAL);
            name = Ui.text(c, "", 15.5f, Ui.bold, Ui.TEXT);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l1.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            badge = Ui.text(c, "", 11, Ui.bold, Ui.TEXT);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            l1.addView(badge);
            mid.addView(l1);
            mah = Ui.text(c, "", 12, Ui.med, Ui.MUTED);
            mid.addView(mah, lp(-2, -2, 6));
            track = new FrameLayout(c);
            track.setBackground(Ui.round(c, Ui.LINE, 0, 0, 3));
            bar = new View(c);
            bar.setBackground(Ui.grad(c, Ui.GOLD2, Ui.GOLD1, 3, GradientDrawable.Orientation.RIGHT_LEFT));
            track.addView(bar, new FrameLayout.LayoutParams(0, -1));
            mid.addView(track, lp(-1, dp(5), 6));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1);
            mp.setMarginStart(dp(14));
            mp.setMarginEnd(dp(14));
            root.addView(mid, mp);

            check = Ui.text(c, "", 16, Ui.bold, Ui.INK);
            check.setGravity(Gravity.CENTER);
            root.addView(check, new LinearLayout.LayoutParams(dp(30), dp(30)));

            root.setOnClickListener(v -> toggle(app));
            root.setOnLongClickListener(v -> { menu(app); return true; });
        }

        void bind(Engine.App a) {
            app = a;
            icon.setImageDrawable(a.icon);
            icon.setAlpha(a.frozen ? 0.4f : 1f);
            name.setText(a.label);
            if (a.frozen) { badge.setText("مجمّد"); badge.setTextColor(0xFF85B7EB); badge.setBackground(Ui.round(root.getContext(), 0x2285B7EB, 0, 0, 10)); }
            else if (a.slept) { badge.setText("نائم"); badge.setTextColor(Ui.GOLD1); badge.setBackground(Ui.round(root.getContext(), 0x22C79A3E, 0, 0, 10)); }
            else { badge.setText("نشط"); badge.setTextColor(Ui.GREEN); badge.setBackground(Ui.round(root.getContext(), 0x223DDC97, 0, 0, 10)); }
            if (a.mah < 0) mah.setText("الاستهلاك: يحتاج Shizuku");
            else {
                double tot = appsTotal();
                mah.setText(String.format(Locale.US, "%.1f mAh · %.0f%%", a.mah, tot > 0 ? a.mah * 100 / tot : 0));
            }
            double max = maxMah();
            final float frac = (float) (max > 0 && a.mah > 0 ? a.mah / max : 0);
            track.post(() -> {
                ViewGroup.LayoutParams p = bar.getLayoutParams();
                p.width = Math.round(track.getWidth() * frac);
                bar.setLayoutParams(p);
            });
            check.setText(a.selected ? "✓" : "");
            check.setBackground(a.selected
                    ? Ui.grad(root.getContext(), Ui.GOLD1, Ui.GOLD2, 15, GradientDrawable.Orientation.TL_BR)
                    : Ui.round(root.getContext(), 0, Ui.OFF, 1.5f, 15));
            root.setBackground(a.selected ? Ui.round(root.getContext(), 0xFF0F1626, Ui.GOLD3, 1, 18) : null);
        }
    }
}
