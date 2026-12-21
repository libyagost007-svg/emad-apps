package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** الفهرس لازم يعطي نفس نتيجة المطابقة الكاملة، وبسرعة مع آلاف الأسماء. */
public class NameIndexTest {
    static final String[] FIRST = {"محمد", "أحمد", "علي", "عبد الله", "عبد العظيم", "خالد", "سالم", "عمر", "يوسف", "إبراهيم", "Mohamed", "Ahmed", "Khaled", "Salem",
            "حمودة", "مصطفى", "طارق", "وائل", "بشير", "بلال", "سارة", "فاطمة", "مريم", "هند", "نور", "Omar", "Ali", "Youssef"};
    static final String[] LAST = {"الشريف", "بكار", "العبيدي", "المسماري", "الفيتوري", "البرعصي", "الحاسي", "Alsharif", "Bkkar", "", "الشغل", "المصرف"};

    static List<String> contacts(int n) {
        Random r = new Random(7);
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)] + (i % 7 == 0 ? " " + i : ""));
        l.addAll(Arrays.asList("عبد العظيم", "ماما", "الحاج سالم", "Khaled Alsharif"));
        return l;
    }

    @Test public void sameAnswersAsFullMatch() {
        List<String> c = contacts(600);
        NameIndex ix = new NameIndex(c);
        String[] sentences = {"خالد نتأخر", "عبد العظيم وصلت", "عبد الله الشريف باهي", "ماما صباح الخير", "الحاج سالم السلام", "احمد باهي",
                "نتأخر شوية", "وصلت البيت", "سارة البرعصي توا", "Khaled ok", "محمد الفيتوري", "طارق", "بشير المصرف كيف"};
        for (String s : sentences) {
            List<String> w = Cmd.words(Cmd.norm(s));
            assertEquals(s, Match.words(w, 0, c), ix.words(w, 0));
        }
    }

    /** من فيديو عماد: «اتصل بعبد العظيم» اتصل بـ«عبودي». */
    @Test public void videoCases() {
        List<String> c = Arrays.asList("عبدالعظيم", "عبودي", "وليد صميدة", "بلال", "ابوبكر الفيتوري");
        NameIndex ix = new NameIndex(c);
        Cmd.Names n = ix::words;
        Cmd call = Cmd.parse("اتصل بعبد العظيم", n, 0).get(0);
        assertEquals(Cmd.Type.CALL, call.type);
        assertEquals("عبد العظيم", call.who);
        assertEquals(96, Match.score("عبد العظيم", "عبدالعظيم"));
        assertTrue(Match.score("عبد العظيم", "عبودي") < 60);
        assertEquals("ابو بكر", Cmd.parse("دق على ابو بكر", n, 0).get(0).who);
        assertTrue(Match.score("ابو بكر", "ابوبكر الفيتوري") >= 80);
        // بدون «عبدالعظيم» في جهات الاتصال: ما يقصّش الاسم لـ«عبد»
        NameIndex only = new NameIndex(Arrays.asList("عبودي"));
        Cmd c2 = Cmd.parse("اتصل بعبد العظيم", only::words, 0).get(0);
        assertTrue(c2.whoFull, c2.whoFull != null && c2.whoFull.contains("العظيم"));
        // «افتح وتساب وابعت رساله لوليد صميده»
        List<Cmd> l = Cmd.parse("افتح وتساب وابعت رساله لوليد صميده", n, 0);
        assertEquals(1, l.size());
        assertEquals(Cmd.Type.SEND, l.get(0).type);
        assertEquals(Cmd.Channel.WHATSAPP, l.get(0).channel);
        assertEquals("وليد صميده", l.get(0).who);
        assertEquals("text", l.get(0).missing());
        List<Cmd> l2 = Cmd.parse("افتح الواتساب وابعت لوليد صميده انا جاي", n, 0);
        assertEquals(1, l2.size());
        assertEquals("انا جاي", l2.get(0).text);
        // الرسالة اللي فيها «و» ما تتقسمش
        List<Cmd> l3 = Cmd.parse("ابعت لبلال نجيك ونكلمك", n, 0);
        assertEquals(1, l3.size());
        assertEquals("نجيك ونكلمك", l3.get(0).text);
        // أمرين حقيقيين
        List<Cmd> l4 = Cmd.parse("طفي الواي فاي وشغل البلوتوث", n, 0);
        assertEquals(2, l4.size());
        assertTrue(l4.get(1).on);
        assertEquals(Cmd.Answer.YES, Cmd.answer("اتصل"));
    }

    @Test public void fastWithThousandsOfContacts() {
        List<String> c = contacts(5000);
        NameIndex ix = new NameIndex(c);
        Cmd.Names names = ix::words;
        long t = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            Cmd.parse("اتصل بعبد العظيم", names, 0);
            Cmd.parse("ابعت لخالد الشريف على الواتس إني نتأخر ربع ساعة", names, 0);
            Cmd.parse("رد على سالم بكار باهي", names, 0);
        }
        long ms = (System.nanoTime() - t) / 1_000_000 / 150;
        assertTrue("كل أمر ياخذ " + ms + " ملي ثانية", ms < 20);
        assertEquals("عبد العظيم", Cmd.parse("اتصل بعبد العظيم سهوره", names, 0).get(0).who);
        assertEquals("خالد الشريف", Cmd.parse("ابعت لخالد الشريف على الواتس إني نتأخر", names, 0).get(0).who);
        assertTrue(ix.candidates("عبد العظيم").contains("عبد العظيم"));
        assertTrue(ix.candidates("خالد").contains("Khaled Alsharif"));
    }
}
