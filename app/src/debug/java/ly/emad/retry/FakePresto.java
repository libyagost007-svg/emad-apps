package ly.emad.retry;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** شاشة اختبار: تعرض «السائقين مشغولين» وزر «إعادة المحاولة»، وبعد عدد من الضغطات تعرض «تم قبول الطلب». */
public class FakePresto extends Activity {
    static volatile int clicks;
    static volatile int acceptAfter = 3;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        clicks = 0;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 120, 40, 40);
        TextView title = new TextView(this);
        title.setText("طلبك من المطعم");
        TextView msg = new TextView(this);
        msg.setText("السائقين مشغولين حاليًا");
        Button retry = new Button(this);
        retry.setText("إعادة المحاولة");
        TextView done = new TextView(this);
        done.setText("تم قبول الطلب");
        done.setVisibility(View.GONE);
        TextView foot = new TextView(this);
        foot.setText("سلة المشتريات");
        retry.setOnClickListener(v -> {
            clicks++;
            if (clicks >= acceptAfter) {
                msg.setVisibility(View.GONE);
                retry.setVisibility(View.GONE);
                done.setVisibility(View.VISIBLE);
            }
        });
        l.addView(title); l.addView(msg); l.addView(retry); l.addView(done); l.addView(foot);
        setContentView(l);
    }
}
