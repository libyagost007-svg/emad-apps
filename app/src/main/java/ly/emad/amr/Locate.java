package ly.emad.amr;

import android.Manifest;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** الموقع الحالي (بدون خدمات قوقل). */
final class Locate {
    private Locate() {}

    static void now(Context c, Consumer<Location> cb) {
        Handler h = new Handler(Looper.getMainLooper());
        if (!People.can(c, Manifest.permission.ACCESS_FINE_LOCATION) && !People.can(c, Manifest.permission.ACCESS_COARSE_LOCATION)) {
            h.post(() -> cb.accept(null)); return;
        }
        LocationManager lm = c.getSystemService(LocationManager.class);
        AtomicBoolean done = new AtomicBoolean();
        CancellationSignal cancel = new CancellationSignal();
        Consumer<Location> once = l -> { if (done.compareAndSet(false, true)) { cancel.cancel(); h.post(() -> cb.accept(l)); } };
        try {
            String prov = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                    : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
            if (prov == null) { once.accept(null); return; }
            lm.getCurrentLocation(prov, cancel, c.getMainExecutor(), l -> { if (l != null) once.accept(l); });
            h.postDelayed(() -> {
                Location best = null;
                for (String p : lm.getProviders(true)) {
                    try {
                        Location l = lm.getLastKnownLocation(p);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    } catch (SecurityException ignored) { }
                }
                once.accept(best);
            }, 10_000);
        } catch (SecurityException | IllegalArgumentException e) {
            once.accept(null);
        }
    }
}
