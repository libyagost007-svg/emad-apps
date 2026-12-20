package ly.emad.rasad;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** الإعدادات وسجل الانقطاعات (ملف نصي داخل التطبيق). */
final class Store {
    static final int MAX = 500;
    static final int SOUND_TONE = 0, SOUND_VOICE = 1, SOUND_BOTH = 2;

    private static final Object LOCK = new Object();

    static SharedPreferences p(Context c) { return c.getSharedPreferences("rasad", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return p(c).getBoolean("on", false); }
    static int graceSec(Context c) { return p(c).getInt("grace", 10); }
    static int sound(Context c) { return p(c).getInt("sound", SOUND_BOTH); }
    static boolean alarmStream(Context c) { return p(c).getBoolean("alarm", true); }
    static boolean vibrate(Context c) { return p(c).getBoolean("vibrate", true); }
    static boolean autoFix(Context c) { return p(c).getBoolean("fix", false); }
    static int fixAfterSec(Context c) { return p(c).getInt("fixAfter", 45); }
    static int airHoldSec(Context c) { return p(c).getInt("airHold", 5); }

    /** null = لم يختر بعد (الافتراضي: خط التجوال). */
    static Set<String> watched(Context c) {
        Set<String> s = p(c).getStringSet("watch", null);
        return s == null ? null : new HashSet<>(s);
    }

    static void setWatched(Context c, Set<String> ids) { p(c).edit().putStringSet("watch", new HashSet<>(ids)).apply(); }

    static File file(Context c) { return new File(c.getFilesDir(), "outages.tsv"); }

    static List<Outage> load(Context c) {
        synchronized (LOCK) {
            File f = file(c);
            if (!f.exists()) return new java.util.ArrayList<>();
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = 0, r;
                while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                return Outage.decodeAll(new String(b, 0, n, StandardCharsets.UTF_8));
            } catch (Exception e) {
                return new java.util.ArrayList<>();
            }
        }
    }

    static void save(Context c, List<Outage> list) {
        synchronized (LOCK) {
            while (list.size() > MAX) list.remove(0);
            File f = file(c), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(Outage.encodeAll(list).getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            } catch (Exception e) {
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        }
    }

    static void add(Context c, Outage o) {
        synchronized (LOCK) {
            List<Outage> l = load(c);
            l.add(o);
            save(c, l);
        }
    }

    /** يغلق آخر انقطاع مفتوح لهذا الخط. */
    static void close(Context c, String line, long end, String fix, int attempts) {
        synchronized (LOCK) {
            List<Outage> l = load(c);
            for (int i = l.size() - 1; i >= 0; i--) {
                Outage o = l.get(i);
                if (o.open() && o.line.equals(line)) {
                    o.end = end; o.fix = fix; o.attempts = attempts;
                    break;
                }
            }
            save(c, l);
        }
    }

    /** بعد إعادة تشغيل الخدمة: أي انقطاع بقي مفتوحًا يُغلق بوقت آخر معلومة. */
    static void closeStale(Context c, long now) {
        synchronized (LOCK) {
            List<Outage> l = load(c);
            boolean changed = false;
            for (Outage o : l) if (o.open()) { o.end = now; o.fix = Outage.FIX_NONE; changed = true; }
            if (changed) save(c, l);
        }
    }

    static void clear(Context c) {
        synchronized (LOCK) {
            //noinspection ResultOfMethodCallIgnored
            file(c).delete();
        }
    }
}
