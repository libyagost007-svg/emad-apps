package ly.emad.amr;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** رسم أيقونة «أمر»: الشكل والرمز والألوان والشفافية. نفس الرسم للاختصار وللحركة فوقه. */
final class Art {
    private Art() {}

    static final String[] SHAPES = {"دائرة", "مربع ناعم", "مربع", "جوهرة", "قطرة", "شعار فقط (شفاف)"};
    static final String[] SYMBOLS = {"ميكروفون", "موجة صوت", "نجمة", "برق", "حرف أ", "أمر ›", "حلقة", "هلال", "نقطة ذهبية"};

    /** {الاسم، الخلفية، الرمز، الحلقة} */
    static final Object[][] PRESETS = {
            {"كحلي وذهبي", 0xFF101A33, 0xFFE6C98A, 0xFFC9A45C},
            {"أسود وذهبي", 0xFF0B0B0D, 0xFFE6C98A, 0xFFC9A45C},
            {"ذهبي وكحلي", 0xFFD9B66E, 0xFF101A33, 0xFF8C6A2E},
            {"زمردي وذهبي", 0xFF0B3B2A, 0xFFE6C98A, 0xFFC9A45C},
            {"عنابي وذهبي", 0xFF4A1020, 0xFFF0D493, 0xFFC9A45C},
            {"أبيض وكحلي", 0xFFF5F2EA, 0xFF101A33, 0xFFC9A45C},
            {"بنفسجي ملكي", 0xFF2A1A4A, 0xFFE9D7FF, 0xFFB89BEA},
            {"فحمي وفضي", 0xFF1E2026, 0xFFDDE3EA, 0xFF9AA4B2},
            {"أزرق ليلي", 0xFF0B2A4A, 0xFF9FD6FF, 0xFF5FA8E0},
            {"زجاجي", 0x00000000, 0xFFFFFFFF, 0x99FFFFFF},
            {"ذهبي شفاف", 0x00000000, 0xFFE6C98A, 0xFFC9A45C},
            {"أحمر ياقوتي", 0xFF5A0F18, 0xFFFFD7D7, 0xFFE07A7A},
    };

    static final class Style {
        int shape = 1, symbol = 0, bg = 0xFF101A33, fg = 0xFFE6C98A, ring = 0xFFC9A45C, bgAlpha = 255, fgAlpha = 255;
        float symSize = 0.56f;
        boolean border = true;
    }

    static Style load(Context c) {
        SharedPreferences p = Prefs.of(c);
        Style s = new Style();
        s.shape = p.getInt(Prefs.SHAPE, 1);
        s.symbol = p.getInt(Prefs.SYMBOL, 0);
        s.bg = p.getInt(Prefs.BG, s.bg);
        s.fg = p.getInt(Prefs.FG, s.fg);
        s.ring = p.getInt(Prefs.RING, s.ring);
        s.bgAlpha = p.getInt(Prefs.BG_ALPHA, 255);
        s.fgAlpha = p.getInt(Prefs.FG_ALPHA, 255);
        s.symSize = p.getInt(Prefs.SIZE, 56) / 100f;
        s.border = p.getBoolean(Prefs.BORDER, true);
        return s;
    }

    static void save(Context c, Style s) {
        Prefs.of(c).edit().putInt(Prefs.SHAPE, s.shape).putInt(Prefs.SYMBOL, s.symbol).putInt(Prefs.BG, s.bg)
                .putInt(Prefs.FG, s.fg).putInt(Prefs.RING, s.ring).putInt(Prefs.BG_ALPHA, s.bgAlpha)
                .putInt(Prefs.FG_ALPHA, s.fgAlpha).putInt(Prefs.SIZE, Math.round(s.symSize * 100))
                .putBoolean(Prefs.BORDER, s.border).apply();
    }

    static Bitmap bitmap(Style s, int px, Typeface font) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), s, new RectF(0, 0, px, px), 1f, font);
        return b;
    }

    /**
     * أيقونة «متكيفة» للشاشة الرئيسية: الرسم في المنطقة الآمنة والباقي شفاف،
     * فسامسونج ما تحطش حولها إطار أبيض، والشفافية تبقى شفافة.
     */
    static Bitmap adaptive(Style s, int px, Typeface font) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        float inset = px * 21f / 108f;
        draw(new Canvas(b), s, new RectF(inset, inset, px - inset, px - inset), 1f, font);
        return b;
    }

    static int withAlpha(int color, int alpha) {
        int a = Color.alpha(color) * alpha / 255;
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** مسار الشكل داخل المربع r. */
    static Path shapePath(int shape, RectF r) {
        Path p = new Path();
        float w = r.width(), cx = r.centerX(), cy = r.centerY();
        switch (shape) {
            case 0: p.addOval(r, Path.Direction.CW); break;
            case 1: { // مربع ناعم (squircle تقريبي)
                float k = w * 0.30f;
                p.addRoundRect(r, k, k, Path.Direction.CW);
                break;
            }
            case 2: p.addRoundRect(r, w * 0.12f, w * 0.12f, Path.Direction.CW); break;
            case 3: { // جوهرة سداسية
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(60 * i - 90);
                    float x = cx + (float) Math.cos(a) * w / 2f, y = cy + (float) Math.sin(a) * w / 2f;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.close();
                break;
            }
            case 4: { // قطرة
                float rad = w / 2f;
                p.moveTo(cx, r.top);
                p.cubicTo(cx + rad * 0.2f, r.top, r.right, cy - rad * 0.35f, r.right, cy + rad * 0.12f);
                p.arcTo(new RectF(r.left, r.top + w * 0.06f, r.right, r.bottom), 0, 180, false);
                p.cubicTo(r.left, cy - rad * 0.35f, cx - rad * 0.2f, r.top, cx, r.top);
                p.close();
                break;
            }
            default: p.addOval(r, Path.Direction.CW);
        }
        return p;
    }

    /** يرسم الأيقونة داخل r. scale يكبّر الرمز وقت الحركة. */
    static void draw(Canvas c, Style s, RectF r, float scale, Typeface font) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float w = r.width();
        RectF in = new RectF(r);
        in.inset(w * 0.04f, w * 0.04f);
        if (s.shape != 5) {
            Path sh = shapePath(s.shape, in);
            p.setStyle(Paint.Style.FILL);
            p.setColor(withAlpha(s.bg, s.bgAlpha));
            c.drawPath(sh, p);
            if (s.border) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, w * 0.022f));
                p.setColor(withAlpha(s.ring, Math.max(s.bgAlpha, s.fgAlpha)));
                c.drawPath(sh, p);
            }
        }
        float size = w * s.symSize * scale;
        drawSymbol(c, s.symbol, r.centerX(), r.centerY(), size, withAlpha(s.fg, s.fgAlpha), font);
    }

    static void drawSymbol(Canvas c, int symbol, float cx, float cy, float size, int color, Typeface font) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float h = size / 2f;
        switch (symbol) {
            case 0: { // ميكروفون
                p.setStyle(Paint.Style.FILL);
                float cw = size * 0.36f, ch = size * 0.56f;
                RectF cap = new RectF(cx - cw / 2, cy - h, cx + cw / 2, cy - h + ch);
                c.drawRoundRect(cap, cw / 2, cw / 2, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(size * 0.075f);
                p.setStrokeCap(Paint.Cap.ROUND);
                RectF arc = new RectF(cx - size * 0.33f, cy - h + ch * 0.25f, cx + size * 0.33f, cy - h + ch + size * 0.14f);
                c.drawArc(arc, 10, 160, false, p);
                float stemTop = arc.bottom, stemBot = cy + h * 0.86f;
                c.drawLine(cx, stemTop, cx, stemBot, p);
                c.drawLine(cx - size * 0.18f, stemBot, cx + size * 0.18f, stemBot, p);
                break;
            }
            case 1: { // موجة صوت
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(size * 0.11f);
                float[] hs = {0.35f, 0.7f, 1f, 0.7f, 0.35f};
                float gap = size * 0.2f;
                for (int i = 0; i < 5; i++) {
                    float x = cx + (i - 2) * gap, hh = h * hs[i];
                    c.drawLine(x, cy - hh, x, cy + hh, p);
                }
                break;
            }
            case 2: { // نجمة لامعة
                p.setStyle(Paint.Style.FILL);
                Path s = new Path();
                s.moveTo(cx, cy - h);
                s.quadTo(cx + h * 0.12f, cy - h * 0.12f, cx + h, cy);
                s.quadTo(cx + h * 0.12f, cy + h * 0.12f, cx, cy + h);
                s.quadTo(cx - h * 0.12f, cy + h * 0.12f, cx - h, cy);
                s.quadTo(cx - h * 0.12f, cy - h * 0.12f, cx, cy - h);
                c.drawPath(s, p);
                float r2 = h * 0.32f, x2 = cx + h * 0.72f, y2 = cy - h * 0.72f;
                Path t = new Path();
                t.moveTo(x2, y2 - r2);
                t.quadTo(x2 + r2 * 0.15f, y2 - r2 * 0.15f, x2 + r2, y2);
                t.quadTo(x2 + r2 * 0.15f, y2 + r2 * 0.15f, x2, y2 + r2);
                t.quadTo(x2 - r2 * 0.15f, y2 + r2 * 0.15f, x2 - r2, y2);
                t.quadTo(x2 - r2 * 0.15f, y2 - r2 * 0.15f, x2, y2 - r2);
                c.drawPath(t, p);
                break;
            }
            case 3: { // برق
                p.setStyle(Paint.Style.FILL);
                Path b = new Path();
                b.moveTo(cx + h * 0.15f, cy - h);
                b.lineTo(cx - h * 0.55f, cy + h * 0.12f);
                b.lineTo(cx - h * 0.02f, cy + h * 0.12f);
                b.lineTo(cx - h * 0.18f, cy + h);
                b.lineTo(cx + h * 0.58f, cy - h * 0.18f);
                b.lineTo(cx + h * 0.05f, cy - h * 0.18f);
                b.close();
                c.drawPath(b, p);
                break;
            }
            case 4: { // حرف أ
                p.setStyle(Paint.Style.FILL);
                p.setTypeface(font != null ? font : Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(size * 1.15f);
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText("أ", cx, cy - (fm.ascent + fm.descent) / 2f, p);
                break;
            }
            case 5: { // أمر ›
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(size * 0.12f);
                Path ch = new Path();
                ch.moveTo(cx - h * 0.55f, cy - h * 0.6f);
                ch.lineTo(cx + h * 0.05f, cy);
                ch.lineTo(cx - h * 0.55f, cy + h * 0.6f);
                c.drawPath(ch, p);
                c.drawLine(cx + h * 0.2f, cy + h * 0.6f, cx + h * 0.8f, cy + h * 0.6f, p);
                break;
            }
            case 6: { // حلقة ونقطة
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(size * 0.1f);
                c.drawCircle(cx, cy, h * 0.82f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, h * 0.3f, p);
                break;
            }
            case 7: { // هلال
                p.setStyle(Paint.Style.FILL);
                Path a = new Path(), b = new Path();
                a.addCircle(cx, cy, h * 0.9f, Path.Direction.CW);
                b.addCircle(cx + h * 0.42f, cy - h * 0.22f, h * 0.78f, Path.Direction.CW);
                a.op(b, Path.Op.DIFFERENCE);
                c.drawPath(a, p);
                break;
            }
            default: { // نقطة ذهبية
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, h * 0.55f, p);
            }
        }
    }
}
