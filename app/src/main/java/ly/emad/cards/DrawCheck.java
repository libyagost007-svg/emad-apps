package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.util.AttributeSet;
import android.view.View;

/** علامة صح تُرسم بالخط: الحلقة أولًا ثم القوس، بحركة «رسم». */
public final class DrawCheck extends View {
    private static final int COLOR = 0xFF5BD39A;
    private static final long RING_END = 480, CHK_START = 260, CHK_END = 620;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ringSeg = new Path(), chkSeg = new Path();
    private Path ring, chk;
    private PathMeasure ringPm, chkPm;
    private float ringLen, chkLen;
    private long start = -1;

    public DrawCheck(Context c, AttributeSet a) {
        super(c, a);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(COLOR);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    public void play() { start = System.nanoTime(); postInvalidateOnAnimation(); }

    public void showDone() { start = -2; invalidate(); }

    private static float ease(float x) { x = Math.max(0, Math.min(1, x)); return 1 - (1 - x) * (1 - x) * (1 - x); }

    private void buildPaths(float w, float h) {
        float s = Math.min(w, h), cx = w / 2, cy = h / 2, r = s * 0.46f;
        p.setStrokeWidth(s * 0.055f);
        ring = new Path();
        ring.addCircle(cx, cy, r, Path.Direction.CW);
        ringPm = new PathMeasure(ring, false);
        ringLen = ringPm.getLength();
        // قوس الصح بإحداثيات نسبية (مرجع 90)
        float k = s / 90f;
        chk = new Path();
        chk.moveTo(27 * k + (w - s) / 2, 46 * k + (h - s) / 2);
        chk.lineTo(38 * k + (w - s) / 2, 57 * k + (h - s) / 2);
        chk.lineTo(62 * k + (w - s) / 2, 32 * k + (h - s) / 2);
        chkPm = new PathMeasure(chk, false);
        chkLen = chkPm.getLength();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (ring == null) buildPaths(w, h);
        if (start == -2) { // مكتملة بدون حركة
            c.drawPath(ring, p);
            c.drawPath(chk, p);
            return;
        }
        float t = start < 0 ? 0 : (System.nanoTime() - start) / 1e6f;
        float rp = ease(t / RING_END);
        ringSeg.reset();
        ringPm.getSegment(0, ringLen * rp, ringSeg, true);
        c.drawPath(ringSeg, p);
        float cp = ease((t - CHK_START) / (CHK_END - CHK_START));
        if (cp > 0) {
            chkSeg.reset();
            chkPm.getSegment(0, chkLen * cp, chkSeg, true);
            c.drawPath(chkSeg, p);
        }
        if (start >= 0 && t < CHK_END) postInvalidateOnAnimation();
    }
}
