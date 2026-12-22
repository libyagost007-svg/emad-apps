package ly.emad.roam.rased;

import ly.emad.roam.R;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** «رصيد»: رصيد خطوط ليبيانا والمدار وباقاتها في شاشة وحدة، والتعبئة من داخل التطبيق. */
public class RasedActivity extends Activity {
    static final int HOME = 0, CHARGE = 1, ALERTS = 2, CODES = 3;
    static final String[] TABS = {"الرئيسية", "تعبئة", "التنبيهات", "الأكواد"};
    static final int REQ_PERMS = 11, REQ_PHOTO = 12, REQ_SMS = 13;

    final Handler h = new Handler(Looper.getMainLooper());
    LinearLayout page, nav;
    ScrollView scroll;
    int tab = HOME;
    String detailKey;           // صفحة تفاصيل خط مفتوحة
    String chargeKey;           // الخط المختار للتعبئة
    String card = "";
    boolean refreshing, charging;
    String chargeReply, chargeError;
    Boolean chargeOk;
    int codesOp = Codes.LIBYANA;
    final String[] draft = new String[4];
    String testText, testRaw;
    int testing = -1;
    Uri photo;
    AlertDialog lastDialog;     // للاختبار

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = Ui.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(Ui.grad(this, new int[]{0xFF0B0E13, 0xFF0E121A}, 0, GradientDrawable.Orientation.TOP_BOTTOM));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page = Ui.col(this);
        page.setPadding(dp(18), dp(22), dp(18), dp(24));
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));
        root.addView(scroll, Ui.lp(-1, 0, 1));
        nav = Ui.row(this);
        nav.setPadding(dp(8), dp(6), dp(8), dp(8));
        nav.setBackgroundColor(0xFF0B0E13);
        root.addView(nav, Ui.lp(-1, -2));
        setContentView(root);
        Notify.channels(this);
        RefreshJob.schedule(this);
        intent(getIntent());
        askAll();
        render();
        autoRefresh();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        intent(i);
        render();
    }

    private void intent(Intent i) {
        if (i == null) return;
        String line = i.getStringExtra("line");
        int t = i.getIntExtra("tab", -1);
        if (t == CHARGE) { tab = CHARGE; chargeKey = line; detailKey = null; }
        else if (line != null) { tab = HOME; detailKey = line; }
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override public void onBackPressed() {
        if (detailKey != null) { detailKey = null; render(); return; }
        if (tab != HOME) { tab = HOME; render(); return; }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ الأذونات
    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    /** كل الأذونات أول ما يفتح، باش يخدم طول بعد التنصيب. */
    private void askAll() {
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECEIVE_SMS})
            if (!has(p)) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        render();
        autoRefresh();
    }

    private void autoRefresh() {
        if (refreshing || !Ussd.allowed(this) || Lines.fake == null && !Lines.canRead(this)) return;
        List<Lines.Line> ls = Lines.all(this);
        long newest = 0;
        for (Lines.Line l : ls) newest = Math.max(newest, Store.snap(this, l.key()).at);
        if (!ls.isEmpty() && System.currentTimeMillis() - newest > 30 * 60_000L) refreshAll();
    }

    void refreshAll() {
        if (refreshing) return;
        refreshing = true;
        render();
        Refresh.all(this, () -> { refreshing = false; render(); });
    }

    void refreshOne(Lines.Line l) {
        if (refreshing) return;
        refreshing = true;
        render();
        Refresh.line(this, l, () -> { refreshing = false; render(); });
    }

    // ------------------------------------------------------------------ الرسم
    void render() {
        if (page == null) return;
        page.removeAllViews();
        if (detailKey != null) {
            Lines.Line l = Lines.find(this, detailKey);
            if (l != null) detail(l); else { detailKey = null; home(); }
        } else if (tab == CHARGE) charge();
        else if (tab == ALERTS) alerts();
        else if (tab == CODES) codes();
        else home();
        nav.setVisibility(View.GONE);
        fadeIn();
    }

    private void fadeIn() {
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(8));
            v.animate().alpha(1f).translationY(0).setStartDelay(i * 35L).setDuration(260).start();
        }
    }

    private void navBar() {
        nav.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int t = i;
            boolean on = detailKey == null ? tab == i : i == HOME;
            TextView b = Ui.text(this, TABS[i], 14, on ? Ui.bold : Ui.med, on ? Ui.GOLD : Ui.SUB);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, dp(12), 0, dp(12));
            b.setTag("nav." + i);
            b.setContentDescription(TABS[i]);
            if (on) b.setBackground(Ui.round(this, 0x1FE2C285, 0, 0, 16));
            b.setOnClickListener(v -> { tab = t; detailKey = null; render(); scroll.scrollTo(0, 0); });
            nav.addView(b, Ui.lp(0, -2, 1));
        }
    }

    private View header(String title, String sub, boolean back) {
        LinearLayout r = Ui.row(this);
        if (back) {
            TextView bk = Ui.text(this, "›", 26, Ui.bold, Ui.GOLD);
            bk.setGravity(Gravity.CENTER);
            bk.setContentDescription("رجوع");
            bk.setTag("btn.back");
            bk.setBackground(Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 14));
            bk.setOnClickListener(v -> onBackPressed());
            r.addView(bk, Ui.margins(this, dp(46), dp(46), 0, 0, 12, 0));
        }
        LinearLayout col = Ui.col(this);
        boolean main = "رصيد".equals(title);
        TextView t = Ui.text(this, title, main ? 28 : back ? 22 : 30, Ui.bold, main || !back ? Ui.GOLD : Ui.TXT);
        col.addView(t);
        if (sub != null) {
            TextView s = Ui.text(this, sub, 13, Ui.reg, Ui.SUB);
            s.setTag("header.sub");
            col.addView(s, Ui.margins(this, -2, -2, 0, 4, 0, 0));
        }
        r.addView(col, Ui.lp(0, -2, 1));
        return r;
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, 14, Ui.bold, Ui.SUB);
        page.addView(t, Ui.margins(this, -1, -2, 2, 18, 2, 8));
        return t;
    }

    private LinearLayout box(boolean hero) {
        LinearLayout b = Ui.col(this);
        b.setPadding(dp(18), dp(16), dp(18), dp(16));
        b.setBackground(hero ? heroBg() : Ui.card(this, 20, false));
        return b;
    }

    private android.graphics.drawable.Drawable heroBg() {
        GradientDrawable f = Ui.grad(this, new int[]{0xFF1C1A15, 0xFF13161C, 0xFF13161C}, 24, GradientDrawable.Orientation.TL_BR);
        f.setStroke(dp(1), 0xFF3A3223);
        return f;
    }

    private View permCard() {
        LinearLayout b = box(false);
        b.setBackground(Ui.warm(this, 20));
        b.addView(Ui.text(this, "«رصيد» يحتاج إذن المكالمات والهاتف", 16, Ui.bold, Ui.TXT));
        TextView t = Ui.text(this, "باش يطلب كود الرصيد من الشريحة في الخلفية ويعرف خطوطك. ما يتصلش بحد وما يفتحش شاشة الاتصال.", 13, Ui.reg, Ui.SUB);
        b.addView(t, Ui.margins(this, -1, -2, 0, 6, 0, 10));
        TextView go = Ui.goldButton(this, "اسمح");
        go.setTag("btn.perms");
        go.setOnClickListener(v -> {
            askAll();
            if (!shouldShowRequestPermissionRationale(Manifest.permission.CALL_PHONE) && !Ussd.allowed(this)) openAppSettings();
        });
        b.addView(go);
        return b;
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException ignored) { }
    }

    // ------------------------------------------------------------------ الرئيسية
    private void home() {
        List<Lines.Line> ls = Lines.all(this);
        long newest = 0;
        for (Lines.Line l : ls) newest = Math.max(newest, Store.snap(this, l.key()).at);
        LinearLayout hd = Ui.row(this);
        hd.addView(header("رصيد", refreshing ? "نحدّثو توا…" : newest > 0 ? "رصيدك ونتك لكل خط · آخر تحديث " + ago(newest) : "رصيدك ونتك لكل خط، من غير ما تكتب كود", true), Ui.lp(0, -2, 1));
        TextView rf = Ui.text(this, refreshing ? "…" : "↻", 22, Ui.bold, Ui.GOLD);
        rf.setGravity(Gravity.CENTER);
        rf.setTag("btn.refresh");
        rf.setContentDescription("تحديث الكل");
        rf.setBackground(Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 14));
        rf.setOnClickListener(v -> refreshAll());
        hd.addView(rf, Ui.lp(dp(46), dp(46)));
        page.addView(hd);

        if (!Ussd.allowed(this) || (Lines.fake == null && !Lines.canRead(this))) {
            page.addView(permCard(), Ui.margins(this, -1, -2, 0, 14, 0, 0));
            return;
        }
        if (ls.isEmpty()) {
            LinearLayout b = box(false);
            b.addView(Ui.text(this, "ما لقيتش خط ليبيانا ولا المدار مفعّل", 16, Ui.bold, Ui.TXT));
            b.addView(Ui.text(this, "فعّل الخط من إعدادات الشرائح، و«رصيد» يلقاه وحده.", 13, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(b, Ui.margins(this, -1, -2, 0, 14, 0, 0));
            return;
        }
        Lines.Line p = Lines.primary(this, ls);
        // خط التجوال أول
        List<Lines.Line> order = new ArrayList<>();
        order.add(p);
        for (Lines.Line l : ls) if (l != p) order.add(l);
        for (Lines.Line l : order) page.addView(lineCard(l), Ui.margins(this, -1, -2, 0, 12, 0, 0));

        LinearLayout bt = Ui.row(this);
        LinearLayout ch = bigButton("تعبئة كرت", "صوّر الكرت ولا اكتب رقمه", true);
        ch.setTag("home.charge");
        ch.setOnClickListener(x -> { tab = CHARGE; chargeKey = p.key(); render(); });
        LinearLayout sp = bigButton("صرفك", "كم تصرف في اليوم", false);
        sp.setTag("home.usage");
        sp.setOnClickListener(x -> { detailKey = p.key(); render(); });
        bt.addView(ch, Ui.lp(0, -2, 1));
        bt.addView(new View(this), Ui.lp(dp(10), 1));
        bt.addView(sp, Ui.lp(0, -2, 1));
        page.addView(bt, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        LinearLayout more = Ui.row(this);
        TextView cd = Ui.lineButton(this, "الأكواد");
        cd.setTag("home.codes");
        cd.setTextColor(0xFFD8D2C6);
        cd.setOnClickListener(x -> { tab = CODES; render(); });
        TextView al = Ui.lineButton(this, "التنبيهات");
        al.setTag("home.alerts");
        al.setTextColor(0xFFD8D2C6);
        al.setOnClickListener(x -> { tab = ALERTS; render(); });
        more.addView(cd, Ui.lp(0, -2, 1));
        more.addView(new View(this), Ui.lp(dp(10), 1));
        more.addView(al, Ui.lp(0, -2, 1));
        page.addView(more, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        TextView note = Ui.text(this, "يتحدث وحده بعد أي شحن ولا رسالة من ليبيانا والمدار", 12, Ui.reg, Ui.SUB);
        note.setGravity(Gravity.CENTER);
        page.addView(note, Ui.margins(this, -1, -2, 0, 10, 0, 0));
    }

    private LinearLayout bigButton(String title, String sub, boolean gold) {
        LinearLayout b = Ui.col(this);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setBackground(gold ? Ui.goldFill(this, 18) : Ui.card(this, 18, false));
        b.addView(Ui.text(this, title, 16, Ui.bold, gold ? Ui.INK : Ui.GOLD));
        b.addView(Ui.text(this, sub, 12, Ui.reg, gold ? 0xCC1A140A : Ui.SUB), Ui.margins(this, -1, -2, 0, 3, 0, 0));
        return b;
    }

    /** كرت خط: الرصيد، الإنترنت الباقي بشريط، الباقة وانتهاءها، والأكواد اللي جابتهم، وزر تحديث. */
    private View lineCard(Lines.Line l) {
        Store.Snap s = Store.snap(this, l.key());
        LinearLayout b = box(Lines.isRoamingPick(this, l));
        b.setTag("line." + l.key());
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout top = Ui.row(this);
        LinearLayout nm = Ui.col(this);
        nm.addView(Ui.text(this, l.name.isEmpty() ? l.opName() : l.name, 15, Ui.bold, Ui.TXT));
        String sub = l.opName() + (Lines.isRoamingPick(this, l) ? " · خط التجوال" : "") + (l.masked().isEmpty() ? "" : " · " + Ui.ltr(l.masked()));
        nm.addView(Ui.text(this, sub, 12, Ui.reg, Ui.SUB));
        top.addView(nm, Ui.lp(0, -2, 1));
        TextView up = Ui.text(this, refreshing ? "…" : "تحديث", 13, Ui.bold, Ui.GOLD);
        up.setTag("line.refresh." + l.key());
        up.setPadding(dp(14), dp(7), dp(14), dp(7));
        up.setBackground(Ui.round(this, 0x24E2C285, 0, 0, 14));
        up.setOnClickListener(x -> refreshOne(l));
        top.addView(up);
        b.addView(top);

        LinearLayout vals = Ui.row(this);
        LinearLayout bc = Ui.col(this);
        bc.addView(Ui.text(this, "الرصيد", 12, Ui.med, Ui.SUB));
        TextView bal = Ui.num(this, s.r.balance == null ? "—" : Alerts.money(s.r.balance) + " د.ل", 22, Ui.GOLD);
        bal.setTag("line.balance." + l.key());
        bc.addView(bal);
        vals.addView(bc, Ui.lp(0, -2, 1));
        LinearLayout dc = Ui.col(this);
        dc.addView(Ui.text(this, "الإنترنت الباقي", 12, Ui.med, Ui.SUB));
        double total = total(l, s);
        TextView dv = Ui.text(this, s.r.dataMb == null ? "—" : Alerts.size(s.r.dataMb) + (total > 0 ? " من " + Alerts.size(total) : ""), 16, Ui.bold, Ui.TXT);
        dv.setTag("line.data." + l.key());
        dc.addView(dv);
        vals.addView(dc, Ui.lp(0, -2, 1));
        b.addView(vals, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        if (s.r.dataMb != null) b.addView(bar(total > 0 ? s.r.dataMb / total : 1), Ui.margins(this, -1, dp(7), 0, 8, 0, 2));

        LinearLayout foot = Ui.row(this);
        String exp = s.r.expiry == null ? null : "تنتهي " + dayMonth(s.r.expiry);
        String mins = s.r.minutes == null ? null : s.r.minutes + " دقيقة" + (s.r.sms != null ? " · " + s.r.sms + " رسالة" : "");
        String info = exp != null && mins != null ? exp + " · " + mins : exp != null ? exp : mins != null ? mins : s.at > 0 ? ago(s.at) : "اضغط تحديث";
        TextView it = Ui.text(this, info, 12, Ui.reg, Ui.SUB);
        it.setTag("line.info." + l.key());
        foot.addView(it, Ui.lp(0, -2, 1));
        String used = codesLine(l);
        TextView uc = Ui.text(this, used, 11, Ui.bold, 0xFFC79A3E);
        uc.setTag("line.codes." + l.key());
        foot.addView(uc);
        b.addView(foot, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        if (!s.error.isEmpty()) {
            TextView er = Ui.text(this, s.error, 12, Ui.med, 0xFFFF9A8B);
            er.setTag("line.error." + l.key());
            b.addView(er, Ui.margins(this, -1, -2, 0, 4, 0, 0));
        }
        b.setOnClickListener(x -> { detailKey = l.key(); render(); });
        return b;
    }

    /** «الرصيد *111# · النت *000*0#»: الأكواد اللي جابت الأرقام (ولا اللي بيطلبها). */
    private String codesLine(Lines.Line l) {
        String bal = Store.learned(this, l.key(), Codes.BAL);
        if (bal.isEmpty()) bal = Store.code(this, l.op, Codes.BAL);
        String net = Store.learned(this, l.key(), Codes.DATA);
        if (net.isEmpty()) net = Store.code(this, l.op, Codes.DATA);
        StringBuilder sb = new StringBuilder();
        if (!bal.isEmpty()) sb.append("الرصيد ").append(Ui.ltr(bal));
        if (!net.isEmpty()) { if (sb.length() > 0) sb.append(" · "); sb.append("النت ").append(Ui.ltr(net)); }
        return sb.toString();
    }

    private void pickPrimary(List<Lines.Line> ls) {
        String[] names = new String[ls.size()];
        for (int i = 0; i < names.length; i++) names[i] = ls.get(i).title() + (Lines.isRoamingPick(this, ls.get(i)) ? " · تجوال" : "");
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("الخط الأساسي")
                .setItems(names, (d, i) -> { Store.setPrimary(this, ls.get(i).key()); render(); })
                .setNegativeButton("إلغاء", null).show();
    }

    private View hero(Lines.Line l) {
        Store.Snap s = Store.snap(this, l.key());
        LinearLayout b = box(true);
        b.setTag("hero");
        LinearLayout top = Ui.row(this);
        TextView tag = Ui.text(this, Lines.isRoamingPick(this, l) ? "الخط الأساسي · تجوال" : "الخط الأساسي", 12, Ui.bold, Ui.GOLD);
        tag.setPadding(dp(10), dp(5), dp(10), dp(5));
        tag.setBackground(Ui.round(this, 0, 0xFF5A4A2C, 1, 14));
        top.addView(tag);
        top.addView(new View(this), Ui.lp(0, 1, 1));
        top.addView(Ui.text(this, l.title(), 13, Ui.reg, Ui.SUB));
        b.addView(top);

        LinearLayout amt = Ui.row(this);
        amt.setGravity(Gravity.BOTTOM);
        TextView v = Ui.num(this, s.r.balance == null ? "—" : Alerts.money(s.r.balance), 44, Ui.TXT);
        v.setTag("hero.balance");
        amt.addView(v);
        amt.addView(Ui.text(this, "  د.ل", 15, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 0, 0, 6));
        b.addView(amt, Ui.margins(this, -1, -2, 0, 14, 0, 6));

        if (s.r.dataMb != null) {
            LinearLayout dl = Ui.row(this);
            dl.addView(Ui.text(this, "الإنترنت الباقي", 14, Ui.med, Ui.TXT), Ui.lp(0, -2, 1));
            double total = total(l, s);
            TextView dv = Ui.text(this, Alerts.size(s.r.dataMb) + (total > 0 ? " من " + Alerts.size(total) : ""), 14, Ui.bold, Ui.TXT);
            dv.setTag("hero.data");
            dl.addView(dv);
            b.addView(dl);
            b.addView(bar(total > 0 ? s.r.dataMb / total : 1), Ui.margins(this, -1, dp(8), 0, 8, 0, 6));
        }
        String exp = expiryLine(s.r.expiry);
        if (exp != null) {
            TextView e = Ui.text(this, exp, 13, Ui.reg, Ui.SUB);
            e.setTag("hero.expiry");
            b.addView(e);
        }
        if (s.r.minutes != null) b.addView(Ui.text(this, s.r.minutes + " دقيقة" + (s.r.sms != null ? " · " + s.r.sms + " رسالة" : ""), 13, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 4, 0, 0));
        if (!s.error.isEmpty()) {
            TextView er = Ui.text(this, s.error, 13, Ui.med, 0xFFFF9A8B);
            er.setTag("hero.error");
            b.addView(er, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        }
        LinearLayout bt = Ui.row(this);
        TextView ch = Ui.goldButton(this, "اشحن");
        ch.setTag("hero.charge");
        ch.setOnClickListener(x -> { tab = CHARGE; chargeKey = l.key(); render(); });
        TextView dt = Ui.lineButton(this, "التفاصيل");
        dt.setTag("hero.details");
        dt.setOnClickListener(x -> { detailKey = l.key(); render(); scroll.scrollTo(0, 0); });
        bt.addView(ch, Ui.lp(0, -2, 1));
        bt.addView(new View(this), Ui.lp(dp(10), 1));
        bt.addView(dt, Ui.lp(0, -2, 1));
        b.addView(bt, Ui.margins(this, -1, -2, 0, 16, 0, 0));
        b.setOnClickListener(x -> { detailKey = l.key(); render(); });
        return b;
    }

    private double total(Lines.Line l, Store.Snap s) {
        if (s.r.dataTotalMb != null && s.r.dataTotalMb > 0) return s.r.dataTotalMb;
        double m = Math.max(Store.maxSeen(this, l.key()), s.r.dataMb == null ? 0 : s.r.dataMb);
        return m > (s.r.dataMb == null ? 0 : s.r.dataMb) ? m : 0;
    }

    private View bar(double frac) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.round(this, Ui.TRACK, 0, 0, 8));
        View fill = new View(this);
        fill.setBackground(Ui.goldFill(this, 8));
        f.addView(fill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
        f.post(() -> {
            int w = (int) (f.getWidth() * Math.max(0.02, Math.min(1, frac)));
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(0, w);
            a.setDuration(800);
            a.addUpdateListener(x -> { fill.getLayoutParams().width = (int) x.getAnimatedValue(); fill.requestLayout(); });
            a.start();
        });
        return f;
    }

    private View small(Lines.Line l) {
        Store.Snap s = Store.snap(this, l.key());
        LinearLayout b = box(false);
        b.setTag("line." + l.key());
        LinearLayout r1 = Ui.row(this);
        View dot = new View(this);
        dot.setBackground(Ui.round(this, l.op == Codes.MADAR ? 0xFF6FBF8E : 0xFFB98BE0, 0, 0, 5));
        r1.addView(dot, Ui.margins(this, dp(10), dp(10), 0, 0, 8, 0));
        r1.addView(Ui.text(this, l.title(), 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        r1.addView(Ui.text(this, s.r.balance == null ? "—" : Ui.ltr(Alerts.money(s.r.balance)) + " د.ل", 16, Ui.bold, Ui.TXT));
        b.addView(r1);
        LinearLayout r2 = Ui.row(this);
        r2.addView(Ui.text(this, s.r.dataMb == null ? (s.error.isEmpty() ? "اضغط تحديث" : s.error) : "إنترنت: " + Alerts.size(s.r.dataMb), 13, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
        String e = s.r.expiry == null ? "" : "تخلص " + dayMonth(s.r.expiry);
        r2.addView(Ui.text(this, e, 13, Ui.reg, Ui.SUB));
        b.addView(r2, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        b.setOnClickListener(x -> { detailKey = l.key(); render(); scroll.scrollTo(0, 0); });
        return b;
    }

    // ------------------------------------------------------------------ تفاصيل خط
    private void detail(Lines.Line l) {
        Store.Snap s = Store.snap(this, l.key());
        page.addView(header(l.opName() + (Lines.isRoamingPick(this, l) ? " · تجوال" : ""), l.title() + (s.at > 0 ? " · " + ago(s.at) : ""), true));

        LinearLayout top = box(false);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Views.Ring ring = new Views.Ring(this);
        ring.setTag("detail.ring");
        double total = total(l, s);
        if (s.r.dataMb != null) {
            String sz = Alerts.size(s.r.dataMb);
            String[] parts = sz.split(" ");
            ring.set(total > 0 ? (float) (s.r.dataMb / total) : 1f, parts[0], parts.length > 1 ? parts[1] + " باقية" : "");
        } else ring.set(0, "—", "إنترنت");
        top.addView(ring, Ui.lp(dp(124), dp(124)));
        LinearLayout info = Ui.col(this);
        info.addView(Ui.text(this, "الرصيد", 13, Ui.reg, Ui.SUB));
        LinearLayout br = Ui.row(this);
        br.setGravity(Gravity.BOTTOM);
        TextView bal = Ui.num(this, s.r.balance == null ? "—" : Alerts.money(s.r.balance), 24, Ui.TXT);
        bal.setTag("detail.balance");
        bal.setMaxLines(1);
        br.addView(bal);
        br.addView(Ui.text(this, " د.ل", 13, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 0, 0, 3));
        info.addView(br, Ui.margins(this, -2, -2, 0, 2, 0, 10));
        info.addView(Ui.text(this, "الباقة", 13, Ui.reg, Ui.SUB));
        info.addView(Ui.text(this, total > 0 ? Alerts.size(total) : "—", 15, Ui.bold, Ui.TXT));
        top.addView(info, Ui.margins(this, 0, -2, 16, 0, 0, 0));
        ((LinearLayout.LayoutParams) info.getLayoutParams()).weight = 1;
        page.addView(top, Ui.margins(this, -1, -2, 0, 16, 0, 0));

        LinearLayout grid = Ui.row(this);
        grid.addView(tile("تخلص الباقة", s.r.expiry == null ? "—" : dayName(s.r.expiry) + " " + dayMonth(s.r.expiry), "detail.expiry"), Ui.lp(0, -2, 1));
        grid.addView(new View(this), Ui.lp(dp(10), 1));
        grid.addView(tile("الدقايق والرسايل", (s.r.minutes == null ? "—" : s.r.minutes + " دقيقة") + (s.r.sms == null ? "" : " · " + s.r.sms + " رسالة"), "detail.minutes"), Ui.lp(0, -2, 1));
        page.addView(grid, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        // الصرف اليومي
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        List<Usage.Sample> hist = Store.history(this, l.key());
        double[] d = Usage.daily(hist, now, 7, tz);
        double avg = Usage.average(hist, now, 7, tz);
        LinearLayout u = box(false);
        LinearLayout ur = Ui.row(this);
        ur.addView(Ui.text(this, "صرفك في اليوم", 14, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        ur.addView(Ui.text(this, avg > 0 ? "متوسط " + Alerts.size(avg) : "يبان بعد كم تحديث", 13, Ui.reg, Ui.SUB));
        u.addView(ur);
        Views.Bars bars = new Views.Bars(this);
        bars.setTag("detail.bars");
        String[] names = new String[7];
        String[] wd = {"أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت"};
        names[6] = "اليوم";
        Calendar c2 = Calendar.getInstance(tz);
        for (int i = 5; i >= 0; i--) { c2.add(Calendar.DAY_OF_MONTH, -1); names[i] = wd[c2.get(Calendar.DAY_OF_WEEK) - 1]; }
        bars.set(d, names);
        u.addView(bars, Ui.margins(this, -1, dp(96), 0, 12, 0, 8));
        Double left = s.r.dataMb == null ? null : Usage.daysLeft(s.r.dataMb, avg);
        Long toExp = Alerts.daysTo(s.r.expiry, now, tz);
        if (left != null) {
            String t = "على هالمعدل الباقة تكفيك " + Math.max(1, Math.round(left)) + " يوم" + (toExp != null ? "، وهي تخلص بعد " + toExp + "." : ".");
            TextView tv = Ui.text(this, t, 13, Ui.reg, Ui.SUB);
            tv.setTag("detail.forecast");
            u.addView(tv);
        }
        page.addView(u, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        if (!s.raw.isEmpty() || !s.error.isEmpty()) {
            LinearLayout raw = box(false);
            raw.setBackground(Ui.round(this, 0xFF12161C, 0xFF3A3223, 1, 16));
            raw.addView(Ui.text(this, s.error.isEmpty() ? "آخر رد · " + Ui.ltr(s.rawCode) : s.error, 13, Ui.bold, s.error.isEmpty() ? Ui.GOLD : 0xFFFF9A8B));
            if (!s.raw.isEmpty()) {
                TextView rt = Ui.text(this, s.raw, 14, Ui.reg, 0xFFD8D2C6);
                rt.setTag("detail.raw");
                rt.setTextIsSelectable(true);
                raw.addView(rt, Ui.margins(this, -1, -2, 0, 6, 0, 0));
            }
            page.addView(raw, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        }

        LinearLayout bt = Ui.row(this);
        TextView ch = Ui.goldButton(this, "اشحن الخط");
        ch.setTag("detail.charge");
        ch.setOnClickListener(x -> { tab = CHARGE; chargeKey = l.key(); detailKey = null; render(); });
        TextView rf = Ui.lineButton(this, refreshing ? "نحدّثو…" : "حدّث الآن");
        rf.setTag("detail.refresh");
        rf.setOnClickListener(x -> refreshOne(l));
        bt.addView(ch, Ui.lp(0, -2, 1));
        bt.addView(new View(this), Ui.lp(dp(10), 1));
        bt.addView(rf, Ui.lp(0, -2, 1));
        page.addView(bt, Ui.margins(this, -1, -2, 0, 16, 0, 0));
    }

    private View tile(String label, String value, String tag) {
        LinearLayout t = box(false);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.addView(Ui.text(this, label, 12, Ui.reg, Ui.SUB));
        TextView v = Ui.text(this, value, 15, Ui.bold, Ui.TXT);
        v.setTag(tag);
        t.addView(v, Ui.margins(this, -1, -2, 0, 4, 0, 0));
        return t;
    }

    // ------------------------------------------------------------------ التعبئة
    private void charge() {
        page.addView(header("تعبئة كرت", "بكرت ليبيانا ولا المدار، من داخل حارس", true));
        if (!Ussd.allowed(this) || (Lines.fake == null && !Lines.canRead(this))) {
            page.addView(permCard(), Ui.margins(this, -1, -2, 0, 16, 0, 0));
            return;
        }
        List<Lines.Line> ls = Lines.all(this);
        if (ls.isEmpty()) {
            page.addView(Ui.text(this, "ما فيش خط ليبيانا ولا المدار مفعّل.", 15, Ui.med, Ui.SUB), Ui.margins(this, -1, -2, 0, 16, 0, 0));
            return;
        }
        Lines.Line sel = null;
        for (Lines.Line l : ls) if (l.key().equals(chargeKey)) sel = l;
        if (sel == null) sel = Lines.primary(this, ls);
        chargeKey = sel.key();

        section("يتعبى في");
        LinearLayout chips = Ui.col(this);
        for (Lines.Line l : ls) {
            boolean on = l == sel;
            TextView c = Ui.text(this, l.title() + (Lines.isRoamingPick(this, l) ? " · تجوال" : ""), 15, Ui.bold, on ? Ui.INK : 0xFFD8D2C6);
            c.setPadding(dp(16), dp(14), dp(16), dp(14));
            c.setTag("charge.line." + l.key());
            c.setBackground(on ? Ui.goldFill(this, 16) : Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 16));
            c.setOnClickListener(v -> { chargeKey = l.key(); chargeReply = null; chargeError = null; render(); });
            chips.addView(c, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }
        page.addView(chips);

        section("الرقم السري للكرت");
        LinearLayout in = Ui.row(this);
        EditText e = new EditText(this);
        e.setTag("charge.card");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        e.setGravity(Gravity.CENTER);
        e.setTextSize(22);
        e.setTypeface(Ui.bold);
        e.setLetterSpacing(0.08f);
        e.setTextColor(Ui.TXT);
        e.setHintTextColor(Ui.MUTE);
        e.setHint("الرقم السري · 13 رقم");
        e.setBackground(Ui.round(this, 0xFF12151B, 0xFF5A4A2C, 1, 16));
        e.setPadding(dp(12), dp(14), dp(12), dp(14));
        e.setText(card);
        e.setSelection(card.length());
        final Lines.Line target = sel;
        TextView preview = Ui.num(this, "", 17, Ui.TXT);
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                card = Parser.digits(s.toString()).replaceAll("\\D", "");
                preview.setText(codeFor(target, card));
            }
        });
        in.addView(e, Ui.lp(0, -2, 1));
        TextView cam = Ui.text(this, "⌗", 24, Ui.bold, Ui.GOLD);
        cam.setGravity(Gravity.CENTER);
        cam.setTag("charge.scan");
        cam.setContentDescription("صوّر الكرت بالكاميرا");
        cam.setBackground(Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 16));
        cam.setOnClickListener(v -> takePhoto());
        in.addView(cam, Ui.margins(this, dp(58), dp(58), 10, 0, 0, 0));
        page.addView(in);
        page.addView(Ui.text(this, "صوّر الكرت بعد ما تكشطه والتطبيق يقرا الرقم", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 2, 6, 0, 0));

        LinearLayout pv = box(false);
        pv.setBackground(Ui.round(this, 0xFF12161C, 0xFF3A3223, 1, 16));
        pv.addView(Ui.text(this, "اللي بيتطلب من شريحة " + sel.opName(), 13, Ui.bold, Ui.GOLD));
        preview.setText(codeFor(sel, card));
        preview.setTag("charge.preview");
        preview.setGravity(Gravity.END);
        pv.addView(preview, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        page.addView(pv, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        TextView go = Ui.goldButton(this, charging ? "نشحنو…" : "اشحن");
        go.setTag("charge.go");
        go.setTextSize(17);
        go.setOnClickListener(v -> confirmCharge(target));
        page.addView(go, Ui.margins(this, -1, -2, 0, 14, 0, 0));

        if (chargeReply != null || chargeError != null) {
            LinearLayout r = box(false);
            r.setTag("charge.result");
            int col = chargeError != null || Boolean.FALSE.equals(chargeOk) ? 0xFFFF9A8B : Boolean.TRUE.equals(chargeOk) ? 0xFF8FC9A3 : Ui.GOLD;
            r.addView(Ui.text(this, chargeError != null ? "ما تمّش الشحن" : Boolean.TRUE.equals(chargeOk) ? "تم الشحن" : Boolean.FALSE.equals(chargeOk) ? "الشركة رفضت الكرت" : "رد الشركة", 15, Ui.bold, col));
            TextView rt = Ui.text(this, chargeError != null ? chargeError : chargeReply, 14, Ui.reg, 0xFFD8D2C6);
            rt.setTag("charge.reply");
            r.addView(rt, Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(r, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        }

        TextView jisr = Ui.lineButton(this, "ما عندكش كرت؟ اشتريه من جسر");
        jisr.setTag("charge.jisr");
        jisr.setTextColor(0xFFD8D2C6);
        jisr.setBackground(Ui.round(this, 0, 0xFF2A2F38, 1, 18));
        jisr.setOnClickListener(v -> openJisr());
        page.addView(jisr, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        long at = Store.lastRechargeAt(this);
        if (at > 0) {
            LinearLayout lr = Ui.row(this);
            lr.addView(Ui.text(this, "آخر تعبئة: " + ago(at), 13, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
            lr.addView(Ui.text(this, Store.lastRechargeOk(this) ? "نجحت" : "ما نجحتش", 13, Ui.bold, Store.lastRechargeOk(this) ? 0xFF8FC9A3 : 0xFFFF9A8B));
            page.addView(lr, Ui.margins(this, -1, -2, 2, 14, 2, 0));
        }
    }

    private String codeFor(Lines.Line l, String card) {
        String code = Store.code(this, l.op, Codes.RECH);
        String shown = card.isEmpty() ? "•••••••••••••" : card;
        return Codes.build(code, shown);
    }

    private void confirmCharge(Lines.Line l) {
        if (charging) return;
        String code = Store.code(this, l.op, Codes.RECH);
        if (!Codes.validCard(card)) { toast("اكتب رقم الكرت (13 رقم) ولا صوّره"); return; }
        if (!Codes.valid(code, Codes.RECH)) { toast("كود الشحن في الإعدادات مش صحيح"); return; }
        String last4 = card.substring(card.length() - 4);
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("نشحن " + l.title() + "؟")
                .setMessage("بالكرت المنتهي بـ " + Ui.ltr(last4) + (Codes.isCall(code) ? "\nنتصلوا من نفس الشريحة بـ " + Ui.ltr(Codes.build(code, card)) : "\nالكود: " + Ui.ltr(Codes.build(code, card))))
                .setPositiveButton("اشحن", (d, w) -> doCharge(l, Codes.build(code, card)))
                .setNegativeButton("إلغاء", null).show();
    }

    void doCharge(Lines.Line l, String ussd) {
        charging = true;
        chargeReply = null; chargeError = null; chargeOk = null;
        render();
        if (Codes.isCall(ussd)) {
            // ليبيانا: 120 والرقم السري ثم اتصال، من نفس الشريحة
            String err = Caller.call(this, l.subId, ussd);
            charging = false;
            long now = System.currentTimeMillis();
            if (err == null) {
                chargeReply = "اتصلنا بـ" + Ui.ltr(ussd.substring(0, Math.min(3, ussd.length()))) + " من " + l.title() + "، والتأكيد يجي برسالة من " + l.opName() + ".";
                chargeOk = null;
                Store.lastRecharge(this, chargeReply, true, now);
                card = "";
                h.postDelayed(() -> refreshOne(l), 15000);
            } else {
                chargeError = err;
                Store.lastRecharge(this, err, false, now);
            }
            render();
            return;
        }
        Ussd.run(this, l.subId, ussd, (reply, err) -> {
            charging = false;
            long now = System.currentTimeMillis();
            if (reply != null) {
                chargeReply = reply.isEmpty() ? "وصل الطلب للشركة، والتأكيد يجي برسالة" : reply.trim();
                chargeOk = Parser.rechargeOk(reply);
                Store.lastRecharge(this, chargeReply, !Boolean.FALSE.equals(chargeOk), now);
                if (!Boolean.FALSE.equals(chargeOk)) {
                    card = "";
                    // الرد ساعات فيه الرصيد الجديد
                    Parser.Reading r = Parser.parse(reply);
                    if (!r.empty()) {
                        Store.Snap s = Store.snap(this, l.key());
                        s.r.merge(r); s.at = now; s.raw = reply.trim(); s.rawCode = "الشحن";
                        Store.putSnap(this, l.key(), s);
                    }
                    h.postDelayed(() -> refreshOne(l), 4000);
                }
            } else {
                chargeError = err == null ? "تعذّر الشحن" : err;
                Store.lastRecharge(this, chargeError, false, now);
            }
            render();
        });
    }

    private void openJisr() {
        Intent i = getPackageManager().getLaunchIntentForPackage("ly.emad.cards");
        if (i == null) { toast("«جسر» مش منصّب على الجوال"); return; }
        startActivity(i);
    }

    private void takePhoto() {
        try {
            File dir = new File(getCacheDir(), "scan");
            dir.mkdirs();
            File f = new File(dir, "card.jpg");
            photo = FileProvider.getUriForFile(this, "ly.emad.roam.files", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, photo)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            toast("الكاميرا مش متاحة، اكتب الرقم");
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || photo == null) return;
        toast("نقرو الرقم…");
        Scan.fromUri(this, photo, (c, all) -> {
            if (c == null) { toast("ما قريتش الرقم، صوّر قريب وفي ضو"); return; }
            card = c;
            render();
        });
    }

    // ------------------------------------------------------------------ التنبيهات
    private void alerts() {
        page.addView(header("التنبيهات", "ننبّهوك قبل ما يخلص الرصيد ولا الباقة", true));
        Alerts.Limits l = Store.limits(this);
        section("نبّهني لما");
        page.addView(rule("الرصيد تحت", "لكل الخطوط", l.balance > 0 ? Alerts.money(l.balance).replaceAll("\\.?0+$", "") + " د.ل" : "مطفي", "lim.bal",
                v -> { l.balance = v; }, l.balance, "الرصيد بالدينار"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("الإنترنت تحت", "خطوط الموبايل", l.dataMb > 0 ? Alerts.size(l.dataMb) : "مطفي", "lim.data",
                v -> { l.dataMb = v * 1024; }, l.dataMb / 1024, "بالقيقا"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("الباقة تخلص بعد", "لكل الخطوط", l.days > 0 ? l.days + " يوم" : "مطفي", "lim.days",
                v -> { l.days = (int) Math.round(v); }, l.days, "بالأيام"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("الدقايق تحت", "لكل الخطوط", l.minutes > 0 ? l.minutes + " دقيقة" : "مطفي", "lim.min",
                v -> { l.minutes = Math.round(v); }, l.minutes, "بالدقايق"), Ui.margins(this, -1, -2, 0, 0, 0, 8));

        section("كل قداش يتحدث في الخلفية");
        LinearLayout ch = Ui.row(this);
        int[] mins = {120, 360, 0};
        String[] lab = {"كل ساعتين", "كل 6 ساعات", "يدوي"};
        int cur = Store.interval(this);
        for (int i = 0; i < 3; i++) {
            final int m = mins[i];
            boolean on = cur == m;
            TextView t = Ui.text(this, lab[i], 14, on ? Ui.bold : Ui.med, on ? Ui.INK : 0xFFD8D2C6);
            t.setGravity(Gravity.CENTER);
            t.setTag("interval." + m);
            t.setPadding(0, dp(12), 0, dp(12));
            t.setBackground(on ? Ui.goldFill(this, 12) : Ui.round(this, 0, 0xFF2A2F38, 1, 12));
            t.setOnClickListener(v -> { Store.setInterval(this, m); RefreshJob.schedule(this); render(); });
            ch.addView(t, Ui.lp(0, -2, 1));
            if (i < 2) ch.addView(new View(this), Ui.lp(dp(8), 1));
        }
        page.addView(ch);

        section("رسايل الشركة");
        boolean smsOn = Store.readSms(this) && has(Manifest.permission.RECEIVE_SMS);
        LinearLayout sm = box(false);
        LinearLayout sr = Ui.row(this);
        sr.addView(Ui.text(this, "اقرا رسايل ليبيانا والمدار", 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        TextView tg = Ui.pill(this, smsOn ? "شغّال" : "مطفي", smsOn ? 0xFF8FC9A3 : Ui.SUB, 13);
        tg.setTag("sms.toggle");
        tg.setOnClickListener(v -> {
            if (!has(Manifest.permission.RECEIVE_SMS)) {
                Store.setReadSms(this, true);
                requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, REQ_SMS);
                if (!shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) smsHelp();
            } else { Store.setReadSms(this, !Store.readSms(this)); render(); }
        });
        sr.addView(tg);
        sm.addView(sr);
        sm.addView(Ui.text(this, "بعد أي شحن ولا خصم ولا رسالة نفاد الباقة، الرقم يتحدث وحده من غير ما يطلب كود.", 13, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
        page.addView(sm);

        if (!has(Manifest.permission.POST_NOTIFICATIONS)) {
            TextView n = Ui.goldButton(this, "اسمح بالإشعارات");
            n.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMS));
            page.addView(n, Ui.margins(this, -1, -2, 0, 14, 0, 0));
        }
    }

    private void smsHelp() {
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("إذن الرسايل")
                .setMessage("لو أندرويد قال «إعداد مقيّد»: افتح معلومات التطبيق ← ⋮ فوق ← «السماح بالإعدادات المقيدة»، ثم ارجع واسمح بالرسايل.")
                .setPositiveButton("افتح معلومات التطبيق", (d, w) -> openAppSettings())
                .setNegativeButton("إلغاء", null).show();
    }

    interface Set { void set(double v); }

    private View rule(String label, String sub, String value, String tag, Set s, double cur, String unit) {
        LinearLayout b = box(false);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout c = Ui.col(this);
        c.addView(Ui.text(this, label, 15, Ui.bold, Ui.TXT));
        c.addView(Ui.text(this, sub, 12, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 3, 0, 0));
        b.addView(c, Ui.lp(0, -2, 1));
        TextView v = Ui.text(this, value, 15, Ui.bold, Ui.GOLD);
        v.setGravity(Gravity.CENTER);
        v.setTag(tag);
        v.setPadding(dp(12), dp(8), dp(12), dp(8));
        v.setBackground(Ui.round(this, 0, 0xFF5A4A2C, 1, 12));
        v.setOnClickListener(x -> {
            EditText e = new EditText(this);
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            e.setText(cur > 0 ? String.format(Locale.US, "%s", trim(cur)) : "");
            e.setHint("0 = مطفي");
            lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(label + " (" + unit + ")").setView(e)
                    .setPositiveButton("احفظ", (d, w) -> {
                        double n;
                        try { n = Parser.num(Parser.digits(e.getText().toString().trim())); } catch (RuntimeException ex) { n = 0; }
                        Alerts.Limits l = Store.limits(this);
                        if (tag.equals("lim.bal")) l.balance = n;
                        else if (tag.equals("lim.data")) l.dataMb = n * 1024;
                        else if (tag.equals("lim.days")) l.days = (int) Math.round(n);
                        else if (tag.equals("lim.min")) l.minutes = Math.round(n);
                        Store.setLimits(this, l);
                        render();
                    })
                    .setNegativeButton("إلغاء", null).show();
        });
        b.addView(v);
        return b;
    }

    private static String trim(double v) {
        String s = String.format(Locale.US, "%.3f", v);
        return s.replaceAll("\\.?0+$", "");
    }

    // ------------------------------------------------------------------ الأكواد
    private void codes() {
        page.addView(header("الأكواد", "من موقعي ليبيانا والمدار الرسميين · تقدر تعدلها", true));
        LinearLayout ops = Ui.row(this);
        ops.setPadding(dp(5), dp(5), dp(5), dp(5));
        ops.setBackground(Ui.round(this, 0xFF141820, 0xFF232831, 1, 16));
        for (int op = 0; op < 2; op++) {
            final int o = op;
            boolean on = codesOp == op;
            TextView t = Ui.text(this, Codes.OP_NAME[op], 15, Ui.bold, on ? Ui.INK : 0xFFD8D2C6);
            t.setGravity(Gravity.CENTER);
            t.setTag("codes.op." + op);
            t.setPadding(0, dp(11), 0, dp(11));
            if (on) t.setBackground(Ui.goldFill(this, 12));
            t.setOnClickListener(v -> { codesOp = o; java.util.Arrays.fill(draft, null); testText = null; testRaw = null; render(); });
            ops.addView(t, Ui.lp(0, -2, 1));
        }
        page.addView(ops, Ui.margins(this, -1, -2, 0, 14, 0, 6));

        for (int k = 0; k < 4; k++) {
            final int kind = k;
            LinearLayout b = box(false);
            b.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout r = Ui.row(this);
            r.addView(Ui.text(this, Codes.KIND_NAME[k], 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
            String src = Store.custom(this, codesOp, k) ? "معدّل منك" : Codes.SOURCE[codesOp][k].isEmpty() ? "حط الكود اللي تستعمله" : Codes.SOURCE[codesOp][k];
            r.addView(Ui.text(this, src, 12, Ui.reg, Store.custom(this, codesOp, k) ? Ui.GOLD : 0xFF8FC9A3));
            b.addView(r);
            LinearLayout row = Ui.row(this);
            EditText e = new EditText(this);
            e.setTag("codes.in." + k);
            e.setSingleLine(true);
            // مش TYPE_CLASS_PHONE: أندرويد يقلب اتجاه الهاتف حسب أرقام اللغة، فيطلع *121# مقلوب في العربي
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            e.setTextDirection(View.TEXT_DIRECTION_LTR);
            e.setGravity(Gravity.CENTER);
            e.setTextSize(18);
            e.setTypeface(Ui.bold);
            e.setTextColor(Ui.TXT);
            e.setHintTextColor(Ui.MUTE);
            e.setHint(k == Codes.RECH ? (codesOp == Codes.LIBYANA ? "120V" : "*112*V#") : "*111#");
            e.setBackground(Ui.round(this, 0xFF0F1217, 0xFF2A2F38, 1, 12));
            e.setPadding(dp(8), dp(10), dp(8), dp(10));
            e.setText(draft[k] != null ? draft[k] : Store.code(this, codesOp, k));
            e.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
                public void onTextChanged(CharSequence s, int a, int b2, int c) { }
                public void afterTextChanged(Editable s) { draft[kind] = s.toString(); }
            });
            row.addView(e, Ui.lp(0, -2, 1));
            if (k != Codes.RECH) {
                TextView t = Ui.lineButton(this, testing == k ? "…" : "تجربة");
                t.setTag("codes.test." + k);
                t.setOnClickListener(v -> testCode(kind));
                row.addView(t, Ui.margins(this, dp(84), -2, 8, 0, 0, 0));
            }
            b.addView(row, Ui.margins(this, -1, -2, 0, 8, 0, 0));
            if (k == Codes.RECH) b.addView(Ui.text(this, "V مكان الرقم السري. كود بدون * و# يتطلب مكالمة (زي 120V متاع ليبيانا). التجربة تكون بكرت حقيقي من شاشة التعبئة.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(b, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }

        if (testText != null) {
            LinearLayout r = box(false);
            r.setTag("codes.result");
            r.setBackground(Ui.round(this, 0xFF12161C, 0xFF3A3223, 1, 16));
            r.addView(Ui.text(this, "نتيجة التجربة", 13, Ui.bold, Ui.GOLD));
            if (testRaw != null) {
                TextView raw = Ui.text(this, testRaw, 14, Ui.reg, 0xFFD8D2C6);
                raw.setTag("codes.raw");
                raw.setTextIsSelectable(true);
                r.addView(raw, Ui.margins(this, -1, -2, 0, 6, 0, 0));
            }
            TextView res = Ui.text(this, testText, 13, Ui.bold, testText.startsWith("التطبيق فهم") ? 0xFF8FC9A3 : 0xFFFF9A8B);
            res.setTag("codes.parsed");
            r.addView(res, Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(r, Ui.margins(this, -1, -2, 0, 4, 0, 8));
        }

        section("كل أكواد " + Codes.OP_NAME[codesOp] + " · من موقعها الرسمي");
        LinearLayout all = box(false);
        all.setTag("codes.all");
        all.setPadding(dp(14), dp(8), dp(14), dp(8));
        for (String[] row : Codes.ALL[codesOp]) {
            LinearLayout r = Ui.row(this);
            r.setPadding(0, dp(7), 0, dp(7));
            r.addView(Ui.text(this, row[1], 14, Ui.med, Ui.TXT), Ui.lp(0, -2, 1));
            if (!row[2].isEmpty()) r.addView(Ui.text(this, "فيه فلوس", 11, Ui.bold, 0xFFFFB347), Ui.margins(this, -2, -2, 0, 0, 8, 0));
            TextView cd = Ui.text(this, Ui.ltr(row[0]), 14, Ui.bold, Ui.GOLD);
            r.addView(cd);
            r.setOnClickListener(v -> {
                android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("code", row[0]));
                toast("انسخ " + row[0]);
            });
            all.addView(r);
        }
        page.addView(all);
        page.addView(Ui.text(this, "أي كود فيه فلوس يسألك قبل ما ينطلب، وما ينطلبش في التحديث أبدًا.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 2, 6, 0, 8));

        LinearLayout bt = Ui.row(this);
        TextView save = Ui.goldButton(this, "اعتمد");
        save.setTag("codes.save");
        save.setOnClickListener(v -> saveCodes());
        TextView reset = Ui.lineButton(this, "رجّع الأصلية");
        reset.setTag("codes.reset");
        reset.setTextColor(0xFFD8D2C6);
        reset.setOnClickListener(v -> { Store.resetCodes(this, codesOp); java.util.Arrays.fill(draft, null); toast("رجعت أكواد " + Codes.OP_NAME[codesOp] + " الأصلية"); render(); });
        bt.addView(save, Ui.lp(0, -2, 1));
        bt.addView(new View(this), Ui.lp(dp(10), 1));
        bt.addView(reset, Ui.lp(0, -2, 1));
        page.addView(bt, Ui.margins(this, -1, -2, 0, 8, 0, 0));
    }

    private String currentCode(int k) {
        return Codes.clean(draft[k] != null ? draft[k] : Store.code(this, codesOp, k));
    }

    private void saveCodes() {
        for (int k = 0; k < 4; k++) {
            String c = currentCode(k);
            if (!Codes.valid(c, k)) { toast("كود «" + Codes.KIND_NAME[k] + "» مش صحيح: يبدأ بـ * وينتهي بـ #" + (k == Codes.RECH ? " (ولا رقم مكالمة زي 120V) وفيه V مرة وحدة" : "")); return; }
        }
        for (int k = 0; k < 4; k++) Store.setCode(this, codesOp, k, currentCode(k));
        java.util.Arrays.fill(draft, null);
        toast("انحفظت أكواد " + Codes.OP_NAME[codesOp]);
        render();
    }

    void testCode(int k) {
        String code = currentCode(k);
        if (code.isEmpty() || !Codes.valid(code, k)) { toast("اكتب كود صحيح قبل التجربة"); return; }
        if (!Ussd.allowed(this)) { askAll(); return; }
        Lines.Line line = null;
        List<Lines.Line> ls = Lines.all(this);
        Lines.Line p = Lines.primary(this, ls);
        if (p != null && p.op == codesOp) line = p;
        else for (Lines.Line l : ls) if (l.op == codesOp) { line = l; break; }
        if (line == null) { toast("ما فيش خط " + Codes.OP_NAME[codesOp] + " مفعّل للتجربة"); return; }
        testing = k;
        testText = "نطلبو " + Ui.ltr(code) + " من " + line.title() + "…";
        testRaw = null;
        render();
        final Lines.Line tl = line;
        Store.Snap scratch = new Store.Snap();
        Refresh.ask(this, tl, scratch, k, code, 0, ok -> {
            testing = -1;
            if (scratch.raw.isEmpty() && !scratch.error.isEmpty()) { testRaw = null; testText = scratch.error; render(); return; }
            testRaw = scratch.raw.isEmpty() ? null : scratch.raw;
            String path = scratch.rawCode.equals(code) ? "" : "\nوصلنا بالقائمة: " + Ui.ltr(scratch.rawCode);
            testText = (ok ? describe(scratch.r) : scratch.error.isEmpty() ? describe(scratch.r) : scratch.error) + path;
            render();
        });
    }

    static String describe(Parser.Reading r) {
        if (r.menu) return "الرد قائمة اختيارات، مش رصيد. جرّب كود ثاني";
        if (r.empty()) return r.error ? "الشركة ردت بخطأ" : "ما فهمتش رقم من الرد";
        List<String> p = new ArrayList<>();
        if (r.balance != null) p.add(Alerts.money(r.balance) + " د.ل");
        if (r.dataMb != null) p.add(Alerts.size(r.dataMb) + (r.dataTotalMb != null ? " من " + Alerts.size(r.dataTotalMb) : ""));
        if (r.minutes != null) p.add(r.minutes + " دقيقة");
        if (r.sms != null) p.add(r.sms + " رسالة");
        if (r.expiry != null) p.add("تخلص " + r.expiry);
        return "التطبيق فهم: " + String.join(" · ", p);
    }

    // ------------------------------------------------------------------ مساعدات
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    static String ago(long t) {
        long m = (System.currentTimeMillis() - t) / 60_000L;
        if (m < 1) return "توا";
        if (m < 60) return "قبل " + m + " دقيقة";
        long h = m / 60;
        if (h < 24) return "قبل " + h + (h == 1 ? " ساعة" : " ساعات");
        long d = h / 24;
        return "قبل " + d + (d == 1 ? " يوم" : " أيام");
    }

    static final String[] MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
    static final String[] DAYS = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};

    static String dayMonth(String iso) {
        try {
            String[] p = iso.split("-");
            return Integer.parseInt(p[2]) + " " + MONTHS[Integer.parseInt(p[1]) - 1];
        } catch (RuntimeException e) { return iso; }
    }

    static String dayName(String iso) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso);
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            return DAYS[c.get(Calendar.DAY_OF_WEEK) - 1];
        } catch (Exception e) { return ""; }
    }

    static String expiryLine(String iso) {
        if (iso == null) return null;
        Long d = Alerts.daysTo(iso, System.currentTimeMillis(), TimeZone.getDefault());
        String base = "الباقة تخلص " + dayName(iso) + " " + dayMonth(iso);
        if (d == null) return base;
        if (d < 0) return "الباقة خلصت " + dayMonth(iso);
        return base + " · " + (d == 0 ? "اليوم" : d == 1 ? "بكرة" : "باقي " + d + " أيام");
    }
}
