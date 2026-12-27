package ly.emad.midad.text;

import java.util.List;

/** 3.1.15: teaches {@link Engine} the sentences he writes, from the text itself (pure Java, unit-tested; main thread only).
 *
 *  <p>A word is learned once the word after it is finished, from the text as it stands then: a word he deletes and writes again
 *  right away is learned as it ended up. The last word is learned when the message is sent (Enter, or the app empties the field)
 *  or the field is left. Before 3.1.15 the last word of a message was never learned unless a space came after it, which is why
 *  «السلام عليكم ورحمة الله» didn't bring «وبركاته» in his video. Text he pasted, or that was in the field already, teaches
 *  nothing: only words he finished himself count. */
public final class SentenceTracker {
    /** How much of the text before the cursor is read: a few words are enough. */
    public static final int LOOK = 160;
    /** What the keyboard asks the field for: one more, so a cut text is known to be cut (its first word may be half a word). */
    public static final int READ = LOOK + 1;

    private final Engine e;
    private boolean on;
    private String pending;            // the word he finished last (loose), not learned yet
    private boolean pendingTaught;     // its pair with the word before it was learned already (Engine.typed / picked)
    private String last = "";          // the text before the cursor when last seen

    public SentenceTracker(Engine e) { this.e = e; }

    /** A field opened. learn = false: a field that teaches nothing (password, code, card, address, private mode, switched off). */
    public void field(boolean learn) { on = learn; drop(); }

    /** The message is given up (he deleted or cut it all): what isn't learned yet is dropped. */
    public void drop() { pending = null; last = ""; }

    /** The text before the cursor now. */
    public void seen(CharSequence before) { if (on) last = before == null ? "" : before.toString(); }

    /** Android opened the same field again with the text still in it (some apps do this while he types): he is still in the same
     *  sentence, so nothing ends. b = the text before the cursor now. */
    public boolean goesOn(CharSequence b) {
        if (!on || last.isEmpty() || b == null || b.length() == 0) return false;
        String x = b.toString().trim(), y = last.trim();
        int n = Math.min(40, Math.min(x.length(), y.length()));
        return n > 0 && x.regionMatches(x.length() - n, y, y.length() - n, n);
    }

    public boolean hasText() { return on && !last.isEmpty(); }

    /** He finished a word (space, punctuation or a tap in the bar); before = the text up to and with that word. */
    public void word(CharSequence before, boolean taught) {
        if (!on || before == null) return;
        Tokens t = Tokens.of(before, LOOK);
        int n = t.size() - 1;
        if (n < 0) return;
        if (pending != null && n >= 1 && pending.equals(t.keys.get(n - 1))) learn(t, n - 1);
        pending = t.isWord(n) ? t.keys.get(n) : null;
        pendingTaught = taught;
        last = before.toString();
    }

    /** The message went out. before = its text (null = as last seen); typing = the last word is his own, not ended by a space. */
    public void sent(CharSequence before, boolean typing) { end(before, typing, true); }

    /** The field was left with the text in it. */
    public void left(boolean typing) { end(null, typing, false); }

    private void end(CharSequence before, boolean typing, boolean sent) {
        if (on) {
            Tokens t = Tokens.of(before == null ? last : before, LOOK);
            int n = t.size() - 1;
            if (typing && t.isWord(n)) {
                if (pending != null && n >= 1 && pending.equals(t.keys.get(n - 1))) learn(t, n - 1);
                // a sent message ends with a whole word; a field left in the middle of a word teaches it only when it is a known one
                String w = t.words.get(n), l = t.keys.get(n);
                if (sent || e.known(l, w)) {
                    pending = l;
                    pendingTaught = false;
                    e.lastWord(w);
                    learn(t, n);
                }
            } else if (pending != null && n >= 0 && pending.equals(t.keys.get(n))) learn(t, n);
        }
        drop();
    }

    private void learn(Tokens t, int i) {
        if (t.isWord(i)) e.followed(t.keys, i, t.words.get(i), pendingTaught || !t.isWord(i - 1) ? null : t.words.get(i - 1));
        pending = null;
    }
}
