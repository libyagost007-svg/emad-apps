package ly.emad.amr;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** التذكيرات والأوامر المجدولة («الساعة تمانية ابعت لخالد …»). */
public class Alarms extends BroadcastReceiver {
    static final String REMIND = "ly.emad.amr.REMIND", RUN = "ly.emad.amr.RUN_LATER";

    static String whenText(long at) {
        Calendar now = Calendar.getInstance(), t = Calendar.getInstance();
        t.setTimeInMillis(at);
        long mins = Math.round((at - now.getTimeInMillis()) / 60000.0);
        String clock = new SimpleDateFormat("h:mm", Locale.ENGLISH).format(new Date(at));
        int h = t.get(Calendar.HOUR_OF_DAY);
        String part = h < 5 ? "بالليل" : h < 12 ? "الصبح" : h < 15 ? "الظهر" : h < 18 ? "العشية" : "بالليل";
        if (mins > 0 && mins < 60) return "بعد " + mins + " دقيقة";
        String day;
        int dd = t.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR) + 365 * (t.get(Calendar.YEAR) - now.get(Calendar.YEAR));
        day = dd == 0 ? "اليوم" : dd == 1 ? "بكرة" : dd == 2 ? "بعد بكرة" : new SimpleDateFormat("d/M", Locale.ENGLISH).format(new Date(at));
        return day + " الساعة " + clock + " " + part;
    }

    private static void set(Context c, long at, PendingIntent pi) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        try {
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void scheduleReminder(Context c, long at, String text) {
        int id = (int) (at / 1000 % 100000) + text.hashCode() % 1000;
        Intent i = new Intent(c, Alarms.class).setAction(REMIND).putExtra("text", text).putExtra("id", id);
        set(c, at, PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    static void scheduleCommand(Context c, Runner.Job j) {
        int id = (int) (j.cmd.at / 1000 % 100000);
        Intent i = new Intent(c, Alarms.class).setAction(RUN).putExtra("job", Runner.toJson(j).toString()).putExtra("id", id);
        set(c, j.cmd.at, PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    @Override public void onReceive(Context c, Intent in) {
        int id = in.getIntExtra("id", 1);
        if (REMIND.equals(in.getAction())) {
            String text = in.getStringExtra("text");
            Notes.remind(c, 8000 + id, "تذكير", text, null);
            Memory.log(c, "تذكير", text, true);
            return;
        }
        if (RUN.equals(in.getAction())) {
            try {
                Runner.Job j = Runner.fromJson(new JSONObject(in.getStringExtra("job")));
                if (j.cmd.type == Cmd.Type.SEND && j.channel == Cmd.Channel.SMS && j.person != null && j.text != null) {
                    // الرسالة النصية تنبعت في وقتها بدون ما تلمس شي
                    PendingResult pr = goAsync();
                    Runner.sms(c.getApplicationContext(), j, s -> { }, (ok, why) -> {
                        Notes.done(c, ok, ok ? "تم التنفيذ في وقته" : "تعذّر الأمر المجدول", why);
                        Memory.log(c, j.cmd.raw, why, ok);
                        pr.finish();
                    });
                    return;
                }
                // واتساب والمكالمات تحتاج الشاشة: إشعار تضغطه.
                Intent tap = new Intent(c, Tap.class).putExtra(Tap.EXTRA_JOB, in.getStringExtra("job"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                PendingIntent pi = PendingIntent.getActivity(c, 9000 + id, tap, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                Notes.remind(c, 9000 + id, "حان وقت الأمر", j.summary + "\nاضغط للتنفيذ", pi);
            } catch (Exception ignored) { }
        }
    }
}
