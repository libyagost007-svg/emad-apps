package ly.emad.rasaili;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** شاشات «سجل التسليم» داخل الضبط: الفترة من تاريخ لتاريخ، التبويبات، والتفاصيل. */
final class DLogUi {
    private DLogUi() { }

    private static final long DAY = 86_400_000L;
    static final int GREEN = 0xFF1A9E86, RED = 0xFFD93A3A, GRAYC = 0xFF55555D;

    // الاختيار الحالي (يبقى لين يتقفل التطبيق)
    static int quick = 7;            // 7 أسبوع، 30 شهر، 90 ثلاث شهور، -1 الكل، 0 تواريخ مختارة
    static long from = -1, to = -1;
    static int tab = DLog.ALL, limit = 150;

    static void reset() { quick = 7; tab = DLog.ALL; limit = 150; from = to = -1; }

    static long dayStart(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    static long dayEnd(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(dayStart(t));
        k.add(Calendar.DAY_OF_MONTH, 1);
        return k.getTimeInMillis() - 1;
    }

    static void range() {
        long now = System.currentTimeMillis();
        if (quick > 0) { to = dayEnd(now); from = dayStart(now - (quick - 1) * DAY); }
        else if (quick < 0) { from = 0; to = dayEnd(now); }
        else if (from < 0 || to < 0) { quick = 7; range(); }
    }


    static String fmt(String pattern, long t) { return Rows.fmt(pattern, Rows.AR, t); }
    static String clock(long t) { return fmt("h:mm:ss a", t); }
    static String date(long t) { return fmt("d MMMM yyyy", t); }

    static String dayTitle(long t) {
        long today = dayStart(System.currentTimeMillis());
        long d = dayStart(t);
        if (d == today) return "اليوم";
        if (d == dayStart(today - DAY / 2)) return "أمس";
        return fmt("EEEE d MMMM yyyy", t);
    }

    /** الوقت، ومعاه التاريخ لو مش نفس يوم الإرسال. */
    static String clockOn(long t, long ref) {
        return dayStart(t) == dayStart(ref) ? clock(t) : fmt("d MMMM", t) + " · " + clock(t);
    }

    // ---------------- قائمة السجل ----------------

    static void list(MoreActivity a) {
        range();
        LinearLayout body = Ui.settingsScreen(a, "سجل التسليم");

        // الفترة: أزرار سريعة + من/إلى
        LinearLayout pc = Ui.card(a);
        pc.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        LinearLayout q = Ui.row(a);
        String[] qn = {"أسبوع", "شهر", "3 أشهر", "الكل"};
        int[] qv = {7, 30, 90, -1};
        for (int i = 0; i < qn.length; i++) {
            final int val = qv[i];
            TextView qc = chip(a, qn[i], quick == val, v -> { quick = val; limit = 150; a.show(); });
            qc.setContentDescription("فترة " + qn[i]);
            q.addView(qc, margined(a, Ui.lpw(1)));
        }
        pc.addView(q, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout dr = Ui.row(a);
        dr.setPadding(0, Ui.dp(a, 8), 0, 0);
        dr.addView(dateBox(a, "من", from, true), margined(a, Ui.lpw(1)));
        dr.addView(dateBox(a, "إلى", to, false), margined(a, Ui.lpw(1)));
        pc.addView(dr, Ui.lp(Ui.MATCH, Ui.WRAP));
        body.addView(pc);

        // التبويبات
        LinearLayout tabs = Ui.row(a);
        tabs.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), Ui.dp(a, 10));
        String[] tn = {"الكل", "تم التسليم", "قيد التسليم", "فشل"};
        for (int i = 0; i < tn.length; i++) {
            final int t = i;
            TextView tc = chip(a, tn[i], tab == i, v -> { tab = t; limit = 150; a.show(); });
            tc.setContentDescription("تبويب " + tn[i]);
            tabs.addView(tc, margined(a, Ui.lpw(1)));
        }
        body.addView(tabs, Ui.lp(Ui.MATCH, Ui.WRAP));

        // خيارات السجل
        LinearLayout oc = Ui.card(a);
        oc.addView(Ui.item(a, "خيارات السجل", null, v -> options(a)));
        body.addView(oc);

        LinearLayout listBox = Ui.col(a);
        TextView loading = Ui.text(a, "جاري التحميل…", 14, Ui.SUB, false);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(0, Ui.dp(a, 30), 0, Ui.dp(a, 30));
        listBox.addView(loading, Ui.lp(Ui.MATCH, Ui.WRAP));
        body.addView(listBox, Ui.lp(Ui.MATCH, Ui.WRAP));

        final long f = from, t = to;
        final int tb = tab, lim = limit;
        java.util.function.BooleanSupplier ok = a.alive();
        Receivers.DATA.execute(() -> {
            if (!ok.getAsBoolean()) return;
            Contacts.preload(a);
            List<DLog.E> l = DLog.range(a, f, t, tb, lim + 1);
            Map<Integer, String> names = new HashMap<>();
            for (Sims.Line x : Sims.lines(a)) names.put(x.id, x.name);
            Map<Integer, LineIcon> icons = new HashMap<>();
            for (Integer s : names.keySet()) icons.put(s, LineIcon.of(a, s));
            Map<String, String> who = new HashMap<>();
            for (DLog.E e : l) if (e.address != null && !who.containsKey(e.address)) who.put(e.address, Contacts.display(a, e.address));
            a.runOnUiThread(() -> { if (ok.getAsBoolean()) fill(a, listBox, l, lim, names, icons, who); });
        });
    }

    private static void fill(MoreActivity a, LinearLayout box, List<DLog.E> l, int lim, Map<Integer, String> names,
                             Map<Integer, LineIcon> icons, Map<String, String> who) {
        box.removeAllViews();
        if (l.isEmpty()) {
            TextView t = Ui.text(a, "لا توجد رسائل في هذه الفترة", 15, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(a, 40), 0, Ui.dp(a, 40));
            box.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
            return;
        }
        long lastDay = Long.MIN_VALUE;
        int n = Math.min(l.size(), lim);
        List<Object> items = new java.util.ArrayList<>(); // عنوان يوم أو رسالة
        for (int i = 0; i < n; i++) {
            DLog.E e = l.get(i);
            long d = dayStart(e.queued);
            if (d != lastDay) { items.add(dayTitle(e.queued)); lastDay = d; }
            items.add(e);
        }
        LinearLayout cards = Ui.col(a);
        box.addView(cards, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.rows(cards, items.size(), false, a.alive(), i -> {
            if (items.get(i) instanceof String) return Ui.section(a, (String) items.get(i));
            DLog.E e = (DLog.E) items.get(i);
            String nm = who.containsKey(e.address) ? who.get(e.address) : e.address;
            LineIcon ic = icons.get(e.sub);
            View v = entry(a, e, nm == null ? "" : nm, names.get(e.sub), ic == null ? null : ic.copy());
            v.setLayoutParams(cardLp(a));
            return v;
        });
        if (l.size() > lim) {
            LinearLayout more = Ui.card(a);
            more.addView(Ui.item(a, "عرض المزيد", "الرسائل الأقدم في نفس الفترة", v -> { limit += 150; a.show(); }));
            box.addView(more);
        }
    }

    private static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP);
        p.setMargins(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 10));
        return p;
    }

    private static LinearLayout.LayoutParams margined(Context c, LinearLayout.LayoutParams p) {
        p.setMargins(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
        return p;
    }

    static TextView chip(Context c, String s, boolean sel, View.OnClickListener l) {
        TextView t = Ui.text(c, s, 13.5f, sel ? 0xFFFFFFFF : Ui.TEXT, sel);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(c, 6), Ui.dp(c, 9), Ui.dp(c, 6), Ui.dp(c, 9));
        t.setBackground(Ui.round(sel ? Ui.TOGGLE_ON : (Ui.dark ? 0xFF2E2E31 : 0xFFECECF1), Ui.dp(c, 18)));
        Ui.ripple(t, true);
        t.setOnClickListener(l);
        return t;
    }

    private static View dateBox(MoreActivity a, String label, long t, boolean isFrom) {
        LinearLayout b = Ui.col(a);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        b.setBackground(Ui.round(Ui.dark ? 0xFF2A2A2D : 0xFFF5F5F8, Ui.dp(a, 16)));
        b.addView(Ui.text(a, label, 12.5f, Ui.SUB, false));
        String v = quick < 0 && isFrom ? "أول رسالة" : date(t);
        b.addView(Ui.text(a, v, 15, Ui.dark ? 0xFF7DA6FF : Ui.TOGGLE_ON, true));
        b.setContentDescription((isFrom ? "من تاريخ " : "إلى تاريخ ") + v);
        Ui.ripple(b, true);
        b.setOnClickListener(v1 -> {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(quick < 0 && isFrom ? System.currentTimeMillis() - 30 * DAY : t);
            new DatePickerDialog(a, (dp, y, m, d) -> {
                Calendar s = Calendar.getInstance();
                s.set(y, m, d, 12, 0, 0);
                if (isFrom) from = dayStart(s.getTimeInMillis()); else to = dayEnd(s.getTimeInMillis());
                if (quick < 0 && !isFrom) from = 0;
                if (from > to) { long x = from; from = dayStart(to); to = dayEnd(x); }
                quick = 0; limit = 150;
                a.show();
            }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
        });
        return b;
    }

    // ---------------- بطاقة رسالة ----------------

    static View pill(Context c, DLog.E e) {
        int fg, bg, icon;
        switch (e.status) {
            case DLog.DELIVERED: fg = GREEN; bg = Ui.dark ? 0xFF143D35 : 0xFFE2F4EF; icon = Icons.CHECK; break;
            case DLog.FAILED: case DLog.SEND_FAILED: fg = RED; bg = Ui.dark ? 0xFF4A1F1F : 0xFFFBE6E6; icon = Icons.CLOSE; break;
            default: fg = Ui.dark ? 0xFFBDBDC2 : GRAYC; bg = Ui.dark ? 0xFF2E2E31 : 0xFFF1F1F4; icon = Icons.CLOCK;
        }
        LinearLayout p = Ui.row(c);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), Ui.dp(c, 10), Ui.dp(c, 2));
        p.setBackground(Ui.round(bg, Ui.dp(c, 10)));
        p.addView(new Icons(c, icon, fg), new LinearLayout.LayoutParams(Ui.dp(c, 15), Ui.dp(c, 15)));
        TextView t = Ui.text(c, DLog.statusName(e), 13, fg, true);
        t.setPadding(Ui.dp(c, 5), 0, 0, 0);
        p.addView(t);
        return p;
    }

    private static View kv(Context c, String k, CharSequence v, int vc) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(c, 3), 0, Ui.dp(c, 3));
        TextView kt = Ui.text(c, k, 13.5f, Ui.SUB, false);
        r.addView(kt, new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.WRAP));
        TextView vt = Ui.start(Ui.text(c, v, 13.5f, vc, false));
        r.addView(vt, Ui.lpw(1));
        return r;
    }

    private static View kvView(Context c, String k, View v) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(c, 3), 0, Ui.dp(c, 3));
        r.addView(Ui.text(c, k, 13.5f, Ui.SUB, false), new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.WRAP));
        r.addView(v, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        return r;
    }

    static View entry(MoreActivity a, DLog.E e, String name, String lineName, LineIcon icon) {
        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 24)));
        card.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 12));

        LinearLayout top = Ui.row(a);
        LinearLayout whoBox = Ui.col(a);
        whoBox.addView(Ui.start(Ui.oneLine(Ui.text(a, name, 16.5f, Ui.TEXT, true))));
        if (e.address != null && !e.address.equals(name)) whoBox.addView(Ui.start(Ui.text(a, e.address, 12.5f, Ui.SUB, false)));
        top.addView(whoBox, Ui.lpw(1));
        if (lineName != null) {
            LinearLayout ln = Ui.row(a);
            ln.setGravity(Gravity.CENTER_VERTICAL);
            if (icon != null) {
                View ic = new View(a);
                ic.setBackground(icon);
                ln.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 14), Ui.dp(a, 15)));
            }
            TextView lt = Ui.text(a, lineName, 12.5f, Ui.SUB, false);
            lt.setPadding(Ui.dp(a, 5), 0, 0, 0);
            ln.addView(lt);
            top.addView(ln);
        }
        card.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP));

        TextView bt = Ui.start(Ui.oneLine(Ui.text(a, "«" + (e.body == null ? "" : e.body) + "»", 14, Ui.TEXT, false)));
        bt.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 8));
        card.addView(bt, Ui.lp(Ui.MATCH, Ui.WRAP));

        LinearLayout box = Ui.col(a);
        box.setBackground(Ui.round(Ui.dark ? 0xFF2A2A2D : 0xFFF5F5F8, Ui.dp(a, 16)));
        box.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        long sentAt = e.sent > 0 ? e.sent : e.queued;
        box.addView(kv(a, "أُرسلت", clock(sentAt), Ui.TEXT));
        box.addView(kvView(a, "الحالة", pill(a, e)));
        long now = System.currentTimeMillis();
        if (e.status == DLog.DELIVERED) {
            box.addView(kv(a, "سُلّمت", e.done > 0 ? clockOn(e.done, sentAt) + " · بعد " + DLog.dur(e.done - sentAt)
                    : "— · لم يكن وقت التسليم يُسجَّل", Ui.TEXT));
        } else if (e.waiting()) {
            box.addView(kv(a, "سُلّمت", "— · ينتظر منذ " + DLog.dur(now - sentAt), Ui.TEXT));
        } else if (e.failed()) {
            box.addView(kv(a, "فشلت", e.done > 0 ? clockOn(e.done, sentAt) : "—", RED));
            box.addView(kv(a, "السبب", DLog.reason(e), Ui.TEXT));
        }
        card.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP));
        card.setContentDescription("رسالة إلى " + name + "، " + DLog.statusName(e));
        Ui.ripple(card, true);
        card.setOnClickListener(v -> a.startActivity(new Intent(a, MoreActivity.class).putExtra("screen", "dlogitem")
                .putExtra("lid", e.legacy ? -1L : e.id).putExtra("mid", e.msg)));
        return card;
    }

    // ---------------- الخيارات ----------------

    static void options(MoreActivity a) {
        LinearLayout box = Ui.col(a);
        AlertDialog[] h = new AlertDialog[1];
        box.addView(Ui.toggle(a, "طلب تقرير تسليم لكل رسالة", null, Prefs.on(a, Tones.DELIVERY, true), v -> Prefs.set(a, Tones.DELIVERY, v)));
        box.addView(Ui.toggle(a, "إشعار فشل التسليم", "و«لم يتم الإرسال» من الجوال", Tones.failNotifOn(a), v -> Prefs.set(a, Tones.FAIL_NOTIF, v)));
        box.addView(Ui.value(a, "نغمة فشل التسليم", Tones.toneName(a, Tones.FAIL_TONE), v -> {
            if (h[0] != null) h[0].dismiss();
            a.pickTone(Tones.FAIL_TONE, "نغمة فشل التسليم");
        }));
        box.addView(Ui.item(a, "مسح السجل", "لن تُحذف الرسائل نفسها", v -> {
            if (h[0] != null) h[0].dismiss();
            Ui.dialog(a, "مسح سجل التسليم؟", Ui.text(a, "ستُحذف أوقات التسليم المسجّلة. تبقى الرسائل في المحادثات كما هي.", 15, Ui.TEXT, false),
                    "مسح", () -> { DLog.clear(a); a.show(); }, "إلغاء");
        }));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        h[0] = Ui.dialog(a, "خيارات السجل", sv, null, null, "إغلاق");
    }

    // ---------------- تفاصيل رسالة ----------------

    /** نقطة ملونة وخط نازل لمراحل الرسالة. */
    static final class Dot extends View {
        private final int color; private final boolean last;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Dot(Context c, int color, boolean last) { super(c); this.color = color; this.last = last; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), r = Ui.dp(getContext(), 8), cy = Ui.dp(getContext(), 11);
            if (!last) {
                p.setColor(Ui.dark ? 0xFF3A3A3D : 0xFFDCDCE2);
                cv.drawRect(w / 2 - Ui.dp(getContext(), 1), cy, w / 2 + Ui.dp(getContext(), 1), getHeight(), p);
            }
            p.setColor(color);
            cv.drawCircle(w / 2, cy, r, p);
        }
    }

    private static View step(Context c, String title, String when, String sub, int color, boolean last) {
        LinearLayout r = Ui.row(c);
        r.addView(new Dot(c, color, last), new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.MATCH));
        LinearLayout tx = Ui.col(c);
        tx.setPadding(Ui.dp(c, 12), 0, 0, Ui.dp(c, last ? 4 : 18));
        LinearLayout line = Ui.row(c);
        line.addView(Ui.start(Ui.text(c, title, 15, Ui.TEXT, false)), Ui.lpw(1));
        if (when != null) line.addView(Ui.text(c, when, 13.5f, Ui.SUB, false));
        tx.addView(line, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (sub != null) tx.addView(Ui.start(Ui.text(c, sub, 12.5f, Ui.SUB, false)));
        r.addView(tx, Ui.lpw(1));
        return r;
    }

    private static View trow(Context c, String k, CharSequence v, int vc) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(c, 18), Ui.dp(c, 11), Ui.dp(c, 18), Ui.dp(c, 11));
        r.addView(Ui.text(c, k, 14.5f, Ui.SUB, false), Ui.lpw(1));
        r.addView(Ui.text(c, v, 14.5f, vc, false));
        return r;
    }

    static void item(MoreActivity a, long lid, long mid) {
        DLog.E e = lid >= 0 ? DLog.get(a, lid) : DLog.legacy(a, mid);
        LinearLayout body = Ui.settingsScreen(a, "تفاصيل التسليم");
        if (e == null) {
            body.addView(Ui.text(a, "الرسالة غير موجودة في السجل", 15, Ui.SUB, false));
            return;
        }
        String name = Contacts.display(a, e.address);
        long sentAt = e.sent > 0 ? e.sent : e.queued;

        LinearLayout c1 = Ui.card(a);
        c1.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        LinearLayout top = Ui.row(a);
        LinearLayout whoBox = Ui.col(a);
        whoBox.addView(Ui.start(Ui.text(a, name, 17, Ui.TEXT, true)));
        if (e.address != null && !e.address.equals(name)) whoBox.addView(Ui.start(Ui.text(a, e.address, 13, Ui.SUB, false)));
        top.addView(whoBox, Ui.lpw(1));
        top.addView(pill(a, e));
        c1.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout bw = Ui.row(a);
        bw.setGravity(Gravity.END);
        bw.setPadding(0, Ui.dp(a, 12), 0, 0);
        TextView bubble = Ui.text(a, e.body == null ? "" : e.body, 15.5f, 0xFFFFFFFF, false);
        bubble.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        bubble.setBackground(Ui.round(Ui.SENT, Ui.dp(a, 20)));
        bubble.setPadding(Ui.dp(a, 15), Ui.dp(a, 9), Ui.dp(a, 15), Ui.dp(a, 10));
        bubble.setMaxWidth((int) (a.getResources().getDisplayMetrics().widthPixels * 0.7f));
        bw.addView(bubble);
        c1.addView(bw, Ui.lp(Ui.MATCH, Ui.WRAP));
        body.addView(c1);

        body.addView(Ui.section(a, "مراحل الرسالة"));
        LinearLayout c2 = Ui.card(a);
        c2.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 10));
        int blue = Ui.TOGGLE_ON, gray = 0xFFC9C9D1;
        long now = System.currentTimeMillis();
        boolean callReply = !e.legacy && CallReply.isReplyLog(a, e.id);
        if (callReply) c2.addView(step(a, "رفضت المكالمة واخترت الرد", clock(e.queued), "من زر «رفض مع رسالة» في رسائلي", gray, false));
        else if (!e.legacy) c2.addView(step(a, "ضغطت إرسال", clock(e.queued), null, gray, false));
        switch (e.status) {
            case DLog.SEND_FAILED:
                c2.addView(step(a, "لم يتم الإرسال", e.done > 0 ? clockOn(e.done, e.queued) : null, "السبب: " + DLog.reason(e), RED, true));
                break;
            case DLog.QUEUED:
                c2.addView(step(a, "قيد الإرسال", null, "لم تخرج الرسالة من الجوال بعد", gray, true));
                break;
            default:
                c2.addView(step(a, "خرجت من جوالك واستلمتها الشبكة", clockOn(sentAt, e.queued), null, blue, false));
                if (e.status == DLog.DELIVERED)
                    c2.addView(step(a, "وصلت إلى جوال " + name, e.done > 0 ? clockOn(e.done, sentAt) : null,
                            e.done > 0 ? "تقرير تسليم من الشبكة ✓✓" : "لم يكن وقت التسليم يُسجَّل قبل سجل التسليم", GREEN, true));
                else if (e.status == DLog.FAILED)
                    c2.addView(step(a, "فشل التسليم", e.done > 0 ? clockOn(e.done, sentAt) : null,
                            "السبب: " + DLog.reason(e) + (e.legacy ? "" : String.format(Locale.ROOT, " (رمز الشبكة 0x%02X)", e.code)), RED, true));
                else if (e.status == DLog.PENDING)
                    c2.addView(step(a, "قيد التسليم", null, "ينتظر منذ " + DLog.dur(now - sentAt) + "، ولا تزال الشبكة تحاول إيصالها", gray, true));
                else if (e.legacy) // ما تسجلتش وقت الإرسال: «رسائلي» ما بعتهاش (أو قبل السجل)، فالإعداد ما يخصهاش
                    c2.addView(step(a, "أُرسلت دون طلب تقرير تسليم", null,
                            "لم تُرسل من «رسائلي»: أرسلها الجوال أو تطبيق آخر، مثل «رفض مع رسالة» من شاشة الاتصال، "
                                    + "أو أُرسلت قبل سجل التسليم. لم يُطلب لها تقرير، لذا لا ترسل الشبكة تقرير تسليم لها", gray, true));
                else
                    c2.addView(step(a, "أُرسلت بدون طلب تقرير تسليم", null, "فعّل «طلب تقرير تسليم» من خيارات السجل", gray, true));
        }
        body.addView(c2);

        body.addView(Ui.section(a, "التفاصيل"));
        LinearLayout c3 = Ui.card(a);
        if (callReply) c3.addView(trow(a, "النوع", "رد على مكالمة رفضتها", Ui.TEXT));
        if (e.sub >= 0) c3.addView(trow(a, "الخط", Sims.name(a, e.sub), Ui.TEXT));
        int len = e.body == null ? 0 : e.body.length();
        c3.addView(trow(a, "عدد الأجزاء", e.parts + " (" + len + " حرف)", Ui.TEXT));
        c3.addView(trow(a, "أُرسلت", date(sentAt) + " · " + clock(sentAt), Ui.TEXT));
        if (e.done > 0) c3.addView(trow(a, e.failed() ? "فشلت" : "سُلّمت", date(e.done) + " · " + clock(e.done), e.failed() ? RED : Ui.TEXT));
        if (e.status == DLog.DELIVERED && e.done > 0) c3.addView(trow(a, "مدة الوصول", DLog.dur(e.done - sentAt), Ui.TEXT));
        body.addView(c3);

        LinearLayout btns = Ui.row(a);
        btns.setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 20));
        final DLog.E fe = e;
        View.OnClickListener open = v -> {
            long th = Sms.threadId(a, fe.address);
            a.startActivity(new Intent(a, ChatActivity.class).putExtra("thread", th).putExtra("address", fe.address));
        };
        View.OnClickListener resend = v -> {
            Receivers.BG.execute(() -> Sms.send(a, fe.address, fe.body, fe.sub >= 0 ? fe.sub : Sims.forAddress(a, fe.address)));
            if (lid >= 0) Tones.cancelFail(a, lid);
            Ui.toast(a, "تمت إعادة الإرسال");
        };
        View.OnClickListener copy = v -> {
            String s = "إلى: " + name + " (" + fe.address + ")\nالرسالة: " + fe.body + "\nأُرسلت: " + date(sentAt) + " " + clock(sentAt)
                    + "\nالحالة: " + DLog.statusName(fe) + (fe.done > 0 ? "\n" + (fe.failed() ? "فشلت: " : "سُلّمت: ") + date(fe.done) + " " + clock(fe.done) : "")
                    + (fe.failed() ? "\nالسبب: " + DLog.reason(fe) : "");
            Notify.copy(a, "تقرير التسليم", s);
            Ui.toast(a, "تم نسخ التفاصيل");
        };
        if (e.failed()) { btns.addView(button(a, "إعادة الإرسال", true, resend), margined(a, Ui.lpw(1))); btns.addView(button(a, "فتح المحادثة", false, open), margined(a, Ui.lpw(1))); }
        else { btns.addView(button(a, "فتح المحادثة", true, open), margined(a, Ui.lpw(1))); btns.addView(button(a, "نسخ التفاصيل", false, copy), margined(a, Ui.lpw(1))); }
        body.addView(btns, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    private static TextView button(Context c, String s, boolean primary, View.OnClickListener l) {
        TextView t = Ui.text(c, s, 15.5f, primary ? 0xFFFFFFFF : Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(c, 13), 0, Ui.dp(c, 13));
        t.setBackground(Ui.round(primary ? Ui.TOGGLE_ON : Ui.CARD, Ui.dp(c, 24)));
        Ui.ripple(t, true);
        t.setOnClickListener(l);
        return t;
    }
}
