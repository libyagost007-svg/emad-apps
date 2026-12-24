package ly.emad.roam;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/** «باقتي» داخل تبويب «البيانات»: البيانات فوق، والأزرار تحت في متناول الإبهام. */
final class BaqaUi {
    private BaqaUi() { }

    static final int AMBER = 0xFFFFC15A;
    static final String[] PERIODS = {"اليوم", "الأسبوع", "الشهر"};

    static int dp(Context c, float v) { return Ui.dpi(c, v); }

    // ===== البيانات =====

    static final class LineRow {
        int sub; String name, sub2; long used, limit; boolean data, off; int pct = 80;
    }

    static final class Data {
        int period; long from, to;
        long total, wifi;
        boolean estimated;
        final List<LineRow> lines = new ArrayList<>();
        final List<BaqaStats.AppRow> top = new ArrayList<>();
        BaqaCheck.State hit;
        int dataSub = -1;
    }

    static long periodStart(int period, long now, int startDay, TimeZone tz) {
        if (period == 1) return BaqaLogic.weekStart(now, tz);
        if (period == 2) return BaqaLogic.monthStart(now, startDay, tz);
        return BaqaLogic.dayStart(now, tz);
    }

    /** يحسب كل اللي يطلع في التبويب (في خيط خلفي: أسئلة لأندرويد). */
    static Data load(Context c, List<Lines.Line> lines, int period, long now) {
        Data d = new Data();
        TimeZone tz = TimeZone.getDefault();
        d.period = period; d.to = now;
        d.dataSub = BaqaStats.dataSub();
        BaqaLogic.Limit dl = BaqaStore.limit(c, d.dataSub);
        d.from = periodStart(period, now, dl.startDay, tz);
        BaqaStats.Source src = BaqaStats.source(c);
        List<BaqaLogic.Mark> marks = BaqaStore.marks(c);
        for (BaqaLogic.Seg g : BaqaLogic.segments(marks, d.from, now)) if (g.estimated) d.estimated = true;
        Map<Integer, Long> per = BaqaStats.perSub(src, marks, d.from, now);
        d.wifi = Math.max(0, src.device(BaqaStats.WIFI, d.from, now));
        long dev = Math.max(0, src.device(BaqaStats.MOBILE, d.from, now));
        d.total = dev;
        BaqaCheck.Result r = BaqaCheck.run(c, now, false);
        Map<Integer, Lines.Line> byId = new HashMap<>();
        for (Lines.Line l : lines) if (l.id >= 0) byId.put(l.id, l);
        Set<Integer> subs = new LinkedHashSet<>();
        if (d.dataSub >= 0) subs.add(d.dataSub);
        for (Map.Entry<Integer, Long> e : per.entrySet()) if (e.getValue() > 0) subs.add(e.getKey());
        subs.addAll(BaqaStore.limits(c).keySet());
        SimpleDateFormat hm = new SimpleDateFormat("H:mm", Locale.US);
        for (int s : subs) {
            LineRow row = new LineRow();
            row.sub = s;
            Lines.Line l = byId.get(s);
            row.name = l != null ? l.name : BaqaStore.name(c, s);
            row.used = per.containsKey(s) ? per.get(s) : 0;
            row.data = s == d.dataSub;
            row.off = l != null && !l.on();
            BaqaLogic.Limit lim = BaqaStore.limit(c, s);
            row.pct = lim.pct;
            BaqaCheck.State st = r.states.get(s);
            if (period == 0 && lim.day > 0) row.limit = st != null ? st.limDay : lim.day;
            else if (period == 2 && lim.month > 0) row.limit = lim.month;
            if (row.data) row.sub2 = "يحمل البيانات الآن";
            else if (row.off) row.sub2 = "موقوف";
            else {
                long last = lastOn(marks, s);
                row.sub2 = last > 0 && last >= BaqaLogic.dayStart(now, tz) ? "حمل البيانات حتى " + hm.format(new Date(last)) : row.used > 0 ? "حمل البيانات سابقًا" : "لا استهلاك في هذه الفترة";
            }
            d.lines.add(row);
            if (st != null && st.hit() && d.hit == null) d.hit = st;
        }
        if (BaqaStats.hasAccess(c)) {
            List<BaqaStats.AppRow> rows = BaqaStats.rows(c, BaqaStats.apps(src, marks, BaqaStats.MOBILE, -1, d.from, now), dev);
            for (BaqaStats.AppRow a : rows) { if (d.top.size() >= 4) break; if (a.bytes > 0) d.top.add(a); }
        }
        return d;
    }

    /** آخر وقت كان فيه sub يحمل البيانات (نهاية فترته). */
    static long lastOn(List<BaqaLogic.Mark> marks, int sub) {
        for (int i = marks.size() - 1; i >= 0; i--)
            if (marks.get(i).sub == sub) return i + 1 < marks.size() ? marks.get(i + 1).at : System.currentTimeMillis();
        return 0;
    }

    // ===== رسومات صغيرة =====

    /** شريط يتعبى من اليمين (عربي). */
    static final class Bar extends View {
        float frac; int color; boolean red;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bar(Context c, float frac, int color) { super(c); this.frac = Math.max(0, Math.min(1, frac)); this.color = color; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            p.setShader(null); p.setColor(0xFF22304A);
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            if (frac <= 0) return;
            float fw = Math.max(h, w * frac);
            int a = red ? 0xFFFF6B7D : color == AMBER ? 0xFFFFD27A : Ui.GOLD1;
            int b = red ? 0xFF8C1426 : color == AMBER ? AMBER : Ui.GOLD3;
            p.setShader(new LinearGradient(w - fw, 0, w, 0, b, a, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(w - fw, 0, w, h), r, r, p);
        }
    }

    static GradientDrawable cardBg(Context c) {
        GradientDrawable g = Ui.grad(c, 0x14FFFFFF, 0x06FFFFFF, 22, GradientDrawable.Orientation.TL_BR);
        g.setStroke(dp(c, 1), 0x44C79A3E);
        return g;
    }

    static LinearLayout card(Context c) {
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        k.setBackground(cardBg(c));
        return k;
    }

    static TextView label(Context c, String s) {
        TextView t = Ui.text(c, s, 12.5f, Ui.bold, Ui.LABEL);
        t.setPadding(dp(c, 6), dp(c, 10), dp(c, 6), dp(c, 6));
        return t;
    }

    /** زر ذهبي (أساسي) ولا بإطار ذهبي. */
    static TextView button(Context c, String s, boolean primary, View.OnClickListener go) {
        TextView t = Ui.text(c, s, 14.5f, Ui.bold, primary ? Ui.INK : Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        if (primary) t.setBackground(Ui.grad(c, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.LEFT_RIGHT));
        else t.setBackground(Ui.round(c, 0xFF141D2F, 0xE6C79A3E, 1, 18));
        MainActivity.press(t);
        t.setOnClickListener(v -> { Ui.buzz(c, false); go.onClick(v); });
        return t;
    }

    static TextView redButton(Context c, String s, View.OnClickListener go) {
        TextView t = Ui.text(c, s, 15.5f, Ui.bold, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setBackground(Ui.grad(c, Ui.RED1, Ui.RED2, 20, GradientDrawable.Orientation.TL_BR));
        MainActivity.press(t);
        t.setOnClickListener(v -> { Ui.buzz(c, true); go.onClick(v); });
        return t;
    }

    /** اختيار من خيارات (اليوم/الأسبوع/الشهر). */
    interface Pick { void pick(int i); }

    static LinearLayout segment(Context c, String[] opts, int sel, Pick cb) {
        LinearLayout s = new LinearLayout(c);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        s.setBackground(Ui.round(c, 0xFF0B111D, Ui.LINE, 1, 14));
        for (int i = 0; i < opts.length; i++) {
            final int k = i;
            TextView t = Ui.text(c, opts[i], 13.5f, Ui.bold, i == sel ? Ui.INK : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            if (i == sel) t.setBackground(Ui.grad(c, Ui.GOLD1, Ui.GOLD2, 11, GradientDrawable.Orientation.LEFT_RIGHT));
            t.setOnClickListener(v -> { Ui.buzz(c, false); cb.pick(k); });
            t.setTag("seg." + opts[i]);
            s.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        }
        return s;
    }

    static TextView chip(Context c, String s, boolean on, View.OnClickListener go) {
        TextView t = Ui.text(c, s, 11.5f, Ui.bold, on ? Ui.INK : Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        t.setBackground(on ? Ui.round(c, Ui.GOLD2, Ui.GOLD2, 1, 13) : Ui.round(c, 0xFF121A2A, Ui.LINE, 1, 13));
        MainActivity.press(t);
        t.setOnClickListener(v -> { Ui.buzz(c, false); go.onClick(v); });
        return t;
    }

    /** شبكة شرايح (3 في السطر). */
    static LinearLayout chipGrid(Context c, List<View> chips, int per, int h) {
        LinearLayout g = new LinearLayout(c);
        g.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < chips.size(); i++) {
            if (i % per == 0) {
                row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(c, h));
                if (i > 0) rl.topMargin = dp(c, 6);
                g.addView(row, rl);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i % per != 0) lp.setMarginStart(dp(c, 8));
            row.addView(chips.get(i), lp);
        }
        if (row != null) for (int k = chips.size() % per == 0 ? per : chips.size() % per; k < per; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.setMarginStart(dp(c, 8));
            row.addView(new View(c), lp);
        }
        return g;
    }

    static View appIcon(Context c, BaqaStats.AppRow a, int size) {
        if (a.icon != null) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(a.icon);
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
            return iv;
        }
        String g = a.kind == 1 ? "⚙" : a.kind == 2 ? "⇄" : a.kind == 3 ? "×" : a.kind == 4 ? "2" : a.name.isEmpty() ? "؟" : a.name.substring(0, 1);
        int col = a.kind == 3 ? Ui.RED1 : a.kind == 4 ? 0xFFB48CFF : a.kind == 2 ? Ui.GOLD1 : Ui.MUTED;
        TextView t = Ui.text(c, g, 14, Ui.bold, col);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(c, (col & 0x00FFFFFF) | 0x38000000, (col & 0x00FFFFFF) | 0x99000000, 1, size / 2f));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return t;
    }

    static LinearLayout hrow(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    static TextView ltr(TextView t) { t.setTextDirection(View.TEXT_DIRECTION_LOCALE); return t; }

    // ===== التبويب =====

    /** بدون «الوصول للاستخدام»: خطوة وحدة، ومجموع من آخر تشغيل للجوال، وأزرار خط البيانات. */
    static void permission(MainActivity a, LinearLayout col, View dataChips) {
        Context c = a;
        LinearLayout k = card(c);
        k.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setTag("baqa.perm");
        TextView ic = Ui.text(c, "▮▮▮", 18, Ui.bold, Ui.GOLD1);
        ic.setGravity(Gravity.CENTER);
        k.addView(ic);
        TextView t1 = Ui.text(c, "ليحسب حارس استهلاك كل تطبيق", 16, Ui.bold, Ui.TEXT);
        t1.setGravity(Gravity.CENTER); t1.setPadding(0, dp(c, 8), 0, dp(c, 6));
        k.addView(t1, new LinearLayout.LayoutParams(-1, -2));
        TextView t2 = Ui.text(c, "يطلب أندرويد منك السماح لحارس بـ«الوصول للاستخدام». يرى حارس أرقام الاستهلاك فقط دون محتواها، ولا يرسل شيئًا خارج هاتفك.", 12.5f, Ui.reg, Ui.MUTED);
        t2.setGravity(Gravity.CENTER);
        k.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        long boot = BaqaStats.mobileSinceBoot();
        TextView t3 = Ui.text(c, boot >= 0 ? "من دونه: المجموع فقط. استهلكت منذ آخر تشغيل للهاتف " + BaqaLogic.fmt(boot) + " من البيانات." : "من دونه: المجموع فقط، دون تفصيل التطبيقات.", 12, Ui.bold, AMBER);
        t3.setGravity(Gravity.CENTER); t3.setPadding(0, dp(c, 10), 0, 0);
        t3.setTag("baqa.boot");
        k.addView(t3, new LinearLayout.LayoutParams(-1, -2));
        col.addView(k);
        col.addView(label(c, "الخطوات"));
        String[] steps = {"اضغط الزر في الأسفل", "تفتح صفحة سامسونج على «حارس التجوال»", "فعّل «السماح بالوصول للاستخدام» ثم ارجع"};
        for (int i = 0; i < steps.length; i++) {
            LinearLayout r = hrow(c);
            r.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
            r.setBackground(cardBg(c));
            TextView n = Ui.text(c, String.valueOf(i + 1), 13, Ui.bold, Ui.INK);
            n.setGravity(Gravity.CENTER);
            n.setBackground(Ui.grad(c, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.LEFT_RIGHT));
            r.addView(n, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
            TextView s = Ui.text(c, steps[i], 13, Ui.med, Ui.TEXT);
            s.setPadding(dp(c, 10), 0, 0, 0);
            r.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(c, 6);
            col.addView(r, lp);
        }
        col.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1));
        TextView go = button(c, "افتح الوصول للاستخدام", true, v -> openUsageAccess(a));
        go.setTag("baqa.grant");
        col.addView(go, new LinearLayout.LayoutParams(-1, dp(c, 54)));
        if (dataChips != null) { col.addView(label(c, "خط البيانات (اضغط للتحويل)")); col.addView(dataChips); }
    }

    static void openUsageAccess(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) {
            try { a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (RuntimeException ignored) { }
        }
    }

    /** أفعال «وصل الحد» (تيجي من الشاشة الرئيسية). */
    interface Actions {
        void switchData(String toLine);
        void lockLine(String line);
        void reload();
    }

    static void render(MainActivity a, LinearLayout col, Data d, List<Lines.Line> lines, View dataChips, Actions act) {
        Context c = a;
        if (d.hit != null) { renderHit(a, col, d, lines, act); return; }
        // ===== فوق: الأرقام =====
        LinearLayout k = card(c);
        k.setTag("baqa.banner");
        LinearLayout head = hrow(c);
        head.addView(Ui.text(c, PERIODS[d.period] + " على البيانات", 12.5f, Ui.bold, Ui.LABEL), new LinearLayout.LayoutParams(0, -2, 1));
        TextView tot = ltr(Ui.text(c, BaqaLogic.fmt(d.total), 22, Ui.bold, Ui.GOLD1));
        tot.setTag("baqa.total");
        head.addView(tot);
        k.addView(head);
        int shown = 0;
        for (LineRow r : d.lines) {
            if (shown >= 3) break;
            shown++;
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(c, 9), 0, 0);
            row.setTag("baqa.line." + r.name);
            LinearLayout top = hrow(c);
            LinearLayout nm = new LinearLayout(c);
            nm.setOrientation(LinearLayout.VERTICAL);
            nm.addView(ltr(Ui.text(c, r.name, 14.5f, Ui.bold, Ui.TEXT)));
            nm.addView(Ui.text(c, r.sub2, 11, Ui.reg, r.data ? Ui.GOLD2 : r.off ? Ui.RED1 : Ui.MUTED));
            top.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
            boolean warn = BaqaLogic.near(r.used, r.limit, r.pct);
            String amt = r.limit > 0 ? BaqaLogic.fmt(r.used) + " من " + BaqaLogic.fmt(r.limit) : BaqaLogic.fmt(r.used) + (d.period == 1 ? "" : " · بلا حد");
            TextView at = Ui.text(c, amt, 12, Ui.bold, warn ? AMBER : r.limit > 0 ? Ui.GOLD1 : Ui.TEXT);
            at.setTag("baqa.amount." + r.name);
            top.addView(at);
            row.addView(top);
            if (r.limit > 0) {
                Bar b = new Bar(c, r.used / (float) r.limit, warn ? AMBER : Ui.GOLD1);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(c, 7));
                bl.topMargin = dp(c, 6);
                row.addView(b, bl);
                TextView pc = Ui.text(c, BaqaLogic.percent(r.used, r.limit) + "% من " + (d.period == 0 ? "حد اليوم" : "حد الشهر"), 10.5f, Ui.bold, warn ? AMBER : Ui.MUTED);
                pc.setPadding(0, dp(c, 3), 0, 0);
                row.addView(pc);
            }
            k.addView(row);
        }
        LinearLayout wifi = hrow(c);
        wifi.setPadding(0, dp(c, 9), 0, 0);
        LinearLayout wn = new LinearLayout(c);
        wn.setOrientation(LinearLayout.VERTICAL);
        wn.addView(Ui.text(c, "واي فاي", 14.5f, Ui.bold, Ui.TEXT));
        wn.addView(Ui.text(c, "لا يُحسب من باقتك", 11, Ui.reg, Ui.MUTED));
        wifi.addView(wn, new LinearLayout.LayoutParams(0, -2, 1));
        TextView wv = Ui.text(c, BaqaLogic.fmt(d.wifi), 12, Ui.bold, Ui.TEXT);
        wv.setTag("baqa.wifi");
        wifi.addView(wv);
        k.addView(wifi);
        if (d.estimated) {
            TextView e = Ui.text(c, "لا يعرف حارس أي خط حمل البيانات قبل تثبيت الإصدار 1.27، فحسبها على أول خط عرفه.", 10.5f, Ui.reg, Ui.MUTED);
            e.setPadding(0, dp(c, 8), 0, 0);
            k.addView(e);
        }
        col.addView(k);

        // أكثر اللي صرفوا
        if (!d.top.isEmpty()) {
            col.addView(label(c, "الأكثر استهلاكًا · " + PERIODS[d.period] + " (بيانات)"));
            LinearLayout apps = card(c);
            apps.setTag("baqa.top");
            apps.setPadding(dp(c, 14), dp(c, 6), dp(c, 14), dp(c, 6));
            long max = Math.max(1, d.top.get(0).bytes);
            for (BaqaStats.AppRow ap : d.top) {
                LinearLayout r = hrow(c);
                r.setPadding(0, dp(c, 5), 0, dp(c, 5));
                r.addView(appIcon(c, ap, 28));
                LinearLayout nm = new LinearLayout(c);
                nm.setOrientation(LinearLayout.VERTICAL);
                nm.setPadding(dp(c, 10), 0, dp(c, 8), 0);
                TextView an = Ui.text(c, ap.name, 13.5f, Ui.bold, Ui.TEXT);
                an.setSingleLine(true);
                nm.addView(an);
                if (ap.roam > 0) nm.addView(Ui.text(c, "منها " + BaqaLogic.fmt(ap.roam) + " تجوال", 10.5f, Ui.reg, Ui.MUTED));
                r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
                LinearLayout val = new LinearLayout(c);
                val.setOrientation(LinearLayout.VERTICAL);
                val.setGravity(Gravity.END);
                val.addView(Ui.text(c, BaqaLogic.fmt(ap.bytes), 12.5f, Ui.bold, Ui.TEXT));
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(c, 96), dp(c, 5));
                bl.topMargin = dp(c, 4);
                val.addView(new Bar(c, ap.bytes / (float) max, Ui.GOLD1), bl);
                r.addView(val);
                apps.addView(r);
            }
            col.addView(apps);
        }

        // ===== تحت: الأزرار =====
        col.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(c, 42));
        sl.topMargin = dp(c, 10);
        col.addView(segment(c, PERIODS, d.period, i -> { BaqaStore.setPeriod(c, i); act.reload(); }), sl);
        LinearLayout btns = hrow(c);
        TextView all = button(c, "كل التطبيقات", false, v -> a.startActivity(new Intent(c, BaqaAppsActivity.class).putExtra("period", d.period)));
        all.setTag("baqa.apps");
        btns.addView(all, new LinearLayout.LayoutParams(0, -1, 1));
        btns.addView(new View(c), new LinearLayout.LayoutParams(dp(c, 10), 1));
        TextView lim = button(c, "الحدود والتنبيه", true, v -> a.startActivity(new Intent(c, BaqaLimitsActivity.class)));
        lim.setTag("baqa.limits");
        btns.addView(lim, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(c, 46));
        bl.topMargin = dp(c, 8);
        col.addView(btns, bl);
        if (dataChips != null) { col.addView(label(c, "خط البيانات (اضغط للتحويل)")); col.addView(dataChips); }
    }

    /** «وصل الحد»: ما ندير شي بروحي، هو يختار. */
    static void renderHit(MainActivity a, LinearLayout col, Data d, List<Lines.Line> lines, Actions act) {
        Context c = a;
        BaqaCheck.State s = d.hit;
        LinearLayout k = card(c);
        k.setTag("baqa.hit");
        LinearLayout top = hrow(c);
        top.addView(ltr(Ui.text(c, s.name, 18, Ui.bold, Ui.TEXT)), new LinearLayout.LayoutParams(0, -2, 1));
        TextView tg = Ui.text(c, "وصل الحد", 12, Ui.bold, Ui.RED1);
        tg.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
        tg.setBackground(Ui.round(c, 0x29FF5A6E, 0x00000000, 0, 13));
        top.addView(tg);
        k.addView(top);
        long used, lim; String which;
        if (s.hitDay) { used = s.usedDay; lim = s.limDay; which = "حد اليوم"; }
        else if (s.hitMonth) { used = s.usedMonth; lim = s.limMonth; which = "حد الشهر"; }
        else { used = s.usedRoam; lim = s.limRoam; which = "حد التجوال"; }
        TextView t = Ui.text(c, which + " " + BaqaLogic.fmt(lim) + " · استهلكت " + BaqaLogic.fmt(used), 12.5f, Ui.reg, Ui.MUTED);
        t.setPadding(0, dp(c, 6), 0, dp(c, 8));
        k.addView(t);
        Bar b = new Bar(c, 1, Ui.RED1); b.red = true;
        k.addView(b, new LinearLayout.LayoutParams(-1, dp(c, 10)));
        if (!d.top.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(3, d.top.size()); i++) { if (i > 0) sb.append(" · "); sb.append(d.top.get(i).name).append(" ").append(BaqaLogic.fmt(d.top.get(i).bytes)); }
            TextView ap = Ui.text(c, sb.toString(), 11.5f, Ui.med, Ui.TEXT);
            ap.setPadding(0, dp(c, 10), 0, 0);
            k.addView(ap);
        }
        col.addView(k);
        TextView note = Ui.text(c, "لن أغيّر شيئًا تلقائيًا: اختر من الأسفل.", 12.5f, Ui.bold, Ui.GOLD1);
        note.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        GradientDrawable nb = Ui.round(c, 0x1FC79A3E, 0x73C79A3E, 1, 16);
        note.setBackground(nb);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = dp(c, 12);
        col.addView(note, nl);
        col.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1));

        // خط ثاني نقترحوه: آخر خط غيره حمل البيانات وهو مفعّل، ولا أول خط مفعّل
        String other = null;
        int prev = BaqaLogic.previousOther(BaqaStore.marks(c), s.sub);
        for (Lines.Line l : lines) if (l.id == prev && l.on() && l.id != s.sub) other = l.name;
        if (other == null) for (Lines.Line l : lines) if (l.on() && l.id != s.sub) { other = l.name; break; }
        final String to = other;
        if (to != null) {
            TextView sw = button(c, "حوّل البيانات إلى " + to, false, v -> act.switchData(to));
            sw.setTag("baqa.switch");
            col.addView(sw, new LinearLayout.LayoutParams(-1, dp(c, 50)));
        }
        TextView lk = redButton(c, "اقفل خط " + s.name, v -> act.lockLine(s.name));
        lk.setTag("baqa.lock");
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, dp(c, 54));
        ll.topMargin = dp(c, 10);
        col.addView(lk, ll);
        LinearLayout two = hrow(c);
        TimeZone tz = TimeZone.getDefault();
        long now = System.currentTimeMillis();
        TextView more;
        if (s.hitDay) more = button(c, "أضف 500 م.ب لليوم", false, v -> {
            BaqaStore.addExtra(c, s.sub, BaqaLogic.dayStart(System.currentTimeMillis(), tz), 500 * BaqaLogic.MB);
            act.reload();
        });
        else more = button(c, "تغيير الحد", false, v -> a.startActivity(new Intent(c, BaqaLimitsActivity.class).putExtra("sub", s.sub)));
        more.setTag("baqa.more");
        more.setTextSize(13);
        two.addView(more, new LinearLayout.LayoutParams(0, -1, 1));
        two.addView(new View(c), new LinearLayout.LayoutParams(dp(c, 10), 1));
        TextView later = button(c, "ذكّرني غدًا", false, v -> { BaqaStore.snooze(c, s.sub, BaqaLogic.nextDay(System.currentTimeMillis(), tz)); act.reload(); });
        later.setTag("baqa.later");
        later.setTextSize(13);
        two.addView(later, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(c, 46));
        tl.topMargin = dp(c, 10);
        col.addView(two, tl);
    }

    /** للاختبارات: آخر بيانات انرسمت. */
    static volatile Data lastShown;
}
