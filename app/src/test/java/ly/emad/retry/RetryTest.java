package ly.emad.retry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** حلقة المحاولة على شاشة وهمية: تضغط عند الانشغال، وتتوقف عند القبول أو الحد أو الإيقاف. */
public class RetryTest {
    /** شاشة وهمية: تعرض رسالة الانشغال حتى عدد معين من الضغطات ثم نصًا آخر. */
    static class Fake implements Retry.Screen {
        long t; int presses; final int busyUntil; final String after; boolean hide, changes;
        /** reply: يختفي الزر (أو يُعطَّل إن كان off) هذه المدة بعد كل ضغطة. look: زمن قراءة الشاشة. */
        long reply, look; int looks; boolean off; int during, taps;
        final java.util.List<Long> at = new java.util.ArrayList<>();
        private boolean replying() { return !at.isEmpty() && t - at.get(at.size() - 1) < reply; }
        Fake(int busyUntil, String after) { this.busyUntil = busyUntil; this.after = after; }
        @Override public Retry.Found look() {
            t += look; looks++;
            Retry.Found f = new Retry.Found();
            if (replying() && !off) { f.nodes = 8; f.text.append("جارٍ الإرسال"); return f; }
            f.off = off && replying();
            if (hide) { f.nodes = 1; return f; }
            f.nodes = 10;
            if (presses < busyUntil) {
                f.busy = true; f.button = "btn"; f.text.append("السائقين مشغولين | إعادة المحاولة");
                if (changes) f.text.append(" | محاولة ").append(presses);
            }
            else f.text.append(after);
            return f;
        }
        @Override public void press(Object b, boolean tap) { if (replying()) during++; if (tap) taps++; at.add(t); presses++; }
        @Override public void idle(long ms) { t += ms; }
        @Override public long now() { return t; }
    }

    @Test public void pressesUntilAccepted() throws Exception {
        Fake f = new Fake(3, "تم قبول الطلب | جاري التحضير");
        Retry r = new Retry();
        String[] out = r.loop(f, true, MainActivity.ACCEPT, 5000, 60 * 60_000L, 0);
        assertEquals("accepted", out[0]);
        assertEquals(3, f.presses);
        assertEquals(3, r.count);
    }

    @Test public void stopsAtTriesLimit() throws Exception {
        Fake f = new Fake(1000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 4);
        assertEquals("limit", out[0]);
        assertEquals(4, f.presses);
    }

    @Test public void stopsAtTimeout() throws Exception {
        Fake f = new Fake(1000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 20_000, 90_000L, 0);
        assertEquals("timeout", out[0]);
        assertTrue(f.presses >= 3);
    }

    @Test public void hiddenAppPausesInsteadOfFailing() throws Exception {
        Fake f = new Fake(1000, "");
        f.hide = true;
        Retry r = new Retry();
        String[] out = r.loop(f, true, MainActivity.ACCEPT, 3000, 60_000L, 0);
        assertEquals("timeout", out[0]);
        assertEquals(0, f.presses);
    }

    @Test public void errorScreenIsStuck() throws Exception {
        Fake f = new Fake(2, "تعذر إرسال الطلب");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 0);
        assertEquals("stuck", out[0]);
    }

    @Test public void identicalBannerAfterPressesIsStuck() throws Exception {
        Fake f = new Fake(1000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 0);
        assertEquals("stuck", out[0]);
        assertEquals(6, f.presses);
    }

    @Test public void bannerThatChangesIsNotStuck() throws Exception {
        Fake f = new Fake(1000, "");
        f.changes = true;
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 3000, 60 * 60_000L, 12);
        assertEquals("limit", out[0]);
        assertEquals(12, f.presses);
    }

    @Test public void busyVariantsAndButtons() {
        assertTrue(Logic.hasAny("عذرًا، جميع السائقين مشغولين حاليًا", MainActivity.BUSY));
        assertTrue(Logic.hasAny("السائقون مشغولون الآن", MainActivity.BUSY));
        assertTrue(Logic.hasAny("لا يوجد سائق متاح", MainActivity.BUSY));
        assertFalse(Logic.hasAny("تم قبول الطلب", MainActivity.BUSY));
        assertTrue(Logic.isButtonAny("أعد المحاولة", MainActivity.BUTTON));
        assertTrue(Logic.isButtonAny("حاول مرة أخرى", MainActivity.BUTTON));
        assertFalse(Logic.isButtonAny("إلغاء الطلب", MainActivity.BUTTON));
    }

    @Test public void prestoWordsClassified() {
        assertEquals(Logic.CONFIRMED, Logic.screen("تم قبول الطلب", MainActivity.ACCEPT));
        assertEquals(Logic.UNKNOWN, Logic.screen("سيتم قبول الطلب قريبًا", "تم قبول"));
        assertTrue(Logic.isButtonAny("إعادة المحاولة", MainActivity.BUTTON));
    }

    private static long avg(Fake f) { return (f.at.get(f.at.size() - 1) - f.at.get(0)) / (f.at.size() - 1); }

    @Test public void everyChosenTimeIsTheRealTime() throws Exception {
        for (int ms : new int[]{100, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000, 20_000}) {
            Fake f = new Fake(100_000, "");
            f.changes = true; f.look = 15;
            Retry r = new Retry();
            assertEquals("limit", r.loop(f, true, MainActivity.ACCEPT, ms, 60 * 60_000L, 40)[0]);
            assertEquals(40, f.presses);
            long real = avg(f);
            assertTrue(ms + " → " + real, real >= ms && real <= ms + 40);
            assertTrue(ms + " → " + r.realMs, Math.abs(r.realMs - real) <= 5);
            assertFalse(r.appLate);
        }
    }

    @Test public void slowAppSetsTheRealTimeAndIsNamedAsTheCause() throws Exception {
        for (boolean off : new boolean[]{false, true}) {
            Fake f = new Fake(100_000, "");
            f.changes = true; f.reply = 1500; f.off = off; f.look = 15;
            Retry r = new Retry();
            r.loop(f, true, MainActivity.ACCEPT, 200, 60 * 60_000L, 20);
            assertEquals("ضغط والتطبيق ما زال يردّ", 0, f.during);
            assertTrue("" + avg(f), avg(f) >= 1500 && avg(f) < 1700);
            assertTrue(r.appLate);
            assertTrue(Gap.slower(r.realMs, 200));
        }
    }

    @Test public void fastPressingGivesTheAppTimeBeforeCallingItStuck() throws Exception {
        Fake f = new Fake(100_000, "");
        String[] out = new Retry().loop(f, true, MainActivity.ACCEPT, 100, 60 * 60_000L, 0);
        assertEquals("stuck", out[0]);
        long span = f.at.get(f.at.size() - 1) - f.at.get(0);
        assertTrue("" + span, span >= 14_000 && span < 17_000);
        assertTrue("ما جرّبش اللمس", f.taps > 0);
        assertTrue("بدأ باللمس قبل وقته", f.taps < f.presses);
    }

    @Test public void oldLongTimesKeepTheirPace() throws Exception {
        Fake f = new Fake(4, "تم قبول الطلب");
        f.changes = true;
        new Retry().loop(f, true, MainActivity.ACCEPT, 20_000, 60 * 60_000L, 0);
        for (int i = 1; i < f.at.size(); i++) {
            long d = f.at.get(i) - f.at.get(i - 1);
            assertTrue("" + d, d >= 20_000 && d <= 20_100);
        }
        // البطارية: 3.4 كانت تقرأ الشاشة 36 مرة في كل 20 ثانية
        assertTrue("قراءات الشاشة: " + f.looks, f.looks <= 4 * 37 + 5);
    }

    @Test public void buttonDisabledForGoodIsPressedInTheEnd() throws Exception {
        Fake f = new Fake(2, "تم قبول الطلب");
        f.changes = true; f.off = true; f.reply = 10 * 60_000;
        assertEquals("accepted", new Retry().loop(f, true, MainActivity.ACCEPT, 500, 60 * 60_000L, 0)[0]);
        assertTrue("" + avg(f), avg(f) >= 20_000 && avg(f) < 23_000);
    }

    @Test public void acceptedByWordsNeedsHalfASecondEvenWhenFast() throws Exception {
        Fake f = new Fake(1, "رقم الطلب 15");
        long[] seen = {0};
        assertEquals("accepted", new Retry().loop(f, true, MainActivity.ACCEPT, 100, 60 * 60_000L, 0)[0]);
        seen[0] = f.t - f.at.get(0);
        assertTrue("" + seen[0], seen[0] >= 500 && seen[0] < 1500);
    }

    @Test public void lastFastAttemptWaitsForItsResult() throws Exception {
        Fake f = new Fake(2, "تم قبول الطلب");
        f.reply = 1800;
        assertEquals("accepted", new Retry().loop(f, true, MainActivity.ACCEPT, 100, 60 * 60_000L, 2)[0]);
    }

    @Test public void pauseIsNotCountedInTheRealTime() throws Exception {
        Fake f = new Fake(100_000, "") {
            @Override public Retry.Found look() { hide = t > 3000 && t < 60_000; return super.look(); }
        };
        f.changes = true;
        Retry r = new Retry();
        r.loop(f, true, MainActivity.ACCEPT, 500, 60 * 60_000L, 20);
        assertTrue("" + r.realMs, r.realMs < 600);
    }

    @Test public void savedSecondsKeepTheirMeaning() {
        assertEquals(20_000, Gap.stored(0, 20));
        assertEquals(3000, Gap.stored(0, 3));
        assertEquals(3_600_000, Gap.stored(0, 3600));
        assertEquals(500, Gap.stored(500, 20));
        assertEquals(100, Gap.stored(100, 20));
        assertEquals(100, Gap.stored(1, 20));
    }

    @Test public void writtenTimes() {
        String[] in = {"0.5", "٠٫٥", "0,5", ".5", "5", "20", "0.1", "0.25", "3600", " 1.5 ", "", ".", "abc", "-1", "0", "1.2.3", null};
        int[] out = {500, 500, 500, 500, 5000, 20_000, 100, 250, 3_600_000, 1500, -1, -1, -1, -1, 0, -1, -1};
        for (int i = 0; i < in.length; i++) assertEquals(in[i], out[i], Gap.parse(in[i]));
        assertTrue(Gap.parse("9999999") > Gap.MAX);
    }

    @Test public void timesInProperArabic() {
        assertEquals("0.5 ثانية", Gap.label(500));
        assertEquals("0.25 ثانية", Gap.label(250));
        assertEquals("1.05 ثانية", Gap.label(1050));
        assertEquals("ثانية واحدة", Gap.label(1000));
        assertEquals("ثانيتان", Gap.label(2000));
        assertEquals("كل ثانيتين", Gap.every(2000));
        assertEquals("كل ثانية", Gap.every(1000));
        assertEquals("3 ثوانٍ", Gap.label(3000));
        assertEquals("10 ثوانٍ", Gap.label(10_000));
        assertEquals("20 ثانية", Gap.label(20_000));
        assertEquals("3600 ثانية", Gap.label(3_600_000));
        assertEquals("كل 1.5 ثانية", Gap.every(1500));
        for (int ms = 10; ms < 4000; ms += 10) assertEquals(ms, Gap.parse(Gap.num(ms)));
    }
}
