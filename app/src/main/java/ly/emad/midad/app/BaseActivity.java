package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.SparseArray;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;

import java.util.function.Consumer;

/** Shared activity base: edge-to-edge window in the app palette, in-window page stack, activity results. Owner: app. */
public abstract class BaseActivity extends Activity implements Nav.Host {
    protected FrameLayout root, pageLayer;
    protected Nav nav;
    private final SparseArray<Consumer<Intent>> results = new SparseArray<>();
    private int nextReq = 4100;
    private boolean lookDark;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        lookDark = Ui.dark;
        Pages.ensure();
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setNavigationBarContrastEnforced(false);
        w.setBackgroundDrawable(new ColorDrawable(Ui.BG));
        root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Ui.BG);
        pageLayer = new FrameLayout(this);
        nav = new Nav(this, pageLayer);
        setContentView(root);
        WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(Ui.dark ? 0 : light, light);
        }
    }

    /** Adds the page layer above everything else (call after adding the screen's own content). */
    protected void addPageLayer() {
        root.addView(pageLayer, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    @Override protected void onResume() {
        super.onResume();
        if (Ui.isDarkLook(this) != lookDark) recreate();
    }

    @Override public Nav nav() { return nav; }

    /** While a staging session («تجربة حية وحفظ») is open here, settings read and written through this activity go to the
     *  staging overlay (see Staging); the keyboard service keeps its own context and sees only saved values. */
    @Override public Context getApplicationContext() {
        Context app = super.getApplicationContext();
        return Staging.owner == this && app != null ? Staging.wrap(app) : app;
    }

    @Override protected void onDestroy() {
        if (nav != null) nav.destroyed();
        super.onDestroy();
    }

    /** Starts an activity for a result and calls cb with the data when it returns RESULT_OK. */
    public void launch(Intent i, Consumer<Intent> cb) {
        int rc = nextReq++;
        results.put(rc, cb);
        try {
            startActivityForResult(i, rc);
        } catch (Exception e) {
            results.remove(rc);
            Sheets.toast(this, "لا يوجد تطبيق لفتح هذا الطلب");
        }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        Consumer<Intent> cb = results.get(rc);
        results.remove(rc);
        if (cb != null && res == RESULT_OK) cb.accept(data);
    }

    @Override public void onBackPressed() {
        if (nav.pop()) return;
        super.onBackPressed();
    }

    public static BaseActivity of(Context c) {
        Activity a = Sheets.activity(c);
        return a instanceof BaseActivity ? (BaseActivity) a : null;
    }
}
