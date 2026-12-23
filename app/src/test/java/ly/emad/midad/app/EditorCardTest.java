package ly.emad.midad.app;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;

/** 3.1 «بطاقة الزر»: undo, per-key reset, letter warnings and the summary line (his «شن يصير لو» cases). */
public class EditorCardTest {
    private static KeyDef byOut(Design d, String out) {
        for (List<KeyDef> r : d.rows("ar")) for (KeyDef k : r) if (out.equals(k.out) && !k.isCmd()) return k;
        return null;
    }

    @Test public void undoGoesBackUpTo30Steps() {
        Design d = Defaults.design();
        EditOps.History h = new EditOps.History(d.toJson().toString());
        String start = d.toJson().toString();
        KeyDef ta = byOut(d, "ت");
        for (int i = 0; i < 40; i++) { ta.w = 1f + (i % 2 == 0 ? 0.25f : 0.5f); h.changed(d.toJson().toString()); }
        assertEquals(EditOps.History.MAX, h.size());
        int n = 0;
        String last = null;
        while (h.canUndo()) { last = h.undo(); n++; }
        assertEquals(30, n);
        assertNotEquals(start, last); // the 10 oldest steps are gone
        assertNull(h.undo());
        // no real change = no step
        EditOps.History h2 = new EditOps.History(start);
        h2.changed(start);
        assertFalse(h2.canUndo());
    }

    @Test public void undoBringsBackTheSymbolsAfterACommand() {
        Design d = Defaults.design();
        EditOps.History h = new EditOps.History(d.toJson().toString());
        KeyDef ya = byOut(d, "ي");
        assertFalse(ya.pops.isEmpty());
        EditOps.setLongCmd(ya, Cmd.SELECT_ALL);
        h.changed(d.toJson().toString());
        assertTrue(ya.pops.isEmpty());
        Design back = Design.load(h.undo());
        KeyDef ya2 = back.find(ya.id);
        assertNull(ya2.longCmd);
        assertTrue(ya2.pops.contains("ى"));
    }

    @Test public void resetOneKeyOnly() {
        Design d = Defaults.design();
        KeyDef ta = byOut(d, "ت"), ba = byOut(d, "ب");
        EditOps.setLongCmd(ta, Cmd.SELECT_ALL);
        ta.w = 2f; ta.bg = 0xFF112233;
        ba.w = 1.5f;
        assertTrue(EditOps.resetKey(ta));
        assertNull(ta.longCmd);
        assertEquals(1f, ta.w, 1e-4);
        assertEquals(0, ta.bg);
        assertEquals("{", ta.hint);       // its corner symbol is back
        assertEquals(1.5f, ba.w, 1e-4);   // the other key is untouched
        // a key he added has no original
        KeyDef added = EditOps.textKey("لا");
        added.id = d.newId();
        assertFalse(EditOps.hasOriginal(added.id));
        assertFalse(EditOps.resetKey(added));
    }

    @Test public void warnsAboutAMissingOrRepeatedLetter() {
        Design d = Defaults.design();
        assertTrue(EditOps.warnings(d).isEmpty());
        KeyDef tha = byOut(d, "ث");
        EditOps.delete(d, tha.id);
        List<String> w = EditOps.warnings(d);
        assertTrue(w.toString(), w.contains("الحرف ث مش موجود في الكيبورد"));
        EditOps.addKeyAfter(d, null, "ar", EditOps.textKey("ت"));
        w = EditOps.warnings(d);
        assertTrue(w.toString(), w.contains("ت موجود مرتين"));
        // a word key like «لا» is no letter: no warning for it
        Design d2 = Defaults.design();
        EditOps.addKeyAfter(d2, null, "ar", EditOps.textKey("لا"));
        assertTrue(EditOps.warnings(d2).isEmpty());
    }

    @Test public void summaryLine() {
        Design d = Defaults.design();
        KeyDef ta = byOut(d, "ت");
        assertEquals("يكتب ت · مطوّل: {", EditOps.summary(ta));
        EditOps.setLongCmd(ta, Cmd.SELECT_ALL);
        assertEquals("يكتب ت · مطوّل: تحديد الكل", EditOps.summary(ta));
        KeyDef n = EditOps.textKey("لا");
        assertEquals("يكتب لا · مطوّل: ما فيش", EditOps.summary(n));
    }

    @Test public void longPressShowsEverything() {
        Design d = Defaults.design();
        assertEquals("يطلع: =  ى  ئ", EditOps.longShows(byOut(d, "ي")));
        assertEquals("يطلع: ]  أ  إ  آ  ء  ٱ", EditOps.longShows(byOut(d, "ا")));
        KeyDef ta = byOut(d, "ت");
        EditOps.setLongCmd(ta, Cmd.SELECT_ALL);
        assertEquals("يدير: تحديد الكل", EditOps.longShows(ta));
        assertEquals("ما يطلع شي", EditOps.longShows(EditOps.textKey("لا")));
    }
}
