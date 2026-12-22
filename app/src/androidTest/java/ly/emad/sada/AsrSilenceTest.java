package ly.emad.sada;

import static org.junit.Assert.*;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** سكوت طويل قبل الكلام وبعده: ما يخترعش جمل، وتوقيت الكلام يقعد صحيح. */
@RunWith(AndroidJUnit4.class)
public class AsrSilenceTest {
    @Test public void silenceMakesNoTextAndTimesStayRight() throws Exception {
        if (!Asr.modelReady(Seed.app())) assertTrue("فشل تنزيل النموذج", Asr.download(Seed.app(), (d, t) -> {}));
        AudioEdit.Pcm speech = AudioEdit.resample(AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath()), 16000);
        int lead = 16000 * 20, tail = 16000 * 25;
        short[] all = new short[lead + speech.s.length + tail];
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < all.length; i++) all[i] = (short) (rnd.nextGaussian() * 60); // ضجة خفيفة زي خط المكالمة
        System.arraycopy(speech.s, 0, all, lead, speech.s.length);
        List<Asr.Seg> segs = Asr.transcribe(Seed.app(), AudioEdit.toFloat16k(new AudioEdit.Pcm(all, 16000)), null);
        assertNotNull("التفريغ ما اشتغلش: " + Asr.lastError, segs);
        StringBuilder sb = new StringBuilder();
        for (Asr.Seg s : segs) sb.append(s.t0 / 1000).append("s ").append(s.text).append(" | ");
        Log.i("SadaTest", "سكوت+كلام+سكوت: " + sb);
        assertFalse("ما طلع حتى كلام", segs.isEmpty());
        long speechEnd = (lead + speech.s.length) * 1000L / 16000;
        assertTrue("أول كلام قبل ما يبدأ الكلام: " + segs.get(0).t0, segs.get(0).t0 >= 18_000);
        for (Asr.Seg s : segs) assertTrue("كلام مخترع في السكوت الأخير عند " + s.t0 + ": " + s.text, s.t0 <= speechEnd + 1500);
        for (int i = 1; i < segs.size(); i++) assertNotEquals("جملة متكررة", segs.get(i - 1).text, segs.get(i).text);
    }
}
