package ly.emad.chatstub;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import android.widget.TextView;

/** Says which copy it is, in which profile, and what it was opened with. */
public class Stub extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); say(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); say(i); }
    private void say(Intent i) { String s = getPackageName() + " user=" + Process.myUid() / 100000 + " data=" + i.getDataString(); Log.i("CHATSTUB", s); TextView t = new TextView(this); t.setPadding(40, 260, 40, 40); t.setTextSize(19); t.setText(s); setContentView(t); }
}
