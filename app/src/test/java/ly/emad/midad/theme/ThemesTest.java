package ly.emad.midad.theme;

import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.kb.KeyDef;
import ly.emad.midad.kb.KeyColors;

import static org.junit.Assert.*;

/** Built-in themes: every theme parses and resolves (day, night, every period, palettes), labels and hints stay readable on
 *  their keys, a key's own colours override the theme for that key only. Run from the repo root or app/. */
public class ThemesTest {
    static List<JSONObject> all;
    static Map<String, JSONObject> byId;

    static final int[] ROLES = {KTheme.ROLE_LETTER, KTheme.ROLE_FN, KTheme.ROLE_ACCENT, KTheme.ROLE_SPACE, KTheme.ROLE_SHIFT,
            KTheme.ROLE_DELETE, KTheme.ROLE_MODE, KTheme.ROLE_DIGIT, KTheme.ROLE_EMOJI, KTheme.ROLE_LANG};
    static final String[] CONTOURS = {"ROUNDED", "HEXAGON", "CAPSULE", "CHAMFERED", "WAVE", "LEAF", "ARCH", "SLANTED", "BEVELED",
            "SHIELD", "CONCAVE", "BLADE", "MOLDED", "PIXEL", "CAT_STICKER", "PUPPY_COOKIE", "RIBBON", "PLUSH"};
    static final String[] ART = {"glitter", "hearts", "bow", "stars", "smoke", "web", "planet", "blackstar", "star", "cat", "moon", "space", "vinyl"};

    @BeforeClass public static void load() throws Exception {
        Path p = Paths.get("app/src/main/assets/themes/builtin.json");
        if (!Files.exists(p)) p = Paths.get("src/main/assets/themes/builtin.json");
        all = ThemeBook.parse(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
        byId = ThemeBook.index(all);
    }

    /** Every way a theme can resolve: day, night, and (time themes) every period of the day. */
    static List<KTheme> variants(String id) {
        List<KTheme> l = new ArrayList<>();
        int[] hours = {6, 12, 16, 19, 23};
        for (boolean night : new boolean[]{false, true})
            for (int h : hours) {
                KTheme t = ThemeBook.build(byId, id, night, h, ThemeBook.TEST_PALETTES);
                assertNotNull(id, t);
                l.add(t);
                if (!byId.get(id).optBoolean("time")) break;
            }
        return l;
    }

    @Test public void allThemesParse() {
        assertEquals("built-in records", 135, all.size());   // 3.1.12: + آيفون 7 (تلقائي، نهاري، ليلي)
        Set<String> ids = new HashSet<>();
        int listed = 0;
        for (JSONObject o : all) {
            String id = o.optString("id");
            assertFalse("empty id", id.isEmpty());
            assertTrue("duplicate id " + id, ids.add(id));
            assertFalse("no name " + id, o.optString("name").isEmpty());
            if (!o.optBoolean("hidden")) listed++;
            ThemeEntry e = ThemeBook.entry(byId, o);
            assertTrue(id + " category " + e.category, Arrays.asList(ThemeBook.CATEGORIES).contains(e.category));
            for (KTheme t : variants(id)) {
                assertEquals(id, t.id);
                assertEquals(id + " opaque background", 0xFF, Col.a(t.bg));
                assertTrue(id + " contour " + t.contour, Arrays.asList(CONTOURS).contains(t.contour));
                assertTrue(id + " scene", t.bgScene >= 0 && t.bgScene <= 7);
                assertTrue(id + " radius", t.radiusPct >= -1 && t.radiusPct <= 50);
                assertTrue(id + " depth", t.keyDepthDp >= 0 && t.keyDepthDp <= 6);
                if (t.bgImage != null) assertTrue(id + " picture " + t.bgImage, Arrays.asList("gen:felt_pink", "gen:plaid_mint", "gen:collage").contains(t.bgImage));
                for (String art : t.keyPics.values()) assertTrue(id + " key picture " + art, art.startsWith("art:") && Arrays.asList(ART).contains(art.substring(4)));
                for (int c : new int[]{t.bg, t.key, t.keyFn, t.text, t.accent, t.preview})
                    assertTrue(id + " colour set", c != 0);
            }
            // auto themes point at members that exist
            if (o.has("autoDay")) { assertTrue(id, byId.containsKey(o.optString("autoDay"))); assertTrue(id, byId.containsKey(o.optString("autoNight"))); }
        }
        assertEquals("themes in the gallery", 134, listed);
    }

    @Test public void autoThemesFollowDayAndNight() {
        KTheme day = ThemeBook.build(byId, "ios", false, 12, ThemeBook.TEST_PALETTES), night = ThemeBook.build(byId, "ios", true, 12, ThemeBook.TEST_PALETTES);
        assertEquals("ios", day.id);
        assertEquals("آيفون (تلقائي)", day.name);
        assertFalse(day.dark);
        assertTrue(night.dark);
        assertEquals(ThemeBook.build(byId, "ios_light", false, 12, ThemeBook.TEST_PALETTES).key, day.key);
        // time themes change with the hour
        assertNotEquals(ThemeBook.build(byId, "time_sky", false, 7, ThemeBook.TEST_PALETTES).bg, ThemeBook.build(byId, "time_sky", false, 23, ThemeBook.TEST_PALETTES).bg);
        assertNull(ThemeBook.build(byId, "no_such_theme", false, 12, ThemeBook.TEST_PALETTES));
    }

    @Test public void labelsAndHintsReadableEverywhere() {
        int fixedLabels = 0, fixedHints = 0, checked = 0;
        for (JSONObject o : all) {
            String id = o.optString("id");
            for (KTheme t : variants(id)) {
                long[] times = t.rgb > 0 ? new long[]{0, 1234, 5000, 9999, 20000} : new long[]{0};
                for (int role : ROLES)
                    for (int row = 0; row < 6; row++)
                        for (int col = 0; col < 12; col++) {
                            int body = t.keyBody(role, row, col);
                            for (long tm : times) {
                                float fx = (col + 0.5f) / 12f, fy = (row + 0.5f) / 6f;
                                int raw = Col.over(t.rawLabel(role, row, col, fx, fy, tm), body);
                                int lab = Col.over(t.label(role, row, col, fx, fy, tm), body);
                                double cr = Col.contrast(lab, body);
                                assertTrue(id + " label role " + role + " r" + row + "c" + col + " " + cr, cr >= KTheme.LABEL_MIN - 0.01);
                                if (Col.contrast(raw, body) < KTheme.LABEL_MIN) fixedLabels++;
                                checked++;
                            }
                            int h = Col.over(t.hintOn(body), body);
                            assertTrue(id + " hint " + role, Col.contrast(h, body) >= KTheme.HINT_MIN - 0.01);
                            if (Col.contrast(Col.over(t.hint, body), body) < KTheme.HINT_MIN) fixedHints++;
                        }
                assertTrue(id + " preview", Col.contrast(Col.over(t.popupText(), t.popupBg()), t.popupBg()) >= 4.49);
                assertTrue(id + " selected", Col.contrast(Col.over(t.selectedText(), t.selectedBg()), t.selectedBg()) >= 4.49);
                assertTrue(id + " bar", Col.contrast(Col.over(t.barText(), t.bg | 0xFF000000), t.bg | 0xFF000000) >= 4.49);
                assertTrue(id + " bar accent", Col.contrast(Col.over(t.barAccent(), t.bg | 0xFF000000), t.bg | 0xFF000000) >= 2.99);
            }
        }
        System.out.println("contrast checks: " + checked + " labels, corrected labels " + fixedLabels + ", corrected hints " + fixedHints);
    }

    @Test public void readableKeepsGoodColoursAndFixesBadOnes() {
        assertEquals(0xFF000000, Col.readable(0xFF000000, 0xFFFFFFFF, 3.0));           // already fine: unchanged
        assertEquals(0xFF123456, Col.readable(0xFF123456, 0xFFFFFFFF, 3.0));
        int fixed = Col.readable(0xFFFFFFFF, 0xFFFFE15A, 3.0);                           // white on yellow → darker
        assertTrue(Col.contrast(fixed, 0xFFFFE15A) >= 3.0);
        int fixed2 = Col.readable(0xFF333333, 0xFF222222, 3.0);                          // dark grey on dark → lighter
        assertTrue(Col.contrast(fixed2, 0xFF222222) >= 3.0);
        assertTrue(Col.lum(fixed2) > Col.lum(0xFF333333));
        assertEquals(0xFFFF0000, Col.hsv(0, 1, 1));
        assertEquals(0xFF00FF00, Col.hsv(120, 1, 1));
        assertEquals(0xFF0000FF, Col.hsv(240, 1, 1));
    }

    @Test public void ownKeyColourOverridesThemeForThatKeyOnly() {
        KTheme t = ThemeBook.build(byId, "rows_rainbow", false, 12, ThemeBook.TEST_PALETTES);
        KeyDef plain = new KeyDef();
        plain.out = "ب";
        int[] themeC = KeyColors.themedColours(t, plain, KTheme.ROLE_LETTER, 1, 3, false, t.accent, t.accentText);
        assertEquals(0, themeC[3]);
        assertEquals(t.keyBody(KTheme.ROLE_LETTER, 1, 3), themeC[0]);
        assertEquals(t.label(KTheme.ROLE_LETTER, 1, 3), themeC[1]);

        // own key colour + own text colour: exactly those
        KeyDef own = plain.copy();
        own.bg = 0xFF102030;
        own.fg = 0xFFFFC0C0;
        int[] c = KeyColors.themedColours(t, own, KTheme.ROLE_LETTER, 1, 3, false, t.accent, t.accentText);
        assertEquals(0xFF102030, c[0]);
        assertEquals(0xFF102030, c[3]);
        assertEquals(0xFFFFC0C0, c[1]);

        // own key colour without a text colour: readable text chosen for that key
        KeyDef ownBgOnly = plain.copy();
        ownBgOnly.bg = 0xFF0A0A0A;
        c = KeyColors.themedColours(t, ownBgOnly, KTheme.ROLE_LETTER, 1, 3, false, t.accent, t.accentText);
        assertEquals(0xFF0A0A0A, c[0]);
        assertTrue(Col.contrast(Col.over(c[1], 0xFF0A0A0A), 0xFF0A0A0A) >= KTheme.LABEL_MIN);
        assertTrue(Col.contrast(Col.over(c[2], 0xFF0A0A0A), 0xFF0A0A0A) >= KTheme.HINT_MIN);

        // own text colour only: the theme's key colour stays
        KeyDef ownFgOnly = plain.copy();
        ownFgOnly.fg = 0xFF00FF00;
        c = KeyColors.themedColours(t, ownFgOnly, KTheme.ROLE_LETTER, 1, 3, false, t.accent, t.accentText);
        assertEquals(0, c[3]);
        assertEquals(t.keyBody(KTheme.ROLE_LETTER, 1, 3), c[0]);
        assertEquals(0xFF00FF00, c[1]);

        // the neighbour key is untouched by another key's colours
        int[] n = KeyColors.themedColours(t, plain, KTheme.ROLE_LETTER, 1, 4, false, t.accent, t.accentText);
        assertEquals(t.keyBody(KTheme.ROLE_LETTER, 1, 4), n[0]);
        assertEquals(0, n[3]);

        // active shift: accent body, accent text; a shift with its own colour keeps it
        KeyDef sh = new KeyDef();
        sh.cmd = "k:shift";
        c = KeyColors.themedColours(t, sh, KTheme.ROLE_SHIFT, 3, 0, true, 0xFF0A84FF, 0xFFFFFFFF);
        assertEquals(0xFF0A84FF, c[0]);
        assertEquals(0xFF0A84FF, c[3]);
        assertEquals(0xFFFFFFFF, c[1]);

        // default look: own colours win too, readable text when only a key colour was chosen
        KeyDef d = plain.copy();
        d.bg = 0xFF000000;
        int[] p = KeyColors.plainColours(d, false, d.bg, 0xFFF1F3F4, 0xFF7A7F87, 0xFFB8892B, 0xFFFFFFFF, 0xFFE4E7EB);
        assertEquals(0xFF000000, p[0]);
        assertTrue(Col.contrast(Col.over(p[2], 0xFF000000), 0xFF000000) >= KTheme.HINT_MIN);
    }

    @Test public void darkKeyThemesKeepReadableHints() {
        // themes whose keys are dark: the hint on letters must stay readable (the owner's corner symbols)
        int dark = 0;
        for (JSONObject o : all) {
            KTheme t = ThemeBook.build(byId, o.optString("id"), true, 22, ThemeBook.TEST_PALETTES);
            int body = t.keyBody(KTheme.ROLE_LETTER, 1, 1);
            if (Col.lum(body) < 0.2) {
                dark++;
                assertTrue(t.id, Col.contrast(Col.over(t.hint(KTheme.ROLE_LETTER, 1, 1), body), body) >= KTheme.HINT_MIN - 0.01);
                assertTrue(t.id, Col.contrast(Col.over(t.label(KTheme.ROLE_LETTER, 1, 1), body), body) >= KTheme.LABEL_MIN - 0.01);
            }
        }
        assertTrue("dark-key themes found: " + dark, dark > 30);
    }

    @Test public void categoriesCoverGallery() {
        Map<String, Integer> count = new java.util.LinkedHashMap<>();
        for (JSONObject o : all) {
            if (o.optBoolean("hidden")) continue;
            ThemeEntry e = ThemeBook.entry(byId, o);
            count.merge(e.category, 1, Integer::sum);
            assertEquals(e.category, e.tags.get(0));
        }
        System.out.println("categories: " + count);
        assertTrue(count.containsKey("تلقائية نهار وليل"));
        assertTrue(count.containsKey("متحركة"));
    }
}
