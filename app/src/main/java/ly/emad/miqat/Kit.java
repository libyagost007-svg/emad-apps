package ly.emad.miqat;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** عناصر الواجهة الفاخرة المشتركة: بطاقات، شرائح، أزرار اختيار، ألوان، ومعاينة الساعات. */
final class Kit {
    final Activity a;
    Kit(Activity a) { this.a = a; Ui.init(a); }

    int dp(float v) { return Ui.dpi(a, v); }

    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        c.setPadding(p, dp(14), p, dp(12));
        c.setBackground(Ui.round(a, Ui.NAVY, Ui.LINE, 1, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        parent.addView(c, lp);
        if (title != null) {
            TextView t = Ui.text(a, title, 16, Ui.bold, Ui.GOLD1);
            t.setPadding(0, 0, 0, dp(4));
            c.addView(t);
        }
        return c;
    }

    /** يُظهر العنصر بحركة صعود ناعمة. */
    void rise(View v, int delay) {
        v.setAlpha(0f);
        v.setTranslationY(dp(18));
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    /** ضغطة ناعمة: يصغر العنصر قليلاً ثم يعود. */
    @SuppressWarnings("ClickableViewAccessibility")
    void press(View v) {
        v.setOnTouchListener((x, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.95f).scaleY(0.95f).setDuration(110).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                x.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new OvershootInterpolator(2.2f)).start();
            return false;
        });
    }

    TextView goldButton(String s) {
        TextView b = Ui.text(a, s, 18, Ui.bold, Ui.INK);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(15), 0, dp(15));
        b.setBackground(Ui.grad(a, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR));
        b.setElevation(dp(6));
        press(b);
        return b;
    }

    void slider(LinearLayout card, String label, int min, int max, int val, String unit, IntConsumer set, Runnable changed) {
        LinearLayout head = new LinearLayout(a);
        head.setPadding(0, dp(10), 0, dp(2));
        TextView l = Ui.text(a, label, 15, Ui.med, Ui.TEXT);
        TextView v = Ui.text(a, val + unit, 15, Ui.bold, Ui.GOLD1);
        head.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(v);
        card.addView(head);
        SeekBar s = new SeekBar(a);
        s.setMax(max - min);
        s.setProgress(val - min);
        Ui.gold(s);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                set.accept(p + min);
                v.setText((p + min) + unit);
                changed.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { Ui.buzz(a, false); }
        });
        card.addView(s, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    void toggle(LinearLayout card, String label, boolean val, Consumer<Boolean> set) {
        Switch s = new Switch(a);
        s.setText(label);
        s.setTypeface(Ui.med);
        s.setTextSize(15);
        s.setTextColor(Ui.TEXT);
        s.setChecked(val);
        s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD1, Ui.MUTED}));
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD3, Ui.LINE}));
        s.setPadding(0, dp(10), 0, dp(10));
        s.setOnCheckedChangeListener((b, c) -> { Ui.buzz(a, false); set.accept(c); });
        card.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    /** صف أزرار اختيار واحد من عدة. */
    void chips(LinearLayout card, String label, String[] items, int sel, IntConsumer set) {
        if (label != null) {
            TextView l = Ui.text(a, label, 15, Ui.med, Ui.TEXT);
            l.setPadding(0, dp(10), 0, dp(8));
            card.addView(l);
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        hs.addView(row);
        List<TextView> all = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            TextView t = Ui.text(a, items[i], 14, Ui.bold, Ui.TEXT);
            t.setPadding(dp(16), dp(9), dp(16), dp(9));
            final int idx = i;
            t.setOnClickListener(v -> {
                Ui.buzz(a, false);
                for (int k = 0; k < all.size(); k++) paintChip(all.get(k), k == idx);
                set.accept(idx);
            });
            press(t);
            paintChip(t, i == sel);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            row.addView(t, lp);
            all.add(t);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(4);
        card.addView(hs, lp);
    }

    private void paintChip(TextView t, boolean on) {
        t.setTextColor(on ? Ui.INK : Ui.TEXT);
        t.setBackground(on ? Ui.grad(a, Ui.GOLD1, Ui.GOLD2, 50, GradientDrawable.Orientation.TL_BR)
                : Ui.round(a, Ui.NAVY2, Ui.LINE, 1, 50));
    }

    // ------------------------------------------------------------------ الألوان

    void swatches(LinearLayout card, String label, int[] colors, int val, IntConsumer set) {
        TextView l = Ui.text(a, label, 15, Ui.med, Ui.TEXT);
        l.setPadding(0, dp(10), 0, dp(8));
        card.addView(l);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(4));
        hs.addView(row);
        card.addView(hs);
        new Swatches(row, colors, val, set);
    }

    private final class Swatches {
        final LinearLayout row; final IntConsumer set; int current;
        final List<View> views = new ArrayList<>(); final List<Integer> colors = new ArrayList<>();
        View customView;

        Swatches(LinearLayout row, int[] cs, int val, IntConsumer set) {
            this.row = row; this.set = set; this.current = val;
            for (int c : cs) add(c);
            custom();
            refresh();
        }

        void add(int c) {
            View v = new View(a);
            v.setOnClickListener(x -> pick(c));
            int s = dp(36);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            lp.setMarginEnd(dp(10));
            row.addView(v, lp);
            press(v);
            views.add(v);
            colors.add(c);
        }

        void custom() {
            customView = new View(a) {
                final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas cv) {
                    super.onDraw(cv);
                    float w = getWidth(), h = getHeight();
                    p.setColor(isCustom() ? 0xFF000000 | ~current & 0xFFFFFF : Ui.GOLD1);
                    p.setStrokeWidth(Ui.dp(getContext(), 2.2f));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    cv.drawLine(w * 0.32f, h / 2, w * 0.68f, h / 2, p);
                    cv.drawLine(w / 2, h * 0.32f, w / 2, h * 0.68f, p);
                }
            };
            customView.setOnClickListener(x -> ColorPicker.show(a, "لون حر", current, this::pick));
            int s = dp(36);
            row.addView(customView, new LinearLayout.LayoutParams(s, s));
        }

        boolean isCustom() { return !colors.contains(current); }

        void pick(int c) {
            current = c;
            Ui.buzz(a, false);
            refresh();
            set.accept(c);
        }

        void refresh() {
            for (int i = 0; i < views.size(); i++) {
                int c = colors.get(i);
                boolean sel = c == current;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(c);
                g.setStroke(dp(sel ? 3 : 1), sel ? Ui.GOLD1 : Ui.LINE);
                views.get(i).setBackground(g);
                views.get(i).animate().scaleX(sel ? 1.12f : 1f).scaleY(sel ? 1.12f : 1f).setDuration(200).start();
            }
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(isCustom() ? current : Ui.NAVY2);
            g.setStroke(dp(isCustom() ? 3 : 1), isCustom() ? Ui.GOLD1 : Ui.GOLD3);
            customView.setBackground(g);
            customView.invalidate();
        }
    }

    // ------------------------------------------------------------------ معاينة الساعة

    /** يبني نفس الساعة التي ستظهر على الشاشة الرئيسية ويضعها داخل الحاوية. */
    View clock(ViewGroup host, Cfg cfg, int wDp, int hDp) {
        RemoteViews rv = Clock.build(a, cfg, wDp, hDp, 1f, null);
        View v = rv.apply(a, host);
        v.setClickable(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        host.removeAllViews();
        host.addView(v, new FrameLayout.LayoutParams(dp(wDp), dp(hDp), Gravity.CENTER));
        return v;
    }

    /** بطاقة واجهة في المعرض: معاينة حية مع اسمها. */
    LinearLayout tile(Face f, int boxDp, Runnable onClick) {
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout box = new FrameLayout(a);
        box.setBackground(new Backdrop(a, true));
        box.setClipToOutline(true);
        int inner = Math.round(boxDp * 0.86f);
        try { clock(box, Cfg.of(f.id), inner, inner); } catch (RuntimeException ignored) { }
        t.addView(box, new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        TextView n = Ui.text(a, f.name, 12.5f, Ui.med, Ui.TEXT);
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setPadding(0, dp(7), 0, 0);
        t.addView(n, new LinearLayout.LayoutParams(dp(boxDp), -2));
        t.setTag(box);
        t.setOnClickListener(v -> onClick.run());
        press(t);
        return t;
    }

    void select(LinearLayout tile, boolean on) {
        FrameLayout box = (FrameLayout) tile.getTag();
        ((Backdrop) box.getBackground()).selected = on;
        box.getBackground().invalidateSelf();
        tile.animate().scaleX(on ? 1.04f : 1f).scaleY(on ? 1.04f : 1f).setDuration(220).start();
    }

    /** خلفية تشبه شاشة الهاتف لتظهر الشفافية بوضوح. */
    static final class Backdrop extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float rad, stroke;
        private final boolean small;
        boolean selected;

        Backdrop(Context c, boolean small) {
            this.small = small;
            rad = Ui.dp(c, small ? 20 : 28);
            stroke = Ui.dp(c, 2);
        }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            RectF r = new RectF(b);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{0xFF3A4566, 0xFF1A2036, 0xFF4A3A55}, null, Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);
            cv.save();
            Path clip = new Path();
            clip.addRoundRect(r, rad, rad, Path.Direction.CW);
            cv.clipPath(clip);
            p.setShader(new RadialGradient(b.left + b.width() * 0.8f, b.top + b.height() * 0.15f, b.width() * 0.7f,
                    0x55E8C77E, 0x00E8C77E, Shader.TileMode.CLAMP));
            cv.drawRect(r, p);
            p.setShader(new RadialGradient(b.left + b.width() * 0.1f, b.bottom, b.width() * 0.8f,
                    0x553E7BFF, 0x003E7BFF, Shader.TileMode.CLAMP));
            cv.drawRect(r, p);
            p.setShader(null);
            if (!small) {
                p.setColor(0x14FFFFFF);
                float step = b.width() / 9f;
                p.setStrokeWidth(step * 0.16f);
                for (int i = -9; i < 18; i++) cv.drawLine(b.left + i * step, b.top, b.left + i * step + b.height(), b.bottom, p);
            }
            cv.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(selected ? stroke * 1.4f : stroke / 2);
            p.setColor(selected ? Ui.GOLD1 : Ui.LINE);
            float in = p.getStrokeWidth() / 2;
            cv.drawRoundRect(new RectF(r.left + in, r.top + in, r.right - in, r.bottom - in), rad, rad, p);
        }
        @Override public void setAlpha(int x) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void getOutline(android.graphics.Outline o) { o.setRoundRect(getBounds(), rad); }
    }
}
