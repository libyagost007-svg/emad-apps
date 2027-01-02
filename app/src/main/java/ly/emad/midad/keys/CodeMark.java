package ly.emad.midad.keys;

/** 3.1.22: what مِداد has seen of one kind of field in an app he picked: which saved code he put there himself, and whether
 *  anything else ever went into a field that looks the same. Never holds a digit. Pure Java, unit-tested. */
public final class CodeMark {
    /** The code he tapped in this field (its id), or null. */
    public String code;
    /** Something else was typed into a field that looks the same (an amount, a phone number, a code from an SMS). */
    public boolean other;
    /** A saved phone number or password was tapped in such a field. */
    public boolean saved;
    /** The page closed the field by itself right after the last digit: it may send the form without a confirm button. */
    public boolean self;
    /** He typed a code by hand after the saved one: the saved one is probably old. */
    public boolean old;
    /** He said «allow» in «المحفوظات» after reading why it was held back. */
    public boolean allow;

    /** Typing it again at once after a refused code could lock his account. */
    public static final long AGAIN_MS = 60_000;

    public boolean shared() { return other || saved; }
    public boolean held() { return !allow && (shared() || self); }

    /** Typed by itself: only the code he put here himself, in a field nothing else shares, and not twice in a minute. */
    public boolean auto(String id, boolean on, long sinceLast) {
        return on && id != null && id.equals(code) && !old && !held() && sinceLast >= AGAIN_MS;
    }

    /** His own digits in this field when he leaves it. typed = the saved code was typed here a moment ago; len = its length. */
    public void hand(int keys, int inField, int longest, int len, boolean typed) {
        if (keys == 0 || len == 0) return;
        if (longest <= 1) { if (typed && keys >= len - 1) old = true; return; }        // one-digit boxes
        if (inField == len) { if (typed && keys >= len - 1) old = true; return; }
        if (inField < 2) return;
        if (inField > len || typed || code == null) { other = true; if (typed) allow = false; }
    }

    public boolean plain() { return code == null && !other && !saved && !self && !old && !allow; }
}
