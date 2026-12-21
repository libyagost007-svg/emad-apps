package ly.emad.sada;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;

/** قص ملفات WAV (PCM): الاحتفاظ بمقطع، أو حذف مقطع من النص ولصق الباقي. */
public class WavEdit {

    private static int le32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o+1] & 0xff) << 8) | ((b[o+2] & 0xff) << 16) | ((b[o+3] & 0xff) << 24);
    }
    private static int le16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o+1] & 0xff) << 8); }

    /** يحتفظ بالمقطع [startMs, endMs] فقط. */
    public static boolean keep(File in, File out, int startMs, int endMs) {
        return edit(in, out, startMs, endMs, true);
    }
    /** يحذف المقطع [startMs, endMs] ويلصق ما قبله بما بعده. */
    public static boolean cut(File in, File out, int startMs, int endMs) {
        return edit(in, out, startMs, endMs, false);
    }

    private static boolean edit(File in, File out, int startMs, int endMs, boolean keep) {
        try (RandomAccessFile raf = new RandomAccessFile(in, "r")) {
            byte[] h = new byte[44];
            if (raf.read(h) < 44) return false;
            if (!(h[0]=='R'&&h[1]=='I'&&h[2]=='F'&&h[3]=='F')) return false;
            int channels = le16(h, 22);
            int sampleRate = le32(h, 24);
            int bits = le16(h, 34);
            int frame = channels * bits / 8;
            if (frame <= 0) frame = 2;
            long dataLen = in.length() - 44;
            long bytesPerMs = (long) sampleRate * frame / 1000;

            long sB = align(startMs * bytesPerMs, frame);
            long eB = align(endMs * bytesPerMs, frame);
            if (sB < 0) sB = 0; if (eB > dataLen) eB = dataLen;
            if (sB >= eB) return false;

            // المقاطع المطلوب نسخها (إزاحة داخل بيانات الصوت)
            long[][] ranges;
            if (keep) ranges = new long[][]{ {sB, eB} };
            else ranges = new long[][]{ {0, sB}, {eB, dataLen} };

            long newData = 0;
            for (long[] r : ranges) newData += (r[1] - r[0]);
            if (newData < frame) return false;

            try (FileOutputStream fo = new FileOutputStream(out)) {
                // رأس WAV جديد بنفس الصيغة
                byte[] nh = h.clone();
                putLe32(nh, 4, (int) (36 + newData));
                putLe32(nh, 40, (int) newData);
                fo.write(nh);
                byte[] buf = new byte[1 << 16];
                for (long[] r : ranges) {
                    raf.seek(44 + r[0]);
                    long remain = r[1] - r[0];
                    while (remain > 0) {
                        int toRead = (int) Math.min(buf.length, remain);
                        int n = raf.read(buf, 0, toRead);
                        if (n <= 0) break;
                        fo.write(buf, 0, n);
                        remain -= n;
                    }
                }
            }
            return out.length() > 44;
        } catch (Throwable t) {
            return false;
        }
    }

    private static long align(long v, int frame) { return v - (v % frame); }
    private static void putLe32(byte[] b, int o, int v) {
        b[o] = (byte)(v & 0xff); b[o+1] = (byte)((v>>8)&0xff); b[o+2] = (byte)((v>>16)&0xff); b[o+3] = (byte)((v>>24)&0xff);
    }
}
