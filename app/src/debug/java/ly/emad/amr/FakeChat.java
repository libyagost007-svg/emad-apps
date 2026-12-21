package ly.emad.amr;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

/** نسخة الاختبار فقط: محادثة شبيهة بواتساب. النص يجي جاهز، وزر الإرسال يفضّي الخانة. */
public class FakeChat extends Activity {
    static volatile String sent;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        EditText entry = new EditText(this);
        entry.setId(R.id.entry);
        entry.setText(getIntent().getStringExtra("text"));
        l.addView(entry, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageButton send = new ImageButton(this);
        send.setId(R.id.send);
        send.setContentDescription("Send");
        send.setImageResource(android.R.drawable.ic_menu_send);
        send.setOnClickListener(v -> { sent = entry.getText().toString(); entry.setText(""); });
        l.addView(send);
        setContentView(l);
    }
}
