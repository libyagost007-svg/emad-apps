package ly.emad.roam;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.hardware.HardwareBuffer;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

/**
 * يفتح صفحة الشرائح في الإعدادات تحت غطاء التطبيق المتحرك،
 * يجد الخط بالاسم ويضغط مفتاحه، ثم يرجع.
 */
public class GuardService extends AccessibilityService {
    static final int LOCK = 0, UNLOCK = 1, TOGGLE = 2, SET_DATA = 3, SET_NET = 4;
    public static volatile GuardService self;

    // صفوف صفحة الشرائح لاختيار خط البيانات، وصفحة الشبكة لاختيار نوع التغطية
    private static final String[] DATA_ROW = {
            "بيانات الهاتف المحمول", "بيانات الجوّال", "بيانات الجوال", "بيانات SIM",
            "Mobile data", "Cellular data", "Data SIM", "Mobile data SIM"};

    // فقط عناوين إدارة الشرائح — لا نضغط أبدًا على واي فاي/اتصالات/إعدادات عامة
    private static final String[] NAV = {
            "إدارة SIM", "إدارة بطاقات SIM", "إدارة بطاقة SIM", "بطاقات SIM", "شرائح SIM", "مدير بطاقة SIM", "مدير SIM",
            "SIM card manager", "SIM manager", "Manage SIM", "SIM cards"};
    // نوافذ سامسونج التي تظهر على صفحة الشرائح ونريد تجاهلها/إغلاقها دون «تحديث»
    private static final String[] DISMISS_TITLES = {"تحديث بطاقات SIM", "update SIM", "Update SIM"};
    private static final String[] DISMISS_BTNS = {"ليس الآن", "لاحقًا", "لاحقاً", "إلغاء", "Not now", "Later", "Cancel", "Skip", "تخطي"};
    private static final String[] USE = {
            "استخدام", "تشغيل", "تفعيل", "Use SIM", "Use this SIM", "Turn on", "Enable"};
    private static final String[] CONFIRM = {
            "إيقاف التشغيل", "إيقاف", "تعطيل", "نعم", "موافق", "تأكيد", "متابعة", "تشغيل", "تفعيل",
            "Turn off", "Disable", "Yes", "OK", "Confirm", "Continue", "Turn on", "Enable"};
    private static final String[] AVOID = {"قفل", "PIN", "lock", "Lock", "رمز", "إضافة", "Add", "المفضل", "Preferred", "تبديل", "تنزيل", "Download", "تحديث", "Update", "واي فاي", "Wi-Fi", "بلوتوث", "Bluetooth", "الطيران", "طيران"};

    // للاختبارات فقط
    static volatile Intent settingsOverride;
    static volatile Intent[] settingsOverrideList;
    static volatile Intent netOverride;      // صفحة الشبكة وقت إعادة التثبيت بعد القفل والتفعيل
    static volatile boolean includeOwn;
    static volatile long timeoutMs = 24000;
    static volatile String lastResult;
    static volatile boolean trace;

    static final java.util.ArrayDeque<String> trail = new java.util.ArrayDeque<>();
    private long t0() { return SystemClock.elapsedRealtime() - start; }

    private void tr(String m) {
        String line = t0() + "ms " + m;
        synchronized (trail) { trail.addLast(line); while (trail.size() > 80) trail.removeFirst(); }
        if (trace) android.util.Log.e("RoamTest", line);
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private LockView ov;
    private boolean busy, scanning, selecting;
    private String netArg;        // نوع التغطية المطلوب لـ SET_NET
    private boolean selPicked;    // ضُغط خيار البيانات/الشبكة
    private int selNav;           // عدد مرات الانتقال لصفحة الشبكة
    private Class<?> back;
    private final java.util.LinkedHashMap<String, Lines.Scanned> found = new java.util.LinkedHashMap<>();
    private int section = -1, stillPages;
    private String target;
    private int op;
    private long start, toggledAt, lostAt;
    private boolean toggled, entered, desiredSet, desired;
    private int scrolls, confirms, wizardClicks;
    private long lastSysCheck;
    private Boolean sysBefore;
    private final Set<String> clickedNav = new HashSet<>();
    private boolean sawSimPage;
    private int navClicks, dismissClicks;

    @Override protected void onServiceConnected() { self = this; listening = true; ly.emad.subat.Hand.attach(this); listen(); watch().sync(); }

    // ------------------------------------------------------------------ «إدارة»: خدمة وحدة للخطوط والتنويم
    /** مشغولة بخط ولا بنافذة الشركة؟ (الموصّل يستنى قبل ما يبدا ولا بين تطبيقين). */
    public static boolean busyNow() { GuardService s = self; return s != null && (s.busy || UssdWin.armed()); }

    /** الموصّل بدا دفعة: نشغّلوا الأحداث. */
    public static void wake() { GuardService s = self; if (s != null) s.h.post(s::listen); }

    private long handWaitSince;

    /** دفعة تنويم شغالة: توقف في الحال (التطبيق اللي في يدها يرجع للطابور)، ونعاودوا نحاولوا كل 50ms (حد أقصى 4 ثواني). */
    private boolean holdForHand(Runnable again) {
        if (!ly.emad.subat.Hand.active() || ly.emad.subat.Hand.parked()) { handWaitSince = 0; return false; }
        ly.emad.subat.Hand.requestPause();
        long now = SystemClock.elapsedRealtime();
        if (handWaitSince == 0) handWaitSince = now;
        if (now - handWaitSince > 6000) { handWaitSince = 0; return false; }   // سُبات يقدر ياخذ 4 ثواني يسكّر صفحته
        h.postDelayed(again, 50);
        return true;
    }

    private NetWatch watch;
    NetWatch watch() { if (watch == null) watch = new NetWatch(this); return watch; }

    // ------------------------------------------------------------------ البطارية
    // الأحداث تجي من كل التطبيقات (كل تغيّر في أي شاشة)، وكل حدث يصحّي حارس. وهو قاعد ما يديرش شي ما يحتاجهاش:
    // يسمع الأحداث بس وقت قفل/تفعيل/نافذة الشركة/مراقبة صفحة سامسونج المتأخرة، وغير هك يقفلها كلها.
    private boolean listening = true;
    private final Runnable relisten = this::listen;

    /** يشغّل الأحداث لو فيه شغل، ويطفيها لو ما فيش (ويعاود يشوف كل ثانية وهي شغالة). */
    public void listen() {
        boolean need = busy || UssdWin.armed() || SystemClock.elapsedRealtime() < watchUntil || ly.emad.subat.Hand.active();
        h.removeCallbacks(relisten);
        if (need != listening) {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.eventTypes = need ? (AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) : 0;
                info.notificationTimeout = need ? 30 : 1000;
                try { setServiceInfo(info); listening = need; } catch (RuntimeException ignored) { }
            }
        }
        if (need) h.postDelayed(relisten, 1000);
    }

    /** للاختبار: الأحداث شغالة توا؟ */
    public boolean listening() { return listening; }
    private long watchUntil, lastLateClick;
    static volatile int lateClosed; // للاختبارات

    /** بعد انتهاء العملية: إذا ظهرت صفحة سامسونج متأخرة نغلقها فور ظهورها. */
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (ly.emad.subat.Hand.active() && !ly.emad.subat.Hand.parked() && !busy && !UssdWin.armed()) { ly.emad.subat.Hand.event(e); return; }  // دفعة التنويم (سُبات داخل إدارة)
        if (UssdWin.armed()) UssdWin.onEvent(this);   // نافذة قوائم الشركة اللي طلبها «رصيد»
        // أثناء العملية: كل تغيّر في نافذة الإعدادات يوقظ المحرك فورًا بدل انتظار مؤقت ثابت
        if (busy && !finishing) { if (settling) kickSettle(); else if (!choosing && !scanning) kick(); return; }
        if (SystemClock.elapsedRealtime() > watchUntil) return;
        h.removeCallbacks(lateCheck);
        h.post(lateCheck);
    }

    private final Runnable lateCheck = () -> {
        if ((busy && !this.finishing) || SystemClock.elapsedRealtime() > watchUntil) return;
        long since = SystemClock.elapsedRealtime() - this.lastLateClick;
        if (since < 450) { h.removeCallbacks(this.lateCheck2); h.postDelayed(this.lateCheck2, 450 - since); return; } // صفحة تتقفل: لا نضغط زرها مرتين
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots()) if (settingsLike(r) && isSamsungSetupPage(r)) roots.add(r);
        if (roots.isEmpty()) return;
        List<AccessibilityNodeInfo> bs = wizardButtons(roots);
        if (bs.isEmpty()) return;
        coverFlash(); // صفحة سامسونج المتأخرة تتغطى بلون التطبيق لحظة إغلاقها
        lastLateClick = SystemClock.elapsedRealtime();
        click(bs.get(0));
        lateClosed++;
        h.postDelayed(this.lateCheck2, 350);
    };
    private final Runnable lateCheck2 = () -> h.post(lateCheck);

    /**
     * صفحة سامسونج المتأخرة ممكن تطلع بلا حدث يوصلنا (حدثها جا والغطاء لسه طالع): نشوفوا كل 700ms لين يخلص وقت المراقبة،
     * بس بعد عملية بداها هو (15 ثانية بالكثير)، وما نلمسوش إلا صفحة إعداد الشرائح.
     */
    private final Runnable latePollR = this::latePoll;
    private void latePoll() {
        h.removeCallbacks(latePollR);
        if (busy || SystemClock.elapsedRealtime() > watchUntil) return;
        h.post(lateCheck);
        h.postDelayed(latePollR, 700);
    }

    /** صفحة إعداد سامسونج بعد التفعيل فقط — لا نلمس أي صفحة أخرى خارج العملية. */
    private boolean isSamsungSetupPage(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> t = new ArrayList<>();
        collect(root, n -> {
            String x = txt(n);
            return x.contains("تعديل أسماء SIM") || x.contains("بطاقات SIM المفضلة") || x.contains("Edit SIM names")
                    || x.contains("Preferred SIM");
        }, t, 0);
        return !t.isEmpty();
    }
    @Override public void onInterrupt() { }
    @Override public boolean onUnbind(Intent i) { self = null; ly.emad.subat.Hand.detach(); watch().stop(); return false; }
    @Override public void onDestroy() { self = null; ly.emad.subat.Hand.detach(); watch().stop(); super.onDestroy(); }

    static int bgMode(Context c) { return c.getSharedPreferences("roam", Context.MODE_PRIVATE).getInt("bgmode", LockView.DISP_SNAPSHOT); }
    static void setBgMode(Context c, int m) { c.getSharedPreferences("roam", Context.MODE_PRIVATE).edit().putInt("bgmode", m).apply(); }

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null) return false;
        String me = new ComponentName(c, GuardService.class).flattenToString();
        String shortMe = new ComponentName(c, GuardService.class).flattenToShortString();
        for (String x : s.split(":")) if (x.equalsIgnoreCase(me) || x.equalsIgnoreCase(shortMe)) return true;
        return false;
    }

    boolean busy() { return busy; }

    void run(String name, int operation, Class<?> backTo) { run(name, operation, backTo, false); }

    void run(String name, int operation, Class<?> backTo, boolean preOpened) {
        h.post(() -> {
            if (ly.emad.idara.Coexist.redirectLines(this)) return;
            if (holdForHand(() -> run(name, operation, backTo, preOpened))) return;
            if (busy || name == null) return;
            Lines.Line l = Lines.find(this, name);
            if (operation == TOGGLE && l != null) op = l.on() ? LOCK : UNLOCK; else op = operation;
            if (op == TOGGLE) op = LOCK;
            h.removeCallbacksAndMessages(null); // لا تتداخل مؤقتات عملية سابقة مع هذه
            pinning = false; pinQ.clear();
            intentIdx = 0; reopened = false; trail.clear(); choosing = false; maxDone = false; pendingChoices = null;
            busy = true; listen(); scanning = false; selecting = false; target = name; back = backTo;
            toggled = entered = desiredSet = false; scrolls = 0; confirms = 0; wizardClicks = 0; lostAt = 0; lastSysCheck = 0; sysBefore = null; settled = false; settling = false; finishing = false; lastClickAt = 0; lastScrollAt = 0; lastWasSwipe = false; listEnd = false; clickedNav.clear(); sawSimPage = false; navClicks = 0; dismissClicks = 0; sawSimPage = false; navClicks = 0; dismissClicks = 0; lastSig = null;
            start = SystemClock.elapsedRealtime();
            Ui.buzz(this, false);
            if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            showOverlay(op == LOCK ? LockView.LOCK : LockView.UNLOCK, name);
            ov.setStep("فتح إعدادات الشرائح", 1);
            if (preOpened) { openedAt = SystemClock.elapsedRealtime(); intentIdx = 1; tr("settings pre-opened by activity"); }
            else openSettings();
            again(preOpened ? 160 : 140);
        });
    }

    /** قراءة كل البطاقات من صفحة الشرائح في الإعدادات. */
    void scan(Class<?> backTo) {
        h.post(() -> {
            if (ly.emad.idara.Coexist.redirectLines(this)) return;
            if (holdForHand(() -> scan(backTo))) return;
            if (busy) return;
            pinning = false; pinQ.clear();
            h.removeCallbacksAndMessages(null);
            intentIdx = 0; reopened = false; trail.clear();
            busy = true; listen(); scanning = true; selecting = false; back = backTo; target = null;
            toggled = entered = desiredSet = false; scrolls = 0; confirms = 0; wizardClicks = 0; lostAt = 0; lastSysCheck = 0; sysBefore = null; settled = false; settling = false; finishing = false; lastClickAt = 0; lastScrollAt = 0; lastWasSwipe = false; listEnd = false; clickedNav.clear(); sawSimPage = false; navClicks = 0; dismissClicks = 0;
            found.clear(); section = -1; stillPages = 0; lastSig = null;
            start = SystemClock.elapsedRealtime();
            Ui.buzz(this, false);
            showOverlay(LockView.SCAN, "بطاقاتي");
            ov.setStep("فتح إعدادات الشرائح", 1);
            openSettings();
            again(220);
        });
    }

    /** اختيار خط البيانات (SET_DATA) أو نوع التغطية (SET_NET) لخط معيّن. */
    void select(String name, int operation, String arg, Class<?> backTo, boolean preOpened) {
        h.post(() -> {
            if (ly.emad.idara.Coexist.redirectLines(this)) return;
            if (holdForHand(() -> select(name, operation, arg, backTo, preOpened))) return;
            if (busy || name == null) return;
            pinning = false; pinQ.clear();
            op = operation; netArg = arg;
            h.removeCallbacksAndMessages(null);
            intentIdx = 0; reopened = false; trail.clear();
            busy = true; listen(); scanning = false; selecting = true; target = name; back = backTo;
            entered = false; selPicked = false; selNav = 0; clickedNav.clear(); dismissClicks = 0;
            scrolls = 0; lastSig = null; toggled = false; desiredSet = false; lostAt = 0; confirms = 0;
            finishing = false; settling = false; settled = false; lastClickAt = 0; lastScrollAt = 0; lastWasSwipe = false; listEnd = false;
            start = SystemClock.elapsedRealtime();
            Ui.buzz(this, false);
            if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            showOverlay(LockView.UNLOCK, name);
            ov.setTitle(op == SET_DATA ? "جارٍ ضبط خط البيانات" : isMode(arg) ? "جارٍ ضبط نوع الشبكة" : "جارٍ ضبط شبكة 2G");
            ov.setStep(op == SET_DATA ? "فتح إعدادات البيانات" : "فتح إعدادات الشبكة", 1);
            if (preOpened) { openedAt = SystemClock.elapsedRealtime(); intentIdx = 1; tr("settings pre-opened by activity"); }
            else openSettings();
            again(preOpened ? 160 : 140);
        });
    }

    private int display;

    private void showOverlay(int mode, String name) {
        removeOverlay();
        // خلفية معتمة دائمًا (بطاقة تقدّم صغيرة فوق خلفية التطبيق) — لا تظهر صفحة الإعدادات أبدًا، وبلا لقطة شاشة
        display = scanning ? LockView.DISP_FULL : LockView.DISP_SNAPSHOT;
        ov = new LockView(this, mode, name);
        ov.setDisplay(display, null);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        olp = lp;
        try { getSystemService(WindowManager.class).addView(ov, lp); } catch (RuntimeException e) { ov = null; }
    }

    /** يلتقط صورة للشاشة الحالية ويضعها خلف المؤشر الصغير (الوضع الخفيّ). */
    private void grabScreenshot() {
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    try {
                        android.graphics.Bitmap bm = android.graphics.Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                        if (bm != null && ov != null) ov.setDisplay(LockView.DISP_SNAPSHOT, bm.copy(android.graphics.Bitmap.Config.ARGB_8888, false));
                        if (bm != null) bm.recycle();
                        try { r.getHardwareBuffer().close(); } catch (Throwable ignored) { }
                    } catch (Throwable ignored) { }
                }
                @Override public void onFailure(int e) { tr("screenshot failed " + e); }
            });
        } catch (Throwable t) { tr("screenshot ex " + t); }
    }

    private WindowManager.LayoutParams olp;

    private void touchable(boolean on) {
        if (ov == null || olp == null) return;
        if (on) olp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else olp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { getSystemService(WindowManager.class).updateViewLayout(ov, olp); } catch (RuntimeException ignored) { }
    }

    // ===== حد الخطين المفعّلين =====

    private boolean choosing, maxDone;
    static volatile int asks; // للاختبارات
    static volatile List<String> pendingChoices; // للاختبارات

    private static String offName(AccessibilityNodeInfo b) {
        String t = txt(b);
        for (String pre : new String[]{"إيقاف تشغيل ", "إيقاف ", "Turn off ", "Disable "})
            if (t.startsWith(pre) && t.length() > pre.length()) return t.substring(pre.length()).trim();
        return null;
    }

    private List<AccessibilityNodeInfo> offButtons(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> bs = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            CharSequence c = n.getClassName();
            return c != null && c.toString().contains("Button") && n.isClickable() && offName(n) != null && !same(offName(n), target);
        }, bs, 0);
        return bs;
    }

    /** يغلق نافذة «هل تريد تحديث بطاقات SIM؟» بالضغط على «ليس الآن» دون تحديث (تجنّبًا لقطع الاتصال). */
    private boolean dismissUpdateDialog(List<AccessibilityNodeInfo> roots) {
        if (dismissClicks >= 3) return false;
        boolean present = false;
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> !txt(n).isEmpty(), texts, 0);
        for (AccessibilityNodeInfo n : texts) {
            String x = txt(n);
            for (String k : DISMISS_TITLES) if (x.contains(k)) { present = true; break; }
            if (present) break;
        }
        if (!present) return false;
        List<AccessibilityNodeInfo> bs = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            CharSequence c = n.getClassName();
            return c != null && c.toString().contains("Button") && n.isClickable();
        }, bs, 0);
        for (String k : DISMISS_BTNS)
            for (AccessibilityNodeInfo b : bs) if (txt(b).equalsIgnoreCase(k)) {
                dismissClicks++;
                tr("dismiss update-dialog -> " + k);
                click(b);
                return true;
            }
        return false;
    }

    private static final String[] WIZARD = {"التالي", "تم", "إنهاء", "Next", "Done", "Finish"};

    /** صفحات سامسونج بعد تفعيل خط (تعديل الأسماء، الخط المفضّل): نضغط «التالي»/«تم» دون تغيير أي شيء. */
    private boolean wizardNext(List<AccessibilityNodeInfo> roots) {
        if (wizardClicks >= 6) return false;
        List<AccessibilityNodeInfo> bs = wizardButtons(roots);
        if (bs.isEmpty()) return false;
        wizardClicks++;
        tr("wizard " + txt(bs.get(0)));
        ov.setStep("إنهاء صفحات سامسونج", 3);
        click(bs.get(0));
        again(300);
        return true;
    }

    private List<AccessibilityNodeInfo> wizardButtons(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> bs = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            CharSequence c = n.getClassName();
            if (c == null || !c.toString().contains("Button") || !n.isClickable() || !n.isEnabled()) return false;
            String t = txt(n);
            for (String w : WIZARD) if (t.equalsIgnoreCase(w)) return true;
            return false;
        }, bs, 0);
        return bs;
    }

    /** النظام نفسه يؤكد أن الخط صار بالحالة المطلوبة. */
    private boolean systemConfirms() {
        long now = SystemClock.elapsedRealtime();
        // نعتمد على النظام فقط إذا كان يرى الخط بحالته السابقة قبل الضغط، حتى لا ننجح خطأً
        if (sysBefore == null || sysBefore == (op != LOCK)) return false;
        if (now - toggledAt < 500 || now - lastSysCheck < 400) return false;
        lastSysCheck = now;
        Boolean a = Lines.activeNow(this, target);
        if (a == null || a != (op != LOCK)) return false;
        tr("system confirms " + (a ? "active" : "inactive"));
        Lines.setOn(this, target, a);
        finish(true, op == LOCK ? "تم قفل الخط" : "تم تفعيل الخط", target);
        return true;
    }

    /** يتعامل مع رسالة «الحد الأقصى لعدد بطاقات SIM النشطة». يرجع true إذا تولّى هذه الخطوة. */
    private boolean handleMaxSims(List<AccessibilityNodeInfo> roots) {
        if (op != UNLOCK) return false;
        List<AccessibilityNodeInfo> offs = offButtons(roots);
        if (offs.isEmpty()) return false;
        if (maxDone) {
            // سامسونج تُبقي الرسالة ظاهرة لحظات أثناء التبديل: لا نسأل مرة ثانية، ننتظر فقط
            if (systemConfirms()) return true;
            again(250);
            return true;
        }
        List<String> names = new ArrayList<>();
        for (AccessibilityNodeInfo b : offs) names.add(canonical(offName(b)));
        tr("ask which to turn off " + names);
        asks++;
        choosing = true;
        pendingChoices = names;
        Ui.buzz(this, true);
        touchable(true);
        ov.choose(target, names, (pick, remember) -> h.post(() -> onChoice(pick, remember)));
        // لا تبقى الشاشة مغطاة إذا لم يختر المستخدم
        h.postDelayed(() -> { if (choosing) onChoice(null, false); }, 25000);
        watchWhileChoosing();
        return true;
    }

    /** أثناء انتظار الاختيار: إذا صار الخط مفعّلًا فعلًا (حسب النظام) نغلق السؤال وننجح. */
    private void watchWhileChoosing() {
        h.postDelayed(() -> {
            if (!choosing) return;
            if (Boolean.FALSE.equals(sysBefore) && Boolean.TRUE.equals(Lines.activeNow(this, target))) {
                tr("system shows active while asking");
                choosing = false; pendingChoices = null;
                ov.cancelChoice();
                touchable(false);
                Lines.setOn(this, target, true);
                finish(true, "تم تفعيل الخط", target);
                return;
            }
            watchWhileChoosing();
        }, 500);
    }

    /** يرجع اسم الخط كما هو محفوظ عندنا (بغض النظر عن حالة الأحرف في الزر). */
    private String canonical(String n) {
        for (String k : Lines.knownNames(this)) if (same(k, n)) return k;
        return n;
    }

    void onChoice(String pick, boolean remember) {
        if (!choosing) return;
        choosing = false;
        pendingChoices = null;
        touchable(false);
        start = SystemClock.elapsedRealtime();
        List<AccessibilityNodeInfo> roots = settingsRoots(roots());
        tr("choice " + pick + (remember ? " (remember)" : ""));
        maxDone = true;
        if (pick == null) {
            Boolean now = Lines.activeNow(this, target);
            if (Boolean.TRUE.equals(now) && Boolean.FALSE.equals(sysBefore)) {
                Lines.setOn(this, target, true);
                finish(true, "تم تفعيل الخط", target);
                return;
            }
            List<AccessibilityNodeInfo> bs = new ArrayList<>();
            for (AccessibilityNodeInfo r : roots) collect(r, n -> {
                String t = txt(n);
                return n.isClickable() && (t.equals("إلغاء") || t.equalsIgnoreCase("Cancel"));
            }, bs, 0);
            if (!bs.isEmpty()) click(bs.get(0));
            finish(false, "أُلغيت العملية", "لم يتغيّر أي خط");
            return;
        }
        for (AccessibilityNodeInfo b : offButtons(roots))
            if (same(offName(b), pick)) { ov.setStep("إيقاف " + pick, 3); click(b); break; }
        again(300);
    }

    private void removeOverlay() {
        if (ov == null) return;
        try { getSystemService(WindowManager.class).removeView(ov); } catch (RuntimeException ignored) { }
        ov = null;
    }

    private int intentIdx;
    private boolean reopened;
    private long openedAt;

    /** قائمة صفحات الإعدادات الحقيقية (للتشغيل من نشاط في المقدمة — يتجاوز حظر أندرويد للتشغيل من الخلفية). */
    static Intent[] realCandidates() { return realCandidates(LOCK); }

    static Intent[] realCandidates(int op) {
        List<Intent> l = new ArrayList<>();
        if (op == SET_NET) {
            if (Build.MANUFACTURER.equalsIgnoreCase("samsung"))
                l.add(new Intent().setClassName("com.samsung.android.app.telephonyui",
                        "com.samsung.android.app.telephonyui.netsettings.ui.NetworkSettingsActivity"));
            l.add(new Intent("android.settings.NETWORK_OPERATOR_SETTINGS"));
            l.add(new Intent().setClassName("com.android.settings", "com.android.settings.Settings$MobileNetworkListActivity"));
            l.add(new Intent().setClassName("com.android.settings", "com.android.settings.Settings$MobileNetworkActivity"));
            l.add(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            l.add(new Intent(Settings.ACTION_SETTINGS));
            return l.toArray(new Intent[0]);
        }
        if (Build.MANUFACTURER.equalsIgnoreCase("samsung"))
            l.add(new Intent().setClassName("com.samsung.android.app.telephonyui",
                    "com.samsung.android.app.telephonyui.netsettings.ui.simcardmanager.SimCardMgrActivity"));
        l.add(new Intent("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"));
        l.add(new Intent().setClassName("com.android.settings", "com.android.settings.Settings$SimSettingsActivity"));
        l.add(new Intent().setClassName("com.android.settings", "com.android.settings.Settings$MobileNetworkListActivity"));
        l.add(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        l.add(new Intent(Settings.ACTION_SETTINGS));
        return l.toArray(new Intent[0]);
    }

    /** يفتح صفحة الشرائح من سياق نشاط (المقدمة) — هذا ما يسمح به أندرويد 14+، بخلاف التشغيل من الخدمة. */
    public static boolean openSettingsFrom(Context a) { return openSettingsFrom(a, LOCK); }

    public static boolean openSettingsFrom(Context a, int op) {
        // «إدارة»: الخطوط يخدمها حارس القديم: ما نفتحوش الإعدادات من هني
        if (ly.emad.idara.Coexist.linesByOld(a)) return false;
        Intent[] cands = settingsOverrideList != null ? settingsOverrideList
                : settingsOverride != null ? new Intent[]{settingsOverride} : realCandidates(op);
        for (Intent base : cands) {
            try {
                Intent i = new Intent(base).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                a.startActivity(i);
                return true;
            } catch (RuntimeException ignored) { }
        }
        return false;
    }

    private Intent[] candidates() {
        if (pinning && netOverride != null) return new Intent[]{netOverride};
        if (settingsOverrideList != null) return settingsOverrideList;
        if (settingsOverride != null) return new Intent[]{settingsOverride};
        return realCandidates(selecting && op == SET_NET ? SET_NET : LOCK);
    }

    /** يفتح أول صفحة تنجح من القائمة، ويكمل من التالية إذا أُغلقت الصفحة أو لم تظهر. */
    private boolean openSettings() {
        Intent[] tries = candidates();
        while (intentIdx < tries.length) {
            Intent i = new Intent(tries[intentIdx++]);
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(i);
                openedAt = SystemClock.elapsedRealtime();
                tr("open " + (i.getComponent() != null ? i.getComponent().flattenToShortString() : i.getAction()));
                return true;
            } catch (RuntimeException e) { tr("open failed " + e.getClass().getSimpleName()); }
        }
        return false;
    }

    /** هل الصفحة الظاهرة من الإعدادات؟ لا نلمس الشاشة الرئيسية أو أي تطبيق آخر أبدًا. */
    private boolean settingsLike(AccessibilityNodeInfo r) {
        CharSequence pc = r.getPackageName();
        String p = pc == null ? "" : pc.toString().toLowerCase(Locale.ROOT);
        if (includeOwn && p.equals(getPackageName())) return true;
        return p.contains("settings") || p.contains("telephony") || p.contains("phone") || p.contains("sim");
    }

    /** يتأكد أن صفحة إعدادات ظاهرة؛ وإلا يجرب الصفحة التالية. يرجع الصفحات الصالحة فقط. */
    private List<AccessibilityNodeInfo> settingsRoots(List<AccessibilityNodeInfo> all) {
        List<AccessibilityNodeInfo> ok = new ArrayList<>();
        for (AccessibilityNodeInfo r : all) if (settingsLike(r)) ok.add(r);
        if (ok.isEmpty() && SystemClock.elapsedRealtime() - openedAt > 2200) {
            tr("no settings window (" + pkgs(all) + ") -> next page");
            if (!openSettings()) {
                // الصفحة اللي فتحناها تسكّرت قبل ما تبان (رجوع من تطبيق ثاني، ولا أندرويد أجّل فتحها): نفتحوها مرة ثانية من الأول
                if (!reopened) { reopened = true; intentIdx = 0; tr("reopen first page"); openSettings(); }
                else tr("no more pages");
            }
        }
        return ok;
    }

    /** للتشخيص: عنوان النافذة النشطة ونوعها. */
    private String topTitle() {
        StringBuilder sb = new StringBuilder();
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows())
                sb.append(w.getType()).append(':').append(w.getTitle()).append(w.isActive() ? "*" : "").append(' ');
        } catch (Throwable ignore) { }
        return sb.toString();
    }

    private static String pkgs(List<AccessibilityNodeInfo> all) {
        StringBuilder sb = new StringBuilder();
        for (AccessibilityNodeInfo r : all) sb.append(r.getPackageName()).append(' ');
        return sb.toString().trim();
    }

    private final Runnable tickR = this::tick;
    private long lastClickAt;
    static final long GAP = 140; // أقل فاصل بعد ضغطة قبل القرار التالي (يمنع الضغط المزدوج)

    /** المؤقت الاحتياطي فقط — الأحداث توقظ المحرك أسرع. */
    private void again(long ms) { schedule(Math.max(ms, gapLeft())); }

    private long nextTickAt;
    private void schedule(long ms) {
        h.removeCallbacks(tickR);
        nextTickAt = SystemClock.elapsedRealtime() + ms;
        h.postDelayed(tickR, ms);
    }

    /** حدث من النافذة: نفّذ الخطوة التالية بعد لحظة قصيرة. لا نؤخر خطوة مجدولة أقرب (سيل الأحداث لا يجمّد المحرك). */
    private void kick() {
        long ms = Math.max(35, gapLeft()), now = SystemClock.elapsedRealtime();
        if (nextTickAt > now && nextTickAt <= now + ms) return;
        schedule(ms);
    }

    private long gapLeft() { return Math.max(0, lastClickAt + GAP - SystemClock.elapsedRealtime()); }

    private void tick() {
        if (finishing || settling) return;
        if (!busy || ov == null) { busy = false; return; }
        if (scanning) { scanTick(); return; }
        if (selecting) { selectTick(); return; }
        long t = SystemClock.elapsedRealtime() - start;
        if (t > timeoutMs) { finish(false, "تعذّر إكمال العملية", "لم أصل لمفتاح «" + target + "» في الإعدادات"); return; }
        if (Build.VERSION.SDK_INT >= 33) clearCache();
        List<AccessibilityNodeInfo> roots = settingsRoots(roots());
        if (roots.isEmpty()) { again(200); return; }

        if (choosing) return;
        if (dismissUpdateDialog(roots)) { again(250); return; }
        if (toggled && handleMaxSims(roots)) return;
        if (toggled && wizardNext(roots)) return;
        if (toggled && systemConfirms()) return;
        if (toggled) {
            AccessibilityNodeInfo b = confirms < 2 ? findButton(roots) : null;
            if (b != null) { confirms++; ov.setStep("تأكيد العملية", 3); click(b); again(250); return; }
        }

        AccessibilityNodeInfo sw = targetSwitch(roots);
        if (sw == null && entered) sw = pageSwitch(roots);
        if (sw != null) {
            lostAt = 0;
            boolean on = sw.isChecked();
            if (!desiredSet) { desired = op != LOCK; desiredSet = true; }
            if (on == desired) {
                Lines.setOn(this, target, desired);
                if (toggled) finish(true, op == LOCK ? "تم قفل الخط" : "تم تفعيل الخط", target);
                else finish(true, op == LOCK ? "الخط موقوف أصلًا" : "الخط مفعّل أصلًا", target);
                return;
            }
            if (!toggled) {
                tr("switch found checked=" + on + " class=" + sw.getClassName());
                ov.setStep(desired ? "تشغيل المفتاح" : "إيقاف المفتاح", 3);
                sysBefore = Lines.activeNow(this, target);
                click(sw);
                toggled = true;
                toggledAt = SystemClock.elapsedRealtime();
            }
            again(180);
            return;
        }

        if (toggled) {
            // بعض الهواتف تُخفي الخط بعد قفله؛ اختفاؤه ثلاث ثوانٍ يعني أن القفل تم.
            if (op == LOCK) {
                if (lostAt == 0) lostAt = SystemClock.elapsedRealtime();
                else if (SystemClock.elapsedRealtime() - lostAt > 3000) { Lines.setOn(this, target, false); finish(true, "تم قفل الخط", target); return; }
            }
            again(180);
            return;
        }

        if (!entered) {
            AccessibilityNodeInfo row = targetRow(roots);
            if (row != null && t > 250) {
                tr("click row");
                ov.setStep("فتح صفحة الخط", 2);
                click(row); entered = true; again(300); return;
            }
            if (row == null) {
                List<Row> rows = harvest(roots);
                tr("page " + pkgs(roots) + " rows=" + rows.size() + " scrolls=" + scrolls + (trace ? " all=" + pkgs(roots()) + " top=" + topTitle() : ""));
                boolean sim = !rows.isEmpty() && simPage(rows, roots);
                if (sim) sawSimPage = true;
                if (sim) {
                    AccessibilityNodeInfo sc = scrollable(roots);
                    if (sc != null && scrolls < 8) { ov.setStep("البحث عن الخط", 2); if (scrollDown(sc, roots)) scrolls++; }
                    again(350);
                    return;
                }
                // لا ننتقل لأي قائمة إن سبق أن رأينا صفحة الشرائح، ولا نضغط أكثر من مرتين
                AccessibilityNodeInfo nav = (sawSimPage || navClicks >= 2) ? null : findNav(roots);
                if (nav != null) { navClicks++; tr("nav " + txt(nav)); ov.setStep("الوصول لإدارة الشرائح", 2); click(nav); again(500); return; }
                AccessibilityNodeInfo sc = scrollable(roots);
                if (sc != null && scrolls < 6 && t > 1500) { if (scrollDown(sc, roots)) scrolls++; }
            }
        }
        again(180);
    }

    private boolean settled, settling;
    private String setT, setS;
    private final Runnable settleR = () -> settleTick(setT, setS);
    private void kickSettle() { h.removeCallbacks(settleR); h.postDelayed(settleR, Math.max(35, gapLeft())); }
    private long settleUntil;

    /**
     * بعد نجاح القفل أو التفعيل تفتح سامسونج أحيانًا صفحة «تعديل أسماء SIM ورموزها» بعد لحظات.
     * نبقى تحت الغطاء فترة قصيرة، نغلقها بـ«التالي»/«تم» إن ظهرت، ثم نرجع.
     */
    private void settle(String title, String sub) {
        // التفعيل: صفحة سامسونج تظهر دائمًا تقريبًا، فننتظرها حتى 6 ثوانٍ وننهي فور إغلاقها
        settleUntil = SystemClock.elapsedRealtime() + (op == UNLOCK ? 6000 : 1200);
        ov.setStep("إنهاء صفحات سامسونج", 3);
        settling = true; setT = title; setS = sub;
        h.removeCallbacks(tickR);
        settleTick(title, sub);
    }

    private void settleTick(String title, String sub) {
        if (!busy || ov == null) return;
        long now = SystemClock.elapsedRealtime();
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots()) if (settingsLike(r)) roots.add(r);
        if (wizardClicks < 8) {
            List<AccessibilityNodeInfo> bs = wizardButtons(roots);
            if (!bs.isEmpty()) {
                wizardClicks++;
                tr("settle wizard " + txt(bs.get(0)));
                click(bs.get(0));
                settleUntil = now + 550; // بعد آخر ضغطة: نكمل فقط إذا ظهرت صفحة تالية
                h.removeCallbacks(settleR); h.postDelayed(settleR, 260);
                return;
            }
        }
        if (now >= settleUntil) { settled = true; settling = false; finish(true, title, sub); return; }
        h.removeCallbacks(settleR); h.postDelayed(settleR, 150);
    }

    private View cover;
    private final Runnable uncover = () -> {
        if (cover == null) return;
        if (this.ussdHeld) return;
        try { getSystemService(WindowManager.class).removeView(cover); } catch (RuntimeException ignored) { }
        cover = null;
    };

    /** غطاء معتم قصير فوق صفحة سامسونج المتأخرة وهي تتقفل. */
    private void coverFlash() {
        h.removeCallbacks(uncover);
        if (cover == null) {
            View v = new View(this);
            v.setBackgroundColor(0xFF0B0F1A);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    android.graphics.PixelFormat.OPAQUE);
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            try { getSystemService(WindowManager.class).addView(v, lp); cover = v; } catch (RuntimeException ignored) { }
        }
        h.postDelayed(uncover, 450);
    }

    /** غطاء معتم فوق نافذة الشركة وإدارة تقراها وتكتب فيها. */
    /** للاختبار: كم مرة طلع غطاء نافذة الشركة من جديد. */
    public static volatile int ussdCovers;
    private boolean ussdHeld;

    private void ussdShow(String text) {
        h.removeCallbacks(uncover);
        // «إدارة» 1.2: غطاء القراءة الجديد (حلقة ذهبية وأرقام تنزل)؛ لو فيه غطاء لحظي عادي، نبدّلوه
        if (cover != null && !(cover instanceof ly.emad.idara.ReadCover)) {
            try { getSystemService(WindowManager.class).removeView(cover); } catch (RuntimeException ignored) { }
            cover = null;
        }
        if (cover == null) {
            ly.emad.idara.ReadCover v = new ly.emad.idara.ReadCover(this);
            // ياخذ اللمس (زر «إيقاف»، ونافذة الشركة تحته ما تنلمسش بالغلط)؛ ما ياخذش الكيبورد
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    android.graphics.PixelFormat.OPAQUE);
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            try { getSystemService(WindowManager.class).addView(v, lp); cover = v; ussdCovers++; } catch (RuntimeException ignored) { }
        }
        if (cover instanceof ly.emad.idara.ReadCover && text != null) ((ly.emad.idara.ReadCover) cover).note(text);
        // أمان: غطاء ماسك بلا أي تحديث 3 دقايق ينشال وحده (ما يقعدش فوق الجوال)
        h.removeCallbacks(heldGuard);
        if (ussdHeld) h.postDelayed(heldGuard, 180_000);
    }

    private final Runnable heldGuard = () -> { ussdHeld = false; uncover.run(); };

    /** غطاء القراءة الحالي (للتحديث يكتب فيه الشركة والخطوة والأرقام)، أو null. */
    public ly.emad.idara.ReadCover readCover() { return cover instanceof ly.emad.idara.ReadCover ? (ly.emad.idara.ReadCover) cover : null; }

    /** غطاء معتم فوق نافذة قوائم الشركة وحارس يقراها ويكتب فيها. لو التحديث ماسكه (ussdHold) يقعد لين يخلص. */
    void ussdCover(long ms) {
        if (ussdHeld) return;
        ussdShow(readCover() == null ? "إدارة تقرأ ردّ الشركة…" : null);
        h.postDelayed(uncover, ms);
    }

    /** تحديث الخطوط: غطاء واحد من أول كود لين آخر كود، والنص يقول وين وصل. */
    public void ussdHold(String text) {
        ussdHeld = true;
        ussdShow(text);
    }

    public void ussdRelease() { ussdRelease(600); }

    /** يشيل الغطاء بعد ms (يخلّي حالة النجاح/الفشل تبان لحظة). */
    public void ussdRelease(long ms) {
        ussdHeld = false;
        h.removeCallbacks(heldGuard);
        h.removeCallbacks(uncover);
        h.postDelayed(uncover, ms);
    }

    public boolean ussdHeld() { return ussdHeld; }

    private boolean finishing; // بعد إعلان النتيجة لا تُعاد أي خطوة (كانت الأحداث توقظ المحرك فيُنهي مرة ثانية)

    // ------------------------------------------------------------------ تثبيت نوع الشبكة
    // سامسونج يرجّع نمط الشبكة لـ5G لما يتقفل خط ولا يتفعّل ولا يتبدّل خط البيانات. فبعد أي عملية من هذوم
    // نفتحوا صفحة الشبكة تحت نفس الغطاء، ونرجّعوا كل خط مثبّت لنوعه، وبعدها بس نعلنوا النتيجة.
    static volatile long PIN_MS = 9000;
    private boolean pinning, pinSel;
    private int pinOp;
    private String pinTitle, pinSub, pinTarget, pinArg;
    private final java.util.ArrayDeque<String> pinQ = new java.util.ArrayDeque<>();
    private final List<String> pinOk = new ArrayList<>(), pinBad = new ArrayList<>();

    /** يرجع true لو مازال فيه تثبيت يندار قبل ما نعلنوا النتيجة. */
    private boolean pinStep(boolean ok, String title, String sub) {
        if (!pinning) {
            boolean moved = selecting ? op == SET_DATA : toggled;       // «الخط موقوف أصلًا»: ما تبدّل شي
            if (!ok || scanning || !moved || ov == null) return false;
            pinQ.clear(); pinOk.clear(); pinBad.clear();
            pinQ.addAll(Lines.pinned(this, !selecting && op == LOCK ? target : null));
            if (pinQ.isEmpty()) return false;
            pinning = true;
            pinOp = op; pinSel = selecting; pinTitle = title; pinSub = sub; pinTarget = target; pinArg = netArg;
        } else (ok ? pinOk : pinBad).add(Lines.pin(this, target) + " على " + target);
        String next = pinQ.poll();
        if (next == null) {
            pinning = false;
            op = pinOp; selecting = pinSel; target = pinTarget; netArg = pinArg;
            finish0(true, pinTitle, pinReport(pinSub, pinOk, pinBad));
            return true;
        }
        op = SET_NET; selecting = true; target = next; netArg = "MODE_" + Lines.pin(this, next);
        intentIdx = 0; entered = false; selPicked = false; selNav = 0; scrolls = 0; confirms = 0; lastSig = null; listEnd = false;
        settling = false; toggled = false; desiredSet = false; clickedNav.clear();
        start = SystemClock.elapsedRealtime();
        ov.setStep("تثبيت " + Lines.pin(this, next) + " على " + next, 3);
        tr("pin " + netArg + " on " + next);
        openSettings();
        again(160);
        return true;
    }

    /** «MADAR · أُعيد 3G على z9» ولو ما نجحش: «تعذّرت إعادة 3G على z9». */
    static String pinReport(String sub, List<String> ok, List<String> bad) {
        StringBuilder b = new StringBuilder(sub == null ? "" : sub);
        if (!ok.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("أُعيد ").append(String.join(" و", ok));
        if (!bad.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("تعذّرت إعادة ").append(String.join(" و", bad));
        return b.toString();
    }

    /** أي مرة صفحة الشبكة قدامنا: نسجّلوا النوع الحقيقي لكل خط مكتوب فيها. */
    private void noteModes(List<AccessibilityNodeInfo> rows) {
        for (AccessibilityNodeInfo r : rows) {
            String v = rowValue(r);
            if (v == null) continue;
            for (String n : Lines.knownNames(this)) if (rowIsFor(r, n)) Lines.setReal(this, n, v);
        }
    }

    private void finish(boolean ok, String title, String sub) {
        if (finishing) return;
        if (pinStep(ok, title, sub)) return;
        finish0(ok, title, sub);
    }

    private void finish0(boolean ok, String title, String sub) {
        if (finishing) return;
        // القفل سريع: لا ننتظر صفحة سامسونج (نادرة بعد القفل، ويغلقها المراقب إن ظهرت). التفعيل فقط ينتظرها.
        // التفعيل صار يرجع فورًا مثل القفل: صفحة سامسونج المتأخرة يغلقها المراقب في الخلفية (مع غطاء لحظي)
        finishing = true;
        if (ok) watchUntil = SystemClock.elapsedRealtime() + 15000; listen();
        h.removeCallbacks(tickR);
        h.removeCallbacks(settleR);
        lastResult = (ok ? "ok:" : "fail:") + title;
        if (!ok) Diag.save(this, (scanning ? "قراءة البطاقات"
                : op == SET_DATA ? "خط البيانات " + target
                : op == SET_NET ? "نوع الشبكة " + target
                : (op == LOCK ? "قفل " : "تفعيل ") + target) + " — " + sub, roots());
        if (ov == null) { busy = false; if (ok) latePoll(); return; }
        Ui.buzz(this, true);
        Runnable end = () -> {
            removeOverlay(); busy = false;
            watchUntil = SystemClock.elapsedRealtime() + 15000; listen();
            h.post(lateCheck);
            latePoll();
            watch().sync();
            RoamWidget.refreshAll(this);
            TileService.requestListeningState(this, new ComponentName(this, RoamTile.class));
        };
        if (ok) ov.succeed(title, sub, end); else ov.fail(title, sub, end);
        h.postDelayed(() -> {
            if (back != null) {
                Intent i = new Intent(this, back);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                try { startActivity(i); } catch (RuntimeException e) { performGlobalAction(GLOBAL_ACTION_HOME); }
            } else performGlobalAction(GLOBAL_ACTION_HOME);
        }, ok ? 120 : 1200);
        // احتياط: لا يبقى الغطاء أبدًا
        h.postDelayed(() -> { if (busy) { removeOverlay(); busy = false; } }, 6000);
    }

    // ===== قراءة كل البطاقات =====

    private void scanTick() {
        long t = SystemClock.elapsedRealtime() - start;
        if (t > timeoutMs && found.isEmpty()) { finish(false, "تعذّرت القراءة", "لم أصل لصفحة الشرائح في الإعدادات"); return; }
        if (Build.VERSION.SDK_INT >= 33) clearCache();
        List<AccessibilityNodeInfo> roots = settingsRoots(roots());
        if (roots.isEmpty()) { again(200); return; }
        List<Row> rows = harvest(roots);
        if (!rows.isEmpty() && simPage(rows, roots)) {
            entered = true;
            int before = found.size();
            for (Row r : rows) {
                if (r.name.isEmpty()) continue;
                Lines.Scanned s = new Lines.Scanned();
                s.name = r.name; s.sub = r.sub; s.on = r.on; s.section = r.section;
                found.put(r.name, s);
            }
            ov.setStep("قراءة البطاقات (" + found.size() + ")", 3);
            stillPages = found.size() == before ? stillPages + 1 : 0;
            AccessibilityNodeInfo sc = scrollable(roots);
            if (sc != null && scrolls < 4 && stillPages < 2) {
                scrollDown(sc, roots);
                scrolls++;
                again(400);
                return;
            }
            Lines.mergeScan(this, new ArrayList<>(found.values()));
            finish(true, "تمت قراءة البطاقات", "وجدت " + found.size() + (found.size() > 10 ? " بطاقة" : " بطاقات"));
            return;
        }
        if (t > timeoutMs) {
            if (!found.isEmpty()) { Lines.mergeScan(this, new ArrayList<>(found.values())); finish(true, "تمت قراءة البطاقات", "وجدت " + found.size()); }
            else finish(false, "تعذّرت القراءة", "لم أصل لصفحة الشرائح في الإعدادات");
            return;
        }
        if (!entered) {
            AccessibilityNodeInfo nav = findNav(roots);
            if (nav != null) { ov.setStep("الوصول لإدارة الشرائح", 2); click(nav); again(500); return; }
            AccessibilityNodeInfo sc = scrollable(roots);
            if (sc != null && scrolls < 6 && t > 1500) { if (scrollDown(sc, roots)) scrolls++; }
        }
        again(220);
    }

    // ===== اختيار خط البيانات / نوع التغطية =====

    private void selectTick() {
        long t = SystemClock.elapsedRealtime() - start;
        if (t > (pinning ? PIN_MS : timeoutMs)) {
            finish(false, "تعذّر إكمال العملية",
                    op == SET_DATA ? "لم أتمكّن من اختيار خط البيانات" : "لم أتمكّن من ضبط نوع الشبكة لـ «" + target + "»");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) clearCache();
        List<AccessibilityNodeInfo> roots = settingsRoots(roots());
        if (roots.isEmpty()) { again(200); return; }
        if (dismissUpdateDialog(roots)) { again(250); return; }
        // بعد التفعيل سامسونج تفتح «تعديل أسماء SIM» فوق صفحة الشبكة: نكملوها أول
        if (pinning && wizardNext(roots)) return;
        if (pinning && t < 300) { again(120); return; }      // صفحة الشرائح مازالت تتقفل: ما نلمسوهاش
        if (op == SET_DATA) selectDataTick(roots, t); else selectNetTick(roots, t);
    }

    /** SET_DATA: على صفحة الشرائح، صف «بيانات الهاتف المحمول» ثم اختيار الخط من القائمة. */
    private void selectDataTick(List<AccessibilityNodeInfo> roots, long t) {
        if (entered) {
            if (!selPicked) {
                AccessibilityNodeInfo opt = chooserOption(roots, target);
                if (opt != null) { ov.setStep("اختيار " + target, 3); click(opt); selPicked = true; again(550); return; }
            } else {
                if (rowValueContains(roots, DATA_ROW, new String[]{target}) || Boolean.TRUE.equals(Lines.isDataLine(this, target))) {
                    // «باقتي»: من توا الصرف على الخط الجديد (النظام ياخذ لحظة يبدّل، فنسجّلوه بعد شوية كمان)
                    final android.content.Context app = getApplicationContext();
                    h.postDelayed(() -> BaqaStats.markNow(app), 1500);
                    finish(true, "تم تعيين خط البيانات", target); return;
                }
                AccessibilityNodeInfo b = findButton(roots);
                if (b != null) { click(b); again(400); return; }
                again(300); return;
            }
        }
        AccessibilityNodeInfo row = findRow(roots, DATA_ROW);
        if (row != null && t > 500) { ov.setStep("فتح اختيار خط البيانات", 2); click(row); entered = true; again(600); return; }
        AccessibilityNodeInfo sc = scrollable(roots);
        if (sc != null && scrolls < 6 && t > 900) { if (scrollDown(sc, roots)) scrolls++; }
        again(250);
    }

    /**
     * SET_NET: على صفحة «الشبكات المحمولة» صفٌّ «السماح بخدمة 2G (اسم الخط)» بجواره مفتاح.
     * (هواتف One UI الحديثة لا تعرض اختيار 5G/4G/3G، فقط مفتاح 2G لكل خط.)
     */
    private void selectNetTick(List<AccessibilityNodeInfo> roots, long t) {
        if (isMode(netArg)) { modeTick(roots, t); return; }
        boolean desiredOn = "2G_ON".equals(netArg);
        AccessibilityNodeInfo sw = twoGSwitch(roots, target);
        if (sw != null) {
            boolean on = sw.isChecked();
            if (!desiredSet) { desired = desiredOn; desiredSet = true; }
            if (on == desiredOn) {
                finish(true, desiredOn ? "تم تشغيل شبكة 2G" : "تم إيقاف شبكة 2G", target);
                return;
            }
            if (!toggled) {
                tr("2G switch for " + target + " checked=" + on + " -> " + desiredOn);
                ov.setStep(desiredOn ? "تشغيل 2G" : "إيقاف 2G", 3);
                click(sw); toggled = true; toggledAt = SystemClock.elapsedRealtime();
            } else {
                // ربما ظهرت نافذة تأكيد (بعض الهواتف تؤكّد إيقاف 2G)
                AccessibilityNodeInfo b = confirms < 2 ? findButton(roots) : null;
                if (b != null) { confirms++; tr("2G confirm " + txt(b)); click(b); }
            }
            again(260);
            return;
        }
        // لم يظهر بعد: قد نحتاج دخول صفحة الخط، ثم التمرير للعثور على مفتاح 2G
        if (!entered) {
            AccessibilityNodeInfo lineRow = targetRow(roots);
            if (lineRow != null && selNav < 2) { selNav++; tr("net: open line " + target); ov.setStep("فتح صفحة الخط", 2); click(lineRow); entered = true; again(600); return; }
        }
        AccessibilityNodeInfo sc = scrollable(roots);
        if (sc != null && scrolls < 8 && t > 700) { ov.setStep("البحث عن خيار 2G", 2); if (scrollDown(sc, roots)) scrolls++; }
        again(250);
    }

    // ===== نوع الشبكة المفضّل (5G / LTE / 3G) =====
    // في صفحة «شبكات الهواتف المحمولة» في سامسونج: صف وضع الشبكة، ضغطة تفتح قائمة
    // «شبكة 5G المفضلة / شبكة LTE المفضلة / 3G المفضل»، نضغط الخيار المطلوب، وتنقفل القائمة.

    // سامسونج (One UI 7/8 عربي) تسميه «نمط الشبكة (اسم الخط)» — كما في تسجيل شاشة المستخدم
    static final String[] MODE_ROW = {"نمط الشبكة", "وضع الشبكة", "نوع الشبكة", "الشبكة المفضلة", "Network mode", "Preferred network", "Network type"};

    static boolean isMode(String arg) { return arg != null && arg.startsWith("MODE_"); }

    /** MODE_5G → 5G، MODE_LTE → LTE، MODE_3G → 3G. */
    static String modeTech(String arg) { return isMode(arg) ? arg.substring(5) : null; }

    /** أول تقنية مذكورة في النص حسب موقعها: «5G/LTE/3G/2G» = 5G، «LTE/3G/2G» = LTE، «شبكة 3G المفضل» = 3G. */
    static String leadTech(String s) {
        if (s == null) return null;
        String u = s.toUpperCase(Locale.ROOT).replace("VOLTE", "").replace("VOWIFI", "");
        String[][] keys = {{"5G", "5G"}, {"LTE", "LTE"}, {"4G", "LTE"}, {"3G", "3G"}, {"WCDMA", "3G"}, {"UMTS", "3G"}, {"2G", "2G"}, {"GSM", "2G"}};
        int best = -1; String tech = null;
        for (String[] k : keys) {
            int i = u.indexOf(k[0]);
            if (i >= 0 && (best < 0 || i < best)) { best = i; tech = k[1]; }
        }
        return tech;
    }

    /** مفتاح تشغيل/إيقاف حقيقي (مش خيار في قائمة اختيار واحد، اللي يكون CheckedTextView قابل للتأشير). */
    private static boolean isToggle(AccessibilityNodeInfo n) {
        CharSequence c = n.getClassName();
        String cls = c == null ? "" : c.toString();
        if (cls.contains("CheckedTextView") || cls.contains("RadioButton")) return false;
        return isSwitch(n);
    }

    private static boolean hasSwitch(AccessibilityNodeInfo a) {
        List<AccessibilityNodeInfo> sws = new ArrayList<>();
        collect(a, GuardService::isToggle, sws, 0);
        return !sws.isEmpty();
    }

    /** صف قابل للضغط بدون مفتاح، نصّه يذكر وضع الشبكة أو ملخّصه نوع شبكة (5G/LTE/3G). */
    private List<AccessibilityNodeInfo> modeRows(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> !txt(n).isEmpty(), texts, 0);
        List<AccessibilityNodeInfo> rows = new ArrayList<>();
        for (AccessibilityNodeInfo n : texts) {
            String s = txt(n);
            if (s.length() > 48) continue;
            boolean key = false;
            for (String k : MODE_ROW) if (s.contains(k)) { key = true; break; }
            String lt = leadTech(s);
            if (!key && (lt == null || "2G".equals(lt))) continue;
            AccessibilityNodeInfo c = n;
            for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
            if (c == null || !c.isClickable() || hasSwitch(c)) continue;
            if (!key) { // ملخّص بلا عنوان: نقبله فقط إن كان صفًّا واحدًا فيه نوع شبكة واحد (مش قائمة خيارات)
                List<AccessibilityNodeInfo> inner = new ArrayList<>();
                collect(c, x -> leadTech(txt(x)) != null, inner, 0);
                if (inner.size() != 1) continue;
                // صف فيه اسم خط مش خيار في قائمة، حتى لو جنبه صفوف تشبهه (صف لكل خط)
                if (!namesAnyLine(c) && isOptionList(c)) continue;
            }
            boolean dup = false;
            for (AccessibilityNodeInfo r : rows) if (r.equals(c)) { dup = true; break; }
            if (!dup) rows.add(c);
        }
        return rows;
    }

    /** هل هذا العنصر واحد من قائمة خيارات (إخوته فيهم أنواع شبكة ثانية بلا مفاتيح)؟ */
    private static boolean isOptionList(AccessibilityNodeInfo c) {
        AccessibilityNodeInfo p = c.getParent();
        if (p == null) return false;
        int n = 0;
        for (int i = 0; i < p.getChildCount(); i++) {
            AccessibilityNodeInfo ch = p.getChild(i);
            if (ch == null || hasSwitch(ch)) continue;
            List<AccessibilityNodeInfo> t = new ArrayList<>();
            collect(ch, x -> leadTech(txt(x)) != null, t, 0);
            if (!t.isEmpty()) n++;
        }
        return n >= 2;
    }

    private static String rowText(AccessibilityNodeInfo row) {
        List<AccessibilityNodeInfo> t = new ArrayList<>();
        collect(row, x -> !txt(x).isEmpty(), t, 0);
        StringBuilder sb = new StringBuilder();
        for (AccessibilityNodeInfo x : t) sb.append(txt(x)).append(" | ");
        return sb.toString();
    }

    /** يطابق الصف بالخط: اسم الخط في نصّه، أو SIM 1/SIM 2 حسب مكان الشريحة. */
    private boolean rowIsFor(AccessibilityNodeInfo row, String line) {
        String all = rowText(row);
        if (all.contains(line)) return true;
        for (String part : all.split(" \\| ")) if (same(part, line)) return true;
        Lines.Line l = Lines.find(this, line);
        if (l != null && l.slot >= 0) {
            String sim = "SIM " + (l.slot + 1);
            if (all.contains(sim) || all.contains("SIM" + (l.slot + 1)) || all.contains("شريحة " + (l.slot + 1))) return true;
        }
        return false;
    }

    private boolean namesAnyLine(AccessibilityNodeInfo row) {
        String all = rowText(row);
        if (all.matches(".*SIM ?[12].*")) return true;
        for (String n : Lines.knownNames(this)) if (!n.isEmpty() && all.contains(n)) return true;
        return false;
    }

    /** الخيارات المفتوحة الآن: عناصر قابلة للضغط خارج صف الوضع، كل واحد فيه نوع شبكة. */
    private Map<String, AccessibilityNodeInfo> openOptions(List<AccessibilityNodeInfo> roots, List<AccessibilityNodeInfo> rows) {
        Map<String, AccessibilityNodeInfo> out = new java.util.LinkedHashMap<>();
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> leadTech(txt(n)) != null && txt(n).length() <= 40, texts, 0);
        for (AccessibilityNodeInfo n : texts) {
            AccessibilityNodeInfo c = n;
            for (int up = 0; up < 4 && c != null && !c.isClickable(); up++) c = c.getParent();
            if (c == null || !c.isClickable() || hasSwitch(c)) continue;
            boolean inRow = false;
            for (AccessibilityNodeInfo row : rows) if (c.equals(row) || isInside(c, row)) { inRow = true; break; }
            if (inRow) continue;
            boolean key = false;
            for (String k : MODE_ROW) if (txt(n).contains(k)) { key = true; break; }
            if (key) continue;
            String lt = leadTech(txt(n));
            if (!out.containsKey(lt)) out.put(lt, c);
        }
        return out;
    }

    private static boolean isInside(AccessibilityNodeInfo n, AccessibilityNodeInfo anc) {
        AccessibilityNodeInfo a = n;
        for (int up = 0; up < 8 && a != null; up++) { if (a.equals(anc)) return true; a = a.getParent(); }
        return false;
    }

    /** ملخّص الصف (القيمة الحالية) إن كان ظاهرًا. */
    private static String rowValue(AccessibilityNodeInfo row) {
        List<AccessibilityNodeInfo> t = new ArrayList<>();
        collect(row, x -> leadTech(txt(x)) != null, t, 0);
        for (AccessibilityNodeInfo x : t) {
            boolean key = false;
            for (String k : MODE_ROW) if (txt(x).contains(k)) { key = true; break; }
            if (!key) return leadTech(txt(x));
        }
        return null;
    }

    private boolean modeRowGeneric; // الصف ما فيهوش اسم الخط (صفّ عام في الصفحة)
    private long modePickedAt;

    private void modeTick(List<AccessibilityNodeInfo> roots, long t) {
        String want = modeTech(netArg);
        List<AccessibilityNodeInfo> rows = modeRows(roots);
        noteModes(rows);
        AccessibilityNodeInfo row = null;
        for (AccessibilityNodeInfo r : rows) if (rowIsFor(r, target)) { row = r; modeRowGeneric = false; break; }
        if (row == null) {
            List<AccessibilityNodeInfo> generic = new ArrayList<>();
            for (AccessibilityNodeInfo r : rows) if (!namesAnyLine(r)) generic.add(r);
            if (generic.size() == 1 && rows.size() == 1) { row = generic.get(0); modeRowGeneric = true; }
        }
        if (selPicked) {
            Map<String, AccessibilityNodeInfo> opts = openOptions(roots, rows);
            boolean listOpen = opts.size() >= 2;
            String val = row != null ? rowValue(row) : null;
            if (!listOpen && (want.equals(val) || (val == null && SystemClock.elapsedRealtime() - modePickedAt > 250))) {
                okMode(want);
                return;
            }
            if (!listOpen && val != null && !want.equals(val) && SystemClock.elapsedRealtime() - modePickedAt > 1500) {
                finish(false, "لم يتغيّر نوع الشبكة", "الصفحة ما زالت تعرض " + val);
                return;
            }
            AccessibilityNodeInfo b = confirms < 2 ? findButton(roots) : null;
            if (b != null) { confirms++; tr("mode confirm " + txt(b)); click(b); }
            again(80);
            return;
        }
        if (entered) { // القائمة مفتوحة؟
            Map<String, AccessibilityNodeInfo> opts = openOptions(roots, rows);
            if (opts.size() >= 2) {
                AccessibilityNodeInfo o = opts.get(want);
                if (o == null) {
                    tr("mode options " + opts.keySet() + " lack " + want);
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    finish(false, "النوع " + want + " غير موجود", "الخيارات في الصفحة: " + String.join("، ", opts.keySet()));
                    return;
                }
                tr("mode pick " + want + " from " + opts.keySet());
                ov.setStep("اختيار " + want, 3);
                click(o); selPicked = true; modePickedAt = SystemClock.elapsedRealtime();
                again(70);
                return;
            }
            if (SystemClock.elapsedRealtime() - lastClickAt < 1500) { again(60); return; }
            entered = false; // القائمة ما فتحتش: نعاود الضغط على الصف
        }
        if (row != null) {
            String val = rowValue(row);
            if (want.equals(val) && !entered) { tr("mode already " + val); okMode(want); return; }
            tr("mode row: " + rowText(row) + (modeRowGeneric ? " (generic)" : ""));
            ov.setStep("فتح قائمة نوع الشبكة", 2);
            click(row); entered = true;
            again(80);
            return;
        }
        // الصفحة الصحيحة ظاهرة (فيها صفوف نمط الشبكة لخطوط ثانية) والخط مش فيها: سامسونج تعرضه للخطوط المفعّلة بس
        // الخط تفعّل توا: صفّه ياخذ ثواني لين يطلع في الصفحة
        if (!rows.isEmpty() && (pinning ? t > PIN_MS - 1500 : listEnd || scrolls >= 3 || t > 4000)) {
            finish(false, "«" + target + "» غير موجود في صفحة الشبكة", "تعرض سامسونج نمط الشبكة للخطوط المفعّلة فقط. فعّل الخط ثم أعد المحاولة");
            return;
        }
        // وصلنا آخر الصفحة وما فيش نمط الشبكة أصلًا
        if (rows.isEmpty() && (listEnd || scrolls >= 6) && t > 2500) {
            finish(false, "لم يُعثر على «نمط الشبكة»", "الصفحة لا تحتوي على اختيار نوع الشبكة لهذا الخط");
            return;
        }
        if (t > 12000) {
            finish(false, "لم يُعثر على «نمط الشبكة»", "لم أتمكّن من ضبط نوع الشبكة لـ «" + target + "»");
            return;
        }
        AccessibilityNodeInfo lineRow = targetRow(roots);
        if (lineRow != null && selNav < 2 && !hasSwitch(lineRow) && !(pinning && (t < 1500 || !rows.isEmpty()))) { selNav++; tr("mode: open line " + target); ov.setStep("فتح صفحة الخط", 2); click(lineRow); again(600); return; }
        AccessibilityNodeInfo sc = scrollable(roots);
        if (sc != null && scrolls < 8 && t > 500) { ov.setStep("البحث عن نوع الشبكة", 2); if (scrollDown(sc, roots)) scrolls++; }
        again(220);
    }

    private void okMode(String want) {
        Lines.setNetMode(this, target, want);
        Lines.setReal(this, target, want);
        NetWatch.settled(this, target);
        finish(true, "تم: " + want + " المفضّلة", modeRowGeneric ? target + " · من صف الصفحة العام" : target);
    }

    /** مفتاح «السماح بخدمة 2G» الخاص بخط معيّن (صفّه يحوي «2G» واسم الخط معًا). */
    private AccessibilityNodeInfo twoGSwitch(List<AccessibilityNodeInfo> roots, String line) {
        List<AccessibilityNodeInfo> sws = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, GuardService::isSwitch, sws, 0);
        for (AccessibilityNodeInfo sw : sws) {
            AccessibilityNodeInfo a = sw;
            for (int up = 0; up < 4 && a != null; up++) {
                AccessibilityNodeInfo pa = a.getParent();
                if (pa == null || pa.isScrollable()) break;
                a = pa;
                List<AccessibilityNodeInfo> tx = new ArrayList<>();
                collect(a, n -> !txt(n).isEmpty(), tx, 0);
                List<AccessibilityNodeInfo> inner = new ArrayList<>();
                collect(a, GuardService::isSwitch, inner, 0);
                if (inner.size() > 1) break; // صعدنا فوق أكثر من مفتاح
                boolean has2g = false, hasLine = false;
                for (AccessibilityNodeInfo n : tx) {
                    String s = txt(n);
                    if (s.contains("2G")) has2g = true;
                    if (s.contains(line) || same(s, line)) hasLine = true;
                }
                if (has2g && hasLine) return sw;
            }
        }
        return null;
    }

    /** صف قابل للضغط يحتوي نصّه إحدى الكلمات (دون قائمة التجنّب — الكلمات محدّدة بما يكفي). */
    private AccessibilityNodeInfo findRow(List<AccessibilityNodeInfo> roots, String[] keys) {
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> !txt(n).isEmpty(), texts, 0);
        for (String k : keys)
            for (AccessibilityNodeInfo n : texts) {
                String s = txt(n);
                if (s.length() > 44 || !s.contains(k)) continue;
                AccessibilityNodeInfo c = n;
                for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
                if (c != null && c.isClickable()) return c;
            }
        return null;
    }

    /** خيار الخط في قائمة اختيار خط البيانات (نص يطابق اسم الخط داخل عنصر قابل للضغط). */
    private AccessibilityNodeInfo chooserOption(List<AccessibilityNodeInfo> roots, String name) {
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> same(txt(n), name), texts, 0);
        for (AccessibilityNodeInfo n : texts) {
            AccessibilityNodeInfo c = n;
            for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
            if (c != null && c.isClickable()) return c;
        }
        return null;
    }

    /** هل يعرض صفُّ المفتاح (data) القيمة المطلوبة كعنوان فرعي بجواره؟ */
    private boolean rowValueContains(List<AccessibilityNodeInfo> roots, String[] rowKeys, String[] wanted) {
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> !txt(n).isEmpty(), texts, 0);
        for (String rk : rowKeys)
            for (AccessibilityNodeInfo n : texts) {
                if (!txt(n).contains(rk)) continue;
                AccessibilityNodeInfo a = n;
                for (int up = 0; up < 4 && a != null; up++) {
                    AccessibilityNodeInfo pa = a.getParent();
                    if (pa == null || pa.isScrollable()) break;
                    a = pa;
                    List<AccessibilityNodeInfo> sub = new ArrayList<>();
                    collect(a, x -> !txt(x).isEmpty(), sub, 0);
                    for (AccessibilityNodeInfo x : sub) {
                        String s = txt(x);
                        for (String w : wanted) if (same(s, w) || (s.length() <= 40 && s.contains(w))) return true;
                    }
                }
            }
        return false;
    }

    private static final class Row { String name = "", sub = ""; boolean on; int top, section = -1; }

    /** صفوف الصفحة التي بجانبها مفتاح، مع القسم (فعلية / eSIM) حسب العنوان الذي فوقها. */
    private List<Row> harvest(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> sws = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, GuardService::isSwitch, sws, 0);
        List<Row> rows = new ArrayList<>();
        for (AccessibilityNodeInfo sw : sws) {
            AccessibilityNodeInfo a = sw;
            List<AccessibilityNodeInfo> texts = null;
            for (int up = 0; up < 4; up++) {
                AccessibilityNodeInfo pa = a.getParent();
                if (pa == null || pa.isScrollable()) break;
                a = pa;
                List<AccessibilityNodeInfo> tx = new ArrayList<>();
                collect(a, n -> !txt(n).isEmpty() && !isSwitch(n), tx, 0);
                List<AccessibilityNodeInfo> inner = new ArrayList<>();
                collect(a, GuardService::isSwitch, inner, 0);
                if (inner.size() > 1) break;
                if (!tx.isEmpty()) texts = tx;
                if (tx.size() >= 2) break;
            }
            if (texts == null || texts.size() < 2) continue;
            Row row = new Row();
            row.name = txt(texts.get(0));
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < texts.size() && i < 3; i++) { if (sb.length() > 0) sb.append(" · "); sb.append(txt(texts.get(i))); }
            row.sub = sb.toString();
            row.on = sw.isChecked();
            Rect r = new Rect(); a.getBoundsInScreen(r); row.top = r.top;
            if (row.name.length() > 40) continue;
            rows.add(row);
        }
        // العناوين: eSIM أو SIM
        List<AccessibilityNodeInfo> heads = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            String s = txt(n);
            return s.length() < 26 && s.contains("SIM") && !n.isClickable() && !s.contains("إضافة") && !s.contains("Add")
                    && !s.contains("إدارة") && !s.contains("المفضل") && !s.contains("Preferred");
        }, heads, 0);
        List<int[]> hs = new ArrayList<>();
        for (AccessibilityNodeInfo hd : heads) {
            Rect r = new Rect(); hd.getBoundsInScreen(r);
            hs.add(new int[]{r.top, txt(hd).contains("eSIM") ? 1 : 0});
        }
        rows.sort((x, y) -> x.top - y.top);
        hs.sort((x, y) -> x[0] - y[0]);
        int hi = 0;
        for (Row row : rows) {
            while (hi < hs.size() && hs.get(hi)[0] < row.top) { section = hs.get(hi)[1]; hi++; }
            row.section = section;
        }
        return rows;
    }

    /** هل هذه صفحة الشرائح؟ يجب أن يظهر فيها اسم خط نعرفه، أو كلمة eSIM. */
    private boolean simPage(List<Row> rows, List<AccessibilityNodeInfo> roots) {
        List<String> known = Lines.knownNames(this);
        for (Row r : rows) for (String k : known) if (same(r.name, k)) return true;
        // أو عنوان قسم شرائح ظاهر في الصفحة
        List<AccessibilityNodeInfo> e = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            String s = txt(n);
            return s.length() < 30 && !n.isClickable() && (s.contains("eSIM") || s.contains("بطاقات SIM") || s.contains("SIM cards") || s.contains("شرائح SIM"));
        }, e, 0);
        return !e.isEmpty();
    }

    // ===== البحث في عناصر الإعدادات =====

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        String me = getPackageName();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && !isDialog(w)) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && (includeOwn || r.getPackageName() == null || !me.contentEquals(r.getPackageName()))) out.add(r);
            }
        } catch (RuntimeException ignored) { }
        if (out.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) out.add(r);
        }
        return out;
    }

    private static boolean isDialog(AccessibilityWindowInfo w) {
        AccessibilityNodeInfo r = w.getRoot();
        return r != null && r.getPackageName() != null && r.getPackageName().toString().contains("settings");
    }

    private interface Test { boolean ok(AccessibilityNodeInfo n); }

    private static void collect(AccessibilityNodeInfo n, Test t, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40) return;
        if (t.ok(n)) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), t, out, depth + 1);
    }

    private static String txt(AccessibilityNodeInfo n) {
        CharSequence s = n.getText();
        if (s == null || s.length() == 0) s = n.getContentDescription();
        return s == null ? "" : norm(s);
    }

    /** سامسونج تحيط الأرقام بعلامات اتجاه خفية في الواجهة العربية؛ نزيلها قبل المقارنة. */
    static String norm(CharSequence s) {
        return s.toString().replaceAll("[\u200E\u200F\u202A-\u202E\u2066-\u2069\u061C\uFEFF]", "")
                .replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    static boolean same(String a, String b) {
        if (a.equalsIgnoreCase(b)) return true;
        String da = a.replaceAll("[\\s\\-()]", ""), db = b.replaceAll("[\\s\\-()]", "");
        return da.length() >= 6 && da.matches("\\+?[0-9]+") && da.equals(db);
    }

    private static boolean isSwitch(AccessibilityNodeInfo n) {
        CharSequence c = n.getClassName();
        String cls = c == null ? "" : c.toString();
        // شاومي تعرض مفتاحها المنزلق كـ CheckBox أو CompoundButton
        return cls.contains("Switch") || cls.contains("Toggle") || cls.contains("Sliding") || cls.contains("CheckBox")
                || cls.contains("CompoundButton") || (n.isCheckable() && !cls.contains("RadioButton"));
    }

    private boolean isTargetText(AccessibilityNodeInfo n) {
        String s = txt(n);
        return !s.isEmpty() && same(s, target);
    }

    /** المفتاح في نفس صف اسم الخط. */
    private AccessibilityNodeInfo targetSwitch(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> names = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, this::isTargetText, names, 0);
        for (AccessibilityNodeInfo n : names) {
            AccessibilityNodeInfo a = n;
            for (int up = 0; up < 4 && a != null; up++) {
                AccessibilityNodeInfo parent = a.getParent();
                if (parent == null || parent.isScrollable()) break;
                a = parent;
                List<AccessibilityNodeInfo> sws = new ArrayList<>();
                collect(a, GuardService::isSwitch, sws, 0);
                if (sws.size() == 1) return sws.get(0);
                if (sws.size() > 1) break;
            }
        }
        return null;
    }

    /** صف الخط نفسه (إن لم يكن بجانبه مفتاح) لفتح صفحته. */
    private AccessibilityNodeInfo targetRow(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> names = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, this::isTargetText, names, 0);
        for (AccessibilityNodeInfo n : names) {
            AccessibilityNodeInfo a = n;
            for (int up = 0; up < 5 && a != null; up++) {
                if (a.isClickable()) return a;
                a = a.getParent();
            }
        }
        return null;
    }

    /** داخل صفحة الخط: مفتاح «استخدام الشريحة». */
    private AccessibilityNodeInfo pageSwitch(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> sws = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, GuardService::isSwitch, sws, 0);
        for (AccessibilityNodeInfo sw : sws) {
            AccessibilityNodeInfo a = sw.getParent();
            for (int up = 0; up < 3 && a != null && !a.isScrollable(); up++) {
                List<AccessibilityNodeInfo> texts = new ArrayList<>();
                collect(a, n -> !txt(n).isEmpty(), texts, 0);
                for (AccessibilityNodeInfo x : texts) {
                    String s = txt(x);
                    if (s.length() > 40) continue;
                    for (String k : USE) if (s.contains(k)) return sw;
                }
                a = a.getParent();
            }
        }
        return sws.size() == 1 ? sws.get(0) : null;
    }

    private AccessibilityNodeInfo findNav(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> texts = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> !txt(n).isEmpty(), texts, 0);
        for (String k : NAV) {
            if (clickedNav.contains(k)) continue;
            for (AccessibilityNodeInfo n : texts) {
                String s = txt(n);
                if (s.length() > 32 || !s.toLowerCase(Locale.ROOT).contains(k.toLowerCase(Locale.ROOT))) continue;
                boolean bad = false;
                for (String x : AVOID) if (s.contains(x)) { bad = true; break; }
                if (bad) continue;
                AccessibilityNodeInfo c = n;
                for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
                if (c == null || !c.isClickable()) continue; // لا نضغط أبدًا على مكان غير قابل للضغط
                clickedNav.add(k);
                return c;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo findButton(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> bs = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> {
            CharSequence c = n.getClassName();
            return c != null && c.toString().contains("Button") && !isSwitch(n) && n.isEnabled();
        }, bs, 0);
        for (String k : CONFIRM)
            for (AccessibilityNodeInfo b : bs) if (txt(b).equalsIgnoreCase(k)) return b;
        return null;
    }

    private String lastSig;

    /** تمرير للأسفل؛ إن لم تتحرك القائمة نسحبها بإصبع. */
    private long lastScrollAt;
    static final long SCROLL_GAP = 320; // حركة التمرير تاخذ وقت: لا نمرّر فوق تمرير لم يكتمل
    static final long SWIPE_GAP = 700;  // السحب بالإصبع يدوم 350ms + استقرار؛ سحبتان متداخلتان تلخبطان اللمس
    private boolean lastWasSwipe, listEnd;

    /** يرجع false إن تأجّل التمرير لأن التمرير السابق لم يكتمل بعد. */
    private boolean scrollDown(AccessibilityNodeInfo sc, List<AccessibilityNodeInfo> roots) {
        long now = SystemClock.elapsedRealtime();
        long gap = lastWasSwipe ? SWIPE_GAP : SCROLL_GAP;
        if (!scanning && now - lastScrollAt < gap) { again(gap - (now - lastScrollAt)); return false; }
        lastScrollAt = now;
        scrollDown0(sc, roots);
        return true;
    }

    private void scrollDown0(AccessibilityNodeInfo sc, List<AccessibilityNodeInfo> roots) {
        lastWasSwipe = false;
        String sig = signature(roots);
        boolean same = sig.equals(lastSig);
        lastSig = sig;
        // القائمة تعلن أنها تتمرر: لو رفضت التمرير أو ما تغيّر شيء فهذي نهايتها — لا نسحب بالإصبع
        // (السحب المتكرر في نهاية القائمة كان يقفل الصفحة أحيانًا في الاختبار)
        List<AccessibilityNodeInfo.AccessibilityAction> acts = sc.getActionList();
        boolean hasFwd = acts.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                || acts.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (!same) {
            boolean ok = sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            tr("scroll action=" + ok);
            if (ok) return;
        }
        if (hasFwd || same && listEnd) { listEnd = true; tr("end of list"); return; }
        tr("swipe");
        lastWasSwipe = true;
        Rect r = new Rect();
        sc.getBoundsInScreen(r);
        if (r.height() < 100) return;
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.top + r.height() * 0.85f);
        p.lineTo(r.exactCenterX(), r.top + r.height() * 0.15f);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 350)).build(), null, null);
    }

    /** بصمة لما يظهر على الشاشة لمعرفة هل تحركت القائمة. */
    private static String signature(List<AccessibilityNodeInfo> roots) {
        StringBuilder sb = new StringBuilder();
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, x -> true, all, 0);
        for (AccessibilityNodeInfo x : all) {
            Rect b = new Rect();
            x.getBoundsInScreen(b);
            sb.append(txt(x)).append(b.top).append(b.bottom).append('|');
        }
        return sb.toString();
    }

    private AccessibilityNodeInfo scrollable(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> s = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, AccessibilityNodeInfo::isScrollable, s, 0);
        return s.isEmpty() ? null : s.get(0);
    }

    private void click(AccessibilityNodeInfo n) {
        lastClickAt = SystemClock.elapsedRealtime();
        AccessibilityNodeInfo c = n;
        for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (r.isEmpty()) return;
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.exactCenterY());
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
    }
}
