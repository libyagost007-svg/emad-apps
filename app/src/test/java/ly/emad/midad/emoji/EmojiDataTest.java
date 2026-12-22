package ly.emad.midad.emoji;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class EmojiDataTest {

    static File asset() {
        String[] tries = {"app/src/main/assets/tools/emoji.txt", "src/main/assets/tools/emoji.txt", "../app/src/main/assets/tools/emoji.txt"};
        for (String t : tries) { File f = new File(t); if (f.isFile()) return f; }
        String p = System.getProperty("midad.root");
        if (p != null) return new File(p, "app/src/main/assets/tools/emoji.txt");
        throw new AssertionError("emoji.txt not found (run from the worktree)");
    }

    static Map<String, List<EmojiData.E>> real(float ver) throws Exception {
        try (Reader r = new InputStreamReader(new FileInputStream(asset()), StandardCharsets.UTF_8)) { return EmojiData.parse(r, ver); }
    }

    @Test public void parsesRealFile() throws Exception {
        Map<String, List<EmojiData.E>> m = real(99f);
        assertEquals(Arrays.asList("smileys", "people", "nature", "food", "travel", "activities", "objects", "symbols", "flags"),
                new ArrayList<>(m.keySet()));
        int n = 0;
        Set<String> seen = new HashSet<>();
        for (List<EmojiData.E> l : m.values()) for (EmojiData.E e : l) {
            n++;
            assertFalse(e.ch.isEmpty());
            assertFalse(e.ch.contains("\t"));
            seen.add(e.ch);
        }
        assertEquals(1906, n);
        assertEquals("😀", m.get("smileys").get(0).ch);
        assertEquals("grinning face", m.get("smileys").get(0).name);
        // every category has a tab icon and an Arabic name
        for (String k : m.keySet()) { assertFalse("•".equals(EmojiData.icon(k))); assertFalse(k.equals(EmojiData.name(k))); }
        EmojiData.E wave = null;
        for (EmojiData.E e : m.get("people")) if (e.ch.equals("👋")) wave = e;
        assertNotNull(wave);
        assertEquals(5, wave.tones.size());
        assertEquals("👋🏻", wave.tones.get(0));
        assertTrue(seen.contains("❤️"));
    }

    @Test public void versionFilter() throws Exception {
        Map<String, List<EmojiData.E>> all = real(99f), old = real(13.0f);
        int a = 0, o = 0;
        for (List<EmojiData.E> l : all.values()) a += l.size();
        for (List<EmojiData.E> l : old.values()) for (EmojiData.E e : l) { o++; assertTrue(e.ver <= 13.0f); }
        assertEquals(a - (7 + 37 + 21 + 28 + 8), o);   // 13.1, 14.0, 15.0, 15.1, 16.0 left out
    }

    @Test public void brokenLines() throws Exception {
        String s = "# comment\n\nsmileys\t😀\tgrinning\t1.0\t\nbad line\nsmileys\t😃\tx\tnot-a-number\t\n"
                + "food\t🍔\thamburger\t0.6\nfuture\t🫩\tnew\t16.0\t\n\tx\ty\t1.0\t\npeople\t👍\tthumbs\t0.6\t👍🏻  👍🏿 \n";
        Map<String, List<EmojiData.E>> m = EmojiData.parse(new StringReader(s), 15.1f);
        assertEquals(Arrays.asList("smileys", "food", "people"), new ArrayList<>(m.keySet()));
        assertEquals(1, m.get("smileys").size());
        assertEquals("🍔", m.get("food").get(0).ch);
        assertTrue(m.get("food").get(0).tones.isEmpty());
        assertEquals(Arrays.asList("👍🏻", "👍🏿"), m.get("people").get(0).tones);
    }

    @Test public void recents() {
        List<String> r = EmojiData.parseRecents("😀 😂  😀 ❤️\n");
        assertEquals(Arrays.asList("😀", "😂", "❤️"), r);
        EmojiData.push(r, "😂");
        assertEquals(Arrays.asList("😂", "😀", "❤️"), r);
        EmojiData.push(r, "");
        EmojiData.push(r, "a b");
        EmojiData.push(r, null);
        assertEquals(3, r.size());
        for (int i = 0; i < 100; i++) EmojiData.push(r, "x" + i);
        assertEquals(EmojiData.MAX_RECENT, r.size());
        assertEquals("x99", r.get(0));
        assertEquals(r, EmojiData.parseRecents(EmojiData.joinRecents(r)));
        assertTrue(EmojiData.parseRecents(null).isEmpty());
    }

    @Test public void stylesNeverOfferIphoneOrWhatsapp() {
        assertEquals(Arrays.asList("system", "noto", "twemoji", "openmoji", "fluent", "blob"), Arrays.asList(EmojiFonts.STYLES));
        for (String[] p : EmojiFonts.PACKS) {
            String all = String.join(" ", p).toLowerCase();
            assertFalse(all.contains("iphone") || all.contains("apple") || all.contains("ios") || all.contains("whatsapp")
                    || all.contains("ايفون") || all.contains("آيفون") || all.contains("واتساب"));
        }
        for (String s : EmojiFonts.STYLES) assertNotNull(EmojiFonts.pack(s));
    }
}
