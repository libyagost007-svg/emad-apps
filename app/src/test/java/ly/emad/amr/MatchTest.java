package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class MatchTest {
    @Test public void arabicAndEnglishNames() {
        assertEquals(Match.skeleton("Khaled"), Match.skeleton("خالد"));
        assertEquals(Match.skeleton("Mohamed"), Match.skeleton("محمد"));
        assertEquals(Match.skeleton("Ahmed"), Match.skeleton("أحمد"));
        assertTrue(Match.score("خالد", "Khaled Alsharif") >= 60);
        assertTrue(Match.score("خالد", "خالد الشريف") >= 80);
        assertTrue(Match.score("حمودة", "حموده") >= 95);
        assertTrue(Match.score("ماما", "ماما") == 100);
        assertTrue(Match.score("وائل", "Wael Shanshan") >= 60);
        assertEquals(0, Match.score("سارة", "خالد"));
    }

    @Test public void contactSpanInSentence() {
        List<String> contacts = Arrays.asList("Khaled Alsharif", "محمد علي", "Mama", "Ahmed");
        assertEquals(1, Match.words(Cmd.words(Cmd.norm("خالد نتأخر")), 0, contacts));
        assertEquals(2, Match.words(Cmd.words(Cmd.norm("محمد علي وصلت")), 0, contacts));
        assertEquals(1, Match.words(Cmd.words(Cmd.norm("احمد باهي")), 0, contacts));
        assertEquals(0, Match.words(Cmd.words(Cmd.norm("نتأخر شوية")), 0, contacts));
    }

    @Test public void prefixedArabicNameStripped() {
        List<String> contacts = Arrays.asList("عبد العظيم", "بلال", "بشير");
        Cmd.Names n = (w, f) -> Match.words(w, f, contacts);
        assertEquals("عبد العظيم", Cmd.parse("اتصل بعبد العظيم", n, 0).get(0).who);
        assertEquals("عبد العظيم", Cmd.parse("ابعت لعبد العظيم وصلت", n, 0).get(0).who);
        assertEquals("بلال", Cmd.parse("دق على بلال", n, 0).get(0).who);
        assertEquals("بشير", Cmd.parse("كلم بشير", n, 0).get(0).who);
    }

    @Test public void parserUsesContactsInEnglish() {
        List<String> contacts = Arrays.asList("Khaled Alsharif", "Mama");
        Cmd c = Cmd.parse("ابعت لخالد على الواتس إني نتأخر", (n, f) -> Match.words(n, f, contacts), System.currentTimeMillis()).get(0);
        assertEquals("خالد", c.who);
        assertEquals("نتأخر", c.text);
    }
}
