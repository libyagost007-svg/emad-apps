package ly.emad.roam;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * غطاء قراءة الرصيد: حلقة ذهبية حوالين اسم الشركة، تحتها شن قاعد ينطلب، وكل رقم ينزل في مكانه أول ما يتقرا.
 * بعد 10 ثواني بلا رد يولي برتقالي «الشبكة بطيئة»، ولما يكمل علامة صح (ولا حمرا بالسبب) وينشال وحده.
 * الرسم يتحرك بس والغطاء ظاهر والشاشة مفتوحة، ولو الحركة مطفية في الجوال كل شي ثابت.
 *
 * الغطاء نفسه ما ياخذش اللمس (زي غطاء القفل، باش أندرويد ما يعتبرش نافذة الشركة اللي تحته مغطية ويخفيها على حارس)،
 * وزر «إيقاف» في شريط بروحه تحت ياخذ اللمس.
 */
public final class BalanceCover {
    static final int WORK = 0, SLOW = 1, OK = 2, FAIL = 3;
    static final int GOLD1 = 0xFFF7E3A6, GOLD2 = 0xFFC79A3E, GOLD3 = 0xFFA8772A, TXT = 0xFFF3EAD6, MUTED = 0xFF8F9BB5;
    static final int AMB = 0xFFFFC15A, RED = 0xFFFF6B7D;

    /** متى نقولوا «الشبكة بطيئة»، ومتى نشيلوا الغطاء لو علق (بلا أي تحديث). الاختبارات تقصّرهم. */
    public static volatile long SLOW_MS = 10_000, STUCK_MS = 180_000;
    /** للاختبار: نشغّلوا الحركة ولا نطفوها بغض النظر عن إعداد الجوال. */
    public static volatile Boolean forceAnim;
    /** للاختبار: كأن فيه مكالمة ترن. */
    public static volatile boolean fakeRinging;
    /** للاختبار: كم صورة ترسمت للحلقة (لازم توقف أول ما ينشال الغطاء). */
    public static volatile int frames;

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Body body;
    private FrameLayout strip;
    private TextView stopBtn;
    private Runnable onStop;
    private int state = WORK;
    private String op = "", what = "";
    private boolean anim;
    /** الأرقام اللي نزلت لهالخط، وسطر واحد لكل خط خلص قبله (تحديث الكل). */
    private final Map<String, String> vals = new LinkedHashMap<>();
    private final List<String[]> before = new ArrayList<>();
    private String lineLabel = "";

    BalanceCover(Context c) { this.c = c; Ui.init(c); }

    public boolean visible() { return body != null; }
    public int state() { return state; }
    boolean animated() { return anim; }

    /** للاختبار: كل النصوص الظاهرة، سطر سطر. */
    public String textForTest() {
        if (body == null) return "";
        StringBuilder b = new StringBuilder();
        for (TextView t : new TextView[]{body.head, body.who, body.center, body.count, body.msg})
            if (t.getVisibility() == View.VISIBLE && t.length() > 0) b.append(t.getText()).append('\n');
        for (int i = 0; i < body.list.getChildCount(); i++) {
            ViewGroup r = (ViewGroup) body.list.getChildAt(i);
            b.append(((TextView) r.getChildAt(0)).getText()).append('=').append(((TextView) r.getChildAt(1)).getText()).append('\n');
        }
        return b.toString();
    }

    /** للاختبار: مكان زر «إيقاف» في الشاشة {x, y}، ولا null لو مش ظاهر. */
    public int[] stopCenterForTest() {
        if (stopBtn == null || stopBtn.getVisibility() != View.VISIBLE || stopBtn.getWidth() == 0) return null;
        int[] p = new int[2];
        stopBtn.getLocationOnScreen(p);
        return new int[]{p[0] + stopBtn.getWidth() / 2, p[1] + stopBtn.getHeight() / 2};
    }

    public View viewForTest() { return body; }
    public Typeface[] fontsForTest() { return body == null ? null : new Typeface[]{body.center.getTypeface(), body.head.getTypeface()}; }

    // ------------------------------------------------------------------ من Refresh
    /** خط جديد يبدا. who: اسم الخط لو فيه خطين من نفس الشركة. يرجع true لو الغطاء طلع من جديد. */
    boolean line(String opName, String who, Runnable stop) {
        h.removeCallbacksAndMessages(null);
        if (state >= OK) { vals.clear(); before.clear(); }
        if (!vals.isEmpty() && visible()) before.add(new String[]{lineLabel, brief()});
        vals.clear();
        op = opName; onStop = stop; what = "";
        lineLabel = who == null || who.isEmpty() ? opName : who;
        boolean fresh = body == null;
        if (fresh) { before.clear(); show(); }
        if (body == null) return false;
        state = WORK;
        body.center.setText(op);
        body.who.setText(who == null ? "" : who);
        body.who.setVisibility(who == null || who.isEmpty() ? View.GONE : View.VISIBLE);
        body.count.setText("");
        body.msg.setText("");
        if (stopBtn != null) stopBtn.setVisibility(View.VISIBLE);
        rows();
        body.ring.set(state, 0);
        alive();
        h.postDelayed(ring, 300);
        return fresh;
    }

    void step(String label, int step, int total) {
        if (body == null || state >= OK) return;
        what = "نطلبوا " + label + "…";
        body.count.setText(step + " من " + total);
        body.ring.set(WORK, total <= 0 ? 0 : Math.max(0, step - 1) / (float) total);
        asked();
    }

    /** انطلب كود ولا انكتب خيار: نبدو نحسبوا انتظار الشركة من جديد. */
    void asked() {
        if (body == null || state >= OK) return;
        work();
        h.removeCallbacks(slow);
        h.postDelayed(slow, SLOW_MS);
        alive();
    }

    /** الشركة ردت: لو كان «الشبكة بطيئة» نرجعوا للذهبي. */
    void answered() {
        h.removeCallbacks(slow);
        if (body == null || state >= OK) return;
        work();
        alive();
    }

    private void work() {
        state = WORK;
        body.msg.setText(what);
        body.msg.setTextColor(TXT);
        body.ring.set(WORK, -1);
    }

    /** رقم انقرا توا. */
    void value(String label, String v) {
        if (body == null || v == null || state >= OK) return;
        boolean fresh = !vals.containsKey(label);
        vals.put(label, v);
        rows();
        if (fresh && anim && body.list.getChildCount() > 0) {
            View r = body.list.getChildAt(body.list.getChildCount() - 1);
            r.setAlpha(0f);
            r.setTranslationY(Ui.dp(c, 14));
            r.animate().alpha(1f).translationY(0).setDuration(260).setInterpolator(OUT).start();
        }
        alive();
    }

    /** خلصت القراءة: صح ولا حمرا بالسبب، وتنشال بعد لحظة. */
    void end(boolean ok, String msg) {
        h.removeCallbacksAndMessages(null);
        onStop = null;
        if (body == null) return;
        state = ok ? OK : FAIL;
        body.center.setText("");
        body.count.setText("");
        body.msg.setText(msg);
        body.msg.setTextColor(ok ? GOLD1 : RED);
        body.ring.set(state, 1);
        // الشريط يقعد (بلا زر) باش ضغطة متأخرة على «إيقاف» ما تمشيش للشاشة اللي تحت
        if (stopBtn != null) stopBtn.setVisibility(View.INVISIBLE);
        h.postDelayed(this::hide, ok ? 1300 : 1700);
    }

    void hide() {
        h.removeCallbacksAndMessages(null);
        WindowManager wm = c.getSystemService(WindowManager.class);
        if (body != null) {
            body.ring.set(FAIL, 1);
            try { wm.removeViewImmediate(body); } catch (RuntimeException ignored) { }
        }
        if (strip != null) try { wm.removeViewImmediate(strip); } catch (RuntimeException ignored) { }
        body = null; strip = null; stopBtn = null; onStop = null;
        vals.clear(); before.clear();
    }

    /** المستخدم ضغط «إيقاف» (ولا عملية قفل بدت فوق القراءة). */
    public void stop() {
        Runnable r = onStop;
        onStop = null;
        if (r != null) r.run();
    }

    // ------------------------------------------------------------------ داخلي
    private static final TimeInterpolator OUT = new DecelerateInterpolator(1.6f);

    private final Runnable slow = () -> {
        if (this.body == null || this.state != WORK) return;
        this.state = SLOW;
        this.body.msg.setText("الشبكة بطيئة · نستنوا رد " + this.op);
        this.body.msg.setTextColor(AMB);
        this.body.ring.set(SLOW, -1);
    };

    private final Runnable stuck = () -> { Runnable r = this.onStop; this.hide(); if (r != null) r.run(); };

    /** مكالمة جاية وحارس يقرا: نوقفوا ونشيلوا الغطاء على طول، باش يشوفها ويرد. */
    private final Runnable ring = new Runnable() {
        @Override public void run() {
            if (body == null || state >= OK) return;
            if (ringing()) { stop(); hide(); return; }
            h.postDelayed(this, 700);
        }
    };

    private boolean ringing() {
        if (fakeRinging) return true;
        try { return c.getSystemService(android.media.AudioManager.class).getMode() == android.media.AudioManager.MODE_RINGTONE; }
        catch (RuntimeException e) { return false; }
    }

    private void alive() { h.removeCallbacks(stuck); h.postDelayed(stuck, STUCK_MS); }

    /** سطر واحد لخط خلص: «9.350 د.ل · 1.1 ق.ب». */
    private String brief() {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Map.Entry<String, String> e : vals.entrySet()) {
            if (e.getValue().matches("\\d{4}-\\d{2}-\\d{2}") || n == 2) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(e.getValue());
            n++;
        }
        return b.length() == 0 ? "✓" : b.toString();
    }

    private void rows() {
        body.list.removeAllViews();
        for (String[] x : before) body.list.addView(row(x[0], x[1]));
        for (Map.Entry<String, String> e : vals.entrySet()) body.list.addView(row(e.getKey(), e.getValue()));
        body.requestLayout();
    }

    private View row(String label, String v) {
        LinearLayout r = new LinearLayout(c);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int m = Ui.dpi(c, 16);
        r.setPadding(m, 0, m, 0);
        r.setBackground(Ui.round(c, 0x1AC79A3E, 0x73C79A3E, 1, 14));
        TextView a = text(label, 13, Ui.med, MUTED), b = text(v, 17, Ui.bold, GOLD1);
        a.setSingleLine(true);
        a.setEllipsize(TextUtils.TruncateAt.END);
        b.setSingleLine(true);
        r.addView(a, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(b, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dpi(c, 42));
        lp.bottomMargin = Ui.dpi(c, 10);
        r.setLayoutParams(lp);
        return r;
    }

    /** بخط تجوال، نفس مقاسات المعاينة (dp)، ومن اليمين لليسار: «9.350 د.ل» الرقم أول. */
    private TextView text(CharSequence s, float size, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size * scale());
        t.setIncludeFontPadding(false);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        return t;
    }

    /** الخط الكبير في إعدادات الجوال يكبّر الغطاء شوية (لين 15%) من غير ما يطلع عن مكانه. */
    private float scale() { return Math.max(1f, Math.min(1.15f, c.getResources().getConfiguration().fontScale)); }

    private boolean motion() {
        Boolean f = forceAnim;
        if (f != null) return f;
        try { return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f; }
        catch (RuntimeException e) { return true; }
    }

    private void show() {
        anim = motion();
        WindowManager wm = c.getSystemService(WindowManager.class);
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        Body v = new Body(c);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try { wm.addView(v, lp); body = v; } catch (RuntimeException e) { body = null; return; }

        FrameLayout s = new FrameLayout(c);
        TextView b = text("إيقاف", 16, Ui.bold, GOLD1);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(c, 0x00000000, 0x99C79A3E, 1.3f, 25));
        b.setContentDescription("إيقاف قراءة الرصيد");
        b.setOnClickListener(x -> stop());
        android.graphics.Point size = new android.graphics.Point();
        wm.getDefaultDisplay().getRealSize(size);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Math.round(Math.min(size.x, size.y) * 0.42f), Ui.dpi(c, 50),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bl.bottomMargin = Ui.dpi(c, 46);
        s.addView(b, bl);
        s.setClickable(true);
        WindowManager.LayoutParams sl = new WindowManager.LayoutParams(-1, Ui.dpi(c, 116),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        sl.gravity = Gravity.BOTTOM;
        sl.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try { wm.addView(s, sl); strip = s; stopBtn = b; } catch (RuntimeException ignored) { }
    }

    /** نفس توزيع المعاينة: الحلقة في ثلث الشاشة الفوقاني، الأرقام تحتها. وبالعرض: الحلقة يمين والأرقام يسار. */
    private final class Body extends ViewGroup {
        final TextView head, who, center, count, msg;
        final LinearLayout list;
        final Ring ring;

        Body(Context c) {
            super(c);
            setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF101728, 0xFF07090F}));
            head = text("حارس يقرا رصيد خطوطك", 15, Ui.med, MUTED);
            who = text("", 13, Ui.bold, GOLD2);
            center = text("", 22, Ui.bold, GOLD1);
            count = text("", 13, Ui.med, MUTED);
            msg = text("", 17, Ui.bold, TXT);
            msg.setMaxLines(3);
            msg.setLineSpacing(0, 1.25f);
            msg.setEllipsize(TextUtils.TruncateAt.END);
            center.setMaxLines(2);
            for (TextView t : new TextView[]{head, who, center, count, msg}) t.setGravity(Gravity.CENTER);
            list = new LinearLayout(c);
            list.setOrientation(LinearLayout.VERTICAL);
            ring = new Ring(c);
            for (View x : new View[]{ring, head, who, center, count, msg, list}) addView(x);
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), hh = MeasureSpec.getSize(hs);
            setMeasuredDimension(w, hh);
            float r = r(w, hh);
            int box = Math.round(2 * (r + dp(16)));
            ring.measure(exact(box), exact(box));
            int half = w > hh ? w / 2 : w;
            center.measure(most(Math.round(r * 1.6f)), most(hh));
            for (TextView t : new TextView[]{head, who, count, msg}) t.measure(most(Math.round(half * 0.88f)), most(hh));
            list.measure(exact(Math.round(half * 0.8f)), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }

        private float r(int w, int hh) { return Math.min(w, hh) * 0.2f; }
        private float dp(float v) { return Ui.dp(getContext(), v); }
        private int exact(int v) { return MeasureSpec.makeMeasureSpec(v, MeasureSpec.EXACTLY); }
        private int most(int v) { return MeasureSpec.makeMeasureSpec(v, MeasureSpec.AT_MOST); }

        private void mid(View v, float cx, float cy) {
            int x = Math.round(cx - v.getMeasuredWidth() / 2f), y = Math.round(cy - v.getMeasuredHeight() / 2f);
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }

        @Override protected void onLayout(boolean ch, int l, int t, int rr, int b) {
            int w = rr - l, hh = b - t;
            boolean wide = w > hh;
            float r = r(w, hh), cx = wide ? w * 0.75f : w / 2f, cy = wide ? hh * 0.42f : hh * 0.34f;
            mid(ring, cx, cy);
            boolean named = who.getVisibility() == VISIBLE;
            mid(head, cx, cy - r - dp(named ? 58 : 39));
            mid(who, cx, cy - r - dp(33));
            mid(center, cx, cy - dp(2));
            mid(count, cx, cy + center.getMeasuredHeight() / 2f + dp(13));
            float my = cy + r + dp(30);
            msg.layout(Math.round(cx - msg.getMeasuredWidth() / 2f), Math.round(my), Math.round(cx + msg.getMeasuredWidth() / 2f), Math.round(my) + msg.getMeasuredHeight());
            // الأرقام لازم تقعد كلها فوق «إيقاف»: لو كثروا في شاشة قصيرة نصغّروهم شوية
            float top = wide ? hh * 0.12f : Math.max(cy + r + dp(70), my + msg.getMeasuredHeight() + dp(18));
            float room = hh - (wide ? dp(16) : dp(112)) - top;
            float k = list.getMeasuredHeight() <= room || room <= 0 ? 1f : room / list.getMeasuredHeight();
            float lx = wide ? w * 0.25f : w / 2f;
            int x = Math.round(lx - list.getMeasuredWidth() / 2f);
            list.setPivotX(list.getMeasuredWidth() / 2f);
            list.setPivotY(0);
            list.setScaleX(k);
            list.setScaleY(k);
            list.layout(x, Math.round(top), x + list.getMeasuredWidth(), Math.round(top) + list.getMeasuredHeight());
        }
    }

    /** الحلقة: مسار خافت، قوس اللي خلص، وقوس يدور وحارس يستنى. */
    private final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final Path mark = new Path();
        private int st = WORK;
        private float to, now;
        private long last;
        private float angle = 40;
        private boolean screenOn = true;

        Ring(Context c) { super(c); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); }

        void set(int s, float frac) { st = s; if (frac >= 0) to = frac; last = 0; invalidate(); }

        private boolean moving() { return anim && screenOn && st <= SLOW && isAttachedToWindow(); }

        @Override public void onScreenStateChanged(int s) {
            super.onScreenStateChanged(s);
            screenOn = s == SCREEN_STATE_ON;
            last = 0;
            if (screenOn) invalidate();
        }

        @Override protected void onDraw(Canvas g) {
            frames++;
            float d = Ui.dp(getContext(), 1), cx = getWidth() / 2f, cy = getHeight() / 2f, r = cx - 16 * d;
            long t = SystemClock.uptimeMillis();
            if (moving()) {
                float dt = last == 0 ? 0 : Math.min(64, t - last);
                angle = (angle + dt * 0.22f) % 360;
                now += (to - now) * Math.min(1, dt / 180f);
            } else now = to;
            last = t;
            box.set(cx - r, cy - r, cx + r, cy + r);
            p.setShader(null);
            p.setStrokeWidth(5 * d);
            p.setColor(0x26C79A3E);
            g.drawCircle(cx, cy, r, p);
            if (st >= OK) {
                p.setColor(st == OK ? GOLD1 : RED);
                p.setStrokeWidth(6 * d);
                g.drawCircle(cx, cy, r, p);
                p.setStrokeWidth(5 * d);
                mark.rewind();
                float s = r * (st == OK ? 0.32f : 0.22f);
                if (st == OK) { mark.moveTo(cx - s, cy); mark.lineTo(cx - s * 0.25f, cy + s * 0.7f); mark.lineTo(cx + s, cy - s * 0.6f); }
                else { mark.moveTo(cx - s, cy - s); mark.lineTo(cx + s, cy + s); mark.moveTo(cx + s, cy - s); mark.lineTo(cx - s, cy + s); }
                g.drawPath(mark, p);
                return;
            }
            if (now > 0.005f) {
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, GOLD1, GOLD3, Shader.TileMode.CLAMP));
                g.drawArc(box, -90, 360 * now, false, p);
                p.setShader(null);
            }
            int col = st == SLOW ? AMB : GOLD2;
            p.setColor(col);
            p.setStrokeWidth(6 * d);
            g.drawArc(box, angle, 70, false, p);
            p.setColor((col & 0x00FFFFFF) | 0x59000000);
            p.setStrokeWidth(1.5f * d);
            g.drawCircle(cx, cy, r + 13 * d, p);
            // 60 صورة في الثانية تكفي (شاشة S25 تمشي 120)، والحلقة بس هي اللي تعاود ترسم
            if (moving()) postInvalidateDelayed(16);
        }
    }
}
