package ly.emad.midad.keys;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import ly.emad.midad.kb.Editor;

/** 3.1.22 «رمز العمليات»: which field may ask for it, when it types itself, and the typing into one field or six boxes. Invented codes. */
public class CodeTest {
    static final int TEXT = 1, NUM = 2, TEL = 3, PWD = 0x81, NUMPWD = 0x12, DEC = 0x2002;
    static final String C = "482913";

    private static int f(int t, String hint, String name) { return KeyRules.codeField(t, hint, null, name); }

    @Test public void fieldsThatMayAskForIt() {
        assertEquals(KeyRules.MAY, f(NUM, null, null));                      // his bank's page: a number field that says nothing
        assertEquals(KeyRules.MAY, f(NUM, "أدخل الرمز", null));
        assertEquals(KeyRules.MAY, f(NUM, "رمز العمليات", null));
        assertEquals(KeyRules.MAY, f(NUM, null, "ly.x:id/etTransactionPin"));
        assertEquals(KeyRules.MAY, f(NUMPWD, null, "tpin"));
        assertEquals(KeyRules.MAY, f(PWD, "رمز العمليات المالية", null));
        for (int t : new int[]{PWD, NUMPWD, TEL}) assertEquals(KeyRules.LAST, f(t, null, null));
    }

    @Test public void fieldsThatNeverGetIt() {
        for (String h : new String[]{"رمز التحقق", "رمز التفعيل", "أدخل الرمز المرسل إليك", "OTP", "SMS code", "المبلغ", "رقم الهاتف", "رقم البطاقة", "رقم الحساب"})
            assertEquals(h, KeyRules.NOT, f(NUM, h, null));
        assertEquals(KeyRules.NOT, f(NUM, null, "ly.x:id/otp_input"));
        assertEquals(KeyRules.NOT, f(NUM, null, "etAmount"));
        assertEquals(KeyRules.NOT, f(DEC, null, null));
        assertEquals(KeyRules.NOT, f(TEXT, null, null));
        assertEquals(KeyRules.NOT, f(TEXT, "رمز العمليات", null));             // plain letters: it would stay readable
        assertEquals(KeyRules.NOT, f(0, null, null));
    }

    @Test public void sixNamedBoxesLookTheSame() {
        assertEquals(KeyRules.look(NUM, 5, null, null, "a:id/box1"), KeyRules.look(NUM, 5, null, null, "a:id/box4"));
        assertNotEquals(KeyRules.look(NUM, 5, null, null, "a:id/box1"), KeyRules.look(NUM, 5, null, null, "a:id/amount"));
        assertNotEquals(KeyRules.look(NUM, 5, null, null, null), KeyRules.look(NUM, 6, null, null, null));
        assertEquals(KeyRules.look(NUM, 6, null, null, null), KeyRules.look(NUM, 6, "", " ", ""));
    }

    @Test public void codes() {
        for (String s : new String[]{"4829", C, "48291357"}) assertTrue(KeyRules.validCode(s));
        for (String s : new String[]{null, "", "482", "482913570", "48a9", "48 29"}) assertFalse(KeyRules.validCode(s));
    }

    // ------------------------------------------------------------------ when it types itself
    private static final long LONG_AGO = CodeMark.AGAIN_MS * 10;

    private static CodeMark known() { CodeMark m = new CodeMark(); m.code = "c"; return m; }

    @Test public void onlyAfterHePutItThereHimself() {
        assertFalse(new CodeMark().auto("c", true, LONG_AGO));
        assertTrue(known().auto("c", true, LONG_AGO));
        assertFalse("switch off", known().auto("c", false, LONG_AGO));
        assertFalse("another code", known().auto("d", true, LONG_AGO));
        assertFalse(known().auto(null, true, LONG_AGO));
    }

    @Test public void aRefusedCodeIsNotTypedAgainAtOnce() {
        assertFalse(known().auto("c", true, 0));
        assertFalse(known().auto("c", true, CodeMark.AGAIN_MS - 1));
        assertTrue(known().auto("c", true, CodeMark.AGAIN_MS));
    }

    @Test public void aChangedCode() {
        CodeMark m = known();
        m.hand(6, 6, 6, 6, true);              // the saved one went in, he wiped it and typed six others
        assertTrue(m.old);
        assertFalse(m.auto("c", true, LONG_AGO));
        m = known();
        m.hand(6, 1, 1, 6, true);              // the same in one-digit boxes
        assertTrue(m.old);
        m = known();
        m.hand(1, 6, 6, 6, true);              // one digit put right
        assertFalse(m.old);
        m = known();
        m.hand(6, 6, 6, 6, false);             // typed by hand without the saved one
        assertTrue(m.auto("c", true, LONG_AGO));
    }

    @Test public void aFieldThatLooksTheSame() {
        CodeMark m = new CodeMark();
        m.hand(2, 2, 2, 6, false);             // an amount before he ever used the code
        assertTrue(m.other);
        m.code = "c";
        assertFalse(m.auto("c", true, LONG_AGO));
        m.allow = true;                        // he read why and allowed it
        assertTrue(m.auto("c", true, LONG_AGO));
        m = known();
        m.hand(10, 10, 10, 6, false);          // a phone number
        assertFalse(m.auto("c", true, LONG_AGO));
        m = known();
        m.hand(2, 2, 6, 6, true);              // the code went into an amount, he wiped it and wrote 50
        assertTrue(m.other);
        assertFalse(m.auto("c", true, LONG_AGO));
        m = known();
        m.hand(3, 3, 3, 6, false);             // three digits of the code, then he closed the page
        assertTrue(m.auto("c", true, LONG_AGO));
        m = new CodeMark();
        m.hand(0, 0, 0, 6, false);
        assertTrue(m.plain());
        m = known(); m.saved = true;
        assertFalse(m.auto("c", true, LONG_AGO));
    }

    @Test public void anAllowanceEndsWhenTheCodeLandsInAnotherField() {
        CodeMark m = known(); m.other = true; m.allow = true;
        m.hand(2, 2, 6, 6, true);
        assertFalse(m.auto("c", true, LONG_AGO));
    }

    @Test public void aPageThatClosesByItself() {
        CodeMark m = known(); m.self = true;
        assertFalse(m.auto("c", true, LONG_AGO));
        m.allow = true;
        assertTrue(m.auto("c", true, LONG_AGO));
    }

    // ------------------------------------------------------------------ typing
    /** A page with one field behind the boxes (n = 1) or one-digit boxes, and a keyboard told about each focus change. */
    static class Page implements CodeTyper.Host {
        final List<KeysTest.Field> all = new ArrayList<>();
        int at, end = -1, moveMs = 30, startMs = 40;
        boolean moves = true, tellsLeaving = true, twice, closes;
        long now;
        final List<Object[]> q = new ArrayList<>();
        final CodeTyper t = new CodeTyper(this);
        Page(int n, int max) {
            for (int i = 0; i < n; i++) {
                final int k = i;
                KeysTest.Field f = new KeysTest.Field() {
                    @Override public void commit(CharSequence s) {
                        if (at != k) return;                       // the focus has left: the old connection is dead
                        int was = t.length();
                        super.commit(s);
                        if (t.length() == this.max && was < this.max) full(k);
                    }
                    @Override public CharSequence before(int c) { return at == k ? super.before(c) : ""; }
                };
                f.max = max;
                all.add(f);
            }
        }
        void full(int k) {
            if (k + 1 < all.size() && moves) at(moveMs, () -> {
                at = k + 1;
                if (tellsLeaving) t.away();
                at(startMs, () -> t.field(true));
                if (twice) at(startMs + 15, () -> t.field(true));
            });
            else if (closes) at(moveMs, () -> { at = -1; t.away(); });
        }
        void at(long ms, Runnable r) { q.add(new Object[]{now + ms, r}); }
        @Override public Editor editor() { return at < 0 ? new KeysTest.Field() : all.get(at); }
        @Override public void post(Runnable r, long ms) { at(ms, r); }
        @Override public void cancel(Runnable r) { q.removeIf(o -> o[1] == r); }
        @Override public void progress(String id, float p) { }
        @Override public void ended(String id, int r) { end = r; }
        Page go() { assertTrue(t.start("c", C)); return run(20_000); }
        Page run(long ms) {
            long until = now + ms;
            while (true) {
                Object[] n = null;
                for (Object[] o : q) if ((Long) o[0] <= until && (n == null || (Long) o[0] < (Long) n[0])) n = o;
                if (n == null) { now = until; return this; }
                q.remove(n);
                now = Math.max(now, (Long) n[0]);
                ((Runnable) n[1]).run();
            }
        }
        String text() { StringBuilder b = new StringBuilder(); for (KeysTest.Field f : all) b.append(f.t).append(all.size() > 1 ? "," : ""); return b.toString(); }
    }

    static final String BOXES = "4,8,2,9,1,3,";

    @Test public void oneFieldBehindSixBoxes() {
        Page p = new Page(1, 6).go();
        assertEquals(C, p.text());
        assertEquals(KeyTyper.DONE, p.end);
        p = new Page(1, 99).go();
        assertEquals(C, p.text());
    }

    @Test public void sixBoxes() {
        for (int move : new int[]{0, 30, 200, 500, 1300}) for (int start : new int[]{0, 40, 400}) for (boolean tells : new boolean[]{true, false}) for (boolean twice : new boolean[]{false, true}) {
            Page p = new Page(6, 1);
            p.moveMs = move; p.startMs = start; p.tellsLeaving = tells; p.twice = twice;
            p.go();
            assertEquals(move + "/" + start + "/" + tells + "/" + twice, BOXES, p.text());
            assertEquals(KeyTyper.DONE, p.end);
        }
    }

    @Test public void aTapReplacesWhatIsThere() {
        Page p = new Page(1, 6);
        p.all.get(0).put("12");
        p.go();
        assertEquals(C, p.text());
    }

    @Test public void aPageThatClosesAtTheLastDigit() {
        for (int n : new int[]{1, 6}) {
            Page p = new Page(n, n == 1 ? 6 : 1);
            p.closes = true;
            p.go();
            assertEquals(n == 1 ? C : BOXES, p.text());
            assertEquals(KeyTyper.DONE, p.end);
        }
    }

    @Test public void boxesThatNeverMoveOnSaySo() {
        Page p = new Page(6, 1);
        p.moves = false;
        p.go();
        assertEquals("4,,,,,,", p.text());
        assertEquals(KeyTyper.LOST, p.end);
    }

    @Test public void theRestNeverGoesToAnotherField() {
        Page p = new Page(2, 6);                 // he touches the second field half way
        p.t.start("c", C);
        p.run(700);
        assertTrue(p.all.get(0).t.length() >= 2);
        p.at = 1;
        p.t.away();
        p.t.field(true);
        p.run(10_000);
        assertEquals("", p.all.get(1).t.toString());
        assertEquals(KeyTyper.STOPPED, p.end);
        p = new Page(2, 6);                      // a field of another kind
        p.t.start("c", C);
        p.at = 1;
        p.t.field(false);
        p.run(10_000);
        assertEquals("", p.all.get(1).t.toString());
        p = new Page(6, 1);                      // the keyboard goes down after the first digit
        p.moves = false;
        p.t.start("c", C);
        p.t.away();
        p.run(10_000);
        assertEquals(KeyTyper.STOPPED, p.end);
        assertFalse(p.t.busy());
    }

    @Test public void allOfItInAndAnEmptyFieldOpens() {
        Page p = new Page(2, 6);
        p.moveMs = 10;
        p.go();
        assertEquals(C + ",,", p.text());        // the amount that follows gets nothing
    }

    @Test public void startedAgainByItsOwnPage() {
        Page p = new Page(1, 6);
        p.t.start("c", C);
        for (int i = 0; i < 40; i++) { p.run(25); p.t.field(true); }
        p.run(10_000);
        assertEquals(C, p.text());
        assertEquals(KeyTyper.DONE, p.end);
    }

    @Test public void aFieldThatTellsNothing() {
        Page p = new Page(1, 6);
        p.all.get(0).blind = true;
        p.go();
        assertEquals(C, p.text());
        assertEquals(KeyTyper.DONE, p.end);
        p = new Page(1, 6);
        p.all.get(0).dead = true;
        p.go();
        assertEquals(KeyTyper.LOST, p.end);
    }

    @Test public void onceAtATime() {
        Page p = new Page(1, 6);
        p.t.start("c", C);
        assertFalse(p.t.start("c", C));
        p.run(10_000);
        assertEquals(C, p.text());
    }
}
