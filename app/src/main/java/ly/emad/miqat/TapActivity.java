package ly.emad.miqat;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.widget.Toast;

/**
 * وسيط شفاف يُفتح عند لمس الساعة: يجرّب فتح المنبّه بعدة طرق حتى تنجح إحداها
 * (طريقة النظام، ثم تطبيق ساعة سامسونج أو جوجل)، ثم يختفي فورًا.
 */
public class TapActivity extends Activity {
    static final String MODE = "mode";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int mode = getIntent().getIntExtra(MODE, Cfg.TAP_ALARM);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        boolean ok;
        if (mode == Cfg.TAP_SETTINGS && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            ok = start(new Intent(this, ConfigActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        } else if (mode == Cfg.TAP_CLOCK) {
            ok = openClockApp() || openAlarms();
        } else {
            ok = openAlarms() || openClockApp();
        }
        if (!ok) Toast.makeText(this, "لم أجد تطبيق منبّه في هذا الهاتف", Toast.LENGTH_LONG).show();
        finish();
        overridePendingTransition(0, 0);
    }

    private boolean openAlarms() {
        if (start(new Intent(AlarmClock.ACTION_SHOW_ALARMS))) return true;
        // سامسونج: فتح تطبيق الساعة على تبويب المنبّه
        String pkg = Tap.clockPackage(this);
        if (pkg != null) {
            Intent i = new Intent(AlarmClock.ACTION_SHOW_ALARMS).setPackage(pkg);
            if (start(i)) return true;
        }
        return false;
    }

    private boolean openClockApp() {
        PackageManager pm = getPackageManager();
        String pkg = Tap.clockPackage(this);
        if (pkg != null) {
            Intent l = pm.getLaunchIntentForPackage(pkg);
            if (l != null && start(l)) return true;
        }
        for (String p : Tap.CLOCK_APPS) {
            Intent l = pm.getLaunchIntentForPackage(p);
            if (l != null && start(l)) return true;
        }
        return false;
    }

    private boolean start(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
