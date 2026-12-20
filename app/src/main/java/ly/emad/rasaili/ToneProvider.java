package ly.emad.rasaili;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * نسخ النغمات المختارة تنحفظ داخل التطبيق وتتقدم من هنا.
 * أندرويد يرجّع النغمة الافتراضية لو التطبيق ما يقدرش يمنح إذن قراءة رابط النغمة،
 * وروابط نغمات الجوال (content://media/...) من النوع هذا. روابطنا نقدر نمنحها دايماً.
 */
public class ToneProvider extends ContentProvider {
    static final String AUTH = "ly.emad.rasaili.tones";

    static Uri uriFor(String name) { return Uri.parse("content://" + AUTH + "/" + name); }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "tones");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File fileOf(Context c, Uri uri) {
        if (uri == null || !AUTH.equals(uri.getAuthority())) return null;
        String n = uri.getLastPathSegment();
        if (n == null || n.contains("/") || n.contains("..")) return null;
        return new File(dir(c), n);
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileOf(getContext(), uri);
        if (f == null || !f.exists()) throw new FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n == null) return "audio/*";
        n = n.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".m4a") || n.endsWith(".mp4") || n.endsWith(".aac")) return "audio/mp4";
        if (n.endsWith(".wav")) return "audio/x-wav";
        if (n.endsWith(".flac")) return "audio/flac";
        if (n.endsWith(".amr")) return "audio/amr";
        return "audio/ogg";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        File f = fileOf(getContext(), uri);
        MatrixCursor m = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        if (f != null && f.exists()) m.addRow(new Object[]{f.getName(), f.length()});
        return m;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
