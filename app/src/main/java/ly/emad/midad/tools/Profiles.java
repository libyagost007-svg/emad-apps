package ly.emad.midad.tools;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** Keyboard per app: pref app_keyboard_profiles = JSON {package: {lang, digits, bar}}. */
final class Profiles {
    private Profiles() { }

    static final String[] BAR_IDS = {"", "chat", "work", "notes"};
    static final String[] BAR_NAMES = {"الافتراضي", "المحادثات", "العمل", "الكتابة"};
    static final String[][] BAR_TOOLS = {null,
            {"emoji", "media", "clipboard", "translate", "app_profile"},
            {"reply_templates", "translate", "clipboard", "text_edit", "app_profile"},
            {"text_edit", "clipboard_folders", "clipboard", "translate", "app_profile"}};
    static final String[] DIGIT_NAMES = {"حسب الإعدادات", "مخفي", "ظاهر", "أرقام عربية"};

    static JSONObject all(Context c) {
        try { return new JSONObject(Prefs.s(c, "app_keyboard_profiles", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static JSONObject get(Context c, String pkg) {
        if (pkg == null) return null;
        return all(c).optJSONObject(pkg);
    }

    static void put(Context c, String pkg, String key, Object v) {
        try {
            JSONObject a = all(c);
            JSONObject p = a.optJSONObject(pkg);
            if (p == null) p = new JSONObject();
            if (v == null) p.remove(key); else p.put(key, v);
            if (p.length() == 0) a.remove(pkg); else a.put(pkg, p);
            Prefs.put(c, "app_keyboard_profiles", a.toString());
        } catch (Exception ignored) { }
    }

    static void remove(Context c, String pkg) {
        JSONObject a = all(c);
        a.remove(pkg);
        Prefs.put(c, "app_keyboard_profiles", a.toString());
    }

    static List<String> packages(Context c) {
        List<String> l = new ArrayList<>();
        for (Iterator<String> it = all(c).keys(); it.hasNext(); ) l.add(it.next());
        return l;
    }

    static String[] toolbar(Context c, String pkg) {
        JSONObject p = get(c, pkg);
        if (p == null) return null;
        String bar = p.optString("bar", "");
        for (int i = 1; i < BAR_IDS.length; i++) if (BAR_IDS[i].equals(bar)) return BAR_TOOLS[i].clone();
        return null;
    }

    static String lang(Context c, String pkg) {
        JSONObject p = get(c, pkg);
        String l = p == null ? "" : p.optString("lang", "");
        return l.isEmpty() ? null : l;
    }

    /** -1 as settings, 0 hidden, 1 shown, 2 Arabic digits. */
    static int digits(Context c, String pkg) {
        JSONObject p = get(c, pkg);
        return p == null ? -1 : p.optInt("digits", -1);
    }

    static String appName(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return pkg; }
    }

    static String summary(Context c, String pkg) {
        JSONObject p = get(c, pkg);
        if (p == null) return "الافتراضي";
        List<String> parts = new ArrayList<>();
        String l = p.optString("lang", "");
        if (!l.isEmpty()) parts.add(LangPanel.name(l));
        int d = p.optInt("digits", -1);
        if (d >= 0) parts.add("الأرقام: " + DIGIT_NAMES[d + 1]);
        String bar = p.optString("bar", "");
        for (int i = 1; i < BAR_IDS.length; i++) if (BAR_IDS[i].equals(bar)) parts.add("الشريط: " + BAR_NAMES[i]);
        return parts.isEmpty() ? "الافتراضي" : String.join(" · ", parts);
    }
}
