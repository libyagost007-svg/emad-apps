package ly.emad.sada;

import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/** المشغّل: موجة الصوت، تشغيل واضح، ±10 ثواني، السرعات، أدوات (قص، دمج، مشاركة، تصنيف)، نص المكالمة والملاحظة. */
public class PlayerActivity extends AppCompatActivity {

    private Store store;
    private Rec rec;
    private MediaPlayer mp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private WaveformView wave;
    private TextView pos, total;
    private ImageView play;
    private boolean playing;
    private int durMs;
    private float speed = 1f;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_player);

        String path = getIntent().getStringExtra("file");
        for (Rec r : store.merged()) if (r.file != null && r.file.equals(path)) { rec = r; break; }
        if (rec == null) { finish(); return; }
        if (!TextUtils.isEmpty(rec.number) && (TextUtils.isEmpty(rec.name) || rec.name.equals(rec.number))) {
            String nm = Contacts.nameFor(this, rec.number);
            if (!TextUtils.isEmpty(nm)) rec.name = nm;
        }

        wave = findViewById(R.id.wave);
        wave.setEditable(false);
        pos = findViewById(R.id.pos);
        total = findViewById(R.id.total);
        play = findViewById(R.id.play);

        TextView title = findViewById(R.id.title);
        TextView sub = findViewById(R.id.sub);
        String nm = TextUtils.isEmpty(rec.name) ? (TextUtils.isEmpty(rec.number) ? "مكالمة" : rec.number) : rec.name;
        title.setText(nm);
        SimpleDateFormat df = new SimpleDateFormat("EEEE d MMM · hh:mm a", new Locale("ar"));
        String num = !TextUtils.isEmpty(rec.number) && !nm.equals(rec.number) ? "\u200E" + rec.number + "\u200F · " : "";
        sub.setText(num + (rec.incoming ? "وارد" : "صادر") + " · " + df.format(rec.time));
        Kind.bind(this, findViewById(R.id.kind), rec);
        TextView chipKind = findViewById(R.id.chipKind);
        String kind = Kind.label(rec);
        chipKind.setText("خط".equals(kind) && !TextUtils.isEmpty(rec.line) ? rec.line : kind);
        chipKind.setTextColor(Kind.color(kind));
        ((TextView) findViewById(R.id.chipFmt)).setText(fmtName(rec.file) + " · " + MainActivity.fmtSize(rec.sizeBytes));
        total.setText(MainActivity.fmtDur(rec.durationMs));

        EditText note = findViewById(R.id.note);
        note.setText(rec.note);
        note.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) { rec.note = s.toString(); saveMeta(); }
        });

        findViewById(R.id.back).setOnClickListener(v -> finish());
        ImageView fav = findViewById(R.id.fav);
        paintFav(fav);
        fav.setOnClickListener(v -> { rec.favorite = !rec.favorite; saveMeta(); paintFav(fav); });

        play.setOnClickListener(v -> toggle());
        findViewById(R.id.back10).setOnClickListener(v -> jump(-10000));
        findViewById(R.id.fwd10).setOnClickListener(v -> jump(10000));
        setupSpeeds();

        findViewById(R.id.toolTrim).setOnClickListener(v -> {
            Intent it = new Intent(this, TrimActivity.class);
            it.putExtra("file", rec.file);
            startActivity(it);
        });
        findViewById(R.id.toolMerge).setOnClickListener(v -> {
            Intent it = new Intent(this, MergeActivity.class);
            it.putExtra("file", rec.file);
            startActivity(it);
        });
        findViewById(R.id.toolShare).setOnClickListener(v -> share());
        findViewById(R.id.toolTag).setOnClickListener(v -> pickCategory());
        if (!TextUtils.isEmpty(rec.category)) ((TextView) findViewById(R.id.tagText)).setText(rec.category);
        findViewById(R.id.del).setOnClickListener(v -> confirmDelete());

        wave.setOnSeek(f -> { if (mp != null && durMs > 0) { mp.seekTo((int) (f * durMs)); tickOnce(); } });
        buildPlayer(false, (int) getIntent().getLongExtra("seekMs", 0), false);
        setupProximity();
        loadWave();
        setupTranscript();
    }

    static String fmtName(String f) {
        String x = f == null ? "" : f.toLowerCase(Locale.ROOT);
        if (x.endsWith(".ogg")) return "Opus";
        if (x.endsWith(".awb")) return "AMR-WB";
        if (x.endsWith(".amr")) return "AMR";
        if (x.endsWith(".m4a") || x.endsWith(".aac") || x.endsWith(".mp4")) return "AAC";
        if (x.endsWith(".mp3")) return "MP3";
        if (x.endsWith(".wav")) return "WAV";
        return "صوت";
    }

    private void paintFav(ImageView fav) {
        fav.setImageResource(rec.favorite ? R.drawable.ic_star_on : R.drawable.ic_star);
        fav.setContentDescription(rec.favorite ? "إزالة من المفضلة" : "إضافة للمفضلة");
    }

    private void setupSpeeds() {
        LinearLayout row = findViewById(R.id.speeds);
        float[] sp = {1f, 1.5f, 2f};
        String[] lab = {"1×", "1.5×", "2×"};
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < sp.length; i++) {
            final float s = sp[i];
            TextView t = new TextView(this);
            t.setText(lab[i]);
            t.setTextSize(14);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding((int) (18 * d), 0, (int) (18 * d), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, (int) (44 * d));
            if (i > 0) lp.setMarginStart((int) (8 * d));
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> { speed = s; applySpeed(); paintSpeeds(); });
            row.addView(t);
        }
        paintSpeeds();
    }

    private void paintSpeeds() {
        LinearLayout row = findViewById(R.id.speeds);
        float[] sp = {1f, 1.5f, 2f};
        for (int i = 0; i < row.getChildCount(); i++) {
            TextView t = (TextView) row.getChildAt(i);
            boolean on = sp[i] == speed;
            t.setBackgroundResource(on ? R.drawable.bg_chip : R.drawable.bg_btn_dark);
            t.setTextColor(ContextCompat.getColor(this, on ? R.color.gold_soft : R.color.sub));
        }
    }

    private void applySpeed() {
        try {
            if (mp != null) {
                boolean was = playing;
                mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed));
                if (!was) mp.pause();
            }
        } catch (Throwable ignore) {}
    }

    private void loadWave() {
        new Thread(() -> {
            try {
                AudioEdit.Pcm p = AudioEdit.decode(this, rec.file);
                float[] pk = AudioEdit.peaks(p, 160);
                runOnUiThread(() -> wave.setSamples(pk));
            } catch (Throwable ignore) {}
        }).start();
    }

    // ----- نص المكالمة -----
    private void setupTranscript() {
        findViewById(R.id.txAction).setOnClickListener(v -> startTranscribe());
        renderTranscript();
    }

    private void renderTranscript() {
        if (isFinishing()) return;
        TextView act = findViewById(R.id.txAction);
        TextView st = findViewById(R.id.txStatus);
        LinearLayout list = findViewById(R.id.txList);
        list.removeAllViews();
        if (Transcripts.isPending(rec)) {
            act.setVisibility(View.GONE);
            st.setVisibility(View.VISIBLE);
            st.setText("جاري تفريغ المكالمة لنص…");
            h.postDelayed(this::renderTranscript, 2000);
            return;
        }
        List<Asr.Seg> segs = Transcripts.load(this, rec.file);
        if (segs.isEmpty()) {
            act.setVisibility(View.VISIBLE);
            st.setVisibility(View.VISIBLE);
            st.setText(Transcripts.has(this, rec) ? "ما فيش كلام واضح في التسجيل." :
                    (Asr.modelReady(this) ? "اضغط «فرّغ لنص» وتقرا المكالمة بدل ما تسمعها." : "نزّل محرك التفريغ مرة وحدة من الإعدادات، وبعدها يخدم بدون نت."));
            return;
        }
        act.setVisibility(View.GONE);
        st.setVisibility(View.GONE);
        float d = getResources().getDisplayMetrics().density;
        for (Asr.Seg s : segs) {
            TextView t = new TextView(this);
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(MainActivity.fmtDur(s.t0) + "  ");
            b.setSpan(new android.text.style.ForegroundColorSpan(ContextCompat.getColor(this, R.color.gold)), 0, b.length(), 0);
            b.append(s.text);
            t.setText(b);
            t.setTextColor(ContextCompat.getColor(this, R.color.ink));
            t.setTextSize(15);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(0, (int) (8 * d), 0, (int) (8 * d));
            t.setMinHeight((int) (44 * d));
            t.setOnClickListener(v -> { if (mp != null) { mp.seekTo((int) s.t0); if (!playing) toggle(); else tickOnce(); } });
            list.addView(t);
        }
    }

    private void startTranscribe() {
        if (!Asr.modelReady(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("محرك التفريغ")
                    .setMessage("التفريغ يخدم داخل جوالك بدون نت. يحتاج تنزيل المحرك مرة وحدة (قرابة 250 م.ب) من الإعدادات.")
                    .setPositiveButton("فتح الإعدادات", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("لاحقًا", null)
                    .show();
            return;
        }
        Transcripts.enqueue(this, rec, (segs, err) -> runOnUiThread(() -> {
            if (err != null) Toast.makeText(this, "تعذّر التفريغ: " + err, Toast.LENGTH_LONG).show();
            renderTranscript();
        }));
        renderTranscript();
    }

    private void pickCategory() {
        final String[] cats = {"شغل", "عائلة", "مهم", "مصرف", "بدون تصنيف"};
        new AlertDialog.Builder(this)
                .setTitle("تصنيف المكالمة")
                .setItems(cats, (d, w) -> {
                    rec.category = w == cats.length - 1 ? "" : cats[w];
                    saveMeta();
                    ((TextView) findViewById(R.id.tagText)).setText(TextUtils.isEmpty(rec.category) ? "تصنيف" : rec.category);
                })
                .show();
    }

    // ----- التشغيل -----
    /** يبني المشغّل موجّهًا لسماعة الأذن (ear=true) أو مكبّر الصوت (ear=false)، مع المحافظة على الموضع. */
    private void buildPlayer(boolean ear, int seekTo, boolean autoStart) {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(ear ? android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION
                                  : android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            if (rec.file != null && rec.file.startsWith("content://")) mp.setDataSource(this, Uri.parse(rec.file));
            else mp.setDataSource(rec.file);
            try {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.setMode(ear ? android.media.AudioManager.MODE_IN_COMMUNICATION : android.media.AudioManager.MODE_NORMAL);
            } catch (Throwable ignore) {}
            mp.prepare();
            durMs = mp.getDuration();
            total.setText(MainActivity.fmtDur(durMs));
            mp.setOnCompletionListener(m -> { playing = false; paintPlay(); h.removeCallbacks(tick); wave.setPlay(0); });
            if (seekTo > 0) mp.seekTo(seekTo);
            if (speed != 1f) applySpeed();
            if (autoStart) { mp.start(); playing = true; h.post(tick); }
            paintPlay();
            tickOnce();
        } catch (Exception e) {
            Toast.makeText(this, "تعذّر تشغيل الملف", Toast.LENGTH_SHORT).show();
        }
    }

    private void paintPlay() {
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(playing ? "إيقاف" : "تشغيل");
    }

    private void toggle() {
        if (mp == null) return;
        if (playing) { mp.pause(); playing = false; h.removeCallbacks(tick); }
        else { mp.start(); playing = true; h.post(tick); }
        paintPlay();
    }

    private void jump(int ms) {
        if (mp == null) return;
        int p = Math.max(0, Math.min(durMs, mp.getCurrentPosition() + ms));
        mp.seekTo(p);
        tickOnce();
    }

    private void tickOnce() {
        if (mp == null) return;
        int p = mp.getCurrentPosition();
        pos.setText(MainActivity.fmtDur(p));
        if (durMs > 0) wave.setPlay(p / (float) durMs);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            tickOnce();
            if (playing) h.postDelayed(this, 200);
        }
    };

    // ----- حساس القرب: قريب من الأذن → سماعة، بعيد → سبيكر -----
    private android.hardware.SensorManager sm;
    private android.hardware.Sensor proxSensor;
    private boolean near;
    private android.os.PowerManager.WakeLock proxLock;

    private final android.hardware.SensorEventListener proxListener = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            if (!playing) return;
            float max = proxSensor != null ? proxSensor.getMaximumRange() : 5f;
            boolean n = e.values[0] < max && e.values[0] < 5f;
            if (n != near) {
                near = n;
                int p = 0;
                try { if (mp != null) p = mp.getCurrentPosition(); } catch (Throwable ignore) {}
                try { if (mp != null) mp.release(); } catch (Throwable ignore) {}
                mp = null;
                buildPlayer(near, p, true);
            }
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) {}
    };

    private void setupProximity() {
        try {
            sm = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
            if (sm != null) proxSensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY);
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) proxLock = pm.newWakeLock(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "sada:proximity");
        } catch (Throwable ignore) {}
    }

    @Override protected void onResume() {
        super.onResume();
        try {
            if (sm != null && proxSensor != null) sm.registerListener(proxListener, proxSensor, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
            if (proxLock != null && !proxLock.isHeld()) proxLock.acquire();
        } catch (Throwable ignore) {}
    }

    @Override protected void onPause() {
        super.onPause();
        try { if (sm != null) sm.unregisterListener(proxListener); } catch (Throwable ignore) {}
        try { if (proxLock != null && proxLock.isHeld()) proxLock.release(); } catch (Throwable ignore) {}
    }

    private void share() {
        try {
            Uri uri = rec.file != null && rec.file.startsWith("content://") ? Uri.parse(rec.file)
                    : FileProvider.getUriForFile(this, getPackageName() + ".files", new File(rec.file));
            Intent it = new Intent(Intent.ACTION_SEND);
            it.setType("audio/*");
            it.putExtra(Intent.EXTRA_STREAM, uri);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "مشاركة التسجيل"));
        } catch (Exception ignore) {}
    }

    private void saveMeta() {
        if (rec.external) store.saveExtMeta(rec);
        else store.update(rec);
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("حذف التسجيل")
                .setMessage("التسجيل يتمسح نهائيًا، ومعاه نصه.")
                .setPositiveButton("حذف", (d, w) -> {
                    if (rec.external) {
                        try {
                            if (rec.file.startsWith("content://")) {
                                androidx.documentfile.provider.DocumentFile df =
                                        androidx.documentfile.provider.DocumentFile.fromSingleUri(this, Uri.parse(rec.file));
                                if (df != null) df.delete();
                            } else new File(rec.file).delete();
                        } catch (Exception ignore) {}
                        Transcripts.delete(this, rec.file);
                    } else store.delete(rec);
                    finish();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    @Override protected void onStop() {
        super.onStop();
        if (mp != null && playing) { mp.pause(); playing = false; paintPlay(); h.removeCallbacks(tick); }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (mp != null) { mp.release(); mp = null; }
    }
}
