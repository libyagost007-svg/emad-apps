package ly.emad.midad.smart;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Our animated GIF writer: per-frame median-cut palette (256 colours), LZW, endless loop. Frames are ARGB int arrays. */
public final class GifEncoder {
    private final OutputStream out;
    private final int w, h;
    private boolean started;

    public GifEncoder(OutputStream out, int w, int h) { this.out = out; this.w = w; this.h = h; }

    public void addFrame(int[] argb, int delayMs) throws IOException {
        if (!started) header();
        int[] pal = new int[256];
        byte[] idx = quantize(argb, pal);
        // Graphic control extension: delay in 1/100 s, no transparency.
        int d = Math.max(2, delayMs / 10);
        out.write(new byte[]{0x21, (byte) 0xF9, 4, 0x04, (byte) (d & 0xff), (byte) (d >> 8), 0, 0});
        // Image descriptor with a local colour table of 256 entries.
        out.write(0x2C);
        short16(0); short16(0); short16(w); short16(h);
        out.write(0x87);
        for (int i = 0; i < 256; i++) { out.write((pal[i] >> 16) & 0xff); out.write((pal[i] >> 8) & 0xff); out.write(pal[i] & 0xff); }
        out.write(8);
        lzw(idx);
        out.write(0);
    }

    public void finish() throws IOException {
        if (!started) header();
        out.write(0x3B);
        out.flush();
    }

    private void header() throws IOException {
        started = true;
        out.write("GIF89a".getBytes("US-ASCII"));
        short16(w); short16(h);
        out.write(0x70); // no global table, 8-bit colour resolution
        out.write(0);
        out.write(0);
        // NETSCAPE2.0 loop forever
        out.write(new byte[]{0x21, (byte) 0xFF, 11});
        out.write("NETSCAPE2.0".getBytes("US-ASCII"));
        out.write(new byte[]{3, 1, 0, 0, 0});
    }

    private void short16(int v) throws IOException { out.write(v & 0xff); out.write((v >> 8) & 0xff); }

    // ---------------------------------------------------------------- median cut
    static byte[] quantize(int[] px, int[] pal) {
        int n = px.length, step = Math.max(1, n / 24000);
        int m = (n + step - 1) / step;
        int[] sample = new int[m];
        for (int i = 0, k = 0; i < n && k < m; i += step) sample[k++] = px[i] & 0xFFFFFF;
        List<int[]> boxes = new ArrayList<>();
        boxes.add(new int[]{0, m}); // [from, to) into sample
        while (boxes.size() < 256) {
            int best = -1, bestRange = 0, bestCh = 0;
            for (int b = 0; b < boxes.size(); b++) {
                int[] bx = boxes.get(b);
                if (bx[1] - bx[0] < 2) continue;
                int[] r = ranges(sample, bx[0], bx[1]);
                int ch = r[0] >= r[1] && r[0] >= r[2] ? 0 : r[1] >= r[2] ? 1 : 2;
                int range = r[ch] * (int) Math.sqrt(bx[1] - bx[0]);
                if (range > bestRange) { bestRange = range; best = b; bestCh = ch; }
            }
            if (best < 0 || bestRange == 0) break;
            int[] bx = boxes.get(best);
            sortBy(sample, bx[0], bx[1], bestCh);
            int mid = (bx[0] + bx[1]) / 2;
            boxes.set(best, new int[]{bx[0], mid});
            boxes.add(new int[]{mid, bx[1]});
        }
        int count = boxes.size();
        for (int b = 0; b < count; b++) {
            int[] bx = boxes.get(b);
            long r = 0, g = 0, bl = 0;
            for (int i = bx[0]; i < bx[1]; i++) { int c = sample[i]; r += (c >> 16) & 0xff; g += (c >> 8) & 0xff; bl += c & 0xff; }
            int len = Math.max(1, bx[1] - bx[0]);
            pal[b] = (int) (r / len) << 16 | (int) (g / len) << 8 | (int) (bl / len);
        }
        for (int b = count; b < 256; b++) pal[b] = 0;
        short[] cache = new short[32768];
        Arrays.fill(cache, (short) -1);
        byte[] idx = new byte[n];
        for (int i = 0; i < n; i++) {
            int c = px[i];
            int key = ((c >> 19) & 0x1f) << 10 | ((c >> 11) & 0x1f) << 5 | ((c >> 3) & 0x1f);
            int v = cache[key];
            if (v < 0) {
                int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, bl = c & 0xff, bestD = Integer.MAX_VALUE;
                v = 0;
                for (int k = 0; k < count; k++) {
                    int p = pal[k], dr = r - ((p >> 16) & 0xff), dg = g - ((p >> 8) & 0xff), db = bl - (p & 0xff);
                    int dd = 3 * dr * dr + 4 * dg * dg + 2 * db * db;
                    if (dd < bestD) { bestD = dd; v = k; }
                }
                cache[key] = (short) v;
            }
            idx[i] = (byte) v;
        }
        return idx;
    }

    static int[] ranges(int[] s, int a, int b) {
        int rn = 255, rx = 0, gn = 255, gx = 0, bn = 255, bx = 0;
        for (int i = a; i < b; i++) {
            int c = s[i], r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, bl = c & 0xff;
            if (r < rn) rn = r; if (r > rx) rx = r; if (g < gn) gn = g; if (g > gx) gx = g; if (bl < bn) bn = bl; if (bl > bx) bx = bl;
        }
        return new int[]{rx - rn, gx - gn, bx - bn};
    }

    static void sortBy(int[] s, int a, int b, int ch) {
        int shift = ch == 0 ? 16 : ch == 1 ? 8 : 0;
        // Counting sort on one channel.
        int[] cnt = new int[257];
        for (int i = a; i < b; i++) cnt[((s[i] >> shift) & 0xff) + 1]++;
        for (int i = 1; i < 257; i++) cnt[i] += cnt[i - 1];
        int[] tmp = new int[b - a];
        for (int i = a; i < b; i++) tmp[cnt[(s[i] >> shift) & 0xff]++] = s[i];
        System.arraycopy(tmp, 0, s, a, tmp.length);
    }

    // ---------------------------------------------------------------- LZW (GIF variable-length codes, 8-bit roots)
    private static final int HSIZE = 5003, MAX_CODES = 4096, CLEAR = 256, EOI = 257;
    private final byte[] block = new byte[256];
    private int blockLen, bitBuf, bitCount, nBits, maxCode, nextCode;
    private boolean clearFlag;

    private void lzw(byte[] idx) throws IOException {
        int[] hKey = new int[HSIZE], hVal = new int[HSIZE];
        Arrays.fill(hKey, -1);
        blockLen = 0; bitBuf = 0; bitCount = 0;
        nBits = 9; maxCode = (1 << nBits) - 1; nextCode = EOI + 1; clearFlag = false;
        output(CLEAR);
        int prefix = idx[0] & 0xff;
        for (int i = 1; i < idx.length; i++) {
            int k = idx[i] & 0xff;
            int key = (k << 12) | prefix;
            int hsh = ((k << 4) ^ prefix) % HSIZE;
            boolean found = false;
            while (hKey[hsh] != -1) {
                if (hKey[hsh] == key) { prefix = hVal[hsh]; found = true; break; }
                hsh = (hsh + 1) % HSIZE;
            }
            if (found) continue;
            output(prefix);
            prefix = k;
            if (nextCode < MAX_CODES) {
                hKey[hsh] = key;
                hVal[hsh] = nextCode++;
            } else {
                Arrays.fill(hKey, -1);
                nextCode = EOI + 1;
                clearFlag = true;
                output(CLEAR);
            }
        }
        output(prefix);
        output(EOI);
        if (bitCount > 0) { byteOut(bitBuf & 0xff); bitBuf = 0; bitCount = 0; }
        flushBlock();
    }

    private void output(int code) throws IOException {
        bitBuf |= code << bitCount;
        bitCount += nBits;
        while (bitCount >= 8) { byteOut(bitBuf & 0xff); bitBuf >>>= 8; bitCount -= 8; }
        if (nextCode > maxCode || clearFlag) {
            if (clearFlag) { nBits = 9; maxCode = (1 << nBits) - 1; clearFlag = false; }
            else { nBits++; maxCode = nBits == 12 ? MAX_CODES : (1 << nBits) - 1; }
        }
    }

    private void byteOut(int b) throws IOException {
        block[blockLen++] = (byte) b;
        if (blockLen == 255) flushBlock();
    }

    private void flushBlock() throws IOException {
        if (blockLen == 0) return;
        out.write(blockLen);
        out.write(block, 0, blockLen);
        blockLen = 0;
    }
}
