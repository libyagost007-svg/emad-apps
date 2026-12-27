package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import android.view.accessibility.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** With his own published apps on the phone: what is sent really stands there. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class SendTest {
    static final String S = "التسليم يوم الأحد بعد الساعة العاشرة";
    @BeforeClass public static void up() { own(); }
    @After public void down() { shut(); sh("input keyevent 3"); nap(300); }
    static String page(String app) { StringBuilder b = new StringBuilder(); for (AccessibilityWindowInfo w : U.getWindows()) if (w.getRoot() != null && app.contentEquals(String.valueOf(w.getRoot().getPackageName()))) PlusTest.tree(w.getRoot(), b); return b.toString(); }
    @Test public void a_messages() { assertTrue("رسائلي is installed", ui(() -> Mine.INSTANCE.here(C, Mine.SMS))); lines(S); freeze(); stroke("l0"); String t = target(); press("إرسال"); nap(700); shot("real-send"); fits("real-send"); press("إرسال إلى رسائلي"); must("رسائلي in front", 15000, () -> top().startsWith(Mine.SMS + "/")); nap(2500); PlusTest.node("(?i)nothing here", 100); shot("real-messages"); until(25000, () -> page(Mine.SMS).contains(t)); String p = page(Mine.SMS); log("REAL messages " + top() + " | " + p); assertTrue(p, p.contains(t)); }
    @Test public void b_keyboard() { assertTrue("مِداد is installed", ui(() -> Mine.INSTANCE.here(C, Mine.KEYS))); String id = ""; for (String l : sh("ime list -a -s").split("\n")) if (l.startsWith(Mine.KEYS)) id = l.trim(); log("ime " + id); lines(S);
        freeze(); stroke("l0"); String t = target(); press("إرسال"); press("إرسال إلى مِداد"); must("off is said", 6000, () -> any("غير مفعّل") != null || any("نُسخ النص، لكن «مِداد»") != null); shot("real-keys-off"); shut();
        String was = sh("settings get secure default_input_method").trim(); sh("ime enable " + id); nap(800); freeze(); stroke("l0"); press("إرسال"); press("إرسال إلى مِداد"); must("not the one in use", 6000, () -> any("تبديل لوحة المفاتيح") != null); press("تبديل لوحة المفاتيح"); nap(1500); shot("real-keys-pick"); sh("input keyevent 4"); shut();
        sh("ime set " + id); nap(1500); freeze(); stroke("l0"); press("إرسال"); press("إرسال إلى مِداد"); must("said", 6000, () -> any("النص جاهز في «مِداد»") != null); shot("real-keys"); closed(); assertEquals(t, clip()); sh("am start -n " + ME + ".test/" + ME + ".other.Other --es k edit"); nap(4000); shot("real-keys-bar"); log("REAL keyboard " + page(Mine.KEYS)); sh("ime set " + was); }
    @Test public void c_link() { Assume.assumeTrue("جالب is installed", ui(() -> Mine.INSTANCE.here(C, Mine.LOAD))); lines("https://example.com/watch/4471"); freeze(); stroke("l0"); press("المزيد"); nap(500); shot("real-link-menu"); press("مشاركة النص"); nap(700); shot("real-link"); assertNotNull(any("إرسال إلى جالب")); press("إرسال إلى جالب"); must("جالب in front", 15000, () -> top().startsWith(Mine.LOAD + "/")); nap(1500); shot("real-loader"); }
}
