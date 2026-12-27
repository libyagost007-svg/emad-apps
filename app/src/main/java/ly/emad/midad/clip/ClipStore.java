package ly.emad.midad.clip;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** The clipboard history, kept in filesDir/clip.json (atomic writes on a background thread). The rules live in {@link ClipRules}.
 *  Real deletions (expiry, the {@code clip_max} limit) use the SAVED settings; the panel only filters by its own source so the
 *  app's live test keyboard can show unsaved values without deleting anything. */
public final class ClipStore {
    private ClipStore() { }

    public static final String FILE = "clip.json";

    /** Told on the main thread after any change. */
    public interface Listener { void onClipChanged(); }

    private static ClipRules rules;
    private static File file;
    private static final List<Listener> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Handler io;
    private static String pendingJson;

    // ------------------------------------------------------------------ public API (SPEC)
    /** Called by MidadIME's clipboard listener (any thread). */
    public static void onCopied(Context c, String text) {
        if (c == null || ClipRules.blank(text)) return;
        Prefs.Src s = Prefs.real(c);
        synchronized (ClipStore.class) {
            ClipRules r = rules(c);
            if (r.copied(text, now(), max(s), keep(s)) == null) return;
            save();
        }
        notifyChanged();
    }

    /** Something was pasted: itemId = the item pasted from the panel, or null = the newest copy (paste key / system paste). */
    public static void onPasted(Context c, String itemId) {
        if (c == null) return;
        synchronized (ClipStore.class) {
            ClipRules r = rules(c);
            String before = r.latest;
            ClipRules.Item used = r.byId(itemId != null ? itemId : r.latest);   // null: the paste key pasted the newest copy
            if (used != null) ly.emad.midad.kb.ChipClosed.close(c, used.time);
            r.pasted(itemId);
            if (before == null || r.latest != null) return;
            save();
        }
        notifyChanged();
    }

    // ------------------------------------------------------------------ panel API
    /** What to show, filtered by the given source's clip_keep / clip_max (no deletion). */
    public static synchronized ClipRules.View view(Context c, Prefs.Src s) {
        ClipRules r = rules(c);
        Prefs.Src real = Prefs.real(c);
        if (r.prune(now(), max(real), keep(real))) save();
        return r.view(now(), max(s), keep(s));
    }

    public static void pin(Context c, String id, boolean on) {
        Prefs.Src s = Prefs.real(c);
        boolean ch;
        synchronized (ClipStore.class) {
            ClipRules r = rules(c);
            ch = on ? r.pin(id) : r.unpin(id, now(), max(s), keep(s));
            if (ch) save();
        }
        if (ch) notifyChanged();
    }

    /** Pins a text he typed in himself (from the settings page «الحافظة» or the panel's «+ نص جديد»). */
    public static boolean addPinned(Context c, String text) {
        boolean ch;
        synchronized (ClipStore.class) {
            ch = rules(c).addPinned(text == null ? null : text.trim(), now());
            if (ch) save();
        }
        if (ch) notifyChanged();
        return ch;
    }

    /** The newest copy he has not pasted yet («آخر نسخ»), or null. */
    public static synchronized ClipRules.Item latest(Context c) {
        ClipRules.View v = view(c, Prefs.real(c));
        return v.latest;
    }

    public static void delete(Context c, String id) {
        boolean ch;
        synchronized (ClipStore.class) {
            ch = rules(c).delete(id);
            if (ch) save();
        }
        if (ch) notifyChanged();
    }

    /** 🗑: all copies go, the pinned stay. */
    public static void clearUnpinned(Context c) {
        boolean ch;
        synchronized (ClipStore.class) {
            ch = rules(c).clearUnpinned();
            if (ch) save();
        }
        if (ch) notifyChanged();
    }

    /** The pinned items in his new order (ids). */
    public static void orderPinned(Context c, List<String> ids) {
        synchronized (ClipStore.class) {
            rules(c).orderPinned(ids);
            save();
        }
        notifyChanged();
    }

    public static synchronized void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    public static synchronized void removeListener(Listener l) { listeners.remove(l); }

    // ------------------------------------------------------------------ settings
    static long keep(Prefs.Src s) { return ClipRules.keepMs(s.s(Prefs.CLIP_KEEP, "7d")); }

    static int max(Prefs.Src s) { return ClipRules.clampMax(s.i(Prefs.CLIP_MAX, 50)); }

    static long now() { return System.currentTimeMillis(); }

    // ------------------------------------------------------------------ storage
    private static synchronized ClipRules rules(Context c) {
        if (rules == null) {
            Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            file = new File(ac.getFilesDir(), FILE);
            rules = ClipRules.fromJson(read(file));
        }
        return rules;
    }

    private static String read(File f) {
        if (f == null || !f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** Snapshot now (under the lock), write later on the io thread; only the newest snapshot is written. */
    private static void save() {
        if (rules == null || file == null) return;
        pendingJson = rules.toJson();
        if (io == null) {
            HandlerThread t = new HandlerThread("midad-clip");
            t.start();
            io = new Handler(t.getLooper());
        }
        io.removeCallbacks(WRITE);
        io.postDelayed(WRITE, 30);
    }

    private static final Runnable WRITE = () -> {
        String json;
        File f;
        synchronized (ClipStore.class) {
            json = pendingJson;
            pendingJson = null;
            f = file;
        }
        if (json == null || f == null) return;
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (Exception e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    };

    private static void notifyChanged() {
        main.post(() -> {
            List<Listener> ls;
            synchronized (ClipStore.class) { ls = new ArrayList<>(listeners); }
            for (Listener l : ls) try { l.onClipChanged(); } catch (Throwable ignored) { }
        });
    }
}
