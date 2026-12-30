package ly.emad.darb;

import static org.junit.Assert.*;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.location.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

/** Hands and eyes of the device tests: presses what a person presses on the real screens, inside the real app. */
class Kit {
    static final Instrumentation I = InstrumentationRegistry.getInstrumentation(); static final Context C = I.getTargetContext(); static final UiAutomation U = I.getUiAutomation(); static final int API = Build.VERSION.SDK_INT; static final File OUT = C.getExternalFilesDir(null); static MainActivity A;
    interface Ok { boolean is() throws Exception; }
    static String sh(String c) { try (InputStream i = new ParcelFileDescriptor.AutoCloseInputStream(U.executeShellCommand(c))) { return new String(i.readAllBytes(), StandardCharsets.UTF_8); } catch (IOException e) { throw new RuntimeException(e); } }
    static void nap(long ms) { SystemClock.sleep(ms); }
    static boolean until(long ms, Ok o) { long t = SystemClock.uptimeMillis() + ms; do { try { if (o.is()) return true; } catch (Exception ignored) { } nap(120); } while (SystemClock.uptimeMillis() < t); return false; }
    static void must(String what, long ms, Ok o) { if (!until(ms, o)) { shot("FAIL-" + what.hashCode()); fail(what + " | " + text()); } }
    static void log(String s) { android.util.Log.i("DARBTEST", s); try (FileWriter w = new FileWriter(new File(OUT, "log.txt"), true)) { w.write(s + "\n"); } catch (IOException ignored) { } }
    static void shot(String n) { try { nap(350); Bitmap b = U.takeScreenshot(); if (b == null) return; b = b.copy(Bitmap.Config.ARGB_8888, false); Bitmap s = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true); try (FileOutputStream f = new FileOutputStream(new File(OUT, API + "-" + n + ".jpg"))) { s.compress(Bitmap.CompressFormat.JPEG, 82, f); } } catch (IOException ignored) { } }

    static void open() {
        I.runOnMainSync(() -> { }); Intent i = new Intent(C, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); Instrumentation.ActivityMonitor m = I.addMonitor(MainActivity.class.getName(), null, false); C.startActivity(i); Activity a = m.waitForActivityWithTimeout(8000); I.removeMonitor(m); if (a != null) A = (MainActivity) a;
        must("the app opens and draws", 60_000, () -> "1".equals(js("document.body.dataset.ready"))); js("window.__errs||(window.__errs=[],addEventListener('error',e=>__errs.push(e.message)),addEventListener('unhandledrejection',e=>__errs.push(String(e.reason))));1");
    }
    static String js(String s) {
        LinkedBlockingQueue<String> q = new LinkedBlockingQueue<>(); I.runOnMainSync(() -> { if (A == null || A.web == null) { q.add("null"); return; } A.web.evaluateJavascript("(function(){try{return " + s + "}catch(e){return 'ERR '+e.message}})()", q::add); });
        try { String r = q.poll(12, TimeUnit.SECONDS); if (r == null) return "null"; Object o = new JSONTokener(r).nextValue(); return o == null || o == JSONObject.NULL ? "null" : o.toString(); } catch (Exception e) { return "null"; }
    }
    static String text() { return js("document.querySelector('#app').innerText.replace(/\\s+/g,' ').slice(0,420)"); }
    static void has(String t) { has(t, 12_000); }
    static void has(String t, long ms) { String q = JSONObject.quote(t); must("on the screen: " + t, ms, () -> "true".equals(js("document.querySelector('#app').innerText.replace(/\\s+/g,' ').includes(" + q + ")"))); }
    static final String FIND = "(x=>{const s=document.querySelector('.shade'),l=[...document.querySelectorAll('[data-a]')].filter(b=>!b.disabled&&b.offsetParent!==null&&(!s||s.contains(b)));return l.find(b=>b.dataset.a===x)||l.find(b=>b.dataset.a.startsWith(x+'|'))})";
    static void tap(String a) { String q = FIND + "(" + JSONObject.quote(a) + ")"; must("button " + a, 10_000, () -> "true".equals(js("!!" + q))); js("(" + q + ".click(),1)"); nap(120); }
    /** a real finger on the glass, through the phone's own input: waits until the button stands still (a keyboard may be sliding), and a press on a still button that does nothing is a fault of the app */
    static void press(String a) {
        String q = FIND + "(" + JSONObject.quote(a) + ")", at = "(()=>{const b=" + q + ";if(!b)return '';const r=b.getBoundingClientRect(),k=window.innerWidth;return JSON.stringify([(r.x+r.width/2)/k,(r.y+r.height/2)/k,window.innerHeight/k])})()"; must("button " + a, 10_000, () -> "true".equals(js("!!" + q)));
        js("(window.__h||(window.__h=[],addEventListener('click',e=>{const b=e.target.closest&&e.target.closest('[data-a]');__h.push(b?b.dataset.a:'-')},true)),1)");
        for (int go = 0; ; go++) {
            String p = still(at); int n = Integer.parseInt(js("__h.length")); if (p.isEmpty()) { fail("button gone " + a + " | " + text()); return; }
            try { JSONArray r = new JSONArray(p); int[] xy = new int[2]; int[] w = new int[1]; I.runOnMainSync(() -> { A.web.getLocationOnScreen(xy); w[0] = A.web.getWidth(); }); sh("input tap " + (int) (xy[0] + r.getDouble(0) * w[0]) + " " + (int) (xy[1] + r.getDouble(1) * w[0])); } catch (JSONException e) { fail("place of " + a); }
            if (until(1500, () -> Integer.parseInt(js("__h.length")) > n)) break;
            String now = js(at); log("a press on " + a + " did not land: " + p + " then " + now); if (now.isEmpty()) break; if (now.equals(p) && go >= 1) { shot("LOST"); fail("a press on a still button did nothing: " + a + " | " + text()); } if (go > 4) fail("the button keeps moving: " + a);
        }
        nap(200);
    }
    static String still(String at) { String o = js(at); int same = 0; long t = SystemClock.uptimeMillis(); while (same < 3 && SystemClock.uptimeMillis() - t < 6000) { nap(110); String b = js(at); if (b.equals(o)) same++; else { same = 0; o = b; } } return o; }
    static void type(String f, String v) { js("(()=>{const e=document.querySelector('[data-f=\"" + f + "\"]');e.focus();e.value=" + JSONObject.quote(v) + ";e.dispatchEvent(new Event('input',{bubbles:true}));return 1})()"); nap(80); }
    static void fast(int k) { js("(()=>{if(!window.__f){const D=Date.now.bind(Date);let k=1,r=D(),v=r;Date.now=()=>v+(D()-r)*k;window.__f=n=>{v=Date.now();r=D();k=n}}__f(" + k + ");return 1})()"); }
    static void clean(String where) { js("(document.getAnimations().forEach(a=>{try{a.finish()}catch(e){}}),1)"); String e = js("JSON.stringify(window.__errs||[])"); assertEquals("errors in the screens, " + where, "[]", e); String o = js("(()=>{const p=document.querySelector('.ph');return p.scrollHeight>p.clientHeight+1?'taller':'ok'})()"); assertEquals("screen taller than the phone, " + where, "ok", o); }
    static JSONObject hand(String p) { try { HttpURLConnection u = (HttpURLConnection) new URL("http://10.0.2.2:8788/" + p).openConnection(); u.setReadTimeout(20_000); u.setConnectTimeout(8000); return new JSONObject(new String(u.getInputStream().readAllBytes(), StandardCharsets.UTF_8)); } catch (Exception e) { throw new RuntimeException("hand " + p + ": " + e); } }
    static StatusBarNotification note(int id) { for (StatusBarNotification n : C.getSystemService(NotificationManager.class).getActiveNotifications()) if (n.getId() == id) return n; return null; }
    static void allow() { for (String p : new String[]{"ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"}) sh("pm grant ly.emad.darb android.permission." + p); if (API >= 33) sh("pm grant ly.emad.darb android.permission.POST_NOTIFICATIONS"); }
    static final String[] PROV = API >= 31 ? new String[]{"gps", "network", "fused"} : new String[]{"gps", "network"};
    static void mock() { sh("appops set ly.emad.darb android:mock_location allow"); LocationManager m = C.getSystemService(LocationManager.class); for (String p : PROV) { try { m.removeTestProvider(p); } catch (Exception ignored) { } try { m.addTestProvider(p, false, false, false, false, true, true, true, 1, 1); m.setTestProviderEnabled(p, true); } catch (Exception e) { log("mock " + p + ": " + e); } } }
    static void at(double lat, double lng) { LocationManager m = C.getSystemService(LocationManager.class); for (String p : PROV) { Location l = new Location(p); l.setLatitude(lat); l.setLongitude(lng); l.setAccuracy(8); l.setTime(System.currentTimeMillis()); l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos()); try { m.setTestProviderLocation(p, l); } catch (Exception e) { log("place " + p + ": " + e); } } }
}
