package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Compact keyboard used inside panels to type into a Field (search boxes, passwords, template fields). */
final class MiniKeys extends View {
    interface Listener { void onEnter(); }

    private static final String DEL = "\b", SHIFT = "\u21E7", ENTER = "\n", LANG = "\u0001", NUM = "\u0002", SPACE = " ";
    private static final String[][] AR = {
            {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
            {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"},
            {"ذ", "ئ", "ء", "ؤ", "ر", "ى", "ة", "و", "ز", "ظ", "د", DEL}};
    private static final String[][] EN = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {SHIFT, "z", "x", "c", "v", "b", "n", "m", DEL}};
    private static final String[][] NUMS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"@", "#", "%", "&", "-", "+", "(", ")", "/", "_"},
            {"*", "\"", "'", ":", ";", "!", "?", "{", "}", DEL}};

    private static final class K { String v, label; RectF r = new RectF(); int role, row, col; }

    private final Host h;
    private final KTheme t;
    private final List<K> keys = new ArrayList<>();
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Field target;
    private Listener listener;
    private String enterLabel = "تم";
    private int page; // 0 letters, 1 numbers
    private boolean arabic, shift;
    private K pressed;
    private final Runnable repeat = new Runnable() { @Override public void run() { if (pressed != null && DEL.equals(pressed.v)) { fire(pressed); postDelayed(this, 60); } } };

    MiniKeys(Host h) {
        super(h.ctx());
        this.h = h;
        t = h.theme();
        arabic = !"en".equals(h.lang());
        tp.setTextAlign(Paint.Align.CENTER);
    }

    void setTarget(Field f) {
        if (target != null) target.setActive(false);
        target = f;
        if (f != null) f.setActive(true);
        if (f != null && f.masked()) { /* keep page */ }
    }

    Field target() { return target; }

    void setListener(String enterLabel, Listener l) { this.enterLabel = enterLabel; listener = l; build(); invalidate(); }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { build(); }

    private void build() {
        keys.clear();
        int w = getWidth(), hh = getHeight();
        if (w == 0 || hh == 0) return;
        String[][] rows = page == 1 ? NUMS : arabic ? AR : EN;
        float rowH = hh / 4f;
        float unit = w / (float) (arabic && page == 0 ? 11 : 10);
        for (int r = 0; r < 3; r++) {
            String[] row = rows[r];
            float total = 0;
            for (String s : row) total += weight(s);
            float kw = Math.min(unit, w / total);
            float x0 = (w - kw * total) / 2f;
            boolean rtl = arabic && page == 0;
            float x = rtl ? w - x0 : x0;
            for (int i = 0; i < row.length; i++) {
                K k = new K(); k.v = row[i]; k.row = r; k.col = i;
                float ww = kw * weight(row[i]);
                if (rtl) { k.r.set(x - ww, r * rowH, x, (r + 1) * rowH); x -= ww; }
                else { k.r.set(x, r * rowH, x + ww, (r + 1) * rowH); x += ww; }
                k.role = DEL.equals(k.v) || SHIFT.equals(k.v) ? 1 : 0;
                k.label = label(k.v);
                keys.add(k);
            }
        }
        // bottom row: [123|abc] [lang] [, ] [space] [.] [enter]
        String[] b = {NUM, LANG, arabic ? "،" : ",", SPACE, ".", ENTER};
        float[] bw = {1.3f, 1.2f, 1f, 4.3f, 1f, 2.2f};
        float tot = 0; for (float f : bw) tot += f;
        float u = w / tot, x = 0;
        for (int i = 0; i < b.length; i++) {
            K k = new K(); k.v = b[i]; k.row = 3; k.col = i;
            k.r.set(x, 3 * rowH, x + u * bw[i], hh); x += u * bw[i];
            k.role = ENTER.equals(k.v) ? 2 : SPACE.equals(k.v) ? 3 : (NUM.equals(k.v) || LANG.equals(k.v)) ? 1 : 0;
            k.label = label(k.v);
            keys.add(k);
        }
    }

    private float weight(String s) { return DEL.equals(s) || SHIFT.equals(s) ? 1.4f : 1f; }

    private String label(String v) {
        if (NUM.equals(v)) return page == 1 ? (arabic ? "أبج" : "ABC") : "123";
        if (LANG.equals(v)) return arabic ? "EN" : "ع";
        if (SPACE.equals(v)) return arabic ? "مسافة" : "space";
        if (ENTER.equals(v)) return enterLabel;
        if (shift && v.length() == 1 && Character.isLetter(v.charAt(0)) && !arabic) return v.toUpperCase();
        return v;
    }

    @Override protected void onDraw(Canvas c) {
        float gapX = Ui.dp(getContext(), 2.6f), gapY = Ui.dp(getContext(), 3.4f);
        for (K k : keys) {
            RectF r = new RectF(k.r.left + gapX, k.r.top + gapY, k.r.right - gapX, k.r.bottom - gapY);
            t.drawKey(getContext(), c, r, k.role, k == pressed ? 1f : 0f, k.row, k.col);
            int col = t.labelColor(k.role, k.row, k.col);
            if (DEL.equals(k.v)) { ToolIcons.draw(c, "backspace", r.centerX(), r.centerY(), Ui.dp(getContext(), 20), col); continue; }
            if (SHIFT.equals(k.v)) { ToolIcons.draw(c, "up", r.centerX(), r.centerY(), Ui.dp(getContext(), 20), shift ? t.accent : col); continue; }
            boolean small = k.label.length() > 1;
            tp.setColor(col);
            tp.setTypeface(Ui.face(t, k.label, small && k.role != 0));
            tp.setTextSize(Ui.dp(getContext(), small ? 14 : 19));
            Paint.FontMetrics fm = tp.getFontMetrics();
            c.drawText(k.label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, tp);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                pressed = find(e.getX(), e.getY());
                if (pressed != null) {
                    Ui.tap(this);
                    if (DEL.equals(pressed.v)) { fire(pressed); postDelayed(repeat, 380); }
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                K k = find(e.getX(), e.getY());
                if (k != pressed && pressed != null && !DEL.equals(pressed.v)) { pressed = k; invalidate(); }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                removeCallbacks(repeat);
                if (pressed != null && !DEL.equals(pressed.v)) fire(pressed);
                pressed = null;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(repeat); pressed = null; invalidate(); return true;
        }
        return super.onTouchEvent(e);
    }

    private K find(float x, float y) {
        for (K k : keys) if (k.r.contains(x, y)) return k;
        return null;
    }

    private void fire(K k) {
        String v = k.v;
        if (NUM.equals(v)) { page = page == 1 ? 0 : 1; build(); invalidate(); return; }
        if (LANG.equals(v)) { arabic = !arabic; page = 0; shift = false; build(); invalidate(); return; }
        if (SHIFT.equals(v)) { shift = !shift; build(); invalidate(); return; }
        if (ENTER.equals(v)) { if (listener != null) listener.onEnter(); return; }
        if (target == null) return;
        if (DEL.equals(v)) { target.backspace(); return; }
        String s = v;
        if (shift && !arabic && page == 0) { s = v.toUpperCase(); shift = false; build(); invalidate(); }
        target.insert(s);
    }
}
