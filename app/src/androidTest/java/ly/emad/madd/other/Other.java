package ly.emad.madd.other;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;

/** Another app (its own package and user id): says what it is touched with, and can hide overlays, go full screen, open the keyboard, play and notify. */
public class Other extends Activity {
    static MediaSession session;
    static void log(String s) { Log.i("MADDOTHER", s); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout f = new FrameLayout(this) { @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != 2) log("T" + e.getActionMasked() + " " + Math.round(e.getRawX()) + "," + Math.round(e.getRawY()) + " flags=" + (e.getFlags() & 3)); return super.dispatchTouchEvent(e); } };
        f.setBackgroundColor(0xFFE8EEF2);
        View v = new View(this); v.setClickable(true); f.addView(v, -1, -1);
        EditText t = new EditText(this); t.setId(1); t.setHint("اكتب هنا"); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); p.topMargin = 300; f.addView(t, p);
        setContentView(f); set(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); set(i); }
    @Override protected void onResume() { super.onResume(); log("resume"); }
    void set(Intent i) {
        Window w = getWindow(); boolean ime = i.getBooleanExtra("ime", false), full = i.getBooleanExtra("full", false);
        if (android.os.Build.VERSION.SDK_INT >= 31) w.setHideOverlayWindows(i.getBooleanExtra("hide", false));
        View t = findViewById(1); t.setVisibility(ime ? View.VISIBLE : View.GONE); if (ime) t.requestFocus();
        w.setSoftInputMode(ime ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        t.postDelayed(() -> { WindowInsetsController c = w.getInsetsController(); if (c == null) return;
            if (ime) c.show(WindowInsets.Type.ime()); else c.hide(WindowInsets.Type.ime());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (full) c.hide(WindowInsets.Type.systemBars()); else c.show(WindowInsets.Type.systemBars()); }, 300);
        if (i.getBooleanExtra("play", false)) play(); if (i.getBooleanExtra("stop", false) && session != null) { session.release(); session = null; }
        if (i.getBooleanExtra("call", false)) getSystemService(android.media.AudioManager.class).setMode(3);
        if (i.getBooleanExtra("hang", false)) getSystemService(android.media.AudioManager.class).setMode(0);
        int n = i.getIntExtra("notes", 0); if (n != 0) notes(n);
    }
    void state(int s) { session.setPlaybackState(new PlaybackState.Builder().setState(s, 1000, 1).setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_PLAY_PAUSE).build()); }
    void play() {
        if (session != null) session.release();
        session = new MediaSession(this, "other");
        Bitmap a = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888); a.eraseColor(0xFFB4553F);
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "موج البحر").putString(MediaMetadata.METADATA_KEY_ARTIST, "فرقة المثال").putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, a).build());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { log("PLAY"); state(PlaybackState.STATE_PLAYING); } @Override public void onPause() { log("PAUSE"); state(PlaybackState.STATE_PAUSED); }
            @Override public void onSkipToNext() { log("NEXT"); } @Override public void onSkipToPrevious() { log("PREV"); } });
        state(PlaybackState.STATE_PLAYING); session.setActive(true); log("playing");
    }
    void notes(int n) {
        NotificationManager m = getSystemService(NotificationManager.class); m.cancelAll(); if (n < 0) return;
        m.createNotificationChannel(new NotificationChannel("n", "رسائل", 3));
        PendingIntent p = PendingIntent.getActivity(this, 7, new Intent(this, Other.class).putExtra("opened", true), PendingIntent.FLAG_IMMUTABLE);
        for (int i = 1; i <= n; i++) m.notify(i, new Notification.Builder(this, "n").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("رسالة " + i).setContentText("نص للمثال رقم " + i).setContentIntent(p).setAutoCancel(true).setGroup("g").build());
        m.notify(99, new Notification.Builder(this, "n").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("ملخص").setGroup("g").setGroupSummary(true).build());
        log("noted " + n);
    }
}
