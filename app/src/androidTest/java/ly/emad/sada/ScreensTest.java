package ly.emad.sada;

import static org.junit.Assert.*;

import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.List;

/** الشاشات كما يشوفها المستخدم: المكتبة بالأسماء والأيقونات، المشغل، القص، الدمج، البحث في الكلام، الإعدادات. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ScreensTest {
    static final String PKG = "ly.emad.sada";
    UiDevice dev;
    Store st;
    Rec line, wa, tg;

    @Before public void seed() throws Exception {
        dev = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        st = new Store(Seed.app());
        st.setBiometricLock(false);
        Seed.wipe(st);
        long now = System.currentTimeMillis();
        tg = Seed.rec(st, Seed.tone(42_000, 24000), "سارة", "0917778899", "تيلجرام", true, now - 3 * 86_400_000L);
        wa = Seed.rec(st, Seed.tone(95_000, 24000), "مكالمة واتساب", null, "واتساب", false, now - 2 * 3_600_000L);
        line = Seed.rec(st, Seed.tone(184_000, 24000), "خالد الشريف", "0913334455", "خط", true, now - 600_000L);
        List<Asr.Seg> segs = new ArrayList<>();
        segs.add(new Asr.Seg(0, 3200, "السلام عليكم يا خالد"));
        segs.add(new Asr.Seg(64_000, 69_500, "الحوالة وصلت للمصرف اليوم الصبح"));
        Transcripts.save(Seed.app(), line.file, segs);
    }

    private UiObject2 waitText(String t) {
        UiObject2 o = dev.wait(Until.findObject(By.textContains(t)), 8000);
        assertNotNull("ما ظهرش «" + t + "»", o);
        return o;
    }

    /** ينزل في الشاشة لين يلقى النص (الشاشات الطويلة). */
    private UiObject2 scrollTo(String t) {
        UiObject2 o = dev.wait(Until.findObject(By.textContains(t)), 3000);
        if (o != null) return o;
        UiObject2 sc = dev.findObject(By.res(PKG, "list"));
        if (sc == null) for (UiObject2 x : dev.findObjects(By.scrollable(true))) if (sc == null || x.getVisibleBounds().height() > sc.getVisibleBounds().height()) sc = x;
        assertNotNull("ما فيش شاشة تنزل للبحث عن «" + t + "»", sc);
        o = sc.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.textContains(t)));
        assertNotNull("ما ظهرش «" + t + "» حتى بعد النزول", o);
        return o;
    }

    private UiObject2 scrollToId(String id) {
        UiObject2 o = dev.wait(Until.findObject(By.res(PKG, id)), 2000);
        if (o != null) return o;
        UiObject2 sc = dev.findObject(By.scrollable(true));
        assertNotNull("ما فيش شاشة تنزل للبحث عن " + id, sc);
        o = sc.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.res(PKG, id)));
        assertNotNull("ما ظهرش " + id + " حتى بعد النزول", o);
        return o;
    }

    private UiObject2 waitId(String id) {
        UiObject2 o = dev.wait(Until.findObject(By.res(PKG, id)), 8000);
        assertNotNull("ما ظهرش " + id, o);
        return o;
    }

    @Test public void a_library() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            scrollTo("مكالمة واتساب");
            scrollTo("سارة");
            Seed.shot("01-library");
            // البحث بكلمة قيلت في المكالمة
            UiObject2 q = waitId("search");
            q.setText("الحواله");
            UiObject2 hit = waitText("عند 01:04");
            assertNotNull(hit);
            Seed.shot("02-search-in-call");
            long t0 = SystemClock.uptimeMillis();
            hit.click();
            waitId("toolTrim");
            long open = SystemClock.uptimeMillis() - t0;
            android.util.Log.i("SadaTest", "فتح التسجيل من المكتبة: " + open + " مل");
            assertTrue("فتح التسجيل بطيء: " + open + " مل", open < 2500);
            waitId("wave");
            waitText("01:0");
            SystemClock.sleep(4000);
            Seed.shot("03-player-from-search");
        }
    }

    @Test public void b_player_trim() {
        Intent it = new Intent(Seed.app(), PlayerActivity.class).putExtra("file", line.file);
        try (ActivityScenario<PlayerActivity> s = ActivityScenario.launch(it)) {
            waitText("خالد الشريف");
            SystemClock.sleep(4000); // رسم الموجة من 3 دقايق صوت
            Seed.shot("04-player");
            scrollTo("الحوالة وصلت").click();
            waitText("01:0");
            Seed.shot("04b-player-transcript");
            // تعديل النص وحفظه
            scrollToId("txEditBtn").click();
            UiObject2 ed = waitId("txEdit");
            ed.setText("[00:00] السلام عليكم يا خالد\n[01:04] الحوالة وصلت للمصرف اليوم الصبح، مية ألف دينار");
            Seed.shot("04c-transcript-edit");
            scrollToId("txSave").click();
            waitText("مية ألف دينار");
            List<Asr.Seg> after = Transcripts.load(Seed.app(), line.file);
            assertEquals(2, after.size());
            assertTrue(after.get(1).text.contains("مية ألف دينار"));
            assertEquals(64000, after.get(1).t0);
            assertNotNull(dev.findObject(By.res(PKG, "txCopy")));
            dev.findObject(By.scrollable(true)).scroll(androidx.test.uiautomator.Direction.UP, 1f);
            waitId("play").click();
            SystemClock.sleep(1500);
            Seed.shot("05-player-playing");
            waitId("play").click();
            int before = st.all().size();
            long t1 = SystemClock.uptimeMillis();
            waitId("toolTrim").click();
            waitId("modeKeep");
            long tOpen = SystemClock.uptimeMillis() - t1;
            android.util.Log.i("SadaTest", "فتح شاشة القص: " + tOpen + " مل");
            assertTrue("فتح القص بطيء: " + tOpen, tOpen < 2500);
            // الأزرار تخدم قبل ما تكمّل الموجة
            String sBefore = waitId("sTime").getText();
            waitId("sPlus").click();
            assertNotEquals("زر + ما خدمش فوراً", sBefore, waitId("sTime").getText());
            assertTrue("الموجة ما تحمّلتش", dev.wait(Until.gone(By.res(PKG, "waveLoading")), 60_000));
            Seed.shot("06-trim");
            waitId("modeCut").click();
            Seed.shot("07-trim-cut-mode");
            UiObject2 sv = scrollToId("saveNew");
            Seed.shot("07b-trim-save");
            sv.click();
            assertTrue("ما رجعش للمشغل بعد القص", dev.wait(Until.hasObject(By.res(PKG, "toolTrim")), 180_000));
            assertEquals("المقصوص ما انضافش للمكتبة", before + 1, st.all().size());
            Seed.shot("08-after-trim");
        }
    }

    @Test public void c_merge() {
        Intent it = new Intent(Seed.app(), MergeActivity.class).putExtra("file", line.file);
        try (ActivityScenario<MergeActivity> s = ActivityScenario.launch(it)) {
            waitText("اختار التسجيلات");
            Seed.shot("09-merge-pick");
            waitText("مكالمة واتساب").click();
            waitText("سارة").click();
            waitText("إضافة").click();
            waitText("3 مقاطع");
            dev.findObject(By.res(PKG, "gap1")).click();
            Seed.shot("10-merge-list");
            int before = st.all().size();
            waitId("doMerge").click();
            assertTrue("ما فتحش المشغل بعد الدمج", dev.wait(Until.hasObject(By.res(PKG, "toolTrim")), 240_000));
            assertEquals(before + 1, st.all().size());
            Rec m = st.all().get(0);
            assertTrue("مدة المدموج " + m.durationMs, Math.abs(m.durationMs - (184_000 + 95_000 + 42_000 + 1000)) < 1500);
            Seed.shot("11-merged-player");
        }
    }

    @Test public void c2_cut_parts() {
        Intent it = new Intent(Seed.app(), CutActivity.class).putExtra("file", line.file);
        try (ActivityScenario<CutActivity> s = ActivityScenario.launch(it)) {
            waitText("حذف أجزاء ودمج الباقي");
            assertTrue("الموجة ما تحمّلتش", dev.wait(Until.gone(By.res(PKG, "waveLoading")), 60_000));
            Seed.shot("14-cut");
            waitId("addCut").click();
            waitText("رجّعه");
            waitId("addCut").click();
            SystemClock.sleep(400);
            Seed.shot("15-cut-two-parts");
            int before = st.all().size();
            scrollToId("save").click();
            assertTrue("ما فتحش المشغل بعد الحذف", dev.wait(Until.hasObject(By.res(PKG, "toolTrim")), 180_000));
            assertEquals(before + 1, st.all().size());
            Rec r = st.all().get(0);
            assertTrue("لازم يكون في «المعدلة»", r.edited);
            assertTrue("الاسم " + r.name, r.name.contains("معدّل"));
            // التحديد الافتراضي 30%→45% (27.6 ث) والثاني بعده بثانية بنفس الطول: المجموع 55.2 ث
            long expect = 184_000 - 2 * Math.round(184_000 * 0.15);
            assertTrue("المدة " + r.durationMs + " والمتوقع " + expect, Math.abs(r.durationMs - expect) < 1500);
            Seed.shot("16-cut-saved");
        }
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            UiObject2 chip = chip("المعدلة ");
            assertNotNull("تبويب «المعدلة» ما ظهرش", chip);
            chip.click();
            waitText("(معدّل)");
            assertNull("تسجيل غير معدّل ظاهر في «المعدلة»", dev.wait(Until.findObject(By.text("سارة")), 1500));
            Seed.shot("17-edited-tab");
        }
    }

    @Test public void d_settings() {
        try (ActivityScenario<SettingsActivity> s = ActivityScenario.launch(SettingsActivity.class)) {
            Seed.shot("12a-settings-top");
            scrollTo("قواعد التسجيل");
            scrollTo("سجّل أرقام معيّنة بس").click();
            scrollTo("+ رقم أو اسم");
            Seed.shot("12-settings-rules");
            scrollTo("نموذج الكلام");
            scrollTo("الأقدم من 30 يوم").click();
            SystemClock.sleep(500);
            Seed.shot("13-settings-transcribe-cleanup");
            assertEquals(Rules.ONLY, st.ruleMode());
            assertEquals(30, st.autoDeleteDays());
            st.setRuleMode(Rules.ALL);
            st.setAutoDeleteDays(0);
        }
        Seed.wipe(st);
    }

    /** تبويب في الشريط الأفقي (نصه يبدأ بالاسم ثم العدد)، ينزلق يمين ويسار لين يلقاه. */
    private UiObject2 chip(String start) {
        UiObject2 c = dev.wait(Until.findObject(By.textStartsWith(start)), 4000);
        for (androidx.test.uiautomator.Direction d : new androidx.test.uiautomator.Direction[]{androidx.test.uiautomator.Direction.LEFT, androidx.test.uiautomator.Direction.RIGHT}) {
            if (c != null) break;
            for (UiObject2 sc : dev.findObjects(By.scrollable(true))) {
                c = sc.scrollUntil(d, Until.findObject(By.textStartsWith(start)));
                if (c != null) break;
            }
        }
        assertNotNull("تبويب «" + start.trim() + "» ما ظهرش", c);
        return c;
    }

    @Test public void f_cube_samsung_tabs() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            waitText("علي");   // الكل فيه تسجيلات كيوب وسامسونج كمان
            Seed.shot("18-all-with-external");
            UiObject2 cube = chip("كيوب ");
            assertEquals("عدد كيوب", "كيوب 2", cube.getText());
            cube.click();
            waitText("علي");
            waitText("هدى");
            assertNull("تسجيل صدى ظاهر في كيوب", dev.wait(Until.findObject(By.text("خالد الشريف")), 1500));
            assertNull("تسجيل سامسونج ظاهر في كيوب", dev.findObject(By.text("محمد")));
            Seed.shot("19-cube-tab");
            UiObject2 sam = chip("سامسونج ");
            assertEquals("عدد سامسونج", "سامسونج 1", sam.getText());
            sam.click();
            waitText("محمد");
            assertNull("تسجيل كيوب ظاهر في سامسونج", dev.wait(Until.findObject(By.text("علي")), 1500));
            UiObject2 samIcon = dev.wait(Until.findObject(By.descStartsWith("سامسونج|app:")), 4000);
            assertNotNull("تسجيل سامسونج بدون أيقونة تطبيق الهاتف", samIcon);
            Seed.shot("20-samsung-tab");
            chip("صدى ").click();
            waitText("خالد الشريف");
            waitText("مكالمة واتساب");
            assertNull("تسجيل كيوب ظاهر في صدى", dev.wait(Until.findObject(By.text("علي")), 1500));
            assertNull("تسجيل سامسونج ظاهر في صدى", dev.findObject(By.text("محمد")));
            UiObject2 lineIcon = dev.wait(Until.findObject(By.descStartsWith("خط|app:")), 4000);
            assertNotNull("مكالمة الخط بدون أيقونة تطبيق الهاتف", lineIcon);
            android.util.Log.i("SadaTest", "أيقونة الخط: " + lineIcon.getContentDescription());
            Seed.shot("21-sada-tab");
            chip("تطبيقات ").click();
            waitText("مكالمة واتساب");
            waitText("سارة");
            assertNull("كيوب ظاهر في التطبيقات", dev.wait(Until.findObject(By.text("علي")), 1500));
            assertNull("الخط ظاهر في التطبيقات", dev.findObject(By.text("خالد الشريف")));
            // فرز حسب التطبيق: صف صغير تحت «تطبيقات»
            UiObject2 allApps = dev.wait(Until.findObject(By.desc("app-chip:all")), 4000);
            assertNotNull("صف فرز التطبيقات ما ظهرش", allApps);
            assertEquals("الكل 2", allApps.getText());
            UiObject2 waChip = dev.wait(Until.findObject(By.desc("app-chip:واتساب")), 3000);
            assertNotNull("تبويب واتساب الصغير ما ظهرش", waChip);
            assertEquals("واتساب 1", waChip.getText());
            Seed.shot("22a-apps-sort");
            waChip.click();
            waitText("مكالمة واتساب");
            assertNull("تيلجرام ظاهر تحت واتساب", dev.wait(Until.findObject(By.text("سارة")), 1500));
            Seed.shot("22b-apps-whatsapp");
            UiObject2 tgChip = dev.findObject(By.desc("app-chip:تيلجرام"));
            assertNotNull("تبويب تيلجرام الصغير ما ظهرش", tgChip);
            tgChip.click();
            waitText("سارة");
            assertNull("واتساب ظاهر تحت تيلجرام", dev.wait(Until.findObject(By.text("مكالمة واتساب")), 1500));
            chip("كيوب ").click();
            assertTrue("صف فرز التطبيقات لازم يختفي برا «تطبيقات»", dev.wait(Until.gone(By.desc("app-chip:all")), 3000));
        }
        // تسجيل كيوب يفتح في المشغل
        Rec cubeRec = null;
        for (Rec r : st.merged()) if ("كيوب".equals(r.source) && "علي".equals(r.name)) cubeRec = r;
        assertNotNull("تسجيل علي من كيوب ما انقراش", cubeRec);
        assertEquals("0912223344", cubeRec.number);
        assertTrue("مدة كيوب " + cubeRec.durationMs, cubeRec.durationMs > 4000);
        Intent it = new Intent(Seed.app(), PlayerActivity.class).putExtra("file", cubeRec.file);
        try (ActivityScenario<PlayerActivity> s = ActivityScenario.launch(it)) {
            waitId("toolTrim");
            waitText("علي");
            Seed.shot("23-cube-player");
        }
    }
}
