package ly.emad.subat;

import static org.junit.Assert.*;

import org.junit.Test;

public class BatteryParserTest {
    @Test public void uidTokens() {
        assertEquals(10245, BatteryParser.uidOf("u0a245"));
        assertEquals(1010245, BatteryParser.uidOf("u10a245"));
        assertEquals(1000, BatteryParser.uidOf("1000"));
    }

    @Test public void modernTextFormat() {
        String s = "Statistics since last charge:\n"
                + "  Estimated power use (mAh):\n"
                + "    Capacity: 5000, Computed drain: 1234, actual drain: 1100-1200\n"
                + "    Global\n"
                + "      screen: 300 apps: 300 duration: 3h 2m\n"
                + "    UID u0a245: 45.2 fg: 30.1 bg: 15.1 ( cpu=20.1 )\n"
                + "    UID u0a120: 12 ( cpu=12 )\n"
                + "    UID 1000: 100 ( cpu=100 )\n"
                + "\n"
                + "  Per-app mobile ms per packet:\n"
                + "    UID u0a999: 777\n";
        BatteryParser p = BatteryParser.parse(s);
        assertEquals(5000, p.capacity, 0.001);
        assertEquals(45.2, p.byUid.get(10245), 0.001);
        assertEquals(12, p.byUid.get(10120), 0.001);
        assertEquals(100, p.byUid.get(1000), 0.001);
        assertNull("لا يقرأ خارج القسم", p.byUid.get(10999));
        assertEquals(157.2, p.total(), 0.001);
    }

    @Test public void olderTextFormat() {
        String s = "  Estimated power use (mAh):\n"
                + "    Capacity: 4000, Computed drain: 900\n"
                + "    Uid u0a50: 33.5 ( cpu=30 wake=3.5 )\n"
                + "    Uid u0a50: 1.5\n"
                + "  All kernel wake locks:\n";
        BatteryParser p = BatteryParser.parse(s);
        assertEquals(35.0, p.byUid.get(10050), 0.001);
    }

    @Test public void checkinFormat() {
        String s = "9,0,l,pws,5000,1234,1100,1200\n"
                + "9,0,l,pwi,uid,10245,45.2,0,0\n"
                + "9,0,l,pwi,scrn,0,300,0,0\n"
                + "9,0,l,pwi,uid,10120,abc,0,0\n";
        BatteryParser p = BatteryParser.parse(s);
        assertEquals(5000, p.capacity, 0.001);
        assertEquals(1, p.byUid.size());
        assertEquals(45.2, p.byUid.get(10245), 0.001);
    }

    @Test public void emptyInput() {
        BatteryParser p = BatteryParser.parse("");
        assertTrue(p.byUid.isEmpty());
        assertEquals(0, p.total(), 0);
    }
}
