package ly.emad.zil;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;

import java.util.Locale;

/** الدولة من رقم الهاتف، وتجهيز الرقم للواتساب. */
final class Phones {
    private static final PhoneNumberUtil U = PhoneNumberUtil.getInstance();

    private Phones() {}

    /** «TN» من +21622345678، أو فارغ. */
    static String region(String e164) {
        try {
            PhoneNumber n = U.parse(e164, null);
            String r = U.getRegionCodeForNumber(n);
            return r == null || "ZZ".equals(r) ? "" : r;
        } catch (NumberParseException | RuntimeException e) {
            return "";
        }
    }

    static String country(String region) {
        if (region == null || region.isEmpty()) return "";
        return new Locale("", region).getDisplayCountry(new Locale("ar"));
    }

    static String flag(String region) {
        if (region == null || !region.matches("[A-Z]{2}")) return "";
        return new String(Character.toChars(0x1F1E6 + region.charAt(0) - 'A'))
                + new String(Character.toChars(0x1F1E6 + region.charAt(1) - 'A'));
    }

    /**
     * أي رقم مكتوب بأي صيغة → أرقام دولية بدون + للواتساب.
     * الرقم المحلي بدون كود دولة يُعتبر ليبي، إلا لو كان شكله تونسي (8 خانات تبدأ 2–9).
     */
    static String forWhatsApp(String typed) {
        if (typed == null) return null;
        java.util.List<Extract.Hit> hits = Extract.find(typed);
        for (Extract.Hit h : hits) if (h.isPhone()) return h.international().substring(1);
        String d = Extract.normalize(typed).replaceAll("\\D", "");
        if (d.isEmpty()) return null;
        if (d.startsWith("00")) return d.substring(2);
        if (Extract.normalize(typed).trim().startsWith("+")) return d;
        if (d.matches("[2-9]\\d{7}")) return "216" + d;
        try {
            PhoneNumber n = U.parse(d, "LY");
            if (U.isPossibleNumber(n)) return n.getCountryCode() + U.getNationalSignificantNumber(n);
        } catch (NumberParseException ignored) { }
        return d.length() >= 8 ? d : null;
    }
}
