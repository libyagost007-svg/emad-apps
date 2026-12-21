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
        Person(String n, String num, long id) { name = n; number = num; contactId = id; }
    }

    private static List<Person> cache;
    private static long cacheAt;

    static boolean can(Context c, String perm) { return c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    static synchronized void reset() { cache = null; }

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
        List<String> names = names(c);
        return (norm, from) -> Match.words(norm, from, names);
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
        Person best = null; int bestScore = 0;
        for (Person p : all(c)) {
            int s = Match.score(target, p.name);
            if (s > bestScore) { best = p; bestScore = s; }
        }
        return bestScore >= 60 ? best : null;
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

    static SmsManager sms(Context c, int sub) {
        SmsManager base = c.getSystemService(SmsManager.class);
        try { return sub > 0 ? base.createForSubscriptionId(sub) : base; } catch (RuntimeException e) { return base; }
    }

    static PhoneAccountHandle account(Context c, int sub) {
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            for (PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) {
                // على أغلب الأجهزة معرّف الحساب = رقم الخط أو الـ ICCID
                for (SubscriptionInfo s : lines(c)) {
                    if (s.getSubscriptionId() != sub) continue;
                    String id = h.getId();
                    if (id.equals(String.valueOf(sub)) || (s.getIccId() != null && !s.getIccId().isEmpty() && id.startsWith(s.getIccId()))) return h;
                }
            }
            if (sm != null && tm.getCallCapablePhoneAccounts().size() > 0) {
                List<SubscriptionInfo> l = lines(c);
                for (int i = 0; i < l.size(); i++) if (l.get(i).getSubscriptionId() == sub && i < tm.getCallCapablePhoneAccounts().size())
                    return tm.getCallCapablePhoneAccounts().get(i);
            }
        } catch (SecurityException | NullPointerException ignored) { }
        return null;
    }
}
