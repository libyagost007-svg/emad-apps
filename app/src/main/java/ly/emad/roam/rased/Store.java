package ly.emad.roam.rased;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** كل اللي يحفظه «رصيد» في الجوال: الأكواد، آخر قراءة لكل خط، سجل الإنترنت، الحدود، وآخر شحنة. */
final class Store {
    private Store() { }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("rased", Context.MODE_PRIVATE); }

    static void reset(Context c) { p(c).edit().clear().commit(); }

    // ------------------------------------------------------------------ الأكواد
    static String code(Context c, int op, int kind) {
        String k = "code." + op + "." + kind;
        SharedPreferences sp = p(c);
        dropOld(sp, op, kind, k);
        return sp.contains(k) ? sp.getString(k, "") : Codes.def(op, kind);
    }

    static boolean custom(Context c, int op, int kind) {
        String k = "code." + op + "." + kind;
        dropOld(p(c), op, kind, k);
        return p(c).contains(k);
    }

    /** *000*0# محفوظ من نسخة قبل 1.30: يتمسح، ويرجع كود المدار الصحيح. */
    private static void dropOld(SharedPreferences sp, int op, int kind, String k) {
        if (op == Codes.MADAR && kind == Codes.DATA && Codes.OLD_MADAR_DATA.equals(sp.getString(k, ""))) sp.edit().remove(k).apply();
    }

    /** كود الخط: ليبيانا والمدار من أكوادهم، وأي شركة ثانية من اللي حطّه الكاشف لرمزها (MCC-MNC). */
    static String codeFor(Context c, Lines.Line l, int kind) {
        if (l.op >= 0) return code(c, l.op, kind);
        return p(c).getString("fcode." + l.mccmnc + "." + kind, "");
    }

    static boolean customFor(Context c, Lines.Line l, int kind) {
        return l.op >= 0 ? custom(c, l.op, kind) : true;
    }

    static void setForeign(Context c, String mccmnc, int kind, String code) {
        if (code == null || code.isEmpty()) p(c).edit().remove("fcode." + mccmnc + "." + kind).apply();
        else p(c).edit().putString("fcode." + mccmnc + "." + kind, code).apply();
    }

    /** الشركة عندها أكواد محفوظة؟ */
    static boolean hasForeign(Context c, String mccmnc) {
        for (int k = 0; k < 4; k++) if (!p(c).getString("fcode." + mccmnc + "." + k, "").isEmpty()) return true;
        return false;
    }

    static void clearForeign(Context c, String mccmnc) {
        SharedPreferences.Editor e = p(c).edit();
        for (int k = 0; k < 4; k++) e.remove("fcode." + mccmnc + "." + k);
        e.remove("fname." + mccmnc);
        e.apply();
    }

    /** اسم الشركة ودولتها، باش تبان في صفحة الأكواد حتى لو الشريحة طلعت من الجوال. */
    static void setForeignName(Context c, String mccmnc, String name) { p(c).edit().putString("fname." + mccmnc, name).apply(); }

    /** الشركات اللي عندها أكواد محفوظة: رمزها ← اسمها. */
    static java.util.Map<String, String> foreignList(Context c) {
        java.util.Map<String, String> out = new java.util.TreeMap<>();
        for (java.util.Map.Entry<String, ?> e : p(c).getAll().entrySet()) {
            String k = e.getKey();
            if (k.startsWith("fcode.")) {
                String mm = k.substring(6, k.lastIndexOf('.'));
                out.put(mm, p(c).getString("fname." + mm, mm));
            }
        }
        return out;
    }

    /** آخر نسخة نزلت من ملف أكوادنا. */
    static String codesFile(Context c) { return p(c).getString("codesfile", ""); }
    static void setCodesFile(Context c, String json) { p(c).edit().putString("codesfile", json).apply(); }

    static void setCode(Context c, int op, int kind, String code) {
        String v = Codes.clean(code);
        if (v.equals(Codes.def(op, kind)) || op == Codes.MADAR && kind == Codes.DATA && v.equals(Codes.OLD_MADAR_DATA)) p(c).edit().remove("code." + op + "." + kind).apply();
        else p(c).edit().putString("code." + op + "." + kind, v).apply();
    }

    static void resetCodes(Context c, int op) {
        SharedPreferences.Editor e = p(c).edit();
        for (int k = 0; k < 4; k++) e.remove("code." + op + "." + k);
        e.apply();
    }

    /** الكود المتسلسل اللي وصلنا بيه للرقم من القائمة (زي *121*2#)، نبداو بيه المرة الجاية. */
    static String learned(Context c, String key, int kind) {
        String v = p(c).getString("learn." + key + "." + kind, "");
        if (kind == Codes.DATA && Codes.OLD_MADAR_DATA.equals(v)) { forget(c, key, kind); return ""; }
        return v;
    }
    static void learn(Context c, String key, int kind, String code) { p(c).edit().putString("learn." + key + "." + kind, code).apply(); }
    static void forget(Context c, String key, int kind) { p(c).edit().remove("learn." + key + "." + kind).apply(); }

    // ------------------------------------------------------------------ الخطوط
    static String primaryKey(Context c) { return p(c).getString("primary", ""); }
    static void setPrimary(Context c, String key) { p(c).edit().putString("primary", key).apply(); }

    static final class Snap {
        Parser.Reading r = new Parser.Reading();
        long at;
        String raw = "", rawCode = "", error = "";
        /** قداش خذت آخر قراءة، ومنها قداش كان انتظار رد الشركة (0 = ما تقاستش). */
        long tookMs, opMs;
        /** حصة كل باقة (من قائمة *222# متاع ليبيانا)، والباقات اللي ما عندكش. */
        List<Pkg> pkgs = new ArrayList<>();
        List<String> pkgNone = new ArrayList<>();
        /** الشركة قالت: ما فيش اشتراك إنترنت على الخط. إجابة صحيحة، مش خطأ. */
        boolean noNet;
        /** صلاحية الخط من رد الرصيد في التحديث هذا (ما تنحفظش): تقعد لو طلع ما فيش باقة. */
        String lineExp;

        void noNet() {
            noNet = true;
            r.dataMb = r.dataTotalMb = null;
            r.expiry = lineExp;
            pkgs = new ArrayList<>();
            pkgNone = new ArrayList<>();
        }
    }

    static final class Pkg {
        String name = "", expiry;
        Double mb, total;
        boolean unlimited;
    }

    /** خيارات قائمة الباقات اللي جابت حصة آخر مرة («1,4»)، باش المرة الجاية نسألوا عليهن بس. */
    static String pkgOpts(Context c, String key, String code) { return p(c).getString("pko." + key + "." + code, ""); }
    static void setPkgOpts(Context c, String key, String code, String v) { p(c).edit().putString("pko." + key + "." + code, v).apply(); }

    static Snap snap(Context c, String key) {
        Snap s = new Snap();
        try {
            JSONObject o = new JSONObject(p(c).getString("snap." + key, "{}"));
            if (o.has("b")) s.r.balance = o.getDouble("b");
            if (o.has("d")) s.r.dataMb = o.getDouble("d");
            if (o.has("t")) s.r.dataTotalMb = o.getDouble("t");
            if (o.has("m")) s.r.minutes = o.getLong("m");
            if (o.has("s")) s.r.sms = o.getLong("s");
            if (o.has("e")) s.r.expiry = o.getString("e");
            s.at = o.optLong("at");
            s.raw = o.optString("raw");
            s.rawCode = o.optString("rc");
            // سبب محفوظ من نسخة قبل 1.28 مكتوب بصياغتها القديمة: ما نعرضوهش، والتحديث الجاي يكتب سببه
            s.error = o.optInt("w") >= 128 ? o.optString("err") : "";
            s.noNet = o.optBoolean("nn") && s.r.dataMb == null;
            s.tookMs = o.optLong("tk");
            s.opMs = o.optLong("op");
            JSONArray pk = o.optJSONArray("pk");
            if (pk != null) for (int i = 0; i < pk.length(); i++) {
                JSONObject x = pk.getJSONObject(i);
                Pkg g = new Pkg();
                g.name = x.optString("n");
                if (x.has("d")) g.mb = x.getDouble("d");
                if (x.has("t")) g.total = x.getDouble("t");
                if (x.has("e")) g.expiry = x.getString("e");
                g.unlimited = x.optBoolean("u");
                s.pkgs.add(g);
            }
            JSONArray pn = o.optJSONArray("pn");
            if (pn != null) for (int i = 0; i < pn.length(); i++) s.pkgNone.add(pn.getString(i));
        } catch (Exception ignored) { }
        return s;
    }

    static void putSnap(Context c, String key, Snap s) {
        try {
            JSONObject o = new JSONObject();
            if (s.r.balance != null) o.put("b", s.r.balance);
            if (s.r.dataMb != null) o.put("d", s.r.dataMb);
            if (s.r.dataTotalMb != null) o.put("t", s.r.dataTotalMb);
            if (s.r.minutes != null) o.put("m", s.r.minutes);
            if (s.r.sms != null) o.put("s", s.r.sms);
            if (s.r.expiry != null) o.put("e", s.r.expiry);
            o.put("at", s.at); o.put("raw", s.raw); o.put("rc", s.rawCode); o.put("err", s.error); o.put("w", 128);
            // أي رد فيه حصة (تحديث ولا رسالة شركة) يلغي «لا يوجد اشتراك»
            s.noNet = s.noNet && s.r.dataMb == null && s.pkgs.isEmpty();
            if (s.noNet) o.put("nn", true);
            if (s.tookMs > 0) { o.put("tk", s.tookMs); o.put("op", s.opMs); }
            if (!s.pkgs.isEmpty()) {
                JSONArray pk = new JSONArray();
                for (Pkg g : s.pkgs) {
                    JSONObject x = new JSONObject();
                    x.put("n", g.name);
                    if (g.mb != null) x.put("d", g.mb);
                    if (g.total != null) x.put("t", g.total);
                    if (g.expiry != null) x.put("e", g.expiry);
                    x.put("u", g.unlimited);
                    pk.put(x);
                }
                o.put("pk", pk);
                JSONArray pn = new JSONArray();
                for (String n : s.pkgNone) pn.put(n);
                o.put("pn", pn);
            }
            p(c).edit().putString("snap." + key, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** أكبر حجم إنترنت شفناه في هالباقة (لو الشركة ما قالتش الحجم الكلي، يكون أساس الدائرة). */
    static double maxSeen(Context c, String key) {
        double m = 0;
        for (Usage.Sample s : history(c, key)) m = Math.max(m, s.mb);
        return m;
    }

    static List<Usage.Sample> history(Context c, String key) {
        List<Usage.Sample> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("hist." + key, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray x = a.getJSONArray(i);
                out.add(new Usage.Sample(x.getLong(0), x.getDouble(1)));
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void addHistory(Context c, String key, Usage.Sample s) {
        List<Usage.Sample> h = Usage.add(history(c, key), s);
        JSONArray a = new JSONArray();
        try {
            for (Usage.Sample x : h) a.put(new JSONArray().put(x.at).put(x.mb));
        } catch (Exception ignored) { }
        p(c).edit().putString("hist." + key, a.toString()).apply();
    }

    static void setHistory(Context c, String key, List<Usage.Sample> h) {
        JSONArray a = new JSONArray();
        try {
            for (Usage.Sample x : h) a.put(new JSONArray().put(x.at).put(x.mb));
        } catch (Exception ignored) { }
        p(c).edit().putString("hist." + key, a.toString()).commit();
    }

    // ------------------------------------------------------------------ التنبيهات
    static Alerts.Limits limits(Context c) {
        Alerts.Limits l = new Alerts.Limits();
        SharedPreferences sp = p(c);
        l.balance = Double.longBitsToDouble(sp.getLong("lim.bal", Double.doubleToLongBits(5)));
        l.dataMb = Double.longBitsToDouble(sp.getLong("lim.data", Double.doubleToLongBits(1024)));
        l.days = sp.getInt("lim.days", 2);
        l.minutes = sp.getLong("lim.min", 20);
        return l;
    }

    static void setLimits(Context c, Alerts.Limits l) {
        p(c).edit().putLong("lim.bal", Double.doubleToLongBits(l.balance))
                .putLong("lim.data", Double.doubleToLongBits(l.dataMb))
                .putInt("lim.days", l.days).putLong("lim.min", l.minutes).apply();
    }

    /** كل قداش يحدّث في الخلفية بالدقايق (0 = يدوي). */
    static int interval(Context c) { return 0; }   // يدوي بس: حارس ما يطلبش كود إلا لما تضغط ↻
    static void setInterval(Context c, int min) { p(c).edit().putInt("interval", min).apply(); }

    static boolean readSms(Context c) { return p(c).getBoolean("sms", true); }
    static void setReadSms(Context c, boolean on) { p(c).edit().putBoolean("sms", on).apply(); }

    /** ننبّهو مرة وحدة لكل حالة، ونعاودو بعد 12 ساعة لو مازالت. */
    static boolean shouldFire(Context c, String key, long now) {
        long last = p(c).getLong("fired." + key, 0);
        return now - last > 12 * 3_600_000L;
    }

    static void fired(Context c, String key, long now) { p(c).edit().putLong("fired." + key, now).apply(); }
    static void clearFired(Context c, String key) { p(c).edit().remove("fired." + key).apply(); }

    // ------------------------------------------------------------------ الشحن
    static void lastRecharge(Context c, String text, boolean ok, long at) {
        p(c).edit().putString("rech.text", text).putBoolean("rech.ok", ok).putLong("rech.at", at).apply();
    }

    static String lastRechargeText(Context c) { return p(c).getString("rech.text", ""); }
    static boolean lastRechargeOk(Context c) { return p(c).getBoolean("rech.ok", false); }
    static long lastRechargeAt(Context c) { return p(c).getLong("rech.at", 0); }
}
