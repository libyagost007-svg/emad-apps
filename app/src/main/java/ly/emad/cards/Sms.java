package ly.emad.cards;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import java.util.ArrayList;
import java.util.List;

/** إرسال أمر الشراء في الخلفية، أو فتح تطبيق الرسائل عند تعذّر ذلك. */
final class Sms {

    static final int DEFAULT_SIM = -1;
    private static final String SENT = "ly.emad.cards.SENT";

    /** code: نتيجة أندرويد للإرسال (RESULT_OK أو أحد أخطاء SmsManager). */
    interface Result { void done(boolean ok, int code); }

    private Sms() {}

    static boolean allowed(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** الشرائح الفعّالة، لاختيار الشريحة المسجّلة بالمصرف. */
    static List<SubscriptionInfo> sims(Context c) {
        if (!allowed(c, Manifest.permission.READ_PHONE_STATE)) return new ArrayList<>();
        try {
            List<SubscriptionInfo> l = c.getSystemService(SubscriptionManager.class)
                    .getActiveSubscriptionInfoList();
            return l == null ? new ArrayList<>() : l;
        } catch (SecurityException e) {
            return new ArrayList<>();
        }
    }

    static void send(Context c, int sim, String number, String text, Result result) {
        Context app = c.getApplicationContext();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) {
                app.unregisterReceiver(this);
                int code = getResultCode();
                result.done(code == Activity.RESULT_OK, code);
            }
        };
        IntentFilter filter = new IntentFilter(SENT);
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
        PendingIntent sent = PendingIntent.getBroadcast(app, 0,
                new Intent(SENT).setPackage(app.getPackageName()),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
        try {
            manager(app, sim).sendTextMessage(number, null, text, sent, null);
        } catch (RuntimeException e) {
            try { app.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            result.done(false, SmsManager.RESULT_ERROR_GENERIC_FAILURE);
        }
    }

    private static SmsManager manager(Context c, int sim) {
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager m = c.getSystemService(SmsManager.class);
            return sim == DEFAULT_SIM ? m : m.createForSubscriptionId(sim);
        }
        return sim == DEFAULT_SIM ? SmsManager.getDefault()
                : SmsManager.getSmsManagerForSubscriptionId(sim);
    }

    /** البديل اليدوي: تطبيق الرسائل والأمر مكتوب، ويضغط المستخدم إرسال. */
    static Intent compose(String number, String text) {
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + number))
                .putExtra("sms_body", text);
    }
}
