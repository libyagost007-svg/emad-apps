package ly.emad.midad.text;

import java.util.Locale;

/** 3.1.15: fields from which مِداد learns nothing and in which it offers none of his words, by what the field says about itself
 *  (type, hint, label, its name in the app). Pure Java, unit-tested. Password fields are known by their type as before; this adds
 *  plain text and number fields that ask for a password, a code, a card or an account number. */
public final class FieldRules {
    private FieldRules() { }

    private static final String[] AR = {"كلمة المرور", "كلمة مرور", "كلمة السر", "كلمة سر", "الرقم السري", "رقم سري", "الرمز السري", "رمز التحقق", "رمز التفعيل",
            "رمز الأمان", "رمز الامان", "كود التحقق", "كود التفعيل", "رقم البطاقة", "رقم بطاقة", "رقم الكرت", "رقم الحساب", "رقم حساب",
            "الآيبان", "الايبان", "آيبان", "ايبان", "الرقم الوطني", "رقم الجواز", "جواز السفر"};
    private static final String[] EN = {"password", "passcode", "passwd", "pwd", "pin", "otp", "cvv", "cvc", "cvv2", "cvc2", "iban", "mfa", "2fa", "ssn", "secret", "cardnumber",
            "creditcard", "accountnumber", "securitycode", "seed", "mnemonic"};
    private static final String[] EN_PAIRS = {"card number", "credit card", "debit card", "account number", "security code", "verification code", "one time",
            "recovery phrase", "national id", "passport number", "auth code", "sms code"};

    public static boolean isPrivate(int inputType, CharSequence hint, CharSequence label, String fieldName) {
        int cls = inputType & 0xf, var = inputType & 0xff0;
        if (cls == 0x1 && (var == 0x80 || var == 0x90 || var == 0xe0) || cls == 0x2 && var == 0x10) return true;
        return says(hint) || says(label) || says(fieldName == null ? null : fieldName.substring(fieldName.lastIndexOf('/') + 1));
    }

    static boolean says(CharSequence s) {
        if (s == null || s.length() == 0 || s.length() > 120) return false;
        String t = s.toString();
        for (String w : AR) if (t.contains(w)) return true;
        String l = t.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        if (l.isEmpty()) return false;
        String p = " " + l + " ";
        for (String w : EN) if (p.contains(" " + w + " ")) return true;
        for (String w : EN_PAIRS) if (p.contains(" " + w + " ")) return true;
        return false;
    }

    /** Fields whose text is running talk: only they teach sentences. Not addresses and links, not where the app asked for no
     *  suggestions, not numbers, not private ones. inputType 0 with no field (the test keyboard in the settings) counts. */
    public static boolean teaches(boolean hasField, int inputType, CharSequence hint, CharSequence label, String fieldName) {
        if (!hasField) return true;
        int cls = inputType & 0xf, var = inputType & 0xff0;
        if (cls != 0x1 || (inputType & 0x80000) != 0) return false;
        if (var == 0x20 || var == 0xd0 || var == 0x10) return false;
        return !isPrivate(inputType, hint, label, fieldName);
    }
}
