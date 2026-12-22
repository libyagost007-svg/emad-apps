package ly.emad.amr;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Process;
import android.os.UserHandle;
import android.provider.ContactsContract;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * أي نسخة واتساب نستعملو مع كل شخص: الأساسي، النسخة الثانية (واتساب مزدوج في سامسونج)، ولا واتساب الأعمال.
 * الأدلة: اللي بعتهوله «أمر» قبل، الرسايل اللي توصل منه لكل نسخة (الإشعارات)، وحسابات جهات الاتصال.
 */
final class WaCopy {
    private WaCopy() {}

    static final String MAIN = "main", DUAL = "dual", BIZ = "biz";
    static final String PKG = "com.whatsapp", BIZ_PKG = "com.whatsapp.w4b";

    static String pkg(String copy) { return BIZ.equals(copy) ? BIZ_PKG : PKG; }

    static String label(String copy) {
        return BIZ.equals(copy) ? "واتساب الأعمال" : DUAL.equals(copy) ? "نسخة الواتساب الثانية" : "الواتساب";
    }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("wacopy", Context.MODE_PRIVATE); }

    private static void add(Context c, String key, double w) {
        SharedPreferences p = sp(c);
        p.edit().putFloat(key, p.getFloat(key, 0f) + (float) w).apply();
    }

    /** «أمر» بعت/اتصل بنجاح من هذي النسخة. */
    static void used(Context c, String name, String number, String copy) {
        if (copy == null) return;
        String k = People.key(number);
        if (k.length() >= 6) add(c, "n:" + k + "|" + copy, 5);
        if (name != null) add(c, "t:" + Cmd.norm(name) + "|" + copy, 2);
    }

    /** جاتك رسالة واتساب: من أي نسخة ومن منو. */
    static void sawNotif(Context c, String pkg, boolean otherUser, String title) {
        String copy = copyOf(pkg, otherUser);
        if (copy == null || title == null || title.isEmpty()) return;
        add(c, "t:" + Cmd.norm(title) + "|" + copy, 1);
    }

    static String copyOf(String pkg, boolean otherUser) {
        if (BIZ_PKG.equals(pkg)) return BIZ;
        if (PKG.equals(pkg)) return otherUser ? DUAL : MAIN;
        return null;
    }

    /** النسخ الموجودة في التلفون. */
    static Set<String> available(Context c) {
        Set<String> out = new HashSet<>();
        if (Runner.waPackageOverride != null) { out.add(MAIN); return out; }
        PackageManager pm = c.getPackageManager();
        try { pm.getPackageInfo(PKG, 0); out.add(MAIN); } catch (PackageManager.NameNotFoundException ignored) { }
        try { pm.getPackageInfo(BIZ_PKG, 0); out.add(BIZ); } catch (PackageManager.NameNotFoundException ignored) { }
        if (out.contains(MAIN) && hasDual(c)) out.add(DUAL);
        return out;
    }

    /** واتساب مزدوج: نسخة ثانية من نفس التطبيق في مستخدم/ملف ثاني. */
    static boolean hasDual(Context c) {
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            UserHandle me = Process.myUserHandle();
            for (UserHandle u : la.getProfiles()) {
                if (u.equals(me)) continue;
                if (!la.getActivityList(PKG, u).isEmpty()) return true;
            }
        } catch (RuntimeException ignored) { }
        return Prefs.of(c).getBoolean("wa_dual_seen", false); // شفنا نافذة «أي واتساب؟» قبل
    }

    /** النسخ اللي الرقم مسجّل فيها حسب جهات الاتصال (حسابات واتساب ووتساب الأعمال). */
    static Set<String> inContacts(Context c, String number) {
        Set<String> out = new HashSet<>();
        if (!People.can(c, Manifest.permission.READ_CONTACTS)) return out;
        String intl = People.intl(number);
        try (Cursor cur = c.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.RawContacts.ACCOUNT_TYPE},
                ContactsContract.Data.DATA1 + " LIKE ?", new String[]{intl + "@%"}, null)) {
            if (cur != null) while (cur.moveToNext()) {
                String t = cur.getString(0);
                if (BIZ_PKG.equals(t)) out.add(BIZ);
                else if (PKG.equals(t)) out.add(MAIN);
            }
        } catch (RuntimeException ignored) { }
        return out;
    }

    /** النسخة اللي تكلم بيها هذا الشخص عادة. */
    static String choose(Context c, String name, String number) {
        Set<String> av = available(c);
        if (av.isEmpty()) return null;
        Map<String, Double> score = new HashMap<>();
        SharedPreferences p = sp(c);
        String k = People.key(number), t = name == null ? "" : Cmd.norm(name);
        for (String cp : new String[]{MAIN, DUAL, BIZ}) {
            double v = p.getFloat("n:" + k + "|" + cp, 0f) + p.getFloat("t:" + t + "|" + cp, 0f);
            if (v > 0) score.put(cp, v);
        }
        return decide(score, inContacts(c, number), av);
    }

    /** القرار (جافا خالصة، مجرّب): الأكثر استعمالاً، وإلا اللي الرقم مسجل فيه، وإلا الأساسي. */
    static String decide(Map<String, Double> score, Set<String> inContacts, Set<String> available) {
        String best = null; double bv = 0;
        for (String cp : new String[]{MAIN, DUAL, BIZ}) {
            Double v = score.get(cp);
            if (v == null || !available.contains(cp)) continue;
            if (v > bv) { bv = v; best = cp; }
        }
        if (best != null) return best;
        // جهات الاتصال: لو الرقم في واتساب الأعمال بس
        if (inContacts.contains(BIZ) && !inContacts.contains(MAIN) && available.contains(BIZ)) return BIZ;
        if (available.contains(MAIN)) return MAIN;
        if (available.contains(BIZ)) return BIZ;
        return available.iterator().next();
    }
}
