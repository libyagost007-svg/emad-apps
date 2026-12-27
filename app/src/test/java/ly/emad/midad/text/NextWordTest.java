package ly.emad.midad.text;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import ly.emad.midad.core.Prefs;

/** 3.1.15 his words «كيبورد نبي فيه بعد نكتب جملة كاتبها قبل طول يطلعلي كلمة اللي بعدها» and his video: after «السلام عليكم ورحمة
 *  الله» the bar offered «فيك امين يفتح يعطيك معاك» and not «وبركاته». */
public class NextWordTest {
    @BeforeClass public static void load() throws Exception { if (EngineTest.AR == null) EngineTest.load(); }

    Engine e;
    EngineTest.Src src;
    SentenceTracker tr;
    StringBuilder text;
    boolean closed;         // a private field: the keyboard calls none of the learning

    @Before public void setUp() {
        e = engine();
        src = new EngineTest.Src().put(Prefs.SUG_COUNT, 6).put(Prefs.EMOJI_SUG, false);
        tr = new SentenceTracker(e);
        tr.field(true);
        text = new StringBuilder();
    }

    static Engine engine() {
        Engine e = new Engine();
        e.setLists(EngineTest.AR, EngineTest.EN);
        return e;
    }

    // ---- what the keyboard does, key by key
    List<String> bar() {
        List<String> l = new ArrayList<>();
        for (Suggester.Sug s : e.suggest(src, text, "ar")) l.add(s.text);
        tr.seen(text);
        return l;
    }

    void letters(String w) { for (char c : w.toCharArray()) { text.append(c); bar(); } }

    void space() {
        String w = ly.emad.midad.kb.TextLogic.currentWord(text);
        if (!w.isEmpty() && !closed) { e.typed(w, "ar"); tr.word(text.toString(), true); }
        text.append(' ');
        bar();
    }

    /** Types the words with a space after each but the last. */
    void type(String s) {
        String[] w = s.split(" ");
        for (int i = 0; i < w.length; i++) { letters(w[i]); if (i < w.length - 1) space(); }
    }

    void send() { tr.sent(null, text.length() > 0 && text.charAt(text.length() - 1) != ' '); text.setLength(0); bar(); }

    void message(String s) { type(s); send(); }

    List<String> after(String s) { text.setLength(0); text.append(s); List<String> l = bar(); text.setLength(0); tr.field(true); return l; }

    String first(String s) { List<String> l = after(s); return l.isEmpty() ? "" : l.get(0); }

    // ---- his video
    @Test public void hisVideoTheGreeting() {
        assertEquals("from the first use, before anything is learned", "وبركاته", first("السلام عليكم ورحمة الله "));
        assertEquals("ورحمة", first("السلام عليكم "));
        assertEquals("الله", first("السلام عليكم ورحمة "));
        src.put(Prefs.PHRASES, "[]");       // also when he deleted the ready phrase
        assertEquals("وبركاته", first("السلام عليكم ورحمة الله "));
        assertEquals("وبركاته", first("وعليكم السلام ورحمة الله "));
    }

    @Test public void aSentenceWrittenOnceComesBackWordByWord() {
        message("نبي نحول المرتبات للفرع الرئيسي قبل الخميس");
        String[] w = "نبي نحول المرتبات للفرع الرئيسي قبل الخميس".split(" ");
        StringBuilder b = new StringBuilder(w[0] + " ");
        for (int i = 1; i < w.length; i++) {
            assertEquals("after «" + b + "»", w[i], first(b.toString()));
            b.append(w[i]).append(' ');
        }
    }

    @Test public void theLastWordOfAMessageIsLearned() {
        message("توا جايك بعد الدوام");
        assertEquals("the word sent with no space after it", "الدوام", first("توا جايك بعد "));
    }

    @Test public void anUnknownLastWordIsLearnedWhenSentNotWhenLeft() {
        message("كلمني علي رقم زعبوطة");
        assertEquals("زعبوطة", first("كلمني علي رقم "));
        type("ابعتلي صورة المفتا");         // the field closes in the middle of «المفتاح»
        tr.left(true);
        assertFalse(after("ابعتلي صورة ").contains("المفتا"));
    }

    @Test public void twoSentencesWithTheSameWordDontMix() {
        message("صباح الخير يا حاج");
        message("مساء الخير يا شباب");
        assertEquals("حاج", first("صباح الخير يا "));
        assertEquals("شباب", first("مساء الخير يا "));
    }

    @Test public void theMoreUsedThenTheNewerComesFirst() {
        message("وصلت الحوالة امس");
        message("وصلت الحوالة امس");
        message("وصلت الحوالة اليوم");
        List<String> l = after("وصلت الحوالة ");
        assertEquals(Arrays.asList("امس", "اليوم"), l.subList(0, 2));
        message("وصلت الحوالة اليوم");
        assertEquals("the newer of two used the same", "اليوم", first("وصلت الحوالة "));
    }

    @Test public void theFirstLetterKeepsTheSentencesWord() {
        message("نبي نحول المرتبات للفرع الرئيسي");
        assertEquals("للفرع", first("نبي نحول المرتبات ل"));
        assertEquals("another letter: the usual words", false, "للفرع".equals(first("نبي نحول المرتبات ك")));
    }

    // ---- شن يصير لو
    @Test public void aNewSentenceGetsNothingFromHisSentences() {
        message("نبي نحول المرتبات للفرع الرئيسي");
        assertTrue("words never seen together, last word unknown: nothing", after("زعبوطة خنفشار ").isEmpty());
        assertFalse(after("شفت الرئيسي ").contains("للفرع"));
        assertTrue("an empty field: nothing", after("").isEmpty());
        assertTrue("a new line: nothing", after("نبي نحول\n").isEmpty());
    }

    @Test public void englishSentences() {
        message("Please find the attached report");
        assertEquals("attached", first("please find the "));
        assertEquals("report", first("Please find the attached "));
        message("خذ الملف من Google Drive توا");
        assertEquals("mixed", "drive", first("خذ الملف من Google "));
    }

    @Test public void numbersAreNeverKeptNorOffered() {
        message("رقم حسابي 001234567890 في الفرع");
        message("نتلاقو الساعة 5 مساء");
        for (String s : new String[]{"رقم حسابي ", "نتلاقو الساعة ", "رقم حسابي 0"})
            for (String w : after(s)) assertFalse(w, w.matches(".*[0-9٠-٩].*"));
        assertEquals("the word after a number, whatever the number", "مساء", first("نتلاقو الساعة 7 "));
        String all = new String(e.saveSentences(), java.nio.charset.StandardCharsets.UTF_8) + e.saveJson();
        assertFalse(all.contains("001234567890"));
        assertFalse(all.contains("1234"));
    }

    @Test public void codesAddressesAndLinksAreNeverKept() {
        message("كلمة السر Ab12cd34 متاعي");
        message("ابعتها علي someone@example.com اليوم");
        message("شوف https://example.com/a?token=zzz فيه");
        String all = new String(e.saveSentences(), java.nio.charset.StandardCharsets.UTF_8);
        for (String s : new String[]{"ab12", "Ab12", "someone", "example", "token", "zzz"}) assertFalse(s, all.contains(s));
    }

    @Test public void aPrivateFieldTeachesNothing() {
        tr.field(false);
        closed = true;
        message("هذا كلام في خانة سرية جدا");
        byte[] b = e.saveSentences();
        assertEquals("nothing kept", engine().saveSentences().length, b.length);
        assertFalse(after("كلام في خانة ").contains("سرية"));
    }

    @Test public void deletedWordsAreNotLearnedAsTheyWere() {
        type("نبي نحول المرتبط");
        space();
        for (int i = 0; i < 2; i++) text.setLength(text.length() - 1);     // ⌫ ⌫, then the right ending
        bar();
        letters("ات");
        space();
        type("توا");
        send();
        List<String> l = after("نبي نحول ");
        assertEquals("المرتبات", l.get(0));
        // the pair «نحول → المرتبط» of the old one-word way may stay lower down; the sentence itself has the right word
        assertEquals("توا", first("نبي نحول المرتبات "));
    }

    @Test public void aMessageHeDeletedTeachesNoLastWord() {
        type("بكرا نعطيك المفتاح");
        tr.drop();
        text.setLength(0);
        assertFalse(after("بكرا نعطيك ").contains("المفتاح"));
    }

    @Test public void pastedTextTeachesNothing() {
        text.append("هذا نص ملصوق من مكان تاني ");
        bar();
        letters("باهي");
        send();
        assertFalse(after("هذا نص ملصوق ").contains("من"));
    }

    @Test public void acrossACommaYesAcrossAFullStopNo() {
        message("مرحبا، كيف حالك اليوم");
        assertEquals("حالك", first("مرحبا، كيف "));
        type("وصلت. شكرا جزيلا");
        send();
        assertTrue(after("وصلت. ").isEmpty());
        assertEquals("جزيلا", first("وصلت. شكرا "));
    }

    @Test public void switchedOff() {
        message("نبي نحول المرتبات للفرع");
        src.put(Prefs.NEXT_WORD, false);
        assertTrue(after("نبي نحول ").isEmpty());
        assertTrue(after("السلام عليكم ").isEmpty());
        int n = e.follow.size();
        message("كلام جديد وهو مطفي توا");
        assertEquals("nothing learned while it is off", n, e.follow.size());
        src.put(Prefs.NEXT_WORD, true);
        assertEquals("what was learned before is back", "المرتبات", first("نبي نحول "));
    }

    @Test public void clearing() {
        message("نبي نحول المرتبات زعبوطة");
        e.clearLearned(false);
        assertFalse(after("نبي نحول ").contains("المرتبات"));
        assertEquals("his words stay when only the sentences go", "زعبوطة", first("زع"));
        assertEquals("his saved phrases stay", "وبركاته", first("السلام عليكم ورحمة الله "));
        message("نبي نحول المرتبات زعبوطة");
        e.clearLearned(true);
        assertFalse(after("زع").contains("زعبوطة"));
        assertEquals(0, e.follow.size());
    }

    @Test public void aWordTakenOutOfTheBarLeavesTheSentences() {
        message("نبي نحول المرتبات للفرع");
        e.forget("المرتبات");
        assertFalse(after("نبي نحول ").contains("المرتبات"));
        assertEquals("the rest of the sentence stays", "للفرع", first("نبي نحول المرتبات "));
    }

    @Test public void savedAndLoaded() {
        message("نبي نحول المرتبات للفرع الرئيسي");
        byte[] b = e.saveSentences();
        Engine x = engine();
        x.loadSentences(b);
        e = x;
        assertEquals("المرتبات", first("نبي نحول "));
        // a cut or broken file is ignored, never a crash
        for (int n : new int[]{0, 3, 15, 16, 40, b.length - 1}) { Engine y = engine(); y.loadSentences(Arrays.copyOf(b, n)); assertEquals(0, y.follow.size()); }
        byte[] bad = b.clone();
        bad[0] ^= 1;
        Engine z = engine();
        z.loadSentences(bad);
        assertEquals(0, z.follow.size());
    }

    @Test public void theLimitHoldsAndKeepsWhatHeUses() {
        for (int i = 0; i < 6; i++) message("نبي نحول المرتبات للفرع الرئيسي");
        Random r = new Random(5);
        StringBuilder s = new StringBuilder();
        long t0 = System.nanoTime();
        for (int k = 0; k < 12000; k++) {
            List<String> t = new ArrayList<>(Arrays.asList("^", "w" + r.nextInt(3000), "w" + r.nextInt(3000), "w" + r.nextInt(3000)));
            for (int i = 2; i < 4; i++) e.follow.learn(t, i, t.get(i));
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("never past the limit: " + e.follow.size(), e.follow.size() <= Follow.MAX + Follow.MAX / 8);
        int bytes = e.saveSentences().length;
        assertTrue("file " + bytes, bytes < 520_000);
        assertEquals("a sentence he repeats survives", "المرتبات", first("نبي نحول "));
        System.out.println("next-word: 24000 words learned in " + ms + " ms, " + e.follow.size() + " places, file " + bytes / 1024 + " KB");
    }

    @Test public void theLookupIsFast() {
        for (int i = 0; i < 300; i++) message("جملة رقم معينة فيها كلام عادي مكرر");
        text.append("جملة رقم معينة فيها ");
        for (int i = 0; i < 2000; i++) e.suggest(src, text, "ar");
        long t0 = System.nanoTime();
        for (int i = 0; i < 2000; i++) e.suggest(src, text, "ar");
        double us = (System.nanoTime() - t0) / 2000 / 1000.0;
        System.out.println("next-word: one suggestion " + us + " µs");
        assertTrue(us + " µs", us < 3000);
    }

    @Test public void aCutTextDoesNotStartASentence() {
        StringBuilder b = new StringBuilder();
        while (b.length() < 400) b.append("كلام ");
        String all = b + "نبي نحول";
        Tokens t = Tokens.of(all.substring(all.length() - SentenceTracker.READ), SentenceTracker.LOOK);
        assertNotEquals("^", t.keys.get(0));
        assertEquals("كلام", t.keys.get(0));
        assertEquals("^", Tokens.of("نبي نحول", SentenceTracker.LOOK).keys.get(0));
    }

    // ---- fields
    @Test public void privateFields() {
        int text = 0x1;
        assertTrue(FieldRules.teaches(true, text, "اكتب رسالة", null, "input"));
        assertTrue(FieldRules.teaches(true, 0x1 | 0x4000 | 0x20000, "Message", null, "entry"));
        assertTrue(FieldRules.teaches(true, text, "Shipping notes", null, "shippingNotes"));
        assertTrue("the test keyboard in the settings", FieldRules.teaches(false, 0, null, null, null));
        for (String h : new String[]{"كلمة المرور", "الرقم السري", "رمز التحقق", "رقم البطاقة", "رقم الحساب", "CVV", "Card number", "Enter PIN", "One-time code", "IBAN"})
            assertFalse(h, FieldRules.teaches(true, text, h, null, null));
        for (String n : new String[]{"et_password", "com.bank:id/cardNumber", "otp_input", "userPin", "cvv2", "accountNumber"})
            assertTrue(n, FieldRules.isPrivate(text, null, null, n));
        for (String n : new String[]{"spinner", "opinion", "discard_note", "message", "search_src_text"}) assertFalse(n, FieldRules.isPrivate(text, null, null, n));
        for (int t : new int[]{0x81, 0x91, 0xe1, 0x12, 0x2, 0x3, 0x21, 0xd1, 0x11, 0x80001}) assertFalse(Integer.toHexString(t), FieldRules.teaches(true, t, null, null, null));
    }
}
