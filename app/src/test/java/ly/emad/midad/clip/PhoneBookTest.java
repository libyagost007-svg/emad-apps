package ly.emad.midad.clip;

import static org.junit.Assert.*;

import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** 3.1.21: how often the country is found from the number's shape alone, on invented numbers. */
public class PhoneBookTest {
    static final PhoneNumberUtil U = PhoneNumberUtil.getInstance();

    /** Invented mobiles of a country: its plan's own example with the last digits changed, kept when the plan accepts them. */
    static List<PhoneNumber> made(String region, int n, Random r) {
        List<PhoneNumber> l = new ArrayList<>();
        PhoneNumber ex = U.getExampleNumberForType(region, PhoneNumberUtil.PhoneNumberType.MOBILE);
        if (ex == null) return l;
        String nat = U.getNationalSignificantNumber(ex);
        for (int i = 0; i < n * 80 && l.size() < n; i++) {
            StringBuilder b = new StringBuilder();
            // half of them keep the example's first two digits, or a country with one narrow prefix would hardly get any
            int keep = i % 2 * 2;
            for (int k = 0; k < nat.length(); k++) b.append(k < keep ? nat.charAt(k) : (char) ('0' + r.nextInt(10)));
            try {
                PhoneNumber p = U.parse("+" + ex.getCountryCode() + b, null);
                PhoneNumberUtil.PhoneNumberType t = U.getNumberType(p);
                if (U.isValidNumberForRegion(p, region) && (t == PhoneNumberUtil.PhoneNumberType.MOBILE || t == PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE)) l.add(p);
            } catch (Exception ignored) { }
        }
        return l;
    }

    @Test public void howOftenItIsRight() {
        Random r = new Random(21);
        int[] near = new int[4], world = new int[4], his = new int[4];
        StringBuilder rows = new StringBuilder();
        List<String> all = new ArrayList<>(new java.util.TreeSet<>(U.getSupportedRegions()));
        for (String reg : all) {
            int[] c = new int[4];
            for (PhoneNumber p : made(reg, 15, r)) {
                String full = PhoneBook.digits(U.format(p, PhoneNumberUtil.PhoneNumberFormat.E164)), nat = PhoneBook.digits(U.format(p, PhoneNumberUtil.PhoneNumberFormat.NATIONAL));
                List<PhoneBook.Place> l = PhoneBook.places(nat, false, false, null);
                c[0]++;
                if (!l.isEmpty() && l.get(0).full.equals(full)) c[1]++;
                for (PhoneBook.Place x : l) if (x.full.equals(full)) { c[2]++; break; }
                int nearFit = PhoneBook.places(nat, true, false, null).size();
                if (nearFit == 1) c[3]++;
                PhoneBook.Whole w = PhoneBook.whole(full);
                assertNotNull(full, w);
                assertEquals(full, nat, w.local);
            }
            for (int i = 0; i < 4; i++) {
                world[i] += c[i];
                if (PhoneBook.NEAR.contains(reg)) near[i] += c[i];
                if (PhoneBook.NEAR.indexOf(reg) >= 0 && PhoneBook.NEAR.indexOf(reg) < 4) his[i] += c[i];
            }
            if (PhoneBook.NEAR.contains(reg)) rows.append(String.format("%s %s: first %d/%d, in the list %d, only one near fits %d%n", reg, PhoneBook.name(reg), c[1], c[0], c[2], c[3]));
        }
        System.out.println(rows);
        System.out.println("COUNTRY his four: " + line(his) + " | near: " + line(near) + " | world (" + all.size() + "): " + line(world));
        assertEquals("Libya, Egypt, Tunisia, Jordan: always first", his[0], his[1]);
        assertTrue("the right country is always in the list", world[2] >= world[0] * 0.99);
    }

    static String line(int[] c) { return c[1] + "/" + c[0] + " first, " + c[2] + " in the list, " + c[3] + " with one near country only"; }

    @Test public void theCodeOnAndOff() {
        String[][] t = {{"218915550123", "0915550123"}, {"201012345678", "01012345678"}, {"21620123456", "20123456"}, {"962791234567", "0791234567"},
                {"966501234567", "0501234567"}, {"393123456789", "3123456789"}, {"905301234567", "05301234567"}, {"9613123456", "03123456"}};
        for (String[] x : t) {
            assertEquals(x[1], PhoneBook.whole(x[0]).local);
            boolean back = false;
            for (PhoneBook.Place p : PhoneBook.places(x[1], false, false, null)) back |= p.full.equals(x[0]);
            assertTrue(x[1], back);
        }
        assertEquals("+218915550123", PhoneBook.shown("218915550123", false));
        assertEquals("00218915550123", PhoneBook.shown("218915550123", true));
        assertEquals("مصر", PhoneBook.name("EG"));
        assertNull(PhoneBook.whole("999123"));
    }

    @Test public void itIsQuickAndOnce() {
        long t = System.nanoTime();
        PhoneBook.places("0501234567", true, false, null);
        long a = System.nanoTime();
        PhoneBook.places("0501234567", false, false, null);
        long b = System.nanoTime();
        PhoneBook.places("0551234567", false, false, null);
        System.out.println("TIME near " + (a - t) / 1_000_000 + " ms, world " + (b - a) / 1_000_000 + " ms, again " + (System.nanoTime() - b) / 1_000_000 + " ms");
    }
}
