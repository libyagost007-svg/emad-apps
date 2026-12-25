package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.view.accessibility.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The way that leaves the phone's assistant alone: a question before each picture. And pictures shared from other apps. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class AskTest {
    @BeforeClass public static void up() { ready(); prefs("ask"); role(false); }
    @After public void down() { shut(); sh("input keyevent 3"); nap(400); }
    static boolean answer(String... words) { AccessibilityServiceInfo s = U.getServiceInfo(); s.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; U.setServiceInfo(s); return until(9000, () -> { for (AccessibilityWindowInfo w : U.getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r == null || String.valueOf(r.getPackageName()).startsWith(ME)) continue; for (String t : words) for (AccessibilityNodeInfo a : r.findAccessibilityNodeInfosByText(t)) if (a.isClickable() && t.equalsIgnoreCase(String.valueOf(a.getText()))) { Rect b = new Rect(); a.getBoundsInScreen(b); sh("input tap " + b.centerX() + " " + b.centerY()); return true; } } return false; }); }

    @Test public void a_yesFreezes() { other("text"); icon(); nap(1500); shot("ask-question"); assertTrue(answer("Start now", "Share screen", "Start")); frozen(); shot("ask-frozen"); Bitmap b = ui(() -> board0().getScene().getShown()); int c = b.getPixel(b.getWidth() / 5, Math.round(148 * D)); assertTrue("the question is not in the picture: " + Integer.toHexString(c), Color.red(c) > 235); stroke("a1"); assertEquals("099123456780012", target()); assertTrue(state(), ui(() -> board0().getSure())); press("نسخ الرقم"); closed(); assertEquals("099123456780012", clip()); assertTrue(top(), top().contains("other.Other")); assertFalse("nothing goes on running", sh("dumpsys activity services " + ME).contains("Shoot")); }
    @Test public void b_noLeavesHisAppAlone() { other("text"); icon(); assertTrue(answer("Cancel")); must("back in his app", 6000, () -> top().contains("other.Other")); assertNull(board()); }
    @Test public void c_protectedStaysProtected() { other("text,secure"); icon(); assertTrue(answer("Start now", "Share screen", "Start")); must("notice", 16000, () -> notice().equals("SHUT")); }
    @Test public void d_sharedPicture() { Bitmap b = Bitmap.createBitmap(1400, 700, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(-1); Paint p = new Paint(1); p.setTypeface(C.getResources().getFont(R.font.tajawal_medium)); p.setTextAlign(Paint.Align.RIGHT); p.setTextSize(64); p.setColor(0xFF22264A); c.drawText("متجر الزيتونة للتوريد", 1300, 200, p); c.drawText("هاتف 0910000123", 1300, 340, p); c.drawText("الحساب 099123456780012", 1300, 480, p);
        Uri u = Out.INSTANCE.temp(C, b); C.startActivity(new Intent(Intent.ACTION_SEND).setClass(C, Ask.class).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION)); frozen(); nap(500); java.util.List<Box> r = ui(() -> board0().getScene().getRows()); assertTrue("lines " + r.size(), r.size() >= 3); PointF a = ui(() -> board0().getIce().onScreen(1300, 320)), e = ui(() -> board0().getIce().onScreen(760, 322)); draw(350, a.x + 5 * D, a.y, e.x - 5 * D, e.y); done(); assertEquals("0910000123", target()); PointF a2 = ui(() -> board0().getIce().onScreen(1300, 320)); assertEquals("the picture stays where it was", a.y, a2.y, 1f); nap(1200); shot("ask-shared"); fits("shared"); }
    @Test public void e_brokenPicture() throws Exception { java.io.File f = new java.io.File(C.getCacheDir(), "pics/bad.png"); f.getParentFile().mkdirs(); try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write("not a picture".getBytes()); } C.startActivity(new Intent(Intent.ACTION_SEND).setClass(C, Ask.class).setType("image/png").putExtra(Intent.EXTRA_STREAM, Uri.parse("content://ly.emad.qabas.pics/bad.png")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); nap(3000); must("closed quietly", 6000, () -> Ask.Companion.getLive() == null); }
    @Test public void f_provider() { for (String s : new String[]{"../shared_prefs/p.xml", "%2e%2e%2fshared_prefs%2fp.xml", "", "nothing.png"}) try { C.getContentResolver().openInputStream(Uri.parse("content://ly.emad.qabas.pics/" + s)).close(); fail("gave out " + s); } catch (Exception ok) { } }
    @Test public void g_openedInHalfAScreen() { for (int k = 0; k < 2; k++) { sh("settings put global force_resizable_activities " + k); nap(1500); try { other("text"); Bitmap was = rest(); half("Go"); assertTrue(answer("Start now", "Share screen", "Start")); frozen(); Bitmap p = shown(); float s = same(was, p); log("asked, in half a screen, forced=" + k + " shared=" + split() + ": " + p.getWidth() + "x" + p.getHeight() + " like his screen " + s); shot("ask-half-" + k); assertTrue("" + s, s > .97f); stroke("a1"); assertEquals("099123456780012", target()); shut(); sh("input keyevent 3"); nap(700); } finally { sh("settings put global force_resizable_activities 0"); } } }
}
