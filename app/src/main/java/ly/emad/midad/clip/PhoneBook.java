package ly.emad.midad.clip;

import com.google.i18n.phonenumbers.MetadataLoader;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** 3.1.21 «رقم مش ليبي هوا يعرف رقم لاي دولة ويحط»: which country a phone number belongs to, by its length and first digits, and
 *  the number with its country's code or without it. The numbering plans of every country come from Google's libphonenumber
 *  (Apache-2.0, inside the app, nothing is asked of the network). Off the main thread; its tables are let go when memory is short. */
public final class PhoneBook {
    private PhoneBook() { }

    /** A country a number can belong to, and the whole number there (digits, code first). */
    public static final class Place {
        public final String region, name, code, full;
        Place(String region, String name, String code, String full) { this.region = region; this.name = name; this.code = code; this.full = full; }
        @Override public String toString() { return region + " " + full; }
    }

    /** Where more than one country fits, the likelier comes first: Libya, the countries he travels to, the neighbours, then the
     *  countries Libyans call most, then all the others. */
    static final List<String> NEAR = Arrays.asList("LY", "EG", "TN", "JO", "TR", "SA", "AE", "DZ", "MA", "SD", "SY", "IQ", "PS", "LB", "QA", "KW", "BH", "OM",
            "YE", "TD", "NE", "MT", "IT", "GB", "FR", "DE", "ES", "GR", "US");

    private static final MetadataLoader LOADER = PhoneNumberUtil.class::getResourceAsStream;
    private static SoftReference<PhoneNumberUtil> ref = new SoftReference<>(null);
    private static List<String> rest;

    private static synchronized PhoneNumberUtil util() {
        PhoneNumberUtil u = ref.get();
        if (u == null) ref = new SoftReference<>(u = PhoneNumberUtil.createInstance(LOADER));
        return u;
    }

    private static final Locale AR = new Locale("ar");

    public static String name(String region) {
        switch (region) {                       // the everyday short name, where the phone gives the state's full one
            case "PS": return "فلسطين";
            case "SA": return "السعودية";
            case "AE": return "الإمارات";
            case "GB": return "بريطانيا";
            case "US": return "أمريكا";
            case "HK": return "هونغ كونغ";
            case "MO": return "ماكاو";
            case "MM": return "ميانمار";
            case "DO": return "الدومينيكان";
            case "CF": return "أفريقيا الوسطى";
            default:
        }
        String n = new Locale("", region).getDisplayCountry(AR);
        return n == null || n.isEmpty() ? region : n;
    }

    static final class Whole { String region, local; boolean mobile, valid; }

    /** A whole number (digits, code first): its country, and the number as it is dialled inside it (null when its plan doesn't
     *  know it). Null when no country has such a number. */
    static Whole whole(String full) {
        PhoneNumberUtil u = util();
        try {
            PhoneNumber n = u.parse("+" + full, null);
            if (!u.isPossibleNumber(n)) return null;
            Whole w = new Whole();
            w.valid = u.isValidNumber(n);
            w.region = u.getRegionCodeForNumber(n);
            PhoneNumberType t = u.getNumberType(n);
            w.mobile = t == PhoneNumberType.MOBILE || t == PhoneNumberType.FIXED_LINE_OR_MOBILE;
            if (w.valid) w.local = digits(u.format(n, PhoneNumberFormat.NATIONAL));
            return w;
        } catch (Exception e) { return null; }
    }

    /** «+218 0 91…» written with the inside 0 left in: the number as it should be. */
    static String tidy(String full) {
        PhoneNumberUtil u = util();
        try { return digits(u.format(u.parse("+" + full, null), PhoneNumberFormat.E164)); } catch (Exception e) { return full; }
    }

    /** The countries where this number without a code is a mobile, the likeliest first. nearOnly: only the ones of the list above.
     *  fixed: a landline counts too (when the text says it is a phone). picked: the country he chose last time for such a shape. */
    static List<Place> places(String local, boolean nearOnly, boolean fixed, String picked) {
        List<Place> out = new ArrayList<>(), later = new ArrayList<>();
        TreeSet<Integer> codes = new TreeSet<>();
        for (String r : NEAR) add(local, r, fixed, out, later, codes);
        if (!nearOnly) for (String r : rest()) add(local, r, fixed, out, later, codes);
        out.addAll(later);
        if (picked != null) for (int i = 1; i < out.size(); i++) if (out.get(i).region.equals(picked)) { out.add(0, out.remove(i)); break; }
        return out;
    }

    private static void add(String local, String region, boolean fixed, List<Place> mobile, List<Place> land, TreeSet<Integer> codes) {
        PhoneNumberUtil u = util();
        try {
            int cc = u.getCountryCodeForRegion(region);
            if (cc == 0 || codes.contains(cc)) return;
            PhoneNumber n = u.parse(local, region);
            if (n.getCountryCode() != cc || !u.isValidNumber(n)) return;
            // written the way that country dials it: with its 0 (or without one where there is none), or bare without it
            String nat = digits(u.format(n, PhoneNumberFormat.NATIONAL)), full = digits(u.format(n, PhoneNumberFormat.E164));
            if (!local.equals(nat) && !full.equals(cc + local)) return;
            PhoneNumberType t = u.getNumberType(n);
            boolean mob = t == PhoneNumberType.MOBILE || t == PhoneNumberType.FIXED_LINE_OR_MOBILE;
            if (!mob && !(fixed && t == PhoneNumberType.FIXED_LINE)) return;
            codes.add(cc);
            String main = u.getRegionCodeForCountryCode(cc);
            (mob ? mobile : land).add(new Place(main, name(main), String.valueOf(cc), full));
        } catch (Exception ignored) { }
    }

    private static synchronized List<String> rest() {
        if (rest == null) {
            TreeSet<String> s = new TreeSet<>(util().getSupportedRegions());
            s.removeAll(NEAR);
            rest = new ArrayList<>(s);
        }
        return rest;
    }

    static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) { int d = Character.digit(s.charAt(i), 10); if (d >= 0) b.append((char) ('0' + d)); }
        return b.toString();
    }

    /** How a number with its code is typed: with + everywhere, with 00 in a field that takes digits only. */
    public static String shown(String full, boolean digitsOnly) { return (digitsOnly ? "00" : "+") + full; }

    /** The country's code at the start of a whole number. */
    public static String codeOf(String full) {
        if (full.startsWith("218")) return "218";
        try { return String.valueOf(util().parse("+" + full, null).getCountryCode()); } catch (Exception e) { return ""; }
    }

    /** The shape he chose a country for: how long the number is and how it starts. */
    public static String shape(String local) { return local.length() + ":" + local.substring(0, Math.min(2, local.length())); }
}
