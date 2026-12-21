package ly.emad.sada;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Binder;

import java.io.RandomAccessFile;

/**
 * تعمل داخل عملية Shizuku بهوية مستخدم shell (uid 2000) — صلاحية كافية لقراءة
 * مصدر صوت المكالمة VOICE_CALL (الطرفين). تسجّل PCM إلى ملف WAV.
 * تُنشأ وتُستدعى عبر Shizuku UserService.
 */
public class ShizukuRecorderService extends IShizukuRecorder.Stub {

    private volatile boolean recording;
    private volatile int peak;
    private String error = "";
    private Thread worker;
    private AudioRecord rec;

    public ShizukuRecorderService() {}
    public ShizukuRecorderService(android.content.Context ctx) {}

    static {
        try {
            // السماح باستخدام الواجهات المخفية داخل عملية shell
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("");
        } catch (Throwable ignore) {}
    }

    @Override
    public synchronized void start(String path, int sampleRate) {
        if (recording) return;
        error = "";
        peak = 0;
        long token = Binder.clearCallingIdentity();
        try {
            int sr = sampleRate > 0 ? sampleRate : 44100;
            int ch = AudioFormat.CHANNEL_IN_MONO;
            int enc = AudioFormat.ENCODING_PCM_16BIT;
            int min = AudioRecord.getMinBufferSize(sr, ch, enc);
            if (min <= 0) min = sr * 2;
            final int buf = min * 2;

            // المصدر الأساسي: VOICE_CALL (الطرفان). يُسمح به لهوية shell.
            rec = tryBuild(MediaRecorder.AudioSource.VOICE_CALL, sr, ch, enc, buf);
            if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
                safeRelease();
                // بدائل: UPLINK+DOWNLINK ثم MIC
                rec = tryBuild(4 /*VOICE_CALL*/, sr, ch, enc, buf);
            }
            if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
                error = "تعذّر تهيئة AudioRecord على VOICE_CALL";
                safeRelease();
                return;
            }

            rec.startRecording();
            recording = true;
            final AudioRecord r = rec;
            final int sampleRateF = sr;
            worker = new Thread(() -> writeWav(r, path, sampleRateF, buf));
            worker.start();
        } catch (Throwable t) {
            error = "خطأ البدء: " + t;
            safeRelease();
            recording = false;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private AudioRecord tryBuild(int source, int sr, int ch, int enc, int buf) {
        try {
            return new AudioRecord(source, sr, ch, enc, buf);
        } catch (Throwable t) {
            error = "فشل المصدر " + source + ": " + t;
            return null;
        }
    }

    private void writeWav(AudioRecord r, String path, int sampleRate, int buf) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(path, "rw");
            raf.setLength(0);
            writeWavHeader(raf, sampleRate, 1, 16);
            byte[] data = new byte[buf];
            long total = 0;
            while (recording) {
                int n = r.read(data, 0, data.length);
                if (n > 0) {
                    raf.write(data, 0, n);
                    total += n;
                    // أعلى سعة
                    for (int i = 0; i + 1 < n; i += 2) {
                        int s = (short) ((data[i + 1] << 8) | (data[i] & 0xff));
                        int a = Math.abs(s);
                        if (a > peak) peak = a;
                    }
                }
            }
            // تحديث أحجام الترويسة
            long dataLen = total;
            long riffLen = 36 + dataLen;
            raf.seek(4);  writeIntLE(raf, (int) riffLen);
            raf.seek(40); writeIntLE(raf, (int) dataLen);
        } catch (Throwable t) {
            error = "خطأ الكتابة: " + t;
        } finally {
            try { if (raf != null) raf.close(); } catch (Throwable ignore) {}
            safeRelease();
        }
    }

    private void writeWavHeader(RandomAccessFile raf, int sampleRate, int channels, int bits) throws Exception {
        int byteRate = sampleRate * channels * bits / 8;
        raf.writeBytes("RIFF");
        writeIntLE(raf, 0); // يُحدَّث لاحقًا
        raf.writeBytes("WAVE");
        raf.writeBytes("fmt ");
        writeIntLE(raf, 16);
        writeShortLE(raf, (short) 1);
        writeShortLE(raf, (short) channels);
        writeIntLE(raf, sampleRate);
        writeIntLE(raf, byteRate);
        writeShortLE(raf, (short) (channels * bits / 8));
        writeShortLE(raf, (short) bits);
        raf.writeBytes("data");
        writeIntLE(raf, 0); // يُحدَّث لاحقًا
    }

    private void writeIntLE(RandomAccessFile raf, int v) throws Exception {
        raf.write(v & 0xff); raf.write((v >> 8) & 0xff); raf.write((v >> 16) & 0xff); raf.write((v >> 24) & 0xff);
    }
    private void writeShortLE(RandomAccessFile raf, short v) throws Exception {
        raf.write(v & 0xff); raf.write((v >> 8) & 0xff);
    }

    @Override
    public synchronized void stop() {
        recording = false;
        try { if (worker != null) worker.join(1500); } catch (Throwable ignore) {}
        worker = null;
        safeRelease();
    }

    private void safeRelease() {
        try { if (rec != null) { try { rec.stop(); } catch (Throwable ignore) {} rec.release(); } } catch (Throwable ignore) {}
        rec = null;
    }

    @Override public boolean isRecording() { return recording; }
    @Override public int peak() { return peak; }
    @Override public String lastError() { return error == null ? "" : error; }

    @Override
    public void destroy() {
        stop();
    }
}
