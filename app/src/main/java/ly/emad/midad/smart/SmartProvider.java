package ly.emad.midad.smart;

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
import java.util.List;

/** Our own small file provider (no androidx): stickers/GIFs we send through commitContent, and the camera output for scan text.
 *  content://<package>.smartfiles/st/<name> → files/stickers/<name>; /cam/<name> → cache/camera/<name>. Not exported; uses grants. */
public class SmartProvider extends ContentProvider {

    public static String authority(Context c) { return c.getPackageName() + ".smartfiles"; }

    public static Uri sticker(Context c, File f) { return Uri.parse("content://" + authority(c) + "/st/" + Uri.encode(f.getName())); }
    public static Uri camera(Context c, File f) { return Uri.parse("content://" + authority(c) + "/cam/" + Uri.encode(f.getName())); }

    public static File stickersDir(Context c) { File d = new File(c.getFilesDir(), "stickers"); d.mkdirs(); return d; }
    public static File cameraDir(Context c) { File d = new File(c.getCacheDir(), "camera"); d.mkdirs(); return d; }
    /** Images kept in the clipboard history (copied images and screenshots). */
    public static File clipDir(Context c) { File d = new File(c.getFilesDir(), "clip_images"); d.mkdirs(); return d; }
    public static Uri clipImage(Context c, File f) { return Uri.parse("content://" + authority(c) + "/clip/" + Uri.encode(f.getName())); }

    File file(Uri uri) throws FileNotFoundException {
        List<String> seg = uri.getPathSegments();
        if (seg.size() != 2) throw new FileNotFoundException();
        String name = seg.get(1);
        if (name.contains("/") || name.contains("..") || name.isEmpty()) throw new FileNotFoundException();
        Context c = getContext();
        if (c == null) throw new FileNotFoundException();
        File dir;
        switch (seg.get(0)) {
            case "st": dir = stickersDir(c); break;
            case "cam": dir = cameraDir(c); break;
            case "clip": dir = clipDir(c); break;
            default: throw new FileNotFoundException();
        }
        return new File(dir, name);
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = file(uri);
        boolean write = mode.contains("w");
        if (write && !uri.getPathSegments().get(0).equals("cam")) throw new FileNotFoundException("read only");
        if (!write && !f.exists()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode));
    }

    @Override public String getType(Uri uri) {
        String p = uri.getLastPathSegment();
        if (p == null) return null;
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".gif")) return "image/gif";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        return "application/octet-stream";
    }

    @Override public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        File f;
        try { f = file(uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = proj == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : proj;
        MatrixCursor mc = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        mc.addRow(row);
        return mc;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
