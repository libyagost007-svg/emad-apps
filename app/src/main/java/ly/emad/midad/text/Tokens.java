package ly.emad.midad.text;

import java.util.ArrayList;
import java.util.List;

/** 3.1.15: the words of the sentence he is in, for next-word prediction from the sentences he wrote (pure Java, unit-tested).
 *  <ul>
 *  <li>a word → its {@link Norm#loose loose} form;</li>
 *  <li>a number → «#» (the digits themselves are never kept, so no amount, phone or account number can be learned or shown);</li>
 *  <li>an address, a link, or letters mixed with digits (a password, a code) → «@», also never kept;</li>
 *  <li>the start of a sentence → «^» (after a new line . ! ? ؟ … ؛ or at the start of the text).</li>
 *  </ul> */
final class Tokens {
    static final String START = "^", NUMBER = "#", OPAQUE = "@";

    final List<String> keys = new ArrayList<>();     // loose words and the marks above
    final List<String> words = new ArrayList<>();    // the same places, as he spelled them (normed)

    private Tokens() { }

    int size() { return keys.size(); }

    /** True when place i is a word he could be offered again (2+ letters of one script). */
    boolean isWord(int i) {
        if (i < 0 || i >= keys.size()) return false;
        String w = words.get(i);
        return !START.equals(w) && !NUMBER.equals(w) && !OPAQUE.equals(w) && Norm.learnable(w);
    }

    private void start() { keys.clear(); words.clear(); add(START, START); }

    private void add(String k, String w) { keys.add(k); words.add(w); }

    /** The last sentence of b. Only the last `look` chars are read: when b is longer, the first (cut) piece is left out and the
     *  sentence's start stays unknown. */
    static Tokens of(CharSequence b, int look) {
        Tokens t = new Tokens();
        if (b == null) return t;
        int n = b.length(), from = Math.max(0, n - look);
        if (from == 0) t.start();
        else while (from < n && !Character.isWhitespace(b.charAt(from))) from++;
        int i = from;
        while (i < n) {
            char c = b.charAt(i);
            if (c == '\n' || c == '\r') { t.start(); i++; continue; }
            if (Character.isWhitespace(c) || c == '\u00a0') { i++; continue; }
            int j = i;
            while (j < n && !Character.isWhitespace(b.charAt(j)) && b.charAt(j) != '\u00a0') j++;
            t.piece(b.subSequence(i, j).toString());
            i = j;
        }
        return t;
    }

    static boolean opaque(String s) {
        if (s.indexOf('@') >= 0 || s.contains("://") || s.startsWith("www.") || s.indexOf('_') > 0) return true;
        for (int i = 1; i + 1 < s.length(); i++)     // name.com, file.pdf
            if (s.charAt(i) == '.' && Norm.isLatinLetter(s.charAt(i - 1)) && Norm.isLatinLetter(s.charAt(i + 1))) return true;
        return false;
    }

    private void piece(String s) {
        if (opaque(s)) { add(OPAQUE, OPAQUE); return; }
        int i = 0, n = s.length();
        while (i < n) {
            int cp = s.codePointAt(i);
            if (ly.emad.midad.kb.TextLogic.isWordCp(cp)) {
                int j = i;
                boolean digit = false, letter = false;
                while (j < n) {
                    int d = s.codePointAt(j);
                    boolean mid = j > i && digit && !letter && (d == '.' || d == ',' || d == ':' || d == '/' || d == '-' || d == '٫' || d == '٬')
                            && j + 1 < n && Character.isDigit(s.charAt(j + 1));
                    if (!mid && !ly.emad.midad.kb.TextLogic.isWordCp(d)) break;
                    if (Character.isDigit(d)) digit = true;
                    else if (Character.isLetter(d) && d != 0x0640) letter = true;
                    j += Character.charCount(d);
                }
                if (digit) {
                    String k = letter ? OPAQUE : NUMBER;
                    if (keys.isEmpty() || !k.equals(keys.get(keys.size() - 1))) add(k, k);
                } else {
                    String w = Norm.norm(s.substring(i, j));
                    if (!w.isEmpty()) add(Norm.fold(w), w);
                }
                i = j;
                continue;
            }
            if (cp == '.' || cp == '!' || cp == '?' || cp == '؟' || cp == '…' || cp == '؛' || cp == ';') start();
            i += Character.charCount(cp);
        }
    }
}
