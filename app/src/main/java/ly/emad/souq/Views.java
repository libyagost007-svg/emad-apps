package ly.emad.souq;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** رسومات مخصصة: الرسم البياني، الدائرة متاع الدرجة، والمفتاح الذهبي. */
final class Views {
    private Views() { }

    /** نص في سطر واحد يصغر خطه لين يدخل في مكانه، عشان اسم العملة ما يتكسرش حرف حرف لما الخط كبير والشاشة ضيقة. */
    static final class Fit extends android.widget.TextView {
        final float max;
        Fit(Context c, CharSequence s, float sp, android.graphics.Typeface tf, int color) {
            super(c);
            setText(s);
            setTypeface(tf);
            setTextColor(color);
            setIncludeFontPadding(false);
            setSingleLine(true);
            setTextDirection(View.TEXT_DIRECTION_RTL);
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
            max = getTextSize();
        }
        @Override protected void onMeasure(int w, int h) {
            if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
                float avail = MeasureSpec.getSize(w) - getCompoundPaddingStart() - getCompoundPaddingEnd();
                float min = max * 0.5f, size = max;
                Paint p = new Paint(getPaint());
                p.setTextSize(size);
                while (size > min && p.measureText(getText().toString()) > avail) { size *= 0.94f; p.setTextSize(size); }
                if (Math.abs(size - getTextSize()) > 0.5f) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
            }
            super.onMeasure(w, h);
        }
    }

    static final class Series {
        final double[] v; final int color; final boolean dashed, area;
        Series(double[] v, int color, boolean dashed, boolean area) { this.v = v; this.color = color; this.dashed = dashed; this.area = area; }
    }

    /** رسم خطوط الأسعار. sparkline=true بدون محاور. */
    static final class Chart extends View {
        final List<Series> series = new ArrayList<>();
        String left = "", right = "";
        boolean spark, showPeak = true;
        String peakLabel = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Chart(Context c, boolean spark) { super(c); this.spark = spark; setLayerType(LAYER_TYPE_SOFTWARE, null); }

        void set(List<Series> s, String left, String right) {
            series.clear(); series.addAll(s); this.left = left; this.right = right; invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            int n = 0;
            for (Series s : series) {
                n = Math.max(n, s.v.length);
                for (double x : s.v) if (!Double.isNaN(x)) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
            }
            int points = 0;
            if (!series.isEmpty()) for (double x : series.get(0).v) if (!Double.isNaN(x)) points++;
            if (n < 2 || lo == Double.MAX_VALUE || points < 2) {
                p.setColor(Ui.MUTE); p.setTextSize((spark ? 11 : 12) * d); p.setTypeface(Ui.reg); p.setTextAlign(Paint.Align.CENTER);
                cv.drawText("الرسم يبان لما يتجمع سعر يومين أو أكثر", w / 2, h / 2 + 4 * d, p);
                return;
            }
            float padL = spark ? 0 : 30 * d, padB = spark ? 2 * d : 22 * d, padT = spark ? 6 * d : 10 * d;
            if (spark) { double m = (hi - lo) * 0.25 + 0.01; lo -= m; hi += m; }
            else {
                double step = niceStep((hi - lo) / 4);
                lo = Math.floor(lo / step) * step - (hi - lo < step ? step : 0);
                hi = Math.ceil(hi / step) * step;
                if (hi - lo < step) hi = lo + step;
                p.setTextSize(10.5f * d); p.setTypeface(Ui.reg); p.setTextAlign(Paint.Align.RIGHT);
                for (double y = lo; y <= hi + 1e-9; y += step) {
                    float yy = (float) (padT + (h - padT - padB) * (1 - (y - lo) / (hi - lo)));
                    p.setColor(Ui.TRACK); p.setStrokeWidth(d); p.setPathEffect(new DashPathEffect(new float[]{3 * d, 5 * d}, 0));
                    cv.drawLine(padL, yy, w, yy, p);
                    p.setPathEffect(null); p.setColor(Ui.MUTE); p.setStyle(Paint.Style.FILL);
                    cv.drawText(fmt(y, step), padL - 6 * d, yy + 4 * d, p);
                }
                // المحاذاة يمين/شمال تنقلب مع النص العربي، فنوسّط كل تاريخ في مكانه
                p.setTextAlign(Paint.Align.CENTER);
                cv.drawText(left, padL + p.measureText(left) / 2, h - 4 * d, p);
                cv.drawText(right, w - p.measureText(right) / 2, h - 4 * d, p);
            }
            float gw = w - padL, gh = h - padT - padB;
            for (int si = series.size() - 1; si >= 0; si--) {
                Series s = series.get(si);
                Path path = new Path();
                boolean started = false;
                float fx = 0, lx = 0, ly = 0;
                for (int i = 0; i < s.v.length; i++) {
                    if (Double.isNaN(s.v[i])) continue;
                    float x = padL + gw * i / (float) (n - 1);
                    float y = (float) (padT + gh * (1 - (s.v[i] - lo) / (hi - lo)));
                    if (!started) { path.moveTo(x, y); fx = x; started = true; } else path.lineTo(x, y);
                    lx = x; ly = y;
                }
                if (!started) continue;
                if (s.area) {
                    Path a = new Path(path);
                    a.lineTo(lx, padT + gh); a.lineTo(fx, padT + gh); a.close();
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new LinearGradient(0, padT, 0, padT + gh, (s.color & 0x00FFFFFF) | 0x61000000, s.color & 0x00FFFFFF, Shader.TileMode.CLAMP));
                    cv.drawPath(a, p);
                    p.setShader(null);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth((s.dashed ? 1.8f : 2.5f) * d);
                p.setColor(s.color);
                p.setPathEffect(s.dashed ? new DashPathEffect(new float[]{5 * d, 4 * d}, 0) : null);
                cv.drawPath(path, p);
                p.setPathEffect(null);
                if (si == 0) {
                    p.setStyle(Paint.Style.FILL); p.setColor(Ui.GOLD_L);
                    cv.drawCircle(lx, ly, 5 * d, p);
                    p.setStyle(Paint.Style.STROKE); p.setColor(Ui.BG1); p.setStrokeWidth(2 * d);
                    cv.drawCircle(lx, ly, 5 * d, p);
                }
            }
            if (!spark && showPeak && !series.isEmpty()) {
                double[] v = series.get(0).v;
                int pi = -1;
                for (int i = 0; i < v.length; i++) if (!Double.isNaN(v[i]) && (pi < 0 || v[i] > v[pi])) pi = i;
                if (pi >= 0) {
                    float x = padL + gw * pi / (float) (n - 1), y = (float) (padT + gh * (1 - (v[pi] - lo) / (hi - lo)));
                    p.setStyle(Paint.Style.FILL); p.setColor(Ui.GOLD_L); cv.drawCircle(x, y, 5.5f * d, p);
                    p.setStyle(Paint.Style.STROKE); p.setColor(Ui.BG1); p.setStrokeWidth(2.5f * d); cv.drawCircle(x, y, 5.5f * d, p);
                    String t = String.format(Locale.US, "%.2f", v[pi]);
                    float bw = 64 * d, bh = 26 * d;
                    float bx = Math.max(padL, Math.min(w - bw, x - bw / 2)), by = y + 10 * d;
                    if (by + bh > padT + gh) by = y - bh - 10 * d;
                    p.setStyle(Paint.Style.FILL); p.setColor(0xF20C111B);
                    cv.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), 9 * d, 9 * d, p);
                    p.setStyle(Paint.Style.STROKE); p.setColor(0x80D9B46C); p.setStrokeWidth(d);
                    cv.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), 9 * d, 9 * d, p);
                    p.setStyle(Paint.Style.FILL); p.setColor(Ui.GOLD_L); p.setTypeface(Ui.bold); p.setTextSize(13 * d); p.setTextAlign(Paint.Align.CENTER);
                    cv.drawText(t, bx + bw / 2, by + bh / 2 + 4.5f * d, p);
                }
            }
        }

        static double niceStep(double raw) {
            double[] steps = {0.05, 0.1, 0.2, 0.25, 0.5, 1, 2, 2.5, 5, 10};
            for (double s : steps) if (s >= raw) return s;
            return 10;
        }

        static String fmt(double v, double step) {
            return step >= 1 ? String.valueOf(Math.round(v)) : String.format(Locale.US, step >= 0.1 ? "%.1f" : "%.2f", v);
        }
    }

    /** دائرة الدرجة من 100. */
    static final class Ring extends View {
        int score; int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Ring(Context c, int score, int color) { super(c); this.score = score; this.color = color; }

        @Override protected void onDraw(Canvas cv) {
            float d = getResources().getDisplayMetrics().density, s = Math.min(getWidth(), getHeight()), st = 3.5f * d;
            RectF r = new RectF(st, st, s - st, s - st);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(st); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.TRACK); cv.drawArc(r, 0, 360, false, p);
            if (score > 0) { p.setColor(color); cv.drawArc(r, -90, 360f * score / 100f, false, p); }
            p.setStyle(Paint.Style.FILL); p.setColor(color); p.setTypeface(Ui.bold); p.setTextSize(12.5f * d); p.setTextAlign(Paint.Align.CENTER);
            cv.drawText(score >= 0 ? String.valueOf(score) : "؟", s / 2, s / 2 + 4.5f * d, p);
        }
    }

    /** مفتاح تشغيل ذهبي. */
    static final class Toggle extends View {
        boolean on;
        interface OnChange { void changed(boolean on); }
        OnChange listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Toggle(Context c, boolean on) {
            super(c); this.on = on;
            setOnClickListener(v -> { this.on = !this.on; invalidate(); if (listener != null) listener.changed(this.on); });
            setContentDescription(on ? "شغال" : "مطفي");
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            p.setStyle(Paint.Style.FILL);
            if (on) p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFFF6E3B0, Ui.GOLD, Ui.GOLD_D}, null, Shader.TileMode.CLAMP));
            else p.setColor(Ui.TRACK);
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setShader(null);
            p.setColor(on ? Ui.BG1 : 0xFF8C95A5);
            float cx = on ? w - r : r;
            cv.drawCircle(cx, r, r - 3 * getResources().getDisplayMetrics().density, p);
            setContentDescription(on ? "شغال" : "مطفي");
        }
    }
}
