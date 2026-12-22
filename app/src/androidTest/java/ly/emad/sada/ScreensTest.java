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
        UiObject2 sc = dev.findObject(By.scrollable(true));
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
            waitText("مكالمة واتساب");
            waitText("سارة");
            Seed.shot("01-library");
            // البحث بكلمة قيلت في المكالمة
            UiObject2 q = waitId("search");
            q.setText("الحواله");
            UiObject2 hit = waitText("عند 01:04");
            assertNotNull(hit);
            Seed.shot("02-search-in-call");
            hit.click();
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
            dev.findObject(By.scrollable(true)).scroll(androidx.test.uiautomator.Direction.UP, 1f);
            waitId("play").click();
            SystemClock.sleep(1500);
            Seed.shot("05-player-playing");
            waitId("play").click();
            int before = st.all().size();
            waitId("toolTrim").click();
            waitId("modeKeep");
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
}
