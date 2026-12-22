package ly.emad.midad.theme;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Colour picker: HSV wheel (hue by angle, saturation by radius), brightness in 0–6 steps, alpha, 22 quick swatches (spec §3.2). */
final class ColorPicker {
    private ColorPicker() { }

    static final int[] SWATCHES = {0xFFFFFFFF, 0xFFE5E5EA, 0xFF8E8E93, 0xFF3A3A3C, 0xFF1C1C1E, 0xFF000000, 0xFFFF3B30, 0xFFFF2D55, 0xFFFF9500,
            0xFFFFCC00, 0xFF34C759, 0xFF00C7BE, 0xFF32ADE6, 0xFF007AFF, 0xFF5856D6, 0xFFAF52DE, 0xFFA2845E, 0xFF04060F, 0xFF231B35, 0xFF10384A,
            0xFF24170F, 0xFFECEEFA};

    private static Bitmap checker;
    /** Checkerboard shader (6 dp cells, #B2B2BA / #E0E0E0) under translucent colours. */
    static Shader checker(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        int cell = Math.max(2, Math.round(6 * d));
        if (checker == null || checker.getWidth() != cell * 2) {
            checker = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(checker);
            k.drawColor(0xFFE0E0E0);
            Paint p = new Paint();
            p.setColor(0xFFB2B2BA);
            k.drawRect(0, 0, cell, cell, p);
            k.drawRect(cell, cell, cell * 2, cell * 2, p);
        }
        return new BitmapShader(checker, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    /** A round swatch view showing a colour over the checkerboard. */
    static final class Swatch extends View {
        int color;
        boolean ring;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), ck = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Ui ui;
        Swatch(Context c, Ui ui, int color) { super(c); this.ui = ui; this.color = color; ck.setShader(checker(c)); }
        @Override protected void onDraw(Canvas cv) {
            float r = Math.min(getWidth(), getHeight()) / 2f - ui.dp(2), cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (Col.a(color) < 255) cv.drawCircle(cx, cy, r, ck);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            cv.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ui.dp(ring ? 2.5f : 1));
            p.setColor(ring ? ui.accent : Col.alpha(ui.ink, 0.2f));
            cv.drawCircle(cx, cy, r, p);
        }
    }

    static void show(Context c, Ui ui, String title, int initial, IntConsumer done) {
        float[] hsv = new float[3];
        Color.colorToHSV(initial | 0xFF000000, hsv);
        int[] alpha = {Col.a(initial)};
        int[] cur = {initial};
        LinearLayout box = ui.col(16);
        box.addView(ui.tv(title, 18, ui.text, 600));
        Swatch preview = new Swatch(c, ui, initial);
        TextView hex = ui.tv(Col.hex(initial), 13, ui.muted, 500);
        LinearLayout top = ui.row();
        top.addView(preview, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        hex.setPadding(ui.dp(12), 0, 0, 0);
        top.addView(hex);
        box.addView(top, ui.margins(-1, -2, 0, 10, 0, 6));

        Runnable[] update = new Runnable[1];
        Wheel wheel = new Wheel(c, hsv, () -> update[0].run());
        box.addView(wheel, new LinearLayout.LayoutParams(-1, ui.dp(220)));
        LinearLayout bright = ui.slider("السطوع", 0, 6, Math.round(hsv[2] * 6), "", v -> { hsv[2] = v / 6f; wheel.invalidate(); update[0].run(); });
        box.addView(bright);
        LinearLayout al = ui.slider("الشفافية", 0, 100, Math.round(100 - alpha[0] / 2.55f), "%", v -> { alpha[0] = Math.round((100 - v) * 2.55f); update[0].run(); });
        box.addView(al);
        update[0] = () -> {
            cur[0] = Col.withA(Color.HSVToColor(hsv), alpha[0]);
            preview.color = cur[0];
            preview.invalidate();
            hex.setText(Col.hex(cur[0]));
        };
        GridLayout grid = new GridLayout(c);
        grid.setColumnCount(11);
        for (int s : SWATCHES) {
            Swatch sw = new Swatch(c, ui, s);
            sw.setOnClickListener(v -> {
                Color.colorToHSV(s, hsv);
                alpha[0] = 255;
                wheel.invalidate();
                update[0].run();
            });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.height = ui.dp(28);
            grid.addView(sw, gp);
        }
        box.addView(grid, ui.margins(-1, -2, 0, 10, 0, 6));
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(10), 0, 0);
        Dialog[] dl = new Dialog[1];
        btns.addView(ui.primary("حفظ", () -> { dl[0].dismiss(); done.accept(cur[0]); }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(ui.textBtn("إلغاء", () -> dl[0].dismiss()));
        box.addView(btns);
        dl[0] = ui.sheet(box);
        dl[0].show();
    }

    /** Hue/saturation wheel. */
    static final class Wheel extends View {
        final float[] hsv;
        final Runnable changed;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        Wheel(Context c, float[] hsv, Runnable changed) { super(c); this.hsv = hsv; this.changed = changed; knob.setStyle(Paint.Style.STROKE); }
        @Override protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 6;
            Shader sweep = new SweepGradient(cx, cy, new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000}, null);
            Shader rad = new RadialGradient(cx, cy, r, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            p.setShader(new ComposeShader(sweep, rad, PorterDuff.Mode.SRC_OVER));
            cv.drawCircle(cx, cy, r, p);
            dark.setColor(Col.withA(0, Math.round((1 - hsv[2]) * 255)));
            cv.drawCircle(cx, cy, r, dark);
            double a = Math.toRadians(hsv[0]);
            float kx = cx + (float) Math.cos(a) * hsv[1] * r, ky = cy + (float) Math.sin(a) * hsv[1] * r;
            knob.setStrokeWidth(getResources().getDisplayMetrics().density * 2.5f);
            knob.setColor(0xFFFFFFFF);
            cv.drawCircle(kx, ky, 10 * getResources().getDisplayMetrics().density, knob);
            knob.setColor(0x66000000);
            knob.setStrokeWidth(getResources().getDisplayMetrics().density);
            cv.drawCircle(kx, ky, 11.5f * getResources().getDisplayMetrics().density, knob);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 6;
            float dx = e.getX() - cx, dy = e.getY() - cy;
            double ang = Math.toDegrees(Math.atan2(dy, dx));
            if (ang < 0) ang += 360;
            hsv[0] = (float) ang;
            hsv[1] = Math.min(1f, (float) Math.hypot(dx, dy) / r);
            if (hsv[2] < 0.15f) hsv[2] = 1f;
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            changed.run();
            return true;
        }
    }
}
