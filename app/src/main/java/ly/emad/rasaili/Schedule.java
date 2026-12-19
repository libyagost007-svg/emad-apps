package ly.emad.rasaili;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.Calendar;

/** جدولة رسالة: التاريخ، الوقت، التكرار. */
final class Schedule {
    private Schedule() { }

    static final String[] REPEAT = {"مرة واحدة", "يومياً", "أسبوعياً", "شهرياً"};

    static void ask(Activity a, String addresses, String text, Runnable done) {
        LinearLayout box = Ui.col(a);
        EditText body = new EditText(a);
        body.setHint("نص الرسالة");
        body.setText(text);
        body.setTextColor(Ui.TEXT);
        body.setHintTextColor(Ui.SUB);
        box.addView(body);
        Ui.dialog(a, "رسالة مجدولة", box, "اختيار الوقت", () -> {
            String msg = body.getText().toString().trim();
            if (msg.isEmpty()) { Ui.toast(a, "اكتب الرسالة أولاً"); return; }
            Calendar c = Calendar.getInstance();
            c.add(Calendar.MINUTE, 5);
            new DatePickerDialog(a, (v, y, m, d) -> {
                c.set(y, m, d);
                new TimePickerDialog(a, (tv, h, min) -> {
                    c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, min); c.set(Calendar.SECOND, 0);
                    if (c.getTimeInMillis() < System.currentTimeMillis()) { Ui.toast(a, "اختر وقتاً في المستقبل"); return; }
                    Ui.choose(a, "التكرار", REPEAT, r -> {
                        int sub = Sims.forAddress(a, addresses.split(",")[0].trim());
                        long id = Db.get(a).addSched(addresses, msg, c.getTimeInMillis(), r, -1);
                        Db.Sched s = Db.get(a).sched(id);
                        if (s != null) Receivers.schedule(a, s);
                        exactCheck(a);
                        Ui.toast(a, "ستُرسل " + Rows.when(a, c.getTimeInMillis()) + " " + Rows.time(c.getTimeInMillis()) + " عبر " + Sims.name(a, sub));
                        if (done != null) done.run();
                    });
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show();
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        }, "إلغاء");
    }

    /** على أندرويد 12+ قد يحتاج التطبيق إذن «المنبهات والتذكيرات» ليرسل في الدقيقة نفسها. */
    static void exactCheck(Activity a) {
        if (Build.VERSION.SDK_INT >= 31 && !a.getSystemService(AlarmManager.class).canScheduleExactAlarms()) {
            Ui.dialog(a, "دقة الموعد", Ui.text(a, "ليُرسل في الدقيقة المحددة بالضبط، فعّل «المنبهات والتذكيرات» لتطبيق رسائلي. بدونه قد يتأخر الإرسال قليلاً.", 15, Ui.TEXT, false),
                    "تفعيل", () -> {
                        try { a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + a.getPackageName()))); }
                        catch (Exception ignored) { }
                    }, "لاحقاً");
        }
    }
}
