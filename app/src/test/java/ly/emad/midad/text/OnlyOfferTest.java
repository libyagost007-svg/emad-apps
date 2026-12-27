package ly.emad.midad.text;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.TextLogic;

/** 3.1.16 his words «نبيش يصحح لما نضغط سبيس نبيه يقترح فقط»: the word stays as he typed it, its right spelling is only offered,
 *  while he types it and right after he ends it. The keys here do what Keyboard does (doSpace, onText, onPick, swapLast). */
public class OnlyOfferTest {
    @BeforeClass public static void load() throws Exception { if (EngineTest.AR == null) EngineTest.load(); }

    Engine e;
    EngineTest.Src src;
    SentenceTracker tr;
    StringBuilder text;

    @Before public void setUp() {
        e = NextWordTest.engine();
        src = new EngineTest.Src().put(Prefs.SUG_COUNT, 3).put(Prefs.EMOJI_SUG, false);
        tr = new SentenceTracker(e);
        tr.field(true);
        text = new StringBuilder();
    }

    List<Suggester.Sug> bar() { List<Suggester.Sug> l = e.suggest(src, text, "ar"); tr.seen(text); return l; }

    Suggester.Sug fix() { for (Suggester.Sug s : bar()) if (s.kind == Suggester.Sug.CORRECTION) return s; return null; }

    void type(String s) {
        for (int i = 0; i < s.length(); i++) {
            String c = s.substring(i, i + 1);
            if (" ".equals(c) || TextLogic.isEndPunct(c)) {
                String w = TextLogic.currentWord(text);
                if (!w.isEmpty()) tr.word(text.toString(), e.typed(w, "ar"));
            }
            text.append(c);
            bar();
        }
    }

    /** One tap on the offered spelling. */
    void tap(Suggester.Sug s) {
        if (s.data != null) {
            String done = s.data + s.full;
            assertTrue(text.toString().endsWith(done));
            text.setLength(text.length() - done.length());
            e.picked(src, s.data, s.text, "ar");
            tr.word(text + s.text, false);
            text.append(s.text).append(s.full);
        } else {
            String w = TextLogic.currentWord(text);
            text.setLength(text.length() - w.length());
            e.picked(src, w, s.text, "ar");
            tr.word(text + s.text, true);
            text.append(s.text).append(' ');
        }
        bar();
    }

    @Test public void theWordStaysAndTheRightOneIsOffered() {
        String[][] p = {{"مرحبت", "مرحبا"}, {"خارس", "حارس"}, {"المشكلع", "المشكلة"}, {"صباخ", "صباح"}, {"recieve", "receive"}, {"Teh", "The"}};
        for (String[] w : p) {
            setUp();
            type(w[0] + " ");
            assertEquals(w[0] + " ", text.toString());
            Suggester.Sug f = fix();
            assertNotNull(w[0], f);
            assertEquals(w[1], f.text);
            assertEquals("the word he left", w[0], f.data);
            tap(f);
            assertEquals(w[1] + " ", text.toString());
            assertNull("nothing more to offer", fix());
        }
    }

    @Test public void offeredWhileTypingToo() {
        type("مرحبت");
        Suggester.Sug f = fix();
        assertEquals("مرحبا", f.text);
        assertNull(f.data);
        tap(f);
        assertEquals("مرحبا ", text.toString());
        // a word that also starts rare words («خارس» → «خارسين») gets it as well
        setUp();
        type("قال خارس");
        assertEquals("حارس", fix().text);
    }

    @Test public void punctuationKeepsTheWordAndItself() {
        for (String end : new String[]{".", "،", "؟", "!", ". ", "، "}) {
            setUp();
            type("شفت خارس" + end);
            assertEquals("شفت خارس" + end, text.toString());
            Suggester.Sug f = fix();
            assertNotNull("after «" + end + "»", f);
            tap(f);
            assertEquals("شفت حارس" + end, text.toString());
        }
    }

    @Test public void onlyTheWordJustLeft() {
        type("شفت خارس اليوم ");
        assertNull("one word later it is no longer offered", fix());
        setUp();
        type("خارس  ");
        assertNull("two spaces: he went on", fix());
        assertEquals("", Engine.ending("كلمة"));
        assertEquals(" ", Engine.ending("كلمة "));
        assertEquals("؟ ", Engine.ending("كلمة؟ "));
        assertEquals("", Engine.ending(""));
    }

    @Test public void rightWordsGetNoOffer() {
        for (String w : new String[]{"الحوالة", "الحوالات", "حوالات", "حوالة", "مرحبا", "هلبا", "شنو", "باهي", "السيولة", "the", "because"}) {
            setUp();
            type(w);
            assertNull(w, fix());
            type(" ");
            assertNull(w + " + space", fix());
        }
        setUp();
        type("الحوا");
        List<String> l = EngineTest.texts(bar());
        assertTrue("«الحوالة» comes from its first letters: " + l, l.contains("الحوالة"));
    }

    @Test public void leftTwiceItIsHisWord() {
        type("المدقق ");
        assertEquals("المحقق", fix().text);
        // left once: it doesn't come back from its first letters (it may be a slip) …
        assertFalse(e.learn.isUserWord(Norm.loose("المدقق")));
        text.setLength(0);
        type("المدقق ");
        // … written again it is meant
        assertNull(fix());
        assertTrue(e.learn.isUserWord(Norm.loose("المدقق")));
        text.setLength(0);
        type("المد");
        assertEquals("المدقق", bar().get(0).text);
    }

    @Test public void aSlipSwappedIsForgotten() {
        type("نبي خارس ");
        tap(fix());
        type("توا ");
        text.setLength(0);
        tr.field(true);
        type("خار");
        assertFalse(EngineTest.texts(bar()).contains("خارس"));
        // the sentence knows the right word, not the slip
        text.setLength(0);
        type("نبي ");
        List<String> l = EngineTest.texts(bar());
        assertTrue(l.toString(), l.contains("حارس"));
        assertFalse(l.toString(), l.contains("خارس"));
        // and the slip is a first time again
        text.setLength(0);
        type("خارس ");
        assertNotNull(fix());
    }

    @Test public void theNextWordOfHisSentencesStaysFirst() {
        src.put(Prefs.SUG_COUNT, 3);
        type("نبي نكلم المدقق الداخلي اليوم ");
        text.setLength(0);
        tr.field(true);
        e.learn.undoubt(Norm.loose("المدقق"));      // still a possible slip
        type("نبي نكلم المدقق ");
        List<Suggester.Sug> l = bar();
        assertEquals("الداخلي", l.get(0).text);
        assertEquals("المحقق", l.get(1).text);
        assertEquals(Suggester.Sug.CORRECTION, l.get(1).kind);
        assertTrue(l.size() <= 3);
    }

    @Test public void theCountHoldsAndTheEmojiLeavesIt() {
        for (int n = 1; n <= 7; n++) {
            setUp();
            src.put(Prefs.SUG_COUNT, n).put(Prefs.EMOJI_SUG, true);
            type("خارس ");
            assertTrue(bar().size() <= n);
            assertNotNull("" + n, fix());
        }
    }

    @Test public void switchedOffNothingIsOffered() {
        src.put(Prefs.SUGGEST_FIX, false);
        type("مرحبت");
        assertNull(fix());
        type(" ");
        assertNull(fix());
        assertEquals("مرحبت ", text.toString());
    }

    @Test public void waitingWordsAreKeptOverARestart() {
        type("المدقق ");
        Engine e2 = NextWordTest.engine();
        e2.loadJson(e.saveJson());
        assertTrue("the second time, after a restart, is his word", e2.typed("المدقق", "ar"));
        // and «مسح ما تعلّمه» empties them
        type("خارس ");
        e.clearLearned(true);
        assertFalse(e.typed("خارس", "ar"));
    }

    @Test public void theWaitingListStaysSmall() {
        Learn l = new Learn();
        for (int i = 0; i < Learn.MAX_DOUBT + 50; i++) assertTrue(l.firstDoubt("w" + i));
        assertTrue("the oldest left", l.firstDoubt("w0"));
        assertFalse(l.firstDoubt("w" + (Learn.MAX_DOUBT + 49)));
    }
}
