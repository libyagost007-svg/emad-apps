package ly.emad.roam.rased;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** رسومات «رصيد»: دائرة الإنترنت الباقي، وأعمدة الصرف اليومي. */
final class Views {
    private Views() { }

    /** دائرة ذهبية تتعبى للنسبة الباقية، والرقم في الوسط. */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
                big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float frac, shown;
        private String value = "—", unit = "";

        Ring(Context c) {
            super(c);
            float w = Ui.dp(c, 12);
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(w); track.setColor(Ui.TRACK);
            arc.setStyle(Paint.Style.STROKE); arc.setStrokeWidth(w); arc.setStrokeCap(Paint.Cap.ROUND);
            big.setColor(Ui.TXT); big.setTextAlign(Paint.Align.CENTER); big.setTypeface(Ui.bold); big.setTextSize(Ui.dp(c, 24));
            small.setColor(Ui.SUB); small.setTextAlign(Paint.Align.CENTER); small.setTypeface(Ui.reg); small.setTextSize(Ui.dp(c, 12));
            setContentDescription("الإنترنت المتبقي");
        }

        void set(float f, String v, String u) {
            frac = Math.max(0, Math.min(1, f));
            value = v; unit = u;
            setContentDescription("الإنترنت المتبقي " + v + " " + u);
            ValueAnimator a = ValueAnimator.ofFloat(0, frac);
            a.setDuration(900);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(x -> { shown = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override protected void onDraw(Canvas cv) {
            float pad = Ui.dp(getContext(), 8);
            RectF r = new RectF(pad, pad, getWidth() - pad, getHeight() - pad);
            cv.drawArc(r, 0, 360, false, track);
            arc.setShader(new LinearGradient(0, 0, getWidth(), getHeight(), 0xFFF6E3B0, 0xFFC9A35E, Shader.TileMode.CLAMP));
            if (shown > 0.003f) cv.drawArc(r, -90, 360 * shown, false, arc);
            float cy = getHeight() / 2f;
            cv.drawText(value, getWidth() / 2f, cy + Ui.dp(getContext(), 4), big);
            cv.drawText(unit, getWidth() / 2f, cy + Ui.dp(getContext(), 24), small);
        }
    }

    /** أعمدة صرف آخر 7 أيام، اليوم بالذهبي. */
    static final class Bars extends View {
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), lab = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double[] v = new double[7];
        private String[] labels = new String[7];

        Bars(Context c) {
            super(c);
            lab.setColor(Ui.SUB); lab.setTextAlign(Paint.Align.CENTER); lab.setTypeface(Ui.reg); lab.setTextSize(Ui.dp(c, 11));
        }

        void set(double[] values, String[] names) {
            v = values; labels = names;
            StringBuilder d = new StringBuilder("الاستهلاك في آخر 7 أيام: ");
            for (int i = 0; i < v.length; i++) d.append(labels[i]).append(' ').append(Alerts.size(v[i])).append("، ");
            setContentDescription(d);
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int n = v.length;
            if (n == 0) return;
            double max = 1;
            for (double x : v) max = Math.max(max, x);
            float gap = Ui.dp(getContext(), 8), labH = Ui.dp(getContext(), 18);
            float w = (getWidth() - gap * (n - 1)) / n, h = getHeight() - labH;
            for (int i = 0; i < n; i++) {
                // من اليمين للشمال: أقدم يوم يمين، اليوم شمال
                int pos = n - 1 - i;
                float x = pos * (w + gap);
                float bh = (float) Math.max(Ui.dp(getContext(), 3), v[i] / max * (h - Ui.dp(getContext(), 4)));
                bar.setColor(i == n - 1 ? Ui.GOLD : 0xFF3A3F48);
                cv.drawRoundRect(new RectF(x, h - bh, x + w, h), Ui.dp(getContext(), 6), Ui.dp(getContext(), 6), bar);
                if (labels[i] != null) cv.drawText(labels[i], x + w / 2, getHeight() - Ui.dp(getContext(), 3), lab);
            }
        }
    }
}
