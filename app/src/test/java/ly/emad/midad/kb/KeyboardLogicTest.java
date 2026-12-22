package ly.emad.midad.kb;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;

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
        assertEquals(Arrays.asList("َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ", "ـ"), Arrays.asList(KeyboardView.HARAKAT.split(" ")));
    }
}
