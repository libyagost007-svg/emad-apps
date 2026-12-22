package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.List;

import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/**
 * Quick-actions row above the bar (prefs quick_row, quick_row_items). Measured from the original:
 * row 40 dp × toolbar size, 6 dp side padding, 6 dp between chips; each chip is a 32 dp pill in the key colour
 * (no shadow), 12 dp padding each side, a 16 dp icon and 13 sp text in the key-text colour, 6 dp between them.
 * Scrolls sideways, first item at the start side. Owner: surface.
 */
public final class QuickBar extends HorizontalScrollView {
    public interface Run { void onQuick(String id); }

    private final LinearLayout row;
    private final float d;
    private float size = 1f;
    private boolean rtl;

    public QuickBar(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPadding(Math.round(6 * d), 0, Math.round(6 * d), 0);
        addView(row, new LayoutParams(-2, -1));
    }

    /** Height of the row for a toolbar size factor (pref toolbar_size / 100). */
    public static int rowHeight(float density, float size) { return Math.round(40 * density * size); }

    /** rtl: same direction as the bar (system direction, flipped by toolbar_mirror). */
    public void set(KTheme t, List<String> items, float sizePct, boolean rtl, Run run) {
        size = sizePct;
        this.rtl = rtl;
        setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.removeAllViews();
        int gap = Math.round(6 * d);
        boolean first = true;
        for (String id : items) {
            Chip chip = new Chip(getContext(), t, id, run);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Math.round(32 * d * size));
            lp.setMarginStart(first ? 0 : gap);
            first = false;
            row.addView(chip, lp);
        }
    }

    /** Same row with our own labels (labels[i] for items[i]; an empty label draws the icon alone). Used by the text menu. */
    public void set(KTheme t, List<String> items, String[] labels, float sizePct, boolean rtl, Run run) {
        size = sizePct;
        this.rtl = rtl;
        setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.removeAllViews();
        int gap = Math.round(6 * d);
        for (int i = 0; i < items.size(); i++) {
            String id = items.get(i);
            Chip chip = new Chip(getContext(), t, id, run, labels != null && i < labels.length ? labels[i] : label(id));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Math.round(32 * d * size));
            lp.setMarginStart(i == 0 ? 0 : gap);
            row.addView(chip, lp);
        }
    }

    /** «chip» lines (prefix + id, screen centre) for the test state file. */
    public void appendState(StringBuilder b, String prefix) {
        int[] loc = new int[2];
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (!(v instanceof Chip) || v.getWidth() == 0) continue;
            v.getLocationOnScreen(loc);
            b.append("chip\t").append(prefix).append(((Chip) v).id).append('\t').append(loc[0] + v.getWidth() / 2).append('\t')
                    .append(loc[1] + v.getHeight() / 2).append('\n');
        }
    }

    static String label(String id) {
        try { return Tools.quickLabel(id); }
        catch (Throwable e) { return id.startsWith("t:") ? Tools.label(id.substring(2)) : Actions.name(id); }
    }

    /** Our glyph for a built-in quick action, or -1 (then the tools' icon is used). */
    static int icon(String id) {
        switch (id) {
            case "copy": case "copy_word": case "copy_all": return Icons.COPY;
            case "cut": case "cut_word": case "cut_all": return Icons.CUT;
            case "paste": return Icons.PASTE_TO;
            case "select_all": case "select_word": return Icons.SELECT_ALL;
            case "x:close": return Icons.CLOSE;
            case "delete_all": return Icons.CLEAR_ALL;
            case "undo": return Icons.UNDO;
            case "redo": return Icons.REDO;
            default: return -1;
        }
    }

    private final class Chip extends View {
        private final KTheme t;
        private final String id, text;
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private boolean pressed;

        Chip(Context c, KTheme t, String id, Run run) { this(c, t, id, run, label(id)); }

        Chip(Context c, KTheme t, String id, Run run, String text) {
            super(c);
            this.t = t;
            this.id = id;
            this.text = text == null ? "" : text;
            tp.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, c.getResources().getDisplayMetrics()));
            tp.setTypeface(Typeface.DEFAULT);
            tp.setColor(t.text);
            setOnClickListener(v -> run.onQuick(id));
            setContentDescription(this.text.isEmpty() && "x:close".equals(id) ? "إغلاق" : this.text);
            setTag("quick:" + id);
        }

        private float iconSize() { return 16 * d * size; }

        @Override protected void onMeasure(int w, int h) {
            float wd = text.isEmpty() ? 12 * d + iconSize() + 12 * d : 12 * d + iconSize() + 6 * d + tp.measureText(text) + 12 * d;
            setMeasuredDimension((int) Math.ceil(wd), MeasureSpec.getSize(h));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { pressed = true; invalidate(); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { pressed = false; invalidate(); }
            return super.onTouchEvent(e);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            r.set(0, 0, W, H);
            fill.setColor(pressed ? t.keyPressed : t.key);
            c.drawRoundRect(r, H / 2f, H / 2f, fill);
            float is = iconSize();
            float ix = rtl ? W - 12 * d - is / 2f : 12 * d + is / 2f;
            int ic = icon(id);
            if (ic >= 0) Icons.draw(c, ic, ix, H / 2f, is, t.text);
            else { try { Tools.drawQuickIcon(c, id, ix, H / 2f, is, t.text); } catch (Throwable ignored) { } }
            float tw = tp.measureText(text);
            float tx = rtl ? ix - is / 2f - 6 * d - tw : ix + is / 2f + 6 * d;
            tp.setTextAlign(Paint.Align.LEFT);
            c.drawText(text, tx, H / 2f - (tp.ascent() + tp.descent()) / 2f, tp);
        }
    }
}
