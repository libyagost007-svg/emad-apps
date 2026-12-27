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
        if (signinArg() == null) Session.clearAll(c);              // no saved sign-in left over from another test
    }

    static String signinArg() { return InstrumentationRegistry.getArguments().getString("signin"); }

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
            + "locked=false;me={uid:'test-manager',email:'t@ledger-users.app'};RO=false;roleReady=true;privateUnlocked=true;save=()=>{};"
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

    String STUBS = "(function(){['registerFcmToken','prefetchCallIce','watchIncomingCalls','watchMyCalls','watchManagerLabels','shareNativeSession','retryPendingReceipts','maybeShowReadiness','watchHolderPermissions','notifyWorker','auditLog'].forEach(n=>{try{eval(n+'=function(){return Promise.resolve()}')}catch(e){}});"
        + "cleanupStaleCallDocs=()=>Promise.resolve();save=()=>{};if(!window.__errs){window.__errs=[];addEventListener('error',e=>__errs.push(String(e.message)));}return ''})()";

    ActivityScenario<MainActivity> openPage() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        assertEquals("true", waitJs(s, "typeof __bootLog!=='undefined'&&!!document.getElementById('app').innerHTML", 30_000));
        return s;
    }

    // 13. 2.1 opening: cold start with a saved sign-in shows the app's own frame (never the login card),
    //     upgrade from 2.0.2 lands on the main screen with no code, the private section asks its own code only from its tab,
    //     5 wrong codes lock it, an incoming call shows above the code, background locks only the private section.
    @Test public void h1_openWithoutCode() throws Exception {
        ActivityScenario<MainActivity> s = openPage();
        assertEquals("first page settled (signed out)", "true", waitJs(s, "fb.ready&&__bootLog.includes('login')", 30_000));
        SystemClock.sleep(1500);
        js(s, "localStorage.setItem('ledger_last_uid','cold-test');''");
        assertEquals("true", waitJs(s, "localStorage.getItem('ledger_last_uid')==='cold-test'", 3000));
        try { s.close(); } catch (RuntimeException ignored) { }
        s = openPage();                                       // cold start, like opening the app from the icon
        String boot = js(s, "JSON.stringify(__bootLog)");
        Log.i(TAG, "PROOF cold start screens in order: " + boot);
        shot("13a-cold-start");
        assertTrue("first screen is the app frame, not the login card: " + boot, boot.startsWith("\"[\\\"boot\\\""));
        SystemClock.sleep(5000);                              // no real sign-in on the test phone: Firebase answers "signed out"
        String after = js(s, "JSON.stringify({log:__bootLog,last:localStorage.getItem('ledger_last_uid')})");
        Log.i(TAG, "cold start without a sign-in: " + after);
        assertTrue("with no saved sign-in the login card shows after: " + after, after.contains("login") && after.contains("last\\\":null"));

        js(s, STUBS);
        js(s, "(function(){localStorage.setItem('ledger_role_test-manager','1');const salt='00112233445566778899aabbccddeeff';pinHash('test-manager','1234',salt).then(h=>{localStorage.setItem(pinKey('test-manager'),JSON.stringify({salt,hash:h}));window.__pin=1});return ''})()");
        assertEquals("true", waitJs(s, "window.__pin===1", 5000));
        js(s, "(function(){window.__t0=performance.now();onUser({uid:'test-manager',email:'0910000000@ledger-users.app',refreshToken:''});window.__t1=performance.now();return ''})()");
        SystemClock.sleep(800);
        assertEquals("2.1.4: a fresh opening asks the password first, nothing behind it", "true", js(s, "locked&&!!document.getElementById('lockScreen')&&!document.getElementById('app').innerHTML.includes('جهات الاتصال')"));
        assertTrue(Session.setPin(c, "2580")); js(s, "unlockApp();''"); SystemClock.sleep(800);      // opened with his digits
        String open = js(s, "JSON.stringify({gate:!!document.getElementById('pinGate'),calls:document.getElementById('app').innerHTML.includes('جهات الاتصال'),login:!!document.getElementById('lUser'),locked:!privateUnlocked,pub:document.getElementById('app').innerHTML.includes('الحسابات'),timer:sessionTimer,last:localStorage.getItem('ledger_last_uid')})");
        Log.i(TAG, "PROOF open after 2.0.2 state: " + open);
        shot("13b-main-screen-no-code");
        assertTrue("opens on the main screen with no code: " + open, open.contains("gate\\\":false") && open.contains("calls\\\":true") && open.contains("login\\\":false"));
        assertTrue("public accounts tab, no idle timer, sign-in remembered: " + open, open.contains("pub\\\":true") && open.contains("timer\\\":null") && open.contains("last\\\":\\\"test-manager"));

        js(s, "openPrivateSection();''");
        assertEquals("private tab asks its code", "true", waitJs(s, "!!document.getElementById('pinGate')", 3000));
        shot("13c-private-code");
        for (int i = 0; i < 5; i++) { js(s, "document.getElementById('pin1').value='9999';submitPinGate(false);''"); SystemClock.sleep(400); }
        String m1 = js(s, "document.getElementById('pinMsg').textContent");
        js(s, "document.getElementById('pin1').value='1234';submitPinGate(false);''"); SystemClock.sleep(600);
        String m2 = js(s, "document.getElementById('pinMsg').textContent+'|'+privateUnlocked");
        Log.i(TAG, "PROOF private code, 5 wrong: " + m1 + " / then right: " + m2);
        assertTrue("locked after 5 wrong: " + m1, m1.contains("تم قفل المحاولة"));
        assertTrue("right code refused while locked: " + m2, m2.contains("محاولات كثيرة") && m2.contains("false"));

        js(s, "openSheet('<h2>مكالمة واردة</h2><button class=\"btn main\" id=\"ansTest\">رد</button>');''"); SystemClock.sleep(400);
        String top = js(s, "(function(){const b=document.getElementById('ansTest').getBoundingClientRect();const el=document.elementFromPoint(b.left+b.width/2,b.top+b.height/2);return String(!!el&&!!el.closest('#sheet'))})()");
        assertEquals("incoming call above the private code", "\"true\"", top);
        js(s, "closeSheet();pinLockedUntil=0;document.getElementById('pin1').value='1234';submitPinGate(false);''");
        assertEquals("right code opens the private section", "true", waitJs(s, "privateUnlocked&&!document.getElementById('pinGate')", 5000));
        shot("13d-private-open");

        dev.pressHome(); SystemClock.sleep(2500);
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(2500);
        String back = js(s, "JSON.stringify({gate:!!document.getElementById('pinGate'),locked:!privateUnlocked,calls:document.getElementById('app').innerHTML.includes('جهات الاتصال')})");
        Log.i(TAG, "PROOF back from background: " + back);
        shot("13e-back-no-code");
        assertTrue("private section locked, no code screen, main screen: " + back, back.contains("gate\\\":false") && back.contains("locked\\\":true") && back.contains("calls\\\":true"));
        assertEquals("no script errors", "\"[]\"", js(s, "JSON.stringify(__errs)"));
        js(s, "localStorage.removeItem('ledger_role_test-manager');localStorage.removeItem(pinKey('test-manager'));localStorage.removeItem('ledger_last_uid');''");
        try { s.close(); } catch (RuntimeException ignored) { }
    }

    // 15. 2.1 public / private accounts: new account choice, public list and account open with no code,
    //     moving out of the private section needs it unlocked, moving in is free.
    @Test public void j1_publicAndPrivateAccounts() throws Exception {
        ActivityScenario<MainActivity> s = openPage();
        SystemClock.sleep(4000);
        js(s, STUBS);
        js(s, "(function(){locked=false;me={uid:'scope-test',admin:true,email:'t@ledger-users.app'};RO=false;roleReady=true;privateUnlocked=false;"
            + "db.accounts=[{id:'p1',name:'خاص قديم',accountName:'خاص قديم',created:1,tx:[{id:'x1',type:'in',amount:700,ts:Date.now()-5e6,created:1}]},{id:'g1',name:'عام',accountName:'عام',scope:'public',created:2,tx:[{id:'y1',type:'in',amount:300,ts:Date.now()-4e6,created:2}]}];"
            + "goPublic();return ''})()");
        SystemClock.sleep(400);
        String pub = js(s, "JSON.stringify({gate:!!document.getElementById('pinGate'),html:document.getElementById('list').textContent,total:document.querySelector('[data-bal=total]').dataset.v})");
        Log.i(TAG, "PROOF public list while locked: " + pub);
        shot("15a-public-list");
        assertTrue("public list shows only the public account with no code: " + pub, pub.contains("gate\\\":false") && pub.contains("عام") && !pub.contains("خاص قديم") && pub.contains("total\\\":\\\"300"));
        js(s, "go('g1');''"); SystemClock.sleep(300);
        String accp = js(s, "JSON.stringify({open:!!document.querySelector('[data-bal=\"acc:g1\"]'),gate:!!document.getElementById('pinGate')})");
        assertTrue("public account opens with no code: " + accp, accp.contains("open\\\":true") && accp.contains("gate\\\":false"));
        js(s, "privateUnlocked=true;lockPrivate('background');''");
        assertEquals("lock keeps the public account open", "true", js(s, "String(!!document.querySelector('[data-bal=\"acc:g1\"]'))").replace("\"", ""));

        js(s, "goPublic();openAccountForm();''"); SystemClock.sleep(300);
        String def = js(s, "document.getElementById('fScope').dataset.v");
        js(s, "document.getElementById('fName').value='حساب جديد';saveAccount('');''"); SystemClock.sleep(300);
        String added = js(s, "JSON.stringify({scope:db.accounts.find(a=>a.name==='حساب جديد')?.scope,inList:document.getElementById('list').textContent.includes('حساب جديد')})");
        Log.i(TAG, "PROOF new account default " + def + " -> " + added);
        shot("15b-new-public");
        assertEquals("new account from the public list defaults to public", "\"public\"", def);
        assertTrue("saved as public and listed: " + added, added.contains("scope\\\":\\\"public") && added.contains("inList\\\":true"));

        js(s, "openAccountForm('p1');setScope('public');saveAccount('p1');''"); SystemClock.sleep(300);
        String blocked = js(s, "String(db.accounts.find(a=>a.id==='p1').scope||'private')");
        assertEquals("cannot take an account out of the private section while it is locked", "\"private\"", blocked);
        js(s, "closeSheet();privateUnlocked=true;openAccountForm('p1');setScope('public');saveAccount('p1');''"); SystemClock.sleep(300);
        String moved = js(s, "String(db.accounts.find(a=>a.id==='p1').scope)");
        js(s, "openAccountForm('g1');setScope('private');saveAccount('g1');''"); SystemClock.sleep(300);
        String movedIn = js(s, "String(db.accounts.find(a=>a.id==='g1').scope)");
        Log.i(TAG, "PROOF move: blocked while locked=" + blocked + ", out when open=" + moved + ", into private=" + movedIn);
        assertEquals("moves out when the section is open", "\"public\"", moved);
        assertEquals("moves into the private section", "\"private\"", movedIn);
        assertEquals("no script errors", "\"[]\"", js(s, "JSON.stringify(__errs)"));
        try { s.close(); } catch (RuntimeException ignored) { }
    }

    // 14. 2.1 effects on the real page: balances count up after unlock with a gold shine, new row glows,
    //     the check mark draws, forward page slide, near-limit pulse, chart draws, chat bubble pops. No script errors.
    @Test public void i1_effects() throws Exception {
        // The test phone runs with animations off, which the page reads as «reduced motion»: effects must stay off there.
        ActivityScenario<MainActivity> r = openPage();
        String reduced = js(r, "String(fxOff())");
        Log.i(TAG, "PROOF reduced motion honoured (animations off on the phone): fxOff=" + reduced);
        assertEquals("effects off when the phone turns motion off", "\"true\"", reduced);
        try { r.close(); } catch (RuntimeException ignored) { }
        i1Body();   // the rest runs the effects as on a phone with motion on (CSS stays off here, the logic is checked)
    }

    void i1Body() throws Exception {
        ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class);
        assertEquals("true", waitJs(s, "!!document.getElementById('lUser')", 30_000));
        SystemClock.sleep(4000);
        js(s, "(function(){fxOff=function(){return false};window.__errs=[];addEventListener('error',e=>__errs.push(String(e.message)));notifyWorker=()=>Promise.resolve();auditLog=()=>{};localStorage.setItem('ledger_tx_notify','0');"
            + "locked=false;me={uid:'fx-test',email:'t@ledger-users.app'};RO=false;roleReady=true;save=()=>{};const D=(m,d)=>new Date(2026,m-1,d,12).getTime();"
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

    void airplane(boolean on) throws Exception {
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("cmd connectivity airplane-mode " + (on ? "enable" : "disable")).close();
        SystemClock.sleep(on ? 2500 : 6000);
    }

    // 16. 2.1.1: the repeated sign-in. A phone that is signed in (Firebase's saved sign-in, written the way Firebase writes it)
    //     opens the app with no network or a bad network: it must land on the main screen and never show the login card.
    @Test public void k1_savedSignInSurvivesNoNetwork() throws Exception {
        ActivityScenario<MainActivity> s = openPage();
        assertEquals("Firebase ready online", "true", waitJs(s, "!!fb.ready&&__bootLog.includes('login')", 60_000));
        String put = "(function(){const key='firebase:authUser:'+FIREBASE_CONFIG.apiKey+':[DEFAULT]';"
            + "const user={uid:'saved-user',email:'0910000000@'+USER_DOMAIN,emailVerified:false,isAnonymous:false,"
            + "providerData:[{providerId:'password',uid:'0910000000@'+USER_DOMAIN,email:'0910000000@'+USER_DOMAIN,displayName:null,photoURL:null,phoneNumber:null}],"
            + "stsTokenManager:{refreshToken:'r',accessToken:'a.b.c',expirationTime:Date.now()+3600e3},createdAt:'1',lastLoginAt:'1',apiKey:FIREBASE_CONFIG.apiKey,appName:'[DEFAULT]'};"
            + "const rq=indexedDB.open('firebaseLocalStorageDb');rq.onsuccess=()=>{const db=rq.result;const tx=db.transaction('firebaseLocalStorage','readwrite');tx.objectStore('firebaseLocalStorage').put({fbase_key:key,value:user});tx.oncomplete=()=>{window.__saved=1;db.close();};};rq.onerror=()=>{window.__saved=-1};"
            + "localStorage.setItem('ledger_last_uid','saved-user');localStorage.setItem('ledger_role_saved-user','1');return ''})()";
        js(s, put);
        assertEquals("saved sign-in written", "true", waitJs(s, "window.__saved===1", 5000));
        try { s.close(); } catch (RuntimeException ignored) { }
        airplane(true);
        String result;
        try {
            s = openPage();
            SystemClock.sleep(15_000);                         // longer than the 8 s fallback of 2.1
            result = js(s, "JSON.stringify({log:__bootLog,ready:!!fb.ready,me:me&&me.uid,card:!!document.getElementById('lUser'),msg:(document.getElementById('lMsg')||{}).textContent||''})");
            Log.i(TAG, "PROOF offline cold start with a saved sign-in: " + result);
            shot("16a-offline-saved-sign-in");
        } finally { airplane(false); }
        try { s.close(); } catch (RuntimeException ignored) { }
        js(openPage(), "localStorage.removeItem('ledger_last_uid');localStorage.removeItem('ledger_role_saved-user');indexedDB.deleteDatabase('firebaseLocalStorageDb');Android.clearSession();''");
        assertTrue("never shows the login card while signed in: " + result, !result.contains("login") && result.contains("card\\\":false"));
        assertTrue("signed in from the saved sign-in with no network: " + result, result.contains("me\\\":\\\"saved-user"));
    }

    // 17. 2.1.1 proof: a signed-in phone on a very weak network (ci/device.sh slows the emulator's network to 1 kbit/s for this
    //     test only). Firebase checks the saved sign-in online before it answers; the app must keep its own frame and never
    //     show the login card while that check runs. Runs only when ci/device.sh passes -e throttled true.
    @Test public void k2_savedSignInOnWeakNetwork() throws Exception {
        org.junit.Assume.assumeTrue("only in the slow-network pass", "true".equals(InstrumentationRegistry.getArguments().getString("throttled")));
        ActivityScenario<MainActivity> s = openPage();
        String put = "(function(){const key='firebase:authUser:'+FIREBASE_CONFIG.apiKey+':[DEFAULT]';"
            + "const user={uid:'weak-user',email:'0910000000@'+USER_DOMAIN,emailVerified:false,isAnonymous:false,"
            + "providerData:[{providerId:'password',uid:'0910000000@'+USER_DOMAIN,email:'0910000000@'+USER_DOMAIN,displayName:null,photoURL:null,phoneNumber:null}],"
            + "stsTokenManager:{refreshToken:'r',accessToken:'a.b.c',expirationTime:Date.now()+3600e3},createdAt:'1',lastLoginAt:'1',apiKey:FIREBASE_CONFIG.apiKey,appName:'[DEFAULT]'};"
            + "const rq=indexedDB.open('firebaseLocalStorageDb',1);rq.onupgradeneeded=()=>{const d=rq.result;if(!d.objectStoreNames.contains('firebaseLocalStorage'))d.createObjectStore('firebaseLocalStorage',{keyPath:'fbase_key'});};"
            + "rq.onsuccess=()=>{const db=rq.result;const tx=db.transaction('firebaseLocalStorage','readwrite');tx.objectStore('firebaseLocalStorage').put({fbase_key:key,value:user});tx.oncomplete=()=>{window.__saved=1;db.close();};};rq.onerror=()=>{window.__saved=-1};"
            + "localStorage.setItem('ledger_last_uid','weak-user');localStorage.setItem('ledger_role_weak-user','1');return ''})()";
        js(s, put);
        assertEquals("saved sign-in written", "true", waitJs(s, "window.__saved===1", 10_000));
        try { s.close(); } catch (RuntimeException ignored) { }
        s = openPage();
        SystemClock.sleep(15_000);
        String r = js(s, "JSON.stringify({version:APP_BUILD_VERSION,log:__bootLog,ready:!!fb.ready,me:me&&me.uid,card:!!document.getElementById('lUser'),msg:((document.getElementById('lMsg')||document.getElementById('bootMsg')||{}).textContent)||''})");
        Log.i(TAG, "PROOF weak network, saved sign-in, 15 s after opening: " + r);
        shot("17-weak-network-" + (r.contains("2.1.1") ? "new" : "old"));
        try { s.close(); } catch (RuntimeException ignored) { }
        assertTrue("no login card while the saved sign-in is being checked: " + r, r.contains("card\\\":false") && !r.contains("\\\"login\\\""));
    }

    String diagCase(String setupJs) throws Exception {
        ActivityScenario<MainActivity> s = openPage();
        assertEquals("true", waitJs(s, "!!fb.ready", 60_000));
        waitJs(s, "/السبب: /.test(diagFull())&&!/CHECKING/.test(diagFull())", 45_000);
        js(s, "(function(){window.__setup=0;" + setupJs + "if(!window.__async)window.__setup=1;return ''})()");
        assertEquals("setup done", "true", waitJs(s, "window.__setup===1", 15_000));
        SystemClock.sleep(300);
        try { s.close(); } catch (RuntimeException ignored) { }
        s = openPage();
        String ok = waitJs(s, "/السبب: /.test(diagFull())&&!/CHECKING/.test(diagFull())", 45_000);
        String line = js(s, "diagFull()");
        try { s.close(); } catch (RuntimeException ignored) { }
        Log.i(TAG, "PROOF reason line: " + line);
        assertEquals("reason line shows: " + line, "true", ok);
        return line;
    }
    static final String KEEPDB = "window.__async=0;Android.clearSession();localStorage.removeItem('ledger_diag');localStorage.removeItem('ledger_last_uid');";
    static final String CLEAN = "window.__async=0;Android.clearSession();localStorage.removeItem('ledger_diag');localStorage.removeItem('ledger_last_uid');try{indexedDB.deleteDatabase('firebaseLocalStorageDb')}catch(e){};";

    // 18. 2.1.2 reason line on the login card: each case shows its own code, with version and copy, no personal data,
    //     and the last reason stays after a restart.
    @Test public void l1_signInReasonLine() throws Exception {
        String now = "Date.now()";
        String first = diagCase(CLEAN);
        assertTrue(first, first.contains("FIRST_SIGNIN") && first.contains(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName) && first.contains("النسخة"));
        String notSaved = diagCase(CLEAN + "localStorage.setItem('ledger_diag',JSON.stringify({lastSignInAt:" + now + "-300000,savedAfterLogin:false,origin:location.origin}));");
        assertTrue(notSaved, notSaved.contains("NOT_SAVED") && notSaved.contains("5 دقائق"));
        String gone = diagCase(CLEAN + "localStorage.setItem('ledger_diag',JSON.stringify({lastSignInAt:" + now + "-120000,savedAfterLogin:true,origin:location.origin}));");
        assertTrue(gone, gone.contains("GONE_BEFORE_START"));
        String logout = diagCase(CLEAN + "localStorage.setItem('ledger_diag',JSON.stringify({lastSignInAt:" + now + "-600000,logoutAt:" + now + "-60000,savedAfterLogin:true,origin:location.origin}));");
        assertTrue(logout, logout.contains("LOGOUT_BUTTON"));
        String origin = diagCase(CLEAN + "localStorage.setItem('ledger_diag',JSON.stringify({lastSignInAt:" + now + "-60000,savedAfterLogin:true,origin:'https://other.example'}));");
        assertTrue(origin, origin.contains("ORIGIN_CHANGED"));
        String rejected = diagCase(KEEPDB + "localStorage.setItem('ledger_diag',JSON.stringify({lastSignInAt:" + now + "-60000,savedAfterLogin:true,origin:location.origin}));"
            + "const key='firebase:authUser:'+FIREBASE_CONFIG.apiKey+':[DEFAULT]';const user={uid:'diag-user',email:'0910000000@'+USER_DOMAIN,emailVerified:false,isAnonymous:false,providerData:[],"
            + "stsTokenManager:{refreshToken:'r',accessToken:'a.b.c',expirationTime:Date.now()-1000},createdAt:'1',lastLoginAt:'1',apiKey:FIREBASE_CONFIG.apiKey,appName:'[DEFAULT]'};"
            + "window.__async=1;firebase.app().delete().then(()=>{"     // stop Firebase in this page so it does not pick the record up before the restart
            + "const rq=indexedDB.open('firebaseLocalStorageDb');rq.onerror=()=>{window.__setup=-1};"
            + "rq.onsuccess=()=>{const db=rq.result;const tx=db.transaction('firebaseLocalStorage','readwrite');const st=tx.objectStore('firebaseLocalStorage');st.clear();st.put({fbase_key:key,value:user});tx.oncomplete=()=>{db.close();window.__setup=1;};};});");
        assertTrue("Google's own code for a refused saved sign-in: " + rejected, rejected.contains("REFRESH_INVALID_REFRESH_TOKEN") && rejected.contains("رفض Google"));
        // restart: the reason stays
        ActivityScenario<MainActivity> s = openPage();
        waitJs(s, "/السبب: /.test(diagFull())&&!/CHECKING/.test(diagFull())", 45_000);
        String again = js(s, "diagFull()"), shown = js(s, "(document.getElementById('diagLine')||{}).textContent||''");
        assertTrue("one plain sentence on the screen, no code: " + shown, shown.contains("رفض Google") && !shown.contains("REFRESH") && !shown.contains("2.1"));
        Log.i(TAG, "PROOF reason after restart: " + again);
        shot("18-reason-line");
        assertTrue("last reason stays after restart: " + again, again.contains("REFRESH_INVALID_REFRESH_TOKEN"));
        for (String l : new String[]{first, notSaved, gone, logout, origin, rejected, again})
            assertTrue("no personal data in the line: " + l, !l.contains("0910000000") && !l.contains("diag-user") && !l.contains("a.b.c"));
        js(s, CLEAN + "''");
        try { s.close(); } catch (RuntimeException ignored) { }
    }

    // 19. 2.1.3: the phone's own copy of the sign-in is encrypted, survives, and the logout button erases it.
    @Test public void m0_phoneCopyOfSignIn() throws Exception {
        assertFalse(Session.hasLogin(c));
        Session.save(c, new JSONObject().put("refreshToken", "rt-secret").put("uid", "u1").put("apiKey", "k").put("projectId", "p").put("admin", true).put("name", "n")
                .put("record", new JSONObject().put("uid", "u1").put("email", "0912223333@ledger-users.app")));
        Session.saveLogin(c, "0912223333@ledger-users.app", "482913");
        JSONObject o = new JSONObject(Session.login(c));
        assertEquals("rt-secret", o.getString("refreshToken")); assertEquals("482913", o.getString("pass")); assertEquals("u1", o.getJSONObject("record").getString("uid"));
        String file = new String(java.nio.file.Files.readAllBytes(new File(c.getDataDir(), "shared_prefs/ledger_session.xml").toPath()), "UTF-8");
        assertTrue("nothing readable on disk", !file.contains("rt-secret") && !file.contains("482913") && !file.contains("0912223333"));
        Session.forgetPassword(c); assertFalse(new JSONObject(Session.login(c)).has("pass")); assertTrue(Session.hasLogin(c));
        Session.forgetLogin(c); assertFalse(Session.hasLogin(c));
        assertEquals("the number stays", "0912223333@ledger-users.app", Session.lockInfo(c).getString("number"));
        Session.saveLogin(c, "0912223333@ledger-users.app", "482913");
        assertTrue(Session.checkPassword(c, "482913")); assertFalse(Session.checkPassword(c, "482914")); assertFalse(Session.checkPassword(c, "")); assertFalse(Session.checkPassword(c, null));
        assertTrue(Session.lockInfo(c).getBoolean("digits"));
        Session.clear(c);                                          // the logout button
        assertFalse("logout erases the sign-in and the password", Session.hasLogin(c) || Session.checkPassword(c, "482913") || Session.lockInfo(c).getBoolean("hasPass"));
        assertEquals("only the number stays after logout", "0912223333@ledger-users.app", Session.lockInfo(c).getString("number"));
        // signing in with another number: the old password does not stay with the new number
        Session.saveLogin(c, "0912223333@ledger-users.app", "482913");
        Session.save(c, new JSONObject().put("refreshToken", "rt2").put("uid", "u2").put("record", new JSONObject().put("uid", "u2").put("email", "0914445555@ledger-users.app")));
        assertEquals("0914445555@ledger-users.app", Session.lockInfo(c).getString("number")); assertFalse(Session.checkPassword(c, "482913"));
        Session.clearAll(c);
        Log.i(TAG, "PROOF phone copy is encrypted; logout keeps only the number");
    }

    // 19b. 2.1.5: the 4-digit code, on the phone's real keystore.
    @Test public void m0_fourDigits() throws Exception {
        String u = "0912223333@ledger-users.app"; Session.clearAll(c);
        assertFalse(Session.lockInfo(c).getBoolean("pin")); assertFalse(Session.pinUnlock(c, "2580").getBoolean("ok"));
        for (String bad : new String[]{null, "", "123", "12345", "12a4", " 123"}) assertFalse("only four digits: " + bad, Session.setPin(c, bad));
        Session.saveLogin(c, u, "482913"); assertTrue(Session.setPin(c, "2580"));
        JSONObject i = Session.lockInfo(c); assertTrue(i.getBoolean("pin") && i.getBoolean("pinSet") && !i.getBoolean("pinBlocked"));
        JSONObject ok = Session.pinUnlock(c, "2580"); assertTrue(ok.getBoolean("ok")); assertFalse("no password handed out while the sign-in is there", ok.has("pass"));
        // signed out: the open sign-in is gone; the password comes out only with the right digits
        Session.clear(c); assertFalse(Session.hasLogin(c)); assertFalse(new JSONObject(Session.login(c)).has("pass")); assertTrue(Session.lockInfo(c).getBoolean("pin"));
        String file = new String(java.nio.file.Files.readAllBytes(new File(c.getDataDir(), "shared_prefs/ledger_session.xml").toPath()), "UTF-8");
        assertTrue("nothing readable on disk", !file.contains("2580") && !file.contains("482913") && !file.contains("0912223333"));
        JSONObject no = Session.pinUnlock(c, "2581"); assertFalse(no.getBoolean("ok")); assertEquals(4, no.getInt("left")); assertFalse(no.has("pass"));
        ok = Session.pinUnlock(c, "2580"); assertEquals("482913", ok.getString("pass")); assertEquals(u, ok.getString("user"));
        // a password changed after the right digits is locked again under them
        Session.saveLogin(c, u, "654321"); Session.clear(c); assertEquals("654321", Session.pinUnlock(c, "2580").getString("pass"));
        // Google refused the kept password: it is erased, the digits stay for the new one
        Session.forgetPassword(c); assertFalse(Session.lockInfo(c).getBoolean("pin")); assertTrue(Session.lockInfo(c).getBoolean("pinSet"));
        Session.saveLogin(c, u, "777777"); assertTrue(Session.lockInfo(c).getBoolean("pin")); assertTrue(Session.pinUnlock(c, "2580").getBoolean("ok"));
        // five wrong: written down before each check, then code and password are erased
        Session.clear(c);
        for (int k = 1; k <= 5; k++) { no = Session.pinUnlock(c, "000" + k); assertFalse(no.getBoolean("ok")); assertEquals(5 - k, no.getInt("left"));
            if (k < 5) assertEquals("the try is on the disk", k, Session.prefs(c).getInt("pf", -1)); }
        i = Session.lockInfo(c); assertTrue(i.getBoolean("pinBlocked") && !i.getBoolean("pin") && !i.getBoolean("pinSet"));
        assertFalse("the right digits no longer open", Session.pinUnlock(c, "2580").getBoolean("ok")); assertFalse(Session.prefs(c).contains("pw"));
        Session.clear(c); assertTrue("still blocked after another sign-out", Session.lockInfo(c).getBoolean("pinBlocked"));
        Session.saveLogin(c, u, "777777"); assertTrue(Session.setPin(c, "7391")); assertFalse(Session.lockInfo(c).getBoolean("pinBlocked"));
        // another account: the first one's code and password do not stay
        Session.saveLogin(c, "0914445555@ledger-users.app", "111222"); assertFalse(Session.lockInfo(c).getBoolean("pinSet")); assertFalse(Session.pinUnlock(c, "7391").getBoolean("ok"));
        Session.clearAll(c); assertTrue("removing the account leaves nothing", Session.prefs(c).getAll().isEmpty());
        Log.i(TAG, "PROOF four digits: keystore, counted on disk, erased at five, one account");
    }

    // 20. 2.1.3 proof with a real sign-in: the app's own Firebase against a real Firebase Auth server on the build machine.
    //     ci/device.sh runs these one at a time, each in a new process, and between them kills the app, deletes the page's
    //     storage, or cancels the sign-in on the server. Only Google's sign-in addresses are pointed at that server.
    static final String TO_TEST_SERVER = "(()=>{const f=window.fetch;window.fetch=function(u,o){const s=String(u&&u.url||u);"
            + "if(/^https:\\/\\/(identitytoolkit|securetoken)\\.googleapis\\.com\\//.test(s)){return f.call(window,'http://127.0.0.1:9099/'+s.slice(8),Object.assign({},o,{referrerPolicy:'no-referrer'}));}"
            + "if(/workers\\.dev/.test(s))return Promise.reject(new TypeError('blocked in test'));return f.apply(window,arguments);};})()";
    static final String IN = "typeof me!=='undefined'&&!!me&&!!me.uid&&me.admin!==null&&view.name!=='login'&&!locked&&!!fb.auth.currentUser&&!document.getElementById('lUser')&&!document.getElementById('lockScreen')";

    ActivityScenario<MainActivity> openOnTestServer(String mode) throws Exception {
        org.junit.Assume.assumeTrue("only in the real sign-in pass", mode.equals(signinArg()));
        // The test server does not cancel old sign-ins when a password changes; Google does, with exactly this answer.
        boolean refuse = "true".equals(InstrumentationRegistry.getArguments().getString("refuse"));
        MainActivity.pageStartScript = !refuse ? TO_TEST_SERVER : TO_TEST_SERVER + ";(()=>{const g=window.fetch;window.fetch=function(u,o){const s=String(u&&u.url||u);"
                + "if(/securetoken\\.googleapis|accounts:lookup/.test(s))return Promise.resolve(new Response(JSON.stringify({error:{code:400,message:'TOKEN_EXPIRED'}}),{status:400,headers:{'content-type':'application/json'}}));return g.apply(window,arguments);};})()";
        return openPage();
    }

    String signInState(ActivityScenario<MainActivity> s) throws Exception {
        return js(s, "JSON.stringify({log:__bootLog,me:!!(typeof me!=='undefined'&&me&&me.uid),card:!!document.getElementById('lUser'),heal:diagGet().lastHeal||null,line:(document.getElementById('diagLine')||{}).textContent||'',msg:(document.getElementById('bootMsg')||{}).textContent||'',lock:(document.getElementById('lockMsg')||{}).textContent||''})");
    }

    @Test public void m1_realSignIn() throws Exception {
        ActivityScenario<MainActivity> s = openOnTestServer("in");
        assertEquals("login card on a new phone: " + signInState(s), "true", waitJs(s, "!!fb.ready&&!!document.getElementById('lUser')", 60_000));
        js(s, "document.getElementById('lUser').value='0917776655';document.getElementById('lPass').value='482913';login();''");
        pick(s, "2580");                                        // the first full sign-in: he picks his four digits
        String in = waitJs(s, IN, 60_000);
        SystemClock.sleep(3500);
        Log.i(TAG, "PROOF real sign-in: " + signInState(s));
        assertEquals("signed in: " + signInState(s), "true", in);
        assertTrue("the phone keeps its own copy", new JSONObject(Session.login(c)).has("pass"));
    }

    /** The closed app was opened: his number is there, only the password is asked, nothing of the accounts is drawn. */
    void lockAsksPasswordOnly(ActivityScenario<MainActivity> s, String why) throws Exception {
        assertEquals("password screen after " + why + ": " + signInState(s), "true", waitJs(s, "!!document.getElementById('lockScreen')", 30_000));
        String st = js(s, "JSON.stringify({num:/917776655|رقم الهاتف|رقم ثاني/.test(document.getElementById('app').outerHTML+[...document.querySelectorAll('input')].map(i=>i.value).join()),known:lockNumber()==='0917776655',asksNumber:!!document.getElementById('lUser'),behind:/المكالمات|القسم الخاص|جهات/.test(document.getElementById('app').innerText)})");
        Log.i(TAG, "PROOF lock after " + why + ": " + st);
        assertTrue("number remembered, shown nowhere, not asked, nothing behind: " + st, st.contains("num\\\":false") && st.contains("known\\\":true") && st.contains("asksNumber\\\":false") && st.contains("behind\\\":false"));
    }

    void waitMode(ActivityScenario<MainActivity> s, String mode) throws Exception {
        assertEquals("screen " + mode + ": " + signInState(s), "true", waitJs(s, "(document.getElementById('lockScreen')||{dataset:{}}).dataset.mode==='" + mode + "'", 30_000));
    }
    void pick(ActivityScenario<MainActivity> s, String digits) throws Exception {
        waitMode(s, "new"); shot("18b-pick-4-digits"); type(s, digits);
        assertEquals("the first entry was taken", "true", waitJs(s, "!!lockNew&&!!lockNew.first&&lockTyped===''", 15_000)); type(s, digits);
    }

    /** Presses the keypad on the screen, like a finger. */
    void type(ActivityScenario<MainActivity> s, String digits) throws Exception {
        for (char d : digits.toCharArray()) { js(s, "[...document.querySelectorAll('.lock-pad .lk')].find(b=>b.textContent==='" + d + "').click();''"); SystemClock.sleep(120); }
    }

    @Test public void m2_passwordOnly() throws Exception {
        String why = InstrumentationRegistry.getArguments().getString("why", "");
        ActivityScenario<MainActivity> s = openOnTestServer("still");
        lockAsksPasswordOnly(s, why);
        String mode = InstrumentationRegistry.getArguments().getString("mode", "pin"); waitMode(s, mode);
        shot("19-" + why);
        if ("app-closed".equals(why)) {
            type(s, "1111");
            assertEquals("a wrong password stays locked: " + signInState(s), "true", waitJs(s, "locked&&/غير صحيح/.test(document.getElementById('lockMsg').textContent)", 20_000));
        }
        if (mode.equals("pin")) type(s, "2580");
        else { type(s, "482913"); if (!Session.lockInfo(c).getBoolean("pinSet")) pick(s, "2580"); }
        String in = waitJs(s, IN, 60_000);
        SystemClock.sleep(4000);                               // long enough for Firebase to change its mind
        String st = signInState(s);
        Log.i(TAG, "PROOF after " + why + ": " + st);
        assertEquals("in with the password after " + why + ": " + st, "true", in);
        assertEquals("still in after " + why + ": " + st, "true", js(s, IN));
        assertFalse("the number was never asked after " + why + ": " + st, st.contains("login"));
        if ("app-closed".equals(why)) {
            s.recreate();                                      // Android rebuilds the screen by itself: he did not close it
            assertEquals("no password when Android rebuilds the screen: " + signInState(s), "true", waitJs(s, IN, 60_000));
            assertFalse("the lock never showed", js(s, "JSON.stringify(__bootLog)").contains("lock"));
            dev.pressHome(); SystemClock.sleep(2500);          // another app and back
            c.startActivity(c.getPackageManager().getLaunchIntentForPackage(c.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SystemClock.sleep(2500);
            assertEquals("no password when he comes back from another app", "true", js(s, IN));
            Log.i(TAG, "PROOF coming back and a rebuilt screen do not ask");
        }
    }

    @Test public void m3_logout() throws Exception {
        ActivityScenario<MainActivity> s = openOnTestServer("out");
        lockAsksPasswordOnly(s, "before-logout");
        waitMode(s, "pin"); type(s, "2580");
        assertEquals("true", waitJs(s, IN, 60_000));
        js(s, "logout();''");
        assertEquals("password screen after the logout button", "true", waitJs(s, "!me&&!!document.getElementById('lockScreen')&&!fb.auth.currentUser", 30_000));
        lockAsksPasswordOnly(s, "logout");
        waitMode(s, "pin");
        assertFalse("the open sign-in and password do not stay on the phone", Session.hasLogin(c) || Session.checkPassword(c, "482913"));
    }

    /** Google no longer accepts it: he sees why, and stays on the password screen. */
    @Test public void m4_refused() throws Exception {
        String why = InstrumentationRegistry.getArguments().getString("why", "");
        ActivityScenario<MainActivity> s = openOnTestServer("card");
        String say = "account-disabled".equals(why) ? "موقوف" : "تغيّرت كلمة المرور|غير صحيحة";
        lockAsksPasswordOnly(s, why);
        // Google's refusal can arrive before he types a digit: then the screen already asks for the new password and says why (P16 in signin-e2e).
        assertEquals("digits or the reason after " + why + ": " + signInState(s), "true",
                waitJs(s, "(document.getElementById('lockScreen')||{dataset:{}}).dataset.mode==='pin'||/" + say + "/.test((document.getElementById('lockMsg')||{}).textContent||'')", 30_000));
        if ("true".equals(js(s, "document.getElementById('lockScreen').dataset.mode==='pin'"))) type(s, "2580");
        String ok = waitJs(s, "!me&&/" + say + "/.test((document.getElementById('lockMsg')||{}).textContent||'')", 60_000);
        SystemClock.sleep(3000);
        String st = signInState(s);
        Log.i(TAG, "PROOF after " + why + ": " + st);
        shot("20-" + why);
        assertEquals("says why and stays out after " + why + ": " + st, "true", ok);
        assertFalse(Session.hasLogin(c));
    }

    /** Five wrong tries on the screen, the app closed between them: the full password is asked, then new digits. */
    @Test public void m5_fiveWrong() throws Exception {
        ActivityScenario<MainActivity> s = openOnTestServer("five");
        String part = InstrumentationRegistry.getArguments().getString("part", "1");
        waitMode(s, "pin");
        for (int k = 0; k < ("1".equals(part) ? 3 : 2); k++) { type(s, "0" + part + "1" + k); SystemClock.sleep(500); }
        if ("1".equals(part)) { assertTrue("2 left", js(s, "document.getElementById('lockMsg').textContent").contains("المتبقية: 2")); return; }
        waitMode(s, "pass"); shot("21-five-wrong");
        assertFalse("the code is erased", Session.lockInfo(c).getBoolean("pinSet"));
        type(s, "482913"); pick(s, "7391");
        assertEquals("true", waitJs(s, IN, 60_000));
        assertTrue(Session.pinUnlock(c, "7391").getBoolean("ok")); assertTrue(Session.setPin(c, "2580"));
        Log.i(TAG, "PROOF five wrong tries over two openings: full password, new digits");
    }

    // ---------- 2.1.7 receipts: his video of 2026-12-27, with the phone's real file screen ----------
    /** An invented picture in Downloads, so the file screen has something to choose. */
    Uri testPicture(String name) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, name); v.put(MediaStore.Downloads.MIME_TYPE, "image/png");
        Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        Bitmap b = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFD7AF45);
        try (java.io.OutputStream o = c.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return u;
    }
    /** A manager on an open form of a private account, invented numbers, and a server that lives in the page. */
    String RECEIPT_WORLD = "locked=false;booting=false;me={uid:'test-manager',email:'t@ledger-users.app'};RO=false;roleReady=true;privateUnlocked=true;window.__srv=window.__srv||{};"
        + "rcRef=(a,t,r,i)=>{const k=[a,t,r,i].join('~');return {set:async d=>{__srv[k]=d.data.toUint8Array()},delete:async()=>{delete __srv[k]},update:async()=>{},get:async()=>({exists:!!__srv[k],data:()=>({data:{toUint8Array:()=>__srv[k]}})})}};"
        + "db.accounts=[{id:'a1',name:'حساب تجريبي',accountName:'حساب تجريبي',created:1,tx:[{id:'t1',type:'out',amount:2000,note:'حركة تجريبية',ts:Date.now()-86400000,created:1}]}];";
    void receiptForm(ActivityScenario<MainActivity> s) throws Exception { js(s, STUBS); js(s, "(function(){" + RECEIPT_WORLD + "view={name:'acc',id:'a1',q:''};render();openTxForm('t1');return ''})()"); }
    /** A finger on a button of the page (a script click is not allowed to open the file screen). */
    void tapOn(ActivityScenario<MainActivity> s, String css) throws Exception {
        js(s, "document.querySelector('" + css + "').scrollIntoView({block:'center'});''"); SystemClock.sleep(700);
        String r = js(s, "(function(){const b=document.querySelector('" + css + "').getBoundingClientRect();return Math.round((b.left+b.width/2)*devicePixelRatio)+','+Math.round((b.top+b.height/2)*devicePixelRatio)})()").replace("\"", "");
        int[] at = new int[2]; s.onActivity(a -> a.web.getLocationOnScreen(at));
        dev.click(at[0] + Integer.parseInt(r.split(",")[0]), at[1] + Integer.parseInt(r.split(",")[1]));
    }
    void fileScreen(ActivityScenario<MainActivity> s) throws Exception {
        tapOn(s, "#rcBox .rc-choose");
        assertTrue("the phone's file screen opens", dev.wait(Until.hasObject(By.pkg(java.util.regex.Pattern.compile(".*documentsui.*"))), 15_000));
        SystemClock.sleep(1500);
    }
    void chooseFile(String name) throws Exception {
        androidx.test.uiautomator.UiObject2 f = dev.wait(Until.findObject(By.textStartsWith(name)), 15_000);
        shot("20-file-screen");
        assertNotNull("the test picture is listed", f);
        f.click();
    }
    String receiptState(ActivityScenario<MainActivity> s) throws Exception {
        return js(s, "JSON.stringify({form:isSheetOpen(),priv:privateUnlocked,view:view.name,amt:document.getElementById('fAmt')?.value,box:document.getElementById('rcBox')?.innerText||'',errs:window.__errs})");
    }

    @Test public void n1_receiptWithTheRealFileScreen() throws Exception {
        String name = "ledger-receipt-" + System.currentTimeMillis(); Uri pic = testPicture(name + ".png");
        ActivityScenario<MainActivity> s = openPage(); SystemClock.sleep(3000);
        try {
            receiptForm(s); shot("21-form");
            js(s, "document.getElementById('fAmt').value='2345';''");
            fileScreen(s); SystemClock.sleep(3000); chooseFile(name);
            assertEquals("the chosen file reached the form: " + receiptState(s), "true", waitJs(s, "!!(rcPick&&rcPick.file)", 20_000));
            String st = receiptState(s); Log.i(TAG, "after choosing " + st);
            assertTrue("same form, still open, nothing typed is lost: " + st, st.contains("form\\\":true") && st.contains("priv\\\":true") && st.contains("2345"));
            shot("22-chosen");
            tapOn(s, "#rcUp");
            assertEquals("uploaded shows: " + receiptState(s), "true", waitJs(s, "document.getElementById('rcBox').innerText.includes('تم رفع الإيصال')", 20_000));
            assertEquals("the server has it", "true", js(s, "Object.keys(__srv).length===1&&Object.values(__srv)[0][0]===255&&!!db.accounts[0].tx[0].receipt"));
            SystemClock.sleep(2500); shot("23-uploaded");
            js(s, "openReceipt('a1','t1');''");
            assertEquals("the receipt opens inside the app", "true", waitJs(s, "(document.querySelector('#rcView img')||{}).naturalWidth>0", 15_000)); shot("24-open");
            js(s, "rcViewClose();''");
            fileScreen(s); dev.pressBack(); SystemClock.sleep(2500);                 // choosing cancelled
            st = receiptState(s); assertTrue("cancel changes nothing: " + st, st.contains("form\\\":true") && st.contains("تم رفع الإيصال") && st.contains("2345"));
            fileScreen(s); dev.pressHome(); SystemClock.sleep(1500);                 // he left the app from the file screen, then its icon
            c.startActivity(c.getPackageManager().getLaunchIntentForPackage(c.getPackageName())); SystemClock.sleep(3500);
            st = receiptState(s); Log.i(TAG, "home then icon " + st);
            assertTrue("leaving the app for real still locks the private section: " + st, st.contains("priv\\\":false") && st.contains("form\\\":false"));
            assertTrue("no script error: " + st, st.contains("errs\\\":[]"));
            Log.i(TAG, "PROOF receipt chosen on the real file screen, uploaded, form kept; cancel and leaving behave");
        } finally { c.getContentResolver().delete(pic, null, null); try { s.close(); } catch (RuntimeException ignored) { } }
    }

    @Test public void n2_screenRebuiltWhileChoosing() throws Exception {
        String name = "ledger-rebuilt-" + System.currentTimeMillis(); Uri pic = testPicture(name + ".png");
        ActivityScenario<MainActivity> s = openPage(); SystemClock.sleep(3000);
        try {
            receiptForm(s); js(s, "document.getElementById('fAmt').value='3456';window.__old=1;''");
            fileScreen(s); SystemClock.sleep(3000);
            dev.executeShellCommand("settings put system font_scale 1.15"); SystemClock.sleep(2500);   // Android throws the page away and builds the screen again
            chooseFile(name); SystemClock.sleep(4000);
            assertEquals("true", waitJs(s, "typeof __bootLog!=='undefined'&&typeof window.__old==='undefined'&&fb.ready", 40_000)); SystemClock.sleep(2500);
            js(s, STUBS); js(s, "(function(){" + RECEIPT_WORLD + "rcFirst=false;privateLanding();return ''})()");
            assertEquals("same form with the chosen file: " + receiptState(s), "true", waitJs(s, "!!(rcPick&&rcPick.file)&&document.getElementById('fAmt').value==='3456'", 20_000));
            shot("25-rebuilt");
            Log.i(TAG, "PROOF screen rebuilt while choosing: the file comes back to the same form");
        } finally { dev.executeShellCommand("settings put system font_scale 1.0"); c.getContentResolver().delete(pic, null, null); try { s.close(); } catch (RuntimeException ignored) { } }
    }

    @Test public void n3_pdfOpensInside() throws Exception {
        android.graphics.pdf.PdfDocument d = new android.graphics.pdf.PdfDocument();
        for (int k = 1; k <= 3; k++) { android.graphics.pdf.PdfDocument.Page g = d.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, k).create());
            android.graphics.Paint t = new android.graphics.Paint(); t.setTextSize(40); g.getCanvas().drawText("TEST PAGE " + k, 60, 120, t); d.finishPage(g); }
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); d.writeTo(o); d.close();
        String b64 = android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
        ActivityScenario<MainActivity> s = openPage(); SystemClock.sleep(3000);
        receiptForm(s);
        js(s, "rcTake(new File([Uint8Array.from(atob('" + b64 + "'),c=>c.charCodeAt(0))],'receipt.pdf',{type:'application/octet-stream'}));''");
        assertEquals("small picture of the PDF: " + receiptState(s), "true", waitJs(s, "!!(rcPick&&rcPick.pdf&&rcPick.thumb)", 20_000)); shot("26-pdf-chosen");
        js(s, "rcSend();''"); assertEquals("true", waitJs(s, "!!db.accounts[0].tx[0].receipt", 20_000));
        js(s, "openReceipt('a1','t1');''");
        assertEquals("three pages inside the app", "true", waitJs(s, "document.querySelectorAll('#rcView img').length===3&&[...document.querySelectorAll('#rcView img')].every(i=>i.naturalWidth===1080)", 20_000)); shot("27-pdf-open");
        js(s, "window.__bad=0;rcPdfPages(new File(['%PDF-1.4 damaged'],'x.pdf'),1).then(v=>window.__bad=v===null?'null':'pages');''");
        assertEquals("a damaged PDF is refused quietly", "true", waitJs(s, "window.__bad==='null'", 15_000));
        assertEquals("no copy stays on the phone", 0, c.getCacheDir().listFiles((x, n) -> n.startsWith("receipt")).length);
        s.close();
    }

    /** The nightly backup against a real test Firestore with the published rules: every account, none of the receipts. Run by ci/device.sh. */
    @Test public void n4_backupWithoutReceipts() throws Exception {
        org.junit.Assume.assumeTrue("run by ci/device.sh", "backup".equals(signinArg()));
        Session.testUrl = u -> u.replace("https://firestore.googleapis.com/", "http://127.0.0.1:8080/").replace("https://securetoken.googleapis.com/", "http://127.0.0.1:9099/securetoken.googleapis.com/");
        JSONObject r = new JSONObject(Session.http("POST", "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=k", "application/json", "{\"email\":\"0917776655@ledger-users.app\",\"password\":\"482913\",\"returnSecureToken\":true}", null));
        Session.save(c, new JSONObject().put("refreshToken", r.getString("refreshToken")).put("uid", r.getString("localId")).put("apiKey", "k").put("projectId", "legal-9ff40").put("admin", true));
        JSONArray a = Session.accounts(c); java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); ids.add(x.getString("id")); assertFalse("a receipt in the backup", x.getString("id").startsWith("~")); assertEquals("transactions kept", 7, x.getJSONArray("tx").getJSONObject(0).getInt("amount")); }
        Session.testUrl = null; Session.clearAll(c);
        assertEquals("every account once, over more than one page", 205, ids.size()); assertEquals(205, a.length());
        Log.i(TAG, "PROOF backup holds " + a.length() + " accounts and no receipts");
    }
}
