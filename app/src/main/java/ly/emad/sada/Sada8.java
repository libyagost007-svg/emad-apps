package ly.emad.sada;

import android.content.Context;

import java.io.File;

/**
 * صدى 8: بعد ما تسكّر المكالمة، التسجيل يتعاد ضغطه بـ8 كيلوبت فعلياً:
 * الكلام ياخذ أغلب البتات (حوالي 14)، والسكوت بين الجمل يتخفّض ويسكت المرمّز، والخط ينضغط على نطاقه الحقيقي.
 * الكلام نفسه ما يتلمسش (لا تنظيف ولا فلتر)، والملف Ogg Opus عادي. أي مشكلة = التسجيل الأصلي يقعد زي ما هو.
 */
public final class Sada8 {
    private Sada8() {}

    static final int TARGET_BPS = 8000;
    static boolean loaded;
    static {
        try { System.loadLibrary("sada8"); loaded = true; } catch (Throwable t) { loaded = false; }
    }

    static native int nEncode(short[] pcm16k, byte[] speech, boolean narrow, int targetBps, String out);

    /** كاشف كلام بسيط لكل 20 مل: فوق مستوى الضجة بـ9 ديسيبل = كلام، و60 مل قبله و200 بعده يقعدوا كلام. */
    static byte[] speech(short[] s) {
        int n = s.length / 320;
        if (n == 0) return new byte[0];
        double[] db = new double[n];
        for (int i = 0; i < n; i++) {
            double e = 0;
            for (int j = i * 320; j < (i + 1) * 320; j++) e += (double) s[j] * s[j];
            db[i] = 10 * Math.log10(e / 320 + 1);
        }
        double[] sorted = db.clone();
        java.util.Arrays.sort(sorted);
        double floor = sorted[Math.max(0, (int) (n * 0.10) - 1)];
        byte[] raw = new byte[n];
        for (int i = 0; i < n; i++) raw[i] = (byte) (db[i] > floor + 9 && db[i] > 30 ? 1 : 0);
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) if (raw[i] == 1)
            for (int j = Math.max(0, i - 3); j < Math.min(n, i + 11); j++) out[j] = 1;
        return out;
    }

    /** السكوت بس يتخفّض (×0.08) بانتقال ناعم، والكلام يقعد زي ما هو بالضبط. */
    static void gate(short[] s, byte[] sp) {
        int n = sp.length;
        float[] g = new float[s.length];
        for (int i = 0; i < s.length; i++) {
            int f = i / 320;
            g[i] = f < n && sp[f] == 0 ? 0.08f : 1f;
        }
        // تنعيم 10 مل عشان ما يطلعش طقطقة
        float acc = 0; int w = 160; float[] sm = new float[s.length];
        for (int i = 0; i < s.length; i++) {
            acc += g[i];
            if (i >= w) acc -= g[i - w];
            sm[i] = acc / Math.min(i + 1, w);
        }
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.round(s[i] * sm[i]);
    }

    static double speechShare(byte[] sp) {
        int k = 0; for (byte b : sp) k += b;
        return sp.length == 0 ? 0 : (double) k / sp.length;
    }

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
            short[] s = p.s.clone();
            byte[] sp = speech(s);
            gate(s, sp);
            boolean narrow = "خط".equals(r.source) || r.source == null || r.source.isEmpty();
            int br = nEncode(s, sp, narrow, st.sada8Kbps() * 1000, out.getPath());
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
            Diag.log(c, "صدى8", String.format(java.util.Locale.US, "%.0f ث، الكلام %.0f%% من الوقت، الكلام %.1f كيلوبت، الملف %.2f كيلوبت (%d ← %d بايت) في %d مل",
                    dur / 1000.0, speechShare(sp) * 100, br / 1000.0, dst.length() * 8.0 / Math.max(1, dur), before, dst.length(),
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
