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
    public interface Listener { void onPick(Suggester.Sug s); default void onTool(String cmd) { } default void onClipClose(Suggester.Sug s) { } }

    /** When there is no suggestion the bar shows these so the clipboard, emoji and settings he asked for are always one tap away
     *  (the default layout of his screenshot has no key for them). */
    static final String[] TOOLS = {Cmd.CLIPBOARD, Cmd.EMOJI, Cmd.SETTINGS};
    private final List<RectF> toolCells = new ArrayList<>();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF t2 = new RectF();
    private int pressedTool = -1;
    private final RectF closeCell = new RectF();
    private boolean pressedClose;

    private boolean clipShown() { return items.size() == 1 && items.get(0).kind == Suggester.Sug.CLIP; }

    /** The × of the newest copy, or null. */
    RectF closeCell() { return clipShown() && !closeCell.isEmpty() ? closeCell : null; }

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
        float h = look.dp(HEIGHT_DP);
        // the newest copy is as tall as a key (his words: «نبيها تبان بنفس حجم زر كيبورد»): the bar grows while it shows
        if (clipShown() && keyH > 0) h = Math.max(h, keyH + look.dp(2));
        setMeasuredDimension(w, Math.round(h));
    }

    /** Height of a drawn key (px), so the newest copy can be as tall. */
    private float keyH;
    void setKeyHeight(float px) { if (px != keyH) { keyH = px; requestLayout(); } }

    void set(List<Suggester.Sug> list, int max, boolean rtl) {
        boolean wasClip = clipShown();
        items.clear();
        if (list != null) for (Suggester.Sug s : list) {
            if (s == null || s.text == null || s.text.isEmpty()) continue;
            if (items.size() >= max) break;
            items.add(s);
        }
        this.rtl = rtl;
        pressed = -1;
        if (wasClip != clipShown()) requestLayout();
        layoutCells();
        invalidate();
    }

    List<Suggester.Sug> items() { return new ArrayList<>(items); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); layoutCells(); }

    private void layoutCells() {
        cells.clear();
        toolCells.clear();
        {
            float w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
            float h = getHeight() > 0 ? getHeight() : look.dp(HEIGHT_DP);
            float cw = look.dp(52), pad = look.dp(6);
            for (int i = 0; i < TOOLS.length && w > 0; i++) {
                // RTL: tools start at the right edge; LTR: at the left edge
                float l = rtl ? w - pad - (i + 1) * cw : pad + i * cw;
                toolCells.add(new RectF(l, 0, l + cw, h));
            }
        }
        int n = items.size();
        float w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        float h = getHeight() > 0 ? getHeight() : look.dp(HEIGHT_DP);
        if (n == 0 || w <= 0) return;
        closeCell.setEmpty();
        if (clipShown()) {
            // the newest copy: one long cell as tall as the bar (about a key's height), and a × of the same height at its end
            float pad = look.dp(4), xw = h - look.dp(2);
            float l = pad, r = w - pad;
            if (rtl) { closeCell.set(l, look.dp(1), l + xw, h - look.dp(1)); l += xw + pad; }
            else { closeCell.set(r - xw, look.dp(1), r, h - look.dp(1)); r -= xw + pad; }
            cells.add(new RectF(l, look.dp(1), r, h - look.dp(1)));
            return;
        }
        float pad = look.dp(6), cw = (w - 2 * pad) / n;
        for (int i = 0; i < n; i++) {
            int slot = rtl ? n - 1 - i : i;
            cells.add(new RectF(pad + slot * cw, 0, pad + (slot + 1) * cw, h));
        }
    }

    /** Tool i's cell while the bar shows tools (no suggestions), else null. */
    RectF toolCell(int i) { return items.isEmpty() && i >= 0 && i < toolCells.size() ? toolCells.get(i) : null; }

    /** Centre of suggestion i in this view's coordinates. */
    RectF cell(int i) { return i >= 0 && i < cells.size() ? cells.get(i) : null; }

    @Override protected void onDraw(Canvas c) {
        text.setTypeface(look.font);
        if (!look.themed()) c.drawColor(look.bg); // a theme's background is the keyboard column's background
        if (cells.size() != items.size()) layoutCells();
        if (items.isEmpty()) { drawTools(c); return; }
        if (clipShown()) { drawClip(c); return; }
        float ts = look.dp(17);
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            Suggester.Sug s = items.get(i);
            RectF r = cells.get(i);
            if (i == pressed) {
                tmp.set(r.left + look.dp(2), r.top + look.dp(4), r.right - look.dp(2), r.bottom - look.dp(4));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            text.setColor(s.kind == Suggester.Sug.PHRASE || s.kind == Suggester.Sug.EMOJI_X ? look.barAccent : look.barText);
            text.setTextSize(ts);
            text.setTypeface(i == 0 ? look.fontBold : look.font);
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

    /** The newest copy: 📋 + its start, in a key-shaped cell, and × to close it. */
    private void drawClip(Canvas c) {
        if (cells.isEmpty()) return;
        RectF r = cells.get(0);
        float rad = look.dp(7);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(pressed == 0 ? look.pressed : (look.key & 0x00FFFFFF) | 0xFF000000);
        c.drawRoundRect(r, rad, rad, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(look.dp(1.2f));
        stroke.setColor(look.accent);
        c.drawRoundRect(r, rad, rad, stroke);
        text.setColor(look.keyText);
        text.setTextSize(look.dp(16));
        text.setTypeface(look.font);
        String icon = "📋";
        float iw = text.measureText(icon) + look.dp(8);
        float avail = r.width() - iw - look.dp(16);
        CharSequence t = TextUtils.ellipsize(items.get(0).text, text, Math.max(10, avail), TextUtils.TruncateAt.END);
        Paint.FontMetrics fm = text.getFontMetrics();
        float y = r.centerY() - (fm.ascent + fm.descent) / 2f;
        text.setTextAlign(Paint.Align.LEFT);
        float tw = text.measureText(t, 0, t.length());
        float total = iw + tw;
        float x0 = r.centerX() - total / 2f;
        if (rtl) {
            c.drawText(t, 0, t.length(), x0, y, text);
            c.drawText(icon, x0 + tw + look.dp(8), y, text);
        } else {
            c.drawText(icon, x0, y, text);
            c.drawText(t, 0, t.length(), x0 + iw, y, text);
        }
        text.setTextAlign(Paint.Align.CENTER);
        if (!closeCell.isEmpty()) {
            fill.setColor(pressedClose ? look.pressed : (look.cmdKey & 0x00FFFFFF) | 0xFF000000);
            c.drawRoundRect(closeCell, rad, rad, fill);
            stroke.setColor(look.keyText);
            stroke.setStrokeWidth(look.dp(2));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            float cx = closeCell.centerX(), cy = closeCell.centerY(), d = look.dp(6.5f);
            c.drawLine(cx - d, cy - d, cx + d, cy + d, stroke);
            c.drawLine(cx - d, cy + d, cx + d, cy - d, stroke);
        }
    }

    private void drawTools(Canvas c) {
        if (toolCells.size() != TOOLS.length) layoutCells();
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < toolCells.size(); i++) {
            RectF r = toolCells.get(i);
            if (i == pressedTool) {
                tmp.set(r.left + look.dp(4), r.top + look.dp(5), r.right - look.dp(4), r.bottom - look.dp(5));
                fill.setColor(look.pressed & 0x66FFFFFF);
                c.drawRoundRect(tmp, look.dp(10), look.dp(10), fill);
            }
            int fg = look.barText;
            stroke.setColor(fg);
            fill.setColor(fg);
            float s = look.dp(18), cx = r.centerX(), cy = r.centerY();
            stroke.setStrokeWidth(Math.max(1.5f, s * 0.11f));
            switch (TOOLS[i]) {
                case Cmd.CLIPBOARD: {
                    float w = s * 0.8f, hh = s;
                    t2.set(cx - w / 2f, cy - hh / 2f + s * 0.08f, cx + w / 2f, cy + hh / 2f + s * 0.08f);
                    c.drawRoundRect(t2, s * 0.1f, s * 0.1f, stroke);
                    t2.set(cx - w / 4f, cy - hh / 2f - s * 0.06f, cx + w / 4f, cy - hh / 2f + s * 0.18f);
                    c.drawRoundRect(t2, s * 0.06f, s * 0.06f, fill);
                    break;
                }
                case Cmd.EMOJI: {
                    float rr = s * 0.5f;
                    c.drawCircle(cx, cy, rr, stroke);
                    c.drawCircle(cx - rr * 0.35f, cy - rr * 0.2f, rr * 0.1f, fill);
                    c.drawCircle(cx + rr * 0.35f, cy - rr * 0.2f, rr * 0.1f, fill);
                    t2.set(cx - rr * 0.5f, cy - rr * 0.25f, cx + rr * 0.5f, cy + rr * 0.55f);
                    c.drawArc(t2, 20, 140, false, stroke);
                    break;
                }
                default: {
                    float rr = s * 0.38f;
                    c.drawCircle(cx, cy, rr, stroke);
                    c.drawCircle(cx, cy, rr * 0.35f, stroke);
                    for (int a = 0; a < 8; a++) {
                        double t = a * Math.PI / 4;
                        c.drawLine(cx + (float) Math.cos(t) * rr, cy + (float) Math.sin(t) * rr,
                                cx + (float) Math.cos(t) * rr * 1.4f, cy + (float) Math.sin(t) * rr * 1.4f, stroke);
                    }
                }
            }
        }
    }

    private int toolAt(float x) {
        if (!items.isEmpty()) return -1;
        for (int i = 0; i < toolCells.size(); i++) { RectF r = toolCells.get(i); if (x >= r.left && x < r.right) return i; }
        return -1;
    }

    private int at(float x) {
        for (int i = 0; i < cells.size(); i++) { RectF r = cells.get(i); if (x >= r.left && x < r.right) return i; }
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressedClose = closeCell() != null && closeCell.contains(e.getX(), Math.max(closeCell.top, Math.min(closeCell.bottom - 1, e.getY())));
                if (pressedClose) { pressed = -1; pressedTool = -1; invalidate(); return true; }
                pressedTool = toolAt(e.getX());
                pressed = at(e.getX());
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0 && at(e.getX()) != pressed) { pressed = -1; invalidate(); }
                if (pressedTool >= 0 && toolAt(e.getX()) != pressedTool) { pressedTool = -1; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: {
                if (pressedClose) {
                    pressedClose = false;
                    invalidate();
                    RectF cc = closeCell();
                    if (cc != null && e.getX() >= cc.left && e.getX() <= cc.right && listener != null) listener.onClipClose(items.get(0));
                    return true;
                }
                int ti = pressedTool;
                pressedTool = -1;
                if (ti >= 0 && toolAt(e.getX()) == ti && listener != null) { invalidate(); listener.onTool(TOOLS[ti]); return true; }
                int i = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && i < items.size() && at(e.getX()) == i && listener != null) listener.onPick(items.get(i));
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                pressedTool = -1;
                pressedClose = false;
                invalidate();
                return true;
        }
        return true;
    }
}
