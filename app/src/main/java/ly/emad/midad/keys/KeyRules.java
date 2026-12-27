package ly.emad.midad.keys;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.text.FieldRules;

/** 3.1.18 «المحفوظات», his words «نحط ع حقل رقم هاتف الكيبورد يظهرلي الارقام … نضغط ع رقم ينكتب … محددة علي تطبيق انا نحدده
 *  وباسورد كذلك»: which field takes a saved number, which takes a saved password, and how a value is cut into steps while it is
 *  typed with the effect. Pure Java, unit-tested. */
public final class KeyRules {
    private KeyRules() { }

    public static final int NONE = 0, PHONE = 1, PASS = 2;
    /** A text field that says nothing about itself: numbers are offered while it is empty. */
    public static final int MAYBE = 3;

    private static final String[] PHONE_AR = {"هاتف", "الهاتف", "موبايل", "جوال", "محمول", "نقال", "اسم المستخدم", "المستخدم"};
    private static final String[] PHONE_EN = {"phone", "mobile", "msisdn", "tel", "cell", "username", "user", "login"};
    private static final String[] PASS_AR = {"كلمة المرور", "كلمة مرور", "كلمة السر", "كلمة سر", "الرقم السري", "الرمز السري", "رقم سري", "رمز الدخول"};
    private static final String[] PASS_EN = {"password", "passcode", "passwd", "pwd", "pin"};
    private static final String[] OTHER_AR = {"مبلغ", "المبلغ", "القيمة", "قيمة", "الكمية", "العدد", "العمر", "رمز التحقق", "رمز التفعيل", "كود", "الرقم الوطني"};
    private static final String[] OTHER_EN = {"amount", "price", "quantity", "qty", "otp", "code", "age", "total", "sum", "year"};

    /** inputType bits are Android's own; code = the field says it is for a verification code. */
    public static int kind(int type, CharSequence hint, CharSequence label, String name, boolean code) {
        if (code) return NONE;
        int cls = type & 0xf, var = type & 0xff0;
        String n = name == null ? null : name.substring(name.lastIndexOf('/') + 1);
        boolean other = has(hint, OTHER_AR, OTHER_EN) || has(label, OTHER_AR, OTHER_EN) || has(n, OTHER_AR, OTHER_EN);
        boolean pass = has(hint, PASS_AR, PASS_EN) || has(label, PASS_AR, PASS_EN) || has(n, PASS_AR, PASS_EN);
        boolean phone = has(hint, PHONE_AR, PHONE_EN) || has(label, PHONE_AR, PHONE_EN) || has(n, PHONE_AR, PHONE_EN);
        if (cls == 0x1) {
            if (var == 0x80 || var == 0xe0) return other ? NONE : PASS;
            // a password shown with the eye, or an app that uses this type for a plain name
            if (var == 0x90) return pass ? PASS : phone ? PHONE : other ? NONE : PASS;
            if (pass) return NONE;            // a plain field that asks for a password would show it: never
            if (other || var == 0x20 || var == 0xd0 || var == 0x10) return NONE;
            if (phone) return PHONE;
            if (FieldRules.isPrivate(type, hint, label, n) || (type & 0x20000) != 0) return NONE;
            return empty(hint) && empty(label) ? MAYBE : NONE;
        }
        if (cls == 0x2) {
            if (var == 0x10) return other ? NONE : PASS;
            if (other || pass || (type & 0x3000) != 0) return NONE;   // a decimal or signed number is an amount
            if (!phone && FieldRules.isPrivate(type, hint, label, n)) return NONE;
            return PHONE;
        }
        if (cls == 0x3) return other || pass ? NONE : PHONE;
        return NONE;
    }

    private static boolean empty(CharSequence s) { return s == null || s.toString().trim().isEmpty(); }

    private static boolean has(CharSequence s, String[] ar, String[] en) {
        if (s == null || s.length() == 0 || s.length() > 120) return false;
        String t = s.toString();
        for (String w : ar) if (t.contains(w)) return true;
        String l = " " + t.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        for (String w : en) if (l.contains(" " + w + " ") || w.length() > 4 && l.contains(w)) return true;
        return false;
    }

    /** Digits (and a leading +) as he types them, with Arabic and Persian digits turned to 0-9. */
    public static String number(CharSequence s) {
        StringBuilder b = new StringBuilder();
        if (s != null) for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else if (c >= '۰' && c <= '۹') b.append((char) ('0' + c - '۰'));
            else if (c >= '0' && c <= '9') b.append(c);
            else if (c == '+' && b.length() == 0) b.append(c);
        }
        return b.toString();
    }

    public static boolean validNumber(String n) {
        int d = n.startsWith("+") ? n.length() - 1 : n.length();
        return d >= 6 && d <= 15;
    }

    /** The same line in any form (09…, 9…, +2189…, 002189…). */
    public static String same(String n) {
        String d = number(n);
        if (d.startsWith("+")) d = d.substring(1); else if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("218") && d.length() == 12) d = d.substring(3);
        if (d.startsWith("0") && d.length() == 10) d = d.substring(1);
        return d;
    }

    /** What goes into the field at each step. A number goes digit by digit. A password goes two characters at a time: a field
     *  shows a single new character for a moment before its dot, and never does so for two at once. */
    public static List<String> steps(String v, boolean secret) {
        List<String> o = new ArrayList<>();
        if (!secret) { for (int i = 0; i < v.length(); i++) o.add(v.substring(i, i + 1)); return o; }
        int[] cp = v.codePoints().toArray();
        if (cp.length < 4) { o.add(v); return o; }
        for (int i = 0; i < cp.length; ) {
            int n = cp.length - i == 3 ? 3 : 2;
            o.add(new String(cp, i, n));
            i += n;
        }
        return o;
    }

    static final int STEP_MS = 42, STEP_SECRET_MS = 75, MAX_MS = 900;

    public static int stepMs(int steps, boolean secret) {
        int ms = secret ? STEP_SECRET_MS : STEP_MS;
        return steps <= 1 ? 0 : Math.max(12, Math.min(ms, MAX_MS / steps));
    }

    public static final int OK = 0, AGAIN = 1, SHORT = 2, UNKNOWN = 3;

    /** The field after typing: OK, AGAIN (type it once more, all at once), SHORT (the field holds 9 digits and cut the last
     *  one: the number goes without its first 0) or UNKNOWN (the field tells nothing). */
    public static int check(String value, String inField, boolean secret) {
        String f = inField == null ? "" : inField;
        if (f.isEmpty()) return UNKNOWN;
        if (secret) return f.equals(value) || f.length() == value.length() && dots(f) ? OK : AGAIN;
        String d = number(f), v = number(value);
        if (d.equals(v) || same(d).equals(same(v))) return OK;
        if (v.length() == 10 && v.startsWith("0") && d.equals(v.substring(0, 9))) return SHORT;
        return AGAIN;
    }

    /** What is in the field is what was typed so far (the field was started again while typing: is it still the same one?). */
    public static boolean goesOn(String typed, String inField, boolean secret) {
        String f = inField == null ? "" : inField;
        if (secret) return f.equals(typed) || f.length() == typed.length() && !f.isEmpty() && dots(f);
        String d = number(f), v = number(typed);
        return !v.isEmpty() && (d.equals(v) || d.endsWith(v));
    }

    private static boolean dots(String s) {
        for (int i = 0; i < s.length(); i++) if ("•●∙*".indexOf(s.charAt(i)) < 0) return false;
        return true;
    }
}
