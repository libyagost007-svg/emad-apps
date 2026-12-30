package ly.emad.retry;

/** حلقة المحاولة نفسها للطريقتين. جافا خالصة ليسهل اختبارها. */
final class Retry {
    /** ما يُرى الآن في التطبيق المستهدف. off: الزر ظاهر لكنه معطّل، أي أن التطبيق ما زال يردّ. glance: نظرة سريعة أثناء انتظار الرد، لم يُقرأ فيها نص الشاشة. */
    static final class Found { boolean busy, off, glance; Object button, message, target; int nodes; final StringBuilder text = new StringBuilder(); }

    interface Screen {
        Found look() throws Exception;
        void press(Object button, boolean tap) throws Exception;
        void idle(long ms) throws Exception;
        long now();
    }

    private static final long GONE_MS = 20_000, FIRST_MS = 20_000;
    private static final int DEAD_PRESSES = 6;
    /** بالوقت لا بعدد الضغطات وحده: الضغط كل جزء من الثانية لا يجعل التطبيق «معلّقًا» قبل أن يأخذ وقته. */
    private static final long DEAD_MS = 15_000, TOUCH_MS = 3000, RESULT_MS = 3000, SURE_MS = 500;

    volatile boolean stop;
    volatile String state = "starting", msg = "";
    volatile int count;
    volatile long nextAt;
    /** وقت آخر ضغطة، وهل ظهرت رسالة الانشغال ولو مرة (تستعملها طريقة الخلفية لتوقيت القفز). */
    volatile long lastPress;
    volatile boolean everSeen;
    /** المعدّل الفعلي بين آخر الضغطات (0 قبل الضغطة الثانية)، وهل سببه تأخر التطبيق في إظهار الزر. */
    volatile long realMs;
    volatile boolean appLate;
    /** طريقة القفز: غياب التطبيق جزء من الدورة، فيدخل في المعدّل. */
    volatile boolean countAway;
    /** زمن قصير: القارئ يكتفي بفحص الزر والرسالة بين القراءات الكاملة. */
    volatile boolean fast;
    private final long[] marks = new long[12];
    private int marked;

    private void mark(long at) {
        if (marked == marks.length) { System.arraycopy(marks, 1, marks, 0, marks.length - 1); marked--; }
        marks[marked++] = at;
        if (marked > 1) realMs = (at - marks[0]) / (marked - 1);
    }

    /** visible: التطبيق على شاشة المستخدم، فغيابه توقف مؤقت لا خطأ، وننتظر الرسالة مهما تأخرت. */
    String[] loop(Screen sc, boolean visible, String accept, long interval, long max, int maxTries) throws Exception {
        long began = sc.now(), seen = 0, clickedAt = 0;
        int dead = 0, good = 0, pressSig = 0;
        long deadAt = 0, touchAt = 0, goodAt = 0, offAt = 0;
        boolean tapNext = false, vanished = true, readable = false, wasOn = false, lateButton = false;
        fast = interval < Gap.FAST;
        while (true) {
            long now = sc.now();
            if (stop) return end("stopped", "أوقفته أنت.");
            if (now - began > max) return end("timeout", "انتهت المدة المحددة دون توفر سائق.");
            Found f = sc.look();
            long cost = sc.now() - now; // القراءة نفسها تأخذ وقتًا
            now += cost;
            readable |= f.nodes > 3;
            boolean shown = f.busy && f.button != null, armed = false;
            if (shown && !f.off) { wasOn = true; offAt = 0; }
            if (shown && f.off && wasOn) {
                // عطّل التطبيق زره حتى يصل ردّه: الضغط الآن قد يرسل الطلب مرتين. إن بقي معطّلًا طويلًا نعود لضغطه
                if (offAt == 0) offAt = now;
                if (now - offAt > GONE_MS) wasOn = false;
                state = "checking"; vanished = true; seen = now; good = 0;
                if (now > nextAt) lateButton = true;
            } else if (shown) {
                if (seen == 0) nextAt = now + interval;
                seen = now; good = 0; everSeen = true;
                // الشاشة تغيّرت بعد الضغطة (تحميل، عدّاد، نص جديد) = التطبيق استجاب حتى لو الرسالة ما اختفتش
                int sig = f.text.toString().hashCode() * 31 + f.nodes;
                if (clickedAt > 0 && sig != pressSig) vanished = true;
                state = "waiting";
                boolean last = maxTries > 0 && count >= maxTries;
                if (last) {
                    // بعد آخر محاولة ننتظر نتيجتها، ثم نتوقف إن بقيت الرسالة
                    if (now >= clickedAt + Math.max(interval, RESULT_MS)) return end("limit", "اكتمل عدد المحاولات دون توفر سائق.");
                } else if (now >= nextAt) {
                    // إن لم تتغيّر الشاشة بعد الضغط، جرّب اللمس بدل أمر النقر
                    if (clickedAt > 0 && !vanished) {
                        if (dead++ == 0) { deadAt = clickedAt; touchAt = clickedAt; }
                        if (now - touchAt >= TOUCH_MS) { tapNext = !tapNext; touchAt = now; }
                    } else dead = 0;
                    if (dead >= DEAD_PRESSES && now - deadAt >= DEAD_MS) return end("stuck", "التطبيق معلّق: الزر لا يستجيب للضغط.");
                    long at = sc.now();
                    appLate = clickedAt > 0 && lateButton;
                    sc.press(f.button, tapNext);
                    count++;
                    mark(at);
                    clickedAt = at;
                    lastPress = clickedAt;
                    pressSig = sig;
                    nextAt = clickedAt + interval;
                    vanished = false;
                }
                lateButton = false;
                armed = !last;
            } else if (f.glance) {
                // الرسالة لم ترجع بعد، والحكم على الشاشة الجديدة للقراءة الكاملة وحدها
                vanished = true;
                if (clickedAt > 0 && now > nextAt) lateButton = true;
            } else if (visible && f.nodes <= 3) {
                state = "paused";
                if (!countAway) marked = 0; // التوقف ليس من زمن المحاولات
                if (seen > 0) seen = now; // لا تُحسب مدة الغياب تعليقًا
            } else {
                vanished = true;
                if (clickedAt > 0 && now > nextAt) lateButton = true;
                if (seen == 0) {
                    if (visible) state = "ready";
                    else if (now - began > FIRST_MS) throw new Exception(readable
                            ? "لم أجد رسالة الانشغال وزر إعادة المحاولة. تأكد أنهما ظاهران قبل التشغيل."
                            : "تعذرت قراءة شاشة التطبيق في الخلفية على هذا الهاتف.");
                } else {
                    state = "checking";
                    int s = Logic.screen(f.text, accept);
                    if (s != Logic.ACCEPTED) good = 0; else if (good++ == 0) goodAt = now;
                    if (s == Logic.CONFIRMED || good >= 3 && now - goodAt >= SURE_MS) return end("accepted", "قُبل طلبك. افتح التطبيق لمتابعته.");
                    if (now - seen > GONE_MS) {
                        if (f.nodes <= 3) return end("stuck", "التطبيق أُغلق أو لا يعرض شيئًا.");
                        if (s == Logic.CHECKOUT) return end("stuck", "اختفت نافذة إعادة المحاولة وبقيت صفحة الطلب معلّقة. راجع طلباتك قبل إعادة التشغيل حتى لا يتكرر الطلب.");
                        if (s == Logic.FAILED) return end("stuck", "ظهرت رسالة خطأ بدل نافذة إعادة المحاولة: " + cut(f.text));
                        return end("changed", "انتقل التطبيق إلى شاشة أخرى، وقد يكون الطلب قُبل. الظاهر فيها: " + cut(f.text));
                    }
                }
            }
            long wait = clickedAt > 0 && now - clickedAt < 4000 ? 250 : 800;
            if (fast && clickedAt > 0 && now - clickedAt < GONE_MS && !"paused".equals(state)) wait = Math.max(interval < 1000 ? 80 : 200, Math.min(cost, 500)); // لا نشغل المعالج أكثر من نصف الوقت في الانتظار
            // لا ننام أطول من موعد المحاولة، حتى يكون الزمن المختار هو الفعلي
            if (armed) wait = Math.max(10, Math.min(wait, nextAt - sc.now()));
            sc.idle(wait);
        }
    }

    private static String[] end(String state, String why) { return new String[]{state, why}; }
    private static String cut(CharSequence s) { return s.length() > 140 ? s.subSequence(0, 140) + "…" : s.toString(); }
}
