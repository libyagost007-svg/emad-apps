package ly.emad.midad.text;

import static org.junit.Assert.*;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

/** 3.1.6: emoji and flags for the word just typed. */
public class EmojiSuggestTest {
    static EmojiSuggest em;

    @BeforeClass public static void load() throws Exception {
        File a = new File("src/main/assets/tools");
        try (InputStreamReader kw = new InputStreamReader(new FileInputStream(new File(a, "emoji_kw.txt")), StandardCharsets.UTF_8);
             InputStreamReader e = new InputStreamReader(new FileInputStream(new File(a, "emoji.txt")), StandardCharsets.UTF_8)) {
            em = EmojiSuggest.build(kw, e);
        }
    }

    private static String one(String before) {
        List<String> l = em.find(before, 1);
        return l.isEmpty() ? null : l.get(0);
    }

    @Test public void countryNameShowsItsFlag() {
        assertEquals("🇱🇾", one("ليبيا"));
        assertEquals("🇱🇾", one("انا من ليبيا "));
        assertEquals("🇪🇬", one("مصر"));
        assertEquals("🇩🇿", one("الجزائر"));
        assertEquals("🇩🇿", one("جزائر"));
        assertEquals("🇯🇴", one("الاردن"));       // written without the hamza
        assertEquals("🇪🇬", one("egypt"));
        assertEquals("🇫🇷", one("France"));
    }

    @Test public void phraseBeforeWord() {
        assertEquals("🇸🇸", one("جنوب السودان"));
        assertEquals("🇸🇩", one("السودان"));
        assertNotNull(one("صباح الخير"));
    }

    @Test public void nearSpelling() {
        assertEquals("🇱🇾", one("ليبيت"));        // one wrong letter
        assertEquals("🇱🇾", one("ليبا"));         // one missing letter
        assertEquals("🇹🇷", one("تركبا"));
        assertEquals("🇮🇹", one("ايطالبا"));
        assertEquals("🇮🇹", one("itlay"));         // swapped letters
        assertNull(one("مصز"));                    // short words are never guessed
    }

    @Test public void englishEmojiNames() {
        assertNotNull(one("pizza"));
        assertNotNull(one("heart"));
        assertNull(one("with"));                   // a word too common in emoji names
    }

    @Test public void onlyRightAfterTheWord() {
        assertNull(one("ليبيا  "));               // two spaces: he moved on
        assertNull(one(""));
        assertNull(one("   "));
    }

    @Test public void panelSearch() {
        assertTrue(em.search("ليب", 5).contains("🇱🇾"));           // a start is enough
        assertEquals("🇱🇾", em.search("ليبيا", 5).get(0));
        assertTrue(em.search("قلب", 5).size() > 0);
        assertTrue(em.search("heart", 10).contains("❤️"));
        assertTrue(em.search("hea", 10).size() > 0);
        assertTrue(em.search("خير", 10).size() > 0);              // a word inside «صباح الخير»
        assertTrue(em.search("ايطالبا", 5).contains("🇮🇹"));      // near spelling
        assertTrue(em.search("", 5).isEmpty());
        assertTrue(em.search("ظظظظظظ", 5).isEmpty());
        assertTrue(em.search("ل", 30).size() <= 30);
        java.util.List<String> r = em.search("a", 24);
        assertEquals(new java.util.HashSet<>(r).size(), r.size());   // each emoji once
    }

    @Test public void fastEnough() {
        String[] words = {"ليبيا", "كتاب", "ايطالبا", "مرحبا", "the", "programming", "صديقي", "السلام عليكم"};
        long t = System.nanoTime();
        for (int i = 0; i < 2000; i++) { em.find(words[i % words.length], 1); em.search(words[i % words.length].substring(0, 2), 24); }
        long perCall = (System.nanoTime() - t) / 2000;
        assertTrue("one lookup took " + perCall / 1000 + " µs", perCall < 2_000_000);
    }
}
