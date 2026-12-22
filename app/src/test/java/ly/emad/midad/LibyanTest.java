package ly.emad.midad;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** 2.3: Libyan dictionary, Libyan-aware Arabic auto-correct, picks learned from the first two letters. */
public class LibyanTest {
    private static InputStreamReader asset(String name) throws Exception {
        File f = new File("src/main/assets/" + name);
        if (!f.exists()) f = new File("app/src/main/assets/" + name);
        return new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8);
    }

    private static Dict arabic(int mask) throws Exception {
        Dict d = Dict.load(asset("dict_ar.txt"));
        d.loadDialect(asset("dict_ly.txt"));
        d.setDialects(mask);
        return d;
    }

    @Test public void libyanListIsBigAndMarked() throws Exception {
        Dict d = arabic(Dict.EAST | Dict.WEST);
        assertTrue("at least 1,500 Libyan words", d.dialect.size() >= 1500);
        int east = 0, west = 0;
        for (int[] v : d.dialect.values()) { if (v[1] == Dict.EAST) east++; if (v[1] == Dict.WEST) west++; }
        assertTrue(east > 20 && west > 20);
        for (String w : new String[]{"شن", "شنو", "توا", "هلبا", "باهي", "نبي", "تبي", "زعمة", "امتاع", "متاع", "وين", "كيف", "علاش", "هكي",
                "هضا", "هادي", "قداش", "بكري", "يعطيك", "الصحة", "شاهي", "ازرب", "قعمز", "مانعرفش", "نقولك", "عيشك"})
            assertTrue(w, d.contains(w));
    }

    @Test public void regionsFollowTheToggles() throws Exception {
        Dict d = arabic(Dict.EAST | Dict.WEST);
        assertTrue(d.isDialect("هضا"));
        assertTrue(d.contains("هضا"));      // east
        assertTrue(d.contains("برشا"));     // west
        d.setDialects(Dict.WEST);
        assertFalse(d.suggest("هض", null, 20).contains("هضا"));
        assertTrue(d.keepAsTyped("هضا"));   // switched off, still never «corrected»
        d.setDialects(Dict.EAST);
        assertTrue(d.suggest("هض", null, 20).contains("هضا"));
        d.setDialects(0);
        assertTrue(d.size() > 30000);
    }

    @Test public void libyanWordsRankAndPhrasesPredict() throws Exception {
        Dict d = arabic(Dict.EAST | Dict.WEST);
        assertTrue(d.suggest("هل", null, 3).contains("هلبا"));
        assertTrue(d.suggest("قعم", null, 3).contains("قعمز"));
        assertEquals("الصحة", d.suggest("", "يعطيك", 3).get(0));
        assertTrue(d.suggest("ال", "يعطيك", 3).contains("الصحة"));
    }

    @Test public void autocorrectFixesTyposButNeverLibyan() throws Exception {
        Dict d = arabic(Dict.EAST | Dict.WEST);
        assertEquals("صار", d.correctionAr("صرا"));
        assertEquals("للفرع", d.correctionAr("للفرغ"));
        for (String w : new String[]{"شن", "توا", "نبي", "هلبا", "بدري", "باهي", "زعمة", "امتاع", "وين", "هضا", "قعمز", "مانعرفش", "نمشي", "شنو"})
            assertNull(w, d.correctionAr(w));
        // a word he learned or protected stays too
        d.learn("قلبتها", null);
        assertNull(d.correctionAr("قلبتها"));
        assertNotNull(d.correctionAr("للفرغ"));
        d.setKeep(Arrays.asList("للفرغ"));
        assertNull(d.correctionAr("للفرغ"));
    }

    @Test public void pickComesFirstForTheSameTwoLetters() throws Exception {
        Dict d = Dict.load(new StringReader("مصر\t2301\nمصرف\t1678\nمصاريف\t782\nمصباح\t300\n"));
        assertEquals("مصر", d.suggest("مص", null, 3).get(0));
        d.pick("مص", "مصاريف");
        assertEquals("مصاريف", d.suggest("مص", null, 3).get(0));
        assertEquals("مصاريف", d.suggest("مصا", null, 3).get(0));
        // more picks = stronger
        d.pick("مص", "مصباح"); d.pick("مص", "مصباح");
        assertEquals("مصباح", d.suggest("مص", null, 3).get(0));
        // only for words that still fit what he typed
        assertEquals("مصر", d.suggest("مصر", null, 3).get(0));
        // forgetting (long-press in the bar)
        assertTrue(d.unpick("مصباح"));
        assertEquals("مصاريف", d.suggest("مص", null, 3).get(0));
        d.pickFirst = false;
        assertEquals("مصر", d.suggest("مص", null, 3).get(0));
    }

    @Test public void pickKeys() {
        assertEquals(Arrays.asList("مص"), Dict.pickKeys("م", "مصرف"));
        assertEquals(Arrays.asList("مص", "مصر"), Dict.pickKeys("مصر", "مصرف"));
        assertEquals(Arrays.asList("اس"), Dict.pickKeys("إس", "أسبوع"));
        List<String> none = Dict.pickKeys("ab", "ab");
        assertTrue(none.isEmpty());
    }
}
