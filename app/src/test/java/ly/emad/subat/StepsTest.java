package ly.emad.subat;

import static org.junit.Assert.*;

import org.junit.Test;

public class StepsTest {
    @Test public void forceStopButtons() {
        assertTrue(Steps.is("فرض الإيقاف", Steps.STOP));
        assertTrue(Steps.is("Force stop", Steps.STOP));
        assertTrue(Steps.is("FORCE STOP", Steps.STOP));
        assertTrue(Steps.is("إيقاف إجباري", Steps.STOP));
        assertFalse("فقرة لا زر", Steps.is("إذا فرضت الإيقاف على التطبيق قد لا يعمل بشكل صحيح", Steps.STOP));
        assertFalse(Steps.is("Disable", Steps.STOP));
        assertFalse(Steps.is("إلغاء التثبيت", Steps.STOP));
        assertFalse(Steps.is(null, Steps.STOP));
    }

    @Test public void confirmAndEnable() {
        assertTrue(Steps.is("موافق", Steps.CONFIRM));
        assertTrue(Steps.is("OK", Steps.CONFIRM));
        assertFalse(Steps.is("إلغاء", Steps.CONFIRM));
        assertTrue(Steps.is("تمكين", Steps.ENABLE));
        assertTrue(Steps.is("Enable", Steps.ENABLE));
        assertFalse(Steps.is("Disable", Steps.ENABLE));
        assertFalse("عنوان النافذة مش زر", Steps.isButton("Force stop?", Steps.CONFIRM));
        assertFalse(Steps.isButton("فرض الإيقاف؟", Steps.CONFIRM));
        assertTrue(Steps.isButton("فرض الإيقاف", Steps.CONFIRM));
        assertTrue(Steps.isButton("OK", Steps.CONFIRM));
    }

    @Test public void labels() {
        assertTrue(Steps.sameLabel("فيسبوك", "فيسبوك"));
        assertTrue(Steps.sameLabel("WhatsApp", "whatsapp"));
        assertFalse(Steps.sameLabel("WhatsApp Business", "WhatsApp"));
        assertTrue(Steps.norm("فرض الإيقاف؟").equals(Steps.norm("فرض الايقاف")));
    }
}
