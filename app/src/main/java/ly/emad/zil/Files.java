package ly.emad.zil;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** يفتح الملفات المحفوظة في تطبيقات ثانية (عارض الصور، PDF…) بدون ما نعطيها وصول لكل الملفات. */
public class Files extends ContentProvider {
    static final String AUTH = "ly.emad.zil.files";

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority(AUTH).appendPath(f.getName())
                .appendQueryParameter("p", f.getAbsolutePath()).build();
    }

    static void open(Activity a, File f) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), mime(f.getName()))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(i, "فتح باستخدام"));
        } catch (RuntimeException e) {
            Ui.toast(a, "لا يوجد تطبيق يفتح هذا الملف");
        }
    }

    static String mime(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        if (ext.equals("opus")) return "audio/ogg";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "application/octet-stream" : m;
    }

    private File file(Uri u) throws FileNotFoundException {
        String p = u.getQueryParameter("p");
        if (p == null) throw new FileNotFoundException();
        try {
            File f = new File(p).getCanonicalFile();
            File base = getContext().getFilesDir().getCanonicalFile();
            if (!f.getPath().startsWith(base.getPath() + File.separator)) throw new FileNotFoundException();
            return f;
        } catch (IOException e) {
            throw new FileNotFoundException();
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) { return mime(uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment()); }

    @Override public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        try {
            File f = file(uri);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
