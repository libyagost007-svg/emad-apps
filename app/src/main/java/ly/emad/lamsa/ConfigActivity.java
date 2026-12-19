package ly.emad.lamsa;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** شاشة تخصيص أداة واحدة: الحجم والألوان والشفافية، مع معاينة حية. */
public class ConfigActivity extends Activity {
    static final int[] BG_COLORS = {0xFF13224A, 0xFF07090F, 0xFF000000, 0xFFFFFFFF, 0xFF1D2A44, 0xFF3C3489,
            0xFF085041, 0xFF4A1B0C, 0xFF5A3E12, 0xFF2C2C2C};
    static final int[] IC_COLORS = {0xFFE8C77E, 0xFFF7E3A6, 0xFFFFFFFF, 0xFF85B7EB, 0xFF5DCAA5, 0xFFF0997B,
            0xFFED93B1, 0xFFAFA9EC, 0xFF000000, 0xFFC79A3E};

    private int id = AppWidgetManager.INVALID_APPWIDGET_ID, kind;
    private Cfg f;
    private boolean previewOn = true;
    private ImageView preview;
    private Swatches bgSw, icSw;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        kind = Widgets.kindOf(this, id);
        f = Cfg.load(this, kind, id);
        previewOn = Radio.isOn(this, kind);
        build();
    }

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dpi(this, 20);
        col.setPadding(pad, Ui.dpi(this, 28), pad, pad);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(col);

        col.addView(Ui.text(this, "تخصيص أداة " + Cfg.name(kind), 24, Ui.bold, Ui.GOLD1));
        TextView sub = Ui.text(this, "كل أداة لها إعداداتها الخاصة. المس الأيقونة في المعاينة لترى الحالتين.", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(0, Ui.dpi(this, 8), 0, 0);
        col.addView(sub);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(new Wallpaper(this));
        preview = new ImageView(this);
        preview.setOnClickListener(v -> { previewOn = !previewOn; Ui.buzz(this, false); render(); });
        stage.addView(preview, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dpi(this, 210));
        sp.topMargin = Ui.dpi(this, 18);
        col.addView(stage, sp);

        LinearLayout card = card(col);
        slider(card, "الحجم", 32, 128, f.size, "", v -> f.size = v);
        slider(card, "شفافية الخلفية", 0, 100, f.bgA, "%", v -> f.bgA = v);
        slider(card, "شفافية الأيقونة", 10, 100, f.icA, "%", v -> f.icA = v);

        LinearLayout c2 = card(col);
        bgSw = swatches(c2, "لون الخلفية", BG_COLORS, f.bg, v -> f.bg = v);
        icSw = swatches(c2, "لون الأيقونة", IC_COLORS, f.ic, v -> f.ic = v);

        LinearLayout c3 = card(col);
        toggle(c3, "إظهار كلمة الحالة (يعمل / مطفأ)", f.label, v -> f.label = v);
        toggle(c3, "إطار رفيع حول الأداة", f.border, v -> f.border = v);

        TextView save = Ui.text(this, "حفظ ووضع الأداة", 18, Ui.bold, Ui.INK);
        save.setGravity(Gravity.CENTER);
        save.setPadding(0, Ui.dpi(this, 16), 0, Ui.dpi(this, 16));
        save.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR));
        save.setOnClickListener(v -> save());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dpi(this, 22);
        col.addView(save, bp);

        setContentView(sv);
        render();
    }

    private void save() {
        f.save(this, kind, id);
        Widgets.update(this, AppWidgetManager.getInstance(this), kind, id);
        WatchService.ensure(this);
        Ui.buzz(this, true);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        finish();
    }

    private void render() {
        preview.setImageBitmap(Icons.render(this, kind, previewOn, f));
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dpi(this, 16);
        c.setPadding(p, Ui.dpi(this, 6), p, Ui.dpi(this, 10));
        c.setBackground(Ui.round(this, Ui.NAVY, Ui.LINE, 1, 20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dpi(this, 14);
        parent.addView(c, lp);
        return c;
    }

    private void slider(LinearLayout card, String label, int min, int max, int val, String unit, IntConsumer set) {
        LinearLayout head = new LinearLayout(this);
        head.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 2));
        TextView l = Ui.text(this, label, 15, Ui.med, Ui.TEXT);
        TextView v = Ui.text(this, val + unit, 15, Ui.bold, Ui.GOLD1);
        head.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(v);
        card.addView(head);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(val - min);
        Ui.gold(s);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                set.accept(p + min);
                v.setText((p + min) + unit);
                render();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { Ui.buzz(ConfigActivity.this, false); }
        });
        card.addView(s, new LinearLayout.LayoutParams(-1, Ui.dpi(this, 40)));
    }

    private void toggle(LinearLayout card, String label, boolean val, java.util.function.Consumer<Boolean> set) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTypeface(Ui.med);
        s.setTextSize(15);
        s.setTextColor(Ui.TEXT);
        s.setChecked(val);
        s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD1, Ui.MUTED}));
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GOLD3, Ui.LINE}));
        s.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 12));
        s.setOnCheckedChangeListener((b, c) -> { set.accept(c); Ui.buzz(this, false); render(); });
        card.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private Swatches swatches(LinearLayout card, String label, int[] colors, int val, IntConsumer set) {
        TextView l = Ui.text(this, label, 15, Ui.med, Ui.TEXT);
        l.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 10));
        card.addView(l);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(row);
        card.addView(hs);
        Swatches s = new Swatches();
        s.row = row; s.set = set; s.current = val;
        for (int c : colors) s.add(c);
        s.custom();
        s.refresh();
        return s;
    }

    /** صف الألوان الجاهزة مع زر اللون الحر. */
    private final class Swatches {
        LinearLayout row;
        IntConsumer set;
        int current;
        final List<View> views = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        View customView;

        void add(int c) {
            View v = new View(ConfigActivity.this);
            v.setOnClickListener(x -> pick(c));
            int s = Ui.dpi(ConfigActivity.this, 36);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            lp.setMarginEnd(Ui.dpi(ConfigActivity.this, 10));
            row.addView(v, lp);
            views.add(v);
            colors.add(c);
        }

        void custom() {
            customView = new View(ConfigActivity.this) {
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
            customView.setOnClickListener(x -> ColorPicker.show(ConfigActivity.this, "لون حر", current, this::pick));
            int s = Ui.dpi(ConfigActivity.this, 36);
            row.addView(customView, new LinearLayout.LayoutParams(s, s));
        }

        boolean isCustom() { return !colors.contains(current); }

        void pick(int c) {
            current = c;
            set.accept(c);
            Ui.buzz(ConfigActivity.this, false);
            refresh();
            render();
        }

        void refresh() {
            Context ctx = ConfigActivity.this;
            for (int i = 0; i < views.size(); i++) {
                int c = colors.get(i);
                boolean sel = c == current;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(c);
                g.setStroke(Ui.dpi(ctx, sel ? 3 : 1), sel ? Ui.GOLD1 : Ui.LINE);
                views.get(i).setBackground(g);
            }
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(isCustom() ? current : Ui.NAVY2);
            g.setStroke(Ui.dpi(ctx, isCustom() ? 3 : 1), isCustom() ? Ui.GOLD1 : Ui.GOLD3);
            customView.setBackground(g);
            customView.invalidate();
        }
    }

    /** خلفية تشبه شاشة الهاتف لتظهر الشفافية بوضوح. */
    static final class Wallpaper extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float rad;
        Wallpaper(Context c) { rad = Ui.dp(c, 24); }

        @Override public void draw(Canvas cv) {
            android.graphics.Rect b = getBounds();
            android.graphics.RectF r = new android.graphics.RectF(b);
            p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{0xFF1E3A7A, 0xFF0B1630, 0xFF5A3E12}, null, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            p.setColor(0x22FFFFFF);
            float step = b.width() / 9f;
            cv.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            cv.clipPath(clip);
            for (int i = -9; i < 18; i++) {
                p.setStrokeWidth(step * 0.18f);
                cv.drawLine(b.left + i * step, b.top, b.left + i * step + b.height(), b.bottom, p);
            }
            cv.restore();
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
