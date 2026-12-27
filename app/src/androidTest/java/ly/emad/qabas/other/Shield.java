package ly.emad.qabas.other;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.util.Log;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import java.io.*;

/** An app that forbids pictures of itself and shows a QR code, in every way apps are known to put one on the screen. What the code says is invented, and comes in as the bare squares ("m") so that nothing but this page's own drawing holds the picture. */
public class Shield extends Activity {
    String k, say, m; int n; float d; Bitmap code; android.app.assist.AssistContent given;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); d = getResources().getDisplayMetrics().density; Intent i = getIntent(); k = i.getStringExtra("k"); say = i.getStringExtra("say"); m = i.getStringExtra("m"); n = (int) Math.round(Math.sqrt(m.length())); if (!k.contains("open")) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); setRequestedOrientation(1); code = draw(10); page(); }
    /** Only what really stands on the screen counts as drawn. */
    private boolean said; @Override public void onWindowFocusChanged(boolean y) { super.onWindowFocusChanged(y); if (!y || said) return; said = true; View v = getWindow().getDecorView(); v.getViewTreeObserver().registerFrameCommitCallback(() -> v.postDelayed(() -> Log.i("OTHERAPP", "DRAWN"), 500)); v.invalidate(); }
    Bitmap draw(int s) { Bitmap b = Bitmap.createBitmap((n + 8) * s, (n + 8) * s, Bitmap.Config.ARGB_8888); paint(new Canvas(b), s); return b; }
    void paint(Canvas c, float s) { boolean dark = is("dark"); c.drawColor(dark ? 0xFF10131F : -1); Paint p = new Paint(); p.setColor(dark ? 0xFFF2F4FF : 0xFF000000); for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (m.charAt(y * n + x) == '1') c.drawRect((x + 4) * s, (y + 4) * s, (x + 5) * s, (y + 5) * s, p); }
    boolean is(String s) { for (String x : k.split(",")) if (x.equals(s)) return true; return false; }
    void page() {
        if (is("webimg") || is("webcanvas") || is("websvg") || is("weblink") || is("webalt")) { WebView w = new WebView(this); w.getSettings().setJavaScriptEnabled(true); if (is("sens") && Build.VERSION.SDK_INT >= 34) w.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES); setContentView(w); ByteArrayOutputStream o = new ByteArrayOutputStream(); code.compress(Bitmap.CompressFormat.PNG, 100, o); String s = "<html dir=rtl><meta name=viewport content='width=device-width'><body style='padding:90px 24px;font-size:19px'><p>امسح الرمز للدفع</p>";
            if (is("webimg") || is("webalt")) s += "<img width=280 height=280 alt=\"" + (is("webalt") ? say : "رمز الدفع") + "\" src='data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP) + "'>";
            else if (is("weblink")) s += "<a href=\"" + say + "\"><img width=280 height=280 alt='رمز الدفع' src='data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP) + "'></a>";
            else if (is("webcanvas")) s += "<canvas id=q role=img aria-label='رمز الدفع' width=" + (n + 8) * 6 + " height=" + (n + 8) * 6 + "></canvas><script>var m='" + m + "',n=" + n + ",c=document.getElementById('q').getContext('2d');c.fillStyle='#fff';c.fillRect(0,0,9999,9999);c.fillStyle='#000';for(var i=0;i<m.length;i++)if(m[i]=='1')c.fillRect((i%n+4)*6,(Math.floor(i/n)+4)*6,6,6)</script>";
            else { StringBuilder v = new StringBuilder("<svg role=img aria-label='رمز الدفع' width=280 height=280 viewBox='0 0 " + (n + 8) + " " + (n + 8) + "'><path d='"); for (int i = 0; i < m.length(); i++) if (m.charAt(i) == '1') v.append("M").append(i % n + 4).append(" ").append(i / n + 4).append("h1v1h-1z"); s += v.append("'/></svg>"); }
            w.loadDataWithBaseURL("https://example.com/", s + "</body></html>", "text/html", "utf-8", null); return; }
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(24), dp(80), dp(24), dp(24)); l.setBackgroundColor(-1); setContentView(l); word(l, "امسح الرمز للدفع");
        View q; if (is("canvas")) q = new View(this) { @Override protected void onDraw(Canvas c) { paint(c, getWidth() / (n + 8f)); } }; else { ImageView v = new ImageView(this); v.setImageBitmap(code); v.setScaleType(ImageView.ScaleType.FIT_XY); q = v; }
        if (is("desc")) q.setContentDescription(say); else if (is("label")) q.setContentDescription("رمز الدفع");
        if (is("sens") && Build.VERSION.SDK_INT >= 34) l.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        if (is("small")) { l.addView(q, dp(96), dp(96)); return; }
        if (is("two")) { l.addView(q, dp(150), dp(150)); m = getIntent().getStringExtra("m2"); n = (int) Math.round(Math.sqrt(m.length())); ImageView v = new ImageView(this); v.setImageBitmap(draw(10)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(150), dp(150)); p.topMargin = dp(60); l.addView(v, p); return; }
        l.addView(q, dp(280), dp(280)); if (is("text")) word(l, say);
        if (is("copy")) key(l, "نسخ", () -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("", say)));
        if (is("copyimg")) key(l, "نسخ الرمز", () -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newUri(getContentResolver(), "", file("code.png"))));
        if (is("sendimg")) key(l, "مشاركة الرمز", () -> send("image/png", file("code.png"), null)); if (is("sendtext")) key(l, "مشاركة", () -> send("text/plain", null, say)); if (is("sendpdf")) key(l, "تصدير", () -> send("application/pdf", file("code.pdf"), null)); }
    /** What an app may tell the phone's assistant about its page, in the call Android made for that. */
    @Override public void onProvideAssistContent(android.app.assist.AssistContent c) { super.onProvideAssistContent(c); Log.i("OTHERAPP", "ASSIST asked"); if (is("assist")) { try { c.setStructuredData(new org.json.JSONObject().put("@type", "PayAction").put("identifier", say).toString()); } catch (Exception e) { throw new RuntimeException(e); } c.setClipData(ClipData.newUri(getContentResolver(), "", file("code.png"))); } }
    void send(String t, Uri u, String s) { Intent i = new Intent(Intent.ACTION_SEND).setType(t).setPackage("ly.emad.qabas"); if (u != null) { i.putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(ClipData.newRawUri("", u)); } if (s != null) i.putExtra(Intent.EXTRA_TEXT, s); startActivity(i); }
    Uri file(String f) { File p = new File(getCacheDir(), f); try (FileOutputStream o = new FileOutputStream(p)) { if (f.endsWith("png")) code.compress(Bitmap.CompressFormat.PNG, 100, o); else { PdfDocument x = new PdfDocument(); PdfDocument.Page g = x.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create()); Canvas c = g.getCanvas(); Paint t = new Paint(1); t.setTextSize(20); t.setTextAlign(Paint.Align.RIGHT); c.drawText("إيصال الدفع", 540, 70, t); c.translate(200, 120); c.scale(200f / (n + 8), 200f / (n + 8)); Paint q = new Paint(); for (int i = 0; i < m.length(); i++) if (m.charAt(i) == '1') c.drawRect(i % n + 4, i / n + 4, i % n + 5, i / n + 5, q); x.finishPage(g); x.writeTo(o); x.close(); } } catch (Exception e) { throw new RuntimeException(e); } return Uri.parse("content://ly.emad.qabas.test.papers/" + f); }
    void word(LinearLayout l, String s) { TextView v = new TextView(this); v.setText(s); v.setTextSize(17); v.setTextColor(0xFF1F2A6B); l.addView(v, -1, -2); }
    void key(LinearLayout l, String s, Runnable r) { Button b = new Button(this); b.setText(s); b.setOnClickListener(v -> { r.run(); Log.i("OTHERAPP", "PRESSED"); }); l.addView(b, -1, dp(56)); }
    int dp(float v) { return Math.round(v * d); }

    /** Hands out the files it shares, and no others. */
    public static class Papers extends ContentProvider { public boolean onCreate() { return true; } public String getType(Uri u) { return u.getPath().endsWith("pdf") ? "application/pdf" : "image/png"; } public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException { return ParcelFileDescriptor.open(new File(getContext().getCacheDir(), new File(u.getPath()).getName()), ParcelFileDescriptor.MODE_READ_ONLY); } public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; } public Uri insert(Uri u, ContentValues v) { return null; } public int delete(Uri u, String s, String[] a) { return 0; } public int update(Uri u, ContentValues v, String s, String[] a) { return 0; } }
}
