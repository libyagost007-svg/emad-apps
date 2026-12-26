package ly.emad.midad.clip;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PicShelfTest {
    static final long M = 60_000L, H = 3_600_000L, NOW = 1_800_000_000_000L;

    static List<String> ids(List<PicShelf.Entry> l) { String[] a = new String[l.size()]; for (int i = 0; i < a.length; i++) a[i] = l.get(i).id; return Arrays.asList(a); }

    @Test public void anHourByDefaultThenGone() {
        assertEquals(H, PicShelf.keepMs("1h"));
        assertEquals(H, PicShelf.keepMs("nonsense"));
        assertEquals(10 * M, PicShelf.keepMs("10m"));
        assertEquals(24 * H, PicShelf.keepMs("1d"));
        PicShelf.Sorted s = PicShelf.sort(Arrays.asList(new PicShelf.Entry("a", NOW - 20 * M), new PicShelf.Entry("b", NOW - 61 * M),
                new PicShelf.Entry("c", NOW - M)), NOW, H, null, null, null);
        assertEquals(Arrays.asList("c", "a"), ids(s.show));
        assertEquals(Arrays.asList("b"), ids(s.gone));
        assertEquals(40 * M, (long) s.left.get("a"));
    }

    @Test public void pinnedStaysUsedGoes() {
        PicShelf.Sorted s = PicShelf.sort(Arrays.asList(new PicShelf.Entry("old", NOW - 5 * H), new PicShelf.Entry("sent", NOW - M)),
                NOW, H, new HashSet<>(Collections.singletonList("old")), new HashSet<>(Collections.singletonList("sent")), null);
        assertEquals(Arrays.asList("old"), ids(s.show));
        assertEquals(Arrays.asList("sent"), ids(s.gone));
        assertTrue("a pinned picture has no time left shown", !s.left.containsKey("old"));
    }

    @Test public void clockSetBackCountsFromFirstSeen() {
        // a picture dated 3 hours ahead (the clock went back): it stays a full hour from now, then goes
        PicShelf.Sorted s = PicShelf.sort(Collections.singletonList(new PicShelf.Entry("f", NOW + 3 * H)), NOW, H, null, null, null);
        assertEquals(1, s.show.size());
        assertEquals(NOW, (long) s.seen.get("f"));
        Map<String, Long> seen = new HashMap<>(s.seen);
        PicShelf.Sorted later = PicShelf.sort(Collections.singletonList(new PicShelf.Entry("f", NOW + 3 * H)), NOW + 61 * M, H, null, null, seen);
        assertEquals(0, later.show.size());
    }

    @Test public void manyPicturesShowTheNewestThirty() {
        PicShelf.Entry[] e = new PicShelf.Entry[45];
        for (int i = 0; i < e.length; i++) e[i] = new PicShelf.Entry("p" + i, NOW - i * 1000L);
        PicShelf.Sorted s = PicShelf.sort(Arrays.asList(e), NOW, H, null, null, null);
        assertEquals(PicShelf.MAX, s.show.size());
        assertEquals("p0", s.show.get(0).id);
        assertEquals(15, s.gone.size());
    }

    @Test public void timeLeftInArabic() {
        assertEquals("تختفي بعد أقل من دقيقة", PicShelf.leftText(30_000));
        assertEquals("تختفي بعد دقيقة", PicShelf.leftText(M));
        assertEquals("تختفي بعد دقيقتين", PicShelf.leftText(2 * M));
        assertEquals("تختفي بعد 7 دقائق", PicShelf.leftText(7 * M));
        assertEquals("تختفي بعد 42 دقيقة", PicShelf.leftText(42 * M));
        assertEquals("تختفي بعد ساعة", PicShelf.leftText(60 * M));
        assertEquals("تختفي بعد ساعتين", PicShelf.leftText(90 * M));
        assertEquals("تختفي بعد 5 ساعات", PicShelf.leftText(5 * H));
        assertEquals("تختفي بعد 23 ساعة", PicShelf.leftText(23 * H - M));
    }
}
