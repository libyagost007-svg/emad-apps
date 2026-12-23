package ly.emad.midad.clip;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The clipboard's ordering rules, free of Android (tested on the JVM). His words:
 *  «الحافظة فيها تثبيت نصوص منسوخة وترتيبهم ومدة بقاءها ولما تنتهي مدة يبدأ كيتب عالقديمة الجديدة /
 *   آخر نسخ منسوخ يظهر فوق المثبتة وبمجرد لقصه ينزل تحت حسب ترتيب».
 *  <ul>
 *  <li>{@code items}: unpinned copies, newest first. At most {@code max}: a new copy overwrites (removes) the oldest unpinned one.
 *      Unpinned items older than {@code keep} disappear.</li>
 *  <li>{@code pinned}: his order (drag to reorder); never expire, never overwritten, never counted in {@code max}.</li>
 *  <li>{@code latest}: id of the newest copy («آخر نسخ»), shown ABOVE the pinned section until it is pasted; then it shows in its
 *      normal place (the top of the newest-first list, or its place among the pinned ones).</li>
 *  <li>Copying a text that is already there moves it to the top (no duplicates); a pinned text stays pinned and in its place and
 *      becomes the «آخر نسخ». Empty or whitespace-only text is ignored.</li>
 *  <li>Pinning, unpinning or deleting the «آخر نسخ» item ends its «آخر نسخ» status (he acted on it; it drops into its place).
 *      A new pin goes to the top of the pinned list; an unpinned item goes to the top of the copies, its time counted from now.</li>
 *  </ul> */
public final class ClipRules {

    public static final class Item {
        public final String id;
        public final String text;
        public long time;          // last copy time (ms)
        public boolean pinned;

        public Item(String id, String text, long time, boolean pinned) {
            this.id = id;
            this.text = text;
            this.time = time;
            this.pinned = pinned;
        }

        @Override public String toString() { return (pinned ? "*" : "") + text; }
    }

    /** What the panel shows, in order. */
    public static final class View {
        public Item latest;                                   // null when there is no unpasted newest copy
        public final List<Item> pinned = new ArrayList<>();   // his order, without the latest
        public final List<Item> rest = new ArrayList<>();     // unpinned, newest first, without the latest

        /** All items in display order: latest, pinned, rest. */
        public List<Item> all() {
            List<Item> l = new ArrayList<>();
            if (latest != null) l.add(latest);
            l.addAll(pinned);
            l.addAll(rest);
            return l;
        }
    }

    public final List<Item> items = new ArrayList<>();
    public final List<Item> pinned = new ArrayList<>();
    public String latest;
    private long seq;

    // ------------------------------------------------------------------ keep durations
    public static final long HOUR = 3_600_000L, DAY = 24 * HOUR;

    /** clip_keep value → ms ({@link Long#MAX_VALUE} = forever). Unknown values use the default 7 days. */
    public static long keepMs(String v) {
        if (v == null) return 7 * DAY;
        switch (v) {
            case "1h": return HOUR;
            case "1d": return DAY;
            case "3d": return 3 * DAY;
            case "7d": return 7 * DAY;
            case "30d": return 30 * DAY;
            case "forever": return Long.MAX_VALUE;
            default: return 7 * DAY;
        }
    }

    /** clip_max clamped to 10..200 (default 50). */
    public static int clampMax(int v) { return Math.max(10, Math.min(200, v)); }

    static boolean blank(String s) {
        if (s == null) return true;
        for (int i = 0; i < s.length(); i++) if (!Character.isWhitespace(s.charAt(i)) && !Character.isSpaceChar(s.charAt(i))) return false;
        return true;
    }

    static boolean expired(Item it, long now, long keep) {
        return keep != Long.MAX_VALUE && now - it.time > keep;
    }

    // ------------------------------------------------------------------ changes
    /** A new copy. Returns the item now at the top, or null when ignored. */
    public Item copied(String text, long now, int max, long keep) {
        if (blank(text)) return null;
        Item hit = find(pinned, text);
        Item top;
        if (hit != null) {
            hit.time = now;
            top = hit;
        } else {
            hit = find(items, text);
            if (hit != null) {
                items.remove(hit);
                hit.time = now;
                items.add(0, hit);
                top = hit;
            } else {
                top = new Item(newId(now), text, now, false);
                items.add(0, top);
            }
        }
        latest = top.id;
        prune(now, max, keep);
        return top;
    }

    /** Something was pasted: id = the item pasted, or null = "the newest copy was pasted" (the paste key / system paste). */
    public void pasted(String id) {
        if (latest == null) return;
        if (id == null || id.equals(latest)) latest = null;
    }

    /** A text he typed in to keep (his words: «تثبيت نصوص سوا بادخال مني»): it goes to the top of the pinned list; a text that is
     *  already there is pinned in place (no duplicates). Returns false for an empty text. Not a copy: «آخر نسخ» stays as it is. */
    public boolean addPinned(String text, long now) {
        if (blank(text)) return false;
        Item p = find(pinned, text);
        if (p != null) { pinned.remove(p); pinned.add(0, p); return true; }
        Item it = find(items, text);
        if (it != null) return pin(it.id);
        it = new Item(newId(now), text, now, true);
        pinned.add(0, it);
        return true;
    }

    public boolean pin(String id) {
        Item it = find(items, id, true);
        if (it == null) return false;
        items.remove(it);
        it.pinned = true;
        pinned.add(0, it);           // a new pin goes to the top of his pinned list
        if (id.equals(latest)) latest = null;
        return true;
    }

    public boolean unpin(String id, long now, int max, long keep) {
        Item it = find(pinned, id, true);
        if (it == null) return false;
        pinned.remove(it);
        it.pinned = false;
        // back to the top of the newest-first list, counted from now (an old item must not vanish the moment he unpins it)
        it.time = now;
        items.add(0, it);
        if (id.equals(latest)) latest = null;
        prune(now, max, keep);
        return true;
    }

    public boolean delete(String id) {
        Item it = byId(id);
        if (it == null) return false;
        items.remove(it);
        pinned.remove(it);
        if (id.equals(latest)) latest = null;
        return true;
    }

    /** 🗑 in the clipboard (3.1.1): every copy goes except the pinned ones. True when something went. */
    public boolean clearUnpinned() {
        boolean any = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (pinned.contains(it)) continue;
            items.remove(i);
            if (it.id.equals(latest)) latest = null;
            any = true;
        }
        return any;
    }

    /** Moves a pinned item from position {@code from} to {@code to} (indexes in his pinned order). */
    public boolean movePinned(int from, int to) {
        if (from < 0 || from >= pinned.size() || to < 0 || to >= pinned.size()) return false;
        if (from == to) return true;
        Item it = pinned.remove(from);
        pinned.add(to, it);
        return true;
    }

    /** Puts the listed pinned items in this order. Only the places those items held are refilled; a pinned item that is not
     *  listed (e.g. the pinned one shown in the «آخر نسخ» card) keeps its own place. */
    public void orderPinned(List<String> ids) {
        List<Item> listed = new ArrayList<>();
        for (String id : ids) {
            Item it = find(pinned, id, true);
            if (it != null && !listed.contains(it)) listed.add(it);
        }
        int k = 0;
        for (int i = 0; i < pinned.size(); i++)
            if (listed.contains(pinned.get(i))) pinned.set(i, listed.get(k++));
    }

    /** Removes expired unpinned items, then the oldest unpinned ones over {@code max}. Pinned items are never touched. */
    public boolean prune(long now, int max, long keep) {
        boolean changed = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            if (expired(items.get(i), now, keep)) { dropLatest(items.remove(i)); changed = true; }
        }
        while (items.size() > max) { dropLatest(items.remove(items.size() - 1)); changed = true; }
        return changed;
    }

    private void dropLatest(Item it) { if (it.id.equals(latest)) latest = null; }

    // ------------------------------------------------------------------ view (does not change anything: the live test keyboard
    // shows unsaved keep/max values without deleting real items)
    public View view(long now, int max, long keep) {
        View v = new View();
        Item lt = latest == null ? null : byId(latest);
        List<Item> shown = new ArrayList<>();
        for (Item it : items) if (!expired(it, now, keep)) shown.add(it);
        while (shown.size() > max) shown.remove(shown.size() - 1);
        if (lt != null && (lt.pinned || shown.contains(lt))) v.latest = lt;
        for (Item it : pinned) if (it != v.latest) v.pinned.add(it);
        for (Item it : shown) if (it != v.latest) v.rest.add(it);
        return v;
    }

    // ------------------------------------------------------------------ lookups
    public Item byId(String id) {
        if (id == null) return null;
        Item it = find(pinned, id, true);
        return it != null ? it : find(items, id, true);
    }

    private static Item find(List<Item> l, String text) { return find(l, text, false); }

    private static Item find(List<Item> l, String key, boolean byId) {
        if (key == null) return null;
        for (Item it : l) if (key.equals(byId ? it.id : it.text)) return it;
        return null;
    }

    private String newId(long now) { return "c" + Long.toString(now, 36) + "_" + Long.toString(++seq, 36); }

    // ------------------------------------------------------------------ JSON (filesDir/clip.json)
    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("seq", seq);
            if (latest != null) o.put("latest", latest);
            o.put("pinned", arr(pinned));
            o.put("items", arr(items));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private static JSONArray arr(List<Item> l) throws Exception {
        JSONArray a = new JSONArray();
        for (Item it : l) {
            JSONObject x = new JSONObject();
            x.put("id", it.id);
            x.put("t", it.text);
            x.put("at", it.time);
            a.put(x);
        }
        return a;
    }

    /** Never throws: a broken file gives an empty clipboard. */
    public static ClipRules fromJson(String s) {
        ClipRules r = new ClipRules();
        if (s == null || s.isEmpty()) return r;
        try {
            JSONObject o = new JSONObject(s);
            r.seq = o.optLong("seq", 0);
            read(o.optJSONArray("pinned"), r.pinned, true, r);
            read(o.optJSONArray("items"), r.items, false, r);
            String lt = o.optString("latest", "");
            r.latest = lt.isEmpty() || r.byId(lt) == null ? null : lt;
            // newest first, whatever the file says
            Collections.sort(r.items, (a, b) -> Long.compare(b.time, a.time));
        } catch (Exception e) {
            return new ClipRules();
        }
        return r;
    }

    private static void read(JSONArray a, List<Item> into, boolean pinned, ClipRules r) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            String id = x.optString("id", ""), t = x.optString("t", "");
            if (id.isEmpty() || blank(t) || r.byId(id) != null || find(r.pinned, t) != null || find(r.items, t) != null) continue;
            into.add(new Item(id, t, x.optLong("at", 0), pinned));
        }
    }

    /** Where a dragged pinned row lands: the row's own centre has reached (≥ / ≤) the centre of the furthest neighbour it
     *  passed. The drag is clamped to the first and last rows, so reaching the end row's centre exactly must count, or a row
     *  could never move to the top or the bottom (two pinned items could never swap). */
    static int dragTarget(float[] centers, int from, float center) {
        int t = from;
        for (int i = 0; i < centers.length; i++) {
            if (i > from && center >= centers[i]) t = i;
            if (i < from && center <= centers[i] && t == from) t = i;
        }
        return t;
    }
}
