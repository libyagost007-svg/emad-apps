package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

/** اختبارات 1.20: سحبة الاتصال الطويلة على مهل، والنفضة السريعة تقعد تبويب. الأرقام تجريبية. */
public class V120Test {
    @Test public void callZoneIsAThirdOfTheWidth() {
        assertFalse(CallSwipe.inCallZone(300, 1080)); // سحبة خفيفة: تبويب
        assertTrue(CallSwipe.inCallZone(360, 1080));
        assertTrue(CallSwipe.inCallZone(900, 1080));
        assertFalse(CallSwipe.inCallZone(500, 0));
    }

    @Test public void quickFlickStaysATab() {
        // جوال كثافته 3.5: 1500dp في الثانية = 5250 نقطة
        assertTrue(CallSwipe.slowEnough(2000, 3.5f));   // على مهل
        assertTrue(CallSwipe.slowEnough(-2000, 3.5f));
        assertFalse(CallSwipe.slowEnough(9000, 3.5f));  // نفضة
        assertFalse(CallSwipe.slowEnough(2400, 1f));    // نفضة على شاشة صغيرة
        assertTrue(CallSwipe.slowEnough(900, 1f));
    }

    @Test public void greenBarShowsNameAndNumber() {
        assertEquals("سالم · \u20660912345678\u2069", CallSwipe.who("سالم", "0912345678"));
        assertEquals("\u20660912345678\u2069", CallSwipe.who("0912345678", "0912345678"));
        assertEquals("\u2066+218912345678\u2069", CallSwipe.who("+218 912345678", "+218912345678"));
        assertEquals("\u20660912345678\u2069", CallSwipe.who(null, "0912345678"));
    }

    @Test public void midadCertPinIsWellFormed() {
        byte[] b = OtpShare.hex(OtpShare.MIDAD_CERT);
        assertEquals(32, b.length);
        assertEquals((byte) 0xf4, b[0]);
        assertEquals((byte) 0x30, b[31]);
        assertEquals(5 * 60_000L, OtpShare.TTL);
    }
    @Test public void edgeStartNeverCalls() {
        assertTrue(CallSwipe.fromEdge(10, 1080, 63));
        assertTrue(CallSwipe.fromEdge(1075, 1080, 63));
        assertFalse(CallSwipe.fromEdge(110, 1080, 63));
    }
}
