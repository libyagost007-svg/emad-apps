package ly.emad.roam;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/** أرقام الخطوط: من الشريحة نفسها، أو من اسم الخط، أو رقم أدخله المستخدم مرة واحدة. */
final class Numbers {
    static final int NONE = 0, SYSTEM = 1, NAME = 2, MANUAL = 3;

    static final class Num {
        final String number; final int source; final String why;
        Num(String number, int source, String why) { this.number = number; this.source = source; this.why = why; }
        boolean has() { return !number.isEmpty(); }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("roam", Context.MODE_PRIVATE); }

    static String manual(Context c, String line) { return prefs(c).getString("num:" + line, ""); }

    static void setManual(Context c, String line, String number) {
        String n = clean(number);
        if (n.isEmpty()) prefs(c).edit().remove("num:" + line).apply();
        else prefs(c).edit().putString("num:" + line, n).apply();
    }

    /** أرقام وعلامة + فقط. */
    static String clean(String s) { return s == null ? "" : s.replaceAll("[^0-9+]", ""); }

    static Num of(Context c, Lines.Line l) {
        String m = manual(c, l.name);
        if (!m.isEmpty()) return new Num(m, MANUAL, "أدخلته أنت");
        String sys = clean(l.number);
        if (sys.length() >= 6) return new Num(sys, SYSTEM, "من الشريحة");
        String fromName = clean(l.name);
        if (fromName.replace("+", "").length() >= 6) return new Num(fromName, NAME, "من اسم الخط");
        return new Num("", NONE, l.on()
                ? "لا يوجد رقم مسجّل على الشريحة — أضفه مرة واحدة"
                : "موقوف، ولا يوفّر النظام رقمه — أضفه مرة واحدة");
    }

    /** النص الذي يُنسخ بزر «نسخ الكل»: سطر لكل خط له رقم. */
    static String allText(Context c, List<Lines.Line> ls) {
        StringBuilder sb = new StringBuilder();
        for (Lines.Line l : ls) {
            Num n = of(c, l);
            if (!n.has()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(l.name).append(": ").append(n.number);
        }
        return sb.toString();
    }

    static int count(Context c, List<Lines.Line> ls) {
        int k = 0;
        for (Lines.Line l : ls) if (of(c, l).has()) k++;
        return k;
    }
}
