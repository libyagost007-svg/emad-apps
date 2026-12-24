package ly.emad.rasaili;

import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * تأثير «الفقاعة»: الرسالة تطلع من خانة الكتابة لمكانها بارتداد خفيف، بعدها دائرة لين تأكد الشبكة،
 * بعدها علامة صح. لو ما انبعتتش: الفقاعة حمرا وتهتز.
 * الحركة شكل بس: الإرسال ما يستناهاش، ولو حركات النظام مطفية ما يتحرك شي.
 */
final class SendFx {
    private SendFx() { }

    static final long RISE_MS = 560, SHAKE_MS = 400, CHECK_MS = 300, SPIN_MAX_MS = 30_000;

    static boolean on() { return ValueAnimator.areAnimatorsEnabled(); }

    /** الفقاعة تطلع من مكان خانة الكتابة لمكانها: فوق شوية (9dp) وترجع تحت (3dp) وتستقر. */
    static void rise(View bubble, View from) {
        if (!on() || bubble == null || from == null) return;
        bubble.setVisibility(View.INVISIBLE);
        bubble.post(() -> {
            int[] b = new int[2], f = new int[2];
            bubble.getLocationOnScreen(b);
            from.getLocationOnScreen(f);
            float dx = (f[0] + from.getWidth()) - (b[0] + bubble.getWidth());
            float dy = f[1] - b[1];
            if (bubble.getHeight() == 0 || Math.abs(dy) > bubble.getRootView().getHeight()) { bubble.setVisibility(View.VISIBLE); return; }
            float up = -Ui.dp(bubble.getContext(), 9), down = Ui.dp(bubble.getContext(), 3);
            PropertyValuesHolder x = PropertyValuesHolder.ofKeyframe(View.TRANSLATION_X,
                    Keyframe.ofFloat(0f, dx), Keyframe.ofFloat(0.7f, 0f), Keyframe.ofFloat(1f, 0f));
            PropertyValuesHolder y = PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                    Keyframe.ofFloat(0f, dy), Keyframe.ofFloat(0.7f, up), Keyframe.ofFloat(0.87f, down), Keyframe.ofFloat(1f, 0f));
            ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(bubble, x, y).setDuration(RISE_MS);
            a.setInterpolator(new DecelerateInterpolator());
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) { bubble.setTranslationX(0); bubble.setTranslationY(0); }
                @Override public void onAnimationCancel(android.animation.Animator an) { bubble.setTranslationX(0); bubble.setTranslationY(0); }
            });
            bubble.setVisibility(View.VISIBLE);
            a.start();
        });
    }

    /** رسالة ما انبعتتش: تهتز مرة وحدة. */
    static void shake(View v) {
        if (!on() || v == null) return;
        float d = Ui.dp(v.getContext(), 7);
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0, -d, d, -d, d, 0).setDuration(SHAKE_MS);
        v.post(a::start);
    }

    /** دائرة تدور لين تأكد الشبكة. تقف بعد 30 ثانية (توفير بطارية) وتقف لما تختفي من الشاشة. */
    static final class Spinner extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ObjectAnimator spin;

        Spinner(Context c, int color) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(color);
            setContentDescription("جارٍ الإرسال");
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!on()) return;
            spin = ObjectAnimator.ofFloat(this, View.ROTATION, 0f, 360f).setDuration(800);
            spin.setInterpolator(new LinearInterpolator());
            spin.setRepeatCount((int) (SPIN_MAX_MS / 800));
            spin.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (spin != null) { spin.cancel(); spin = null; }
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), sw = s * 0.14f;
            p.setStrokeWidth(sw);
            RectF r = new RectF((getWidth() - s) / 2 + sw, (getHeight() - s) / 2 + sw, (getWidth() + s) / 2 - sw, (getHeight() + s) / 2 - sw);
            c.drawArc(r, -90, 280, false, p);
        }
    }

    /** علامة صح تنرسم مرة وحدة لما الشبكة تأكد إنها طلعت. */
    static final class Check extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path(), part = new Path();
        private float frac;

        Check(Context c, int color, boolean animate) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(color);
            frac = animate && on() ? 0f : 1f;
            setContentDescription("أُرسلت");
            if (frac < 1f) {
                ValueAnimator a = ValueAnimator.ofFloat(0f, 1f).setDuration(CHECK_MS);
                a.addUpdateListener(an -> { frac = (float) an.getAnimatedValue(); invalidate(); });
                post(a::start);
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            p.setStrokeWidth(s * 0.14f);
            path.reset();
            path.moveTo(w / 2 - s * 0.3f, h / 2);
            path.lineTo(w / 2 - s * 0.08f, h / 2 + s * 0.22f);
            path.lineTo(w / 2 + s * 0.32f, h / 2 - s * 0.22f);
            PathMeasure pm = new PathMeasure(path, false);
            part.reset();
            float len = 0;
            do { len += pm.getLength(); } while (pm.nextContour());
            pm.setPath(path, false);
            float want = len * frac, done = 0;
            do {
                float l = pm.getLength();
                if (want > done) pm.getSegment(0, Math.min(l, want - done), part, true);
                done += l;
            } while (pm.nextContour());
            c.drawPath(part, p);
        }
    }
}
