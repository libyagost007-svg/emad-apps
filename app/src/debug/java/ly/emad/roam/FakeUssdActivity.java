package ly.emad.roam;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * نافذة مقلّدة زي نافذة قوائم الشركة (USSD) في سامسونج: نص القائمة، خانة رد، «إرسال» و«إلغاء»؛
 * ورسالة أخيرة بزر «موافق». للاختبارات بس، وما تدخلش في ملف التثبيت.
 * الردود من tree: المفتاح الكود الأصلي وبعده الخيارات اللي انكتبت ("*121#|1").
 */
public class FakeUssdActivity extends Activity {
    public static final Map<String, String> tree = new ConcurrentHashMap<>();
    public static final List<String> visited = Collections.synchronizedList(new ArrayList<>());
    /** المرة الثانية لنفس المسار (الشركة غيّرت القائمة). */
    public static final Map<String, String> second = new ConcurrentHashMap<>();
    /** لو المسار مش في tree: الرد من هنا (الاختبار يحوّل "*121#|1" لرد *121*1#). null = رسالة خطأ زي سامسونج. */
    public static volatile java.util.function.Function<String, String> resolver;
    /** نافذة «جارٍ تشغيل رمز USSD…» بزر إلغاء قبل الرد، زي سامسونج. */
    public static volatile boolean progressFirst;
    public static volatile int progressCancelled;

    /** نافذة رد الكود هذا ما تتسكّرش إلا بعد stickyMs من ظهورها، مهما انضغط فيها (زي ضغطة ما وصلتش). */
    public static volatile String stickyCode;
    public static volatile long stickyMs;
    private long shownAt;

    private void close() {
        if (stickyCode != null && path.startsWith(stickyCode) && android.os.SystemClock.elapsedRealtime() - shownAt < stickyMs) return;
        finish();
    }

    private String path;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        path = getIntent().getStringExtra("code");
        if (progressFirst) {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(48, 96, 48, 48);
            root.setBackgroundColor(Color.WHITE);
            root.setContentDescription("fake_ussd");
            root.addView(new android.widget.ProgressBar(this));
            TextView t = new TextView(this);
            t.setText("جارٍ تشغيل رمز USSD...");
            t.setTextColor(Color.BLACK);
            root.addView(t);
            Button cancel = new Button(this);
            cancel.setText("إلغاء");
            cancel.setOnClickListener(v -> { progressCancelled++; finish(); });
            root.addView(cancel);
            setContentView(root);
            root.postDelayed(() -> { if (!isFinishing()) show(); }, 1500);
            return;
        }
        show();
    }

    private static boolean isMenu(String t) {
        int n = 0;
        for (String l : t.split("\n")) if (l.trim().matches("^\\d{1,2}\\s*[.\\-):].*")) n++;
        return n >= 2;
    }

    private void show() {
        shownAt = android.os.SystemClock.elapsedRealtime();
        boolean again = visited.contains(path);
        visited.add(path);
        String t = again && second.containsKey(path) ? second.get(path) : tree.get(path);
        java.util.function.Function<String, String> r = resolver;
        if (t == null && r != null) t = r.apply(path);
        if (t == null) t = "خطأ في الاتصال أو رمز MMI غير صالح.";
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 96, 48, 48);
        root.setBackgroundColor(Color.WHITE);
        root.setContentDescription("fake_ussd");
        TextView msg = new TextView(this);
        msg.setText(t);
        msg.setTextColor(Color.BLACK);
        msg.setTextSize(18);
        root.addView(msg);
        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.END);
        if (isMenu(t)) {
            EditText in = new EditText(this);
            in.setHint("رد");
            root.addView(in);
            Button cancel = new Button(this);
            cancel.setText("إلغاء");
            cancel.setOnClickListener(v -> close());
            Button send = new Button(this);
            send.setText("إرسال");
            send.setOnClickListener(v -> {
                path = path + "|" + in.getText().toString().trim();
                show();
            });
            btns.addView(cancel);
            btns.addView(send);
        } else {
            Button ok = new Button(this);
            ok.setText("موافق");
            ok.setOnClickListener(v -> close());
            btns.addView(ok);
        }
        root.addView(btns);
        setContentView(root);
    }
}
