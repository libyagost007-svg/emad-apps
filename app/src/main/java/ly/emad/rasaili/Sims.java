package ly.emad.rasaili;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.List;

/** الخطوط. الخط الافتراضي للإرسال هو خط التجوال. */
final class Sims {
    private Sims() { }

    static final class Line { int id; String name, simName; boolean roaming; int slot; }

    static final int NAME_MAX = 20;

    /** اسم الخط بعد التنظيف: بلا مسافات زايدة ولا رموز اتجاه مخفية، وبحد 20 حرف. */
    static String cleanName(String raw) {
        if (raw == null) return "";
        String t = raw.replaceAll("[\\p{Cntrl}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]", "").replaceAll("\\s+", " ").trim();
        if (t.codePointCount(0, t.length()) > NAME_MAX) t = t.substring(0, t.offsetByCodePoints(0, NAME_MAX)).trim();
        return t;
    }

    /** null لو الاسم ينفع. الفاضي ينفع (يرجع اسم الشريحة). الاسم نفسه على خطين ما ينفعش. */
    static String nameError(String clean, java.util.Map<Integer, String> others) {
        if (clean == null || clean.isEmpty()) return null;
        for (String o : others.values())
            if (o != null && cleanName(o).equalsIgnoreCase(clean)) return "هذا الاسم مستخدم لخط آخر، اختر اسماً غيره";
        return null;
    }

    static boolean can(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    static List<Line> lines(Context c) {
        List<Line> out = new ArrayList<>();
        if (!can(c)) return out;
        try {
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            List<SubscriptionInfo> l = sm.getActiveSubscriptionInfoList();
            if (l == null) return out;
            TelephonyManager tm = c.getSystemService(TelephonyManager.class);
            for (SubscriptionInfo i : l) {
                Line x = new Line();
                x.id = i.getSubscriptionId();
                x.slot = i.getSimSlotIndex();
                CharSequence dn = i.getDisplayName();
                x.name = dn != null && dn.length() > 0 ? dn.toString() : (i.getCarrierName() != null ? i.getCarrierName().toString() : "خط " + (x.slot + 1));
                x.simName = x.name;
                String custom = Prefs.get(c).getString("li_name_" + x.id, "");
                if (custom != null && !custom.trim().isEmpty()) x.name = custom.trim();
                try { x.roaming = tm.createForSubscriptionId(x.id).isNetworkRoaming(); } catch (Exception ignored) { }
                out.add(x);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** خط التجوال: المختار في الضبط، وإلا الخط الذي في وضع تجوال الآن، وإلا خط الرسائل الافتراضي. */
    static int roamingLine(Context c) {
        List<Line> l = lines(c);
        int chosen = Prefs.get(c).getInt("roam_sub", -1);
        for (Line x : l) if (x.id == chosen) return chosen;
        for (Line x : l) if (x.roaming) return x.id;
        int def = SubscriptionManager.getDefaultSmsSubscriptionId();
        if (def != SubscriptionManager.INVALID_SUBSCRIPTION_ID) return def;
        return l.isEmpty() ? -1 : l.get(0).id;
    }

    /** خط الإرسال لهذا الرقم: المخصص للمحادثة، وإلا خط التجوال. */
    static int forAddress(Context c, String address) {
        int s = Db.get(c).flags(address).sub;
        if (s >= 0) for (Line x : lines(c)) if (x.id == s) return s;
        return roamingLine(c);
    }

    static String name(Context c, int subId) {
        for (Line x : lines(c)) if (x.id == subId) return x.name;
        return "الخط الافتراضي";
    }

    /** رقم الخط: اللي كتبه المستخدم في صفحة الخط، وإلا اللي تعطيه الشريحة (كثير من الشرائح ما تعطيهوش). */
    static String number(Context c, int subId) {
        String own = Prefs.get(c).getString("li_num_" + subId, "");
        if (own != null && !own.trim().isEmpty()) return own.trim();
        if (subId < 0) return "";
        try {
            String n = null;
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") == PackageManager.PERMISSION_GRANTED)
                n = sm.getPhoneNumber(subId);
            if ((n == null || n.isEmpty()) && can(c)) {
                SubscriptionInfo i = sm.getActiveSubscriptionInfo(subId);
                if (i != null) n = i.getNumber();
            }
            return n == null ? "" : n.trim();
        } catch (Exception e) { return ""; }
    }

    static boolean isRoamLine(Context c, int subId) { return subId >= 0 && subId == roamingLine(c); }
}
