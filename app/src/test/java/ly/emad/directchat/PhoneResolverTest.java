package ly.emad.directchat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class PhoneResolverTest {
    private static void check(String in, String region, String e164) {
        PhoneResolver.Match m = PhoneResolver.resolve(PhoneResolver.extract(in)).get(0);
        assertEquals(in, e164, m.e164);
        assertEquals(in, region, m.region);
    }

    @Test public void libya() {
        for (String s : new String[]{"0912345678", "912345678", "218912345678", "00218912345678",
                "+218 91 234 5678", "+218 0912345678", "٠٩١٢٣٤٥٦٧٨", "اتصل على 091-2345678 الآن",
                "‪+218 91-2345678‬", "https://wa.me/218912345678"}) {
            check(s, "LY", "+218912345678");
        }
    }

    @Test public void others() {
        check("20123456", "TN", "+21620123456");
        check("+216 20 123 456", "TN", "+21620123456");
        check("01001234567", "EG", "+201001234567");
        check("00447400123456", "GB", "+447400123456");
    }

    @Test public void notPhones() {
        assertNull(PhoneResolver.extract("مرحبا"));
        assertNull(PhoneResolver.extract("12345"));
    }
}
