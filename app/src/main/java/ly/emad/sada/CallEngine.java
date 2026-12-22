package ly.emad.sada;

import android.content.Context;

/** محرّك مركزي: مصدر واحد للحقيقة لبدء/إيقاف التسجيل من أي خدمة. */
public class CallEngine {

    private static CallEngine INSTANCE;
    private final Recorder recorder;
    private final Store store;
    private String activeKey; // يمنع تسجيلين في آن واحد

    private final Context ctxApp;

    private CallEngine(Context c) {
        this.ctxApp = c.getApplicationContext();
        this.recorder = new Recorder(c);
        this.store = new Store(c);
    }

    public static synchronized CallEngine get(Context c) {
        if (INSTANCE == null) INSTANCE = new CallEngine(c.getApplicationContext());
        return INSTANCE;
    }

    public boolean isRecording() { return recorder.isActive(); }

    /** بداية مكالمة. key يميّز المصدر لمنع التكرار. */
    public synchronized void onCallStart(String key, String name, String number,
                                         String source, String line, boolean incoming) {
        onCallStart(key, name, number, source, line, incoming, false);
    }

    public synchronized void onCallStart(String key, String name, String number,
                                         String source, String line, boolean incoming, boolean forceMic) {
        if (recorder.isActive()) return;
        if (!store.shouldRecord(number, name)) {
            Diag.log(ctxApp, "قواعد", "ما تسجّلتش حسب قواعد التسجيل: " + (name != null ? name : number));
            return;
        }
        activeKey = key;
        video = false;
        recorder.setForceMic(forceMic);
        recorder.setMeta(name, number, source, line, incoming);
        recorder.start();
    }

    /** اسم أحسن للمكالمة الشغّالة (من إشعار التطبيق). */
    public synchronized void updateName(String key, String name) {
        if (!recorder.isActive() || key == null || !key.equals(activeKey)) return;
        String cur = recorder.name();
        if (cur == null || CallNotificationService.isGenericName(cur)) recorder.setName(name);
    }

    private boolean video;

    /** المكالمة الشغّالة فيديو (نسجلوا صوتها بس). */
    public synchronized void markVideo(String key) {
        if (recorder.isActive() && key != null && key.equals(activeKey)) video = true;
    }

    public synchronized Rec onCallEnd(String key) {
        if (!recorder.isActive()) return null;
        if (key != null && activeKey != null && !key.equals(activeKey)) return null;
        activeKey = null;
        long recStart = recorder.startedAt();
        final Rec r = recorder.stop();
        final boolean wasVideo = video;
        video = false;
        if (r != null && wasVideo) r.video = true;
        final long recEnd = System.currentTimeMillis();
        final boolean outgoingLine = r != null && "خط".equals(r.source) && !r.incoming && CallWatch.outgoing;
        final long ans = CallWatch.answerAt;
        CallWatch.end();
        final boolean appCall = key != null && key.startsWith("app:");
        final boolean appRinging = AppCallWatch.ringingSeen;
        final long appAns = AppCallWatch.answerAt;
        if (appCall) AppCallWatch.pkg = null;
        if (r == null) return null;
        // بعد المكالمة في الخلفية: قص الرنين (يستنى سجل المكالمات ثانيتين)، وبعدين التفريغ والتنظيف
        new Thread(() -> {
            if ("خط".equals(r.source)) CallWatch.fillFromCallLog(ctxApp, store, r, recStart);
            Rec x = outgoingLine ? CallWatch.finishOutgoing(ctxApp, store, r, recStart, recEnd, ans)
                    : appCall ? AppCallWatch.finish(ctxApp, store, r, recStart, appRinging, appAns) : r;
            if (x != null && wasVideo && !x.video) x.video = true;
            if (x != null && wasVideo) store.update(x);
            if (x != null && store.sada8()) x = Sada8.convert(ctxApp, store, x);
            if (x != null) store.syncCopyLater(x);
            if (x != null && store.autoTranscribe() && Transcripts.available(ctxApp)) Transcripts.enqueue(ctxApp, x, null);
            try { store.cleanup(); } catch (Throwable ignore) {}
        }, "sada-after-call").start();
        return r;
    }

    public long elapsed() { return recorder.elapsed(); }
}
