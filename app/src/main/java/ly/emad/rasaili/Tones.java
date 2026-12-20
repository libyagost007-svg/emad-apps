package ly.emad.rasaili;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** نغمة لكل خط، تقارير التسليم وإشعارها، صوت الإرسال، وتأكيد الخط قبل الإرسال. */
final class Tones {
    private Tones() { }

    // مفاتيح الضبط
    static final String CONFIRM = "confirm_line", DELIVERY = "delivery_reports", DELIVERY_NOTIF = "delivery_notif",
            SEND_SOUND = "send_sound", DELIVERY_TONE = "delivery_tone";

    static final String CH_DELIVERY = "delivery";

    // ---------------- النغمات ----------------

    /** null = نغمة الجوال الافتراضية، "" = صامت. */
    static String toneOf(Context c, String key) { return Prefs.get(c).getString(key, null); }

    static Uri uriOf(String s) {
        if (s == null) return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (s.isEmpty()) return null;
        return Uri.parse(s);
    }

    static String toneName(Context c, String key) {
        String s = toneOf(c, key);
        if (s == null) return "نغمة الجوال الافتراضية";
        if (s.isEmpty()) return "صامت";
        try {
            Ringtone r = RingtoneManager.getRingtone(c, Uri.parse(s));
            if (r != null) return r.getTitle(c);
        } catch (Exception ignored) { }
        return "نغمة مختارة";
    }

    static String lineKey(int sub) { return "tone_sub_" + sub; }

    /** قناة الرسائل الواردة لهذا الخط. تُنشأ قناة جديدة كلما تغيّرت النغمة (أندرويد لا يسمح بتغيير صوت قناة موجودة). */
    static String msgChannel(Context c, int sub) {
        if (sub < 0) return Notify.CH_MSG;
        String key = lineKey(sub);
        if (!Prefs.get(c).contains(key)) return Notify.CH_MSG; // بدون نغمة خاصة: القناة العامة
        int v = Prefs.get(c).getInt(key + "_v", 0);
        String id = "msg_sub_" + sub + "_" + v;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, "رسائل " + Sims.name(c, sub), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("الرسائل الواردة على هذا الخط");
            ch.setSound(uriOf(toneOf(c, key)), audio());
            ch.enableVibration(true);
            if (android.os.Build.VERSION.SDK_INT >= 29) ch.setAllowBubbles(true);
            nm.createNotificationChannel(ch);
        }
        return id;
    }

    static String deliveryChannel(Context c) {
        int v = Prefs.get(c).getInt(DELIVERY_TONE + "_v", 0);
        String id = CH_DELIVERY + "_" + v;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, "تقارير التسليم", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("إشعار لما تتسلّم رسالتك");
            ch.setSound(uriOf(toneOf(c, DELIVERY_TONE)), audio());
            nm.createNotificationChannel(ch);
        }
        return id;
    }

    private static AudioAttributes audio() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    }

    /** حفظ نغمة جديدة وإعادة إنشاء القناة. */
    static void setTone(Context c, String key, Uri uri) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        int v = Prefs.get(c).getInt(key + "_v", 0);
        String old = key.equals(DELIVERY_TONE) ? CH_DELIVERY + "_" + v : key.startsWith("tone_sub_") ? "msg_sub_" + key.substring(9) + "_" + v : null;
        if (old != null) try { nm.deleteNotificationChannel(old); } catch (Exception ignored) { }
        Prefs.get(c).edit().putString(key, uri == null ? "" : uri.toString()).putInt(key + "_v", v + 1).apply();
    }

    static Intent picker(Context c, String key, String title) {
        String cur = toneOf(c, key);
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        if (cur != null) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, cur.isEmpty() ? null : Uri.parse(cur));
        return i;
    }

    // ---------------- صوت الإرسال ----------------

    /** 1 أو 2 أو 0 (بدون). */
    static int sendSound(Context c) { return Prefs.get(c).getInt(SEND_SOUND, 1); }

    static String sendSoundName(int s) { return s == 0 ? "بدون صوت" : s == 1 ? "الصوت 1 (انسياب)" : "الصوت 2 (نقرة)"; }

    static void playSend(Context c) { play(c, sendSound(c)); }

    static void play(Context c, int which) {
        if (which == 0) return;
        try {
            MediaPlayer mp = MediaPlayer.create(c.getApplicationContext(), which == 2 ? R.raw.send_2 : R.raw.send_1,
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(), 0);
            if (mp == null) return;
            mp.setOnCompletionListener(MediaPlayer::release);
            mp.start();
        } catch (Exception ignored) { }
    }

    // ---------------- تأكيد الخط قبل الإرسال ----------------

    /** يسأل «الإرسال بأي خط؟» ثم يرجع الخط المختار. خط التجوال أول خيار ومميّز. */
    static void confirmLine(Activity a, String address, java.util.function.IntConsumer go) {
        int def = Sims.forAddress(a, address);
        List<Sims.Line> lines = Sims.lines(a);
        if (!Prefs.on(a, CONFIRM, true) || lines.isEmpty()) { go.accept(def); return; }
        // خط المحادثة أو خط التجوال في الأعلى
        lines.sort((x, y) -> Boolean.compare(y.id == def, x.id == def));
        LinearLayout list = Ui.col(a);
        android.app.AlertDialog[] h = new android.app.AlertDialog[1];
        int roam = Sims.roamingLine(a);
        for (Sims.Line l : lines) {
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
            r.setBackground(Ui.round(l.id == def ? (Ui.dark ? 0xFF143D35 : 0xFFE4F4F0) : (Ui.dark ? 0xFF2E2E31 : 0xFFF3F3F5), Ui.dp(a, 18)));
            TextView slot = Ui.text(a, "" + (l.slot + 1), 14, 0xFFFFFFFF, true);
            slot.setGravity(Gravity.CENTER);
            slot.setBackground(Ui.round(l.id == roam ? 0xFFE35A16 : 0xFF1AAB93, Ui.dp(a, 8)));
            r.addView(slot, new LinearLayout.LayoutParams(Ui.dp(a, 28), Ui.dp(a, 28)));
            LinearLayout tx = Ui.col(a);
            tx.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
            tx.addView(Ui.text(a, l.name, 16.5f, Ui.TEXT, true));
            if (l.id == roam) tx.addView(Ui.text(a, "خط التجوال", 12.5f, 0xFFE35A16, false));
            r.addView(tx, Ui.lpw(1));
            r.setContentDescription("إرسال عبر " + l.name);
            Ui.ripple(r, true);
            final int id = l.id;
            r.setOnClickListener(v -> { if (h[0] != null) h[0].dismiss(); go.accept(id); });
            LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP);
            p.bottomMargin = Ui.dp(a, 8);
            list.addView(r, p);
        }
        h[0] = Ui.dialog(a, "الإرسال بأي خط؟", list, null, null, "إلغاء");
    }

    // ---------------- إشعار التسليم بشكل سامسونق ----------------

    /** الظرف الأبيض اللي يظهر يمين البطاقة. */
    static Bitmap envelope(Context c) {
        int w = Ui.dp(c, 48), h = Ui.dp(c, 48);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        float sw = Ui.dp(c, 2.6f);
        p.setStrokeWidth(sw);
        p.setColor(0xFFFFFFFF);
        RectF r = new RectF(sw, h * 0.2f, w - sw, h * 0.8f);
        cv.drawRoundRect(r, Ui.dp(c, 4), Ui.dp(c, 4), p);
        android.graphics.Path v = new android.graphics.Path();
        v.moveTo(r.left + sw, r.top + sw);
        v.lineTo(w / 2f, h * 0.52f);
        v.lineTo(r.right - sw, r.top + sw);
        cv.drawPath(v, p);
        return b;
    }

    /** «تقرير التوصيل — الاسم : تم التسليم.» */
    static void deliveredNotice(Context c, long thread, String address) {
        if (!Prefs.on(c, DELIVERY_NOTIF, true)) return;
        String name = Contacts.display(c, address);
        Notification n = new Notification.Builder(c, deliveryChannel(c))
                .setSmallIcon(R.drawable.ic_stat_delivered)
                .setLargeIcon(envelope(c))
                .setContentTitle("تقرير التوصيل")
                .setContentText(name + " : تم التسليم")
                .setWhen(System.currentTimeMillis()).setShowWhen(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setColor(0xFF1AAB93)
                .setAutoCancel(true)
                .setContentIntent(Notify.openChat(c, thread, address))
                .build();
        try { c.getSystemService(NotificationManager.class).notify(Notify.idFor(thread) + 300000, n); } catch (Exception ignored) { }
    }
}
