package ly.emad.midad.tools;

/** Zakhrafa: Arabic decoration (tatweel / marks between joining letters, marks after letters, Persian letter swaps)
 *  and Latin Unicode styles. Our own generator. */
final class Deco {
    private Deco() { }

    static final String DEF_AR = "ar_tatweel", DEF_LA = "la_bold_script";

    static final String[] AR_IDS = {"ar_none", "ar_tatweel", "ar_tatweel2", "ar_kasra_sukun", "ar_alef_small", "ar_dots_below", "ar_three_dots",
            "ar_madd", "ar_tanween_shadda", "ar_arc", "ar_small_meem", "ar_zero", "ar_heart", "ar_red_heart", "ar_white_heart", "ar_star",
            "ar_sparkle", "ar_flower", "ar_heh", "ar_shadda", "ar_fatha_shadda", "ar_sukun", "ar_strike", "ar_underline", "ar_persian",
            "ar_persian_tatweel", "ar_persian_heh"};
    static final String[] LA_IDS = {"la_none", "la_bold_script", "la_script", "la_bold", "la_italic", "la_bold_italic", "la_fraktur", "la_bold_fraktur",
            "la_double", "la_sans_bold", "la_sans_italic", "la_sans_bold_italic", "la_mono", "la_circled", "la_circled_dark", "la_squared",
            "la_squared_dark", "la_fullwidth", "la_small_caps", "la_tiny", "la_upside_down", "la_greek", "la_curvy", "la_canadian", "la_yi",
            "la_strike", "la_underline", "la_slash", "la_sparkle", "la_hearts", "la_stars"};

    private static final String T = "ـ";

    /** Letters that join to the following letter (dual-joining). */
    static boolean joinsNext(char c) {
        if (c < 0x0620 || c > 0x06D3) return c == 'ک' || c == 'ی' || c == 'ہ';
        switch (c) {
            case 'ا': case 'أ': case 'إ': case 'آ': case 'ٱ': case 'د': case 'ذ': case 'ر': case 'ز': case 'و': case 'ؤ': case 'ة': case 'ء':
            case 'ۃ': case 'ژ': case 'ڈ': case 'ڑ': return false;
            default: return Character.isLetter(c);
        }
    }

    static boolean isArabicLetter(char c) { return c >= 0x0620 && c <= 0x06D3 && Character.isLetter(c) || c == 'ک' || c == 'ی' || c == 'ہ' || c == 'ۃ'; }
    static boolean isMark(char c) { return c >= 0x064B && c <= 0x065F || c == 0x0670 || c >= 0x06D6 && c <= 0x06ED; }

    static String apply(String arStyle, String laStyle, String s) {
        if (s == null || s.isEmpty()) return s;
        String out = arabic(arStyle, s);
        return latin(laStyle, out);
    }

    // ------------------------------------------------------------------ Arabic
    static String arInsert(String id) {
        switch (id) {
            case "ar_tatweel": return T;
            case "ar_tatweel2": return T + T;
            case "ar_kasra_sukun": return T + "\u0650\u0652" + T;
            case "ar_alef_small": return T + "\u0670" + T;
            case "ar_dots_below": return T + "\u06EA" + T;
            case "ar_three_dots": return T + "\u06DB" + T;
            case "ar_madd": return T + "\u06DC" + T;
            case "ar_tanween_shadda": return T + "\u064D\u0651" + T;
            case "ar_arc": return T + "\u035C\u0361" + T;
            case "ar_small_meem": return T + "\u06E2" + T;
            case "ar_zero": return T + "\u06E0" + T;
            case "ar_heart": return T + "❥" + T;
            case "ar_red_heart": return T + "❤️" + T;
            case "ar_white_heart": return T + "♡" + T;
            case "ar_star": return T + "★" + T;
            case "ar_sparkle": return T + "✦" + T;
            case "ar_flower": return T + "✿" + T;
            case "ar_persian_tatweel": return T;
            case "ar_persian_heh": return T + T;
            default: return null;
        }
    }

    static String arMark(String id) {
        switch (id) {
            case "ar_shadda": return "\u0651";
            case "ar_fatha_shadda": return "\u064E\u0651";
            case "ar_sukun": return "\u0652";
            case "ar_strike": return "\u0336";
            case "ar_underline": return "\u0332";
            default: return null;
        }
    }

    static String persian(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case 'ة': b.append('ۃ'); break;
                case 'ك': b.append('ک'); break;
                case 'ه': b.append('ہ'); break;
                case 'ي': b.append('ی'); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    static String arabic(String id, String s) {
        if (id == null || id.equals("ar_none") || !Ui.arabic(s) && !containsArabic(s)) return s;
        if (id.startsWith("ar_persian")) s = persian(s);
        if (id.equals("ar_heh")) {
            // final heh becomes the decorative ہ, joined with a tatweel
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                boolean end = i + 1 >= s.length() || !isArabicLetter(s.charAt(i + 1));
                if (c == 'ه' && end) { if (i > 0 && joinsNext(s.charAt(i - 1))) b.append(T); b.append('ہ'); } else b.append(c);
            }
            return insertBetween(b.toString(), T);
        }
        String mark = arMark(id);
        if (mark != null) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                b.append(c);
                if (isArabicLetter(c) && (i + 1 >= s.length() || !isMark(s.charAt(i + 1)))) b.append(mark);
            }
            return b.toString();
        }
        String ins = arInsert(id);
        if (id.equals("ar_persian")) return s;
        return ins == null ? s : insertBetween(s, ins);
    }

    private static boolean containsArabic(String s) { for (char c : s.toCharArray()) if (isArabicLetter(c)) return true; return false; }

    /** Inserts ins between two letters of a word when the first joins to the next. */
    static String insertBetween(String s, String ins) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c);
            if (!isArabicLetter(c) || !joinsNext(c)) continue;
            int j = i + 1;
            while (j < s.length() && isMark(s.charAt(j))) { b.append(s.charAt(j)); j++; }
            i = j - 1;
            if (j < s.length() && isArabicLetter(s.charAt(j)) && s.charAt(j) != 'ء') b.append(ins);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ Latin
    private static String mapAlpha(String s, int capBase, int smallBase, int digitBase, String exceptions) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int ex = exceptions == null ? -1 : exceptions.indexOf(c);
            if (ex >= 0 && ex % 2 == 0) { b.append(exceptions.charAt(ex + 1)); continue; }
            if (c >= 'A' && c <= 'Z' && capBase > 0) b.appendCodePoint(capBase + (c - 'A'));
            else if (c >= 'a' && c <= 'z' && smallBase > 0) b.appendCodePoint(smallBase + (c - 'a'));
            else if (c >= '0' && c <= '9' && digitBase > 0) b.appendCodePoint(digitBase + (c - '0'));
            else b.append(c);
        }
        return b.toString();
    }

    private static String table(String s, String lower, String upper, String digits) {
        StringBuilder b = new StringBuilder();
        int[] lo = lower == null ? null : lower.codePoints().toArray();
        int[] up = upper == null ? null : upper.codePoints().toArray();
        int[] dg = digits == null ? null : digits.codePoints().toArray();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z' && lo != null) b.appendCodePoint(lo[c - 'a']);
            else if (c >= 'A' && c <= 'Z' && (up != null || lo != null)) b.appendCodePoint(up != null ? up[c - 'A'] : lo[c - 'A']);
            else if (c >= '0' && c <= '9' && dg != null) b.appendCodePoint(dg[c - '0']);
            else b.append(c);
        }
        return b.toString();
    }

    private static String combine(String s, String mark) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c);
            if (!Character.isWhitespace(c) && !Character.isHighSurrogate(c)) b.append(mark);
        }
        return b.toString();
    }

    private static String between(String s, String sep) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c);
            if (Character.isLetterOrDigit(c) && i + 1 < s.length() && Character.isLetterOrDigit(s.charAt(i + 1)) && c < 0x0600) b.append(sep);
        }
        return b.toString();
    }

    static String latin(String id, String s) {
        if (id == null || id.equals("la_none")) return s;
        boolean any = false;
        for (char c : s.toCharArray()) if (c < 128 && Character.isLetterOrDigit(c)) { any = true; break; }
        if (!any) return s;
        switch (id) {
            case "la_bold_script": return mapAlpha(s, 0x1D4D0, 0x1D4EA, 0, null);
            case "la_script": return mapAlpha(s, 0x1D49C, 0x1D4B6, 0, "BℬEℰFℱHℋIℐLℒMℳRℛeℯgℊoℴ");
            case "la_bold": return mapAlpha(s, 0x1D400, 0x1D41A, 0x1D7CE, null);
            case "la_italic": return mapAlpha(s, 0x1D434, 0x1D44E, 0, "hℎ");
            case "la_bold_italic": return mapAlpha(s, 0x1D468, 0x1D482, 0, null);
            case "la_fraktur": return mapAlpha(s, 0x1D504, 0x1D51E, 0, "CℭHℌIℑRℜZℨ");
            case "la_bold_fraktur": return mapAlpha(s, 0x1D56C, 0x1D586, 0, null);
            case "la_double": return mapAlpha(s, 0x1D538, 0x1D552, 0x1D7D8, "CℂHℍNℕPℙQℚRℝZℤ");
            case "la_sans_bold": return mapAlpha(s, 0x1D5D4, 0x1D5EE, 0x1D7EC, null);
            case "la_sans_italic": return mapAlpha(s, 0x1D608, 0x1D622, 0, null);
            case "la_sans_bold_italic": return mapAlpha(s, 0x1D63C, 0x1D656, 0, null);
            case "la_mono": return mapAlpha(s, 0x1D670, 0x1D68A, 0x1D7F6, null);
            case "la_circled": return table(s, "ⓐⓑⓒⓓⓔⓕⓖⓗⓘⓙⓚⓛⓜⓝⓞⓟⓠⓡⓢⓣⓤⓥⓦⓧⓨⓩ", "ⒶⒷⒸⒹⒺⒻⒼⒽⒾⒿⓀⓁⓂⓃⓄⓅⓆⓇⓈⓉⓊⓋⓌⓍⓎⓏ", "⓪①②③④⑤⑥⑦⑧⑨");
            case "la_circled_dark": return table(s, "🅐🅑🅒🅓🅔🅕🅖🅗🅘🅙🅚🅛🅜🅝🅞🅟🅠🅡🅢🅣🅤🅥🅦🅧🅨🅩", null, "⓿➊➋➌➍➎➏➐➑➒");
            case "la_squared": return table(s, "🄰🄱🄲🄳🄴🄵🄶🄷🄸🄹🄺🄻🄼🄽🄾🄿🅀🅁🅂🅃🅄🅅🅆🅇🅈🅉", null, null);
            case "la_squared_dark": return table(s, "🅰🅱🅲🅳🅴🅵🅶🅷🅸🅹🅺🅻🅼🅽🅾🅿🆀🆁🆂🆃🆄🆅🆆🆇🆈🆉", null, null);
            case "la_fullwidth": return mapAlpha(s, 0xFF21, 0xFF41, 0xFF10, null);
            case "la_small_caps": return table(s, "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ", null, null);
            case "la_tiny": return table(s, "ᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖᑫʳˢᵗᵘᵛʷˣʸᶻ", "ᴬᴮᶜᴰᴱᶠᴳᴴᴵᴶᴷᴸᴹᴺᴼᴾᑫᴿˢᵀᵁⱽᵂˣʸᶻ", "⁰¹²³⁴⁵⁶⁷⁸⁹");
            case "la_upside_down": {
                String m = table(s, "ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz", "∀ꓭƆꓷƎℲ⅁HIſꓘ˥WNOԀῸꓤS⊥∩ΛMX⅄Z", "0⇂ᄅƐㄣϛ9ㄥ86")
                        .replace('?', '¿').replace('!', '¡').replace('.', '˙').replace(',', '\'');
                return reverseCodePoints(m);
            }
            case "la_greek": return table(s, "αв¢∂єƒgнιנкℓмησρqяѕтυνωχуz", null, null);
            case "la_curvy": return table(s, "ąɓƈɗɛʄɠɧıʝƙƖɱŋơ℘զཞʂɬų۷ῳҳყʑ", null, null);
            case "la_canadian": return table(s, "ᗩᗷᑕᗪEᖴGᕼIᒍKᒪᗰᑎOᑭᑫᖇᔕTᑌᐯᗯ᙭Yᘔ", null, null);
            case "la_yi": return table(s, "ꍏꌃꏳꀷꏂꎇꁅꀍꀤ꒻ꀘ꒒ꎭꈤꂦᖘꆰꋪꌚ꓄ꀎ꒦ꅐꉧꌩꁴ", null, null);
            case "la_strike": return combine(s, "\u0336");
            case "la_underline": return combine(s, "\u0332");
            case "la_slash": return combine(s, "\u0338");
            case "la_sparkle": return combine(s, "\u0489");
            case "la_hearts": return between(s, "♥");
            case "la_stars": return between(s, "☆");
            default: return s;
        }
    }

    private static String reverseCodePoints(String s) {
        int[] cps = s.codePoints().toArray();
        StringBuilder b = new StringBuilder();
        for (int i = cps.length - 1; i >= 0; i--) b.appendCodePoint(cps[i]);
        return b.toString();
    }

    static String sampleAr(String id) { return id.equals("ar_none") ? "بدون زخرفة" : arabic(id, "حبيبي"); }
    static String sampleLa(String id) { return id.equals("la_none") ? "بدون زخرفة" : latin(id, "Hello 123"); }
}
