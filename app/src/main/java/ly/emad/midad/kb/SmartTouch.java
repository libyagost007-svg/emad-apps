package ly.emad.midad.kb;

import java.util.function.Predicate;

/** 3.1.6 «اللمس الذكي» (his picture: «ضغطة بين حرفين تختار الحرف اللي يكمل كلمة»). Android-free, tested on the JVM.
 *  <ul>
 *  <li>{@link #neighbour}: a tap in the outer band of a key (a quarter of its width at the sides, a fifth of its height above
 *      and below) that is also close to another key has that key as its second choice.</li>
 *  <li>{@link #choose}: the second choice wins only when the word with the tapped letter starts no known word and the word
 *      with the second choice does. The first letter of a word therefore never changes, and a known word is never touched.</li>
 *  </ul> */
public final class SmartTouch {
    private SmartTouch() { }

    static final float SIDE = 0.25f, TOPBOT = 0.20f, NEAR = 0.30f;

    /** The other key the tap at (x, y) on key could have meant, or -1. rects: {left, top, right, bottom} per key (null =
     *  skip); letter[i] says whether key i types a letter. */
    public static int neighbour(float[][] rects, boolean[] letter, int key, float x, float y) {
        if (key < 0 || key >= rects.length || rects[key] == null || !letter[key]) return -1;
        float[] r = rects[key];
        float w = r[2] - r[0], h = r[3] - r[1];
        if (w <= 0 || h <= 0) return -1;
        float fx = (x - r[0]) / w, fy = (y - r[1]) / h;
        boolean edge = fx < SIDE || fx > 1 - SIDE || fy < TOPBOT || fy > 1 - TOPBOT;
        if (!edge) return -1;
        int best = -1;
        double bd = Double.MAX_VALUE, lim = NEAR * w;
        for (int i = 0; i < rects.length; i++) {
            float[] q = rects[i];
            if (i == key || q == null || !letter[i]) continue;
            float dx = x < q[0] ? q[0] - x : (x > q[2] ? x - q[2] : 0);
            float dy = y < q[1] ? q[1] - y : (y > q[3] ? y - q[3] : 0);
            double d = Math.sqrt(dx * (double) dx + dy * (double) dy);
            if (d < bd) { bd = d; best = i; }
        }
        return bd <= lim ? best : -1;
    }

    /** The letter to type: tapped, or alt when (word + tapped) starts no known word and (word + alt) does. word is the part of
     *  the word already before the cursor; known answers "does a known word start with this?". */
    public static String choose(String word, String tapped, String alt, Predicate<String> known) {
        if (alt == null || tapped == null || word == null || word.isEmpty() || known == null) return tapped;
        if (tapped.equals(alt) || !isLetter(tapped) || !isLetter(alt)) return tapped;
        if (known.test(word + tapped)) return tapped;
        return known.test(word + alt) ? alt : tapped;
    }

    /** Fields where it may work: plain text only, never passwords, numbers, phone, dates, e-mail or web addresses, and never
     *  where the app asked for no suggestions. */
    public static boolean fieldAllows(int inputType) {
        int cls = inputType & 0x0000000f, var = inputType & 0x00000ff0;
        if (cls != 0x1) return false;                                   // TYPE_CLASS_TEXT only
        if ((inputType & 0x00080000) != 0) return false;                // TYPE_TEXT_FLAG_NO_SUGGESTIONS
        switch (var) {
            case 0x80: case 0x90: case 0xe0:                            // passwords (plain, visible, web)
            case 0x20: case 0xd0:                                       // e-mail, web e-mail
            case 0x10:                                                  // web address
                return false;
            default:
                return true;
        }
    }

    static boolean isLetter(String s) {
        return s.codePointCount(0, s.length()) == 1 && Character.isLetter(s.codePointAt(0));
    }
}
