package ly.emad.sada;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * يقرأ تسجيلات المكالمات التي أنشأتها تطبيقات أخرى (مسجّل سامسونج المدمج وتطبيق كيوب)
 * من مجلداتها المعتادة، ويحوّلها إلى عناصر Rec لعرضها داخل مكتبة صدى.
 */
public class SamsungLibrary {

    // مجلد نسبي (تحت التخزين الخارجي) -> اسم المصدر الظاهر
    private static final Map<String, String> FOLDERS = new LinkedHashMap<>();
    static {
        // مسجّل سامسونج المدمج
        FOLDERS.put("Recordings/Call", "سامسونج");
        FOLDERS.put("Recordings/Call recordings", "سامسونج");
        FOLDERS.put("Call", "سامسونج");
        FOLDERS.put("Recordings/Voice Recorder/Call", "سامسونج");
        // تطبيق كيوب (مواقع التخزين المعتادة)
        FOLDERS.put("Documents/CubeCallRecorder/All", "كيوب");
        FOLDERS.put("CubeCallRecorder/All", "كيوب");
        FOLDERS.put("CubeCallRecorder", "كيوب");
        FOLDERS.put("CubeACR", "كيوب");
        FOLDERS.put("Android/media/com.catalinagroup.callrecorder/CubeACR", "كيوب");
        FOLDERS.put("Android/media/com.catalinagroup.callrecorder", "كيوب");
    }

    private static final String[] EXTS = {".m4a", ".amr", ".3ga", ".mp3", ".ogg", ".aac", ".wav", ".awb"};

    private final Context ctx;
    private final Store store;

    public SamsungLibrary(Context c) {
        this.ctx = c.getApplicationContext();
        this.store = new Store(ctx);
    }

    public List<Rec> scan() {
        List<Rec> out = new ArrayList<>();
        File base = Environment.getExternalStorageDirectory();
        if (base == null) return out;
        for (Map.Entry<String, String> e : FOLDERS.entrySet()) {
            File dir = new File(base, e.getKey());
            if (!dir.isDirectory()) continue;
            collect(dir, e.getValue(), out, 2);
        }
        return out;
    }

    /** يجمع ملفات الصوت من المجلد وأبنائه حتى عمق محدود. */
    private void collect(File dir, String source, List<Rec> out, int depth) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                if (depth > 0) collect(f, source, out, depth - 1);
            } else if (hasAudioExt(f.getName())) {
                out.add(toRec(f, source));
            }
        }
    }

    private boolean hasAudioExt(String name) {
        String n = name.toLowerCase();
        for (String e : EXTS) if (n.endsWith(e)) return true;
        return false;
    }

    private Rec toRec(File f, String source) {
        Rec r = new Rec();
        r.file = f.getAbsolutePath();
        r.external = true;
        r.source = source;
        r.time = f.lastModified();
        r.sizeBytes = f.length();
        String[] nn = SamsungLibrary.nameAndNumber(f.getName());
        r.name = nn[0];
        if (nn[1] != null) r.number = nn[1];
        String low = f.getName().toLowerCase();
        r.incoming = f.getName().contains("وارد") || low.contains("incoming") || low.contains("_in_") || low.contains("-in-");
        return r;
    }

    /** يحاول استخراج اسم/رقم من اسم الملف بإزالة الامتداد وطوابع التاريخ. */
    private String parseName(String fileName) {
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replace("Call recording", "").replace("Call_", "")
                .replace("تسجيل مكالمة", "").replace("Cube_", "").trim();
        String[] parts = n.split("[_\\s@,\\-]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.matches(".*\\d{6,}.*")) continue;  // طابع تاريخ/وقت
            if (p.matches("(?i)(out|in|outgoing|incoming)")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        String name = sb.toString().trim();
        return name.isEmpty() ? "مكالمة" : name;
    }

    private long duration(File f) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getAbsolutePath());
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0;
        } catch (Exception e) {
            return 0;
        } finally {
            try { m.release(); } catch (Exception ignore) {}
        }
    }

    /** من اسم ملف تسجيل (كيوب/سامسونج/ACR): الاسم المقروء ورقم الهاتف لو موجود. */
    static String[] nameAndNumber(String fileName) {
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replace("Call recording", " ").replace("Call_", " ").replace("تسجيل مكالمة", " ")
                .replace("Cube_", " ").replace("Call@", " ");
        String number = null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\+?\\d[\\d ]{6,}\\d").matcher(n);
        while (m.find()) {
            // «0915550001 2026-12-22»: المسافة تلصق الرقم بالسنة — ناخذوا من الأجزاء لين 13 رقم بس
            String d = "";
            for (String tok : m.group().trim().split(" +")) {
                if (!d.isEmpty() && (d + tok).replace("+", "").length() > 13) break;
                d += tok;
            }
            // الطوابع الزمنية (20261222090000 أو 241222) مش أرقام هواتف
            if (d.replace("+", "").length() < 7 || d.matches("(19|20)\\d{6,12}") || d.matches("\\d{6}")) continue;
            number = d; break;
        }
        String[] parts = n.split("[_\\s@,()\\[\\]\\-]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!p.matches(".*\\p{L}.*")) continue;  // أرقام وتواريخ وأوقات
            if (p.matches("(?i)(out|in|outgoing|incoming|cube|call|recording)")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        String name = sb.toString().trim();
        if (name.isEmpty()) name = number != null ? number : "مكالمة";
        return new String[]{name, number};
    }
}
