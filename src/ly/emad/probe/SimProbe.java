package ly.emad.probe;

import android.os.IBinder;
import java.lang.reflect.Method;
import java.util.List;

/**
 * يشتغل كمستخدم shell (uid 2000) عبر app_process — نفس طريقة جسر ADB المجرّب في «صدى».
 * يثبت: هل shell يقدر يقفل ويفعّل الشريحة مباشرة عبر خدمة النظام isub بدون أي صفحة إعدادات، وكم ياخذ وقت.
 */
public class SimProbe {
    static final String PKG = "com.android.shell";

    public static void main(String[] a) throws Exception {
        long t0 = System.nanoTime();
        p("uid=" + android.os.Process.myUid());
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "isub");
        p("isub binder=" + (b != null));
        Class<?> stub = Class.forName("com.android.internal.telephony.ISub$Stub");
        Object isub = stub.getMethod("asInterface", IBinder.class).invoke(null, b);

        List<?> subs = activeSubs(isub);
        p("active subs=" + (subs == null ? "null" : subs.size()));
        if (subs == null || subs.isEmpty()) { p("RESULT: no SIM"); return; }
        Object info = subs.get(0);
        int subId = (int) info.getClass().getMethod("getSubscriptionId").invoke(info);
        p("subId=" + subId + " name=" + info.getClass().getMethod("getDisplayName").invoke(info)
                + " uiccAppsEnabled=" + uiccEnabled(info));

        Method set = null;
        for (Method m : isub.getClass().getMethods())
            if (m.getName().equals("setUiccApplicationsEnabled")) set = m;
        p("method setUiccApplicationsEnabled=" + (set != null ? set.toString() : "MISSING"));
        if (set == null) return;

        for (int round = 1; round <= 3; round++) {
            for (boolean en : new boolean[]{false, true}) {
                long s = System.nanoTime();
                Object r;
                try { r = set.invoke(isub, en, subId); }
                catch (java.lang.reflect.InvocationTargetException e) { p("CALL FAIL: " + e.getCause()); p("RESULT: DENIED"); return; }
                double callMs = (System.nanoTime() - s) / 1e6;
                // انتظر لين يتبدل العلم فعلاً في قاعدة الاشتراكات
                Boolean now = null; long w = System.nanoTime();
                for (int i = 0; i < 100; i++) {
                    Object in = byId(isub, subId);
                    now = in == null ? null : uiccEnabled(in);
                    if (now != null && now == en) break;
                    Thread.sleep(20);
                }
                double flagMs = (System.nanoTime() - w) / 1e6 + callMs;
                p(String.format("round %d %s: return=%s call=%.1fms flag=%s after %.1fms",
                        round, en ? "UNLOCK" : "LOCK", r, callMs, now, flagMs));
                Thread.sleep(1500);
                p("   radio after 1.5s: simState=" + simState(subId));
            }
        }
        p(String.format("RESULT: OK total=%.0fms", (System.nanoTime() - t0) / 1e6));
    }

    static List<?> activeSubs(Object isub) throws Exception {
        for (Method m : isub.getClass().getMethods()) {
            if (!m.getName().equals("getActiveSubscriptionInfoList")) continue;
            Class<?>[] pt = m.getParameterTypes();
            Object[] args = new Object[pt.length];
            for (int i = 0; i < pt.length; i++)
                args[i] = pt[i] == String.class ? (i == 0 ? PKG : null) : pt[i] == boolean.class ? Boolean.FALSE : null;
            return (List<?>) m.invoke(isub, args);
        }
        return null;
    }

    static Object byId(Object isub, int id) throws Exception {
        for (Method m : isub.getClass().getMethods()) {
            if (!m.getName().equals("getSubscriptionInfo")) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && pt[0] == int.class) return m.invoke(isub, id);
        }
        for (Method m : isub.getClass().getMethods()) {
            if (!m.getName().equals("getAllSubInfoList")) continue;
            Class<?>[] pt = m.getParameterTypes();
            Object[] args = new Object[pt.length];
            for (int i = 0; i < pt.length; i++) args[i] = pt[i] == String.class ? (i == 0 ? PKG : null) : null;
            for (Object o : (List<?>) m.invoke(isub, args))
                if ((int) o.getClass().getMethod("getSubscriptionId").invoke(o) == id) return o;
        }
        return null;
    }

    static Boolean uiccEnabled(Object info) {
        try { return (Boolean) info.getClass().getMethod("areUiccApplicationsEnabled").invoke(info); }
        catch (Exception e) { return null; }
    }

    static String simState(int subId) {
        try {
            Process pr = Runtime.getRuntime().exec(new String[]{"sh", "-c", "dumpsys telephony.registry | grep -m2 -E 'mServiceState|mDataConnectionState'"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(pr.getInputStream()));
            StringBuilder sb = new StringBuilder(); String l;
            while ((l = r.readLine()) != null) sb.append(l.trim().replaceAll("(mVoiceRegState=\\S+).*?(mDataRegState=\\S+).*", "$1 $2")).append(" | ");
            return sb.length() > 300 ? sb.substring(0, 300) : sb.toString();
        } catch (Exception e) { return "?" + e; }
    }

    static void p(String s) { System.out.println("PROBE " + s); }
}
