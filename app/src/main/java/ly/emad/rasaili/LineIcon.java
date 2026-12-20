package ly.emad.rasaili;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.util.List;

/** أيقونة الخط: الشكل واللون وما بداخلها، لكل خط على حدة. */
final class LineIcon extends Drawable {

    static final String[] SHAPES = {"شريحة", "دائرة", "مربع مدوّر", "مربع", "سداسي", "درع", "فقاعة", "نجمة"};
    static final int[] COLORS = {0xFFE35A16, 0xFFE0A12B, 0xFFD93A3A, 0xFFD6457E, 0xFF7A5CD6, 0xFF3949AB,
            0xFF3E7BFA, 0xFF1AAB93, 0xFF2E9E4F, 0xFF8D6E63, 0xFF6D6D72, 0xFF222222};
    static final String[] COLOR_NAMES = {"برتقالي", "ذهبي", "أحمر", "وردي", "بنفسجي", "نيلي",
            "أزرق", "أخضر فيروزي", "أخضر", "بني", "رمادي", "أسود"};
    /** داخل الأيقونة: رقم الخط، أول حرف من اسمه، طائرة، نص يكتبه المستخدم. */
    static final int NUMBER = 0, LETTER = 1, PLANE = 2, CUSTOM = 3;

    static final class Style {
        int shape, color, content; String text;
        String label(int number, String name) {
            switch (content) {
                case LETTER: return firstLetter(name);
                case PLANE: return "";
                case CUSTOM: return text == null || text.isEmpty() ? String.valueOf(number) : text;
                default: return String.valueOf(number);
            }
        }
        String describe(int number, String name) {
            String in = content == PLANE ? "طائرة" : content == LETTER ? "حرف «" + firstLetter(name) + "»" : content == CUSTOM ? "«" + label(number, name) + "»" : "الرقم " + number;
            return SHAPES[shape] + "، " + colorName(color) + "، " + in;
        }
    }

    static String colorName(int c) {
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == c) return COLOR_NAMES[i];
        return "لون مخصص";
    }

    static String firstLetter(String name) {
        if (name == null) return "؟";
        String s = name.trim();
        if (s.startsWith("ال") && s.length() > 2) s = s.substring(2); // «المدار» → م
        if (s.isEmpty()) return "؟";
        int cp = s.codePointAt(0);
        return new String(Character.toChars(cp)).toUpperCase(java.util.Locale.ROOT);
    }

    private static String k(String what, int sub) { return "li_" + what + "_" + sub; }

    /** الإعدادات المحفوظة، وإلا الافتراضي: شريحة برتقالية لخط التجوال، فيروزي للأول، بنفسجي للثاني. */
    static Style style(Context c, int sub) {
        android.content.SharedPreferences p = Prefs.get(c);
        Style s = new Style();
        int slot = slotOf(c, sub);
        boolean roam = Sims.isRoamLine(c, sub);
        int def = roam ? COLORS[0] : slot == 1 ? COLORS[4] : COLORS[7];
        s.shape = p.getInt(k("shape", sub), roam ? 0 : 1);
        s.color = p.getInt(k("color", sub), def);
        s.content = p.getInt(k("content", sub), NUMBER);
        s.text = p.getString(k("text", sub), "");
        if (s.shape < 0 || s.shape >= SHAPES.length) s.shape = 0;
        return s;
    }

    static void save(Context c, int sub, Style s) {
        Prefs.get(c).edit().putInt(k("shape", sub), s.shape).putInt(k("color", sub), s.color)
                .putInt(k("content", sub), s.content).putString(k("text", sub), s.text == null ? "" : s.text).apply();
    }

    static int slotOf(Context c, int sub) {
        List<Sims.Line> l = Sims.lines(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == sub) return l.get(i).slot >= 0 ? l.get(i).slot : i;
        return 0;
    }

    /** أيقونة الخط جاهزة للعرض. */
    static LineIcon of(Context c, int sub) {
        Style s = style(c, sub);
        return new LineIcon(s.shape, s.color, s.content == PLANE, s.label(slotOf(c, sub) + 1, Sims.name(c, sub)));
    }

    static String describe(Context c, int sub) { return style(c, sub).describe(slotOf(c, sub) + 1, Sims.name(c, sub)); }

    // ---------------- الرسم ----------------

    private final int shape, color; private final boolean plane; private final String text;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), planePath = new Path();

    LineIcon(int shape, int color, boolean plane, String text) {
        this.shape = shape; this.color = color; this.plane = plane; this.text = text == null ? "" : text;
        fill.setColor(color);
        ink.setColor(0xFFFFFFFF);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        build(path, shape);
        buildPlane(planePath);
    }

    /** الأشكال مرسومة على مربع 30×32 ثم تُكبّر لحجم الأيقونة. */
    static void build(Path p, int shape) {
        p.reset();
        switch (shape) {
            case 0: // شريحة بزاوية مقصوصة
                p.moveTo(6, 1); p.lineTo(21, 1); p.lineTo(27, 7); p.lineTo(27, 29);
                p.quadTo(27, 32, 24, 32); p.lineTo(6, 32); p.quadTo(3, 32, 3, 29); p.lineTo(3, 4); p.quadTo(3, 1, 6, 1); p.close();
                break;
            case 1: p.addCircle(15, 16.5f, 14.5f, Path.Direction.CW); break;
            case 2: p.addRoundRect(new RectF(1, 2, 29, 30), 8, 8, Path.Direction.CW); break;
            case 3: p.addRoundRect(new RectF(2, 3, 28, 29), 3, 3, Path.Direction.CW); break;
            case 4: // سداسي
                p.moveTo(15, 1.5f); p.lineTo(27.5f, 8.7f); p.lineTo(27.5f, 23.3f); p.lineTo(15, 30.5f); p.lineTo(2.5f, 23.3f); p.lineTo(2.5f, 8.7f); p.close();
                break;
            case 5: // درع
                p.moveTo(15, 1.5f); p.lineTo(27, 6); p.lineTo(27, 15); p.cubicTo(27, 23, 21.7f, 28.3f, 15, 30.5f);
                p.cubicTo(8.3f, 28.3f, 3, 23, 3, 15); p.lineTo(3, 6); p.close();
                break;
            case 6: // فقاعة
                p.addOval(new RectF(1, 2, 29, 25.4f), Path.Direction.CW);
                p.moveTo(6.5f, 20.5f); p.lineTo(3.5f, 29); p.lineTo(12, 24.6f); p.close();
                break;
            default: { // نجمة
                double r1 = 15, r2 = 6.6, cx = 15, cy = 17.2;
                for (int i = 0; i < 10; i++) {
                    double r = i % 2 == 0 ? r1 : r2, a = Math.toRadians(-90 + i * 36);
                    float x = (float) (cx + r * Math.cos(a)), y = (float) (cy + r * Math.sin(a));
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.close();
            }
        }
    }

    /** طائرة (رمز خط التجوال). */
    static void buildPlane(Path p) {
        p.reset();
        float[][] pts = {{21, 16}, {21, 14}, {13, 9}, {13, 3.5f}, {10, 3.5f}, {10, 9}, {2, 14}, {2, 16}, {10, 13.5f}, {10, 19},
                {8, 20.5f}, {8, 22}, {11.5f, 21}, {15, 22}, {15, 20.5f}, {13, 19}, {13, 13.5f}};
        for (int i = 0; i < pts.length; i++) {
            if (i == 0) p.moveTo(pts[i][0], pts[i][1]);
            else if (i == 4) p.quadTo(11.5f, 0.6f, pts[i][0], pts[i][1]);
            else p.lineTo(pts[i][0], pts[i][1]);
        }
        p.close();
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float s = Math.min(b.width() / 30f, b.height() / 32f);
        c.save();
        c.translate(b.left + (b.width() - 30 * s) / 2f, b.top + (b.height() - 32 * s) / 2f);
        c.scale(s, s);
        c.drawPath(path, fill);
        if (plane) {
            c.save();
            c.translate(7.6f, shape == 6 ? 6.5f : 8.6f);
            c.scale(0.64f, 0.64f);
            c.drawPath(planePath, ink);
            c.restore();
        } else if (!text.isEmpty()) {
            float size = text.length() > 1 ? 11.5f : 15f;
            if (shape == 7) size -= 3;
            ink.setTextSize(size);
            float cy = shape == 6 ? 13.7f : shape == 7 ? 18.2f : 16.5f;
            Paint.FontMetrics fm = ink.getFontMetrics();
            c.drawText(text, 15, cy - (fm.ascent + fm.descent) / 2f, ink);
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { fill.setAlpha(a); ink.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 60; }
    @Override public int getIntrinsicHeight() { return 64; }

    LineIcon copy() { return new LineIcon(shape, color, plane, text); }

    Bitmap bitmap(int w, int h) {
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        setBounds(0, 0, w, h);
        draw(cv);
        return bm;
    }
}
