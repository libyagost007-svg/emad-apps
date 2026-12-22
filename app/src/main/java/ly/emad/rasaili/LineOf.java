package ly.emad.rasaili;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * على أي خط وصلت الرسالة؟ الجوال يكتب رقم الخط في البث، لكن مش دايماً بنفس الاسم، وأحياناً يجي رقم خط قديم
 * أو ما يجيش خالص. لو ما عرفناش الخط كانت الرسالة تطلع على القناة العامة بنغمة الجوال الافتراضية؛
 * توا نلقوه من رقم الشريحة (slot)، وإلا من آخر رسالة من نفس المرسل، وإلا من خط الرسائل الافتراضي.
 */
final class LineOf {
    private LineOf() { }

    static final String[] SUB_KEYS = {"android.telephony.extra.SUBSCRIPTION_INDEX", "subscription", "sub_id", "subId"};
    static final String[] SLOT_KEYS = {"android.telephony.extra.SLOT_INDEX", "slot", "simSlot", "phone"};

    /** القرار نفسه (بدون أندرويد، للاختبار): أول خط شغّال من القائمة بالترتيب. */
    static int pick(int fromIntent, int fromSlot, List<Integer> active, int lastFromSender, int defaultSms) {
        if (active == null || active.isEmpty()) return fromIntent >= 0 ? fromIntent : fromSlot;
        if (active.contains(fromIntent)) return fromIntent;
        if (active.contains(fromSlot)) return fromSlot;
        if (active.size() == 1) return active.get(0);
        if (active.contains(lastFromSender)) return lastFromSender;
        if (active.contains(defaultSms)) return defaultSms;
        return active.get(0);
    }

    static int intExtra(Intent i, String[] keys) {
        if (i == null) return -1;
        for (String k : keys) {
            if (!i.hasExtra(k)) continue;
            Object v = i.getExtras() == null ? null : i.getExtras().get(k);
            if (v instanceof Integer && (Integer) v >= 0) return (Integer) v;
            if (v instanceof Long && (Long) v >= 0) return (int) (long) (Long) v;
        }
        return -1;
    }

    static List<Integer> active(Context c) {
        List<Integer> out = new ArrayList<>();
        for (Sims.Line l : Sims.lines(c)) out.add(l.id);
        return out;
    }

    static int subForSlot(Context c, int slot) {
        if (slot < 0 || !Sims.can(c)) return -1;
        try {
            SubscriptionInfo s = c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoForSimSlotIndex(slot);
            return s == null ? -1 : s.getSubscriptionId();
        } catch (Exception e) { return -1; }
    }

    /** خط آخر رسالة واردة من نفس المرسل. */
    static int lastFrom(Context c, String address) {
        if (address == null) return -1;
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"), new String[]{"sub_id"},
                "address=? AND sub_id>=0", new String[]{address}, "date DESC LIMIT 1")) {
            if (cur != null && cur.moveToFirst()) return cur.getInt(0);
        } catch (Exception ignored) { }
        return -1;
    }

    static int resolve(Context c, Intent i, String address) {
        int fromIntent = intExtra(i, SUB_KEYS);
        List<Integer> act = active(c);
        if (act.contains(fromIntent)) return fromIntent;
        int slot = subForSlot(c, intExtra(i, SLOT_KEYS));
        int def = -1;
        try { def = SubscriptionManager.getDefaultSmsSubscriptionId(); } catch (Exception ignored) { }
        int last = act.contains(slot) || act.size() <= 1 ? -1 : lastFrom(c, address);
        int sub = pick(fromIntent, slot, act, last, def);
        android.util.Log.i("Rasaili", "line of incoming: intent=" + fromIntent + " slot=" + slot + " last=" + last + " def=" + def + " -> " + sub);
        return sub;
    }
}
