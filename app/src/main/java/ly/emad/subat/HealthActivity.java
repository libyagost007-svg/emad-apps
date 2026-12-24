package ly.emad.subat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** «صحة البطارية»: النسبة فوق، التفاصيل تحتها، والأزرار لوطة (تحت الإبهام). */
public class HealthActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private Ring ring;
    private TextView src, verdict, rows, status, check;
    private boolean busy;
    static volatile HealthActivity live;
    volatile Battery.Reading shown;

    /** حلقة النسبة مرسومة بالذهبي. */
    static final class Ring extends View {
        int pct = -1;
        final Paint bgp = new Paint(Paint.ANTI_ALIAS_FLAG), fg = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        Ring(Context c) {
            super(c);
            float w = Ui.dp(c, 12);
            bgp.setStyle(Paint.Style.STROKE); bgp.setStrokeWidth(w); bgp.setColor(Ui.LINE);
            fg.setStyle(Paint.Style.STROKE); fg.setStrokeWidth(w); fg.setStrokeCap(Paint.Cap.ROUND);
            tx.setColor(Ui.TEXT); tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(Ui.dp(c, 38)); tx.setTypeface(Ui.bold);
        }
        @Override protected void onDraw(Canvas cv) {
            float pad = Ui.dp(getContext(), 10), s = Math.min(getWidth(), getHeight());
            RectF r = new RectF(pad, pad, s - pad, s - pad);
            cv.drawArc(r, 0, 360, false, bgp);
            fg.setColor(pct >= 80 ? Ui.GOLD2 : pct >= 70 ? 0xFFE0A33A : Ui.RED);
            if (pct > 0) cv.drawArc(r, -90, 360f * pct / 100f, false, fg);
            cv.drawText(pct > 0 ? pct + "%" : "—", s / 2f, s / 2f - (tx.descent() + tx.ascent()) / 2f, tx);
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(dp(20), dp(36), dp(20), dp(24));
        setContentView(root);

        root.addView(Ui.text(this, "صحة البطارية", 28, Ui.bold, Ui.GOLD1));
        // فوق: النسبة والبيانات
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(Ui.grad(this, Ui.NAVY2, Ui.NAVY, 22, GradientDrawable.Orientation.TL_BR));
        ring = new Ring(this);
        card.addView(ring, new LinearLayout.LayoutParams(dp(170), dp(170)));
        src = Ui.text(this, "", 13, Ui.med, Ui.MUTED);
        src.setGravity(Gravity.CENTER);
        card.addView(src, lp(-1, -2, 10));
        verdict = Ui.text(this, "", 14, Ui.bold, Ui.GREEN);
        verdict.setGravity(Gravity.CENTER);
        card.addView(verdict, lp(-1, -2, 6));
        root.addView(card, lp(-1, -2, 16));
        rows = Ui.text(this, "", 14, Ui.reg, Ui.TEXT);
        rows.setLineSpacing(dp(6), 1f);
        root.addView(rows, lp(-1, -2, 16));
        status = Ui.text(this, "", 12, Ui.reg, Ui.MUTED);
        root.addView(status, lp(-1, -2, 8));
        // فراغ يدفع الأزرار لتحت
        root.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        check = Ui.text(this, "افحص الآن", 16, Ui.bold, Ui.INK);
        check.setGravity(Gravity.CENTER);
        check.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.TL_BR));
        check.setOnClickListener(v -> checkNow());
        root.addView(check, lp(-1, dp(54), 10));
        TextView reset = Ui.text(this, "استبدلت البطارية؟ ابدأ التعلم من جديد", 13.5f, Ui.med, Ui.MUTED);
        reset.setGravity(Gravity.CENTER);
        reset.setBackground(Ui.round(this, 0, Ui.LINE, 1, 16));
        reset.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage("سيمسح الشحنات التي تعلّمها سُبات ويبدأ من جديد. هل تتابع؟")
                .setPositiveButton("امسح", (d, w) -> { Battery.reset(this); refresh(); toast("تم مسح التعلم"); })
                .setNegativeButton("لا", null).show());
        root.addView(reset, lp(-1, dp(46), 10));
        MonitorService.kick(this, MonitorService.ACT_START);
        Precise.cleanup(this);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() { if (live == this) live = null; bg.shutdownNow(); super.onDestroy(); }

    private int dp(float v) { return Ui.dpi(this, v); }
    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    void refresh() {
        bg.execute(() -> {
            Battery.Reading r = Battery.read(this);
            ui.post(() -> render(r));
        });
    }

    private void render(Battery.Reading r) {
        shown = r;
        ring.pct = r.pct;
        ring.invalidate();
        src.setText(r.pct > 0 ? r.source : "لا يوجد رقم بعد: اشحن مرة من أقل من 50% إلى أكثر من 80% ليتعلّم سُبات");
        verdict.setText(Health.verdict(r.pct));
        verdict.setTextColor(r.pct >= 80 ? Ui.GREEN : r.pct >= 70 ? 0xFFE0A33A : Ui.RED);
        StringBuilder s = new StringBuilder();
        if (r.capMah > 0) s.append("السعة الآن: ").append(String.format(Locale.US, "%,d", Math.round(r.capMah)))
                .append(r.design > 0 ? " من " + String.format(Locale.US, "%,d", r.design) : "").append(" mAh\n");
        else if (r.design > 0) s.append("السعة الأصلية: ").append(String.format(Locale.US, "%,d", r.design)).append(" mAh\n");
        s.append("دورات الشحن: ").append(r.cycles >= 0 ? String.valueOf(r.cycles) : "هاتفك لا يوفّرها").append('\n');
        s.append("الحرارة الآن: ").append(r.temp / 10).append("°\n");
        s.append("شحنات محسوبة: ").append(r.sessions).append(r.sessions == 0 ? "" : " (من آخر 5)");
        if (!r.note.isEmpty()) s.append("\nآخر شحنة: ").append(r.note);
        rows.setText(s);
        String st = "";
        if (r.needsPairing) st = "لقراءة الرقم الحقيقي من البطارية: اربط مرة من «الأكثر استنزاف» ← «قياس دقيق»، ثم «افحص الآن».";
        if (!Precise.line.isEmpty()) st = Precise.line + (st.isEmpty() ? "" : "\n" + st);
        status.setText(st);
        check.setText(busy ? "جارٍ الفحص…" : "افحص الآن");
    }

    private void checkNow() {
        if (busy) return;
        boolean ready = Engine.prefs(this).getBoolean("paired", false) && Adb.canToggle(this);
        if (!ready || Battery.systemSoh(this) > 0) { refresh(); toast("تم التحديث ✓ " + now()); return; }
        busy = true;
        refresh();
        bg.execute(() -> {
            String e = null;
            try { Battery.deep(this, new Precise.AdbLink()); } catch (Throwable t) { e = t.getMessage() == null ? "تعذر الفحص" : t.getMessage(); }
            String fe = e;
            ui.post(() -> { busy = false; refresh(); toast(fe == null ? "تم الفحص ✓ " + now() : fe); });
        });
    }

    private static String now() { return new SimpleDateFormat("h:mm a", new Locale("ar")).format(new Date()); }
}
