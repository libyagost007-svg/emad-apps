package ly.emad.laqta.lab;

import android.content.Context;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.audio.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.common.collect.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

@OptIn(markerClass = UnstableApi.class)
final class Lab {
    static final String IN = "/data/local/tmp/laqta/";
    static Context ctx() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
    static File out(String n) { File d = ctx().getExternalFilesDir(null); d.mkdirs(); return new File(d, n); }
    static void log(String k, Object... kv) {
        StringBuilder b = new StringBuilder("LAB " + k);
        for (int i = 0; i + 1 < kv.length; i += 2) b.append(" ").append(kv[i]).append("=").append(kv[i + 1]);
        Log.i("LAQTA", b.toString());
        try (FileWriter w = new FileWriter(out("log.txt"), true)) { w.write(b + "\n"); } catch (IOException e) { throw new RuntimeException(e); }
    }
    static JSONArray fx() throws Exception {
        try (InputStream i = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fx.json")) {
            return new JSONArray(new String(i.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
    static String frag(String kind, String id) throws Exception {
        JSONArray a = fx();
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id) && a.getJSONObject(i).getString("kind").equals(kind)) return a.getJSONObject(i).getString("frag");
        throw new IllegalArgumentException(id);
    }
    static MediaItem item(String f, long a, long b) {
        MediaItem.Builder m = new MediaItem.Builder().setUri(Uri.fromFile(new File(IN + f)));
        if (b > 0) m.setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(a).setEndPositionMs(b).build());
        return m.build();
    }
    static Effects vfx(Effect... e) { return new Effects(ImmutableList.of(), ImmutableList.copyOf(e)); }
    static AudioProcessor gain(float g) { return new GainProcessor(new DefaultGainProvider.Builder(g).build()); }
    static Presentation tall(int w, int h) { return Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT); }

    static final class Res { ExportResult r; Throwable e; long ms; int maxProgress; boolean cancelled; }

    /** Runs one export on the main looper; cancelAt >= 0 cancels once progress reaches it. */
    static Res run(Composition c, File f, java.util.function.Consumer<Transformer.Builder> cfg, int cancelAt) throws Exception {
        Res r = new Res(); CountDownLatch l = new CountDownLatch(1); Handler h = new Handler(Looper.getMainLooper());
        long t0 = SystemClock.elapsedRealtime();
        h.post(() -> {
            // work in the picture's own colours, so the preview page and the export look the same
            Transformer.Builder b = new Transformer.Builder(ctx()).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setVideoFrameProcessorFactory(new DefaultVideoFrameProcessor.Factory.Builder().setSdrWorkingColorSpace(DefaultVideoFrameProcessor.WORKING_COLOR_SPACE_ORIGINAL).build());
            b.addListener(new Transformer.Listener() {
                @Override public void onCompleted(Composition x, ExportResult e) { r.r = e; l.countDown(); }
                @Override public void onError(Composition x, ExportResult e, ExportException z) { r.r = e; r.e = z; l.countDown(); }
            });
            if (cfg != null) cfg.accept(b);
            Transformer t = b.build();
            t.start(c, f.getPath());
            ProgressHolder p = new ProgressHolder();
            h.postDelayed(new Runnable() { @Override public void run() {
                if (l.getCount() == 0) return;
                if (t.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) r.maxProgress = Math.max(r.maxProgress, p.progress);
                if (cancelAt >= 0 && r.maxProgress >= cancelAt) { t.cancel(); r.cancelled = true; l.countDown(); return; }
                h.postDelayed(this, 50);
            } }, 50);
        });
        if (!l.await(240, TimeUnit.SECONDS)) r.e = new TimeoutException("240 s");
        r.ms = SystemClock.elapsedRealtime() - t0;
        return r;
    }
    static void report(String k, Res r, File f) {
        if (r.e != null) { Throwable c = r.e; while (c.getCause() != null) c = c.getCause(); log(k, "FAILED", r.e.getMessage(), "cause", c); return; }
        log(k, "ms", r.ms, "dur", r.r == null ? -1 : r.r.approximateDurationMs, "size", f.length(), "wh", r.r == null ? "" : r.r.width + "x" + r.r.height, "frames", r.r == null ? 0 : r.r.videoFrameCount,
            "vconv", r.r == null ? -1 : r.r.videoConversionProcess, "opt", r.r == null ? -1 : r.r.optimizationResult, "enc", r.r == null ? "" : r.r.videoEncoderName, "progress", r.maxProgress);
    }
    static Composition one(EditedMediaItem... i) {
        return new Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(ImmutableList.copyOf(i))).build();
    }
}
