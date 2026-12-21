package ly.emad.zil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** رسم أعمدة بسيط وفخم للإحصائيات. */
final class Bars extends View {
    private final float[] values;
    private final String[] labels;
    private final int color;
    private final String unit;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG),
            label = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);

    Bars(Context c, float[] values, String[] labels, int color, String unit) {
        super(c);
        this.values = values; this.labels = labels; this.color = color; this.unit = unit;
        bar.setColor(color);
        track.setColor(Ui.LINE2);
        label.setColor(Ui.MUTED);
        label.setTextSize(Ui.dp(c, 11));
        label.setTypeface(Ui.med);
        label.setTextAlign(Paint.Align.CENTER);
        num.setColor(Ui.SOFT);
        num.setTextSize(Ui.dp(c, 11));
        num.setTypeface(Ui.bold);
        num.setTextAlign(Paint.Align.CENTER);
        float total = 0;
        for (float v : values) total += v;
        setContentDescription("رسم بياني، المجموع " + Math.round(total));
    }

    @Override protected void onDraw(Canvas cv) {
        int n = values.length;
        float w = getWidth(), h = getHeight();
        float bottom = h - Ui.dp(getContext(), 20), top = Ui.dp(getContext(), 18);
        float slot = w / n, bw = Math.min(slot * 0.6f, Ui.dp(getContext(), 26));
        float max = 0;
        for (float v : values) max = Math.max(max, v);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float r = Math.min(bw / 2, Ui.dp(getContext(), 6));
        for (int i = 0; i < n; i++) {
            int idx = rtl ? n - 1 - i : i; // الأقدم يمين في العربي
            float cx = slot * i + slot / 2;
            cv.drawRoundRect(new RectF(cx - bw / 2, top, cx + bw / 2, bottom), r, r, track);
            float v = values[idx];
            if (max > 0 && v > 0) {
                float y = bottom - (bottom - top) * (v / max);
                cv.drawRoundRect(new RectF(cx - bw / 2, Math.min(y, bottom - r * 2), cx + bw / 2, bottom), r, r, bar);
                if (n <= 7) cv.drawText(Math.round(v) + (unit.isEmpty() ? "" : " " + unit), cx, Math.min(y, bottom - r * 2) - Ui.dp(getContext(), 5), num);
            }
            if (labels[idx] != null && !labels[idx].isEmpty()) cv.drawText(labels[idx], cx, h - Ui.dp(getContext(), 4), label);
        }
    }
}
