package ly.emad.cards;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;

/**
 * خانة الرقم السري: أربع خانات بألوان المصرف ونجمة ✱ لكل رقم.
 * الخانة اللي عليها الدور تتوهج، وعند الاكتمال تنبض النجوم وتمر لمعة،
 * ولو الرقم ناقص (error) تهتز الخانات بحواف حمراء. يظل حقل إدخال عادي في الكود.
 */
public final class PinField extends EditText {
    private static final int RED = 0xFFD9534F, EMPTY = 0xFFF4F6FA, LINE = 0xFFB4BCC8, RING = 0xFFB4BAC4, INK = 0xFF1B222B;
    private int acc = 0xFF0F4F94, light = 0xFF7FB8F0;
    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG),
            star = new Paint(Paint.ANTI_ALIAS_FLAG), ph = new Paint(Paint.ANTI_ALIAS_FLAG),
            digit = new Paint(Paint.ANTI_ALIAS_FLAG), shim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long[] popAt = new long[4];
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private final OvershootInterpolator over = new OvershootInterpolator(2.2f);
    private long doneAt = -1;
    private int lastLen;
    private boolean error, ready;
    private Runnable onEdit;

    public PinField(Context c) { this(c, null); }

    public PinField(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setBackground(null);
        setCursorVisible(false);
        setTextColor(Color.TRANSPARENT);
        setHintTextColor(Color.TRANSPARENT);
        setHighlightColor(Color.TRANSPARENT);
        setLongClickable(false);
        setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        if ((getInputType() & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_NUMBER) {
            setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        }
        setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            public boolean onCreateActionMode(ActionMode m, Menu u) { return false; }
            public boolean onPrepareActionMode(ActionMode m, Menu u) { return false; }
            public boolean onActionItemClicked(ActionMode m, MenuItem i) { return false; }
            public void onDestroyActionMode(ActionMode m) { }
        });
        fill.setStyle(Paint.Style.FILL);
        edge.setStyle(Paint.Style.STROKE);
        star.setStyle(Paint.Style.STROKE);
        star.setStrokeCap(Paint.Cap.ROUND);
        ph.setStyle(Paint.Style.STROKE);
        ph.setColor(RING);
        digit.setColor(INK);
        digit.setTextAlign(Paint.Align.CENTER);
        digit.setTypeface(Typeface.DEFAULT_BOLD);
        lastLen = length();
        ready = true;
    }

    // الخانات تبان فورًا — حتى قبل ما ترتفع لوحة المفاتيح ويكتمل تخطيط النافذة
    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        super.onMeasure(wSpec, hSpec);
        int min = (int) (64 * d);   // ارتفاع كافٍ لرسم الخانات مهما كان قياس الأب المؤقّت
        if (getMeasuredHeight() < min) setMeasuredDimension(getMeasuredWidth(), min);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int bo) {
        super.onLayout(changed, l, t, r, bo);
        invalidate();   // أهم إصلاح: أول ما ياخذ الحقل عرضه وموقعه، ارسم الخانات الفاضية — بلا انتظار أول رقم
    }

    private final android.view.ViewTreeObserver.OnGlobalLayoutListener relayout = this::invalidate;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // إعادة الرسم بعد اكتمال كل تخطيط (أهم من invalidate داخل onLayout الذي قد يُتجاهل)
        getViewTreeObserver().addOnGlobalLayoutListener(relayout);
        // ودفعات زمنية تلتقط استقرار النافذة ولوحة المفاتيح — فتظهر الخانات الفاضية بلا انتظار أول رقم
        for (long t : new long[]{0, 120, 300, 600, 1000}) postDelayed(this::invalidate, t);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnGlobalLayoutListener(relayout);
    }

    /** ألوان ثيم المصرف. */
    public void setColors(int acc, int light) {
        this.acc = acc;
        this.light = light;
        invalidate();
    }

    /** يُستدعى مع أي تعديل من المستخدم (لإخفاء رسالة الخطأ تحت الخانات). */
    public void setOnEdit(Runnable r) { onEdit = r; }

    /** الرقم ناقص: اهتزاز وحواف حمراء لين يعدّل. */
    public void error() {
        error = true;
        ObjectAnimator.ofFloat(this, View.TRANSLATION_X, 0, -9 * d, 8 * d, -5 * d, 3 * d, 0).setDuration(450).start();
        invalidate();
    }

    @Override
    public void setInputType(int type) {
        super.setInputType(type);
        if (ready) invalidate(); // زر العين: نجوم أو أرقام
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int before, int after) {
        super.onTextChanged(text, start, before, after);
        if (!ready) return; // يُستدعى من داخل منشئ EditText قبل تجهيز الحقل
        long now = SystemClock.uptimeMillis();
        int n = text.length();
        for (int i = start; i < Math.min(4, start + after); i++) popAt[i] = now;
        doneAt = n >= 4 && lastLen < 4 ? now : (n < 4 ? -1 : doneAt);
        lastLen = n;
        if (error) error = false;
        if (onEdit != null) onEdit.run();
        invalidate();
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect prev) {
        super.onFocusChanged(focused, direction, prev);
        invalidate();
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    private static int alpha(int c, float a) { return (c & 0xFFFFFF) | ((int) (a * 255) << 24); }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c); // زر العين فقط (النص شفاف)
        long now = SystemClock.uptimeMillis();
        CharSequence txt = getText();
        String t = txt == null ? "" : txt.toString();
        int n = Math.min(4, t.length());
        boolean shown = (getInputType() & InputType.TYPE_MASK_VARIATION) != InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int vw = getWidth() > 0 ? getWidth() : c.getWidth();
        int vh = getHeight() > 0 ? getHeight() : c.getHeight();
        if (vw <= 0) return; // لا شيء يُرسم بعد؛ onLayout/OnGlobalLayout سيعيدان الرسم
        // مساحة ثابتة للعين بدل getCompoundPadding (الذي قد يبتلع العرض فتختفي الخانات)
        float eyeReserve = 46 * d;
        float left = rtl ? getPaddingLeft() + eyeReserve : getPaddingLeft();
        float right = rtl ? vw - getPaddingRight() : vw - getPaddingRight() - eyeReserve;
        float gap = 12 * d;
        float bh = vh - 12 * d; if (bh < 44 * d) bh = 44 * d;
        float bw = Math.min(62 * d, (right - left - 12 * d - 3 * gap) / 4f);
        if (bw < 24 * d) bw = Math.max(28 * d, (right - left - 3 * gap) / 4f); // احتياط لو الحساب ضيّق
        float total = 4 * bw + 3 * gap, x0 = left + (right - left - total) / 2f, y0 = Math.max(6 * d, (vh - bh) / 2f), rad = 13 * d;
        boolean done = n >= 4 && !error, anim = false;
        float pulse = 1f;
        if (done && doneAt > 0 && now - doneAt < 500) {
            pulse = 1f + .32f * (float) Math.sin(Math.PI * (now - doneAt) / 500f);
            anim = true;
        }
        clip.reset();
        for (int k = 0; k < 4; k++) {
            float x = rtl ? x0 + (3 - k) * (bw + gap) : x0 + k * (bw + gap);
            r.set(x, y0, x + bw, y0 + bh);
            boolean active = isFocused() && !error && k == n;
            // توهج الخانة الحالية بلون المصرف
            if (active) {
                edge.setStrokeWidth(4 * d);
                edge.setColor(alpha(acc, .16f));
                r.inset(-2 * d, -2 * d);
                c.drawRoundRect(r, rad + 2 * d, rad + 2 * d, edge);
                edge.setStrokeWidth(3 * d);
                edge.setColor(alpha(acc, .08f));
                r.inset(-3 * d, -3 * d);
                c.drawRoundRect(r, rad + 5 * d, rad + 5 * d, edge);
                r.set(x, y0, x + bw, y0 + bh);
            } else if (done) {
                edge.setStrokeWidth(3 * d);
                edge.setColor(alpha(acc, .14f));
                r.inset(-1.5f * d, -1.5f * d);
                c.drawRoundRect(r, rad + 1.5f * d, rad + 1.5f * d, edge);
                r.set(x, y0, x + bw, y0 + bh);
            }
            fill.setColor(error ? mix(0xFFFFFFFF, RED, .06f) : active ? mix(0xFFFFFFFF, acc, .04f) : EMPTY);
            c.drawRoundRect(r, rad, rad, fill);
            boolean plain = !active && !done && !error;
            float sw = (plain ? 2f : 1.5f) * d;   // الخانة الفاضية بإطار أوضح على الخلفية البيضا
            edge.setStrokeWidth(sw);
            edge.setColor(error ? RED : (active || done) ? acc : LINE);
            r.inset(sw / 2f, sw / 2f);
            c.drawRoundRect(r, rad, rad, edge);
            r.set(x, y0, x + bw, y0 + bh);
            clip.addRoundRect(r, rad, rad, Path.Direction.CW);
            float cx = r.centerX(), cy = r.centerY();
            if (k < n) {
                float p = popAt[k] == 0 ? 1f : Math.min(1f, (now - popAt[k]) / 360f);
                if (p < 1f) anim = true;
                float s = over.getInterpolation(p) * pulse;
                c.save();
                c.translate(cx, cy);
                if (shown) {
                    c.scale(s, s);
                    digit.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 22, getResources().getDisplayMetrics()));
                    c.drawText(String.valueOf(t.charAt(k)), 0, -(digit.ascent() + digit.descent()) / 2f, digit);
                } else {
                    c.rotate(-90f * (1f - p));
                    c.scale(s, s);
                    drawStar(c);
                }
                c.restore();
            } else {
                ph.setStrokeWidth(1.6f * d);
                c.drawCircle(cx, cy, 4.2f * d, ph);
            }
        }
        // لمعة تمر على الخانات عند الاكتمال
        if (done && doneAt > 0) {
            float q = (now - doneAt - 80) / 750f;
            if (q < 1f) {
                anim = true;
                if (q > 0f) {
                    float band = 70 * d, sx = x0 - 90 * d + (total + 180 * d) * q;
                    shim.setShader(new LinearGradient(sx, 0, sx + band, 0,
                            new int[]{0x00FFFFFF, alpha(mix(light, 0xFFFFFFFF, .55f), .95f), 0x00FFFFFF},
                            null, Shader.TileMode.CLAMP));
                    c.save();
                    c.clipPath(clip);
                    c.drawRect(sx, y0, sx + band, y0 + bh, shim);
                    c.restore();
                }
            }
        }
        if (anim) postInvalidateOnAnimation();
    }

    /** نجمة سداسية ✱: ثلاث خطوط بنهايات مدوّرة بلون المصرف. */
    private void drawStar(Canvas c) {
        float L = 6.5f * d;
        star.setColor(acc);
        star.setStrokeWidth(2.35f * d);
        c.drawLine(0, -L, 0, L, star);
        float dx = (float) (L * Math.cos(Math.toRadians(30))), dy = L / 2f;
        c.drawLine(-dx, -dy, dx, dy, star);
        c.drawLine(-dx, dy, dx, -dy, star);
    }
}
