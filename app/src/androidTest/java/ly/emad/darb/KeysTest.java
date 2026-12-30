package ly.emad.darb;

import static org.junit.Assert.*;
import android.view.*;
import org.junit.*;
import org.junit.runners.MethodSorters;

/** The keyboard on every screen that is written in: the field stays whole above it, and once put away it stays away until a field is pressed. With the phone's own keyboard and with مِداد. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) public class KeysTest extends Kit {
    private static String kb = "own";
    private static boolean up() { boolean[] r = new boolean[1]; I.runOnMainSync(() -> { WindowInsets i = A.getWindow().getDecorView().getRootWindowInsets(); r[0] = i != null && i.isVisible(WindowInsets.Type.ime()); }); return r[0]; }
    /** how far the page reaches under the keyboard, in pixels: it must be nothing */
    private static int under() { int[] r = new int[1]; I.runOnMainSync(() -> { View d = A.getWindow().getDecorView(); int[] a = new int[2], b = new int[2]; A.web.getLocationInWindow(a); d.getLocationInWindow(b); r[0] = a[1] - b[1] + A.web.getHeight() - (d.getHeight() - d.getRootWindowInsets().getInsets(WindowInsets.Type.ime()).bottom); }); return r[0]; }
    private static void touch(String sel) {
        String at = "(()=>{const b=document.querySelector(" + org.json.JSONObject.quote(sel) + ");if(!b)return '';b.scrollIntoView({block:'nearest'});const r=b.getBoundingClientRect(),k=window.innerWidth;return JSON.stringify([(r.x+r.width/2)/k,(r.y+Math.min(r.height/2,22))/k])})()"; must("there is " + sel, 8000, () -> !js(at).isEmpty() && !js(at).equals("null")); String p = still(at);
        try { org.json.JSONArray r = new org.json.JSONArray(p); int[] xy = new int[2]; int[] w = new int[1]; I.runOnMainSync(() -> { A.web.getLocationOnScreen(xy); w[0] = A.web.getWidth(); }); sh("input tap " + (int) (xy[0] + r.getDouble(0) * w[0]) + " " + (int) (xy[1] + r.getDouble(1) * w[0])); } catch (org.json.JSONException e) { fail(sel + " " + p); }
    }
    private static String whole(String f) { return js("(()=>{const e=document.querySelector('[data-f=\"" + f + "\"]');if(!e)return 'gone';const l=(e.closest('label')||e).getBoundingClientRect(),q=e.getBoundingClientRect();if(document.activeElement!==e)return 'not the one being written';if(l.top<-1||q.bottom>innerHeight+1)return 'outside '+Math.round(l.top)+'..'+Math.round(q.bottom)+' of '+innerHeight;for(const y of [q.top+4,q.top+q.height/2,q.bottom-4]){const h=document.elementFromPoint(q.left+q.width/2,y);if(h!==e)return 'covered by '+(h?h.className+' '+h.tagName:'nothing')}return 'ok'})()"); }
    private static void seen(String f) { must("the keyboard comes for " + f, 9000, KeysTest::up); must("the field " + f + " is whole above the keyboard, " + kb + ": " + whole(f), 5000, () -> whole(f).equals("ok") && under() <= 2); }
    private static void away(String how, String f) { must("the keyboard goes by " + how + ", " + f, 6000, () -> !up()); String s = js("__S.scr"); long t = android.os.SystemClock.uptimeMillis(); boolean drew = false; while (android.os.SystemClock.uptimeMillis() - t < 2200) { if (!drew && android.os.SystemClock.uptimeMillis() - t > 900) { drew = true; js("(__net.emit('state',true),window.onInsets(1,1,1000,0),1)"); I.runOnMainSync(() -> A.getWindow().getDecorView().requestApplyInsets()); } if (up()) { shot("FAIL-back-up-" + f); fail("the keyboard came back by itself after " + how + " on " + f + ", " + kb); } nap(90); } assertEquals("the screen did not change by " + how, s, js("__S.scr")); }
    /** one field, start to end */
    private static void field(String f) {
        touch("[data-f=\"" + f + "\"]"); seen(f); shot("k-" + kb + "-" + f); sh("input keyevent 4"); away("back", f); touch("[data-f=\"" + f + "\"]"); seen(f);
        touch(js("!!document.querySelector('.shade')").equals("true") ? ".shade .sheet>b" : js("!!document.querySelector('.ph .hero1')").equals("true") ? ".ph .hero1 .mk" : ".ph .top b"); away("a press outside", f);
    }
    private static void login() {
        press("role|r"); field("name"); field("phone"); touch("[data-f=name]"); seen("name"); type("name", ""); sh("input text Tareq"); sh("input keyevent 66"); must("the key of the keyboard goes on to the phone field", 6000, () -> whole("phone").equals("ok")); sh("input text 0912345678"); must("the number is written", 6000, () -> js("document.querySelector('[data-f=phone]').value").equals("0912345678")); shot("k-" + kb + "-written"); press("login"); has("ضع علامة الموافقة"); away("a press on the button", "phone"); press("tick"); press("login"); has("رمز التحقق"); seen("code"); field("code"); press("fillcode"); has("إلى أين اليوم"); press("type|from"); seen("q"); field("q"); type("q", "مستشفى"); field("q"); press("asis");
    }

    @Test public void a_own_keyboard_on_every_screen() {
        allow(); open(); login(); press("type|to"); type("q", "محل بلقاسم وراء الجامع"); sh("input keyevent 4"); must("away", 5000, () -> !up()); press("asis"); has("اطلب الآن"); press("go|opts"); press("other"); field("oname"); field("ophone"); field("note"); press("back"); press("back");
        press("menu"); press("tab|me"); press("sheet|sosnum"); field("sosn"); press("close"); press("go|places"); field("pn"); field("pt"); press("back"); press("tab|home");
        press("menu"); press("as|d"); press("tick"); press("agree"); field("car"); field("yr"); field("plate"); press("color|other"); field("color"); type("car", "هوندا سيفيك"); type("color", "أزرق"); type("yr", "2018"); type("plate", "5-00456"); press("savecar"); press("fakedocs"); has("5 من 5"); press("dsend"); has("قيد المراجعة"); press("as|m"); press("tab|drivers"); press("drv"); press("sheet|fix"); field("why"); press("close"); press("dok"); has("اضغط على الاسم"); press("drv"); press("top"); field("tvx"); press("back"); press("back");
        press("tab|home"); press("go|cards"); press("newbatch"); field("shop"); press("back"); press("back"); press("go|zones"); press("zone"); field("zn"); press("back"); press("back"); press("go|shops"); press("mshop|"); field("name"); field("area"); field("phone"); press("back"); press("back"); press("go|set"); press("go|wset"); field("mwa"); press("back"); field("mphone"); press("as|d"); has("ابدأ العمل"); press("tab|money"); press("go|topup"); field("num"); press("back"); press("wt|help"); press("go|help"); field("txt"); press("back"); js("(()=>{const n=__net,e=n.e,u=e.u(n.uid);e.putLots(u,[...e.lots(u),{k:'r',id:'z1',t:1,p:150000,c:15000,f:165000}]);u.d.bal+=150000;e.saveU(u);n.flush(true);return 1})()"); press("wt|due"); press("outnew"); field("ov"); press("bankgo"); field("bname"); field("iban"); press("bno|no"); field("acc"); field("acc2"); press("back"); press("back"); press("tab|home"); press("menu"); press("as|r"); has("رحلاتي");
        js("(__net.do('ask',{from:{t:'مستشفى الأبيار',lat:32.1905,lng:20.5969},to:{t:'السوق'}}),1)"); must("a driver is on the way", 60_000, () -> { js("(__S.v.trip&&__S.v.trip.off[0]&&__net.do('pick',{d:__S.v.trip.off[0].id}).catch(()=>{}),1)"); nap(400); return js("__S.v.trip&&__S.v.trip.st").equals("go"); }); press("go|chat"); field("msg"); press("back"); js("(__net.do('cancel',{why:'غيّرت رأيي'}),1)"); has("إلى أين اليوم"); clean("end");
    }

    @Test public void b_his_keyboard() {
        String all = sh("ime list -a -s"), id = null; for (String l : all.split("\n")) if (l.contains("midad")) id = l.trim(); log("keyboards: " + all.replace('\n', ' ')); assertNotNull("مِداد is on this phone", id); sh("ime enable " + id); sh("ime set " + id); nap(1500); kb = "midad"; open(); js("(__net.save=()=>{},__S.role=null,['darb.role','darb.ui','darb.local','darb.ltok','darb.tok','darb.q'].forEach(k=>__LS.set(k,null)),1)"); js("(setTimeout(()=>location.reload(),0),1)"); nap(1500); has("كيف تستخدم"); login(); clean("midad");
    }
}
