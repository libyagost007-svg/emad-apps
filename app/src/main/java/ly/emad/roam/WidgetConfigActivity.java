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
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** شاشة ضبط زرّ الودجت: اختيار الخط والشكل واللون والأيقونة والخط والحجم والنص، مع معاينة حيّة. */
public class WidgetConfigActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    final WidgetCfg cfg = new WidgetCfg();
    private ImageView preview;

    private int dp(float v) { return Ui.dpi(this, v); }

    private ImageView previewOff;
    private boolean editing;
    private boolean paintOff; // التلوين الحالي (الألوان والشرائح) لحالة المقفول

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        setResult(RESULT_CANCELED);
        Bundle ex = getIntent().getExtras();
        if (ex != null) widgetId = ex.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        // تعديل زر موجود: نبدأ من إعداداته المحفوظة، مش من الافتراضي
        editing = WidgetCfg.exists(this, widgetId);
        if (editing) cfg.copyFrom(WidgetCfg.load(this, widgetId));

        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14), dp(22), dp(14), 0);
        root.addView(page);
        setContentView(root);

        page.addView(new MainActivity.GoldTitle(this, editing ? "تعديل الزر" : "زرّ التبديل"));

        // المعاينة الحيّة: ثابتة فوق (خارج التمرير)، المفعّل والمقفول جنب بعض على خلفية تشبه الشاشة الرئيسية
        LinearLayout pv = new LinearLayout(this);
        pv.setOrientation(LinearLayout.HORIZONTAL);
        pv.setGravity(Gravity.CENTER);
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B2B4A, 0xFF0D1424, 0xFF05070C});
        wall.setCornerRadius(dp(24));
        wall.setStroke(dp(1), 0x8CC79A3E);
        pv.setBackground(wall);
        preview = new ImageView(this);
        previewOff = new ImageView(this);
        for (ImageView iv : new ImageView[]{preview, previewOff}) {
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pv.addView(iv, new LinearLayout.LayoutParams(0, -1, 1));
        }
        LinearLayout.LayoutParams pvl = new LinearLayout.LayoutParams(-1, dp(176));
        pvl.topMargin = dp(10);
        page.addView(pv, pvl);
        TextView hint = Ui.text(this, "المفعّل يمينًا والمقفول يسارًا، ويتغيّران أمامك مع كل تعديل", 12, Ui.reg, 0xFF5D6A87);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, dp(4));
        page.addView(hint);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(4), 0, dp(4), dp(30));
        sv.addView(col);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        // الخط المستهدف
        col.addView(label("الخط"));
        List<String> names = new ArrayList<>();
        names.add("الخط المستهدف");
        for (Lines.Line l : Lines.load(this)) names.add(l.name);
        if (cfg.line != null && !names.contains(cfg.line)) names.add(cfg.line);
        col.addView(chips(names.toArray(new String[0]), idxOfLine(names), i -> {
            cfg.line = i == 0 ? null : names.get(i);
            redraw();
        }));

        col.addView(label("الخلفية"));
        col.addView(chips(WidgetCfg.BG_AR, cfg.bg, i -> { cfg.bg = i; redraw(); }));

        col.addView(label("الشكل (للخلفية الكاملة)"));
        col.addView(chips(WidgetCfg.SHAPE_AR, cfg.shape, i -> { cfg.shape = i; if (cfg.bg != WidgetCfg.BG_FULL) Toast.makeText(this, "يظهر الشكل عندما تكون الخلفية «كاملة»", Toast.LENGTH_SHORT).show(); redraw(); }));

        col.addView(label("الأيقونة"));
        col.addView(chips(WidgetCfg.ICON_AR, cfg.icon, i -> { cfg.icon = i; redraw(); }));

        col.addView(label("التلوين"));
        col.addView(chips(new String[]{"لون المفعّل", "لون المقفول"}, 0, i -> { paintOff = i == 1; refreshSwatches(); syncRgb(); }));
        col.addView(swatches());
        col.addView(customColorSection());

        col.addView(label("الخط (النص)"));
        col.addView(chips(WidgetCfg.FONT_AR, cfg.font, i -> { cfg.font = i; redraw(); }));

        col.addView(label("النص تحت الزر"));
        col.addView(chips(WidgetCfg.LABEL_AR, cfg.label, i -> { cfg.label = i; redraw(); }));

        col.addView(slider("حجم الزر", 44, 120, cfg.size, v -> { cfg.size = v; redraw(); }));
        col.addView(slider("حجم النص", 9, 20, cfg.textSize, v -> { cfg.textSize = v; redraw(); }));
        col.addView(slider("وضوح الرمز %", 10, 100, cfg.iconAlpha, v -> { cfg.iconAlpha = v; redraw(); }));
        col.addView(slider("وضوح الخلفية %", 0, 100, cfg.bgAlpha, v -> { cfg.bgAlpha = v; redraw(); }));

        // تأكيد قبل التنفيذ
        TextView conf = Ui.text(this, "طلب تأكيد قبل القفل/التفعيل", 14, Ui.med, Ui.TEXT);
        conf.setPadding(dp(6), dp(18), dp(6), dp(6));
        col.addView(conf);
        TextView confToggle = toggle(cfg.confirm, v -> { cfg.confirm = !cfg.confirm; ((TextView) v).setText(cfg.confirm ? "مفعّل" : "معطّل"); styleToggle((TextView) v, cfg.confirm); });
        col.addView(confToggle);

        TextView save = Ui.text(this, editing ? "حفظ التعديل" : "إضافة الزر", 17, Ui.bold, Ui.INK);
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
            if (selectedSwatch(i)) g.setStroke(dp(3), 0xFFFFFFFF);
            sw.setBackground(g);
            sw.setOnClickListener(v -> {
                if (paintOff) { cfg.customOff = true; cfg.cOff1 = cc[0]; cfg.cOff2 = cc[1]; }
                else { cfg.custom = false; cfg.color = idx; }
                refreshSwatches(); syncRgb(); redraw();
            });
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
            if (selectedSwatch(i)) g.setStroke(dp(3), 0xFFFFFFFF);
            swatchViews.get(i).setBackground(g);
        }
    }

    private boolean selectedSwatch(int i) {
        int[] cc = WidgetCfg.ON_COLORS[i];
        if (paintOff) return (cfg.customOff || cfg.custom) && cfg.cOff1 == cc[0];
        return !cfg.custom && cfg.color == i;
    }

    private final SeekBar[] rgbBars = new SeekBar[3];
    private View customPrev;
    private TextView useCustom;
    private boolean syncing;

    private int currentTop() { return paintOff ? cfg.offColor()[0] : cfg.onColor()[0]; }

    /** يحرّك أشرطة الألوان للون الحالي (المفعّل أو المقفول) بدون ما يغيّر شي. */
    private void syncRgb() {
        if (rgbBars[0] == null) return;
        int c = currentTop();
        syncing = true;
        rgbBars[0].setProgress(Color.red(c)); rgbBars[1].setProgress(Color.green(c)); rgbBars[2].setProgress(Color.blue(c));
        syncing = false;
        paintCustomPrev();
    }

    private void paintCustomPrev() {
        int c = Color.rgb(rgbBars[0].getProgress(), rgbBars[1].getProgress(), rgbBars[2].getProgress());
        GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c, darken(c)});
        pg.setCornerRadius(dp(12));
        boolean active = paintOff ? cfg.customOff || cfg.custom : cfg.custom;
        if (active) pg.setStroke(dp(2), 0xFFFFFFFF);
        customPrev.setBackground(pg);
        useCustom.setText(active ? "المخصّص مُستخدَم ✓" : "استخدام المخصّص");
    }

    /** يطبّق لون الأشرطة على الحالة المختارة. */
    private void applyCustom() {
        int c = Color.rgb(rgbBars[0].getProgress(), rgbBars[1].getProgress(), rgbBars[2].getProgress());
        if (paintOff) { cfg.cOff1 = c; cfg.cOff2 = darken(c); cfg.customOff = true; }
        else { cfg.cOn1 = c; cfg.cOn2 = darken(c); cfg.custom = true; }
        paintCustomPrev();
        refreshSwatches();
        redraw();
    }

    private View customColorSection() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, "أو لون مخصّص", 13, Ui.med, Ui.LABEL);
        t.setPadding(dp(6), dp(16), dp(6), dp(8));
        box.addView(t);
        LinearLayout prevRow = new LinearLayout(this);
        prevRow.setGravity(Gravity.CENTER_VERTICAL);
        customPrev = new View(this);
        prevRow.addView(customPrev, new LinearLayout.LayoutParams(dp(44), dp(44)));
        useCustom = Ui.text(this, "استخدام المخصّص", 13, Ui.bold, Ui.GOLD1);
        useCustom.setPadding(dp(14), dp(10), dp(14), dp(10));
        useCustom.setBackground(Ui.round(this, 0x1FC79A3E, 0x66C79A3E, 1, 14));
        MainActivity.press(useCustom);
        useCustom.setOnClickListener(v -> { Ui.buzz(this, false); applyCustom(); });
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(dp(12), 0, 0, 0);
        prevRow.addView(useCustom, ul);
        box.addView(prevRow);
        for (int ch = 0; ch < 3; ch++) {
            SeekBar sb = new SeekBar(this);
            sb.setMax(255);
            sb.getProgressDrawable().setTint(ch == 0 ? 0xFFFF6B7D : ch == 1 ? 0xFF6CE0A6 : 0xFF7FB4F0);
            sb.getThumb().setTint(0xFFFFFFFF);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int pr, boolean user) { if (!syncing && user) applyCustom(); }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { Ui.buzz(WidgetConfigActivity.this, false); }
            });
            rgbBars[ch] = sb;
            box.addView(sb);
        }
        syncRgb();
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
        if (preview == null) return;
        preview.setImageBitmap(WidgetRender.render(this, cfg, true, dp(170), dp(165)));
        previewOff.setImageBitmap(WidgetRender.render(this, cfg, false, dp(170), dp(165)));
        for (ImageView iv : new ImageView[]{preview, previewOff}) {
            iv.setScaleX(0.96f); iv.setScaleY(0.96f);
            iv.animate().scaleX(1).scaleY(1).setInterpolator(new OvershootInterpolator(3)).setDuration(260).start();
        }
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
