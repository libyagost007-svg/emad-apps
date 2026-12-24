package ly.emad.rasaili;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** اختبارات 1.16: ترتيب التبويبات وإخفاؤها، والتبويب اللي يفتح عليه التطبيق. */
public class V116Test {
    private static final List<String> NONE = Collections.emptyList();
    private static final List<String> FAMLY = Collections.singletonList("famly");

    private static List<String> l(String... s) { return Arrays.asList(s); }

    @Test public void defaultOrderIsTheOldOneWithCustomCategoriesAtTheEnd() {
        assertEquals(l("inbox", "bank", "code", "telecom", "person", "promo"), Tabs.order("", NONE));
        assertEquals(l("inbox", "bank", "code", "telecom", "person", "promo", "c:famly"), Tabs.order(null, FAMLY));
        assertTrue(Tabs.isDefault("", "", FAMLY));
        assertEquals("الترتيب الأصلي", Tabs.summary("", "", FAMLY));
    }

    @Test public void savedOrderKeepsUnknownOutAndNewTabsAtTheEnd() {
        // فئة انحذفت (old) تنشال، وفئة جديدة (famly) تجي في الآخر، والتبويبات الأساسية الناقصة ترجع
        String saved = "bank\nc:old\ninbox\ncode";
        assertEquals(l("bank", "inbox", "code", "telecom", "person", "promo", "c:famly"), Tabs.order(saved, FAMLY));
        // التكرار والفراغات ما تخربش الترتيب
        assertEquals(l("bank", "inbox", "code", "telecom", "person", "promo"), Tabs.order(" bank \n\nbank\ninbox", NONE));
    }

    @Test public void hiddenTabsLeaveTheStripButInboxNeverHides() {
        String hidden = "promo\ntelecom\ninbox";
        assertEquals(l("inbox", "bank", "code", "person"), Tabs.visible("", hidden, NONE));
        assertFalse(Tabs.hidden(hidden, "inbox"));
        assertTrue(Tabs.hidden(hidden, "promo"));
        assertEquals("", Tabs.setHidden("", "inbox", true));
        assertEquals("promo", Tabs.setHidden("", "promo", true));
        assertEquals("telecom", Tabs.setHidden("promo\ntelecom", "promo", false));
    }

    @Test public void longPressMoves() {
        String saved = Tabs.first("", NONE, "bank");
        assertEquals(l("bank", "inbox", "code", "telecom", "person", "promo"), Tabs.order(saved, NONE));
        // لليسار خطوة: يتبادل مع جاره
        assertEquals(l("inbox", "bank", "code", "telecom", "person", "promo"), Tabs.order(Tabs.move(saved, "", NONE, "bank", 1), NONE));
        // لليمين وهو الأول: ما يتغيرش شي
        assertEquals(l("bank", "inbox", "code", "telecom", "person", "promo"), Tabs.order(Tabs.move(saved, "", NONE, "bank", -1), NONE));
        // الجار المخفي ينقفز عليه ويقعد في مكانه
        String moved = Tabs.move(saved, "telecom", NONE, "person", -1);
        assertEquals(l("bank", "inbox", "person", "telecom", "code", "promo"), Tabs.order(moved, NONE));
        assertEquals(l("bank", "inbox", "person", "code", "promo"), Tabs.visible(moved, "telecom", NONE));
        // فئة خاصة تتحرك زي غيرها
        assertEquals(l("c:famly", "inbox", "bank", "code", "telecom", "person", "promo"), Tabs.order(Tabs.first("", FAMLY, "c:famly"), FAMLY));
    }

    @Test public void appOpensOnFirstOrLastTab() {
        String saved = "bank\ninbox";
        assertEquals("bank", Tabs.start(saved, "", NONE, false, "code"));
        assertEquals("code", Tabs.start(saved, "", NONE, true, "code"));
        // آخر تبويب صار مخفي أو انحذف: يفتح على الأول
        assertEquals("bank", Tabs.start(saved, "code", NONE, true, "code"));
        assertEquals("bank", Tabs.start(saved, "", NONE, true, "c:gone"));
        // الأول مخفي: يفتح على اللي بعده
        assertEquals("inbox", Tabs.start(saved, "bank", NONE, false, null));
    }

    @Test public void settingsSummary() {
        assertEquals("يبدأ بـ«المصارف»", Tabs.summary("bank\ninbox", "", NONE));
        assertEquals("يبدأ بـ«المصارف» · تبويبان مخفيان", Tabs.summary("bank\ninbox", "promo\ntelecom", NONE));
        assertEquals("يبدأ بـ«صندوق الوارد» · تبويب واحد مخفي", Tabs.summary("", "promo", NONE));
        assertEquals("3 تبويبات مخفية", Tabs.hiddenCount(3));
        assertEquals("famly", Tabs.name("c:famly"));
        assertEquals("العروض", Tabs.name("promo"));
    }

    @Test public void rowSubtitlesAndCounts() {
        assertEquals("كل المحادثات", Tabs.sub("inbox", false, 40));
        assertEquals("مخفي · محادثاته في صندوق الوارد", Tabs.sub("promo", true, 7));
        assertEquals("فئة تلقائية", Tabs.sub("bank", false, -1));
        assertEquals("فئتك", Tabs.sub("c:famly", false, -1));
        assertEquals("4 محادثات", Tabs.sub("bank", false, 4));
        assertEquals("فئتك · محادثتان", Tabs.sub("c:famly", false, 2));
        assertEquals("لا توجد محادثات", Tabs.chatCount(0));
        assertEquals("محادثة واحدة", Tabs.chatCount(1));
        assertEquals("38 محادثة", Tabs.chatCount(38));
        assertEquals("bank", Tabs.keyOf(Parse.BANK));
        assertEquals("promo", Tabs.keyOf(Parse.PROMO));
        assertNull(Tabs.keyOf(Parse.OTHER));
    }

    @Test public void promoTestMessageIsPromo() {
        // رسالة العروض اللي يبعتها اختبار المحاكي
        assertEquals(Parse.PROMO, Parse.category("17777", "عرض خاص: اشترك الان واربح جائزة", false));
    }
}
