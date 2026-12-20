package ly.emad.midad;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** أيقونات خطية مرسومة بالكود على مساحة 24×24. */
final class Ico {
    private Ico() { }

    static final int SHIFT = 0, SHIFT_ON = 1, CAPS = 2, DEL = 3, ENTER = 4, GLOBE = 5, GEAR = 6, CLIP = 7, EMOJI = 8, HAND = 9, MIC = 10,
            HIDE = 11, BACK = 12, PIN = 13, TRASH = 14, SEARCH = 15, CODE = 16, CURSOR = 17, SEND = 18, NEXT = 19, TOOLS = 20;

    static void draw(Canvas c, int icon, float cx, float cy, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        c.save();
        float s = size / 24f;
        c.translate(cx - 12 * s, cy - 12 * s);
        c.scale(s, s);
        switch (icon) {
            case SHIFT: case SHIFT_ON: case CAPS:
                path.moveTo(12, 4); path.lineTo(20, 12.5f); path.lineTo(15.5f, 12.5f); path.lineTo(15.5f, 18); path.lineTo(8.5f, 18); path.lineTo(8.5f, 12.5f); path.lineTo(4, 12.5f); path.close();
                if (icon != SHIFT) p.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, p);
                if (icon == CAPS) c.drawLine(8.5f, 21, 15.5f, 21, p);
                break;
            case DEL:
                path.moveTo(8.5f, 5.5f); path.lineTo(20.5f, 5.5f); path.lineTo(20.5f, 18.5f); path.lineTo(8.5f, 18.5f); path.lineTo(2.5f, 12); path.close();
                c.drawPath(path, p);
                c.drawLine(11.5f, 9, 17, 15, p); c.drawLine(17, 9, 11.5f, 15, p);
                break;
            case ENTER:
                path.moveTo(19, 5); path.lineTo(19, 13); path.lineTo(5.5f, 13); c.drawPath(path, p);
                path.reset(); path.moveTo(9.5f, 9); path.lineTo(5.5f, 13); path.lineTo(9.5f, 17); c.drawPath(path, p);
                break;
            case NEXT:
                c.drawLine(5, 12, 19, 12, p); path.moveTo(14, 7); path.lineTo(19, 12); path.lineTo(14, 17); c.drawPath(path, p);
                break;
            case SEND:
                path.moveTo(20, 4); path.lineTo(3, 11); path.lineTo(9.5f, 13.5f); path.lineTo(12, 20); path.close(); c.drawPath(path, p);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p);
                break;
            case GLOBE:
                c.drawCircle(12, 12, 8.5f, p); c.drawLine(3.5f, 12, 20.5f, 12, p);
                c.drawOval(new RectF(8, 3.5f, 16, 20.5f), p);
                break;
            case GEAR:
                c.drawCircle(12, 12, 3, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(12 + (float) (6 * Math.cos(a)), 12 + (float) (6 * Math.sin(a)), 12 + (float) (8.5 * Math.cos(a)), 12 + (float) (8.5 * Math.sin(a)), p);
                }
                c.drawCircle(12, 12, 6, p);
                break;
            case CLIP:
                c.drawRoundRect(new RectF(5.5f, 5, 18.5f, 21), 2, 2, p);
                c.drawRoundRect(new RectF(9, 3, 15, 7), 1.5f, 1.5f, p);
                c.drawLine(9, 12, 15, 12, p); c.drawLine(9, 16, 13.5f, 16, p);
                break;
            case EMOJI:
                c.drawCircle(12, 12, 8.5f, p);
                path.moveTo(8.5f, 14); path.quadTo(12, 17.5f, 15.5f, 14); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(9.3f, 10, .9f, p); c.drawCircle(14.7f, 10, .9f, p);
                break;
            case HAND:
                c.drawRoundRect(new RectF(4, 6, 15, 19), 2, 2, p);
                path.moveTo(18, 9); path.lineTo(20.5f, 12); path.lineTo(18, 15); c.drawPath(path, p);
                break;
            case MIC:
                c.drawRoundRect(new RectF(9, 3.5f, 15, 14), 3, 3, p);
                path.moveTo(6, 11); path.quadTo(6, 17.5f, 12, 17.5f); path.quadTo(18, 17.5f, 18, 11); c.drawPath(path, p);
                c.drawLine(12, 17.5f, 12, 20.5f, p);
                break;
            case HIDE:
                path.moveTo(6, 9.5f); path.lineTo(12, 15.5f); path.lineTo(18, 9.5f); c.drawPath(path, p);
                break;
            case BACK:
                path.moveTo(9, 5); path.lineTo(16, 12); path.lineTo(9, 19); c.drawPath(path, p);
                break;
            case PIN:
                path.moveTo(9, 3.5f); path.lineTo(15, 3.5f); path.lineTo(14, 10); path.lineTo(17, 13); path.lineTo(7, 13); path.lineTo(10, 10); path.close();
                c.drawPath(path, p); c.drawLine(12, 13, 12, 20.5f, p);
                break;
            case TRASH:
                c.drawLine(4, 6.5f, 20, 6.5f, p);
                path.moveTo(6.5f, 6.5f); path.lineTo(7.5f, 20); path.lineTo(16.5f, 20); path.lineTo(17.5f, 6.5f); c.drawPath(path, p);
                break;
            case CODE:
                c.drawRoundRect(new RectF(3.5f, 7, 20.5f, 17), 3, 3, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(8, 12, 1.2f, p); c.drawCircle(12, 12, 1.2f, p); c.drawCircle(16, 12, 1.2f, p);
                break;
            case TOOLS:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(8, 8, 2, p); c.drawCircle(16, 8, 2, p); c.drawCircle(8, 16, 2, p); c.drawCircle(16, 16, 2, p);
                break;
            case CURSOR:
                c.drawLine(12, 4, 12, 20, p);
                path.moveTo(6, 9); path.lineTo(3, 12); path.lineTo(6, 15); c.drawPath(path, p);
                path.reset(); path.moveTo(18, 9); path.lineTo(21, 12); path.lineTo(18, 15); c.drawPath(path, p);
                break;
        }
        c.restore();
    }
}
