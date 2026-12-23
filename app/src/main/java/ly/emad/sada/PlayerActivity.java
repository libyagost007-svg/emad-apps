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

    private long openT0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        openT0 = android.os.SystemClock.uptimeMillis();
        store = new Store(this);
        setContentView(R.layout.activity_player);

        String path = getIntent().getStringExtra("file");
        rec = store.find(path);
        if (rec == null) { finish(); return; }
        if (MainActivity.needsName(rec)) {
            String nm = Contacts.lookup(this, rec.number);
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
        String chip = Kind.typeText(rec);
        if (!TextUtils.isEmpty(rec.sim)) {
            Sims.Info si = Sims.forAccount(this, rec.sim);
            if (si != null) chip += " · شريحة " + si.slot + (si.carrier.isEmpty() ? "" : " " + si.carrier) + (si.number.isEmpty() ? "" : " \u200E" + si.number);
        }
        chipKind.setText(chip);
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
            // الأساسي: حذف أجزاء من نفس التسجيل ودمج الباقي (ومن جوّاها خيار دمج تسجيلات مع بعض)
            Intent it = new Intent(this, CutActivity.class);
            it.putExtra("file", rec.file);
            startActivity(it);
        });
        findViewById(R.id.toolShare).setOnClickListener(v -> share());
        findViewById(R.id.toolTag).setOnClickListener(v -> pickCategory());
        if (!TextUtils.isEmpty(rec.category)) ((TextView) findViewById(R.id.tagText)).setText(rec.category);
        findViewById(R.id.del).setOnClickListener(v -> confirmDelete());

        wave.setOnSeek(f -> { if (mp != null && durMs > 0) { mp.seekTo((int) (f * durMs)); tickOnce(); } });
        long t0 = android.os.SystemClock.uptimeMillis();
        loadWave();
        setupTranscript();
        // المشغّل يتجهّز بعد أول رسم للشاشة: الفتح يبان فوري
        wave.post(() -> {
            buildPlayer(false, (int) getIntent().getLongExtra("seekMs", 0), false);
            setupProximity();
            Diag.log(this, "سرعة", "فتح المشغل " + (android.os.SystemClock.uptimeMillis() - openT0) + "مل (التجهيز " + (android.os.SystemClock.uptimeMillis() - t0) + "مل)");
        });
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
        float[] cached = AudioEdit.cachedPeaks(this, rec.file);
        if (cached != null) { wave.setSamples(cached); return; }
        Thread t = new Thread(() -> {
            try {
                AudioEdit.Pcm p = AudioEdit.decode(this, rec.file);
                float[] pk = AudioEdit.peaks(p, 200);
                AudioEdit.savePeaks(this, rec.file, pk);
                runOnUiThread(() -> wave.setSamples(pk));
            } catch (Throwable ignore) {}
        });
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    // ----- نص المكالمة -----
    private boolean txEditing;

    private void setupTranscript() {
        findViewById(R.id.txAction).setOnClickListener(v -> startTranscribe());
        findViewById(R.id.txCopy).setOnClickListener(v -> copyTranscript());
        findViewById(R.id.txEditBtn).setOnClickListener(v -> editTranscript(true));
        findViewById(R.id.txCancel).setOnClickListener(v -> editTranscript(false));
        findViewById(R.id.txSave).setOnClickListener(v -> saveTranscript());
        renderTranscript();
        // التسجيل المفتوح يتفرّغ قبل أي تسجيل ثاني في الطابور
        if (Transcripts.isPending(rec)) Transcripts.enqueueNow(this, rec, null);
        else if (!Transcripts.has(this, rec) && Transcripts.available(this) && !rec.silent) startTranscribe();
    }

    private void addSegRow(LinearLayout list, Asr.Seg s, float d) {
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
        t.setTextIsSelectable(false);
        t.setOnClickListener(v -> { if (mp != null) { mp.seekTo((int) s.t0); if (!playing) toggle(); else tickOnce(); } });
        t.setOnLongClickListener(v -> { copyText(s.text); return true; });
        list.addView(t);
    }

    private void renderTranscript() {
        if (isFinishing() || txEditing) return;
        TextView act = findViewById(R.id.txAction);
        TextView st = findViewById(R.id.txStatus);
        android.widget.ProgressBar pb = findViewById(R.id.txProgress);
        LinearLayout list = findViewById(R.id.txList);
        list.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        h.removeCallbacks(txTick);
        if (Transcripts.isPending(rec)) {
            act.setVisibility(View.GONE);
            findViewById(R.id.txCopy).setVisibility(View.GONE);
            findViewById(R.id.txEditBtn).setVisibility(View.GONE);
            st.setVisibility(View.VISIBLE);
            pb.setVisibility(View.VISIBLE);
            if (Transcripts.isRunning(rec)) {
                int pc = Math.round(Transcripts.progress(rec) * 100);
                pb.setIndeterminate(pc == 0);
                pb.setProgress(pc);
                st.setText(pc == 0 ? "جاري التفريغ…" : "جاري التفريغ… " + pc + "%");
            } else {
                int ahead = Transcripts.ahead(rec);
                pb.setIndeterminate(true);
                st.setText(ahead > 0 ? "يكمّل تسجيل ثاني ويبدأ في هذا…" : "يبدأ التفريغ…");
            }
            for (Asr.Seg s : Transcripts.partial(rec)) addSegRow(list, s, d);
            h.postDelayed(txTick, 600);
            return;
        }
        pb.setVisibility(View.GONE);
        List<Asr.Seg> segs = Transcripts.load(this, rec.file);
        if (segs.isEmpty()) {
            act.setVisibility(View.VISIBLE);
            ((TextView) act).setText("فرّغ");
            findViewById(R.id.txCopy).setVisibility(View.GONE);
            findViewById(R.id.txEditBtn).setVisibility(View.GONE);
            st.setVisibility(View.VISIBLE);
            String err = Transcripts.lastError(rec);
            st.setText(err != null ? "ما زبطش التفريغ: " + err :
                    Transcripts.has(this, rec) ? "ما فيش كلام واضح في التسجيل." :
                    (Transcripts.available(this) ? "اضغط «فرّغ» وتقرا المكالمة بدل ما تسمعها." : "نزّل محرك التفريغ مرة وحدة من الإعدادات، وبعدها يخدم بدون نت."));
            return;
        }
        act.setVisibility(View.VISIBLE);
        ((TextView) act).setText("عاود");
        findViewById(R.id.txCopy).setVisibility(View.VISIBLE);
        findViewById(R.id.txEditBtn).setVisibility(View.VISIBLE);
        st.setVisibility(View.GONE);
        for (Asr.Seg s : segs) addSegRow(list, s, d);
    }

    private final Runnable txTick = this::renderTranscript;

    private void copyText(String t) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("نص المكالمة", t));
        Toast.makeText(this, "انسخ النص", Toast.LENGTH_SHORT).show();
    }

    private void copyTranscript() {
        StringBuilder b = new StringBuilder();
        for (Asr.Seg s : Transcripts.load(this, rec.file)) b.append(s.text).append('\n');
        copyText(b.toString().trim());
    }

    private void editTranscript(boolean on) {
        txEditing = on;
        EditText ed = findViewById(R.id.txEdit);
        findViewById(R.id.txList).setVisibility(on ? View.GONE : View.VISIBLE);
        ed.setVisibility(on ? View.VISIBLE : View.GONE);
        findViewById(R.id.txEditBar).setVisibility(on ? View.VISIBLE : View.GONE);
        findViewById(R.id.txCopy).setVisibility(on ? View.GONE : View.VISIBLE);
        findViewById(R.id.txEditBtn).setVisibility(on ? View.GONE : View.VISIBLE);
        if (on) {
            ed.setText(Transcripts.asText(Transcripts.load(this, rec.file)));
            ed.requestFocus();
        } else {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(ed.getWindowToken(), 0);
            renderTranscript();
        }
    }

    private void saveTranscript() {
        String txt = ((EditText) findViewById(R.id.txEdit)).getText().toString();
        List<Asr.Seg> segs = Transcripts.fromText(txt, Transcripts.load(this, rec.file));
        Transcripts.save(this, rec.file, segs);
        Toast.makeText(this, "انحفظ النص", Toast.LENGTH_SHORT).show();
        editTranscript(false);
    }

    private void startTranscribe() {
        if (!Transcripts.available(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("محرك التفريغ")
                    .setMessage("التفريغ يخدم داخل جوالك بدون نت. يحتاج تنزيل المحرك مرة وحدة (قرابة 870 م.ب) من الإعدادات.")
                    .setPositiveButton("فتح الإعدادات", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("لاحقًا", null)
                    .show();
            return;
        }
        if (!Transcripts.load(this, rec.file).isEmpty()) {
            // فيه نص: نعاودوا التفريغ بعد تأكيد، لأن النص الحالي (وتعديلاتك عليه) يتبدل
            new AlertDialog.Builder(this)
                    .setTitle("نعاودوا التفريغ؟")
                    .setMessage("النص الحالي وأي تعديل درته عليه يتبدل بالنص الجديد.")
                    .setPositiveButton("عاود", (d, w) -> {
                        Transcripts.delete(this, rec.file);
                        Transcripts.enqueueNow(this, rec, (segs, err) -> runOnUiThread(this::renderTranscript));
                        renderTranscript();
                    })
                    .setNegativeButton("لا", null)
                    .show();
            return;
        }
        Transcripts.enqueueNow(this, rec, (segs, err) -> runOnUiThread(this::renderTranscript));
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
            route(ear);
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

    /**
     * التوجيه: بعيد = السبيكر (تشغيل عادي)، قريب من الأذن = سماعة المكالمات اللي فوق.
     * قبل 1.00 كنا نغيّروا الوضع بس، وسامسونج على أندرويد 12+ يحتاج نختاروا سماعة الأذن بالاسم
     * (setCommunicationDevice) وإلا يقعد على السبيكر. ولما نطلعوا نرجعوا كل شي كيف كان.
     */
    private void route(boolean ear) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            if (ear) {
                am.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
                boolean set = false;
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    for (android.media.AudioDeviceInfo d : am.getAvailableCommunicationDevices())
                        if (d.getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) { set = am.setCommunicationDevice(d); break; }
                }
                if (!set) am.setSpeakerphoneOn(false);
                Diag.log(this, "تشغيل", "قريب من الأذن: سماعة المكالمات" + (set ? " (اختيار مباشر)" : ""));
            } else {
                if (android.os.Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                am.setMode(android.media.AudioManager.MODE_NORMAL);
                Diag.log(this, "تشغيل", "بعيد: السبيكر");
            }
            routedEar = ear;
        } catch (Throwable ignore) {}
    }

    private boolean routedEar;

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
        if (routedEar) { route(false); near = false; }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (routedEar) route(false);
        h.removeCallbacksAndMessages(null);
        if (mp != null) { mp.release(); mp = null; }
    }
}
