package ly.emad.rasaili;

import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telephony.TelephonyManager;
import android.util.Log;

/**
 * دور «معرّف المتصل والبريد العشوائي»: تيليكوم يربط الخدمة هذي مع كل مكالمة واردة قبل ما ترن،
 * فنعرف الرقم والخط في نفس اللحظة ونطلّع زر «رفض مع رسالة». ما نحجبوا ولا نسكتوا أي مكالمة:
 * الرد دايمًا «خليها تكمل». خدمة سامسونق لكشف الأرقام المزعجة (في تطبيق الهاتف) تقعد شغالة.
 */
public class CallScreen extends CallScreeningService {
    @Override public void onScreenCall(Call.Details d) {
        try { respondToCall(d, new CallResponse.Builder().build()); } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 29 && d.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        Uri h = d.getHandle();
        String num = h == null ? null : h.getSchemeSpecificPart();
        int sub = -1;
        if (Build.VERSION.SDK_INT >= 30 && d.getAccountHandle() != null) {
            try { sub = getSystemService(TelephonyManager.class).getSubscriptionId(d.getAccountHandle()); } catch (Exception ignored) { }
        }
        Log.i("Rasaili", "call screened number=" + (num != null) + " sub=" + sub);
        CallReply.ringing(this, num, sub, true);
    }
}
