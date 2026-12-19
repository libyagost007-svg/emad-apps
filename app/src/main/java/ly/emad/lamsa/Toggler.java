package ly.emad.lamsa;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

/** التبديل: مباشر أولًا، وإن رفضه الهاتف فعبر خدمة إمكانية الوصول. */
final class Toggler {
    private Toggler() { }

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final long[] busyUntil = new long[2];

    static void toggle(Context ctx, int kind) {
        Context c = ctx.getApplicationContext();
        if (!Radio.available(c, kind)) { toast(c, "هذا الهاتف لا يدعم " + Cfg.name(kind)); return; }
        long now = SystemClock.elapsedRealtime();
        if (now < busyUntil[kind]) return; // لمسة مكررة أثناء التبديل
        boolean want = !Radio.isOn(c, kind);
        Ui.buzz(c, false);
        if (!Radio.set(c, kind, want)) { fallback(ctx, kind, want); return; }
        busyUntil[kind] = now + 3000;
        watch(c, kind, want, now);
    }

    private static void watch(Context c, int kind, boolean want, long start) {
        H.postDelayed(new Runnable() {
            @Override public void run() {
                if (Radio.isOn(c, kind) == want) {
                    busyUntil[kind] = 0;
                    Ui.buzz(c, true);
                    Widgets.refresh(c, kind);
                    return;
                }
                if (SystemClock.elapsedRealtime() - start > 3200) {
                    busyUntil[kind] = 0;
                    fallback(c, kind, want);
                    return;
                }
                H.postDelayed(this, 200);
            }
        }, 200);
    }

    static void fallback(Context ctx, int kind, boolean want) {
        Context c = ctx.getApplicationContext();
        FlipService s = FlipService.self;
        if (s != null) { s.flip(kind, want); return; }
        toast(c, "هاتفك رفض التبديل المباشر. فعّل خدمة «لمسة» من التطبيق ليتم التبديل وحده.");
        Intent i;
        if (kind == Cfg.WIFI) i = new Intent(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
        else i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { ctx.startActivity(i); } catch (RuntimeException ignored) { }
    }

    static void toast(Context c, String s) {
        H.post(() -> Toast.makeText(c, s, Toast.LENGTH_LONG).show());
    }
}
