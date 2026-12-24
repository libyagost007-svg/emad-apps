package ly.emad.midad.otp;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 3.1.6: reads the newest code from رسائلي (contract version 1): only while a field is shown, only after رسائلي's signing
 *  certificate matches the pinned one, by ContentResolver.call on «ly.emad.rasaili.otp». A ContentObserver on the «latest» URI
 *  is registered while the keyboard is shown and removed when it hides: no polling, alarm or background work. When رسائلي
 *  isn't installed, isn't the real one, or has nothing, the answer is null and the keyboard behaves as before. */
public final class OtpSource {
    public interface Cb { void got(Otp o); }

    static final String PKG = "ly.emad.rasaili", AUTH = "ly.emad.rasaili.otp";
    static final Uri URI = Uri.parse("content://ly.emad.rasaili.otp/latest");
    /** SHA-256 of رسائلي's signing certificate (contract version 1). */
    static final String PIN = "5bcd7e881fe1078708b8923c8ab18a27ec7b81578d7e13ad93498a5590895c67";

    private static ExecutorService io;
    private final Context c;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ContentObserver obs;
    private Cb cb;
    private int round;

    public OtpSource(Context c) { this.c = c.getApplicationContext(); }

    private static synchronized ExecutorService io() {
        if (io == null) io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "midad-otp"); t.setDaemon(true); return t; });
        return io;
    }

    /** The keyboard is shown on a field: ask once, and listen for a new code until {@link #stop}. */
    public void start(Cb cb) {
        this.cb = cb;
        if (obs == null) {
            obs = new ContentObserver(main) {
                @Override public void onChange(boolean self) { fetch(); }
            };
            try { c.getContentResolver().registerContentObserver(URI, false, obs); } catch (Throwable t) { obs = null; }
        }
        fetch();
    }

    public void stop() {
        round++;
        cb = null;
        if (obs != null) {
            try { c.getContentResolver().unregisterContentObserver(obs); } catch (Throwable ignored) { }
            obs = null;
        }
    }

    private void fetch() {
        final int my = ++round;
        io().execute(() -> {
            Otp o = read(c);
            main.post(() -> { if (my == round && cb != null) cb.got(o); });
        });
    }

    /** Tells رسائلي the code was typed, so it is offered once. */
    public void used(String id) {
        if (id == null || id.isEmpty()) return;
        io().execute(() -> {
            if (!trusted(c)) return;
            try { c.getContentResolver().call(AUTH, "used", id, null); } catch (Throwable ignored) { }
        });
    }

    static boolean trusted(Context c) {
        try {
            return c.getPackageManager().hasSigningCertificate(PKG, hex(PIN), PackageManager.CERT_INPUT_SHA256);
        } catch (Throwable t) {
            return false;
        }
    }

    static Otp read(Context c) {
        if (!trusted(c)) return null;
        Bundle b;
        try { b = c.getContentResolver().call(AUTH, "latest", null, null); } catch (Throwable t) { return null; }
        if (b == null || !b.containsKey("code")) return null;
        Otp o = new Otp(b.getString("code"), b.getString("sender"), b.getLong("at"), b.getLong("expires"),
                b.getBoolean("money", false), b.getString("id"));
        return o.fresh(System.currentTimeMillis()) ? o : null;
    }

    static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return out;
    }
}
