package ly.emad.directchat;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** يفهم الرقم بأي صيغة ويعيد الدول المحتملة، الأرجح أولًا. */
final class PhoneResolver {

    static final class Match {
        final String region;   // LY
        final String e164;     // +218912345678
        final String display;  // +218 91-2345678

        Match(String region, String e164, String display) {
            this.region = region;
            this.e164 = e164;
            this.display = display;
        }

        String digits() {
            return e164.substring(1);
        }
    }

    /** ترتيب الترجيح للأرقام المكتوبة دون كود دولة. غيّر الترتيب هنا إن أردت. */
    private static final List<String> PRIORITY = Arrays.asList(
            "LY", "TN", "EG", "DZ", "MA", "SD", "TR", "SA", "AE", "QA", "KW", "JO",
            "LB", "IQ", "PS", "IT", "MT", "FR", "DE", "GB");

    private static final int MAX_MATCHES = 6;
    private static final Pattern PHONE =
            Pattern.compile("(?:\\+[ ]?)?\\(?\\d[\\d \\-().]{4,24}\\d");

    private static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();

    private PhoneResolver() {}

    /** يحوّل الأرقام العربية والفارسية إلى 0-9 ويزيل علامات الاتجاه الخفية. */
    static String normalize(CharSequence in) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (Character.isDigit(c)) {
                out.append((char) ('0' + Character.digit(c, 10)));
            } else if (c == '＋') {
                out.append('+');
            } else if (c == ' ' || c == ' ' || c == '\t') {
                out.append(' ');
            } else if (c >= '‐' && c <= '―') {
                out.append('-');
            } else if (Character.getType(c) != Character.FORMAT) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** أول رقم هاتف داخل نص منسوخ، أو null. */
    static String extract(CharSequence text) {
        if (text == null) return null;
        Matcher m = PHONE.matcher(normalize(text));
        while (m.find()) {
            String hit = m.group().trim();
            int n = hit.replaceAll("\\D", "").length();
            if (n >= 7 && n <= 17) return hit;
        }
        return null;
    }

    /** رقم لُصق مرتين في الحقل نفسه: يبقى الأخير. يعيد null إن كان النص سليمًا. */
    static String lastPasted(CharSequence input) {
        String s = normalize(input).trim();
        int plus = s.lastIndexOf('+');
        if (plus > 0 && s.substring(0, plus).replaceAll("\\D", "").length() >= 6
                && s.substring(plus).replaceAll("\\D", "").length() >= 7) {
            return s.substring(plus);
        }
        int half = s.length() / 2;
        if (plus <= 0 && s.length() % 2 == 0 && half >= 8
                && s.substring(0, half).equals(s.substring(half))) {
            return s.substring(half);
        }
        return null;
    }

    static List<Match> resolve(CharSequence input) {
        Map<String, Match> found = new LinkedHashMap<>();
        String s = normalize(input).trim();
        String digits = s.replaceAll("\\D", "");
        if (digits.length() < 6) return new ArrayList<>();

        // مكتوب بكود الدولة صراحةً: + أو 00
        boolean plus = s.startsWith("+") || s.startsWith("(+");
        if (plus || digits.startsWith("00")) {
            add(found, parse("+" + (plus ? digits : digits.substring(2)), null), false);
            return new ArrayList<>(found.values());
        }

        PhoneNumber intl = digits.startsWith("0") ? null : parse("+" + digits, null);
        // كود دولة دون علامة زائد، مثل 218912345678
        if (digits.length() >= 10) add(found, intl, false);
        for (String r : PRIORITY) add(found, parse(digits, r), true);
        add(found, intl, false);

        if (found.isEmpty()) {
            for (String r : UTIL.getSupportedRegions()) {
                if (found.size() >= MAX_MATCHES) break;
                add(found, parse(digits, r), true);
            }
        }
        List<Match> all = new ArrayList<>(found.values());
        return all.size() > MAX_MATCHES ? new ArrayList<>(all.subList(0, MAX_MATCHES)) : all;
    }

    /** كُتب بكود الدولة صراحةً، فلا تغيّره الدولة المختارة من القائمة. */
    static boolean hasCode(CharSequence input) {
        String s = normalize(input).trim();
        return s.startsWith("+") || s.startsWith("(+") || s.startsWith("00");
    }

    /** عندما يختار المستخدم الدولة بنفسه. */
    static Match forRegion(CharSequence input, String region) {
        PhoneNumber n = parse(normalize(input).replaceAll("\\D", ""), region);
        return n == null || !UTIL.isPossibleNumber(n) ? null : toMatch(n, region);
    }

    static List<String> regions() {
        return new ArrayList<>(UTIL.getSupportedRegions());
    }

    static int callingCode(String region) {
        return UTIL.getCountryCodeForRegion(region);
    }

    static String countryName(String region) {
        return new Locale("", region).getDisplayCountry(new Locale("ar"));
    }

    static String flag(String region) {
        if (region == null || !region.matches("[A-Z]{2}")) return "";
        return new String(Character.toChars(0x1F1E6 + region.charAt(0) - 'A'))
                + new String(Character.toChars(0x1F1E6 + region.charAt(1) - 'A'));
    }

    private static PhoneNumber parse(String number, String region) {
        try {
            return UTIL.parse(number, region);
        } catch (NumberParseException e) {
            return null;
        }
    }

    private static void add(Map<String, Match> found, PhoneNumber n, boolean mobileOnly) {
        if (n == null || !UTIL.isValidNumber(n)) return;
        if (mobileOnly) {
            PhoneNumberType t = UTIL.getNumberType(n);
            if (t != PhoneNumberType.MOBILE && t != PhoneNumberType.FIXED_LINE_OR_MOBILE) return;
        }
        Match m = toMatch(n, UTIL.getRegionCodeForNumber(n));
        if (!found.containsKey(m.e164)) found.put(m.e164, m);
    }

    private static Match toMatch(PhoneNumber n, String region) {
        return new Match(region,
                UTIL.format(n, PhoneNumberFormat.E164),
                UTIL.format(n, PhoneNumberFormat.INTERNATIONAL));
    }
}
