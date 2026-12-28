package ly.emad.midad.clip;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;

/** 3.1.4: the clipboard's icons in the same shapes as his Keyboard Pro screenshot (three dots, the pin empty and filled, the
 *  clock on the newest copy, and the bin, gear, lock, plus and keyboard of the bottom bar). They are Material Design icons
 *  (Apache License 2.0), drawn from their 24×24 outlines. */
public final class ClipIcons {
    private ClipIcons() { }

    public static final String DOTS = "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z";
    public static final String PIN = "M16 9V4h1c.55 0 1-.45 1-1s-.45-1-1-1H7c-.55 0-1 .45-1 1s.45 1 1 1h1v5c0 1.66-1.34 3-3 3v2h5.97v7l1 1 1-1v-7H19v-2c-1.66 0-3-1.34-3-3z";
    public static final String PIN_EMPTY = "M14 4v5c0 1.12.37 2.16 1 3H9c.65-.86 1-1.9 1-3V4h4m3-2H7c-.55 0-1 .45-1 1s.45 1 1 1h1v5c0 1.66-1.34 3-3 3v2h5.97v7l1 1 1-1v-7H19v-2c-1.66 0-3-1.34-3-3V4h1c.55 0 1-.45 1-1s-.45-1-1-1z";
    public static final String CLOCK = "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z";
    public static final String TRASH = "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z";
    public static final String GEAR = "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z";
    public static final String LOCK = "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z";
    public static final String SEARCH = "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z";
    public static final String ADD = "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z";
    public static final String KEYBOARD = "M20 5H4c-1.1 0-1.99.9-1.99 2L2 17c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm-9 3h2v2h-2V8zm0 3h2v2h-2v-2zM8 8h2v2H8V8zm0 3h2v2H8v-2zm-1 2H5v-2h2v2zm0-3H5V8h2v2zm9 7H8v-2h8v2zm0-4h-2v-2h2v2zm0-3h-2V8h2v2zm3 3h-2v-2h2v2zm0-3h-2V8h2v2z";

    /** One drawing step in absolute 24×24 units: {'M', x, y}, {'L', x, y}, {'C', x1, y1, x2, y2, x, y} or {'Z'}. */
    public static List<float[]> parse(String d) {
        List<float[]> out = new ArrayList<>();
        int i = 0, n = d.length();
        char cmd = 0;
        float x = 0, y = 0, sx = 0, sy = 0, lcx = 0, lcy = 0;   // pen, start of subpath, last control point
        char prev = 0;
        List<Float> nums = new ArrayList<>();
        while (i < n) {
            char ch = d.charAt(i);
            if (Character.isLetter(ch)) { cmd = ch; i++; nums.clear(); if (cmd == 'z' || cmd == 'Z') {
                    out.add(new float[]{'Z'}); x = sx; y = sy; prev = 'Z'; } continue; }
            if (ch == ' ' || ch == ',') { i++; continue; }
            // a number: sign, digits, one dot (a second dot starts the next number, as in «.5.5»)
            int st = i;
            if (ch == '-' || ch == '+') i++;
            boolean dot = false;
            while (i < n) {
                char c2 = d.charAt(i);
                if (Character.isDigit(c2)) i++;
                else if (c2 == '.' && !dot) { dot = true; i++; }
                else if ((c2 == 'e' || c2 == 'E') && i + 1 < n) { i++; if (d.charAt(i) == '-' || d.charAt(i) == '+') i++; }
                else break;
            }
            if (i == st) { i++; continue; }
            nums.add(Float.parseFloat(d.substring(st, i)));
            boolean rel = Character.isLowerCase(cmd);
            char up = Character.toUpperCase(cmd);
            int need = up == 'H' || up == 'V' ? 1 : up == 'C' ? 6 : up == 'S' ? 4 : 2;
            if (nums.size() < need) continue;
            float[] a = new float[need];
            for (int k = 0; k < need; k++) a[k] = nums.get(k);
            nums.clear();
            switch (up) {
                case 'M':
                    x = rel ? x + a[0] : a[0]; y = rel ? y + a[1] : a[1];
                    sx = x; sy = y;
                    out.add(new float[]{'M', x, y});
                    cmd = rel ? 'l' : 'L';   // more pairs after a move are lines
                    prev = 'M';
                    break;
                case 'L':
                    x = rel ? x + a[0] : a[0]; y = rel ? y + a[1] : a[1];
                    out.add(new float[]{'L', x, y}); prev = 'L';
                    break;
                case 'H':
                    x = rel ? x + a[0] : a[0];
                    out.add(new float[]{'L', x, y}); prev = 'L';
                    break;
                case 'V':
                    y = rel ? y + a[0] : a[0];
                    out.add(new float[]{'L', x, y}); prev = 'L';
                    break;
                case 'C': {
                    float ox = rel ? x : 0, oy = rel ? y : 0;
                    float x1 = ox + a[0], y1 = oy + a[1], x2 = ox + a[2], y2 = oy + a[3], ex = ox + a[4], ey = oy + a[5];
                    out.add(new float[]{'C', x1, y1, x2, y2, ex, ey});
                    lcx = x2; lcy = y2; x = ex; y = ey; prev = 'C';
                    break;
                }
                case 'S': {
                    float ox = rel ? x : 0, oy = rel ? y : 0;
                    float x1 = prev == 'C' ? 2 * x - lcx : x, y1 = prev == 'C' ? 2 * y - lcy : y;
                    float x2 = ox + a[0], y2 = oy + a[1], ex = ox + a[2], ey = oy + a[3];
                    out.add(new float[]{'C', x1, y1, x2, y2, ex, ey});
                    lcx = x2; lcy = y2; x = ex; y = ey; prev = 'C';
                    break;
                }
                default:
                    break;
            }
        }
        return out;
    }

    static Path path(String d) {
        Path p = new Path();
        for (float[] s : parse(d)) {
            switch ((char) s[0]) {
                case 'M': p.moveTo(s[1], s[2]); break;
                case 'L': p.lineTo(s[1], s[2]); break;
                case 'C': p.cubicTo(s[1], s[2], s[3], s[4], s[5], s[6]); break;
                default: p.close(); break;
            }
        }
        return p;
    }

    /** The icon as a drawable of size px (square), in colour, turned by rot degrees. */
    public static Drawable of(String d, int px, int color, float rot) { return new Icon(path(d), px, color, rot); }

    private static final class Icon extends Drawable {
        private final Path src, shown = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        private final float rot;
        private final Matrix m = new Matrix();

        Icon(Path p, int size, int color, float rot) {
            this.src = p;
            this.size = size;
            this.rot = rot;
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 24f;
            m.reset();
            m.setRotate(rot, 12, 12);
            m.postScale(s, s);
            m.postTranslate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
            src.transform(m, shown);
            c.drawPath(shown, paint);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int a) { paint.setAlpha(a); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
