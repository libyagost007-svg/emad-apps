package ly.emad.roam.rased;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * شحن ليبيانا الرسمي مكالمة: «اكتب 120 ثم الرقم السري ثم اتصال». نتصلوا من نفس الشريحة اللي تتعبى
 * (مش الشريحة الافتراضية)، والتأكيد يجي برسالة من ليبيانا يقراها «رصيد».
 */
final class Caller {
    private Caller() { }

    /** للاختبار: نسجلوا المكالمة بدل ما نتصلوا. */
    static volatile boolean fake;
    static final List<String> placed = Collections.synchronizedList(new ArrayList<>());

    /** يرجع null لو تمّت، ولا سبب الفشل. */
    static String call(Context c, int subId, String number) {
        if (fake) { placed.add(subId + "|" + number); return null; }
        if (c.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "إذن المكالمات غير مفعّل";
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            if (tm == null) return "لا يدعم الهاتف الاتصالات";
            Bundle extras = new Bundle();
            PhoneAccountHandle h = handleFor(c, tm, subId);
            if (h != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
            tm.placeCall(Uri.fromParts("tel", number, null), extras);
            return null;
        } catch (SecurityException e) {
            return "إذن المكالمات غير مفعّل";
        } catch (RuntimeException e) {
            return "تعذّر الاتصال";
        }
    }

    private static PhoneAccountHandle handleFor(Context c, TelecomManager tm, int subId) {
        if (subId < 0) return null;
        try {
            TelephonyManager t = c.getSystemService(TelephonyManager.class);
            for (PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) {
                if (t != null && t.getSubscriptionId(h) == subId) return h;
            }
        } catch (RuntimeException ignored) { }
        return null;
    }
}
