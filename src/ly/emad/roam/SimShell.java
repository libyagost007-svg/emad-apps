package ly.emad.roam;

import android.content.Intent;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.IBinder;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * الوضع البرقي — يشتغل كمستخدم shell (uid 2000) عبر app_process، يُطلق مرة عبر جسر ADB داخل التطبيق.
 * shell يملك MODIFY_PHONE_STATE و WRITE_EMBEDDED_SUBSCRIPTIONS، فيقفل ويفعّل الشرائح مباشرة بدون صفحة الإعدادات.
 *
 *  serve <uid>   خادم دائم على مقبس محلي مجرّد؛ لا يقبل إلا من تطبيق حارس التجوال (uid يُفحص من نواة النظام)
 *  once <CMD..>  تنفيذ أمر واحد وطباعة النتيجة ثم الخروج
 *
 * الأوامر: PING | LIST | OFF <subId> | ON <subId> | QUIT
 * الرد سطر واحد يبدأ بـ OK أو ERR أو FULL (لا مكان لخط ثالث نشط).
 */
public final class SimShell {
    public static final String SOCK = "ly.emad.roam.sim";
    static final String PKG = "com.android.shell";
    static final int INVALID = -1;

    private Object isub, euicc;

    public static void main(String[] a) {
        try {
            SimShell s = new SimShell();
            if (a.length > 0 && a[0].equals("serve")) { s.serve(Integer.parseInt(a[1])); return; }
            if (a.length > 0 && a[0].equals("once")) {
                StringBuilder c = new StringBuilder();
                for (int i = 1; i < a.length; i++) c.append(i > 1 ? " " : "").append(a[i]);
                System.out.println(s.handle(c.toString()));
                System.out.flush();
                System.exit(0);
            }
            if (a.length > 1 && a[0].equals("call")) { // عميل تشخيص: يكلم الخادم
                StringBuilder c = new StringBuilder();
                for (int i = 1; i < a.length; i++) c.append(i > 1 ? " " : "").append(a[i]);
                System.out.println(call(c.toString()));
                System.exit(0);
            }
            System.out.println("ERR usage");
        } catch (Throwable t) {
            System.out.println("ERR " + t);
            t.printStackTrace();
        }
        System.exit(0);
    }

    SimShell() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Method get = sm.getMethod("getService", String.class);
        IBinder b = (IBinder) get.invoke(null, "isub");
        isub = Class.forName("com.android.internal.telephony.ISub$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
        IBinder e = (IBinder) get.invoke(null, "econtroller");
        if (e != null) euicc = Class.forName("com.android.internal.telephony.euicc.IEuiccController$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, e);
    }

    /** يرسل أمرًا للخادم الدائم ويرجع الرد (يُستخدم من التطبيق ومن التشخيص). */
    public static String call(String cmd) throws java.io.IOException {
        try (LocalSocket c = new LocalSocket()) {
            c.connect(new android.net.LocalSocketAddress(SOCK));
            c.setSoTimeout(15000);
            c.getOutputStream().write((cmd + "\n").getBytes("UTF-8"));
            c.getOutputStream().flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            String l = r.readLine();
            return l == null ? "ERR closed" : l;
        }
    }

    // ---------------- الخادم ----------------
    void serve(int allowedUid) throws Exception {
        LocalServerSocket ss;
        try { ss = new LocalServerSocket(SOCK); }
        catch (java.io.IOException taken) {
            // خادم قديم شغّال: اطلب منه الخروج ثم خذ مكانه
            try (LocalSocket c = new LocalSocket()) {
                c.connect(new android.net.LocalSocketAddress(SOCK));
                c.getOutputStream().write("QUIT\n".getBytes());
            } catch (Throwable ignore) { }
            SystemClock.sleep(300);
            ss = new LocalServerSocket(SOCK);
        }
        System.out.println("READY pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid()
                + " euicc=" + (euicc != null));
        System.out.flush();
        while (true) {
            final LocalSocket s = ss.accept();
            int uid = -1;
            try { uid = s.getPeerCredentials().getUid(); } catch (Throwable ignore) { }
            if (uid != allowedUid) { // أمان: لا أحد غير حارس التجوال يتحكم بالشرائح
                try { s.getOutputStream().write("ERR denied\n".getBytes()); s.close(); } catch (Throwable ignore) { }
                continue;
            }
            new Thread(() -> {
                try {
                    BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()));
                    String line = r.readLine();
                    String res = line == null ? "ERR empty" : handle(line.trim());
                    OutputStream o = s.getOutputStream();
                    o.write((res + "\n").getBytes("UTF-8"));
                    o.flush();
                    s.close();
                    if ("QUIT".equals(line)) System.exit(0);
                } catch (Throwable t) { try { s.close(); } catch (Throwable ignore) { } }
            }).start();
        }
    }

    // ---------------- الأوامر ----------------
    synchronized String handle(String cmd) {
        try {
            String[] p = cmd.split(" ");
            switch (p[0]) {
                case "PING": return "OK pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid() + " euicc=" + (euicc != null);
                case "QUIT": return "OK bye";
                case "LIST": return "OK " + list();
                case "OFF": return set(Integer.parseInt(p[1]), false);
                case "ON":  return set(Integer.parseInt(p[1]), true);
                default: return "ERR unknown";
            }
        } catch (java.lang.reflect.InvocationTargetException e) {
            return "ERR " + e.getCause();
        } catch (Throwable t) {
            return "ERR " + t;
        }
    }

    /** subId|slot|embedded|uiccApps|cardId|port|name ; ... (كل الاشتراكات بما فيها الموقوفة) */
    String list() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Object si : all()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(id(si)).append('|').append(i(si, "getSimSlotIndex")).append('|')
              .append(b(si, "isEmbedded") ? 1 : 0).append('|').append(b(si, "areUiccApplicationsEnabled") ? 1 : 0).append('|')
              .append(i(si, "getCardId")).append('|').append(port(si)).append('|')
              .append(String.valueOf(si.getClass().getMethod("getDisplayName").invoke(si)).replace('|', ' ').replace(';', ' '));
        }
        return sb.toString();
    }

    String set(int subId, boolean on) throws Exception {
        long t0 = SystemClock.elapsedRealtime();
        Object si = find(subId);
        if (si == null) return "ERR nosub";
        boolean emb = b(si, "isEmbedded");
        if (!emb) {
            invoke(isub, "setUiccApplicationsEnabled", on, subId);
            // العلم في قاعدة الاشتراكات يتبدل فورًا؛ المودم ينفّذ خلال لحظات
            for (int k = 0; k < 50; k++) {
                Object n = find(subId);
                if (n != null && b(n, "areUiccApplicationsEnabled") == on) return "OK psim ms=" + (SystemClock.elapsedRealtime() - t0);
                SystemClock.sleep(20);
            }
            return "ERR noflag";
        }
        if (euicc == null) return "ERR noeuicc";
        int card = i(si, "getCardId");
        if (on) {
            if (activeCount() >= 2 && i(si, "getSimSlotIndex") < 0) return "FULL";
            invoke(euicc, "switchToSubscription", card, subId, PKG, pending());
        } else {
            invoke(euicc, "switchToSubscriptionWithPort", card, INVALID, port(si), PKG, pending());
        }
        // تبديل eSIM غير متزامن: ننتظر النظام يأكد
        for (int k = 0; k < 120; k++) {
            Object n = find(subId);
            boolean active = n != null && i(n, "getSimSlotIndex") >= 0;
            if (active == on) return "OK esim ms=" + (SystemClock.elapsedRealtime() - t0);
            SystemClock.sleep(100);
        }
        return "ERR timeout";
    }

    int activeCount() throws Exception {
        int n = 0;
        for (Object si : all()) if (i(si, "getSimSlotIndex") >= 0 && b(si, "areUiccApplicationsEnabled")) n++;
        return n;
    }

    // ---------------- أدوات ----------------
    Object find(int subId) throws Exception {
        for (Object si : all()) if (id(si) == subId) return si;
        return null;
    }

    List<?> all() throws Exception {
        for (Method m : isub.getClass().getMethods()) {
            if (!m.getName().equals("getAllSubInfoList")) continue;
            Class<?>[] pt = m.getParameterTypes();
            Object[] args = new Object[pt.length];
            for (int k = 0; k < pt.length; k++) args[k] = pt[k] == String.class ? (k == 0 ? PKG : null) : pt[k] == boolean.class ? Boolean.FALSE : null;
            List<?> l = (List<?>) m.invoke(isub, args);
            return l == null ? new ArrayList<>() : l;
        }
        return new ArrayList<>();
    }

    static int id(Object si) throws Exception { return (int) si.getClass().getMethod("getSubscriptionId").invoke(si); }
    static int i(Object o, String m) { try { return (int) o.getClass().getMethod(m).invoke(o); } catch (Throwable t) { return -1; } }
    static boolean b(Object o, String m) { try { return (boolean) o.getClass().getMethod(m).invoke(o); } catch (Throwable t) { return false; } }
    static int port(Object si) { int p = i(si, "getPortIndex"); return p < 0 ? 0 : p; }

    static Object invoke(Object target, String name, Object... args) throws Exception {
        for (Method m : target.getClass().getMethods())
            if (m.getName().equals(name) && m.getParameterTypes().length == args.length) return m.invoke(target, args);
        throw new NoSuchMethodException(name + "/" + args.length);
    }

    /** PendingIntent باسم com.android.shell (EuiccController يرسل النتيجة عليه ولا يقبل null). */
    static Object pending() throws Exception {
        Class<?> amc = Class.forName("android.app.ActivityManager");
        Object am = amc.getMethod("getService").invoke(null);
        Intent it = new Intent("ly.emad.roam.SIM_RESULT").setPackage(PKG);
        Object sender = null;
        for (Method m : am.getClass().getMethods()) {
            if (!m.getName().equals("getIntentSenderWithFeature")) continue;
            Class<?>[] pt = m.getParameterTypes();
            Object[] v = new Object[pt.length];
            int ints = 0, strs = 0;
            for (int k = 0; k < pt.length; k++) {
                if (pt[k] == int.class) {
                    // type, requestCode, flags, userId
                    v[k] = ints == 0 ? 1 /*INTENT_SENDER_BROADCAST*/ : ints == 2 ? 0x04000000 /*IMMUTABLE*/ : 0;
                    ints++;
                } else if (pt[k] == String.class) { v[k] = strs == 0 ? PKG : null; strs++; }
                else if (pt[k] == Intent[].class) v[k] = new Intent[]{it};
                else if (pt[k] == String[].class) v[k] = new String[]{null};
                else v[k] = null;
            }
            sender = m.invoke(am, v);
            break;
        }
        if (sender == null) throw new IllegalStateException("no intent sender");
        Class<?> iis = Class.forName("android.content.IIntentSender");
        Constructor<?> c = Class.forName("android.app.PendingIntent").getDeclaredConstructor(iis);
        c.setAccessible(true);
        return c.newInstance(sender);
    }
}
