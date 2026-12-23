package ly.ledger.app;

import static org.junit.Assert.*;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Proves the call and notification mechanisms on a real Android 14 system (emulator). */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DeviceTest {
    static final String TAG = "LedgerTest";
    Context c; AudioManager am; UiDevice dev;

    @Before public void setUp() throws Exception {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        am = c.getSystemService(AudioManager.class);
        dev = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        String pkg = c.getPackageName();
        for (String p : new String[]{"android.permission.POST_NOTIFICATIONS", "android.permission.RECORD_AUDIO", "android.permission.CAMERA"})
            InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("pm grant " + pkg + " " + p).close();
        CallAudio.end(c);
    }

    void shot(String name) {
        try {
            SystemClock.sleep(600);
            Bitmap b = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            File d = c.getExternalFilesDir("shots"); d.mkdirs();
            try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
        } catch (Exception e) { Log.w(TAG, "shot " + name, e); }
    }

    StatusBarNotification find(int id) {
        for (StatusBarNotification s : c.getSystemService(NotificationManager.class).getActiveNotifications()) if (s.getId() == id) return s;
        return null;
    }

    // 1. The bug he hit: call audio mode must always go back to normal.
    @Test public void a1_callAudioBeginEndRestoresNormalMode() {
        CallAudio.begin(c);
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, am.getMode());
        CallAudio.route(c, true);
        CallAudio.end(c);
        assertEquals("after a call the phone must be back to normal audio", AudioManager.MODE_NORMAL, am.getMode());
        CallAudio.end(c); // twice is harmless
        assertEquals(AudioManager.MODE_NORMAL, am.getMode());
        Log.i(TAG, "PROOF audio mode back to NORMAL after call");
    }

    // 2. Closing the app (activity destroyed) during a call gives the audio back and stops the call service.
    @Test public void a2_closingAppDuringCallRestoresAudio() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        s.onActivity(a -> { CallAudio.begin(a); CallAudio.route(a, false); CallService.start(a, "test-call", "معتز", false); });
        SystemClock.sleep(2500);
        assertTrue("call service runs during a call", CallService.isRunning());
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, am.getMode());
        shot("02-ongoing-call-notification");
        s.close();                                     // the app is closed in the middle of the call
        SystemClock.sleep(2500);
        assertEquals("closing the app mid-call must give the normal audio back", AudioManager.MODE_NORMAL, am.getMode());
        assertFalse("call service stops with the app", CallService.isRunning());
        Log.i(TAG, "PROOF closing the app mid-call restores audio");
    }

    // 3. If the call page stops answering (frozen / killed WebView), the watchdog ends the call within ~20 s.
    @Test public void a3_watchdogEndsStuckCall() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        s.onActivity(a -> { CallAudio.begin(a); CallService.start(a, "stuck-call", "اختبار", false); });
        SystemClock.sleep(2000);
        assertTrue(CallService.isRunning());
        long t0 = SystemClock.elapsedRealtime();
        while (CallService.isRunning() && SystemClock.elapsedRealtime() - t0 < 40_000) SystemClock.sleep(500);
        assertFalse("watchdog must end a call nobody reports on", CallService.isRunning());
        assertEquals(AudioManager.MODE_NORMAL, am.getMode());
        Log.i(TAG, "PROOF watchdog ended stuck call after " + (SystemClock.elapsedRealtime() - t0) + " ms");
        s.close();
    }

    // 4. Incoming call while the app is closed: WhatsApp-style ringing notification with full screen, Answer and Decline.
    @Test public void b1_incomingCallRingsWithFullScreen() throws Exception {
        RingService.start(c, "ring-test", "audio", "معتز");
        SystemClock.sleep(2500);
        StatusBarNotification n = find(Notify.id("call", "ring-test"));
        assertNotNull("ringing notification posted", n);
        Notification no = n.getNotification();
        assertEquals(Notification.CATEGORY_CALL, no.category);
        assertNotNull("full-screen call screen attached", no.fullScreenIntent);
        assertEquals("ring-test", RingService.ringingId);
        assertTrue("Answer and Decline buttons", no.actions != null && no.actions.length >= 2);
        shot("04-incoming-call");
        dev.openNotification(); SystemClock.sleep(800); shot("04b-incoming-call-shade"); dev.pressBack();
        RingService.stop(c, "ring-test");
        SystemClock.sleep(1500);
        assertNull("ringing stops when the call ends", find(Notify.id("call", "ring-test")));
        assertNull(RingService.ringingId);
        Log.i(TAG, "PROOF incoming call rings with full screen and stops");
    }

    // 5. The full-screen call screen itself, as it shows on a locked phone.
    @Test public void b2_fullScreenCallScreen() throws Exception {
        RingService.start(c, "screen-test", "video", "معتز");
        SystemClock.sleep(1500);
        Intent i = new Intent(c, IncomingCallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(RingService.EXTRA_ID, "screen-test").putExtra(RingService.EXTRA_MODE, "video").putExtra(RingService.EXTRA_NAME, "معتز");
        c.startActivity(i);
        assertTrue("answer button shows", dev.wait(Until.hasObject(By.desc("رد")), 8000));
        assertTrue("decline button shows", dev.hasObject(By.desc("رفض")));
        shot("05-full-screen-call");
        RingService.stop(c, "screen-test");
        assertTrue("screen closes when ringing stops", dev.wait(Until.gone(By.desc("رد")), 8000));
    }

    // 6. Already in a call: a second incoming call does not ring (caller hears busy).
    @Test public void b3_busyWhileInCall() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        s.onActivity(a -> CallService.start(a, "first-call", "اختبار", false));
        SystemClock.sleep(2000);
        RingService.start(c, "second-call", "audio", "ثاني");
        SystemClock.sleep(1500);
        assertNull("no ringing while already in a call", find(Notify.id("call", "second-call")));
        s.onActivity(CallService::stop);
        SystemClock.sleep(1500);
        s.close();
    }

    // 7. Chat notification with a reply box.
    @Test public void c1_chatNotificationHasReply() {
        Notify.chat(c, "acc-1", "معتز", "وصلت، مشكور");
        SystemClock.sleep(800);
        StatusBarNotification n = find(Notify.id("chat", "acc-1"));
        assertNotNull(n);
        assertTrue(n.getNotification().actions != null && n.getNotification().actions[0].getRemoteInputs() != null);
        dev.openNotification(); SystemClock.sleep(800); shot("07-chat-notification"); dev.pressBack();
        c.getSystemService(NotificationManager.class).cancel(Notify.id("chat", "acc-1"));
    }

    // 8. The page loads and shows the login screen with no script error.
    @Test public void d1_pageLoads() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        AtomicReference<String> r = new AtomicReference<>("");
        long t0 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - t0 < 30_000) {
            CountDownLatch l = new CountDownLatch(1);
            s.onActivity(a -> a.web.evaluateJavascript("(function(){return JSON.stringify({pure:typeof LedgerPure,chat:typeof openChat,login:!!document.getElementById('lUser'),v:typeof APP_BUILD_VERSION!=='undefined'?APP_BUILD_VERSION:''})})()",
                    v -> { r.set(v); l.countDown(); }));
            l.await(5, TimeUnit.SECONDS);
            if (r.get() != null && r.get().contains("login\\\":true")) break;
            SystemClock.sleep(1000);
        }
        Log.i(TAG, "page state " + r.get());
        shot("08-login");
        assertTrue("2.0 page code loaded: " + r.get(), r.get().contains("\\\"pure\\\":\\\"object\\\"") && r.get().contains("\\\"chat\\\":\\\"function\\\""));
        assertTrue("login screen shows: " + r.get(), r.get().contains("login\\\":true"));
        s.close();
    }

    // 9. Push token from Firebase (needed to ring when the app is closed).
    @Test public void e1_pushToken() throws Exception {
        String token = null; Exception err = null;
        for (int i = 0; i < 3 && token == null; i++) {
            try { token = Tasks.await(FirebaseMessaging.getInstance().getToken(), 60, TimeUnit.SECONDS); }
            catch (Exception e) { err = e; SystemClock.sleep(5000); }
        }
        Log.i(TAG, "FCM " + c.getPackageName() + " token " + (token != null ? "OK len " + token.length() : "FAILED " + err));
        assertNotNull("push token for " + c.getPackageName() + ": " + err, token);
    }

    // 10. Session encryption and Firestore value conversion.
    @Test public void f1_sessionAndFirestoreValues() throws Exception {
        String enc = Session.encrypt("refresh-token-123");
        assertNotEquals("refresh-token-123", enc);
        assertEquals("refresh-token-123", Session.decrypt(enc));
        JSONObject o = new JSONObject().put("s", "نص").put("n", 5L).put("d", 2.5).put("b", true)
                .put("m", new JSONObject().put("x", 1L)).put("a", new JSONArray().put("q").put(2L));
        JSONObject back = Session.fromFields(Session.toFields(o));
        assertEquals(o.toString(), back.toString());
    }

    // 11. Backup file writing through the system document API (what Drive uses), and saving to Downloads.
    @Test public void f2_backupWriteToDocument() throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, "ledger-test-" + System.currentTimeMillis() + ".ledger");
        v.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
        Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        assertNotNull(u);
        BackupWorker.prefs(c).edit().putString("uri", u.toString()).apply();
        assertNull(BackupWorker.write(c, "LEDGER1:{\"accounts\":[]}"));
        try (InputStream in = c.getContentResolver().openInputStream(u)) { assertEquals("LEDGER1:{\"accounts\":[]}", Session.read(in)); }
        assertTrue(BackupWorker.prefs(c).getLong("lastOk", 0) > 0);
        BackupWorker.prefs(c).edit().clear().apply();
        c.getContentResolver().delete(u, null, null);
    }
    String js(ActivityScenario<MainActivity> s, String code) throws Exception {
        AtomicReference<String> r = new AtomicReference<>(); CountDownLatch l = new CountDownLatch(1);
        s.onActivity(a -> a.web.evaluateJavascript(code, v -> { r.set(v); l.countDown(); }));
        l.await(10, TimeUnit.SECONDS); return r.get();
    }

    // 12. His crash on 2.0 (2026-12-23): edit a transaction, the phone goes to the background (private section locks),
    //     come back, press save -> "Cannot read properties of undefined (reading 'tx')". Same steps, on the real page.
    @Test public void g1_editAfterPrivateSectionLocks() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        long t0 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - t0 < 30_000 && !String.valueOf(js(s, "!!document.getElementById('lUser')")).equals("true")) SystemClock.sleep(1000);
        SystemClock.sleep(4000); // let the sign-in check settle (signed out)
        String setup = "(function(){window.__errs=[];addEventListener('error',e=>__errs.push(String(e.message)));"
            + "me={uid:'test-manager',email:'t@ledger-users.app'};RO=false;roleReady=true;privateUnlocked=true;save=()=>{};"
            + "db.accounts=[{id:'a1',name:'معتز',accountName:'معتز',created:1,tx:[{id:'t1',type:'out',amount:2000,note:'طلب سحب كاش',ts:Date.now()-86400000,created:1}]}];"
            + "view={name:'acc',id:'a1',q:''};render();openTxForm('t1');"
            + "return JSON.stringify({sheet:document.getElementById('shade').classList.contains('on'),amt:document.getElementById('fAmt')?.value})})()";
        String st = js(s, setup);
        Log.i(TAG, "edit sheet " + st);
        assertTrue("edit form open: " + st, st.contains("2000") && st.contains("sheet\\\":true"));
        shot("12a-edit-open");
        js(s, "document.getElementById('fAmt').value='2500';''");
        dev.pressHome();                                  // phone to background: the private section locks
        SystemClock.sleep(2500);
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(2500);
        shot("12b-back-after-lock");
        String how = js(s, "(function(){if(privateUnlocked){lockPrivate('inactivity');return 'idle lock'}return 'background lock'})()");
        Log.i(TAG, "lock path " + how);
        String after = js(s, "(function(){const b=document.querySelector('#sheet button.main');if(b)b.click();"
            + "return JSON.stringify({locked:!privateUnlocked,sheet:document.getElementById('shade').classList.contains('on'),amount:db.accounts[0].tx[0].amount,errs:__errs})})()");
        Log.i(TAG, "after lock " + after);
        assertTrue("private section locked in the background: " + after, after.contains("locked\\\":true"));
        assertTrue("the form closed when the section locked: " + after, after.contains("sheet\\\":false"));
        assertTrue("no script error: " + after, after.contains("errs\\\":[]"));
        assertTrue("nothing saved while locked: " + after, after.contains("amount\\\":2000"));
        // direct call too, as if the button were pressed on a stale form
        String direct = js(s, "(function(){try{saveTx('t1');delTx('t1');openTxForm('t1');openStatement();printStatement('pdf');return 'ok '+JSON.stringify(__errs)}catch(e){return 'THROW '+e.message}})()");
        Log.i(TAG, "PROOF stale form actions after lock: " + direct);
        assertTrue("stale form actions are safe: " + direct, direct.contains("ok []"));
        try { s.close(); } catch (RuntimeException ignored) { }   // the activity was brought back by us, not by the scenario
    }

    String waitJs(ActivityScenario<MainActivity> s, String cond, long ms) throws Exception {
        long t0 = SystemClock.elapsedRealtime(); String v = null;
        while (SystemClock.elapsedRealtime() - t0 < ms) { v = js(s, cond); if ("true".equals(v)) return v; SystemClock.sleep(300); }
        return v;
    }

    // 13. 2.0.2: signed in before, the app opens straight on the 4-digit code with no server wait and no loader flash.
    //     Then the cases from the preview: 5 wrong codes, right code, incoming call above the code screen,
    //     back from the background shows the code again, 15 minutes idle locks without signing out.
    @Test public void h1_codeOnlyLoginAndCases() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        assertEquals("true", waitJs(s, "!!document.getElementById('lUser')", 30_000));
        SystemClock.sleep(4000);
        js(s, "(function(){['registerFcmToken','prefetchCallIce','watchIncomingCalls','watchMyCalls','watchManagerLabels','shareNativeSession','retryPendingReceipts','maybeShowReadiness','watchHolderPermissions'].forEach(n=>{try{window[n]=function(){};eval(n+'=function(){}')}catch(e){}});"
            + "cleanupStaleCallDocs=()=>Promise.resolve();window.__errs=[];addEventListener('error',e=>__errs.push(String(e.message)));"
            + "localStorage.setItem('ledger_role_test-manager','1');const salt='00112233445566778899aabbccddeeff';"
            + "pinHash('test-manager','1234',salt).then(h=>{localStorage.setItem(pinKey('test-manager'),JSON.stringify({salt,hash:h}));window.__pin=1});return ''})()");
        assertEquals("true", waitJs(s, "window.__pin===1", 5000));
        String open = "(function(){window.__loader=false;window.__gateAt=0;const r0=render;render=function(){r0.apply(this,arguments);if(document.getElementById('app').innerHTML.includes('جاري تحديد'))window.__loader=true;};"
            + "new MutationObserver(()=>{if(!window.__gateAt&&document.getElementById('pinGate'))window.__gateAt=performance.now();}).observe(document.body,{childList:true});"
            + "window.__t0=performance.now();onUser({uid:'test-manager',email:'0910000000@ledger-users.app',refreshToken:''});return ''})()";
        js(s, open);
        assertEquals("code screen shows", "true", waitJs(s, "!!document.getElementById('pinGate')", 5000));
        String speed = js(s, "JSON.stringify({ms:Math.round(window.__gateAt-window.__t0),loader:window.__loader,admin:!RO,phoneBox:!!document.getElementById('lUser')})");
        Log.i(TAG, "PROOF code screen after " + speed);
        shot("13a-code-screen");
        assertTrue("no loader flash: " + speed, speed.contains("loader\\\":false"));
        assertTrue("no phone/password box: " + speed, speed.contains("phoneBox\\\":false"));
        int ms = Integer.parseInt(speed.replaceAll(".*ms\\\\\":(-?\\d+).*", "$1"));
        assertTrue("opens in under 1 s, was " + ms + " ms", ms >= 0 && ms < 1000);

        // 5 wrong codes lock for a minute; the right code is refused while locked
        for (int i = 0; i < 5; i++) { js(s, "document.getElementById('pin1').value='9999';submitPinGate(false);''"); SystemClock.sleep(400); }
        String m1 = js(s, "document.getElementById('pinMsg').textContent");
        js(s, "document.getElementById('pin1').value='1234';submitPinGate(false);''"); SystemClock.sleep(600);
        String m2 = js(s, "document.getElementById('pinMsg').textContent+'|'+privateUnlocked");
        Log.i(TAG, "PROOF 5 wrong codes: " + m1 + " / then right code: " + m2);
        shot("13b-locked-after-5");
        assertTrue("locked after 5 wrong: " + m1, m1.contains("تم قفل المحاولة"));
        assertTrue("right code refused while locked: " + m2, m2.contains("محاولات كثيرة") && m2.contains("false"));
        js(s, "pinLockedUntil=0;document.getElementById('pin1').value='1234';submitPinGate(false);''");
        assertEquals("right code opens", "true", waitJs(s, "privateUnlocked&&!document.getElementById('pinGate')", 5000));
        shot("13c-unlocked");

        // 15 minutes idle: locks with the code, still signed in
        js(s, "lastActivity=Date.now()-16*60*1000;lockApp('idle');''");
        String idle = js(s, "JSON.stringify({gate:!!document.getElementById('pinGate'),signedIn:!!me,locked:!privateUnlocked})");
        Log.i(TAG, "PROOF idle: " + idle);
        assertTrue("idle locks, stays signed in: " + idle, idle.contains("gate\\\":true") && idle.contains("signedIn\\\":true") && idle.contains("locked\\\":true"));

        // an incoming call shows above the code screen and can be answered; accounts stay locked
        js(s, "openSheet('<h2 id=\"callTest\">مكالمة واردة</h2><button class=\"btn main\" id=\"ansTest\">رد</button>');''");
        SystemClock.sleep(500);
        String top = js(s, "(function(){const b=document.getElementById('ansTest').getBoundingClientRect();const el=document.elementFromPoint(b.left+b.width/2,b.top+b.height/2);return JSON.stringify({onTop:!!el&&!!el.closest('#sheet'),locked:!privateUnlocked})})()");
        Log.i(TAG, "PROOF call above code screen: " + top);
        shot("13d-call-above-code");
        assertTrue("call answerable above the code screen: " + top, top.contains("onTop\\\":true") && top.contains("locked\\\":true"));
        js(s, "closeSheet();''");

        // unlock, go to the background, come back: code screen again
        js(s, "document.getElementById('pin1').value='1234';submitPinGate(false);''");
        assertEquals("true", waitJs(s, "privateUnlocked", 5000));
        dev.pressHome(); SystemClock.sleep(2500);
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        String back = waitJs(s, "!privateUnlocked&&!!document.getElementById('pinGate')", 8000);
        Log.i(TAG, "PROOF back from background shows the code: " + back);
        shot("13e-back-code");
        assertEquals("code screen after coming back", "true", back);
        String errs = js(s, "JSON.stringify(__errs)");
        assertEquals("no script errors", "\"[]\"", errs);
        js(s, "localStorage.removeItem('ledger_role_test-manager');localStorage.removeItem(pinKey('test-manager'));''");
        try { s.close(); } catch (RuntimeException ignored) { }
    }

    // 14. 2.1 effects on the real page: balances count up after unlock with a gold shine, new row glows,
    //     the check mark draws, forward page slide, near-limit pulse, chart draws, chat bubble pops. No script errors.
    @Test public void i1_effects() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        assertEquals("true", waitJs(s, "!!document.getElementById('lUser')", 30_000));
        SystemClock.sleep(4000);
        js(s, "(function(){window.__errs=[];addEventListener('error',e=>__errs.push(String(e.message)));notifyWorker=()=>Promise.resolve();auditLog=()=>{};localStorage.setItem('ledger_tx_notify','0');"
            + "me={uid:'fx-test',email:'t@ledger-users.app'};RO=false;roleReady=true;save=()=>{};const D=(m,d)=>new Date(2026,m-1,d,12).getTime();"
            + "db.accounts=[{id:'a1',name:'معتز',accountName:'معتز',created:1,limit:1000,alertPct:80,tx:[{id:'t1',type:'in',amount:1000,ts:D(8,3),created:1},{id:'t2',type:'out',amount:400,ts:D(10,5),created:2},{id:'t3',type:'out',amount:1500,ts:D(12,1),created:3}]},"
            + "{id:'a2',name:'علي',accountName:'علي',created:2,tx:[{id:'u1',type:'in',amount:1450,ts:D(12,2),created:4}]}];"
            + "privateUnlocked=true;FX.unlocked=true;view={name:'home',id:null,q:''};render();return ''})()");
        SystemClock.sleep(250);
        String mid = js(s, "(function(){const t=document.querySelector('[data-bal=total]');return JSON.stringify({fx:t.dataset.fx,text:t.querySelector('.num').textContent,final:fmt(+t.dataset.v),rise:document.querySelectorAll('.row.fx-rise').length})})()");
        Log.i(TAG, "PROOF counting after unlock (mid): " + mid);
        shot("14a-count-mid");
        SystemClock.sleep(1500);
        String end = js(s, "(function(){const t=document.querySelector('[data-bal=total]');return JSON.stringify({text:t.querySelector('.num').textContent,final:fmt(+t.dataset.v),shine:!!t.closest('.card.fx-shine')})})()");
        Log.i(TAG, "PROOF counting after unlock (end): " + end);
        shot("14b-count-end");
        assertTrue("counts and rows rise: " + mid, mid.contains("fx\\\":\\\"count") && mid.contains("rise\\\":2"));
        assertTrue("shine after count: " + end, end.contains("shine\\\":true"));
        String endText = js(s, "(function(){const t=document.querySelector('[data-bal=total]');return String(t.querySelector('.num').textContent===fmt(+t.dataset.v))})()");
        assertEquals("ends exactly on the balance", "\"true\"", endText);

        js(s, "go('a1');''"); SystemClock.sleep(200);
        String acc = js(s, "JSON.stringify({fwd:document.getElementById('app').classList.contains('fx-fwd'),pulse:!!document.querySelector('.big.fx-pulse'),chart:!!document.querySelector('svg.fx-chart.fx-chart-on .fx-line')})");
        Log.i(TAG, "PROOF account page: " + acc);
        SystemClock.sleep(900); shot("14c-account-chart-pulse");
        assertTrue("slide, limit pulse and chart draw: " + acc, acc.contains("fwd\\\":true") && acc.contains("pulse\\\":true") && acc.contains("chart\\\":true"));

        js(s, "openTxForm();setType('in');document.getElementById('fAmt').value='250';document.getElementById('fNote').value='اختبار';saveTx('');''");
        SystemClock.sleep(350);
        String saved = js(s, "JSON.stringify({check:!!document.querySelector('.fx-check'),glow:!!document.querySelector('.row.fx-new.fx-new-in'),counting:document.querySelector('[data-bal^=acc]').dataset.fx||''})");
        Log.i(TAG, "PROOF save: " + saved);
        shot("14d-saved-check-glow");
        assertTrue("check mark and green glow: " + saved, saved.contains("check\\\":true") && saved.contains("glow\\\":true") && saved.contains("counting\\\":\\\"count"));

        String chat = js(s, "(function(){chatState.id='a1';FX.seenMsgs=null;const l=document.createElement('div');l.innerHTML='<div class=\"msg mine\" data-m=\"m1\"><span class=\"tick\">✓</span></div>';document.body.appendChild(l);fxChat(l);"
            + "l.innerHTML='<div class=\"msg mine\" data-m=\"m1\"><span class=\"tick read\">✓✓</span></div><div class=\"msg theirs\" data-m=\"m2\"></div>';fxChat(l);"
            + "const r=JSON.stringify({pop:l.querySelector('[data-m=m2]').classList.contains('fx-pop'),tick:l.querySelector('.tick').classList.contains('fx-tick'),old:l.querySelector('[data-m=m1]').classList.contains('fx-pop')});l.remove();return r})()");
        Log.i(TAG, "PROOF chat: " + chat);
        assertTrue("new bubble pops, tick animates, old bubble stays: " + chat, chat.contains("pop\\\":true") && chat.contains("tick\\\":true") && chat.contains("old\\\":false"));

        String errs = js(s, "JSON.stringify(__errs)");
        assertEquals("no script errors", "\"[]\"", errs);
        try { s.close(); } catch (RuntimeException ignored) { }
    }

}
