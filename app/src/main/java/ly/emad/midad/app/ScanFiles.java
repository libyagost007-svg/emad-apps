package ly.emad.midad.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** One file the camera app writes the photo into (content://ly.emad.midad.scanfiles/photo.jpg); deleted after reading. */
public final class ScanFiles extends ContentProvider {
    static final String AUTH = "ly.emad.midad.scanfiles";

    static File photo(android.content.Context c) {
        File d = new File(c.getCacheDir(), "scan");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, "photo.jpg");
    }

    static Uri uri() { return Uri.parse("content://" + AUTH + "/photo.jpg"); }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"photo.jpg".equals(uri.getLastPathSegment())) throw new FileNotFoundException();
        File f = photo(getContext());
        int m = mode.contains("w") ? ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE
                : ParcelFileDescriptor.MODE_READ_ONLY;
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public String getType(Uri uri) { return "image/jpeg"; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
