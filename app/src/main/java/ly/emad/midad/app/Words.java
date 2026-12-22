package ly.emad.midad.app;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Read-mostly bridge to the keyboard's word store (ly.emad.midad.Store, owned by kb). The Store class is package-private, so
 *  its methods are reached by name; when a method is missing we fall back to the database file directly. Owner: app. */
final class Words {
    private Words() { }

    private static Object store(Context c) {
        try {
            Class<?> k = Class.forName("ly.emad.midad.Store");
            Method m = k.getDeclaredMethod("get", Context.class);
            m.setAccessible(true);
            return m.invoke(null, c.getApplicationContext());
        } catch (Throwable e) {
            return null;
        }
    }

    private static Object call(Context c, String name, Class<?>[] types, Object... args) throws Throwable {
        Object s = store(c);
        if (s == null) throw new NoSuchMethodException("Store");
        Method m = s.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(s, args);
    }

    private static SQLiteDatabase db(Context c, boolean write) {
        File f = c.getDatabasePath("midad.db");
        if (!f.exists()) return null;
        try {
            return SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, write ? SQLiteDatabase.OPEN_READWRITE : SQLiteDatabase.OPEN_READONLY);
        } catch (Exception e) {
            return null;
        }
    }

    /** Words the user added by hand (table user_words if the store keeps one), otherwise words learned with a high count. */
    static List<String> userWords(Context c) {
        List<String> out = new ArrayList<>();
        try {
            Object r = call(c, "userWords", new Class<?>[0]);
            if (r instanceof List) {
                for (Object o : (List<?>) r) {
                    if (o instanceof String[]) out.add(((String[]) o)[0]);
                    else if (o != null) out.add(String.valueOf(o));
                }
                return out;
            }
        } catch (Throwable ignored) { }
        SQLiteDatabase d = db(c, false);
        if (d == null) return out;
        try (Cursor cur = d.rawQuery("SELECT word FROM words ORDER BY count DESC LIMIT 2000", null)) {
            while (cur.moveToNext()) out.add(cur.getString(0));
        } catch (Exception ignored) {
        } finally {
            d.close();
        }
        return out;
    }

    /** Number of learned words (all rows of the words table). */
    static int learnedCount(Context c) {
        SQLiteDatabase d = db(c, false);
        if (d == null) return userWords(c).size();
        try (Cursor cur = d.rawQuery("SELECT COUNT(*) FROM words", null)) {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } catch (Exception e) {
            return userWords(c).size();
        } finally {
            d.close();
        }
    }

    static boolean add(Context c, String word) {
        try { call(c, "addWord", new Class<?>[]{Context.class, String.class}, c, word); return true; } catch (Throwable e) { return false; }
    }

    static boolean remove(Context c, String word) {
        try { call(c, "forget", new Class<?>[]{String.class}, word); return true; } catch (Throwable e) { return false; }
    }

    static boolean clearLearned(Context c) {
        try { call(c, "clearUserWords", new Class<?>[0]); return true; } catch (Throwable e) { return false; }
    }
}
