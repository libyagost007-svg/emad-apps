package ly.emad.zil;
import static org.junit.Assert.*;
import android.app.*; import android.content.*; import android.os.SystemClock; import android.text.Layout; import android.view.*; import android.widget.TextView;
import androidx.test.core.app.ActivityScenario; import androidx.test.ext.junit.runners.AndroidJUnit4; import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*; import org.junit.runner.RunWith; import java.util.*;
/** العيوب كما هي في 1.1 (إثبات السبب). */
@RunWith(AndroidJUnit4.class)
public class OldFaults {
    static int cut;
    static void look(View v) {
        if (v instanceof TextView && v.getWidth() > 0 && ((TextView) v).getText().length() > 30) { TextView t = (TextView) v; Layout l = t.getLayout();
            WidgetLab.log("1.1 bubble text: " + t.getText().length() + " chars, lines " + l.getLineCount() + ", needs " + l.getHeight() + " px, has " + (t.getHeight() - t.getPaddingTop()) + " px, width " + t.getWidth()); if (t.getHeight() < l.getHeight()) cut++; }
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) look(((ViewGroup) v).getChildAt(i));
    }
    @Test public void oneDotOne() {
        WidgetLab.up(); Ui.init(WidgetLab.ctx); Context c = WidgetLab.ctx; Db db = Db.get(c); long t = (System.currentTimeMillis() / 1000 - 50) * 1000;
        db.ingest("t", "غرفة", true, new ArrayList<>(Arrays.asList(new Db.In("أحمد", "الأولى", t, false), new Db.In("أحمد", "الثانية", t, false), new Db.In("أحمد", "نص مخترع طويل يأخذ أكثر من سطرين في فقاعة ضيقة، حتى نعرف هل تُقص أسطره الأخيرة أم لا", t + 1000, false))));
        WidgetLab.log("1.1 two messages in one second: saved " + (db.messages("t", "غرفة", 9).size() - 1) + " of 2");
        db.ingest("t", "غرفة (رسالتان)", true, new ArrayList<>(Arrays.asList(new Db.In("أحمد", "ثالثة", t, false))));
        try (ActivityScenario<Chat> s = ActivityScenario.launch(new Intent(c, Chat.class).putExtra("pkg", "t").putExtra("conv", "غرفة"))) { SystemClock.sleep(1000); s.onActivity(a -> look(a.list)); }
        WidgetLab.log("1.1 cut bubbles: " + cut);
    }
}
