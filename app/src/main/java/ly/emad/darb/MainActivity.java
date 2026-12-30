package ly.emad.darb;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.print.*;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/** One window. The screens are the approved design, drawn from files inside the app; the page never opens anything from the internet. */
public final class MainActivity extends Activity implements Link.Eye {
    static final String HOME = "https://app.darb.invalid/"; WebView web; private FrameLayout root; private ValueCallback<Uri[]> pick; private Runnable after; private boolean ready; private String ins = ""; private WebView paper; private byte[] hold;
    private final Handler h = new Handler(Looper.getMainLooper()); private static final Map<String, String> MT = Map.of("html", "text/html", "js", "text/javascript", "css", "text/css", "json", "application/json", "woff2", "font/woff2");

    @Override protected void onCreate(Bundle b) {
        super.onCreate(null); now = this; Notes.channels(this); Call.channels(this); setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC); root = new FrameLayout(this); root.setBackgroundColor(0xff5b1230); setContentView(root); Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false); else root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) { w.setNavigationBarContrastEnforced(false); w.setStatusBarContrastEnforced(false); }
        root.setOnApplyWindowInsetsListener((v, i) -> { int t, n, k; if (Build.VERSION.SDK_INT >= 30) { Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()); t = s.top; n = s.bottom; k = i.getInsets(WindowInsets.Type.ime()).bottom; } else { t = i.getSystemWindowInsetTop(); n = i.getSystemWindowInsetBottom(); k = n > 200 * getResources().getDisplayMetrics().density ? n : 0; } root.setPadding(0, 0, 0, k); ins = "onInsets(" + t + "," + (k > 0 ? 0 : n) + "," + Math.max(1, root.getWidth()) + "," + k + ")"; js(ins); return i; });
        root.addOnLayoutChangeListener((v, l, t, r, bt, a, c, d, e) -> { if (r - l != d - a) root.requestApplyInsets(); });
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back); Link.get(this).eye = this; Where.to = l -> at(l); side(getIntent()); called(getIntent()); given(getIntent()); page();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"}) private void page() {
        try { web = new WebView(this); } catch (RuntimeException x) { old(); return; }
        ready = false; root.removeAllViews(); web.setBackgroundColor(0xff5b1230); web.setOverScrollMode(View.OVER_SCROLL_NEVER); web.setVerticalScrollBarEnabled(false); web.setHorizontalScrollBarEnabled(false); root.addView(web, new FrameLayout.LayoutParams(-1, -1)); WebSettings s = web.getSettings();
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);   // only in the test build
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true); s.setTextZoom(100); s.setMediaPlaybackRequiresUserGesture(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setSupportZoom(false); s.setGeolocationEnabled(false);
        web.addJavascriptInterface(new Bridge(), "Darb"); web.setHapticFeedbackEnabled(false); web.setOnLongClickListener(v -> { WebView.HitTestResult r = web.getHitTestResult(); return r.getType() != WebView.HitTestResult.EDIT_TEXT_TYPE; });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl(); if ("data".equals(u.getScheme()) || "blob".equals(u.getScheme())) return null; String p = u.getPath() == null ? "" : u.getPath().substring(Math.min(1, u.getPath().length()));
                if (HOME.contains("//" + u.getHost() + "/") && !p.contains("..")) try { if (p.isEmpty()) p = "index.html"; String t = MT.get(p.substring(p.lastIndexOf('.') + 1)); return new WebResourceResponse(t == null ? "application/octet-stream" : t, "utf-8", 200, "OK", Map.of("Cache-Control", "no-cache"), getAssets().open("www/" + p)); } catch (IOException ignored) { }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", Map.of(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().toString().startsWith(HOME); }
            @Override public void onPageFinished(WebView v, String u) { js(ins); }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { root.removeAllViews(); v.destroy(); web = null; h.post(MainActivity.this::page); return true; }
        });
        web.setWebChromeClient(new WebChromeClient() {
            // the microphone alone, for our own page alone, and only while a call asks for it
            @Override public void onPermissionRequest(PermissionRequest r) { h.post(() -> { if (!HOME.startsWith(String.valueOf(r.getOrigin())) || !Arrays.equals(r.getResources(), new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE})) { r.deny(); return; } if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { r.grant(r.getResources()); return; } if (mic != null) mic.deny(); mic = r; requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 9); }); }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> f, FileChooserParams p) { if (pick != null) pick.onReceiveValue(null); pick = f; try { startActivityForResult(docs(p) ? new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", Files.PDF}).addCategory(Intent.CATEGORY_OPENABLE) : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 5); } catch (ActivityNotFoundException x) { pick = null; return false; } return true; }
        });
        web.loadUrl(HOME); h.removeCallbacks(late); h.postDelayed(late, 25_000);
    }

    private static boolean docs(WebChromeClient.FileChooserParams p) { for (String t : p.getAcceptTypes()) if (t.contains("pdf")) return true; return false; }

    private final Runnable late = () -> { if (!ready && Link.get(this).seen) old(); };
    private void old() { if (isFinishing()) return; new AlertDialog.Builder(this).setTitle("تعذّر فتح التطبيق").setMessage("حدّث «Android System WebView» و«Chrome» من المتجر، ثم افتح دَرب من جديد.").setPositiveButton("حسنًا", (d, i) -> finish()).setCancelable(false).show(); }

    private void js(String s) { if (web != null && !s.isEmpty()) web.evaluateJavascript("try{" + s + "}catch(e){}", null); }
    private void at(android.location.Location l) { js("onLoc(" + l.getLatitude() + "," + l.getLongitude() + "," + (l.hasBearing() ? Math.round(l.getBearing()) : "null") + "," + (l.hasAccuracy() ? Math.round(l.getAccuracy()) : 0) + "," + Where.fake(this, l) + ")"); }
    @Override public void up(boolean u) { js("onLink(" + u + ")"); }
    @Override public void wire(String m) { js("onWire(" + JSONObject.quote(m) + ")"); }

    private void back() { if (web == null) { finish(); return; } web.evaluateJavascript("!!(window.onBack&&onBack())", v -> { if (!"true".equals(v)) moveTaskToBack(true); }); }
    @Override public void onBackPressed() { back(); }
    private String side = "";
    private void side(Intent i) { String s = i == null ? null : i.getStringExtra("side"); if (s == null || !s.matches("[rdm]")) return; i.removeExtra("side"); side = s; if (ready) { js("onSide('" + side + "')"); side = ""; } }
    static volatile MainActivity now; private String act = ""; private PermissionRequest mic;
    /** opened by a call: over the lock screen for as long as the call lasts, and no longer */
    private void called(Intent i) { String s = i == null ? null : i.getStringExtra("call"); if (s == null) return; i.removeExtra("call"); if (Call.id.isEmpty()) return; lock(true); if ("yes".equals(s)) { act = s; if (ready) { js("onCallAct('yes')"); act = ""; } } }
    void lock(boolean b) { if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(b); setTurnScreenOn(b); } else if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON); }
    /** true when the screens are alive and will do it themselves */
    boolean calls(String k) { if (web == null || !ready || isDestroyed()) return false; js("onCallAct('" + k + "')"); return true; }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); side(i); called(i); given(i); }

    /** a transfer notice he shared from his bank's app: read once, kept in memory only, and the screens ask which request it is for */
    private volatile String inb = "";
    private void given(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction()) || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return; Uri u; try { u = i.getParcelableExtra(Intent.EXTRA_STREAM); } catch (RuntimeException x) { return; } i.setAction(Intent.ACTION_MAIN); i.removeExtra(Intent.EXTRA_STREAM); if (u == null || !"content".equals(u.getScheme()) || (getPackageName() + ".files").equals(u.getAuthority())) return;
        new Thread(() -> { String s = ""; try (InputStream in = getContentResolver().openInputStream(u)) { byte[] b = read(in); if (b != null) s = "data:" + (b.length > 4 && b[0] == '%' && b[1] == 'P' ? Files.PDF : "image/jpeg") + ";base64," + android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); } catch (IOException | RuntimeException ignored) { } inb = s.isEmpty() ? "bad" : s; h.post(() -> { if (ready) js("onInbox()"); }); }).start();
    }
    private static byte[] read(InputStream in) throws IOException { if (in == null) return null; ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] k = new byte[65536]; for (int n; (n = in.read(k)) > 0; ) { o.write(k, 0, n); if (o.size() > 12_000_000) return null; } return o.size() == 0 ? null : o.toByteArray(); }
    @Override protected void onStart() { super.onStart(); if (!Call.id.isEmpty()) getSystemService(NotificationManager.class).cancel(Call.NOTE); if (web != null) web.onResume(); Link l = Link.get(this); l.state(true, l.work); Notes.clear(this); }
    @Override protected void onPause() { super.onPause(); js("onAway()"); }
    @Override protected void onStop() { super.onStop(); Link l = Link.get(this); if (l.eye == this) l.state(false, l.work); /* a window that closes after its successor has opened must not cut the line of the new one */ if (!l.work && web != null) web.onPause(); }
    @Override protected void onDestroy() { super.onDestroy(); if (now == this) { now = null; Call.voice(this, false, false); } h.removeCallbacksAndMessages(null); Link l = Link.get(this); if (l.eye == this) { l.eye = null; Where.to = null; } if (!l.work) Where.set(this, 0); if (web != null) { root.removeAllViews(); web.destroy(); web = null; } }
    @Override protected void onActivityResult(int q, int r, Intent d) { if (q == 5 && pick != null) { pick.onReceiveValue(r == RESULT_OK && d != null && d.getData() != null ? new Uri[]{d.getData()} : null); pick = null; } if (q == 6 && hold != null) { boolean ok = false; if (r == RESULT_OK && d != null && d.getData() != null) try (OutputStream o = getContentResolver().openOutputStream(d.getData())) { o.write(hold); ok = true; } catch (IOException | RuntimeException ignored) { } hold = null; if (ok || r == RESULT_OK) js("onSaved(" + ok + ",'في المكان الذي اخترته')"); } }
    @Override public void onRequestPermissionsResult(int q, String[] p, int[] g) { if (q == 7) { if (Where.may(this)) { if (after != null) after.run(); } else js("onPerm('loc',false)"); after = null; } if (q == 9 && mic != null) { PermissionRequest m = mic; mic = null; if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) m.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE}); else m.deny(); } }

    private void go(Intent i) { try { startActivity(i); } catch (RuntimeException ignored) { } }

    /** everything the screens may ask of the phone */
    final class Bridge {
        private void ui(Runnable r) { h.post(() -> { if (!isDestroyed()) r.run(); }); }
        @JavascriptInterface public void link(String u, String t) { ui(() -> Link.get(MainActivity.this).set(u, t)); }
        @JavascriptInterface public void wire(String s) { ui(() -> { if (!Link.get(MainActivity.this).send(s)) js("onLink(false)"); }); }
        @JavascriptInterface public String get(String k) { return Keep.get(MainActivity.this).read(k); }
        @JavascriptInterface public void put(String k, String v) { Keep.get(MainActivity.this).write(k, v); }
        @JavascriptInterface public void work(int m) { ui(() -> Work.mode(MainActivity.this, m)); }
        @JavascriptInterface public void gps(int m) { ui(() -> Where.set(MainActivity.this, m)); }
        @JavascriptInterface public void where() { ui(() -> { Runnable f = () -> Where.once(MainActivity.this, l -> { if (l == null) js("onPerm('loc',false)"); else at(l); }); if (Where.may(MainActivity.this)) f.run(); else { after = f; requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 7); } }); }
        @JavascriptInterface public void askNotes() { ui(() -> { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && after == null) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8); }); }
        @JavascriptInterface public void share(String s) { ui(() -> go(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null))); }
        @JavascriptInterface public void dial(String n) { ui(() -> { if (n != null && n.matches("\\+?[0-9]{6,15}")) go(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n))); }); }
        @JavascriptInterface public void nav(double a, double b, String t) { ui(() -> { String q = String.format(Locale.US, "%.6f,%.6f", a, b); go(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + q + "?q=" + q + "(" + Uri.encode(t) + ")"))); }); }
        /** WhatsApp, or WhatsApp Business, with the words ready; the phone itself asks which when there are two. He presses send there. */
        @JavascriptInterface public void wa(String n, String t) { ui(() -> { if (n == null || !n.matches("[0-9]{8,15}")) return; try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=" + n + "&text=" + Uri.encode(t)))); } catch (RuntimeException x) { js("onWa(false)"); } }); }
        @JavascriptInterface public void copy(String s) { ui(() -> { ClipData c = ClipData.newPlainText("", s); if (Build.VERSION.SDK_INT >= 24) { PersistableBundle b = new PersistableBundle(); b.putBoolean("android.content.extra.IS_SENSITIVE", true); c.getDescription().setExtras(b); } getSystemService(ClipboardManager.class).setPrimaryClip(c); }); }
        @JavascriptInterface public String inbox() { String s = inb; inb = ""; return s; }
        /** only the manager's phone offers دَرب when a bank's app shares a picture */
        @JavascriptInterface public void manager(boolean on) { PackageManager p = getPackageManager(); ComponentName c = new ComponentName(MainActivity.this, "ly.emad.darb.Notice"); int w = on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED; if (p.getComponentEnabledSetting(c) != w) p.setComponentEnabledSetting(c, w, PackageManager.DONT_KILL_APP); }
        /** the first page of a PDF as a picture, so that it can be shown, covered and shrunk like any other */
        @JavascriptInterface public void pdf(String b64) { new Thread(() -> { String s = ""; File f = new File(getCacheDir(), "n.pdf"); try { try (FileOutputStream o = new FileOutputStream(f)) { o.write(android.util.Base64.decode(b64, 0)); }
            try (ParcelFileDescriptor d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(d); android.graphics.pdf.PdfRenderer.Page g = r.openPage(0)) { float k = Math.min(1500f / g.getWidth(), 2000f / g.getHeight()); Bitmap m = Bitmap.createBitmap(Math.max(1, Math.round(g.getWidth() * k)), Math.max(1, Math.round(g.getHeight() * k)), Bitmap.Config.ARGB_8888); m.eraseColor(0xffffffff); g.render(m, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); ByteArrayOutputStream o = new ByteArrayOutputStream(); m.compress(Bitmap.CompressFormat.JPEG, 88, o); m.recycle(); s = "data:image/jpeg;base64," + android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP); } } catch (IOException | RuntimeException | OutOfMemoryError ignored) { } f.delete(); String q = s; h.post(() -> js("onPdf('" + q + "')")); }).start(); }
        @JavascriptInterface public void buzz(int ms) { ui(() -> { Vibrator v = getSystemService(Vibrator.class); if (v != null) v.vibrate(VibrationEffect.createOneShot(Math.max(20, Math.min(ms, 600)), VibrationEffect.DEFAULT_AMPLITUDE)); }); }
        @JavascriptInterface public void mute(boolean m) { getSharedPreferences("darb", 0).edit().putBoolean("mute", m).apply(); }
        @JavascriptInterface public void ready() { ui(() -> { ready = true; js(ins); if (!inb.isEmpty()) js("onInbox()"); if (!side.isEmpty()) { js("onSide('" + side + "')"); side = ""; } if (!act.isEmpty()) { js("onCallAct('" + act + "')"); act = ""; } }); }
        @JavascriptInterface public void ring(String who, String sd, String id) { ui(() -> { Call.ring(MainActivity.this, id == null ? "" : id, who, sd); if (id != null && id.isEmpty() && !Call.on) lock(false); }); }
        @JavascriptInterface public void voice(boolean on, boolean sp) { ui(() -> { Call.voice(MainActivity.this, on, sp); setVolumeControlStream(on ? android.media.AudioManager.STREAM_VOICE_CALL : android.media.AudioManager.STREAM_MUSIC); if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); lock(false); } }); }
        @JavascriptInterface public boolean ear() { return Call.ear(MainActivity.this); }
        @JavascriptInterface public void perms() { ui(() -> go(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))); }
        @JavascriptInterface public void theme(boolean top, boolean low) { ui(() -> {
            root.setBackgroundColor(low ? 0xff1a0f15 : 0xffffffff); if (web != null) web.setBackgroundColor(low ? 0xff1a0f15 : 0xffffffff);
            if (Build.VERSION.SDK_INT >= 30) { WindowInsetsController c = getWindow().getInsetsController(); if (c != null) c.setSystemBarsAppearance((top ? 0 : WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS) | (low ? 0 : WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS), WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS); }
            else root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | (top ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) | (low ? 0 : View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)); }); }
        @JavascriptInterface public void file(String name, String b64, boolean share) { ui(() -> { try { byte[] b = android.util.Base64.decode(b64, 0); if (share) { Uri u = Files.keep(MainActivity.this, name, b); Intent i = new Intent(Intent.ACTION_SEND).setType(Files.type(name)).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(ClipData.newRawUri(name, u)); go(Intent.createChooser(i, null)); } else if (Build.VERSION.SDK_INT >= 29) { Files.save(MainActivity.this, name, b); js("onSaved(true,'مجلد التنزيلات، باسم ' + " + JSONObject.quote(name) + ")"); } else { hold = b; startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(Files.type(name)).putExtra(Intent.EXTRA_TITLE, name), 6); } } catch (IOException | RuntimeException x) { js("onSaved(false,'')"); } }); }
        @JavascriptInterface public void print(String html) { ui(() -> { paper = new WebView(MainActivity.this); paper.setWebViewClient(new WebViewClient() { @Override public void onPageFinished(WebView v, String u) { getSystemService(PrintManager.class).print("دَرب", v.createPrintDocumentAdapter("darb"), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()); } }); paper.loadDataWithBaseURL(null, html, "text/html", "utf-8", null); }); }
    }
}
