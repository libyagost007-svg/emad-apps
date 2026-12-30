package ly.emad.darb;

import static org.junit.Assert.*;
import android.app.NotificationManager;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.junit.*;
import org.junit.runners.MethodSorters;

/** A real call: this phone is the rider, the driver is the same app in a browser on the computer beside it, with a beep for a voice. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) public class CallTest extends Kit {
    private static final AudioManager AM = C.getSystemService(AudioManager.class);
    private static JSONObject peer(String p) { try { HttpURLConnection u = (HttpURLConnection) new URL("http://10.0.2.2:8789/" + p).openConnection(); u.setReadTimeout(40_000); u.setConnectTimeout(8000); JSONObject o = new JSONObject(new String(u.getInputStream().readAllBytes(), StandardCharsets.UTF_8)); if (o.has("fail")) fail("the other side, " + p + ": " + o.getString("fail")); return o; } catch (java.io.IOException | JSONException e) { throw new RuntimeException("peer " + p + ": " + e); } }
    private static String q(String s) { return android.net.Uri.encode(s); }
    private static void server() { open(); if (js("__net.kind").equals("remote")) return; press("go|where"); press("wh|net"); type("url", "http://10.0.2.2:8787"); press("saveurl"); has("بين أكثر من هاتف"); must("connected", 20_000, () -> Link.get(C).up); }
    private static void driverAt(double lat, double lng) { hand("d?op=loc&a=" + q("{\"lat\":" + lat + ",\"lng\":" + lng + ",\"ac\":9}")); }
    private static void home() { sh("input keyevent 3"); must("off the screen", 8000, () -> !Link.get(C).seen); nap(500); }
    private static void back() { C.startActivity(new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); must("on the screen again", 9000, () -> Link.get(C).seen); }
    private static void shut() { I.runOnMainSync(() -> A.finish()); must("the window is gone", 9000, () -> Link.get(C).eye == null); A = null; }
    private static long[] ears() { js("(__C.v&&__C.v.look().then(()=>{window.__e=[Math.round((__C.v.energy||0)*1e6),__C.v.n||0]}),1)"); nap(500); try { JSONArray a = new JSONArray(js("JSON.stringify(window.__e||[0,0])")); return new long[]{a.getLong(0), a.getLong(1)}; } catch (JSONException e) { return new long[]{0, 0}; } }
    /** the beep of the other side is really heard here, and what this phone sends really arrives there */
    private static void hears(String when) throws JSONException { must("the voice is up, " + when, 25_000, () -> "on".equals(js("__C.st"))); long[] a = ears(); JSONObject o = peer("heard"); long[] b = ears(); log(when + ": here " + (b[0] - a[0]) + " in " + (b[1] - a[1]) + " packets, there " + o); assertTrue("heard here, " + when + " " + b[0] + "-" + a[0], b[0] - a[0] > 20); assertTrue("reaches the other side, " + when + " " + o, o.getInt("n") > 2); }
    private static void answered() throws Exception { must("answered", 12_000, () -> "on".equals(js("__S.v.trip.cl.st"))); must("the phone's audio is in a call", 6000, () -> AM.getMode() == AudioManager.MODE_IN_COMMUNICATION); }
    private static void over() { must("the call is over", 12_000, () -> "true".equals(js("!__S.v.trip.cl&&!__C.v&&!__C.mic"))); must("the audio is as it was", 6000, () -> AM.getMode() == AudioManager.MODE_NORMAL && !Call.on); assertNull("no ringing left", note(Call.NOTE)); }

    @Test public void a_opens_when_the_driver_is_close_and_the_voice_is_heard() throws Exception {
        allow(); server(); press("role|r"); type("name", "سالم"); type("phone", "0913330002"); press("tick"); press("login"); has("رمز التحقق"); type("code", hand("code?phone=0913330002").getString("code")); has("إلى أين اليوم", 20_000);
        hand("driver"); peer("up?of=d"); driverAt(32.1990, 20.6100); js("(__net.do('ask',{from:{t:'مستشفى الأبيار',lat:32.1905,lng:20.5969},to:{t:'المسجد الكبير',lat:32.1851,lng:20.5975}}),1)"); must("the driver has it", 12_000, () -> hand("dview").getJSONArray("reqs").length() > 0); String id = hand("dview").getJSONArray("reqs").getJSONObject(0).getString("id"); hand("d?op=offer&a=" + q("{\"id\":\"" + id + "\",\"p\":10,\"eta\":4}")); has("اقبل"); press("pick"); has("سيكون الاتصال متاحًا عندما يقترب السائق منك"); shot("70-shut"); press("sheet|callshut"); has("تُفتح المكالمة عندما يقترب السائق"); clean("shut"); press("close");
        home(); driverAt(32.1930, 20.5975); must("told that he may call now", 10_000, () -> note(15) != null && note(15).getNotification().extras.getString("android.text").contains("يمكنك الاتصال به الآن")); back(); must("the button opened", 6000, () -> "true".equals(js("!!document.querySelector('.cgo')"))); shot("71-open");
        press("callgo"); if (C.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) { nap(1800); shot("72-ask-mic"); sh("pm grant ly.emad.darb android.permission.RECORD_AUDIO"); sh("input keyevent 4"); nap(1200); if ("true".equals(js("!!document.querySelector('.shade')"))) { has("المكالمة تحتاج إلى الميكروفون"); shot("73-no-mic"); press("close"); press("callgo"); } }
        has("يرن هاتفه الآن"); shot("74-ringing"); peer("has?t=" + q("الراكب يتصل بك")); peer("tap?a=callyes"); answered(); hears("first"); has("المكالمة جارية"); shot("75-call"); clean("call");
        press("cspk"); must("the loud speaker", 5000, () -> Build.VERSION.SDK_INT < 31 || AM.getCommunicationDevice() != null && AM.getCommunicationDevice().getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER); press("clmin"); has("مكالمة مع ناجي"); shot("76-map"); home(); nap(6000); hears("with the app behind"); StatusBarNotification w = note(Notes.WORK); assertNotNull(w); assertEquals("مكالمة مع السائق", w.getNotification().extras.getString("android.title")); sh("cmd statusbar expand-notifications"); nap(1500); shot("77-behind"); sh("cmd statusbar collapse"); nap(800); w = note(Notes.WORK); w.getNotification().actions[w.getNotification().actions.length - 1].actionIntent.send(); over(); peer("js?s=" + q("window.__S.v.trip.cl?0:1")); back();
    }

    @Test public void b_rings_with_the_window_closed_and_over_the_lock() throws Exception {
        allow(); server(); has("يصل إليك خلال"); shut(); peer("tap?a=callgo"); must("it rings", 12_000, () -> note(Call.NOTE) != null); StatusBarNotification n = note(Call.NOTE); assertEquals("ناجي", n.getNotification().extras.getString("android.title")); assertNotNull(n.getNotification().fullScreenIntent); sh("cmd statusbar expand-notifications"); nap(1500); shot("78-rings"); sh("cmd statusbar collapse"); nap(500);
        n.getNotification().contentIntent.send(); if (!until(4000, () -> MainActivity.now != null)) C.startActivity(new Intent(C, MainActivity.class).putExtra("call", "show").putExtra("side", "r").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));   // Android 14 lets only the person's own finger open a window from a notification
        must("the window came", 20_000, () -> MainActivity.now != null); A = MainActivity.now; open(); has("السائق يتصل بك", 20_000); shot("79-incoming"); clean("incoming"); press("callyes"); answered(); hears("answered from closed"); peer("tap?a=callend"); over();
        // the screen is off and locked
        home(); sh("input keyevent 223"); nap(2500); peer("tap?a=callgo"); must("rings in the dark", 12_000, () -> !Call.id.isEmpty()); boolean lit = until(9000, () -> C.getSystemService(android.os.PowerManager.class).isInteractive()); nap(2500); shot("80-lock"); log("the screen lit by the call: " + lit + ", window seen: " + Link.get(C).seen); assertTrue("the call wakes the phone", lit); if (!Link.get(C).seen) { sh("input keyevent 82"); back(); } has("السائق يتصل بك"); js("(document.querySelector('[data-a=callyes]').click(),1)"); answered(); hears("answered over the lock"); js("(document.querySelector('[data-a=callend]').click(),1)"); over(); sh("input keyevent 224"); sh("input keyevent 82"); sh("wm dismiss-keyguard"); nap(1500);
    }

    @Test public void c_refused_missed_and_a_phone_call_in_the_middle() throws Exception {
        allow(); server(); js("(__S.v.trip&&__S.v.trip.cl&&__net.do('callend',{id:__S.v.trip.cl.id}),1)"); has("يصل إليك خلال"); shut(); nap(500); peer("tap?a=callgo"); must("it rings", 12_000, () -> note(Call.NOTE) != null); C.startService(new Intent(C, Work.class).setAction("callno")); must("the ring stops", 6000, () -> note(Call.NOTE) == null && Call.id.isEmpty()); peer("has?t=" + q("لا يستطيع الرد الآن")); peer("tap?a=close");
        open(); has("يصل إليك خلال"); home(); nap(19_000); peer("tap?a=callgo"); must("it rings", 12_000, () -> note(Call.NOTE) != null); nap(1500); peer("tap?a=callend"); must("he hung up: silence, and it is written down", 9000, () -> note(Call.NOTE) == null); must("missed", 6000, () -> { for (StatusBarNotification s : C.getSystemService(NotificationManager.class).getActiveNotifications()) if ("مكالمة فائتة".equals(s.getNotification().extras.getString("android.title"))) return true; return false; }); back();
        // an ordinary call comes in the middle and is answered: ours ends and the other side is told why
        press("callgo"); peer("has?t=" + q("الراكب يتصل بك")); peer("tap?a=callyes"); answered(); hears("before the phone call"); peer("adb?c=" + q("emu gsm call 0911111111")); nap(4000); shot("81-phone-rings"); assertEquals("still ours while it only rings", "on", js("__S.v.trip.cl&&__S.v.trip.cl.st")); peer("adb?c=" + q("emu gsm accept 0911111111")); boolean in = until(9000, () -> AM.getMode() == AudioManager.MODE_IN_CALL); log("the phone says it is in a call: " + in + " mode " + AM.getMode()); if (in) { peer("has?t=" + q("انتهت لورود مكالمة هاتفية")); must("ours is over", 9000, () -> "true".equals(js("!__S.v.trip.cl"))); } peer("adb?c=" + q("emu gsm cancel 0911111111")); nap(2500); if (!in) js("(__S.v.trip.cl&&document.querySelector('[data-a=callend]')?.click(),1)"); back(); must("no call", 9000, () -> "true".equals(js("!__S.v.trip.cl"))); js("(__S.sheet=null,__net.emit('state',true),1)");
    }

    @Test public void d_another_network_and_the_ride_starts() throws Exception {
        allow(); server(); has("يصل إليك خلال"); nap(1500); press("callgo"); peer("has?t=" + q("الراكب يتصل بك")); peer("tap?a=callyes"); answered(); hears("on Wi-Fi"); sh("svc wifi disable"); nap(9000); log("after the change: " + js("__C.st") + " up " + Link.get(C).up); hears("on the other network"); sh("svc wifi enable"); nap(4000);
        hand("d?op=arrive&a=" + q("{\"lat\":32.1905,\"lng\":20.5969}")); nap(600); assertEquals("arriving does not end it", "on", js("__S.v.trip.cl&&__S.v.trip.cl.st")); hand("d?op=start"); has("في الطريق إلى"); over(); assertEquals("no call button during the ride", "true", js("!document.querySelector('.cgo,.csh')")); shot("82-ride"); clean("ride"); hand("d?op=end"); hand("d?op=paid"); has("كيف كانت رحلتك"); must("nothing keeps running", 9000, () -> { home(); return Work.mode == 0; });
    }
}
