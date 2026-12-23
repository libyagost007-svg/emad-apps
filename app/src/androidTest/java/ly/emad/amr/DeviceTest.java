package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** على محاكي أندرويد حقيقي: النافذة فوق الأيقونة، الإلغاء، التأكيد بالصوت، واتساب، الرد من الإشعار، الصامت، التذكير، فتح التطبيقات. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DeviceTest {
    static Instrumentation ins;
    static Context ctx;
    static final String PKG = "ly.emad.amr";

    static String sh(String cmd) {
        try {
            ParcelFileDescriptor pfd = ua().executeShellCommand(cmd);
            StringBuilder b = new StringBuilder();
            try (FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) b.append(new String(buf, 0, n));
            }
            return b.toString();
        } catch (Exception e) { return ""; }
    }

    /** بدون ما نوقف خدمات إمكانية الوصول (خدمة «أمر» نفسها). */
    static android.app.UiAutomation ua() {
        return InstrumentationRegistry.getInstrumentation().getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    }

    static boolean waitFor(BooleanSupplier ok, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            if (ok.getAsBoolean()) return true;
            SystemClock.sleep(100);
        }
        return ok.getAsBoolean();
    }

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ctx = ins.getTargetContext();
        for (String p : Setup.RUNTIME) sh("pm grant " + PKG + " " + p);
        sh("pm grant " + PKG + " android.permission.WRITE_CONTACTS");
        sh("pm grant " + PKG + " android.permission.WRITE_CALL_LOG");
        sh("appops set " + PKG + " SCHEDULE_EXACT_ALARM allow");
        sh("cmd notification allow_dnd " + PKG);
        sh("cmd notification allow_listener " + PKG + "/" + PKG + ".Notif");
        sh("settings put secure enabled_accessibility_services " + PKG + "/" + PKG + ".Acc");
        sh("settings put secure accessibility_enabled 1");
        sh("input keyevent KEYCODE_WAKEUP");
        sh("wm dismiss-keyguard");
        Ui.init(ctx);
        Runner.testMode = true;
        Tap.fakeMic = true;
    }

    @Before public void each() {
        Prefs.of(ctx).edit().clear().putBoolean("setupSeen", true).putBoolean(Prefs.SOUNDS, false)
                .putBoolean(Prefs.SPEAK_RESULTS, false).putBoolean(Prefs.GO_HOME, false)
                .putBoolean(Prefs.AUTO_RUN, false)
                .putString("listen2", "silent").apply(); // اختبارات محرك التلفون؛ المحرك الداخلي في VoiceTest
        Tap.fakeHeard.clear();
        Acc.homeOverride = null;
        Tap.lastResult = null;
        Tap.lastOk = false;
        if (Tap.live != null) { Tap t = Tap.live; ins.runOnMainSync(t::finish); waitFor(() -> Tap.live == null, 3000); }
        sh("input keyevent KEYCODE_HOME");
        SystemClock.sleep(400);
    }

    @SuppressWarnings("deprecation")
    static Rect screen() {
        android.graphics.Point p = new android.graphics.Point();
        ctx.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(p);
        return new Rect(0, 0, p.x, p.y);
    }

    /** أيقونة مقاسها 56dp في مكان نسبي من الشاشة. */
    static Rect icon(float fx, float fy) {
        Rect scr = screen();
        int s = (int) (56 * ctx.getResources().getDisplayMetrics().density);
        int x = (int) (scr.width() * fx) - s / 2, y = (int) (scr.height() * fy) - s / 2;
        return new Rect(x, y, x + s, y + s);
    }

    static Tap launchAt(Rect icon) {
        Intent i = new Intent(ctx, Tap.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.setSourceBounds(icon);
        ctx.startActivity(i);
        assertTrue("النافذة ما ظهرتش", waitFor(() -> Tap.live != null && Tap.live.placedBy != null && Tap.live.phase() == Tap.Phase.LISTEN
                && Tap.live.getWindow().peekDecorView() != null && Tap.live.getWindow().peekDecorView().isAttachedToWindow()
                && Tap.live.getWindow().peekDecorView().isShown(), 12000));
        SystemClock.sleep(300);
        return Tap.live;
    }

    static void typed(String text) {
        ctx.startActivity(new Intent(ctx, Tap.class).putExtra(Tap.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue("الأمر ما بداش", waitFor(() -> Tap.live != null, 6000));
    }

    static void finished(long ms) {
        assertTrue("الأمر ما كملش: " + Tap.lastResult + "\n" + Tap.lastTrail, waitFor(() -> Tap.live == null && Tap.lastResult != null, ms));
    }

    static void tapScreen(float x, float y) {
        long t = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        d.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        MotionEvent u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        u.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        ua().injectInputEvent(d, true);
        ua().injectInputEvent(u, true);
        d.recycle(); u.recycle();
    }

    static StatusBarNotification note(int id) {
        for (StatusBarNotification s : ctx.getSystemService(NotificationManager.class).getActiveNotifications()) if (s.getId() == id) return s;
        return null;
    }

    // ------------------------------------------------ الأيقونة والرسم

    @Test public void t01_iconArtAllShapesAndSymbols() {
        for (int sh = 0; sh < Art.SHAPES.length; sh++) for (int sy = 0; sy < Art.SYMBOLS.length; sy++) {
            Art.Style s = new Art.Style();
            s.shape = sh; s.symbol = sy;
            Bitmap b = Art.bitmap(s, 96, Ui.bold);
            int painted = 0;
            for (int x = 0; x < 96; x += 3) for (int y = 0; y < 96; y += 3) if (Color.alpha(b.getPixel(x, y)) > 40) painted++;
            assertTrue(Art.SHAPES[sh] + " / " + Art.SYMBOLS[sy] + " فاضية", painted > 20);
        }
        // الشفافية: خلفية 0% = ما فيش لون في الزاوية الداخلية، والرمز باقي
        Art.Style t = new Art.Style();
        t.shape = 2; t.symbol = 8; t.bgAlpha = 0; t.border = false;
        Bitmap b = Art.bitmap(t, 100, Ui.bold);
        assertEquals(0, Color.alpha(b.getPixel(12, 12)));
        // «شعار فقط»: ما فيش أي لون غير الرمز، والأيقونة المتكيفة شفافة حواليه
        Art.Style logo = new Art.Style();
        logo.shape = 5; logo.symbol = 0; logo.border = false;
        Bitmap ad = Art.adaptive(logo, 432, Ui.bold);
        assertEquals(0, Color.alpha(ad.getPixel(5, 5)));
        assertEquals(0, Color.alpha(ad.getPixel(100, 100)));
        assertEquals(0, Color.alpha(ad.getPixel(330, 330)));
        int painted = 0;
        for (int x = 150; x < 282; x += 4) for (int y = 120; y < 312; y += 4) if (Color.alpha(ad.getPixel(x, y)) > 200) painted++;
        assertTrue("الشعار مش ظاهر", painted > 30);
        assertTrue(Color.alpha(b.getPixel(50, 50)) > 200);
        Art.Style half = new Art.Style();
        half.shape = 2; half.bgAlpha = 128; half.border = false;
        int a = Color.alpha(Art.bitmap(half, 100, Ui.bold).getPixel(12, 12));
        assertTrue("نص شفافية: " + a, a > 100 && a < 160);
    }

    // ------------------------------------------------ النافذة فوق الأيقونة

    @Test public void t02_windowSitsOnIconAndSecondTapExecutes() {
        Rect scr = screen();
        int s = (int) (64 * ctx.getResources().getDisplayMetrics().density);
        Rect icon = new Rect(scr.width() / 3, scr.height() / 3, scr.width() / 3 + s, scr.height() / 3 + s);
        Tap t = launchAt(icon);
        // مش شاشة كاملة، وفوق الأيقونة بالضبط
        assertTrue("النافذة عرضها شاشة كاملة", t.windowRect.width() < scr.width());
        assertTrue("النافذة طولها كبير", t.windowRect.height() < scr.height() / 2);
        assertTrue("النافذة ما تغطيش الأيقونة", t.windowRect.contains(icon));
        int[] loc = new int[2];
        ins.runOnMainSync(() -> t.orb().getLocationOnScreen(loc));
        assertEquals("مكان النافذة أفقياً", t.windowRect.left, loc[0], 3);
        assertEquals("مكان النافذة عمودياً", t.windowRect.top, loc[1], 3);
        assertEquals(icon.centerX(), loc[0] + t.iconInWindow.centerX(), 3);
        assertEquals(icon.centerY(), loc[1] + t.iconInWindow.centerY(), 3);
        assertEquals(Orb.State.LISTEN, t.orb().state());
        // كلام، وبعدين الضغطة الثانية على نفس الأيقونة
        Tap.fakeHeard.add("الساعة كم");
        assertTrue("ما سمعش", waitFor(() -> Tap.lastTrail != null && Tap.lastTrail.contains("سمعت"), 6000));
        tapScreen(icon.centerX(), icon.centerY());
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
        StatusBarNotification n = note(Notes.DONE_ID);
        assertNotNull("ما فيش إشعار «تم التنفيذ»", n);
        assertEquals("تم التنفيذ", n.getNotification().extras.getString(Notification.EXTRA_TITLE));
    }

    @Test public void t03_tapOutsideCancels() {
        Rect scr = screen();
        int s = (int) (64 * ctx.getResources().getDisplayMetrics().density);
        Rect icon = new Rect(scr.width() / 2 - s / 2, scr.height() / 2, scr.width() / 2 + s / 2, scr.height() / 2 + s);
        Tap t = launchAt(icon);
        Rect w = t.windowRect;
        // نقطة برا النافذة
        tapScreen(scr.width() / 2f, Math.min(scr.height() * 0.3f, w.top - 120));
        finished(5000);
        assertFalse(Tap.lastOk);
        assertEquals("ألغيت الأمر", Tap.lastResult);
    }

    @Test public void t04_backCancelsAndSwitchOff() {
        launchAt(icon(0.3f, 0.55f));
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        finished(5000);
        assertEquals("ألغيت الأمر", Tap.lastResult);
        // لو الإضافة مطفية، الرجوع ما يلغيش
        Prefs.set(ctx, Prefs.CANCEL_BACK, false);
        Tap.lastResult = null;
        Tap t = launchAt(icon(0.3f, 0.55f));
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        SystemClock.sleep(1200);
        assertNotNull("انلغى رغم إن الإضافة مطفية", Tap.live);
        assertEquals(Tap.Phase.LISTEN, t.phase());
        ins.runOnMainSync(t::finish);
    }

    @Test public void t05_silenceAutoCancel() {
        Prefs.of(ctx).edit().putInt(Prefs.SILENCE_SEC, 2).apply();
        launchAt(icon(0.3f, 0.55f));
        finished(8000);
        assertEquals("ألغيت لأنك سكتت", Tap.lastResult);
    }

    @Test public void t06_emptySecondTapOpensSettings() {
        Rect icon = icon(0.3f, 0.55f);
        launchAt(icon);
        SystemClock.sleep(900);
        tapScreen(icon.centerX(), icon.centerY());
        finished(5000);
        assertEquals("الإعدادات", Tap.lastResult);
        assertTrue("الإعدادات ما انفتحتش", waitFor(() -> findSetup() != null, 6000));
        Setup st = findSetup();
        ins.runOnMainSync(st::finish);
        // بالصوت كمان
        typed("افتح إعدادات أمر");
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue("الإعدادات ما انفتحتش بالصوت", waitFor(() -> findSetup() != null, 6000));
        Setup st2 = findSetup();
        ins.runOnMainSync(st2::finish);
        // أيقونة «إعدادات أمر» في قائمة التطبيقات
        boolean listed = false;
        for (android.content.pm.ResolveInfo r : ctx.getPackageManager().queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(PKG), 0))
            if (r.activityInfo.name.endsWith(".Setup")) listed = true;
        assertTrue("ما فيش أيقونة إعدادات في قائمة التطبيقات", listed);
    }

    // ------------------------------------------------ التأكيد بالصوت

    @Test public void t07_smsWithVoiceConfirmYes() {
        Tap.fakeHeard.add("ارسل");
        typed("ابعت مسج ل 15555215554 تجربة أمر");
        finished(40000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.contains("انبعتت رسالة نصية"));
    }

    @Test public void t08_voiceConfirmNo() {
        Tap.fakeHeard.add("لا خلاص");
        typed("ابعت مسج ل 15555215554 ما تنبعتش");
        finished(20000);
        assertFalse(Tap.lastOk);
        assertEquals("ما بعتش", Tap.lastResult);
    }

    @Test public void t09_voiceConfirmEditThenSend() {
        Tap.fakeHeard.add("بدل الكلام تجربة معدلة");
        Tap.fakeHeard.add("ابعت");
        typed("ابعت مسج ل 15555215554 تجربة أولى");
        finished(40000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        List<Memory.Entry> log = Memory.log(ctx);
        assertTrue(log.get(0).ok);
    }

    @Test public void t10_noAnswerCancels() {
        Prefs.of(ctx).edit().putInt(Prefs.CONFIRM_WAIT, 5).apply();
        typed("ابعت مسج ل 15555215554 بدون جواب");
        finished(70000);
        assertFalse(Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.startsWith("ما بعتش"));
    }

    @Test public void t11_missingTextIsAsked() {
        Prefs.set(ctx, Prefs.CONFIRM, false);
        Tap.fakeHeard.add("وصلت بالسلامة");
        typed("ابعت مسج ل 15555215554");
        finished(30000);
        assertTrue(Tap.lastResult, Tap.lastOk);
    }

    // ------------------------------------------------ واتساب (شاشة شبيهة)

    @Test public void t12_whatsappTypesAndPressesSend() {
        assertTrue("خدمة إمكانية الوصول ما اشتغلتش", waitFor(() -> Acc.me != null, 15000));
        Prefs.set(ctx, Prefs.CONFIRM, false);
        FakeChat.sent = null;
        Runner.waPackageOverride = PKG;
        Runner.waIntentOverride = new Intent().setClassName(PKG, PKG + ".FakeChat");
        try {
            typed("ابعت ل 0912345678 على الواتس إني نتأخر ربع ساعة");
            finished(30000);
            assertTrue(Tap.lastResult, Tap.lastOk);
            assertEquals("نتأخر ربع ساعة", FakeChat.sent);
            assertTrue(Tap.lastResult.contains("واتساب"));
        } finally {
            Runner.waPackageOverride = null;
            Runner.waIntentOverride = null;
        }
    }

    // ------------------------------------------------ الرد من الإشعار

    @Test public void t13_replyFromNotification() throws Exception {
        assertTrue("قارئ الإشعارات ما اشتغلش", waitFor(() -> Notif.me != null, 15000));
        Prefs.set(ctx, Prefs.CONFIRM, false);
        String action = PKG + ".TEST_REPLY";
        AtomicReference<String> got = new AtomicReference<>();
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                Bundle b = RemoteInput.getResultsFromIntent(i);
                if (b != null) got.set(String.valueOf(b.getCharSequence("reply")));
            }
        };
        ctx.registerReceiver(r, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("t", "t", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 5, new Intent(action).setPackage(PKG), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action act = new Notification.Action.Builder(null, "رد", pi)
                .addRemoteInput(new RemoteInput.Builder("reply").setLabel("رد").build()).build();
        Notification n = new Notification.Builder(ctx, "t").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("سالم التجربة").setContentText("وينك؟").setCategory(Notification.CATEGORY_MESSAGE).addAction(act).build();
        nm.notify(4242, n);
        assertTrue("الإشعار ما وصلش للقارئ", waitFor(() -> Notif.find("سالم التجربة", true) != null, 10000));
        try {
            typed("رد عليه باهي توا نجيك");
            finished(20000);
            assertTrue(Tap.lastResult, Tap.lastOk);
            assertTrue("الرد ما وصلش", waitFor(() -> got.get() != null, 5000));
            assertEquals("باهي توا نجيك", got.get());
        } finally {
            ctx.unregisterReceiver(r);
            nm.cancel(4242);
        }
    }

    // ------------------------------------------------ الصامت وعدم الإزعاج

    @Test public void t14_dndAndRinger() {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        AudioManager am = ctx.getSystemService(AudioManager.class);
        assertTrue("إذن عدم الإزعاج", waitFor(nm::isNotificationPolicyAccessGranted, 5000));
        typed("ما نبيش حد يزعجني");
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, nm.getCurrentInterruptionFilter());
        typed("طفي عدم الإزعاج");
        finished(10000);
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, nm.getCurrentInterruptionFilter());
        typed("خليه هزاز");
        finished(10000);
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, am.getRingerMode());
        typed("رجع الصوت");
        finished(10000);
        assertEquals(AudioManager.RINGER_MODE_NORMAL, am.getRingerMode());
    }

    // ------------------------------------------------ التذكير

    @Test public void t15_reminderFires() {
        long at = System.currentTimeMillis() + 3000;
        Alarms.scheduleReminder(ctx, at, "اختبار التذكير");
        boolean shown = waitFor(() -> {
            for (StatusBarNotification s : ctx.getSystemService(NotificationManager.class).getActiveNotifications())
                if ("اختبار التذكير".equals(String.valueOf(s.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)))) return true;
            return false;
        }, 30000);
        assertTrue("التذكير ما طلعش", shown);
        // من الكلام: «ذكرني … بعد دقيقة» ينحفظ بوقته
        typed("ذكرني نشرب مية بعد دقيقة");
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.contains("نشرب مية"));
    }

    // ------------------------------------------------ فتح تطبيق

    @Test public void t16_openAppByArabicName() {
        typed("افتح الإعدادات");
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue("الإعدادات ما انفتحتش", waitFor(() -> sh("dumpsys activity activities").contains("com.android.settings"), 6000));
        sh("input keyevent KEYCODE_HOME");
    }

    // ------------------------------------------------ أوامر مش مفهومة وأوامر مركبة

    @Test public void t17_unknownAndCompound() {
        typed("يا ريت");
        finished(8000);
        assertFalse(Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.startsWith("ما فهمتش"));
        typed("خليه هزاز وبعدين رجع الصوت");
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertEquals(AudioManager.RINGER_MODE_NORMAL, ctx.getSystemService(AudioManager.class).getRingerMode());
        assertTrue(Tap.lastResult, Tap.lastResult.contains("هزاز") && Tap.lastResult.contains("رجّعت"));
    }

    // ------------------------------------------------ شاشة الإعدادات والاختصار

    @Test public void t18_settingsScreenAndShortcut() {
        ctx.startActivity(new Intent(ctx, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<Setup> act = new AtomicReference<>();
        assertTrue(waitFor(() -> {
            ins.runOnMainSync(() -> {
                for (android.app.Activity a : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) if (a instanceof Setup) act.set((Setup) a);
            });
            return act.get() != null;
        }, 8000));
        List<String> texts = new ArrayList<>();
        ins.runOnMainSync(() -> collect(act.get().getWindow().getDecorView(), texts));
        String all = String.join("|", texts);
        for (String must : new String[]{"التجهيز", "شكل الأيقونة", "الإضافات", "التأكيد قبل الإرسال", "الإرسال والخطوط", "الألقاب", "جرّب أمر بالكتابة", "السجل",
                "شفافية الخلفية", "شفافية الرمز", "الإلغاء بزر الرجوع", "اسألني قبل الإرسال", "أضف الأيقونة للشاشة الرئيسية"})
            assertTrue("ناقص: " + must, all.contains(must));
        // الاختصار يتبني بالشكل المختار
        Art.Style s = new Art.Style(); s.shape = 3; s.symbol = 2; s.bgAlpha = 60;
        Art.save(ctx, s);
        assertEquals(3, Art.load(ctx).shape);
        assertNotNull(Setup.shortcut(ctx).getShortLabel());
        assertTrue("الشعار فقط", all.contains("شعار فقط"));
        Setup.refreshShortcut(ctx);
        ins.runOnMainSync(() -> act.get().finish());
    }

    static void collect(View v, List<String> out) {
        if (v instanceof TextView) out.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), out);
    }

    @Test public void t19_noScreenOfItsOwnOnTap() {
        // الضغطة على الأيقونة ما تفتحش شاشة التطبيق: النافذة صغيرة وشفافة والشاشة الرئيسية ظاهرة وراها
        Tap t = launchAt(icon(0.6f, 0.6f));
        WindowManager.LayoutParams lp = t.getWindow().getAttributes();
        assertTrue((lp.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
        assertTrue((lp.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) == 0);
        assertTrue(lp.width > 0 && lp.width < screen().width());
        assertNull("ما لازمش يكون فيه شاشة الإعدادات", findSetup());
        ins.runOnMainSync(t::finish);
    }

    @Test public void t20_findsIconWhenLauncherSendsNoBounds() {
        assertTrue("خدمة إمكانية الوصول", waitFor(() -> Acc.me != null, 15000));
        Acc.homeOverride = PKG;
        FakeHome.icon = null;
        ctx.startActivity(new Intent().setClassName(PKG, PKG + ".FakeHome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue(waitFor(() -> FakeHome.icon != null && FakeHome.icon.isShown(), 8000));
        SystemClock.sleep(800);
        int[] loc = new int[2];
        int[] size = new int[2];
        ins.runOnMainSync(() -> { FakeHome.icon.getLocationOnScreen(loc); size[0] = FakeHome.icon.getWidth(); size[1] = FakeHome.icon.getHeight(); });
        // مثل سامسونج: الضغطة توصل بدون مكان الأيقونة
        ctx.startActivity(new Intent(ctx, Tap.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue(waitFor(() -> Tap.live != null && Tap.live.placedBy != null && Tap.live.hasWindowFocus(), 8000));
        Tap t = Tap.live;
        assertEquals("إمكانية الوصول", t.placedBy);
        float density = ctx.getResources().getDisplayMetrics().density;
        int[] w = new int[2];
        ins.runOnMainSync(() -> t.orb().getLocationOnScreen(w));
        float cx = w[0] + t.iconInWindow.centerX(), cy = w[1] + t.iconInWindow.centerY();
        float iconCx = loc[0] + size[0] / 2f, iconCy = loc[1] + 8 * density + 28 * density; // مركز الصورة (فوق الاسم)
        assertEquals("مركز الحركة أفقياً", iconCx, cx, 6 * density);
        assertEquals("مركز الحركة عمودياً", iconCy, cy, 14 * density);
        ins.runOnMainSync(t::finish);
        Acc.homeOverride = null;
    }

    @Test public void t21_tapOnRealIconOutsideWindowExecutes() {
        Rect scr = screen();
        Tap t = launchAt(icon(0.5f, 0.62f));
        Tap.fakeHeard.add("الساعة كم");
        assertTrue("ما سمعش", waitFor(() -> Tap.lastTrail != null && Tap.lastTrail.contains("سمعت"), 6000));
        // لمسة برا نافذتنا، والشاشة الرئيسية تعيد فتح الاختصار (هكي تجي الضغطة على الأيقونة الحقيقية)
        tapScreen(scr.width() / 2f, Math.min(scr.height() * 0.3f, t.windowRect.top - 120));
        ctx.startActivity(new Intent(ctx, Tap.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finished(10000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
    }

    // ------------------------------------------------ تجربة حقيقية: الأيقونة في الشاشة الرئيسية + مكالمة لجهة اتصال

    static android.view.accessibility.AccessibilityNodeInfo findOnHome(String label) {
        List<android.view.accessibility.AccessibilityNodeInfo> stack = new ArrayList<>();
        for (android.view.accessibility.AccessibilityWindowInfo w : ua().getWindows()) if (w.getRoot() != null) stack.add(w.getRoot());
        if (stack.isEmpty() && ua().getRootInActiveWindow() != null) stack.add(ua().getRootInActiveWindow());
        while (!stack.isEmpty()) {
            android.view.accessibility.AccessibilityNodeInfo n = stack.remove(stack.size() - 1);
            if (n == null) continue;
            CharSequence pk = n.getPackageName();
            String t = (n.getText() == null ? "" : n.getText().toString()) + "|" + (n.getContentDescription() == null ? "" : n.getContentDescription().toString());
            if (pk != null && !PKG.contentEquals(pk) && (t.startsWith(label + "|") || t.endsWith("|" + label)) && n.isVisibleToUser()) return n;
            for (int i = 0; i < n.getChildCount(); i++) stack.add(n.getChild(i));
        }
        return null;
    }

    static boolean clickText(String... texts) {
        for (String t : texts) {
            android.view.accessibility.AccessibilityNodeInfo r = ua().getRootInActiveWindow();
            if (r == null) continue;
            for (android.view.accessibility.AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByText(t)) {
                android.view.accessibility.AccessibilityNodeInfo x = n;
                while (x != null && !x.isClickable()) x = x.getParent();
                if (x != null && x.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return true;
            }
        }
        return false;
    }

    static boolean inCall() {
        try { return ctx.getSystemService(android.telecom.TelecomManager.class).isInCall(); } catch (SecurityException e) { return false; }
    }

    /** ضغطة على الأيقونة الحقيقية، كلام، ضغطة ثانية على نفس الأيقونة → لازم المكالمة تطلع. */
    static String realRun(Rect icon) {
        Tap.lastResult = null;
        Tap.fakeHeard.clear();
        Tap.fakeHeard.add("اتصل بعبد العظيم");
        tapScreen(icon.centerX(), icon.centerY());
        assertTrue("الضغطة الأولى على الأيقونة ما فتحتش الاستماع", waitFor(() -> Tap.live != null && Tap.live.placedBy != null, 10000));
        assertTrue("ما سمعش الكلام", waitFor(() -> Tap.lastTrail != null && Tap.lastTrail.contains("سمعت"), 6000));
        SystemClock.sleep(2200);
        // المكان النهائي (بعد إعادة البحث لو الشاشة الرئيسية كانت في حركة الانتقال)
        String placed = Tap.live.placedBy;
        tapScreen(icon.centerX(), icon.centerY());
        finished(25000);
        String trail = Tap.lastTrail;
        assertTrue("ما نفّذش (" + placed + "): " + Tap.lastResult + "\n" + trail, Tap.lastOk);
        assertTrue("المكالمة ما طلعتش (" + placed + ")\n" + trail, waitFor(DeviceTest::inCall, 10000));
        assertTrue("الاسم في التنفيذ: " + Tap.lastResult, Tap.lastResult.contains("عبد العظيم") && !Tap.lastResult.contains("بعبد"));
        sh("input keyevent KEYCODE_ENDCALL");
        waitFor(() -> !inCall(), 8000);
        // شاشة «انتهت المكالمة» تقعد ثواني فوق كل شي: نستنو لين الشاشة الرئيسية ترجع قدام
        waitFor(() -> {
            sh("input keyevent KEYCODE_HOME");
            SystemClock.sleep(700);
            String top = sh("dumpsys activity activities");
            int i = top.indexOf("topResumedActivity");
            if (i < 0) i = top.indexOf("mResumedActivity");
            String line = i < 0 ? "" : top.substring(i, Math.min(top.length(), i + 200));
            return line.contains("launcher") || line.contains("Launcher");
        }, 15000);
        SystemClock.sleep(1500);
        return placed;
    }

    @Test public void t23_realHomeScreenIconCallsContact() throws Exception {
        assertTrue("خدمة إمكانية الوصول", waitFor(() -> Acc.me != null, 15000));
        // جهة اتصال حقيقية
        ArrayList<android.content.ContentProviderOperation> ops = new ArrayList<>();
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, "عبد العظيم").build());
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, "0912223344")
                .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, 2).build());
        ctx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
        People.reset();
        assertTrue("جهة الاتصال ما انضافتش", waitFor(() -> { People.reset(); return People.find(ctx, "عبد العظيم") != null; }, 8000));

        // نضيف الأيقونة للشاشة الرئيسية الحقيقية (زي زر «أضف الأيقونة»)
        ctx.startActivity(new Intent(ctx, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue(waitFor(() -> findSetup() != null, 8000));
        Setup st = findSetup();
        ins.runOnMainSync(() -> Setup.pin(st));
        assertTrue("نافذة الإضافة للشاشة الرئيسية ما ظهرتش", waitFor(() -> clickText("Add to home screen", "Add automatically", "ADD AUTOMATICALLY", "Add"), 10000));
        SystemClock.sleep(1500);
        ins.runOnMainSync(st::finish);
        sh("input keyevent KEYCODE_HOME");
        SystemClock.sleep(2000);
        android.view.accessibility.AccessibilityNodeInfo node = null;
        for (int i = 0; i < 10 && node == null; i++) { node = findOnHome("أمر"); if (node == null) SystemClock.sleep(500); }
        assertNotNull("الأيقونة ما ظهرتش في الشاشة الرئيسية", node);
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        Rect icon = Acc.iconFromCell(b);

        // 1) الشاشة الرئيسية تبعت مكان الأيقونة
        String p1 = realRun(icon);
        // 2) زي سامسونج: ما تبعتش المكان → نلقوها بإمكانية الوصول
        Prefs.of(ctx).edit().putBoolean("dbgIgnoreBounds", true).apply();
        String p2 = realRun(icon);
        assertEquals("ما لقاش الأيقونة بإمكانية الوصول\n" + Tap.lastTrail, "إمكانية الوصول", p2);
        // 3) أسوأ حالة: ما لقيناش المكان أبداً → الضغطة على الأيقونة الحقيقية برا نافذتنا لازم تنفّذ برضو
        Prefs.of(ctx).edit().putBoolean("dbgNoFind", true).apply();
        String p3 = realRun(icon);
        assertEquals("المكان الاحتياطي", p3);
        android.util.Log.i("AmrTest", "مكان 1=" + p1 + " 2=" + p2 + " 3=" + p3);
    }

    @Test public void t24_micTestAndSpeechSettings() {
        Tap.fakeHeard.add("اتصل بعبد العظيم");
        ctx.startActivity(new Intent(ctx, Tap.class).putExtra(Tap.EXTRA_MICTEST, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finished(20000);
        assertTrue(Tap.lastResult, Tap.lastOk);
        assertEquals("سمعت: «اتصل بعبد العظيم»", Tap.lastResult);
        // تجربة الميكروفون ما تنفّذش الأمر
        assertFalse(inCall());
        // الإعدادات فيها قسم التعرّف
        ctx.startActivity(new Intent(ctx, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue(waitFor(() -> findSetup() != null, 8000));
        List<String> texts = new ArrayList<>();
        Setup st = findSetup();
        ins.runOnMainSync(() -> collect(st.getWindow().getDecorView(), texts));
        String all = String.join("|", texts);
        for (String must : new String[]{"التعرّف على كلامك", "جرّب الميكروفون", "طريقة الاستماع", "محرك التعرّف", "نافذة قوقل"})
            assertTrue("ناقص: " + must, all.contains(must));
        assertTrue(Setup.report(ctx).contains("المحرك:"));
        ins.runOnMainSync(st::finish);
    }

    static Bundle results(String... t) {
        Bundle b = new Bundle();
        b.putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(java.util.Arrays.asList(t)));
        return b;
    }

    /** نفس اللي صار في جوال عماد (تقرير 1.5): المحرك يطلّع الكلام جزئي، وبعدين نتيجة نهائية فاضية أو «ما تطابقش». */
    @Test public void t25_engineGivesPartialsThenEmptyOrNoMatch() {
        Tap.fakeMic = false;
        Tap.noEngine = true;
        try {
            Rect ic = icon(0.4f, 0.6f);
            // 1) جزئي ثم «ما تطابقش» (السطر 47 في التقرير)
            Tap t = launchAt(ic);
            android.speech.RecognitionListener l = t.listenerForTest();
            ins.runOnMainSync(() -> {
                l.onReadyForSpeech(new Bundle());
                l.onPartialResults(results("اتصل"));
                l.onPartialResults(results("الساعة كم"));
                l.onPartialResults(results(""));
                l.onError(android.speech.SpeechRecognizer.ERROR_NO_MATCH);
            });
            SystemClock.sleep(400);
            tapScreen(ic.centerX(), ic.centerY());
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
            // 2) جزئي ثم نتيجة نهائية فاضية
            t = launchAt(ic);
            android.speech.RecognitionListener l2 = t.listenerForTest();
            ins.runOnMainSync(() -> {
                l2.onPartialResults(results("الساعة كم"));
                l2.onResults(results(""));
            });
            SystemClock.sleep(400);
            tapScreen(ic.centerX(), ic.centerY());
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            // 3) الضغطة وهو لسه في الجزئي (قبل أي نتيجة)
            t = launchAt(ic);
            android.speech.RecognitionListener l3 = t.listenerForTest();
            ins.runOnMainSync(() -> { l3.onPartialResults(results("الساعة كم")); l3.onPartialResults(results("")); });
            SystemClock.sleep(400);
            tapScreen(ic.centerX(), ic.centerY());
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            // 4) تجربة الميكروفون بنفس السلوك
            ctx.startActivity(new Intent(ctx, Tap.class).putExtra(Tap.EXTRA_MICTEST, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            assertTrue(waitFor(() -> Tap.live != null && Tap.live.placedBy != null, 8000));
            android.speech.RecognitionListener l4 = Tap.live.listenerForTest();
            ins.runOnMainSync(() -> { l4.onPartialResults(results("اتصل بعبد العظيم")); l4.onError(android.speech.SpeechRecognizer.ERROR_NO_MATCH); });
            finished(15000);
            assertEquals("سمعت: «اتصل بعبد العظيم»", Tap.lastResult);
        } finally {
            Tap.fakeMic = true;
            Tap.noEngine = false;
        }
    }

    /** تقرير 1.6: طريقة «نافذة قوقل» كانت تلغي بعد نص ثانية «لأنك سكتت». */
    @Test public void t26_googleDialogModeWaitsForAnswer() {
        Prefs.of(ctx).edit().putString("listen2", "google").putBoolean(Prefs.OFFLINE, true).apply();
        Tap.googleOverride = new android.content.ComponentName(PKG, PKG + ".FakeGoogle");
        try {
            FakeGoogle.answer = "الساعة كم";
            Rect ic = icon(0.4f, 0.6f);
            Intent i = new Intent(ctx, Tap.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setSourceBounds(ic);
            ctx.startActivity(i);
            assertTrue(waitFor(() -> Tap.live != null, 6000));
            finished(15000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
            assertFalse(Tap.lastTrail, Tap.lastTrail.contains("سكتت"));
            // لو قفلت النافذة بدون كلام
            FakeGoogle.answer = null;
            ctx.startActivity(i);
            assertTrue(waitFor(() -> Tap.live != null, 6000));
            finished(15000);
            assertEquals("ما سمعتش حاجة", Tap.lastResult);
        } finally {
            Tap.googleOverride = null;
        }
    }

    /** محرك ما يدعمش اللغة أو يعلق: ننتقلوا للمحرك اللي بعده في نفس الضغطة، والأمر يكمل. */
    @Test public void t27_engineFallsBackAndCommandStillRuns() {
        Tap.fakeMic = false;
        Tap.noEngine = true;
        Tap.enginesOverride = java.util.Arrays.asList("ondevice", "com.example/.Fake", "system");
        try {
            Rect ic = icon(0.4f, 0.6f);
            Tap t = launchAt(ic);
            android.speech.RecognitionListener l = t.listenerForTest();
            ins.runOnMainSync(() -> l.onError(13));
            ins.runOnMainSync(() -> { l.onError(11); });
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("نبدّل لـ افتراضي الجهاز"));
            assertEquals(Tap.Phase.LISTEN, t.phase());
            ins.runOnMainSync(() -> { l.onPartialResults(results("الساعة كم")); l.onError(android.speech.SpeechRecognizer.ERROR_NO_MATCH); });
            SystemClock.sleep(400);
            tapScreen(ic.centerX(), ic.centerY());
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            // لو خلصت كل المحركات: رسالة واضحة، مش سكوت
            t = launchAt(ic);
            android.speech.RecognitionListener l2 = t.listenerForTest();
            ins.runOnMainSync(() -> { l2.onError(13); l2.onError(13); l2.onError(13); });
            finished(8000);
            assertFalse(Tap.lastOk);
            assertTrue(Tap.lastResult, Tap.lastResult.contains("نافذة قوقل"));
        } finally {
            Tap.fakeMic = true;
            Tap.noEngine = false;
            Tap.enginesOverride = null;
        }
    }

    /** عند عماد 2509 جهة اتصال: الفهم والتجهيز لازم يكونوا سريعين. */
    @Test public void t28_fastWithThousandsOfContacts() throws Exception {
        // «عبد العظيم» تنضاف في t23؛ لو الاختبار هذا يشتغل في محاكي لحاله (التقسيم على أكثر من محاكي) نضيفها هنا بنفس الطريقة
        People.reset();
        if (People.find(ctx, "عبد العظيم") == null) {
            ArrayList<android.content.ContentProviderOperation> one = new ArrayList<>();
            one.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
            one.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, "عبد العظيم").build());
            one.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, "0912223344")
                    .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, 2).build());
            ctx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, one);
            assertTrue("جهة الاتصال ما انضافتش", waitFor(() -> { People.reset(); return People.find(ctx, "عبد العظيم") != null; }, 8000));
        }
        String[] first = {"محمد", "أحمد", "علي", "عبد الله", "خالد", "سالم", "عمر", "يوسف", "مصطفى", "طارق", "Mohamed", "Ahmed"};
        String[] last = {"الشريف", "العبيدي", "المسماري", "الفيتوري", "البرعصي", "Alsharif", "بن علي"};
        java.util.Random r = new java.util.Random(3);
        for (int batch = 0; batch < 16; batch++) {
            ArrayList<android.content.ContentProviderOperation> ops = new ArrayList<>();
            for (int i = 0; i < 160; i++) {
                int base = ops.size();
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, base)
                        .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                                first[r.nextInt(first.length)] + " " + last[r.nextInt(last.length)] + " " + batch + i).build());
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, base)
                        .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, "09" + (10000000 + batch * 1000 + i))
                        .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, 2).build());
            }
            ctx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
        }
        People.reset();
        assertTrue("جهات الاتصال: " + People.all(ctx).size(), People.all(ctx).size() >= 2400);
        People.reset();
        long t0 = SystemClock.uptimeMillis();
        People.index(ctx);
        long build = SystemClock.uptimeMillis() - t0;
        t0 = SystemClock.uptimeMillis();
        for (int i = 0; i < 20; i++) {
            List<Cmd> l = Cmd.parse("اتصل بعبد العظيم", People.matcher(ctx), System.currentTimeMillis());
            assertEquals("عبد العظيم", l.get(0).who);
            assertNotNull(People.find(ctx, l.get(0).who));
        }
        long per = (SystemClock.uptimeMillis() - t0) / 20;
        assertTrue("بناء الفهرس " + build + " ملي ثانية", build < 6000);
        assertTrue("كل أمر " + per + " ملي ثانية", per < 150);
        // ومن الأيقونة: الأمر يتنفذ والمكالمة تطلع
        typed("اتصل بعبد العظيم");
        finished(20000);
        assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        assertTrue("المكالمة ما طلعتش", waitFor(DeviceTest::inCall, 10000));
        sh("input keyevent KEYCODE_ENDCALL");
        waitFor(() -> !inCall(), 8000);
    }

    /** الضغطة الثانية بسرعة بعد آخر كلمة: نستنو المحرك يكمّل الجملة، وما نفتحوش الإعدادات لو فيه صوت. */
    @Test public void t29_secondTapWaitsForLastWord() {
        Tap.fakeMic = false;
        Tap.noEngine = true;
        try {
            Rect ic = icon(0.4f, 0.6f);
            // 1) الجزئي «الساعة» فقط وقت الضغطة، والمحرك يرجّع «الساعة كم» بعدها
            Tap t = launchAt(ic);
            android.speech.RecognitionListener l = t.listenerForTest();
            ins.runOnMainSync(() -> { l.onRmsChanged(9f); l.onPartialResults(results("الساعة")); });
            tapScreen(ic.centerX(), ic.centerY());
            SystemClock.sleep(300);
            assertNotNull("انقفل قبل ما يكمّل الجملة", Tap.live);
            ins.runOnMainSync(() -> l.onResults(results("الساعة كم")));
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("الكلام كامل: «الساعة كم»"));
            // 2) ما طلعش جزئي بعد لكن فيه صوت: ما يفتحش الإعدادات، يستنى الجملة
            t = launchAt(ic);
            android.speech.RecognitionListener l2 = t.listenerForTest();
            ins.runOnMainSync(() -> l2.onRmsChanged(9f));
            tapScreen(ic.centerX(), ic.centerY());
            SystemClock.sleep(300);
            ins.runOnMainSync(() -> l2.onResults(results("الساعة كم")));
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
            // 3) المحرك ما رجّعش شي: بعد المهلة نعتمد الجزئي
            t = launchAt(ic);
            android.speech.RecognitionListener l3 = t.listenerForTest();
            ins.runOnMainSync(() -> { l3.onRmsChanged(9f); l3.onPartialResults(results("الساعة كم")); });
            tapScreen(ic.centerX(), ic.centerY());
            finished(10000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("نعتمد اللي عندنا"));
            // 4) ما فيش صوت ولا كلام: الضغطتين = الإعدادات (زي قبل)
            t = launchAt(ic);
            tapScreen(ic.centerX(), ic.centerY());
            finished(6000);
            assertEquals("الإعدادات", Tap.lastResult);
            Setup st = null;
            if (waitFor(() -> findSetup() != null, 4000)) { st = findSetup(); Setup f = st; ins.runOnMainSync(f::finish); }
        } finally {
            Tap.fakeMic = true;
            Tap.noEngine = false;
        }
    }

    static void addContact(String name, String number) throws Exception {
        ArrayList<android.content.ContentProviderOperation> ops = new ArrayList<>();
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build());
        ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, 1).build());
        ctx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
        People.reset();
    }

    /** فيديو عماد (2.0): «اتصل بعبد العظيم» اتصل بـ«عبودي»، و«افتح وتساب وابعت رسالة لوليد» ما انفهمش. */
    @Test public void t30_videoCasesWithRealContacts() throws Exception {
        addContact("عبدالرزاق", "0913334455");
        addContact("عبودي", "0914445566");
        addContact("وليد صميدة", "0915556677");
        assertTrue(waitFor(() -> { People.reset(); return People.find(ctx, "عبودي") != null && People.find(ctx, "وليد صميدة") != null; }, 8000));
        // 1) الاسم محفوظ ملصوق ومنطوق بمسافة: لازم يتصل بعبدالرزاق مش عبودي، وبدون سؤال (تطابق كامل)
        typed("اتصل بعبد الرزاق");
        finished(20000);
        assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        assertTrue(Tap.lastTrail, Tap.lastTrail.contains("0913334455") && !Tap.lastTrail.contains("0914445566"));
        assertTrue("المكالمة ما طلعتش", waitFor(DeviceTest::inCall, 10000));
        sh("input keyevent KEYCODE_ENDCALL");
        waitFor(() -> !inCall(), 8000);
        SystemClock.sleep(1500);
        // 2) اسم مش موجود («عبد الحميد»): ما يتصلش بعبودي من غير ما يسأل؛ نقوله «لا»
        Tap.fakeHeard.clear();
        Tap.fakeHeard.add("لا");
        typed("اتصل بعبد الحميد");
        finished(30000);
        assertFalse(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        assertFalse("اتصل بالغلط", inCall());
        assertFalse(Tap.lastTrail, Tap.lastTrail.contains("نجح"));
        // 3) «افتح وتساب وابعت رساله لوليد صميده»: يسأل «شن نقوله؟»، ويبعت على واتساب
        assertTrue(waitFor(() -> Acc.me != null, 15000));
        Runner.waPackageOverride = PKG;
        Runner.waIntentOverride = new Intent().setClassName(PKG, PKG + ".FakeChat");
        FakeChat.sent = null;
        try {
            Tap.fakeHeard.clear();
            Tap.fakeHeard.add("جاي في الطريق");
            Tap.fakeHeard.add("ارسل");
            typed("افتح وتساب وابعت رساله لوليد صميده");
            finished(40000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertEquals("جاي في الطريق", FakeChat.sent);
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("وليد صميدة"));
        } finally {
            Runner.waPackageOverride = null;
            Runner.waIntentOverride = null;
        }
    }

    /**
     * الطريقة اللي يستعملها عماد («نافذة قوقل») من أول لآخر: الأمر، سؤال «شن نقوله؟»، والتأكيد «نرسل ولا لا؟»
     * كلهم بنافذة قوقل، والرسالة تنبعت فعلاً.
     */
    @Test public void t31_googleModeFullFlowWithQuestions() throws Exception {
        assertTrue(waitFor(() -> Acc.me != null, 15000));
        Prefs.of(ctx).edit().putString("listen2", "google").apply();
        Tap.googleOverride = new android.content.ComponentName(PKG, PKG + ".FakeGoogle");
        Runner.waPackageOverride = PKG;
        Runner.waIntentOverride = new Intent().setClassName(PKG, PKG + ".FakeChat");
        FakeChat.sent = null;
        try {
            if (People.find(ctx, "وليد صميدة") == null) addContact("وليد صميدة", "0915556677");
            FakeGoogle.answers.clear();
            FakeGoogle.answers.add("افتح وتساب وابعت رساله لوليد صميده");
            FakeGoogle.answers.add("انا في الطريق");
            FakeGoogle.answers.add("ارسل");
            FakeGoogle.opened = 0;
            Rect ic = icon(0.4f, 0.6f);
            Intent i = new Intent(ctx, Tap.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setSourceBounds(ic);
            ctx.startActivity(i);
            assertTrue(waitFor(() -> Tap.live != null, 6000));
            finished(60000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertEquals("انا في الطريق", FakeChat.sent);
            assertEquals("نافذة قوقل انفتحت للأمر والسؤال والتأكيد\n" + Tap.lastTrail, 3, FakeGoogle.opened);
            // «لا» في التأكيد: ما ينبعتش
            FakeChat.sent = null;
            FakeGoogle.answers.clear();
            FakeGoogle.answers.add("ابعت لوليد صميده جاي");
            FakeGoogle.answers.add("لا");
            ctx.startActivity(i);
            assertTrue(waitFor(() -> Tap.live != null, 6000));
            finished(40000);
            assertFalse(Tap.lastOk);
            assertNull(FakeChat.sent);
            // مكالمة لاسم مش أكيد: يسأل بنافذة قوقل، و«اتصل» = موافقة
            FakeGoogle.answers.clear();
            FakeGoogle.answers.add("اتصل بعبد الحميد");
            FakeGoogle.answers.add("لا");
            ctx.startActivity(i);
            assertTrue(waitFor(() -> Tap.live != null, 6000));
            finished(40000);
            assertFalse(Tap.lastResult, Tap.lastOk);
            assertFalse(inCall());
        } finally {
            Tap.googleOverride = null;
            Runner.waPackageOverride = null;
            Runner.waIntentOverride = null;
            FakeGoogle.answers.clear();
        }
    }

    /** المحرك الصامت: المهلة خلصت والكلام جزئي بس → نعتمده بدل «ما جاوبتش». */
    @Test public void t32_answerTimeoutUsesPartial() {
        Tap.fakeMic = false;
        Tap.noEngine = true;
        Prefs.of(ctx).edit().putInt(Prefs.CONFIRM_WAIT, 5).apply();
        try {
            typed("ابعت مسج ل 15555215554 تجربة مهلة");
            assertTrue(waitFor(() -> Tap.live != null && Tap.live.phase() == Tap.Phase.CONFIRM && Tap.lastTrail != null && Tap.lastTrail.contains("سؤال"), 15000));
            SystemClock.sleep(2500);
            android.speech.RecognitionListener l = Tap.live.listenerForTest();
            ins.runOnMainSync(() -> l.onPartialResults(results("ارسل")));
            finished(40000);
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        } finally {
            Tap.fakeMic = true;
            Tap.noEngine = false;
        }
    }

    static void addCallLog(String number, int type, long when) {
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(android.provider.CallLog.Calls.NUMBER, number);
        v.put(android.provider.CallLog.Calls.TYPE, type);
        v.put(android.provider.CallLog.Calls.DATE, when);
        v.put(android.provider.CallLog.Calls.DURATION, 60);
        v.put(android.provider.CallLog.Calls.NEW, 0);
        ctx.getContentResolver().insert(android.provider.CallLog.Calls.CONTENT_URI, v);
    }

    /** خمس جهات اتصال «وليد اختبار …»: يتصل مباشرة باللي تتصل بيه أكثر، بدون سؤال. */
    @Test public void t33_samePrefixCallsMostUsed() throws Exception {
        addContact("وليد اختبار الشغل", "0921111111");
        addContact("وليد اختبار البيت", "0922222222");
        addContact("وليد اختبار 3", "0923333333");
        addContact("وليد اختبار المصرف ليبيانا", "0924444444");
        addContact("وليد اختبار", "0925555555");
        long now = System.currentTimeMillis();
        for (int i = 0; i < 6; i++) addCallLog("0922222222", android.provider.CallLog.Calls.OUTGOING_TYPE, now - i * 86400_000L);
        addCallLog("0921111111", android.provider.CallLog.Calls.OUTGOING_TYPE, now - 200L * 86400_000L);
        People.reset();
        synchronized (People.class) { }
        assertTrue(waitFor(() -> { People.reset(); return People.find(ctx, "وليد اختبار البيت") != null; }, 8000));
        People.Person p = People.find(ctx, "وليد اختبار");
        assertEquals("0922222222", p.number);
        assertTrue("الدرجة " + p.score, p.score >= 85);
        // من الأيقونة: بدون سؤال، المكالمة للرقم الأكثر استعمالاً
        typed("اتصل بوليد اختبار");
        finished(20000);
        assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        assertTrue(Tap.lastTrail, Tap.lastTrail.contains("0922222222"));
        assertFalse("سأل رغم إن الاسم واضح\n" + Tap.lastTrail, Tap.lastTrail.contains("سؤال"));
        assertTrue("المكالمة ما طلعتش", waitFor(DeviceTest::inCall, 10000));
        sh("input keyevent KEYCODE_ENDCALL");
        waitFor(() -> !inCall(), 8000);
        // اسم كامل محدد يتصل بيه هو حتى لو مش الأكثر
        People.Person q = People.find(ctx, "وليد اختبار الشغل");
        assertEquals("0921111111", q.number);
        // «أمر» يحسب اتصالاته هو كمان: بعد أوامر لرقم ثاني يولي هو الأكثر
        for (int i = 0; i < 12; i++) People.used(ctx, "0924444444");
        assertEquals("0924444444", People.find(ctx, "وليد اختبار").number);
    }

    /** فيديو 2.3: سمع «اتصل بوليد سميده» وقعد معلّق. توا ينفذ بمجرد ما تكمل كلامك، بدون ضغطة. */
    @Test public void t34_autoRunCallsWithoutSecondTap() throws Exception {
        Prefs.set(ctx, Prefs.AUTO_RUN, true);
        addContact("وليد اختبار التنفيذ", "0926666666");
        People.reset();
        assertTrue(waitFor(() -> { People.reset(); return People.find(ctx, "وليد اختبار التنفيذ") != null; }, 8000));
        Rect ic = icon(0.5f, 0.5f);
        Tap.fakeHeard.add("اتصل بوليد اختبار التنفيذ");
        launchAt(ic);
        finished(12000); // ما فيش أي ضغطة
        assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
        assertTrue(Tap.lastTrail, Tap.lastTrail.contains("ننفذ على طول"));
        assertTrue("المكالمة ما طلعتش", waitFor(DeviceTest::inCall, 10000));
        sh("input keyevent KEYCODE_ENDCALL");
        waitFor(() -> !inCall(), 8000);
    }

    /** نفس سلوك محرك جوالك: يطلّع كلام جزئي وبعدين يقعد يسمع ضجة بدون نتيجة نهائية — لازم ينفذ برضو. */
    @Test public void t35_autoRunWhenEngineHangsOnPartials() {
        Prefs.set(ctx, Prefs.AUTO_RUN, true);
        Tap.fakeMic = false;
        Tap.noEngine = true;
        try {
            Rect ic = icon(0.4f, 0.6f);
            Tap t = launchAt(ic);
            android.speech.RecognitionListener l = t.listenerForTest();
            ins.runOnMainSync(() -> { l.onReadyForSpeech(new Bundle()); l.onPartialResults(results("الساعة")); });
            SystemClock.sleep(300);
            ins.runOnMainSync(() -> l.onPartialResults(results("الساعة كم")));
            long t0 = SystemClock.uptimeMillis();
            // ضجة مستمرة (المحرك ما يقفلش الجملة)
            while (Tap.live != null && SystemClock.uptimeMillis() - t0 < 6000) {
                ins.runOnMainSync(() -> { Tap x = Tap.live; if (x != null) x.listenerForTest().onRmsChanged(8f); });
                SystemClock.sleep(100);
            }
            finished(4000);
            long took = SystemClock.uptimeMillis() - t0;
            assertTrue(Tap.lastResult + "\n" + Tap.lastTrail, Tap.lastOk);
            assertTrue(Tap.lastResult, Tap.lastResult.startsWith("الساعة"));
            assertTrue("خذا " + took + " ملي ثانية (لين تسكر النافذة)", took < 4500);
        } finally { Tap.noEngine = false; Tap.fakeMic = true; }
    }

    /** «افتح واتساب» وبعدين سكتة قصيرة و«اتصل بفلان»: ما ينفذش الفتح بروحه بدري. */
    @Test public void t36_autoRunWaitsForRestAfterOpen() {
        Prefs.set(ctx, Prefs.AUTO_RUN, true);
        Tap.fakeMic = false;
        Tap.noEngine = true;
        try {
            Rect ic = icon(0.4f, 0.6f);
            Tap t = launchAt(ic);
            android.speech.RecognitionListener l = t.listenerForTest();
            ins.runOnMainSync(() -> { l.onPartialResults(results("افتح واتساب")); l.onResults(results("افتح واتساب")); });
            SystemClock.sleep(1300);
            assertNotNull("نفّذ الفتح بدري", Tap.live);
            ins.runOnMainSync(() -> { l.onPartialResults(results("اتصل بوليد اختبار التنفيذ")); l.onResults(results("اتصل بوليد اختبار التنفيذ")); });
            finished(8000);
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("ننفذ على طول"));
            assertTrue(Tap.lastTrail, Tap.lastTrail.contains("اتصل بوليد"));
            assertFalse("ما فهمهاش أمر واحد\n" + Tap.lastTrail, Tap.lastResult != null && Tap.lastResult.contains("ما لقيتش تطبيق"));
        } finally { Tap.noEngine = false; Tap.fakeMic = true; }
    }

    static Setup findSetup() {
        AtomicReference<Setup> s = new AtomicReference<>();
        ins.runOnMainSync(() -> {
            for (android.app.Activity a : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) if (a instanceof Setup) s.set((Setup) a);
        });
        return s.get();
    }
}
