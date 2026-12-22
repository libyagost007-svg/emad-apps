package ly.emad.sada;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * نسخة من كل تسجيل في «Recordings/صدى» في ذاكرة الجوال، باسم يتبحث في الكمبيوتر
 * ومعلومات المكالمة داخل الملف. المقفولة بالبصمة ما تنحطش.
 */
public final class PublicCopy {
    private PublicCopy() {}

    static final String FOLDER = "صدى";

    static String relPath() {
        return (Build.VERSION.SDK_INT >= 31 ? "Recordings/" : "Music/") + FOLDER + "/";
    }

    static Map<String, String> tags(Rec r) {
        Map<String, String> t = new LinkedHashMap<>();
        String num = Phone.local(r.number);
        t.put("TITLE", Names.realName(r) ? r.name.trim() : (num.isEmpty() ? "بدون رقم" : num));
        t.put("ARTIST", num);
        t.put("ALBUM", "صدى · " + Names.type(r));
        t.put("GENRE", r.video ? "فيديو" : "صوت");
        t.put("DATE", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(r.time)));
        t.put("COMMENT", (r.incoming ? "وارد" : "صادر") + " · " + Names.type(r) + (num.isEmpty() ? "" : " · " + num + " · +218" + Phone.key(r.number)));
        return t;
    }

    private static boolean eligible(Rec r) {
        if (r == null || r.external || r.secret || r.file == null || r.file.startsWith("content://")) return false;
        if (Build.VERSION.SDK_INT < 29) return false;
        return new File(r.file).isFile();
    }

    /** اسم نسخة الكمبيوتر الحالي، أو null لو انمسحت. */
    static String currentName(Context c, String pub) {
        if (pub == null || pub.isEmpty()) return null;
        try (Cursor cur = c.getContentResolver().query(Uri.parse(pub), new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Throwable ignore) {}
        return null;
    }

    /** يحط النسخة أو يجددها لو الاسم تغيّر. يرجع true لو Rec تغيّر (لازم يتحفظ). */
    static synchronized boolean sync(Context c, Rec r) {
        if (r != null && r.secret && r.pub != null && !r.pub.isEmpty()) { delete(c, r); r.pub = ""; return true; }
        if (!eligible(r)) return false;
        String want = Names.fileName(r, Names.ext(r.file));
        String have = currentName(c, r.pub);
        File src = new File(r.file);
        String sig = src.length() + ":" + src.lastModified();
        if (have != null && have.equals(want) && sig.equals(r.pubSig)) return false;
        boolean hadPub = r.pub != null && !r.pub.isEmpty();
        if (hadPub && have == null && sig.equals(r.pubSig)) {
            // انمسحت من الكمبيوتر أو المجلد: ما نرجعوهاش من روحنا إلا لو اسمها تغيّر (معلومات جديدة)
            return false;
        }
        if (hadPub) delete(c, r);
        Uri u = insert(c, r, want);
        r.pub = u == null ? "" : u.toString();
        r.pubSig = u == null ? "" : sig;
        return true;
    }

    private static Uri insert(Context c, Rec r, String name) {
        ContentResolver cr = c.getContentResolver();
        Uri u = null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime(Names.ext(r.file)));
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath());
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            v.put(MediaStore.Audio.Media.IS_MUSIC, 0);
            if (r.time > 0) v.put(MediaStore.MediaColumns.DATE_TAKEN, r.time);
            u = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (u == null) return null;
            File f = new File(r.file);
            byte[] withTags = "ogg".equals(Names.ext(r.file)) || "opus".equals(Names.ext(r.file)) ? OggPack.tagged(f, tags(r)) : null;
            try (OutputStream out = cr.openOutputStream(u, "w")) {
                if (out == null) throw new java.io.IOException("no stream");
                if (withTags != null) out.write(withTags);
                else try (InputStream in = new FileInputStream(f)) {
                    byte[] b = new byte[1 << 16]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                }
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(u, done, null, null);
            return u;
        } catch (Throwable t) {
            Diag.log(c, "نسخة", "ما قدرتش نحط نسخة في Recordings/صدى: " + t.getClass().getSimpleName());
            if (u != null) try { cr.delete(u, null, null); } catch (Throwable ignore) {}
            return null;
        }
    }

    static void delete(Context c, Rec r) {
        if (r == null || r.pub == null || r.pub.isEmpty()) return;
        try { c.getContentResolver().delete(Uri.parse(r.pub), null, null); } catch (Throwable ignore) {}
    }

    static String mime(String ext) {
        switch (ext) {
            case "m4a": case "aac": return "audio/mp4";
            case "amr": return "audio/amr";
            case "awb": return "audio/amr-wb";
            case "wav": return "audio/x-wav";
            case "mp3": return "audio/mpeg";
            default: return "audio/ogg";
        }
    }

    /** كل التسجيلات (القديمة كمان): نسخة لكل وحدة ما عندهاش. يرجع عدد اللي تغيّروا. */
    static int syncAll(Context c, Store st) {
        int changed = 0;
        for (Rec r : st.all()) if (sync(c, r)) { st.setPub(r.file, r.pub, r.pubSig); changed++; }
        return changed;
    }
}
