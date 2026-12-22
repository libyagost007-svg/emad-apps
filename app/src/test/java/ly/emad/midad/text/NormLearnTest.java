package ly.emad.midad.text;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

public class NormLearnTest {
    @Test public void norm() {
        assertEquals("مرحبا", Norm.norm("مَرْحَبًا"));
        assertEquals("مرحبا", Norm.norm("مرحـــبا"));
        assertEquals("hello", Norm.norm("HeLLo"));
        assertEquals("", Norm.norm(null));
    }

    @Test public void loose() {
        assertEquals(Norm.loose("اسم"), Norm.loose("إسم"));
        assertEquals(Norm.loose("مدرسه"), Norm.loose("مدرسة"));
        assertEquals(Norm.loose("على"), Norm.loose("علي"));
        assertEquals(Norm.loose("مسؤول"), Norm.loose("مسوول"));
        assertEquals(Norm.loose("آخر"), Norm.loose("اخر"));
    }

    @Test public void trigger() {
        assertEquals(Norm.trigger("الس"), Norm.trigger("ألس"));
        assertEquals(Norm.trigger("الس"), Norm.trigger("الـس"));
        assertEquals(Norm.trigger("الس"), Norm.trigger("إلس"));
        // only hamza/alef and tatweel: ة/ه and harakat still count
        assertNotEquals(Norm.trigger("سلامة"), Norm.trigger("سلامه"));
        assertNotEquals(Norm.trigger("الس"), Norm.trigger("السَ"));
        assertEquals("brb", Norm.trigger("BRB"));
    }

    @Test public void scripts() {
        assertTrue(Norm.isArabicWord("مرحبًا"));
        assertFalse(Norm.isArabicWord("مرحب1"));
        assertFalse(Norm.isArabicWord("abcد"));
        assertTrue(Norm.isLatinWord("Hello"));
        assertFalse(Norm.isLatinWord("don't"));
        assertTrue(Norm.learnable("don't"));
        assertFalse(Norm.learnable("a1"));
        assertFalse(Norm.learnable("م"));
    }

    @Test public void learnPruneAndJson() {
        Learn l = new Learn();
        for (int i = 0; i < Learn.MAX_USER + 1000; i++) l.typed("كلمة" + i);
        assertTrue(l.userCount() <= Learn.MAX_USER + Learn.MAX_USER / 8);
        String abc = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي";
        for (int i = 0; i < abc.length(); i++) l.pick(Collections.singletonList("مر"), "مر" + abc.charAt(i));
        assertTrue(l.picksFor("مر").size() <= Learn.MAX_PER_KEY);
        Learn back = new Learn();
        back.load(l.toJson());
        assertEquals(l.userCount(), back.userCount());
        assertEquals(l.picksFor("مر"), back.picksFor("مر"));
        back.load("not json");
        back.load(null);
        assertEquals(l.userCount(), back.userCount());
    }

    @Test public void learnLoadKeepsNewer() {
        Learn old = new Learn();
        old.pick(Arrays.asList("مر"), "مرة");
        Learn now = new Learn();
        now.pick(Arrays.asList("مر"), "مريض");   // learned before the file was read
        now.load(old.toJson());
        assertEquals(Arrays.asList("مريض", "مرة"), now.picksFor("مر")); // tie: the newer (unsaved) pick first
    }

    @Test public void learnFileAtomic() throws Exception {
        File dir = Files.createTempDirectory("midad").toFile();
        File f = new File(dir, "learn.json");
        assertNull(LearnFile.read(f));
        LearnFile.write(f, "{\"a\":1}");
        LearnFile.write(f, "{\"v\":2,\"x\":\"عربي\"}");
        assertEquals("{\"v\":2,\"x\":\"عربي\"}", LearnFile.read(f));
        assertFalse(new File(dir, "learn.json.tmp").exists());
        // a leftover temp file from a crash is ignored
        Files.write(new File(dir, "learn.json.tmp").toPath(), "{broken".getBytes(StandardCharsets.UTF_8));
        assertEquals("{\"v\":2,\"x\":\"عربي\"}", LearnFile.read(f));
    }
}
