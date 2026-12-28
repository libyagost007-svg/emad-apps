package ly.emad.midad.keys;

import static org.junit.Assert.*;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import ly.emad.midad.kb.Editor;

/** 3.1.18 «المحفوظات»: which field gets what, and the typing with the effect: whole at the end, never into another field. Invented numbers. */
public class KeysTest {
    static final int TEXT = 1, NUM = 2, TEL = 3, PWD = 0x81, WEBPWD = 0xe1, SHOWN = 0x91, NUMPWD = 0x12, MULTI = 0x20001, MAIL = 0x21, DEC = 0x2002;
    static final String N = "0910000001", P = "Ab7#kiwi9";

    private static int k(int t, String hint) { return KeyRules.kind(t, hint, null, null, false); }

    @Test public void fieldsThatTakeANumber() {
        assertEquals(KeyRules.PHONE, k(TEL, null));
        assertEquals(KeyRules.PHONE, k(NUM, null));          // Flutter says nothing but «number»
        assertEquals(KeyRules.PHONE, k(NUM, "رقم الهاتف"));
        assertEquals(KeyRules.PHONE, k(TEXT, "رقم الهاتف"));
        assertEquals(KeyRules.PHONE, k(TEXT, "Username"));
        assertEquals(KeyRules.PHONE, KeyRules.kind(TEXT, null, null, "ly.x:id/etMobile", false));
        assertEquals(KeyRules.MAYBE, k(TEXT, null));
    }

    @Test public void fieldsThatTakeAPassword() {
        for (int t : new int[]{PWD, WEBPWD, SHOWN, NUMPWD}) assertEquals(KeyRules.PASS, k(t, null));
        assertEquals(KeyRules.PASS, k(PWD, "كلمة المرور"));
        assertEquals(KeyRules.PHONE, k(SHOWN, "رقم الهاتف"));
    }

    @Test public void fieldsThatGetNothing() {
        assertEquals(KeyRules.NONE, k(TEXT, "كلمة المرور"));  // it would show in plain letters
        assertEquals(KeyRules.NONE, k(NUM, "المبلغ"));
        assertEquals(KeyRules.NONE, k(DEC, null));
        assertEquals(KeyRules.NONE, k(NUM, "رمز التحقق"));
        assertEquals(KeyRules.NONE, k(NUM, "رقم البطاقة"));
        assertEquals(KeyRules.NONE, k(NUM, "IBAN"));
        assertEquals(KeyRules.NONE, k(NUMPWD, "OTP code"));
        assertEquals(KeyRules.NONE, k(TEXT, "اكتب رسالة"));
        assertEquals(KeyRules.NONE, k(MULTI, null));
        assertEquals(KeyRules.NONE, k(MAIL, null));
        assertEquals(KeyRules.NONE, KeyRules.kind(PWD, null, null, null, true));
    }

    @Test public void numbers() {
        assertEquals(N, KeyRules.number("٠٩١ 000-0001"));
        assertEquals("+218910000001", KeyRules.number("+218 91 000 0001"));
        for (String s : new String[]{"+218910000001", "00218910000001", "910000001"}) assertEquals(KeyRules.same(N), KeyRules.same(s));
        assertFalse(KeyRules.validNumber("12345"));
        assertTrue(KeyRules.validNumber(N));
    }

    @Test public void aPasswordNeverGoesOneCharacterAtATime() {
        for (int n = 1; n < 40; n++) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < n; i++) b.append((char) ('a' + i % 26));
            List<String> s = KeyRules.steps(b.toString(), true);
            assertEquals(b.toString(), String.join("", s));
            if (n > 1) for (String x : s) assertTrue(n + " " + s, x.length() >= 2);
            for (int fx = 1; fx <= KeyRules.EFFECTS; fx++) {
                KeyRules.Plan p = KeyRules.plan(fx, b.toString(), true);
                assertEquals(b.toString(), String.join("", p.steps));
                if (n > 1) for (String x : p.steps) assertTrue(fx + " " + p.steps, x.length() >= 2);
                assertTrue(p.lead + p.ms * p.steps.size() <= 1400);
            }
        }
        assertEquals(10, KeyRules.steps(N, false).size());
    }

    // ------------------------------------------------------------------ typing
    /** A field, and what its app may do to it. */
    static class Field implements Editor {
        final StringBuilder t = new StringBuilder();
        int cur, max = 99, eat = -1, commits;
        boolean spaces, blind, dead;
        void put(String s) { t.setLength(0); t.append(s); cur = t.length(); }
        @Override public CharSequence before(int n) { return blind ? "" : t.substring(Math.max(0, cur - n), cur); }
        @Override public CharSequence after(int n) { return blind ? "" : t.substring(cur, Math.min(t.length(), cur + n)); }
        @Override public CharSequence selected() { return ""; }
        @Override public void commit(CharSequence s) {
            if (dead) return;
            if (commits++ == eat) return;                      // a slow app that loses one
            for (int i = 0; i < s.length() && t.length() < max; i++) t.insert(cur++, s.charAt(i));
            if (spaces) { String d = t.toString().replace(" ", ""); put(d.length() > 3 ? d.substring(0, 3) + " " + d.substring(3) : d); }
        }
        @Override public void clearAround(int b, int a) { t.delete(cur - Math.min(b, cur), Math.min(t.length(), cur + a)); cur -= Math.min(b, cur); }
        @Override public void deleteBefore(int n) { }
        @Override public void replaceBefore(int n, CharSequence s) { }
        @Override public void enter() { throw new AssertionError("لا يُرسل النموذج أبدًا"); }
        @Override public void moveCursor(int c) { }
        @Override public boolean select(int s, int e) { return false; }
        @Override public int[] selection() { return new int[]{cur, cur}; }
        @Override public boolean tookSome() { return cur > 0; }
        @Override public boolean contextAction(int id) { return false; }
        @Override public boolean commitImage(File f, String m) { return false; }
    }

    static class Host implements KeyTyper.Host {
        Field f = new Field();
        final List<Runnable> q = new ArrayList<>();
        int end = -1, steps;
        @Override public Editor editor() { return f; }
        @Override public void post(Runnable r, long ms) { q.add(r); }
        @Override public void cancel(Runnable r) { q.remove(r); }
        @Override public void progress(String id, float p) { steps++; }
        @Override public void ended(String id, int result) { end = result; }
        void run(int n) { while (n-- > 0 && !q.isEmpty()) q.remove(0).run(); }
        void all() { run(200); }
    }

    private static Host go(Field f, String v, boolean secret) { Host h = new Host(); h.f = f; assertTrue(new KeyTyper(h).start("1", v, secret, true)); return h; }

    @Test public void stepByStepAndWhole() {
        Host h = go(new Field(), N, false);
        assertEquals("0", h.f.t.toString());
        h.run(3);
        assertEquals("0910", h.f.t.toString());
        h.all();
        assertEquals(N, h.f.t.toString());
        assertEquals(KeyTyper.DONE, h.end);
        h = go(new Field(), P, true); h.all();
        assertEquals(P, h.f.t.toString());
    }

    @Test public void anOldNumberIsReplaced() {
        Field f = new Field(); f.put("0990000009"); f.cur = 4;
        Host h = go(f, N, false); h.all();
        assertEquals(N, f.t.toString());
    }

    @Test public void aFieldThatPutsSpaces() {
        Field f = new Field(); f.spaces = true;
        Host h = go(f, N, false); h.all();
        assertEquals("091 0000001", f.t.toString());
        assertEquals(KeyTyper.DONE, h.end);
    }

    @Test public void aFieldThatLosesOneGetsItAllAgain() {
        for (boolean secret : new boolean[]{false, true}) {
            Field f = new Field(); f.eat = 3;
            Host h = go(f, secret ? P : N, secret); h.all();
            assertEquals(secret ? P : N, f.t.toString());
            assertEquals(KeyTyper.DONE, h.end);
        }
    }

    @Test public void nineDigitsOnly() {
        Field f = new Field(); f.max = 9;
        Host h = go(f, N, false); h.all();
        assertEquals("910000001", f.t.toString());
        assertEquals(KeyTyper.DONE, h.end);
    }

    @Test public void aFieldTooShortSaysSo() {
        Field f = new Field(); f.max = 5;
        Host h = go(f, P, true); h.all();
        assertEquals(KeyTyper.LOST, h.end);
    }

    @Test public void aFieldThatTellsNothing() {
        Field f = new Field(); f.blind = true;
        Host h = go(f, P, true); h.all();
        assertEquals(P, f.t.toString());
        assertEquals(KeyTyper.DONE, h.end);
    }

    @Test public void aFieldThatTookNothingIsNeverShownAsWritten() {
        for (boolean secret : new boolean[]{false, true}) {
            Field f = new Field(); f.dead = true;
            Host h = go(f, secret ? P : N, secret); h.all();
            assertEquals(KeyTyper.LOST, h.end);
        }
    }

    @Test public void theRestNeverGoesToAnotherField() {
        Host h = new Host();
        KeyTyper t = new KeyTyper(h);
        t.start("1", P, true, true);
        h.run(1);
        h.f = new Field();
        t.stop();
        h.all();
        assertEquals("", h.f.t.toString());
        assertEquals(KeyTyper.STOPPED, h.end);
        // Flutter starts the next field on the same view: only what the field holds tells them apart
        for (String other : new String[]{"", "5"}) {
            h = new Host();
            t = new KeyTyper(h);
            t.start("1", N, false, true);
            h.run(2);
            h.f = new Field(); h.f.put(other);
            t.restarted();
            h.all();
            assertEquals(other, h.f.t.toString());
        }
        // and when it was all typed and only the check is left
        h = new Host();
        t = new KeyTyper(h);
        t.start("1", N, false, true);
        h.run(9);
        h.f = new Field(); h.f.put("77");
        t.restarted();
        h.all();
        assertEquals("77", h.f.t.toString());
    }

    @Test public void theSameFieldStartedAgainGoesOn() {
        Host h = new Host();
        KeyTyper t = new KeyTyper(h);
        t.start("1", N, false, true);
        for (int i = 0; i < 30; i++) { t.restarted(); h.run(1); }
        assertEquals(N, h.f.t.toString());
        assertEquals(KeyTyper.DONE, h.end);
    }

    @Test public void aSecondTapAndAKeyOfHis() {
        Host h = new Host();
        KeyTyper t = new KeyTyper(h);
        t.start("1", N, false, true);
        assertFalse(t.start("2", "0920000002", false, true));
        h.run(2);
        t.rush();
        assertEquals(N, h.f.t.toString());
        assertFalse(t.busy());
        h.all();
        assertEquals(N, h.f.t.toString());
    }

    @Test public void withoutAnimationsAtOnce() {
        Host h = new Host();
        new KeyTyper(h).start("1", P, true, false);
        assertEquals(P, h.f.t.toString());
        assertEquals(1, h.f.commits);
    }

    // ------------------------------------------------------------------ 3.1.19 the twelve effects
    @Test public void everyEffectTypesTheWholeValue() {
        for (int fx = 1; fx <= KeyRules.EFFECTS; fx++) for (boolean secret : new boolean[]{false, true})
            for (String v : secret ? new String[]{P, "4821", "abc", "كلمةسر9", "a very long pass phrase, 40 characters!!"} : new String[]{N, "+218910000001", "00218910000001", "123456"}) {
                Host h = new Host();
                KeyRules.Plan p = KeyRules.plan(fx, v, secret);
                assertEquals(v, String.join("", p.steps));
                assertTrue(fx + " takes " + (p.lead + p.ms * p.steps.size()), p.lead + p.ms * p.steps.size() <= 1400);
                assertTrue(new KeyTyper(h).start("1", v, secret, p));
                if (fx == 2) assertEquals("nothing before it lands", "", h.f.t.toString());
                h.all();
                assertEquals(fx + "", v, h.f.t.toString());
                assertEquals(KeyTyper.DONE, h.end);
            }
        assertEquals(3, KeyRules.plan(5, N, false).steps.size());
        assertEquals(1, KeyRules.plan(6, P, true).steps.size());
    }

    @Test public void leavingWhileItStillFlies() {
        Host h = new Host();
        KeyTyper t = new KeyTyper(h);
        t.start("1", N, false, KeyRules.plan(2, N, false));
        t.stop();
        h.f = new Field();
        h.all();
        assertEquals("", h.f.t.toString());
        assertEquals(KeyTyper.STOPPED, h.end);
        // his own key while it still flies: the whole value first
        h = new Host();
        h.f.put("0990000009");
        t = new KeyTyper(h);
        t.start("1", N, false, KeyRules.plan(2, N, false));
        t.rush();
        h.all();
        assertEquals(N, h.f.t.toString());
    }

    @Test public void theChoiceInTheSettings() {
        assertEquals(1, KeyRules.effect(null));
        assertEquals(1, KeyRules.effect(""));
        assertEquals(1, KeyRules.effect("0"));
        assertEquals(1, KeyRules.effect("13"));
        assertEquals(1, KeyRules.effect("x"));
        for (int i = 1; i <= 12; i++) assertEquals(i, KeyRules.effect("" + i));
    }
}
