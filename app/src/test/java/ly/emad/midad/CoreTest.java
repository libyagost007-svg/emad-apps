package ly.emad.midad;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CoreTest {
    private static Dict real(String lang) throws Exception {
        java.io.File f = new java.io.File("src/main/assets/dict_" + lang + ".txt");
        if (!f.exists()) f = new java.io.File("app/src/main/assets/dict_" + lang + ".txt");
        return Dict.load(new InputStreamReader(new java.io.FileInputStream(f), StandardCharsets.UTF_8));
    }

    @Test public void prefixSuggestions() throws Exception {
        Dict d = Dict.load(new StringReader("السلام\t100\nالسلامة\t50\nالسعر\t80\nسلام\t200\n"));
        List<String> s = d.suggest("السل", null, 3);
        assertEquals("السلام", s.get(0));
        assertTrue(s.contains("السلامة"));
        assertFalse(s.contains("السعر"));
    }

    @Test public void realDictionaries() throws Exception {
        Dict ar = real("ar"), en = real("en");
        assertTrue(ar.size() > 30000);
        assertTrue(en.size() > 20000);
        assertTrue(ar.suggest("مر", null, 3).contains("مرحبا") || ar.suggest("مرح", null, 3).contains("مرحبا"));
        assertTrue(en.suggest("hel", null, 3).contains("hello"));
        assertTrue(ar.contains("توا"));   // كلمات ليبية
        assertTrue(ar.contains("باهي"));
    }

    @Test public void hamzaLoose() throws Exception {
        Dict d = Dict.load(new StringReader("إسم\t10\nأحمد\t50\n"));
        assertTrue(d.suggest("اسم", null, 3).contains("إسم"));
        assertTrue(d.suggest("احم", null, 3).contains("أحمد"));
    }

    @Test public void learningAndNextWord() throws Exception {
        Dict d = Dict.load(new StringReader("صباح\t10\nالخير\t5\nالنور\t5\n"));
        d.learn("الخير", "صباح");
        d.learn("الخير", "صباح");
        assertEquals("الخير", d.suggest("", "صباح", 3).get(0));
        d.learn("زعما", null);
        assertTrue(d.suggest("زع", null, 3).contains("زعما"));
    }

    @Test public void englishCorrection() throws Exception {
        Dict en = real("en");
        assertEquals("the", en.correction("teh"));
        assertEquals("receive", en.correction("recieve"));
        assertNull(en.correction("hello"));
    }

    @Test public void shortcuts() {
        Map<String, String> m = new HashMap<>();
        for (String[] s : Text.DEFAULT_SHORTCUTS) m.put(s[0], s[1]);
        assertEquals("السلام عليكم ورحمة الله وبركاته", Text.expand(m, "سع"));
        assertNull(Text.expand(m, "مرحبا"));
    }

    @Test public void words() {
        assertEquals("عليكم", Text.currentWord("السلام عليكم"));
        assertEquals("", Text.currentWord("السلام "));
        assertEquals("السلام", Text.previousWord("السلام عل"));
        assertEquals("السلام", Text.previousWord("السلام "));
        assertEquals("١٢٣", Text.arabicDigits("123"));
    }

    @Test public void otp() {
        assertEquals("482913", Text.otp("رمز التحقق الخاص بك هو 482913"));
        assertEquals("7731", Text.otp("Your verification code is 7731."));
        assertNull(Text.otp("تم خصم 50.000 د.ل من حسابكم"));
    }

    @Test public void layouts() {
        assertEquals(11, Layouts.arabic().get(0).size());
        assertEquals(10, Layouts.english().get(0).size());
        assertTrue(Layouts.more("ا").contains("أ"));
        assertTrue(Layouts.more("ل").contains("لا"));
    }
}
