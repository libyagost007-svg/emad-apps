package ly.emad.midad.otp;

import java.util.Locale;

/** 3.1.6 (his words «نبي تعبئة اكواد تكون اتوماتك … بعد توصل رسالة يتعبي الحقل كود»): a verification code handed over by
 *  رسائلي (contract: /mnt/project-files/shared/otp-contract.md, version 1). Kept in memory only, never written anywhere, gone
 *  once used or past its expiry. The rules here are Android-free and tested on the JVM. */
public final class Otp {
    public final String code, sender, id;
    public final long at, expires;
    public final boolean money;

    public Otp(String code, String sender, long at, long expires, boolean money, String id) {
        this.code = code;
        this.sender = sender == null ? "" : sender;
        this.at = at;
        this.expires = expires;
        this.money = money;
        this.id = id == null ? "" : id;
    }

    /** At most 5 minutes after it came, and before its own expiry. A code with no digits or letters, or longer than 12, is none. */
    public boolean fresh(long now) {
        if (code == null || code.isEmpty() || code.length() > 12) return false;
        for (int i = 0; i < code.length(); i++) if (!Character.isLetterOrDigit(code.charAt(i))) return false;
        long end = Math.min(expires > 0 ? expires : at + FIVE_MIN, at + FIVE_MIN);
        return now >= at - 60_000 && now < end;
    }

    public static final long FIVE_MIN = 5 * 60_000L;

    /** 3.1.10: a copy marked «secret» (رسائلي's «نسخ الرمز» / «نسخ الكرت», or a code equal to the handed-over one) that is a
     *  code he can paste: 4 to 24 digits, with spaces or dashes between them. Then the digits alone, else null (a copied
     *  password, which has letters, is never kept or shown). */
    public static String pastableCode(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 40) return null;
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') d.append(c);
            else if (c >= '\u0660' && c <= '\u0669') d.append((char) ('0' + (c - '\u0660')));
            else if (c == ' ' || c == '-' || c == '\u00a0') continue;
            else return null;
        }
        return d.length() >= 4 && d.length() <= 24 ? d.toString() : null;
    }

    /** 3.1.17: the text before the cursor ends with the code, on its own (not the tail of a longer number), with or without
     *  spaces and dashes between its digits: the code is in the field already. */
    public static boolean endsWithCode(CharSequence before, String code) {
        if (before == null || code == null || code.isEmpty()) return false;
        int i = before.length() - 1, k = code.length() - 1;
        while (i >= 0 && before.charAt(i) == ' ') i--;
        while (k >= 0) {
            if (i < 0) return false;
            char c = plain(before.charAt(i));
            if (c == plain(code.charAt(k))) { i--; k--; }
            else if (k < code.length() - 1 && (c == ' ' || c == '-' || c == '\u00a0')) i--;
            else return false;
        }
        return i < 0 || !Character.isLetterOrDigit(before.charAt(i));
    }

    private static char plain(char c) { return c >= '\u0660' && c <= '\u0669' ? (char) ('0' + (c - '\u0660')) : c; }

    /** 3.1.17: how many of the code's characters he has typed in a row with the keys, after one more key (six one-digit boxes
     *  hold one each, so no field ever shows the whole code). Only the count is kept. */
    public static int typedNext(String code, int n, String key) {
        if (code == null || code.isEmpty() || key == null || key.length() != 1) return 0;
        char c = plain(key.charAt(0));
        if (n >= 0 && n < code.length() && c == plain(code.charAt(n))) return n + 1;
        return c == plain(code.charAt(0)) ? 1 : 0;
    }

    /** The bar's words: «الرمز 4821 · Libyana». */
    public String label() {
        String s = sender.trim();
        if (s.length() > 18) s = s.substring(0, 17) + "…";
        return (money ? "رمز الدفع " : "الرمز ") + code + (s.isEmpty() ? "" : " · " + s);
    }

    // ------------------------------------------------------------------ fields
    /** Where the code may show. NONE: never. CODE: a field plainly for a code (its hint says so): first in the bar, and the only
     *  kind the setting «تعبئة الرمز دون ضغط» fills by itself. NUMBER: a short number field: first in the bar, tap only. TEXT: any
     *  other text field: in the bar's copy place when nothing is being typed, tap only. */
    public static final int NONE = 0, CODE = 1, NUMBER = 2, TEXT = 3;

    static final String[] CODE_WORDS = {"رمز", "الرمز", "كود", "الكود", "التحقق", "التفعيل", "otp", "code", "verification",
            "verify", "one-time", "one time", "passcode", "sms", "pin"};

    /** 3.1.11: also the field's label and its own name in the app (EditorInfo.label, fieldName, such as «otp_input» or
     *  «verificationCode»): many code screens show no hint, but name the field. The name is split into words, so «shipping»
     *  never reads as «pin». */
    public static int fieldKind(int inputType, CharSequence hint, CharSequence label, String fieldName) {
        StringBuilder h = new StringBuilder();
        if (hint != null) h.append(hint).append(' ');
        if (label != null) h.append(label);
        int k = fieldKind(inputType, h.toString().trim().isEmpty() ? null : h);
        if (k == CODE || !nameSaysCode(fieldName)) return k;
        // named for a code: a code field, also a password or phone-type box (some apps use those for codes); never an address
        int cls = inputType & 0x0000000f, var = inputType & 0x00000ff0;
        boolean addr = cls == 0x1 && (var == 0x20 || var == 0xd0 || var == 0x10);
        return addr || cls == 0x4 ? k : CODE;          // 0x4: date and time
    }

    static final String[] NAME_WORDS = {"otp", "code", "verification", "verify", "passcode", "pin", "sms", "token", "mfa", "2fa", "tfa"};

    /** «otp_input», «verificationCode», «etPin», «sms-code» → true; «shipping», «spinner», «address» → false. */
    public static boolean nameSaysCode(String name) {
        if (name == null || name.isEmpty()) return false;
        String n = name.substring(name.lastIndexOf('/') + 1).replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        for (String part : n.split("[^a-z0-9]+")) {
            if (part.isEmpty()) continue;
            for (String w : NAME_WORDS) if (part.equals(w)) return true;
            if (part.startsWith("otp") || part.endsWith("otp")) return true;
        }
        return false;
    }

    /** inputType and the field's hint (EditorInfo.hintText) or label, may be null. */
    public static int fieldKind(int inputType, CharSequence hint) {
        int cls = inputType & 0x0000000f, var = inputType & 0x00000ff0;
        boolean pass = cls == 0x1 && (var == 0x80 || var == 0x90 || var == 0xe0);
        boolean addr = cls == 0x1 && (var == 0x20 || var == 0xd0 || var == 0x10);
        String h = hint == null ? "" : hint.toString().toLowerCase(Locale.ROOT);
        boolean says = false;
        for (String w : CODE_WORDS) if (h.contains(w)) { says = true; break; }
        if (pass && !says) return NONE;             // a password field gets a code only when it says it is for one
        if (addr) return NONE;
        if (says) return CODE;
        if (cls == 0x2) return NUMBER;              // TYPE_CLASS_NUMBER (split one-digit boxes are number fields too)
        if (cls == 0x1) return TEXT;
        return NONE;                                // phone, date: no
    }

    /** Typed by itself, with the setting on: only in a field plainly for a code, that is empty, and never a bank or payment code. */
    public boolean autoFill(int kind, boolean settingOn, CharSequence before, CharSequence after, long now) {
        return settingOn && kind == CODE && !money && fresh(now) && empty(before) && empty(after);
    }

    private static boolean empty(CharSequence s) { return s == null || s.toString().trim().isEmpty(); }

    // ------------------------------------------------------------------ split boxes
    /** What is left to type after one commit: the field shows before (text before the cursor) after the code went in. When the
     *  field took the whole code, nothing; when it kept only the first k chars (a one-digit box), the rest, to go into the next
     *  boxes as focus moves. */
    public static String leftAfter(String code, CharSequence before) {
        if (code == null) return "";
        String b = before == null ? "" : before.toString();
        if (b.endsWith(code)) return "";
        for (int k = code.length() - 1; k >= 1; k--) if (b.endsWith(code.substring(0, k))) return code.substring(k);
        return "";                                   // the field took none of it: nothing more is typed
    }

    @Override public String toString() { return "Otp(" + (code == null ? 0 : code.length()) + " chars)"; }   // never the code
}
