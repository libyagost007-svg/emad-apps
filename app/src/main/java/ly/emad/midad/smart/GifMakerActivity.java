package ly.emad.midad.smart;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** GIF from a video: pick a 2–6 s part, optional caption, small (240 px) or medium (360 px). */
public class GifMakerActivity extends Activity {
    static final int REQ_VIDEO = 1, FPS = 10;
    AppUi.Pal p;
    Uri video;
    long durationMs;
    int startMs, lengthS = 3, size = 240;
    ImageView preview;
    TextView startLabel, lenLabel, status, makeBtn, smallChip, medChip;
    SeekBar startBar, lenBar;
    EditText caption;
    LinearLayout controls;
    boolean making;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = AppUi.pal(this);
        LinearLayout content = AppUi.page(this, "GIF من فيديو");
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(PanelUi.round(this, p.field, 20));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, AppUi.dp(this, 240));
        pl.setMargins(AppUi.dp(this, 16), AppUi.dp(this, 8), AppUi.dp(this, 16), AppUi.dp(this, 8));
        content.addView(preview, pl);
        content.addView(AppUi.pad(this, AppUi.secondary(this, "اختر فيديو", v -> pick()), 16, 4));

        controls = AppUi.card(this);
        int pd = AppUi.dp(this, 16);
        controls.setPadding(pd, pd, pd, pd);
        startLabel = AppUi.text(this, "البداية: 0 ثانية", 14, p.text, false);
        controls.addView(startLabel);
        startBar = bar(0, 0, v -> { startMs = v * 100; startLabel.setText("البداية: " + fmt(startMs) + " ثانية"); });
        controls.addView(startBar);
        lenLabel = AppUi.text(this, "المقطع: 3 ثانية", 14, p.text, false);
        controls.addView(lenLabel);
        lenBar = bar(2, 6, v -> { lengthS = v; lenLabel.setText("المقطع: " + v + " ثانية"); });
        lenBar.setProgress(3);
        controls.addView(lenBar);
        caption = AppUi.field(this, "اكتب كلاماً يظهر على الـ GIF", "", false);
        controls.addView(caption, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout sizes = PanelUi.row(this);
        smallChip = AppUi.secondary(this, "صغير وخفيف", v -> { size = 240; paintSizes(); });
        medChip = AppUi.secondary(this, "متوسط وأوضح", v -> { size = 360; paintSizes(); });
        sizes.addView(smallChip, new LinearLayout.LayoutParams(0, -2, 1));
        sizes.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        sizes.addView(medChip, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = AppUi.dp(this, 12);
        controls.addView(sizes, sl);
        paintSizes();
        controls.setVisibility(View.GONE);
        content.addView(controls, AppUi.cardLp(this));
        status = AppUi.text(this, "", 13, p.muted, false);
        status.setPadding(AppUi.dp(this, 22), AppUi.dp(this, 6), AppUi.dp(this, 22), 0);
        content.addView(status);
        makeBtn = AppUi.primary(this, "اصنع GIF", v -> make());
        makeBtn.setVisibility(View.GONE);
        content.addView(AppUi.pad(this, makeBtn, 16, 10));
        pick();
    }

    static String fmt(int ms) { return String.format(java.util.Locale.US, "%.1f", ms / 1000f); }

    void paintSizes() {
        smallChip.setBackground(size == 240 ? AppUi.grad(this, 0xFF2B47C9, p.g1, 22) : PanelUi.round(this, p.field, 22));
        smallChip.setTextColor(size == 240 ? Color.WHITE : p.accent);
        medChip.setBackground(size == 360 ? AppUi.grad(this, 0xFF2B47C9, p.g1, 22) : PanelUi.round(this, p.field, 22));
        medChip.setTextColor(size == 360 ? Color.WHITE : p.accent);
    }

    interface IntCb { void on(int v); }

    SeekBar bar(int min, int max, IntCb cb) {
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgressTintList(ColorStateList.valueOf(p.accent));
        s.setThumbTintList(ColorStateList.valueOf(p.accent));
        s.setPadding(AppUi.dp(this, 8), AppUi.dp(this, 10), AppUi.dp(this, 8), AppUi.dp(this, 14));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { cb.on(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { if (b == startBar) frame(); }
        });
        return s;
    }

    void pick() {
        Intent i = ScanTextActivity.hasPhotoPicker() ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("video/*")
                : new Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, REQ_VIDEO); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد تطبيق فيديو"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VIDEO || res != RESULT_OK || data == null || data.getData() == null) return;
        video = data.getData();
        try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
            r.setDataSource(this, video);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            durationMs = d == null ? 0 : Long.parseLong(d);
        } catch (Exception e) { durationMs = 0; }
        if (durationMs < 500) { AppUi.toast(this, "تعذّرت قراءة الفيديو"); return; }
        startMs = 0;
        startBar.setMax((int) Math.max(0, (durationMs - 2000) / 100));
        startBar.setProgress(0);
        lenBar.setMax((int) Math.max(2, Math.min(6, durationMs / 1000)));
        controls.setVisibility(View.VISIBLE);
        makeBtn.setVisibility(View.VISIBLE);
        frame();
    }

    void frame() {
        if (video == null) return;
        final int at = startMs;
        Net.io(() -> {
            try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
                r.setDataSource(this, video);
                Bitmap b = r.getFrameAtTime(at * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                Net.ui(() -> preview.setImageBitmap(b));
            } catch (Exception ignored) { }
        });
    }

    void make() {
        if (making || video == null) return;
        making = true;
        makeBtn.setAlpha(0.5f);
        final String cap = caption.getText().toString().trim();
        final int len = (int) Math.min(lengthS * 1000L, durationMs - startMs);
        final int from = startMs, target = size;
        status.setText("جارٍ صنع GIF… 0٪");
        Net.io(() -> {
            File out = Stickers.newFile(this, "gif");
            try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
                r.setDataSource(this, video);
                int vw = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)), vh = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                int rot = parse(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
                if (rot == 90 || rot == 270) { int t = vw; vw = vh; vh = t; }
                if (vw <= 0 || vh <= 0) { vw = 16; vh = 9; }
                int w = target, h = Math.max(2, Math.round(target * (float) vh / vw));
                if (h > target * 2) { h = target * 2; w = Math.max(2, Math.round(h * (float) vw / vh)); }
                int frames = Math.max(1, len * FPS / 1000);
                try (OutputStream o = new BufferedOutputStream(new FileOutputStream(out))) {
                    GifEncoder enc = new GifEncoder(o, w, h);
                    int[] px = new int[w * h];
                    for (int i = 0; i < frames; i++) {
                        long us = (from + i * 1000L / FPS) * 1000L;
                        Bitmap b = r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, w, h);
                        if (b == null) continue;
                        Bitmap f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        Canvas cv = new Canvas(f);
                        cv.drawColor(Color.BLACK);
                        float s = Math.max((float) w / b.getWidth(), (float) h / b.getHeight());
                        cv.save();
                        cv.translate((w - b.getWidth() * s) / 2, (h - b.getHeight() * s) / 2);
                        cv.scale(s, s);
                        cv.drawBitmap(b, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
                        cv.restore();
                        if (!cap.isEmpty()) caption(cv, cap, w, h);
                        f.getPixels(px, 0, w, 0, 0, w, h);
                        enc.addFrame(px, 1000 / FPS);
                        b.recycle();
                        f.recycle();
                        int pc = (i + 1) * 100 / frames;
                        Net.ui(() -> status.setText("جارٍ صنع GIF… " + pc + "٪"));
                    }
                    enc.finish();
                }
                Net.ui(() -> { AppUi.toast(this, "حُفظ في «ملصقاتي»"); finish(); });
            } catch (Exception e) {
                out.delete();
                Net.ui(() -> { making = false; makeBtn.setAlpha(1f); status.setText("تعذّر صنع GIF من هذا الفيديو"); });
            }
        });
    }

    static int parse(String s) { try { return s == null ? 0 : Integer.parseInt(s); } catch (Exception e) { return 0; } }

    static void caption(Canvas cv, String s, int w, int h) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(Math.max(14, w / 11f));
        StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), tp, (int) (w * 0.92f)).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2).build();
        cv.save();
        cv.translate(w * 0.04f, h - l.getHeight() - h * 0.05f);
        tp.setStyle(Paint.Style.STROKE);
        tp.setStrokeWidth(Math.max(3, w / 70f));
        tp.setStrokeJoin(Paint.Join.ROUND);
        tp.setColor(Color.BLACK);
        l.draw(cv);
        tp.setStyle(Paint.Style.FILL);
        tp.setColor(Color.WHITE);
        l.draw(cv);
        cv.restore();
    }
}
