package ly.emad.roam.rased;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** خطوط ليبيانا والمدار المفعّلة في الجوال، بأسمائها اللي في النظام (مش مكتوبة في الكود). */
final class Lines {
    private Lines() { }

    static final class Line {
        int subId = -1, op = -1, slot = -1;
        String name = "", number = "", carrier = "", mccmnc = "";
        boolean roaming, dataLine;

        String key() { return "s" + subId; }

        String opName() { return op >= 0 ? Codes.OP_NAME[op] : carrier.isEmpty() ? name : carrier; }

        /** شركة مش ليبيانا ولا المدار (خط من دولة ثانية ولا شركة جديدة). */
        boolean foreign() { return op < 0; }

        String mcc() { int i = mccmnc.indexOf('-'); return i > 0 ? mccmnc.substring(0, i) : ""; }

        /** «المدار · 091 ••• 5174» ولا اسم الخط لو ما فيش رقم. */
        String title() {
            String n = masked();
            String nm = name.isEmpty() ? opName() : name;
            return n.isEmpty() ? nm : opName() + " · " + n;
        }

        String masked() {
            String d = number == null ? "" : number.replaceAll("\\D", "");
            if (d.startsWith("218")) d = "0" + d.substring(3);
            if (d.length() < 7) return "";
            return d.substring(0, 3) + " ••• " + d.substring(d.length() - 4);
        }
    }

    /** للاختبار بس: خطوط وهمية بدل خطوط النظام. */
    static volatile List<Line> fake;

    static boolean canRead(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    static List<Line> all(Context c) {
        List<Line> f = fake;
        if (f != null) return new ArrayList<>(f);
        List<Line> out = new ArrayList<>();
        if (!canRead(c)) return out;
        SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        if (sm == null) return out;
        List<SubscriptionInfo> act;
        try { act = sm.getActiveSubscriptionInfoList(); } catch (RuntimeException e) { act = null; }
        if (act == null) return out;
        int dd = SubscriptionManager.getDefaultDataSubscriptionId();
        for (SubscriptionInfo s : act) {
            Line l = new Line();
            l.subId = s.getSubscriptionId();
            l.slot = s.getSimSlotIndex();
            l.name = s.getDisplayName() == null ? "" : s.getDisplayName().toString().trim();
            l.carrier = s.getCarrierName() == null ? "" : s.getCarrierName().toString().trim();
            l.dataLine = l.subId == dd;
            l.number = number(c, sm, s);
            String mcc = s.getMccString(), mnc = s.getMncString();
            if (mcc != null && mnc != null) l.mccmnc = mcc + "-" + mnc;
            l.op = Codes.operatorOf(mcc, mnc, l.carrier + " " + l.name);
            if (l.op < 0) l.op = Codes.operatorOfNumber(l.number);
            try {
                if (tm != null) l.roaming = tm.createForSubscriptionId(l.subId).isNetworkRoaming();
            } catch (RuntimeException ignored) { }
            // ليبيانا والمدار، وأي شركة ثانية نعرفوا رمزها (الكاشف يجيب أكوادها)
            if (l.op >= 0 || !l.mccmnc.isEmpty()) out.add(l);
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static String number(Context c, SubscriptionManager sm, SubscriptionInfo s) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED) {
                String n = sm.getPhoneNumber(s.getSubscriptionId());
                if (n != null && !n.isEmpty()) return n;
            }
            String n = s.getNumber();
            return n == null ? "" : n;
        } catch (RuntimeException e) { return ""; }
    }

    /** الخط الأساسي: اللي اختاره، وإلا خط التجوال (اللي في تجوال الآن ولا اسمه فيه تجوال)، وإلا خط الإنترنت، وإلا الأول. */
    static Line primary(Context c, List<Line> ls) {
        if (ls.isEmpty()) return null;
        String k = Store.primaryKey(c);
        for (Line l : ls) if (l.key().equals(k)) return l;
        // خط التجوال اللي مختاره في حارس
        String t = guardTarget(c);
        if (t != null && !t.isEmpty()) for (Line l : ls) if (t.equals(l.name)) return l;
        for (Line l : ls) if (l.roaming) return l;
        for (Line l : ls) {
            String n = (l.name + " " + l.carrier).toLowerCase(Locale.ROOT);
            if (n.contains("تجوال") || n.contains("roam")) return l;
        }
        for (Line l : ls) if (l.dataLine) return l;
        return ls.get(0);
    }

    /** اسم خط التجوال في حارس (اللي يقفله زر القفل). */
    static String guardTarget(Context c) {
        try { return ly.emad.roam.Lines.target(c); } catch (RuntimeException e) { return null; }
    }

    static boolean isRoamingPick(Context c, Line l) {
        if (l == null) return false;
        String t = guardTarget(c);
        if (t != null && !t.isEmpty() && t.equals(l.name)) return true;
        String n = (l.name + " " + l.carrier).toLowerCase(Locale.ROOT);
        return l.roaming || n.contains("تجوال") || n.contains("roam");
    }

    static Line find(Context c, String key) {
        for (Line l : all(c)) if (l.key().equals(key)) return l;
        return null;
    }

    static Line forSub(Context c, int subId) {
        for (Line l : all(c)) if (l.subId == subId) return l;
        return null;
    }
}
