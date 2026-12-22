package ly.emad.midad.kb;

import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.tools.Tools;

/** Commands a designed key can run instead of typing (tap) or on long press: cursor moves, edit actions, keyboard switches,
 *  date / time and the toolbar tools («t:id»). Owner: kb. */
public final class Commands {
    private Commands() { }

    /** id, symbol drawn on the key (empty = name), Arabic name. */
    static final String[][] BASE = {
            {"c:left", "←", "المؤشر لليسار"}, {"c:right", "→", "المؤشر لليمين"}, {"c:up", "↑", "سطر للأعلى"}, {"c:down", "↓", "سطر للأسفل"},
            {"c:home", "⇤", "بداية السطر"}, {"c:end", "⇥", "نهاية السطر"}, {"start", "⇱", "المؤشر إلى بداية النص"},
            {"end", "⇲", "المؤشر إلى نهاية النص"}, {"c:select", "", "وضع التحديد"}, {"tab", "Tab", "مسافة جدولة (Tab)"},
            {"k:lang", "", "تبديل اللغة"}, {"k:symbols", "?123", "صفحة الرموز (?123)"}, {"k:numpad", "123", "لوحة الأرقام"},
            {"k:syms", "#+=", "الرموز"}, {"k:text_menu", "", "قائمة التحديد والنسخ"}, {"k:picker", "", "قائمة لوحات المفاتيح"},
            {"d:date", "", "التاريخ"}, {"d:hijri", "", "التاريخ الهجري"}, {"d:time", "", "الوقت"}};
    static final String[][] EDIT = {
            {"copy", "نسخ"}, {"cut", "قص"}, {"paste", "لصق"}, {"select_all", "تحديد الكل"}, {"select_word", "تحديد الكلمة"},
            {"copy_word", "نسخ الكلمة"}, {"cut_word", "قص الكلمة"}, {"copy_all", "نسخ الكل"}, {"cut_all", "قص الكل"},
            {"delete_all", "حذف الكل"}, {"undo", "تراجع"}, {"redo", "إعادة"}};

    /** Commands offered first for a key's long press («الضغط المطوّل» in the key editor). */
    public static final String[] LONG_PRESS = {"copy", "paste", "cut", "select_all", "select_word", "k:text_menu", "k:numpad", "k:syms"};

    /** Page a keyboard-page command opens (k:numpad, k:syms, k:symbols), or -1. */
    public static int pageOf(String id) {
        if ("k:numpad".equals(id)) return Key.P_NUMPAD;
        if ("k:syms".equals(id)) return Key.P_SYMS;
        if ("k:symbols".equals(id)) return Key.P_SYM1;
        return -1;
    }

    /** Every command id in catalogue order (cursor and keyboard commands, edit actions, then tools). */
    public static List<String> ids() {
        List<String> l = new ArrayList<>();
        for (String[] b : BASE) l.add(b[0]);
        for (String[] e : EDIT) l.add(e[0]);
        for (String t : Tools.IDS) l.add("t:" + t);
        return l;
    }

    /** Arabic name of a command. */
    public static String name(String id) {
        if (id == null) return "";
        for (String[] b : BASE) if (b[0].equals(id)) return b[2];
        for (String[] e : EDIT) if (e[0].equals(id)) return e[1];
        if (id.startsWith("t:")) return Tools.label(id.substring(2));
        return id;
    }

    /** What the key shows: the command's symbol, or its name. */
    public static String label(String id) {
        if (id == null) return "";
        for (String[] b : BASE) if (b[0].equals(id)) return b[1].isEmpty() ? b[2] : b[1];
        return name(id);
    }

    /** Runs the commands that need only the host; returns false for keyboard ones (k:*, d:*, c:select) left to the caller. */
    public static boolean run(Host h, String id) {
        if (h == null || id == null) return false;
        switch (id) {
            case "c:left": h.sendKey(KeyEvent.KEYCODE_DPAD_LEFT); return true;
            case "c:right": h.sendKey(KeyEvent.KEYCODE_DPAD_RIGHT); return true;
            case "c:up": h.sendKey(KeyEvent.KEYCODE_DPAD_UP); return true;
            case "c:down": h.sendKey(KeyEvent.KEYCODE_DPAD_DOWN); return true;
            case "c:home": h.sendKey(KeyEvent.KEYCODE_MOVE_HOME); return true;
            case "c:end": h.sendKey(KeyEvent.KEYCODE_MOVE_END); return true;
            case "tab": h.commit("\t"); return true;
            default:
        }
        if (id.startsWith("t:")) { Tools.open(id.substring(2), h); return true; }
        for (String[] e : EDIT) if (e[0].equals(id)) return Actions.run(h.ctx(), h.ic(), id);
        if ("start".equals(id) || "end".equals(id)) return Actions.run(h.ctx(), h.ic(), id);
        return false;
    }
}
