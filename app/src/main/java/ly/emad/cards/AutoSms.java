package ly.emad.cards;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/**
 * قراءة رد المصرف تلقائيًا أثناء انتظار طلب، لو أعطى المستخدم إذن استقبال الرسائل.
 * يقبل الرسالة فقط من مرسِل المصرف (رقم الخدمة، أو مرسِل مختصر، أو رسالة فيها رقم كرت).
 * بدون هذا الإذن، تبقى طريقة Google الرسمية (الموافقة على كل رسالة) شغّالة.
 */
public class AutoSms extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(i.getAction())) return;
        Store store = new Store(c);
        if (!store.waiting()) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (parts == null || parts.length == 0) return;
        StringBuilder body = new StringBuilder();
        for (SmsMessage p : parts) if (p != null && p.getMessageBody() != null) body.append(p.getMessageBody());
        String from = parts[0].getDisplayOriginatingAddress();
        String text = body.toString();
        if (!fromBank(from, text, store)) return;
        ReplyReceiver.handle(c, text);
    }

    /** المرسِل مصرفي: رقم الخدمة المنتظَر، أو مرسِل غير رقم هاتف عادي، أو رسالة فيها رقم كرت. */
    private static boolean fromBank(String from, String text, Store store) {
        String num = from == null ? "" : from.replaceAll("[^0-9]", "");
        String wait = Order.digits(store.waitingNumber());
        if (!wait.isEmpty() && num.endsWith(wait)) return true;         // رقم الخدمة (10110، 16016...)
        boolean shortCode = num.length() > 0 && num.length() <= 6;       // مرسِل مختصر
        boolean alpha = from != null && from.matches(".*[A-Za-z\u0600-\u06FF].*"); // اسم مرسِل
        if (shortCode || alpha) return true;
        return Order.cardCode(text) != null;                             // رسالة فيها رقم كرت
    }
}
