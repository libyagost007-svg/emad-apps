package ly.emad.amr;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** جهات الاتصال والخطوط. */
final class People {
    private People() {}

    static final class Person {
        String name, number;
        long contactId;
        /** قداش الاسم المنطوق قريب منه (100 = نفسه بالضبط). */
        int score = 100;
        Person(String n, String num, long id) { name = n; number = num; contactId = id; }
    }

    private static List<Person> cache;
    private static long cacheAt;

    static boolean can(Context c, String perm) { return c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    static synchronized void reset() { cache = null; index = null; norms = null; usage = null; topCache = null; }

    private static java.util.Map<String, List<Person>> norms;
    private static List<Person> normsFor;

    static synchronized java.util.Map<String, List<Person>> byNorm(Context c) {
        List<Person> p = all(c);
        if (norms != null && normsFor == p) return norms;
        java.util.Map<String, List<Person>> m = new java.util.HashMap<>();
        for (Person x : p) {
            String n = Cmd.norm(x.name);
            m.computeIfAbsent(n, k -> new ArrayList<>()).add(x);
            m.computeIfAbsent("#" + n.replace(" ", ""), k -> new ArrayList<>()).add(x);
            // «الحاج سالم» تلقاها بـ«سالم» بس لو ما فيش سالم ثاني بنفس الاسم (المفتاح & للأسماء بدون لقب)
            String b = Heal.bareTitle(n);
            if (!b.equals(n) && !b.isEmpty()) m.computeIfAbsent("&" + b, k -> new ArrayList<>()).add(x);
        }
        norms = m; normsFor = p;
        return m;
    }

    // ------------------------------------------------ الأكثر استعمالاً

    private static java.util.Map<String, Double> usage;
    private static long usageAt;

    static String key(String number) {
        String d = number == null ? "" : number.replaceAll("[^0-9]", "");
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    /** قداش تتصل/تراسل كل رقم: سجل مكالمات الجوال (الصادرة أكثر، والأحدث أكثر) + اللي نفذه «أمر». */
    static synchronized java.util.Map<String, Double> usage(Context c) {
        if (usage != null && System.currentTimeMillis() - usageAt < 10 * 60_000L) return usage;
        java.util.Map<String, Double> u = new java.util.HashMap<>();
        if (can(c, Manifest.permission.READ_CALL_LOG)) {
            long now = System.currentTimeMillis(), since = now - 365L * 86400_000L;
            try (Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                    new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.DATE},
                    android.provider.CallLog.Calls.DATE + ">?", new String[]{String.valueOf(since)}, null)) {
                if (cur != null) while (cur.moveToNext()) {
                    String k = key(cur.getString(0));
                    if (k.length() < 6) continue;
                    int type = cur.getInt(1);
                    double w = type == android.provider.CallLog.Calls.OUTGOING_TYPE ? 3 : type == android.provider.CallLog.Calls.INCOMING_TYPE ? 1.5 : 0.5;
                    double days = (now - cur.getLong(2)) / 86400_000.0;
                    w *= Math.exp(-days / 120.0) + 0.15;
                    u.merge(k, w, Double::sum);
                }
            } catch (RuntimeException ignored) { }
        }
        for (java.util.Map.Entry<String, ?> e : Prefs.of(c).getAll().entrySet()) {
            if (e.getKey().startsWith("use_") && e.getValue() instanceof Integer)
                u.merge(e.getKey().substring(4), ((Integer) e.getValue()) * 4.0, Double::sum);
        }
        // رسايل واتساب (من الإشعارات، بالاسم المحفوظ): اللي تراسله أكثر
        java.util.Map<String, Double> byName = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, ?> e : c.getSharedPreferences("wacopy", Context.MODE_PRIVATE).getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("t:") || !(e.getValue() instanceof Float)) continue;
            int bar = k.lastIndexOf('|');
            if (bar > 2) byName.merge(k.substring(2, bar), ((Float) e.getValue()).doubleValue(), Double::sum);
        }
        if (!byName.isEmpty()) for (Person p : all(c)) {
            Double v = byName.get(Cmd.norm(p.name));
            if (v != null) u.merge(key(p.number), v * 1.5, Double::sum);
        }
        usage = u; usageAt = System.currentTimeMillis();
        return u;
    }

    private static String topCache;
    private static long topAt;

    /** أسماء اللي تكلمهم أكثر (سجل المكالمات + رسايل واتساب + «أمر»)، للمحرك باش يكتبهم صح. */
    static synchronized String topNames(Context c, int max) {
        if (topCache != null && System.currentTimeMillis() - topAt < 10 * 60_000L) return topCache;
        java.util.Map<String, Double> u = usage(c);
        List<Person> ps = new ArrayList<>(all(c));
        ps.sort((a, b) -> Double.compare(u.getOrDefault(key(b.number), 0.0), u.getOrDefault(key(a.number), 0.0)));
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        int len = 0;
        for (Person p : ps) {
            if (u.getOrDefault(key(p.number), 0.0) <= 0 || out.size() >= max) break;
            String n = p.name.trim();
            if (n.isEmpty() || n.matches(".*[0-9].*") || len + n.length() > 220) continue;
            if (out.add(n)) len += n.length() + 2;
        }
        topCache = String.join("، ", out);
        topAt = System.currentTimeMillis();
        return topCache;
    }

    /** «أمر» اتصل/بعت لهذا الرقم: يزيد وزنه في المرات الجاية. */
    static void used(Context c, String number) {
        String k = key(number);
        if (k.length() < 6) return;
        android.content.SharedPreferences p = Prefs.of(c);
        p.edit().putInt("use_" + k, p.getInt("use_" + k, 0) + 1).apply();
        synchronized (People.class) { if (usage != null) usage.merge(k, 4.0, Double::sum); }
    }

    /** من بين المرشحين: الأكثر استعمالاً. لو ما فيش استعمال: الأقرب للاسم. */
    static Person pickByUsage(Context c, List<Person> group) {
        java.util.Map<String, Double> u = usage(c);
        Person best = null; double bu = -1;
        for (Person p : group) {
            double v = u.getOrDefault(key(p.number), 0.0);
            if (v > bu || (v == bu && best != null && p.score > best.score)) { best = p; bu = v; }
        }
        return best;
    }

    private static NameIndex index;
    private static long indexAt;

    /** فهرس الأسماء (جهات الاتصال + الألقاب)، يتبني مرة وحدة كل دقيقة. */
    static synchronized NameIndex index(Context c) {
        if (index != null && System.currentTimeMillis() - indexAt < 60_000) return index;
        index = new NameIndex(names(c));
        indexAt = System.currentTimeMillis();
        return index;
    }

    static synchronized List<Person> all(Context c) {
        if (cache != null && System.currentTimeMillis() - cacheAt < 60_000) return cache;
        List<Person> out = new ArrayList<>();
        if (can(c, Manifest.permission.READ_CONTACTS)) {
            try (Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY},
                    null, null, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
                // جهة الاتصال بأكثر من رقم: ناخذو أول رقم (الأساسي أول). كانت تقارن كل رقم بكل اللي قبله (بطيء مع 2500 جهة)
                java.util.Set<Long> seen = new java.util.HashSet<>();
                if (cur != null) while (cur.moveToNext()) {
                    String n = cur.getString(0), num = cur.getString(1);
                    if (n == null || num == null) continue;
                    long id = cur.getLong(2);
                    if (seen.add(id)) out.add(new Person(n, num, id));
                }
            } catch (RuntimeException ignored) { }
        }
        cache = out; cacheAt = System.currentTimeMillis();
        return out;
    }

    static List<String> names(Context c) {
        List<String> n = new ArrayList<>();
        for (Person p : all(c)) n.add(p.name);
        n.addAll(Prefs.nicknames(c).keySet());
        return n;
    }

    static Cmd.Names matcher(Context c) {
        NameIndex ix = index(c);
        return ix::words;
    }

    /** أحسن جهة اتصال للاسم المنطوق (مع الألقاب). */
    static Person find(Context c, String spoken) {
        if (spoken == null) return null;
        if (spoken.equals(Cmd.LAST)) {
            if (Memory.lastNumber != null) return new Person(Memory.lastPerson, Memory.lastNumber, 0);
            if (Memory.lastPerson != null) return find(c, Memory.lastPerson);
            return null;
        }
        String digits = spoken.replaceAll("[^0-9+]", "");
        if (digits.replace("+", "").length() >= 6 && digits.length() >= spoken.replace(" ", "").length() - 1)
            return new Person(spoken, digits, 0);
        Map<String, String> nicks = Prefs.nicknames(c);
        String target = nicks.containsKey(Cmd.norm(spoken)) ? nicks.get(Cmd.norm(spoken)) : spoken;
        List<Person> people = all(c);
        // تطابق كامل: سريع، ونضيفو بس اللي اسمهم نفس الاسم وزيادة (وليد اصميدة البيت / الشغل …)
        List<Person> ex = exactGroup(c, people, target);
        if (!ex.isEmpty()) return pickByUsage(c, ex);
        List<Person> scored = new ArrayList<>(scoreAll(c, people, target));
        // «بعبد العظيم» / «لوليد»: نجربوا بدون حرف الجر الملتصق
        String nt = Cmd.norm(target);
        for (String pre : new String[]{"ب", "ل", "لل"}) {
            if (nt.startsWith(pre) && nt.length() > pre.length() + 2) {
                String stripped = (pre.equals("لل") ? "ال" : "") + target.trim().substring(pre.length());
                scored.addAll(scoreAll(c, people, stripped));
            }
        }
        if (scored.isEmpty()) return null;
        int top = 0;
        for (Person p : scored) top = Math.max(top, p.score);
        if (top < 60) return null;
        // كل اللي قريبين من أحسن تطابق (مثلاً خمس «وليد اصميدة …»): ناخذو اللي تتصل بيه أكثر
        List<Person> group = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (Person p : scored) {
            boolean in = top >= 85 ? p.score >= 85 : p.score >= top - 6;
            if (in && seen.add(p.contactId != 0 ? p.contactId : (long) key(p.number).hashCode())) group.add(p);
        }
        return pickByUsage(c, group);
    }

    private static List<Person> exactGroup(Context c, List<Person> people, String target) {
        List<Person> out = new ArrayList<>();
        String n = Cmd.norm(target);
        java.util.Map<String, List<Person>> bn = byNorm(c);
        List<Person> hit = null;
        String bare = Heal.bareTitle(n);
        for (String k : new String[]{n, NameIndex.noAl(n), "#" + n.replace(" ", ""), bare, "&" + bare, "&" + n}) {
            hit = bn.get(k);
            if (hit != null) break;
        }
        if (hit == null) return out;
        java.util.Set<Person> took = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Person p : hit) { out.add(withScore(p, 100)); took.add(p); }
        String base = Cmd.norm(hit.get(0).name) + " ";
        java.util.Set<String> cand = new java.util.HashSet<>(index(c).candidates(target));
        for (Person p : people) {
            if (people.size() > 800 && !cand.contains(p.name)) continue;
            if (!took.contains(p) && Cmd.norm(p.name).startsWith(base)) out.add(withScore(p, 92));
        }
        return out;
    }

    /** كل جهات الاتصال المطابقة مع درجاتها. */
    private static List<Person> scoreAll(Context c, List<Person> people, String target) {
        List<Person> out = new ArrayList<>();
        String n = Cmd.norm(target);
        java.util.Map<String, List<Person>> bn = byNorm(c);
        for (String k : new String[]{n, NameIndex.noAl(n), "#" + n.replace(" ", "")}) {
            List<Person> l = bn.get(k);
            if (l != null) for (Person p : l) out.add(withScore(p, 100));
        }
        java.util.Set<String> cand = new java.util.HashSet<>(index(c).candidates(target));
        for (Person p : people) {
            if (people.size() > 800 && !cand.contains(p.name)) continue;
            int sc = Match.score(target, p.name);
            if (sc >= 60) out.add(withScore(p, sc));
        }
        return out;
    }

    private static Person withScore(Person p, int s) {
        Person q = new Person(p.name, p.number, p.contactId);
        q.score = s;
        return q;
    }



    /** 0912345678 → 218912345678 (للواتساب). */
    static String intl(String number) {
        String d = number.replaceAll("[^0-9+]", "");
        if (d.startsWith("+")) return d.substring(1);
        if (d.startsWith("00")) return d.substring(2);
        if (d.startsWith("0") && d.length() == 10) return "218" + d.substring(1);
        if (d.length() == 9 && d.startsWith("9")) return "218" + d;
        return d;
    }

    // ------------------------------------------------ الخطوط

    static List<SubscriptionInfo> lines(Context c) {
        List<SubscriptionInfo> out = new ArrayList<>();
        if (!can(c, Manifest.permission.READ_PHONE_STATE)) return out;
        try {
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            List<SubscriptionInfo> l = sm.getActiveSubscriptionInfoList();
            if (l != null) out.addAll(l);
        } catch (RuntimeException ignored) { }
        return out;
    }

    static String lineName(SubscriptionInfo s) {
        CharSequence n = s.getDisplayName();
        String num = null;
        try { num = s.getNumber(); } catch (RuntimeException ignored) { }
        return (n == null ? "خط" : n.toString()) + (num != null && !num.isEmpty() ? " · " + num : "");
    }

    /** الخط المطلوب: «2»، اسم شبكة، «تجوال»، أو null = الافتراضي (خط التجوال). */
    static int subFor(Context c, String want) {
        List<SubscriptionInfo> l = lines(c);
        if (l.isEmpty()) return SubscriptionManager.getDefaultSmsSubscriptionId();
        int def = Prefs.subId(c);
        if (want == null) {
            if (def != -1) for (SubscriptionInfo s : l) if (s.getSubscriptionId() == def) return def;
            for (SubscriptionInfo s : l) if (isRoaming(s)) return s.getSubscriptionId();
            for (SubscriptionInfo s : l) if (isNetworkRoaming(c, s)) return s.getSubscriptionId();
            return SubscriptionManager.getDefaultSmsSubscriptionId() != SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    ? SubscriptionManager.getDefaultSmsSubscriptionId() : l.get(0).getSubscriptionId();
        }
        if (want.equals("تجوال")) {
            for (SubscriptionInfo s : l) if (isRoaming(s)) return s.getSubscriptionId();
            return subFor(c, null);
        }
        if (want.equals("1") || want.equals("2")) {
            int cur = subFor(c, null);
            if (want.equals("2")) {
                for (SubscriptionInfo s : l) if (s.getSubscriptionId() != cur) return s.getSubscriptionId();
                return cur;
            }
            return l.get(0).getSubscriptionId();
        }
        for (SubscriptionInfo s : l) {
            String n = Cmd.norm(lineName(s) + " " + s.getCarrierName());
            if (n.contains(Cmd.norm(want)) || Match.score(want, s.getDisplayName() + "") >= 60) return s.getSubscriptionId();
        }
        return subFor(c, null);
    }

    static boolean isRoaming(SubscriptionInfo s) {
        String n = Cmd.norm(s.getDisplayName() + "");
        return n.contains("تجوال") || n.contains("roam") || n.contains("رومنج");
    }

    /** الخط اللي فعلاً في تجوال توّا (لو الاسم ما فيهش «تجوال»). */
    static boolean isNetworkRoaming(Context c, SubscriptionInfo s) {
        try { return c.getSystemService(SubscriptionManager.class).isNetworkRoaming(s.getSubscriptionId()); }
        catch (RuntimeException e) { return false; }
    }

    static SmsManager sms(Context c, int sub) {
        SmsManager base = c.getSystemService(SmsManager.class);
        try { return sub > 0 ? base.createForSubscriptionId(sub) : base; } catch (RuntimeException e) { return base; }
    }

    /** حساب الاتصال للخط: الربط الرسمي (أندرويد 11+) بدل التخمين بالترتيب. */
    static PhoneAccountHandle account(Context c, int sub) {
        if (sub <= 0) return null;
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            android.telephony.TelephonyManager tel = c.getSystemService(android.telephony.TelephonyManager.class);
            for (PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) {
                try { if (tel.getSubscriptionId(h) == sub) return h; } catch (RuntimeException ignored) { }
            }
        } catch (SecurityException | NullPointerException ignored) { }
        return null;
    }

}
