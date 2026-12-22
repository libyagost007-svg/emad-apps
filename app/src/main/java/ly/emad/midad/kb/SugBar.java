package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.text.Suggester;

/** The suggestions bar above the keys: up to sug_count cells; the first suggestion on the right for Arabic, on the left for
 *  English; a phrase is shown in the accent colour. Tap = pick. */
public final class SugBar extends View {
    public interface Listener { void onPick(Suggester.Sug s); }

    static final float HEIGHT_DP = 42f;

    private Look look;

    void setLook(Look l) { look = l; invalidate(); }
    Listener listener;
    private final List<Suggester.Sug> items = new ArrayList<>();
    private final List<RectF> cells = new ArrayList<>();
    private boolean rtl = true;
    private int pressed = -1;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    public SugBar(Context c, Look look) {
        super(c);
        this.look = look;
        text.setTextAlign(Paint.Align.CENTER);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, Math.round(look.dp(HEIGHT_DP)));
    }

    void set(List<Suggester.Sug> list, int max, boolean rtl) {
        items.clear();
        if (list != null) for (Suggester.Sug s : list) {
            if (s == null || s.text == null || s.text.isEmpty()) continue;
            if (items.size() >= max) break;
            items.add(s);
        }
        this.rtl = rtl;
        pressed = -1;
        layoutCells();
        invalidate();
    }

    List<Suggester.Sug> items() { return new ArrayList<>(items); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); layoutCells(); }

    private void layoutCells() {
        cells.clear();
        int n = items.size();
        float w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        float h = getHeight() > 0 ? getHeight() : look.dp(HEIGHT_DP);
        if (n == 0 || w <= 0) return;
        float pad = look.dp(6), cw = (w - 2 * pad) / n;
        for (int i = 0; i < n; i++) {
            int slot = rtl ? n - 1 - i : i;
            cells.add(new RectF(pad + slot * cw, 0, pad + (slot + 1) * cw, h));
        }
    }

    /** Centre of suggestion i in this view's coordinates. */
    RectF cell(int i) { return i >= 0 && i < cells.size() ? cells.get(i) : null; }

    @Override protected void onDraw(Canvas c) {
        if (!look.themed()) c.drawColor(look.bg); // a theme's background is the keyboard column's background
        if (cells.size() != items.size()) layoutCells();
        float ts = look.dp(17);
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            Suggester.Sug s = items.get(i);
            RectF r = cells.get(i);
            if (i == pressed) {
                tmp.set(r.left + look.dp(2), r.top + look.dp(4), r.right - look.dp(2), r.bottom - look.dp(4));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            text.setColor(s.kind == Suggester.Sug.PHRASE ? look.barAccent : look.barText);
            text.setTextSize(ts);
            text.setFakeBoldText(i == 0);
            CharSequence t = TextUtils.ellipsize(s.text, text, r.width() - look.dp(10), TextUtils.TruncateAt.END);
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(t, 0, t.length(), r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, text);
            if (i < items.size() - 1) {
                // separator on the side of the next cell
                RectF nx = cells.get(i + 1);
                float x = nx.left > r.left ? r.right : r.left;
                fill.setColor(look.barSep);
                c.drawRect(x - look.dp(0.5f), r.top + look.dp(12), x + look.dp(0.5f), r.bottom - look.dp(12), fill);
            }
        }
    }

    private int at(float x) {
        for (int i = 0; i < cells.size(); i++) { RectF r = cells.get(i); if (x >= r.left && x < r.right) return i; }
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = at(e.getX());
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0 && at(e.getX()) != pressed) { pressed = -1; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: {
                int i = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && i < items.size() && at(e.getX()) == i && listener != null) listener.onPick(items.get(i));
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
        }
        return true;
    }
}
