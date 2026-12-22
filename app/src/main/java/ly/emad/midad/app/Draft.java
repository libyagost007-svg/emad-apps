package ly.emad.midad.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import ly.emad.midad.core.Prefs;

/** The unsaved edits of the settings pages. Reads the edits first, then the saved values (base), then the caller's default —
 *  so the live test keyboard shows every edit at once while the real keyboard (Prefs.real) still reads only the saved file.
 *  Nothing here touches Android (unit-tested). Main thread only. */
public final class Draft implements Prefs.Src {
    /** Saved values (keys that are present in the settings file). */
    private final Map<String, Object> base = new HashMap<>();
    /** Edits: key → value; a key mapped to null = back to its default (removed on save). */
    private final Map<String, Object> edits = new LinkedHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();

    public Draft() { }

    public Draft(Map<String, Object> saved) { reset(saved); }

    // ---------------------------------------------------------------- listeners
    public void listen(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }

    public void unlisten(Runnable r) { listeners.remove(r); }

    private void changed() { for (Runnable r : new ArrayList<>(listeners)) r.run(); }

    // ---------------------------------------------------------------- state
    /** New saved values; all edits are dropped. */
    public void reset(Map<String, Object> saved) {
        base.clear();
        if (saved != null) for (Map.Entry<String, Object> e : saved.entrySet()) {
            Object v = Keys.coerce(e.getKey(), e.getValue());
            if (v != null) base.put(e.getKey(), v);
        }
        edits.clear();
        changed();
    }

    /** Changes one saved value without touching the edits (e.g. the profile in use was renamed). */
    public void setBase(String k, Object v) {
        Object c = Keys.coerce(k, v);
        if (c == null) base.remove(k); else base.put(k, c);
        changed();
    }

    /** Edits a key (v null = its default). Unknown keys are ignored. */
    public void put(String k, Object v) {
        if (!Keys.known(k)) return;
        Object c = v == null ? null : Keys.coerce(k, v);
        if (v != null && c == null) return;
        if (edits.containsKey(k) && Objects.equals(edits.get(k), c)) return;
        edits.put(k, c);
        changed();
    }

    /** Drops every edit. */
    public void discard() {
        if (edits.isEmpty()) return;
        edits.clear();
        changed();
    }

    /** The value in effect (edit, else saved), or null when missing (= default). */
    public Object get(String k) {
        if (edits.containsKey(k)) return edits.get(k);
        return base.get(k);
    }

    /** Saved value or null. */
    public Object saved(String k) { return base.get(k); }

    /** Every key in effect with a value (missing = default, left out). */
    public Map<String, Object> effective() {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : Keys.ALL.keySet()) {
            Object v = get(k);
            if (v != null) m.put(k, v);
        }
        return m;
    }

    /** Keys whose value in effect differs from the saved one (missing counts as the default). */
    public List<String> dirtyKeys() {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Object> e : edits.entrySet()) {
            Keys.K d = Keys.ALL.get(e.getKey());
            Object def = d == null ? null : d.def;
            Object now = e.getValue() == null ? def : e.getValue();
            Object was = base.containsKey(e.getKey()) ? base.get(e.getKey()) : def;
            if (!Objects.equals(now, was)) l.add(e.getKey());
        }
        return l;
    }

    public int count() { return dirtyKeys().size(); }

    public boolean dirty() { return count() > 0; }

    // ---------------------------------------------------------------- Prefs.Src
    @Override public String s(String k, String d) {
        Object v = get(k);
        return v instanceof String ? (String) v : d;
    }

    @Override public int i(String k, int d) {
        Object v = get(k);
        return v instanceof Integer ? (Integer) v : d;
    }

    @Override public boolean b(String k, boolean d) {
        Object v = get(k);
        return v instanceof Boolean ? (Boolean) v : d;
    }
}
