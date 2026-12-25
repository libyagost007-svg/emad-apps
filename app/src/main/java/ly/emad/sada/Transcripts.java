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

/** نصوص المكالمات: حفظ، بحث في الكلام (يرجع اللحظة)، وطابور تفريغ في الخلفية. */
public final class Transcripts {
    private Transcripts() {}

    /** طابور بأولوية: التسجيل اللي فاتحه المستخدم توا يتفرّغ قبل الباقي. */
    private static final class Job implements Comparable<Job> {
        final Rec rec; final Context c; final List<Done> done = new java.util.concurrent.CopyOnWriteArrayList<>(); volatile int pri; final long seq;
        Job(Context c, Rec r, int pri, long seq) { this.c = c; this.rec = r; this.pri = pri; this.seq = seq; }
        public int compareTo(Job o) { return pri != o.pri ? Integer.compare(o.pri, pri) : Long.compare(seq, o.seq); }
    }
    private static final java.util.concurrent.PriorityBlockingQueue<Job> Q = new java.util.concurrent.PriorityBlockingQueue<>();
    private static final java.util.Map<String, Job> jobs = new java.util.concurrent.ConcurrentHashMap<>();
    private static long seqN;
    private static Thread worker;
    /** تقدّم التفريغ الجاري: المقاطع لين توا + النسبة. */
    private static final java.util.Map<String, List<Asr.Seg>> partial = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, Float> progress = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile String running;
    private static final java.util.Map<String, String> errors = new java.util.concurrent.ConcurrentHashMap<>();
    /** آخر خطأ تفريغ لهذا التسجيل (يظهر للمستخدم كما هو). */
    public static String lastError(Rec r) { return r == null || r.file == null ? null : errors.get(r.file); }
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
    /** كم تسجيل في الطابور (للاختبارات ولمحلّل الأخطاء). */
    public static int pendingCount() { return pending.size(); }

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

    /** يحط التسجيل في آخر الطابور (تفريغ تلقائي في الخلفية). */
    public static void enqueue(Context ctx, Rec r, Done done) { add(ctx, r, done, 0); }

    /** فيه طريقة للتفريغ؟ (Gemini بمفتاح، أو المحرك الداخلي منزّل) */
    public static boolean available(Context c) { return Asr.modelReady(c) || GeminiAsr.enabled(c); }

    /** المستخدم طلبه توا: يتقدّم لأول الطابور. */
    public static void enqueueNow(Context ctx, Rec r, Done done) { add(ctx, r, done, 10); }

    private static synchronized void add(Context ctx, Rec r, Done done, int pri) {
        final Context c = ctx.getApplicationContext();
        if (r == null || r.file == null) return;
        Job j = jobs.get(r.file);
        if (j != null) {
            if (done != null) j.done.add(done);
            if (pri > j.pri && Q.remove(j)) { j.pri = pri; Q.add(j); }
            return;
        }
        j = new Job(c, r, pri, seqN++);
        if (done != null) j.done.add(done);
        jobs.put(r.file, j);
        pending.add(r.file);
        Q.add(j);
        if (worker == null) {
            worker = new Thread(Transcripts::loop, "sada-transcribe");
            worker.setPriority(Thread.NORM_PRIORITY - 1);
            worker.setDaemon(true);
            worker.start();
        }
    }

    /**
     * لو التطبيق قفل وسط تفريغ (المحرك نفسه طاح)، العلامة تقعد: نسجّلوها في محلّل الأخطاء ونورّيها للمستخدم مرة.
     * يتنادى عند فتح التطبيق.
     */
    public static void checkCrashMark(Context ctx) {
        Context c = ctx.getApplicationContext();
        File mark = new File(c.getFilesDir(), "asr_running");
        if (!mark.exists() || running != null) return;
        String f = "";
        try { f = Io.readText(mark).trim(); } catch (Throwable ignore) {}
        mark.delete();
        if (!f.isEmpty()) {
            errors.put(f, "أُغلق التطبيق أثناء التفريغ في المرة السابقة");
            Diag.log(c, "تفريغ", "توقف مفاجئ وسط تفريغ " + new File(f).getName() + " (المحرك قفل التطبيق)");
        }
    }

    /** كم تسجيل قدّامه في الطابور. */
    public static int ahead(Rec r) {
        Job me = r == null ? null : jobs.get(r.file);
        if (me == null) return 0;
        int n = running != null && !running.equals(r.file) ? 1 : 0;
        for (Job j : Q) if (j != me && j.compareTo(me) < 0) n++;
        return n;
    }

    public static List<Asr.Seg> partial(Rec r) { List<Asr.Seg> p = r == null ? null : partial.get(r.file); return p == null ? new ArrayList<>() : p; }
    public static float progress(Rec r) { Float f = r == null ? null : progress.get(r.file); return f == null ? 0f : f; }
    public static boolean isRunning(Rec r) { return r != null && r.file != null && r.file.equals(running); }

    private static void loop() {
        while (true) {
            Job j;
            try { j = Q.take(); } catch (InterruptedException e) { return; }
            run(j);
        }
    }

    private static void run(Job j) {
        final Rec r = j.rec;
        final Context c = j.c;
        running = r.file;
        File mark = new File(c.getFilesDir(), "asr_running");
        try { Io.writeText(mark, r.file); } catch (Throwable ignore) {}
        String err = null;
        List<Asr.Seg> segs = null;
        long t0 = System.currentTimeMillis();
        long audioMs = 0;
        String engine = "داخلي";
        try {
            boolean gem = GeminiAsr.enabled(c) && GeminiAsr.online(c);
            if (gem) {
                progress.put(r.file, 0.05f);
                segs = GeminiAsr.transcribe(c, r.file);
                if (segs != null) { save(c, r.file, segs); engine = "Gemini"; }
                else Diag.log(c, "تفريغ", "Gemini ما زبطش (" + GeminiAsr.lastError + ") — نكملوا بالمحرك الداخلي");
            }
            if (segs != null) { /* تم بـ Gemini */ }
            else if (!Asr.modelReady(c)) err = gem ? "Gemini: " + GeminiAsr.lastError + "، والمحرك الداخلي غير منزّل" : "محرك التفريغ غير منزّل";
            else {
                AudioEdit.Pcm p = AudioEdit.decode(c, r.file);
                audioMs = p.durationMs();
                final List<Asr.Seg> acc = Collections.synchronizedList(new ArrayList<>());
                partial.put(r.file, acc);
                progress.put(r.file, 0f);
                segs = Asr.transcribe(c, AudioEdit.toFloat16k(p), (done, total) -> progress.put(r.file, total > 0 ? done / (float) total : 0f),
                        acc::addAll);
                if (segs == null) err = Asr.lastError != null ? Asr.lastError : "فشل التفريغ";
                else save(c, r.file, segs);
            }
        } catch (Throwable t) { err = t.getClass().getSimpleName() + ": " + t.getMessage(); }
        mark.delete();
        if (err != null) errors.put(r.file, err); else errors.remove(r.file);
        partial.remove(r.file);
        progress.remove(r.file);
        jobs.remove(r.file);
        pending.remove(r.file);
        running = null;
        long took = System.currentTimeMillis() - t0;
        Diag.log(c, "تفريغ", (err == null ? "تم (" + engine + "): " + segs.size() + " مقطع، " + (audioMs / 1000) + " ث صوت في " + (took / 1000) + " ث" : "فشل: " + err)
                + " — " + new File(r.file).getName());
        for (Done d : j.done) { try { d.on(segs, err); } catch (Throwable ignore) {} }
    }

    /** النص كامل بالتوقيت (للنسخ والتعديل): سطر لكل مقطع «[دد:ثث] الكلام». */
    public static String asText(List<Asr.Seg> segs) {
        StringBuilder b = new StringBuilder();
        for (Asr.Seg s : segs) {
            long sec = s.t0 / 1000;
            b.append('[').append(String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)).append("] ").append(s.text).append('\n');
        }
        return b.toString().trim();
    }

    /** يرجّع النص المعدّل لمقاطع: السطر اللي يبدأ بتوقيت ياخذه، واللي بدونه يتلصق بالسطر اللي قبله. */
    public static List<Asr.Seg> fromText(String text, List<Asr.Seg> old) {
        List<Asr.Seg> out = new ArrayList<>();
        java.util.regex.Pattern tp = java.util.regex.Pattern.compile("^\\s*\\[(\\d{1,3}):(\\d{2})\\]\\s*(.*)$");
        long lastT = 0;
        for (String line : text.split("\n")) {
            if (line.trim().isEmpty()) continue;
            java.util.regex.Matcher m = tp.matcher(line);
            if (m.matches()) {
                long t = (Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2))) * 1000;
                lastT = t;
                out.add(new Asr.Seg(t, t, m.group(3).trim()));
            } else if (!out.isEmpty()) {
                Asr.Seg p = out.remove(out.size() - 1);
                out.add(new Asr.Seg(p.t0, p.t1, (p.text + " " + line.trim()).trim()));
            } else {
                out.add(new Asr.Seg(lastT, lastT, line.trim()));
            }
        }
        // نهايات المقاطع: بداية اللي بعده (أو نهاية الأصلي)
        long end = old.isEmpty() ? 0 : old.get(old.size() - 1).t1;
        List<Asr.Seg> fixed = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            Asr.Seg s = out.get(i);
            long t1 = i + 1 < out.size() ? out.get(i + 1).t0 : Math.max(end, s.t0);
            fixed.add(new Asr.Seg(s.t0, t1, s.text));
        }
        return fixed;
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
            String meta = norm((r.name == null ? "" : r.name) + " " + (r.number == null ? "" : r.number) + " " + Phone.local(r.number)
                    + " " + (r.note == null ? "" : r.note) + " " + Kind.label(r) + " " + (r.video ? "فيديو" : "صوت") + " " + (r.incoming ? "وارد" : "صادر"));
            boolean metaHit = meta.contains(nq) || (Phone.looksLikeNumber(q) && Phone.matches(r.number, q));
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
