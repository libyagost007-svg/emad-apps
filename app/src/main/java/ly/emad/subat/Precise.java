package ly.emad.subat;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/**
 * «قياس دقيق»: يشعّل التصحيح اللاسلكي وحده، يقرأ أرقام البطارية الحقيقية من أندرويد،
 * ويطفيه فورًا أول ما تطلع القراءة (قبل حتى ما نحسب النسب). لو كان مشعول من قبل ما نلمسوش.
 */
final class Precise {
    private Precise() { }

    interface Link {
        void open(Context c) throws Exception;
        String run(String cmd) throws Exception;
        void close();
    }

    /** الاتصال الحقيقي عبر ADB داخل الهاتف. */
    static final class AdbLink implements Link {
        private Adb a;
        @Override public void open(Context c) throws Exception {
            if (!Radio.onWifi(c)) throw new Exception("القياس الدقيق يحتاج إلى واي فاي. اتصل بالواي فاي ثم أعد القياس.");
            a = Adb.get(c);
            a.disconnect();
            try { a.connectTls(c, 20_000); }
            catch (io.github.muntashirakon.adb.AdbPairingRequiredException e) {
                Engine.prefs(c).edit().putBoolean("paired", false).apply();
                throw new Exception("فقد الهاتف الاقتران. أعد الإعداد لمرة واحدة.");
            }
        }
        @Override public String run(String cmd) throws Exception { return a.exec(cmd); }
        @Override public void close() { try { if (a != null) a.disconnect(); } catch (Throwable ignored) { } }
    }

    /** آخر حالة للواجهة. */
    static volatile String line = "";
    /** للاختبار: ترتيب الخطوات (on / read / off) في آخر قياس. */
    static final java.util.List<String> trace = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static final String WE_DEV = "we_dev", WE_WIFI = "we_wifi";
    static volatile boolean measuring;

    /**
     * يرجّع اللي شعّله سُبات بنفسه لو انقطع القياس (انقفل التطبيق أو طفى الجوال).
     * ما يلمسش اللي شعّلته إنت.
     */
    static synchronized void cleanup(Context c) {
        if (measuring) return;
        SharedPreferences p = Engine.prefs(c);
        if (!p.getBoolean(WE_WIFI, false) && !p.getBoolean(WE_DEV, false)) return;
        try {
            if (p.getBoolean(WE_WIFI, false) && Adb.canToggle(c)) Adb.setWireless(c, false);
            if (p.getBoolean(WE_DEV, false) && Adb.canToggle(c)) Adb.setDeveloper(c, false);
        } catch (RuntimeException ignored) { }
        p.edit().remove(WE_WIFI).remove(WE_DEV).commit();
    }

    /**
     * جلسة قصيرة: يشعّل خيارات المطور والتصحيح اللاسلكي (لو مطفيين)، ينفّذ الأوامر، ويطفيهم فور ما تطلع النتيجة.
     * يرجّع مخرجات الأوامر بالترتيب.
     */
    static String[] session(Context c, Link link, String reading, String... cmds) throws Exception {
        SharedPreferences p = Engine.prefs(c);
        boolean devOn = false, wifiOn = false;
        String[] out = new String[cmds.length];
        trace.clear();
        measuring = true;
        try {
            if (!Adb.canToggle(c)) throw new Exception("القياس الدقيق يحتاج إلى إعداد لمرة واحدة.");
            if (!Adb.developer(c)) {
                line = "جارٍ تشغيل خيارات المطور…";
                p.edit().putBoolean(WE_DEV, true).commit(); // قبل التشغيل، باش لو انقطع نعرف نطفيها
                Adb.setDeveloper(c, true);
                devOn = true;
                trace.add("dev_on");
            }
            if (!Adb.wireless(c)) {
                line = "جارٍ تشغيل التصحيح اللاسلكي…";
                p.edit().putBoolean(WE_WIFI, true).commit();
                Adb.setWireless(c, true);
                wifiOn = true;
                trace.add("on");
            }
            line = reading;
            link.open(c);
            for (int i = 0; i < cmds.length; i++) out[i] = link.run(cmds[i]);
            trace.add("read");
        } finally {
            link.close();
            // أول ما تطلع القراءة: نطفي اللي شعّلناه إحنا بس، التصحيح أول وبعده خيارات المطور
            if (wifiOn) try { Adb.setWireless(c, false); trace.add("off"); } catch (RuntimeException ignored) { }
            if (devOn) try { Adb.setDeveloper(c, false); trace.add("dev_off"); } catch (RuntimeException ignored) { }
            SharedPreferences.Editor ed = p.edit();
            if (wifiOn) ed.remove(WE_WIFI);
            if (devOn) ed.remove(WE_DEV);
            ed.commit();
            measuring = false;
            line = devOn ? "أُطفئ التصحيح اللاسلكي وخيارات المطور ✓" : wifiOn ? "أُطفئ التصحيح اللاسلكي ✓" : "";
        }
        return out;
    }

    static Drain.Result measure(Context c, Link link) throws Exception {
        String[] o = session(c, link, "جارٍ قراءة أرقام البطارية…", Drain.CMD);
        String dump = o[0];
        Drain.Stats st = Drain.parse(dump);
        if (st.capacity >= 1000 && st.capacity <= 20000) Engine.prefs(c).edit().putInt("design_mah", (int) st.capacity).apply();
        if (st.global.isEmpty() && st.uids.isEmpty()) throw new Exception("لم يُرجع أندرويد أرقام بطارية. اشحن قليلًا وحاول من جديد.");
        long now = System.currentTimeMillis();
        Map<Integer, Drain.Line> lines = Radio.lines(c, now - Engine.DAY, now);
        Drain.Result r = Drain.precise(st, names(c), lines);
        save(c, r);
        return r;
    }

    static Drain.Names names(Context c) {
        PackageManager pm = c.getPackageManager();
        return uid -> {
            String[] pk = pm.getPackagesForUid(uid);
            if (pk == null || pk.length == 0) return null;
            String best = pk[0];
            boolean sys = true;
            for (String p : pk) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                    boolean s = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && pm.getLaunchIntentForPackage(p) == null;
                    if (!s) { sys = false; best = p; break; }
                } catch (PackageManager.NameNotFoundException ignored) { }
            }
            if (best.equals("com.google.android.gms")) sys = true;
            return new String[]{label(pm, best), sys ? "1" : "0"};
        };
    }

    static String label(PackageManager pm, String p) {
        try { return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0))); } catch (Throwable t) { return p; }
    }

    // ───────────── حفظ آخر قياس ─────────────
    static void save(Context c, Drain.Result r) {
        try {
            JSONArray a = new JSONArray();
            for (Drain.Row x : r.rows)
                a.put(new JSONObject().put("k", x.key).put("n", x.name).put("t", x.tab).put("m", x.mah).put("d", x.detail));
            Engine.prefs(c).edit().putString("precise_rows", a.toString()).putLong("precise_at", System.currentTimeMillis()).apply();
        } catch (Exception ignored) { }
    }

    static Drain.Result load(Context c) {
        SharedPreferences p = Engine.prefs(c);
        String s = p.getString("precise_rows", null);
        if (s == null) return null;
        try {
            JSONArray a = new JSONArray(s);
            Drain.Result r = new Drain.Result();
            r.precise = true;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                r.rows.add(new Drain.Row(o.getString("k"), o.getString("n"), o.getInt("t"), o.getDouble("m"), o.optString("d")));
            }
            return Drain.finish(r);
        } catch (Exception e) { return null; }
    }

    static long at(Context c) { return Engine.prefs(c).getLong("precise_at", 0); }
}
