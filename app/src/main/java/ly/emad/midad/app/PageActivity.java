package ly.emad.midad.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Opens one settings page by id (extra "page"), e.g. from the keyboard. Back leaves when the stack is empty. Owner: app. */
public class PageActivity extends BaseActivity {
    public static Intent intent(Context c, String pageId) {
        return new Intent(c, PageActivity.class).putExtra("page", pageId);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String safe = getIntent().getStringExtra(SafeOpen.EXTRA);
        if (safe != null) {
            // «أيقونة فتح آمن»: switches to the phone keyboard, then opens the app
            android.widget.TextView t = Ui.text(this, "جارٍ فتح التطبيق بكيبورد الهاتف…", 15, 500, Ui.TEXT2);
            t.setGravity(android.view.Gravity.CENTER);
            root.addView(t, new android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            SafeOpen.run(this, safe);
            return;
        }
        addPageLayer();
        String id = getIntent().getStringExtra("page");
        if (id == null) { startActivity(new Intent(this, MainActivity.class)); finish(); return; }
        if ("requests".equals(id)) {
            startActivity(new Intent(this, MainActivity.class).putExtra("open", "requests"));
            finish();
            return;
        }
        nav.onEmpty = this::finish;
        nav.push(id);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String id = i.getStringExtra("page");
        if (id != null) nav.push(id);
    }

    @Override public void finish() {
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
