package ly.emad.amr;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/** نسخة الاختبار فقط: شاشة رئيسية فيها أيقونة اسمها «أمر» (صورة فوق واسم تحت)، بدون مكان الأيقونة في الضغطة. */
public class FakeHome extends Activity {
    static volatile TextView icon;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        FrameLayout f = new FrameLayout(this);
        TextView t = new TextView(this);
        t.setText("أمر");
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setTextColor(0xFFFFFFFF);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFD9B66E);
        g.setCornerRadius(16 * d);
        g.setSize((int) (56 * d), (int) (56 * d));
        t.setCompoundDrawablesWithIntrinsicBounds(null, g, null, null);
        t.setCompoundDrawablePadding((int) (4 * d));
        t.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (6 * d));
        t.setClickable(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (84 * d), -2, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = (int) (60 * d);
        lp.topMargin = (int) (260 * d);
        f.addView(t, lp);
        setContentView(f);
        icon = t;
    }
}
