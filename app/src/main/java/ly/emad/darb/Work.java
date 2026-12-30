package ly.emad.darb;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Keeps the connection alive with a visible notification: a driver on duty, or a ride in progress. Nothing else ever runs behind. */
public final class Work extends Service {
    static int mode; private static Work me;

    /** 0 none, 1 driver on duty, 2 driver in a ride, 3 rider in a ride, 4 rider waiting for prices */
    static void mode(Context c, int m) {
        if (m == mode && (m == 0 || me != null)) return; mode = m; c = c.getApplicationContext(); Link l = Link.get(c);
        if (m == 0) { if (me != null) { me.stopForeground(true); me.stopSelf(); } l.state(l.seen, false); return; }
        if (me != null) { me.front(); return; } l.state(l.seen, true);
        try { c.startForegroundService(new Intent(c, Work.class)); } catch (RuntimeException x) { mode = 0; l.state(l.seen, false); }
    }

    /** the notification says a call is on, and Android lets the microphone go on when the screen is left */
    static void again() { if (me != null) me.front(); }

    @Override public void onCreate() { me = this; }
    @Override public int onStartCommand(Intent i, int f, int id) { front(); if (i != null && "callno".equals(i.getAction())) { Call.act(this, "no"); Call.quiet(this); } else if (i != null && "callend".equals(i.getAction())) Call.act(this, "end"); if (i != null && "off".equals(i.getAction())) { Link.get(this).send("{\"id\":0,\"op\":\"off\",\"a\":{}}"); Where.set(this, 0); mode(this, 0); } else if (mode == 0) { stopForeground(true); stopSelf(); } return START_NOT_STICKY; }

    private void front() {
        boolean d = mode == 1 || mode == 2; String t = mode == 1 ? "أنت متاح" : mode == 2 ? "مشوارك مع الراكب جارٍ" : mode == 3 ? "مشوارك جارٍ" : "بانتظار أسعار السائقين", s = mode == 1 ? "نستقبل لك الطلبات القريبة" : "اضغط لتفتح التطبيق"; if (Call.on) t = d ? "مكالمة مع الراكب" : "مكالمة مع السائق";
        Notification.Builder b = new Notification.Builder(this, "work").setSmallIcon(R.drawable.ic_note).setColor(0xff7a1a40).setContentTitle(t).setContentText(s).setContentIntent(Notes.open(this)).setOngoing(true).setShowWhen(false);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (mode == 1) b.addAction(new Notification.Action.Builder(null, "أوقف استقبال الطلبات", PendingIntent.getService(this, 1, new Intent(this, Work.class).setAction("off"), PendingIntent.FLAG_IMMUTABLE)).build());
        if (Call.on) b.addAction(new Notification.Action.Builder(null, "أنهِ المكالمة", PendingIntent.getService(this, 2, new Intent(this, Work.class).setAction("callend"), PendingIntent.FLAG_IMMUTABLE)).build());
        boolean loc = d && Where.may(this), mic = Build.VERSION.SDK_INT >= 30 && Call.on && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED; int k = (mic ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0) | (Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE | (loc ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0) : Build.VERSION.SDK_INT >= 29 && loc ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0);
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(Notes.WORK, b.build(), k); else startForeground(Notes.WORK, b.build()); }
        catch (RuntimeException x) { try { if (Build.VERSION.SDK_INT >= 34) startForeground(Notes.WORK, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(Notes.WORK, b.build()); } catch (RuntimeException y) { stopSelf(); } }
    }

    @Override public void onDestroy() { if (me == this) me = null; if (mode != 0) { mode = 0; Link l = Link.get(this); l.state(l.seen, false); } }
    @Override public IBinder onBind(Intent i) { return null; }
}
