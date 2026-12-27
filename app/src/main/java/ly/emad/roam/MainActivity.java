package ly.emad.roam;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    // أعمدة محتوى كل تبويب
    private LinearLayout linesCol, dataCol, netCol, monCol, moreCol;
    private LinearLayout setupBox, list, shortcutRow, reportBox, monStatus, widgetList;
    private BigButton big;
    private String target;
    private List<Lines.Line> lines = new ArrayList<>();
    private boolean firstShow = true, asked;
    static final String[] PERMS = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS};
    private LinearLayout tileHelp;
    int tab = 0;
    private final String[] TABS = {"الخطوط", "البيانات", "الشبكة", "المراقبة", "الأزرار"};
    private final View[] tabViews = new View[5];
    private final LinearLayout[] cols = new LinearLayout[5];
    /** للتجارب: عمود التبويب الداخلي (0 الخطوط … 4 الأزرار) وزر القفل. */
    LinearLayout colForTest(int i) { return cols[i]; }
    View bigForTest() { return big; }

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new BgView(this));

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // العنوان
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(18), dp(26), dp(18), dp(4));
        head.addView(new GoldTitle(this, "إدارة"));
        wrap.addView(head);

        // «إدارة»: تبويب «الشبكة» فيه «البيانات» و«نمط الشبكة» (اختيار فوق المحتوى)
        netSeg = netSeg();
        netSeg.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.leftMargin = dp(16); sl.rightMargin = dp(16); sl.bottomMargin = dp(4);
        wrap.addView(netSeg, sl);

        // محتوى التبويبات: بالضغط على الشريط أو بالسحب يمين ويسار
        FrameLayout content = new SwipeFrame(this, dir -> {
            // السحب يمشي على ترتيب شريط إدارة: الخطوط · الشبكة · المراقبة · التطبيقات · الأسماء · الأزرار
            int next = barIdx(tab) + dir;
            if (next >= 0 && next < ly.emad.idara.Tabs.NAMES.length) barGo(next);
        });
        for (int i = 0; i < 5; i++) {
            // كل تبويب كامل في الشاشة بدون سكرول: لو المحتوى أطول من الشاشة يصغر شوية باش يدخل كله
            FitFrame sv = new FitFrame(this);
            GrowCol c = new GrowCol(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(16), dp(4), dp(16), dp(12));
            sv.addView(c, new FrameLayout.LayoutParams(-1, -2));
            cols[i] = c;
            sv.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            tabViews[i] = sv;
            content.addView(sv);
        }
        linesCol = cols[0]; dataCol = cols[1]; netCol = cols[2]; monCol = cols[3]; moreCol = cols[4];
        wrap.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        tabBarRef = ly.emad.idara.Tabs.bar(this, 0, idx -> {
            if (idx == ly.emad.idara.Tabs.APPS || idx == ly.emad.idara.Tabs.CONTACTS) return false;
            barGo(idx);
            return true;
        });
        wrap.addView(tabBarRef);
        root.addView(wrap);
        setContentView(root);

        buildStaticLinesTab();
        buildButtonsTab();
        openTabFrom(getIntent());
        // أول فتحة وفيه حارس/سُبات/منظف قدام مثبّتين: «مين يخدم»
        if (ly.emad.idara.Coexist.shouldAsk(this)) startActivity(new Intent(this, ly.emad.idara.CoexistActivity.class));
    }

    // ===== «إدارة»: الشريط الستة ↔ تبويبات حارس الداخلية (0 الخطوط، 1 البيانات، 2 الشبكة، 3 المراقبة، 4 الأزرار) =====
    private LinearLayout netSeg;
    private int netSub = 1; // آخر اختيار داخل «الشبكة»: 1 البيانات، 2 نمط الشبكة

    static int barIdx(int internal) {
        switch (internal) { case 1: case 2: return ly.emad.idara.Tabs.NET; case 3: return ly.emad.idara.Tabs.MON; case 4: return ly.emad.idara.Tabs.BUTTONS; default: return ly.emad.idara.Tabs.LINES; }
    }

    private int internalIdx(int bar) {
        switch (bar) { case ly.emad.idara.Tabs.NET: return netSub; case ly.emad.idara.Tabs.MON: return 3; case ly.emad.idara.Tabs.BUTTONS: return 4; default: return 0; }
    }

    private void barGo(int bar) {
        if (bar == ly.emad.idara.Tabs.APPS || bar == ly.emad.idara.Tabs.CONTACTS) { ly.emad.idara.Tabs.go(this, bar, barIdx(tab)); return; }
        switchTab(internalIdx(bar));
    }

    private LinearLayout netSeg() {
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setPadding(dp(3), dp(3), dp(3), dp(3));
        s.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 14));
        String[] names = {"البيانات", "نمط الشبكة"};
        for (int i = 0; i < 2; i++) {
            final int sub = i + 1;
            TextView t = Ui.text(this, names[i], 13.5f, Ui.med, Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setContentDescription("netseg_" + sub);
            t.setOnClickListener(v -> { if (tab != sub) switchTab(sub); });
            s.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return s;
    }

    private void markNetSeg() {
        boolean net = tab == 1 || tab == 2;
        netSeg.setVisibility(net ? View.VISIBLE : View.GONE);
        if (!net) return;
        netSub = tab;
        for (int i = 0; i < netSeg.getChildCount(); i++) {
            TextView t = (TextView) netSeg.getChildAt(i);
            boolean on = i + 1 == tab;
            t.setTextColor(on ? Ui.INK : Ui.TEXT);
            t.setTypeface(on ? Ui.bold : Ui.med);
            t.setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 11, GradientDrawable.Orientation.TL_BR) : null);
        }
    }

    /** تحذير «مين يخدم» فوق الخطوط والمراقبة (حارس القديم مثبّت). */
    private void addCoexist(LinearLayout col) {
        String w = ly.emad.idara.Coexist.linesWarning(this);
        if (w == null) return;
        TextView t = Ui.text(this, w, 12.5f, Ui.med, Ui.GOLD1);
        t.setTag("coexist");
        t.setPadding(dp(14), dp(11), dp(14), dp(11));
        t.setBackground(Ui.round(this, 0x1FC79A3E, 0x73C79A3E, 1, 16));
        t.setOnClickListener(v -> {
            if (ly.emad.idara.Coexist.linesByOld(this)) ly.emad.idara.Coexist.openOld(this, ly.emad.idara.Coexist.OLD_ROAM);
            else ly.emad.idara.Coexist.openA11y(this);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        col.addView(t, 0, lp);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); openTabFrom(i); }

    /** تنبيه «باقتي» يفتح على «البيانات»، وشريط إدارة من شاشة سُبات/المنظف يجي بـ idaraTab. */
    private void openTabFrom(Intent i) {
        int bar = i == null ? -1 : i.getIntExtra(ly.emad.idara.Tabs.EXTRA, -1);
        if (bar >= 0) { i.removeExtra(ly.emad.idara.Tabs.EXTRA); int t = internalIdx(bar); if (t != tab) switchTab(t); else { ly.emad.idara.Tabs.mark(tabBarRef, barIdx(tab)); markNetSeg(); } return; }
        int t = i == null ? -1 : i.getIntExtra("tab", -1);
        if (t >= 0 && t < TABS.length && t != tab) switchTab(t);
    }

    // ===== شريط التبويبات =====

    private View tabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF20D1018);
        bar.setBackground(bg);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(6), dp(4), dp(6));
            TextView lbl = Ui.text(this, TABS[i], 12, i == tab ? Ui.bold : Ui.med, i == tab ? Ui.GOLD1 : Ui.MUTED);
            lbl.setGravity(Gravity.CENTER);
            t.addView(lbl);
            View bar2 = new View(this);
            GradientDrawable u = new GradientDrawable();
            u.setColor(i == tab ? Ui.GOLD2 : 0x00000000);
            u.setCornerRadius(dp(2));
            bar2.setBackground(u);
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(dp(20), dp(3));
            ul.topMargin = dp(5); ul.gravity = Gravity.CENTER;
            t.addView(bar2, ul);
            t.setTag(new View[]{lbl, bar2});
            press(t);
            t.setOnClickListener(v -> switchTab(idx, idx > tab ? 1 : -1));
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        tabBarRef = bar;
        return bar;
    }

    private LinearLayout tabBarRef;

    void switchTab(int idx) { switchTab(idx, idx > tab ? 1 : -1); }

    /** dir=+1 التبويب اللي على اليسار (التالي في الواجهة العربية)، -1 اللي على اليمين. */
    private void switchTab(int idx, int dir) {
        if (idx == tab) return;
        Ui.buzz(this, false);
        tabViews[tab].setVisibility(View.GONE);
        tab = idx;
        tabViews[tab].setVisibility(View.VISIBLE);
        ly.emad.idara.Tabs.mark(tabBarRef, barIdx(idx));
        markNetSeg();
        LinearLayout c = cols[idx];
        c.setAlpha(0); c.setTranslationX(-dir * dp(46));
        c.animate().alpha(1).translationX(0).setDuration(300).setInterpolator(new DecelerateInterpolator(2)).start();
        lines = Lines.load(this);
        target = Lines.target(this, lines);
        refreshTab(idx);
    }

    /** للاختبارات: الشاشة الظاهرة الآن (الخلفية المتحركة تمنع «الخمول» اللي تستناه أدوات الاختبار العادية). */
    static volatile MainActivity shown;

    @Override protected void onDestroy() { if (shown == this) shown = null; super.onDestroy(); }

    @Override protected void onResume() {
        super.onResume();
        shown = this;
        if (!Lines.canRead(this) && !asked) { asked = true; requestPermissions(PERMS, 1); }
        if (MonitorStore.enabled(this) && Lines.canRead(this)) MonitorService.start(this);
        refresh();
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { refresh(); }

    private void refresh() {
        lines = Lines.load(this);
        target = Lines.target(this, lines);
        refreshTab(tab);
        if (firstShow) { firstShow = false; enter(); }
    }

    private void refreshTab(int idx) {
        switch (idx) {
            case 0: buildSetup(); addCoexist(setupBox); buildList(); updateBig(); break;
            case 1: buildDataTab(); break;
            case 2: buildNetTab(); break;
            case 3: buildMonitorTab(); addCoexist(monCol); break;
            case 4: buildWidgetList(); buildShortcuts(); updateDynamicShortcuts(); buildReport(); break;
        }
    }

    // ===== تبويب الخطوط =====

    private void buildStaticLinesTab() {
        setupBox = new LinearLayout(this);
        setupBox.setOrientation(LinearLayout.VERTICAL);
        linesCol.addView(setupBox);

        LinearLayout lbl = new LinearLayout(this);
        lbl.setOrientation(LinearLayout.HORIZONTAL);
        lbl.setGravity(Gravity.CENTER_VERTICAL);
        lbl.setPadding(dp(6), dp(2), dp(6), dp(6));
        lbl.addView(Ui.text(this, "الخطوط في هاتفك", 13, Ui.med, Ui.LABEL), new LinearLayout.LayoutParams(0, -2, 1));
        TextView l2 = Ui.text(this, "تحديث", 13, Ui.med, Ui.GOLD2);
        l2.setPadding(dp(10), dp(2), dp(10), dp(2));
        l2.setOnClickListener(v -> { Ui.buzz(this, false); spin(v); refresh(); });
        lbl.addView(l2);
        linesCol.addView(lbl);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        linesCol.addView(list);

        // البيانات فوق، وأزرار التحكم تحت قريبة من الإبهام
        linesCol.addView(spacer());

        big = new BigButton(this);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(104));
        bl.topMargin = dp(6);
        linesCol.addView(big, bl);
        big.setOnClickListener(v -> act());
        ((GrowCol) linesCol).grow(big, dp(36));

        // بطاقاتي وأرقامي تحت زر القفل، و«رصيد» تحتهم
        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.addView(quickEntry("بطاقاتي", "كل الشرائح", CardsActivity.class), quickLp(false));
        quick.addView(quickEntry("أرقامي", "انسخ أي رقم", NumbersActivity.class), quickLp(true));
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-1, -2);
        ql.topMargin = dp(12);
        linesCol.addView(quick, ql);
        ((GrowCol) linesCol).grow(quick.getChildAt(0), dp(14));
        ((GrowCol) linesCol).grow(quick.getChildAt(1), dp(14));

        View bal = quickEntry("رصيد", "رصيدك وإنترنتك لكل خط، وتعبئة البطاقة", ly.emad.roam.rased.RasedActivity.class);
        bal.setTag("entry.rased");
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = dp(10);
        linesCol.addView(bal, rl);
        ((GrowCol) linesCol).grow(bal, dp(14));
    }

    /** فراغ مرن: يدفّ أزرار التحكم لتحت لما الشاشة فيها مكان. */
    private View spacer() {
        View v = new View(this);
        v.setTag("spacer");
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
        return v;
    }

    private void buildSetup() {
        setupBox.removeAllViews();
        boolean perm = Lines.canRead(this), svc = GuardService.enabled(this);
        if (perm && svc) return;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(14));
        GradientDrawable bg = Ui.grad(this, 0x33C79A3E, 0x0DFFFFFF, 22, GradientDrawable.Orientation.TL_BR);
        bg.setStroke(dp(1), 0x99C79A3E);
        card.setBackground(bg);
        card.addView(Ui.text(this, "خطوات التشغيل (مرة واحدة)", 16, Ui.bold, Ui.GOLD1));
        card.addView(step(1, "السماح بقراءة الخطوط", "لعرض أسماء الشرائح الموجودة", perm,
                v -> requestPermissions(PERMS, 1)));
        card.addView(step(2, "السماح بالإعدادات المقيدة", "من معلومات التطبيق ← ⋮ ← «السماح بالإعدادات المقيدة»", svc,
                v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));
        card.addView(step(3, "تفعيل «إدارة» في إمكانية الوصول", "إمكانية الوصول ← التطبيقات المثبتة ← إدارة", svc,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(18);
        setupBox.addView(card, lp);
    }

    private View step(int n, String title, String hint, boolean done, View.OnClickListener go) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(14), 0, 0);
        TextView num = Ui.text(this, done ? "✓" : String.valueOf(n), 14, Ui.bold, done ? Ui.INK : Ui.GOLD1);
        num.setGravity(Gravity.CENTER);
        num.setBackground(done ? Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 14, GradientDrawable.Orientation.TL_BR)
                : Ui.round(this, 0x00000000, Ui.GOLD2, 1.2f, 14));
        r.addView(num, new LinearLayout.LayoutParams(dp(28), dp(28)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        t.addView(Ui.text(this, title, 14, Ui.med, done ? Ui.MUTED : Ui.TEXT));
        TextView h = Ui.text(this, hint, 12, Ui.reg, 0xFF6F7C99);
        h.setPadding(0, dp(3), 0, 0);
        t.addView(h);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (!done) {
            TextView b = Ui.text(this, "فتح", 13, Ui.bold, Ui.INK);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(16), dp(7), dp(16), dp(7));
            b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.LEFT_RIGHT));
            press(b);
            b.setOnClickListener(v -> { Ui.buzz(this, false); go.onClick(v); });
            r.addView(b);
        }
        return r;
    }

    private void buildList() {
        list.removeAllViews();
        if (lines.isEmpty()) {
            list.addView(empty(Lines.canRead(this) ? "لا توجد خطوط مفعّلة الآن" : "اسمح بقراءة الخطوط لعرضها"));
            return;
        }
        for (Lines.Line l : lines) list.addView(lineCard(l));
    }

    private TextView empty(String s) {
        TextView e = Ui.text(this, s, 14, Ui.reg, Ui.MUTED);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, dp(14), 0, dp(14));
        e.setBackground(Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 20));
        return e;
    }

    private View lineCard(Lines.Line l) {
        boolean sel = l.name.equals(target);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg;
        if (sel) {
            bg = Ui.grad(this, 0x2EC79A3E, 0x08FFFFFF, 22, GradientDrawable.Orientation.TL_BR);
            bg.setStroke(dp(1.3f), Ui.GOLD2);
        } else bg = Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 22);
        c.setBackground(bg);
        c.setElevation(sel ? dp(6) : 0);
        c.addView(new SimIcon(this, sel, l.on()), new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(this, l.name, 16, Ui.bold, Ui.TEXT);
        name.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        top.addView(name);
        if (l.roaming) top.addView(tag("تجوال", 0xFF3B2A0C, 0xFFF0C56A));
        if (l.esim) top.addView(tag("eSIM", 0x1F8F9BB5, Ui.MUTED));
        t.addView(top);
        String carrier = l.carrier == null || l.carrier.isEmpty() || l.carrier.equals(l.name) ? "" : l.carrier + " · ";
        TextView s = Ui.text(this, carrier + (l.on() ? "مفعّل" : "موقوف"), 12, Ui.reg, Ui.MUTED);
        s.setPadding(0, dp(3), 0, 0);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(new Dot(this, l.on()), new LinearLayout.LayoutParams(dp(14), dp(14)));
        press(c);
        c.setOnClickListener(v -> {
            Ui.buzz(this, false);
            Lines.setTarget(this, l.name);
            target = l.name;
            buildList(); updateBig();
            View nv = list.getChildAt(lines.indexOf(l));
            if (nv != null) { nv.setScaleX(0.96f); nv.setScaleY(0.96f); nv.animate().scaleX(1).scaleY(1).setDuration(380).setInterpolator(new OvershootInterpolator(3)).start(); }
        });
        // خط محذوف ولا شريحة منحاية: ضغطة طويلة تشيله من القائمة
        c.setTag("line:" + l.name);
        c.setOnLongClickListener(v -> { askForget(l); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    AlertDialog lastDialog; // للاختبار

    private void askForget(Lines.Line l) {
        Ui.buzz(this, false);
        if (l.listed) {
            Toast.makeText(this, "«" + l.name + "» موجود في الهاتف الآن، ولا يمكن إزالته. يمكنك قفله فقط.", Toast.LENGTH_LONG).show();
            return;
        }
        lastDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("إزالة «" + l.name + "» من القائمة؟")
                .setMessage("الخط غير موجود في الهاتف. إذا أعدت تركيبه سيظهر تلقائيًا.")
                .setPositiveButton("إزالة", (d, w) -> { Lines.forget(this, l.name); refresh(); })
                .setNegativeButton("لا", null).show();
    }

    private TextView tag(String s, int bg, int fg) {
        TextView t = Ui.text(this, s, 10, Ui.bold, fg);
        t.setPadding(dp(8), dp(3), dp(8), dp(2));
        t.setBackground(Ui.round(this, bg, 0, 0, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(8));
        t.setLayoutParams(lp);
        return t;
    }

    private Lines.Line current() {
        for (Lines.Line l : lines) if (l.name.equals(target)) return l;
        return null;
    }

    private void updateBig() {
        if (big == null) return;
        Lines.Line l = current();
        if (l == null) { big.set(true, "اختر خطًا", "من القائمة بالأعلى"); return; }
        if (l.on()) big.set(true, "قفل " + l.name, l.roaming ? "الخط في تجوال الآن" : "بلمسة واحدة");
        else big.set(false, "تفعيل " + l.name, "الخط موقوف حاليًا");
    }

    private void act() {
        Lines.Line l = current();
        if (l == null) return;
        if (!svcReady()) return;
        Ui.buzz(this, true);
        final int opn = l.on() ? GuardService.LOCK : GuardService.UNLOCK;
        GuardService.self.run(l.name, opn, MainActivity.class, true);
        reopen(GuardService.LOCK);
    }

    private boolean svcReady() {
        if (GuardService.self != null && GuardService.enabled(this)) return true;
        Toast.makeText(this, "فعّل «إدارة» في إمكانية الوصول أولًا", Toast.LENGTH_LONG).show();
        if (tab != 0) switchTab(0);
        else if (setupBox != null) setupBox.animate().translationX(dp(10)).setDuration(60).withEndAction(() ->
                setupBox.animate().translationX(0).setInterpolator(new OvershootInterpolator(8)).setDuration(400).start()).start();
        return false;
    }

    private void reopen(int op) {
        final Context c = this;
        new Handler(getMainLooper()).postDelayed(() -> GuardService.openSettingsFrom(c, op), 50);
    }

    // ===== تبويب البيانات =====

    private int baqaGen;
    static volatile BaqaUi.Data lastBaqa;   // للاختبارات: آخر بيانات انرسمت في «البيانات»

    /** «البيانات» + «باقتي»: الاستهلاك فوق (لكل خط ولكل تطبيق)، والأزرار وخط البيانات تحت. */
    private void buildDataTab() {
        dataCol.removeAllViews();
        BaqaStats.markNow(this);
        if (!BaqaStats.hasAccess(this)) { lastBaqa = null; BaqaUi.permission(this, dataCol, dataChips()); return; }
        final int g = ++baqaGen;
        final int period = BaqaStore.period(this);
        final android.content.Context app = getApplicationContext();
        final List<Lines.Line> ls = new ArrayList<>(lines);
        if (lastBaqa != null && lastBaqa.period == period) renderBaqa(lastBaqa);
        else { TextView w = Ui.text(this, "جارٍ الحساب…", 13, Ui.reg, Ui.MUTED); w.setPadding(dp(6), dp(20), dp(6), dp(20)); dataCol.addView(w); }
        new Thread(() -> {
            BaqaUi.Data d = BaqaUi.load(app, ls, period, System.currentTimeMillis());
            runOnUiThread(() -> { if (g == baqaGen && !isFinishing()) { lastBaqa = d; if (tab == 1) renderBaqa(d); } });
        }, "baqa-tab").start();
    }

    private void renderBaqa(BaqaUi.Data d) {
        dataCol.removeAllViews();
        BaqaUi.render(this, dataCol, d, lines, d.hit == null ? dataChips() : null, new BaqaUi.Actions() {
            @Override public void switchData(String to) { setData(to); }
            @Override public void lockLine(String line) { lockNamed(line); }
            @Override public void reload() { lastBaqa = null; buildDataTab(); }
        });
    }

    /** أزرار خط البيانات (3 في السطر): الخط اللي يحمل البيانات ذهبي، والضغط يحوّل. */
    private View dataChips() {
        if (lines.isEmpty()) return empty("اسمح بقراءة الخطوط لعرضها");
        List<View> chips = new ArrayList<>();
        for (Lines.Line l : lines) {
            final String nm = l.name;
            TextView ch = BaqaUi.chip(this, nm, l.data, v -> { if (!l.data) setData(nm); });
            ch.setTag("data.chip." + nm);
            chips.add(ch);
        }
        return BaqaUi.chipGrid(this, chips, 3, 30);
    }

    /** «اقفل الخط» من «وصل الحد». */
    private void lockNamed(String name) {
        if (!svcReady()) return;
        Ui.buzz(this, true);
        GuardService.self.run(name, GuardService.LOCK, MainActivity.class, true);
        reopen(GuardService.LOCK);
    }

    private void setData(String line) {
        if (!svcReady()) return;
        GuardService.self.select(line, GuardService.SET_DATA, null, MainActivity.class, true);
        reopen(GuardService.SET_DATA);
    }

    // ===== تبويب التغطية (شبكة 2G لكل خط) =====

    private void buildNetTab() {
        netCol.removeAllViews();
        netCol.addView(sectionTitle("نوع الشبكة لكل خط",
                "اضغط النوع ليُضبط الآن، و«تثبيت» ليعيده إدارة مع كل قفل أو تفعيل أو تبديل لخط البيانات."));
        if (lines.isEmpty()) { netCol.addView(empty("اسمح بقراءة الخطوط لعرضها")); return; }
        // حالة كل خط فوق، وأزراره تحت في متناول الإبهام
        boolean top = false;
        for (Lines.Line l : lines) {
            netCol.addView(l.on() ? netCard(l) : netOff(l), netLp());
            if ("5G".equals(Lines.pin(this, l.name))) top = true;
        }
        TextView note = Ui.text(this, "أندرويد لا يخبر التطبيقات بالنوع المختار، فتقرؤه إدارة كلما فتح صفحة الشبكة."
                + (top ? " والخط المثبّت على 5G لا يُلاحَظ تغيّره من خارج إدارة، فيعود مع العملية التالية أو بضغطتك." : ""), 11, Ui.reg, Ui.MUTED);
        note.setTag("net.note");
        note.setLineSpacing(0, 1.2f);
        note.setPadding(dp(8), dp(4), dp(8), dp(8));
        netCol.addView(note);
        netCol.addView(spacer());
        for (Lines.Line l : lines) if (l.on()) netCol.addView(netControls(l), netLp());
    }

    private LinearLayout.LayoutParams netLp() {
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.bottomMargin = dp(8);
        return cl;
    }

    /** خط متوقف: سطر واحد (سامسونج تعرض النوع للخطوط المفعّلة بس)، ومعاه تثبيته لو عنده. */
    private View netOff(Lines.Line l) {
        String pin = Lines.pin(this, l.name);
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(8), dp(14), dp(8));
        r.setBackground(Ui.round(this, 0x06FFFFFF, 0x14FFFFFF, 1, 14));
        TextView nm = Ui.text(this, l.name, 13, Ui.med, Ui.MUTED);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nm.setGravity(Gravity.RIGHT);
        r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
        TextView st = Ui.text(this, pin != null ? "متوقف · يُثبَّت على " + pin + " عند تفعيله" : "متوقف", 12, Ui.reg, pin != null ? Ui.GOLD2 : Ui.MUTED);
        st.setTag("net.off." + l.name);
        r.addView(st);
        return r;
    }

    /** حالة خط: الاسم، وعلى شن متصل، والنوع المختار، وعلى شن مثبّت. */
    private View netCard(Lines.Line l) {
        final String line = l.name, pin = Lines.pin(this, line), real = Lines.real(this, line);
        String live = l.id >= 0 ? NetWatch.now(this, l.id) : null;
        boolean moved = PinLogic.visible(pin) && !l.roaming && PinLogic.rankOf(live) > PinLogic.rankOf(pin);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(10), dp(12), dp(10));
        card.setBackground(Ui.round(this, pin != null ? 0x14C79A3E : 0x0AFFFFFF, moved ? 0x99FFC15A : pin != null ? 0x66C79A3E : 0x22C79A3E, 1, 18));
        card.setTag("net.card." + line);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView nm = Ui.text(this, line, 15, Ui.bold, Ui.TEXT);
        nm.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nm.setGravity(Gravity.RIGHT);
        head.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
        TextView lv = Ui.text(this, live == null ? "غير متصل بشبكة" : "متصل الآن بـ" + live, 12, Ui.med, moved ? BaqaUi.AMBER : Ui.MUTED);
        lv.setTag("net.live." + line);
        head.addView(lv);
        card.addView(head);

        LinearLayout sub = new LinearLayout(this);
        sub.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = Ui.text(this, moved ? "تغيّر النوع من خارج إدارة · اضغط " + pin + " لإعادته"
                : real == null ? "لم يُقرأ النوع المختار بعد" : "المختار في الهاتف: " + real + " · قُرئ " + ago(Lines.realAt(this, line)), 11, Ui.med, moved ? BaqaUi.AMBER : real != null ? Ui.GOLD1 : Ui.MUTED);
        st.setTag("net.real." + line);
        sub.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        if (pin != null) {
            TextView pt = Ui.text(this, "مثبّت على " + pin, 11, Ui.bold, Ui.GOLD2);
            pt.setTag("net.pinned." + line);
            sub.addView(pt);
        }
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, -2);
        ul.topMargin = dp(2);
        card.addView(sub, ul);
        return card;
    }

    /** أزرار خط: اسمه، والأنواع الثلاثة، وزر التثبيت. */
    private View netControls(Lines.Line l) {
        final String line = l.name, pin = Lines.pin(this, line), real = Lines.real(this, line);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setTag("net.ctl." + line);
        TextView nm = Ui.text(this, line, 13, Ui.bold, Ui.TEXT);
        nm.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nm.setGravity(Gravity.RIGHT);
        nm.setPadding(dp(6), 0, dp(6), 0);
        box.addView(nm);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1);
        row.addView(modeSegment(line, pin != null ? pin : real), sl);
        TextView pn = Ui.text(this, pin != null ? "مثبّت" : "تثبيت", 14, Ui.bold, pin != null ? Ui.INK : Ui.GOLD1);
        pn.setGravity(Gravity.CENTER);
        pn.setPadding(0, dp(11), 0, dp(11));
        pn.setBackground(pin != null ? Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 14, GradientDrawable.Orientation.TL_BR) : Ui.round(this, 0x1FC79A3E, 0x66C79A3E, 1, 14));
        pn.setTag("net.pin." + line);
        press(pn);
        pn.setOnClickListener(v -> { Ui.buzz(this, true); togglePin(line); });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(92), -2);
        pl.setMarginStart(dp(8));
        row.addView(pn, pl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = dp(5);
        box.addView(row, rl);
        return box;
    }

    private static String ago(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60000);
        if (m < 1) return "الآن";
        if (m < 60) return "قبل " + m + " د";
        if (m < 1440) return "قبل " + m / 60 + " س";
        return "قبل " + m / 1440 + " ي";
    }

    /** «تثبيت»: على النوع المختار توا (اللي انقرا من الهاتف)، ومرة ثانية يشيله. */
    private void togglePin(String line) {
        if (Lines.pin(this, line) != null) Lines.setPin(this, line, null);
        else {
            String t = Lines.real(this, line);
            if (t == null || PinLogic.rankOf(t) < 3) { Toast.makeText(this, "اختر النوع أولًا، ثم اضغط «تثبيت»", Toast.LENGTH_SHORT).show(); return; }
            Lines.setPin(this, line, t);
        }
        pinChanged(line);
    }

    private void pinChanged(String line) {
        NetWatch.settled(this, line);
        if (GuardService.self != null) GuardService.self.watch().sync();
        buildNetTab();
    }

    static final String[] MODES = {"5G", "LTE", "3G"};

    /** ثلاث خانات 5G / LTE / 3G؛ الخانة الذهبية النوع المثبّت، ولا اللي انقرا من الهاتف. */
    private View modeSegment(String line, String cur) {
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 14));
        for (String m : MODES) {
            boolean sel = m.equals(cur);
            TextView t = Ui.text(this, m, 14, Ui.bold, sel ? Ui.INK : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            if (sel) t.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 11, GradientDrawable.Orientation.TL_BR));
            press(t);
            t.setContentDescription("نوع الشبكة " + m + " " + line);
            t.setTag("net.mode." + m + "." + line);
            t.setOnClickListener(v -> {
                Ui.buzz(this, true);
                // خط مثبّت واختار له نوع ثاني: التثبيت يتبع اختياره
                if (Lines.pin(this, line) != null && !m.equals(Lines.pin(this, line))) { Lines.setPin(this, line, m); pinChanged(line); }
                setNet(line, "MODE_" + m);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            seg.addView(t, lp);
        }
        return seg;
    }

    private LinearLayout.LayoutParams net2gLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private TextView netChip(String label, boolean off, View.OnClickListener go) {
        TextView chip = Ui.text(this, label, 14, Ui.bold, off ? 0xFFFFB3BD : Ui.GOLD1);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(6), dp(13), dp(6), dp(13));
        chip.setBackground(Ui.round(this, off ? 0x1FFF5A6E : 0x1FC79A3E, off ? 0x66FF5A6E : 0x66C79A3E, 1, 14));
        press(chip);
        chip.setOnClickListener(go);
        return chip;
    }

    private void setNet(String line, String arg) {
        if (!svcReady()) return;
        GuardService.self.select(line, GuardService.SET_NET, arg, MainActivity.class, true);
        reopen(GuardService.SET_NET);
    }

    // ===== تبويب المراقبة (رَصَد) =====

    private void buildMonitorTab() {
        monCol.removeAllViews();
        boolean on = MonitorStore.enabled(this);
        monCol.addView(sectionTitle("مراقبة التغطية — رَصَد", "ينبّهك بصوت واهتزاز مميّزين عند فقدان التغطية وعند عودتها، ويسجّل كل انقطاع."));

        // مفتاح التشغيل
        LinearLayout sw = new LinearLayout(this);
        sw.setOrientation(LinearLayout.HORIZONTAL);
        sw.setGravity(Gravity.CENTER_VERTICAL);
        sw.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable bg = Ui.grad(this, on ? 0x2E3DDC97 : 0x18FFFFFF, 0x08FFFFFF, 20, GradientDrawable.Orientation.TL_BR);
        bg.setStroke(dp(1), on ? 0x663DDC97 : 0x33FFFFFF);
        sw.setBackground(bg);
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL);
        tt.addView(Ui.text(this, on ? "المراقبة نشطة" : "المراقبة متوقفة", 16, Ui.bold, on ? Ui.GREEN : Ui.TEXT));
        tt.addView(Ui.text(this, on ? "تعمل في الخلفية مع إشعار دائم" : "اضغط للتشغيل", 12, Ui.reg, Ui.MUTED));
        sw.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView tgl = Ui.text(this, on ? "إيقاف" : "تشغيل", 14, Ui.bold, Ui.INK);
        tgl.setGravity(Gravity.CENTER);
        tgl.setPadding(dp(20), dp(9), dp(20), dp(9));
        tgl.setBackground(Ui.grad(this, on ? Ui.RED1 : Ui.GOLD1, on ? Ui.RED2 : Ui.GOLD2, 14, GradientDrawable.Orientation.LEFT_RIGHT));
        press(tgl);
        tgl.setOnClickListener(v -> toggleMonitor(!MonitorStore.enabled(this)));
        sw.addView(tgl);
        sw.setTag("mon.switch");

        if (Build.VERSION.SDK_INT < 31) {
            TextView w = Ui.text(this, "مراقبة التغطية تحتاج أندرويد 12 أو أحدث.", 12, Ui.reg, 0xFFFFB3BD);
            w.setPadding(dp(6), dp(10), dp(6), 0);
            monCol.addView(w);
        }


        // حالة الخطوط الآن
        TextView st = Ui.text(this, "التغطية الآن", 13, Ui.med, Ui.LABEL);
        st.setPadding(dp(6), dp(9), dp(6), dp(5));
        monCol.addView(st);
        monStatus = new LinearLayout(this);
        monStatus.setOrientation(LinearLayout.VERTICAL);
        monCol.addView(monStatus);
        buildMonStatus();

        // سجل الانقطاعات
        LinearLayout lg = new LinearLayout(this);
        lg.setOrientation(LinearLayout.HORIZONTAL);
        lg.setGravity(Gravity.CENTER_VERTICAL);
        lg.setPadding(dp(6), dp(9), dp(6), dp(5));
        lg.addView(Ui.text(this, "سجل الانقطاعات", 13, Ui.med, Ui.LABEL), new LinearLayout.LayoutParams(0, -2, 1));
        List<MonitorStore.Event> log = MonitorStore.log(this);
        if (!log.isEmpty()) {
            TextView clr = Ui.text(this, "مسح", 13, Ui.med, Ui.GOLD2);
            clr.setPadding(dp(10), dp(4), dp(10), dp(4));
            clr.setOnClickListener(v -> { Ui.buzz(this, false); MonitorStore.clear(this); buildMonitorTab(); });
            lg.addView(clr);
        }
        monCol.addView(lg);
        if (log.isEmpty()) {
            monCol.addView(empty("لا انقطاعات مسجّلة بعد"));
        } else {
            int shown = 0;
            for (MonitorStore.Event e : log) { monCol.addView(logRow(e)); if (++shown >= 4) break; }
            if (log.size() > 4) {
                TextView all = Ui.text(this, "السجل كامل (" + log.size() + ")  ›", 14, Ui.bold, Ui.GOLD1);
                all.setGravity(Gravity.CENTER);
                all.setTag("mon.fullLog");
                all.setPadding(dp(12), dp(10), dp(12), dp(10));
                all.setBackground(Ui.round(this, 0x1FC79A3E, 0x66C79A3E, 1, 14));
                press(all);
                all.setOnClickListener(v -> { Ui.buzz(this, false); startActivity(new Intent(this, MonitorLogActivity.class)); });
                monCol.addView(all);
            }
        }

        // أزرار التحكم تحت: طريقة التنبيه، وتشغيل/إيقاف المراقبة
        monCol.addView(spacer());
        TextView al = Ui.text(this, "طريقة التنبيه", 13, Ui.med, Ui.LABEL);
        al.setPadding(dp(6), dp(8), dp(6), dp(5));
        monCol.addView(al);
        monCol.addView(alertRow());
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(-1, -2);
        swl.topMargin = dp(7);
        monCol.addView(sw, swl);
    }

    private View alertRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(toggleRow("صوت التنبيه", "نغمتان مختلفتان للفقدان والعودة", MonitorStore.soundOn(this),
                on -> { MonitorStore.setSoundOn(this, on); if (on) Tones.alert(this, true); buildMonitorTab(); }));
        View sp = new View(this);
        wrap.addView(sp, new LinearLayout.LayoutParams(-1, dp(5)));
        wrap.addView(toggleRow("الاهتزاز", "اهتزاز مميّز للفقدان والعودة", MonitorStore.vibrateOn(this),
                on -> { MonitorStore.setVibrateOn(this, on); if (on) Ui.buzz(this, true); buildMonitorTab(); }));
        return wrap;
    }

    private interface Toggle { void set(boolean on); }

    private View toggleRow(String title, String sub, boolean on, Toggle cb) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(11), dp(14), dp(11));
        r.setBackground(Ui.round(this, 0x0AFFFFFF, 0x14FFFFFF, 1, 18));
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.text(this, title, 15, Ui.bold, Ui.TEXT));
        t.addView(Ui.text(this, sub, 12, Ui.reg, Ui.MUTED));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView pill = Ui.text(this, on ? "مُفعّل" : "موقوف", 13, Ui.bold, on ? Ui.INK : Ui.MUTED);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(16), dp(8), dp(16), dp(8));
        pill.setBackground(on ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.LEFT_RIGHT)
                : Ui.round(this, 0x0DFFFFFF, 0x33FFFFFF, 1, 14));
        press(pill);
        pill.setOnClickListener(v -> { Ui.buzz(this, false); cb.set(!on); });
        r.addView(pill);
        return r;
    }

    private void buildMonStatus() {
        monStatus.removeAllViews();
        if (lines.isEmpty()) { monStatus.addView(empty("لا خطوط")); return; }
        for (Lines.Line l : lines) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(14), dp(7), dp(14), dp(7));
            r.setBackground(Ui.round(this, 0x0AFFFFFF, 0x14FFFFFF, 1, 18));
            boolean cover = l.on() && l.signal >= 0;
            TextView nm = Ui.text(this, l.name, 15, Ui.bold, Ui.TEXT);
            nm.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            tx.addView(nm);
            tx.addView(Ui.text(this, !l.on() ? "موقوف" : signalWord(l.signal), 12, Ui.reg, cover ? Ui.GREEN : Ui.OFF));
            r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(new Bars(this, l.on() ? Math.max(0, l.signal) : -1), new LinearLayout.LayoutParams(dp(30), dp(24)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(5);
            monStatus.addView(r, lp);
        }
    }

    private String signalWord(int level) {
        switch (level) {
            case 4: return "تغطية ممتازة";
            case 3: return "تغطية جيدة";
            case 2: return "تغطية متوسطة";
            case 1: return "تغطية ضعيفة";
            case 0: return "لا تغطية";
            default: return "غير معروف";
        }
    }

    private View logRow(MonitorStore.Event e) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable bg = Ui.round(this, 0x14000000, 0, 0, 12);
        r.setBackground(bg);
        View bar = new View(this);
        GradientDrawable b = new GradientDrawable(); b.setColor(e.loss ? Ui.RED1 : Ui.GREEN); b.setCornerRadius(dp(2));
        r.addView(bar, new LinearLayout.LayoutParams(dp(3), dp(30)));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        String head = (e.loss ? "⬇ انقطعت التغطية" : "⬆ عادت التغطية") + " · " + e.line;
        tx.addView(Ui.text(this, head, 13, Ui.med, e.loss ? 0xFFFFB3BD : Ui.GREEN));
        String when = time(e.at) + (e.loss ? "" : " · بعد " + dur(e.durSec));
        tx.addView(Ui.text(this, when, 11, Ui.reg, Ui.MUTED));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        r.setLayoutParams(lp);
        return r;
    }

    private String time(long t) {
        return android.text.format.DateFormat.format("d MMM h:mm a", t).toString();
    }

    private String dur(long sec) {
        if (sec < 60) return sec + " ثانية";
        long m = sec / 60, s = sec % 60;
        return s == 0 ? m + " دقيقة" : m + ":" + String.format(java.util.Locale.US, "%02d", s) + " دقيقة";
    }

    private boolean monClashOk;

    private void toggleMonitor(boolean on) {
        Ui.buzz(this, true);
        // «إدارة»: الخطوط يخدمها حارس القديم: المراقبة هناك
        if (on && ly.emad.idara.Coexist.linesByOld(this)) {
            Toast.makeText(this, "المراقبة يشغّلها حارس التجوال القديم. بدّل من «الأزرار ← من يعمل»", Toast.LENGTH_LONG).show();
            return;
        }
        // حارس القديم مثبّت: لو مراقبته شغالة، كل انقطاع يرن مرتين. نسألوك مرة
        if (on && !monClashOk && ly.emad.idara.Coexist.installed(this, ly.emad.idara.Coexist.OLD_ROAM)) {
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("حارس التجوال القديم مثبّت")
                    .setMessage("إذا كانت مراقبته تعمل، فسيرنّ كل انقطاع مرتين وتعمل خدمتان في الخلفية. لا تستطيع إدارة إيقافها من هنا: ستفتح لك حارس القديم لتوقفها بضغطة.")
                    .setPositiveButton("افتح حارس القديم", (d, w) -> ly.emad.idara.Coexist.openOld(this, ly.emad.idara.Coexist.OLD_ROAM))
                    .setNeutralButton("أبقِ الاثنين", (d, w) -> { monClashOk = true; toggleMonitor(true); })
                    .setNegativeButton("إلغاء", null)
                    .show();
            return;
        }
        if (on && !Lines.canRead(this)) { requestPermissions(PERMS, 1); return; }
        MonitorStore.setEnabled(this, on);
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
            MonitorService.start(this);
        } else MonitorService.stop(this);
        buildMonitorTab();
    }

    // ===== تبويب الأزرار (بدل «المزيد») =====

    private void buildButtonsTab() {
        // فوق: أيقوناتك وتقرير الفشل (بيانات). تحت: الاختصارات وزر «أيقونة جديدة» (تحكم)
        TextView wt = Ui.text(this, "أيقوناتك على الشاشة الرئيسية", 13, Ui.med, Ui.LABEL);
        wt.setPadding(dp(6), dp(2), dp(6), dp(6));
        moreCol.addView(wt);
        widgetList = new LinearLayout(this);
        widgetList.setOrientation(LinearLayout.VERTICAL);
        moreCol.addView(widgetList);

        reportBox = new LinearLayout(this);
        reportBox.setOrientation(LinearLayout.VERTICAL);
        moreCol.addView(reportBox);

        TextView note = Ui.text(this, "يعمل التطبيق بفتح الصفحة المطلوبة في الإعدادات تحت واجهته وضغط الخيار نيابة عنك، فلا ترى إلا هذه الواجهة.", 12, Ui.reg, 0xFF5D6A87);
        note.setPadding(dp(6), dp(8), dp(6), 0);
        moreCol.addView(note);

        moreCol.addView(spacer());

        // «إدارة» 1.6: المحفوظات (أرقام الهاتف وكلمات المرور تحت خانات التطبيقات)
        View vault = quickEntry("المحفوظات", "أرقام هاتفك وكلمات مرورك تظهر تحت خانات التطبيقات", ly.emad.idara.fill.VaultActivity.class);
        vault.setContentDescription("open_vault");
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-1, -2);
        vl.topMargin = dp(6);
        moreCol.addView(vault, vl);

        // «إدارة»: مين يخدم كل جزء (إدارة ولا التطبيقات القديمة)
        TextView who = Ui.text(this, "من يعمل  ·  حارس وسُبات ومنظف القديمة", 14, Ui.bold, Ui.GOLD1);
        who.setGravity(Gravity.CENTER);
        who.setPadding(dp(10), dp(12), dp(10), dp(12));
        who.setBackground(Ui.round(this, 0xFF141D2F, 0xE6C79A3E, 1, 18));
        who.setContentDescription("open_coexist");
        press(who);
        who.setOnClickListener(v -> { Ui.buzz(this, false); startActivity(new Intent(this, ly.emad.idara.CoexistActivity.class)); });
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2);
        wl.topMargin = dp(6);
        moreCol.addView(who, wl);

        TextView sc = Ui.text(this, "الاختصارات", 13, Ui.med, Ui.LABEL);
        sc.setPadding(dp(6), dp(10), dp(6), dp(6));
        moreCol.addView(sc);
        shortcutRow = new LinearLayout(this);
        shortcutRow.setOrientation(LinearLayout.VERTICAL);
        moreCol.addView(shortcutRow);

        TextView add = Ui.text(this, "+  أيقونة جديدة", 16, Ui.bold, Ui.INK);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.LEFT_RIGHT));
        press(add);
        add.setOnClickListener(v -> { Ui.buzz(this, true); pinWidget(); });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(50));
        al.topMargin = dp(10);
        moreCol.addView(add, al);
    }

    /** كل أزرار «حارس التجوال» على الشاشة الرئيسية، مربعات جنب بعض؛ الضغط على أي وحدة يفتح تعديلها. */
    private void buildWidgetList() {
        if (widgetList == null) return;
        widgetList.removeAllViews();
        android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
        int[] ids = m.getAppWidgetIds(new ComponentName(this, RoamWidget.class));
        if (ids == null || ids.length == 0) {
            TextView e = Ui.text(this, "لا توجد أيقونة على الشاشة الآن. «أيقونة جديدة» تضيفها لك.", 13, Ui.reg, Ui.MUTED);
            e.setPadding(dp(14), dp(12), dp(14), dp(12));
            e.setBackground(Ui.round(this, 0x0AFFFFFF, 0x14FFFFFF, 1, 18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            widgetList.addView(e, lp);
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < ids.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.bottomMargin = dp(8);
                widgetList.addView(row, rl);
            }
            View t = widgetRow(ids[i]);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 4 != 0) tl.setMarginStart(dp(8));
            row.addView(t, tl);
        }
        if (ids.length % 4 != 0) for (int i = ids.length % 4; i < 4; i++) {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, 1, 1);
            tl.setMarginStart(dp(8));
            row.addView(new View(this), tl);
        }
    }

    private View widgetRow(int id) {
        WidgetCfg w = WidgetCfg.load(this, id);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.CENTER_HORIZONTAL);
        r.setPadding(dp(6), dp(8), dp(6), dp(8));
        r.setBackground(Ui.round(this, 0x0AFFFFFF, 0x22C79A3E, 1, 18));
        android.widget.ImageView img = new android.widget.ImageView(this);
        int s0 = w.size; w.size = 56; int lb = w.label; w.label = WidgetCfg.L_NONE;
        img.setImageBitmap(WidgetRender.render(this, w, RoamWidget.lineOn(this, w), dp(52), dp(52)));
        w.size = s0; w.label = lb;
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B2B4A, 0xFF05070C});
        wall.setCornerRadius(dp(12));
        img.setBackground(wall);
        img.setPadding(dp(3), dp(3), dp(3), dp(3));
        r.addView(img, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView nm = Ui.text(this, w.line != null ? w.line : "المستهدف", 11, Ui.bold, Ui.TEXT);
        nm.setGravity(Gravity.CENTER);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nm.setPadding(0, dp(4), 0, 0);
        r.addView(nm, new LinearLayout.LayoutParams(-1, -2));
        TextView ed = Ui.text(this, "تعديل", 11, Ui.bold, Ui.GOLD1);
        ed.setGravity(Gravity.CENTER);
        r.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        press(r);
        r.setContentDescription("تعديل الأيقونة " + id);
        r.setOnClickListener(v -> {
            Ui.buzz(this, false);
            startActivity(new Intent(this, WidgetConfigActivity.class)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        });
        return r;
    }

    /** يطلب من الشاشة الرئيسية تزيد أيقونة جديدة (تفتح شاشة التعديل بعدها). */
    private void pinWidget() {
        android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
        boolean ok = false;
        try { ok = m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(new ComponentName(this, RoamWidget.class), null, null); }
        catch (RuntimeException ignored) { }
        if (!ok) Toast.makeText(this, "اضغط مطوّلًا على فراغ في الشاشة الرئيسية ← الأدوات ← إدارة", Toast.LENGTH_LONG).show();
    }

    private LinearLayout.LayoutParams quickLp(boolean second) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (second) lp.setMarginStart(dp(10));
        return lp;
    }

    private View quickEntry(String title, String sub, Class<?> to) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(12), dp(12), dp(12));
        GradientDrawable bg = Ui.grad(this, 0x24C79A3E, 0x06FFFFFF, 18, GradientDrawable.Orientation.RIGHT_LEFT);
        bg.setStroke(dp(1), 0x66C79A3E);
        c.setBackground(bg);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.text(this, title, 15, Ui.bold, Ui.GOLD1));
        t.addView(Ui.text(this, sub, 11, Ui.reg, Ui.MUTED));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(Ui.text(this, "‹", 22, Ui.bold, Ui.GOLD2));
        press(c);
        c.setOnClickListener(v -> { Ui.buzz(this, false); startActivity(new Intent(this, to)); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); });
        return c;
    }

    /**
     * عمود التبويب في «إدارة» 1.1: لما الشاشة فيها فراغ (الفراغ المرن «spacer»)، ما يمشيش كله فوق الأزرار.
     * خُمس الفراغ يكبّر كل زر مسجّل (لين حده)، و40% من الباقي تحت الأزرار (حده 72dp) فيترفعوا عن الشريط،
     * والباقي يقعد بين البيانات (فوق) والأزرار. لو ما فيش فراغ، يقعد زي ما هو (والإطار يصغّر لو لزم).
     */
    static final class GrowCol extends LinearLayout {
        private final java.util.ArrayList<View> gv = new java.util.ArrayList<>();
        private final java.util.ArrayList<int[]> gp = new java.util.ArrayList<>(); // {الطول الأصلي, الحد}
        int lastGap, lastExtra;

        GrowCol(Context c) { super(c); }

        void grow(View v, int cap) { gv.add(v); gp.add(new int[]{v.getLayoutParams().height, cap}); }

        private boolean hasSpacer() {
            for (int i = 0; i < getChildCount(); i++) if ("spacer".equals(getChildAt(i).getTag()) && getChildAt(i).getVisibility() != GONE) return true;
            return false;
        }

        private void reset() {
            for (int i = 0; i < gv.size(); i++) gv.get(i).getLayoutParams().height = gp.get(i)[0];
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            reset();
            lastGap = 0; lastExtra = 0;
            if (MeasureSpec.getMode(hSpec) != MeasureSpec.EXACTLY || !hasSpacer()) { super.onMeasure(wSpec, hSpec); return; }
            int h = MeasureSpec.getSize(hSpec);
            super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int extra = h - getMeasuredHeight();
            if (extra <= 0) { super.onMeasure(wSpec, hSpec); return; }
            lastExtra = extra;
            int used = 0;
            for (int i = 0; i < gv.size(); i++) {
                View v = gv.get(i);
                if (v.getVisibility() == GONE || v.getParent() == null) continue;
                int add = Math.min(gp.get(i)[1], extra / 5);
                v.getLayoutParams().height = v.getMeasuredHeight() + add;
                used += add;
            }
            // زرّين في صف واحد يكبروا مع بعض: نحسبوا الزيادة مرة وحدة للصف
            used -= rowDup();
            int rem = Math.max(0, extra - used);
            int gap = Math.min((int) (rem * 0.4f), (int) (getResources().getDisplayMetrics().density * 72));
            lastGap = gap;
            super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(h - gap, MeasureSpec.EXACTLY));
            setMeasuredDimension(getMeasuredWidth(), h);
        }

        /** الزيادة اللي انحسبت مرتين لأزرار في نفس الصف. */
        private int rowDup() {
            int dup = 0;
            java.util.HashSet<Object> seen = new java.util.HashSet<>();
            for (int i = 0; i < gv.size(); i++) {
                View v = gv.get(i);
                if (v.getParent() == this || v.getVisibility() == GONE) continue;
                if (!seen.add(v.getParent())) dup += Math.min(gp.get(i)[1], lastExtra / 5);
            }
            return dup;
        }
    }

    /**
     * إطار التبويب: المحتوى كامل في الشاشة بدون سكرول. لو أطول من المكان، يصغر من فوق بالنسبة اللي تدخله كله،
     * واللمس يمشي صح (أندرويد يحوّل مكان اللمسة حسب التصغير).
     */
    static final class FitFrame extends FrameLayout {
        float scale = 1;
        FitFrame(Context c) { super(c); }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
            setMeasuredDimension(w, h);
            if (getChildCount() == 0) return;
            View ch = getChildAt(0);
            ch.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int ih = ch.getMeasuredHeight();
            scale = ih > h && h > 0 ? (float) h / ih : 1f;
            // أقصر من الشاشة: يملا الطول كامل باش الفراغ يجي بين البيانات (فوق) والأزرار (تحت)
            if (ih < h) ch.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            if (getChildCount() == 0) return;
            View ch = getChildAt(0);
            ch.layout(0, 0, ch.getMeasuredWidth(), ch.getMeasuredHeight());
            ch.setPivotX(ch.getMeasuredWidth() / 2f);
            ch.setPivotY(0);
            ch.setScaleX(scale);
            ch.setScaleY(scale);
        }
    }

    /** إطار يلتقط السحب الأفقي (يمين/يسار) ويخلّي التمرير العمودي للقائمة. */
    interface Swipe { void go(int dir); }

    static final class SwipeFrame extends FrameLayout {
        private final Swipe cb;
        private float x0, y0;
        private boolean horiz;
        private final int slop;

        SwipeFrame(Context c, Swipe cb) {
            super(c);
            this.cb = cb;
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); horiz = false; break;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getX() - x0, dy = e.getY() - y0;
                    if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.6f) { horiz = true; return true; }
                    break;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - x0;
                if (Math.abs(dx) > getResources().getDisplayMetrics().density * 56) cb.go(dx > 0 ? 1 : -1);
                horiz = false;
            }
            return true;
        }
    }

    private View sectionTitle(String a, String b) {
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(dp(4), dp(2), dp(4), dp(10));
        w.addView(Ui.text(this, a, 18, Ui.bold, Ui.GOLD1));
        TextView s = Ui.text(this, b, 13, Ui.reg, Ui.MUTED);
        s.setPadding(0, dp(4), 0, 0);
        w.addView(s);
        return w;
    }

    private LinearLayout selectCard(String name, String carrier, boolean sel, String subtitle, String glyph) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable bg;
        if (sel) { bg = Ui.grad(this, 0x2EC79A3E, 0x08FFFFFF, 20, GradientDrawable.Orientation.TL_BR); bg.setStroke(dp(1.3f), Ui.GOLD2); }
        else bg = Ui.round(this, 0x0AFFFFFF, 0x14FFFFFF, 1, 20);
        c.setBackground(bg);
        TextView ic = Ui.text(this, glyph, 20, Ui.bold, sel ? Ui.GOLD1 : Ui.MUTED);
        ic.setGravity(Gravity.CENTER);
        c.addView(ic, new LinearLayout.LayoutParams(dp(32), dp(32)));
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(12), 0, dp(8), 0);
        TextView nm = Ui.text(this, name, 15, Ui.bold, Ui.TEXT);
        nm.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        t.addView(nm);
        t.addView(Ui.text(this, subtitle, 12, Ui.reg, sel ? Ui.GOLD2 : Ui.MUTED));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(new Dot(this, sel), new LinearLayout.LayoutParams(dp(14), dp(14)));
        press(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(7);
        c.setLayoutParams(lp);
        return c;
    }

    // ===== الاختصارات =====

    private void buildShortcuts() {
        if (shortcutRow == null) return;
        shortcutRow.removeAllViews();
        Lines.Line l = current();
        if (l == null) { if (!lines.isEmpty()) l = lines.get(0); else return; }
        final String nm = l.name;
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(chip("اختصار قفل " + nm, true, v -> pin(nm, true)), new LinearLayout.LayoutParams(0, dp(52), 1));
        r1.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        r1.addView(chip("اختصار تفعيل " + nm, false, v -> pin(nm, false)), new LinearLayout.LayoutParams(0, dp(52), 1));
        shortcutRow.addView(r1);
        View t = chip("إضافة مربع للوحة الإعدادات السريعة", false, v -> addTile());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(10);
        shortcutRow.addView(t, lp);
    }

    private View chip(String s, boolean red, View.OnClickListener go) {
        TextView t = Ui.text(this, s, 13, Ui.med, red ? 0xFFFFB3BD : Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setBackground(Ui.round(this, red ? 0x1FFF5A6E : 0x1FC79A3E, red ? 0x66FF5A6E : 0x66C79A3E, 1, 18));
        press(t);
        t.setOnClickListener(v -> { Ui.buzz(this, false); go.onClick(v); });
        return t;
    }

    private Intent runIntent(String name, int op) {
        return new Intent("ly.emad.roam.RUN").setClass(this, ActionActivity.class)
                .putExtra("target", name).putExtra("op", op)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    private ShortcutInfo info(String name, boolean lock, int rank) {
        return new ShortcutInfo.Builder(this, (lock ? "lock_" : "unlock_") + Math.abs(name.hashCode()))
                .setShortLabel((lock ? "قفل " : "تفعيل ") + name)
                .setLongLabel((lock ? "قفل الخط " : "تفعيل الخط ") + name)
                .setIcon(Icon.createWithAdaptiveBitmap(Ui.shortcutIcon(lock)))
                .setIntent(runIntent(name, lock ? GuardService.LOCK : GuardService.UNLOCK))
                .setRank(rank)
                .build();
    }

    private void pin(String name, boolean lock) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "الشاشة الرئيسية لا تدعم الاختصارات. اضغط مطولًا على أيقونة التطبيق.", Toast.LENGTH_LONG).show();
            return;
        }
        sm.requestPinShortcut(info(name, lock, 0), null);
    }

    private void updateDynamicShortcuts() {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        Lines.Line l = current();
        if (l == null && !lines.isEmpty()) l = lines.get(0);
        if (sm == null || l == null) return;
        try {
            List<ShortcutInfo> s = new ArrayList<>();
            s.add(info(l.name, true, 0));
            s.add(info(l.name, false, 1));
            sm.setDynamicShortcuts(s);
        } catch (RuntimeException ignored) { }
    }

    private boolean tileAnswered;

    private void addTile() {
        if (Build.VERSION.SDK_INT < 33) { showTileHelp(); return; }
        tileAnswered = false;
        try {
            StatusBarManager sb = getSystemService(StatusBarManager.class);
            sb.requestAddTileService(new ComponentName(this, RoamTile.class), getString(R.string.app_name),
                    Icon.createWithResource(this, R.drawable.ic_tile), getMainExecutor(), r -> runOnUiThread(() -> tileResult(r)));
        } catch (RuntimeException e) { showTileHelp(); return; }
        moreCol.postDelayed(() -> { if (!tileAnswered) showTileHelp(); }, 2500);
    }

    private void tileResult(int r) {
        tileAnswered = true;
        if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) toast("أُضيف المربع إلى لوحة الإعدادات السريعة");
        else if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) toast("المربع موجود أصلًا في لوحة الإعدادات السريعة");
        else if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) toast("لم يُضف المربع");
        else showTileHelp();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void showTileHelp() {
        tileAnswered = true;
        if (tileHelp != null && tileHelp.getParent() != null) { tileHelp.animate().scaleX(1.03f).scaleY(1.03f).setDuration(120).withEndAction(() -> tileHelp.animate().scaleX(1).scaleY(1).setDuration(260).start()).start(); return; }
        tileHelp = new LinearLayout(this);
        tileHelp.setOrientation(LinearLayout.VERTICAL);
        tileHelp.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = Ui.grad(this, 0x29C79A3E, 0x08FFFFFF, 20, GradientDrawable.Orientation.TL_BR);
        bg.setStroke(dp(1), 0x88C79A3E);
        tileHelp.setBackground(bg);
        tileHelp.addView(Ui.text(this, "هاتفك لا يسمح بالإضافة من التطبيق، أضفه يدويًا:", 14, Ui.bold, Ui.GOLD1));
        String[] st = {"اسحب لوحة الإعدادات السريعة للأسفل بالكامل", "اضغط زر التعديل ✎", "ابحث عن «إدارة» واسحبه إلى اللوحة"};
        for (int i = 0; i < st.length; i++) {
            TextView t = Ui.text(this, (i + 1) + "   " + st[i], 13, Ui.reg, Ui.TEXT);
            t.setPadding(0, dp(10), 0, 0);
            t.setAlpha(0); t.setTranslationX(-dp(20));
            t.animate().alpha(1).translationX(0).setStartDelay(150L + i * 140L).setDuration(400).start();
            tileHelp.addView(t);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        shortcutRow.addView(tileHelp, lp);
        tileHelp.setAlpha(0); tileHelp.setScaleY(0.9f);
        tileHelp.animate().alpha(1).scaleY(1).setDuration(380).setInterpolator(new OvershootInterpolator(2)).start();
    }

    private void buildReport() {
        if (reportBox == null) return;
        reportBox.removeAllViews();
        Lines.setAutoOff(this, null);
        String r = Diag.read(this);
        if (r == null) return;
        View c = chip("مشاركة تقرير آخر محاولة فاشلة", true, v -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r);
            startActivity(Intent.createChooser(i, "مشاركة التقرير"));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.topMargin = dp(16);
        reportBox.addView(c, lp);
    }

    private View numbersEntry() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = Ui.grad(this, 0x24C79A3E, 0x06FFFFFF, 22, GradientDrawable.Orientation.RIGHT_LEFT);
        bg.setStroke(dp(1), 0x66C79A3E);
        c.setBackground(bg);
        TextView ic = Ui.text(this, "⧉", 24, Ui.bold, Ui.GOLD1);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.round(this, 0x22C79A3E, 0x66C79A3E, 1, 14));
        c.addView(ic, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        t.addView(Ui.text(this, "أرقامي", 16, Ui.bold, Ui.GOLD1));
        TextView s = Ui.text(this, "عرض ونسخ أرقام كل خطوطك، واحدًا واحدًا أو جميعها", 12, Ui.reg, Ui.MUTED);
        s.setPadding(0, dp(4), 0, 0);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(Ui.text(this, "‹", 26, Ui.bold, Ui.GOLD2));
        press(c);
        c.setOnClickListener(v -> { Ui.buzz(this, false); startActivity(new Intent(this, NumbersActivity.class)); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(18);
        c.setLayoutParams(lp);
        return c;
    }

    private View cardsEntry() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = Ui.grad(this, 0x24C79A3E, 0x06FFFFFF, 22, GradientDrawable.Orientation.RIGHT_LEFT);
        bg.setStroke(dp(1), 0x66C79A3E);
        c.setBackground(bg);
        c.addView(new SimIcon(this, true, true), new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        t.addView(Ui.text(this, "بطاقاتي", 16, Ui.bold, Ui.GOLD1));
        TextView s = Ui.text(this, "كل الشرائح وeSIM في هاتفك، المفعّلة والموقوفة", 12, Ui.reg, Ui.MUTED);
        s.setPadding(0, dp(4), 0, 0);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(Ui.text(this, "‹", 26, Ui.bold, Ui.GOLD2));
        press(c);
        c.setOnClickListener(v -> { Ui.buzz(this, false); startActivity(new Intent(this, CardsActivity.class)); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(18);
        c.setLayoutParams(lp);
        return c;
    }

    // ===== حركات =====

    private void enter() {
        for (int i = 0; i < linesCol.getChildCount(); i++) {
            View v = linesCol.getChildAt(i);
            v.setAlpha(0);
            v.setTranslationY(dp(26));
            v.animate().alpha(1).translationY(0).setStartDelay(70L * i).setDuration(520)
                    .setInterpolator(new DecelerateInterpolator(2)).start();
        }
    }

    private void spin(View v) {
        v.animate().rotationBy(360).setDuration(600).start();
        list.setAlpha(0.3f);
        list.animate().alpha(1).setDuration(450).start();
    }

    static void press(View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN)
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(110).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1).scaleY(1).setInterpolator(new OvershootInterpolator(3)).setDuration(320).start();
            return false;
        });
    }

    // ===== عناصر مرسومة =====

    /** أعمدة الإشارة الحيّة في تبويب المراقبة. level -1 = موقوف. */
    static final class Bars extends View {
        private final int level;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bars(Context c, int level) { super(c); this.level = level; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), bw = w * 0.17f, gap = w * 0.1f;
            float x = 0;
            for (int i = 0; i < 4; i++) {
                float hh = h * (0.4f + i * 0.2f);
                boolean lit = level > i;
                p.setColor(level < 0 ? Ui.OFF : lit ? Ui.GREEN : 0x33FFFFFF);
                cv.drawRoundRect(new RectF(x, h - hh, x + bw, h), bw * 0.3f, bw * 0.3f, p);
                x += bw + gap;
            }
        }
    }

    static final class BgView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long born = SystemClock.uptimeMillis();
        BgView(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), t = (SystemClock.uptimeMillis() - born) / 1000f;
            p.setShader(new RadialGradient(w * 0.85f, 0, Math.max(w, h) * 0.9f, new int[]{Ui.NAVY2, Ui.NAVY, Ui.BG}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p);
            float ox = w * 0.1f + (float) Math.sin(t / 3.5) * w * 0.12f, oy = h * 0.05f + (float) Math.cos(t / 4.2) * h * 0.05f, r = w * 0.75f;
            p.setShader(new RadialGradient(ox, oy, r, 0x38C79A3E, 0x00C79A3E, Shader.TileMode.CLAMP));
            cv.drawCircle(ox, oy, r, p);
            float bx = w * 0.9f + (float) Math.cos(t / 5) * w * 0.1f, by = h * 0.85f;
            p.setShader(new RadialGradient(bx, by, w * 0.6f, 0x221D4F8F, 0x001D4F8F, Shader.TileMode.CLAMP));
            cv.drawCircle(bx, by, w * 0.6f, p);
            p.setShader(null);
            postInvalidateOnAnimation();
        }
    }

    static final class GoldTitle extends Txt {
        private final long born = SystemClock.uptimeMillis();
        private final Matrix m = new Matrix();
        private LinearGradient g;
        GoldTitle(Context c, String s) {
            super(c);
            setText(s);
            setTextSize(30);
            setTypeface(Ui.bold);
            setPadding(Ui.dpi(c, 4), Ui.dpi(c, 6), Ui.dpi(c, 4), Ui.dpi(c, 4));
        }
        @Override protected void onDraw(Canvas cv) {
            float w = Math.max(1, getWidth());
            if (g == null) g = new LinearGradient(0, 0, w * 0.6f, 0, new int[]{Ui.GOLD1, Ui.GOLD2, Ui.GOLD1}, null, Shader.TileMode.MIRROR);
            float t = (SystemClock.uptimeMillis() - born) / 1000f;
            m.setTranslate(-t * w * 0.25f, 0);
            g.setLocalMatrix(m);
            getPaint().setShader(g);
            super.onDraw(cv);
            postInvalidateOnAnimation();
        }
    }

    static final class SimIcon extends View {
        private final boolean sel, on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        SimIcon(Context c, boolean sel, boolean on) { super(c); this.sel = sel; this.on = on; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = Ui.dp(getContext(), 15);
            RectF box = new RectF(0, 0, w, h);
            if (sel) p.setShader(new LinearGradient(0, 0, w, h, Ui.GOLD1, Ui.GOLD3, Shader.TileMode.CLAMP));
            else { p.setShader(null); p.setColor(0xFF111827); }
            cv.drawRoundRect(box, r, r, p);
            p.setShader(null);
            if (!sel) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(getContext(), 1)); p.setColor(Ui.LINE);
                cv.drawRoundRect(box, r, r, p); p.setStyle(Paint.Style.FILL);
            }
            Path s = Ui.sim(w / 2, h / 2, w * 0.38f, h * 0.5f);
            p.setColor(sel ? Ui.INK : (on ? Ui.GOLD2 : Ui.OFF));
            cv.drawPath(s, p);
            Ui.chip(cv, w / 2, h / 2 + h * 0.05f, w * 0.18f, h * 0.15f, sel ? Ui.GOLD2 : 0xFF111827, sel ? Ui.INK : 0x00000000);
        }
    }

    static final class Dot extends View {
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long born = SystemClock.uptimeMillis();
        Dot(Context c, boolean on) { super(c); this.on = on; }
        @Override protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Ui.dp(getContext(), 4.5f);
            if (on) {
                float k = ((SystemClock.uptimeMillis() - born) % 1800) / 1800f;
                p.setColor(Ui.GREEN);
                p.setAlpha((int) (120 * (1 - k)));
                cv.drawCircle(cx, cy, r + r * 1.6f * k, p);
                p.setAlpha(255);
                postInvalidateOnAnimation();
            } else p.setColor(Ui.OFF);
            cv.drawCircle(cx, cy, r, p);
        }
    }

    static final class BigButton extends View {
        private boolean lock = true;
        private String title = "", sub = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final long born = SystemClock.uptimeMillis();
        private float swap = 1;
        BigButton(Context c) {
            super(c);
            setClickable(true);
            press(this);
        }
        void set(boolean l, String t, String s) {
            if (l != lock) {
                ValueAnimator a = ValueAnimator.ofFloat(0, 1);
                a.setDuration(500);
                a.addUpdateListener(x -> { swap = (float) x.getAnimatedValue(); invalidate(); });
                a.start();
            }
            lock = l; title = t; sub = s; invalidate();
        }
        @Override protected void onDraw(Canvas cv) {
            Context c = getContext();
            float w = getWidth(), h = getHeight(), r = Ui.dp(c, 28), t = (SystemClock.uptimeMillis() - born) / 1000f;
            RectF box = new RectF(0, 0, w, h);
            int a1 = lock ? 0xFF4A0F1B : 0xFF3A2A0C, a2 = lock ? 0xFF16050A : 0xFF120D04;
            p.setShader(new LinearGradient(0, 0, w * 0.4f, h, a1, a2, Shader.TileMode.CLAMP));
            cv.drawRoundRect(box, r, r, p);
            float gx = w * (0.5f + 0.35f * (float) Math.sin(t * 0.8));
            p.setShader(new RadialGradient(gx, 0, w * 0.5f, lock ? 0x30FF5A6E : 0x30F7E3A6, 0x00000000, Shader.TileMode.CLAMP));
            cv.drawRoundRect(box, r, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(c, 1.2f));
            p.setColor(lock ? 0xFF7A2232 : 0xFF7A5617);
            cv.drawRoundRect(new RectF(1, 1, w - 1, h - 1), r, r, p);
            p.setStyle(Paint.Style.FILL);
            // الزر أقصر من قبل (104 بدل 160): الدائرة والكتابة يتناسبوا مع طوله
            float f = Math.min(1f, h / Ui.dp(c, 160));
            float cx = w / 2, cy = h * (f < 0.9f ? 0.33f : 0.38f), ir = Ui.dp(c, 32) * Math.max(0.62f, f) * (0.85f + 0.15f * swap);
            float k = (t % 2f) / 2f;
            p.setColor(lock ? Ui.RED1 : Ui.GOLD2);
            p.setAlpha((int) (110 * (1 - k)));
            cv.drawCircle(cx, cy, ir + Ui.dp(c, 22) * f * k, p);
            p.setAlpha(255);
            p.setShader(new RadialGradient(cx - ir * 0.3f, cy - ir * 0.3f, ir * 1.4f,
                    lock ? new int[]{0xFFFF8796, 0xFFA3182C} : new int[]{Ui.GOLD1, Ui.GOLD3}, null, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, ir, p);
            p.setShader(null);
            if (lock) Ui.power(cv, cx, cy + ir * 0.06f, ir * 0.42f, 0xFFFFFFFF, Ui.dp(c, 3));
            else Ui.bars(cv, cx, cy, ir * 0.42f, Ui.INK);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(Ui.bold);
            tp.setTextSize(Ui.dp(c, f < 0.9f ? 17 : 18));
            tp.setColor(Ui.TEXT);
            float ty = f < 0.9f ? h * 0.72f : h * 0.74f;
            cv.drawText(android.text.TextUtils.ellipsize(title, tp, w * 0.9f, android.text.TextUtils.TruncateAt.END).toString(), cx, ty, tp);
            tp.setTypeface(Ui.reg);
            tp.setTextSize(Ui.dp(c, f < 0.9f ? 12 : 13));
            tp.setColor(lock ? 0xFFD9A3AB : 0xFFCDB07A);
            cv.drawText(sub, cx, ty + Ui.dp(c, f < 0.9f ? 17 : 24), tp);
            postInvalidateOnAnimation();
        }
    }
}
