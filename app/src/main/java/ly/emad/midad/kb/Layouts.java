package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Builds every keyboard page (spec keyboard.md §2). Pure Java. Owner: kb. */
public final class Layouts {
    private Layouts() { }

    public static final int F_TEXT = 0, F_EMAIL = 1, F_URL = 2, F_NUMBER = 3, F_PHONE = 4;

    /** Everything that decides the layout. */
    public static final class Cfg {
        public String lang = "ar";
        public int page = Key.P_LETTERS;
        public int field = F_TEXT;
        public String layoutId = "";        // per-language layout (lang_layouts) or ""
        public String preset = "original";  // Arabic key design preset
        public boolean numberRow = true, arDigits, letterDigits = true, dateStamps = true, emojiKey = true, globe, emojiWithGlobe,
                tashkeelKey, iosLayout, smallDelete, rowDigitsSwitch, topRowEmoji, multiLang, upper;
        public float deleteGap = 0.15f;
        public String[] recentEmoji;
        public int shift;
    }

    static final String AR_DIG = "١٢٣٤٥٦٧٨٩٠", WEST = "1234567890";

    public static KLayout build(Cfg c) {
        KLayout l;
        switch (c.page) {
            case Key.P_SYM1: l = sym1(c); break;
            case Key.P_SYM2: l = sym2(c); break;
            case Key.P_NUM: l = numpad(c); break;
            case Key.P_PHONE: l = phone(c); break;
            case Key.P_TASHKEEL: l = tashkeel(c); break;
            default: l = letters(c);
        }
        l.page = c.page;
        l.lang = c.lang;
        l.latin = !Langs.arabicScript(c.lang);
        int r = 0;
        for (KLayout.Row row : l.rows) {
            int col = 0;
            for (Key k : row.keys) {
                k.row = r; k.col = col++;
                if (k.id == null) k.id = c.lang + ":" + (k.type == Key.CHAR ? k.out : "fn" + k.type + "_" + k.target);
            }
            r++;
        }
        return l;
    }

    // ------------------------------------------------------------------ digits
    static String digitPopExtra(char d) {
        switch (d) {
            case '1': return "¹ ½ ⅓ ¼ ⅛";
            case '2': return "² ⅔";
            case '3': return "³ ¾ ⅜";
            case '4': return "⁴";
            case '0': return "ⁿ ∅";
            default: return "";
        }
    }

    static Key digitKey(char west, String own, float w) {
        int i = WEST.indexOf(west);
        String ar = String.valueOf(AR_DIG.charAt(i));
        String extra = digitPopExtra(west);
        Key k;
        if (own != null) {
            String o = String.valueOf(own.charAt(i));
            k = Key.ch(o, w);
            k.pop = join(String.valueOf(west), extra);
        } else {
            k = Key.ch(String.valueOf(west), w);
            k.pop = join(ar, extra);
        }
        k.id = "d" + west;
        return k;
    }

    static String[] join(String first, String rest) {
        List<String> l = new ArrayList<>();
        l.add(first);
        if (rest != null && !rest.isEmpty()) for (String s : rest.trim().split(" +")) l.add(s);
        return l.toArray(new String[0]);
    }

    static String[] sp(String s) { return s.trim().split(" +"); }

    static void numberRow(KLayout l, Cfg c, float total) {
        KLayout.Row row = l.row(0.8f);
        row.numberRow = true;
        String own = Langs.digits(c.lang, c.arDigits);
        boolean toggle = c.rowDigitsSwitch && (Langs.arabicScript(c.lang) || c.arDigits);
        int n = toggle ? 11 : 10;
        float w = total / n;
        for (int i = 0; i < 10; i++) row.add(digitKey(WEST.charAt(i), own, w));
        if (toggle) {
            Key t = Key.fn(Key.DIGITS, own != null ? "123" : "١٢٣", w);
            row.add(t);
        }
    }

    static void emojiRow(KLayout l, Cfg c, float total) {
        KLayout.Row row = l.row(0.8f);
        row.numberRow = true;
        String[] e = c.recentEmoji != null && c.recentEmoji.length > 0 ? c.recentEmoji : sp("😂 ❤️ 👍 😍 🙏 😭 🔥 😊 🌹 🤣");
        for (int i = 0; i < 10; i++) {
            Key k = Key.ch(e[i % e.length], total / 10f);
            k.id = "emo" + i;
            row.add(k);
        }
    }

    // ------------------------------------------------------------------ Arabic letters
    static final Map<String, String[]> AR_POP = new HashMap<>();
    static final Map<String, String> PC_SHIFT = new HashMap<>();

    static {
        AR_POP.put("ا", sp("أ إ آ ء ٱ"));
        AR_POP.put("ل", sp("لا لأ لإ لآ ڵ"));
        AR_POP.put("ي", sp("ئ ى ی ێ"));
        AR_POP.put("ء", sp("ئ ؤ أ إ"));
        AR_POP.put("ى", sp("ئ ي"));
        AR_POP.put("ة", sp("ه ت"));
        AR_POP.put("ؤ", sp("و"));
        AR_POP.put("و", new String[]{Key.STAMP_TIME, "ؤ", "ۆ"});
        AR_POP.put("ت", new String[]{Key.STAMP_DATE, "ة", "₺"});
        AR_POP.put("ه", new String[]{Key.STAMP_HIJRI, "ة", "ە", "ھ"});
        AR_POP.put("ك", sp("گ ک"));
        AR_POP.put("ب", sp("پ"));
        AR_POP.put("ج", sp("چ"));
        AR_POP.put("ق", sp("ڨ"));
        AR_POP.put("ف", sp("ڤ"));
        AR_POP.put("غ", sp("ڠ"));
        AR_POP.put("ز", sp("ژ"));
        AR_POP.put("ر", new String[]{"ڕ", Key.RIYAL});
        AR_POP.put("ص", sp("ﷺ"));
        AR_POP.put("لا", sp("لآ لأ لإ"));
        AR_POP.put("ئ", sp("~"));
        String[] pc = {"ض", "َ", "ص", "ً", "ث", "ُ", "ق", "ٌ", "ف", "لإ", "غ", "إ", "ع", "‘", "ه", "÷", "خ", "×", "ح", "؛", "ج", "<", "د", ">",
                "ش", "ِ", "س", "ٍ", "ي", "]", "ب", "[", "ل", "لأ", "ا", "أ", "ت", "ـ", "ن", "،", "م", "/", "ك", ":", "ط", "\"", "ئ", "~", "ء", "ْ",
                "ؤ", "}", "ر", "{", "لا", "لآ", "ى", "آ", "ة", "'", "و", ",", "ز", ".", "ظ", "؟", "ذ", "ّ"};
        for (int i = 0; i < pc.length; i += 2) PC_SHIFT.put(pc[i], pc[i + 1]);
    }

    /** Arabic rows (3 letter rows) for a design preset or a per-language layout id. */
    static String[][] arabicRows(String id) {
        switch (id) {
            case "iphone": return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج"), sp("ش س ي ب ل ا ت ن م ك ة"), sp("ء ظ ط ذ د ز ر و ى")};
            case "microsoft": return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج د"), sp("ش س ي ب ل ا ت ن م ك ذ"), sp("ء ؤ ر ى ة و ز ظ ط")};
            case "pc": return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج د"), sp("ش س ي ب ل ا ت ن م ك ط"), sp("ئ ء ؤ ر لا ى ة و ز ظ ذ")};
            case "arabic2": return new String[][]{sp("ض ص ق ف غ ع ه خ ح ج"), sp("ش س ي ب ل ا ت ن م ك"), sp("ظ ط ذ د ز ر و ة ث")};
            default: return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج"), sp("ش س ي ب ل ا ت ن م ك ط"), sp("ذ ء ؤ ر ى ة و ز ظ د")};
        }
    }

    static String[][] otherArabicRows(String lang) {
        switch (lang) {
            case "fa": return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج چ"), sp("ش س ی ب ل ا ت ن م ک گ"), sp("ظ ط ژ ز ر ذ د پ و")};
            case "ur": return new String[][]{sp("ق و ع ر ت ے ء ی ہ پ"), sp("ا س د ف گ ھ ج ک ل"), sp("ز ش چ ط ب ن م")};
            default: return new String[][]{sp("ق و ە ر ت ی ئ ح ۆ پ"), sp("ا س ش د ف گ ھ ژ ک ل"), sp("ز خ ج چ ڤ ب ن م")}; // ckb
        }
    }

    static final Map<String, String[]> FA_POP = new HashMap<>();
    static {
        FA_POP.put("ی", sp("ي ئ ى")); FA_POP.put("ک", sp("ك")); FA_POP.put("ه", sp("ة ۀ ھ")); FA_POP.put("ا", sp("آ أ إ ء"));
        FA_POP.put("و", sp("ؤ")); FA_POP.put("ت", sp("ة")); FA_POP.put("ل", sp("لا")); FA_POP.put("ز", sp("ژ")); FA_POP.put("ج", sp("چ"));
        FA_POP.put("ب", sp("پ")); FA_POP.put("گ", sp("ك"));
    }

    static KLayout letters(Cfg c) {
        KLayout l = new KLayout();
        boolean arabic = Langs.arabicScript(c.lang);
        if (!arabic) return latinLetters(c, l);
        float total = 11f;
        if (c.topRowEmoji) emojiRow(l, c, total);
        else if (c.numberRow && c.field != F_EMAIL) numberRow(l, c, total);
        String[][] rows;
        boolean ar = "ar".equals(c.lang);
        String id = ar ? (c.layoutId != null && !c.layoutId.isEmpty() ? c.layoutId : c.preset) : c.lang;
        rows = ar ? arabicRows(id) : otherArabicRows(c.lang);
        boolean pc = ar && "pc".equals(id);
        String own = Langs.digits(c.lang, c.arDigits);
        for (int r = 0; r < 3; r++) {
            String[] letters = rows[r];
            if (r < 2) {
                KLayout.Row row = l.row(1f);
                float w = letters.length > total ? total / letters.length : 1f;
                float spare = total - w * letters.length;
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                for (int i = 0; i < letters.length; i++) {
                    Key k = arabicKey(c, letters[i], w, pc);
                    if (r == 0 && i < 10 && c.letterDigits) {
                        String d = own != null ? String.valueOf(own.charAt(i)) : String.valueOf(WEST.charAt(i));
                        k.hint = d;
                        k.pop = prepend(d, k.pop);
                    }
                    row.add(k);
                }
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
            } else {
                KLayout.Row row = l.row(1f);
                float del = c.smallDelete ? 1f : 1.35f;
                boolean zwnj = "fa".equals(c.lang);
                float zw = zwnj ? 1.5f : 0f;
                float gap = ar && !c.iosLayout ? c.deleteGap : 0f;
                float avail = total - del - gap - zw;
                float w = Math.min(1f, avail / letters.length);
                if ("original".equals(id) && ar && c.deleteGap > 0) w = Math.min(w, 0.95f);
                float spare = avail - w * letters.length;
                if (zwnj) { Key z = Key.ch("نیم", zw).out("\u200C"); z.id = "fa:zwnj"; row.add(z); }
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                for (String s : letters) row.add(arabicKey(c, s, w, pc));
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                if (gap > 0) row.add(Key.spacer(gap));
                row.add(Key.fn(Key.DEL, "", del));
            }
        }
        bottomRow(l, c, total, false);
        return l;
    }

    static String[] prepend(String first, String[] pop) {
        if (pop == null) return new String[]{first};
        String[] o = new String[pop.length + 1];
        o[0] = first;
        System.arraycopy(pop, 0, o, 1, pop.length);
        return o;
    }

    static Key arabicKey(Cfg c, String s, float w, boolean pc) {
        Key k = Key.ch(s, w);
        String[] pop = "fa".equals(c.lang) ? FA_POP.get(s) : "ar".equals(c.lang) ? AR_POP.get(s) : null;
        if (pop != null && !c.dateStamps) {
            List<String> f = new ArrayList<>();
            for (String p : pop) if (!p.startsWith("\u0001")) f.add(p);
            pop = f.toArray(new String[0]);
        }
        if (pc) {
            String sh = PC_SHIFT.get(s);
            if (sh != null) pop = prepend(sh, pop);
        }
        k.pop = pop != null && pop.length > 0 ? pop : null;
        if (s.length() == 1 && Character.getType(s.charAt(0)) == Character.NON_SPACING_MARK) k.label = "ـ" + s;
        return k;
    }

    // ------------------------------------------------------------------ Latin letters
    static final Map<String, String> EN_POP = new HashMap<>();
    static {
        String[] p = {"e", "è é ê ë ē €", "u", "ù ú û ü ū", "i", "ì í î ï ī", "o", "ò ó ô ö õ ø œ", "y", "ý ÿ", "t", "þ", "r", "ř",
                "a", "à á â ä æ ã å ā", "s", "ß ś š §", "d", "ð", "g", "ğ", "l", "ł", "z", "ž ź ż", "c", "ç ć č ©", "n", "ñ ń"};
        for (int i = 0; i < p.length; i += 2) EN_POP.put(p[i], p[i + 1]);
    }

    static String[][] latinRows(String lang, String id) {
        if ("ru".equals(lang)) return new String[][]{sp("й ц у к е н г ш щ з х"), sp("ф ы в а п р о л д ж э"), sp("я ч с м и т ь б ю")};
        if (id == null || id.isEmpty()) id = "fr".equals(lang) ? "azerty" : "de".equals(lang) ? "qwertz" : "qwerty";
        switch (id) {
            case "azerty": return new String[][]{sp("a z e r t y u i o p"), sp("q s d f g h j k l m"), sp("w x c v b n")};
            case "qwertz": return new String[][]{sp("q w e r t z u i o p"), sp("a s d f g h j k l"), sp("y x c v b n m")};
            case "colemak": return new String[][]{sp("q w f p g j l u y"), sp("a r s t d h n e i o"), sp("z x c v b k m")};
            default: return new String[][]{sp("q w e r t y u i o p"), sp("a s d f g h j k l"), sp("z x c v b n m")};
        }
    }

    static KLayout latinLetters(Cfg c, KLayout l) {
        String[][] rows = latinRows(c.lang, c.layoutId);
        float total = c.iosLayout ? 10f : 11f;
        float letterTotal = Math.max(10f, rows[0].length);
        if (c.topRowEmoji) emojiRow(l, c, letterTotal);
        else if (c.numberRow && c.field != F_EMAIL) numberRow(l, c, letterTotal);
        boolean up = c.upper;
        String own = Langs.digits(c.lang, c.arDigits);
        for (int r = 0; r < 3; r++) {
            String[] letters = rows[r];
            KLayout.Row row = l.row(1f);
            if (r < 2) {
                float w = letters.length > letterTotal ? letterTotal / letters.length : 1f;
                float spare = letterTotal - w * letters.length;
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                for (int i = 0; i < letters.length; i++) {
                    Key k = latinKey(letters[i], w, up);
                    if (r == 0 && i < 10 && c.letterDigits) {
                        String d = own != null ? String.valueOf(own.charAt(i)) : String.valueOf(WEST.charAt(i));
                        k.hint = d;
                        k.pop = prepend(d, k.pop);
                    }
                    row.add(k);
                }
                if (spare > 0.01f) row.add(Key.spacer(spare / 2));
            } else {
                Key shift = Key.fn(Key.SHIFT, "", c.iosLayout ? 1.25f : 1.5f);
                Key del = Key.fn(Key.DEL, "", c.iosLayout ? 1.25f : 1.5f);
                row.add(shift);
                float inner = letterTotal - shift.w - del.w;
                if (c.iosLayout) {
                    row.add(Key.spacer(0.25f));
                    float w = (inner - 0.5f) / letters.length;
                    for (String s : letters) row.add(latinKey(s, Math.min(1f, w), up));
                    float used = Math.min(1f, w) * letters.length;
                    row.add(Key.spacer(inner - 0.25f - used));
                } else {
                    float w = (inner - c.deleteGap) / Math.max(letters.length, 1);
                    w = Math.min(w, 1f);
                    float used = w * letters.length;
                    float spare = inner - c.deleteGap - used;
                    if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                    for (String s : letters) row.add(latinKey(s, w, up));
                    if (spare > 0.01f) row.add(Key.spacer(spare / 2));
                    if (c.deleteGap > 0) row.add(Key.spacer(c.deleteGap));
                }
                row.add(del);
            }
        }
        bottomRow(l, c, total, false);
        return l;
    }

    static Key latinKey(String s, float w, boolean up) {
        Key k = Key.ch(up ? s.toUpperCase(Locale.ROOT) : s, w);
        k.id = "lat:" + s;
        String p = EN_POP.get(s);
        if (p != null) {
            String[] a = sp(p);
            if (up) for (int i = 0; i < a.length; i++) a[i] = a[i].toUpperCase(Locale.ROOT);
            k.pop = a;
        }
        return k;
    }

    // ------------------------------------------------------------------ bottom row
    /** Third key of the bottom row: emoji or globe per prefs. Returns null when removed. */
    static Key[] thirdKeys(Cfg c) {
        boolean globe = c.globe;
        if (globe && c.emojiWithGlobe) return new Key[]{Key.fn(Key.GLOBE, "", 1f), Key.fn(Key.EMOJI, "", 1f)};
        if (globe) return new Key[]{Key.fn(Key.GLOBE, "", 1f)};
        if (c.emojiKey) return new Key[]{Key.fn(Key.EMOJI, "", 1f)};
        return new Key[0];
    }

    static void bottomRow(KLayout l, Cfg c, float total, boolean symbols) {
        KLayout.Row row = l.row(1f);
        boolean arabic = Langs.arabicScript(c.lang);
        String modeLabel = symbols ? Langs.lettersLabel(c.lang) : (c.iosLayout && !arabic ? "123" : "?123");
        int modeTarget = symbols ? Key.P_LETTERS : Key.P_SYM1;
        if (c.page == Key.P_TASHKEEL) { modeLabel = Langs.lettersLabel(c.lang); modeTarget = Key.P_LETTERS; }
        float s = total / (c.iosLayout && !arabic || symbols ? 10f : 11f);
        Key[] third = thirdKeys(c);
        Key mode = Key.fn(Key.MODE, modeLabel, 1.5f).target(modeTarget);
        Key enter = Key.fn(Key.ENTER, "", 1.75f);
        String comma = arabic ? "،" : ",";
        String period = "ur".equals(c.lang) ? "۔" : ".";

        if (c.field == F_EMAIL && !symbols) {
            mode.w = 1.25f * s;
            row.add(mode);
            float thirdW = third.length == 0 ? 0 : 1.25f * s / third.length;
            for (Key k : third) { k.w = thirdW; row.add(k); }
            row.add(space(c, (3f + (third.length == 0 ? 1.25f : 0)) * s));
            row.add(Key.ch("@", 1.25f * s).pop("@gmail.com", "@hotmail.com", "@outlook.com", "@yahoo.com", "@icloud.com"));
            row.add(Key.ch(".", 1.25f * s).pop(".com", ".net", ".org", ".sa", ".io", "-", "_"));
            enter.w = 2f * s;
            row.add(enter);
            return;
        }
        if (c.field == F_URL && !symbols) {
            mode.w = 1.25f * s;
            row.add(mode);
            float thirdW = third.length == 0 ? 0 : 1.25f * s / third.length;
            for (Key k : third) { k.w = thirdW; row.add(k); }
            if (arabic) row.add(Key.ch("،", 1f * s).pop("/", ",", "؛"));
            else row.add(Key.ch("/", 1f * s));
            row.add(space(c, (2.5f + (third.length == 0 ? 1.25f : 0)) * s));
            if (arabic) row.add(Key.ch(".", 1f * s).pop(".", ".com", "/", "-", "_", ":", "؟"));
            else row.add(Key.ch(".", 1f * s));
            row.add(Key.ch(".com", 1.5f * s).pop(".net", ".org", ".sa", ".io", ".me"));
            enter.w = 1.5f * s;
            row.add(enter);
            return;
        }
        if (symbols || (c.iosLayout && !arabic)) {
            // 10-unit rows: mode 1.25 · third 1.25 · space 5 · enter 2.5
            mode.w = 1.25f * s;
            row.add(mode);
            float thirdW = third.length == 0 ? 0 : 1.25f * s / third.length;
            for (Key k : third) { k.w = thirdW; row.add(k); }
            row.add(space(c, (5f + (third.length == 0 ? 1.25f : 0)) * s));
            enter.w = 2.5f * s;
            row.add(enter);
            return;
        }
        if (c.iosLayout) {
            // Arabic iPhone bottom row: ?123 1.375 · emoji 1.375 · space 4.675 · . 1.1 · enter 2.475
            mode.w = 1.375f;
            row.add(mode);
            float thirdW = third.length == 0 ? 0 : 1.375f / third.length;
            for (Key k : third) { k.w = thirdW; row.add(k); }
            row.add(space(c, 4.675f + (third.length == 0 ? 1.375f : 0)));
            List<String> pp = new ArrayList<>();
            pp.add("؟"); pp.add("!");
            for (String t : sp("َ ً ُ ٌ ِ ٍ ْ ّ")) pp.add(t);
            pp.add("\u061C");
            row.add(Key.ch(period, 1.1f).pop(pp.toArray(new String[0])));
            enter.w = 2.475f;
            row.add(enter);
            return;
        }
        // default: ?123 1.5 · comma 1 · emoji 1 · space 4.75 · . 1 · enter 1.75 (+ optional tashkeel)
        row.add(mode);
        Key ck = Key.ch(comma, 1f);
        ck.pop = arabic ? new String[]{",", "؛"} : null;
        ck.hintSmiley = true;
        row.add(ck);
        float thirdW = third.length == 0 ? 0 : 1f / third.length;
        if (third.length == 2) thirdW = 1f;
        for (Key k : third) { k.w = thirdW; row.add(k); }
        float spaceW = 4.75f + (third.length == 0 ? 1f : 0) - (third.length == 2 ? 1f : 0);
        boolean tk = c.tashkeelKey && "ar".equals(c.lang);
        if (tk) spaceW -= 1f;
        row.add(space(c, spaceW));
        Key pk = Key.ch(period, 1f);
        pk.pop = arabic ? sp("؟ ! : ؛ \" ' - ( ) / … ٪") : sp("? ! , ' \" : ; - ( ) / … %");
        row.add(pk);
        if (tk) {
            Key t = Key.fn(Key.TASHKEEL, "ـَ", 1f);
            t.pop = sp("َ ً ُ ٌ ِ ٍ ْ ّ");
            row.add(t);
        }
        row.add(enter);
    }

    static Key space(Cfg c, float w) { return Key.fn(Key.SPACE, "", w); }

    // ------------------------------------------------------------------ symbols
    static KLayout sym1(Cfg c) {
        KLayout l = new KLayout();
        boolean arabic = Langs.arabicScript(c.lang);
        String own = Langs.digits(c.lang, c.arDigits);
        KLayout.Row r1 = l.row(1f);
        for (int i = 0; i < 10; i++) r1.add(digitKey(WEST.charAt(i), own, 1f));
        KLayout.Row r2 = l.row(1f);
        r2.add(Key.ch("-").pop("–", "—", "·"));
        r2.add(Key.ch("/").pop("\\"));
        r2.add(Key.ch(":"));
        if (arabic) r2.add(Key.ch("؛").pop(";")); else r2.add(Key.ch(";"));
        r2.add(Key.ch("(").pop("<", "{", "["));
        r2.add(Key.ch(")").pop(">", "}", "]"));
        r2.add(Key.ch("$").pop(Key.RIYAL, "ر.ع.", "د.إ", "﷼", "₺", "€", "£", "¥", "₹", "¢", "₪"));
        r2.add(Key.ch("&"));
        r2.add(Key.ch("@").pop("@gmail.com", "@hotmail.com", "@outlook.com", "@yahoo.com", "@icloud.com"));
        r2.add(Key.ch("\"").pop("“", "”", "„", "«", "»"));
        KLayout.Row r3 = l.row(1f);
        r3.add(Key.fn(Key.MODE, "#+=", 1.5f).target(Key.P_SYM2));
        r3.add(Key.ch(".", 1.4f).pop("…"));
        r3.add(Key.ch(arabic ? "،" : ",", 1.4f).pop(arabic ? "," : "،"));
        r3.add(Key.ch(arabic ? "؟" : "?", 1.4f).pop(arabic ? new String[]{"?", "¿"} : new String[]{"¿", "؟"}));
        r3.add(Key.ch("!", 1.4f).pop("¡"));
        r3.add(Key.ch("'", 1.4f).pop("‘", "’", "‚", "‹", "›"));
        r3.add(Key.fn(Key.DEL, "", 1.5f));
        bottomRow(l, c, 10f, true);
        return l;
    }

    static KLayout sym2(Cfg c) {
        KLayout l = new KLayout();
        boolean arabic = Langs.arabicScript(c.lang);
        KLayout.Row r1 = l.row(1f);
        r1.add(Key.ch("["), Key.ch("]"), Key.ch("{"), Key.ch("}"), Key.ch("#").pop("№"), Key.ch("%").pop("‰", "٪"), Key.ch("^"),
                Key.ch("*").pop("☪", "‡", "★"), Key.ch("+").pop("±"), Key.ch("=").pop("≠", "≈", "∞"));
        KLayout.Row r2 = l.row(1f);
        r2.add(Key.ch("_"), Key.ch("\\"), Key.ch("|"), Key.ch("~"), Key.ch("<").pop("≤", "«"), Key.ch(">").pop("≥", "»"),
                Key.ch("€").pop(Key.RIYAL, "﷼", "₺", "₹", "¢", "₪"), Key.ch("£"), Key.ch("¥"),
                Key.ch("•").pop("·", "°", "√", "π", "÷", "×", "§", "∆", "©", "®", "™", "✓"));
        KLayout.Row r3 = l.row(1f);
        r3.add(Key.fn(Key.MODE, "123", 1.5f).target(Key.P_SYM1));
        r3.add(Key.ch(".", 1.4f), Key.ch(arabic ? "،" : ",", 1.4f), Key.ch(arabic ? "؟" : "?", 1.4f), Key.ch("!", 1.4f), Key.ch("'", 1.4f));
        r3.add(Key.fn(Key.DEL, "", 1.5f));
        bottomRow(l, c, 10f, true);
        return l;
    }

    // ------------------------------------------------------------------ tashkeel page
    static KLayout tashkeel(Cfg c) {
        KLayout l = new KLayout();
        KLayout.Row r1 = l.row(1f);
        for (String s : sp("َ ً ُ ٌ ِ ٍ ْ ّ")) r1.add(mark(s, 11f / 8f));
        KLayout.Row r2 = l.row(1f);
        for (String s : sp("ٰ ٓ ٔ ٕ ٖ ٗ ٘")) r2.add(mark(s, 11f / 8f));
        r2.add(Key.ch("ـ", 11f / 8f));
        KLayout.Row r3 = l.row(1f);
        r3.add(Key.spacer(0.5f));
        for (String s : sp("ٱ ء آ أ إ ئ ؤ ى")) r3.add(Key.ch(s, 1.1f));
        r3.add(Key.spacer(0.35f));
        r3.add(Key.fn(Key.DEL, "", 1.35f));
        bottomRow(l, c, 11f, false);
        return l;
    }

    static Key mark(String s, float w) { Key k = Key.ch(s, w); k.label = "ـ" + s; return k; }

    // ------------------------------------------------------------------ numpad / phone
    static Key numKey(char d, String own) {
        int i = WEST.indexOf(d);
        Key k;
        if (own != null) { k = Key.ch(String.valueOf(own.charAt(i))); k.pop = new String[]{String.valueOf(d)}; }
        else { k = Key.ch(String.valueOf(d)); k.pop = new String[]{String.valueOf(AR_DIG.charAt(i))}; }
        k.id = "n" + d;
        return k;
    }

    static KLayout numpad(Cfg c) {
        KLayout l = new KLayout();
        String own = Langs.digits(c.lang, c.arDigits);
        KLayout.Row r1 = l.row(1.05f);
        r1.add(numKey('1', own), numKey('2', own), numKey('3', own), Key.ch("-"));
        KLayout.Row r2 = l.row(1.05f);
        r2.add(numKey('4', own), numKey('5', own), numKey('6', own), Key.fn(Key.SPACE, "", 1f));
        KLayout.Row r3 = l.row(1.05f);
        r3.add(numKey('7', own), numKey('8', own), numKey('9', own), Key.fn(Key.DEL, "", 1f));
        KLayout.Row r4 = l.row(1.05f);
        if (Langs.digits(c.lang, true) != null) {
            r4.add(Key.fn(Key.DIGITS, own != null ? "123" : "١٢٣", 0.5f));
            r4.add(Key.ch(",", 0.5f).pop(":", "/"));
        } else r4.add(Key.ch(",").pop(":", "/"));
        r4.add(numKey('0', own), Key.ch(".").pop("٫"), Key.fn(Key.ENTER, "", 1f));
        return l;
    }

    static KLayout phone(Cfg c) {
        KLayout l = new KLayout();
        String own = Langs.digits(c.lang, c.arDigits);
        KLayout.Row r1 = l.row(1.05f);
        r1.add(numKey('1', own), numKey('2', own), numKey('3', own), Key.ch("-").pop("(", ")", "/", "N"));
        KLayout.Row r2 = l.row(1.05f);
        r2.add(numKey('4', own), numKey('5', own), numKey('6', own), Key.ch("+").pop("*", "#"));
        KLayout.Row r3 = l.row(1.05f);
        r3.add(numKey('7', own), numKey('8', own), numKey('9', own), Key.fn(Key.DEL, "", 1f));
        KLayout.Row r4 = l.row(1.05f);
        r4.add(Key.ch(",").pop("*", "#", ";", "٫"), numKey('0', own), Key.ch(".").pop("*", "#", "٫"), Key.fn(Key.ENTER, "", 1f));
        return l;
    }
}
