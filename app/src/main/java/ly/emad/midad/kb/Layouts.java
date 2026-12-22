package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ly.emad.midad.kb.Designs.Added;
import ly.emad.midad.kb.Designs.Design;
import ly.emad.midad.kb.Designs.KeyMod;

/** Builds every keyboard page following the key design in use (rows, widths, hidden / merged / added keys, long-press lists,
 *  bottom-row order, digit order, symbol rows, row heights, extra rows), the same way the studied keyboard does. Pure Java. Owner: kb. */
public final class Layouts {
    private Layouts() { }

    public static final int F_TEXT = 0, F_EMAIL = 1, F_URL = 2, F_NUMBER = 3, F_PHONE = 4;

    /** Everything that decides the layout. */
    public static final class Cfg {
        public String lang = "ar";
        public int page = Key.P_LETTERS;
        public int field = F_TEXT;
        public String layoutId = "";        // per-language layout (lang_layouts) or ""
        public String preset = "original";  // unused (the design decides); kept for old callers
        public Design design;               // key design in use (null = the original order)
        public boolean numberRow = true, arDigits, letterDigits = true, dateStamps = true, emojiKey = true, globe, emojiWithGlobe,
                tashkeelKey, iosLayout, smallDelete, rowDigitsSwitch, topRowEmoji, multiLang, upper, pcDhalLetters, popupHint, tallPages;
        /** «رموز على الحروف» (pref symbol_hints): a small symbol in the corner of each Arabic letter, first on its long press. */
        public boolean symbolHints;
        public float deleteGap = 0.15f;
        public String[] recentEmoji;
        public int shift;
    }

    static final String AR_DIG = "١٢٣٤٥٦٧٨٩٠", WEST = "1234567890";
    /** Harakat on the tashkeel key and in the iPhone period list. */
    static final String MARKS = "َ ُ ِ ْ ّ ً ٌ ٍ َّ ٔ";

    static Design design(Cfg c) {
        if (c.design == null) c.design = Designs.MIDAD.copy();
        return c.design;
    }

    public static KLayout build(Cfg c) {
        design(c);
        KLayout l;
        switch (c.page) {
            case Key.P_SYM1: l = c.iosLayout ? iosSym(c, false) : sym1(c); break;
            case Key.P_SYM2: l = c.iosLayout ? iosSym(c, true) : sym2(c); break;
            case Key.P_NUM: l = numpad(c); break;
            case Key.P_PHONE: l = phone(c); break;
            case Key.P_TASHKEEL: l = tashkeel(c); break;
            case Key.P_NUMPAD: l = calcPad(c); break;
            default: l = Key.symsPage(c.page) ? symsPage(c, c.page - Key.P_SYMS) : letters(c);
        }
        l.page = c.page;
        l.lang = c.lang;
        l.latin = !Langs.arabicScript(c.lang);
        if (c.page == Key.P_LETTERS || c.page == Key.P_SYM1 || c.page == Key.P_SYM2 || c.page == Key.P_TASHKEEL) {
            rowHeights(l, c.design);
            extraRows(l, c);
        }
        if (c.popupHint) popupHints(l);
        keyHeights(l);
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

    // ================================================================== helpers
    static String[] sp(String s) { return s.trim().split(" +"); }

    static String[] join(String first, String rest) {
        List<String> l = new ArrayList<>();
        if (first != null && !first.isEmpty()) l.add(first);
        if (rest != null && !rest.trim().isEmpty()) for (String s : rest.trim().split(" +")) l.add(s);
        return l.toArray(new String[0]);
    }

    static String[] prepend(String first, String[] pop) {
        if (pop == null) return new String[]{first};
        List<String> l = new ArrayList<>();
        l.add(first);
        for (String p : pop) if (!p.equals(first)) l.add(p);
        return l.toArray(new String[0]);
    }

    static String[] arr(List<String> l) { return l == null || l.isEmpty() ? null : l.toArray(new String[0]); }

    static float sum(List<Key> l) { float s = 0; for (Key k : l) s += k.w; return s; }

    static Key scaled(Key k, float w) { k.w = w; return k; }

    /** Applies a key's changes (another text or a command, colours, long-press command, end letter) and its design id. */
    static Key withMod(Key k, KeyMod m, String id) {
        Key out = k;
        if (m.action != null) {
            out = commandKey(m.action, k.w);
        } else if (m.text != null) {
            out = Key.ch(m.text, k.w);
            out.pop = arr(m.popup);
            out.customPop = m.popup != null;
        } else if (m.popup != null) out.customPop = true;
        out.id = id;
        out.lng = m.lng;
        out.color = m.bg != null ? m.bg : 0;
        out.fg = m.fg != null ? m.fg : 0;
        out.end = m.end;
        out.hPct = m.hgt;
        out.tPct = m.ts;
        return out;
    }

    /** A key that runs a command: «لوحة الأرقام» and «الرموز» open their pages (MODE keys), the others are ACTION keys. */
    static Key commandKey(String action, float w) {
        int pg = Commands.pageOf(action);
        Key k = pg == Key.P_NUMPAD || pg == Key.P_SYMS ? Key.fn(Key.MODE, Commands.label(action), w).target(pg) : Key.fn(Key.ACTION, Commands.label(action), w);
        k.action = action;
        return k;
    }

    /** A key the user added. */
    static Key addedKey(Added a, float wf) {
        Key k;
        if (a.action != null) {
            k = commandKey(a.action, a.w * wf);
        } else {
            k = Key.ch(a.out == null ? "" : a.out, a.w * wf);
            k.pop = arr(a.popup);
        }
        k.id = "+:" + a.id;
        k.added = true;
        k.color = a.bg != null ? a.bg : 0;
        k.fg = a.fg != null ? a.fg : 0;
        k.lng = a.lng;
        k.end = a.end;
        k.hPct = a.hgt;
        k.tPct = a.ts;
        return k;
    }

    interface Maker { Key make(String label, int index); }

    /** One letter row of a design (hidden keys skipped, merged letters, own long-press lists, added keys), fitted to rowW,
     *  or — with uniform keys — each weight times unit and the row centred. */
    static List<Key> fitRow(Design d, String part, int rowIdx, List<String> labels, float rowW, Float unit, Maker mk) {
        List<Added> adds = new ArrayList<>();
        for (Added a : d.added) if (part.equals(a.part) && a.row == rowIdx) adds.add(a);
        List<Key> keys = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        for (Added a : adds) if (a.after == null) { keys.add(addedKey(a, 1f)); weights.add(a.w); }
        for (int i = 0; i < labels.size(); i++) {
            String s = labels.get(i);
            KeyMod m = d.mod(part, s);
            if (!m.hidden) {
                Key k = mk.make(s, i);
                if (m.popup != null) k.pop = arr(m.popup);
                if (m.merged != null) {
                    List<String> p = new ArrayList<>();
                    p.add(m.merged);
                    if (k.pop != null) for (String x : k.pop) if (!x.equals(m.merged)) p.add(x);
                    k.pop = p.toArray(new String[0]);
                    k.hint = m.merged;
                    k.mergedHint = true;
                }
                keys.add(withMod(k, m, part + ":" + s));
                weights.add(m.w);
            }
            for (Added a : adds) if (s.equals(a.after)) { keys.add(addedKey(a, 1f)); weights.add(a.w); }
        }
        for (Added a : adds) if (a.after != null && !labels.contains(a.after)) { keys.add(addedKey(a, 1f)); weights.add(a.w); }
        float total = 0;
        for (float w : weights) total += w;
        List<Key> out = new ArrayList<>();
        if (unit == null || total <= 0) {
            float f = total > 0 ? rowW / total : 1f;
            for (int i = 0; i < keys.size(); i++) out.add(scaled(keys.get(i), weights.get(i) * f));
            return out;
        }
        float side = Math.max(0f, (rowW - unit * total) / 2f);
        if (side > 0.001f) out.add(Key.spacer(side));
        for (int i = 0; i < keys.size(); i++) out.add(scaled(keys.get(i), unit * weights.get(i)));
        if (side > 0.001f) out.add(Key.spacer(side));
        return out;
    }

    /** Uniform key size: the smallest unit that lets every row fit, times the design's key size. */
    static Float uniformUnit(Design d, String part, List<List<String>> rows, float[] rowW) {
        if (!d.uniform) return null;
        float min = Float.MAX_VALUE;
        for (int r = 0; r < rows.size() && r < rowW.length; r++) {
            float m = 0;
            for (String s : rows.get(r)) { KeyMod km = d.mod(part, s); if (!km.hidden) m += km.w; }
            for (Added a : d.added) if (part.equals(a.part) && a.row == r) m += a.w;
            if (m < 0.01f) m = 0.01f;
            min = Math.min(min, rowW[r] / m);
        }
        return min * d.keyScale / 100f;
    }

    static Key delete(Design d, String part, float w) {
        Key k = Key.fn(Key.DEL, "", w);
        KeyMod m = d.mod(part, "delete");
        k.id = part + ":delete";
        k.lng = m.lng;
        k.color = m.bg != null ? m.bg : 0;
        k.fg = m.fg != null ? m.fg : 0;
        k.hPct = m.hgt;
        k.tPct = m.ts;
        return k;
    }

    // ================================================================== number row
    static String ownDigits(Cfg c) { return Langs.digits(c.lang, true); }

    /** Digits typed by the number row. */
    static String mainDigits(Cfg c) {
        String own = Langs.digits(c.lang, c.arDigits);
        return own != null ? own : WEST;
    }

    /** The other digits (long press). */
    static String altDigits(Cfg c) {
        String main = mainDigits(c);
        if (!WEST.equals(main)) return WEST;
        String own = ownDigits(c);
        return own == null ? AR_DIG : own;
    }

    static int[] digitOrder(Design d) {
        int[] o = new int[10];
        for (int i = 0; i < 10; i++) o[i] = WEST.indexOf(d.digits.charAt(i));
        return o;
    }

    static boolean emojiTop(Cfg c) { return c.topRowEmoji && c.recentEmoji != null && c.recentEmoji.length > 0 && c.field != F_EMAIL; }

    static void numberRow(KLayout l, Cfg c, float total, boolean dhal) {
        Design d = design(c);
        KLayout.Row row = l.row(0.8f);
        row.numberRow = true;
        if (emojiTop(c)) {
            for (int i = 0; i < 10; i++) {
                Key k = Key.ch(c.recentEmoji[i % c.recentEmoji.length], total / 10f);
                k.id = "emo" + i;
                row.add(k);
            }
            return;
        }
        String main = mainDigits(c), alt = altDigits(c);
        boolean toggle = c.rowDigitsSwitch && !dhal && (ownDigits(c) != null || c.arDigits);
        int shown = 0;
        for (int idx : digitOrder(d)) if (!d.mod("digits", String.valueOf(WEST.charAt(idx))).hidden) shown++;
        int n = Math.max(1, shown) + (toggle ? 1 : 0) + (dhal ? 1 : 0);
        float w = total / n;
        List<Key> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int idx : digitOrder(d)) {
            String west = String.valueOf(WEST.charAt(idx));
            KeyMod m = d.mod("digits", west);
            if (m.hidden) continue;
            Key k = Key.ch(String.valueOf(main.charAt(idx)), w);
            k.pop = new String[]{String.valueOf(alt.charAt(idx))};
            if (m.popup != null) k.pop = arr(m.popup);
            keys.add(withMod(k, m, "digits:" + west));
            labels.add(west);
        }
        keys = insertAdded(d, "digits", 0, labels, keys, w);
        if (dhal) { Key dh = arabicKey(c, "ذ", w, true); dh.id = "ar:ذ"; keys.add(0, dh); }
        if (toggle) {
            Key t = Key.fn(Key.DIGITS, alt.substring(0, 3), w);
            t.id = "digits:switch";
            keys.add(t);
        }
        for (Key k : keys) row.add(k);
    }

    /** Puts added keys of part/row after their key; the row keeps its width (keys shrink when needed). */
    static List<Key> insertAdded(Design d, String part, int rowIdx, List<String> labels, List<Key> keys, float unitW) {
        List<Added> adds = new ArrayList<>();
        for (Added a : d.added) if (part.equals(a.part) && a.row == rowIdx) adds.add(a);
        if (adds.isEmpty()) return keys;
        float before = sum(keys);
        List<Key> out = new ArrayList<>();
        for (Added a : adds) if (a.after == null) out.add(addedKey(a, unitW));
        for (int i = 0; i < keys.size(); i++) {
            out.add(keys.get(i));
            String lab = i < labels.size() ? labels.get(i) : null;
            for (Added a : adds) if (lab != null && lab.equals(a.after)) out.add(addedKey(a, unitW));
        }
        for (Added a : adds) if (a.after != null && !labels.contains(a.after)) out.add(addedKey(a, unitW));
        float after = sum(out);
        if (after > before && after > 0) for (Key k : out) k.w = k.w * before / after;
        return out;
    }

    // ================================================================== Arabic letters
    static final Map<String, String> AR_POP = new HashMap<>();
    static final Map<String, String> PC_SHIFT = new HashMap<>();

    static {
        String[] p = {"ق", "ڨ", "ف", "ڤ", "ه", Key.STAMP_HIJRI + " ة ە ھ", "ج", "چ", "غ", "ڠ", "ي", "ئ ى ی ێ", "ب", "پ", "ل", "لا لأ لإ لآ ڵ",
                "ا", "أ إ آ ء ٱ", "ك", "گ ک", "ت", Key.STAMP_DATE + " ة ₺", "ء", "ئ ؤ أ إ", "ؤ", "و", "ى", "ئ ي", "ة", "ه ت",
                "و", Key.STAMP_TIME + " ؤ ۆ", "ز", "ژ", "ر", "ڕ " + Key.RIYAL, "ص", "ﷺ"};
        for (int i = 0; i < p.length; i += 2) AR_POP.put(p[i], p[i + 1]);
        String[] pc = {"ض", "َ", "ص", "ً", "ث", "ُ", "ق", "ٌ", "ف", "لإ", "غ", "إ", "ع", "‘", "ه", "÷", "خ", "×", "ح", "؛", "ج", "<", "د", ">",
                "ش", "ِ", "س", "ٍ", "ي", "]", "ب", "[", "ل", "لأ", "ا", "أ", "ت", "ـ", "ن", "،", "م", "/", "ك", ":", "ط", "\"", "ئ", "~", "ء", "ْ",
                "ؤ", "}", "ر", "{", "لا", "لآ", "ى", "آ", "ة", "'", "و", ",", "ز", ".", "ظ", "؟", "ذ", "ّ"};
        for (int i = 0; i < pc.length; i += 2) PC_SHIFT.put(pc[i], pc[i + 1]);
    }

    /** Arabic rows of a per-language order («ترتيب الحروف لكل لغة»), or null for the design's rows. */
    static List<List<String>> arabicLayoutRows(String id) {
        if (id == null) return null;
        switch (id) {
            case "iphone": return rowsOf("ض ص ث ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك ة", "ء ظ ط ذ د ز ر و ى");
            case "microsoft": return rowsOf("ض ص ث ق ف غ ع ه خ ح ج د", "ش س ي ب ل ا ت ن م ك ذ", "ء ؤ ر ى ة و ز ظ ط");
            case "pc": return rowsOf("ض ص ث ق ف غ ع ه خ ح ج د", "ش س ي ب ل ا ت ن م ك ط", "ء ؤ ر ى ة و ز ظ ذ");
            case "arabic2": return rowsOf("ض ص ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك", "ظ ط ذ د ز ر و ة ث");
            default: return null;
        }
    }

    static List<List<String>> rowsOf(String... rows) {
        List<List<String>> l = new ArrayList<>();
        for (String r : rows) l.add(new ArrayList<>(Arrays.asList(sp(r))));
        return l;
    }

    /** True when the Arabic keys follow the computer order (Shift symbols first on long press, ذ before 1). */
    static boolean pcOrder(Cfg c) {
        if (!"ar".equals(c.lang)) return false;
        if ("pc".equals(c.layoutId)) return true;
        return arabicLayoutRows(c.layoutId) == null && Designs.P_PC.equals(design(c).id);
    }

    /** ذ moves before 1 in the number row (computer order, number row on, «ذ مع الحروف» off). */
    static boolean dhalInNumberRow(Cfg c) {
        return pcOrder(c) && c.page == Key.P_LETTERS && c.numberRow && c.field != F_EMAIL && !c.pcDhalLetters && !emojiTop(c);
    }

    /** Long-press list of an Arabic letter: computer Shift symbol first (computer order), then the usual list. */
    static String[] arabicPop(Cfg c, String s, boolean pc) {
        List<String> l = new ArrayList<>();
        if (pc) { String sh = PC_SHIFT.get(s); if (sh != null) l.add(sh); }
        String p = AR_POP.get(s);
        if (p != null) for (String x : sp(p)) if (c.dateStamps || !x.startsWith("\u0001")) l.add(x);
        return l.isEmpty() ? null : l.toArray(new String[0]);
    }

    static Key arabicKey(Cfg c, String s, float w, boolean pc) {
        Key k = Key.ch(s, w);
        k.pop = arabicPop(c, s, pc);
        if (s.length() == 1 && Character.getType(s.charAt(0)) == Character.NON_SPACING_MARK) k.label = "ـ" + s;
        return k;
    }

    /** Digit indexes shown in the corners of the first letter row, or null. */
    static int[] letterDigitOrder(Cfg c) {
        if (!(c.letterDigits || !c.numberRow || c.topRowEmoji)) return null;
        if (symbolHintsOn(c) && c.numberRow && c.field != F_EMAIL && !emojiTop(c)) return null; // symbols take the first row's corners
        return digitOrder(design(c));
    }

    static Key withDigit(Key k, int index, int[] order, String digits) {
        if (order == null || index >= order.length) return k;
        String d = String.valueOf(digits.charAt(order[index]));
        k.hint = d;
        k.pop = prepend(d, k.pop);
        return k;
    }

    static boolean showNumberRow(Cfg c) { return (c.numberRow && c.field != F_EMAIL) || emojiTop(c); }

    static KLayout letters(Cfg c) {
        KLayout l = new KLayout();
        if (!Langs.arabicScript(c.lang)) return latinLetters(c, l);
        if (!"ar".equals(c.lang)) return otherArabic(c, l);
        Design d = design(c);
        final boolean pc = pcOrder(c);
        final boolean dhal = dhalInNumberRow(c);
        List<List<String>> rows = arabicLayoutRows(c.layoutId);
        if (rows == null) rows = Designs.rowsCopy(d.ar);
        if (rows.isEmpty()) rows.add(new ArrayList<>());
        int n = rows.size();
        float del = (c.smallDelete ? 1f : 1.35f) * d.mod("ar", "delete").w;
        float gap = c.deleteGap;
        float[] rowW = new float[n];
        for (int i = 0; i < n; i++) rowW[i] = 11f;
        rowW[n - 1] = 11f - del - gap;
        Float unit = uniformUnit(d, "ar", rows, rowW);
        final int[] order = letterDigitOrder(c);
        final String digits = mainDigits(c);
        if (showNumberRow(c)) numberRow(l, c, 11f, dhal);
        List<KLayout.Row> letterRows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            List<String> labels = new ArrayList<>(rows.get(i));
            if (dhal) labels.remove("ذ");
            KLayout.Row row = l.row(1f);
            Maker mk = i == 0 ? (s, j) -> withDigit(arabicKey(c, s, 1f, pc), j, order, digits) : (s, j) -> arabicKey(c, s, 1f, pc);
            for (Key k : fitRow(d, "ar", i, labels, rowW[i], unit, mk)) row.add(k);
            if (i == n - 1) {
                if (gap > 0) row.add(Key.spacer(gap));
                row.add(delete(d, "ar", del));
            }
            letterRows.add(row);
        }
        if (symbolHintsOn(c)) symbolHints(letterRows, order != null);
        bottomRow(l, c, 11f, false);
        return l;
    }

    /** Corner symbols of the Arabic letter rows (by place in the row), Samsung-like. Row 1 gets them when it shows no digits. */
    static final String[][] AR_SYMBOLS = {sp("! @ # $ % ^ & * ( ) « »"), sp("- _ = + [ ] { } \\ | ` •"), sp("~ < > / : ; \" ' ، … ٪ ؛")};

    static boolean symbolHintsOn(Cfg c) { return c.symbolHints && "ar".equals(c.lang) && !c.iosLayout && c.page == Key.P_LETTERS && !pcOrder(c); }

    /** Puts a symbol in the corner of each letter (not on keys with their own long-press list, merged letters or added keys) and
     *  first on its long press. */
    static void symbolHints(List<KLayout.Row> rows, boolean firstHasDigits) {
        for (int r = firstHasDigits ? 1 : 0; r < rows.size() && r < AR_SYMBOLS.length; r++) {
            String[] sym = AR_SYMBOLS[r];
            int j = 0;
            for (Key k : rows.get(r).keys) {
                if (k.type != Key.CHAR || k.added) continue;
                int at = j++;
                if (at >= sym.length || k.hint != null || k.customPop) continue;
                k.hint = sym[at];
                k.pop = prepend(sym[at], k.pop);
            }
        }
    }

    /** Per-key heights: a row grows to its tallest key; shorter keys are drawn at their share of the row (hFrac). */
    static void keyHeights(KLayout l) {
        for (int i = 0; i < l.rows.size(); i++) {
            KLayout.Row r = l.rows.get(i);
            int max = 0;
            boolean any = false;
            for (Key k : r.keys) { if (k.type == Key.SPACER) continue; max = Math.max(max, k.hPct); if (k.hPct != 100) any = true; }
            if (!any) continue;
            max = Math.max(100, max);
            if (max > 100) {
                KLayout.Row nr = new KLayout.Row(r.weight * max / 100f);
                nr.numberRow = r.numberRow;
                nr.keys.addAll(r.keys);
                l.rows.set(i, nr);
            }
            for (Key k : r.keys) k.hFrac = Math.max(0.2f, Math.min(1f, k.hPct / (float) max));
        }
    }

    // ---------------------------------------------------------------- Persian / Urdu / Kurdish
    static String[][] otherArabicRows(String lang) {
        switch (lang) {
            case "fa": return new String[][]{sp("ض ص ث ق ف غ ع ه خ ح ج چ"), sp("ش س ی ب ل ا ت ن م ک گ"), sp("ظ ط ژ ز ر ذ د پ و")};
            case "ur": return new String[][]{sp("ق و ع ر ت ے ء ی ہ پ"), sp("ا س د ف گ ھ ج ک ل"), sp("ز ش چ ط ب ن م")};
            default: return new String[][]{sp("ق و ە ر ت ی ئ ح ۆ پ"), sp("ا س ش د ف گ ھ ژ ک ل"), sp("ز خ ج چ ڤ ب ن م")}; // ckb
        }
    }

    static final Map<String, String> FA_POP = new HashMap<>(), CKB_POP = new HashMap<>();
    static {
        String[] f = {"ی", "ي ئ ى", "ک", "ك", "ه", "ة ۀ ھ", "ا", "آ أ إ ء", "و", "ؤ", "ت", "ة", "ل", "لا", "ز", "ژ", "ج", "چ", "ب", "پ", "گ", "ك"};
        for (int i = 0; i < f.length; i += 2) FA_POP.put(f[i], f[i + 1]);
        String[] k = {"ر", "ڕ", "ی", "ێ ي ى", "ل", "ڵ", "ئ", "ع ء", "ح", "ع", "خ", "غ", "ە", "ه ە", "ک", "ك ق", "ز", "ض ظ ذ", "س", "ص ث",
                "ت", "ط ث", "ۆ", "ۆ ؤ", "ا", "آ أ إ"};
        for (int i = 0; i < k.length; i += 2) CKB_POP.put(k[i], k[i + 1]);
    }

    static KLayout otherArabic(Cfg c, KLayout l) {
        Design d = design(c);
        String[][] r = otherArabicRows(c.lang);
        List<String> r1 = Arrays.asList(r[0]), r2 = Arrays.asList(r[1]), r3 = Arrays.asList(r[2]);
        boolean fa = "fa".equals(c.lang);
        float zw = fa ? 1.5f : 0f;
        float gap = c.deleteGap;
        float del = c.smallDelete ? 1f : 1.35f;
        float max = Math.max(r1.size(), Math.max(r2.size(), r3.size() + zw + gap + del));
        float spare = (max - (r3.size() + zw + gap + del)) / 2f;
        if (!c.smallDelete) del += Math.max(0f, spare);
        float delW = del * d.mod(c.lang, "delete").w;
        Map<String, String> pops = fa ? FA_POP : "ckb".equals(c.lang) ? CKB_POP : new HashMap<>();
        final int[] order = letterDigitOrder(c);
        final String digits = mainDigits(c);
        if (showNumberRow(c)) numberRow(l, c, max, false);
        Maker mk = (s, i) -> { Key k = Key.ch(s, 1f); String p = pops.get(s); k.pop = p == null ? null : sp(p); return k; };
        KLayout.Row a = l.row(1f);
        for (Key k : fitRow(d, c.lang, 0, r1, r1.size(), null, (s, i) -> withDigit(mk.make(s, i), i, order, digits))) a.add(k);
        KLayout.Row b = l.row(1f);
        for (Key k : fitRow(d, c.lang, 1, r2, r2.size(), null, mk)) b.add(k);
        KLayout.Row e = l.row(1f);
        if (spare > 0.001f) e.add(Key.spacer(spare));
        for (Key k : fitRow(d, c.lang, 2, r3, Math.max(1f, r3.size() - (delW - del)), null, mk)) e.add(k);
        if (fa) { Key z = Key.ch("نیم", zw).out("\u200C"); z.id = "fa:zwnj"; e.add(z); }
        if (gap > 0) e.add(Key.spacer(gap));
        e.add(delete(d, c.lang, delW));
        if (spare > 0.001f && c.smallDelete) e.add(Key.spacer(spare));
        bottomRow(l, c, max, false);
        return l;
    }

    // ================================================================== Latin letters
    static final Map<String, String> EN_POP = new HashMap<>();
    static {
        String[] p = {"e", "è é ê ë ē €", "u", "ù ú û ü ū", "i", "ì í î ï ī", "o", "ò ó ô ö õ ø œ", "y", "ý ÿ", "t", "þ", "r", "ř",
                "a", "à á â ä æ ã å ā", "s", "ß ś š §", "d", "ð", "g", "ğ", "l", "ł", "z", "ž ź ż", "c", "ç ć č ©", "n", "ñ ń"};
        for (int i = 0; i < p.length; i += 2) EN_POP.put(p[i], p[i + 1]);
    }

    /** Letter rows and long-press lists of the other languages (code → rows | lists "a=à â;e=é"), alternative orders. */
    static final Map<String, String[]> LANG_ROWS = new HashMap<>();
    static {
        LANG_ROWS.put("fr", new String[]{"a z e r t y u i o p", "q s d f g h j k l m", "w x c v b n '", "a=à â æ á ä ã å;e=é è ê ë ē €;i=î ï ì í;o=ô œ ö ò ó õ ø;u=ù û ü ú ū;c=ç ć č ©;y=ÿ ý;n=ñ;s=ß §;'=’ ‘ « »"});
        LANG_ROWS.put("de", new String[]{"q w e r t z u i o p ü", "a s d f g h j k l ö ä", "y x c v b n m", "a=à á â æ ã å ā;o=ò ó ô õ ø œ ō;u=ù ú û ū;s=ß ś š §;e=é è ê ë ė €;i=î ï í ì;n=ñ ń;c=ç ć č ©;z=ž ź ż"});
        LANG_ROWS.put("tr", new String[]{"q w e r t y u ı o p ğ ü", "a s d f g h j k l ş i", "z x c v b n m ö ç", "a=â;i=î;u=û;o=ô;e=€;s=ś š;c=ć č ©;g=ğ"});
        LANG_ROWS.put("es", new String[]{"q w e r t y u i o p", "a s d f g h j k l ñ", "z x c v b n m", "a=á à â ä ã å ª;e=é è ê ë €;i=í ì î ï;o=ó ò ô ö õ º;u=ú ü ù û;n=ñ;c=ç ©"});
        LANG_ROWS.put("pt", new String[]{"q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m", "a=ã á à â ä å ª;e=é ê è ë €;i=í ì î ï;o=õ ó ô ò ö º;u=ú ü ù û;c=ç ©;n=ñ"});
        LANG_ROWS.put("it", new String[]{"q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m", "a=à á â;e=è é ê ë €;i=ì í î;o=ò ó ô;u=ù ú û;c=ç ©"});
        LANG_ROWS.put("ro", new String[]{"q w e r t y u i o p ă î", "a s d f g h j k l ș ț â", "z x c v b n m", "a=ă â;i=î;s=ș;t=ț;e=€"});
        LANG_ROWS.put("sv", new String[]{"q w e r t y u i o p å", "a s d f g h j k l ö ä", "z x c v b n m", "a=à á â æ ã ā;o=ò ó ô õ ø œ;u=ü ú ù û;e=é è ê ë €;i=í ì î ï;ö=ø;ä=æ;s=ß ś š §;n=ñ ń;c=ç č ©;z=ž"});
        LANG_ROWS.put("hr", new String[]{"q w e r t z u i o p š đ", "a s d f g h j k l č ć ž", "y x c v b n m", "a=à á â ä;e=é è ê ë €;i=í ì î;o=ó ò ô ö;u=ú ù û ü;s=ś ß;c=ç;z=ź ż;d=dž;l=lj;n=nj ñ"});
        LANG_ROWS.put("id", new String[]{"q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m", null});
        LANG_ROWS.put("ms", new String[]{"q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m", null});
        LANG_ROWS.put("ku", new String[]{"q w e r t y u i o p ê", "a s d f g h j k l ş î", "z x c v b n m ç û", "e=ê é;i=î í;u=û ú;s=ş;c=ç;a=â"});
        LANG_ROWS.put("ru", new String[]{"й ц у к е н г ш щ з х", "ф ы в а п р о л д ж э", "я ч с м и т ь б ю", "е=ё;ь=ъ;и=й"});
        LANG_ROWS.put("bn", new String[]{"ঙ য ড প ট চ জ হ গ ড়", "ৃ ু ি া ্ ব ক ত দ", "ো ে র ন স ম ল", "ঙ=ং ঁ;য=য় ্য;ড=ঢ;প=ফ;ট=ঠ;চ=ছ;জ=ঝ;হ=ঞ ঃ;গ=ঘ;ড়=ঢ়;ৃ=ঋ;ু=ূ উ ঊ;ি=ী ই ঈ;া=অ আ;্=ৎ ্য ্র;ব=ভ;ক=খ ক্ষ;ত=থ ৎ;দ=ধ;ো=ৌ ও ঔ;ে=ৈ এ ঐ;র=্র;ন=ণ;স=শ ষ;ম=ং"});
        LANG_ROWS.put("my", new String[]{"ဆ တ န မ အ ပ က င သ စ ဟ", "ေ ျ ိ ် ါ ့ ြ ု ူ း", "ဖ ထ ခ လ ဘ ည ာ ၊ ။", "ဆ=ဈ;တ=ဝ ဋ;န=ဣ;မ=ဤ ဍ;အ=ဧ ဪ;ပ=ဗ;က=ဥ ဦ;သ=ဿ ဩ;စ=ဏ;ဟ=ဠ ၏;ျ=ှ;ိ=ီ;်=္;ါ=ွ;့=ံ;ြ=ဲ;ု=ဒ;ူ=ဓ;း=ဂ;ဖ=ဇ;ထ=ဌ;ခ=ဃ;လ=ဉ;ဘ=ယ;ည=ဎ;ာ=ရ;။=၍ ၌ ၎"});
    }

    static List<List<String>> latinLayoutRows(String lang, String id) {
        if (id == null) id = "";
        if ("en".equals(lang)) {
            switch (id) {
                case "azerty": return rowsOf("a z e r t y u i o p", "q s d f g h j k l m", "w x c v b n");
                case "qwertz": return rowsOf("q w e r t z u i o p", "a s d f g h j k l", "y x c v b n m");
                case "colemak": return rowsOf("q w f p g j l u y", "a r s t d h n e i o", "z x c v b k m");
                default: return null;
            }
        }
        if ("qwerty".equals(id)) {
            if ("fr".equals(lang)) return rowsOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m '");
            if ("de".equals(lang)) return rowsOf("q w e r t y u i o p ü", "a s d f g h j k l ö ä", "z x c v b n m");
            if ("hr".equals(lang)) return rowsOf("q w e r t y u i o p š đ", "a s d f g h j k l č ć ž", "z x c v b n m");
        }
        if ("f".equals(id) && "tr".equals(lang)) return rowsOf("f g ğ ı o d r n h p q w", "u i e a ü t k m l y ş x", "j ö v c ç z s b");
        String[] r = LANG_ROWS.get(lang);
        if (r != null) return rowsOf(r[0], r[1], r[2]);
        return rowsOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m");
    }

    /** Long-press list of a letter in a language (its own list, or the English accents). */
    static String langPop(String lang, String s) {
        String[] r = LANG_ROWS.get(lang);
        if (r != null && r[3] != null) {
            for (String e : r[3].split(";")) { int i = e.indexOf('='); if (i > 0 && e.substring(0, i).equals(s)) return e.substring(i + 1); }
            if (!"id".equals(lang) && !"ms".equals(lang)) return null;
        }
        return EN_POP.get(s);
    }

    static Key latinKey(String s, boolean up) { return latinKey("en", s, up); }

    static Key latinKey(String lang, String s, boolean up) {
        Key k = Key.ch(up ? s.toUpperCase(Locale.ROOT) : s, 1f);
        String p = langPop(lang, s);
        if (p != null) {
            String[] a = sp(p);
            if (up) for (int i = 0; i < a.length; i++) a[i] = a[i].toUpperCase(Locale.ROOT);
            k.pop = a;
        }
        return k;
    }

    /** English: the design's English rows (or a chosen order): rows of 10 / 9 / shift + letters + delete; bottom row of 11. */
    static KLayout english(Cfg c, KLayout l) {
        Design d = design(c);
        List<List<String>> rows = latinLayoutRows("en", c.layoutId);
        if (rows == null) rows = Designs.rowsCopy(d.en);
        boolean ios = c.iosLayout;
        float gap = ios ? 0f : c.deleteGap;
        float del = (!c.smallDelete || ios ? 1.5f : 1f) * (ios ? 1f : d.mod("en", "delete").w);
        float[] rowW = {10f, 9f, (1.5f - del) + (7 - gap)};
        Float unit = uniformUnit(d, "en", rows, rowW);
        final int[] order = letterDigitOrder(c);
        final String digits = mainDigits(c);
        final boolean up = c.upper;
        if (showNumberRow(c)) numberRow(l, c, 10f, false);
        KLayout.Row a = l.row(1f);
        for (Key k : fitRow(d, "en", 0, rows.get(0), rowW[0], unit, (s, i) -> withDigit(latinKey(s, up), i, order, digits))) a.add(k);
        KLayout.Row b = l.row(1f);
        b.add(Key.spacer(0.5f));
        for (Key k : fitRow(d, "en", 1, rows.get(1), rowW[1], unit, (s, i) -> latinKey(s, up))) b.add(k);
        b.add(Key.spacer(0.5f));
        KLayout.Row e = l.row(1f);
        List<Key> r3 = fitRow(d, "en", 2, rows.get(2), rowW[2], unit, (s, i) -> latinKey(s, up));
        if (ios) {
            e.add(Key.fn(Key.SHIFT, "", 1.25f));
            e.add(Key.spacer(0.25f));
            List<Key> letters = new ArrayList<>();
            for (Key k : r3) if (k.type != Key.SPACER) letters.add(k);
            for (Key k : letters) e.add(k);
            e.add(Key.spacer(0.25f));
            e.add(delete(d, "en", 1.25f));
        } else {
            e.add(Key.fn(Key.SHIFT, "", 1.5f));
            for (Key k : r3) e.add(k);
            if (gap > 0) e.add(Key.spacer(gap));
            e.add(delete(d, "en", del));
        }
        bottomRow(l, c, ios ? 10f : 11f, false);
        return l;
    }

    /** Other Latin / Cyrillic languages: their own rows; shift and delete share the spare width. */
    static KLayout latinLetters(Cfg c, KLayout l) {
        if ("en".equals(c.lang)) return english(c, l);
        Design d = design(c);
        List<List<String>> rows = latinLayoutRows(c.lang, c.layoutId);
        if (rows == null) rows = rowsOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m");
        boolean ios = c.iosLayout;
        float gap = ios ? 0f : c.deleteGap;
        List<String> r1 = rows.get(0), r2 = rows.get(1), r3 = rows.get(2);
        float max = Math.max(r1.size(), Math.max(r2.size(), r3.size() + (ios ? 3 : 2)));
        float shiftW = Math.max(1f, Math.min(1.5f, (max - r3.size()) / 2f));
        float spare = Math.max(0f, ((max - r3.size()) - 2f * shiftW) / 2f);
        float del = (!c.smallDelete || ios ? shiftW : 1f) * (ios ? 1f : d.mod(c.lang, "delete").w);
        final int[] order = letterDigitOrder(c);
        final String digits = mainDigits(c);
        final boolean up = c.upper;
        if (showNumberRow(c)) numberRow(l, c, max, false);
        KLayout.Row a = l.row(1f);
        for (Key k : fitRow(d, c.lang, 0, r1, r1.size(), null, (s, i) -> withDigit(latinKey(c.lang, s, up), i, order, digits))) a.add(k);
        KLayout.Row b = l.row(1f);
        for (Key k : fitRow(d, c.lang, 1, r2, r2.size(), null, (s, i) -> latinKey(c.lang, s, up))) b.add(k);
        KLayout.Row e = l.row(1f);
        e.add(Key.fn(Key.SHIFT, "", shiftW));
        if (spare > 0.001f) e.add(Key.spacer(spare));
        float lw = Math.max(1f, (shiftW - del) + (r3.size() - gap));
        for (Key k : fitRow(d, c.lang, 2, r3, lw, null, (s, i) -> latinKey(c.lang, s, up))) e.add(k);
        if (gap > 0) e.add(Key.spacer(gap));
        if (spare > 0.001f) e.add(Key.spacer(spare));
        e.add(delete(d, c.lang, del));
        bottomRow(l, c, ios ? max : max * 1.1f, false);
        return l;
    }

    // ================================================================== bottom row
    static final class Slot { final String name; Key key; Slot(String n, Key k) { name = n; key = k; } }

    /** Third key of the bottom row: globe or emoji. */
    static Key thirdKey(Cfg c, float w) { return c.globe ? Key.fn(Key.GLOBE, "", w) : Key.fn(Key.EMOJI, "", w); }

    static Key modeKey(Cfg c, boolean toLetters, float w) {
        boolean arabic = Langs.arabicScript(c.lang);
        String label = toLetters ? Langs.lettersLabel(c.lang) : (c.iosLayout && !arabic ? "123" : "?123");
        return Key.fn(Key.MODE, label, w).target(toLetters ? Key.P_LETTERS : Key.P_SYM1);
    }

    static String periodChar(Cfg c) { return "ur".equals(c.lang) ? "۔" : "."; }

    static Key tashkeelKey(float w) {
        Key t = Key.fn(Key.TASHKEEL, "ـَ", w);
        t.pop = sp(MARKS);
        return t;
    }

    /** Bottom row following the design: slot order, hidden slots (their width goes to the space bar), another text on a slot,
     *  added keys (taken from the space bar, at least 1.5), widths (the space bar takes the difference; changing its width shares
     *  the rest among the other keys). total = row width in units; toLetters = symbol / tashkeel pages. */
    static void bottomRow(KLayout l, Cfg c, float total, boolean toLetters) {
        KLayout.Row row = l.row(1f);
        boolean arabic = Langs.arabicScript(c.lang);
        boolean back = toLetters || c.page == Key.P_TASHKEEL;
        Design d = design(c);
        if (c.iosLayout) {
            float f = total / 10f;
            Key enter = Key.fn(Key.ENTER, "", 2.5f * f);
            if (c.field == F_EMAIL) {
                float h = 1.25f * f;
                finishBottom(row, c, new ArrayList<>(Arrays.asList(modeKey(c, back, h), thirdKey(c, h), Key.fn(Key.SPACE, "", 3f * f),
                        Key.ch("@", h).pop("@gmail.com", "@hotmail.com", "@outlook.com", "@yahoo.com", "@icloud.com"),
                        Key.ch(".", h).pop(".com", ".net", ".org", ".sa", ".io", "-", "_"), scaled(enter, 2f * f))), f);
                return;
            }
            if (c.field == F_URL && !arabic) {
                finishBottom(row, c, new ArrayList<>(Arrays.asList(modeKey(c, back, 1.25f * f), thirdKey(c, 1.25f * f), Key.ch("/", f),
                        Key.fn(Key.SPACE, "", 2.5f * f), Key.ch(".", f), Key.ch(".com", 1.5f * f).pop(".net", ".org", ".sa", ".io", ".me"),
                        scaled(enter, 1.5f * f))), f);
                return;
            }
            List<Slot> slots = new ArrayList<>();
            slots.add(new Slot("mode", modeKey(c, back, 1.25f * f)));
            slots.add(new Slot("third", thirdKey(c, 1.25f * f)));
            if (arabic && (c.tashkeelKey || d.tashkeel) && "ar".equals(c.lang) && !back) {
                slots.add(new Slot("space", Key.fn(Key.SPACE, "", 3.25f * f)));
                slots.add(new Slot("period", Key.ch(periodChar(c), f).pop(join(".".equals(periodChar(c)) ? null : ".", "؟ ! : ؛ \" ' - ( ) / … ٪"))));
                slots.add(new Slot("tashkeel", tashkeelKey(f)));
                slots.add(new Slot("enter", scaled(enter, 2.25f * f)));
            } else if (arabic && !back) {
                slots.add(new Slot("space", Key.fn(Key.SPACE, "", 4.25f * f)));
                List<String> pp = new ArrayList<>();
                if (!".".equals(periodChar(c))) pp.add(".");
                pp.add("؟"); pp.add("!");
                pp.addAll(Arrays.asList(sp(MARKS)));
                pp.add("\u061C");
                slots.add(new Slot("period", Key.ch(periodChar(c), f).pop(pp.toArray(new String[0]))));
                slots.add(new Slot("enter", scaled(enter, 2.25f * f)));
            } else {
                slots.add(new Slot("space", Key.fn(Key.SPACE, "", 5f * f)));
                slots.add(new Slot("enter", enter));
            }
            finishBottom(row, c, designBottom(c, d, slots), f);
            return;
        }
        float s = total / 11f;
        Key enter = Key.fn(Key.ENTER, "", 1.75f * s);
        if (c.field == F_EMAIL) {
            finishBottom(row, c, new ArrayList<>(Arrays.asList(modeKey(c, back, 1.25f * s), thirdKey(c, 1.25f * s), Key.fn(Key.SPACE, "", 3f * s),
                    Key.ch("@", 1.25f * s).pop("@gmail.com", "@hotmail.com", "@outlook.com", "@yahoo.com", "@icloud.com"),
                    Key.ch(".", 1.25f * s).pop(".com", ".net", ".org", ".sa", ".io", "-", "_"), scaled(enter, 2f * s))), s);
            return;
        }
        KeyMod commaMod = d.mod("sym", "comma"), periodMod = d.mod("sym", "period");
        Key comma;
        if (c.field == F_URL && arabic) comma = Key.ch("،", 1f).pop("/", ",", "؛");
        else if (c.field == F_URL) comma = Key.ch("/", 1f);
        else if (commaMod.popup != null) { comma = Key.ch(arabic ? "،" : ",", 1f); comma.pop = arr(commaMod.popup); }
        else if (arabic) { comma = Key.ch("،", 1f).pop(",", "؛"); comma.hintSmiley = true; }
        else { comma = Key.ch(",", 1f); comma.hintSmiley = true; }
        Key period;
        if (c.field == F_URL) period = Key.ch(".", 1f).pop(".com", ".net", ".org", ".sa", ".io", "-", "_");
        else if (periodMod.popup != null) { period = Key.ch(arabic ? periodChar(c) : ".", 1f); period.pop = arr(periodMod.popup); }
        else if (arabic) period = Key.ch(periodChar(c), 1f).pop(join(".".equals(periodChar(c)) ? null : ".", "؟ ! : ؛ \" ' - ( ) / … ٪"));
        else period = Key.ch(".", 1f).pop(sp("? ! , ' \" : ; - ( ) / … %"));
        boolean tk = (c.tashkeelKey || d.tashkeel) && "ar".equals(c.lang) && !back;
        List<Slot> slots = new ArrayList<>();
        slots.add(new Slot("mode", modeKey(c, back, 1.5f)));
        slots.add(new Slot("comma", comma));
        slots.add(new Slot("third", thirdKey(c, 1f)));
        slots.add(new Slot("space", Key.fn(Key.SPACE, "", tk ? 3.75f : 4.75f)));
        slots.add(new Slot("period", period));
        if (tk) slots.add(new Slot("tashkeel", tashkeelKey(1f)));
        slots.add(new Slot("enter", enter));
        if (s != 1f) for (Slot sl : slots) if (sl.key != enter) sl.key.w *= s;
        finishBottom(row, c, designBottom(c, d, slots), s);
    }

    /** The design's bottom-row rules, in the original order of steps. */
    static List<Key> designBottom(Cfg c, Design d, List<Slot> slots) {
        String part = d.bottomPart(c.lang);
        float total = 0;
        for (Slot s : slots) total += s.key.w;
        for (Slot s : slots) {
            KeyMod m = d.mod(part, s.name);
            if (Designs.BOTTOM_OPTIONAL.contains(s.name)) s.key = withMod(s.key, m, part + ":" + s.name);
            else {
                s.key.id = part + ":" + s.name;
                s.key.lng = m.lng;
                s.key.color = m.bg != null ? m.bg : 0;
                s.key.fg = m.fg != null ? m.fg : 0;
                s.key.hPct = m.hgt;
                s.key.tPct = m.ts;
                if ("space".equals(s.name) && m.text != null) s.key.label = m.text;
            }
        }
        float freed = 0;
        List<Slot> kept = new ArrayList<>();
        for (Slot s : slots) {
            // the default order hides the emoji key, but a globe key the user turned on stays
            boolean keepGlobe = "third".equals(s.name) && s.key.type == Key.GLOBE && Designs.P_MIDAD.equals(d.id);
            if (!Designs.BOTTOM_FIXED.contains(s.name) && d.mod(part, s.name).hidden && !keepGlobe) freed += s.key.w;
            else kept.add(s);
        }
        final List<String> order = d.bottomOrder(part);
        kept.sort((a, b) -> Integer.compare(Designs.idx(order, a.name), Designs.idx(order, b.name)));
        if (freed > 0) for (Slot s : kept) if ("space".equals(s.name)) s.key.w += freed;
        List<Added> adds = new ArrayList<>();
        for (Added a : d.added) if (part.equals(a.part)) adds.add(a);
        List<Slot> seq;
        if (adds.isEmpty()) seq = kept;
        else {
            seq = new ArrayList<>();
            float addW = 0;
            for (Added a : adds) addW += a.w;
            List<String> names = new ArrayList<>();
            for (Slot s : kept) names.add(s.name);
            // a key added after a slot this page lacks (the tashkeel key on the symbol pages…) goes after the slot before it
            Map<Added, String> anchor = new HashMap<>();
            for (Added a : adds) {
                String at = a.after;
                if (at != null && !names.contains(at) && order.contains(at)) {
                    String prev = null;
                    for (int i = order.indexOf(at) - 1; i >= 0 && prev == null; i--) if (names.contains(order.get(i))) prev = order.get(i);
                    at = prev;
                }
                anchor.put(a, at);
            }
            for (Added a : adds) if (anchor.get(a) == null) seq.add(new Slot("+:" + a.id, addedKey(a, 1f)));
            for (Slot s : kept) {
                seq.add(s);
                for (Added a : adds) if (s.name.equals(anchor.get(a))) seq.add(new Slot("+:" + a.id, addedKey(a, 1f)));
            }
            for (Added a : adds) { String at = anchor.get(a); if (at != null && !names.contains(at)) seq.add(new Slot("+:" + a.id, addedKey(a, 1f))); }
            for (Slot s : seq) if ("space".equals(s.name)) s.key.w = Math.max(1.5f, s.key.w - addW);
        }
        boolean any = false;
        for (Slot s : seq) if (!s.name.startsWith("+:") && d.mod(part, s.name).w != 1f) any = true;
        List<Key> out = new ArrayList<>();
        if (!any) { for (Slot s : seq) out.add(s.key); return out; }
        float[] w = new float[seq.size()];
        int spi = -1;
        for (int i = 0; i < seq.size(); i++) {
            Slot s = seq.get(i);
            float f = s.name.startsWith("+:") ? 1f : d.mod(part, s.name).w;
            w[i] = f * s.key.w;
            if ("space".equals(s.name)) spi = i;
        }
        if (spi < 0) {
            float v = 0;
            for (float x : w) v += x;
            for (int i = 0; i < seq.size(); i++) out.add(scaled(seq.get(i).key, w[i] * total / v));
            return out;
        }
        float others = 0;
        for (int i = 0; i < w.length; i++) if (i != spi) others += w[i];
        if (d.mod(part, "space").w == 1f) w[spi] = total - others;
        w[spi] = Math.max(0.15f * total, Math.min(total - (seq.size() - 1) * 0.4f, w[spi]));
        float rest = total - w[spi];
        if (others > 0) for (int i = 0; i < w.length; i++) if (i != spi) w[i] = rest / others * w[i];
        for (int i = 0; i < seq.size(); i++) out.add(scaled(seq.get(i).key, w[i]));
        return out;
    }

    /** Emoji key off: its width goes to the space bar (or Enter); emoji beside the globe when asked. */
    static void finishBottom(KLayout.Row row, Cfg c, List<Key> keys, float s) {
        List<Key> l = new ArrayList<>(keys);
        if (!c.emojiKey) {
            Key emo = null;
            for (Key k : l) if (k.type == Key.EMOJI) emo = k;
            if (emo != null) {
                Key target = null;
                for (Key k : l) if (k.type == Key.SPACE) target = k;
                if (target == null) for (Key k : l) if (k.type == Key.ENTER) target = k;
                l.remove(emo);
                if (target != null) target.w += emo.w;
            }
        }
        if (c.emojiWithGlobe && c.globe && c.emojiKey) {
            int gi = -1;
            for (int i = 0; i < l.size(); i++) if (l.get(i).type == Key.GLOBE) gi = i;
            Key space = null;
            for (Key k : l) if (k.type == Key.SPACE) space = k;
            if (gi >= 0 && space != null && space.w >= 2.5f * s) {
                space.w -= 1f * s;
                Key e = Key.fn(Key.EMOJI, "", 1f * s);
                e.id = "bottom:emoji";
                l.add(gi + 1, e);
            }
        }
        for (Key k : l) row.add(k);
    }

    static Key space(Cfg c, float w) { return Key.fn(Key.SPACE, "", w); }

    // ================================================================== symbols (the design's symbol rows)
    static final Map<String, String> SYM_POP = new HashMap<>();
    static {
        String[] p = {"@", "@gmail.com @hotmail.com @outlook.com @yahoo.com @icloud.com", "#", "№", "$", Key.RIYAL + " ر.ع. د.إ ﷼ ₺ € £ ¥ ₹ ¢ ₪",
                "-", "– — ·", "+", "±", "(", "< { [", ")", "> } ]", "/", "\\", "*", "☪ ‡ ★", "\"", "“ ” „ « »", "'", "‘ ’ ‚ ‹ ›",
                "!", "¡", "?", "¿ ؟", "^", "↑ ↓ ← →", "°", "′ ″", "=", "≠ ≈ ∞", "%", "‰ ٪"};
        for (int i = 0; i < p.length; i += 2) SYM_POP.put(p[i], p[i + 1]);
    }

    /** One symbol row of the design (hidden symbols removed, the others widen); ; and ? are Arabic in Arabic. */
    static List<Key> symRow(Cfg c, List<String> labels, int rowIdx) {
        Design d = design(c);
        boolean ar = Langs.arabicScript(c.lang);
        List<String> shown = new ArrayList<>();
        for (String s : labels) if (!d.mod("sym", s).hidden) shown.add(s);
        float f = shown.isEmpty() ? 1f : (float) labels.size() / shown.size();
        List<Key> keys = new ArrayList<>();
        for (String s : shown) {
            KeyMod m = d.mod("sym", s);
            Key k;
            if (ar && ";".equals(s)) k = Key.ch("؛", 1f).pop(";");
            else if (ar && "?".equals(s)) k = Key.ch("؟", 1f).pop("?", "¿");
            else { k = Key.ch(s, 1f); String p = SYM_POP.get(s); k.pop = p == null ? null : sp(p); }
            if (m.popup != null) k.pop = arr(m.popup);
            k = withMod(k, m, "sym:" + s);
            k.w = f;
            keys.add(k);
        }
        return insertAdded(d, "sym", rowIdx, shown, keys, 1f);
    }

    /** Digits row of the symbols page (the other digits, superscripts and fractions on long press). */
    static List<Key> symDigits(Cfg c) {
        String main = mainDigits(c), alt = altDigits(c);
        List<Key> l = new ArrayList<>();
        for (int idx : digitOrder(design(c))) {
            char west = WEST.charAt(idx);
            Key k = Key.ch(String.valueOf(main.charAt(idx)), 1f);
            k.pop = join(String.valueOf(alt.charAt(idx)), fractions(west));
            k.id = "n" + west;
            l.add(k);
        }
        return l;
    }

    static String fractions(char d) {
        switch (d) {
            case '1': return "¹ ½ ⅓ ¼ ⅛";
            case '2': return "² ⅔";
            case '3': return "³ ¾ ⅜";
            case '4': return "⁴";
            case '0': return "ⁿ ∅";
            default: return "";
        }
    }

    static KLayout symPage(Cfg c, List<List<Key>> rows) {
        KLayout l = new KLayout();
        for (List<Key> r : rows) { KLayout.Row row = l.row(1f); for (Key k : r) row.add(k); }
        bottomRow(l, c, 11f, true);
        return l;
    }

    /** ?123: digits · the design's first symbol row · =\< + second row + delete. */
    static KLayout sym1(Cfg c) {
        Design d = design(c);
        List<List<Key>> rows = new ArrayList<>();
        rows.add(symDigits(c));
        rows.add(symRow(c, d.sym.get(0), 0));
        List<Key> r3 = new ArrayList<>();
        r3.add(Key.fn(Key.MODE, "=\\<", 1.5f).target(Key.P_SYM2));
        r3.addAll(symRow(c, d.sym.get(1), 1));
        r3.add(delete(d, "sym", 1.5f));
        rows.add(r3);
        return symPage(c, rows);
    }

    /** =\<: the design's rows 3 and 4 · ?123 + fifth row + delete. */
    static KLayout sym2(Cfg c) {
        Design d = design(c);
        List<List<Key>> rows = new ArrayList<>();
        rows.add(symRow(c, d.sym.get(2), 2));
        rows.add(symRow(c, d.sym.get(3), 3));
        List<Key> r3 = new ArrayList<>();
        r3.add(Key.fn(Key.MODE, "?123", 1.5f).target(Key.P_SYM1));
        r3.addAll(symRow(c, d.sym.get(4), 4));
        r3.add(delete(d, "sym", 1.5f));
        rows.add(r3);
        return symPage(c, rows);
    }

    /** iPhone-style symbol pages (iPhone layout on). */
    static KLayout iosSym(Cfg c, boolean second) {
        KLayout l = new KLayout();
        boolean arabic = Langs.arabicScript(c.lang);
        KLayout.Row r1 = l.row(1f);
        if (second) {
            r1.add(Key.ch("["), Key.ch("]"), Key.ch("{"), Key.ch("}"), Key.ch("#").pop("№"), Key.ch("%").pop("‰", "٪"), Key.ch("^"),
                    Key.ch("*").pop("☪", "‡", "★"), Key.ch("+").pop("±"), Key.ch("=").pop("≠", "≈", "∞"));
        } else for (Key k : symDigits(c)) r1.add(k);
        KLayout.Row r2 = l.row(1f);
        if (second) {
            r2.add(Key.ch("_"), Key.ch("\\"), Key.ch("|"), Key.ch("~"), Key.ch("<").pop("≤", "«"), Key.ch(">").pop("≥", "»"),
                    Key.ch("€").pop(Key.RIYAL, "﷼", "₺", "₹", "¢", "₪"), Key.ch("£"), Key.ch("¥"),
                    Key.ch("•").pop("·", "°", "√", "π", "÷", "×", "§", "∆", "©", "®", "™", "✓"));
        } else {
            r2.add(Key.ch("-").pop("–", "—", "·"), Key.ch("/").pop("\\"), Key.ch(":"));
            if (arabic) r2.add(Key.ch("؛").pop(";")); else r2.add(Key.ch(";"));
            r2.add(Key.ch("(").pop("<", "{", "["), Key.ch(")").pop(">", "}", "]"),
                    Key.ch("$").pop(Key.RIYAL, "ر.ع.", "د.إ", "﷼", "₺", "€", "£", "¥", "₹", "¢", "₪"),
                    Key.ch("&"), Key.ch("@").pop("@gmail.com", "@hotmail.com", "@outlook.com", "@yahoo.com", "@icloud.com"),
                    Key.ch("\"").pop("“", "”", "„", "«", "»"));
        }
        KLayout.Row r3 = l.row(1f);
        r3.add(second ? Key.fn(Key.MODE, mainDigits(c).substring(0, 3), 1.5f).target(Key.P_SYM1) : Key.fn(Key.MODE, "#+=", 1.5f).target(Key.P_SYM2));
        r3.add(Key.ch(".", 1.4f).pop("…"));
        Key cm = Key.ch(arabic ? "،" : ",", 1.4f);
        if (arabic) cm.pop = new String[]{","};
        r3.add(cm);
        r3.add(Key.ch(arabic ? "؟" : "?", 1.4f).pop(arabic ? new String[]{"?", "¿"} : new String[]{"¿", "؟"}));
        r3.add(Key.ch("!", 1.4f).pop("¡"));
        r3.add(Key.ch("'", 1.4f).pop("‘", "’", "‚", "‹", "›"));
        r3.add(Key.fn(Key.DEL, "", 1.5f));
        bottomRow(l, c, 10f, true);
        return l;
    }

    // ================================================================== row heights, extra rows, long-press hints
    /** The design's row heights (number row, rows 1–3, bottom row), each a percentage of its usual height. */
    static void rowHeights(KLayout l, Design d) {
        if (d.rowH == null || d.rowH.size() < 5) return;
        boolean same = true;
        for (int v : d.rowH) if (v != 100) same = false;
        if (same) return;
        int n = l.rows.size();
        int letter = 0;
        for (int i = 0; i < n; i++) {
            KLayout.Row r = l.rows.get(i);
            int idx;
            if (i == n - 1) idx = 4;
            else if (r.numberRow) idx = 0;
            else idx = Math.min(3, 1 + letter++);
            KLayout.Row nr = new KLayout.Row(r.weight * d.rowH.get(idx) / 100f);
            nr.numberRow = r.numberRow;
            nr.keys.addAll(r.keys);
            l.rows.set(i, nr);
        }
    }

    /** Extra rows above («top») and under («under») the letters, made of keys the user put there. */
    static void extraRows(KLayout l, Cfg c) {
        Design d = design(c);
        if (d.xrows.isEmpty()) return;
        float units = l.units();
        for (String where : new String[]{"top", "under"}) {
            Integer h = d.xrows.get(where);
            if (h == null) continue;
            List<Key> keys = new ArrayList<>();
            for (Added a : d.added) if (where.equals(a.part)) keys.add(addedKey(a, 1f));
            if (keys.isEmpty()) continue;
            float s = sum(keys);
            if (s > units) for (Key k : keys) k.w = k.w * units / s;
            KLayout.Row r = new KLayout.Row(h / 100f);
            r.keys.addAll(keys);
            if ("top".equals(where)) l.rows.add(0, r);
            else l.rows.add(l.rows.size() - 1, r);
        }
    }

    /** «أول ما في الضغط المطوّل يظهر على الزر»: keys with their own long-press list show its first item in the corner. */
    static void popupHints(KLayout l) {
        for (KLayout.Row r : l.rows) for (Key k : r.keys) {
            if (k.type != Key.CHAR || k.hint != null || k.pop == null || !(k.added || k.customPop)) continue;
            for (String p : k.pop) if (p != null && !p.startsWith("\u0001") && !p.equals(k.out)) { k.hint = p; break; }
        }
    }

    // ================================================================== tashkeel page
    /** Harakat page: 10 marks + tatweel / shadda pairs + ء أ إ آ ٱ / Arabic punctuation + delete. */
    static KLayout tashkeel(Cfg c) {
        KLayout l = new KLayout();
        KLayout.Row r1 = l.row(1f);
        for (String s : sp("َ ً ُ ٌ ِ ٍ ّ ْ ٰ ٓ")) r1.add(mark(s));
        r1.add(Key.ch("ـ").pop("ــ", "ــــ", "ــــــــ", "ـــــــــــــــــــــــ"));
        KLayout.Row r2 = l.row(1f);
        for (String s : sp("َّ ًّ ُّ ٌّ ِّ ٍّ")) r2.add(mark(s));
        r2.add(Key.ch("ء").pop("ٔ", "ٕ"));
        for (String s : sp("أ إ آ ٱ")) r2.add(Key.ch(s));
        KLayout.Row r3 = l.row(1f);
        for (String s : sp("؟ ! ، ؛ « » ( ) : ﷺ")) r3.add(Key.ch(s));
        r3.add(Key.fn(Key.DEL, "", 1f));
        bottomRow(l, c, 11f, true);
        return l;
    }

    static Key mark(String s) { Key k = Key.ch(s, 1f); k.label = "ـ" + s; return k; }

    // ================================================================== numpad / phone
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

    /** «لوحة الأرقام» opened by a key: calculator-style 4 × 3 digits with ⌫ . ↵ and a fixed «أبج» back to the letters.
     *  1 2 3 ⌫ / 4 5 6 . / 7 8 9 ↵ / أبج 0 ، مسافة */
    static KLayout calcPad(Cfg c) {
        KLayout l = new KLayout();
        Design d = design(c);
        String own = Langs.digits(c.lang, c.arDigits);
        boolean arabic = Langs.arabicScript(c.lang);
        KLayout.Row r1 = l.row(1.05f);
        r1.add(numKey('1', own), numKey('2', own), numKey('3', own), delete(d, "numpad", 1f));
        KLayout.Row r2 = l.row(1.05f);
        r2.add(numKey('4', own), numKey('5', own), numKey('6', own), Key.ch(".").pop("٫", ",", "-", "+"));
        KLayout.Row r3 = l.row(1.05f);
        r3.add(numKey('7', own), numKey('8', own), numKey('9', own), Key.fn(Key.ENTER, "", 1f));
        KLayout.Row r4 = l.row(1.05f);
        Key back = modeKey(c, true, 1f);
        back.id = "numpad:letters";
        Key comma = arabic ? Key.ch("،").pop(",", "؛", ":", "/") : Key.ch(",").pop("،", ";", ":", "/");
        Key space = Key.fn(Key.SPACE, "", 1f);
        space.id = "numpad:space";
        r4.add(back, numKey('0', own), comma, space);
        return l;
    }

    /** Symbol pages opened by a key («الرموز»): two rows of symbols each, «‹ رجوع» · page n / N · «التالي ›» · ⌫,
     *  then «أبج» · space · ↵. */
    static final String[][] SYMS = {
            {"! @ # $ % ^ & *", "( ) - _ = + / ?"},
            {"[ ] { } < > \\ |", "~ ` ' \" : ; , …"},
            {"€ £ ¥ ¢ ° • % §", "© ® ™ ✓ ÷ × π √"}};

    static Key symKey(Cfg c, String s) {
        boolean ar = Langs.arabicScript(c.lang);
        Key k;
        if (ar && ";".equals(s)) k = Key.ch("؛").pop(";");
        else if (ar && "?".equals(s)) k = Key.ch("؟").pop("?", "¿");
        else if (ar && ",".equals(s)) k = Key.ch("،").pop(",");
        else { k = Key.ch(s); String p = SYM_POP.get(s); k.pop = p == null ? null : sp(p); }
        k.id = "syms:" + s;
        return k;
    }

    static KLayout symsPage(Cfg c, int idx) {
        int n = Key.SYM_PAGES;
        idx = Math.max(0, Math.min(n - 1, idx));
        KLayout l = new KLayout();
        Design d = design(c);
        for (String r : SYMS[idx]) {
            KLayout.Row row = l.row(1f);
            for (String s : sp(r)) row.add(symKey(c, s));
        }
        KLayout.Row nav = l.row(1f);
        Key prev = Key.fn(Key.MODE, "‹ رجوع", 2f).target(Key.P_SYMS + (idx + n - 1) % n);
        prev.id = "syms:prev";
        Key ind = Key.fn(Key.ACTION, (idx + 1) + " / " + n, 2f);
        ind.action = "noop";
        ind.id = "syms:page";
        Key next = Key.fn(Key.MODE, "التالي ›", 2f).target(Key.P_SYMS + (idx + 1) % n);
        next.id = "syms:next";
        nav.add(prev, ind, next, delete(d, "syms", 2f));
        KLayout.Row bottom = l.row(1f);
        Key back = modeKey(c, true, 2f);
        back.id = "syms:letters";
        Key space = Key.fn(Key.SPACE, "", 4f);
        space.id = "syms:space";
        Key enter = Key.fn(Key.ENTER, "", 2f);
        enter.id = "syms:enter";
        bottom.add(back, space, enter);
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
