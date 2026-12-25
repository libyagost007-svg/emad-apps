package ly.emad.madd;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

/**
 * المكان الذي تبدأ منه السحبة، والستارة التي تتبع الإصبع. نسختان ممكنتان: كاملة تستضيفها خدمة إمكانية الوصول،
 * وخفيفة تستضيفها الخدمة العادية بإذن «الظهور فوق التطبيقات». تعمل واحدة فقط في الوقت نفسه.
 */
final class Dock {
    static Dock full, light;
    static boolean awake;
    /** يضيء مكان السحبة وهو يختاره. */
    static boolean demo;

    static Dock active() { return full != null ? full : light; }

    /** يعيد كل شيء إلى ما تقوله الإعدادات. يُستدعى بعد أي تغيير. */
    static void sync(Context c) {
        boolean on = P.on(c) && !P.paused(c);
        if (full != null) full.run(on);
        if (light != null) light.run(on && full == null && Settings.canDrawOverlays(c));
    }

    static void awake(boolean v) {
        awake = v;
        Dock d = active();
        if (d != null && d.strip != null) d.place();
    }

    final Context c;
    final boolean isFull;
    final WindowManager wm;
    final Handler h = new Handler(Looper.getMainLooper());
    final Shade shade;
    Strip strip;
    private WindowManager.LayoutParams p;
    private View sensor;
    private boolean registered;
    /** ما يحدث على الشاشة الآن. */
    boolean keyboard, immersive, locked, skipped;
    private int home = -1, bar = -1;
    Zone zone;

    Dock(Context c, boolean isFull) {
        this.c = c;
        this.isFull = isFull;
        wm = c.getSystemService(WindowManager.class);
        shade = new Shade(this);
    }

    int type() { return isFull ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY; }

    /** 2 = إيماءات، وغيرها أزرار. */
    static boolean gestures(Context c) {
        int m = Settings.Secure.getInt(c.getContentResolver(), "navigation_mode", -1);
        if (m < 0) try {
            int id = Resources.getSystem().getIdentifier("config_navBarInteractionMode", "integer", "android");
            m = id == 0 ? 0 : Resources.getSystem().getInteger(id);
        } catch (RuntimeException e) { m = 0; }
        return m == 2;
    }

    // ---------------------------------------------------------------- تشغيل وإيقاف

    void run(boolean on) {
        if (on) { register(); if (strip == null) { add(); soon(); } else { if (isFull && sensor == null) sense(); place(); } }
        else { shade.drop(); remove(); unregister(); awake = false; }
    }

    boolean running() { return strip != null; }

    private void add() {
        strip = new Strip(c);
        p = new WindowManager.LayoutParams(1, 1, type(), 0, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM | Gravity.LEFT;
        p.setTitle("madd-strip");
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setFitInsetsTypes(0);
        locked = lockedNow();
        fill();
        try { wm.addView(strip, p); } catch (RuntimeException e) { strip = null; }
        if (isFull && strip != null) sense();
        if (c.getSystemService(android.os.PowerManager.class).isInteractive()) unlock(20);
    }

    // من سياق التطبيق لا من سياق خدمة إمكانية الوصول، وإلا عُدت نافذة فوق شريط النظام ولم تصلها حاله
    private WindowManager sensorWm() { return c.getApplicationContext().getSystemService(WindowManager.class); }

    /** نوافذ إمكانية الوصول لا يخبرها النظام بملء الشاشة، فنسأل نافذة بكسل واحد شفافة لا تُلمس (إن سُمح بالظهور فوق التطبيقات). */
    private void sense() {
        if (!Settings.canDrawOverlays(c)) return;
        sensor = new View(c) { @Override public WindowInsets onApplyWindowInsets(WindowInsets i) {
            boolean im = !i.isVisible(WindowInsets.Type.navigationBars()) && !i.isVisible(WindowInsets.Type.statusBars());
            if (im != immersive) { immersive = im; h.post(Dock.this::place); }
            return i; } };
        WindowManager.LayoutParams q = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        q.alpha = 0; q.gravity = Gravity.BOTTOM | Gravity.LEFT; q.setFitInsetsTypes(0); q.setTitle("madd-sensor");
        try { sensorWm().addView(sensor, q); } catch (RuntimeException e) { sensor = null; }
    }

    private void remove() {
        if (strip == null) return;
        try { wm.removeViewImmediate(strip); } catch (RuntimeException ignored) { }
        strip = null;
        if (sensor != null) { try { sensorWm().removeViewImmediate(sensor); } catch (RuntimeException ignored) { } sensor = null; immersive = false; }
    }

    boolean hidden() {
        if (locked && !(isFull && P.lock(c))) return true;
        if (skipped) return true;
        if (immersive && !P.full(c)) return true;
        // مع الأزرار تكون البداية تحت لوحة المفاتيح، فلا تزاحم حروفها
        return keyboard && (gestures(c) || !isFull);
    }

    private void fill() {
        Point s = new Point();
        wm.getDefaultDisplay().getRealSize(s);
        float d = c.getResources().getDisplayMetrics().density;
        boolean g = gestures(c);
        reserved(s, d);
        zone = Zone.of(g, isFull, Zone.place(P.place(c), g), P.width(c), P.reach(c), s.x, d, home, bar);
        boolean hide = hidden();
        p.x = zone.x; p.y = zone.y; p.width = zone.w; p.height = zone.h;
        // نافذة شفافة تمامًا لا تمنع اللمس عما تحتها
        p.alpha = hide ? 0f : 1f;
        p.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            | (hide || passing ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0) | (awake ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0);
    }

    /**
     * ما يحجزه النظام أسفل الشاشة، بالنسبة إلى الشاشة كلها. (ما يصل إلى نافذة الشريط نفسها محسوب من مكانها، فلا يصلح للقياس.)
     */
    private void reserved(Point s, float d) {
        home = bar = -1;
        try {
            WindowInsets i = c.getApplicationContext().getSystemService(WindowManager.class).getMaximumWindowMetrics().getWindowInsets();
            home = i.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures()).bottom;
            bar = i.getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement()).bottom;
        } catch (RuntimeException ignored) { }
        if (home < 24 * d) home = Math.round(32 * d);
        if (home > 90 * d) home = Math.round(48 * d);
        boolean side = s.x > s.y && c.getResources().getConfiguration().smallestScreenWidthDp < 600;      // بالعرض يكون شريط الأزرار على الجانب
        if (bar <= 0 && !side && !gestures(c)) bar = navHeight(s, d);
        if (bar < 0) bar = 0;
    }

    private int navHeight(Point s, float d) {
        int id = Resources.getSystem().getIdentifier("navigation_bar_height", "dimen", "android");
        return id == 0 ? Math.round(48 * d) : Resources.getSystem().getDimensionPixelSize(id);
    }

    void place() {
        if (strip == null) return;
        int x = p.x, y = p.y, w = p.width, hh = p.height, f = p.flags; float a = p.alpha;
        fill();
        if (x == p.x && y == p.y && w == p.width && hh == p.height && f == p.flags && a == p.alpha) return;
        try { wm.updateViewLayout(strip, p); } catch (RuntimeException ignored) { }
        strip.invalidate();
        if (a == 0 && p.alpha == 1 && !shade.ready()) soon();
    }

    private void insets(WindowInsets i) {
        boolean k = i.isVisible(WindowInsets.Type.ime());
        boolean im = isFull ? immersive : !i.isVisible(WindowInsets.Type.navigationBars()) && !i.isVisible(WindowInsets.Type.statusBars());
        if (k != keyboard || im != immersive) { keyboard = k; immersive = im; h.post(this::place); }
    }

    // ---------------------------------------------------------------- أحداث الهاتف

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            String a = String.valueOf(i.getAction());
            if (a.equals(Intent.ACTION_SCREEN_OFF)) { if (isFull) ((FullService) c).hand.cancel(); shade.drop(); awake = false; locked = true; }
            else locked = lockedNow();       // نسأل النظام حتى عند خبر فتح القفل، فقد يصل متأخرًا بعد قفل جديد
            place();
            unlock(a.equals(Intent.ACTION_SCREEN_OFF) ? 0 : 20);
        }
    };
    private final ContentObserver navWatch = new ContentObserver(h) { @Override public void onChange(boolean s) { shade.stale(); again(); h.postDelayed(() -> place(), 4000); } };

    /** بعد تشغيل الهاتف مباشرة يتأخر خبر فتح القفل، فنسأل كل ثانية ونصف ما دامت الشاشة مضيئة ومقفلة، نصف دقيقة على الأكثر. */
    private int left;
    private final Runnable askLock = () -> { if (strip() && locked && left > 0) { if (!lockedNow()) { locked = false; place(); } else unlock(left - 1); } };
    private boolean strip() { return strip != null; }
    private void unlock(int times) { left = times; h.removeCallbacks(askLock); if (locked && times > 0) h.postDelayed(askLock, 1500); }

    private boolean lockedNow() { return c.getSystemService(KeyguardManager.class).isKeyguardLocked(); }

    private void register() {
        if (registered) return;
        registered = true;
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        c.registerReceiver(rx, f);
        c.getContentResolver().registerContentObserver(Settings.Secure.getUriFor("navigation_mode"), false, navWatch);
    }

    private void unregister() {
        if (!registered) return;
        registered = false;
        try { c.unregisterReceiver(rx); } catch (RuntimeException ignored) { }
        c.getContentResolver().unregisterContentObserver(navWatch);
    }

    void turned() { shade.drop(); shade.stale(); again(); }

    /** نافذة جديدة بمقاسات جديدة، ثم نراجع مكانها بعد أن يستقر النظام ونبني الستارة قبل أن تُطلب. */
    private void again() {
        if (strip == null) return;
        remove(); add(); soon();
    }
    private final Runnable settled = this::settled;
    private void settled() { if (strip == null) return; place(); if (!hidden() && !shade.ready()) shade.warm(); }
    void soon() { h.removeCallbacks(settled); if (strip != null) h.postDelayed(settled, 700); }

    // ---------------------------------------------------------------- اللمسة

    private boolean passing;

    /** لمسة لم تتحول إلى سحبة: نعيدها إلى التطبيق الذي تحتها (في الوضع الكامل فقط، فأندرويد لا يتيح ذلك لغيره). */
    private void pass(float x, float y, long held) {
        if (!isFull || passing || !(c instanceof AccessibilityService)) return;
        passing = true;
        place();
        Path q = new Path();
        q.moveTo(x, y);
        long ms = Math.max(40, Math.min(900, held));
        h.postDelayed(() -> {
            boolean ok = false;
            try {
                ok = ((AccessibilityService) c).dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(q, 0, ms)).build(),
                    new AccessibilityService.GestureResultCallback() {
                        @Override public void onCompleted(GestureDescription g) { passed(); }
                        @Override public void onCancelled(GestureDescription g) { passed(); }
                    }, h);
            } catch (RuntimeException ignored) { }
            if (!ok) passed();
        }, 90);
        h.postDelayed(this::passed, 90 + ms + 400);
    }
    private void passed() { if (passing) { passing = false; place(); } }

    /** الشريط الشفاف الذي يستقبل السحبة، ومعه خط رفيع يدل عليه. */
    final class Strip extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int slop;
        private float x0, y0;
        private boolean pulling, dead;
        private VelocityTracker speed;

        Strip(Context x) {
            super(x);
            slop = Ui.dp(x, 9);
            setContentDescription("مكان سحب ستارة مَدّ");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override public WindowInsets onApplyWindowInsets(WindowInsets i) { insets(i); return i; }

        @Override protected void onDraw(Canvas k) {
            float d = Ui.dpf(c, 1);
            if (demo) { ink.setColor(0x667FD9CB); k.drawRoundRect(0, 0, getWidth(), getHeight(), 10 * d, 10 * d, ink); }
            if (!P.line(c)) return;
            float w = Math.min(getWidth() * .62f, 150 * d), t = 3.2f * d, cx = getWidth() / 2f;
            boolean g = gestures(c);
            float y = g || !isFull ? getHeight() - 5 * d : getHeight() - 4 * d;
            if (g) cx = zone.x == 0 ? 14 * d + w / 2 : zone.x + zone.w >= c.getResources().getDisplayMetrics().widthPixels ? getWidth() - 14 * d - w / 2 : cx;
            ink.setColor(0x66000000);
            k.drawRoundRect(cx - w / 2 - d * .7f, y - d * .7f, cx + w / 2 + d * .7f, y + t + d * .7f, t, t, ink);
            ink.setColor(0xE67FD9CB);
            k.drawRoundRect(cx - w / 2, y, cx + w / 2, y + t, t / 2, t / 2, ink);
        }

        private void move(MotionEvent e) {
            float up = y0 - e.getRawY(), side = Math.abs(e.getRawX() - x0);
            track(e);
            if (!pulling) {
                if (up > slop && up > side * .8f) { pulling = true; shade.grab(); }
                else if (side > slop * 3) { dead = true; shade.settle(false, 0); return; }
            }
            if (pulling) shade.pull(up - slop, e.getRawX());
        }

        /** السرعة تُحسب من مكان الإصبع على الشاشة في كل الأحداث، ومنها الأول. */
        private void track(MotionEvent e) { MotionEvent m = MotionEvent.obtain(e); m.offsetLocation(e.getRawX() - e.getX(), e.getRawY() - e.getY()); speed.addMovement(m); m.recycle(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX(); y0 = e.getRawY(); pulling = false; dead = shade.shown();
                    speed = VelocityTracker.obtain(); track(e);
                    if (!dead) shade.prepare();     // نجهز النافذة من أول لمسة حتى لا يتأخر ظهورها
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (!pulling) dead = true;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (dead || speed == null) return true;
                    move(e);
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                    if (speed == null) return true;
                    // سحبة أسرع من أن يصل منها غير أولها وآخرها: مكان الرفع حركة هو أيضًا
                    if (!dead && e.getActionMasked() == MotionEvent.ACTION_UP) move(e);
                    speed.computeCurrentVelocity(1000);
                    float v = -speed.getYVelocity();
                    float mean = (y0 - e.getRawY()) * 1000f / Math.max(1, e.getEventTime() - e.getDownTime());
                    speed.recycle(); speed = null;
                    if (dead) return true;
                    if (pulling && e.getActionMasked() == MotionEvent.ACTION_UP) shade.release(v, mean);
                    else {
                        shade.settle(false, 0);
                        if (!pulling && e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < slop) pass(e.getRawX(), e.getRawY(), SystemClock.uptimeMillis() - e.getDownTime());
                    }
                    return true;
                }
            }
            return true;
        }
    }
}
