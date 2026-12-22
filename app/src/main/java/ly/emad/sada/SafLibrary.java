package ly.emad.sada;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;


import java.util.ArrayList;
import java.util.List;

/**
 * يقرأ تسجيلات من مجلد اختاره المستخدم يدويًا (SAF)، عادةً مجلد كيوب،
 * عبر DocumentFile — يعمل أيًا كان مكان المجلد ما دام أندرويد يسمح باختياره.
 */
public class SafLibrary {

    private static final String[] EXTS = {".m4a", ".amr", ".3ga", ".mp3", ".ogg", ".aac", ".wav", ".awb"};

    private final Context ctx;
    private final Store store;

    public SafLibrary(Context c) {
        this.ctx = c.getApplicationContext();
        this.store = new Store(ctx);
    }

    public List<Rec> scan() {
        List<Rec> out = new ArrayList<>();
        String s = store.safTree();
        if (s == null) return out;
        try {
            Uri tree = Uri.parse(s);
            collect(tree, android.provider.DocumentsContract.getTreeDocumentId(tree), out, 3);
        } catch (Exception ignore) {}
        return out;
    }

    /**
     * استعلام واحد لكل مجلد (اسم، نوع، حجم، تاريخ لكل الملفات مرة وحدة) بدل استعلامات لكل ملف:
     * 2500 ملف كيوب كانت تاخذ دقايق بـ DocumentFile.
     */
    private void collect(Uri tree, String docId, List<Rec> out, int depth) {
        Uri kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        String[] cols = {android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                android.provider.DocumentsContract.Document.COLUMN_SIZE,
                android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED};
        List<String> dirs = new ArrayList<>();
        try (android.database.Cursor c = ctx.getContentResolver().query(kids, cols, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0), name = c.getString(1), mime = c.getString(2);
                if (android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) { if (depth > 0) dirs.add(id); continue; }
                if (name == null || !hasAudioExt(name)) continue;
                Rec r = new Rec();
                r.file = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
                r.external = true;
                r.source = "كيوب";
                r.sizeBytes = c.isNull(3) ? 0 : c.getLong(3);
                r.time = c.isNull(4) ? 0 : c.getLong(4);
                String[] nn = SamsungLibrary.nameAndNumber(name);
                r.name = nn[0];
                if (nn[1] != null) r.number = nn[1];
                String low = name.toLowerCase();
                r.incoming = name.contains("وارد") || low.contains("incoming") || low.contains("_in_");
                out.add(r);
            }
        } catch (Exception e) { return; }
        for (String d : dirs) collect(tree, d, out, depth - 1);
    }

    private boolean hasAudioExt(String name) {
        String n = name.toLowerCase();
        for (String e : EXTS) if (n.endsWith(e)) return true;
        return false;
    }

    private String parseName(String fileName) {
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        String[] parts = n.split("[_\\s@,\\-]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.matches(".*\\d{6,}.*")) continue;
            if (p.matches("(?i)(out|in|outgoing|incoming|cube)")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        String name = sb.toString().trim();
        return name.isEmpty() ? "مكالمة" : name;
    }

    private long duration(Uri uri) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(ctx, uri);
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0;
        } catch (Exception e) {
            return 0;
        } finally {
            try { m.release(); } catch (Exception ignore) {}
        }
    }
}
