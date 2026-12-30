package ly.emad.darb;

import static org.junit.Assert.*;
import android.content.Intent;
import org.json.*;
import org.junit.*;
import org.junit.runners.MethodSorters;

/** This phone against the real server, with another person on the other side. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) public class PairTest extends Kit {
    private static void server() { open(); if (js("__net.kind").equals("remote")) return; press("go|where"); press("wh|net"); type("url", "http://10.0.2.2:8787"); press("saveurl"); has("بين أكثر من هاتف"); must("connected", 20_000, () -> Link.get(C).up); }
    private static void sign(String role, String name, String phone) throws Exception { press("role|" + role); type("name", name); type("phone", phone); press("tick"); press("login"); has("رمز التحقق"); type("code", hand("code?phone=" + phone).getString("code")); }
    private static JSONObject rider() { return hand("rview").optJSONObject("trip"); }
    private static void home() { sh("input keyevent 3"); must("off the screen", 8000, () -> !Link.get(C).seen); nap(600); }
    private static void net(boolean on) { sh("cmd connectivity airplane-mode " + (on ? "disable" : "enable")); }

    @After public void online() { net(true); }
    @Test public void a_driver_signs_up_and_is_approved() throws Exception { allow(); mock(); server(); shot("30-server"); sign("d", "فرج", "0913330001"); has("بيانات سيارتك"); type("car", "هوندا سيفيك"); press("color|زرقاء"); type("plate", "5-00456"); press("savecar"); press("fakedocs"); has("5 من 5", 30_000); press("dsend"); has("قيد المراجعة"); shot("31-review"); hand("approve"); has("ابدأ العمل"); must("money arrived", 6000, () -> js("__S.v.d.bal").equals("50000")); clean("approved"); }

    @Test public void b_request_reaches_him_while_the_phone_is_in_his_pocket() throws Exception {
        allow(); mock(); server(); hand("rider"); js("(localStorage.setItem('darb.why','1'),1)"); at(32.1868, 20.6002); press("online"); has("أنت متاح", 20_000); must("the work notification", 6000, () -> note(Notes.WORK) != null && Work.mode == 1); shot("32-on-duty"); home(); assertNotEquals("asked", "x", hand("ask").optString("fail", "")); must("the request rings", 12_000, () -> note(10) != null); assertEquals("req", note(10).getNotification().getChannelId()); assertTrue(note(10).getNotification().extras.getString("android.text").contains("مستشفى الأبيار")); sh("cmd statusbar expand-notifications"); nap(1500); shot("33-notification"); sh("cmd statusbar collapse"); nap(2500);
        C.startActivity(new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); has("أرسل سعري"); must("the ring is cleared", 5000, () -> note(10) == null); shot("34-request"); press("offer"); has("أرسلت"); home(); hand("pick"); must("the agreement rings", 10_000, () -> note(13) != null && note(13).getNotification().getChannelId().equals("won")); must("ride mode", 6000, () -> Work.mode == 2 && Where.mode == 2);
        int before = hand("rview").getInt("locs"); must("the rider sees him move while the app is behind", 40_000, () -> { at(32.1880 + Math.random() / 5000, 20.5990); nap(900); return hand("rview").getInt("locs") > before; });
        C.startActivity(new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); js("(__S.hide['w'+__S.v.trip.id]=1,1)"); at(32.1904, 20.5968); nap(9000); must("arrives", 30_000, () -> { at(32.1904 + Math.random() / 20000, 20.5968); nap(1500); js("(" + FIND + "('arrive')?.click(),1)"); nap(700); return rider().getString("st").equals("arrived"); }); press("startride"); has("وصلنا"); assertEquals("ride", rider().getString("st")); shot("35-ride");
    }

    @Test public void c_no_network_in_the_middle_of_the_ride() throws Exception { allow(); mock(); server(); has("وصلنا"); assertEquals("ride", rider().getString("st")); net(false); has("لا اتصال", 40_000); shot("36-no-network"); press("end"); has("استلم من الراكب"); press("paid"); has("أنت متاح"); nap(500); assertEquals("kept in the phone, in order", "2", js("__net.q.length")); net(true); must("both steps reach the server in order", 90_000, () -> hand("rview").optJSONObject("last") != null); assertEquals("10% of the price", js("__S.v.hist[0].price*100"), String.valueOf(50000 - Integer.parseInt(js("__S.v.d.bal")))); clean("back on line"); js("(__net.do('off',{}),1)"); must("the work ends with its notification", 9000, () -> note(Notes.WORK) == null && Where.mode == 0); }

    @Test public void d_rider_side_with_the_app_closed() throws Exception {
        allow(); server(); hand("driver"); press("menu"); has("التبديل إلى راكب"); assertEquals("the manager's door is the manager's alone", "true", js("!__S.v.m&&!document.querySelector('[data-a=\"as|m\"]')&&!document.querySelector('#app').innerText.includes('لوحة الإدارة')")); press("as|r"); has("قبل أن تطلب مشوارًا"); press("tick"); press("agree"); has("إلى أين اليوم"); js("(__net.do('ask',{from:{t:'مستشفى الأبيار',lat:32.1905,lng:20.5969},to:{t:'محل بلقاسم وراء الجامع'}}),1)"); has("بانتظار الأسعار"); must("waiting is kept alive", 6000, () -> Work.mode == 4); String id = hand("dview").getJSONArray("reqs").getJSONObject(0).getString("id"); assertEquals("the driver sees the name as written", "محل بلقاسم وراء الجامع", hand("dview").getJSONArray("reqs").getJSONObject(0).getJSONObject("to").getString("t")); I.runOnMainSync(() -> A.finish()); must("the window is gone", 8000, () -> Link.get(C).eye == null); A = null;
        hand("d?op=offer&a=" + android.net.Uri.encode("{\"id\":\"" + id + "\",\"p\":11,\"eta\":4}")); must("the price rings with the window closed", 10_000, () -> note(11) != null); assertTrue(note(11).getNotification().extras.getString("android.title").contains("11")); open(); has("اقبل", 15_000); shot("37-price"); press("pick"); has("يصل إليك خلال"); must("ride mode", 6000, () -> Work.mode == 3); hand("d?op=arrive&a=" + android.net.Uri.encode("{\"lat\":32.1905,\"lng\":20.5969}")); has("في انتظارك"); shot("38-arrived"); hand("d?op=start"); has("في الطريق إلى"); hand("d?op=end"); has("وصلت بالسلامة"); home(); hand("d?op=paid"); must("nothing keeps running after the ride", 9000, () -> Work.mode == 0 && note(Notes.WORK) == null); must("and the connection is closed", 6000, () -> !Link.get(C).up);
        C.startActivity(new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); has("كيف كانت رحلتك"); press("star|4"); press("rate"); has("إلى أين اليوم"); clean("end");
    }

    @Test public void e_stop_from_the_notification() throws Exception { allow(); mock(); server(); press("menu"); press("as|d"); has("ابدأ العمل"); at(32.1868, 20.6002); press("online"); must("on duty", 20_000, () -> Work.mode == 1 && note(Notes.WORK) != null); home(); note(Notes.WORK).getNotification().actions[0].actionIntent.send(); must("off duty by one press", 10_000, () -> Work.mode == 0 && note(Notes.WORK) == null && Where.mode == 0); C.startActivity(new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); has("ابدأ العمل"); }
}
