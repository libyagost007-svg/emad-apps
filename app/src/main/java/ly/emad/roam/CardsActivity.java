package ly.emad.roam;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.view.Gravity;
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

/** «بطاقاتي»: كل الشرائح وeSIM في الهاتف، المفعّلة والموقوفة. */
public class CardsActivity extends Activity {
    private LinearLayout col, body;
    private TextView sNum, sOn, sEsim, scanned;
    private String open;
    private boolean entered;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(24), dp(16), dp(40));
        sv.addView(col);
        root.addView(sv);
        setContentView(root);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView backBtn = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD2);
        backBtn.setPadding(dp(6), 0, dp(12), dp(4));
        backBtn.setOnClickListener(v -> finish());
        top.addView(backBtn);
        top.addView(new MainActivity.GoldTitle(this, "بطاقاتي"), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);
        TextView sub = Ui.text(this, "كل الشرائح وeSIM في هاتفك", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(dp(6), dp(6), dp(6), dp(16));
        col.addView(sub);

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        sNum = stat(stats, "بطاقات");
        sOn = stat(stats, "مفعّلة");
        sEsim = stat(stats, "eSIM");
        col.addView(stats);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);

        TextView scan = Ui.text(this, "⟳  تحديث القائمة من الإعدادات", 14, Ui.bold, Ui.INK);
        scan.setGravity(Gravity.CENTER);
        scan.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.LEFT_RIGHT));
        MainActivity.press(scan);
        scan.setOnClickListener(v -> doScan());
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(54));
        sl.topMargin = dp(18);
        col.addView(scan, sl);
        scanned = Ui.text(this, "", 12, Ui.reg, 0xFF5D6A87);
        scanned.setGravity(Gravity.CENTER);
        scanned.setPadding(0, dp(10), 0, 0);
        col.addView(scanned);
        TextView note = Ui.text(this, "أندرويد لا يُظهر البطاقات الموقوفة للتطبيقات، لذلك يقرأها «حارس التجوال» من صفحة الشرائح في الإعدادات تحت واجهته.", 12, Ui.reg, 0xFF5D6A87);
        note.setPadding(dp(6), dp(16), dp(6), 0);
        col.addView(note);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (Lines.scannedAt(this) == 0 && GuardService.self != null && !getIntent().getBooleanExtra("auto", false)) {
            getIntent().putExtra("auto", true);
            col.postDelayed(this::doScan, 700);
        }
    }

    private void doScan() {
        Ui.buzz(this, true);
        GuardService g = GuardService.self;
        if (g == null || !GuardService.enabled(this)) {
            Toast.makeText(this, "فعّل «حارس التجوال» في إمكانية الوصول أولًا", Toast.LENGTH_LONG).show();
            return;
        }
        g.scan(CardsActivity.class);
    }

    private TextView stat(LinearLayout row, String label) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(0, dp(10), 0, dp(10));
        c.setBackground(Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 16));
        TextView n = Ui.text(this, "0", 24, Ui.bold, Ui.GOLD1);
        n.setGravity(Gravity.CENTER);
        c.addView(n);
        TextView l = Ui.text(this, label, 11, Ui.reg, Ui.MUTED);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(4), 0, 0);
        c.addView(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(8));
        row.addView(c, lp);
        return n;
    }

    private void refresh() {
        List<Lines.Line> ls = Lines.load(this);
        int on = 0, es = 0;
        List<Lines.Line> phys = new ArrayList<>(), esim = new ArrayList<>(), other = new ArrayList<>();
        for (Lines.Line l : ls) {
            if (l.on()) on++;
            if (l.esim || l.section == 1) { es++; esim.add(l); }
            else if (l.section == 0 || l.slot >= 0) phys.add(l);
            else other.add(l);
        }
        count(sNum, ls.size()); count(sOn, on); count(sEsim, es);
        long at = Lines.scannedAt(this);
        scanned.setText(at == 0 ? "لم تُقرأ البطاقات من الإعدادات بعد" :
                "آخر قراءة: " + android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), 60000));

        body.removeAllViews();
        int d = 0;
        d = section("الشرائح الفعلية", phys, d);
        d = section("بطاقات eSIM", esim, d);
        section("بطاقات أخرى", other, d);
        if (ls.isEmpty()) {
            TextView e = Ui.text(this, "لا توجد بطاقات بعد. اضغط «تحديث القائمة من الإعدادات».", 14, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(10), dp(30), dp(10), dp(30));
            body.addView(e);
        }
        if (!entered) {
            entered = true;
            for (int i = 0; i < col.getChildCount(); i++) {
                View v = col.getChildAt(i);
                v.setAlpha(0); v.setTranslationY(dp(22));
                v.animate().alpha(1).translationY(0).setStartDelay(60L * i).setDuration(480).setInterpolator(new DecelerateInterpolator(2)).start();
            }
        }
    }

    private void count(TextView t, int to) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(0, to);
        a.setDuration(700);
        a.addUpdateListener(x -> t.setText(String.valueOf(x.getAnimatedValue())));
        a.start();
    }

    private int section(String title, List<Lines.Line> ls, int delay) {
        if (ls.isEmpty()) return delay;
        TextView h = Ui.text(this, title, 13, Ui.med, Ui.LABEL);
        h.setPadding(dp(6), dp(20), dp(6), dp(10));
        body.addView(h);
        for (Lines.Line l : ls) {
            View c = card(l);
            body.addView(c);
            c.setAlpha(0); c.setTranslationY(dp(18));
            c.animate().alpha(1).translationY(0).setStartDelay(80L * delay++).setDuration(450).setInterpolator(new DecelerateInterpolator(2)).start();
        }
        return delay;
    }

    private static final int[][] TONES = {
            {0xFF3DDC97, 0xFF0F6E56}, {0xFF85B7EB, 0xFF185FA5}, {0xFFB9A8F5, 0xFF534AB7},
            {0xFFFF9A4D, 0xFF9B3D0B}, {0xFFF4A3C0, 0xFF993556}, {0xFFF7E3A6, 0xFFA8772A}};

    private View card(Lines.Line l) {
        boolean isOpen = l.name.equals(open), on = l.on();
        String tgt = Lines.target(this);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg;
        if (isOpen) { bg = Ui.grad(this, 0x29C79A3E, 0x08FFFFFF, 22, GradientDrawable.Orientation.TL_BR); bg.setStroke(dp(1.2f), Ui.GOLD2); }
        else bg = Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 22);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int[] tone = TONES[Math.abs(l.name.hashCode()) % TONES.length];
        row.addView(new Chip(this, tone[0], tone[1], on), new LinearLayout.LayoutParams(dp(40), dp(50)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        LinearLayout nm = new LinearLayout(this);
        nm.setGravity(Gravity.CENTER_VERTICAL);
        nm.addView(Ui.text(this, l.name, 16, Ui.bold, Ui.TEXT));
        if (l.roaming) nm.addView(tag("تجوال", 0xFF3B2A0C, 0xFFF0C56A));
        if (l.name.equals(tgt)) nm.addView(tag("المستهدف", 0x26C79A3E, Ui.GOLD1));
        t.addView(nm);
        String who = !l.carrier.isEmpty() && !l.carrier.equals(l.name) ? l.carrier : (l.sub.isEmpty() ? "" : l.sub.split(" · ")[0]);
        TextView s = Ui.text(this, (who.isEmpty() ? "" : who + " · ") + (on ? "مفعّل" : "موقوف"), 12, Ui.reg, Ui.MUTED);
        s.setPadding(0, dp(4), 0, 0);
        t.addView(s);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new MainActivity.Dot(this, on), new LinearLayout.LayoutParams(dp(14), dp(14)));
        c.addView(row);

        if (isOpen) {
            LinearLayout g = new LinearLayout(this);
            g.setOrientation(LinearLayout.VERTICAL);
            g.setPadding(0, dp(12), 0, 0);
            LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
            kv(r1, "الشبكة", on && !l.network.isEmpty() ? l.network : "—");
            kv(r1, "الإشارة", on && l.signal >= 0 ? new String[]{"لا توجد", "ضعيفة", "متوسطة", "جيدة", "ممتازة"}[Math.min(4, l.signal)] : "—");
            kv(r2, "التجوال", on ? (l.roaming ? "نعم" : "لا") : "—");
            List<String> use = new ArrayList<>();
            if (l.voice) use.add("مكالمات"); if (l.sms) use.add("رسائل"); if (l.data) use.add("بيانات");
            kv(r2, "الاستخدام", use.isEmpty() ? "—" : android.text.TextUtils.join(" · ", use));
            g.addView(r1);
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(-1, -2);
            p2.topMargin = dp(8);
            g.addView(r2, p2);
            if (!l.sub.isEmpty()) {
                TextView extra = Ui.text(this, l.sub, 12, Ui.reg, 0xFF6F7C99);
                extra.setPadding(dp(4), dp(10), dp(4), 0);
                g.addView(extra);
            }
            LinearLayout acts = new LinearLayout(this);
            LinearLayout.LayoutParams pa = new LinearLayout.LayoutParams(-1, dp(42));
            pa.topMargin = dp(12);
            acts.addView(btn(on ? "قفل" : "تفعيل", on ? 1 : 0, v -> toggle(l)), w(true));
            acts.addView(btn("اختصار", 2, v -> pin(l)), w(false));
            acts.addView(btn(l.name.equals(tgt) ? "مستهدف ✓" : "استهداف", 2, v -> {
                Lines.setTarget(this, l.name); Ui.buzz(this, false); refresh();
            }), w(false));
            acts.addView(btn("نسخ الرقم", 2, v -> copy(l)), w(false));
            g.addView(acts, pa);
            c.addView(g);
            g.setAlpha(0); g.setTranslationY(-dp(8));
            g.animate().alpha(1).translationY(0).setDuration(320).start();
        }

        MainActivity.press(c);
        c.setOnClickListener(v -> {
            Ui.buzz(this, false);
            open = l.name.equals(open) ? null : l.name;
            entered = true;
            rebuildBody();
        });
        return c;
    }

    private void rebuildBody() {
        List<Lines.Line> ls = Lines.load(this);
        List<Lines.Line> phys = new ArrayList<>(), esim = new ArrayList<>(), other = new ArrayList<>();
        for (Lines.Line l : ls) {
            if (l.esim || l.section == 1) esim.add(l);
            else if (l.section == 0 || l.slot >= 0) phys.add(l);
            else other.add(l);
        }
        body.removeAllViews();
        addPlain("الشرائح الفعلية", phys);
        addPlain("بطاقات eSIM", esim);
        addPlain("بطاقات أخرى", other);
    }

    private void addPlain(String title, List<Lines.Line> ls) {
        if (ls.isEmpty()) return;
        TextView h = Ui.text(this, title, 13, Ui.med, Ui.LABEL);
        h.setPadding(dp(6), dp(20), dp(6), dp(10));
        body.addView(h);
        for (Lines.Line l : ls) body.addView(card(l));
    }

    private LinearLayout.LayoutParams w(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        if (!first) lp.setMarginStart(dp(6));
        return lp;
    }

    private void kv(LinearLayout row, String k, String v) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(10), dp(8), dp(10), dp(8));
        c.setBackground(Ui.round(this, 0x40000000, 0, 0, 12));
        c.addView(Ui.text(this, k, 11, Ui.reg, Ui.MUTED));
        TextView tv = Ui.text(this, v, 13, Ui.med, Ui.TEXT);
        tv.setPadding(0, dp(3), 0, 0);
        c.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(8));
        row.addView(c, lp);
    }

    /** kind: 0 ذهبي، 1 أحمر، 2 عادي */
    private TextView btn(String s, int kind, View.OnClickListener go) {
        TextView b = Ui.text(this, s, 12, Ui.bold, kind == 0 ? Ui.INK : kind == 1 ? 0xFFFFB3BD : 0xFFCDBB92);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        if (kind == 0) b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.LEFT_RIGHT));
        else if (kind == 1) b.setBackground(Ui.round(this, 0x24FF5A6E, 0x66FF5A6E, 1, 14));
        else b.setBackground(Ui.round(this, 0x0DFFFFFF, 0x14FFFFFF, 1, 14));
        MainActivity.press(b);
        b.setOnClickListener(v -> { Ui.buzz(this, false); go.onClick(v); });
        return b;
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

    private void toggle(Lines.Line l) {
        GuardService g = GuardService.self;
        if (g == null || !GuardService.enabled(this)) {
            Toast.makeText(this, "فعّل «حارس التجوال» في إمكانية الوصول أولًا", Toast.LENGTH_LONG).show();
            return;
        }
        final int opn = l.on() ? GuardService.LOCK : GuardService.UNLOCK;
        g.run(l.name, opn, CardsActivity.class, true);
        final android.content.Context c = this;
        new android.os.Handler(getMainLooper()).postDelayed(() -> GuardService.openSettingsFrom(c), 220);
    }

    private void pin(Lines.Line l) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "الشاشة الرئيسية لا تدعم الاختصارات", Toast.LENGTH_LONG).show();
            return;
        }
        boolean lock = l.on();
        Intent i = new Intent("ly.emad.roam.RUN").setClass(this, ActionActivity.class)
                .putExtra("target", l.name).putExtra("op", lock ? GuardService.LOCK : GuardService.UNLOCK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        sm.requestPinShortcut(new ShortcutInfo.Builder(this, (lock ? "lock_" : "unlock_") + Math.abs(l.name.hashCode()))
                .setShortLabel((lock ? "قفل " : "تفعيل ") + l.name)
                .setIcon(Icon.createWithAdaptiveBitmap(Ui.shortcutIcon(lock)))
                .setIntent(i).build(), null);
    }

    private void copy(Lines.Line l) {
        String n = !l.number.isEmpty() ? l.number : (l.name.replaceAll("[^0-9+]", "").length() >= 6 ? l.name.replaceAll("[^0-9+]", "") : "");
        if (n.isEmpty()) { Toast.makeText(this, "رقم هذه البطاقة غير معروف للهاتف", Toast.LENGTH_SHORT).show(); return; }
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("رقم", n));
        Toast.makeText(this, "نُسخ " + n, Toast.LENGTH_SHORT).show();
    }

    /** شريحة ملونة صغيرة. */
    static final class Chip extends View {
        private final int c1, c2;
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Chip(Context c, int c1, int c2, boolean on) { super(c); this.c1 = c1; this.c2 = c2; this.on = on; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            int a = on ? c1 : 0xFF4A4F5E, b = on ? c2 : 0xFF22252E;
            p.setShader(new android.graphics.LinearGradient(0, 0, w, h, a, b, android.graphics.Shader.TileMode.CLAMP));
            cv.drawPath(Ui.sim(w / 2, h / 2, w * 0.92f, h * 0.94f), p);
            p.setShader(null);
            Ui.chip(cv, w / 2, h * 0.56f, w * 0.44f, h * 0.28f, 0xD91A1307, 0x55FFFFFF);
        }
    }
}
