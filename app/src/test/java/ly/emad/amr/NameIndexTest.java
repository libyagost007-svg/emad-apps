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
