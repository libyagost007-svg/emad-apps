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
            "key_bottom_gap", "key_popup", "preview_speed", "toolbar_animation", "panel_animation", "layout_transition", "layout_transition_speed", "popup_anim_speed", "popup_effect", "press_light", "press_motion",
            "press_rainbow", "press_spread", "press_all", "press_shapes", "press_strength", "key_aura", "emoji_wheel", "gesture_trail", "cursor_label_fade",
            "high_refresh", "splash_intro", "font_ar", "font_latin", "font_linked", "emoji_style", "suggestion_color", "suggestion_highlight_color",
            "suggestion_text_scale", "suggestion_contrast", "new_kb_icons", "lang_text_scales", "enter_emoji_source", "top_emoji_custom", "my_emoji_first"};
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
    static final class Result { int prefs, files, themes, skipped; long created; boolean other; String version = ""; String error; }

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
        /** A backup of the keyboard the user had before (zip: manifest.json, prefs.json, files/…), see importOther. */
        JSONObject otherManifest, otherPrefs;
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
                    if (total > MAX_BYTES * 2) { r.error = "النسخة الاحتياطية كبيرة جداً."; return null; }
                }
                byte[] data = bo.toByteArray();
                if (n.equals("midad.json")) a.meta = new JSONObject(new String(data, StandardCharsets.UTF_8));
                else if (n.equals("manifest.json")) a.otherManifest = new JSONObject(new String(data, StandardCharsets.UTF_8));
                else if (n.equals("prefs.json")) a.otherPrefs = new JSONObject(new String(data, StandardCharsets.UTF_8));
                else if (n.startsWith("db/")) {
                    File tmp = new File(c.getCacheDir(), "restore_" + new File(n).getName());
                    try (FileOutputStream fo = new FileOutputStream(tmp)) { fo.write(data); }
                    a.dbs.add(new Object[]{new File(n).getName(), tmp});
                } else if (n.startsWith("files/")) a.files.add(new Object[]{n.substring(6), data});
            }
        } catch (Exception ex) {
            r.error = "هذا الملف ليس نسخة احتياطية من مِداد.";
            return null;
        }
        if (a.meta == null && type.equals(TYPE_BACKUP) && isOther(a)) {
            if (a.otherPrefs == null) { r.error = "النسخة الاحتياطية ناقصة."; return null; }
            if (a.otherManifest.optInt("version", 1) > 1) { r.error = "هذه النسخة من إصدار أحدث من التطبيق. حدّث التطبيق أولاً."; return null; }
            r.version = a.otherManifest.optString("app", "");
            r.created = a.otherManifest.optLong("created", 0);
            return a;
        }
        if (a.meta == null || !(type.equals(a.meta.optString("type")) || (type.equals(TYPE_SYNC) && TYPE_BACKUP.equals(a.meta.optString("type"))))) {
            r.error = type.equals(TYPE_SYNC) ? "الملف ليس ملف مزامنة من مِداد." : "هذا الملف ليس نسخة احتياطية من مِداد.";
            return null;
        }
        if (a.meta.optInt("v", 1) > VERSION) {
            r.error = "هذه النسخة من إصدار أحدث من التطبيق. حدّث التطبيق أولاً.";
            return null;
        }
        r.version = a.meta.optString("app_version", "");
        r.created = a.meta.optLong("created", 0);
        return a;
    }

    /** Full restore: replaces prefs, tables and files. */
    static Result restore(Context c, Uri uri) {
        Result r = new Result();
        Archive a = read(c, uri, TYPE_BACKUP, r);
        if (a == null) return r;
        if (a.meta == null) return importOther(c, a, r);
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

    // ---------------- backup of the keyboard used before (to bring the same setup over) ----------------
    // Its file is a zip: manifest.json {"format":"keyboard-pro-backup","version":1,"created":ms,"app":name}, prefs.json
    // ({key:{"t":"b|i|l|f|s|set","v":…}}, the same setting names as ours) and files/<path>: user_words.tsv (word TAB count),
    // user_bigrams.tsv (prev TAB word TAB count), user_added.txt / user_imported.txt (a word a line), shortcuts.json
    // ([{"k","t","template"}]), clipboard.json ([{"t","time","p","folder"}, {"folders":[{"id","name"}]}]), custom_themes.json
    // ([{"id","name","data":{theme},"bg":file}]) with theme_backgrounds/<file>, keyboard_bg.jpg, fonts/<file>, my_stickers/<file>.
    // Only data is read from it: text, numbers, JSON and image / font files copied into our own folders. Nothing in it is run.

    static boolean isOther(Archive a) {
        return a.otherManifest != null && "keyboard-pro-backup".equals(a.otherManifest.optString("format"));
    }

    /** Setting names and their type in this app ("key:t"), so a value of another type is never written. */
    static final String[] KNOWN_TYPES = {
            "ai_about:s", "ai_auto_check:b", "ai_custom:s", "ai_examples:s", "ai_learn:b", "ai_model_:s", "ai_prompt_:s", "ai_provider:s",
            "ai_rl_limit:s", "ai_rl_remaining:s", "ai_show_:b", "ai_url:s", "ai_usage_in:l", "ai_usage_month:s", "ai_usage_out:l", "ai_usage_req:i",
            "ai_voice:b", "ai_voice_auto_lang:b", "ai_voice_model_:s", "app_keyboard_profiles:s", "app_lang:s", "app_look:i", "apply_parts:i",
            "ar_dialects:set", "ar_digits:b", "arabizi:b", "athkar_suggest:b", "athkar_tab:i", "autocap:b", "autocorrect:b", "autocorrect_off:set",
            "backup_clipboard:b", "backup_emoji_fonts:b", "bar_emoji_button:b", "bar_keep_suggestions:b", "behind_blur:i", "behind_glass:b",
            "behind_key_opacity:i", "bg_contrast:b", "bg_dim:i", "bg_image:b", "bg_opacity:i", "big_letters:b", "blur_behind:b", "blur_radius:i",
            "bottom_gap:i", "calc:b", "calc_first:b", "calc_grid:b", "calc_pad:b", "capital_i:b", "clip_confirm_clear:b", "clip_expire:b", "clip_keep:s", "clip_max:i",
            "clip_folders_enabled:b", "clip_full_bar:b", "clip_history:b", "clip_list:b", "clip_oldest_first:b", "clip_pinned_first:b",
            "clip_pinned_on_top:b", "clip_screenshots:b", "clip_sections:b", "clip_show_all:b", "clip_suggest:b", "cur_lang:s",
            "cursor_label_fade:b", "cursor_lens:b", "date_ar_digits:b", "date_format:i", "date_stamps:b", "deco_active:b", "deco_ar:s",
            "deco_enabled:b", "deco_la:s", "delete_gap:i", "delete_gap_ar:i", "delete_gap_en:i", "delete_swipe:b", "double_space:b", "egypt:b",
            "emoji_abc:b", "emoji_counts:s", "emoji_key:b", "emoji_pages:b", "emoji_repeat:b", "emoji_size:i", "emoji_small_delete:b",
            "emoji_style:s", "emoji_sugg:b", "emoji_wheel:b", "emoji_with_globe:b", "enter_emoji:b", "enter_translate:b", "fast_delete:b",
            "field_western_digits:b", "fix_contractions:b", "flick_words:b", "float_height:i", "float_width:i", "float_x:f", "float_y:f",
            "floating_keyboard:b", "font_ar:s", "font_latin:s", "font_linked:b", "gesture:b", "gesture_trail:b", "gif_history:b", "glass_blur:b",
            "glass_keys:b", "glass_keys_edge:i", "glass_keys_sheen:i", "glass_tint:i", "glide_delete_letter:b", "globe_key:b", "gulf:b",
            "hamza_fix:b", "handwriting_enabled:b", "hard_kb_bar:b", "hard_kb_hide:b", "hard_kb_language:b", "hard_kb_shortcuts:s",
            "hard_kb_shortcuts_enabled:b", "height:i", "hidden_tools:s", "hide_composing_line:b", "hide_delete_undo:b", "hide_key_side:i",
            "high_refresh:b", "hijri_format:i", "hw_lang:s", "id:s", "inline_autofill:b", "ios_bar_left:s", "ios_bar_right:s", "ios_bottom_bar:b",
            "ios_layout:b", "iraq:b", "item_suggest:b", "kb_corners:i", "kb_in_use_at:l", "key_3d:b", "key_aura:b", "key_borders:b",
            "key_bottom_gap:i", "key_depth:i", "key_design:s", "key_design_landscape:s", "key_design_preset:s", "key_designs:s", "key_gap_x:i",
            "key_outline:b", "key_outline_w:i", "key_popup:b", "key_round:i", "key_round_custom:b", "key_row_gap:i", "key_squircle:b",
            "key_top_gap:i", "key_transparency:i", "landscape_apart:b", "landscape_height:i", "lang_delete_gap:b", "lang_layouts:s",
            "lang_layouts_landscape:s", "lang_text_scale:b", "langs:s", "layout_edit_landscape:b", "layout_transition:s", "learn:b",
            "letter_digits:b", "levant:b", "literal_quotes:b", "long_press:i", "long_press_letters:b", "merged_langs:set", "mirror_brackets:b",
            "muted:b", "my_dict_words:s", "my_emoji:s", "my_emoji_first:b", "my_emoji_name:s", "my_requests:s", "new_kb_icons:b", "next_word:b",
            "notif_asked:b", "num_sym_page:b", "num_sym_when:i", "number_row:b", "one_handed:i", "other_kb:s", "other_kb_apps:set",
            "panel_animation:b", "popup_blur:b", "press_all:b", "press_light:i", "press_motion:i", "press_rainbow:b", "press_shapes:i",
            "press_spread:i", "press_strength:i", "preview_speed:i", "preview_truncated_suggestions:b", "quick_row:b", "quick_row_items:s",
            "quran_ordered:b", "recent_emoji:s", "request_contact:s", "request_name:s", "requests_updated:b", "row_digits_switch:b", "scan_lang:s",
            "seen_new_themes:s", "select_translate:b", "shortcut_auto:b", "shortcuts_on:b", "show_hints:b", "side_numpad:b", "side_padding:i",
            "small_delete:b", "smart_punct:b", "smart_touch:b", "sms_auto_fill:b", "sms_autofill_permission:b", "sms_codes:b", "sound:b",
            "sound_events:s", "sound_style:i", "sound_vol:i", "space_swipe:i", "spell_underline:b", "splash_intro:b", "split_keyboard:i",
            "split_words:b", "suggestion_color:i", "suggestion_contrast:b", "suggestion_count:i", "suggestion_highlight_color:i",
            "suggestion_text_scale:i", "suggestions:b", "swipe1_down:s", "swipe1_left:s", "swipe1_on:b", "swipe1_right:s", "swipe1_up:s",
            "swipe2_down:s", "swipe2_left:s", "swipe2_right:s", "swipe2_up:s", "symbol_hints:b", "sync_last:l", "sync_last_kind:s", "t:s", "tab:i",
            "tashkeel_key:b", "text_scale:i", "text_scale_ar:i", "text_scale_en:i", "theme:s", "theme_edited:l", "theme_link_card:b",
            "theme_link_qr:b", "theme_links:b", "theme_night_end:i", "theme_night_start:i", "theme_schedule_enabled:b", "time_24:b", "title:s",
            "tone_:s", "tool_suggest:b", "tool_triggers:s", "toolbar_animation:b", "toolbar_borders:b", "toolbar_hidden:b", "toolbar_mirror:b",
            "toolbar_shape:i", "toolbar_size:i", "toolbar_tools:s", "tools_clip_seen:l", "tools_theme_recent:s", "top_emoji_custom:s",
            "top_emoji_mode:i", "top_row_emoji:b", "tr_from:s", "tr_keyboard_online:b", "tr_online:b", "tr_to:s", "translate_ai:b",
            "translate_suggest:b", "vault_notice:b", "vault_suggest:b", "vibrate:b", "vibrate_events:s", "vibrate_ms:i", "vibrate_only_silent:b",
            "vibrate_strength:i", "vibrate_system:b", "voice_ime:s", "voice_in_keyboard:b", "voice_keep_keys:b", "voice_service:s", "voice_tones:b",
    };

    /** Settings that only describe the other app's own state (or are kept in another format here). */
    static final Set<String> OTHER_SKIP = new HashSet<>(java.util.Arrays.asList("pro_plan", "kb_in_use_at", "whats_new_version_seen",
            "seen_new_themes", "push_lang", "requests_updated", "stickers_deleted", "ai_tool_added", "bar_hide_hint_seen", "apply_parts",
            "key_design", "key_designs", "key_design_landscape", "key_design_edited", "theme_edited"));

    static String typeOf(Object v) {
        if (v instanceof Boolean) return "b";
        if (v instanceof Integer) return "i";
        if (v instanceof Long) return "l";
        if (v instanceof Float) return "f";
        if (v instanceof Set) return "set";
        if (v instanceof String) return "s";
        return null;
    }

    static Result importOther(Context c, Archive a, Result r) {
        r.other = true;
        java.util.Map<String, String> known = new java.util.HashMap<>();
        for (String kt : KNOWN_TYPES) { int i = kt.lastIndexOf(':'); known.put(kt.substring(0, i), kt.substring(i + 1)); }
        SharedPreferences sp = Prefs.get(c);
        Map<String, ?> cur = sp.getAll();
        SharedPreferences.Editor ed = sp.edit();
        Iterator<String> it = a.otherPrefs.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject o = a.otherPrefs.optJSONObject(k);
            if (o == null || OTHER_SKIP.contains(k) || isContentKey(k)) { r.skipped++; continue; }
            String base = k.endsWith("_sideways") ? k.substring(0, k.length() - 9) : k;
            String want = known.get(base);
            if (want == null) want = typeOf(cur.get(k));
            if (want == null || !want.equals(o.optString("t"))) { r.skipped++; continue; }
            putJson(ed, k, o);
            r.prefs++;
        }
        ed.commit();
        byte[] themesJson = null;
        java.util.Map<String, byte[]> themeBgs = new java.util.HashMap<>();
        for (Object[] f : a.files) {
            String rel = (String) f[0];
            byte[] data = (byte[]) f[1];
            try {
                if (rel.equals("user_added.txt") || rel.equals("user_imported.txt")) {
                    List<String> words = new ArrayList<>();
                    for (String w : new String(data, StandardCharsets.UTF_8).split("\n")) if (!w.trim().isEmpty()) words.add(w.trim());
                    DataPages.addWords(c, words);
                    r.files++;
                } else if (rel.equals("user_words.tsv")) {
                    importLearned(c, data, false);
                    r.files++;
                } else if (rel.equals("user_bigrams.tsv")) {
                    importLearned(c, data, true);
                    r.files++;
                } else if (rel.equals("shortcuts.json")) {
                    importShortcuts(c, new org.json.JSONArray(new String(data, StandardCharsets.UTF_8)));
                    r.files++;
                } else if (rel.equals("clipboard.json")) {
                    importClips(c, new org.json.JSONArray(new String(data, StandardCharsets.UTF_8)));
                    r.files++;
                } else if (rel.equals("custom_themes.json")) {
                    themesJson = data;
                } else if (rel.startsWith("theme_backgrounds/") && isImage(rel)) {
                    themeBgs.put(rel.substring(18), data);
                } else if (rel.equals("keyboard_bg.jpg")) {
                    if (writeFile(c, "theme/kb_bg.jpg", data)) r.files++;
                } else if (rel.startsWith("fonts/") && (rel.toLowerCase().endsWith(".ttf") || rel.toLowerCase().endsWith(".otf"))) {
                    if (writeFile(c, rel, data)) r.files++;
                } else if (rel.startsWith("my_stickers/") && isImage(rel)) {
                    if (writeFile(c, "stickers/" + rel.substring(12), data)) r.files++;
                } else {
                    r.skipped++;
                }
            } catch (Exception e) {
                r.skipped++;
            }
        }
        if (themesJson != null) {
            try { r.themes = importThemes(c, new org.json.JSONArray(new String(themesJson, StandardCharsets.UTF_8)), themeBgs); r.files++; }
            catch (Exception e) { r.skipped++; }
        }
        return r;
    }

    static boolean isImage(String rel) {
        String l = rel.toLowerCase();
        return l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".webp") || l.endsWith(".gif");
    }

    /** user_words.tsv (word TAB count) or user_bigrams.tsv (prev TAB word TAB count) into the keyboard's word store. */
    static void importLearned(Context c, byte[] data, boolean bigrams) {
        SQLiteDatabase d = ly.emad.midad.Store.get(c).getWritableDatabase();
        d.beginTransaction();
        try {
            int n = 0;
            for (String line : new String(data, StandardCharsets.UTF_8).split("\n")) {
                String[] x = line.split("\t");
                if (n++ > 200000) break;
                try {
                    if (!bigrams && x.length == 2) {
                        String w = ly.emad.midad.Dict.norm(x[0].trim());
                        if (w.length() < 2 || w.length() > 48) continue;
                        int cnt = Math.max(1, Math.min(1000, Integer.parseInt(x[1].trim())));
                        d.execSQL("INSERT INTO words(lang,word,count) VALUES(?,?,?) ON CONFLICT(lang,word) DO UPDATE SET count=MAX(count,excluded.count)",
                                new Object[]{ly.emad.midad.Text.isArabic(w) ? "ar" : "en", w, cnt});
                    } else if (bigrams && x.length == 3) {
                        String p = ly.emad.midad.Dict.norm(x[0].trim()), w = ly.emad.midad.Dict.norm(x[1].trim());
                        if (p.isEmpty() || w.length() < 2 || w.length() > 48) continue;
                        int cnt = Math.max(1, Math.min(1000, Integer.parseInt(x[2].trim())));
                        d.execSQL("INSERT INTO bigrams(lang,prev,word,count) VALUES(?,?,?,?) ON CONFLICT(lang,prev,word) DO UPDATE SET count=MAX(count,excluded.count)",
                                new Object[]{ly.emad.midad.Text.isArabic(w) ? "ar" : "en", p, w, cnt});
                    }
                } catch (NumberFormatException ignored) { }
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    /** Opens the tools database (shortcuts, clipboard), creating it the normal way first. */
    static SQLiteDatabase toolsDb(Context c) {
        try { ly.emad.midad.tools.Tools.expandShortcut(c, "\u0000"); } catch (Throwable ignored) { }
        File f = c.getDatabasePath("tools.db");
        if (!f.exists()) return null;
        return SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
    }

    static void importShortcuts(Context c, org.json.JSONArray arr) {
        SQLiteDatabase d = toolsDb(c);
        if (d == null) return;
        try {
            long now = System.currentTimeMillis();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k").trim(), t = o.optString("t");
                if (k.isEmpty() || t.isEmpty() || k.length() > 64 || t.length() > 5000) continue;
                android.content.ContentValues v = new android.content.ContentValues();
                v.put("key", k);
                v.put("phrase", t);
                v.put("template", o.optBoolean("template") ? 1 : 0);
                v.put("at", now);
                d.insertWithOnConflict("shortcuts", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            }
        } finally {
            d.close();
        }
    }

    static void importClips(Context c, org.json.JSONArray arr) {
        SQLiteDatabase d = toolsDb(c);
        if (d == null) return;
        try {
            java.util.Map<String, Long> folders = new java.util.HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONArray fs = arr.optJSONObject(i) == null ? null : arr.optJSONObject(i).optJSONArray("folders");
                if (fs == null) continue;
                for (int j = 0; j < fs.length(); j++) {
                    JSONObject f = fs.optJSONObject(j);
                    if (f == null || f.optString("name").trim().isEmpty()) continue;
                    String name = f.optString("name").trim();
                    long id;
                    try (Cursor cur = d.rawQuery("SELECT _id FROM folders WHERE name=?", new String[]{name})) {
                        if (cur.moveToFirst()) id = cur.getLong(0);
                        else {
                            android.content.ContentValues v = new android.content.ContentValues();
                            v.put("name", name);
                            v.put("pos", 100 + j);
                            id = d.insert("folders", null, v);
                        }
                    }
                    folders.put(f.optString("id"), id);
                }
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || !o.has("t")) continue;
                String t = o.optString("t");
                if (t.isEmpty()) continue;
                android.content.ContentValues v = new android.content.ContentValues();
                v.put("text", t);
                v.put("at", o.optLong("time", System.currentTimeMillis()));
                v.put("pinned", o.optBoolean("p") ? 1 : 0);
                Long fid = folders.get(o.optString("folder"));
                v.put("folder", fid == null ? 0 : fid);
                d.insert("clips", null, v);
            }
        } finally {
            d.close();
        }
    }

    /** custom_themes.json → «ثيماتي» (same theme fields as ours), each with its background picture. */
    static int importThemes(Context c, org.json.JSONArray arr, java.util.Map<String, byte[]> bgs) throws Exception {
        File f = new File(c.getFilesDir(), "theme/custom_themes.json");
        org.json.JSONArray mine = new org.json.JSONArray();
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int k;
                while ((k = in.read(b)) > 0) bo.write(b, 0, k);
                mine = new org.json.JSONArray(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            } catch (Exception ignored) { }
        }
        int n = 0;
        long base = System.currentTimeMillis();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject e = arr.optJSONObject(i);
            JSONObject data = e == null ? null : e.optJSONObject("data");
            if (data == null) continue;
            String id = "custom_" + (base + i);
            JSONObject t = new JSONObject(data.toString());
            t.put("id", id);
            t.put("name", e.optString("name", "ثيم"));
            t.remove("bgImage");
            String bg = e.optString("bg", "");
            byte[] img = bg.isEmpty() ? null : bgs.get(bg);
            if (img != null && isImage(bg)) {
                String rel = "theme/bg/" + id + ".jpg";
                if (writeFile(c, rel, img)) t.put("bgImage", "file:" + new File(c.getFilesDir(), rel).getAbsolutePath());
            }
            mine.put(t);
            n++;
        }
        if (n > 0) writeFile(c, "theme/custom_themes.json", mine.toString().getBytes(StandardCharsets.UTF_8));
        return n;
    }

    /** Resets all settings to defaults; keeps user content (themes, designs, dictionary, stickers, shortcuts, vault…). */
    static void resetAll(Context c) {
        SharedPreferences sp = Prefs.get(c);
        SharedPreferences.Editor e = sp.edit();
        for (String k : new ArrayList<>(sp.getAll().keySet())) if (!isContentKey(k)) e.remove(k);
        e.commit();
    }
}
