package ly.emad.midad.theme;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Invisible helper that runs a system file picker (SAF) and hands the chosen Uri back. Needs a manifest entry with a translucent theme. */
public class PickActivity extends Activity {
    public interface Result { void on(Uri uri); }
    private static Result pending;
    private static Intent pendingIntent;

    /** Opens one document of the given mime types. */
    public static void open(Context c, String[] mimes, Result r) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mimes.length == 1 ? mimes[0] : "*/*");
        if (mimes.length > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, mimes);
        start(c, i, r);
    }

    /** Asks where to save a new document. */
    public static void create(Context c, String fileName, String mime, Result r) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, fileName);
        start(c, i, r);
    }

    private static void start(Context c, Intent i, Result r) {
        pending = r;
        pendingIntent = i;
        Intent me = new Intent(c, PickActivity.class);
        if (!(c instanceof Activity)) me.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(me);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        if (pendingIntent == null) { finish(); return; }
        try { startActivityForResult(pendingIntent, 7); } catch (Exception e) { deliver(null); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        deliver(res == RESULT_OK && data != null ? data.getData() : null);
    }

    private void deliver(Uri u) {
        Result r = pending;
        pending = null;
        pendingIntent = null;
        if (u != null) {
            try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
        }
        finish();
        overridePendingTransition(0, 0);
        if (r != null && u != null) r.on(u);
    }
}
