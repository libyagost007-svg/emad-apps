package ly.emad.zooprobe;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import org.json.JSONArray;
import org.json.JSONObject;

/** The costly route: the page's own words, read once when a number field opens. */
public class Reader extends AccessibilityService {
    static Reader me;
    @Override protected void onServiceConnected() { me = this; if (android.os.Build.VERSION.SDK_INT >= 33) setCacheEnabled(false);
        android.os.HandlerThread w = new android.os.HandlerThread("read"); w.start(); own = new Handler(w.getLooper()); Log.i("PROBE", "reader on"); }
    @Override public boolean onUnbind(android.content.Intent i) { me = null; return false; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    /** Tries until the field and some words are there: 0, 60, 120 … ms after the field opened. */
    static void ask(long t, Handler h, String pkg) { if (me != null) { Reader m = me; m.own.removeCallbacksAndMessages(null); m.own.post(() -> { m.pkg = pkg; m.was = null; m.look(t, m.own, 0); }); } }
    private String pkg, was;
    private Handler own;
    private StringBuilder note;
    private boolean trust;
    

    private void look(long t, Handler h, int n) {
        JSONArray words = new JSONArray();
        Rect f = null;
        note = new StringBuilder();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                note.append("w").append(w.getId()).append(w.isFocused() ? "F" : "").append(w.isActive() ? "A" : "").append(r == null ? " null;" : " " + r.getPackageName() + " kids " + r.getChildCount() + (r.isVisibleToUser() ? " v;" : " hidden;"));
                if (r == null || !pkg.contentEquals(String.valueOf(r.getPackageName()))) continue;
                // the phone can call a whole page in front hidden just after it opens: then its flag says nothing, and the place on the screen decides
                trust = r.isVisibleToUser();
                AccessibilityNodeInfo x = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (x != null && x.isEditable() && f == null) { f = new Rect(); x.getBoundsInScreen(f); }
                walk(r, words, 0);
            }
        } catch (Throwable e) { note.append("error ").append(e); }
        // the same page read twice, 250 ms apart: one read can catch a page that is still being drawn
        String now = f == null || words.length() == 0 ? null : f.flattenToString() + words;
        if ((now == null || !now.equals(was)) && n < 14) { was = now; h.postDelayed(() -> look(t, h, n + 1), now == null ? 150 : 250); return; }
        if (now == null || !now.equals(was)) words = new JSONArray();
        try { Log.i("PROBE", new JSONObject().put("read", SystemClock.uptimeMillis() - t).put("note", note.toString()).put("tries", n).put("field", f == null ? "-" : f.flattenToString()).put("words", words).toString()); } catch (Exception ignored) { }
    }

    private void walk(AccessibilityNodeInfo n, JSONArray out, int deep) throws Exception {
        if (n == null) { note.append("nullchild@").append(deep).append(';'); return; }
        if (deep > 40) return;
        CharSequence s = n.getText() != null ? n.getText() : n.getContentDescription();
        if (s != null && s.length() > 0 && !n.isEditable() && trust && !n.isVisibleToUser()) note.append("hidden ").append(s).append(';');
        if (s != null && s.length() > 0 && !n.isEditable() && (n.isVisibleToUser() || !trust)) {
            Rect r = new Rect(); n.getBoundsInScreen(r);
            out.put(new JSONObject().put("s", s.toString()).put("r", r.flattenToString()).put("b", n.isClickable()));
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, deep + 1);
    }
}
