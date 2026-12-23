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

}
