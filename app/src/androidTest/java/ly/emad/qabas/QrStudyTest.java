package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The study: a QR code on a screen that forbids pictures of itself. Each way that Android itself offers is tried on a page of another app, and what comes out is held against what the page was given. Nothing is guessed or drawn anew: a way counts only when the very same bytes come out. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class QrStudyTest {
    /** Invented: the shape of a payment code, with Arabic in it. */
    static final String SAY = "00020101021226380012ly.example.pay0118990912345678001234520454115303434540512.505802LY5913متجر الزيتونة6008Benghazi62140510INV-2027016304A1B2", LINK = "https://pay.example.com/i/7F3K9Q?amount=12.50&ref=INV-202701";
    static final StringBuilder table = new StringBuilder();
    @BeforeClass public static void up() { own(); hear(true); }
    @AfterClass public static void end() throws Exception { hear(false); try (FileWriter w = new FileWriter(new File(OUT, "qr-" + API + ".tsv"))) { w.write(table.toString()); } }
    @After public void down() { shut(); sh("input keyevent 3"); nap(500); }
    static String grid(String s) { try { Map<EncodeHintType, Object> h = new HashMap<>(); h.put(EncodeHintType.CHARACTER_SET, "UTF-8"); h.put(EncodeHintType.MARGIN, 0); BitMatrix m = new QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, 0, 0, h); StringBuilder b = new StringBuilder(); for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) b.append(m.get(x, y) ? '1' : '0'); return b.toString(); } catch (Exception e) { throw new RuntimeException(e); } }
    static String page = "";
    static void open(String k, String say) { open(k, say, null); }
    static void open(String k, String say, String two) { page = k; sh("logcat -c"); C.startActivity(new Intent().setClassName(ME + ".test", ME + ".other.Shield").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("k", k).putExtra("say", say).putExtra("m", grid(say)).putExtra("m2", two == null ? null : grid(two))); must("the page " + k, 25000, () -> top().contains("other.Shield") && sh("logcat -d -s OTHERAPP:I -v raw").contains("DRAWN")); nap(900); }
    static void row(String way, String want, String got, String how) { String r = got == null ? "NOTHING" : got.equals(want) ? "SAME" : "OTHER"; table.append(API).append('\t').append(page).append('\t').append(way).append('\t').append(r).append('\t').append(how).append('\n'); log("QR " + API + " | " + page + " | " + way + " | " + r + " | " + how + (r.equals("OTHER") ? " | got " + got.substring(0, Math.min(80, got.length())) : "")); }
    /** Read by the decoder, and kept as a file for one that has nothing to do with this app. */
    static String read(Bitmap b, String name) { if (b == null) return null; b = b.copy(Bitmap.Config.ARGB_8888, false); keep("way-" + name, b); int w = b.getWidth(), h = b.getHeight(); int[] p = new int[w * h]; b.getPixels(p, 0, w, 0, 0, w, h); List<Qr.Code> l = Qr.INSTANCE.find(p, w, h); return l.isEmpty() ? null : l.get(0).getText(); }

    static List<AccessibilityNodeInfo> nodes() { List<AccessibilityNodeInfo> o = new ArrayList<>(); for (AccessibilityWindowInfo w : Hear.Companion.getMe().getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r != null && (ME + ".test").contentEquals(String.valueOf(r.getPackageName()))) add(r, o); } return o; }
    static void add(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> o) { o.add(n); for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo k = n.getChild(i); if (k != null) add(k, o); } }
    /** All that the page's pieces say of themselves, for the notes. */
    static void dump() { for (AccessibilityNodeInfo n : nodes()) log("NODE " + page + " " + n.getClassName() + " text=" + cut(n.getText()) + " desc=" + cut(n.getContentDescription()) + " extras=" + n.getExtras().keySet() + " more=" + n.getAvailableExtraData() + " id=" + n.getViewIdResourceName()); }
    static String cut(CharSequence s) { return s == null ? "null" : s.length() > 60 ? s.subSequence(0, 60) + "…" : s.toString(); }
    /** The words of the page, and among them the code's own. */
    static void words(String want) { until(4000, () -> { for (AccessibilityNodeInfo n : nodes()) for (CharSequence s : new CharSequence[]{n.getText(), n.getContentDescription()}) if (s != null && s.toString().contains(want)) return true; return false; }); String got = null, how = "";
        for (AccessibilityNodeInfo n : nodes()) { for (CharSequence s : new CharSequence[]{n.getText(), n.getContentDescription()}) if (s != null && s.toString().equals(want)) { got = want; how = (s == n.getText() ? "text of " : "description of ") + n.getClassName(); }
            for (String x : n.getExtras().keySet()) { Object v = n.getExtras().get(x); if (v instanceof CharSequence && v.toString().equals(want) && got == null) { got = want; how = "extra " + x; } } }
        dump(); row("words", want, got, got == null ? nodes().size() + " pieces, none says it" : how); }
    /** The picture itself, as a browser engine hands it to accessibility services that ask for it. */
    static void piece(String want) { String got = null; String how = "no piece offers its picture"; for (int k = 0; k < 24 && got == null; k++) { for (AccessibilityNodeInfo n : nodes()) { if (!n.getAvailableExtraData().contains("AccessibilityNodeInfo.requestImageData") && n.getExtras().getByteArray("AccessibilityNodeInfo.imageData") == null) continue; Bundle b = new Bundle(); boolean y = n.refreshWithExtraData("AccessibilityNodeInfo.requestImageData", b); byte[] d = n.getExtras().getByteArray("AccessibilityNodeInfo.imageData"); how = "offered, answer " + y + ", " + (d == null ? "no bytes" : d.length + " bytes") + " after " + k; if (d != null && d.length > 0) { Bitmap p = BitmapFactory.decodeByteArray(d, 0, d.length); how += p == null ? ", no picture" : ", " + p.getWidth() + "x" + p.getHeight(); got = read(p, page.replace(',', '-') + "-piece"); if (got == null) how += ", not readable"; break; } } nap(250); }
        row("piece", want, got, how); }

    /** The same page without the ban: shows that the page's code is good and that the decoder reads it off the screen. */
    @Test public void a_open() { open("img,open", SAY); String[] g = {null}; until(12000, () -> (g[0] = read(U.takeScreenshot(), "open-screen")) != null); String got = g[0]; row("screen", SAY, got, "no ban"); assertEquals(SAY, got); }
    @Test public void b_screen() { open("img", SAY); Bitmap b = U.takeScreenshot(); row("screen", SAY, read(b, "banned-screen"), b == null ? "no picture" : Scene.Companion.dark(b) ? "black" : "a picture"); icon(); must("the notice or the page", 15000, () -> !notice().isEmpty() || board() != null); shot("qr-banned"); log("app says " + notice()); }
    @Test public void c_plain() { open("img", SAY); words(SAY); piece(SAY); }
    @Test public void c_label() { open("label", SAY); words(SAY); }
    @Test public void c_described() { open("desc", SAY); words(SAY); }
    @Test public void c_beside() { open("text", SAY); words(SAY); }
    @Test public void c_canvas() { open("canvas", SAY); words(SAY); piece(SAY); }
    @Test public void c_kept() { Assume.assumeTrue(API >= 34); open("desc,text,sens", SAY); words(SAY); }
    @Test public void d_webPicture() { open("webimg", SAY); words(SAY); piece(SAY); }
    @Test public void d_webAlt() { open("webalt", SAY); words(SAY); }
    @Test public void d_webCanvas() { open("webcanvas", SAY); words(SAY); piece(SAY); }
    /** A page whose app keeps it from other apps: the engine's picture is kept too, and that is right. */
    @Test public void d_webKept() { Assume.assumeTrue(API >= 34); open("webimg,sens", SAY); words(SAY); piece(SAY); }
    @Test public void d_webSvg() { open("websvg", SAY); words(SAY); piece(SAY); }
    @Test public void d_webLink() { open("weblink", LINK); words(LINK); piece(LINK); }

    static void pressThere(String s) { must("pressed " + s, 12000, () -> { for (AccessibilityNodeInfo n : nodes()) if (s.contentEquals(String.valueOf(n.getText())) && n.isClickable()) { Rect r = new Rect(); n.getBoundsInScreen(r); sh("input tap " + r.centerX() + " " + r.centerY()); return true; } return false; }); nap(700); }
    static ClipData clipHere() { C.startActivity(new Intent(C, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); must("in front", 10000, () -> ui(() -> Main.Companion.getLive() != null && Main.Companion.getLive().hasWindowFocus())); nap(400); return ui(() -> C.getSystemService(ClipboardManager.class).getPrimaryClip()); }
    static Bitmap from(Uri u) throws Exception { try (InputStream i = C.getContentResolver().openInputStream(u)) { return BitmapFactory.decodeStream(i); } }
    @Test public void e_copiedWords() { open("img,copy", SAY); pressThere("نسخ"); ClipData c = clipHere(); row("copy", SAY, c == null || c.getItemAt(0).getText() == null ? null : c.getItemAt(0).getText().toString(), "the app's own copy button, words"); }
    @Test public void e_copiedPicture() throws Exception { open("img,copyimg", SAY); pressThere("نسخ الرمز"); ClipData c = clipHere(); Uri u = c == null ? null : c.getItemAt(0).getUri(); row("copy", SAY, u == null ? null : read(from(u), "copied"), "the app's own copy button, picture"); }
    @Test public void f_sharedPicture() { open("img,sendimg", SAY); pressThere("مشاركة الرمز"); frozen(); String got = read(shown(), "shared"); row("share", SAY, got, "the app's own share button, picture"); must("the code is named", 15000, () -> ui(() -> board0().getScene().getCodes().size()) == 1); shot("qr-shared"); }
    @Test public void f_sharedWords() { open("img,sendtext", LINK); pressThere("مشاركة"); frozen(); StringBuilder b = new StringBuilder(); ui(() -> { for (Box r : board0().getScene().getRows()) b.append(' '); return 0; }); String all = ui(() -> { StringBuilder s = new StringBuilder(); for (List<Match.Word> l : board0().getScene().known()) for (Match.Word w : l) s.append(w.getText()); return s.toString(); }); row("share", LINK, all, "the app's own share button, words"); shot("qr-shared-words"); }
    @Test public void f_sharedPaper() { open("img,sendpdf", SAY); pressThere("تصدير"); frozen(); String got = read(shown(), "paper"); row("share", SAY, got, "the app's own export, PDF"); shot("qr-paper"); }
    @Test public void g_toldToTheAssistant() throws Exception { told("icon"); }
    /** The same, called by the phone's own side key: there Android 17 asks the app as well. */
    @Test public void g_toldBySideKey() throws Exception { told("side key"); }
    private static void told(String by) throws Exception { open("img,assist", SAY); Sess.Companion.setHanded(null); if (by.equals("icon")) icon(); else sh("input keyevent 219"); until(9000, () -> Sess.Companion.getHanded() != null && Sess.Companion.getHanded().getStructuredData() != null); android.app.assist.AssistContent c = Sess.Companion.getHanded(); String j = c == null ? null : c.getStructuredData(); row("assist", SAY, j == null ? null : new org.json.JSONObject(j).getString("identifier"), by + ": words the app gives the assistant; asked=" + sh("logcat -d -s OTHERAPP:I -v raw").contains("ASSIST asked")); ClipData k = c == null ? null : c.getClipData(); String got = null, how = by + ": picture the app gives the assistant"; if (k != null && k.getItemAt(0).getUri() != null) try { got = read(from(k.getItemAt(0).getUri()), "assist"); } catch (Exception e) { how += ", " + e.getClass().getSimpleName(); } row("assist", SAY, got, how); }
}
