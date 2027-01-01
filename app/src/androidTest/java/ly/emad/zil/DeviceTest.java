package ly.emad.zil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** على محاكي أندرويد حقيقي: الأرشيف، قارئ الإشعارات الحقيقي، حفظ الوسائط، قراءة الصور، والشاشات. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DeviceTest {
    static Instrumentation ins;
    static Context ctx;
    static final String PKG = "ly.emad.zil";

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ctx = ins.getTargetContext();
        Ui.init(ctx);
        Prefs.apply(ctx);
    }

    static String sh(String cmd) {
        try {
            ParcelFileDescriptor pfd = ins.getUiAutomation().executeShellCommand(cmd);
            StringBuilder b = new StringBuilder();
            try (FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) > 0) b.append(new String(buf, 0, r));
            }
            return b.toString();
        } catch (Exception e) {
            return e.toString();
        }
    }

    static List<Db.In> one(String sender, String text, long ts) {
        return new ArrayList<>(Arrays.asList(new Db.In(sender, text, ts, false)));
    }

    @Test public void t01_ingestSkipsDuplicatesAndKeepsDeletedText() {
        Db db = Db.get(ctx);
        long ts = 1_700_000_000_000L;
        assertEquals(1, db.ingest("t.pkg", "أحمد", false, one("أحمد", "رقم الحساب 0123456789012", ts)));
        assertEquals("نفس الإشعار يتكرر: ما ينحفظش مرتين", 0, db.ingest("t.pkg", "أحمد", false, one("أحمد", "رقم الحساب 0123456789012", ts)));
        db.ingest("t.pkg", "أحمد", false, one("أحمد", "تم حذف هذه الرسالة", ts));
        List<Db.Msg> ms = db.messages("t.pkg", "أحمد", 10);
        assertEquals(1, ms.size());
        assertTrue(ms.get(0).deleted);
        assertEquals("النص الأصلي يبقى", "رقم الحساب 0123456789012", ms.get(0).text);
        assertEquals(1, db.convs("deleted", null).stream().filter(c -> c.conv.equals("أحمد")).count());
    }

    @Test public void t02_deletedWithSlightlyDifferentTime() {
        Db db = Db.get(ctx);
        long ts = 1_700_000_100_000L;
        db.ingest("t.pkg", "سالم", false, one("سالم", "الموضوع سري", ts));
        db.ingest("t.pkg", "سالم", false, one("سالم", "🚫 This message was deleted", ts + 900));
        List<Db.Msg> ms = db.messages("t.pkg", "سالم", 10);
        assertEquals(1, ms.size());
        assertTrue(ms.get(0).deleted);
        assertEquals("الموضوع سري", ms.get(0).text);
    }

    @Test public void t03_unrepliedCounter() {
        Db db = Db.get(ctx);
        long now = System.currentTimeMillis();
        db.ingest("t.pkg", "خالد", false, one("خالد", "وينك؟", now - 5000));
        assertTrue(conv(db, "خالد").unreplied());
        List<Db.In> mine = new ArrayList<>();
        mine.add(new Db.In(null, "جاي", now - 1000, true));
        db.ingest("t.pkg", "خالد", false, mine);
        assertFalse("ردّي ظهر في الإشعار", conv(db, "خالد").unreplied());
        db.ingest("t.pkg", "خالد", false, one("خالد", "تمام", now));
        assertTrue(conv(db, "خالد").unreplied());
        db.markHandled("t.pkg", "خالد");
        assertFalse(conv(db, "خالد").unreplied());
    }

    static Db.Conv conv(Db db, String name) {
        for (Db.Conv c : db.convs("all", null)) if (c.conv.equals(name)) return c;
        throw new AssertionError("no conv " + name);
    }

    @Test public void t04_newNumberLoggedWithCountry() {
        Db db = Db.get(ctx);
        db.ingest("t.pkg", "+216 22 345 678", false, one("+216 22 345 678", "السلام عليكم", System.currentTimeMillis()));
        boolean found = false;
        for (Db.Num n : db.numbers()) {
            if (n.number.equals("+21622345678")) { found = true; assertEquals("TN", n.region); }
        }
        assertTrue(found);
        assertEquals("تونس", Phones.country("TN"));
    }

    @Test public void t05_realNotificationListener_readsAndCatchesDelete() throws Exception {
        Prefs.of(ctx).edit().putStringSet("testPkgs", new HashSet<>(Arrays.asList(PKG))).commit();
        sh("pm grant " + PKG + " android.permission.POST_NOTIFICATIONS");
        sh("cmd notification allow_listener " + PKG + "/" + PKG + ".Listener");
        long deadline = SystemClock.uptimeMillis() + 20000;
        while (!Prefs.listenerOn(ctx) && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(300);
        assertTrue("قارئ الإشعارات مفعّل", Prefs.listenerOn(ctx));

        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("t", "test", NotificationManager.IMPORTANCE_DEFAULT));
        Person me = new Person.Builder().setName("أنا").build();
        Person mo = new Person.Builder().setName("محمد").build();
        long ts = System.currentTimeMillis() - 2000;
        Notification n = new Notification.Builder(ctx, "t").setSmallIcon(R.drawable.ic_tile)
                .setStyle(new Notification.MessagingStyle(me).setConversationTitle("قروب الفرع").setGroupConversation(true)
                        .addMessage("حوّل على الحساب0123456789012 واتصل على الرقم0927654321يستنى", ts, mo))
                .build();
        nm.notify(77, n);
        Db db = Db.get(ctx);
        List<Db.Msg> ms = waitFor(db, "قروب الفرع", 1);
        assertEquals("محمد", ms.get(0).sender);
        assertFalse(ms.get(0).me);
        List<Extract.Hit> hits = Extract.find(ms.get(0).text);
        assertEquals(2, hits.size());
        assertEquals("0123456789012", hits.get(0).value);
        assertEquals("0927654321", hits.get(1).value);

        // واتساب يحدّث نفس الإشعار ويحط «تم حذف هذه الرسالة» مكان النص
        Notification d = new Notification.Builder(ctx, "t").setSmallIcon(R.drawable.ic_tile)
                .setStyle(new Notification.MessagingStyle(me).setConversationTitle("قروب الفرع").setGroupConversation(true)
                        .addMessage("تم حذف هذه الرسالة", ts, mo))
                .build();
        nm.notify(77, d);
        deadline = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < deadline && !db.messages(PKG, "قروب الفرع", 10).get(0).deleted) SystemClock.sleep(200);
        Db.Msg m = db.messages(PKG, "قروب الفرع", 10).get(0);
        assertTrue("انعلمت محذوفة", m.deleted);
        assertTrue("النص الأصلي محفوظ", m.text.contains("0123456789012"));
        nm.cancel(77);
    }

    static List<Db.Msg> waitFor(Db db, String conv, int n) {
        long deadline = SystemClock.uptimeMillis() + 20000;
        List<Db.Msg> ms = db.messages(PKG, conv, 50);
        while (ms.size() < n && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(200);
            ms = db.messages(PKG, conv, 50);
        }
        assertTrue("وصلت الرسالة من الإشعار الحقيقي", ms.size() >= n);
        return ms;
    }

    static Bitmap textImage(String... lines) {
        Bitmap b = Bitmap.createBitmap(1200, 200 + 110 * lines.length, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTextSize(64);
        for (int i = 0; i < lines.length; i++) c.drawText(lines[i], 60, 140 + 110 * i, p);
        return b;
    }

    @Test public void t06_offlineOcrReadsNumbers() throws Exception {
        Bitmap b = textImage("Account: 0123456789012", "Tel: 0912345678");
        String t = Ocr.offline(b);
        List<Extract.Hit> hits = Extract.find(t);
        boolean acc = false, tel = false;
        for (Extract.Hit h : hits) {
            if (h.kind == Extract.Kind.ACCOUNT && h.value.equals("0123456789012")) acc = true;
            if (h.kind == Extract.Kind.PHONE_LY && h.value.equals("0912345678")) tel = true;
        }
        assertTrue("الحساب من الصورة: " + t, acc);
        assertTrue("الهاتف من الصورة: " + t, tel);
    }

    @Test public void t07_mediaSavedAndSurvivesDelete() throws Exception {
        sh("appops set " + PKG + " MANAGE_EXTERNAL_STORAGE allow");
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (!Saver.allowed() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(200);
        assertTrue("إذن كل الملفات", Saver.allowed());
        File dir = new File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images");
        File voiceDir = new File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202651");
        assertTrue(dir.mkdirs() || dir.isDirectory());
        assertTrue(voiceDir.mkdirs() || voiceDir.isDirectory());
        File img = new File(dir, "IMG-20261221-WA0007.jpg");
        try (FileOutputStream o = new FileOutputStream(img)) { o.write(Ocr.jpeg(textImage("Tel 0912345678"))); }
        File voice = new File(voiceDir, "PTT-20261221-WA0003.opus");
        try (FileOutputStream o = new FileOutputStream(voice)) { o.write(new byte[]{'O', 'g', 'g', 'S', 1, 2, 3}); }
        long t = System.currentTimeMillis() - 5000;
        img.setLastModified(t);
        voice.setLastModified(t);
        Prefs.of(ctx).edit().putLong("mediaSince", 0).commit();

        int n = Saver.scan(ctx);
        assertTrue("انحفظت نسخة: " + n, n >= 2);
        Db.Media m = Db.get(ctx).nearest("com.whatsapp", Parse.IMAGE, t);
        assertNotNull(m);
        assertTrue(img.delete());
        assertTrue("النسخة تبقى بعد حذف الأصل", new File(m.path).exists());
        assertNotNull("الصوتية مربوطة بوقتها", Db.get(ctx).nearest("com.whatsapp", Parse.VOICE, t));
        assertEquals("ما تنسخش مرتين", 0, Saver.scan(ctx));
        voice.delete();
    }

    @Test public void t08_screensOpen() throws Exception {
        Db db = Db.get(ctx);
        db.ingest(PKG, "اختبار الشاشة", false, one("اختبار الشاشة", "كلمني على 0927654321", System.currentTimeMillis()));
        for (int tab = 0; tab < 4; tab++) {
            try (ActivityScenario<Main> s = ActivityScenario.launch(new Intent(ctx, Main.class).putExtra("tab", tab))) {
                s.onActivity(a -> assertNotNull(a.content));
            }
        }
        try (ActivityScenario<Chat> s = ActivityScenario.launch(new Intent(ctx, Chat.class)
                .putExtra("pkg", PKG).putExtra("conv", "اختبار الشاشة"))) {
            AtomicReference<Boolean> found = new AtomicReference<>(false);
            s.onActivity(a -> found.set(hasText(a.getWindow().getDecorView(), "0927654321")));
            assertTrue("زر نسخ الرقم ظاهر في المحادثة", found.get());
        }
        try (ActivityScenario<Settings> s = ActivityScenario.launch(new Intent(ctx, Settings.class))) {
            s.onActivity(a -> assertTrue(hasText(a.getWindow().getDecorView(), "الوصول إلى الإشعارات")));
        }
        try (ActivityScenario<ExtractScreen> s = ActivityScenario.launch(new Intent(ctx, ExtractScreen.class)
                .putExtra("text", "الآيبانLY38002001000123456789012 والرقم ٠٩١٢٣٤٥٦٧٨"))) {
            AtomicReference<Boolean> ok = new AtomicReference<>(false);
            s.onActivity(a -> ok.set(hasText(a.getWindow().getDecorView(), "LY38002001000123456789012")
                    && hasText(a.getWindow().getDecorView(), "0912345678")));
            assertTrue(ok.get());
        }
        File f = new File(ctx.getCacheDir(), "t.jpg");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(Ocr.jpeg(textImage("IBAN LY38 0020 0100 0123 4567 8901 2"))); }
        try (ActivityScenario<OcrScreen> s = ActivityScenario.launch(new Intent(ctx, OcrScreen.class).putExtra("path", f.getAbsolutePath()))) {
            long deadline = SystemClock.uptimeMillis() + 30000;
            AtomicReference<Boolean> ok = new AtomicReference<>(false);
            while (!ok.get() && SystemClock.uptimeMillis() < deadline) {
                s.onActivity(a -> ok.set(hasText(a.getWindow().getDecorView(), "LY38002001000123456789012")));
                SystemClock.sleep(300);
            }
            assertTrue("الآيبان من الصورة ظاهر بزر نسخ", ok.get());
        }
    }

    static boolean hasText(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText() != null
                && ((TextView) v).getText().toString().replace("\u200E", "").contains(s)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), s)) return true;
        }
        return false;
    }

    @Test public void t09_usageTime() {
        sh("appops set " + PKG + " GET_USAGE_STATS allow");
        SystemClock.sleep(500);
        assertTrue(Usage.allowed(ctx));
        long ms = Usage.foreground(ctx, Main.todayStart(), System.currentTimeMillis());
        assertTrue(ms >= 0);
        assertEquals(7, Usage.week(ctx, Main.todayStart()).length);
    }

    @Test public void t10_phonesForWhatsApp() {
        assertEquals("218927654321", Phones.forWhatsApp("0927654321"));
        assertEquals("218912345678", Phones.forWhatsApp("+218 91 234 5678"));
        assertEquals("21622345678", Phones.forWhatsApp("+216 22 345 678"));
        assertEquals("21622345678", Phones.forWhatsApp("22345678"));
        assertEquals("TN", Phones.region("+21622345678"));
    }

    @Test public void t11_aiRequestAndReply() throws Exception {
        String body = Ai.body("اقرا", new byte[]{1, 2, 3}, "image/jpeg");
        assertTrue(body.contains("\"mime_type\":\"image\\/jpeg\"") || body.contains("\"mime_type\":\"image/jpeg\""));
        assertTrue(body.contains("AQID"));
        assertEquals("مرحبا", Ai.parse(200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"مرحبا\"}]}}]}"));
        try {
            Ai.parse(400, "{\"error\":{\"code\":400,\"message\":\"API key not valid.\",\"status\":\"INVALID_ARGUMENT\"}}");
            throw new AssertionError("expected error");
        } catch (Ai.AiException e) {
            assertTrue(e.getMessage().contains("المفتاح") || e.getMessage().contains("مفتاح"));
        }
        Prefs.of(ctx).edit().remove("geminiKey").commit();
        try {
            Ai.text(ctx, "x");
            throw new AssertionError("expected no key");
        } catch (Ai.AiException e) {
            assertTrue(e.getMessage().contains("مفتاح"));
        }
    }

    @Test public void t12_fileProviderOnlyServesOwnFiles() throws Exception {
        File own = new File(ctx.getFilesDir(), "media/image/x.txt");
        own.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(own)) { o.write(1); }
        assertNotNull(ctx.getContentResolver().openFileDescriptor(Files.uri(own), "r"));
        try {
            ctx.getContentResolver().openFileDescriptor(Files.uri(new File("/system/etc/hosts")), "r");
            throw new AssertionError("must refuse");
        } catch (java.io.FileNotFoundException expected) { }
    }
}
