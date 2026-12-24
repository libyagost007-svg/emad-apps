package ly.emad.laqta.lab;

import static ly.emad.laqta.lab.Lab.*;
import static org.junit.Assert.*;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.audio.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.common.collect.*;
import java.io.File;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
@OptIn(markerClass = UnstableApi.class)
public class EditTest {
    Lab.Res go(String k, Composition c, java.util.function.Consumer<Transformer.Builder> cfg) throws Exception {
        File f = out(k + ".mp4"); Lab.Res r = run(c, f, cfg, -1); report(k, r, f); return r;
    }
    static SpeedParameters speed(float s) {
        return new SpeedParameters(new SpeedProvider() {
            @Override public float getSpeed(long us) { return s; }
            @Override public long getNextSpeedChangeTimeUs(long us) { return C.TIME_UNSET; }
        }, true);
    }
    @Test public void a1_trim() throws Exception { assertNull(go("a1_trim", one(new EditedMediaItem.Builder(item("a.mp4", 3137, 8137)).build()), null).e); }
    @Test public void a2_trimFast() throws Exception {
        File f = out("a2_trimFast.mp4"); Lab.Res r = run(new Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(item("a.mp4", 3137, 8137)).build()))).build(), f, b -> b.experimentalSetTrimOptimizationEnabled(true), -1);
        report("a2_trimFast", r, f); }
    @Test public void a3_longTrim() throws Exception { assertNull(go("a3_longTrim", one(new EditedMediaItem.Builder(item("long.mp4", 3000000, 3006000)).build()), null).e); }
    @Test public void b1_join() throws Exception {
        Effects e = vfx(tall(1080, 1920));
        assertNull(go("b1_join", one(new EditedMediaItem.Builder(item("a.mp4", 0, 3000)).setEffects(e).build(), new EditedMediaItem.Builder(item("b.mp4", 0, 3000)).setEffects(e).build(), new EditedMediaItem.Builder(item("c.mp4", 0, 3000)).setEffects(e).build()), null).e);
    }
    @Test public void c1_slow() throws Exception { assertNull(go("c1_slow", one(new EditedMediaItem.Builder(item("b.mp4", 0, 3000)).setSpeed(speed(.5f)).build()), null).e); }
    @Test public void c2_fast() throws Exception { assertNull(go("c2_fast", one(new EditedMediaItem.Builder(item("a.mp4", 0, 8000)).setSpeed(speed(2f)).setFrameRate(30).build()), null).e); }
    @Test public void d1_music() throws Exception {
        EditedMediaItemSequence v = EditedMediaItemSequence.withAudioAndVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(item("a.mp4", 0, 6000)).setEffects(new Effects(ImmutableList.of(gain(1f)), ImmutableList.of())).build()));
        EditedMediaItemSequence m = new EditedMediaItemSequence.Builder(ImmutableSet.of(C.TRACK_TYPE_AUDIO)).addItem(new EditedMediaItem.Builder(item("music.mp3", 0, 4000)).setEffects(new Effects(ImmutableList.of(gain(.25f)), ImmutableList.of())).build()).setIsLooping(true).build();
        assertNull(go("d1_music", new Composition.Builder(ImmutableList.of(v, m)).build(), null).e);
    }
    @Test public void e1_4kTo1080() throws Exception { go("e1_4kTo1080", one(new EditedMediaItem.Builder(item("k4.mp4", 0, 4000)).setEffects(vfx(Presentation.createForHeight(1080))).build()), null); }
    @Test public void e2_4kKeep() throws Exception { go("e2_4kKeep", one(new EditedMediaItem.Builder(item("k4.mp4", 0, 2000)).setEffects(vfx(new Contrast(.1f))).build()), null); }
    @Test public void f1_hdrGl() throws Exception {
        go("f1_hdrGl", new Composition.Builder(EditedMediaItemSequence.withVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(item("hdr.mp4", 0, 0)).build()))).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build(), null); }
    @Test public void f2_hdrCodec() throws Exception {
        go("f2_hdrCodec", new Composition.Builder(EditedMediaItemSequence.withVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(item("hdr.mp4", 0, 0)).build()))).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC).build(), null); }
    @Test public void g1_cancel() throws Exception {
        File f = out("g1_cancel.mp4"); Lab.Res r = run(one(new EditedMediaItem.Builder(item("a.mp4", 0, 0)).setEffects(vfx(new Contrast(.2f))).build()), f, null, 15);
        log("g1_cancel", "cancelled", r.cancelled, "ms", r.ms, "left", f.length(), "deleted", f.delete()); assertTrue(r.cancelled);
        assertNull(go("g2_after", one(new EditedMediaItem.Builder(item("a.mp4", 0, 1000)).setEffects(vfx(new Contrast(.2f))).build()), null).e);
    }
    @Test public void h1_photo() throws Exception {
        MediaItem p = item("photo.jpg", 0, 0).buildUpon().setImageDurationMs(2000).build();
        go("h1_photo", new Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(ImmutableList.of(new EditedMediaItem.Builder(p).setFrameRate(30).setDurationUs(2000000).setEffects(vfx(tall(1080, 1920))).build(), new EditedMediaItem.Builder(item("b.mp4", 0, 2000)).setEffects(vfx(tall(1080, 1920))).build()))).build(), null); }
}
