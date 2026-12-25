package ly.emad.madd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** شريط رفيع يمتلئ من اليمين. يتحرك مع السحب الأفقي أو الضغطة، ويترك السحب الرأسي للستارة. */
final class Line extends View {
    interface Move { void to(float part, boolean end); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private float part, x0, y0;
    private boolean down, moving;
    private Shader fill;
    private Move move;

    Line(Context c, String name, Move m) {
        super(c);
        d = Ui.dpf(c, 1);
        move = m;
        setContentDescription(name);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    float part() { return part; }
    boolean busy() { return down; }
    void set(float v) { v = Math.max(0, Math.min(1, v)); if (down || Math.abs(v - part) < .001f) return; part = v; invalidate(); }

    private float edge() { return 11 * d; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { fill = new LinearGradient(w, 0, 0, 0, Ui.AQUA, Ui.PEARL, Shader.TileMode.CLAMP); }

    @Override protected void onDraw(Canvas k) {
        float t = (moving ? 5 : 3.5f) * d, y = getHeight() / 2f, a = edge(), b = getWidth() - edge(), x = b - (b - a) * part;
        p.setShader(null); p.setColor(Ui.HAIR);
        k.drawRoundRect(a, y - t, b, y + t, t, t, p);
        p.setShader(fill); p.setColor(0xFFFFFFFF);
        k.drawRoundRect(x, y - t, b, y + t, t, t, p);
        p.setShader(null); p.setColor(0x40000000);
        k.drawCircle(x, y + d, (moving ? 11.5f : 10) * d, p);
        p.setColor(Ui.PEARL);
        k.drawCircle(x, y, (moving ? 11 : 9.5f) * d, p);
    }

    private void at(float x, boolean end) {
        float a = edge(), b = getWidth() - edge();
        part = Math.max(0, Math.min(1, (b - x) / Math.max(1, b - a)));
        invalidate();
        if (move != null) move.to(part, end);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); down = true; moving = false; return true;
            case MotionEvent.ACTION_MOVE:
                if (!moving && Math.abs(e.getX() - x0) > 6 * d && Math.abs(e.getX() - x0) > Math.abs(e.getY() - y0)) { moving = true; getParent().requestDisallowInterceptTouchEvent(true); }
                if (moving) at(e.getX(), false);
                return true;
            case MotionEvent.ACTION_UP: down = false; if (moving || Math.abs(e.getY() - y0) < 9 * d) at(e.getX(), true); moving = false; invalidate(); return true;
            case MotionEvent.ACTION_CANCEL: if (moving && move != null) move.to(part, true); down = moving = false; invalidate(); return true;
        }
        return true;
    }

    // لقارئ الشاشة: شريط بنسبة، يزيد وينقص
    @Override public CharSequence getAccessibilityClassName() { return "android.widget.SeekBar"; }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, part * 100));
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }
    @Override public boolean performAccessibilityAction(int a, Bundle b) {
        if (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || a == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            part = Math.max(0, Math.min(1, part + (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? .1f : -.1f)));
            invalidate(); if (move != null) move.to(part, true); return true;
        }
        return super.performAccessibilityAction(a, b);
    }
}
