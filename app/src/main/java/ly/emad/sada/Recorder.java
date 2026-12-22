package ly.emad.sada;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaRecorder;
import android.os.Build;
import android.text.format.DateFormat;

import java.io.File;

/**
 * يلفّ MediaRecorder بطريقة كيوب: يبدأ بمصدر، وإذا خرج صامتًا في أول ثوانٍ
 * يبدّل تلقائيًا إلى المصدر التالي داخل نفس المكالمة حتى يجد مصدرًا فيه صوت.
 */
public class Recorder {

    private final Context ctx;
    private final Store store;
    private MediaRecorder mr;
    private File out;
    private long startAt;        // بداية المحاولة الحالية
    private long callStartAt;    // بداية المكالمة (قبل أي تبديل)
    private boolean active;

    private volatile boolean sampling;
    private volatile int peakAmp;
    private Thread sampler;
    private int attempts;        // عدد المصادر المجرّبة في هذه المكالمة

    private static final int SILENCE_THRESHOLD = 450;   // أقل من هذا = صمت
    private static final long PROBE_WINDOW_MS = 3000;    // مهلة فحص كل مصدر

    private String pendingName, pendingNumber, pendingSource, pendingLine;
    private boolean pendingIncoming;

    public Recorder(Context c) {
        this.ctx = c.getApplicationContext();
        this.store = new Store(ctx);
    }

    public boolean isActive() { return active; }

    private boolean forceMic;
    public void setForceMic(boolean f) { this.forceMic = f; }

    /** اسم الجهة يتحسّن أثناء المكالمة (إشعار التطبيق يجيب الاسم بعد شوية). */
    public synchronized void setName(String name) { if (name != null && !name.isEmpty()) this.pendingName = name; }
    public synchronized String name() { return pendingName; }
    public synchronized void forceName(String name) { this.pendingName = name; }
    public synchronized void setSource(String source) { this.pendingSource = source; this.pendingLine = null; }
    public synchronized void setNumber(String number) { this.pendingNumber = number; }

    public void setMeta(String name, String number, String source, String line, boolean incoming) {
        this.pendingName = name;
        this.pendingNumber = number;
        this.pendingSource = source;
        this.pendingLine = line;
        this.pendingIncoming = incoming;
    }

    private String ext() {
        switch (store.format()) {
            case Store.FMT_AMR_WB: return "awb";
            case Store.FMT_AMR_NB: return "amr";
            case Store.FMT_AAC: return "m4a";
            default: return "ogg";
        }
    }

    private void configure(MediaRecorder r, int source) {
        r.setAudioSource(source);
        r.setAudioChannels(1); // أحادي القناة = أصغر حجم (الصوت البشري لا يحتاج استريو)
        int fmt = store.format();
        int q = store.quality();
        switch (fmt) {
            case Store.FMT_AMR_WB:
                r.setOutputFormat(MediaRecorder.OutputFormat.AMR_WB);
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_WB);
                r.setAudioSamplingRate(16000);
                r.setAudioEncodingBitRate(q == Store.Q_NORMAL ? 15850 : 23850);
                break;
            case Store.FMT_AMR_NB:
                r.setOutputFormat(MediaRecorder.OutputFormat.AMR_NB);
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
                r.setAudioSamplingRate(8000);
                r.setAudioEncodingBitRate(12200);
                break;
            case Store.FMT_AAC:
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                r.setAudioSamplingRate(q == Store.Q_MAX ? 48000 : 44100);
                r.setAudioEncodingBitRate(q == Store.Q_NORMAL ? 64000 : (q == Store.Q_HIGH ? 96000 : 128000));
                break;
            default: // OPUS
                if (Build.VERSION.SDK_INT >= 29) {
                    r.setOutputFormat(MediaRecorder.OutputFormat.OGG);
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS);
                } else {
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                }
                // Opus: أحادي، 24 كيلوهرتز = صوت HD أعرض من مكالمة VoLTE، و20 كيلوبت = أصغر حجم بدون ما يبان فرق
                r.setAudioSamplingRate(q == Store.Q_MAX ? 48000 : (q == Store.Q_NORMAL ? 16000 : Store.OPUS_RATE));
                r.setAudioEncodingBitRate(q == Store.Q_NORMAL ? 14000 : (q == Store.Q_HIGH ? Store.OPUS_BITRATE : 32000));
                // صدى 8: نسجلوا وقت المكالمة بجودة أعلى، وبعد ما تسكّر ينضغط بـ8 كيلوبت (الضغط من مصدر نظيف يعطي وضوح أحسن)
                if (store.sada8() && q != Store.Q_MAX) { r.setAudioSamplingRate(24000); r.setAudioEncodingBitRate(32000); }
                break;
        }
    }

    /** يبدأ المكالمة بالمصدر الحالي؛ يرجّع true إن بدأ أي مصدر. */
    public synchronized boolean start() {
        if (active) return true;
        attempts = 0;
        callStartAt = System.currentTimeMillis();
        boolean micPerm = androidx.core.content.ContextCompat.checkSelfPermission(ctx,
                android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        Diag.log(ctx, "بدء", "مصدر=" + (forceMic ? "MIC(سبيكر)" : "عادي")
                + " صيغة=" + store.format() + " INCALL=" + store.samsungIncallMode()
                + " سبيكر=" + store.speakerForLine() + " إذن_مايك=" + micPerm);
        enableCallRecordingMode();
        // يبدأ فوراً (0.91): الوارد من لحظة الرد، والصادر من لحظة الطلب ويتقص الرنين في الآخر (CallWatch)
        boolean line = "خط".equals(pendingSource);
        int startIdx = line ? 0 : (forceMic ? store.micSourceIndex() : store.sourceIndex());
        if (line) Diag.log(ctx, "خط", "طريقة كيوب: مصدر التعرف على الصوت، الموصّل=" + (CallConnectorService.isEnabled(ctx) ? "مفعّل" : "غير مفعّل"));
        boolean ok = openSource(startIdx, !line);
        if (ok) { active = true; startSampler(); }
        else { disableCallRecordingMode(); Diag.log(ctx, "فشل", "لم يبدأ أي مصدر صوت"); }
        return ok;
    }

    private AudioManager am;
    private int savedMode = AudioManager.MODE_NORMAL;
    private boolean modeChanged;
    private int savedVoiceVol = -1;
    private boolean volChanged;
    private boolean speakerChanged;

    /** يفعّل التقاط صوت المكالمة — كل الاحتمالات معًا (أوامر HAL سامسونج + وضع الاتصال + سبيكر + رفع كل الأصوات). */
    @SuppressWarnings("deprecation")
    private void enableCallRecordingMode() {
        try { am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE); } catch (Exception e) { am = null; }
        if (am == null) return;
        boolean line = "خط".equals(pendingSource);

        // 1) أوامر عتاد الصوت على سامسونج — كل الصيغ المعروفة لفتح تسجيل المكالمة
        if (store.samsungIncallMode()) {
            trySetParam("INCALL_RECORDING_MODE=ON");
            trySetParam("VOICE_RECORDING_MODE=ON");
            trySetParam("incall_music=on");
            trySetParam("g_call_state=1");
            trySetParam("CSVTCall=true");
            trySetParam("state_call=1");
            trySetParam("incall_recording=on");
        }
        // 2) رفع كل مستويات الصوت ذات الصلة للأقصى
        maxVol(AudioManager.STREAM_VOICE_CALL);
        maxVol(AudioManager.STREAM_MUSIC);

        // 3) وضع الاتصال: اختياري فقط (البحث ينصح بإطفائه لوضع الميكروفون على سامسونج الحديثة)
        if (store.forceCommMode()) {
            try { savedMode = am.getMode(); am.setMode(AudioManager.MODE_IN_COMMUNICATION); modeChanged = true; } catch (Exception ignore) {}
        }
        // 4) السبيكر لمكالمات الخط (الطريقة الموثوقة للطرف الثاني بلا صلاحيات)
        if (false && line && store.speakerForLine()) {
            setSpeaker(true);
            speakerChanged = true;
        }
    }

    /** يجرّب كل مصدر عبر AudioRecord لحظيًا ويعيد فهرس الأعلى صوتًا (أو المفضّل إن تساوت). */
    private int probeBestSource(int prefIdx) {
        int bestIdx = prefIdx, bestPeak = -1;
        for (int i = 0; i < Store.SOURCES.length; i++) {
            int src = Store.SOURCES[i];
            int peak = probeSource(src);
            Diag.log(ctx, "فحص", "المصدر " + src + " أعلى=" + peak);
            if (peak > bestPeak) { bestPeak = peak; bestIdx = i; }
        }
        Diag.log(ctx, "فحص", "اخترت المصدر " + Store.SOURCES[bestIdx] + " (أعلى=" + bestPeak + ")");
        return bestIdx;
    }

    /** يفتح AudioRecord على مصدر ~500مل ويعيد أعلى سعة (أو -1 عند الفشل). */
    private int probeSource(int source) {
        android.media.AudioRecord ar = null;
        try {
            int sr = 16000, ch = android.media.AudioFormat.CHANNEL_IN_MONO, enc = android.media.AudioFormat.ENCODING_PCM_16BIT;
            int min = android.media.AudioRecord.getMinBufferSize(sr, ch, enc);
            if (min <= 0) min = sr;
            ar = new android.media.AudioRecord(source, sr, ch, enc, min * 2);
            if (ar.getState() != android.media.AudioRecord.STATE_INITIALIZED) return -1;
            ar.startRecording();
            byte[] buf = new byte[min];
            int peak = 0; long end = System.currentTimeMillis() + 500;
            while (System.currentTimeMillis() < end) {
                int n = ar.read(buf, 0, buf.length);
                for (int j = 0; j + 1 < n; j += 2) {
                    int s = (short) ((buf[j] & 0xff) | (buf[j + 1] << 8));
                    if (s < 0) s = -s; if (s > peak) peak = s;
                }
            }
            return peak;
        } catch (Throwable t) { return -1; }
        finally { try { if (ar != null) { ar.stop(); ar.release(); } } catch (Throwable ignore) {} }
    }

    private void maxVol(int stream) {
        try {
            if (savedVoiceVol < 0 && stream == AudioManager.STREAM_VOICE_CALL) savedVoiceVol = am.getStreamVolume(stream);
            am.setStreamVolume(stream, am.getStreamMaxVolume(stream), 0);
            volChanged = true;
        } catch (Exception ignore) {}
    }

    /** تفعيل/إيقاف السبيكر بالطريقة الحديثة الموثوقة (setCommunicationDevice على API 31+). */
    @SuppressWarnings("deprecation")
    private void setSpeaker(boolean on) {
        if (am == null) return;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                if (on) {
                    for (android.media.AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                        if (d.getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                            am.setCommunicationDevice(d);
                            return;
                        }
                    }
                } else {
                    am.clearCommunicationDevice();
                    return;
                }
            } catch (Throwable ignore) {}
        }
        try { am.setSpeakerphoneOn(on); } catch (Exception ignore) {}
    }

    @SuppressWarnings("deprecation")
    private void disableCallRecordingMode() {
        if (am == null) return;
        if (store.samsungIncallMode()) {
            trySetParam("INCALL_RECORDING_MODE=OFF");
            trySetParam("VOICE_RECORDING_MODE=OFF");
        }
        if (volChanged && savedVoiceVol >= 0) {
            try { am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, savedVoiceVol, 0); } catch (Exception ignore) {}
            volChanged = false;
        }
        if (modeChanged) {
            try { am.setMode(savedMode); } catch (Exception ignore) {}
            modeChanged = false;
        }
        if (speakerChanged) {
            setSpeaker(false);
            speakerChanged = false;
        }
    }

    private void trySetParam(String p) {
        try { am.setParameters(p); } catch (Exception ignore) {}
    }

    /** يفتح MediaRecorder على مصدر معيّن (يجرّب ما يليه إن فشل الفتح نفسه). */
    private boolean openSource(int wantIdx, boolean persist) {
        long nowMs = System.currentTimeMillis();
        String stamp = DateFormat.format("yyyyMMdd_HHmmss", nowMs) + String.format(java.util.Locale.US, "_%03d", nowMs % 1000);
        out = new File(store.recDir(), "rec_" + stamp + "." + ext());
        for (int off = 0; off < Store.SOURCES.length; off++) {
            int idx = (wantIdx + off) % Store.SOURCES.length;
            try {
                MediaRecorder r = newRecorder();
                configure(r, Store.SOURCES[idx]);
                r.setOutputFile(out.getAbsolutePath());
                r.prepare();
                r.start();
                mr = r;
                startAt = System.currentTimeMillis();
                peakAmp = 0;
                if (persist) store.setSourceIndex(idx);
                Diag.log(ctx, "تشغيل", "نجح على المصدر " + Store.SOURCES[idx]);
                return true;
            } catch (Exception e) {
                Diag.log(ctx, "مصدر", "فشل المصدر " + Store.SOURCES[idx] + ": " + e.getMessage());
            }
        }
        return false;
    }

    /** يراقب أعلى مستوى صوت أثناء المكالمة لتمييز التسجيل الصامت (دون تبديل المصدر أثناء المكالمة). */
    private void startSampler() {
        sampling = true;
        sampler = new Thread(() -> {
            try { if (mr != null) mr.getMaxAmplitude(); } catch (Exception ignore) {}
            long t0 = System.currentTimeMillis(); boolean asked = false;
            while (sampling) {
                if (!asked && System.currentTimeMillis() - t0 > 1500) { asked = true; logSilenced(); }
                try {
                    Thread.sleep(300);
                    synchronized (Recorder.this) {
                        if (!sampling || mr == null) continue;
                        int a = mr.getMaxAmplitude();
                        if (a > peakAmp) peakAmp = a;
                    }
                } catch (Exception ignore) {}
            }
        });
        sampler.start();
    }

    /** يسأل النظام نفسه: هل كتم تسجيلنا؟ (isClientSilenced) */
    private void logSilenced() {
        try {
            if (Build.VERSION.SDK_INT < 29) return;
            AudioManager a = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            StringBuilder sb = new StringBuilder();
            for (android.media.AudioRecordingConfiguration c : a.getActiveRecordingConfigurations()) {
                sb.append(" مصدر=").append(c.getClientAudioSource()).append(" مكتوم=").append(c.isClientSilenced());
            }
            Diag.log(ctx, "النظام", sb.length() == 0 ? "لا يوجد تسجيل نشط" : sb.toString().trim());
        } catch (Throwable t) { Diag.log(ctx, "النظام", "تعذّر السؤال: " + t); }
    }

    private void stopSampler() {
        sampling = false;
        if (sampler != null) {
            try { sampler.join(700); } catch (InterruptedException ignore) {}
            sampler = null;
        }
    }

    @SuppressWarnings("deprecation")
    private MediaRecorder newRecorder() {
        if (Build.VERSION.SDK_INT >= 31) return new MediaRecorder(ctx);
        return new MediaRecorder();
    }

    public Rec stop() {
        if (!active) return null;
        active = false;
        stopSampler(); // يوقف خيط الفحص دون الإمساك بالقفل لتفادي التعارض
        synchronized (this) {
            return finishLocked();
        }
    }

    private Rec finishLocked() {
        int peak = peakAmp;
        long dur = System.currentTimeMillis() - startAt;
        try { if (mr != null) mr.stop(); } catch (Exception ignore) {}
        try { if (mr != null) mr.release(); } catch (Exception ignore) {}
        mr = null;
        disableCallRecordingMode();
        // صفحات Ogg كبيرة بدل صفحة لكل 20 مل: نفس الصوت وأصغر بحوالي 80 ك.ب في الدقيقة
        if (out != null && out.getName().endsWith(".ogg")) OggPack.repack(out);

        long sz = (out != null && out.exists()) ? out.length() : 0;
        Diag.log(ctx, "انتهى", "أعلى_صوت=" + peak + " (الحد " + SILENCE_THRESHOLD + ")"
                + " المدة=" + dur + "مل الحجم=" + sz + " بايت"
                + (peak < SILENCE_THRESHOLD ? " → صامت (المايك مكتوم أثناء المكالمة)" : " → فيه صوت"));

        if (out == null || !out.exists() || out.length() < 256 || dur < 1000) {
            if (out != null) out.delete();
            return null;
        }

        boolean silent = peak < SILENCE_THRESHOLD;
        store.setSourceVerified(!silent);

        Rec r = new Rec();
        r.file = out.getAbsolutePath();
        r.name = pendingName != null ? pendingName : (pendingNumber != null ? pendingNumber : "مكالمة");
        r.number = pendingNumber;
        r.source = pendingSource != null ? pendingSource : "خط";
        r.line = pendingLine;
        r.incoming = pendingIncoming;
        r.time = callStartAt;
        r.durationMs = System.currentTimeMillis() - callStartAt;
        r.sizeBytes = out.length();
        r.silent = silent;
        store.add(r);
        Diag.log(ctx, "حفظ", "انحفظ في المكتبة: " + out.getName() + " " + r.sizeBytes + " بايت");
        return r;
    }

    /** وقت بداية الكتابة الفعلية في الملف. */
    public long startedAt() { return startAt; }

    public long elapsed() { return active ? System.currentTimeMillis() - callStartAt : 0; }
}
