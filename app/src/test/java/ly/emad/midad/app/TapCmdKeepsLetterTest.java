package ly.emad.midad.app;

import org.junit.Test;

import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** A letter key turned into a command keeps its letter: «بدون» gives it back, also for a key saved by 3.0.1 (letter lost). */
public class TapCmdKeepsLetterTest {
    static KeyDef find(Design d, String out) {
        for (java.util.List<KeyDef> r : d.rows("ar")) for (KeyDef k : r) if (out.equals(k.out)) return k;
        throw new AssertionError(out);
    }

    @Test public void letterComesBack() {
        Design d = Defaults.design();
        KeyDef t = find(d, "ت");
        assertNull(EditOps.setTapCmd(d, t, Cmd.SELECT_ALL));
        assertEquals(Cmd.SELECT_ALL, t.cmd);
        assertNull(EditOps.setTapCmd(d, t, null));
        assertNull(t.cmd);
        assertEquals("ت", t.out);
    }

    @Test public void keySavedWithoutItsLetterGetsTheDefaultOne() {
        Design d = Defaults.design();
        KeyDef t = find(d, "ت");
        t.cmd = Cmd.SELECT_ALL;
        t.out = "";                       // how 3.0.1 saved it
        KeyDef back = KeyDef.fromJson(t.toJson());
        assertNull(EditOps.setTapCmd(d, back, null));
        assertEquals("ت", back.out);
    }
}
