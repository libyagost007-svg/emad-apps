package ly.emad.midad.clip;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The clipboard rules from his words: newest first, pinned in his order and kept forever, «آخر نسخ» above the pinned until
 *  pasted, the keep time, the max count overwriting the oldest, no duplicates, blanks ignored. */
public class ClipRulesTest {
    static final long H = ClipRules.HOUR, D = ClipRules.DAY;
    static final long KEEP7 = 7 * D;
    static final long T0 = 1_700_000_000_000L;

    static List<String> texts(List<ClipRules.Item> l) {
        List<String> out = new ArrayList<>();
        for (ClipRules.Item it : l) out.add(it.text);
        return out;
    }

    static ClipRules.Item item(ClipRules r, String text) {
        for (ClipRules.Item it : r.pinned) if (it.text.equals(text)) return it;
        for (ClipRules.Item it : r.items) if (it.text.equals(text)) return it;
        return null;
    }

    static List<String> display(ClipRules r, long now) { return texts(r.view(now, 50, KEEP7).all()); }

    @Test public void newestFirst() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.copied("c", T0 + 2, 50, KEEP7);
        assertEquals(Arrays.asList("c", "b", "a"), texts(r.items));
        assertEquals(Arrays.asList("c", "b", "a"), display(r, T0 + 3));
    }

    @Test public void blankIgnored() {
        ClipRules r = new ClipRules();
        assertNull(r.copied("", T0, 50, KEEP7));
        assertNull(r.copied("   \n\t ", T0, 50, KEEP7));
        assertNull(r.copied("\u00A0\u2007", T0, 50, KEEP7));
        assertNull(r.copied(null, T0, 50, KEEP7));
        assertTrue(r.items.isEmpty());
        assertNull(r.latest);
    }

    @Test public void latestIsNewestUntilPasted() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, KEEP7);
        ClipRules.Item b = r.copied("b", T0 + 1, 50, KEEP7);
        assertEquals(b.id, r.latest);
        ClipRules.View v = r.view(T0 + 2, 50, KEEP7);
        assertSame(b, v.latest);
        assertEquals(Arrays.asList("a"), texts(v.rest));
    }

    @Test public void latestShowsAbovePinned() {
        ClipRules r = new ClipRules();
        r.copied("p1", T0, 50, KEEP7);
        r.pin(item(r, "p1").id);
        r.copied("p2", T0 + 1, 50, KEEP7);
        r.pin(item(r, "p2").id);
        r.copied("old", T0 + 2, 50, KEEP7);
        r.copied("new", T0 + 3, 50, KEEP7);
        ClipRules.View v = r.view(T0 + 4, 50, KEEP7);
        assertEquals("new", v.latest.text);
        assertEquals(Arrays.asList("p2", "p1"), texts(v.pinned));
        assertEquals(Arrays.asList("old"), texts(v.rest));
        assertEquals(Arrays.asList("new", "p2", "p1", "old"), texts(v.all()));
    }

    @Test public void pastedLatestDropsIntoItsPlace() {
        ClipRules r = new ClipRules();
        r.copied("p", T0, 50, KEEP7);
        r.pin(item(r, "p").id);
        r.copied("old", T0 + 1, 50, KEEP7);
        r.copied("new", T0 + 2, 50, KEEP7);
        r.pasted(null);                       // the paste key / system paste = the newest copy
        assertNull(r.latest);
        ClipRules.View v = r.view(T0 + 3, 50, KEEP7);
        assertNull(v.latest);
        assertEquals(Arrays.asList("p"), texts(v.pinned));
        assertEquals(Arrays.asList("new", "old"), texts(v.rest));
        assertEquals(Arrays.asList("p", "new", "old"), texts(v.all()));
    }

    @Test public void pastedById() {
        ClipRules r = new ClipRules();
        ClipRules.Item a = r.copied("a", T0, 50, KEEP7);
        ClipRules.Item b = r.copied("b", T0 + 1, 50, KEEP7);
        r.pasted(a.id);                       // pasting an older item from the panel leaves the «آخر نسخ» alone
        assertEquals(b.id, r.latest);
        r.pasted(b.id);
        assertNull(r.latest);
        r.pasted(null);                       // nothing to do
        assertNull(r.latest);
    }

    @Test public void copyAgainMovesToTopNoDuplicate() {
        ClipRules r = new ClipRules();
        ClipRules.Item a = r.copied("a", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.pasted(null);
        ClipRules.Item again = r.copied("a", T0 + 5, 50, KEEP7);
        assertSame(a, again);
        assertEquals(Arrays.asList("a", "b"), texts(r.items));
        assertEquals(a.id, r.latest);
        assertEquals(T0 + 5, a.time);
        assertEquals(2, r.items.size());
    }

    @Test public void copyPinnedTextAgainStaysPinnedAndIsLatest() {
        ClipRules r = new ClipRules();
        r.copied("x", T0, 50, KEEP7);
        r.copied("y", T0 + 1, 50, KEEP7);
        r.pin(item(r, "x").id);
        r.pin(item(r, "y").id);               // pinned order: y, x
        r.copied("x", T0 + 10, 50, KEEP7);
        assertEquals(Arrays.asList("y", "x"), texts(r.pinned));
        assertTrue(r.items.isEmpty());
        ClipRules.View v = r.view(T0 + 11, 50, KEEP7);
        assertEquals("x", v.latest.text);
        assertTrue(v.latest.pinned);
        assertEquals(Arrays.asList("y"), texts(v.pinned));        // not shown twice
        r.pasted(null);
        v = r.view(T0 + 12, 50, KEEP7);
        assertNull(v.latest);
        assertEquals(Arrays.asList("y", "x"), texts(v.pinned));   // back in its pinned place
    }

    @Test public void maxOverwritesOldestUnpinned() {
        ClipRules r = new ClipRules();
        for (int i = 1; i <= 10; i++) r.copied("t" + i, T0 + i, 10, KEEP7);
        assertEquals(10, r.items.size());
        r.copied("t11", T0 + 11, 10, KEEP7);
        assertEquals(10, r.items.size());
        assertNull(item(r, "t1"));            // the oldest was overwritten
        assertEquals("t11", r.items.get(0).text);
        assertEquals("t2", r.items.get(9).text);
    }

    @Test public void maxNeverTouchesPinned() {
        ClipRules r = new ClipRules();
        r.copied("keep me", T0, 10, KEEP7);
        r.pin(item(r, "keep me").id);
        for (int i = 1; i <= 30; i++) r.copied("t" + i, T0 + i, 10, KEEP7);
        assertEquals(1, r.pinned.size());
        assertEquals("keep me", r.pinned.get(0).text);
        assertEquals(10, r.items.size());
        assertEquals("t21", r.items.get(9).text);
    }

    @Test public void keepRemovesOldUnpinnedOnly() {
        ClipRules r = new ClipRules();
        r.copied("pinned old", T0, 50, H);
        r.pin(item(r, "pinned old").id);
        r.copied("old", T0, 50, H);
        r.copied("fresh", T0 + 50 * 60_000L, 50, H);
        boolean ch = r.prune(T0 + H + 1, 50, H);
        assertTrue(ch);
        assertNull(item(r, "old"));
        assertNotNull(item(r, "fresh"));
        assertNotNull(item(r, "pinned old"));  // pinned never expire
        assertFalse(r.prune(T0 + H + 2, 50, H));
    }

    @Test public void keepForever() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, Long.MAX_VALUE);
        assertFalse(r.prune(T0 + 3650 * D, 50, Long.MAX_VALUE));
        assertEquals(1, r.items.size());
        assertEquals(Long.MAX_VALUE, ClipRules.keepMs("forever"));
    }

    @Test public void keepValues() {
        assertEquals(H, ClipRules.keepMs("1h"));
        assertEquals(D, ClipRules.keepMs("1d"));
        assertEquals(3 * D, ClipRules.keepMs("3d"));
        assertEquals(7 * D, ClipRules.keepMs("7d"));
        assertEquals(30 * D, ClipRules.keepMs("30d"));
        assertEquals(7 * D, ClipRules.keepMs("junk"));
        assertEquals(7 * D, ClipRules.keepMs(null));
        assertEquals(10, ClipRules.clampMax(3));
        assertEquals(200, ClipRules.clampMax(999));
        assertEquals(50, ClipRules.clampMax(50));
    }

    @Test public void expiredLatestLosesStatus() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, H);
        r.prune(T0 + 2 * H, 50, H);
        assertNull(r.latest);
        assertTrue(r.items.isEmpty());
    }

    @Test public void viewFiltersWithoutDeleting() {
        // the live test keyboard shows unsaved keep/max values: nothing real is deleted
        ClipRules r = new ClipRules();
        for (int i = 1; i <= 20; i++) r.copied("t" + i, T0 + i * H, 50, KEEP7);
        ClipRules.View v = r.view(T0 + 21 * H, 10, KEEP7);
        assertEquals(1 + 9, v.all().size());
        assertEquals("t20", v.latest.text);
        assertEquals(20, r.items.size());
        v = r.view(T0 + 21 * H, 50, 3 * H);  // only the last 3 hours
        assertEquals(Arrays.asList("t20", "t19", "t18"), texts(v.all()));
        assertEquals(20, r.items.size());
    }

    @Test public void pinPutsOnTopOfPinnedAndEndsLatest() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.pin(item(r, "a").id);
        assertTrue(r.pin(item(r, "b").id));
        assertEquals(Arrays.asList("b", "a"), texts(r.pinned));
        assertNull(r.latest);                // b was the «آخر نسخ»; pinning it ends that
        assertTrue(r.items.isEmpty());
        assertFalse(r.pin("nope"));
        assertFalse(r.pin(item(r, "a").id)); // already pinned
    }

    @Test public void unpinGoesToTopOfCopies() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, H);
        r.pin(item(r, "a").id);
        r.copied("b", T0 + 10, 50, H);
        // a is far older than the keep time; unpinning must not make it vanish at once
        assertTrue(r.unpin(item(r, "a").id, T0 + 5 * H, 50, H));
        assertEquals(Arrays.asList("a"), texts(r.items));   // b expired, a counted from now
        assertTrue(r.pinned.isEmpty());
        assertFalse(item(r, "a").pinned);
        assertFalse(r.unpin("nope", T0, 50, H));
    }

    @Test public void deleteAnything() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.pin(item(r, "a").id);
        assertTrue(r.delete(item(r, "a").id));
        assertTrue(r.pinned.isEmpty());
        String b = item(r, "b").id;
        assertEquals(b, r.latest);
        assertTrue(r.delete(b));
        assertNull(r.latest);
        assertFalse(r.delete(b));
        assertFalse(r.delete(null));
    }

    @Test public void reorderPinned() {
        ClipRules r = new ClipRules();
        for (String s : new String[]{"1", "2", "3", "4"}) { r.copied(s, T0, 50, KEEP7); r.pin(item(r, s).id); }
        assertEquals(Arrays.asList("4", "3", "2", "1"), texts(r.pinned));
        assertTrue(r.movePinned(0, 3));
        assertEquals(Arrays.asList("3", "2", "1", "4"), texts(r.pinned));
        assertTrue(r.movePinned(2, 0));
        assertEquals(Arrays.asList("1", "3", "2", "4"), texts(r.pinned));
        assertFalse(r.movePinned(-1, 0));
        assertFalse(r.movePinned(0, 4));
        assertTrue(r.movePinned(1, 1));
        // the order survives new copies and the limits
        for (int i = 0; i < 30; i++) r.copied("n" + i, T0 + i, 10, KEEP7);
        r.prune(T0 + 100 * D, 10, KEEP7);
        assertEquals(Arrays.asList("1", "3", "2", "4"), texts(r.pinned));
    }

    @Test public void orderPinnedKeepsUnlistedPlace() {
        ClipRules r = new ClipRules();
        for (String s : new String[]{"a", "b", "c", "d"}) { r.copied(s, T0, 50, KEEP7); r.pin(item(r, s).id); }
        // pinned: d c b a ; "b" is the «آخر نسخ» card, so the panel lists only d c a
        r.copied("b", T0 + 1, 50, KEEP7);
        ClipRules.View v = r.view(T0 + 2, 50, KEEP7);
        assertEquals(Arrays.asList("d", "c", "a"), texts(v.pinned));
        r.orderPinned(Arrays.asList(item(r, "a").id, item(r, "d").id, item(r, "c").id));
        assertEquals(Arrays.asList("a", "d", "b", "c"), texts(r.pinned));
        // unknown ids are ignored
        r.orderPinned(Arrays.asList("zz", item(r, "c").id, item(r, "a").id));
        assertEquals(Arrays.asList("c", "d", "b", "a"), texts(r.pinned));
    }

    @Test public void jsonRoundTrip() {
        ClipRules r = new ClipRules();
        r.copied("سطر\nثاني\t«مع» رموز \"\\", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.pin(item(r, "b").id);
        r.copied("c", T0 + 2, 50, KEEP7);
        ClipRules back = ClipRules.fromJson(r.toJson());
        assertEquals(texts(r.items), texts(back.items));
        assertEquals(texts(r.pinned), texts(back.pinned));
        assertEquals(r.latest, back.latest);
        assertTrue(back.pinned.get(0).pinned);
        assertFalse(back.items.get(0).pinned);
        assertEquals(T0 + 2, back.items.get(0).time);
        // new ids after loading never clash with the old ones
        ClipRules.Item n = back.copied("d", T0 + 3, 50, KEEP7);
        for (ClipRules.Item it : r.items) assertFalse(it.id.equals(n.id));
        for (ClipRules.Item it : r.pinned) assertFalse(it.id.equals(n.id));
    }

    @Test public void brokenJsonIsEmpty() {
        assertTrue(ClipRules.fromJson("{oops").items.isEmpty());
        assertTrue(ClipRules.fromJson(null).items.isEmpty());
        assertTrue(ClipRules.fromJson("").pinned.isEmpty());
        ClipRules r = ClipRules.fromJson("{\"latest\":\"missing\",\"items\":[{\"id\":\"a\",\"t\":\"x\",\"at\":5},{\"id\":\"a\",\"t\":\"y\",\"at\":6},"
                + "{\"id\":\"b\",\"t\":\"x\",\"at\":7},{\"id\":\"c\",\"t\":\"  \",\"at\":8},{\"id\":\"d\",\"t\":\"z\",\"at\":9}]}");
        assertNull(r.latest);                                   // unknown id
        assertEquals(Arrays.asList("z", "x"), texts(r.items));   // duplicates and blanks dropped, newest first
    }

    @Test public void conflictSequence() {
        // a long mixed run: invariants always hold
        ClipRules r = new ClipRules();
        long t = T0;
        java.util.Random rnd = new java.util.Random(7);
        for (int step = 0; step < 3000; step++) {
            t += rnd.nextInt(3) * 600_000L;
            int op = rnd.nextInt(10);
            List<ClipRules.Item> all = new ArrayList<>(r.items);
            all.addAll(r.pinned);
            String someId = all.isEmpty() ? null : all.get(rnd.nextInt(all.size())).id;
            if (op < 5) r.copied("w" + rnd.nextInt(40), t, 10, 6 * H);
            else if (op == 5 && someId != null) r.pin(someId);
            else if (op == 6 && someId != null) r.unpin(someId, t, 10, 6 * H);
            else if (op == 7 && someId != null) r.delete(someId);
            else if (op == 8) r.pasted(rnd.nextBoolean() ? null : someId);
            else if (r.pinned.size() > 1) r.movePinned(rnd.nextInt(r.pinned.size()), rnd.nextInt(r.pinned.size()));
            r.prune(t, 10, 6 * H);
            assertTrue(r.items.size() <= 10);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (ClipRules.Item it : r.items) { assertFalse(it.pinned); assertTrue(seen.add(it.text)); assertTrue(t - it.time <= 6 * H); }
            for (ClipRules.Item it : r.pinned) { assertTrue(it.pinned); assertTrue(seen.add(it.text)); }
            for (int i = 1; i < r.items.size(); i++) assertTrue(r.items.get(i - 1).time >= r.items.get(i).time);
            if (r.latest != null) assertNotNull(r.byId(r.latest));
            ClipRules.View v = r.view(t, 10, 6 * H);
            assertEquals(r.items.size() + r.pinned.size(), v.all().size());
        }
    }

    @Test public void dragReachesTheEnds() {
        float[] two = {100, 264};
        assertEquals(0, ClipRules.dragTarget(two, 1, 100));   // clamped exactly on the first row: swap
        assertEquals(1, ClipRules.dragTarget(two, 0, 264));   // and down to the last
        assertEquals(1, ClipRules.dragTarget(two, 1, 200));   // not far enough: stays
        float[] three = {100, 264, 428};
        assertEquals(1, ClipRules.dragTarget(three, 0, 300)); // past the middle one
        assertEquals(2, ClipRules.dragTarget(three, 0, 428));
        assertEquals(0, ClipRules.dragTarget(three, 2, 100));
        assertEquals(1, ClipRules.dragTarget(three, 2, 250));
    }

    @Test public void trashKeepsOnlyThePinned() {
        ClipRules r = new ClipRules();
        r.copied("a", T0, 50, KEEP7);
        r.copied("b", T0 + 1, 50, KEEP7);
        r.copied("c", T0 + 2, 50, KEEP7);
        ClipRules.Item b = null;
        for (ClipRules.Item it : r.items) if (it.text.equals("b")) b = it;
        r.pin(b.id);
        assertTrue(r.clearUnpinned());
        assertEquals(java.util.Collections.singletonList("b"), display(r, T0 + 3));
        assertFalse(r.clearUnpinned());
    }
}
