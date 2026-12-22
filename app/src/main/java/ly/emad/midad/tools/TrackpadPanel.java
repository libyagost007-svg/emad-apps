package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Trackpad: drag to move the cursor, long-press then drag to select. */
final class TrackpadPanel {
    private TrackpadPanel() { }

    static void open(Host h) {
        Context c = h.ctx();
        KTheme t = h.theme();
        LinearLayout col = Ui.col(c);
        Pad pad = new Pad(h);
        LinearLayout.LayoutParams pp = Ui.lpm(Ui.MP, 0, Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 2));
        pp.weight = 1;
        col.addView(pad, pp);
        KeyPad row = new KeyPad(c, t);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.sizes(11.5f, 18, 19);
        int F = KTheme.ROLE_FN;
        row.addRow(new KeyPad.Cell("select_all", "تحديد الكل", "select_all", F, 1), new KeyPad.Cell("copy", "نسخ", "copy", F, 1),
                new KeyPad.Cell("cut", "قص", "cut", F, 1), new KeyPad.Cell("paste", "لصق", "paste", F, 1));
        row.setListener(k -> {
            if (k.id.equals("copy") || k.id.equals("cut")) Edit.copy(h, k.id.equals("cut"));
            else Edit.run(k.id, h);
            pad.selecting = false; pad.invalidate();
        });
        col.addView(row, Ui.lpm(Ui.MP, Ui.px(c, 52), Ui.px(c, 3), 0, Ui.px(c, 3), Ui.px(c, 3)));
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        root.setContent(col);
        h.showPanel(root, "لوحة اللمس");
    }

    static final class Pad extends View {
        private final Host h; private final KTheme t;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private float lx, ly, ax, ay, fx = -1, fy = -1;
        boolean selecting;
        private final float stepX, stepY;
        private final Runnable longPress = () -> { selecting = true; Ui.tap(this); invalidate(); };

        Pad(Host h) {
            super(h.ctx());
            this.h = h; t = h.theme();
            bg.setColor(Ui.card(t));
            dot.setColor(Ui.alpha(t.accent, 0.35f));
            tp.setColor(Ui.sub(t));
            tp.setTextSize(Ui.dp(h.ctx(), 13.5f));
            tp.setTypeface(t.arFont);
            stepX = Ui.dp(h.ctx(), 9);
            stepY = Ui.dp(h.ctx(), 20);
        }

        @Override protected void onDraw(Canvas c) {
            RectF r = new RectF(0, 0, getWidth(), getHeight());
            c.drawRoundRect(r, Ui.dp(getContext(), 14), Ui.dp(getContext(), 14), bg);
            String hint = selecting ? "اسحب لتحديد النص" : "حرّك إصبعك لتحريك المؤشر، أو اضغط مطوّلاً ثم اسحب للتحديد";
            int w = (int) (getWidth() - Ui.dp(getContext(), 40));
            if (w > 0) {
                StaticLayout sl = StaticLayout.Builder.obtain(hint, 0, hint.length(), tp, w).setAlignment(Layout.Alignment.ALIGN_CENTER).build();
                c.save();
                c.translate((getWidth() - w) / 2f, (getHeight() - sl.getHeight()) / 2f);
                sl.draw(c);
                c.restore();
            }
            if (fx >= 0) c.drawCircle(fx, fy, Ui.dp(getContext(), 22), dot);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    selecting = false;
                    lx = ax = e.getX(); ly = ay = e.getY(); fx = lx; fy = ly;
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float x = e.getX(), y = e.getY();
                    fx = x; fy = y;
                    if (Math.hypot(x - ax, y - ay) > Ui.dp(getContext(), 8)) removeCallbacks(longPress);
                    while (x - lx > stepX) { Edit.arrow(h, KeyEvent.KEYCODE_DPAD_RIGHT, selecting); lx += stepX; }
                    while (lx - x > stepX) { Edit.arrow(h, KeyEvent.KEYCODE_DPAD_LEFT, selecting); lx -= stepX; }
                    while (y - ly > stepY) { Edit.arrow(h, KeyEvent.KEYCODE_DPAD_DOWN, selecting); ly += stepY; }
                    while (ly - y > stepY) { Edit.arrow(h, KeyEvent.KEYCODE_DPAD_UP, selecting); ly -= stepY; }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    fx = fy = -1;
                    invalidate();
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
