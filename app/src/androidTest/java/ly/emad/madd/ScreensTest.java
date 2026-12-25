package ly.emad.madd;

import static ly.emad.madd.CaseTest.activity;
import static ly.emad.madd.Kit.*;
import static org.junit.Assert.*;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/** The app's own screens. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ScreensTest {
    @org.junit.Rule public org.junit.rules.Timeout limit = org.junit.rules.Timeout.seconds(300);     // says where it stood, too
    private void page(String p, String s) { app(p); nap(900); shot("screen-" + s); fits(activity(), s); }

    @Test public void a_firstTime() {
        nav(false); sh("settings delete secure enabled_accessibility_services"); must("no full", 6000, () -> Dock.full == null); perms(false); ui(() -> { P.sp(C).edit().clear().commit(); return 0; }); sh("input keyevent 3"); nap(500);
        page("home", "first"); see(activity(), "الوضع الخفيف"); tap(see(activity(), "الوضع الخفيف")); must("asks to show over apps", 6000, () -> top().contains("settings")); assertTrue(ui(() -> P.on(C))); nap(2500);     // that page opens in two steps
        app("home"); nap(700); see(activity(), "افتح صفحة التطبيق"); shot("screen-blocked"); fits(activity(), "blocked"); tap(see(activity(), "افتح صفحة التطبيق")); must("app page", 6000, () -> top().contains("settings")); nap(2500);
        grant("SYSTEM_ALERT_WINDOW", true); page("home", "light-missing"); must("works now", 6000, () -> ui(() -> Dock.light != null && Dock.light.running())); see(activity(), "الستارة تعمل");
        app("home"); tap(see(activity(), "السماح: الوضع الكامل")); must("accessibility page", 6000, () -> top().contains("settings")); log(API + " accessibility page " + top());
        for (String x : new String[]{"السماح: تعديل", "السماح: عدم", "السماح: الإشعارات", "السماح: البقاء"}) { boolean went = false; for (int k = 0; k < 3 && !went; k++) { app("home"); nap(500); if (k == 0 && x.contains("تعديل")) { shot("screen-all-missing"); fits(activity(), "everything missing"); } tap(see(activity(), x)); went = until(5000, () -> !top().contains("MainActivity") || focus().contains("Request")); } assertTrue("page of " + x, went); log(API + " " + x + " -> " + top()); sh("input keyevent 4"); nap(400); }
    }
    @Test public void b_allGranted() { start(false, true); sh("cmd deviceidle whitelist +" + ME); page("home", "home"); see(activity(), "الستارة تعمل"); assertNull(find(activity(), "السماح: ")); tap(see(activity(), "افتح الستارة الآن")); must("opens from the button", 6000, () -> ui(() -> shade().open && shade().pos() == 1)); shot("open-over-app"); shut(); }
    @Test public void c_tiles() {
        start(false, true); page("tiles", "tiles"); android.view.View a = activity(); tap(see(a, "إزالة واي فاي")); must("removed", 3000, () -> !P.tiles(C).contains("wifi")); nap(300); tap(see(activity(), "إضافة NFC")); must("added", 3000, () -> P.tiles(C).contains("nfc")); nap(300);
        tap(see(activity(), "إضافة واي فاي")); nap(500); assertFalse("ten at most", P.tiles(C).contains("wifi")); String first = P.tiles(C).get(0), last = P.tiles(C).get(9); tap(see(activity(), "مكان 1:")); nap(400); shot("screen-tiles-held"); tap(see(activity(), "مكان 10:")); must("swapped", 3000, () -> P.tiles(C).get(0).equals(last) && P.tiles(C).get(9).equals(first)); other(); open(); assertNotNull(ui(() -> shade().tile("nfc"))); assertNull(ui(() -> shade().tile("wifi"))); shut();
    }
    @Test public void d_apps() { start(false, true); page("apps", "apps"); int n = Apps.picked(C).size(); if (n > 0) { String k = Apps.picked(C).get(0); tap(see(activity(), "إزالة " + Apps.name(C, k))); must("removed", 3000, () -> !Apps.picked(C).contains(k)); } sh("input keyevent 4"); must("back to home", 3000, () -> ControlTest.page().equals("home")); }
    @Test public void e_place() {
        start(true, true); page("place", "place"); assertTrue(ui(() -> Dock.demo)); tap(see(activity(), "المكان اليسار")); must("moved left", 3000, () -> ui(() -> dock().zone.x == 0)); nap(300); shot("screen-place-left"); open(); shut();
        tap(see(activity(), "العرض واسع")); must("wide", 3000, () -> P.width(C) == 2); tap(see(activity(), "الارتفاع رفيع")); must("thin", 3000, () -> P.reach(C) == 0); tap(see(activity(), "على شاشة القفل")); must("lock", 3000, () -> P.lock(C)); tap(see(activity(), "في ملء الشاشة")); must("full", 3000, () -> P.full(C)); tap(see(activity(), "الخط الدال")); must("line", 3000, () -> !P.line(C)); sh("input keyevent 4"); nap(400); assertFalse(ui(() -> Dock.demo));
    }
    @Test public void f_banks() { start(false, true); page("banks", "banks"); tap(see(activity(), "اختيار التطبيقات")); must("list", 3000, () -> ControlTest.page().equals("skip")); nap(500); shot("screen-skip"); tap(see(activity(), "تطبيق آخر")); must("chosen", 3000, () -> P.skip(C).contains(OTHER)); must("listens now", 3000, () -> ui(() -> FullService.me.getServiceInfo().eventTypes != 0)); other(); must("hidden there", 4000, () -> ui(() -> dock().hidden())); }
    @Test public void g_everySize() {
        start(false, true); perms(false); grant("SYSTEM_ALERT_WINDOW", true);
        try { for (String[] k : new String[][]{{"1.3", "420"}, {"2.0", "420"}, {"1.0", "540"}}) { sh("settings put system font_scale " + k[0]); sh("wm density " + k[1]); nap(2500); for (String p : new String[]{"home", "tiles", "place", "banks"}) page(p, p + "-" + k[0] + "-" + k[1]); } }
        finally { sh("settings put system font_scale 1.0"); sh("wm density reset"); perms(true); }
    }
}
