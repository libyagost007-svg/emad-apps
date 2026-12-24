package ly.emad.roam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/** «باقتي» 1.27: الحسابات والحالات الـ11 اللي ما تحتاجش جهاز. */
public class BaqaLogicTest {
    static final TimeZone TRIPOLI = TimeZone.getTimeZone("Africa/Tripoli");
    static final long H = 3_600_000L;

    static long at(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TRIPOLI);
        c.clear();
        c.set(y, mo - 1, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    static List<BaqaLogic.Mark> marks(long[][] m) {
        List<BaqaLogic.Mark> out = new ArrayList<>();
        for (long[] x : m) out = BaqaLogic.addMark(out, x[0], (int) x[1], x[0]);
        return out;
    }

    // ===== تقسيم الصرف على الخطوط =====

    @Test public void segmentsSplitByDataLine() {
        long t0 = at(2026, 12, 23, 0, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t0 + H, 2}, {t0 + 9 * H, 3}, {t0 + 12 * H, 2}});
        List<BaqaLogic.Seg> s = BaqaLogic.segments(m, t0, t0 + 20 * H);
        assertEquals(4, s.size());
        assertTrue("قبل أول علامة = تقدير", s.get(0).estimated);
        assertEquals(2, s.get(0).sub);
        assertEquals(t0 + H, s.get(1).start); assertEquals(t0 + 9 * H, s.get(1).end); assertEquals(2, s.get(1).sub);
        assertEquals(3, s.get(2).sub); assertEquals(t0 + 12 * H, s.get(2).end);
        assertEquals(2, s.get(3).sub); assertEquals(t0 + 20 * H, s.get(3).end);
        long sum = 0; for (BaqaLogic.Seg g : s) sum += g.end - g.start;
        assertEquals("ما فيش وقت ضايع ولا محسوب مرتين", 20 * H, sum);
    }

    @Test public void sameLineTwiceIsOneMark() {
        long t = at(2026, 12, 1, 8, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 5}, {t + H, 5}, {t + 2 * H, 5}});
        assertEquals(1, m.size());
    }

    @Test public void clockGoingBackKeepsOrder() {
        long t = at(2026, 12, 10, 8, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 1}, {t - H, 2}});
        assertTrue(m.get(1).at >= m.get(0).at);
    }

    @Test public void oldMarksTrimmedButLastBeforeCutKept() {
        long now = at(2026, 12, 23, 12, 0);
        List<BaqaLogic.Mark> m = new ArrayList<>();
        m.add(new BaqaLogic.Mark(now - 100 * BaqaLogic.DAY, 1));
        m.add(new BaqaLogic.Mark(now - 80 * BaqaLogic.DAY, 2));
        m.add(new BaqaLogic.Mark(now - 3 * BaqaLogic.DAY, 3));
        List<BaqaLogic.Mark> t = BaqaLogic.trim(m, now);
        assertEquals(2, t.size());
        assertEquals("آخر خط قبل الحد يقعد باش نعرفوا شن كان", 2, t.get(0).sub);
    }

    @Test public void subAtAndPrevious() {
        long t = at(2026, 12, 23, 0, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 1}, {t + 5 * H, 2}});
        assertEquals(1, BaqaLogic.subAt(m, t + H));
        assertEquals(2, BaqaLogic.subAt(m, t + 6 * H));
        assertEquals(1, BaqaLogic.previousOther(m, 2));
        assertEquals(-1, BaqaLogic.previousOther(marks(new long[][]{{t, 1}}), 1));
    }

    // ===== الحالة 1: قفلت الخط (ما عادش يحمل البيانات، صرفه القديم محفوظ) =====

    @Test public void case01_lockedLineKeepsOldUsageNoNewUsage() {
        long t = at(2026, 12, 23, 0, 0);
        // الخط 2 حمل البيانات لين 10، قفلناه، وولّى الخط 1
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 2}, {t + 10 * H, 1}});
        List<BaqaLogic.Seg> s = BaqaLogic.segments(m, t, t + 20 * H);
        long on2 = 0, on1 = 0;
        for (BaqaLogic.Seg g : s) if (g.sub == 2) on2 += g.end - g.start; else on1 += g.end - g.start;
        assertEquals(10 * H, on2);
        assertEquals(10 * H, on1);
    }

    // ===== الحالة 2: حوّلت البيانات لخط ثاني =====

    @Test public void case02_switchMovesUsageFromThatMoment() {
        long t = at(2026, 12, 23, 0, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 1}});
        m = BaqaLogic.addMark(m, t + 7 * H, 4, t + 7 * H);
        assertEquals(1, BaqaLogic.subAt(m, t + 7 * H - 1));
        assertEquals(4, BaqaLogic.subAt(m, t + 7 * H));
    }

    // ===== الحالة 3: eSIM اتبدّلت ولا الاسم تغيّر: الحد يتبع رقم الاشتراك مش الاسم =====

    @Test public void case03_limitsAndAlertsKeyedBySubNotName() {
        String k = BaqaLogic.key(BaqaLogic.D, 7, 123, 100);
        assertEquals("d:7:123:100", k);
        assertFalse("ما فيش اسم في المفتاح", k.contains("MADAR"));
    }

    // ===== الحالة 4: الجوال طفى وشعل: السجل عند أندرويد، والعلامات محفوظة (نفس الحساب بعدها) =====

    @Test public void case04_rebootSameResultFromStoredMarks() {
        long t = at(2026, 12, 23, 0, 0);
        List<BaqaLogic.Mark> m = marks(new long[][]{{t, 1}, {t + 3 * H, 2}});
        List<BaqaLogic.Mark> again = new ArrayList<>();
        for (BaqaLogic.Mark x : m) again.add(new BaqaLogic.Mark(x.at, x.sub));
        assertEquals(BaqaLogic.segments(m, t, t + 9 * H).size(), BaqaLogic.segments(again, t, t + 9 * H).size());
    }

    // ===== الحالة 6: شهر جديد في اليوم اللي يختاره =====

    @Test public void case06_monthStartsOnChosenDay() {
        assertEquals(at(2026, 12, 1, 0, 0), BaqaLogic.monthStart(at(2026, 12, 23, 15, 0), 1, TRIPOLI));
        assertEquals(at(2026, 12, 15, 0, 0), BaqaLogic.monthStart(at(2026, 12, 23, 15, 0), 15, TRIPOLI));
        assertEquals("قبل يوم البداية = الشهر اللي فات", at(2026, 11, 25, 0, 0), BaqaLogic.monthStart(at(2026, 12, 10, 9, 0), 25, TRIPOLI));
        assertEquals("يناير", at(2026, 12, 28, 0, 0), BaqaLogic.monthStart(at(2027, 1, 3, 9, 0), 28, TRIPOLI));
        assertEquals("فبراير 28", at(2027, 2, 28, 0, 0), BaqaLogic.monthStart(at(2027, 3, 1, 9, 0), 28, TRIPOLI));
        assertEquals("أكثر من 28 يولّي 28", 28, BaqaLogic.clampDay(31));
        assertEquals(1, BaqaLogic.clampDay(0));
        assertEquals(at(2027, 1, 1, 0, 0), BaqaLogic.nextMonth(at(2026, 12, 23, 9, 0), 1, TRIPOLI));
    }

    @Test public void case06_newMonthNewAlertKeys() {
        Set<String> fired = new HashSet<>();
        long dec = at(2026, 12, 1, 0, 0), jan = at(2027, 1, 1, 0, 0);
        List<Integer> a = BaqaLogic.due(BaqaLogic.M, 3, dec, 31 * BaqaLogic.GB, 30 * BaqaLogic.GB, 80, fired);
        assertEquals(1, a.size());
        fired.add(BaqaLogic.key(BaqaLogic.M, 3, dec, 100));
        assertTrue("نفس الشهر ما يتعاودش", BaqaLogic.due(BaqaLogic.M, 3, dec, 32 * BaqaLogic.GB, 30 * BaqaLogic.GB, 80, fired).isEmpty());
        assertTrue("الشهر الجديد صفر: ما فيش تنبيه", BaqaLogic.due(BaqaLogic.M, 3, jan, 0, 30 * BaqaLogic.GB, 80, fired).isEmpty());
    }

    @Test public void daysFollowPhoneClockAcrossDst() {
        TimeZone cairo = TimeZone.getTimeZone("Africa/Cairo");
        long d = BaqaLogic.dayStart(at(2026, 12, 23, 23, 59), cairo);
        assertEquals(d + BaqaLogic.DAY, BaqaLogic.nextDay(d + 5 * H, cairo));
        long w = BaqaLogic.weekStart(at(2026, 12, 23, 10, 0), TRIPOLI);
        assertEquals(at(2026, 12, 17, 0, 0), w);
    }

    // ===== الحالة 8: وصل الحد: 80% مرة، و100% مرة، وما يتكرروش =====

    @Test public void case08_alertsFireOncePerLevelPerPeriod() {
        Set<String> fired = new HashSet<>();
        long day = at(2026, 12, 23, 0, 0);
        long lim = 2 * BaqaLogic.GB;
        assertTrue(BaqaLogic.due(BaqaLogic.D, 2, day, BaqaLogic.GB, lim, 80, fired).isEmpty());
        List<Integer> w = BaqaLogic.due(BaqaLogic.D, 2, day, (long) (1.7 * BaqaLogic.GB), lim, 80, fired);
        assertEquals(1, w.size()); assertEquals(80, (int) w.get(0));
        fired.add(BaqaLogic.key(BaqaLogic.D, 2, day, 80));
        assertTrue(BaqaLogic.due(BaqaLogic.D, 2, day, (long) (1.9 * BaqaLogic.GB), lim, 80, fired).isEmpty());
        List<Integer> f = BaqaLogic.due(BaqaLogic.D, 2, day, lim, lim, 80, fired);
        assertEquals(1, f.size()); assertEquals(100, (int) f.get(0));
        fired.add(BaqaLogic.key(BaqaLogic.D, 2, day, 100));
        assertTrue(BaqaLogic.due(BaqaLogic.D, 2, day, 3 * lim, lim, 80, fired).isEmpty());
        // اليوم الجاي من جديد
        assertEquals(1, BaqaLogic.due(BaqaLogic.D, 2, day + BaqaLogic.DAY, lim, lim, 80, fired).size());
    }

    @Test public void case08_jumpStraightTo100GivesOnlyOneAlert() {
        List<Integer> f = BaqaLogic.due(BaqaLogic.D, 2, 0, 5 * BaqaLogic.GB, 2 * BaqaLogic.GB, 80, new HashSet<>());
        assertEquals(1, f.size()); assertEquals(100, (int) f.get(0));
    }

    @Test public void case08_noLimitNoAlert() {
        assertTrue(BaqaLogic.due(BaqaLogic.D, 2, 0, 50 * BaqaLogic.GB, 0, 80, new HashSet<>()).isEmpty());
    }

    @Test public void customPercent() {
        assertTrue(BaqaLogic.due(BaqaLogic.D, 1, 0, 600 * BaqaLogic.MB, BaqaLogic.GB, 70, new HashSet<>()).isEmpty());
        assertEquals(1, BaqaLogic.due(BaqaLogic.D, 1, 0, 800 * BaqaLogic.MB, BaqaLogic.GB, 70, new HashSet<>()).size());
    }

    // ===== البطارية: كل ساعة، وربع ساعة بس قرب الحد =====

    @Test public void checkIntervalHourlyQuarterWhenNear() {
        assertEquals(60 * 60_000L, BaqaLogic.nextCheckMs(false));
        assertEquals(15 * 60_000L, BaqaLogic.nextCheckMs(true));
        assertTrue(BaqaLogic.near(1700 * BaqaLogic.MB, 2 * BaqaLogic.GB, 80));
        assertFalse("وصل الحد = مش «قريب» (ما نشيكوش كل ربع ساعة بعدها)", BaqaLogic.near(3 * BaqaLogic.GB, 2 * BaqaLogic.GB, 80));
        assertFalse(BaqaLogic.near(BaqaLogic.GB, 0, 80));
    }

    // ===== العرض =====

    @Test public void formatsInArabicUnits() {
        assertEquals("1.42 جيجا", BaqaLogic.fmt((long) (1.42 * BaqaLogic.GB)));
        assertEquals("18.4 جيجا", BaqaLogic.fmt((long) (18.4 * BaqaLogic.GB)));
        assertEquals("190 ميجا", BaqaLogic.fmt(190 * BaqaLogic.MB));
        assertEquals("850 كيلو", BaqaLogic.fmt(850 * BaqaLogic.KB));
        assertEquals("0 بايت", BaqaLogic.fmt(-5));
        assertEquals("بلا حد", BaqaLogic.limitText(0));
        assertEquals(71, BaqaLogic.percent((long) (1.42 * BaqaLogic.GB), 2 * BaqaLogic.GB));
    }

    @Test public void stepsMoveThroughChoices() {
        assertEquals(100 * BaqaLogic.MB, BaqaLogic.step(BaqaLogic.DAY_STEPS, 0, 1));
        assertEquals(0, BaqaLogic.step(BaqaLogic.DAY_STEPS, 0, -1));
        assertEquals(3 * BaqaLogic.GB, BaqaLogic.step(BaqaLogic.DAY_STEPS, 2 * BaqaLogic.GB, 1));
        assertEquals(100 * BaqaLogic.GB, BaqaLogic.step(BaqaLogic.MONTH_STEPS, 100 * BaqaLogic.GB, 1));
        assertEquals("قيمة بين خطوتين تمشي للي بعدها", 3 * BaqaLogic.GB, BaqaLogic.step(BaqaLogic.MONTH_STEPS, (long) (2.5 * BaqaLogic.GB), 1));
    }

    @Test public void limitAny() {
        BaqaLogic.Limit l = new BaqaLogic.Limit();
        assertFalse(l.any());
        l.roam = BaqaLogic.GB;
        assertFalse("حد التجوال يحسب بس لو مشغّل", l.any());
        l.roamOn = true;
        assertTrue(l.any());
    }
}
