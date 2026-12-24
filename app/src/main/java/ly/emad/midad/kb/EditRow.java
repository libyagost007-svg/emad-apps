package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

/** «تحديد الكل / نسخ / لصق» above the bar, as white pills like the Samsung keyboard he sent (3.1.1). Shown while the setting
 *  {@code edit_row} is on («في خيار يخفيهم ويفعلهم»). Pills start at the reading start (the right in Arabic). */
final class EditRow extends View {
    interface Runner { void run(String cmd); }

    static final String[][] ITEMS = {{Cmd.SELECT_ALL, "تحديد الكل"}, {Cmd.COPY, "نسخ"}, {Cmd.PASTE, "لصق"}, {Cmd.TEXT_MENU, "الكلمة"}};
    static final float HEIGHT_DP = 44f;

    private Look look;
    Runner runner;
    private boolean rtl = true;
    private final RectF[] cells = new RectF[ITEMS.length];
    private int pressed = -1;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF t2 = new RectF();

    EditRow(Context c, Look look) {
        super(c);
        this.look = look;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setSoundEffectsEnabled(false);
    }

    void setLook(Look l) { look = l; requestLayout(); invalidate(); }

    void setRtl(boolean r) { if (r != rtl) { rtl = r; layoutCells(); invalidate(); } }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, Math.round(look.dp(HEIGHT_DP)));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); layoutCells(); }

    private void layoutCells() {
        float w = getWidth(), h = getHeight();
        if (w <= 0) return;
        text.setTypeface(look.font);
        text.setTextSize(look.dp(14));
        float x = look.dp(8), ph = h - look.dp(10), icon = look.dp(16), gap = look.dp(8);
        for (int i = 0; i < ITEMS.length; i++) {
            float pw = look.dp(14) + icon + look.dp(6) + text.measureText(ITEMS[i][1]) + look.dp(16);
            float l = rtl ? w - x - pw : x;
            cells[i] = new RectF(l, (h - ph) / 2f, l + pw, (h + ph) / 2f);
            x += pw + gap;
        }
    }

    /** Centre of item i (screen-relative coordinates are added by the caller). */
    RectF cell(int i) { return i >= 0 && i < cells.length ? cells[i] : null; }

    @Override protected void onDraw(Canvas c) {
        if (!look.themed()) c.drawColor(look.bg);
        if (cells[0] == null) layoutCells();
        if (cells[0] == null) return;
        text.setTypeface(look.font);
        text.setTextSize(look.dp(14));
        boolean dk = look.dark && !look.themed();
        int body = dk ? 0xFF3A3C41 : 0xFFFFFFFF, fg = dk ? 0xFFF1F3F4 : 0xFF1F2023;
        for (int i = 0; i < ITEMS.length; i++) {
            RectF r = cells[i];
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(i == pressed ? look.pressed : body);
            c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fill);
            float icon = look.dp(16);
            float ix = rtl ? r.right - look.dp(14) - icon / 2f : r.left + look.dp(14) + icon / 2f;
            drawIcon(c, ITEMS[i][0], ix, r.centerY(), icon, fg);
            text.setColor(fg);
            Paint.FontMetrics fm = text.getFontMetrics();
            float y = r.centerY() - (fm.ascent + fm.descent) / 2f;
            if (rtl) { text.setTextAlign(Paint.Align.RIGHT); c.drawText(ITEMS[i][1], ix - icon / 2f - look.dp(6), y, text); }
            else { text.setTextAlign(Paint.Align.LEFT); c.drawText(ITEMS[i][1], ix + icon / 2f + look.dp(6), y, text); }
        }
    }

    private void drawIcon(Canvas c, String cmd, float cx, float cy, float s, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(color);
        stroke.setStrokeWidth(Math.max(1.3f, s * 0.09f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        float h = s / 2f;
        switch (cmd) {
            case Cmd.SELECT_ALL: {
                // dotted square with a small square inside
                stroke.setPathEffect(new android.graphics.DashPathEffect(new float[]{s * 0.1f, s * 0.1f}, 0));
                t2.set(cx - h, cy - h * 0.8f, cx + h, cy + h * 0.8f);
                c.drawRect(t2, stroke);
                stroke.setPathEffect(null);
                t2.set(cx - h * 0.4f, cy - h * 0.3f, cx + h * 0.4f, cy + h * 0.3f);
                c.drawRect(t2, stroke);
                break;
            }
            case Cmd.COPY: {
                t2.set(cx - h * 0.45f, cy - h * 0.85f, cx + h * 0.85f, cy + h * 0.55f);
                c.drawRoundRect(t2, s * 0.08f, s * 0.08f, stroke);
                c.drawLine(cx - h * 0.85f, cy - h * 0.45f, cx - h * 0.85f, cy + h * 0.9f, stroke);
                c.drawLine(cx - h * 0.85f, cy + h * 0.9f, cx + h * 0.45f, cy + h * 0.9f, stroke);
                break;
            }
            case Cmd.TEXT_MENU: {
                // 3.1.6 «الكلمة»: a short word line with a text cursor through its middle
                c.drawLine(cx - h * 0.95f, cy + h * 0.45f, cx + h * 0.95f, cy + h * 0.45f, stroke);
                c.drawLine(cx - h * 0.95f, cy - h * 0.1f, cx - h * 0.2f, cy - h * 0.1f, stroke);
                c.drawLine(cx + h * 0.35f, cy - h * 0.1f, cx + h * 0.95f, cy - h * 0.1f, stroke);
                c.drawLine(cx + h * 0.08f, cy - h * 0.85f, cx + h * 0.08f, cy + h * 0.75f, stroke);
                break;
            }
            default: {
                t2.set(cx - h * 0.8f, cy - h * 0.8f, cx + h * 0.8f, cy + h);
                c.drawRoundRect(t2, s * 0.1f, s * 0.1f, stroke);
                t2.set(cx - h * 0.35f, cy - h, cx + h * 0.35f, cy - h * 0.55f);
                c.drawRoundRect(t2, s * 0.05f, s * 0.05f, stroke);
                c.drawLine(cx - h * 0.25f, cy + h * 0.15f, cx + h * 1.1f, cy + h * 0.15f, stroke);
                c.drawLine(cx - h * 0.25f, cy + h * 0.15f, cx + h * 0.1f, cy - h * 0.2f, stroke);
                c.drawLine(cx - h * 0.25f, cy + h * 0.15f, cx + h * 0.1f, cy + h * 0.5f, stroke);
            }
        }
    }

    private int at(float x, float y) {
        for (int i = 0; i < cells.length; i++) if (cells[i] != null && x >= cells[i].left && x <= cells[i].right) return i;
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: pressed = at(e.getX(), e.getY()); invalidate(); return true;
            case MotionEvent.ACTION_MOVE: if (pressed >= 0 && at(e.getX(), e.getY()) != pressed) { pressed = -1; invalidate(); } return true;
            case MotionEvent.ACTION_UP: {
                int i = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && at(e.getX(), e.getY()) == i && runner != null) runner.run(ITEMS[i][0]);
                return true;
            }
            case MotionEvent.ACTION_CANCEL: pressed = -1; invalidate(); return true;
        }
        return true;
    }
}
