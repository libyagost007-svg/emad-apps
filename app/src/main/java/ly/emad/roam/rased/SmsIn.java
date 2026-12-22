package ly.emad.roam.rased;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.util.Locale;

/** يقرا رسايل ليبيانا والمدار بعد الشحن ولا الخصم ولا رسالة نفاد الباقة، ويحدّث الخط اللي وصلت عليه. */
public class SmsIn extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(in.getAction()) || !Store.readSms(c)) return;
        SmsMessage[] ms = Telephony.Sms.Intents.getMessagesFromIntent(in);
        if (ms == null || ms.length == 0) return;
        StringBuilder b = new StringBuilder();
        for (SmsMessage m : ms) if (m != null && m.getMessageBody() != null) b.append(m.getMessageBody());
        String from = ms[0].getOriginatingAddress();
        int sub = in.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", in.getIntExtra("subscription", -1));
        handle(c, from, b.toString(), sub);
    }

    /** المرسل من الشركة: اسمها ولا رقم خدمة قصير (مش رقم جوال). */
    static boolean fromOperator(String from) {
        if (from == null) return false;
        String f = from.toLowerCase(Locale.ROOT).trim();
        if (f.contains("libyana") || f.contains("madar") || f.contains("ليبيانا") || f.contains("المدار")) return true;
        String d = f.replaceAll("[^0-9]", "");
        return !d.isEmpty() && d.equals(f.replace("+", "")) && d.length() <= 5;
    }

    /** يرجّع true لو الرسالة حدّثت خط. */
    static boolean handle(Context c, String from, String body, int subId) {
        if (!fromOperator(from)) return false;
        Parser.Reading r = Parser.parse(body);
        Lines.Line l = subId >= 0 ? Lines.forSub(c, subId) : null;
        if (l == null) {
            java.util.List<Lines.Line> all = Lines.all(c);
            if (all.size() == 1) l = all.get(0);
        }
        if (l == null) return false;
        Boolean ok = Parser.rechargeOk(body);
        if (ok != null && body.matches("(?s).*(شحن|تعبئة|recharge|top.?up|اضافة|إضافة).*")) {
            Store.lastRecharge(c, body.trim(), ok, System.currentTimeMillis());
        }
        if (r.empty()) return false;
        Store.Snap s = Store.snap(c, l.key());
        s.r.merge(r);
        s.at = System.currentTimeMillis();
        s.raw = body.trim();
        s.rawCode = "رسالة " + (from == null ? "" : from);
        s.error = "";
        Store.putSnap(c, l.key(), s);
        Refresh.after(c, l, s);
        return true;
    }
}
