package ly.emad.midad.text;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.BeforeClass;
import org.junit.Test;

import ly.emad.midad.kb.SmartTouch;

/** 3.1.6: the error rate with and without «اللمس الذكي», measured on synthetic taps (his request: «قيس»).
 *  Keys as on the phone (1080 px wide: 10 keys of 96 px, 11 px apart; rows 150 px), the Arabic and English letter rows of
 *  مِداد. Each letter of the 3000 most common words of each dictionary is tapped at its key's centre plus a random spread
 *  like fast thumb typing (sd 24% of a key's width across, 16% of its height down). Without: the key under the finger.
 *  With: {@link SmartTouch}. Fixed seed, so the numbers are the same every run. */
public class SmartTouchSimTest {
    static Engine en;
    static final String[][] AR = {{"ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
            {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك"}, {"ظ", "ط", "ذ", "د", "ز", "ر", "و", "ة", "ث"}};
    static final String[][] EN = {"q w e r t y u i o p".split(" "), "a s d f g h j k l".split(" "), "z x c v b n m".split(" ")};
    static final float W = 96, GAP = 11, H = 150, VGAP = 18;

    @BeforeClass public static void load() throws Exception {
        en = new Engine();
        Lex ar = Lex.build(EngineTest.r("dict_ar.txt"), EngineTest.r("dict_ly.txt"));
        Lex e = Lex.build(EngineTest.r("dict_en.txt"), null);
        ar.warm();
        e.warm();
        en.setLists(ar, e);
    }

    static final class Layout {
        final List<float[]> rects = new ArrayList<>();
        final List<String> out = new ArrayList<>();
        final Map<String, Integer> idx = new HashMap<>();
        float[][] arr;
        boolean[] letter;

        Layout(String[][] rows, boolean rtl) {
            for (int r = 0; r < rows.length; r++) {
                String[] row = rows[r];
                float total = row.length * W + (row.length - 1) * GAP, left = (1080 - total) / 2;
                for (int i = 0; i < row.length; i++) {
                    int pos = rtl ? row.length - 1 - i : i;
                    float x0 = left + pos * (W + GAP), y0 = r * H + VGAP / 2;
                    idx.put(row[i], rects.size());
                    rects.add(new float[]{x0, y0, x0 + W, y0 + H - VGAP});
                    out.add(row[i]);
                }
            }
            arr = rects.toArray(new float[0][]);
            letter = new boolean[arr.length];
            java.util.Arrays.fill(letter, true);
        }

        int nearest(float x, float y) {
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < arr.length; i++) {
                float[] q = arr[i];
                float dx = x < q[0] ? q[0] - x : (x > q[2] ? x - q[2] : 0);
                float dy = y < q[1] ? q[1] - y : (y > q[3] ? y - q[3] : 0);
                double d = dx * (double) dx + dy * (double) dy;
                if (d < bd) { bd = d; best = i; }
            }
            return best;
        }
    }

    static List<String> words(String file, Layout l, int n) throws Exception {
        List<String> w = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(EngineTest.r(file))) {
            String line;
            while ((line = r.readLine()) != null && w.size() < n) {
                String word = line.split("\t")[0].trim().toLowerCase();
                if (word.codePointCount(0, word.length()) < 3) continue;
                boolean ok = true;
                for (int i = 0; i < word.length(); i++) if (!l.idx.containsKey(String.valueOf(word.charAt(i)))) { ok = false; break; }
                if (ok) w.add(word);
            }
        }
        return w;
    }

    /** {letter errors without, letter errors with, letters, words wrong without, words wrong with, words, changes, µs per choice}. */
    static long[] run(Layout l, List<String> words, long seed) {
        Random rnd = new Random(seed);
        long e0 = 0, e1 = 0, n = 0, w0 = 0, w1 = 0, changes = 0, nanos = 0, choices = 0, harm = 0;
        for (String word : words) {
            StringBuilder plain = new StringBuilder(), smart = new StringBuilder();
            for (int i = 0; i < word.length(); i++) {
                String want = String.valueOf(word.charAt(i));
                float[] q = l.arr[l.idx.get(want)];
                float x = (float) ((q[0] + q[2]) / 2 + rnd.nextGaussian() * 0.24 * W);
                float y = (float) ((q[1] + q[3]) / 2 + rnd.nextGaussian() * 0.16 * (q[3] - q[1]));
                int k = l.nearest(x, y);
                String tapped = l.out.get(k);
                plain.append(tapped);
                long t = System.nanoTime();
                int a = SmartTouch.neighbour(l.arr, l.letter, k, x, y);
                String pick = a < 0 ? tapped : SmartTouch.choose(smart.toString(), tapped, l.out.get(a), en::knownPrefix);
                nanos += System.nanoTime() - t;
                choices++;
                if (!pick.equals(tapped)) { changes++; if (tapped.equals(want)) harm++; }
                smart.append(pick);
                n++;
                if (!tapped.equals(want)) e0++;
                if (!pick.equals(want)) e1++;
            }
            if (!plain.toString().equals(word)) w0++;
            if (!smart.toString().equals(word)) w1++;
        }
        return new long[]{e0, e1, n, w0, w1, words.size(), changes, nanos / Math.max(1, choices) / 1000, harm};
    }

    static String pct(long a, long b) { return String.format(java.util.Locale.ROOT, "%.2f%%", 100.0 * a / b); }

    private static long[] measure(String name, String[][] rows, boolean rtl, String dict) throws Exception {
        Layout l = new Layout(rows, rtl);
        List<String> ws = words(dict, l, 3000);
        long[] r = run(l, ws, 316);
        System.out.println("smart touch " + name + ": letters wrong " + pct(r[0], r[2]) + " without, " + pct(r[1], r[2])
                + " with; words wrong " + pct(r[3], r[5]) + " without, " + pct(r[4], r[5]) + " with; " + r[6] + " letters changed of "
                + r[2] + " (" + r[8] + " of them were right before); " + r[7] + " µs a choice");
        return r;
    }

    @Test public void arabic() throws Exception {
        long[] r = measure("Arabic", AR, true, "dict_ar.txt");
        assertTrue("Arabic: fewer wrong letters with it", r[1] < r[0]);
        assertTrue("Arabic: fewer wrong words with it", r[4] < r[3]);
        assertTrue("a choice under 1 ms", r[7] < 1000);
    }

    @Test public void english() throws Exception {
        long[] r = measure("English", EN, false, "dict_en.txt");
        assertTrue("English: fewer wrong letters with it", r[1] < r[0]);
        assertTrue("English: fewer wrong words with it", r[4] < r[3]);
        assertTrue("a choice under 1 ms", r[7] < 1000);
    }

    @Test public void rules() {
        java.util.function.Predicate<String> known = en::knownPrefix;
        assertEquals("ب", SmartTouch.choose("", "ب", "ي", known));             // the first letter never changes
        assertEquals("the", "t" + SmartTouch.choose("t", "h", "g", known) + "e");    // «th» is known: kept
        assertEquals("h", SmartTouch.choose("t", "g", "h", s -> s.equals("th")));    // «tg» unknown, «th» known: taken
        assertEquals("g", SmartTouch.choose("t", "g", "h", s -> false));            // neither known: as tapped
        assertEquals("1", SmartTouch.choose("t", "1", "h", s -> s.equals("th")));    // never a digit
    }

    @Test public void geometry() {
        Layout l = new Layout(EN, false);
        float[] q = l.arr[l.idx.get("g")], h = l.arr[l.idx.get("h")];
        float cy = (q[1] + q[3]) / 2;
        assertEquals(-1, SmartTouch.neighbour(l.arr, l.letter, l.idx.get("g"), (q[0] + q[2]) / 2, cy));   // the middle: none
        assertEquals((int) l.idx.get("h"), SmartTouch.neighbour(l.arr, l.letter, l.idx.get("g"), q[2] - 3, cy));   // near h
        assertEquals((int) l.idx.get("f"), SmartTouch.neighbour(l.arr, l.letter, l.idx.get("g"), q[0] + 3, cy));
        boolean[] noH = l.letter.clone();
        noH[l.idx.get("h")] = false;
        assertNotEquals((int) l.idx.get("h"), SmartTouch.neighbour(l.arr, noH, l.idx.get("g"), q[2] - 3, cy));     // a command key never
        assertTrue(h[0] > q[2]);
    }
}
