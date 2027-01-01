package ly.emad.zil;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** قراءة إشعارات الغرف: اسم الغرفة، المرسل الحقيقي، ورسائل الإشارة. كل الأسماء والنصوص مخترعة. */
public class ParseTest {
    @Test public void groupNameIsOneWhateverTheCount() {
        for (String s : new String[]{"غرفة الاختبار", "غرفة الاختبار (رسالة واحدة)", "غرفة الاختبار (رسالتان)", "غرفة الاختبار (3 رسائل)",
                "غرفة الاختبار (٣ رسائل)", "غرفة الاختبار (11 رسالة)", "غرفة الاختبار (99+ رسالة جديدة)", "غرفة الاختبار (5 messages)",
                "غرفة الاختبار (2 new messages)", "\u200Fغرفة الاختبار\u200F (4 رسائل)", "\u202Bغرفة الاختبار\u202C"})
            assertEquals(s, "غرفة الاختبار", Parse.cleanTitle(s));
        assertEquals("اسم فيه قوسان يبقى", "غرفة الاختبار (القديمة)", Parse.cleanTitle("غرفة الاختبار (القديمة)"));
        assertEquals("غرفة 2026", Parse.cleanTitle("غرفة 2026"));
        assertEquals("رمز العائلة يبقى سليمًا", "👨\u200D👩\u200D👧 العائلة", Parse.cleanTitle("👨\u200D👩\u200D👧 العائلة (7 رسائل)"));
    }

    @Test public void mentionLabelIsNotAName() {
        for (String s : new String[]{"📣 ذكرك", "ذكرك", "\u200F📣 ذكرتك", "📢 أشار إليك", "mentioned you", "📣 You were mentioned", "رد عليك", "Replied to you"})
            assertTrue(s, Parse.isMentionLabel(s));
        for (String s : new String[]{"ذكرى سالم", "أحمد", "📢 إعلانات المحل", "~ ذاكر", "", null}) assertFalse(s, Parse.isMentionLabel(s));
    }

    @Test public void realSenderComesFromTheText() {
        Db.In m = Listener.realSender(new Db.In("📣 ذكرك", "سالم المخترع التجربة: نص أول سطر\nوالسطر الثاني: تمام", 5, false));
        assertEquals("سالم المخترع التجربة", m.sender);
        assertEquals("نص أول سطر\nوالسطر الثاني: تمام", m.text);
        assertTrue(m.mention);
        m = Listener.realSender(new Db.In("📣 ذكرك", "نص بلا اسم", 5, false));
        assertNull(m.sender); assertEquals("نص بلا اسم", m.text); assertTrue(m.mention);
        m = Listener.realSender(new Db.In("أحمد", "قال: لا", 5, false));
        assertEquals("الرسالة العادية لا تُلمس", "قال: لا", m.text); assertFalse(m.mention);
    }

    @Test public void splitDoesNotEatTimesAndLinks() {
        assertNull(Parse.splitNamed("الساعة 4:30 في المكتب"));
        assertNull(Parse.splitNamed("https://example.com"));
        assertNull(Parse.splitNamed("سطر\nثان: نص"));
        assertNull(Parse.splitNamed(null));
        assertArrayEquals(new String[]{"+218 91 000 0000", "5 نسخ"}, Parse.splitNamed("\u202A+218 91 000 0000\u202C: 5 نسخ"));
        assertArrayEquals(new String[]{"~ نور", "تمام"}, Parse.splitNamed("~ نور: تمام"));
    }

    @Test public void sameTextSameSenderAreKnown() {
        assertEquals(Parse.senderKey("~ أحمد"), Parse.senderKey("\u200Fأحمد"));
        assertEquals(Parse.key("نص\u200F  واحد "), Parse.key("نص واحد"));
        assertFalse(Parse.key("نص أ").equals(Parse.key("نص ا")));
    }
}
