package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** اختبارات 1.19: أسماء الخطوط، قائمة الخطوط بالرقم بس، والسحب للاتصال. الأرقام تجريبية. */
public class V119Test {
    @Test public void subtitleIsOnlyTheNumber() {
        assertEquals("\u20660925550101\u2069", Tones.lineSubtitle(" 0925550101 "));
        assertEquals("", Tones.lineSubtitle(""));
        assertEquals("", Tones.lineSubtitle(null));
    }

    @Test public void cleanName() {
        assertEquals("ليبيانا شخصي", Sims.cleanName("  ليبيانا   شخصي  "));
        assertEquals("", Sims.cleanName(null));
        assertEquals("", Sims.cleanName("   "));
        assertEquals("شغل", Sims.cleanName("\u202Eشغل\u200F"));
        String longName = "خط طويل جداً جداً جداً جداً";
        assertTrue(Sims.cleanName(longName).codePointCount(0, Sims.cleanName(longName).length()) <= Sims.NAME_MAX);
        assertEquals(20, Sims.cleanName("12345678901234567890123").length());
    }

    @Test public void duplicateNamesRefused() {
        Map<Integer, String> others = new HashMap<>();
        others.put(2, "المدار شغل");
        others.put(3, "Work");
        assertNotNull(Sims.nameError("المدار شغل", others));
        assertNotNull(Sims.nameError("work", others));
        assertNull(Sims.nameError("ليبيانا شخصي", others));
        assertNull(Sims.nameError("", others)); // الفاضي يرجع اسم الشريحة
    }

    @Test public void dialableNumbers() {
        assertEquals("0912345678", CallSwipe.dialable("0912345678"));
        assertEquals("+218912345678", CallSwipe.dialable("+218 91-234-5678"));
        assertEquals("0612345678", CallSwipe.dialable("0612345678")); // أرضي
        assertNull(CallSwipe.dialable("AlwahaBank")); // مرسل باسم
        assertNull(CallSwipe.dialable("15555")); // رقم قصير أو خدمة
        assertNull(CallSwipe.dialable("19564"));
        assertNull(CallSwipe.dialable("0912345678,0923456789")); // جماعية
        assertNull(CallSwipe.dialable("0912345678;0923456789"));
        assertNull(CallSwipe.dialable(""));
        assertNull(CallSwipe.dialable(null));
        assertNull(CallSwipe.dialable("0000000"));
        assertNull(CallSwipe.dialable("1234567890123456")); // أطول من رقم دولي
    }

    @Test public void armsOnlyAtTheScreenEnd() {
        // لازم الصف يتسحب أكثر من 35% والصبع يوصل لآخر 14% من الشاشة
        assertTrue(CallSwipe.armed(500, 1000, 950, 1080));
        assertFalse(CallSwipe.armed(500, 1000, 800, 1080)); // وقف قبل الآخر
        assertFalse(CallSwipe.armed(100, 1000, 1000, 1080)); // بدأ قريب من الحافة وسحب شوية
    }

    @Test public void leftSwipeWrapsTabs() {
        assertEquals(4, Tabs.prevIndex(0, 5));
        assertEquals(1, Tabs.prevIndex(2, 5));
        assertEquals(0, Tabs.prevIndex(0, 1));
    }
}
