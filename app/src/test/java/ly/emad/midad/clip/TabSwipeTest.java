package ly.emad.midad.clip;

import static org.junit.Assert.*;

import org.junit.Test;

/** 3.1.5: moving between «الحافظة» and «الجمل المستخدمة» by a sideways swipe. */
public class TabSwipeTest {
    static final float SLOP = 20, W = 1000, FLING = 400;

    @Test public void onlyAClearlySidewaysDragStarts() {
        assertFalse("a tap's jitter", TabSwipe.starts(15, 2, SLOP));
        assertTrue(TabSwipe.starts(40, 5, SLOP));
        assertFalse("a slanted scroll of the list", TabSwipe.starts(60, 40, SLOP));
        assertFalse("a vertical scroll", TabSwipe.starts(5, 80, SLOP));
        assertTrue(TabSwipe.starts(-40, -10, SLOP));
    }

    @Test public void theTabsReadRightToLeft() {
        assertEquals("finger to the right brings in the tab on the left", "phrases", TabSwipe.target("clip", 100));
        assertNull("no tab right of «الحافظة»", TabSwipe.target("clip", -100));
        assertEquals("clip", TabSwipe.target("phrases", -100));
        // 3.1.13: «الصور» to the left of «الجمل المستخدمة», the last one
        assertEquals("pics", TabSwipe.target("phrases", 100));
        assertEquals("phrases", TabSwipe.target("pics", -100));
        assertNull("no tab left of «الصور»", TabSwipe.target("pics", 100));
        assertNull(TabSwipe.target("clip", 0));
    }

    @Test public void thePageFollowsTheFingerOrStretchesALittle() {
        assertEquals(300, TabSwipe.follow(300, true, W), 0);
        assertEquals(W, TabSwipe.follow(1500, true, W), 0);
        assertEquals(50, TabSwipe.follow(200, false, W), 0);
        assertEquals(-120, TabSwipe.follow(-2000, false, W), 0);
    }

    @Test public void aLongDragOrAFlickTurnsTheShortOneSpringsBack() {
        assertTrue(TabSwipe.turns(350, 0, W, FLING, SLOP, true));
        assertFalse(TabSwipe.turns(200, 100, W, FLING, SLOP, true));
        assertTrue("a quick flick the same way", TabSwipe.turns(120, 900, W, FLING, SLOP, true));
        assertFalse("a flick back the other way", TabSwipe.turns(120, -900, W, FLING, SLOP, true));
        assertFalse("no tab on that side", TabSwipe.turns(900, 2000, W, FLING, SLOP, false));
    }
}
