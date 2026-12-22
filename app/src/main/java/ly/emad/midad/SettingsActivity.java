package ly.emad.midad;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Old v1 entry point, kept only so older callers compile: forwards to the new app (ly.emad.midad.app.MainActivity).
 *  The integrator may delete this file once nothing references it. Owner: app. */
public class SettingsActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = new Intent(this, ly.emad.midad.app.MainActivity.class);
        String s = getIntent().getStringExtra("screen");
        if ("shortcuts".equals(s)) i.putExtra("page", "shortcuts");
        else if ("words".equals(s)) i.putExtra("page", "dictionary");
        else if ("clips".equals(s)) i.putExtra("page", "clipboard");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        finish();
    }
}
