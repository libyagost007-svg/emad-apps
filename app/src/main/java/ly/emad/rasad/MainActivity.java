package ly.emad.rasad;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int TAB_NOW = 0, TAB_LOG = 1, TAB_SET = 2;
    private static final long DAY = 24 * 3600_000L;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout body;
    private TextView master, headSub;
    private int tab = TAB_NOW;
    private final TextView[] tabs = new TextView[3];
    private final Map<Integer, Object[]> cards = new HashMap<>(); // subId → {PulseView, title, state}
    private Set<Integer> shownIds = new HashSet<>();
    private TextView statToday, statLongest, statFixed, fixReport;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Alerts.channels(this);
        Alerts.warmUp(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        build();
        askPermissions();
    }

    @Override protected void onResume() {
        super.onResume();
        if (WatchService.running()) WatchService.self.rebuild();
        show(tab);
        h.post(refresher);
    }

    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresher);
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.READ_PHONE_STATE);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (WatchService.running()) WatchService.self.rebuild();
        show(tab);
    }

    // ───────────── الهيكل ─────────────

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0E1526, Ui.BG, Ui.BG}));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // الرأس
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Ui.dpi(this, 22), Ui.dpi(this, 34), Ui.dpi(this, 22), Ui.dpi(this, 10));
        TextView title = Ui.text(this, "رَصَد", 34, Ui.bold, Ui.GOLD1);
        title.setShadowLayer(18, 0, 0, 0x66C79A3E);
        head.addView(title);
        headSub = Ui.text(this, "حارس التغطية — يراقب الخطوط وينبّهك لحظة الضياع ولحظة العودة", 13.5f, Ui.reg, Ui.MUTED);
        headSub.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 14));
        head.addView(headSub);
        master = Ui.text(this, "", 17, Ui.bold, Ui.INK);
        master.setGravity(Gravity.CENTER);
        master.setPadding(0, Ui.dpi(this, 15), 0, Ui.dpi(this, 15));
        master.setOnClickListener(v -> toggleMaster());
        head.addView(master, new LinearLayout.LayoutParams(-1, -2));
        col.addView(head);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 6), Ui.dpi(this, 16), Ui.dpi(this, 24));
        sv.addView(body);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        // شريط التبويب
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 22));
        bar.setPadding(Ui.dpi(this, 5), Ui.dpi(this, 5), Ui.dpi(this, 5), Ui.dpi(this, 5));
        String[] names = {"الآن", "السجل والتشخيص", "الإعدادات"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = Ui.text(this, names[i], 14, Ui.med, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 12));
            t.setOnClickListener(v -> { Ui.buzz(this, false); show(k); });
            tabs[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.setMargins(Ui.dpi(this, 14), 0, Ui.dpi(this, 14), Ui.dpi(this, 16));
        col.addView(bar, bl);
        setContentView(root);
    }

    private void paintMaster() {
        boolean on = WatchService.running();
        master.setText(on ? "● المراقبة تعمل — اضغط للإيقاف" : "تشغيل المراقبة");
        master.setTextColor(on ? Ui.GOLD1 : Ui.INK);
        master.setBackground(on ? Ui.round(this, 0xFF132036, Ui.GOLD2, 1.4f, 16)
                : Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 16, GradientDrawable.Orientation.TL_BR));
    }

    private void toggleMaster() {
        Ui.buzz(this, true);
        if (WatchService.running()) WatchService.stop(this);
        else {
            if (!Lines.allowed(this)) { askPermissions(); return; }
            WatchService.start(this);
        }
        h.postDelayed(() -> show(tab), 400);
    }

    private void show(int k) {
        tab = k;
        for (int i = 0; i < 3; i++) {
            tabs[i].setTextColor(i == k ? Ui.INK : Ui.MUTED);
            tabs[i].setTypeface(i == k ? Ui.bold : Ui.med);
            tabs[i].setBackground(i == k ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR) : null);
        }
        paintMaster();
        body.removeAllViews();
        cards.clear();
        statToday = statLongest = statFixed = fixReport = null;
        if (k == TAB_NOW) buildNow();
        else if (k == TAB_LOG) buildLog();
        else buildSettings();
    }

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            paintMaster();
            if (tab == TAB_NOW) refreshNow();
            h.postDelayed(this, 1000);
        }
    };

    // ───────────── تبويب «الآن» ─────────────

    private void buildNow() {
        if (!Lines.allowed(this)) {
            body.addView(note("رَصَد يحتاج إذن «الهاتف» ليقرأ حالة الخطوط.", "منح الإذن", v -> askPermissions()));
            return;
        }
        if (!WatchService.running()) {
            body.addView(note("المراقبة متوقفة. شغّلها من الزر بالأعلى، وستعمل في الخلفية وبعد إعادة تشغيل الجوال.", null, null));
        }
        List<WatchService.LineState> st = WatchService.snapshot();
        Map<Integer, Lines.L> byId = new HashMap<>();
        for (Lines.L l : Lines.active(this)) byId.put(l.subId, l);
        shownIds = new HashSet<>();
        if (WatchService.running() && st.isEmpty())
            body.addView(note("لا يوجد خط مختار للمراقبة. اختر الخطوط من «الإعدادات».", "اختيار الخطوط", v -> show(TAB_SET)));
        for (WatchService.LineState s : st) {
            shownIds.add(s.subId);
            Lines.L l = byId.get(s.subId);
            body.addView(lineCard(s, l));
        }
        // الإحصاءات
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dpi(this, 8), 0, 0);
        statToday = stat(row, "انقطاعات اليوم");
        statLongest = stat(row, "أطول انقطاع");
        statFixed = stat(row, "أرجعها رَصَد");
        body.addView(row);
        TextView hint = Ui.text(this, "الضياع: ثلاث نغمات هابطة واهتزاز طويل.  العودة: نغمات صاعدة واهتزاز قصير.", 12.5f, Ui.reg, Ui.MUTED);
        hint.setPadding(Ui.dpi(this, 4), Ui.dpi(this, 14), Ui.dpi(this, 4), 0);
        body.addView(hint);
        refreshNow();
    }

    private View lineCard(WatchService.LineState s, Lines.L l) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 20));
        card.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 16), Ui.dpi(this, 16), Ui.dpi(this, 16));
        PulseView pv = new PulseView(this);
        card.addView(pv, new LinearLayout.LayoutParams(Ui.dpi(this, 54), Ui.dpi(this, 54)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(Ui.dpi(this, 14), 0, 0, 0);
        String badge = l == null ? "" : (l.roaming ? "  ·  تجوال" : "") + (l.esim ? "  ·  eSIM" : "");
        TextView t1 = Ui.text(this, s.name + badge, 18, Ui.bold, Ui.TEXT);
        TextView t2 = Ui.text(this, "", 13.5f, Ui.reg, Ui.MUTED);
        t2.setPadding(0, Ui.dpi(this, 6), 0, 0);
        txt.addView(t1);
        txt.addView(t2);
        card.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        cards.put(s.subId, new Object[]{pv, t1, t2, card});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dpi(this, 12);
        card.setLayoutParams(lp);
        return card;
    }

    private void refreshNow() {
        if (tab != TAB_NOW || statToday == null) return;
        List<WatchService.LineState> st = WatchService.snapshot();
        Set<Integer> ids = new HashSet<>();
        for (WatchService.LineState s : st) ids.add(s.subId);
        if (!ids.equals(shownIds)) { show(TAB_NOW); return; }
        long now = System.currentTimeMillis();
        for (WatchService.LineState s : st) {
            Object[] c = cards.get(s.subId);
            if (c == null) continue;
            PulseView pv = (PulseView) c[0];
            TextView t2 = (TextView) c[2];
            View card = (View) c[3];
            Monitor.Reg r = s.mon.reg();
            String sig = s.dbm == Outage.NO_DBM ? "" : "  ·  " + s.dbm + " dBm";
            if (s.mon.isLost()) {
                pv.set(PulseView.BAD);
                t2.setText((s.mon.emergency() ? "طوارئ فقط" : "لا توجد خدمة") + " منذ " + Diagnosis.dur(s.mon.outFor(now))
                        + (s.attempts > 0 ? "  ·  محاولات الإرجاع " + Diagnosis.ar(s.attempts) : ""));
                t2.setTextColor(Ui.RED);
                card.setBackground(Ui.round(this, 0xFF1E1220, Ui.RED, 1.2f, 20));
            } else if (s.mon.isOut()) {
                pv.set(PulseView.WAIT);
                t2.setText("تذبذب… " + Diagnosis.dur(s.mon.outFor(now)) + " (يُعلن بعد " + Diagnosis.ar(Store.graceSec(this)) + " ث)");
                t2.setTextColor(Ui.GOLD1);
                card.setBackground(Ui.round(this, Ui.NAVY, Ui.GOLD3, 1, 20));
            } else if (r == Monitor.Reg.OFF) {
                pv.set(PulseView.OFF);
                t2.setText("الخط مطفأ أو وضع الطيران");
                t2.setTextColor(Ui.MUTED);
                card.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 20));
            } else if (r == null) {
                pv.set(PulseView.WAIT);
                t2.setText("بانتظار أول قراءة…");
                t2.setTextColor(Ui.MUTED);
            } else {
                pv.set(PulseView.OK);
                t2.setText("متصل" + sig + (s.level >= 0 ? "  ·  " + bars(s.level) : ""));
                t2.setTextColor(Ui.GREEN);
                card.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 20));
            }
        }
        List<Outage> all = Store.load(this);
        long dayStart = now - DAY;
        int today = 0, fixed = 0;
        long longest = 0;
        for (Outage o : all) {
            if (o.start < dayStart || Outage.FIX_OFF.equals(o.fix)) continue;
            today++;
            longest = Math.max(longest, o.duration(now));
            if (Outage.FIX_AIRPLANE.equals(o.fix)) fixed++;
        }
        statToday.setText(Diagnosis.ar(today));
        statLongest.setText(today == 0 ? "—" : Diagnosis.dur(longest));
        statFixed.setText(Diagnosis.ar(fixed));
    }

    private static String bars(int level) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i <= 4; i++) b.append(i <= level ? "▮" : "▯");
        return b.toString();
    }

    private TextView stat(LinearLayout row, String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.round(this, 0xFF0D1322, Ui.LINE, 1, 16));
        box.setPadding(0, Ui.dpi(this, 14), 0, Ui.dpi(this, 14));
        TextView v = Ui.text(this, "—", 20, Ui.bold, Ui.GOLD1);
        v.setGravity(Gravity.CENTER);
        TextView l = Ui.text(this, label, 11.5f, Ui.reg, Ui.LABEL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, Ui.dpi(this, 6), 0, 0);
        box.addView(v);
        box.addView(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(Ui.dpi(this, 4), 0, Ui.dpi(this, 4), 0);
        row.addView(box, lp);
        return v;
    }

    // ───────────── تبويب «السجل والتشخيص» ─────────────

    private void buildLog() {
        long now = System.currentTimeMillis();
        List<Outage> all = Store.load(this);
        Diagnosis d = Diagnosis.of(all, now, 7 * DAY);

        LinearLayout dc = section("تشخيص آخر ٧ أيام");
        TextView dt = Ui.text(this, d.title, 17, Ui.bold, d.kind == Diagnosis.Kind.NONE ? Ui.GREEN : Ui.GOLD1);
        dc.addView(dt);
        TextView da = Ui.text(this, d.advice, 13.5f, Ui.reg, Ui.TEXT);
        da.setPadding(0, Ui.dpi(this, 8), 0, 0);
        dc.addView(da);
        if (d.total > 0) {
            StringBuilder sb = new StringBuilder();
            sb.append("المجموع ").append(Diagnosis.ar(d.total))
              .append("  ·  المتوسط ").append(Diagnosis.dur(d.avgMs))
              .append("  ·  الأطول ").append(Diagnosis.dur(d.longestMs))
              .append("\nوالشاشة مطفأة ").append(Diagnosis.ar(d.screenOffPct)).append("٪");
            for (Map.Entry<String, Integer> e : d.perLine.entrySet())
                sb.append("  ·  ").append(e.getKey()).append(": ").append(Diagnosis.ar(e.getValue()));
            TextView ds = Ui.text(this, sb, 12.5f, Ui.reg, Ui.MUTED);
            ds.setPadding(0, Ui.dpi(this, 10), 0, 0);
            dc.addView(ds);
        }

        List<Outage> rev = new ArrayList<>(all);
        Collections.reverse(rev);
        LinearLayout lc = section("الانقطاعات (" + Diagnosis.ar(all.size()) + ")");
        if (rev.isEmpty()) lc.addView(Ui.text(this, "لا شيء بعد.", 13.5f, Ui.reg, Ui.MUTED));
        int shown = 0;
        for (Outage o : rev) {
            if (shown++ >= 150) break;
            lc.addView(outageRow(o, now));
        }
        if (!rev.isEmpty()) {
            TextView clear = button("مسح السجل", false);
            clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setMessage("مسح كل الانقطاعات المسجّلة؟")
                    .setPositiveButton("مسح", (x, y) -> { Store.clear(this); show(TAB_LOG); })
                    .setNegativeButton("إلغاء", null).show());
            body.addView(clear);
        }
    }

    private View outageRow(Outage o, long now) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, Ui.dpi(this, 10), 0, Ui.dpi(this, 10));
        String when = DateFormat.format("d/M  HH:mm", new Date(o.start)).toString();
        String dur = o.open() ? "مستمر " + Diagnosis.dur(o.duration(now)) : Diagnosis.dur(o.duration(now));
        TextView a = Ui.text(this, o.line + "  —  " + dur, 15, Ui.med, o.open() ? Ui.RED : Ui.TEXT);
        r.addView(a);
        StringBuilder sb = new StringBuilder(when);
        if (o.dbm != Outage.NO_DBM) sb.append("  ·  قبلها ").append(o.dbm).append(" dBm");
        if (o.screenOff) sb.append("  ·  الشاشة مطفأة");
        if (o.emergency) sb.append("  ·  طوارئ فقط");
        if (Outage.FIX_AIRPLANE.equals(o.fix)) sb.append("  ·  أرجعها رَصَد");
        else if (Outage.FIX_SELF.equals(o.fix)) sb.append("  ·  رجعت وحدها");
        else if (Outage.FIX_OFF.equals(o.fix)) sb.append("  ·  الخط أُطفئ");
        TextView b = Ui.text(this, sb, 12, Ui.reg, Ui.MUTED);
        b.setPadding(0, Ui.dpi(this, 4), 0, 0);
        r.addView(b);
        View div = new View(this);
        div.setBackgroundColor(Ui.LINE);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(r);
        wrap.addView(div, new LinearLayout.LayoutParams(-1, 1));
        return wrap;
    }

    // ───────────── تبويب «الإعدادات» ─────────────

    private void buildSettings() {
        // الخطوط
        LinearLayout lines = section("الخطوط المراقبة");
        List<Lines.L> act = Lines.active(this);
        Set<Integer> w = Lines.watched(this, act);
        if (act.isEmpty()) lines.addView(Ui.text(this, Lines.allowed(this) ? "لا توجد خطوط نشطة." : "امنح إذن «الهاتف» أولًا.", 13.5f, Ui.reg, Ui.MUTED));
        for (Lines.L l : act) {
            CheckBox cb = new CheckBox(this);
            cb.setText(l.name + (l.roaming ? "  (تجوال)" : "") + (l.esim ? "  eSIM" : ""));
            cb.setTypeface(Ui.med);
            cb.setTextSize(15);
            cb.setTextColor(Ui.TEXT);
            cb.setButtonTintList(ColorStateList.valueOf(Ui.GOLD2));
            cb.setChecked(w.contains(l.subId));
            cb.setOnCheckedChangeListener((v, on) -> {
                Set<String> cur = new HashSet<>();
                for (Integer id : Lines.watched(this, Lines.active(this))) cur.add(String.valueOf(id));
                if (on) cur.add(String.valueOf(l.subId)); else cur.remove(String.valueOf(l.subId));
                Store.setWatched(this, cur);
                if (WatchService.running()) WatchService.self.rebuild();
            });
            lines.addView(cb);
        }
        lines.addView(small("الافتراضي: خط التجوال. «حارس التجوال» حين يطفئ خطًا لا يُحسب ذلك انقطاعًا."));

        // التنبيه
        LinearLayout al = section("الإشارة");
        String[] modes = {"نغمة فقط", "صوت ينطق بالعربي", "نغمة ثم صوت"};
        LinearLayout seg = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final int m = i;
            boolean sel = Store.sound(this) == i;
            TextView t = Ui.text(this, modes[i], 12.5f, sel ? Ui.bold : Ui.med, sel ? Ui.INK : Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dpi(this, 4), Ui.dpi(this, 11), Ui.dpi(this, 4), Ui.dpi(this, 11));
            t.setBackground(sel ? Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 12, GradientDrawable.Orientation.TL_BR) : Ui.round(this, 0, Ui.LINE, 1, 12));
            t.setOnClickListener(v -> { Store.p(this).edit().putInt("sound", m).apply(); show(TAB_SET); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(Ui.dpi(this, 3), 0, Ui.dpi(this, 3), 0);
            seg.addView(t, lp);
        }
        al.addView(seg);
        if (Store.sound(this) != Store.SOUND_TONE && !Alerts.voiceAvailable())
            al.addView(small("محرك النطق العربي غير متوفر الآن، فستُستعمل النغمة. يمكن تثبيت العربية من «تحويل النص إلى كلام» في الإعدادات."));
        al.addView(toggle("يرن حتى والجوال صامت", "alarm", true));
        al.addView(toggle("اهتزاز مميّز لكل إشارة", "vibrate", true));
        LinearLayout tests = new LinearLayout(this);
        tests.setPadding(0, Ui.dpi(this, 10), 0, 0);
        TextView tl = button("جرّب صوت الضياع", false);
        tl.setOnClickListener(v -> Alerts.test(this, true));
        TextView tr = button("جرّب صوت العودة", false);
        tr.setOnClickListener(v -> Alerts.test(this, false));
        tests.addView(tl, new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(this);
        tests.addView(gap, new LinearLayout.LayoutParams(Ui.dpi(this, 10), 1));
        tests.addView(tr, new LinearLayout.LayoutParams(0, -2, 1));
        al.addView(tests);
        al.addView(slider("لا ينبّه على الرمشة الأقصر من", "grace", 3, 60, 10, " ث"));

        // الإرجاع التلقائي
        LinearLayout fx = section("الإرجاع التلقائي (بدون ADB)");
        fx.addView(small("إذا بقي الخط منقطعًا، يفتح رَصَد اللوحة السريعة ويشغّل وضع الطيران ثواني ثم يطفئه، فيعيد الجوال البحث عن الشبكة. "
                + "يعمل فقط والشاشة مفتوحة وغير مقفلة؛ لو حصل الانقطاع والشاشة مطفأة يحاول أول ما تفتح الجوال. "
                + "تنبيه: وضع الطيران يقطع الخطين معًا لثواني. أقصى ٣ محاولات لكل انقطاع وبينها ٣ دقائق."));
        boolean svc = FixService.ready();
        TextView status = Ui.text(this, svc ? "خدمة الإرجاع مفعّلة ✓" : "خدمة الإرجاع غير مفعّلة في «إمكانية الوصول»", 13.5f, Ui.med, svc ? Ui.GREEN : Ui.RED);
        status.setPadding(0, Ui.dpi(this, 10), 0, Ui.dpi(this, 6));
        fx.addView(status);
        if (!svc) {
            TextView en = button("تفعيل من إمكانية الوصول", true);
            en.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            fx.addView(en);
            fx.addView(small("لو ظهر «إعداد مقيّد»: معلومات التطبيق ← ⋮ ← «السماح بالإعدادات المقيّدة»، ثم ارجع وفعّل «رَصَد — الإرجاع»."));
        }
        fx.addView(toggle("تشغيل الإرجاع التلقائي", "fix", false));
        fx.addView(slider("يبدأ الإرجاع بعد انقطاع", "fixAfter", 15, 300, 45, " ث"));
        fx.addView(slider("مدة بقاء وضع الطيران", "airHold", 2, 15, 5, " ث"));
        TextView test = button("اختبار الآلية الآن على جوالك", true);
        fixReport = Ui.text(this, FixService.last == null ? "" : report(FixService.last), 12.5f, Ui.reg, Ui.MUTED);
        test.setOnClickListener(v -> {
            if (!FixService.ready()) { fixReport.setText("فعّل الخدمة أولًا."); return; }
            fixReport.setText("جارٍ الاختبار… سيشتغل وضع الطيران ٣ ثواني ثم يُطفأ.");
            FixService.cycle(3000, r -> { if (fixReport != null) fixReport.setText(report(r)); });
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.dpi(this, 10);
        fx.addView(test, tlp);
        fixReport.setPadding(0, Ui.dpi(this, 8), 0, 0);
        fx.addView(fixReport);

        // الوقاية
        LinearLayout pv = section("الوقاية");
        pv.addView(small("١) ثبّت كل خط على «LTE/3G/2G (اتصال تلقائي)» حتى لا يعلق الجوال يبحث عن 5G ضعيف."));
        TextView lte = button("فتح إعدادات شبكات الجوال", false);
        lte.setOnClickListener(v -> openFirst(new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS)));
        pv.addView(lte);
        pv.addView(small("٢) لو التشخيص قال إن الخط الثاني هو المشكلة: أطفئ الجوال، اترك الخط الأساسي وحده واضبطه، ثم أضف الثاني واضبطه."));
        PowerManager pm = getSystemService(PowerManager.class);
        boolean exempt = pm.isIgnoringBatteryOptimizations(getPackageName());
        pv.addView(small("٣) " + (exempt ? "رَصَد خارج تحسين البطارية ✓" : "أخرج رَصَد من تحسين البطارية حتى لا يوقفه النظام:")));
        if (!exempt) {
            TextView bat = button("إخراج من تحسين البطارية", false);
            bat.setOnClickListener(v -> openFirst(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())),
                    new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
            pv.addView(bat);
        }

        TextView about = small("رَصَد 1.0 — تطوير م. عماد بكار");
        about.setGravity(Gravity.CENTER);
        about.setPadding(0, Ui.dpi(this, 18), 0, 0);
        body.addView(about);
    }

    private static String report(FixService.Result r) {
        return (r.ok ? "✓ " : "✕ ") + r.msg + "  (" + Diagnosis.ar(r.ms / 1000) + " ث)\n" + r.trail;
    }

    private void openFirst(Intent... is) {
        for (Intent i : is) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
            catch (RuntimeException ignored) { }
        }
    }

    // ───────────── عناصر مشتركة ─────────────

    private LinearLayout section(String title) {
        TextView t = Ui.text(this, title, 13, Ui.bold, Ui.LABEL);
        t.setPadding(Ui.dpi(this, 6), Ui.dpi(this, 16), Ui.dpi(this, 6), Ui.dpi(this, 8));
        body.addView(t);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 20));
        c.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 14), Ui.dpi(this, 16), Ui.dpi(this, 16));
        body.addView(c);
        return c;
    }

    private TextView small(String s) {
        TextView t = Ui.text(this, s, 12.5f, Ui.reg, Ui.MUTED);
        t.setPadding(0, Ui.dpi(this, 8), 0, Ui.dpi(this, 4));
        return t;
    }

    private TextView button(String s, boolean primary) {
        TextView t = Ui.text(this, s, 14, Ui.bold, primary ? Ui.INK : Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dpi(this, 10), Ui.dpi(this, 13), Ui.dpi(this, 10), Ui.dpi(this, 13));
        t.setBackground(primary ? Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 14, GradientDrawable.Orientation.TL_BR)
                : Ui.round(this, 0xFF111A2D, Ui.GOLD3, 1, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dpi(this, 8);
        t.setLayoutParams(lp);
        return t;
    }

    private View toggle(String label, String key, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dpi(this, 10), 0, 0);
        TextView t = Ui.text(this, label, 14.5f, Ui.med, Ui.TEXT);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(Store.p(this).getBoolean(key, def));
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{Ui.GOLD1, Ui.MUTED}));
        s.setTrackTintList(new ColorStateList(states, new int[]{Ui.GOLD3, Ui.LINE}));
        s.setOnCheckedChangeListener((v, on) -> {
            Store.p(this).edit().putBoolean(key, on).apply();
            Ui.buzz(this, false);
        });
        r.addView(s);
        return r;
    }

    private View slider(String label, String key, int min, int max, int def, String unit) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, Ui.dpi(this, 14), 0, 0);
        int val = Store.p(this).getInt(key, def);
        TextView t = Ui.text(this, label + ": " + Diagnosis.ar(val) + unit, 14, Ui.med, Ui.TEXT);
        c.addView(t);
        SeekBar sb = new SeekBar(this);
        Ui.gold(sb);
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                t.setText(label + ": " + Diagnosis.ar(p + min) + unit);
                Store.p(MainActivity.this).edit().putInt(key, p + min).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                if (WatchService.running()) WatchService.self.rebuild();
            }
        });
        c.addView(sb, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private View note(String text, String action, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(this, 0xFF141B2C, Ui.GOLD3, 1, 18));
        c.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 14), Ui.dpi(this, 16), Ui.dpi(this, 14));
        c.addView(Ui.text(this, text, 14, Ui.reg, Ui.TEXT));
        if (action != null) {
            TextView b = button(action, true);
            b.setOnClickListener(l);
            c.addView(b);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dpi(this, 12);
        c.setLayoutParams(lp);
        return c;
    }

}
