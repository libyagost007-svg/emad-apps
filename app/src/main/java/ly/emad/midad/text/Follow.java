package ly.emad.midad.text;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/** 3.1.15 his words «بعد نكتب جملة كاتبها قبل طول يطلعلي كلمة اللي بعدها»: which word came after the last two and the last three
 *  words of what he wrote (a small n-gram model, on the phone only). One word back is {@link Learn#after} as before.
 *
 *  <p>What is kept: for each place in a sentence, a 64-bit number made from the two or three words before it, the word that
 *  followed, how many times, and when. The sentences themselves are not kept. Everything lives in flat arrays (an open hash
 *  table), so a look-up is a few steps and the whole table stays under about half a megabyte at its limit ({@link #MAX}); past
 *  the limit the places used least and longest ago go first. Pure Java, every method is synchronized. */
final class Follow {
    static final int MAX = 16000;               // places kept (about a thousand messages of eight words that differ from each other)
    static final int MIN_N = 2, MAX_N = 3;
    private static final int MAGIC = 0x4d464c31;   // MFL1

    static final class P {
        final String word;
        final int n, count;
        final int seq;
        P(String word, int n, int count, int seq) { this.word = word; this.n = n; this.count = count; this.seq = seq; }
    }

    private long[] key = new long[1024];        // 0 = free
    private int[] word = new int[1024], count = new int[1024], when = new int[1024];
    private int used, seq;
    private final ArrayList<String> words = new ArrayList<>();
    private final HashMap<String, Integer> ids = new HashMap<>();   // loose form → place in words
    private final int max;

    Follow() { this(MAX); }

    Follow(int max) { this.max = max; }

    static long hash(List<String> t, int from, int to) {
        long h = 0xcbf29ce484222325L ^ (to - from);
        for (int i = from; i < to; i++) {
            String s = t.get(i);
            for (int k = 0; k < s.length(); k++) h = (h ^ s.charAt(k)) * 0x100000001b3L;
            h = (h ^ 0x1f) * 0x100000001b3L;
        }
        h ^= h >>> 32;
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        return h == 0 ? 1 : h;
    }

    synchronized int size() { return used; }

    synchronized void clear() {
        key = new long[1024]; word = new int[1024]; count = new int[1024]; when = new int[1024];
        used = 0; seq = 0;
        words.clear();
        ids.clear();
    }

    /** The word at place i of the sentence t followed the words before it. */
    synchronized void learn(List<String> t, int i, String normed) {
        if (i < MIN_N || i >= t.size() || normed == null || normed.isEmpty()) return;
        int id = id(normed);
        seq++;
        for (int n = MIN_N; n <= MAX_N && i - n >= 0; n++) add(hash(t, i - n, i), id, 1, seq);
        if (used > max + max / 8) prune(max);
    }

    private int id(String normed) {
        String l = Norm.fold(normed);
        Integer x = ids.get(l);
        if (x != null) { words.set(x, normed); return x; }      // his newest spelling
        words.add(normed);
        ids.put(l, words.size() - 1);
        return words.size() - 1;
    }

    private void add(long k, int w, int c, int s) {
        if ((used + 1) * 2 > key.length) grow(key.length * 2);
        int m = key.length - 1, p = (int) (k & m);
        while (key[p] != 0) {
            if (key[p] == k && word[p] == w) { count[p] += c; when[p] = Math.max(when[p], s); return; }
            p = (p + 1) & m;
        }
        key[p] = k; word[p] = w; count[p] = c; when[p] = s;
        used++;
    }

    private void grow(int cap) {
        long[] k = key; int[] w = word, c = count, s = when;
        key = new long[cap]; word = new int[cap]; count = new int[cap]; when = new int[cap];
        used = 0;
        for (int i = 0; i < k.length; i++) if (k[i] != 0) add(k[i], w[i], c[i], s[i]);
    }

    /** Keeps the n places that count most: each more use is worth 300 words of newer writing. */
    private void prune(int n) {
        long[] v = new long[used];
        int j = 0;
        for (int i = 0; i < key.length; i++) if (key[i] != 0) v[j++] = worth(i);
        Arrays.sort(v);
        long least = v[Math.max(0, v.length - n)];
        keep(i -> worth(i) >= least);
    }

    private long worth(int i) { return when[i] + 300L * Math.min(count[i], 1000); }

    private interface Keep { boolean ok(int i); }

    /** Rebuilds the table and the word list with the places that pass. */
    private void keep(Keep f) {
        long[] k = key; int[] w = word, c = count, s = when;
        List<Integer> ok = new ArrayList<>();
        for (int i = 0; i < k.length; i++) if (k[i] != 0 && f.ok(i)) ok.add(i);
        ArrayList<String> old = new ArrayList<>(words);
        words.clear();
        ids.clear();
        int cap = 1024;
        while (cap < ok.size() * 2 + 2) cap *= 2;
        key = new long[cap]; word = new int[cap]; count = new int[cap]; when = new int[cap];
        used = 0;
        for (int i : ok) add(k[i], id(old.get(w[i])), c[i], s[i]);
    }

    synchronized void forget(String loose) {
        Integer x = ids.get(loose);
        if (x == null) return;
        int id = x;
        int[] w = word;
        keep(i -> w[i] != id);
    }

    /** What followed the last three, then the last two words of t: longest match first, then used most, then newest. */
    synchronized List<P> after(List<String> t) {
        List<P> out = new ArrayList<>();
        int end = t.size();
        for (int n = MAX_N; n >= MIN_N; n--) {
            if (end - n < 0) continue;
            long k = hash(t, end - n, end);
            int m = key.length - 1, p = (int) (k & m), from = out.size();
            for (; key[p] != 0; p = (p + 1) & m) {
                if (key[p] != k) continue;
                String w = words.get(word[p]);
                boolean had = false;
                for (int i = 0; i < from; i++) if (out.get(i).word.equals(w)) { had = true; break; }
                if (!had) out.add(new P(w, n, count[p], when[p]));
            }
            out.subList(from, out.size()).sort((a, b) -> a.count != b.count ? b.count - a.count : b.seq - a.seq);
        }
        return out;
    }

    // ---------------------------------------------------------------- next.bin
    synchronized byte[] save() {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream(64 + used * 18);
            DataOutputStream o = new DataOutputStream(b);
            o.writeInt(MAGIC);
            o.writeInt(seq);
            o.writeInt(words.size());
            for (String w : words) o.writeUTF(w);
            o.writeInt(used);
            for (int i = 0; i < key.length; i++) if (key[i] != 0) {
                o.writeLong(key[i]); o.writeInt(word[i]); o.writeShort(Math.min(count[i], 32000)); o.writeInt(when[i]);
            }
            o.flush();
            return b.toByteArray();
        } catch (java.io.IOException e) { return new byte[0]; }
    }

    /** Adds what the file holds (once at start). A broken or cut file leaves what is there as it was. */
    synchronized void load(byte[] d) {
        if (d == null || d.length < 16) return;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
            if (in.readInt() != MAGIC) return;
            int base = Math.max(0, in.readInt());
            int nw = in.readInt();
            if (nw < 0 || nw > 200000) return;
            String[] w = new String[nw];
            for (int i = 0; i < nw; i++) w[i] = in.readUTF();
            int n = in.readInt();
            if (n < 0 || n > 4 * MAX || in.available() < n * 18L) return;
            long[] k = new long[n]; int[] id = new int[n], c = new int[n], s = new int[n];
            for (int i = 0; i < n; i++) {
                k[i] = in.readLong(); id[i] = in.readInt(); c[i] = Math.max(1, in.readShort()); s[i] = in.readInt();
                if (k[i] == 0 || id[i] < 0 || id[i] >= nw) return;
            }
            for (int i = 0; i < when.length; i++) if (key[i] != 0) when[i] += base;   // learned before the file came in: newer
            seq += base;
            for (int i = 0; i < n; i++) {
                String l = Norm.fold(w[id[i]]);
                Integer x = ids.get(l);
                if (x == null) { words.add(w[id[i]]); x = words.size() - 1; ids.put(l, x); }
                add(k[i], x, c[i], s[i]);
            }
        } catch (java.io.IOException | RuntimeException ignored) { }
    }
}
