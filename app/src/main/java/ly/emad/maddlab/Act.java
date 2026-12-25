package ly.emad.maddlab;
import android.app.Activity; import android.content.Intent; import android.graphics.Color; import android.os.Bundle; import android.view.*; import android.widget.*;
public class Act extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout f = new FrameLayout(this); f.setBackgroundColor(Color.WHITE);
        View v = new View(this); f.addView(v, -1, -1);
        v.setOnTouchListener((x, e) -> { if (e.getAction() != 2) L.i("APP " + e.getAction() + " " + (int) e.getRawX() + "," + (int) e.getRawY()); return true; });
        EditText t = new EditText(this); t.setId(1); t.setHint("edit"); f.addView(t, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP)); ((FrameLayout.LayoutParams) t.getLayoutParams()).topMargin = 300;
        setContentView(f); set(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); set(i); }
    void set(Intent i) {
        Window w = getWindow();
        if (android.os.Build.VERSION.SDK_INT >= 31) w.setHideOverlayWindows(i.getBooleanExtra("hide", false));
        View t = findViewById(1);
        if (!i.getBooleanExtra("ime", false)) { t.clearFocus(); t.setVisibility(View.GONE); } else { t.setVisibility(View.VISIBLE); t.requestFocus(); }
        w.setSoftInputMode(i.getBooleanExtra("ime", false) ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        t.postDelayed(() -> {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (i.getBooleanExtra("ime", false)) c.show(WindowInsets.Type.ime()); else c.hide(WindowInsets.Type.ime());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (i.getBooleanExtra("full", false)) c.hide(WindowInsets.Type.systemBars()); else c.show(WindowInsets.Type.systemBars());
        }, 400);
    }
    @Override protected void onResume() { super.onResume(); L.i("ACT resume"); }
    @Override protected void onPause() { super.onPause(); L.i("ACT pause"); }
}
