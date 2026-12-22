package ly.emad.midad.tools;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.TopBar;

/** Emoji offers in the keyboard's suggestion bar (hooks called by kb.Keyboard): the recent emoji while the symbols page is open
 *  («الإيموجي الأخيرة فوق الرموز», symbols_emoji), ×3 ×5 ×7 of the emoji just typed («تكرار الإيموجي», emoji_repeat), and the
 *  emoji of long-press Enter by «إيموجي زر الإدخال» (enter_emoji_source). Owner: look. */
public final class EmojiBar {
    private EmojiBar() { }

    static final int[] REPEATS = {3, 5, 7};
    private static String last;
    private static final Set<TopBar.Sug> OURS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<TopBar.Sug, Integer> TIMES = new WeakHashMap<>();

    /** An emoji was just typed from the emoji panel: the bar may offer it ×3 ×5 ×7. */
    static void typed(Context c, String emoji) { last = Prefs.b(c, "emoji_repeat", true) ? emoji : null; }

    static void clear() { last = null; }

    /** The emoji that ×3 ×5 ×7 would repeat, if it is still right before the cursor. */
    static String repeatable(Host h) {
        if (last == null) return null;
        String b = h.textBefore(last.length());
        if (!last.equals(b)) { last = null; return null; }
        return last;
    }

    /** Adds the bar's emoji offers when the bar has nothing else to show. */
    public static void offers(Host h, List<TopBar.Sug> out, boolean symbolsPage) {
        if (out == null || !out.isEmpty()) return;
        Context c = h.ctx();
        if (symbolsPage && Prefs.b(c, "symbols_emoji", true) && !h.incognito()) {
            List<String> r = EmojiData.recents(c);
            for (int i = 0; i < Math.min(10, r.size()); i++) {
                TopBar.Sug s = new TopBar.Sug(r.get(i));
                OURS.add(s);
                out.add(s);
            }
            if (!out.isEmpty()) return;
        }
        String e = repeatable(h);
        if (e == null) return;
        for (int n : REPEATS) {
            TopBar.Sug s = new TopBar.Sug(e);
            s.label = e + " ×" + n;
            OURS.add(s);
            TIMES.put(s, n);
            out.add(s);
        }
    }

    /** A tap on one of our offers (true), or on another suggestion (false: not handled). */
    public static boolean onTap(Host h, TopBar.Sug s) {
        if (s == null || !OURS.contains(s)) return false;
        Integer n = TIMES.get(s);
        if (n == null) {
            h.commit(s.word);
            if (!h.incognito()) EmojiData.record(h.ctx(), s.word);
            return true;
        }
        repeat(h, s.word, n);
        return true;
    }

    /** Writes emoji n times in all, counting the one already before the cursor. */
    static void repeat(Host h, String emoji, int n) {
        int k = n;
        if (emoji.equals(h.textBefore(emoji.length()))) k--;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < k; i++) b.append(emoji);
        last = null;
        if (b.length() > 0) h.commit(b.toString());
    }

    /** Emoji for long-press Enter: the last 5 used, or the first five of the emoji row («صف الإيموجي»). */
    public static String[] enterEmoji(Context c) {
        EmojiData.load(c);
        List<String> out = new ArrayList<>();
        if (Prefs.i(c, "enter_emoji_source", 0) == 1) {
            for (String e : EmojiSettings.rowCustom(c)) { if (out.size() >= 5) break; if (!out.contains(e)) out.add(e); }
            for (String e : EmojiData.topRow(c, 10)) { if (out.size() >= 5) break; if (!out.contains(e)) out.add(e); }
        } else {
            for (String e : EmojiData.recents(c)) { if (out.size() >= 5) break; out.add(e); }
            for (String e : new String[]{"😂", "❤️", "👍", "🙏", "😍"}) { if (out.size() >= 5) break; if (!out.contains(e)) out.add(e); }
        }
        return out.toArray(new String[0]);
    }
}
