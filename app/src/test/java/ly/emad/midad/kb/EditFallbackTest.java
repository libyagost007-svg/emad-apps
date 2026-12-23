package ly.emad.midad.kb;

import android.view.inputmethod.InputConnection;

import org.junit.Test;

import java.lang.reflect.Proxy;

import static org.junit.Assert.assertEquals;

/** A field that ignores the context-menu actions (like some apps' editors): the keyboard still selects all, copies, cuts and
 *  pastes. */
public class EditFallbackTest {
    static final class Field {
        StringBuilder text = new StringBuilder();
        int s, e;
        boolean honours;          // true = the field does the context action itself

        InputConnection ic() {
            return (InputConnection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{InputConnection.class},
                    (p, m, a) -> {
                        switch (m.getName()) {
                            case "getTextBeforeCursor": return text.substring(0, s);
                            case "getTextAfterCursor": return text.substring(e);
                            case "getSelectedText": return s == e ? null : text.substring(s, e);
                            case "getExtractedText": return null;
                            case "setSelection": s = (int) a[0]; e = (int) a[1]; return true;
                            case "commitText": {
                                String t = a[0].toString();
                                text.replace(s, e, t);
                                s = e = s + t.length();
                                return true;
                            }
                            case "performContextMenuAction":
                                if (honours && (int) a[0] == android.R.id.selectAll) { s = 0; e = text.length(); }
                                return true;
                            default:
                                Class<?> r = m.getReturnType();
                                if (r == boolean.class) return false;
                                if (r == int.class) return 0;
                                return null;
                        }
                    });
        }
    }

    static final class Board implements EditFallback.Clip {
        CharSequence v;
        int sets;
        @Override public CharSequence get() { return v; }
        @Override public void set(CharSequence t) { v = t; sets++; }
    }

    @Test public void selectAllWhenTheFieldIgnoresIt() {
        Field f = new Field();
        f.text.append("مرحبا يا خوي");
        f.s = f.e = 5;
        EditFallback.run(f.ic(), android.R.id.selectAll, new Board());
        assertEquals(0, f.s);
        assertEquals(f.text.length(), f.e);
    }

    @Test public void selectAllLeftToAFieldThatDoesIt() {
        Field f = new Field();
        f.honours = true;
        f.text.append("abc");
        f.s = f.e = 1;
        EditFallback.run(f.ic(), android.R.id.selectAll, new Board());
        assertEquals(0, f.s);
        assertEquals(3, f.e);
    }

    @Test public void copyCutPasteWhenTheFieldIgnoresThem() {
        Field f = new Field();
        Board b = new Board();
        f.text.append("السلام عليكم");
        f.s = 0;
        f.e = 6;
        EditFallback.run(f.ic(), android.R.id.copy, b);
        assertEquals("السلام", b.v.toString());
        assertEquals("السلام عليكم", f.text.toString());
        EditFallback.run(f.ic(), android.R.id.cut, b);
        assertEquals(" عليكم", f.text.toString());
        assertEquals("السلام", b.v.toString());
        f.s = f.e = f.text.length();
        EditFallback.run(f.ic(), android.R.id.paste, b);
        assertEquals(" عليكمالسلام", f.text.toString());
    }

    @Test public void nothingSelectedCopiesNothing() {
        Field f = new Field();
        Board b = new Board();
        f.text.append("x");
        f.s = f.e = 1;
        EditFallback.run(f.ic(), android.R.id.copy, b);
        EditFallback.run(f.ic(), android.R.id.cut, b);
        assertEquals(0, b.sets);
        assertEquals("x", f.text.toString());
    }
}
