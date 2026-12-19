package ly.emad.miqat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** منتقي ألوان حر: مربع التشبع والسطوع وشريط الدرجات. */
final class ColorPicker {
    private ColorPicker() { }

    static void show(Activity a, String title, int initial, IntConsumer done) {
        Ui.init(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dpi(a, 18);
        box.setPadding(pad, pad, pad, Ui.dpi(a, 6));
        box.setBackground(Ui.round(a, Ui.NAVY, Ui.GOLD3, 1, 22));

        TextView head = Ui.text(a, title, 18, Ui.bold, Ui.GOLD1);
        box.addView(head);

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View sw = new View(a);
        TextView hex = Ui.text(a, "", 15, Ui.med, Ui.TEXT);
        hex.setPadding(Ui.dpi(a, 12), 0, 0, 0);
        row.addView(sw, new LinearLayout.LayoutParams(Ui.dpi(a, 34), Ui.dpi(a, 34)));
        row.addView(hex);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = Ui.dpi(a, 14);
        box.addView(row, rp);

        final int[] cur = {initial | 0xFF000000};
        Hsv hsv = new Hsv(a, cur[0], c -> {
            cur[0] = c;
            sw.setBackground(Ui.round(a, c, Ui.GOLD2, 1, 17));
            hex.setText(String.format("#%06X", c & 0xFFFFFF));
        });
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, Ui.dpi(a, 250));
        hp.topMargin = Ui.dpi(a, 14);
        box.addView(hsv, hp);

        LinearLayout btns = new LinearLayout(a);
        btns.setGravity(Gravity.END);
        TextView cancel = Ui.text(a, "إلغاء", 16, Ui.med, Ui.MUTED);
        TextView ok = Ui.text(a, "اختيار", 16, Ui.bold, Ui.INK);
        int p = Ui.dpi(a, 12);
        cancel.setPadding(p * 2, p, p * 2, p);
        ok.setPadding(p * 2, p, p * 2, p);
        ok.setBackground(Ui.grad(a, Ui.GOLD1, Ui.GOLD2, 14, android.graphics.drawable.GradientDrawable.Orientation.TL_BR));
        btns.addView(cancel);
        btns.addView(ok);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dpi(a, 16);
        bp.bottomMargin = Ui.dpi(a, 12);
        box.addView(btns, bp);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        AlertDialog d = new AlertDialog.Builder(a).setView(box).create();
        cancel.setOnClickListener(v -> d.dismiss());
        ok.setOnClickListener(v -> { done.accept(cur[0]); d.dismiss(); });
        d.show();
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    }

    static final class Hsv extends View {
        private final float[] hsv = new float[3];
        private final IntConsumer change;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF sq = new RectF(), bar = new RectF();
        private boolean onBar;

        Hsv(Context c, int initial, IntConsumer change) {
            super(c);
            this.change = change;
            Color.colorToHSV(initial, hsv);
            change.accept(initial);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float bh = Ui.dp(getContext(), 26), gap = Ui.dp(getContext(), 14);
            sq.set(0, 0, w, h - bh - gap);
            bar.set(0, h - bh, w, h);
        }

        @Override protected void onDraw(Canvas cv) {
            float rad = Ui.dp(getContext(), 14);
            int hue = Color.HSVToColor(new float[]{hsv[0], 1, 1});
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(sq.left, 0, sq.right, 0, Color.WHITE, hue, Shader.TileMode.CLAMP));
            cv.drawRoundRect(sq, rad, rad, p);
            p.setShader(new LinearGradient(0, sq.top, 0, sq.bottom, 0x00000000, Color.BLACK, Shader.TileMode.CLAMP));
            cv.drawRoundRect(sq, rad, rad, p);
            int[] hues = new int[7];
            for (int i = 0; i < 7; i++) hues[i] = Color.HSVToColor(new float[]{i * 60f % 360, 1, 1});
            p.setShader(new LinearGradient(bar.left, 0, bar.right, 0, hues, null, Shader.TileMode.CLAMP));
            cv.drawRoundRect(bar, bar.height() / 2, bar.height() / 2, p);
            p.setShader(null);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(getContext(), 3));
            p.setColor(Color.WHITE);
            float x = sq.left + hsv[1] * sq.width(), y = sq.top + (1 - hsv[2]) * sq.height();
            cv.drawCircle(x, y, Ui.dp(getContext(), 10), p);
            float hx = bar.left + hsv[0] / 360f * bar.width();
            cv.drawCircle(hx, bar.centerY(), bar.height() / 2 + Ui.dp(getContext(), 2), p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                onBar = e.getY() > sq.bottom;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            float fx = Math.max(0, Math.min(1, (e.getX() - sq.left) / sq.width()));
            if (onBar) hsv[0] = Math.min(359.9f, fx * 360f);
            else {
                hsv[1] = fx;
                hsv[2] = 1 - Math.max(0, Math.min(1, (e.getY() - sq.top) / sq.height()));
            }
            change.accept(Color.HSVToColor(hsv));
            invalidate();
            return true;
        }
    }
}
