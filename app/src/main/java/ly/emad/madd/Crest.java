package ly.emad.madd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** حافة الستارة العليا: موجة قمتها عند إصبعك. */
final class Crest extends View {
    static final int TOP = 0xFA11383F;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path w = new Path();
    private float x = -1, lift = .45f;

    Crest(Context c) { super(c); }

    void at(float x, float lift) { if (Math.abs(x - this.x) < 1 && Math.abs(lift - this.lift) < .01f) return; this.x = x; this.lift = lift; invalidate(); }

    @Override protected void onDraw(Canvas k) {
        float W = getWidth(), H = getHeight(), d = H / 34f, m = W * .12f;
        float cx = Math.max(m, Math.min(W - m, x < 0 ? W / 2 : x)), top = 22 * d - 20 * d * lift, e = 25 * d;
        w.reset();
        w.moveTo(0, H + 1); w.lineTo(0, e);
        w.cubicTo(cx * .45f, e, cx * .62f, top, cx, top);
        w.cubicTo(cx + (W - cx) * .38f, top, cx + (W - cx) * .55f, e, W, e);
        w.lineTo(W, H + 1); w.close();
        p.setColor(TOP);
        k.drawPath(w, p);
        p.setColor(0x807FD9CB);
        float l = 19 * d;
        k.drawRoundRect(cx - l, top + 9 * d, cx + l, top + 12.5f * d, 2 * d, 2 * d, p);
    }
}
