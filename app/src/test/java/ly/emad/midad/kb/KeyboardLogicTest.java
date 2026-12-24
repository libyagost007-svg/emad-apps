package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class KeyboardLogicTest {
    @Test public void langs() {
        assertEquals(Arrays.asList("ar", "en"), Keyboard.parseLangs("ar,en"));
        assertEquals(Arrays.asList("en", "ar"), Keyboard.parseLangs(" en , ar ,xx,en"));
        assertEquals(Arrays.asList("ar"), Keyboard.parseLangs(""));
        assertEquals(Arrays.asList("ar"), Keyboard.parseLangs(null));
    }

    @Test public void symbolPagesNoWrap() {
        assertEquals("sym2", Keyboard.nextSym("sym1"));
        assertEquals("sym3", Keyboard.nextSym("sym2"));
        assertEquals("sym3", Keyboard.nextSym("sym3"));
        assertEquals("sym1", Keyboard.nextSym("ar"));
        assertEquals("sym2", Keyboard.prevSym("sym3"));
        assertEquals("sym1", Keyboard.prevSym("sym2"));
        assertEquals("sym1", Keyboard.prevSym("sym1"));
    }

    @Test public void popupChoicesHintFirst() {
        KeyDef k = new KeyDef();
        k.out = "ا"; k.hint = "]";
        k.pops.addAll(Arrays.asList("أ", "إ", "]", "آ"));
        assertEquals(Arrays.asList("]", "أ", "إ", "آ"), k.popChoices(true));
        assertEquals(Arrays.asList("أ", "إ", "]", "آ"), k.popChoices(false));
    }

    @Test public void tashkeelChoices() {
        // shadda first (the key's own mark), the other seven, no tatweel (his words: «بدون وجود خط تحت منها»)
        assertEquals(Arrays.asList("ّ", "َ", "ُ", "ِ", "ْ", "ً", "ٌ", "ٍ"), Arrays.asList(KeyboardView.HARAKAT.split(" ")));
    }

    @Test public void pressEffectGrowsAndFades() {
        PressFx p = new PressFx();
        p.setSpeed(100);
        int ms = p.ms;
        p.update(Arrays.asList(3), 1000);
        assertEquals(0f, p.amount(3, 1000), 1e-4);
        assertEquals(0.5f, p.amount(3, 1000 + ms / 2), 0.05f);
        assertEquals(1f, p.amount(3, 1000 + ms * 2), 1e-4);
        p.update(java.util.Collections.emptyList(), 1000 + ms * 2);
        assertEquals(1f, p.amount(3, 1000 + ms * 2), 1e-4);
        assertEquals(0f, p.amount(3, 1000 + ms * 4), 1e-4);
        // faster = shorter
        p.setSpeed(300);
        assertTrue(p.ms < ms);
        p.setSpeed(25);
        assertTrue(p.ms > ms * 3);
        p.setSpeed(1000);
        assertEquals(Math.round(PressFx.BASE_MS * 100f / 300), p.ms);
        // «بدون» never shows a press; an unknown name is the default
        p.setEffect("none");
        p.update(Arrays.asList(1), 5000);
        assertEquals(0f, p.amount(1, 9000), 1e-4);
        p.setEffect("zzz");
        assertEquals("dark", p.effect);
    }

    @Test public void tatweelAndTashkeelInTheDefault() {
        Design d = Defaults.design();
        List<KeyDef> bottom = d.rows("ar").get(3);
        int t = -1, s = -1;
        for (int i = 0; i < bottom.size(); i++) {
            if (Cmd.TASHKEEL.equals(bottom.get(i).cmd)) t = i;
            if (Cmd.TATWEEL.equals(bottom.get(i).cmd)) s = i;
        }
        assertTrue(t >= 0);
        // 3.1.3: ?123 ّ - ـ space: «ـ» touches the space
        assertEquals("-", bottom.get(t + 1).out);
        assertEquals(t + 2, s);
        assertEquals(Cmd.SPACE, bottom.get(s + 1).cmd);
        // every 3.0 key keeps its id: the new key takes the last one
        int max = 0;
        for (String pg : Design.PAGES) for (List<KeyDef> r : d.rows(pg)) for (KeyDef k : r) max = Math.max(max, Integer.parseInt(k.id.substring(1)));
        assertEquals("k" + max, bottom.get(s).id);
    }

    @Test public void olderSaveGetsTatweelOnce() throws Exception {
        Design d = Defaults.design();
        // a 3.0 save: no «ـ», version 3
        for (List<KeyDef> r : d.rows("ar")) r.removeIf(k -> Cmd.TATWEEL.equals(k.cmd));
        for (List<KeyDef> r : d.rows("ar")) for (KeyDef k : r) if (Cmd.SPACE.equals(k.cmd)) k.w = 4f;
        org.json.JSONObject o = d.toJson();
        o.put("v", 3);
        Design m = Design.fromJson(o);
        int n = 0;
        float space = 0;
        for (List<KeyDef> r : m.rows("ar")) for (KeyDef k : r) { if (Cmd.TATWEEL.equals(k.cmd)) n++; if (Cmd.SPACE.equals(k.cmd)) space = k.w; }
        assertEquals(1, n);
        assertEquals(3f, space, 1e-4);
        // a 3.1 save where he deleted it stays without it
        for (List<KeyDef> r : m.rows("ar")) r.removeIf(k -> Cmd.TATWEEL.equals(k.cmd));
        Design again = Design.fromJson(m.toJson());
        for (List<KeyDef> r : again.rows("ar")) for (KeyDef k : r) assertFalse(Cmd.TATWEEL.equals(k.cmd));
    }

    /** 3.1.3: a 3.1.x save (v 4) with «ـ» and «-» in 3.1's places gets them swapped, «ـ» loses a list or command; a design
     *  where he moved them himself keeps his order; a 3.1.3 save (v 5) is never touched again. */
    @Test public void savedDesignGetsTatweelBySpace() throws Exception {
        Design d = Defaults.design();
        List<KeyDef> b = d.rows("ar").get(3);
        int t = -1;
        for (int i = 0; i < b.size(); i++) if (Cmd.TATWEEL.equals(b.get(i).cmd)) t = i;
        KeyDef tat = b.remove(t);
        b.add(t - 1, tat);                    // 3.1's order: ّ ـ - space
        tat.pops.add("x");
        tat.longCmd = Cmd.COPY;
        org.json.JSONObject o = d.toJson();
        o.put("v", 4);
        Design m = Design.fromJson(o);
        List<KeyDef> mb = m.rows("ar").get(3);
        int mt = -1;
        for (int i = 0; i < mb.size(); i++) if (Cmd.TATWEEL.equals(mb.get(i).cmd)) mt = i;
        assertEquals(Cmd.SPACE, mb.get(mt + 1).cmd);
        assertEquals("-", mb.get(mt - 1).out);
        assertTrue(mb.get(mt).pops.isEmpty());
        assertNull(mb.get(mt).longCmd);
        // he put «-» somewhere else himself: his order stays
        Design d2 = Defaults.design();
        List<KeyDef> b2 = d2.rows("ar").get(3);
        int t2 = -1;
        for (int i = 0; i < b2.size(); i++) if (Cmd.TATWEEL.equals(b2.get(i).cmd)) t2 = i;
        KeyDef tat2 = b2.remove(t2);
        b2.add(0, tat2);
        org.json.JSONObject o2 = d2.toJson();
        o2.put("v", 4);
        Design m2 = Design.fromJson(o2);
        assertEquals(Cmd.TATWEEL, m2.rows("ar").get(3).get(0).cmd);
        // a 3.1.3 save keeps whatever order it has
        org.json.JSONObject o3 = m2.toJson();
        assertEquals(5, o3.getInt("v"));
    }

    @Test public void oldTashkeelLabelGoesSoTheShaddaShows() throws Exception {
        // his phone: a design saved by 3.0.x kept «ـَ» on the tashkeel key, and a 3.1 save of it kept it too
        for (int v : new int[]{3, 4}) {
            Design d = Defaults.design();
            for (List<KeyDef> r : d.rows("ar")) for (KeyDef k : r) if (Cmd.TASHKEEL.equals(k.cmd)) k.label = "\u0640\u064E";
            org.json.JSONObject o = d.toJson();
            o.put("v", v);
            Design m = Design.fromJson(o);
            for (List<KeyDef> r : m.rows("ar")) for (KeyDef k : r) if (Cmd.TASHKEEL.equals(k.cmd)) assertNull("v" + v, k.label);
        }
        // a label he typed himself stays
        Design d = Defaults.design();
        for (List<KeyDef> r : d.rows("ar")) for (KeyDef k : r) if (Cmd.TASHKEEL.equals(k.cmd)) k.label = "تشكيل";
        Design m = Design.fromJson(d.toJson());
        boolean kept = false;
        for (List<KeyDef> r : m.rows("ar")) for (KeyDef k : r) if (Cmd.TASHKEEL.equals(k.cmd)) kept = "تشكيل".equals(k.label);
        assertTrue(kept);
    }

    @Test public void hintShowRoundTrips() {
        KeyDef k = new KeyDef();
        k.id = "k1"; k.out = "ت"; k.hint = "]"; k.hintShow = KeyDef.HINT_NEVER;
        KeyDef b = KeyDef.fromJson(k.toJson());
        assertEquals(KeyDef.HINT_NEVER, b.hintShow);
        assertEquals(KeyDef.HINT_NEVER, k.copy().hintShow);
        // the hidden symbol still comes first in the long-press list
        assertEquals("]", b.popChoices(true).get(0));
    }
}
