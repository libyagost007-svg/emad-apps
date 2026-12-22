package ly.emad.midad.app;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Short animated logo intro on cold start (pref splash_intro, default on). Owner: app. */
final class Splash {
    private Splash() { }

    static void show(Activity a, FrameLayout root) {
        FrameLayout s = new FrameLayout(a);
        s.setBackgroundColor(Ui.BG);
        s.setClickable(true);
        LinearLayout col = Ui.vbox(a);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.Bubble logo = new Ui.Bubble(a, "keyboard").iconSize(44);
        col.addView(logo, Ui.lp(Ui.dp(a, 96), Ui.dp(a, 96)));
        TextView name = Ui.text(a, "مِداد", 30, 700, Ui.TEXT);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = Ui.lp(Ui.WRAP, Ui.WRAP);
        nl.topMargin = Ui.dp(a, 18);
        nl.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(name, nl);
        String v = Backup.appVersion(a);
        TextView ver = Ui.text(a, "الإصدار " + v, 13, 400, Ui.MUTED);
        LinearLayout.LayoutParams vl = Ui.lp(Ui.WRAP, Ui.WRAP);
        vl.gravity = Gravity.CENTER_HORIZONTAL;
        vl.topMargin = Ui.dp(a, 4);
        col.addView(ver, vl);
        s.addView(col, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        root.addView(s, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        logo.setScaleX(0.6f);
        logo.setScaleY(0.6f);
        logo.setAlpha(0f);
        Ui.Spring sp = new Ui.Spring(0.55, 220);
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(sp.duration()).setInterpolator(sp).start();
        name.setAlpha(0f);
        name.setTranslationY(Ui.dpf(a, 10));
        name.animate().alpha(1f).translationY(0).setStartDelay(160).setDuration(360).setInterpolator(Ui.EASE).start();
        ver.setAlpha(0f);
        ver.animate().alpha(1f).setStartDelay(260).setDuration(360).start();
        s.postDelayed(() -> s.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(280).setInterpolator(Ui.EASE)
                .withEndAction(() -> { s.setVisibility(View.GONE); root.removeView(s); }).start(), 1050);
    }
}
