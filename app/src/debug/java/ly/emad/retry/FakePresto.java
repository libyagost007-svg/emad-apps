package ly.emad.retry;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * شاشة اختبار تحاكي بريستو: رسالة انشغال وزر إعادة المحاولة، وبعد عدد من الضغطات «تم قبول الطلب».
 * banner=true: الرسالة تبقى ظاهرة بعد كل ضغطة لكن يتغيّر سطر تحتها (مثل شريط ثابت بعدّاد).
 */
public class FakePresto extends Activity {
    static volatile int clicks, acceptAfter = 3;
    static volatile boolean banner;
    /** زمن رد الخادم بعد كل ضغطة: تختفي الرسالة (أو يُعطَّل الزر إن كان disable) حتى يصل. during: ضغطات وصلت أثناء انتظار الرد. */
    static volatile int replyMs, during, rows;
    static volatile boolean disable;
    static final java.util.List<Long> times = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private static volatile long until;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    static volatile String busyText = "السائقين مشغولين حاليًا", buttonText = "إعادة المحاولة";
    static volatile FakePresto live;

    static void reset() { clicks = 0; acceptAfter = 3; banner = false; replyMs = 0; during = 0; rows = 0; disable = false; until = 0; times.clear(); busyText = "السائقين مشغولين حاليًا"; buttonText = "إعادة المحاولة"; }

    static ComponentName comp(Context c) { return new ComponentName(c, FakePresto.class); }

    /** نفس نية المشغّل حتى يرجع مُعاوِد نفس المهمة لقدّام بدل نسخة جديدة. */
    static Intent launch(Context c) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(comp(c))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    private TextView msg, done, counter;
    private Button retry;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 120, 40, 40);
        TextView title = new TextView(this);
        title.setText("طلبك من المطعم");
        msg = new TextView(this);
        msg.setText(busyText);
        retry = new Button(this);
        retry.setText(buttonText);
        counter = new TextView(this);
        done = new TextView(this);
        done.setText("تم قبول الطلب");
        TextView foot = new TextView(this);
        foot.setText("سلة المشتريات");
        retry.setOnClickListener(v -> {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now < until) during++;
            clicks++;
            times.add(now);
            until = now + replyMs;
            if (replyMs > 0) h.postDelayed(this::show, replyMs);
            show();
            int d = getDisplay() == null ? -1 : getDisplay().getDisplayId();
            android.util.Log.i("FakePresto", "clicks=" + clicks + " display=" + d + " t=" + now);
        });
        l.addView(title); l.addView(msg); l.addView(retry); l.addView(counter); l.addView(done); l.addView(foot);
        if (getIntent() != null && getIntent().hasExtra("rows")) rows = getIntent().getIntExtra("rows", 0);
        // صفحة مزدحمة كتطبيقات الطلبات: قائمة أصناف طويلة تُقرأ في كل نظرة
        for (int i = 0; i < rows; i++) {
            TextView t = new TextView(this);
            t.setText("صنف رقم " + i + " • السعر " + (i % 40 + 5) + " دينار");
            t.setTextSize(3);
            l.addView(t);
        }
        setContentView(l);
        Intent in = getIntent();
        if (in != null && in.hasExtra("accept")) acceptAfter = in.getIntExtra("accept", 3);
        if (in != null && in.hasExtra("reply")) replyMs = in.getIntExtra("reply", 0);
        if (in != null && in.hasExtra("banner")) banner = true;
        show();
    }

    private void show() {
        boolean wait = replyMs > 0 && android.os.SystemClock.elapsedRealtime() < until - 5, ok = clicks >= acceptAfter && !wait;
        boolean gone = ok || wait && !disable;
        msg.setVisibility(gone ? View.GONE : View.VISIBLE);
        retry.setVisibility(gone ? View.GONE : View.VISIBLE);
        retry.setEnabled(!wait);
        done.setVisibility(ok ? View.VISIBLE : View.GONE);
        counter.setText(banner && clicks > 0 && !ok ? "جاري البحث مرة " + clicks : "");
    }

    @Override protected void onDestroy() { if (live == this) live = null; super.onDestroy(); }
}
