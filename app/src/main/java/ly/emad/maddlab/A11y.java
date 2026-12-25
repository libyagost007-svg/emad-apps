package ly.emad.maddlab;
import android.accessibilityservice.AccessibilityService; import android.view.accessibility.AccessibilityEvent;
public class A11y extends AccessibilityService {
    @Override protected void onServiceConnected() { Host.a11y = new Host(this, true); L.i("A11Y up"); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { } @Override public void onInterrupt() { }
    @Override public boolean onUnbind(android.content.Intent i) { if (Host.a11y != null) Host.a11y.off(); Host.a11y = null; L.i("A11Y down"); return false; }
}
