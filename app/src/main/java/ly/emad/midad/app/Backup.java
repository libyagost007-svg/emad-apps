package ly.emad.midad.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import ly.emad.midad.core.Prefs;

/** Backup / restore / reset and the sync file. Everything stays on the device or in a file the user picks (SAF). Owner: app.
 *  File = zip: "midad.json" (type, version, prefs, parts), "db/<name>" (consistent SQLite snapshots), "files/<path>" (app files). */
public final class Backup {
    private Backup() { }

    static final String TYPE_BACKUP = "midad-backup", TYPE_SYNC = "midad-sync";
    static final int VERSION = 2;
    static final long MAX_BYTES = 40L * 1024 * 1024;

    // ---------------- prefs <-> json ----------------
    static JSONObject prefsToJson(Context c, Collection<String> keys, boolean withSideways) {
        JSONObject out = new JSONObject();
        Map<String, ?> all = Prefs.get(c).getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            boolean take = keys == null || keys.contains(k) || (withSideways && k.endsWith("_sideways") && keys.contains(k.substring(0, k.length() - 9)));
            if (!take) continue;
            try { out.put(k, valueToJson(e.getValue())); } catch (Exception ignored) { }
        }
        return out;
    }

    static JSONObject valueToJson(Object v) throws Exception {
        JSONObject o = new JSONObject();
        if (v instanceof Boolean) o.put("t", "b").put("v", v);
        else if (v instanceof Integer) o.put("t", "i").put("v", v);
        else if (v instanceof Long) o.put("t", "l").put("v", v);
        else if (v instanceof Float) o.put("t", "f").put("v", ((Float) v).doubleValue());
        else if (v instanceof Set) {
            JSONArray a = new JSONArray();
            for (Object x : (Set<?>) v) a.put(String.valueOf(x));
            o.put("t", "set").put("v", a);
        } else o.put("t", "s").put("v", String.valueOf(v));
        return o;
    }

    static void putJson(SharedPreferences.Editor e, String k, JSONObject o) {
        if (o == null) return;
        String t = o.optString("t");
        switch (t) {
            case "b": e.putBoolean(k, o.optBoolean("v")); break;
            case "i": e.putInt(k, o.optInt("v")); break;
            case "l": e.putLong(k, o.optLong("v")); break;
            case "f": e.putFloat(k, (float) o.optDouble("v")); break;
            case "set": {
                Set<String> s = new HashSet<>();
                JSONArray a = o.optJSONArray("v");
                if (a != null) for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
                e.putStringSet(k, s);
                break;
            }
            default: e.putString(k, o.optString("v"));
        }
    }

    // ---------------- key groups (for sync parts and reset) ----------------
    static final String[] LOOK_KEYS = {"theme", "app_look", "theme_schedule_enabled", "theme_night_start", "theme_night_end", "behind_blur", "behind_glass",
            "behind_key_opacity", "bg_dim", "bg_contrast", "bg_opacity", "bg_image", "blur_behind", "blur_radius", "key_transparency", "glass_keys",
            "glass_keys_edge", "glass_keys_sheen", "glass_blur", "glass_tint", "height", "landscape_height", "landscape_apart", "kb_corners", "key_3d",
            "key_borders", "key_depth", "key_outline", "key_outline_w", "key_round", "key_round_custom", "key_squircle", "letter_digits", "popup_blur",
            "show_hints", "side_padding", "hide_key_side", "small_delete", "symbol_hints", "text_scale", "big_letters", "toolbar_borders", "toolbar_hidden",
            "bar_keep_suggestions", "bar_emoji_button", "toolbar_mirror", "toolbar_shape", "toolbar_size", "key_gap_x", "key_row_gap", "key_top_gap",
            "key_bottom_gap", "key_popup", "preview_speed", "toolbar_animation", "panel_animation", "layout_transition", "press_light", "press_motion",
            "press_rainbow", "press_spread", "press_all", "press_shapes", "press_strength", "key_aura", "emoji_wheel", "gesture_trail", "cursor_label_fade",
            "high_refresh", "splash_intro", "font_ar", "font_latin", "font_linked", "emoji_style", "suggestion_color", "suggestion_highlight_color",
            "suggestion_text_scale", "suggestion_contrast", "new_kb_icons"};
    static final String[] LAYOUT_KEYS = {"langs", "cur_lang", "merged_langs", "lang_layouts", "lang_layouts_landscape", "layout_edit_landscape", "ar_digits", "field_western_digits", "row_digits_switch",
            "calc_first", "calc_grid", "calc_pad", "num_sym_page", "num_sym_when", "emoji_key", "emoji_with_globe", "tashkeel_key", "globe_key",
            "ios_bottom_bar", "ios_layout", "ios_bar_left", "ios_bar_right", "number_row", "side_numpad", "key_design", "key_design_landscape",
            "toolbar_tools", "hidden_tools", "quick_row", "quick_row_items", "delete_gap", "lang_delete_gap", "lang_delete_gaps", "pc_dhal_letters", "popup_hint"};
    static final String[] EMOJI_RECENT_KEYS = {"recent_emoji", "emoji_counts"};

    static boolean isContentKey(String k) {
        return k.startsWith("my_") || k.startsWith("user_") || k.startsWith("saved_") || k.contains("vault") || k.startsWith("sticker")
                || k.startsWith("key_designs") || k.startsWith("theme_history") || k.startsWith("custom_theme") || k.startsWith("my_requests")
                || k.startsWith("sync_") || k.startsWith("request_");
    }

    // ---------------- writing ----------------
    static final class Result { int prefs, files, themes; String version = ""; String error; }

    /** Writes a backup (or sync file) to uri. withClipboard keeps the clipboard table; withEmojiFonts keeps emoji font files. */
    static Result write(Context c, Uri uri, String type, boolean withClipboard, boolean withEmojiFonts, Set<String> parts) {
        Result r = new Result();
        try (OutputStream os = c.getContentResolver().openOutputStream(uri, "wt"); ZipOutputStream zip = new ZipOutputStream(os)) {
            JSONObject meta = new JSONObject();
            meta.put("type", type);
            meta.put("v", VERSION);
            meta.put("app_version", appVersion(c));
            meta.put("created", System.currentTimeMillis());
            JSONObject prefs = prefsToJson(c, null, true);
            meta.put("prefs", prefs);
            if (parts != null) meta.put("parts", new JSONArray(parts));
            r.prefs = prefs.length();
            zip.putNextEntry(new ZipEntry("midad.json"));
            zip.write(meta.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            long total = 0;
            for (File db : databases(c)) {
                File snap = snapshot(c, db, withClipboard);
                if (snap == null) continue;
                total += snap.length();
                addFile(zip, "db/" + db.getName(), snap);
                r.files++;
                snap.delete();
            }
            List<File> files = new ArrayList<>();
            listFiles(c.getFilesDir(), files);
            String base = c.getFilesDir().getAbsolutePath() + "/";
            for (File f : files) {
                String rel = f.getAbsolutePath().substring(base.length());
                if (!withEmojiFonts && isEmojiFont(rel)) continue;
                if (isSecret(rel) || (!withClipboard && rel.toLowerCase().contains("clip"))) continue;
                if (parts != null && !fileInParts(rel, parts)) continue;
                if (total + f.length() > MAX_BYTES) continue;
                total += f.length();
                addFile(zip, "files/" + rel, f);
                r.files++;
                if (rel.contains("theme")) r.themes++;
            }
        } catch (Exception e) {
            r.error = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        return r;
    }

    /** Password vault and key material never leave the device in a backup or sync file. */
    static boolean isSecret(String rel) {
        String l = rel.toLowerCase();
        return l.contains("vault") || l.contains("password") || l.contains("passwd") || l.contains("secret") || l.contains("keystore")
                || l.contains("credential") || l.endsWith(".key");
    }

    static boolean isEmojiFont(String rel) {
        String l = rel.toLowerCase();
        return l.contains("emoji") && (l.endsWith(".ttf") || l.endsWith(".otf"));
    }

    static boolean fileInParts(String rel, Set<String> parts) {
        String l = rel.toLowerCase();
        if (l.contains("sticker")) return parts.contains("stickers");
        if (l.contains("theme") || l.contains("font") || l.contains("bg") || l.contains("background") || l.contains("wallpaper")) return parts.contains("look");
        if (l.contains("design") || l.contains("layout")) return parts.contains("layout");
        return parts.contains("rest");
    }

    static List<File> databases(Context c) {
        List<File> out = new ArrayList<>();
        File dir = c.getDatabasePath("x").getParentFile();
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            String n = f.getName();
            if (f.isFile() && !n.endsWith("-journal") && !n.endsWith("-wal") && !n.endsWith("-shm") && !n.startsWith("google_app_measurement")
                    && !n.contains("vault") && !n.contains("pass")) out.add(f);
        }
        return out;
    }

    /** Consistent copy of a database (VACUUM INTO), optionally without clipboard rows. */
    static File snapshot(Context c, File db, boolean withClipboard) {
        File out = new File(c.getCacheDir(), "snap_" + db.getName());
        out.delete();
        SQLiteDatabase d = null;
        try {
            d = SQLiteDatabase.openDatabase(db.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
            d.execSQL("VACUUM INTO '" + out.getAbsolutePath().replace("'", "''") + "'");
        } catch (Exception e) {
            try { copy(new FileInputStream(db), new FileOutputStream(out)); } catch (Exception e2) { return null; }
        } finally {
            if (d != null) d.close();
        }
        if (!withClipboard) {
            SQLiteDatabase s = null;
            try {
                s = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
                for (String t : tables(s)) if (t.toLowerCase().contains("clip")) s.execSQL("DELETE FROM \"" + t + "\"");
            } catch (Exception ignored) {
            } finally {
                if (s != null) s.close();
            }
        }
        return out;
    }

    static List<String> tables(SQLiteDatabase d) {
        List<String> l = new ArrayList<>();
        try (Cursor cur = d.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name!='android_metadata'", null)) {
            while (cur.moveToNext()) l.add(cur.getString(0));
        }
        return l;
    }

    static void listFiles(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) listFiles(f, out);
            else out.add(f);
        }
    }

    static void addFile(ZipOutputStream zip, String name, File f) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) zip.write(b, 0, n);
        }
        zip.closeEntry();
    }

    static void copy(InputStream in, OutputStream out) throws Exception {
        try (InputStream i = in; OutputStream o = out) {
            byte[] b = new byte[16384];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
        }
    }

    static String appVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    // ---------------- reading ----------------
    static final class Archive {
        JSONObject meta;
        final List<Object[]> dbs = new ArrayList<>();   // {name, File tmp}
        final List<Object[]> files = new ArrayList<>(); // {rel, byte[]}
    }

    /** Reads and validates a backup / sync file. Returns null with r.error set on failure. */
    static Archive read(Context c, Uri uri, String type, Result r) {
        Archive a = new Archive();
        long total = 0;
        try (InputStream is = c.getContentResolver().openInputStream(uri); ZipInputStream zip = new ZipInputStream(is)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String n = e.getName();
                if (n.contains("..")) continue;
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int k;
                while ((k = zip.read(b)) > 0) {
                    bo.write(b, 0, k);
                    total += k;
                    if (total > MAX_BYTES * 2) { r.error = "الملف كبير جداً."; return null; }
                }
                byte[] data = bo.toByteArray();
                if (n.equals("midad.json")) a.meta = new JSONObject(new String(data, StandardCharsets.UTF_8));
                else if (n.startsWith("db/")) {
                    File tmp = new File(c.getCacheDir(), "restore_" + new File(n).getName());
                    try (FileOutputStream fo = new FileOutputStream(tmp)) { fo.write(data); }
                    a.dbs.add(new Object[]{new File(n).getName(), tmp});
                } else if (n.startsWith("files/")) a.files.add(new Object[]{n.substring(6), data});
            }
        } catch (Exception ex) {
            r.error = "الملف ليس نسخة احتياطية من مِداد.";
            return null;
        }
        if (a.meta == null || !(type.equals(a.meta.optString("type")) || (type.equals(TYPE_SYNC) && TYPE_BACKUP.equals(a.meta.optString("type"))))) {
            r.error = type.equals(TYPE_SYNC) ? "الملف ليس ملف مزامنة من مِداد." : "الملف ليس نسخة احتياطية من مِداد.";
            return null;
        }
        if (a.meta.optInt("v", 1) > VERSION) {
            r.error = "النسخة من إصدار أحدث من مِداد. حدّث التطبيق أولاً.";
            return null;
        }
        r.version = a.meta.optString("app_version", "");
        return a;
    }

    /** Full restore: replaces prefs, tables and files. */
    static Result restore(Context c, Uri uri) {
        Result r = new Result();
        Archive a = read(c, uri, TYPE_BACKUP, r);
        if (a == null) return r;
        JSONObject prefs = a.meta.optJSONObject("prefs");
        SharedPreferences.Editor ed = Prefs.get(c).edit();
        ed.clear();
        if (prefs != null) {
            Iterator<String> it = prefs.keys();
            while (it.hasNext()) { String k = it.next(); putJson(ed, k, prefs.optJSONObject(k)); r.prefs++; }
        }
        ed.commit();
        for (Object[] d : a.dbs) mergeDb(c, (String) d[0], (File) d[1], null, true);
        for (Object[] f : a.files) {
            String rel = (String) f[0];
            if (writeFile(c, rel, (byte[]) f[1])) { r.files++; if (rel.contains("theme")) r.themes++; }
        }
        return r;
    }

    /** Sync import: merges the chosen parts (dictionary, look, layout, shortcuts, stickers, recent emoji, rest). */
    static Result importSync(Context c, Uri uri, Set<String> parts) {
        Result r = new Result();
        Archive a = read(c, uri, TYPE_SYNC, r);
        if (a == null) return r;
        JSONObject prefs = a.meta.optJSONObject("prefs");
        Set<String> look = setOf(LOOK_KEYS), layout = setOf(LAYOUT_KEYS), emoji = setOf(EMOJI_RECENT_KEYS);
        SharedPreferences.Editor ed = Prefs.get(c).edit();
        if (prefs != null) {
            Iterator<String> it = prefs.keys();
            while (it.hasNext()) {
                String k = it.next();
                String base = k.endsWith("_sideways") ? k.substring(0, k.length() - 9) : k;
                String part = look.contains(base) ? "look" : layout.contains(base) ? "layout" : emoji.contains(base) ? "emoji" : isContentKey(base) ? null : "rest";
                if (part == null || !parts.contains(part)) continue;
                putJson(ed, k, prefs.optJSONObject(k));
                r.prefs++;
            }
        }
        ed.apply();
        for (Object[] d : a.dbs) mergeDb(c, (String) d[0], (File) d[1], parts, false);
        for (Object[] f : a.files) {
            String rel = (String) f[0];
            if (fileInParts(rel, parts) && writeFile(c, rel, (byte[]) f[1])) r.files++;
        }
        return r;
    }

    static Set<String> setOf(String[] a) {
        Set<String> s = new HashSet<>();
        for (String x : a) s.add(x);
        return s;
    }

    static String tablePart(String t) {
        String l = t.toLowerCase();
        if (l.contains("clip")) return "clipboard";
        if (l.contains("shortcut") || l.contains("template")) return "shortcuts";
        if (l.contains("sticker")) return "stickers";
        if (l.contains("word") || l.contains("bigram") || l.contains("dict") || l.contains("learn")) return "dict";
        return "rest";
    }

    /** Copies tables of a backup db into the live db (replace = delete rows first). parts null = all tables. */
    static void mergeDb(Context c, String name, File src, Set<String> parts, boolean replace) {
        File live = c.getDatabasePath(name);
        try {
            if (!live.exists()) {
                if (parts == null) copy(new FileInputStream(src), new FileOutputStream(live));
                return;
            }
            SQLiteDatabase d = SQLiteDatabase.openDatabase(live.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
            try {
                d.execSQL("ATTACH DATABASE ? AS b", new Object[]{src.getAbsolutePath()});
                List<String> mine = tables(d);
                List<String> theirs = new ArrayList<>();
                try (Cursor cur = d.rawQuery("SELECT name FROM b.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name!='android_metadata'", null)) {
                    while (cur.moveToNext()) theirs.add(cur.getString(0));
                }
                d.beginTransaction();
                try {
                    for (String t : theirs) {
                        if (!mine.contains(t)) continue;
                        if (parts != null && !parts.contains(tablePart(t))) continue;
                        String cols = commonColumns(d, t);
                        if (cols.isEmpty()) continue;
                        String q = "\"" + t.replace("\"", "") + "\"";
                        if (replace) d.execSQL("DELETE FROM main." + q);
                        d.execSQL("INSERT OR REPLACE INTO main." + q + " (" + cols + ") SELECT " + cols + " FROM b." + q);
                    }
                    d.setTransactionSuccessful();
                } finally {
                    d.endTransaction();
                }
                d.execSQL("DETACH DATABASE b");
            } finally {
                d.close();
            }
        } catch (Exception ignored) {
        } finally {
            src.delete();
        }
    }

    static String commonColumns(SQLiteDatabase d, String t) {
        List<String> a = new ArrayList<>(), b = new ArrayList<>();
        String q = t.replace("'", "''");
        try (Cursor cur = d.rawQuery("PRAGMA main.table_info('" + q + "')", null)) { while (cur.moveToNext()) a.add(cur.getString(1)); }
        try (Cursor cur = d.rawQuery("PRAGMA b.table_info('" + q + "')", null)) { while (cur.moveToNext()) b.add(cur.getString(1)); }
        StringBuilder sb = new StringBuilder();
        for (String x : a) if (b.contains(x)) { if (sb.length() > 0) sb.append(','); sb.append('"').append(x.replace("\"", "")).append('"'); }
        return sb.toString();
    }

    static boolean writeFile(Context c, String rel, byte[] data) {
        try {
            File f = new File(c.getFilesDir(), rel);
            if (!f.getCanonicalPath().startsWith(c.getFilesDir().getCanonicalPath())) return false;
            File p = f.getParentFile();
            if (p != null) p.mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Resets all settings to defaults; keeps user content (themes, designs, dictionary, stickers, shortcuts, vault…). */
    static void resetAll(Context c) {
        SharedPreferences sp = Prefs.get(c);
        SharedPreferences.Editor e = sp.edit();
        for (String k : new ArrayList<>(sp.getAll().keySet())) if (!isContentKey(k)) e.remove(k);
        e.commit();
    }
}
