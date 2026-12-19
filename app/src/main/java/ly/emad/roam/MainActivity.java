package ly.emad.roam;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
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
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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
    private LinearLayout col, setupBox, list, shortcutRow;
    private BigButton big;
    private String target;
    private List<Lines.Line> lines = new ArrayList<>();
    private boolean firstShow = true, asked;
    static final String[] PERMS = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS};
    private LinearLayout tileHelp, reportBox;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new BgView(this));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(30), dp(18), dp(40));
        sv.addView(col);
        root.addView(sv);
        setContentView(root);

        col.addView(new GoldTitle(this, "حارس التجوال"));
        TextView sub = Ui.text(this, "اقفل خط التجوال أو فعّله بلمسة واحدة", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(dp(4), dp(6), dp(4), dp(22));
        col.addView(sub);

        setupBox = new LinearLayout(this);
        setupBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(setupBox);
        col.addView(cardsEntry());

        LinearLayout lbl = new LinearLayout(this);
        lbl.setOrientation(LinearLayout.HORIZONTAL);
        lbl.setGravity(Gravity.CENTER_VERTICAL);
        lbl.setPadding(dp(6), dp(6), dp(6), dp(10));
        TextView l1 = Ui.text(this, "الخطوط في هاتفك", 13, Ui.med, Ui.LABEL);
        lbl.addView(l1, new LinearLayout.LayoutParams(0, -2, 1));
        TextView l2 = Ui.text(this, "تحديث", 13, Ui.med, Ui.GOLD2);
        l2.setPadding(dp(10), dp(4), dp(10), dp(4));
        l2.setOnClickListener(v -> { Ui.buzz(this, false); spin(v); refresh(); });
        lbl.addView(l2);
        col.addView(lbl);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);

        big = new BigButton(this);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(168));
        bl.topMargin = dp(14);
        col.addView(big, bl);
        big.setOnClickListener(v -> act());
        reportBox = new LinearLayout(this);
        reportBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(reportBox);

        TextView sc = Ui.text(this, "الاختصارات", 13, Ui.med, Ui.LABEL);
        sc.setPadding(dp(6), dp(26), dp(6), dp(10));
        col.addView(sc);
        shortcutRow = new LinearLayout(this);
        shortcutRow.setOrientation(LinearLayout.VERTICAL);
        col.addView(shortcutRow);

        TextView note = Ui.text(this, "يعمل التطبيق بفتح صفحة الشريحة في الإعدادات تحت واجهته وضغط المفتاح نيابة عنك، فلا ترى إلا هذه الواجهة.", 12, Ui.reg, 0xFF5D6A87);
        note.setPadding(dp(6), dp(22), dp(6), 0);
        col.addView(note);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Lines.canRead(this) && !asked) { asked = true; requestPermissions(PERMS, 1); }
        refresh();
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { refresh(); }

    private void refresh() {
        lines = Lines.load(this);
        target = Lines.target(this, lines);
        buildSetup();
        buildList();
        updateBig();
        buildShortcuts();
        updateDynamicShortcuts();
        buildReport();
        if (firstShow) { firstShow = false; enter(); }
    }

    // ===== الإعداد لأول مرة =====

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
        card.addView(step(3, "تفعيل «حارس التجوال» في إمكانية الوصول", "إمكانية الوصول ← التطبيقات المثبتة ← حارس التجوال", svc,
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

    // ===== قائمة الخطوط =====

    private void buildList() {
        list.removeAllViews();
        if (lines.isEmpty()) {
            TextView e = Ui.text(this, Lines.canRead(this) ? "لا توجد خطوط مفعّلة الآن" : "اسمح بقراءة الخطوط لعرضها", 14, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(24), 0, dp(24));
            e.setBackground(Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 20));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (Lines.Line l : lines) list.addView(lineCard(l));
    }

    private View lineCard(Lines.Line l) {
        boolean sel = l.name.equals(target);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable bg;
        if (sel) {
            bg = Ui.grad(this, 0x2EC79A3E, 0x08FFFFFF, 22, GradientDrawable.Orientation.TL_BR);
            bg.setStroke(dp(1.3f), Ui.GOLD2);
        } else bg = Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 22);
        c.setBackground(bg);
        c.setElevation(sel ? dp(6) : 0);

        c.addView(new SimIcon(this, sel, l.on()), new LinearLayout.LayoutParams(dp(46), dp(46)));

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
        s.setPadding(0, dp(4), 0, 0);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));

        View dot = new Dot(this, l.on());
        c.addView(dot, new LinearLayout.LayoutParams(dp(14), dp(14)));

        press(c);
        c.setOnClickListener(v -> {
            Ui.buzz(this, false);
            Lines.setTarget(this, l.name);
            target = l.name;
            buildList();
            updateBig();
            buildShortcuts();
            updateDynamicShortcuts();
            View nv = list.getChildAt(lines.indexOf(l));
            if (nv != null) { nv.setScaleX(0.96f); nv.setScaleY(0.96f); nv.animate().scaleX(1).scaleY(1).setDuration(380).setInterpolator(new OvershootInterpolator(3)).start(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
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
        Lines.Line l = current();
        if (l == null) { big.set(true, "اختر خطًا", "من القائمة بالأعلى"); return; }
        if (l.on()) big.set(true, "قفل " + l.name, l.roaming ? "الخط في تجوال الآن" : "بلمسة واحدة");
        else big.set(false, "تفعيل " + l.name, "الخط موقوف حاليًا");
    }

    private void act() {
        Lines.Line l = current();
        if (l == null) return;
        Ui.buzz(this, true);
        GuardService g = GuardService.self;
        if (g == null || !GuardService.enabled(this)) {
            Toast.makeText(this, "فعّل «حارس التجوال» في إمكانية الوصول أولًا", Toast.LENGTH_LONG).show();
            setupBox.animate().translationX(dp(10)).setDuration(60).withEndAction(() ->
                    setupBox.animate().translationX(0).setInterpolator(new OvershootInterpolator(8)).setDuration(400).start()).start();
            return;
        }
        g.run(l.name, l.on() ? GuardService.LOCK : GuardService.UNLOCK, MainActivity.class);
    }

    // ===== الاختصارات =====

    private void buildShortcuts() {
        shortcutRow.removeAllViews();
        Lines.Line l = current();
        if (l == null) return;
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(chip("اختصار قفل " + l.name, true, v -> pin(l.name, true)), new LinearLayout.LayoutParams(0, dp(52), 1));
        View sp = new View(this);
        r1.addView(sp, new LinearLayout.LayoutParams(dp(10), 1));
        r1.addView(chip("اختصار تفعيل " + l.name, false, v -> pin(l.name, false)), new LinearLayout.LayoutParams(0, dp(52), 1));
        shortcutRow.addView(r1);
        {
            View t = chip("إضافة مربع للوحة الإعدادات السريعة", false, v -> addTile());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
            lp.topMargin = dp(10);
            shortcutRow.addView(t, lp);
        }
    }

    private View chip(String s, boolean red, View.OnClickListener go) {
        TextView t = Ui.text(this, s, 13, Ui.med, red ? 0xFFFFB3BD : Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable bg = Ui.round(this, red ? 0x1FFF5A6E : 0x1FC79A3E, red ? 0x66FF5A6E : 0x66C79A3E, 1, 18);
        t.setBackground(bg);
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
        // بعض الواجهات لا ترد أبدًا
        col.postDelayed(() -> { if (!tileAnswered) showTileHelp(); }, 2500);
    }

    private void tileResult(int r) {
        tileAnswered = true;
        if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) toast("أُضيف المربع إلى لوحة الإعدادات السريعة");
        else if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) toast("المربع موجود أصلًا في لوحة الإعدادات السريعة");
        else if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) toast("لم يُضف المربع");
        else showTileHelp();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    /** خطوات الإضافة اليدوية حين يرفض النظام الإضافة من داخل التطبيق. */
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
        String[] st = {"اسحب لوحة الإعدادات السريعة للأسفل بالكامل", "اضغط زر التعديل ✎", "ابحث عن «حارس التجوال» واسحبه إلى اللوحة"};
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

    /** مشاركة تقرير آخر محاولة فاشلة. */
    private void buildReport() {
        reportBox.removeAllViews();
        String r = Diag.read(this);
        if (r == null) return;
        View c = chip("مشاركة تقرير آخر محاولة فاشلة", true, v -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r);
            startActivity(Intent.createChooser(i, "مشاركة التقرير"));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.topMargin = dp(12);
        reportBox.addView(c, lp);
    }

    /** زر «بطاقاتي». */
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
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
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

    /** الخلفية: تدرّج كحلي وكرة ذهبية تطفو ببطء. */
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

    /** العنوان بتدرّج ذهبي يلمع. */
    static final class GoldTitle extends TextView {
        private final long born = SystemClock.uptimeMillis();
        private final Matrix m = new Matrix();
        private LinearGradient g;
        GoldTitle(Context c, String s) {
            super(c);
            setText(s);
            setTextSize(32);
            setTypeface(Ui.bold);
            setIncludeFontPadding(false);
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

    /** أيقونة الشريحة في بطاقة الخط. */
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

    /** نقطة الحالة الخضراء النابضة. */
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

    /** الزر الكبير مع حلقة نابضة. */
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

            float cx = w / 2, cy = h * 0.38f, ir = Ui.dp(c, 32) * (0.85f + 0.15f * swap);
            float k = (t % 2f) / 2f;
            p.setColor(lock ? Ui.RED1 : Ui.GOLD2);
            p.setAlpha((int) (110 * (1 - k)));
            cv.drawCircle(cx, cy, ir + Ui.dp(c, 22) * k, p);
            p.setAlpha(255);
            p.setShader(new RadialGradient(cx - ir * 0.3f, cy - ir * 0.3f, ir * 1.4f,
                    lock ? new int[]{0xFFFF8796, 0xFFA3182C} : new int[]{Ui.GOLD1, Ui.GOLD3}, null, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, ir, p);
            p.setShader(null);
            if (lock) Ui.power(cv, cx, cy + ir * 0.06f, ir * 0.42f, 0xFFFFFFFF, Ui.dp(c, 3));
            else Ui.bars(cv, cx, cy, ir * 0.42f, Ui.INK);

            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(Ui.bold);
            tp.setTextSize(Ui.dp(c, 18));
            tp.setColor(Ui.TEXT);
            cv.drawText(android.text.TextUtils.ellipsize(title, tp, w * 0.9f, android.text.TextUtils.TruncateAt.END).toString(), cx, h * 0.74f, tp);
            tp.setTypeface(Ui.reg);
            tp.setTextSize(Ui.dp(c, 13));
            tp.setColor(lock ? 0xFFD9A3AB : 0xFFCDB07A);
            cv.drawText(sub, cx, h * 0.74f + Ui.dp(c, 24), tp);
            postInvalidateOnAnimation();
        }
    }
}
