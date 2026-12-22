package ly.emad.sada;

import static org.junit.Assert.*;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** التفريغ النصي الحقيقي: تنزيل النموذج من نفس الرابط اللي يستعمله التطبيق، تفريغ كلام عربي، والبحث يلقى اللحظة. */
@RunWith(AndroidJUnit4.class)
public class TranscribeTest {

    @Test public void downloadTranscribeAndSearch() throws Exception {
        final long[] last = {0};
        if (!Asr.modelReady(Seed.app())) {
            long t = System.currentTimeMillis();
            assertTrue("فشل تنزيل النموذج: " + Asr.lastError, Asr.download(Seed.app(), (d, tot) -> last[0] = d));
            Log.i("SadaTest", "نزل النموذج " + (Asr.modelFile(Seed.app()).length() >> 20) + " ميجا في " + (System.currentTimeMillis() - t) / 1000 + " ث");
        }
        assertTrue(Asr.modelReady(Seed.app()));

        Store st = new Store(Seed.app());
        Seed.wipe(st);
        // التسجيل بصيغة صدى الحقيقية (Opus 24k) من ملف كلام عربي
        AudioEdit.Pcm speech = AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath());
        Rec r = Seed.rec(st, speech, "خالد الشريف", "0913334455", "خط", true, System.currentTimeMillis());
        Rec other = Seed.rec(st, Seed.tone(2000, 24000), "مكالمة واتساب", null, "واتساب", false, System.currentTimeMillis());

        final CountDownLatch done = new CountDownLatch(1);
        final List<Asr.Seg>[] got = new List[1];
        final String[] err = new String[1];
        long t = System.currentTimeMillis();
        Transcripts.enqueue(Seed.app(), r, (segs, e) -> { got[0] = segs; err[0] = e; done.countDown(); });
        assertTrue("التفريغ طوّل", done.await(15, TimeUnit.MINUTES));
        assertNull("خطأ في التفريغ: " + err[0], err[0]);
        StringBuilder all = new StringBuilder();
        for (Asr.Seg s : got[0]) all.append(s.text).append(' ');
        Log.i("SadaTest", "التفريغ (" + (System.currentTimeMillis() - t) / 1000 + " ث): " + all);
        assertFalse("ما طلع حتى كلام", got[0].isEmpty());
        assertTrue(Transcripts.has(Seed.app(), r));

        String n = Transcripts.norm(all.toString());
        int found = 0;
        for (String w : new String[]{"السلام", "الحوال", "المصرف", "دينار", "بكره", "بنغازي", "الفرع"})
            if (n.contains(Transcripts.norm(w))) found++;
        assertTrue("الكلام المفرّغ بعيد عن الأصل: " + all, found >= 3);

        // البحث بكلمة قيلت في المكالمة يرجع التسجيل واللحظة
        String word = n.contains(Transcripts.norm("المصرف")) ? "المصرف" : (n.contains(Transcripts.norm("الحوالة")) ? "الحوالة" : "السلام");
        List<Rec> recs = new ArrayList<>(st.all());
        List<Transcripts.Hit> hits = Transcripts.search(Seed.app(), recs, word);
        assertEquals("نتائج البحث عن «" + word + "»", 1, hits.size());
        assertEquals(r.file, hits.get(0).rec.file);
        assertTrue(hits.get(0).ms >= 0 && hits.get(0).ms <= speech.durationMs());
        assertNotNull(hits.get(0).snippet);
        // البحث بالاسم ما زال يشتغل
        assertEquals(1, Transcripts.search(Seed.app(), recs, "واتساب").size());
        assertEquals(1, Transcripts.search(Seed.app(), recs, "مكالمه واتساب").size());
        // الحذف يمسح النص
        st.delete(r);
        assertFalse(Transcripts.has(Seed.app(), r));
        assertFalse(new File(r.file).exists());
        Seed.wipe(st);
    }
}
