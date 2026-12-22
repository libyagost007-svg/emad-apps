package ly.emad.sada;

import android.content.Context;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** نصوص المكالمات: حفظ، بحث في الكلام (يرجع اللحظة)، وطابور تفريغ في الخلفية. */
public final class Transcripts {
    private Transcripts() {}

    private static final ExecutorService Q = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sada-transcribe");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Set<String> pending = Collections.synchronizedSet(new HashSet<>());

    public interface Done { void on(List<Asr.Seg> segs, String error); }

    static File dir(Context c) {
        File d = new File(c.getApplicationContext().getFilesDir(), "transcripts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File fileFor(Context c, String recFile) {
        return new File(dir(c), sha1(recFile) + ".txt");
    }

    public static boolean has(Context c, Rec r) { return r != null && r.file != null && fileFor(c, r.file).exists(); }
    public static boolean isPending(Rec r) { return r != null && pending.contains(r.file); }

    public static List<Asr.Seg> load(Context c, String recFile) {
        List<Asr.Seg> out = new ArrayList<>();
        try {
            File f = fileFor(c, recFile);
            if (!f.exists()) return out;
            for (String line : Io.readText(f).split("\n")) {
                String[] x = line.split("\t", 3);
                if (x.length == 3) out.add(new Asr.Seg(Long.parseLong(x[0]), Long.parseLong(x[1]), x[2]));
            }
        } catch (Exception ignore) {}
        return out;
    }

    public static void save(Context c, String recFile, List<Asr.Seg> segs) {
        StringBuilder b = new StringBuilder();
        for (Asr.Seg s : segs) b.append(s.t0).append('\t').append(s.t1).append('\t').append(s.text.replace('\n', ' ')).append('\n');
        try { Io.writeText(fileFor(c, recFile), b.toString()); } catch (Exception ignore) {}
    }

    public static void delete(Context c, String recFile) {
        try { fileFor(c, recFile).delete(); } catch (Exception ignore) {}
    }

    /** يحط التسجيل في طابور التفريغ (لو المحرك جاهز). */
    public static void enqueue(Context ctx, Rec r, Done done) {
        final Context c = ctx.getApplicationContext();
        if (r == null || r.file == null || !pending.add(r.file)) return;
        Q.execute(() -> {
            String err = null;
            List<Asr.Seg> segs = null;
            try {
                if (!Asr.modelReady(c)) err = "محرك التفريغ مش منزّل";
                else {
                    AudioEdit.Pcm p = AudioEdit.decode(c, r.file);
                    segs = Asr.transcribe(c, AudioEdit.toFloat16k(p), null);
                    if (segs == null) err = Asr.lastError != null ? Asr.lastError : "فشل التفريغ";
                    else save(c, r.file, segs);
                }
            } catch (Throwable t) { err = String.valueOf(t.getMessage()); }
            pending.remove(r.file);
            Diag.log(c, "تفريغ", (err == null ? "تم: " + segs.size() + " مقطع" : "فشل: " + err) + " — " + new File(r.file).getName());
            if (done != null) done.on(segs, err);
        });
    }

    // ---------------- البحث ----------------

    /** نتيجة بحث: التسجيل + اللحظة + سطر الكلام. ms = -1 لما التطابق في الاسم أو الملاحظة. */
    public static final class Hit {
        public final Rec rec;
        public final long ms;
        public final String snippet;
        Hit(Rec rec, long ms, String snippet) { this.rec = rec; this.ms = ms; this.snippet = snippet; }
    }

    /** صف عادي بدون نتيجة بحث. */
    public static Hit plain(Rec r) { return new Hit(r, -1, null); }

    /** يوحّد الكتابة العربية للبحث: بدون تشكيل، الألف والياء والتاء المربوطة بشكل واحد. */
    public static String norm(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.ROOT)
                .replaceAll("[\\u064B-\\u0652\\u0640]", "")
                .replaceAll("[أإآٱ]", "ا")
                .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي');
        StringBuilder b = new StringBuilder(t.length());
        for (char ch : t.toCharArray()) {
            if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + (ch - '٠')));
            else b.append(ch);
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    /** يبحث في الاسم والرقم والملاحظة وكلام المكالمة. */
    public static List<Hit> search(Context c, List<Rec> recs, String q) {
        List<Hit> out = new ArrayList<>();
        String nq = norm(q);
        if (nq.isEmpty()) return out;
        for (Rec r : recs) {
            String meta = norm((r.name == null ? "" : r.name) + " " + (r.number == null ? "" : r.number) + " " + (r.note == null ? "" : r.note));
            boolean metaHit = meta.contains(nq);
            Hit first = null;
            if (r.file != null) {
                for (Asr.Seg s : load(c, r.file)) {
                    if (norm(s.text).contains(nq)) { first = new Hit(r, s.t0, s.text); break; }
                }
            }
            if (first != null) out.add(first);
            else if (metaHit) out.add(new Hit(r, -1, null));
        }
        return out;
    }

    static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format(Locale.US, "%02x", x));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
