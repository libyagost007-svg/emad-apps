package ly.emad.midad.text;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** 3.1: the words of the field he is writing in count first (his words: «يعرف كلمة الاولي شن تخص ويتوقع عليها»). */
public class ContextTest {
    @Test public void contextWordsSkipTheLastOnes() {
        List<String> l = Engine.contextWords("السلام عليكم يا حارس ", 0);
        assertEquals(4, l.size());
        assertEquals(3, Engine.contextWords("السلام عليكم يا حارس", 1).size());
        assertTrue(Engine.contextWords("", 1).isEmpty());
    }

    @Test public void originalSpelling() {
        assertEquals("الحارس", Engine.originalOf("مشيت عند الحارس وجيت", ly.emad.midad.text.Norm.loose("الحارس")));
        assertEquals("zz", Engine.originalOf("ما فيش", "zz"));
    }
}
