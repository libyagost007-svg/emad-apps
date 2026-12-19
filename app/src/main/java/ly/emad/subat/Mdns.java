package ly.emad.subat;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;

import java.net.InetAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * اكتشاف منفذ خدمة ADB حيًّا عبر الشبكة (mDNS / NSD).
 * خدمة الإقران "_adb-tls-pairing._tcp" لا تُعلَن إلا بينما نافذة الإقران مفتوحة،
 * فاكتشافها يضمن أن المنفذ شغّال الآن ويلغي الحاجة لكتابة المنفذ يدويًا.
 */
final class Mdns {

    public static class Result {
        public String host;
        public int port;
    }

    // بدون نقطة في النهاية — أكثر توافقًا مع اكتشاف NsdManager على سامسونج
    public static final String PAIRING = "_adb-tls-pairing._tcp";
    public static final String CONNECT = "_adb-tls-connect._tcp";

    public static Result discover(Context ctx, String serviceType, int timeoutSec) {
        Context app = ctx.getApplicationContext();
        NsdManager nsd = (NsdManager) app.getSystemService(Context.NSD_SERVICE);
        if (nsd == null) return null;

        WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = null;
        if (wm != null) {
            try {
                lock = wm.createMulticastLock("subat-mdns");
                lock.setReferenceCounted(true);
                lock.acquire();
            } catch (Throwable ignore) {}
        }

        final AtomicReference<Result> out = new AtomicReference<>(null);
        final CountDownLatch latch = new CountDownLatch(1);

        NsdManager.DiscoveryListener dl = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String s, int e) {}
            @Override public void onStopDiscoveryFailed(String s, int e) {}
            @Override public void onDiscoveryStarted(String s) {}
            @Override public void onDiscoveryStopped(String s) {}
            @Override public void onServiceLost(NsdServiceInfo info) {}

            @Override public void onServiceFound(NsdServiceInfo info) {
                try {
                    nsd.resolveService(info, new NsdManager.ResolveListener() {
                        @Override public void onResolveFailed(NsdServiceInfo i, int e) {}
                        @Override public void onServiceResolved(NsdServiceInfo i) {
                            try {
                                Result r = new Result();
                                InetAddress a = i.getHost();
                                r.host = (a == null) ? null : a.getHostAddress();
                                r.port = i.getPort();
                                if (r.port > 0) { out.set(r); latch.countDown(); }
                            } catch (Throwable ignore) {}
                        }
                    });
                } catch (Throwable ignore) {}
            }
        };

        try {
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, dl);
            latch.await(timeoutSec, TimeUnit.SECONDS);
        } catch (Throwable ignore) {
        } finally {
            try { nsd.stopServiceDiscovery(dl); } catch (Throwable ignore) {}
            if (lock != null) { try { lock.release(); } catch (Throwable ignore) {} }
        }
        return out.get();
    }
}
