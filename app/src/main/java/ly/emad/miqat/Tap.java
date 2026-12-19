package ly.emad.miqat;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.AlarmClock;

/** ما يحدث عند لمس الساعة. */
final class Tap {
    private Tap() { }

    static final String[] CLOCK_APPS = {"com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock"};

    static PendingIntent pending(Context c, Cfg cfg, int id) {
        Intent i = new Intent(c, TapActivity.class)
                .putExtra(TapActivity.MODE, cfg.tap)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(android.net.Uri.parse("miqat://tap/" + id + "/" + cfg.tap))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        return PendingIntent.getActivity(c, id * 4 + cfg.tap, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static Intent intent(Context c, int tap, int id) {
        if (tap == Cfg.TAP_SETTINGS) {
            return new Intent(c, ConfigActivity.class)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(ConfigActivity.FROM_TAP, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        PackageManager pm = c.getPackageManager();
        Intent alarms = new Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ResolveInfo ri = null;
        try { ri = pm.resolveActivity(alarms, PackageManager.MATCH_DEFAULT_ONLY); } catch (RuntimeException ignored) { }
        if (tap == Cfg.TAP_ALARM && ri != null && ri.activityInfo != null) return alarms;
        String pkg = clockPackage(c);
        if (pkg != null) {
            Intent l = pm.getLaunchIntentForPackage(pkg);
            if (l != null) return l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return alarms;
    }

    /** حزمة تطبيق الساعة في الهاتف (سامسونج أو جوجل أو غيرها). */
    static String clockPackage(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            ResolveInfo ri = pm.resolveActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName))
                return ri.activityInfo.packageName;
        } catch (RuntimeException ignored) { }
        for (String p : CLOCK_APPS) if (pm.getLaunchIntentForPackage(p) != null) return p;
        return null;
    }

    static boolean hasAlarmApp(Context c) {
        try {
            return c.getPackageManager().resolveActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS),
                    PackageManager.MATCH_DEFAULT_ONLY) != null;
        } catch (RuntimeException e) { return false; }
    }
}
