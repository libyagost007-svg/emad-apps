package ly.emad.zil;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;

/** الإعدادات والأذونات في مكان واحد. */
final class Prefs {
    private Prefs() {}

    static SharedPreferences of(Context c) { return c.getSharedPreferences("zil", Context.MODE_PRIVATE); }

    static void apply(Context c) {
        SharedPreferences p = of(c);
        Extract.accountMin = p.getInt("accMin", 10);
        Extract.accountMax = p.getInt("accMax", 20);
    }

    static boolean listenerOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, Listener.class).flattenToString());
    }

    static void openListener(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            new ComponentName(a, Listener.class).flattenToString()));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    static void openFiles(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    static void openUsage(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        }
    }

    static void openGroups(Activity a) { a.startActivity(new Intent(a, GroupsScreen.class)); }

    /** يطلب من النظام يعيد ربط قارئ الإشعارات لو انفصل. */
    static void rebind(Context c) {
        try {
            NotificationListenerService.requestRebind(new ComponentName(c, Listener.class));
        } catch (RuntimeException ignored) { }
    }
}
