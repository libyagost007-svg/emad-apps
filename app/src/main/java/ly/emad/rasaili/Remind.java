package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.DatePickerDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/** «ذكّرني بعدين» على أي رسالة: بعد ساعة، بعد 3 ساعات، الليلة، بكرة الصبح، أو وقت تختاره. */
final class Remind {
    private Remind() { }

    private static PendingIntent pi(Context c, long id) {
        Intent i = new Intent(c, Receivers.Alarm.class).putExtra("id", id).putExtra("kind", "remind").setData(Uri.parse("rasaili://remind/" + id));
        return PendingIntent.getBroadcast(c, (int) (id % 100000) + 700000, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context c, long id, long at) { Receivers.exact(c, Math.max(at, System.currentTimeMillis() + 2000), pi(c, id)); }

    static void cancel(Context c, long id) {
        c.getSystemService(AlarmManager.class).cancel(pi(c, id));
        Db.get(c).deleteReminder(id);
        Notify.cancelId(c, Notify.remindId(id));
    }

    static long add(Context c, Sms.Msg m, long at) {
        long id = Db.get(c).addReminder(m.id, m.thread, m.address, m.body, at);
        schedule(c, id, at);
        return id;
    }

    static void fire(Context c, long id) {
        Db.Rem r = Db.get(c).reminder(id);
        if (r == null) return;
        Notify.reminder(c, r);
    }

    static void snooze(Context c, long id, long ms) {
        Db.Rem r = Db.get(c).reminder(id);
        if (r == null) return;
        long at = System.currentTimeMillis() + ms;
        Db.get(c).setReminderAt(id, at);
        schedule(c, id, at);
    }

    static void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Db.Rem r : Db.get(c).reminders()) {
            if (r.at > now) schedule(c, r.id, r.at);
            else if (now - r.at > 7L * 24 * 3600 * 1000) Db.get(c).deleteReminder(r.id); // تذكير قديم انتهى
        }
    }

    /** تذكير قادم لهذه الرسالة، أو null. */
    static Db.Rem pending(Context c, long msg) {
        Db.Rem r = Db.get(c).reminderForMsg(msg);
        return r != null && r.at > System.currentTimeMillis() ? r : null;
    }

    // ---------------- نافذة «ذكّرني بالرسالة» ----------------
    static void sheet(Activity a, Sms.Msg m) {
        String name = Contacts.display(a, m.address);
        String body = m.body.length() > 40 ? m.body.substring(0, 40) + "…" : m.body;
        LinearLayout box = Ui.col(a);
        TextView sub = Ui.text(a, "«" + body + "» · " + name, 13, Ui.SUB, false);
        sub.setPadding(0, 0, 0, Ui.dp(a, 8));
        box.addView(sub);
        android.app.AlertDialog[] d = new android.app.AlertDialog[1];
        long now = System.currentTimeMillis();
        Calendar tonight = Calendar.getInstance();
        tonight.set(Calendar.HOUR_OF_DAY, 20); tonight.set(Calendar.MINUTE, 0); tonight.set(Calendar.SECOND, 0); tonight.set(Calendar.MILLISECOND, 0);
        Calendar morning = Calendar.getInstance();
        morning.add(Calendar.DAY_OF_MONTH, 1);
        morning.set(Calendar.HOUR_OF_DAY, 9); morning.set(Calendar.MINUTE, 0); morning.set(Calendar.SECOND, 0); morning.set(Calendar.MILLISECOND, 0);
        long[] times = {now + 3600_000L, now + 3 * 3600_000L, tonight.getTimeInMillis(), morning.getTimeInMillis()};
        String[] labels = {"بعد ساعة", "بعد 3 ساعات", "الليلة", "غداً صباحاً"};
        for (int k = 0; k < times.length; k++) {
            if (k == 2 && times[2] - now < 30 * 60_000L) continue; // الليلة فاتت
            final long t = times[k];
            box.addView(option(a, labels[k], Rows.time(t), () -> { d[0].dismiss(); save(a, m, t); }));
        }
        box.addView(option(a, "اختر وقتاً…", null, () -> { d[0].dismiss(); pick(a, m); }));
        d[0] = Ui.dialog(a, "ذكّرني بالرسالة", box, null, null, "إلغاء");
    }

    private static LinearLayout option(Activity a, String label, String time, Runnable r) {
        LinearLayout row = Ui.row(a);
        row.setPadding(Ui.dp(a, 4), Ui.dp(a, 13), Ui.dp(a, 4), Ui.dp(a, 13));
        row.addView(Ui.text(a, label, 16.5f, Ui.TEXT, false), Ui.lpw(1));
        if (time != null) {
            TextView t = Ui.text(a, time, 13.5f, Ui.SUB, false);
            t.setGravity(Gravity.END);
            row.addView(t);
        }
        row.setContentDescription(label);
        Ui.ripple(row, true);
        row.setOnClickListener(v -> r.run());
        return row;
    }

    private static void pick(Activity a, Sms.Msg m) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.HOUR_OF_DAY, 1);
        new DatePickerDialog(a, (v, y, mo, d) -> {
            c.set(y, mo, d);
            new TimePickerDialog(a, (tv, h, min) -> {
                c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, min); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
                if (c.getTimeInMillis() <= System.currentTimeMillis()) { Ui.toast(a, "اختر وقتاً لاحقاً"); return; }
                save(a, m, c.getTimeInMillis());
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private static void save(Activity a, Sms.Msg m, long at) {
        Receivers.FAST.execute(() -> add(a, m, at));
        Schedule.exactCheck(a);
        Ui.toast(a, "سنذكّرك " + Rows.when(a, at) + (android.text.format.DateUtils.isToday(at) ? "" : " " + Rows.time(at)));
    }
}
