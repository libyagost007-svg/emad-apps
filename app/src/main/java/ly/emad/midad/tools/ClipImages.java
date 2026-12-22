package ly.emad.midad.tools;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.smart.SmartProvider;

/** Images in the clipboard history: copied images and (option «نسخ لقطات الشاشة») new screenshots. Kept in files/clip_images,
 *  de-duplicated by SHA-1, at most 40 MB in all; a clip row holds MARK + file name. Pasted with commitContent. */
final class ClipImages {
    private ClipImages() { }

    static final String MARK = "\u0001img:";
    static final long MAX_TOTAL = 40L * 1024 * 1024, MAX_ONE = 15L * 1024 * 1024;

    static boolean isImage(String clipText) { return clipText != null && clipText.startsWith(MARK); }

    static File file(Context c, String clipText) { return new File(SmartProvider.clipDir(c), clipText.substring(MARK.length())); }

    /** Saves the stream as an image clip (returns false when it is not an image or too big). */
    static boolean add(Context c, InputStream in, String mime) {
        try {
            byte[] b = ToolPages.readAll(in, (int) MAX_ONE);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(b, 0, b.length, o);
            if (o.outWidth <= 0) return false;
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            StringBuilder h = new StringBuilder();
            for (byte x : md.digest(b)) h.append(String.format(Locale.US, "%02x", x));
            String ext = mime != null && mime.contains("png") ? "png" : mime != null && mime.contains("gif") ? "gif" : mime != null && mime.contains("webp") ? "webp" : "jpg";
            File f = new File(SmartProvider.clipDir(c), h + "." + ext);
            if (!f.exists()) try (FileOutputStream out = new FileOutputStream(f)) { out.write(b); }
            TDb.get(c).addClip(MARK + f.getName());
            trim(c);
            return true;
        } catch (Exception e) { return false; }
    }

    /** Keeps the folder under 40 MB and removes files no clip refers to. */
    static void trim(Context c) {
        File[] fs = SmartProvider.clipDir(c).listFiles();
        if (fs == null) return;
        java.util.Set<String> used = new java.util.HashSet<>();
        for (TDb.Clip x : TDb.get(c).clips()) if (isImage(x.text)) used.add(x.text.substring(MARK.length()));
        long total = 0;
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : fs) {
            if (!used.contains(f.getName())) { f.delete(); continue; }
            total += f.length();
            if (total > MAX_TOTAL) { f.delete(); }
        }
    }

    /** The system clipboard holds an image: keep it in the history. */
    static void fromClipboard(Context c) {
        try {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            if (cm == null || !cm.hasPrimaryClip()) return;
            ClipDescription d = cm.getPrimaryClipDescription();
            if (d == null || !d.hasMimeType("image/*")) return;
            if (d.getExtras() != null && d.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return;
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0 || cd.getItemAt(0).getUri() == null) return;
            Uri u = cd.getItemAt(0).getUri();
            if (u.getAuthority() != null && u.getAuthority().equals(SmartProvider.authority(c))) return;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { if (in != null) add(c, in, c.getContentResolver().getType(u)); }
        } catch (Exception ignored) { }
    }

    /** Pastes an image clip into the app, if it takes images here. */
    static void paste(Host h, File f) {
        Context c = h.ctx();
        EditorInfo ei = h.editor();
        InputConnection ic = h.ic();
        String name = f.getName().toLowerCase(Locale.ROOT);
        String mime = name.endsWith(".png") ? "image/png" : name.endsWith(".gif") ? "image/gif" : name.endsWith(".webp") ? "image/webp" : "image/jpeg";
        String[] types = ei == null ? null : ei.contentMimeTypes;
        boolean ok = false;
        if (types != null) for (String t : types) if (ClipDescription.compareMimeTypes(mime, t)) { ok = true; break; }
        if (!ok || ic == null) { h.toast("هذا التطبيق لا يدعم لصق الصور"); return; }
        InputContentInfo info = new InputContentInfo(SmartProvider.clipImage(c, f), new ClipDescription("صورة منسوخة", new String[]{mime}), null);
        boolean done;
        try { done = ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null); } catch (Exception e) { done = false; }
        if (!done) h.toast("تعذّر لصق الصورة");
    }

    static Bitmap thumb(File f, int px) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int s = 1;
        while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    // ------------------------------------------------------------------ screenshots
    private static ContentObserver observer;
    private static long lastId = -1;

    /** Watches new screenshots while the keyboard service lives (option «نسخ لقطات الشاشة» and the photo permission). */
    static synchronized void watchScreenshots(Context ctx) {
        Context c = ctx.getApplicationContext();
        boolean want = ToolPages.screenshotsOn(c);
        ContentResolver cr = c.getContentResolver();
        if (!want) {
            if (observer != null) { try { cr.unregisterContentObserver(observer); } catch (Exception ignored) { } observer = null; }
            return;
        }
        if (observer != null) return;
        HandlerThread t = new HandlerThread("clip-shots");
        t.start();
        observer = new ContentObserver(new Handler(t.getLooper())) {
            @Override public void onChange(boolean self, Uri uri) { newScreenshot(c); }
        };
        try { cr.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer); } catch (Exception e) { observer = null; }
    }

    static void newScreenshot(Context c) {
        if (!ToolPages.screenshotsOn(c) || !Prefs.b(c, "clip_history", true)) return;
        String[] proj = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.IS_PENDING};
        try (Cursor cur = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (cur == null || !cur.moveToFirst()) return;
            long id = cur.getLong(0);
            String name = String.valueOf(cur.getString(1)).toLowerCase(Locale.ROOT), path = String.valueOf(cur.getString(2)).toLowerCase(Locale.ROOT);
            long added = cur.getLong(3);
            if (cur.getInt(5) != 0) return; // still being written: a later change brings it
            if (id == lastId || System.currentTimeMillis() / 1000 - added > 15) return;
            if (!name.contains("screenshot") && !path.contains("screenshot") && !name.contains("لقطة")) return;
            lastId = id;
            Uri u = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
            try (InputStream in = c.getContentResolver().openInputStream(u)) { if (in != null) add(c, in, cur.getString(4)); }
        } catch (Exception ignored) { }
    }
}
