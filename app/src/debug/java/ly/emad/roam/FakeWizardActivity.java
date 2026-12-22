package ly.emad.roam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** مثل صفحات سامسونج بعد تفعيل خط: «تعديل أسماء SIM ورموزها» ثم «بطاقات SIM المفضلة». */
public class FakeWizardActivity extends Activity {
    public static volatile int completed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int page = getIntent().getIntExtra("page", 1);
        String name = getIntent().getStringExtra("n");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 120, 40, 40);
        TextView t = new TextView(this);
        t.setTextSize(22);
        t.setText(page == 1 ? "تعديل أسماء SIM ورموزها" : "بطاقات SIM المفضلة");
        col.addView(t);
        TextView n = new TextView(this); n.setText(name); n.setTextSize(18); col.addView(n);
        TextView o = new TextView(this); o.setText("MADAR"); col.addView(o);
        Button next = new Button(this);
        next.setAllCaps(false);
        next.setText(page == 1 ? "التالي" : "تم");
        next.setOnClickListener(v -> {
            if (page == 1) startActivity(new Intent(this, FakeWizardActivity.class).putExtra("page", 2).putExtra("n", name));
            else completed++;
            finish();
        });
        col.addView(next);
        setContentView(col);
    }
}
