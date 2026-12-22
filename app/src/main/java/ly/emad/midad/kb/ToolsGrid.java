package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** "كل الأدوات" panel: grid of the tools that are not on the bar (tap = run, long-press = add to the bar). Owner: kb. */
final class ToolsGrid extends ScrollView {
    interface Listener { void onGridTool(String id); void onGridAdd(String id); }

    private final Grid grid;

    ToolsGrid(Context c, KTheme t, List<String> ids, Set<String> on, Listener l) {
        super(c);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        grid = new Grid(c, t, ids, on, l);
        addView(grid);
    }

    void appendState(StringBuilder b) { grid.appendState(b, getScrollY()); }

    static final class Grid extends View {
        private final KTheme theme;
        private final List<String> ids;
        private final Set<String> on;
        private final Listener l;
        private final float d;
        private final List<RectF> cells = new ArrayList<>();
        private final List<String> labels = new ArrayList<>();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final boolean rtl;
        private int down = -1;
        private boolean longDone;
        private float dx0, dy0;
        private final Handler h = new Handler(Looper.getMainLooper());
        private final Runnable lp = this::longPress;

        private void longPress() { if (down >= 0 && l != null) { longDone = true; l.onGridAdd(ids.get(down)); } }
        private final String hint;

        Grid(Context c, KTheme t, List<String> ids, Set<String> on, Listener l) {
            super(c);
            theme = t; this.ids = ids; this.on = on; this.l = l;
            d = c.getResources().getDisplayMetrics().density;
            rtl = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == LAYOUT_DIRECTION_RTL;
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(11.5f * c.getResources().getDisplayMetrics().scaledDensity);
            hint = ids.isEmpty() ? "كل الأدوات في الشريط. اضغط مطولاً على أداة في الشريط لتحريكها أو إزالتها."
                    : "اضغط مطولاً على أداة لإضافتها إلى الشريط.";
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            int cols = Math.max(3, (int) (w / (76 * d)));
            float cw = (w - 16 * d) / cols, ch = 76 * d;
            cells.clear(); labels.clear();
            float top = 30 * d;
            for (int i = 0; i < ids.size(); i++) {
                int r = i / cols, col = i % cols;
                int vc = rtl ? cols - 1 - col : col;
                float x = 8 * d + vc * cw, y = top + r * ch;
                cells.add(new RectF(x, y, x + cw, y + ch));
                labels.add(TextUtils.ellipsize(Tools.label(ids.get(i)), tp, cw - 6 * d, TextUtils.TruncateAt.END).toString());
            }
            int rows = (ids.size() + cols - 1) / cols;
            int hh = (int) (top + rows * ch + 12 * d);
            setMeasuredDimension(w, Math.max(hh, MeasureSpec.getMode(hs) == MeasureSpec.UNSPECIFIED ? hh : 0));
        }

        @Override protected void onDraw(Canvas c) {
            tp.setColor(theme.hint);
            c.drawText(hint, getWidth() / 2f, 18 * d, tp);
            for (int i = 0; i < cells.size(); i++) {
                RectF r = cells.get(i);
                boolean sel = on != null && on.contains(ids.get(i));
                float cx = r.centerX(), cy = r.top + 26 * d;
                float rad = 22 * d;
                fill.setColor(sel ? theme.selected : theme.key);
                if (i == down) fill.setColor(sel ? theme.selected : theme.keyPressed);
                c.drawCircle(cx, cy, rad, fill);
                Tools.drawIcon(c, ids.get(i), cx, cy, 22 * d, sel ? theme.accentText : theme.toolbarIcon);
                tp.setColor(theme.text);
                c.drawText(labels.get(i), cx, r.top + 64 * d, tp);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = -1; longDone = false; dx0 = e.getX(); dy0 = e.getY();
                    for (int i = 0; i < cells.size(); i++) if (cells.get(i).contains(e.getX(), e.getY())) down = i;
                    if (down >= 0) h.postDelayed(lp, 450);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getX() - dx0, e.getY() - dy0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        h.removeCallbacks(lp);
                        if (down >= 0) { down = -1; invalidate(); }
                        return false;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    h.removeCallbacks(lp);
                    if (down >= 0 && !longDone && l != null && cells.get(down).contains(e.getX(), e.getY())) l.onGridTool(ids.get(down));
                    down = -1;
                    invalidate();
                    return true;
                default:
                    h.removeCallbacks(lp);
                    down = -1;
                    invalidate();
                    return true;
            }
        }

        void appendState(StringBuilder b, int scrollY) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            for (int i = 0; i < cells.size(); i++) {
                RectF r = cells.get(i);
                b.append("grid\t").append(ids.get(i)).append('\t').append(Math.round(loc[0] + r.centerX())).append('\t')
                        .append(Math.round(loc[1] + r.top + 26 * d)).append('\n');
            }
        }
    }
}
