package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** أيقونة «برج إشارة يبث»: موجات تطلع من البرج نحو المصرف. */
public final class SignalTower extends View {
    private final Paint s = new Paint(Paint.ANTI_ALIAS_FLAG), f = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final RectF r = new RectF();
    private boolean running;
    private float phase, speed = 1f, life = 1f;
    private long lastNs;

    public SignalTower(Context c, AttributeSet a) {
        super(c, a);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeCap(Paint.Cap.ROUND);
        f.setColor(0xFFE9C97A);
    }

    public void setRunning(boolean on) { running = on; lastNs = 0; if (on) postInvalidateOnAnimation(); }

    /** حيوية الموجات: سرعتها وقوة ظهورها (1 = طبيعي). تُستخدم لما يتأخر الرد. */
    public void setLife(float speed, float strength) { this.speed = speed; this.life = strength; }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        if (running && lastNs != 0) phase += Math.min(.1f, (now - lastNs) / 1e9f) * .6f * speed;
        lastNs = now;
        float k = Math.min(getWidth(), getHeight()) / 64f;
        c.save();
        c.translate((getWidth() - 64 * k) / 2, (getHeight() - 64 * k) / 2);
        c.scale(k, k);
        s.setColor(0xFFE9C97A);
        s.setStrokeWidth(2);
        float bx = 16, by = 56;
        c.drawLine(bx - 8, by, bx, by - 36, s);
        c.drawLine(bx + 8, by, bx, by - 36, s);
        c.drawLine(bx - 5, by - 12, bx + 5, by - 12, s);
        c.drawLine(bx - 3, by - 24, bx + 3, by - 24, s);
        for (int i = 0; i < 3; i++) {
            float q = (phase + i / 3f) % 1f, rr = 6 + q * 34;
            s.setAlpha((int) (255 * (1 - q) * life));
            r.set(bx - rr, by - 36 - rr, bx + rr, by - 36 + rr);
            c.drawArc(r, -40, 80, false, s);
        }
        s.setAlpha(255);
        // المصرف
        float cx = 50, cy = 34;
        p.reset(); p.moveTo(cx - 11, cy - 4); p.lineTo(cx, cy - 11); p.lineTo(cx + 11, cy - 4); p.close();
        c.drawPath(p, f);
        c.drawRect(cx - 10, cy - 2, cx + 10, cy, f);
        for (int i = 0; i < 3; i++) c.drawRect(cx - 8 + i * 6.5f, cy + 1, cx - 5 + i * 6.5f, cy + 9, f);
        c.drawRect(cx - 11, cy + 10, cx + 11, cy + 12, f);
        c.restore();
        if (running) postInvalidateOnAnimation();
    }
}
