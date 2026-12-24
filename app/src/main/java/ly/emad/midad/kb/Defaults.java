package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The built-in design «مِداد (الافتراضي)»: the layout of his screenshot.
 *  numrow 1..0 · ar rows ض ص ق ف غ ع ه خ ح ج / ش س ي ب ل ا ت ن م ك / ظ ط ذ د ز ر و ة ث ⌫ (corner symbols as on his phone) ·
 *  ar bottom ?123 · ّ (tashkeel) · ـ (tatweel) · - · space · . · ؟ · ↵ · en QWERTY · three symbol pages with ‹ › and «أبج» · 4×3 number pad. */
public final class Defaults {
    private Defaults() { }

    static final String[] AR1 = {"ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"};
    static final String[] AR1H = {"!", "@", "#", "$", "%", "^", "&", "*", "(", ")"};
    static final String[] AR2 = {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك"};
    static final String[] AR2H = {"-", "_", "=", "+", "[", "]", "{", "}", "\\", "|"};
    static final String[] AR3 = {"ظ", "ط", "ذ", "د", "ز", "ر", "و", "ة", "ث"};
    static final String[] AR3H = {"~", "<", ">", "/", ":", ";", "\"", "'", "،"};

    public static Design design() {
        Design d = new Design();
        d.name = "مِداد (الافتراضي)";
        // number row
        List<KeyDef> nr = new ArrayList<>();
        String[] ind = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠"};
        for (int i = 0; i < 10; i++) { KeyDef k = ch(d, String.valueOf((i + 1) % 10)); k.pops.add(ind[i]); nr.add(k); }
        d.rows("numrow").add(nr);
        // Arabic
        d.rows("ar").add(letters(d, AR1, AR1H));
        d.rows("ar").add(letters(d, AR2, AR2H));
        List<KeyDef> r3 = letters(d, AR3, AR3H);
        r3.add(cmd(d, Cmd.DELETE, 1.25f));
        d.rows("ar").add(r3);
        KeyDef alef = byOut(d, "ar", "ا"); alef.pops.addAll(Arrays.asList("أ", "إ", "آ", "ء", "ٱ"));
        byOut(d, "ar", "و").pops.add("ؤ");
        byOut(d, "ar", "ي").pops.addAll(Arrays.asList("ى", "ئ"));
        byOut(d, "ar", "ه").pops.add("ة");
        byOut(d, "ar", "ك").pops.add("گ");
        List<KeyDef> b = new ArrayList<>();
        KeyDef mode = cmd(d, Cmd.SYMBOLS, 1.25f); mode.label = "?123"; mode.longCmd = Cmd.NUMPAD; b.add(mode);
        KeyDef tsh = cmd(d, Cmd.TASHKEEL, 1f); b.add(tsh);
        // the tatweel key (3.1) takes the last id, so every key of 3.0 keeps its id (per-key reset finds its original by id)
        // 3.1.3 his words «نبيه هوا المد»: «ـ» is the key touching the space, «-» sits next to the tashkeel key
        KeyDef tat = new KeyDef(); tat.cmd = Cmd.TATWEEL;
        KeyDef dash = ch(d, "-"); dash.pops.addAll(Arrays.asList("_", "–", "—", "ـ")); b.add(dash);
        b.add(tat);
        KeyDef sp = cmd(d, Cmd.SPACE, 3f); b.add(sp);
        KeyDef dot = ch(d, "."); dot.pops.addAll(Arrays.asList("،", "؛", ":", "…")); b.add(dot);
        KeyDef q = ch(d, "؟"); q.pops.addAll(Arrays.asList("?", "!", "؛", ":")); b.add(q);
        b.add(cmd(d, Cmd.ENTER, 1.5f));
        d.rows("ar").add(b);
        // English
        d.rows("en").add(row(d, "q w e r t y u i o p"));
        List<KeyDef> e2 = row(d, "a s d f g h j k l");
        d.rows("en").add(e2);
        List<KeyDef> e3 = new ArrayList<>();
        e3.add(cmd(d, Cmd.SHIFT, 1.5f));
        e3.addAll(row(d, "z x c v b n m"));
        e3.add(cmd(d, Cmd.DELETE, 1.5f));
        d.rows("en").add(e3);
        List<KeyDef> eb = new ArrayList<>();
        KeyDef em = cmd(d, Cmd.SYMBOLS, 1.25f); em.label = "?123"; em.longCmd = Cmd.NUMPAD; eb.add(em);
        KeyDef comma = ch(d, ","); comma.pops.addAll(Arrays.asList(";", ":")); eb.add(comma);
        eb.add(cmd(d, Cmd.SPACE, 5f));
        KeyDef edot = ch(d, "."); edot.pops.addAll(Arrays.asList("?", "!", "…")); eb.add(edot);
        eb.add(cmd(d, Cmd.ENTER, 1.5f));
        d.rows("en").add(eb);
        // symbols: three pages, ‹ › to move between them, «أبج» always back to letters
        symPage(d, "sym1", "1 2 3 4 5 6 7 8 9 0", "@ # $ _ & - + ( ) /", "* \" ' : ; ! ?", null, "sym2");
        symPage(d, "sym2", "~ ` | • √ π ÷ × ¶ ∆", "£ ¢ € ¥ ^ ° = { } \\", "© ® ™ ✓ [ ] %", "sym1", "sym3");
        symPage(d, "sym3", "، ؛ ؟ « » ٪ ٫ ﷼ … ـ", "١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠", "< > ¿ ¡ § ‰ ′", "sym2", null);
        // number pad 4×3 like a calculator, with ⌫ . ↵ and the fixed «أبج»
        List<List<KeyDef>> np = d.rows("numpad");
        np.add(new ArrayList<>(Arrays.asList(ch(d, "1"), ch(d, "2"), ch(d, "3"), cmd(d, Cmd.DELETE, 1f))));
        np.add(new ArrayList<>(Arrays.asList(ch(d, "4"), ch(d, "5"), ch(d, "6"), ch(d, "."))));
        np.add(new ArrayList<>(Arrays.asList(ch(d, "7"), ch(d, "8"), ch(d, "9"), cmd(d, Cmd.ENTER, 1f))));
        KeyDef back = cmd(d, Cmd.LETTERS, 1f); back.label = "أبج";
        np.add(new ArrayList<>(Arrays.asList(back, ch(d, "0"), ch(d, "،"), cmd(d, Cmd.SPACE, 1f))));
        // 4 keys of 2.5 units fill the width (a row under 10 units would be drawn with 10-unit keys, i.e. 40% wide)
        for (List<KeyDef> r : np) for (KeyDef k : r) k.w = 2.5f;
        tat.id = d.newId();
        return d;
    }

    static void symPage(Design d, String page, String r1, String r2, String r3, String prev, String next) {
        List<List<KeyDef>> p = d.rows(page);
        p.add(row(d, r1));
        p.add(row(d, r2));
        List<KeyDef> r = new ArrayList<>();
        KeyDef pv = cmd(d, prev == null ? Cmd.NEXT : Cmd.PREV, 1.25f);
        // first and middle pages: ‹ goes back (hidden on the first page as «›» to page 2), see Keyboard.pageAfter
        if (prev == null) { pv.cmd = Cmd.NEXT; pv.label = "›"; } else pv.label = "‹";
        r.add(pv);
        r.addAll(row(d, r3));
        if (prev != null && next != null) { KeyDef nx = cmd(d, Cmd.NEXT, 1f); nx.label = "›"; r.add(nx); }
        r.add(cmd(d, Cmd.DELETE, 1.25f));
        p.add(r);
        List<KeyDef> b = new ArrayList<>();
        KeyDef letters = cmd(d, Cmd.LETTERS, 1.25f); letters.label = "أبج"; b.add(letters);
        KeyDef num = cmd(d, Cmd.NUMPAD, 1f); num.label = "123"; b.add(num);
        KeyDef c = ch(d, "،"); c.pops.add(","); b.add(c);
        b.add(cmd(d, Cmd.SPACE, 4f));
        b.add(ch(d, "."));
        b.add(cmd(d, Cmd.ENTER, 1.5f));
        p.add(b);
    }

    static List<KeyDef> letters(Design d, String[] out, String[] hints) {
        List<KeyDef> r = new ArrayList<>();
        for (int i = 0; i < out.length; i++) { KeyDef k = ch(d, out[i]); k.hint = hints[i]; r.add(k); }
        return r;
    }

    static List<KeyDef> row(Design d, String spaced) {
        List<KeyDef> r = new ArrayList<>();
        for (String s : spaced.trim().split("\\s+")) r.add(ch(d, s));
        return r;
    }

    static KeyDef ch(Design d, String out) {
        KeyDef k = new KeyDef();
        k.id = d.newId();
        k.out = out;
        return k;
    }

    static KeyDef cmd(Design d, String cmd, float w) {
        KeyDef k = new KeyDef();
        k.id = d.newId();
        k.cmd = cmd;
        k.w = w;
        return k;
    }

    static KeyDef byOut(Design d, String page, String out) {
        for (List<KeyDef> r : d.rows(page)) for (KeyDef k : r) if (out.equals(k.out)) return k;
        throw new IllegalStateException(out);
    }
}
