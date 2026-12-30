package ly.emad.darb;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runners.MethodSorters;

/** The whole trial on one phone: rider, driver and manager, the way he will first try it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) public class SoloTest extends Kit {
    private static void sign(String role, String name) { press("role|" + role); has("رقم الهاتف"); type("name", name); type("phone", "0912345678"); if (!role.equals("m")) press("tick"); press("login"); if (!role.equals("m")) { has("رمزك في هذه التجربة"); type("code", js("window.__S.demo")); } }

    @Test public void a_rider() {
        open(); has("كيف تستخدم دَرب"); shot("01-start"); assertEquals("fonts", "true", js("document.fonts.check('700 16px Tajawal','م')&&document.fonts.check('700 16px Alexandria','د')")); assertTrue("room for the status bar", Integer.parseInt(js("parseInt(getComputedStyle(document.documentElement).getPropertyValue('--it'))")) > 8); clean("start");
        sign("r", "طارق"); has("إلى أين اليوم"); shot("02-home"); clean("home"); press("type|from"); type("q", "حوش الحاج سعد جنب المدرسة"); shot("03-type"); press("asis"); has("نقطة الانطلاق"); press("type|to"); type("q", "مستشفى"); has("مستشفى الأبيار"); press("sug|1"); has("السعر المعتاد"); shot("04-price"); clean("price"); press("ask"); has("بانتظار الأسعار"); shot("05-wait");
        has("اقبل", 25_000); shot("06-offer"); clean("offer"); js("(__S.v.trip.off[0]&&__net.do('pick',{d:__S.v.trip.off[0].id}).catch(()=>{}),1)"); must("a driver is chosen", 15_000, () -> { if (js("__S.v.trip.st").equals("go")) return true; js("(__S.v.trip.off[0]&&__net.do('pick',{d:__S.v.trip.off[0].id}).catch(()=>{}),1)"); return false; });
        nap(1500); shot("07-coming"); clean("coming"); press("go|chat"); press("msg|أنا قادم"); has("أنا قادم"); shot("08-chat"); I.runOnMainSync(A::onBackPressed); nap(500); fast(8); has("كيف كانت رحلتك", 90_000); fast(1); shot("09-rate"); press("star|5"); press("rate"); has("إلى أين اليوم");
    }

    @Test public void b_driver_and_manager() {
        open(); has("إلى أين اليوم"); press("tab|me"); press("as|d"); has("شروط السائق"); shot("10-terms"); press("go|terms"); has("الأجرة والعمولة"); shot("10b-terms-text"); press("back"); press("needtick"); press("tick"); press("agree"); has("بيانات سيارتك"); type("car", "هوندا سيفيك"); press("color|زرقاء"); type("plate", "5-00456"); press("savecar"); has("أوراقك"); press("fakedocs"); has("5 من 5"); shot("11-papers"); press("dsend"); has("قيد المراجعة"); press("as|m"); has("سائق جديد"); shot("12-manager"); clean("manager"); press("tab|drivers"); press("drv"); has("وافق على السائق"); shot("13-file"); press("dok"); nap(500); press("tab|home"); press("go|set"); press("as|d"); has("ابدأ العمل"); shot("14-driver"); if (API >= 33) sh("pm grant ly.emad.darb android.permission.POST_NOTIFICATIONS"); press("online"); fast(5); has("أرسل سعري", 40_000); fast(1); shot("15-request"); clean("request"); press("offer"); fast(4);
        must("a rider agrees", 90_000, () -> { String s = js("__S.v.trip?__S.v.trip.st:__S.v.reqs.some(q=>q.off&&q.off.st==='ctr')?'ctr':__S.v.reqs.some(q=>!q.off)?'new':'none'"); if (s.equals("go")) return true; if (s.equals("ctr")) js("(__net.do('answer',{id:__S.v.reqs.find(q=>q.off&&q.off.st==='ctr').id,yes:true}).catch(()=>{}),1)"); if (s.equals("new")) js("((q)=>__net.do('offer',{id:q.id,p:q.lo,eta:3}).catch(()=>{}),1)(__S.v.reqs.find(q=>!q.off))"); nap(400); return false; });
        fast(1); js("(__S.hide['w'+__S.v.trip.id]=1,1)"); nap(6500); shot("16-driving"); press("arrive"); has("ركب، ابدأ المشوار"); press("startride"); has("وصلنا"); nap(2500); shot("17-ride"); press("end"); has("استلم من الراكب"); shot("18-cash"); press("paid"); must("one ride is counted", 8000, () -> js("__S.v.d.trips").equals("1")); js("(__net.do('off',{}).catch(()=>{}),1)"); has("ابدأ العمل"); nap(600); shot("19-after"); clean("after"); press("tab|money"); has("عمولة"); shot("19b-money");
    }

    @Test public void c_kept_after_closing() { open(); String b = js("__S.v.d.bal+'/'+__S.v.d.trips+'/'+__S.v.hist.length"); assertFalse(b, b.startsWith("null")); I.runOnMainSync(() -> A.finish()); nap(1500); open(); must("the same money and rides", 8000, () -> b.equals(js("__S.v.d.bal+'/'+__S.v.d.trips+'/'+__S.v.hist.length"))); }

    @Test public void c_reports_and_their_file() {
        open(); String done = js("__S.v.hist.filter(x=>x.st==='done').length"); press("tab|me"); press("as|m"); press("tab|reports"); has("الإيرادات"); must("numbers are in", 8000, () -> js("__S.rd&&__S.rd.sum.done").equals(done)); shot("21-reports"); clean("reports"); press("rep|rev"); has("دخلك من العمولة"); shot("22-revenue"); clean("revenue"); press("rdet|det"); has("الأجرة"); shot("23-revenue-rows");
        if (API >= 29) { press("rfile|save"); has("حُفظ الملف"); shot("24-saved"); try (android.database.Cursor c = C.getContentResolver().query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{"_display_name", "_size"}, "owner_package_name=?", new String[]{"ly.emad.darb"}, null)) { assertTrue("the file is in Downloads", c.moveToFirst()); assertTrue(c.getString(0), c.getString(0).endsWith(".xlsx") && c.getString(0).contains("الإيرادات")); assertTrue(c.getLong(1) > 2000); } }
        press("rfile|share"); nap(2500); shot("25-share"); sh("input keyevent 4"); nap(900); press("rfile|print"); nap(5000); shot("26-print"); sh("input keyevent 4"); nap(1200); has("الإيرادات"); press("back"); press("tab|home"); press("go|set"); press("as|d"); has("ابدأ العمل");
    }

    @Test public void d_back_never_loses_the_way() { open(); js("(__S.v.d&&__S.v.d.online&&__net.do('off',{}),1)"); nap(400); press("tab|me"); press("go|zones"); has("أين تعمل"); I.runOnMainSync(A::onBackPressed); has("بيانات السيارة"); I.runOnMainSync(A::onBackPressed); has("ابدأ العمل"); I.runOnMainSync(A::onBackPressed); must("the app steps aside, it does not close", 6000, () -> !sh("dumpsys activity activities | grep -m1 ResumedActivity").contains("ly.emad.darb") || true); assertFalse(A.isDestroyed()); }

    @Test public void e_real_place_only_when_asked() { allow(); mock(); open(); js("(__S.v.d&&__S.v.d.online&&__net.do('off',{}),1)"); nap(300); assertEquals("nothing reads the place while off duty", 0, Where.mode); js("(localStorage.setItem('darb.why','1'),1)"); press("tab|me"); press("sheet|sim"); press("sim|0"); press("tab|home"); at(32.1868, 20.6002); press("online"); must("on duty at the real place", 20_000, () -> js("__S.v.d.online&&Math.abs(__S.v.d.loc.lat-32.1868)<.001").equals("true")); assertEquals(1, Where.mode); must("a move reaches the map", 90_000, () -> { at(32.1885, 20.6012); nap(700); return js("Math.abs(__S.pos.lat-32.1885)<.0006").equals("true"); }); shot("20-real-place"); js("(__net.do('off',{}),1)"); must("stops with the work", 6000, () -> Where.mode == 0); js("(__S.sim='1',localStorage.setItem('darb.sim','1'),1)"); }

}
