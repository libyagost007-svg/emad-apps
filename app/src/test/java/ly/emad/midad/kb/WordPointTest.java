package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Test;

/** 3.1.6: the cursor to the word's start, middle or end, and the word that «نسخ الكلمة» and «قص الكلمة» take. */
public class WordPointTest {
    private static int at(String before, String after, int where) {
        int[] w = TextLogic.wordAround(before, after);
        return TextLogic.wordPoint(before, after, w, where);
    }

    @Test public void cursorAtTheEnd() {
        String b = "مرحبا يا صديقي";
        assertEquals(-5, at(b, "", 0));   // start of «صديقي»
        assertEquals(-2, at(b, "", 1));   // between «صدي» and «قي»
        assertEquals(0, at(b, "", 2));
    }

    @Test public void cursorInsideTheWord() {
        assertEquals(-3, at("hel", "lo world", 0));
        assertEquals(0, at("hel", "lo world", 1));
        assertEquals(2, at("hel", "lo world", 2));
    }

    @Test public void middleKeepsHarakatWithTheirLetter() {
        String b = "كَتَبَ";   // three letters, each with a haraka
        int mid = at(b, "", 1);
        assertEquals(-2, mid);            // after «كَ» and its haraka, never between a letter and its haraka
    }

    @Test public void middleNeverSplitsAnEmojiOrSurrogate() {
        int mid = at("a\uD835\uDC00b", "", 1);   // a letter outside the BMP in the middle
        assertTrue(mid == -1 || mid == -3);
    }

    @Test public void afterASpaceTakesThePreviousWord() {
        int[] w = TextLogic.wordAround("مرحبا ", "");
        assertArrayEquals(new int[]{-6, -1}, w);
        assertEquals(-6, TextLogic.wordPoint("مرحبا ", "", w, 0));
        assertEquals(-1, TextLogic.wordPoint("مرحبا ", "", w, 2));
    }
}
