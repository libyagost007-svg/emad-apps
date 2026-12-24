package ly.emad.subat;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** اختصار الشاشة الرئيسية: «نوّم الآن» ينوّم المختارة (ويقفل الشاشة لو فعّلتها)، «أيقظ الكل» يمسح علامة النوم. */
public class QuickActivity extends Activity {
    static final String FREEZE = "ly.emad.subat.FREEZE", WAKE = "ly.emad.subat.WAKE";
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** آخر نتيجة (للاختبار والتشخيص). */
    static volatile String last = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Context app = getApplicationContext();
        final boolean on = FREEZE.equals(getIntent().getAction());
        new Thread(() -> {
            String msg;
            try {
                if (on && !Engine.ready()) msg = "فعّل «إدارة» في إمكانية الوصول أولًا";
                else {
                    List<String> pkgs = new ArrayList<>();
                    if (on) pkgs.addAll(Engine.selected(app));
                    else for (Engine.App a : Engine.apps(app)) if (a.frozen || a.slept) pkgs.add(a.pkg);
                    boolean lock = on && Engine.flag(app, Engine.LOCK, false);
                    if (pkgs.isEmpty() && !lock) msg = on ? "ما اخترتش تطبيقات بعد" : "ما فيش تطبيق نائم";
                    else msg = Engine.say(Engine.apply(app, pkgs, on, lock, false), on);
                }
            } catch (Throwable e) { msg = "تعذر التنفيذ"; }
            final String m = msg;
            last = m;
            ui.post(() -> { Toast.makeText(app, m, Toast.LENGTH_LONG).show(); finish(); });
        }).start();
    }
}
