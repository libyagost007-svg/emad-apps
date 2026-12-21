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
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class PlayerActivity extends AppCompatActivity {

    private Store store;
    private Rec rec;
    private MediaPlayer mp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SeekBar seek;
    private TextView pos;
    private ImageView play;
    private boolean playing;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_player);

        String path = getIntent().getStringExtra("file");
        for (Rec r : store.merged()) if (r.file != null && r.file.equals(path)) { rec = r; break; }
        if (rec == null) { finish(); return; }

        TextView title = findViewById(R.id.title);
        TextView sub = findViewById(R.id.sub);
        pos = findViewById(R.id.pos);
        TextView total = findViewById(R.id.total);
        seek = findViewById(R.id.seek);
        play = findViewById(R.id.play);
        EditText note = findViewById(R.id.note);

        title.setText(TextUtils.isEmpty(rec.name) ? "مكالمة" : rec.name);
        SimpleDateFormat df = new SimpleDateFormat("EEEE hh:mm a", new Locale("ar"));
        sub.setText((rec.incoming ? "وارد" : "صادر") + " · " + (TextUtils.isEmpty(rec.source) ? "خط" : rec.source)
                + " · " + df.format(rec.time));
        total.setText(MainActivity.fmtDur(rec.durationMs));
        note.setText(rec.note);
        note.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { rec.note = s.toString(); saveMeta(); }
        });

        setupPlayer();
        play.setOnClickListener(v -> toggle());

        Button fav = findViewById(R.id.fav);
        fav.setText(rec.favorite ? "★ مفضلة" : "☆ مفضلة");
        fav.setOnClickListener(v -> {
            rec.favorite = !rec.favorite;
            saveMeta();
            fav.setText(rec.favorite ? "★ مفضلة" : "☆ مفضلة");
        });

        findViewById(R.id.share).setOnClickListener(v -> share());
        findViewById(R.id.del).setOnClickListener(v -> confirmDelete());
        findViewById(R.id.trim).setOnClickListener(v -> {
            Intent it = new Intent(this, TrimActivity.class);
            it.putExtra("file", rec != null ? rec.file : null);
            startActivity(it);
        });
        Button speedBtn = findViewById(R.id.speed);
        speedBtn.setOnClickListener(v -> cycleSpeed(speedBtn));
    }

    private void setupPlayer() {
        buildPlayer(false, 0, false); // يبدأ على السبيكر
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && mp != null) mp.seekTo(p); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        setupProximity();
    }

    /** يبني المشغّل موجّهًا لسماعة الأذن (ear=true) أو مكبّر الصوت (ear=false)، مع المحافظة على الموضع والتشغيل. */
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
                if (am != null) {
                    am.setMode(ear ? android.media.AudioManager.MODE_IN_COMMUNICATION : android.media.AudioManager.MODE_NORMAL);
                    am.setSpeakerphoneOn(false);
                }
            } catch (Throwable ignore) {}
            mp.prepare();
            seek.setMax(mp.getDuration());
            mp.setOnCompletionListener(m -> { playing = false; h.removeCallbacks(tick); seek.setProgress(0); });
            if (seekTo > 0) mp.seekTo(seekTo);
            if (autoStart) { mp.start(); playing = true; h.post(tick); }
        } catch (Exception ignore) {}
    }

    // ----- حساس القرب: قريب من الأذن → سماعة، بعيد → سبيكر (مثل واتساب) -----
    private android.hardware.SensorManager sm;
    private android.hardware.Sensor proxSensor;
    private boolean near;
    private android.os.PowerManager.WakeLock proxLock;

    private final android.hardware.SensorEventListener proxListener = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            if (!playing && mp == null) return;
            float max = proxSensor != null ? proxSensor.getMaximumRange() : 5f;
            boolean n = e.values[0] < max && e.values[0] < 5f;
            if (n != near) {
                near = n;
                int p = 0; boolean wasPlaying = playing;
                try { if (mp != null) p = mp.getCurrentPosition(); } catch (Throwable ignore) {}
                try { if (mp != null) mp.release(); } catch (Throwable ignore) {}
                mp = null;
                buildPlayer(near, p, wasPlaying);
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

    private void toggle() {
        if (mp == null) return;
        if (playing) { mp.pause(); playing = false; h.removeCallbacks(tick); }
        else { mp.start(); playing = true; h.post(tick); }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (mp != null) {
                seek.setProgress(mp.getCurrentPosition());
                pos.setText(MainActivity.fmtDur(mp.getCurrentPosition()));
            }
            if (playing) h.postDelayed(this, 300);
        }
    };

    private final float[] SPEEDS = {1f, 1.5f, 2f, 0.75f};
    private int speedIdx = 0;
    private void cycleSpeed(Button btn) {
        speedIdx = (speedIdx + 1) % SPEEDS.length;
        float sp = SPEEDS[speedIdx];
        btn.setText("×" + (sp == (int) sp ? String.valueOf((int) sp) : String.valueOf(sp)));
        try {
            if (mp != null) {
                boolean wasPlaying = playing;
                mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(sp));
                if (!wasPlaying) mp.pause(); // setPlaybackParams قد يبدأ التشغيل
            }
        } catch (Throwable ignore) {}
    }

    private int trimStart, trimEnd;

    private void openTrim() {
        if (rec == null || rec.file == null || rec.file.startsWith("content://")
                || !rec.file.toLowerCase(Locale.ROOT).endsWith(".wav")) {
            android.widget.Toast.makeText(this, "القص متاح لتسجيلات صدى (WAV) فقط", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        int dur = mp != null ? mp.getDuration() : 0;
        trimStart = 0; trimEnd = dur;

        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(p, p, p, p);

        final TextView info = new TextView(this);
        info.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.ink));
        info.setTextSize(16);
        Runnable upd = () -> info.setText("المقطع المحدّد:  " + MainActivity.fmtDur(trimStart) + "  ←  " + MainActivity.fmtDur(trimEnd)
                + "\n(شغّل التسجيل وأوقفه عند النقطة ثم عيّن البداية/النهاية)");
        upd.run();
        box.addView(info);

        Button setS = new Button(this);
        setS.setText("⟵ عيّن البداية = الموضع الحالي");
        setS.setOnClickListener(v -> { if (mp != null) { trimStart = mp.getCurrentPosition(); upd.run(); } });
        box.addView(setS);

        Button setE = new Button(this);
        setE.setText("عيّن النهاية = الموضع الحالي ⟶");
        setE.setOnClickListener(v -> { if (mp != null) { trimEnd = mp.getCurrentPosition(); upd.run(); } });
        box.addView(setE);

        new AlertDialog.Builder(this)
                .setTitle("✂️ قص التسجيل")
                .setView(box)
                .setPositiveButton("احفظ المقطع المحدّد", (d, w) -> doTrim(true))
                .setNeutralButton("احذف المقطع ودمج الباقي", (d, w) -> doTrim(false))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void doTrim(boolean keep) {
        if (trimStart >= trimEnd) {
            android.widget.Toast.makeText(this, "عيّن البداية قبل النهاية", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        File src = new File(rec.file);
        File out = new File(store.recDir(), "rec_edit_" + System.currentTimeMillis() + ".wav");
        boolean ok = keep ? WavEdit.keep(src, out, trimStart, trimEnd)
                          : WavEdit.cut(src, out, trimStart, trimEnd);
        if (!ok || out.length() <= 44) {
            android.widget.Toast.makeText(this, "تعذّر القص", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Rec r = new Rec();
        r.file = out.getAbsolutePath();
        r.name = (rec.name != null ? rec.name : "تسجيل") + (keep ? " (مقطع)" : " (مقصوص)");
        r.number = rec.number;
        r.source = rec.source;
        r.line = rec.line;
        r.incoming = rec.incoming;
        r.time = System.currentTimeMillis();
        r.sizeBytes = out.length();
        r.durationMs = (out.length() - 44) / (44100 * 2 / 1000);
        store.add(r);

        new AlertDialog.Builder(this)
                .setTitle("تم ✓")
                .setMessage("حُفظ المقطع في المكتبة.")
                .setPositiveButton("مشاركة الآن", (d, w) -> shareFile(out))
                .setNegativeButton("تمام", null)
                .show();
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

    private void share() {
        try {
            Uri uri;
            if (rec.file != null && rec.file.startsWith("content://")) {
                uri = Uri.parse(rec.file);
            } else {
                uri = FileProvider.getUriForFile(this, getPackageName() + ".files", new File(rec.file));
            }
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
                .setMessage("سيُحذف هذا التسجيل نهائيًا.")
                .setPositiveButton("حذف", (d, w) -> {
                    if (rec.external) {
                        try {
                            if (rec.file.startsWith("content://")) {
                                androidx.documentfile.provider.DocumentFile df =
                                        androidx.documentfile.provider.DocumentFile.fromSingleUri(this, Uri.parse(rec.file));
                                if (df != null) df.delete();
                            } else {
                                new File(rec.file).delete();
                            }
                        } catch (Exception ignore) {}
                    } else store.delete(rec);
                    finish();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    @Override protected void onStop() {
        super.onStop();
        if (mp != null && playing) { mp.pause(); playing = false; h.removeCallbacks(tick); }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (mp != null) { mp.release(); mp = null; }
    }
}
