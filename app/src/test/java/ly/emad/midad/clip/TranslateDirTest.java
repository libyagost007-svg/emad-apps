package ly.emad.midad.clip;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** 3.1.3 his words «زر ترجمة العائم لما يترجم يتعرف على النص تلقائي». */
public class TranslateDirTest {
    @Test public void autoGoesArabicToEnglishAndAnythingElseToArabic() {
        assertEquals("en", Translate.pick("auto", "ar"));
        assertEquals("ar", Translate.pick("auto", "en"));
        assertEquals("ar", Translate.pick("auto", "fr"));
        // a fixed language: kept, unless the text is already in it
        assertEquals("fr", Translate.pick("fr", "en"));
        assertEquals("en", Translate.pick("ar", "ar"));
        assertEquals("ar", Translate.pick("en", "en"));
    }

    @Test public void threePointOnesDefaultBecomesAuto() {
        assertEquals("auto", Translate.chosen(null, null));
        assertEquals("auto", Translate.chosen(null, "en"));   // 3.1's default
        assertEquals("fr", Translate.chosen(null, "fr"));     // one he picked stays
        assertEquals("en", Translate.chosen("en", "fr"));     // a 3.1.3 choice wins
    }
}
