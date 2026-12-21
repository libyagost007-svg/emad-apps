package ly.emad.rasaili;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * خريطة صغيرة من OpenStreetMap حول نقطة: نقطة زرقاء لموقعي، أو دبوس أحمر لموقع وصلني.
 * المربعات تنحفظ في ذاكرة الجوال أسبوعين. بدون إنترنت: خلفية الخريطة والدبوس بس.
 */
final class MapThumb extends View {
    static final LruCache<String, Bitmap> MEM = new LruCache<>(40);
    private static final Map<String, Long> BUSY = new ConcurrentHashMap<>();
    private static final ExecutorService NET = Executors.newFixedThreadPool(3);
    private static final int ZOOM = 16;

    double lat, lng; float accuracy = -1; boolean dot, has;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float radius;

    MapThumb(Context c, float radiusDp) {
        super(c);
        radius = Ui.dp(c, radiusDp);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        setClipToOutline(true);
    }

    void set(double lat, double lng, float accuracy, boolean dot) {
        this.lat = Math.max(-85.05, Math.min(85.05, lat)); this.lng = lng; this.accuracy = accuracy; this.dot = dot; has = true;
        invalidate();
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF2EFE9);
        cv.drawRect(0, 0, w, h, p);
        p.setColor(0xFFE2DBD3);
        p.setStrokeWidth(Ui.dp(getContext(), 1));
        for (float x = Ui.dp(getContext(), 22); x < w; x += Ui.dp(getContext(), 44)) cv.drawLine(x, 0, x, h, p);
        for (float y = Ui.dp(getContext(), 18); y < h; y += Ui.dp(getContext(), 44)) cv.drawLine(0, y, w, y, p);
        if (!has) return;
        double scale = getResources().getDisplayMetrics().density / 1.5;
        float ts = (float) (256 * scale);
        double n = Math.pow(2, ZOOM);
        double wx = (lng + 180) / 360 * n;
        double lr = Math.toRadians(lat);
        double wy = (1 - Math.log(Math.tan(lr) + 1 / Math.cos(lr)) / Math.PI) / 2 * n;
        float cx = w / 2f, cy = h / 2f;
        int tx0 = (int) Math.floor(wx - cx / ts), tx1 = (int) Math.floor(wx + cx / ts);
        int ty0 = (int) Math.floor(wy - cy / ts), ty1 = (int) Math.floor(wy + cy / ts);
        for (int tx = tx0; tx <= tx1; tx++) {
            for (int ty = ty0; ty <= ty1; ty++) {
                if (ty < 0 || ty >= n) continue;
                int x = (int) (((tx % n) + n) % n);
                Bitmap b = tile(ZOOM, x, ty);
                if (b == null) continue;
                float left = (float) (cx + (tx - wx) * ts), top = (float) (cy + (ty - wy) * ts);
                cv.drawBitmap(b, null, new RectF(left, top, left + ts, top + ts), p);
            }
        }
        if (dot) {
            double mpp = 156543.03392 * Math.cos(lr) / n; // متر لكل نقطة في مربع 256
            float r = accuracy > 0 ? (float) (accuracy / mpp * scale) : 0;
            r = Math.max(Ui.dp(getContext(), 14), Math.min(r, Math.min(w, h) / 2f));
            p.setColor(0x243E7BFA);
            cv.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0x593E7BFA);
            p.setStrokeWidth(Ui.dp(getContext(), 1));
            cv.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(cx, cy, Ui.dp(getContext(), 9.5f), p);
            p.setColor(0xFF3E7BFA);
            cv.drawCircle(cx, cy, Ui.dp(getContext(), 7), p);
        } else {
            float s = Ui.dp(getContext(), 1.25f);
            Path pin = new Path();
            pin.moveTo(cx, cy);
            pin.cubicTo(cx - 3 * s, cy - 6 * s, cx - 11 * s, cy - 13 * s, cx - 11 * s, cy - 21 * s);
            pin.arcTo(new RectF(cx - 11 * s, cy - 32 * s, cx + 11 * s, cy - 10 * s), 180, 180);
            pin.cubicTo(cx + 11 * s, cy - 13 * s, cx + 3 * s, cy - 6 * s, cx, cy);
            pin.close();
            p.setColor(0x2E000000);
            cv.drawOval(new RectF(cx - 5 * s, cy - 1.5f * s, cx + 5 * s, cy + 2.5f * s), p);
            p.setColor(0xFFE5483B);
            cv.drawPath(pin, p);
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(cx, cy - 21 * s, 4.2f * s, p);
        }
        // الإسناد المطلوب لخرائط OpenStreetMap
        p.setTextSize(Ui.dp(getContext(), 8.5f));
        String at = "© OpenStreetMap";
        float tw = p.measureText(at);
        p.setColor(0xCCFFFFFF);
        cv.drawRect(0, h - Ui.dp(getContext(), 13), tw + Ui.dp(getContext(), 8), h, p);
        p.setColor(0xFF444444);
        cv.drawText(at, Ui.dp(getContext(), 4), h - Ui.dp(getContext(), 3.5f), p);
    }

    private Bitmap tile(int z, int x, int y) {
        String key = z + "_" + x + "_" + y;
        Bitmap b = MEM.get(key);
        if (b != null) return b;
        Long since = BUSY.get(key);
        if (since != null && System.currentTimeMillis() - since < 60_000) return null; // جاري التحميل أو فشل قريب
        BUSY.put(key, System.currentTimeMillis());
        Context app = getContext().getApplicationContext();
        NET.execute(() -> {
            Bitmap got = load(app, z, x, y);
            if (got != null) { MEM.put(key, got); BUSY.remove(key); postInvalidate(); }
        });
        return null;
    }

    private static Bitmap load(Context c, int z, int x, int y) {
        File dir = new File(c.getCacheDir(), "tiles");
        File f = new File(dir, z + "_" + x + "_" + y + ".png");
        try {
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < 14L * 24 * 3600 * 1000) {
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) return b;
            }
            HttpURLConnection h = (HttpURLConnection) new URL("https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png").openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setRequestProperty("User-Agent", "Rasaili/1.11 (Android SMS app; ly.emad.rasaili)");
            if (h.getResponseCode() != 200) return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
            dir.mkdirs();
            File tmp = new File(dir, f.getName() + ".tmp");
            try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (!tmp.renameTo(f)) return BitmapFactory.decodeFile(tmp.getPath());
            return BitmapFactory.decodeFile(f.getPath());
        } catch (Exception e) {
            return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
        }
    }
}
