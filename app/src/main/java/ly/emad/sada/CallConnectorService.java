package ly.emad.sada;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * خدمة الإتاحة («الموصّل») — نفس معمارية Cube ACR Helper.
 * وجودها مُفعّلة يُعفي التطبيق من كتم الميكروفون أثناء المكالمة،
 * فيلتقط AudioRecord صوت المكالمة (الطرفين) كتطبيق عادي بلا روت/shell.
 * لا تسجّل بنفسها — التسجيل يبقى في MicService/CallEngine داخل نفس التطبيق.
 */
public class CallConnectorService extends AccessibilityService {

    public static volatile boolean connected = false;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        try { MicService.start(this); } catch (Throwable ignore) {}
        try { Diag.log(this, "موصّل", "خدمة الإتاحة مفعّلة — إعفاء كتم المايك نشط"); } catch (Throwable ignore) {}
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // الحضور النشط هو ما يمنح الإعفاء من الكتم. ونراقب شاشة المكالمة الصادرة لنعرف لحظة رد الطرف الثاني.
        try { CallWatch.onEvent(this, event); } catch (Throwable ignore) {}
    }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        connected = false;
        try { MicService.loudIfNoConnector(); } catch (Throwable ignore) {}
        return super.onUnbind(intent);
    }

    /** هل خدمة الإتاحة مفعّلة في إعدادات النظام؟ */
    public static boolean isEnabled(android.content.Context ctx) {
        try {
            String flat = android.provider.Settings.Secure.getString(
                    ctx.getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (flat == null) return false;
            String me = ctx.getPackageName() + "/" + CallConnectorService.class.getName();
            String me2 = ctx.getPackageName() + "/.CallConnectorService";
            return flat.contains(me) || flat.contains(me2);
        } catch (Throwable t) { return false; }
    }
}
