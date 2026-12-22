package ly.emad.midad.kb;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Our own key / bar glyphs, drawn from paths in a 24-unit box. Owner: surface. No allocation while drawing. */
public final class Icons {
    private Icons() { }

    public static final int SHIFT = 0, SHIFT_ON = 1, CAPS = 2, DEL = 3, RETURN = 4, GO = 5, SEARCH = 6, SEND = 7, DONE = 8, PREV = 9,
            GLOBE = 10, EMOJI = 11, MIC = 12, KEYBOARD = 13, GRID = 14, CHEV_L = 15, CHEV_R = 16, FULL = 17, CLOSE = 18, PASTE = 19,
            SMS = 20, UNDO = 21, DATE = 22, HIJRI = 23, CLOCK = 24, RIYAL = 25, HANDLE = 26, CHECK_CIRCLE = 27, DRAG = 28,
            EMOJI_FILL = 29, SELECT_ALL = 30, COPY = 31, PASTE_TO = 32, CUT = 33, CLEAR_ALL = 34, REDO = 35, COUNT = 36;

    /** Stroke width (24-unit box) of the thin rounded key / bar glyphs, like the original's icon set. */
    public static final float STROKE_UNITS = 1.5f;

    private static final Path[] STROKE = new Path[COUNT];
    private static final Path[] FILL = new Path[COUNT];
    private static final Paint SP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint FP = new Paint(Paint.ANTI_ALIAS_FLAG);

    static {
        SP.setStyle(Paint.Style.STROKE);
        SP.setStrokeCap(Paint.Cap.ROUND);
        SP.setStrokeJoin(Paint.Join.ROUND);
        FP.setStyle(Paint.Style.FILL);
        for (int i = 0; i < COUNT; i++) { STROKE[i] = new Path(); FILL[i] = new Path(); }
        Path p;
        // shift arrow (outline / filled / caps lock with a bar under it)
        arrow(STROKE[SHIFT], 19.8f);
        arrow(STROKE[SHIFT_ON], 19.8f); arrow(FILL[SHIFT_ON], 19.8f);
        arrow(STROKE[CAPS], 17.2f); arrow(FILL[CAPS], 17.2f);
        FILL[CAPS].addRoundRect(new RectF(8.5f, 19.5f, 15.5f, 21.0f), 0.75f, 0.75f, Path.Direction.CW);
        // backspace: tag pointing to the start side with a × inside
        p = STROKE[DEL];
        p.moveTo(8.7f, 6.25f); p.lineTo(17.9f, 6.25f); p.quadTo(19.8f, 6.25f, 19.8f, 8.15f); p.lineTo(19.8f, 15.9f);
        p.quadTo(19.8f, 17.8f, 17.9f, 17.8f); p.lineTo(8.7f, 17.8f); p.quadTo(7.95f, 17.8f, 7.55f, 17.2f); p.lineTo(4.9f, 12.65f);
        p.quadTo(4.55f, 12f, 4.9f, 11.4f); p.lineTo(7.55f, 6.85f); p.quadTo(7.95f, 6.25f, 8.7f, 6.25f); p.close();
        p.moveTo(11.55f, 9.75f); p.lineTo(16.05f, 14.25f); p.moveTo(16.05f, 9.75f); p.lineTo(11.55f, 14.25f);
        // return: arrow to the start side with a tail going up at the end side
        p = STROKE[RETURN];
        p.moveTo(19.8f, 7.4f); p.lineTo(19.8f, 10.4f); p.quadTo(19.8f, 12f, 18.2f, 12f); p.lineTo(4.7f, 12f);
        p.moveTo(9.1f, 7.6f); p.lineTo(4.7f, 12f); p.lineTo(9.1f, 16.4f);
        // go / next (arrow forward)
        p = STROKE[GO];
        p.moveTo(5.25f, 12f); p.lineTo(18.3f, 12f); p.moveTo(11.7f, 5.55f); p.lineTo(18.3f, 12f); p.lineTo(11.7f, 18.45f);
        // search
        p = STROKE[SEARCH];
        p.addCircle(9.75f, 9.75f, 5.6f, Path.Direction.CW); p.moveTo(13.9f, 13.9f); p.lineTo(19.55f, 19.55f);
        // send (paper plane pointing to the end side)
        p = STROKE[SEND];
        p.moveTo(4.25f, 5.95f); p.lineTo(18.55f, 12f); p.lineTo(4.25f, 18.05f); p.lineTo(5.7f, 12f); p.close(); p.moveTo(5.7f, 12f); p.lineTo(10.6f, 12f);
        // done (check)
        p = STROKE[DONE];
        p.moveTo(5.25f, 12.35f); p.lineTo(9.55f, 16.55f); p.lineTo(18.75f, 7.35f);
        // previous
        p = STROKE[PREV];
        p.moveTo(14.5f, 5.5f); p.lineTo(8f, 12f); p.lineTo(14.5f, 18.5f);
        // globe: circle, one meridian ellipse, two straight parallels
        p = STROKE[GLOBE];
        p.addCircle(12f, 12f, 8.75f, Path.Direction.CW); p.addOval(new RectF(8.55f, 3.25f, 15.45f, 20.75f), Path.Direction.CW);
        p.moveTo(3.95f, 8.75f); p.lineTo(20.05f, 8.75f); p.moveTo(3.95f, 15.25f); p.lineTo(20.05f, 15.25f);
        // emoji (outline face, open smile)
        p = STROKE[EMOJI];
        p.addCircle(12f, 12f, 8.75f, Path.Direction.CW);
        FILL[EMOJI].addCircle(9.1f, 9.75f, 1.2f, Path.Direction.CW); FILL[EMOJI].addCircle(14.9f, 9.75f, 1.2f, Path.Direction.CW);
        FILL[EMOJI].addPath(mouth());
        // emoji (filled face with the eyes and smile cut out) — the bar's emoji button
        Path face = new Path(); face.addCircle(12f, 12f, 10f, Path.Direction.CW);
        Path holes = new Path(); holes.addCircle(9.1f, 9.75f, 1.3f, Path.Direction.CW); holes.addCircle(14.9f, 9.75f, 1.3f, Path.Direction.CW);
        holes.addPath(mouth());
        // even-odd fill cuts the eyes and smile out reliably (Path.op left a plain disc on the emulator)
        face.addPath(holes);
        face.setFillType(Path.FillType.EVEN_ODD);
        FILL[EMOJI_FILL].set(face);
        // mic
        p = STROKE[MIC];
        p.addRoundRect(new RectF(9f, 3f, 15f, 14.2f), 3f, 3f, Path.Direction.CW);
        p.moveTo(5.8f, 11f); p.quadTo(5.8f, 17.4f, 12f, 17.4f); p.quadTo(18.2f, 17.4f, 18.2f, 11f); p.moveTo(12f, 17.4f); p.lineTo(12f, 20.8f);
        p.moveTo(8.8f, 20.8f); p.lineTo(15.2f, 20.8f);
        // keyboard
        p = STROKE[KEYBOARD];
        p.addRoundRect(new RectF(3.25f, 6.25f, 20.75f, 17.8f), 1.9f, 1.9f, Path.Direction.CW); p.moveTo(9f, 15.05f); p.lineTo(15f, 15.05f);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 5; c++) FILL[KEYBOARD].addCircle(6.6f + c * 2.7f, 9.3f + r * 2.55f, 0.85f, Path.Direction.CW);
        // grid / more tools: 3×3 dots
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) FILL[GRID].addCircle(6f + c * 6f, 6f + r * 6f, 1.65f, Path.Direction.CW);
        // select all: dotted frame + a rounded square inside
        float[] dp = {4.25f, 8.1f, 12f, 15.9f, 19.75f};
        for (int i = 0; i < 5; i++) {
            FILL[SELECT_ALL].addCircle(dp[i], 4.25f, 0.78f, Path.Direction.CW); FILL[SELECT_ALL].addCircle(dp[i], 19.75f, 0.78f, Path.Direction.CW);
            if (i > 0 && i < 4) { FILL[SELECT_ALL].addCircle(4.25f, dp[i], 0.78f, Path.Direction.CW); FILL[SELECT_ALL].addCircle(19.75f, dp[i], 0.78f, Path.Direction.CW); }
        }
        STROKE[SELECT_ALL].addRoundRect(new RectF(8.35f, 8.35f, 15.65f, 15.65f), 1.7f, 1.7f, Path.Direction.CW);
        // copy: a sheet with a second one behind it
        p = STROKE[COPY];
        p.addRoundRect(new RectF(8f, 3.25f, 18.55f, 16.6f), 1.9f, 1.9f, Path.Direction.CW);
        p.moveTo(4.5f, 7.6f); p.lineTo(4.5f, 18.4f); p.quadTo(4.5f, 20.3f, 6.4f, 20.3f); p.lineTo(14.8f, 20.3f);
        // paste: clipboard with an arrow coming out at the lower end side
        p = STROKE[PASTE_TO];
        p.moveTo(11.6f, 19.8f); p.lineTo(6.2f, 19.8f); p.quadTo(4.25f, 19.8f, 4.25f, 17.85f); p.lineTo(4.25f, 6.7f); p.quadTo(4.25f, 4.75f, 6.2f, 4.75f);
        p.lineTo(8.4f, 4.75f); p.moveTo(15.6f, 4.75f); p.lineTo(17.8f, 4.75f); p.quadTo(19.75f, 4.75f, 19.75f, 6.7f); p.lineTo(19.75f, 11.2f);
        p.moveTo(13.8f, 16.6f); p.lineTo(20.2f, 16.6f); p.moveTo(18.1f, 14.5f); p.lineTo(20.2f, 16.6f); p.lineTo(18.1f, 18.7f);
        FILL[PASTE_TO].addRoundRect(new RectF(8.4f, 2.6f, 15.6f, 6.6f), 1.1f, 1.1f, Path.Direction.CW);
        // cut: scissors
        p = STROKE[CUT];
        p.addCircle(7f, 17f, 2.6f, Path.Direction.CW); p.addCircle(17f, 17f, 2.6f, Path.Direction.CW);
        p.moveTo(8.8f, 15.1f); p.lineTo(17.6f, 3.8f); p.moveTo(15.2f, 15.1f); p.lineTo(6.4f, 3.8f);
        // clear all: a bin
        p = STROKE[CLEAR_ALL];
        p.moveTo(4.5f, 6.6f); p.lineTo(19.5f, 6.6f); p.moveTo(9.4f, 6.4f); p.lineTo(9.9f, 4.2f); p.lineTo(14.1f, 4.2f); p.lineTo(14.6f, 6.4f);
        p.moveTo(6.4f, 6.8f); p.lineTo(7.3f, 18.6f); p.quadTo(7.45f, 20.2f, 9.05f, 20.2f); p.lineTo(14.95f, 20.2f); p.quadTo(16.55f, 20.2f, 16.7f, 18.6f); p.lineTo(17.6f, 6.8f);
        p.moveTo(10.3f, 10.2f); p.lineTo(10.3f, 16.4f); p.moveTo(13.7f, 10.2f); p.lineTo(13.7f, 16.4f);
        // chevrons
        p = STROKE[CHEV_L]; p.moveTo(15f, 5f); p.lineTo(8f, 12f); p.lineTo(15f, 19f);
        p = STROKE[CHEV_R]; p.moveTo(9f, 5f); p.lineTo(16f, 12f); p.lineTo(9f, 19f);
        // full screen
        p = STROKE[FULL];
        p.moveTo(4f, 9.5f); p.lineTo(4f, 4f); p.lineTo(9.5f, 4f); p.moveTo(14.5f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 9.5f);
        p.moveTo(20f, 14.5f); p.lineTo(20f, 20f); p.lineTo(14.5f, 20f); p.moveTo(9.5f, 20f); p.lineTo(4f, 20f); p.lineTo(4f, 14.5f);
        // close
        p = STROKE[CLOSE]; p.moveTo(6.5f, 6.5f); p.lineTo(17.5f, 17.5f); p.moveTo(17.5f, 6.5f); p.lineTo(6.5f, 17.5f);
        // paste
        p = STROKE[PASTE];
        p.addRoundRect(new RectF(5.5f, 5f, 18.5f, 21f), 2.4f, 2.4f, Path.Direction.CW);
        p.addRoundRect(new RectF(9f, 3f, 15f, 7f), 1.4f, 1.4f, Path.Direction.CW);
        p.moveTo(9f, 12f); p.lineTo(15f, 12f); p.moveTo(9f, 15.5f); p.lineTo(13.5f, 15.5f);
        // sms bubble
        p = STROKE[SMS];
        p.moveTo(6f, 4.5f); p.lineTo(18f, 4.5f); p.quadTo(21f, 4.5f, 21f, 7.5f); p.lineTo(21f, 13.5f); p.quadTo(21f, 16.5f, 18f, 16.5f);
        p.lineTo(12f, 16.5f); p.lineTo(7.5f, 20.5f); p.lineTo(7.8f, 16.5f); p.lineTo(6f, 16.5f); p.quadTo(3f, 16.5f, 3f, 13.5f); p.lineTo(3f, 7.5f);
        p.quadTo(3f, 4.5f, 6f, 4.5f); p.close();
        FILL[SMS].addCircle(8f, 10.5f, 1.1f, Path.Direction.CW); FILL[SMS].addCircle(12f, 10.5f, 1.1f, Path.Direction.CW);
        FILL[SMS].addCircle(16f, 10.5f, 1.1f, Path.Direction.CW);
        // undo
        p = STROKE[UNDO];
        p.moveTo(9f, 6.5f); p.lineTo(4.5f, 11f); p.lineTo(9f, 15.5f); p.moveTo(4.8f, 11f); p.lineTo(14.5f, 11f);
        p.quadTo(19.5f, 11f, 19.5f, 15.5f); p.quadTo(19.5f, 20f, 14.5f, 20f); p.lineTo(12f, 20f);
        // redo (undo mirrored)
        p = STROKE[REDO];
        p.moveTo(15f, 6.5f); p.lineTo(19.5f, 11f); p.lineTo(15f, 15.5f); p.moveTo(19.2f, 11f); p.lineTo(9.5f, 11f);
        p.quadTo(4.5f, 11f, 4.5f, 15.5f); p.quadTo(4.5f, 20f, 9.5f, 20f); p.lineTo(12f, 20f);
        // date stamp
        p = STROKE[DATE];
        p.addRoundRect(new RectF(4f, 5.5f, 20f, 20.5f), 2.4f, 2.4f, Path.Direction.CW); p.moveTo(4f, 10f); p.lineTo(20f, 10f);
        p.moveTo(8.2f, 3.4f); p.lineTo(8.2f, 7.2f); p.moveTo(15.8f, 3.4f); p.lineTo(15.8f, 7.2f);
        FILL[DATE].addRoundRect(new RectF(7.4f, 12.6f, 10.6f, 15.8f), 0.8f, 0.8f, Path.Direction.CW);
        // hijri: calendar with crescent
        p = STROKE[HIJRI];
        p.addRoundRect(new RectF(4f, 5.5f, 20f, 20.5f), 2.4f, 2.4f, Path.Direction.CW); p.moveTo(4f, 10f); p.lineTo(20f, 10f);
        p.moveTo(8.2f, 3.4f); p.lineTo(8.2f, 7.2f); p.moveTo(15.8f, 3.4f); p.lineTo(15.8f, 7.2f);
        Path a = new Path(); a.addCircle(12f, 15.2f, 3.6f, Path.Direction.CW);
        Path b = new Path(); b.addCircle(13.6f, 14.2f, 3.1f, Path.Direction.CW);
        a.op(b, Path.Op.DIFFERENCE);
        FILL[HIJRI].addPath(a);
        // clock
        p = STROKE[CLOCK];
        p.addCircle(12f, 12f, 8.8f, Path.Direction.CW); p.moveTo(12f, 7f); p.lineTo(12f, 12f); p.lineTo(15.4f, 14.2f);
        // riyal sign (simplified, our drawing)
        p = STROKE[RIYAL];
        p.moveTo(9.2f, 3.6f); p.lineTo(9.2f, 16.8f); p.quadTo(9.2f, 18.6f, 7.6f, 19.4f);
        p.moveTo(14.2f, 3f); p.lineTo(14.2f, 14.6f);
        p.moveTo(4f, 11.6f); p.lineTo(20f, 8.2f); p.moveTo(4f, 16f); p.lineTo(20f, 12.6f); p.moveTo(13.6f, 20.4f); p.lineTo(20f, 19f);
        // handle pill
        FILL[HANDLE].addRoundRect(new RectF(6f, 10.6f, 18f, 13.4f), 1.4f, 1.4f, Path.Direction.CW);
        // check circle
        p = STROKE[CHECK_CIRCLE]; p.addCircle(12f, 12f, 9f, Path.Direction.CW); p.moveTo(7.6f, 12.4f); p.lineTo(10.6f, 15.4f); p.lineTo(16.6f, 9.2f);
        // drag (4 arrows)
        p = STROKE[DRAG];
        p.moveTo(12f, 3f); p.lineTo(12f, 21f); p.moveTo(3f, 12f); p.lineTo(21f, 12f);
        p.moveTo(9.5f, 5.5f); p.lineTo(12f, 3f); p.lineTo(14.5f, 5.5f); p.moveTo(9.5f, 18.5f); p.lineTo(12f, 21f); p.lineTo(14.5f, 18.5f);
        p.moveTo(5.5f, 9.5f); p.lineTo(3f, 12f); p.lineTo(5.5f, 14.5f); p.moveTo(18.5f, 9.5f); p.lineTo(21f, 12f); p.lineTo(18.5f, 14.5f);
    }

    /** Shift arrow: apex at the top, wings, then a stem down to y = bottom (24-unit box). */
    private static void arrow(Path p, float bottom) {
        float k = (bottom - 4.05f) / 15.75f; // the caps-lock arrow is a little shorter
        float wy = 4.05f + 7.35f * k;
        p.moveTo(12f, 4.05f); p.lineTo(18.3f, wy); p.lineTo(14.75f, wy); p.lineTo(14.75f, bottom);
        p.lineTo(9.25f, bottom); p.lineTo(9.25f, wy); p.lineTo(5.7f, wy); p.close();
    }

    private static Path mouth() {
        Path m = new Path();
        m.moveTo(7.75f, 13.6f); m.quadTo(12f, 13.95f, 16.25f, 13.6f); m.quadTo(15.2f, 17.4f, 12f, 17.4f); m.quadTo(8.8f, 17.4f, 7.75f, 13.6f); m.close();
        return m;
    }

    /** Draws icon centred at cx,cy in a box of size px, tinted color. */
    public static void draw(Canvas c, int icon, float cx, float cy, float size, int color) { draw(c, icon, cx, cy, size, color, STROKE_UNITS); }

    public static void draw(Canvas c, int icon, float cx, float cy, float size, int color, float strokeUnits) {
        if (icon < 0 || icon >= COUNT) return;
        float s = size / 24f;
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(s, s);
        if (!STROKE[icon].isEmpty()) {
            SP.setColor(color);
            SP.setStrokeWidth(strokeUnits);
            c.drawPath(STROKE[icon], SP);
        }
        if (!FILL[icon].isEmpty()) {
            FP.setColor(color);
            c.drawPath(FILL[icon], FP);
        }
        c.restore();
    }
}
