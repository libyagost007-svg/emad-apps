package ly.emad.miqat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.AnalogClock;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.TextClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** اختبارات على جهاز حقيقي (محاكي): كل الواجهات، كل الخيارات، مسار الأداة عبر النظام، فتح المنبّه، والشاشات. */
@RunWith(AndroidJUnit4.class)
public class MiqatTest {
    static final String TAG = "MiqatTest";
    static Instrumentation ins;
    static Context ctx;
    static File out;

    @BeforeClass public static void setup() {
        ins = InstrumentationRegistry.getInstrumentation();
        ctx = ins.getTargetContext();
        out = new File(ctx.getFilesDir(), "shots");
        out.mkdirs();
        Cfg.sp(ctx).edit().clear().commit();
    }

    // ------------------------------------------------------------------ أدوات

    static Bitmap renderView(Cfg cfg, int wDp, int hDp) {
        final Bitmap[] res = new Bitmap[1];
        final Throwable[] err = new Throwable[1];
        ins.runOnMainSync(() -> {
            try {
                float d = ctx.getResources().getDisplayMetrics().density;
                int w = Math.round(wDp * d), h = Math.round(hDp * d);
                FrameLayout host = new FrameLayout(ctx);
                RemoteViews rv = Clock.build(ctx, cfg, wDp, hDp, 1f, null);
                View v = rv.apply(ctx, host);
                host.addView(v, new FrameLayout.LayoutParams(w, h));
                host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                host.layout(0, 0, w, h);
                if (cfg.f().analog) {
                    View cl = v.findViewById(R.id.clock);
                    assertTrue("AnalogClock expected", cl instanceof AnalogClock);
                } else {
                    assertTrue("TextClock expected", v.findViewById(R.id.t_time) instanceof TextClock);
                    for (int tid : new int[]{R.id.t_time, R.id.t_date, R.id.t_hour, R.id.t_min, R.id.t_day, R.id.t_sec}) {
                        View tv0 = v.findViewById(tid);
                        if (!(tv0 instanceof android.widget.TextView) || tv0.getVisibility() != View.VISIBLE) continue;
                        android.widget.TextView tv = (android.widget.TextView) tv0;
                        float need = tv.getPaint().measureText(tv.getText().toString());
                        String what = cfg.f().name + " " + ctx.getResources().getResourceEntryName(tid) + " '" + tv.getText() + "' " + wDp + "x" + hDp;
                        assertTrue(what + " cut horizontally: " + need + " > " + tv.getWidth(), need <= tv.getWidth() + 2);
                        int top = 0;
                        for (View x = tv; x != host && x != null; x = (View) x.getParent()) top += x.getTop();
                        assertTrue(what + " cut vertically: " + top + ".." + (top + tv.getHeight()) + " of " + h,
                                top >= -2 && top + tv.getHeight() <= h + 2);
                    }
                }
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                Paint p = new Paint();
                p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF3A4566, 0xFF1A2036, 0xFF6A4A35}, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                host.draw(c);
                res[0] = b;
            } catch (Throwable e) { err[0] = e; }
        });
        if (err[0] != null) throw new AssertionError(cfg.f().name + ": " + err[0], err[0]);
        return res[0];
    }

    static int changedPixels(Bitmap withClock, Bitmap empty) {
        int n = 0;
        for (int y = 0; y < withClock.getHeight(); y += 2)
            for (int x = 0; x < withClock.getWidth(); x += 2)
                if (withClock.getPixel(x, y) != empty.getPixel(x, y)) n++;
        return n;
    }

    static Bitmap emptyLike(Bitmap b) {
        Bitmap e = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(e);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, b.getWidth(), b.getHeight(), new int[]{0xFF3A4566, 0xFF1A2036, 0xFF6A4A35}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, b.getWidth(), b.getHeight(), p);
        return e;
    }

    static void save(Bitmap b, String name) {
        try (FileOutputStream fo = new FileOutputStream(new File(out, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, fo);
        } catch (Exception e) { Log.w(TAG, "save " + name, e); }
    }

    static void shot(String name) {
        SystemClock.sleep(400);
        Bitmap b = ins.getUiAutomation().takeScreenshot();
        if (b != null) save(b, name);
    }

    // ------------------------------------------------------------------ الاختبارات

    @Test public void everyFaceRendersAndShowsSomething() {
        List<Bitmap> sheet = new ArrayList<>();
        for (Face f : Face.ALL) {
            for (boolean sec : new boolean[]{true, false}) {
                Cfg c = Cfg.of(f.id);
                c.seconds = sec;
                int w = f.analog ? 200 : 300, h = f.analog ? 200 : 170;
                Bitmap b = renderView(c, w, h);
                int changed = changedPixels(b, emptyLike(b));
                assertTrue(f.name + " drew nothing (" + changed + ")", changed > 300);
                if (sec) { save(b, "face_" + f.id + ".png"); sheet.add(b); }
            }
        }
        // لوحة واحدة لكل الواجهات
        int cols = 4, cell = 360;
        int rows = (sheet.size() + cols - 1) / cols;
        Bitmap all = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(all);
        c.drawColor(0xFF07090F);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < sheet.size(); i++) {
            Bitmap b = sheet.get(i);
            float s = Math.min((cell - 16f) / b.getWidth(), (cell - 16f) / b.getHeight());
            int bw = Math.round(b.getWidth() * s), bh = Math.round(b.getHeight() * s);
            int x = (i % cols) * cell + (cell - bw) / 2, y = (i / cols) * cell + (cell - bh) / 2;
            c.drawBitmap(b, null, new android.graphics.Rect(x, y, x + bw, y + bh), p);
        }
        save(all, "all_faces.png");
    }

    @Test public void everyOptionCombinationRenders() {
        for (Face f : Face.ALL) {
            for (int shape = 0; shape < 4; shape++) {
                Cfg c = Cfg.of(f.id);
                c.shape = shape; c.alpha = 55; c.bgA = 30; c.size = 40 + shape * 20; c.bg = 0xFF3C3489;
                c.accent = 0xFF34C759; c.fg = 0xFFE8C77E; c.hour = shape % 3; c.date = shape % 2 == 0;
                c.seconds = shape % 2 == 1;
                renderView(c, 110 + shape * 60, 110 + shape * 30);
            }
        }
        Cfg c = Cfg.of(Face.ROYAL);
        c.alpha = 40; c.bgA = 0; c.shape = Face.SH_SQUIRCLE;
        save(renderView(c, 200, 200), "opt_royal_transparent.png");
        Cfg d = Cfg.of(Face.D_STACK);
        d.hour = Cfg.H_24; d.shape = Face.SH_ROUND; d.bgA = 60; d.bg = 0xFF13224A;
        save(renderView(d, 180, 180), "opt_stack_24h.png");
    }

    @Test public void dialBitmapsAreCenteredAndEven() {
        for (Face f : Face.ALL) {
            if (!f.analog) continue;
            Cfg c = Cfg.of(f.id);
            Dial.Art a = Dial.render(ctx, c, 501);
            assertEquals(0, a.dial.getWidth() % 2);
            assertEquals(a.dial.getHeight(), a.hour.getHeight());
            assertEquals(a.dial.getHeight(), a.min.getHeight());
            assertNotNull(a.sec);
            assertEquals(0, a.hour.getWidth() % 2);
            assertEquals(0, a.sec.getWidth() % 2);
            assertTrue(a.bytes() < 4_000_000);
        }
    }

    @Test public void settingsSurviveSaveAndLoad() {
        Cfg c = Cfg.of(Face.D_GOLD);
        c.size = 77; c.alpha = 66; c.bgA = 12; c.accent = 0xFF123456; c.hour = Cfg.H_24; c.tap = Cfg.TAP_CLOCK; c.date = false;
        c.save(ctx, "t");
        Cfg l = Cfg.load(ctx, "t");
        assertNotNull(l);
        assertEquals(Face.D_GOLD, l.face);
        assertEquals(77, l.size);
        assertEquals(66, l.alpha);
        assertEquals(12, l.bgA);
        assertEquals(0xFF123456, l.accent);
        assertEquals(Cfg.H_24, l.hour);
        assertEquals(Cfg.TAP_CLOCK, l.tap);
        assertEquals(false, l.date);
        Cfg.delete(ctx, "t");
        assertEquals(null, Cfg.load(ctx, "t"));
    }

    /** المسار الحقيقي: النظام يستقبل الساعة بكامل حجمها (أكبر صورة ممكنة) لكل الواجهات. */
    @Test public void realWidgetPipelineAcceptsFullSize() {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        AppWidgetHost host = new AppWidgetHost(ctx, 4242);
        host.startListening();
        int id = host.allocateAppWidgetId();
        try {
            ComponentName cn = new ComponentName(ctx, ClockWidget.class);
            boolean bound = m.bindAppWidgetIdIfAllowed(id, cn);
            assertTrue("bind not allowed (grantbind missing)", bound);
            Bundle o = new Bundle();
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 600);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 600);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 600);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 600);
            m.updateAppWidgetOptions(id, o);
            for (Face f : Face.ALL) {
                Cfg c = Cfg.of(f.id);
                c.size = 100;
                c.save(ctx, "w" + id);
                float scale = ClockWidget.update(ctx, m, id);
                assertEquals(f.name + " was not accepted at full size", 1f, scale, 0.001f);
            }
            AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
            assertNotNull(info);
            Cfg c = Cfg.of(Face.PHOTO);
            c.save(ctx, "w" + id);
            assertEquals(1f, ClockWidget.update(ctx, m, id), 0.001f);
            final View[] v = new View[1];
            ins.runOnMainSync(() -> v[0] = host.createView(ctx, id, info));
            SystemClock.sleep(800);
            final Bitmap[] b = new Bitmap[1];
            ins.runOnMainSync(() -> {
                int px = 600;
                v[0].measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY));
                v[0].layout(0, 0, px, px);
                b[0] = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(b[0]);
                cv.drawColor(Color.DKGRAY);
                v[0].draw(cv);
            });
            save(b[0], "host_view.png");
            int n = 0;
            for (int y = 0; y < 600; y += 3) for (int x = 0; x < 600; x += 3) if (b[0].getPixel(x, y) != Color.DKGRAY) n++;
            assertTrue("host view is empty", n > 500);
        } finally {
            host.deleteAppWidgetId(id);
            host.stopListening();
        }
    }

    @Test public void tapOpensTheAlarmApp() {
        Intent alarm = Tap.intent(ctx, Cfg.TAP_ALARM, 1);
        ResolveInfo ri = ctx.getPackageManager().resolveActivity(alarm, 0);
        assertNotNull("no app handles the alarm tap", ri);
        Log.i(TAG, "alarm -> " + ri.activityInfo.packageName + "/" + ri.activityInfo.name);
        assertNotNull(ctx.getPackageManager().resolveActivity(Tap.intent(ctx, Cfg.TAP_CLOCK, 1), 0));
        assertNotNull(ctx.getPackageManager().resolveActivity(Tap.intent(ctx, Cfg.TAP_SETTINGS, 1), 0));
        // المسار الحقيقي: نفس ما يحدث عند لمس الساعة على الشاشة الرئيسية
        String clockPkg = ri.activityInfo.packageName;
        // مثل المشغّل: اللمسة تأتي من تطبيق ظاهر في المقدمة
        ActivityScenario<MainActivity> front = ActivityScenario.launch(MainActivity.class);
        SystemClock.sleep(1500);
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            Tap.pending(ctx, Cfg.of(Face.PHOTO), 1).send(ctx, 0, null, null, null, null, o.toBundle());
        } catch (Exception e) { throw new AssertionError(e); }
        String fg = null;
        for (int i = 0; i < 20 && !clockPkg.equals(fg); i++) {
            SystemClock.sleep(500);
            android.view.accessibility.AccessibilityNodeInfo n = ins.getUiAutomation().getRootInActiveWindow();
            fg = n == null || n.getPackageName() == null ? null : n.getPackageName().toString();
        }
        shot("tap_alarm.png");
        front.close();
        assertEquals("tapping the clock did not open the alarm app", clockPkg, fg);
        ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(800);
    }

    @Test public void previewStaysVisibleWhileEditing() {
        Intent i = new Intent(ctx, ConfigActivity.class).putExtra(ConfigActivity.FACE, Face.PHOTO);
        try (ActivityScenario<ConfigActivity> s = ActivityScenario.launch(i)) {
            SystemClock.sleep(2500);
            final boolean[] visible = new boolean[1];
            s.onActivity(a -> {
                View root = ((FrameLayout) a.findViewById(android.R.id.content)).getChildAt(0);
                android.view.ViewGroup g = (android.view.ViewGroup) root;
                ScrollView sv = null;
                View stage = null;
                for (int k = 0; k < g.getChildCount(); k++) {
                    if (g.getChildAt(k) instanceof ScrollView) sv = (ScrollView) g.getChildAt(k);
                    else if (stage == null) stage = ((android.view.ViewGroup) g.getChildAt(k)).getChildAt(1);
                }
                assertNotNull(sv);
                sv.scrollTo(0, 100000);
                visible[0] = stage != null && stage.getGlobalVisibleRect(new android.graphics.Rect()) && stage.getHeight() > 100;
            });
            SystemClock.sleep(500);
            shot("config_scrolled_bottom.png");
            assertTrue("preview hidden after scrolling to the options", visible[0]);
        }
    }

    @Test public void screensOpenAndLookRight() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(3500);
            shot("main_top.png");
        }
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(3500);
            s.onActivity(a -> {
                View v = ((FrameLayout) a.findViewById(android.R.id.content)).getChildAt(0);
                if (v instanceof ScrollView) ((ScrollView) v).scrollTo(0, Math.round(900 * a.getResources().getDisplayMetrics().density));
            });
            shot("main_gallery.png");
        }
        for (int face : new int[]{Face.PHOTO, Face.D_LOCK}) {
            Intent i = new Intent(ctx, ConfigActivity.class).putExtra(ConfigActivity.FACE, face);
            try (ActivityScenario<ConfigActivity> s = ActivityScenario.launch(i)) {
                SystemClock.sleep(3000);
                shot("config_" + face + "_top.png");
                s.onActivity(a -> {
                    View root = ((FrameLayout) a.findViewById(android.R.id.content)).getChildAt(0);
                    View sv = ((android.view.ViewGroup) root).getChildAt(0);
                    if (sv instanceof ScrollView) ((ScrollView) sv).scrollTo(0, Math.round(1000 * a.getResources().getDisplayMetrics().density));
                });
                shot("config_" + face + "_options.png");
            }
        }
    }
}
