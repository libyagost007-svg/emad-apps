package ly.emad.zil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** الغرف المكتومة من أداة واتساب: بديل مخترع بنفس اسم الحزمة وشكل الأداة، وكل الأسماء والنصوص مخترعة. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class WidgetTest {
    static Context ctx;
    static final String WA = "com.whatsapp", G1 = "غرفة الاختبار الأولى", G2 = "غرفة الاختبار الثانية";
    static void log(String s) { Log.i("ZILTEST", s); }

    @BeforeClass public static void up() throws Exception {
        GroupTest.up();
        ctx = GroupTest.ctx;
        cmd("op", "reset");
    }
    @Before public void clean() throws Exception {
        WaWidget.get(ctx).paused = false;
        if (WaWidget.on(ctx)) { cmd("op", "reset"); settle(); }
    }
    @AfterClass public static void down() throws Exception { assertEquals("لم يُضغط أي صف في أداة واتساب طوال الاختبارات", "0", cmd("op", "none").split("\\|")[1]); }

    static String cmd(String... kv) throws Exception {
        Intent i = new Intent("stub.CMD").setClassName(WA, WA + ".Cmd").addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        for (int k = 0; k < kv.length; k += 2) if (kv[k].equals("rep")) i.putExtra("rep", Integer.parseInt(kv[k + 1])); else i.putExtra(kv[k], kv[k + 1]);
        CountDownLatch l = new CountDownLatch(1);
        AtomicReference<String> r = new AtomicReference<>();
        ctx.sendOrderedBroadcast(i, null, new BroadcastReceiver() { @Override public void onReceive(Context c, Intent x) { r.set(getResultCode() + ":" + getResultData()); l.countDown(); } }, null, 0, null, null);
        assertTrue("البديل رد", l.await(30, TimeUnit.SECONDS));
        assertTrue(r.get(), r.get().startsWith("1:"));
        return r.get().substring(2);
    }
    static void add(String g, String s, String t, String h, String... more) throws Exception {
        List<String> a = new ArrayList<>(Arrays.asList("op", "add", "g", g, "s", s, "t", t, "h", h));
        a.addAll(Arrays.asList(more));
        cmd(a.toArray(new String[0]));
    }
    static WaWidget.Slot slot() { return WaWidget.get(ctx).slots.get(WA); }
    static List<Db.Msg> msgs(String g) { return Db.get(ctx).messages(WA, g, 2000); }
    static boolean has(String g, String text) { for (Db.Msg m : msgs(g)) if (text.equals(m.text)) return true; return false; }
    static int count(String g, String text) { int n = 0; for (Db.Msg m : msgs(g)) if (text.equals(m.text)) n++; return n; }
    static void until(String what, int sec, BooleanSupplier f) {
        long t = SystemClock.uptimeMillis();
        while (!f.getAsBoolean()) {
            if (SystemClock.uptimeMillis() - t > sec * 1000L) { log("لم يحدث: " + what + "\n" + WaWidget.get(ctx).report()); throw new AssertionError("لم يحدث في " + sec + " ث: " + what + "\n" + WaWidget.get(ctx).report()); }
            SystemClock.sleep(100);
        }
    }
    /** لا قراءة جارية ولا منتظرة. */
    static void settle() {
        long still = SystemClock.uptimeMillis();
        int last = -1;
        long end = still + 40_000;
        while (SystemClock.uptimeMillis() - still < 2600 && SystemClock.uptimeMillis() < end) {
            WaWidget.Slot s = slot();
            int now = s == null ? 0 : s.reads * 2 + (s.reading ? 1 : 0);
            if (now != last || (s != null && s.reading)) { last = now; still = SystemClock.uptimeMillis(); }
            SystemClock.sleep(100);
        }
    }
    static final Locale AR = Locale.ENGLISH;
    static long minuteAgo(int n) { return (System.currentTimeMillis() / 60_000 - n) * 60_000; }
    static String clock(long ts) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ts); int h = c.get(Calendar.HOUR_OF_DAY); return String.format(AR, "%d:%02d %s", h % 12 == 0 ? 12 : h % 12, c.get(Calendar.MINUTE), h < 12 ? "ص" : "م"); }

    static List<AccessibilityNodeInfo> all(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> o) { if (n == null) return o; o.add(n); for (int i = 0; i < n.getChildCount(); i++) all(n.getChild(i), o); return o; }
    static AccessibilityNodeInfo dialogButton(String id) {
        long end = SystemClock.uptimeMillis() + 15_000;
        while (SystemClock.uptimeMillis() < end) {
            AccessibilityNodeInfo r = GroupTest.ins.getUiAutomation().getRootInActiveWindow();
            if (r != null) { List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByViewId(id); if (!l.isEmpty()) return l.get(0); }
            SystemClock.sleep(200);
        }
        return null;
    }
    static ActivityScenario<GroupsScreen> page() { ActivityScenario<GroupsScreen> s = ActivityScenario.launch(new Intent(ctx, GroupsScreen.class)); SystemClock.sleep(900); return s; }
    static void shot(String n) { SystemClock.sleep(700); DeviceTest.sh("screencap -p " + GroupTest.dir() + "/" + n + ".png"); }
    static boolean sees(ActivityScenario<? extends android.app.Activity> s, String t) { AtomicReference<Boolean> r = new AtomicReference<>(false); s.onActivity(a -> r.set(DeviceTest.hasText(a.getWindow().getDecorView(), t))); return r.get(); }
    static TextView button(View v, String label) {
        if (v instanceof TextView && v.isClickable() && v.getVisibility() == View.VISIBLE && label.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView b = button(((ViewGroup) v).getChildAt(i), label); if (b != null) return b; }
        return null;
    }
    static void press(ActivityScenario<? extends android.app.Activity> s, String label) { s.onActivity(a -> { TextView b = button(a.getWindow().getDecorView(), label); assertNotNull("زر " + label, b); b.performClick(); }); }

    /** رُفضت نافذة النظام: لا شيء يُفعَّل، ولا أداة معلقة، والصفحة تقولها. ثم موافقة. */
    @Test public void w01_refusedThenAllowed() throws Exception {
        assertFalse(WaWidget.on(ctx));
        add(G1, "~ مرسل", "قبل التفعيل", clock(minuteAgo(3)));
        try (ActivityScenario<GroupsScreen> s = page()) {
            shot("groups-off");
            s.onActivity(a -> GroupTest.allFull(a.getWindow().getDecorView()));
            press(s, "تفعيل");
            AccessibilityNodeInfo no = dialogButton("android:id/button2");
            shot("system-dialog");
            assertNotNull("نافذة النظام", no);
            no.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            until("الصفحة تقول لم تتم الموافقة", 15, () -> sees(s, "لم تتم الموافقة"));
            shot("groups-refused");
            assertFalse(WaWidget.on(ctx));
            assertEquals("لا أداة معلقة", 0, WaWidget.get(ctx).host().getAppWidgetIds().length);
            assertEquals(0, msgs(G1).size());
            press(s, "تفعيل");
            AccessibilityNodeInfo ok = dialogButton("android:id/button1");
            assertNotNull(ok);
            ok.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            until("مفعّلة", 20, () -> WaWidget.on(ctx) && WaWidget.get(ctx).bound(WA));
            until("وصلت الرسالة التي سبقت التفعيل", 60, () -> has(G1, "قبل التفعيل"));
            until("الصفحة تقول كم حفظت", 10, () -> sees(s, "حفظ ظِل كل ما في الأداة"));
            shot("groups-on");
            s.onActivity(a -> GroupTest.allFull(a.getWindow().getDecorView()));
        }
        assertEquals(1, WaWidget.get(ctx).host().getAppWidgetIds().length);
        assertNull("الأداة لا تُعرض في أي شاشة، فلا تُلمس", slot().view.getParent());
    }

    /** 825 رسالة غير مقروءة: كلها تُحفظ بترتيبها، ولا تتكرر عند القراءة الثانية. */
    @Test public void w02_allUnreadSavedOnce() throws Exception {
        cmd("op", "fill", "n", "825");
        WaWidget.get(ctx).fresh(true);
        long t = SystemClock.uptimeMillis();
        until("كل الرسائل", 120, () -> count2() >= 825);
        log("825 rows saved after " + (SystemClock.uptimeMillis() - t) + " ms, read took " + slot().lastMs);
        settle();
        WaWidget.get(ctx).fresh(true); SystemClock.sleep(2500); settle();
        assertEquals("لا تكرار ولا نقص", 825, count2());
        List<Integer> nums = new ArrayList<>();
        for (Db.Msg m : msgs(G1)) if (m.text.startsWith("رسالة مخترعة رقم ")) nums.add(Integer.parseInt(m.text.substring(17)));
        assertEquals(550, nums.size());
        for (int i = 1; i < nums.size(); i++) assertTrue("الأقدم أولًا: " + nums.get(i - 1) + " ثم " + nums.get(i), nums.get(i - 1) > nums.get(i));
        for (Db.Msg m : msgs(G1)) if (m.text.equals("رسالة مخترعة رقم 0")) { assertEquals("~ مرسل 0", m.sender); assertEquals(1, m.w); assertTrue(m.ts <= System.currentTimeMillis()); }
        for (Db.Conv c : Db.get(ctx).convs("all", null)) if (c.conv.equals(G1)) { assertTrue(c.group); assertFalse("لا تملأ «غير مردود عليها»", c.unreplied()); }
        try (ActivityScenario<Chat> s = chat(G1)) {
            shot("muted-group-full");
            s.onActivity(a -> { assertEquals(400, GroupTest.bubbles(a)); GroupTest.allFull(a.getWindow().getDecorView()); assertEquals("لا بطاقة نقص", 0, a.info.getChildCount()); });
            press(s, "عرض رسائل أقدم");
            SystemClock.sleep(800);
            s.onActivity(a -> assertTrue("" + GroupTest.bubbles(a), GroupTest.bubbles(a) > 500));
        }
    }
    static int count2() { int n = 0; for (String g : new String[]{G1, G2}) for (Db.Msg m : msgs(g)) if (m.text.startsWith("رسالة مخترعة رقم ")) n++; return n; }
    static ActivityScenario<Chat> chat(String g) { ActivityScenario<Chat> s = ActivityScenario.launch(new Intent(ctx, Chat.class).putExtra("pkg", WA).putExtra("conv", g)); SystemClock.sleep(1200); return s; }

    static Notification note(String g, Object... m) {
        Notification.MessagingStyle s = GroupTest.style(g);
        for (int i = 0; i < m.length; i += 3) s.addMessage((String) m[i + 1], (Long) m[i + 2], GroupTest.p((String) m[i]));
        return new Notification.Builder(ctx, "g").setSmallIcon(R.drawable.ic_tile).setStyle(s).build();
    }

    /** نفس الرسالة من الإشعار ومن الأداة، بأي ترتيب: صف واحد. */
    @Test public void w03_notificationAndWidgetNoDuplicates() throws Exception {
        String g = "غرفة الطريقين";
        long t = minuteAgo(4);
        // الإشعار أولًا
        Listener.ingest(ctx, WA, note(g, "~ أحمد", "من الإشعار أولًا", t + 7000, "أحمد", "📷 صورة", t + 9000));
        add(g, "~ أحمد", "من الإشعار أولًا", clock(t), "how", "none");
        add(g, "~ أحمد", "صورة", clock(t));
        // الأداة أولًا، ثم إشعار إشارة بنفس الرسالة: يصير صفًا واحدًا بوقته الدقيق
        add(g, "~ سالم", "من الأداة أولًا", clock(t + 60_000));
        until("وصلت من الأداة", 60, () -> has(g, "من الأداة أولًا"));
        settle();
        assertEquals(3, msgs(g).size());
        Listener.ingest(ctx, WA, note(g, "📣 ذكرك", "سالم: من الأداة أولًا", t + 75_000));
        assertEquals(3, msgs(g).size());
        Db.Msg m = msgs(g).get(2);
        assertEquals(t + 75_000, m.ts); assertEquals(0, m.w); assertTrue(m.mention);
        // نفس الكلمة مرتين في نفس الدقيقة رسالتان
        add(g, "~ نور", "تمام", clock(t + 120_000), "how", "none");
        add(g, "~ نور", "تمام", clock(t + 120_000));
        until("الاثنتان", 60, () -> count(g, "تمام") == 2);
        WaWidget.get(ctx).fresh(true); SystemClock.sleep(2500); settle();
        assertEquals("قراءة أخرى لا تكرر", 5, msgs(g).size());
        // النسخة المزدوجة محفوظة وحدها، ولا تختلط بالأصلية
        Listener.ingest(ctx, WA + ":dual", note(g, "أحمد", "من الإشعار أولًا", t + 7000));
        assertEquals(5, msgs(g).size()); assertEquals(1, Db.get(ctx).messages(WA + ":dual", g, 9).size());
        try (ActivityScenario<GroupsScreen> s = page()) { assertTrue(sees(s, "النسخة المزدوجة")); }
    }

    /** قُرئت في واتساب قبل أن يراها ظِل: لا تصل ولا عطل. وما حُفظ يبقى بعد قراءته. */
    @Test public void w04_readInWhatsAppFirst() throws Exception {
        String g = "غرفة القراءة";
        add(g, "~ أحمد", "محفوظة ثم قُرئت", clock(minuteAgo(2)));
        until("حُفظت", 60, () -> has(g, "محفوظة ثم قُرئت"));
        settle();
        WaWidget.get(ctx).paused = true;
        add(g, "~ أحمد", "قُرئت قبل ظِل", clock(minuteAgo(1)));
        cmd("op", "clear");
        WaWidget.get(ctx).paused = false;
        WaWidget.get(ctx).fresh(true); SystemClock.sleep(1500);
        until("الأداة فارغة", 60, () -> slot().total == 0 && !slot().code.equals(WaWidget.OK));
        assertEquals(1, msgs(g).size()); assertFalse(msgs(g).get(0).deleted);
        assertNull("الفارغة ليست عطلًا", WaWidget.get(ctx).problem());
        try (ActivityScenario<GroupsScreen> s = page()) { assertTrue(sees(s, slot().head > 0 ? "ولا تسلّم نصها" : "لا توجد رسائل غير مقروءة")); shot("groups-empty"); }
    }

    /** الأداة تقص النص الطويل: يُقال ذلك، وإذا وصل كاملًا من الإشعار يحل محله. */
    @Test public void w05_cutText() throws Exception {
        String g = "غرفة النص الطويل";
        long t = minuteAgo(3);
        cmd("op", "set", "k", "cut", "v", "120");
        StringBuilder full = new StringBuilder();
        for (int i = 0; i < 20; i++) full.append("جملة مخترعة رقم ").append(i).append("، ");
        String text = full.toString().trim();
        add(g, "~ نور", text, clock(t));
        until("وصل المقصوص", 60, () -> !msgs(g).isEmpty());
        assertTrue(Parse.cut(msgs(g).get(0).text));
        try (ActivityScenario<Chat> s = chat(g)) { assertTrue(sees(s, "بقيته في واتساب")); shot("cut"); s.onActivity(a -> GroupTest.allFull(a.getWindow().getDecorView())); }
        Listener.ingest(ctx, WA, note(g, "نور", text, t + 5000));
        assertEquals(1, msgs(g).size()); assertEquals(text, msgs(g).get(0).text);
        // بلا قص: 7200 حرف كاملة
        cmd("op", "set", "k", "cut", "v", "0");
        add(g, "~ نور", "سطر مخترع للتجربة ", clock(t + 60_000), "rep", "400");
        until("الطويل كامل", 60, () -> { for (Db.Msg m : msgs(g)) if (m.text.length() == 400 * 18 - 1) return true; return false; });
        // الأداة تعيد عرض النص المقصوص: المحفوظ الكامل لا ينقص
        cmd("op", "set", "k", "cut", "v", "120"); SystemClock.sleep(2000); settle();
        assertEquals(2, msgs(g).size()); assertEquals(text, msgs(g).get(0).text);
    }

    /** غرفتان بنفس الاسم: الأداة لا تفرق بينهما، فتُجمعان ولا تضيع رسالة ولو تطابقت. */
    @Test public void w06_twoGroupsSameName() throws Exception {
        String g = "العائلة المخترعة";
        long t = minuteAgo(2);
        add(g, "~ أحمد", "من الأولى", clock(t), "how", "none"); add(g, "~ أحمد", "مساء الخير", clock(t), "how", "none");
        add(g, "~ نور", "من الثانية", clock(t), "how", "none"); add(g, "~ أحمد", "مساء الخير", clock(t));
        until("الأربع", 60, () -> msgs(g).size() == 4);
        settle(); assertEquals(4, msgs(g).size()); assertEquals(2, count(g, "مساء الخير"));
    }

    /** صورة وصوتية وملصق بلا نص، ومحادثة فردية، ومرسل ليس بخط عريض. */
    @Test public void w07_mediaAndForms() throws Exception {
        String g = "غرفة الوسائط";
        long t = minuteAgo(5);
        add(g, "~ أحمد", "📷 صورة", clock(t), "how", "none"); add(g, "~ أحمد", "🎤 0:38", clock(t), "how", "none"); add(g, "", "", clock(t), "how", "none");
        add("سالم المخترع", "", "ملاحظة: رسالة فردية فيها نقطتان", clock(t), "how", "none");
        add(g, "~ أحمد", "أمس", clock(t + 60_000));
        until("الكل", 60, () -> msgs(g).size() == 4);
        List<Db.Msg> ms = msgs(g);
        List<String> kinds = new ArrayList<>(); for (Db.Msg m : ms) kinds.add(m.kind);
        assertTrue("" + kinds, kinds.contains(Parse.IMAGE) && kinds.contains(Parse.VOICE) && kinds.contains(Parse.STICKER));
        assertEquals("نص الرسالة «أمس» ليس وقتًا", "أمس", ms.get(3).text); assertEquals(1, ms.get(3).w);
        assertEquals("ملاحظة: رسالة فردية فيها نقطتان", msgs("سالم المخترع").get(0).text); assertFalse(Db.get(ctx).isGroup(WA, "سالم المخترع"));
        try (ActivityScenario<Chat> s = chat(g)) { shot("widget-media"); s.onActivity(a -> GroupTest.allFull(a.getWindow().getDecorView())); }
        cmd("op", "set", "k", "plain", "v", "1", "how", "none");
        add(g, "~ نور", "بلا خط عريض", clock(t + 120_000));
        until("المرسل مفصول", 60, () -> has(g, "بلا خط عريض"));
        for (Db.Msg m : msgs(g)) if (m.text.equals("بلا خط عريض")) assertEquals("~ نور", m.sender);
        assertEquals("لا تكرار حين يتغير الشكل", 5, msgs(g).size());
    }

    /** واتساب لم يخبر الأداة: فتح ظِل يطلب تحديثًا فتصل. وتنبيه البيانات وحده يكفي. */
    @Test public void w08_noUpdateFromWidget() throws Exception {
        String g = "غرفة الصامتة";
        add(g, "~ أحمد", "بتنبيه البيانات وحده", clock(minuteAgo(2)), "how", "data");
        until("وصلت بتنبيه البيانات", 60, () -> has(g, "بتنبيه البيانات وحده"));
        settle();
        add(g, "~ أحمد", "بلا أي تنبيه", clock(minuteAgo(1)), "how", "none");
        SystemClock.sleep(4000);
        log("without any signal, before opening: " + has(g, "بلا أي تنبيه"));
        slot().lastPoke = 0;
        try (ActivityScenario<Main> s = ActivityScenario.launch(new Intent(ctx, Main.class))) { until("فتح ظِل أحضرها", 60, () -> has(g, "بلا أي تنبيه")); }
        // والأداة ميتة تمامًا: لا عطل
        cmd("op", "set", "k", "dead", "v", "1", "how", "none");
        slot().lastPoke = 0;
        try (ActivityScenario<Main> s = ActivityScenario.launch(new Intent(ctx, Main.class))) { SystemClock.sleep(3000); }
        cmd("op", "set", "k", "dead", "v", "0", "how", "none");
    }

    /** خرج من حسابه، أو القائمة مخفية: السبب ظاهر في القائمة والصفحة، والتقرير يُنسخ بلا اسم ولا كلمة. ثم يرجع وحده. */
    @Test public void w09_widgetGivesNothing() throws Exception {
        String g = "غرفة السر";
        add(g, "~ المرسل السري", "كلام سري مخترع", clock(minuteAgo(3)));
        until("وصلت", 60, () -> has(g, "كلام سري مخترع"));
        cmd("op", "set", "k", "out", "v", "1");
        until("لا قائمة", 40, () -> WaWidget.NO_LIST.equals(slot().code));
        try (ActivityScenario<Main> s = ActivityScenario.launch(new Intent(ctx, Main.class))) { until("التنبيه فوق القائمة", 10, () -> sees(s, "لا تصل رسائل الغرف المكتومة")); shot("main-problem"); }
        try (ActivityScenario<GroupsScreen> s = page()) {
            assertTrue(sees(s, "تسجيل الدخول"));
            shot("groups-problem");
            s.onActivity(a -> GroupTest.allFull(a.getWindow().getDecorView()));
            press(s, "نسخ تقرير المشكلة");
            s.onActivity(a -> {
                String r = a.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
                log("REPORT\n" + r);
                assertTrue(r.contains("code=no_list")); assertTrue(r.contains("Unread"));
                for (String x : new String[]{"السر", "سري", "كلام", "مخترع"}) assertFalse(x, r.contains(x));
            });
        }
        cmd("op", "set", "k", "out", "v", "0");
        until("رجعت وحدها", 70, () -> WaWidget.OK.equals(slot().code));
        WaWidget.prefs(ctx).edit().putBoolean("wSeen_" + WA, false).commit(); // كأنها أول مرة
        cmd("op", "set", "k", "cap", "v", "0");
        until("عدد بلا رسائل", 150, () -> WaWidget.HIDDEN.equals(slot().code) && WaWidget.get(ctx).problem() != null);
        // واتساب يعطي أقل من العدد: يُقال كم أعطى
        cmd("op", "fill", "n", "50", "how", "none"); cmd("op", "set", "k", "cap", "v", "30");
        until("عادت", 40, () -> WaWidget.OK.equals(slot().code) && slot().total == 30);
        try (ActivityScenario<GroupsScreen> s = page()) { until("30", 15, () -> sees(s, "حفظ ظِل كل ما في الأداة") && sees(s, "30")); shot("groups-partial"); }
        String r = WaWidget.get(ctx).report();
        log("REPORT\n" + r); assertFalse(r.contains("مخترعة")); assertFalse(r.contains("مرسل"));
    }

    /** سُحب الإذن (حُذفت الأداة من النظام): يُقال، ويُفعَّل من جديد، والمحفوظ باقٍ. */
    @Test public void w10_permissionTakenAway() throws Exception {
        String g = "غرفة الإذن";
        add(g, "~ أحمد", "قبل السحب", clock(minuteAgo(3)));
        until("وصلت", 60, () -> has(g, "قبل السحب"));
        settle();
        WaWidget.get(ctx).host().deleteAppWidgetId(slot().id);
        GroupTest.ins.runOnMainSync(() -> WaWidget.get(ctx).start());
        assertEquals(WaWidget.NO_GRANT, slot().code);
        try (ActivityScenario<GroupsScreen> s = page()) {
            assertTrue(sees(s, "سُحب إذن الأداة")); shot("groups-withdrawn");
            press(s, "تفعيل من جديد");
            if (!WaWidget.get(ctx).bound(WA)) { AccessibilityNodeInfo ok = dialogButton("android:id/button1"); if (ok != null) ok.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
            until("عادت", 60, () -> WaWidget.get(ctx).bound(WA) && slot() != null && WaWidget.OK.equals(slot().code));
        }
        add(g, "~ أحمد", "بعد الرجوع", clock(minuteAgo(1)));
        until("وصلت بعد الرجوع", 60, () -> has(g, "بعد الرجوع"));
        assertEquals(2, msgs(g).size());
    }

    /** حذفها المرسل: المحفوظة تُعلَّم وتبقى بنصها. */
    @Test public void w11_deletedBySender() throws Exception {
        String g = "غرفة الحذف";
        long t = minuteAgo(3);
        add(g, "~ أحمد", "ستُحذف", clock(t), "how", "none"); add(g, "~ أحمد", "باقية", clock(t));
        until("وصلتا", 60, () -> msgs(g).size() == 2);
        cmd("op", "del", "t", "ستُحذف");
        until("عُلّمت", 60, () -> { for (Db.Msg m : msgs(g)) if (m.text.equals("ستُحذف")) return m.deleted; return false; });
        WaWidget.get(ctx).fresh(true); SystemClock.sleep(2500); settle();
        assertEquals(2, msgs(g).size());
        for (Db.Msg m : msgs(g)) assertEquals(m.text, m.text.equals("ستُحذف"), m.deleted);
    }

    /** الشاشة مطفأة وظِل في الخلفية: تصل، ولا تُقرأ الأداة مع كل رسالة. */
    @Test public void w12_screenOffIsCheap() throws Exception {
        String g = "غرفة الليل";
        cmd("op", "fill", "n", "200"); until("الأساس", 60, () -> WaWidget.OK.equals(slot().code) && slot().total == 200);
        settle();
        DeviceTest.sh("input keyevent KEYCODE_HOME"); SystemClock.sleep(1000); DeviceTest.sh("input keyevent KEYCODE_SLEEP"); SystemClock.sleep(3000);
        try {
            int r0 = slot().reads;
            long cpu0 = android.os.Process.getElapsedCpuTime();
            for (int i = 0; i < 30; i++) { add(g, "~ ليلي", "والشاشة مطفأة " + i, clock(minuteAgo(0))); SystemClock.sleep(2000); }
            until("كلها وصلت", 60, () -> msgs(g).size() == 30);
            int reads = slot().reads - r0;
            long cpu = android.os.Process.getElapsedCpuTime() - cpu0;
            log("screen off: 30 messages in 60 s, " + reads + " reads, cpu " + cpu + " ms (with the test itself)");
            assertTrue("قراءات " + reads, reads <= 8);
            SystemClock.sleep(25_000);
            r0 = slot().reads; cpu0 = android.os.Process.getElapsedCpuTime();
            SystemClock.sleep(60_000);
            log("screen off, nothing new for 60 s: " + (slot().reads - r0) + " reads, cpu " + (android.os.Process.getElapsedCpuTime() - cpu0) + " ms");
            assertTrue("لا قراءة بلا جديد", slot().reads - r0 <= 1);
        } finally { DeviceTest.sh("input keyevent KEYCODE_WAKEUP"); DeviceTest.sh("wm dismiss-keyguard"); SystemClock.sleep(1500); }
    }

    /** واتساب يبدّل طريقة قائمته (تحديث): القراءة تستمر. */
    @Test public void w13_listKindChanges() throws Exception {
        String g = "غرفة التبديل";
        for (int i = 0; i < 4; i++) {
            cmd("op", "set", "k", "items", "v", i % 2 == 0 ? "1" : "0");
            add(g, "~ أحمد", "تبديل " + i, clock(minuteAgo(4 - i)));
            int k = i;
            until("بعد التبديل " + i, 70, () -> has(g, "تبديل " + k));
        }
        assertEquals(4, msgs(g).size());
    }

    /** صفحة الغرفة المكتومة قبل التفعيل تعرض الزر تحت، وبعد الإيقاف لا يُقرأ شيء والمحفوظ باقٍ. */
    @Test public void w14_offAndCard() throws Exception {
        String g = "غرفة الإيقاف";
        add(g, "~ أحمد", "قبل الإيقاف", clock(minuteAgo(3)));
        until("وصلت", 60, () -> has(g, "قبل الإيقاف"));
        try (ActivityScenario<GroupsScreen> s = page()) { press(s, "إيقاف"); SystemClock.sleep(800); assertTrue(sees(s, "غير مفعّلة")); }
        assertFalse(WaWidget.on(ctx)); assertEquals(0, WaWidget.get(ctx).host().getAppWidgetIds().length);
        add(g, "~ أحمد", "بعد الإيقاف", clock(minuteAgo(2)));
        SystemClock.sleep(4000);
        assertEquals(1, msgs(g).size());
        String m = "غرفة الإشارة وحدها";
        Listener.ingest(ctx, WA, note(m, "📣 ذكرك", "سالم المخترع: إشارة واحدة", minuteAgo(1)));
        try (ActivityScenario<Chat> s = chat(m)) {
            shot("muted-offer");
            s.onActivity(a -> {
                assertEquals(View.VISIBLE, a.turnOn.getVisibility()); assertTrue(DeviceTest.hasText(a.info, "لا تصل كل رسائل هذه الغرفة"));
                int[] xy = new int[2]; a.turnOn.getLocationOnScreen(xy); assertTrue("الزر في الأسفل", xy[1] > a.getResources().getDisplayMetrics().heightPixels * 6 / 10);
                // لا شيء يفتح واتساب إلا زره الواضح
                assertNotNull(button(a.getWindow().getDecorView(), "فتح في واتساب"));
            });
        }
        // ويُترك مفعّلًا لاختبار إعادة التشغيل
        try (ActivityScenario<GroupsScreen> s = page()) {
            press(s, "تفعيل");
            if (!WaWidget.on(ctx)) { AccessibilityNodeInfo ok = dialogButton("android:id/button1"); if (ok != null) ok.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
            until("مفعّلة", 60, () -> WaWidget.on(ctx) && slot() != null && WaWidget.OK.equals(slot().code));
        }
        assertTrue(has(g, "بعد الإيقاف"));
    }
}
