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

    static synchronized void reset() { cache = null; index = null; norms = null; }

    private static java.util.Map<String, Person> norms;
    private static List<Person> normsFor;

    static synchronized java.util.Map<String, Person> byNorm(Context c) {
        List<Person> p = all(c);
        if (norms != null && normsFor == p) return norms;
        java.util.Map<String, Person> m = new java.util.HashMap<>();
        for (Person x : p) { String n = Cmd.norm(x.name); m.putIfAbsent(n, x); m.putIfAbsent("#" + n.replace(" ", ""), x); }
        norms = m; normsFor = p;
        return m;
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
                if (cur != null) while (cur.moveToNext()) {
                    String n = cur.getString(0), num = cur.getString(1);
                    if (n == null || num == null) continue;
                    boolean dup = false;
                    for (Person p : out) if (p.contactId == cur.getLong(2)) { dup = true; break; }
                    if (!dup) out.add(new Person(n, num, cur.getLong(2)));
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
        // تطابق كامل بالاسم المطبّع: فوري بدون حساب درجات
        Person exact = byNorm(c).get(Cmd.norm(target));
        if (exact == null) exact = byNorm(c).get(NameIndex.noAl(Cmd.norm(target)));
        if (exact == null) exact = byNorm(c).get("#" + Cmd.norm(target).replace(" ", ""));
        if (exact != null) return withScore(exact, 100);
        Person best = bestOf(c, people, target);
        // «بعبد العظيم» / «لوليد»: نجربوا بدون حرف الجر الملتصق
        String nt = Cmd.norm(target);
        for (String pre : new String[]{"ب", "ل", "لل"}) {
            if (nt.startsWith(pre) && nt.length() > pre.length() + 2) {
                String stripped = (pre.equals("لل") ? "ال" : "") + target.trim().substring(pre.length());
                Person e2 = byNorm(c).get(Cmd.norm(stripped));
                if (e2 == null) e2 = byNorm(c).get("#" + Cmd.norm(stripped).replace(" ", ""));
                if (e2 != null) return withScore(e2, 100);
                Person b2 = bestOf(c, people, stripped);
                if (b2 != null && (best == null || b2.score > best.score)) best = b2;
            }
        }
        return best;
    }

    private static Person withScore(Person p, int s) {
        Person q = new Person(p.name, p.number, p.contactId);
        q.score = s;
        return q;
    }

    private static Person bestOf(Context c, List<Person> people, String target) {
        java.util.Set<String> cand = new java.util.HashSet<>(index(c).candidates(target));
        Person best = null; int bestScore = 0;
        for (Person p : people) {
            if (people.size() > 800 && !cand.contains(p.name)) continue;
            int s = Match.score(target, p.name);
            if (s > bestScore) { best = p; bestScore = s; }
        }
        return bestScore >= 60 ? withScore(best, bestScore) : null;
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
