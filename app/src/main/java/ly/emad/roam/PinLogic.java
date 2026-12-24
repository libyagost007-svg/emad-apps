package ly.emad.roam;

/**
 * هل الخط المثبّت على 3G رجع لـ5G؟ حساب بس، بلا أندرويد (باش يتجرّب بروحه).
 * الدليل: الخط مسجّل فعلًا على LTE ولا 5G. جوال نمطه 3G ما يقدرش يسجّل عليهم، فتسجيله عليهم يعني إن النمط تبدّل.
 * العكس مش دليل: جوال نمطه 5G في مكان ما فيهش إلا 3G يبان على 3G، فما نقولوش «ثابت» من هنا، نقولوها من صفحة الشبكة بس.
 * تنبيه واحد لكل تبديل. لو قعد متبدّل نعاودوا كل دقيقة لين 3 مرات في الساعة، وبعدها نقولوله مرة وحدة ونسكتوا.
 */
final class PinLogic {
    private PinLogic() { }

    /** لازم يقعد على LTE/5G هالمدة قبل ما نصدّقوه (وقت التسجيل يتنقل بينهم لحظات). */
    static final long SETTLE_MS = 8_000;
    static final long RETRY_MS = 60_000;
    static final long WINDOW_MS = 3_600_000;
    static final int MAX_TRIES = 3;

    static final int NONE = 0, ALERT = 1, GIVE_UP = 2;

    // أرقام TelephonyManager.NETWORK_TYPE_*
    static final int GSM = 16, GPRS = 1, EDGE = 2, UMTS = 3, HSDPA = 8, HSUPA = 9, HSPA = 10, HSPAP = 15, TDSCDMA = 17, LTE = 13, IWLAN = 18, LTE_CA = 19, NR = 20;

    /** «5G» ولا «LTE» ولا «3G» ولا «2G»، ولا null لو مش مسجّل ولا على الواي فاي (IWLAN). */
    static String tech(int type) {
        switch (type) {
            case NR: return "5G";
            case LTE: case LTE_CA: return "LTE";
            case UMTS: case HSDPA: case HSUPA: case HSPA: case HSPAP: case TDSCDMA: return "3G";
            case GSM: case GPRS: case EDGE: return "2G";
            default: return null;
        }
    }

    static boolean above3G(String t) { return "5G".equals(t) || "LTE".equals(t); }

    /** حالة خط واحد مثبّت. تنحفظ بين المرات. */
    static final class State {
        long since;          // من إمتى وهو على LTE/5G ورا بعض (0 = لا)
        long windowAt;       // بداية ساعة المحاولات
        int tries;
        long lastTry;
        boolean gaveUp;
    }

    /**
     * كل ما تتبدّل حالة الشبكة ولا الشاشة تنفتح. type: نوع التسجيل على الشبكة الخلوية (مش الواي فاي)، ولا 0.
     * busy: مكالمة ولا وضع الطيران ولا حارس وسط عملية: ما نحكموش توا.
     */
    static int step(State s, int type, boolean busy, long now) {
        String t = tech(type);
        if (busy || t == null) { s.since = 0; return NONE; }
        if (!above3G(t)) {
            // رجع لـ3G: التبديل هذا خلص، والجاي تبديل جديد. حد الساعة يقعد باش ما ندوروش في حلقة
            s.since = 0; s.lastTry = 0;
            return NONE;
        }
        if (s.since == 0) s.since = now;
        if (now - s.since < SETTLE_MS) return NONE;
        if (now - s.windowAt >= WINDOW_MS) { s.windowAt = now; s.tries = 0; s.gaveUp = false; }
        if (s.tries >= MAX_TRIES) {
            if (s.gaveUp || now - s.lastTry < RETRY_MS) return NONE;
            s.gaveUp = true;
            return GIVE_UP;
        }
        if (s.lastTry > 0 && now - s.lastTry < RETRY_MS) return NONE;
        s.lastTry = now;
        s.tries++;
        return ALERT;
    }

    /** بعد كم نعاودوا نشوفوا والشاشة مفتوحة (0 = نستنوا الحدث الجاي بس، ما فيش مؤقت). */
    static long nextCheck(State s, long now) {
        if (s.since == 0 || s.gaveUp) return 0;
        if (now - s.since < SETTLE_MS) return SETTLE_MS - (now - s.since) + 50;
        return Math.max(50, RETRY_MS - (now - s.lastTry) + 50);
    }
}
