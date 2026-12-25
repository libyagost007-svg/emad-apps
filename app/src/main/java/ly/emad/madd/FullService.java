package ly.emad.madd;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.accessibility.AccessibilityEvent;

/**
 * الوضع الكامل. لا ينظر في الشاشة إلا حين تضغط زرًا من أزرار النظام (وضع الطيران وأخواته)، فيبحث عن مفتاحه في لوحة النظام أو الإعدادات وحدها.
 * وفي غير ذلك يستقبل اسم التطبيق المفتوح فقط، وفقط إن اخترت تطبيقات مستثناة.
 */
public class FullService extends AccessibilityService {
    static FullService me;
    private Dock mine;
    final Hand hand = new Hand(this);

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        Ui.init(this);
        me = this;
        if (!P.sp(this).contains("on")) P.on(this, true);     // شغّلها من الإعدادات مباشرة
        mine = Dock.full = new Dock(this, true);
        listen();
        Keeper.sync(this);
        MainActivity.poke();
    }

    /** بعد التحديث من نسخة لم تكن تضغط الأزرار، قد يُبقي النظام الخدمة على صلاحيتها القديمة حتى يُعاد تشغيل الهاتف أو تُطفأ وتُشغّل. */
    boolean sees() { AccessibilityServiceInfo i = getServiceInfo(); return i != null && (i.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) != 0; }

    /** يطلب أحداث تبديل التطبيقات عند الحاجة فقط. */
    void listen() {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        int want = P.skip(this).isEmpty() ? 0 : AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        int flags = i.flags & ~(AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS);
        int all = want;
        // ثانية أو ثانيتان وهو يضغط الزر، ثم يعود كل شيء إلى ما كان
        if (hand.wide()) {
            all |= AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
            flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        }
        if (i.eventTypes != all || i.flags != flags) { i.eventTypes = all; i.flags = flags; setServiceInfo(i); }
        if (want == 0 && mine != null && mine.skipped) { mine.skipped = false; mine.place(); }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (mine == null || e == null || e.getPackageName() == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || hand.busy()) return;
        String k = e.getPackageName().toString();
        if (k.equals(getPackageName()) || k.equals("com.android.systemui") || k.equals("android")) return;
        CharSequence cl = e.getClassName();
        if (cl != null && cl.toString().contains("SoftInputWindow")) return;
        boolean s = P.skip(this).contains(k);
        if (s != mine.skipped) { mine.skipped = s; if (s) mine.shade.drop(); mine.place(); }
    }

    @Override public void onInterrupt() { }

    /** يطفئ إمكانية الوصول من داخل التطبيق (لتطبيقات المصارف)، وتكمل الستارة بالوضع الخفيف إن كان مسموحًا. */
    static void quit() { if (me != null) me.disableSelf(); }

    @Override public void onConfigurationChanged(Configuration n) { super.onConfigurationChanged(n); if (mine != null) mine.turned(); }

    private void end() {
        if (mine == null) return;
        hand.stop();
        mine.run(false);
        if (Dock.full == mine) Dock.full = null;
        mine = null;
        me = null;
        Keeper.sync(this);
        MainActivity.poke();
    }

    @Override public boolean onUnbind(Intent i) { end(); return super.onUnbind(i); }
    @Override public void onDestroy() { end(); super.onDestroy(); }
}
