package ly.emad.idara;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * «إدارة» 1.2: غطاء قراءة الرصيد فوق نافذة الشركة. كحلي وذهبي: حلقة ذهبية تدور حوالين اسم الشركة،
 * الخطوة اللي قاعدة تنطلب، وكل رقم ينزل في مكانه أول ما يتقرا. حالة واضحة للشبكة البطيئة والنجاح والفشل،
 * وزر «إيقاف» تحت قريب من الإبهام.
 * البطارية: الرسم يتحرك بس والغطاء ظاهر، ويوقف تمامًا أول ما يتشال. لو الحركة مطفية في الجوال، كل شي ثابت.
 */
public final class ReadCover extends View {
    public static final int WORKING = 0, OK = 1, FAIL = 2;
    /** بعد كم ثانية في نفس الخطوة نقولوا الشبكة بطيئة. */
    public static final long SLOW_MS = 10_000;

    public interface Cancel { void cancel(); }

    private static final int NAVY1 = 0xFF0B0F1A, NAVY2 = 0xFF131C30, GOLD1 = 0xFFF7E3A6, GOLD2 = 0xFFC79A3E,
            GOLD3 = 0xFFA8772A, TEXT = 0xFFF3EAD6, MUTED = 0xFF8F9BB5, RED = 0xFFFF6B7D, AMBER = 0xFFFFC15A, GREEN = 0xFF6CE0A6;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final long born = SystemClock.uptimeMillis();
    private final boolean still;
    private final Typeface bold, med;

    private String title = "إدارة تقرأ رصيد خطوطك", op = "", label = "", note = "", msg = "";
    private int step, total, state = WORKING;
    private long stepAt = SystemClock.uptimeMillis(), stateAt;
    private boolean attached;
    private Cancel cancel;
    private final RectF stopBox = new RectF();

    private static final class Val { final String label, value; final long at; Val(String l, String v) { label = l; value = v; at = SystemClock.uptimeMillis(); } }
    private final List<Val> vals = new ArrayList<>();

    /** للتجارب: كم إطار انرسم، وهل الحركة شغالة. */
    public static volatile int frames;
    public volatile boolean animating;

    public ReadCover(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        still = !ValueAnimator.areAnimatorsEnabled();
        // نفس خط المعاينة اللي اعتمده: Tajawal (عريض للأسماء والأرقام، متوسط للعناوين الصغيرة)
        ly.emad.roam.Ui.init(c);
        bold = ly.emad.roam.Ui.bold; med = ly.emad.roam.Ui.med;
        setContentDescription("read_cover");
    }

    public boolean still() { return still; }
    /** للتجارب: وين زر «إيقاف» (فاضي لو مش ظاهر). */
    public RectF stopBox() { return new RectF(stopBox); }
    public int state() { return state; }
    public int values() { return vals.size(); }
    public String label() { return label; }
    public String message() { return msg; }

    public void onCancel(Cancel c) { cancel = c; invalidate(); }

    public void title(String t) { if (t != null) title = t; invalidate(); }

    /** نص حر (من الطلبات المفردة برّا التحديث). */
    public void note(String t) { note = t == null ? "" : t; invalidate(); }

    public void op(String name) {
        if (!TextUtils.equals(op, name)) { op = name == null ? "" : name; vals.clear(); state = WORKING; msg = ""; }
        invalidate();
    }

    public void step(String what, int i, int n) {
        if (!TextUtils.equals(label, what) || step != i) stepAt = SystemClock.uptimeMillis();
        label = what == null ? "" : what; step = i; total = n;
        kick();
    }

    /** رقم وصل: ينزل في مكانه (لو نفس الاسم يتبدّل). */
    public void value(String lab, String v) {
        for (int i = 0; i < vals.size(); i++) if (vals.get(i).label.equals(lab)) { vals.set(i, new Val(lab, v)); kick(); return; }
        vals.add(new Val(lab, v));
        kick();
    }

    public void done(boolean ok, String m) {
        if (state != WORKING && state == (ok ? OK : FAIL)) { if (m != null && !m.isEmpty()) msg = m; invalidate(); return; }   // تمت بالفعل (إيقاف من الزر)
        state = ok ? OK : FAIL;
        msg = m == null ? "" : m;
        stateAt = SystemClock.uptimeMillis();
        kick();
    }

    /** بطيئة؟ (نفس الخطوة من أكثر من SLOW_MS) */
    public boolean slow() { return state == WORKING && total > 0 && SystemClock.uptimeMillis() - stepAt > SLOW_MS; }

    private void kick() {
        animating = attached && !still;
        invalidate();
        // بلا حركة: نرسموا مرة زيادة بس باش تبان «الشبكة بطيئة» في وقتها
        if (still && state == WORKING) postInvalidateDelayed(SLOW_MS + 200);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; kick(); }

    @Override protected void onDetachedFromWindow() {
        // الغطاء انشال: ولا إطار زيادة (بطارية)
        attached = false;
        animating = false;
        super.onDetachedFromWindow();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (cancel != null && state == WORKING && stopBox.contains(e.getX(), e.getY())) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) { Cancel c = cancel; cancel = null; done(false, "تم إيقاف القراءة"); c.cancel(); }
            return true;
        }
        return true; // الغطاء ياخذ اللمس: نافذة الشركة تحته ما تنلمسش بالغلط
    }

    @Override protected void onDraw(Canvas cv) {
        frames++;
        float w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        float t = (now - born) / 1000f;
        p.setShader(new LinearGradient(0, 0, 0, h, NAVY2, NAVY1, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL);
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);

        float cx = w / 2, cy = h * 0.34f, r = Math.min(w, h) * 0.2f;
        boolean slow = slow();
        int ringCol = state == FAIL ? RED : state == OK ? GOLD1 : slow ? AMBER : GOLD2;

        // المسار الخافت
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(d * 5);
        p.setColor(0x26C79A3E);
        cv.drawCircle(cx, cy, r, p);
        RectF oval = new RectF(cx - r, cy - r, cx + r, cy + r);
        // الخطوات اللي خلصت: قوس يكبر
        float frac = state == OK ? 1f : total <= 0 ? 0f : Math.max(0, step - 1) / (float) total;
        if (frac > 0) {
            p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, GOLD1, GOLD3, Shader.TileMode.CLAMP));
            cv.drawArc(oval, -90, 360 * frac, false, p);
            p.setShader(null);
        }
        // الحلقة اللي تدور (ولا ثابتة لو الحركة مطفية)
        if (state == WORKING) {
            float a0 = still ? -90 + 360 * frac : (t * (slow ? 140 : 240)) % 360;
            p.setColor(ringCol);
            p.setStrokeWidth(d * 6);
            cv.drawArc(oval, a0, 70, false, p);
            if (!still) {
                // هالة خفيفة تتنفس
                float k = (float) (0.5 + 0.5 * Math.sin(t * 2.4));
                p.setStrokeWidth(d * 1.5f);
                p.setColor((((int) (40 + 50 * k)) << 24) | (ringCol & 0xFFFFFF));
                cv.drawCircle(cx, cy, r + d * (10 + 4 * k), p);
            }
        } else {
            p.setColor(ringCol);
            p.setStrokeWidth(d * 6);
            cv.drawCircle(cx, cy, r, p);
        }
        p.setStyle(Paint.Style.FILL);

        // داخل الحلقة: علامة النتيجة ولا اسم الشركة
        tp.setTextAlign(Paint.Align.CENTER);
        if (state == OK || state == FAIL) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d * 5);
            p.setColor(ringCol);
            float s = r * 0.32f;
            if (state == OK) {
                android.graphics.Path pa = new android.graphics.Path();
                pa.moveTo(cx - s, cy); pa.lineTo(cx - s * 0.25f, cy + s * 0.7f); pa.lineTo(cx + s, cy - s * 0.6f);
                cv.drawPath(pa, p);
            } else {
                cv.drawLine(cx - s * 0.7f, cy - s * 0.7f, cx + s * 0.7f, cy + s * 0.7f, p);
                cv.drawLine(cx + s * 0.7f, cy - s * 0.7f, cx - s * 0.7f, cy + s * 0.7f, p);
            }
            p.setStyle(Paint.Style.FILL);
        } else {
            text(cv, op.isEmpty() ? "إدارة" : op, cx, cy + d * 6, 22, true, GOLD1, r * 1.7f);
            if (total > 0) text(cv, step + " من " + total, cx, cy + d * 30, 13, false, MUTED, r * 1.6f);
        }

        // العنوان فوق الحلقة
        text(cv, title, cx, cy - r - d * 34, 15, false, MUTED, w * 0.86f);

        // تحت الحلقة: شن قاعد يصير
        float y = cy + r + d * 46;
        String line;
        int lc = TEXT;
        if (state == OK) { line = msg.isEmpty() ? "تمت القراءة" : msg; lc = GOLD1; }
        else if (state == FAIL) { line = msg.isEmpty() ? "لم تتم القراءة" : msg; lc = RED; }
        else if (!note.isEmpty() && total == 0) line = note;
        else if (slow) { line = "الشبكة بطيئة، بانتظار ردّ " + (op.isEmpty() ? "الشركة" : op); lc = AMBER; }
        else line = label.isEmpty() ? "جارٍ طلب الكود…" : "جارٍ طلب " + label + "…";
        text(cv, line, cx, y, 17, true, lc, w * 0.88f);

        // الأرقام: كل واحد ينزل في مكانه
        y += d * 34;
        float rowH = d * 52, x0 = w * 0.1f, x1 = w * 0.9f;
        for (Val v : vals) {
            float k = still ? 1f : Math.min(1f, (now - v.at) / 380f);
            float e = 1 - (1 - k) * (1 - k) * (1 - k);
            float yy = y + (1 - e) * d * 18;
            int alpha = (int) (255 * e);
            p.setColor((((int) (alpha * 0.10f)) << 24) | 0xC79A3E);
            cv.drawRoundRect(new RectF(x0, yy, x1, yy + rowH - d * 10), d * 14, d * 14, p);
            p.setColor(((int) (alpha * 0.45f) << 24) | 0xC79A3E);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d);
            cv.drawRoundRect(new RectF(x0, yy, x1, yy + rowH - d * 10), d * 14, d * 14, p);
            p.setStyle(Paint.Style.FILL);
            tp.setTextAlign(Paint.Align.RIGHT);
            tp.setTypeface(med);
            tp.setTextSize(d * 13);
            tp.setColor((alpha << 24) | (MUTED & 0xFFFFFF));
            cv.drawText(v.label, x1 - d * 16, yy + (rowH - d * 10) / 2 + d * 5, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTypeface(bold);
            tp.setTextSize(d * 17);
            tp.setColor((alpha << 24) | (GOLD1 & 0xFFFFFF));
            cv.drawText(TextUtils.ellipsize(RLM + v.value, tp, (x1 - x0) * 0.55f, TextUtils.TruncateAt.END).toString(), x0 + d * 16, yy + (rowH - d * 10) / 2 + d * 6, tp);
            y += rowH;
        }

        // «إيقاف» تحت قريب من الإبهام
        stopBox.setEmpty();
        if (cancel != null && state == WORKING) {
            float bw = w * 0.42f, bh = d * 50, by = h - d * 96;
            stopBox.set(cx - bw / 2, by, cx + bw / 2, by + bh);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d * 1.3f);
            p.setColor(0x99C79A3E);
            cv.drawRoundRect(stopBox, bh / 2, bh / 2, p);
            p.setStyle(Paint.Style.FILL);
            text(cv, "إيقاف", cx, by + bh / 2 + d * 6, 16, true, GOLD1, bw);
        }

        // يتحرك بس والغطاء ظاهر وفيه حاجة تتحرك
        boolean landing = false;
        for (Val v : vals) if (now - v.at < 400) landing = true;
        boolean more = attached && !still && (state == WORKING || landing || now - stateAt < 400);
        animating = more;
        if (more) postInvalidateOnAnimation();
    }

    private void text(Canvas cv, String s, float x, float y, float size, boolean bold, int col, float max) {
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(bold ? this.bold : med);
        tp.setTextSize(d * size);
        tp.setColor(col);
        cv.drawText(TextUtils.ellipsize(RLM + s, tp, max, TextUtils.TruncateAt.END).toString(), x, y, tp);
    }

    /** علامة اتجاه: السطر يتقرا من اليمين، فالرقم قبل وحدته (9.350 د.ل) مهما كان أول حرف. */
    static final String RLM = "\u200F";
}
