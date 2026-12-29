package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.graphics.PointF;
import android.view.View;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** A part of a text and nothing else: from one word to another, across lines, and single words. Every name and number is invented. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class PickTest {
    static final String L0 = "التسليم يوم الأحد بعد الساعة العاشرة", L1 = "للاستفسار اتصل على الرقم الموجود أدناه", L2 = "وسنرد عليك في اليوم نفسه";
    /** The kind of line his video shows: two numbers and a Latin name among Arabic words. */
    static final String M0 = "منيو ورقم المطعم في المدينة", M1 = "للحجز 0910000123 · 0920000456 Sahel Food هنا", M2 = "آخر تحديث كان يوم الثلاثاء";
    @BeforeClass public static void up() { own(); }
    @Before public void hints() { ui(() -> { C.getSharedPreferences("p", 0).edit().putInt("hint-press", 9).putInt("hint-words", 9).commit(); return 0; }); }
    @After public void down() { shut(); sh("input keyevent 3"); }
    static String first(String s, int n) { return String.join(" ", Arrays.copyOf(s.split(" "), n)); }
    static float mx(int[] w) { return (w[0] + w[2]) / 2f; } static float my(int[] w) { return (w[1] + w[3]) / 2f; }
    static boolean textual() { return any("نسخ النص المحدّد") != null; }
    /** A press that stays, then goes on along the points, then lifts. [look]: what is seen before it lifts. */
    static void hold(Runnable look, float... xy) { acted(); long t0 = 0; for (int i = 0; i < 3; i++) { t0 = android.os.SystemClock.uptimeMillis(); touch(t0, t0, 0, xy[0], xy[1]); if (until(android.view.ViewConfiguration.getLongPressTimeout() + 5000, () -> { int h = ui(() -> board0().getIce().getHeld()); return h == 7 || h == 11; })) break; /* a window that has only just come may miss the first touch */ log("the press was not felt, once more | " + state()); touch(t0, android.os.SystemClock.uptimeMillis(), 1, xy[0], xy[1]); nap(1500); } nap(150); go(t0, xy); if (look != null) { until(9000, () -> !chosen().isEmpty()); nap(700); look.run(); } touch(t0, android.os.SystemClock.uptimeMillis(), 1, xy[xy.length - 2], xy[xy.length - 1]); done(); }
    static void go(long t0, float... xy) { for (int k = 0; k + 3 < xy.length; k += 2) for (int i = 1; i <= 24; i++) { touch(t0, android.os.SystemClock.uptimeMillis(), 2, xy[k] + (xy[k + 2] - xy[k]) * i / 24, xy[k + 1] + (xy[k + 3] - xy[k + 1]) * i / 24); nap(12); } nap(350); }
    static void poke(int[] w) { acted(); draw(50, mx(w), my(w), mx(w) + 1, my(w)); done(); }
    static float[] knob(boolean start) { return ui(() -> { Ice i = board0().getIce(); Ice.End e = start ? i.getEnds().getFirst() : i.getEnds().getSecond(); PointF q = i.onScreen(e.getX(), e.getT() + e.getH()); return new float[]{q.x + (e.getOut() ? 9 : -9) * D, q.y + 10 * D}; }); }

    /** The way he was told of in the meantime: a loop, the button, then the handle. */
    @Test public void a_loopThenHandle() { lines(L0, L1, L2); freeze(); int[] a = at("l0"), b = at("l1"); loop(Math.min(a[0], b[0]) - 8 * D, a[1] - 5 * D, a[0] + a[2] + 8 * D, b[1] + b[3] + 5 * D); assertEquals(L0 + "\n" + L1, chosen()); press("تحديد النص"); nap(500); shot("pick-loop"); int[] mid = word("l1", 2);
        float[] k = knob(false); draw(700, k[0], k[1], mid[0] - 7 * D, k[1]); nap(500); assertEquals(L0 + "\n" + first(L1, 3), chosen()); press("نسخ النص المحدّد"); closed(); assertEquals(L0 + "\n" + first(L1, 3), clip()); }
    /** His own example, in one movement: a line and the half of the next. */
    @Test public void b_lineAndAHalf() { lines(L0, L1, L2); freeze(); int[] a = word("l0", 0), b = word("l1", 2); hold(() -> { shot("pick-drag"); assertNull("nothing lies over the lines meanwhile", ui(() -> { for (String s : new String[]{"نسخ النص", "المزيد"}) { View v = find0(board0(), s); if (v != null && ((View) v.getParent().getParent().getParent()).getAlpha() > .5f) return s; } return null; })); }, mx(a), my(a), mx(b), my(b));
        assertEquals(L0 + "\n" + first(L1, 3), chosen()); assertEquals(chosen(), target()); assertTrue(textual()); shot("pick-half"); fits("half"); press("نسخ النص المحدّد"); closed(); assertEquals(L0 + "\n" + first(L1, 3), clip()); }
    /** And backwards, from the middle of one line up into the one before; then only a part of one line. */
    @Test public void c_backwardsAndInsideALine() { lines(L0, L1, L2); freeze(); hold(null, mx(word("l1", 1)), my(word("l1", 1)), mx(word("l0", 4)), my(word("l0", 4))); assertEquals("الساعة العاشرة\nللاستفسار اتصل", chosen());
        hold(null, mx(word("l2", 1)), my(word("l2", 1)), mx(word("l2", 3)), my(word("l2", 3))); assertEquals("a new press begins anew", "عليك في اليوم", chosen()); hold(null, mx(word("l1", 3)), my(word("l1", 3))); assertEquals("a press alone takes the word", "الرقم", chosen()); press("نسخ النص"); closed(); assertEquals("الرقم", clip()); }
    /** A stroke over one line, then the handle down into the next: in 1.3 it could not leave its line. */
    @Test public void d_handleIntoTheNextLine() { lines(L0, L1, L2); freeze(); stroke("l0"); assertEquals(L0, chosen()); press("تحديد النص"); nap(400); int[] to = word("l1", 2); float[] k = knob(false); draw(800, k[0], k[1], (k[0] + mx(to)) / 2, k[1] + 12 * D, to[0] - 7 * D, to[3] + 8 * D); done(); shot("pick-handle"); assertEquals(L0 + "\n" + first(L1, 3), chosen()); assertEquals(chosen(), target());
        k = knob(true); int[] s = word("l0", 2); draw(600, k[0], k[1], s[2] + 3 * D, k[1]); done(); assertEquals("الأحد بعد الساعة العاشرة\n" + first(L1, 3), chosen());
        k = knob(false); draw(900, k[0], k[1], 20 * D, my(word("l0", 0)) - 60 * D); done(); assertTrue("the ends never change places: " + chosen(), chosen().startsWith("الأحد")); k = knob(false); int[] e = word("l2", 4); draw(700, k[0], k[1], e[0] - 7 * D, e[3] + 8 * D); done(); assertEquals("الأحد بعد الساعة العاشرة\n" + L1 + "\n" + L2, chosen()); }
    /** Along a line that mixes Arabic, two numbers and Latin: one word more at a time and never a leap, whichever way the text runs. */
    @Test public void e_neverJumps() { for (String page : new String[]{"own", "picture"}) { lines(M0, M1, M2); if (page.equals("own")) { sh("input keyevent 219"); frozen(); } else { ui(() -> { P.INSTANCE.way(C, "own"); return 0; }); freeze(); if (API < 37) ui(() -> { board0().getScene().setNodes(new ArrayList<>()); return 0; }); }
        int[] a = word("l0", 0), z = word("l1", 0); float y = my(z); acted(); long t0 = android.os.SystemClock.uptimeMillis(); touch(t0, t0, 0, mx(a), my(a)); must("the press is felt", 9000, () -> ui(() -> board0().getIce().getHeld()) == 7); nap(150); float x0 = z[2] + 2 * D, x1 = at("l1")[0] + 1; go(t0, mx(a), my(a), x0, y); must("the line is read", 9000, () -> chosen().contains("\n")); nap(500); int had = -1; StringBuilder b = new StringBuilder();
        for (int i = 0; i <= 90; i++) { touch(t0, android.os.SystemClock.uptimeMillis(), 2, x0 + (x1 - x0) * i / 90, y); nap(16); String s = chosen(); String[] half = s.split("\n"); int n = half.length < 2 ? 0 : half[1].split(" ").length; assertTrue(page + " " + i + ": from " + had + " to " + n + " | " + s, had < 0 || n == had || n == had + 1); if (n != had) b.append(n).append('@').append(i).append(' '); had = n; if (i == 45) shot("pick-mixed-" + page); }
        touch(t0, android.os.SystemClock.uptimeMillis(), 1, x1, y); done(); log(page + " steps " + b); assertEquals(chosen(), 7, had); assertTrue(chosen(), chosen().contains("0910000123 · 0920000456")); assertTrue(chosen(), chosen().contains("Sahel Food"));
        // back with the handle until only the first number is left
        int[] one = word("l1", 1); float[] k = knob(false); draw(1200, k[0], k[1], one[0] - 9 * D, k[1]); done(); shot("pick-mixed-back-" + page); assertEquals(M0 + "\nللحجز 0910000123", chosen()); assertEquals("the words and not only the number", chosen(), target()); shut(); } }
    /** Words here and there: a touch adds, a touch again takes out, and what is copied stands in the order of the text. */
    @Test public void f_wordByWord() { lines(L0, L1, L2); freeze(); hold(null, mx(word("l1", 3)), my(word("l1", 3))); poke(word("l0", 0)); poke(word("l2", 4)); poke(word("l0", 1)); assertEquals("التسليم يوم\nالرقم\nنفسه", chosen()); shot("pick-words"); poke(word("l0", 0)); assertEquals("يوم\nالرقم\nنفسه", chosen());
        // where nothing is written, a touch changes nothing
        draw(50, 60 * D, 120 * D, 60 * D + 1, 120 * D); nap(500); assertEquals("يوم\nالرقم\nنفسه", chosen()); press("نسخ النص المحدّد"); closed(); assertEquals("يوم\nالرقم\nنفسه", clip()); }
    /** One line by a stroke, the half of another by a second one. */
    @Test public void g_addsAStretch() { lines(L0, L1, L2); freeze(); stroke("l0"); press("تحديد النص"); nap(400); int[] a = word("l2", 0), b = word("l2", 2); draw(450, a[2] + 5 * D, my(a), mx(b), my(b)); done(); assertEquals(L0 + "\n" + first(L2, 3), chosen()); int[] m = word("l0", 2); poke(m); assertEquals(L0.replace("الأحد ", "") + "\n" + first(L2, 3), chosen()); shot("pick-stretch");
        // the last word taken out leaves nothing in hand, and the screen is as at the start
        hold(null, mx(m), my(m)); assertEquals("الأحد", chosen()); acted(); draw(50, mx(m), my(m), mx(m) + 1, my(m)); must("nothing chosen", 5000, () -> chosen().isEmpty()); nap(400); assertFalse(textual()); assertNotNull(any("إغلاق")); stroke("l1"); assertEquals(L1, chosen()); assertFalse("a stroke is a stroke again", textual()); }
    /** A loop with a step in it, drawn round a line and the half of the next; a plain loop still takes all of both. */
    @Test public void h_loopWithAStep() { lines(L0, L1, L2); freeze(); int[] a = at("l0"), b = at("l1"), c = word("l1", 2); float r = Math.max(a[0] + a[2], b[0] + b[2]) + 9 * D, l = Math.min(a[0], b[0]) - 9 * D, y0 = a[1] - 4 * D, y1 = (a[1] + a[3] + b[1]) / 2f, y2 = b[1] + b[3] + 5 * D, m = c[0] - 4 * D; draw(1300, r, y0, l, y0, l, y1, m, y1 + 2 * D, m, y2, r, y2, r, y0 + 3 * D); done(); shot("pick-step"); assertEquals(L0 + "\n" + first(L1, 3), chosen()); press("نسخ النص"); closed(); assertEquals(L0 + "\n" + first(L1, 3), clip()); }
    /** A number written in groups is one thing under a touch, and a range that ends beside a number leaves it alone. */
    @Test public void i_numbersStayWhole() { lines("هاتف الإدارة 091 000 0123 صباحًا", "أو على 0920000456 مساءً", L2); freeze(); poke(word("l0", 3)); assertEquals("0910000123", target()); hold(null, mx(word("l0", 3)), my(word("l0", 3))); assertEquals("091 000 0123", chosen()); hold(null, mx(word("l0", 0)), my(word("l0", 0)), mx(word("l0", 1)), my(word("l0", 1))); assertEquals("هاتف الإدارة", chosen()); poke(word("l0", 2)); assertEquals("هاتف الإدارة 091 000 0123", chosen()); poke(word("l1", 2)); assertTrue(ui(() -> board0().getSaid()).toString(), any("نسخ 0910000123") != null && any("نسخ 0920000456") != null); shot("pick-numbers"); press("نسخ النص المحدّد"); closed(); assertEquals("هاتف الإدارة 091 000 0123\n0920000456", clip()); }
    /** Two numbers of which the word between was taken out are still two. */
    @Test public void j_apart() { lines("الأول 1234 5678 ثم 9012 3456 فقط"); freeze(); hold(null, mx(word("l0", 1)), my(word("l0", 1)), mx(word("l0", 5)), my(word("l0", 5))); poke(word("l0", 3)); assertEquals("1234 5678 9012 3456", chosen()); assertFalse(ui(() -> board0().getSaid()).toString(), ui(() -> board0().getSaid()).toString().contains("طويل")); }
    /** Before the lines are found, at a place with nothing on it, with quick copy on, and right at the edge of the screen. */
    @Test public void k_oddMoments() { ui(() -> { P.INSTANCE.quick(C, true); return 0; }); try { lines(L0, L1, L2); icon(); must("frozen", 15000, () -> board() != null); int[] a = word("l0", 0), b = word("l1", 2); hold(null, mx(a), my(a), mx(b), my(b)); assertNotNull("a range is never copied by itself", board()); must("the range", 9000, () -> chosen().equals(L0 + "\n" + first(L1, 3))); } finally { ui(() -> { P.INSTANCE.quick(C, false); return 0; }); } shut();
        lines(L0, L1, L2); freeze(); acted(); long t0 = android.os.SystemClock.uptimeMillis(); float x = 60 * D, y = real().y * .8f; touch(t0, t0, 0, x, y); nap(900); touch(t0, t0 + 900, 1, x, y); nap(900); assertEquals("", chosen()); assertNotNull(any("إغلاق")); int[] e = at("l1"); hold(null, mx(word("l1", 1)), my(word("l1", 1)), 2, e[1] + e[3] / 2f); assertEquals(L1.substring(L1.indexOf(' ') + 1), chosen()); }
    /** English and a dark page; a page whose lines come from the app itself; the help that shows itself three times. */
    @Test public void l_englishAndHelp() { ui(() -> { C.getSharedPreferences("p", 0).edit().remove("hint-press").remove("hint-words").commit(); return 0; }); for (int i = 0; i < 4; i++) { lines("Please pay before the end", "of this month at the office", "Thank you"); icon(); must("frozen", 15000, () -> board() != null); must("lines", 15000, () -> ui(() -> board0().getReady())); nap(500); assertEquals("the help, time " + i, i < 3, any("لتحديد جزء من النص") != null); if (i == 0) { shot("pick-help"); fits("help"); }
            hold(null, mx(word("l0", 1)), my(word("l0", 1)), mx(word("l1", 2)), my(word("l1", 2))); nap(200); if (i == 0) shot("pick-english"); if (i == 0) assertNotNull("the second help", any("المس كلمة لإضافتها")); assertEquals("and three times only", Math.min(i + 1, 3), (int) ui(() -> P.INSTANCE.hints(C, "words"))); assertEquals("pay before the end\nof this month", chosen()); shut(); } }
    /** A paragraph that the phone itself has broken into lines, over a page like a real one. */
    @Test public void m_paragraph() { other("text"); freeze(); int[] a = word("para", 0), b = word("para", 9); assertTrue("the test itself: on another line", b[1] > a[3] - 6); hold(() -> shot("pick-para-drag"), mx(a), my(a), mx(b), my(b)); shot("pick-para"); String s = chosen().replace("\n", " "); assertEquals("التسليم يوم الأحد بعد الساعة العاشرة صباحًا. للاستفسار اتصل على", s); }
    /** Two columns: the choice stays in the one it began in, and takes the other only when the finger goes there. */
    @Test public void n_twoColumns() { page("textnote,cols", "سعر الكيلو اليوم", "في السوق القديم", "للبيع نقدًا فقط", "ورشة الساحل للصيانة", "شارع الميناء الأول", "مفتوح حتى المساء"); freeze(); hold(() -> shot("pick-cols"), mx(word("l0", 1)), my(word("l0", 1)), mx(word("l2", 1)), my(word("l2", 1))); assertEquals("الكيلو اليوم\nفي السوق القديم\nللبيع نقدًا", chosen()); hold(null, mx(word("l3", 0)), my(word("l3", 0)), mx(word("l4", 1)), my(word("l4", 1))); assertEquals("ورشة الساحل للصيانة\nشارع الميناء", chosen()); poke(word("l0", 0)); assertTrue(chosen(), chosen().contains("سعر") && chosen().contains("شارع الميناء")); shot("pick-cols-both"); }
}
