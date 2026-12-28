package ly.emad.midad.clip;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** 3.1.21 «بحث في الحافظة». Every number here is invented. */
public class ClipSearchTest {
    static List<ClipRules.Item> items(String... t) {
        List<ClipRules.Item> l = new ArrayList<>();
        for (int i = 0; i < t.length; i++) l.add(new ClipRules.Item("c" + i, t[i], 1000 - i, false));
        return l;
    }

    static String found(String q, String... t) {
        StringBuilder b = new StringBuilder();
        for (ClipSearch.Hit h : ClipSearch.find(items(t), q)) b.append(h.item.id).append('[').append(h.item.text, h.from, h.to).append("] ");
        return b.toString().trim();
    }

    @Test public void theStartOfAWord() {
        assertEquals("c0[إيص] c2[ايص]", found("ايص", "إيصال الكهرباء", "فاتورة", "رقم ايصال"));
        assertEquals("inside a word comes after", "c1[حساب] c0[حساب]", found("حساب", "الحساب الجديد", "حساب قديم"));
        assertEquals("c0[مدرسة]", found("مدرسه", "مدرسة النور"));
        assertEquals("c0[السَّلام]", found("السلام", "السَّلام عليكم"));
        assertEquals("c0[Hel]", found("hel", "say Hello"));
        assertEquals("every word", "c1[سوق]", found("سوق جد", "سوق قديم", "سوق جديد"));
        assertEquals("", found("زرافة", "سوق"));
        assertEquals("nothing typed: all, newest first", "c0[] c1[]", found("  ", "a", "b"));
    }

    @Test public void numbersHoweverWritten() {
        String[] t = {"091 555-0123", "+218 91 5550123", "٠٩١٥٥٥٠١٢٣", "0925550123", "نص 0915"};
        assertEquals(4, ClipSearch.find(items(t), "091").size());
        assertEquals(3, ClipSearch.find(items(t), "0915550").size());
        assertEquals(3, ClipSearch.find(items(t), "+218 91 555").size());
        assertEquals(3, ClipSearch.find(items(t), "٠٩١٥٥٥").size());
        assertEquals("a group's start is a start", "c0[0123]", found("0123", "091 555 0123"));
        assertEquals("c0[555-0123]", found("5550123", "091 555-0123"));
        assertEquals("c0[1500]", found("15 00", "المبلغ 1500 د"));
        assertEquals("[c0]", ClipSearch.find(items("شحنة 55 طن"), "شحنة 55").stream().map(h -> h.item.id).collect(java.util.stream.Collectors.toList()).toString());
    }

    @Test public void aLongTextShowsWhereItWasFound() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 300; i++) b.append("كلام ");
        b.append("\nعنوان المتجر شارع النخيل");
        ClipSearch.Hit h = ClipSearch.find(items(b.toString()), "النخ").get(0);
        Object[] l = ClipSearch.line(h.item.text, h.from, h.to);
        String s = (String) l[0];
        assertTrue(s, s.startsWith("… ") && s.length() < 200 && !s.contains("\n"));
        assertEquals("النخ", s.substring((Integer) l[1], (Integer) l[2]));
        l = ClipSearch.line("قصير", 0, 2);
        assertEquals("قصير", l[0]);
    }

    @Test(timeout = 3000) public void quickOnAFullClipboard() {
        StringBuilder b = new StringBuilder();
        while (b.length() < 30000) b.append("كلمة 12 word ");
        String[] t = new String[200];
        java.util.Arrays.fill(t, b.toString());
        long t0 = System.nanoTime();
        ClipSearch.find(items(t), "زرافه");
        System.out.println("SEARCH 200 copies of 20,000 letters: " + (System.nanoTime() - t0) / 1_000_000 + " ms");
    }
}
