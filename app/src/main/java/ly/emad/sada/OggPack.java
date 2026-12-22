package ly.emad.sada;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * أندرويد يكتب كل حزمة Opus (20 مل) في صفحة Ogg بروحها: 50 صفحة في الثانية وكل صفحة 28 بايت زيادة،
 * يعني قرابة 80 ك.ب في الدقيقة فاضية. هذا يعيد تجميع الحزم في صفحات كبيرة (قرابة ثانية للصفحة)
 * بدون إعادة ترميز: نفس الصوت بالضبط، والملف Ogg Opus عادي يشتغل في أي مشغل.
 */
public final class OggPack {
    private OggPack() {}

    private static final class Packet { byte[] data; long granule = -1; }

    private static final int[] CRC = new int[256];
    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) r = (r & 0x80000000) != 0 ? (r << 1) ^ 0x04c11db7 : r << 1;
            CRC[i] = r;
        }
    }

    static int crc(byte[] b, int off, int len) {
        int c = 0;
        for (int i = off; i < off + len; i++) c = (c << 8) ^ CRC[((c >>> 24) ^ (b[i] & 0xff)) & 0xff];
        return c;
    }

    /** يرجع true لو الملف انضغط. أي مشكلة = يخلّي الملف كما هو. */
    public static boolean repack(File f) {
        try {
            byte[] in = Files.readAllBytes(f.toPath());
            List<Packet> packets = new ArrayList<>();
            int serial = 0, p = 0;
            ByteArrayOutputStream cur = null;
            while (p + 27 <= in.length) {
                if (in[p] != 'O' || in[p + 1] != 'g' || in[p + 2] != 'g' || in[p + 3] != 'S') return false;
                long granule = 0;
                for (int i = 0; i < 8; i++) granule |= (long) (in[p + 6 + i] & 0xff) << (8 * i);
                serial = (in[p + 14] & 0xff) | (in[p + 15] & 0xff) << 8 | (in[p + 16] & 0xff) << 16 | (in[p + 17] & 0xff) << 24;
                int nseg = in[p + 26] & 0xff;
                int data = p + 27 + nseg;
                if (data > in.length) return false;
                Packet lastDone = null;
                for (int s = 0; s < nseg; s++) {
                    int len = in[p + 27 + s] & 0xff;
                    if (data + len > in.length) return false;
                    if (cur == null) cur = new ByteArrayOutputStream();
                    cur.write(in, data, len);
                    data += len;
                    if (len < 255) {
                        Packet k = new Packet();
                        k.data = cur.toByteArray();
                        packets.add(k);
                        lastDone = k;
                        cur = null;
                    }
                }
                if (lastDone != null) lastDone.granule = granule;
                p = data;
            }
            if (packets.size() < 4 || cur != null) return false;
            // granule لكل حزمة: من الصفحة اللي خلصت فيها (صفحات أندرويد فيها حزمة وحدة)؛ الناقص نكملوه بالتقدير
            long prev = 0;
            for (int i = 2; i < packets.size(); i++) {
                if (packets.get(i).granule < 0) packets.get(i).granule = prev;
                prev = packets.get(i).granule;
            }
            File tmp = new File(f.getPath() + ".pk");
            int seq = 0;
            try (OutputStream out = new FileOutputStream(tmp)) {
                // OpusHead وOpusTags كل وحدة في صفحتها (شرط Ogg Opus)
                seq = page(out, serial, seq, 0x02, 0, packets.subList(0, 1));
                seq = page(out, serial, seq, 0x00, 0, packets.subList(1, 2));
                int i = 2;
                while (i < packets.size()) {
                    int j = i, lacing = 0;
                    while (j < packets.size() && j - i < 50) {
                        int need = packets.get(j).data.length / 255 + 1;
                        if (lacing + need > 255) break;
                        lacing += need;
                        j++;
                    }
                    if (j == i) return false; // حزمة أكبر من صفحة: نخليه كما هو
                    boolean last = j >= packets.size();
                    seq = page(out, serial, seq, last ? 0x04 : 0x00, packets.get(j - 1).granule, packets.subList(i, j));
                    i = j;
                }
            }
            if (tmp.length() >= f.length() || tmp.length() < 64) { tmp.delete(); return false; }
            if (!f.delete() || !tmp.renameTo(f)) { tmp.delete(); return false; }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static int page(OutputStream out, int serial, int seq, int type, long granule, List<Packet> pk) throws IOException {
        ByteArrayOutputStream lac = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
        for (Packet k : pk) {
            int len = k.data.length;
            while (len >= 255) { lac.write(255); len -= 255; }
            lac.write(len);
            body.write(k.data);
        }
        byte[] l = lac.toByteArray(), b = body.toByteArray();
        byte[] h = new byte[27 + l.length + b.length];
        h[0] = 'O'; h[1] = 'g'; h[2] = 'g'; h[3] = 'S'; h[4] = 0; h[5] = (byte) type;
        for (int i = 0; i < 8; i++) h[6 + i] = (byte) (granule >>> (8 * i));
        for (int i = 0; i < 4; i++) h[14 + i] = (byte) (serial >>> (8 * i));
        for (int i = 0; i < 4; i++) h[18 + i] = (byte) (seq >>> (8 * i));
        h[26] = (byte) l.length;
        System.arraycopy(l, 0, h, 27, l.length);
        System.arraycopy(b, 0, h, 27 + l.length, b.length);
        int c = crc(h, 0, h.length);
        for (int i = 0; i < 4; i++) h[22 + i] = (byte) (c >>> (8 * i));
        out.write(h);
        return seq + 1;
    }
}
