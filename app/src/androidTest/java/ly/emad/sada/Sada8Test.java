package ly.emad.sada;

import static org.junit.Assert.*;

import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/** صدى 8: الملف بـ8 كيلوبت فعلياً، يشتغل في مشغل أندرويد، طوله ما يتغيرش، والتفريغ يقعد يلقى الكلام. */
@RunWith(AndroidJUnit4.class)
public class Sada8Test {

    /** كلام، سكوت فيه ضجة خفيفة، كلام، سكوت: زي مكالمة فيها وقفات. */
    static AudioEdit.Pcm call() throws Exception {
        AudioEdit.Pcm sp = AudioEdit.resample(AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath()), 16000);
        int gap = 16000 * 6;
        short[] all = new short[2 * (sp.s.length + gap)];
        java.util.Random rnd = new java.util.Random(3);
        for (int i = 0; i < all.length; i++) all[i] = (short) (rnd.nextGaussian() * 60);
        System.arraycopy(sp.s, 0, all, 0, sp.s.length);
        System.arraycopy(sp.s, 0, all, sp.s.length + gap, sp.s.length);
        return new AudioEdit.Pcm(all, 16000);
    }

    static String mime(String path) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try { ex.setDataSource(path); MediaFormat f = ex.getTrackFormat(0); return f.getString(MediaFormat.KEY_MIME); }
        finally { ex.release(); }
    }

    Rec convert(Store st, String source) throws Exception {
        AudioEdit.Pcm p = call();
        Rec r = Seed.rec(st, p, "محمد علي", "0912345678", source, true, System.currentTimeMillis());
        long before = new File(r.file).length();
        String old = r.file;
        Rec x = Sada8.convert(Seed.app(), st, r);
        assertTrue("محرك صدى 8 ما تحمّلش", Sada8.loaded);
        File f = new File(x.file);
        assertTrue(f.isFile());
        assertTrue(x.file.endsWith(".ogg"));
        double secs = p.durationMs() / 1000.0;
        double kbps = f.length() * 8 / secs / 1000;
        Log.i("SadaTest", "صدى 8 " + source + ": " + before + " ← " + f.length() + " بايت، " + String.format(java.util.Locale.US, "%.2f", kbps) + " كيلوبت");
        assertTrue("الملف أكبر من 8 كيلوبت: " + kbps, kbps <= 8.3);
        assertTrue("الملف صغير بزاف (ما فيهش كلام؟): " + kbps, kbps >= 4.0);
        assertEquals("audio/opus", mime(x.file));
        long back = AudioEdit.decode(Seed.app(), x.file).durationMs();
        assertTrue("المدة تغيرت: " + back + " مقابل " + p.durationMs(), Math.abs(back - p.durationMs()) < 600);
        // الفهرس فيه الملف الجديد بس
        boolean found = false;
        for (Rec y : st.all()) { if (x.file.equals(y.file)) found = true; }
        assertTrue("التسجيل الجديد مش في المكتبة", found);
        if (!old.equals(x.file)) assertFalse(new File(old).exists());
        return x;
    }

    @Test public void whatsappCallBecomes8kbpsAndStillTranscribes() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        Rec x = convert(st, "واتساب");
        if (!Asr.modelReady(Seed.app())) assertTrue(Asr.download(Seed.app(), (d, t) -> {}));
        List<Asr.Seg> segs = Asr.transcribe(Seed.app(), AudioEdit.toFloat16k(AudioEdit.decode(Seed.app(), x.file)), null);
        assertNotNull(segs);
        StringBuilder all = new StringBuilder();
        for (Asr.Seg s : segs) all.append(s.text).append(' ');
        Log.i("SadaTest", "تفريغ صدى 8: " + all);
        String n = Transcripts.norm(all.toString());
        int found = 0;
        for (String w : new String[]{"السلام", "الحوال", "المصرف", "دينار", "بكره", "بنغازي", "الفرع"})
            if (n.contains(Transcripts.norm(w))) found++;
        assertTrue("التفريغ بعد صدى 8 بعيد عن الأصل: " + all, found >= 4);
        Seed.wipe(st);
    }

    @Test public void lineCallBecomes8kbps() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        convert(st, "خط");
        Seed.wipe(st);
    }

    /** جودة «عالية جدًا» (48 كيلوهرتز، 32 كيلوبت) مع صدى 8: الملف الأخير بنفس حجم الباقي، 8 كيلوبت. */
    @Test public void maxQualitySourceEndsAt8kbps() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        AudioEdit.Pcm p = AudioEdit.resample(call(), 48000);
        File f = new File(st.recDir(), "seed_max_" + System.nanoTime() + "." + AudioEdit.ext(Store.FMT_OPUS));
        AudioEdit.encode(p, f, Store.FMT_OPUS, 32000);
        Rec r = new Rec();
        r.file = f.getAbsolutePath(); r.name = "جودة عالية جداً"; r.number = "0912345678"; r.source = "واتساب";
        r.incoming = true; r.time = System.currentTimeMillis(); r.durationMs = p.durationMs(); r.sizeBytes = f.length();
        st.add(r);
        long before = f.length();
        Rec x = Sada8.convert(Seed.app(), st, r);
        long after = new File(x.file).length();
        double kbps = after * 8 / (p.durationMs() / 1000.0) / 1000;
        Log.i("SadaTest", "عالية جدًا + صدى 8: " + before + " ← " + after + " بايت، " + String.format(java.util.Locale.US, "%.2f", kbps) + " كيلوبت");
        assertTrue("عالية جدًا ما تضغطتش لـ8: " + kbps, kbps <= 8.3 && kbps >= 4.0);
        assertTrue(after < before);
        Seed.wipe(st);
    }

    @Test public void silentRecordingStaysPlayable() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        short[] q = new short[16000 * 10];
        Rec r = Seed.rec(st, new AudioEdit.Pcm(q, 16000), "صامت", null, "خط", false, System.currentTimeMillis());
        Rec x = Sada8.convert(Seed.app(), st, r);
        assertTrue(new File(x.file).isFile());
        long back = AudioEdit.decode(Seed.app(), x.file).durationMs();
        assertTrue("المدة " + back, Math.abs(back - 10_000) < 800);
        Seed.wipe(st);
    }

    static double levelDb(short[] s, int a, int b) {
        double e = 0; int n = 0;
        for (int i = Math.max(0, a); i < Math.min(s.length, b); i++) { e += (double) s[i] * s[i]; n++; }
        return 10 * Math.log10(e / Math.max(1, n) / (32768.0 * 32768.0) + 1e-12);
    }

    /** مكالمة خط: صوتك عادي، والطرف الثاني ضيق (خط) وأوطى بـ16 ديسيبل. بعد صدى 8: الطرف الثاني يطلع قريب منك،
     *  صوتك ما ينقصش، والحجم يقعد 8 كيلوبت. */
    @Test public void quietFarSideIsRaisedAtSameSize() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        st.setSada8Kbps(8);
        AudioEdit.Pcm sp = AudioEdit.resample(AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath()), 16000);
        int L = Math.min(sp.s.length, 16000 * 12), gap = 16000 / 2;
        // الطرف الثاني: نفس الكلام بنطاق خط (300-3400) وأوطى 16 ديسيبل
        AudioEdit.Pcm far8 = AudioEdit.resample(new AudioEdit.Pcm(java.util.Arrays.copyOf(sp.s, L), 16000), 8000);
        short[] far = AudioEdit.resample(far8, 16000).s;
        short[] all = new short[2 * L + 3 * gap];
        java.util.Random rnd = new java.util.Random(5);
        for (int i = 0; i < all.length; i++) all[i] = (short) (rnd.nextGaussian() * 25);
        for (int i = 0; i < L; i++) all[gap + i] += sp.s[i];
        double att = Math.pow(10, -16 / 20.0);
        int fa = 2 * gap + L;
        for (int i = 0; i < L && i < far.length; i++) all[fa + i] += (short) Math.round(far[i] * att);
        AudioEdit.Pcm p = new AudioEdit.Pcm(all, 16000);
        double nearIn = levelDb(all, gap, gap + L), farIn = levelDb(all, fa, fa + L);
        Rec r = Seed.rec(st, p, "خط هادي", "0912345678", "خط", true, System.currentTimeMillis());
        Rec x = Sada8.convert(Seed.app(), st, r);
        assertTrue(x.file.endsWith(".ogg"));
        double kbps = new File(x.file).length() * 8 / (p.durationMs() / 1000.0) / 1000;
        short[] o = AudioEdit.resample(AudioEdit.decode(Seed.app(), x.file), 16000).s;
        double nearOut = levelDb(o, gap, gap + L), farOut = levelDb(o, fa, fa + L);
        Log.i("SadaTest", String.format(java.util.Locale.US, "صدى 8 خط هادي: قبل صوتك %.1f والطرف الثاني %.1f (فرق %.1f) ← بعد %.1f و%.1f (فرق %.1f)، %.2f كيلوبت",
                nearIn, farIn, nearIn - farIn, nearOut, farOut, nearOut - farOut, kbps));
        assertTrue("الحجم كبر: " + kbps, kbps <= 8.3);
        assertTrue("الطرف الثاني ما طلعش: الفرق " + (nearOut - farOut), nearOut - farOut < 7);
        assertTrue("صوتك نقص: " + nearIn + " ← " + nearOut, nearOut > nearIn - 2.5);
        Seed.wipe(st);
    }
}
