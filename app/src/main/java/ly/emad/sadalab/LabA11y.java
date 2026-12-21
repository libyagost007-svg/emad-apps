package ly.emad.sadalab;
import android.accessibilityservice.AccessibilityService; import android.content.*; import android.view.accessibility.AccessibilityEvent;
public class LabA11y extends AccessibilityService {
    private BroadcastReceiver rx;
    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        rx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { Probe.runAsync(LabA11y.this, "a11y", i); } };
        registerReceiver(rx, new IntentFilter("ly.emad.sadalab.REC_A11Y"), Context.RECEIVER_EXPORTED);
        Probe.log("a11y connected");
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() { try { unregisterReceiver(rx); } catch (Exception ignore) {} super.onDestroy(); }
}
