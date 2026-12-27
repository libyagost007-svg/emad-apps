package ly.ledger.app;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.FragmentActivity;
import androidx.webkit.WebViewAssetLoader;

import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends FragmentActivity {
    public static final String NOTIFY_URL = "https://ledger-notify.emadbkkar85.workers.dev";
    static final int REQ_RECEIPT = 78, REQ_BACKUP = 77, REQ_DRIVE = 79, REQ_MEDIA = 92, REQ_MEDIA_CB = 93, REQ_NOTIF = 94;

    private static volatile boolean foreground;
    private static volatile String chatOpen;
    private static WeakReference<MainActivity> current = new WeakReference<>(null);

    WebView web;
    private volatile boolean unlocked;
    static String pageStartScript;   // only the test build sets this
    private Intent pendingIntent;
    private ValueCallback<Uri[]> fileCallback;
    private Uri pickedUri;                 // a file chosen while Android had rebuilt this screen: the page asks for it when it is ready
    private PermissionRequest pendingMediaRequest;
    private String mediaPermissionCallback;
    private Ringtone inAppRingtone; private Vibrator inAppVibrator;
    private String[] inAppCall;            // {id, mode, name} of the call the open page is ringing for
    private static volatile String pageRang; // last call the page took over by itself
    private WebView printView;
    private SharedPreferences bio;

    private final BroadcastReceiver hangUp = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { js("window.endCall && endCall('hangup')"); }
    };

    public static boolean isForeground() { return foreground; }
    public static boolean isChatOpen(String accountId) { return foreground && accountId != null && accountId.equals(chatOpen); }

    public static Intent callIntent(Context c, String id, String mode, String name, String action) {
        return new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .setAction("ly.ledger.CALL_" + action + "_" + id)
                .putExtra("callId", id).putExtra("callMode", mode).putExtra("callerName", name).putExtra("callAction", action);
    }

    /** A call push while the app is on the screen: the page shows it. If the page cannot (still starting, signed out, no connection), the call service rings. */
    static void offerCall(Context c, String id, String mode, String name) {
        MainActivity a = current.get();
        if (a != null) a.js("window.pushedCall && pushedCall(" + JSONObject.quote(String.valueOf(id)) + "," + JSONObject.quote(String.valueOf(mode)) + "," + JSONObject.quote(String.valueOf(name)) + ")");
        long until = android.os.SystemClock.elapsedRealtime() + 2500;
        while (android.os.SystemClock.elapsedRealtime() < until) {
            if (String.valueOf(id).equals(pageRang)) return;
            android.os.SystemClock.sleep(100);
        }
        RingService.start(c, id, mode, name);
    }

    /** The page has a ringing call. On the screen it rings by itself; in the background the call service rings (one ringtone, never two). */
    void pageCall(String id, String mode, String name) {
        pageRang = id;
        if (id.equals(RingService.ringingId)) return;
        if (foreground) { inAppCall = new String[]{id, mode, name}; startInAppRing(); }
        else RingService.start(getApplicationContext(), id, mode, name);
    }

    /** Google gave this phone a new push address. The page registers it when it is alive; a closed app registers it here, otherwise calls stop until he opens it. */
    static void tokenArrived(Context c, String token) {
        c.getSharedPreferences("ledger_fcm", MODE_PRIVATE).edit().putString("token", token).apply();
        tokenChanged(token);
        MainActivity open = current.get();
        if ((open == null || open.web == null) && Session.has(c)) new Thread(() -> {
            for (int n = 0; n < 3; n++) try { Session.registerPushToken(c, token); return; } catch (Exception e) { android.os.SystemClock.sleep(2000); }
        }).start();
    }

    static void tokenChanged(String token) {
        MainActivity a = current.get();
        if (a != null) a.runOnUiThread(() -> a.js("window.onFcmTokenChanged && onFcmTokenChanged(" + JSONObject.quote(token) + ")"));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = new WeakReference<>(this);
        bio = getSharedPreferences("ledger_biometric", MODE_PRIVATE);
        unlocked = b != null && b.getBoolean("unlocked");      // Android rebuilt the screen by itself, he did not close it
        applyCallWindow(getIntent());
        web = new WebView(this); web.setBackgroundColor(0xFFF5F7FB);   // no white frame before the page draws
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder().addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public void onPageFinished(WebView v, String url) { dispatch(pendingIntent); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest r) { runOnUiThread(() -> mediaRequest(r)); }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                String[] types = p.getAcceptTypes();
                List<String> mimes = new ArrayList<>();
                if (types != null) for (String t : types) if (t != null && t.contains("/")) mimes.add(t);
                if (!mimes.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
                try { startActivityForResult(i, REQ_RECEIPT); } catch (ActivityNotFoundException e) { fileCallback = null; jsToast("لا يوجد تطبيق ملفات على الهاتف"); return false; }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        askStartPermissions();
        ContextCompat.registerReceiver(this, hangUp, new IntentFilter(ActionReceiver.APP_HANG_UP), ContextCompat.RECEIVER_NOT_EXPORTED);
        pendingIntent = getIntent();
        if (pendingIntent != null && pendingIntent.hasExtra("callAction")) RingService.stop(this, pendingIntent.getStringExtra("callId"));
        if (pageStartScript != null) androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, pageStartScript, java.util.Collections.singleton("https://appassets.androidplatform.net"));
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
        showSavedCrashIfAny();
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putBoolean("unlocked", unlocked); }

    private void applyCallWindow(Intent i) {
        boolean call = i != null && i.hasExtra("callId");
        setShowWhenLocked(call || CallService.isRunning());
        setTurnScreenOn(call);
    }

    private void askStartPermissions() {
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_NOTIF);
    }

    private void mediaRequest(PermissionRequest r) {
        boolean video = false, audio = false;
        for (String x : r.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)) video = true;
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)) audio = true;
        }
        boolean ok = (!video || checkSelfPermission(Manifest.permission.CAMERA) == 0) && (!audio || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0);
        if (ok) { r.grant(r.getResources()); return; }
        pendingMediaRequest = r;
        requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, REQ_MEDIA);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        super.onRequestPermissionsResult(code, p, g);
        boolean media = checkSelfPermission(Manifest.permission.CAMERA) == 0 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0;
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0;
        if (code == REQ_MEDIA && pendingMediaRequest != null) {
            List<String> allowed = new ArrayList<>();
            for (String x : pendingMediaRequest.getResources()) {
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x) && mic) allowed.add(x);
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x) && checkSelfPermission(Manifest.permission.CAMERA) == 0) allowed.add(x);
            }
            if (allowed.isEmpty()) pendingMediaRequest.deny(); else pendingMediaRequest.grant(allowed.toArray(new String[0]));
            pendingMediaRequest = null;
        }
        if (code == REQ_MEDIA_CB && mediaPermissionCallback != null) { js(mediaPermissionCallback + "(" + media + ")"); mediaPermissionCallback = null; }
        js("window.onReadinessChanged && onReadinessChanged()");
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i); applyCallWindow(i);
        if (i != null && Intent.ACTION_MAIN.equals(i.getAction())) js("window.pickLeft && pickLeft()");   // opened from its icon while the file screen was up
        if (i != null && i.hasExtra("callAction")) RingService.stop(this, i.getStringExtra("callId"));
        pendingIntent = i;
        dispatch(i);
    }

    /** Hands a call, chat or calls-list request from a notification to the page. */
    private void dispatch(Intent i) {
        if (i == null || web == null) return;
        if (i.hasExtra("callId")) {
            String action = String.valueOf(i.getStringExtra("callAction"));
            String js = "window.handleIncomingCallNotification && window.handleIncomingCallNotification(" + JSONObject.quote(i.getStringExtra("callId")) + ","
                    + JSONObject.quote(String.valueOf(i.getStringExtra("callMode"))) + "," + JSONObject.quote(String.valueOf(i.getStringExtra("callerName"))) + ","
                    + JSONObject.quote(action) + ")";
            i.removeExtra("callId"); i.removeExtra("callAction");
            web.postDelayed(() -> js(js), 250);
            if ("reject".equals(action)) web.postDelayed(() -> moveTaskToBack(true), 2500);   // decline without leaving the app open
        } else if (i.hasExtra("openChat")) {
            String acc = i.getStringExtra("openChat"); i.removeExtra("openChat");
            web.postDelayed(() -> js("window.openChatFromNotification && openChatFromNotification(" + JSONObject.quote(acc) + ")"), 400);
        } else if (i.hasExtra("openCalls")) {
            i.removeExtra("openCalls");
            web.postDelayed(() -> js("window.goCalls && goCalls()"), 400);
        }
    }

    /** The screen can be destroyed (Android rebuilds it after a font, language or display change) before a posted line runs. */
    void js(String code) { WebView w = web; if (w != null) w.post(() -> { if (w == web) w.evaluateJavascript(code, null); }); }

    void jsToast(String m) { js("window.toast && toast(" + JSONObject.quote(m) + ")"); }

    @Override protected void onResume() { super.onResume(); foreground = true; current = new WeakReference<>(this); js("window.onAppVisible && onAppVisible(true)"); }
    @Override protected void onPause() { foreground = false; js("window.onAppVisible && onAppVisible(false)"); super.onPause(); }
    /** 2.1: in the background with no call, the page stops drawing (its JavaScript and listeners keep running, so calls and messages still arrive). */
    @Override protected void onStop() { if (web != null && !CallService.isRunning()) { web.onPause(); webPaused = true; } ringOutside(); super.onStop(); }
    /** He left the app while a call rings on its screen: the ringing goes on as a call notification. */
    private void ringOutside() {
        String[] call = inAppCall;
        if (call != null) { stopInAppRing(); RingService.start(getApplicationContext(), call[0], call[1], call[2]); }
    }
    @Override protected void onStart() { super.onStart(); if (web != null && webPaused) { web.onResume(); webPaused = false; } }
    private boolean webPaused;

    @Override public void onBackPressed() {
        if (web != null) web.evaluateJavascript("window.onBack ? window.onBack() : false", v -> { if (!"true".equals(v)) moveTaskToBack(true); });
    }

    @Override protected void onDestroy() {
        stopInAppRing();
        try { unregisterReceiver(hangUp); } catch (Exception ignored) { }
        if (CallService.isRunning()) { CallService.endRemote(this, CallService.currentId()); CallService.stop(this); }
        CallAudio.end(this);                                      // whatever happened, the phone gets its normal audio back
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    // ---------- results from pickers ----------
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Uri u = data == null ? null : data.getData();
        if (req == REQ_RECEIPT) {
            if (fileCallback != null) fileCallback.onReceiveValue(res == RESULT_OK && u != null ? new Uri[]{u} : null);
            else if (res == RESULT_OK && u != null) { pickedUri = u; js("window.rcResume && rcResume()"); }
            fileCallback = null;
        } else if (req == REQ_BACKUP && res == RESULT_OK && u != null) {
            new Thread(() -> readBackup(u)).start();
        } else if (req == REQ_DRIVE) {
            if (res == RESULT_OK && u != null) {
                try {
                    getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    BackupWorker.prefs(this).edit().putString("uri", u.toString()).putString("lastError", "").apply();
                    BackupWorker.schedule(this, true);
                    js("window.onDriveChanged && onDriveChanged(true)");
                } catch (Exception e) { jsToast("تعذّر استخدام هذا الملف، حاول اختياره من درايف"); }
            } else js("window.onDriveChanged && onDriveChanged(false)");
        }
    }

    /** The file chosen while this screen was rebuilt: {name, type, b64}, once. Empty when there is none. */
    private String takePicked() {
        Uri u = pickedUri; pickedUri = null;
        if (u == null) return "";
        String name = "receipt";
        try (android.database.Cursor q = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0); }
        catch (Exception ignored) { }
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 41 * 1024 * 1024) break; }
            return new JSONObject().put("name", name).put("type", String.valueOf(getContentResolver().getType(u))).put("b64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)).toString();
        } catch (Exception | OutOfMemoryError e) { return "{\"error\":true}"; }
    }

    /** Draws the first pages of a PDF inside the app, so a receipt opens without leaving it. */
    private JSONObject drawPdf(byte[] bytes, int max) throws Exception {
        File f = File.createTempFile("receipt", ".pdf", getCacheDir());
        try {
            Files.write(f.toPath(), bytes);
            JSONArray pages = new JSONArray(); int count;
            try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY); android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(fd)) {
                count = r.getPageCount();
                for (int k = 0; k < Math.min(max, count); k++) try (android.graphics.pdf.PdfRenderer.Page g = r.openPage(k)) {
                    int w = max == 1 ? 240 : 1080, h = Math.max(1, Math.min(w * 4, Math.round(w * (float) g.getHeight() / g.getWidth())));
                    android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); b.eraseColor(0xFFFFFFFF);
                    g.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o); b.recycle();
                    pages.put("data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP));
                }
            }
            return new JSONObject().put("count", count).put("pages", pages);
        } finally { f.delete(); }
    }

    private void readBackup(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; long total = 0;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); total += n; final int p = (int) Math.min(95, total / 2048); runOnUiThread(() -> js("window.backupProgress && backupProgress(" + p + ")")); }
            String b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            runOnUiThread(() -> js("window.receiveBackupFile && receiveBackupFile('" + b64 + "')"));
        } catch (Exception e) { runOnUiThread(() -> jsToast("تعذّر قراءة ملف النسخة")); }
    }

    // ---------- files ----------
    Uri saveToDownloads(byte[] bytes, String name, String mime) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, name); v.put(MediaStore.Downloads.MIME_TYPE, mime);
        v.put(MediaStore.Downloads.RELATIVE_PATH, "Download/دفتر الحسابات");
        Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (u == null) throw new IllegalStateException("no uri");
        try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(bytes); }
        return u;
    }

    File cacheFile(byte[] bytes, String name) throws Exception {
        File dir = new File(getCacheDir(), "share"); dir.mkdirs();
        for (File old : dir.listFiles() == null ? new File[0] : dir.listFiles()) if (System.currentTimeMillis() - old.lastModified() > 86_400_000L) old.delete();
        File f = new File(dir, name.replaceAll("[\\\\/:*?\"<>|]", " "));
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(bytes); }
        return f;
    }

    void shareFile(byte[] bytes, String name, String mime, String phone, boolean whatsapp) throws Exception {
        Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", cacheFile(bytes, name));
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri(name, u));
        if (whatsapp) {
            for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
                try {
                    getPackageManager().getPackageInfo(pkg, 0);
                    Intent w = new Intent(i).setPackage(pkg);
                    if (phone != null && !phone.isEmpty()) w.putExtra("jid", phone + "@s.whatsapp.net");
                    startActivity(w); return;
                } catch (Exception ignored) { }
            }
            jsToast("واتساب غير مثبّت، اختر وسيلة الإرسال");
        }
        startActivity(Intent.createChooser(i, "مشاركة"));
    }

    private void showSavedCrashIfAny() {
        File f = LedgerApplication.crashFile(this);
        if (!f.exists()) return;
        new Thread(() -> {
            try {
                String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); f.delete();
                runOnUiThread(() -> new android.app.AlertDialog.Builder(this).setTitle("توقف التطبيق في المرة السابقة").setMessage(s)
                        .setPositiveButton("نسخ", (d, w) -> {
                            ClipboardManager cm = getSystemService(ClipboardManager.class);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("تقرير", s));
                            Toast.makeText(this, "تم نسخ تقرير الخطأ", Toast.LENGTH_SHORT).show();
                        }).setNegativeButton("إغلاق", null).show());
            } catch (Exception ignored) { }
        }).start();
    }

    // ---------- in-app ring (app open) ----------
    void startInAppRing() {
        String[] call = inAppCall; stopInAppRing(); inAppCall = call;
        AudioManager am = getSystemService(AudioManager.class);
        int mode = am.getRingerMode();
        if (RingService.dndBlocksCalls(getSystemService(NotificationManager.class)) || mode == AudioManager.RINGER_MODE_SILENT) return;
        inAppVibrator = getSystemService(Vibrator.class);
        if (inAppVibrator != null) inAppVibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 700}, 0));
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            inAppRingtone = RingtoneManager.getRingtone(this, RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE));
            if (inAppRingtone == null) inAppRingtone = RingtoneManager.getRingtone(this, Settings.System.DEFAULT_RINGTONE_URI);
            if (inAppRingtone != null) {
                inAppRingtone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                inAppRingtone.setLooping(true); inAppRingtone.play();
            }
        }
    }

    void stopInAppRing() {
        inAppCall = null;
        if (inAppRingtone != null) { try { inAppRingtone.stop(); } catch (Exception ignored) { } inAppRingtone = null; }
        if (inAppVibrator != null) { inAppVibrator.cancel(); inAppVibrator = null; }
    }

    // ---------- biometric (password kept encrypted in the phone's keystore) ----------
    void authenticate() {
        if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) {
            jsToast("البصمة غير متاحة على هذا الهاتف"); return;
        }
        BiometricPrompt p = new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                String u = bio.getString("user", ""), pw = Session.decrypt(bio.getString("pass", null));
                if (pw == null) { jsToast("فعّل الدخول بالبصمة من جديد"); return; }
                String b = Base64.encodeToString(u.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                String c = Base64.encodeToString(pw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                js("window.biometricLogin && biometricLogin('" + b + "','" + c + "')");
            }
            @Override public void onAuthenticationError(int code, CharSequence e) { jsToast("لم تتم المصادقة بالبصمة"); }
        });
        p.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("الدخول بالبصمة").setNegativeButtonText("إلغاء").build());
    }

    /** Forgotten password: the phone's own lock proves it is him. */
    void authenticateByPhone() {
        int how = BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        if (BiometricManager.from(this).canAuthenticate(how) != BiometricManager.BIOMETRIC_SUCCESS) { jsToast("لا يوجد قفل شاشة على هذا الهاتف"); return; }
        new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { js("window.phoneUnlocked && phoneUnlocked()"); }
        }).authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("دفتر الحسابات").setSubtitle("الفتح بقفل الهاتف").setAllowedAuthenticators(how).build());
    }

    // ---------- the bridge the page talks to ----------
    class Bridge {
        // calls
        @JavascriptInterface public void callAudio(boolean on) { if (on) CallAudio.begin(MainActivity.this); else CallAudio.end(MainActivity.this); }
        @JavascriptInterface public void speaker(boolean on) { CallAudio.route(MainActivity.this, on); }
        @JavascriptInterface public void setCallSpeaker(boolean on) { CallAudio.route(MainActivity.this, on); }
        @JavascriptInterface public void proximity(boolean on) { CallAudio.proximity(MainActivity.this, on); }
        @JavascriptInterface public void callStarted(String id, String name, boolean video) {
            runOnUiThread(() -> { setShowWhenLocked(true); CallService.start(MainActivity.this, id, name, video); });
        }
        @JavascriptInterface public void callEnded() { runOnUiThread(() -> { CallService.stop(MainActivity.this); setShowWhenLocked(false); }); }
        @JavascriptInterface public void callHeartbeat() { CallService.heartbeat(); }
        @JavascriptInterface public boolean inNativeCall() { return CallService.isRunning(); }
        @JavascriptInterface public void incomingCall(String id, String mode, String name) { runOnUiThread(() -> pageCall(id, mode, name)); }
        @JavascriptInterface public void startCallRingtone(String id) { runOnUiThread(MainActivity.this::startInAppRing); }
        @JavascriptInterface public void stopCallRingtone() { runOnUiThread(MainActivity.this::stopInAppRing); }
        @JavascriptInterface public void stopRinging() { runOnUiThread(MainActivity.this::stopInAppRing); }
        @JavascriptInterface public void cancelCallNotification(String id) { RingService.stop(MainActivity.this, id); }
        @JavascriptInterface public void showMissedCallNotification(String name) { Notify.missed(MainActivity.this, String.valueOf(System.currentTimeMillis()), name); }
        @JavascriptInterface public boolean hasRecordAudioPermission() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0; }
        @JavascriptInterface public void requestMediaPermissions(String cb) {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.CAMERA) == 0 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0) { js(cb + "(true)"); return; }
                mediaPermissionCallback = cb;
                requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, REQ_MEDIA_CB);
            });
        }

        // session for work done while the app is closed
        @JavascriptInterface public void setSession(String json) { try { Session.save(MainActivity.this, new JSONObject(json)); } catch (Exception ignored) { } }
        @JavascriptInterface public void clearSession() { Session.clear(MainActivity.this); BackupWorker.schedule(MainActivity.this, false); }
        // 2.1.3: the phone's own encrypted copy of the sign-in
        @JavascriptInterface public boolean hasSavedLogin() { return Session.hasLogin(MainActivity.this); }
        @JavascriptInterface public String savedLogin() { return Session.login(MainActivity.this); }
        @JavascriptInterface public void saveLogin(String user, String pass) {
            Session.saveLogin(MainActivity.this, user, pass);
            String num = user.replaceFirst("@.*", "");                 // the fingerprint keeps working after a password change
            try { if (num.equals(bio.getString("user", null))) bio.edit().putString("pass", Session.encrypt(pass)).apply(); } catch (Exception ignored) { }
        }
        // 2.1.4: password-only screen. "Unlocked" belongs to this open screen: closing the app ends it, a page reload or the system rebuilding the screen does not.
        @JavascriptInterface public boolean isUnlocked() { return unlocked; }
        @JavascriptInterface public void setUnlocked(boolean on) { unlocked = on; }
        @JavascriptInterface public boolean setPin(String pin) { return Session.setPin(MainActivity.this, pin); }
        @JavascriptInterface public String pinUnlock(String pin) { return Session.pinUnlock(MainActivity.this, pin).toString(); }
        /** "Remove this account from the phone": nothing of it stays here, the fingerprint sign-in included. */
        @JavascriptInterface public void forgetAccount() { Session.clearAll(MainActivity.this); bio.edit().clear().commit(); }
        /** A clock that changing the phone's time does not move, and the number of the current start. */
        @JavascriptInterface public String bootClock() { return android.os.SystemClock.elapsedRealtime() + ":" + android.provider.Settings.Global.getInt(getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, 0); }
        @JavascriptInterface public boolean checkPassword(String typed) { return Session.checkPassword(MainActivity.this, typed); }
        @JavascriptInterface public String lockInfo() {
            JSONObject o = Session.lockInfo(MainActivity.this);
            try { if (o.optString("number").isEmpty() && bio.contains("user")) o.put("number", bio.getString("user", "")); } catch (Exception ignored) { }
            return o.toString();
        }
        @JavascriptInterface public void forgetPassword() { Session.forgetPassword(MainActivity.this); }
        @JavascriptInterface public void forgetLogin() { Session.forgetLogin(MainActivity.this); }
        @JavascriptInterface public void setChatOpen(String accountId) { chatOpen = accountId == null || accountId.isEmpty() ? null : accountId;
            if (chatOpen != null) getSystemService(NotificationManager.class).cancel(Notify.id("chat", chatOpen)); }

        // push token
        @JavascriptInterface public void getFcmToken(String cb) {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(t -> {
                String tok = t.isSuccessful() && t.getResult() != null ? t.getResult() : "";
                String err = t.isSuccessful() ? "" : String.valueOf(t.getException());
                runOnUiThread(() -> js(cb + "(" + JSONObject.quote(tok) + "," + JSONObject.quote(err) + ")"));
            });
        }
        @JavascriptInterface public void deleteFcmToken(String cb) {
            FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener(t -> runOnUiThread(() -> js(cb + "(" + t.isSuccessful() + ")")));
        }

        // notifications
        @JavascriptInterface public void notifyUser(String title, String body) { Notify.simple(MainActivity.this, Notify.CH_GENERAL, title, body); }

        // readiness for ringing outside the app
        @JavascriptInterface public String readiness() {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                PowerManager pm = getSystemService(PowerManager.class);
                boolean ringCh = nm.getNotificationChannel(Notify.CH_RING) == null || nm.getNotificationChannel(Notify.CH_RING).getImportance() >= NotificationManager.IMPORTANCE_HIGH;
                return new JSONObject()
                        .put("notifications", NotificationManagerCompat.from(MainActivity.this).areNotificationsEnabled() && ringCh)
                        .put("fullScreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent())
                        .put("battery", pm.isIgnoringBatteryOptimizations(getPackageName()))
                        .put("background", !getSystemService(android.app.ActivityManager.class).isBackgroundRestricted())
                        .put("push", RingLog.last(MainActivity.this))
                        .put("mic", checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0)
                        .put("camera", checkSelfPermission(Manifest.permission.CAMERA) == 0).toString();
            } catch (Exception e) { return "{}"; }
        }
        @JavascriptInterface public void openFix(String kind) {
            runOnUiThread(() -> {
                try {
                    Intent i;
                    switch (kind) {
                        case "notifications": i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()); break;
                        case "fullScreen": i = Build.VERSION.SDK_INT >= 34 ? new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName()))
                                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())); break;
                        case "battery": i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())); break;
                        case "mic": case "camera": requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}, REQ_NOTIF); return;
                        default: i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                    }
                    startActivity(i);
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                }
            });
        }
        @JavascriptInterface public void openAppSettings() { openFix("app"); }

        // files
        @JavascriptInterface public void saveBase64Pdf(String b64, String name) { saveFile(b64, name, "application/pdf"); }
        @JavascriptInterface public void saveBackupFile(String b64, String name) { saveFile(b64, name, "application/octet-stream"); }
        @JavascriptInterface public void saveFile(String b64, String name, String mime) {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            new Thread(() -> {
                try {
                    Uri u = saveToDownloads(bytes, name, mime);
                    runOnUiThread(() -> {
                        jsToast("تم الحفظ في التنزيلات › دفتر الحسابات");
                        if (!mime.startsWith("image/") && !mime.equals("application/octet-stream")) {   // documents from the chat open too; the page passes only the types it knows
                            try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { }
                        }
                    });
                } catch (Exception e) { runOnUiThread(() -> jsToast("تعذّر حفظ الملف")); }
            }).start();
        }
        @JavascriptInterface public void shareFile(String b64, String name, String mime, String phone, boolean whatsapp) {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            runOnUiThread(() -> { try { MainActivity.this.shareFile(bytes, name, mime, phone, whatsapp); } catch (Exception e) { jsToast("تعذّرت المشاركة"); } });
        }
        @JavascriptInterface public String takePicked() { return MainActivity.this.takePicked(); }
        @JavascriptInterface public void pdfPages(String b64, int max, String cb) {
            new Thread(() -> {
                String out = "null";
                try { out = drawPdf(Base64.decode(b64, Base64.DEFAULT), Math.max(1, Math.min(12, max))).toString(); } catch (Exception | OutOfMemoryError ignored) { }   // damaged or locked with a password
                String r = out; runOnUiThread(() -> js(cb + "(" + r + ")"));
            }).start();
        }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "مشاركة")));
        }
        @JavascriptInterface public void openUrl(String url) {
            runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { jsToast("تعذّر فتح الرابط"); } });
        }
        @JavascriptInterface public void pickBackupFile() {
            runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_BACKUP));
        }
        @JavascriptInterface public void print(String html, String title) {
            runOnUiThread(() -> {
                WebView v = new WebView(MainActivity.this);
                v.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView w, String u) {
                        getSystemService(PrintManager.class).print(title, w.createPrintDocumentAdapter(title),
                                new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
                    }
                });
                v.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
                printView = v;
            });
        }

        // Google Drive backup
        @JavascriptInterface public void driveSetup() {
            runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "دفتر-الحسابات.ledger"), REQ_DRIVE));
        }
        @JavascriptInterface public void driveOff() { BackupWorker.prefs(MainActivity.this).edit().clear().apply(); BackupWorker.schedule(MainActivity.this, false); }
        @JavascriptInterface public String driveStatus() {
            SharedPreferences p = BackupWorker.prefs(MainActivity.this);
            try {
                String u = p.getString("uri", null);
                String where = "";
                if (u != null) { Uri x = Uri.parse(u); where = x.getAuthority() != null && x.getAuthority().contains("google") ? "Google Drive" : String.valueOf(x.getAuthority()); }
                return new JSONObject().put("set", u != null).put("where", where).put("lastOk", p.getLong("lastOk", 0)).put("lastError", p.getString("lastError", "")).toString();
            } catch (Exception e) { return "{}"; }
        }
        @JavascriptInterface public void driveBackupNow(String text, String cb) {
            new Thread(() -> { String err = BackupWorker.write(MainActivity.this, text); runOnUiThread(() -> js(cb + "(" + (err == null ? "null" : JSONObject.quote(err)) + ")")); }).start();
        }

        // biometric
        @JavascriptInterface public boolean hasBiometric() { return bio.contains("user") && bio.contains("pass"); }
        @JavascriptInterface public void enableBiometric(String user, String pass) {
            try { bio.edit().putString("user", user).putString("pass", Session.encrypt(pass)).apply(); jsToast("تم تفعيل الدخول بالبصمة"); }
            catch (Exception e) { jsToast("تعذّر تفعيل البصمة"); }
        }
        @JavascriptInterface public void disableBiometric() { bio.edit().clear().apply(); }
        @JavascriptInterface public void unlockByPhone() { runOnUiThread(MainActivity.this::authenticateByPhone); }
        @JavascriptInterface public void authenticateBiometric() { runOnUiThread(MainActivity.this::authenticate); }

        // app
        @JavascriptInterface public String appInfo() {
            try { return new JSONObject().put("variant", getString(R.string.variant)).put("version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName).toString(); }
            catch (Exception e) { return "{}"; }
        }
    }
}
