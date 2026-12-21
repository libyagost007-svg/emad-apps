package ly.emad.sada;

import android.media.AudioFormat;
import android.media.AudioRecord;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.RandomAccessFile;

/**
 * يُشغَّل عبر app_process بهوية shell (uid=2000) من خلال جسر ADB داخل صدى.
 * يفتح AudioRecord بمصدر VOICE_CALL لالتقاط الطرفين ويكتب WAV.
 *
 * وضعان:
 *  - مباشر:  ShellRecorder [ثوانٍ] [مصدر] [مسار] [stopFlag]      (للاختبار اليدوي)
 *  - daemon: ShellRecorder daemon [ctrlDir] [مصدر]
 *            يبقى مُقلعًا منتظرًا؛ عند ظهور ctrlDir/start (يحوي مسار WAV) يبدأ فورًا،
 *            ويتوقف عند ظهور ctrlDir/stop. هذا يلغي تأخير إقلاع app_process فلا تُقصّ أول كلمة.
 * المصادر: 1=MIC 4=VOICE_CALL 6=VOICE_RECOGNITION 7=VOICE_COMMUNICATION
 */
public class ShellRecorder {

    private static final int SR = 44100;
    private static final int CH = AudioFormat.CHANNEL_IN_MONO;
    private static final int ENC = AudioFormat.ENCODING_PCM_16BIT;

    public static void main(String[] args) {
        try {
            if (args.length > 0 && "daemon".equals(args[0])) {
                runDaemon(args);
                return;
            }
            int seconds = args.length > 0 ? parseInt(args[0], 15) : 15;
            String src  = args.length > 1 ? args[1].trim() : "4";
            String path = args.length > 2 ? args[2] : "/data/local/tmp/sada_test.wav";
            File stopF  = args.length > 3 ? new File(args[3]) : null;
            int upGain  = args.length > 4 ? parseInt(args[4], 180) : 180;
            int peak;
            if ("dual".equals(src)) peak = recordDual(path, stopF, seconds * 1000L, upGain, true);
            else if ("appdual".equals(src)) peak = recordAppDual(path, stopF, seconds * 1000L, upGain, true);
            else peak = recordSegment(parseInt(src, 4), path, stopF, seconds * 1000L, true);
            System.out.println("DONE peak=" + peak + " path=" + path);
        } catch (Throwable t) {
            System.out.println("ERR " + t);
        }
    }

    private static void runDaemon(String[] args) {
        String ctrl = args.length > 1 ? args[1] : "/data/local/tmp/sada_ctrl";
        int source  = args.length > 2 ? parseInt(args[2], 4) : 4;
        File dir = new File(ctrl);
        dir.mkdirs();
        File startF = new File(dir, "start");
        File stopF = new File(dir, "stop");
        File aliveF = new File(dir, "alive");
        File doneF = new File(dir, "done");
        startF.delete(); stopF.delete();
        // اكتب pid ليستطيع المشغّل إنهاء نسخة قديمة بأمان (بدل pkill الذي يقتل نفسه)
        try { RandomAccessFile pf = new RandomAccessFile(new File(dir, "pid"), "rw"); pf.setLength(0); pf.writeBytes(String.valueOf(android.os.Process.myPid())); pf.close(); } catch (Throwable ignore) {}
        touch(aliveF);
        System.out.println("DAEMON_READY ctrl=" + ctrl);
        while (true) {
            try {
                long lastBeat = 0;
                while (!startF.exists()) {
                    long now = System.currentTimeMillis();
                    if (now - lastBeat > 2000) { touch(aliveF); lastBeat = now; } // نبضة حياة
                    try { Thread.sleep(50); } catch (InterruptedException ignore) {}
                }
                String path = readFirstLine(startF);
                if (path == null || path.isEmpty()) path = "/sdcard/Sada/line/seg.wav";
                startF.delete();
                if (stopF.exists()) stopF.delete();
                doneF.delete();
                touch(aliveF);
                int peak = recordSegment(source, path, stopF, 7200000L, false);
                if (stopF.exists()) stopF.delete();
                // أعلِم التطبيق أن الملف جاهز: done = المسار + أعلى سعة
                try { RandomAccessFile d = new RandomAccessFile(doneF, "rw"); d.setLength(0); d.writeBytes(path + "\n" + peak + "\n"); d.close(); } catch (Throwable ignore) {}
                System.out.println("SEG_DONE peak=" + peak + " path=" + path);
            } catch (Throwable t) {
                System.out.println("DAEMON_ERR " + t);
                try { Thread.sleep(200); } catch (InterruptedException ignore) {}
            }
        }
    }

    private static void touch(File f) {
        try { if (!f.exists()) { new RandomAccessFile(f, "rw").close(); } f.setLastModified(System.currentTimeMillis()); } catch (Throwable ignore) {}
    }

    private static final int VOICE_THRESHOLD = 500;   // فوقها = صوت حقيقي (ليس صمت رنين)
    private static final long REOPEN_MS = 1500;        // أعد فتح AudioRecord كل 1.5ث طالما لا صوت

    /**
     * يسجّل مقطعًا واحدًا حتى stopF أو انقضاء maxMs. يُرجع أعلى سعة، أو -1 عند فشل التهيئة.
     * مهم: فتح VOICE_CALL قبل ردّ الطرف يربط بمسار صامت دائم، لذا نعيد فتح AudioRecord دوريًا
     * طالما لم نلتقط صوتًا، ولا نكتب للملف إلا بعد أول صوت (مع هامش ~200ms) فيبدأ من لحظة الرد.
     */
    private static int recordSegment(int source, String path, File stopF, long maxMs, boolean report) {
        int min = AudioRecord.getMinBufferSize(SR, CH, ENC);
        if (min <= 0) min = SR * 2;
        int buf = min * 2;

        AudioRecord ar = openRec(source, buf);
        if (ar == null) { System.out.println("INIT_FAILED source=" + source); return -1; }

        try {
            RandomAccessFile raf = new RandomAccessFile(path, "rw");
            raf.setLength(0);
            writeWavHeader(raf, SR, 1, 16);

            byte[] b = new byte[buf];
            long total = 0;
            int peak = 0, winPeak = 0;
            boolean audioSeen = false;
            long openTime = System.currentTimeMillis();

            // بفر هامش ما قبل أول صوت (~200ms) حتى لا تُقصّ أول كلمة
            java.util.ArrayDeque<byte[]> roll = new java.util.ArrayDeque<>();
            int rollBytes = 0, rollMax = SR * 2 * 200 / 1000;

            ar.startRecording();
            if (report) System.out.println("REC_START source=" + source + " sr=" + SR);

            long end = System.currentTimeMillis() + maxMs;
            long nextReport = System.currentTimeMillis() + 1000;
            long nextStopCheck = System.currentTimeMillis() + 100;
            while (System.currentTimeMillis() < end) {
                if (stopF != null && System.currentTimeMillis() >= nextStopCheck) {
                    if (stopF.exists()) break;
                    nextStopCheck += 100;
                }
                int n = ar.read(b, 0, b.length);
                if (n > 0) {
                    int chunkPeak = 0;
                    for (int i = 0; i + 1 < n; i += 2) {
                        int s = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
                        int a = Math.abs(s);
                        if (a > chunkPeak) chunkPeak = a;
                    }
                    if (chunkPeak > peak) peak = chunkPeak;
                    if (chunkPeak > winPeak) winPeak = chunkPeak;

                    if (audioSeen) {
                        raf.write(b, 0, n);
                        total += n;
                    } else if (chunkPeak > VOICE_THRESHOLD) {
                        audioSeen = true;
                        for (byte[] c : roll) { raf.write(c); total += c.length; }
                        roll.clear(); rollBytes = 0;
                        raf.write(b, 0, n); total += n;
                        if (report) System.out.println("AUDIO_DETECTED peak=" + chunkPeak);
                    } else {
                        // لا صوت بعد — احتفظ بالهامش وأعد فتح AudioRecord دوريًا
                        byte[] c = java.util.Arrays.copyOf(b, n);
                        roll.addLast(c); rollBytes += n;
                        while (rollBytes > rollMax && roll.size() > 1) rollBytes -= roll.removeFirst().length;
                        if (System.currentTimeMillis() - openTime > REOPEN_MS) {
                            try { ar.stop(); } catch (Throwable ignore) {}
                            try { ar.release(); } catch (Throwable ignore) {}
                            AudioRecord na = openRec(source, buf);
                            if (na == null) { ar = openRec(source, buf); if (ar == null) break; }
                            else ar = na;
                            ar.startRecording();
                            openTime = System.currentTimeMillis();
                        }
                    }
                }
                if (report && System.currentTimeMillis() >= nextReport) {
                    System.out.println("peak=" + winPeak);
                    winPeak = 0;
                    nextReport += 1000;
                }
            }

            try { ar.stop(); } catch (Throwable ignore) {}
            try { ar.release(); } catch (Throwable ignore) {}

            raf.seek(4);  writeIntLE(raf, (int) (36 + total));
            raf.seek(40); writeIntLE(raf, (int) total);
            raf.close();
            return peak;
        } catch (Throwable t) {
            try { ar.release(); } catch (Throwable ignore) {}
            System.out.println("REC_ERR " + t);
            return -1;
        }
    }

    private static final int VOICE_UPLINK = 2;    // صوتي (المايك)
    private static final int VOICE_DOWNLINK = 3;  // صوت الطرف الثاني

    private static final int REMOTE_SUBMIX = 8;   // صوت الخرج (الطرف الثاني في مكالمات التطبيقات)
    private static final int VOICE_COMMUNICATION = 7;

    // مكالمة خط: صوتي (uplink) + الطرف (downlink) مع رفع صوتي
    private static int recordDual(String path, File stopF, long maxMs, int upGainPct, boolean report) {
        return recordMix(VOICE_UPLINK, upGainPct, VOICE_DOWNLINK, 100, 4, path, stopF, maxMs, report);
    }
    // مكالمة تطبيق: صوتي (VOICE_COMMUNICATION) + صوت الطرف (REMOTE_SUBMIX)، ورجوع لصوتي وحده
    private static int recordAppDual(String path, File stopF, long maxMs, int upGainPct, boolean report) {
        return recordMix(VOICE_COMMUNICATION, upGainPct, REMOTE_SUBMIX, 120, VOICE_COMMUNICATION, path, stopF, maxMs, report);
    }

    /**
     * يسجّل مصدرين منفصلين ويخلطهما (gainA/gainB %). يرجع لمصدر fallbackSrc وحده إن تعذّر أحدهما.
     */
    private static int recordMix(int srcA, int gainAPct, int srcB, int gainBPct, int fallbackSrc,
                                 String path, File stopF, long maxMs, boolean report) {
        int min = AudioRecord.getMinBufferSize(SR, CH, ENC);
        if (min <= 0) min = SR * 2;
        int buf = min * 2;

        AudioRecord up = openRec(srcA, buf);
        AudioRecord down = openRec(srcB, buf);
        if (up == null || down == null) {
            if (up != null) try { up.release(); } catch (Throwable ignore) {}
            if (down != null) try { down.release(); } catch (Throwable ignore) {}
            System.out.println("MIX_UNSUPPORTED (" + srcA + "+" + srcB + ") → fallback " + fallbackSrc);
            return recordSegment(fallbackSrc, path, stopF, maxMs, report);
        }
        try {
            RandomAccessFile raf = new RandomAccessFile(path, "rw");
            raf.setLength(0);
            writeWavHeader(raf, SR, 1, 16);

            byte[] bUp = new byte[buf], bDown = new byte[buf];
            byte[] outB = new byte[buf];
            long total = 0; int peak = 0, winPeak = 0;
            boolean audioSeen = false;
            long openTime = System.currentTimeMillis();
            java.util.ArrayDeque<byte[]> roll = new java.util.ArrayDeque<>();
            int rollBytes = 0, rollMax = SR * 2 * 200 / 1000;

            up.startRecording(); down.startRecording();
            if (report) System.out.println("REC_START mix " + srcA + "+" + srcB + " gA=" + gainAPct + "% gB=" + gainBPct + "%");

            long end = System.currentTimeMillis() + maxMs;
            long nextReport = System.currentTimeMillis() + 1000;
            long nextStopCheck = System.currentTimeMillis() + 100;
            while (System.currentTimeMillis() < end) {
                if (stopF != null && System.currentTimeMillis() >= nextStopCheck) {
                    if (stopF.exists()) break;
                    nextStopCheck += 100;
                }
                int n1 = up.read(bUp, 0, bUp.length);
                int n2 = down.read(bDown, 0, bDown.length);
                int n = Math.min(Math.max(n1, 0), Math.max(n2, 0));
                if (n >= 2) {
                    int chunkPeak = 0;
                    for (int i = 0; i + 1 < n; i += 2) {
                        int su = (short) ((bUp[i] & 0xff) | (bUp[i + 1] << 8));
                        int sd = (short) ((bDown[i] & 0xff) | (bDown[i + 1] << 8));
                        int mix = (su * gainAPct / 100) + (sd * gainBPct / 100);
                        if (mix > 32767) mix = 32767; if (mix < -32768) mix = -32768;
                        outB[i] = (byte) (mix & 0xff);
                        outB[i + 1] = (byte) ((mix >> 8) & 0xff);
                        int a = Math.abs(mix);
                        if (a > chunkPeak) chunkPeak = a;
                    }
                    if (chunkPeak > peak) peak = chunkPeak;
                    if (chunkPeak > winPeak) winPeak = chunkPeak;

                    if (audioSeen) {
                        raf.write(outB, 0, n); total += n;
                    } else if (chunkPeak > VOICE_THRESHOLD) {
                        audioSeen = true;
                        for (byte[] c : roll) { raf.write(c); total += c.length; }
                        roll.clear(); rollBytes = 0;
                        raf.write(outB, 0, n); total += n;
                        if (report) System.out.println("AUDIO_DETECTED peak=" + chunkPeak);
                    } else {
                        byte[] c = java.util.Arrays.copyOf(outB, n);
                        roll.addLast(c); rollBytes += n;
                        while (rollBytes > rollMax && roll.size() > 1) rollBytes -= roll.removeFirst().length;
                        if (System.currentTimeMillis() - openTime > REOPEN_MS) {
                            try { up.stop(); up.release(); } catch (Throwable ignore) {}
                            try { down.stop(); down.release(); } catch (Throwable ignore) {}
                            up = openRec(srcA, buf); down = openRec(srcB, buf);
                            if (up == null || down == null) break;
                            up.startRecording(); down.startRecording();
                            openTime = System.currentTimeMillis();
                        }
                    }
                }
                if (report && System.currentTimeMillis() >= nextReport) {
                    System.out.println("peak=" + winPeak); winPeak = 0; nextReport += 1000;
                }
            }

            try { up.stop(); up.release(); } catch (Throwable ignore) {}
            try { down.stop(); down.release(); } catch (Throwable ignore) {}
            raf.seek(4);  writeIntLE(raf, (int) (36 + total));
            raf.seek(40); writeIntLE(raf, (int) total);
            raf.close();
            return peak;
        } catch (Throwable t) {
            try { up.release(); } catch (Throwable ignore) {}
            try { down.release(); } catch (Throwable ignore) {}
            System.out.println("MIX_ERR " + t + " → fallback " + fallbackSrc);
            return recordSegment(fallbackSrc, path, stopF, maxMs, report);
        }
    }

    private static AudioRecord openRec(int source, int buf) {
        try {
            AudioRecord ar = new AudioRecord(source, SR, CH, ENC, buf);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                try { ar.release(); } catch (Throwable ignore) {}
                return null;
            }
            return ar;
        } catch (Throwable t) {
            System.out.println("INIT_EXCEPTION source=" + source + " " + t);
            return null;
        }
    }

    private static String readFirstLine(File f) {
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String s = r.readLine();
            return s == null ? null : s.trim();
        } catch (Throwable t) { return null; }
    }

    private static int parseInt(String s, int d) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return d; }
    }

    private static void writeWavHeader(RandomAccessFile raf, int sr, int channels, int bits) throws Exception {
        int byteRate = sr * channels * bits / 8;
        raf.writeBytes("RIFF");
        writeIntLE(raf, 0);
        raf.writeBytes("WAVE");
        raf.writeBytes("fmt ");
        writeIntLE(raf, 16);
        writeShortLE(raf, (short) 1);
        writeShortLE(raf, (short) channels);
        writeIntLE(raf, sr);
        writeIntLE(raf, byteRate);
        writeShortLE(raf, (short) (channels * bits / 8));
        writeShortLE(raf, (short) bits);
        raf.writeBytes("data");
        writeIntLE(raf, 0);
    }

    private static void writeIntLE(RandomAccessFile raf, int v) throws Exception {
        raf.write(v & 0xff); raf.write((v >> 8) & 0xff); raf.write((v >> 16) & 0xff); raf.write((v >> 24) & 0xff);
    }

    private static void writeShortLE(RandomAccessFile raf, short v) throws Exception {
        raf.write(v & 0xff); raf.write((v >> 8) & 0xff);
    }
}
