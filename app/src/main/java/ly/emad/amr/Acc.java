package ly.emad.amr;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** «اليد»: تضغط زر الإرسال في واتساب، تقلب مفاتيح اللوحة السريعة، وتعرض شريط «جاري التنفيذ» وانت تتفرج. */
public class Acc extends AccessibilityService {
    static volatile Acc me;
    private final Handler h = new Handler(Looper.getMainLooper());
    private View pill;
    private TextView pillText;

    interface Done { void done(boolean ok, String why); }

    @Override protected void onServiceConnected() { me = this; }

    @Override public boolean onUnbind(Intent intent) { if (me == this) me = null; return super.onUnbind(intent); }

    @Override public void onDestroy() { if (me == this) me = null; hidePill(); super.onDestroy(); }

    /** آخر ضغطة على أيقونة «أمر» في الشاشة الرئيسية: مكانها بالضبط، قبل ما تظهر نافذتنا. */
    static volatile android.graphics.Rect lastIconClick;
    static volatile long lastIconClickAt;
    static volatile String lastClickDebug;
    /** آخر ضغطة على أيقونة اسمها «أمر» (حتى لو ما عرفناش مكانها). */
    static volatile long lastMatchedClickAt;

    static boolean clickedRecently() { return SystemClock.uptimeMillis() - lastMatchedClickAt < 3500; }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // نحفظ مكان الأيقونة كل ما الشاشة الرئيسية تتغير (بحد أقصى مرة كل 400 ملي ثانية)
            CharSequence p = event.getPackageName();
            long now = SystemClock.uptimeMillis();
            if (p != null && isHome(p.toString()) && now - lastScan > 400) {
                lastScan = now;
                try {
                    List<Object[]> l = findIcons(Prefs.label(this));
                    if (!l.isEmpty()) { cachedIcons = l; cachedAt = now; }
                } catch (RuntimeException ignored) { }
            }
            return;
        }
        if (type != AccessibilityEvent.TYPE_VIEW_CLICKED) return;
        CharSequence pkg = event.getPackageName();
        lastClickDebug = pkg + " «" + event.getText() + "|" + event.getContentDescription() + "» @" + SystemClock.uptimeMillis();
        if (pkg == null || !isHome(pkg.toString())) return;
        String want = Cmd.norm(Prefs.label(this)), got = eventLabel(event);
        if (!(got.equals(want) || got.contains(want))) return;
        lastMatchedClickAt = SystemClock.uptimeMillis();
        android.graphics.Rect rect = null;
        AccessibilityNodeInfo src = event.getSource();
        if (src != null) {
            android.graphics.Rect r = new android.graphics.Rect();
            src.getBoundsInScreen(r);
            if (!r.isEmpty()) rect = iconFromCell(r);
        }
        if (rect == null) {
            // بدون مصدر: نطابقوا وصف الضغطة مع الأيقونات المحفوظة («Predicted app: أمر» غير «أمر»)
            List<Object[]> l = cachedIcons;
            if (l != null) {
                List<android.graphics.Rect> same = new ArrayList<>();
                for (Object[] o : l) {
                    String cl = (String) o[0];
                    String gotFlat = got.replace(" ", ""), clFlat = cl.replace(" ", "");
                    if (gotFlat.contains(clFlat) && clFlat.length() >= gotFlat.length() - want.length() - 1) same.add((android.graphics.Rect) o[1]);
                }
                if (same.size() == 1) rect = same.get(0);
            }
        }
        if (rect == null) return;
        lastIconClick = rect;
        lastIconClickAt = SystemClock.uptimeMillis();
    }

    static volatile List<Object[]> cachedIcons;
    static volatile long cachedAt, lastScan;

    /** آخر مكان شفنا فيه الأيقونة (لو أيقونة وحدة بس، وفي آخر 30 دقيقة). لو فيه أكثر من وحدة ما نخمّنوش. */
    static android.graphics.Rect cachedIconRect() {
        List<Object[]> l = cachedIcons;
        return l != null && l.size() == 1 && SystemClock.uptimeMillis() - cachedAt < 30 * 60_000L ? new android.graphics.Rect((android.graphics.Rect) l.get(0)[1]) : null;
    }

    /** مكان آخر ضغطة على الأيقونة لو كانت توا (أقل من ثانيتين). */
    static android.graphics.Rect recentIconClick() {
        return lastIconClick != null && SystemClock.uptimeMillis() - lastIconClickAt < 3500 ? new android.graphics.Rect(lastIconClick) : null;
    }

    @Override public void onInterrupt() { }

    // ------------------------------------------------ أدوات البحث

    private List<AccessibilityNodeInfo> roots(String pkg) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null) continue;
                if (pkg == null || pkg.contentEquals(r.getPackageName() == null ? "" : r.getPackageName())) out.add(r);
            }
        } catch (RuntimeException ignored) { }
        if (out.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && (pkg == null || (r.getPackageName() != null && pkg.contentEquals(r.getPackageName())))) out.add(r);
        }
        return out;
    }

    private static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, depth + 1);
    }

    private List<AccessibilityNodeInfo> all(String pkg) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots(pkg)) walk(r, out, 0);
        return out;
    }

    private static String label(AccessibilityNodeInfo n) {
        CharSequence d = n.getContentDescription(), t = n.getText();
        return ((d == null ? "" : d) + " " + (t == null ? "" : t)).trim();
    }

    private static boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; x != null && i < 5; i++) {
            if (x.isClickable() && x.isEnabled()) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            x = x.getParent();
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    // ------------------------------------------------ واتساب: زر الإرسال

    /** بعد ما تنفتح المحادثة والنص مكتوب، يضغط إرسال ويتأكد إن الرسالة طلعت. copy: أي نسخة واتساب نختاروا لو سامسونج سألت. */
    void pressSend(String pkg, String copy, long timeoutMs, Done cb) {
        long end = SystemClock.uptimeMillis() + timeoutMs;
        Runnable[] step = new Runnable[1];
        boolean[] chooserDone = {false};
        step[0] = () -> {
            // واتساب مزدوج (Dual Messenger): سامسونج تسأل «أي واتساب؟» — نختاروا النسخة اللي تكلمه بيها
            if (!chooserDone[0] && pickWhatsAppChooser(copy)) { chooserDone[0] = true; h.postDelayed(step[0], 600); return; }
            AccessibilityNodeInfo send = findSend(pkg);
            if (send != null && entryHasText(pkg)) {
                boolean ok = click(send);
                if (!ok) { cb.done(false, "زر الإرسال ما استجابش"); return; }
                // نتأكد إن الخانة فضيت
                long until = SystemClock.uptimeMillis() + 3000;
                Runnable[] verify = new Runnable[1];
                verify[0] = () -> {
                    if (!entryHasText(pkg)) cb.done(true, null);
                    else if (SystemClock.uptimeMillis() > until) cb.done(false, "الرسالة ما طلعتش من خانة الكتابة");
                    else h.postDelayed(verify[0], 200);
                };
                h.postDelayed(verify[0], 250);
                return;
            }
            if (SystemClock.uptimeMillis() > end) {
                String seen = chooserDone[0] ? "" : screenSummary();
                cb.done(false, (send == null ? "ما لقيتش زر الإرسال في " + pkg : "خانة الكتابة فاضية")
                        + (seen.isEmpty() ? "" : " — على الشاشة: " + seen));
                return;
            }
            h.postDelayed(step[0], 220);
        };
        h.postDelayed(step[0], 350);
    }

    /** بعد ما نفتحوا مكالمة واتساب: لو طلعت «أي واتساب؟» نختاروا النسخة. */
    void pickChooserSoon(String copy, long withinMs) {
        long end = SystemClock.uptimeMillis() + withinMs;
        Runnable[] r = new Runnable[1];
        r[0] = () -> { if (pickWhatsAppChooser(copy)) return; if (SystemClock.uptimeMillis() < end) h.postDelayed(r[0], 250); };
        h.postDelayed(r[0], 300);
    }

    static volatile String lastChooser;

    static final String[] DUAL_MARK = {"dual", "مزدوج", "ثنائي", "نسخه", "clone", "الثاني", "second", "2"};

    /** فيها علامة النسخة الثانية؟ */
    static boolean dualMarked(String normLabel) {
        for (String m : DUAL_MARK) if (normLabel.contains(m)) return true;
        return false;
    }

    /**
     * من بين خيارات «أي واتساب؟» (بترتيبها في الشاشة): أي واحد نضغطوا للنسخة المطلوبة. جافا خالصة، مجرّبة.
     * labels: نصوص الخيارات. يرجّع الترتيب، أو -1.
     */
    static int choose(List<String> labels, String copy) {
        if (labels.isEmpty()) return -1;
        int marked = -1, plain = -1;
        for (int i = 0; i < labels.size(); i++) {
            String t = Cmd.norm(labels.get(i));
            if (!(t.contains("whatsapp") || t.contains("واتساب") || t.contains("واتس"))) continue;
            if (dualMarked(t)) { if (marked < 0) marked = i; }
            else if (plain < 0) plain = i;
        }
        boolean dual = WaCopy.DUAL.equals(copy);
        if (dual) {
            if (marked >= 0) return marked;
            // ما فيش علامة: الثانية بالترتيب
            int n = 0;
            for (int i = 0; i < labels.size(); i++) { String t = Cmd.norm(labels.get(i)); if (t.contains("whatsapp") || t.contains("واتساب") || t.contains("واتس")) { if (++n == 2) return i; } }
            return plain;
        }
        if (plain >= 0) return plain;
        return marked;
    }

    /** نافذة اختيار التطبيق (واتساب مزدوج): نضغطوا النسخة المطلوبة، ونسجلوا شن شفنا. */
    private boolean pickWhatsAppChooser(String copy) {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null) continue;
                String p = r.getPackageName().toString();
                if (p.equals(WaCopy.PKG) || p.equals(WaCopy.BIZ_PKG) || p.equals(getPackageName())) continue;
                List<AccessibilityNodeInfo> l = new ArrayList<>();
                walk(r, l, 0);
                // خيارات واتساب المختلفة (نجمعوا على الأب اللي ينضغط)
                List<AccessibilityNodeInfo> opts = new ArrayList<>();
                List<String> labels = new ArrayList<>();
                java.util.Set<AccessibilityNodeInfo> seen = new java.util.HashSet<>();
                boolean titled = false;
                for (AccessibilityNodeInfo n : l) {
                    String t = Cmd.norm(label(n));
                    if (t.contains("فتح باستخدام") || t.contains("فتح بواسطه") || t.contains("open with") || t.contains("اختر") || t.contains("اختيار") || t.contains("choose") || t.contains("complete action")) titled = true;
                    if (!n.isVisibleToUser() || !(t.contains("whatsapp") || t.contains("واتساب"))) continue;
                    AccessibilityNodeInfo x = n;
                    for (int k = 0; x != null && k < 5 && !x.isClickable(); k++) x = x.getParent();
                    if (x == null) x = n;
                    if (!seen.add(x)) { int at = opts.indexOf(x); if (at >= 0) labels.set(at, labels.get(at) + " " + label(n)); continue; }
                    opts.add(x); labels.add(label(n) + " " + label(x));
                }
                if (opts.size() < 2 && !(titled && opts.size() == 1)) continue;
                Prefs.of(this).edit().putBoolean("wa_dual_seen", opts.size() >= 2).apply();
                int pick = choose(labels, copy);
                if (pick < 0) continue;
                lastChooser = p + ": " + labels + " → " + (pick + 1) + " (" + WaCopy.label(copy) + ")";
                android.util.Log.i("AmrTrail", "اختيار واتساب: " + lastChooser);
                Prefs.of(this).edit().putString("last_chooser", lastChooser).apply();
                boolean ok = click(opts.get(pick));
                // «مرة واحدة» (مش «دائماً»: كل شخص ونسخته)
                h.postDelayed(this::justOnce, 350);
                return ok;
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    private void justOnce() {
        for (AccessibilityNodeInfo n : all(null)) {
            String t = Cmd.norm(label(n));
            if ((t.equals("مره واحده") || t.equals("مره واحده فقط") || t.equals("just once") || t.equals("once")) && n.isVisibleToUser()) { click(n); return; }
        }
    }

    /** وصف قصير للي على الشاشة (للتقرير لو ما لقيناش زر الإرسال). */
    private String screenSummary() {
        StringBuilder b = new StringBuilder();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null) continue;
                b.append(b.length() > 0 ? " | " : "").append(r.getPackageName());
                List<AccessibilityNodeInfo> l = new ArrayList<>();
                walk(r, l, 0);
                int k = 0;
                for (AccessibilityNodeInfo n : l) { String t = label(n); if (!t.isEmpty() && n.isVisibleToUser() && k++ < 6) b.append(" «").append(t.length() > 30 ? t.substring(0, 30) : t).append("»"); }
            }
        } catch (RuntimeException ignored) { }
        String s = b.toString();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    private AccessibilityNodeInfo findSend(String pkg) {
        for (AccessibilityNodeInfo r : roots(pkg)) {
            List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByViewId(pkg + ":id/send");
            if (l != null) for (AccessibilityNodeInfo n : l) if (n.isVisibleToUser()) return n;
        }
        for (AccessibilityNodeInfo n : all(pkg)) {
            String d = Cmd.norm(label(n));
            if (!n.isVisibleToUser()) continue;
            if (d.equals("ارسال") || d.equals("send") || d.equals("ارسل") || d.startsWith("ارسال ") || d.equals("إرسال")) return n;
        }
        return null;
    }

    private boolean entryHasText(String pkg) {
        for (AccessibilityNodeInfo r : roots(pkg)) {
            List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByViewId(pkg + ":id/entry");
            if (l != null && !l.isEmpty()) {
                CharSequence t = l.get(0).getText();
                return t != null && t.length() > 0 && !l.get(0).isShowingHintText();
            }
        }
        for (AccessibilityNodeInfo n : all(pkg)) {
            if (n.isEditable()) {
                CharSequence t = n.getText();
                return t != null && t.length() > 0 && !n.isShowingHintText();
            }
        }
        return false;
    }

    // ------------------------------------------------ اللوحة السريعة

    static String[] tileWords(Cmd.Toggle t) {
        switch (t) {
            case WIFI: return new String[]{"wi-fi", "wifi", "wi‑fi", "واي فاي", "الواي فاي", "wlan", "internet", "الانترنت"};
            case BLUETOOTH: return new String[]{"bluetooth", "بلوتوث", "البلوتوث"};
            case DATA: return new String[]{"بيانات الجوال", "بيانات الهاتف", "البيانات الخلويه", "mobile data", "بيانات الهاتف المحمول", "البيانات"};
            case AIRPLANE: return new String[]{"وضع الطيران", "airplane", "flight mode", "aeroplane"};
            case HOTSPOT: return new String[]{"نقطه اتصال", "hotspot", "نقطه الاتصال", "الشبكه المحموله"};
            case ROTATE: return new String[]{"تدوير", "auto rotate", "rotate", "عمودي", "portrait"};
            default: return new String[0];
        }
    }

    private static boolean looksOn(AccessibilityNodeInfo n) {
        if (n.isCheckable()) return n.isChecked();
        CharSequence st = Build.VERSION.SDK_INT >= 30 ? n.getStateDescription() : null;
        String s = Cmd.norm((st == null ? "" : st) + " " + label(n));
        if (s.matches(".*(\\boff\\b|ايقاف|متوقف|مغلق|غير مفعل|مطفي).*")) return false;
        return s.matches(".*(\\bon\\b|تشغيل|مفعل|مشغل|متصل|connected).*");
    }

    void tile(Cmd.Toggle t, boolean on, Done cb) {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        String[] words = tileWords(t);
        long end = SystemClock.uptimeMillis() + 3500;
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            AccessibilityNodeInfo hit = null;
            for (AccessibilityNodeInfo n : all("com.android.systemui")) {
                String l = Cmd.norm(label(n)).toLowerCase();
                if (l.isEmpty() || !n.isVisibleToUser()) continue;
                for (String w : words) if (l.startsWith(Cmd.norm(w)) || l.contains(" " + Cmd.norm(w))) { hit = n; break; }
                if (hit != null) break;
            }
            if (hit == null) {
                if (SystemClock.uptimeMillis() > end) { closeShade(); cb.done(false, "ما لقيتش زر " + Cmd.toggleName(t) + " في اللوحة السريعة"); }
                else h.postDelayed(step[0], 250);
                return;
            }
            // نوصل للعنصر اللي يتقلب
            AccessibilityNodeInfo target = hit;
            for (int i = 0; target != null && i < 3 && !target.isCheckable() && !target.isClickable(); i++) target = target.getParent();
            if (target == null) target = hit;
            boolean now = looksOn(target);
            if (now != on) click(target);
            h.postDelayed(() -> { closeShade(); cb.done(true, null); }, 650);
        };
        h.postDelayed(step[0], 450);
    }

    void closeShade() {
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        else { performGlobalAction(GLOBAL_ACTION_BACK); h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 150); }
    }

    // ------------------------------------------------ شريط «جاري التنفيذ»

    void showPill(String text) {
        h.post(() -> {
            if (!Prefs.on(this, Prefs.STATUS_PILL)) return;
            Ui.init(this);
            if (pill == null) {
                WindowManager wm = getSystemService(WindowManager.class);
                LinearLayout row = Ui.row(this);
                row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
                row.setBackground(Ui.round(this, 0xF20A1020, Ui.GOLD, 24));
                Orb spin = new Orb(this);
                int s = Ui.dp(this, 26);
                spin.setIcon(new RectF(s * 0.2f, s * 0.2f, s * 0.8f, s * 0.8f));
                spin.setState(Orb.State.RUN);
                row.addView(spin, new LinearLayout.LayoutParams(s, s));
                pillText = Ui.text(this, "", 14, Ui.bold, Ui.GOLD_HI);
                pillText.setPadding(Ui.dp(this, 8), 0, 0, 0);
                row.addView(pillText);
                FrameLayout f = new FrameLayout(this);
                f.addView(row, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = Ui.dp(this, 46);
                try { wm.addView(f, lp); pill = f; } catch (RuntimeException e) { pill = null; return; }
            }
            pillText.setText(text);
        });
    }

    void hidePill() {
        h.post(() -> {
            if (pill != null) {
                try { getSystemService(WindowManager.class).removeView(pill); } catch (RuntimeException ignored) { }
                pill = null;
            }
        });
    }

    static boolean pillShowing() { return me != null && me.pill != null; }

    // ------------------------------------------------ مكان الأيقونة في الشاشة الرئيسية

    /** للاختبار: شاشة رئيسية شبيهة. */
    static volatile String homeOverride;

    private java.util.Set<String> homes;

    /** كل تطبيقات الشاشة الرئيسية في الجهاز (ممكن أكثر من وحدة). */
    boolean isHome(String pkg) {
        if (homeOverride != null) return homeOverride.equals(pkg);
        if (homes == null) {
            java.util.Set<String> h = new java.util.HashSet<>();
            try {
                for (android.content.pm.ResolveInfo r : getPackageManager().queryIntentActivities(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
                    if (r.activityInfo != null && !"android".equals(r.activityInfo.packageName)) h.add(r.activityInfo.packageName);
            } catch (RuntimeException ignored) { }
            h.add("com.sec.android.app.launcher");
            homes = h;
        }
        return homes.contains(pkg);
    }

    /** كل العناصر في نوافذ الشاشة الرئيسية. */
    private List<AccessibilityNodeInfo> homeNodes() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null && isHome(r.getPackageName().toString())) walk(r, out, 0);
            }
        } catch (RuntimeException ignored) { }
        return out;
    }

    String homePackage() {
        if (homeOverride != null) return homeOverride;
        try {
            android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (r != null && r.activityInfo != null) return r.activityInfo.packageName;
        } catch (RuntimeException ignored) { }
        return "com.sec.android.app.launcher";
    }

    /**
     * يلقى أيقونة «أمر» في الشاشة الرئيسية بنفس الطريقة اللي يقرا بيها TalkBack الأيقونات،
     * ويرجع مربع الصورة نفسها (بدون الاسم اللي تحتها). null لو ما لقاهاش.
     */
    /** كل أيقونات «أمر» الظاهرة: {الوصف الكامل، المربع}. ممكن تكون أكثر من وحدة (الاختصار + اقتراحات التطبيقات). */
    List<Object[]> findIcons(String label) {
        String want = Cmd.norm(label);
        List<Object[]> out = new ArrayList<>();
        for (AccessibilityNodeInfo n : homeNodes()) {
            if (!n.isVisibleToUser()) continue;
            String l = Cmd.norm(label(n));
            if (!(l.equals(want) || l.startsWith(want + " ") || l.endsWith(" " + want) || l.equals(want + " " + want))) continue;
            android.graphics.Rect r = new android.graphics.Rect();
            n.getBoundsInScreen(r);
            if (r.width() <= 0 || r.height() <= 0) continue;
            boolean inside = false;
            for (Object[] o : out) { android.graphics.Rect q = (android.graphics.Rect) o[1]; if (q.contains(r) || r.contains(q)) { inside = true; if (r.width() < q.width()) { o[1] = r; o[0] = l; } } }
            if (!inside) out.add(new Object[]{l, r});
        }
        for (Object[] o : out) o[1] = iconFromCell((android.graphics.Rect) o[1]);
        return out;
    }

    static String eventLabel(AccessibilityEvent e) {
        StringBuilder t = new StringBuilder();
        for (CharSequence x : e.getText()) t.append(x).append(' ');
        if (e.getContentDescription() != null) t.append(e.getContentDescription());
        return Cmd.norm(t.toString());
    }

    android.graphics.Rect findIcon(String label) {
        String want = Cmd.norm(label);
        AccessibilityNodeInfo best = null;
        for (AccessibilityNodeInfo n : homeNodes()) {
            if (!n.isVisibleToUser()) continue;
            String l = Cmd.norm(label(n));
            if (l.isEmpty()) continue;
            boolean hit = l.equals(want) || l.startsWith(want + " ") || l.endsWith(" " + want) || l.equals(want + " " + want);
            if (!hit) continue;
            android.graphics.Rect r = new android.graphics.Rect();
            n.getBoundsInScreen(r);
            if (r.width() <= 0 || r.height() <= 0) continue;
            if (best == null) best = n;
            else {
                android.graphics.Rect b = new android.graphics.Rect();
                best.getBoundsInScreen(b);
                if (r.width() * r.height() < b.width() * b.height()) best = n; // الأصغر = الأيقونة نفسها مش الصفحة
            }
        }
        if (best == null) return null;
        android.graphics.Rect b = new android.graphics.Rect();
        best.getBoundsInScreen(b);
        // لو فيه عنصر داخلي مربع (صورة الأيقونة) ناخذه بالضبط
        android.graphics.Rect sq = null;
        List<AccessibilityNodeInfo> kids = new ArrayList<>();
        walk(best, kids, 0);
        for (AccessibilityNodeInfo k : kids) {
            if (k == best) continue;
            android.graphics.Rect r = new android.graphics.Rect();
            k.getBoundsInScreen(r);
            float ratio = r.height() == 0 ? 0 : r.width() / (float) r.height();
            if (ratio > 0.8f && ratio < 1.25f && r.width() > b.width() * 0.4f && (sq == null || r.width() > sq.width())) sq = r;
        }
        if (sq != null) return sq;
        return iconFromCell(b);
    }

    /** خلية الأيقونة (صورة + اسم تحتها) → مربع الصورة. */
    static android.graphics.Rect iconFromCell(android.graphics.Rect b) {
        int bw = b.width(), bh = b.height();
        if (bh <= bw * 1.1f) {
            // الخلية تقريباً مربعة: الصورة تاخذ أغلبها
            int s = (int) (Math.min(bw, bh) * 0.82f);
            return new android.graphics.Rect(b.centerX() - s / 2, b.centerY() - s / 2, b.centerX() + s / 2, b.centerY() + s / 2);
        }
        int s = (int) Math.min(bw * 0.74f, bh * 0.62f);
        int label = (int) (bh * 0.24f);
        int top = b.top + Math.max(0, (bh - label - s) / 2);
        return new android.graphics.Rect(b.centerX() - s / 2, top, b.centerX() + s / 2, top + s);
    }

    // ------------------------------------------------ متفرقات

    boolean global(int action) { return performGlobalAction(action); }

    /** يفتح شاشة من الخدمة (يسمح بيها أندرويد لأن الخدمة مربوطة بالنظام وشريط التنفيذ ظاهر). */
    boolean launch(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** اسم التطبيق اللي قدام توا. */
    String foreground() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
    }
}
