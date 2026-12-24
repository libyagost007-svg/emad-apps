package ly.emad.midad.text;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import ly.emad.midad.core.Prefs;

/** The suggestion engine on the real word lists of app/src/main/assets. */
public class EngineTest {
    static Lex AR, EN;
    static final String SALAM = "السلام عليكم ورحمة الله وبركاته";

    static File assets() {
        for (String p : new String[]{"app/src/main/assets", "src/main/assets", "../app/src/main/assets"}) {
            File f = new File(p);
            if (new File(f, "dict_ar.txt").isFile()) return f;
        }
        throw new AssertionError("assets not found from " + new File(".").getAbsolutePath());
    }

    static Reader r(String n) throws Exception {
        return new InputStreamReader(new FileInputStream(new File(assets(), n)), StandardCharsets.UTF_8);
    }

    @BeforeClass public static void load() throws Exception {
        AR = Lex.build(r("dict_ar.txt"), r("dict_ly.txt"));
        EN = Lex.build(r("dict_en.txt"), null);
        AR.warm();
        EN.warm();
    }

    /** A settings source backed by a map (missing keys give the default, like the real one). */
    static final class Src implements Prefs.Src {
        final Map<String, Object> m = new HashMap<>();
        Src put(String k, Object v) { m.put(k, v); return this; }
        @Override public String s(String k, String d) { Object v = m.get(k); return v instanceof String ? (String) v : d; }
        @Override public int i(String k, int d) { Object v = m.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public boolean b(String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
    }

    Engine e;
    Src src;

    @Before public void setUp() {
        e = new Engine();
        e.setLists(AR, EN);
        src = new Src();
    }

    static List<String> texts(List<Suggester.Sug> l) {
        List<String> out = new ArrayList<>();
        for (Suggester.Sug s : l) out.add(s.text);
        return out;
    }

    List<String> sug(String before) { return texts(e.suggest(src, before, "ar")); }

    String firstWord(String before) {
        for (Suggester.Sug s : e.suggest(src, before, "ar")) if (s.kind != Suggester.Sug.PHRASE) return s.text;
        return null;
    }

    /** What the keyboard does when he types word and then a space (the bar is refreshed after each letter). */
    void typeWord(String text, String word) {
        for (int i = 1; i <= word.length(); i++) e.suggest(src, text + word.substring(0, i), "ar");
        e.typed(word, "ar");
    }

    // ---------------------------------------------------------------- phrases
    @Test public void defaultPhraseFirst() {
        List<Suggester.Sug> l = e.suggest(src, "الس", "ar");
        assertEquals(SALAM, l.get(0).text);
        assertEquals(Suggester.Sug.PHRASE, l.get(0).kind);
        assertEquals(3, l.size());
        // after other text too, and the hamza / tatweel forms of the shortcut
        assertEquals(SALAM, sug("قلت له الس").get(0));
        assertEquals(SALAM, sug("ألس").get(0));
        assertEquals(SALAM, sug("الـس").get(0));
        // only the whole shortcut, not a part of it or a longer word
        assertFalse(sug("ال").contains(SALAM));
        assertFalse(sug("السل").contains(SALAM));
        // no other built-in shortcuts
        assertEquals(1, Phrases.parse(null).size());
    }

    @Test public void customPhrasesFromJson() {
        src.put(Prefs.PHRASES, "[{\"k\":\"صبح\",\"v\":\"صباح الخير يا غالي\"},{\"k\":\"brb\",\"v\":\"be right back\"},"
                + "{\"k\":\"صبح\",\"v\":\"صباح النور\"}]");
        List<Suggester.Sug> l = e.suggest(src, "صبح", "ar");
        assertEquals("صباح الخير يا غالي", l.get(0).text);
        assertEquals("صباح النور", l.get(1).text);
        assertEquals(Suggester.Sug.PHRASE, l.get(1).kind);
        assertEquals("be right back", sug("ok brb").get(0));
        // his list replaces the example
        assertFalse(sug("الس").contains(SALAM));
        // all deleted: no phrases at all
        src.put(Prefs.PHRASES, "[]");
        assertFalse(sug("صبح").contains("صباح النور"));
        assertFalse(sug("الس").contains(SALAM));
    }

    @Test public void phraseShortcutNeverCorrectedNorLearned() {
        assertEquals("مرحبا", e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        src.put(Prefs.PHRASES, "[{\"k\":\"مرحبت\",\"v\":\"مرحبتين بيك يا خوي\"}]");
        assertNull(e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        assertEquals("مرحبتين بيك يا خوي", sug("مرحبت").get(0));
        typeWord("", "مرحبت");
        assertFalse(e.learn.isUserWord(Norm.loose("مرحبت")));
        // the default shortcut is not learned as a word either
        src.m.remove(Prefs.PHRASES);
        typeWord("", "الس");
        assertFalse(e.learn.isUserWord("الس"));
    }

    @Test public void phrasesBeforeListsLoad() {
        Engine empty = new Engine();
        assertEquals(SALAM, texts(empty.suggest(src, "الس", "ar")).get(0));
        empty.picked(src, "مر", "مرحبا", "ar");
        assertEquals("مرحبا", texts(empty.suggest(src, "مر", "ar")).get(0));
        assertNull(empty.autocorrect(src, "مرحبت", "مرحبت", "ar"));
    }

    // ---------------------------------------------------------------- prefix learning
    @Test public void prefixLearningOrderAndPersistence() throws Exception {
        String first = firstWord("مر");
        assertNotNull(first);
        assertNotEquals("مريض", first);
        e.suggest(src, "مر", "ar");
        e.picked(src, "مر", "مريض", "ar");
        assertEquals("مريض", firstWord("مر"));
        assertEquals("مريض", firstWord("قال لي مر"));
        // two picks of another word beat one
        e.picked(src, "م", "مرة", "ar");
        e.picked(src, "مر", "مرة", "ar");
        assertEquals(Arrays.asList("مرة", "مريض"), sug("مر").subList(0, 2));
        // a tie: the newest pick wins
        e.picked(src, "مر", "مريض", "ar");
        assertEquals(Arrays.asList("مريض", "مرة"), sug("مر").subList(0, 2));
        // only words that start with what he typed
        assertNotEquals("مريض", firstWord("مرة"));
        assertEquals("مريض", firstWord("مري"));
        // the same first letters with hamza forms
        e.picked(src, "اس", "أسبوع", "ar");
        assertEquals("أسبوع", firstWord("اس"));
        assertEquals("أسبوع", firstWord("أس"));

        // persists through learn.json
        File dir = Files.createTempDirectory("midad").toFile();
        File f = new File(dir, "learn.json");
        LearnFile.write(f, e.saveJson());
        assertFalse(new File(dir, "learn.json.tmp").exists());
        Engine e2 = new Engine();
        e2.setLists(AR, EN);
        e2.loadJson(LearnFile.read(f));
        assertEquals(Arrays.asList("مريض", "مرة"), texts(e2.suggest(src, "مر", "ar")).subList(0, 2));
        assertEquals("أسبوع", texts(e2.suggest(src, "اس", "ar")).get(0));
        // what is learned after loading counts on top
        e2.picked(src, "مر", "مرة", "ar");
        e2.picked(src, "مر", "مرة", "ar");
        assertEquals("مرة", texts(e2.suggest(src, "مر", "ar")).get(0));
    }

    @Test public void prefixLearningUnderLongerPrefix() {
        e.picked(src, "مسا", "مساعدة", "ar");
        assertEquals(Arrays.asList("مس", "مسا"), Engine.pickKeys("مسا", "مساعدة"));
        assertEquals("مساعدة", firstWord("مس"));
        assertEquals("مساعدة", firstWord("مسا"));
    }

    @Test public void prefixLearningOff() {
        String before = firstWord("مر");
        src.put(Prefs.PREFIX_LEARN, false);
        e.picked(src, "مر", "مريض", "ar");
        assertEquals(before, firstWord("مر"));
        // 3.1.3: once it is on again, a word he wrote (picked or typed) comes back from its first letter
        src.put(Prefs.PREFIX_LEARN, true);
        assertEquals("مريض", firstWord("م"));
    }

    @Test public void phrasesStayBeforeLearnedWords() {
        e.picked(src, "ال", "السبت", "ar");
        List<Suggester.Sug> l = e.suggest(src, "الس", "ar");
        assertEquals(SALAM, l.get(0).text);
        assertEquals("السبت", l.get(1).text);
    }

    // ---------------------------------------------------------------- Libyan-aware autocorrect
    @Test public void libyanWordsNeverCorrected() {
        for (Boolean east : new Boolean[]{true, false}) for (Boolean west : new Boolean[]{true, false}) {
            src.put(Prefs.LY_EAST, east).put(Prefs.LY_WEST, west);
            for (String w : new String[]{"هلبا", "بالهي", "شنو", "توا", "باهي", "برشا", "هاضا", "علاش", "زعما", "نبو", "كيفاش",
                    "بالحوش", "وقلتله", "مازال", "توة", "شكون"})
                assertNull(w, e.autocorrect(src, w, w, "ar"));
        }
    }

    @Test public void typosFixed() {
        String[][] pairs = {{"مرحبت", "مرحبا"}, {"المشكلع", "المشكلة"}, {"الحمدالله", "الحمدلله"}, {"صباخ", "صباح"},
                {"سمحني", "سامحني"}, {"الدنيل", "الدنيا"}, {"teh", "the"}, {"Teh", "The"}, {"recieve", "receive"},
                {"becuase", "because"}, {"wrold", "world"}};
        for (String[] p : pairs) assertEquals(p[0], p[1], e.autocorrect(src, p[0], p[0], "ar"));
        // the bar shows the fix that space will make
        List<Suggester.Sug> l = e.suggest(src, "مرحبت", "ar");
        assertEquals("مرحبا", l.get(0).text);
        assertEquals(Suggester.Sug.CORRECTION, l.get(0).kind);
    }

    @Test public void autocorrectLeavesAlone() {
        // known words, hamza / ة spellings, short words, digits / mixed scripts, other first letter, acronyms, setting off
        for (String w : new String[]{"مدرسه", "اكثر", "السياره", "مسار", "فيي", "كتبتها", "في", "مر", "ab1", "مرحب1", "abcد",
                "NASA", "iPhone", "the", "dont", "xyzzyq"})
            assertNull(w, e.autocorrect(src, w, w, "ar"));
        src.put(Prefs.AUTOCORRECT, false);
        assertNull(e.autocorrect(src, "teh", "teh", "en"));
        assertFalse(texts(e.suggest(src, "teh", "en")).contains("the"));
    }

    @Test public void rejectedNeverCorrectedAgain() throws Exception {
        assertEquals("مرحبا", e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        e.rejected("مرحبت", "ar");
        assertNull(e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        assertEquals("the", e.autocorrect(src, "teh", "teh", "en"));
        e.rejected("teh", "en");
        assertNull(e.autocorrect(src, "teh", "teh", "en"));
        assertNull(e.autocorrect(src, "Teh", "Teh", "en"));
        Engine e2 = new Engine();
        e2.setLists(AR, EN);
        e2.loadJson(e.saveJson());
        assertNull(e2.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        assertNull(e2.autocorrect(src, "teh", "teh", "en"));
    }

    @Test public void hisWordsNeverCorrected() {
        assertEquals("مرحبا", e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
        typeWord("", "مرحبت");
        assertNull(e.autocorrect(src, "مرحبت", "مرحبت", "ar"));
    }

    // ---------------------------------------------------------------- counts and Libyan regions
    @Test public void sugCountRespected() {
        for (int n = 1; n <= 7; n++) {
            src.put(Prefs.SUG_COUNT, n);
            assertEquals(n, e.suggest(src, "ال", "ar").size());
            assertEquals(n, e.suggest(src, "الس", "ar").size());
            assertEquals(n, e.suggest(src, "th", "en").size());
        }
        src.put(Prefs.SUG_COUNT, 3);
        assertEquals(3, e.suggest(src, "ال", "ar").size());
        src.put(Prefs.SUG_COUNT, 0);
        assertEquals(1, e.suggest(src, "ال", "ar").size());
        src.put(Prefs.SUG_COUNT, 20);
        assertEquals(7, e.suggest(src, "ال", "ar").size());
        src.m.remove(Prefs.SUG_COUNT);
        assertEquals(3, e.suggest(src, "ال", "ar").size());
    }

    static boolean has(List<String> l, String w) { return l.contains(w); }

    @Test public void libyanRegions() {
        src.put(Prefs.SUG_COUNT, 7);
        // هاضا is an east-only word, برشا a west-only word, هلبا is both
        assertTrue(has(sug("هاض"), "هاضا"));
        assertTrue(has(sug("برش"), "برشا"));
        src.put(Prefs.LY_EAST, false);
        assertFalse(has(sug("هاض"), "هاضا"));
        assertTrue(has(sug("برش"), "برشا"));
        assertTrue(has(sug("هلب"), "هلبا"));
        src.put(Prefs.LY_EAST, true).put(Prefs.LY_WEST, false);
        assertTrue(has(sug("هاض"), "هاضا"));
        assertFalse(has(sug("برش"), "برشا"));
        assertTrue(has(sug("هلب"), "هلبا"));
        // east phrase «شنو بيك»: the next word only with the east on
        src.put(Prefs.LY_WEST, true);
        assertTrue(has(sug("شنو "), "بيك"));
        src.put(Prefs.LY_EAST, false);
        assertFalse(has(sug("شنو "), "بيك"));
        // a word he typed himself shows whatever the switches say
        src.put(Prefs.LY_EAST, false).put(Prefs.LY_WEST, false);
        typeWord("", "هاضا");
        assertTrue(has(sug("هاض"), "هاضا"));
    }

    // ---------------------------------------------------------------- his words and the next word
    @Test public void typedWordsRankHigher() {
        src.put(Prefs.SUG_COUNT, 3);
        assertFalse(has(sug("بنغ"), "بنغازينا"));
        typeWord("", "بنغازينا");
        typeWord("", "بنغازينا");
        assertTrue(has(sug("بنغ"), "بنغازينا"));
        // a rare dictionary word typed a few times moves up
        String rare = null;
        List<String> base = texts(e.suggest(new Src().put(Prefs.SUG_COUNT, 7), "مست", "ar"));
        rare = base.get(base.size() - 1);
        assertFalse(has(sug("مست"), rare));
        for (int i = 0; i < 4; i++) typeWord("", rare);
        assertTrue(rare, has(sug("مست"), rare));
    }

    @Test public void nextWord() {
        // from the Libyan phrases
        assertEquals("عليكم", sug("السلام ").get(0));
        assertTrue(has(sug("يعطيك "), "الصحة"));
        // nothing for an unknown previous word, nothing right after a word, nothing after punctuation
        assertTrue(sug("كسكسي ").isEmpty());
        assertTrue(sug("").isEmpty());
        assertTrue(sug(" ").isEmpty());
        assertTrue(sug("السلام. ").isEmpty());
        // learned from what he wrote
        typeWord("", "عماد");
        typeWord("عماد ", "بكار");
        assertEquals("بكار", sug("عماد ").get(0));
        assertEquals("بكار", sug("قال عماد ").get(0));
        // a picked prediction is learned too (and after a pick with nothing typed)
        e.suggest(src, "ريت ", "ar");
        e.picked(src, "", "الصورة", "ar");
        assertEquals("الصورة", sug("ريت ").get(0));
        // the pair also lifts the word while he types it
        assertEquals("بكار", firstWord("عماد ب"));
    }

    @Test public void englishCase() {
        assertEquals(Arrays.asList("the", "that", "this"), texts(e.suggest(src, "th", "en")));
        assertEquals(Arrays.asList("The", "That", "This"), texts(e.suggest(src, "Th", "en")));
        assertEquals(Arrays.asList("THE", "THAT", "THIS"), texts(e.suggest(src, "TH", "en")));
        assertEquals("I", Norm.matchCase("", "i"));
        assertEquals("The", e.autocorrect(src, "Teh", "Teh", "en"));
        // English words in the Arabic layout too: the script decides the list
        assertEquals("the", texts(e.suggest(src, "th", "ar")).get(0));
    }

    @Test public void neverOffersWhatHeTyped() {
        for (String w : new String[]{"في", "مرحبا", "the"}) assertFalse(w, has(texts(e.suggest(src, w, "ar")), w));
    }

    // ---------------------------------------------------------------- speed
    @Test public void suggestIsFast() {
        Random rnd = new Random(1);
        List<String> prefixes = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            Lex lx = i % 3 == 0 ? EN : AR;
            String w = lx.word[rnd.nextInt(lx.size())];
            prefixes.add(w.substring(0, 1 + rnd.nextInt(Math.min(4, w.length()))));
        }
        prefixes.addAll(Arrays.asList("ا", "ال", "م", "s", "a", "الس", "السلام ", "the "));
        for (int i = 0; i < 2000; i++) e.picked(src, "", AR.word[rnd.nextInt(AR.size())], "ar"); // a well-used keyboard
        for (String p : prefixes) e.suggest(src, p, "ar"); // warm up
        long[] t = new long[prefixes.size()];
        for (int i = 0; i < t.length; i++) {
            long t0 = System.nanoTime();
            e.suggest(src, "كلام قبل " + prefixes.get(i), "ar");
            t[i] = System.nanoTime() - t0;
        }
        Arrays.sort(t);
        long p99 = t[(int) (t.length * 0.99)], sum = 0;
        for (long x : t) sum += x;
        double meanMs = sum / 1e6 / t.length, p99Ms = p99 / 1e6, maxMs = t[t.length - 1] / 1e6;
        System.out.printf("suggest(): mean %.3f ms, p99 %.3f ms, max %.3f ms over %d calls%n", meanMs, p99Ms, maxMs, t.length);
        assertTrue("mean " + meanMs, meanMs < 1.0);
        assertTrue("p99 " + p99Ms, p99Ms < 3.0);
        // autocorrect on space
        long a0 = System.nanoTime();
        int n = 0;
        for (String w : new String[]{"مرحبت", "المشكلع", "الحمدالله", "becuase", "wrold", "كتبتهاا", "السلاك"}) for (int k = 0; k < 20; k++) {
            e.autocorrect(src, w, w, "ar");
            n++;
        }
        double acMs = (System.nanoTime() - a0) / 1e6 / n;
        System.out.printf("autocorrect(): mean %.3f ms%n", acMs);
        assertTrue("autocorrect " + acMs, acMs < 3.0);
    }

    @Test public void loadTime() throws Exception {
        long t0 = System.nanoTime();
        Lex a = Lex.build(r("dict_ar.txt"), r("dict_ly.txt"));
        Lex b = Lex.build(r("dict_en.txt"), null);
        a.warm();
        b.warm();
        System.out.printf("lists: %d + %d words in %.0f ms%n", a.size(), b.size(), (System.nanoTime() - t0) / 1e6);
        assertTrue(a.size() > 40000 && b.size() > 29000);
    }

    // ------------------------------------------------------------------ 3.1: the field he is writing in counts first
    @Test public void hisCaseKharisToHaris() {
        // his example: «حارس» typed as «خارس» is fixed …
        String fix = e.autocorrect(src, "خارس", "مشيت عند خارس", "ar");
        assertEquals("حارس", fix);
        // … but «خارس» already written earlier in the same text is meant: it stays
        assertNull(e.autocorrect(src, "خارس", "قال خارس كلمة، وخارس", "ar"));
    }

    @Test public void nextWordFromThisField() {
        // «باهي» followed «تمام» earlier in this field: after «تمام» it comes first
        List<String> l = sug("تمام باهي نشوفك، تمام ");
        assertFalse(l.isEmpty());
        assertEquals("باهي", l.get(0));
    }

    @Test public void completionFromThisField() {
        // «حوشنا» was written before (not a list word): its first letters bring it back
        List<String> l = sug("نبي نمشي حوشنا اليوم، وبعدين حوش");
        assertTrue(l.toString(), l.contains("حوشنا"));
    }

    /** 3.1.3 his words «لما نكتب كلمة … مرة ثانية مجرد نكتب اول حرف يطلعلي الكلمة ف مقترحات». */
    @Test public void aWordTypedOnceComesFromItsFirstLetter() {
        e.typed("بكارو", "ar");
        assertEquals("بكارو", sug("ب").get(0));
        e.typed("Duetly", "en");
        assertEquals("Duetly", texts(e.suggest(src, "D", "en")).get(0));
        // the newest of his words with that letter comes first; the third place stays for the dictionary
        e.typed("بنغازيات", "ar");
        List<String> l = sug("ب");
        assertEquals(Arrays.asList("بنغازيات", "بكارو"), l.subList(0, 2));
        assertEquals(3, l.size());
        // held in the bar: out of his words until he types it again
        e.forget("بكارو");
        assertFalse(sug("ب").contains("بكارو"));
        e.typed("بكارو", "ar");
        assertTrue(sug("ب").contains("بكارو"));
    }
}
