package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.content.Intent;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** Pictures of every screen, each checked: nothing cut, nothing outside, no scrolling. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ScreensTest {
    static void main() { C.startActivity(new Intent(C, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); must("settings", 9000, () -> Main.Companion.getLive() != null && top().contains(".Main")); nap(900); }
    static Main.State st() { return ui(() -> Main.Companion.getLive().state()); }
    @After public void down() { shut(); sh("input keyevent 3"); nap(300); }
    @Test public void a_settings() { ready(); role(false); prefs(""); main(); assertEquals(Main.State.CHOOSE, st()); shot("s1-choose"); fits("choose"); press("مباشرة"); nap(400); assertEquals(Main.State.ROLE, st()); shot("s2-role"); fits("role"); role(true); see(false); main(); if (API >= 37) { assertEquals(Main.State.SEES, st()); shot("s3-sees"); fits("sees"); } see(true); sh("input keyevent 3"); nap(500); main(); assertEquals(Main.State.READY, st()); shot("s4-ready"); fits("ready"); press("النسخ الفوري"); nap(300); assertTrue(P.INSTANCE.quick(C)); press("انتظار طويل"); nap(300); assertEquals(700, P.INSTANCE.wait(C)); shot("s5-options"); press("بسؤال"); nap(300); assertEquals(Main.State.ASKS, st()); shot("s6-asks"); fits("asks"); }
    @Test public void b_rolePage() { ready(); role(false); prefs("own"); main(); press("اختيار «قَبَس» مساعدًا"); must("the phone's own page", 9000, () -> !top().contains(".Main")); nap(1200); shot("s7-phone-page"); role(true); }
    @Test public void c_board() { own(); other("text"); icon(); must("frozen", 15000, () -> board() != null); nap(120); shot("b0-dawn"); frozen(); shot("b1-idle"); fits("idle"); stroke("a1"); nap(900); shot("b2-number"); fits("number"); press("تحديد النص"); nap(700); shot("b2-text"); fits("text"); press("المزيد"); nap(500); shot("b2-more"); fits("more"); stroke("p3"); nap(900); shot("b3-phone"); fits("phone"); int[] p = at("para"); loop(p[0] - 8 * D, p[1] - 5 * D, p[0] + p[2] + 8 * D, p[1] + p[3] + 5 * D); nap(900); shot("b4-block"); fits("block"); press("اختيار 0920000456"); nap(400); shot("b5-block-phone"); fits("block-phone"); stroke("i4"); nap(900); shot("b6-iban"); fits("iban"); stroke("title"); shot("b7-top"); long t = android.os.SystemClock.uptimeMillis(); int[] q = at("para"); touch(t, t, 0, q[0] + q[2] * .7f, q[1]); for (int i = 1; i < 30; i++) { nap(8); double a = -Math.PI / 2 - i * .17; touch(t, t + i * 8, 2, (float) (q[0] + q[2] * .5f + Math.cos(a) * q[2] * .42f), (float) (q[1] + q[3] * .5f + Math.sin(a) * q[3] * .6f)); } nap(150); shot("b8-trail"); touch(t, t + 400, 3, 0, 0); }
    @Test public void d_practice() { own(); main(); press("جرّبه الآن"); frozen(); shot("p1-practice"); java.util.List<Box> r = ui(() -> board0().getScene().getRows()); assertTrue(r.size() >= 6); }
}
