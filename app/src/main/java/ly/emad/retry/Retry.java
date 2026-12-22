package ly.emad.retry;

/** حلقة المحاولة نفسها للطريقتين. جافا خالصة ليسهل اختبارها. */
final class Retry {
    /** ما يُرى الآن في التطبيق المستهدف. */
    static final class Found { boolean busy; Object button; int nodes; final StringBuilder text = new StringBuilder(); }

    interface Screen {
        Found look() throws Exception;
        void press(Object button, boolean tap) throws Exception;
        void idle(long ms) throws Exception;
        long now();
    }

    private static final long GONE_MS = 20_000, FIRST_MS = 20_000;
    private static final int DEAD_PRESSES = 6;

    volatile boolean stop;
    volatile String state = "starting", msg = "";
    volatile int count;
    volatile long nextAt;
    /** وقت آخر ضغطة، وهل ظهرت رسالة الانشغال ولو مرة (تستعملها طريقة الخلفية لتوقيت القفز). */
    volatile long lastPress;
    volatile boolean everSeen;

    /** visible: التطبيق على شاشة المستخدم، فغيابه توقف مؤقت لا خطأ، وننتظر الرسالة مهما تأخرت. */
    String[] loop(Screen sc, boolean visible, String accept, long interval, long max, int maxTries) throws Exception {
        long began = sc.now(), seen = 0, clickedAt = 0;
        int dead = 0, good = 0, pressSig = 0;
        boolean tapNext = false, vanished = true, readable = false;
        while (true) {
            long now = sc.now();
            if (stop) return end("stopped", "أوقفته أنت.");
            if (now - began > max) return end("timeout", "انتهت المدة المحددة دون توفر سائق.");
            Found f = sc.look();
            readable |= f.nodes > 3;
            if (f.busy && f.button != null) {
                if (seen == 0) nextAt = now + interval;
                seen = now; good = 0; everSeen = true;
                // الشاشة تغيّرت بعد الضغطة (تحميل، عدّاد، نص جديد) = التطبيق استجاب حتى لو الرسالة ما اختفتش
                int sig = f.text.toString().hashCode() * 31 + f.nodes;
                if (clickedAt > 0 && sig != pressSig) vanished = true;
                state = "waiting";
                if (now >= nextAt) {
                    // بعد آخر محاولة ننتظر فاصلًا كاملًا لنتيجتها، ثم نتوقف إن بقيت الرسالة
                    if (maxTries > 0 && count >= maxTries) return end("limit", "اكتمل عدد المحاولات دون توفر سائق.");
                    // إن لم تختفِ الرسالة بعد الضغطة السابقة، جرّب اللمس بدل أمر النقر
                    if (clickedAt > 0 && !vanished) { tapNext = !tapNext; dead++; } else dead = 0;
                    if (dead >= DEAD_PRESSES) return end("stuck", "التطبيق معلّق: الزر لا يستجيب للضغط.");
                    sc.press(f.button, tapNext);
                    count++;
                    clickedAt = sc.now();
                    lastPress = clickedAt;
                    pressSig = sig;
                    nextAt = clickedAt + interval;
                    vanished = false;
                }
            } else if (visible && f.nodes <= 3) {
                state = "paused";
                if (seen > 0) seen = now; // لا تُحسب مدة الغياب تعليقًا
            } else {
                vanished = true;
                if (seen == 0) {
                    if (visible) state = "ready";
                    else if (now - began > FIRST_MS) throw new Exception(readable
                            ? "لم أجد رسالة الانشغال وزر إعادة المحاولة. تأكد أنهما ظاهران قبل التشغيل."
                            : "تعذرت قراءة شاشة التطبيق في الخلفية على هذا الهاتف.");
                } else {
                    state = "checking";
                    int s = Logic.screen(f.text, accept);
                    good = s == Logic.ACCEPTED ? good + 1 : 0;
                    if (s == Logic.CONFIRMED || good >= 3) return end("accepted", "قُبل طلبك. افتح التطبيق لمتابعته.");
                    if (now - seen > GONE_MS) {
                        if (f.nodes <= 3) return end("stuck", "التطبيق أُغلق أو لا يعرض شيئًا.");
                        if (s == Logic.CHECKOUT) return end("stuck", "اختفت نافذة إعادة المحاولة وبقيت صفحة الطلب معلّقة. راجع طلباتك قبل إعادة التشغيل حتى لا يتكرر الطلب.");
                        if (s == Logic.FAILED) return end("stuck", "ظهرت رسالة خطأ بدل نافذة إعادة المحاولة: " + cut(f.text));
                        return end("changed", "انتقل التطبيق إلى شاشة أخرى، وقد يكون الطلب قُبل. الظاهر فيها: " + cut(f.text));
                    }
                }
            }
            sc.idle(clickedAt > 0 && now - clickedAt < 4000 ? 250 : 800);
        }
    }

    private static String[] end(String state, String why) { return new String[]{state, why}; }
    private static String cut(CharSequence s) { return s.length() > 140 ? s.subSequence(0, 140) + "…" : s.toString(); }
}
