package ly.emad.munazzif;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;
import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** المشوار كامل من الشاشات: فحص، معاينة، تطبيق، تراجع، استكمال بعد انقطاع، ذاكرة مليانة. */
@RunWith(AndroidJUnit4.class)
public class FlowTest {
    @Rule public GrantPermissionRule perms = GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS);
    Context c;
    ActivityScenario<MainActivity> sc;

    @Before public void setUp() {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Seed.wipe(c);
        Journal.file(c).delete();
        Backup.failForTest = false;
        ApplyService.stop = false;
        State.result = null; State.book = null;
    }

    @After public void tearDown() { if (sc != null) sc.close(); Backup.failForTest = false; }

    View find(String tag) {
        AtomicReference<View> v = new AtomicReference<>();
        sc.onActivity(a -> v.set(a.root.findViewWithTag(tag)));
        return v.get();
    }

    View waitFor(String tag, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            View v = find(tag);
            if (v != null && v.isShown()) return v;
            Thread.sleep(150);
        }
        String scr = screen();
        throw new AssertionError("ما ظهرش " + tag + " (الشاشة: " + scr + ")");
    }

    void waitText(String tag, String want, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) { if (want.equals(text(tag))) return; Thread.sleep(150); }
        assertEquals(tag, want, text(tag));
    }

    String screen() { AtomicReference<String> s = new AtomicReference<>(); sc.onActivity(a -> s.set(a.screen)); return s.get(); }

    void tap(String tag) throws InterruptedException {
        waitFor(tag, 10000);
        sc.onActivity(a -> a.root.findViewWithTag(tag).performClick());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    String text(String tag) { AtomicReference<String> s = new AtomicReference<>(); sc.onActivity(a -> s.set(((TextView) a.root.findViewWithTag(tag)).getText().toString())); return s.get(); }

    /** الشاشة كاملة من غير تمرير: كل زر داخل الشاشة، ومحتوى الجزء الفوقاني ما يطلعش برا. */
    void fits() {
        List<String> bad = new ArrayList<>();
        sc.onActivity(a -> {
            Rect screenR = new Rect();
            a.root.getGlobalVisibleRect(screenR);
            ViewGroup all = (ViewGroup) a.root.getChildAt(0);
            ViewGroup body = (ViewGroup) all.getChildAt(2);
            for (int i = 0; i < body.getChildCount(); i++) {
                View ch = body.getChildAt(i);
                if (ch.getBottom() > body.getHeight() + 2) bad.add(a.screen + ": محتوى طالع برا (" + ch.getBottom() + " > " + body.getHeight() + ")");
            }
            ViewGroup bottom = (ViewGroup) all.getChildAt(3);
            int[] loc = new int[2];
            bottom.getLocationOnScreen(loc);
            if (loc[1] + bottom.getHeight() > screenR.bottom + 2) bad.add(a.screen + ": الأزرار طالعة تحت الشاشة");
            if (loc[1] < screenR.height() / 2) bad.add(a.screen + ": الأزرار مش تحت في متناول الإبهام");
        });
        assertTrue(String.join(" / ", bad), bad.isEmpty());
    }

    void seedSmall() throws Exception {
        Seed.local(c, "أحمد المصراتي", "0912345678");
        Seed.add(c, "محمد الفيتوري", null, null, "m@example.com", true, null, "0913334455", "0927778899", "00201001234567");
        Seed.local(c, "بلال", "091234567");
        Seed.local(c, "مرتب", "0911112222", "+218911112222");
    }

    @Test public void fullJourneyApplyThenUndo() throws Exception {
        seedSmall();
        List<String> before = Seed.snapshot(c);
        sc = ActivityScenario.launch(MainActivity.class);
        waitFor("btn_scan", 10000); fits();
        waitText("stat_total", "4", 10000);
        tap("btn_scan");
        waitFor("btn_review", 15000); fits();
        assertEquals("1", text("cat_pairs"));
        assertEquals("1", text("cat_splits"));
        assertEquals("1", text("cat_decide"));
        tap("btn_review");
        waitFor("list_pairs", 5000); fits();
        tap("btn_next");
        waitFor("check_split", 5000); fits();
        tap("btn_next");
        waitFor("list_decide", 5000); fits();
        tap("btn_next");
        waitFor("btn_apply", 5000); fits();
        assertEquals("1", text("stat_c_pairs"));
        assertEquals("2", text("stat_c_new"));
        tap("btn_apply");
        waitFor("stat_d_new", 60000); fits();
        assertEquals("2", text("stat_d_new"));
        List<Model.Contact> after = Book.read(c, new Prefs(c));
        assertNotNull(Seed.byName(after, "محمد الفيتوري 2"));
        assertNotNull(Seed.byName(after, "محمد الفيتوري 3"));
        assertEquals("end", Journal.load(c).state);
        assertEquals(1, new Prefs(c).backups().length() >= 1 ? 1 : 0);
        tap("btn_undo");
        waitFor("btn_do_undo", 15000); fits();
        tap("btn_do_undo");
        waitFor("stat_u_ok", 60000); fits();
        assertEquals(before, Seed.snapshot(c));
        assertEquals("undone", Journal.load(c).state);
    }

    @Test public void resumeAfterPhoneDiedMidRun() throws Exception {
        for (int i = 0; i < 30; i++) Seed.local(c, "زبون " + i, String.format(java.util.Locale.US, "091%07d", i));
        List<String> before = Seed.snapshot(c);
        Prefs pf = new Prefs(c);
        State.book = Book.read(c, pf);
        State.deselected.clear(); State.decisions = new Plan.Decisions();
        State.replan(pf);
        List<Plan.Change> todo = State.chosen();
        assertEquals(30, todo.size());
        Journal.start(c, new org.json.JSONObject().put("at", System.currentTimeMillis()).put("backup", "contacts-test.vcf")
                .put("settings", pf.toJson()).put("deselected", new org.json.JSONArray()).put("decisions", new org.json.JSONObject()).put("total", 30));
        String[] local = Book.localAccount(State.book);
        for (int i = 0; i < 10; i++) { Journal.pending(c, todo.get(i).contact.id); Journal.done(c, Book.apply(c, todo.get(i), local)); }
        Journal.pending(c, todo.get(10).contact.id); // الجوال طفى هنا
        State.result = null; State.book = null;
        sc = ActivityScenario.launch(MainActivity.class);
        waitFor("btn_resume", 10000); fits();
        tap("btn_resume");
        waitFor("stat_d_pairs", 60000);
        assertEquals("20", text("stat_d_pairs"));
        Plan.Result again = Plan.build(Book.read(c, pf), pf.settings(), null);
        assertEquals(0, again.pairs.size());
        assertEquals(30, Journal.load(c).done.size());
        tap("btn_undo");
        waitFor("btn_do_undo", 15000);
        tap("btn_do_undo");
        waitFor("stat_u_ok", 60000);
        assertEquals(before, Seed.snapshot(c));
    }

    @Test public void stopInTheMiddleThenContinue() throws Exception {
        for (int i = 0; i < 120; i++) Seed.local(c, "عميل " + i, String.format(java.util.Locale.US, "092%07d", i));
        sc = ActivityScenario.launch(MainActivity.class);
        tap("btn_scan");
        waitFor("btn_review", 15000);
        tap("btn_review");
        tap("btn_next");
        tap("btn_apply");
        waitFor("btn_stop", 5000);
        long end = System.currentTimeMillis() + 30000;
        while (State.progress.done < 3 && System.currentTimeMillis() < end) Thread.sleep(20);
        tap("btn_stop");
        waitFor("stat_d_pairs", 60000);
        int doneN = Integer.parseInt(text("stat_d_pairs"));
        assertTrue("وقف قبل ما يكمل: " + doneN, doneN < 120 && doneN >= 1);
        assertEquals("stopped", Journal.load(c).state);
        tap("btn_home");
        waitFor("btn_resume", 10000);
        tap("btn_resume");
        waitFor("stat_d_pairs", 60000);
        Prefs pf = new Prefs(c);
        assertEquals(0, Plan.build(Book.read(c, pf), pf.settings(), null).pairs.size());
    }

    @Test public void fullStorageChangesNothing() throws Exception {
        seedSmall();
        List<String> before = Seed.snapshot(c);
        Backup.failForTest = true;
        sc = ActivityScenario.launch(MainActivity.class);
        tap("btn_scan");
        waitFor("btn_review", 15000);
        sc.onActivity(MainActivity::confirm);
        tap("btn_apply");
        waitFor("btn_home", 30000);
        assertEquals("failed", screen()); fits();
        assertEquals(before, Seed.snapshot(c));
        assertEquals("none", Journal.load(c).state);
    }

    @Test public void allGoodAndRunTwice() throws Exception {
        Seed.local(c, "مرتب", "0911112222", "+218911112222");
        Seed.local(c, "ليبيانا", "1415");
        sc = ActivityScenario.launch(MainActivity.class);
        tap("btn_scan");
        waitFor("btn_all_good", 15000); fits();
    }

    @Test public void otherScreensFit() throws Exception {
        seedSmall();
        sc = ActivityScenario.launch(MainActivity.class);
        tap("btn_settings");
        waitFor("t_land", 5000); fits();
        tap("t_land");
        tap("btn_save");
        assertFalse(new Prefs(c).landPairs);
        Prefs back = new Prefs(c); back.landPairs = true; back.save();
        tap("btn_backups");
        waitFor("btn_home", 5000); fits();
        sc.onActivity(MainActivity::denied);
        waitFor("btn_open_settings", 5000); fits();
        Log.i("munazzif", "screens fit");
    }

    @Test public void v11PreviewShowsTypoAndCountLine() throws Exception {
        Seed.local(c, "عبدالرازق", "0918030874", "091803087");
        Seed.local(c, "قروض العبيدي", "0918030875", "00218918030875", "0928030875");
        sc = ActivityScenario.launch(MainActivity.class);
        tap("btn_scan");
        waitFor("btn_review", 15000);
        assertEquals("1", text("cat_splits"));
        tap("btn_review");
        waitFor("note_typo", 5000); fits();
        tap("btn_next");
        waitFor("check_split", 5000); fits();
        AtomicReference<Boolean> found = new AtomicReference<>(false);
        sc.onActivity(a -> found.set(hasText(a.root, "رقمين، واحد منهم مكتوب بصيغتين")));
        assertTrue("سطر «قبل»", found.get());
    }

    static boolean hasText(View v, String t) {
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(t)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (hasText(((ViewGroup) v).getChildAt(i), t)) return true;
        return false;
    }
}
