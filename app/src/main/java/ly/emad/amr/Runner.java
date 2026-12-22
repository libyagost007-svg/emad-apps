package ly.emad.amr;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.icu.util.IslamicCalendar;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.SmsManager;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** ينفّذ الأوامر بتطبيقاتك الأصلية. */
final class Runner {
    private Runner() {}

    static volatile boolean testMode;
    /** للاختبار: تطبيق شبيه بواتساب. */
    static volatile String waPackageOverride;
    static volatile Intent waIntentOverride;

    static final Handler H = new Handler(Looper.getMainLooper());
    static final String[] WA = {"com.whatsapp", "com.whatsapp.w4b"};

    interface Progress { void step(String text); }

    /** أمر بعد ما عرفنا منو الشخص والطريقة. */
    static final class Job {
        Cmd cmd;
        People.Person person;
        Cmd.Channel channel = Cmd.Channel.ANY;
        String text;
        int sub = -1;
        Notif.Msg msg;
        String error;
        /** «نبعت لخالد على واتساب: نتأخر» */
        String summary;
        String waPkg;
        /** أي نسخة واتساب (WaCopy.MAIN/DUAL/BIZ). */
        String waCopy;
    }

    // ------------------------------------------------ التجهيز

    static Job prepare(Context c, Cmd cmd) {
        Job j = new Job();
        j.cmd = cmd;
        j.text = cmd.text;
        j.channel = cmd.channel;
        switch (cmd.type) {
            case SEND: {
                if (cmd.who != null && !cmd.who.equals(Cmd.LAST)) j.person = People.find(c, cmd.who);
                else if (Cmd.LAST.equals(cmd.who)) {
                    j.person = People.find(c, Cmd.LAST);
                    if (j.person == null) j.msg = Notif.find(null, true);
                }
                // ما لقيناهش في جهات الاتصال: يمكن عنده إشعار منه (تيليجرام، ماسنجر…)
                if (j.person == null && j.msg == null && cmd.who != null)
                    j.msg = Notif.find(cmd.who.equals(Cmd.LAST) ? null : cmd.who, true);
                if (cmd.channel == Cmd.Channel.TELEGRAM || cmd.channel == Cmd.Channel.MESSENGER) {
                    Notif.Msg m = Notif.find(cmd.who == null || cmd.who.equals(Cmd.LAST) ? null : cmd.who, true);
                    if (m != null && m.app().equals(cmd.channel == Cmd.Channel.TELEGRAM ? "تيليجرام" : "ماسنجر")) { j.msg = m; j.person = null; }
                    else { j.error = "نقدر نرد في " + (cmd.channel == Cmd.Channel.TELEGRAM ? "تيليجرام" : "ماسنجر") + " بس على رسالة جاتك في الإشعارات"; return j; }
                }
                if (j.person == null && j.msg == null) {
                    j.error = cmd.who == null ? "منو نبعتله؟" : cmd.who.equals(Cmd.LAST) ? "ما عرفتش منو تقصد" : "ما لقيتش «" + cmd.who + "» في جهات الاتصال";
                    return j;
                }
                if (j.person != null) {
                    if (j.channel == Cmd.Channel.ANY) j.channel = Prefs.channel(c).equals("sms") ? Cmd.Channel.SMS : Cmd.Channel.WHATSAPP;
                    if (j.channel == Cmd.Channel.WHATSAPP) pickWa(c, j);
                    if (j.channel == Cmd.Channel.SMS) j.sub = People.subFor(c, cmd.sim);
                    String via = j.channel == Cmd.Channel.WHATSAPP ? " على " + waLabel(c, j) : " برسالة نصية";
                    j.summary = "نبعت لـ" + j.person.name + via + ": " + (cmd.location ? "موقعك" : j.text);
                } else {
                    j.summary = "نرد على " + j.msg.title + (j.msg.app().isEmpty() ? "" : " في " + j.msg.app()) + ": " + (cmd.location ? "موقعك" : j.text);
                }
                return j;
            }
            case REPLY: {
                String who = cmd.who == null || cmd.who.equals(Cmd.LAST) ? null : cmd.who;
                j.msg = Notif.find(who, true);
                if (j.msg == null && who != null) {
                    // ما فيش إشعار منه: نبعتله عادي
                    Cmd s = new Cmd();
                    s.type = Cmd.Type.SEND; s.who = who; s.text = cmd.text; s.channel = cmd.channel; s.raw = cmd.raw;
                    return prepare(c, s);
                }
                if (j.msg == null) { j.error = "ما فيش رسالة جديدة نرد عليها"; return j; }
                j.summary = "نرد على " + j.msg.title + (j.msg.app().isEmpty() ? "" : " في " + j.msg.app()) + ": " + j.text;
                return j;
            }
            case CALL: {
                j.person = People.find(c, cmd.who);
                if (cmd.whoFull != null) {
                    // الكلام كامل («عبد العظيم») مقابل الجزء اللي تطابق («عبد»): ناخذو الأقرب
                    People.Person full = People.find(c, cmd.whoFull);
                    if (full != null && (j.person == null || full.score >= j.person.score)) j.person = full;
                    else if (j.person != null && full == null && j.person.score < 100) j.person.score = Math.min(j.person.score, 70);
                }
                if (j.person == null) { j.error = cmd.who == null ? "منو نتصل بيه؟" : "ما لقيتش «" + (Cmd.LAST.equals(cmd.who) ? "آخر واحد" : cmd.who) + "» في جهات الاتصال"; return j; }
                j.sub = People.subFor(c, cmd.sim);
                if (cmd.channel == Cmd.Channel.WHATSAPP_CALL) pickWa(c, j);
                j.summary = "نتصل بـ" + j.person.name + (cmd.channel == Cmd.Channel.WHATSAPP_CALL ? " على " + waLabel(c, j) : "");
                return j;
            }
            case CALL_BACK: {
                String[] last = lastCaller(c);
                if (last == null) { j.error = "ما لقيتش مكالمات في السجل"; return j; }
                j.person = new People.Person(last[1] != null ? last[1] : last[0], last[0], 0);
                j.sub = People.subFor(c, cmd.sim);
                j.summary = "نرجّع الاتصال بـ" + j.person.name;
                return j;
            }
            default:
                j.summary = cmd.describe();
                return j;
        }
    }

    /** نسخة الواتساب اللي تكلم بيها هذا الشخص عادة (لو ما فيش واتساب: رسالة نصية). */
    static void pickWa(Context c, Job j) {
        if (waPackageOverride != null) { j.waPkg = waPackageOverride; j.waCopy = WaCopy.MAIN; return; }
        j.waCopy = WaCopy.choose(c, j.person.name, j.person.number);
        if (j.waCopy == null) { j.waPkg = null; if (j.channel == Cmd.Channel.WHATSAPP) j.channel = Cmd.Channel.SMS; return; }
        j.waPkg = WaCopy.pkg(j.waCopy);
    }

    static String waLabel(Context c, Job j) {
        if (j.waCopy == null || waPackageOverride != null) return "واتساب";
        return WaCopy.available(c).size() > 1 ? WaCopy.label(j.waCopy) : "واتساب";
    }

    static String waPackage(Context c) {
        if (waPackageOverride != null) return waPackageOverride;
        PackageManager pm = c.getPackageManager();
        for (String p : WA) {
            try { pm.getPackageInfo(p, 0); return p; } catch (PackageManager.NameNotFoundException ignored) { }
        }
        return null;
    }

    static boolean partialName(String spoken) {
        if (spoken == null) return false;
        String n = Cmd.norm(spoken).replaceAll("^(ب|ل|لل)(?=عبد|ابو|بن|ام)", "");
        return n.matches("(عبد|عبدال|ابو|بو|بن|ام|ال)");
    }

    /** هل يحتاج تأكيد بصوتك قبل التنفيذ؟ */
    static boolean needsConfirm(Context c, Job j) {
        if (j.error != null) return false;
        // مكالمة لاسم مش مطابق تماماً: نسألوا دايماً قبل ما نتصلوا («عبد» ≠ «عبودي»)
        if ((j.cmd.type == Cmd.Type.CALL) && j.person != null && j.person.score < 85) return true;
        // نص اسم بس («عبد»، «ابو»، «بن»): أسماء كثيرة تبدا بيه، نسألوا دايماً قبل ما نتصلوا
        if (j.cmd.type == Cmd.Type.CALL && j.person != null && partialName(j.cmd.whoFull != null ? j.cmd.whoFull : j.cmd.who)) return true;
        if (!j.cmd.sends() || !Prefs.on(c, Prefs.CONFIRM)) return false;
        String name = j.person != null ? j.person.name : j.msg != null ? j.msg.title : null;
        if (name != null) for (String s : Prefs.skipConfirm(c)) if (Match.score(s, name) >= 80) return false;
        return true;
    }

    // ------------------------------------------------ التنفيذ

    static void run(Activity a, Job j, Progress p, Acc.Done cb) {
        Context c = a.getApplicationContext();
        Acc.Done done = (ok, why) -> H.post(() -> cb.done(ok, why));
        if (j.error != null) { done.done(false, j.error); return; }
        Cmd cmd = j.cmd;
        if (cmd.at > System.currentTimeMillis() + 30_000 && cmd.type != Cmd.Type.ALARM && cmd.type != Cmd.Type.REMIND) {
            Alarms.scheduleCommand(c, j);
            done.done(true, "انحفظ: " + j.summary + " — " + Alarms.whenText(cmd.at));
            return;
        }
        try {
            switch (cmd.type) {
                case SEND: send(a, j, p, done); return;
                case REPLY: {
                    p.step("نرد على " + j.msg.title + "…");
                    boolean ok = Notif.reply(c, j.msg, j.text);
                    if (ok) Memory.person(j.msg.title, null);
                    done.done(ok, ok ? "انبعت الرد لـ" + j.msg.title : "الإشعار انمسح قبل ما نرد");
                    return;
                }
                case CALL: case CALL_BACK: call(a, j, done); return;
                case READ: read(a, cmd, done); return;
                case MISSED_CALLS: missed(a, done); return;
                case ALARM: alarm(a, cmd, done); return;
                case REMIND: {
                    if (cmd.at == 0) { done.done(false, "متى نذكرك؟"); return; }
                    Alarms.scheduleReminder(c, cmd.at, cmd.text == null ? "تذكير" : cmd.text);
                    done.done(true, "نذكرك " + Alarms.whenText(cmd.at) + (cmd.text != null ? ": " + cmd.text : ""));
                    return;
                }
                case TIME: {
                    String t = new SimpleDateFormat("h:mm", Locale.ENGLISH).format(new Date());
                    int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                    String part = hr < 5 ? "بالليل" : hr < 12 ? "الصبح" : hr < 15 ? "الظهر" : hr < 18 ? "العشية" : "بالليل";
                    speakThen(a, "الساعة " + t + " " + part, done, true);
                    return;
                }
                case DATE: speakThen(a, dateText(), done, true); return;
                case BATTERY: {
                    BatteryManager bm = c.getSystemService(BatteryManager.class);
                    int pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                    boolean charging = bm.isCharging();
                    speakThen(a, "الشحن " + pct + " في المية" + (charging ? "، والجوال يشحن" : ""), done, true);
                    return;
                }
                case OPEN: open(a, cmd.app, done); return;
                case SETTINGS: {
                    a.startActivity(new Intent(a, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    done.done(true, "فتحت إعدادات أمر");
                    return;
                }
                case TOGGLE: toggle(a, cmd, done); return;
                case VOLUME: {
                    AudioManager am = c.getSystemService(AudioManager.class);
                    for (int i = 0; i < 2; i++) am.adjustSuggestedStreamVolume(cmd.volumeDir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                            AudioManager.USE_DEFAULT_STREAM_TYPE, i == 1 ? AudioManager.FLAG_SHOW_UI : 0);
                    done.done(true, cmd.volumeDir > 0 ? "علّيت الصوت" : "وطّيت الصوت");
                    return;
                }
                case SCREENSHOT: case LOCK: case HOME: case BACK: {
                    if (Acc.me == null) { done.done(false, "فعّل خدمة «أمر» في إمكانية الوصول"); return; }
                    int act = cmd.type == Cmd.Type.SCREENSHOT ? android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
                            : cmd.type == Cmd.Type.LOCK ? android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                            : cmd.type == Cmd.Type.HOME ? android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                            : android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK;
                    // بعد ما تختفي حركة الأيقونة
                    H.postDelayed(() -> { boolean ok = Acc.me != null && Acc.me.global(act); done.done(ok, ok ? cmd.describe() : "النظام رفض"); }, 700);
                    return;
                }
                default: done.done(false, "ما فهمتش الأمر");
            }
        } catch (SecurityException e) {
            done.done(false, "ناقص إذن: " + e.getMessage());
        } catch (RuntimeException e) {
            done.done(false, "صار خطأ: " + e.getClass().getSimpleName());
        }
    }

    static void speakThen(Context c, String text, Acc.Done done, boolean ok) {
        if (!Prefs.on(c, Prefs.SPEAK_RESULTS)) { done.done(ok, text); return; }
        Speaker.say(c, text, () -> done.done(ok, text));
    }

    // ---- الإرسال

    private static void send(Activity a, Job j, Progress p, Acc.Done done) {
        Context c = a.getApplicationContext();
        if (j.cmd.location) {
            p.step("نجيب موقعك…");
            Locate.now(c, loc -> {
                if (loc == null) { done.done(false, "ما قدرتش نجيب موقعك (شغّل الموقع)"); return; }
                j.text = "موقعي: https://maps.google.com/?q=" + String.format(Locale.ROOT, "%.6f,%.6f", loc.getLatitude(), loc.getLongitude());
                j.cmd.location = false;
                send(a, j, p, done);
            });
            return;
        }
        if (j.msg != null && j.person == null) {
            p.step("نرد على " + j.msg.title + "…");
            boolean ok = Notif.reply(c, j.msg, j.text);
            done.done(ok, ok ? "انبعتت لـ" + j.msg.title : "الإشعار انمسح قبل ما نرد");
            return;
        }
        Memory.person(j.person.name, j.person.number);
        if (j.channel == Cmd.Channel.SMS) { sms(c, j, p, done); return; }
        // واتساب: نفتح المحادثة والنص مكتوب، والخدمة تضغط إرسال
        String pkg = j.waPkg;
        p.step("نفتح واتساب…");
        Intent i = waIntentOverride != null ? new Intent(waIntentOverride) :
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=" + People.intl(j.person.number)
                        + "&text=" + enc(j.text))).setPackage(pkg);
        if (waIntentOverride != null) i.putExtra("text", j.text);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try { a.startActivity(i); }
        catch (RuntimeException e) {
            // بعض النسخ ما تفتحش الرابط: نجربوا رابط واتساب المباشر
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=" + People.intl(j.person.number) + "&text=" + enc(j.text)))
                        .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e2) { done.done(false, "ما قدرتش نفتح واتساب"); return; }
        }
        if (Acc.me == null) { done.done(false, "المحادثة انفتحت والنص مكتوب — فعّل خدمة «أمر» في إمكانية الوصول باش يضغط إرسال بروحه"); return; }
        Acc.me.showPill("نكتب لـ" + j.person.name + "…");
        Acc.me.pressSend(pkg, j.waCopy, 12_000, (ok, why) -> {
            if (Acc.me != null) Acc.me.hidePill();
            if (ok && Prefs.on(c, Prefs.GO_HOME) && Acc.me != null)
                H.postDelayed(() -> { if (Acc.me != null) Acc.me.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); }, 700);
            if (ok) { People.used(c, j.person.number); WaCopy.used(c, j.person.name, j.person.number, j.waCopy); }
            done.done(ok, ok ? "انبعتت رسالة لـ" + j.person.name + " على " + waLabel(c, j) : why);
        });
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    static void sms(Context c, Job j, Progress p, Acc.Done done) {
        if (!People.can(c, Manifest.permission.SEND_SMS)) { done.done(false, "ناقص إذن إرسال الرسائل"); return; }
        p.step("نبعت رسالة لـ" + j.person.name + "…");
        SmsManager sm = People.sms(c, j.sub);
        String action = c.getPackageName() + ".SENT." + System.nanoTime();
        AtomicBoolean fired = new AtomicBoolean();
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent in) {
                if (!fired.compareAndSet(false, true)) return;
                try { ctx.unregisterReceiver(this); } catch (RuntimeException ignored) { }
                boolean ok = getResultCode() == Activity.RESULT_OK;
                if (ok) People.used(ctx, j.person.number);
                done.done(ok, ok ? "انبعتت رسالة نصية لـ" + j.person.name : "الشبكة رفضت الرسالة (كود " + getResultCode() + ")");
            }
        };
        c.registerReceiver(r, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        PendingIntent sent = PendingIntent.getBroadcast(c, (int) (System.nanoTime() & 0xFFFF), new Intent(action).setPackage(c.getPackageName()),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
        ArrayList<String> parts = sm.divideMessage(j.text);
        ArrayList<PendingIntent> sents = new ArrayList<>();
        for (int k = 0; k < parts.size(); k++) sents.add(k == parts.size() - 1 ? sent : null);
        String number = j.person.number.replaceAll("[^0-9+]", "");
        sm.sendMultipartTextMessage(number, null, parts, sents, null);
        H.postDelayed(() -> {
            if (fired.compareAndSet(false, true)) {
                try { c.unregisterReceiver(r); } catch (RuntimeException ignored) { }
                done.done(false, "ما وصلش رد من الشبكة على الرسالة");
            }
        }, 25_000);
    }

    // ---- الاتصال

    private static void call(Activity a, Job j, Acc.Done done) {
        Context c = a.getApplicationContext();
        Memory.person(j.person.name, j.person.number);
        if (j.cmd.channel == Cmd.Channel.WHATSAPP_CALL) {
            Long id = waCallRow(c, j.person.number);
            if (id == null) { done.done(false, "ما لقيتش " + j.person.name + " في واتساب"); return; }
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://com.android.contacts/data/" + id),
                    "vnd.android.cursor.item/vnd.com.whatsapp.voip.call").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (j.waPkg == null) pickWa(c, j);
            String pkg = j.waPkg != null ? j.waPkg : waPackage(c);
            if (pkg != null) i.setPackage(pkg);
            a.startActivity(i);
            // واتساب مزدوج: سامسونج تسأل «أي واتساب؟» — نختاروا النسخة اللي تكلمه بيها
            if (Acc.me != null && !WaCopy.BIZ.equals(j.waCopy)) Acc.me.pickChooserSoon(j.waCopy, 5000);
            WaCopy.used(c, j.person.name, j.person.number, j.waCopy);
            done.done(true, "نتصل بـ" + j.person.name + " على " + waLabel(c, j));
            return;
        }
        if (!People.can(c, Manifest.permission.CALL_PHONE)) { done.done(false, "ناقص إذن الاتصال"); return; }
        TelecomManager tm = c.getSystemService(TelecomManager.class);
        Bundle extras = new Bundle();
        PhoneAccountHandle h = People.account(c, j.sub);
        if (h != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
        tm.placeCall(Uri.fromParts("tel", j.person.number.replaceAll("[^0-9+*#]", ""), null), extras);
        People.used(c, j.person.number);
        done.done(true, "نتصل بـ" + j.person.name);
    }

    static Long waCallRow(Context c, String number) {
        if (!People.can(c, Manifest.permission.READ_CONTACTS)) return null;
        String intl = People.intl(number);
        try (Cursor cur = c.getContentResolver().query(ContactsContract.Data.CONTENT_URI, new String[]{ContactsContract.Data._ID},
                ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.Data.DATA1 + " LIKE ?",
                new String[]{"vnd.android.cursor.item/vnd.com.whatsapp.voip.call", intl + "@%"}, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getLong(0);
        } catch (RuntimeException ignored) { }
        return null;
    }

    /** {رقم، اسم} آخر مكالمة جاية أو فايتة. */
    static String[] lastCaller(Context c) {
        if (!People.can(c, Manifest.permission.READ_CALL_LOG)) return null;
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME},
                CallLog.Calls.TYPE + " IN (" + CallLog.Calls.INCOMING_TYPE + "," + CallLog.Calls.MISSED_TYPE + "," + CallLog.Calls.REJECTED_TYPE + ")",
                null, CallLog.Calls.DATE + " DESC")) {
            if (cur != null && cur.moveToFirst()) return new String[]{cur.getString(0), cur.getString(1)};
        } catch (RuntimeException ignored) { }
        return null;
    }

    private static void missed(Context c, Acc.Done done) {
        if (!People.can(c, Manifest.permission.READ_CALL_LOG)) { done.done(false, "ناقص إذن سجل المكالمات"); return; }
        List<String> who = new ArrayList<>();
        long since = System.currentTimeMillis() - 24 * 3600_000L;
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME},
                CallLog.Calls.TYPE + "=? AND " + CallLog.Calls.DATE + ">?", new String[]{String.valueOf(CallLog.Calls.MISSED_TYPE), String.valueOf(since)},
                CallLog.Calls.DATE + " DESC")) {
            if (cur != null) while (cur.moveToNext() && who.size() < 6) {
                String n = cur.getString(1) != null ? cur.getString(1) : cur.getString(0);
                if (!who.contains(n)) who.add(n);
            }
        } catch (RuntimeException ignored) { }
        String t = who.isEmpty() ? "ما فيش مكالمات فايتة اليوم" : "اتصل بيك: " + String.join("، ", who);
        speakThen(c, t, done, true);
    }

    // ---- القراءة

    private static void read(Context c, Cmd cmd, Acc.Done done) {
        if (Notif.me == null && !Prefs.listenerOn(c)) { done.done(false, "فعّل «قراءة الإشعارات» لـ«أمر»"); return; }
        List<Notif.Msg> l = Notif.latest(cmd.who, cmd.who != null ? 4 : 6);
        if (l.isEmpty()) { speakThen(c, cmd.who != null ? "ما فيش رسايل جديدة من " + cmd.who : "ما فيش رسايل جديدة", done, true); return; }
        StringBuilder b = new StringBuilder();
        if (cmd.who == null) b.append(l.size() == 1 ? "عندك رسالة. " : "عندك " + l.size() + " رسايل. ");
        for (Notif.Msg m : l) {
            b.append(m.title);
            if (!m.app().isEmpty()) b.append(" في ").append(m.app());
            b.append(" قال: ").append(m.text).append(". ");
        }
        Memory.person(l.get(0).title, null);
        speakThen(c, b.toString(), done, true);
    }

    // ---- المنبه

    private static void alarm(Activity a, Cmd cmd, Acc.Done done) {
        if (cmd.at == 0) { done.done(false, "على كم نحط المنبه؟"); return; }
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(cmd.at);
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, k.get(Calendar.HOUR_OF_DAY))
                .putExtra(AlarmClock.EXTRA_MINUTES, k.get(Calendar.MINUTE))
                .putExtra(AlarmClock.EXTRA_MESSAGE, "أمر")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
            done.done(true, "منبه " + Alarms.whenText(cmd.at));
        } catch (RuntimeException e) {
            Alarms.scheduleReminder(a, cmd.at, "منبه");
            done.done(true, "حطيت تنبيه " + Alarms.whenText(cmd.at));
        }
    }

    // ---- التطبيقات

    static final String[][] APP_ALIASES = {
            {"واتساب", "واتس", "الواتس", "الواتساب", "وتساب", "واتس اب", "whatsapp"},
            {"الكاميرا", "كاميرا", "الكاميره", "camera"},
            {"يوتيوب", "اليوتيوب", "youtube"},
            {"فيسبوك", "الفيس", "فيس", "facebook"},
            {"ماسنجر", "messenger"},
            {"انستغرام", "انستا", "الانستا", "انستقرام", "instagram"},
            {"تيك توك", "التيك توك", "tiktok"},
            {"سناب", "سناب شات", "snapchat"},
            {"تيليجرام", "تلغرام", "telegram"},
            {"الاعدادات", "الضبط", "الإعدادات", "settings", "إعدادات"},
            {"الرسائل", "الرسايل", "المسجات", "messages", "رسائلي"},
            {"الهاتف", "التلفون", "phone", "المكالمات"},
            {"المعرض", "الصور", "gallery", "photos", "الاستوديو"},
            {"الساعه", "المنبه", "clock"},
            {"التقويم", "الرزنامه", "calendar"},
            {"خرائط", "الخرائط", "قوقل ماب", "maps"},
            {"كروم", "المتصفح", "chrome", "النت"},
            {"اوتلوك", "الايميل", "البريد", "outlook", "gmail", "جيميل"},
            {"الحاسبه", "حاسبه", "calculator"},
            {"المصرف", "مصرف الواحه", "الواحه", "alwaha", "waha"},
    };

    static ResolveInfo findApp(Context c, String spoken) {
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        String q = Cmd.norm(spoken);
        if (q.startsWith("ال") && q.length() > 3) { /* «الواتساب» */ }
        List<String> keys = new ArrayList<>();
        keys.add(q);
        for (String[] row : APP_ALIASES) for (String s : row) if (Cmd.norm(s).equals(q)) for (String t : row) keys.add(Cmd.norm(t));
        ResolveInfo best = null; int bestScore = 0;
        for (ResolveInfo r : apps) {
            String label = r.loadLabel(pm).toString();
            String ln = Cmd.norm(label);
            String pkg = r.activityInfo.packageName.toLowerCase(Locale.ROOT);
            for (String k : keys) {
                int s = ln.equals(k) ? 100 : ln.startsWith(k) ? 80 : ln.contains(k) ? 60 : pkg.contains(k.replace(" ", "")) && k.matches("[a-z ]+") ? 55 : Match.score(k, label) >= 80 ? 50 : 0;
                if (s > bestScore) { best = r; bestScore = s; }
            }
        }
        return bestScore >= 50 ? best : null;
    }

    private static void open(Activity a, String spoken, Acc.Done done) {
        ResolveInfo r = findApp(a, spoken);
        if (r == null) { done.done(false, "ما لقيتش تطبيق اسمه «" + spoken + "»"); return; }
        Intent i = a.getPackageManager().getLaunchIntentForPackage(r.activityInfo.packageName);
        if (i == null) i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(r.activityInfo.packageName, r.activityInfo.name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.startActivity(i);
        done.done(true, "فتحت " + r.loadLabel(a.getPackageManager()));
    }

    // ---- المفاتيح

    private static void toggle(Context c, Cmd cmd, Acc.Done done) {
        String name = Cmd.toggleName(cmd.toggle);
        String okText = (cmd.on ? "شغّلت " : "طفّيت ") + name;
        switch (cmd.toggle) {
            case TORCH: {
                CameraManager cm = c.getSystemService(CameraManager.class);
                try {
                    for (String id : cm.getCameraIdList()) {
                        Boolean f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                        if (Boolean.TRUE.equals(f)) { cm.setTorchMode(id, cmd.on); done.done(true, okText); return; }
                    }
                    done.done(false, "ما فيش كشاف");
                } catch (Exception e) { done.done(false, "الكشاف مشغول"); }
                return;
            }
            case SILENT: case VIBRATE: case SOUND: {
                AudioManager am = c.getSystemService(AudioManager.class);
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                int mode = cmd.toggle == Cmd.Toggle.SILENT ? AudioManager.RINGER_MODE_SILENT
                        : cmd.toggle == Cmd.Toggle.VIBRATE ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL;
                if (!nm.isNotificationPolicyAccessGranted() && mode != AudioManager.RINGER_MODE_VIBRATE && am.getRingerMode() != AudioManager.RINGER_MODE_VIBRATE) {
                    if (mode == AudioManager.RINGER_MODE_SILENT) { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); done.done(true, "حطيته هزاز (للصامت التام فعّل إذن «عدم الإزعاج»)"); return; }
                }
                try { am.setRingerMode(mode); }
                catch (SecurityException e) { done.done(false, "فعّل إذن «عدم الإزعاج» لـ«أمر»"); return; }
                done.done(true, cmd.toggle == Cmd.Toggle.SILENT ? "حطيته صامت" : cmd.toggle == Cmd.Toggle.VIBRATE ? "حطيته هزاز" : "رجّعت الصوت");
                return;
            }
            case DND: {
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                if (!nm.isNotificationPolicyAccessGranted()) { done.done(false, "فعّل إذن «عدم الإزعاج» لـ«أمر»"); return; }
                nm.setInterruptionFilter(cmd.on ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALL);
                done.done(true, okText);
                return;
            }
            default: {
                if (Acc.me == null) { done.done(false, "فعّل خدمة «أمر» في إمكانية الوصول"); return; }
                Acc.me.tile(cmd.toggle, cmd.on, (ok, why) -> done.done(ok, ok ? okText : why));
            }
        }
    }

    // ---- التاريخ

    static String dateText() {
        Calendar now = Calendar.getInstance();
        String[] days = {"", "الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
        String[] months = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
        String g = days[now.get(Calendar.DAY_OF_WEEK)] + " " + now.get(Calendar.DAY_OF_MONTH) + " " + months[now.get(Calendar.MONTH)] + " " + now.get(Calendar.YEAR);
        try {
            IslamicCalendar ic = new IslamicCalendar();
            ic.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            ic.setTimeInMillis(now.getTimeInMillis());
            String[] hm = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};
            g += "، الموافق " + ic.get(IslamicCalendar.DAY_OF_MONTH) + " " + hm[ic.get(IslamicCalendar.MONTH)] + " " + ic.get(IslamicCalendar.YEAR);
        } catch (RuntimeException ignored) { }
        return "اليوم " + g;
    }

    // ---- حفظ أمر مجدول

    static JSONObject toJson(Job j) {
        JSONObject o = new JSONObject();
        try {
            o.put("type", j.cmd.type.name());
            o.put("channel", j.channel.name());
            o.put("cmdChannel", j.cmd.channel.name());
            o.put("text", j.text);
            o.put("location", j.cmd.location);
            o.put("sub", j.sub);
            o.put("summary", j.summary);
            o.put("raw", j.cmd.raw);
            if (j.person != null) { o.put("name", j.person.name); o.put("number", j.person.number); }
            if (j.waPkg != null) o.put("wa", j.waPkg);
            if (j.waCopy != null) o.put("waCopy", j.waCopy);
        } catch (Exception ignored) { }
        return o;
    }

    static Job fromJson(JSONObject o) {
        Job j = new Job();
        j.cmd = new Cmd();
        j.cmd.type = Cmd.Type.valueOf(o.optString("type", "UNKNOWN"));
        j.cmd.channel = Cmd.Channel.valueOf(o.optString("cmdChannel", "ANY"));
        j.cmd.location = o.optBoolean("location");
        j.cmd.raw = o.optString("raw");
        j.channel = Cmd.Channel.valueOf(o.optString("channel", "ANY"));
        j.text = o.optString("text", null);
        j.cmd.text = j.text;
        j.sub = o.optInt("sub", -1);
        j.summary = o.optString("summary");
        j.waPkg = o.optString("wa", null);
        j.waCopy = o.optString("waCopy", null);
        if (o.has("number")) j.person = new People.Person(o.optString("name"), o.optString("number"), 0);
        return j;
    }
}
