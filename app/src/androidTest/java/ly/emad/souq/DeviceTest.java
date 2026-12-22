package ly.emad.souq;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.View;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** اختبارات على محاكي أندرويد حقيقي: الشاشات، التنبيهات، قراية إشعارات القروبات، والمصادر الحقيقية على النت. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DeviceTest {
    static final String T = "SouqTest";
    static Instrumentation ins;
    static UiAutomation ui;
    static Context ctx;

    @BeforeClass public static void setUp() {
        ins = InstrumentationRegistry.getInstrumentation();
        ui = ins.getUiAutomation();
        ctx = ins.getTargetContext();
        shell("pm grant ly.emad.souq android.permission.POST_NOTIFICATIONS");
        shell("settings put global window_animation_scale 0");
    }

    static String shell(String cmd) {
        try (ParcelFileDescriptor pfd = ui.executeShellCommand(cmd);
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] b = new byte[4096];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    static void shot(String name) {
        SystemClock.sleep(900);
        Bitmap b = ui.takeScreenshot();
        if (b == null) return;
        File dir = new File(ctx.getExternalFilesDir(null), "shots");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Exception e) { Log.w(T, "shot", e); }
    }

    static Map<String, Double> m(Object... kv) {
        Map<String, Double> r = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], (Double) kv[i + 1]);
        return r;
    }

    /** بيانات تجريبية زي اللي في الأمثلة: بنغازي 11.62، المشير 11.59، صك حسب المصرف، رسمي 6.55، وتاريخ شهر. */
    static void seed() {
        Store.reset(ctx);
        long now = System.currentTimeMillis();
        Store.addSource(ctx, new Store.Source("tg:lydollar", Store.T_TG, "أسعار الدولار سوق المشير", "قناة تيليجرام · @lydollar", true, Parser.TIP));
        Store.addSource(ctx, new Store.Source("grp:com.whatsapp|صرافة بنغازي", Store.T_GROUP, "صرافة بنغازي", "واتساب · من الإشعارات", true, Parser.BGZ));
        Store.setOn(ctx, "ean", true);   // في 1.2 مطفيين من الأول، نشغلوهم هنا عشان نجربوا تكميل الناقص من المصادر العامة
        Store.setOn(ctx, "wasat", true);
        Store.saveReading(ctx, new Agg.Reading("ean", now - Agg.HOUR, m(Parser.USD, 11.59, Parser.EUR, 12.39, Parser.GBP, 14.55, Parser.EGP, 0.20, Parser.TND, 3.44)), false);
        Store.saveReading(ctx, new Agg.Reading("wasat", now - 20 * Agg.HOUR, m(Parser.USD, 11.55, Parser.EUR, 12.53, Parser.GBP, 14.55)), false);
        Store.saveReading(ctx, new Agg.Reading("tg:lydollar", now - 30 * 60_000L, m(Parser.USD, 11.59, Parser.CHQ, 11.88, Parser.JUM, 11.87, Parser.WAH, 11.88, Parser.TAN, 11.89, Parser.NCB, 11.87)), false);
        Store.saveReading(ctx, new Agg.Reading("grp:com.whatsapp|صرافة بنغازي", now - 20 * 60_000L, m(Parser.USD, 11.62, Parser.CHQ, 11.91, Parser.JUM, 11.90, Parser.WAH, 11.91, Parser.TAN, 11.92, Parser.NCB, 11.90)), false);
        Store.saveReading(ctx, new Agg.Reading("wasat_o", now - 2 * Agg.DAY, m(Parser.USD, 6.55, Parser.EUR, 6.98, Parser.GBP, 8.36, Parser.TND, 2.09)), false);
        double[] month = {10.86, 10.92, 10.97, 11.03, 11.01, 11.08, 11.15, 11.12, 11.21, 11.28, 11.24, 11.33, 11.40, 11.47, 11.52, 11.61,
                11.70, 11.78, 11.72, 11.66, 11.61, 11.63, 11.58, 11.61, 11.55, 11.57, 11.55, 11.61, 11.55};
        for (int i = 0; i < month.length; i++) {
            long t = now - (long) (month.length - i) * Agg.DAY;
            Store.saveDay(ctx, t, m(Parser.USD, month[i] + 0.03, Parser.CHQ, month[i] + 0.32, Parser.JUM, month[i] + 0.31, Parser.WAH, month[i] + 0.30,
                    Parser.TAN, month[i] + 0.29, Parser.NCB, month[i] + 0.31, "tip.usd", month[i], "tip.chq", month[i] + 0.29, "o_usd", 6.55));
        }
        Store.putLong(ctx, "last_fetch", now);
        Refresh.recompute(ctx);
    }

    static <T extends View> T find(ActivityScenario<MainActivity> sc, String tag) {
        AtomicReference<View> v = new AtomicReference<>();
        sc.onActivity(a -> v.set(a.getWindow().getDecorView().findViewWithTag(tag)));
        @SuppressWarnings("unchecked") T r = (T) v.get();
        return r;
    }

    static void click(ActivityScenario<MainActivity> sc, String tag) {
        sc.onActivity(a -> {
            View v = a.getWindow().getDecorView().findViewWithTag(tag);
            assertNotNull("ما لقيناش " + tag, v);
            v.performClick();
        });
        SystemClock.sleep(500);
    }

    @Test public void a_screensWithSeededData() {
        seed();
        Map<String, Double> p = Store.nowParallel(ctx), t = Store.nowTripoli(ctx);
        assertEquals(11.62, p.get(Parser.USD), 1e-9);   // بنغازي من قروب بنغازي بس
        assertEquals(11.91, p.get(Parser.CHQ), 1e-9);
        assertEquals(11.59, t.get(Parser.USD), 1e-9);   // المشير من قناة المشير بس
        assertEquals(11.88, t.get(Parser.CHQ), 1e-9);
        assertEquals(12.46, p.get(Parser.EUR), 1e-9);   // اليورو من المصادر العامة
        assertTrue(Store.fromGeneral(ctx, Parser.BGZ, Parser.EUR));
        assertEquals(6.55, Store.nowOfficial(ctx).get(Parser.USD), 1e-9);
        assertEquals(null, Store.nowOfficial(ctx).get(Parser.EGP)); // الجنيه ما عندهش رسمي
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            TextView hb = find(sc, "hero_bgz"), ht = find(sc, "hero_tip");
            assertEquals("11.62", hb.getText().toString());
            assertEquals("11.59", ht.getText().toString());
            assertEquals("100 د.ل = 500 جنيه", ((TextView) find(sc, "x100_" + Parser.EGP)).getText().toString());
            assertEquals("100 جنيه = 20 د.ل", ((TextView) find(sc, "r100_" + Parser.EGP)).getText().toString());
            assertEquals("100 د.ل = 8.03 يورو", ((TextView) find(sc, "x100_" + Parser.EUR)).getText().toString());
            assertEquals("100 يورو = 1,246 د.ل", ((TextView) find(sc, "r100_" + Parser.EUR)).getText().toString());
            assertEquals("100 دينار تونسي = 344 د.ل", ((TextView) find(sc, "r100_" + Parser.TND)).getText().toString());
            assertEquals("100 د.ل = 8.61 دولار  ·  100 دولار = 1,162 د.ل", ((TextView) find(sc, "x100_usd")).getText().toString());
            assertEquals("", ((TextView) find(sc, "cur_o_" + Parser.EGP)).getText().toString());
            assertEquals("", ((TextView) find(sc, "cur_o_" + Parser.TND)).getText().toString());
            shot("1-home");
            click(sc, "cur_row_" + Parser.EUR);
            SystemClock.sleep(800);
            View cv = MainActivity.lastConverter;
            assertNotNull("التحويل ما فتحش", cv);
            ins.runOnMainSync(() -> ((android.widget.EditText) cv.findViewWithTag("conv_a")).setText("100"));
            SystemClock.sleep(300);
            assertEquals("1246", ((android.widget.EditText) cv.findViewWithTag("conv_b")).getText().toString());
            ins.runOnMainSync(() -> ((android.widget.EditText) cv.findViewWithTag("conv_b")).setText("1246"));
            SystemClock.sleep(300);
            assertEquals("100", ((android.widget.EditText) cv.findViewWithTag("conv_a")).getText().toString());
            ins.runOnMainSync(() -> MainActivity.lastDialog.dismiss());
            SystemClock.sleep(400);
            click(sc, "hero");
            SystemClock.sleep(800);
            View uv = MainActivity.lastConverter;
            assertEquals("11620", ((android.widget.EditText) uv.findViewWithTag("conv_b")).getText().toString()); // 1000$ كاش بنغازي
            ins.runOnMainSync(() -> uv.findViewWithTag("conv_" + Parser.TIP).performClick());
            ins.runOnMainSync(() -> uv.findViewWithTag("conv_chq").performClick());
            SystemClock.sleep(300);
            assertEquals("11880", ((android.widget.EditText) uv.findViewWithTag("conv_b")).getText().toString()); // صك المشير
            shot("10-converter");
            ins.runOnMainSync(() -> MainActivity.lastDialog.dismiss());
            SystemClock.sleep(400);
            click(sc, "chq_bgz");
            assertNotNull(find(sc, "screen_cheque"));
            shot("5-cheque");
            click(sc, "back");
            click(sc, "tab_chart");
            assertNotNull(find(sc, "chart"));
            shot("2-chart");
            click(sc, "tab_alerts");
            assertNotNull(find(sc, "add_rule"));
            shot("3-alerts");
            click(sc, "tab_sources");
            assertNotNull(find(sc, "discover_btn"));
            shot("4-sources");
            Store.Candidate a = new Store.Candidate();
            a.handle = "benghazi_rates"; a.platform = "tg"; a.title = "أسعار صرافة بنغازي"; a.score = 92; a.desc = "ينشر 6 مرات في اليوم · كاش وصك";
            Store.Candidate b = new Store.Candidate();
            b.handle = "dollar_price"; b.platform = "tg"; b.title = "سعر الدولار اليوم"; b.score = 12; b.rejected = true; b.desc = "مرفوضة: أسعارها لبلاد ثانية مش ليبيا";
            Store.saveCandidates(ctx, java.util.Arrays.asList(a, b));
            Store.putLong(ctx, "last_discover", System.currentTimeMillis() - Agg.HOUR);
            click(sc, "discover_btn");
            assertNotNull(find(sc, "screen_discover"));
            shot("6-discover");
        }
    }

    @Test public void b_alertFiresOnceWhenCashCrosses() {
        Store.reset(ctx);
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.cancelAll();
        MainActivity.addManual(ctx, m(Parser.USD, 11.80));
        assertEquals(0, countAlerts(nm, "cash_up"));
        MainActivity.addManual(ctx, m(Parser.USD, 12.05));
        SystemClock.sleep(500);
        assertEquals(1, countAlerts(nm, "cash_up"));
        StatusBarNotification n = findAlert(nm, "cash_up");
        assertEquals("الدولار كاش طلع فوق 12.00", n.getNotification().extras.getString(Notification.EXTRA_TITLE));
        nm.cancelAll();
        MainActivity.addManual(ctx, m(Parser.USD, 12.10)); // لسه فوق: ما يعاودش
        SystemClock.sleep(300);
        assertEquals(0, countAlerts(nm, "cash_up"));
        MainActivity.addManual(ctx, m(Parser.USD, 10.90)); // نزل تحت 11: تنبيه النزول
        SystemClock.sleep(300);
        assertEquals(1, countAlerts(nm, "cash_down"));
        nm.cancelAll();
    }

    static StatusBarNotification findAlert(NotificationManager nm, String rule) {
        for (StatusBarNotification s : nm.getActiveNotifications()) if (s.getId() == ("alert_" + rule).hashCode()) return s;
        return null;
    }

    static int countAlerts(NotificationManager nm, String rule) { return findAlert(nm, rule) == null ? 0 : 1; }

    @Test public void c_groupNotificationIsRead() {
        Store.reset(ctx);
        GroupListener.EXTRA.add(ctx.getPackageName());
        shell("cmd notification allow_listener ly.emad.souq/ly.emad.souq.GroupListener");
        long until = SystemClock.uptimeMillis() + 15000;
        while (!GroupListener.enabled(ctx) && SystemClock.uptimeMillis() < until) SystemClock.sleep(300);
        assertTrue("قراية الإشعارات ما اشتغلتش", GroupListener.enabled(ctx));
        SystemClock.sleep(2000);

        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("test_group", "test", NotificationManager.IMPORTANCE_DEFAULT));
        Person me = new Person.Builder().setName("أنا").build(), him = new Person.Builder().setName("صراف").build();
        String group = "صرافة بنغازي";
        postGroup(nm, 501, me, him, group, "صباح الخير، الدولار كاش 11.62 والصك 11.91");
        assertTrue("القروب ما بانش في القائمة", waitFor(() -> {
            for (Store.Seen s : Store.seen(ctx)) if (s.title.equals(group)) return true;
            return false;
        }));
        assertEquals(null, Store.reading(ctx, "grp:" + ctx.getPackageName() + "|" + group)); // ما اختارهش بعد
        Store.addSource(ctx, new Store.Source("grp:" + ctx.getPackageName() + "|" + group, Store.T_GROUP, group, "واتساب · من الإشعارات", true));
        postGroup(nm, 502, me, him, group, "تحديث: الدولار كاش 11.64 صك 11.93");
        assertTrue("السعر ما وصلش من الإشعار", waitFor(() -> {
            Agg.Reading r = Store.reading(ctx, "grp:" + ctx.getPackageName() + "|" + group);
            Double u = Store.nowParallel(ctx).get(Parser.USD);
            return r != null && u != null && Math.abs(u - 11.64) < 1e-9; // ننتظر الحساب نفسه مش بس القراية
        }));
        assertEquals(11.64, Store.nowParallel(ctx).get(Parser.USD), 1e-9);
        assertEquals(11.93, Store.nowParallel(ctx).get(Parser.CHQ), 1e-9);
        // رسالة عن بلاد ثانية ما تتحسبش
        postGroup(nm, 503, me, him, group, "الدولار في بغداد 1500 والبصرة 1498");
        SystemClock.sleep(2500);
        assertEquals(11.64, Store.nowParallel(ctx).get(Parser.USD), 1e-9);
        nm.cancelAll();
        GroupListener.EXTRA.clear();
    }

    static String k1(String s) { return "scale " + s; }

    static void postGroup(NotificationManager nm, int id, Person me, Person him, String group, String text) {
        Notification.MessagingStyle st = new Notification.MessagingStyle(me).setConversationTitle(group).setGroupConversation(true)
                .addMessage(text, System.currentTimeMillis(), him);
        nm.notify(id, new Notification.Builder(ctx, "test_group").setSmallIcon(R.drawable.ic_stat).setContentTitle(group).setContentText(text).setStyle(st).build());
    }

    interface Cond { boolean ok(); }

    static boolean waitFor(Cond c) {
        long until = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < until) { if (c.ok()) return true; SystemClock.sleep(300); }
        return c.ok();
    }

    /** المصادر الحقيقية على النت: لازم مصدر موازي واحد على الأقل يرجع سعر دولار منطقي. */
    @Test public void d_liveSources() {
        Store.reset(ctx);
        int ok = Refresh.fetchAll(ctx);
        StringBuilder rep = new StringBuilder("LIVE fetched=" + ok + "\n");
        for (Agg.Reading r : Store.readings(ctx)) rep.append("LIVE ").append(r.source).append(" ").append(MainActivity.ago(r.time)).append(" ").append(r.values).append("\n");
        for (Store.Source s : Store.sources(ctx)) rep.append("LIVE status ").append(s.id).append(": ").append(Store.status(ctx, s.id)).append("\n");
        try {
            String tag = Net.get(Sources.WASAT_TAG);
            java.util.regex.Matcher mm = java.util.regex.Pattern.compile("/news/\\d+").matcher(tag);
            int links = 0;
            while (mm.find()) links++;
            int i = tag.indexOf("/news/4");
            rep.append("LIVE wasat tag len=").append(tag.length()).append(" links=").append(links)
                    .append(" par=").append(Html.wasatLatest(tag, "الموازية")).append(" off=").append(Html.wasatLatest(tag, "الرسمية"))
                    .append(" around=").append(i >= 0 ? tag.substring(Math.max(0, i - 300), Math.min(tag.length(), i + 400)).replaceAll("\\s+", " ") : "-").append("\n");
        } catch (Exception e) { rep.append("LIVE wasat tag error ").append(e).append("\n"); }
        Map<String, Double> p = Store.nowParallel(ctx), o = Store.nowOfficial(ctx);
        rep.append("LIVE parallel ").append(p).append("\nLIVE official ").append(o);
        Log.i(T, rep.toString());
        System.out.println(rep);
        Map<String, Double> pt = Store.nowTripoli(ctx);
        rep.append("\nLIVE tripoli ").append(pt).append(" when=").append(MainActivity.whenLabel(Store.cityTime(ctx, Parser.TIP))).append(" src=").append(Store.citySource(ctx, Parser.TIP)).append(" old=").append(Store.cityOld(ctx, Parser.TIP));
        Log.i(T, rep.toString());
        Double usd = pt.get(Parser.USD);
        assertNotNull("قناة المشير ما رجعتش سعر دولار\n" + rep, usd);
        assertTrue(rep.toString(), usd > 7 && usd < 20);
        assertEquals("@lydollar", Store.citySource(ctx, Parser.TIP));
        Double tnd = pt.get(Parser.TND), egp = pt.get(Parser.EGP);
        if (tnd != null) assertTrue("التونسي غلط " + tnd, tnd > 2 && tnd < 5);
        if (egp != null) assertTrue("الجنيه غلط " + egp, egp > 0.1 && egp < 0.4);
        assertEquals("بنغازي من غير مصدر خاص بيها لازم تبقى فاضية، مش من مواقع عامة", null, p.get(Parser.USD));
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            shot("7-live-home");
        }
    }

    /** البحث عن مصادر جديدة على النت. محركات البحث ممكن ترفض المحاكي، فنسجل النتيجة بس. */
    @Test public void e_liveDiscovery() {
        Discover.Result r = Discover.run(ctx, s -> Log.i(T, "DISCOVER " + s));
        List<Store.Candidate> l = Store.candidates(ctx);
        StringBuilder rep = new StringBuilder("DISCOVER engines=" + r.engineOk + " searched=" + r.searched + " found=" + r.found + "\n");
        for (Store.Candidate k : l) rep.append("DISCOVER ").append(k.platform).append(" ").append(k.handle).append(" score=").append(k.score)
                .append(k.rejected ? " rejected " : " ok ").append(k.desc).append("\n");
        Log.i(T, rep.toString());
        System.out.println(rep);
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1000);
            click(sc, "tab_sources");
            click(sc, "discover_btn");
            shot("8-live-discover");
        }
    }
    /** أرقام الموازي والرسمي في «عملات تانية» لازم تكون منفصلة، حتى بخط كبير. */
    @Test public void f_currencyColumnsDontTouch() {
        for (String scale : new String[]{"1.0", "1.3"}) {
            shell("settings put system font_scale " + scale);
            SystemClock.sleep(800);
            seed();
            try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
                SystemClock.sleep(1500);
                sc.onActivity(a -> {
                    View sv = ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
                    android.widget.ScrollView scroll = (android.widget.ScrollView) ((android.view.ViewGroup) ((android.view.ViewGroup) sv).getChildAt(0)).getChildAt(0);
                    scroll.fullScroll(View.FOCUS_DOWN);
                });
                SystemClock.sleep(800);
                float d = ctx.getResources().getDisplayMetrics().density;
                for (String k : new String[]{Parser.EUR, Parser.GBP}) {
                    TextView p = find(sc, "cur_p_" + k), o = find(sc, "cur_o_" + k);
                    assertNotNull(k, p);
                    assertNotNull(k, o);
                    int[] pp = new int[2], oo = new int[2];
                    p.getLocationOnScreen(pp);
                    o.getLocationOnScreen(oo);
                    int gap = pp[0] - (oo[0] + o.getWidth()); // بالعربي: الموازي يمين الرسمي
                    assertTrue(k + " gap=" + gap + " at scale " + scale, gap >= 6 * d);
                    assertTrue(k + " parallel text cut at " + scale, p.getLayout() != null && p.getLayout().getLineWidth(0) <= p.getWidth() + 1);
                    assertTrue(k + " official text cut at " + scale, o.getLayout() != null && o.getLayout().getLineWidth(0) <= o.getWidth() + 1);
                }
                for (String k : new String[]{Parser.EGP, Parser.TND}) {
                    TextView p = find(sc, "cur_p_" + k);
                    assertTrue(k + " parallel text cut at " + scale, p.getLayout() != null && p.getLayout().getLineWidth(0) <= p.getWidth() + 1);
                }
                for (String k : new String[]{Parser.EUR, Parser.GBP, Parser.EGP, Parser.TND}) {
                    TextView n = find(sc, "cur_n_" + k); // اسم العملة في سطر واحد كامل
                    Log.i(T, "NAME " + k + " scale " + scale + " sp=" + n.getTextSize() / ctx.getResources().getDisplayMetrics().scaledDensity + " w=" + n.getWidth() / d);
                    assertTrue(k + " name too small at " + scale, n.getTextSize() >= 10 * d);
                    assertTrue(k + " name cut at " + scale, n.getLayout() != null && n.getLayout().getLineCount() == 1
                            && n.getLayout().getEllipsisCount(0) == 0 && n.getLayout().getLineWidth(0) <= n.getWidth() - n.getCompoundPaddingStart() - n.getCompoundPaddingEnd() + 1);
                }
                for (String k : new String[]{Parser.EUR, Parser.GBP, Parser.EGP, Parser.TND}) {
                    for (String pre : new String[]{"x100_", "r100_"}) {
                        TextView l = find(sc, pre + k); // سطر واحد كامل، ومش صغير بزايد
                        assertTrue(k1(scale) + " " + pre + k, l.getLayout().getLineCount() == 1 && l.getLayout().getEllipsisCount(0) == 0
                                && l.getLayout().getLineWidth(0) <= l.getWidth() + 1 && l.getTextSize() >= 9 * d);
                    }
                }
                for (String k : new String[]{"hero_bgz", "hero_tip"}) {
                    TextView h = find(sc, k);
                    assertTrue(k + " cut at " + scale, h.getLayout() != null && h.getLayout().getLineWidth(0) <= h.getWidth() + 1);
                }
                shot("9-currencies-font-" + scale);
            }
        }
        shell("settings put system font_scale 1.0");
    }

    /** 1.2: مصادره هي الأساس، والوقت والمصدر يبانوا، والسعر القديم يتكتب عليه قديم. */
    @Test public void h_ownSourcesAndStale() {
        Store.reset(ctx);
        // ترقية من 1.1: عين ليبيا والوسط شغالين وما فيش قناة المشير
        java.util.List<Store.Source> old11 = new java.util.ArrayList<>();
        old11.add(new Store.Source("ean", Store.T_WEB, "عين ليبيا", "", true));
        old11.add(new Store.Source("wasat", Store.T_WEB, "بوابة الوسط", "", true));
        old11.add(new Store.Source("cbl", Store.T_OFFICIAL, "مصرف ليبيا المركزي", "", true));
        Store.saveSources(ctx, old11);
        Store.putBool(ctx, "v12_sources", false);
        assertTrue(Store.source(ctx, "tg:lydollar").on);
        assertEquals(Parser.TIP, Store.source(ctx, "tg:lydollar").city);
        assertTrue(!Store.source(ctx, "ean").on && !Store.source(ctx, "wasat").on);
        assertTrue(Store.source(ctx, "cbl").on);

        long now = System.currentTimeMillis();
        Store.saveReading(ctx, new Agg.Reading("ean", now - 10 * 60_000L, m(Parser.USD, 11.59)), false); // مطفي: ما يدخلش
        Store.saveReading(ctx, new Agg.Reading("tg:lydollar", now - Agg.HOUR, m(Parser.USD, 11.05, Parser.CHQ, 11.20)), false);
        Store.saveReading(ctx, new Agg.Reading("cbl", now - Agg.DAY, m(Parser.USD, 6.55)), false);
        Refresh.recompute(ctx);
        assertEquals(11.05, Store.nowTripoli(ctx).get(Parser.USD), 1e-9);
        assertEquals(null, Store.nowParallel(ctx).get(Parser.USD));
        assertTrue(!Store.cityOld(ctx, Parser.TIP));
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            String w = ((TextView) find(sc, "when_tip")).getText().toString();
            assertTrue(w, w.startsWith("اليوم "));
            TextView st = find(sc, "src_tip");
            assertTrue(st.getText().toString(), st.getText().toString().contains("@lydollar"));
            assertEquals(0, st.getLayout().getEllipsisCount(0));
            assertEquals("ما فيش مصدر · أضفه", ((TextView) find(sc, "when_bgz")).getText().toString());
            TextView wb0 = find(sc, "when_bgz");
            assertTrue(wb0.getLayout().getLineWidth(0) <= wb0.getWidth() + 1);
            assertEquals("—", ((TextView) find(sc, "hero_bgz")).getText().toString());
            assertEquals("11.05", ((TextView) find(sc, "hero_tip")).getText().toString());
            shot("11-own-sources");
        }
        // آخر سعر من ثلاث أيام: يبان، ومكتوب عليه قديم، وما يدخلش التنبيهات
        Store.saveReading(ctx, new Agg.Reading("tg:lydollar", now - 3 * Agg.DAY, m(Parser.USD, 11.05)), false);
        Refresh.recompute(ctx);
        assertEquals(11.05, Store.nowTripoli(ctx).get(Parser.USD), 1e-9);
        assertTrue(Store.cityOld(ctx, Parser.TIP));
        // بنغازي: قناة فيها شراء وبيع
        Store.addSource(ctx, new Store.Source("tg:bgz_test", Store.T_TG, "صرافة بنغازي", "قناة تيليجرام", true, Parser.BGZ));
        Store.saveReading(ctx, new Agg.Reading("tg:bgz_test", now - 30 * 60_000L, m(Parser.USD, 11.10, Parser.BUY, 11.05, Parser.SELL, 11.15)), false);
        Refresh.recompute(ctx);
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            String w = ((TextView) find(sc, "when_tip")).getText().toString();
            assertTrue(w, w.startsWith("قديم · "));
            assertEquals("شراء 11.05 · بيع 11.15", ((TextView) find(sc, "bs_bgz")).getText().toString());
            assertTrue(((TextView) find(sc, "src_bgz")).getText().toString().contains("@bgz_test"));
            TextView wt = find(sc, "when_tip");
            assertTrue(wt.getLayout().getLineWidth(0) <= wt.getWidth() + 1);
            shot("12-stale-and-buy-sell");
        }
    }

    /** التنقل بين التبويبات بالسحب، والضغط على التبويب يبقى شغال. */
    @Test public void i_swipeBetweenTabs() {
        seed();
        try (ActivityScenario<MainActivity> sc = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int w = dm.widthPixels, y = dm.heightPixels / 2;
            int[] tab = new int[1];
            Runnable read = () -> sc.onActivity(a -> tab[0] = a.tab);
            read.run();
            assertEquals(MainActivity.HOME, tab[0]);
            shell("input swipe " + (int) (w * 0.15) + " " + y + " " + (int) (w * 0.85) + " " + y + " 120"); // لليمين: التبويب اللي بعده
            SystemClock.sleep(800); read.run();
            assertEquals(MainActivity.CHART, tab[0]);
            shot("13-swipe-chart");
            shell("input swipe " + (int) (w * 0.15) + " " + y + " " + (int) (w * 0.85) + " " + y + " 120");
            SystemClock.sleep(800); read.run();
            assertEquals(MainActivity.ALERTS, tab[0]);
            shell("input swipe " + (int) (w * 0.85) + " " + y + " " + (int) (w * 0.15) + " " + y + " 120"); // لليسار: يرجع
            SystemClock.sleep(800); read.run();
            assertEquals(MainActivity.CHART, tab[0]);
            shell("input swipe " + (int) (w * 0.5) + " " + (int) (dm.heightPixels * 0.7) + " " + (int) (w * 0.5) + " " + (int) (dm.heightPixels * 0.3) + " 200"); // سحب لفوق: ما يبدلش
            SystemClock.sleep(800); read.run();
            assertEquals(MainActivity.CHART, tab[0]);
            click(sc, "tab_sources"); // الضغط
            SystemClock.sleep(600); read.run();
            assertEquals(MainActivity.SOURCES, tab[0]);
            shell("input swipe " + (int) (w * 0.15) + " " + y + " " + (int) (w * 0.85) + " " + y + " 120"); // آخر تبويب: يبقى
            SystemClock.sleep(800); read.run();
            assertEquals(MainActivity.SOURCES, tab[0]);
        }
    }

    /** دوّر على قناة «التركي للصرافة» (صفحة طرابلس اللي بعتها عماد). نسجل اللي نلقاه بس. */
    @Test public void j_findTurki() {
        String[] qs = {"التركي للصرافة تيليجرام", "\"التركي للصرافة\" site:t.me", "التركي للصرافة طرابلس سعر الدولار", "Alturki exchange Libya telegram"};
        java.util.Set<String> tg = new java.util.LinkedHashSet<>(), fb = new java.util.LinkedHashSet<>();
        for (String q : qs) for (String url : Discover.engines(q)) {
            try {
                String html = Net.get(url);
                java.util.List<String> h = Html.telegramHandles(html);
                tg.addAll(h); fb.addAll(Html.facebookPages(html));
                Log.i(T, "TURKI q=" + q + " engine=" + url.substring(8, 20) + " tg=" + h + " len=" + html.length());
                if (!h.isEmpty()) break;
            } catch (Exception e) { Log.i(T, "TURKI q=" + q + " err " + e); }
        }
        Log.i(T, "TURKI fb=" + fb);
        for (String hnd : tg) {
            try {
                String html = Net.get("https://t.me/s/" + hnd);
                java.util.List<Html.Post> ps = Html.telegramPosts(html);
                String last = ps.isEmpty() ? "" : ps.get(ps.size() - 1).text.replaceAll("\\s+", " ");
                Log.i(T, "TURKI ch " + hnd + " title=" + Html.telegramTitle(html) + " posts=" + ps.size()
                        + (ps.isEmpty() ? "" : " last=" + MainActivity.ago(ps.get(ps.size() - 1).time) + " " + Parser.parseCities(last) + " | " + last.substring(0, Math.min(200, last.length()))));
            } catch (Exception e) { Log.i(T, "TURKI ch " + hnd + " err " + e); }
        }
    }
}
