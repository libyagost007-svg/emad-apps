package ly.emad.midad.clip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 3.1.13 his words «صورة ملتقطة خليهم تبويب خاص ف الحافظة وحددلي زمان بقاهن ف حافظة»: the rules of the «الصور» tab, kept
 *  apart from the views so they can be tested. A picture (a screenshot or a picture copied in another app) stays for the time
 *  he chose (10 minutes, an hour or a day; an hour unless he changes it), then leaves; a pinned one stays; one he sent leaves
 *  at once (his 3.1.9 rule). Nothing runs to remove them: the panel and a new copy sort them out when they come. */
public final class PicShelf {
    private PicShelf() { }

    public static final String[][] KEEPS = {{"10m", "10 دقائق"}, {"1h", "ساعة"}, {"1d", "يوم"}};
    public static final String DEFAULT_KEEP = "1h";
    /** At most this many pictures show in the tab (the newest). */
    public static final int MAX = 30;
    /** A picture dated more than this ahead of the clock (the clock was set back) counts from when it was first seen. */
    static final long FUTURE_MS = 60_000L;

    public static long keepMs(String v) {
        if ("10m".equals(v)) return 10 * 60_000L;
        if ("1d".equals(v)) return 24 * 3_600_000L;
        return 3_600_000L;
    }

    public static String keepOf(String v) {
        for (String[] k : KEEPS) if (k[0].equals(v)) return v;
        return DEFAULT_KEEP;
    }

    public static final class Entry {
        public final String id;
        public final long time;
        public Entry(String id, long time) { this.id = id; this.time = time; }
    }

    /** What the tab shows (newest first) and what is gone (their own copies can be deleted). */
    public static final class Sorted {
        public final List<Entry> show = new ArrayList<>();
        public final List<Entry> gone = new ArrayList<>();
        /** Time left for each shown, unpinned picture (ms); pinned ones are not in it. */
        public final Map<String, Long> left = new HashMap<>();
        /** The «first seen» times to keep for pictures dated ahead of the clock (all others dropped). */
        public final Map<String, Long> seen = new HashMap<>();
    }

    /** Sorts entries (any order) for now: pinned ones always show; used ones go; the rest show while younger than keepMs.
     *  seen holds the first-seen time of pictures that were dated ahead of the clock. */
    public static Sorted sort(List<Entry> entries, long now, long keepMs, Set<String> pinned, Set<String> used,
                              Map<String, Long> seen) {
        Sorted out = new Sorted();
        List<Entry> l = new ArrayList<>(entries);
        l.sort((a, b) -> Long.compare(b.time, a.time));
        for (Entry e : l) {
            boolean pin = pinned != null && pinned.contains(e.id);
            long base = e.time;
            if (e.time > now + FUTURE_MS) {
                Long s = seen == null ? null : seen.get(e.id);
                base = s != null && s <= now + FUTURE_MS ? s : now;
                out.seen.put(e.id, base);
            }
            long left = base + keepMs - now;
            boolean keep = pin || (!(used != null && used.contains(e.id)) && left > 0);
            if (keep && out.show.size() < MAX) {
                out.show.add(e);
                if (!pin) out.left.put(e.id, Math.min(left, keepMs));
            } else out.gone.add(e);
        }
        return out;
    }

    /** «تختفي بعد …» in formal Arabic, with the right number words. */
    public static String leftText(long ms) {
        long min = (ms + 59_999L) / 60_000L;
        if (ms < 60_000L) return "تختفي بعد أقل من دقيقة";
        if (min < 60) return "تختفي بعد " + count(min, "دقيقة", "دقيقتين", "دقائق");
        long h = (min + 59) / 60;
        if (h < 24) return "تختفي بعد " + count(h, "ساعة", "ساعتين", "ساعات");
        return "تختفي بعد يوم";
    }

    static String count(long n, String one, String two, String few) {
        if (n == 1) return one;
        if (n == 2) return two;
        if (n >= 3 && n <= 10) return n + " " + few;
        return n + " " + one;
    }
}
