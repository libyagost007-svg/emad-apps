package ly.emad.munazzif;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Environment;
import android.provider.ContactsContract;
import android.provider.MediaStore;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** نسخة كاملة من كل الأسماء في ملف vcf داخل Documents/منظف الأسماء. لو فشلت، ما يتغير حتى اسم. */
final class Backup {
    private Backup() { }

    static final String FOLDER = Environment.DIRECTORY_DOCUMENTS + "/منظف الأسماء";

    static final class Made { String name; Uri uri; int count; }

    interface Tick { void on(int done, int total); }

    /** للتجارب بس: نحاكوا ذاكرة مليانة. */
    static volatile boolean failForTest;

    static Made write(Context ctx, List<Model.Contact> book, Tick tick) throws IOException {
        if (failForTest) throw new IOException("No space left on device");
        ContentResolver cr = ctx.getContentResolver();
        List<String> keys = new ArrayList<>();
        for (Model.Contact c : book) if (c.lookup != null && !c.lookup.isEmpty()) keys.add(c.lookup);
        String name = "contacts-" + new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(new Date()) + ".vcf";
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "text/x-vcard");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (uri == null) throw new IOException("ما قدرناش نفتحوا ملف النسخة");
        int cards = 0;
        try (OutputStream out = cr.openOutputStream(uri, "w")) {
            if (out == null) throw new IOException("ما قدرناش نكتبوا ملف النسخة");
            byte[] buf = new byte[16384];
            final byte[] begin = "BEGIN:VCARD".getBytes();
            int match = 0;
            for (int i = 0; i < keys.size(); i += 40) {
                StringBuilder sb = new StringBuilder();
                for (int j = i; j < Math.min(keys.size(), i + 40); j++) { if (sb.length() > 0) sb.append(':'); sb.append(keys.get(j)); }
                Uri u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(sb.toString()));
                try (AssetFileDescriptor fd = cr.openAssetFileDescriptor(u, "r")) {
                    if (fd == null) throw new IOException("ما قدرناش نقروا الأسماء");
                    try (InputStream in = fd.createInputStream()) {
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            for (int k = 0; k < n; k++) {
                                if (buf[k] == begin[match]) { if (++match == begin.length) { cards++; match = 0; } }
                                else match = buf[k] == begin[0] ? 1 : 0;
                            }
                        }
                    }
                }
                if (tick != null) tick.on(Math.min(keys.size(), i + 40), keys.size());
            }
            out.flush();
        } catch (IOException | RuntimeException e) {
            try { cr.delete(uri, null, null); } catch (RuntimeException ignored) { }
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage(), e);
        }
        if (cards < keys.size()) {
            try { cr.delete(uri, null, null); } catch (RuntimeException ignored) { }
            throw new IOException("النسخة ناقصة: " + cards + " من " + keys.size());
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        cr.update(uri, done, null, null);
        Made m = new Made();
        m.name = name; m.uri = uri; m.count = cards;
        return m;
    }
}
