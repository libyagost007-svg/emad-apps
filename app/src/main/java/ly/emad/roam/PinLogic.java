package ly.emad.roam;

/**
 * هل الخط المثبّت تبدّل نوعه من برّا حارس؟ حساب بس، بلا أندرويد (باش يتجرّب بروحه).
 * أندرويد ما يعطيش التطبيقات نمط الشبكة، يعطيها على شن مسجّل الخط بس. فالدليل الوحيد:
 * خط مسجّل على نوع أعلى من المثبّت (مثبّت على 3G وهو على LTE ولا 5G)، والمثبّت على 3G ما يقدرش يسجّل عليه.
 * العكس مش دليل: مثبّت على 5G وهو على LTE ولا 3G ممكن المكان بس ما فيهش 5G. فالمثبّت على 5G ما ينلاحظش تبديله من برّا.
 * نستنوا لين يقعد على الأعلى مدة، وننظروا مرة ثانية، وبعدها تنبيه واحد لكل تبديل، و3 في الساعة على الأكثر.
 */
final class PinLogic {
    private PinLogic() { }

    /** لازم يقعد على النوع الأعلى هالمدة قبل ما نصدّقوه (وقت التسجيل يتنقل بينهم لحظات). */
    static final long SETTLE_MS = 20_000;
    static final long WINDOW_MS = 3_600_000;
    static final int MAX_ALERTS = 3;

    static final int NONE = 0, ALERT = 1, BACK = 2;

    /** ترتيب النوع من رقم TelephonyManager.NETWORK_TYPE_*: 2 = 2G، 3 = 3G، 4 = LTE، 5 = 5G، 0 = مش مسجّل ولا واي فاي (IWLAN). */
    static int rank(int type) {
        switch (type) {
            case 20: return 5;                                                  // NR
            case 13: case 19: return 4;                                         // LTE، LTE_CA
            case 3: case 8: case 9: case 10: case 15: case 17: return 3;        // UMTS، HSDPA، HSUPA، HSPA، HSPA+، TD-SCDMA
            case 1: case 2: case 16: return 2;                                  // GPRS، EDGE، GSM
            default: return 0;
        }
    }

    static int rankOf(String tech) {
        if (tech == null) return 0;
        switch (tech) { case "5G": return 5; case "LTE": return 4; case "3G": return 3; case "2G": return 2; default: return 0; }
    }

    static String name(int rank) { return rank == 5 ? "5G" : rank == 4 ? "LTE" : rank == 3 ? "3G" : rank == 2 ? "2G" : null; }

    /** تبديل نوع هذا الخط من برّا حارس ممكن ينلاحظ؟ (5G أعلى نوع، فما فيش أعلى منه يفضحه.) */
    static boolean visible(String pin) { int r = rankOf(pin); return r > 0 && r < 5; }

    /** حالة خط واحد مثبّت. */
    static final class State {
        long since;          // من إمتى وهو على نوع أعلى ورا بعض (0 = لا)
        boolean told;        // نبّهناه على هذا التبديل
        long windowAt;
        int alerts;
    }

    /**
     * كل ما تتبدّل حالة الشبكة، ومرة ثانية بعد المدة. busy: مكالمة، تجوال، ولا حارس وسط عملية: ما نحكموش توا.
     * ALERT = نبّهه، BACK = رجع للنوع المثبّت (نشيلوا الإشعار).
     */
    static int step(State s, String pin, int rank, boolean busy, long now) {
        if (busy || rank == 0 || !visible(pin)) { s.since = 0; return NONE; }
        if (rank <= rankOf(pin)) {
            s.since = 0;
            boolean was = s.told;
            s.told = false;
            return was ? BACK : NONE;
        }
        if (s.since == 0) { s.since = now; return NONE; }       // أول نظرة ما تكفيش أبدًا
        if (s.told || now - s.since < SETTLE_MS) return NONE;
        if (now - s.windowAt >= WINDOW_MS) { s.windowAt = now; s.alerts = 0; }
        s.told = true;
        if (s.alerts >= MAX_ALERTS) return NONE;
        s.alerts++;
        return ALERT;
    }

    /** بعد كم ننظروا النظرة الثانية (0 = ما فيش مؤقت، نستنوا الحدث الجاي بس). */
    static long nextLook(State s, long now) {
        if (s.since == 0 || s.told) return 0;
        return Math.max(50, SETTLE_MS - (now - s.since) + 50);
    }
}
