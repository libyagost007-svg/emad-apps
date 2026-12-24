package ly.emad.rasaili;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/**
 * إشعارات كل خط: نغمة الواردة والاهتزاز، نغمة الإرسال ومستواها، نغمة التسليم وشكل إشعاره،
 * وتأكيد الخط قبل الإرسال. sub = -1 معناه «كل الرسائل» لما ما فيش إذن لقراءة الخطوط.
 */
final class Tones {
    private Tones() { }

    // عامة
    static final String CONFIRM = "confirm_line", DELIVERY = "delivery_reports", DELIVERY_NOTIF = "delivery_notif",
            SEND_SOUND = "send_sound", DELIVERY_TONE = "delivery_tone", DELIVERY_STYLE = "delivery_style";

    static final int DELIVERY_ID = 777000;
    static final String[] VIB_NAMES = {"أساسي", "قصير", "نبضتين", "طويل"};
    static final String[] STYLE_NAMES = {"أيقونة التطبيق يمين والظرف يسار", "الظرف يمين (أقرب للأصلي)", "أيقونة التطبيق فقط"};
    static final String[] SEND_NAMES = {"بدون صوت", "الصوت 1 (انسياب)", "الصوت 2 (نقرة)", "نغمة من الجوال"};

    private static SharedPreferences p(Context c) { return Prefs.get(c); }

    // مفاتيح كل خط
    static String inKey(int sub) { return "tone_sub_" + sub; }
    static String dKey(int sub) { return "dtone_" + sub; }
    static String sendUriKey(int sub) { return "send_uri_" + sub; }
    static String lineKey(int sub) { return inKey(sub); }

    // ---------------- قراءة الإعدادات ----------------

    static boolean notifOn(Context c, int sub) { return p(c).getBoolean("notif_on_" + sub, true); }
    static void setNotifOn(Context c, int sub, boolean v) { p(c).edit().putBoolean("notif_on_" + sub, v).apply(); }

    static boolean vibOn(Context c, int sub) { return p(c).getBoolean("vib_" + sub, true); }
    static int vibPattern(Context c, int sub) { int v = p(c).getInt("vibpat_" + sub, 0); return v < 0 || v > 3 ? 0 : v; }

    static void setVib(Context c, int sub, boolean v) { p(c).edit().putBoolean("vib_" + sub, v).apply(); bumpLine(c, sub); }
    static void setVibPattern(Context c, int sub, int v) { p(c).edit().putInt("vibpat_" + sub, v).apply(); bumpLine(c, sub); }

    static long[] pattern(int v) {
        switch (v) {
            case 1: return new long[]{0, 120};
            case 2: return new long[]{0, 180, 120, 180};
            case 3: return new long[]{0, 650};
            default: return new long[]{0, 280};
        }
    }

    /** يهز الجوال بالنمط المختار وقت الاختيار. */
    static void vibrate(Context c, int v) {
        try {
            Vibrator vb = c.getSystemService(Vibrator.class);
            if (vb != null) vb.vibrate(VibrationEffect.createWaveform(pattern(v), -1));
        } catch (Exception ignored) { }
    }

    /** null = نغمة الجوال الافتراضية، "" = صامت. */
    static String toneOf(Context c, String key) { return p(c).getString(key, null); }

    static Uri uriOf(String s) {
        if (s == null) return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (s.isEmpty()) return null;
        return Uri.parse(s);
    }

    static String toneName(Context c, String key) {
        String s = toneOf(c, key);
        if (s != null && !s.isEmpty()) {
            String t = p(c).getString(key + "_title", null);
            if (t != null && !t.isEmpty()) return t;
        }
        return nameOf(c, s);
    }

    static String nameOf(Context c, String s) {
        if (s == null) return "نغمة الجوال الافتراضية";
        if (s.isEmpty()) return "صامت";
        try {
            Ringtone r = RingtoneManager.getRingtone(c, Uri.parse(s));
            if (r != null) return r.getTitle(c);
        } catch (Exception ignored) { }
        return "نغمة مختارة";
    }

    static String deliveryToneRaw(Context c, int sub) {
        if (p(c).contains(dKey(sub))) return p(c).getString(dKey(sub), null);
        return p(c).getString(DELIVERY_TONE, null); // من نسخة 1.6
    }

    static String deliveryToneName(Context c, int sub) {
        return p(c).contains(dKey(sub)) ? toneName(c, dKey(sub)) : toneName(c, DELIVERY_TONE);
    }

    static boolean deliveryNotifOn(Context c, int sub) { return p(c).getBoolean("dnotif_" + sub, Prefs.on(c, DELIVERY_NOTIF, true)); }
    static void setDeliveryNotif(Context c, int sub, boolean v) { p(c).edit().putBoolean("dnotif_" + sub, v).apply(); }

    static int deliveryStyle(Context c) { int s = p(c).getInt(DELIVERY_STYLE, 2); return s < 1 || s > 3 ? 2 : s; }
    static void setDeliveryStyle(Context c, int s) { p(c).edit().putInt(DELIVERY_STYLE, s).apply(); }

    // ---------------- القنوات ----------------

    /** أول تشغيل بعد 1.6: نمسح قنوات النسخة القديمة باش ما تتلخبطش مع الجديدة. */
    private static void migrate(Context c, NotificationManager nm) {
        if (p(c).getBoolean("tones_v2", false)) return;
        try {
            for (NotificationChannel ch : nm.getNotificationChannels()) {
                String id = ch.getId();
                if (id.startsWith("msg_sub_") || id.startsWith("delivery_")) nm.deleteNotificationChannel(id);
            }
        } catch (Exception ignored) { }
        p(c).edit().putBoolean("tones_v2", true).apply();
    }

    private static boolean lineCustom(Context c, int sub) {
        SharedPreferences s = p(c);
        return s.contains(inKey(sub)) || s.contains("vib_" + sub) || s.contains("vibpat_" + sub);
    }

    private static String lineTitle(Context c, int sub) { return sub >= 0 ? Sims.name(c, sub) : "كل الخطوط"; }

    /** قناة الرسائل الواردة لهذا الخط. أندرويد ما يسمحش بتغيير صوت قناة موجودة، فكل تعديل يعمل قناة جديدة. */
    static String msgChannel(Context c, int sub) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        migrate(c, nm);
        if (!lineCustom(c, sub)) return Notify.CH_MSG;
        ensureOurs(c, inKey(sub));
        healCopy(c, sub);
        String id = "line_" + sub + "_" + p(c).getInt("chv_" + sub, 0);
        NotificationChannel had = nm.getNotificationChannel(id);
        if (had != null && !sameSound(had.getSound(), uriOf(toneOf(c, inKey(sub)))) && !p(c).getBoolean("healed_" + id, false)) {
            // القناة موجودة لكن صوتها مش النغمة المختارة (رجعت قناة قديمة، أو النظام بدّلها بالافتراضية): نعملها من جديد مرة وحدة
            android.util.Log.w("Rasaili", "line channel " + id + " sound " + had.getSound() + " is not the chosen tone; recreating");
            p(c).edit().putBoolean("healed_" + id, true).apply();
            bumpLine(c, sub);
            id = "line_" + sub + "_" + p(c).getInt("chv_" + sub, 0);
            had = null;
        }
        if (had == null && nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, "رسائل " + lineTitle(c, sub), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("الرسائل الواردة على هذا الخط");
            ensureOurs(c, inKey(sub));
            Uri snd = uriOf(toneOf(c, inKey(sub)));
            grantSound(c, snd);
            ch.setSound(snd, audio());
            boolean vib = vibOn(c, sub);
            ch.enableVibration(vib);
            if (vib) ch.setVibrationPattern(pattern(vibPattern(c, sub)));
            if (Build.VERSION.SDK_INT >= 29) ch.setAllowBubbles(true);
            nm.createNotificationChannel(ch);
        }
        return id;
    }

    static boolean sameSound(Uri a, Uri b) {
        String x = a == null ? "" : a.toString(), y = b == null ? "" : b.toString();
        return x.equals(y);
    }

    /**
     * نسخة النغمة اللي داخل التطبيق ضاعت (انمسحت أو ما انقلتش): نعاود ننسخها من النغمة الأصلية ونجدد القناة.
     * من غير الملف، النظام ما يلقاش شي يشغله.
     */
    static void healCopy(Context c, int sub) {
        String key = inKey(sub), s = toneOf(c, key);
        if (!isOurs(s)) return;
        java.io.File f = ToneProvider.fileOf(c, Uri.parse(s));
        if (f != null && f.exists() && f.length() > 0) return;
        String src = p(c).getString(key + "_src", null);
        android.util.Log.w("Rasaili", "tone copy missing for " + key + ", source " + src);
        if (src == null) return;
        try {
            String copy = store(c, key, Uri.parse(src));
            p(c).edit().putString(key, copy).apply();
            bumpLine(c, sub);
        } catch (Exception e) { android.util.Log.w("Rasaili", "tone re-copy failed: " + e); }
    }

    /** سطر في السجل لكل إشعار وارد: أي خط وأي قناة وأي نغمة (للاختبار ولمعرفة السبب لو صار شي). */
    static void logTone(Context c, String kind, int sub, String channel) {
        try {
            NotificationChannel ch = c.getSystemService(NotificationManager.class).getNotificationChannel(channel);
            android.util.Log.i("Rasaili", "incoming tone: kind=" + kind + " sub=" + sub + " channel=" + channel
                    + " sound=" + (ch == null ? "?" : ch.getSound()));
        } catch (Exception ignored) { }
    }

    static String deliveryChannel(Context c, int sub) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        migrate(c, nm);
        String id = "dlv_" + sub + "_" + p(c).getInt("dchv_" + sub, 0);
        if (nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, "تقارير التسليم · " + lineTitle(c, sub), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("إشعار «تقرير التوصيل» عند تسليم رسالتك");
            ensureOurs(c, p(c).contains(dKey(sub)) ? dKey(sub) : DELIVERY_TONE);
            Uri snd = uriOf(deliveryToneRaw(c, sub));
            grantSound(c, snd);
            ch.setSound(snd, audio());
            nm.createNotificationChannel(ch);
        }
        return id;
    }

    private static AudioAttributes audio() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    }

    private static void bumpLine(Context c, int sub) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        int v = p(c).getInt("chv_" + sub, 0);
        try { nm.deleteNotificationChannel("line_" + sub + "_" + v); } catch (Exception ignored) { }
        p(c).edit().putInt("chv_" + sub, v + 1).apply();
    }

    private static void bumpDelivery(Context c, int sub) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        int v = p(c).getInt("dchv_" + sub, 0);
        try { nm.deleteNotificationChannel("dlv_" + sub + "_" + v); } catch (Exception ignored) { }
        p(c).edit().putInt("dchv_" + sub, v + 1).apply();
    }

    /** نتيجة قائمة النغمات: def = المستخدم اختار «الافتراضية». */
    static final int PICK_OK = 0, PICK_NEEDS_PERMISSION = 1;

    /** نتيجة قائمة النغمات: def = المستخدم اختار «الافتراضية». ترجع PICK_NEEDS_PERMISSION لو لازم إذن الملفات الصوتية. */
    static int onPicked(Context c, String key, Uri uri, boolean def) {
        String copy = null;
        if (uri != null && !def) {
            try { copy = store(c, key, uri); }
            catch (SecurityException se) { android.util.Log.w("Rasaili", "tone needs permission: " + uri); return PICK_NEEDS_PERMISSION; }
            catch (Exception ex) { android.util.Log.w("Rasaili", "tone copy failed: " + uri + " " + ex); copy = null; }
        }
        android.util.Log.i("Rasaili", "tone picked for " + key + ": " + uri + " -> " + copy);
        SharedPreferences.Editor e = p(c).edit();
        String old = p(c).getString(key, null);
        if (key.startsWith("send_uri_")) {
            int sub = Integer.parseInt(key.substring(9));
            if (uri != null && !def) {
                e.putString(key, copy != null ? copy : uri.toString()).putString(key + "_src", uri.toString())
                        .putString(key + "_title", titleOf(c, uri)).putInt("send_sound_" + sub, 3);
            } else if (uri == null) e.putInt("send_sound_" + sub, 0);
            e.apply();
            if (copy != null) dropCopy(c, old);
            return PICK_OK;
        }
        if (def) e.remove(key).remove(key + "_src").remove(key + "_title");
        else if (uri == null) e.putString(key, "").remove(key + "_src").remove(key + "_title");
        else e.putString(key, copy != null ? copy : uri.toString()).putString(key + "_src", uri.toString()).putString(key + "_title", titleOf(c, uri));
        dropCopy(c, old);
        if (key.startsWith("tone_sub_")) {
            e.apply();
            bumpLine(c, Integer.parseInt(key.substring(9)));
        } else if (key.startsWith("dtone_")) {
            e.apply();
            bumpDelivery(c, Integer.parseInt(key.substring(6)));
        } else {
            e.apply();
            if (FAIL_TONE.equals(key)) bumpFail(c);
        }
        return PICK_OK;
    }

    // ---------------- نسخة النغمة داخل التطبيق ----------------

    static boolean isOurs(String s) { return s != null && s.startsWith("content://" + ToneProvider.AUTH + "/"); }

    static String titleOf(Context c, Uri u) {
        try {
            Ringtone r = RingtoneManager.getRingtone(c, u);
            if (r != null) { String t = r.getTitle(c); if (t != null && !t.isEmpty()) return t; }
        } catch (Exception ignored) { }
        return "نغمة مختارة";
    }

    /** ينسخ النغمة لملف داخل التطبيق ويرجع رابطه. SecurityException لو ما عندناش إذن قراءة. */
    static String store(Context c, String key, Uri src) throws java.io.IOException {
        String type = null;
        try { type = c.getContentResolver().getType(src); } catch (Exception ignored) { }
        String ext = type == null ? ".ogg" : type.contains("mpeg") || type.contains("mp3") ? ".mp3"
                : type.contains("mp4") || type.contains("m4a") || type.contains("aac") ? ".m4a"
                : type.contains("wav") ? ".wav" : type.contains("flac") ? ".flac" : type.contains("amr") ? ".amr" : ".ogg";
        String name = key.replaceAll("[^A-Za-z0-9_-]", "_") + "_" + System.currentTimeMillis() + ext;
        java.io.File out = new java.io.File(ToneProvider.dir(c), name);
        long total = 0;
        try (java.io.InputStream in = c.getContentResolver().openInputStream(src);
             java.io.OutputStream os = new java.io.FileOutputStream(out)) {
            if (in == null) throw new java.io.IOException("no stream");
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                total += n;
                if (total > 20L * 1024 * 1024) throw new java.io.IOException("too big");
            }
        } catch (java.io.IOException | RuntimeException ex) {
            out.delete();
            throw ex;
        }
        if (total == 0) { out.delete(); throw new java.io.IOException("empty"); }
        return ToneProvider.uriFor(name).toString();
    }

    private static void dropCopy(Context c, String s) {
        if (!isOurs(s)) return;
        java.io.File f = ToneProvider.fileOf(c, Uri.parse(s));
        if (f != null) f.delete();
    }

    /** نغمة محفوظة برابط الجوال (نسخ قبل 1.9): نحوّلها لنسخة داخل التطبيق لو نقدر. */
    static void ensureOurs(Context c, String key) {
        String s = p(c).getString(key, null);
        if (s == null || s.isEmpty() || isOurs(s)) return;
        try {
            Uri src = Uri.parse(s);
            String copy = store(c, key, src);
            p(c).edit().putString(key, copy).putString(key + "_src", s)
                    .putString(key + "_title", p(c).getString(key + "_title", titleOf(c, src))).apply();
        } catch (Exception ignored) { }
    }

    /** كل النغمات المحفوظة من النسخ القديمة تتحوّل مرة وحدة، وقنواتها تتجدد. */
    static void upgradeTones(Context c) {
        if (p(c).getBoolean("tones_v3", false)) return;
        for (String k : new java.util.ArrayList<>(p(c).getAll().keySet())) {
            if (k.endsWith("_src") || k.endsWith("_title")) continue;
            boolean line = k.startsWith("tone_sub_"), dl = k.startsWith("dtone_") || k.equals(DELIVERY_TONE),
                    fail = k.equals(FAIL_TONE), send = k.startsWith("send_uri_");
            if (!line && !dl && !fail && !send) continue;
            Object v = p(c).getAll().get(k);
            if (!(v instanceof String) || ((String) v).isEmpty() || isOurs((String) v)) continue;
            ensureOurs(c, k);
            if (!isOurs(p(c).getString(k, null))) continue;
            try {
                if (line) bumpLine(c, Integer.parseInt(k.substring(9)));
                else if (k.startsWith("dtone_")) bumpDelivery(c, Integer.parseInt(k.substring(6)));
                else if (fail) bumpFail(c);
                else if (k.equals(DELIVERY_TONE)) for (int s : subsOrAll(c)) if (!p(c).contains(dKey(s))) bumpDelivery(c, s);
            } catch (Exception ignored) { }
        }
        p(c).edit().putBoolean("tones_v3", true).apply();
    }

    /** نخلي واجهة النظام تقدر تقرا نسختنا وتشغّلها. */
    static void grantSound(Context c, Uri u) {
        if (u == null || !isOurs(u.toString())) return;
        for (String pkg : new String[]{"com.android.systemui", "android"}) {
            try { c.grantUriPermission(pkg, u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
        }
    }

    /** قبل كل إشعار: نجدد إذن قراءة نغمة القناة (الأذونات تروح بعد إعادة تشغيل الجوال). */
    static void grantChannel(Context c, String channelId) {
        try {
            NotificationChannel ch = c.getSystemService(NotificationManager.class).getNotificationChannel(channelId);
            if (ch != null) grantSound(c, ch.getSound());
        } catch (Exception ignored) { }
    }

    static Intent picker(Context c, String key, String title) {
        String cur = key.startsWith("dtone_") ? deliveryToneRaw(c, Integer.parseInt(key.substring(6))) : toneOf(c, key);
        String src = p(c).getString((key.startsWith("dtone_") && !p(c).contains(key) ? DELIVERY_TONE : key) + "_src", null);
        if (src != null && cur != null && !cur.isEmpty()) cur = src;
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, !key.startsWith("send_uri_"))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        if (cur != null) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, cur.isEmpty() ? null : Uri.parse(cur));
        return i;
    }

    // ---------------- صوت الإرسال ----------------

    /** 0 بدون، 1 الصوت 1، 2 الصوت 2، 3 نغمة من الجوال. */
    static int sendType(Context c, int sub) {
        int t = p(c).getInt("send_sound_" + sub, p(c).getInt(SEND_SOUND, 1));
        if (t == 3 && p(c).getString(sendUriKey(sub), null) == null) t = 1;
        return t < 0 || t > 3 ? 1 : t;
    }

    static void setSendType(Context c, int sub, int t) { p(c).edit().putInt("send_sound_" + sub, t).apply(); }

    static int sendVolume(Context c, int sub) { return Math.max(0, Math.min(100, p(c).getInt("send_vol_" + sub, 80))); }
    static void setSendVolume(Context c, int sub, int v) { p(c).edit().putInt("send_vol_" + sub, v).apply(); }

    static String sendName(Context c, int sub) {
        int t = sendType(c, sub);
        if (t == 3) return toneName(c, sendUriKey(sub));
        return SEND_NAMES[t];
    }

    static void playSend(Context c, int sub) {
        if (sendType(c, sub) == 3) ensureOurs(c, sendUriKey(sub));
        play(c, sendType(c, sub), p(c).getString(sendUriKey(sub), null), sendVolume(c, sub), true);
    }

    /** يشغّل صوت الإرسال بالمستوى المختار. respectSilent: ما يطلعش صوت والجوال صامت أو هزاز. */
    static void play(Context c, int type, String uri, int volume, boolean respectSilent) {
        if (type == 0 || volume <= 0) return;
        try {
            if (respectSilent) {
                AudioManager am = c.getSystemService(AudioManager.class);
                if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
            }
            Context app = c.getApplicationContext();
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            if (type == 3 && uri != null) mp.setDataSource(app, Uri.parse(uri));
            else {
                AssetFileDescriptor fd = app.getResources().openRawResourceFd(type == 2 ? R.raw.send_2 : R.raw.send_1);
                mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                fd.close();
            }
            float v = volume / 100f;
            mp.setVolume(v, v);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(MediaPlayer::release);
            mp.setOnErrorListener((m, a, b) -> { m.release(); return true; });
            mp.prepareAsync();
            if (type == 3) new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { if (mp.isPlaying()) mp.stop(); mp.release(); } catch (Exception ignored) { }
            }, 2500); // نغمات الجوال قد تكون طويلة
        } catch (Exception ignored) { }
    }

    // ---------------- تأكيد الخط قبل الإرسال ----------------

    /** قبل الإرسال: قائمة الخطوط بس (بلا عنوان ولا تحذير)، وترجع الخط المختار. خط المحادثة أول خيار ومميّز. */
    static void confirmLine(Activity a, String address, java.util.function.IntConsumer go) {
        int def = Sims.forAddress(a, address);
        if (!Prefs.on(a, CONFIRM, true) || Sims.lines(a).isEmpty()) { go.accept(def); return; }
        lineSheet(a, def, "إرسال عبر ", "اختيار خط الإرسال", go);
    }

    /** قائمة الخطوط النظيفة نفسها للإرسال وللاتصال: اسم الخط (من رسائلي) ورقمه تحته. الضغط برا يلغي. */
    static android.app.AlertDialog lineSheet(Activity a, int def, String rowDesc, String sheetDesc, java.util.function.IntConsumer go) {
        List<Sims.Line> lines = Sims.lines(a);
        if (lines.isEmpty()) return null;
        lines.sort((x, y) -> Boolean.compare(y.id == def, x.id == def));
        LinearLayout list = Ui.col(a);
        list.setContentDescription(sheetDesc);
        android.app.AlertDialog[] h = new android.app.AlertDialog[1];
        java.util.Map<Integer, android.widget.TextView> subs = new java.util.HashMap<>();
        for (Sims.Line l : lines) {
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
            r.setBackground(Ui.round(l.id == def ? (Ui.dark ? 0xFF143D35 : 0xFFE4F4F0) : (Ui.dark ? 0xFF2E2E31 : 0xFFF3F3F5), Ui.dp(a, 18)));
            View icon = new View(a);
            icon.setBackground(LineIcon.of(a, l.id));
            r.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 30), Ui.dp(a, 32)));
            LinearLayout tx = Ui.col(a);
            tx.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
            android.widget.TextView nm = Ui.text(a, l.name, 16.5f, Ui.TEXT, true);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tx.addView(nm);
            android.widget.TextView sub = Ui.text(a, "", 12.5f, Ui.SUB, false);
            sub.setVisibility(View.GONE);
            subs.put(l.id, sub);
            tx.addView(sub);
            r.addView(tx, Ui.lpw(1));
            r.setContentDescription(rowDesc + l.name);
            Ui.ripple(r, true);
            final int id = l.id;
            r.setOnClickListener(v -> { if (h[0] != null) h[0].dismiss(); go.accept(id); });
            LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.WRAP);
            lp.bottomMargin = Ui.dp(a, 8);
            list.addView(r, lp);
        }
        h[0] = Ui.dialog(a, null, list, null, null, "إلغاء");
        h[0].setCanceledOnTouchOutside(true);
        // تحت اسم كل خط رقمه
        Receivers.FAST.execute(() -> {
            java.util.Map<Integer, String> nums = new java.util.HashMap<>();
            for (Integer id : subs.keySet()) nums.put(id, Sims.number(a, id));
            a.runOnUiThread(() -> {
                for (java.util.Map.Entry<Integer, android.widget.TextView> e : subs.entrySet()) {
                    String line = lineSubtitle(nums.get(e.getKey()));
                    e.getValue().setText(line);
                    e.getValue().setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
                }
            });
        });
        return h[0];
    }

    /** الرقم بس، من اليسار لليمين وسط النص العربي. بلا رقم: فاضي. */
    static String lineSubtitle(String number) {
        String n = number == null ? "" : number.trim();
        return n.isEmpty() ? "" : "\u2066" + n + "\u2069";
    }

    static String sentText(int n) {
        if (n == 0) return "لم تُرسل منه رسائل هذا الشهر";
        if (n == 1) return "أُرسلت منه رسالة واحدة هذا الشهر";
        if (n == 2) return "أُرسلت منه رسالتان هذا الشهر";
        return "أُرسلت منه " + n + (n <= 10 ? " رسائل" : " رسالة") + " هذا الشهر";
    }

    // ---------------- إشعار التسليم ----------------

    /** الظرف الأبيض. */
    static Bitmap envelope(Context c) {
        int w = Ui.dp(c, 48), h = Ui.dp(c, 48);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeJoin(Paint.Join.ROUND);
        pt.setStrokeCap(Paint.Cap.ROUND);
        float sw = Ui.dp(c, 2.6f);
        pt.setStrokeWidth(sw);
        pt.setColor(0xFFFFFFFF);
        RectF r = new RectF(sw, h * 0.2f, w - sw, h * 0.8f);
        cv.drawRoundRect(r, Ui.dp(c, 4), Ui.dp(c, 4), pt);
        android.graphics.Path v = new android.graphics.Path();
        v.moveTo(r.left + sw, r.top + sw);
        v.lineTo(w / 2f, h * 0.52f);
        v.lineTo(r.right - sw, r.top + sw);
        cv.drawPath(v, pt);
        return b;
    }

    private static final String SHORTCUT = "delivery_report";

    /** «تقرير التوصيل — الاسم : تم التسليم». إشعار واحد يتحدّث مع كل تسليم، وينمسح لما تفتح المحادثة. */
    static void deliveredNotice(Context c, long thread, String address, int sub) {
        if (!deliveryNotifOn(c, sub)) return;
        String name = Contacts.display(c, address);
        String text = name + " : تم التسليم";
        long now = System.currentTimeMillis();
        int style = deliveryStyle(c);
        String chId = deliveryChannel(c, sub);
        grantChannel(c, chId);
        Notification.Builder b = new Notification.Builder(c, chId)
                .setSmallIcon(R.drawable.ic_stat_delivered)
                .setContentTitle("تقرير التوصيل")
                .setContentText(text)
                .setWhen(now).setShowWhen(true)
                .setColor(0xFF1AAB93)
                .setAutoCancel(true)
                .setContentIntent(Notify.openChat(c, thread, address));
        if (style == 2 && Build.VERSION.SDK_INT >= 30 && conversation(c, b, SHORTCUT, "تقرير التوصيل", envelope(c), text, now)) {
            // الظرف في خانة المحادثة (يمين)
        } else if (style == 3) {
            b.setCategory(Notification.CATEGORY_STATUS);
        } else {
            b.setLargeIcon(envelope(c)).setCategory(Notification.CATEGORY_STATUS);
        }
        try {
            c.getSystemService(NotificationManager.class).notify(DELIVERY_ID, b.build());
            p(c).edit().putLong("dlv_thread", thread).apply();
        } catch (Exception ignored) { }
    }

    /** شكل 2: نخلي «تقرير التوصيل» محادثة أيقونتها الظرف، فيحطها النظام في الخانة اليمين. */
    @android.annotation.TargetApi(30)
    private static boolean conversation(Context c, Notification.Builder b, String shortcut, String title, Bitmap icon, String text, long now) {
        try {
            Icon env = Icon.createWithBitmap(icon);
            Person rep = new Person.Builder().setName(title).setKey(shortcut).setIcon(env).build();
            ShortcutManager sm = c.getSystemService(ShortcutManager.class);
            boolean have = false;
            for (ShortcutInfo s : sm.getShortcuts(ShortcutManager.FLAG_MATCH_DYNAMIC)) if (shortcut.equals(s.getId())) have = true;
            if (!have || !p(c).getBoolean(shortcut + "_v1", false)) {
                ShortcutInfo si = new ShortcutInfo.Builder(c, shortcut)
                        .setShortLabel(title).setLongLived(true).setPerson(rep).setIcon(env)
                        .setIntent(new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW))
                        .build();
                sm.pushDynamicShortcut(si);
                p(c).edit().putBoolean(shortcut + "_v1", true).apply();
            }
            Person me = new Person.Builder().setName("أنا").setKey("me").build();
            Notification.MessagingStyle ms = new Notification.MessagingStyle(me);
            ms.addMessage(new Notification.MessagingStyle.Message(text, now, rep));
            b.setStyle(ms).setShortcutId(shortcut).setCategory(Notification.CATEGORY_MESSAGE);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------- إشعار فشل الإرسال أو التسليم ----------------

    static final String FAIL_NOTIF = "fail_notif", FAIL_TONE = "fail_tone";
    private static final String FAIL_SHORTCUT = "delivery_fail";

    static boolean failNotifOn(Context c) { return Prefs.on(c, FAIL_NOTIF, true); }

    static String failChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        migrate(c, nm);
        String id = "fail_" + p(c).getInt("fchv", 0);
        if (nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, "لم يتم الإرسال أو التسليم", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("عندما لا تخرج رسالتك من الجوال أو تُبلغ الشبكة بعدم وصولها");
            ensureOurs(c, FAIL_TONE);
            Uri snd = uriOf(toneOf(c, FAIL_TONE));
            grantSound(c, snd);
            ch.setSound(snd, audio());
            nm.createNotificationChannel(ch);
        } else renameTo(nm, id, "لم يتم الإرسال أو التسليم");
        return id;
    }

    /** يغيّر اسم قناة موجودة بس (الصوت يقعد كيف ما هو). */
    private static void renameTo(NotificationManager nm, String id, String name) {
        try {
            NotificationChannel ch = nm.getNotificationChannel(id);
            if (ch == null || name.contentEquals(ch.getName())) return;
            ch.setName(name);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) { }
    }

    /** بعد تسمية خط في رسائلي: أسماء قنواته في إشعارات الجوال تتبع الاسم الجديد. */
    static void renameChannels(Context c, int sub) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        try {
            for (NotificationChannel ch : nm.getNotificationChannels()) {
                String id = ch.getId();
                if (id.startsWith("line_" + sub + "_")) renameTo(nm, id, "رسائل " + lineTitle(c, sub));
                else if (id.startsWith("dlv_" + sub + "_")) renameTo(nm, id, "تقارير التسليم · " + lineTitle(c, sub));
            }
        } catch (Exception ignored) { }
    }

    private static void bumpFail(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        int v = p(c).getInt("fchv", 0);
        try { nm.deleteNotificationChannel("fail_" + v); } catch (Exception ignored) { }
        p(c).edit().putInt("fchv", v + 1).apply();
    }

    static int failId(long lid) { return 778000 + (int) (Math.abs(lid) % 1000); }

    static void cancelFail(Context c, long lid) {
        try { c.getSystemService(NotificationManager.class).cancel(failId(lid)); } catch (Exception ignored) { }
    }

    /** «فشل التسليم» أو «فشل الإرسال» بزرين: إعادة الإرسال وفتح المحادثة. */
    static void failNotice(Context c, long lid, boolean sendFailure) {
        if (!failNotifOn(c)) return;
        DLog.E e = DLog.get(c, lid);
        if (e == null || e.address == null) return;
        String name = Contacts.display(c, e.address);
        String title = sendFailure ? "لم يتم الإرسال" : "فشل التسليم";
        String text = name + " : " + (sendFailure ? "لم تخرج الرسالة من الجوال" : "لم تُسلَّم الرسالة");
        String reason = DLog.reason(e);
        String body = e.body == null ? "" : e.body.length() > 40 ? e.body.substring(0, 40) + "…" : e.body;
        String detail = "«" + body + "» · " + reason + (e.sub >= 0 ? " · " + Sims.name(c, e.sub) : "");
        long thread = Sms.threadId(c, e.address);
        long now = System.currentTimeMillis();
        PendingIntent open = Notify.openChat(c, thread, e.address);
        Intent ri = new Intent(c, Receivers.Action.class).setAction("resend").putExtra("log", lid)
                .setData(Uri.parse("rasaili://resend/" + lid));
        PendingIntent resend = PendingIntent.getBroadcast(c, 50000 + (int) (Math.abs(lid) % 40000), ri,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String chId = failChannel(c);
        grantChannel(c, chId);
        Notification.Builder b = new Notification.Builder(c, chId)
                .setSmallIcon(R.drawable.ic_stat_failed)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + "\n" + detail))
                .setWhen(now).setShowWhen(true)
                .setColor(0xFFD93A3A)
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder((Icon) null, "إعادة الإرسال", resend).build())
                .addAction(new Notification.Action.Builder((Icon) null, "فتح المحادثة", open).build());
        int style = deliveryStyle(c);
        if (style == 2 && Build.VERSION.SDK_INT >= 30 && conversation(c, b, FAIL_SHORTCUT, title, envelopeFail(c), text + " — " + reason, now)) {
            // الظرف الأحمر في خانة المحادثة (يمين)
        } else if (style != 3) {
            b.setLargeIcon(envelopeFail(c)).setCategory(Notification.CATEGORY_ERROR);
        } else b.setCategory(Notification.CATEGORY_ERROR);
        try { c.getSystemService(NotificationManager.class).notify(failId(lid), b.build()); } catch (Exception ignored) { }
    }

    /** الظرف الأبيض وعليه دائرة حمراء فيها ×. */
    static Bitmap envelopeFail(Context c) {
        Bitmap b = envelope(c).copy(Bitmap.Config.ARGB_8888, true);
        Canvas cv = new Canvas(b);
        float r = Ui.dp(c, 8.5f), cx = r + Ui.dp(c, 1), cy = b.getHeight() - r - Ui.dp(c, 4);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(0xFFD93A3A);
        cv.drawCircle(cx, cy, r, pt);
        pt.setColor(0xFFFFFFFF);
        pt.setStrokeWidth(Ui.dp(c, 2f));
        pt.setStrokeCap(Paint.Cap.ROUND);
        float d = r * 0.45f;
        cv.drawLine(cx - d, cy - d, cx + d, cy + d, pt);
        cv.drawLine(cx + d, cy - d, cx - d, cy + d, pt);
        return b;
    }

    static void cancelDelivery(Context c, long thread) {
        if (p(c).getLong("dlv_thread", -2) != thread) return;
        try { c.getSystemService(NotificationManager.class).cancel(DELIVERY_ID); } catch (Exception ignored) { }
    }

    // ---------------- واجهة: صف مستوى الصوت ----------------

    /** شريط مستوى صوت الإرسال بشكل One UI، يحفظ ويسمّعك الصوت لما ترفع إصبعك. */
    static View volumeRow(Activity a, int sub, java.util.function.IntConsumer changed) {
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 22), Ui.dp(a, 14), Ui.dp(a, 22), Ui.dp(a, 10));
        box.addView(Ui.text(a, "مستوى صوت الإرسال", 16.5f, Ui.TEXT, false));
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        Icons spk = new Icons(a, Icons.SPEAKER, Ui.ICON);
        r.addView(spk, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
        android.widget.SeekBar sb = new android.widget.SeekBar(a);
        sb.setMax(100);
        sb.setProgress(sendVolume(a, sub));
        sb.setContentDescription("مستوى صوت الإرسال");
        int blue = Ui.TOGGLE_ON;
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(blue));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(blue));
        sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.dark ? 0xFF4A4A4E : 0xFFD9D9DF));
        r.addView(sb, Ui.lpw(1));
        TextView pct = Ui.text(a, sendVolume(a, sub) + "%", 13.5f, Ui.SUB, false);
        pct.setMinWidth(Ui.dp(a, 42));
        pct.setGravity(Gravity.CENTER);
        r.addView(pct);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int v, boolean user) { pct.setText(v + "%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {
                if (changed != null) changed.accept(s.getProgress());
            }
        });
        box.addView(r, Ui.lp(Ui.MATCH, Ui.dp(a, 44)));
        return box;
    }

    static List<Integer> subsOrAll(Context c) {
        List<Sims.Line> l = Sims.lines(c);
        if (l.isEmpty()) return Collections.singletonList(-1);
        java.util.ArrayList<Integer> out = new java.util.ArrayList<>();
        for (Sims.Line x : l) out.add(x.id);
        return out;
    }
}
