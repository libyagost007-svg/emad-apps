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

    /** كل طلب يجلب العنصر وإخوته معًا (حتى 50): قائمة طويلة تُقرأ في طلبات قليلة بدل طلب لكل سطر. */
    private static AccessibilityNodeInfo child(AccessibilityNodeInfo n, int i) {
        return Build.VERSION.SDK_INT < 33 ? n.getChild(i) : n.getChild(i, AccessibilityNodeInfo.FLAG_PREFETCH_SIBLINGS
                | AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID);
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
        for (int i = 0; i < n.getChildCount(); i++) walk(child(n, i), f, busy, button, depth + 1);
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
        private static final long FULL_MS = 1000;
        private Retry.Found last;
        private long at;
        /** عدد القراءات الكاملة والسريعة (للقياس). */
        static volatile int full, quick;
        /** زمن آخر قراءة كاملة. */
        static volatile long cost;

        Retry.Found look(Windows w, String pkg, String busy, String button, boolean fast) {
            long now = SystemClock.elapsedRealtime();
            if (fast && last != null && now - at < FULL_MS && same(busy, button)) {
                quick++;
                Retry.Found f = new Retry.Found();
                f.busy = true; f.button = last.button; f.message = last.message; f.target = last.target; f.nodes = last.nodes;
                f.text.append(last.text);
                f.off = !on((AccessibilityNodeInfo) f.button) || !on((AccessibilityNodeInfo) f.target);
                return f;
            }
            full++;
            last = scan(w.now(), pkg, busy, button);
            at = now;
            cost = SystemClock.elapsedRealtime() - now;
            return last;
        }

        private boolean same(String busy, String button) {
            if (!last.busy || last.button == null || last.message == null) return false;
            AccessibilityNodeInfo b = (AccessibilityNodeInfo) last.button, m = (AccessibilityNodeInfo) last.message, t = (AccessibilityNodeInfo) last.target;
            return b.refresh() && b.isVisibleToUser() && (Logic.isButtonAny(b.getText(), button) || Logic.isButtonAny(b.getContentDescription(), button))
                    && (m == b || m.refresh() && m.isVisibleToUser() && (Logic.hasAny(m.getText(), busy) || Logic.hasAny(m.getContentDescription(), busy)))
                    && (t == b || t == null || t.refresh());
        }
    }

    /** أمر نقر على الزر أو أقرب حاوية قابلة للنقر. */
    static boolean click(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent())
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }
}
