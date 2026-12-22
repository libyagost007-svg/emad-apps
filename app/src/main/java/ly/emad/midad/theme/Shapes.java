package ly.emad.midad.theme;

import android.graphics.Path;
import android.graphics.RectF;

import java.util.LinkedHashMap;
import java.util.Map;

/** Key silhouettes (spec themes §1.7) and the iOS continuous-corner squircle. Paths are built at the origin (0,0)-(w,h) and cached. */
public final class Shapes {
    private Shapes() { }

    public static final String[] IDS = {"ROUNDED", "HEXAGON", "CAPSULE", "CHAMFERED", "WAVE", "LEAF", "ARCH", "SLANTED", "BEVELED",
            "SHIELD", "CONCAVE", "BLADE", "MOLDED", "PIXEL", "CAT_STICKER", "PUPPY_COOKIE", "RIBBON", "PLUSH"};
    public static final String[] NAMES = {"عادي", "سداسي", "كبسولة", "حواف مشطوفة", "متموّج", "شكل ورقة", "قوس", "مائل", "زوايا متقابلة",
            "درع", "جوانب مقعّرة", "شفرة مائلة", "مفاتيح مقولبة", "مفاتيح بكسل", "ملصقات القطط", "حواف البسكويت", "مفاتيح بفيونكة", "مفاتيح مخملية"};

    public static String name(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return NAMES[i];
        return NAMES[0];
    }

    private static final Map<String, Path> CACHE = new LinkedHashMap<String, Path>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Path> e) { return size() > 96; }
    };
    private static final StringBuilder SB = new StringBuilder(48);

    /** Returns a cached path for a key of size w×h at the origin. variant: bit0 = column parity, bit1 = row parity. special = wide/function key. */
    public static synchronized Path get(String shape, float w, float h, float radius, boolean squircle, int variant, boolean special) {
        SB.setLength(0);
        SB.append(shape).append('|').append((int) (w * 4)).append('|').append((int) (h * 4)).append('|').append((int) (radius * 4))
                .append('|').append(squircle ? 1 : 0).append('|').append(variant).append('|').append(special ? 1 : 0);
        String k = SB.toString();
        Path p = CACHE.get(k);
        if (p == null) {
            p = new Path();
            build(p, shape, w, h, radius, squircle, variant, special);
            CACHE.put(k, p);
        }
        return p;
    }

    static void build(Path p, String shape, float w, float h, float radius, boolean squircle, int variant, boolean special) {
        float m = Math.min(w, h);
        boolean colOdd = (variant & 1) != 0, rowOdd = (variant & 2) != 0;
        if (shape == null) shape = "ROUNDED";
        switch (shape) {
            case "HEXAGON":
                if (special) { rounded(p, 0, 0, w, h, radius, squircle); break; }
                if (w > 1.25f * h) {
                    float i = 0.2f * m;
                    poly(p, new float[]{i, 0, w - i, 0, w, h / 2, w - i, h, i, h, 0, h / 2}, 0.06f * m);
                } else {
                    poly(p, new float[]{w / 2, 0, w, 0.24f * h, w, 0.76f * h, w / 2, h, 0, 0.76f * h, 0, 0.24f * h}, 0.06f * m);
                }
                break;
            case "CAPSULE":
                p.addRoundRect(0, 0, w, h, m / 2, m / 2, Path.Direction.CW);
                break;
            case "CHAMFERED": {
                float c = 0.17f * m;
                poly(p, new float[]{c, 0, w - c, 0, w, c, w, h - c, w - c, h, c, h, 0, h - c, 0, c}, 0.03f * m);
                break;
            }
            case "WAVE": {
                if (special) { rounded(p, 0, 0, w, h, radius, squircle); break; }
                float a = 0.17f * h, f = colOdd ? -1 : 1;
                p.moveTo(0, a);
                p.cubicTo(0.33f * w, a - a * f, 0.67f * w, a + a * f, w, a);
                p.lineTo(w, h - a);
                p.cubicTo(0.67f * w, h - a + a * f, 0.33f * w, h - a - a * f, 0, h - a);
                p.close();
                break;
            }
            case "LEAF": {
                if (special) { rounded(p, 0, 0, w, h, radius, squircle); break; }
                float big = 0.5f * m, small = 0.06f * m;
                float[] rr = rowOdd ? new float[]{small, small, big, big, small, small, big, big}
                        : new float[]{big, big, small, small, big, big, small, small};
                p.addRoundRect(0, 0, w, h, rr, Path.Direction.CW);
                break;
            }
            case "ARCH": {
                float ah = Math.min(0.44f, 0.6f * w / h) * h, br = 0.12f * m;
                p.moveTo(0, ah);
                p.arcTo(0, 0, w, 2 * ah, 180, 180, false);
                p.lineTo(w, h - br);
                p.quadTo(w, h, w - br, h);
                p.lineTo(br, h);
                p.quadTo(0, h, 0, h - br);
                p.close();
                break;
            }
            case "SLANTED": {
                float s = 0.21f * m;
                if (!colOdd) poly(p, new float[]{s, 0, w, 0, w - s, h, 0, h}, 0.08f * m);
                else poly(p, new float[]{0, 0, w - s, 0, w, h, s, h}, 0.08f * m);
                break;
            }
            case "BEVELED": {
                float c = 0.17f * m;
                poly(p, new float[]{c, 0, w, 0, w, h - c, w - c, h, 0, h, 0, c}, 0.08f * m);
                break;
            }
            case "SHIELD": {
                float cx = 0.11f * m, cy = 0.13f * m, in = Math.min(0.36f * m, w * 0.3f);
                poly(p, new float[]{cx, 0, w - cx, 0, w, cy, w, 0.75f * h, w - in, h, in, h, 0, 0.75f * h, 0, cy}, 0.05f * m);
                break;
            }
            case "CONCAVE": {
                float c = 0.14f * m, r = 0.18f * m;
                p.moveTo(r, 0);
                p.lineTo(w - r, 0);
                p.quadTo(w, 0, w - c * 0.35f, r);
                p.quadTo(w - c * 1.6f, h / 2, w - c * 0.35f, h - r);
                p.quadTo(w, h, w - r, h);
                p.lineTo(r, h);
                p.quadTo(0, h, c * 0.35f, h - r);
                p.quadTo(c * 1.6f, h / 2, c * 0.35f, r);
                p.quadTo(0, 0, r, 0);
                p.close();
                break;
            }
            case "BLADE": {
                float t = 0.27f * m, c1 = 0.06f * m, c2 = 0.11f * m;
                poly(p, new float[]{t, 0, w - c1, 0, w, c2, w, h, c1, h, 0, h - c2}, 0.04f * m);
                break;
            }
            case "MOLDED": {
                float in = 0.02f * m, bulge = 0.03f * m, rx = 0.26f * m, ry = 0.28f * m;
                float l = in, tp = in, rgt = w - in, b = h - in;
                p.moveTo(l + rx, tp);
                p.quadTo((l + rgt) / 2, tp - bulge, rgt - rx, tp);
                p.cubicTo(rgt - rx * 0.35f, tp, rgt, tp + ry * 0.35f, rgt, tp + ry);
                p.quadTo(rgt + bulge, (tp + b) / 2, rgt, b - ry);
                p.cubicTo(rgt, b - ry * 0.35f, rgt - rx * 0.35f, b, rgt - rx, b);
                p.quadTo((l + rgt) / 2, b + bulge, l + rx, b);
                p.cubicTo(l + rx * 0.35f, b, l, b - ry * 0.35f, l, b - ry);
                p.quadTo(l - bulge, (tp + b) / 2, l, tp + ry);
                p.cubicTo(l, tp + ry * 0.35f, l + rx * 0.35f, tp, l + rx, tp);
                p.close();
                break;
            }
            case "PIXEL": {
                float s = m / 16f * 1.6f;
                float[] pts = {
                        3 * s, 0, w - 3 * s, 0, w - 3 * s, s, w - 2 * s, s, w - 2 * s, 2 * s, w - s, 2 * s, w - s, 3 * s, w, 3 * s,
                        w, h - 3 * s, w - s, h - 3 * s, w - s, h - 2 * s, w - 2 * s, h - 2 * s, w - 2 * s, h - s, w - 3 * s, h - s, w - 3 * s, h,
                        3 * s, h, 3 * s, h - s, 2 * s, h - s, 2 * s, h - 2 * s, s, h - 2 * s, s, h - 3 * s, 0, h - 3 * s,
                        0, 3 * s, s, 3 * s, s, 2 * s, 2 * s, 2 * s, 2 * s, s, 3 * s, s};
                poly(p, pts, 0);
                break;
            }
            case "CAT_STICKER": {
                if (special) { rounded(p, 0, 0, w, h, Math.min(radius, 0.3f * m), false); break; }
                float top = 0.2f * h, r = 0.32f * m;
                Path body = new Path();
                body.addRoundRect(0, top, w, h, r, r, Path.Direction.CW);
                Path ears = new Path();
                float ew = 0.3f * w;
                ears.moveTo(0.06f * w, top + 0.25f * h);
                ears.lineTo(0.1f * w, 0.02f * h);
                ears.quadTo(0.13f * w, -0.01f * h, 0.17f * w, 0.02f * h);
                ears.lineTo(0.06f * w + ew, top + 0.05f * h);
                ears.close();
                ears.moveTo(0.94f * w - ew, top + 0.05f * h);
                ears.lineTo(0.83f * w, 0.02f * h);
                ears.quadTo(0.87f * w, -0.01f * h, 0.9f * w, 0.02f * h);
                ears.lineTo(0.94f * w, top + 0.25f * h);
                ears.close();
                p.op(body, ears, Path.Op.UNION);
                break;
            }
            case "PUPPY_COOKIE": {
                if (special) { rounded(p, 0, 0, w, h, radius, squircle); break; }
                float bump = 0.05f * m, in = bump;
                float l = in, tp = in, rgt = w - in, b = h - in;
                int nx = Math.max(3, Math.round((rgt - l) / (0.2f * m))), ny = Math.max(3, Math.round((b - tp) / (0.2f * m)));
                p.moveTo(l, tp);
                for (int i = 0; i < nx; i++) { float x0 = l + (rgt - l) * i / nx, x1 = l + (rgt - l) * (i + 1) / nx; p.quadTo((x0 + x1) / 2, tp - 2 * bump, x1, tp); }
                for (int i = 0; i < ny; i++) { float y0 = tp + (b - tp) * i / ny, y1 = tp + (b - tp) * (i + 1) / ny; p.quadTo(rgt + 2 * bump, (y0 + y1) / 2, rgt, y1); }
                for (int i = 0; i < nx; i++) { float x0 = rgt - (rgt - l) * i / nx, x1 = rgt - (rgt - l) * (i + 1) / nx; p.quadTo((x0 + x1) / 2, b + 2 * bump, x1, b); }
                for (int i = 0; i < ny; i++) { float y0 = b - (b - tp) * i / ny, y1 = b - (b - tp) * (i + 1) / ny; p.quadTo(l - 2 * bump, (y0 + y1) / 2, l, y1); }
                p.close();
                break;
            }
            case "PLUSH":
                rounded(p, 0, 0, w, h, 0.16f * m, false);
                break;
            case "RIBBON":
            case "ROUNDED":
            default:
                rounded(p, 0, 0, w, h, radius, squircle);
        }
    }

    /** Rounded rect; with squircle = iOS continuous corners (spec keyboard §1.4). */
    public static void rounded(Path p, float l, float t, float r, float b, float radius, boolean squircle) {
        float w = r - l, h = b - t;
        if (radius <= 0.01f) { p.addRect(l, t, r, b, Path.Direction.CW); return; }
        if (!squircle) {
            float rr = Math.min(radius, Math.min(w, h) / 2);
            p.addRoundRect(l, t, r, b, rr, rr, Path.Direction.CW);
            return;
        }
        float k = 1.5286648f;
        float c = Math.min(radius, Math.min(w, h) / 2f / k);
        float e = k * c;
        p.moveTo(l + e, t);
        p.lineTo(r - e, t);
        corner(p, r, t, 1, 0, 0, 1, c);
        p.lineTo(r, b - e);
        corner(p, r, b, 0, 1, -1, 0, c);
        p.lineTo(l + e, b);
        corner(p, l, b, -1, 0, 0, -1, c);
        p.lineTo(l, t + e);
        corner(p, l, t, 0, -1, 1, 0, c);
        p.close();
    }

    /** Continuous corner at (cx,cy): d1 = incoming edge direction, d2 = outgoing direction. Point(u,v) = C - d1·u + d2·v. */
    private static void corner(Path p, float cx, float cy, float d1x, float d1y, float d2x, float d2y, float r) {
        p.cubicTo(px(cx, d1x, d2x, 1.0884932f * r, 0), py(cy, d1y, d2y, 1.0884932f * r, 0),
                px(cx, d1x, d2x, 0.8684069f * r, 0), py(cy, d1y, d2y, 0.8684069f * r, 0),
                px(cx, d1x, d2x, 0.631494f * r, 0.074911f * r), py(cy, d1y, d2y, 0.631494f * r, 0.074911f * r));
        p.cubicTo(px(cx, d1x, d2x, 0.37282392f * r, 0.169059f * r), py(cy, d1y, d2y, 0.37282392f * r, 0.169059f * r),
                px(cx, d1x, d2x, 0.169059f * r, 0.37282392f * r), py(cy, d1y, d2y, 0.169059f * r, 0.37282392f * r),
                px(cx, d1x, d2x, 0.074911f * r, 0.631494f * r), py(cy, d1y, d2y, 0.074911f * r, 0.631494f * r));
        p.cubicTo(px(cx, d1x, d2x, 0, 0.8684069f * r), py(cy, d1y, d2y, 0, 0.8684069f * r),
                px(cx, d1x, d2x, 0, 1.0884932f * r), py(cy, d1y, d2y, 0, 1.0884932f * r),
                px(cx, d1x, d2x, 0, 1.5286648f * r), py(cy, d1y, d2y, 0, 1.5286648f * r));
    }
    private static float px(float c, float d1, float d2, float u, float v) { return c - d1 * u + d2 * v; }
    private static float py(float c, float d1, float d2, float u, float v) { return c - d1 * u + d2 * v; }

    /** Closed polygon from xy pairs with corners softened by round px. */
    public static void poly(Path p, float[] pts, float round) {
        int n = pts.length / 2;
        if (round <= 0) {
            p.moveTo(pts[0], pts[1]);
            for (int i = 1; i < n; i++) p.lineTo(pts[2 * i], pts[2 * i + 1]);
            p.close();
            return;
        }
        for (int i = 0; i < n; i++) {
            int a = (i + n - 1) % n, c = (i + 1) % n;
            float x = pts[2 * i], y = pts[2 * i + 1];
            float ax = pts[2 * a] - x, ay = pts[2 * a + 1] - y, cx = pts[2 * c] - x, cy = pts[2 * c + 1] - y;
            float la = (float) Math.hypot(ax, ay), lc = (float) Math.hypot(cx, cy);
            float d1 = Math.min(round, la / 2), d2 = Math.min(round, lc / 2);
            float sx = x + ax / Math.max(la, 1e-3f) * d1, sy = y + ay / Math.max(la, 1e-3f) * d1;
            float ex = x + cx / Math.max(lc, 1e-3f) * d2, ey = y + cy / Math.max(lc, 1e-3f) * d2;
            if (i == 0) p.moveTo(sx, sy); else p.lineTo(sx, sy);
            p.quadTo(x, y, ex, ey);
        }
        p.close();
    }

    /** True for shapes that look the same on every key (no alternation). */
    public static boolean decorative(String id) {
        return "MOLDED".equals(id) || "PIXEL".equals(id) || "CAT_STICKER".equals(id) || "PUPPY_COOKIE".equals(id) || "RIBBON".equals(id) || "PLUSH".equals(id);
    }

    static final RectF TMP = new RectF();
}
