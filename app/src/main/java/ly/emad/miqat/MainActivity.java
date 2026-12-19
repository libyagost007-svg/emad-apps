package ly.emad.miqat;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** الشاشة الرئيسية: ساعة عرض حية، زر إضافة، ساعاتك الحالية، ومعرض كل الواجهات. */
public class MainActivity extends Activity {
    private Kit k;
    private LinearLayout mine;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        k = new Kit(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = k.dp(20);
        col.setPadding(pad, k.dp(18), pad, k.dp(30));
        sv.addView(col);

        // البطل: ساعة حية فوق هالة ذهبية تدور ببطء
        FrameLayout hero = new FrameLayout(this);
        Halo halo = new Halo();
        hero.setBackground(halo);
        ValueAnimator va = ValueAnimator.ofFloat(0, 1);
        va.setDuration(9000);
        va.setRepeatCount(ValueAnimator.INFINITE);
        va.setInterpolator(new LinearInterpolator());
        va.addUpdateListener(x -> { halo.t = (float) x.getAnimatedValue(); halo.invalidateSelf(); });
        va.start();
        FrameLayout clock = new FrameLayout(this);
        hero.addView(clock, new FrameLayout.LayoutParams(-1, -1));
        try { k.clock(clock, Cfg.of(Face.ROYAL), 210, 210); } catch (RuntimeException ignored) { }
        col.addView(hero, new LinearLayout.LayoutParams(-1, k.dp(250)));
        clock.setScaleX(0.6f);
        clock.setScaleY(0.6f);
        clock.setAlpha(0f);
        clock.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(900)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();

        TextView title = Ui.text(this, "ميقات", 40, Ui.bold, Ui.GOLD1);
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = Ui.text(this, "ساعات فاخرة لشاشتك الرئيسية — بعقارب أو أرقام، بلا أي استهلاك للبطارية", 15, Ui.reg, Ui.MUTED);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, k.dp(6), 0, 0);
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));
        k.rise(title, 250);
        k.rise(sub, 350);

        TextView add = k.goldButton("+  إضافة ساعة إلى الشاشة الرئيسية");
        add.setOnClickListener(v -> startActivity(ConfigActivity.forNew(this, Face.PHOTO)));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = k.dp(22);
        col.addView(add, ap);
        k.rise(add, 450);

        mine = new LinearLayout(this);
        mine.setOrientation(LinearLayout.VERTICAL);
        col.addView(mine);

        TextView gt = Ui.text(this, "المعرض", 22, Ui.bold, Ui.GOLD1);
        gt.setPadding(0, k.dp(26), 0, 0);
        col.addView(gt);
        TextView gs = Ui.text(this, "المس أي واجهة لتخصيصها وإضافتها.", 14, Ui.reg, Ui.MUTED);
        gs.setPadding(0, k.dp(4), 0, k.dp(4));
        col.addView(gs);

        int sw = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        int box = Math.min(170, (sw - 40 - 16) / 2);
        int delay = 500;
        for (String g : new String[]{Face.G_IOS, Face.G_GALAXY, Face.G_CLASSIC, Face.G_NEW}) {
            TextView gl = Ui.text(this, g, 15, Ui.med, Ui.LABEL);
            gl.setPadding(0, k.dp(18), 0, k.dp(10));
            col.addView(gl);
            LinearLayout row = null;
            int n = 0;
            for (Face f : Face.ALL) {
                if (!f.group.equals(g)) continue;
                if (n % 2 == 0) {
                    row = new LinearLayout(this);
                    row.setPadding(0, 0, 0, k.dp(14));
                    col.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
                n++;
                final LinearLayout r = row;
                final int d = delay;
                delay += 45;
                h.postDelayed(() -> {
                    if (isFinishing()) return;
                    LinearLayout t = k.tile(f, box, () -> startActivity(ConfigActivity.forNew(this, f.id)));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                    r.addView(t, lp);
                    k.rise(t, 0);
                }, d - 400);
            }
            if (n % 2 == 1 && row != null) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }

        LinearLayout bat = k.card(col, "لماذا لا تستهلك البطارية؟");
        TextView bt = Ui.text(this, "ميقات لا يعمل في الخلفية إطلاقًا: لا خدمة، ولا مؤقت، ولا تحديث كل دقيقة. "
                + "يرسم شكل الساعة مرة واحدة عند الحفظ، ثم يتولى نظام الهاتف تدوير العقارب وتغيير الأرقام كما يفعل مع ساعته الأصلية. "
                + "ولمس الساعة يفتح المنبّه مباشرة.", 14, Ui.reg, Ui.TEXT);
        bt.setLineSpacing(0, 1.3f);
        bat.addView(bt);

        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        h.postDelayed(this::refreshMine, 200);
    }

    private void refreshMine() {
        if (isFinishing()) return;
        mine.removeAllViews();
        int[] ids = ClockWidget.ids(this);
        if (ids.length == 0) return;
        LinearLayout c = k.card(mine, "ساعاتك على الشاشة (" + ids.length + ")");
        for (int id : ids) {
            Cfg cfg = Cfg.forWidget(this, id);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, k.dp(8), 0, k.dp(8));
            FrameLayout pv = new FrameLayout(this);
            pv.setBackground(new Kit.Backdrop(this, true));
            try { k.clock(pv, cfg, 50, 50); } catch (RuntimeException ignored) { }
            row.addView(pv, new LinearLayout.LayoutParams(k.dp(58), k.dp(58)));
            TextView n = Ui.text(this, cfg.f().name, 16, Ui.med, Ui.TEXT);
            n.setPadding(k.dp(14), 0, k.dp(14), 0);
            row.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
            TextView e = Ui.text(this, "تعديل", 14, Ui.bold, Ui.INK);
            e.setPadding(k.dp(16), k.dp(8), k.dp(16), k.dp(8));
            e.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 40, android.graphics.drawable.GradientDrawable.Orientation.TL_BR));
            row.addView(e);
            row.setOnClickListener(v -> startActivity(ConfigActivity.forWidget(this, id)));
            e.setOnClickListener(v -> startActivity(ConfigActivity.forWidget(this, id)));
            k.press(row);
            c.addView(row);
        }
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** هالة ذهبية وزرقاء ناعمة تدور خلف ساعة العرض. */
    static final class Halo extends Drawable {
        float t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override public void draw(Canvas cv) {
            android.graphics.Rect b = getBounds();
            float cx = b.exactCenterX(), cy = b.exactCenterY(), r = Math.min(b.width(), b.height()) * 0.62f;
            double an = t * Math.PI * 2;
            float ox = (float) Math.cos(an) * r * 0.18f, oy = (float) Math.sin(an) * r * 0.18f;
            p.setShader(new RadialGradient(cx + ox, cy + oy, r, 0x55E8C77E, 0x00E8C77E, Shader.TileMode.CLAMP));
            cv.drawCircle(cx + ox, cy + oy, r, p);
            p.setShader(new RadialGradient(cx - ox, cy - oy, r * 0.9f, 0x443E7BFF, 0x003E7BFF, Shader.TileMode.CLAMP));
            cv.drawCircle(cx - ox, cy - oy, r * 0.9f, p);
            p.setShader(null);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
