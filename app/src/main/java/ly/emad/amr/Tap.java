package ly.emad.amr;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * الضغطة على الأيقونة: ما تفتحش أي شاشة. نافذة شفافة صغيرة بالضبط فوق الأيقونة،
 * تسمع كلامك، والضغطة الثانية على نفس الأيقونة تنفّذ.
 */
public class Tap extends Activity {
    static final String EXTRA_JOB = "job", EXTRA_TEXT = "text";

    enum Phase { LISTEN, ASK, CONFIRM, RUN, END }

    // ---- للاختبار: كلام جاهز بدل الميكروفون
    static final Deque<String> fakeHeard = new ArrayDeque<>();
    static volatile boolean fakeMic;
    static volatile Tap live;
    static volatile String lastResult;
    static volatile boolean lastOk;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Phase phase = Phase.LISTEN;
    private Orb orb;
    private TextView bubble;
    private SpeechRecognizer sr;
    private final StringBuilder heard = new StringBuilder();
    private int langIdx, quietErrors, errorCount, engineIdx, clientErrors;
    private List<String> engines = new ArrayList<>();
    private boolean anyPartial;
    /** بعد الضغطة الثانية: نستنو المحرك يكمّل الجملة (آخر كلمة) بدل ما نقطعوه. */
    private boolean awaitingFinal;
    /** آخر مرة تغيّر فيها الكلام اللي سمعناه، وهل آخر حاجة كانت نتيجة نهائية من المحرك. */
    private long lastTextAt; private boolean finalGot, openLast; private String lastSeenText = "";
    private void textChanged(boolean isFinal) {
        String now = (heard + " " + partial).trim();
        if (!now.equals(lastSeenText) || isFinal) { lastSeenText = now; lastTextAt = SystemClock.uptimeMillis(); }
        finalGot = isFinal;
    }
    /** الكلام اللي سمعناه أمر مفهوم؟ (عشان ننفذو بمجرد ما تكمل كلامك) */
    private boolean looksComplete(String said) {
        try {
            List<Cmd> l = Cmd.parse(said, People.matcher(this), System.currentTimeMillis());
            if (l.isEmpty()) return false;
            for (Cmd c : l) if (c.type == Cmd.Type.UNKNOWN) return false;
            Cmd last = l.get(l.size() - 1);
            if (last.type == Cmd.Type.CALL && (last.who == null || last.who.isEmpty())) return false;
            if (last.type == Cmd.Type.OPEN && (last.app == null || last.app.isEmpty())) return false;
            openLast = last.type == Cmd.Type.OPEN;
            return true;
        } catch (RuntimeException e) { return false; }
    }
    private final Runnable finalTimeout = () -> { if (awaitingFinal) { tr("المحرك ما رجّعش الجملة في وقتها — نعتمد اللي عندنا"); finishAwait(); } };
    private float maxRms = -10f;
    private String lastPartialLogged = "";
    /** أحسن كلام جزئي في الجملة الحالية: بعض المحركات تطلع الكلام وانت تحكي وترجع النتيجة النهائية فاضية. */
    private String bestPartial = "";
    /** للاختبار: ما نشغلوش محرك حقيقي، والاختبار يبعت أحداث المحرك بنفسه. */
    static volatile boolean noEngine;
    static volatile List<String> enginesOverride;
    private boolean micTest;
    static final String EXTRA_MICTEST = "mictest";
    private String partial = "";
    private long lastVoice;
    private boolean once;                // وضع «جواب واحد» (تأكيد أو سؤال)
    private OnceAnswer onceCb;
    private long onceDeadline;
    private int confirmTries;
    private final List<Cmd> queue = new ArrayList<>();
    private int qi;
    private Runner.Job job;
    private final List<String> results = new ArrayList<>();
    private boolean anyFail;
    final RectF iconInWindow = new RectF();
    Rect windowRect = new Rect();

    interface OnceAnswer { void heard(String s); }

    // ---- سجل المراحل (للتقرير): كل خطوة من الضغطة للتنفيذ
    private final StringBuilder trail = new StringBuilder();
    private long t0;
    private boolean logged;
    static volatile String lastTrail;

    void tr(String s) {
        trail.append('+').append(SystemClock.uptimeMillis() - t0).append("ms ").append(s).append('\n');
        android.util.Log.i("AmrTrail", "+" + (SystemClock.uptimeMillis() - t0) + "ms " + s);
        lastTrail = trail.toString();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        noAnimation();
        live = this;
        Ui.init(this);
        Speaker.warm(this);
        String jobJson = getIntent().getStringExtra(EXTRA_JOB);
        if (jobJson == null && getIntent().getStringExtra(EXTRA_TEXT) == null && (!People.can(this, Manifest.permission.RECORD_AUDIO) || !Prefs.of(this).getBoolean("setupSeen", false))) {
            startActivity(new Intent(this, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::backPressed);
        }
        begin(getIntent());
    }

    /** بداية جديدة: أول ضغطة، أو ضغطة جت والأمر اللي قبلها يقفل. */
    private void begin(Intent in) {
        h.removeCallbacksAndMessages(null);
        trail.setLength(0); t0 = SystemClock.uptimeMillis(); logged = false;
        tr("بداية · مكان من الشاشة الرئيسية: " + (in.getSourceBounds() == null ? "لا" : in.getSourceBounds().toShortString())
                + " · إمكانية الوصول: " + (Acc.me != null ? "شغالة" : "مطفية"));
        heard.setLength(0); partial = ""; lastSeenText = ""; lastTextAt = SystemClock.uptimeMillis(); finalGot = false; queue.clear(); qi = 0; results.clear(); anyFail = false; batch = false; jobs.clear();
        once = false; onceCb = null; job = null; confirmTries = 0; googleOpen = false; googleBroken = false; answerCb = null;
        langIdx = 0; quietErrors = 0; errorCount = 0; maxRms = -10f; lastPartialLogged = ""; bestPartial = "";
        engineIdx = 0; clientErrors = 0; anyPartial = false; awaitingFinal = false;
        engines = enginesOverride != null ? new ArrayList<>(enginesOverride) : Ears.chain(this);
        tr("المحركات: " + engines.size());
        if (sr != null) { try { sr.destroy(); } catch (RuntimeException ignored) { } sr = null; }
        // نحمّلوا جهات الاتصال ونبنيوا الفهرس وانت تتكلم، مش بعد الضغطة الثانية
        final android.content.Context app = getApplicationContext();
        new Thread(() -> { try { People.index(app); } catch (RuntimeException ignored) { } }, "contacts").start();
        micTest = in.getBooleanExtra(EXTRA_MICTEST, false);
        phase = Phase.LISTEN;
        place(in.getSourceBounds());
        build();
        retryFind(1);
        h.postDelayed(watchdog, 500);
        String jobJson = in.getStringExtra(EXTRA_JOB);
        String typed = in.getStringExtra(EXTRA_TEXT);
        if (typed != null) { phase = Phase.RUN; orb.setState(Orb.State.RUN); show(typed); h.post(() -> process(typed)); return; }
        if (jobJson != null) {
            try {
                job = Runner.fromJson(new JSONObject(jobJson));
                job.cmd.at = 0;
                afterPrepare();
            } catch (Exception e) { end(false, "الأمر المجدول تالف"); }
            return;
        }
        inside = Prefs.listen(this).equals("inside");
        if (mic != null) mic.stop();
        thinking = false;
        if (inside) { Asr.warm(this); tr("المحرك الداخلي (بدون نت)" + (Asr.bundled(this) ? "" : " — النموذج مش موجود!")); }
        if (!micTest && !inside && "google".equals(Prefs.listen(this))) { googleDialog(); return; }
        startListening();
    }

    /** الطريقة البديلة: نافذة قوقل للكلام (مضمونة على أي جهاز فيه تطبيق قوقل). ضغطة وحدة، وتنفّذ لما تسكت. */
    /** للاختبار: نافذة كلام بديلة. */
    static volatile android.content.ComponentName googleOverride;
    private boolean googleOpen;
    private long googleAt;

    private OnceAnswer answerCb;
    private Phase answerPhase;
    /** نافذة قوقل ما اشتغلتش في الضغطة هذي: باقي الأسئلة بالطريقة الصامتة. */
    private boolean googleBroken;

    private boolean googleMode() { return "google".equals(Prefs.listen(this)); }

    private boolean openGoogle(int req, String prompt) {
        googleOpen = true;
        googleAt = SystemClock.uptimeMillis();
        lastVoice = SystemClock.uptimeMillis();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Prefs.lang(this))
                .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
        if (googleOverride != null) i.setComponent(googleOverride);
        try { startActivityForResult(i, req); return true; }
        catch (RuntimeException e) {
            googleOpen = false;
            googleBroken = true;
            tr("نافذة قوقل مش موجودة — نكمّلوا بالطريقة الصامتة");
            if (req == 79) askSilently(); else startListening();
            return false;
        }
    }

    /** نفس السؤال بالميكروفون الصامت (لو نافذة قوقل ما اشتغلتش). */
    private void askSilently() {
        OnceAnswer cb = answerCb; answerCb = null;
        if (cb == null) return;
        phase = answerPhase;
        once = true;
        partial = ""; bestPartial = "";
        onceCb = cb;
        onceDeadline = SystemClock.uptimeMillis() + Prefs.confirmWait(this) * 1000L;
        listen();
    }

    private void googleDialog() {
        phase = Phase.LISTEN;
        orb.setState(Orb.State.LISTEN);
        tr("نافذة قوقل للكلام");
        openGoogle(77, "قول أمرك…");
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 79) {
            googleOpen = false;
            java.util.ArrayList<String> l = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            String ans = l != null && !l.isEmpty() ? l.get(0) : null;
            tr("جواب بنافذة قوقل: " + (ans == null ? "ما فيش" : "«" + ans + "»"));
            if ((ans == null || ans.trim().isEmpty()) && SystemClock.uptimeMillis() - googleAt < 1500 && googleOverride == null) {
                googleBroken = true;
                tr("نافذة قوقل قفلت فوراً — الجواب بالطريقة الصامتة");
                askSilently();
                return;
            }
            OnceAnswer cb = answerCb; answerCb = null;
            if (cb != null && !isFinishing()) cb.heard(ans == null || ans.trim().isEmpty() ? null : ans.trim());
            return;
        }
        if (req != 77) return;
        googleOpen = false;
        java.util.ArrayList<String> l = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        String said = l != null && !l.isEmpty() ? l.get(0) : null;
        tr("قوقل سمع: " + (said == null ? "ما فيش" : "«" + said + "»") + " (نتيجة " + res + ")");
        if (said == null || said.trim().isEmpty()) {
            if (SystemClock.uptimeMillis() - googleAt < 1500 && googleOverride == null) {
                // النافذة قفلت فوراً (عطل فيها): نكملوا بالطريقة الصامتة
                tr("نافذة قوقل قفلت فوراً — نسمع بالطريقة الصامتة");
                googleBroken = true;
                startListening();
                return;
            }
            cancel("ما سمعتش حاجة");
            return;
        }
        heard.setLength(0); heard.append(said);
        phase = Phase.RUN;
        orb.setState(Orb.State.RUN);
        process(said);
    }

    private void noAnimation() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        } else {
            overridePendingTransition(0, 0);
        }
    }

    // ------------------------------------------------ النافذة فوق الأيقونة

    private void place(Rect src) { place(src, null); }

    private void place(Rect src, Rect forced) {
        Rect screen = getWindowManager().getCurrentWindowMetrics().getBounds();
        int dp = Ui.dp(this, 1);
        Rect icon = src != null && !src.isEmpty() && !Prefs.of(this).getBoolean("dbgIgnoreBounds", false) ? new Rect(src) : null;
        placedBy = icon != null ? "الشاشة الرئيسية" : null;
        if (forced != null) { icon = new Rect(forced); placedBy = "إمكانية الوصول"; }
        // أيقونة برا الشاشة (أو مقاس غريب): نرجع للمكان الاحتياطي
        if (icon != null && (!screen.contains(icon) || icon.width() > screen.width() / 2 || icon.height() > screen.height() / 3)) icon = null;
        // سامسونج ما تبعتش مكان الأيقونة مع الاختصارات: نلقوها بخدمة إمكانية الوصول
        if (icon == null && Acc.me != null && !Prefs.of(this).getBoolean("dbgNoFind", false)) {
            Rect clicked = Acc.recentIconClick();
            if (clicked != null && screen.contains(clicked)) { icon = clicked; placedBy = "إمكانية الوصول"; }
        }
        if (icon == null) {
            Rect found = findIconNow(screen);
            if (found != null) { icon = found; placedBy = "إمكانية الوصول"; }
        }
        if (icon != null) {
            // ضبط يدوي من الإعدادات (لو الحركة مزحزحة شوية)
            int dx = Prefs.of(this).getInt(Prefs.NUDGE_X, 0) * dp, dy = Prefs.of(this).getInt(Prefs.NUDGE_Y, 0) * dp;
            float k = Prefs.of(this).getInt(Prefs.NUDGE_SIZE, 100) / 100f;
            int cx = icon.centerX() + dx, cy = icon.centerY() + dy, half = Math.round(icon.width() * k / 2f);
            icon = new Rect(cx - half, cy - half, cx + half, cy + half);
        }
        if (icon == null) {
            placedBy = "المكان الاحتياطي";
            int s = 64 * dp;
            int y = Math.max(screen.top + s, Math.min(screen.bottom - 230 * dp, (int) (screen.height() * 0.62f)));
            icon = new Rect(screen.centerX() - s / 2, y, screen.centerX() + s / 2, y + s);
        }
        int iw = icon.width(), ih = icon.height();
        int bubbleH = Prefs.on(this, Prefs.TRANSCRIPT) ? 96 * dp : 0;
        int w = Math.min(screen.width() - 16 * dp, Math.max((int) (iw * 3.2f), 300 * dp));
        int left = Math.max(screen.left + 8 * dp, Math.min(icon.centerX() - w / 2, screen.right - w - 8 * dp));
        int pad = (int) (ih * 0.75f);
        boolean below = icon.bottom + ih * 0.5f + bubbleH < screen.bottom - 24 * dp;
        int top, bottom;
        if (below) { top = icon.top - pad; bottom = icon.bottom + (int) (ih * 0.55f) + bubbleH; }
        else { top = icon.top - pad - bubbleH; bottom = icon.bottom + (int) (ih * 0.55f); }
        top = Math.max(screen.top, top);
        bottom = Math.min(screen.bottom, bottom);
        if (bottom - top < ih * 2) { top = Math.max(screen.top, icon.top - ih / 2); bottom = Math.min(screen.bottom, icon.bottom + ih / 2); }
        fallback = "المكان الاحتياطي".equals(placedBy);
        if (fallback) {
            // ما عرفناش مكان الأيقونة: النافذة الشفافة تغطي الشاشة كلها، وأي ضغطة (حتى على الأيقونة الحقيقية) = تنفيذ
            left = screen.left; top = screen.top; w = screen.width(); bottom = screen.bottom;
        }
        windowRect.set(left, top, left + w, bottom);
        if (t0 > 0) tr("المكان: " + placedBy + " " + icon.toShortString() + " · النافذة " + windowRect.toShortString());
        Prefs.of(this).edit().putString("lastPlace", placedBy + " · " + icon.left + "," + icon.top + " · " + icon.width() + "×" + icon.height()).apply();
        iconInWindow.set(icon.left - left, icon.top - top, icon.right - left, icon.bottom - top);

        Window win = getWindow();
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        win.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        WindowManager.LayoutParams lp = win.getAttributes();
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = left; lp.y = top;
        lp.width = w; lp.height = bottom - top;
        lp.dimAmount = 0f;
        lp.windowAnimations = 0;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        win.setAttributes(lp);
        win.setBackgroundDrawableResource(android.R.color.transparent);
        bubbleBelow = below;
    }

    private Rect findIconNow(Rect screen) {
        if (Acc.me == null || Prefs.of(this).getBoolean("dbgNoFind", false)) return null;
        List<Object[]> l = null;
        try { l = Acc.me.findIcons(Prefs.label(this)); } catch (RuntimeException ignored) { }
        if (l == null || l.size() != 1) return null; // أكثر من أيقونة: ما نخمّنوش
        Rect found = (Rect) l.get(0)[1];
        return screen.contains(found) && found.width() < screen.width() / 2 ? found : null;
    }

    /** وقت فتح الاختصار، الشاشة الرئيسية ممكن تكون لسه في حركة الانتقال: نعاودوا ندوروا على الأيقونة شوية. */
    private void retryFind(int attempt) {
        if (!fallback || attempt > 8 || micTest) return;
        h.postDelayed(() -> {
            if (isFinishing() || !fallback || (phase != Phase.LISTEN && phase != Phase.ASK && phase != Phase.CONFIRM)) return;
            Rect screen = getWindowManager().getCurrentWindowMetrics().getBounds();
            // حدث الضغطة على الأيقونة ممكن يوصل بعد ما تنفتح نافذتنا بشوية
            Rect found = Prefs.of(this).getBoolean("dbgNoFind", false) ? null : Acc.recentIconClick();
            if (found != null && !screen.contains(found)) found = null;
            if (attempt == 1) tr("آخر ضغطة شافتها الخدمة: " + Acc.lastClickDebug + " (الآن " + SystemClock.uptimeMillis() + ")");
            if (found == null && Acc.clickedRecently()) {
                // شفنا الضغطة لكن ما عرفناش أي أيقونة: ما نخمّنوش، نقعدوا على الشاشة كلها (أي ضغطة = تنفيذ)
                tr("الضغطة على أيقونة «أمر» بس مكانها مش أكيد: نقعد على الشاشة كلها");
                return;
            }
            if (found == null && attempt >= 3 && !Prefs.of(this).getBoolean("dbgNoFind", false)) {
                Rect c = Acc.cachedIconRect();
                if (c != null && screen.contains(c)) found = c;
            }
            if (found == null) found = findIconNow(screen);
            relocate(found, attempt);
        }, 200L + attempt * 150L);
    }

    private void relocate(Rect found, int attempt) {
        if (isFinishing() || !fallback) return;
        {
            if (found == null) { retryFind(attempt + 1); return; }
            tr("لقيت الأيقونة في المحاولة " + attempt);
            place(null, found);
            orb.setIcon(iconInWindow);
            FrameLayout.LayoutParams bl = (FrameLayout.LayoutParams) bubble.getLayoutParams();
            bl.gravity = (bubbleBelow ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
            bubble.setLayoutParams(bl);
        }
    }

    private boolean bubbleBelow = true;
    String placedBy;
    boolean fallback;
    private final Runnable outsideCancel = () -> cancel("ألغيت الأمر");

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        orb = new Orb(this);
        orb.setIcon(iconInWindow);
        root.addView(orb, new FrameLayout.LayoutParams(-1, -1));
        bubble = Ui.text(this, "", 15, Ui.bold, Ui.GOLD_HI);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        bubble.setMaxLines(3);
        bubble.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        bubble.setBackground(Ui.round(this, 0xF00A1020, 0x99D9B66E, 18));
        bubble.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                (bubbleBelow ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL);
        bl.leftMargin = bl.rightMargin = Ui.dp(this, 6);
        bl.bottomMargin = bl.topMargin = Ui.dp(this, 6);
        root.addView(bubble, bl);
        root.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { tr("لمسة برا النافذة"); outside(); return true; }
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            if (fallback) { tr("ضغطة (الشاشة كلها)"); iconTapped(); }
            else if (orb.hit(e.getX(), e.getY())) { tr("ضغطة على الأيقونة (النافذة)"); iconTapped(); }
            else { tr("ضغطة في النافذة برا الأيقونة"); outside(); }
            return true;
        });
        setContentView(root);
    }

    private void show(String s) {
        if (bubble == null) return;
        if (!Prefs.on(this, Prefs.TRANSCRIPT) || s == null || s.isEmpty()) { bubble.setVisibility(View.INVISIBLE); return; }
        bubble.setText(s);
        bubble.setVisibility(View.VISIBLE);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { tr("لمسة برا النافذة"); outside(); return true; }
        return super.onTouchEvent(e);
    }

    private void outside() {
        if (!Prefs.on(this, Prefs.CANCEL_OUTSIDE) || googleOpen) return;
        // نستنى شوية: لو اللمسة كانت على الأيقونة الحقيقية، الشاشة الرئيسية تبعتلنا الضغطة وننفّذ بدل ما نلغي
        if (phase == Phase.LISTEN || phase == Phase.ASK || phase == Phase.CONFIRM) {
            h.removeCallbacks(outsideCancel);
            h.postDelayed(outsideCancel, 550);
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { backPressed(); }

    private void backPressed() {
        if (Prefs.on(this, Prefs.CANCEL_BACK) && phase != Phase.RUN) cancel("ألغيت الأمر");
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        h.removeCallbacks(outsideCancel);
        tr("ضغطة من الشاشة الرئيسية (فتح الاختصار مرة ثانية) · المرحلة " + phase);
        if (phase == Phase.END || intent.hasExtra(EXTRA_TEXT) || intent.hasExtra(EXTRA_JOB)) {
            // الأمر اللي قبل كمل وهو يقفل: نبدأ من جديد بدل ما تضيع ضغطتك
            setIntent(intent);
            stopMic();
            if (!isFinishing()) { live = this; begin(intent); return; }
            startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        iconTapped();
    }

    /** الضغطة التانية على الأيقونة. */
    void iconTapped() {
        h.removeCallbacks(outsideCancel);
        switch (phase) {
            case LISTEN: {
                if (inside && !fakeMic) { insideSecondTap(); return; }
                if (awaitingFinal) return;
                String soFar = (heard + " " + (partial.isEmpty() ? bestPartial : partial)).trim();
                if ((sr != null || noEngine) && !fakeMic && (!soFar.isEmpty() || maxRms > 5f)) {
                    // نطلبوا من المحرك يقفل الجملة ويرجّعها كاملة (ما نقطعوش آخر كلمة)
                    awaitingFinal = true;
                    lastVoice = SystemClock.uptimeMillis();
                    tr("الضغطة الثانية — نستنو المحرك يكمّل الجملة");
                    show(soFar.isEmpty() ? "لحظة…" : soFar);
                    if (sr != null) try { sr.stopListening(); } catch (RuntimeException ignored) { }
                    h.postDelayed(finalTimeout, soFar.isEmpty() ? 2000 : 800);
                    return;
                }
                finishAwait();
                return;
            }
            default:
                iconTappedRest();
        }
    }

    /** الجملة كاملة جاهزة (أو خلصت المهلة): نفهموا وننفّذوا. */
    private void finishAwait() {
        awaitingFinal = false;
        h.removeCallbacks(finalTimeout);
        {
            {
                String said = (heard + " " + (partial.isEmpty() ? bestPartial : partial)).trim();
                stopMic();
                tr("أعلى مستوى صوت: " + Math.round(maxRms));
                if (micTest) { end(!said.isEmpty(), said.isEmpty() ? "ما سمعتش حاجة (أعلى صوت " + Math.round(maxRms) + ")" : "سمعت: «" + said + "»"); return; }
                if (said.isEmpty()) {
                    // ضغطتين بدون كلام = الإعدادات
                    lastOk = true; lastResult = "الإعدادات";
                    tr("ضغطتين بدون كلام → الإعدادات");
                    record(true, "فتح الإعدادات");
                    phase = Phase.END;
                    startActivity(new Intent(this, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                    return;
                }
                process(said);
            }
        }
    }

    private void iconTappedRest() {
        switch (phase) {
            case ASK: {
                if (inside && !fakeMic) { finishOnceInside("ضغطة على الأيقونة"); return; }
                String said = (partial.isEmpty() ? bestPartial : partial).trim();
                if (!said.isEmpty() && onceCb != null) { OnceAnswer cb = onceCb; onceCb = null; stopMic(); cb.heard(said); }
                return;
            }
            case CONFIRM:
                // ضغطة متأخرة (كانت للتنفيذ) ما تأكدش الإرسال بالغلط
                if (SystemClock.uptimeMillis() - askedAt < 1500) { tr("ضغطة بعد السؤال مباشرة — ما نعتبروهاش تأكيد"); return; }
                if (Prefs.on(this, Prefs.CONFIRM_TAP)) { onceCb = null; stopMic(); Speaker.stop(); execute(); }
                return;
            default:
        }
    }

    // ------------------------------------------------ الميكروفون

    private void startListening() {
        phase = Phase.LISTEN;
        orb.setState(Orb.State.LISTEN);
        Speaker.chime(this, Speaker.START);
        lastVoice = SystemClock.uptimeMillis();
        googleOpen = false;
        show("نسمع فيك… (ضغطة بدون كلام = الإعدادات)");
        once = false;
        h.postDelayed(this::listen, Prefs.on(this, Prefs.SOUNDS) ? 260 : 0);
    }

    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            long now = SystemClock.uptimeMillis();
            if (googleOpen) { h.postDelayed(this, 400); return; } // نافذة قوقل هي اللي تستنى كلامك وتقرر
            if (thinking) {
                // المحرك ما يعلقش التطبيق: لو ما رجعش في وقته نوقفوا ونقولوا عاود (النتيجة لو جت بعدين تتجاهل)
                if (now - thinkingAt > Asr.uiLimitMs()) {
                    thinking = false;
                    tr("المحرك ما رجعش في " + (now - thinkingAt) + "ms — وقفنا · " + Asr.lastTiming);
                    end(false, SLOW_MSG);
                    return;
                }
                h.postDelayed(this, 400); return;
            }
            boolean insideSpoke = inside && mic != null && mic.spoke();
            if (phase == Phase.LISTEN && Prefs.on(Tap.this, Prefs.AUTO_CANCEL) && now - lastVoice > Prefs.silenceSec(Tap.this) * 1000L
                    && heard.length() == 0 && partial.isEmpty() && !insideSpoke) {
                cancel("ألغيت لأنك سكتت");
                return;
            }
            if (phase == Phase.LISTEN && Prefs.on(Tap.this, Prefs.AUTO_CANCEL) && now - lastVoice > Prefs.silenceSec(Tap.this) * 1000L * 3) {
                cancel("ألغيت لأنك سكتت");
                return;
            }
            if (micTest && phase == Phase.LISTEN && now - t0 > 9000) { iconTapped(); return; }
            if (!inside && phase == Phase.LISTEN && !micTest && !once && !awaitingFinal && Prefs.on(Tap.this, Prefs.AUTO_RUN)) {
                String said = (heard + " " + (partial.isEmpty() ? bestPartial : partial)).trim();
                long quiet = now - lastTextAt;
                if (!said.isEmpty() && quiet > (finalGot ? 800 : 1400) && looksComplete(said)
                        && (!openLast || quiet > 2000)) { // «افتح واتساب…» ممكن يكملها «واتصل بفلان»
                    tr("كمّلت كلامك (" + quiet + " ملي ثانية بدون كلام جديد) — ننفذ على طول");
                    finishAwait();
                    return;
                }
            }
            if (inside && !fakeMic && once && onceCb != null && now > onceDeadline) {
                // لو لسه تتكلم نستنوك شوية (لين 6 ثواني زيادة)
                if (mic != null && now - lastVoice < 700 && now < onceDeadline + 6000) { h.postDelayed(this, 300); return; }
                finishOnceInside("خلصت مهلة الجواب");
                h.postDelayed(this, 400);
                return;
            }
            if (once && onceCb != null && now > onceDeadline) {
                // المهلة خلصت: لو المحرك طلّع كلام جزئي نعتمده بدل «ما جاوبتش»
                String got = (partial.isEmpty() ? bestPartial : partial).trim();
                OnceAnswer cb = onceCb; onceCb = null; stopMic();
                if (!got.isEmpty()) tr("خلصت مهلة الجواب — نعتمد الكلام الجزئي: «" + got + "»");
                partial = ""; bestPartial = "";
                cb.heard(got.isEmpty() ? null : got);
            }
            h.postDelayed(this, 200);
        }
    };

    private void listen() {
        if (isFinishing() || phase == Phase.RUN || phase == Phase.END) return;
        if (awaitingFinal) return; // الضغطة الثانية وقفت الميكروفون: ما نرجعوش نفتحوه
        if (fakeMic) {
            h.postDelayed(() -> {
                if (isFinishing() || phase == Phase.RUN || phase == Phase.END) return;
                String s = fakeHeard.poll();
                if (s == null) { listen(); return; }
                lastVoice = SystemClock.uptimeMillis();
                if (once) { if (onceCb != null) { OnceAnswer cb = onceCb; onceCb = null; cb.heard(s); } }
                else { heard.append(heard.length() > 0 ? " " : "").append(s); show(heard.toString()); tr("سمعت: «" + s + "»"); textChanged(true); }
            }, 250);
            return;
        }
        if (inside) { listenInside(); return; }
        if (noEngine) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { end(false, "ما فيش خدمة تعرّف على الكلام في الجهاز"); return; }
        if (sr == null) {
            String key = engines.isEmpty() ? "system" : engines.get(Math.min(engineIdx, engines.size() - 1));
            try {
                if ("ondevice".equals(key)) sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
                else if ("system".equals(key)) sr = SpeechRecognizer.createSpeechRecognizer(this);
                else sr = SpeechRecognizer.createSpeechRecognizer(this, android.content.ComponentName.unflattenFromString(key));
            } catch (RuntimeException e) {
                tr("ما قدرتش نشغل المحرك " + Ears.keyName(this, key));
                if (!nextEngine("ما اشتغلش")) return;
                listen();
                return;
            }
            sr.setRecognitionListener(listener);
            tr("محرك التعرّف: " + Ears.keyName(this, key) + " (" + (engineIdx + 1) + " من " + engines.size() + ")");
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Ears.langs(this)[Math.min(langIdx, Ears.langs(this).length - 1)])
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Ears.langs(this)[Math.min(langIdx, Ears.langs(this).length - 1)])
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900);
        if (Prefs.on(this, Prefs.OFFLINE) && engines.size() > 0 && "ondevice".equals(engines.get(Math.min(engineIdx, engines.size() - 1))))
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        try { sr.startListening(i); } catch (RuntimeException e) { h.postDelayed(this::listen, 400); }
    }

    private void stopMic() {
        if (mic != null) mic.stop();
        if (sr != null) {
            try { sr.cancel(); } catch (RuntimeException ignored) { }
        }
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle p) { if (trail.indexOf("الميكروفون جاهز") < 0) tr("الميكروفون جاهز"); }
        @Override public void onBeginningOfSpeech() { lastVoice = SystemClock.uptimeMillis(); }
        @Override public void onRmsChanged(float rms) {
            if (rms > maxRms) maxRms = rms;
            orb.setLevel((rms + 2f) / 12f);
            if (rms > 4f) lastVoice = SystemClock.uptimeMillis();
        }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }

        @Override public void onError(int error) {
            if (isFinishing() || phase == Phase.RUN || phase == Phase.END) return;
            errorCount++;
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) && !bestPartial.isEmpty()) {
                // المحرك طلّع كلام وانت تحكي وبعدين قال «ما تطابقش»: نعتمد الكلام اللي طلّعه
                String got = bestPartial;
                bestPartial = ""; partial = "";
                tr("المحرك قال «" + errName(error) + "» بعد ما طلّع كلام — نعتمد: «" + got + "»");
                if (once) { if (onceCb != null) { OnceAnswer cb = onceCb; onceCb = null; cb.heard(got); } return; }
                heard.append(heard.length() > 0 ? " " : "").append(got);
                lastVoice = SystemClock.uptimeMillis();
                show(heard.toString());
                textChanged(true);
                if (awaitingFinal) { finishAwait(); return; }
                if (phase == Phase.LISTEN) h.postDelayed(Tap.this::listen, 60);
                return;
            }
            if (awaitingFinal) { tr("المحرك قفل الجملة (" + errName(error) + ")"); finishAwait(); return; }
            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) tr("خطأ التعرّف " + error + " (" + errName(error) + ")");
            else {
                quietErrors++;
                if (quietErrors <= 3 || quietErrors % 5 == 0)
                    tr("ما طلعش كلام (" + errName(error) + ") · أعلى صوت " + Math.round(maxRms) + " · لغة " + Ears.langs(Tap.this)[Math.min(langIdx, Ears.langs(Tap.this).length - 1)]);
                // فيه صوت وما فهمش: نجربوا لغة عربية ثانية
                if (quietErrors % 2 == 0 && maxRms > 4f && langIdx < Ears.langs(Tap.this).length - 1 && heard.length() == 0) {
                    langIdx++;
                    tr("نجرب لغة " + Ears.langs(Tap.this)[langIdx]);
                }
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { end(false, "ناقص إذن الميكروفون"); return; }
            String switchWhy = null;
            if (error == 12 || error == 13) {
                switchWhy = "اللغة مش متوفرة فيه";
                if (Build.VERSION.SDK_INT >= 33 && sr != null) {
                    // نطلبوا تنزيل حزمة العربي للمرة الجاية
                    try { sr.triggerModelDownload(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, Prefs.lang(Tap.this))); } catch (RuntimeException ignored) { }
                }
            } else if (error == 11) switchWhy = "انقطع";
            else if (error == SpeechRecognizer.ERROR_CLIENT && ++clientErrors >= 3) switchWhy = "علق";
            else if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && errorCount > 8) switchWhy = "مشغول";
            else if ((error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || error == SpeechRecognizer.ERROR_SERVER)
                    && heard.length() == 0) switchWhy = "يحتاج نت";
            else if (error == SpeechRecognizer.ERROR_AUDIO && errorCount >= 3) switchWhy = "الميكروفون ما اشتغلش معاه";
            else if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    && quietErrors >= 6 && maxRms > 6f && !anyPartial && heard.length() == 0) switchWhy = "يسمع صوت وما يطلّع كلام";
            if (switchWhy != null) {
                if (!nextEngine(switchWhy)) return;
                h.postDelayed(Tap.this::listen, 120);
                return;
            }
            if (error == SpeechRecognizer.ERROR_CLIENT) {
                try { sr.destroy(); } catch (RuntimeException ignored) { }
                sr = null;
            }
            h.postDelayed(Tap.this::listen, error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 350 : 80);
        }

        @Override public void onResults(Bundle r) {
            List<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String s = l != null && !l.isEmpty() && l.get(0) != null ? l.get(0).trim() : "";
            if (s.isEmpty() && !bestPartial.isEmpty()) {
                tr("النتيجة النهائية فاضية — نعتمد آخر كلام سمعته: «" + bestPartial + "»");
                s = bestPartial;
            }
            partial = "";
            bestPartial = "";
            if (!s.isEmpty()) tr("سمعت: «" + s + "»");
            if (once) {
                if (!s.isEmpty() && onceCb != null) { OnceAnswer cb = onceCb; onceCb = null; cb.heard(s); return; }
                h.postDelayed(Tap.this::listen, 80);
                return;
            }
            if (!s.isEmpty()) {
                heard.append(heard.length() > 0 ? " " : "").append(s);
                lastVoice = SystemClock.uptimeMillis();
                show(heard.toString());
                textChanged(true);
            }
            if (awaitingFinal) { tr("المحرك رجّع الجملة كاملة"); finishAwait(); return; }
            if (phase == Phase.LISTEN) h.postDelayed(Tap.this::listen, 60);
        }

        @Override public void onPartialResults(Bundle r) {
            List<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String p = l != null && !l.isEmpty() && l.get(0) != null ? l.get(0).trim() : "";
            if (p.isEmpty()) return; // جزء فاضي ما يمسحش اللي قبله
            anyPartial = true;
            partial = p;
            bestPartial = p;
            if (partial.length() >= lastPartialLogged.length() + 6 || (lastPartialLogged.isEmpty() && !partial.isEmpty())) {
                lastPartialLogged = partial;
                tr("جزء: «" + partial + "»");
            }
            if (!partial.isEmpty()) {
                lastVoice = SystemClock.uptimeMillis();
                show((heard + " " + partial).trim());
                textChanged(false);
            }
        }

        @Override public void onEvent(int t, Bundle p) { }
    };


    // ------------------------------------------------ المحرك الداخلي (Whisper داخل التطبيق)

    /** المحرك الداخلي شغال في الضغطة هذي (اختيار الإعدادات، والافتراضي). */
    private boolean inside;
    private Mic mic;
    /** المحرك الداخلي يفهم في الكلام توا (ثانية أو ثنتين). */
    private volatile boolean thinking;
    private long thinkingAt;
    static final String SLOW_MSG = "ما لحقتش نفهم الكلام في وقته — عاود";

    private void listenInside() {
        if (mic == null) mic = new Mic();
        final boolean answer = once;
        if (trail.indexOf("الميكروفون جاهز") < 0 || answer) tr(answer ? "نسمع الجواب" : "الميكروفون جاهز (تسجيل مباشر)");
        boolean ok = mic.start(new Mic.Events() {
            @Override public void level(float v, boolean voice) {
                h.post(() -> {
                    if (orb != null && (phase == Phase.LISTEN || phase == Phase.ASK || phase == Phase.CONFIRM) && !thinking) orb.setLevel(v);
                    if (voice) lastVoice = SystemClock.uptimeMillis();
                });
            }
            @Override public void endOfSpeech() {
                h.post(() -> {
                    if (once && onceCb != null) finishOnceInside("تكلمت وسكتّ");
                    else if (!once && phase == Phase.LISTEN && !micTest) { tr("خلصت كلامك (سكوت " + Prefs.autoRunMs(Tap.this) + "ms) — ننفّذ بدون ضغطة"); insideSecondTap(); }
                });
            }
        }, answer || (Prefs.on(this, Prefs.AUTO_RUN) && !micTest), answer ? 900 : Prefs.autoRunMs(this));
        if (!ok) end(false, "الميكروفون ما اشتغلش" + (mic.error != null ? " (" + mic.error + ")" : ""));
    }

    /** الضغطة الثانية: نوقفوا التسجيل، والمحرك الداخلي يفهم الكلام كامل، وبعدين ننفّذوا. */
    private void insideSecondTap() {
        if (thinking || awaitingFinal) return;
        if (mic == null) { finishAwait(); return; }
        mic.stop();
        final float[] pcm = mic.take();
        maxRms = mic.peak * 100f;
        tr("الضغطة الثانية · تسجيل " + (pcm.length / 16) + "ms · أعلى مستوى " + Math.round(mic.peak * 1000) / 10f + "%" + (mic.spoke() ? " · فيه كلام" : " · ما فيش كلام"));
        if (!mic.spoke()) { finishAwait(); return; } // ضغطتين بدون كلام = الإعدادات (أو نتيجة تجربة الميكروفون)
        thinking = true; thinkingAt = SystemClock.uptimeMillis();
        orb.setState(Orb.State.RUN);
        show("لحظة… نفهم في كلامك");
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String s;
            try { s = Asr.hear(app, pcm, pcm.length, Asr.promptFor(app)); } catch (Throwable t) { Asr.lastError = String.valueOf(t); s = null; }
            final String got = s;
            h.post(() -> {
                thinking = false;
                if (isFinishing() || phase != Phase.LISTEN) return;
                if (got == null && Asr.timedOut) { tr("المحرك: " + Asr.lastError); end(false, SLOW_MSG); return; }
                if (got == null) { end(false, "المحرك الداخلي ما اشتغلش: " + Asr.lastError); return; }
                tr("المحرك الداخلي سمع: «" + got + "» (" + Asr.lastMs + "ms" + (Asr.loadMs > 0 ? " · تحميل " + Asr.loadMs + "ms" : "") + " · " + Asr.lastTiming + ")");
                // تصليح إملاء المحرك قبل الفهم («التصل» ← «اتصل»، «افتحوا تساب» ← «افتح واتساب»)
                String fixed = got.isEmpty() ? got : Heal.fix(got, People.matcher(Tap.this));
                if (!fixed.equals(got)) tr("بعد التصليح: «" + fixed + "»");
                heard.setLength(0); heard.append(fixed); partial = ""; bestPartial = "";
                if (got.isEmpty()) {
                    if (micTest) { finishAwait(); return; }
                    cancel("ما فهمتش الكلام — عاود");
                    return;
                }
                show(fixed);
                finishAwait();
            });
        }, "asr").start();
    }

    /** نهاية جواب (تأكيد أو سؤال): المحرك الداخلي يفهمه ويرجّعه. */
    private void finishOnceInside(String why) {
        if (mic == null || onceCb == null || thinking) return;
        final OnceAnswer cb = onceCb; onceCb = null;
        mic.stop();
        final float[] pcm = mic.take();
        tr("نهاية الجواب: " + why + (mic.spoke() ? "" : " · ما فيش كلام"));
        if (!mic.spoke()) { cb.heard(null); return; }
        thinking = true; thinkingAt = SystemClock.uptimeMillis();
        final Phase ph = phase;
        final String prompt = ph == Phase.CONFIRM ? Asr.PROMPT_ANSWER : "";
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String s;
            try { s = Asr.hear(app, pcm, pcm.length, prompt, Asr.ANSWER_LIMIT_MS); } catch (Throwable t) { Asr.lastError = String.valueOf(t); s = null; }
            final String got = s;
            h.post(() -> {
                thinking = false;
                if (isFinishing() || phase != ph) return;
                tr("الجواب: «" + (got == null ? "خطأ " + Asr.lastError : got) + "» (" + Asr.lastMs + "ms)");
                String ans = got;
                if (ph == Phase.CONFIRM && ans != null && !ans.isEmpty() && Cmd.answer(ans) == Cmd.Answer.UNCLEAR) {
                    // كلمة قصيرة طلعت ناقصة من المحرك («ل.»، «بح»): نصلحوها لـ«لا»/«ارسل» لو واضحة
                    Cmd.Answer fa = Heal.answer(ans);
                    if (fa == Cmd.Answer.YES) ans = "ارسل"; else if (fa == Cmd.Answer.NO) ans = "لا";
                    if (!ans.equals(got)) tr("فهمت الجواب: " + fa);
                }
                cb.heard(ans == null || ans.isEmpty() ? null : ans);
            });
        }, "asr-answer").start();
    }

    /** ننتقلوا للمحرك اللي بعده. false لو خلصوا كلهم (وينتهي الأمر برسالة واضحة). */
    private boolean nextEngine(String why) {
        String cur = engines.isEmpty() ? "system" : engines.get(Math.min(engineIdx, engines.size() - 1));
        if (sr != null) { try { sr.destroy(); } catch (RuntimeException ignored) { } sr = null; }
        if (engineIdx + 1 >= engines.size()) {
            tr("المحرك " + Ears.keyName(this, cur) + ": " + why + " — وما فيش محرك ثاني");
            if (heard.length() == 0) end(false, "محركات التعرّف في الجهاز ما قدرتش تفهم الكلام (" + why + "). جرّب «نافذة قوقل» من الإعدادات");
            return false;
        }
        engineIdx++;
        langIdx = 0; quietErrors = 0; errorCount = 0; clientErrors = 0;
        tr("المحرك " + Ears.keyName(this, cur) + ": " + why + " — نبدّل لـ " + Ears.keyName(this, engines.get(engineIdx)));
        return true;
    }

    static String errName(int e) {
        switch (e) {
            case SpeechRecognizer.ERROR_NO_MATCH: return "ما تطابقش";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "ما فيش كلام";
            case SpeechRecognizer.ERROR_NETWORK: return "نت";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "النت بطيء";
            case SpeechRecognizer.ERROR_AUDIO: return "الميكروفون";
            case SpeechRecognizer.ERROR_SERVER: return "السيرفر";
            case SpeechRecognizer.ERROR_CLIENT: return "المحرك";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "المحرك مشغول";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "إذن";
            case 12: return "اللغة مش مدعومة";
            case 13: return "اللغة مش متوفرة";
            case 11: return "انقطع المحرك";
            default: return String.valueOf(e);
        }
    }

    /** يسأل بالصوت ويستنى جواب واحد. */
    private long askedAt;

    private void ask(String question, Orb.State look, Phase ph, int waitSec, OnceAnswer cb) {
        phase = ph;
        askedAt = SystemClock.uptimeMillis();
        orb.setState(look);
        stopMic();
        show(question);
        partial = ""; bestPartial = "";
        tr("سؤال: " + question);
        Speaker.say(this, question, () -> {
            if (isFinishing() || phase != ph) return;
            if (googleMode() && !googleBroken) {
                // في طريقة «نافذة قوقل» الجواب كمان بنافذة قوقل (نفس الطريقة اللي اشتغلت عندك)
                answerCb = cb;
                answerPhase = ph;
                openGoogle(79, question);
                return;
            }
            once = true;
            partial = "";
            onceCb = cb;
            onceDeadline = SystemClock.uptimeMillis() + waitSec * 1000L;
            listen();
        });
    }

    // ------------------------------------------------ الفهم والتنفيذ

    private void process(String said) {
        lastResult = null;
        tr("الكلام كامل: «" + said + "»");
        List<Cmd> cmds = Cmd.parse(said, People.matcher(this), System.currentTimeMillis());
        for (Cmd c : cmds) tr("فهمت: " + c.describe() + " [" + c.type + (c.who != null ? " · " + (Cmd.LAST.equals(c.who) ? "الأخير" : c.who) : "") + "]");
        queue.clear();
        for (Cmd c : cmds) if (c.type != Cmd.Type.UNKNOWN) queue.add(c);
        if (queue.isEmpty()) { end(false, "ما فهمتش: «" + said + "»"); return; }
        batch = queue.size() > 1;
        if (batch) {
            // المكالمة تاخذ الشاشة: نخلوها آخر شي (بنفس ترتيبها بين المكالمات)
            List<Cmd> calls = new ArrayList<>();
            for (java.util.Iterator<Cmd> it = queue.iterator(); it.hasNext(); ) {
                Cmd c = it.next();
                if (c.type == Cmd.Type.CALL || c.type == Cmd.Type.CALL_BACK) { calls.add(c); it.remove(); }
            }
            queue.addAll(calls);
            jobs.clear();
            tr("مهام كثيرة: " + queue.size());
        }
        qi = 0;
        next();
    }

    private void next() {
        if (batch) { prepareNext(); return; }
        if (qi >= queue.size()) { end(!anyFail, String.join("\n", results)); return; }
        Cmd c = queue.get(qi);
        String miss = c.missing();
        if (miss != null) { askMissing(c, miss); return; }
        job = Runner.prepare(this, c);
        afterPrepare();
    }

    // ------------------------------------------------ يتعلم من تصليحك

    private static String missWho;
    private static Cmd.Type missType;
    private static long missAt;

    /** ما لقيناش الاسم (ولا قلت «لا» لاسم مش أكيد): نتذكروه دقيقتين. */
    private void noteMiss(Runner.Job j) {
        if (j.cmd == null || !(j.cmd.type == Cmd.Type.CALL || j.cmd.type == Cmd.Type.SEND)) return;
        String w = j.cmd.whoFull != null ? j.cmd.whoFull : j.cmd.who;
        if (w == null || Cmd.LAST.equals(w)) return;
        missWho = w; missType = j.cmd.type; missAt = SystemClock.uptimeMillis();
        tr("نتذكروا «" + w + "» لو صلحته");
    }

    /** نجح أمر لنفس النوع بعد ما فشل الاسم: الكلمة اللي قلتها أول مرة = هذا الشخص. */
    private void learnAfter(Runner.Job j) {
        if (missWho == null || j == null || j.person == null || j.cmd == null || j.cmd.type != missType) return;
        if (SystemClock.uptimeMillis() - missAt > 120_000) { missWho = null; return; }
        if (Prefs.learnNick(this, missWho, j.person.name)) tr("تعلمت: «" + missWho + "» = " + j.person.name);
        missWho = null;
    }

    // ------------------------------------------------ مهام كثيرة في جملة وحدة

    private boolean batch;
    private final List<Runner.Job> jobs = new ArrayList<>();
    private int bi, batchOk;

    /** نجهزوا المهام كلها قبل التنفيذ (ونسألوا على الناقص)، ونوريوك القائمة. */
    private void prepareNext() {
        if (qi >= queue.size()) { batchReady(); return; }
        Cmd c = queue.get(qi);
        String miss = c.missing();
        if (miss != null) { askMissing(c, miss); return; }
        Runner.Job j = Runner.prepare(this, c);
        tr((qi + 1) + ") " + (j.error != null ? "تعذّر: " + j.error : "جاهز: " + j.summary
                + (j.person != null ? " · " + j.person.name + " " + j.person.number : "")));
        if (j.error != null) { noteMiss(j); results.add("✗ " + j.error); anyFail = true; }
        else jobs.add(j);
        qi++;
        prepareNext();
    }

    static String batchList(List<Runner.Job> js) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < js.size(); i++) b.append(i == 0 ? "" : "\n").append(i + 1).append(". ").append(js.get(i).summary);
        return b.toString();
    }

    private void batchReady() {
        if (jobs.isEmpty()) { end(false, String.join("\n", results)); return; }
        boolean need = false;
        for (Runner.Job j : jobs) if (Runner.needsConfirm(this, j)) need = true;
        String head = "فهمت " + jobs.size() + (jobs.size() <= 10 ? " مهام" : " مهمة");
        show(head + ":\n" + batchList(jobs));
        tr(head + (need ? " — نسألوا مرة وحدة" : " — ننفذ على طول"));
        if (!need) { runBatch(); return; }
        confirmTries = 0;
        confirmBatch(head);
    }

    private void confirmBatch(String head) {
        String q = (confirmTries > 0 ? "ما فهمتش. " : "") + head + ". ننفذهم ولا لا؟";
        ask(q, Orb.State.ASK, Phase.CONFIRM, Prefs.confirmWait(this) + 2, s -> {
            show(head + ":\n" + batchList(jobs));
            tr("جواب التأكيد: " + (s == null ? "ما فيش" : "«" + s + "» → " + Cmd.answer(s)));
            Cmd.Answer a = s == null ? Cmd.Answer.UNCLEAR : Cmd.answer(s);
            if (a == Cmd.Answer.YES) { runBatch(); return; }
            if (a == Cmd.Answer.NO) { cancel("ما نفذتش ولا مهمة"); return; }
            if (confirmTries++ < 1) { confirmBatch(head); return; }
            cancel(s == null ? "ما نفذتش — ما جاوبتش" : "ما نفذتش — ما فهمتش الجواب");
        });
    }

    private void runBatch() {
        phase = Phase.RUN;
        once = false;
        onceCb = null;
        stopMic();
        orb.setState(Orb.State.RUN);
        Speaker.chime(this, Speaker.EXECUTE);
        bi = 0; batchOk = 0;
        runOne();
    }

    private void runOne() {
        if (bi >= jobs.size()) {
            String head = batchOk == jobs.size() && !anyFail ? "تمت " + jobs.size() + " مهام" : "نفذت " + batchOk + " من " + (queue.size());
            results.add(0, head);
            end(!anyFail, String.join("\n", results));
            return;
        }
        job = jobs.get(bi);
        show((bi + 1) + " من " + jobs.size() + ": " + job.summary);
        tr("تنفيذ " + (bi + 1) + ": " + job.summary);
        Runner.run(this, job, s -> { tr(s); show((bi + 1) + " من " + jobs.size() + ": " + s); }, (ok, why) -> {
            tr((ok ? "نجح: " : "فشل: ") + why);
            results.add((ok ? "✓ " : "✗ ") + (why != null ? why : job.summary));
            if (ok) { batchOk++; learnAfter(job); } else anyFail = true;
            bi++;
            // بعد الواتساب/الإعدادات نعطيو الشاشة لحظة ترجع
            h.postDelayed(this::runOne, bi < jobs.size() ? 1200 : 0);
        });
    }

    private void askMissing(Cmd c, String miss) {
        String q;
        switch (miss) {
            case "who": q = c.type == Cmd.Type.CALL ? "بمين نتصل؟" : "لمين نبعت؟"; break;
            case "text": q = c.type == Cmd.Type.REMIND ? "بشن نذكرك؟" : "شن نقوله؟"; break;
            case "at": q = "إمتى؟"; break;
            case "app": q = "شن نفتح؟"; break;
            default: q = "كمّل كلامك";
        }
        ask(q, Orb.State.ASK, Phase.ASK, 12, s -> {
            if (s == null) { cancel("ألغيت لأنك ما جاوبتش"); return; }
            switch (miss) {
                case "who": c.who = s; break;
                case "text": c.text = Cmd.tidyMessage(s); break;
                case "at": {
                    java.util.Calendar t = When.parse(Cmd.words(Cmd.norm("الساعه " + s)), System.currentTimeMillis(), c.type == Cmd.Type.ALARM);
                    if (t == null) t = When.parse(Cmd.words(Cmd.norm(s)), System.currentTimeMillis(), c.type == Cmd.Type.ALARM);
                    if (t == null) { end(false, "ما فهمتش الوقت: «" + s + "»"); return; }
                    c.at = t.getTimeInMillis();
                    break;
                }
                case "app": c.app = s; break;
                default:
            }
            next();
        });
    }

    private void afterPrepare() {
        tr(job.error != null ? "تعذّر التجهيز: " + job.error : "جاهز: " + job.summary
                + (job.person != null ? " · " + job.person.name + " " + job.person.number : "") + (job.sub > 0 ? " · خط " + job.sub : ""));
        if (job.error != null) { noteMiss(job); results.add(job.error); anyFail = true; end(false, String.join("\n", results)); return; }
        if (Runner.needsConfirm(this, job)) { confirmTries = 0; confirm(); }
        else execute();
    }

    private void confirm() {
        boolean call = job.cmd.type == Cmd.Type.CALL;
        String q = call ? "تقصد " + job.person.name + "؟ نتصل ولا لا؟"
                : (Prefs.on(this, Prefs.CONFIRM_READ) ? job.summary + ". " : "") + "نرسل ولا لا؟";
        if (confirmTries > 0) q = "ما فهمتش. " + q;
        ask(q, Orb.State.ASK, Phase.CONFIRM, Prefs.confirmWait(this), s -> {
            show(job.summary);
            tr("جواب التأكيد: " + (s == null ? "ما فيش" : "«" + s + "» → " + Cmd.answer(s)));
            if (s == null) {
                if (confirmTries++ < 1) { confirm(); return; }
                cancel(call ? "ما اتصلتش — ما جاوبتش" : "ما بعتش — ما جاوبتش");
                return;
            }
            switch (Cmd.answer(s)) {
                case YES: execute(); return;
                case NO: if (call && job.person != null && job.person.score < 85) noteMiss(job); cancel(job.cmd.type == Cmd.Type.CALL ? "ما اتصلتش" : "ما بعتش"); return;
                case EDIT: {
                    String t = Cmd.answerText(s);
                    if (t != null) { job.cmd.text = t; job = Runner.prepare(this, job.cmd); }
                    confirmTries = 0; confirm(); return;
                }
                case APPEND: {
                    String t = Cmd.answerText(s);
                    if (t != null) { job.cmd.text = (job.cmd.text == null ? "" : job.cmd.text + " ") + t; job = Runner.prepare(this, job.cmd); }
                    confirmTries = 0; confirm(); return;
                }
                default:
                    if (confirmTries++ < 1) { confirm(); return; }
                    cancel(call ? "ما اتصلتش — ما فهمتش الجواب" : "ما بعتش — ما فهمتش الجواب");
            }
        });
    }

    private void execute() {
        phase = Phase.RUN;
        once = false;
        onceCb = null;
        stopMic();
        orb.setState(Orb.State.RUN);
        Speaker.chime(this, Speaker.EXECUTE);
        show("جاري التنفيذ…");
        tr("تنفيذ…");
        Runner.run(this, job, s -> { tr(s); show(s); }, (ok, why) -> {
            tr((ok ? "نجح: " : "فشل: ") + why);
            if (why != null) results.add(why);
            if (!ok) { anyFail = true; end(false, String.join("\n", results)); return; }
            learnAfter(job);
            qi++;
            next();
        });
    }

    private void cancel(String why) {
        if (phase == Phase.END) return;
        phase = Phase.END;
        stopMic();
        Speaker.stop();
        Speaker.chime(this, Speaker.CANCEL);
        lastOk = false; lastResult = why;
        tr("إلغاء: " + why);
        record(false, why);
        show(why);
        orb.setState(Orb.State.IDLE);
        h.postDelayed(() -> { if (phase == Phase.END) finish(); }, 650);
    }

    private void end(boolean ok, String text) {
        if (phase == Phase.END) return;
        phase = Phase.END;
        stopMic();
        lastOk = ok; lastResult = text;
        tr((ok ? "انتهى بنجاح: " : "انتهى بفشل: ") + text);
        record(ok, text);
        orb.setState(ok ? Orb.State.DONE : Orb.State.FAIL);
        Speaker.chime(this, ok ? Speaker.DONE : Speaker.FAIL);
        show(text);
        if (Acc.me != null) Acc.me.hidePill();
        Notes.done(this, ok, ok ? "تم التنفيذ" : "تعذّر التنفيذ", text == null || text.isEmpty() ? "تم" : text);
        h.postDelayed(() -> { if (phase == Phase.END) finish(); }, batch ? 4000 : ok ? 1100 : 2200);
    }

    private void record(boolean ok, String result) {
        if (logged) return;
        logged = true;
        String said = (heard + " " + partial).trim();
        if (said.isEmpty() && getIntent() != null && getIntent().getStringExtra(EXTRA_TEXT) != null) said = getIntent().getStringExtra(EXTRA_TEXT);
        Memory.log(this, said.isEmpty() ? "(بدون كلام)" : said, result == null ? "" : result, ok, trail.toString());
    }

    @Override public void finish() {
        super.finish();
        noAnimation();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (mic != null) mic.stop();
        if (sr != null) { try { sr.destroy(); } catch (RuntimeException ignored) { } sr = null; }
        if (live == this) live = null;
        super.onDestroy();
    }

    Phase phase() { return phase; }

    Orb orb() { return orb; }

    RecognitionListener listenerForTest() { return listener; }
}
