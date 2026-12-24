package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

public class DLogTest {
    @Test public void durationsReadNaturally() {
        assertEquals("ثانية", DLog.dur(1000));
        assertEquals("ثانيتين", DLog.dur(2000));
        assertEquals("4 ثوانٍ", DLog.dur(4200));
        assertEquals("45 ثانية", DLog.dur(45_000));
        assertEquals("دقيقة", DLog.dur(60_000));
        assertEquals("14 دقيقة", DLog.dur(14 * 60_000));
        assertEquals("ساعة و5 دقائق", DLog.dur(65 * 60_000));
        assertEquals("ساعتين", DLog.dur(120 * 60_000));
        assertEquals("3 أيام", DLog.dur(3L * 24 * 3600_000));
    }

    @Test public void networkReasons() {
        assertEquals("لا يوجد رد من جوال الطرف الثاني", DLog.netReason(0x62));
        assertEquals("انتهت مدة صلاحية الرسالة (كان الجوال مغلقاً)", DLog.netReason(0x46));
        assertEquals("أفادت الشبكة بأن الرسالة لم تصل", DLog.netReason(0x7F));
    }

    @Test public void sendReasons() {
        assertEquals("الإرسال متوقف (وضع الطيران أو الخط مغلق)", DLog.sendReason(2));
        assertEquals("لا توجد تغطية", DLog.sendReason(4));
        assertTrue(DLog.sendReason(99).contains("99"));
    }

    @Test public void tabsFilterByStatus() {
        DLog.E ok = new DLog.E(); ok.status = DLog.DELIVERED;
        DLog.E wait = new DLog.E(); wait.status = DLog.PENDING;
        DLog.E fail = new DLog.E(); fail.status = DLog.FAILED;
        DLog.E sendFail = new DLog.E(); sendFail.status = DLog.SEND_FAILED;
        assertTrue(DLog.matches(ok, DLog.TAB_OK));
        assertFalse(DLog.matches(wait, DLog.TAB_OK));
        assertTrue(DLog.matches(wait, DLog.TAB_WAIT));
        assertTrue(DLog.matches(fail, DLog.TAB_FAIL));
        assertTrue(DLog.matches(sendFail, DLog.TAB_FAIL));
        assertTrue(DLog.matches(ok, DLog.ALL));
        assertEquals("لم يتم الإرسال", DLog.statusName(sendFail));
        assertEquals("قيد التسليم", DLog.statusName(wait));
    }

    @Test public void reasonUsesTheRightTable() {
        DLog.E e = new DLog.E(); e.status = DLog.FAILED; e.code = 0x62;
        assertEquals("لا يوجد رد من جوال الطرف الثاني", DLog.reason(e));
        e.status = DLog.SEND_FAILED; e.code = 4;
        assertEquals("لا توجد تغطية", DLog.reason(e));
        e.status = DLog.DELIVERED;
        assertNull(DLog.reason(e));
    }
}
