package ly.emad.midad.kb;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Banking apps → phone keyboard (spec §4.13), plus the "return to مِداد" notification. Prefs: other_kb_apps (string set), other_kb (IME id).
 *  Owner: kb. */
public final class BankSwitch {
    private BankSwitch() { }

    public static final String CHANNEL = "midad_return";
    static final int NOTIF_ID = 4711;
    private static final Map<String, Long> lastSwitch = new HashMap<>();

    /** Called on start of input. Returns true when the keyboard switched away. */
    static boolean maybeSwitch(InputMethodService ims, String pkg, long serviceStart) {
        if (pkg == null) return false;
        Set<String> apps;
        try { apps = Prefs.get(ims).getStringSet("other_kb_apps", null); } catch (ClassCastException e) { apps = null; }
        if (apps == null || !apps.contains(pkg)) { clear(ims); return false; }
        long now = System.currentTimeMillis();
        if (now - serviceStart < 3000) return false;
        Long last = lastSwitch.get(pkg);
        if (last != null && now - last < 3000) return false;
        lastSwitch.put(pkg, now);
        String target = Prefs.s(ims, "other_kb", null);
        InputMethodManager imm = ims.getSystemService(InputMethodManager.class);
        String self = ims.getPackageName();
        String id = null;
        if (imm != null) {
            List<InputMethodInfo> list = imm.getEnabledInputMethodList();
            for (InputMethodInfo i : list) if (i.getId().equals(target)) id = target;
            if (id == null) for (InputMethodInfo i : list) if (!i.getPackageName().equals(self)) { id = i.getId(); break; }
        }
        if (id == null) {
            Toast.makeText(ims, "لا توجد لوحة مفاتيح أخرى مفعّلة لهذا التطبيق", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            ims.switchInputMethod(id);
        } catch (Throwable e) {
            return false;
        }
        post(ims);
        return true;
    }

    /** Posts the low-importance "return" notification. */
    public static void post(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "الرجوع إلى مِداد", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent i = new Intent(c, PickerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            PendingIntent pi = PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(c.getApplicationInfo().icon)
                    .setContentTitle("الرجوع إلى مِداد")
                    .setContentText("اضغط هنا واختر مِداد من القائمة")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build();
            nm.notify(NOTIF_ID, n);
        } catch (Throwable ignored) { }
    }

    public static void clear(Context c) {
        try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.cancel(NOTIF_ID); } catch (Throwable ignored) { }
    }

    /** After boot / update: remind when the keyboard was used in the last 14 days but is no longer the default. */
    public static void checkDefault(Context c) {
        long used = 0;
        try { used = Prefs.get(c).getLong("kb_in_use_at", 0); } catch (ClassCastException ignored) { }
        if (used == 0 || System.currentTimeMillis() - used > 14L * 24 * 3600 * 1000) return;
        String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (cur != null && cur.startsWith(c.getPackageName() + "/")) return;
        post(c);
    }
}
