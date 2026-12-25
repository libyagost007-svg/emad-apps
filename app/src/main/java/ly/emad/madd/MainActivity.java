package ly.emad.madd;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** إعدادات مَدّ: البيانات فوق، والأزرار في الأسفل، وكل شاشة تكفيها الشاشة من غير تمرير. */
public class MainActivity extends Activity {
    static WeakReference<MainActivity> live = new WeakReference<>(null);
    static void poke() { MainActivity a = live.get(); if (a != null) a.runOnUiThread(() -> { if (!a.isFinishing()) a.show(a.page); }); }

    String page = "home";
    private LinearLayout root;
    private Ctl ctl;
    private float s = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        ctl = new Ctl(this);
        live = new WeakReference<>(this);
        if (b != null) page = b.getString("page", "home");
        open(getIntent());
        Keeper.sync(this);
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("page", page); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); open(i); }
    private void open(Intent i) { String p = i == null ? null : i.getStringExtra("page"); if (p != null) { page = p; i.removeExtra("page"); } show(page); }
    @Override protected void onResume() { super.onResume(); live = new WeakReference<>(this); Keeper.sync(this); show(page); }
    @Override protected void onPause() { super.onPause(); demo(false); }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); show(page); }
    @Override public void onBackPressed() { if (page.equals("home")) super.onBackPressed(); else if (page.equals("skip")) show("banks"); else show("home"); }

    private int dp(float v) { return Ui.dp(this, v * s); }
    private Txt t(CharSequence x, float size, android.graphics.Typeface f, int color) { return Ui.text(this, x, size * s, f, color); }

    private void demo(boolean on) { if (Dock.demo == on) return; Dock.demo = on; Dock d = Dock.active(); if (d != null && d.strip != null) d.strip.invalidate(); }

    // ---------------------------------------------------------------- الأذونات

    boolean canOver() { return Settings.canDrawOverlays(this); }
    static boolean fullOn(Context c) {
        String v = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (v != null) for (String k : v.split(":")) if (new ComponentName(c, FullService.class).equals(ComponentName.unflattenFromString(k))) return true;
        return false;
    }
    private boolean dnd() { return getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted(); }
    private boolean stays() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }

    private void ask(String what) {
        P.sp(this).edit().putString("asked", what).apply();
        boolean ok;
        switch (what) {
            case "over": ok = Ctl.go(this, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Ctl.me(this))) || Ctl.go(this, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); break;
            case "full": ok = Ctl.go(this, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); Ui.toast(this, "اختر «التطبيقات المثبتة»، ثم «مَدّ: الوضع الكامل»، ثم شغّله"); break;
            case "write": ok = Ctl.go(this, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Ctl.me(this))) || Ctl.go(this, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)); break;
            case "dnd": ok = Ctl.go(this, new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); break;
            case "notes": ok = Ctl.go(this, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); break;
            case "stay": ok = Ctl.go(this, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Ctl.me(this))) || Ctl.go(this, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); break;
            default: ok = Ctl.go(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Ctl.me(this)));
        }
        if (!ok) Ui.toast(this, "تعذر فتح صفحة الإذن");
    }

    /** إذن طُلب من صفحته وعاد من غير أن يُعطى: غالبًا «إعداد مقيد» لأن التطبيق من خارج المتجر. */
    private boolean blocked() {
        String a = P.sp(this).getString("asked", "");
        return a.equals("over") && !canOver() || a.equals("full") && !fullOn(this) || a.equals("notes") && !Notes.allowed(this);
    }

    // ---------------------------------------------------------------- الشاشات

    void show(String p) {
        page = p;
        demo(p.equals("place"));
        Configuration k = getResources().getConfiguration();
        // خط الهاتف الكبير والشاشة القصيرة: نصغر قليلًا حتى تكفي الشاشة
        s = Math.max(.72f, Math.min(1, k.screenHeightDp / 740f) / Math.max(1, (k.fontScale - 1) * .7f + 1));
        android.view.View box = findViewById(android.R.id.content);
        int w = Ui.dp(this, k.screenWidthDp), room = Ui.dp(this, k.screenHeightDp);
        if (box != null && box.getHeight() > 0 && Math.abs(box.getWidth() - w) < Ui.dp(this, 8)) room = Math.min(room, box.getHeight());
        for (int i = 0; i < 7; i++) {
            make();
            if (page.equals("apps") || page.equals("skip") || s < .56f) break;         // قوائم تُسحب
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (root.getMeasuredHeight() <= room) break;
            s *= Math.max(.9f, Math.min(.98f, (float) room / root.getMeasuredHeight()));
        }
        setContentView(root);
    }

    private void make() {
        root = Ui.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(18), dp(20), dp(16));
        root.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0E3139, Ui.SEA, Ui.DEEP}));
        switch (page) {
            case "tiles": tiles(); break;
            case "apps": apps(); break;
            case "place": place(); break;
            case "banks": banks(); break;
            case "skip": skip(); break;
            default: page = "home"; home();
        }
    }

    private void title(String name, String sub) {
        LinearLayout r = Ui.row(this);
        if (!page.equals("home")) {
            ImageView b = Ui.icon(this, R.drawable.i_back, Ui.PEARL);
            b.setContentDescription("رجوع");
            b.setOnClickListener(v -> onBackPressed());
            r.addView(b, Ui.lp(dp(44), dp(44)));
        }
        r.addView(t(name, 29, Ui.bold, Ui.PEARL).one(), Ui.lp(0, Ui.WRAP, 1));
        root.addView(r);
        if (sub != null) root.addView(t(sub, 15.5f, Ui.reg, Ui.MUTED), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(4)));
    }

    private LinearLayout card() {
        LinearLayout c = Ui.col(this);
        c.setBackground(Ui.round(this, Ui.CARD, 22));
        c.setPadding(dp(16), dp(13), dp(16), dp(13));
        return c;
    }
    private void space() { root.addView(new View(this), Ui.lp(1, 0, 1)); }
    private Txt big(String name, boolean strong, Runnable r) {
        Txt b = t(name, 17, Ui.bold, strong ? Ui.INK : Ui.PEARL).center();
        b.setBackground(Ui.press(this, strong ? Ui.PEARL : Ui.TEAL, 26));
        b.setMinHeight(dp(54));
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private void home() {
        boolean on = P.on(this), paused = P.paused(this), full = Dock.full != null, over = canOver(), works = on && !paused && (full || over);
        title("مَدّ", null);
        LinearLayout c = card();
        c.addView(t(works ? "الستارة تعمل" : paused && on ? "الستارة متوقفة مؤقتًا" : on ? "الستارة تحتاج إلى إذن" : "الستارة متوقفة", 20, Ui.bold, works ? Ui.AQUA : Ui.PEARL));
        c.addView(t(works ? hint() : on && !paused ? "اختر الوضع الكامل أو الخفيف من الأسفل." : "ستارة تحكم تطلع من أسفل الشاشة بسحبة، وكل أزرارها عند إبهامك.", 15.5f, Ui.reg, Ui.PEARL), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(4)));
        if (works) c.addView(t(full ? "الوضع الكامل" : "الوضع الخفيف", 14.5f, Ui.med, Ui.MUTED), Ui.top(Ui.lp(Ui.WRAP, Ui.WRAP), dp(6)));
        root.addView(c, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));

        boolean choose = !full && !over;
        LinearLayout need = card();
        need.setPadding(dp(16), dp(7), dp(16), dp(7));
        int n = 0;
        if (!choose) {
            if (!full) n += perm(need, "الوضع الكامل", "سحب من الحافة نفسها", "full");
            if (!over) n += perm(need, "الظهور فوق التطبيقات", "لمعرفة ملء الشاشة، وللوضع الخفيف", "over");
        }
        if (!Ctl.canWrite(this)) n += perm(need, "تعديل إعدادات النظام", "للسطوع والدوران", "write");
        if (!dnd()) n += perm(need, "عدم الإزعاج", "له وللوضع الصامت", "dnd");
        if (!Notes.allowed(this)) n += perm(need, "الإشعارات", "واسم المقطع الذي تسمعه", "notes");
        if (!stays()) n += perm(need, "البقاء في الخلفية", "حتى لا يوقفه توفير البطارية", "stay");
        if (n > 0) root.addView(need, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(10)));
        if (blocked()) {
            LinearLayout w = card();
            w.setBackground(Ui.round(this, 0xFF3A2A2B, 22));
            w.addView(t("إن كان زر الإذن رماديًا فافتح صفحة التطبيق، ثم النقاط الثلاث، ثم «السماح بالإعدادات المقيدة»، وعد إلى هنا.", 14.5f, Ui.reg, Ui.PEARL));
            Txt b = t("افتح صفحة التطبيق", 15, Ui.bold, Ui.CORAL); b.setPadding(0, dp(9), 0, dp(3)); b.setOnClickListener(v -> ask("app"));
            w.addView(b);
            root.addView(w, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(10)));
        }
        space();
        if (choose) {
            root.addView(mode("الوضع الكامل", "الأفضل للسحبة: من الحافة نفسها. يستعمل إمكانية الوصول، فيعمل وضع الطيران بضغطة.", true, () -> { turn(true); ask("full"); }));
            root.addView(mode("الوضع الخفيف", "بلا إمكانية وصول. تبدأ السحبة فوق أزرار الهاتف بقليل.", false, () -> { turn(true); ask("over"); }), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
            return;
        }
        LinearLayout a = Ui.row(this), b = Ui.row(this);
        a.addView(big("الأزرار", false, () -> show("tiles")), Ui.lp(0, Ui.WRAP, 1)); a.addView(new View(this), Ui.lp(dp(9), 1)); a.addView(big("التطبيقات", false, () -> show("apps")), Ui.lp(0, Ui.WRAP, 1));
        b.addView(big("مكان السحبة", false, () -> show("place")), Ui.lp(0, Ui.WRAP, 1)); b.addView(new View(this), Ui.lp(dp(9), 1)); b.addView(big("المصارف", false, () -> show("banks")), Ui.lp(0, Ui.WRAP, 1));
        root.addView(a); root.addView(b, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
        if (works) root.addView(big("افتح الستارة الآن", false, () -> { Dock d = Dock.active(); if (d != null) d.shade.openNow(); }), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
        root.addView(big(works ? "إيقاف الستارة" : "تشغيل الستارة", true, () -> turn(!works)), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
    }

    private void turn(boolean on) { P.paused(this, false); P.on(this, on); Keeper.sync(this); show(page); }

    private String hint() {
        boolean g = Dock.gestures(this);
        int p = Zone.place(P.place(this), g);
        String where = p == P.CENTER ? "من منتصف" : p == P.RIGHT ? "من يمين" : "من يسار";
        if (g) return "اسحب إلى أعلى " + where + " الشاشة، فوق خط الرئيسية بقليل.";
        return Dock.full != null ? "اسحب إلى أعلى " + where + " الحافة السفلى." : "اسحب إلى أعلى " + where + " المكان الذي فوق أزرار الهاتف.";
    }

    private int perm(LinearLayout in, String name, String why, String what) {
        LinearLayout r = Ui.row(this);
        LinearLayout x = Ui.col(this);
        x.addView(t(name, 15.5f, Ui.bold, Ui.PEARL).one()); x.addView(t(why, 13.5f, Ui.reg, Ui.MUTED).one());
        r.addView(x, Ui.lp(0, Ui.WRAP, 1));
        Txt b = t("السماح", 14.5f, Ui.bold, Ui.AQUA).one().center();
        b.setPadding(dp(8), 0, dp(4), 0);
        r.addView(b, Ui.lp(Ui.WRAP, dp(44)));
        r.setMinimumHeight(dp(52));
        r.setContentDescription("السماح: " + name);
        r.setOnClickListener(v -> ask(what));
        in.addView(r);
        return 1;
    }

    private View mode(String name, String about, boolean strong, Runnable r) {
        LinearLayout c = Ui.col(this);
        c.setBackground(Ui.press(this, strong ? Ui.PEARL : Ui.TEAL, 24));
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        c.addView(t(name, 18.5f, Ui.bold, strong ? Ui.INK : Ui.PEARL));
        c.addView(t(about, 14.5f, Ui.reg, strong ? 0xFF23474C : 0xFFC5D8D5), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(3)));
        c.setContentDescription(name);
        c.setOnClickListener(v -> r.run());
        return c;
    }

    // ---- الأزرار

    private int held = -1;

    private void tiles() {
        List<String> have = P.tiles(this);
        title("الأزرار", "الستارة فيها " + Ui.num(have.size()) + " من " + Ui.num(P.MAX_TILES) + ". اضغط زرًا هنا ثم آخر لتبديل مكانيهما.");
        LinearLayout c = card(); c.setPadding(dp(8), dp(14), dp(8), dp(12));
        LinearLayout row = null;
        for (int i = 0; i < P.MAX_TILES; i++) {
            if (i % 5 == 0) { row = Ui.row(this); row.setGravity(Gravity.TOP); c.addView(row, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), i == 0 ? 0 : dp(8))); }
            if (i >= have.size()) { row.addView(new View(this), Ui.lp(0, 1, 1)); continue; }
            Ctl.Item it = Ctl.of(have.get(i));
            Tile x = new Tile(this, dp(48), Ui.dpf(this, 12 * s), Ctl.arrow(it));
            x.set(it.name, it.icon, held == i);
            int at = i;
            x.setContentDescription("مكان " + Ui.num(i + 1) + ": " + it.name);
            x.setOnClickListener(v -> {
                if (held < 0) held = at;
                else { java.util.Collections.swap(have, held, at); P.list(this, "tiles", have); held = -1; stale(); }
                show(page);
            });
            row.addView(x, Ui.lp(0, Ui.WRAP, 1));
        }
        root.addView(c, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));
        space();
        root.addView(t(Dock.full != null ? "كل الأزرار تعمل بضغطة، والضغط الطويل يفتح صفحة الزر." : "كل الأزرار. السهم يعني أنه يفتح صفحة النظام، ويعمل بضغطة في الوضع الكامل.", 14.5f, Ui.reg, Ui.MUTED));
        LinearLayout all = Ui.col(this);
        for (int i = 0; i < Ctl.ALL.length; i++) {
            Ctl.Item it = Ctl.ALL[i];
            if (i % 5 == 0) { row = Ui.row(this); row.setGravity(Gravity.TOP); all.addView(row, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), i == 0 ? 0 : dp(9))); }
            boolean in = have.contains(it.id);
            Tile x = new Tile(this, dp(52), Ui.dpf(this, 12 * s), Ctl.arrow(it));
            x.set(it.name, it.icon, in);
            x.setContentDescription((in ? "إزالة " : "إضافة ") + it.name);
            if (!ctl.has(it)) x.setAlpha(.4f);
            x.setOnClickListener(v -> {
                held = -1;
                if (in) { if (have.size() > 1) have.remove(it.id); } else if (have.size() >= P.MAX_TILES) { Ui.toast(this, "الستارة ممتلئة. أزل زرًا أولًا"); return; } else have.add(it.id);
                P.list(this, "tiles", have); stale(); show(page);
            });
            row.addView(x, Ui.lp(0, Ui.WRAP, 1));
        }
        root.addView(all, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(8)));
    }

    static void stale() { if (Dock.full != null) Dock.full.shade.stale(); if (Dock.light != null) Dock.light.shade.stale(); }

    // ---- التطبيقات

    private void apps() {
        List<String> have = Apps.picked(this);
        title("تطبيقات الستارة", have.isEmpty() ? "اختر حتى خمسة تطبيقات." : "اضغط تطبيقًا في الأعلى لإزالته.");
        LinearLayout c = card(); c.setPadding(dp(8), dp(12), dp(8), dp(10)); c.setMinimumHeight(dp(92));
        LinearLayout r = Ui.row(this); r.setGravity(Gravity.TOP); c.addView(r);
        for (int i = 0; i < P.MAX_APPS; i++) {
            if (i >= have.size()) { r.addView(new View(this), Ui.lp(0, 1, 1)); continue; }
            String k = have.get(i);
            Tile x = new Tile(this, dp(48), Ui.dpf(this, 12 * s), false);
            x.app(Apps.name(this, k), Apps.icon(this, k));
            x.setContentDescription("إزالة " + Apps.name(this, k));
            x.setOnClickListener(v -> { have.remove(k); P.list(this, "apps", have); stale(); show(page); });
            r.addView(x, Ui.lp(0, Ui.WRAP, 1));
        }
        root.addView(c, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));
        list(k -> have.contains(k), k -> {
            if (have.contains(k)) have.remove(k); else if (have.size() >= P.MAX_APPS) { Ui.toast(this, "خمسة تطبيقات كحد أقصى"); return; } else have.add(k);
            P.list(this, "apps", have); stale(); show(page);
        });
    }

    private interface Has { boolean in(String pkg); }
    private interface Pick { void tap(String pkg); }
    private int scroll; private List<Apps.App> known;

    private void list(Has has, Pick pick) {
        if (known == null) known = Apps.all(this);
        ListView l = new ListView(this);
        l.setDivider(null); l.setSelector(android.R.color.transparent); l.setVerticalScrollBarEnabled(false);
        l.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return known.size(); }
            @Override public Object getItem(int i) { return known.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup g) {
                Apps.App a = known.get(i);
                LinearLayout r = Ui.row(MainActivity.this);
                r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                r.setPaddingRelative(dp(4), dp(7), dp(8), dp(7));
                ImageView m = new ImageView(MainActivity.this); m.setImageDrawable(Apps.icon(MainActivity.this, a.pkg));
                r.addView(m, Ui.lp(dp(38), dp(38)));
                LinearLayout.LayoutParams q = Ui.lp(0, Ui.WRAP, 1); q.setMarginStart(dp(13));
                r.addView(t(a.name, 16, Ui.med, Ui.PEARL).one(), q);
                boolean in = has.in(a.pkg);
                ImageView x = Ui.icon(MainActivity.this, in ? R.drawable.i_check : R.drawable.i_plus, in ? Ui.INK : Ui.MUTED);
                x.setBackground(Ui.round(MainActivity.this, in ? Ui.PEARL : Ui.FAINT, 17));
                r.addView(x, Ui.lp(dp(34), dp(34)));
                r.setContentDescription(a.name + (in ? "، مختار" : ""));
                r.setOnClickListener(v -> { scroll = l.getFirstVisiblePosition(); pick.tap(a.pkg); });
                return r;
            }
        });
        l.setSelection(scroll);
        root.addView(l, Ui.top(Ui.lp(Ui.MATCH, 0, 1), dp(10)));
    }

    // ---- مكان السحبة

    private void place() {
        boolean g = Dock.gestures(this);
        title("مكان السحبة", null);
        LinearLayout c = card();
        c.addView(t(Dock.active() != null && Dock.active().running() ? "المكان مضيء الآن في أسفل شاشتك. اختر ثم جرّب السحبة فورًا." : "شغّل الستارة من الشاشة الأولى حتى ترى المكان مضيئًا.", 15.5f, Ui.reg, Ui.PEARL));
        if (g) c.addView(t("هاتفك يعمل بالإيماءات، وآخر الشاشة محجوز للرجوع إلى الرئيسية، فيبدأ المكان فوقه.", 14.5f, Ui.reg, Ui.MUTED), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(6)));
        root.addView(c, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));
        space();
        int now = Zone.place(P.place(this), g);
        root.addView(seg("المكان", new String[]{"اليمين", "الوسط", "اليسار"}, now == P.RIGHT ? 0 : now == P.CENTER ? 1 : 2, i -> P.set(this, "place", i == 0 ? P.RIGHT : i == 1 ? P.CENTER : P.LEFT)));
        root.addView(seg("العرض", new String[]{"ضيق", "متوسط", "واسع"}, P.width(this), i -> P.set(this, "width", i)));
        root.addView(seg("الارتفاع", new String[]{"رفيع", "متوسط", "مرتفع"}, P.reach(this), i -> P.set(this, "reach", i)));
        LinearLayout w = card(); w.setPaddingRelative(dp(16), dp(4), dp(14), dp(4));
        w.addView(sw("الخط الدال على المكان", null, P.line(this), "line"));
        w.addView(sw("في ملء الشاشة", "الفيديو والألعاب", P.full(this), "full"));
        w.addView(sw("على شاشة القفل", "في الوضع الكامل، والإشعارات مخفية", P.lock(this), "lock"));
        w.addView(sw("اهتزاز خفيف", null, P.haptic(this), "haptic"));
        root.addView(w, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));
    }

    private interface Choice { void at(int i); }
    private View seg(String name, String[] opts, int now, Choice ch) {
        LinearLayout r = Ui.row(this);
        r.addView(t(name, 15, Ui.med, Ui.MUTED).one(), Ui.lp(dp(72), Ui.WRAP));
        for (int i = 0; i < opts.length; i++) {
            Txt b = t(opts[i], 15, Ui.bold, i == now ? Ui.INK : Ui.PEARL).center().one();
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.press(this, i == now ? Ui.PEARL : Ui.TEAL, 20));
            int at = i;
            b.setContentDescription(name + " " + opts[i]); b.setSelected(i == now);
            b.setOnClickListener(v -> { ch.at(at); apply(); });
            LinearLayout.LayoutParams p = Ui.lp(0, dp(46), 1); p.setMarginStart(dp(7));
            r.addView(b, p);
        }
        r.setPadding(0, dp(4), 0, dp(4));
        return r;
    }

    private void apply() { Dock d = Dock.active(); if (d != null) { d.place(); if (d.strip != null) d.strip.invalidate(); } show(page); }

    private View sw(String name, String sub, boolean on, String key) {
        LinearLayout r = Ui.row(this);
        LinearLayout x = Ui.col(this);
        x.addView(t(name, 15.5f, Ui.med, Ui.PEARL).one());
        if (sub != null) x.addView(t(sub, 13.5f, Ui.reg, Ui.MUTED).one());
        r.addView(x, Ui.lp(0, Ui.WRAP, 1));
        FrameLayout b = new FrameLayout(this);
        b.setBackground(Ui.round(this, on ? Ui.AQUA : 0x33FFFFFF, 15));
        View k = new View(this); k.setBackground(Ui.round(this, on ? Ui.INK : 0xFFFFFFFF, 12));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(22), dp(22), (on ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL);
        p.leftMargin = p.rightMargin = dp(4);
        b.addView(k, p);
        r.addView(b, Ui.lp(dp(50), dp(30)));
        r.setMinimumHeight(dp(50));
        r.setContentDescription(name + (on ? "، مشغّل" : "، متوقف"));
        r.setOnClickListener(v -> { P.set(this, key, !on); apply(); });
        return r;
    }

    // ---- المصارف

    private void banks() {
        boolean full = Dock.full != null;
        title("تطبيقات المصارف", null);
        LinearLayout c = card();
        c.addView(t(full ? "الوضع الكامل مشغّل" : "إمكانية الوصول متوقفة", 18, Ui.bold, Ui.PEARL));
        c.addView(t(full ? "إن رفض تطبيق مصرف أن يفتح، فاضغط الزر الأخير. تنطفئ إمكانية الوصول فورًا" + (canOver() ? "، وتكمل الستارة بالوضع الخفيف." : ". ولتكمل الستارة بعدها بالوضع الخفيف، اسمح لها بالظهور فوق التطبيقات.")
            : "لا يرى تطبيق المصرف من مَدّ إمكانية وصول مشغّلة. وإن رفض مع ذلك، فاضغط «إيقاف مؤقت» في إشعار مَدّ.", 15.5f, Ui.reg, Ui.PEARL), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(5)));
        root.addView(c, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(12)));
        LinearLayout e = card();
        int n = P.skip(this).size();
        e.addView(t(n == 0 ? "لا توجد تطبيقات مستثناة" : "تطبيقات مستثناة: " + Ui.num(n), 16, Ui.bold, Ui.PEARL));
        e.addView(t("لا يظهر مكان السحبة فيها. يعمل الاستثناء في الوضع الكامل، ولا يعرف مَدّ عندها إلا اسم التطبيق المفتوح.", 14.5f, Ui.reg, Ui.MUTED), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(4)));
        root.addView(e, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(10)));
        space();
        if (full && !canOver()) root.addView(big("السماح بالظهور فوق التطبيقات", false, () -> ask("over")), Ui.lp(Ui.MATCH, Ui.WRAP));
        root.addView(big("اختيار التطبيقات المستثناة", false, () -> { scroll = 0; show("skip"); }), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
        if (full) root.addView(big("أوقف الوضع الكامل الآن", true, FullService::quit), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
        else root.addView(big("شغّل الوضع الكامل", true, () -> ask("full")), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), dp(9)));
    }

    private void skip() {
        Set<String> have = P.skip(this);
        title("التطبيقات المستثناة", have.isEmpty() ? "لا يظهر مكان السحبة في ما تختاره." : "المختار: " + Ui.num(have.size()));
        list(have::contains, k -> { if (!have.remove(k)) have.add(k); P.skip(this, have); if (FullService.me != null) FullService.me.listen(); show(page); });
    }
}
