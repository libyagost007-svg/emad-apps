package ly.emad.sada;

import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * الدمج الأساسي: داخل نفس التسجيل — تحدد أجزاء ما تبيهاش، تنحذف، والباقي يتوصّل ويتحفظ كملف جديد في «المعدلة».
 * دمج أكثر من تسجيل (MergeActivity) يقعد خيار ثاني.
 */
public class CutActivity extends AppCompatActivity {

    private Store store;
    private Rec rec;
    private WaveformView wave;
    private AudioEdit.Pcm pcm;
    private long durMs, startMs, endMs;
    private final List<long[]> cuts = new ArrayList<>();
    private MediaPlayer mp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private int playing; // 0 لا، 1 المحدد، 2 النتيجة

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_cut);
        rec = store.find(getIntent().getStringExtra("file"));
        if (rec == null) { finish(); return; }

        wave = findViewById(R.id.wave);
        ((TextView) findViewById(R.id.who)).setText((TextUtils.isEmpty(rec.name) ? "مكالمة" : rec.name)
                + " · " + MainActivity.fmtDur(rec.durationMs));
        findViewById(R.id.close).setOnClickListener(v -> finish());
        TrimActivity.holdRepeat(findViewById(R.id.sMinus), () -> nudge(true, -100));
        TrimActivity.holdRepeat(findViewById(R.id.sPlus), () -> nudge(true, 100));
        TrimActivity.holdRepeat(findViewById(R.id.eMinus), () -> nudge(false, -100));
        TrimActivity.holdRepeat(findViewById(R.id.ePlus), () -> nudge(false, 100));
        findViewById(R.id.addCut).setOnClickListener(v -> addCut());
        findViewById(R.id.playSel).setOnClickListener(v -> toggle(1));
        findViewById(R.id.preview).setOnClickListener(v -> toggle(2));
        findViewById(R.id.save).setOnClickListener(v -> save());
        findViewById(R.id.toMerge).setOnClickListener(v -> {
            Intent it = new Intent(this, MergeActivity.class);
            it.putExtra("file", rec.file);
            startActivity(it);
            finish();
        });
        wave.setOnSelChange((s, e) -> { startMs = (long) (s * durMs); endMs = (long) (e * durMs); paint(); });
        wave.setOnSeek(f -> { if (mp != null && durMs > 0) mp.seekTo((int) (f * durMs)); wave.setPlay(f); });

        durMs = rec.durationMs;
        if (durMs > 0) initSel();
        float[] cached = AudioEdit.cachedPeaks(this, rec.file);
        if (cached != null) { wave.setSamples(cached); findViewById(R.id.waveLoading).setVisibility(View.GONE); }
        wave.post(this::setupPlayer);
        findViewById(R.id.save).setAlpha(0.5f);
        new Thread(() -> {
            try {
                AudioEdit.Pcm p = AudioEdit.decode(this, rec.file);
                float[] pk = cached != null ? null : AudioEdit.peaks(p, 200);
                if (pk != null) AudioEdit.savePeaks(this, rec.file, pk);
                runOnUiThread(() -> {
                    pcm = p;
                    long real = p.durationMs();
                    if (durMs <= 0 || Math.abs(real - durMs) > 300) { durMs = real; initSel(); }
                    if (pk != null) wave.setSamples(pk);
                    findViewById(R.id.waveLoading).setVisibility(View.GONE);
                    findViewById(R.id.save).setAlpha(1f);
                    renderCuts();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> { Toast.makeText(this, "تعذّر فتح الملف: " + t.getMessage(), Toast.LENGTH_LONG).show(); finish(); });
            }
        }).start();
        renderCuts();
    }

    private void initSel() {
        startMs = Math.round(durMs * 0.30);
        endMs = Math.round(durMs * 0.45);
        wave.setSel(startMs / (float) durMs, endMs / (float) durMs);
        ((TextView) findViewById(R.id.total)).setText(MainActivity.fmtDur(durMs));
        paint();
    }

    private void setupPlayer() {
        try {
            mp = new MediaPlayer();
            if (rec.file.startsWith("content://")) mp.setDataSource(this, Uri.parse(rec.file));
            else mp.setDataSource(rec.file);
            mp.prepare();
            if (durMs <= 0) { durMs = mp.getDuration(); initSel(); }
        } catch (Exception e) { mp = null; }
    }

    private void nudge(boolean start, long delta) {
        if (durMs <= 0) return;
        if (start) startMs = Math.max(0, Math.min(endMs - 100, startMs + delta));
        else endMs = Math.min(durMs, Math.max(startMs + 100, endMs + delta));
        wave.setSel(startMs / (float) durMs, endMs / (float) durMs);
        paint();
    }

    private void paint() {
        ((TextView) findViewById(R.id.sTime)).setText(TrimActivity.fmtTenth(startMs));
        ((TextView) findViewById(R.id.eTime)).setText(TrimActivity.fmtTenth(endMs));
    }

    private long removedMs() {
        long n = 0;
        for (long[] r : AudioEdit.mergeRanges(cuts, durMs)) n += r[1] - r[0];
        return n;
    }

    private void addCut() {
        if (durMs <= 0 || endMs - startMs < 100) return;
        stop();
        cuts.add(new long[]{startMs, endMs});
        List<long[]> m = AudioEdit.mergeRanges(cuts, durMs);
        cuts.clear();
        cuts.addAll(m);
        // التحديد ينتقل لبعد الجزء المحذوف بنفس الطول، جاهز للجزء اللي بعده
        long len = endMs - startMs;
        long ns = Math.min(durMs - 100, endMs + 1000);
        startMs = Math.max(0, ns);
        endMs = Math.min(durMs, startMs + len);
        if (endMs - startMs < 100) startMs = Math.max(0, endMs - 100);
        wave.setSel(startMs / (float) durMs, endMs / (float) durMs);
        paint();
        renderCuts();
    }

    private void renderCuts() {
        LinearLayout box = findViewById(R.id.cuts);
        box.removeAllViews();
        findViewById(R.id.cutsEmpty).setVisibility(cuts.isEmpty() ? View.VISIBLE : View.GONE);
        float d = getResources().getDisplayMetrics().density;
        float[][] fr = new float[cuts.size()][];
        for (int i = 0; i < cuts.size(); i++) {
            final long[] c = cuts.get(i);
            if (durMs > 0) fr[i] = new float[]{c[0] / (float) durMs, c[1] / (float) durMs};
            LinearLayout row = new LinearLayout(this);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, (int) (6 * d), 0, (int) (6 * d));
            TextView t = new TextView(this);
            t.setText("\u200E" + MainActivity.fmtDur(c[0]) + " ← " + MainActivity.fmtDur(c[1]) + "\u200F  (" + Math.max(1, (c[1] - c[0]) / 1000) + " ث)");
            t.setTextColor(ContextCompat.getColor(this, R.color.ink));
            t.setTextSize(15);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView x = new TextView(this);
            x.setText("استرجعه");
            x.setTextColor(ContextCompat.getColor(this, R.color.gold_soft));
            x.setTextSize(14);
            x.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));
            x.setOnClickListener(v -> { cuts.remove(c); renderCuts(); });
            row.addView(x);
            box.addView(row);
        }
        wave.setCuts(durMs > 0 ? fr : null);
        long res = Math.max(0, durMs - removedMs());
        ((TextView) findViewById(R.id.resultLen)).setText("المدة بعد الحذف " + MainActivity.fmtDur(res));
        findViewById(R.id.save).setEnabled(!cuts.isEmpty());
    }

    // ----- السماع -----
    private void toggle(int what) {
        if (mp == null) return;
        if (playing != 0) { boolean same = playing == what; stop(); if (same) return; }
        playing = what;
        paintPreview();
        mp.seekTo((int) (what == 1 ? startMs : 0));
        mp.start();
        h.post(tick);
    }

    private final Runnable tick = new Runnable() { @Override public void run() {
        if (playing == 0 || mp == null) return;
        int p = mp.getCurrentPosition();
        wave.setPlay(p / (float) Math.max(1, durMs));
        if (playing == 1 && p >= endMs) { stop(); return; }
        if (playing == 2) {
            for (long[] c : cuts) if (p >= c[0] && p < c[1] - 50) { mp.seekTo((int) c[1]); break; }
            if (!mp.isPlaying()) { stop(); return; }
        }
        h.postDelayed(this, 40);
    }};

    private void stop() {
        playing = 0;
        h.removeCallbacks(tick);
        try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Exception ignore) {}
        paintPreview();
    }

    private void paintPreview() {
        ((ImageView) findViewById(R.id.previewIcon)).setImageResource(playing == 2 ? R.drawable.ic_pause : R.drawable.ic_play);
        ((TextView) findViewById(R.id.previewText)).setText(playing == 2 ? "إيقاف" : "اسمع النتيجة");
        ((TextView) findViewById(R.id.playSel)).setText(playing == 1 ? "■ إيقاف" : "▶ اسمع المحدد");
    }

    // ----- الحفظ -----
    private void save() {
        if (cuts.isEmpty()) { Toast.makeText(this, "حدّد جزءاً واضغط «احذف هذا الجزء» أولاً", Toast.LENGTH_SHORT).show(); return; }
        if (pcm == null) { Toast.makeText(this, "لحظة، جارٍ تجهيز الصوت…", Toast.LENGTH_SHORT).show(); return; }
        stop();
        findViewById(R.id.busy).setVisibility(View.VISIBLE);
        findViewById(R.id.save).setEnabled(false);
        final List<long[]> cs = new ArrayList<>(cuts);
        new Thread(() -> {
            try {
                Rec r = saveCut(this, store, rec, pcm, cs);
                runOnUiThread(() -> {
                    Toast.makeText(this, "حُفظ في «المعدّلة»", Toast.LENGTH_LONG).show();
                    Intent it = new Intent(this, PlayerActivity.class);
                    it.putExtra("file", r.file);
                    startActivity(it);
                    finish();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    findViewById(R.id.busy).setVisibility(View.GONE);
                    findViewById(R.id.save).setEnabled(true);
                    Toast.makeText(this, "تعذّر الحفظ: " + t.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    /** يحذف الأجزاء ويحفظ الباقي ملف جديد معلّم «معدّل». */
    static Rec saveCut(android.content.Context c, Store st, Rec src, AudioEdit.Pcm pcm, List<long[]> cuts) throws Exception {
        AudioEdit.Pcm out = AudioEdit.removeRanges(pcm, cuts);
        Rec r = TrimActivity.saveEdited(c, st, src, out, " (معدّل)", false);
        r.edited = true;
        st.update(r);
        // النص المفرّغ ينتقل للنسخة الجديدة بتوقيت مزحزح (بدون الأجزاء المحذوفة)
        List<Asr.Seg> segs = Transcripts.load(c, src.file);
        if (!segs.isEmpty()) {
            List<long[]> rs = AudioEdit.mergeRanges(cuts, pcm.durationMs());
            List<Asr.Seg> moved = new ArrayList<>();
            for (Asr.Seg s : segs) {
                boolean gone = false;
                long shift = 0;
                for (long[] x : rs) {
                    if (s.t0 >= x[0] && s.t1 <= x[1]) { gone = true; break; }
                    if (x[1] <= s.t0) shift += x[1] - x[0];
                }
                if (!gone) moved.add(new Asr.Seg(Math.max(0, s.t0 - shift), Math.max(0, s.t1 - shift), s.text));
            }
            Transcripts.save(c, r.file, moved);
        }
        return r;
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (mp != null) { mp.release(); mp = null; }
    }
}
