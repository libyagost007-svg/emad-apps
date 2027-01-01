package ly.emad.zil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import android.text.Layout;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** رسائل الغرف بإشعارات حقيقية على المحاكي: كلها تُحفظ، وكلها تظهر بنصها الكامل. الأسماء والنصوص مخترعة. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class GroupTest {
    static Instrumentation ins;
    static Context ctx;
    static NotificationManager nm;
    static final String PKG = "ly.emad.zil", G = "غرفة الاختبار";
    static final String LONG = "السلام عليكم ورحمة الله وبركاته، هذا نص مخترع طويل لتجربة العرض الكامل.\n"
            + "السطر الثاني: نرجو من الجميع الاطلاع على الجدول المرفق قبل يوم الأحد القادم.\n"
            + "أما السطر الثالث فيبدأ بهمزة، وفيه إِشارة وتشكيلٌ كثيرٌ حتى نتأكد من الحروف العالية والنازلة (ج ح خ ي).\n"
            + "والسطر الأخير: شكرًا لكم.";

    @BeforeClass public static void up() {
        ins = InstrumentationRegistry.getInstrumentation();
        ctx = ins.getTargetContext();
        DeviceTest.ins = ins; DeviceTest.ctx = ctx;
        Ui.init(ctx); Prefs.apply(ctx);
        Prefs.of(ctx).edit().putStringSet("testPkgs", new HashSet<>(Arrays.asList(PKG))).commit();
        DeviceTest.sh("pm grant " + PKG + " android.permission.POST_NOTIFICATIONS");
        DeviceTest.sh("cmd notification allow_listener " + PKG + "/" + PKG + ".Listener");
        long end = SystemClock.uptimeMillis() + 30000;
        while (!(Prefs.listenerOn(ctx) && Listener.connected) && SystemClock.uptimeMillis() < end) SystemClock.sleep(200);
        assertTrue("قارئ الإشعارات مربوط", Listener.connected);
        nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("g", "test", NotificationManager.IMPORTANCE_LOW));
    }

    static Person p(String n) { return new Person.Builder().setName(n).build(); }
    static Notification.MessagingStyle style(String title) { return new Notification.MessagingStyle(p("أنت")).setConversationTitle(title).setGroupConversation(true); }
    static void post(int id, Notification.Style s) { nm.notify(id, new Notification.Builder(ctx, "g").setSmallIcon(R.drawable.ic_tile).setOnlyAlertOnce(true).setStyle(s).build()); }
    static List<Db.Msg> msgs(String conv) { return Db.get(ctx).messages(PKG, conv, 400); }
    static List<Db.Msg> waitN(String conv, int n) {
        long end = SystemClock.uptimeMillis() + 20000;
        while (msgs(conv).size() < n && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        SystemClock.sleep(600); // لو جاء مكرر بعدها يبان
        return msgs(conv);
    }
    /** نفس عادة واتساب: كل تحديث يعيد آخر سبع رسائل، وعدّادها في العنوان. */
    static Notification.MessagingStyle last7(String g, List<Object[]> all) {
        int from = Math.max(0, all.size() - 7);
        Notification.MessagingStyle s = style(all.size() == 1 ? g : all.size() == 2 ? g + " (رسالتان)" : g + " (" + all.size() + (all.size() > 10 ? " رسالة)" : " رسائل)"));
        for (Object[] o : all.subList(from, all.size())) s.addMessage((String) o[1], (Long) o[2], p((String) o[0]));
        return s;
    }

    @Test public void g01_manySendersAllSaved() {
        String g = G + " الكبيرة";
        List<Object[]> all = new ArrayList<>();
        long t = (System.currentTimeMillis() / 1000 - 400) * 1000;
        for (int i = 0; i < 40; i++) {
            all.add(new Object[]{"~ مرسل " + i % 9, "رسالة مخترعة رقم " + i, t + i * 1000L});
            post(101, last7(g, all));
            SystemClock.sleep(260);
        }
        List<Db.Msg> ms = waitN(g, 40);
        assertEquals("كل رسائل الغرفة، بلا نقص ولا تكرار", 40, ms.size());
        for (int i = 0; i < 40; i++) { assertEquals("رسالة مخترعة رقم " + i, ms.get(i).text); assertEquals("~ مرسل " + i % 9, ms.get(i).sender); }
        int n = 0;
        for (Db.Conv c : Db.get(ctx).convs("all", null)) if (c.conv.startsWith(g)) { n++; assertTrue(c.group); }
        assertEquals("عدّاد العنوان لا يصنع محادثات أخرى", 1, n);
        nm.cancel(101);
    }

    @Test public void g02_sameSecondSameSender() {
        String g = G + " السريعة";
        long t = (System.currentTimeMillis() / 1000 - 60) * 1000;
        Notification.MessagingStyle s = style(g).addMessage("الأولى", t, p("أحمد")).addMessage("الثانية", t, p("أحمد")).addMessage("تمام", t, p("أحمد")).addMessage("تمام", t, p("أحمد"));
        post(102, s);
        assertEquals("أربع في ثانية واحدة، منها اثنتان بنفس النص", 4, waitN(g, 4).size());
        post(102, s.addMessage("الخامسة", t + 3000, p("نور")));
        List<Db.Msg> ms = waitN(g, 5);
        assertEquals("الإعادة لا تكرر", 5, ms.size());
        // حُذفت «الثانية»: تُعلَّم هي لا جارتها
        for (int k = 0; k < 2; k++) {
            post(102, style(g).addMessage("الأولى", t, p("أحمد")).addMessage("تم حذف هذه الرسالة", t, p("أحمد")).addMessage("تمام", t, p("أحمد")).addMessage("تمام", t, p("أحمد")).addMessage("الخامسة " + (k == 0 ? "" : ""), t + 3000, p("نور")));
            SystemClock.sleep(1500);
        }
        ms = msgs(g);
        assertEquals(5, ms.size());
        for (Db.Msg m : ms) assertEquals(m.text, m.text.equals("الثانية"), m.deleted);
        nm.cancel(102);
    }

    @Test public void g03_mentionFromMutedGroup() {
        String g = G + " المكتومة";
        long t = System.currentTimeMillis() - 5000;
        post(103, style(g).addMessage("سالم المخترع التجربة: " + LONG, t, p("📣 ذكرك")));
        List<Db.Msg> ms = waitN(g, 1);
        assertEquals(1, ms.size());
        assertEquals("الاسم الحقيقي لا «ذكرك»", "سالم المخترع التجربة", ms.get(0).sender);
        assertEquals(LONG, ms.get(0).text);
        assertTrue(ms.get(0).mention);
        try (ActivityScenario<Chat> s = chat(g)) {
            shot(s, "muted");
            s.onActivity(a -> {
                assertTrue("البطاقة تشرح النقص", DeviceTest.hasText(a.info, "لا تصل كل رسائل هذه الغرفة"));
                assertTrue(DeviceTest.hasText(a.list, "أشار إليك"));
                allFull(a.getWindow().getDecorView());
            });
        }
        // رسالة عادية بعدها: البطاقة تختفي
        post(103, style(g).addMessage("رسالة عادية", t + 1000, p("أحمد")));
        waitN(g, 2);
        try (ActivityScenario<Chat> s = chat(g)) { s.onActivity(a -> assertEquals(0, a.info.getChildCount())); }
        nm.cancel(103);
    }

    @Test public void g04_mediaAndNamelessTitle() {
        String g = G + " الصور";
        long t = System.currentTimeMillis() - 9000;
        Notification.MessagingStyle s = style(g).addMessage("📷 صورة من الاجتماع المخترع مع تعليق طويل يأخذ أكثر من سطر واحد حتى نراه كاملًا بلا قص", t, p("نور")).addMessage("🎤 رسالة صوتية (0:38)", t + 1000, p("نور"));
        s.addMessage(new Notification.MessagingStyle.Message("", t + 2000, p("أحمد")).setData("image/jpeg", android.net.Uri.parse("content://x/y")));
        post(104, s);
        List<Db.Msg> ms = waitN(g, 3);
        assertEquals(3, ms.size());
        assertEquals(Parse.IMAGE, ms.get(0).kind); assertEquals(Parse.VOICE, ms.get(1).kind); assertEquals(Parse.IMAGE, ms.get(2).kind);
        // إشعار غرفة بسيط: «الغرفة: المرسل» في العنوان والنص وحده
        Notification n = new Notification.Builder(ctx, "g").setSmallIcon(R.drawable.ic_tile).setContentTitle(g + ": خالد").setContentText("نص بسيط").setWhen(t + 4000).build();
        n.extras.putBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, true);
        nm.notify(105, n);
        ms = waitN(g, 4);
        assertEquals("لا محادثة باسم المرسل", 4, ms.size());
        assertEquals("خالد", ms.get(3).sender);
        try (ActivityScenario<Chat> c = chat(g)) { shot(c, "media"); c.onActivity(a -> allFull(a.getWindow().getDecorView())); }
        nm.cancel(104); nm.cancel(105);
    }

    /** كل الأسطر ظاهرة في كل أشكال الفقاعة، بأحجام خط الهاتف كلها. */
    @Test public void g05_everyLineVisible() {
        String g = G + " الطويلة";
        Db db = Db.get(ctx);
        long t = System.currentTimeMillis() - 600_000;
        List<Db.In> in = new ArrayList<>();
        in.add(new Db.In("أحمد", "تمام", t, false));
        in.add(new Db.In("~ نور المخترعة", LONG, t + 1000, false));
        in.add(new Db.In("أحمد", "كلمتان هنا", t + 2000, false));
        in.add(new Db.In("أحمد", "سطر واحد أطول قليلًا من عرض الفقاعة الصغير الذي كان يقص", t + 3000, false));
        in.add(new Db.In("أحمد", LONG + "\nللتواصل 0910000000 والحساب 0000123456789", t + 4000, false));
        in.add(new Db.In(null, "ردي أنا، وهو أيضًا أطول من سطر واحد في هذا العرض الضيق للتجربة", t + 5000, true));
        in.add(new Db.In("مرسل باسم طويل جدًا جدًا يأخذ أكثر من سطر كامل فوق الرسالة القصيرة للتجربة", "نعم", t + 6000, false));
        in.add(new Db.In("أحمد", "محذوفة ونصها طويل أيضًا ويجب أن يبقى ظاهرًا كله بلا أي قص في الأسفل", t + 7000, false));
        in.add(new Db.In("أحمد", "📎 مستند.pdf اسم الملف المخترع طويل أيضًا حتى ينزل إلى سطر ثان وثالث للتأكد", t + 8000, false));
        db.ingest(PKG, g, true, in);
        db.ingest(PKG, g, true, new ArrayList<>(Arrays.asList(new Db.In("أحمد", "تم حذف هذه الرسالة", t + 7000, false))));
        float was = ctx.getResources().getConfiguration().fontScale;
        for (String f : new String[]{"1.0", "1.3", "0.85"}) {
            DeviceTest.sh("settings put system font_scale " + f);
            SystemClock.sleep(1500);
            try (ActivityScenario<Chat> s = chat(g)) {
                shot(s, "long-" + f);
                s.onActivity(a -> { assertEquals(9, bubbles(a)); assertTrue(allFull(a.getWindow().getDecorView()) > 20); });
            }
        }
        DeviceTest.sh("settings put system font_scale " + was);
        SystemClock.sleep(1000);
    }

    static int bubbles(Chat a) { int n = 0; for (int i = 0; i < a.list.getChildCount(); i++) if (a.list.getChildAt(i) instanceof ViewGroup) n++; return n; }

    /** كل نص في الشاشة: ارتفاعه يكفي كل أسطره، ولا يخرج عن أبيه. يرجع عدد النصوص. */
    static int allFull(View v) {
        int n = 0;
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE && v.getWidth() > 0 && ((TextView) v).getText().length() > 0) {
            TextView t = (TextView) v;
            Layout l = t.getLayout();
            String s = t.getText().toString();
            assertTrue("مقصوص: " + s, t.getHeight() >= l.getHeight() + t.getCompoundPaddingTop() + t.getCompoundPaddingBottom());
            if (t.getMaxLines() != 1) assertEquals("كل الحروف: " + s, s.length(), l.getLineEnd(l.getLineCount() - 1));
            for (int i = 0; i < l.getLineCount(); i++) assertEquals("مختصر بنقاط: " + s, 0, l.getEllipsisCount(i));
            View p = (View) t.getParent();
            assertTrue("خارج الفقاعة: " + s, t.getBottom() <= p.getHeight() && t.getLeft() >= 0 && t.getRight() <= p.getWidth());
            n++;
        } else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += allFull(((ViewGroup) v).getChildAt(i));
        return n;
    }

    @Test public void g06_arrivesWhileOpenWithoutJumping() {
        String g = G + " المفتوحة";
        List<Object[]> all = new ArrayList<>();
        long t = (System.currentTimeMillis() / 1000 - 300) * 1000;
        List<Db.In> in = new ArrayList<>();
        for (int i = 0; i < 40; i++) in.add(new Db.In("أحمد", "قديمة " + i, t + i * 1000, false));
        Db.get(ctx).ingest(PKG, g, true, in);
        try (ActivityScenario<Chat> s = chat(g)) {
            all.add(new Object[]{"نور", "وصلت وأنت داخل", t + 100_000});
            post(106, last7(g, all));
            until(s, a -> DeviceTest.hasText(a.list, "وصلت وأنت داخل"));
            until(s, a -> a.sc.getScrollY() + a.sc.getHeight() >= a.sc.getChildAt(0).getHeight() - 2);
            s.onActivity(a -> a.sc.scrollTo(0, 50));
            SystemClock.sleep(300);
            all.add(new Object[]{"نور", "وصلت وأنت تقرأ فوق", t + 101_000});
            post(106, last7(g, all));
            until(s, a -> DeviceTest.hasText(a.list, "وصلت وأنت تقرأ فوق"));
            SystemClock.sleep(500);
            s.onActivity(a -> assertEquals("الشاشة لم تقفز", 50, a.sc.getScrollY(), 3));
        }
        nm.cancel(106);
    }

    @Test public void g07_veryLongTextSaysSo() {
        String g = G + " الأطول";
        StringBuilder b = new StringBuilder();
        while (b.length() < 3000) b.append("كلمات مخترعة ");
        post(107, style(g).addMessage(b.toString(), System.currentTimeMillis() - 1000, p("أحمد")));
        List<Db.Msg> ms = waitN(g, 1);
        int len = ms.get(0).text.length();
        android.util.Log.i("ZILTEST", "long text kept " + len);
        try (ActivityScenario<Chat> s = chat(g)) {
            s.onActivity(a -> { allFull(a.list); assertEquals(len < 3000, DeviceTest.hasText(a.list, "نص طويل · بقيته في واتساب")); });
        }
        nm.cancel(107);
    }

    /** ملف رسائل 1.1 كما هو على الهاتف: كل رسالة تبقى، ورسالة الإشارة يُصلح اسمها، والغرفة الموزعة تُجمع. */
    @Test public void g08_oldArchiveKept() {
        File f = ctx.getDatabasePath("old.db");
        f.getParentFile().mkdirs();
        SQLiteDatabase.deleteDatabase(f);
        SQLiteDatabase d = SQLiteDatabase.openOrCreateDatabase(f, null);
        d.execSQL("CREATE TABLE msg(_id INTEGER PRIMARY KEY, pkg TEXT, conv TEXT, sender TEXT, text TEXT, ts INTEGER, me INTEGER, deleted INTEGER DEFAULT 0, unseen INTEGER DEFAULT 0, kind TEXT, dur TEXT, UNIQUE(pkg, conv, sender, ts))");
        d.execSQL("CREATE INDEX msg_conv ON msg(pkg, conv, ts)");
        d.execSQL("CREATE TABLE conv(pkg TEXT, conv TEXT, grp INTEGER, lastTs INTEGER, lastInTs INTEGER DEFAULT 0, lastMeTs INTEGER DEFAULT 0, handledTs INTEGER DEFAULT 0, PRIMARY KEY(pkg, conv))");
        d.execSQL("CREATE TABLE nums(number TEXT PRIMARY KEY, region TEXT, conv TEXT, firstTs INTEGER)");
        d.execSQL("CREATE TABLE media(path TEXT PRIMARY KEY, src TEXT UNIQUE, kind TEXT, pkg TEXT, ts INTEGER, size INTEGER, transcript TEXT)");
        d.execSQL("CREATE TABLE summary(pkg TEXT, conv TEXT, text TEXT, ts INTEGER, PRIMARY KEY(pkg, conv))");
        d.execSQL("INSERT INTO media VALUES('/a','/b','image','w',1,2,'نص')");
        String[][] rows = {{G, "📣 ذكرك", "سالم المخترع: نص الإشارة", "1000"}, {G, "أحمد", "عادية", "2000"}, {G + " (رسالتان)", "نور", "من الغرفة نفسها", "3000"}, {"أحمد", "أحمد", "قال: نعم", "4000"}};
        for (String[] r : rows) {
            ContentValues v = new ContentValues();
            v.put("pkg", "w"); v.put("conv", r[0]); v.put("sender", r[1]); v.put("text", r[2]); v.put("ts", Long.parseLong(r[3])); v.put("me", 0); v.put("kind", "text");
            d.insertOrThrow("msg", null, v);
            d.execSQL("INSERT OR IGNORE INTO conv VALUES('w',?,?,?,?,0,0)", new Object[]{r[0], r[0].startsWith(G) ? 1 : 0, r[3], r[3]});
        }
        d.setVersion(1);
        d.close();
        Db db = new Db(ctx, "old.db");
        List<Db.Msg> ms = db.messages("w", G, 10);
        assertEquals(3, ms.size());
        assertEquals("سالم المخترع", ms.get(0).sender); assertEquals("نص الإشارة", ms.get(0).text); assertTrue(ms.get(0).mention);
        assertEquals("عادية", ms.get(1).text); assertFalse(ms.get(1).mention);
        assertEquals("من الغرفة نفسها", ms.get(2).text);
        assertEquals("قال: نعم", db.messages("w", "أحمد", 10).get(0).text);
        assertEquals(2, db.convs("all", null).size());
        assertEquals(1, db.media(null, 10).size());
        // الإشعار القديم ما زال في الشريط بعد التحديث: لا يتكرر
        assertEquals(0, db.ingest("w", G, true, new ArrayList<>(Arrays.asList(Listener.realSender(new Db.In("📣 ذكرك", "سالم المخترع: نص الإشارة", 1000, false))))));
        db.close();
    }

    @Test public void g09_listenerComesBack() {
        Prefs.rebind(ctx); // وهو مربوط: لا يضر
        DeviceTest.sh("cmd notification disallow_listener " + PKG + "/" + PKG + ".Listener");
        long end = SystemClock.uptimeMillis() + 15000;
        while (Prefs.listenerOn(ctx) && SystemClock.uptimeMillis() < end) SystemClock.sleep(100);
        SystemClock.sleep(1000);
        long t = System.currentTimeMillis() - 1000;
        String g = G + " بعد الرجوع";
        post(109, style(g).addMessage("وصلت والإذن متوقف", t, p("أحمد")));
        SystemClock.sleep(1000);
        assertEquals(0, msgs(g).size());
        DeviceTest.sh("cmd notification allow_listener " + PKG + "/" + PKG + ".Listener");
        assertEquals("تُقرأ من الشريط عند رجوع الإذن", 1, waitN(g, 1).size());
        nm.cancel(109);
    }

    @Test public void g10_settingsSayWhatCannotArrive() {
        try (ActivityScenario<Settings> s = ActivityScenario.launch(new Intent(ctx, Settings.class))) {
            s.onActivity(a -> { assertTrue(DeviceTest.hasText(a.getWindow().getDecorView(), "متى لا تظهر الرسالة هنا؟")); assertTrue(DeviceTest.hasText(a.getWindow().getDecorView(), "مؤرشفة")); });
            SystemClock.sleep(800);
            DeviceTest.sh("screencap -p " + dir() + "/settings.png");
        }
    }

    static File dir() { File f = ctx.getExternalFilesDir(null); f.mkdirs(); return f; }
    static ActivityScenario<Chat> chat(String g) {
        ActivityScenario<Chat> s = ActivityScenario.launch(new Intent(ctx, Chat.class).putExtra("pkg", PKG).putExtra("conv", g));
        SystemClock.sleep(900);
        return s;
    }
    static void shot(ActivityScenario<Chat> s, String n) { SystemClock.sleep(700); DeviceTest.sh("screencap -p " + dir() + "/" + n + ".png"); }
    static void until(ActivityScenario<Chat> s, java.util.function.Predicate<Chat> f) {
        long end = SystemClock.uptimeMillis() + 15000;
        AtomicReference<Boolean> ok = new AtomicReference<>(false);
        while (!ok.get() && SystemClock.uptimeMillis() < end) { s.onActivity(a -> ok.set(f.test(a))); SystemClock.sleep(100); }
        assertTrue("لم يحدث في 15 ثانية", ok.get());
    }
}
