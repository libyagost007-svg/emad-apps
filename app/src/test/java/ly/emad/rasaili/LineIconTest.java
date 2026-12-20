package ly.emad.rasaili;

import static org.junit.Assert.*;

import org.junit.Test;

public class LineIconTest {
    @Test public void firstLetterSkipsAl() {
        assertEquals("م", LineIcon.firstLetter("المدار"));
        assertEquals("L", LineIcon.firstLetter("Libyana"));
        assertEquals("L", LineIcon.firstLetter("  libyana "));
        assertEquals("؟", LineIcon.firstLetter("   "));
        assertEquals("؟", LineIcon.firstLetter(null));
    }

    @Test public void labelFollowsContent() {
        LineIcon.Style s = new LineIcon.Style();
        s.content = LineIcon.NUMBER;
        assertEquals("2", s.label(2, "المدار"));
        s.content = LineIcon.LETTER;
        assertEquals("م", s.label(2, "المدار"));
        s.content = LineIcon.PLANE;
        assertEquals("", s.label(2, "المدار"));
        s.content = LineIcon.CUSTOM; s.text = "ت";
        assertEquals("ت", s.label(1, "Libyana"));
        s.text = "";
        assertEquals("1", s.label(1, "Libyana"));
    }

    @Test public void describeNamesShapeColorAndContent() {
        LineIcon.Style s = new LineIcon.Style();
        s.shape = 5; s.color = LineIcon.COLORS[4]; s.content = LineIcon.NUMBER;
        assertEquals("درع، بنفسجي، الرقم 1", s.describe(1, "Libyana"));
        s.content = LineIcon.PLANE;
        assertTrue(s.describe(1, "Libyana").endsWith("طائرة"));
    }

    @Test public void palettesLineUp() {
        assertEquals(LineIcon.COLORS.length, LineIcon.COLOR_NAMES.length);
        assertEquals(8, LineIcon.SHAPES.length);
    }
}
