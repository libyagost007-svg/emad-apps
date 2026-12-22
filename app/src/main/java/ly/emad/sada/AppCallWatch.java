package ly.emad.sada;

import android.content.Context;

import java.io.File;

/**
 * لحظة الرد في مكالمات التطبيقات (واتساب، تيلجرام، ماسنجر، فايبر).
 * التسجيل يبدأ مع أول إشعار مكالمة (ما يضيعش كلام)، وكل تحديث للإشعار نقروه:
 * رنين/جارٍ الاتصال/مكالمة واردة = لسه ما ردّوش، وعدّاد المدة (chronometer) = ردّوا، ووقته = لحظة الرد.
 * في آخر المكالمة: نقصّوا الرنين من أول الملف، والمكالمة اللي ما تمّش الرد عليها ما تنحفظش.
 */
public final class AppCallWatch {
    private AppCallWatch() {}

    public static final int RINGING = 1, ANSWERED = 2, UNKNOWN = 0;

    static volatile String pkg;
    static volatile long startAt;      // أول إشعار مكالمة
    static volatile long answerAt;     // لحظة الرد (0 = لسه)
    static volatile boolean ringingSeen;
    static volatile int snapshots;

    static synchronized void begin(String p, long now) {
        pkg = p; startAt = now; answerAt = 0; ringingSeen = false; snapshots = 0;
    }

    static boolean active(String p) { return p != null && p.equals(pkg); }

    private static final String[] RINGING_WORDS = {
            "واردة", "وارد", "incoming", "ringing", "يرن", "رنين", "جارٍ الاتصال", "جاري الاتصال", "جار الاتصال",
            "يتصل", "calling", "connecting", "جارٍ الربط", "جاري الربط", "بانتظار", "waiting", "dialing"
    };
    // «مكالمة واردة جارية» بعد الرد: مش رنين
    private static final String[] ONGOING_WORDS = {"جارية", "جاريه", "ongoing", "in progress", "قيد التقدم"};
    private static final String[] ANSWER_ACTIONS = {"answer", "accept", "رد", "الرد", "قبول", "أجب", "اجب"};

    /**
     * حالة الإشعار: رنين، ولا مردود عليه، ولا مش واضح.
     * callType من CallStyle (1 وارد، 2 جارية، 3 فرز)، وactions عناوين أزرار الإشعار.
     */
    static int classify(String text, boolean chronometer, int callType, String[] actions) {
        String t = text == null ? "" : text.toLowerCase(java.util.Locale.ROOT);
        if (callType == 1 || callType == 3) return RINGING;
        if (actions != null) for (String a : actions) {
            if (a == null) continue;
            String x = a.trim().toLowerCase(java.util.Locale.ROOT);
            for (String w : ANSWER_ACTIONS) if (x.equals(w) || x.startsWith(w + " ")) return RINGING;
        }
        if (chronometer) return ANSWERED;
        for (String w : ONGOING_WORDS) if (t.contains(w)) return UNKNOWN;
        for (String w : RINGING_WORDS) if (t.contains(w)) return RINGING;
        return UNKNOWN;
    }

    /**
     * تحديث إشعار المكالمة. when = Notification.when (مع العدّاد = بداية الكلام).
     * UNKNOWN بعد ما شفنا رنين = تغيّر الإشعار للمكالمة الجارية = ردّوا.
     */
    static synchronized void update(Context c, int state, boolean chronometer, long when, long now, String snap) {
        if (snapshots < 15) {
            snapshots++;
            Diag.log(c, "رد-تطبيق", (state == RINGING ? "رنين" : state == ANSWERED ? "مردود" : "؟") + " · " + snap);
        }
        if (state == RINGING) { ringingSeen = true; return; }
        if (answerAt != 0) return;
        if (state == ANSWERED) {
            // وقت العدّاد معقول؟ (بين أول إشعار وتوا)، وإلا توا
            answerAt = chronometer && when >= startAt - 2000 && when <= now + 1000 ? Math.max(when, startAt) : now;
            Diag.log(c, "رد-تطبيق", "ردّوا بعد " + (answerAt - startAt) + "مل من أول إشعار");
        } else if (ringingSeen) {
            answerAt = now;
            Diag.log(c, "رد-تطبيق", "الإشعار تغيّر من رنين لمكالمة — ردّوا بعد " + (answerAt - startAt) + "مل");
        }
    }

    /** القرار في آخر المكالمة: احذف، أو قص من البداية كذا مل، أو خليه كامل (-1). */
    static long decideCut(boolean ringing, long answer, long recStart) {
        if (answer == 0) return ringing ? Long.MIN_VALUE : -1;   // MIN = ما ردّوش
        long cut = answer - recStart - 300;
        return cut < 800 ? 0 : cut;
    }

    static Rec finish(Context c, Store st, Rec r, long recStart, boolean ringing, long answer) {
        if (r == null) return null;
        long cut = decideCut(ringing, answer, recStart);
        if (cut == Long.MIN_VALUE) {
            Diag.log(c, "رد-تطبيق", "مكالمة " + r.source + " ما تمّش الرد عليها — ما انحفظتش (كانت رنين بس)");
            st.delete(r);
            return null;
        }
        if (cut < 0) { Diag.log(c, "رد-تطبيق", "ما قدرتش نحدد لحظة الرد — التسجيل كامل"); return r; }
        if (cut == 0) return r;
        File f = new File(r.file);
        long before = r.durationMs;
        try {
            long kept = AudioEdit.dropHead(c, f, cut);
            if (kept > 0) {
                r.durationMs = kept;
                r.sizeBytes = f.length();
                r.time = r.time + cut;
                st.update(r);
                Diag.log(c, "رد-تطبيق", "قصّيت الرنين " + cut + "مل — المدة " + before + " ← " + kept + "مل");
            }
        } catch (Throwable t) {
            Diag.log(c, "رد-تطبيق", "تعذّر قص الرنين (" + t.getMessage() + ") — التسجيل كامل");
        }
        return r;
    }
}
