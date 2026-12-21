package ly.emad.subat;

import static org.junit.Assert.*;

import org.junit.Test;

public class WakeParserTest {
    @Test public void wakeupAlarmsAndLocks() {
        String s = "9,0,i,vers,36,214,UP1A,UP1A\n"
                + "9,10245,l,wua,*walarm*:com.facebook.katana/.Sync,12\n"
                + "9,10245,l,wua,*walarm*:other,3\n"
                + "9,10120,l,wua,*walarm*:com.whatsapp,7\n"
                + "9,10245,l,wl,*job*/com.facebook.katana/x,0,f,0,54000,p,20,0,bp,0,0,w,0\n"
                + "9,10245,l,wl,sync,0,f,0,6000,p,4,0,bp,0,0,w,0\n"
                + "9,10120,u,wua,ignored_since_unplug,99\n"
                + "garbage\n";
        WakeParser p = WakeParser.parse(s);
        assertEquals(Integer.valueOf(15), p.wakeups.get(10245));
        assertEquals(Integer.valueOf(7), p.wakeups.get(10120));
        assertEquals(Long.valueOf(60000), p.lockMs.get(10245));
        assertEquals(Integer.valueOf(24), p.lockCount.get(10245));
        assertEquals(8, p.lines);
    }

    @Test public void nameWithCommas() {
        WakeParser p = WakeParser.parse("9,10050,l,wua,*walarm*:a,b,c,5\n");
        assertEquals(Integer.valueOf(5), p.wakeups.get(10050));
    }

    @Test public void empty() {
        WakeParser p = WakeParser.parse("");
        assertTrue(p.wakeups.isEmpty());
        assertTrue(p.lockMs.isEmpty());
    }
}
