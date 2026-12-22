package ly.emad.roam;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

/** يرسم زرّ التبديل (ودجت الشاشة الرئيسية) بأي شكل/لون/أيقونة/خط، حسب الحالة. */
final class WidgetRender {
    static final int RED1 = 0xFFFF6B7D, RED2 = 0xFF7D0F20, INK = Ui.INK, TEXT = 0xFFF3EAD6, MUTED = 0xFF9BA6BE;

    private static float dp(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }

    private static int withA(int color, int pct) {
        int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0, Math.min(100, pct)) / 100f);
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** يبني صورة الزر بالكامل (الزر + النص) بمقاس يناسب خلية الودجت. */
    static Bitmap render(Context c, WidgetCfg w, boolean on, int cellWpx, int cellHpx) {
        Ui.init(c);
        float d = c.getResources().getDisplayMetrics().density;
        int btn = Math.round(w.size * d);
        boolean bar = w.shape == WidgetCfg.BAR && w.bg == WidgetCfg.BG_FULL;

        boolean showName = w.label == WidgetCfg.L_BOTH || w.label == WidgetCfg.L_NAME;
        boolean showState = w.label == WidgetCfg.L_BOTH || w.label == WidgetCfg.L_STATE;
        String name = w.line != null ? w.line : "الخط";
        String state = on ? "مفعّل" : "موقوف";

        int wpx = Math.max(btn + Math.round(dp(c, 8)), cellWpx > 0 ? cellWpx : btn + 1);
        int hpx;
        if (bar) {
            hpx = Math.max(Math.round(dp(c, 84)), cellHpx > 0 ? Math.min(cellHpx, Math.round(dp(c, 110))) : Math.round(dp(c, 84)));
            wpx = Math.max(Math.round(dp(c, 200)), cellWpx > 0 ? cellWpx : wpx);
        } else {
            float textH = (w.label == WidgetCfg.L_NONE) ? 0 : dp(c, w.textSize + (w.label == WidgetCfg.L_BOTH ? 20 : 8));
            hpx = btn + Math.round(textH) + Math.round(dp(c, 8));
            if (cellHpx > 0) hpx = Math.min(hpx, cellHpx);
        }

        Bitmap bm = Bitmap.createBitmap(Math.max(1, wpx), Math.max(1, hpx), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Typeface tf = w.typeface(c);

        if (bar && w.bg == WidgetCfg.BG_FULL) { drawBar(c, cv, w, on, wpx, hpx, tf); return bm; }

        float cx = wpx / 2f, cy = btn / 2f + dp(c, 2);
        drawButton(c, cv, w, on, cx, cy, btn / 2f);

        // النص تحت الزر
        if (w.label != WidgetCfg.L_NONE) {
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(tf);
            float y = btn + dp(c, w.textSize) + dp(c, 4);
            int[] oc = on ? w.onColor() : w.offColor();
            if (showName) {
                tp.setTextSize(dp(c, w.textSize));
                tp.setColor(oc[0]);
                cv.drawText(fit(name, wpx - dp(c, 6), tp), cx, y, tp);
            }
            if (showState) {
                float sy = showName ? y + dp(c, w.textSize + 3) : y;
                tp.setTextSize(dp(c, Math.max(9, w.textSize - 3)));
                tp.setColor(MUTED);
                cv.drawText(state, cx, sy, tp);
            }
        }
        return bm;
    }

    private static void drawButton(Context c, Canvas cv, WidgetCfg w, boolean on, float cx, float cy, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] oc = on ? w.onColor() : w.offColor();
        if (w.bg == WidgetCfg.BG_NONE) { // الرمز بس: لا خلفية أبدًا، بلون الحالة مع توهّج خفيف
            int col = withA(oc[0], w.iconAlpha);
            Paint gl = new Paint(Paint.ANTI_ALIAS_FLAG);
            gl.setShader(new RadialGradient(cx, cy, r, withA(oc[0], Math.round(w.iconAlpha * 0.28f)), 0x00000000, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, r, gl);
            icon(c, cv, w, col, cx, cy, r * 0.62f);
            if (!on) offSlash(c, cv, cx, cy, r * 0.62f, col);
            return;
        }
        if (w.bg == WidgetCfg.BG_GLASS) { // زجاج: سطح شفاف وحد رفيع بلون الحالة
            float rad = r * 0.42f;
            RectF box = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setColor(withA(0x26FFFFFF, w.bgAlpha));
            cv.drawRoundRect(box, rad, rad, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(c, 1.4f)); p.setColor(withA(oc[0], Math.max(w.bgAlpha, 35)));
            cv.drawRoundRect(new RectF(box.left + 1, box.top + 1, box.right - 1, box.bottom - 1), rad, rad, p);
            p.setStyle(Paint.Style.FILL);
            int col = withA(oc[0], w.iconAlpha);
            icon(c, cv, w, col, cx, cy, r * 0.5f);
            if (!on) offSlash(c, cv, cx, cy, r * 0.5f, col);
            return;
        }
        int c1 = withA(oc[0], w.bgAlpha), c2 = withA(oc[1], w.bgAlpha);
        int base = withA(0xFF0B0F1A, w.bgAlpha), track = withA(0xFF111624, w.bgAlpha);
        int iconColor = withA((w.shape == WidgetCfg.GEM || w.shape == WidgetCfg.PILL) ? INK : (on ? oc[0] : oc[1]), w.iconAlpha);
        RectF box = new RectF(cx - r, cy - r, cx + r, cy + r);
        float rad;
        switch (w.shape) {
            case WidgetCfg.ORB: {
                SweepGradient sg = new SweepGradient(cx, cy, new int[]{c2, c1, c2}, null);
                p.setShader(sg);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(c, 3.5f));
                cv.drawCircle(cx, cy, r - dp(c, 2), p);
                p.setShader(null);
                p.setStyle(Paint.Style.FILL);
                p.setColor(base);
                cv.drawCircle(cx, cy, r - dp(c, 6), p);
                icon(c, cv, w, iconColor, cx, cy, r * 0.5f);
                return;
            }
            case WidgetCfg.GLASS: {
                p.setColor(withA(0x14FFFFFF, w.bgAlpha));
                rad = r * 0.42f;
                cv.drawRoundRect(box, rad, rad, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(c, 1.4f)); p.setColor(withA(0x33FFFFFF, w.bgAlpha));
                cv.drawRoundRect(box, rad, rad, p); p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(cx - r * 0.3f, cy + r * 0.3f, r, withA((c1 & 0xFFFFFF) | 0xAA000000, w.bgAlpha), 0x00FFFFFF, Shader.TileMode.CLAMP));
                cv.drawRoundRect(box, rad, rad, p); p.setShader(null);
                icon(c, cv, w, iconColor, cx, cy, r * 0.5f);
                return;
            }
            case WidgetCfg.MINI: {
                p.setColor(base);
                rad = r * 0.4f;
                cv.drawRoundRect(box, rad, rad, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(c, 2.2f)); p.setColor(c1);
                cv.drawRoundRect(new RectF(box.left + 1, box.top + 1, box.right - 1, box.bottom - 1), rad, rad, p);
                p.setStyle(Paint.Style.FILL);
                icon(c, cv, w, iconColor, cx, cy, r * 0.5f);
                return;
            }
            case WidgetCfg.NEON: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(c, 2.4f));
                p.setColor(c1);
                p.setShadowLayer(dp(c, 10), 0, 0, c1);
                cv.drawCircle(cx, cy, r - dp(c, 3), p);
                p.clearShadowLayer();
                p.setStyle(Paint.Style.FILL);
                icon(c, cv, w, iconColor, cx, cy, r * 0.5f);
                return;
            }
            case WidgetCfg.SIM: {
                Path sim = Ui.sim(cx, cy, r * 1.5f, r * 1.9f);
                p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, c1, c2, Shader.TileMode.CLAMP));
                cv.drawPath(sim, p);
                p.setShader(null);
                if (w.icon == WidgetCfg.I_SIM || w.icon == WidgetCfg.I_SIM2 || w.icon == WidgetCfg.I_SIM3)
                    Ui.chip(cv, cx, cy + r * 0.12f, r * 0.7f, r * 0.55f, withA(0xFF2A1E08, w.iconAlpha), withA(on ? 0x88F7E3A6 : 0x55FFFFFF, w.iconAlpha));
                else icon(c, cv, w, withA(INK, w.iconAlpha), cx, cy + r * 0.12f, r * 0.42f);
                if (!on) {
                    p.setColor(0xF0FFFFFF); p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dp(c, 4)); p.setStrokeCap(Paint.Cap.ROUND);
                    cv.drawLine(cx - r * 0.75f, cy + r * 0.95f, cx + r * 0.75f, cy - r * 0.95f, p);
                    p.setStyle(Paint.Style.FILL);
                }
                return;
            }
            case WidgetCfg.PILL: {
                float pw = r * 2.6f, ph = r * 1.1f;
                RectF pill = new RectF(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
                p.setColor(track);
                cv.drawRoundRect(pill, ph / 2, ph / 2, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(c, 1)); p.setColor(withA(0xFF2B3550, w.bgAlpha));
                cv.drawRoundRect(pill, ph / 2, ph / 2, p); p.setStyle(Paint.Style.FILL);
                float kr = ph / 2 - dp(c, 3);
                float kx = on ? pill.right - kr - dp(c, 3) : pill.left + kr + dp(c, 3);
                p.setShader(new LinearGradient(kx - kr, cy - kr, kx + kr, cy + kr, c1, c2, Shader.TileMode.CLAMP));
                cv.drawCircle(kx, cy, kr, p);
                p.setShader(null);
                icon(c, cv, w, withA(INK, w.iconAlpha), kx, cy, kr * 0.55f);
                return;
            }
            default: { // GEM
                rad = r * 0.42f;
                p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, c1, c2, Shader.TileMode.CLAMP));
                cv.drawRoundRect(box, rad, rad, p);
                p.setShader(null);
                p.setColor(0x33FFFFFF);
                cv.drawRoundRect(new RectF(box.left, box.top, box.right, box.top + r * 0.5f), rad, rad, p);
                icon(c, cv, w, iconColor, cx, cy, r * 0.5f);
            }
        }
    }

    private static void drawBar(Context c, Canvas cv, WidgetCfg w, boolean on, int wpx, int hpx, Typeface tf) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] oc = on ? w.onColor() : w.offColor();
        RectF box = new RectF(dp(c, 2), dp(c, 2), wpx - dp(c, 2), hpx - dp(c, 2));
        p.setShader(new LinearGradient(0, 0, wpx, 0, withA(on ? 0xFF2A2008 : 0xFF3A0B12, w.bgAlpha), withA(0xFF0C0E14, w.bgAlpha), Shader.TileMode.CLAMP));
        cv.drawRoundRect(box, dp(c, 24), dp(c, 24), p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(c, 1.2f)); p.setColor(on ? oc[1] : 0xFF7A2232);
        cv.drawRoundRect(box, dp(c, 24), dp(c, 24), p); p.setStyle(Paint.Style.FILL);

        float cy = hpx / 2f, r = dp(c, 27), icx = wpx - dp(c, 30);
        p.setShader(new LinearGradient(icx - r, cy - r, icx + r, cy + r, withA(oc[0], w.bgAlpha), withA(oc[1], w.bgAlpha), Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(icx - r, cy - r, icx + r, cy + r), dp(c, 16), dp(c, 16), p);
        p.setShader(null);
        icon(c, cv, w, withA(INK, w.iconAlpha), icx, cy, r * 0.5f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(tf);
        tp.setTextAlign(Paint.Align.RIGHT);
        float tx = icx - r - dp(c, 14);
        if (w.label != WidgetCfg.L_NONE && w.line != null) {
            tp.setColor(TEXT); tp.setTextSize(dp(c, Math.max(14, w.textSize + 4)));
            cv.drawText(fit(w.line, tx - dp(c, 70), tp), tx, cy - dp(c, 4), tp);
        }
        tp.setColor(oc[0]); tp.setTextSize(dp(c, w.textSize));
        cv.drawText(on ? "مفعّل" : "موقوف", tx, cy + dp(c, 18), tp);
        // كلمة الإجراء يسار
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setColor(oc[0]);
        String act = on ? "اضغط للقفل" : "اضغط للتفعيل";
        tp.setTextSize(dp(c, 12));
        cv.drawText(act, dp(c, 18), cy + dp(c, 5), tp);
    }

    private static void icon(Context c, Canvas cv, WidgetCfg w, int color, float cx, float cy, float r) {
        float stroke = dp(c, 2.6f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        switch (w.icon) {
            case WidgetCfg.I_PLANE: plane(cv, cx, cy, r, color); break;
            case WidgetCfg.I_SIM: {
                cv.drawPath(Ui.sim(cx, cy, r * 1.4f, r * 1.8f), p);
                Ui.chip(cv, cx, cy + r * 0.15f, r * 0.6f, r * 0.5f, 0x55000000, color);
                break;
            }
            case WidgetCfg.I_SIM2: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke * 0.7f);
                cv.drawPath(Ui.sim(cx, cy, r * 1.4f, r * 1.8f), p);
                p.setStyle(Paint.Style.FILL);
                Ui.chip(cv, cx, cy + r * 0.15f, r * 0.55f, r * 0.45f, color, 0x55000000);
                break;
            }
            case WidgetCfg.I_SIM3: {
                cv.drawPath(Ui.sim(cx, cy, r * 1.5f, r * 1.9f), p);
                p.setColor(0xFF0B0F1A);
                Ui.chip(cv, cx, cy + r * 0.12f, r * 0.7f, r * 0.55f, 0xFF0B0F1A, color);
                break;
            }
            case WidgetCfg.I_CHIP: {
                RectF box = new RectF(cx - r, cy - r * 0.7f, cx + r, cy + r * 0.7f);
                cv.drawRoundRect(box, r * 0.2f, r * 0.2f, p);
                Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG);
                ln.setColor(0xFF0B0F1A); ln.setStrokeWidth(stroke * 0.5f);
                for (int i = 1; i < 4; i++) { float x = box.left + box.width() * i / 4; cv.drawLine(x, box.top, x, box.bottom, ln); }
                cv.drawLine(box.left, cy - r * 0.23f, box.right, cy - r * 0.23f, ln);
                cv.drawLine(box.left, cy + r * 0.23f, box.right, cy + r * 0.23f, ln);
                break;
            }
            case WidgetCfg.I_BARS: Ui.bars(cv, cx, cy, r, color); break;
            case WidgetCfg.I_GLOBE: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke * 0.7f);
                cv.drawCircle(cx, cy, r, p);
                cv.drawLine(cx - r, cy, cx + r, cy, p);
                RectF e1 = new RectF(cx - r * 0.5f, cy - r, cx + r * 0.5f, cy + r);
                cv.drawOval(e1, p);
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case WidgetCfg.I_SIGNAL: {
                for (int i = 0; i < 3; i++) {
                    float rr = r * (0.55f + i * 0.45f);
                    RectF arc = new RectF(cx - rr, cy - rr * 0.3f, cx + rr, cy + rr * 1.7f);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke * 0.8f); p.setStrokeCap(Paint.Cap.ROUND);
                    cv.drawArc(arc, 200, 140, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx, cy + r * 0.7f, r * 0.22f, p);
                break;
            }
            case WidgetCfg.I_LOCK: {
                RectF body = new RectF(cx - r * 0.7f, cy - r * 0.1f, cx + r * 0.7f, cy + r * 0.8f);
                cv.drawRoundRect(body, r * 0.2f, r * 0.2f, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke * 0.8f);
                RectF sh = new RectF(cx - r * 0.45f, cy - r * 0.8f, cx + r * 0.45f, cy + r * 0.1f);
                cv.drawArc(sh, 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                break;
            }
            default: Ui.power(cv, cx, cy, r, color, stroke);
        }
    }

    /** خط مائل فوق الرمز لحالة المقفول (لما ما فيش خلفية تفرّق بين الحالتين غير اللون). */
    private static void offSlash(Context c, Canvas cv, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(dp(c, 3.2f));
        p.setColor(color);
        cv.drawLine(cx - r * 1.05f, cy + r * 1.05f, cx + r * 1.05f, cy - r * 1.05f, p);
    }

    private static void plane(Canvas cv, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        Path pa = new Path();
        float s = r / 10f;
        pa.moveTo(cx + 9 * s, cy + 2.5f * s);
        pa.lineTo(cx + 1 * s, cy - 2.5f * s);
        pa.lineTo(cx + 1 * s, cy - 8.5f * s);
        pa.cubicTo(cx + 1 * s, cy - 10 * s, cx - 2 * s, cy - 10 * s, cx - 2 * s, cy - 8.5f * s);
        pa.lineTo(cx - 2 * s, cy - 2.5f * s);
        pa.lineTo(cx - 10 * s, cy + 2.5f * s);
        pa.lineTo(cx - 10 * s, cy + 4.5f * s);
        pa.lineTo(cx - 2 * s, cy + 2 * s);
        pa.lineTo(cx - 2 * s, cy + 7 * s);
        pa.lineTo(cx - 4 * s, cy + 8.5f * s);
        pa.lineTo(cx - 4 * s, cy + 10 * s);
        pa.lineTo(cx - 0.5f * s, cy + 9 * s);
        pa.lineTo(cx + 3 * s, cy + 10 * s);
        pa.lineTo(cx + 3 * s, cy + 8.5f * s);
        pa.lineTo(cx + 1 * s, cy + 7 * s);
        pa.lineTo(cx + 1 * s, cy + 2 * s);
        pa.close();
        cv.drawPath(pa, p);
    }

    private static String fit(String s, float max, TextPaint tp) {
        if (s == null) return "";
        return TextUtils.ellipsize(s, tp, max, TextUtils.TruncateAt.END).toString();
    }
}
