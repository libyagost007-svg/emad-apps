package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Touch rules: taps, fast two-finger typing, long-press lists and commands, delete repeat, shift, space swipe and lens,
 *  and the conflicts between them. */
public class GesturesTest {
    // keys: 0 a, 1 b, 2 delete, 3 shift, 4 space (wide), 5 ?123 (long cmd), 6 d (own list)
    static final float[][] R = {
            {0, 0, 100, 100}, {100, 0, 200, 100}, {200, 0, 300, 100}, {300, 0, 400, 100},
            {0, 100, 100, 200}, {100, 100, 300, 200}, {300, 100, 400, 200}};
    // index → key in R order: a, b, delete, d, shift, space, ?123
    static final String[] CMD = {null, null, Cmd.DELETE, null, Cmd.SHIFT, Cmd.SPACE, Cmd.SYMBOLS};
    static final int A = 0, B = 1, DEL = 2, D = 3, SHIFT = 4, SPACE = 5, SYM = 6;

    final List<String> ev = new ArrayList<>();
    final List<Object[]> tasks = new ArrayList<>(); // {due, runnable}
    long now;
    boolean deleteHasList;
    Gestures g;

    final Gestures.Keys keys = new Gestures.Keys() {
        public int keyAt(float x, float y) { return KbGeom.nearest(R, x, y); }
        public boolean contains(int k, float x, float y) { float[] r = R[k]; return x >= r[0] && x < r[2] && y >= r[1] && y < r[3]; }
        public String cmd(int k) { return CMD[k]; }
        public boolean hasLongCmd(int k) { return k == SYM; }
        public boolean hasOwnList(int k) { return k == D || (k == DEL && deleteHasList); }
        public float rowTop(int k) { return R[k][1]; }
    };

    final Gestures.Out out = new Gestures.Out() {
        public void press(int k) { ev.add("press " + k); }
        public void release(int k) { }
        public void tap(int k) { ev.add("tap " + k); }
        public void command(int k, String c) { ev.add("cmd " + c); }
        public void longCmd(int k) { ev.add("long " + k); }
        public boolean openPopup(int k) { if (k == D || (k == DEL && deleteHasList)) { ev.add("popup " + k); return true; } return false; }
        public void trackPopup(float x, float y) { ev.add("track " + Math.round(x)); }
        public void closePopup(boolean commit) { ev.add(commit ? "choose" : "dismiss"); }
        public void swipe(int dir) { ev.add("swipe " + dir); }
        public void lensStart() { ev.add("lens"); }
        public void lensMove(int s, boolean w) { ev.add("move " + s + (w ? " w" : "")); }
        public void lensEnd() { ev.add("lensEnd"); }
        public void changed() { }
    };

    final Gestures.Timer timer = new Gestures.Timer() {
        public Object post(Runnable r, long ms) { Object[] t = {now + ms, r}; tasks.add(t); return t; }
        public void cancel(Object t) { tasks.remove(t); }
    };

    void advance(long ms) {
        long end = now + ms;
        while (true) {
            Object[] next = null;
            for (Object[] t : tasks) if ((Long) t[0] <= end && (next == null || (Long) t[0] < (Long) next[0])) next = t;
            if (next == null) break;
            tasks.remove(next);
            now = (Long) next[0];
            ((Runnable) next[1]).run();
        }
        now = end;
    }

    @Before public void setUp() {
        g = new Gestures(keys, out, timer);
        g.longMs = 350;
        g.unitW = 100;
    }

    List<String> only(String prefix) {
        List<String> l = new ArrayList<>();
        for (String e : ev) if (!e.startsWith("press") && !e.startsWith("track") && (prefix == null || e.startsWith(prefix))) l.add(e);
        return l;
    }

    void tap(int id, float x, float y) { g.firstDown(); g.down(id, x, y); advance(50); g.up(id, x, y); g.allUp(); }

    @Test public void tapTypesOnRelease() {
        g.firstDown();
        g.down(0, 50, 50);
        assertEquals(Arrays.asList(), only(null));
        g.up(0, 50, 50);
        assertEquals(Arrays.asList("tap 0"), only(null));
    }

    @Test public void fastTwoFingerTypingKeepsOrderAndLosesNothing() {
        g.firstDown();
        g.down(0, 50, 50);        // a
        g.down(1, 150, 50);       // b while a is still down: a is typed now
        assertEquals(Arrays.asList("tap 0"), only(null));
        g.up(0, 50, 50);          // a's release types nothing more
        g.up(1, 150, 50);
        assertEquals(Arrays.asList("tap 0", "tap 1"), only(null));
        advance(1000);            // no long press fires for a key that was already typed
        assertEquals(Arrays.asList("tap 0", "tap 1"), only(null));
    }

    @Test public void slidingMovesThePress() {
        g.firstDown();
        g.down(0, 50, 50);
        g.move(0, 150, 50);
        g.up(0, 150, 50);
        assertEquals(Arrays.asList("tap 1"), only(null));
    }

    @Test public void holdWithoutListStillTypes() {
        g.firstDown();
        g.down(0, 50, 50);
        advance(800);
        g.up(0, 50, 50);
        assertEquals(Arrays.asList("tap 0"), only(null));
    }

    @Test public void longPressListSlideAndRelease() {
        g.firstDown();
        g.down(0, 350, 50);       // d (own list)
        advance(349);
        assertEquals(Arrays.asList(), only(null));
        advance(1);
        assertEquals(Arrays.asList("popup 3"), only(null));
        g.move(0, 380, 20);
        assertTrue(ev.contains("track 380"));
        g.up(0, 380, 20);
        assertEquals(Arrays.asList("popup 3", "choose"), only(null)); // the choice is typed, not the key
    }

    @Test public void aQuickTapIsATapEvenWhenTheLongPressTimerRanLate() {
        // 3.1.13 round: a busy frame let the long-press timer run before the finger's lift was handled; the lift's own time
        // (60 ms after the down) shows it was a tap, so the letter is typed, not the list's first choice
        g.firstDown();
        g.evTime = 1000;
        g.down(0, 350, 50);
        advance(400);
        assertEquals(Arrays.asList("popup 3"), only(null));
        g.evTime = 1060;
        g.up(0, 350, 50);
        assertEquals(Arrays.asList("popup 3", "dismiss", "tap 3"), only(null));
    }

    @Test public void otherFingersIgnoredWhileListOpen() {
        g.firstDown();
        g.down(0, 350, 50);
        advance(350);
        g.down(1, 50, 50);        // ignored
        g.up(1, 50, 50);
        g.up(0, 350, 50);
        assertEquals(Arrays.asList("popup 3", "choose"), only(null));
    }

    @Test public void longPressCommandRunsInsteadOfTap() {
        g.firstDown();
        g.down(0, 350, 150);      // ?123 with long cmd (numpad)
        advance(350);
        g.up(0, 350, 150);
        assertEquals(Arrays.asList("long 6"), only(null));
        ev.clear();
        tap(0, 350, 150);
        assertEquals(Arrays.asList("tap 6"), only(null));
    }

    @Test public void deleteActsOnDownAndRepeats() {
        g.firstDown();
        g.down(0, 250, 50);
        assertEquals(1, only("cmd").size());
        advance(349);
        assertEquals(1, only("cmd").size());
        advance(1);
        assertEquals(2, only("cmd").size());
        advance(100);
        assertEquals(4, only("cmd").size());
        g.up(0, 250, 50);
        advance(1000);
        assertEquals(4, only("cmd").size());
        assertEquals(0, only("tap").size());
    }

    @Test public void deleteRepeatStopsWhenAnotherKeyIsPressed() {
        g.firstDown();
        g.down(0, 250, 50);
        advance(400);
        int n = only("cmd").size();
        g.down(1, 50, 50);
        advance(500);
        assertEquals(n, only("cmd").size());
        g.up(1, 50, 50);
        g.up(0, 250, 50);
        assertEquals(Arrays.asList("tap 0"), only("tap"));
    }

    @Test public void deleteWithItsOwnListIsANormalKey() {
        deleteHasList = true;
        g.firstDown();
        g.down(0, 250, 50);
        assertEquals(0, only("cmd").size());
        g.up(0, 250, 50);
        assertEquals(Arrays.asList("tap 2"), only(null));
    }

    @Test public void shiftActsOnDown() {
        g.firstDown();
        g.down(0, 50, 150);
        assertEquals(Arrays.asList("cmd k:shift"), only(null));
        advance(1000);
        g.up(0, 50, 150);
        assertEquals(Arrays.asList("cmd k:shift"), only(null));
    }

    @Test public void shiftHeldThenLetter() {
        g.firstDown();
        g.down(0, 50, 150);
        g.down(1, 50, 50);
        g.up(1, 50, 50);
        g.up(0, 50, 150);
        assertEquals(Arrays.asList("cmd k:shift", "tap 0"), only(null));
    }

    @Test public void spaceTap() {
        tap(0, 200, 150);
        assertEquals(Arrays.asList("tap 5"), only(null));
    }

    @Test public void spaceSwipeSwitchesLanguageAndTypesNothing() {
        g.firstDown();
        g.down(0, 150, 150);
        g.move(0, 260, 150);      // 110 < 120: not yet
        assertEquals(Arrays.asList(), only(null));
        g.move(0, 271, 150);      // 121 > 1.2 key widths
        assertEquals(Arrays.asList("swipe 1"), only(null));
        advance(1000);            // no lens after a swipe
        g.move(0, 100, 150);      // no second swipe in the same touch
        g.up(0, 100, 150);
        assertEquals(Arrays.asList("swipe 1"), only(null));
    }

    @Test public void flickWithNoMoveEventsStillSwitches() {
        g.firstDown();
        g.down(0, 150, 150);
        g.up(0, 290, 150);        // the move events were batched away: only down and up arrived
        assertEquals(Arrays.asList("swipe 1"), only(null));
    }

    @Test public void swipeLeft() {
        g.firstDown();
        g.down(0, 250, 150);
        g.move(0, 120, 150);
        g.up(0, 120, 150);
        assertEquals(Arrays.asList("swipe -1"), only(null));
    }

    @Test public void swipeOffMeansNoSwitchAndNoSpace() {
        g.swipeOn = false;
        g.firstDown();
        g.down(0, 150, 150);
        g.move(0, 280, 150);
        g.up(0, 280, 150);
        assertEquals(Arrays.asList(), only(null));
    }

    @Test public void aLensWhoseFingerUpNeverCameEndsOnTheNextTouch() {
        g.firstDown();
        g.down(0, 150, 150);
        advance(350);
        assertEquals(Arrays.asList("lens"), only(null));
        // the finger's up never reached the keyboard; the next touch starts a new gesture
        g.firstDown();
        assertEquals(Arrays.asList("lens", "lensEnd"), only(null));
        g.down(0, 150, 150);
        advance(350);
        g.move(0, 250, 150);
        g.up(0, 250, 150);
        g.allUp();
        assertEquals(Arrays.asList("lens", "lensEnd", "lens", "move 2", "lensEnd"), only(null));
    }

    @Test public void lensMovesByCharsThenWordsAndTypesNothing() {
        g.firstDown();
        g.down(0, 150, 150);
        g.move(0, 160, 150);      // small jitter before the hold
        advance(350);
        assertEquals(Arrays.asList("lens"), only(null));
        g.move(0, 194, 150);      // +34 from the lens start (160): less than half a key, nothing yet
        g.move(0, 211, 150);      // +51: one letter (half a key = 50, always the same distance)
        g.move(0, 262, 150);      // +102: two letters
        g.move(0, 100, 150);      // -60: back to -1
        assertEquals(Arrays.asList("lens", "move 1", "move 1", "move -3"), only(null));
        g.move(0, 100, 80);       // finger above the space row: word steps, counted from here
        g.move(0, 201, 80);       // +101: one word
        g.move(0, 0, 80);         // -100: one word back... -1 total
        g.up(0, 0, 80);
        assertEquals(Arrays.asList("lens", "move 1", "move 1", "move -3", "move 1 w", "move -2 w", "lensEnd"), only(null));
    }

    /** 3.1.12 his words «هي سريعة تسبب ف لخبطة»: calm = three quarters of a key per letter, whatever the text's length;
     *  a quick flick moves one word per move; resting at the bar's end goes letter by letter, then word by word. */
    @Test public void calmLensStepsSlowlyAndFlicksByWords() {
        Gestures sg = lensOnSpaceBar(120, 80);
        sg.lensSpeed = "calm";
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.move(0, 274, 150);     // +74: less than three quarters of a key, nothing yet (fast would have moved ~74 letters)
        assertEquals(0, moved(only(null)));
        sg.move(0, 276, 150);     // +76: one letter
        assertEquals(1, moved(only(null)));
        // a quick flick: 152 px in 4 ms is one word, not a run of letters (both points inside the bar's ends)
        sg.evTime = 1000;
        sg.move(0, 276, 150);
        sg.evTime = 1004;
        sg.move(0, 124, 150);
        List<String> l = only(null);
        assertEquals("move -1 w", l.get(l.size() - 1));
        sg.up(0, 160, 150);
    }

    @Test public void twoEventsCloseTogetherAreNoFlick() {
        // 3.1.12 round: a slow slide moved a whole word; Android sent two events a few ms apart and the speed between them
        // read as a flick. Speed is now read over 40 ms at least.
        Gestures sg = lensOnSpaceBar(120, 80);
        sg.lensSpeed = "calm";
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.evTime = 1000; sg.move(0, 200, 150);
        sg.evTime = 1070; sg.move(0, 168, 150);
        sg.evTime = 1140; sg.move(0, 136, 150);
        sg.evTime = 1142; sg.move(0, 124, 150);   // 12 px in 2 ms
        List<String> l = only(null);
        assertFalse("no word moves on a slow slide: " + l, l.stream().anyMatch(e -> e.endsWith(" w")));
        assertTrue("it moved letters: " + l, l.contains("move -1"));
        sg.up(0, 124, 150);
    }

    @Test public void calmLensAtTheEdgeGoesOnToWords() {
        Gestures sg = lensOnSpaceBar(120, 80);
        sg.lensSpeed = "calm";
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.move(0, 295, 150);     // the bar's right end
        advance(Gestures.CALM_EDGE_MS * (Gestures.EDGE_WORDS_AFTER + 3) + 5);
        List<String> l = only(null);
        long letters = l.stream().filter("move 1"::equals).count(), words = l.stream().filter("move 1 w"::equals).count();
        assertTrue("letters first, then words: " + l, letters >= Gestures.EDGE_WORDS_AFTER && words >= 2);
        sg.up(0, 295, 150);
    }

    @Test public void lensKeepsMovingWhileTheFingerRestsAtAnEdge() {
        g.width = 1000;
        g.firstDown();
        g.down(0, 150, 150);
        advance(350);
        g.move(0, 980, 150);      // to the right edge (within half a key): steps every EDGE_MS while it stays
        advance(Gestures.EDGE_MS * 3 + 5);
        List<String> l = only(null);
        assertEquals("lens", l.get(0));
        long edgeMoves = l.stream().filter("move 1"::equals).count();
        assertTrue("moves at the edge: " + l, edgeMoves >= 3);
        // back from the edge: no jump, carries on from where the finger is
        g.move(0, 900, 150);
        int before = only(null).size();
        advance(Gestures.EDGE_MS * 3);
        assertEquals("no more edge moves once off the edge", before, only(null).size());
        g.move(0, 849, 150);      // -51: one letter back
        assertEquals("move -1", only(null).get(only(null).size() - 1));
        g.up(0, 849, 150);
        assertEquals("lensEnd", only(null).get(only(null).size() - 1));
    }

    /** 3.1.2 his words «نبيه يعتمد علي زر مسافة ويمشي يمين ويسار من بداية لنهاية»: the space bar's width holds the text. */
    Gestures lensOnSpaceBar(int roomRight, int roomLeft) {
        Gestures.Keys sk = new Gestures.Keys() {
            public int keyAt(float x, float y) { return keys.keyAt(x, y); }
            public boolean contains(int k, float x, float y) { return keys.contains(k, x, y); }
            public String cmd(int k) { return keys.cmd(k); }
            public boolean hasLongCmd(int k) { return keys.hasLongCmd(k); }
            public boolean hasOwnList(int k) { return keys.hasOwnList(k); }
            public float rowTop(int k) { return keys.rowTop(k); }
            public float[] span(int k) { return new float[]{R[k][0], R[k][2]}; }
        };
        Gestures.Out so = new Gestures.Out() {
            public void press(int k) { out.press(k); }
            public void release(int k) { }
            public void tap(int k) { out.tap(k); }
            public void command(int k, String c) { out.command(k, c); }
            public void longCmd(int k) { out.longCmd(k); }
            public boolean openPopup(int k) { return out.openPopup(k); }
            public void trackPopup(float x, float y) { }
            public void closePopup(boolean commit) { }
            public void swipe(int dir) { out.swipe(dir); }
            public void lensStart() { out.lensStart(); }
            public void lensMove(int st, boolean w) { out.lensMove(st, w); }
            public void lensEnd() { out.lensEnd(); }
            public int lensRoom(int dir) { return dir > 0 ? roomRight : roomLeft; }
            public void changed() { }
        };
        Gestures sg = new Gestures(sk, so, timer);
        sg.longMs = 350;
        sg.unitW = 100;
        sg.width = 400;
        return sg;
    }

    static int moved(List<String> l) {
        int n = 0;
        for (String e : l) if (e.startsWith("move ") && !e.endsWith(" w")) n += Integer.parseInt(e.substring(5));
        return n;
    }

    @Test public void lensCrossesALongTextWithinTheSpaceBar() {
        Gestures sg = lensOnSpaceBar(120, 80);   // space bar 100..300 (two keys); 120 letters right, 80 left
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.move(0, 279, 150);     // just short of the bar's right end: almost all 120
        int r = moved(only(null));
        assertTrue("right part of the bar covers the text on the right: " + r, r >= 118 && r <= 120);
        sg.move(0, 290, 150);     // the bar's right end: keeps stepping while held
        advance(Gestures.EDGE_MS * 3 + 5);
        assertTrue("held at the end it goes on: " + moved(only(null)), moved(only(null)) >= r + 3);
        sg.up(0, 290, 150);
        assertEquals("lensEnd", only(null).get(only(null).size() - 1));
    }

    @Test public void lensReachesTheStartFromTheMiddleOfTheBar() {
        Gestures sg = lensOnSpaceBar(0, 80);
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.move(0, 121, 150);     // left part of the bar (to 120): all 80
        int l = moved(only(null));
        assertTrue("left part covers the 80 on the left: " + l, l <= -78 && l >= -80);
        sg.up(0, 121, 150);
    }

    @Test public void lensKeepsFineStepsForAShortText() {
        Gestures sg = lensOnSpaceBar(3, 3);
        sg.firstDown();
        sg.down(0, 200, 150);
        advance(350);
        sg.move(0, 251, 150);     // half a key = one letter, as before
        assertEquals(1, moved(only(null)));
        sg.up(0, 251, 150);
    }

    @Test public void lensHoldAtTheBarsEndDoesNotJumpBeforeTheFingerMoves() {
        Gestures sg = lensOnSpaceBar(50, 0);
        sg.firstDown();
        sg.down(0, 295, 150);     // held right at the bar's end
        advance(350);
        advance(Gestures.EDGE_MS * 3);
        assertEquals("no moves until the finger moves", 0, moved(only(null)));
        sg.up(0, 295, 150);
    }

    @Test public void busyPhoneQuickSwipeIsNotTakenForAHold() {
        // the hold timer fires late (a busy frame); the swipe's moves, queued behind it, happened at 40 and 80 ms
        g.clock = () -> now + 50; // the timer runs 50 ms late
        g.evTime = 0;
        g.firstDown();
        g.down(0, 150, 150);
        advance(355);             // it waits a frame for the queued moves instead of opening the lens
        g.evTime = 40;
        g.move(0, 230, 150);
        g.evTime = 80;
        g.move(0, 290, 150);
        advance(200);
        g.up(0, 290, 150);
        List<String> e = only(null);
        assertEquals(e.toString(), Arrays.asList("swipe 1"), e);
    }

    @Test public void moveTimedAfterTheHoldStillOpensTheLens() {
        // the timer is late but the finger really was still for long_ms: its first move (at 500 ms) opens the lens
        g.clock = () -> now;
        g.evTime = 0;
        g.firstDown();
        g.down(0, 150, 150);
        g.evTime = 500;
        g.move(0, 290, 150);
        g.up(0, 290, 150);
        List<String> e = only(null);
        assertFalse(e.toString(), e.contains("swipe 1"));
        assertEquals("lens", e.get(0));
        assertEquals("lensEnd", e.get(e.size() - 1));
    }

    @Test public void lensBeatsSwipeAfterTheHold() {
        g.firstDown();
        g.down(0, 150, 150);
        advance(350);
        g.move(0, 290, 150);      // a long slide after the hold moves the cursor, never switches language
        g.up(0, 290, 150);
        List<String> e = only(null);
        assertFalse(e.toString(), e.contains("swipe 1"));
        assertEquals("lens", e.get(0));
        assertEquals("lensEnd", e.get(e.size() - 1));
        assertFalse(e.contains("tap 5"));
    }

    @Test public void lensOffHoldTypesSpace() {
        g.lensOn = false;
        g.firstDown();
        g.down(0, 150, 150);
        advance(600);
        g.up(0, 150, 150);
        assertEquals(Arrays.asList("tap 5"), only(null));
    }

    @Test public void slidingOntoSpaceIsATapNotAGesture() {
        g.firstDown();
        g.down(0, 50, 50);
        g.move(0, 150, 150);      // onto the space
        advance(400);             // no lens: the touch did not start on the space
        g.move(0, 290, 150);
        g.up(0, 290, 150);
        assertEquals(Arrays.asList("tap 5"), only(null));
    }

    @Test public void cancelDropsEverythingAndIgnoresTheRest() {
        g.firstDown();
        g.down(0, 350, 50);
        advance(350);
        g.cancelAll();
        assertEquals(Arrays.asList("popup 3", "dismiss"), only(null));
        g.down(1, 50, 50);        // same touch: ignored
        g.up(1, 50, 50);
        g.up(0, 350, 50);
        assertEquals(Arrays.asList("popup 3", "dismiss"), only(null));
        g.allUp();
        tap(2, 50, 50);           // a new touch works again
        assertEquals(Arrays.asList("popup 3", "dismiss", "tap 0"), only(null));
    }

    @Test public void cancelDuringLensEndsIt() {
        g.firstDown();
        g.down(0, 150, 150);
        advance(350);
        g.cancelAll();
        assertEquals(Arrays.asList("lens", "lensEnd"), only(null));
    }

    @Test public void pressedKeys() {
        g.firstDown();
        g.down(0, 50, 50);
        g.down(1, 150, 50);
        assertEquals(Arrays.asList(1), g.pressed()); // a was typed already
        g.up(1, 150, 50);
        g.up(0, 50, 50);
        assertTrue(g.pressed().isEmpty());
    }
}
