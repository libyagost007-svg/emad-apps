package ly.emad.subat;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** اختصار الشاشة الرئيسية: ينفّذ بلمسة دون أن تظهر واجهة. */
public class QuickActivity extends Activity {
    static final String FREEZE = "ly.emad.subat.FREEZE", WAKE = "ly.emad.subat.WAKE";
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Context app = getApplicationContext();
        final boolean on = FREEZE.equals(getIntent().getAction());
        new Thread(() -> {
            String msg;
            try {
                if (!Shell.ensure(app)) msg = "المحرك غير متصل — افتح سُبات وتأكد من الواي فاي";
                else {
                    List<String> pkgs = new ArrayList<>();
                    if (on) pkgs.addAll(Engine.selected(app));
                    else for (Engine.App a : Engine.apps(app)) if (a.frozen || a.slept) pkgs.add(a.pkg);
                    if (pkgs.isEmpty()) msg = on ? "لم تختر تطبيقات بعد" : "لا يوجد تطبيق نائم";
                    else {
                        int n = Engine.apply(app, pkgs, on);
                        msg = on ? (Engine.freezeMode(app) ? "تم تجميد " : "تم تنويم ") + n + " تطبيق" : "تم إيقاظ " + n + " تطبيق";
                    }
                }
            } catch (Throwable e) { msg = "تعذر التنفيذ"; }
            final String m = msg;
            ui.post(() -> { Toast.makeText(app, m, Toast.LENGTH_SHORT).show(); finish(); });
        }).start();
    }
}
