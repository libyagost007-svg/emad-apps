package ly.emad.rasad;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** الخطوط النشطة في الجوال بأسمائها كما تظهر في الإعدادات. */
final class Lines {
    static final class L {
        int subId, slot;
        String name;
        boolean roaming;
        boolean esim;
    }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    static List<L> active(Context c) {
        List<L> out = new ArrayList<>();
        if (!allowed(c)) return out;
        try {
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            TelephonyManager tm = c.getSystemService(TelephonyManager.class);
            List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
            if (subs == null) return out;
            for (SubscriptionInfo s : subs) {
                L l = new L();
                l.subId = s.getSubscriptionId();
                l.slot = s.getSimSlotIndex();
                CharSequence dn = s.getDisplayName();
                l.name = dn == null || dn.length() == 0 ? "خط " + (l.slot + 1) : dn.toString();
                l.esim = s.isEmbedded();
                try { l.roaming = tm.createForSubscriptionId(l.subId).isNetworkRoaming(); }
                catch (RuntimeException ignored) { }
                if (!l.roaming && l.name.contains("تجوال")) l.roaming = true;
                out.add(l);
            }
        } catch (RuntimeException ignored) { }
        return out;
    }

    /** الخطوط المراقبة: ما اختاره، وإلا خط التجوال، وإلا كل الخطوط. */
    static Set<Integer> watched(Context c, List<L> lines) {
        Set<String> chosen = Store.watched(c);
        Set<Integer> out = new HashSet<>();
        if (chosen != null) {
            // اختياره يُحترم حتى لو كان الخط المختار مطفأ الآن
            for (L l : lines) if (chosen.contains(String.valueOf(l.subId))) out.add(l.subId);
            return out;
        }
        for (L l : lines) if (l.roaming) out.add(l.subId);
        if (out.isEmpty()) for (L l : lines) out.add(l.subId);
        return out;
    }
}
