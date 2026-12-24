package ly.emad.rasaili;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * آخر رمز تحقق لمِداد بس (اتفاق /mnt/project-files/shared/otp-contract.md، الإصدار 1).
 * الرمز في الذاكرة فقط: ما ينكتبش في ملف ولا سجل. يروح لما يُستعمل، أو بعد 5 دقائق، أو لما يقفل التطبيق.
 * كل طلب يتأكد إن الطالب هو ly.emad.midad بشهادة التوقيع المثبتة، وإلا الجواب فاضي.
 */
public final class OtpShare extends ContentProvider {
    static final String AUTHORITY = "ly.emad.rasaili.otp", MIDAD = "ly.emad.midad", ON = "otp_to_midad";
    static final Uri URI = Uri.parse("content://" + AUTHORITY + "/latest");
    static final long TTL = 5 * 60_000L;
    /** SHA-256 لشهادة توقيع مِداد (من Midad-3.1.5). لو تغيّر مفتاح مِداد لازم يتغير هني في نفس الجولة. */
    static final String MIDAD_CERT = "f43f8fb62d7f93458e009920e0ea128298512716dae623684f7c775b46969830";

    private static final Object LOCK = new Object();
    private static String code, sender, id;
    private static long at;
    private static boolean money;
    private static Context app;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = () -> clear(true);

    /** رمز جديد وصل: يقعد في الذاكرة 5 دقائق، ومِداد يتنبّه لو هو مفتوح. */
    static void offer(Context c, String newCode, String from, long when, boolean isMoney) {
        if (newCode == null || !Prefs.on(c, ON, true)) return;
        app = c.getApplicationContext();
        synchronized (LOCK) {
            code = newCode; sender = from; at = when <= 0 ? System.currentTimeMillis() : when; money = isMoney;
            id = Long.toHexString(System.nanoTime());
        }
        H.removeCallbacks(EXPIRE);
        H.postDelayed(EXPIRE, TTL);
        notifyChange();
    }

    static void clear(boolean notify) {
        synchronized (LOCK) { code = null; sender = null; id = null; at = 0; money = false; }
        H.removeCallbacks(EXPIRE);
        if (notify) notifyChange();
    }

    private static void notifyChange() {
        try { if (app != null) app.getContentResolver().notifyChange(URI, null); } catch (Exception ignored) { }
    }

    /** الحساب النقي للجواب (للاختبار): فاضي لو مقفول أو منتهي أو ما فيش رمز. */
    static Bundle answer(boolean enabled, String c, String from, long when, boolean isMoney, String key, long now) {
        Bundle b = new Bundle();
        if (!enabled || c == null || key == null || now >= when + TTL || now < when - 60_000L) return b;
        b.putString("code", c);
        b.putString("sender", from == null ? "" : from);
        b.putLong("at", when);
        b.putLong("expires", when + TTL);
        b.putBoolean("money", isMoney);
        b.putString("id", key);
        return b;
    }

    private boolean callerIsMidad() {
        try {
            String pkg = getCallingPackage();
            if (!MIDAD.equals(pkg)) return false;
            PackageManager pm = getContext().getPackageManager();
            return pm.hasSigningCertificate(MIDAD, hex(MIDAD_CERT), PackageManager.CERT_INPUT_SHA256);
        } catch (Exception e) { return false; }
    }

    static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (!callerIsMidad()) return new Bundle();
        boolean on = Prefs.on(getContext(), ON, true);
        if ("latest".equals(method)) {
            synchronized (LOCK) { return answer(on, code, sender, at, money, id, System.currentTimeMillis()); }
        }
        if ("used".equals(method)) {
            boolean match;
            synchronized (LOCK) { match = id != null && id.equals(arg); }
            if (match) H.post(() -> clear(true));
            Bundle b = new Bundle();
            b.putBoolean("ok", match);
            return b;
        }
        return new Bundle();
    }

    @Override public boolean onCreate() { app = getContext() == null ? null : getContext().getApplicationContext(); return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
