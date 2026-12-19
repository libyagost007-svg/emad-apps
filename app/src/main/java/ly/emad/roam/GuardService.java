package ly.emad.roam;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * يفتح صفحة الشرائح في الإعدادات تحت غطاء التطبيق المتحرك،
 * يجد الخط بالاسم ويضغط مفتاحه، ثم يرجع.
 */
public class GuardService extends AccessibilityService {
    static final int LOCK = 0, UNLOCK = 1, TOGGLE = 2;
    static volatile GuardService self;

    private static final String[] NAV = {
            "إدارة SIM", "إدارة بطاقات SIM", "إدارة بطاقة SIM", "بطاقات SIM", "شرائح SIM", "مدير بطاقة SIM", "مدير SIM",
            "SIM card manager", "SIM manager", "Manage SIM", "SIM cards", "SIMs",
            "الشبكة والإنترنت", "Network & internet", "Network and internet", "Connections", "الاتصالات",
            "الشبكات المحمولة", "شبكة الجوال", "الشبكة الخلوية", "Mobile networks", "Mobile network", "SIM"};
    private static final String[] USE = {
            "استخدام", "تشغيل", "تفعيل", "Use SIM", "Use this SIM", "Turn on", "Enable", "SIM"};
    private static final String[] CONFIRM = {
            "إيقاف التشغيل", "إيقاف", "تعطيل", "نعم", "موافق", "تأكيد", "متابعة", "تشغيل", "تفعيل",
            "Turn off", "Disable", "Yes", "OK", "Confirm", "Continue", "Turn on", "Enable"};
    private static final String[] AVOID = {"قفل", "PIN", "lock", "Lock", "رمز", "إضافة", "Add", "المفضل", "Preferred", "تبديل", "تنزيل", "Download"};

    // للاختبارات فقط
    static volatile Intent settingsOverride;
    static volatile boolean includeOwn;
    static volatile long timeoutMs = 24000;
    static volatile String lastResult;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LockView ov;
    private boolean busy, scanning;
    private Class<?> back;
    private final java.util.LinkedHashMap<String, Lines.Scanned> found = new java.util.LinkedHashMap<>();
    private int section = -1, stillPages;
    private String target;
    private int op;
    private long start, toggledAt, lostAt;
    private boolean toggled, entered, desiredSet, desired;
    private int scrolls, confirms;
    private final Set<String> clickedNav = new HashSet<>();

    @Override protected void onServiceConnected() { self = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public boolean onUnbind(Intent i) { self = null; return false; }
    @Override public void onDestroy() { self = null; super.onDestroy(); }

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null) return false;
        String me = new ComponentName(c, GuardService.class).flattenToString();
        String shortMe = new ComponentName(c, GuardService.class).flattenToShortString();
        for (String x : s.split(":")) if (x.equalsIgnoreCase(me) || x.equalsIgnoreCase(shortMe)) return true;
        return false;
    }

    boolean busy() { return busy; }

    void run(String name, int operation, Class<?> backTo) {
        h.post(() -> {
            if (busy || name == null) return;
            Lines.Line l = Lines.find(this, name);
            if (operation == TOGGLE && l != null) op = l.on() ? LOCK : UNLOCK; else op = operation;
            if (op == TOGGLE) op = LOCK;
            busy = true; scanning = false; target = name; back = backTo;
            toggled = entered = desiredSet = false; scrolls = 0; confirms = 0; lostAt = 0; clickedNav.clear();
            start = SystemClock.elapsedRealtime();
            Ui.buzz(this, false);
            if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            showOverlay(op == LOCK ? LockView.LOCK : LockView.UNLOCK, name);
            ov.setStep("فتح إعدادات الشرائح", 1);
            h.postDelayed(this::openSettings, 350);
            h.postDelayed(this::tick, 1100);
        });
    }

    /** قراءة كل البطاقات من صفحة الشرائح في الإعدادات. */
    void scan(Class<?> backTo) {
        h.post(() -> {
            if (busy) return;
            busy = true; scanning = true; back = backTo; target = null;
            toggled = entered = desiredSet = false; scrolls = 0; confirms = 0; lostAt = 0; clickedNav.clear();
            found.clear(); section = -1; stillPages = 0;
            start = SystemClock.elapsedRealtime();
            Ui.buzz(this, false);
            showOverlay(LockView.SCAN, "بطاقاتي");
            ov.setStep("فتح إعدادات الشرائح", 1);
            h.postDelayed(this::openSettings, 350);
            h.postDelayed(this::tick, 1200);
        });
    }

    private void showOverlay(int mode, String name) {
        removeOverlay();
        ov = new LockView(this, mode, name);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try { getSystemService(WindowManager.class).addView(ov, lp); } catch (RuntimeException e) { ov = null; }
    }

    private void removeOverlay() {
        if (ov == null) return;
        try { getSystemService(WindowManager.class).removeView(ov); } catch (RuntimeException ignored) { }
        ov = null;
    }

    private void openSettings() {
        if (settingsOverride != null) {
            startActivity(new Intent(settingsOverride).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return;
        }
        Intent[] tries = {
                new Intent("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"),
                new Intent().setClassName("com.android.settings", "com.android.settings.Settings$SimSettingsActivity"),
                new Intent().setClassName("com.android.settings", "com.android.settings.Settings$MobileNetworkListActivity"),
                new Intent().setClassName("com.android.settings", "com.android.settings.Settings$NetworkDashboardActivity"),
                new Intent(Settings.ACTION_WIRELESS_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)};
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(i);
                return;
            } catch (RuntimeException ignored) { }
        }
    }

    private void again(long ms) { h.postDelayed(this::tick, ms); }

    private void tick() {
        if (!busy || ov == null) { busy = false; return; }
        if (scanning) { scanTick(); return; }
        long t = SystemClock.elapsedRealtime() - start;
        if (t > timeoutMs) { finish(false, "تعذّر إكمال العملية", "لم أصل لمفتاح «" + target + "» في الإعدادات"); return; }
        if (Build.VERSION.SDK_INT >= 33) clearCache();
        List<AccessibilityNodeInfo> roots = roots();
        if (roots.isEmpty()) { again(300); return; }

        if (toggled) {
            AccessibilityNodeInfo b = confirms < 2 ? findButton(roots) : null;
            if (b != null) { confirms++; ov.setStep("تأكيد العملية", 3); click(b); again(600); return; }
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
                ov.setStep(desired ? "تشغيل المفتاح" : "إيقاف المفتاح", 3);
                click(sw);
                toggled = true;
                toggledAt = SystemClock.elapsedRealtime();
            }
            again(350);
            return;
        }

        if (toggled) {
            // بعض الهواتف تُخفي الخط بعد قفله؛ اختفاؤه ثلاث ثوانٍ يعني أن القفل تم.
            if (op == LOCK) {
                if (lostAt == 0) lostAt = SystemClock.elapsedRealtime();
                else if (SystemClock.elapsedRealtime() - lostAt > 3000) { Lines.setOn(this, target, false); finish(true, "تم قفل الخط", target); return; }
            }
            again(350);
            return;
        }

        if (!entered) {
            AccessibilityNodeInfo row = targetRow(roots);
            if (row != null && t > 1500) {
                ov.setStep("فتح صفحة الخط", 2);
                click(row); entered = true; again(800); return;
            }
            if (row == null) {
                List<Row> rows = harvest(roots);
                if (!rows.isEmpty() && simPage(rows, roots)) {
                    AccessibilityNodeInfo sc = scrollable(roots);
                    if (sc != null && scrolls < 8) { ov.setStep("البحث عن الخط", 2); sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); scrolls++; }
                    again(500);
                    return;
                }
                AccessibilityNodeInfo nav = findNav(roots);
                if (nav != null) { ov.setStep("الوصول لإدارة الشرائح", 2); click(nav); again(900); return; }
                AccessibilityNodeInfo sc = scrollable(roots);
                if (sc != null && scrolls < 6 && t > 2500) { sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); scrolls++; }
            }
        }
        again(350);
    }

    private void finish(boolean ok, String title, String sub) {
        lastResult = (ok ? "ok:" : "fail:") + title;
        if (!ok) Diag.save(this, (scanning ? "قراءة البطاقات" : (op == LOCK ? "قفل " : "تفعيل ") + target) + " — " + sub, roots());
        if (ov == null) { busy = false; return; }
        Ui.buzz(this, true);
        Runnable end = () -> { removeOverlay(); busy = false; TileService.requestListeningState(this, new ComponentName(this, RoamTile.class)); };
        if (ok) ov.succeed(title, sub, end); else ov.fail(title, sub, end);
        h.postDelayed(() -> {
            if (back != null) {
                Intent i = new Intent(this, back);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                try { startActivity(i); } catch (RuntimeException e) { performGlobalAction(GLOBAL_ACTION_HOME); }
            } else performGlobalAction(GLOBAL_ACTION_HOME);
        }, ok ? 900 : 1500);
        // احتياط: لا يبقى الغطاء أبدًا
        h.postDelayed(() -> { if (busy) { removeOverlay(); busy = false; } }, 6000);
    }

    // ===== قراءة كل البطاقات =====

    private void scanTick() {
        long t = SystemClock.elapsedRealtime() - start;
        if (Build.VERSION.SDK_INT >= 33) clearCache();
        List<AccessibilityNodeInfo> roots = roots();
        if (roots.isEmpty()) { again(300); return; }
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
                sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                scrolls++;
                again(650);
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
            if (nav != null) { ov.setStep("الوصول لإدارة الشرائح", 2); click(nav); again(900); return; }
            AccessibilityNodeInfo sc = scrollable(roots);
            if (sc != null && scrolls < 6 && t > 2500) { sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); scrolls++; }
        }
        again(400);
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
        if (!known.isEmpty()) return false;
        List<AccessibilityNodeInfo> e = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, n -> txt(n).contains("eSIM"), e, 0);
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
            for (int up = 0; up < 3 && a != null; up++) {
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
                if (c == null) continue;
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

    private AccessibilityNodeInfo scrollable(List<AccessibilityNodeInfo> roots) {
        List<AccessibilityNodeInfo> s = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots) collect(r, AccessibilityNodeInfo::isScrollable, s, 0);
        return s.isEmpty() ? null : s.get(0);
    }

    private void click(AccessibilityNodeInfo n) {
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
