package ly.emad.directchat;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;

/** نقرة حقيقية في وسط عنصر، للصفوف التي لا تستجيب لأمر الضغط. */
final class Tap {

    private Tap() {}

    static boolean at(AccessibilityService service, Rect b) {
        if (b.right <= b.left || b.bottom <= b.top) return false;
        Path path = new Path();
        path.moveTo((b.left + b.right) / 2f, (b.top + b.bottom) / 2f);
        return service.dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60))
                .build(), null, null);
    }
}
