package ly.emad.sada;

import android.content.Context;

import java.io.File;

/**
 * صدى 8: بعد ما تسكّر المكالمة، التسجيل يتعاد ضغطه بـ8 كيلوبت فعلياً:
 * الكلام ياخذ أغلب البتات (حوالي 14)، والسكوت بين الجمل يتخفّض ويسكت المرمّز، والخط ينضغط على نطاقه الحقيقي.
 * من 1.02: قبل الضغط، الطرف الواطي يترفع لمستوى صوتك (لكل جملة، رفع بس)، ضجة خفيفة تنشال، وجمل الخط الضيقة
 * تنضغط بنطاقها والعريضة (صوتك) بنطاق عريض، فالبتات تروح للكلام. والملف Ogg Opus عادي. أي مشكلة = التسجيل الأصلي يقعد زي ما هو.
 */
public final class Sada8 {
    private Sada8() {}

    static final int TARGET_BPS = 8000;
    static boolean loaded;
    static {
        try { System.loadLibrary("sada8"); loaded = true; } catch (Throwable t) { loaded = false; }
    }

    // نفس أعلام s8core.h
    static final int LEVEL = 1, EQ = 2, LIMIT = 4, DENOISE = 8, AUTOBW = 32, DNSOFT = 128;
    static final int WB = 2;
    /** التركيبة اللي فازت في المختبر بنفس الحجم (sada-dsp، 4 جولات): رفع الطرف الواطي لكل جملة + إزالة ضجة خفيفة + سقف ضد التشوه. */
    static final int BASE_FLAGS = LEVEL | LIMIT | DENOISE | DNSOFT;

    /** مكالمة خط على 8 أو 12 كيلوبت: كمان نطاق لكل جملة (جمل الخط الضيقة بنطاقها، وصوتك عريض) — هذا اللي فاز على الأقل.
     *  على 16 و24 وفي مكالمات التطبيقات: نطاق عريض للكل فاز. */
    static int flagsFor(String source, int kbps) {
        boolean line = source == null || source.isEmpty() || "خط".equals(source);
        return line && kbps <= 12 ? BASE_FLAGS | AUTOBW : BASE_FLAGS;
    }

    /** المعالجة والضغط في المحرك (نفس كود المختبر): يرجع معدل الكلام أو -1. */
    static native int nProcess(short[] pcm, int rate, int flags, float gate, int frameMs, int maxBw, int complexity, int targetBps, String out);

    /** يعيد ضغط التسجيل بصدى 8 ويرجع التسجيل الجديد، أو نفس التسجيل لو ما زبطش. */
    public static Rec convert(Context c, Store st, Rec r) {
        if (!loaded || r == null || r.file == null || r.file.startsWith("content://") || r.external) return r;
        File src = new File(r.file);
        if (!src.isFile()) return r;
        long t0 = android.os.SystemClock.uptimeMillis();
        File out = new File(src.getParentFile(), stripExt(src.getName()) + ".s8.tmp");
        try {
            AudioEdit.Pcm p = AudioEdit.resample(AudioEdit.decode(c, r.file), 16000);
            if (p.s.length < 16000) return r;
            int kb = st.sada8Kbps();
            int br = nProcess(p.s, 16000, flagsFor(r.source, kb), 0.08f, 60, WB, 9, kb * 1000, out.getPath());
            if (br <= 0 || out.length() < 64) { out.delete(); return r; }
            long dur = p.durationMs();
            // نتأكدوا إن الملف الجديد يتفك وطوله صح قبل ما نمسحوا الأصل
            long back = AudioEdit.decode(c, out.getPath()).durationMs();
            if (Math.abs(back - dur) > 600) {
                Diag.log(c, "صدى8", "المدة ما تطابقتش (" + back + " مقابل " + dur + ")، خليت الأصل");
                out.delete();
                return r;
            }
            long before = src.length();
            File dst = new File(src.getParentFile(), stripExt(src.getName()) + ".ogg");
            String oldPath = r.file;
            if (!src.delete()) { out.delete(); return r; }
            if (!out.renameTo(dst)) { out.delete(); return r; }
            r.file = dst.getAbsolutePath();
            r.sizeBytes = dst.length();
            r.durationMs = dur;
            st.replaceFile(oldPath, r);
            Diag.log(c, "صدى8", String.format(java.util.Locale.US, "%.0f ث، موازنة ونطاق لكل جملة، الكلام %.1f كيلوبت، الملف %.2f كيلوبت (%d ← %d بايت) في %d مل",
                    dur / 1000.0, br / 1000.0, dst.length() * 8.0 / Math.max(1, dur), before, dst.length(),
                    android.os.SystemClock.uptimeMillis() - t0));
            return r;
        } catch (Throwable e) {
            out.delete();
            Diag.log(c, "صدى8", "ما زبطش، خليت الأصل: " + e.getClass().getSimpleName());
            return r;
        }
    }

    static String stripExt(String n) { int i = n.lastIndexOf('.'); return i > 0 ? n.substring(0, i) : n; }
}
