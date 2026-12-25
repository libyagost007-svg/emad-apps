package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * اختبارات 1.21: القرار بين الصف والصفحة من أول السحبة.
 * حركة الصبع من فيديو 1.20 (25 ديسمبر) محفوظة في .github/gesture/clip-1.20.txt: وقت بالملي ثانية ومسافة بالـdp.
 */
public class V121Test {
    private static final float D = 2.8125f; // كثافة شاشة الفيديو (1080 عرض)
    private static final float W = 1080f;

    @Test public void callableRightSlowStartIsRowFirst() {
        assertTrue(CallSwipe.rowFirst(true, 20, 900 * D, D));
        assertTrue(CallSwipe.rowFirst(true, 20, 1700 * D, D));
        assertFalse(CallSwipe.rowFirst(true, 20, 2000 * D, D)); // نفضة من أولها: صفحة
        assertFalse(CallSwipe.rowFirst(true, -20, 300 * D, D)); // يسار: تبويب ديما
        assertFalse(CallSwipe.rowFirst(false, 20, 300 * D, D)); // مصرف أو رقم قصير
    }

    @Test public void releaseRules() {
        // بعد الثلث ووقف: اتصال
        assertEquals(CallSwipe.CALL, CallSwipe.release(W * 0.5f, W, 0, D, true));
        assertEquals(CallSwipe.CALL, CallSwipe.release(W * 0.4f, W, 900 * D, D, false));
        // نفضة: تبويب حتى بعد الثلث
        assertEquals(CallSwipe.TAB, CallSwipe.release(W * 0.5f, W, 2000 * D, D, false));
        // جهز الأخضر ورجع قبل الثلث: ما يصير شي، حتى لو تركه وهو ماشي
        assertEquals(CallSwipe.NOTHING, CallSwipe.release(W * 0.1f, W, -800 * D, D, true));
        assertEquals(CallSwipe.NOTHING, CallSwipe.release(W * 0.3f, W, 500 * D, D, true));
        // قبل الثلث: خفيفة بحركة = تبويب، بعد الربع = تبويب، قصيرة وواقفة = ما يصير شي
        assertEquals(CallSwipe.TAB, CallSwipe.release(W * 0.15f, W, 780 * D, D, false));
        assertEquals(CallSwipe.TAB, CallSwipe.release(W * 0.28f, W, 100 * D, D, false));
        assertEquals(CallSwipe.NOTHING, CallSwipe.release(W * 0.1f, W, 50 * D, D, false));
        assertEquals(CallSwipe.NOTHING, CallSwipe.release(W * 0.1f, W, -900 * D, D, false));
    }

    private static List<float[]> clip() throws Exception {
        File f = new File("../.github/gesture/clip-1.20.txt");
        if (!f.exists()) f = new File(".github/gesture/clip-1.20.txt");
        List<float[]> out = new ArrayList<>();
        for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            l = l.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] p = l.split("\\s+");
            out.add(new float[]{Float.parseFloat(p[0]), Float.parseFloat(p[1])});
        }
        return out;
    }

    /** سرعة الصبع (dp في الثانية) عند وقت t: من أول نقطة في آخر 40 ملي ثانية لآخر نقطة لين t. */
    private static float speedAt(List<float[]> c, float t) {
        float[] a = null, b = null;
        for (float[] p : c) {
            if (p[0] > t) break;
            if (a == null && p[0] >= t - 40) a = p;
            b = p;
        }
        if (a == null || b == null || b[0] == a[0]) return 0;
        return (b[1] - a[1]) * 1000f / (b[0] - a[0]);
    }

    @Test public void yourVideoSwipeIsRowFromTheStartAndEndsInACall() throws Exception {
        List<float[]> c = clip();
        assertTrue(c.size() > 40);
        float slop = 8 * 1.5f;
        float tStart = -1;
        for (float[] p : c) if (p[1] > slop) { tStart = p[0]; break; }
        assertTrue(tStart > 0);
        float v0 = speedAt(c, tStart);
        assertTrue("start speed " + v0, v0 > 300 && v0 < CallSwipe.START_FLICK_DP);
        assertTrue(CallSwipe.rowFirst(true, slop, v0 * D, D));
        // نفس الحركة أسرع بمرة ونص: لسه صف
        assertTrue(CallSwipe.rowFirst(true, slop, v0 * 1.5f * D, D));
        float[] last = c.get(c.size() - 1);
        float drag = (last[1] - 8) * D; // نقاط الصف عند الترك (في الفيديو 620)
        float vEnd = speedAt(c, last[0]);
        assertEquals(CallSwipe.CALL, CallSwipe.release(drag, W, vEnd * D, D, true));
    }
}
