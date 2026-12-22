package ly.emad.sada;

import static org.junit.Assert.*;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * قياس Opus على كلام عربي حقيقي: الحجم في الدقيقة لكل إعداد، ووضوح الكلام بالتفريغ
 * (كم كلمة من الأصل يلقاها التفريغ). منه اخترنا الإعداد الافتراضي.
 */
@RunWith(AndroidJUnit4.class)
public class OpusTuneTest {
    static final String[] WORDS = {"السلام", "الحوال", "المصرف", "دينار", "بكره", "بنغازي", "الفرع"};

    private int hits(float[] pcm16k) {
        StringBuilder all = new StringBuilder();
        for (Asr.Seg s : Asr.transcribe(Seed.app(), pcm16k, null)) all.append(s.text).append(' ');
        String n = Transcripts.norm(all.toString());
        int f = 0;
        for (String w : WORDS) if (n.contains(Transcripts.norm(w))) f++;
        Log.i("SadaTest", "Opus تفريغ: " + all);
        return f;
    }

    @Test public void opusSizeAndClarity() throws Exception {
        if (!Asr.modelReady(Seed.app())) assertTrue("فشل تنزيل النموذج", Asr.download(Seed.app(), (d, t) -> {}));
        AudioEdit.Pcm speech = AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath());
        int ref = hits(AudioEdit.toFloat16k(speech));
        Log.i("SadaTest", "Opus مرجع (الأصل): كلمات=" + ref + "/" + WORDS.length);
        int[][] cfg = {{16000, 12000}, {24000, 16000}, {24000, 24000}};
        int chosenHits = -1; long chosenKbMin = 0;
        for (int[] c : cfg) {
            File out = new File(Seed.app().getCacheDir(), "tune_" + c[0] + "_" + c[1] + ".ogg");
            AudioEdit.encode(AudioEdit.resample(speech, c[0]), out, Store.FMT_OPUS, c[1]);
            AudioEdit.Pcm back = AudioEdit.decode(Seed.app(), out.getPath());
            long durMs = back.durationMs();
            assertTrue("المدة اتغيرت بعد تجميع الصفحات: " + durMs + " مقابل " + speech.durationMs(), Math.abs(durMs - speech.durationMs()) < 400);
            long kbMin = out.length() * 60_000L / Math.max(1, durMs) / 1024;
            int h = hits(AudioEdit.toFloat16k(back));
            Log.i("SadaTest", "Opus " + c[0] / 1000 + "kHz " + c[1] / 1000 + "kbps: " + kbMin + " ك.ب/دقيقة، كلمات=" + h + "/" + WORDS.length);
            if (c[0] == Store.OPUS_RATE && c[1] == Store.OPUS_BITRATE) { chosenHits = h; chosenKbMin = kbMin; }
            out.delete();
        }
        Log.i("SadaTest", "Opus الافتراضي " + Store.OPUS_RATE / 1000 + "kHz " + Store.OPUS_BITRATE / 1000 + "kbps: " + chosenKbMin + " ك.ب/دقيقة");
        assertTrue("الإعداد الافتراضي مش في القياس", chosenHits >= 0);
        assertTrue("الافتراضي أوضح من اللازم يقل: " + chosenHits + " مقابل الأصل " + ref, chosenHits >= ref - 1);
        assertTrue("الحجم كبير: " + chosenKbMin, chosenKbMin <= 140);
    }
}
