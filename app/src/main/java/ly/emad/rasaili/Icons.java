package ly.emad.rasaili;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** أيقونات خطية بنفس روح One UI، مرسومة بالكود على مساحة 24×24. */
class Icons extends View {
    static final int MORE = 0, SEARCH = 1, FILTER = 2, PLUS = 3, BACK = 4, DOWN = 5, VOICE = 6, EMOJI = 7, CAMERA = 8,
            GALLERY = 9, SEND = 10, NEW_CHAT = 11, LOCK = 12, STAR = 13, TRASH = 14, CLOCK = 15, COPY = 16, PERSON = 17,
            CHECK = 18, CLOSE = 19, UP = 20, SIM = 21, PHONE = 22, EYE_OFF = 23, SPEAKER = 24, HANDLE = 25;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    int icon;
    int color;
    boolean filled;

    Icons(Context c, int icon, int color) {
        super(c);
        this.icon = icon;
        this.color = color;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    void set(int icon, int color) { this.icon = icon; this.color = color; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float s = Math.min(w, h) / 24f;
        c.save();
        c.translate(getPaddingLeft() + (w - 24 * s) / 2, getPaddingTop() + (h - 24 * s) / 2);
        c.scale(s, s);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        switch (icon) {
            case MORE:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 5, 1.8f, p); c.drawCircle(12, 12, 1.8f, p); c.drawCircle(12, 19, 1.8f, p);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p);
                break;
            case FILTER:
                c.drawLine(4, 6, 20, 6, p); c.drawLine(4, 11, 15, 11, p); c.drawLine(4, 16, 11, 16, p);
                path.moveTo(15, 15); path.lineTo(21, 15); path.lineTo(18, 19); path.close();
                p.setStyle(Paint.Style.FILL_AND_STROKE); c.drawPath(path, p);
                break;
            case PLUS:
                c.drawLine(12, 4.5f, 12, 19.5f, p); c.drawLine(4.5f, 12, 19.5f, 12, p);
                break;
            case BACK: // سهم الرجوع في الواجهة العربية يشير لليمين
                p.setStrokeWidth(2f);
                path.moveTo(9, 5); path.lineTo(16, 12); path.lineTo(9, 19); c.drawPath(path, p);
                break;
            case DOWN:
                p.setStrokeWidth(2f);
                path.moveTo(6, 9); path.lineTo(12, 15); path.lineTo(18, 9); c.drawPath(path, p);
                break;
            case UP:
                p.setStrokeWidth(2f);
                path.moveTo(6, 15); path.lineTo(12, 9); path.lineTo(18, 15); c.drawPath(path, p);
                break;
            case VOICE:
                c.drawLine(4, 10, 4, 14, p); c.drawLine(8, 7, 8, 17, p); c.drawLine(12, 4, 12, 20, p);
                c.drawLine(16, 8, 16, 16, p); c.drawLine(20, 11, 20, 13, p);
                break;
            case EMOJI:
                p.setStrokeWidth(1.6f);
                c.drawCircle(12, 12, 8.5f, p);
                path.moveTo(8.5f, 14); path.quadTo(12, 17.5f, 15.5f, 14); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(9.3f, 10, .9f, p); c.drawCircle(14.7f, 10, .9f, p);
                break;
            case CAMERA:
                c.drawRoundRect(new RectF(3.5f, 5.5f, 20.5f, 19.5f), 3, 3, p); c.drawCircle(12, 12.5f, 3.4f, p);
                break;
            case GALLERY:
                c.drawRoundRect(new RectF(3.5f, 4.5f, 20.5f, 19.5f), 3, 3, p);
                path.moveTo(4, 16); path.lineTo(9, 11); path.lineTo(13, 15); path.lineTo(16, 12); path.lineTo(20, 16); c.drawPath(path, p);
                c.drawCircle(15.5f, 8.5f, 1.3f, p);
                break;
            case SEND:
                p.setStyle(Paint.Style.FILL);
                path.moveTo(20, 4); path.lineTo(3, 11); path.lineTo(9.5f, 13.5f); path.lineTo(12, 20); path.close(); c.drawPath(path, p);
                break;
            case NEW_CHAT:
                path.moveTo(12, 4);
                path.cubicTo(16.7f, 4, 20.5f, 7.2f, 20.5f, 11.2f);
                path.cubicTo(20.5f, 15.2f, 16.7f, 18.4f, 12, 18.4f);
                path.cubicTo(11, 18.4f, 10, 18.3f, 9.1f, 18);
                path.lineTo(5, 20); path.lineTo(5.9f, 16.4f);
                path.cubicTo(4.4f, 15, 3.5f, 13.2f, 3.5f, 11.2f);
                path.cubicTo(3.5f, 7.2f, 7.3f, 4, 12, 4);
                c.drawPath(path, p);
                c.drawLine(9, 11.2f, 15, 11.2f, p); c.drawLine(12, 8.2f, 12, 14.2f, p);
                break;
            case LOCK:
                c.drawRoundRect(new RectF(5, 11, 19, 20.5f), 2.5f, 2.5f, p);
                path.moveTo(8, 11); path.lineTo(8, 8); path.cubicTo(8, 3, 16, 3, 16, 8); path.lineTo(16, 11); c.drawPath(path, p);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 2 + i * Math.PI / 5;
                    float r = i % 2 == 0 ? 8.5f : 3.8f;
                    float x = 12 + (float) (r * Math.cos(a)), y = 12.8f - (float) (r * Math.sin(a));
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                if (filled) p.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, p);
                break;
            case TRASH:
                c.drawLine(4, 6.5f, 20, 6.5f, p);
                path.moveTo(6.5f, 6.5f); path.lineTo(7.5f, 20); path.lineTo(16.5f, 20); path.lineTo(17.5f, 6.5f); c.drawPath(path, p);
                path.reset(); path.moveTo(9.5f, 6.5f); path.lineTo(10, 4); path.lineTo(14, 4); path.lineTo(14.5f, 6.5f); c.drawPath(path, p);
                break;
            case CLOCK:
                c.drawCircle(12, 12, 8.5f, p); c.drawLine(12, 7.5f, 12, 12, p); c.drawLine(12, 12, 15, 14, p);
                break;
            case COPY:
                c.drawRoundRect(new RectF(8, 8, 19.5f, 19.5f), 2.5f, 2.5f, p);
                path.moveTo(15.5f, 5.5f); path.lineTo(15.5f, 4.5f); path.lineTo(4.5f, 4.5f); path.lineTo(4.5f, 15.5f); path.lineTo(5.5f, 15.5f); c.drawPath(path, p);
                break;
            case PERSON:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 8, 4, p);
                path.moveTo(4, 21); path.cubicTo(4, 16.6f, 7.6f, 14, 12, 14); path.cubicTo(16.4f, 14, 20, 16.6f, 20, 21); path.close();
                c.drawPath(path, p);
                break;
            case CHECK:
                p.setStrokeWidth(2.2f);
                path.moveTo(4.5f, 12.5f); path.lineTo(9.5f, 17.5f); path.lineTo(19.5f, 6.5f); c.drawPath(path, p);
                break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, p); c.drawLine(18, 6, 6, 18, p);
                break;
            case SIM:
                path.moveTo(7, 3.5f); path.lineTo(14.5f, 3.5f); path.lineTo(18, 7); path.lineTo(18, 20.5f); path.lineTo(7, 20.5f); path.close();
                c.drawPath(path, p);
                c.drawRoundRect(new RectF(9.5f, 11, 15.5f, 17.5f), 1, 1, p);
                break;
            case PHONE:
                path.moveTo(6.5f, 3.5f); path.lineTo(9.5f, 3.5f); path.lineTo(11, 8); path.lineTo(9, 9.5f);
                path.cubicTo(10, 11.8f, 12.2f, 14, 14.5f, 15); path.lineTo(16, 13); path.lineTo(20.5f, 14.5f); path.lineTo(20.5f, 17.5f);
                path.cubicTo(20.5f, 19.2f, 19, 20.5f, 17.5f, 20.5f); path.cubicTo(10, 20, 4, 14, 3.5f, 6.5f); path.cubicTo(3.5f, 5, 4.8f, 3.5f, 6.5f, 3.5f);
                c.drawPath(path, p);
                break;
            case EYE_OFF:
                path.moveTo(2.5f, 12); path.cubicTo(5, 7, 9, 5.5f, 12, 5.5f); path.cubicTo(15, 5.5f, 19, 7, 21.5f, 12);
                path.cubicTo(19, 17, 15, 18.5f, 12, 18.5f); path.cubicTo(9, 18.5f, 5, 17, 2.5f, 12);
                c.drawPath(path, p); c.drawCircle(12, 12, 3, p); c.drawLine(4, 20, 20, 4, p);
                break;
            case SPEAKER:
                path.moveTo(4, 9.5f); path.lineTo(7.5f, 9.5f); path.lineTo(12, 5.5f); path.lineTo(12, 18.5f); path.lineTo(7.5f, 14.5f); path.lineTo(4, 14.5f); path.close();
                c.drawPath(path, p);
                c.drawArc(new RectF(11, 8.5f, 18, 15.5f), -55, 110, false, p);
                c.drawArc(new RectF(11, 5, 21.5f, 19), -55, 110, false, p);
                break;
            case HANDLE: // مقبض السحب ≡ في «ترتيب التبويبات»
                p.setStrokeWidth(2f);
                c.drawLine(5, 8, 19, 8, p); c.drawLine(5, 12, 19, 12, p); c.drawLine(5, 16, 19, 16, p);
                break;
        }
        c.restore();
    }
}
