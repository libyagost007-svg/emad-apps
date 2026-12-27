package ly.emad.idara.fill;

import static org.junit.Assert.*;
import org.junit.Test;

public class FieldsTest {
    private static Fields.F f(String id, String hint, int type) { Fields.F f = new Fields.F(); f.id = id; f.hint = hint; f.inputType = type; return f; }
    private static final int PHONE = 3, NUM = 2, TEXT = 1, PASS = 0x81, NPASS = 0x12, SHOWN = 0x91, WEBPASS = 0xe1, MAIL = 0x21;

    @Test public void phones() {
        assertEquals(Fields.PHONE, Fields.kind(f("", "رقم الهاتف", PHONE)));
        assertEquals(Fields.PHONE, Fields.kind(f("", "رقم الهاتف", 0)));                 // Flutter وCompose: بلا نوع كتابة
        assertEquals(Fields.PHONE, Fields.kind(f("et_mobile", "", NUM)));
        assertEquals(Fields.PHONE, Fields.kind(f("", "", PHONE)));
        Fields.F l = f("", "", NUM); l.label = "رقم الموبايل"; assertEquals(Fields.PHONE, Fields.kind(l));
        Fields.F h = f("", "", TEXT); h.hints = new String[]{"phoneNational"}; assertEquals(Fields.PHONE, Fields.kind(h));
        Fields.F w = f("", "", 0); w.htmlType = "tel"; assertEquals(Fields.PHONE, Fields.kind(w));
    }
    @Test public void passwords() {
        for (int t : new int[]{PASS, NPASS, SHOWN, WEBPASS}) assertEquals(Fields.PASSWORD, Fields.kind(f("x", "", t)));
        assertEquals(Fields.PASSWORD, Fields.kind(f("", "كلمة المرور", 0)));
        assertEquals(Fields.PASSWORD, Fields.kind(f("", "الرقم السري", NPASS)));
        Fields.F l = f("", "", TEXT); l.label = "كلمة السر"; assertEquals(Fields.PASSWORD, Fields.kind(l));
        Fields.F n = f("", "كلمة المرور الجديدة", PASS); n.hints = new String[]{"newPassword"}; assertEquals(Fields.NONE, Fields.kind(n));
    }
    @Test public void neverOnCodesAndCards() {
        assertEquals(Fields.NONE, Fields.kind(f("otp", "رمز التحقق", NUM)));
        assertEquals(Fields.NONE, Fields.kind(f("otp", "", NPASS)));
        assertEquals(Fields.NONE, Fields.kind(f("", "رمز التحقق المرسل إلى هاتفك", NUM)));
        assertEquals(Fields.NONE, Fields.kind(f("cvv", "", NPASS)));
        assertEquals(Fields.NONE, Fields.kind(f("card_number", "رقم البطاقة", NUM)));
        assertEquals(Fields.NONE, Fields.kind(f("", "رقم الحساب", NUM)));
        assertEquals(Fields.NONE, Fields.kind(f("email", "البريد الإلكتروني", MAIL)));
        assertEquals(Fields.NONE, Fields.kind(f("q", "ابحث", TEXT)));
        Fields.F b = f("", "", NPASS); b.label = "رمز التحقق"; assertEquals(Fields.NONE, Fields.kind(b));
    }
    @Test public void userNameNextToAPassword() {
        Fields.F u = f("username", "اسم المستخدم", TEXT);
        assertEquals(Fields.NONE, Fields.kind(u));
        u.withPassword = true;
        assertEquals(Fields.PHONE, Fields.kind(u));
        Fields.F e = f("username", "البريد الإلكتروني", MAIL); e.withPassword = true;
        assertEquals(Fields.NONE, Fields.kind(e));
        assertEquals(Fields.UNKNOWN, Fields.kind(f("", "", TEXT)));
        assertEquals(Fields.UNKNOWN, Fields.kind(f("a1", "", NUM)));
    }
    @Test public void theNumberStaysOffered() {
        for (String v : new String[]{"0910000001", "+218910000001"}) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(Fields.stays(v));
            for (String t : new String[]{"", v.substring(0, 1), v.substring(0, 4), v, "0920000002", "+218 92 000 0002"}) assertTrue(v + " <- " + t, p.matcher(t).matches());
            assertFalse(p.matcher("5").matches());
            assertFalse(p.matcher("0955").matches());
        }
    }
    @Test public void numberShapes() {
        assertEquals("910000001", Fields.forField("0910000001", 9, ""));
        assertEquals("0910000001", Fields.forField("0910000001", 10, ""));
        assertEquals("0910000001", Fields.forField("0910000001", -1, "رقم الهاتف"));
        assertEquals("0910000001", Fields.forField("+218910000001", 10, ""));
        assertEquals("+218910000001", Fields.forField("0910000001", -1, "+218 91 000 0000"));
        assertEquals("+21698000000", Fields.forField("+21698000000", -1, ""));
        assertEquals("0910000001", Fields.local("00218910000001"));
        assertEquals("0910000001", Fields.digits("٠٩١٠٠٠٠٠٠١"));
        assertNull(Fields.local("12345"));
        assertTrue(Fields.validPhone("0910000001"));
        assertFalse(Fields.validPhone("09"));
    }
}
