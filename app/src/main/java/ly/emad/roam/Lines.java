package ly.emad.roam;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * الخطوط في الهاتف. أندرويد لا يعطي التطبيقات إلا الخطوط المفعّلة،
 * لذلك يحفظ التطبيق كل خط رآه أو قرأه من صفحة الإعدادات، فيبقى ظاهرًا وهو موقوف.
 */
public final class Lines {
    static final class Line {
        String name, carrier = "", sub = "", number = "", network = "";
        boolean esim, active, roaming, known;
        Boolean scannedOn;
        int slot = -1, id = -1, signal = -1, section = -1; // section: 0 فعلية، 1 eSIM، -1 غير معروف
        boolean voice, sms, data;

        boolean uicc = true, inService;     // ما يقوله النظام عن الشريحة الموجودة في القائمة
        boolean listed;                     // موجود توا في قائمة الشرائح متاع النظام (مش محفوظ من قبل بس)

        boolean on() { return active || (!known && scannedOn != null && scannedOn); }
    }

    /** للاختبار فقط: اشتراكات وهمية بدل ما يقوله النظام (اسم، مفعّل في النظام؟، في الخدمة؟). */
    static final class TestSub {
        final String name; final boolean uicc, inService; final int id;
        TestSub(String name, int id, boolean uicc, boolean inService) { this.name = name; this.id = id; this.uicc = uicc; this.inService = inService; }
    }
    static volatile List<TestSub> testSubs;

    /**
     * سامسونج لما تقفل شريحة فعلية تخليها في قائمة الاشتراكات «النشطة» (بلا خدمة)، فكان التطبيق يظنها مفعّلة.
     * القاعدة: الخط مقفول إذا النظام يقول تطبيقات الشريحة متوقفة، أو إذا قفلناه نحن ولم يرجع للخدمة بعدها.
     */
    private static boolean decideOn(Context c, String name, boolean uicc, boolean inService) {
        if (!uicc) return false;
        long at = prefs(c).getLong("off:" + name, 0);
        if (at > 0) {
            // رجع للخدمة بعد مهلة: فُعّل من مكان آخر (المودم ياخذ لحظات ليطفي بعد القفل، فلا نصدّق الخدمة فورًا)
            if (inService && System.currentTimeMillis() - at > OFF_GRACE_MS) { clearOffMark(c, name); return true; }
            return false;
        }
        return true;
    }

    static volatile long OFF_GRACE_MS = 20000;

    /** قفلناه ولم يثبت رجوعه (بلا خدمة، أو في الخدمة لكن داخل المهلة). */
    static boolean stillOff(Context c, String name, boolean inService) {
        long at = prefs(c).getLong("off:" + name, 0);
        return at > 0 && (!inService || System.currentTimeMillis() - at <= OFF_GRACE_MS);
    }

    static boolean offMarked(Context c, String name) { return prefs(c).getLong("off:" + name, 0) > 0; }
    private static void clearOffMark(Context c, String name) { prefs(c).edit().remove("off:" + name).apply(); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("roam", Context.MODE_PRIVATE); }

    static boolean canRead(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    private static Map<String, Line> stored(Context c) {
        Map<String, Line> all = new LinkedHashMap<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("lines", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Line l = new Line();
                l.name = o.getString("n");
                l.carrier = o.optString("c", "");
                l.sub = o.optString("u", "");
                l.esim = o.optBoolean("e");
                l.slot = o.optInt("s", -1);
                l.section = o.optInt("x", -1);
                l.id = o.optInt("i", -1);
                if (o.has("o")) l.scannedOn = o.optBoolean("o");
                all.put(l.name, l);
            }
        } catch (Exception ignored) { }
        return all;
    }

    static List<Line> load(Context c) {
        Map<String, Line> all = stored(c);
        boolean read = canRead(c);
        if (read) {
            SubscriptionManager sm = c.getSystemService(SubscriptionManager.class);
            TelephonyManager tm = c.getSystemService(TelephonyManager.class);
            int dv = SubscriptionManager.getDefaultVoiceSubscriptionId();
            int ds = SubscriptionManager.getDefaultSmsSubscriptionId();
            int dd = SubscriptionManager.getDefaultDataSubscriptionId();
            List<SubscriptionInfo> act = null;
            try { act = sm.getActiveSubscriptionInfoList(); } catch (RuntimeException ignored) { }
            List<TestSub> fake = testSubs;
            if (fake != null) {
                act = null;
                for (TestSub t : fake) {
                    followRename(c, all, t.id, t.name);
                    Line l = all.containsKey(t.name) ? all.get(t.name) : new Line();
                    l.name = t.name; l.id = t.id; l.uicc = t.uicc; l.inService = t.inService;
                    l.active = decideOn(c, t.name, t.uicc, t.inService);
                    l.scannedOn = l.active;
                    l.listed = true;
                    all.put(t.name, l);
                }
            }
            if (act != null) {
                for (SubscriptionInfo s : act) {
                    String n = clean(s.getDisplayName());
                    if (n.isEmpty()) n = clean(s.getCarrierName());
                    if (n.isEmpty()) continue;
                    followRename(c, all, s.getSubscriptionId(), n);
                    Line l = all.containsKey(n) ? all.get(n) : new Line();
                    l.name = n;
                    l.carrier = clean(s.getCarrierName());
                    l.esim = s.isEmbedded();
                    l.section = l.esim ? 1 : 0;
                    l.slot = s.getSimSlotIndex();
                    l.id = s.getSubscriptionId();
                    l.uicc = uiccOn(s);
                    l.inService = inService(tm, l.id);
                    l.active = decideOn(c, n, l.uicc, l.inService);
                    l.scannedOn = l.active;
                    l.listed = true;
                    l.voice = l.id == dv; l.sms = l.id == ds; l.data = l.id == dd;
                    try {
                        TelephonyManager t = tm.createForSubscriptionId(l.id);
                        l.roaming = t.isNetworkRoaming();
                        l.network = clean(t.getNetworkOperatorName());
                        SignalStrength ss = t.getSignalStrength();
                        if (ss != null) l.signal = ss.getLevel();
                    } catch (RuntimeException ignored) { }
                    try {
                        if (Build.VERSION.SDK_INT >= 33
                                && c.checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED)
                            l.number = clean(sm.getPhoneNumber(l.id));
                    } catch (RuntimeException ignored) { }
                    all.put(n, l);
                }
            }
            save(c, all.values());
        }
        for (Line l : all.values()) l.known = read;

        List<Line> out = new ArrayList<>(all.values());
        out.sort((x, y) -> {
            if (x.roaming != y.roaming) return x.roaming ? -1 : 1;
            if (x.on() != y.on()) return x.on() ? -1 : 1;
            return 0;
        });
        pickRoaming(c, out);
        return out;
    }

    /**
     * اسم الخط تغيّر من إعدادات سامسونج: نفس رقم الاشتراك في النظام باسم جديد.
     * ننقلوا كل إعداداته (الخط المستهدف، نوع الشبكة، الرقم، علامة القفل، الأيقونات) للاسم الجديد، ونشيلوا القديم.
     */
    static void followRename(Context c, Map<String, Line> all, int subId, String now) {
        if (subId < 0 || now == null || now.isEmpty()) return;
        String old = null;
        for (Line l : all.values()) if (l.id == subId && !l.name.equals(now)) { old = l.name; break; }
        if (old == null) return;
        Line keep = all.remove(old);
        if (keep != null && !all.containsKey(now)) { keep.name = now; all.put(now, keep); }
        rename(c, old, now);
    }

    /** ينقل كل مفتاح «شي:الاسم» وكل قيمة تساوي الاسم القديم، في إعدادات حارس وإعدادات الأيقونات. */
    static void rename(Context c, String old, String now) {
        for (String file : new String[]{"roam", "roam_widgets"}) {
            SharedPreferences p = c.getSharedPreferences(file, Context.MODE_PRIVATE);
            SharedPreferences.Editor e = p.edit();
            for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
                String k = en.getKey(); Object v = en.getValue();
                int i = k.indexOf(':');
                if (i > 0 && k.substring(i + 1).equals(old)) {
                    putAny(e, k.substring(0, i + 1) + now, v);
                    e.remove(k);
                } else if (v instanceof String && v.equals(old) && !"lines".equals(k)) {
                    e.putString(k, now);
                }
            }
            e.commit();
        }
    }

    private static void putAny(SharedPreferences.Editor e, String k, Object v) {
        if (v instanceof String) e.putString(k, (String) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
    }

    /** يشيل خط محذوف من القائمة المحفوظة (ومن إعداداته). خط موجود في النظام توا ما يتشالش. */
    static boolean forget(Context c, String name) {
        Map<String, Line> all = stored(c);
        if (!all.containsKey(name)) return false;
        for (Line l : load(c)) if (l.name.equals(name) && l.listed) return false;
        all.remove(name);
        save(c, all.values());
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) {
            int i = k.indexOf(':');
            if (i > 0 && k.substring(i + 1).equals(name)) e.remove(k);
        }
        if (name.equals(p.getString("target", null))) e.remove("target");
        if (name.equals(p.getString("lastRoam", null))) e.remove("lastRoam");
        e.commit();
        return true;
    }

    private static String clean(CharSequence s) { return s == null ? "" : GuardService.norm(s); }

    private static void save(Context c, Iterable<Line> ls) {
        JSONArray a = new JSONArray();
        try {
            for (Line l : ls) {
                JSONObject o = new JSONObject();
                o.put("n", l.name); o.put("c", l.carrier); o.put("u", l.sub); o.put("e", l.esim);
                o.put("s", l.slot); o.put("x", l.section); o.put("i", l.id);
                if (l.scannedOn != null) o.put("o", l.scannedOn);
                a.put(o);
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString("lines", a.toString()).apply();
    }

    /** بطاقة قُرئت من صفحة الشرائح في الإعدادات. */
    static final class Scanned {
        String name, sub;
        boolean on;
        int section;
    }

    static void mergeScan(Context c, List<Scanned> found) {
        Map<String, Line> all = stored(c);
        for (Scanned s : found) {
            Line l = all.containsKey(s.name) ? all.get(s.name) : new Line();
            l.name = s.name;
            l.sub = s.sub == null ? "" : s.sub;
            l.scannedOn = s.on;
            if (s.section >= 0) { l.section = s.section; l.esim = s.section == 1; }
            all.put(s.name, l);
        }
        save(c, all.values());
        prefs(c).edit().putLong("scannedAt", System.currentTimeMillis()).apply();
    }

    static long scannedAt(Context c) { return prefs(c).getLong("scannedAt", 0); }

    static void setOn(Context c, String name, boolean on) {
        // علامة «قفلناه» تبقى حتى نفعّله أو يرجع للخدمة — لأن سامسونج تخلي الشريحة المقفولة في قائمة النشطة
        if (on) clearOffMark(c, name); else prefs(c).edit().putLong("off:" + name, System.currentTimeMillis()).apply();
        Map<String, Line> all = stored(c);
        Line l = all.get(name);
        if (l == null) return;
        l.scannedOn = on;
        save(c, all.values());
    }

    /** هل الخط مفعّل الآن حسب النظام نفسه؟ null إذا لا نعرف (لا صلاحية). */
    static Boolean activeNow(Context c, String name) {
        if (!canRead(c)) return null;
        List<TestSub> fake = testSubs;
        if (fake != null) {
            for (TestSub t : fake) if (GuardService.same(t.name, name)) return t.uicc && !stillOff(c, t.name, t.inService);
            return false;
        }
        try {
            List<SubscriptionInfo> act = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (act == null) return false;
            TelephonyManager tm = c.getSystemService(TelephonyManager.class);
            for (SubscriptionInfo s : act)
                if (GuardService.same(clean(s.getDisplayName()), name) || GuardService.same(clean(s.getCarrierName()), name)) {
                    boolean uicc = uiccOn(s);
                    // «نشط» عند سامسونج لا يعني مفعّل: نفس قاعدة load بدون مسح العلامة
                    return uicc && !stillOff(c, name, inService(tm, s.getSubscriptionId()));
                }
            return false;
        } catch (RuntimeException e) { return null; }
    }

    /** هل تطبيقات الشريحة مفعّلة («استخدام SIM»)؟ واجهة مخفية في أندرويد، لو انمنعت نعتمد على علامة القفل. */
    static boolean uiccOn(SubscriptionInfo s) {
        try { return (Boolean) SubscriptionInfo.class.getMethod("areUiccApplicationsEnabled").invoke(s); }
        catch (Throwable t) { return true; }
    }

    static boolean inService(TelephonyManager tm, int id) {
        try {
            android.telephony.ServiceState ss = tm.createForSubscriptionId(id).getServiceState();
            return ss != null && ss.getState() == android.telephony.ServiceState.STATE_IN_SERVICE;
        } catch (Throwable t) { return false; }
    }

    static List<String> knownNames(Context c) { return new ArrayList<>(stored(c).keySet()); }

    /** هل هذا الخط هو خط بيانات الإنترنت الآن؟ null إذا لا نعرف. */
    static Boolean isDataLine(Context c, String name) {
        if (!canRead(c)) return null;
        try {
            int dd = SubscriptionManager.getDefaultDataSubscriptionId();
            if (dd < 0) return null;
            List<SubscriptionInfo> act = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (act == null) return false;
            for (SubscriptionInfo s : act)
                if (s.getSubscriptionId() == dd)
                    return GuardService.same(clean(s.getDisplayName()), name) || GuardService.same(clean(s.getCarrierName()), name);
            return false;
        } catch (RuntimeException e) { return null; }
    }

    /** اسم خط البيانات الحالي (أو null). */
    static String dataLineName(Context c) {
        if (!canRead(c)) return null;
        try {
            int dd = SubscriptionManager.getDefaultDataSubscriptionId();
            List<SubscriptionInfo> act = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (act == null) return null;
            for (SubscriptionInfo s : act) if (s.getSubscriptionId() == dd) {
                String n = clean(s.getDisplayName());
                return n.isEmpty() ? clean(s.getCarrierName()) : n;
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    /** عندما يدخل خط جديد في التجوال يصبح هو الخط المستهدف تلقائيًا. */
    private static void pickRoaming(Context c, List<Line> ls) {
        String roam = null;
        for (Line l : ls) if (l.roaming) { roam = l.name; break; }
        SharedPreferences p = prefs(c);
        if (roam != null && !roam.equals(p.getString("lastRoam", null)))
            p.edit().putString("lastRoam", roam).putString("target", roam).apply();
    }

    static String target(Context c, List<Line> ls) {
        String t = prefs(c).getString("target", null);
        if (t != null) for (Line l : ls) if (l.name.equals(t)) return t;
        for (Line l : ls) if (l.roaming) return l.name;
        for (Line l : ls) if (l.esim) return l.name;
        return ls.isEmpty() ? null : ls.get(0).name;
    }

    public static String target(Context c) { return target(c, load(c)); }

    /** خطوط موجودة في الجوال بس موقوفة توا: «رصيد» يورّيها «موقوف» وما يطلبش رصيدها. */
    public static List<String> stopped(Context c) {
        List<String> out = new ArrayList<>();
        try { for (Line l : load(c)) if (l.listed && !l.on()) out.add(l.name); } catch (RuntimeException ignored) { }
        return out;
    }

    static void setTarget(Context c, String n) { prefs(c).edit().putString("target", n).apply(); }

    /** الخط الذي يُوقف تلقائيًا حين يمنع الهاتف أكثر من خطين مفعّلين (null = اسأل كل مرة). */
    /** آخر نوع شبكة اختاره التطبيق لهذا الخط (5G / LTE / 3G)، أو null. */
    static String netMode(Context c, String name) { return prefs(c).getString("netmode:" + name, null); }

    static void setNetMode(Context c, String name, String tech) { prefs(c).edit().putString("netmode:" + name, tech).apply(); }

    // ------------------------------------------------------------------ تثبيت نوع الشبكة، والنوع الحقيقي
    /** النوع المثبّت على الخط («3G»)، ولا null. المفتاح «pin:الاسم» يمشي مع الخط لو تبدّل اسمه، وينمسح لو انشال. */
    static String pin(Context c, String name) { return prefs(c).getString("pin:" + name, null); }

    static void setPin(Context c, String name, String tech) {
        if (tech == null) prefs(c).edit().remove("pin:" + name).apply(); else prefs(c).edit().putString("pin:" + name, tech).apply();
    }

    /** كل التثبيتات: الاسم ← النوع. */
    static Map<String, String> pins(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet())
            if (e.getKey().startsWith("pin:") && e.getValue() instanceof String) m.put(e.getKey().substring(4), (String) e.getValue());
        return m;
    }

    /** الخطوط المثبّتة والمفعّلة توا (صفحة الشبكة تعرض المفعّلة بس)، إلا skip. */
    static List<String> pinned(Context c, String skip) {
        List<String> out = new ArrayList<>();
        if (pins(c).isEmpty()) return out;
        for (Line l : load(c)) if (pin(c, l.name) != null && !l.name.equals(skip) && l.on()) out.add(l.name);
        return out;
    }

    /** آخر نوع قريناه من صفحة الشبكة في الجوال نفسه (مش آخر ضغطة)، ومتى. */
    static String real(Context c, String name) {
        String v = prefs(c).getString("real:" + name, null);
        return v == null ? null : v.substring(0, v.indexOf('|'));
    }

    static long realAt(Context c, String name) {
        String v = prefs(c).getString("real:" + name, null);
        return v == null ? 0 : Long.parseLong(v.substring(v.indexOf('|') + 1));
    }

    static void setReal(Context c, String name, String tech) {
        prefs(c).edit().putString("real:" + name, tech + "|" + System.currentTimeMillis()).apply();
    }

    static String autoOff(Context c) { return prefs(c).getString("autoOff", null); }

    static void setAutoOff(Context c, String n) {
        if (n == null) prefs(c).edit().remove("autoOff").apply(); else prefs(c).edit().putString("autoOff", n).apply();
    }

    static Line find(Context c, String n) {
        for (Line l : load(c)) if (l.name.equals(n)) return l;
        return null;
    }
}
