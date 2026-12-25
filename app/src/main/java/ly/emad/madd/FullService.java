package ly.emad.madd;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.accessibility.AccessibilityEvent;

/** الوضع الكامل. لا يقرأ محتوى الشاشة: يستقبل اسم التطبيق المفتوح فقط، وفقط إن اخترت تطبيقات مستثناة. */
public class FullService extends AccessibilityService {
    static FullService me;
    private Dock mine;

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

    /** يطلب أحداث تبديل التطبيقات عند الحاجة فقط. */
    void listen() {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        int want = P.skip(this).isEmpty() ? 0 : AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        if (i.eventTypes != want) { i.eventTypes = want; setServiceInfo(i); }
        if (want == 0 && mine != null && mine.skipped) { mine.skipped = false; mine.place(); }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (mine == null || e == null || e.getPackageName() == null) return;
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
