package ly.emad.munazzif;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class PhoneTest {
    private static void ly(String raw, String nat, String intl, Phone.Kind k) {
        Phone p = Phone.parse(raw);
        assertEquals(raw, k, p.kind);
        assertEquals(raw, nat, p.national);
        assertEquals(raw, intl, p.intl);
        assertEquals(raw, intl, p.key);
    }

    @Test public void libyanMobileAllShapes() {
        String[] shapes = {"0912345678", "091 234 5678", "091-234-5678", "(091) 2345678", "+218912345678", "+218 91 234 5678",
                "00218912345678", "00 218 91 234 5678", "218912345678", "+2180912345678", "912345678", "٠٩١٢٣٤٥٦٧٨",
                "+٢١٨٩١٢٣٤٥٦٧٨", "۰۹۱۲۳۴۵۶۷۸", "\u200E+218 91-234-5678\u200F", "091.234.5678"};
        for (String s : shapes) ly(s, "0912345678", "+218912345678", Phone.Kind.LY_MOBILE);
    }

    @Test public void allLibyanMobilePrefixes() {
        for (String pre : new String[]{"091", "092", "093", "094", "095"}) {
            Phone p = Phone.parse(pre + "1234567");
            assertEquals(Phone.Kind.LY_MOBILE, p.kind);
            assertEquals("+218" + pre.substring(1) + "1234567", p.intl);
        }
    }

    @Test public void landlines() {
        ly("061 222 3344", "0612223344", "+218612223344", Phone.Kind.LY_LAND);
        ly("021-3334444", "0213334444", "+218213334444", Phone.Kind.LY_LAND);
        ly("+218 61 2223344", "0612223344", "+218612223344", Phone.Kind.LY_LAND);
        ly("00218612223344", "0612223344", "+218612223344", Phone.Kind.LY_LAND);
        ly("05712345678".substring(0, 9), "057123456", "+21857123456", Phone.Kind.LY_LAND);
        assertArrayEquals(new String[]{"0612223344", "+218612223344"}, Phone.parse("0612223344").forms(true));
        assertArrayEquals(new String[]{"0612223344"}, Phone.parse("0612223344").forms(false));
    }

    @Test public void foreignAlwaysPlusNever00() {
        Phone eg = Phone.parse("00201001234567");
        assertEquals(Phone.Kind.FOREIGN, eg.kind);
        assertEquals("+201001234567", eg.intl);
        assertArrayEquals(new String[]{"+201001234567"}, eg.forms(true));
        assertEquals("+21698123456", Phone.parse("+216 98 123 456").intl);
        assertEquals("+962791234567", Phone.parse("00962 79 123 4567").intl);
        assertEquals(Phone.parse("00201001234567").key, Phone.parse("+20 100 123 4567").key);
        for (String s : new String[]{"0912345678", "00218912345678", "00201001234567", "0612223344"})
            for (String f : Phone.parse(s).forms(true)) assertEquals(s, false, f.startsWith("00"));
    }

    @Test public void shortCodesNeverTouched() {
        for (String s : new String[]{"1415", "1515", "*123#", "*155*1#", "#31#", "100", "0912345678,123", "0912345678;1", "voicemail"}) {
            Phone p = Phone.parse(s);
            assertEquals(s, Phone.Kind.SHORT, p.kind);
            assertEquals(0, p.forms(true).length);
        }
    }

    @Test public void wrongLengthsAreBad() {
        for (String s : new String[]{"091234567", "09123456789", "+21891234567", "+2189123456789", "02133"})
            assertEquals(s, true, Phone.parse(s).kind == Phone.Kind.BAD || Phone.parse(s).kind == Phone.Kind.SHORT);
        assertEquals(Phone.Kind.BAD, Phone.parse("091234567").kind);
        assertEquals(Phone.Kind.BAD, Phone.parse("").kind);
    }

    @Test public void unknownLocalForeignLeftAlone() {
        assertEquals(Phone.Kind.OTHER, Phone.parse("1001234567").kind);
        assertEquals(Phone.Kind.OTHER, Phone.parse("12345678901").kind);
    }

    @Test public void foreignLocalShapesAreNotLibyan() {
        for (String s : new String[]{"0791234567", "0781234567", "0771234567", "01001234567", "01112345678", "01212345678", "01512345678"})
            assertEquals(s, Phone.Kind.OTHER, Phone.parse(s).kind);
        assertEquals(Phone.Kind.LY_LAND, Phone.parse("0712345678").kind); // سبها 071
    }

    @Test public void oneMissingOrExtra() {
        assertEquals(true, Phone.oneMissingOrExtra("91803087", "918030874"));
        assertEquals(true, Phone.oneMissingOrExtra("9180308744", "918030874"));
        assertEquals(true, Phone.oneMissingOrExtra("98030874", "918030874"));
        assertEquals(false, Phone.oneMissingOrExtra("928030874", "918030874"));
        assertEquals(false, Phone.oneMissingOrExtra("9180308", "918030874"));
        assertEquals("91803087", Phone.parse("+21891803087").rest);
    }
}
