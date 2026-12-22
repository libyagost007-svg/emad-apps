package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.Dict;

/** Gesture (glide) typing decoder: candidate words from the dictionary whose letters lie along the path, ranked by shape
 *  distance and frequency. Pure Java. Owner: kb. */
public final class Glide {
    private Glide() { }

    static final int N = 40;

    /** Returns up to max words, best first. Coordinates in KeyView content px; unit = key width px. */
    public static List<String> decode(Key[] keys, float[] xs, float[] ys, int n, Dict dict, boolean arabic, float unit, int max) {
        List<String> out = new ArrayList<>();
        if (dict == null || n < 2 || keys.length == 0) return out;
        Map<Character, Key> map = new HashMap<>();
        for (Key k : keys) {
            String l = k.out != null ? k.out : k.label;
            if (l == null || l.length() != 1) continue;
            map.put(Character.toLowerCase(l.charAt(0)), k);
        }
        if (arabic) {
            alias(map, 'أ', 'ا'); alias(map, 'إ', 'ا'); alias(map, 'آ', 'ا'); alias(map, 'ٱ', 'ا');
            alias(map, 'ئ', 'ي'); alias(map, 'ؤ', 'و'); alias(map, 'ة', 'ه'); alias(map, 'ى', 'ي'); alias(map, 'ء', 'ا');
        }
        // resample the user path
        float[] px = new float[N], py = new float[N];
        resample(xs, ys, n, px, py);
        float radius = 1.25f * unit;
        // start / end candidate keys
        List<Character> starts = near(map, xs[0], ys[0], radius);
        List<Character> ends = near(map, xs[n - 1], ys[n - 1], radius);
        if (starts.isEmpty()) return out;
        float pathLen = length(xs, ys, n);
        final int CAP = 60;
        String[] best = new String[CAP];
        double[] bestS = new double[CAP];
        int bc = 0;
        float[] ix = new float[64], iy = new float[64];
        float[] rx = new float[N], ry = new float[N];
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        List<String> pool = new ArrayList<>();
        for (char sc : starts) {
            List<String> prefixes = new ArrayList<>();
            prefixes.add(String.valueOf(sc));
            if (arabic && sc == 'ا') { prefixes.add("أ"); prefixes.add("إ"); prefixes.add("آ"); }
            if (arabic && sc == 'ي') prefixes.add("ئ");
            for (String pre : prefixes) {
                int i = dict.lowerBound(pre);
                int scanned = 0;
                for (; i < dict.size() && scanned < 12000; i++, scanned++) {
                    String w = dict.word(i);
                    if (!w.startsWith(pre)) break;
                    pool.add(w);
                }
            }
        }
        for (Map.Entry<String, Integer> e : dict.userWords()) pool.add(e.getKey());
        for (String w : pool) {
            if (w.length() < 2 || w.indexOf('\u0640') >= 0 || !seen.add(w)) continue;
            int m = keyPath(w, map, ix, iy);
            if (m < 1) continue;
            char last = lastKeyChar(w, map);
            if (!ends.contains(last)) continue;
            if (!alongPath(ix, iy, m, xs, ys, n, radius)) continue;
            // ideal path length should be comparable to the drawn path
            float il = length(ix, iy, m);
            if (il > pathLen * 1.8f + unit || il < pathLen * 0.35f - unit) continue;
            resample(ix, iy, m, rx, ry);
            double dist = 0;
            for (int k = 0; k < N; k++) dist += Math.hypot(rx[k] - px[k], ry[k] - py[k]);
            dist /= N * unit;
            int f = dict.frequency(w);
            double lenPen = Math.abs(il - pathLen) / unit;
            double score = -dist * 6.0 - lenPen * 1.1 + Math.log(1 + f) * 0.5;
            // keep top CAP
            if (bc < CAP) { best[bc] = w; bestS[bc] = score; bc++; }
            else {
                int worst = 0;
                for (int k = 1; k < CAP; k++) if (bestS[k] < bestS[worst]) worst = k;
                if (score > bestS[worst]) { best[worst] = w; bestS[worst] = score; }
            }
        }
        // sort
        for (int a = 0; a < bc; a++) for (int b = a + 1; b < bc; b++) if (bestS[b] > bestS[a]) {
            double t = bestS[a]; bestS[a] = bestS[b]; bestS[b] = t;
            String s = best[a]; best[a] = best[b]; best[b] = s;
        }
        for (int a = 0; a < bc && out.size() < max; a++) out.add(best[a]);
        return out;
    }

    private static void alias(Map<Character, Key> m, char from, char to) { if (!m.containsKey(from) && m.containsKey(to)) m.put(from, m.get(to)); }

    private static List<Character> near(Map<Character, Key> map, float x, float y, float r) {
        List<Character> l = new ArrayList<>();
        Character bestC = null;
        float bd = Float.MAX_VALUE;
        for (Map.Entry<Character, Key> e : map.entrySet()) {
            float dd = (float) Math.hypot(e.getValue().vis.centerX() - x, e.getValue().vis.centerY() - y);
            if (dd < r) l.add(e.getKey());
            if (dd < bd) { bd = dd; bestC = e.getKey(); }
        }
        if (l.isEmpty() && bestC != null) l.add(bestC);
        return l;
    }

    private static char lastKeyChar(String w, Map<Character, Key> map) {
        for (int i = w.length() - 1; i >= 0; i--) {
            char c = Character.toLowerCase(w.charAt(i));
            Key k = map.get(c);
            if (k != null) {
                String l = k.out != null ? k.out : k.label;
                return Character.toLowerCase(l.charAt(0));
            }
        }
        return 0;
    }

    /** Key centres of w (consecutive repeats collapsed); returns count or -1 when a letter has no key. */
    private static int keyPath(String w, Map<Character, Key> map, float[] x, float[] y) {
        int m = 0;
        Key prev = null;
        for (int i = 0; i < w.length(); i++) {
            char c = Character.toLowerCase(w.charAt(i));
            if (c >= 0x064B && c <= 0x0652 || c == 0x0640) continue;
            Key k = map.get(c);
            if (k == null) return -1;
            if (k == prev) continue;
            if (m >= x.length) return -1;
            x[m] = k.vis.centerX(); y[m] = k.vis.centerY(); m++;
            prev = k;
        }
        return m;
    }

    /** Every key of the word must be passed near, in order. */
    private static boolean alongPath(float[] ix, float[] iy, int m, float[] xs, float[] ys, int n, float r) {
        int j = 0;
        float r2 = r * r;
        for (int i = 0; i < m; i++) {
            boolean found = false;
            for (; j < n; j++) {
                float dx = xs[j] - ix[i], dy = ys[j] - iy[i];
                if (dx * dx + dy * dy <= r2) { found = true; break; }
            }
            if (!found) return false;
        }
        return true;
    }

    static float length(float[] x, float[] y, int n) {
        float l = 0;
        for (int i = 1; i < n; i++) l += (float) Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
        return l;
    }

    static void resample(float[] x, float[] y, int n, float[] ox, float[] oy) {
        int outN = ox.length;
        if (n == 1) { for (int i = 0; i < outN; i++) { ox[i] = x[0]; oy[i] = y[0]; } return; }
        float total = length(x, y, n);
        if (total <= 0) { for (int i = 0; i < outN; i++) { ox[i] = x[0]; oy[i] = y[0]; } return; }
        float step = total / (outN - 1);
        ox[0] = x[0]; oy[0] = y[0];
        int k = 1;
        float acc = 0;
        float cx = x[0], cy = y[0];
        int i = 1;
        while (i < n && k < outN) {
            float seg = (float) Math.hypot(x[i] - cx, y[i] - cy);
            if (acc + seg >= step && seg > 0) {
                float t = (step - acc) / seg;
                cx = cx + t * (x[i] - cx);
                cy = cy + t * (y[i] - cy);
                ox[k] = cx; oy[k] = cy; k++;
                acc = 0;
            } else {
                acc += seg;
                cx = x[i]; cy = y[i];
                i++;
            }
        }
        while (k < outN) { ox[k] = x[n - 1]; oy[k] = y[n - 1]; k++; }
    }
}
