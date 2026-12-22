package ly.emad.midad.kb;

/** Pure row geometry (no Android calls, unit-tested).
 *  A row is as tall as its tallest key (max KeyDef.h × base key height); every key fills the row's height. Keys share the width by
 *  their units: unit width = width / max(10, units of the row), so a row of fewer than 10 units keeps 10-unit keys and is centred. */
public final class KbGeom {
    private KbGeom() { }

    /** Height of each row in px: max(h) × base, × scale. */
    public static float[] rowHeights(float[][] heights, float base, float scale) {
        float[] out = new float[heights.length];
        for (int r = 0; r < heights.length; r++) {
            float m = 0;
            for (float h : heights[r]) m = Math.max(m, h);
            if (m <= 0) m = 1f;
            out[r] = m * base * scale;
        }
        return out;
    }

    /** Sum of the row heights. */
    public static float total(float[] rowH) {
        float s = 0;
        for (float h : rowH) s += h;
        return s;
    }

    /**
     * Rectangles {left, top, right, bottom} of every key, row by row (keys left to right in design order).
     * @param units  widths in units, per row
     * @param rowH   row heights (see {@link #rowHeights})
     * @param width  drawing width
     * @param padX   side padding
     * @param top    y of the first row
     */
    public static float[][][] layout(float[][] units, float[] rowH, float width, float padX, float top) {
        float[][][] out = new float[units.length][][];
        float y = top;
        float avail = Math.max(1f, width - 2 * padX);
        for (int r = 0; r < units.length; r++) {
            float sum = 0;
            for (float u : units[r]) sum += Math.max(0f, u);
            float unitW = avail / Math.max(10f, sum);
            float x = padX + (avail - sum * unitW) / 2f;
            out[r] = new float[units[r].length][];
            for (int i = 0; i < units[r].length; i++) {
                float w = Math.max(0f, units[r][i]) * unitW;
                out[r][i] = new float[]{x, y, x + w, y + rowH[r]};
                x += w;
            }
            y += rowH[r];
        }
        return out;
    }

    /** Index of the rectangle that contains (x, y), else the nearest one (distance to its edge); -1 when there are none. */
    public static int nearest(float[][] rects, float x, float y) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < rects.length; i++) {
            float[] r = rects[i];
            if (r == null) continue;
            float dx = x < r[0] ? r[0] - x : (x > r[2] ? x - r[2] : 0);
            float dy = y < r[1] ? r[1] - y : (y > r[3] ? y - r[3] : 0);
            double d = dx * (double) dx + dy * (double) dy;
            if (d < bd) { bd = d; best = i; if (d == 0) break; }
        }
        return best;
    }

    /** Lens: whole steps for a horizontal finger movement dx from the base point, one step per stepPx (truncated toward 0). */
    public static int steps(float dx, float stepPx) {
        if (stepPx <= 0) return 0;
        return (int) (dx / stepPx);
    }

    /** Space swipe: is |dx| beyond 1.2 unit (key) widths? */
    public static boolean isSwipe(float dx, float unitW) {
        return Math.abs(dx) > 1.2f * unitW;
    }

    /** Duration of an animation for a speed % (100 = base ms; 200 = twice as fast). */
    public static int duration(int baseMs, int speedPct) {
        int s = Math.max(1, speedPct);
        return Math.round(baseMs * 100f / s);
    }
}
