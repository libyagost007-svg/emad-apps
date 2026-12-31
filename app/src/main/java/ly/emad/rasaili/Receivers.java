package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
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
    /** شاشات الأرقام (الحسابات، الراتب، التقارير، الأرصدة): لا تنتظر خلف أي عمل آخر، والخيط ينتهي لو ما فيه شغل. */
    static final ExecutorService DATA = data();
    private static ExecutorService data() {
        java.util.concurrent.ThreadPoolExecutor x = new java.util.concurrent.ThreadPoolExecutor(2, 2, 10, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(), r -> new Thread(r, "data"));
        x.allowCoreThreadTimeOut(true);
        return x;
    }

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

        // رمز التحقق يتنسخ حتى لو جا من مصرف (محادثة المصرف تقعد في «المصارف»)
        String code = Parse.otp(body);
        if (code != null) {
            Prefs.get(c).edit().putString("last_code", code).putString("last_code_from", Contacts.display(c, address))
                    .putLong("last_code_at", date).apply();
            if (Prefs.on(c, Prefs.AUTO_COPY, true)) Notify.copySecret(c, "رمز التحقق", code);
            // لمِداد: الرمز يبان في شريط اللوحة (في الذاكرة بس، 5 دقائق)
            OtpShare.offer(c, code, Contacts.display(c, address), date, cat == Parse.BANK || !Double.isNaN(Parse.amount(body)));
        }
        // أول شي إشعار الرسالة نفسها بنغمة الخط (العروض تذهب لقناة صامتة)…
        Notify.incoming(c, thread, address, body, date, cat, sub);
        // …وبعده الإشعارات المرافقة بدون صوت، باش ما تسبقهاش وتكتم نغمتها
        boolean bankTx = cat == Parse.BANK && code == null; // رمز التحقق ما هوش حركة على الحساب
        if (bankTx && Prefs.on(c, Prefs.BIG_ALERT, true)) {
            double a = Parse.amount(body);
            float limit = Prefs.get(c).getFloat("big_limit", 500f);
            if (!Double.isNaN(a) && a >= limit && Parse.direction(body) == -1) Notify.bigAmount(c, thread, address, a);
        }
        if (bankTx) { try { Money.onBankSms(c, address, body, date); } catch (Exception ignored) { } }
        if (cat == Parse.TELECOM) { try { Lines.scheduleAll(c, true); } catch (Exception ignored) { } }
        Widgets.updateAll(c);
        c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
    }

    /** SMS_DELIVER: يصل فقط لتطبيق الرسائل الافتراضي. */
    public static class SmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (parts == null || parts.length == 0) return;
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
                    for (Map.Entry<String, StringBuilder> e : bodies.entrySet()) {
                        // الخط: من البث، وإلا من رقم الشريحة أو آخر رسالة من نفس المرسل (مش القناة العامة بالنغمة الافتراضية)
                        int sub = LineOf.resolve(c, i, e.getKey());
                        handleIncoming(c, e.getKey(), e.getValue().toString(), now, sentAt.get(e.getKey()), sub);
                    }
                } finally { pr.finish(); }
            });
        }
    }

    /** WAP_PUSH_DELIVER: رسائل الوسائط. */
    public static class MmsIn extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String from = mmsFrom(i.getByteArrayExtra("data"));
            PendingResult pr = goAsync();
            BG.execute(() -> {
                try {
                    // رسالة الوسائط كمان بنغمة خطها (كانت على القناة العامة بنغمة الجوال الافتراضية)
                    int sub = LineOf.resolve(c, i, from);
                    Notify.mms(c, from, sub);
                } finally { pr.finish(); }
            });
        }

        /** رقم المرسل من إشعار رسالة الوسائط (الحقل From = 0x89)، أو null. */
        static String mmsFrom(byte[] d) {
            if (d == null) return null;
            try {
                for (int k = 0; k + 3 < d.length; k++) {
                    if ((d[k] & 0xFF) != 0x89) continue;
                    int len = d[k + 1] & 0xFF, at = k + 2;
                    if (len == 31) return null;
                    if ((d[at] & 0xFF) != 0x80) continue;
                    StringBuilder b = new StringBuilder();
                    for (int j = at + 1; j < Math.min(d.length, k + 2 + len); j++) {
                        int ch = d[j] & 0xFF;
                        if (ch == 0) break;
                        if (ch < 0x20 || ch > 0x7E) return null;
                        b.append((char) ch);
                    }
                    String s = b.toString();
                    int slash = s.indexOf('/');
                    if (slash > 0) s = s.substring(0, slash);
                    return s.isEmpty() ? null : s;
                }
            } catch (Exception ignored) { }
            return null;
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
                            else Notify.simple(c, 99002, "لم يتم الإرسال", Contacts.display(c, i.getStringExtra("address")) + " : لم تخرج الرسالة من الجوال");
                        }
                        c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
                    } finally { pr.finish(); }
                });
            } else c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
        }
    }

    /** تقرير التسليم من الشبكة: «تم التسليم» تحت الرسالة + إشعار «تقرير التوصيل» بنغمة التسليم. */
    /**
     * حالة المكالمات (رن/رد/انتهى): لزر «رفض مع رسالة» من رسائلي. رقم المتصل يجي في البث بإذن «سجل المكالمات»،
     * والبث يجي مرتين وقت الرنين (مرة بالرقم ومرة من غيره).
     */
    public static class CallState extends BroadcastReceiver {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            String st = i.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE);
            String num = i.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER);
            int sub = i.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", i.getIntExtra("subscription", -1));
            Log.i("Rasaili", "call state " + st + " number=" + (num != null) + " sub=" + sub);
            // البث هذا ممكن يوصل متأخر ثواني: نصدقوه بس لو يتفق مع حالة المكالمة توا
            if (android.telephony.TelephonyManager.EXTRA_STATE_RINGING.equals(st)) CallReply.ringing(c, num, sub, false);
            else if (st != null && !CallReply.stillRinging(c)) CallReply.idle(c);
        }
    }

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
                Notify.copySecret(c, "رمز التحقق", i.getStringExtra("extra"));
                Ui.toast(c, "تم نسخ الرمز");
                Notify.cancel(c, thread);
                Sms.markRead(c, thread);
            } else if ("copy_last".equals(a)) {
                String code = Prefs.get(c).getString("last_code", null);
                if (code != null) { Notify.copySecret(c, "رمز التحقق", code); Ui.toast(c, "تم نسخ الرمز " + code); }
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
            } else if ("remind_snooze".equals(a)) {
                long id = i.getLongExtra("id", -1);
                Notify.cancelId(c, Notify.remindId(id));
                PendingResult pr = goAsync();
                BG.execute(() -> {
                    try { Remind.snooze(c, id, 3600_000L); } finally { pr.finish(); }
                });
                return;
            } else if ("sched_postpone".equals(a)) {
                long id = i.getLongExtra("id", -1);
                Notify.cancelId(c, Notify.eveId(id));
                PendingResult pr = goAsync();
                BG.execute(() -> {
                    try {
                        Db.Sched s = Db.get(c).sched(id);
                        if (s != null) {
                            s.at += 24L * 3600 * 1000;
                            Db.get(c).updateSchedAt(id, s.at);
                            schedule(c, s);
                            long at = s.at;
                            new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                                    Ui.toast(c, "تم التأجيل إلى " + Rows.when(c, at) + " " + Rows.time(at)));
                        }
                    } finally { pr.finish(); }
                });
                return;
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

    /** المواعيد: رسالة مجدولة، إشعار ليلة قبلها، تذكير برسالة، وانتهاء باقة. */
    public static class Alarm extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            long id = i.getLongExtra("id", -1);
            String kind = i.getStringExtra("kind");
            android.util.Log.i("Rasaili", "alarm fired: " + (kind == null ? "sched" : kind) + " " + id);
            PendingResult pr = goAsync();
            BG.execute(() -> {
                try {
                    if ("eve".equals(kind)) { eve(c, id); return; }
                    if ("remind".equals(kind)) { Remind.fire(c, id); return; }
                    if ("bundle".equals(kind)) { Lines.fire(c, (int) id); return; }
                    Db.Sched s = Db.get(c).sched(id);
                    if (s == null || !s.enabled) return;
                    for (String addr : s.addresses.split(",")) {
                        if (addr.trim().isEmpty()) continue;
                        Sms.send(c, addr.trim(), s.body, s.sub >= 0 ? s.sub : Sims.forAddress(c, addr.trim()));
                    }
                    Notify.cancelId(c, Notify.eveId(id));
                    if (s.repeat == Repeat.ONCE) Db.get(c).deleteSched(id);
                    else {
                        long next = next(s);
                        Db.get(c).updateSchedAt(id, next);
                        s.at = next;
                        schedule(c, s);
                    }
                    c.sendBroadcast(new Intent(MainActivity.REFRESH).setPackage(c.getPackageName()));
                } finally { pr.finish(); }
            });
        }
    }

    /** ليلة قبل الرسالة الهجرية: الحساب ممكن يفرق يوم عن الرؤية، فنسأل. */
    static void eve(Context c, long id) {
        Db.Sched s = Db.get(c).sched(id);
        if (s == null || !s.enabled || s.repeat != Repeat.HIJRI) return;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String a : s.addresses.split(",")) if (!a.trim().isEmpty()) names.add(Contacts.display(c, a.trim()));
        String who = names.size() > 2 ? names.get(0) + " و" + (names.size() - 1) + " آخرين" : String.join(" و", names);
        String h = HijriIcu.label(s.at);
        String title = "ستُرسل رسالتك المجدولة غداً الساعة " + Rows.time(s.at) + (h.isEmpty() ? "" : " · " + h);
        Notify.schedEve(c, s, title, "«" + s.body + "» لـ" + who + ". إذا تأجّل العيد، أجّلها يوماً.");
    }

    static long next(Db.Sched s) {
        return Repeat.next(s.at, s.repeat, s.anchor, System.currentTimeMillis(), HijriIcu.I);
    }

    static long next(long at, int repeat) { return Repeat.next(at, repeat, -1, System.currentTimeMillis(), HijriIcu.I); }

    static void schedule(Context c, Db.Sched s) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Intent i = new Intent(c, Alarm.class).putExtra("id", s.id).setData(Uri.parse("rasaili://sched/" + s.id));
        PendingIntent pi = PendingIntent.getBroadcast(c, (int) s.id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = Math.max(s.at, System.currentTimeMillis() + 2000);
        exact(c, at, pi);
        PendingIntent eve = PendingIntent.getBroadcast(c, (int) (s.id % 100000) + 500000,
                new Intent(c, Alarm.class).putExtra("id", s.id).putExtra("kind", "eve").setData(Uri.parse("rasaili://eve/" + s.id)),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long eveAt = Repeat.eveOf(s.at);
        if (s.repeat == Repeat.HIJRI && eveAt > System.currentTimeMillis() + 60_000) exact(c, eveAt, eve);
        else am.cancel(eve);
    }

    /** منبه في وقته بالضبط لو مسموح، وإلا قريب منه. */
    static void exact(Context c, long at, PendingIntent pi) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        android.util.Log.i("Rasaili", "alarm set at " + at + " (in " + (at - System.currentTimeMillis()) / 1000 + "s) exact=" + (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()));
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
        PendingIntent eve = PendingIntent.getBroadcast(c, (int) (id % 100000) + 500000,
                new Intent(c, Alarm.class).putExtra("id", id).putExtra("kind", "eve").setData(Uri.parse("rasaili://eve/" + id)),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        c.getSystemService(AlarmManager.class).cancel(eve);
        Notify.cancelId(c, Notify.eveId(id));
    }

    static void rescheduleAll(Context c) {
        for (Db.Sched s : Db.get(c).scheduled()) if (s.enabled) schedule(c, s);
        try { Remind.rescheduleAll(c); } catch (Exception ignored) { }
        try { Lines.scheduleAll(c); } catch (Exception ignored) { }
        Services.Maint.schedule(c);
    }

    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            PendingResult pr = goAsync();
            BG.execute(() -> { try { rescheduleAll(c); } finally { pr.finish(); } });
        }
    }
}
