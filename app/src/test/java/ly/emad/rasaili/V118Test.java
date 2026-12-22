package ly.emad.rasaili;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** اختبارات 1.18: التقارير والإحصائيات، ورقم الخط في «الإرسال بأي خط؟». */
public class V118Test {
    private static Map<Integer, String> two() {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(1, "ليبيانا"); m.put(2, "المدار");
        return m;
    }

    private static Stats.Row row(List<Stats.Row> l, String key) {
        for (Stats.Row r : l) if (r.key.equals(key)) return r;
        fail("no row " + key);
        return null;
    }

    @Test public void totalsLinesCategoriesAndDays() {
        List<Stats.Rec> recs = Arrays.asList(
                new Stats.Rec(Sms.INBOX, 1, Parse.BANK, null, "2026/12/20"),
                new Stats.Rec(Sms.INBOX, 1, Parse.BANK, null, "2026/12/22"),
                new Stats.Rec(Sms.SENT, 2, Parse.BANK, null, "2026/12/22"),
                new Stats.Rec(Sms.SENT, 2, Parse.PERSON, "العائلة", "2026/12/22"),
                new Stats.Rec(Sms.FAILED, 1, Parse.PERSON, null, "2026/12/21"),
                new Stats.Rec(Sms.INBOX, 1, Parse.CODE, null, "2026/12/21"),
                new Stats.Rec(3, 1, Parse.CODE, null, "2026/12/21")); // مسودة: ما تنحسبش
        Stats.Summary s = Stats.aggregate(recs, two(), Collections.singletonList("العائلة"));
        assertEquals(2, s.sent); assertEquals(3, s.recv); assertEquals(1, s.failed);
        Stats.Row l1 = row(s.lines, "line:1"), l2 = row(s.lines, "line:2");
        assertEquals(3, l1.recv); assertEquals(1, l1.failed); assertEquals(0, l1.sent);
        assertEquals(2, l2.sent);
        Stats.Row bank = row(s.cats, "bank");
        assertEquals("المصارف", bank.name); assertEquals(2, bank.recv); assertEquals(1, bank.sent);
        assertEquals(1, row(s.cats, "person").sent); assertEquals(1, row(s.cats, "person").failed);
        assertEquals(1, row(s.cats, "c:العائلة").sent);
        assertEquals(1, row(s.cats, "code").recv);
        // الأيام: الأحدث أول
        assertEquals(Arrays.asList("2026/12/22", "2026/12/21", "2026/12/20"),
                Arrays.asList(s.days.get(0).name, s.days.get(1).name, s.days.get(2).name));
        assertEquals(2, s.days.get(0).sent); assertEquals(1, s.days.get(0).recv);
    }

    @Test public void unknownLineGoesToTheOnlyLineOrItsOwnRow() {
        Map<Integer, String> one = new LinkedHashMap<>(); one.put(5, "ليبيانا");
        Stats.Summary s = Stats.aggregate(Collections.singletonList(new Stats.Rec(Sms.INBOX, -1, Parse.OTHER, null)), one, Collections.emptyList());
        assertEquals(1, s.lines.size()); assertEquals(1, s.lines.get(0).recv);
        Stats.Summary t = Stats.aggregate(Collections.singletonList(new Stats.Rec(Sms.INBOX, -1, Parse.OTHER, null)), two(), Collections.emptyList());
        assertEquals(3, t.lines.size()); assertEquals("line:-1", t.lines.get(2).key);
        assertEquals(1, row(t.cats, "other").recv);
    }

    @Test public void lineDialogShowsTheNumberNotTheCount() {
        assertEquals("\u20660925123456\u2069", Tones.lineSubtitle("0925123456", false));
        assertEquals("خط التجوال · \u20660925123456\u2069", Tones.lineSubtitle("0925123456", true));
        assertEquals("خط التجوال", Tones.lineSubtitle("", true));
        assertEquals("", Tones.lineSubtitle(null, false));
    }
}
