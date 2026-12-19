package ly.emad.miqat;

import android.content.Context;
import android.content.SharedPreferences;

/** إعدادات ساعة واحدة على الشاشة الرئيسية. */
final class Cfg {
    static final int H_AUTO = 0, H_12 = 1, H_24 = 2;
    static final int TAP_ALARM = 0, TAP_CLOCK = 1, TAP_SETTINGS = 2;

    int face = Face.PHOTO, size = 92, shape, bg, bgA, alpha = 100, accent, fg, hour = H_AUTO, tap = TAP_ALARM;
    boolean seconds, date;

    static Cfg of(int faceId) {
        Cfg c = new Cfg();
        c.applyFace(Face.get(faceId));
        return c;
    }

    /** اختيار واجهة يعيد ألوانها الافتراضية ويحتفظ بالحجم والشفافية وطريقة اللمس. */
    void applyFace(Face f) {
        face = f.id; shape = f.shape; bg = f.bg; bgA = f.bgA; accent = f.accent; fg = f.fg;
        seconds = f.seconds; date = f.date;
    }

    Face f() { return Face.get(face); }

    Cfg copy() {
        Cfg n = new Cfg();
        n.face = face; n.size = size; n.shape = shape; n.bg = bg; n.bgA = bgA; n.alpha = alpha; n.accent = accent;
        n.fg = fg; n.hour = hour; n.tap = tap; n.seconds = seconds; n.date = date;
        return n;
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("miqat", Context.MODE_PRIVATE); }

    static boolean has(Context c, String key) { return sp(c).contains(key + "_face"); }

    static Cfg load(Context c, String key) {
        SharedPreferences p = sp(c);
        if (!p.contains(key + "_face")) return null;
        Cfg f = Cfg.of(p.getInt(key + "_face", Face.PHOTO));
        f.size = p.getInt(key + "_size", f.size);
        f.shape = p.getInt(key + "_shape", f.shape);
        f.bg = p.getInt(key + "_bg", f.bg);
        f.bgA = p.getInt(key + "_bgA", f.bgA);
        f.alpha = p.getInt(key + "_alpha", f.alpha);
        f.accent = p.getInt(key + "_accent", f.accent);
        f.fg = p.getInt(key + "_fg", f.fg);
        f.hour = p.getInt(key + "_hour", f.hour);
        f.tap = p.getInt(key + "_tap", f.tap);
        f.seconds = p.getBoolean(key + "_sec", f.seconds);
        f.date = p.getBoolean(key + "_date", f.date);
        return f;
    }

    /** إعدادات الأداة id، وإن لم تُحفظ بعد فآخر ما اختير (أو الافتراضي). */
    static Cfg forWidget(Context c, int id) {
        Cfg f = load(c, "w" + id);
        if (f == null) f = load(c, "pending");
        if (f == null) f = load(c, "last");
        if (f == null) f = Cfg.of(Face.PHOTO);
        return f;
    }

    void save(Context c, String key) {
        sp(c).edit()
                .putInt(key + "_face", face).putInt(key + "_size", size).putInt(key + "_shape", shape)
                .putInt(key + "_bg", bg).putInt(key + "_bgA", bgA).putInt(key + "_alpha", alpha)
                .putInt(key + "_accent", accent).putInt(key + "_fg", fg).putInt(key + "_hour", hour)
                .putInt(key + "_tap", tap).putBoolean(key + "_sec", seconds).putBoolean(key + "_date", date)
                .apply();
    }

    static void delete(Context c, String key) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String s : new String[]{"_face", "_size", "_shape", "_bg", "_bgA", "_alpha", "_accent", "_fg", "_hour",
                "_tap", "_sec", "_date"}) e.remove(key + s);
        e.apply();
    }
}
