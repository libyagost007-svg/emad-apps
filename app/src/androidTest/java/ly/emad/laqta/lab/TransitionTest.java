package ly.emad.laqta.lab;

import static ly.emad.laqta.lab.Lab.*;
import static org.junit.Assert.*;
import android.graphics.*;
import android.graphics.PixelFormat;
import android.media.*;
import android.os.*;
import android.os.SystemClock;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.util.*;
import androidx.media3.common.util.Size;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import androidx.media3.transformer.EditedMediaItem;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.common.collect.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
@OptIn(markerClass = UnstableApi.class)
public class TransitionTest {
    static float cl(double x) { return (float) Math.max(0, Math.min(1, x)); }
    /** Clip a (0..3 s) and clip b (2..5 s) overlap for one second; b lies on top and its shader opens it. */
    static Composition mix(String id, int w, int h, Effect... text) throws Exception {
        String f = frag("transition", id);
        double[] o = {0, 0};
        Effect ea = new Fx(f, t -> { double x = t; return new float[]{(float) x, 1, 0, cl(x - 2), 0}; });
        Effect eb = new Fx(f, t -> { double x = t; return new float[]{(float) x, 1, 0, cl(x > 4.99 ? 1 : x - 2), 1}; });
        EditedMediaItemSequence a = EditedMediaItemSequence.withVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(item("a.mp4", 0, 3000)).setRemoveAudio(true).setFrameRate(30).setEffects(vfx(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP), ea)).build()));
        EditedMediaItemSequence b = new EditedMediaItemSequence.Builder(ImmutableSet.of(C.TRACK_TYPE_VIDEO)).addGap(2_000_000).addItem(new EditedMediaItem.Builder(item("b30.mp4", 0, 3000)).setRemoveAudio(true).setEffects(vfx(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP), eb)).build()).build();
        return new Composition.Builder(ImmutableList.of(b, a)).setEffects(vfx(text)).setVideoCompositorSettings(new VideoCompositorSettings() {
            @Override public Size getOutputSize(List<Size> s) { return new Size(w, h); }
            @Override public OverlaySettings getOverlaySettings(int id, long us) { return new StaticOverlaySettings.Builder().build(); }
        }).build();
    }
    @Test public void a_circle() throws Exception { one2("circle"); }
    @Test public void b_zoom() throws Exception { one2("zoom"); }
    @Test public void c_strips() throws Exception { one2("strips"); }
    void one2(String id) throws Exception {
        Fx.firstUs = -1; Fx.frames = 0; File f = out("t_" + id + ".mp4"); Lab.Res r = run(mix(id, 540, 960), f, null, -1); report("t_" + id, r, f); log("t_pts", "first", Fx.firstUs, "last", Fx.lastUs, "frames", Fx.frames);
    }
    /** Arabic captions, word by word with the spoken word lit, drawn on a canvas. */
    static Effect words(int w, int h, int style) {
        String[] ws = {"السلام", "عليكم،", "وصلت", "البضاعة", "الجديدة"}; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(w / 11f);
        TextureOverlay o = new CanvasOverlay(true) {
            @Override public void onDraw(Canvas c, long us) {
                c.drawColor(0, PorterDuff.Mode.CLEAR);
                float t = us / 1e6f, sp = p.measureText(" "), tot = -sp; int cur = Math.min(ws.length - 1, (int) (t / .6f)); for (String s : ws) tot += p.measureText(s) + sp;
                float k = Math.min(1, w * .9f / tot), x = w / 2f + tot * k / 2; float y = h * .78f; p.setTextSize(p.getTextSize());
                c.save(); c.scale(k, k, w / 2f, y); x = w / 2f + tot / 2;
                for (int i = 0; i < ws.length; i++) {
                    float m = p.measureText(ws[i]), a = Math.max(0, Math.min(1, (t - i * .6f) / .18f)); if (style == 0 && i > cur) break;
                    float bounce = i == cur ? 1 + .22f * (float) Math.sin(Math.PI * Math.min(1, (t - i * .6f) / .3f)) : 1;
                    if (i == cur) { p.setColor(0xFFE8B84A); c.drawRoundRect(x - m - sp * .4f, y - p.getTextSize() * .95f, x + sp * .4f, y + p.getTextSize() * .35f, 18, 18, p); }
                    c.save(); c.scale(bounce, bounce, x - m / 2, y - p.getTextSize() / 3); p.setColor(i == cur ? 0xFF1A1230 : Color.WHITE); c.drawText(ws[i], x - m, y, p); c.restore(); x -= m + sp;
                }
                c.restore();
            }
        };
        return new OverlayEffect(ImmutableList.of(o));
    }
    @Test public void d_text() throws Exception {
        File f = out("d_text.mp4"); Lab.Res r = run(one(new EditedMediaItem.Builder(item("b30.mp4", 0, 3000)).setEffects(vfx(tall(1080, 1920), words(1080, 1920, 0))).build()), f, null, -1); report("d_text", r, f); assertNull(r.e);
    }
    @Test public void e_stack() throws Exception { // filter + effect + transition + text together
        File f = out("e_stack.mp4"); Lab.Res r = run(mix("spin", 540, 960, new Fx(frag("filter", "cinema"), t -> new float[]{(float) t, .8f, 0, 0, 0}), new Fx(frag("effect", "beatshake"), t -> new float[]{(float) t, .8f, (float) Math.exp(-5 * (t % .5)), 0, 0}), words(540, 960, 0)), f, null, -1); report("e_stack", r, f); }

    int play(String k, Composition c, int w, int h, int sec) throws Exception {
        AtomicInteger n = new AtomicInteger(); AtomicReference<Throwable> err = new AtomicReference<>(); AtomicReference<CompositionPlayer> pl = new AtomicReference<>(); AtomicLong first = new AtomicLong(), last = new AtomicLong();
        HandlerThread ht = new HandlerThread("ir"); ht.start(); ImageReader ir = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 4, android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        ir.setOnImageAvailableListener(r -> { try (Image i = r.acquireLatestImage()) { if (i != null) { long t = SystemClock.elapsedRealtime(); first.compareAndSet(0, t); last.set(t); n.incrementAndGet(); } } }, new Handler(ht.getLooper()));
        Handler m = new Handler(Looper.getMainLooper()); CountDownLatch end = new CountDownLatch(1); AtomicLong seekMs = new AtomicLong(-1);
        m.post(() -> { CompositionPlayer p = new CompositionPlayer.Builder(ctx()).build(); pl.set(p);
            p.addListener(new Player.Listener() { @Override public void onPlayerError(PlaybackException e) { err.set(e); end.countDown(); } @Override public void onPlaybackStateChanged(int s) { if (s == Player.STATE_ENDED) end.countDown(); } });
            p.setVideoSurface(ir.getSurface(), new Size(w, h)); p.setComposition(c); p.prepare(); p.play(); });
        end.await(sec, TimeUnit.SECONDS); double s = (last.get() - first.get()) / 1000.0;
        log("play_" + k, "frames", n.get(), "sec", s, "fps", s > 0 ? (n.get() - 1) / s : 0, "err", err.get(), "cause", err.get() == null ? "" : err.get().getCause());
        CountDownLatch rel = new CountDownLatch(1); m.post(() -> { pl.get().release(); rel.countDown(); }); rel.await(10, TimeUnit.SECONDS); ir.close(); ht.quit(); return n.get();
    }
    @Test public void p1_plain() throws Exception { play("plain", one(new EditedMediaItem.Builder(item("b30.mp4", 0, 5000)).setDurationUs(6_000_000).build()), 540, 960, 25); }
    @Test public void p2_fx() throws Exception { play("fx", one(new EditedMediaItem.Builder(item("b30.mp4", 0, 5000)).setDurationUs(6_000_000).setEffects(vfx(tall(540, 960), new Fx(frag("filter", "cinema"), t -> new float[]{(float) t, .8f, 0, 0, 0}), new Fx(frag("effect", "vhs"), t -> new float[]{(float) t, .8f, 0, 0, 0}), words(540, 960, 0))).build()), 540, 960, 25); }
}
