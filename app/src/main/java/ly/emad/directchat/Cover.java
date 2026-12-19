package ly.emad.directchat;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/** شاشة «جارٍ فتح المحادثة» التي تخفي التنقل داخل واتساب. لا تستقبل لمسًا. */
final class Cover {

    private final AccessibilityService service;
    private View view;

    Cover(AccessibilityService service) {
        this.service = service;
    }

    void show(String phone) {
        hide();
        View v = LayoutInflater.from(new ContextThemeWrapper(service, R.style.AppTheme))
                .inflate(R.layout.cover, null);
        ((TextView) v.findViewById(R.id.cover_number)).setText(phone);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            service.getSystemService(WindowManager.class).addView(v, p);
            view = v;
        } catch (RuntimeException e) {
            view = null; // يكمل المساعد دون غطاء
        }
    }

    void fail(String text) {
        if (view == null) return;
        view.findViewById(R.id.cover_progress).setVisibility(View.GONE);
        ((TextView) view.findViewById(R.id.cover_text)).setText(text);
    }

    void hide() {
        if (view == null) return;
        try {
            service.getSystemService(WindowManager.class).removeViewImmediate(view);
        } catch (RuntimeException ignored) {
            // أزالها النظام
        }
        view = null;
    }
}
