package ly.emad.midad.clip;

import static org.junit.Assert.*;

import java.util.Random;

import org.junit.Test;

/** 3.1.21 «تنظيف المنسوخ». Every number and address here is invented. */
public class ClipCleanTest {
    static String c(String t) { return ClipClean.clean(t, ClipClean.DEFAULT).text; }

    @Test public void spacesAndLines() {
        assertEquals("السلام عليكم ورحمة الله", c("  السلام   عليكم\u00a0\u00a0ورحمة \t الله  "));
        assertEquals("أول\nثاني\nثالث", c("أول\r\n\r\n\r\n  ثاني  \n \n\nثالث\n\n"));
        assertEquals("أول\n\nثاني", ClipClean.clean("أول\n\nثاني", ClipClean.SPACES | ClipClean.SIGNS).text);
        assertEquals("a   b", ClipClean.clean("a   b", ClipClean.LINES | ClipClean.SIGNS).text);
    }

    @Test public void straySigns() {
        assertEquals("عرض اليوم\nالسعر 150\nالتوصيل مجاني", c("===========\n*عرض اليوم*\n• السعر 150\n★ التوصيل مجاني\n-----------"));
        assertEquals("السلام عليكم", c("الســـــلام عليـــكم"));
        assertEquals("1446 هـ", c("1446 هـ"));
        assertEquals("مهم جدا", c("***مهم*** _جدا_").replace("  ", " "));
        assertEquals("كلمة أخرى", c("كلمة\u200b\ufeff أخرى\u200f"));
        assertEquals("نص مقتبس", c("> نص مقتبس"));
        assertEquals("أول ثاني", c("أول=====ثاني"));
    }

    @Test public void whatStays() {
        for (String t : new String[]{"+218 91 555 0123", "0915550123", "LY38 0210 0100 0000 1234 5678 9", "1,500,000.50", "-5", "5*3=15", "*100*5#", "*121#", "#وسم", "@name", "snake_case_name",
                "https://example.com/a__b/**c**/~d~?x=1&&y=2#===", "name_x@example.com", "https://example.com/•a", "- بند أول\n- بند ثاني", "12:30 - 13:00", "50%", "أ/ب", "C++", "«نص»", "لماذا؟؟؟", "مرحبا 😀", "a - b", "2026-12-28"})
            assertEquals(t, c(t));
        assertEquals("مرحبا", ClipClean.clean("مرحبا 😀👍🏽", 15).text);
        assertEquals("the digit of a keycap stays", "1 أول", ClipClean.clean("1️⃣ أول", 15).text);
    }

    static String digits(String s) { return s.replaceAll("[^0-9٠-٩+]", ""); }

    @Test public void digitsAPlusAndLinksNeverChange() {
        String[] bits = {"0915550123", "+218915550123", " ", "   ", "\n", "\n\n\n", "*", "**", "***", "_", "~~~~", "=====", "-----", "ـــ", "•", "• ", "> ", "https://example.com/a_b*c*?q=1", "كلمة", "word", "١٢٣",
                "12.50", "#", "`", "```", "😀", "\u200e", "\u00a0", ".", "،", "(", ")", "1", "2", "|||||", "★★★"};
        Random r = new Random(3);
        for (int n = 0; n < 30000; n++) {
            StringBuilder b = new StringBuilder();
            for (int i = 0, k = 1 + r.nextInt(12); i < k; i++) b.append(bits[r.nextInt(bits.length)]);
            String t = b.toString(), x = ClipClean.clean(t, 1 + r.nextInt(15)).text;
            assertEquals(t, digits(t), digits(x));
            java.util.regex.Matcher m = ClipActs.URL.matcher(t);
            while (m.find()) assertTrue(t + " -> " + x, x.contains(m.group()));
            // two numbers never run together
            assertTrue(t + " -> " + x, runs(x) >= runs(t.replaceAll("[\u200e]", "")) - 0);
        }
    }

    static int runs(String s) { int n = 0; boolean was = false; for (int i = 0; i < s.length(); i++) { boolean d = Character.isDigit(s.charAt(i)); if (d && !was) n++; was = d; } return n; }

    @Test public void whenItIsOffered() {
        assertTrue(ClipClean.dirty("نص   فيه مسافات"));
        assertTrue(ClipClean.dirty("أول\n\n\nثاني"));
        assertFalse("ends only", ClipClean.dirty("نص نظيف \n"));
        assertFalse(ClipClean.dirty("0915550123"));
        assertFalse("nothing would be left", ClipClean.dirty("====="));
        assertEquals("", c("====="));
        ClipClean.Result r = ClipClean.clean("a   b\n\n• c", ClipClean.DEFAULT);
        assertEquals("حُذف منه · مسافات: 2 · أسطر فارغة: 1 · رموز: 1", ClipClean.told(r));
        assertEquals("النص نظيف، لا شيء للحذف", ClipClean.told(ClipClean.clean("نص", 7)));
    }
}
