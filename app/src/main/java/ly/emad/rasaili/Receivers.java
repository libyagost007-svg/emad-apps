package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.BlockedNumberContract;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** كل المستقبلات: الرسائل الواردة، حالة الإرسال، أزرار الإشعار، الجدولة، وإعادة التشغيل. */
public final class Receivers {
    private Receivers() { }

    static final ExecutorService BG = Executors.newSingleThreadExecutor();
    /** خيط مستقل لفتح المحادثة والإرسال: لا ينتظر خلف تحميل القائمة والأرصدة. */
    static final ExecutorService FAST = Executors.newFixedThreadPool(2);

    /** معالجة رسالة واردة واحدة (مشتركة بين المستقبل والاختبار). */
    static void handleIncoming(Context c, String address, String body, long date, long sent, int sub) {
        try {
            if (BlockedNumberContract.canCurrentUserBlockNumbers(c) && BlockedNumberContract.isBlocked(c, address)) {
                Db.get(c).blockedMsg(address, body, date); // تظهر في «الرسائل المحظورة» بدون إشعار
                return;
            }
        } catch (Exception ignored) { }
        boolean known = Contacts.name(c, address) != null;
        int cat = Parse.category(address, body, known);
        Uri uri = Sms.insertIncoming(c, address, body, date, sent, sub, false);
        long thread = Sms.threadOf(c, uri);
        if (thread < 0) thread = Sms.threadId(c, address);

        if (cat == Parse.CODE) {
            String code = Parse.otp(body);
            if (code != null) {
                Prefs.get(c).edit().putString("last_code", code).putString("last_code_from", Contacts.display(c, address))
                        .putLong("last_code_at", date).apply();
                if (Prefs.on(c, Prefs.AUTO_COPY, true)) Notify.copy(c, "رمز التحقق", code);
            }
        }
        if (cat == Parse.BANK && Prefs.on(c, Prefs.BIG_ALERT, true)) {
            double a = Parse.amount(body);
            float limit = Prefs.get(c).getFloat("big_limit", 500f);
            if (!Double.isNaN(a) && a >= limit && Parse.direction(body) == -1) Notify.bigAmount(c, thread, address, a);
        }
        Notify.incoming(c, thread, address, body, date, cat, sub); // العروض تذهب لقناة صامتة
        Widgets.updateAll(c);
        c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
    }

    /** SMS_DELIVER: يصل فقط لتطبيق الرسائل الافتراضي. */
    public static class SmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (parts == null || parts.length == 0) return;
            int sub = i.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", i.getIntExtra("subscription", -1));
            Map<String, StringBuilder> bodies = new LinkedHashMap<>();
            Map<String, Long> sentAt = new LinkedHashMap<>();
            for (SmsMessage m : parts) {
                if (m == null) continue;
                String a = m.getDisplayOriginatingAddress();
                if (a == null) a = m.getOriginatingAddress();
                if (a == null) a = "";
                bodies.computeIfAbsent(a, k -> new StringBuilder()).append(m.getDisplayMessageBody() == null ? "" : m.getDisplayMessageBody());
                sentAt.put(a, m.getTimestampMillis());
            }
            PendingResult pr = goAsync();
            long now = System.currentTimeMillis();
            BG.execute(() -> {
                try {
                    for (Map.Entry<String, StringBuilder> e : bodies.entrySet())
                        handleIncoming(c, e.getKey(), e.getValue().toString(), now, sentAt.get(e.getKey()), sub);
                } finally { pr.finish(); }
            });
        }
    }

    /** WAP_PUSH_DELIVER: رسائل الوسائط. */
    public static class MmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            Notify.simple(c, 99001, "رسالة وسائط (MMS)", "وصلتك رسالة صورة أو صوت. هذا الإصدار يدعم الرسائل النصية فقط.");
        }
    }

    /** نتيجة الإرسال: تحويل الرسالة من «قيد الإرسال» إلى «مرسلة» أو «فشل». */
    public static class Sent extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            Uri uri = i.getData();
            int result = getResultCode();
            boolean ok = result == Activity.RESULT_OK;
            int part = i.getIntExtra("part", 0), parts = i.getIntExtra("parts", 1);
            if (uri != null && "content".equals(uri.getScheme())) {
                if (!ok) Sms.setType(c, uri, Sms.FAILED);
                else if (part == parts - 1) Sms.setType(c, uri, Sms.SENT);
            }
            long lid = i.getLongExtra("log", -1);
            boolean report = i.getBooleanExtra("report", false);
            if (!ok || part == parts - 1) {
                PendingResult pr = goAsync();
                FAST.execute(() -> {
                    try {
                        // سجل التسليم: وقت خروج الرسالة، أو فشل الإرسال وسببه
                        boolean first = DLog.sent(c, lid, ok, report, result);
                        if (!ok && (first || lid < 0)) {
                            if (lid >= 0) Tones.failNotice(c, lid, true);
                            else Notify.simple(c, 99002, "فشل الإرسال", Contacts.display(c, i.getStringExtra("address")) + " : الرسالة ما طلعتش من الجوال");
                        }
                        c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
                    } finally { pr.finish(); }
                });
            } else c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
        }
    }

    /** تقرير التسليم من الشبكة: «تم التسليم» تحت الرسالة + إشعار «تقرير التوصيل» بنغمة التسليم. */
    public static class Delivered extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            Uri uri = i.getData();
            int status = 0;
            try {
                byte[] pdu = i.getByteArrayExtra("pdu");
                if (pdu != null) {
                    SmsMessage m = SmsMessage.createFromPdu(pdu, i.getStringExtra("format"));
                    if (m != null) status = m.getStatus();
                }
            } catch (Exception ignored) { }
            // GSM: أقل من 0x20 = تم، 0x20..0x3F = لسه، أكثر = فشل
            boolean done = status < 0x20, failed = status >= 0x40;
            int part = i.getIntExtra("part", 0), parts = i.getIntExtra("parts", 1);
            if (part != parts - 1 && !failed) return;
            String address = i.getStringExtra("address");
            int sub = i.getIntExtra("sub", -1);
            long lid = i.getLongExtra("log", -1);
            final int tp = status;
            PendingResult pr = goAsync();
            FAST.execute(() -> {
                try {
                    delivered(c, uri, address, done ? 0 : failed ? 64 : 32, sub);
                    // سجل التسليم: وقت الوصول، أو فشل التسليم وسببه من الشبكة
                    if (DLog.delivered(c, lid, tp) == DLog.FAILED) Tones.failNotice(c, lid, false);
                } finally { pr.finish(); }
            });
        }
    }

    /** حفظ حالة التسليم وإظهار الإشعار (مشتركة مع معاينة الضبط). */
    static void delivered(Context c, Uri uri, String address, int status, int sub) {
        long thread = -1;
        if (uri != null && "content".equals(uri.getScheme())) {
            android.content.ContentValues v = new android.content.ContentValues(); v.put("status", status);
            try { c.getContentResolver().update(uri, v, null, null); } catch (Exception ignored) { }
            thread = Sms.threadOf(c, uri);
        }
        if (thread < 0 && address != null) thread = Sms.threadId(c, address);
        if (status == 0) Tones.deliveredNotice(c, thread, address, sub);
        c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
    }

    /** أزرار الإشعار: رد، مقروءة، نسخ الرمز، اشحن. وأيضاً ويدجت الرمز. */
    public static class Action extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            long thread = i.getLongExtra("thread", -1);
            String address = i.getStringExtra("address");
            if ("copy".equals(a)) {
                Notify.copy(c, "رمز التحقق", i.getStringExtra("extra"));
                Ui.toast(c, "تم نسخ الرمز");
                Notify.cancel(c, thread);
                Sms.markRead(c, thread);
            } else if ("copy_last".equals(a)) {
                String code = Prefs.get(c).getString("last_code", null);
                if (code != null) { Notify.copy(c, "رمز التحقق", code); Ui.toast(c, "تم نسخ الرمز " + code); }
            } else if ("recharge".equals(a)) {
                Intent d = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(i.getStringExtra("extra")))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(d); } catch (Exception ignored) { }
                Notify.cancel(c, thread);
            } else if ("resend".equals(a)) {
                long lid = i.getLongExtra("log", -1);
                PendingResult pr = goAsync();
                BG.execute(() -> {
                    try {
                        DLog.E e = DLog.get(c, lid);
                        if (e != null && e.address != null) {
                            Sms.send(c, e.address, e.body, e.sub >= 0 ? e.sub : Sims.forAddress(c, e.address));
                            Tones.cancelFail(c, lid);
                        }
                    } finally { pr.finish(); }
                });
            } else if ("read".equals(a)) {
                Sms.markRead(c, thread);
                Notify.cancel(c, thread);
            } else if ("reply".equals(a)) {
                Bundle r = RemoteInput.getResultsFromIntent(i);
                CharSequence text = r == null ? null : r.getCharSequence(Notify.KEY_REPLY);
                if (text != null && text.length() > 0 && address != null) {
                    PendingResult pr = goAsync();
                    BG.execute(() -> {
                        try {
                            Sms.send(c, address, text.toString(), Sims.forAddress(c, address));
                            Sms.markRead(c, thread);
                            Notify.cancel(c, thread);
                        } finally { pr.finish(); }
                    });
                }
            }
            Widgets.updateAll(c);
            c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
        }
    }

    /** موعد رسالة مجدولة. */
    public static class Alarm extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            long id = i.getLongExtra("id", -1);
            PendingResult pr = goAsync();
            BG.execute(() -> {
                try {
                    Db.Sched s = Db.get(c).sched(id);
                    if (s == null || !s.enabled) return;
                    for (String addr : s.addresses.split(",")) {
                        if (addr.trim().isEmpty()) continue;
                        Sms.send(c, addr.trim(), s.body, s.sub >= 0 ? s.sub : Sims.forAddress(c, addr.trim()));
                    }
                    if (s.repeat == 0) Db.get(c).deleteSched(id);
                    else {
                        long next = next(s.at, s.repeat);
                        Db.get(c).updateSchedAt(id, next);
                        s.at = next;
                        schedule(c, s);
                    }
                    c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
                } finally { pr.finish(); }
            });
        }
    }

    static long next(long at, int repeat) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at);
        long now = System.currentTimeMillis();
        do {
            if (repeat == 1) cal.add(Calendar.DAY_OF_MONTH, 1);
            else if (repeat == 2) cal.add(Calendar.WEEK_OF_YEAR, 1);
            else cal.add(Calendar.MONTH, 1);
        } while (cal.getTimeInMillis() <= now);
        return cal.getTimeInMillis();
    }

    static void schedule(Context c, Db.Sched s) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Intent i = new Intent(c, Alarm.class).putExtra("id", s.id).setData(Uri.parse("rasaili://sched/" + s.id));
        PendingIntent pi = PendingIntent.getBroadcast(c, (int) s.id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = Math.max(s.at, System.currentTimeMillis() + 2000);
        try {
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void cancel(Context c, long id) {
        Intent i = new Intent(c, Alarm.class).putExtra("id", id).setData(Uri.parse("rasaili://sched/" + id));
        PendingIntent pi = PendingIntent.getBroadcast(c, (int) id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        c.getSystemService(AlarmManager.class).cancel(pi);
    }

    static void rescheduleAll(Context c) {
        for (Db.Sched s : Db.get(c).scheduled()) if (s.enabled) schedule(c, s);
        Services.Maint.schedule(c);
    }

    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            PendingResult pr = goAsync();
            BG.execute(() -> { try { rescheduleAll(c); } finally { pr.finish(); } });
        }
    }
}
