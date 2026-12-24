package ly.emad.midad.clip;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

/** 3.1.6: the lines that name the language packs, their size and their state. */
public class PacksLineTest {
    @Test public void downloadNamesThePackAndSize() {
        assertNull(Translate.downloadLine(null));
        assertNull(Translate.downloadLine(Collections.emptyList()));
        assertNull(Translate.downloadLine(Arrays.asList("en")));            // English is built in
        String one = Translate.downloadLine(Arrays.asList("it"));
        assertTrue(one, one.contains("حزمة الإيطالية") && one.contains("30 ميغابايت") && one.contains("وحدها"));
        String two = Translate.downloadLine(Arrays.asList("ar", "fr"));
        assertTrue(two, two.contains("حزمتي العربية والفرنسية") && two.contains("60 ميغابايت"));
        assertFalse(Translate.downloadLine(Arrays.asList("ar", "ar")).contains("حزمتي"));
    }

    @Test public void packsOnThePhone() {
        assertTrue(Translate.packsLine(null).startsWith("تعذّرت"));
        assertTrue(Translate.packsLine(Arrays.asList("en")).startsWith("لا توجد حزم"));
        String s = Translate.packsLine(Arrays.asList("en", "ar", "it"));
        assertTrue(s, s.contains("العربية، الإيطالية") && s.contains("60 ميغابايت") && s.contains("دون إنترنت"));
    }
}
