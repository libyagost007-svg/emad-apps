package ly.emad.darb;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;

/** The phone's place, read only as often as the moment needs: 1 on duty, 2 in a ride, 3 between cities, 0 never. */
@SuppressLint("MissingPermission") final class Where {
    interface To { void at(Location l); }
    static int mode; static To to; private static LocationListener on;

    static boolean may(Context c) { return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; }

    /** a place made up by another app; the test build uses such places on purpose, so there it counts only when a test asks */
    static boolean strict; static boolean fake(Context c, Location l) { return (Build.VERSION.SDK_INT >= 31 ? l.isMock() : l.isFromMockProvider()) && (strict || (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0); }

    static void set(Context c, int m) {
        c = c.getApplicationContext(); if (m == mode && (m == 0) == (on == null)) return; LocationManager lm = c.getSystemService(LocationManager.class); if (on != null) { lm.removeUpdates(on); on = null; } mode = m; if (m == 0 || !may(c)) return;
        final Context a = c; long ms = m == 1 ? 60_000 : m == 2 ? 8_000 : 30_000; float far = m == 1 ? 80 : m == 2 ? 15 : 60;
        LocationListener l = new LocationListener() {
            @Override public void onLocationChanged(Location x) { Link k = Link.get(a); if (k.eye != null && to != null) to.at(x); else if (k.up) k.send("{\"id\":0,\"op\":\"loc\",\"a\":{\"lat\":" + x.getLatitude() + ",\"lng\":" + x.getLongitude() + (x.hasBearing() ? ",\"h\":" + Math.round(x.getBearing()) : "") + (x.hasAccuracy() ? ",\"ac\":" + Math.round(x.getAccuracy()) : "") + (fake(a, x) ? ",\"fk\":1" : "") + "}}"); k.beat(false); }
            @Override public void onProviderDisabled(String p) { } @Override public void onProviderEnabled(String p) { } @Override public void onStatusChanged(String p, int s, Bundle b) { }
        };
        on = l; Looper q = Looper.getMainLooper();
        try {
            if (Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)) lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, new LocationRequest.Builder(ms).setMinUpdateIntervalMillis(ms / 2).setMinUpdateDistanceMeters(far).setQuality(m == 1 ? LocationRequest.QUALITY_BALANCED_POWER_ACCURACY : LocationRequest.QUALITY_HIGH_ACCURACY).build(), c.getMainExecutor(), l);
            else { if (m != 1 || !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, ms, far, l, q); if (lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, ms, far, l, q); }
        } catch (RuntimeException x) { on = null; }
    }

    /** one look, then nothing */
    static void once(Context c, To f) {
        LocationManager lm = c.getSystemService(LocationManager.class); Handler h = new Handler(Looper.getMainLooper()); boolean[] done = {false}; Location best = null;
        for (String p : lm.getProviders(true)) { try { Location l = lm.getLastKnownLocation(p); if (l != null && (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = l; } catch (SecurityException ignored) { } }
        if (best != null && SystemClock.elapsedRealtimeNanos() - best.getElapsedRealtimeNanos() < 45_000_000_000L && best.getAccuracy() < 80) { f.at(best); return; }
        final Location old = best; LocationListener l = new LocationListener() { @Override public void onLocationChanged(Location x) { if (done[0]) return; done[0] = true; lm.removeUpdates(this); f.at(x); } @Override public void onProviderDisabled(String p) { } @Override public void onProviderEnabled(String p) { } @Override public void onStatusChanged(String p, int s, Bundle b) { } };
        boolean any = false; for (String p : lm.getProviders(true)) if (!p.equals(LocationManager.PASSIVE_PROVIDER)) try { lm.requestLocationUpdates(p, 0, 0, l, Looper.getMainLooper()); any = true; } catch (RuntimeException ignored) { }
        h.postDelayed(() -> { if (done[0]) return; done[0] = true; lm.removeUpdates(l); f.at(old != null && SystemClock.elapsedRealtimeNanos() - old.getElapsedRealtimeNanos() < 600_000_000_000L ? old : null); }, any ? 12_000 : 10);
    }
}
