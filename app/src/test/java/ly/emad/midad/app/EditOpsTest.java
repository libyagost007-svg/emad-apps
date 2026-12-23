package ly.emad.midad.app;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;

import static org.junit.Assert.*;

/** The key editor's operations on a design. */
public class EditOpsTest {
    Design d;

    @Before public void setUp() { d = Defaults.design(); }

    String idOf(String page, String out) {
        for (List<KeyDef> r : d.rows(page)) for (KeyDef k : r) if (out.equals(k.out)) return k.id;
        throw new AssertionError(out);
    }

    String idOfCmd(String page, String cmd) {
        for (List<KeyDef> r : d.rows(page)) for (KeyDef k : r) if (cmd.equals(k.cmd)) return k.id;
        throw new AssertionError(cmd);
    }

    List<String> row(String page, int r) {
        List<String> l = new ArrayList<>();
        for (KeyDef k : d.rows(page).get(r)) l.add(k.isCmd() ? k.cmd : k.out);
        return l;
    }

    @Test public void moveWithinRowForwardAndBack() {
        String dad = idOf("ar", "ض");
        assertTrue(EditOps.moveKey(d, dad, "ar", 0, 3)); // without ض the row is ص ق ف غ …: before غ
        assertEquals("[ص, ق, ف, ض, غ, ع, ه, خ, ح, ج]", row("ar", 0).toString());
        assertTrue(EditOps.moveKey(d, dad, "ar", 0, 0));
        assertEquals("ض", row("ar", 0).get(0));
        assertFalse("same place is no change", EditOps.moveKey(d, dad, "ar", 0, 0));
        assertTrue(EditOps.moveKey(d, dad, "ar", 0, 99)); // clamped to the end
        assertEquals("ض", row("ar", 0).get(9));
    }

    @Test public void moveToAnotherRowAndPage() {
        String q = idOf("ar", "ق");
        assertTrue(EditOps.moveKey(d, q, "ar", 2, 1));
        assertEquals("ق", row("ar", 2).get(1));
        assertEquals(9, d.rows("ar").get(0).size());
        assertEquals(11, d.rows("ar").get(2).size());
        assertTrue(EditOps.moveToPage(d, q, "en"));
        List<List<KeyDef>> en = d.rows("en");
        assertEquals(q, en.get(en.size() - 1).get(en.get(en.size() - 1).size() - 1).id);
        assertEquals("en", EditOps.pageOf(d, q));
    }

    @Test public void lastKeyOfRowMovingDownRemovesItsRowAndLandsRight() {
        // a row with one key, moved into the row two below it: the emptied row goes, the target is still the intended row
        int r = EditOps.addRowBelow(d, "ar", 0);           // empty row 1
        String x = idOf("ar", "ض");
        assertTrue(EditOps.moveKey(d, x, "ar", r, 0));     // ض alone in row 1
        assertEquals("[ض]", row("ar", 1).toString());
        int before = d.rows("ar").size();
        assertTrue(EditOps.moveKey(d, x, "ar", 3, 2));     // into the row ظ ط … (row 3 now)
        assertEquals(before - 1, d.rows("ar").size());
        assertEquals("ظ", row("ar", 2).get(0));
        assertEquals("ض", row("ar", 2).get(2));
    }

    @Test public void anotherEmptyRowSurvivesWhenARowEmpties() {
        int r1 = EditOps.addRowBelow(d, "ar", 0);           // empty row 1
        String x = idOf("ar", "ض");
        assertTrue(EditOps.moveKey(d, x, "ar", r1, 0));     // ض alone in row 1
        EditOps.addRowBelow(d, "ar", 2);                    // another empty row (3), after the ش row
        assertTrue(d.rows("ar").get(3).isEmpty());
        assertTrue(EditOps.moveKey(d, x, "ar", 0, 0));      // row 1 empties and goes; the new empty row stays
        assertEquals(5, d.rows("ar").size());          // ض row, ش row, the new empty row, ظ row, bottom row
        assertTrue(d.rows("ar").get(2).isEmpty());
        assertEquals("ض", row("ar", 0).get(0));
        assertEquals("ش", row("ar", 1).get(0));
        assertNull(EditOps.delete(d, idOf("ar", ".")));
        assertTrue(d.rows("ar").get(2).isEmpty());
    }

    @Test public void newRowAtTheBottom() {
        String dot = idOf("ar", ".");
        int n = d.rows("ar").size();
        assertTrue(EditOps.moveToNewRow(d, dot, "ar"));
        assertEquals(n + 1, d.rows("ar").size());
        assertEquals("[.]", row("ar", n).toString());
        assertFalse("already alone at the bottom", EditOps.moveToNewRow(d, dot, "ar"));
        assertEquals(n + 1, d.rows("ar").size());
    }

    @Test public void emptyRowIsADropPlace() {
        int r = EditOps.addRowBelow(d, "ar", 1);
        assertEquals(2, r);
        assertTrue(d.rows("ar").get(2).isEmpty());
        String c = idOfCmd("ar", Cmd.TASHKEEL);
        assertTrue(EditOps.moveKey(d, c, "ar", 2, 0));
        assertEquals("[" + Cmd.TASHKEEL + "]", row("ar", 2).toString());
        // saving drops leftover empty rows (Design.fromJson)
        EditOps.addRowBelow(d, "ar", 0);
        Design back = Design.load(d.toJson().toString());
        for (List<KeyDef> rr : back.rows("ar")) assertFalse(rr.isEmpty());
    }

    @Test public void lettersKeyStaysOnSymbolPagesAndNumpad() {
        String abc = idOfCmd("sym1", Cmd.LETTERS);
        assertNotNull(EditOps.delete(d, abc));
        assertFalse(EditOps.moveToPage(d, abc, "ar"));
        assertFalse(EditOps.moveKey(d, abc, "en", 0, 0));
        assertFalse(EditOps.moveToNewRow(d, abc, "ar"));
        assertNotNull(EditOps.setTapCmd(d, d.find(abc), Cmd.COPY));
        assertEquals(Cmd.LETTERS, d.find(abc).cmd);
        assertTrue("moving inside its own page is fine", EditOps.moveKey(d, abc, "sym1", 0, 0));
        assertTrue(EditOps.moveToNewRow(d, abc, "sym1"));
        // a second «أبج» on the page: now one of them may go
        KeyDef extra = EditOps.addKeyAfter(d, abc, "sym1", EditOps.cmdKey(Cmd.LETTERS));
        assertNull(EditOps.delete(d, extra.id));
        assertEquals(1, EditOps.count(d, "sym1", Cmd.LETTERS));
        String np = idOfCmd("numpad", Cmd.LETTERS);
        assertNotNull(EditOps.delete(d, np));
        // letters pages have no such rule
        assertNull(EditOps.delete(d, idOf("ar", "ج")));
    }

    @Test public void addKeysAfterSelected() {
        String b = idOf("ar", "ب");
        KeyDef copy = EditOps.addKeyAfter(d, b, "ar", EditOps.cmdKey(Cmd.COPY));
        assertNotNull(d.find(copy.id));
        int i = row("ar", 1).indexOf("ب");
        assertEquals(Cmd.COPY, row("ar", 1).get(i + 1));
        KeyDef ch = EditOps.addKeyAfter(d, null, "numrow", EditOps.textKey("ڤ"));
        assertEquals("ڤ", row("numrow", 0).get(10));
        assertNotEquals(copy.id, ch.id);
    }

    @Test public void longPressListOrLongPressCommandNeverBoth() {
        KeyDef alef = d.find(idOf("ar", "ا"));
        assertEquals("[أ, إ, آ, ء, ٱ]", alef.pops.toString());
        assertTrue(EditOps.movePop(alef, 2, -1));
        assertEquals("[أ, آ, إ, ء, ٱ]", alef.pops.toString());
        assertTrue(EditOps.movePop(alef, 0, 1));
        assertEquals("[آ, أ, إ, ء, ٱ]", alef.pops.toString());
        assertFalse(EditOps.movePop(alef, 0, -1));
        assertTrue(EditOps.removePop(alef, 4));
        assertFalse(EditOps.addPop(alef, "أ")); // no repeats
        assertTrue(EditOps.addPop(alef, "ى"));
        assertEquals("[آ, أ, إ, ء, ى]", alef.pops.toString());
        EditOps.setLongCmd(alef, Cmd.SELECT_ALL);
        assertEquals(Cmd.SELECT_ALL, alef.longCmd);
        assertTrue(alef.pops.isEmpty());
        assertNull(alef.hint);
        assertTrue(EditOps.addPop(alef, "أ"));
        assertNull(alef.longCmd);
        EditOps.setLongCmd(alef, Cmd.COPY);
        EditOps.setHint(alef, "!");
        assertNull(alef.longCmd);
        assertEquals("!", alef.hint);
    }

    @Test public void tapCommandAndText() {
        KeyDef k = d.find(idOf("ar", "ث"));
        assertNull(EditOps.setTapCmd(d, k, Cmd.CUT));
        assertEquals(Cmd.CUT, k.cmd);
        assertEquals("ث", k.out);           // the letter is kept while the key is a command (3.0.2)
        EditOps.setText(k, "قص الكل");
        assertEquals("قص الكل", k.label);
        assertNull(EditOps.setTapCmd(d, k, null));
        assertNull(k.cmd);
        assertEquals("ث", k.out);           // «بدون» gives the letter back, not the command's name
        EditOps.setText(k, "ڨ");
        assertEquals("ڨ", k.out);
        assertNull(k.label);
        EditOps.setText(k, ""); // empty text is ignored for a text key
        assertEquals("ڨ", k.out);
    }

    @Test public void widthAndTextSteps() {
        assertEquals(1.25f, EditOps.widthStep(1f, 1), 1e-6);
        assertEquals(0.75f, EditOps.widthStep(1f, -1), 1e-6);
        assertEquals(0.5f, EditOps.widthStep(0.5f, -1), 1e-6);
        assertEquals(4f, EditOps.widthStep(4f, 1), 1e-6);
        assertEquals(5f, EditOps.widthStep(5f, 1), 1e-6);   // the wide space can't grow past the limit
        assertEquals(4.75f, EditOps.widthStep(5f, -1), 1e-6); // but it can shrink
        assertEquals(1.1f, EditOps.textStep(1f, 1), 1e-6);
        assertEquals(2.0f, EditOps.textStep(2.0f, 1), 1e-6);
        assertEquals(0.6f, EditOps.textStep(0.6f, -1), 1e-6);
        assertEquals("1.25", EditOps.fmt(1.25f));
        assertEquals("2", EditOps.fmt(2f));
    }

    @Test public void warningsForLetterPagesWithoutDeleteEnterSpace() {
        assertTrue(EditOps.warnings(d).isEmpty());
        String del = idOfCmd("ar", Cmd.DELETE);
        assertNull(EditOps.delete(d, del));
        List<String> w = EditOps.warnings(d);
        assertEquals(1, w.size());
        assertTrue(w.get(0).contains("حذف"));
        EditOps.moveToPage(d, idOfCmd("en", Cmd.SPACE), "numpad");
        assertEquals(2, EditOps.warnings(d).size());
    }
}
