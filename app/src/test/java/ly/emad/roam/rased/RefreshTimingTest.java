package ly.emad.roam.rased;

import static org.junit.Assert.*;

import org.junit.Test;

/** «إدارة» 1.2: أوقات القراءة، والأكواد اللي نتخطّوها. */
public class RefreshTimingTest {
    @Test public void timingSplitsCompanyAndOurs() {
        Refresh.Progress p = new Refresh.Progress();
        assertEquals("", p.timing());
        p.totalMs = 9400; p.opMs = 7900;
        assertEquals("استغرقت 9.4 ث · ردّ الشركة 7.9 ث · إدارة 1.5 ث", p.timing());
        p.totalMs = 31000; p.opMs = 28000; p.skipped = 1;
        assertEquals("استغرقت 31 ث · ردّ الشركة 28 ث · إدارة 3.0 ث · تم الاستغناء عن 1 كود", p.timing());
    }

    @Test public void dataIsNeverSkippedMinutesOnlyWhenBothCame() {
        Parser.Reading r = new Parser.Reading();
        r.balance = 5.0; r.dataMb = 300.0;
        assertFalse("الإنترنت دايمًا من كوده", Refresh.already(r, Codes.DATA));
        assertFalse(Refresh.already(r, Codes.BAL));
        r.minutes = 40L;
        assertFalse("الدقايق بلا الرسايل: نطلبوا الكود", Refresh.already(r, Codes.MIN));
        r.sms = 100L;
        assertTrue(Refresh.already(r, Codes.MIN));
        assertFalse(Refresh.already(null, Codes.MIN));
    }
}
