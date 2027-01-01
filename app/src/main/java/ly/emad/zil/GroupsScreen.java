package ly.emad.zil;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** رسائل الغرف المكتومة: الموافقة مرة واحدة، والحالة بوضوح، وتقرير يُنسخ لو لم تعطِ الأداة شيئًا. */
public class GroupsScreen extends Activity {
    static final int ASK = 7;
    LinearLayout top, body, foot;
    int pendingId;
    String pendingPkg;
    boolean refused;
    final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable draw = this::draw;
    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { ui.removeCallbacks(draw); ui.postDelayed(draw, 200); }
    };
    /** أثناء القراءة الأولى يتحرك العدد أمامه. */
    private final Runnable tick = new Runnable() { @Override public void run() { if (reading() != null) draw(); ui.postDelayed(this, 700); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.statusBars(this);
        if (b != null) { pendingId = b.getInt("id"); pendingPkg = b.getString("pkg"); refused = b.getBoolean("refused"); }
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.BAR);
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD);
        back.setGravity(Gravity.CENTER);
        back.setMinWidth(Ui.dp(this, 44)); back.setMinHeight(Ui.dp(this, 44));
        back.setContentDescription("رجوع");
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "رسائل الغرف المكتومة", 20, Ui.bold, Ui.TEXT), Ui.weight());
        root.addView(head);
        top = Ui.col(this);
        top.setBackgroundColor(Ui.BAR);
        top.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 14));
        root.addView(top);
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        foot = Ui.col(this);
        foot.setBackgroundColor(Ui.BAR);
        foot.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        root.addView(foot);
        setContentView(root);
    }

    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putInt("id", pendingId); o.putString("pkg", pendingPkg); o.putBoolean("refused", refused);
    }

    @Override protected void onResume() {
        super.onResume();
        registerReceiver(changed, new IntentFilter(Main.CHANGED), RECEIVER_NOT_EXPORTED);
        WaWidget.get(this).fresh(false);
        draw();
        ui.postDelayed(tick, 700);
    }
    @Override protected void onPause() {
        super.onPause();
        try { unregisterReceiver(changed); } catch (RuntimeException ignored) { }
        ui.removeCallbacksAndMessages(null);
    }

    private WaWidget.Slot reading() {
        for (WaWidget.Slot s : WaWidget.get(this).slots.values()) if (s.reading) return s;
        return null;
    }

    void draw() {
        WaWidget w = WaWidget.get(this);
        boolean on = WaWidget.on(this), listener = Prefs.listenerOn(this);
        String why = w.problem();
        WaWidget.Slot r = reading();
        top.removeAllViews(); body.removeAllViews(); foot.removeAllViews();

        // الحالة فوق
        boolean bad = refused || on && (why != null || !listener);
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        c.setBackground(Ui.round(this, bad ? Ui.AMBER_BG : Ui.CARD, bad ? 0xFF8A6A2E : Ui.LINE, 18));
        String title, text;
        if (refused) { title = "لم تتم الموافقة"; text = "لا تُقرأ الغرف المكتومة دون موافقتك. اضغط «تفعيل» متى أردت، ثم وافق في نافذة النظام."; }
        else if (!on) { title = "غير مفعّلة"; text = "تصل من الغرفة المكتومة رسائل الإشارة إليك وحدها. بالتفعيل تظهر هنا بقية رسائلها، وتبقى الغرفة مكتومة."; }
        else if (why != null) { title = "لا تصل رسائل الغرف المكتومة"; text = why; }
        else if (r != null && r.full) { title = "جارٍ القراءة…"; text = r.total > 0 ? "قُرئت " + r.rows + " من " + r.total + " رسالة." : "ينتظر ظِل أداة واتساب."; }
        else if (!listener) { title = "تعمل وظِل مفتوح فقط"; text = "فعّل «الوصول إلى الإشعارات» ليقرأ ظِل الرسائل وهو في الخلفية."; }
        else {
            WaWidget.Slot s = w.slots.get(Listener.WA);
            title = "مفعّلة";
            text = s == null || s.total < 0 ? "ينتظر ظِل أداة واتساب." : s.total == 0 ? WaWidget.reason(s.head > 0 ? WaWidget.HIDDEN : WaWidget.EMPTY)
                    : s.head > s.total ? "حفظ ظِل كل ما في الأداة، وعدده " + s.total + ". والعدد الذي يذكره واتساب " + s.head + "."
                    : "حفظ ظِل كل ما في الأداة. الرسائل غير المقروءة: " + s.total + ".";
        }
        c.addView(Ui.text(this, title, 17, Ui.bold, bad ? Ui.AMBER : on ? Ui.MINT : Ui.GOLD_HI));
        TextView t = Ui.text(this, text, 14, Ui.reg, bad ? 0xFFF1E6CE : Ui.SOFT);
        t.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(t);
        top.addView(c);

        // الشرح
        fact("كيف تعمل؟", "يقرأ ظِل أداة الرسائل غير المقروءة التي يقدّمها واتساب للشاشة الرئيسية. لا تُفتح المحادثة، فلا يعلم أحد أنك قرأت.");
        if (!on) fact("المطلوب منك", "موافقة واحدة في نافذة من النظام تسأل عن إنشاء الأداة. اضغط فيها «إنشاء». ولا تظهر أداة على شاشتك الرئيسية.");
        fact("متى تصل؟", "فور وصولها ما دام ظِل نشطًا. وإن جمّده الهاتف في الخلفية فمع أول إشعار من أي تطبيق، أو عند فتح ظِل.");
        fact("ما الذي لا يصل؟", "ما قرأته في واتساب قبل أن يراه ظِل، وما ترسله أنت. ومن الصور والصوتيات يصل نوعها، لا الملف نفسه."
                + (Db.get(this).hasDual() ? " ورسائل النسخة المزدوجة من واتساب." : ""));

        // الأزرار تحت
        if (!on) {
            add(Ui.button(this, "تفعيل", Ui.GOLD, Ui.INK, 0), v -> enable());
            return;
        }
        if (WaWidget.NO_GRANT.equals(w.code(Listener.WA)) || w.missing() != null)
            add(Ui.button(this, WaWidget.NO_GRANT.equals(w.code(Listener.WA)) ? "تفعيل من جديد" : "تفعيل واتساب أعمال أيضًا", Ui.GOLD, Ui.INK, 0), v -> enable());
        else if (!listener) add(Ui.button(this, "تفعيل الوصول إلى الإشعارات", Ui.GOLD, Ui.INK, 0), v -> Prefs.openListener(this));
        boolean gone = WaWidget.NO_GRANT.equals(w.code(Listener.WA)) || WaWidget.NO_APP.equals(w.code(Listener.WA));
        if (why != null) add(Ui.button(this, "نسخ تقرير المشكلة", gone ? Ui.FIELD : Ui.GOLD, gone ? Ui.TEXT : Ui.INK, gone ? Ui.LINE : 0), v -> copyReport());
        if (why != null && !gone && WaWidget.providers(this, Listener.WA).size() > 1)
            add(Ui.button(this, "تجربة أداة أخرى من واتساب", Ui.FIELD, Ui.TEXT, Ui.LINE), v -> { w.pickNext(Listener.WA); ask(Listener.WA); });
        LinearLayout row = Ui.row(this);
        TextView off = Ui.button(this, "إيقاف", Ui.FIELD, Ui.RED, Ui.LINE), now = Ui.button(this, "تحديث الآن", Ui.FIELD, Ui.MINT, Ui.LINE);
        off.setOnClickListener(v -> { w.off(); Ui.toast(this, "أُوقفت. الرسائل المحفوظة باقية."); draw(); });
        now.setOnClickListener(v -> { w.fresh(true); ui.postDelayed(draw, 1500); Ui.toast(this, "جارٍ القراءة من أداة واتساب…"); });
        row.addView(off, Ui.weight());
        row.addView(new View(this), Ui.lp(Ui.dp(this, 8), 1));
        row.addView(now, Ui.weight());
        if (why == null) {
            TextView rep = Ui.button(this, "نسخ التقرير", Ui.FIELD, Ui.TEXT, Ui.LINE);
            rep.setOnClickListener(v -> copyReport());
            row.addView(new View(this), Ui.lp(Ui.dp(this, 8), 1));
            row.addView(rep, Ui.weight());
        }
        foot.addView(row, Ui.lp(-1, -2));
    }

    private void add(TextView b, View.OnClickListener l) { b.setOnClickListener(l); foot.addView(b, Ui.margins(this, -1, -2, 0, 0, 0, 8)); }

    private void fact(String h, String s) {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        c.setBackground(Ui.round(this, Ui.CARD, Ui.LINE2, 16));
        c.addView(Ui.text(this, h, 14, Ui.bold, Ui.GOLD));
        TextView t = Ui.text(this, s, 13, Ui.reg, Ui.SOFT);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        c.addView(t);
        body.addView(c, Ui.margins(this, -1, -2, 0, 0, 0, 8));
    }

    /** أعداد وأشكال فقط: لا اسم ولا كلمة من رسالة. */
    void copyReport() {
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("تقرير ظِل", WaWidget.get(this).report()));
        Ui.toast(this, "نُسخ التقرير. لا يحتوي على أي اسم أو رسالة.");
    }

    void enable() {
        WaWidget w = WaWidget.get(this);
        refused = false;
        String p = w.missing();
        if (p != null) { ask(p); return; }
        if (!WaWidget.installed(this, Listener.WA) && !WaWidget.installed(this, Listener.WB)) Ui.toast(this, WaWidget.reason(WaWidget.NO_APP));
        else if (WaWidget.on(this)) w.fresh(true);
        else Ui.toast(this, WaWidget.reason(WaWidget.NO_WIDGET));
        draw();
    }

    void ask(String pkg) {
        WaWidget w = WaWidget.get(this);
        int id = w.host().allocateAppWidgetId();
        Intent i = w.bind(pkg, id);
        if (i == null) { bound(pkg, id); return; }
        pendingId = id; pendingPkg = pkg;
        try { startActivityForResult(i, ASK); }
        catch (RuntimeException e) { w.host().deleteAppWidgetId(id); Ui.toast(this, "لا يسمح هذا الهاتف بإضافة الأدوات."); }
    }

    private void bound(String pkg, int id) {
        WaWidget w = WaWidget.get(this);
        w.accept(pkg, id);
        // واتساب أعمال مثبّت أيضًا: أداته بعدها مباشرة
        String next = w.missing();
        if (next != null && !next.equals(pkg)) ask(next); else draw();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != ASK || pendingPkg == null) return;
        String pkg = pendingPkg;
        int id = pendingId;
        pendingPkg = null; pendingId = 0;
        WaWidget w = WaWidget.get(this);
        if (res == RESULT_OK && w.mgr.getAppWidgetInfo(id) != null) { refused = false; bound(pkg, id); return; }
        w.host().deleteAppWidgetId(id);
        refused = !WaWidget.on(this);
        draw();
    }
}
