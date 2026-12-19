package ly.emad.lamsa;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** الغطاء المتحرك الذي يظهر أثناء التبديل الاحتياطي. */
final class FlipView extends View {
    private final int kind;
    private final boolean want;
    private final ValueAnimator anim;
    private float t;
    private int state; // 0 جارٍ، 1 نجح، 2 فشل
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    FlipView(Context c, int kind, boolean want) {
        super(c);
        Ui.init(c);
        this.kind = kind; this.want = want;
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(1400);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidate(); });
        anim.start();
    }

    void finish(boolean ok) { state = ok ? 1 : 2; invalidate(); }

    @Override protected void onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h * 0.44f, r = Math.min(w, h) * 0.16f;
        cv.drawColor(0xF507090F);
        int accent = state == 2 ? Ui.RED : state == 1 ? Ui.GREEN : Ui.GOLD2;

        p.setStyle(Paint.Style.FILL);
        float pulse = state == 0 ? (float) Math.sin(t * Math.PI) : 0;
        p.setColor(Icons.alpha(accent, Math.round(18 * (1 - pulse * 0.6f))));
        cv.drawCircle(cx, cy, r * (1.35f + 0.25f * pulse), p);
        p.setColor(Ui.NAVY);
        cv.drawCircle(cx, cy, r, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.06f);
        p.setColor(Icons.alpha(accent, 35));
        RectF ring = new RectF(cx - r, cy - r, cx + r, cy + r);
        cv.drawOval(ring, p);
        p.setColor(accent);
        if (state == 0) cv.drawArc(ring, t * 360 - 90, 110, false, p);
        else cv.drawOval(ring, p);

        int g = state == 2 ? Ui.RED : (want || state == 0) ? Ui.GOLD1 : Icons.OFF_COLOR;
        if (kind == Cfg.WIFI) Icons.wifi(cv, cx, cy, r * 0.52f, g); else Icons.bt(cv, cx, cy, r * 0.52f, g);
        if (!want && state != 2) Icons.slash(cv, cx, cy, r * 0.52f, g, Ui.NAVY);

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Ui.bold);
        p.setTextSize(r * 0.3f);
        p.setColor(Ui.TEXT);
        String name = Cfg.name(kind);
        String title = state == 1 ? (want ? "تم تشغيل " : "تم إطفاء ") + name
                : state == 2 ? "تعذّر التبديل" : (want ? "جارٍ تشغيل " : "جارٍ إطفاء ") + name;
        cv.drawText(title, cx, cy + r * 1.9f, p);
        p.setTypeface(Ui.reg);
        p.setTextSize(r * 0.17f);
        p.setColor(Ui.MUTED);
        cv.drawText(state == 2 ? "افتح الإعدادات وبدّله يدويًا هذه المرة" : "لمسة", cx, cy + r * 2.35f, p);
    }
}
