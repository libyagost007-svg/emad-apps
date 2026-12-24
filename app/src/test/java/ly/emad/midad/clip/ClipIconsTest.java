package ly.emad.midad.clip;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** 3.1.4: the clipboard's icons are read from their 24×24 outlines. */
public class ClipIconsTest {

    @Test public void plusIsTwelveStraightSides() {
        List<float[]> p = ClipIcons.parse(ClipIcons.ADD);
        assertEquals('M', (char) p.get(0)[0]);
        assertEquals(19f, p.get(0)[1], 0.001f);
        assertEquals(13f, p.get(0)[2], 0.001f);
        // h-6 → (13,13), v6 → (13,19), h-2 → (11,19)
        assertEquals(13f, p.get(1)[1], 0.001f);
        assertEquals(13f, p.get(1)[2], 0.001f);
        assertEquals(19f, p.get(2)[2], 0.001f);
        assertEquals(11f, p.get(3)[1], 0.001f);
        assertEquals('Z', (char) p.get(p.size() - 1)[0]);
        assertEquals(14, p.size());   // a move, twelve sides, the close
    }

    @Test public void dotsAreThreeRoundShapes() {
        int moves = 0, curves = 0;
        for (float[] s : ClipIcons.parse(ClipIcons.DOTS)) {
            if (s[0] == 'M') moves++;
            if (s[0] == 'C') curves++;
        }
        assertEquals(3, moves);
        assertEquals(12, curves);   // four quarter curves each
    }

    @Test public void smoothCurveMirrorsTheLastControlPoint() {
        // «C … s …»: the s curve's first control point is the reflection of the C's second one
        List<float[]> p = ClipIcons.parse("M0 0C1 0 2 1 2 2s1 2 2 2");
        float[] s = p.get(2);
        assertEquals(2f, s[1], 0.001f);
        assertEquals(3f, s[2], 0.001f);
        assertEquals(4f, s[5], 0.001f);
        assertEquals(4f, s[6], 0.001f);
    }

    @Test public void everyIconStaysInsideItsBox() {
        String[] all = {ClipIcons.DOTS, ClipIcons.PIN, ClipIcons.PIN_EMPTY, ClipIcons.CLOCK, ClipIcons.TRASH, ClipIcons.GEAR,
                ClipIcons.LOCK, ClipIcons.ADD, ClipIcons.KEYBOARD};
        for (String d : all) {
            List<float[]> p = ClipIcons.parse(d);
            assertTrue(p.size() > 3);
            for (float[] s : p)
                for (int i = 1; i < s.length; i++) assertTrue(d + " " + s[i], s[i] >= -0.01f && s[i] <= 24.01f);
        }
    }
}
