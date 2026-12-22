package ly.emad.midad.smart;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

public class SmartLogicTest {
    @Test public void luhnAndExpiry() {
        assertTrue(Vault.luhn("4111 1111 1111 1111"));
        assertFalse(Vault.luhn("4111 1111 1111 1112"));
        assertTrue(Vault.expiryOk("09/27"));
        assertFalse(Vault.expiryOk("13/27"));
    }

    @Test public void csvQuotesAndNewlines() {
        List<List<String>> r = Vault.csv("name,url,username,password\r\n\"A, B\",https://x.com,u1,\"p\"\"1\"\nC,,u2,\"multi\nline\"\n");
        assertEquals(3, r.size());
        assertEquals("A, B", r.get(1).get(0));
        assertEquals("p\"1", r.get(1).get(3));
        assertEquals("multi\nline", r.get(2).get(3));
    }

    @Test public void generatedPasswordHasAllKinds() {
        String p = Vault.generate(16);
        assertEquals(16, p.length());
        assertTrue(p.matches(".*[a-z].*") && p.matches(".*[A-Z].*") && p.matches(".*[0-9].*") && p.matches(".*[^a-zA-Z0-9].*"));
    }

    @Test public void whisperJunkIsDropped() {
        assertEquals("", AiVoice.filter("شكرا على المشاهدة"));
        assertEquals("", AiVoice.filter("Thanks for watching!"));
        assertEquals("مرحبا كيف حالك", AiVoice.filter("مرحبا كيف حالك"));
    }

    @Test public void replyQuotesStripped() {
        assertEquals("مرحبا", Ai.clean("«مرحبا»"));
        assertEquals("Hello", Ai.clean("\"Hello\""));
        assertEquals("a \"b\" c", Ai.clean("a \"b\" c"));
    }

    @Test public void gifIsWellFormed() throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        GifEncoder g = new GifEncoder(o, 64, 48);
        int[] px = new int[64 * 48];
        for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (i * 2654435761L > 0 ? (int) (i * 2654435761L) & 0xFFFFFF : i);
        g.addFrame(px, 100);
        g.addFrame(px, 100);
        g.finish();
        byte[] b = o.toByteArray();
        assertEquals("GIF89a", new String(b, 0, 6, "US-ASCII"));
        assertEquals(0x3B, b[b.length - 1]);
        assertEquals(64, (b[6] & 0xff) | (b[7] & 0xff) << 8);
    }

    @Test public void langNorm() {
        assertEquals("he", Langs.norm("iw"));
        assertEquals("zh", Langs.norm("zh-CN"));
        assertEquals("العربية", Langs.name("ar"));
    }
}
