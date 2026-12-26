package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The keyboard's touch rules (pure, unit-tested). Each finger is tracked on its own:
 *  - text key: pressed on down, typed on release; if another finger goes down first, it is typed at that moment (order kept,
 *    no lost taps); sliding to another key moves the press there; a hold of long_ms opens its long-press list (slide to choose,
 *    release types the choice) or runs its long-press command.
 *  - delete and tatweel (with no long-press list/command of their own): act on down, repeat while held (after long_ms, every 50 ms);
 *    stops when another finger goes down.
 *  - shift (same condition): acts on down.
 *  - space (a gesture that started on the space): moving more than 1.2 key widths before long_ms = swipe (language switch when
 *    allowed; never a space); holding long_ms = lens (when on), then every step of the finger moves the cursor; release =
 *    lens closes, nothing typed. A plain tap types a space.
 *  - while a long-press list or the lens is open, other fingers are ignored until it is released. */
final class Gestures {

    interface Keys {
        int keyAt(float x, float y);
        /** 3.1.6: a finger went down on key at (x, y) (smart touch works out the key next to it). */
        default void downAt(int key, float x, float y) { }
        boolean contains(int key, float x, float y);
        /** Command of the key, or null for a text key. */
        String cmd(int key);
        boolean hasLongCmd(int key);
        /** The key has its own long-press list (then delete and shift behave like other keys). */
        boolean hasOwnList(int key);
        /** Top edge of the key's row (lens: above it = word steps). */
        float rowTop(int key);
        /** {left, right} of the key (the lens fits the whole text into the space bar's width); null = unknown. */
        default float[] span(int key) { return null; }
    }

    interface Out {
        void press(int key);
        void release(int key);
        void tap(int key);
        void command(int key, String cmd);
        void longCmd(int key);
        /** Opens the key's long-press list; false when it has no choices. */
        boolean openPopup(int key);
        void trackPopup(float x, float y);
        /** Closes the list; commit = type the chosen item. */
        void closePopup(boolean commit);
        void swipe(int dir);
        void lensStart();
        void lensMove(int steps, boolean words);
        void lensEnd();
        /** Letters the lens can still move to the right (dir +1) or left (-1) on screen; -1 = unknown. */
        default int lensRoom(int dir) { return -1; }
        void changed();
    }

    interface Timer {
        Object post(Runnable r, long ms);
        void cancel(Object token);
    }

    static final int NORMAL = 0, POPUP = 1, SWIPED = 2, LENS = 3, REPEAT = 4, DONE = 5;
    static final int REPEAT_MS = 50;

    private final Keys keys;
    private final Out out;
    private final Timer timer;
    int longMs = 350;
    float unitW = 100;
    /** Keyboard width (px): the lens keeps moving while the finger rests at either edge. 0 = unknown (no edge moves). */
    float width;
    static final int EDGE_MS = 110;
    boolean lensOn = true, swipeOn = true;
    /** 3.1.12 his words «هي سريعة تسبب ف لخبطة»: the lens's speed. «fast» = 3.1.11 (the rest of the space bar holds all the
     *  text on that side, so a long text moves several letters per pixel); «normal» = half a key per letter; «calm» (his
     *  default) = three quarters of a key per letter. In both of these a quick flick of the finger moves one word per move
     *  instead of racing through letters, and a finger resting at the bar's end goes letter by letter, then word by word. */
    String lensSpeed = "fast";
    static final int CALM_EDGE_MS = 160, EDGE_WORDS_AFTER = 8;
    /** Finger speed (key widths per second) above which the calm and normal lens step by words. */
    static final float FLICK_KEYS_PER_S = 9f;
    /** Speed is read over this much time at least, so one slow move never reads as a flick. */
    static final long SPEED_MS = 40;

    final class Ptr {
        final int id;
        int key, mode = NORMAL;
        float downX, downY, x, y;
        boolean fromSpace;
        float lensBase;
        int lensSteps;
        boolean lensWords;
        float lensX0, rateL, rateR;   // where the lens opened; letters per px to the left / right of lensBase
        float[] lensSpan;             // the space bar's {left, right} (null: the keyboard's edges, as before)
        Object longT, repeatT, edgeT;
        int edgeDir, edgeCount;
        float lastX = Float.NaN;
        long lastT = -1;
        long downAt = -1;   // event time of the down (-1: not known, as in the unit tests)
        int defers;
        boolean held;       // the hold (long_ms) was handled
        Ptr(int id) { this.id = id; }
    }

    /** Event time of the touch being handled and the clock it is on (MotionEvent.getEventTime / SystemClock.uptimeMillis);
     *  left at -1 / null when not known. Used so a busy phone never takes a quick space swipe for a hold: the hold timer can
     *  fire before the finger's moves are handled, and the moves' own times say what came first. */
    long evTime = -1;
    java.util.function.LongSupplier clock;

    private final Map<Integer, Ptr> ptrs = new LinkedHashMap<>();
    /** For the tests (state line lens_dbg): the lens's last move as the gesture code saw it. */
    String lensDbg = "";
    private boolean swallow;

    Gestures(Keys keys, Out out, Timer timer) {
        this.keys = keys;
        this.out = out;
        this.timer = timer;
    }

    /** Keys pressed now (for drawing). */
    List<Integer> pressed() {
        List<Integer> l = new ArrayList<>();
        for (Ptr p : ptrs.values()) if (p.key >= 0 && p.mode != DONE && !l.contains(p.key)) l.add(p.key);
        return l;
    }

    int modeOf(int id) { Ptr p = ptrs.get(id); return p == null ? -1 : p.mode; }

    boolean active() { return !ptrs.isEmpty(); }

    private boolean blocking() {
        for (Ptr p : ptrs.values()) if (p.mode == POPUP || p.mode == LENS) return true;
        return false;
    }

    // ------------------------------------------------------------------ events
    /** A new first finger. Android has no other finger down then, so a finger still listed here is from a touch whose end
     *  never reached the keyboard (the system took the touch, the window changed). Left listed, an open lens or list would
     *  stay on screen and refuse every new touch (down() ignores touches while one is open): end it, as a cancel would. */
    void firstDown() {
        if (!ptrs.isEmpty()) {
            cancelAll();
            allUp();
            lastSpace = "stale-cleared";
        }
        swallow = false;
    }

    void down(int id, float x, float y) {
        if (swallow || blocking()) { lastSpace = swallow ? "down-swallowed" : "down-blocked"; return; }
        int ki = keys.keyAt(x, y);
        if (ki < 0) return;
        keys.downAt(ki, x, y);
        // a key still held is typed now, before the new one
        for (Ptr o : new ArrayList<>(ptrs.values())) {
            if (o.mode == NORMAL && keys.cmd(o.key) == null) {
                cancelTimers(o);
                o.mode = DONE;
                out.release(o.key);
                out.tap(o.key);
            } else if (o.mode == REPEAT) {
                cancelTimers(o);
                o.mode = DONE;
                out.release(o.key);
            }
        }
        if (swallow) return; // the tap above changed the page
        Ptr p = new Ptr(id);
        p.key = ki;
        p.downX = p.x = x;
        p.downY = p.y = y;
        p.fromSpace = Cmd.SPACE.equals(keys.cmd(ki));
        p.downAt = evTime;
        ptrs.put(id, p);
        out.press(ki);
        String cmd = keys.cmd(ki);
        boolean own = keys.hasLongCmd(ki) || keys.hasOwnList(ki);
        if (Cmd.SHIFT.equals(cmd) && !own) {
            p.mode = DONE;
            out.release(ki);
            out.command(ki, Cmd.SHIFT);
            return;
        }
        if ((Cmd.DELETE.equals(cmd) || Cmd.TATWEEL.equals(cmd)) && !own) {
            // delete and the tatweel «ـ» act on down and repeat while held (his words: «يستمر ف المد الي ان نرفع صبعي»)
            final String rc = cmd;
            p.mode = REPEAT;
            out.command(ki, rc);
            if (ptrs.get(id) != p) return;
            p.repeatT = timer.post(new Runnable() {
                @Override public void run() {
                    if (p.mode != REPEAT || ptrs.get(p.id) != p) return;
                    out.command(p.key, rc);
                    if (p.mode == REPEAT && ptrs.get(p.id) == p) p.repeatT = timer.post(this, REPEAT_MS);
                }
            }, longMs);
            return;
        }
        scheduleLong(p);
    }

    private void scheduleLong(Ptr p) {
        p.longT = timer.post(new Runnable() {
            @Override public void run() {
                if (ptrs.get(p.id) != p || p.mode != NORMAL) return;
                // on the space, a timer that fires late may have moves waiting behind it: let them be handled first (a frame).
                // Only the space: on other keys a busy main thread pushed the long press past the lift (3.1.13 heavy-design run:
                // ?123 held 843 ms, three defers, no number pad). A quick tap that a late timer turned into a list is put right
                // when the finger leaves (up, POPUP, by the lift's own time).
                if (p.fromSpace && clock != null && p.downAt >= 0 && p.defers < 3
                        && clock.getAsLong() - p.downAt - longMs > 25) {
                    p.defers++;
                    p.longT = timer.post(this, 16);
                    return;
                }
                longPress(p);
            }
        }, longMs);
    }

    /** One letter per this many key widths of finger travel. */
    static final float LETTER_STEP = 0.5f, CALM_STEP = 0.75f;

    private float letterStep() { return "calm".equals(lensSpeed) ? CALM_STEP : LETTER_STEP; }

    /** The space bar's own ends: a fifth of a key inside it. */
    static final float SPACE_EDGE = 0.2f;

    /** His words: «نبيه يعتمد علي زر مسافة ويمشي يمين ويسار من بداية لنهاية» — from where the lens opened, the rest of the
     *  space bar on each side holds all the text on that side (never coarser than half a key per letter, so short texts
     *  keep the same fine steps); at the bar's ends it keeps stepping until the finger lifts. */
    private void lensRates(Ptr p) {
        float fine = 1f / (unitW * letterStep());
        p.rateL = p.rateR = fine;
        if (p.lensSpan == null || !"fast".equals(lensSpeed)) return;
        float e = unitW * SPACE_EDGE;
        int right = out.lensRoom(1), left = out.lensRoom(-1);
        if (right > 0) p.rateR = Math.max(fine, right / Math.max(unitW * 0.5f, p.lensSpan[1] - e - p.lensBase));
        if (left > 0) p.rateL = Math.max(fine, left / Math.max(unitW * 0.5f, p.lensBase - (p.lensSpan[0] + e)));
    }

    /** Edge of the lens: the space bar's ends once the finger has moved a little (a hold right at an end doesn't start it). */
    private int lensEdge(Ptr p, float x) {
        if (p.lensSpan == null) return edgeOf(x);
        if (Math.abs(x - p.lensX0) < unitW * 0.3f) return 0;
        float e = unitW * SPACE_EDGE;
        return x <= p.lensSpan[0] + e ? -1 : x >= p.lensSpan[1] - e ? 1 : 0;
    }

    /** -1 at the left edge, +1 at the right edge, 0 elsewhere (edge = half a key). */
    int edgeOf(float x) {
        if (width <= 0) return 0;
        float e = unitW * 0.5f;
        return x < e ? -1 : x > width - e ? 1 : 0;
    }

    /** While the finger rests at an edge the lens keeps moving, one step at a time. */
    private void edgeTick(Ptr p) {
        boolean calm = "calm".equals(lensSpeed);
        p.edgeT = timer.post(() -> {
            p.edgeT = null;
            if (p.mode != LENS || p.edgeDir == 0) return;
            p.edgeCount++;
            // calm and normal: letter by letter first, then word by word, so a long text is still crossed
            boolean words = p.lensWords || (!"fast".equals(lensSpeed) && p.edgeCount > EDGE_WORDS_AFTER);
            out.lensMove(p.edgeDir, words);
            edgeTick(p);
        }, calm ? CALM_EDGE_MS : EDGE_MS);
    }

    private void cancelTimers(Ptr p) {
        if (p.longT != null) timer.cancel(p.longT);
        if (p.repeatT != null) timer.cancel(p.repeatT);
        if (p.edgeT != null) timer.cancel(p.edgeT);
        p.longT = p.repeatT = p.edgeT = null;
        p.edgeDir = 0;
    }

    private void longPress(Ptr p) {
        p.held = true;
        int k = p.key;
        if (keys.hasLongCmd(k)) {
            p.mode = DONE;
            out.release(k);
            out.longCmd(k);
            return;
        }
        if (out.openPopup(k)) {
            p.mode = POPUP;
            out.trackPopup(p.x, p.y);
            out.changed();
            return;
        }
        if (p.fromSpace && lensOn && Cmd.SPACE.equals(keys.cmd(k))) {
            p.mode = LENS;
            p.lensBase = p.x;
            p.lensX0 = p.x;
            p.lensSteps = 0;
            p.lensWords = false;
            p.lensSpan = keys.span(k);
            out.lensStart();
            lensRates(p);
        }
        // any other key: nothing on hold; the release types it as a tap
    }

    void move(int id, float x, float y) {
        if (swallow) return;
        Ptr p = ptrs.get(id);
        if (p == null) return;
        p.x = x;
        p.y = y;
        switch (p.mode) {
            case POPUP:
                out.trackPopup(x, y);
                return;
            case LENS: {
                boolean words = y < keys.rowTop(p.key);
                if (words != p.lensWords) { p.lensWords = words; p.lensBase = x; p.lensSteps = 0; if (!words) lensRates(p); }
                // half a key = one letter at least (his words: «نبي عملها دقيق»), more when the text is longer than the bar
                float step = words ? unitW : unitW * letterStep();
                int edge = words ? edgeOf(x) : lensEdge(p, x);
                if (edge != p.edgeDir) {
                    if (p.edgeT != null) { timer.cancel(p.edgeT); p.edgeT = null; }
                    if (p.edgeDir != 0) { p.lensBase = x; p.lensSteps = 0; if (!words) lensRates(p); }   // back from the edge
                    p.edgeDir = edge;
                    p.edgeCount = 0;
                    if (edge != 0) edgeTick(p);
                }
                float dx = x - p.lensBase;
                int n = words ? KbGeom.steps(dx, step) : (int) (dx * (dx >= 0 ? p.rateR : p.rateL));
                lensDbg = Math.round(p.lensBase) + " " + Math.round(x) + " " + (words ? 1 : 0) + " " + p.edgeDir + " "
                        + String.format(java.util.Locale.ROOT, "%.3f %.3f", p.rateL, p.rateR) + " " + n + " " + p.lensSteps
                        + " " + (p.lensSpan == null ? "-" : Math.round(p.lensSpan[0]) + "," + Math.round(p.lensSpan[1]));
                // finger speed over at least SPEED_MS of movement (event times; unknown in the unit tests). Two events a few ms
                // apart (Android's touch resampling sends such pairs) gave a false «flick» from one slow move in the 3.1.12 round.
                float speed = 0;
                if (evTime >= 0 && p.lastT >= 0 && evTime > p.lastT && !Float.isNaN(p.lastX))
                    speed = Math.abs(x - p.lastX) / unitW * 1000f / Math.max(SPEED_MS, evTime - p.lastT);
                if (p.lastT < 0 || Float.isNaN(p.lastX) || evTime - p.lastT >= SPEED_MS) { p.lastX = x; p.lastT = evTime; }
                if (p.edgeDir != 0) return;
                if (n != p.lensSteps) {
                    int d = n - p.lensSteps;
                    p.lensSteps = n;
                    if (!words && !"fast".equals(lensSpeed) && speed > FLICK_KEYS_PER_S && Math.abs(d) >= 1) {
                        // a quick flick: one word this move, never a run of letters past where he meant
                        out.lensMove(d > 0 ? 1 : -1, true);
                        lensDbg += " flick";
                    } else out.lensMove(d, words);
                }
                return;
            }
            case NORMAL: {
                if (p.fromSpace) {
                    if (!p.held && p.downAt >= 0 && evTime >= 0 && evTime - p.downAt >= longMs) {
                        // this move came after long_ms (its timer is late): the hold happened first, as he did it
                        cancelTimers(p);
                        longPress(p);
                        if (p.mode != NORMAL) { move(id, x, y); return; }
                    }
                    if (KbGeom.isSwipe(x - p.downX, unitW)) {
                        cancelTimers(p);
                        p.mode = SWIPED;
                        out.release(p.key);
                        if (swipeOn) out.swipe(x > p.downX ? 1 : -1);
                    }
                    return;
                }
                if (!keys.contains(p.key, x, y)) {
                    int ni = keys.keyAt(x, y);
                    if (ni >= 0 && ni != p.key) {
                        cancelTimers(p);
                        out.release(p.key);
                        p.key = ni;
                        out.press(ni);
                        scheduleLong(p);
                        out.changed();
                    }
                }
                return;
            }
            default:
        }
    }

    /** For the tests' state file: how the last touch that started on the space ended («tap 35 120» = mode, dx px, ms). */
    String lastSpace = "";

    /** Test line: how the last finger left (key, mode, held, time from down, timer defers). */
    String lastUp = "-";

    void up(int id, float x, float y) {
        if (swallow) { lastSpace = "swallowed"; return; }
        Ptr p = ptrs.remove(id);
        if (p == null) return;
        if (p.fromSpace) {
            String[] names = {"tap", "popup", "swipe", "lens", "repeat", "done"};
            lastSpace = (p.mode >= 0 && p.mode < names.length ? names[p.mode] : "?") + " " + Math.round(x - p.downX) + " "
                    + (p.downAt >= 0 && evTime >= 0 ? (evTime - p.downAt) : -1);
        }
        cancelTimers(p);
        lastUp = "key " + p.key + " mode " + p.mode + " held " + (p.held ? 1 : 0) + " dt "
                + (p.downAt >= 0 && evTime >= 0 ? (evTime - p.downAt) : -1) + " defers " + p.defers + " long " + longMs;
        switch (p.mode) {
            case NORMAL:
                out.release(p.key);
                // a fast flick on the space can arrive with few or no move events (a busy frame batches them): judge the swipe
                // from where the finger left, so a flick never types a space instead of switching the language
                if (p.fromSpace && KbGeom.isSwipe(x - p.downX, unitW)) {
                    if (swipeOn) out.swipe(x > p.downX ? 1 : -1);
                    break;
                }
                out.tap(p.key);
                break;
            case POPUP:
                out.release(p.key);
                if (p.downAt >= 0 && evTime >= 0 && evTime - p.downAt < longMs && Math.abs(x - p.downX) < unitW * 0.5f) {
                    // the finger left before the long-press time: the list came from a late timer, so this was a tap
                    out.closePopup(false);
                    out.tap(p.key);
                    break;
                }
                out.closePopup(true);
                break;
            case LENS:
                out.release(p.key);
                out.lensEnd();
                break;
            default:
                out.release(p.key);
        }
        out.changed();
    }

    /** The last finger left: forget everything. */
    void allUp() {
        for (Ptr p : ptrs.values()) cancelTimers(p);
        ptrs.clear();
        swallow = false;
    }

    /** Drops every finger without typing (page change, panel opened, settings reload, field change). The rest of the
     *  current touch is ignored. */
    void cancelAll() {
        boolean lens = false, popup = false;
        for (Ptr p : ptrs.values()) {
            cancelTimers(p);
            if (p.mode == LENS) lens = true;
            if (p.mode == POPUP) popup = true;
            if (p.mode != DONE) out.release(p.key);
        }
        if (!ptrs.isEmpty()) swallow = true;
        ptrs.clear();
        if (popup) out.closePopup(false);
        if (lens) out.lensEnd();
    }
}
