package ly.emad.midad.kb;

import android.graphics.RectF;

/** One key of a layout plus its geometry and drawing cache. Owner: kb. */
public final class Key {
    public static final int CHAR = 0, SHIFT = 1, DEL = 2, ENTER = 3, SPACE = 4, MODE = 5, EMOJI = 6, GLOBE = 7, DIGITS = 8,
            TASHKEEL = 9, LANG = 10, SPACER = 11, ACTION = 12;
    /** Pages (targets of MODE keys). */
    public static final int P_LETTERS = 0, P_SYM1 = 1, P_SYM2 = 2, P_NUM = 3, P_PHONE = 4, P_TASHKEEL = 5;
    /** Calculator-style number pad opened by a key («لوحة الأرقام»), and the symbol pages opened by a key («الرموز»):
     *  P_SYMS, P_SYMS + 1, … (SYM_PAGES pages, «‹ رجوع» / «التالي ›» move between them). */
    public static final int P_NUMPAD = 6, P_SYMS = 7, SYM_PAGES = 3;
    static final String[] PAGE_NAMES = {"letters", "symbols", "symbols2", "numbers", "phone", "tashkeel", "numpad"};

    /** Page name written to state.tsv for tests: letters, symbols, symbols2, numbers, phone, tashkeel, numpad, syms1, syms2, … */
    public static String pageName(int p) {
        if (p >= P_SYMS && p < P_SYMS + SYM_PAGES) return "syms" + (p - P_SYMS + 1);
        return PAGE_NAMES[Math.max(0, Math.min(PAGE_NAMES.length - 1, p))];
    }

    public static boolean symsPage(int p) { return p >= P_SYMS && p < P_SYMS + SYM_PAGES; }
    /** Special popup / output items. */
    public static final String STAMP_DATE = "\u0001date", STAMP_HIJRI = "\u0001hijri", STAMP_TIME = "\u0001time", RIYAL = "\u20C1";

    public int type;
    public String label;      // what is drawn
    public String out;        // what is typed (CHAR)
    public String hint;       // corner hint
    public String[] pop;      // long-press alternates (first = pre-selected)
    public float w = 1f;      // width in units
    public int target;        // MODE page target
    public String id;         // stable id for designs (lang:label or fn name)
    public int color;         // per-key colour override from a design (0 = none)
    public boolean hintSmiley;// comma key: small smiley in the corner
    public int fg;            // per-key content colour from a design (0 = theme)
    public String action;     // ACTION: command id (see Commands)
    public String lng;        // command run on long press (design), or null
    public String end;        // letter written instead when a word ends with this key (design), or null
    public boolean added;     // a key the user added to the design
    public boolean customPop; // long-press list set in the design
    public boolean mergedHint;// hint is a letter merged into this key
    public int hPct = 100;    // key height in % of its row (design); a row grows to its tallest key
    public int tPct = 100;    // text size in % (design)
    public float hFrac = 1f;  // drawn height / row height (set by Layouts from hPct)

    // geometry (px, KeyView coordinates)
    public final RectF slot = new RectF();
    public final RectF vis = new RectF();
    public int row, col;

    // drawing cache
    public float textSize, baseY, scaleX = 1f, hintSize;
    public String drawLabel;
    public boolean bold;
    public int icon = -1;
    public float iconSize;

    // press animation
    public float press, pressFrom;
    public long pressT;
    public boolean down;

    Key(int type, String label, float w) { this.type = type; this.label = label; this.out = label; this.w = w; }

    static Key ch(String s) { return new Key(CHAR, s, 1f); }
    static Key ch(String s, float w) { return new Key(CHAR, s, w); }
    static Key fn(int type, String label, float w) { return new Key(type, label, w); }
    static Key spacer(float w) { return new Key(SPACER, "", w); }

    Key pop(String... p) { this.pop = p; return this; }
    Key hint(String h) { this.hint = h; return this; }
    Key out(String o) { this.out = o; return this; }
    Key target(int t) { this.target = t; return this; }

    public boolean isChar() { return type == CHAR; }
    public boolean isFn() { return type != CHAR && type != SPACE && type != SPACER; }

    /** Name written to keys.tsv for tests. */
    public String testName() {
        switch (type) {
            case SPACE: return "مسافة";
            case DEL: return "حذف";
            case ENTER: return "إدخال";
            case GLOBE: case LANG: return "تبديل اللغة";
            case SHIFT: return "شفت";
            case EMOJI: return "إيموجي";
            case MODE:
                if (target == P_LETTERS) return "الحروف";
                if (target == P_NUMPAD) return "لوحة الأرقام";
                if (symsPage(target)) return label != null && (label.startsWith("‹") || label.endsWith("›")) ? label : "صفحات الرموز";
                return "الرموز";
            case DIGITS: return "تبديل الأرقام";
            case TASHKEEL: return "التشكيل";
            case ACTION: return label;
            default: return label;
        }
    }

    Key copy() {
        Key k = new Key(type, label, w);
        k.out = out; k.hint = hint; k.pop = pop; k.target = target; k.id = id; k.color = color; k.hintSmiley = hintSmiley;
        k.fg = fg; k.action = action; k.lng = lng; k.end = end; k.added = added; k.customPop = customPop; k.mergedHint = mergedHint;
        k.hPct = hPct; k.tPct = tPct; k.hFrac = hFrac;
        return k;
    }
}
