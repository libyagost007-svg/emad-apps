package ly.emad.roam;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** شاشة ضبط زرّ الودجت: اختيار الخط والشكل واللون والأيقونة والخط والحجم والنص، مع معاينة حيّة. */
public class WidgetConfigActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private final WidgetCfg cfg = new WidgetCfg();
    private ImageView preview;
    private boolean previewOn = true;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        setResult(RESULT_CANCELED);
        Bundle ex = getIntent().getExtras();
        if (ex != null) widgetId = ex.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }

        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(26), dp(18), dp(30));
        sv.addView(col);
        root.addView(sv);
        setContentView(root);

        col.addView(new MainActivity.GoldTitle(this, "زرّ التبديل"));
        TextView sub = Ui.text(this, "ضغطة تقفل، وضغطة تفعّل. خصّص الزر كما يعجبك.", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(dp(4), dp(6), dp(4), dp(16));
        col.addView(sub);

        // المعاينة الحيّة
        FrameLayout pv = new FrameLayout(this);
        pv.setBackground(Ui.round(this, 0x12FFFFFF, 0x1AFFFFFF, 1, 22));
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        pv.addView(preview, plp);
        preview.setOnClickListener(v -> { previewOn = !previewOn; Ui.buzz(this, false); redraw(); });
        LinearLayout.LayoutParams pvl = new LinearLayout.LayoutParams(-1, dp(190));
        col.addView(pv, pvl);
        TextView hint = Ui.text(this, "اضغط المعاينة لترى حالتَي مفعّل/موقوف", 12, Ui.reg, 0xFF5D6A87);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(8), 0, dp(14));
        col.addView(hint);

        // الخط المستهدف
        col.addView(label("الخط"));
        List<String> names = new ArrayList<>();
        names.add("الخط المستهدف");
        for (Lines.Line l : Lines.load(this)) names.add(l.name);
        if (cfg.line == null) cfg.line = null;
        col.addView(chips(names.toArray(new String[0]), idxOfLine(names), i -> {
            cfg.line = i == 0 ? null : names.get(i);
            redraw();
        }));

        col.addView(label("الشكل"));
        col.addView(chips(WidgetCfg.SHAPE_AR, cfg.shape, i -> { cfg.shape = i; redraw(); }));

        col.addView(label("الأيقونة"));
        col.addView(chips(WidgetCfg.ICON_AR, cfg.icon, i -> { cfg.icon = i; redraw(); }));

        col.addView(label("لون التفعيل (٢٠ لونًا)"));
        col.addView(swatches());
        col.addView(customColorSection());

        col.addView(label("الخط (النص)"));
        col.addView(chips(WidgetCfg.FONT_AR, cfg.font, i -> { cfg.font = i; redraw(); }));

        col.addView(label("النص تحت الزر"));
        col.addView(chips(WidgetCfg.LABEL_AR, cfg.label, i -> { cfg.label = i; redraw(); }));

        col.addView(slider("حجم الزر", 44, 120, cfg.size, v -> { cfg.size = v; redraw(); }));
        col.addView(slider("حجم النص", 9, 20, cfg.textSize, v -> { cfg.textSize = v; redraw(); }));
        col.addView(slider("شفافية الأيقونة %", 20, 100, cfg.iconAlpha, v -> { cfg.iconAlpha = v; redraw(); }));
        col.addView(slider("شفافية خلفية الزر %", 20, 100, cfg.bgAlpha, v -> { cfg.bgAlpha = v; redraw(); }));

        // تأكيد قبل التنفيذ
        TextView conf = Ui.text(this, "طلب تأكيد قبل القفل/التفعيل", 14, Ui.med, Ui.TEXT);
        conf.setPadding(dp(6), dp(18), dp(6), dp(6));
        col.addView(conf);
        TextView confToggle = toggle(cfg.confirm, v -> { cfg.confirm = !cfg.confirm; ((TextView) v).setText(cfg.confirm ? "مفعّل" : "معطّل"); styleToggle((TextView) v, cfg.confirm); });
        col.addView(confToggle);

        TextView save = Ui.text(this, "إضافة الزر", 17, Ui.bold, Ui.INK);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.LEFT_RIGHT));
        MainActivity.press(save);
        save.setOnClickListener(v -> done());
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(56));
        sl.topMargin = dp(22);
        col.addView(save, sl);

        redraw();
    }

    private final java.util.List<View> swatchViews = new java.util.ArrayList<>();

    private View swatches() {
        swatchViews.clear();
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < WidgetCfg.ON_COLORS.length; i++) {
            if (i % 5 == 0) { row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); wrap.addView(row); }
            final int idx = i;
            int[] cc = WidgetCfg.ON_COLORS[i];
            View sw = new View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cc[0], cc[1]});
            g.setCornerRadius(dp(14));
            if (!cfg.custom && cfg.color == i) g.setStroke(dp(3), 0xFFFFFFFF);
            sw.setBackground(g);
            sw.setOnClickListener(v -> { cfg.custom = false; cfg.color = idx; refreshSwatches(); redraw(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(sw, lp);
            swatchViews.add(sw);
        }
        return wrap;
    }

    private void refreshSwatches() {
        for (int i = 0; i < swatchViews.size(); i++) {
            int[] cc = WidgetCfg.ON_COLORS[i];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cc[0], cc[1]});
            g.setCornerRadius(dp(14));
            if (!cfg.custom && cfg.color == i) g.setStroke(dp(3), 0xFFFFFFFF);
            swatchViews.get(i).setBackground(g);
        }
    }

    private View customColorSection() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, "أو لون مخصّص", 13, Ui.med, Ui.LABEL);
        t.setPadding(dp(6), dp(16), dp(6), dp(8));
        box.addView(t);
        LinearLayout prevRow = new LinearLayout(this);
        prevRow.setGravity(Gravity.CENTER_VERTICAL);
        View prev = new View(this);
        final GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cfg.cOn1, cfg.cOn2});
        pg.setCornerRadius(dp(12));
        prev.setBackground(pg);
        prevRow.addView(prev, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView use = Ui.text(this, "استخدام المخصّص", 13, Ui.med, Ui.GOLD1);
        use.setPadding(dp(14), 0, 0, 0);
        prevRow.addView(use);
        box.addView(prevRow);
        int[] rgb = {android.graphics.Color.red(cfg.cOn1), android.graphics.Color.green(cfg.cOn1), android.graphics.Color.blue(cfg.cOn1)};
        String[] lbls = {"أحمر", "أخضر", "أزرق"};
        for (int ch = 0; ch < 3; ch++) {
            final int c = ch;
            SeekBar sb = new SeekBar(this);
            sb.setMax(255); sb.setProgress(rgb[ch]);
            sb.getProgressDrawable().setTint(ch == 0 ? 0xFFFF6B7D : ch == 1 ? 0xFF6CE0A6 : 0xFF7FB4F0);
            sb.getThumb().setTint(0xFFFFFFFF);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int pr, boolean u) {
                    rgb[c] = pr;
                    cfg.cOn1 = android.graphics.Color.rgb(rgb[0], rgb[1], rgb[2]);
                    cfg.cOn2 = darken(cfg.cOn1);
                    cfg.custom = true;
                    pg.setColors(new int[]{cfg.cOn1, cfg.cOn2});
                    prev.setBackground(pg);
                    refreshSwatches();
                    redraw();
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { Ui.buzz(WidgetConfigActivity.this, false); }
            });
            box.addView(sb);
        }
        return box;
    }

    private static int darken(int c) {
        return android.graphics.Color.rgb(
                (int) (android.graphics.Color.red(c) * 0.45f),
                (int) (android.graphics.Color.green(c) * 0.45f),
                (int) (android.graphics.Color.blue(c) * 0.45f));
    }

    private int idxOfLine(List<String> names) {
        if (cfg.line == null) return 0;
        int i = names.indexOf(cfg.line);
        return i < 0 ? 0 : i;
    }

    private void redraw() {
        Bitmap bm = WidgetRender.render(this, cfg, previewOn, dp(260), dp(170));
        preview.setImageBitmap(bm);
        preview.setScaleX(0.96f); preview.setScaleY(0.96f);
        preview.animate().scaleX(1).scaleY(1).setInterpolator(new OvershootInterpolator(3)).setDuration(260).start();
    }

    private void done() {
        Ui.buzz(this, true);
        cfg.save(this, widgetId);
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        RoamWidget.draw(this, m, widgetId);
        Intent res = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, res);
        finish();
    }

    // ===== عناصر =====

    interface Pick { void at(int i); }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 13, Ui.med, Ui.LABEL);
        t.setPadding(dp(6), dp(18), dp(6), dp(10));
        return t;
    }

    private View chips(String[] items, int sel, Pick pick) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = newRow();
        wrap.addView(row);
        int perRow = 0, max = 3;
        final TextView[] chipRefs = new TextView[items.length];
        for (int i = 0; i < items.length; i++) {
            if (perRow >= max) { row = newRow(); wrap.addView(row); perRow = 0; }
            final int idx = i;
            TextView t = Ui.text(this, items[i], 13, Ui.med, i == sel ? Ui.GOLD1 : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(10), dp(10), dp(10), dp(10));
            styleChip(t, i == sel);
            chipRefs[i] = t;
            t.setOnClickListener(v -> {
                for (int k = 0; k < chipRefs.length; k++) styleChip(chipRefs[k], k == idx);
                for (int k = 0; k < chipRefs.length; k++) chipRefs[k].setTextColor(k == idx ? Ui.GOLD1 : Ui.TEXT);
                Ui.buzz(this, false);
                pick.at(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            t.setLayoutParams(lp);
            row.addView(t);
            perRow++;
        }
        // ملء الصف الأخير بفراغات حتى تتساوى العروض
        while (perRow > 0 && perRow < max) { View sp = new View(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1); lp.setMargins(dp(3), 0, dp(3), 0); row.addView(sp, lp); perRow++; }
        return wrap;
    }

    private LinearLayout newRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private void styleChip(TextView t, boolean sel) {
        GradientDrawable g = Ui.round(this, sel ? 0x26C79A3E : 0x0DFFFFFF, sel ? Ui.GOLD2 : 0x22FFFFFF, sel ? 1.3f : 1, 16);
        t.setBackground(g);
    }

    private View slider(String name, int min, int max, int val, Pick pick) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), dp(18), dp(6), dp(6));
        TextView l = Ui.text(this, name, 13, Ui.med, Ui.LABEL);
        top.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = Ui.text(this, String.valueOf(val), 14, Ui.bold, Ui.GOLD1);
        top.addView(v);
        col.addView(top);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.getProgressDrawable().setTint(Ui.GOLD2);
        sb.getThumb().setTint(Ui.GOLD1);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { int nv = p + min; v.setText(String.valueOf(nv)); pick.at(nv); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { Ui.buzz(WidgetConfigActivity.this, false); }
        });
        col.addView(sb);
        return col;
    }

    private TextView toggle(boolean on, View.OnClickListener cl) {
        TextView t = Ui.text(this, on ? "مفعّل" : "معطّل", 14, Ui.bold, on ? Ui.INK : Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        styleToggle(t, on);
        MainActivity.press(t);
        t.setOnClickListener(cl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(110), -2);
        lp.topMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private void styleToggle(TextView t, boolean on) {
        t.setTextColor(on ? Ui.INK : Ui.MUTED);
        if (on) t.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, GradientDrawable.Orientation.LEFT_RIGHT));
        else t.setBackground(Ui.round(this, 0x0DFFFFFF, 0x22FFFFFF, 1, 16));
    }
}
