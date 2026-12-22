package ly.emad.sada;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** منطق بدون جهاز: قواعد التسجيل، التنظيف التلقائي، توحيد الكتابة للبحث، تنظيف التفريغ. */
public class LogicTest {

    @Test public void digitsIgnoresPrefix() {
        assertEquals("912345678", Rules.digits("+218 91-234-5678"));
        assertEquals("912345678", Rules.digits("0912345678"));
        assertEquals("912345678", Rules.digits("٠٩١٢٣٤٥٦٧٨"));
        assertEquals("", Rules.digits(null));
    }

    @Test public void rulesAll() {
        assertTrue(Rules.shouldRecord(Rules.ALL, Arrays.asList(), "0911111111", "أحمد"));
    }

    @Test public void rulesOnly() {
        List<String> l = Arrays.asList("خالد الشريف · 0913334455", "ماما");
        assertTrue(Rules.shouldRecord(Rules.ONLY, Arrays.asList("0913334455"), "+218913334455", null));
        assertTrue(Rules.shouldRecord(Rules.ONLY, l, "0913334455", "خالد"));
        assertTrue(Rules.shouldRecord(Rules.ONLY, l, null, "ماما"));
        assertFalse(Rules.shouldRecord(Rules.ONLY, l, "0919999999", "أحمد"));
        assertFalse(Rules.shouldRecord(Rules.ONLY, Arrays.asList(), "0919999999", "أحمد"));
    }

    @Test public void rulesExcept() {
        List<String> l = Arrays.asList("0913334455", "عمر");
        assertFalse(Rules.shouldRecord(Rules.EXCEPT, l, "091-333-4455", null));
        assertFalse(Rules.shouldRecord(Rules.EXCEPT, l, null, "عُمَر"));
        assertTrue(Rules.shouldRecord(Rules.EXCEPT, l, "0912222222", "سالم"));
    }

    @Test public void cleanupKeepsStarredAndNew() {
        long day = 86_400_000L, now = 100 * day;
        long[][] recs = {{now - 40 * day, 0}, {now - 40 * day, 1}, {now - 5 * day, 0}, {now - 31 * day, 0}};
        List<long[]> gone = Rules.toClean(Arrays.asList(recs), now, 30, r -> r[0], r -> r[1] == 1);
        assertEquals(2, gone.size());
        assertSame(recs[0], gone.get(0));
        assertSame(recs[3], gone.get(1));
        assertTrue(Rules.toClean(Arrays.asList(recs), now, 0, r -> r[0], r -> false).isEmpty());
    }

    @Test public void normUnifiesArabic() {
        assertEquals(Transcripts.norm("الحوالة"), Transcripts.norm("الحواله"));
        assertEquals(Transcripts.norm("إبراهيم"), Transcripts.norm("ابراهيم"));
        assertEquals(Transcripts.norm("مُصْطَفَى"), Transcripts.norm("مصطفي"));
        assertEquals("123", Transcripts.norm("١٢٣"));
        assertTrue(Transcripts.norm("وصلت الحوالة للمصرف").contains(Transcripts.norm("الحواله")));
    }

    @Test public void asrCleanDropsHallucinations() {
        assertEquals("السلام عليكم", Asr.clean("السلام عليكم [موسيقى] ترجمة نانسي قنقر"));
        assertEquals("", Asr.clean("(تصفيق)"));
    }

    @Test public void callTimerDetection() {
        assertEquals(0, CallWatch.timerSeconds("00:00"));
        assertEquals(5, CallWatch.timerSeconds("0:05"));
        assertEquals(65, CallWatch.timerSeconds(" 01:05 "));
        assertEquals(3, CallWatch.timerSeconds("٠٠:٠٣"));
        assertEquals(3, CallWatch.timerSeconds("\u200E00:03"));
        assertEquals(3723, CallWatch.timerSeconds("1:02:03"));
        assertEquals(-1, CallWatch.timerSeconds("جارٍ الاتصال…"));
        assertEquals(-1, CallWatch.timerSeconds("0912345678"));
        assertEquals(-1, CallWatch.timerSeconds("Calling 0:05 HD extra long text"));
        assertTrue(CallWatch.isCallUi("com.samsung.android.incallui"));
        assertTrue(CallWatch.isCallUi("com.android.dialer"));
        assertTrue(CallWatch.isCallUi("com.google.android.dialer"));
        assertFalse(CallWatch.isCallUi("com.android.systemui"));
        assertFalse(CallWatch.isCallUi("com.whatsapp"));
    }

    @Test public void removeRangesJoinsTheRest() {
        short[] s = new short[16000 * 10];
        for (int i = 0; i < s.length; i++) s[i] = (short) (i % 1000);
        AudioEdit.Pcm p = new AudioEdit.Pcm(s, 16000);
        List<long[]> cuts = Arrays.asList(new long[]{2000, 3000}, new long[]{2500, 4000}, new long[]{8000, 9500});
        List<long[]> m = AudioEdit.mergeRanges(cuts, 10000);
        assertEquals(2, m.size());
        assertArrayEquals(new long[]{2000, 4000}, m.get(0));
        AudioEdit.Pcm out = AudioEdit.removeRanges(p, cuts);
        // 10 ث − 2 ث − 1.5 ث = 6.5 ث (ناقص تداخل 15 مل عند كل وصلة)
        assertTrue("الطول " + out.durationMs(), Math.abs(out.durationMs() - 6500) <= 40);
        assertEquals(10000, AudioEdit.removeRanges(p, Arrays.asList()).durationMs());
    }

    @Test public void transcriptEditRoundTrip() {
        List<Asr.Seg> segs = Arrays.asList(new Asr.Seg(0, 3200, "السلام عليكم"), new Asr.Seg(64000, 69500, "الحوالة وصلت"));
        String t = Transcripts.asText(segs);
        assertEquals("[00:00] السلام عليكم\n[01:04] الحوالة وصلت", t);
        List<Asr.Seg> back = Transcripts.fromText(t.replace("الحوالة وصلت", "الحوالة وصلت للمصرف") + "\nاليوم الصبح", segs);
        assertEquals(2, back.size());
        assertEquals(64000, back.get(1).t0);
        assertEquals("الحوالة وصلت للمصرف اليوم الصبح", back.get(1).text);
        assertEquals(64000, back.get(0).t1);
    }

    @Test public void asrChunksCutAtQuietMoment() {
        float[] a = new float[16000 * 70];
        for (int i = 0; i < a.length; i++) a[i] = 0.3f * (float) Math.sin(i * 0.05);
        // سكتة عند الثانية 28
        for (int i = 16000 * 28; i < 16000 * 28 + 4000; i++) a[i] = 0f;
        int n = Asr.cutPoint(a, 0, 16000 * 30);
        assertTrue("القطع عند " + n / 16000.0, n >= 16000 * 28 && n <= 16000 * 28 + 4000);
        assertTrue(Asr.quiet(new float[32000], 0, 32000));
        assertFalse(Asr.quiet(a, 0, 16000));
    }
}
