package ly.emad.amr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** الأيقونة فوق مكانها بالضبط مع حركات: استماع، سؤال، تنفيذ، تم، فشل. */
final class Orb extends View {
    enum State { IDLE, LISTEN, ASK, RUN, DONE, FAIL }

    private State state = State.IDLE;
    private long since = SystemClock.uptimeMillis();
    private float level, shown;
    final RectF icon = new RectF();
    private final Art.Style style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Orb(Context c) {
        super(c);
        style = Art.load(c);
        setWillNotDraw(false);
        setContentDescription("أمر");
    }

    void setIcon(RectF r) { icon.set(r); invalidate(); }

    void setState(State s) {
        if (s == state) return;
        state = s;
        since = SystemClock.uptimeMillis();
        setContentDescription(s == State.LISTEN ? "يستمع" : s == State.ASK ? "ينتظر التأكيد" : s == State.RUN ? "جاري التنفيذ"
                : s == State.DONE ? "تم التنفيذ" : s == State.FAIL ? "تعذّر التنفيذ" : "أمر");
        invalidate();
    }

    State state() { return state; }

    /** مستوى الصوت 0..1 من الميكروفون. */
    void setLevel(float l) { level = Math.max(0f, Math.min(1f, l)); }

    @Override protected void onDraw(Canvas c) {
        if (icon.isEmpty()) return;
        long t = SystemClock.uptimeMillis() - since;
        float sec = t / 1000f;
        shown += (level - shown) * 0.25f;
        float cx = icon.centerX(), cy = icon.centerY(), w = icon.width();
        int gold = style.ring == 0 ? 0xFFE6C98A : (style.ring | 0xFF000000);

        switch (state) {
            case LISTEN: {
                // حلقات نابضة تخرج من الأيقونة
                for (int i = 0; i < 3; i++) {
                    float ph = ((sec + i / 3f) % 1.2f) / 1.2f;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(w * 0.03f);
                    p.setColor(Art.withAlpha(gold, (int) (200 * (1 - ph))));
                    float rr = w * (0.5f + 0.45f * ph + 0.12f * shown);
                    c.drawCircle(cx, cy, rr, p);
                }
                float breathe = 1.06f + 0.04f * (float) Math.sin(sec * 5) + 0.08f * shown;
                drawIcon(c, breathe, 1f);
                // موجة صوت تحت الأيقونة
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(w * 0.045f);
                p.setColor(gold);
                for (int i = 0; i < 7; i++) {
                    float x = cx + (i - 3) * w * 0.09f;
                    float amp = (0.25f + 0.75f * shown) * (0.4f + 0.6f * (float) Math.abs(Math.sin(sec * 7 + i * 0.9)));
                    float hh = w * 0.04f + w * 0.13f * amp;
                    float y = icon.bottom + w * 0.28f;
                    c.drawLine(x, y - hh, x, y + hh, p);
                }
                break;
            }
            case ASK: {
                drawIcon(c, 1.04f, 1f);
                // حلقة ذهبية تتنفس مع علامة سؤال صغيرة
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.05f);
                p.setColor(Art.withAlpha(gold, (int) (160 + 90 * Math.sin(sec * 4))));
                c.drawCircle(cx, cy, w * 0.62f, p);
                badge(c, gold, "؟");
                break;
            }
            case RUN: {
                drawIcon(c, 0.96f, 0.9f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(w * 0.06f);
                RectF arc = new RectF(cx - w * 0.62f, cy - w * 0.62f, cx + w * 0.62f, cy + w * 0.62f);
                p.setColor(Art.withAlpha(gold, 60));
                c.drawOval(arc, p);
                p.setColor(gold);
                float start = (sec * 360f) % 360f;
                float sweep = 70 + 60 * (float) Math.sin(sec * 3);
                c.drawArc(arc, start, sweep, false, p);
                break;
            }
            case DONE: {
                float k = Math.min(1f, t / 300f);
                drawIcon(c, 1f + 0.08f * (1 - k), 1f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.04f * (1 - k) + 1);
                p.setColor(Art.withAlpha(0xFF3FBF7F, (int) (255 * (1 - k))));
                c.drawCircle(cx, cy, w * (0.55f + 0.4f * k), p);
                badge(c, 0xFF3FBF7F, "✓");
                break;
            }
            case FAIL: {
                float shake = t < 450 ? (float) Math.sin(t / 25.0) * w * 0.05f * (1 - t / 450f) : 0;
                c.save();
                c.translate(shake, 0);
                drawIcon(c, 1f, 1f);
                c.restore();
                badge(c, 0xFFE07A7A, "!");
                break;
            }
            default:
                return; // IDLE: الأيقونة الأصلية تحتنا ظاهرة كما هي
        }
        postInvalidateOnAnimation();
    }

    private void drawIcon(Canvas c, float scale, float alpha) {
        float cx = icon.centerX(), cy = icon.centerY(), h = icon.width() / 2f * scale;
        RectF r = new RectF(cx - h, cy - h, cx + h, cy + h);
        // الأيقونة الأصلية تحت: نغطيها بنسختنا عشان الحركة تكون عليها هي
        Art.Style s = style;
        if (alpha < 1f) {
            s = new Art.Style();
            s.shape = style.shape; s.symbol = style.symbol; s.bg = style.bg; s.fg = style.fg; s.ring = style.ring;
            s.bgAlpha = (int) (style.bgAlpha * alpha); s.fgAlpha = (int) (style.fgAlpha * alpha); s.symSize = style.symSize; s.border = style.border;
        }
        Art.draw(c, s, r, 1f, Ui.bold);
    }

    private void badge(Canvas c, int color, String mark) {
        float w = icon.width(), r = w * 0.17f;
        float x = icon.right - r * 0.6f, y = icon.top + r * 0.6f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawCircle(x, y, r, p);
        p.setColor(0xFF0A0E18);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(r * 1.4f);
        p.setTypeface(Ui.bold);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(mark, x, y - (fm.ascent + fm.descent) / 2f, p);
    }

    /** هل اللمسة على الأيقونة (مع هامش)؟ */
    boolean hit(float x, float y) {
        float m = icon.width() * 0.25f;
        return x >= icon.left - m && x <= icon.right + m && y >= icon.top - m && y <= icon.bottom + m;
    }
}
