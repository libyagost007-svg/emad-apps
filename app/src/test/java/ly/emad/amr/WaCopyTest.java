package ly.emad.amr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** أي نسخة واتساب لكل شخص، والضغط على الخيار الصح في «أي واتساب؟». */
public class WaCopyTest {

    static Set<String> set(String... a) { return new HashSet<>(Arrays.asList(a)); }

    @Test public void usesTheCopyYouTalkWith() {
        Map<String, Double> sc = new HashMap<>();
        sc.put(WaCopy.MAIN, 2.0); sc.put(WaCopy.DUAL, 9.0);
        assertEquals(WaCopy.DUAL, WaCopy.decide(sc, set(), set(WaCopy.MAIN, WaCopy.DUAL)));
        // النسخة مش موجودة توا: ما نختاروهاش
        assertEquals(WaCopy.MAIN, WaCopy.decide(sc, set(), set(WaCopy.MAIN)));
        sc.clear(); sc.put(WaCopy.BIZ, 1.0);
        assertEquals(WaCopy.BIZ, WaCopy.decide(sc, set(WaCopy.MAIN), set(WaCopy.MAIN, WaCopy.BIZ)));
    }

    @Test public void noHistory() {
        assertEquals(WaCopy.MAIN, WaCopy.decide(new HashMap<>(), set(), set(WaCopy.MAIN, WaCopy.DUAL, WaCopy.BIZ)));
        // مسجل في واتساب الأعمال بس
        assertEquals(WaCopy.BIZ, WaCopy.decide(new HashMap<>(), set(WaCopy.BIZ), set(WaCopy.MAIN, WaCopy.BIZ)));
        assertEquals(WaCopy.MAIN, WaCopy.decide(new HashMap<>(), set(WaCopy.BIZ, WaCopy.MAIN), set(WaCopy.MAIN, WaCopy.BIZ)));
        assertEquals(WaCopy.BIZ, WaCopy.decide(new HashMap<>(), set(), set(WaCopy.BIZ)));
    }

    @Test public void copyFromNotification() {
        assertEquals(WaCopy.MAIN, WaCopy.copyOf("com.whatsapp", false));
        assertEquals(WaCopy.DUAL, WaCopy.copyOf("com.whatsapp", true));
        assertEquals(WaCopy.BIZ, WaCopy.copyOf("com.whatsapp.w4b", false));
        assertNull(WaCopy.copyOf("org.telegram.messenger", false));
    }

    @Test public void chooserPicksTheRightCopy() {
        // سامسونج: نفس الاسم مرتين، الثانية عليها علامة «مزدوج»
        assertEquals(0, Acc.choose(Arrays.asList("WhatsApp", "WhatsApp Dual Messenger"), WaCopy.MAIN));
        assertEquals(1, Acc.choose(Arrays.asList("WhatsApp", "WhatsApp Dual Messenger"), WaCopy.DUAL));
        assertEquals(1, Acc.choose(Arrays.asList("واتساب", "واتساب (الرسائل المزدوجة)"), WaCopy.DUAL));
        assertEquals(0, Acc.choose(Arrays.asList("واتساب الثاني", "واتساب"), WaCopy.DUAL));
        assertEquals(1, Acc.choose(Arrays.asList("واتساب الثاني", "واتساب"), WaCopy.MAIN));
        // بدون علامة: الأولى الأساسي والثانية النسخة الثانية
        assertEquals(0, Acc.choose(Arrays.asList("WhatsApp", "WhatsApp"), WaCopy.MAIN));
        assertEquals(1, Acc.choose(Arrays.asList("WhatsApp", "WhatsApp"), WaCopy.DUAL));
        // عنوان النافذة أو تطبيقات ثانية ما تتحسبش
        assertEquals(2, Acc.choose(Arrays.asList("فتح باستخدام", "Chrome", "WhatsApp", "WhatsApp"), WaCopy.MAIN));
        assertEquals(3, Acc.choose(Arrays.asList("فتح باستخدام", "Chrome", "WhatsApp", "WhatsApp"), WaCopy.DUAL));
        assertEquals(-1, Acc.choose(Arrays.asList("Chrome"), WaCopy.MAIN));
    }

    @Test public void titlesAreDroppedFromNames() {
        assertEquals("سالم بوزيد", Heal.bareTitle("الحاج سالم بوزيد"));
        assertEquals("وليد", Heal.bareTitle("الدكتور وليد"));
        assertEquals("ابو خالد", Heal.bareTitle("ابو خالد"));
        assertEquals("الحاج", Heal.bareTitle("الحاج"));
    }
}
