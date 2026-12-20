package ly.emad.rasad;

/**
 * حالة خط واحد: يقرر متى نعلن «ضاعت التغطية» ومتى «رجعت».
 * لا يعتمد على أندرويد حتى يُختبر مباشرة.
 *
 * - الرمشة القصيرة (أقل من مهلة السماح) لا تُحسب انقطاعًا.
 * - الخط المطفأ (وضع الطيران، أو أطفأه «حارس التجوال») ليس انقطاعًا.
 * - «رجعت» لا تُعلن إلا بعد إعلان «ضاعت» لنفس الانقطاع.
 */
final class Monitor {
    enum Reg { IN, OUT, EMERGENCY, OFF }

    static final int NONE = 0, LOST = 1, RESTORED = 2, CANCELLED = 3;

    private long graceMs;
    private Reg reg = null;
    private long outSince = -1;
    private boolean alerted = false;
    private boolean emergency = false;
    private long lastLostAt = -1, lastRestoredAt = -1;

    Monitor(long graceMs) { this.graceMs = graceMs; }

    void setGrace(long ms) { graceMs = Math.max(0, ms); }

    /** حالة جديدة من النظام. يعيد LOST أو RESTORED أو CANCELLED أو NONE. */
    int update(Reg r, long now) {
        reg = r;
        switch (r) {
            case IN: {
                if (alerted) {
                    lastLostAt = outSince;
                    lastRestoredAt = now;
                    outSince = -1; alerted = false;
                    return RESTORED;
                }
                outSince = -1;
                return NONE;
            }
            case OFF: {
                boolean was = alerted;
                outSince = -1; alerted = false;
                // الخط انطفأ وهو ضائع: نغلق الانقطاع بلا صوت عودة
                return was ? CANCELLED : NONE;
            }
            default: {
                emergency = r == Reg.EMERGENCY;
                if (outSince < 0) outSince = now;
                return tick(now);
            }
        }
    }

    /** يُستدعى كل ثانية: يعلن الضياع حين تتجاوز المدة مهلة السماح. */
    int tick(long now) {
        if (outSince >= 0 && !alerted && now - outSince >= graceMs) {
            alerted = true;
            return LOST;
        }
        return NONE;
    }

    boolean isOut() { return outSince >= 0; }
    boolean isLost() { return alerted; }
    boolean emergency() { return emergency; }
    long outSince() { return outSince; }
    long outFor(long now) { return outSince < 0 ? 0 : now - outSince; }
    Reg reg() { return reg; }
    long lastLostAt() { return lastLostAt; }
    long lastRestoredAt() { return lastRestoredAt; }
}
