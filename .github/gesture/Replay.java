import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.io.BufferedReader;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * يعيد حركة صبع مسجلة بتوقيتها الحقيقي، للتجارب على المحاكي بس (يشتغل من adb shell بـ app_process، مش جزء من التطبيق).
 * الاستعمال: app_process / Replay <x0 px> <y px> <density> <ملف المسار> [مضاعف السرعة] [لقطة عند ملي_ثانية] [ملف اللقطة]
 * ملف المسار: كل سطر «ملي_ثانية مسافة_dp»، أول سطر = 0 0 (لحظة الضغط)، وآخر سطر = لحظة الترك.
 * الحركات تنبعث كل 8 ملي ثانية (زي شاشة 120 هيرتز) بين النقط.
 */
public class Replay {
    public static void main(String[] a) throws Exception {
        float x0 = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]), den = Float.parseFloat(a[2]);
        float speed = a.length > 4 ? Float.parseFloat(a[4]) : 1f;
        long cap = a.length > 6 ? Long.parseLong(a[5]) : 0;
        String capFile = a.length > 6 ? a[6] : null;
        boolean captured = cap <= 0;
        ArrayList<float[]> pts = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(a[3]))) {
            for (String l; (l = r.readLine()) != null; ) {
                l = l.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] p = l.split("\\s+");
                pts.add(new float[]{Float.parseFloat(p[0]) / speed, Float.parseFloat(p[1])});
            }
        }
        Object im;
        Method inject;
        try {
            Class<?> g = Class.forName("android.hardware.input.InputManagerGlobal");
            im = g.getMethod("getInstance").invoke(null);
            inject = g.getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Throwable t) {
            Class<?> c = Class.forName("android.hardware.input.InputManager");
            im = c.getMethod("getInstance").invoke(null);
            inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        }
        long down = SystemClock.uptimeMillis();
        send(inject, im, down, down, MotionEvent.ACTION_DOWN, x0, y);
        float end = pts.get(pts.size() - 1)[0];
        float lastX = x0;
        for (float t = 8; t <= end; t += 8) {
            lastX = x0 + at(pts, t) * den;
            long when = down + (long) t;
            long now = SystemClock.uptimeMillis();
            if (when > now) Thread.sleep(when - now);
            send(inject, im, down, when, MotionEvent.ACTION_MOVE, lastX, y);
            if (!captured && t >= cap) { captured = true; new ProcessBuilder("screencap", capFile).start(); } // ما نستنوهاش: التوقيت يقعد مضبوط
        }
        long when = down + (long) end;
        long now = SystemClock.uptimeMillis();
        if (when > now) Thread.sleep(when - now);
        lastX = x0 + at(pts, end) * den;
        send(inject, im, down, Math.max(when, SystemClock.uptimeMillis()), MotionEvent.ACTION_UP, lastX, y);
        long late = SystemClock.uptimeMillis() - when;
        System.out.println("replay done: " + (int) end + "ms, " + (int) (lastX - x0) + "px, late " + late + "ms");
    }

    static float at(ArrayList<float[]> pts, float t) {
        for (int i = 1; i < pts.size(); i++) {
            float[] p = pts.get(i - 1), q = pts.get(i);
            if (t <= q[0]) return q[0] == p[0] ? q[1] : p[1] + (q[1] - p[1]) * (t - p[0]) / (q[0] - p[0]);
        }
        return pts.get(pts.size() - 1)[1];
    }

    static void send(Method inject, Object im, long down, long when, int action, float x, float y) throws Exception {
        MotionEvent e = MotionEvent.obtain(down, when, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        inject.invoke(im, e, 0);
        e.recycle();
    }
}
