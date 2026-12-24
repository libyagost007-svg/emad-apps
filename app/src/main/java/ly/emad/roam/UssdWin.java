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

    /** قائمة قدامنا: يرجّع «رقم|اسم الخيار» نكتبوه في نفس النافذة، ولا null لو نقروها ونسكّروها زي ما هي. */
    public interface Chooser { String pick(String menu); }

    /** النص اللي يرجع لو القائمة وقت الكتابة مش هي اللي اختار منها (الشركة غيّرتها): ما كتبناش فيها شي. */
    public static final String CHANGED = "\u0001changed";

    private static volatile Got pending;
    private static final List<String> replay = Collections.synchronizedList(new ArrayList<>());
    private static volatile Chooser chooser;
    private static volatile long armedAt;
    private static volatile String lastSig;
    /** النافذة اللي كتبنا فيها توا: ما نعاودوش نقروها لين تتبدّل (ولا تعدّي 2.5 ثانية). */
    private static String typedSig;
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
    public static void arm(Got g, List<String> picks) { arm(g, picks, false); }

    /** آخر نافذة قريناها، ولو ما تسكّرتش قبل الكود الجاي: مش رد عليه (24 ديسمبر: قائمة *000*0# انقرت كأنها رد *000#). */
    private static String lastFinal, stale;
    private static long stalePress;
    static final long STALE_MS = 4000;

    /** cover: الطلب من الهاتف، نغطّوا من أول ما يبدا (النافذة تطلع فوق أي حاجة). picks: «رقم» ولا «رقم|اسم الخيار». */
    public static void arm(Got g, List<String> picks, boolean cover) { arm(g, picks, cover, null); }

    public static void arm(Got g, List<String> picks, boolean cover, Chooser ch) {
        stopClosing();
        chooser = ch;
        typedSig = null;
        pending = g;
        replay.clear();
        if (picks != null) replay.addAll(picks);
        armedAt = SystemClock.elapsedRealtime();
        lastSig = null;
        GuardService s = GuardService.self;
        if (s != null) s.listen();          // الأحداث تشتغل بس وقت نستنوا نافذة الشركة
        if (cover && s != null) s.ussdCover(9000);
        poll();
    }

    public static void disarm() { pending = null; chooser = null; replay.clear(); }

    public static boolean armed() { return pending != null; }

    // ------------------------------------------------------------------ قداش ردت الشركة، وقداش وقتنا نحنا
    private static long askedAt, opMs;

    /** نبدو حساب جديد (قراءة خط). */
    public static void meterReset() { askedAt = 0; opMs = 0; }

    /** الكود انطلب ولا الخيار انبعت: من توا نستنوا في الشركة. */
    public static void asked() {
        askedAt = SystemClock.elapsedRealtime();
        GuardService s = GuardService.self;
        if (s != null) s.readAsked();
    }

    /** الشركة ردت (ولا بطلنا نستنوا). */
    public static void answered() {
        if (askedAt == 0) return;
        opMs += SystemClock.elapsedRealtime() - askedAt;
        askedAt = 0;
        GuardService s = GuardService.self;
        if (s != null) s.readAnswered();
    }

    /** فيه طلب عند الشركة ما ردتش عليه؟ */
    public static boolean waitingReply() { return askedAt != 0; }

    /** كم من وقت القراءة كان انتظار رد الشركة. */
    public static long operatorMs() { return opMs; }

    // ------------------------------------------------------------------ لين تتسكّر نافذة الشركة
    private static Runnable closeTick;

    public static boolean closing() { return closeTick != null; }

    private static void stopClosing() { Runnable t = closeTick; closeTick = null; if (t != null) h.removeCallbacks(t); }

    /** ينادي then أول ما نافذة الشركة تختفي من الشاشة (بدل انتظار ثابت)، وعلى الأكثر بعد max. */
    public static void whenClosed(Runnable then, long max) { close(then, max, false, 0); }

    /**
     * إيقاف وسط الطلب ولا الشركة ما ردتش: نضغطوا «إلغاء» في نافذة «جارٍ تشغيل رمز USSD» (هذا يوقف الطلب)،
     * ونسكّروا نافذة الشركة لو طلعت بعدها، باش ما تقعدش قدامه. grace: قداش نستنوا نافذة لو ما فيش شي ظاهر.
     */
    public static void drain(Runnable then, long grace, long max) { close(then, max, true, grace); }

    private static void close(Runnable then, long max, boolean press, long grace) {
        stopClosing();
        final long t0 = SystemClock.elapsedRealtime();
        final long[] gone = {0};
        final boolean[] seen = {!press};
        final long[] pressed = {0};
        closeTick = new Runnable() {
            @Override public void run() {
                if (closeTick != this) return;
                GuardService s = GuardService.self;
                long now = SystemClock.elapsedRealtime();
                Win w = s == null ? null : find(s, true);
                if (w != null) {
                    seen[0] = true;
                    gone[0] = 0;
                    // ومع التسكير العادي: لو نافذة الرد قاعدة بعد نص ثانية، الضغطة ما وصلتش، نعاودوها
                    boolean again = press || now - t0 > 500 && !w.progress && !waiting(w);
                    if (again && w.close != null && now - pressed[0] > 500) { pressed[0] = now; click(s, w.close); closes++; }
                } else if (gone[0] == 0) gone[0] = now;
                // مختفية مرتين ورا بعض: صح تسكّرت (ومع الإيقاف نستنوا شوية، نافذة الشركة ممكن تطلع بعد الإلغاء)
                boolean done = gone[0] > 0 && (seen[0] ? now - gone[0] >= (press ? 700 : 80) : now - t0 >= grace);
                if (done || now - t0 >= max || s == null) {
                    closeTick = null;
                    stale = !press && w != null ? lastFinal : null;
                    then.run();
                    return;
                }
                h.postDelayed(this, 40);
            }
        };
        GuardService s = GuardService.self;
        if (s != null) s.listen();
        h.post(closeTick);
    }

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
        boolean progress;
        final List<String> lines = new ArrayList<>();
    }

    private static void scan(GuardService s) {
        Got g = pending;
        if (g == null) return;
        if (SystemClock.elapsedRealtime() - lastAction < 350) return;   // النافذة تتبدّل بعد ضغطة: نستنوا
        Win w = find(s);
        if (w == null) { stale = null; return; }
        String text = String.join("\n", w.lines).trim();
        String sig = text + "|" + (w.input != null);
        long now = SystemClock.elapsedRealtime();
        if (sig.equals(stale) && now - armedAt < STALE_MS) {
            // نافذة الرد اللي قبله مازالت قدامنا: نسكّروها ونستنوا رد الكود الجديد
            if (w.close != null && now - stalePress > 500) { stalePress = now; click(s, w.close); closes++; }
            return;
        }
        stale = null;
        if (sig.equals(lastSig)) return;
        if (sig.equals(typedSig) && SystemClock.elapsedRealtime() - lastAction < 2500) return;   // مازالت النافذة اللي كتبنا فيها
        typedSig = null;
        lastSig = sig;
        answered();
        s.ussdCover(900);
        Chooser ch = chooser;
        if (w.input != null && w.send != null && replay.isEmpty() && ch != null) {
            // الخيار اللي نبوه في القائمة اللي قدامنا: نكتبوه فيها على طول، بلا ما نسكّروها ونعاودوا نطلبوا الكود
            String p = ch.pick(text);
            if (p != null) replay.add(p);
        }
        if (w.input != null && w.send != null && !replay.isEmpty()) {
            String p = replay.remove(0);
            int bar = p.indexOf('|');
            String n = bar < 0 ? p : p.substring(0, bar);
            String want = bar < 0 ? null : p.substring(bar + 1);
            if (want != null && !hasOption(text, n, want)) {
                // القائمة تغيّرت عن اللي اخترت منها: ما نكتبوش رقم ممكن يختار حاجة ثانية
                pending = null;
                chooser = null;
                replay.clear();
                if (w.close != null) { click(s, w.close); closes++; }
                else s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                lastAction = SystemClock.elapsedRealtime();
                g.got(CHANGED, true);
                return;
            }
            Bundle a = new Bundle();
            a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, n);
            w.input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
            typed.add(n);
            lastAction = SystemClock.elapsedRealtime();
            typedSig = sig;
            h.postDelayed(() -> { if (pending == null) return; click(s, w.send); lastAction = SystemClock.elapsedRealtime(); lastSig = null; asked(); }, 120);
            return;
        }
        if (text.isEmpty()) return;
        lastFinal = sig;
        reads++;
        pending = null;
        chooser = null;
        replay.clear();
        // نسكّروا النافذة (إلغاء ولا موافق) باش ما تقعدش قدامك
        if (w.close != null) { click(s, w.close); closes++; }
        else s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        lastAction = SystemClock.elapsedRealtime();
        g.got(text, w.input != null);
    }

    private static Win find(GuardService s) { return find(s, false); }

    /** waitToo: حتى نافذة «جارٍ تشغيل رمز USSD» تتحسب (وقت نستنوا التسكير ولا نوقفوا). */
    private static Win find(GuardService s, boolean waitToo) {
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
            // «جارٍ تشغيل رمز USSD…»: نافذة انتظار بزر إلغاء، ما نلمسوهاش (الإلغاء يوقف الطلب)
            if (w.progress || waiting(w)) { if (waitToo && (phone || own)) return w; continue; }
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

    private static boolean waiting(Win w) {
        String t = String.join(" ", w.lines).toLowerCase(Locale.ROOT);
        return w.input == null && (t.contains("جار") || t.contains("جاري") || t.contains("ussd code running") || t.contains("running ussd")
                || t.contains("mmi code started") || t.contains("بدء رمز"));
    }

    /** في القائمة سطر «n. الاسم» بنفس الاسم اللي اختار منه؟ */
    static boolean hasOption(String text, String n, String label) {
        String want = flat(label);
        for (String line : text.split("\n")) {
            String x = digits(line).trim();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})\\s*[.\\-)\u066B:]\\s*(.*)$").matcher(x);
            if (m.find() && m.group(1).equals(n) && flat(m.group(2)).equals(want)) return true;
        }
        return false;
    }

    private static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '\u0660' && ch <= '\u0669') b.append((char) ('0' + ch - '\u0660'));
            else if (ch >= '\u06F0' && ch <= '\u06F9') b.append((char) ('0' + ch - '\u06F0'));
            else b.append(ch);
        }
        return b.toString();
    }

    /** للمقارنة بس: حروف وأرقام، بلا مسافات ولا علامات (الاسم نفسه مهما تغيّر شكل الكتابة). */
    static String flat(String s) {
        return digits(s).replaceAll("[^\\p{L}\\p{N}]", "");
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
        if (c.endsWith("ProgressBar")) w.progress = true;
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
