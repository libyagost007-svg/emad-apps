package ly.emad.sada;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;

/** القص والدمج والتحويل لكل الصيغ، على أندرويد حقيقي (محاكي). */
@RunWith(AndroidJUnit4.class)
public class AudioEditTest {

    private static void near(String what, long expect, long got, long tol) {
        assertTrue(what + ": المتوقع " + expect + "مل، الناتج " + got + "مل", Math.abs(expect - got) <= tol);
    }

    @Test public void encodeDecodeEveryFormat() throws Exception {
        AudioEdit.Pcm src = Seed.tone(3000, 24000);
        int[] fmts = {Store.FMT_OPUS, Store.FMT_AMR_WB, Store.FMT_AMR_NB, Store.FMT_AAC};
        for (int fmt : fmts) {
            File f = new File(Seed.app().getCacheDir(), "rt_" + fmt + "." + AudioEdit.ext(fmt));
            int br = fmt == Store.FMT_AMR_NB ? 12200 : (fmt == Store.FMT_AMR_WB ? 23850 : 24000);
            AudioEdit.encode(src, f, fmt, br);
            assertTrue("الملف فاضي للصيغة " + fmt, f.length() > 500);
            AudioEdit.Pcm back = AudioEdit.decode(Seed.app(), f.getPath());
            near("مدة الصيغة " + fmt + " (" + f.getName() + ")", 3000, back.durationMs(), 200);
            assertTrue("الصوت صامت بعد الصيغة " + fmt, AudioEdit.peak(back) > 1500);
            android.util.Log.i("SadaTest", "صيغة " + f.getName() + " = " + f.length() + " بايت لـ 3 ثواني");
        }
        // الوضوح بأقل حجم: Opus 24k ≈ 3 كيلوبايت في الثانية
        File opus = new File(Seed.app().getCacheDir(), "rt_0." + AudioEdit.ext(Store.FMT_OPUS));
        assertTrue("Opus كبير: " + opus.length(), opus.length() < 14_000);
    }

    @Test public void decodesAllInputFormats() throws Exception {
        for (String n : new String[]{"sample.mp3", "sample.m4a", "sample.ogg", "sample.amr", "sample.wav", "sample.aac", "sample.flac"}) {
            File f;
            try { f = Seed.asset(n); } catch (Exception e) { if (!n.equals("sample.mp3") && !n.equals("sample.m4a") && !n.equals("sample.wav") && !n.equals("sample.ogg")) continue; throw e; }
            AudioEdit.Pcm p = AudioEdit.decode(Seed.app(), f.getPath());
            near("فك " + n, 4000, p.durationMs(), 250);
            assertTrue("صامت: " + n, AudioEdit.peak(p) > 1000);
            // قص أي صيغة
            AudioEdit.Pcm cut = AudioEdit.cut(p, 1000, 2500, true, true);
            near("قص " + n, 1500, cut.durationMs(), 40);
        }
    }

    @Test public void trimKeepAndRemove() {
        AudioEdit.Pcm p = Seed.tone(5000, 16000);
        near("الإبقاء على الجزء", 2000, AudioEdit.cut(p, 1000, 3000, true, false).durationMs(), 5);
        near("حذف الجزء", 3000, AudioEdit.cut(p, 1000, 3000, false, true).durationMs(), 5);
        near("قص للآخر", 4000, AudioEdit.cut(p, 1000, 99999, true, false).durationMs(), 5);
    }

    @Test public void mergeWithGapAndMixedRates() {
        AudioEdit.Pcm a = Seed.tone(1000, 8000), b = Seed.tone(2000, 24000), c = Seed.tone(1500, 16000);
        AudioEdit.Pcm m = AudioEdit.concat(Arrays.asList(a, b, c), 500, 24000);
        assertEquals(24000, m.rate);
        near("الدمج بفاصل نص ثانية", 5500, m.durationMs(), 10);
        near("الدمج بدون فاصل", 4500, AudioEdit.concat(Arrays.asList(a, b, c), 0, 24000).durationMs(), 10);
    }

    @Test public void saveTrimAndMergeIntoLibrary() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        Rec r1 = Seed.rec(st, Seed.tone(4000, 24000), "خالد الشريف", "0913334455", "خط", true, System.currentTimeMillis() - 60_000);
        Rec r2 = Seed.rec(st, Seed.tone(3000, 24000), "مكالمة واتساب", null, "واتساب", false, System.currentTimeMillis());
        assertEquals(2, st.all().size());

        AudioEdit.Pcm p = AudioEdit.decode(Seed.app(), r1.file);
        Rec t = TrimActivity.saveEdited(Seed.app(), st, r1, AudioEdit.cut(p, 500, 2500, true, true), " — مقصوص", false);
        assertEquals(3, st.all().size());
        near("مدة المقصوص في المكتبة", 2000, AudioEdit.decode(Seed.app(), t.file).durationMs(), 150);
        assertEquals("خالد الشريف — مقصوص", t.name);

        Rec m = MergeActivity.mergeAndSave(Seed.app(), st, Arrays.asList(r1, r2), 1000, "اجتماع كامل");
        assertEquals(4, st.all().size());
        assertEquals("اجتماع كامل", st.all().get(0).name);
        near("مدة المدموج", 8000, AudioEdit.decode(Seed.app(), m.file).durationMs(), 200);

        // استبدال الأصل
        Rec rep = TrimActivity.saveEdited(Seed.app(), st, r2, AudioEdit.cut(AudioEdit.decode(Seed.app(), r2.file), 0, 1000, false, true), "", true);
        assertEquals(4, st.all().size());
        assertFalse("الأصل لازم ينمسح", new File(r2.file).exists());
        assertEquals("مكالمة واتساب", rep.name);
        Seed.wipe(st);
    }
}
