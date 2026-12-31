package ly.emad.rasaili;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** ملخص الحسابات بدقة (حسب الجهة، حساباتي، المكررة) وشاشة الراتب وإشعاره. */
final class Money {
    private Money() { }

    static final int GREEN = 0xFF1AAB93;

    // ---------------- الإعدادات ----------------
    static List<String> ownList(Context c) {
        List<String> l = new ArrayList<>();
        for (String s : Prefs.get(c).getString("own_list", "").split("\n")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l;
    }

    static void setOwnList(Context c, List<String> l) { Prefs.get(c).edit().putString("own_list", String.join("\n", l)).apply(); }

    static Ledger.Own own(Context c) {
        Ledger.Own o = new Ledger.Own();
        for (String s : ownList(c)) o.add(s);
        return o;
    }

    static String[] salaryWords(Context c) {
        String w = Prefs.get(c).getString("salary_words", "راتب\nمرتب\nرواتب\nمرتبات");
        List<String> l = new ArrayList<>();
        for (String s : w.split("[\n،,]")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l.toArray(new String[0]);
    }

    static String salaryBank(Context c) { return Prefs.get(c).getString("salary_bank", ""); }

    // ---------------- البيانات ----------------
    /** الحركات بعد الحساب، مربوطة بلقطة الرسائل وبالضبط اللي انحسبت به. القائمة لا تتغير بعد نشرها. */
    private static final class Ready { Inbox.Snap snap; String key; List<Ledger.Tx> list; }
    private static volatile Ready ready;

    private static String settingsKey(Context c) { return String.join("\n", ownList(c)) + "\u0000" + String.join("\n", salaryWords(c)); }

    /** حركات كل المصارف، بعد التأكد من مخزن الرسائل. نفس القائمة ترجع لو لم يتغير شيء. */
    static synchronized List<Ledger.Tx> prepared(Context c) {
        Inbox.Snap s = Inbox.now(c);
        String k = settingsKey(c);
        Ready r = ready;
        if (r != null && r.snap == s && r.key.equals(k)) return r.list;
        r = new Ready();
        r.snap = s; r.key = k; r.list = Collections.unmodifiableList(Ledger.prepare(s.bank, own(c), salaryWords(c)));
        ready = r;
        return r.list;
    }

    /** آخر حركات محسوبة بنفس الضبط، فوراً وبدون قراءة المخزن، أو null. تُعرض أولاً، وبعدها prepared تصحّح لو وصل جديد. */
    static List<Ledger.Tx> cached(Context c) {
        Ready r = ready;
        return r != null && r.key.equals(settingsKey(c)) ? r.list : null;
    }

    static synchronized void forget() { ready = null; }

    /** يعرض المحسوب فوراً لو موجود، ثم يتأكد من المخزن ويعيد العرض فقط لو تغيّر شيء. */
    private static void show(MoreActivity a, LinearLayout host, BiConsumer<List<Ledger.Tx>, Boolean> fill) {
        List<Ledger.Tx> had = cached(a);
        if (had != null) fill.accept(had, false); else a.waiting(host);
        List<Ledger.Tx>[] on = new List[]{had};
        a.live(() -> prepared(a), l -> {
            if (l == on[0]) return;
            boolean first = on[0] == null;
            on[0] = l;
            host.removeAllViews();
            fill.accept(l, !first);
        });
    }

    static long[] monthRange(int offset) {
        Calendar a = Calendar.getInstance();
        a.set(Calendar.DAY_OF_MONTH, 1); a.set(Calendar.HOUR_OF_DAY, 0); a.set(Calendar.MINUTE, 0); a.set(Calendar.SECOND, 0); a.set(Calendar.MILLISECOND, 0);
        a.add(Calendar.MONTH, offset);
        Calendar b = (Calendar) a.clone();
        b.add(Calendar.MONTH, 1);
        return new long[]{a.getTimeInMillis(), b.getTimeInMillis()};
    }

    static String monthName(int year, int month) {
        Calendar c = Calendar.getInstance(); c.clear(); c.set(year, month, 1);
        return Rows.fmt("MMMM", Rows.AR, c.getTimeInMillis());
    }

    // ---------------- إشعار الراتب ----------------
    /** رسالة مصرف وصلت: لو هي راتب، إشعار بالمبلغ والفرق عن الشهر اللي فات. */
    static void onBankSms(Context c, String address, String body, long date) {
        if (!Prefs.on(c, "salary_notify", true)) return;
        String[] words = salaryWords(c);
        if (!Parse.isSalary(body, words)) return;
        String bank = Contacts.display(c, address), filter = salaryBank(c);
        if (!filter.isEmpty() && !filter.equalsIgnoreCase(bank) && !filter.equalsIgnoreCase(address)) return;
        double amt = Parse.amount(body);
        if (Double.isNaN(amt)) return;
        List<Ledger.Tx> p = prepared(c);
        for (Ledger.Tx t : p) if (t.date == date && t.body.equals(body) && t.state != Ledger.COUNTED) return; // مكررة أو من حسابي
        List<Ledger.Salary> s = Ledger.salaries(p, filter);
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(date);
        Ledger.Salary cur = null;
        for (Ledger.Salary x : s) if (x.year == cal.get(Calendar.YEAR) && x.month == cal.get(Calendar.MONTH)) cur = x;
        Ledger.Salary prev = cur == null ? null : Ledger.previous(s, cur);
        double shown = cur != null ? cur.amount : amt;
        Notify.salary(c, bank, shown, prev == null ? Double.NaN : shown - prev.amount);
    }

    // ---------------- شاشة الملخص ----------------
    static void summary(MoreActivity a) {
        LinearLayout body = Ui.settingsScreen(a, "ملخص الحسابات");
        Calendar month = Calendar.getInstance();
        month.add(Calendar.MONTH, a.monthOffset);
        body.addView(monthNav(a, month));
        LinearLayout host = Ui.col(a);
        body.addView(host);
        long[] r = monthRange(a.monthOffset);
        show(a, host, (p, again) -> fillSummary(a, host, Ledger.month(p, r[0], r[1]), Ledger.salaries(p, salaryBank(a)), again));
    }

    static View monthNav(MoreActivity a, Calendar month) {
        LinearLayout nav = Ui.row(a);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(0, 0, 0, Ui.dp(a, 10));
        TextView prev = Ui.text(a, "‹ السابق", 15, Ui.LINK, false);
        prev.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        prev.setOnClickListener(v -> { a.monthOffset--; a.show(); });
        TextView next = Ui.text(a, "التالي ›", 15, a.monthOffset < 0 ? Ui.LINK : Ui.DIVIDER, false);
        next.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        next.setOnClickListener(v -> { if (a.monthOffset < 0) { a.monthOffset++; a.show(); } });
        TextView title = Ui.text(a, Rows.fmt("MMMM yyyy", Rows.AR, month.getTimeInMillis()), 17, Ui.TEXT, true);
        nav.addView(next); nav.addView(title); nav.addView(prev);
        return nav;
    }

    private static void fillSummary(MoreActivity a, LinearLayout host, Ledger.Month m, List<Ledger.Salary> sal, boolean again) {
        LinearLayout tot = Ui.card(a);
        tot.setPadding(Ui.dp(a, 22), Ui.dp(a, 16), Ui.dp(a, 22), Ui.dp(a, 16));
        tot.addView(Ui.text(a, "مجموع الشهر", 13, Ui.SUB, false));
        LinearLayout r = Ui.row(a);
        r.addView(a.stat("الدخل", "+" + Ui.money(m.in), GREEN), Ui.lpw(1));
        r.addView(a.stat("المصروف", "−" + Ui.money(m.out), Ui.BADGE), Ui.lpw(1));
        r.addView(a.stat("الصافي", Ui.money(m.in - m.out), Ui.TEXT), Ui.lpw(1));
        tot.addView(r);
        host.addView(tot);

        // الحركات اللي ما انحسبتش
        if (!m.excluded.isEmpty()) {
            LinearLayout w = Ui.card(a);
            w.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 12));
            LinearLayout top = Ui.row(a);
            top.setGravity(Gravity.TOP);
            TextView bang = Ui.text(a, "!", 15, 0xFFE0A12B, true);
            bang.setGravity(Gravity.CENTER);
            bang.setBackground(Ui.oval(Ui.dark ? 0xFF3A3020 : 0xFFFFF4DF));
            top.addView(bang, new LinearLayout.LayoutParams(Ui.dp(a, 28), Ui.dp(a, 28)));
            LinearLayout tx = Ui.col(a);
            tx.setPaddingRelative(Ui.dp(a, 12), 0, 0, 0);
            int n = m.excluded.size();
            tx.addView(Ui.start(Ui.text(a, "لم تُحتسب " + (n == 1 ? "حركة واحدة" : n == 2 ? "حركتان" : n <= 10 ? n + " حركات" : n + " حركة") + " هذا الشهر:", 15, Ui.TEXT, false)));
            int dup = m.excludedCount(Ledger.DUPLICATE), oo = m.excludedCount(Ledger.OWN_OUT), oi = m.excludedCount(Ledger.OWN_IN);
            if (dup > 0) tx.addView(bullet(a, (dup == 1 ? "حركة مكررة" : dup == 2 ? "حركتان مكررتان" : dup + " حركات مكررة") + " (نفس الرسالة خلال دقائق)"));
            if (oo > 0) tx.addView(bullet(a, "تحويل إلى حساباتك " + Ui.money(m.excludedSum(Ledger.OWN_OUT))));
            if (oi > 0) tx.addView(bullet(a, "إيداع من حساباتك " + Ui.money(m.excludedSum(Ledger.OWN_IN))));
            TextView link = Ui.start(Ui.text(a, "عرض الحركات التي لم تُحتسب", 14.5f, Ui.LINK, true));
            link.setPadding(0, Ui.dp(a, 8), 0, 0);
            link.setOnClickListener(v -> a.startActivity(new Intent(a, MoreActivity.class).putExtra("screen", "excluded").putExtra("month", a.monthOffset)));
            tx.addView(link);
            top.addView(tx, Ui.lpw(1));
            w.addView(top);
            host.addView(w);
        }

        // المصروف حسب الجهة
        if (!m.payees.isEmpty()) {
            host.addView(Ui.section(a, "المصروف حسب الجهة (لصالح)"));
            LinearLayout pc = Ui.card(a);
            Ui.rows(pc, m.payees.size() * 2 - 1, again, a.alive(), i -> i % 2 == 1 ? Ui.divider(a) : payeeRow(a, m.payees.get(i / 2), m.out));
            host.addView(pc);
            TextView note = Ui.start(Ui.text(a, "الاسم مأخوذ من النص الذي يلي «لصالح» في رسالة المصرف. المس أي جهة لعرض حركاتها.", 12.5f, Ui.SUB, false));
            note.setPadding(Ui.dp(a, 28), 0, Ui.dp(a, 28), Ui.dp(a, 12));
            host.addView(note);
        }

        // الراتب
        host.addView(Ui.section(a, "الراتب"));
        LinearLayout sc = Ui.card(a);
        if (sal.isEmpty()) sc.addView(Ui.item(a, "الراتب", "لم يُعثر على إيداع راتب بعد · المس لضبط طريقة التعرّف عليه", v -> a.go("salary")));
        else {
            Ledger.Salary last = sal.get(sal.size() - 1);
            sc.addView(Ui.value(a, "راتب " + monthName(last.year, last.month) + " · " + Ui.money(last.amount) + " د.ل",
                    "أُودع " + Rows.when(a, last.date) + " · آخر 6 أشهر", v -> a.go("salary")));
        }
        host.addView(sc);

        // حساباتي
        host.addView(ownCard(a));

        if (m.banks.isEmpty()) return;
        host.addView(Ui.section(a, "المصارف"));
        LinearLayout bc = Ui.card(a);
        for (Ledger.Bank b : m.banks.values())
            bc.addView(Ui.item(a, b.name, "آخر رصيد: " + Ui.money(b.balance) + " · خصم " + Ui.money(b.out) + " · إيداع " + Ui.money(b.in), null));
        host.addView(bc);
        if (!m.counted.isEmpty()) {
            host.addView(Ui.section(a, "الحركات"));
            LinearLayout tc = Ui.card(a);
            Ui.rows(tc, m.counted.size(), again, a.alive(), i -> txRow(a, m.counted.get(i), null));
            host.addView(tc);
        }
    }

    private static TextView bullet(Context a, String s) {
        TextView t = Ui.start(Ui.text(a, "· " + s, 14, Ui.TEXT, false));
        t.setPadding(0, Ui.dp(a, 3), 0, 0);
        return t;
    }

    private static View payeeRow(MoreActivity a, Ledger.Payee p, double total) {
        LinearLayout row = Ui.col(a);
        row.setPadding(Ui.dp(a, 20), Ui.dp(a, 12), Ui.dp(a, 20), Ui.dp(a, 12));
        LinearLayout top = Ui.row(a);
        LinearLayout tx = Ui.col(a);
        tx.addView(Ui.start(Ui.oneLine(Ui.text(a, p.name, 15.5f, Ui.TEXT, true))));
        int pct = total > 0 ? (int) Math.round(p.sum * 100 / total) : 0;
        tx.addView(Ui.start(Ui.text(a, (p.count == 1 ? "حركة" : p.count == 2 ? "حركتان" : p.count + " حركات") + " · " + pct + "%", 12.5f, Ui.SUB, false)));
        top.addView(tx, Ui.lpw(1));
        TextView amt = Ui.text(a, "−" + Ui.money(p.sum), 15.5f, Ui.BADGE, true);
        amt.setTextDirection(View.TEXT_DIRECTION_LTR);
        top.addView(amt);
        row.addView(top);
        Lines.Bar bar = new Lines.Bar(a, total > 0 ? (float) (p.sum / total) : 0, Ui.BADGE);
        LinearLayout.LayoutParams bp = Ui.lp(Ui.MATCH, Ui.dp(a, 6));
        bp.topMargin = Ui.dp(a, 8);
        row.addView(bar, bp);
        row.setContentDescription("جهة " + p.name);
        Ui.ripple(row, true);
        row.setOnClickListener(v -> a.startActivity(new Intent(a, MoreActivity.class).putExtra("screen", "payee").putExtra("key", p.key).putExtra("month", a.monthOffset)));
        return row;
    }

    private static View txRow(MoreActivity a, Ledger.Tx t, String tag) {
        boolean neg = t.dir < 0;
        LinearLayout row = Ui.row(a);
        row.setPadding(Ui.dp(a, 22), Ui.dp(a, 11), Ui.dp(a, 22), Ui.dp(a, 11));
        LinearLayout tcol = Ui.col(a);
        tcol.addView(Ui.start(Ui.text(a, t.payee != null ? t.payee + " · " + t.bank : t.bank, 15, Ui.TEXT, false)));
        tcol.addView(Ui.start(Ui.text(a, whenTime(a, t.date) + (tag == null ? "" : " · " + tag), 12, tag == null ? Ui.SUB : 0xFFE0A12B, false)));
        row.addView(tcol, Ui.lpw(1));
        TextView amt = Ui.text(a, (neg ? "−" : "+") + Ui.money(t.amount), 15.5f, tag != null ? Ui.SUB : neg ? Ui.BADGE : GREEN, true);
        amt.setTextDirection(View.TEXT_DIRECTION_LTR);
        row.addView(amt);
        Ui.ripple(row, true);
        row.setOnClickListener(v -> a.startActivity(new Intent(a, ChatActivity.class).putExtra("thread", t.thread).putExtra("address", t.address).putExtra("focus", t.id)));
        return row;
    }

    /** «1:56 ص» لليوم، و«20 ديسمبر 1:56 ص» لغيره. */
    static String whenTime(Context c, long t) {
        return android.text.format.DateUtils.isToday(t) ? Rows.time(t) : Rows.when(c, t) + " " + Rows.time(t);
    }

    // ---------------- حساباتي ----------------
    private static View ownCard(MoreActivity a) {
        LinearLayout c = Ui.card(a);
        c.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
        c.addView(Ui.start(Ui.text(a, "حساباتي", 16, Ui.TEXT, true)));
        c.addView(Ui.start(Ui.text(a, "إذا ورد أحدها بعد «لصالح»، لا تُحتسب الحركة مصروفاً. والإيداع الذي يصلك من حسابك الآخر لا يُحتسب دخلاً.", 12.5f, Ui.SUB, false)));
        List<String> l = ownList(a);
        LinearLayout row = null;
        int k = 0;
        List<String> items = new ArrayList<>(l);
        items.add(null); // زر الإضافة
        for (String s : items) {
            if (k % 2 == 0) { row = Ui.row(a); LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP); p.topMargin = Ui.dp(a, 8); c.addView(row, p); }
            k++;
            TextView chip;
            if (s == null) {
                chip = Ui.text(a, "+ إضافة", 14, Ui.LINK, true);
                chip.setBackground(Ui.round(Ui.dark ? 0xFF1E2A45 : 0xFFEEF3FF, Ui.dp(a, 16)));
                chip.setContentDescription("إضافة حساب");
                chip.setOnClickListener(v -> addOwn(a));
            } else {
                String d = Parse.norm(s).replaceAll("\\D", "");
                String shown = d.length() >= 4 && !s.matches("(?s).*\\p{L}.*") ? "حساب ****" + d.substring(d.length() - 4) : s;
                chip = Ui.oneLine(Ui.text(a, shown + "  ×", 14, Ui.TEXT, false));
                chip.setBackground(Ui.round(Ui.dark ? 0xFF2E2E31 : 0xFFEFEFF3, Ui.dp(a, 16)));
                chip.setContentDescription("حذف " + shown);
                chip.setOnClickListener(v -> Ui.dialog(a, "حذف «" + shown + "» من حساباتي؟", null, "حذف", () -> {
                    List<String> n = ownList(a); n.remove(s); setOwnList(a, n); a.show();
                }, "إلغاء"));
            }
            chip.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
            LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP);
            p.setMarginEnd(Ui.dp(a, 8));
            row.addView(chip, p);
        }
        return c;
    }

    static void addOwn(MoreActivity a) {
        EditText e = a.field("اسمك كما يظهر في رسالة المصرف، أو رقم حسابك");
        Ui.dialog(a, "حساباتي: اسم أو رقم حساب", e, "إضافة", () -> {
            String s = e.getText().toString().trim().replace("\n", " ");
            if (s.length() < 3) { Ui.toast(a, "اكتب الاسم كاملاً أو رقم الحساب"); return; }
            List<String> n = ownList(a);
            if (!n.contains(s)) n.add(s);
            setOwnList(a, n);
            a.show();
        }, "إلغاء");
    }

    // ---------------- حركات جهة ----------------
    static void payee(MoreActivity a) {
        String key = a.getIntent().getStringExtra("key");
        int off = a.getIntent().getIntExtra("month", 0);
        LinearLayout body = Ui.settingsScreen(a, "حركات الجهة");
        LinearLayout host = Ui.col(a);
        body.addView(host);
        long[] r = monthRange(off);
        show(a, host, (l, again) -> {
            Ledger.Month m = Ledger.month(l, r[0], r[1]);
            Ledger.Payee p = null;
            for (Ledger.Payee x : m.payees) if (x.key.equals(key)) p = x;
            Ledger.Payee fp = p;
            {
                if (fp == null) { host.addView(a.empty("لا توجد حركات")); return; }
                LinearLayout tot = Ui.card(a);
                tot.setPadding(Ui.dp(a, 22), Ui.dp(a, 16), Ui.dp(a, 22), Ui.dp(a, 16));
                tot.addView(Ui.start(Ui.text(a, fp.name, 17, Ui.TEXT, true)));
                Calendar mc = Calendar.getInstance(); mc.setTimeInMillis(r[0]);
                tot.addView(Ui.start(Ui.text(a, monthName(mc.get(Calendar.YEAR), mc.get(Calendar.MONTH)) + " · " + (fp.count == 1 ? "حركة" : fp.count + " حركات"), 13, Ui.SUB, false)));
                TextView s = Ui.text(a, "−" + Ui.money(fp.sum) + " د.ل", 22, Ui.BADGE, true);
                s.setTextDirection(View.TEXT_DIRECTION_RTL);
                s.setPadding(0, Ui.dp(a, 6), 0, 0);
                tot.addView(s);
                host.addView(tot);
                LinearLayout tc = Ui.card(a);
                Ui.rows(tc, fp.tx.size(), again, a.alive(), i -> txRow(a, fp.tx.get(i), null));
                host.addView(tc);
            }
        });
    }

    // ---------------- الحركات اللي ما انحسبتش ----------------
    static void excluded(MoreActivity a) {
        int off = a.getIntent().getIntExtra("month", 0);
        LinearLayout body = Ui.settingsScreen(a, "حركات لم تُحتسب");
        TextView note = Ui.start(Ui.text(a, "المكررة: وصلت رسالة المصرف نفسها مرتين خلال دقائق. وحركات حساباتي: تحويل بين حساباتك المضافة في «حساباتي».", 13, Ui.SUB, false));
        note.setPadding(Ui.dp(a, 28), 0, Ui.dp(a, 28), Ui.dp(a, 12));
        body.addView(note);
        LinearLayout host = Ui.col(a);
        body.addView(host);
        long[] r = monthRange(off);
        show(a, host, (l, again) -> {
            Ledger.Month m = Ledger.month(l, r[0], r[1]);
            {
                if (m.excluded.isEmpty()) { host.addView(a.empty("كل حركات الشهر محسوبة")); return; }
                LinearLayout tc = Ui.card(a);
                Ui.rows(tc, m.excluded.size(), again, a.alive(), i -> {
                    Ledger.Tx t = m.excluded.get(i);
                    return txRow(a, t, t.state == Ledger.DUPLICATE ? "مكررة" : t.state == Ledger.OWN_OUT ? "تحويل إلى حسابك" : "إيداع من حسابك");
                });
                host.addView(tc);
            }
        });
    }

    // ---------------- الراتب ----------------
    static void salary(MoreActivity a) {
        LinearLayout body = Ui.settingsScreen(a, "الراتب");
        LinearLayout host = Ui.col(a);
        body.addView(host);
        show(a, host, (p, again) -> {
            Set<String> banks = new LinkedHashSet<>();
            for (Ledger.Tx t : p) banks.add(t.bank);
            fillSalary(a, host, Ledger.salaries(p, salaryBank(a)), new ArrayList<>(banks));
        });
    }

    private static void fillSalary(MoreActivity a, LinearLayout host, List<Ledger.Salary> s, List<String> banks) {
        if (s.isEmpty()) {
            TextView e = Ui.text(a, "لم يُعثر على إيداع راتب في رسائل المصارف.\nتأكد من المصرف والكلمة أدناه.", 15, Ui.SUB, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(Ui.dp(a, 20), Ui.dp(a, 20), Ui.dp(a, 20), Ui.dp(a, 24));
            host.addView(e);
        } else {
            Ledger.Salary last = s.get(s.size() - 1), prev = Ledger.previous(s, last);
            LinearLayout c = Ui.card(a);
            c.setPadding(Ui.dp(a, 20), Ui.dp(a, 16), Ui.dp(a, 20), Ui.dp(a, 16));
            LinearLayout top = Ui.row(a);
            top.addView(Ui.start(Ui.text(a, "راتب " + monthName(last.year, last.month), 13.5f, Ui.SUB, false)), Ui.lpw(1));
            if (prev != null) {
                double d = last.amount - prev.amount;
                boolean up = d >= 0;
                TextView chip = Ui.text(a, (up ? "▲ " : "▼ ") + Ui.money(Math.abs(d)), 13, up ? 0xFF11604F : 0xFFB3261E, true);
                chip.setTextDirection(View.TEXT_DIRECTION_LTR);
                chip.setBackground(Ui.round(up ? (Ui.dark ? 0xFF143D35 : 0xFFE4F4F0) : (Ui.dark ? 0xFF3D1A1A : 0xFFFDECEA), Ui.dp(a, 12)));
                chip.setPadding(Ui.dp(a, 10), Ui.dp(a, 3), Ui.dp(a, 10), Ui.dp(a, 3));
                chip.setContentDescription((up ? "أكثر" : "أقل") + " من الشهر الماضي بـ " + Ui.money(Math.abs(d)));
                top.addView(chip);
            }
            c.addView(top);
            TextView big = Ui.text(a, Ui.money(last.amount) + " د.ل", 28, Ui.TEXT, true);
            big.setTextDirection(View.TEXT_DIRECTION_RTL);
            c.addView(Ui.start(big));
            c.addView(Ui.start(Ui.text(a, "أُودع يوم " + Rows.fmt("d MMMM", Rows.AR, last.date) + " · " + Rows.time(last.date) + " · " + last.bank, 12.5f, Ui.SUB, false)));
            host.addView(c);

            host.addView(Ui.section(a, "آخر 6 أشهر"));
            LinearLayout cc = Ui.card(a);
            cc.setPadding(Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12));
            double[] vals = new double[6]; String[] labels = new String[6];
            Calendar k = Calendar.getInstance();
            k.add(Calendar.MONTH, -5);
            for (int i = 0; i < 6; i++) {
                int y = k.get(Calendar.YEAR), mo = k.get(Calendar.MONTH);
                labels[i] = monthName(y, mo);
                for (Ledger.Salary x : s) if (x.year == y && x.month == mo) vals[i] = x.amount;
                k.add(Calendar.MONTH, 1);
            }
            Chart ch = new Chart(a, vals, labels);
            ch.setContentDescription("رسم رواتب آخر 6 أشهر");
            cc.addView(ch, Ui.lp(Ui.MATCH, Ui.dp(a, 170)));
            host.addView(cc);
        }

        host.addView(Ui.section(a, "طريقة التعرّف على الراتب"));
        LinearLayout set = Ui.card(a);
        String bank = salaryBank(a);
        set.addView(Ui.value(a, "المصرف", bank.isEmpty() ? "أي مصرف" : bank, v -> {
            List<String> opts = new ArrayList<>();
            opts.add("أي مصرف");
            opts.addAll(banks);
            Ui.choose(a, "مصرف الراتب", opts.toArray(new String[0]), i -> {
                Prefs.get(a).edit().putString("salary_bank", i == 0 ? "" : opts.get(i)).apply();
                a.show();
            });
        }));
        set.addView(Ui.divider(a));
        set.addView(Ui.value(a, "كلمة في الرسالة", String.join(" · ", salaryWords(a)), v -> {
            EditText e = a.field("راتب، مرتب");
            e.setText(String.join("، ", salaryWords(a)));
            Ui.dialog(a, "كلمات الراتب", e, "حفظ", () -> {
                String t = e.getText().toString().trim();
                if (t.isEmpty()) Prefs.get(a).edit().remove("salary_words").apply();
                else Prefs.get(a).edit().putString("salary_words", t.replace("،", "\n").replace(",", "\n")).apply();
                a.show();
            }, "إلغاء");
        }));
        set.addView(Ui.divider(a));
        set.addView(Ui.toggle(a, "إشعار عند إيداعه", "بالمبلغ والفرق عن الشهر الماضي", Prefs.on(a, "salary_notify", true), v -> Prefs.set(a, "salary_notify", v)));
        host.addView(set);
    }

    /** رسم أعمدة بسيط: آخر شهر بلون قوي، والباقي فاتح. */
    static final class Chart extends View {
        final double[] v; final String[] l;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Chart(Context c, double[] v, String[] l) { super(c); this.v = v; this.l = l; }
        @Override protected void onDraw(Canvas cv) {
            int n = v.length;
            float w = getWidth(), h = getHeight();
            float labelH = Ui.dp(getContext(), 18), valH = Ui.dp(getContext(), 16);
            double max = 0;
            for (double x : v) max = Math.max(max, x);
            float slot = w / n, bw = Math.min(Ui.dp(getContext(), 34), slot * 0.62f);
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i++) {
                int col = rtl ? n - 1 - i : i; // الأقدم يمين في العربي
                float cx = slot * col + slot / 2;
                float top = valH + Ui.dp(getContext(), 4), bottom = h - labelH - Ui.dp(getContext(), 4);
                float bh = max > 0 ? (float) ((bottom - top) * v[i] / max) : 0;
                boolean last = i == n - 1;
                p.setColor(last ? GREEN : (Ui.dark ? 0xFF1F4A42 : 0xFFBFE9E0));
                if (v[i] > 0) cv.drawRoundRect(new RectF(cx - bw / 2, bottom - Math.max(bh, Ui.dp(getContext(), 4)), cx + bw / 2, bottom), Ui.dp(getContext(), 6), Ui.dp(getContext(), 6), p);
                p.setColor(Ui.SUB);
                p.setTextSize(Ui.dp(getContext(), 10.5f));
                if (v[i] > 0) cv.drawText(String.format(Locale.US, "%,.0f", v[i]), cx, bottom - bh - Ui.dp(getContext(), 5), p);
                p.setTextSize(Ui.dp(getContext(), 11));
                cv.drawText(l[i], cx, h - Ui.dp(getContext(), 3), p);
            }
        }
    }

    // ---------------- بطاقات تبويب المصارف ----------------
    /** آخر رصيد وخصم الشهر لكل مصرف، بنفس حساب الملخص الدقيق. */
    static Map<String, Ledger.Bank> bankCards(List<Ledger.Tx> prepared) {
        long[] r = monthRange(0);
        return Ledger.month(prepared, r[0], r[1]).banks;
    }
}
