package ly.emad.subat;

import ly.emad.roam.R;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import io.github.muntashirakon.adb.android.AdbMdns;
import java.net.InetAddress;

/** اقتران المرة الأولى: يكتشف خدمة الاقتران في الهاتف نفسه ويأخذ الرمز من الإشعار. */
public class PairService extends Service {
    private static final String CODE = "code", CANCEL = "cancel";
    static volatile String line = "";

    private final Handler h = new Handler(Looper.getMainLooper());
    private NotificationManager nm;
    private AdbMdns mdns;
    private volatile String host;
    private volatile int port = -1;
    private boolean busy;

    @Override public void onCreate() {
        nm = getSystemService(NotificationManager.class);
        NotificationChannel c = new NotificationChannel("pair", "إعداد القياس الدقيق", NotificationManager.IMPORTANCE_HIGH);
        nm.createNotificationChannel(c);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && CANCEL.equals(i.getAction())) { line = ""; stopSelf(); return START_NOT_STICKY; }
        Bundle in = i == null ? null : RemoteInput.getResultsFromIntent(i);
        if (in != null) {
            String code = digits(in.getCharSequence(CODE));
            if (code.length() != 6) show("الرمز 6 أرقام. أعد كتابته.", true);
            else if (!busy) pair(code);
            return START_NOT_STICKY;
        }
        line = "فعّل «تصحيح الأخطاء اللاسلكي» وادخل إليه، ثم اختر «إقران الجهاز برمز الإقران» واترك النافذة مفتوحة.";
        Notification n = note(line, false);
        if (Build.VERSION.SDK_INT >= 34) startForeground(63, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(63, n);
        if (mdns == null) {
            mdns = new AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING, (InetAddress a, int p) -> h.post(() -> {
                if (busy) return;
                if (p > 0 && a != null) { host = a.getHostAddress(); port = p; show("تم العثور على نافذة الاقتران. اكتب الرمز هنا.", true); }
                else { port = -1; show("أُغلقت نافذة الرمز. افتح «إقران الجهاز برمز الإقران» من جديد.", false); }
            }));
            mdns.start();
            h.postDelayed(() -> { if (!busy) { line = "انتهت مهلة الاقتران. ابدأ من جديد."; stopSelf(); } }, 10 * 60_000L);
        }
        return START_NOT_STICKY;
    }

    static String digits(CharSequence c) {
        StringBuilder b = new StringBuilder();
        if (c != null) for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if (ch >= '0' && ch <= '9') b.append(ch);
            else if (ch >= '\u0660' && ch <= '\u0669') b.append((char) ('0' + ch - '\u0660'));
        }
        return b.toString();
    }

    private void pair(String code) {
        if (port < 0) { show("افتح نافذة «إقران الجهاز برمز الإقران» أولًا.", false); return; }
        busy = true;
        show("جارٍ الاقتران…", false);
        new Thread(() -> {
            String err = null;
            try { Adb.get(this).pair(host, port, code); }
            catch (Throwable t) { err = "لم ينجح الاقتران. تأكد من الرمز وأن النافذة ما زالت مفتوحة."; }
            if (err == null) {
                Engine.prefs(this).edit().putBoolean("paired", true).apply();
                try {
                    Adb a = Adb.get(this);
                    a.disconnect();
                    a.connectTls(this, 15_000);
                    a.exec("pm grant " + getPackageName() + " android.permission.WRITE_SECURE_SETTINGS");
                    a.exec("pm grant " + getPackageName() + " android.permission.BATTERY_STATS");
                    a.disconnect();
                } catch (Throwable ignored) { /* يظهر في النص أدناه */ }
            }
            String e = err;
            h.post(() -> {
                busy = false;
                if (e != null) { show(e, port > 0); return; }
                if (Adb.canToggle(this)) {
                    // الإعداد كمل: نطفي التصحيح اللاسلكي وخيارات المطور باش المصارف تخدم؛ القياس يشعّلهم وقته بس
                    try { Adb.setWireless(this, false); Adb.setDeveloper(this, false); } catch (RuntimeException ignored) { }
                }
                line = Adb.canToggle(this) ? "تم الإعداد ✓ أُطفئت خيارات المطور والتصحيح اللاسلكي، والقياس الدقيق يشغّلهما وقت الحاجة فقط ثم يطفئهما."
                        : "تم الاقتران، لكن الهاتف منع التشغيل التلقائي للتصحيح اللاسلكي. أعد الإعداد من سُبات.";
                nm.notify(64, base(line).setAutoCancel(true).setContentIntent(open()).build());
                stopSelf();
            });
        }).start();
    }

    private void show(String s, boolean ask) { line = s; nm.notify(63, note(s, ask)); }

    private PendingIntent open() {
        return PendingIntent.getActivity(this, 0, new Intent(this, DrainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Builder base(String s) {
        return new Notification.Builder(this, "pair").setSmallIcon(R.drawable.subat_stat).setContentTitle("إعداد القياس الدقيق في سُبات")
                .setContentText(s).setStyle(new Notification.BigTextStyle().bigText(s));
    }

    private Notification note(String s, boolean ask) {
        Notification.Builder b = base(s).setOngoing(true);
        if (ask) {
            PendingIntent p = PendingIntent.getService(this, 5, new Intent(this, PairService.class).setAction(CODE),
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null, "اكتب الرمز", p)
                    .addRemoteInput(new RemoteInput.Builder(CODE).setLabel("6 أرقام").build()).build());
        }
        PendingIntent c = PendingIntent.getService(this, 6, new Intent(this, PairService.class).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE);
        return b.addAction(new Notification.Action.Builder(null, "إلغاء", c).build()).build();
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (mdns != null) try { mdns.stop(); } catch (RuntimeException ignored) {}
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
