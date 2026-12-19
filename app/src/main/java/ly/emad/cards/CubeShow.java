package ly.emad.cards;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * شاشة الدخول: شلال شعارات كل المصارف وشركات الاتصال، وشعار رئيسي يتبدل في النص،
 * ومنه تطلع فقاعات: شراء كروت، ورد المصرف، والرصيد المصرفي الحالي.
 */
public final class CubeShow extends View {
    private static final String[] IDS = {"wahda", "op_libyana", "jumhouria", "op_madar", "ncb", "op_ltt", "nab",
            "bcd", "sahara", "nuran", "aman", "seraj", "yaqeen", "waha", "lib"};
    private final List<Bitmap> logos = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private final int[] face = {0, 1, 2, 3};
    private int next = 4, lastStep = -1;
    private final Camera cam = new Camera();
    private final Matrix mx = new Matrix();
    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG),
            box = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private long start = System.nanoTime();
    private boolean running;
    private final float d;
    private final Typeface bold, reg;

    // الفقاعات: نص، قيمة الخصم من الرصيد (0 للرد)، ونوعها
    private final String[] bub;
    private final float[] amt = {10, 0, 20, 0, 5, 0};
    private float balance = 2450.75f;

    public CubeShow(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        bold = getResources().getFont(R.font.tajawal_bold);
        reg = getResources().getFont(R.font.tajawal_regular);
        for (String id : IDS) {
            Bitmap b = Logo.load(c, id);
            if (b != null) { logos.add(b); names.add(label(id)); }
        }
        stroke.setStyle(Paint.Style.STROKE);
        txt.setTextAlign(Paint.Align.CENTER);
        bub = Lang.en ? new String[]{"🎫 Libyana card · 10 LYD", "✅ Bank reply: card purchased", "🎫 Madar card · 20 LYD",
                "✅ Bank reply: your card number is ready", "🎫 LTT card · 5 LYD", "💰 Bank reply: your current balance"}
                : new String[]{"🎫 شراء كرت ليبيانا ١٠ د.ل", "✅ رد المصرف: تم شراء الكرت", "🎫 شراء كرت المدار ٢٠ د.ل",
                "✅ رد المصرف: رقم الكرت جاهز", "🎫 شراء كرت ليبيا للاتصالات ٥ د.ل", "💰 رد المصرف: رصيدك الحالي"};
    }

    private String label(String id) {
        if (id.startsWith("op_")) {
            switch (id) {
                case "op_madar": return Lang.en ? "Almadar" : "المدار الجديد";
                case "op_libyana": return Lang.en ? "Libyana" : "ليبيانا";
                default: return Lang.en ? "Libya Telecom" : "ليبيا للاتصالات";
            }
        }
        for (Banks.Bank b : Banks.all()) if (b.id.equals(id)) return b.name;
        return "";
    }

    public void setRunning(boolean r) {
        running = r;
        if (r) postInvalidateOnAnimation();
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    @Override
    protected void onDraw(Canvas c) {
        if (logos.size() < 4) return;
        float w = getWidth(), h = getHeight(), t = (System.nanoTime() - start) / 1e9f;
        float cx = w / 2f, cy = h * 0.31f, size = Math.min(w * 0.27f, h * 0.14f);
        // شلال الشعارات: أربعة أعمدة تطلع لفوق ببطء، خلف الشعار الرئيسي
        float top = h * 0.15f, bottom = h * 0.47f, tile = w * 0.13f, gap = tile * 0.28f, pitch = tile + gap;
        int nl = logos.size();
        for (int col = 0; col < 4; col++) {
            float x = w * (0.2f + col * 0.2f);
            float speed = (16 + col * 4) * d;
            float off = (t * speed) % pitch;
            int first = (int) ((t * speed) / pitch);
            for (int r = -1; r < (bottom - top) / pitch + 2; r++) {
                float y = top + r * pitch - off + tile / 2;
                if (y < top - tile || y > bottom + tile) continue;
                float edge = Math.min(y - top, bottom - y) / (tile * 1.2f);
                float al = Math.max(0, Math.min(1, edge)) * 0.38f;
                if (al <= 0.01f) continue;
                Bitmap lg = logos.get(Math.abs(first + r + col * 4) % nl);
                drawTile(c, lg, x, y, tile, (int) (al * 255), 1.2f * d);
            }
        }
        // الشعار الرئيسي يتبدل كل 1.8 ثانية ويكبر بنعومة
        int step = (int) (t / 1.8f);
        int cur = step % nl;
        float pop = ease(Math.min(1, (t % 1.8f) / 0.45f));
        float hs = size * (0.6f + 0.4f * pop);
        glow.setShader(new android.graphics.RadialGradient(cx, cy, size * 1.1f, 0x66E9C97A, 0x00E9C97A, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, size * 1.1f, glow);
        drawTile(c, logos.get(cur), cx, cy, hs, (int) (255 * pop), 3f * d);
        txt.setTypeface(bold);
        txt.setTextSize(14 * d);
        txt.setColor(0xFFEBD8A6);
        float ly = cy + size * 0.5f + 26 * d, lw = txt.measureText(names.get(cur)) / 2 + 12 * d;
        rf.set(cx - lw, ly - 18 * d, cx + lw, ly + 8 * d);
        box.setColor(0xCC03070C);
        c.drawRoundRect(rf, 12 * d, 12 * d, box);
        stroke.setColor(0x66E9C97A);
        stroke.setStrokeWidth(1 * d);
        c.drawRoundRect(rf, 12 * d, 12 * d, stroke);
        c.drawText(names.get(cur), cx, ly, txt);

        // خانة الرصيد
        float by = h * 0.58f, bw = w * 0.74f, bh = 64 * d;
        rf.set(cx - bw / 2, by - bh / 2, cx + bw / 2, by + bh / 2);
        box.setColor(0xAA03070C);
        c.drawRoundRect(rf, 16 * d, 16 * d, box);
        stroke.setColor(0x55FFFFFF);
        stroke.setStrokeWidth(1 * d);
        c.drawRoundRect(rf, 16 * d, 16 * d, stroke);
        txt.setTypeface(reg);
        txt.setTextSize(11.5f * d);
        txt.setColor(0xFFAEB8C4);
        c.drawText(Lang.en ? "Current bank balance" : "رصيدك المصرفي الحالي", cx, by - 8 * d, txt);

        // الفقاعات: واحدة كل 1.6 ثانية، تطلع من المكعب وتنزل لخانة الرصيد
        float period = 1.6f, life = 1.5f;
        int n = (int) (t / period);
        for (int j = Math.max(0, n - 1); j <= n; j++) {
            float u = (t - j * period) / life;
            if (u < 0 || u > 1) continue;
            int b = j % bub.length;
            if (u > 0.85f && amt[b] > 0 && lastBubble != j) { lastBubble = j; balance -= amt[b]; if (balance < 2300) balance = 2450.75f; }
            float e = ease(u / 0.85f);
            float x = cx + (float) Math.sin(j * 2.1) * w * 0.12f * (float) Math.sin(e * Math.PI);
            float y = cy + (by - bh / 2 - cy) * e;
            float al = u > 0.85f ? (1 - u) / 0.15f : Math.min(1, u * 5);
            boolean reply = amt[b] == 0;
            txt.setTypeface(bold);
            txt.setTextSize(11.5f * d);
            float tw = txt.measureText(bub[b]) + 22 * d;
            rf.set(x - tw / 2, y - 14 * d, x + tw / 2, y + 14 * d);
            box.setColor(((int) (al * 0x30) << 24) | (reply ? 0x5FE3A1 : 0xE9C97A));
            c.drawRoundRect(rf, 14 * d, 14 * d, box);
            stroke.setColor(((int) (al * 255) << 24) | (reply ? 0x5FE3A1 : 0xE9C97A));
            stroke.setStrokeWidth(1.2f * d);
            c.drawRoundRect(rf, 14 * d, 14 * d, stroke);
            txt.setColor(((int) (al * 255) << 24) | 0xFFFFFF);
            c.drawText(bub[b], x, y + 4 * d, txt);
        }
        txt.setTypeface(bold);
        txt.setTextSize(22 * d);
        txt.setColor(0xFFF3DC9C);
        c.drawText(String.format(java.util.Locale.US, "%,.3f %s", balance, Lang.en ? "LYD" : "د.ل"), cx, by + 20 * d, txt);
        if (running) postInvalidateOnAnimation();
    }

    private int lastBubble = -1;

    /** مربع أبيض بإطار ذهبي وفيه الشعار. */
    private void drawTile(Canvas c, Bitmap lg, float x, float y, float s, int alpha, float sw) {
        rf.set(x - s / 2, y - s / 2, x + s / 2, y + s / 2);
        card.setColor((alpha << 24) | 0xFFFFFF);
        c.drawRoundRect(rf, s * 0.2f, s * 0.2f, card);
        stroke.setColor((alpha << 24) | 0xE9C97A);
        stroke.setStrokeWidth(sw);
        c.drawRoundRect(rf, s * 0.2f, s * 0.2f, stroke);
        float m = s * 0.14f, in = s - 2 * m, sc = Math.min(in / lg.getWidth(), in / lg.getHeight());
        float lw = lg.getWidth() * sc, lh = lg.getHeight() * sc;
        rf.set(x - lw / 2, y - lh / 2, x + lw / 2, y + lh / 2);
        bmp.setAlpha(alpha);
        c.drawBitmap(lg, null, rf, bmp);
        bmp.setAlpha(255);
    }
}
