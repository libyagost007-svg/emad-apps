package ly.emad.sadalab;
import android.app.Activity; import android.content.Intent; import android.os.Bundle;
public class Main extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        startForegroundService(new Intent(this, ProbeFgs.class));
        Probe.log("main started fgs");
        finish();
    }
}
