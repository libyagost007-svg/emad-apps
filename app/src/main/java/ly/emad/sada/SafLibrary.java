package ly.emad.sada;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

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
            DocumentFile tree = DocumentFile.fromTreeUri(ctx, Uri.parse(s));
            if (tree != null && tree.isDirectory()) collect(tree, out, 3);
        } catch (Exception ignore) {}
        return out;
    }

    private void collect(DocumentFile dir, List<Rec> out, int depth) {
        DocumentFile[] files;
        try { files = dir.listFiles(); } catch (Exception e) { return; }
        if (files == null) return;
        for (DocumentFile f : files) {
            if (f.isDirectory()) {
                if (depth > 0) collect(f, out, depth - 1);
            } else {
                String name = f.getName();
                if (name != null && hasAudioExt(name)) out.add(toRec(f, name));
            }
        }
    }

    private boolean hasAudioExt(String name) {
        String n = name.toLowerCase();
        for (String e : EXTS) if (n.endsWith(e)) return true;
        return false;
    }

    private Rec toRec(DocumentFile f, String name) {
        Rec r = new Rec();
        r.file = f.getUri().toString();
        r.external = true;
        r.source = "كيوب";
        r.time = f.lastModified();
        r.sizeBytes = f.length();
        String[] nn = SamsungLibrary.nameAndNumber(name);
        r.name = nn[0];
        if (nn[1] != null) r.number = nn[1];
        String low = name.toLowerCase();
        r.incoming = name.contains("وارد") || low.contains("incoming") || low.contains("_in_");
        r.durationMs = duration(f.getUri());
        store.applyExtMeta(r);
        return r;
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
