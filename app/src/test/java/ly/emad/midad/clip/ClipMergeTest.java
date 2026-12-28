package ly.emad.midad.clip;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class ClipMergeTest {
    @Test public void hisOrder() {
        ClipMerge m = new ClipMerge();
        m.toggle("c"); m.toggle("a"); m.toggle("b");
        assertEquals("[c, a, b]", m.ids().toString());
        assertEquals(2, m.place("a"));
        m.toggle("c");
        assertEquals("the ones after it move up", 1, m.place("a"));
        assertEquals(0, m.place("c"));
        m.toggle("c");
        assertEquals("picked again it is the last", 3, m.place("c"));
        m.keepOnly(Arrays.asList("b", "c"));
        assertEquals("[b, c]", m.ids().toString());
        m.clear();
        assertEquals(0, m.count());
    }

    @Test public void oneText() {
        assertEquals("أول\nثاني\n0915550123", ClipMerge.join(Arrays.asList(" أول\n", "ثاني", "0915550123 "), "line", false));
        assertEquals("أول ثاني", ClipMerge.join(Arrays.asList("أول", "ثاني"), "space", false));
        assertEquals("أول، ثاني", ClipMerge.join(Arrays.asList("أول", "  ", "ثاني"), "comma", false));
        assertEquals("a field of one line", "أول سطر ثاني", ClipMerge.join(Arrays.asList("أول\nسطر", "ثاني"), "line", true));
        assertEquals("", ClipMerge.join(Arrays.asList("  ", null), "line", false));
    }
}
