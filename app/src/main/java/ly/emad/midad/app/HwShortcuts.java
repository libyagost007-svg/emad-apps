package ly.emad.midad.app;

import android.content.Context;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** «اختصارات الكيبورد الخارجي»: action → key + modifiers, kept in pref hard_kb_shortcuts as "ACTION:keyCode:modifiers,…"
 *  (modifiers are KeyEvent meta bits: Shift 1, Alt 2, Ctrl 4096, Meta 65536). Default: الكتابة بالصوت = Alt + D.
 *  The keyboard asks match() on every hardware key press. Owner: app. */
public final class HwShortcuts {
    private HwShortcuts() { }

    /** {action, title, icon}. */
    static final String[][] ACTIONS = {{"VOICE", "الكتابة بالصوت", "mic"}, {"CLIPBOARD", "الحافظة", "clipboard"}, {"EMOJI", "الإيموجي", "emoji"},
            {"TRANSLATE", "الترجمة", "translate"}, {"MEDIA", "الملصقات وGIF", "sticker"}, {"CALCULATOR", "الحاسبة", "calculator"},
            {"TEXT_EDIT", "تحرير النص", "edit"}, {"DATE_TIME", "التاريخ والوقت", "calendar"}, {"INCOGNITO", "وضع التخفي", "eye_off"},
            {"SWITCH_LANGUAGE", "تبديل اللغة", "globe"}, {"COPY", "نسخ", "copy"}, {"CUT", "قص", "copy"}, {"PASTE", "لصق", "paste"},
            {"SELECT_ALL", "تحديد الكل", "text"}, {"SELECT_WORD", "تحديد الكلمة", "text"}, {"COPY_WORD", "نسخ الكلمة", "copy"},
            {"CUT_WORD", "قص الكلمة", "copy"}, {"UNDO", "تراجع", "undo"}, {"REDO", "إعادة", "redo"}};

    static final int SHIFT = KeyEvent.META_SHIFT_ON, ALT = KeyEvent.META_ALT_ON, CTRL = KeyEvent.META_CTRL_ON, META = KeyEvent.META_META_ON;
    /** Allowed modifier sets, in the order of the list (each without and with Shift). */
    static final int[] MODS;
    /** Allowed keys: A–Z, 0–9, F1–F12, Space, Enter, Tab. */
    static final int[] KEYS;
    static {
        int[] base = {ALT, CTRL, META, CTRL | ALT, META | CTRL, META | ALT, META | CTRL | ALT};
        MODS = new int[base.length * 2];
        for (int i = 0; i < base.length; i++) { MODS[i * 2] = base[i]; MODS[i * 2 + 1] = base[i] | SHIFT; }
        List<Integer> k = new ArrayList<>();
        for (int c = KeyEvent.KEYCODE_A; c <= KeyEvent.KEYCODE_Z; c++) k.add(c);
        for (int c = KeyEvent.KEYCODE_0; c <= KeyEvent.KEYCODE_9; c++) k.add(c);
        for (int c = KeyEvent.KEYCODE_F1; c <= KeyEvent.KEYCODE_F12; c++) k.add(c);
        k.add(KeyEvent.KEYCODE_SPACE);
        k.add(KeyEvent.KEYCODE_ENTER);
        k.add(KeyEvent.KEYCODE_TAB);
        KEYS = new int[k.size()];
        for (int i = 0; i < KEYS.length; i++) KEYS[i] = k.get(i);
    }

    static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    static boolean known(String action) {
        for (String[] a : ACTIONS) if (a[0].equals(action)) return true;
        return false;
    }

    static String keyName(int code) { return KeyEvent.keyCodeToString(code).replace("KEYCODE_", ""); }

    static String modName(int m) {
        List<String> l = new ArrayList<>();
        if ((m & CTRL) != 0) l.add("Ctrl");
        if ((m & ALT) != 0) l.add("Alt");
        if ((m & SHIFT) != 0) l.add("Shift");
        if ((m & META) != 0) l.add("Meta");
        return String.join(" + ", l);
    }

    /** "Alt + D", or «بدون اختصار». */
    static String combo(int[] v) {
        if (v == null) return "بدون اختصار";
        return modName(v[1]) + " + " + keyName(v[0]);
    }

    static String title(String action) {
        for (String[] a : ACTIONS) if (a[0].equals(action)) return a[1];
        return action;
    }

    /** Saved shortcuts (action → {keyCode, modifiers}); invalid or duplicate entries are dropped like the original. */
    static Map<String, int[]> load(Context c) {
        Map<String, int[]> m = new LinkedHashMap<>();
        String s = Prefs.s(c, "hard_kb_shortcuts", null);
        if (s == null) { m.put("VOICE", new int[]{KeyEvent.KEYCODE_D, ALT}); return m; }
        for (String e : s.split(",")) {
            String[] x = e.split(":");
            if (x.length != 3 || !known(x[0]) || m.containsKey(x[0])) continue;
            try {
                int code = Integer.parseInt(x[1].trim()), mods = Integer.parseInt(x[2].trim());
                if (indexOf(KEYS, code) < 0 || indexOf(MODS, mods) < 0) continue;
                boolean dup = false;
                for (int[] v : m.values()) if (v[0] == code && v[1] == mods) dup = true;
                if (!dup) m.put(x[0], new int[]{code, mods});
            } catch (Exception ignored) { }
        }
        return m;
    }

    static void save(Context c, Map<String, int[]> m) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, int[]> e : m.entrySet()) l.add(e.getKey() + ":" + e.getValue()[0] + ":" + e.getValue()[1]);
        Prefs.put(c, "hard_kb_shortcuts", String.join(",", l));
    }

    static int mods(KeyEvent e) { return e.getMetaState() & (SHIFT | ALT | CTRL | META); }

    /** Keyboard hook: the action bound to this hardware key press (lower-case id for the keyboard), or null. */
    public static String match(Context c, int code, KeyEvent e) {
        if (e == null || e.getRepeatCount() > 0) return null;
        int m = mods(e);
        if (m == 0 || indexOf(KEYS, code) < 0) return null;
        try {
            if (!Prefs.b(c, "hard_kb_shortcuts_enabled", true)) return null;
            for (Map.Entry<String, int[]> en : load(c).entrySet()) {
                if (en.getValue()[0] == code && en.getValue()[1] == m) return en.getKey().toLowerCase(java.util.Locale.ROOT);
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
