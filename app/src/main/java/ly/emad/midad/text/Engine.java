package ly.emad.midad.text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.TextLogic;

/** The suggestion logic, free of Android calls so it is unit-tested on the JVM; {@link Suggest} feeds it the word lists from the
 *  app's assets and saves what it learns. Word lists may arrive later ({@link #setLists}); until then it answers with his phrases
 *  and what he taught it.
 *
 *  <p>Order of the bar for a word being typed: his phrases whose shortcut equals the word (kind PHRASE) → words he picked before
 *  for the same first letters (prefix learning) → the right spelling when the word looks like a slip (kind CORRECTION; only offered, the
 *  keyboard never puts it in by itself since 3.1.16) → dictionary and his own words by score. After a space: the next word, from
 *  what he wrote before and from the Libyan phrases — nothing when neither knows the previous word. */
public final class Engine implements Suggester {
    private volatile Lex ar = Lex.EMPTY, en = Lex.EMPTY;
    final Learn learn = new Learn();
    /** 3.1.15: what followed the last two and three words in the sentences he wrote. */
    final Follow follow = new Follow();
    /** The next-word setting at the last call (typed() gets no settings). */
    private volatile boolean lastNext = true;
    private volatile Runnable onSentence;
    private final Phrases phrases = new Phrases();
    private volatile Runnable onChange;
    /** The text before the cursor at the last call, to find the word before the one he finished or picked. */
    private volatile String lastBefore = "";
    /** The phrase setting at the last call (null = not set: his example only). */
    private volatile String lastPhrases;
    /** The Libyan regions at the last call. */
    private volatile int lastMask = Lex.EAST | Lex.WEST;

    private String phrasesOf(Prefs.Src src) {
        String raw = src.s(Prefs.PHRASES, null);
        lastPhrases = raw;
        return raw;
    }

    void setLists(Lex arabic, Lex english) {
        if (arabic != null) ar = arabic;
        if (english != null) en = english;
    }

    Lex arabic() { return ar; }

    Lex english() { return en; }

    /** Called after anything was learned (the wrapper saves learn.json a moment later). */
    public void setOnChange(Runnable r) { onChange = r; }

    public String saveJson() { return learn.toJson(); }

    public void loadJson(String json) { learn.load(json); }

    /** 3.1.15: called after a sentence taught something (the wrapper saves next.bin when the keyboard closes, not on every word). */
    public void setOnSentence(Runnable r) { onSentence = r; }

    public byte[] saveSentences() { return follow.save(); }

    public void loadSentences(byte[] d) { follow.load(d); }

    /** 3.1.15 «مسح ما تعلّمه»: the sentences (what follows what), and with all = true his words, picks and undone corrections too.
     *  His saved phrases and settings are not learned things and stay. */
    public void clearLearned(boolean all) {
        follow.clear();
        if (all) learn.clear(); else learn.clearPairs();
        lastBefore = "";
    }

    /** {@link SentenceTracker}: the word at place i followed the ones before it. prev = the word before, when their pair isn't
     *  learned yet. */
    void followed(List<String> keys, int i, String word, String prev) {
        if (!lastNext || phrases.isTrigger(lastPhrases, word)) return;
        follow.learn(keys, i, word);
        if (prev != null) { learn.pair(prev, word); changed(); }
        Runnable r = onSentence;
        if (r != null) try { r.run(); } catch (Throwable ignored) { }
    }

    /** The last word of a message, which no space ended: one of his words like the others. */
    void lastWord(String word) {
        if (phrases.isTrigger(lastPhrases, word)) return;
        if (!waits(word)) learn.typed(word);
        changed();
    }

    /** 3.1.16: he left a word that looks like a slip of a common word. The first time it waits, so a slip doesn't come back from
     *  its first letters and its right spelling is offered again; the second time he means it and it is one of his words. */
    private boolean waits(String word) {
        String n = Norm.norm(word), l = Norm.fold(n);
        if (learn.isUserWord(l)) return false;
        return correction(lastPhrases, word, lexFor(n), lastMask) != null && learn.firstDoubt(l);
    }

    boolean known(String loose, String word) { return lexFor(word).hasLoose(loose) || learn.isUserWord(loose); }

    private void changed() {
        Runnable r = onChange;
        if (r != null) try { r.run(); } catch (Throwable ignored) { }
    }

    static int mask(Prefs.Src src) {
        return (src.b(Prefs.LY_EAST, true) ? Lex.EAST : 0) | (src.b(Prefs.LY_WEST, true) ? Lex.WEST : 0);
    }

    private Lex lexFor(String w) { return Norm.latinFirst(w) ? en : ar; }

    // ================================================================== suggestions
    private static final class Cand {
        final String word;
        double score;
        Cand(String word, double score) { this.word = word; this.score = score; }
    }

    private volatile EmojiSuggest emoji;

    /** 3.1.6: the emoji and flag list (loaded in the background with the dictionaries). */
    public void setEmoji(EmojiSuggest e) { emoji = e; }

    /** The words, then (3.1.6) one emoji or flag for the word just typed, in the last place when the bar is full. */
    @Override public List<Sug> suggest(Prefs.Src src, CharSequence before, String lang) {
        List<Sug> out = suggestWords(src, before, lang);
        EmojiSuggest em = emoji;
        if (em == null || !src.b(Prefs.EMOJI_SUG, true) || before == null || before.length() == 0) return out;
        List<String> found = em.find(before, 1);
        if (found.isEmpty()) return out;
        int max = Math.max(1, Math.min(7, src.i(Prefs.SUG_COUNT, 3)));
        List<Sug> l = new ArrayList<>(out);
        if (l.size() >= max) {
            // the emoji takes the last plain word's place; his phrases and the right spelling stay
            for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).kind == Sug.WORD) { l.remove(i); break; }
            if (l.size() >= max) return out;
        }
        l.add(new Sug(found.get(0), Sug.EMOJI));
        return l;
    }

    private List<Sug> suggestWords(Prefs.Src src, CharSequence before, String lang) {
        String b = before == null ? "" : before.toString();
        lastBefore = b;
        boolean next = src.b(Prefs.NEXT_WORD, true);
        lastNext = next;
        int mask = mask(src);
        lastMask = mask;
        int max = Math.max(1, Math.min(7, src.i(Prefs.SUG_COUNT, 3)));
        List<Sug> out = new ArrayList<>(max);
        HashSet<String> seen = new HashSet<>();
        String typed = TextLogic.currentWord(b);
        if (typed.isEmpty()) {
            if (next) nextWords(src, b, max, out, seen);
            Sug left = fixOfLast(src, b, mask);
            if (left != null) {
                // the word he just left may be a slip: its right spelling, only offered. What he wrote after that word before
                // stays first; a guess from the lists doesn't.
                int at = !out.isEmpty() && (!fromSentences(src, b).isEmpty() || !learn.after(Norm.loose(left.data)).isEmpty()) ? 1 : 0;
                if (at < max) {
                    out.removeIf(s -> s.text.equals(left.text));
                    if (out.size() >= max) out.remove(out.size() - 1);
                    out.add(Math.min(at, out.size()), left);
                }
            }
            return out;
        }
        for (String p : phrases.match(phrasesOf(src), typed)) {
            if (out.size() >= max) return out;
            out.add(new Sug(p, Sug.PHRASE));
        }
        String n = Norm.norm(typed), l = Norm.fold(n);
        if (l.isEmpty() || out.size() >= max) return out;
        seen.add(l); // never offer exactly what he typed
        Lex lex = lexFor(n);
        // 3.1.15: in a sentence he wrote before, the word that came here comes first («ورحمة الله و» → «وبركاته»)
        if (next) {
            int room = Math.max(1, Math.min(2, max - 1)), took = 0;
            for (Cand c : fromSentences(src, b.substring(0, b.length() - typed.length()))) {
                if (took >= room || out.size() >= max) break;
                if (Norm.fold(c.word).startsWith(l) && seen.add(Norm.fold(c.word))) { out.add(new Sug(Norm.matchCase(typed, c.word), Sug.WORD)); took++; }
            }
            if (out.size() >= max) return out;
        }
        // prefix learning: what he tapped before for these first letters comes first
        if (src.b(Prefs.PREFIX_LEARN, true) && l.length() >= 2)
            for (String w : learn.picksFor(l)) {
                if (out.size() >= max) return out;
                if (seen.add(Norm.fold(w))) out.add(new Sug(Norm.matchCase(typed, w), Sug.WORD));
            }
        // 3.1.3: his own words from the first letter (newest first) take up to two places, the rest stays for the dictionary
        if (src.b(Prefs.PREFIX_LEARN, true)) {
            int room = Math.max(1, Math.min(2, max - 1)), took = 0;
            for (Learn.W w : learn.recent(l, 8)) {
                if (took >= room || out.size() >= max) break;
                if (seen.add(Norm.fold(w.word))) { out.add(new Sug(Norm.matchCase(typed, w.word), Sug.WORD)); took++; }
            }
            if (out.size() >= max) return out;
        }
        String fix = fix(src, typed, b, lang);
        // a clear slip (it starts no word): the right spelling here; a word that starts other words gets it last (below)
        boolean starts = lex.hasPrefix(l, true) || learn.hasUserPrefix(l);
        if (fix != null && !starts && seen.add(Norm.fold(fix))) {
            out.add(new Sug(fix, Sug.CORRECTION));
            if (out.size() >= max) return out;
        }
        List<Cand> rk = ranked(lex, n, l, prevWord(b, typed.length()), mask, max + 8);
        // words already written in this field, starting with these letters, come first among the plain words
        List<String> ctx = contextWords(b, 1);
        if (!ctx.isEmpty()) {
            HashMap<String, Cand> byKey = new HashMap<>();
            for (Cand c : rk) byKey.put(Norm.fold(c.word), c);
            for (String w : new java.util.LinkedHashSet<>(ctx)) {
                if (!w.startsWith(l) || w.equals(l)) continue;
                Cand c = byKey.get(w);
                if (c == null) { c = new Cand(originalOf(b, w), Math.log1p(lex.freqOf(w, mask))); byKey.put(w, c); rk.add(c); }
                c.score += 9;
            }
            rk.sort((a, z) -> a.score != z.score ? Double.compare(z.score, a.score) : a.word.compareTo(z.word));
        }
        for (Cand c : rk) {
            if (out.size() >= max) break;
            if (seen.add(Norm.fold(c.word))) out.add(new Sug(Norm.matchCase(typed, c.word), Sug.WORD));
        }
        // the letters so far also start other words («خارس» → «خارسين»): when those are rare beside the fix, it takes the last
        // place; a common word still being typed keeps its completions
        if (fix != null && starts && l.length() >= 4 && seen.add(Norm.fold(fix)) && worth(lex, fix, rk, mask)) {
            if (out.size() >= max) out.remove(out.size() - 1);
            out.add(new Sug(fix, Sug.CORRECTION));
        }
        return out;
    }

    private static boolean worth(Lex lex, String fix, List<Cand> rk, int mask) {
        int best = 0;
        for (Cand c : rk) best = Math.max(best, lex.freqOf(c.word, mask));
        return lex.freqOf(Norm.norm(fix), mask) >= (long) best * WORTH;
    }

    static final int WORTH = 20;

    /** 3.1.16 his words «نبيش يصحح لما نضغط سبيس نبيه يقترح فقط»: right after a space or a full stop, the right spelling of the word
     *  he just left, when it looks like a slip. */
    private Sug fixOfLast(Prefs.Src src, String b, int mask) {
        String end = ending(b);
        if (end.isEmpty()) return null;
        String word = TextLogic.currentWord(b.substring(0, b.length() - end.length()));
        if (word.isEmpty()) return null;
        String f = fix(src, word, b, null);
        return f == null ? null : new Sug(f, Sug.CORRECTION, word, end, 0);
    }

    /** What ended the last word of b: a space, one punctuation mark, or the mark and a space. Empty = something else. */
    static String ending(String b) {
        int i = b.length();
        if (i > 0 && b.charAt(i - 1) == ' ') i--;
        if (i > 0 && TextLogic.isEndPunct(b.substring(i - 1, i))) i--;
        return b.substring(i);
    }

    /** Words starting with the typed word (loose l), best first: frequency, his own words higher, the word that usually follows
     *  the previous one much higher. */
    private List<Cand> ranked(Lex lex, String n, String l, String prev, int mask, int k) {
        HashMap<String, Cand> m = new HashMap<>();
        // the k most common dictionary words with this prefix
        String[] topW = new String[k];
        double[] topS = new double[k];
        int cnt = 0;
        int[] few = l.length() <= 2 ? lex.top(l, mask) : null; // a short prefix: its most common words, cached
        int from = few != null ? 0 : lex.lower(l);
        for (int q = from; ; q++) {
            int i;
            if (few != null) { if (q >= few.length) break; i = few[q]; }
            else { if (q >= lex.size() || !lex.key[q].startsWith(l)) break; i = q; }
            int f = lex.freq(i, mask);
            if (f < 0) continue;
            double s = Math.log1p(f) - (lex.word[i].startsWith(n) ? 0 : 0.3);
            if (cnt == k && s <= topS[k - 1]) continue;
            int j = cnt < k ? cnt++ : k - 1;
            while (j > 0 && topS[j - 1] < s) { topS[j] = topS[j - 1]; topW[j] = topW[j - 1]; j--; }
            topS[j] = s; topW[j] = lex.word[i];
        }
        for (int i = 0; i < cnt; i++) {
            String key = Norm.fold(topW[i]);
            Cand c = m.get(key);
            if (c == null || c.score < topS[i]) m.put(key, new Cand(topW[i], topS[i]));
        }
        // his own words rank higher
        for (Learn.W w : learn.userWords(l, 60)) {
            String key = Norm.fold(w.word);
            Cand c = m.get(key);
            if (c == null) m.put(key, c = new Cand(w.word, Math.log1p(lex.freqOf(w.word, mask))));
            c.score += 1 + Math.log1p(w.count);
        }
        if (prev != null) {
            String pl = Norm.loose(prev);
            for (Learn.W w : learn.after(pl)) {
                String key = Norm.fold(w.word);
                if (!key.startsWith(l)) continue;
                Cand c = m.get(key);
                if (c == null) m.put(key, c = new Cand(w.word, Math.log1p(lex.freqOf(w.word, mask))));
                c.score += 14 + 2 * Math.log1p(w.count);
            }
            Lex.Next[] nx = lex.next(pl);
            if (nx != null) for (Lex.Next x : nx) {
                if ((x.reg & mask) == 0) continue;
                String key = Norm.fold(x.word);
                if (!key.startsWith(l)) continue;
                Cand c = m.get(key);
                if (c == null) m.put(key, c = new Cand(x.word, Math.log1p(lex.freqOf(x.word, mask))));
                c.score += 3 + Math.log1p(x.weight);
            }
        }
        List<Cand> l2 = new ArrayList<>(m.values());
        l2.sort((a, b) -> a.score != b.score ? Double.compare(b.score, a.score) : a.word.compareTo(b.word));
        return l2;
    }

    /** After a space: the words that follow the previous word (his own pairs first, then the Libyan phrases). */
    private void nextWords(Prefs.Src src, String b, int max, List<Sug> out, HashSet<String> seen) {
        int end = b.length();
        int i = end;
        while (i > 0 && b.charAt(i - 1) == ' ') i--;
        if (i == end || i == 0) return; // not right after a space, or nothing before
        // 3.1.15: the sentences he wrote before come first: what followed the last three words, then the last two (also over a
        // comma and a number, which the single-word way below doesn't cross)
        List<Cand> told = fromSentences(src, b);
        String prev = TextLogic.currentWord(b.substring(0, i));
        if (prev.isEmpty() || !Norm.learnable(prev)) { offer(told, max, out, seen); return; }
        String prev2 = prevWord(b.substring(0, i), prev.length());
        String pl = Norm.loose(prev);
        Lex lex = lexFor(prev);
        int mask = mask(src);
        HashMap<String, Cand> m = new HashMap<>();
        for (Cand c : told) m.put(Norm.fold(c.word), c);
        for (Learn.W w : learn.after(pl)) {
            if (m.containsKey(Norm.fold(w.word))) continue;
            Cand c = new Cand(w.word, 20 + 2 * Math.log1p(w.count) + w.seq * 1e-12);
            m.put(Norm.fold(w.word), c);
        }
        if (prev2 != null) {
            Lex.Next[] nx2 = lex.next2(Norm.loose(prev2), pl);
            if (nx2 != null) for (Lex.Next x : nx2) {
                if ((x.reg & mask) == 0) continue;
                Cand c = m.computeIfAbsent(Norm.fold(x.word), k -> new Cand(x.word, 0));
                c.score += 12 + Math.log1p(x.weight);
            }
        }
        Lex.Next[] nx = lex.next(pl);
        if (nx != null) for (Lex.Next x : nx) {
            if ((x.reg & mask) == 0) continue;
            Cand c = m.computeIfAbsent(Norm.fold(x.word), k -> new Cand(x.word, 0));
            c.score += 8 + Math.log1p(x.weight) + Math.log1p(lex.freqOf(x.word, mask)) * 0.05;
        }
        // this field first: what followed the same word (and the same two words) earlier in what he is writing now
        List<String> ctx = contextWords(b.substring(0, i), 1);
        String p2 = prev2 == null ? null : Norm.loose(prev2);
        for (int q = 0; q + 1 < ctx.size(); q++) {
            if (!ctx.get(q).equals(pl)) continue;
            String nxt = ctx.get(q + 1);
            Cand c = m.computeIfAbsent(Norm.fold(nxt), k -> new Cand(originalOf(b, nxt), 0));
            c.score += 26;
            if (p2 != null && q > 0 && ctx.get(q - 1).equals(p2)) c.score += 10;
        }
        List<Cand> l = new ArrayList<>(m.values());
        l.sort((a, c) -> a.score != c.score ? Double.compare(c.score, a.score) : a.word.compareTo(c.word));
        offer(l, max, out, seen);
    }

    private static void offer(List<Cand> l, int max, List<Sug> out, HashSet<String> seen) {
        for (Cand c : l) {
            if (out.size() >= max) break;
            if (seen.add(Norm.fold(c.word))) out.add(new Sug(Norm.matchCase(null, c.word), Sug.WORD));
        }
    }

    /** 3.1.15: the words that followed the last three / two words of b in what he wrote before and in his saved phrases, best
     *  first. Empty when he never wrote them: a new sentence gets nothing from here. */
    private List<Cand> fromSentences(Prefs.Src src, String b) {
        List<Cand> l = new ArrayList<>();
        Tokens t = Tokens.of(b, SentenceTracker.LOOK);
        if (t.size() < Follow.MIN_N) return l;
        HashMap<String, Cand> m = new HashMap<>();
        for (Follow.P p : follow.after(t.keys))
            m.put(Norm.fold(p.word), new Cand(p.word, (p.n == 3 ? 60 : 42) + 2 * Math.log1p(p.count) + p.seq * 1e-9));
        for (Follow.P p : phrases.follow(phrasesOf(src)).after(t.keys)) {
            Cand c = m.computeIfAbsent(Norm.fold(p.word), k -> new Cand(p.word, 0));
            c.score = Math.max(c.score, p.n == 3 ? 50 : 40);
        }
        l.addAll(m.values());
        l.sort((a, c) -> a.score != c.score ? Double.compare(c.score, a.score) : a.word.compareTo(c.word));
        return l;
    }

    /** The words written before in this field (loose, in order), without the last `skip` words (the ones being typed or just
     *  ended). Used so the talk he is in counts first (his words: «يعرف كلمة الاولي شن تخص ويتوقع عليها»). */
    static List<String> contextWords(String b, int skip) {
        List<String> l = new ArrayList<>();
        if (b == null || b.isEmpty()) return l;
        StringBuilder w = new StringBuilder();
        for (int i = 0; i <= b.length(); i++) {
            char ch = i < b.length() ? b.charAt(i) : ' ';
            if (Character.isLetter(ch) || Character.getType(ch) == Character.NON_SPACING_MARK) w.append(ch);
            else if (w.length() > 0) { String x = w.toString(); if (Norm.learnable(x)) l.add(Norm.loose(x)); w.setLength(0); }
        }
        for (int i = 0; i < skip && !l.isEmpty(); i++) l.remove(l.size() - 1);
        return l;
    }

    /** The word before the word being typed (typedLen chars at the end of b), when only spaces separate them; else null. */
    static String prevWord(String b, int typedLen) {
        int i = b.length() - typedLen;
        if (i <= 0) return null;
        int j = i;
        while (j > 0 && b.charAt(j - 1) == ' ') j--;
        if (j == i || j == 0) return null;
        String p = TextLogic.currentWord(b.substring(0, j));
        return p.isEmpty() || !Norm.learnable(p) ? null : p;
    }

    // ================================================================== the right spelling (only offered, never put in by itself)
    @Override public boolean knownPrefix(String prefix) {
        String n = Norm.norm(prefix), l = Norm.fold(n);
        if (l.isEmpty()) return true;
        return lexFor(n).hasPrefix(l, false) || learn.hasUserPrefix(l) || learn.isUserWord(l);
    }

    /** The right spelling to offer for word (being typed or just left at the end of before), or null. Never for a Libyan word, a
     *  word he picked or wrote before, a phrase shortcut, or a word with digits/latin in Arabic. */
    String fix(Prefs.Src src, String word, CharSequence before, String lang) {
        if (word == null || !src.b(Prefs.SUGGEST_FIX, true)) return null;
        String n = Norm.norm(word);
        // he already wrote this word earlier in the same text: it is meant (his case: «مرات متعمد نكتب خارس … يفهم من خلال موضوع
        // الي نتكلم فيه»)
        if (before != null && contextWords(before.toString(), 1).contains(Norm.loose(word))) return null;
        String fix = correction(phrasesOf(src), word, lexFor(n), mask(src));
        return fix == null ? null : Norm.matchCase(word, fix);
    }

    /** The fix for word, or null: only Arabic-only or English-only words of 3+ letters that are not Libyan, not his, not a
     *  shortcut and not rejected before. */
    private String correction(String rawPhrases, String word, Lex lex, int mask) {
        boolean arabic = Norm.isArabicWord(word);
        if (!arabic && !Norm.isLatinWord(word)) return null;
        if (!arabic) { // English: lower case or Capitalised only (no acronyms, no iPhone)
            for (int i = 1; i < word.length(); i++) if (Character.isUpperCase(word.charAt(i))) return null;
        }
        String n = Norm.norm(word), l = Norm.fold(n);
        if (l.length() < 3) return null;
        if (lex != (arabic ? ar : en) || lex.size() == 0) return null;
        if (phrases.isTrigger(rawPhrases, word)) return null;
        if (learn.isUserWord(l) || learn.isRejected(l) || learn.isPicked(l)) return null;
        if (lex.isLibyan(l)) return null;
        // a word of the lists, in any hamza/ة/ى spelling, is left alone (spelling is not a typo)
        if (lex.hasLoose(l)) return null;
        int own = 0;
        if (arabic) {
            Correct.Known k = s -> {
                if (lex.isLibyan(s) || learn.isUserWord(s)) return Integer.MAX_VALUE;
                int f = 0;
                for (int i = lex.lower(s); i < lex.size() && lex.key[i].equals(s); i++) f = Math.max(f, lex.gen[i]);
                return f;
            };
            int ff = Correct.formFreq(l, k);
            if (ff == Integer.MAX_VALUE) return null;
            own = ff;
        }
        return Correct.fix(lex, n, mask, arabic, own);
    }

    // ================================================================== learning
    @Override public void picked(Prefs.Src src, String typed, String word, String lang) {
        if (word == null) return;
        String w = Norm.norm(word).trim();
        if (w.isEmpty() || w.indexOf(' ') >= 0 || !Norm.learnable(w)) return;
        if (phrases.isTrigger(phrasesOf(src), w)) return;
        String t = typed == null ? "" : typed;
        String b = lastBefore;
        String prev;
        if (t.isEmpty()) {
            int i = b.length();
            while (i > 0 && b.charAt(i - 1) == ' ') i--;
            prev = i < b.length() && i > 0 ? TextLogic.currentWord(b.substring(0, i)) : null;
            if (prev != null && (prev.isEmpty() || !Norm.learnable(prev))) prev = null;
        } else {
            prev = TextLogic.currentWord(b).equals(t) ? prevWord(b, t.length()) : null;
        }
        learn.typed(w);
        if (!t.isEmpty()) learn.undoubt(Norm.loose(t));
        if (src.b(Prefs.PREFIX_LEARN, true)) learn.pick(pickKeys(t, w), w);
        if (prev != null && src.b(Prefs.NEXT_WORD, true)) learn.pair(Norm.norm(prev), w);
        lastBefore = "";
        changed();
    }

    /** Keys a pick is kept under: the word's first two letters, and the longer prefix he had typed. */
    static List<String> pickKeys(String typed, String word) {
        List<String> l = new ArrayList<>(2);
        String w = Norm.loose(word), t = Norm.loose(typed == null ? "" : typed);
        if (w.length() < 2) return l;
        l.add(w.substring(0, 2));
        if (t.length() > 2 && t.length() < w.length() && w.startsWith(t)) l.add(t);
        return l;
    }

    @Override public boolean typed(String word, String lang) {
        if (word == null || !Norm.learnable(word)) return true;
        String b = lastBefore;
        String w = Norm.norm(word);
        // a shortcut of his is not a word to learn (typed() gets no settings: the phrase setting seen last decides)
        if (phrases.isTrigger(lastPhrases, word)) return true;
        if (waits(word)) { lastBefore = ""; changed(); return false; }
        String prev = TextLogic.currentWord(b).equals(word) ? prevWord(b, word.length()) : null;
        learn.typed(w);
        if (prev != null && lastNext) learn.pair(Norm.norm(prev), w);
        lastBefore = "";
        changed();
        return true;
    }

    @Override public void forget(String word) {
        if (word == null || word.isEmpty()) return;
        learn.forget(Norm.norm(word));
        follow.forget(Norm.loose(word));
        lastBefore = "";
        changed();
    }

    /** The word as he wrote it in b (his spelling, not the loose key), else the loose key itself. */
    static String originalOf(String b, String loose) {
        if (b == null) return loose;
        StringBuilder w = new StringBuilder();
        String found = null;
        for (int i = 0; i <= b.length(); i++) {
            char ch = i < b.length() ? b.charAt(i) : ' ';
            if (Character.isLetter(ch) || Character.getType(ch) == Character.NON_SPACING_MARK) w.append(ch);
            else if (w.length() > 0) { String x = w.toString(); if (Norm.loose(x).equals(loose)) found = x; w.setLength(0); }
        }
        return found == null ? loose : found;
    }
}
