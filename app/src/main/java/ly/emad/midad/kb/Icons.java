package ly.emad.midad.kb;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Our own key / bar glyphs, drawn from paths in a 24-unit box. Owner: kb. No allocation while drawing. */
public final class Icons {
    private Icons() { }

    public static final int SHIFT = 0, SHIFT_ON = 1, CAPS = 2, DEL = 3, RETURN = 4, GO = 5, SEARCH = 6, SEND = 7, DONE = 8, PREV = 9,
            GLOBE = 10, EMOJI = 11, MIC = 12, KEYBOARD = 13, GRID = 14, CHEV_L = 15, CHEV_R = 16, FULL = 17, CLOSE = 18, PASTE = 19,
            SMS = 20, UNDO = 21, DATE = 22, HIJRI = 23, CLOCK = 24, RIYAL = 25, HANDLE = 26, CHECK_CIRCLE = 27, DRAG = 28, COUNT = 29;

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
        // shift arrow (outline)
        p = STROKE[SHIFT];
        arrow(p);
        arrow(FILL[SHIFT_ON]);
        arrow(FILL[CAPS]);
        FILL[CAPS].addRoundRect(new RectF(7.6f, 20.2f, 16.4f, 22.2f), 0.8f, 0.8f, Path.Direction.CW);
        // backspace: rounded tag with ×
        p = STROKE[DEL];
        p.moveTo(9.2f, 5f); p.lineTo(18.8f, 5f); p.quadTo(21.2f, 5f, 21.2f, 7.4f); p.lineTo(21.2f, 16.6f); p.quadTo(21.2f, 19f, 18.8f, 19f);
        p.lineTo(9.2f, 19f); p.quadTo(8.3f, 19f, 7.7f, 18.3f); p.lineTo(3.1f, 12.8f); p.quadTo(2.5f, 12f, 3.1f, 11.2f); p.lineTo(7.7f, 5.7f);
        p.quadTo(8.3f, 5f, 9.2f, 5f); p.close();
        p.moveTo(11.6f, 9.4f); p.lineTo(16.8f, 14.6f); p.moveTo(16.8f, 9.4f); p.lineTo(11.6f, 14.6f);
        // return
        p = STROKE[RETURN];
        p.moveTo(19.5f, 5.5f); p.lineTo(19.5f, 11f); p.quadTo(19.5f, 13.5f, 17f, 13.5f); p.lineTo(5.5f, 13.5f);
        p.moveTo(9.5f, 9.5f); p.lineTo(5.5f, 13.5f); p.lineTo(9.5f, 17.5f);
        // go / next
        p = STROKE[GO];
        p.moveTo(4.5f, 12f); p.lineTo(19f, 12f); p.moveTo(13.5f, 6.5f); p.lineTo(19f, 12f); p.lineTo(13.5f, 17.5f);
        // search
        p = STROKE[SEARCH];
        p.addCircle(10.5f, 10.5f, 6f, Path.Direction.CW); p.moveTo(15f, 15f); p.lineTo(20f, 20f);
        // send (paper plane)
        p = STROKE[SEND];
        p.moveTo(3.5f, 11.2f); p.lineTo(20.5f, 3.8f); p.lineTo(13.4f, 20.6f); p.lineTo(11f, 13.2f); p.close(); p.moveTo(11f, 13.2f); p.lineTo(20.5f, 3.8f);
        // done
        p = STROKE[DONE];
        p.moveTo(4.8f, 12.6f); p.lineTo(9.8f, 17.6f); p.lineTo(19.6f, 6.8f);
        // previous
        p = STROKE[PREV];
        p.moveTo(14.5f, 5.5f); p.lineTo(8f, 12f); p.lineTo(14.5f, 18.5f);
        // globe
        p = STROKE[GLOBE];
        p.addCircle(12f, 12f, 8.8f, Path.Direction.CW); p.addOval(new RectF(8.1f, 3.2f, 15.9f, 20.8f), Path.Direction.CW);
        p.moveTo(3.2f, 12f); p.lineTo(20.8f, 12f); p.moveTo(5f, 7.6f); p.quadTo(12f, 9.6f, 19f, 7.6f); p.moveTo(5f, 16.4f); p.quadTo(12f, 14.4f, 19f, 16.4f);
        // emoji smiley
        p = STROKE[EMOJI];
        p.addCircle(12f, 12f, 8.8f, Path.Direction.CW); p.moveTo(8f, 13.8f); p.quadTo(12f, 18.2f, 16f, 13.8f);
        FILL[EMOJI].addCircle(9.1f, 9.9f, 1.25f, Path.Direction.CW); FILL[EMOJI].addCircle(14.9f, 9.9f, 1.25f, Path.Direction.CW);
        // mic
        p = STROKE[MIC];
        p.addRoundRect(new RectF(9f, 3f, 15f, 14.2f), 3f, 3f, Path.Direction.CW);
        p.moveTo(5.8f, 11f); p.quadTo(5.8f, 17.4f, 12f, 17.4f); p.quadTo(18.2f, 17.4f, 18.2f, 11f); p.moveTo(12f, 17.4f); p.lineTo(12f, 20.8f);
        p.moveTo(8.8f, 20.8f); p.lineTo(15.2f, 20.8f);
        // keyboard
        p = STROKE[KEYBOARD];
        p.addRoundRect(new RectF(2.5f, 5.8f, 21.5f, 18.2f), 2.6f, 2.6f, Path.Direction.CW); p.moveTo(8.2f, 15f); p.lineTo(15.8f, 15f);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 5; c++) FILL[KEYBOARD].addCircle(5.8f + c * 3.1f, 9f + r * 2.9f, 0.95f, Path.Direction.CW);
        // grid (apps)
        p = STROKE[GRID];
        p.addRoundRect(new RectF(4f, 4f, 10.6f, 10.6f), 2.2f, 2.2f, Path.Direction.CW);
        p.addRoundRect(new RectF(13.4f, 4f, 20f, 10.6f), 2.2f, 2.2f, Path.Direction.CW);
        p.addRoundRect(new RectF(4f, 13.4f, 10.6f, 20f), 2.2f, 2.2f, Path.Direction.CW);
        p.addRoundRect(new RectF(13.4f, 13.4f, 20f, 20f), 2.2f, 2.2f, Path.Direction.CW);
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

    private static void arrow(Path p) {
        p.moveTo(12f, 3.2f); p.quadTo(12.6f, 3.2f, 13.1f, 3.7f); p.lineTo(20.6f, 11.4f); p.quadTo(21.3f, 12.4f, 20.2f, 12.9f);
        p.lineTo(16.3f, 12.9f); p.lineTo(16.3f, 18.2f); p.quadTo(16.3f, 19.4f, 15.1f, 19.4f); p.lineTo(8.9f, 19.4f);
        p.quadTo(7.7f, 19.4f, 7.7f, 18.2f); p.lineTo(7.7f, 12.9f); p.lineTo(3.8f, 12.9f); p.quadTo(2.7f, 12.4f, 3.4f, 11.4f);
        p.lineTo(10.9f, 3.7f); p.quadTo(11.4f, 3.2f, 12f, 3.2f); p.close();
    }

    /** Draws icon centred at cx,cy in a box of size px, tinted color. */
    public static void draw(Canvas c, int icon, float cx, float cy, float size, int color) { draw(c, icon, cx, cy, size, color, 1.75f); }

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
