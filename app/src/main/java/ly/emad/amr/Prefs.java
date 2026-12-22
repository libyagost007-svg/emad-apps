package ly.emad.amr;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** كل الإعدادات، وكل إضافة لها مفتاح تشغيل وإيقاف. */
final class Prefs {
    private Prefs() {}

    static SharedPreferences of(Context c) { return c.getSharedPreferences("amr", Context.MODE_PRIVATE); }

    // ----- الإضافات (كلها تقدر تطفيها)
    static final String CANCEL_BACK = "cancelBack", CANCEL_OUTSIDE = "cancelOutside", AUTO_CANCEL = "autoCancel",
            SILENCE_SEC = "silenceSec", SOUNDS = "sounds", TRANSCRIPT = "transcript", DONE_NOTIF = "doneNotif",
            CONFIRM = "confirm", CONFIRM_READ = "confirmRead", CONFIRM_WAIT = "confirmWait", CONFIRM_TAP = "confirmTap",
            CONFIRM_SKIP = "confirmSkip", GO_HOME = "goHome", SPEAK_RESULTS = "speakResults", STATUS_PILL = "statusPill",
            OFFLINE = "offline", AUTO_RUN = "autoRun", AUTO_RUN_MS = "autoRunMs", LANG = "lang", DEFAULT_CHANNEL = "channel", SUB_ID = "subId", NICKS = "nicks";

    // ----- شكل الأيقونة
    static final String SHAPE = "shape", SYMBOL = "symbol", BG = "bgColor", FG = "fgColor", RING = "ringColor",
            BG_ALPHA = "bgAlpha", FG_ALPHA = "fgAlpha", LABEL = "label", SIZE = "symSize", BORDER = "border",
            NUDGE_X = "nudgeX", NUDGE_Y = "nudgeY", NUDGE_SIZE = "nudgeSize";

    static boolean on(Context c, String key) {
        boolean def = !key.equals(OFFLINE);
        return of(c).getBoolean(key, def);
    }

    static void set(Context c, String key, boolean v) { of(c).edit().putBoolean(key, v).apply(); }

    static int silenceSec(Context c) { return of(c).getInt(SILENCE_SEC, 10); }

    static int confirmWait(Context c) { return of(c).getInt(CONFIRM_WAIT, 8); }

    /** «ينفّذ لما تسكت»: كم ملي ثانية سكوت بعد كلامك وينفّذ بروحه (بدون الضغطة الثانية). */
    static int autoRunMs(Context c) { return of(c).getInt(AUTO_RUN_MS, 1300); }

    /**
     * طريقة السماع: «inside» المحرك الداخلي (الافتراضي من 3.0)، «silent» محرك التلفون، «google» نافذة قوقل.
     * مفتاح جديد عمداً: اللي اختار «نافذة قوقل» قبل 3.0 يرجع للمحرك الداخلي.
     */
    static String listen(Context c) {
        String m = of(c).getString("listen2", "inside");
        if (m.equals("inside") && !Asr.bundled(c)) return "silent";
        return m;
    }

    static String lang(Context c) { return of(c).getString(LANG, "ar-LY"); }

    /** «wa» أو «sms». */
    static String channel(Context c) { return of(c).getString(DEFAULT_CHANNEL, "wa"); }

    /** -1 = تلقائي (الخط اللي اسمه فيه «تجوال»). */
    static int subId(Context c) { return of(c).getInt(SUB_ID, -1); }

    static String label(Context c) {
        String s = of(c).getString(LABEL, "أمر");
        return TextUtils.isEmpty(s) ? "أمر" : s;
    }

    /** جهات ما تحتاجش تأكيد قبل الإرسال. */
    static List<String> skipConfirm(Context c) {
        List<String> out = new ArrayList<>();
        for (String s : of(c).getString(CONFIRM_SKIP, "").split("[,،\\n]")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    /** «ماما = Mom» سطر لكل لقب. */
    static Map<String, String> nicknames(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String line : of(c).getString(NICKS, "").split("\\n")) {
            int i = line.indexOf('=');
            if (i <= 0) continue;
            String k = line.substring(0, i).trim(), v = line.substring(i + 1).trim();
            if (!k.isEmpty() && !v.isEmpty()) m.put(Cmd.norm(k), v);
        }
        return m;
    }

    /** يتعلم لقب من تصليحك: قلت «X» وما لقاه، وبعدها على طول قلت اسم ثاني ونجح → «X = الاسم». يبان في «الألقاب» وتقدر تمسحه. */
    static boolean learnNick(Context c, String spoken, String name) {
        if (spoken == null || name == null) return false;
        String k = Cmd.norm(spoken), v = name.trim();
        if (k.length() < 2 || k.equals(Cmd.norm(v)) || k.equals(Cmd.LAST) || k.matches(".*[0-9].*")) return false;
        Map<String, String> m = nicknames(c);
        if (m.containsKey(k)) return false;
        String cur = of(c).getString(NICKS, "").trim();
        of(c).edit().putString(NICKS, (cur.isEmpty() ? "" : cur + "\n") + spoken.trim() + " = " + v).apply();
        return true;
    }

    static boolean accessibilityOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null) return false;
        String me = new ComponentName(c, Acc.class).flattenToString();
        String shortMe = new ComponentName(c, Acc.class).flattenToShortString();
        for (String part : s.split(":")) if (part.equalsIgnoreCase(me) || part.equalsIgnoreCase(shortMe)) return true;
        return false;
    }

    static boolean listenerOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, Notif.class).flattenToString());
    }
}
