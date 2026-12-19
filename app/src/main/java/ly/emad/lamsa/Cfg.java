package ly.emad.lamsa;

import android.content.Context;
import android.content.SharedPreferences;

/** إعدادات أداة واحدة على الشاشة الرئيسية. */
final class Cfg {
    static final int WIFI = 0, BT = 1;

    int bg = 0xFF13224A, bgA = 70, ic = 0xFFE8C77E, icA = 100, size = 64;
    boolean label = true, border = true;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("lamsa", Context.MODE_PRIVATE); }

    Cfg copy() {
        Cfg n = new Cfg();
        n.bg = bg; n.bgA = bgA; n.ic = ic; n.icA = icA; n.size = size; n.label = label; n.border = border;
        return n;
    }

    /** إعدادات الأداة رقم id، وإن لم تُحفظ بعد فآخر إعدادات استُخدمت لنفس النوع. */
    static Cfg load(Context c, int kind, int id) {
        SharedPreferences p = sp(c);
        String k = p.contains("w" + id + "_bg") ? "w" + id : "last" + kind;
        Cfg f = new Cfg();
        f.bg = p.getInt(k + "_bg", f.bg);
        f.bgA = p.getInt(k + "_bgA", f.bgA);
        f.ic = p.getInt(k + "_ic", f.ic);
        f.icA = p.getInt(k + "_icA", f.icA);
        f.size = p.getInt(k + "_size", f.size);
        f.label = p.getBoolean(k + "_label", f.label);
        f.border = p.getBoolean(k + "_border", f.border);
        return f;
    }

    void save(Context c, int kind, int id) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : new String[]{"w" + id, "last" + kind}) {
            e.putInt(k + "_bg", bg).putInt(k + "_bgA", bgA).putInt(k + "_ic", ic).putInt(k + "_icA", icA)
                    .putInt(k + "_size", size).putBoolean(k + "_label", label).putBoolean(k + "_border", border);
        }
        e.apply();
    }

    static void delete(Context c, int id) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String s : new String[]{"_bg", "_bgA", "_ic", "_icA", "_size", "_label", "_border"}) e.remove("w" + id + s);
        e.apply();
    }

    static String name(int kind) { return kind == WIFI ? "الواي فاي" : "البلوتوث"; }
}
