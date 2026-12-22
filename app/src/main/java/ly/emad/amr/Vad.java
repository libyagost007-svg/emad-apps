package ly.emad.amr;

/** كشف الكلام في الصوت (جافا خالصة): وين يبدا الكلام ووين يخلص، ومستوى الضجة. */
final class Vad {
    private Vad() {}

    static final int FRAME = 480; // 30ms على 16000

    static float rms(float[] a, int from, int n) {
        double s = 0;
        for (int i = from; i < from + n; i++) s += a[i] * a[i];
        return (float) Math.sqrt(s / Math.max(1, n));
    }

    /** مستوى الضجة: أهدى 10% من الإطارات. */
    static float floor(float[] a, int n) {
        int frames = n / FRAME;
        if (frames == 0) return 0f;
        float[] r = new float[frames];
        for (int i = 0; i < frames; i++) r[i] = rms(a, i * FRAME, FRAME);
        java.util.Arrays.sort(r);
        return r[Math.max(0, frames / 10)];
    }

    static float threshold(float floor) { return Math.max(0.006f, floor * 3.2f); }

    /** [بداية، نهاية] الكلام مع هامش 300ms، أو null لو ما فيش كلام (أقل من ربع ثانية صوت). */
    static int[] trim(float[] a, int n) {
        int frames = n / FRAME;
        if (frames == 0) return null;
        float th = threshold(floor(a, n));
        int first = -1, last = -1, voiced = 0;
        float max = 0f;
        for (int i = 0; i < frames; i++) {
            float r = rms(a, i * FRAME, FRAME);
            if (r > max) max = r;
            if (r > th) { if (first < 0) first = i; last = i; voiced++; }
        }
        if (voiced < 8) return max > 0.02f ? new int[]{0, n} : null; // كلام طول الوقت بدون سكتة، أو ما فيش كلام
        int pad = 10; // 300ms
        int s = Math.max(0, (first - pad) * FRAME), e = Math.min(n, (last + 1 + pad) * FRAME);
        return new int[]{s, e};
    }

    /**
     * كلام طويل (مهام كثيرة): نقسموه عند الوقفات لقطع أقصر.
     * كل قطعة ≤ maxLen، ونحاولوا تكون ≤ fastLen (أسرع في المحرك). يرجّع [بداية، نهاية] لكل قطعة.
     */
    static java.util.List<int[]> chunks(float[] a, int from, int to, int fastLen, int maxLen) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        if (to - from <= fastLen) { out.add(new int[]{from, to}); return out; }
        int frames = (to - from) / FRAME;
        float th = threshold(floor(java.util.Arrays.copyOfRange(a, from, to), to - from));
        boolean[] quiet = new boolean[frames];
        for (int i = 0; i < frames; i++) quiet[i] = rms(a, from + i * FRAME, FRAME) <= th;
        // وسط كل وقفة طولها ≥ 300ms نقطة قطع ممكنة
        java.util.List<Integer> cuts = new java.util.ArrayList<>();
        for (int i = 0; i < frames; ) {
            if (!quiet[i]) { i++; continue; }
            int j = i; while (j < frames && quiet[j]) j++;
            if (j - i >= 10 && i > 0 && j < frames) cuts.add(from + ((i + j) / 2) * FRAME);
            i = j;
        }
        int start = from;
        while (to - start > fastLen) {
            int best = -1;
            // أبعد نقطة قطع داخل fastLen، وإلا داخل maxLen
            for (int c : cuts) if (c > start + FRAME * 10 && c - start <= fastLen) best = c;
            if (best < 0) for (int c : cuts) if (c > start + FRAME * 10 && c - start <= maxLen) best = c;
            if (best < 0) { if (to - start <= maxLen) break; best = start + maxLen; }
            out.add(new int[]{start, best});
            start = best;
        }
        out.add(new int[]{start, to});
        return out;
    }
}
