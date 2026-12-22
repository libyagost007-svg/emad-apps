package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class KbGeomTest {
    static final float E = 0.01f;

    @Test public void fullRowFillsWidth() {
        float[][] u = {{1, 1, 1, 1, 1, 1, 1, 1, 1, 1}};
        float[][][] g = KbGeom.layout(u, new float[]{50}, 1000, 10, 0);
        assertEquals(10, g[0][0][0], E);
        assertEquals(990, g[0][9][2], E);
        assertEquals(98, g[0][3][2] - g[0][3][0], E);
    }

    @Test public void shortRowIsCentredWithTenUnitKeys() {
        float[][] u = {{1, 1, 1, 1, 1, 1, 1, 1, 1}};
        float[][][] g = KbGeom.layout(u, new float[]{50}, 1000, 0, 0);
        assertEquals(50, g[0][0][0], E);           // half a key on each side
        assertEquals(950, g[0][8][2], E);
        assertEquals(100, g[0][0][2] - g[0][0][0], E);
    }

    @Test public void longRowShrinksToFit() {
        float[][] u = {{2, 2, 2, 2, 2, 2}};
        float[][][] g = KbGeom.layout(u, new float[]{50}, 1200, 0, 0);
        assertEquals(0, g[0][0][0], E);
        assertEquals(1200, g[0][5][2], E);
        assertEquals(200, g[0][0][2] - g[0][0][0], E);
    }

    @Test public void rowIsAsTallAsItsTallestKeyAndKeysFillIt() {
        float[][] hs = {{1, 1.5f, 1}, {1, 1}, {0.7f}};
        float[] rh = KbGeom.rowHeights(hs, 54, 1f);
        assertEquals(81, rh[0], E);
        assertEquals(54, rh[1], E);
        assertEquals(37.8f, rh[2], E);
        float[][][] g = KbGeom.layout(new float[][]{{1, 1, 1}, {1, 1}, {1}}, rh, 1000, 0, 6);
        assertEquals(6, g[0][0][1], E);
        assertEquals(87, g[0][1][3], E);
        assertEquals(87, g[1][0][1], E);           // next row starts where the tall row ends
        assertEquals(81, g[0][2][3] - g[0][2][1], E); // a normal key in a tall row fills the row
        assertEquals(172.8f, KbGeom.total(rh), E);
    }

    @Test public void scaleStretchesRows() {
        float[] rh = KbGeom.rowHeights(new float[][]{{1}, {1}}, 50, 1.5f);
        assertEquals(75, rh[0], E);
        assertEquals(150, KbGeom.total(rh), E);
    }

    @Test public void nearestKey() {
        float[][] r = {{0, 0, 100, 50}, {100, 0, 200, 50}, {50, 50, 150, 100}};
        assertEquals(1, KbGeom.nearest(r, 150, 25));
        assertEquals(0, KbGeom.nearest(r, 10, 60));   // in the margin left of the centred row: nearest is above
        assertEquals(2, KbGeom.nearest(r, 100, 99));
        assertEquals(1, KbGeom.nearest(r, 500, 10));
        assertEquals(-1, KbGeom.nearest(new float[0][], 1, 1));
    }

    @Test public void lensStepsAndSwipe() {
        float key = 90;
        assertEquals(0, KbGeom.steps(29, key / 3));
        assertEquals(1, KbGeom.steps(31, key / 3));
        assertEquals(-2, KbGeom.steps(-61, key / 3));
        assertEquals(3, KbGeom.steps(95, key / 3));
        assertFalse(KbGeom.isSwipe(100, key));
        assertTrue(KbGeom.isSwipe(109, key));
        assertTrue(KbGeom.isSwipe(-109, key));
    }

    @Test public void speeds() {
        assertEquals(220, KbGeom.duration(220, 100));
        assertEquals(110, KbGeom.duration(220, 200));
        assertEquals(440, KbGeom.duration(220, 50));
        assertEquals(70, KbGeom.duration(70, 100));
        assertEquals(280, KbGeom.duration(70, 25));
        assertEquals(60, KbGeom.duration(180, 300));
    }

    @Test public void defaultArabicRowsFillTheWidth() {
        Design d = Defaults.design();
        List<List<KeyDef>> rows = d.rows("ar");
        assertEquals(4, rows.size());
        float[][] u = new float[rows.size()][];
        for (int r = 0; r < rows.size(); r++) {
            u[r] = new float[rows.get(r).size()];
            for (int i = 0; i < u[r].length; i++) u[r][i] = rows.get(r).get(i).w;
        }
        float[][][] g = KbGeom.layout(u, new float[]{54, 54, 54, 54}, 1080, 0, 0);
        assertEquals(0, g[0][0][0], E);
        assertEquals(1080, g[0][9][2], E);
        assertEquals(1080, g[2][g[2].length - 1][2], E); // ظ … ث ⌫ (10.25 units) fills the row
        assertEquals(1080, g[3][g[3].length - 1][2], E); // ?123 ـَ - space . ؟ ↵
        assertEquals(Cmd.DELETE, rows.get(2).get(9).cmd);
        assertEquals("ض", rows.get(0).get(0).out);
    }

    @Test public void defaultNumpadFillsTheWidth() {
        Design d = Defaults.design();
        for (List<KeyDef> r : d.rows("numpad")) {
            float sum = 0;
            for (KeyDef k : r) sum += k.w;
            assertEquals(10f, sum, E);
        }
        assertEquals(4, d.rows("numpad").size());
    }
}
