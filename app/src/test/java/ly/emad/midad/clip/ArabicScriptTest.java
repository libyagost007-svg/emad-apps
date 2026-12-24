package ly.emad.midad.clip;

import static org.junit.Assert.*;

import org.junit.Test;

/** 3.1.5: a short Arabic or Libyan word that ML Kit takes for Persian or Urdu is still translated as Arabic. */
public class ArabicScriptTest {
    @Test public void arabicWordsTakenForPersianStayArabic() {
        assertEquals("ar", Translate.arabicScript("fa", "سلام"));
        assertEquals("ar", Translate.arabicScript("ur", "شن الجو"));
        assertEquals("ar", Translate.arabicScript("ar", "سلام"));
    }

    @Test public void realPersianAndOtherLanguagesAreLeftAlone() {
        assertEquals("fa", Translate.arabicScript("fa", "چطوری"));
        assertEquals("ur", Translate.arabicScript("ur", "کیسے ہیں"));
        assertEquals("en", Translate.arabicScript("en", "hello"));
        assertEquals("fa", Translate.arabicScript("fa", "salam"));
    }

    @Test public void theAutoDirectionThenGoesToEnglish() {
        assertEquals("en", Translate.pick("auto", Translate.arabicScript("fa", "سلام")));
    }
}
