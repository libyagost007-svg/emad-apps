package ly.emad.subat;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import rikka.shizuku.Shizuku;

/** اختصار الشاشة الرئيسية: ينفّذ بلمسة دون أن تظهر واجهة. */
public class QuickActivity extends Activity {
    static final String FREEZE = "ly.emad.subat.FREEZE", WAKE = "ly.emad.subat.WAKE";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean started;

    private final Shizuku.OnBinderReceivedListener onBinder = () -> ui.post(this::go);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { Shizuku.addBinderReceivedListenerSticky(onBinder); } catch (Throwable ignored) { }
        // إن لم يصل Shizuku خلال ثلاث ثوانٍ نبلغ المستخدم
        ui.postDelayed(() -> { if (!started) { say(this, "Shizuku غير مشغّل — افتحه واضغط «بدء»"); finish(); } }, 3000);
    }

    private void go() {
        if (started) return;
        started = true;
        final Context app = getApplicationContext();
        final boolean on = FREEZE.equals(getIntent().getAction());
        if (!Shell.granted()) { say(app, "افتح سُبات وامنح إذن Shizuku"); finish(); return; }
        new Thread(() -> {
            String msg;
            try {
                List<String> pkgs = new ArrayList<>();
                if (on) pkgs.addAll(Engine.selected(app));
                else for (Engine.App a : Engine.apps(app)) if (a.frozen || a.slept) pkgs.add(a.pkg);
                if (pkgs.isEmpty()) msg = on ? "لم تختر تطبيقات بعد" : "لا يوجد تطبيق نائم";
                else {
                    int n = Engine.apply(app, pkgs, on);
                    msg = on ? (Engine.freezeMode(app) ? "تم تجميد " : "تم تنويم ") + n + " تطبيق" : "تم إيقاظ " + n + " تطبيق";
                }
            } catch (Throwable e) { msg = "تعذر التنفيذ"; }
            final String m = msg;
            ui.post(() -> { say(app, m); finish(); });
        }).start();
    }

    private static void say(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() {
        try { Shizuku.removeBinderReceivedListener(onBinder); } catch (Throwable ignored) { }
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
