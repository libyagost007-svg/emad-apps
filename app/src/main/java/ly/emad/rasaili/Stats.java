package ly.emad.rasaili;

import android.content.Context;
import android.database.Cursor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** الملخص الكامل للقائمة الجانبية: كل خط وكل فئة، المرسلة والواردة والفاشلة في شهر. */
final class Stats {
    private Stats() { }

    /** رسالة واحدة كما تهمنا: نوعها، خطها، فئة محادثتها، وفئتها الخاصة (لو المستخدم حطها في فئة). */
    static final class Rec {
        final int type, sub, cat; final String custom, day;
        Rec(int type, int sub, int cat, String custom) { this(type, sub, cat, custom, ""); }
        Rec(int type, int sub, int cat, String custom, String day) {
            this.type = type; this.sub = sub; this.cat = cat; this.custom = custom; this.day = day == null ? "" : day;
        }
    }

    static final class Row {
        final String key, name; final int sub; int sent, recv, failed;
        Row(String key, String name, int sub) { this.key = key; this.name = name; this.sub = sub; }
        int total() { return sent + recv + failed; }
    }

    static final class Summary {
        int sent, recv, failed;
        final List<Row> lines = new ArrayList<>(), cats = new ArrayList<>();
        /** كل يوم فيه رسائل، الأحدث أول (المفتاح yyyy/MM/dd). */
        final List<Row> days = new ArrayList<>();
        /** للعرض: خط التجوال، ورقم كل خط. */
        int roam = -1; final Map<Integer, String> nums = new HashMap<>();
    }

    /** ترتيب الفئات زي التبويبات، و«أخرى» للي ما تبعش أي فئة. */
    static final int[] CAT_ORDER = {Parse.BANK, Parse.CODE, Parse.TELECOM, Parse.PERSON, Parse.PROMO, Parse.OTHER};
    static final String[] CAT_KEYS = {"bank", "code", "telecom", "person", "promo", "other"};
    static final String[] CAT_NAMES = {"المصارف", "الأكواد", "الشركات", "الأشخاص", "العروض", "أخرى"};

    static void add(Row r, int type) {
        if (type == Sms.SENT || type == Sms.OUTBOX || type == Sms.QUEUED) r.sent++;
        else if (type == Sms.INBOX) r.recv++;
        else if (type == Sms.FAILED) r.failed++;
    }

    /** التجميع نفسه (بدون أندرويد، للاختبار). رسالة خطها مجهول تنحسب على الخط الوحيد لو فيه خط واحد. */
    static Summary aggregate(List<Rec> recs, Map<Integer, String> lineNames, List<String> customs) {
        Summary s = new Summary();
        Map<Integer, Row> lines = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : lineNames.entrySet()) lines.put(e.getKey(), new Row("line:" + e.getKey(), e.getValue(), e.getKey()));
        Row unknown = new Row("line:-1", "خط غير معروف", -1);
        Map<Integer, Row> cats = new LinkedHashMap<>();
        for (int i = 0; i < CAT_ORDER.length; i++) cats.put(CAT_ORDER[i], new Row(CAT_KEYS[i], CAT_NAMES[i], -2));
        Map<String, Row> custom = new LinkedHashMap<>();
        for (String cname : customs) custom.put(cname, new Row("c:" + cname, cname, -2));
        java.util.TreeMap<String, Row> days = new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        for (Rec r : recs) {
            if (r.type != Sms.INBOX && r.type != Sms.SENT && r.type != Sms.OUTBOX && r.type != Sms.QUEUED && r.type != Sms.FAILED) continue;
            Row dummy = new Row("", "", 0);
            add(dummy, r.type);
            s.sent += dummy.sent; s.recv += dummy.recv; s.failed += dummy.failed;
            Row l = lines.get(r.sub);
            if (l == null && lines.size() == 1) l = lines.values().iterator().next();
            add(l != null ? l : unknown, r.type);
            Row c = cats.get(r.cat);
            if (c == null) c = cats.get(Parse.OTHER);
            add(c, r.type);
            if (r.custom != null && custom.containsKey(r.custom)) add(custom.get(r.custom), r.type);
            if (!r.day.isEmpty()) add(days.computeIfAbsent(r.day, k -> new Row("day:" + k, k, -2)), r.type);
        }
        s.days.addAll(days.values());
        s.lines.addAll(lines.values());
        if (unknown.total() > 0) s.lines.add(unknown);
        s.cats.addAll(cats.values());
        s.cats.addAll(custom.values());
        return s;
    }

    /** الملخص من رسائل الجوال في الفترة [from, to). فئة كل رسالة = فئة محادثتها، زي التبويبات. */
    static Summary load(Context c, long from, long to) {
        Map<Long, Sms.Thread> threads = new HashMap<>();
        try { for (Sms.Thread t : Sms.threads(c)) threads.put(t.id, t); } catch (Exception ignored) { }
        List<Rec> recs = new ArrayList<>();
        Cursor cur = null;
        try {
            try {
                cur = c.getContentResolver().query(Sms.ALL, new String[]{"type", "sub_id", "thread_id", "address", "date"}, "date>=? AND date<?", new String[]{"" + from, "" + to}, null);
            } catch (Exception e) {
                cur = c.getContentResolver().query(Sms.ALL, new String[]{"type", "-1 AS sub_id", "thread_id", "address", "date"}, "date>=? AND date<?", new String[]{"" + from, "" + to}, null);
            }
            Map<String, Integer> catOfAddress = new HashMap<>();
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.ENGLISH);
            long dayFrom = 0, dayTo = 0; String day = "";
            while (cur != null && cur.moveToNext()) {
                int type = cur.getInt(0), sub = cur.isNull(1) ? -1 : cur.getInt(1);
                Sms.Thread t = threads.get(cur.getLong(2));
                int cat; String custom = null;
                if (t != null) { cat = t.category; custom = t.flags == null ? null : t.flags.cat; }
                else {
                    String a = cur.getString(3) == null ? "" : cur.getString(3);
                    Integer k = catOfAddress.get(a);
                    if (k == null) { k = Parse.category(a, "", Contacts.name(c, a) != null); catOfAddress.put(a, k); }
                    cat = k;
                }
                long date = cur.getLong(4);
                if (date < dayFrom || date >= dayTo) { // رسائل نفس اليوم وراء بعضها: التاريخ يُكتب مرة لكل يوم
                    java.util.Calendar k = java.util.Calendar.getInstance();
                    k.setTimeInMillis(date);
                    k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
                    dayFrom = k.getTimeInMillis();
                    k.add(java.util.Calendar.DAY_OF_MONTH, 1);
                    dayTo = k.getTimeInMillis();
                    day = df.format(new java.util.Date(date));
                }
                recs.add(new Rec(type, sub, cat, custom, day));
            }
        } catch (Exception ignored) {
        } finally { if (cur != null) cur.close(); }
        Map<Integer, String> names = new LinkedHashMap<>();
        for (Sims.Line l : Sims.lines(c)) names.put(l.id, l.name);
        return aggregate(recs, names, Db.get(c).customCategories(c));
    }
}
