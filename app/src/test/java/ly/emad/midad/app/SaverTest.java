package ly.emad.midad.app;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.Design;

import static org.junit.Assert.*;

/** Draft + profiles + saving rules of the settings pages. */
public class SaverTest {
    static final class Mem implements Saver.Store {
        Map<String, Object> prefs = new HashMap<>();
        String profiles;
        int prefWrites, profileWrites;
        @Override public Map<String, Object> readPrefs() { return new HashMap<>(prefs); }
        @Override public void writePrefs(Map<String, Object> all) {
            prefWrites++;
            prefs = new HashMap<>();
            for (String k : Keys.ALL.keySet()) if (all.get(k) != null) prefs.put(k, all.get(k));
        }
        @Override public String readProfiles() { return profiles; }
        @Override public void writeProfiles(String json) { profileWrites++; profiles = json; }
    }

    Mem store;
    Draft draft;
    Saver saver;

    @Before public void setUp() {
        store = new Mem();
        draft = new Draft();
        saver = new Saver(store, draft);
        saver.load();
    }

    @Test public void draftReadsEditsFirstThenSavedThenDefault() {
        store.prefs.put(Prefs.SUG_COUNT, 5);
        saver.load();
        assertEquals(5, draft.i(Prefs.SUG_COUNT, 3));
        assertTrue(draft.b(Prefs.VIBRATE, true));         // missing → caller's default
        draft.put(Prefs.SUG_COUNT, 2);
        assertEquals(2, draft.i(Prefs.SUG_COUNT, 3));
        assertEquals(5, store.prefs.get(Prefs.SUG_COUNT)); // nothing reaches the real settings before «حفظ»
        assertEquals(1, draft.count());
        draft.put(Prefs.SUG_COUNT, 5);                     // back to the saved value: not an edit any more
        assertEquals(0, draft.count());
        draft.put(Prefs.VIBRATE, true);                    // same as the default: not an edit
        assertEquals(0, draft.count());
        draft.put(Prefs.VIBRATE, false);
        draft.put(Prefs.THEME, "neon");
        assertEquals(2, draft.count());
        draft.put("not_a_key", 1);                          // unknown keys are ignored
        assertEquals(2, draft.count());
    }

    @Test public void wrongTypesFallBackToDefault() {
        store.prefs.put(Prefs.SUG_COUNT, "x");
        saver.load();
        assertEquals(3, draft.i(Prefs.SUG_COUNT, 3));
        draft.put(Prefs.SUG_COUNT, "4");                   // a number as text is coerced
        assertEquals(4, draft.i(Prefs.SUG_COUNT, 3));
    }

    @Test public void listenersHearEveryChange() {
        int[] n = {0};
        draft.listen(() -> n[0]++);
        draft.put(Prefs.SOUND, true);
        draft.put(Prefs.SOUND, true); // same value: no event
        draft.discard();
        assertEquals(2, n[0]);
    }

    @Test public void firstSaveGoesStraightToProfileInUse() {
        assertEquals(Keys.DEFAULT_PROFILE, saver.inUse());
        assertFalse("first save must not ask", saver.askBeforeSave());
        draft.put(Prefs.SOUND, true);
        saver.saveInUse();
        assertEquals(Boolean.TRUE, store.prefs.get(Prefs.SOUND));
        assertEquals(Keys.DEFAULT_PROFILE, store.prefs.get(Prefs.PROFILE));
        assertEquals(0, draft.count());
        assertTrue("later saves ask", saver.askBeforeSave());
        Profiles p = Profiles.parse(store.profiles);
        assertTrue(p.savedOnce);
        assertEquals(1, p.list.size());
        assertEquals(Boolean.TRUE, p.find(Keys.DEFAULT_PROFILE).values.get(Prefs.SOUND));
        // a new session still knows a save happened
        Saver again = new Saver(store, new Draft());
        again.load();
        assertTrue(again.askBeforeSave());
    }

    @Test public void saveOverUpdatesProfileAndRealSettings() {
        draft.put(Prefs.SOUND, true);
        saver.saveInUse();
        draft.put(Prefs.LONG_MS, 500);
        saver.saveOver(saver.inUse());
        assertEquals(500, store.prefs.get(Prefs.LONG_MS));
        Profiles p = Profiles.parse(store.profiles);
        assertEquals(1, p.list.size());
        assertEquals(500, p.find(Keys.DEFAULT_PROFILE).values.get(Prefs.LONG_MS));
        assertEquals(Boolean.TRUE, p.find(Keys.DEFAULT_PROFILE).values.get(Prefs.SOUND));
    }

    @Test public void saveAsNewNameCreatesUsesAndApplies() {
        draft.put(Prefs.SOUND, true);
        saver.saveInUse();
        draft.put(Prefs.THEME, "gold");
        assertEquals("توجد إعدادات بالاسم نفسه", saver.saveAsNew(Keys.DEFAULT_PROFILE));
        assertEquals("اكتب اسم", saver.saveAsNew("  "));
        assertEquals(1, draft.count()); // a refused name saves nothing
        assertNull(saver.saveAsNew(" الشغل "));
        assertEquals("الشغل", saver.inUse());
        assertEquals("الشغل", store.prefs.get(Prefs.PROFILE));
        assertEquals("gold", store.prefs.get(Prefs.THEME));
        Profiles p = Profiles.parse(store.profiles);
        assertEquals(2, p.list.size());
        assertNull("old profile unchanged", p.find(Keys.DEFAULT_PROFILE).values.get(Prefs.THEME));
        assertEquals("gold", p.find("الشغل").values.get(Prefs.THEME));
        assertEquals(Boolean.TRUE, p.find("الشغل").values.get(Prefs.SOUND));
        assertFalse("profile values never hold the name in use", p.find("الشغل").values.containsKey(Prefs.PROFILE));
    }

    @Test public void discardDropsEditsOnly() {
        draft.put(Prefs.SOUND, true);
        int writes = store.prefWrites;
        saver.discard();
        assertEquals(0, draft.count());
        assertFalse(draft.b(Prefs.SOUND, false));
        assertEquals(writes, store.prefWrites);
        assertFalse(saver.askBeforeSave());
    }

    @Test public void switchingAppliesAllKeys() {
        draft.put(Prefs.SOUND, true);
        draft.put(Prefs.LONG_MS, 600);
        saver.saveInUse();
        draft.put(Prefs.SOUND, null); // back to default
        draft.put(Prefs.THEME, "neon");
        draft.put(Prefs.CLIP_KEEP, "1h");
        assertNull(saver.saveAsNew("ثاني"));
        assertEquals("neon", store.prefs.get(Prefs.THEME));
        assertNull(store.prefs.get(Prefs.SOUND));
        // back to the first: every key of it, and keys it doesn't have go back to their default
        draft.put(Prefs.SUG_COUNT, 7); // an unsaved edit is dropped by a switch
        assertTrue(saver.switchTo(Keys.DEFAULT_PROFILE));
        assertEquals(Keys.DEFAULT_PROFILE, store.prefs.get(Prefs.PROFILE));
        assertEquals(Boolean.TRUE, store.prefs.get(Prefs.SOUND));
        assertEquals(600, store.prefs.get(Prefs.LONG_MS));
        assertNull(store.prefs.get(Prefs.THEME));
        assertNull(store.prefs.get(Prefs.CLIP_KEEP));
        assertEquals(0, draft.count());
        assertEquals(3, draft.i(Prefs.SUG_COUNT, 3));
        assertTrue(saver.switchTo("ثاني"));
        assertEquals("neon", store.prefs.get(Prefs.THEME));
        assertEquals("1h", store.prefs.get(Prefs.CLIP_KEEP));
        assertEquals(600, store.prefs.get(Prefs.LONG_MS));
        assertFalse(saver.switchTo("مش موجود"));
    }

    @Test public void renameAndDelete() {
        draft.put(Prefs.SOUND, true);
        saver.saveInUse();
        assertNull(saver.saveAsNew("ب"));
        assertNotNull(saver.delete("ب")); // in use
        assertNull(saver.rename("ب", "ج"));
        assertEquals("ج", saver.inUse());
        assertEquals("ج", store.prefs.get(Prefs.PROFILE));
        assertNotNull(saver.rename(Keys.DEFAULT_PROFILE, "ج")); // taken
        assertNull(saver.rename(Keys.DEFAULT_PROFILE, "أ"));
        assertEquals("ج", saver.inUse());
        assertNull(saver.delete("أ"));
        assertEquals(1, Profiles.parse(store.profiles).list.size());
        assertEquals(0, draft.count()); // renaming the one in use is not an unsaved edit
    }

    @Test public void profileJsonRoundTripIncludingDesign() {
        Design d = Defaults.design();
        String id = d.rows("ar").get(0).get(0).id;
        ly.emad.midad.app.EditOps.moveKey(d, id, "ar", 2, 0);
        d.find(id).bg = 0xFF123456;
        d.find(id).pops.add("ڨ");
        String json = d.toJson().toString();
        Map<String, Object> v = new LinkedHashMap<>();
        v.put(Prefs.DESIGN, json);
        v.put(Prefs.PHRASES, "[{\"k\":\"الس\",\"v\":\"السلام عليكم ورحمة الله وبركاته\"}]");
        v.put(Prefs.SUG_COUNT, 6);
        v.put(Prefs.LENS, false);
        v.put(Prefs.THEME, "neon");
        v.put(Prefs.PROFILE, "يتشال");
        Profiles ps = new Profiles();
        Profiles.Profile p = new Profiles.Profile("تجربة");
        Profiles.fill(p, v);
        ps.list.add(p);
        ps.savedOnce = true;
        Profiles back = Profiles.parse(ps.toJson());
        assertTrue(back.savedOnce);
        Profiles.Profile q = back.find("تجربة");
        assertNotNull(q);
        assertEquals(json, q.values.get(Prefs.DESIGN));
        assertEquals(6, q.values.get(Prefs.SUG_COUNT));
        assertEquals(Boolean.FALSE, q.values.get(Prefs.LENS));
        assertEquals("neon", q.values.get(Prefs.THEME));
        assertEquals(v.get(Prefs.PHRASES), q.values.get(Prefs.PHRASES));
        assertFalse(q.values.containsKey(Prefs.PROFILE));
        Design d2 = Design.load((String) q.values.get(Prefs.DESIGN));
        assertEquals(0xFF123456, d2.find(id).bg);
        assertEquals("ڨ", d2.find(id).pops.get(d2.find(id).pops.size() - 1));
        assertEquals("ar", d2.locate(id)[0]);
        assertEquals(2, d2.locate(id)[1]);
        assertEquals(0, d2.locate(id)[2]);
    }

    @Test public void brokenProfilesFileStartsFresh() {
        store.profiles = "{broken";
        Saver s = new Saver(store, new Draft());
        s.load();
        assertEquals(1, s.profiles().list.size());
        assertEquals(Keys.DEFAULT_PROFILE, s.profiles().list.get(0).name);
        assertFalse(s.askBeforeSave());
    }
}
