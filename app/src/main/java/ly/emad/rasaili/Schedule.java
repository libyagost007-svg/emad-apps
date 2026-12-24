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

    static final String[] REPEAT = Repeat.NAMES;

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
                    repeatDialog(a, c.getTimeInMillis(), r -> {
                        int sub = Sims.forAddress(a, addresses.split(",")[0].trim());
                        long id = Db.get(a).addSched(addresses, msg, c.getTimeInMillis(), r, -1, Repeat.anchor(r, c.getTimeInMillis(), HijriIcu.I));
                        Db.Sched s = Db.get(a).sched(id);
                        if (s != null) Receivers.schedule(a, s);
                        exactCheck(a);
                        Ui.toast(a, "ستُرسل " + Rows.when(a, c.getTimeInMillis()) + " " + Rows.time(c.getTimeInMillis()) + " عبر " + Sims.name(a, sub)
                                + (r == Repeat.ONCE ? "" : " · " + Repeat.SHORT[r]));
                        if (done != null) done.run();
                    });
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show();
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        }, "إلغاء");
    }

    /** نافذة التكرار: التاريخ الميلادي وتحته الهجري، والخيارات بشرح بسيط. */
    static void repeatDialog(Activity a, long at, java.util.function.IntConsumer pick) {
        LinearLayout box = Ui.col(a);
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(at);
        LinearLayout dates = Ui.row(a);
        LinearLayout gd = Ui.col(a);
        gd.setGravity(android.view.Gravity.CENTER);
        gd.setBackground(Ui.round(Ui.dark ? 0xFF2E2E31 : 0xFFF2F2F5, Ui.dp(a, 16)));
        gd.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        gd.addView(Ui.text(a, Rows.latinDigits(new java.text.SimpleDateFormat("EEEE d MMMM yyyy", new java.util.Locale("ar")).format(c.getTime())), 14.5f, Ui.TEXT, false));
        String hij = HijriIcu.label(at);
        android.widget.TextView hv = Ui.text(a, hij, 12.5f, Ui.dark ? 0xFF7DA6FF : 0xFF1F5FE0, false);
        hv.setContentDescription("التاريخ الهجري " + hij);
        gd.addView(hv);
        dates.addView(gd, Ui.lpw(1.5f));
        android.widget.TextView tv = Ui.text(a, Rows.time(at), 15, Ui.TEXT, false);
        tv.setGravity(android.view.Gravity.CENTER);
        tv.setBackground(Ui.round(Ui.dark ? 0xFF2E2E31 : 0xFFF2F2F5, Ui.dp(a, 16)));
        tv.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, Ui.MATCH, 1f);
        tp.setMarginStart(Ui.dp(a, 8));
        dates.addView(tv, tp);
        box.addView(dates);
        android.widget.TextView lab = Ui.text(a, "التكرار", 13.5f, Ui.SUB, false);
        lab.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 2));
        box.addView(lab);
        int[] h = null;
        try { h = HijriIcu.I.toHijri(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)); } catch (Exception ignored) { }
        String[] titles = {"مرة واحدة", "كل يوم", "كل أسبوع", "كل شهر", "كل سنة", "كل سنة بالهجري"};
        String[] subs = {null, null,
                "يوم " + Rows.latinDigits(new java.text.SimpleDateFormat("EEEE", new java.util.Locale("ar")).format(c.getTime())),
                "يوم " + c.get(Calendar.DAY_OF_MONTH) + " من كل شهر",
                "نفس التاريخ الميلادي، مثل عيد الميلاد",
                h == null ? "للأعياد ورمضان" : "كل " + Repeat.hijriDayMonth(h[1], h[2]) + "، للأعياد ورمضان"};
        int[] sel = {0};
        java.util.List<android.view.View> dots = new java.util.ArrayList<>();
        for (int i = 0; i < titles.length; i++) {
            final int r = i;
            LinearLayout row = Ui.row(a);
            row.setPadding(0, Ui.dp(a, 9), 0, Ui.dp(a, 9));
            android.view.View dot = new android.view.View(a);
            dots.add(dot);
            row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
            LinearLayout tx = Ui.col(a);
            tx.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 6), 0);
            tx.addView(Ui.start(Ui.text(a, titles[i], 16, Ui.TEXT, false)));
            if (subs[i] != null) tx.addView(Ui.start(Ui.text(a, subs[i], 12.5f, Ui.SUB, false)));
            row.addView(tx, Ui.lpw(1));
            row.setContentDescription(titles[i]);
            Ui.ripple(row, true);
            row.setOnClickListener(v -> { sel[0] = r; paint(a, dots, sel[0]); });
            box.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        paint(a, dots, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        Ui.dialog(a, "موعد الرسالة", sv, "جدولة", () -> pick.accept(sel[0]), "إلغاء");
    }

    private static void paint(Activity a, java.util.List<android.view.View> dots, int sel) {
        for (int k = 0; k < dots.size(); k++) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            boolean on = k == sel;
            g.setStroke(Ui.dp(a, on ? 6 : 2), on ? Ui.TOGGLE_ON : 0xFF8E8E93);
            g.setColor(on ? 0xFFFFFFFF : 0x00000000);
            dots.get(k).setBackground(g);
            dots.get(k).setContentDescription(on ? "مختار" : null);
        }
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
