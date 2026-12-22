package ly.emad.midad.kb;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Serves clipboard images (files under filesDir/clipimg) read-only to the app the keyboard sends an image to
 *  (content://ly.emad.midad.clipfiles/<name>). Not exported; access only through the read grant of InputConnection.commitContent. */
public final class ClipFiles extends ContentProvider {
    public static final String AUTHORITY = "ly.emad.midad.clipfiles";
    public static final String DIR = "clipimg";

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** A content Uri for f; a file outside filesDir/clipimg is copied there first. Null when it can't be served. */
    public static Uri uriFor(Context c, File f) {
        try {
            File d = dir(c).getCanonicalFile();
            File cf = f.getCanonicalFile();
            if (!d.equals(cf.getParentFile())) {
                File copy = new File(d, "x_" + Math.abs(cf.getPath().hashCode()) + "_" + cf.length() + ext(cf.getName()));
                if (!copy.exists() || copy.length() != cf.length()) {
                    try (InputStream in = new FileInputStream(cf); OutputStream out = new FileOutputStream(copy)) {
                        byte[] b = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    }
                }
                cf = copy;
            }
            return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(cf.getName()).build();
        } catch (IOException e) {
            return null;
        }
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i).toLowerCase(java.util.Locale.ROOT) : "";
    }

    static String mime(String name) {
        switch (ext(name)) {
            case ".png": return "image/png";
            case ".jpg": case ".jpeg": return "image/jpeg";
            case ".webp": return "image/webp";
            case ".gif": return "image/gif";
            default: return "application/octet-stream";
        }
    }

    private File fileOf(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.startsWith(".")) throw new FileNotFoundException();
        try {
            File d = dir(getContext()).getCanonicalFile();
            File f = new File(d, name).getCanonicalFile();
            if (!d.equals(f.getParentFile()) || !f.isFile()) throw new FileNotFoundException();
            return f;
        } catch (IOException e) {
            throw new FileNotFoundException();
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !"r".equals(mode)) throw new FileNotFoundException("read only");
        return ParcelFileDescriptor.open(fileOf(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        return n == null ? null : mime(n);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f;
        try { f = fileOf(uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
