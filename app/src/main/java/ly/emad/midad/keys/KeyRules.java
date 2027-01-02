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

    /** The field says it asks for a password (its hint, label or name), whatever its type. */
    public static boolean asksPass(CharSequence hint, CharSequence label, String name) {
        return has(hint, PASS_AR, PASS_EN) || has(label, PASS_AR, PASS_EN)
                || has(name == null ? null : name.substring(name.lastIndexOf('/') + 1), PASS_AR, PASS_EN);
    }

    // ------------------------------------------------------------------ 3.1.22 «رمز العمليات»: the code the app itself asks for
    private static final String[] TX_AR = {"رمز العمليات", "رمز المعاملات", "رمز العمليات المالية", "الرمز المالي", "رمز التحويل"};
    private static final String[] TX_EN = {"transaction pin", "transaction code", "txn pin", "tpin", "mpin"};
    /** A code sent to him, not one he keeps. */
    private static final String[] SMS_AR = {"التحقق", "تحقق", "التفعيل", "تفعيل", "المرسل", "رسالة", "مؤقت"};
    private static final String[] SMS_EN = {"otp", "sms", "verification", "verify", "one time", "2fa", "mfa", "token"};
    private static final String[] PLAIN_AR = {"مبلغ", "القيمة", "قيمة", "الكمية", "العدد", "العمر", "الرقم الوطني", "البطاقة", "الحساب", "بطاقة", "حساب"};
    private static final String[] PLAIN_EN = {"amount", "price", "quantity", "qty", "age", "total", "sum", "year", "card", "iban", "account", "cvv"};

    public static final int NOT = 0, MAY = 1, LAST = 2;

    /** Can this field be the one that asks for his transaction code? MAY: a whole-number field that says nothing against it.
     *  LAST: a password or phone field (his sign-in password or his number comes before the code there). */
    public static int codeField(int type, CharSequence hint, CharSequence label, String name) {
        int cls = type & 0xf, var = type & 0xff0;
        String n = name == null ? null : name.substring(name.lastIndexOf('/') + 1);
        boolean tx = has(hint, TX_AR, TX_EN) || has(label, TX_AR, TX_EN) || has(n, TX_AR, TX_EN);
        boolean no = has(hint, SMS_AR, SMS_EN) || has(label, SMS_AR, SMS_EN) || has(n, SMS_AR, SMS_EN)
                || has(hint, PLAIN_AR, PLAIN_EN) || has(label, PLAIN_AR, PLAIN_EN) || has(n, PLAIN_AR, PLAIN_EN)
                || has(hint, PHONE_AR, PHONE_EN) || has(label, PHONE_AR, PHONE_EN) || has(n, PHONE_AR, PHONE_EN);
        if (no && !tx) return NOT;
        if (cls == 0x2) return (type & 0x3000) != 0 ? NOT : var == 0x10 && !tx ? LAST : MAY;
        if (cls == 0x3) return tx ? MAY : LAST;
        if (cls == 0x1 && (var == 0x80 || var == 0xe0)) return tx ? MAY : LAST;
        return NOT;
    }

    /** What a field looks like to the keyboard, the same each time the app opens it: its type, its button and its own words.
     *  Six boxes named otp1 … otp6 look the same. Some apps give every number field the same look: that is what CodeMark is for. */
    public static String look(int type, int ime, CharSequence hint, CharSequence label, String name) {
        String n = name == null ? "" : name.substring(name.lastIndexOf('/') + 1).replaceAll("[0-9]+$", "");
        return (type & 0xfff) + "|" + (ime & 0xff) + "|" + cut(hint) + "|" + cut(label) + "|" + cut(n);
    }

    private static String cut(CharSequence s) { String t = s == null ? "" : s.toString().trim().replace('|', ' '); return t.length() > 60 ? t.substring(0, 60) : t; }

    public static final int CODE_MIN = 4, CODE_MAX = 8;
    /** A transaction code: 4 to 8 digits. */
    public static boolean validCode(String s) {
        if (s == null || s.length() < CODE_MIN || s.length() > CODE_MAX) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

    /** Digits a code field holds, shown or as dots. */
    static int digits(String f) {
        int n = 0;
        for (int i = 0; i < f.length(); i++) { char c = f.charAt(i); if (Character.isDigit(c) || "•●∙*".indexOf(c) >= 0) n++; }
        return n;
    }

    /** What the field shows is this part of the code, or dots as many. */
    static boolean agrees(String f, String part) {
        String d = number(f);
        return d.isEmpty() ? digits(f) == part.length() : d.equals(part);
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

    /** 3.1.19: how a value goes in with each of the twelve effects («تأثيرات الكتابة»): its steps, the time between them and
     *  how long the first one waits (the flight). */
    public static final class Plan {
        public final List<String> steps;
        public final int ms, lead;
        Plan(List<String> steps, int ms, int lead) { this.steps = steps; this.ms = ms; this.lead = lead; }
    }

    public static final int EFFECTS = 12, GROUP_MS = 230, FLIGHT_MS = 380, MAX_MS = 1000;
    /** Time for one character, by the effect's number (5 goes in three groups, 6 all at once). */
    private static final int[] CHAR_MS = {0, 66, 64, 64, 62, 0, 0, 72, 64, 80, 74, 68, 62};

    /** The effect's number from the setting; anything else is the first one. */
    public static int effect(String s) {
        try { int n = Integer.parseInt(s.trim()); return n >= 1 && n <= EFFECTS ? n : 1; } catch (Throwable t) { return 1; }
    }

    public static Plan plan(int fx, String v, boolean secret) {
        List<String> one = steps(v, secret);
        if (fx == 6) return new Plan(java.util.Collections.singletonList(v), 0, 0);
        if (fx == 5) {
            // three groups; a password's groups are never one character long
            int groups = Math.min(3, one.size());
            List<String> g = new ArrayList<>();
            for (int i = 0, from = 0; i < groups; i++) {
                int to = one.size() * (i + 1) / groups;
                g.add(String.join("", one.subList(from, to)));
                from = to;
            }
            return new Plan(g, GROUP_MS, 0);
        }
        int ms = one.size() < 2 ? 0 : Math.min(CHAR_MS[fx] * (secret ? 2 : 1), MAX_MS / one.size());
        return new Plan(one, ms, fx == 2 ? FLIGHT_MS : 0);
    }

    /** Animations taken off on the phone: all at once. */
    public static Plan atOnce(String v) { return new Plan(java.util.Collections.singletonList(v), 0, 0); }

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
