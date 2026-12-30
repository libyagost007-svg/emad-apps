package ly.emad.darb;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import java.io.*;

/** Reports, receipts and transfer notices: saved in Downloads, or handed for reading to the one app he picks. */
public final class Files extends ContentProvider {
    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", PDF = "application/pdf";
    static String type(String n) { return n.endsWith(".pdf") ? PDF : n.endsWith(".jpg") ? "image/jpeg" : XLSX; }

    static void save(Context c, String name, byte[] b) throws IOException {
        ContentResolver r = c.getContentResolver(); ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, type(name)); v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v); if (u == null) throw new IOException(); try (OutputStream o = r.openOutputStream(u)) { o.write(b); } catch (IOException x) { r.delete(u, null, null); throw x; }
    }
    private static File dir(Context c) { File d = new File(c.getCacheDir(), "share"); d.mkdirs(); return d; }
    static Uri keep(Context c, String name, byte[] b) throws IOException { File[] old = dir(c).listFiles(); if (old != null) for (File f : old) f.delete(); try (FileOutputStream o = new FileOutputStream(new File(dir(c), name))) { o.write(b); } return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".files").appendPath(name).build(); }
    private File at(Uri u) throws FileNotFoundException { String n = u.getLastPathSegment(); if (n == null || n.contains("/") || n.contains("..")) throw new FileNotFoundException(); File f = new File(dir(getContext()), n); if (!f.isFile()) throw new FileNotFoundException(); return f; }

    @Override public ParcelFileDescriptor openFile(Uri u, String m) throws FileNotFoundException { if (!"r".equals(m)) throw new SecurityException(); return ParcelFileDescriptor.open(at(u), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { String[] c = p != null ? p : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}; MatrixCursor m = new MatrixCursor(c); try { File f = at(u); Object[] v = new Object[c.length]; for (int i = 0; i < c.length; i++) v[i] = OpenableColumns.DISPLAY_NAME.equals(c[i]) ? f.getName() : OpenableColumns.SIZE.equals(c[i]) ? (Object) f.length() : null; m.addRow(v); } catch (FileNotFoundException ignored) { } return m; }
    @Override public String getType(Uri u) { return type(String.valueOf(u.getLastPathSegment())); }
    @Override public boolean onCreate() { return true; } @Override public Uri insert(Uri u, ContentValues v) { return null; } @Override public int delete(Uri u, String s, String[] a) { return 0; } @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
