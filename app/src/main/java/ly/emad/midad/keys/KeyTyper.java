package ly.emad.midad.keys;

import java.util.List;

import ly.emad.midad.kb.Editor;

/** 3.1.18, his words «نبيهم ينكتبو بتاثير»: types a saved number or password into the field step by step. It never presses Enter,
 *  it stops the moment the keyboard is moved to another field (the rest is never typed elsewhere), and at the end it reads
 *  the field and types the value again at once if something was lost on the way. */
public final class KeyTyper {
    public interface Host {
        Editor editor();
        void post(Runnable r, long ms);
        void cancel(Runnable r);
        /** 0..1 while typing. */
        void progress(String id, float p);
        /** result: DONE, STOPPED or LOST (the field didn't take all of it). */
        void ended(String id, int result);
    }

    public static final int DONE = 0, STOPPED = 1, LOST = 2;
    static final int READ = 300;

    private final Host host;
    private String id, value;
    private boolean secret, asked, waited;
    private List<String> steps;
    private int at, ms, tries;
    private boolean restarted;
    private final StringBuilder typed = new StringBuilder();
    private final Runnable tick = this::tick, check = this::check;

    public KeyTyper(Host host) { this.host = host; }

    public boolean busy() { return id != null; }

    /** False = one is being typed already (a second tap changes nothing). */
    public boolean start(String id, String value, boolean secret, boolean animate) {
        return value != null && start(id, value, secret, animate ? KeyRules.plan(1, value, secret) : KeyRules.atOnce(value));
    }

    public boolean start(String id, String value, boolean secret, KeyRules.Plan plan) {
        if (busy() || value == null || value.isEmpty()) return false;
        this.id = id; this.value = value; this.secret = secret;
        asked = false; waited = false; restarted = false; tries = 0; at = 0;
        typed.setLength(0);
        steps = plan.steps;
        ms = plan.ms;
        host.progress(id, 0);
        // the flight: the field stays as it is until the first character lands
        if (plan.lead > 0) host.post(tick, plan.lead); else tick();
        return true;
    }

    /** What the field holds goes first: a tap always leaves exactly the saved value. */
    private void clear() {
        Editor e = host.editor();
        int b = e.before(READ).length(), a = e.after(READ).length();
        if (e.selected().length() > 0) e.commit("");
        if (a + b > 0) e.clearAround(b, a);
    }

    private String all() {
        Editor e = host.editor();
        return String.valueOf(e.before(READ)) + e.after(READ);
    }

    private void tick() {
        if (!busy()) return;
        if (restarted) {
            restarted = false;
            // the app started its field again (it does when it rewrites the text), or it moved the focus inside its own page
            if (!KeyRules.goesOn(typed.toString(), all(), secret)) { end(STOPPED); return; }
        }
        if (at == 0) clear();
        String s = steps.get(at++);
        host.editor().commit(s);
        typed.append(s);
        host.progress(id, at / (float) steps.size());
        if (at < steps.size()) host.post(tick, ms); else host.post(check, 140);
    }

    private void check() {
        if (!busy()) return;
        String f = all();
        if (restarted) {
            restarted = false;
            // started again and not holding what was typed: it may be another field of the page, so nothing is typed over it
            if (!f.isEmpty() && !KeyRules.goesOn(typed.toString(), f, secret)) { end(LOST); return; }
        }
        int r = KeyRules.check(value, f, secret);
        if (r == KeyRules.OK || r == KeyRules.UNKNOWN) {
            // a slow page can still rewrite the text: one more look
            if (!asked) { asked = true; host.post(check, 260); return; }
            // the field reads empty and its cursor never moved: nothing landed, so it isn't shown as written
            if (r == KeyRules.UNKNOWN && !host.editor().tookSome()) {
                if (!waited) { waited = true; host.post(check, 500); return; }
                end(LOST);
                return;
            }
            end(DONE);
            return;
        }
        if (++tries > 2) { end(LOST); return; }
        asked = false;
        String again = r == KeyRules.SHORT ? value.substring(1) : value;
        if (r == KeyRules.SHORT) value = again;
        clear();
        host.editor().commit(again);
        host.post(check, 140);
    }

    /** He typed a key himself: the rest goes in at once, before his key. */
    public void rush() {
        if (!busy() || at >= steps.size()) { if (busy()) finishNow(); return; }
        host.cancel(tick);
        if (!restarted) {
            if (at == 0) clear();
            StringBuilder r = new StringBuilder();
            while (at < steps.size()) r.append(steps.get(at++));
            host.editor().commit(r);
        }
        finishNow();
    }

    private void finishNow() { host.cancel(tick); host.cancel(check); end(DONE); }

    /** The same field was started again by its app. */
    public void restarted() { if (busy()) restarted = true; }

    /** Another field, or the keyboard went down: nothing more is typed. */
    public void stop() { if (busy()) { host.cancel(tick); host.cancel(check); end(STOPPED); } }

    private void end(int result) {
        String was = id;
        id = null; value = null; steps = null;
        for (int i = 0; i < typed.length(); i++) typed.setCharAt(i, ' ');
        typed.setLength(0);
        host.ended(was, result);
    }
}
