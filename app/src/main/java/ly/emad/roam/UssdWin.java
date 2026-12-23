package ly.emad.roam;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * نافذة قوائم الشركة (USSD) متاع سامسونج: لما الكود يرد بقائمة، سامسونج تفتحها في نافذتها هي وما تعطيهاش للتطبيق.
 * حارس (بإذن إمكانية الوصول اللي مشغّل للقفل) يقرا نص النافذة تحت غطاء، ويرجّعه لـ«رصيد»، وبعدين يسكّرها بـ«إلغاء».
 * لو فيه «replay» (أرقام خيارات)، يكتبهم في النافذة واحد واحد ويضغط «إرسال»، ويقرا الرد الأخير.
 * ما يلمس إلا نافذة فيها خانة رد وزر إرسال ولا رسالة من تطبيق الهاتف، ووقت ما «رصيد» طالب كود بس.
 */
public final class UssdWin {
    private UssdWin() { }

    public interface Got { void got(String text, boolean menu); }

    private static volatile Got pending;
    private static final List<String> replay = Collections.synchronizedList(new ArrayList<>());
    private static volatile long armedAt;
    private static volatile String lastSig;
    private static long lastAction;
    /** للاختبار: نقبلوا نوافذ من تطبيقنا (النافذة المقلّدة). */
    public static volatile boolean allowOwnForTest;
    /** للاختبار: كم مرة قرينا نافذة، وكم مرة سكّرناها، وشن كتبنا. */
    public static volatile int reads, closes;
    public static final List<String> typed = Collections.synchronizedList(new ArrayList<>());

    private static final Handler h = new Handler(Looper.getMainLooper());

    static final String[] PHONE_PKGS = {"com.android.phone", "com.samsung.android.app.telephonyui", "com.samsung.android.incallui",
            "com.android.server.telecom", "com.samsung.android.dialer", "com.android.stk", "com.samsung.android.app.ussd"};
    static final String[] SEND = {"إرسال", "ارسال", "Send", "SEND", "Reply", "رد", "Answer"};
    static final String[] CLOSE = {"إلغاء", "الغاء", "Cancel", "CANCEL", "موافق", "OK", "حسنًا", "حسناً", "حسنا", "Dismiss", "إغلاق", "اغلاق"};

    /** حارس يقدر يقرا نافذة الشركة؟ (خدمة إمكانية الوصول شغالة) */
    public static boolean ready(Context c) { Boolean f = forceReady; return f != null ? f : GuardService.self != null; }

    /** للاختبار: نقرروا إذا حارس يقرا نافذة الشركة ولا لا، بغض النظر عن الخدمة. */
    public static volatile Boolean forceReady;

    /** نستنوا نافذة الشركة: لما تبان نقروها ونرجّعو نصها. picks: أرقام نكتبوها فيها بالترتيب قبل ما نقروا. */
    public static void arm(Got g, List<String> picks) {
        pending = g;
        replay.clear();
        if (picks != null) replay.addAll(picks);
        armedAt = SystemClock.elapsedRealtime();
        lastSig = null;
        poll();
    }

    public static void disarm() { pending = null; replay.clear(); }

    public static boolean armed() { return pending != null; }

    private static final Runnable pollR = UssdWin::poll;

    private static void poll() {
        if (pending == null) return;
        GuardService s = GuardService.self;
        if (s != null) scan(s);
        if (pending != null && SystemClock.elapsedRealtime() - armedAt < 60_000) { h.removeCallbacks(pollR); h.postDelayed(pollR, 250); }
    }

    /** من GuardService مع كل حدث نافذة. */
    static void onEvent(GuardService s) { if (pending != null) h.post(() -> scan(s)); }

    private static final class Win {
        AccessibilityNodeInfo input, send, close;
        final List<String> lines = new ArrayList<>();
    }

    private static void scan(GuardService s) {
        Got g = pending;
        if (g == null) return;
        if (SystemClock.elapsedRealtime() - lastAction < 350) return;   // النافذة تتبدّل بعد ضغطة: نستنوا
        Win w = find(s);
        if (w == null) return;
        String text = String.join("\n", w.lines).trim();
        String sig = text + "|" + (w.input != null);
        if (sig.equals(lastSig)) return;
        lastSig = sig;
        s.ussdCover(900);
        if (w.input != null && w.send != null && !replay.isEmpty()) {
            String n = replay.remove(0);
            Bundle a = new Bundle();
            a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, n);
            w.input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
            typed.add(n);
            lastAction = SystemClock.elapsedRealtime();
            h.postDelayed(() -> { click(s, w.send); lastAction = SystemClock.elapsedRealtime(); lastSig = null; }, 120);
            return;
        }
        if (text.isEmpty()) return;
        reads++;
        pending = null;
        replay.clear();
        // نسكّروا النافذة (إلغاء ولا موافق) باش ما تقعدش قدامك
        if (w.close != null) { click(s, w.close); closes++; }
        else s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        lastAction = SystemClock.elapsedRealtime();
        g.got(text, w.input != null);
    }

    private static Win find(GuardService s) {
        List<AccessibilityWindowInfo> ws;
        try { ws = s.getWindows(); } catch (RuntimeException e) { return null; }
        for (AccessibilityWindowInfo wi : ws) {
            if (wi.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            AccessibilityNodeInfo r = wi.getRoot();
            if (r == null || r.getPackageName() == null) continue;
            String pkg = r.getPackageName().toString();
            boolean own = pkg.equals(s.getPackageName());
            if (own && !(allowOwnForTest && hasTag(r))) continue;
            boolean phone = false;
            for (String p : PHONE_PKGS) if (pkg.equals(p)) phone = true;
            Win w = new Win();
            walk(r, w, 0);
            // نافذة الشركة: خانة رد وزر إرسال، ولا رسالة من تطبيق الهاتف بزر موافق/إلغاء
            boolean menu = w.input != null && w.send != null;
            boolean msg = (phone || own) && w.close != null && !w.lines.isEmpty();
            if (menu && (phone || own || looksUssd(w))) return w;
            if (msg) return w;
        }
        return null;
    }

    /** النافذة المقلّدة متاع الاختبار (وصفها fake_ussd)، لين 8 مستويات تحت الجذر. */
    private static boolean hasTag(AccessibilityNodeInfo r) { return hasTag(r, 0); }

    private static boolean hasTag(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 8) return false;
        CharSequence d = n.getContentDescription();
        if (d != null && d.toString().contains("fake_ussd")) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (hasTag(n.getChild(i), depth + 1)) return true;
        return false;
    }

    /** قائمة شركة: سطور مرقمة («1.الرصيد») في نافذة فيها خانة وزر إرسال. */
    private static boolean looksUssd(Win w) {
        int n = 0;
        for (String l : w.lines) for (String x : l.split("\n")) if (x.trim().matches("^\\d{1,2}\\s*[.\\-)\u066B:].*")) n++;
        return n >= 2;
    }

    private static void walk(AccessibilityNodeInfo n, Win w, int depth) {
        if (n == null || depth > 30) return;
        CharSequence cls = n.getClassName();
        String c = cls == null ? "" : cls.toString();
        CharSequence t = n.getText();
        String s = t == null ? "" : GuardService.norm(t);
        if (c.endsWith("EditText") || n.isEditable()) { if (w.input == null) w.input = n; }
        else if (c.endsWith("Button") || (n.isClickable() && s.length() > 0 && s.length() < 14)) {
            if (match(s, SEND)) w.send = n;
            else if (match(s, CLOSE)) w.close = n;
            else if (s.length() > 0 && !n.isClickable()) w.lines.add(raw(t));
        } else if (s.length() > 0) {
            w.lines.add(raw(t));
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), w, depth + 1);
    }

    /** النص كما هو بسطوره (بلا علامات الاتجاه الخفية). */
    private static String raw(CharSequence t) {
        return t.toString().replaceAll("[\u200E\u200F\u202A-\u202E\u2066-\u2069\u061C\uFEFF]", "").trim();
    }

    private static boolean match(String s, String[] words) {
        String x = s.toLowerCase(Locale.ROOT);
        for (String w : words) if (x.equals(w.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    private static void click(GuardService s, AccessibilityNodeInfo n) {
        AccessibilityNodeInfo c = n;
        for (int up = 0; up < 5 && c != null && !c.isClickable(); up++) c = c.getParent();
        if (c != null) c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
