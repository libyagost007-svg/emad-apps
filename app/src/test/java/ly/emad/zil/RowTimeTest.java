package ly.emad.zil;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;

/** وقت صف الأداة، ومطابقة الرسالة بين الإشعار والأداة. */
public class RowTimeTest {
    static long at(int y, int mo, int d, int h, int mi) { Calendar c = Calendar.getInstance(); c.clear(); c.set(y, mo - 1, d, h, mi); return c.getTimeInMillis(); }
    static final long NOW = at(2027, 1, 1, 16, 11); // الجمعة

    static void minute(String s, long now, boolean h24, long want) { RowTime r = RowTime.of(s, now, h24); assertEquals(s, RowTime.MINUTE, r.prec); assertEquals(s, want, r.from); assertEquals(want + 59_999, r.to); }
    static void day(String s, long want) { RowTime r = RowTime.of(s, NOW, false); assertEquals(s, RowTime.DAY, r.prec); assertEquals(s, want, r.from); }

    @Test public void clockForms() {
        minute("3:42 م", NOW, false, at(2027, 1, 1, 15, 42));
        minute("٣:٤٢ م", NOW, false, at(2027, 1, 1, 15, 42));
        minute("\u200F3:42 م\u200F", NOW, false, at(2027, 1, 1, 15, 42));
        minute("3:42\u202FPM", NOW, false, at(2027, 1, 1, 15, 42));
        minute("9:05 a.m.", NOW, false, at(2027, 1, 1, 9, 5));
        minute("م 3:42", NOW, false, at(2027, 1, 1, 15, 42));
        minute("12:10 ص", NOW, false, at(2027, 1, 1, 0, 10));
        minute("12:10 م", NOW, false, at(2027, 1, 1, 12, 10));
        minute("15:42", NOW, true, at(2027, 1, 1, 15, 42));
        minute("3:42", NOW, true, at(2027, 1, 1, 3, 42));
        minute("3:42", NOW, false, at(2027, 1, 1, 15, 42));
        minute("6:30", NOW, false, at(2027, 1, 1, 6, 30));
    }
    @Test public void afterMidnight() { minute("11:58 م", at(2027, 1, 2, 0, 3), false, at(2027, 1, 1, 23, 58)); }
    @Test public void dates() {
        day("أمس", at(2026, 12, 31, 0, 0)); day("الأمس", at(2026, 12, 31, 0, 0)); day("Yesterday", at(2026, 12, 31, 0, 0));
        day("30/12/2026", at(2026, 12, 30, 0, 0)); day("٣٠/١٢/٢٠٢٦", at(2026, 12, 30, 0, 0)); day("30\u200F/12\u200F/2026", at(2026, 12, 30, 0, 0));
        day("2026-12-30", at(2026, 12, 30, 0, 0)); day("12/30/26", at(2026, 12, 30, 0, 0)); day("30/12", at(2026, 12, 30, 0, 0));
        day("الأربعاء", at(2026, 12, 30, 0, 0)); day("الجمعة", at(2026, 12, 25, 0, 0));
    }
    @Test public void notATime() {
        for (String s : new String[]{"", "صورة", "تمام", "0910000000", "99:99", "45/99/2026", "الساعة 3:42 تقريبا", "1/1/2030"}) assertEquals(s, RowTime.NONE, RowTime.of(s, NOW, false).prec);
        assertTrue(RowTime.looksLike("3:42 م")); assertFalse(RowTime.looksLike("غرفة 12")); assertFalse(RowTime.looksLike(null));
    }
    /** الأقدم تحت الأحدث: «11:50 م» تحت «9:00 ص» لا تكون اليوم. */
    @Test public void olderRowsGoBackADay() {
        RowTime top = RowTime.of("2:00 ص", NOW, false), below = RowTime.of("3:00 م", NOW, false).notAfter(top.to);
        assertEquals(at(2026, 12, 31, 15, 0), below.from);
        assertEquals(top.from, top.notAfter(top.to).from);
        assertEquals(at(2026, 12, 30, 15, 0), RowTime.of("3:00 م", NOW, false).notAfter(at(2026, 12, 31, 9, 0)).from);
    }
    @Test public void sameMessageTwoWays() {
        assertTrue(Parse.sameText("السلام  عليكم", "السلام عليكم\u200F")); assertTrue(Parse.sameText("*مهم*: اجتماع", "مهم: اجتماع"));
        assertTrue(Parse.sameText("📷 صورة", "صورة")); assertTrue(Parse.sameText("🎤 رسالة صوتية (0:38)", "0:38"));
        assertFalse(Parse.sameText("0:38", "0:39")); assertFalse(Parse.sameText("تمام", "تم")); assertFalse(Parse.sameText("👍", "🌹")); assertTrue(Parse.sameText("👍", "👍"));
        String full = "نص طويل مخترع يكفي للمقارنة ثم بقية لا تظهر في الأداة";
        assertTrue(Parse.sameText("نص طويل مخترع يكفي للمقارنة…", full)); assertTrue(Parse.sameText(full, "نص طويل مخترع يكفي للمقارنة..."));
        assertFalse(Parse.sameText("نص…", full)); assertFalse(Parse.sameText("نص طويل مخترع يكفي للمقارنة", full));
        assertTrue(Parse.fuller(full, "نص طويل مخترع يكفي للمقارنة…")); assertFalse(Parse.fuller("نص طويل مخترع يكفي…", full));
    }
}
