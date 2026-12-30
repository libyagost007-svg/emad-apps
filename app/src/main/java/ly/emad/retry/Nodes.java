package ly.emad.retry;

import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** قراءة نوافذ التطبيق المستهدف وحده؛ نوافذ بقية التطبيقات لا تُقرأ نصوصها. */
final class Nodes {
    private Nodes() {}

    static Retry.Found scan(List<AccessibilityWindowInfo> windows, String pkg, String busy, String button) {
        Retry.Found f = new Retry.Found();
        if (windows != null) for (AccessibilityWindowInfo w : windows) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && pkg.contentEquals(String.valueOf(r.getPackageName()))) walk(r, f, busy, button, 0);
        }
        return f;
    }

    private static void walk(AccessibilityNodeInfo n, Retry.Found f, String busy, String button, int depth) {
        if (n == null || depth > 60 || f.nodes > 3000) return;
        f.nodes++;
        if (n.isVisibleToUser()) {
            CharSequence t = n.getText(), d = n.getContentDescription();
            if (t != null && t.length() > 0) f.text.append(t).append(" | ");
            else if (d != null && d.length() > 0) f.text.append(d).append(" | ");
            if (!f.busy && (Logic.hasAny(t, busy) || Logic.hasAny(d, busy))) { f.busy = true; f.message = n; }
            if (f.button == null && (Logic.isButtonAny(t, button) || Logic.isButtonAny(d, button))) { f.button = n; f.target = target(n); f.off = !on(n) || !on((AccessibilityNodeInfo) f.target); }
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), f, busy, button, depth + 1);
    }

    /** الزر نفسه أو أقرب حاوية قابلة للنقر حوله. */
    private static AccessibilityNodeInfo target(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n;
        for (int i = 0; p != null && i < 5; i++, p = p.getParent()) if (p.isClickable()) return p;
        return n;
    }

    private static boolean on(AccessibilityNodeInfo n) { return n.isEnabled(); }

    interface Windows { List<AccessibilityWindowInfo> now(); }

    /**
     * قراءة الشاشة كاملة تثقل مع كثرة العناصر (ربع ثانية لصفحة فيها 300 عنصر)، فتبطّئ الزمن القصير وتستهلك المعالج.
     * لذلك بين قراءة كاملة وأخرى نعيد فحص الرسالة والزر وحدهما ما داما كما كانا.
     */
    static final class Eye {
        private Retry.Found last;
        private long at, took;
        /** آخر رسالة وزر ظهرا، بنصّيهما كما كتبهما التطبيق. */
        private Retry.Found shown;
        private String buttonText, messageText;
        /** عدد القراءات الكاملة والسريعة، وزمن آخر قراءة كاملة (للقياس). */
        static volatile int full, quick;
        static volatile long cost;

        Retry.Found look(Windows w, String pkg, String busy, String button, boolean fast) {
            long now = SystemClock.elapsedRealtime();
            if (fast && last != null) {
                boolean there = last.busy && last.button != null;
                // كلما ثقلت القراءة الكاملة تباعدت، بحد يبقي تغيّر الشاشة ملحوظًا
                if (there && now - at < clamp(took * 10, 1000, 2500) && same(busy, button)) {
                    quick++;
                    return last = again(last, (AccessibilityNodeInfo) last.button, (AccessibilityNodeInfo) last.message, (AccessibilityNodeInfo) last.target);
                }
                // اختفت الرسالة وننتظر الرد: نسأل التطبيق عن نصّي الزر والرسالة وحدهما
                if (!there && shown != null && now - at < clamp(took * 3, 250, 1500)) {
                    quick++;
                    Retry.Found f = find(w.now(), pkg);
                    if (f != null) return last = f;
                    f = new Retry.Found();
                    f.glance = true;
                    f.nodes = last.nodes;
                    return f;
                }
            }
            full++;
            last = scan(w.now(), pkg, busy, button);
            at = SystemClock.elapsedRealtime();
            cost = took = at - now;
            if (last.busy && last.button != null) {
                shown = last;
                buttonText = words((AccessibilityNodeInfo) last.button);
                messageText = words((AccessibilityNodeInfo) last.message);
            }
            return last;
        }

        private static long clamp(long v, long least, long most) { return Math.max(least, Math.min(most, v)); }

        private static String words(AccessibilityNodeInfo n) {
            CharSequence t = n.getText();
            return String.valueOf(t != null && t.length() > 0 ? t : n.getContentDescription());
        }

        private static Retry.Found again(Retry.Found old, AccessibilityNodeInfo b, AccessibilityNodeInfo m, AccessibilityNodeInfo t) {
            Retry.Found f = new Retry.Found();
            f.busy = true; f.button = b; f.message = m; f.target = t; f.nodes = old.nodes;
            f.text.append(old.text);
            f.off = !on(b) || !on(t);
            return f;
        }

        /** البحث يجري داخل التطبيق نفسه، فيأتي الجواب في طلبين مهما طالت الصفحة. */
        private Retry.Found find(List<AccessibilityWindowInfo> windows, String pkg) {
            if (windows != null) for (AccessibilityWindowInfo w : windows) {
                AccessibilityNodeInfo r = Build.VERSION.SDK_INT >= 33 ? w.getRoot(0) : w.getRoot();
                if (r == null || !pkg.contentEquals(String.valueOf(r.getPackageName()))) continue;
                AccessibilityNodeInfo b = visible(r, buttonText);
                AccessibilityNodeInfo m = b == null ? null : visible(r, messageText);
                if (m != null) return again(shown, b, m, target(b));
            }
            return null;
        }

        private static AccessibilityNodeInfo visible(AccessibilityNodeInfo root, String text) {
            List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByText(text);
            if (l != null) for (AccessibilityNodeInfo n : l) if (n != null && n.isVisibleToUser() && text.equals(words(n))) return n;
            return null;
        }

        private boolean same(String busy, String button) {
            if (last.message == null) return false;
            AccessibilityNodeInfo b = (AccessibilityNodeInfo) last.button, m = (AccessibilityNodeInfo) last.message, t = (AccessibilityNodeInfo) last.target;
            return b.refresh() && b.isVisibleToUser() && (Logic.isButtonAny(b.getText(), button) || Logic.isButtonAny(b.getContentDescription(), button))
                    && (m == b || m.refresh() && m.isVisibleToUser() && (Logic.hasAny(m.getText(), busy) || Logic.hasAny(m.getContentDescription(), busy)))
                    && (t == b || t.refresh());
        }
    }

    /** أمر نقر على الزر أو أقرب حاوية قابلة للنقر. */
    static boolean click(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent())
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }
}
