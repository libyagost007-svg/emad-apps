package ly.emad.sada;

import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Locale;

/** محرّر قص احترافي: موجة صوتية + مقبضا تحديد + تشغيل أثناء التحرير + حفظ/حذف/مشاركة. */
public class TrimActivity extends AppCompatActivity {

    private Store store;
    private Rec rec;
    private File src;
    private int durMs;
    private MediaPlayer mp;
    private boolean playing;
    private WaveformView wave;
    private TextView sel;
    private Button play;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_trim);

        String path = getIntent().getStringExtra("file");
        for (Rec r : store.merged()) if (r.file != null && r.file.equals(path)) { rec = r; break; }
        if (rec == null || rec.file == null || rec.file.startsWith("content://")
                || !rec.file.toLowerCase(Locale.ROOT).endsWith(".wav")) {
            Toast.makeText(this, "القص متاح لتسجيلات صدى (WAV) فقط", Toast.LENGTH_LONG).show();
            finish(); return;
        }
        src = new File(rec.file);

        wave = findViewById(R.id.wave);
        sel = findViewById(R.id.sel);
        play = findViewById(R.id.play);

        setupPlayer();
        wave.setOnSelChange((s, e) -> updateSel());
        wave.setOnSeek(f -> { if (mp != null) mp.seekTo((int) (f * durMs)); wave.setPlay(f); });
        play.setOnClickListener(v -> toggle());
        findViewById(R.id.keep).setOnClickListener(v -> doEdit(true));
        findViewById(R.id.cut).setOnClickListener(v -> doEdit(false));
        findViewById(R.id.shareClip).setOnClickListener(v -> shareSelection());

        loadWaveform();
        updateSel();
    }

    private void setupPlayer() {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(src.getAbsolutePath());
            mp.prepare();
            durMs = mp.getDuration();
            mp.setOnCompletionListener(m -> { playing = false; play.setText("▶ تشغيل"); h.removeCallbacks(tick); });
        } catch (Exception e) { durMs = 0; }
    }

    private void toggle() {
        if (mp == null) return;
        if (playing) { mp.pause(); playing = false; play.setText("▶ تشغيل"); h.removeCallbacks(tick); }
        else {
            // ابدأ من بداية التحديد إن كان المؤشّر قبلها
            int selStart = (int) (wave.startFrac() * durMs);
            if (mp.getCurrentPosition() < selStart || mp.getCurrentPosition() >= (int)(wave.endFrac()*durMs)) mp.seekTo(selStart);
            mp.start(); playing = true; play.setText("⏸ إيقاف"); h.post(tick);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (mp != null && durMs > 0) wave.setPlay((float) mp.getCurrentPosition() / durMs);
            if (playing) h.postDelayed(this, 60);
        }
    };

    private void updateSel() {
        int s = (int) (wave.startFrac() * durMs);
        int e = (int) (wave.endFrac() * durMs);
        sel.setText("المحدّد:  " + MainActivity.fmtDur(s) + "  ←  " + MainActivity.fmtDur(e)
                + "   (" + MainActivity.fmtDur(e - s) + ")");
    }

    /** يقرأ عيّنات WAV ويحسب قمم لكل حزمة لرسم الموجة. */
    private void loadWaveform() {
        new Thread(() -> {
            float[] peaks = computePeaks(src, 600);
            runOnUiThread(() -> wave.setSamples(peaks));
        }).start();
    }

    private float[] computePeaks(File f, int buckets) {
        try (InputStream in = new FileInputStream(f)) {
            long dataLen = f.length() - 44;
            if (dataLen <= 0) return new float[0];
            in.skip(44);
            long samples = dataLen / 2;
            long perBucket = Math.max(1, samples / buckets);
            float[] out = new float[buckets];
            byte[] buf = new byte[1 << 16];
            int bi = 0, cnt = 0, peak = 0, rd; int leftover = 0; int lowByte = 0; boolean haveLow = false;
            long processed = 0;
            while ((rd = in.read(buf)) > 0 && bi < buckets) {
                for (int i = 0; i < rd; i++) {
                    if (!haveLow) { lowByte = buf[i] & 0xff; haveLow = true; }
                    else {
                        int s = (short) (lowByte | (buf[i] << 8));
                        int a = Math.abs(s);
                        if (a > peak) peak = a;
                        haveLow = false;
                        cnt++;
                        if (cnt >= perBucket) {
                            out[bi++] = peak / 32768f;
                            peak = 0; cnt = 0;
                            if (bi >= buckets) break;
                        }
                    }
                }
            }
            // تطبيع لإبراز التفاصيل
            float max = 0.0001f;
            for (float v : out) if (v > max) max = v;
            for (int i = 0; i < out.length; i++) out[i] = Math.min(1f, out[i] / max);
            return out;
        } catch (Throwable t) { return new float[0]; }
    }

    private void doEdit(boolean keep) {
        int startMs = (int) (wave.startFrac() * durMs);
        int endMs = (int) (wave.endFrac() * durMs);
        if (endMs - startMs < 200) { Toast.makeText(this, "حدّد مقطعًا أطول", Toast.LENGTH_SHORT).show(); return; }
        File out = new File(store.recDir(), "rec_edit_" + System.currentTimeMillis() + ".wav");
        boolean ok = keep ? WavEdit.keep(src, out, startMs, endMs) : WavEdit.cut(src, out, startMs, endMs);
        if (!ok || out.length() <= 44) { Toast.makeText(this, "تعذّر القص", Toast.LENGTH_SHORT).show(); return; }
        Rec r = new Rec();
        r.file = out.getAbsolutePath();
        r.name = (rec.name != null ? rec.name : "تسجيل") + (keep ? " (مقطع)" : " (مقصوص)");
        r.number = rec.number; r.source = rec.source; r.line = rec.line; r.incoming = rec.incoming;
        r.time = System.currentTimeMillis();
        r.sizeBytes = out.length();
        r.durationMs = (out.length() - 44) / (44100 * 2 / 1000);
        store.add(r);
        Toast.makeText(this, "✓ حُفظ في المكتبة", Toast.LENGTH_SHORT).show();
        shareFile(out);
    }

    private void shareSelection() {
        int startMs = (int) (wave.startFrac() * durMs);
        int endMs = (int) (wave.endFrac() * durMs);
        if (endMs - startMs < 200) { Toast.makeText(this, "حدّد مقطعًا أطول", Toast.LENGTH_SHORT).show(); return; }
        File out = new File(getCacheDir(), "clip_" + System.currentTimeMillis() + ".wav");
        if (WavEdit.keep(src, out, startMs, endMs) && out.length() > 44) shareFile(out);
        else Toast.makeText(this, "تعذّر إنشاء المقطع", Toast.LENGTH_SHORT).show();
    }

    private void shareFile(File f) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            Intent it = new Intent(Intent.ACTION_SEND);
            it.setType("audio/*");
            it.putExtra(Intent.EXTRA_STREAM, uri);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "مشاركة المقطع"));
        } catch (Exception ignore) {}
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(tick);
        try { if (mp != null) mp.release(); } catch (Throwable ignore) {}
    }
}
