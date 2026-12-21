package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** رصيد وباقات كل خط من رسائل الشركات، تذكير قبل انتهاء الباقة، وعدّاد الرسائل لكل خط. */
final class Lines {
    private Lines() { }

    static final class L {
        Sims.Line line; LineParse.Info info = new LineParse.Info(); long last = -1; int op = -1; boolean roam;
    }

    // ---------------- الحساب ----------------
    static List<L> compute(Context c) {
        List<Sims.Line> lines = Sims.lines(c);
        List<L> out = new ArrayList<>();
        if (lines.isEmpty()) return out;
        int roam = Sims.roamingLine(c);
        Map<Integer, List<String>> bodies = new HashMap<>();
        Map<Integer, List<Long>> dates = new HashMap<>();
        Map<Integer, Integer> ops = new HashMap<>();
        for (Sms.Msg m : Sms.all(c, true)) { // الأحدث أولاً
            if (Parse.category(m.address, m.body, false) != Parse.TELECOM) continue;
            int sub = m.sub;
            boolean known = false;
            for (Sims.Line x : lines) if (x.id == sub) known = true;
            if (!known) { if (lines.size() == 1) sub = lines.get(0).id; else continue; }
            bodies.computeIfAbsent(sub, k -> new ArrayList<>()).add(m.body);
            dates.computeIfAbsent(sub, k -> new ArrayList<>()).add(m.date);
            if (!ops.containsKey(sub)) {
                int op = Parse.operator(m.address + " " + m.body);
                if (op >= 0) ops.put(sub, op);
            }
        }
        for (Sims.Line x : lines) {
            L l = new L();
            l.line = x; l.roam = x.id == roam;
            List<String> b = bodies.get(x.id);
            if (b != null) { l.info = LineParse.latest(b, dates.get(x.id)); l.last = dates.get(x.id).get(0); }
            l.op = Parse.operator(x.simName == null ? "" : x.simName);
            if (l.op < 0 && ops.containsKey(x.id)) l.op = ops.get(x.id);
            out.add(l);
        }
        return out;
    }

    static int remindDays(Context c, int sub) { return Prefs.get(c).getInt("bundle_remind_" + sub, 1); }

    // ---------------- التذكير قبل انتهاء الباقة ----------------
    private static PendingIntent pi(Context c, int sub) {
        Intent i = new Intent(c, Receivers.Alarm.class).putExtra("id", (long) sub).putExtra("kind", "bundle").setData(Uri.parse("rasaili://bundle/" + sub));
        return PendingIntent.getBroadcast(c, 800000 + Math.max(0, sub % 10000), i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** أقرب باقة تنتهي في المستقبل. */
    static LineParse.Bundle soonest(L l) {
        LineParse.Bundle best = null;
        long now = System.currentTimeMillis();
        for (LineParse.Bundle b : l.info.bundles) if (b.expiry > now && (best == null || b.expiry < best.expiry)) best = b;
        return best;
    }

    static void scheduleAll(Context c) { scheduleAll(c, false); }

    /** withSms: جات رسالة من الشركة توا، فتذكير الباقة (لو حان) يطلع بدون صوت والصوت لنغمة الرسالة. */
    static void scheduleAll(Context c, boolean withSms) {
        long now = System.currentTimeMillis();
        for (L l : compute(c)) {
            int sub = l.line.id;
            PendingIntent p = pi(c, sub);
            LineParse.Bundle b = soonest(l);
            int days = remindDays(c, sub);
            if (b == null || days <= 0) { c.getSystemService(AlarmManager.class).cancel(p); continue; }
            Calendar at = Calendar.getInstance();
            at.setTimeInMillis(b.expiry);
            at.add(Calendar.DAY_OF_MONTH, -days);
            at.set(Calendar.HOUR_OF_DAY, 9); at.set(Calendar.MINUTE, 0); at.set(Calendar.SECOND, 0); at.set(Calendar.MILLISECOND, 0);
            if (at.getTimeInMillis() > now) Receivers.exact(c, at.getTimeInMillis(), p);
            else if (Prefs.get(c).getLong("bundle_done_" + sub, -1) != b.expiry) fire(c, sub, withSms); // الموعد فات والباقة لسه ما انتهتش
        }
    }

    static void fire(Context c, int sub) { fire(c, sub, false); }

    static void fire(Context c, int sub, boolean withSms) {
        for (L l : compute(c)) {
            if (l.line.id != sub) continue;
            LineParse.Bundle b = soonest(l);
            if (b == null || remindDays(c, sub) <= 0) return;
            if (Prefs.get(c).getLong("bundle_done_" + sub, -1) == b.expiry) return;
            Prefs.get(c).edit().putLong("bundle_done_" + sub, b.expiry).apply();
            String left = Double.isNaN(b.left) ? "" : "متبقي " + LineParse.amount(b, b.left) + " · ";
            Notify.bundle(c, sub, "باقة " + l.line.name + " " + endsIn(b.expiry), left + "المس للتعبئة", withSms);
            return;
        }
    }

    static int daysUntil(long t) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(t);
        for (Calendar x : new Calendar[]{a, b}) { x.set(Calendar.HOUR_OF_DAY, 12); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0); }
        return (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
    }

    static String endsIn(long t) {
        int d = daysUntil(t);
        if (d < 0) return "انتهت";
        if (d == 0) return "تنتهي اليوم";
        if (d == 1) return "تنتهي بكرة";
        if (d == 2) return "تنتهي بعد يومين";
        return "تنتهي بعد " + d + (d <= 10 ? " أيام" : " يوم");
    }

    // ---------------- عدّاد الرسائل ----------------
    /** لكل خط: {مرسلة، واردة، فشلت} في الفترة [from, to). الخط غير المعروف = -1. */
    static Map<Integer, int[]> counts(Context c, long from, long to) {
        Map<Integer, int[]> m = new HashMap<>();
        Cursor cur = null;
        try {
            try {
                cur = c.getContentResolver().query(Sms.ALL, new String[]{"type", "sub_id"}, "date>=? AND date<?", new String[]{"" + from, "" + to}, null);
            } catch (Exception e) {
                cur = c.getContentResolver().query(Sms.ALL, new String[]{"type", "-1 AS sub_id"}, "date>=? AND date<?", new String[]{"" + from, "" + to}, null);
            }
            while (cur != null && cur.moveToNext()) {
                int type = cur.getInt(0), sub = cur.isNull(1) ? -1 : cur.getInt(1);
                int[] v = m.computeIfAbsent(sub, k -> new int[3]);
                if (type == Sms.SENT || type == Sms.OUTBOX || type == Sms.QUEUED) v[0]++;
                else if (type == Sms.INBOX) v[1]++;
                else if (type == Sms.FAILED) v[2]++;
            }
        } catch (Exception ignored) {
        } finally { if (cur != null) cur.close(); }
        return m;
    }

    static long monthStart(int offset) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MONTH, offset);
        return c.getTimeInMillis();
    }

    /** مرسلة هذا الشهر لكل خط (لنافذة «الإرسال بأي خط؟»). خط مجهول ينحسب على الخط الوحيد. */
    static Map<Integer, Integer> sentThisMonth(Context c, List<Sims.Line> lines) {
        Map<Integer, int[]> m = counts(c, monthStart(0), monthStart(1));
        Map<Integer, Integer> out = new HashMap<>();
        for (Map.Entry<Integer, int[]> e : m.entrySet()) {
            int sub = e.getKey();
            if (lines.size() == 1 && sub < 0) sub = lines.get(0).id;
            out.merge(sub, e.getValue()[0], Integer::sum);
        }
        return out;
    }

    // ---------------- الواجهة ----------------
    static final class Bar extends View {
        float frac; int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bar(Context c, float frac, int color) { super(c); this.frac = Math.max(0, Math.min(1, frac)); this.color = color; }
        @Override protected void onDraw(Canvas cv) {
            float h = getHeight(), w = getWidth(), r = h / 2;
            p.setColor(Ui.dark ? 0xFF3A3A3C : 0xFFE3E3E8);
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            if (frac <= 0) return;
            p.setColor(color);
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float fw = Math.max(h, w * frac);
            cv.drawRoundRect(rtl ? new RectF(w - fw, 0, w, h) : new RectF(0, 0, fw, h), r, r, p);
        }
    }

    private static LinearLayout tile(Activity a, String label, String big, String unit, String sub, int subColor, View extra) {
        LinearLayout t = Ui.col(a);
        t.setBackground(Ui.round(Ui.dark ? 0xFF232325 : 0xFFF2F2F5, Ui.dp(a, 18)));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        t.addView(Ui.start(Ui.text(a, label, 12.5f, Ui.SUB, false)));
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.BOTTOM | Gravity.START);
        TextView b = Ui.text(a, big, big.length() > 9 ? 17 : 20, Ui.TEXT, true);
        b.setTextDirection(View.TEXT_DIRECTION_RTL);
        r.addView(b);
        if (unit != null) {
            TextView u = Ui.text(a, " " + unit, 13, Ui.SUB, false);
            u.setPadding(0, 0, 0, Ui.dp(a, 3));
            r.addView(u);
        }
        t.addView(r);
        if (extra != null) {
            LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.dp(a, 6));
            p.topMargin = Ui.dp(a, 6);
            t.addView(extra, p);
        }
        if (sub != null) {
            TextView s = Ui.start(Ui.text(a, sub, 12, subColor, false));
            s.setPadding(0, Ui.dp(a, 5), 0, 0);
            t.addView(s);
        }
        return t;
    }

    static String bundleBig(LineParse.Bundle b) {
        if (!Double.isNaN(b.left) && !Double.isNaN(b.total) && b.total > b.left + 0.001)
            return LineParse.amount(b, b.left) + " من " + LineParse.trim(b.kind == LineParse.DATA && b.total >= 1024 ? b.total / 1024 : b.total);
        if (!Double.isNaN(b.left)) return LineParse.amount(b, b.left);
        if (!Double.isNaN(b.total)) return LineParse.amount(b, b.total);
        return "—";
    }

    static String expiryText(long exp) {
        if (exp <= 0) return null;
        return "تنتهي " + Rows.latinDigits(new java.text.SimpleDateFormat("d MMMM", new java.util.Locale("ar")).format(exp))
                + " · " + endsIn(exp).replace("تنتهي ", "");
    }

    /** بطاقة خط كاملة: الرصيد، الباقات، «تعبئة كرت» و«تذكير». */
    static View card(Activity a, L l, Runnable changed) {
        LinearLayout card = Ui.card(a);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        LinearLayout head = Ui.row(a);
        View ic = new View(a);
        ic.setBackground(LineIcon.of(a, l.line.id));
        head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 22)));
        TextView nm = Ui.text(a, l.line.name, 17, Ui.TEXT, true);
        nm.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
        head.addView(nm);
        if (l.roam) head.addView(Ui.text(a, "خط التجوال", 12.5f, 0xFFE35A16, false));
        head.addView(new View(a), Ui.lpw(1));
        if (l.last > 0) head.addView(Ui.text(a, "تحدّث " + Rows.when(a, l.last), 12, Ui.SUB, false));
        card.addView(head);

        LineParse.Info in = l.info;
        if (Double.isNaN(in.balance) && in.bundles.isEmpty()) {
            TextView e = Ui.start(Ui.text(a, "ما وصلتش رسالة رصيد على الخط هذا بعد. لما تجيك رسالة رصيد أو باقة من الشركة يتحدّث هنا وحده.", 13.5f, Ui.SUB, false));
            e.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 4));
            card.addView(e);
        } else {
            List<View> tiles = new ArrayList<>();
            if (!Double.isNaN(in.balance)) {
                String sub = in.balanceExpiry > 0 ? "صالح حتى " + Rows.latinDigits(new java.text.SimpleDateFormat("d MMMM", new java.util.Locale("ar")).format(in.balanceExpiry)) : null;
                tiles.add(tile(a, "الرصيد", Ui.money(in.balance), "د.ل", sub, Ui.SUB, null));
            }
            for (LineParse.Bundle b : in.bundles) {
                Bar bar = null;
                if (!Double.isNaN(b.left) && !Double.isNaN(b.total) && b.total > 0) bar = new Bar(a, (float) (b.left / b.total), 0xFF1AAB93);
                int d = b.expiry > 0 ? daysUntil(b.expiry) : 99;
                tiles.add(tile(a, LineParse.kindName(b.kind), bundleBig(b), null, expiryText(b.expiry), d <= 1 ? Ui.RED : Ui.SUB, bar));
            }
            for (int i = 0; i < tiles.size(); i += 2) {
                LinearLayout row = Ui.row(a);
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams p1 = Ui.lpw(1);
                p1.setMarginEnd(Ui.dp(a, 8));
                row.addView(tiles.get(i), p1);
                if (i + 1 < tiles.size()) row.addView(tiles.get(i + 1), Ui.lpw(1));
                else row.addView(new View(a), Ui.lpw(1));
                LinearLayout.LayoutParams rp = Ui.lp(Ui.MATCH, Ui.WRAP);
                rp.topMargin = Ui.dp(a, 10);
                card.addView(row, rp);
            }
        }
        LinearLayout btns = Ui.row(a);
        TextView fill = button(a, "تعبئة كرت", true);
        fill.setOnClickListener(v -> recharge(a, l));
        int days = remindDays(a, l.line.id);
        TextView rem = button(a, days <= 0 ? "تذكير: بدون" : days == 1 ? "تذكير: قبل يوم" : "تذكير: قبل يومين", false);
        rem.setOnClickListener(v -> Ui.choose(a, "تذكير قبل انتهاء الباقة", new String[]{"قبل يوم", "قبل يومين", "بدون تذكير"}, k -> {
            Prefs.get(a).edit().putInt("bundle_remind_" + l.line.id, k == 0 ? 1 : k == 1 ? 2 : 0).remove("bundle_done_" + l.line.id).apply();
            Receivers.BG.execute(() -> scheduleAll(a.getApplicationContext()));
            if (changed != null) changed.run();
        }));
        LinearLayout.LayoutParams bp = Ui.lpw(1);
        bp.setMarginEnd(Ui.dp(a, 8));
        btns.addView(fill, bp);
        btns.addView(rem, Ui.lpw(1));
        LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.WRAP);
        lp.topMargin = Ui.dp(a, 12);
        card.addView(btns, lp);
        return card;
    }

    static TextView button(Activity a, String s, boolean primary) {
        TextView b = Ui.text(a, s, 15, primary ? 0xFFFFFFFF : Ui.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(primary ? Ui.TOGGLE_ON : (Ui.dark ? 0xFF2E2E31 : 0xFFE9E9EE), Ui.dp(a, 20)));
        b.setPadding(Ui.dp(a, 10), Ui.dp(a, 11), Ui.dp(a, 10), Ui.dp(a, 11));
        Ui.ripple(b, true);
        return b;
    }

    /** تعبئة كرت من خط معيّن: رقم الكرت (آخر كرت وصلك جاهز) ثم كود الشركة في لوحة الاتصال. */
    static void recharge(Activity a, L l) {
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint("رقم الكرت");
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SUB);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        Receivers.FAST.execute(() -> {
            String last = null;
            long since = System.currentTimeMillis() - 3L * 24 * 3600 * 1000;
            for (Sms.Msg m : Sms.all(a, true)) {
                if (m.date < since) break;
                String cc = Parse.cardCode(m.body);
                if (cc != null && (l.op < 0 || Parse.operator(m.body) < 0 || Parse.operator(m.body) == l.op)) { last = cc; break; }
            }
            final String lc = last;
            if (lc != null) a.runOnUiThread(() -> { if (e.length() == 0) e.setText(lc); });
        });
        Ui.dialog(a, "تعبئة كرت · " + l.line.name, e, "تعبئة", () -> {
            String card = Parse.norm(e.getText().toString()).replaceAll("\\D", "");
            if (card.length() < 10) { Ui.toast(a, "اكتب رقم الكرت كامل"); return; }
            if (l.op >= 0) dial(a, Parse.rechargeUssd(l.op, card));
            else Ui.choose(a, "شركة الخط", new String[]{"ليبيانا", "المدار"}, k -> dial(a, Parse.rechargeUssd(k == 0 ? 1 : 0, card)));
        }, "إلغاء");
    }

    private static void dial(Activity a, String ussd) {
        if (ussd == null) return;
        try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ussd)))); }
        catch (Exception ex) { Ui.toast(a, "لوحة الاتصال غير متاحة"); }
    }

    /** ملخص قصير للبطاقة الصغيرة في تبويب «الشركات». */
    static String miniSub(Context c, L l) {
        LineParse.Bundle b = l.info.bundles.isEmpty() ? null : l.info.bundles.get(0);
        if (b != null) {
            String s = Double.isNaN(b.left) ? LineParse.kindName(b.kind) : "باقي " + LineParse.amount(b, b.left);
            if (b.expiry > 0) s += " · " + endsIn(b.expiry);
            return s;
        }
        if (l.last > 0) return "تحدّث " + Rows.when(c, l.last);
        return "ما فيش رسالة رصيد بعد";
    }
}
