package ly.emad.midad.smart;

import android.app.assist.AssistStructure;
import android.text.InputType;
import android.view.View;
import android.view.autofill.AutofillId;

import java.util.Locale;

/** Finds username / password / card fields in a screen structure (hints, input types, ids and Arabic or English labels). */
public final class AutofillFields {
    public AutofillId user, pass, cardNumber, cardExpiry, cardName;
    public String userValue, passValue, webDomain, pkg;

    public static AutofillFields parse(AssistStructure s) {
        AutofillFields f = new AutofillFields();
        if (s.getActivityComponent() != null) f.pkg = s.getActivityComponent().getPackageName();
        AutofillId[] lastText = new AutofillId[1];
        String[] lastTextVal = new String[1];
        for (int i = 0; i < s.getWindowNodeCount(); i++) f.walk(s.getWindowNodeAt(i).getRootViewNode(), lastText, lastTextVal);
        // A password with no named user field: take the text field right before it.
        return f;
    }

    public boolean empty() { return user == null && pass == null && cardNumber == null; }

    static final String[] USER_WORDS = {"user", "login", "email", "e-mail", "mail", "phone", "mobile", "account", "username", "identifier",
            "مستخدم", "بريد", "إيميل", "ايميل", "جوال", "هاتف", "حساب", "هوية", "رقم الدخول"};
    static final String[] PASS_WORDS = {"password", "passwd", "pass", "pwd", "pin", "كلمة المرور", "كلمة السر", "الرقم السري", "رمز المرور"};
    static final String[] OTP_WORDS = {"otp", "code", "verification", "رمز التحقق", "كود"};
    static final String[] CARD_WORDS = {"card number", "cardnumber", "card_number", "cc-number", "ccnumber", "رقم البطاقة"};
    static final String[] EXP_WORDS = {"expiry", "expiration", "exp-date", "cc-exp", "mm/yy", "تاريخ الانتهاء", "انتهاء"};
    static final String[] NAME_WORDS = {"cardholder", "name on card", "cc-name", "الاسم على البطاقة", "حامل البطاقة"};

    static boolean has(String s, String[] words) {
        if (s == null || s.isEmpty()) return false;
        String l = s.toLowerCase(Locale.ROOT);
        for (String w : words) if (l.contains(w)) return true;
        return false;
    }

    void walk(AssistStructure.ViewNode n, AutofillId[] lastText, String[] lastTextVal) {
        if (n == null) return;
        if (webDomain == null && n.getWebDomain() != null && !n.getWebDomain().isEmpty()) webDomain = n.getWebDomain();
        AutofillId id = n.getAutofillId();
        if (id != null && n.getAutofillType() == View.AUTOFILL_TYPE_TEXT && n.getVisibility() == View.VISIBLE) {
            String value = n.getAutofillValue() != null && n.getAutofillValue().isText() ? n.getAutofillValue().getTextValue().toString() : null;
            String[] hints = n.getAutofillHints();
            int kind = 0; // 1 user, 2 pass, 3 card, 4 exp, 5 name
            if (hints != null) for (String h : hints) {
                String l = h.toLowerCase(Locale.ROOT);
                if (l.equals(View.AUTOFILL_HINT_PASSWORD.toLowerCase(Locale.ROOT)) || l.contains("password")) kind = 2;
                else if (l.contains("username") || l.equals(View.AUTOFILL_HINT_EMAIL_ADDRESS.toLowerCase(Locale.ROOT)) || l.contains("email") || l.contains("phone")) kind = 1;
                else if (l.contains("creditcardnumber") || l.contains("cc-number")) kind = 3;
                else if (l.contains("creditcardexpiration") || l.contains("cc-exp")) kind = 4;
                else if (l.contains("cc-name")) kind = 5;
                if (kind != 0) break;
            }
            int t = n.getInputType(), cls = t & InputType.TYPE_MASK_CLASS, var = t & InputType.TYPE_MASK_VARIATION;
            if (kind == 0 && cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) kind = 2;
            if (kind == 0 && cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD) kind = 2;
            String label = join(n.getIdEntry(), n.getHint(), n.getContentDescription(), n.getText());
            if (n.getHtmlInfo() != null && n.getHtmlInfo().getAttributes() != null)
                for (android.util.Pair<String, String> a : n.getHtmlInfo().getAttributes()) {
                    if (a.first == null) continue;
                    String an = a.first.toLowerCase(Locale.ROOT);
                    if (an.equals("type") && "password".equalsIgnoreCase(a.second)) kind = kind == 0 ? 2 : kind;
                    if (an.equals("type") && "email".equalsIgnoreCase(a.second) && kind == 0) kind = 1;
                    if (an.equals("name") || an.equals("id") || an.equals("autocomplete") || an.equals("placeholder") || an.equals("aria-label")) label += " " + a.second;
                }
            if (kind == 0 && has(label, OTP_WORDS)) kind = -1;
            if (kind == 0) {
                if (has(label, CARD_WORDS)) kind = 3;
                else if (has(label, EXP_WORDS)) kind = 4;
                else if (has(label, NAME_WORDS)) kind = 5;
                else if (has(label, PASS_WORDS)) kind = 2;
                else if (has(label, USER_WORDS) || cls == InputType.TYPE_CLASS_TEXT && var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) kind = 1;
            }
            switch (kind) {
                case 1: if (user == null) { user = id; userValue = value; } break;
                case 2:
                    if (pass == null) {
                        pass = id; passValue = value;
                        if (user == null && lastText[0] != null) { user = lastText[0]; userValue = lastTextVal[0]; }
                    }
                    break;
                case 3: if (cardNumber == null) cardNumber = id; break;
                case 4: if (cardExpiry == null) cardExpiry = id; break;
                case 5: if (cardName == null) cardName = id; break;
                default:
                    if (kind == 0 && cls == InputType.TYPE_CLASS_TEXT) { lastText[0] = id; lastTextVal[0] = value; }
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChildAt(i), lastText, lastTextVal);
    }

    static String join(CharSequence... parts) {
        StringBuilder b = new StringBuilder();
        for (CharSequence p : parts) if (p != null) b.append(' ').append(p);
        return b.toString();
    }

    public AutofillId[] ids() {
        java.util.List<AutofillId> l = new java.util.ArrayList<>();
        for (AutofillId a : new AutofillId[]{user, pass, cardNumber, cardExpiry, cardName}) if (a != null) l.add(a);
        return l.toArray(new AutofillId[0]);
    }
}
