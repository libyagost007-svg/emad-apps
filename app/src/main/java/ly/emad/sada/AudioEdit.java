package ly.emad.sada;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * محرك تحرير الصوت لكل الصيغ: يفك أي تسجيل (OGG/Opus، AMR، M4A/AAC، MP3، WAV، 3GP)
 * لصوت خام، يقص ويدمج، ويحفظ النتيجة بالصيغة المختارة في الإعدادات (افتراضيًا Opus: أنقى صوت بأصغر حجم).
 */
public final class AudioEdit {
    private AudioEdit() {}

    /** صوت خام أحادي القناة 16 بت. */
    public static final class Pcm {
        public final short[] s;
        public final int rate;
        public Pcm(short[] s, int rate) { this.s = s; this.rate = rate; }
        public long durationMs() { return rate <= 0 ? 0 : (long) s.length * 1000L / rate; }
    }

    private static final long TIMEOUT_US = 10_000;

    // ---------------- فك الصيغ ----------------

    /** يفك ملف (مسار أو content://) لصوت خام أحادي. */
    public static Pcm decode(Context ctx, String pathOrUri) throws IOException { return decode(ctx, pathOrUri, 0); }

    /** نفسها، بس لو maxMs أكبر من صفر نفكوا أول maxMs بس (ما نضيعوش معالج على باقي الملف). */
    public static Pcm decode(Context ctx, String pathOrUri, long maxMs) throws IOException {
        if (pathOrUri == null) throw new IOException("لا يوجد ملف");
        boolean content = pathOrUri.startsWith("content://");
        if (!content && pathOrUri.toLowerCase(Locale.ROOT).endsWith(".wav")) {
            Pcm w = readWav(new File(pathOrUri));
            if (w != null) return w;
        }
        if (content) {
            // نجرب WAV يدويًا أولاً (بعض الأجهزة ما تفكش audio/raw)
            try (InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(pathOrUri))) {
                byte[] head = new byte[12];
                if (in != null && in.read(head) == 12 && new String(head, 0, 4, "US-ASCII").equals("RIFF")
                        && new String(head, 8, 4, "US-ASCII").equals("WAVE")) {
                    File tmp = File.createTempFile("in", ".wav", ctx.getCacheDir());
                    try (InputStream in2 = ctx.getContentResolver().openInputStream(Uri.parse(pathOrUri));
                         OutputStream out = new FileOutputStream(tmp)) {
                        copy(in2, out);
                    }
                    Pcm w = readWav(tmp);
                    tmp.delete();
                    if (w != null) return w;
                }
            } catch (Exception ignore) {}
        }
        MediaExtractor ex = new MediaExtractor();
        try {
            if (content) ex.setDataSource(ctx, Uri.parse(pathOrUri), null);
            else ex.setDataSource(pathOrUri);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IOException("الملف لا يحتوي على صوت");
            ex.selectTrack(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            MediaCodec dec = MediaCodec.createDecoderByType(mime);
            dec.configure(fmt, null, null, 0);
            dec.start();
            ShortList out = new ShortList();
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            boolean floatPcm = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            int guard = 0;
            while (!outDone && guard < 2_000_000) {
                guard++;
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(TIMEOUT_US);
                    if (ii >= 0) {
                        ByteBuffer b = dec.getInputBuffer(ii);
                        int n = b == null ? -1 : ex.readSampleData(b, 0);
                        if (n >= 0 && maxMs > 0 && ex.getSampleTime() > maxMs * 1000L) n = -1;
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, TIMEOUT_US);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING))
                        floatPcm = of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                } else if (oi >= 0) {
                    ByteBuffer ob = dec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.LITTLE_ENDIAN);
                        if (floatPcm) {
                            int frames = info.size / 4 / Math.max(1, ch);
                            for (int f = 0; f < frames; f++) {
                                float acc = 0;
                                for (int c = 0; c < ch; c++) acc += ob.getFloat();
                                out.add(clip(acc / ch * 32767f));
                            }
                        } else {
                            ShortBuffer sb = ob.asShortBuffer();
                            int frames = sb.remaining() / Math.max(1, ch);
                            for (int f = 0; f < frames; f++) {
                                int acc = 0;
                                for (int c = 0; c < ch; c++) acc += sb.get();
                                out.add((short) (acc / ch));
                            }
                        }
                    }
                    dec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            dec.stop();
            dec.release();
            if (out.size == 0) throw new IOException("تعذّر فك ترميز الصوت");
            return new Pcm(out.toArray(), rate);
        } finally {
            ex.release();
        }
    }

    /** يقرا WAV بصيغة PCM 16 بت (أي عدد قنوات) أو يرجع null. */
    static Pcm readWav(File f) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] hdr = new byte[12];
            raf.readFully(hdr);
            if (!new String(hdr, 0, 4, "US-ASCII").equals("RIFF")) return null;
            int ch = 1, rate = 16000, bits = 16, fmtCode = 1;
            long dataPos = -1, dataLen = 0;
            while (raf.getFilePointer() + 8 <= raf.length()) {
                byte[] ck = new byte[8];
                raf.readFully(ck);
                String id = new String(ck, 0, 4, "US-ASCII");
                long len = (ck[4] & 0xff) | (ck[5] & 0xff) << 8 | (ck[6] & 0xff) << 16 | ((long) (ck[7] & 0xff)) << 24;
                if (id.equals("fmt ")) {
                    byte[] b = new byte[(int) len];
                    raf.readFully(b);
                    ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                    fmtCode = bb.getShort() & 0xffff;
                    ch = bb.getShort();
                    rate = bb.getInt();
                    bb.getInt(); bb.getShort();
                    bits = bb.getShort();
                } else if (id.equals("data")) {
                    dataPos = raf.getFilePointer();
                    dataLen = Math.min(len, raf.length() - dataPos);
                    if (len == 0 || len == 0xFFFFFFFFL) dataLen = raf.length() - dataPos; // ملف لم يُغلق
                    break;
                } else {
                    raf.seek(raf.getFilePointer() + len + (len & 1));
                }
            }
            if (dataPos < 0 || fmtCode != 1 || bits != 16 || ch < 1) return null;
            byte[] data = new byte[(int) dataLen];
            raf.seek(dataPos);
            raf.readFully(data);
            ShortBuffer sb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            int frames = sb.remaining() / ch;
            short[] s = new short[frames];
            for (int i = 0; i < frames; i++) {
                int acc = 0;
                for (int c = 0; c < ch; c++) acc += sb.get();
                s[i] = (short) (acc / ch);
            }
            return new Pcm(s, rate);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------- تحرير ----------------

    /** يغيّر معدّل العينات (استيفاء خطي، كافي للكلام). */
    public static Pcm resample(Pcm p, int rate) {
        if (p.rate == rate || p.s.length == 0) return p;
        int n = (int) ((long) p.s.length * rate / p.rate);
        short[] o = new short[n];
        double step = (double) p.rate / rate;
        for (int i = 0; i < n; i++) {
            double x = i * step;
            int a = (int) x;
            int b = Math.min(a + 1, p.s.length - 1);
            double t = x - a;
            o[i] = (short) Math.round(p.s[a] * (1 - t) + p.s[b] * t);
        }
        return new Pcm(o, rate);
    }

    /**
     * قص: keep=true يحتفظ بالمقطع [startMs, endMs]، وkeep=false يحذفه ويوصل الباقي.
     * fade يضيف دخول وخروج ناعم (وعند الحذف: وصلة ناعمة بدون طقة).
     */
    public static Pcm cut(Pcm p, long startMs, long endMs, boolean keep, boolean fade) {
        int a = clampIdx(p, startMs), b = clampIdx(p, endMs);
        if (b < a) { int t = a; a = b; b = t; }
        int fadeN = fade ? p.rate * 30 / 1000 : 0; // 30 مل ثانية
        if (keep) {
            short[] o = new short[b - a];
            System.arraycopy(p.s, a, o, 0, o.length);
            if (fade) { fadeIn(o, 0, fadeN); fadeOut(o, o.length, fadeN); }
            return new Pcm(o, p.rate);
        }
        short[] o = new short[p.s.length - (b - a)];
        System.arraycopy(p.s, 0, o, 0, a);
        System.arraycopy(p.s, b, o, a, p.s.length - b);
        if (fade && a > 0 && a < o.length) { fadeOut(o, a, fadeN); fadeIn(o, a, fadeN); }
        return new Pcm(o, p.rate);
    }

    /** دمج مقاطع بالترتيب، بفاصل صمت gapMs بينها، على معدّل عينات واحد. */
    public static Pcm concat(List<Pcm> parts, int gapMs, int rate) {
        int gap = rate * Math.max(0, gapMs) / 1000;
        List<Pcm> rs = new ArrayList<>();
        long total = 0;
        for (Pcm p : parts) { Pcm r = resample(p, rate); rs.add(r); total += r.s.length; }
        total += (long) gap * Math.max(0, rs.size() - 1);
        short[] o = new short[(int) total];
        int at = 0;
        for (int i = 0; i < rs.size(); i++) {
            Pcm r = rs.get(i);
            System.arraycopy(r.s, 0, o, at, r.s.length);
            int fadeN = rate * 15 / 1000;
            if (i > 0) fadeIn(o, at, fadeN);
            at += r.s.length;
            if (i < rs.size() - 1) { fadeOut(o, at, fadeN); at += gap; }
        }
        return new Pcm(o, rate);
    }


    /** يحذف أجزاء من نفس التسجيل ويوصّل الباقي بتداخل ناعم 15 مل عند كل وصلة (بدون طقة). */
    public static Pcm removeRanges(Pcm p, List<long[]> ranges) {
        List<long[]> rs = mergeRanges(ranges, p.durationMs());
        ShortList out = new ShortList(p.s.length);
        int xf = Math.max(1, p.rate * 15 / 1000);
        long pos = 0;
        List<long[]> keep = new ArrayList<>();
        for (long[] r : rs) { if (r[0] > pos) keep.add(new long[]{pos, r[0]}); pos = Math.max(pos, r[1]); }
        if (pos < p.durationMs()) keep.add(new long[]{pos, p.durationMs()});
        for (long[] k : keep) {
            int a = clampIdx(p, k[0]), b = clampIdx(p, k[1]);
            if (b <= a) continue;
            if (out.size() >= xf && b - a > xf * 2) {
                // تداخل: آخر xf من الموجود مع أول xf من الجديد
                int base = out.size() - xf;
                for (int i = 0; i < xf; i++) {
                    float g = (i + 1f) / (xf + 1f);
                    out.set(base + i, clip(out.get(base + i) * (1 - g) + p.s[a + i] * g));
                }
                a += xf;
            }
            for (int i = a; i < b; i++) out.add(p.s[i]);
        }
        return new Pcm(out.toArray(), p.rate);
    }

    /** يرتّب الأجزاء ويدمج المتداخل منها. */
    public static List<long[]> mergeRanges(List<long[]> ranges, long dur) {
        List<long[]> rs = new ArrayList<>();
        for (long[] r : ranges) rs.add(new long[]{Math.max(0, Math.min(r[0], r[1])), Math.min(dur, Math.max(r[0], r[1]))});
        rs.sort((x, y) -> Long.compare(x[0], y[0]));
        List<long[]> out = new ArrayList<>();
        for (long[] r : rs) {
            if (r[1] <= r[0]) continue;
            if (!out.isEmpty() && r[0] <= out.get(out.size() - 1)[1]) out.get(out.size() - 1)[1] = Math.max(out.get(out.size() - 1)[1], r[1]);
            else out.add(r);
        }
        return out;
    }

    private static int clampIdx(Pcm p, long ms) {
        long i = ms * p.rate / 1000;
        return (int) Math.max(0, Math.min(p.s.length, i));
    }

    private static void fadeIn(short[] o, int at, int n) {
        for (int i = 0; i < n && at + i < o.length; i++) o[at + i] = (short) (o[at + i] * (i / (float) n));
    }

    private static void fadeOut(short[] o, int end, int n) {
        for (int i = 0; i < n && end - 1 - i >= 0; i++) o[end - 1 - i] = (short) (o[end - 1 - i] * (i / (float) n));
    }

    /** أعلى سعة (0..32767). */
    public static int peak(Pcm p) {
        int m = 0;
        for (short v : p.s) { int a = Math.abs(v); if (a > m) m = a; }
        return m;
    }

    /** قمم مختصرة للرسم (0..1). */
    public static float[] peaks(Pcm p, int buckets) {
        float[] o = new float[Math.max(1, buckets)];
        if (p.s.length == 0) return o;
        int per = Math.max(1, p.s.length / o.length);
        float max = 1;
        for (int i = 0; i < o.length; i++) {
            int m = 0;
            for (int j = i * per; j < Math.min(p.s.length, (i + 1) * per); j++) { int a = Math.abs(p.s[j]); if (a > m) m = a; }
            o[i] = m;
            if (m > max) max = m;
        }
        for (int i = 0; i < o.length; i++) o[i] /= max;
        return o;
    }

    /** للتفريغ: 16 كيلوهرتز بأعداد عشرية. */
    public static float[] toFloat16k(Pcm p) {
        Pcm r = resample(p, 16000);
        float[] f = new float[r.s.length];
        for (int i = 0; i < f.length; i++) f[i] = r.s[i] / 32768f;
        return f;
    }

    // ---------------- الحفظ ----------------

    /** الامتداد المناسب لصيغة الإعدادات. */
    public static String ext(int fmt) {
        switch (fmt) {
            case Store.FMT_AMR_WB: return "awb";
            case Store.FMT_AMR_NB: return "amr";
            case Store.FMT_AAC: return "m4a";
            default: return Build.VERSION.SDK_INT >= 29 && hasEncoder(MediaFormat.MIMETYPE_AUDIO_OPUS) ? "ogg" : "m4a";
        }
    }

    /** يحفظ الصوت بالصيغة المطلوبة. يرجع الملف المكتوب. */
    public static File encode(Pcm p, File out, int fmt, int bitrate) throws IOException {
        String e = ext(fmt);
        switch (e) {
            case "awb": return encodeAmr(resample(p, 16000), out, true, bitrate);
            case "amr": return encodeAmr(resample(p, 8000), out, false, bitrate);
            case "ogg": return encodeMuxed(resample(p, opusRate(p.rate)), out, MediaFormat.MIMETYPE_AUDIO_OPUS,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, bitrate > 0 ? bitrate : 24000);
            default: return encodeMuxed(resample(p, p.rate >= 32000 ? 44100 : (p.rate >= 16000 ? 16000 : 8000)), out,
                    MediaFormat.MIMETYPE_AUDIO_AAC, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, bitrate > 0 ? Math.max(bitrate, 32000) : 64000);
        }
    }

    private static int opusRate(int r) {
        if (r >= 48000) return 48000;
        if (r >= 24000) return 24000;
        if (r >= 16000) return 16000;
        return r >= 12000 ? 12000 : 8000;
    }

    static boolean hasEncoder(String mime) {
        try {
            for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!ci.isEncoder()) continue;
                for (String t : ci.getSupportedTypes()) if (t.equalsIgnoreCase(mime)) return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static File encodeMuxed(Pcm p, File out, String mime, int container, int bitrate) throws IOException {
        MediaFormat f = MediaFormat.createAudioFormat(mime, p.rate, 1);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        if (MediaFormat.MIMETYPE_AUDIO_AAC.equals(mime))
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        MediaCodec enc = MediaCodec.createEncoderByType(mime);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        if (out.exists()) out.delete();
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), container);
        int track = -1;
        boolean started = false;
        try {
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int pos = 0;
            boolean inDone = false, outDone = false;
            long frames = 0;
            while (!outDone) {
                if (!inDone) {
                    int ii = enc.dequeueInputBuffer(TIMEOUT_US);
                    if (ii >= 0) {
                        ByteBuffer b = enc.getInputBuffer(ii);
                        b.clear();
                        b.order(ByteOrder.LITTLE_ENDIAN);
                        int n = Math.min(p.s.length - pos, b.remaining() / 2);
                        long pts = frames * 1_000_000L / p.rate;
                        if (n <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            b.asShortBuffer().put(p.s, pos, n);
                            enc.queueInputBuffer(ii, 0, n * 2, pts, 0);
                            pos += n;
                            frames += n;
                        }
                    }
                }
                int oi = enc.dequeueOutputBuffer(info, TIMEOUT_US);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    started = true;
                } else if (oi >= 0) {
                    ByteBuffer ob = enc.getOutputBuffer(oi);
                    boolean cfg = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (ob != null && info.size > 0 && !cfg && started) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        mux.writeSampleData(track, ob, info);
                    }
                    enc.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
        } finally {
            try { enc.stop(); } catch (Exception ignore) {}
            enc.release();
            try { if (started) mux.stop(); } catch (Exception ignore) {}
            mux.release();
        }
        if (!out.exists() || out.length() < 64) throw new IOException("فشل الحفظ");
        if (container == MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG) OggPack.repack(out);
        return out;
    }

    /** AMR خام (‎#!AMR / ‎#!AMR-WB) — نفس صيغة تسجيلات صدى بـ AMR. */
    private static File encodeAmr(Pcm p, File out, boolean wb, int bitrate) throws IOException {
        String mime = wb ? MediaFormat.MIMETYPE_AUDIO_AMR_WB : MediaFormat.MIMETYPE_AUDIO_AMR_NB;
        MediaFormat f = MediaFormat.createAudioFormat(mime, p.rate, 1);
        f.setInteger(MediaFormat.KEY_BIT_RATE, wb ? (bitrate > 0 ? Math.min(bitrate, 23850) : 23850) : 12200);
        MediaCodec enc = MediaCodec.createEncoderByType(mime);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        try (FileOutputStream fo = new FileOutputStream(out)) {
            fo.write((wb ? "#!AMR-WB\n" : "#!AMR\n").getBytes("US-ASCII"));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int pos = 0;
            boolean inDone = false, outDone = false;
            long frames = 0;
            byte[] tmp = new byte[4096];
            while (!outDone) {
                if (!inDone) {
                    int ii = enc.dequeueInputBuffer(TIMEOUT_US);
                    if (ii >= 0) {
                        ByteBuffer b = enc.getInputBuffer(ii);
                        b.clear();
                        b.order(ByteOrder.LITTLE_ENDIAN);
                        int n = Math.min(p.s.length - pos, b.remaining() / 2);
                        long pts = frames * 1_000_000L / p.rate;
                        if (n <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            b.asShortBuffer().put(p.s, pos, n);
                            enc.queueInputBuffer(ii, 0, n * 2, pts, 0);
                            pos += n;
                            frames += n;
                        }
                    }
                }
                int oi = enc.dequeueOutputBuffer(info, TIMEOUT_US);
                if (oi >= 0) {
                    ByteBuffer ob = enc.getOutputBuffer(oi);
                    if (ob != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ob.position(info.offset);
                        int left = info.size;
                        while (left > 0) {
                            int k = Math.min(left, tmp.length);
                            ob.get(tmp, 0, k);
                            fo.write(tmp, 0, k);
                            left -= k;
                        }
                    }
                    enc.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
        } finally {
            try { enc.stop(); } catch (Exception ignore) {}
            enc.release();
        }
        return out;
    }


    // ---------------- قص أول الملف بدون إعادة ترميز ----------------

    /**
     * يشيل أول ms من الملف في مكانه. Opus/OGG و AAC/M4A بالنسخ المباشر للحزم (بدون فقد جودة وفي لحظة)،
     * AMR بالإطارات، وغيرها بفك وإعادة ترميز. يرجع المدة الباقية بالمل ثانية.
     */
    public static long dropHead(Context c, File f, long ms) throws IOException {
        String n = f.getName().toLowerCase(Locale.ROOT);
        File tmp = new File(f.getPath() + ".cut");
        long kept = -1;
        try {
            if (n.endsWith(".amr") || n.endsWith(".awb")) kept = dropHeadAmr(f, tmp, ms);
            else if (n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".m4a") || n.endsWith(".mp4") || n.endsWith(".aac"))
                kept = dropHeadRemux(f, tmp, ms, n.endsWith(".ogg") || n.endsWith(".opus")
                        ? MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } catch (Throwable t) { kept = -1; }
        if (kept <= 0 || !tmp.exists() || tmp.length() < 64) {
            // احتياط: فك + قص + ترميز
            tmp.delete();
            Pcm p = decode(c, f.getPath());
            Pcm cut = cut(p, ms, p.durationMs(), true, false);
            String ext = n.substring(n.lastIndexOf('.') + 1);
            int fmt = ext.equals("amr") ? Store.FMT_AMR_NB : ext.equals("awb") ? Store.FMT_AMR_WB : ext.equals("ogg") ? Store.FMT_OPUS : Store.FMT_AAC;
            encode(cut, tmp, fmt, 24000);
            kept = cut.durationMs();
        }
        if (!f.delete() || !tmp.renameTo(f)) throw new IOException("تعذّر استبدال الملف");
        if (n.endsWith(".ogg") || n.endsWith(".opus")) OggPack.repack(f);
        return kept;
    }

    private static long dropHeadRemux(File in, File out, long ms, int container) throws IOException {
        if (Build.VERSION.SDK_INT < 29 && container == MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG) return -1;
        MediaExtractor ex = new MediaExtractor();
        MediaMuxer mux = null;
        try {
            ex.setDataSource(in.getPath());
            int tr = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { tr = i; fmt = f; break; }
            }
            if (tr < 0) return -1;
            ex.selectTrack(tr);
            mux = new MediaMuxer(out.getPath(), container);
            int dst = mux.addTrack(fmt);
            mux.start();
            ByteBuffer buf = ByteBuffer.allocate(256 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long cutUs = ms * 1000L, first = -1, last = 0;
            int written = 0;
            while (true) {
                int sz = ex.readSampleData(buf, 0);
                if (sz < 0) break;
                long t = ex.getSampleTime();
                if (t >= cutUs) {
                    if (first < 0) first = t;
                    info.offset = 0;
                    info.size = sz;
                    info.presentationTimeUs = t - first;
                    info.flags = MediaCodec.BUFFER_FLAG_KEY_FRAME;
                    mux.writeSampleData(dst, buf, info);
                    last = t - first;
                    written++;
                }
                ex.advance();
            }
            mux.stop();
            if (written == 0) return -1;
            return last / 1000 + 20;
        } finally {
            ex.release();
            if (mux != null) try { mux.release(); } catch (Throwable ignore) {}
        }
    }

    // أحجام إطارات AMR حسب الوضع (بايت، بدون رأس الإطار)
    private static final int[] AMR_NB = {12, 13, 15, 17, 19, 20, 26, 31, 5, 0, 0, 0, 0, 0, 0, 0};
    private static final int[] AMR_WB = {17, 23, 32, 36, 40, 46, 50, 58, 60, 5, 0, 0, 0, 0, 0, 0};

    private static long dropHeadAmr(File in, File out, long ms) throws IOException {
        byte[] all = java.nio.file.Files.readAllBytes(in.toPath());
        boolean wb = all.length > 9 && new String(all, 0, 9, "US-ASCII").equals("#!AMR-WB\n");
        int head = wb ? 9 : 6;
        int[] tab = wb ? AMR_WB : AMR_NB;
        long skip = ms / 20, frames = 0;
        int pos = head, cutAt = -1;
        while (pos < all.length) {
            if (frames == skip && cutAt < 0) cutAt = pos;
            int mode = (all[pos] >> 3) & 0x0F;
            pos += 1 + tab[mode];
            frames++;
        }
        if (cutAt < 0) return -1;
        try (FileOutputStream o = new FileOutputStream(out)) {
            o.write(all, 0, head);
            o.write(all, cutAt, all.length - cutAt);
        }
        return (frames - skip) * 20;
    }


    // ---------------- موجة محفوظة (فتح فوري ثاني مرة) ----------------

    static File peaksFile(Context c, String path) {
        File d = new File(c.getCacheDir(), "peaks");
        if (!d.exists()) d.mkdirs();
        long len = path.startsWith("content://") ? 0 : new File(path).length();
        return new File(d, Transcripts.sha1(path + "#" + len) + ".pk");
    }

    /** الموجة من الذاكرة لو محفوظة، وإلا null. */
    public static float[] cachedPeaks(Context c, String path) {
        try {
            File f = peaksFile(c, path);
            if (!f.exists()) return null;
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            float[] out = new float[b.length];
            for (int i = 0; i < b.length; i++) out[i] = (b[i] & 0xFF) / 255f;
            return out;
        } catch (Throwable t) { return null; }
    }

    public static void savePeaks(Context c, String path, float[] pk) {
        try {
            byte[] b = new byte[pk.length];
            for (int i = 0; i < pk.length; i++) b[i] = (byte) Math.round(Math.max(0, Math.min(1, pk[i])) * 255);
            java.nio.file.Files.write(peaksFile(c, path).toPath(), b);
        } catch (Throwable ignore) {}
    }

    /** WAV 16 بت أحادي (للاختبارات وللتحويل). */
    public static File writeWav(Pcm p, File out) throws IOException {
        int dataLen = p.s.length * 2;
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes("US-ASCII")).putInt(36 + dataLen).put("WAVE".getBytes("US-ASCII"));
        h.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(p.rate).putInt(p.rate * 2).putShort((short) 2).putShort((short) 16);
        h.put("data".getBytes("US-ASCII")).putInt(dataLen);
        try (FileOutputStream fo = new FileOutputStream(out)) {
            fo.write(h.array());
            ByteBuffer d = ByteBuffer.allocate(dataLen).order(ByteOrder.LITTLE_ENDIAN);
            d.asShortBuffer().put(p.s);
            fo.write(d.array());
        }
        return out;
    }

    private static short clip(float v) { return (short) Math.max(-32768, Math.min(32767, Math.round(v))); }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536]; int r;
        while ((r = in.read(b)) > 0) out.write(b, 0, r);
    }

    /** قائمة قصيرة تتمدد (بدون تغليف كل عينة). */
    static final class ShortList {
        short[] a;
        int size;
        ShortList() { this(1 << 16); }
        ShortList(int cap) { a = new short[Math.max(16, cap)]; }
        int size() { return size; }
        short get(int i) { return a[i]; }
        void set(int i, short v) { a[i] = v; }
        void add(short v) {
            if (size == a.length) { short[] n = new short[a.length * 2]; System.arraycopy(a, 0, n, 0, size); a = n; }
            a[size++] = v;
        }
        short[] toArray() { short[] o = new short[size]; System.arraycopy(a, 0, o, 0, size); return o; }
    }
}
