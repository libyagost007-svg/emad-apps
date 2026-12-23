package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Test;

public class TextLogicTest {
    @Test public void currentWord() {
        assertEquals("wor", TextLogic.currentWord("hello wor"));
        assertEquals("th", TextLogic.currentWord("hi,th"));
        assertEquals("", TextLogic.currentWord("hello "));
        assertEquals("مرحبًا", TextLogic.currentWord("قال مرحبًا"));
        assertEquals("ال", TextLogic.currentWord("، ال"));
        assertEquals("don't", TextLogic.currentWord("I don't"));
        assertEquals("", TextLogic.currentWord(""));
        assertEquals("", TextLogic.currentWord(null));
    }

    @Test public void wordAround() {
        assertArrayEquals(new int[]{-3, 2}, TextLogic.wordAround("hel", "lo world"));
        assertArrayEquals(new int[]{-5, 0}, TextLogic.wordAround("hello", " world"));
        assertArrayEquals(new int[]{0, 5}, TextLogic.wordAround("hello ", "world"));
        // after spaces: the previous word, without the spaces
        assertArrayEquals(new int[]{-7, -2}, TextLogic.wordAround("hello  ", ""));
        // nothing before: the next word
        assertArrayEquals(new int[]{2, 4}, TextLogic.wordAround("", "  hi"));
        assertNull(TextLogic.wordAround("", ""));
        assertNull(TextLogic.wordAround("  ", " "));
        assertArrayEquals(new int[]{-4, 2}, TextLogic.wordAround("السل", "ام"));
    }

    @Test public void deleteLen() {
        assertEquals(1, TextLogic.deleteLen("abc"));
        assertEquals(1, TextLogic.deleteLen("بَ"));                  // the haraka alone
        assertEquals(2, TextLogic.deleteLen("a😀"));
        assertEquals(8, TextLogic.deleteLen("x👨‍👩‍👧"));           // family: ZWJ sequence
        assertEquals(4, TextLogic.deleteLen("🇱🇾"));                // flag
        assertEquals(4, TextLogic.deleteLen("ok🇱🇾"));
        assertEquals(4, TextLogic.deleteLen("👍🏽"));                // skin tone
        assertEquals(2, TextLogic.deleteLen("❤️"));                 // VS16
        assertEquals(0, TextLogic.deleteLen(""));
    }

    @Test public void clusters() {
        assertEquals(2, TextLogic.clusterBefore("بَ"));
        assertEquals(3, TextLogic.clusterBefore("aبًّ"));
        assertEquals(2, TextLogic.clusterAfter("بَx"));
        assertEquals(1, TextLogic.clusterAfter("ab"));
        assertEquals(2, TextLogic.clusterAfter("😀a"));
        assertEquals(4, TextLogic.clusterAfter("🇱🇾x"));
        assertEquals(8, TextLogic.clusterAfter("👨‍👩‍👧x"));
        assertEquals(0, TextLogic.clusterAfter(""));
        assertEquals(0, TextLogic.clusterBefore(""));
    }

    @Test public void wordJumps() {
        assertEquals(7, TextLogic.wordBack("hello world  "));
        assertEquals(5, TextLogic.wordBack("hello"));
        assertEquals(7, TextLogic.wordForward("  hello world"));
        assertEquals(0, TextLogic.wordForward(""));
        assertEquals(3, TextLogic.wordBack("في بيت"));
        assertEquals(4, TextLogic.wordBack("في بيت "));
    }

    @Test public void direction() {
        assertEquals(1, TextLogic.rtlAt("مرحبا", ""));
        assertEquals(0, TextLogic.rtlAt("hello", ""));
        assertEquals(1, TextLogic.rtlAt("123 ", "سلام"));
        assertEquals(-1, TextLogic.rtlAt("123", "!!"));
        assertEquals(0, TextLogic.rtlAt("مرحبا hi ", ""));
        assertEquals(-2, TextLogic.logical(2, true));
        assertEquals(2, TextLogic.logical(2, false));
    }

    @Test public void punctuationAndDisplay() {
        assertTrue(TextLogic.isEndPunct("."));
        assertTrue(TextLogic.isEndPunct("؟"));
        assertTrue(TextLogic.isEndPunct("،"));
        assertFalse(TextLogic.isEndPunct("-"));
        assertFalse(TextLogic.isEndPunct(".."));
        // 3.1: a lone haraka shows alone (no tatweel line under it) and is centred by its ink
        assertEquals("َ", TextLogic.display("َ"));
        assertTrue(TextLogic.loneMark("ّ"));
        assertFalse(TextLogic.loneMark("بّ"));
        assertEquals("ـ", TextLogic.display("ـ"));
        assertEquals("أ", TextLogic.display("أ"));
    }

    @Test public void tatweelOnlyStretchesArabic() {
        assertTrue(TextLogic.canStretch("سلام"));       // after م
        assertTrue(TextLogic.canStretch("سلامـ"));      // after another ـ
        assertTrue(TextLogic.canStretch("بَ"));         // marks are skipped
        assertFalse(TextLogic.canStretch("hello"));     // English
        assertFalse(TextLogic.canStretch("123"));       // numbers
        assertFalse(TextLogic.canStretch(""));          // nothing before
        assertFalse(TextLogic.canStretch("كلمة "));     // after a space
        assertFalse(TextLogic.canStretch("دار"));       // ر does not join the next letter
        assertTrue(TextLogic.canStretch("على"));        // ى joins
    }

    @Test public void lastClusterKeepsWholeEmoji() {
        assertEquals(2, TextLogic.lastCluster("😄😄"));
        assertEquals("👍🏽".length(), TextLogic.lastCluster("x👍🏽"));
        assertEquals(1, TextLogic.lastCluster("ab"));
        assertEquals("👨‍👩‍👧".length(), TextLogic.lastCluster("a👨‍👩‍👧"));
        assertEquals("🇱🇾".length(), TextLogic.lastCluster("x🇱🇾"));
        assertEquals("بَ".length(), TextLogic.lastCluster("ابَ"));
        assertEquals(0, TextLogic.lastCluster(""));
    }

    @Test public void harakatShowOnADottedCircleInTheList() {
        assertEquals("\u25CC\u0651", TextLogic.onCircle("\u0651"));
        assertEquals("\u25CC\u064E", TextLogic.onCircle("\u064E"));
        assertEquals("أ", TextLogic.onCircle("أ"));
        assertEquals("ـ", TextLogic.onCircle("ـ"));
        assertEquals("!", TextLogic.onCircle("!"));
    }
}
