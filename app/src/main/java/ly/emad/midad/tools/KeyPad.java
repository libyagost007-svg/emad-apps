package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.theme.KTheme;

/** Grid of keyboard-style keys (drawn with the theme's key painter) for the text-edit pad, calculator and similar panels. */
final class KeyPad extends View {
    static final class Cell {
        final String id, label, icon; final int role; final float weight; boolean repeat, on;
        final RectF r = new RectF(); int row, col;
        Cell(String id, String label, String icon, int role, float weight) { this.id = id; this.label = label; this.icon = icon; this.role = role; this.weight = weight; }
        Cell repeat() { repeat = true; return this; }
    }

    interface Listener { void onKey(Cell c); }

    private final KTheme t;
    private final List<List<Cell>> rows = new ArrayList<>();
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private Cell pressed;
    private float labelSp = 11.5f, bigSp = 22f, iconDp = 22f, gapX = 3f, gapY = 4.2f;
    private final Runnable rep = new Runnable() { @Override public void run() { if (pressed != null && pressed.repeat && listener != null) { listener.onKey(pressed); postDelayed(this, 60); } } };

    KeyPad(Context c, KTheme t) { super(c); this.t = t; tp.setTextAlign(Paint.Align.CENTER); gapY = t.rowGapDp() * 0.8f; gapX = t.keyInsetDp(); }

    KeyPad sizes(float labelSp, float bigSp, float iconDp) { this.labelSp = labelSp; this.bigSp = bigSp; this.iconDp = iconDp; return this; }

    void addRow(Cell... cells) { List<Cell> l = new ArrayList<>(); for (Cell c : cells) l.add(c); rows.add(l); layoutCells(); }
    void setListener(Listener l) { listener = l; }
    void clear() { rows.clear(); }

    Cell find(String id) { for (List<Cell> r : rows) for (Cell c : r) if (c.id.equals(id)) return c; return null; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layoutCells(); }

    private void layoutCells() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0 || rows.isEmpty()) return;
        float rh = h / (float) rows.size();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int r = 0; r < rows.size(); r++) {
            List<Cell> row = rows.get(r);
            float tot = 0; for (Cell c : row) tot += c.weight;
            float x = 0;
            for (int i = 0; i < row.size(); i++) {
                Cell c = row.get(i);
                float cw = w * c.weight / tot;
                if (rtl) c.r.set(w - x - cw, r * rh, w - x, (r + 1) * rh); else c.r.set(x, r * rh, x + cw, (r + 1) * rh);
                c.row = r; c.col = i;
                x += cw;
            }
        }
    }

    @Override protected void onDraw(Canvas cv) {
        Context c = getContext();
        float gx = Ui.dp(c, gapX), gy = Ui.dp(c, gapY);
        for (List<Cell> row : rows) for (Cell k : row) {
            RectF r = new RectF(k.r.left + gx, k.r.top + gy, k.r.right - gx, k.r.bottom - gy);
            int role = k.on ? KTheme.ROLE_ACCENT : k.role;
            t.drawKey(c, cv, r, role, k == pressed ? 1f : 0f, k.row, k.col);
            int col = t.labelColor(role, k.row, k.col);
            boolean both = k.icon != null && k.label != null && !k.label.isEmpty();
            float ic = Ui.dp(c, iconDp);
            if (k.icon != null) {
                float cy = both ? r.centerY() - Ui.dp(c, 7) : r.centerY();
                ToolIcons.draw(cv, k.icon, r.centerX(), cy, both ? ic * 0.9f : ic, col);
            }
            if (k.label != null && !k.label.isEmpty()) {
                tp.setColor(col);
                tp.setTypeface(Ui.face(t, k.label, false));
                tp.setTextSize(Ui.dp(c, both ? labelSp : (k.label.length() <= 2 ? bigSp : labelSp + 2)));
                Paint.FontMetrics fm = tp.getFontMetrics();
                float cy = both ? r.centerY() + Ui.dp(c, 12) : r.centerY() - (fm.ascent + fm.descent) / 2f;
                String s = k.label;
                float max = r.width() - Ui.dp(c, 4);
                while (tp.measureText(s) > max && tp.getTextSize() > Ui.dp(c, 8)) tp.setTextSize(tp.getTextSize() - 1);
                cv.drawText(s, r.centerX(), cy, tp);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = hit(e.getX(), e.getY());
                if (pressed != null) {
                    Ui.tap(this);
                    if (pressed.repeat) { if (listener != null) listener.onKey(pressed); postDelayed(rep, 400); }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed != null && !pressed.r.contains(e.getX(), e.getY()) && !pressed.repeat) { pressed = null; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(rep);
                if (pressed != null && !pressed.repeat && listener != null) listener.onKey(pressed);
                pressed = null; invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(rep); pressed = null; invalidate(); return true;
        }
        return super.onTouchEvent(e);
    }

    private Cell hit(float x, float y) {
        for (List<Cell> r : rows) for (Cell c : r) if (c.r.contains(x, y)) return c;
        return null;
    }
}
