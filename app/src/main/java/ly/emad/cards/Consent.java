package ly.emad.cards;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import com.google.android.gms.auth.api.phone.SmsRetriever;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.common.api.Status;

/**
 * قراءة الرسالة بطريقة Google الرسمية (SMS User Consent):
 * ما فيش صلاحية قراءة رسائل. لما توصل رسالة فيها رمز، النظام يسأل المستخدم
 * «تسمح لجسر يقرأ هالرسالة؟»، ولو وافق توصلنا الرسالة هذي وحدها.
 */
public class Consent extends BroadcastReceiver {

    static final String ACTION = "ly.emad.cards.CONSENT";
    static final int REQ = 4471;
    /** نافذة السماح اللي تستنى نشاط في الواجهة يعرضها. */
    static Intent pending;
    static long pendingAt;
    /** مين طلب الاستماع: رد المصرف ولا رمز المنصة. */
    static boolean forFx;

    static void start(Context c, boolean fx) {
        forFx = fx;
        try { SmsRetriever.getClient(c.getApplicationContext()).startSmsUserConsent(null); } catch (Exception ignored) { }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (!SmsRetriever.SMS_RETRIEVED_ACTION.equals(i.getAction())) return;
        Bundle x = i.getExtras();
        if (x == null) return;
        Status st = (Status) x.get(SmsRetriever.EXTRA_STATUS);
        if (st == null) return;
        if (st.getStatusCode() == CommonStatusCodes.TIMEOUT) {
            // انتهت الخمس دقايق: نكمّل نسمع لشاشة رمز المنصة لو مفتوحة، وإلا لطلب الكرت لو لسه ينتظر
            if (forFx && FxActivity.foreground) start(c, true);
            else if (new Store(c).waiting()) { forFx = false; new Store(c).listenForReply(); }
            return;
        }
        if (st.getStatusCode() != CommonStatusCodes.SUCCESS) return;
        Intent ask = x.getParcelable(SmsRetriever.EXTRA_CONSENT_INTENT);
        if (ask == null) return;
        pending = ask;
        pendingAt = System.currentTimeMillis();
        c.sendBroadcast(new Intent(ACTION).setPackage(c.getPackageName()));
        if (!MainActivity.foreground && !FxActivity.foreground) notifyUser(c);
    }

    /** لو النشاط في الواجهة وفيه نافذة سماح مستنية، يعرضها. */
    static boolean show(Activity a) {
        if (pending == null || System.currentTimeMillis() - pendingAt > 5 * 60_000L) { pending = null; return false; }
        Intent ask = pending;
        pending = null;
        try { a.startActivityForResult(ask, REQ); return true; } catch (Exception e) { return false; }
    }

    static String message(int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) return null;
        return data.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE);
    }

    private static void notifyUser(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel("reply") == null)
            nm.createNotificationChannel(new NotificationChannel("reply", c.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH));
        Class<?> to = forFx ? FxActivity.class : MainActivity.class;
        PendingIntent open = PendingIntent.getActivity(c, 2,
                new Intent(c, to).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, "reply")
                .setSmallIcon(R.drawable.mark)
                .setContentTitle(forFx ? "وصل رمز التأكيد" : c.getString(R.string.notif_title))
                .setContentText("اضغط وسمح لجسر يقرأ الرسالة")
                .setContentIntent(open).setAutoCancel(true).build();
        nm.notify(2, n);
    }
}
