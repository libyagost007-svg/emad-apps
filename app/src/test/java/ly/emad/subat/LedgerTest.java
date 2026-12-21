package ly.emad.subat;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class LedgerTest {
    private static Map<Integer, Double> m(Object... kv) {
        Map<Integer, Double> r = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((Integer) kv[i], ((Number) kv[i + 1]).doubleValue());
        return r;
    }

    @Test public void deltaBetweenSnapshots() {
        Map<Integer, Double> d = Ledger.delta(m(10001, 10, 10002, 5), m(10001, 25, 10002, 5, 10003, 3));
        assertEquals(15, d.get(10001), 1e-9);
        assertNull("بلا تغيير لا يظهر", d.get(10002));
        assertEquals(3, d.get(10003), 1e-9);
    }

    @Test public void resetAfterFullCharge() {
        assertNull("الإحصائيات صُفّرت", Ledger.delta(m(10001, 400, 10002, 300), m(10001, 2, 10002, 1)));
    }

    @Test public void nullSnapshots() {
        assertNull(Ledger.delta(null, m(1, 1)));
        assertNull(Ledger.delta(m(1, 1), null));
    }

    @Test public void accumulateAndTop() {
        Map<Integer, Double> acc = new HashMap<>();
        Ledger.add(acc, m(1, 5, 2, 1));
        Ledger.add(acc, m(1, 2, 3, 9));
        Ledger.add(acc, null);
        assertEquals(7, acc.get(1), 1e-9);
        List<Integer> t = Ledger.top(acc, 2);
        assertEquals(Integer.valueOf(3), t.get(0));
        assertEquals(Integer.valueOf(1), t.get(1));
        assertEquals(2, t.size());
    }

    @Test public void perHour() {
        assertEquals(10, Ledger.perHour(20, 2 * 3_600_000L), 1e-9);
        assertEquals(0, Ledger.perHour(20, 1000), 1e-9);
    }

    @Test public void encodeRoundTrip() {
        Map<Integer, Double> a = m(10245, 45.25, 1000, 3);
        Map<Integer, Double> b = Ledger.decode(Ledger.encode(a));
        assertEquals(a, b);
        assertTrue(Ledger.decode("").isEmpty());
        assertTrue(Ledger.decode(null).isEmpty());
        assertEquals(1, Ledger.decode("x=1;5=2;bad").size());
    }
}
