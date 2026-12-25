package ly.emad.maddlab;
import android.content.*;
public class Boot extends BroadcastReceiver { @Override public void onReceive(Context c, Intent i) { L.i("BOOT"); try { c.startForegroundService(new Intent(c, Fg.class)); } catch (RuntimeException e) { L.i("BOOT fg failed " + e); } } }
