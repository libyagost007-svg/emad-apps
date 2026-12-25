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
        if (o == null) { // أحياناً التمرير يوقف بدري: نعاودوا بخطوات أصغر
            for (int i = 0; i < 12 && o == null; i++) { sc.scroll(androidx.test.uiautomator.Direction.DOWN, 0.6f); o = dev.findObject(By.textContains(t)); }
        }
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

    /** تسجيل جديد ينحفظ والمكتبة مفتوحة (زي ما تقفل الخط وصدى قدامك): يبان على طول بدون ما تعاود تفتح. */
    @Test public void a2_new_recording_shows_at_once() throws Exception {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            // نجهزوا الملف قبل، ونحسبوا الوقت من لحظة ما ينحفظ في المكتبة (زي آخر المكالمة)
            java.io.File f = new java.io.File(st.recDir(), "seed_live_" + System.nanoTime() + "." + AudioEdit.ext(Store.FMT_OPUS));
            AudioEdit.Pcm tone = Seed.tone(3000, 16000);
            AudioEdit.encode(tone, f, Store.FMT_OPUS, 24000);
            Rec r = new Rec();
            r.file = f.getAbsolutePath(); r.name = "مكالمة جديدة توا"; r.number = "0915550123"; r.source = "خط";
            r.line = "خط تجوال"; r.incoming = false; r.time = System.currentTimeMillis(); r.durationMs = tone.durationMs(); r.sizeBytes = f.length();
            long t0 = SystemClock.uptimeMillis();
            st.add(r);
            UiObject2 o = dev.wait(Until.findObject(By.textContains("مكالمة جديدة توا")), 3000);
            long ms = SystemClock.uptimeMillis() - t0;
            android.util.Log.i("SadaTest", "التسجيل الجديد بان في القائمة بعد " + ms + " مل");
            assertNotNull("التسجيل الجديد ما بانش في القائمة المفتوحة", o);
            assertTrue("التسجيل الجديد تأخر يبان: " + ms + " مل", ms < 1500);
            Seed.shot("01b-new-recording-live");
        }
    }

    /** ضغط مستمر على تبويب وسحبه لمكان ثاني: الترتيب يتبدل وينحفظ. */
    @Test public void a3_tab_long_press_drag() throws Exception {
        java.util.List<Integer> before = st.tabOrder();
        st.setTabOrder(Tabs.fullOrder(new java.util.ArrayList<>()));
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            UiObject2 row = waitId("filters");
            java.util.List<UiObject2> chips = row.getChildren();
            assertTrue("التبويبات أقل من 3", chips.size() >= 3);
            int first = st.visibleTabs().get(0);
            android.graphics.Rect a = chips.get(0).getVisibleBounds(), b = chips.get(2).getVisibleBounds();
            longDrag(a.centerX(), a.centerY(), b.centerX(), b.centerY());
            java.util.List<Integer> now = null;
            for (int i = 0; i < 20; i++) {
                now = new Store(Seed.app()).visibleTabs();
                if (now.indexOf(first) > 0) break;
                SystemClock.sleep(200);
            }
            android.util.Log.i("SadaTest", "الترتيب بعد السحب: " + now);
            assertTrue("التبويب ما تحركش بالضغط المستمر والسحب: " + now, now.indexOf(first) >= 1);
            Seed.shot("01c-tab-dragged");
        } finally {
            st.setTabOrder(before);
        }
    }

    /** ضغط مستمر (أكثر من ثانية بلا حركة) وبعدين سحب، زي الإصبع. */
    private void longDrag(int x0, int y0, int x1, int y1) {
        android.app.UiAutomation ua = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long t = SystemClock.uptimeMillis();
        inject(ua, android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x0, y0, 0));
        SystemClock.sleep(1100);
        for (int i = 1; i <= 24; i++) {
            float x = x0 + (x1 - x0) * i / 24f, y = y0 + (y1 - y0) * i / 24f;
            inject(ua, android.view.MotionEvent.obtain(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_MOVE, x, y, 0));
            SystemClock.sleep(40);
        }
        SystemClock.sleep(400);
        inject(ua, android.view.MotionEvent.obtain(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x1, y1, 0));
        SystemClock.sleep(600);
    }

    private static void inject(android.app.UiAutomation ua, android.view.MotionEvent e) {
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        ua.injectInputEvent(e, true);
        e.recycle();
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
            // تسجيل متفرّغ: الزر «عاود»، ويسأل قبل ما يبدّل النص، و«لا» تخلّي النص زي ما هو
            UiObject2 again = scrollToId("txAction");
            assertEquals("أعد التفريغ", again.getText());
            again.click();
            UiObject2 no = dev.wait(Until.findObject(By.text("لا")), 4000);
            assertNotNull("ما سألش قبل ما يعاود التفريغ", no);
            no.click();
            SystemClock.sleep(800);
            assertTrue("النص تبدّل بعد «لا»", Transcripts.load(Seed.app(), line.file).get(1).text.contains("مية ألف دينار"));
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
            waitText("اختر التسجيلات");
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
            waitText("استرجعه");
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
            scrollTo("سجّل أرقاماً معيّنة فقط").click();
            scrollTo("+ رقم أو اسم");
            Seed.shot("12-settings-rules");
            scrollTo("نموذج الكلام");
            scrollTo("الأقدم من 30 يوماً").click();
            SystemClock.sleep(500);
            Seed.shot("13-settings-transcribe-cleanup");
            assertEquals(Rules.ONLY, st.ruleMode());
            assertEquals(30, st.autoDeleteDays());
            st.setRuleMode(Rules.ALL);
            st.setAutoDeleteDays(0);
        }
        Seed.wipe(st);
    }

    @Test public void e_settings_tabs_sim() {
        try (ActivityScenario<SettingsActivity> s = ActivityScenario.launch(SettingsActivity.class)) {
            SystemClock.sleep(800);
            Seed.shot("12z-settings-switches-quality");
            // ترتيب التبويبات وعرض الخط والحجم
            scrollTo("ترتيب التبويبات");
            UiObject2 down = dev.wait(Until.findObject(By.desc("tabDown:0")), 3000);
            if (down == null) down = scrollToDescIn("tabDown:0");
            assertNotNull("سهم ترتيب «الكل» ما ظهرش", down);
            down.click();
            SystemClock.sleep(400);
            assertEquals("السهم ما رتّبش", Integer.valueOf(1), Tabs.fullOrder(st.tabOrder()).get(0));
            Seed.shot("12b-settings-tab-order");
            scrollTo("الأيقونة فقط").click();
            SystemClock.sleep(300);
            assertEquals(Sims.SHOW_ICON, st.simShow());
            Seed.shot("12c-settings-sim");
            st.setTabOrder(new java.util.ArrayList<>());
            st.setSimShow(Sims.SHOW_BOTH);
        }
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

    /** يستنى لين نص التبويب يولّي المتوقع (العدد يتغير بعد فحص ملفات كيوب). */
    private UiObject2 waitChipText(String start, String want, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        UiObject2 c = chip(start);
        while (!want.equals(c.getText()) && SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(1000);
            c = chip(start);
        }
        assertEquals("عدد " + start.trim(), want, c.getText());
        return c;
    }

    private String selectedTab() {
        UiObject2 o = dev.wait(Until.findObject(By.desc("tab-on")), 4000);
        if (o == null) {
            UiObject2 row = dev.findObject(By.res(PKG, "filtersBox"));
            if (row != null) for (androidx.test.uiautomator.Direction d : new androidx.test.uiautomator.Direction[]{androidx.test.uiautomator.Direction.RIGHT, androidx.test.uiautomator.Direction.LEFT}) {
                o = row.scrollUntil(d, Until.findObject(By.desc("tab-on")));
                if (o != null) break;
            }
        }
        if (o == null) Seed.shot("fail-no-selected-tab");
        assertNotNull("ما فيش تبويب مختار", o);
        return o.getText();
    }

    @Test public void g_names_rings_sim_swipe_order() throws Exception {
        long now = System.currentTimeMillis();
        // أرقام بصيغ مختلفة: جهات الاتصال محفوظة بصيغة ثانية (sada-ui.sh)
        Seed.rec(st, Seed.tone(20_000, 24000), "مكالمة", "+218917770003", "خط", true, now - 300_000L);
        Rec adel = Seed.rec(st, Seed.tone(20_000, 24000), "0917770002", "0917770002", "خط", false, now - 240_000L);
        Rec dual = Seed.rec(st, Seed.tone(20_000, 24000), "أحمد", null, "واتساب", true, now - 180_000L);
        dual.appVar = "المكرّر";
        st.update(dual);
        String acc = null;
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager) Seed.app().getSystemService(android.content.Context.TELECOM_SERVICE);
            for (android.telecom.PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) { acc = h.getId(); break; }
        } catch (Throwable t) { android.util.Log.i("SadaTest", "ما فيش حسابات اتصال: " + t); }
        if (acc != null) { adel.sim = acc; st.update(adel); }
        android.util.Log.i("SadaTest", "حساب الشريحة في المحاكي: " + acc);
        st.setSimShow(Sims.SHOW_BOTH);
        st.setShowRings(false);
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            assertTrue("أول ما تنفتح لازم «الكل»: " + selectedTab(), selectedTab().startsWith("الكل"));
            waitText("نوري");
            waitText("عادل الفيتوري");
            Seed.shot("24-contact-names");
            assertNotNull("نوع واتساب المكرّر ما ظهرش", scrollToDesc("type:مكالمة واتساب · المكرّر"));
            if (acc != null) {
                UiObject2 sim = scrollToDescStart("sim:");
                assertNotNull("الشريحة ما ظهرتش على مكالمة الخط", sim);
                android.util.Log.i("SadaTest", "الشريحة في القائمة: " + sim.getContentDescription() + " «" + sim.getText() + "»");
                assertTrue(sim.getContentDescription(), sim.getContentDescription().contains(":icon"));
            }
            scrollTo("سالم بوزيد");   // ملف كيوب فيه رقم بس، والاسم من جهات الاتصال
            Seed.shot("25-names-sim-whatsapp");
            // كيوب: كل الملفات تبان (حتى الرنين)، بدون شريط ولا إخفاء، والبحث بالاسم والرقم يخدم في تبويب كيوب
            waitChipText("كيوب ", "كيوب 4", 120_000).click();
            assertNull("شريط إخفاء الرنين لسه موجود", dev.wait(Until.findObject(By.desc("ringBar")), 2000));
            scrollTo("0916660009");
            Seed.shot("26-cube-all-shown");
            UiObject2 q = waitId("search");
            q.setText("سالم");
            waitText("سالم بوزيد");
            assertNull("البحث بالاسم في كيوب طلّع ملف ثاني", dev.wait(Until.findObject(By.text("هدى")), 1500));
            q.setText("0915550001");
            waitText("سالم بوزيد");
            q.setText("6660009");
            waitText("0916660009");
            assertNull("البحث بالرقم في كيوب طلّع ملف ثاني", dev.wait(Until.findObject(By.text("سالم بوزيد")), 1500));
            Seed.shot("27-cube-search");
            q.setText("");
        }
        // المسح بين التبويبات: من «الكل» لـ«صدى»
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("نوري");
            assertTrue(selectedTab().startsWith("الكل"));
            int w = dev.getDisplayWidth(), h = dev.getDisplayHeight();
            dev.swipe((int) (w * 0.15), (int) (h * 0.72), (int) (w * 0.85), (int) (h * 0.72), 25);
            SystemClock.sleep(900);
            if (selectedTab().startsWith("الكل")) {
                dev.swipe((int) (w * 0.85), (int) (h * 0.72), (int) (w * 0.15), (int) (h * 0.72), 25);
                SystemClock.sleep(900);
            }
            assertTrue("المسح ما نقلش للتبويب الثاني: " + selectedTab(), selectedTab().startsWith("صدى"));
            assertNull("ملف كيوب ظاهر في صدى بعد المسح", dev.wait(Until.findObject(By.text("سالم بوزيد")), 1500));
            Seed.shot("28-swiped-to-sada");
        }
        // ترتيبك: كيوب أول، و«صادر» مخفي
        st.setTabOrder(java.util.Arrays.asList(2, 0, 1));
        st.setHiddenTabs(new java.util.HashSet<>(java.util.Collections.singletonList(9)));
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            assertTrue("أول تبويب لازم كيوب: " + selectedTab(), selectedTab().startsWith("كيوب"));
            waitText("علي");
            assertNull("«صادر» المخفي ظاهر", dev.wait(Until.findObject(By.textStartsWith("صادر ")), 1500));
            Seed.shot("29-custom-tab-order");
        }
        st.setTabOrder(new java.util.ArrayList<>());
        st.setHiddenTabs(new java.util.HashSet<>());
        // عرض الخط: الأيقونة بس، ولا شي
        if (acc != null) {
            st.setSimShow(Sims.SHOW_NONE);
            try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
                waitText("عادل الفيتوري");
                assertNull("الشريحة ظاهرة رغم «لا شي»", dev.wait(Until.findObject(By.descStartsWith("sim:")), 1500));
            }
            st.setSimShow(Sims.SHOW_BOTH);
        }
    }

    private UiObject2 scrollToDescIn(String d) {
        for (UiObject2 sc : dev.findObjects(By.scrollable(true))) {
            UiObject2 o = sc.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.desc(d)));
            if (o != null) return o;
        }
        return null;
    }

    private UiObject2 scrollToDesc(String d) {
        UiObject2 o = dev.wait(Until.findObject(By.desc(d)), 3000);
        if (o != null) return o;
        UiObject2 sc = dev.findObject(By.res(PKG, "list"));
        return sc == null ? null : sc.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.desc(d)));
    }

    private UiObject2 scrollToDescStart(String d) {
        UiObject2 o = dev.wait(Until.findObject(By.descStartsWith(d)), 3000);
        if (o != null) return o;
        UiObject2 sc = dev.findObject(By.res(PKG, "list"));
        return sc == null ? null : sc.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.descStartsWith(d)));
    }

    @Test public void f_cube_samsung_tabs() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            waitText("خالد الشريف");
            scrollTo("علي");   // الكل فيه تسجيلات كيوب وسامسونج كمان
            Seed.shot("18-all-with-external");
            // كيوب: علي وهدى وسالم والرنين، كلهم يبانوا (ما نفحصوش ولا نخبّوا)
            UiObject2 cube = waitChipText("كيوب ", "كيوب 4", 120_000);
            cube.click();
            scrollTo("علي");
            scrollTo("هدى");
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
