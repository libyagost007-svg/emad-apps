package ly.emad.sada;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/** المُكتشِف الأصلي: يبني android::AudioRecord مباشرةً (زي Cube/ACR) ويجرّب التوليفات. */
public class NativeProbe {

    static boolean loaded = false;
    static String  loadErr = "";
    static {
        try { System.loadLibrary("sadaprobe"); loaded = true; }
        catch (Throwable t) { loadErr = String.valueOf(t); }
    }

    public static native String init();
    public static native String sweep(int[] inputDeviceIds);
    public static native String recordCall(String wavPath, int sampleRate);
    public static native void stopRecord();

    /** يحمّل مكتبة الصوت في العملية عبر AudioRecord حقيقي (مسار الإطار المسموح). */
    private static void warmLoad() {
        try {
            int mb = AudioRecord.getMinBufferSize(8000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (mb <= 0) mb = 4096;
            AudioRecord warm = new AudioRecord(MediaRecorder.AudioSource.MIC, 8000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, mb);
            try { warm.startRecording(); } catch (Throwable ignore) {}
            try { warm.stop(); } catch (Throwable ignore) {}
            warm.release();
        } catch (Throwable ignore) {}
    }

    /** يسجّل مكالمة الخط كاملة بالمحرك الأصلي حتى stopRecord. يُستدعى على خيط خلفي. */
    public static String recordLineCall(Context c, String wavPath) {
        if (!loaded) return "تعذّر تحميل المكتبة: " + loadErr;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int oldMode = am != null ? am.getMode() : 0;
        try {
            warmLoad();
            String s = init();
            if (s == null || !s.contains("ctor=")) {
                // قد يكون ctor غير محلول — سجّل التشخيص
                Diag.log(c, "NATIVE-تسجيل", "init: " + s);
            }
            try { if (am != null) am.setMode(AudioManager.MODE_IN_COMMUNICATION); } catch (Throwable ignore) {}
            return recordCall(wavPath, 16000);
        } catch (Throwable t) {
            return "خطأ: " + t;
        } finally {
            try { if (am != null) am.setMode(oldMode); } catch (Throwable ignore) {}
        }
    }

    /** يُشغَّل أثناء مكالمة نشطة. يرجّع تقريراً نصياً. */
    public static String runDuringCall(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("===== فحص native =====\n");
        if (!loaded) { sb.append("تعذّر تحميل المكتبة: ").append(loadErr).append("\n"); return sb.toString(); }

        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int oldMode = am != null ? am.getMode() : 0;
        try {
            // تحميل libaudioclient.so في العملية عبر AudioRecord حقيقي (مسار الإطار المسموح)
            // حتى يجدها الكود الأصلي في /proc/self/maps بدل dlopen الممنوع
            try {
                int mb = AudioRecord.getMinBufferSize(8000,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (mb <= 0) mb = 4096;
                AudioRecord warm = new AudioRecord(MediaRecorder.AudioSource.MIC, 8000,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, mb);
                try { warm.startRecording(); } catch (Throwable ignore) {}
                try { warm.stop(); } catch (Throwable ignore) {}
                warm.release();
            } catch (Throwable ignore) {}

            sb.append("init: ").append(init()).append("\n");

            java.util.ArrayList<Integer> ids = new java.util.ArrayList<>();
            try {
                for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                    ids.add(d.getId());
                }
            } catch (Throwable ignore) {}
            sb.append("مداخل: ").append(ids).append("\n");
            int[] arr = new int[ids.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = ids.get(i);

            try { am.setMode(AudioManager.MODE_IN_COMMUNICATION); } catch (Throwable ignore) {}
            sb.append("--- النتائج (peak≈0 = مكتوم، peak كبير = صوت) ---\n");
            sb.append(sweep(arr));
        } catch (Throwable t) {
            sb.append("خطأ: ").append(t).append("\n");
        } finally {
            try { if (am != null) am.setMode(oldMode); } catch (Throwable ignore) {}
        }
        return sb.toString();
    }
}
