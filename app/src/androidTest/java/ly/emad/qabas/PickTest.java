package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.graphics.PointF;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** A part of a text and nothing else: from one word to another, across lines, and single words. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class PickTest {
    static final String L0 = "التسليم يوم الأحد بعد الساعة العاشرة", L1 = "للاستفسار اتصل على الرقم الموجود أدناه", L2 = "وسنرد عليك في اليوم نفسه";
    @BeforeClass public static void up() { own(); }
    @After public void down() { shut(); sh("input keyevent 3"); }
    static String first(String s, int n) { return String.join(" ", java.util.Arrays.copyOf(s.split(" "), n)); }

    /** The way he was told of in the meantime: a loop, the button, then the handle. */
    @Test public void a_loopThenHandle() { lines(L0, L1, L2); freeze(); int[] a = at("l0"), b = at("l1"); loop(Math.min(a[0], b[0]) - 8 * D, a[1] - 5 * D, a[0] + a[2] + 8 * D, b[1] + b[3] + 5 * D); assertEquals(L0 + "\n" + L1, chosen()); press("تحديد النص"); nap(500); shot("pick-loop"); int[] last = word("l1", 5), mid = word("l1", 2);
        float x = last[0] - 6 * D, y = last[3] + 7 * D; draw(700, x, y, (mid[0] + mid[2]) / 2f, y); nap(500); shot("pick-loop-handle"); assertEquals(L0 + "\n" + first(L1, 3), chosen()); press("نسخ النص المحدّد"); closed(); assertEquals(L0 + "\n" + first(L1, 3), clip()); }
}
