package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.content.*;
import android.view.View;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** What he does with it, from the press on the icon to the copied text, over an app that keeps its own text pieces. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FlowTest {
    @BeforeClass public static void up() { own(); }
    @After public void down() { shut(); sh("input keyevent 3"); }

    @Test public void a_strokeCopiesTheNumber() {
        other("text"); long t = android.os.SystemClock.uptimeMillis(); icon(); must("frozen", 15000, () -> board() != null); log("API " + API + " icon to frozen picture: " + (android.os.SystemClock.uptimeMillis() - t) + " ms (of them waiting for the panel: " + P.INSTANCE.wait(C) + ")"); frozen();
        t = android.os.SystemClock.uptimeMillis(); stroke("a1"); log("stroke to answer: " + (android.os.SystemClock.uptimeMillis() - t - 730) + " ms"); assertEquals("099123456780012", target()); assertTrue(state(), ui(() -> board0().getSure())); shot("flow-number"); Board was = board();
        press("نسخ الرقم"); closed(); String got = clip(); log("copied and seen by the other app: " + got + " | the app says it copied: " + was.getLast()); assertEquals("copy:099123456780012", was.getLast()); if (got.isEmpty() && API < 36) { /* the emulator pushes its host's empty clipboard in once after a start */ freeze(); stroke("a1"); press("نسخ الرقم"); closed(); got = clip(); } assertEquals("099123456780012", got); assertTrue("back in his app: " + top(), top().contains("other.Other")); }
    @Test public void b_phoneGetsCallAndCopy() {
        other("text"); freeze(); stroke("p3"); assertEquals("0910000123", target()); assertNotNull(any("اتصال")); assertNotNull(any("نسخ الرقم")); shot("flow-phone");
        // nothing calls by itself
        assertEquals("", ui(() -> board0().getLast())); press("اتصال"); closed(); must("dialler open", 9000, () -> top().toLowerCase().contains("dial") || top().toLowerCase().contains("phone") || top().toLowerCase().contains("contacts")); nap(800); shot("flow-dialler"); assertTrue("no call was placed", !sh("dumpsys telecom").contains("state=DIALING")); sh("input keyevent 4"); }
    @Test public void c_phoneCopy() { other("text"); freeze(); stroke("p3"); press("نسخ الرقم"); closed(); assertEquals("0910000123", clip()); }
    @Test public void d_loopTakesTheBlock() {
        other("text"); freeze(); int[] p = at("para"); loop(p[0] - 8 * D, p[1] - 5 * D, p[0] + p[2] + 8 * D, p[1] + p[3] + 5 * D); String s = chosen().replace("\n", " "); log("loop: " + s); shot("flow-loop");
        assertEquals("التسليم يوم الأحد بعد الساعة العاشرة صباحًا. للاستفسار اتصل على 0920000456 أو أرسل إلى hello@example.com وسنرد عليك في اليوم نفسه.", API < 37 ? s : norm(s)); List<String> l = ui(() -> board0().getSaid()); assertTrue(l.toString(), l.contains("رقم هاتف") && l.contains("بريد إلكتروني") && l.contains("النص كله"));
        press("اختيار 0920000456"); nap(300); assertEquals("0920000456", target()); log("phone inside the block is sure: " + ui(() -> board0().getSure())); assertNotNull(any("اتصال")); press("اختيار النص كله"); nap(300); press("نسخ النص"); closed(); assertTrue(clip(), clip().startsWith("التسليم يوم")); }
    /** On Android 17 the icon gives only the picture, so accents may be read a little differently: only then the known text is compared loosely. */
    private static String norm(String s) { String w = "التسليم يوم الأحد بعد الساعة العاشرة صباحًا. للاستفسار اتصل على 0920000456 أو أرسل إلى hello@example.com وسنرد عليك في اليوم نفسه."; float a = Order.INSTANCE.alike(s, w); log("likeness of the read block: " + a); return a > .95f ? w : s; }
    @Test public void e_touchTakesOneWord() { other("text"); freeze(); int[] p = at("n2"); draw(60, p[0] + p[2] - 12 * D, p[1] + p[3] / 2f, p[0] + p[2] - 12 * D, p[1] + p[3] / 2f); done(); assertEquals("ورشة", chosen()); p = at("a2"); draw(60, p[0] + p[2] / 2f, p[1] + p[3] / 2f, p[0] + p[2] / 2f, p[1] + p[3] / 2f); done(); assertEquals("088200417735006", target()); }
    @Test public void f_partOfTheLine() { other("text"); freeze(); int[] p = at("n2"); float y = p[1] + p[3] * .5f; draw(300, p[0] + p[2] + 4 * D, y, p[0] + p[2] * .52f, y + 2 * D); done(); String s = chosen(); assertTrue(s, s.startsWith("ورشة") && !s.contains("للصيانة")); }
    @Test public void g_handlesWidenTheChoice() { other("text"); freeze(); int[] p = at("n2"); draw(60, p[0] + p[2] - 12 * D, p[1] + p[3] / 2f, p[0] + p[2] - 12 * D, p[1] + p[3] / 2f); done(); assertEquals("ورشة", chosen()); press("تحديد النص"); nap(300); shot("flow-handles");
        float[] e = ui(() -> { Ice i = board0().getIce(); Box b = i.getFrame(); android.graphics.PointF q = i.onScreen(b.getL(), b.getB()); return new float[]{q.x, q.y}; }); float hx = e[0] + 1 * D, hy = e[1] + 5 * D; draw(500, hx, hy, p[0] - 4 * D, hy + 3 * D); nap(600); assertEquals("ورشة الساحل للصيانة", chosen()); }
    @Test public void h_cornerWidensTheFrame() { other("text"); freeze(); stroke("a1"); float[] e = ui(() -> { Ice i = board0().getIce(); Box b = i.getFrame(); android.graphics.PointF q = i.onScreen(b.getR(), b.getT()); return new float[]{q.x, q.y}; }); int[] n = at("n1"); float dy = n[1] - 6 * D - at("a1")[1]; draw(500, e[0], e[1], e[0] + 12 * D, e[1] + dy); done(); String s = chosen(); log("corner: " + s); assertTrue(s, s.contains("متجر الزيتونة") && s.contains("099123456780012")); }
    @Test public void i_newStrokeReplacesTheOld() { other("text"); freeze(); stroke("a1"); assertEquals("099123456780012", target()); stroke("a2"); assertEquals("088200417735006", target()); }
    @Test public void j_ibanWithoutSpaces() { other("text"); freeze(); stroke("i4"); assertEquals("LY38021001000000123456789", target()); press("نسخ الرقم"); closed(); assertEquals("LY38021001000000123456789", clip()); }
    @Test public void k_quickCopy() { ui(() -> { P.INSTANCE.quick(C, true); return 0; }); try { other("text"); freeze(); int[] p = at("a2"); draw(380, p[0] + p[2] + 5 * D, p[1] + p[3] * .5f, p[0] - 5 * D, p[1] + p[3] * .6f); closed(); assertEquals("088200417735006", clip()); } finally { ui(() -> { P.INSTANCE.quick(C, false); return 0; }); } }
    @Test public void l_wholeScreen() { other("text"); freeze(); stroke("a1"); press("المزيد"); nap(300); shot("flow-more"); press("تحديد الشاشة كلها"); nap(300); done(); String s = chosen(); assertTrue(s, s.contains("099123456780012") && s.contains("0910000123") && s.contains("المستفيدون")); press("نسخ الصورة"); closed(); assertTrue(clip(), clip().startsWith("content://ly.emad.qabas.pics/")); }
    @Test public void m_ownWordsFromTheSideKey() { other("text"); sh("input keyevent 219"); frozen(); stroke("a1"); assertEquals("099123456780012", target()); assertTrue("the app's own text: " + state(), ui(() -> board0().getOwn())); int[] p = at("para"); loop(p[0] - 8 * D, p[1] - 5 * D, p[0] + p[2] + 8 * D, p[1] + p[3] + 5 * D); assertEquals("التسليم يوم الأحد بعد الساعة العاشرة صباحًا. للاستفسار اتصل على 0920000456 أو أرسل إلى hello@example.com وسنرد عليك في اليوم نفسه.", chosen().replace("\n", " ")); }
    @Test public void n_shareSavePinEdit() throws Exception {
        other("text"); freeze(); stroke("a1"); press("حفظ"); must("saved", 6000, () -> ui(() -> board0() == null || board0().getLast().startsWith("save:"))); closed(); int[] n = {0}; try (android.database.Cursor c = C.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"_display_name", "width", "height"}, "relative_path like '%قبس%'", null, "date_added desc")) { while (c.moveToNext()) { n[0]++; log("saved " + c.getString(0) + " " + c.getInt(1) + "x" + c.getInt(2)); } } assertTrue("in the gallery", n[0] > 0);
        freeze(); stroke("a1"); press("تثبيت"); must("small window", 9000, () -> Pin.Companion.getLive() != null && ui(() -> Pin.Companion.getLive().isInPictureInPictureMode())); nap(4200); shot("flow-pin"); assertTrue(top(), top().contains("other.Other")); ui(() -> { Pin.Companion.getLive().finish(); return 0; });
        freeze(); stroke("n1"); press("تحرير"); must("edit page", 9000, () -> Edit.Companion.getLive() != null); nap(700); View v = ui(() -> Edit.Companion.getLive().getSheet()); int[] m = ui(() -> { int[] a = new int[2]; v.getLocationOnScreen(a); return new int[]{a[0] + v.getWidth() / 2, a[1] + v.getHeight() / 2}; }); press("إخفاء"); draw(300, m[0] - 40 * D, m[1] - 6 * D, m[0] + 40 * D, m[1] + 12 * D); press("قلم"); draw(300, m[0] - 80 * D, m[1] + 14 * D, m[0] + 60 * D, m[1] + 15 * D); shot("flow-edit"); fits("edit"); press("نسخ الصورة"); must("edit closed", 6000, () -> Edit.Companion.getLive() == null); assertTrue(clip().startsWith("content://"));
        other("text"); freeze(); stroke("a1"); press("تحديد النص"); nap(300); press("مشاركة النص"); must("share sheet", 9000, () -> top().toLowerCase().contains("chooser") || top().toLowerCase().contains("resolver")); sh("input keyevent 4"); }
    @Test public void o_links() { other("text"); freeze(); int[] p = at("para"); loop(p[0] - 8 * D, p[1] - 5 * D, p[0] + p[2] + 8 * D, p[1] + p[3] + 5 * D); press("اختيار hello@example.com"); nap(300); assertNotNull(any("كتابة رسالة")); assertNotNull(any("نسخ البريد")); }
    /** Swipe navigation takes strokes from the edge as "back": here they must be strokes. */
    @Test public void p_strokeFromTheVeryEdge() { other("text"); freeze(); int[] p = at("a1"); float y = p[1] + p[3] * .55f; android.graphics.Point z = new android.graphics.Point(); C.getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRealSize(z); draw(320, z.x - 2, y, p[0] - 6 * D, y + 3 * D); done(); assertEquals("099123456780012", target()); draw(420, 2, at("a2")[1] + p[3] * .5f, z.x - 3, at("a2")[1] + p[3] * .55f); done(); assertEquals("088200417735006", target()); }
    /** The buttons lie over the picture: a stroke that begins on one of them is still a stroke, and presses nothing. */
    @Test public void q_strokeFromAButton() { other("text"); freeze(); stroke("a1"); View v = any("نسخ الصورة"); int[] m = ui(() -> { int[] a = new int[2]; v.getLocationOnScreen(a); return new int[]{a[0] + v.getWidth() / 2, a[1] + v.getHeight() / 2}; }); draw(360, m[0], m[1], m[0] - 60 * D, m[1] + 3 * D, m[0] - 130 * D, m[1] + 5 * D); nap(1500); assertNotNull(state(), board()); assertEquals("", ui(() -> board0().getLast())); assertNotEquals("a new choice: " + state(), "099123456780012", target()); }
    /** The two looks of the choice: the frame with its corners, and the writing in hand. A touch where nothing stands lets go of it. */
    @Test public void r_textModeAndBack() { other("text"); freeze(); stroke("n2"); press("تحديد النص"); nap(400); assertNull(any("نسخ الصورة")); press("نسخ النص المحدّد"); closed(); assertEquals("ورشة الساحل للصيانة", clip()); other("text"); freeze(); stroke("n2"); press("تحديد النص"); nap(300); press("تحديد النص"); nap(300); assertNotNull(any("نسخ الصورة")); }
}
