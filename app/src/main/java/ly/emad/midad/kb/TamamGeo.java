package ly.emad.midad.kb;

/** 3.1.4 his words «المسافة بين الاحرف وحجم الاحرف نفس هذا بضبط … سميه ثيم تمام»: the theme «تمام» copies the Tamam
 *  keyboard's sizes, measured on his screenshot of it on his phone (1080 px wide, Dec 24). All in pixels of that 1080 px
 *  screen, so they scale with the keyboard's width on any phone. Only the sizes and colours: his own key order, corner symbols
 *  and keys stay his. */
public final class TamamGeo {
    private TamamGeo() { }

    public static final float W = 1080f;
    /** Key 96 wide with 11 between keys; 10 from the screen's sides. */
    public static final float KEY_W = 96f, GAP = 11f, SIDE = 10f;
    /** Every row 128 tall (the number row too) with 22 between rows: 150 a row. */
    public static final float KEY_H = 128f, PITCH = 150f;
    /** Corners 6, a 3 px shadow under each key. */
    public static final float RADIUS = 6f, SHADOW = 3f;
    /** The letter (a digit is 45 px tall): font 63; corner symbol font 27, its right edge 10 in, its top 3 down. */
    public static final float FONT = 63f, HINT = 27f, HINT_RIGHT = 10f, HINT_TOP = 3f;

    public static final int BG = 0xFFD1D4D9, KEY = 0xFFFDFDFF, FN_KEY = 0xFFABAFBA, TEXT = 0xFF000000, HINT_COL = 0xFF666A6B,
            SHADOW_COL = 0xFF898A8E, PRESSED = 0xFFC3C6CC;

    /** Pixels for a keyboard width (a value measured on his 1080 px screen). */
    public static float px(float v, float width) { return v * width / W; }
}
