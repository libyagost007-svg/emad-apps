package ly.emad.sada;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** عرض موجة صوتية مع مقبضي تحديد (بداية/نهاية) قابلين للسحب ومؤشّر تشغيل. */
public class WaveformView extends View {

    public interface OnSelChange { void onSel(float startFrac, float endFrac); }
    public interface OnSeek { void onSeek(float frac); }

    private float[] peaks = new float[0];
    private float startF = 0f, endF = 1f, playF = 0f;
    private int dragging = 0; // 0 لا شيء، 1 بداية، 2 نهاية
    private OnSelChange selCb;
    private OnSeek seekCb;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barSel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cutShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cutBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** أجزاء محذوفة (كسور من الطول): تنرسم باهتة بخلفية حمراء. */
    private float[][] cuts = new float[0][];
    public void setCuts(float[][] c) { cuts = c != null ? c : new float[0][]; invalidate(); }
    private boolean inCut(float f) { for (float[] c : cuts) if (f >= c[0] && f <= c[1]) return true; return false; }

    public WaveformView(Context c, AttributeSet a) {
        super(c, a);
        bar.setColor(Color.parseColor("#2E4166"));
        barSel.setColor(Color.parseColor("#D4AF6A"));     // ذهبي
        shade.setColor(Color.parseColor("#22D4AF6A"));
        handle.setColor(Color.parseColor("#D4AF6A"));
        handle.setStrokeWidth(dp(2.5f));
        cursor.setColor(Color.parseColor("#FFFFFF"));
        cursor.setStrokeWidth(dp(1.5f));
        cutShade.setColor(Color.parseColor("#33E5484D"));
        cutBar.setColor(Color.parseColor("#66E5484D"));
    }

    private boolean editable = true;
    /** false = وضع المشغّل: بدون مقابض، والجزء المسموع ذهبي. */
    public void setEditable(boolean e) { editable = e; invalidate(); }
    public void setSel(float s, float e) { startF = clamp(Math.min(s, e)); endF = clamp(Math.max(s, e)); invalidate(); }

    public void setOnSelChange(OnSelChange s) { selCb = s; }
    public void setOnSeek(OnSeek s) { seekCb = s; }
    public void setSamples(float[] p) { peaks = p != null ? p : new float[0]; invalidate(); }
    public void setPlay(float f) { playF = clamp(f); invalidate(); }
    public float startFrac() { return startF; }
    public float endFrac() { return endF; }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        int mid = h / 2;
        float barW = dp(2f), gap = dp(1.5f), step = barW + gap;
        int bars = (int) (w / step);
        if (bars <= 0) return;
        if (peaks.length == 0) {
            // قبل ما يخلص تحميل الصوت: خط هادئ بدل مساحة فاضية
            for (int i = 0; i < bars; i++) {
                float x = i * step + barW / 2;
                float bh = dp(1.5f) + (float) (dp(3f) * Math.abs(Math.sin(i * 0.35)));
                cv.drawLine(x, mid - bh, x, mid + bh, thick(bar));
            }
            return;
        }

        float sx = editable ? startF * w : 0, ex = editable ? endF * w : playF * w;
        for (float[] c : cuts) cv.drawRect(c[0] * w, 0, c[1] * w, h, cutShade);
        if (editable) cv.drawRect(sx, 0, ex, h, shade);

        for (int i = 0; i < bars; i++) {
            float x = i * step + barW / 2;
            int pi = (int) ((float) i / bars * peaks.length);
            if (pi >= peaks.length) pi = peaks.length - 1;
            float amp = peaks[pi];
            float bh = Math.max(dp(1f), amp * (h * 0.46f));
            Paint pnt = inCut(x / w) ? cutBar : (x >= sx && x <= ex) ? barSel : bar;
            cv.drawLine(x, mid - bh, x, mid + bh, pnt == barSel ? thick(pnt) : thick(pnt));
        }

        // مؤشّر التشغيل
        float px = playF * w;
        cv.drawLine(px, 0, px, h, cursor);

        // المقبضان
        if (editable) { drawHandle(cv, sx, h); drawHandle(cv, ex, h); }
    }

    private Paint thick(Paint p) { p.setStrokeWidth(dp(2f)); return p; }

    private void drawHandle(Canvas cv, float x, int h) {
        cv.drawLine(x, 0, x, h, handle);
        cv.drawCircle(x, dp(10), dp(7), handle);
        cv.drawCircle(x, h - dp(10), dp(7), handle);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int w = getWidth();
        if (w == 0) return false;
        float f = clamp(e.getX() / w);
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                float ds = Math.abs(f - startF), de = Math.abs(f - endF);
                float near = dp(28) / (float) w;
                if (!editable) { dragging = 0; if (seekCb != null) seekCb.onSeek(f); return true; }
                if (ds < de && ds < near) dragging = 1;
                else if (de <= ds && de < near) dragging = 2;
                else { dragging = 0; if (seekCb != null) seekCb.onSeek(f); }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!editable) { if (seekCb != null) seekCb.onSeek(f); return true; }
                if (dragging == 1) { startF = Math.min(f, endF - 0.005f); if (startF < 0) startF = 0; }
                else if (dragging == 2) { endF = Math.max(f, startF + 0.005f); if (endF > 1) endF = 1; }
                else return true;
                if (selCb != null) selCb.onSel(startF, endF);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = 0;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
