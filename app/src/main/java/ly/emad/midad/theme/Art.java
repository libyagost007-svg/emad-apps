package ly.emad.midad.theme;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Our own line/flat sticker art drawn in code (key pictures of the collage theme, bows, plush kitten). */
public final class Art {
    private Art() { }
    private static final Paint F = new Paint(Paint.ANTI_ALIAS_FLAG), S = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path P = new Path(), Q = new Path();
    static { S.setStyle(Paint.Style.STROKE); S.setStrokeCap(Paint.Cap.ROUND); S.setStrokeJoin(Paint.Join.ROUND); }

    public static final String[] IDS = {"glitter", "hearts", "bow", "stars", "smoke", "web", "planet", "blackstar", "star", "cat", "moon", "space", "vinyl"};
    public static final String[] NAMES = {"لمعات", "قلوب", "فيونكة", "نجوم", "دخان", "شبكة", "كوكب", "نجمة سوداء", "نجمة", "قطة", "هلال", "فاصل بقلب", "أسطوانة"};

    /** Draws sticker id ("art:x" or "x") centred in r with ink colour. */
    public static void sticker(Canvas c, String id, RectF r, int ink) {
        synchronized (Scenes.LOCK) {
        if (id == null) return;
        if (id.startsWith("art:")) id = id.substring(4);
        float s = Math.min(r.width(), r.height()), cx = r.centerX(), cy = r.centerY(), u = s / 100f;
        F.setColor(ink); S.setColor(ink); S.setStrokeWidth(3.2f * u);
        switch (id) {
            case "glitter":
                Scenes.sparkle(c, cx - 12 * u, cy - 8 * u, 22 * u, ink);
                Scenes.sparkle(c, cx + 22 * u, cy + 18 * u, 12 * u, ink);
                Scenes.sparkle(c, cx + 20 * u, cy - 26 * u, 8 * u, ink);
                for (int i = 0; i < 9; i++) c.drawCircle(cx + (float) Math.cos(i * 2.4) * 34 * u, cy + (float) Math.sin(i * 1.7) * 34 * u, 1.8f * u, F);
                break;
            case "hearts":
                for (int i = 0; i < 3; i++) heart(c, cx - 28 * u + i * 28 * u, cy + (i % 2 == 0 ? -6 : 8) * u, 13 * u, i == 1);
                S.setStrokeWidth(1.6f * u);
                c.drawLine(cx - 44 * u, cy, cx + 44 * u, cy, S);
                break;
            case "bow":
                bow(c, cx, cy, 34 * u, ink, true);
                break;
            case "stars":
                star(c, cx - 18 * u, cy - 14 * u, 16 * u, true);
                star(c, cx + 20 * u, cy + 4 * u, 11 * u, false);
                star(c, cx - 6 * u, cy + 24 * u, 8 * u, true);
                star(c, cx + 26 * u, cy - 28 * u, 6 * u, true);
                break;
            case "smoke":
                F.setColor(Col.alpha(ink, 0.35f));
                c.drawCircle(cx - 14 * u, cy + 6 * u, 20 * u, F);
                c.drawCircle(cx + 12 * u, cy - 6 * u, 24 * u, F);
                F.setColor(Col.alpha(ink, 0.22f));
                c.drawCircle(cx + 4 * u, cy + 18 * u, 18 * u, F);
                c.drawCircle(cx - 22 * u, cy - 20 * u, 12 * u, F);
                break;
            case "web": {
                S.setStrokeWidth(1.8f * u);
                float R = 44 * u;
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(cx, cy, cx + (float) Math.cos(a) * R, cy + (float) Math.sin(a) * R, S);
                }
                for (int ring = 1; ring <= 4; ring++) {
                    float rr = R * ring / 4.4f;
                    P.reset();
                    for (int i = 0; i <= 8; i++) {
                        double a = i * Math.PI / 4;
                        float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
                        if (i == 0) P.moveTo(x, y);
                        else {
                            double am = (i - 0.5) * Math.PI / 4;
                            P.quadTo(cx + (float) Math.cos(am) * rr * 0.8f, cy + (float) Math.sin(am) * rr * 0.8f, x, y);
                        }
                    }
                    c.drawPath(P, S);
                }
                break;
            }
            case "planet":
                S.setStrokeWidth(2.6f * u);
                c.drawCircle(cx, cy, 20 * u, S);
                c.save();
                c.rotate(-20, cx, cy);
                c.drawOval(cx - 42 * u, cy - 9 * u, cx + 42 * u, cy + 9 * u, S);
                c.restore();
                F.setColor(Col.alpha(ink, 0.25f));
                c.drawCircle(cx, cy, 18 * u, F);
                break;
            case "blackstar":
                F.setColor(0xFF111111);
                star(c, cx, cy, 34 * u, true);
                S.setStrokeWidth(2f * u);
                starPath(cx, cy, 34 * u);
                c.drawPath(P, S);
                break;
            case "star":
                S.setStrokeWidth(3f * u);
                starPath(cx, cy, 36 * u);
                c.drawPath(P, S);
                break;
            case "cat":
                pixelCat(c, cx, cy, 6 * u, ink);
                break;
            case "moon":
                P.reset();
                P.addCircle(cx - 4 * u, cy, 30 * u, Path.Direction.CW);
                Q.reset();
                Q.addCircle(cx + 10 * u, cy - 8 * u, 26 * u, Path.Direction.CW);
                P.op(Q, Path.Op.DIFFERENCE);
                c.drawPath(P, F);
                star(c, cx + 26 * u, cy + 10 * u, 7 * u, true);
                star(c, cx + 34 * u, cy - 22 * u, 5 * u, true);
                break;
            case "space": {
                float w = r.width() * 0.8f;
                S.setStrokeWidth(Math.max(1.5f, r.height() * 0.035f));
                float hs = r.height() * 0.16f;
                c.drawLine(cx - w / 2, cy, cx - hs * 1.6f, cy, S);
                c.drawLine(cx + hs * 1.6f, cy, cx + w / 2, cy, S);
                heart(c, cx, cy, hs, false);
                break;
            }
            case "vinyl":
                F.setColor(0xFF151515);
                c.drawCircle(cx, cy, 40 * u, F);
                S.setStrokeWidth(1f * u);
                S.setColor(Col.alpha(ink, 0.35f));
                for (int i = 1; i <= 5; i++) c.drawCircle(cx, cy, (14 + i * 4.6f) * u, S);
                F.setColor(ink);
                c.drawCircle(cx, cy, 11 * u, F);
                F.setColor(0xFF151515);
                c.drawCircle(cx, cy, 2.4f * u, F);
                break;
            default:
                star(c, cx, cy, 30 * u, true);
        }
    }
    }

    private static void starPath(float cx, float cy, float r) {
        P.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) P.moveTo(x, y); else P.lineTo(x, y);
        }
        P.close();
    }

    private static void star(Canvas c, float cx, float cy, float r, boolean fill) {
        starPath(cx, cy, r);
        c.drawPath(P, fill ? F : S);
    }

    static void heart(Canvas c, float cx, float cy, float r, boolean fill) {
        synchronized (Scenes.LOCK) {
        P.reset();
        P.moveTo(cx, cy + r);
        P.cubicTo(cx - r * 1.6f, cy - r * 0.1f, cx - r * 0.8f, cy - r * 1.3f, cx, cy - r * 0.45f);
        P.cubicTo(cx + r * 0.8f, cy - r * 1.3f, cx + r * 1.6f, cy - r * 0.1f, cx, cy + r);
        P.close();
        c.drawPath(P, fill ? F : S);
    }
    }

    /** A bow (ribbon) centred at cx,cy with half width hw. dotted = small dots on the loops. */
    public static void bow(Canvas c, float cx, float cy, float hw, int col, boolean dotted) {
        synchronized (Scenes.LOCK) {
        F.setColor(col);
        P.reset();
        P.moveTo(cx, cy);
        P.cubicTo(cx - hw * 0.5f, cy - hw * 0.75f, cx - hw * 1.05f, cy - hw * 0.45f, cx - hw, cy);
        P.cubicTo(cx - hw * 1.05f, cy + hw * 0.45f, cx - hw * 0.5f, cy + hw * 0.75f, cx, cy);
        P.cubicTo(cx + hw * 0.5f, cy - hw * 0.75f, cx + hw * 1.05f, cy - hw * 0.45f, cx + hw, cy);
        P.cubicTo(cx + hw * 1.05f, cy + hw * 0.45f, cx + hw * 0.5f, cy + hw * 0.75f, cx, cy);
        P.close();
        c.drawPath(P, F);
        P.reset();
        P.moveTo(cx - hw * 0.12f, cy + hw * 0.1f);
        P.lineTo(cx - hw * 0.45f, cy + hw * 0.85f);
        P.lineTo(cx - hw * 0.25f, cy + hw * 0.8f);
        P.lineTo(cx, cy + hw * 0.2f);
        P.lineTo(cx + hw * 0.25f, cy + hw * 0.8f);
        P.lineTo(cx + hw * 0.45f, cy + hw * 0.85f);
        P.lineTo(cx + hw * 0.12f, cy + hw * 0.1f);
        P.close();
        c.drawPath(P, F);
        F.setColor(Col.darken(col, 0.18f));
        c.drawCircle(cx, cy, hw * 0.16f, F);
        if (dotted) {
            F.setColor(Col.contrastText(col) == 0xFFFFFFFF ? 0x80FFFFFF : 0x60000000);
            float d = hw * 0.07f;
            c.drawCircle(cx - hw * 0.55f, cy - hw * 0.12f, d, F);
            c.drawCircle(cx - hw * 0.72f, cy + hw * 0.15f, d, F);
            c.drawCircle(cx + hw * 0.55f, cy - hw * 0.12f, d, F);
            c.drawCircle(cx + hw * 0.72f, cy + hw * 0.15f, d, F);
        }
    }
    }

    private static final String[] CAT = {
            "..X.....X..",
            "..XX...XX..",
            "..XXXXXXX..",
            ".XXXXXXXXX.",
            ".XX.XXX.XX.",
            ".XXXXXXXXX.",
            ".XXXX.XXXX.",
            "..XXXXXXX..",
            "...XXXXX..."};

    private static void pixelCat(Canvas c, float cx, float cy, float px, int ink) {
        float w = CAT[0].length() * px, h = CAT.length * px, l = cx - w / 2, t = cy - h / 2;
        F.setColor(ink);
        for (int y = 0; y < CAT.length; y++)
            for (int x = 0; x < CAT[y].length(); x++)
                if (CAT[y].charAt(x) == 'X') c.drawRect(l + x * px, t + y * px, l + (x + 1) * px + 0.5f, t + (y + 1) * px + 0.5f, F);
        bow(c, l + w * 0.78f, t + px * 1.2f, px * 1.8f, 0xFFFF8FB8, false);
    }

    /** Our own plush kitten mascot (space bar of the pink plush theme). */
    public static void kitten(Canvas c, RectF r) {
        synchronized (Scenes.LOCK) {
        float h = r.height() * 0.82f, cx = r.centerX(), cy = r.centerY() + r.height() * 0.04f, u = h / 100f;
        F.setColor(0xFFFFFBF7);
        P.reset();
        P.moveTo(cx - 30 * u, cy - 18 * u);
        P.lineTo(cx - 26 * u, cy - 46 * u);
        P.lineTo(cx - 10 * u, cy - 32 * u);
        P.lineTo(cx + 10 * u, cy - 32 * u);
        P.lineTo(cx + 26 * u, cy - 46 * u);
        P.lineTo(cx + 30 * u, cy - 18 * u);
        P.close();
        c.drawPath(P, F);
        c.drawOval(cx - 36 * u, cy - 36 * u, cx + 36 * u, cy + 30 * u, F);
        F.setColor(0xFFFFC6D6);
        P.reset();
        P.moveTo(cx - 25 * u, cy - 38 * u); P.lineTo(cx - 23 * u, cy - 30 * u); P.lineTo(cx - 16 * u, cy - 32 * u); P.close();
        P.moveTo(cx + 25 * u, cy - 38 * u); P.lineTo(cx + 23 * u, cy - 30 * u); P.lineTo(cx + 16 * u, cy - 32 * u); P.close();
        c.drawPath(P, F);
        F.setColor(0xFF4A3540);
        c.drawCircle(cx - 13 * u, cy - 4 * u, 4 * u, F);
        c.drawCircle(cx + 13 * u, cy - 4 * u, 4 * u, F);
        F.setColor(0xFFFF9EB8);
        c.drawCircle(cx, cy + 5 * u, 2.6f * u, F);
        F.setColor(0x55FF8FB0);
        c.drawCircle(cx - 22 * u, cy + 8 * u, 6 * u, F);
        c.drawCircle(cx + 22 * u, cy + 8 * u, 6 * u, F);
        S.setColor(0xFF4A3540);
        S.setStrokeWidth(1.6f * u);
        c.drawArc(cx - 6 * u, cy + 4 * u, cx, cy + 12 * u, 0, 180, false, S);
        c.drawArc(cx, cy + 4 * u, cx + 6 * u, cy + 12 * u, 0, 180, false, S);
        bow(c, cx + 22 * u, cy - 30 * u, 11 * u, 0xFFFF8FB8, false);
    }
    }
}
