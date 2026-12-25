package ly.emad.madd;

import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** Music card and the notifications page, with another app that plays and notifies. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MediaTest {
    @org.junit.Rule public org.junit.rules.Timeout limit = org.junit.rules.Timeout.seconds(300);     // says where it stood, too
    static android.view.View root() { return ui(() -> shade().view()); }
    static void notes(int n) { clearLog(); sh("am start -n " + OTHER + "/ly.emad.madd.other.Other --ei notes " + n); nap(1500); }
    private void turn(boolean next) { int[] m = ui(() -> { int[] a = new int[2]; android.view.View v = shade().view(); return new int[]{v.getWidth(), v.getHeight() - shade().panelHeight()}; }); int y = m[1] + Math.round(80 * D); if (next) swipe(Math.round(60 * D), y, m[0] - Math.round(50 * D), y, 200); else swipe(m[0] - Math.round(60 * D), y, Math.round(50 * D), y, 200); }

    @Test public void a_music() {
        start(false, true); must("listener bound", 8000, () -> Notes.me != null); open(); int h0 = ui(() -> shade().panelHeight()); assertNull("no music, no card", find(root(), "تشغيل وإيقاف")); shut();
        other("play"); nap(600); open(); see(root(), "موج البحر"); see(root(), "فرقة المثال"); nap(300); shot("music"); assertTrue(ui(() -> shade().panelHeight()) > h0); fits(root(), "music");
        clearLog(); tap(see(root(), "تشغيل وإيقاف")); must("pause", 3000, () -> heard().contains("PAUSE")); nap(300); tap(see(root(), "تشغيل وإيقاف")); must("play", 3000, () -> heard().contains("PLAY")); tap(see(root(), "المقطع التالي")); must("next", 3000, () -> heard().contains("NEXT")); tap(see(root(), "المقطع السابق")); must("previous", 3000, () -> heard().contains("PREV"));
        shut(); other("stop"); open(); must("card gone", 2500, () -> find(root(), "موج البحر") == null); shut();
    }
    @Test public void b_notifications() {
        start(true, false); must("listener bound", 8000, () -> Notes.me != null); notes(3); open(); turn(true); must("second page", 2500, () -> ui(() -> shade().page) == 1); nap(400); see(root(), "رسالة 3"); assertNull("group summary stays out", find(root(), "ملخص")); shot("notes"); fits(root(), "notes");
        android.view.View one = see(root(), "تطبيق آخر، رسالة 2"); tap(see(one, "إزالة الإشعار")); must("removed from the phone", 4000, () -> !sh("cmd notification list").contains("|2|")); must("and from the page", 2500, () -> find(root(), "رسالة 2") == null);
        turn(false); must("first page", 2500, () -> ui(() -> shade().page) == 0); nap(300); turn(true); must("second page", 2500, () -> ui(() -> shade().page) == 1); nap(400);
        sh("input keyevent 3"); nap(1500); if (!ui(() -> shade().open)) { nap(500); open(); turn(true); nap(600); }
        tap(see(root(), "رسالة 3")); must("opens its app", 5000, () -> top().contains("Other")); gone("notification"); must("and goes away", 4000, () -> !sh("cmd notification list").contains("|3|"));
        notes(12); open(); turn(true); nap(600); see(root(), "و"); shot("notes-many"); fits(root(), "many notes"); tap(see(root(), "مسح الكل")); must("all cleared", 6000, () -> !sh("cmd notification list").contains(OTHER)); must("none of them left on the page", 3000, () -> find(root(), "رسالة") == null && find(root(), "مسح الكل") == null); assertNull("nothing about ourselves", find(root(), "مَدّ")); shot("notes-none"); sh("input keyevent 4"); must("back to the first page", 2000, () -> ui(() -> shade().page) == 0); shut();
    }
    /** A notification that arrives under the finger must not eat the tap. */
    @Test public void b3_newOneUnderTheFinger() {
        start(true, false); must("listener bound", 8000, () -> Notes.me != null); notes(3); open(); turn(true); must("second page", 2500, () -> ui(() -> shade().page) == 1); nap(600);
        android.view.View v = see(root(), "رسالة 2"); int[] m = mid(v); android.view.View r = root(); int[] at = mid(r); long t = android.os.SystemClock.uptimeMillis();
        ui(() -> { android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t, 0, m[0] - at[2], m[1] - at[3], 0); r.dispatchTouchEvent(e); e.recycle(); shade().news(); return 0; }); nap(60);
        assertTrue("the row stays under the finger", ui(() -> v.isAttachedToWindow()));
        ui(() -> { android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t + 80, 1, m[0] - at[2], m[1] - at[3], 0); r.dispatchTouchEvent(e); e.recycle(); return 0; });
        gone("notification"); must("opens its app", 5000, () -> top().contains("Other")); sh("cmd notification list"); other(); open(); turn(true); nap(600); tap(see(root(), "مسح الكل")); nap(1500); shut();
    }
    /** The whole swipe can reach a busy phone at once, with the finger already up. */
    @Test public void b2_swipeInOnePiece() {
        start(true, false); open(); android.view.View r = root(); long t = android.os.SystemClock.uptimeMillis();
        ui(() -> { float y = r.getHeight() - shade().panelHeight() + 80 * D, w = r.getWidth();
            for (int k = 0; k < 2; k++) { android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t + 200 * k, k, k == 0 ? w * .15f : w * .85f, y, 0); r.dispatchTouchEvent(e); e.recycle(); } return 0; });
        must("second page from one piece", 1500, () -> ui(() -> shade().page) == 1); nap(300); for (int k = 0; k < 6; k++) { boolean b = k % 2 == 1; turn(b); must("page turned, " + k, 2500, () -> ui(() -> shade().page) == (b ? 1 : 0)); nap(200); } shut();
    }
    @Test public void c_withoutPermission() {
        start(false, true); sh("cmd notification disallow_listener " + NOTES); must("not allowed", 5000, () -> !Notes.allowed(C)); other("play"); open(); shot("no-listener"); turn(true); must("second page", 2500, () -> ui(() -> shade().page) == 1); tap(see(root(), "السماح بقراءة")); must("opens the page of the permission", 5000, () -> top().contains("settings")); other("stop"); perms(true);
    }
}
