package ly.emad.sada;

import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.util.Locale;

/** محرّر القص لكل الصيغ: مقبضين على الموجة، ضبط دقيق ±0.1ث، احتفظ/احذف، سماع النتيجة، حفظ كنسخة أو استبدال. */
public class TrimActivity extends AppCompatActivity {

    private Store store;
    private Rec rec;
    private AudioEdit.Pcm pcm;
    private long durMs;
    private long startMs, endMs;
    private boolean keepMode = true;
    private WaveformView wave;
    private MediaPlayer mp;
    private boolean previewing;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_trim);
        String path = getIntent().getStringExtra("file");
        for (Rec r : store.merged()) if (r.file != null && r.file.equals(path)) { rec = r; break; }
        if (rec == null) { finish(); return; }

        wave = findViewById(R.id.wave);
        ((TextView) findViewById(R.id.who)).setText((TextUtils.isEmpty(rec.name) ? "مكالمة" : rec.name)
                + " · " + (rec.incoming ? "وارد" : "صادر") + " · " + PlayerActivity.fmtName(rec.file));
        findViewById(R.id.close).setOnClickListener(v -> finish());
        findViewById(R.id.sMinus).setOnClickListener(v -> nudge(true, -100));
        findViewById(R.id.sPlus).setOnClickListener(v -> nudge(true, 100));
        findViewById(R.id.eMinus).setOnClickListener(v -> nudge(false, -100));
        findViewById(R.id.ePlus).setOnClickListener(v -> nudge(false, 100));
        findViewById(R.id.modeKeep).setOnClickListener(v -> { keepMode = true; paint(); });
        findViewById(R.id.modeCut).setOnClickListener(v -> { keepMode = false; paint(); });
        findViewById(R.id.preview).setOnClickListener(v -> togglePreview());
        findViewById(R.id.saveNew).setOnClickListener(v -> save(false));
        View rep = findViewById(R.id.saveReplace);
        rep.setOnClickListener(v -> confirmReplace());
        if (rec.external) rep.setVisibility(View.GONE); // تسجيلات كيوب/سامسونج ما نلمسوهاش
        wave.setOnSelChange((s, e) -> { startMs = (long) (s * durMs); endMs = (long) (e * durMs); paint(); });
        wave.setOnSeek(f -> { if (mp != null) mp.seekTo((int) (f * durMs)); wave.setPlay(f); });

        setBusy(true);
        new Thread(() -> {
            try {
                AudioEdit.Pcm p = AudioEdit.decode(this, rec.file);
                float[] pk = AudioEdit.peaks(p, 200);
                runOnUiThread(() -> {
                    pcm = p;
                    durMs = p.durationMs();
                    startMs = Math.round(durMs * 0.15);
                    endMs = Math.round(durMs * 0.85);
                    wave.setSamples(pk);
                    wave.setSel(startMs / (float) durMs, endMs / (float) durMs);
                    ((TextView) findViewById(R.id.total)).setText(MainActivity.fmtDur(durMs));
                    setupPlayer();
                    findViewById(R.id.waveLoading).setVisibility(View.GONE);
                    setBusy(false);
                    paint();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    Toast.makeText(this, "تعذّر فتح الملف للقص: " + t.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }).start();
    }

    private void setupPlayer() {
        try {
            mp = new MediaPlayer();
            if (rec.file.startsWith("content://")) mp.setDataSource(this, Uri.parse(rec.file));
            else mp.setDataSource(rec.file);
            mp.prepare();
        } catch (Exception e) { mp = null; }
    }

    private void nudge(boolean start, long delta) {
        if (durMs <= 0) return;
        if (start) startMs = Math.max(0, Math.min(endMs - 100, startMs + delta));
        else endMs = Math.min(durMs, Math.max(startMs + 100, endMs + delta));
        wave.setSel(startMs / (float) durMs, endMs / (float) durMs);
        paint();
    }

    static String fmtTenth(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d.%d", s / 60, s % 60, (ms % 1000) / 100);
    }

    private void paint() {
        ((TextView) findViewById(R.id.sTime)).setText(fmtTenth(startMs));
        ((TextView) findViewById(R.id.eTime)).setText(fmtTenth(endMs));
        TextView k = findViewById(R.id.modeKeep), c = findViewById(R.id.modeCut);
        styleSeg(k, keepMode);
        styleSeg(c, !keepMode);
        long len = keepMode ? endMs - startMs : durMs - (endMs - startMs);
        ((TextView) findViewById(R.id.resultLen)).setText("مدة النتيجة " + MainActivity.fmtDur(len));
    }

    private void styleSeg(TextView t, boolean on) {
        t.setBackgroundResource(on ? R.drawable.bg_btn_gold : 0);
        t.setTextColor(ContextCompat.getColor(this, on ? R.color.bg : R.color.sub));
        t.setSelected(on);
    }

    // ----- سماع النتيجة -----
    private void togglePreview() {
        if (mp == null) return;
        if (previewing) { stopPreview(); return; }
        previewing = true;
        paintPreview();
        if (keepMode) {
            mp.seekTo((int) startMs);
            mp.start();
            h.post(new Runnable() { @Override public void run() {
                if (!previewing || mp == null) return;
                wave.setPlay(mp.getCurrentPosition() / (float) durMs);
                if (mp.getCurrentPosition() >= endMs) { stopPreview(); return; }
                h.postDelayed(this, 60);
            }});
        } else {
            mp.seekTo((int) Math.max(0, startMs - 2500));
            mp.start();
            final boolean[] jumped = {false};
            h.post(new Runnable() { @Override public void run() {
                if (!previewing || mp == null) return;
                int p = mp.getCurrentPosition();
                wave.setPlay(p / (float) durMs);
                if (!jumped[0] && p >= startMs) { jumped[0] = true; mp.seekTo((int) endMs); }
                else if (jumped[0] && p >= endMs + 2500) { stopPreview(); return; }
                h.postDelayed(this, 60);
            }});
        }
    }

    private void stopPreview() {
        previewing = false;
        try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Exception ignore) {}
        paintPreview();
    }

    private void paintPreview() {
        ((ImageView) findViewById(R.id.previewIcon)).setImageResource(previewing ? R.drawable.ic_pause : R.drawable.ic_play);
        ((TextView) findViewById(R.id.previewText)).setText(previewing ? "إيقاف" : "اسمع النتيجة");
    }

    // ----- الحفظ -----
    private void confirmReplace() {
        new AlertDialog.Builder(this)
                .setTitle("استبدال الأصلي")
                .setMessage("التسجيل الأصلي يتبدّل بالنتيجة، وما يرجعش.")
                .setPositiveButton("استبدال", (d, w) -> save(true))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void save(boolean replace) {
        if (pcm == null) return;
        stopPreview();
        setBusy(true);
        final boolean fade = ((SwitchCompat) findViewById(R.id.fade)).isChecked();
        new Thread(() -> {
            try {
                AudioEdit.Pcm out = AudioEdit.cut(pcm, startMs, endMs, keepMode, fade);
                Rec r = saveEdited(this, store, rec, out, keepMode ? " (مقطع)" : " (مقصوص)", replace);
                runOnUiThread(() -> {
                    setBusy(false);
                    Toast.makeText(this, replace ? "تم استبدال التسجيل" : "انحفظت النسخة الجديدة في المكتبة", Toast.LENGTH_LONG).show();
                    android.content.Intent it = new android.content.Intent(this, PlayerActivity.class);
                    it.putExtra("file", r.file);
                    startActivity(it);
                    finish();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> { setBusy(false); Toast.makeText(this, "تعذّر الحفظ: " + t.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    /** يحفظ صوت معدّل كتسجيل في المكتبة (بصيغة الإعدادات: Opus افتراضيًا). */
    static Rec saveEdited(android.content.Context c, Store store, Rec src, AudioEdit.Pcm out, String suffix, boolean replace) throws Exception {
        int fmt = store.format();
        String stamp = String.valueOf(System.currentTimeMillis());
        File f = new File(store.recDir(), "rec_edit_" + stamp + "." + AudioEdit.ext(fmt));
        AudioEdit.encode(out, f, fmt, store.quality() == Store.Q_NORMAL ? 16000 : (store.quality() == Store.Q_HIGH ? 24000 : 32000));
        Rec r = new Rec();
        r.file = f.getAbsolutePath();
        r.number = src.number;
        r.source = src.source;
        r.line = src.line;
        r.incoming = src.incoming;
        r.durationMs = out.durationMs();
        r.sizeBytes = f.length();
        r.category = src.category;
        r.note = src.note;
        r.favorite = src.favorite;
        if (replace && !src.external) {
            r.name = src.name;
            r.time = src.time;
            store.delete(src);
        } else {
            r.name = (TextUtils.isEmpty(src.name) ? "تسجيل" : src.name) + suffix;
            r.time = System.currentTimeMillis();
        }
        store.add(r);
        Diag.log(c, "تحرير", "انحفظ " + f.getName() + " " + r.sizeBytes + " بايت، " + r.durationMs + "مل");
        return r;
    }

    private void setBusy(boolean b) {
        findViewById(R.id.busy).setVisibility(b ? View.VISIBLE : View.GONE);
        findViewById(R.id.saveNew).setEnabled(!b);
        findViewById(R.id.saveReplace).setEnabled(!b);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (mp != null) { mp.release(); mp = null; }
    }
}
