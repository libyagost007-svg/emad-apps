package ly.emad.retry;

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
            if (Logic.hasAny(t, busy) || Logic.hasAny(d, busy)) f.busy = true;
            if (f.button == null && (Logic.isButtonAny(t, button) || Logic.isButtonAny(d, button))) { f.button = n; f.off = !enabled(n); }
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), f, busy, button, depth + 1);
    }

    /** الزر نفسه وحاويته القابلة للنقر غير معطّلين. */
    private static boolean enabled(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent()) {
            if (!n.isEnabled()) return false;
            if (n.isClickable()) return true;
        }
        return true;
    }

    /** أمر نقر على الزر أو أقرب حاوية قابلة للنقر. */
    static boolean click(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent())
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }
}
