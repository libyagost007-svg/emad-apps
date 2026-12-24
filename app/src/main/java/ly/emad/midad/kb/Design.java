package ly.emad.midad.kb;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A whole keyboard: every page (see {@link #PAGES}) as rows of {@link KeyDef}. The key editor changes a copy and saves it as JSON
 *  in the setting {@code design}; the keyboard draws exactly what the design says (no hidden extra keys).
 *  Row heights: a row is as tall as its tallest key (KeyDef.h × the normal key height). Row widths: keys share the keyboard width
 *  by their units; a row of fewer than 10 units is centred with 10-unit keys. */
public final class Design {
    /** numrow = the number row (shown above letter pages when the setting is on); ar / en = letter pages; sym1..sym3 = symbol pages;
     *  numpad = the 4×3 calculator pad. */
    public static final String[] PAGES = {"numrow", "ar", "en", "sym1", "sym2", "sym3", "numpad"};
    public static final String[] PAGE_NAMES = {"صف الأرقام", "العربية", "English", "الرموز 1", "الرموز 2", "الرموز 3", "لوحة الأرقام"};

    public String name = "مِداد";
    public final Map<String, List<List<KeyDef>>> pages = new LinkedHashMap<>();
    /** Next number for new key ids. */
    public int seq = 1;

    public List<List<KeyDef>> rows(String page) {
        List<List<KeyDef>> r = pages.get(page);
        if (r == null) { r = new ArrayList<>(); pages.put(page, r); }
        return r;
    }

    public String newId() { return "k" + (seq++); }

    /** The key with this id on any page, or null. */
    public KeyDef find(String id) {
        for (List<List<KeyDef>> p : pages.values()) for (List<KeyDef> r : p) for (KeyDef k : r) if (k.id.equals(id)) return k;
        return null;
    }

    /** {page, row, index} of a key id, or null. */
    public Object[] locate(String id) {
        for (Map.Entry<String, List<List<KeyDef>>> e : pages.entrySet())
            for (int r = 0; r < e.getValue().size(); r++)
                for (int i = 0; i < e.getValue().get(r).size(); i++)
                    if (e.getValue().get(r).get(i).id.equals(id)) return new Object[]{e.getKey(), r, i};
        return null;
    }

    /** Moves a key to (page, row, index) — any row of any page; index is clamped. Empty rows left behind are removed. */
    public boolean move(String id, String page, int row, int index) {
        Object[] at = locate(id);
        if (at == null) return false;
        List<List<KeyDef>> from = rows((String) at[0]);
        List<KeyDef> fr = from.get((Integer) at[1]);
        KeyDef k = fr.remove((int) (Integer) at[2]);
        List<List<KeyDef>> to = rows(page);
        if (to.isEmpty()) to.add(new ArrayList<>());
        int r = Math.max(0, Math.min(row, to.size() - 1));
        List<KeyDef> tr = to.get(r);
        tr.add(Math.max(0, Math.min(index, tr.size())), k);
        if (fr.isEmpty()) from.remove(fr);
        return true;
    }

    /** Adds an empty row at index on page and returns it (a row with no keys is not drawn until a key is put in it). */
    public List<KeyDef> addRow(String page, int index) {
        List<List<KeyDef>> p = rows(page);
        List<KeyDef> r = new ArrayList<>();
        p.add(Math.max(0, Math.min(index, p.size())), r);
        return r;
    }

    public boolean remove(String id) {
        Object[] at = locate(id);
        if (at == null) return false;
        List<List<KeyDef>> p = rows((String) at[0]);
        List<KeyDef> r = p.get((Integer) at[1]);
        r.remove((int) (Integer) at[2]);
        if (r.isEmpty()) p.remove(r);
        return true;
    }

    public Design copy() { return fromJson(toJson()); }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("v", 5);
            o.put("name", name);
            o.put("seq", seq);
            JSONObject ps = new JSONObject();
            for (Map.Entry<String, List<List<KeyDef>>> e : pages.entrySet()) {
                JSONArray rows = new JSONArray();
                for (List<KeyDef> r : e.getValue()) {
                    JSONArray a = new JSONArray();
                    for (KeyDef k : r) a.put(k.toJson());
                    rows.put(a);
                }
                ps.put(e.getKey(), rows);
            }
            o.put("pages", ps);
        } catch (Exception ignored) { }
        return o;
    }

    /** Parses a design; pages missing from the JSON come from the default, so an older save never loses a page. */
    public static Design fromJson(JSONObject o) {
        Design d = new Design();
        if (o == null) return Defaults.design();
        d.name = o.optString("name", "مِداد");
        d.seq = Math.max(1, o.optInt("seq", 1));
        JSONObject ps = o.optJSONObject("pages");
        Design def = null;
        for (String page : PAGES) {
            JSONArray rows = ps == null ? null : ps.optJSONArray(page);
            if (rows == null) {
                if (def == null) def = Defaults.design();
                List<List<KeyDef>> dr = def.rows(page);
                List<List<KeyDef>> mine = d.rows(page);
                for (List<KeyDef> r : dr) {
                    List<KeyDef> n = new ArrayList<>();
                    for (KeyDef k : r) { KeyDef c = k.copy(); c.id = d.newId(); n.add(c); }
                    mine.add(n);
                }
                continue;
            }
            List<List<KeyDef>> mine = d.rows(page);
            for (int i = 0; i < rows.length(); i++) {
                JSONArray a = rows.optJSONArray(i);
                if (a == null) continue;
                List<KeyDef> r = new ArrayList<>();
                for (int j = 0; j < a.length(); j++) {
                    KeyDef k = KeyDef.fromJson(a.optJSONObject(j));
                    if (k.id.isEmpty() || d.find(k.id) != null) k.id = d.newId();
                    r.add(k);
                }
                if (!r.isEmpty()) mine.add(r);
            }
        }
        // keep ids unique and seq ahead of them
        for (List<List<KeyDef>> p : d.pages.values()) for (List<KeyDef> r : p) for (KeyDef k : r)
            if (k.id.startsWith("k")) try { d.seq = Math.max(d.seq, Integer.parseInt(k.id.substring(1)) + 1); } catch (NumberFormatException ignored) { }
        if (o.optInt("v", 3) < 4) addTatweel(d);
        if (o.optInt("v", 3) < 5) tatweelBySpace(d);
        dropOldTashkeelLabel(d);
        return d;
    }

    /** Up to 3.0.2 the tashkeel key was saved with the label «ـَ». 3.1 draws the shadda «ّ» in the middle of it instead (his
     *  words: «نبي زر التشكيل يظهر علامة الشدة نفس ايفون»), but a saved label wins over the drawn one, so a design saved by an
     *  older version kept «ـَ». That old label is taken off whatever version saved it (a 3.1 save of an old design keeps it too). */
    static void dropOldTashkeelLabel(Design d) {
        for (List<List<KeyDef>> p : d.pages.values()) for (List<KeyDef> r : p) for (KeyDef k : r)
            if (Cmd.TASHKEEL.equals(k.cmd) && "\u0640\u064E".equals(k.label)) k.label = null;
    }

    /** A design saved before 3.1 gets the new «ـ» key once, next to the tashkeel key on the Arabic page (the space gives it one
     *  unit when it can). A design saved by 3.1 (v 4) is left as he made it, so a deleted «ـ» stays deleted. */
    static void addTatweel(Design d) {
        for (List<List<KeyDef>> p : d.pages.values()) for (List<KeyDef> r : p) for (KeyDef k : r)
            if (Cmd.TATWEEL.equals(k.cmd)) return;
        for (List<KeyDef> r : d.rows("ar")) for (int i = 0; i < r.size(); i++) {
            if (!Cmd.TASHKEEL.equals(r.get(i).cmd)) continue;
            KeyDef t = new KeyDef();
            t.id = d.newId();
            t.cmd = Cmd.TATWEEL;
            r.add(i + 1, t);
            for (KeyDef k : r) if (Cmd.SPACE.equals(k.cmd) && k.w >= 3f) { k.w -= 1f; break; }
            return;
        }
    }

    /** 3.1.3 (his words «زر المد بجانب المسافة … نبيه هوا المد»): in a design saved before 3.1.3, «ـ» and «-» swap places
     *  when they are still where 3.1 put them (tashkeel, ـ, -, space): «ـ» then touches the space. If he moved either one
     *  himself, his order stays. The «ـ» key loses a list or long-press command it was given, because either one turned its
     *  hold-to-stretch off (it can't be both). */
    static void tatweelBySpace(Design d) {
        for (List<List<KeyDef>> p : d.pages.values()) for (List<KeyDef> r : p) for (KeyDef k : r)
            if (Cmd.TATWEEL.equals(k.cmd)) { k.pops.clear(); k.longCmd = null; }
        for (List<KeyDef> r : d.rows("ar")) for (int i = 0; i + 3 < r.size(); i++) {
            KeyDef a = r.get(i), t = r.get(i + 1), m = r.get(i + 2), s = r.get(i + 3);
            if (Cmd.TASHKEEL.equals(a.cmd) && Cmd.TATWEEL.equals(t.cmd) && !m.isCmd() && "-".equals(m.out)
                    && Cmd.SPACE.equals(s.cmd)) {
                r.set(i + 1, m);
                r.set(i + 2, t);
                return;
            }
        }
    }

    /** The saved design (setting "design"), or the default. */
    public static Design load(String json) {
        if (json == null || json.trim().isEmpty()) return Defaults.design();
        try { return fromJson(new JSONObject(json)); } catch (Exception e) { return Defaults.design(); }
    }
}
