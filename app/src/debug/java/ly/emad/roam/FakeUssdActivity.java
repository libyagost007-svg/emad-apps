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

    private String path;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        path = getIntent().getStringExtra("code");
        show();
    }

    private static boolean isMenu(String t) {
        int n = 0;
        for (String l : t.split("\n")) if (l.trim().matches("^\\d{1,2}\\s*[.\\-)].*")) n++;
        return n >= 2;
    }

    private void show() {
        visited.add(path);
        String t = tree.get(path);
        if (t == null) t = "خيار غير صحيح";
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
            cancel.setOnClickListener(v -> finish());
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
            ok.setOnClickListener(v -> finish());
            btns.addView(ok);
        }
        root.addView(btns);
        setContentView(root);
    }
}
