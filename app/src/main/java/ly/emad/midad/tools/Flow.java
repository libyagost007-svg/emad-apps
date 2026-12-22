package ly.emad.midad.tools;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Wrapping row layout (chips that flow onto new lines), right-to-left. */
final class Flow extends ViewGroup {
    private final int gap;
    Flow(Context c, int gapPx) { super(c); gap = gapPx; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws) - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams lp = v.getLayoutParams();
            v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST),
                    lp != null && lp.height > 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (x > 0 && x + v.getMeasuredWidth() > w) { x = 0; y += lineH + gap; lineH = 0; }
            x += v.getMeasuredWidth() + gap;
            lineH = Math.max(lineH, v.getMeasuredHeight());
        }
        setMeasuredDimension(MeasureSpec.getSize(ws), y + lineH + getPaddingTop() + getPaddingBottom());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = getPaddingTop(), lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
            if (x > 0 && x + cw > w) { x = 0; y += lineH + gap; lineH = 0; }
            int right = r - l - getPaddingRight() - x; // RTL
            v.layout(right - cw, y, right, y + ch);
            x += cw + gap;
            lineH = Math.max(lineH, ch);
        }
    }
}
