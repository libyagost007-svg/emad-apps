package ly.emad.retry;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.json.JSONObject;

/**
 * عملية مستقلة بصلاحية shell يطلقها التطبيق عبر ADB الداخلي، وتتحدث معه بأسطر نصية:
 * يستقبل «stop» و«preview»، ويرسل «S حالة» و«P صورة». انقطاع الاتصال يعني التوقف. ينشئ شاشة افتراضية، ينقل إليها التطبيق،
 * يقرأ نصوصها ويضغط زر إعادة المحاولة ما دامت رسالة الانشغال ظاهرة، ويتوقف عند أي تغيّر.
 */
public class Engine {
    private final Context ctx;
    private final Object frameLock = new Object();
    private final Retry retry = new Retry();
    private Thread worker;
    private HandlerThread frames, uiThread;
    private ImageReader reader;
    private Image last;
    private VirtualDisplay display;
    private UiAutomation ui;

    public Engine(Context context) { ctx = new ShellContext(context); }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true);
        try {
            JSONObject o = new JSONObject(new String(Base64.getDecoder().decode(args[0]), StandardCharsets.UTF_8));
            Looper.prepareMainLooper();
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getDeclaredMethod("systemMain").invoke(null);
            Engine e = new Engine((Context) at.getDeclaredMethod("getSystemContext").invoke(thread));
            e.start(o.getString("pkg"), o.getString("comp"), o.getString("busy"), o.getString("button"), o.getString("accept"),
                    Gap.stored(o.optInt("interval_ms"), o.optInt("interval", 20)), o.getInt("max"), o.getInt("tries"), o.getInt("w"), o.getInt("h"), o.getInt("dpi"));
            daemon(() -> {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                    for (String l; (l = in.readLine()) != null; ) {
                        if (l.equals("stop")) e.stop();
                        else if (l.equals("preview")) {
                            byte[] p = e.preview();
                            if (p != null) send(out, "P " + Base64.getEncoder().encodeToString(p));
                        }
                    }
                } catch (IOException ignored) {}
                e.stop(); // انقطع التطبيق: أعد كل شيء كما كان
            });
            daemon(() -> {
                while (true) {
                    boolean on = Logic.running(e.retry.state);
                    send(out, "S " + e.status());
                    if (!on) System.exit(0);
                    SystemClock.sleep(1000);
                }
            });
            Looper.loop();
        } catch (Throwable t) {
            Throwable c = t.getCause() == null ? t : t.getCause();
            send(out, "S {\"state\":\"error\",\"msg\":" + JSONObject.quote("تعذر بدء المحرّك: " + c) + "}");
            System.exit(1);
        }
    }

    private static void daemon(Runnable r) { Thread t = new Thread(r); t.setDaemon(true); t.start(); }

    private static void send(PrintStream out, String line) {
        byte[] b = (line + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (out) { out.write(b, 0, b.length); out.flush(); }
    }

    synchronized void start(String pkg, String component, String busy, String button, String accept,
            int intervalMs, int maxMinutes, int maxTries, int w, int h, int dpi) {
        if (worker != null && worker.isAlive()) return;
        worker = new Thread(() -> run(pkg, component, busy, button, accept,
                intervalMs, maxMinutes * 60_000L, maxTries, w, h, dpi), "retry");
        worker.start();
    }

    void stop() { retry.stop = true; }

    String status() {
        try {
            long left = retry.nextAt == 0 ? 0 : Math.max(0, (retry.nextAt - SystemClock.elapsedRealtime()) / 1000);
            return new JSONObject().put("state", retry.state).put("msg", retry.msg).put("count", retry.count).put("next", left)
                    .put("real", retry.realMs).put("late", retry.appLate).put("read", Nodes.Eye.cost).toString();
        } catch (Exception e) { return "{}"; }
    }

    private void run(String pkg, String component, String busy, String button, String accept,
            long interval, long max, int maxTries, int w, int h, int dpi) {
        String end = "error", why = "";
        int root = -1;
        boolean moved = false;
        try {
            root = Logic.rootTask(sh("am", "stack", "list"), pkg);
            if (root < 0) throw new Exception("التطبيق غير مفتوح. افتحه وأوصله إلى رسالة الانشغال، ثم ارجع واضغط تشغيل.");
            connectUi();
            openDisplay(w, h, dpi);
            int id = display.getDisplay().getDisplayId();
            moved = true;
            String out = sh("am", "display", "move-stack", String.valueOf(root), String.valueOf(id));
            if (out.contains("Exception") || out.contains("Error") || out.contains("Unknown"))
                out = sh("am", "start", "--display", String.valueOf(id), "-f", "0x10200000",
                        "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", component);
            if (out.contains("Exception") || out.contains("Error"))
                throw new Exception("رفض النظام نقل التطبيق إلى الخلفية: " + firstLine(out));

            Nodes.Eye eye = new Nodes.Eye();
            String[] r = retry.loop(new Retry.Screen() {
                @Override public Retry.Found look() {
                    return eye.look(() -> {
                        if (Build.VERSION.SDK_INT >= 34) ui.clearCache();
                        SparseArray<List<AccessibilityWindowInfo>> all = ui.getWindowsOnAllDisplays();
                        return all == null ? null : all.get(id);
                    }, pkg, busy, button, retry.fast);
                }
                @Override public void press(Object b, boolean tap) throws Exception {
                    AccessibilityNodeInfo n = (AccessibilityNodeInfo) b;
                    if (!tap && Nodes.click(n)) return;
                    Rect q = new Rect();
                    n.getBoundsInScreen(q);
                    if (!q.isEmpty()) sh("input", "-d", String.valueOf(id), "tap",
                            String.valueOf(q.centerX()), String.valueOf(q.centerY()));
                }
                @Override public void idle(long ms) throws InterruptedException { Thread.sleep(ms); }
                @Override public long now() { return SystemClock.elapsedRealtime(); }
            }, false, accept, interval, max, maxTries);
            end = r[0]; why = r[1];
        } catch (Throwable t) {
            end = "error";
            why = t.getMessage() == null ? t.toString() : t.getMessage();
        } finally {
            // أعد التطبيق إلى الشاشة الرئيسية قبل إغلاق الشاشة الافتراضية
            if (moved && root >= 0) try { sh("am", "display", "move-stack", String.valueOf(root), "0"); Thread.sleep(700); } catch (Throwable ignored) {}
            close();
            retry.nextAt = 0; retry.msg = why; retry.state = end;
        }
    }

    // ---------- الشاشة الافتراضية ----------

    private void openDisplay(int w, int h, int dpi) throws Exception {
        frames = new HandlerThread("frames"); frames.start();
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        reader.setOnImageAvailableListener(r -> {
            synchronized (frameLock) {
                try {
                    Image i = r.acquireLatestImage();
                    if (i == null) return;
                    if (last != null) last.close();
                    last = i;
                } catch (IllegalStateException ignored) {}
            }
        }, new Handler(frames.getLooper()));

        // القيم من DisplayManager (بعضها مخفي): عامة، محتواها وحدها، تقبل اللمس، تدور مع المحتوى
        int basic = 1 | 1 << 1 | 1 << 3 | 1 << 6 | 1 << 7;
        int full = basic;
        if (Build.VERSION.SDK_INT >= 33) full |= 1 << 10 | 1 << 11 | 1 << 12 | 1 << 13; // موثوقة، مجموعة مستقلة، غير مقفلة
        if (Build.VERSION.SDK_INT >= 34) full |= 1 << 14;                                // تركيز مستقل
        Constructor<DisplayManager> c = DisplayManager.class.getDeclaredConstructor(Context.class);
        c.setAccessible(true);
        DisplayManager dm = c.newInstance(ctx);
        Throwable err = null;
        for (int flags : new int[]{full, basic, 1 | 1 << 3}) {
            try {
                display = dm.createVirtualDisplay("muawid", w, h, dpi, reader.getSurface(), flags);
                if (display != null) return;
            } catch (RuntimeException e) { err = e; }
        }
        throw new Exception("رفض الهاتف إنشاء شاشة الخلفية" + (err == null ? "" : ": " + err.getMessage()));
    }

    byte[] preview() {
        synchronized (frameLock) {
            if (last == null) return null;
            try {
                Image.Plane p = last.getPlanes()[0];
                int w = last.getWidth(), h = last.getHeight(), full = p.getRowStride() / p.getPixelStride();
                Bitmap b = Bitmap.createBitmap(full, h, Bitmap.Config.ARGB_8888);
                p.getBuffer().rewind();
                b.copyPixelsFromBuffer(p.getBuffer());
                Bitmap cut = Bitmap.createBitmap(b, 0, 0, w, h);
                Bitmap s = Bitmap.createScaledBitmap(cut, 360, Math.max(1, 360 * h / w), true);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                s.compress(Bitmap.CompressFormat.JPEG, 75, o);
                return o.toByteArray();
            } catch (Throwable t) { return null; }
        }
    }

    private void close() {
        if (display != null) { display.release(); display = null; }
        synchronized (frameLock) {
            if (last != null) { last.close(); last = null; }
            if (reader != null) { reader.close(); reader = null; }
        }
        if (frames != null) { frames.quitSafely(); frames = null; }
        if (ui != null) {
            try { UiAutomation.class.getDeclaredMethod("disconnect").invoke(ui); } catch (Throwable ignored) {}
            ui = null;
        }
        if (uiThread != null) { uiThread.quitSafely(); uiThread = null; }
    }

    // ---------- القراءة والضغط ----------

    private void connectUi() throws Exception {
        uiThread = new HandlerThread("ui"); uiThread.start();
        Class<?> iface = Class.forName("android.app.IUiAutomationConnection");
        Constructor<?> cc = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor();
        cc.setAccessible(true);
        Constructor<UiAutomation> uc = UiAutomation.class.getDeclaredConstructor(Looper.class, iface);
        uc.setAccessible(true);
        ui = uc.newInstance(uiThread.getLooper(), cc.newInstance());
        // بلا تعطيل لخدمات إمكانية الوصول الأخرى على الهاتف
        UiAutomation.class.getDeclaredMethod("connect", int.class)
                .invoke(ui, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
    }

    private static String firstLine(String s) { return s.trim().split("\n")[0]; }

    private static String sh(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getOutputStream().close();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            byte[] b = new byte[8192];
            for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
        }
        p.waitFor();
        return o.toString("UTF-8");
    }

    /** النظام يتحقق أن اسم الحزمة يطابق صلاحية shell. */
    private static final class ShellContext extends ContextWrapper {
        ShellContext(Context base) { super(base); }
        @Override public String getPackageName() { return "com.android.shell"; }
        @Override public String getOpPackageName() { return "com.android.shell"; }
        @Override public Context getApplicationContext() { return this; }
        @Override public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
        }
    }
}
