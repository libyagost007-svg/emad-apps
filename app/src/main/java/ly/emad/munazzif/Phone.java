package ly.emad.munazzif;

/**
 * يقرا رقم مكتوب بأي شكل ويقول شن هو: جوال ليبي، أرضي ليبي، أجنبي، قصير، غلط.
 * الصيغة الدولية ديما بعلامة + (عمرها ما تكون 00).
 * منطق صافي من غير أندرويد، باش يتجرب على الحاسوب.
 */
public final class Phone {
    public enum Kind { LY_MOBILE, LY_LAND, FOREIGN, SHORT, BAD, OTHER }

    public final String raw;
    public final Kind kind;
    /** للمقارنة: نفس الرقم بأي صيغة يعطي نفس المفتاح. */
    public final String key;
    /** 0912345678 (ليبي بس) */
    public final String national;
    /** +218912345678 ولا +201001234567 */
    public final String intl;
    /** الأرقام الليبية بعد 0 ولا 218 (حتى لو الطول غلط)، باش نلقوا الرقم الصحيح اللي يشبهه. */
    public final String rest;

    private Phone(String raw, Kind kind, String key, String national, String intl) { this(raw, kind, key, national, intl, null); }

    private Phone(String raw, Kind kind, String key, String national, String intl, String rest) {
        this.raw = raw; this.kind = kind; this.key = key; this.national = national; this.intl = intl; this.rest = rest;
    }

    public boolean libyan() { return kind == Kind.LY_MOBILE || kind == Kind.LY_LAND; }

    /** الأرقام اللي تتحسب رقم حقيقي (تتفصل وتتصلح). */
    public boolean real() { return kind == Kind.LY_MOBILE || kind == Kind.LY_LAND || kind == Kind.FOREIGN; }

    /** الصيغ اللي لازم تكون في الاسم. ليبي: 09 ثم +218. أجنبي: + بس. */
    public String[] forms(boolean landPairs) {
        if (kind == Kind.LY_MOBILE || (kind == Kind.LY_LAND && landPairs)) return new String[]{national, intl};
        if (kind == Kind.LY_LAND) return new String[]{national};
        if (kind == Kind.FOREIGN) return new String[]{intl};
        return new String[0];
    }

    static String digitsAscii(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            else if (c == '\uFF0B') c = '+';
            b.append(c);
        }
        return b.toString();
    }

    public static Phone parse(String raw) {
        if (raw == null) raw = "";
        String s = digitsAscii(raw).trim();
        if (s.isEmpty()) return new Phone(raw, Kind.BAD, "?", null, null);
        // كودات ورموز وتحويلات داخلية: ما تتلمسش
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '*' || c == '#' || c == ',' || c == ';' || Character.isLetter(c))
                return new Phone(raw, Kind.SHORT, "s:" + s, null, null);
        }
        StringBuilder d = new StringBuilder();
        boolean plus = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') d.append(c);
            else if (c == '+' && d.length() == 0) plus = true;
            else if (c == ' ' || c == '-' || c == '(' || c == ')' || c == '.' || c == '/' || c == '\u00A0'
                    || c == '\u200E' || c == '\u200F' || c == '\u202A' || c == '\u202C' || c == '\t') continue;
            else return new Phone(raw, Kind.OTHER, "o:" + s, null, null);
        }
        String n = d.toString();
        if (!plus && n.startsWith("00")) { plus = true; n = n.substring(2); }
        if (n.isEmpty()) return new Phone(raw, Kind.BAD, "?", null, null);

        if (plus) {
            if (n.startsWith("218")) return libya(raw, n.substring(3), true);
            if (n.length() < 7 || n.length() > 15) return new Phone(raw, Kind.BAD, "b:" + n, null, null);
            return new Phone(raw, Kind.FOREIGN, "+" + n, null, "+" + n);
        }
        if (n.length() <= 6) return new Phone(raw, Kind.SHORT, "s:" + n, null, null);
        if (n.startsWith("218") && n.length() == 12 && n.charAt(3) == '9') return libya(raw, n.substring(3), true);
        if (n.startsWith("0")) return libya(raw, n.substring(1), false);
        // جوال مخزن من غير صفر: 912345678
        if (n.length() == 9 && n.charAt(0) == '9') return libya(raw, n, false);
        // 8 ولا 10 أرقام تبدا بـ 9: ممكن جوال ليبي ناقص ولا زايد (ولا تونسي)، نخلوه زي ما هو إلا لو يشبه رقم في نفس الاسم
        if ((n.length() == 8 || n.length() == 10) && n.charAt(0) == '9') return new Phone(raw, Kind.OTHER, "o:" + n, null, null, n);
        return new Phone(raw, Kind.OTHER, "o:" + n, null, null);
    }

    /** rest = الرقم بعد 218 ولا بعد الصفر. */
    private static Phone libya(String raw, String rest, boolean fromIntl) {
        if (fromIntl && rest.startsWith("0")) rest = rest.substring(1); // +2180912… غلط شايع
        if (rest.isEmpty()) return new Phone(raw, Kind.BAD, "b:" + rest, null, null);
        if (rest.charAt(0) == '9') {
            if (rest.length() == 9) return new Phone(raw, Kind.LY_MOBILE, "+218" + rest, "0" + rest, "+218" + rest, rest);
            return new Phone(raw, Kind.BAD, "b:218" + rest, null, null, rest);
        }
        if (!fromIntl) {
            // أرقام أجنبية مخزنة من غير كود: ما نحسبوهاش ليبية
            if (rest.length() == 9 && rest.charAt(0) == '7' && rest.charAt(1) >= '7') // أردني 077/078/079
                return new Phone(raw, Kind.OTHER, "o:0" + rest, null, null);
            if (rest.length() == 10 && rest.charAt(0) == '1')                          // مصري 010/011/012/015
                return new Phone(raw, Kind.OTHER, "o:0" + rest, null, null);
        }
        if (rest.charAt(0) >= '1' && rest.charAt(0) <= '8' && (rest.length() == 8 || rest.length() == 9))
            return new Phone(raw, Kind.LY_LAND, "+218" + rest, "0" + rest, "+218" + rest, rest);
        if (fromIntl) return new Phone(raw, Kind.BAD, "b:218" + rest, null, null, rest);
        return new Phone(raw, Kind.OTHER, "o:0" + rest, null, null);
    }

    /** نفس الرقم بفرق رقم واحد ناقص ولا زايد (مش رقم مختلف في النص). */
    public static boolean oneMissingOrExtra(String a, String b) {
        if (a == null || b == null) return false;
        if (a.length() == b.length() + 1) { String t = a; a = b; b = t; }
        if (b.length() != a.length() + 1) return false;
        int i = 0;
        while (i < a.length() && a.charAt(i) == b.charAt(i)) i++;
        return a.substring(i).equals(b.substring(i + 1));
    }

    @Override public String toString() { return kind + " " + raw + " -> " + key; }
}
