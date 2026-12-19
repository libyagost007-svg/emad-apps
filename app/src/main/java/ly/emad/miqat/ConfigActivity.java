package ly.emad.miqat;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** تخصيص الساعة: اختيار الواجهة، الحجم، الشفافية، الألوان، وطريقة العرض، مع معاينة حية مطابقة. */
public class ConfigActivity extends Activity {
    static final String FACE = "face", FROM_TAP = "from_tap";

    static final int[] BG_COLORS = {0xFF000000, 0xFF1C1C1E, 0xFF272C40, 0xFF0B0F1A, 0xFF13224A, 0xFFFFFFFF,
            0xFFF2EBDD, 0xFF3C3489, 0xFF085041, 0xFF4A1B0C, 0xFF5A3E12};
    static final int[] ACCENTS = {0xFFE53935, 0xFFFF9500, 0xFFFF453A, 0xFFE8C77E, 0xFFC79A3E, 0xFF34C759,
            0xFF4FC3F7, 0xFF3E91FF, 0xFFAF52DE, 0xFFFF2D55, 0xFFFFFFFF, 0xFF1A1A1A};
    static final int[] FGS = {0xFFFFFFFF, 0xFFF3EAD6, 0xFFE8C77E, 0xFF8AB4FF, 0xFF39FF88, 0xFFFF453A, 0xFF000000,
            0xFF1C1C1E};

    private int id = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean pin;
    private Cfg cfg;
    private Kit k;
    private FrameLayout stage, holder;
    private LinearLayout opts;
    private TextView stageName;
    private final List<LinearLayout> tiles = new ArrayList<>();
    private final List<Face> tileFaces = new ArrayList<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable renderNow = this::render;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        k = new Kit(this);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        pin = id == AppWidgetManager.INVALID_APPWIDGET_ID;
        setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        if (pin) {
            Cfg last = Cfg.load(this, "last");
            cfg = last != null ? last : Cfg.of(Face.PHOTO);
            if (getIntent().hasExtra(FACE)) cfg.applyFace(Face.get(getIntent().getIntExtra(FACE, Face.PHOTO)));
        } else {
            cfg = Cfg.load(this, "w" + id);
            if (cfg == null) { Cfg last = Cfg.load(this, "last"); cfg = last != null ? last : Cfg.of(Face.PHOTO); }
        }
        build();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        int pad = k.dp(20);
        // الجزء العلوي ثابت: المعاينة تبقى ظاهرة دائمًا أثناء تعديل الإعدادات
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(pad, k.dp(16), pad, k.dp(10));
        top.setBackgroundColor(Ui.BG);
        top.setElevation(k.dp(8));
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, k.dp(4), pad, k.dp(24));
        sv.addView(col);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView title = Ui.text(this, pin ? "ساعة جديدة" : "تخصيص الساعة", 22, Ui.bold, Ui.GOLD1);
        top.addView(title);

        stage = new FrameLayout(this);
        stage.setBackground(new Kit.Backdrop(this, false));
        holder = new FrameLayout(this);
        stage.addView(holder, new FrameLayout.LayoutParams(-1, -1));
        stageName = Ui.text(this, "", 12, Ui.med, 0xCCFFFFFF);
        stageName.setPadding(k.dp(12), k.dp(5), k.dp(12), k.dp(5));
        stageName.setBackground(Ui.round(this, 0x66000000, 0, 0, 30));
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        np.setMargins(k.dp(12), k.dp(12), k.dp(12), 0);
        stage.addView(stageName, np);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, k.dp(230));
        sp.topMargin = k.dp(10);
        top.addView(stage, sp);
        k.rise(stage, 60);

        // المعرض حسب المجموعات
        TextView gt = Ui.text(this, "الواجهات", 18, Ui.bold, Ui.TEXT);
        gt.setPadding(0, k.dp(12), 0, k.dp(2));
        col.addView(gt);
        int delay = 0;
        for (String g : new String[]{Face.G_IOS, Face.G_GALAXY, Face.G_CLASSIC, Face.G_NEW}) {
            TextView gl = Ui.text(this, g, 14, Ui.med, Ui.LABEL);
            gl.setPadding(0, k.dp(12), 0, k.dp(8));
            col.addView(gl);
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setPadding(k.dp(2), k.dp(4), k.dp(2), k.dp(4));
            hs.addView(row);
            col.addView(hs);
            for (Face f : Face.ALL) {
                if (!f.group.equals(g)) continue;
                final int d = delay;
                delay += 35;
                // بناء تدريجي حتى تظهر الشاشة فورًا
                h.postDelayed(() -> addTile(row, f), 80 + d);
            }
        }

        opts = new LinearLayout(this);
        opts.setOrientation(LinearLayout.VERTICAL);
        col.addView(opts);
        buildOptions();

        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(pad, k.dp(10), pad, k.dp(14));
        bar.setBackgroundColor(0xF2070A12);
        TextView save = k.goldButton(pin ? "إضافة إلى الشاشة الرئيسية" : "حفظ");
        save.setOnClickListener(v -> save());
        bar.addView(save, new LinearLayout.LayoutParams(-1, -2));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        render();
    }

    private void addTile(LinearLayout row, Face f) {
        if (isFinishing()) return;
        LinearLayout t = k.tile(f, 96, () -> pickFace(f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(k.dp(12));
        row.addView(t, lp);
        tiles.add(t);
        tileFaces.add(f);
        k.select(t, f.id == cfg.face);
        t.setAlpha(0f);
        t.setScaleX(0.85f);
        t.setScaleY(0.85f);
        t.animate().alpha(1f).scaleX(f.id == cfg.face ? 1.04f : 1f).scaleY(f.id == cfg.face ? 1.04f : 1f).setDuration(360).start();
    }

    private void pickFace(Face f) {
        Ui.buzz(this, true);
        boolean kindChanged = f.analog != cfg.f().analog;
        cfg.applyFace(f);
        for (int i = 0; i < tiles.size(); i++) k.select(tiles.get(i), tileFaces.get(i).id == f.id);
        buildOptions();
        if (kindChanged) k.rise(opts, 0);
        render();
        holder.setScaleX(0.9f);
        holder.setScaleY(0.9f);
        holder.setAlpha(0.4f);
        holder.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
    }

    private void buildOptions() {
        opts.removeAllViews();
        boolean analog = cfg.f().analog;

        LinearLayout c1 = k.card(opts, "الحجم والشفافية");
        k.slider(c1, "حجم الساعة", 40, 100, cfg.size, "%", v -> cfg.size = v, this::later);
        k.slider(c1, "شفافية الساعة", 0, 90, 100 - cfg.alpha, "%", v -> cfg.alpha = 100 - v, this::later);
        k.slider(c1, "شفافية الخلفية", 0, 100, 100 - cfg.bgA, "%", v -> cfg.bgA = 100 - v, this::later);

        LinearLayout c2 = k.card(opts, "الخلفية");
        k.chips(c2, null, new String[]{"بدون", "دائرة", "مربع آيفون", "مستطيل"}, cfg.shape, v -> { cfg.shape = v; later(); });
        k.swatches(c2, "لون الخلفية", BG_COLORS, cfg.bg, v -> { cfg.bg = v; later(); });

        LinearLayout c3 = k.card(opts, "الألوان");
        k.swatches(c3, analog ? "لون عقرب الثواني" : "لون الإبراز", ACCENTS, cfg.accent, v -> { cfg.accent = v; later(); });
        if (!analog) k.swatches(c3, "لون الأرقام", FGS, cfg.fg, v -> { cfg.fg = v; later(); });

        LinearLayout c4 = k.card(opts, "طريقة العرض");
        k.toggle(c4, analog ? "عقرب الثواني" : "إظهار الثواني", cfg.seconds, v -> { cfg.seconds = v; later(); });
        if (!analog) {
            k.toggle(c4, "إظهار التاريخ", cfg.date, v -> { cfg.date = v; later(); });
            k.chips(c4, "نظام الساعات", new String[]{"حسب الهاتف", "12 ساعة", "24 ساعة"}, cfg.hour, v -> { cfg.hour = v; later(); });
        }

        LinearLayout c5 = k.card(opts, "عند لمس الساعة");
        k.chips(c5, null, new String[]{"المنبّه", "تطبيق الساعة", "إعدادات ميقات"}, cfg.tap, v -> cfg.tap = v);
        TextView test = Ui.text(this, "جرّب الآن", 14, Ui.bold, Ui.GOLD1);
        test.setPadding(k.dp(16), k.dp(9), k.dp(16), k.dp(9));
        test.setBackground(Ui.round(this, Ui.NAVY2, Ui.GOLD3, 1, 50));
        test.setOnClickListener(v -> startActivity(new Intent(this, TapActivity.class).putExtra(TapActivity.MODE, cfg.tap)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)));
        k.press(test);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = k.dp(8);
        c5.addView(test, tp);
        if (!Tap.hasAlarmApp(this)) {
            TextView w = Ui.text(this, "لم أجد تطبيق منبّه يفتح مباشرة في هاتفك، فسيُفتح تطبيق الساعة.", 13, Ui.reg, Ui.MUTED);
            w.setPadding(0, k.dp(6), 0, 0);
            c5.addView(w);
        }

        LinearLayout c6 = k.card(opts, "البطارية");
        TextView bt = Ui.text(this, "صفر استهلاك تقريبًا: الساعة تُرسم مرة واحدة عند الحفظ، ثم يحرّك نظام الهاتف العقارب والأرقام بنفسه. "
                + "لا خدمة تعمل في الخلفية ولا تحديث دوري ولا إشعار دائم.\n"
                + (analog ? "عقرب الثواني يتحرك فقط والشاشة مضاءة؛ أطفئه إن أردت أقل استهلاك ممكن." : ""),
                14, Ui.reg, Ui.TEXT);
        bt.setLineSpacing(0, 1.3f);
        c6.addView(bt);
    }

    private void later() {
        h.removeCallbacks(renderNow);
        h.postDelayed(renderNow, 45);
    }

    private int[] previewDp() {
        int maxW = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density) - 64;
        int maxH = 205;
        int w, hh;
        if (!pin) {
            int[] d = Clock.sizeDp(AppWidgetManager.getInstance(this), id);
            w = d[0]; hh = d[1];
        } else if (cfg.f().analog) { w = 200; hh = 200; }
        else { w = 320; hh = 170; }
        float s = Math.min(1f, Math.min(maxW / (float) w, maxH / (float) hh));
        return new int[]{Math.round(w * s), Math.round(hh * s)};
    }

    private void render() {
        int[] d = previewDp();
        try { k.clock(holder, cfg, d[0], d[1]); } catch (RuntimeException e) {
            holder.removeAllViews();
            TextView t = Ui.text(this, "تعذّر عرض المعاينة", 14, Ui.med, Ui.RED);
            holder.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
        stageName.setText(cfg.f().name);
    }

    private void save() {
        Ui.buzz(this, true);
        cfg.save(this, "last");
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (!pin) {
            cfg.save(this, "w" + id);
            ClockWidget.update(this, m, id);
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
            Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        cfg.save(this, "pending");
        boolean ok = false;
        try {
            if (m.isRequestPinAppWidgetSupported()) {
                PendingIntent cb = PendingIntent.getBroadcast(this, 7, new Intent(this, PinReceiver.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                ok = m.requestPinAppWidget(new ComponentName(this, ClockWidget.class), null, cb);
            }
        } catch (RuntimeException ignored) { }
        if (ok) { finish(); return; }
        new AlertDialog.Builder(this)
                .setTitle("أضفها يدويًا")
                .setMessage("اضغط مطولاً على مكان فارغ في الشاشة الرئيسية ← الأدوات (Widgets) ← ميقات، ثم اسحب «ساعة ميقات». "
                        + "سيُطبَّق عليها هذا الشكل تلقائيًا.")
                .setPositiveButton("حسنًا", (x, y) -> finish())
                .show();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    static Intent forNew(Activity a, int face) {
        return new Intent(a, ConfigActivity.class).putExtra(FACE, face);
    }

    static Intent forWidget(Activity a, int id) {
        return new Intent(a, ConfigActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    }
}
