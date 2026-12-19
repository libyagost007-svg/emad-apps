package ly.emad.lamsa;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** رسم الأداة: خلفية مستديرة شفافة حسب الإعداد، ورمز الواي فاي أو البلوتوث، وكلمة الحالة. */
final class Icons {
    private Icons() { }

    static final int OFF_COLOR = 0xFF8A93A6;

    static int alpha(int color, int pct) {
        int a = Math.round(Color.alpha(color) * Math.max(0, Math.min(100, pct)) / 100f);
        return (color & 0x00FFFFFF) | (a << 24);
    }

    static Bitmap render(Context c, int kind, boolean on, Cfg f) {
        Ui.init(c);
        int s = Math.max(24, Ui.dpi(c, f.size));
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), s, kind, on, f);
        return b;
    }

    static void draw(Canvas cv, float s, int kind, boolean on, Cfg f) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float rad = s * 0.28f, inset = s * 0.02f;
        RectF box = new RectF(inset, inset, s - inset, s - inset);
        if (f.bgA > 0) {
            p.setColor(alpha(f.bg, f.bgA));
            cv.drawRoundRect(box, rad, rad, p);
        }
        int glyph = on ? alpha(f.ic, f.icA) : alpha(OFF_COLOR, Math.round(f.icA * 0.75f));
        if (f.border && f.bgA > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, s * 0.018f));
            p.setColor(alpha(on ? f.ic : OFF_COLOR, Math.round(f.bgA * 0.45f)));
            cv.drawRoundRect(box, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
        float cx = s / 2f, cy = f.label ? s * 0.43f : s * 0.5f, g = f.label ? s * 0.27f : s * 0.32f;
        if (kind == Cfg.WIFI) wifi(cv, cx, cy, g, glyph); else bt(cv, cx, cy, g, glyph);
        if (!on) slash(cv, cx, cy, g, glyph, f.bgA > 0 ? alpha(f.bg, Math.max(f.bgA, 60)) : 0);
        if (f.label) {
            p.setColor(glyph);
            p.setTypeface(Ui.med);
            p.setTextSize(s * 0.15f);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText(on ? "يعمل" : "مطفأ", cx, s * 0.86f, p);
        }
    }

    static void wifi(Canvas cv, float cx, float cy, float r, int color) {
        Paint p = stroke(color, r * 0.2f);
        float base = cy + r * 0.62f;
        for (int i = 1; i <= 3; i++) {
            float rr = r * 0.48f * i;
            cv.drawArc(new RectF(cx - rr, base - rr, cx + rr, base + rr), -135, 90, false, p);
        }
        Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
        d.setColor(color);
        cv.drawCircle(cx, base, r * 0.15f, d);
    }

    static void bt(Canvas cv, float cx, float cy, float r, int color) {
        Paint p = stroke(color, r * 0.17f);
        p.setStrokeJoin(Paint.Join.ROUND);
        float w = r * 0.5f, h = r;
        Path path = new Path();
        path.moveTo(cx - w, cy - h * 0.5f);
        path.lineTo(cx + w, cy + h * 0.5f);
        path.lineTo(cx, cy + h);
        path.lineTo(cx, cy - h);
        path.lineTo(cx + w, cy - h * 0.5f);
        path.lineTo(cx - w, cy + h * 0.5f);
        cv.drawPath(path, p);
    }

    static void slash(Canvas cv, float cx, float cy, float r, int color, int gap) {
        float x1 = cx - r * 0.95f, y1 = cy - r * 0.95f, x2 = cx + r * 0.95f, y2 = cy + r * 0.95f;
        if (Color.alpha(gap) > 0) cv.drawLine(x1 + r * 0.12f, y1, x2 + r * 0.12f, y2, stroke(gap, r * 0.2f));
        cv.drawLine(x1, y1, x2, y2, stroke(color, r * 0.15f));
    }

    private static Paint stroke(int color, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(w);
        p.setColor(color);
        return p;
    }
}
