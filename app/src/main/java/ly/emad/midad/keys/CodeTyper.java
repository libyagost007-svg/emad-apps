package ly.emad.midad.keys;

import ly.emad.midad.kb.Editor;

/** 3.1.22, his words «نبي يكتب تلقاي باسورد» and «رمز جوا تطبيق»: types a saved transaction code the way he would, one digit after
 *  another, into either kind of page: one field drawn as six boxes, or six fields that pass the focus on after each digit. It
 *  never presses Enter, and types nothing into a field that isn't the next empty box. Pure Java, unit-tested. */
public final class CodeTyper {
    public interface Host {
        Editor editor();
        void post(Runnable r, long ms);
        void cancel(Runnable r);
        void progress(String id, float p);
        /** KeyTyper.DONE, STOPPED or LOST (the page didn't take all of it). */
        void ended(String id, int result);
    }

    /** STEP between digits, LOOK after a digit that may have moved the focus, WAIT for a slow page's next box. */
    public static final int STEP = 64, LOOK = 260, WAIT = 2500;
    private static final int READ = 40;

    private final Host host;
    private String id, code;
    /** sent = digits typed; kept = digits the page is known to hold; inField = digits in the field typed into now. */
    private int sent, kept, inField, looks;
    private boolean boxes, one, away;
    private final Runnable next = this::next, look = this::look, late = () -> end(away ? KeyTyper.STOPPED : KeyTyper.LOST);

    public CodeTyper(Host host) { this.host = host; }

    public boolean busy() { return id != null; }
    /** The last code went into six one-digit boxes. */
    public boolean wasBoxes() { return boxes; }
    private int size() { return code == null ? 0 : code.length(); }

    /** All digits are in the page (the last one may still be looked at). */
    public boolean allSent() { return busy() && sent == size(); }

    public boolean start(String id, String code) {
        if (busy() || code == null || code.isEmpty()) return false;
        this.id = id; this.code = code;
        sent = kept = inField = looks = 0;
        boxes = one = away = false;
        Editor e = host.editor();
        int b = e.before(READ).length(), a = e.after(READ).length();
        if (e.selected().length() > 0) e.commit("");
        if (a + b > 0) e.clearAround(b, a);          // a tap leaves exactly the code; typed by itself only into an empty field
        host.progress(id, 0);
        next();
        return true;
    }

    private void next() {
        if (!busy() || away) return;
        if (sent >= size()) { look(); return; }
        host.editor().commit(code.substring(sent, sent + 1));
        sent++;
        host.progress(id, sent / (float) size());
        looks = 0;
        host.post(one && sent < size() ? next : look, one && sent < size() ? STEP : LOOK);
    }

    private void look() {
        if (!busy() || away) return;
        Editor e = host.editor();
        String f = String.valueOf(e.before(READ)) + e.after(READ);
        int n = KeyRules.digits(f);
        if (one) {
            if (n == size() && KeyRules.agrees(f, code)) { kept = n; end(KeyTyper.DONE); return; }
            if (looks++ < 3) { host.post(look, 200); return; }
            end(n == 0 && e.tookSome() ? KeyTyper.DONE : KeyTyper.LOST);
            return;
        }
        if (n == inField + 1 && KeyRules.agrees(f, code.substring(sent - n, sent))) {
            inField = n;
            kept = sent;
            if (sent == size()) { end(KeyTyper.DONE); return; }
            if (n >= 2) one = true;                  // a second digit in the same field: one field behind all the boxes
            if (boxes) { host.post(late, WAIT); return; }        // a box holds one digit: the next goes where the focus goes
            host.post(next, STEP);
            return;
        }
        if (n == inField && n == 1 && sent == kept + 1) {
            // the field keeps one digit and the page hasn't moved on yet: the digit it refused waits for the next box
            boxes = true;
            sent = kept;
            host.post(late, WAIT);
            return;
        }
        // empty: the focus has left and Android hasn't told the keyboard yet, or the field tells nothing
        if (n == 0 && looks++ < 3) { host.post(look, 200); return; }
        if (n == 0 && kept == 0 && e.tookSome()) {
            one = true;
            host.editor().commit(code.substring(sent));
            sent = size();
            host.progress(id, 1);
            looks = 0;
            host.post(look, LOOK);
            return;
        }
        end(KeyTyper.LOST);
    }

    /** The focus has left the field (the keyboard is told before the next one starts): nothing is typed until a new box is there. */
    public void away() {
        if (!busy()) return;
        if (sent == size()) { end(KeyTyper.DONE); return; }      // the page moved on after the last digit: all of it is in
        stopTimers();
        away = true;
        host.post(late, WAIT);
    }

    /** A number field of the same app started: the next empty box, the same field again, or neither (then it ends). */
    public void field(boolean sameKind) {
        if (!busy()) return;
        stopTimers();
        away = false;
        if (!sameKind) { end(sent == size() ? KeyTyper.DONE : KeyTyper.STOPPED); return; }
        Editor e = host.editor();
        String f = String.valueOf(e.before(READ)) + e.after(READ);
        int n = KeyRules.digits(f);
        if (n == 0 && f.trim().isEmpty()) {
            if (one || inField > 1) { end(sent == size() ? KeyTyper.DONE : KeyTyper.STOPPED); return; }
            if (sent == size()) { end(KeyTyper.DONE); return; }      // all of it is in: whatever opened now gets nothing
            // the box before took its digit, that is why the focus moved
            if (inField == 0) kept = sent; else sent = kept;
            boxes = true;
            inField = 0;
            host.post(next, 40);
            return;
        }
        // the same field, started again by its own page
        int from = boxes ? Math.max(0, sent - 1) : 0;
        if (n > 0 && from + n <= size() && KeyRules.agrees(f, code.substring(from, from + n)) && from + n >= sent - 1) {
            inField = n;
            sent = kept = from + n;
            if (n >= 2) one = true;
            if (sent == size()) { end(KeyTyper.DONE); return; }
            if (boxes) host.post(late, WAIT); else host.post(next, STEP);
            return;
        }
        if (boxes && n == 1) { host.post(late, WAIT); return; }     // a box that is already full: the next empty one is coming
        end(KeyTyper.STOPPED);
    }

    public void stop() { if (busy()) end(sent == size() ? KeyTyper.DONE : KeyTyper.STOPPED); }

    private void stopTimers() { host.cancel(next); host.cancel(look); host.cancel(late); }

    private void end(int result) {
        if (!busy()) return;
        stopTimers();
        String was = id;
        id = null; code = null;
        host.ended(was, result);
    }
}
