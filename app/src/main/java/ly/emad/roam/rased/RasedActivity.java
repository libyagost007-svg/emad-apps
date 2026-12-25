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
    static final int HOME = 0, CHARGE = 1, ALERTS = 2, CODES = 3, FINDER = 4, SERVICES = 5;
    static final String[] TABS = {"الرئيسية", "الشحن", "التنبيهات", "الأكواد"};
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
    /** فحص الأكواد: {الكود، شنو يدير، الحالة ✓ ☰ ✕ ⌛ ولا فاضي، اللي فهمناه}. */
    final List<String[]> chk = new ArrayList<>();
    boolean checking;
    int chkOp = -1;
    int testing = -1;
    Uri photo;
    AlertDialog lastDialog;     // للاختبار
    boolean quiet;              // إعادة رسم بلا حركة (التقدّم)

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
        page.setPadding(dp(18), dp(22), dp(18), dp(16));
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
        Refresh.listener = this::progressChanged;
        render();
        h.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        if (Refresh.listener != null) Refresh.listener = null;
        h.removeCallbacks(tick);
    }

    @Override public void onBackPressed() {
        if (detailKey != null) { detailKey = null; render(); return; }
        if (tab == SERVICES && sessMode != S_NONE) {
            if (sessMode == S_MENU && steps.size() > 1) steps.remove(steps.size() - 1);
            else if (sessMode == S_CONFIRM && !steps.isEmpty()) sessMode = S_MENU;
            else { sessMode = S_NONE; steps.clear(); sess = null; }
            render();
            return;
        }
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

    /** للاختبار بس: الاختبارات القديمة تبي التحديث يبدا وحده لما الشاشة تنفتح. عماد: ما ينطلب شي إلا بضغطته. */
    static volatile boolean autoOnOpenForTest;

    private void autoRefresh() {
        if (!autoOnOpenForTest) return;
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
        else if (tab == FINDER) finder();
        else if (tab == SERVICES) services();
        else home();
        nav.setVisibility(View.GONE);
        if (!quiet) fadeIn();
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
        b.addView(Ui.text(this, "يحتاج «رصيد» إلى إذن المكالمات والهاتف", 16, Ui.bold, Ui.TXT));
        TextView t = Ui.text(this, "ليطلب كود الرصيد من الشريحة في الخلفية ويتعرّف على خطوطك. لا يتصل بأحد ولا يفتح شاشة الاتصال.", 13, Ui.reg, Ui.SUB);
        b.addView(t, Ui.margins(this, -1, -2, 0, 6, 0, 10));
        TextView go = Ui.goldButton(this, "السماح");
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
    /** للاختبار: أسماء خطوط موقوفة بدل اللي يقوله «الخطوط». */
    static volatile List<String> stoppedFake;

    private List<String> stoppedLines() {
        if (stoppedFake != null) return stoppedFake;
        if (Lines.fake != null) return new ArrayList<>();
        return ly.emad.roam.Lines.stopped(this);
    }

    /** الكروت فوق (البيانات)، والأزرار تحت في متناول الإبهام. */
    private void home() {
        List<Lines.Line> ls = Lines.all(this);
        long newest = 0;
        for (Lines.Line l : ls) newest = Math.max(newest, Store.snap(this, l.key()).at);
        page.addView(header("رصيد", refreshing ? "جارٍ التحديث…" : newest > 0 ? "رصيد كل خط وبياناته · آخر تحديث " + ago(newest) : "رصيد كل خط وبياناته، دون كتابة أي كود", true));

        if (!Ussd.allowed(this) || (Lines.fake == null && !Lines.canRead(this))) {
            page.addView(permCard(), Ui.margins(this, -1, -2, 0, 14, 0, 0));
            return;
        }
        List<String> off = stoppedLines();
        if (ls.isEmpty() && off.isEmpty()) {
            LinearLayout b = box(false);
            b.setTag("home.empty");
            b.addView(Ui.text(this, "لا يوجد خط مفعّل في الهاتف", 16, Ui.bold, Ui.TXT));
            b.addView(Ui.text(this, "فعّل الخط من إعدادات الشرائح، وسيجده «رصيد» تلقائيًا.", 13, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(b, Ui.margins(this, -1, -2, 0, 14, 0, 0));
            return;
        }
        Lines.Line p = ls.isEmpty() ? null : Lines.primary(this, ls);
        // خط التجوال أول
        List<Lines.Line> order = new ArrayList<>();
        if (p != null) order.add(p);
        for (Lines.Line l : ls) if (l != p) order.add(l);
        for (Lines.Line l : order) page.addView(lineCard(l), Ui.margins(this, -1, -2, 0, 12, 0, 0));
        for (String name : off) page.addView(stoppedCard(name), Ui.margins(this, -1, -2, 0, 12, 0, 0));

        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));
        if (p == null) return;

        // الأزرار تحت: ثلاثة رقاق، وتحتهم «تعبئة كرت» الذهبي وفيه «تحديث»
        LinearLayout more = Ui.row(this);
        more.setTag("home.buttons");
        String[][] bs = {{"home.usage", "الاستهلاك"}, {"home.services", "الخدمات"}, {"home.codes", "الأكواد"}, {"home.alerts", "التنبيهات"}};
        for (int i = 0; i < bs.length; i++) {
            TextView t = Ui.text(this, bs[i][1], 14, Ui.bold, Ui.GOLD);
            t.setGravity(Gravity.CENTER);
            t.setTag(bs[i][0]);
            t.setBackground(Ui.card(this, 16, false));
            final int k = i;
            t.setOnClickListener(x -> {
                if (k == 0) detailKey = p.key();
                else if (k == 1) { tab = SERVICES; svcLine = p.key(); sessMode = S_NONE; steps.clear(); }
                else tab = k == 2 ? CODES : ALERTS;
                render();
            });
            if (i > 0) more.addView(new View(this), Ui.lp(dp(8), 1));
            more.addView(t, Ui.lp(0, dp(48), 1));
        }
        page.addView(more, Ui.margins(this, -1, -2, 0, 14, 0, 0));

        FrameLayout gold = new FrameLayout(this);
        gold.setTag("home.charge");
        gold.setBackground(Ui.goldFill(this, 20));
        gold.setOnClickListener(x -> { tab = CHARGE; chargeKey = p.key(); render(); });
        LinearLayout gt = Ui.col(this);
        gt.setGravity(Gravity.CENTER);
        TextView ct = Ui.text(this, "شحن بطاقة", 18, Ui.bold, Ui.INK);
        ct.setGravity(Gravity.CENTER);
        gt.addView(ct);
        TextView cs = Ui.text(this, "صوّر البطاقة أو اكتب رقمها", 11, Ui.reg, 0xCC1A140A);
        cs.setGravity(Gravity.CENTER);
        gt.addView(cs);
        gold.addView(gt, new FrameLayout.LayoutParams(-1, -1));
        TextView rf = Ui.text(this, refreshing ? "…" : "↻ تحديث", 15, Ui.bold, Ui.INK);
        rf.setGravity(Gravity.CENTER);
        rf.setTag("btn.refresh");
        rf.setContentDescription("تحديث الكل");
        rf.setBackground(Ui.round(this, 0x1F000000, 0, 0, 14));
        rf.setOnClickListener(v -> refreshAll());
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(dp(104), dp(40), Gravity.CENTER_VERTICAL | Gravity.LEFT);
        rl.leftMargin = dp(10);
        gold.addView(rf, rl);
        page.addView(gold, Ui.margins(this, -1, dp(58), 0, 10, 0, 0));
        // مرفوعين شوية عن حافة الشاشة
        page.addView(new View(this), Ui.lp(-1, dp(40)));
    }

    /** خط موقوف: ما نطلبوش رصيده، ونقولوا وين يتشغّل. */
    private View stoppedCard(String name) {
        LinearLayout b = box(false);
        b.setTag("line.off." + name);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, name, 16, Ui.bold, Ui.SUB), Ui.lp(0, -2, 1));
        TextView st = Ui.text(this, "موقوف", 13, Ui.bold, 0xFFFF9A8B);
        st.setPadding(dp(12), dp(5), dp(12), dp(5));
        st.setBackground(Ui.round(this, 0x1FFF9A8B, 0, 0, 12));
        top.addView(st);
        b.addView(top);
        b.addView(Ui.text(this, "هذا الخط مقفل الآن، لذلك لا يُطلب رصيده. فعّله من «الخطوط» لتعود بطاقته هنا.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
        return b;
    }

    /** كرت خط: الرصيد، الإنترنت الباقي بشريط، الباقة وانتهاءها، والأكواد اللي جابتهم. ووقت التحديث: دائرة وخطوات وخط يمشي لين 100%. */
    private View lineCard(Lines.Line l) {
        Store.Snap s = Store.snap(this, l.key());
        Refresh.Progress pr = Refresh.progressOf(l.key());
        long now = System.currentTimeMillis();
        boolean running = pr != null && pr.running();
        boolean justDone = pr != null && !running && pr.ok && now - pr.doneAt < 3000;
        LinearLayout b = box(Lines.isRoamingPick(this, l));
        b.setTag("line." + l.key());
        b.setPadding(dp(16), dp(11), dp(16), dp(12));
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nm = Ui.col(this);
        nm.addView(Ui.text(this, l.name.isEmpty() ? l.opName() : l.name, 17, Ui.bold, Ui.TXT));
        String sub = l.opName() + (l.foreign() && !l.mcc().isEmpty() ? " · " + Finder.countryAr(l.mcc()) : "") + (Lines.isRoamingPick(this, l) ? " · خط التجوال" : "") + (l.masked().isEmpty() ? "" : " · " + Ui.ltr(l.masked()));
        nm.addView(Ui.text(this, sub, 12, Ui.reg, Ui.SUB));
        top.addView(nm, Ui.lp(0, -2, 1));
        if (running) {
            android.widget.ProgressBar spin = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
            spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
            spin.setTag("line.spin." + l.key());
            top.addView(spin, Ui.lp(dp(26), dp(26)));
        } else if (justDone) {
            // لو الشاشة انفتحت والتحديث توه خالص: بعد الثلاث ثواني يرجع زر ↻ (كان يقعد «✓ تم» لين حاجة ثانية تعاود ترسم)
            h.removeCallbacks(afterDone);
            h.postDelayed(afterDone, Math.max(50, 3050 - (now - pr.doneAt)));
            TextView ok = Ui.text(this, "✓ تم", 15, Ui.bold, 0xFF8FC9A3);
            ok.setTag("line.done." + l.key());
            ok.setPadding(dp(14), dp(6), dp(14), dp(6));
            ok.setBackground(Ui.round(this, 0x1F3DDC97, 0, 0, 13));
            top.addView(ok);
        } else {
            TextView up = Ui.text(this, refreshing ? "…" : "↻", 18, Ui.bold, Ui.GOLD);
            up.setTag("line.refresh." + l.key());
            up.setContentDescription("تحديث " + l.title());
            up.setGravity(Gravity.CENTER);
            up.setBackground(Ui.round(this, 0x24E2C285, 0, 0, 14));
            up.setOnClickListener(x -> refreshOne(l));
            top.addView(up, Ui.lp(dp(40), dp(36)));
        }
        b.addView(top);

        if (running) {
            // شنو قاعد يطلب توا
            TextView w = Ui.text(this, "جارٍ الاستعلام عن " + pr.label + "…", 16, Ui.bold, Ui.GOLD);
            w.setTag("line.progress.text." + l.key());
            b.addView(w, Ui.margins(this, -1, -2, 0, 12, 0, 0));
            LinearLayout st = Ui.row(this);
            st.addView(Ui.text(this, "الخطوة " + Math.max(1, pr.step) + " من " + Math.max(1, pr.total), 12, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
            TextView cd = Ui.text(this, Ui.ltr(pr.code), 13, Ui.bold, 0xFFC79A3E);
            cd.setTag("line.progress.code." + l.key());
            st.addView(cd);
            b.addView(st, Ui.margins(this, -1, -2, 0, 4, 0, 0));
            LinearLayout br = Ui.row(this);
            br.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.ProgressBar hb = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            hb.setMax(100);
            hb.setIndeterminate(false);
            hb.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
            hb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.TRACK));
            int pct = (int) Math.round(pr.fraction(now) * 100);
            hb.setProgress(pct);
            hb.setTag("line.progress." + l.key());
            br.addView(hb, Ui.lp(0, dp(10), 1));
            TextView pc = Ui.text(this, pct + "%", 13, Ui.bold, Ui.GOLD);
            pc.setTag("line.progress.pct." + l.key());
            br.addView(pc, Ui.margins(this, -2, -2, 10, 0, 0, 0));
            b.addView(br, Ui.margins(this, -1, -2, 0, 8, 0, 0));
            String last = s.r.balance != null ? "آخر قراءة: الرصيد " + Alerts.money(s.r.balance) + " د.ل" : s.at > 0 ? "آخر قراءة " + ago(s.at) : "أول استعلام عن رصيد هذا الخط";
            b.addView(Ui.text(this, last, 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 8, 0, 0));
            return b;
        }

        LinearLayout vals = Ui.row(this);
        LinearLayout bc = Ui.col(this);
        bc.addView(Ui.text(this, "الرصيد", 12, Ui.med, Ui.SUB));
        TextView bal = s.r.balance == null ? Ui.text(this, missing(s), 15, Ui.bold, Ui.MUTE)
                : Ui.text(this, (s.r.balance < 0 ? Ui.ltr(Alerts.money(s.r.balance)) : Alerts.money(s.r.balance)) + (l.foreign() ? "" : " د.ل"), 26, Ui.bold, Ui.GOLD);
        bal.setTag("line.balance." + l.key());
        bc.addView(bal);
        vals.addView(bc, Ui.lp(0, -2, 1));
        vals.addView(new View(this), Ui.lp(dp(14), 1));      // فراغ بين الرصيد والإنترنت باش ما يتلخبطوش
        LinearLayout dc = Ui.col(this);
        dc.addView(Ui.text(this, "الإنترنت المتبقي", 12, Ui.med, Ui.SUB));
        double total = total(l, s);
        TextView dv = Ui.text(this, s.noNet ? Refresh.NO_NET : s.r.dataMb == null ? missing(s) : Alerts.size(s.r.dataMb) + (total > 0 ? " من " + Alerts.size(total) : ""), s.noNet ? 14 : s.r.dataMb == null ? 15 : 18, Ui.bold, s.r.dataMb == null ? s.noNet ? Ui.SUB : Ui.MUTE : Ui.TXT);
        dv.setTag("line.data." + l.key());
        dc.addView(dv);
        vals.addView(dc, Ui.lp(0, -2, 1));
        b.addView(vals, Ui.margins(this, -1, -2, 0, 7, 0, 0));
        if (!s.pkgs.isEmpty()) packages(b, l, s);
        else if (s.r.dataMb != null) b.addView(bar(total > 0 ? s.r.dataMb / total : 1), Ui.margins(this, -1, dp(8), 0, 10, 0, 2));

        LinearLayout foot = Ui.row(this);
        String exp = s.r.expiry == null ? null : (s.noNet ? "صلاحية الخط " : "تنتهي ") + Alerts.dayMonthFar(s.r.expiry, now);
        String mins = s.r.minutes == null ? null : s.r.minutes + " دقيقة" + (s.r.sms != null ? " · " + s.r.sms + " رسالة" : "");
        String info = exp != null && mins != null ? exp + " · " + mins : exp != null ? exp : mins != null ? mins : s.at > 0 ? ago(s.at) : "اضغط ↻ للتحديث";
        TextView it = Ui.text(this, info, 12, Ui.reg, Ui.SUB);
        it.setTag("line.info." + l.key());
        foot.addView(it, Ui.lp(0, -2, 1));
        String used = codesLine(l);
        TextView uc = Ui.text(this, used, 11, Ui.bold, 0xFFC79A3E);
        uc.setTag("line.codes." + l.key());
        foot.addView(uc);
        b.addView(foot, Ui.margins(this, -1, -2, 0, 5, 0, 0));
        if (s.tookMs > 0) {
            // كل قراءة تكتب قداش خذت: منها قداش رد الشركة، وقداش حارس
            TextView tk = Ui.text(this, Refresh.took(s.tookMs, s.opMs), 11, Ui.reg, Ui.MUTE);
            tk.setTag("line.took." + l.key());
            b.addView(tk, Ui.margins(this, -1, -2, 0, 5, 0, 0));
        }
        if (!s.error.isEmpty()) {
            // الخطأ بكلام واضح، وآخر قراية تقعد بوقتها
            String e = s.error + (s.at > 0 && Ussd.stops(s.error) ? " · آخر قراءة " + ago(s.at) : "");
            TextView er = Ui.text(this, e, 12, Ui.med, 0xFFFF9A8B);
            er.setTag("line.error." + l.key());
            b.addView(er, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        }
        if (l.foreign() && !Store.hasForeign(this, l.mccmnc)) {
            TextView fd = Ui.text(this, "خط " + l.opName() + " جديد · ابحث عن أكواده", 13, Ui.bold, Ui.INK);
            fd.setTag("line.finder." + l.key());
            fd.setGravity(Gravity.CENTER);
            fd.setPadding(dp(12), dp(10), dp(12), dp(10));
            fd.setBackground(Ui.goldFill(this, 14));
            fd.setOnClickListener(x -> openFinder(l));
            b.addView(fd, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        }
        b.setOnClickListener(x -> { detailKey = l.key(); render(); });
        return b;
    }

    /** يحرّك خطوط التقدّم بلا ما يعيد رسم الشاشة (كل ربع ثانية، وقت ما فيه تحديث). */
    private final Runnable afterDone = () -> {
        if (detailKey != null || tab != HOME || page == null) return;
        quiet = true;
        render();
        quiet = false;
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean any = false;
            long now = System.currentTimeMillis();
            for (java.util.Map.Entry<String, Refresh.Progress> e : Refresh.progress.entrySet()) {
                Refresh.Progress pr = e.getValue();
                if (!pr.running()) continue;
                any = true;
                View v = page.findViewWithTag("line.progress." + e.getKey());
                int pct = (int) Math.round(pr.fraction(now) * 100);
                if (v instanceof android.widget.ProgressBar) ((android.widget.ProgressBar) v).setProgress(pct);
                View t = page.findViewWithTag("line.progress.pct." + e.getKey());
                if (t instanceof TextView) ((TextView) t).setText(pct + "%");
            }
            if (any) h.postDelayed(this, 250);
        }
    };

    /** Refresh يقول تغيّرت خطوة: نعيد رسم الرئيسية بهدوء (بلا حركة الظهور). */
    private void progressChanged() {
        if (detailKey != null || tab != HOME || page == null) return;
        quiet = true;
        render();
        quiet = false;
        h.removeCallbacks(tick);
        h.post(tick);
        // «✓ تم» تقعد 3 ثواني وبعدين ترجع الأرقام
        h.postDelayed(() -> { if (detailKey == null && tab == HOME) { quiet = true; render(); quiet = false; } }, 3100);
    }

    /** حصة كل باقة: الاسم، الباقي من كم، خط، وانتهاءها. والباقات اللي ما عندكش في سطر. */
    private void packages(LinearLayout b, Lines.Line l, Store.Snap s) {
        LinearLayout box = Ui.col(this);
        box.setTag("line.pkgs." + l.key());
        for (Store.Pkg g : s.pkgs) {
            LinearLayout r = Ui.row(this);
            r.addView(Ui.text(this, g.name, 14, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
            String v = g.mb != null ? Alerts.size(g.mb) + (g.total != null && g.total > 0 ? " من " + Alerts.size(g.total) : "") : g.unlimited ? "مشترك" : "—";
            TextView tv = Ui.text(this, v, 14, Ui.bold, Ui.TXT);
            tv.setTag("line.pkg." + l.key() + "." + g.name);
            r.addView(tv);
            box.addView(r, Ui.margins(this, -1, -2, 0, 8, 0, 0));
            double fr = g.mb != null && g.total != null && g.total > 0 ? g.mb / g.total : 1;
            box.addView(bar(fr), Ui.margins(this, -1, dp(6), 0, 4, 0, 0));
            if (g.expiry != null) box.addView(Ui.text(this, "تنتهي " + dayMonth(g.expiry), 11, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 3, 0, 0));
        }
        if (!s.pkgNone.isEmpty()) {
            TextView n = Ui.text(this, android.text.TextUtils.join(" و", s.pkgNone) + ": غير مشترك", 11, Ui.reg, Ui.SUB);
            n.setTag("line.pkgnone." + l.key());
            box.addView(n, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        }
        b.addView(box, Ui.margins(this, -1, -2, 0, 6, 0, 0));
    }

    /** «الرصيد *111# · النت *000#»: الأكواد اللي جابت الأرقام (ولا اللي بيطلبها). */
    private String codesLine(Lines.Line l) {
        String bal = Store.learned(this, l.key(), Codes.BAL);
        if (bal.isEmpty()) bal = Store.codeFor(this, l, Codes.BAL);
        String net = Store.learned(this, l.key(), Codes.DATA);
        if (net.isEmpty()) net = Store.codeFor(this, l, Codes.DATA);
        StringBuilder sb = new StringBuilder();
        if (!bal.isEmpty()) sb.append("الرصيد ").append(Ui.ltr(bal));
        if (!net.isEmpty()) { if (sb.length() > 0) sb.append(" · "); sb.append("الإنترنت ").append(Ui.ltr(net)); }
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
        TextView v = Ui.num(this, s.r.balance == null ? missing(s) : Alerts.money(s.r.balance), s.r.balance == null ? 22 : 44, Ui.TXT);
        v.setTag("hero.balance");
        amt.addView(v);
        amt.addView(Ui.text(this, "  د.ل", 15, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 0, 0, 6));
        b.addView(amt, Ui.margins(this, -1, -2, 0, 14, 0, 6));

        if (s.r.dataMb != null) {
            LinearLayout dl = Ui.row(this);
            dl.addView(Ui.text(this, "الإنترنت المتبقي", 14, Ui.med, Ui.TXT), Ui.lp(0, -2, 1));
            double total = total(l, s);
            TextView dv = Ui.text(this, Alerts.size(s.r.dataMb) + (total > 0 ? " من " + Alerts.size(total) : ""), 14, Ui.bold, Ui.TXT);
            dv.setTag("hero.data");
            dl.addView(dv);
            b.addView(dl);
            b.addView(bar(total > 0 ? s.r.dataMb / total : 1), Ui.margins(this, -1, dp(8), 0, 8, 0, 6));
        }
        if (s.noNet) {
            LinearLayout dl = Ui.row(this);
            dl.addView(Ui.text(this, "الإنترنت", 14, Ui.med, Ui.TXT), Ui.lp(0, -2, 1));
            TextView dv = Ui.text(this, Refresh.NO_NET, 14, Ui.bold, Ui.SUB);
            dv.setTag("hero.data");
            dl.addView(dv);
            b.addView(dl, Ui.margins(this, -1, -2, 0, 0, 0, 6));
        }
        String exp = expiryLine(s.r.expiry, s.noNet);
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
        TextView ch = Ui.goldButton(this, "شحن");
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
        if (s.noNet) return 0;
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
        r1.addView(Ui.text(this, s.r.balance == null ? missing(s) : Ui.ltr(Alerts.money(s.r.balance)) + " د.ل", 16, Ui.bold, Ui.TXT));
        b.addView(r1);
        LinearLayout r2 = Ui.row(this);
        r2.addView(Ui.text(this, s.r.dataMb == null ? (!s.error.isEmpty() ? s.error : s.noNet ? Refresh.NO_NET : "اضغط تحديث") : "إنترنت: " + Alerts.size(s.r.dataMb), 13, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
        String e = s.r.expiry == null ? "" : "تنتهي " + dayMonth(s.r.expiry);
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
            ring.set(total > 0 ? (float) (s.r.dataMb / total) : 1f, parts[0], parts.length > 1 ? parts[1] + " متبقية" : "");
        } else ring.set(0, "—", "إنترنت");
        top.addView(ring, Ui.lp(dp(124), dp(124)));
        LinearLayout info = Ui.col(this);
        info.addView(Ui.text(this, "الرصيد", 13, Ui.reg, Ui.SUB));
        LinearLayout br = Ui.row(this);
        br.setGravity(Gravity.BOTTOM);
        TextView bal = Ui.num(this, s.r.balance == null ? missing(s) : Alerts.money(s.r.balance), s.r.balance == null ? 16 : 24, Ui.TXT);
        bal.setTag("detail.balance");
        bal.setMaxLines(1);
        br.addView(bal);
        br.addView(Ui.text(this, " د.ل", 13, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 0, 0, 3));
        info.addView(br, Ui.margins(this, -2, -2, 0, 2, 0, 10));
        info.addView(Ui.text(this, "الباقة", 13, Ui.reg, Ui.SUB));
        info.addView(Ui.text(this, s.noNet ? Refresh.NO_NET : total > 0 ? Alerts.size(total) : "—", 15, Ui.bold, Ui.TXT));
        top.addView(info, Ui.margins(this, 0, -2, 16, 0, 0, 0));
        ((LinearLayout.LayoutParams) info.getLayoutParams()).weight = 1;
        page.addView(top, Ui.margins(this, -1, -2, 0, 16, 0, 0));

        LinearLayout grid = Ui.row(this);
        grid.addView(tile(s.noNet ? "صلاحية الخط" : "انتهاء الباقة", s.r.expiry == null ? "—" : dayName(s.r.expiry) + " " + Alerts.dayMonthFar(s.r.expiry, System.currentTimeMillis()), "detail.expiry"), Ui.lp(0, -2, 1));
        grid.addView(new View(this), Ui.lp(dp(10), 1));
        grid.addView(tile("الدقائق والرسائل", (s.r.minutes == null ? "—" : s.r.minutes + " دقيقة") + (s.r.sms == null ? "" : " · " + s.r.sms + " رسالة"), "detail.minutes"), Ui.lp(0, -2, 1));
        page.addView(grid, Ui.margins(this, -1, -2, 0, 10, 0, 0));

        // الصرف اليومي
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        List<Usage.Sample> hist = Store.history(this, l.key());
        double[] d = Usage.daily(hist, now, 7, tz);
        double avg = Usage.average(hist, now, 7, tz);
        LinearLayout u = box(false);
        LinearLayout ur = Ui.row(this);
        ur.addView(Ui.text(this, "استهلاكك اليومي", 14, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        ur.addView(Ui.text(this, avg > 0 ? "المتوسط " + Alerts.size(avg) : "يظهر بعد عدة تحديثات", 13, Ui.reg, Ui.SUB));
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
            String t = "بهذا المعدل تكفيك الباقة " + Math.max(1, Math.round(left)) + " يوم" + (toExp != null ? "، وتنتهي بعد " + toExp + "." : ".");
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
        TextView ch = Ui.goldButton(this, "شحن الخط");
        ch.setTag("detail.charge");
        ch.setOnClickListener(x -> { tab = CHARGE; chargeKey = l.key(); detailKey = null; render(); });
        TextView rf = Ui.lineButton(this, refreshing ? "جارٍ التحديث…" : "تحديث الآن");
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
        page.addView(header("شحن بطاقة", "ببطاقة ليبيانا أو المدار، من داخل حارس", true));
        if (!Ussd.allowed(this) || (Lines.fake == null && !Lines.canRead(this))) {
            page.addView(permCard(), Ui.margins(this, -1, -2, 0, 16, 0, 0));
            return;
        }
        List<Lines.Line> ls = Lines.all(this);
        if (ls.isEmpty()) {
            page.addView(Ui.text(this, "لا يوجد خط ليبيانا أو المدار مفعّل.", 15, Ui.med, Ui.SUB), Ui.margins(this, -1, -2, 0, 16, 0, 0));
            return;
        }
        Lines.Line sel = null;
        for (Lines.Line l : ls) if (l.key().equals(chargeKey)) sel = l;
        if (sel == null) sel = Lines.primary(this, ls);
        chargeKey = sel.key();

        section("الخط المراد شحنه");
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

        section("الرقم السري للبطاقة");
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
        e.setHint("الرقم السري · 13 رقمًا");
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
        cam.setContentDescription("صوّر البطاقة بالكاميرا");
        cam.setBackground(Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 16));
        cam.setOnClickListener(v -> takePhoto());
        in.addView(cam, Ui.margins(this, dp(58), dp(58), 10, 0, 0, 0));
        page.addView(in);
        page.addView(Ui.text(this, "صوّر البطاقة بعد كشطها وسيقرأ التطبيق الرقم", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 2, 6, 0, 0));

        LinearLayout pv = box(false);
        pv.setBackground(Ui.round(this, 0xFF12161C, 0xFF3A3223, 1, 16));
        pv.addView(Ui.text(this, "ما سيُطلب من شريحة " + sel.opName(), 13, Ui.bold, Ui.GOLD));
        preview.setText(codeFor(sel, card));
        preview.setTag("charge.preview");
        preview.setGravity(Gravity.END);
        pv.addView(preview, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        page.addView(pv, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        TextView go = Ui.goldButton(this, charging ? "جارٍ الشحن…" : "شحن");
        go.setTag("charge.go");
        go.setTextSize(17);
        go.setOnClickListener(v -> confirmCharge(target));
        page.addView(go, Ui.margins(this, -1, -2, 0, 14, 0, 0));

        if (chargeReply != null || chargeError != null) {
            LinearLayout r = box(false);
            r.setTag("charge.result");
            int col = chargeError != null || Boolean.FALSE.equals(chargeOk) ? 0xFFFF9A8B : Boolean.TRUE.equals(chargeOk) ? 0xFF8FC9A3 : Ui.GOLD;
            r.addView(Ui.text(this, chargeError != null ? "لم يتم الشحن" : Boolean.TRUE.equals(chargeOk) ? "تم الشحن" : Boolean.FALSE.equals(chargeOk) ? "رفضت الشركة البطاقة" : "رد الشركة", 15, Ui.bold, col));
            TextView rt = Ui.text(this, chargeError != null ? chargeError : chargeReply, 14, Ui.reg, 0xFFD8D2C6);
            rt.setTag("charge.reply");
            r.addView(rt, Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(r, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        }

        TextView jisr = Ui.lineButton(this, "ليست لديك بطاقة؟ اشترها من جسر");
        jisr.setTag("charge.jisr");
        jisr.setTextColor(0xFFD8D2C6);
        jisr.setBackground(Ui.round(this, 0, 0xFF2A2F38, 1, 18));
        jisr.setOnClickListener(v -> openJisr());
        page.addView(jisr, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        long at = Store.lastRechargeAt(this);
        if (at > 0) {
            LinearLayout lr = Ui.row(this);
            lr.addView(Ui.text(this, "آخر شحن: " + ago(at), 13, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
            lr.addView(Ui.text(this, Store.lastRechargeOk(this) ? "ناجح" : "لم ينجح", 13, Ui.bold, Store.lastRechargeOk(this) ? 0xFF8FC9A3 : 0xFFFF9A8B));
            page.addView(lr, Ui.margins(this, -1, -2, 2, 14, 2, 0));
        }
    }

    private String codeFor(Lines.Line l, String card) {
        String code = Store.codeFor(this, l, Codes.RECH);
        String shown = card.isEmpty() ? "•••••••••••••" : card;
        return Codes.build(code, shown);
    }

    private void confirmCharge(Lines.Line l) {
        if (charging) return;
        String code = Store.codeFor(this, l, Codes.RECH);
        if (code.isEmpty()) { toast("لا يوجد كود شحن لـ" + l.opName() + ". افتح «كاشف الأكواد»"); return; }
        if (!Codes.validCard(card)) { toast("اكتب رقم البطاقة (13 رقمًا) أو صوّرها"); return; }
        if (!Codes.valid(code, Codes.RECH)) { toast("كود الشحن في الإعدادات غير صحيح"); return; }
        String last4 = card.substring(card.length() - 4);
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("شحن " + l.title() + "؟")
                .setMessage("بالبطاقة المنتهية بـ " + Ui.ltr(last4) + (Codes.isCall(code) ? "\nسيُجرى اتصال من الشريحة نفسها بـ " + Ui.ltr(Codes.build(code, card)) : "\nالكود: " + Ui.ltr(Codes.build(code, card))))
                .setPositiveButton("شحن", (d, w) -> doCharge(l, Codes.build(code, card)))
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
                chargeReply = "اتصلنا بـ" + Ui.ltr(ussd.substring(0, Math.min(3, ussd.length()))) + " من " + l.title() + "، وسيصل التأكيد برسالة من " + l.opName() + ".";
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
                chargeReply = reply.isEmpty() ? "وصل الطلب إلى الشركة، وسيصل التأكيد برسالة" : reply.trim();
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

    // ------------------------------------------------------------------ كاشف الأكواد
    String finderKey;                    // الخط اللي نلقطوا أكواده
    boolean finding;
    String finderStep = "";
    FinderRun.Result finderRes;
    int[] finderSlot = new int[0];       // كل كود: أي زر (-1 = مش معتمد)
    String manualCode = "";
    int manualSlot = Codes.BAL;
    final java.util.Map<String, String> tryReply = new java.util.HashMap<>();
    static final String[] SLOT = {"الرصيد", "الإنترنت", "الدقائق", "الشحن"};

    void openFinder(Lines.Line l) {
        finderKey = l.key();
        finderRes = null;
        finderSlot = new int[0];
        tryReply.clear();
        manualCode = "";
        tab = FINDER;
        detailKey = null;
        render();
        runFinder(l);
    }

    private void runFinder(Lines.Line l) {
        if (finding) return;
        finding = true;
        finderStep = "file";
        render();
        final String mm = l.mccmnc, carrier = l.carrier.isEmpty() ? l.name : l.carrier, mcc = l.mcc(), cached = Store.codesFile(this);
        new Thread(() -> {
            FinderRun.Result r = FinderRun.run(mm, carrier, mcc, cached, what -> h.post(() -> { finderStep = what; if (tab == FINDER) { quiet = true; render(); quiet = false; } }));
            h.post(() -> {
                finding = false;
                if (r.codesFile != null) Store.setCodesFile(this, r.codesFile);
                finderRes = r;
                finderSlot = new int[r.found.size()];
                java.util.Arrays.fill(finderSlot, -1);     // ولا كود يصير زر من غير موافقتك
                Store.setForeignName(this, mm, l.opName() + " · " + Finder.countryAr(mcc));
                render();
            });
        }, "finder").start();
    }

    private void finder() {
        Lines.Line l = finderKey == null ? null : Lines.find(this, finderKey);
        page.addView(header("كاشف الأكواد", l == null ? "الخط غير موجود الآن" : l.opName() + " · " + Finder.countryAr(l.mcc()) + " · رمز الشبكة " + Ui.ltr(l.mccmnc), true));
        if (l == null) return;

        // اللي صار خطوة خطوة (فوق: بيانات)
        LinearLayout st = box(false);
        st.setTag("finder.steps");
        st.setPadding(dp(16), dp(12), dp(16), dp(12));
        FinderRun.Result r = finderRes;
        stepLine(st, "تم التعرّف على الشركة والدولة", 2);
        stepLine(st, "ملف الأكواد", finding && "file".equals(finderStep) ? 1 : r == null ? 0 : r.fromFile ? 2 : 3);
        String siteTxt = r != null && r.site != null ? "موقع الشركة: " + Ui.ltr(Finder.host(r.site)) + ("wikidata".equals(r.siteFrom) ? " (عُثر عليه تلقائيًا)" : "") : "البحث عن موقع الشركة";
        stepLine(st, siteTxt, finding && "site".equals(finderStep) ? 1 : r == null ? (finding && finderStep.startsWith("page") ? 2 : 0) : r.site != null ? 2 : 3);
        String pg = finding && finderStep.startsWith("page") ? "قراءة صفحات الموقع (" + finderStep.substring(5) + " من " + FinderRun.MAX_PAGES + ")" : r != null && r.pages > 0 ? "قُرئت " + r.pages + " صفحة" : "قراءة صفحات الموقع";
        stepLine(st, pg, finding && finderStep.startsWith("page") ? 1 : r == null ? 0 : r.pages > 0 ? 2 : 3);
        page.addView(st, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        if (r != null && r.error != null) {
            TextView e = Ui.text(this, r.error + ". يمكنك كتابة الكود بنفسك في الأسفل.", 13, Ui.med, 0xFFFF9A8B);
            e.setTag("finder.error");
            page.addView(e, Ui.margins(this, -1, -2, 2, 10, 2, 0));
        }

        if (r != null && !r.found.isEmpty()) {
            section("الأكواد التي عُثر عليها · اضغط الزر لاعتماد الكود");
            for (int i = 0; i < r.found.size(); i++) page.addView(foundRow(l, r.found.get(i), i), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }

        // كود بإيدك
        LinearLayout mb = box(false);
        mb.setTag("finder.manual");
        mb.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout mr = Ui.row(this);
        EditText me = new EditText(this);
        me.setTag("finder.manual.code");
        me.setHint("اكتب الكود بنفسك  *100#");
        me.setText(manualCode);
        me.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        me.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        me.setTextDirection(View.TEXT_DIRECTION_LTR);
        me.setTextColor(Ui.TXT);
        me.setHintTextColor(Ui.MUTE);
        me.setTextSize(16);
        me.setBackground(null);
        me.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(Editable x) { manualCode = x.toString().trim(); }
        });
        mr.addView(me, Ui.lp(0, -2, 1));
        TextView ms = Ui.text(this, SLOT[manualSlot], 13, Ui.bold, Ui.GOLD);
        ms.setTag("finder.manual.slot");
        ms.setPadding(dp(12), dp(8), dp(12), dp(8));
        ms.setBackground(Ui.round(this, 0x24E2C285, 0, 0, 12));
        ms.setOnClickListener(v -> { manualSlot = (manualSlot + 1) % 4; quiet = true; render(); quiet = false; });
        mr.addView(ms);
        mb.addView(mr);
        page.addView(mb, Ui.margins(this, -1, -2, 0, 6, 0, 0));

        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));

        // تحت: الأزرار
        LinearLayout bt = Ui.row(this);
        TextView again = Ui.lineButton(this, finding ? "…" : "ابحث من جديد");
        again.setTag("finder.again");
        again.setOnClickListener(v -> { finderRes = null; runFinder(l); });
        bt.addView(again, Ui.lp(0, dp(48), 1));
        page.addView(bt, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        int n = 0;
        for (int sl : finderSlot) if (sl >= 0) n++;
        if (!manualCode.isEmpty()) n++;
        TextView go = Ui.goldButton(this, n == 0 ? "اعتمد كودًا واحدًا على الأقل" : "أضفها إلى أزرار رصيد (" + n + ")");
        go.setTag("finder.save");
        go.setTextSize(17);
        go.setAlpha(n == 0 ? 0.5f : 1f);
        go.setOnClickListener(v -> saveFinder(l));
        page.addView(go, Ui.margins(this, -1, dp(56), 0, 10, 0, 0));
        page.addView(new View(this), Ui.lp(-1, dp(32)));
    }

    /** ✓ خلص، ◌ قاعد، ✕ ما نفعش، · لسه. */
    private void stepLine(LinearLayout box, String what, int state) {
        String mark = state == 2 ? "✓ " : state == 1 ? "◌ " : state == 3 ? "✕ " : "· ";
        int col = state == 2 ? 0xFF8FC9A3 : state == 1 ? Ui.GOLD : state == 3 ? 0xFFFF9A8B : Ui.SUB;
        box.addView(Ui.text(this, mark + what, 14, state == 1 ? Ui.bold : Ui.reg, col), Ui.margins(this, -1, -2, 0, 3, 0, 3));
    }

    private View foundRow(Lines.Line l, Finder.Found f, int i) {
        LinearLayout b = box(false);
        b.setTag("finder.code." + f.code);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView cd = Ui.text(this, Ui.ltr(f.code), 17, Ui.bold, Ui.TXT);
        top.addView(cd);
        boolean money = Finder.MONEY.equals(f.kind), inq = Finder.INQ.equals(f.kind);
        TextView kd = Ui.text(this, inq ? "استعلام" : money ? "مدفوع" : "غير واضح", 11, Ui.bold, inq ? 0xFF8FC9A3 : money ? 0xFFFF9A8B : 0xFFFFC56B);
        kd.setTag("finder.kind." + f.code);
        kd.setPadding(dp(8), dp(3), dp(8), dp(3));
        kd.setBackground(Ui.round(this, 0x14FFFFFF, 0, 0, 10));
        top.addView(kd, Ui.margins(this, -2, -2, 8, 0, 8, 0));
        top.addView(new View(this), Ui.lp(0, 1, 1));
        // «جرّب» للاستعلام بس: الفلوس والمش واضح ما نطلبوهمش
        if (inq) {
            TextView t = Ui.text(this, "تجربة", 13, Ui.bold, Ui.GOLD);
            t.setTag("finder.try." + f.code);
            t.setPadding(dp(12), dp(6), dp(12), dp(6));
            t.setBackground(Ui.round(this, 0x24E2C285, 0, 0, 12));
            t.setOnClickListener(v -> tryFound(l, f));
            top.addView(t);
        }
        int guess = Finder.buttonKind(f);
        int slot = i < finderSlot.length ? finderSlot[i] : -1;
        boolean canSlot = !money || Finder.hasPinSlot(f.code);
        TextView sl = Ui.text(this, !canSlot ? "لا يصلح زرًا" : slot >= 0 ? "✓ " + SLOT[slot] : guess >= 0 ? "اعتماد · " + SLOT[guess] : "اعتماد", 12, Ui.bold, slot >= 0 ? Ui.INK : canSlot ? Ui.GOLD : Ui.SUB);
        sl.setTag("finder.slot." + f.code);
        sl.setPadding(dp(10), dp(6), dp(10), dp(6));
        sl.setBackground(slot >= 0 ? Ui.goldFill(this, 12) : Ui.round(this, 0, canSlot ? 0xFF5A4A2C : 0xFF2A2F38, 1, 12));
        if (canSlot) sl.setOnClickListener(v -> { cycleSlot(f, i, guess); quiet = true; render(); quiet = false; });
        top.addView(sl, Ui.margins(this, -2, -2, 8, 0, 0, 0));
        b.addView(top);
        if (!f.label.isEmpty()) b.addView(Ui.text(this, f.label, 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 4, 0, 0));
        String tr = tryReply.get(f.code);
        if (tr != null) {
            TextView rv = Ui.text(this, tr, 12, Ui.reg, 0xFFD8D2C6);
            rv.setTag("finder.reply." + f.code);
            b.addView(rv, Ui.margins(this, -1, -2, 0, 4, 0, 0));
        }
        return b;
    }

    /** أول ضغطة: يعتمده للزر اللي يناسبه، وبعدها يلف على الأزرار، وآخرها يلغي. الفلوس: التعبئة بس. */
    private void cycleSlot(Finder.Found f, int i, int guess) {
        if (i >= finderSlot.length) return;
        boolean money = Finder.MONEY.equals(f.kind);
        int cur = finderSlot[i];
        if (money) { finderSlot[i] = cur == Codes.RECH ? -1 : Codes.RECH; return; }
        if (cur < 0) { finderSlot[i] = guess >= 0 && guess != Codes.RECH ? guess : Codes.BAL; return; }
        int next = cur + 1;
        finderSlot[i] = next > Codes.MIN ? -1 : next;
    }

    /** «جرّب»: كود استعلام بس، ويورّيك رد الشركة كما جا. */
    private void tryFound(Lines.Line l, Finder.Found f) {
        if (!Finder.INQ.equals(f.kind)) return;
        tryReply.put(f.code, "نطلب " + Ui.ltr(f.code) + "…");
        quiet = true; render(); quiet = false;
        Ussd.run(this, l.subId, f.code, (reply, err) -> {
            tryReply.put(f.code, reply != null ? "رد الشركة: " + reply.trim() : err == null ? "لم ترد" : err);
            if (tab == FINDER) render();
        });
    }

    /** شركات من دول ثانية: أكوادها محفوظة على رمز الشركة، فشريحة جديدة من نفس الشركة ترجعلها أزرارها. */
    private void foreignCompanies() {
        java.util.Map<String, String> saved = Store.foreignList(this);
        List<Lines.Line> here = new ArrayList<>();
        for (Lines.Line l : Lines.all(this)) if (l.foreign()) here.add(l);
        java.util.Set<String> mms = new java.util.LinkedHashSet<>(saved.keySet());
        for (Lines.Line l : here) mms.add(l.mccmnc);
        if (mms.isEmpty()) return;
        section("شركات من دول أخرى");
        for (String mm : mms) {
            Lines.Line line = null;
            for (Lines.Line l : here) if (l.mccmnc.equals(mm)) { line = l; break; }
            LinearLayout b = box(false);
            b.setTag("codes.foreign." + mm);
            b.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            String nm = saved.containsKey(mm) ? saved.get(mm) : line.opName() + " · " + Finder.countryAr(line.mcc());
            r.addView(Ui.text(this, nm, 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
            final Lines.Line fl = line;
            if (fl != null) {
                TextView f = Ui.text(this, "الكاشف", 13, Ui.bold, Ui.GOLD);
                f.setTag("codes.finder." + mm);
                f.setPadding(dp(12), dp(6), dp(12), dp(6));
                f.setBackground(Ui.round(this, 0x24E2C285, 0, 0, 12));
                f.setOnClickListener(v -> openFinder(fl));
                r.addView(f);
            }
            if (saved.containsKey(mm)) {
                TextView d = Ui.text(this, "حذف", 13, Ui.bold, 0xFFFF9A8B);
                d.setTag("codes.forget." + mm);
                d.setPadding(dp(12), dp(6), dp(12), dp(6));
                d.setOnClickListener(v -> lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("حذف أكواد " + nm + "؟")
                        .setMessage("ستُحذف أزرارها، ويمكنك استعادتها من الكاشف لاحقًا.")
                        .setPositiveButton("حذف", (x, w) -> { Store.clearForeign(this, mm); render(); })
                        .setNegativeButton("إلغاء", null).show());
                r.addView(d, Ui.margins(this, -2, -2, 6, 0, 0, 0));
            }
            b.addView(r);
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < 4; k++) {
                String c = Store.p(this).getString("fcode." + mm + "." + k, "");
                if (!c.isEmpty()) { if (sb.length() > 0) sb.append(" · "); sb.append(SLOT[k]).append(" ").append(Ui.ltr(c)); }
            }
            b.addView(Ui.text(this, sb.length() == 0 ? "لا توجد أكواد محفوظة · افتح الكاشف" : sb.toString(), 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 4, 0, 0));
            page.addView(b, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }
    }

    private void saveFinder(Lines.Line l) {
        FinderRun.Result r = finderRes;
        String[] put = new String[4];
        if (r != null) for (int i = 0; i < finderSlot.length && i < r.found.size(); i++) {
            int sl = finderSlot[i];
            if (sl < 0 || put[sl] != null) continue;
            Finder.Found f = r.found.get(i);
            put[sl] = sl == Codes.RECH ? Finder.pinToV(f.code) : f.code;
        }
        if (!manualCode.isEmpty()) {
            String m = Finder.normalize(manualCode);
            if (m == null) { toast("يجب أن يبدأ الكود بـ * وينتهي بـ #"); return; }
            put[manualSlot] = manualSlot == Codes.RECH ? Finder.pinToV(m) : m;
        }
        int n = 0;
        for (int k = 0; k < 4; k++) if (put[k] != null) { Store.setForeign(this, l.mccmnc, k, put[k]); n++; }
        if (n == 0) { toast("اعتمد كودًا واحدًا على الأقل"); return; }
        Store.setForeignName(this, l.mccmnc, l.opName() + " · " + Finder.countryAr(l.mcc()));
        toast("تمت إضافة " + n + " كود لـ" + l.opName());
        tab = HOME;
        finderKey = null;
        render();
    }

    // ------------------------------------------------------------------ الخدمات والقوائم
    static final int S_NONE = 0, S_INPUT = 1, S_CONFIRM = 2, S_MENU = 3;
    String svcLine;                      // الخط اللي نطلبوا منه
    int svcGroup = 0;
    Services.Svc sess;                   // الخدمة اللي فاتحينها (null = كود مكتوب باليد ومش معروف)
    int sessMode = S_NONE;
    boolean sessBusy;
    final List<String[]> steps = new ArrayList<>();   // {الكود، رد الشركة، اسم الخيار، الخطأ}
    String pendCode, pendLabel;          // الخطوة اللي تستنى تأكيدك
    int pendForm = Services.USSD;
    final java.util.LinkedHashMap<String, String> fieldVals = new java.util.LinkedHashMap<>();
    String typed = "", pickTyped = "";
    String sessToast;
    /** للاختبار: آخر رسالة جهزناها (لمين، والنص). */
    static volatile String lastSms;

    private Lines.Line svcLineObj(List<Lines.Line> ls) {
        for (Lines.Line l : ls) if (l.key().equals(svcLine)) return l;
        return ls.isEmpty() ? null : Lines.primary(this, ls);
    }

    /** مكان رقم ما وصلش: قبل أول طلب «اضغط ↻»، وبعده «ما وصلش» (مش شرطة تتلخبط مع إشارة الناقص). */
    static String missing(Store.Snap s) {
        return s.at > 0 || !s.error.isEmpty() ? "لم يصل" : "اضغط ↻";
    }

    private void services() {
        List<Lines.Line> ls = Lines.all(this);
        Lines.Line line = svcLineObj(ls);
        if (line == null) { page.addView(header("الخدمات", "لا يوجد خط مفعّل", true)); return; }
        svcLine = line.key();
        if (sessMode == S_INPUT) { sessInput(line); return; }
        if (sessMode == S_CONFIRM) { sessConfirm(line); return; }
        if (sessMode == S_MENU) { sessMenu(line); return; }

        page.addView(header("الخدمات", line.title() + (Lines.isRoamingPick(this, line) ? " · خط التجوال" : ""), true));
        if (ls.size() > 1) {
            LinearLayout chips = Ui.row(this);
            for (Lines.Line x : ls) {
                boolean on = x == line;
                TextView c = Ui.text(this, x.name.isEmpty() ? x.opName() : x.name, 13, Ui.bold, on ? Ui.INK : 0xFFD8D2C6);
                c.setGravity(Gravity.CENTER);
                c.setTag("svc.line." + x.key());
                c.setPadding(dp(8), dp(9), dp(8), dp(9));
                c.setBackground(on ? Ui.goldFill(this, 13) : Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 13));
                c.setOnClickListener(v -> { svcLine = x.key(); render(); });
                chips.addView(c, Ui.margins(this, 0, -2, 0, 0, 6, 0));
                ((LinearLayout.LayoutParams) c.getLayoutParams()).weight = 1;
            }
            page.addView(chips, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        }
        if (line.op < 0) {
            TextView t = Ui.text(this, "خدمات " + line.opName() + " غير موجودة في قائمتنا. اكتب الكود في الأسفل، أو افتح «كاشف الأكواد».", 13, Ui.reg, Ui.SUB);
            page.addView(t, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        } else {
            // المجموعات في صفين (3 و3) باش يبانوا كلهم
            for (int rowStart = 0; rowStart < Services.GROUPS.length; rowStart += 3) {
                LinearLayout gs = Ui.row(this);
                for (int g = rowStart; g < Math.min(rowStart + 3, Services.GROUPS.length); g++) {
                    final int gi = g;
                    boolean on = g == svcGroup;
                    TextView c = Ui.text(this, Services.GROUPS[g], 12, Ui.bold, on ? Ui.INK : 0xFFD8D2C6);
                    c.setGravity(Gravity.CENTER);
                    c.setTag("svc.group." + g);
                    c.setPadding(dp(4), dp(8), dp(4), dp(8));
                    c.setBackground(on ? Ui.goldFill(this, 16) : Ui.round(this, 0xFF141820, 0xFF2A2F38, 1, 16));
                    c.setOnClickListener(v -> { svcGroup = gi; render(); });
                    gs.addView(c, Ui.lp(0, -2, 1));
                    if (g < rowStart + 2) gs.addView(new View(this), Ui.lp(dp(6), 1));
                }
                page.addView(gs, Ui.margins(this, -1, -2, 0, rowStart == 0 ? 10 : 6, 0, 0));
            }
            page.addView(new View(this), Ui.lp(-1, dp(6)));
            for (Services.Svc sv : Services.of(line.op, svcGroup)) page.addView(svcRow(line, sv), Ui.margins(this, -1, -2, 0, 6, 0, 0));
            TextView note = Ui.text(this, "لا يُرسل أي كود مدفوع إلا بعد شاشة التأكيد", 11, Ui.reg, Ui.SUB);
            note.setGravity(Gravity.CENTER);
            page.addView(note, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        }
        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));
        page.addView(codeBar("svc.typed", "اكتب أي كود…", typed, x -> typed = x, "طلب", v -> startTyped(line)), Ui.margins(this, -1, -2, 0, 12, 0, 0));
        page.addView(new View(this), Ui.lp(-1, dp(28)));
    }

    private View svcRow(Lines.Line line, Services.Svc sv) {
        LinearLayout r = Ui.row(this);
        r.setTag("svc." + sv.name);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(11), dp(14), dp(11));
        r.setBackground(Ui.card(this, 15, false));
        LinearLayout col = Ui.col(this);
        col.addView(Ui.text(this, sv.name, 15, Ui.bold, Ui.TXT));
        if (!sv.note.isEmpty()) col.addView(Ui.text(this, sv.note, 11, Ui.reg, Ui.SUB));
        r.addView(col, Ui.lp(0, -2, 1));
        String shown = sv.form == Services.SMS ? (sv.smsBody.isEmpty() ? "" : "«" + sv.smsBody + "» ") + "إلى " + sv.smsTo : sv.form == Services.CALL ? "اتصال " + sv.code : sv.code.replace("NUMBER", "الرقم").replace("AMOUNT_DH", "القيمة").replace("PRICE", "السعر").replace("PIN", "البطاقة");
        r.addView(Ui.text(this, Ui.ltr(shown), 11, Ui.bold, 0xFFC79A3E), Ui.margins(this, -2, -2, 8, 0, 8, 0));
        int kc = sv.unsure ? 0xFFFFB454 : sv.kind == Services.MONEY ? 0xFFFF9A8B : sv.kind == Services.ACT ? 0xFFE8C26A : 0xFF8FC9A3;
        TextView k = Ui.text(this, sv.badge(), 11, Ui.bold, kc);
        k.setPadding(dp(8), dp(3), dp(8), dp(3));
        k.setBackground(Ui.round(this, (kc & 0x00FFFFFF) | 0x1F000000, 0, 0, 10));
        r.addView(k);
        r.setOnClickListener(v -> startSvc(line, sv));
        return r;
    }

    interface Str { void set(String s); }

    /** خانة كود ولا رقم، وجنبها زر ذهبي. */
    private View codeBar(String tag, String hint, String value, Str onText, String btn, View.OnClickListener go) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(6), dp(8), dp(6));
        r.setBackground(Ui.round(this, 0xFF0F1217, 0xFF5A4A2C, 1, 16));
        EditText e = new EditText(this);
        e.setTag(tag);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setTextColor(Ui.TXT);
        e.setHintTextColor(Ui.MUTE);
        e.setHint(hint);
        e.setTextSize(16);
        e.setBackground(null);
        e.setText(value);
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(Editable x) { onText.set(x.toString().trim()); }
        });
        r.addView(e, Ui.lp(0, -2, 1));
        TextView g = Ui.text(this, btn, 15, Ui.bold, Ui.INK);
        g.setGravity(Gravity.CENTER);
        g.setTag(tag + ".go");
        g.setBackground(Ui.goldFill(this, 12));
        g.setOnClickListener(go);
        r.addView(g, Ui.lp(dp(86), dp(40)));
        return r;
    }

    private void startSvc(Lines.Line line, Services.Svc sv) {
        sess = sv;
        steps.clear();
        fieldVals.clear();
        pickTyped = "";
        if (sv.form == Services.CHARGE) { tab = CHARGE; chargeKey = line.key(); render(); return; }
        if (sv.form == Services.CALL || sv.form == Services.SMS) {
            pendCode = sv.form == Services.CALL ? sv.code : sv.smsBody; pendLabel = null; pendForm = sv.form;
            sessMode = S_CONFIRM; render(); return;
        }
        if (!sv.fields().isEmpty()) { sessMode = S_INPUT; render(); return; }
        go(line, sv.code, null, true);
    }

    private void startTyped(Lines.Line line) {
        String c = Parser.digits(typed).replace(" ", "");
        if (!Services.validTyped(c)) { toast("يجب أن يبدأ الكود بـ * أو # وينتهي بـ #"); return; }
        sess = Services.byCode(line.op, c);
        steps.clear();
        pickTyped = "";
        go(line, c, null, true);
    }

    /** نبعتوا الكود، ولا نوقفوا عند شاشة التأكيد لو فيه فلوس ولا مش معروف. */
    private void go(Lines.Line line, String code, String label, boolean first) {
        String reply = steps.isEmpty() ? null : steps.get(steps.size() - 1)[1];
        if (Services.needsConfirm(sess, first, label, reply)) {
            pendCode = code; pendLabel = label; pendForm = Services.USSD;
            sessMode = S_CONFIRM;
            render();
            return;
        }
        send(line, code, label);
    }

    private void send(Lines.Line line, String code, String label) {
        if (sessBusy) return;
        sessBusy = true;
        sessMode = S_MENU;
        steps.add(new String[]{code, null, label, null});
        render();
        Ussd.Cb done = (reply, err) -> {
            sessBusy = false;
            String[] st = steps.isEmpty() ? null : steps.get(steps.size() - 1);
            if (st != null && code.equals(st[0])) { st[1] = reply == null ? null : reply.trim(); st[3] = reply == null ? (err == null ? "لم يصل رد" : err) : null; }
            pickTyped = "";
            if (tab == SERVICES) render();
        };
        List<String> picks = picksOf(code);
        String root = steps.isEmpty() ? code : steps.get(0)[0];
        if (picks != null && !picks.isEmpty() && Ussd.dialing(this)) {
            // من الهاتف: نطلبوا الكود الأول ونكتبوا اختياراتك في نافذة الشركة واحد واحد،
            // وكل خيار يتأكد إنه نفس الاسم اللي اخترته (لو القائمة تغيرت ما نكتبوش شي)
            List<String> named = new ArrayList<>();
            for (int k = 0; k < picks.size(); k++) {
                String lab = k + 1 < steps.size() ? steps.get(k + 1)[2] : null;
                named.add(lab == null || lab.startsWith("الخيار ") ? picks.get(k) : picks.get(k) + "|" + lab);
            }
            Ussd.runPath(this, line.subId, root, named, done);
            return;
        }
        Ussd.run(this, line.subId, code, done);
    }

    /** خيارات القائمة اللي في الكود المتسلسل: *121#، *121*1*2# ← [1، 2]. null لو مش من نفس الكود الأول. */
    private List<String> picksOf(String code) {
        if (steps.size() < 2) return null;
        String root = steps.get(0)[0];
        if (root == null || !root.endsWith("#") || !code.endsWith("#")) return null;
        String head = root.substring(0, root.length() - 1);
        if (!code.startsWith(head + "*")) return null;
        List<String> out = new ArrayList<>();
        for (String p : code.substring(head.length(), code.length() - 1).split("\\*")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    /** الخانات (الرقم، القيمة…) قبل ما نبنيو الكود. */
    private void sessInput(Lines.Line line) {
        page.addView(header(sess.name, line.title(), true));
        for (String f : sess.fields()) {
            section(Services.fieldLabel(f));
            EditText e = new EditText(this);
            e.setTag("sess.field." + f);
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_PHONE);
            e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            e.setTextDirection(View.TEXT_DIRECTION_LTR);
            e.setGravity(Gravity.CENTER);
            e.setTextSize(19);
            e.setTypeface(Ui.bold);
            e.setTextColor(Ui.TXT);
            e.setHintTextColor(Ui.MUTE);
            e.setHint("NUMBER".equals(f) ? "09x xxxxxxx" : "AMOUNT_DH".equals(f) ? "من 1 إلى 50" : "");
            e.setBackground(Ui.round(this, 0xFF12151B, 0xFF5A4A2C, 1, 16));
            e.setPadding(dp(12), dp(12), dp(12), dp(12));
            String v = fieldVals.get(f);
            e.setText(v == null ? "" : v);
            e.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
                public void onTextChanged(CharSequence x, int a, int b, int c) { }
                public void afterTextChanged(Editable x) { fieldVals.put(f, x.toString().trim()); }
            });
            page.addView(e);
        }
        if (!sess.note.isEmpty()) page.addView(Ui.text(this, sess.note, 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 2, 10, 2, 0));
        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));
        TextView next = Ui.goldButton(this, "التالي");
        next.setTag("sess.next");
        next.setTextSize(17);
        next.setOnClickListener(v -> {
            for (String f : sess.fields()) {
                String why = Services.check(f, fieldVals.get(f));
                if (why != null) { toast(why); return; }
            }
            go(line, Services.fill(sess.code, fieldVals), null, true);
        });
        page.addView(next, Ui.margins(this, -1, dp(56), 0, 12, 0, 0));
        page.addView(new View(this), Ui.lp(-1, dp(28)));
    }

    /** «متأكد؟»: اللي بيتبعت بالضبط، الخط، السعر، ورصيدك. ما ينبعتش شي من غير الضغطة هذي. */
    private void sessConfirm(Lines.Line line) {
        String svcName = sess != null ? sess.name : "كود مكتوب يدويًا";
        page.addView(header("هل أنت متأكد؟", svcName, true));
        String reply = steps.isEmpty() ? null : steps.get(steps.size() - 1)[1];
        if (reply != null) {
            LinearLayout rb = box(false);
            rb.addView(Ui.text(this, "رد الشركة كما ورد:", 12, Ui.med, Ui.SUB));
            TextView rt = Ui.text(this, reply, 14, Ui.reg, Ui.TXT);
            rt.setTag("sess.confirm.reply");
            rb.addView(rt, Ui.margins(this, -1, -2, 0, 4, 0, 0));
            page.addView(rb, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        }
        LinearLayout b = box(false);
        b.setTag("sess.confirm.box");
        b.setBackground(Ui.round(this, 0xFF1A1410, 0xFFFF6B7D, 1.2f, 20));
        boolean money = sess == null || sess.money() || pendLabel != null && Menu.blocked(pendLabel) || Services.moneyCue(reply);
        TextView w = Ui.text(this, sess == null ? "هذا الكود غير موجود في قائمتنا، وقد يكون مدفوعًا" : sess.unsure ? "لم نجد هذا الكود في موقع ليبيانا، ولن يُرسل إلا بتأكيدك" : money ? "هذه الخدمة مدفوعة أو تغيّر إعدادات خطك، ولن تُرسل إلا بتأكيدك" : "تأكيد قبل الإرسال", 13, Ui.bold, 0xFFFF6B7D);
        w.setTag("sess.confirm.warn");
        b.addView(w);
        String what;
        if (pendForm == Services.CALL) what = "اتصال بـ" + Ui.ltr(pendCode) + " من الشريحة نفسها";
        else if (pendForm == Services.SMS) what = (pendCode == null || pendCode.isEmpty()
                ? "رسالة لـ" + Ui.ltr(sess.smsTo) + "، تُفتح فارغة لتكتب النص وترسلها"
                : "رسالة «" + pendCode + "» لـ" + Ui.ltr(sess.smsTo) + "، تُفتح جاهزة لترسلها");
        else what = Ui.ltr(pendCode) + (pendLabel != null ? " · " + pendLabel : "");
        String price = Services.priceIn(reply);
        if (price == null && sess != null) price = Services.priceIn(sess.note);
        Store.Snap s = Store.snap(this, line.key());
        String[][] rows = {{"الخط", line.title()}, {"ما سيُرسل", what}, {"السعر كما قالت الشركة", price == null ? "لم تذكره" : price},
                {"آخر رصيد معروف", s.r.balance == null ? "—" : Alerts.money(s.r.balance) + (line.foreign() ? "" : " د.ل")}};
        for (String[] r : rows) {
            LinearLayout rr = Ui.row(this);
            rr.addView(Ui.text(this, r[0], 12, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
            TextView v = Ui.text(this, r[1], 13, Ui.bold, Ui.TXT);
            if ("ما سيُرسل".equals(r[0])) v.setTag("sess.confirm.code");
            rr.addView(v);
            b.addView(rr, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        }
        page.addView(b, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));
        TextView no = Ui.lineButton(this, "إلغاء");
        no.setTag("sess.cancel");
        no.setOnClickListener(v -> { sessMode = steps.isEmpty() ? S_NONE : S_MENU; if (steps.isEmpty()) sess = null; render(); });
        page.addView(no, Ui.margins(this, -1, dp(50), 0, 12, 0, 0));
        TextView yes = Ui.goldButton(this, pendForm == Services.CALL ? "تأكيد واتصال" : pendForm == Services.SMS ? "تجهيز الرسالة" : "تأكيد وإرسال");
        yes.setTag("sess.confirm");
        yes.setTextSize(17);
        yes.setOnClickListener(v -> confirmed(line));
        page.addView(yes, Ui.margins(this, -1, dp(58), 0, 10, 0, 0));
        page.addView(new View(this), Ui.lp(-1, dp(28)));
    }

    private void confirmed(Lines.Line line) {
        if (pendForm == Services.CALL) {
            String err = Caller.call(this, line.subId, pendCode);
            toast(err == null ? "جارٍ الاتصال بـ" + pendCode : err);
            sessMode = S_NONE; sess = null; steps.clear();
            render();
            return;
        }
        if (pendForm == Services.SMS) {
            lastSms = sess.smsTo + "|" + pendCode;
            try {
                Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + sess.smsTo)).putExtra("sms_body", pendCode);
                if (!Ussd.isFake()) startActivity(i);
            } catch (ActivityNotFoundException e) { toast("لا يوجد تطبيق رسائل"); }
            sessMode = S_NONE; sess = null; steps.clear();
            render();
            return;
        }
        send(line, pendCode, pendLabel);
    }

    /** رد الشركة كما جا، وخياراته أزرار، وخانة لرقم الخيار. */
    private void sessMenu(Lines.Line line) {
        String[] last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        page.addView(header(sess != null ? sess.name : "كود مكتوب يدويًا", line.title(), true));
        StringBuilder path = new StringBuilder();
        for (String[] st : steps) { if (path.length() > 0) path.append("  ›  "); path.append(st[2] == null ? st[0] : st[2]); }
        TextView pt = Ui.text(this, "الخطوة " + steps.size() + " · " + path, 12, Ui.reg, Ui.SUB);
        pt.setTag("sess.path");
        page.addView(pt, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        if (last == null) return;
        if (sessBusy) {
            LinearLayout b = box(false);
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.ProgressBar spin = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
            spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
            r.addView(spin, Ui.lp(dp(24), dp(24)));
            TextView t = Ui.text(this, "نطلب " + Ui.ltr(last[0]) + "…", 15, Ui.bold, Ui.GOLD);
            t.setTag("sess.busy");
            r.addView(t, Ui.margins(this, -2, -2, 10, 0, 0, 0));
            b.addView(r);
            page.addView(b, Ui.margins(this, -1, -2, 0, 12, 0, 0));
            return;
        }
        if (last[3] != null) {
            LinearLayout b = box(false);
            TextView e = Ui.text(this, last[3], 14, Ui.bold, 0xFFFF9A8B);
            e.setTag("sess.error");
            b.addView(e);
            b.addView(Ui.text(this, "إذا لم تقبل الشركة الكود المتسلسل، فيمكنك المتابعة في نافذة الشركة والاختيار بنفسك.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
            page.addView(b, Ui.margins(this, -1, -2, 0, 12, 0, 0));
            View sp = new View(this);
            page.addView(sp, Ui.lp(-1, 0, 1));
            TextView again = Ui.lineButton(this, "إعادة الخطوة نفسها");
            again.setTag("sess.retry");
            again.setOnClickListener(v -> { steps.remove(steps.size() - 1); send(line, last[0], last[2]); });
            page.addView(again, Ui.margins(this, -1, dp(50), 0, 10, 0, 0));
            TextView dial = Ui.goldButton(this, "المتابعة في نافذة الشركة");
            dial.setTag("sess.dial");
            dial.setOnClickListener(v -> {
                String first = steps.get(0)[0];
                pendCode = first; pendLabel = null; pendForm = Services.CALL;
                sessMode = S_CONFIRM;
                render();
            });
            page.addView(dial, Ui.margins(this, -1, dp(56), 0, 10, 0, 0));
            page.addView(new View(this), Ui.lp(-1, dp(28)));
            return;
        }
        String reply = last[1] == null ? "" : last[1];
        LinearLayout rb = box(false);
        rb.addView(Ui.text(this, "رد الشركة كما ورد:", 12, Ui.med, Ui.SUB));
        TextView rt = Ui.text(this, reply.isEmpty() ? "وصل الطلب، وسيصل الرد برسالة" : reply, 15, Ui.reg, Ui.TXT);
        rt.setTag("sess.reply");
        rb.addView(rt, Ui.margins(this, -1, -2, 0, 4, 0, 0));
        page.addView(rb, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        List<Menu.Opt> opts = Menu.options(reply);
        for (Menu.Opt o : opts) {
            LinearLayout r = Ui.row(this);
            r.setTag("sess.opt." + o.n);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(12), dp(10), dp(12), dp(10));
            r.setBackground(Ui.card(this, 15, false));
            TextView n = Ui.text(this, String.valueOf(o.n), 15, Ui.bold, Ui.INK);
            n.setGravity(Gravity.CENTER);
            n.setBackground(Ui.goldFill(this, 10));
            r.addView(n, Ui.lp(dp(30), dp(30)));
            r.addView(Ui.text(this, o.label, 15, Ui.bold, Ui.TXT), Ui.margins(this, 0, -2, 10, 0, 0, 0));
            ((LinearLayout.LayoutParams) r.getChildAt(1).getLayoutParams()).weight = 1;
            if (Menu.blocked(o.label)) {
                TextView m = Ui.text(this, "مدفوع", 11, Ui.bold, 0xFFFF9A8B);
                m.setPadding(dp(8), dp(3), dp(8), dp(3));
                m.setBackground(Ui.round(this, 0x1FFF9A8B, 0, 0, 10));
                r.addView(m);
            }
            r.setOnClickListener(v -> go(line, Menu.chain(last[0], o.n), o.label, false));
            page.addView(r, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        }
        View sp = new View(this);
        sp.setTag("spacer");
        page.addView(sp, Ui.lp(-1, 0, 1));
        if (!opts.isEmpty() || Services.moneyCue(reply)) {
            page.addView(codeBar("sess.pick", "أو اكتب رقم الخيار…", pickTyped, x -> pickTyped = x, "إرسال", v -> {
                String d = Parser.digits(pickTyped).replaceAll("\\D", "");
                if (d.isEmpty() || d.length() > 3) { toast("اكتب رقم الخيار"); return; }
                String lab = null;
                for (Menu.Opt o : opts) if (String.valueOf(o.n).equals(d)) lab = o.label;
                go(line, Menu.chain(last[0], Integer.parseInt(d)), lab == null ? "الخيار " + d : lab, false);
            }), Ui.margins(this, -1, -2, 0, 10, 0, 0));
        } else {
            TextView done = Ui.goldButton(this, "العودة إلى الخدمات");
            done.setTag("sess.done");
            done.setOnClickListener(v -> { sessMode = S_NONE; sess = null; steps.clear(); render(); });
            page.addView(done, Ui.margins(this, -1, dp(56), 0, 10, 0, 0));
        }
        page.addView(new View(this), Ui.lp(-1, dp(28)));
    }

    private void openJisr() {
        Intent i = getPackageManager().getLaunchIntentForPackage("ly.emad.cards");
        if (i == null) { toast("«جسر» غير مثبّت على الهاتف"); return; }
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
            toast("الكاميرا غير متاحة، اكتب الرقم");
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || photo == null) return;
        toast("جارٍ قراءة الرقم…");
        Scan.fromUri(this, photo, (c, all) -> {
            if (c == null) { toast("لم أتمكّن من قراءة الرقم، صوّر من قرب وفي إضاءة جيدة"); return; }
            card = c;
            render();
        });
    }

    // ------------------------------------------------------------------ التنبيهات
    private void alerts() {
        page.addView(header("التنبيهات", "تنبيه قبل نفاد الرصيد أو انتهاء الباقة", true));
        Alerts.Limits l = Store.limits(this);
        section("نبّهني عندما");
        page.addView(rule("الرصيد أقل من", "لكل الخطوط", l.balance > 0 ? Alerts.money(l.balance).replaceAll("\\.?0+$", "") + " د.ل" : "متوقف", "lim.bal",
                v -> { l.balance = v; }, l.balance, "الرصيد بالدينار"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("الإنترنت أقل من", "خطوط الهاتف", l.dataMb > 0 ? Alerts.size(l.dataMb) : "متوقف", "lim.data",
                v -> { l.dataMb = v * 1024; }, l.dataMb / 1024, "بالجيجابايت"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("تنتهي الباقة بعد", "لكل الخطوط", l.days > 0 ? l.days + " يوم" : "متوقف", "lim.days",
                v -> { l.days = (int) Math.round(v); }, l.days, "بالأيام"), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        page.addView(rule("الدقائق أقل من", "لكل الخطوط", l.minutes > 0 ? l.minutes + " دقيقة" : "متوقف", "lim.min",
                v -> { l.minutes = Math.round(v); }, l.minutes, "بالدقائق"), Ui.margins(this, -1, -2, 0, 0, 0, 8));

        section("التحديث");
        TextView man = Ui.text(this, "لا يطلب حارس أي كود تلقائيًا: يُحدَّث الرصيد والإنترنت عند ضغط ↻ فقط، ثم تعمل التنبيهات بعدها.", 13, Ui.reg, Ui.SUB);
        man.setTag("refresh.manual");
        page.addView(man, Ui.margins(this, -1, -2, 2, 0, 2, 4));

        section("رسائل الشركة");
        boolean smsOn = Store.readSms(this) && has(Manifest.permission.RECEIVE_SMS);
        LinearLayout sm = box(false);
        LinearLayout sr = Ui.row(this);
        sr.addView(Ui.text(this, "قراءة رسائل ليبيانا والمدار", 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        TextView tg = Ui.pill(this, smsOn ? "مفعّل" : "متوقف", smsOn ? 0xFF8FC9A3 : Ui.SUB, 13);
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
        sm.addView(Ui.text(this, "بعد أي شحن أو خصم أو رسالة نفاد باقة، يُحدَّث الرقم تلقائيًا دون طلب أي كود.", 13, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
        page.addView(sm);

        if (!has(Manifest.permission.POST_NOTIFICATIONS)) {
            TextView n = Ui.goldButton(this, "اسمح بالإشعارات");
            n.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMS));
            page.addView(n, Ui.margins(this, -1, -2, 0, 14, 0, 0));
        }
    }

    private void smsHelp() {
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("إذن الرسائل")
                .setMessage("إذا أظهر أندرويد «إعداد مقيّد»: افتح معلومات التطبيق ← ⋮ في الأعلى ← «السماح بالإعدادات المقيدة»، ثم ارجع واسمح بالرسائل.")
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
            e.setHint("0 = متوقف");
            lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(label + " (" + unit + ")").setView(e)
                    .setPositiveButton("حفظ", (d, w) -> {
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
        page.addView(header("الأكواد", "من موقعي ليبيانا والمدار الرسميين · يمكنك تعديلها", true));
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
        foreignCompanies();
        if (chkOp == codesOp && !chk.isEmpty()) checkBox();

        for (int k = 0; k < 4; k++) {
            final int kind = k;
            LinearLayout b = box(false);
            b.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout r = Ui.row(this);
            r.addView(Ui.text(this, Codes.KIND_NAME[k], 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
            String src = Store.custom(this, codesOp, k) ? "معدّل منك" : Codes.SOURCE[codesOp][k].isEmpty() ? "أدخل الكود الذي تستخدمه" : Codes.SOURCE[codesOp][k];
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
            if (k == Codes.RECH) b.addView(Ui.text(this, "V مكان الرقم السري. الكود الخالي من * و# يُطلب كمكالمة (مثل 120V في ليبيانا). تكون التجربة ببطاقة حقيقية من شاشة الشحن.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 0, 6, 0, 0));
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
            TextView res = Ui.text(this, testText, 13, Ui.bold, testText.startsWith("فهم التطبيق") ? 0xFF8FC9A3 : 0xFFFF9A8B);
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
            if (!row[2].isEmpty()) r.addView(Ui.text(this, "مدفوع", 11, Ui.bold, 0xFFFFB347), Ui.margins(this, -2, -2, 0, 0, 8, 0));
            TextView cd = Ui.text(this, Ui.ltr(row[0]), 14, Ui.bold, Ui.GOLD);
            r.addView(cd);
            r.setOnClickListener(v -> {
                android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("code", row[0]));
                toast("نُسخ " + row[0]);
            });
            all.addView(r);
        }
        page.addView(all);
        page.addView(Ui.text(this, "يُطلب تأكيدك قبل أي كود مدفوع، ولا يُطلب أبدًا أثناء التحديث.", 12, Ui.reg, Ui.SUB), Ui.margins(this, -1, -2, 2, 6, 0, 8));

        TextView ck = Ui.lineButton(this, checking ? "جارٍ الفحص…" : "فحص أكواد الاستعلام على خطك");
        ck.setTag("codes.check");
        ck.setTextColor(Ui.GOLD);
        ck.setOnClickListener(v -> { if (!checking) checkCodes(); });
        page.addView(ck, Ui.margins(this, -1, -2, 0, 8, 0, 0));

        LinearLayout bt = Ui.row(this);
        TextView save = Ui.goldButton(this, "اعتماد");
        save.setTag("codes.save");
        save.setOnClickListener(v -> saveCodes());
        TextView reset = Ui.lineButton(this, "استعادة الأصلية");
        reset.setTag("codes.reset");
        reset.setTextColor(0xFFD8D2C6);
        reset.setOnClickListener(v -> { Store.resetCodes(this, codesOp); java.util.Arrays.fill(draft, null); toast("استُعيدت أكواد " + Codes.OP_NAME[codesOp] + " الأصلية"); render(); });
        bt.addView(save, Ui.lp(0, -2, 1));
        bt.addView(new View(this), Ui.lp(dp(10), 1));
        bt.addView(reset, Ui.lp(0, -2, 1));
        page.addView(bt, Ui.margins(this, -1, -2, 0, 8, 0, 0));
    }

    /** أكواد الاستعلام بس (ما فيهاش فلوس) اللي نفحصوهم: أكواد حارس والبدائل، وأكواد الاستعلام من موقع الشركة. */
    static List<String[]> checkList(android.content.Context c, int op) {
        List<String[]> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int k = Codes.BAL; k <= Codes.MIN; k++) {
            String code = Store.code(c, op, k);
            if (!code.isEmpty() && seen.add(code)) out.add(new String[]{code, Codes.KIND_NAME[k], "", ""});
            String fb = Codes.menuFallback(op, k);
            if (!fb.isEmpty() && seen.add(fb)) out.add(new String[]{fb, Codes.KIND_NAME[k] + " (القائمة)", "", ""});
        }
        for (String[] row : Codes.ALL[op]) {
            if (!row[2].isEmpty() || row[1].contains("رسالة") || !row[0].matches("\\*[0-9*]*#")) continue;
            if (seen.add(row[0])) out.add(new String[]{row[0], row[1], "", ""});
        }
        return out;
    }

    /** الحالة من رد الشركة: ✓ فيه رقم، ☰ قائمة، ✕ رفض ولا خطأ، ⌛ ما ردتش. */
    static String[] verdict(String reply, String err) {
        if (reply == null) {
            if (err != null && err.startsWith(Ussd.NO_REPLY)) return new String[]{"⌛", "لم ترد"};
            return new String[]{"✕", err == null ? "مرفوض" : err};
        }
        if (Services.noNet(reply)) return new String[]{"✓", Refresh.NO_NET};
        Parser.Reading r = Parser.parse(reply);
        if (!r.empty()) {
            List<String> got = new ArrayList<>();
            if (r.balance != null) got.add("الرصيد " + Alerts.money(r.balance));
            if (r.dataMb != null) got.add("الإنترنت " + Alerts.size(r.dataMb));
            if (r.minutes != null) got.add(r.minutes + " دقيقة");
            if (r.expiry != null) got.add("الصلاحية");
            return new String[]{"✓", got.isEmpty() ? "رد يحتوي أرقامًا" : String.join("، ", got)};
        }
        if (r.menu) return new String[]{"☰", "قائمة: " + Menu.labels(Menu.options(reply))};
        if (r.error) return new String[]{"✕", "ردت بخطأ"};
        String t = reply.trim().replace('\n', ' ');
        return new String[]{"✓", t.length() > 60 ? t.substring(0, 60) + "…" : t};
    }

    private Lines.Line lineOf(int op) {
        List<Lines.Line> ls = Lines.all(this);
        Lines.Line p = Lines.primary(this, ls);
        if (p != null && p.op == op) return p;
        for (Lines.Line l : ls) if (l.op == op) return l;
        return null;
    }

    void checkCodes() {
        if (!Ussd.allowed(this)) { askAll(); return; }
        Lines.Line line = lineOf(codesOp);
        if (line == null) { toast("لا يوجد خط " + Codes.OP_NAME[codesOp] + " مفعّل للفحص"); return; }
        chk.clear();
        chk.addAll(checkList(this, codesOp));
        chkOp = codesOp;
        checking = true;
        render();
        checkNext(line, 0);
    }

    private void checkNext(Lines.Line line, int i) {
        if (i >= chk.size()) { checking = false; if (tab == CODES) render(); return; }
        String[] row = chk.get(i);
        row[2] = "…";
        if (tab == CODES) render();
        Ussd.run(this, line.subId, row[0], (reply, err) -> {
            String[] v = verdict(reply, err);
            row[2] = v[0]; row[3] = v[1];
            if (Ussd.stopsLine(err)) {
                // ما فيش شبكة ولا طيران: الباقي بيفشل زيه
                for (int j = i + 1; j < chk.size(); j++) { chk.get(j)[2] = "✕"; chk.get(j)[3] = err; }
                checking = false;
                if (tab == CODES) render();
                return;
            }
            checkNext(line, i + 1);
        });
    }

    private void checkBox() {
        LinearLayout b = box(false);
        b.setTag("codes.checkbox");
        b.setBackground(Ui.round(this, 0xFF12161C, 0xFF3A3223, 1, 16));
        int ok = 0, done = 0;
        for (String[] r : chk) { if (!r[2].isEmpty() && !"…".equals(r[2])) done++; if ("✓".equals(r[2]) || "☰".equals(r[2])) ok++; }
        b.addView(Ui.text(this, checking ? "جارٍ فحص " + Math.min(done + 1, chk.size()) + " من " + chk.size() : "نجح " + ok + " من " + chk.size(), 14, Ui.bold, Ui.GOLD));
        for (String[] r : chk) {
            LinearLayout row = Ui.row(this);
            row.setTag("codes.check." + r[0]);
            row.setPadding(0, dp(6), 0, dp(6));
            int col = "✓".equals(r[2]) ? 0xFF8FC9A3 : "☰".equals(r[2]) ? 0xFFE8C26A : "✕".equals(r[2]) || "⌛".equals(r[2]) ? 0xFFFF9A8B : Ui.MUTE;
            TextView st = Ui.text(this, r[2].isEmpty() ? "·" : r[2], 15, Ui.bold, col);
            st.setTag("codes.check.st." + r[0]);
            row.addView(st, Ui.margins(this, dp(22), -2, 0, 0, 6, 0));
            LinearLayout cl = Ui.col(this);
            cl.addView(Ui.text(this, r[1], 13, Ui.med, Ui.TXT));
            if (!r[3].isEmpty()) cl.addView(Ui.text(this, r[3], 11, Ui.reg, Ui.SUB));
            row.addView(cl, Ui.lp(0, -2, 1));
            row.addView(Ui.text(this, Ui.ltr(r[0]), 13, Ui.bold, 0xFFC79A3E));
            b.addView(row);
        }
        if (!checking) {
            TextView use = Ui.goldButton(this, "اعتماد الأكواد الناجحة");
            use.setTag("codes.check.use");
            use.setOnClickListener(v -> useWorking());
            b.addView(use, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        }
        page.addView(b, Ui.margins(this, -1, -2, 0, 4, 0, 8));
    }

    /** لكل نوع (الرصيد، النت، الدقايق): لو كوده ما خدمش ولقينا كود ثاني جاب رقمه، نعتمدوه. */
    void useWorking() {
        int changed = 0;
        for (int k = Codes.BAL; k <= Codes.MIN; k++) {
            String cur = Store.code(this, chkOp, k);
            String[] curRow = null;
            for (String[] r : chk) if (r[0].equals(cur)) curRow = r;
            if (curRow != null && ("✓".equals(curRow[2]) || "☰".equals(curRow[2]))) continue;
            for (String[] r : chk) {
                if (!"✓".equals(r[2])) continue;
                boolean fits = k == Codes.BAL ? r[3].contains("الرصيد") : k == Codes.DATA ? r[3].contains("الإنترنت") : r[3].contains("دقيقة");
                if (fits) { Store.setCode(this, chkOp, k, r[0]); changed++; break; }
            }
        }
        toast(changed == 0 ? "أكواد حارس تعمل، ولم يتغيّر شيء" : "تم اعتماد " + changed + " من الأكواد الناجحة على خطك");
        java.util.Arrays.fill(draft, null);
        render();
    }

    private String currentCode(int k) {
        return Codes.clean(draft[k] != null ? draft[k] : Store.code(this, codesOp, k));
    }

    private void saveCodes() {
        for (int k = 0; k < 4; k++) {
            String c = currentCode(k);
            if (!Codes.valid(c, k)) { toast("كود «" + Codes.KIND_NAME[k] + "» غير صحيح: يجب أن يبدأ بـ * وينتهي بـ #" + (k == Codes.RECH ? " (أو رقم مكالمة مثل 120V) وأن يحتوي V مرة واحدة" : "")); return; }
        }
        for (int k = 0; k < 4; k++) Store.setCode(this, codesOp, k, currentCode(k));
        java.util.Arrays.fill(draft, null);
        toast("حُفظت أكواد " + Codes.OP_NAME[codesOp]);
        render();
    }

    void testCode(int k) {
        String code = currentCode(k);
        if (code.isEmpty() || !Codes.valid(code, k)) { toast("اكتب كودًا صحيحًا قبل التجربة"); return; }
        if (!Ussd.allowed(this)) { askAll(); return; }
        Lines.Line line = null;
        List<Lines.Line> ls = Lines.all(this);
        Lines.Line p = Lines.primary(this, ls);
        if (p != null && p.op == codesOp) line = p;
        else for (Lines.Line l : ls) if (l.op == codesOp) { line = l; break; }
        if (line == null) { toast("لا يوجد خط " + Codes.OP_NAME[codesOp] + " مفعّل للتجربة"); return; }
        testing = k;
        testText = "نطلب " + Ui.ltr(code) + " من " + line.title() + "…";
        testRaw = null;
        render();
        final Lines.Line tl = line;
        Store.Snap scratch = new Store.Snap();
        if (!refreshing) Ussd.stopAsked = false;     // «إيقاف» متاع تحديث قبل ما يوقفش التجربة هذي
        Refresh.ask(this, tl, scratch, k, code, 0, ok -> {
            testing = -1;
            if (scratch.raw.isEmpty() && !scratch.error.isEmpty()) { testRaw = null; testText = scratch.error; render(); return; }
            testRaw = scratch.raw.isEmpty() ? null : scratch.raw;
            String path = scratch.rawCode.equals(code) ? "" : "\nعبر القائمة: " + Ui.ltr(scratch.rawCode);
            testText = (scratch.noNet ? "فهم التطبيق: " + Refresh.NO_NET : ok ? describe(scratch.r) : scratch.error.isEmpty() ? describe(scratch.r) : scratch.error) + path;
            render();
        });
    }

    static String describe(Parser.Reading r) {
        if (r.menu) return "الرد قائمة خيارات وليس رصيدًا. جرّب كودًا آخر";
        if (r.empty()) return r.error ? "ردت الشركة بخطأ" : "لم أفهم رقمًا من الرد";
        List<String> p = new ArrayList<>();
        if (r.balance != null) p.add(Alerts.money(r.balance) + " د.ل");
        if (r.dataMb != null) p.add(Alerts.size(r.dataMb) + (r.dataTotalMb != null ? " من " + Alerts.size(r.dataTotalMb) : ""));
        if (r.minutes != null) p.add(r.minutes + " دقيقة");
        if (r.sms != null) p.add(r.sms + " رسالة");
        if (r.expiry != null) p.add("تنتهي " + r.expiry);
        return "فهم التطبيق: " + String.join(" · ", p);
    }

    // ------------------------------------------------------------------ مساعدات
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    static String ago(long t) {
        long m = (System.currentTimeMillis() - t) / 60_000L;
        if (m < 1) return "الآن";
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

    static String expiryLine(String iso, boolean noNet) {
        String what = noNet ? "صلاحية الخط " : "الباقة ";
        if (iso == null) return null;
        Long d = Alerts.daysTo(iso, System.currentTimeMillis(), TimeZone.getDefault());
        String base = "تنتهي " + what + dayName(iso) + " " + Alerts.dayMonthFar(iso, System.currentTimeMillis());
        if (d == null) return base;
        if (d < 0) return "انتهت " + what + dayMonth(iso);
        return base + " · " + (d == 0 ? "اليوم" : d == 1 ? "غدًا" : "المتبقي " + d + " أيام");
    }
}
