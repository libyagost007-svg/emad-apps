package ly.emad.midad.kb;

/** Pure text logic for the keyboard (no Android calls, unit-tested): the word being typed, the word around the cursor, how many
 *  chars one delete / one cursor step / one word step covers, and the text direction at the cursor. */
public final class TextLogic {
    private TextLogic() { }

    /** Punctuation that ends a word (the word is finished like one ended by a space). */
    public static final String END_PUNCT = ".,،؛;:!?؟";

    public static boolean isEndPunct(CharSequence s) {
        return s != null && s.length() == 1 && END_PUNCT.indexOf(s.charAt(0)) >= 0;
    }

    /** A combining mark such as a haraka (emoji variation selectors and the keycap mark are not counted). */
    public static boolean isMark(int cp) {
        if (isExtender(cp)) return false;
        int t = Character.getType(cp);
        return t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK;
    }

    /** A char that belongs to a word: letters (Arabic incl. tatweel), digits, harakat, apostrophe. */
    public static boolean isWordCp(int cp) {
        return Character.isLetterOrDigit(cp) || isMark(cp) || cp == '\'' || cp == '\u2019' || cp == 0x0640;
    }

    /** The word being typed: the word chars right before the cursor (after the last space or punctuation). */
    public static String currentWord(CharSequence before) {
        if (before == null) return "";
        int i = before.length();
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (!isWordCp(cp)) break;
            i -= Character.charCount(cp);
        }
        return before.subSequence(i, before.length()).toString();
    }

    /** Length of the leading word chars of s. */
    static int leadWord(CharSequence s, int from) {
        int i = from;
        while (i < s.length()) {
            int cp = Character.codePointAt(s, i);
            if (!isWordCp(cp)) break;
            i += Character.charCount(cp);
        }
        return i - from;
    }

    /** Length of the trailing word chars of s[0, to). */
    static int trailWord(CharSequence s, int to) {
        int i = to;
        while (i > 0) {
            int cp = Character.codePointBefore(s, i);
            if (!isWordCp(cp)) break;
            i -= Character.charCount(cp);
        }
        return to - i;
    }

    /** 3.1.6: a point of the word w (from {@link #wordAround}, relative to the cursor): 0 = its start, 2 = its end, 1 = its
     *  middle, moved back to a letter boundary so the cursor never lands inside a letter made of two chars or between a letter
     *  and its harakat. Relative to the cursor. */
    public static int wordPoint(CharSequence before, CharSequence after, int[] w, int where) {
        if (where <= 0) return w[0];
        if (where >= 2) return w[1];
        String text = (before == null ? "" : before.toString()) + (after == null ? "" : after.toString());
        int base = before == null ? 0 : before.length();
        int st = base + w[0], en = base + w[1];
        if (st < 0 || en > text.length() || en <= st) return w[0];
        String word = text.substring(st, en);
        // the boundaries between letters (a letter keeps its harakat), then the one nearest the middle by letter count
        java.util.List<Integer> cuts = new java.util.ArrayList<>();
        int i = 0;
        cuts.add(0);
        while (i < word.length()) {
            i += clusterAfter(word.substring(i));
            cuts.add(i);
        }
        int mid = cuts.get(cuts.size() / 2);
        return w[0] + mid;
    }

    /** «تحديد كلمة»: the word around the cursor as {start, end} relative to the cursor (start ≤ 0 ≤ end, or both on one side).
     *  The word touching the cursor; else the previous word (spaces after it not selected); else the next word; else null. */
    public static int[] wordAround(CharSequence before, CharSequence after) {
        if (before == null) before = "";
        if (after == null) after = "";
        int back = trailWord(before, before.length());
        int fwd = leadWord(after, 0);
        if (back + fwd > 0) return new int[]{-back, fwd};
        // previous word
        int i = before.length();
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (isWordCp(cp)) break;
            if (cp == '\n') { i = -1; break; } // not across a line break
            i -= Character.charCount(cp);
        }
        if (i > 0) {
            int run = trailWord(before, i);
            int skip = before.length() - i;
            return new int[]{-(skip + run), -skip};
        }
        // next word
        int j = 0;
        while (j < after.length()) {
            int cp = Character.codePointAt(after, j);
            if (isWordCp(cp)) break;
            if (cp == '\n') return null;
            j += Character.charCount(cp);
        }
        if (j < after.length()) {
            int run = leadWord(after, j);
            return new int[]{j, j + run};
        }
        return null;
    }

    // ---------------------------------------------------------------- clusters (emoji sequences, harakat)
    static boolean isExtender(int cp) {
        return cp == 0xFE0F || cp == 0xFE0E || (cp >= 0x1F3FB && cp <= 0x1F3FF) || cp == 0x20E3 || (cp >= 0xE0020 && cp <= 0xE007F);
    }

    static boolean isRegional(int cp) { return cp >= 0x1F1E6 && cp <= 0x1F1FF; }

    static final int ZWJ = 0x200D;

    /** Chars of the last emoji/char cluster of s[0, end): a code point with its modifiers, joined by ZWJ; flags as pairs. */
    static int emojiClusterBefore(CharSequence s, int end) {
        if (end <= 0) return 0;
        int cp = Character.codePointBefore(s, end);
        if (isRegional(cp)) {
            int n = 0, k = end;
            while (k > 0 && isRegional(Character.codePointBefore(s, k))) { n++; k -= 2; }
            return (n % 2 == 0) ? 4 : 2;
        }
        int i = end - Character.charCount(cp);
        int cur = cp;
        while (i > 0) {
            int p = Character.codePointBefore(s, i);
            if (isExtender(cur) || cur == ZWJ) { i -= Character.charCount(p); cur = p; continue; }
            if (p == ZWJ) {
                i -= 1;
                if (i > 0) { int q = Character.codePointBefore(s, i); i -= Character.charCount(q); cur = q; }
                continue;
            }
            break;
        }
        return end - i;
    }

    /** Chars one press of delete removes: a haraka alone (so «بَ» → «ب»), otherwise one whole character / emoji. */
    public static int deleteLen(CharSequence before) {
        if (before == null || before.length() == 0) return 0;
        int cp = Character.codePointBefore(before, before.length());
        if (isMark(cp)) return Character.charCount(cp);
        return emojiClusterBefore(before, before.length());
    }

    /** Chars of one cursor step backwards: one character with its harakat (or one emoji). */
    public static int clusterBefore(CharSequence before) {
        if (before == null || before.length() == 0) return 0;
        int i = before.length();
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (!isMark(cp)) break;
            i -= Character.charCount(cp);
        }
        if (i == 0) return before.length();
        return before.length() - i + emojiClusterBefore(before, i);
    }

    /** Chars of one cursor step forwards: one character with its harakat (or one emoji). */
    public static int clusterAfter(CharSequence after) {
        if (after == null || after.length() == 0) return 0;
        int cp = Character.codePointAt(after, 0);
        int i = Character.charCount(cp);
        if (isRegional(cp)) {
            if (i < after.length() && isRegional(Character.codePointAt(after, i))) i += 2;
            return i;
        }
        while (i < after.length()) {
            int n = Character.codePointAt(after, i);
            if (isMark(n) || isExtender(n)) { i += Character.charCount(n); continue; }
            if (n == ZWJ && i + 1 < after.length()) {
                i += 1;
                i += Character.charCount(Character.codePointAt(after, i));
                continue;
            }
            break;
        }
        return i;
    }

    /** Chars to move back to the start of the previous word (skipping spaces/punctuation first). */
    public static int wordBack(CharSequence before) {
        if (before == null) return 0;
        int i = before.length();
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (isWordCp(cp)) break;
            i -= Character.charCount(cp);
        }
        return before.length() - i + trailWord(before, i);
    }

    /** Chars to move forward to the end of the next word (skipping spaces/punctuation first). */
    public static int wordForward(CharSequence after) {
        if (after == null) return 0;
        int i = 0;
        while (i < after.length()) {
            int cp = Character.codePointAt(after, i);
            if (isWordCp(cp)) break;
            i += Character.charCount(cp);
        }
        return i + leadWord(after, i);
    }

    /** 1 = the text at the cursor runs right-to-left, 0 = left-to-right, -1 = unknown (no strong letter near the cursor).
     *  Looks at the nearest strong character before the cursor, then after it. */
    public static int rtlAt(CharSequence before, CharSequence after) {
        if (before != null) for (int i = before.length(); i > 0; ) {
            int cp = Character.codePointBefore(before, i);
            int d = strong(cp);
            if (d >= 0) return d;
            if (cp == '\n') break;
            i -= Character.charCount(cp);
        }
        if (after != null) for (int i = 0; i < after.length(); ) {
            int cp = Character.codePointAt(after, i);
            int d = strong(cp);
            if (d >= 0) return d;
            if (cp == '\n') break;
            i += Character.charCount(cp);
        }
        return -1;
    }

    /** 3.1.7: the direction of the paragraph the cursor is in (its first strong letter): 1 = right to left, 0 = left to right,
     *  -1 = none (digits, spaces). The space-hold lens keeps this one direction for the whole hold. */
    public static int paragraphDir(CharSequence all, int cur) {
        if (all == null) return -1;
        int n = all.length();
        cur = Math.max(0, Math.min(n, cur));
        int st = cur;
        while (st > 0 && all.charAt(st - 1) != '\n') st--;
        for (int i = st; i < n; ) {
            int cp = Character.codePointAt(all, i);
            if (cp == '\n') break;
            int d = strong(cp);
            if (d >= 0) return d;
            i += Character.charCount(cp);
        }
        return -1;
    }

    /** 3.1.7: one move of the space-hold lens. visualSteps is the finger's move (+ = right); rtl is the direction fixed when the
     *  hold began. Until 3.1.6 the direction was worked out again at every step from the letter at the cursor, so in an Arabic
     *  sentence ending in an English word («… ثلاثة ok 5») the first step left went back into the Arabic, where «left» now meant
     *  forward, and the next step brought it back: the cursor went back and forth at the border (seen on the emulator about one
     *  hold in four). Returns the new cursor. */
    public static int lensStep(String all, int cur, int visualSteps, boolean words, boolean rtl) {
        cur = Math.max(0, Math.min(all.length(), cur));
        int logical = logical(visualSteps, rtl);
        for (int i = 0; i < Math.abs(logical); i++) {
            int d;
            if (logical > 0) {
                String rest = all.substring(cur);
                d = words ? wordForward(rest) : clusterAfter(rest);
                cur += d;
            } else {
                String pre = all.substring(0, cur);
                d = words ? wordBack(pre) : clusterBefore(pre);
                cur -= d;
            }
            if (d == 0) break;
        }
        return cur;
    }

    static int strong(int cp) {
        byte d = Character.getDirectionality(cp);
        if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return 1;
        if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return 0;
        return -1;
    }

    /** Logical cursor direction for a visual finger step: in right-to-left text moving the finger right moves the cursor
     *  towards the start of the text. */
    public static int logical(int visualSteps, boolean rtl) { return rtl ? -visualSteps : visualSteps; }

    /** What a popup cell or a key shows for a choice: the text itself. A lone haraka is shown alone, with no tatweel line
     *  under it (his words: «علامات تشكيل بدون وجود خط تحت منها»); {@link #loneMark} tells the drawing code to centre it by
     *  its own ink, since a mark sits far above or below the line. */
    public static String display(String s) {
        return s == null ? "" : s;
    }

    /** How a choice shows in the long-press list (3.1.1, like Keyboard Pro): a lone haraka sits on a dotted circle «◌» so each
     *  one is clear; only the mark is typed. Anything else shows as it is. */
    public static String onCircle(String s) { return loneMark(s) ? "\u25CC" + s : display(s); }

    /** True for a string that is one combining mark (a haraka) and nothing else. */
    public static boolean loneMark(String s) {
        if (s == null || s.isEmpty()) return false;
        int cp = s.codePointAt(0);
        return isMark(cp) && Character.charCount(cp) == s.length();
    }

    /** True when a tatweel «ـ» can follow: the character before the cursor (marks skipped) is an Arabic letter that joins
     *  to the next one, or another «ـ». */
    public static boolean canStretch(CharSequence before) {
        if (before == null) return false;
        int i = before.length();
        while (i > 0 && isMark(before.charAt(i - 1))) i--;
        if (i == 0) return false;
        char ch = before.charAt(i - 1);
        if (ch == '\u0640') return true;
        return ch >= '\u0620' && ch <= '\u064A' && "\u0621\u0622\u0623\u0624\u0625\u0627\u0629\u062F\u0630\u0631\u0632\u0648".indexOf(ch) < 0;
    }

    /** Length (in chars) of the last character cluster of s: a whole emoji (skin tone, joined people, flags, keycaps), or a
     *  letter with its marks. Done by hand so it is the same on every Android version. */
    public static int lastCluster(String s) {
        if (s == null || s.isEmpty()) return 0;
        int i = s.length();
        int cp = s.codePointBefore(i);
        i -= Character.charCount(cp);
        // regional-indicator pair = one flag
        if (isRegional(cp) && i > 0 && isRegional(s.codePointBefore(i))) return s.length() - (i - Character.charCount(s.codePointBefore(i)));
        while (i > 0) {
            int prev = s.codePointBefore(i);
            if (isExtend(cp)) {              // cp extends prev (tone, VS16, keycap, tag, mark): take prev too
                i -= Character.charCount(prev);
                cp = prev;
                continue;
            }
            if (prev == 0x200D) {            // ZWJ: the emoji before it is part of this one
                i -= Character.charCount(prev);
                if (i == 0) break;
                cp = s.codePointBefore(i);
                i -= Character.charCount(cp);
                continue;
            }
            break;
        }
        return s.length() - i;
    }

    private static boolean isExtend(int cp) {
        return (cp >= 0x1F3FB && cp <= 0x1F3FF) || cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3 || (cp >= 0xE0020 && cp <= 0xE007F)
                || isMark(cp);
    }
}
