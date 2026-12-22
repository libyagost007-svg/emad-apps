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
}
