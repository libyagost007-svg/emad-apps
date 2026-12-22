package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

import ly.emad.midad.core.Prefs;

/** «تجربة حية وحفظ»: while a page that changes the keyboard's look or layout is open, its edits go to a staging map
 *  (the page and the live test keyboard read them) and reach the real keyboard settings only on «حفظ».
 *
 *  How: the owner activity's getApplicationContext() returns {@link Ctx} while a session is open, so core.Prefs.get(activity)
 *  (and every page builder that uses it) reads and writes the {@link Overlay} instead of the real "settings" file. The keyboard
 *  service (same process) keeps using its own context, so it only sees committed values. Owner: app. */
public final class Staging {
    private Staging() { }

    /** Pages that open a staging session (and show the live test keyboard). Other areas may add theirs with {@link #addPages}. */
    static final Set<String> PAGES = Collections.synchronizedSet(new HashSet<>(Arrays.asList(
            "appearance", "motion", "motion_transitions", "fonts", "emoji_style", "emoji_page_design", "suggestion_colors", "theme_schedule",
            "key_order", "key_design_edit", "keyboard_maker", "toolbar", "languages", "gestures", "feedback", "quick_row")));
    /** Pages inside a session that have their own live keyboard (no docked test keyboard there). */
    static final Set<String> NO_DOCK = Collections.synchronizedSet(new HashSet<>(Arrays.asList("keyboard_maker", "theme_editor")));

    /** Hook for other areas: their own settings pages that change the keyboard (staged + live test keyboard). */
    public static void addPages(String... ids) { PAGES.addAll(Arrays.asList(ids)); }

    static final Object REMOVED = new Object();
    static final Map<String, Object> staged = Collections.synchronizedMap(new LinkedHashMap<>());
    static volatile Activity owner;
    private static Ctx ctx;
    private static Overlay overlay;
    private static Handler H;

    /** Bumped on every staged write, save and end (keys the staged theme cache). */
    static volatile int version;
    private static String cacheKey;
    private static Object cacheVal;

    /** One-slot cache for values built from staged settings (the theme), valid until the next staged change. */
    @SuppressWarnings("unchecked")
    public static synchronized <T> T cached(String key, java.util.function.Supplier<T> make) {
        String k = key + "#" + version;
        if (cacheVal != null && k.equals(cacheKey)) return (T) cacheVal;
        T v = make.get();
        cacheKey = k;
        cacheVal = v;
        return v;
    }

    /** Writes made while a page is being built (migrations, first-run defaults) are not the user's edits: they go straight
     *  to the real settings so opening a page never leaves it "unsaved". */
    private static final ThreadLocal<int[]> DIRECT = ThreadLocal.withInitial(() -> new int[1]);

    static void direct(Runnable r) {
        int[] d = DIRECT.get();
        d[0]++;
        try { r.run(); } finally { d[0]--; }
    }

    static boolean isPage(String id) { return id != null && PAGES.contains(id); }

    /** True while a session is open in activity a. */
    static boolean active(Activity a) { return a != null && owner == a; }

    /** True when reads through c see staged values (a session is open and c reaches the overlay). Used by theme caches. */
    public static boolean isStaged(Context c) {
        if (owner == null || c == null) return false;
        try { return Prefs.get(c) instanceof Overlay; } catch (Throwable e) { return false; }
    }

    static void begin(Activity a) {
        version++;
        staged.clear();
        owner = a;
    }

    /** Drops the unsaved edits and keeps the session open. */
    static void drop() {
        List<String> keys;
        synchronized (staged) { keys = new ArrayList<>(staged.keySet()); staged.clear(); }
        version++;
        if (overlay != null) for (String k : keys) overlay.notifyLocal(k);
    }

    /** Ends the session and drops what was not saved. */
    static void end() {
        List<String> keys;
        synchronized (staged) { keys = new ArrayList<>(staged.keySet()); staged.clear(); }
        owner = null;
        version++;
        synchronized (Staging.class) { cacheVal = null; cacheKey = null; }
        if (overlay != null) for (String k : keys) overlay.notifyLocal(k);
    }

    /** The wrapped application context the owner activity hands out while a session is open. */
    static synchronized Context wrap(Context app) {
        if (ctx == null || ctx.getBaseContext() != app) {
            Context realApp = app;
            ctx = new Ctx(realApp);
        }
        return ctx;
    }

    static SharedPreferences real(Context c) {
        Context app = c.getApplicationContext();
        if (app instanceof Ctx) app = ((Ctx) app).getBaseContext();
        return app.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Keys whose staged value differs from the saved one. */
    static List<String> changes(Context c) {
        SharedPreferences r = real(c);
        Map<String, ?> all = r.getAll();
        List<String> out = new ArrayList<>();
        synchronized (staged) {
            for (Map.Entry<String, Object> e : staged.entrySet()) {
                Object v = e.getValue() == REMOVED ? null : e.getValue();
                if (!Objects.equals(v, all.get(e.getKey()))) out.add(e.getKey());
            }
        }
        return out;
    }

    static boolean dirty(Context c) { return owner != null && !changes(c).isEmpty(); }

    /** Writes the staged values into the real settings (the keyboard picks them up) and starts a clean staging map. */
    static void commit(Context c) {
        SharedPreferences.Editor e = real(c).edit();
        Map<String, Object> copy;
        synchronized (staged) { copy = new LinkedHashMap<>(staged); staged.clear(); }
        version++;
        for (Map.Entry<String, Object> x : copy.entrySet()) putRaw(e, x.getKey(), x.getValue() == REMOVED ? null : x.getValue());
        e.commit();
    }

    @SuppressWarnings("unchecked")
    static void putRaw(SharedPreferences.Editor e, String k, Object v) {
        if (v == null) e.remove(k);
        else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else if (v instanceof Set) e.putStringSet(k, new HashSet<>((Set<String>) v));
        else e.putString(k, String.valueOf(v));
    }

    /** Listens to staged changes too (the live keyboard). */
    static void listen(Context c, SharedPreferences.OnSharedPreferenceChangeListener l, boolean on) {
        SharedPreferences p = Prefs.get(c);
        if (on) p.registerOnSharedPreferenceChangeListener(l); else p.unregisterOnSharedPreferenceChangeListener(l);
    }

    // ------------------------------------------------------------------ context
    /** Application context wrapper whose "settings" file is the overlay. Everything else goes to the real application. */
    static final class Ctx extends ContextWrapper {
        Ctx(Context app) { super(app); }
        @Override public Context getApplicationContext() { return this; }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            SharedPreferences r = super.getSharedPreferences(name, mode);
            if (!"settings".equals(name)) return r;
            synchronized (Staging.class) {
                if (overlay == null || overlay.real != r) overlay = new Overlay(r);
                return overlay;
            }
        }
    }

    // ------------------------------------------------------------------ overlay
    /** SharedPreferences that reads staged values first. Writes go to the staging map while a session is open, else to the real file. */
    static final class Overlay implements SharedPreferences {
        final SharedPreferences real;
        private final WeakHashMap<OnSharedPreferenceChangeListener, Boolean> local = new WeakHashMap<>();

        Overlay(SharedPreferences real) { this.real = real; }

        private Object raw(String k, boolean[] found) {
            synchronized (staged) {
                if (owner != null && staged.containsKey(k)) { found[0] = true; return staged.get(k); }
            }
            found[0] = false;
            return null;
        }

        @Override public Map<String, ?> getAll() {
            Map<String, Object> m = new HashMap<>(real.getAll());
            if (owner != null) synchronized (staged) {
                for (Map.Entry<String, Object> e : staged.entrySet()) {
                    if (e.getValue() == REMOVED) m.remove(e.getKey()); else m.put(e.getKey(), e.getValue());
                }
            }
            return m;
        }

        @Override public String getString(String k, String d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getString(k, d);
            return v == REMOVED ? d : (String) v;
        }

        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String k, Set<String> d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getStringSet(k, d);
            return v == REMOVED ? d : new HashSet<>((Set<String>) v);
        }

        @Override public int getInt(String k, int d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getInt(k, d);
            return v == REMOVED ? d : (Integer) v;
        }

        @Override public long getLong(String k, long d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getLong(k, d);
            return v == REMOVED ? d : (Long) v;
        }

        @Override public float getFloat(String k, float d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getFloat(k, d);
            return v == REMOVED ? d : (Float) v;
        }

        @Override public boolean getBoolean(String k, boolean d) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.getBoolean(k, d);
            return v == REMOVED ? d : (Boolean) v;
        }

        @Override public boolean contains(String k) {
            boolean[] f = new boolean[1];
            Object v = raw(k, f);
            if (!f[0]) return real.contains(k);
            return v != REMOVED;
        }

        @Override public Editor edit() { return new Ed(); }

        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
            real.registerOnSharedPreferenceChangeListener(l);
            synchronized (local) { local.put(l, Boolean.TRUE); }
        }

        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
            real.unregisterOnSharedPreferenceChangeListener(l);
            synchronized (local) { local.remove(l); }
        }

        void notifyLocal(String k) {
            Runnable r = () -> {
                List<OnSharedPreferenceChangeListener> ls;
                synchronized (local) { ls = new ArrayList<>(local.keySet()); }
                for (OnSharedPreferenceChangeListener l : ls) {
                    try { l.onSharedPreferenceChanged(this, k); } catch (Throwable ignored) { }
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) { r.run(); return; }
            synchronized (Staging.class) { if (H == null) H = new Handler(Looper.getMainLooper()); }
            H.post(r);
        }

        final class Ed implements Editor {
            private final Map<String, Object> ops = new LinkedHashMap<>();
            private boolean clear;

            @Override public Editor putString(String k, String v) { ops.put(k, v == null ? REMOVED : v); return this; }
            @Override public Editor putStringSet(String k, Set<String> v) { ops.put(k, v == null ? REMOVED : new HashSet<>(v)); return this; }
            @Override public Editor putInt(String k, int v) { ops.put(k, v); return this; }
            @Override public Editor putLong(String k, long v) { ops.put(k, v); return this; }
            @Override public Editor putFloat(String k, float v) { ops.put(k, v); return this; }
            @Override public Editor putBoolean(String k, boolean v) { ops.put(k, v); return this; }
            @Override public Editor remove(String k) { ops.put(k, REMOVED); return this; }
            @Override public Editor clear() { clear = true; return this; }

            @Override public boolean commit() { return write(true); }
            @Override public void apply() { write(false); }

            private boolean write(boolean sync) {
                if (owner == null || DIRECT.get()[0] > 0) {
                    // no session (a context kept from an earlier session), or a page being built: straight to the real settings
                    Editor e = real.edit();
                    if (clear) e.clear();
                    for (Map.Entry<String, Object> x : ops.entrySet()) putRaw(e, x.getKey(), x.getValue() == REMOVED ? null : x.getValue());
                    if (sync) return e.commit();
                    e.apply();
                    return true;
                }
                List<String> changed = new ArrayList<>();
                synchronized (staged) {
                    if (clear) {
                        Set<String> all = new HashSet<>(real.getAll().keySet());
                        all.addAll(staged.keySet());
                        for (String k : all) { staged.put(k, REMOVED); changed.add(k); }
                    }
                    for (Map.Entry<String, Object> x : ops.entrySet()) { staged.put(x.getKey(), x.getValue()); changed.add(x.getKey()); }
                }
                version++;
                for (String k : changed) notifyLocal(k);
                return true;
            }
        }
    }
}
