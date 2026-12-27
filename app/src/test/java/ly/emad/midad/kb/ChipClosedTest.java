package ly.emad.midad.kb;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChipClosedTest {
    static final long NOW = 1_800_000_000_000L;

    /** His recording: × on the text, then × on the screenshot. Neither comes back; a newer copy does. */
    @Test public void closingOneNeverBringsBackTheOther() {
        long text = NOW - 60_000, shot = NOW - 30_000;
        long mark = ChipClosed.after(0, shot, NOW);           // the pill showed the newer one (the screenshot): × on it
        assertFalse("the screenshot stays out", ChipClosed.shows(shot, mark));
        assertFalse("the older text doesn't take its place", ChipClosed.shows(text, mark));
        assertTrue("a new copy shows", ChipClosed.shows(NOW + 1_000, mark));
    }

    @Test public void closingTheTextFirstAlsoKeepsTheOlderPictureOut() {
        long shot = NOW - 60_000, text = NOW - 30_000;
        long mark = ChipClosed.after(0, text, NOW);
        assertFalse(ChipClosed.shows(text, mark));
        assertFalse(ChipClosed.shows(shot, mark));
    }

    @Test public void theMarkNeverMovesBack() {
        long mark = ChipClosed.after(NOW - 1_000, NOW - 50_000, NOW);
        assertEquals(NOW - 1_000, mark);
    }

    @Test public void aClockSetBackDoesNotHideNewCopies() {
        long mark = NOW + 3_600_000;                         // closed at a time the clock has since gone back from
        assertEquals(0, ChipClosed.sane(mark, NOW));
        assertTrue("a copy made just before the keyboard opens still shows", ChipClosed.shows(NOW - 5_000, ChipClosed.sane(mark, NOW)));
        assertEquals("a mark a few seconds ahead stays", NOW + 5_000, ChipClosed.sane(NOW + 5_000, NOW));
        assertEquals("an item dated ahead counts as now", NOW, ChipClosed.after(0, NOW + 9_000_000, NOW));
    }
}
